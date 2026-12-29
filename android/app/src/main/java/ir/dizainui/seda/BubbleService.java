package ir.dizainui.seda;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.IBinder;
import android.provider.Settings;
import android.widget.Toast;

/**
 * Standalone floating bubble: needs ONLY the overlay permission
 * (SYSTEM_ALERT_WINDOW), no AccessibilityService. This is the route that
 * works in Xiaomi Second Space, where Android's "Restricted setting"
 * blocks accessibility for sideloaded apps. Dictated text is committed
 * through the Seda keyboard when it is active, otherwise copied to the
 * clipboard with a small result card next to the bubble.
 *
 * Runs as a microphone foreground service so recording from the
 * background keeps working on modern Android.
 */
public class BubbleService extends Service {
    public static final String ACTION_STOP = "ir.dizainui.seda.STOP_BUBBLE";
    /** Settings changed bubble size/opacity/side: re-apply live. */
    public static final String ACTION_REFRESH = "ir.dizainui.seda.REFRESH_BUBBLE";
    private static final String CHANNEL = "seda_bubble";
    private static final int NOTIF_ID = 7;
    private static volatile boolean running;

    private BubbleController bubble;

    public static boolean isRunning() { return running; }

    @Override public IBinder onBind(Intent intent) { return null; }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null && ACTION_STOP.equals(intent.getAction())) {
            stopSelf();
            return START_NOT_STICKY;
        }
        if (intent != null && ACTION_REFRESH.equals(intent.getAction())) {
            if (bubble != null) bubble.refreshAppearance();
            return START_STICKY;
        }
        if (!Settings.canDrawOverlays(this)) {
            Toast.makeText(this, "اول اجازه‌ی نمایش روی برنامه‌های دیگر رو بده",
                    Toast.LENGTH_LONG).show();
            stopSelf();
            return START_NOT_STICKY;
        }
        startForegroundWithNotification();
        if (bubble == null) {
            // Inserter unused in standalone mode: BubbleController tries the
            // keyboard bridge first, then clipboard + result card.
            bubble = new BubbleController(this, text -> false, true);
        }
        bubble.show();
        running = true;
        new Thread(() -> {
            try { Transcriber.preload(this, History.lang(this)); } catch (Exception ignored) {}
        }, "seda-bubble-preload").start();
        return START_STICKY;
    }

    private void startForegroundWithNotification() {
        NotificationManager nm =
                (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        if (nm != null && nm.getNotificationChannel(CHANNEL) == null) {
            NotificationChannel ch = new NotificationChannel(
                    CHANNEL, "حباب شناور صدا", NotificationManager.IMPORTANCE_LOW);
            ch.setDescription("حباب میکروفون صدا روی برنامه‌ها");
            nm.createNotificationChannel(ch);
        }
        PendingIntent open = PendingIntent.getActivity(this, 0,
                new Intent(this, MainActivity.class),
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        PendingIntent stop = PendingIntent.getService(this, 1,
                new Intent(this, BubbleService.class).setAction(ACTION_STOP),
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        Notification notif = new Notification.Builder(this, CHANNEL)
                .setSmallIcon(android.R.drawable.ic_btn_speak_now)
                .setContentTitle("صدا آماده‌ست")
                .setContentText("حباب میکروفون روی صفحه‌ست؛ بزن یا نگه دار و حرف بزن")
                .setContentIntent(open)
                .setOngoing(true)
                .addAction(new Notification.Action.Builder(null, "خاموش کن", stop).build())
                .build();
        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(NOTIF_ID, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE);
        } else {
            startForeground(NOTIF_ID, notif);
        }
    }

    @Override public void onDestroy() {
        running = false;
        if (bubble != null) { bubble.destroy(); bubble = null; }
        super.onDestroy();
    }
}
