package org.alr.session;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.IBinder;
import android.os.PowerManager;

import org.alr.R;
import org.alr.core.LinuxRuntime;
import org.alr.ui.MainActivity;
import org.alr.util.Prefs;

/**
 * Foreground service that keeps the PRoot sessions alive while the UI is in the
 * background. It deliberately does not own the sessions itself; SessionManager is
 * process-wide, so the service is only a lifecycle/notification anchor.
 */
public final class SessionService extends Service {
    public static final String ACTION_STOP_ALL = "org.alr.action.STOP_ALL";
    public static final String ACTION_UPDATE = "org.alr.action.UPDATE";
    private static final String CHANNEL_ID = "alr_sessions";
    private static final int NOTIFICATION_ID = 1001;
    private static volatile boolean running;
    private PowerManager.WakeLock wakeLock;

    public static void ensureStarted(Context context) {
        Intent intent = new Intent(context, SessionService.class);
        if (Build.VERSION.SDK_INT >= 26) context.startForegroundService(intent);
        else context.startService(intent);
    }

    public static void updateNotification(Context context) {
        if (!running) return;
        Intent intent = new Intent(context, SessionService.class);
        intent.setAction(ACTION_UPDATE);
        try { context.startService(intent); } catch (Exception ignored) {}
    }

    public static void stopIfEmpty(Context context) {
        if (!running) return;
        try {
            LinuxRuntime runtime = LinuxRuntime.get();
            if (!runtime.getSessionManager().hasSessions()) {
                context.stopService(new Intent(context, SessionService.class));
            }
        } catch (Exception ignored) {}
    }

    public static boolean isRunning() { return running; }

    @Override
    public void onCreate() {
        super.onCreate();
        running = true;
        createChannel();
        startForeground(NOTIFICATION_ID, buildNotification());
        refreshWakeLock();
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null && ACTION_STOP_ALL.equals(intent.getAction())) {
            try { LinuxRuntime.get().stopAll(); } catch (Exception ignored) {}
            stopSelf();
            return START_NOT_STICKY;
        }
        startForeground(NOTIFICATION_ID, buildNotification());
        refreshWakeLock();
        return START_STICKY;
    }

    @Override
    public void onDestroy() {
        running = false;
        releaseWakeLock();
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) { return null; }

    private void createChannel() {
        if (Build.VERSION.SDK_INT < 26) return;
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        if (nm == null) return;
        NotificationChannel channel = new NotificationChannel(CHANNEL_ID,
                getString(R.string.notification_channel_name),
                NotificationManager.IMPORTANCE_LOW);
        channel.setDescription(getString(R.string.notification_channel_desc));
        channel.setShowBadge(false);
        nm.createNotificationChannel(channel);
    }

    private Notification buildNotification() {
        int count = 0;
        try { count = LinuxRuntime.get().getSessionManager().getRunningCount(); } catch (Exception ignored) {}
        Intent open = new Intent(this, MainActivity.class);
        open.addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP);
        PendingIntent openPending = PendingIntent.getActivity(this, 0, open,
                PendingIntent.FLAG_UPDATE_CURRENT | pendingImmutable());

        Intent stop = new Intent(this, SessionService.class);
        stop.setAction(ACTION_STOP_ALL);
        PendingIntent stopPending = PendingIntent.getService(this, 1, stop,
                PendingIntent.FLAG_UPDATE_CURRENT | pendingImmutable());

        Notification.Builder builder;
        if (Build.VERSION.SDK_INT >= 26) {
            builder = new Notification.Builder(this, CHANNEL_ID);
        } else {
            builder = new Notification.Builder(this);
        }
        builder.setSmallIcon(R.drawable.ic_stat_alr)
                .setContentTitle(count == 1
                        ? getString(R.string.notification_title_one)
                        : getString(R.string.notification_title_many, count))
                .setContentText(getString(R.string.notification_text))
                .setContentIntent(openPending)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .addAction(0, getString(R.string.stop_all), stopPending);
        if (Build.VERSION.SDK_INT >= 21) builder.setColor(0xFF3FB950);
        return builder.build();
    }

    private static int pendingImmutable() {
        return Build.VERSION.SDK_INT >= 23 ? PendingIntent.FLAG_IMMUTABLE : 0;
    }

    private void refreshWakeLock() {
        try {
            Prefs prefs = new Prefs(this);
            boolean want = prefs.keepAwake();
            if (want && wakeLock == null) {
                PowerManager pm = (PowerManager) getSystemService(POWER_SERVICE);
                if (pm != null) {
                    wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "ALR:sessions");
                    wakeLock.setReferenceCounted(false);
                    wakeLock.acquire();
                }
            } else if (!want && wakeLock != null) {
                releaseWakeLock();
            }
        } catch (Exception ignored) {}
    }

    private void releaseWakeLock() {
        if (wakeLock != null) {
            try { if (wakeLock.isHeld()) wakeLock.release(); } catch (Exception ignored) {}
            wakeLock = null;
        }
    }
}
