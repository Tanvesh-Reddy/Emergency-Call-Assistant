package app.emergency;

import android.Manifest;
import android.content.SharedPreferences;
import android.media.*;
import android.os.Build;

/** Snapshot for the dashboard, service notification and Bedtime check. No device identifiers. */
final class Readiness {
    private final Assistant app;
    final int volume, output;
    final boolean connectedOnly, batteryRisk, contacts, speaker;
    private final String tone;

    Readiness(Assistant app) {
        this.app = app;
        AudioManager audio = app.getSystemService(AudioManager.class);
        volume = audio.getStreamVolume(AudioManager.STREAM_MUSIC);
        tone = app.sound.name();
        int route = selectedRoute(audio);
        connectedOnly = route == 0;
        output = connectedOnly ? connectedOutput(audio) : route;
        speaker = output == R.string.speaker;
        batteryRisk = app.restricted() || app.savingPower();
        Policy policy = app.policy();
        contacts = app.allowed(Manifest.permission.READ_CONTACTS)
                && (policy.unsaved || app.contactsEnabled() || policy.vipOnly());
    }

    private static int selectedRoute(AudioManager audio) {
        if (Build.VERSION.SDK_INT >= 33) {
            try {
                int result = 0;
                for (AudioDeviceInfo device : audio.getAudioDevicesForAttributes(
                        new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
                                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())) {
                    result = Bedtime.outputLabel(device.getType());
                    if (result != R.string.speaker) break;
                }
                return result;
            } catch (RuntimeException unavailable) { /* Try connected outputs below. */ }
        }
        return 0;
    }

    private static int connectedOutput(AudioManager audio) {
        try {
            for (AudioDeviceInfo device : audio.getDevices(AudioManager.GET_DEVICES_OUTPUTS)) {
                int label = Bedtime.outputLabel(device.getType());
                if (label == R.string.bluetooth || label == R.string.headphones) return label;
            }
        } catch (RuntimeException unavailable) { /* Output unconfirmed. */ }
        return R.string.output_unknown;
    }

    String route() {
        if (!connectedOnly || output == R.string.output_unknown) return app.text(output);
        return Language.context(app).getString(R.string.connected,app.text(output));
    }

    // Stable resource name, never a numerical resource ID or a hardware address.
    private String routeKey() {
        return (connectedOnly ? "connected/" : "active/") + app.getResources().getResourceEntryName(output);
    }

    void recordOutput(SharedPreferences.Editor edit) {
        edit.putString("probeRoute",routeKey()).putInt("probeVolume",volume).putString("probeTone",tone);
    }

    boolean currentProbe() {
        SharedPreferences p = app.prefs;
        long age = System.currentTimeMillis() - p.getLong("probeTime",0);
        return app.probeStarted() && age >= 0 && age < 86_400_000L
                && volume == p.getInt("probeVolume",-1)
                && tone.equals(p.getString("probeTone",""))
                && routeKey().equals(p.getString("probeRoute",""));
    }

    boolean heard() { return currentProbe() && app.prefs.getBoolean("probeHeard",false); }

    String warning() {
        if (!app.storageAvailable()) return app.text(R.string.storage_issue);
        String issue = app.protectionIssue();
        if (issue != null) return issue;
        String blocked = app.blockedMessage();
        if (blocked != null) return blocked;
        if (app.meeting() && !app.silent()) return app.text(R.string.meeting_backup);
        if (app.meeting() && app.entries("vip").isEmpty()) return app.text(R.string.meeting_empty);
        if (!contacts) return app.text(R.string.skips_saved);
        if (batteryRisk) return app.batteryStatus();
        if (!speaker && output != R.string.output_unknown)
            return route() + " · " + app.text(R.string.check_route);
        if (!app.prefs.getBoolean("probeHeard",true)) return app.text(R.string.unheard);
        if (app.prefs.contains("probe") && !heard()) return app.text(R.string.retest);
        return null;
    }
}
