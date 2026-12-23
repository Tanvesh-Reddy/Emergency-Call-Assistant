package app.emergency;

import android.content.*;

/** Restore only an explicit user choice, after user storage is available. */
public final class RestoreProtection extends BroadcastReceiver {
    @Override public void onReceive(Context context, Intent intent) {
        String action = intent.getAction();
        if (!Intent.ACTION_BOOT_COMPLETED.equals(action) && !Intent.ACTION_MY_PACKAGE_REPLACED.equals(action)) return;
        Assistant app = (Assistant) context.getApplicationContext();
        if (app.enabled() && app.accessReady()) app.startProtection();
    }
}
