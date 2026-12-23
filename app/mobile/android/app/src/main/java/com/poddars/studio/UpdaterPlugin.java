package com.poddars.studio;

import android.app.PendingIntent;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.pm.PackageInstaller;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.provider.Settings;
import com.getcapacitor.JSObject;
import com.getcapacitor.Plugin;
import com.getcapacitor.PluginCall;
import com.getcapacitor.PluginMethod;
import com.getcapacitor.annotation.CapacitorPlugin;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;

/**
 * The app updates itself: downloads the new APK from our website and installs it with PackageInstaller.
 * On Android 12+ the install needs no tap once this app is its own "installer of record" (i.e. after the
 * first update it installed itself). Before that, Android shows its usual Install prompt once.
 */
@CapacitorPlugin(name = "Updater")
public class UpdaterPlugin extends Plugin {
    static UpdaterPlugin live;
    static Intent pendingConfirm;
    private File apk;

    @Override
    public void load() { live = this; }

    void status(String s, String msg) {
        JSObject o = new JSObject();
        o.put("status", s);
        if (msg != null) o.put("message", msg);
        notifyListeners("status", o, true);
    }

    private long myCode() {
        try {
            PackageInfo p = getContext().getPackageManager().getPackageInfo(getContext().getPackageName(), 0);
            return Build.VERSION.SDK_INT >= 28 ? p.getLongVersionCode() : p.versionCode;
        } catch (Exception e) { return 0; }
    }

    @PluginMethod
    public void info(PluginCall call) {
        JSObject r = new JSObject();
        boolean allowed = Build.VERSION.SDK_INT < 26 || getContext().getPackageManager().canRequestPackageInstalls();
        String installer = null;
        try {
            PackageManager pm = getContext().getPackageManager();
            installer = Build.VERSION.SDK_INT >= 30
                ? pm.getInstallSourceInfo(getContext().getPackageName()).getInstallingPackageName()
                : pm.getInstallerPackageName(getContext().getPackageName());
        } catch (Exception ignored) {}
        r.put("allowed", allowed);
        r.put("sdk", Build.VERSION.SDK_INT);
        r.put("versionCode", myCode());
        r.put("silent", Build.VERSION.SDK_INT >= 31 && getContext().getPackageName().equals(installer));
        r.put("installer", installer == null ? "" : installer);
        call.resolve(r);
    }

    /** Opens Android's "Install unknown apps" switch for this app (needed once). */
    @PluginMethod
    public void allow(PluginCall call) {
        try {
            Intent i = new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + getContext().getPackageName()));
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            getContext().startActivity(i);
            call.resolve();
        } catch (Exception e) { call.reject(String.valueOf(e.getMessage())); }
    }

    /** Downloads the APK and checks it really is a newer build of this app. */
    @PluginMethod
    public void download(PluginCall call) {
        String url = call.getString("url");
        if (url == null || !url.startsWith("https://")) { call.reject("bad url"); return; }
        new Thread(() -> {
            HttpURLConnection c = null;
            try {
                File dir = new File(getContext().getCacheDir(), "studio-update");
                dir.mkdirs();
                File f = new File(dir, "update.apk");
                if (f.exists()) f.delete();
                URL u = new URL(url);
                for (int hop = 0; hop < 5; hop++) {
                    c = (HttpURLConnection) u.openConnection();
                    c.setConnectTimeout(20000);
                    c.setReadTimeout(60000);
                    c.setInstanceFollowRedirects(false);
                    int code = c.getResponseCode();
                    if (code >= 300 && code < 400 && c.getHeaderField("Location") != null) { u = new URL(u, c.getHeaderField("Location")); c.disconnect(); continue; }
                    if (code != 200) throw new Exception("HTTP " + code);
                    break;
                }
                long total = c.getContentLengthLong(), got = 0;
                int lastPct = -1;
                try (InputStream in = c.getInputStream(); OutputStream out = new FileOutputStream(f)) {
                    byte[] buf = new byte[64 * 1024];
                    int n;
                    while ((n = in.read(buf)) > 0) {
                        out.write(buf, 0, n);
                        got += n;
                        if (total > 0) {
                            int pct = (int) (got * 100 / total);
                            if (pct != lastPct && pct % 5 == 0) { lastPct = pct; JSObject p = new JSObject(); p.put("pct", pct); notifyListeners("progress", p); }
                        }
                    }
                }
                PackageInfo pi = getContext().getPackageManager().getPackageArchiveInfo(f.getAbsolutePath(), 0);
                if (pi == null || !getContext().getPackageName().equals(pi.packageName)) throw new Exception("not our app");
                long code = Build.VERSION.SDK_INT >= 28 ? pi.getLongVersionCode() : pi.versionCode;
                if (code <= myCode()) throw new Exception("not newer");
                apk = f;
                JSObject r = new JSObject();
                r.put("versionName", pi.versionName);
                r.put("versionCode", code);
                call.resolve(r);
            } catch (Exception e) {
                call.reject(String.valueOf(e.getMessage()));
            } finally {
                if (c != null) c.disconnect();
            }
        }).start();
    }

    /** Installs the downloaded APK. Results arrive as "status" events: installing, needs_tap, success, failed. */
    @PluginMethod
    public void install(PluginCall call) {
        File f = apk;
        if (f == null || !f.exists()) { call.reject("nothing downloaded"); return; }
        new Thread(() -> {
            try {
                PackageInstaller pi = getContext().getPackageManager().getPackageInstaller();
                PackageInstaller.SessionParams p = new PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL);
                p.setAppPackageName(getContext().getPackageName());
                if (Build.VERSION.SDK_INT >= 31) p.setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED);
                int id = pi.createSession(p);
                try (PackageInstaller.Session s = pi.openSession(id)) {
                    try (InputStream in = new FileInputStream(f); OutputStream out = s.openWrite("base.apk", 0, f.length())) {
                        byte[] buf = new byte[64 * 1024];
                        int n;
                        while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
                        s.fsync(out);
                    }
                    Intent cb = new Intent(getContext(), UpdateReceiver.class);
                    int fl = PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 31 ? PendingIntent.FLAG_MUTABLE : 0);
                    PendingIntent pend = PendingIntent.getBroadcast(getContext(), id, cb, fl);
                    status("installing", null);
                    s.commit(pend.getIntentSender());
                }
                call.resolve();
            } catch (Exception e) {
                status("failed", String.valueOf(e.getMessage()));
                call.reject(String.valueOf(e.getMessage()));
            }
        }).start();
    }

    /** Shows Android's Install prompt when the system asked for a tap (first self-update only). */
    @PluginMethod
    public void confirm(PluginCall call) {
        Intent i = pendingConfirm;
        if (i == null) { call.reject("nothing to confirm"); return; }
        try {
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            getContext().startActivity(i);
            pendingConfirm = null;
            call.resolve();
        } catch (Exception e) { call.reject(String.valueOf(e.getMessage())); }
    }
}
