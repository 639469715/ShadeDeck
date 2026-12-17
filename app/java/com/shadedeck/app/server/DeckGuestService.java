package com.shadedeck.app.server;

import android.content.Context;
import android.hardware.display.DisplayManager;
import android.hardware.display.VirtualDisplay;
import android.hardware.display.VirtualDisplayConfig;
import android.os.SystemClock;
import android.os.IBinder;
import android.util.Log;
import android.view.InputDevice;
import android.view.InputEvent;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.Surface;

import com.shadedeck.app.IDeckService;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.lang.reflect.Method;
import java.util.HashMap;
import java.util.Map;

/**
 * Privileged half of ShadeDeck. Shizuku launches this Binder in a process whose
 * uid is shell (2000), which is allowed to create trusted virtual displays,
 * launch activities onto them, and inject input events into them.
 *
 * The pixels never go through Java: SurfaceFlinger renders each guest directly
 * into the Surface owned by the app's TextureView.
 */
public final class DeckGuestService extends IDeckService.Stub {
    private static final String TAG = "ShadeDeckSvc";

    /**
     * Shizuku constructs the Binder on its service main thread. Initializing
     * here is important: ActivityThread.systemMain() needs that thread's Looper,
     * while later AIDL calls arrive on Binder worker threads without one.
     */
    public DeckGuestService() {
        super();
        ensureInit();
    }

    private static final int FLAG_TRUSTED = 1 << 10;
    private static final int FLAG_OWN_DISPLAY_GROUP = 1 << 11;
    private static final int FLAG_ROTATES_WITH_CONTENT = 1 << 7;
    private static final int FLAG_SUPPORTS_TOUCH = 1 << 6;
    private static final int FLAG_OWN_FOCUS = 1 << 14;

    private final Object initLock = new Object();
    private final Object hostLock = new Object();
    private final Map<Integer, GuestScreen> screens = new HashMap<>();
    private DisplayManager dm;
    private Object inputManagerGlobal;
    private Method injectInputEvent;
    private Method setDisplayId;
    private boolean inputApiTried;
    private IBinder hostToken;
    private IBinder.DeathRecipient hostDeath;
    private boolean cleaningUp;

    private static final class GuestScreen {
        final int key;
        final VirtualDisplay display;
        final int displayId;
        Surface surface;
        int width;
        int height;
        int dpi;
        String pkg = "";
        String activity = "";

        GuestScreen(int key, VirtualDisplay display, int displayId, Surface surface,
                    int width, int height, int dpi) {
            this.key = key;
            this.display = display;
            this.displayId = displayId;
            this.surface = surface;
            this.width = width;
            this.height = height;
            this.dpi = dpi;
        }
    }

    private void ensureInit() {
        if (dm != null) return;
        synchronized (initLock) {
            if (dm != null) return;
            try {
                Class<?> at = Class.forName("android.app.ActivityThread");
                Object thread = at.getDeclaredMethod("systemMain").invoke(null);
                Context system = (Context) at.getDeclaredMethod("getSystemContext").invoke(thread);
                Context shell = system;
                try {
                    shell = system.createPackageContext("com.android.shell",
                            Context.CONTEXT_IGNORE_SECURITY | Context.CONTEXT_INCLUDE_CODE);
                } catch (Throwable t) {
                    Log.w(TAG, "shell package context unavailable, using system context", t);
                }
                dm = (DisplayManager) shell.getSystemService(Context.DISPLAY_SERVICE);
                Log.i(TAG, "ready uid=" + android.os.Process.myUid() + " ctx=" + shell.getPackageName());
            } catch (Throwable t) {
                Log.e(TAG, "cannot initialize display service", t);
                throw new IllegalStateException("display service init failed", t);
            }
        }
    }

