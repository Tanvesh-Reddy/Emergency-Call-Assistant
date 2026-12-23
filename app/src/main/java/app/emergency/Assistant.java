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
    volatile ProtectionService monitor;
    private volatile boolean storageChecked;
    private boolean retrying;
    private int blockedReason;
    private LocalDate blockedDay;
    int visibleScreens;
    Runnable refresh;
    int generation;
    static final String CHANNEL = "call_protection";

    private final SharedPreferences.OnSharedPreferenceChangeListener widgetUpdates = (p, key) -> {
        if (key == null || key.equals("enabled") || key.equals(Palette.KEY) || key.equals("mode")
                || key.equals("fault")) syncWidget();
        if (monitor != null && ("vip".equals(key) || "unknown".equals(key) || "useContacts".equals(key)))
            monitor.updateNotice();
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
        updateChannel();
        worker.post(this::checkStorage);
    }

    private void updateChannel() {
        NotificationChannel channel = new NotificationChannel(CHANNEL, text(R.string.channel),
                NotificationManager.IMPORTANCE_LOW);
        channel.setSound(null, null);
        channel.setLockscreenVisibility(Notification.VISIBILITY_PRIVATE);
        notifications().createNotificationChannel(channel);
    }

    String text(int id) { return Language.context(this).getString(id); }

    @Override public void onConfigurationChanged(android.content.res.Configuration config) {
        super.onConfigurationChanged(config);
        if (worker != null) refreshLanguage();
    }

    void refreshLanguage() {
        updateChannel();
        if (monitor != null) monitor.updateNotice();
        worker.post(() -> ProtectionWidget.sync(this));
    }

    // Before v0.7 the probe stored its English message. New builds keep a stable
    // resource name so the result can be read in any supported language.
    private int probeId() {
        String saved = prefs.getString("probe", "");
        android.content.res.Resources res = getResources();
        for (int id : PROBE_MESSAGES)
            if (res.getResourceEntryName(id).equals(saved)) return id;
        android.content.res.Resources legacy = Language.withLocale(this, Locale.ENGLISH).getResources();
        for (int id : PROBE_MESSAGES) if (legacy.getString(id).equals(saved)) return id;
        return R.string.interrupted;
    }
    private static final int[] PROBE_MESSAGES = {
        R.string.interrupted, R.string.permission_change, R.string.delayed, R.string.visible_app,
        R.string.in_call, R.string.background_started, R.string.background_failed,
        R.string.cancelled, R.string.muted_media, R.string.dnd
    };
    boolean probeStarted() { return probeId() == R.string.background_started; }
    String probeMessage() { return text(probeId()); }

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

    boolean savingPower() { return getSystemService(PowerManager.class).isPowerSaveMode(); }

    String batteryStatus() {
        if (restricted()) return text(R.string.restricted);
        if (savingPower()) return text(R.string.power_saver);
        return unrestricted() ? text(R.string.unoptimized) : text(R.string.optimized);
    }

    void startProtection() {
        if (!accessReady()) return;
        prefs.edit().putBoolean("enabled", true).apply();
        try { startForegroundService(new Intent(this, ProtectionService.class)); }
        catch (RuntimeException denied) { startupFailed(); }
    }

    void startupFailed() {
        prefs.edit().putBoolean("enabled", false).apply();
        toast(text(R.string.start_failed));
        ui.post(this::changed);
    }

    void disableProtection() {
        prefs.edit().putBoolean("enabled", false).apply();
        stopService(new Intent(this, ProtectionService.class));
        clear(false, false, this::changed);
        ui.post(this::changed);
    }

    boolean live() { return enabled() && monitor != null && accessReady(); }
    void syncWidget() { worker.post(() -> ProtectionWidget.sync(this)); }

    // One anonymous playback warning, kept only for this process and day.
    void blocked(int issue) {
        blockedReason = issue;
        blockedDay = LocalDate.now();
        note(issue);
        if (!prefs.getBoolean("diagnostics",false)) changed();
    }
    void clearBlocked() { blockedReason = 0; blockedDay = null; }
    String blockedMessage() {
        if (!LocalDate.now().equals(blockedDay)) clearBlocked();
        return blockedReason == 0 ? null : Language.context(this)
                .getString(R.string.alert_blocked, text(blockedReason));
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
        int id = soundProblem();
        return id == 0 ? null : text(id);
    }
    int soundProblem() {
        if (notifications().getCurrentInterruptionFilter() != NotificationManager.INTERRUPTION_FILTER_ALL)
            return R.string.dnd;
        if (getSystemService(AudioManager.class).getStreamVolume(AudioManager.STREAM_MUSIC) == 0)
            return R.string.muted_media;
        return 0;
    }
    boolean contactsEnabled() {
        return prefs.getBoolean("useContacts", true) && allowed(Manifest.permission.READ_CONTACTS);
    }
    String protectionIssue() { return protectionIssue(false); }

    // Meeting can still quiet screened calls when media playback is unavailable.
    // Keep the warning visible so the user knows the VIP exception may be inaudible.
    String activationIssue() { return protectionIssue(meeting()); }

    private String protectionIssue(boolean allowMutedAudio) {
        if (!getPackageManager().hasSystemFeature(PackageManager.FEATURE_TELEPHONY)) return text(R.string.no_calls);
        if (!notified()) return text(R.string.grant_notifications);
        if (!allowed(Manifest.permission.READ_PHONE_STATE)) return text(R.string.grant_phone);
        if (!screening()) return text(R.string.grant_role);
        if (!prefs.getBoolean("heard", false)) return text(R.string.confirm_audio);
        if (prefs.getBoolean("fault", false)) return text(R.string.storage_issue);
        if (policy().mode == Policy.Mode.STUDY && entries("vip").isEmpty()) return text(R.string.need_vip);
        return allowMutedAudio ? null : soundIssue();
    }
    boolean meeting() { return prefs.getInt("mode", 0) == Policy.Mode.MEETING.ordinal(); }

    void selectMode(Policy.Mode mode) {
        if (mode == policy().mode) return;
        boolean meetingChanged = meeting() != (mode == Policy.Mode.MEETING);
        prefs.edit().putInt("mode", mode.ordinal()).apply();
        if (monitor != null && meetingChanged) {
            // Discard any pending decision or active sound from the previous mode.
            monitor.cancelSession();
            monitor.updateNotice();
        }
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

    javax.crypto.SecretKey callerKey() throws Exception {
        // Never silently replace a missing key while saved rules still depend on it.
        boolean canCreate = prefs.getStringSet("vip", Collections.emptySet()).isEmpty()
                && prefs.getStringSet("custom", Collections.emptySet()).isEmpty()
                && prefs.getStringSet("block", Collections.emptySet()).isEmpty();
        return AndroidCallHistory.deviceKey(canCreate);
    }

    boolean storageAvailable() { return storageChecked && !prefs.getBoolean("fault",false); }

    void retryStorage() {
        if (retrying) return;
        if (callState() != TelephonyManager.CALL_STATE_IDLE) { toast(text(R.string.busy_call)); return; }
        retrying = true;
        worker.post(this::checkStorage);
    }

    private void checkStorage() {
        try {
            // Test both the key and private disk access without erasing caller rules or history.
            token("local storage check");
            java.nio.file.Path check = getNoBackupFilesDir().toPath().resolve("storage-check.tmp");
            try { java.nio.file.Files.write(check, new byte[]{1}); }
            finally { java.nio.file.Files.deleteIfExists(check); }
            history().checkpoint();
            prefs.edit().remove("fault").apply();
            storageChecked = true;
        } catch (Exception e) {
            storageChecked = false;
            prefs.edit().putBoolean("fault", true).apply();
        }
        ui.post(() -> {
            if (retrying) toast(text(storageAvailable() ? R.string.status_ok : R.string.storage_issue));
            retrying = false;
            storageChanged();
        });
    }

    private void storageChanged() {
        if (monitor != null) monitor.updateNotice();
        syncWidget();
        changed();
    }

    private AndroidCallHistory history() throws Exception {
        if (history == null) history = new AndroidCallHistory(this, callerKey(), bridge(), failure -> reportError());
        return history;
    }
    void reportError() {
        storageChecked = false;
        prefs.edit().putBoolean("fault", true).apply();
        ui.post(this::storageChanged);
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
                .remove("probeHeard").remove("probeRoute").remove("probeVolume").remove("probeTone").apply();
        clearBlocked();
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
                checkStorage();
                if (storageAvailable()) ui.post(done);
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
            // The UI language must never select a different dialing region.
            if (region == null || region.isEmpty())
                region = android.content.res.Resources.getSystem().getConfiguration()
                        .getLocales().get(0).getCountry();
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
                if (number == null) { ui.post(() -> toast(text(R.string.invalid_number))); return; }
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
    private int reason;
    private LocalDate reasonDay;
    void forgetDecision() { reason = 0; reasonDay = null; }
    String lastDecision() {
        if (!LocalDate.now().equals(reasonDay)) forgetDecision();
        return reason == 0 ? text(R.string.no_reason) : text(reason);
    }
    void note(int message) {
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

    interface Decision { void receive(String key, RepeatCalls.Alert alert, int reason); }

    void evaluate(long id, String raw, Decision answer) {
        if (!storageAvailable()) { note(R.string.storage_issue); return; }
        Policy base = policy();
        LocalDateTime now = LocalDateTime.now();
        int epoch = generation;
        worker.post(() -> {
            try {
                String number = normalize(raw);
                String key = number == null ? null : token(number);
                RepeatCalls.Alert alert = RepeatCalls.Alert.NONE;
                int why;
                if (key == null) why = R.string.unknown_number;
                else {
                    boolean vip = contains("vip",key);
                    Policy rules = base.vipOnly() ? base : thresholds(key, base);
                    if (contains("block", key)) why = R.string.excluded;
                    else if (muted(key)) why = R.string.muted;
                    else if (!scheduled(rules, now)) why = R.string.off_schedule;
                    else if (rules.vipOnly() && !vip)
                        why = rules.mode == Policy.Mode.MEETING ? R.string.meeting_hint : R.string.only_study;
                    else if (!rules.unsaved && !vip && !saved(number)) why = R.string.need_contact;
                    else why = 0;
                    if (why != 0) history().watchForAnswer(id, number);
                    else {
                        alert = history().ringing(id,number,rules,vip);
                        if (alert == RepeatCalls.Alert.NONE)
                            why = rules.mode == Policy.Mode.MEETING ? R.string.meeting_hint : R.string.waiting;
                    }
                }
                final int explanation = why;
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
