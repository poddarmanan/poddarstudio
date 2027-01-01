package com.poddars.studio;

import android.Manifest;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.os.Build;
import androidx.core.app.NotificationCompat;
import androidx.core.app.NotificationManagerCompat;
import androidx.core.content.ContextCompat;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.regex.Pattern;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Asks the PC what is new and shows it. Used by the quarter-hourly job while the app is closed. It finds the PC the same way the app does:
 * the last address first, then the newest one on ntfy.sh that is signed with this phone's own key. Nothing else ever gets the key.
 */
final class Look {
    private static final Pattern TUNNEL = Pattern.compile("https://[a-z0-9-]+\\.trycloudflare\\.com");
    static SharedPreferences prefs(Context c) { return c.getSharedPreferences("notify", Context.MODE_PRIVATE); }

    static volatile HttpURLConnection open;          // the question that is waiting for an answer right now
    static volatile long heard;                      // when the PC last answered

    /** True when the PC answered. With wait, the PC holds the question until there is news (or that many seconds passed). */
    static boolean run(Context c, int wait) {
        SharedPreferences p = prefs(c);
        String key = p.getString("key", ""), url = p.getString("url", "");
        if (key.isEmpty()) return true;
        int after = p.getInt("after", 0);
        try {
            JSONObject j = TUNNEL.matcher(url).matches() ? notes(url, key, after, wait) : null;
            if (j == null) {
                url = find(p.getString("topic", ""), key);
                if (url == null) return false;
                j = notes(url, key, after, 0);
                if (j == null) return false;
                p.edit().putString("url", url).apply();
            }
            heard = System.currentTimeMillis();
            int last = j.optInt("last", after);
            if (after > 0 && last > after) {
                JSONArray a = j.optJSONArray("notes");
                int from = a == null ? 0 : Math.max(0, a.length() - 6);          // after a long time away: the newest six, not forty
                for (int i = from; a != null && i < a.length(); i++) { JSONObject n = a.getJSONObject(i); if (n.optBoolean("push") && wanted(p, n.optString("kind"))) show(c, n.optInt("n"), n.optString("kind"), n.optString("title"), n.optString("body")); }
            }
            // the app may have read further in the meantime, or the list on the PC may have been started again
            p.edit().putInt("after", last < after ? last : Math.max(last, p.getInt("after", 0))).apply();
            return true;
        } catch (Exception e) { return false; }
    }

    private static boolean wanted(SharedPreferences p, String kind) {
        String k = kind.equals("mile") || kind.equals("day") ? kind : kind.equals("stop") ? "stop" : "wait";
        return p.getBoolean("k_" + k, true);
    }

    private static JSONObject notes(String url, String key, int after, int wait) {
        try { return new JSONObject(get(url + "/api/notes?after=" + after + (wait > 0 ? "&wait=" + wait : ""), key, wait)); } catch (Exception e) { return null; }
    }

    private static String find(String topic, String key) {
        if (!topic.matches("pds-[a-f0-9]{32}")) return null;
        String best = null; long at = 0;
        try {
            Mac m = Mac.getInstance("HmacSHA256"); m.init(new SecretKeySpec(key.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            for (String l : get("https://ntfy.sh/" + topic + "/json?poll=1&since=12h", null, 0).split("\n")) {
                try {
                    JSONObject x = new JSONObject(new JSONObject(l).getString("message")); String u = x.getString("url"); long t = x.getLong("at");
                    if (t <= at || !TUNNEL.matcher(u).matches()) continue;
                    StringBuilder h = new StringBuilder(); for (byte b : m.doFinal((u + "|" + t).getBytes(StandardCharsets.UTF_8))) h.append(String.format("%02x", b));
                    String s = h.toString(); boolean ok = s.equals(x.optString("sig")); JSONArray g = x.optJSONArray("g");
                    for (int i = 0; g != null && i < g.length(); i++) ok |= s.equals(g.optString(i));
                    if (ok) { best = u; at = t; }
                } catch (Exception e) { /* not ours */ }
            }
        } catch (Exception e) { return null; }
        return best;
    }

    private static String get(String u, String key, int wait) throws Exception {
        HttpURLConnection h = (HttpURLConnection) new URL(u).openConnection();
        h.setConnectTimeout(12000); h.setReadTimeout(15000 + wait * 1000); h.setInstanceFollowRedirects(false);
        if (key != null) h.setRequestProperty("Authorization", "Bearer " + key);
        if (wait > 0) open = h;
        try {
            if (h.getResponseCode() != 200) throw new Exception("HTTP " + h.getResponseCode());
            InputStream in = h.getInputStream(); ByteArrayOutputStream o = new ByteArrayOutputStream(); byte[] b = new byte[16384]; int n;
            while ((n = in.read(b)) > 0 && o.size() < 2000000) o.write(b, 0, n);
            return o.toString("UTF-8");
        } finally { if (open == h) open = null; h.disconnect(); }
    }

    static boolean allowed(Context c) {
        return (Build.VERSION.SDK_INT < 33 || ContextCompat.checkSelfPermission(c, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) && NotificationManagerCompat.from(c).areNotificationsEnabled();
    }

    static void show(Context c, int id, String kind, String title, String body) {
        if (!allowed(c)) return;
        String ch = kind.equals("mile") ? "mile" : kind.equals("day") ? "day" : kind.equals("stop") ? "stop" : "wait";
        if (Build.VERSION.SDK_INT >= 26) {
            String name = ch.equals("mile") ? "Milestones" : ch.equals("day") ? "Daily summary" : ch.equals("stop") ? "Problems" : "Waiting for you";
            c.getSystemService(NotificationManager.class).createNotificationChannel(new NotificationChannel(ch, name, NotificationManager.IMPORTANCE_HIGH));
        }
        Intent i = new Intent(c, MainActivity.class).setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP).putExtra("note", id);
        Notification n = new NotificationCompat.Builder(c, ch).setSmallIcon(R.drawable.ic_note).setColor(0xFF000000).setContentTitle(title).setContentText(body).setStyle(new NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_HIGH).setAutoCancel(true).setContentIntent(PendingIntent.getActivity(c, id, i, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE)).build();
        try { NotificationManagerCompat.from(c).notify(id, n); } catch (SecurityException e) { /* switched off a moment ago */ }
    }
    private Look() {}
}
