package app.emergency;

import android.Manifest;
import android.app.role.RoleManager;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.view.Gravity;
import android.widget.*;
import java.util.ArrayList;

import static app.emergency.Screen.*;

/** The launcher renders these checks in place, before it creates any dashboard controls. */
final class LaunchFlow {
    static final int ACCESS = 101;
    static final int ROLE = 102;
    private static final String REVIEWED = "companionAccess";
    private static final String POWER_REVIEW = "powerReview";
    private static final String PHONE = Manifest.permission.READ_PHONE_STATE;
    private static final String NOTIFY = Manifest.permission.POST_NOTIFICATIONS;
    private static final String CONTACTS = Manifest.permission.READ_CONTACTS;

    private final Main host;
    private final Assistant app;
    private final SharedPreferences prefs;
    private final RoleManager roles;
    private boolean loading = true;
    // A zero selection follows the first unfinished step. Back can revisit completed ones.
    private int selected, shown;
    private boolean awaitingAccess;
    private boolean reviewingPower, wasRestricted, wasUnrestricted;
    private boolean roleCancelled;

    LaunchFlow(Main host) {
        this.host = host;
        app = host.app;
        prefs = app.prefs;
        roles = app.getSystemService(RoleManager.class);
    }

    void save(Bundle state) {
        state.putInt("setupStep", selected);
        state.putBoolean("setupPower", reviewingPower);
        state.putBoolean("wasRestricted", wasRestricted);
        state.putBoolean("wasUnrestricted", wasUnrestricted);
        state.putBoolean("roleCancelled", roleCancelled);
    }

    void start(Bundle state) {
        if (state != null) {
            selected = state.getInt("setupStep");
            reviewingPower = state.getBoolean("setupPower");
            wasRestricted = state.getBoolean("wasRestricted");
            wasUnrestricted = state.getBoolean("wasUnrestricted");
            roleCancelled = state.getBoolean("roleCancelled");
        }
        loadingScreen();
        // Sound and local history are already queued on the application worker.
        app.worker.post(() -> app.ui.post(() -> {
            loading = false;
            if (!host.isFinishing() && !host.isDestroyed()) host.draw();
        }));
    }

    private void logo(LinearLayout parent, int size) {
        ImageView icon = new ImageView(host);
        icon.setImageResource(R.drawable.shield);
        parent.addView(icon, host.dp(size), host.dp(size));
    }

    private void loadingScreen() {
        LinearLayout panel = host.stack();
        panel.setGravity(Gravity.CENTER);
        host.root.addView(panel, new LinearLayout.LayoutParams(-1, 0, 1));
        logo(panel, 90);
        host.gap(panel, 18);
        host.text(panel, host.getString(R.string.app_name), 27, INK, true);
        host.gap(panel, 24);
        ProgressBar spinner = new ProgressBar(host);
        spinner.setIndeterminateTintList(ColorStateList.valueOf(GREEN));
        panel.addView(spinner, host.dp(30), host.dp(30));
        host.gap(panel, 14);
        host.text(panel, host.getString(R.string.loading), 15, MUTED, false);
    }

