package app.emergency;

import android.net.Uri;
import android.os.Build;
import android.telecom.Call;
import android.telecom.CallScreeningService;
import android.telecom.Connection;

/** Android binds this component on demand. It never rejects, silences or redirects the call. */
public final class Screening extends CallScreeningService {
    @Override public void onScreenCall(Call.Details details) {
        if (details.getCallDirection() != Call.Details.DIRECTION_INCOMING) return;
        // Answer Telecom before contact lookup, disk I/O or audio work.
        respondToCall(details, new CallResponse.Builder().build());
        Assistant app = (Assistant) getApplication();
        if (!app.enabled()) return;
        if (app.monitor == null) {
            app.note("Protection monitor was stopped. Open Background to restart.");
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
