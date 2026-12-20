package app.emergency;

import android.Manifest;
import android.app.*;
import android.app.role.RoleManager;
import android.content.*;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.media.AudioManager;
import android.net.Uri;
import android.os.*;
import android.provider.BlockedNumberContract;
import android.provider.ContactsContract.PhoneLookup;
import android.telecom.*;
import android.telephony.*;
import android.util.Base64;
import java.nio.charset.StandardCharsets;
import java.time.*;
import java.util.*;
import javax.crypto.Mac;

public final class Assistant extends Application {
    SharedPreferences prefs;
    Handler worker;
    final Handler ui = new Handler(Looper.getMainLooper());
    private AndroidCallHistory history;
    Sound sound;
    PhoneService phone;
    Runnable refresh;
    int generation;
    static final String CHANNEL = "calls";

    @Override public void onCreate() {
        super.onCreate();
        prefs = getSharedPreferences("assistant", MODE_PRIVATE);
        HandlerThread thread = new HandlerThread("Local history");
        thread.start();
        worker = new Handler(thread.getLooper());
        sound = new Sound(this);
        NotificationChannel channel = new NotificationChannel(CHANNEL, "Phone calls",
                NotificationManager.IMPORTANCE_HIGH);
        channel.setSound(null, null);
        channel.setLockscreenVisibility(Notification.VISIBILITY_PRIVATE);
        notifications().createNotificationChannel(channel);
        worker.post(() -> {
            try { history(); } catch (Exception e) { reportError(); }
        });
    }

    NotificationManager notifications() { return getSystemService(NotificationManager.class); }
    boolean allowed(String permission) { return checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED; }
    boolean dialer() { return getSystemService(RoleManager.class).isRoleHeld(RoleManager.ROLE_DIALER); }
    boolean enabled() { return prefs.getBoolean("enabled", false); }
    boolean bridge() { return prefs.getBoolean("bridge", true); }
    boolean notified() {
        NotificationChannel channel = notifications().getNotificationChannel(CHANNEL);
        return notifications().areNotificationsEnabled() && channel != null
                && channel.getImportance() >= NotificationManager.IMPORTANCE_HIGH;
    }
    boolean fullScreen() { return Build.VERSION.SDK_INT < 34 || notifications().canUseFullScreenIntent(); }
    boolean useFullScreen() { return prefs.getBoolean(LaunchFlow.LOCK_ALERTS, true) && fullScreen(); }
    boolean silent() { return getSystemService(AudioManager.class).getRingerMode() == AudioManager.RINGER_MODE_SILENT; }
    String soundIssue() {
        if (notifications().getCurrentInterruptionFilter() != NotificationManager.INTERRUPTION_FILTER_ALL)
            return "Do Not Disturb or another sound filter is active";
        if (getSystemService(AudioManager.class).getStreamVolume(AudioManager.STREAM_MUSIC) == 0)
            return "Media volume is muted";
        return null;
    }
    boolean simEnabled() {
        return prefs.getBoolean("useSim", true) && allowed(Manifest.permission.READ_PHONE_STATE);
    }
    boolean contactsEnabled() {
        return prefs.getBoolean("useContacts", true) && allowed(Manifest.permission.READ_CONTACTS);
    }
    String protectionIssue() {
        if (!getPackageManager().hasSystemFeature(PackageManager.FEATURE_TELEPHONY)) return "Cellular calling unavailable";
        if (!notified()) return "Allow high-priority call notifications";
        if (!allowed(Manifest.permission.CALL_PHONE)) return "Allow phone calls";
        if (!dialer()) return "Set as default phone app";
        if (!prefs.getBoolean("heard", false)) return "Test the ring and confirm you heard it";
        if (prefs.getBoolean("fault", false)) return "Storage unavailable • clear history to retry";
        if (policy().mode == Policy.Mode.STUDY && entries("vip").isEmpty()) return "Add a VIP for Study mode";
        return soundIssue();
    }
    Policy policy() {
        return new Policy(Policy.Mode.values()[prefs.getInt("mode", 0)],
                prefs.getInt("short", 3), prefs.getInt("full", 5),
                prefs.getInt("start", 1320), prefs.getInt("end", 420),
                prefs.getBoolean("unknown", true));
    }
    static int minute() { return LocalTime.now().toSecondOfDay() / 60; }

    private AndroidCallHistory history() throws Exception {
        if (history == null) history = new AndroidCallHistory(this, bridge(), failure -> reportError());
        return history;
    }
    void reportError() {
        prefs.edit().putBoolean("fault", true).apply();
        ui.post(this::changed);
    }
    void changed() { if (refresh != null) refresh.run(); }

    void clear(boolean all, Runnable done) {
        generation++;
        sound.stop();
        if (all) prefs.edit().clear().apply();
        prefs.edit().remove("count").remove("date").apply();
        worker.post(() -> {
            try {
                if (all) sound.reset();
                if (history != null) {
                    history.close();
                    history = null;
                }
                java.nio.file.Path root = getNoBackupFilesDir().toPath();
                java.nio.file.Files.deleteIfExists(root.resolve("repeat-calls.bin"));
                java.nio.file.Files.deleteIfExists(root.resolve("repeat-calls.tmp"));
                history();
                prefs.edit().remove("fault").apply();
                ui.post(done);
            } catch (Exception e) { reportError(); }
        });
    }

