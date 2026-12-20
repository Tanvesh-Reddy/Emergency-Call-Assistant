package app.emergency;

import android.Manifest;
import android.app.role.RoleManager;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.net.Uri;
import android.os.Build;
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
    private boolean awaitingAccess;
    private boolean roleCancelled;

    LaunchFlow(Main host) {
        this.host = host;
        app = host.app;
        prefs = app.prefs;
        roles = app.getSystemService(RoleManager.class);
    }

    void start() {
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
        host.text(panel, "Call Assistant", 27, INK, true);
        host.gap(panel, 24);
        ProgressBar spinner = new ProgressBar(host);
        spinner.setIndeterminateTintList(ColorStateList.valueOf(GREEN));
        panel.addView(spinner, host.dp(30), host.dp(30));
        host.gap(panel, 14);
        host.text(panel, "Checking your phone…", 15, MUTED, false);
    }

    private void heading(int step, String title, String detail) {
        LinearLayout root = host.root;
        LinearLayout brand = host.row(root);
        logo(brand, 36);
        host.gap(brand, 9);
        host.flex(host.text(brand, "Call Assistant", 19, INK, true));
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

    boolean showIfNeeded() {
        if (loading || awaitingAccess) {
            loadingScreen();
            return true;
        }
        boolean screening = app.screening();
        boolean missing = !app.allowed(PHONE) || needsNotifications() || !app.notified();
        if ((missing || !screening) && app.enabled()) {
            app.disableProtection();
        }
        if (!host.getPackageManager().hasSystemFeature(PackageManager.FEATURE_TELEPHONY)
                || (!screening && !roles.isRoleAvailable(RoleManager.ROLE_CALL_SCREENING))) {
            heading(0, "Calling unavailable", "This build needs a phone with cellular calling and Android’s Caller ID and spam option.");
        } else if (!prefs.getBoolean(REVIEWED, false)) {
            overview();
        } else if (missing) {
            recover();
        } else if (!prefs.getBoolean(POWER_REVIEW, false)) {
            battery();
        } else if (!prefs.getBoolean("heard", false)) {
            soundCheck();
        } else if (!screening) {
            chooseRole();
        } else {
            return false;
        }

        if (screening) alternate("Manage caller ID apps", this::defaultSettings);
        host.button(host.root, "Exit", PAPER, host::finish);
        return true;
    }

    private void overview() {
        heading(1, "Keep your Phone app",
                "Your usual dial pad and call screen stay in place. Android will ask you to choose a caller ID and spam app at the last step.");
        note("Phone state and notifications", "Detect ringing and hang-ups. Show a background notification with controls to silence or stop alerts.");
        note("Contacts · Recommended", "Android can skip calls from saved numbers without this permission, even if they are VIPs.");
        action("Review all permissions", () -> request(true));
        alternate("Required permissions only", () -> request(false));
        TextView local = host.text(host.root, "Test on a spare phone. Your data stays on this device.", 13, MUTED, false);
        local.setLayoutParams(new LinearLayout.LayoutParams(-1, -2));
        local.setGravity(Gravity.CENTER);
    }

    private void request(boolean optional) {
        ArrayList<String> permissions = new ArrayList<>();
        if (!app.allowed(PHONE)) permissions.add(PHONE);
        if (needsNotifications()) permissions.add(NOTIFY);
        if (!prefs.getBoolean(REVIEWED, false)) {
            prefs.edit().putBoolean("useContacts", optional).apply();
            if (optional && !app.allowed(CONTACTS)) permissions.add(CONTACTS);
        }
        if (permissions.isEmpty()) {
            permissionsReturned();
            return;
        }
        awaitingAccess = true;
        host.requestPermissions(permissions.toArray(new String[0]), ACCESS);
    }

    void permissionsReturned() {
        awaitingAccess = false;
        // An Android role grant can confer permissions later. Respect the original choices.
        if (!prefs.getBoolean(REVIEWED, false)) {
            prefs.edit().putBoolean(REVIEWED, true)
                    .putBoolean("useContacts", app.contactsEnabled()).apply();
        }
        host.go(0);
    }

    private void recover() {
        heading(1, "Check call access", "Protection needs phone state and notifications. Your usual Phone app keeps handling calls.");
        if (!app.allowed(PHONE) || needsNotifications()) {
            String what = !app.allowed(PHONE) && needsNotifications() ? "Phone and notifications"
                    : !app.allowed(PHONE) ? "Phone" : "Notifications";
            note(what, "Allow the missing access in Android. If no prompt appears, open app settings to review the permissions.");
            action("Try again", () -> request(false));
            alternate("Open app settings", this::appSettings);
        } else if (!app.notifications().areNotificationsEnabled()) {
            note("Call notifications", "Enable notifications for Call Assistant, then come back here.");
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
        heading(2, "Background access", "When you switch protection on, an ongoing notification lets you stop it. Android can restart it after a reboot.");
        note(app.batteryStatus(), "If Android restricts this app, select Battery and allow background activity in app settings. Unrestricted use can increase battery use.");
        action("Review app battery settings", this::appSettings);
        if (!app.unrestricted()) alternate("Review battery optimization", this::batterySettings);
        alternate("Continue with current settings", () -> {
            prefs.edit().putBoolean(POWER_REVIEW, true).apply();
            host.go(0);
        });
    }

    private void soundCheck() {
        heading(3, "Check the alert sound", "Make sure you can hear the 10-second alert. Check your headphones and media volume before playing.");
        String issue = app.soundIssue();
        if (issue == null) {
            note(app.sound.name(), "This plays at media volume even in silent mode. You can stop it immediately. A test sound alone cannot confirm live calls will ring.");
            action("Play test sound", host::playTest);
        } else {
            note(issue, "Adjust your sound settings and come back to test the alert. Call Assistant leaves your volume and Do Not Disturb settings unchanged.");
            action("Open sound settings", () -> host.system(new Intent(Settings.ACTION_SOUND_SETTINGS)));
            alternate("Check again", host::draw);
        }
    }

    private void chooseRole() {
        heading(4, "Caller ID & spam", "Choose Call Assistant for Android’s call screening role. Your normal Phone app still makes and answers calls.");
        note("One screening app at a time", "This can replace your current spam filter. Call Assistant lets calls through. Local exclusions only mute the extra alert.");
        note("How counting works", "An unanswered call can include a call you decline. An answered call resets the count. Test on a spare phone before relying on it.");
        action(roleCancelled ? "Choose again" : "Choose caller ID app", () -> {
            try {
                host.startActivityForResult(roles.createRequestRoleIntent(RoleManager.ROLE_CALL_SCREENING), ROLE);
            } catch (RuntimeException unavailable) { defaultSettings(); }
        });
        if (roleCancelled) alternate("Open default app settings", this::defaultSettings);
    }

    void roleReturned() {
        roleCancelled = !app.screening();
        host.go(0);
    }

    void appSettings() {
        host.system(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.parse("package:" + host.getPackageName())));
    }

    void defaultSettings() {
        host.system(new Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS));
    }

    void batterySettings() {
        host.system(new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS));
    }
}
