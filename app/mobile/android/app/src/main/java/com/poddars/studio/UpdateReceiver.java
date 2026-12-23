package com.poddars.studio;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInstaller;
import android.os.Build;

/** Receives the result of a self-update from PackageInstaller and passes it to the app. */
public class UpdateReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context ctx, Intent intent) {
        int st = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE);
        String msg = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE);
        UpdaterPlugin p = UpdaterPlugin.live;
        if (st == PackageInstaller.STATUS_PENDING_USER_ACTION) {
            Intent confirm = Build.VERSION.SDK_INT >= 33
                ? intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent.class)
                : intent.getParcelableExtra(Intent.EXTRA_INTENT);
            UpdaterPlugin.pendingConfirm = confirm;
            if (p != null) p.status("needs_tap", null);
        } else if (st == PackageInstaller.STATUS_SUCCESS) {
            if (p != null) p.status("success", null);
        } else {
            if (p != null) p.status("failed", msg == null ? ("status " + st) : msg);
        }
    }
}