    int today() {
        return LocalDate.now().toEpochDay() == prefs.getLong("date", -1) ? prefs.getInt("count", 0) : 0;
    }
    void counted() {
        prefs.edit().putInt("count", today() + 1).putLong("date", LocalDate.now().toEpochDay()).apply();
        changed();
    }

    String normalize(String raw, PhoneAccountHandle handle) {
        if (raw == null || !raw.matches("[+0-9 ()\\-./]+")) return null;
        TelephonyManager tm = getSystemService(TelephonyManager.class);
        if (handle != null && simEnabled()) {
            try {
                TelephonyManager sim = tm.createForPhoneAccountHandle(handle);
                if (sim != null) tm = sim;
            } catch (RuntimeException ignored) { /* use default SIM region */ }
        }
        String region = tm.getSimCountryIso();
        if (region == null || region.isEmpty()) region = tm.getNetworkCountryIso();
        if (region == null || region.isEmpty()) region = Locale.getDefault().getCountry();
        return PhoneNumberUtils.formatNumberToE164(raw, region.toUpperCase(Locale.ROOT));
    }

    private boolean saved(String number) {
        if (!contactsEnabled()) return false;
        Uri lookup = Uri.withAppendedPath(PhoneLookup.CONTENT_FILTER_URI, Uri.encode(number));
        try (Cursor c = getContentResolver().query(lookup, new String[]{PhoneLookup._ID}, null, null, null)) {
            return c != null && c.moveToFirst();
        } catch (RuntimeException e) { return false; }
    }

    Set<String> entries(String list) {
        return new TreeSet<>(prefs.getStringSet(list, Collections.emptySet()));
    }
    String token(String number) throws Exception {
        Mac m = Mac.getInstance("HmacSHA256");
        m.init(AndroidCallHistory.deviceKey());
        return Base64.encodeToString(m.doFinal(number.getBytes(StandardCharsets.UTF_8)), Base64.NO_WRAP);
    }
    boolean contains(String list, String key) {
        for (String entry : entries(list)) if (entry.startsWith(key + "|")) return true;
        return false;
    }
    void add(String list, String raw, String label, Runnable done) {
        int epoch = generation;
        worker.post(() -> {
            try {
                String number = normalize(raw, null);
                if (number == null) { ui.post(() -> toast("Use a valid number with its country code")); return; }
                String key = token(number);
                ui.post(() -> {
                    if (epoch != generation) return;
                    SharedPreferences.Editor edit = prefs.edit();
                    for (String name : new String[]{"vip", "block"}) {
                        Set<String> values = entries(name);
                        values.removeIf(s -> s.startsWith(key + "|"));
                        if (list.equals(name)) values.add(key + "|" + label + "  •••• " +
                                number.substring(Math.max(0, number.length() - 2)));
                        edit.putStringSet(name, values);
                    }
                    edit.apply();
                    done.run();
                });
            } catch (Exception e) { reportError(); }
        });
    }
    void toast(String text) {
        android.widget.Toast.makeText(this, text, android.widget.Toast.LENGTH_LONG).show();
    }

    // Only this worker reads contacts, queries the OS block list or accesses the keystore.
    void evaluate(long id, Call.Details d, java.util.function.Consumer<RepeatCalls.Alert> answer) {
        if (!enabled() || !dialer() || d.getHandlePresentation() != TelecomManager.PRESENTATION_ALLOWED
                || d.getHandle() == null || !"tel".equals(d.getHandle().getScheme())
                || d.getCallDirection() != Call.Details.DIRECTION_INCOMING) return;
        Policy rules = policy();
        int time = minute();
        int epoch = generation;
        worker.post(() -> {
            try {
                String number = normalize(d.getHandle().getSchemeSpecificPart(), d.getAccountHandle());
                if (number == null) return;
                String key = token(number);
                boolean vip = contains("vip", key);
                boolean blocked = contains("block", key)
                        || (Build.VERSION.SDK_INT >= 30 && d.getCallerNumberVerificationStatus()
                            == Connection.VERIFICATION_STATUS_FAILED)
                        || BlockedNumberContract.isBlocked(this, number);
                boolean known = !rules.unsaved && !vip && saved(number);
                if (!rules.admits(time, vip, known, blocked)) return;
                RepeatCalls.Alert result = history().ringing(id, number, rules, vip);
                if (result != RepeatCalls.Alert.NONE) ui.post(() -> {
                    if (epoch == generation && enabled() && dialer()) answer.accept(result);
                });
            } catch (Exception e) { reportError(); }
        });
    }
    void finished(long id, RepeatCalls.Outcome outcome) {
        worker.post(() -> {
            try { history().finish(id, outcome); } catch (Exception e) { reportError(); }
        });
    }
}
