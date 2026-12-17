package com.shadedeck.app;

import android.content.ComponentName;
import android.content.Context;
import android.content.ServiceConnection;
import android.graphics.PixelFormat;
import android.media.Image;
import android.media.ImageReader;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.IBinder;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Log;
import android.view.Surface;
import android.graphics.SurfaceTexture;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import rikka.shizuku.Shizuku;

/**
 * Single owner of the app's Shizuku session. All Binder traffic and session
 * mutations are serialized on one worker thread; callbacks are delivered to
 * the UI on the main thread.
 */
final class DeckController {
    private static final String TAG = "ShadeDeck";
    private static final int REQ_PERMISSION = 4821;
    private static volatile DeckController instance;

    enum Connection { NO_BINDER, NEED_PERMISSION, BINDING, STARTING, READY }

    enum State { WAITING, CREATING, LAUNCHING, RUNNING, ERROR }

    static final class Session {
        final int id;
        final DeckEntry entry;
        volatile State state = State.WAITING;
        volatile String error = "";
        volatile int displayId = -1;
        volatile int guestW = 600;
        volatile int guestH = 1200;
        volatile int guestDpi = 267;
        volatile boolean remoteActive;
        volatile int launchToken;
        int hostW;
        int hostH;
        ImageReader dummyReader;
        Surface dummySurface;
        Surface hostSurface;

        Session(DeckEntry e) {
            this.id = e.id;
            this.entry = e;
        }
    }

    private static final class PendingSurface {
        final Surface surface;
        final int width;
        final int height;

        PendingSurface(Surface surface, int width, int height) {
            this.surface = surface;
            this.width = width;
            this.height = height;
        }
    }

    interface Listener {
        void onDeckChanged();
    }

