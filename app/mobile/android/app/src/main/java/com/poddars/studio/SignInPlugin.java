package com.poddars.studio;

import android.content.Intent;
import android.net.Uri;
import com.getcapacitor.JSObject;
import com.getcapacitor.Plugin;
import com.getcapacitor.PluginCall;
import com.getcapacitor.PluginMethod;
import com.getcapacitor.annotation.CapacitorPlugin;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;

/**
 * Google finishes a sign-in by opening http://127.0.0.1:port on the device it happened on. This waits there, takes the
 * answer and hands it to the app, which passes it to the PC. It only listens on this phone, and only during a sign-in.
 */
@CapacitorPlugin(name = "SignIn")
public class SignInPlugin extends Plugin {
    private ServerSocket server;

    @PluginMethod
    public void listen(PluginCall call) {
        try {
            close();
            final ServerSocket s = new ServerSocket(0, 5, InetAddress.getByName("127.0.0.1"));
            s.setSoTimeout(60 * 1000);
            server = s;
            new Thread(() -> serve(s)).start();
            JSObject r = new JSObject();
            r.put("port", s.getLocalPort());
            call.resolve(r);
        } catch (Exception e) { call.reject(String.valueOf(e.getMessage())); }
    }

    /** Google does not allow sign-in inside an app's own window, so it opens in the phone's browser. */
    @PluginMethod
    public void open(PluginCall call) {
        String url = call.getString("url", "");
        if (!url.startsWith("https://accounts.google.com/")) { call.reject("bad url"); return; }
        try {
            Intent i = new Intent(Intent.ACTION_VIEW, Uri.parse(url));
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            getContext().startActivity(i);
            call.resolve();
        } catch (Exception e) { call.reject(String.valueOf(e.getMessage())); }
    }

    private void close() { try { if (server != null) server.close(); } catch (Exception ignored) {} server = null; }

    private void serve(ServerSocket s) {
        long end = System.currentTimeMillis() + 30 * 60 * 1000;
        try {
            while (!s.isClosed() && System.currentTimeMillis() < end) {
                try (Socket c = s.accept()) {
                    c.setSoTimeout(800);
                    String line = new BufferedReader(new InputStreamReader(c.getInputStream(), "UTF-8")).readLine();
                    String path = line == null ? "" : line.split(" ").length > 1 ? line.split(" ")[1] : "";
                    int q = path.indexOf('?');
                    boolean mine = q >= 0 && path.contains("state=") && (path.contains("code=") || path.contains("error="));
                    String html = mine
                        ? "<!DOCTYPE html><meta name=viewport content='width=device-width'><body style='background:#000;color:#fff;font:700 22px system-ui;padding:48px 24px'><p>Done.</p><p><a style='display:block;background:#fff;color:#000;padding:20px;border-radius:99px;text-align:center;text-decoration:none' href='poddarsstudio://back'>Back to Poddars Studio</a></p><script>location.href='poddarsstudio://back'</script>"
                        : "";
                    byte[] b = html.getBytes("UTF-8");
                    c.getOutputStream().write(("HTTP/1.1 " + (mine ? "200 OK" : "404 Not Found") + "\r\nContent-Type: text/html; charset=utf-8\r\nReferrer-Policy: no-referrer\r\nCache-Control: no-store\r\nContent-Length: " + b.length + "\r\nConnection: close\r\n\r\n").getBytes("UTF-8"));
                    c.getOutputStream().write(b);
                    c.getOutputStream().flush();
                    if (mine) {
                        JSObject o = new JSObject();
                        o.put("query", path.substring(q + 1));
                        notifyListeners("back", o, true);
                        break;
                    }
                } catch (java.net.SocketTimeoutException e) {
                    if (s != server) break;
                } catch (java.io.IOException e) {
                    if (s.isClosed()) break;
                }
            }
        } finally { try { s.close(); } catch (Exception ignored) {} }
    }

    @Override
    protected void handleOnDestroy() { close(); }
}
