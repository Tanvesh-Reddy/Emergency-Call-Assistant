package app.emergency;

import android.Manifest;
import android.content.Intent;
import android.media.*;
import android.os.Build;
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

    static String outputName(int type) {
        switch (type) {
            case AudioDeviceInfo.TYPE_BLUETOOTH_A2DP:
            case AudioDeviceInfo.TYPE_BLUETOOTH_SCO:
            case AudioDeviceInfo.TYPE_BLE_HEADSET:
            case AudioDeviceInfo.TYPE_BLE_SPEAKER:
            case AudioDeviceInfo.TYPE_BLE_BROADCAST:
            case AudioDeviceInfo.TYPE_HEARING_AID: return "Bluetooth audio";
            case AudioDeviceInfo.TYPE_WIRED_HEADPHONES:
            case AudioDeviceInfo.TYPE_WIRED_HEADSET:
            case AudioDeviceInfo.TYPE_USB_HEADSET: return "Headphones";
            case AudioDeviceInfo.TYPE_BUILTIN_SPEAKER:
            case AudioDeviceInfo.TYPE_BUILTIN_SPEAKER_SAFE: return "Phone speaker";
            default: return "Other audio device";
        }
    }

    private static String route(AudioManager audio) {
        try {
            if (Build.VERSION.SDK_INT >= 33) {
                java.util.List<AudioDeviceInfo> routes = audio.getAudioDevicesForAttributes(
                        new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
                                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build());
                if (!routes.isEmpty()) return outputName(routes.get(0).getType());
            }
        } catch (RuntimeException unavailable) { /* Some devices do not report the selected route. */ }
        try {
            for (AudioDeviceInfo device : audio.getDevices(AudioManager.GET_DEVICES_OUTPUTS)) {
                String name = outputName(device.getType());
                if (name.equals("Bluetooth audio") || name.equals("Headphones")) return name + " connected";
            }
        } catch (RuntimeException unavailable) { /* No additional permissions required. */ }
        return "Output unconfirmed";
    }

    private void item(LinearLayout box, String name, String detail, boolean ok, Runnable open) {
        LinearLayout row = screen.row(box);
        screen.text(row,ok ? "✓" : "!",19,ok ? GREEN : RED,true);
        screen.gap(row,14);
        LinearLayout labels = screen.stack();
        row.addView(labels);
        screen.flex(labels);
        screen.text(labels,name,16,INK,true);
        screen.gap(labels,4);
        screen.text(labels,detail,14,MUTED,false);
        screen.text(row,"  ›",21,MUTED,false);
        row.setMinimumHeight(screen.dp(50));
        row.setOnClickListener(v -> open.run());
    }

    void render() {
        AudioManager audio = app.getSystemService(AudioManager.class);
        Policy policy = app.policy();
        boolean live = app.enabled() && app.monitor != null && app.accessReady();
        boolean scheduled = app.scheduled(policy,LocalDateTime.now());
        String issue = app.protectionIssue();
        String output = route(audio);
        boolean speaker = output.equals("Phone speaker");
        boolean unheard = !app.prefs.getBoolean("probeHeard",true);
        boolean contacts = app.allowed(Manifest.permission.READ_CONTACTS)
                && (policy.unsaved || app.contactsEnabled() || policy.mode == Policy.Mode.STUDY);
        String summary = !live ? screen.getString(R.string.monitor_off) : issue != null ? screen.getString(R.string.check) :
                !scheduled ? "Outside Sleep hours" : !app.silent() ? screen.getString(R.string.standby) :
                unheard || !speaker || app.restricted() || !contacts || app.muteCount() > 0 ? "Review before sleep" : "Checks passed";
        LinearLayout hero = screen.card(PINE);
        screen.text(hero,summary,25,WHITE,true);
        screen.gap(hero,8);
        screen.text(hero,unheard ? "You reported no sound. Check your audio output and repeat the background test." :
                "Check the output and listen for the test. Android can still limit alerts during a call.",15,MINT,false);
        screen.gap(hero,14);
        screen.button(hero,screen.getString(R.string.background_sound),MINT,() -> screen.go(5));

        LinearLayout box = screen.card(WHITE);
        item(box,screen.getString(R.string.protection),!live ? "Start monitoring in Background" : issue == null ? screen.getString(R.string.monitor_on) : issue,
                live && issue == null, () -> screen.go(app.prefs.getBoolean("fault",false) ? 3 :
                        policy.mode == Policy.Mode.STUDY && app.entries("vip").isEmpty() ? 2 : 5));
        screen.divider(box);
        item(box,screen.getString(R.string.mode_schedule),screen.description(policy),scheduled,() -> screen.go(1));
        screen.divider(box);
        String audioIssue = app.soundIssue();
        int volume = audio.getStreamVolume(AudioManager.STREAM_MUSIC);
        int maximum = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
        item(box,screen.getString(R.string.settings),audioIssue != null ? audioIssue : (app.silent() ? "Silent" : "Set phone to silent")
                        + "  ·  Media " + volume + " / " + maximum,
                audioIssue == null && app.silent(), this::soundSettings);
        screen.divider(box);
        item(box,screen.getString(R.string.audio),output + (speaker ? "" : " · Check before sleeping"),speaker,this::soundSettings);
        screen.divider(box);
        item(box,screen.getString(R.string.saved_callers),contacts ? "Contacts access allowed" : "Some saved calls may be skipped",contacts,
                () -> screen.go(3));
        screen.divider(box);
        item(box,screen.getString(R.string.battery),app.batteryStatus(),!app.restricted(),() -> screen.go(5));
        if (app.muteCount() > 0) {
            screen.divider(box);
            item(box,screen.getString(R.string.mutes),"Review muted callers",false,() -> screen.go(2));
        }
        screen.button(screen.root,screen.getString(R.string.check_again),GREEN,screen::draw);
        screen.gap(screen.root,16);
        screen.section(screen.getString(R.string.diagnostic));
        box = screen.card(WHITE);
        screen.setting(box,"diagnostics",screen.getString(R.string.latest),
                "Keep one reason in memory without caller details. Clears overnight, on stop or when switched off.", false);
        if (app.prefs.getBoolean("diagnostics",false)) {
            screen.gap(box,12);
            screen.text(box,app.lastDecision(),16,INK,true);
            screen.gap(box,8);
            screen.text(box,"Calls Android skips cannot appear here.",14,MUTED,false);
        }
    }
    private void soundSettings() { screen.system(new Intent(Settings.ACTION_SOUND_SETTINGS)); }
}