    private boolean ensureInputApi() {
        if (injectInputEvent != null && setDisplayId != null) return true;
        synchronized (initLock) {
            if (inputApiTried) return injectInputEvent != null && setDisplayId != null;
            inputApiTried = true;
            try {
                Class<?> cls = Class.forName("android.hardware.input.InputManagerGlobal");
                Method getInstance = cls.getDeclaredMethod("getInstance");
                getInstance.setAccessible(true);
                inputManagerGlobal = getInstance.invoke(null);
                injectInputEvent = cls.getDeclaredMethod("injectInputEvent", InputEvent.class, int.class);
                injectInputEvent.setAccessible(true);
                setDisplayId = InputEvent.class.getMethod("setDisplayId", int.class);
                setDisplayId.setAccessible(true);
                Log.i(TAG, "input injection API ready");
            } catch (Throwable t) {
                Log.e(TAG, "input injection API unavailable", t);
                injectInputEvent = null;
                setDisplayId = null;
            }
            return injectInputEvent != null && setDisplayId != null;
        }
    }

    @Override
    public void registerHost(IBinder token) {
        if (token == null) return;
        synchronized (hostLock) {
            try {
                if (hostToken != null && hostDeath != null) hostToken.unlinkToDeath(hostDeath, 0);
            } catch (Throwable ignored) {}
            hostToken = token;
            hostDeath = () -> cleanupForHostDeath();
            try {
                token.linkToDeath(hostDeath, 0);
                Log.i(TAG, "host death watcher registered");
            } catch (Throwable t) {
                Log.w(TAG, "host was already dead at registerHost", t);
                cleanupForHostDeath();
            }
        }
    }

    @Override
    public void resetAll() {
        java.util.List<GuestScreen> all = new java.util.ArrayList<>();
        synchronized (screens) {
            all.addAll(screens.values());
            screens.clear();
        }
        for (GuestScreen s : all) {
            if (s.pkg != null && !s.pkg.isEmpty()) runShell("am force-stop --user 0 " + shellQuote(s.pkg));
            releaseScreen(s, false);
        }
        Log.i(TAG, "resetAll released=" + all.size());
    }

    /** The app process died (crash, force-stop, update): never leave orphan displays or guest apps. */
    private void cleanupForHostDeath() {
        synchronized (hostLock) {
            if (cleaningUp) return;
            cleaningUp = true;
        }
        Log.w(TAG, "host died; cleaning up all screens and exiting");
        try { resetAll(); } catch (Throwable t) { Log.w(TAG, "cleanup resetAll failed", t); }
        try { System.exit(0); } catch (Throwable ignored) {}
    }

    @Override
    public int createDisplay(int key, int width, int height, int dpi, Surface surface) {
        ensureInit();
        if (surface == null || width <= 0 || height <= 0 || dpi <= 0) return -1;
        synchronized (screens) {
            GuestScreen old = screens.remove(key);
            if (old != null) releaseScreen(old, false);
        }
        try {
            int flags = FLAG_TRUSTED
                    | DisplayManager.VIRTUAL_DISPLAY_FLAG_OWN_CONTENT_ONLY
                    | DisplayManager.VIRTUAL_DISPLAY_FLAG_PUBLIC
                    | FLAG_ROTATES_WITH_CONTENT
                    | FLAG_OWN_DISPLAY_GROUP
                    | FLAG_SUPPORTS_TOUCH
                    | FLAG_OWN_FOCUS;
            VirtualDisplayConfig config = new VirtualDisplayConfig.Builder(
                    "ShadeDeck-" + key, width, height, dpi)
                    .setFlags(flags)
                    .setSurface(surface)
                    .setRequestedRefreshRate(60f)
                    .build();
            VirtualDisplay vd = dm.createVirtualDisplay(config);
            if (vd == null || vd.getDisplay() == null) {
                Log.e(TAG, "createVirtualDisplay returned null");
                return -1;
            }
            int id = vd.getDisplay().getDisplayId();
            GuestScreen screen = new GuestScreen(key, vd, id, surface, width, height, dpi);
            synchronized (screens) {
                screens.put(key, screen);
            }
            applyLocalImePolicy(id);
            Log.i(TAG, "display created key=" + key + " id=" + id + " " + width + "x" + height + "@" + dpi
                    + " flags=0x" + Integer.toHexString(flags));
            return id;
        } catch (Throwable t) {
            Log.e(TAG, "createDisplay failed key=" + key, t);
            try { surface.release(); } catch (Throwable ignored) {}
            return -1;
        }
    }

    private GuestScreen find(int key) {
        synchronized (screens) {
            return screens.get(key);
        }
    }