    private void heading(int step, String title, String detail) {
        LinearLayout root = host.root;
        LinearLayout brand = host.row(root);
        logo(brand, 36);
        host.gap(brand, 9);
        host.flex(host.text(brand, host.getString(R.string.app_name), 19, INK, true));
        if (step > 0) host.text(brand, step + " of 4", 14, GREEN, true);
        host.gap(root, 18);
        if (step > 0) {
            LinearLayout progress = host.row(root);
            for (int i = 1; i <= 4; i++) {
                if (i > 1) host.gap(progress, 6);
                android.view.View segment = new android.view.View(host);
                segment.setBackground(host.bg(i <= step ? GREEN : 0xffd7e5e0, 3));
                progress.addView(segment, new LinearLayout.LayoutParams(0, host.dp(5), 1));
            }
            host.gap(root, 24);
        }
        if (step == 1 && !prefs.getBoolean(REVIEWED, false)) {
            ImageView banner = new ImageView(host);
            banner.setBackground(host.bg(PINE, 22));
            banner.setScaleType(ImageView.ScaleType.FIT_CENTER);
            banner.setImportantForAccessibility(android.view.View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            banner.setImageResource(R.drawable.ringing);
            root.addView(banner, -1, host.dp(112));
            host.gap(root, 18);
        }
        TextView heading = host.text(root, title, 28, INK, true);
        heading.setAccessibilityHeading(true);
        host.gap(root, 10);
        host.text(root, detail, 16, MUTED, false);
        host.gap(root, 22);
    }

    private void note(String title, String detail) {
        LinearLayout card = host.card(WHITE);
        host.text(card, title, 17, INK, true);
        host.gap(card, 7);
        host.text(card, detail, 15, MUTED, false);
    }

    private void action(String label, Runnable click) {
        host.button(host.root, label, GREEN, click);
        host.gap(host.root, 8);
    }

    private void alternate(String label, Runnable click) {
        host.button(host.root, label, WHITE, click);
        host.gap(host.root, 8);
    }

    private boolean needsNotifications() {
        return Build.VERSION.SDK_INT >= 33 && !app.allowed(NOTIFY);
    }

    private boolean ready() { return app.allowed(PHONE) && app.notified(); }

    private int nextRequired() {
        if (!ready()) return 1;
        if (!prefs.getBoolean(POWER_REVIEW, false)) return 2;
        if (!prefs.getBoolean("heard", false)) return 3;
        if (!app.screening()) return 4;
        return 5;
    }

    private void move(int step) {
        selected = step;
        host.go(0);
    }

    void review() { move(1); }

    boolean back() {
        if (shown <= 1) return false;
        move(shown - 1);
        return true;
    }

    private void navigation(String label, Runnable forward) {
        LinearLayout row = host.row(host.root);
        host.flex(host.button(row, host.getString(R.string.back), WHITE, this::back));
        host.gap(row, 12);
        host.flex(host.button(row, label, GREEN, forward));
    }

    boolean showIfNeeded() {
        shown = 0;
        if (loading) {
            loadingScreen();
            return true;
        }
        boolean screening = app.screening();
        if ((!ready() || !screening) && app.enabled()) app.disableProtection();
        if (!host.getPackageManager().hasSystemFeature(PackageManager.FEATURE_TELEPHONY)
                || (!screening && !roles.isRoleAvailable(RoleManager.ROLE_CALL_SCREENING))) {
            heading(0, "Calling unavailable", "This phone needs cellular calling and Android’s Caller ID and spam option.");
            host.button(host.root, "Exit", WHITE, host::finish);
            return true;
        }
        if (reviewingPower && host.canPrompt()) {
            reviewingPower = false;
            if ((app.unrestricted() && !wasUnrestricted) || (wasRestricted && !app.restricted())) {
                prefs.edit().putBoolean(POWER_REVIEW, true).apply();
                selected = 3;
            }
        }
        boolean fresh = !prefs.getBoolean(REVIEWED, false);
        int required = nextRequired();
        if (selected > required || required == 1) selected = 0;
        shown = fresh ? 1 : selected == 0 ? required : selected;
        switch (shown) {
            case 1:
                if (fresh || awaitingAccess || ready()) overview();
                else recover();
                if (fresh) app.ui.post(() -> {
                    if (host.canPrompt() && shown == 1 && !prefs.getBoolean(REVIEWED, false))
                        request(true);
                });
                if (screening) alternate("Manage caller ID apps", this::defaultSettings);
                break;
            case 2: battery(); break;
            case 3: soundCheck(); break;
            case 4: chooseRole(); break;
            default: shown = 0; return false;
        }
        return true;
    }

    private void overview() {
        heading(1, host.getString(R.string.keep),
                "Android will ask for access here. Your usual Phone app still makes and answers calls.");
        note(host.getString(R.string.phone), ready() ? "Allowed. You can change these permissions in Android settings."
                : "Detect ringing and hang-ups, and show controls to stop or silence alerts.");
        note(host.getString(R.string.contacts_opt), app.allowed(CONTACTS) ? "Allowed. Android can include your saved callers."
                : "Allow to include saved callers. You can decline and still continue.");
        if (ready() && prefs.getBoolean(REVIEWED, false) && !awaitingAccess) {
            if (!app.allowed(CONTACTS)) alternate(host.getString(R.string.allow), () -> request(true));
            alternate(host.getString(R.string.permissions), this::appSettings);
            action(host.getString(R.string.next), () -> move(2));
        } else {
            host.text(host.root, "Follow the Android prompts to continue.", 15, GREEN, true);
            host.gap(host.root, 14);
        }
        TextView local = host.text(host.root, host.getString(R.string.privacy_note), 13, MUTED, false);
        local.setGravity(Gravity.CENTER);
        local.setLayoutParams(new LinearLayout.LayoutParams(-1, -2));
    }

    private void request(boolean optional) {
        if (awaitingAccess || !host.canPrompt()) return;
        ArrayList<String> permissions = new ArrayList<>();
        if (!app.allowed(PHONE)) permissions.add(PHONE);
        if (needsNotifications()) permissions.add(NOTIFY);
        if (optional && !app.allowed(CONTACTS)) {
            // Enable contact matching only on an explicit grant, even if another role later grants it.
            prefs.edit().putBoolean("useContacts", false).apply();
            permissions.add(CONTACTS);
        }
        // Mark before leaving the activity, so cancellation and rotation cannot prompt in a loop.
        prefs.edit().putBoolean(REVIEWED, true).apply();
        if (permissions.isEmpty()) {
            permissionsReturned(new String[0]);
            return;
        }
        awaitingAccess = true;
        host.requestPermissions(permissions.toArray(new String[0]), ACCESS);
    }

    void permissionsReturned(String[] permissions) {
        awaitingAccess = false;
        for (String permission : permissions) {
            if (CONTACTS.equals(permission))
                prefs.edit().putBoolean("useContacts", app.allowed(CONTACTS)).apply();
        }
        move(selected == 1 && ready() ? 2 : 0);
    }

    private void recover() {
        heading(1, host.getString(R.string.check_access), "Allow the missing access to continue. You can decline Contacts.");
        if (!app.allowed(PHONE) || needsNotifications()) {
            String what = !app.allowed(PHONE) && needsNotifications() ? host.getString(R.string.phone)
                    : !app.allowed(PHONE) ? "Phone" : "Notifications";
            note(what, "If Android no longer shows a prompt, tap Open app settings and choose Permissions.");
            action(host.getString(R.string.try_again), () -> request(false));
            alternate(host.getString(R.string.permissions), this::appSettings);
        } else if (!app.notifications().areNotificationsEnabled()) {
            note("Notifications", "Enable notifications for Call Assistant, then come back here.");
            action("Open notifications", () -> host.system(new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                    .putExtra(Settings.EXTRA_APP_PACKAGE, host.getPackageName())));
        } else {
            note("Background protection", "Turn on the Background protection category to see service controls.");
            action("Review call notifications", () -> host.system(new Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
                    .putExtra(Settings.EXTRA_APP_PACKAGE, host.getPackageName())
                    .putExtra(Settings.EXTRA_CHANNEL_ID, Assistant.CHANNEL)));
        }
    }

    private void battery() {
        heading(2, host.getString(R.string.access), "When protection is on, a notification lets you stop it. Android can restart it after a reboot.");
        note(app.batteryStatus(), app.restricted()
                ? "Open Battery and allow background activity. Android may stop protection while access is restricted."
                : "You can continue with your current settings. If alerts stop overnight, allow background activity under Battery.");
        alternate(host.getString(R.string.battery_review), () -> {
            wasRestricted = app.restricted();
            wasUnrestricted = app.unrestricted();
            reviewingPower = true;
            appSettings();
        });
        host.gap(host.root, 8);
        navigation(host.getString(R.string.next), () -> {
            reviewingPower = false;
            prefs.edit().putBoolean(POWER_REVIEW, true).apply();
            move(3);
        });
    }

    private void soundCheck() {
        boolean heard = prefs.getBoolean("heard", false);
        heading(3, host.getString(R.string.confirm), "Check your headphones and media volume. The test plays for up to 10 seconds, even in silent mode.");
        String issue = app.soundIssue();
        if (issue != null && !heard) {
            note(issue, "Adjust your sound settings and come back to test the alert.");
            navigation(host.getString(R.string.settings), () -> host.system(new Intent(Settings.ACTION_SOUND_SETTINGS)));
            return;
        }
        note(app.sound.name(), heard ? "You already confirmed this sound. You can listen again or go straight to the next step."
                : "Tap Play test sound and confirm if you hear it. You can stop playback at any time.");
        if (!app.screening()) note("Up next · Caller ID & spam",
                "Android will ask you to choose Call Assistant. This can replace another spam filter. Your Phone app stays in place.");
        if (heard) {
            alternate(host.getString(R.string.sound_test), host::playTest);
            navigation(host.getString(R.string.next), () -> move(4));
        } else navigation(host.getString(R.string.sound_test), host::playTest);
    }

    void soundConfirmed() {
        move(0);
        // Only the user's confirmation opens this dialog. A redraw or a denial never repeats it.
        if (!roleCancelled && !app.screening()) app.ui.post(() -> {
            if (host.canPrompt() && shown == 4 && !app.screening()) requestRole();
        });
    }

    private void chooseRole() {
        heading(4, host.getString(R.string.role), "Your normal Phone app still makes and answers calls.");
        if (app.screening()) {
            note("Call Assistant selected", "Android sends eligible incoming calls to Call Assistant for screening.");
            alternate("Manage caller ID apps", this::defaultSettings);
            navigation(host.getString(R.string.finish), () -> move(0));
            return;
        }
        note("One screening app at a time", "Choose Call Assistant for caller ID. This can replace a spam filter. Call Assistant lets calls through.");
        note("How counting works", "A declined call may count as unanswered. An answered call resets the count.");
        if (roleCancelled) alternate("Open default app settings", this::defaultSettings);
        navigation(roleCancelled ? host.getString(R.string.again) : host.getString(R.string.choose), this::requestRole);
    }

    private void requestRole() {
        try {
            host.startActivityForResult(roles.createRequestRoleIntent(RoleManager.ROLE_CALL_SCREENING), ROLE);
        } catch (RuntimeException unavailable) { defaultSettings(); }
    }

    void roleReturned() {
        roleCancelled = !app.screening();
        move(0);
    }

    void appSettings() {
        host.system(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.parse("package:" + host.getPackageName())));
    }

    void defaultSettings() {
        if (shown == 4 && !app.screening()) selected = 0;
        host.system(new Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS));
    }

    void batterySettings() {
        host.system(new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS));
    }
}
