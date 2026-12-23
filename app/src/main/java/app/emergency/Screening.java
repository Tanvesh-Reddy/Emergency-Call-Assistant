package app.emergency;

import android.net.Uri;
import android.os.Build;
import android.telecom.Call;
import android.telecom.CallScreeningService;
import android.telecom.Connection;

/** Android binds this component on demand. All calls stay answerable in the Phone app. */
public final class Screening extends CallScreeningService {
    @Override public void onScreenCall(Call.Details details) {
        Assistant app = (Assistant) getApplication();
        if (details.getCallDirection() != Call.Details.DIRECTION_INCOMING) {
            if (app.monitor != null) app.monitor.cancelPendingMatch();
            return;
        }
        // Silence the native ringtone before doing any lookup. Only the monitor can
        // play the fifth-call exception after matching a VIP and confirming ringing.
        // Never request silence when the monitor or local caller rules are unavailable.
        // Storage has already been checked off the Telecom callback thread.
        boolean quiet = app.meeting() && app.live() && app.storageAvailable();
        respondToCall(details, new CallResponse.Builder().setSilenceCall(quiet).build());
        if (!app.enabled()) return;
        if (app.monitor == null) {
            app.note(R.string.missing_monitor);
            app.syncWidget();
            return;
        }
        if (app.meeting() && !quiet) {
            app.monitor.cancelPendingMatch();
            app.note(app.storageAvailable() ? R.string.permission_change : R.string.storage_issue);
            return;
        }
        Uri handle = details.getHandle();
        boolean failed = Build.VERSION.SDK_INT >= 30 &&
                details.getCallerNumberVerificationStatus() == Connection.VERIFICATION_STATUS_FAILED;
        String number = !failed && handle != null && "tel".equals(handle.getScheme())
                ? handle.getSchemeSpecificPart() : null;
        app.monitor.screen(number, details.getCreationTimeMillis());
    }
}
