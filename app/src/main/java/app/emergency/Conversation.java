package app.emergency;

import android.os.Bundle;
import android.telecom.*;
import android.view.KeyEvent;
import android.widget.LinearLayout;
import java.util.List;

@SuppressWarnings("deprecation")
public final class Conversation extends Screen {
    PhoneService service;
    boolean digits;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        service = app.phone;
        if (service == null) { finish(); return; }
        service.redraw = this::draw;
        draw();
    }
    @Override protected void onDestroy() {
        if (service != null) service.redraw = null;
        super.onDestroy();
    }
    private void silence() {
        service.onSilenceRinger();
        try { getSystemService(TelecomManager.class).silenceRinger(); }
        catch (SecurityException e) { app.toast("Check default Phone access"); }
    }
    @Override public boolean onKeyDown(int key, KeyEvent event) {
        if ((key == KeyEvent.KEYCODE_VOLUME_DOWN || key == KeyEvent.KEYCODE_VOLUME_UP)
                && service.sessions.keySet().stream().anyMatch(c -> c.getState() == Call.STATE_RINGING)) {
            silence();
            return true;
        }
        return super.onKeyDown(key, event);
    }
    void draw() {
        root.removeAllViews();
        if (service.sessions.isEmpty()) { finish(); return; }
        for (Call c : service.sessions.keySet()) {
            int state = c.getState();
            boolean ring = state == Call.STATE_RINGING;
            boolean active = state == Call.STATE_ACTIVE;
            boolean hold = state == Call.STATE_HOLDING;
            LinearLayout card = card(PINE);
            text(card, ring ? "Incoming call" : active ? "In call" : hold ? "On hold" :
                    state == Call.STATE_DISCONNECTED ? "Call ended" :
                    state == Call.STATE_SELECT_PHONE_ACCOUNT ? "Choose a SIM" : "Connecting", 16, MINT, true);
            gap(card, 12);
            Call.Details d = c.getDetails();
            String number = d.getHandle() != null && d.getHandlePresentation() == TelecomManager.PRESENTATION_ALLOWED
                    ? d.getHandle().getSchemeSpecificPart() : "Private caller";
            text(card, number, 24, WHITE, true);
            gap(card, 20);
            if (ring) {
                button(card, "Silence", MINT, this::silence);
                gap(card, 10);
                LinearLayout controls = row(card);
                flex(button(controls, "Decline", RED, () -> { silence(); c.reject(false, null); }));
                gap(controls, 10);
                flex(button(controls, "Answer", GREEN, () -> {
                    service.onSilenceRinger();
                    c.answer(VideoProfile.STATE_AUDIO_ONLY);
                }));
            } else {
                if (state == Call.STATE_SELECT_PHONE_ACCOUNT && d.getExtras() != null) {
                    List<PhoneAccountHandle> sims = d.getExtras().getParcelableArrayList(Call.AVAILABLE_PHONE_ACCOUNTS);
                    if (sims != null) for (PhoneAccountHandle sim : sims) {
                        PhoneAccount account = getSystemService(TelecomManager.class).getPhoneAccount(sim);
                        button(card, account == null ? "SIM " + (sims.indexOf(sim)+1) : account.getLabel().toString(),
                                MINT, () -> c.phoneAccountSelected(sim, false));
                        gap(card, 8);
                    }
                }
                if ((active || hold) && d.can(Call.Details.CAPABILITY_HOLD)) {
                    button(card, hold ? "Resume" : "Hold", MINT, () -> { if (hold) c.unhold(); else c.hold(); });
                    gap(card, 8);
                }
                button(card, "End call", RED, c::disconnect);
            }
            if (active) {
                CallAudioState audio = service.getCallAudioState();
                if (audio != null) {
                    boolean speaker = audio.getRoute() == CallAudioState.ROUTE_SPEAKER;
                    pair(root, audio.isMuted() ? "Unmute" : "Mute", () -> service.setMuted(!audio.isMuted()),
                            speaker ? "Earpiece" : "Speaker", () -> service.setAudioRoute(speaker ?
                                    CallAudioState.ROUTE_WIRED_OR_EARPIECE : CallAudioState.ROUTE_SPEAKER));
                }
                gap(root, 10);
                button(root, digits ? "Hide keypad" : "Keypad", WHITE, () -> { digits = !digits; draw(); });
                gap(root, 10);
                if (digits) keypad(root, digit -> {
                    c.playDtmfTone(digit);
                    app.ui.postDelayed(c::stopDtmfTone, 160);
                });
            }
        }
    }
}
