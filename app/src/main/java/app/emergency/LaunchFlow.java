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
    private static final String REVIEWED = "accessReviewed";
    static final String LOCK_ALERTS = "lockAlerts";
    private static final String PHONE = Manifest.permission.CALL_PHONE;
    private static final String NOTIFY = Manifest.permission.POST_NOTIFICATIONS;
    private static final String SIM = Manifest.permission.READ_PHONE_STATE;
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
        boolean dialer = app.dialer();
        boolean missing = !app.allowed(PHONE) || needsNotifications() || !app.notified();
        if ((missing || !dialer) && app.enabled()) {
            prefs.edit().putBoolean("enabled", false).apply();
            app.sound.stop();
        }
        if (!host.getPackageManager().hasSystemFeature(PackageManager.FEATURE_TELEPHONY)
                || (!dialer && !roles.isRoleAvailable(RoleManager.ROLE_DIALER))) {
            heading(0, "Calling unavailable", "This build needs a phone with cellular calling and Android’s default Phone app option.");
        } else if (!prefs.getBoolean(REVIEWED, false)) {
            overview();
        } else if (missing) {
            recover();
        } else if (prefs.getBoolean(LOCK_ALERTS, true) && !app.fullScreen()) {
            lockScreen();
        } else if (!prefs.getBoolean("heard", false)) {
            soundCheck();
        } else if (!dialer) {
            chooseRole();
        } else {
            return false;
        }

        // Someone who already chose this dialer must still be able to switch back.
        if (dialer) alternate("Change default Phone app", this::defaultSettings);
        host.button(host.root, "Exit", PAPER, host::finish);
        return true;
    }

    private void overview() {
        heading(1, "Before your first call",
                "To detect repeat calls, Call Assistant needs to be your default Phone app. You’ll make that choice in the last step.");
        note("Phone and notifications", "Place calls and show controls to answer or decline. Both are required for this test build.");
        note("SIM and contacts · Optional", "Match numbers across SIMs and check whether a caller is in your contacts. You can skip both.");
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
            prefs.edit().putBoolean("useSim", optional).putBoolean("useContacts", optional).apply();
            if (optional && !app.allowed(SIM)) permissions.add(SIM);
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
                    .putBoolean("useSim", app.simEnabled())
                    .putBoolean("useContacts", app.contactsEnabled()).apply();
        }
        host.go(0);
    }

    private void recover() {
        heading(1, "Check call access", "Android still needs permission to place calls and show incoming calls. Protection is off until access is restored.");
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
            note("Phone calls", "Allow high-priority notifications for the Phone calls category so incoming calls can appear promptly.");
            action("Review call notifications", () -> host.system(new Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
                    .putExtra(Settings.EXTRA_APP_PACKAGE, host.getPackageName())
                    .putExtra(Settings.EXTRA_CHANNEL_ID, Assistant.CHANNEL)));
        }
    }

    private void lockScreen() {
        heading(2, "Calls on the lock screen", "Android can show full-screen call controls while your phone is locked.");
        note("Full-screen alerts · Optional", "Without this access, you may need to tap a notification to answer or decline.");
        action("Review full-screen access", this::fullScreenSettings);
        alternate("Use notifications only", () -> {
            prefs.edit().putBoolean(LOCK_ALERTS, false).apply();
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
        heading(4, "Choose your Phone app", "Call Assistant needs Android’s default Phone role to count missed calls and stop an alert when you answer.");
        LinearLayout card = host.card(PINE);
        host.text(card, "This changes everyday calls", 18, WHITE, true);
        host.gap(card, 10);
        host.text(card, "Call Assistant will handle dialing and the incoming and active call screens, even with protection off. Your usual Phone app stays installed.", 15, MINT, false);
        host.gap(card, 12);
        host.text(card, "To switch back, open Settings → Apps → Default apps → Phone app.", 15, WHITE, false);
        host.gap(host.root, 4);
        host.text(host.root, "Experimental build. Use a spare phone and don’t rely on it for urgent calls.", 14, MUTED, false);
        host.gap(host.root, 15);
        action(roleCancelled ? "Choose again" : "Choose default Phone app", () -> {
            try {
                host.startActivityForResult(roles.createRequestRoleIntent(RoleManager.ROLE_DIALER), ROLE);
            } catch (RuntimeException unavailable) { defaultSettings(); }
        });
        if (roleCancelled) alternate("Open default app settings", this::defaultSettings);
    }

    void roleReturned() {
        roleCancelled = !app.dialer();
        host.go(0);
    }

    void appSettings() {
        host.system(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.parse("package:" + host.getPackageName())));
    }

    void defaultSettings() {
        host.system(new Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS));
    }

    void fullScreenSettings() {
        if (Build.VERSION.SDK_INT >= 34)
            host.system(new Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT,
                    Uri.parse("package:" + host.getPackageName())));
    }
}
