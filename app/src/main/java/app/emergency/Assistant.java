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

    private final SharedPreferences.OnSharedPreferenceChangeListener widgetUpdates = (p, key) -> {
        if (key == null || key.equals("enabled")) worker.post(() -> ProtectionWidget.sync(this));
    };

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
        prefs.registerOnSharedPreferenceChangeListener(widgetUpdates);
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
        clear(false, false, this::changed);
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
    // A sleep interval belongs to the day on which it starts, including after midnight.
    boolean scheduled(Policy policy, LocalDateTime now) {
        if (policy.mode != Policy.Mode.SLEEP) return true;
        int minute = now.toLocalTime().toSecondOfDay() / 60;
        if (!policy.active(minute)) return false;
        if (policy.start > policy.end && minute < policy.end) now = now.minusDays(1);
        int bit = 1 << (now.getDayOfWeek().getValue() - 1);
        return (prefs.getInt("days",127) & bit) != 0;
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

    void clear(boolean all, Runnable done) { clear(all, true, done); }

    void clear(boolean all, boolean resetTotals, Runnable done) {
        generation++;
        if (monitor != null) monitor.cancelSession();
        if (all) stopService(new Intent(this, ProtectionService.class));
        sound.stop();
        if (all) prefs.edit().clear().putBoolean("companion", true).putBoolean("enabled",false).apply();
        if (resetTotals) prefs.edit().remove("count").remove("date").remove("probe").remove("probeTime")
                .remove("probeHeard").apply();
        forgetDecision();
        mutes.clear();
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
        add(list, raw, label, 3, 5, done);
    }
    void add(String list, String raw, String label, int brief, int full, Runnable done) {
        int epoch = generation;
        worker.post(() -> {
            try {
                String number = normalize(raw);
                if (number == null) { ui.post(() -> toast("Use a valid number with its country code")); return; }
                String key = token(number);
                ui.post(() -> {
                    if (epoch != generation) return;
                    SharedPreferences.Editor edit = prefs.edit();
                    for (String name : new String[]{"vip", "block", "custom"}) {
                        Set<String> values = entries(name);
                        values.removeIf(s -> s.startsWith(key + "|"));
                        if (list.equals(name)) values.add(key + "|" +
                                ("custom".equals(list) ? brief + "|" + full + "|" : "") + label + "  •••• " +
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

    // Only one anonymous reason, held in memory until the date changes or monitoring stops.
    private String reason;
    private LocalDate reasonDay;
    void forgetDecision() { reason = null; reasonDay = null; }
    String lastDecision() {
        if (!LocalDate.now().equals(reasonDay)) forgetDecision();
        return reason == null ? "No recent call decision available." : reason;
    }
    void note(String message) {
        if (!prefs.getBoolean("diagnostics",false)) return;
        reasonDay = LocalDate.now();
        reason = message;
        changed();
    }

    // No phone numbers or mute records are written to disk. Expiry uses monotonic time.
    private final Map<String,Long> mutes = new java.util.concurrent.ConcurrentHashMap<>();
    void mute(String key) {
        long until = SystemClock.elapsedRealtime() + 30 * 60000L;
        mutes.put(key,until);
        ui.postDelayed(() -> { if (mutes.remove(key,until)) changed(); },30 * 60000L);
        changed();
    }
    boolean muted(String key) {
        Long end = mutes.get(key);
        return end != null && end > SystemClock.elapsedRealtime();
    }
    int muteCount() {
        mutes.values().removeIf(end -> end <= SystemClock.elapsedRealtime());
        return mutes.size();
    }
    void undoMutes() { mutes.clear(); changed(); }

    private Policy thresholds(String key, Policy base) {
        for (String entry : entries("custom")) {
            if (!entry.startsWith(key + "|")) continue;
            String[] fields = entry.split("[|]",4);
            if (fields.length == 4) {
                try {
                    return new Policy(base.mode, Integer.parseInt(fields[1]), Integer.parseInt(fields[2]),
                            base.start, base.end, base.unsaved);
                } catch (IllegalArgumentException invalid) { return base; }
            }
        }
        return base;
    }

    interface Decision { void receive(String key, RepeatCalls.Alert alert, String reason); }

    void evaluate(long id, String raw, Decision answer) {
        Policy base = policy();
        LocalDateTime now = LocalDateTime.now();
        int epoch = generation;
        worker.post(() -> {
            try {
                String number = normalize(raw);
                String key = number == null ? null : token(number);
                RepeatCalls.Alert alert = RepeatCalls.Alert.NONE;
                String why;
                if (key == null) why = "No usable caller number.";
                else {
                    boolean vip = contains("vip",key);
                    Policy rules = thresholds(key, base);
                    if (contains("block", key)) why = "Caller is on the exclusion list.";
                    else if (muted(key)) why = "Temporary mute is active.";
                    else if (!scheduled(rules, now)) why = "Outside the Sleep schedule.";
                    else if (rules.mode == Policy.Mode.STUDY && !vip) why = "Study mode allows only VIPs.";
                    else if (!rules.unsaved && !vip && !saved(number)) why = "Saved contact required.";
                    else why = null;
                    if (why != null) history().watchForAnswer(id, number);
                    else {
                        alert = history().ringing(id,number,rules,vip);
                        if (alert == RepeatCalls.Alert.NONE) why = "Waiting for more calls within 15 minutes.";
                    }
                }
                final String explanation = why;
                final RepeatCalls.Alert result = alert;
                ui.post(() -> {
                    if (epoch == generation && enabled() && accessReady()) answer.receive(key,result,explanation);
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
