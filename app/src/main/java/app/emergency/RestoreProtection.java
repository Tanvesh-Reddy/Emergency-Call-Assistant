package app.emergency;

import android.content.*;

/** Restore only an explicit user choice, after user storage is available. */
public final class RestoreProtection extends BroadcastReceiver {
    @Override public void onReceive(Context context, Intent intent) {
        if (!Intent.ACTION_BOOT_COMPLETED.equals(intent.getAction())) return;
        Assistant app = (Assistant) context.getApplicationContext();
        if (app.enabled() && app.accessReady()) app.startProtection();
    }
}
