package app.emergency;

import android.app.*;
import android.content.Intent;
import android.telecom.*;
import java.util.*;

@SuppressWarnings("deprecation")
public final class PhoneService extends InCallService {
    private static final int NOTICE = 208;
    private static long sequence;
    final Map<Call, Session> sessions = new LinkedHashMap<>();
    Assistant app;
    Runnable redraw;

    @Override public void onCreate() {
        super.onCreate();
        app = (Assistant) getApplication();
        app.phone = this;
    }

    final class Session extends Call.Callback {
        final long id = ++sequence;
        final Call call;
        boolean started, finished, silenced;
        Session(Call c) { call = c; }

        @Override public void onStateChanged(Call c, int state) {
            if (state == Call.STATE_RINGING && !started) {
                started = true;
                app.evaluate(id, c.getDetails(), alert -> {
                    if (!canPlay()) return;
                    if (app.sound.play(id, alert == RepeatCalls.Alert.SHORT, this::canPlay)) app.counted();
                    else app.toast("Check media volume and Do Not Disturb");
                });
            }
            if (state != Call.STATE_RINGING) app.sound.stop(id);
            if (state == Call.STATE_ACTIVE || state == Call.STATE_HOLDING) finish(RepeatCalls.Outcome.ANSWERED);
            if (state == Call.STATE_DISCONNECTED) disconnect();
            update();
        }
        boolean canPlay() {
            return sessions.containsKey(call) && !silenced && !finished && app.enabled()
                    && app.silent() && app.dialer() && app.prefs.getBoolean("heard", false)
                    && call.getState() == Call.STATE_RINGING;
        }
        void finish(RepeatCalls.Outcome outcome) {
            if (started && !finished) {
                finished = true;
                app.finished(id, outcome);
            }
        }
        void disconnect() {
            app.sound.stop(id);
            DisconnectCause cause = call.getDetails().getDisconnectCause();
            int code = cause == null ? DisconnectCause.UNKNOWN : cause.getCode();
            finish(code == DisconnectCause.MISSED ? RepeatCalls.Outcome.MISSED :
                    code == DisconnectCause.REJECTED ? RepeatCalls.Outcome.DECLINED : RepeatCalls.Outcome.UNKNOWN);
        }
    }

    @Override public void onCallAdded(Call c) {
        if (sessions.containsKey(c)) return;
        app.sound.stop();
        Session s = new Session(c);
        sessions.put(c, s);
        c.registerCallback(s);
        s.onStateChanged(c, c.getState());
        if (c.getState() != Call.STATE_RINGING || !app.notified()) onBringToForeground(false);
    }

    @Override public void onCallRemoved(Call c) {
        Session s = sessions.remove(c);
        if (s != null) { s.disconnect(); c.unregisterCallback(s); }
        update();
    }
    @Override public void onSilenceRinger() {
        for (Session s : sessions.values()) s.silenced = true;
        app.sound.stop();
    }
    Intent screen() {
        return new Intent(this, Conversation.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
    }
    @Override public void onBringToForeground(boolean keypad) { startActivity(screen()); }

    @Override public void onCallAudioStateChanged(CallAudioState state) {
        if (redraw != null) redraw.run();
    }

    void update() {
        if (redraw != null) redraw.run();
        boolean ringing = false, ongoing = false;
        for (Call c : sessions.keySet()) {
            ringing |= c.getState() == Call.STATE_RINGING;
            ongoing |= c.getState() != Call.STATE_DISCONNECTED;
        }
        if (!ongoing) { app.notifications().cancel(NOTICE); return; }
        PendingIntent open = PendingIntent.getActivity(this, 0, screen(), PendingIntent.FLAG_IMMUTABLE);
        Notification.Builder note = new Notification.Builder(this, Assistant.CHANNEL)
                .setSmallIcon(android.R.drawable.stat_sys_phone_call)
                .setCategory(Notification.CATEGORY_CALL).setOngoing(true)
                .setVisibility(Notification.VISIBILITY_PRIVATE)
                .setContentTitle(ringing ? "Incoming call" : "Call in progress")
                .setContentText(ringing ? "Tap to answer, silence or decline" : "Tap for call controls")
                .setContentIntent(open);
        if (ringing) {
            if (app.useFullScreen()) note.setFullScreenIntent(open, true);
            for (Session session : sessions.values()) {
                if (session.call.getState() != Call.STATE_RINGING) continue;
                Intent stop = new Intent(this, Silence.class).putExtra("session", session.id);
                PendingIntent action = PendingIntent.getBroadcast(this, (int) session.id, stop,
                        PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
                note.addAction(new Notification.Action.Builder(
                        android.graphics.drawable.Icon.createWithResource(this, android.R.drawable.ic_lock_silent_mode),
                        "Silence extra ring", action).build());
            }
        }
        app.notifications().notify(NOTICE, note.build());
    }

    @Override public void onDestroy() {
        for (Call c : new ArrayList<>(sessions.keySet())) onCallRemoved(c);
        app.phone = null;
        super.onDestroy();
    }
}