    /**
     * Without LOCAL policy the IME window is created on the phone's default
     * display. Hidden but shell-accessible WindowManager API keeps it inside
     * the virtual display that owns the focused text field.
     */
    private static void applyLocalImePolicy(int displayId) {
        try {
            Class<?> sm = Class.forName("android.os.ServiceManager");
            Method getService = sm.getDeclaredMethod("getService", String.class);
            getService.setAccessible(true);
            IBinder binder = (IBinder) getService.invoke(null, "window");
            if (binder == null) return;
            Class<?> stub = Class.forName("android.view.IWindowManager$Stub");
            Method asInterface = stub.getDeclaredMethod("asInterface", IBinder.class);
            asInterface.setAccessible(true);
            Object wm = asInterface.invoke(null, binder);
            Method setPolicy = wm.getClass().getMethod("setDisplayImePolicy", int.class, int.class);
            setPolicy.setAccessible(true);
            setPolicy.invoke(wm, displayId, 0); // DisplayImePolicy.LOCAL
            Log.i(TAG, "IME policy LOCAL display=" + displayId);
        } catch (Throwable t) {
            Log.w(TAG, "IME policy failed display=" + displayId, t);
        }
    }

    @Override
    public void setSurface(int key, Surface surface) {
        GuestScreen s = find(key);
        if (s == null || surface == null) return;
        Surface previous;
        synchronized (s) {
            previous = s.surface;
            s.surface = surface;
            try {
                s.display.setSurface(surface);
            } catch (Throwable t) {
                Log.w(TAG, "setSurface failed key=" + key, t);
            }
        }
        if (previous != null && previous != surface) {
            // VirtualDisplay has received the new surface by now. Release only
            // the shell-side reference; the host still owns its own Surface.
            try { previous.release(); } catch (Throwable ignored) {}
        }
    }

    @Override
    public boolean launch(int key, String pkg, String activity) {
        GuestScreen s = find(key);
        if (s == null || pkg == null || activity == null) return false;
        s.pkg = pkg;
        s.activity = activity;
        String component = shellQuote(pkg + "/" + activity);
        String cmd = "timeout 18 am start -W --display " + s.displayId
                + " --user 0 -f 0x18000000 -n " + component;
        String out = runShell(cmd);
        boolean ok = out != null && (out.contains("Status: ok")
                || out.contains("Activity not started, its current task has been brought to the front")
                || out.contains("Warning: Activity not started"));
        Log.i(TAG, "launch key=" + key + " display=" + s.displayId + " " + pkg + "/" + activity
                + " ok=" + ok + " out=" + shortText(out));
        return ok;
    }

    @Override
    public boolean resize(int key, int width, int height, int dpi) {
        GuestScreen s = find(key);
        if (s == null || width <= 0 || height <= 0 || dpi <= 0) return false;
        try {
            synchronized (s) {
                s.display.resize(width, height, dpi);
                s.width = width;
                s.height = height;
                s.dpi = dpi;
            }
            Log.i(TAG, "resize key=" + key + " " + width + "x" + height + "@" + dpi);
            return true;
        } catch (Throwable t) {
            Log.w(TAG, "resize failed key=" + key, t);
            return false;
        }
    }

    @Override
    public void destroy(int key, boolean stopApp) {
        GuestScreen s;
        synchronized (screens) {
            s = screens.remove(key);
        }
        if (s == null) return;
        // Stop before releasing the display so the task can never escape to the
        // phone's main screen when its virtual display disappears.
        if (stopApp && s.pkg != null && !s.pkg.isEmpty()) {
            String out = runShell("am force-stop --user 0 " + shellQuote(s.pkg));
            Log.i(TAG, "force-stop " + s.pkg + " rc-out=" + shortText(out));
        }
        releaseScreen(s, false);
        Log.i(TAG, "destroy key=" + key + " stopApp=" + stopApp);
    }

    private void releaseScreen(GuestScreen s, boolean stop) {
        synchronized (s) {
            try { s.display.release(); } catch (Throwable ignored) {}
            try { if (s.surface != null) s.surface.release(); } catch (Throwable ignored) {}
            s.surface = null;
        }
    }

