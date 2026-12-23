package app.emergency;

import android.content.Intent;
import android.media.*;
import android.provider.Settings;
import android.widget.LinearLayout;
import java.time.LocalDateTime;

import static app.emergency.Screen.*;

/** A snapshot of current conditions. The playback test is a separate, user-initiated check. */
final class Bedtime {
    private final Main screen;
    private final Assistant app;

    Bedtime(Main screen) {
        this.screen = screen;
        app = screen.app;
    }

    static int outputLabel(int type) {
        switch (type) {
            case AudioDeviceInfo.TYPE_BLUETOOTH_A2DP:
            case AudioDeviceInfo.TYPE_BLUETOOTH_SCO:
            case AudioDeviceInfo.TYPE_BLE_HEADSET:
            case AudioDeviceInfo.TYPE_BLE_SPEAKER:
            case AudioDeviceInfo.TYPE_BLE_BROADCAST:
            case AudioDeviceInfo.TYPE_HEARING_AID: return R.string.bluetooth;
            case AudioDeviceInfo.TYPE_WIRED_HEADPHONES:
            case AudioDeviceInfo.TYPE_WIRED_HEADSET:
            case AudioDeviceInfo.TYPE_USB_HEADSET: return R.string.headphones;
            case AudioDeviceInfo.TYPE_BUILTIN_SPEAKER:
            case AudioDeviceInfo.TYPE_BUILTIN_SPEAKER_SAFE: return R.string.speaker;
            default: return R.string.other_device;
        }
    }

    private void item(LinearLayout box, String name, String detail, boolean ok, Runnable open) {
        LinearLayout row = screen.row(box);
        android.widget.ImageView state = screen.badge(row,ok ? R.drawable.ic_check : R.drawable.ic_warn,
                ok ? (screen.dark ? 0xff72dbb5 : 0xff08795c) : (screen.dark ? 0xffffc67c : 0xffa75417),32,18);
        state.setImportantForAccessibility(android.view.View.IMPORTANT_FOR_ACCESSIBILITY_YES);
        state.setContentDescription(screen.getString(ok ? R.string.status_ok : R.string.needs_attention));
        screen.gap(row,14);
        LinearLayout labels = screen.stack();
        row.addView(labels);
        screen.flex(labels);
        screen.text(labels,name,16,INK,true);
        screen.gap(labels,4);
        screen.text(labels,detail,14,MUTED,false);
        screen.glyph(row,R.drawable.ic_right,screen.inkColor(MUTED),17);
        row.setMinimumHeight(screen.dp(50));
        screen.tap(row,open,12);
    }

