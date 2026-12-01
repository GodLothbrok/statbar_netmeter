package com.ciater.netmeter;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.graphics.drawable.Icon;
import android.net.TrafficStats;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;
import android.os.SystemClock;

/**
 * Foreground service ringan: tiap 1 detik membaca TrafficStats, lalu menggambar
 * kecepatan ke bitmap kecil yang dipakai sebagai small icon notifikasi (muncul di statusbar).
 * Hemat sumber daya: berhenti saat layar mati, notifikasi hanya diperbarui jika teks berubah,
 * bitmap/Canvas/Paint dipakai ulang (tanpa alokasi besar per detik).
 */
public class NetMeterService extends Service {

    static final String CHANNEL_ID = "netmeter";
    static final String PREFS = "netmeter_prefs";
    static final String KEY_ENABLED = "enabled";
    static final String ACTION_STOP = "com.ciater.netmeter.STOP";
    static volatile boolean running;

    private static final int NOTIF_ID = 1;
    private static final int SIZE = 96; // px, cukup tajam untuk ikon statusbar 1440p

    private final Handler handler = new Handler(Looper.getMainLooper());
    private NotificationManager nm;
    private Notification.Builder builder;
    private Bitmap bitmap;
    private Canvas canvas;
    private Paint paint;

    private long lastRx, lastTx, lastTime;
    private String iconDown = "", iconUp = "";
    private boolean receiverRegistered;

    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            long now = SystemClock.elapsedRealtime();
            long rx = TrafficStats.getTotalRxBytes();
            long tx = TrafficStats.getTotalTxBytes();
            long dt = now - lastTime;
            if (dt > 0 && rx != TrafficStats.UNSUPPORTED && tx != TrafficStats.UNSUPPORTED) {
                long down = Math.max(0, (rx - lastRx) * 1000 / dt);
                long up = Math.max(0, (tx - lastTx) * 1000 / dt);
                update(down, up);
            }
            lastRx = rx;
            lastTx = tx;
            lastTime = now;
            handler.postDelayed(this, 1000);
        }
    };

    private final BroadcastReceiver screenReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context c, Intent i) {
            if (Intent.ACTION_SCREEN_OFF.equals(i.getAction())) {
                handler.removeCallbacks(tick);
            } else {
                startTicking();
            }
        }
    };

    @Override
    public void onCreate() {
        super.onCreate();
        nm = getSystemService(NotificationManager.class);
        // IMPORTANCE_LOW: ikon tampil di statusbar tanpa suara. (IMPORTANCE_MIN menyembunyikan ikon!)
        NotificationChannel ch = new NotificationChannel(
                CHANNEL_ID, "Meter kecepatan internet", NotificationManager.IMPORTANCE_LOW);
        ch.setShowBadge(false);
        nm.createNotificationChannel(ch);

        bitmap = Bitmap.createBitmap(SIZE, SIZE, Bitmap.Config.ARGB_8888);
        canvas = new Canvas(bitmap);
        paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        paint.setColor(Color.WHITE);
        paint.setTextAlign(Paint.Align.CENTER);
        paint.setTypeface(Typeface.create("sans-serif-condensed", Typeface.BOLD));
        paint.setTextSize(46f);

        PendingIntent open = PendingIntent.getActivity(this, 0,
                new Intent(this, MainActivity.class),
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        PendingIntent stop = PendingIntent.getService(this, 1,
                new Intent(this, NetMeterService.class).setAction(ACTION_STOP),
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);

        builder = new Notification.Builder(this, CHANNEL_ID)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setShowWhen(false)
                .setCategory(Notification.CATEGORY_SERVICE)
                .setContentIntent(open)
                .setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE)
                .addAction(new Notification.Action.Builder(
                        Icon.createWithResource(this, android.R.drawable.ic_menu_close_clear_cancel),
                        "Hentikan", stop).build());
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null && ACTION_STOP.equals(intent.getAction())) {
            getSharedPreferences(PREFS, MODE_PRIVATE).edit().putBoolean(KEY_ENABLED, false).apply();
            stopForeground(STOP_FOREGROUND_REMOVE);
            stopSelf();
            return START_NOT_STICKY;
        }
        try {
            startForeground(NOTIF_ID, buildNotification("--", "--", "Cebong Netmeter"));
        } catch (RuntimeException e) {
            stopSelf();
            return START_NOT_STICKY;
        }
        running = true;
        if (!receiverRegistered) {
            IntentFilter f = new IntentFilter(Intent.ACTION_SCREEN_OFF);
            f.addAction(Intent.ACTION_SCREEN_ON);
            registerReceiver(screenReceiver, f, Context.RECEIVER_NOT_EXPORTED);
            receiverRegistered = true;
        }
        PowerManager pm = getSystemService(PowerManager.class);
        if (pm.isInteractive()) startTicking();
        return START_STICKY;
    }

    private void startTicking() {
        handler.removeCallbacks(tick);
        lastRx = TrafficStats.getTotalRxBytes();
        lastTx = TrafficStats.getTotalTxBytes();
        lastTime = SystemClock.elapsedRealtime();
        handler.postDelayed(tick, 1000);
    }

    private void update(long down, long up) {
        String d = fmtShort(down);
        String u = fmtShort(up);
        if (d.equals(iconDown) && u.equals(iconUp)) return; // tidak berubah -> hemat CPU
        iconDown = d;
        iconUp = u;
        nm.notify(NOTIF_ID, buildNotification(d, u, "\u2193 " + fmtFull(down) + "    \u2191 " + fmtFull(up)));
    }

    private Notification buildNotification(String top, String bottom, String title) {
        bitmap.eraseColor(Color.TRANSPARENT);
        drawLine(top, 44f);
        drawLine(bottom, 92f);
        builder.setSmallIcon(Icon.createWithBitmap(bitmap)).setContentTitle(title);
        return builder.build();
    }

    private void drawLine(String s, float baseline) {
        paint.setTextScaleX(1f);
        float w = paint.measureText(s);
        if (w > SIZE) paint.setTextScaleX(SIZE / w);
        canvas.drawText(s, SIZE / 2f, baseline, paint);
    }

    /** Format ringkas untuk ikon: 512B, 1.2K, 345K, 1.2M, 12M. */
    static String fmtShort(long b) {
        if (b < 1000) return b + "B";
        long k10 = b * 10 / 1024;
        if (k10 < 100) return (k10 / 10) + "." + (k10 % 10) + "K";
        long k = b / 1024;
        if (k < 1000) return k + "K";
        long m10 = b * 10 / 1048576;
        if (m10 < 100) return (m10 / 10) + "." + (m10 % 10) + "M";
        return (b / 1048576) + "M";
    }

    /** Format lengkap untuk teks notifikasi. */
    static String fmtFull(long b) {
        if (b < 1024) return b + " B/s";
        if (b < 1048576) {
            long t = b * 10 / 1024;
            return (t / 10) + "." + (t % 10) + " KB/s";
        }
        long t = b * 100 / 1048576;
        long frac = t % 100;
        return (t / 100) + "." + (frac < 10 ? "0" : "") + frac + " MB/s";
    }

    @Override
    public void onDestroy() {
        handler.removeCallbacks(tick);
        if (receiverRegistered) {
            unregisterReceiver(screenReceiver);
            receiverRegistered = false;
        }
        running = false;
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