    private final Context ctx;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final HandlerThread dummyThread;
    private final Handler dummyHandler;
    private final ExecutorService io = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "deck-io");
        t.setDaemon(true);
        return t;
    });
    // am start -W blocks until the guest has drawn. Run launches in parallel
    // so one slow app never delays the other cards' first frame.
    private final ExecutorService launchPool = Executors.newCachedThreadPool(r -> {
        Thread t = new Thread(r, "deck-launch");
        t.setDaemon(true);
        return t;
    });
    private final CopyOnWriteArrayList<Listener> listeners = new CopyOnWriteArrayList<>();
    private final Map<Integer, Session> sessions = new ConcurrentHashMap<>();
    private final Map<Integer, PendingSurface> pendingSurfaces = new HashMap<>();
    private final Shizuku.UserServiceArgs serviceArgs;
    private final android.os.Binder hostToken = new android.os.Binder();

    private volatile IDeckService remote;
    private volatile boolean binding;
    private boolean shizukuListenersAdded;
    private long lastBindAttempt;

    private final Shizuku.OnBinderReceivedListener binderReceivedListener = () -> {
        binding = false;
        bindIfPossible();
        notifyChanged();
    };
    private final Shizuku.OnBinderDeadListener binderDeadListener = () -> {
        binding = false;
        io.execute(() -> {
            remote = null;
            for (Session s : sessions.values()) {
                s.launchToken++;
                s.remoteActive = false;
                s.displayId = -1;
                s.state = State.WAITING;
                s.error = "";
            }
            notifyChanged();
        });
    };
    private final Shizuku.OnRequestPermissionResultListener permissionListener = (requestCode, grantResult) -> {
        if (requestCode == REQ_PERMISSION) {
            binding = false;
            if (grantResult == android.content.pm.PackageManager.PERMISSION_GRANTED) {
                bindIfPossible();
            }
            notifyChanged();
        }
    };

    private final ServiceConnection serviceConnection = new ServiceConnection() {
        @Override
        public void onServiceConnected(ComponentName name, IBinder binder) {
            io.execute(() -> {
                binding = false;
                remote = IDeckService.Stub.asInterface(binder);
                Log.i(TAG, "guest service connected uid=" + safeShizukuUid());
                for (Session s : sessions.values()) {
                    s.launchToken++;
                    s.remoteActive = false;
                    s.displayId = -1;
                    s.state = State.WAITING;
                    s.error = "";
                }
                try {
                    remote.registerHost(hostToken);
                    remote.resetAll();
                } catch (Throwable t) {
                    Log.w(TAG, "guest service handshake failed", t);
                    remote = null;
                    binding = false;
                    notifyChanged();
                    return;
                }
                syncSessionsLocked();
                notifyChanged();
            });
        }

        @Override
        public void onServiceDisconnected(ComponentName name) {
            Log.w(TAG, "guest service disconnected");
            binding = false;
            io.execute(() -> {
                remote = null;
                for (Session s : sessions.values()) {
                    s.launchToken++;
                    s.remoteActive = false;
                    s.displayId = -1;
                    s.state = State.WAITING;
                    s.error = "";
                }
                notifyChanged();
            });
        }
    };

    private DeckController(Context context) {
        ctx = context.getApplicationContext();
        dummyThread = new HandlerThread("deck-dummy-drain");
        dummyThread.start();
        dummyHandler = new Handler(dummyThread.getLooper());
        serviceArgs = new Shizuku.UserServiceArgs(new ComponentName(ctx, com.shadedeck.app.server.DeckGuestService.class))
                .daemon(false)
                .version(2)
                .processNameSuffix("deck")
                .tag("ShadeDeckGuest")
                .debuggable(false);
    }

    static DeckController get(Context context) {
        if (instance == null) {
            synchronized (DeckController.class) {
                if (instance == null) instance = new DeckController(context);
            }
        }
        return instance;
    }

    void addListener(Listener l) {
        if (l != null && !listeners.contains(l)) listeners.add(l);
    }

    void removeListener(Listener l) {
        listeners.remove(l);
    }

    private void notifyChanged() {
        main.post(() -> {
            for (Listener l : listeners) {
                try { l.onDeckChanged(); } catch (Throwable t) { Log.w(TAG, "listener error", t); }
            }
        });
    }

    private static int safeShizukuUid() {
        try { return Shizuku.getUid(); } catch (Throwable t) { return -1; }
    }

    private synchronized void addShizukuListeners() {
        if (shizukuListenersAdded) return;
        shizukuListenersAdded = true;
        try {
            Shizuku.addBinderReceivedListenerSticky(binderReceivedListener);
            Shizuku.addBinderDeadListener(binderDeadListener);
            Shizuku.addRequestPermissionResultListener(permissionListener);
        } catch (Throwable t) {
            Log.w(TAG, "Shizuku listeners failed", t);
        }
    }

    Connection connectionState() {
        try {
            if (!Shizuku.pingBinder()) return Connection.NO_BINDER;
            if (Shizuku.checkSelfPermission() != android.content.pm.PackageManager.PERMISSION_GRANTED) {
                return Connection.NEED_PERMISSION;
            }
            if (remote != null) return Connection.READY;
            return binding ? Connection.BINDING : Connection.STARTING;
        } catch (Throwable t) {
            return Connection.NO_BINDER;
        }
    }

    boolean hasShizukuBinder() {
        try { return Shizuku.pingBinder(); } catch (Throwable t) { return false; }
    }

    void requestPermission() {
        try {
            if (!Shizuku.pingBinder()) return;
            Shizuku.requestPermission(REQ_PERMISSION);
        } catch (Throwable t) {
            Log.w(TAG, "requestPermission failed", t);
        }
    }

    void bindIfPossible() {
        io.execute(this::ensureBoundOnIo);
    }

    private void ensureBoundOnIo() {
        addShizukuListeners();
        try {
            if (remote != null || binding) return;
            if (!Shizuku.pingBinder()) return;
            if (Shizuku.checkSelfPermission() != android.content.pm.PackageManager.PERMISSION_GRANTED) return;
            if (SystemClock.uptimeMillis() - lastBindAttempt < 700) return;
            lastBindAttempt = SystemClock.uptimeMillis();
            binding = true;
            Log.i(TAG, "bindUserService -> guest");
            Shizuku.bindUserService(serviceArgs, serviceConnection);
            main.postDelayed(() -> io.execute(() -> {
                if (binding && remote == null) {
                    binding = false;
                    notifyChanged();
                }
            }), 5000);
        } catch (Throwable t) {
            binding = false;
            Log.w(TAG, "bindUserService failed", t);
        }
    }

    // ------------------------------------------------------------ lifecycle

    void setEnabled(boolean enabled) {
        boolean was = DeckStore.isEnabled(ctx);
        DeckStore.setEnabled(ctx, enabled);
        if (enabled) {
            DeckService.start(ctx);
            io.execute(() -> {
                ensureBoundOnIo();
                syncSessionsLocked();
            });
        } else {
            DeckService.stop(ctx);
            io.execute(this::destroyAllOnIo);
        }
        notifyChanged();
    }

    /** Called by the foreground service after startForeground(). */
    void onForegroundStarted() {
        io.execute(() -> {
            if (!DeckStore.isEnabled(ctx)) return;
            ensureBoundOnIo();
            syncSessionsLocked();
        });
        notifyChanged();
    }

    // ------------------------------------------------------------ config actions

    List<DeckEntry> entries() {
        return DeckStore.entries(ctx);
    }

    int layout() {
        return DeckStore.layout(ctx);
    }

    int focusId() {
        return DeckStore.focusId(ctx, DeckStore.entries(ctx));
    }

    boolean isEnabled() {
        return DeckStore.isEnabled(ctx);
    }

    /** @return 1 added, 0 already present, -1 full */
    int addApp(String pkg, String label, String activity) {
        List<DeckEntry> list = DeckStore.entries(ctx);
        for (DeckEntry e : list) if (e.pkg.equals(pkg)) return 0;
        if (list.size() >= DeckStore.MAX_APPS) return -1;
        DeckEntry e = new DeckEntry(DeckStore.nextId(list), pkg, label, activity);
        list.add(e);
        DeckStore.saveEntries(ctx, list);
        if (DeckStore.focusId(ctx, list) < 0) DeckStore.setFocusId(ctx, e.id);
        io.execute(this::syncSessionsLocked);
        notifyChanged();
        return 1;
    }

    void removeApp(int id) {
        DeckStore.remove(ctx, id);
        io.execute(this::syncSessionsLocked);
        notifyChanged();
    }

    void moveApp(int id, int delta) {
        DeckStore.move(ctx, id, delta);
        notifyChanged();
    }

    void setLayout(int layout) {
        DeckStore.setLayout(ctx, layout);
        notifyChanged();
    }

    void setFocus(int id) {
        DeckStore.setFocusId(ctx, id);
        notifyChanged();
    }

    // ------------------------------------------------------------ queries for UI

    List<DeckEntry> visibleEntries() {
        List<DeckEntry> all = DeckStore.entries(ctx);
        int layout = DeckStore.layout(ctx);
        List<DeckEntry> out = new ArrayList<>();
        if (layout == DeckStore.LAYOUT_FILL) {
            int focus = DeckStore.focusId(ctx, all);
            for (DeckEntry e : all) if (e.id == focus) out.add(e);
        } else {
            int max = DeckStore.visibleSlots(layout);
            for (int i = 0; i < all.size() && i < max; i++) out.add(all.get(i));
        }
        return out;
    }

    Session getSession(int id) {
        synchronized (sessions) {
            return sessions.get(id);
        }
    }

    int liveCount() {
        synchronized (sessions) {
            int n = 0;
            for (Session s : sessions.values()) if (s.state == State.RUNNING) n++;
            return n;
        }
    }

    // ------------------------------------------------------------ session worker

    private void syncSessionsLocked() {
        boolean enabled = DeckStore.isEnabled(ctx);
        List<DeckEntry> desired = enabled ? DeckStore.entries(ctx) : new ArrayList<>();
        Set<Integer> wanted = new HashSet<>();
        for (DeckEntry e : desired) wanted.add(e.id);

        List<Session> snapshot;
        synchronized (sessions) { snapshot = new ArrayList<>(sessions.values()); }
        for (Session s : snapshot) {
            if (!wanted.contains(s.id)) {
                removeSessionLocked(s, true);
            }
        }
        if (!enabled) {
            for (PendingSurface p : pendingSurfaces.values()) try { p.surface.release(); } catch (Throwable ignored) {}
            pendingSurfaces.clear();
            if (remote == null) notifyChanged();
            return;
        }
        for (DeckEntry e : desired) {
            Session s = sessions.get(e.id);
            if (s == null) s = createSessionObjectLocked(e);
            if (remote != null && !s.remoteActive) startRemoteSessionLocked(s);
        }
        notifyChanged();
    }

    private Session createSessionObjectLocked(DeckEntry e) {
        Session s = new Session(e);
        try {
            ImageReader reader = ImageReader.newInstance(1, 1, PixelFormat.RGBA_8888, 2);
            reader.setOnImageAvailableListener(r -> {
                Image img = null;
                try { img = r.acquireLatestImage(); } catch (Throwable ignored) {}
                finally { if (img != null) try { img.close(); } catch (Throwable ignored) {} }
            }, dummyHandler);
            s.dummyReader = reader;
            s.dummySurface = reader.getSurface();
        } catch (Throwable t) {
            Log.w(TAG, "dummy surface creation failed for " + e.pkg, t);
            s.error = "无法创建缓冲表面";
            s.state = State.ERROR;
        }
        sessions.put(s.id, s);
        PendingSurface p = pendingSurfaces.remove(s.id);
        if (p != null) {
            s.hostSurface = p.surface;
            s.hostW = p.width;
            s.hostH = p.height;
        }
        Log.i(TAG, "session object created id=" + s.id + " " + e.pkg);
        return s;
    }

    private void startRemoteSessionLocked(Session s) {
        if (remote == null || s.remoteActive) return;
        if (s.dummySurface == null) {
            s.state = State.ERROR;
            s.error = "缓冲表面不可用";
            return;
        }
        int gw = 600, gh = 1200, gdpi = 267;
        if (s.hostW > 0 && s.hostH > 0) {
            int[] dims = computeGuestDims(s.hostW, s.hostH);
            gw = dims[0]; gh = dims[1]; gdpi = dims[2];
        }
        Surface initial = s.hostSurface != null ? s.hostSurface : s.dummySurface;
        try {
            s.state = State.CREATING;
            notifyChanged();
            int did = remote.createDisplay(s.id, gw, gh, gdpi, initial);
            if (did < 0) {
                s.state = State.ERROR;
                s.error = "系统未创建虚拟屏";
                Log.w(TAG, "createDisplay returned " + did + " for " + s.entry.pkg);
                return;
            }
            s.remoteActive = true;
            s.displayId = did;
            s.guestW = gw;
            s.guestH = gh;
            s.guestDpi = gdpi;
            s.state = State.LAUNCHING;
            s.error = "";
            Log.i(TAG, "session started id=" + s.id + " display=" + did + " " + gw + "x" + gh + "@" + gdpi
                    + " initialHost=" + (s.hostSurface != null));
            scheduleLaunchLocked(s, remote);
        } catch (Throwable t) {
            Log.w(TAG, "startRemoteSession failed id=" + s.id, t);
            s.remoteActive = false;
            s.state = State.ERROR;
            s.error = "服务连接中断";
        }
        notifyChanged();
    }

    /** Called on the io thread. Launch itself blocks on another pool; result is applied back on io. */
    private void scheduleLaunchLocked(final Session s, final IDeckService r) {
        final int token = ++s.launchToken;
        s.state = State.LAUNCHING;
        s.error = "";
        notifyChanged();
        launchPool.execute(() -> {
            boolean launched = false;
            Throwable failure = null;
            try {
                if (s.remoteActive && remote == r) {
                    launched = r.launch(s.id, s.entry.pkg, s.entry.activity);
                }
            } catch (Throwable t) {
                failure = t;
            }
            final boolean ok = launched;
            final Throwable error = failure;
            io.execute(() -> {
                if (sessions.get(s.id) != s || s.launchToken != token || !s.remoteActive) return;
                if (error != null) Log.w(TAG, "launch failed id=" + s.id, error);
                s.state = ok ? State.RUNNING : State.ERROR;
                s.error = ok ? "" : "启动失败，请点按重试";
                Log.i(TAG, "launch finished id=" + s.id + " ok=" + ok + " state=" + s.state);
                notifyChanged();
            });
        });
    }

    private void removeSessionLocked(Session s, boolean stopApp) {
        s.launchToken++;
        if (remote != null && s.remoteActive) {
            try { remote.destroy(s.id, stopApp); } catch (Throwable t) { Log.w(TAG, "destroy failed id=" + s.id, t); }
        }
        s.remoteActive = false;
        s.displayId = -1;
        try { if (s.hostSurface != null) s.hostSurface.release(); } catch (Throwable ignored) {}
        s.hostSurface = null;
        try { if (s.dummySurface != null) s.dummySurface.release(); } catch (Throwable ignored) {}
        try { if (s.dummyReader != null) s.dummyReader.close(); } catch (Throwable ignored) {}
        s.dummySurface = null;
        s.dummyReader = null;
        sessions.remove(s.id);
        PendingSurface p = pendingSurfaces.remove(s.id);
        if (p != null) try { p.surface.release(); } catch (Throwable ignored) {}
        Log.i(TAG, "session removed id=" + s.id + " stopApp=" + stopApp);
    }

    private void destroyAllOnIo() {
        List<Session> all;
        synchronized (sessions) { all = new ArrayList<>(sessions.values()); }
        for (Session s : all) removeSessionLocked(s, true);
        if (remote != null && DeckStore.entries(ctx).isEmpty()) {
            // nothing else to release
        }
        notifyChanged();
    }

    private void notifyChangedOnIo() {
        main.post(this::notifyChanged);
    }

    // ------------------------------------------------------------ rendering surface

    /** TextureView became available. The Surface wrapper is released after the Binder copy is taken. */
    void attachSurface(int id, SurfaceTexture texture, int width, int height) {
        if (texture == null || width <= 0 || height <= 0) return;
        Surface surface;
        try { surface = new Surface(texture); } catch (Throwable t) { return; }
        io.execute(() -> {
            Session s;
            synchronized (sessions) { s = sessions.get(id); }
            if (s == null) {
                PendingSurface old = pendingSurfaces.put(id, new PendingSurface(surface, width, height));
                if (old != null) try { old.surface.release(); } catch (Throwable ignored) {}
                return;
            }
            if (s.hostSurface != null && s.hostSurface != surface) {
                try { s.hostSurface.release(); } catch (Throwable ignored) {}
            }
            s.hostSurface = surface;
            s.hostW = width;
            s.hostH = height;
            if (s.remoteActive && remote != null) applyHostSurfaceLocked(s);
        });
    }

    void surfaceSizeChanged(int id, int width, int height) {
        if (width <= 0 || height <= 0) return;
        io.execute(() -> {
            Session s;
            synchronized (sessions) { s = sessions.get(id); }
            if (s == null || s.hostSurface == null) return;
            s.hostW = width;
            s.hostH = height;
            if (s.remoteActive && remote != null) {
                resizeLocked(s, width, height);
                try { remote.setSurface(s.id, s.hostSurface); } catch (Throwable t) { Log.w(TAG, "setSurface after size change failed", t); }
            }
        });
    }

    private void applyHostSurfaceLocked(Session s) {
        if (remote == null || s.hostSurface == null) return;
        if (resizeLocked(s, s.hostW, s.hostH)) {
            try { remote.setSurface(s.id, s.hostSurface); }
            catch (Throwable t) { Log.w(TAG, "setSurface failed id=" + s.id, t); }
        } else {
            try { remote.setSurface(s.id, s.hostSurface); }
            catch (Throwable t) { Log.w(TAG, "setSurface failed id=" + s.id, t); }
        }
    }

    private boolean resizeLocked(Session s, int viewW, int viewH) {
        if (remote == null) return false;
        int[] dims = computeGuestDims(viewW, viewH);
        if (dims[0] == s.guestW && dims[1] == s.guestH && dims[2] == s.guestDpi) return true;
        try {
            boolean ok = remote.resize(s.id, dims[0], dims[1], dims[2]);
            if (ok) {
                s.guestW = dims[0];
                s.guestH = dims[1];
                s.guestDpi = dims[2];
            }
            return ok;
        } catch (Throwable t) {
            Log.w(TAG, "resize failed id=" + s.id, t);
            return false;
        }
    }

    /** Back to the small always-alive ImageReader surface so the guest keeps running while hidden. */
    void detachSurface(int id) {
        io.execute(() -> {
            Session s;
            synchronized (sessions) { s = sessions.get(id); }
            if (s == null) {
                PendingSurface p = pendingSurfaces.remove(id);
                if (p != null) try { p.surface.release(); } catch (Throwable ignored) {}
                return;
            }
            if (s.remoteActive && remote != null && s.dummySurface != null) {
                try { remote.setSurface(s.id, s.dummySurface); }
                catch (Throwable t) { Log.w(TAG, "detachSurface failed id=" + id, t); }
            }
            if (s.hostSurface != null) {
                try { s.hostSurface.release(); } catch (Throwable ignored) {}
                s.hostSurface = null;
            }
        });
    }

    /**
     * Pick a virtual-display resolution with the same aspect ratio as the card.
     * Logical width stays near 400dp (a typical modern phone) so third-party apps render their normal
     * phone layout instead of a cramped tiny-screen layout.
     */
    static int[] computeGuestDims(int viewW, int viewH) {
        float aspect = (float) viewW / (float) viewH;
        int w, h;
        if (aspect < 0.8f) {
            w = 720;
            h = Math.min(1800, Math.round(w / aspect));
        } else if (aspect <= 1.3f) {
            w = 720;
            h = Math.max(480, Math.min(1800, Math.round(w / aspect)));
        } else {
            h = 720;
            w = Math.max(480, Math.min(1800, Math.round(h * aspect)));
        }
        int dpi = aspect > 1.3f ? Math.round(h * 160f / 400f) : Math.round(w * 160f / 400f);
        return new int[]{w, h, Math.max(120, dpi)};
    }

    // ------------------------------------------------------------ input

    void touch(int id, int action, float x, float y, long downTime) {
        io.execute(() -> {
            Session s;
            synchronized (sessions) { s = sessions.get(id); }
            IDeckService r = remote;
            if (s == null || r == null || !s.remoteActive) return;
            try { r.injectTouch(id, action, x, y, downTime); }
            catch (Throwable t) { Log.w(TAG, "touch injection failed id=" + id, t); }
        });
    }

    void sendBack(int id) {
        io.execute(() -> {
            Session s;
            synchronized (sessions) { s = sessions.get(id); }
            IDeckService r = remote;
            if (s == null || r == null || !s.remoteActive) return;
            try {
                r.injectKey(id, 0, android.view.KeyEvent.KEYCODE_BACK, 0);
                r.injectKey(id, 1, android.view.KeyEvent.KEYCODE_BACK, 0);
            } catch (Throwable t) { Log.w(TAG, "back key failed id=" + id, t); }
        });
    }

    void retrySession(int id) {
        io.execute(() -> {
            Session s;
            synchronized (sessions) { s = sessions.get(id); }
            IDeckService r = remote;
            if (s == null || r == null) return;
            if (!s.remoteActive) startRemoteSessionLocked(s);
            else scheduleLaunchLocked(s, r);
        });
    }

    void wakeAll() {
        io.execute(() -> {
            IDeckService r = remote;
            if (r == null) return;
            List<Session> snapshot;
            synchronized (sessions) { snapshot = new ArrayList<>(sessions.values()); }
            for (Session s : snapshot) {
                if (!s.remoteActive) continue;
                scheduleLaunchLocked(s, r);
            }
            notifyChangedOnIo();
        });
    }

    String diagnostics() {
        StringBuilder b = new StringBuilder("conn=").append(connectionState())
                .append(" enabled=").append(isEnabled())
                .append(" sessions=");
        synchronized (sessions) {
            for (Session s : sessions.values()) {
                b.append(s.id).append(':').append(s.entry.pkg).append(':').append(s.state)
                        .append(":d").append(s.displayId).append(":vd").append(s.remoteActive)
                        .append(' ');
            }
        }
        return b.toString();
    }
}