    void render() {
        AudioManager audio = app.getSystemService(AudioManager.class);
        Policy policy = app.policy();
        boolean live = app.live();
        boolean scheduled = app.scheduled(policy,LocalDateTime.now());
        String issue = app.protectionIssue();
        String audioIssue = app.soundIssue();
        String monitorIssue = audioIssue != null && audioIssue.equals(issue) ? null : issue;
        if (!app.storageAvailable()) monitorIssue = screen.getString(R.string.storage_issue);
        Readiness health = new Readiness(app);
        String output = health.route();
        boolean speaker = health.speaker, contacts = health.contacts;
        boolean unheard = !app.prefs.getBoolean("probeHeard",true);
        boolean empty = app.meeting() && app.entries("vip").isEmpty();
        String blocked = app.blockedMessage();
        String summary = !live ? screen.getString(R.string.monitor_off) : issue != null || !app.storageAvailable() ? screen.getString(R.string.check) :
                !scheduled ? screen.getString(R.string.outside_sleep) : !app.silent() && !app.meeting() ? screen.getString(R.string.standby) :
                !app.silent() || !health.heard() || !speaker || health.batteryRisk || blocked != null || empty || !contacts || app.muteCount() > 0 ? screen.getString(R.string.before_sleep) : screen.getString(R.string.checks_passed);
        LinearLayout hero = screen.card(screen.deep);
        screen.text(hero,summary,25,WHITE,true);
        screen.gap(hero,8);
        screen.text(hero,unheard ? screen.getString(R.string.repeat_test) :
                audioIssue != null ? screen.getString(R.string.adjust_sound) :
                screen.getString(health.heard() ? R.string.listen_test : R.string.retest),15,screen.pale,false);
        screen.gap(hero,14);
        if (audioIssue != null)
            screen.button(hero,screen.getString(R.string.settings),screen.pale,this::soundSettings);
        else screen.button(hero,screen.getString(R.string.background_sound),screen.pale,() -> screen.go(5));

        if (blocked != null) {
            LinearLayout notice = screen.card(WHITE);
            screen.text(notice,blocked,16,INK,true);
            screen.gap(notice,10);
            screen.button(notice,screen.getString(R.string.dismiss),screen.pale,() -> {
                app.clearBlocked();
                if (app.monitor != null) app.monitor.updateNotice();
                screen.draw();
            });
        }
        if (app.prefs.getBoolean("fault",false))
            screen.button(screen.root,screen.getString(R.string.retry_storage),screen.accent,app::retryStorage);
        LinearLayout box = screen.card(WHITE);
        item(box,screen.getString(R.string.protection),!live ? screen.getString(R.string.enable_monitor) : monitorIssue == null ? screen.getString(R.string.monitor_on) : monitorIssue,
                live && monitorIssue == null, () -> screen.go(app.prefs.getBoolean("fault",false) ? 3 :
                        policy.mode == Policy.Mode.STUDY && app.entries("vip").isEmpty() ? 2 : 5));
        screen.divider(box);
        item(box,screen.getString(R.string.mode_schedule),screen.description(policy),scheduled,() -> screen.go(1));
        screen.divider(box);
        if (empty) {
            item(box,screen.getString(R.string.vip),screen.getString(R.string.meeting_empty),false,() -> screen.go(2));
            screen.divider(box);
        }
        if (audioIssue != null && app.meeting() && !app.silent()) {
            item(box,screen.getString(R.string.silent),screen.getString(R.string.meeting_backup),false,this::soundSettings);
            screen.divider(box);
        }
        int volume = audio.getStreamVolume(AudioManager.STREAM_MUSIC);
        int maximum = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
        item(box,screen.getString(R.string.settings),audioIssue != null ? audioIssue : (app.silent() ? screen.getString(R.string.silent) :
                        screen.getString(app.meeting() ? R.string.meeting_backup : R.string.set_silent))
                        + "  ·  " + screen.getString(R.string.media) + " " + volume + " / " + maximum,
                audioIssue == null && app.silent(), this::soundSettings);
        screen.divider(box);
        item(box,screen.getString(R.string.audio),output + (speaker ? "" : " · " + screen.getString(R.string.check_route)),speaker,this::soundSettings);
        screen.divider(box);
        item(box,screen.getString(R.string.saved_callers),contacts ? screen.getString(R.string.contacts_ok) : screen.getString(R.string.skip_contacts),contacts,
                () -> screen.go(3));
        screen.divider(box);
        item(box,screen.getString(R.string.battery),app.batteryStatus(),!health.batteryRisk,() -> screen.go(5));
        if (app.muteCount() > 0) {
            screen.divider(box);
            item(box,screen.getString(R.string.mutes),screen.getString(R.string.review_mute),false,() -> screen.go(2));
        }
        screen.button(screen.root,screen.getString(R.string.check_again),screen.accent,screen::draw);
        screen.gap(screen.root,16);
        screen.section(screen.getString(R.string.diagnostic));
        box = screen.card(WHITE);
        screen.setting(box,"diagnostics",screen.getString(R.string.latest),
                screen.getString(R.string.diagnostic_hint), false);
        if (app.prefs.getBoolean("diagnostics",false)) {
            screen.gap(box,12);
            screen.text(box,app.lastDecision(),16,INK,true);
            screen.gap(box,8);
            screen.text(box,screen.getString(R.string.skipped_calls),14,MUTED,false);
        }
    }
    private void soundSettings() { screen.system(new Intent(Settings.ACTION_SOUND_SETTINGS)); }
}
