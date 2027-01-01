package com.poddars.studio;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.net.ConnectivityManager;
import android.net.Network;
import android.os.Build;
import android.os.IBinder;
import android.os.PowerManager;
import androidx.core.app.NotificationCompat;
import androidx.core.app.ServiceCompat;
import androidx.core.content.ContextCompat;
import java.net.HttpURLConnection;

/**
 * Keeps one quiet question open at the PC, so an alert arrives within seconds. The PC answers when there is news, or after 80 seconds, and the next
 * question follows. The phone sleeps in between; the answer wakes it. Android wants a small permanent notification for this.
 */
public class LiveService extends Service {
    private static final int ID = 2702;
    private static final Object bell = new Object();
    private volatile boolean on; private Thread loop; private PowerManager.WakeLock awake; private ConnectivityManager.NetworkCallback net; private Network last;

    static void start(Context c) {
        if (Look.prefs(c).getString("key", "").isEmpty() || !Look.allowed(c)) return;
        try { ContextCompat.startForegroundService(c, new Intent(c, LiveService.class)); } catch (Exception e) { /* not allowed from the background right now: the job looks instead */ }
    }
    /** Drops a connection that may be dead and asks again at once. */
    static void kick() {
        HttpURLConnection h = Look.open; if (h != null) try { h.disconnect(); } catch (Exception e) { /* gone already */ }
        synchronized (bell) { bell.notifyAll(); }
    }

    @Override
    public int onStartCommand(Intent i, int flags, int id) {
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationChannel ch = new NotificationChannel("live", "Connection to the studio", NotificationManager.IMPORTANCE_MIN); ch.setShowBadge(false);
            getSystemService(NotificationManager.class).createNotificationChannel(ch);
        }
        Notification n = new NotificationCompat.Builder(this, "live").setSmallIcon(R.drawable.ic_note).setColor(0xFF000000).setContentTitle("Instant alerts are on").setOngoing(true).setSilent(true).setShowWhen(false).setPriority(NotificationCompat.PRIORITY_MIN)
            .setContentIntent(PendingIntent.getActivity(this, ID, new Intent(this, MainActivity.class).setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP), PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE)).build();
        try { ServiceCompat.startForeground(this, ID, n, Build.VERSION.SDK_INT >= 34 ? ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE : 0); } catch (Exception e) { stopSelf(); return START_NOT_STICKY; }
        if (!on) {
            on = true; awake = ((PowerManager) getSystemService(POWER_SERVICE)).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "studio:live"); awake.setReferenceCounted(false);
            net = new ConnectivityManager.NetworkCallback() {
                @Override public void onAvailable(Network w) { boolean other = last != null && !last.equals(w), back = last == null; last = w; if (other) kick(); else if (back) synchronized (bell) { bell.notifyAll(); } }
                @Override public void onLost(Network w) { if (w.equals(last)) last = null; HttpURLConnection h = Look.open; if (h != null) new Thread(h::disconnect).start(); }
            };
            try { ((ConnectivityManager) getSystemService(CONNECTIVITY_SERVICE)).registerDefaultNetworkCallback(net); } catch (Exception e) { net = null; }
            loop = new Thread(this::live, "studio-live"); loop.start();
        }
        return START_STICKY;
    }

    private void live() {
        int bad = 0;
        while (on) {
            if (Look.prefs(this).getString("key", "").isEmpty()) { stopSelf(); return; }
            long t = System.currentTimeMillis(); boolean ok = Look.run(this, 80);
            awake.acquire(6000);                                   // long enough to show it and ask again
            bad = ok ? 0 : bad + 1; long rest = ok ? Math.max(200, 2500 - (System.currentTimeMillis() - t)) : Math.min(60000, 3000L << Math.min(bad, 6));
            synchronized (bell) { try { bell.wait(rest); } catch (InterruptedException e) { return; } }
        }
    }

    @Override
    public void onDestroy() {
        on = false; if (loop != null) loop.interrupt(); HttpURLConnection h = Look.open; if (h != null) new Thread(h::disconnect).start();
        if (net != null) try { ((ConnectivityManager) getSystemService(CONNECTIVITY_SERVICE)).unregisterNetworkCallback(net); } catch (Exception e) { /* never mind */ }
        if (awake != null && awake.isHeld()) awake.release();
        super.onDestroy();
    }
    @Override
    public IBinder onBind(Intent i) { return null; }
}