    @Override
    public boolean injectTouch(int key, int action, float x, float y, long downTime) {
        GuestScreen s = find(key);
        if (s == null || !ensureInputApi()) return false;
        if (x < 0) x = 0;
        if (y < 0) y = 0;
        if (x > s.width) x = s.width;
        if (y > s.height) y = s.height;
        int a;
        if (action == 0) a = MotionEvent.ACTION_DOWN;
        else if (action == 1) a = MotionEvent.ACTION_MOVE;
        else if (action == 2) a = MotionEvent.ACTION_UP;
        else a = MotionEvent.ACTION_CANCEL;
        long now = SystemClock.uptimeMillis();
        long down = downTime <= 0 ? now : downTime;
        float pressure = (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) ? 0f : 1f;
        try {
            MotionEvent ev = MotionEvent.obtain(down, now, a, x, y, pressure, 1f, 0, 1f, 1f, 0, 0);
            ev.setSource(InputDevice.SOURCE_TOUCHSCREEN);
            setDisplayId.invoke(ev, s.displayId);
            int mode = (a == MotionEvent.ACTION_MOVE) ? 0 : 2; // async move, wait-for-finish for down/up
            Object result = injectInputEvent.invoke(inputManagerGlobal, ev, mode);
            boolean ok = result instanceof Boolean && (Boolean) result;
            if (!ok) Log.w(TAG, "injectTouch returned false key=" + key + " action=" + action + " " + x + "," + y);
            return ok;
        } catch (Throwable t) {
            Log.w(TAG, "injectTouch failed key=" + key + " action=" + action, t);
            return false;
        }
    }

    @Override
    public boolean injectKey(int key, int action, int keyCode, int metaState) {
        GuestScreen s = find(key);
        if (s == null || !ensureInputApi()) return false;
        try {
            long now = SystemClock.uptimeMillis();
            int a = action == 0 ? KeyEvent.ACTION_DOWN : KeyEvent.ACTION_UP;
            KeyEvent ev = new KeyEvent(now, now, a, keyCode, 0, metaState, 0, 0, 0, InputDevice.SOURCE_KEYBOARD);
            setDisplayId.invoke(ev, s.displayId);
            Object result = injectInputEvent.invoke(inputManagerGlobal, ev, 2);
            boolean ok = result instanceof Boolean && (Boolean) result;
            Log.i(TAG, "injectKey key=" + key + " display=" + s.displayId + " code=" + keyCode
                    + " action=" + action + " ok=" + ok);
            return ok;
        } catch (Throwable t) {
            Log.w(TAG, "injectKey failed key=" + key + " code=" + keyCode, t);
            return false;
        }
    }

    @Override
    public int getDisplayId(int key) {
        GuestScreen s = find(key);
        return s == null ? -1 : s.displayId;
    }

    @Override
    public String getDiagnostics() {
        StringBuilder b = new StringBuilder("uid=").append(android.os.Process.myUid())
                .append(" screens=");
        synchronized (screens) {
            for (GuestScreen s : screens.values()) {
                b.append(s.key).append(":d").append(s.displayId).append(' ')
                        .append(s.width).append('x').append(s.height).append('@').append(s.dpi)
                        .append(" [").append(s.pkg).append("]; ");
            }
        }
        return b.toString();
    }

    private static String runShell(String cmd) {
        Process p = null;
        try {
            p = Runtime.getRuntime().exec(new String[]{"/system/bin/sh", "-c", cmd + " 2>&1"});
            StringBuilder out = new StringBuilder();
            try (BufferedReader r = new BufferedReader(new InputStreamReader(p.getInputStream()))) {
                String line;
                while ((line = r.readLine()) != null) out.append(line).append('\n');
            }
            int rc = p.waitFor();
            String text = out.toString().trim();
            if (rc != 0) Log.w(TAG, "shell rc=" + rc + " cmd=" + cmd + " out=" + shortText(text));
            return text;
        } catch (Throwable t) {
            Log.w(TAG, "shell failed: " + cmd, t);
            return null;
        } finally {
            if (p != null) try { p.destroy(); } catch (Throwable ignored) {}
        }
    }

    private static String shellQuote(String s) {
        return "'" + s.replace("'", "'\\''") + "'";
    }

    private static String shortText(String s) {
        if (s == null) return "null";
        String t = s.replace('\n', ' ').trim();
        return t.length() > 360 ? t.substring(0, 360) + "..." : t;
    }
}
