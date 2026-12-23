package app.emergency;

import android.content.*;

public final class Silence extends BroadcastReceiver {
    static final String MUTE = "app.emergency.MUTE";
    static final String STOP = "app.emergency.STOP";
    static final String QUIET = "app.emergency.QUIET";

    @Override public void onReceive(Context context, Intent intent) {
        Assistant app = (Assistant) context.getApplicationContext();
        if (STOP.equals(intent.getAction())) app.disableProtection();
        else if (MUTE.equals(intent.getAction()) && app.monitor != null)
            app.monitor.muteCaller(intent.getLongExtra("session",0));
        else if (QUIET.equals(intent.getAction()) && app.monitor != null)
            app.monitor.silence(intent.getLongExtra("session", 0));
    }
}
