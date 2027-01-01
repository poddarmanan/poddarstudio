package com.poddars.studio;

import android.Manifest;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Build;
import com.getcapacitor.JSObject;
import com.getcapacitor.PermissionState;
import com.getcapacitor.Plugin;
import com.getcapacitor.PluginCall;
import com.getcapacitor.PluginMethod;
import com.getcapacitor.annotation.CapacitorPlugin;
import com.getcapacitor.annotation.Permission;
import com.getcapacitor.annotation.PermissionCallback;
import org.json.JSONObject;

/** The page tells this which PC and which key to use; the key stays in this app's private storage, where the page keeps it as well. */
@CapacitorPlugin(name = "Notify", permissions = @Permission(alias = "notes", strings = { Manifest.permission.POST_NOTIFICATIONS }))
public class NotifyPlugin extends Plugin {
    private static final String[] KINDS = { "mile", "day", "wait", "stop" };

    @PluginMethod
    public void setup(PluginCall call) {
        SharedPreferences p = Look.prefs(getContext()); SharedPreferences.Editor e = p.edit();
        String key = call.getString("key", ""); boolean other = !key.equals(p.getString("key", ""));
        e.putString("key", key).putString("topic", call.getString("topic", ""));
        if (!call.getString("url", "").isEmpty()) e.putString("url", call.getString("url", ""));
        int after = call.getInt("after", 0); if (after > 0 && (other || after > p.getInt("after", 0))) e.putInt("after", after);
        try { JSONObject k = new JSONObject(call.getString("kinds", "{}")); for (String x : KINDS) if (k.has(x)) e.putBoolean("k_" + x, k.optBoolean(x, true)); } catch (Exception x) { /* all on */ }
        e.apply(); LookJob.plan(getContext()); call.resolve();
    }

    @PluginMethod
    public void info(PluginCall call) {
        JSObject r = new JSObject(), k = new JSObject(); for (String x : KINDS) k.put(x, Look.prefs(getContext()).getBoolean("k_" + x, true));
        r.put("allowed", Look.allowed(getContext())); r.put("kinds", k); call.resolve(r);
    }

    @PluginMethod
    public void allow(PluginCall call) {
        if (Build.VERSION.SDK_INT >= 33 && getPermissionState("notes") != PermissionState.GRANTED) requestPermissionForAlias("notes", call, "answered"); else answered(call);
    }
    @PermissionCallback
    private void answered(PluginCall call) { JSObject r = new JSObject(); r.put("allowed", Look.allowed(getContext())); call.resolve(r); }

    @PluginMethod
    public void test(PluginCall call) { Look.show(getContext(), 1, "wait", "Notifications are on", "Milestones, the daily summary at 9 pm, and everything that waits for you."); call.resolve(); }

    /** Which notification was tapped to open the app, once. */
    @PluginMethod
    public void tapped(PluginCall call) {
        Intent i = getActivity().getIntent(); JSObject r = new JSObject(); r.put("n", i == null ? 0 : i.getIntExtra("note", 0)); if (i != null) i.removeExtra("note"); call.resolve(r);
    }
    @Override
    protected void handleOnNewIntent(Intent i) { super.handleOnNewIntent(i); getActivity().setIntent(i); }
}
