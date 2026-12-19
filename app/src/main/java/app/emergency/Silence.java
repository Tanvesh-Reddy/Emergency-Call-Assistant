package app.emergency;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Non-exported action. A stale notification must never silence another incoming call. */
public final class Silence extends BroadcastReceiver {
    @Override public void onReceive(Context context, Intent intent) {
        PhoneService service = ((Assistant) context.getApplicationContext()).phone;
        if (service == null) return;
        long id = intent.getLongExtra("session", -1L);
        for (PhoneService.Session s : service.sessions.values()) {
            if (id == s.id) {
                s.silenced = true;
                service.app.sound.stop(id);
                break;
            }
        }
    }
}
