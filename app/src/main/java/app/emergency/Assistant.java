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
import android.provider.ContactsContract.PhoneLookup;
import android.telephony.*;
import android.util.Base64;
import java.nio.charset.StandardCharsets;
import java.time.*;
import java.util.*;
import javax.crypto.Mac;

public class Assistant extends Application {
    SharedPreferences prefs;
    Handler worker;
    final Handler ui = new Handler(Looper.getMainLooper());
    private AndroidCallHistory history;
    Sound sound;
    ProtectionService monitor;
    int visibleScreens;
    Runnable refresh;
    int generation;
    static final String CHANNEL = "call_protection";

    @Override public void onCreate() {
        super.onCreate();
        prefs = getSharedPreferences("assistant", MODE_PRIVATE);
        // A previous dialer build never opted in to this role or its ongoing service.
        if (!prefs.getBoolean("companion", false)) {
            prefs.edit().putBoolean("companion", true).putBoolean("enabled", false)
                    .remove("heard").remove("accessReviewed").remove("lockAlerts").apply();
        }
        HandlerThread thread = new HandlerThread("Local history");
        thread.start();
        worker = new Handler(thread.getLooper());
        sound = new Sound(this);
        NotificationChannel channel = new NotificationChannel(CHANNEL, "Background protection",
                NotificationManager.IMPORTANCE_LOW);
        channel.setSound(null, null);
        channel.setLockscreenVisibility(Notification.VISIBILITY_PRIVATE);
        notifications().createNotificationChannel(channel);
        worker.post(() -> {
            try { history(); } catch (Exception e) { reportError(); }
        });
    }

    NotificationManager notifications() { return getSystemService(NotificationManager.class); }
    boolean allowed(String permission) { return checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED; }
    boolean screening() {
        return getSystemService(RoleManager.class).isRoleHeld(RoleManager.ROLE_CALL_SCREENING);
    }
    boolean accessReady() {
        return prefs.getBoolean("heard", false) && allowed(Manifest.permission.READ_PHONE_STATE)
                && notified() && screening();
    }
    boolean unrestricted() {
        return getSystemService(PowerManager.class).isIgnoringBatteryOptimizations(getPackageName());
    }
    boolean restricted() { return getSystemService(ActivityManager.class).isBackgroundRestricted(); }

    @SuppressWarnings("deprecation")
    int callState() {
        if (!allowed(Manifest.permission.READ_PHONE_STATE)) return -1;
        try { return getSystemService(TelephonyManager.class).getCallState(); }
        catch (RuntimeException unavailable) { return -1; }
    }

    String batteryStatus() {
        if (restricted()) return "Background activity restricted";
        return unrestricted() ? "Battery optimization off" : "Standard battery optimization";
    }

    void startProtection() {
        if (!accessReady()) return;
        prefs.edit().putBoolean("enabled", true).apply();
        try { startForegroundService(new Intent(this, ProtectionService.class)); }
        catch (RuntimeException denied) { startupFailed(); }
    }

    void startupFailed() {
        prefs.edit().putBoolean("enabled", false).apply();
        toast("Android could not start protection. Check battery and notification settings.");
        ui.post(this::changed);
    }

    void disableProtection() {
        prefs.edit().putBoolean("enabled", false).apply();
        stopService(new Intent(this, ProtectionService.class));
        clear(false, this::changed);
        ui.post(this::changed);
    }

    boolean enabled() { return prefs.getBoolean("enabled", false); }
    boolean bridge() { return prefs.getBoolean("bridge", true); }
    boolean notified() {
        NotificationChannel channel = notifications().getNotificationChannel(CHANNEL);
        return (Build.VERSION.SDK_INT < 33 || allowed(Manifest.permission.POST_NOTIFICATIONS))
                && notifications().areNotificationsEnabled() && channel != null
                && channel.getImportance() != NotificationManager.IMPORTANCE_NONE;
    }
    boolean silent() { return getSystemService(AudioManager.class).getRingerMode() == AudioManager.RINGER_MODE_SILENT; }
    String soundIssue() {
        if (notifications().getCurrentInterruptionFilter() != NotificationManager.INTERRUPTION_FILTER_ALL)
            return "Do Not Disturb or another sound filter is active";
        if (getSystemService(AudioManager.class).getStreamVolume(AudioManager.STREAM_MUSIC) == 0)
            return "Media volume is muted";
        return null;
    }
    boolean contactsEnabled() {
        return prefs.getBoolean("useContacts", true) && allowed(Manifest.permission.READ_CONTACTS);
    }
    String protectionIssue() {
        if (!getPackageManager().hasSystemFeature(PackageManager.FEATURE_TELEPHONY)) return "Cellular calling unavailable";
        if (!notified()) return "Allow protection notifications";
        if (!allowed(Manifest.permission.READ_PHONE_STATE)) return "Allow phone state access";
        if (!screening()) return "Choose Call Assistant for caller ID and spam";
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

    javax.crypto.SecretKey callerKey() throws Exception { return AndroidCallHistory.deviceKey(); }

    private AndroidCallHistory history() throws Exception {
        if (history == null) history = new AndroidCallHistory(this, callerKey(), bridge(), failure -> reportError());
        return history;
    }
    void reportError() {
        prefs.edit().putBoolean("fault", true).apply();
        ui.post(this::changed);
    }
    void changed() { if (refresh != null) refresh.run(); }

    void clear(boolean all, Runnable done) {
        generation++;
        if (monitor != null) monitor.cancelSession();
        if (all) stopService(new Intent(this, ProtectionService.class));
        sound.stop();
        if (all) prefs.edit().clear().putBoolean("companion", true).apply();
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

    String normalize(String raw) {
        if (raw == null || !raw.matches("[+0-9 ()\\-./]+")) return null;
        try {
            TelephonyManager tm = getSystemService(TelephonyManager.class);
            String region = tm.getSimCountryIso();
            if (region == null || region.isEmpty()) region = tm.getNetworkCountryIso();
            if (region == null || region.isEmpty()) region = Locale.getDefault().getCountry();
            return PhoneNumberUtils.formatNumberToE164(raw, region.toUpperCase(Locale.ROOT));
        } catch (RuntimeException missingMetadata) {
            // Without regional metadata, only trust an already international number.
            return raw.matches("\\+[1-9][0-9]{6,14}") ? raw : null;
        }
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
        m.init(callerKey());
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
                String number = normalize(raw);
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

    // The screening role does not grant system block-list or call-log access.
    void evaluate(long id, String raw, java.util.function.Consumer<RepeatCalls.Alert> answer) {
        Policy rules = policy();
        int time = minute();
        int epoch = generation;
        worker.post(() -> {
            try {
                String number = normalize(raw);
                if (number == null) return;
                String key = token(number);
                boolean vip = contains("vip", key);
                boolean blocked = contains("block", key);
                boolean known = !rules.unsaved && !vip && saved(number);
                if (!rules.admits(time, vip, known, blocked)) return;
                RepeatCalls.Alert result = history().ringing(id, number, rules, vip);
                if (result != RepeatCalls.Alert.NONE) ui.post(() -> {
                    if (epoch == generation && enabled() && accessReady()) answer.accept(result);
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
