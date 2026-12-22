package app.emergency;

import android.app.*;
import android.content.*;
import android.os.*;
import android.telephony.TelephonyManager;
import java.util.concurrent.atomic.AtomicLong;

import static android.telephony.TelephonyManager.*;

/**
 * User-started, visible monitor. Screening supplies a number but no end event.
 * Phone state supplies transitions but no number. Never guess between overlapping calls.
 * All state transitions are serialized on the main looper.
 */
public final class ProtectionService extends Service {
    private static final int NOTICE = 408;
    private static final long PROBE = -3;
    private static final AtomicLong IDS = new AtomicLong(SystemClock.elapsedRealtimeNanos());
    private final Handler timer = new Handler(Looper.getMainLooper());
    private Assistant app;
    private boolean registered, probing;
    private long lastCreation, audible, probeStarted;
    private Attempt current;

    private static final class Attempt {
        final long id = IDS.incrementAndGet();
        final long received = SystemClock.elapsedRealtime();
        String number, key;
        boolean ringing;
        Attempt(String number) { this.number = number; }
        boolean matches(String other) { return number != null && number.equals(other); }
    }

    private final BroadcastReceiver phone = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent event) {
            if (!ACTION_PHONE_STATE_CHANGED.equals(event.getAction())) return;
            if (!ready()) { shutDown(); return; }
            int state = app.callState();
            if (state != CALL_STATE_IDLE) {
                cancelProbe();
                app.sound.stop(-1);
                app.sound.stop(-2);
            }
            // A short answer may already be over by the time this broadcast arrives.
            if (current != null && current.ringing && EXTRA_STATE_OFFHOOK.equals(event.getStringExtra(EXTRA_STATE))) {
                finish(RepeatCalls.Outcome.ANSWERED);
                return;
            }
            checkCall();
        }
    };

    @Override public IBinder onBind(Intent intent) { return null; }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        app = (Assistant) getApplication();
        if (!app.enabled() || !app.accessReady()) {
            shutDown();
            return START_NOT_STICKY;
        }
        try {
            startForeground(NOTICE, notification());
            if (!registered) {
                IntentFilter filter = new IntentFilter(TelephonyManager.ACTION_PHONE_STATE_CHANGED);
                // PHONE_STATE is a protected system broadcast. Never read a number from an intent.
                if (Build.VERSION.SDK_INT >= 33) registerReceiver(phone, filter, RECEIVER_EXPORTED);
                else registerReceiver(phone, filter);
                registered = true;
            }
            app.monitor = this;
            app.ui.post(app::changed);
            return START_STICKY;
        } catch (RuntimeException denied) {
            app.startupFailed();
            shutDown();
            return START_NOT_STICKY;
        }
    }

    private boolean ready() {
        return registered && app.monitor == this && app.enabled() && app.accessReady();
    }

    private PendingIntent command(String action, long id) {
        Intent intent = new Intent(this, Silence.class).setAction(action).putExtra("session", id);
        return PendingIntent.getBroadcast(this, (int) id, intent,
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }

    private Notification notification() {
        PendingIntent open = PendingIntent.getActivity(this, 0, new Intent(this, Main.class),
                PendingIntent.FLAG_IMMUTABLE);
        Notification.Builder note = new Notification.Builder(this, Assistant.CHANNEL)
                .setContentTitle(audible == PROBE ? "Background sound test" :
                        audible != 0 ? getString(R.string.alert) : "Call protection on")
                .setContentText(probing ? "Waiting for the background check" :
                        "Your regular Phone app handles all calls")
                .setContentIntent(open).setSmallIcon(R.drawable.shield)
                .setCategory(Notification.CATEGORY_SERVICE).setVisibility(Notification.VISIBILITY_PRIVATE)
                .setOnlyAlertOnce(true).setOngoing(true);
        if (Build.VERSION.SDK_INT >= 31)
            note.setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE);
        if (audible != 0 || probing) {
            note.addAction(new Notification.Action.Builder(null, probing ? getString(R.string.cancel_test) : getString(R.string.quiet),
                    command(Silence.QUIET, probing ? PROBE : audible)).build());
        }
        note.addAction(new Notification.Action.Builder(null, getString(R.string.stop_button), command(Silence.STOP, 0)).build());
        if (audible > 0 && current != null && current.key != null)
            note.addAction(new Notification.Action.Builder(null, getString(R.string.mute_button),
                    command(Silence.MUTE, audible)).build());
        return note.build();
    }

    private void updateNotice() {
        if (registered && app.notified()) app.notifications().notify(NOTICE, notification());
    }

    void screen(String number, long created) {
        if (!ready()) { shutDown(); return; }
        cancelProbe();
        if (created > 0 && lastCreation == created && (current == null || current.matches(number))) return;
        lastCreation = created;
        if (current != null) {
            if (created == 0 && current.matches(number)) return;
            finish(RepeatCalls.Outcome.UNKNOWN);
            app.note("Overlapping calls. Caller could not be confirmed.");
            return;
        }
        if (number == null || number.isEmpty() || app.callState() == CALL_STATE_OFFHOOK) {
            app.note("Caller unavailable or another call in progress.");
            return;
        }
        current = new Attempt(number);
        checkCall();
    }

    private final Runnable verify = this::checkCall;

    private void checkCall() {
        timer.removeCallbacks(verify);
        Attempt attempt = current;
        if (attempt == null) return;
        if (!ready()) { shutDown(); return; }
        long age = SystemClock.elapsedRealtime() - attempt.received;
        int state = app.callState();
        if (state < 0 || age >= 120000 || (!attempt.ringing && age >= 3000)) {
            finish(RepeatCalls.Outcome.UNKNOWN);
            app.note("Call state timed out or could not be verified.");
            return;
        }
        if (state == CALL_STATE_OFFHOOK) {
            finish(RepeatCalls.Outcome.ANSWERED);
            return;
        }
        if (state == CALL_STATE_IDLE && attempt.ringing) {
            // Android exposes the same transition for a decline and a missed call.
            finish(RepeatCalls.Outcome.MISSED);
            return;
        }
        if (state == CALL_STATE_RINGING && !attempt.ringing) {
            attempt.ringing = true;
            app.evaluate(attempt.id, attempt.number, (key, alert, reason) -> {
                if (current != attempt || !ready()) return;
                attempt.key = key;
                if (reason != null) app.note(reason);
                else play(attempt, alert);
            });
        }
        // Audio may stop independently when silent mode or media settings change.
        if (audible == attempt.id && !app.sound.playing()) silence(attempt.id);
        // Cover a late/missing broadcast only while a screened call is pending or ringing.
        timer.postDelayed(verify, attempt.ringing ? 750 : 250);
    }

    private boolean canPlay(Attempt attempt) {
        return current == attempt && ready() && app.silent() && app.callState() == CALL_STATE_RINGING;
    }

    private void play(Attempt attempt, RepeatCalls.Alert alert) {
        if (!app.silent()) { app.note("Phone was in normal or vibrate mode."); return; }
        if (!canPlay(attempt)) return;
        String issue = app.soundIssue();
        if (issue != null) { app.note(issue); return; }
        if (app.sound.play(attempt.id, alert == RepeatCalls.Alert.SHORT, () -> canPlay(attempt))) {
            audible = attempt.id;
            app.counted();
            app.note(alert == RepeatCalls.Alert.SHORT ? "Brief playback started." : "Full playback started.");
            updateNotice();
            if (alert == RepeatCalls.Alert.SHORT) timer.postDelayed(() -> silence(attempt.id), RepeatCalls.SHORT_MS);
        } else app.note("Playback could not start.");
    }

    void muteCaller(long id) {
        if (id <= 0 || audible != id || current == null || current.id != id || current.key == null) return;
        app.mute(current.key);
        silence(id);
        app.note("Caller muted for 30 minutes.");
    }

    private void finish(RepeatCalls.Outcome result) {
        timer.removeCallbacks(verify);
        Attempt ended = current;
        current = null;
        if (ended == null) return;
        ended.number = null;
        silence(ended.id);
        if (ended.ringing) app.finished(ended.id, result);
        if (ended.ringing && result == RepeatCalls.Outcome.ANSWERED) app.note("Call answered. Repeat count reset.");
    }

    void silence(long id) {
        if (id == PROBE && probing) { cancelProbe(); return; }
        if (audible != id || id == 0) return;
        app.sound.stop(id);
        audible = 0;
        updateNotice();
    }

    // Explicit, one-shot user check. No fake phone event or entry in repeat-call history.
    boolean checking() { return probing; }

    void scheduleProbe() {
        if (!ready() || current != null || app.callState() != CALL_STATE_IDLE || probing) return;
        probing = true;
        probeStarted = SystemClock.elapsedRealtime();
        app.prefs.edit().remove("probeHeard").putString("probe", "Test interrupted. Run it again.").putLong("probeTime", System.currentTimeMillis()).apply();
        timer.postDelayed(probe, 10000);
        updateNotice();
        app.changed();
    }

    private final Runnable probe = () -> {
        if (!probing) return;
        probing = false;
        String result;
        if (!ready()) {
            saveProbe("Access changed. Review protection permissions.");
            shutDown();
            return;
        }
        if (SystemClock.elapsedRealtime() - probeStarted > 15000)
            result = "Check delayed by Android. Retry with the screen awake.";
        else if (app.visibleScreens != 0) result = "App was visible. Press Home during the countdown.";
        else if (app.callState() != CALL_STATE_IDLE || current != null) result = "Skipped during a call.";
        else if (app.soundIssue() != null) result = app.soundIssue();
        else if (app.sound.play(PROBE, true, () -> ready() && app.callState() == CALL_STATE_IDLE
                && app.visibleScreens == 0 && current == null)) {
            audible = PROBE;
            timer.postDelayed(() -> silence(PROBE), RepeatCalls.SHORT_MS);
            result = "Playback started in the background. Confirm you heard it.";
        } else result = "Android could not start playback.";
        saveProbe(result);
    };

    private void saveProbe(String result) {
        app.prefs.edit().putString("probe", result).putLong("probeTime", System.currentTimeMillis()).apply();
        updateNotice();
        app.ui.post(app::changed);
    }

    void cancelProbe() {
        timer.removeCallbacks(probe);
        if (probing) {
            probing = false;
            saveProbe("Test cancelled.");
        }
        silence(PROBE);
    }

    void cancelSession() {
        cancelProbe();
        finish(RepeatCalls.Outcome.UNKNOWN);
    }

    private void shutDown() {
        app.prefs.edit().putBoolean("enabled", false).apply();
        cancelSession();
        app.clear(false, false, app::changed);
        stopForeground(STOP_FOREGROUND_REMOVE);
        stopSelf();
    }

    @Override public void onDestroy() {
        if (registered) {
            registered = false;
            unregisterReceiver(phone);
        }
        timer.removeCallbacksAndMessages(null);
        if (app != null) {
            cancelSession();
            if (app.monitor == this) app.monitor = null;
            app.ui.post(app::changed);
        }
        super.onDestroy();
    }
}
