package com.shadedeck.app;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.os.IBinder;
import android.util.Log;

/** Keeps the app process (and therefore the Shizuku user-service binding) alive while the deck is active. */
public final class DeckService extends Service implements DeckController.Listener {
    private static final String TAG = "ShadeDeck";
    static final String ACTION_SYNC = "com.shadedeck.app.action.SYNC";
    static final String ACTION_STOP = "com.shadedeck.app.action.STOP_ALL";
    private static final String CHANNEL = "deck_running";
    private static final int NOTIFICATION_ID = 4201;

    private boolean foregroundStarted;
    private DeckController controller;

    static void start(Context c) {
        try {
            Intent i = new Intent(c.getApplicationContext(), DeckService.class).setAction(ACTION_SYNC);
            c.getApplicationContext().startForegroundService(i);
        } catch (Throwable t) {
            Log.w(TAG, "startForegroundService rejected", t);
        }
    }

    static void stop(Context c) {
        try {
            c.getApplicationContext().stopService(new Intent(c.getApplicationContext(), DeckService.class));
        } catch (Throwable t) {
            Log.w(TAG, "stopService failed", t);
        }
    }

    @Override
    public void onCreate() {
        super.onCreate();
        controller = DeckController.get(this);
        NotificationManager nm = getSystemService(NotificationManager.class);
        if (nm != null && nm.getNotificationChannel(CHANNEL) == null) {
            NotificationChannel ch = new NotificationChannel(CHANNEL, "幕控台运行状态", NotificationManager.IMPORTANCE_LOW);
            ch.setDescription("虚拟屏在后台运行时的常驻通知");
            ch.setShowBadge(false);
            ch.enableLights(false);
            ch.enableVibration(false);
            nm.createNotificationChannel(ch);
        }
        controller.addListener(this);
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        String action = intent == null ? ACTION_SYNC : intent.getAction();
        if (ACTION_STOP.equals(action)) {
            controller.setEnabled(false);
            stopForeground(STOP_FOREGROUND_REMOVE);
            foregroundStarted = false;
            stopSelf();
            return START_NOT_STICKY;
        }
        if (!DeckStore.isEnabled(this)) {
            stopSelf();
            return START_NOT_STICKY;
        }
        try {
            startForeground(NOTIFICATION_ID, buildNotification());
            foregroundStarted = true;
        } catch (Throwable t) {
            Log.e(TAG, "startForeground failed", t);
            stopSelf();
            return START_NOT_STICKY;
        }
        controller.onForegroundStarted();
        return START_STICKY;
    }

    @Override
    public void onDeckChanged() {
        if (!foregroundStarted || !DeckStore.isEnabled(this)) return;
        try {
            getSystemService(NotificationManager.class).notify(NOTIFICATION_ID, buildNotification());
        } catch (Throwable t) {
            Log.w(TAG, "notification update failed", t);
        }
    }

    private Notification buildNotification() {
        Intent open = new Intent(this, DeckActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP)
                .putExtra(DeckActivity.EXTRA_FROM_NOTIFICATION, true);
        PendingIntent openPi = PendingIntent.getActivity(this, 100, open,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Intent stop = new Intent(this, DeckService.class).setAction(ACTION_STOP);
        PendingIntent stopPi = PendingIntent.getService(this, 101, stop,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        int live = controller.liveCount();
        String title = live > 0 ? "幕控台 · " + live + " 个应用在线" : "幕控台正在准备虚拟屏";
        Notification.Builder b = new Notification.Builder(this, CHANNEL)
                .setSmallIcon(R.drawable.ic_stat)
                .setColor(0xFF3B6DE8)
                .setContentTitle(title)
                .setContentText("虚拟屏在后台保持运行 · 点按返回控制中心")
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setShowWhen(false)
                .setCategory(Notification.CATEGORY_SERVICE)
                .setVisibility(Notification.VISIBILITY_PUBLIC)
                .setContentIntent(openPi)
                .addAction(new Notification.Action.Builder(null, "全部停止", stopPi).build());
        return b.build();
    }

    @Override
    public void onDestroy() {
        foregroundStarted = false;
        if (controller != null) controller.removeListener(this);
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
