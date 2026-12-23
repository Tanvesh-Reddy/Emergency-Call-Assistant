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
        host.badge(parent,R.drawable.ic_protect,host.inkColor(host.accent),size,Math.round(size*.68f));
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
        spinner.setIndeterminateTintList(ColorStateList.valueOf(host.accent));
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
        host.actionIcon(brand, R.drawable.ic_globe,host.getString(R.string.language) + " / Language", () -> Language.choose(host));
        if (step > 0) host.text(brand, host.getString(R.string.progress, step), 14, host.accent, true);
        host.gap(root, 10);
        if (step > 0) {
            LinearLayout progress = host.row(root);
            for (int i = 1; i <= 4; i++) {
                if (i > 1) host.gap(progress, 6);
                android.view.View segment = new android.view.View(host);
                segment.setBackground(host.bg(i <= step ? host.accent : host.lineColor(), 3));
                progress.addView(segment, new LinearLayout.LayoutParams(0, host.dp(5), 1));
            }
            host.gap(root, 16);
        }
        if (step > 0) {
            LinearLayout panel = host.stack();
            panel.setBackground(new Scene(host.palette,false,host.dp(23)));
            host.pad(panel,18,20);
            int[] symbols = {0,R.drawable.ic_phone,R.drawable.ic_battery,R.drawable.ic_audio,R.drawable.ic_protect};
            host.glyph(panel,symbols[step],host.palette.glow,32);
            host.gap(panel,14);
            panel.setMinimumHeight(host.dp(153));
            TextView titleView = host.text(panel,title,24,WHITE,true);
            titleView.setAccessibilityHeading(true);
            panel.setPadding(host.dp(18),host.dp(20),host.dp(103),host.dp(22));
            root.addView(panel,-1,-2);
            host.gap(root,14);
            host.text(root,detail,15,MUTED,false);
            host.gap(root,16);
            return;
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
        host.button(host.root, label, host.accent, click);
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
        host.flex(host.button(row, label, host.accent, forward));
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
            heading(0, host.getString(R.string.unavailable), host.getString(R.string.requirements));
            host.button(host.root, host.getString(R.string.exit), WHITE, host::finish);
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
                if (screening) alternate(host.getString(R.string.manage_id), this::defaultSettings);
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
                host.getString(R.string.access_hint));
        note(host.getString(R.string.phone), ready() ? host.getString(R.string.granted)
                : host.getString(R.string.state_hint));
        note(host.getString(R.string.contacts_opt), app.allowed(CONTACTS) ? host.getString(R.string.contacts_granted)
                : host.getString(R.string.contacts_hint));
        if (ready() && prefs.getBoolean(REVIEWED, false) && !awaitingAccess) {
            if (!app.allowed(CONTACTS)) alternate(host.getString(R.string.allow), () -> request(true));
            alternate(host.getString(R.string.permissions), this::appSettings);
            action(host.getString(R.string.next), () -> move(2));
        } else {
            host.text(host.root, host.getString(R.string.prompts), 15, host.accent, true);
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
        heading(1, host.getString(R.string.check_access), host.getString(R.string.missing));
        if (!app.allowed(PHONE) || needsNotifications()) {
            String what = !app.allowed(PHONE) && needsNotifications() ? host.getString(R.string.phone)
                    : !app.allowed(PHONE) ? host.getString(R.string.phone_only) : host.getString(R.string.notifications);
            note(what, host.getString(R.string.prompt_help));
            action(host.getString(R.string.try_again), () -> request(false));
            alternate(host.getString(R.string.permissions), this::appSettings);
        } else if (!app.notifications().areNotificationsEnabled()) {
            note(host.getString(R.string.notifications), host.getString(R.string.enable_notifications));
            action(host.getString(R.string.open_notifications), () -> host.system(new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                    .putExtra(Settings.EXTRA_APP_PACKAGE, host.getPackageName())));
        } else {
            note(host.getString(R.string.channel), host.getString(R.string.channel_hint));
            action(host.getString(R.string.channel_settings), () -> host.system(new Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
                    .putExtra(Settings.EXTRA_APP_PACKAGE, host.getPackageName())
                    .putExtra(Settings.EXTRA_CHANNEL_ID, Assistant.CHANNEL)));
        }
    }

    private void battery() {
        heading(2, host.getString(R.string.access), host.getString(R.string.service_stop));
        note(app.batteryStatus(), app.restricted()
                ? host.getString(R.string.restrict_help)
                : host.getString(R.string.power_hint));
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
        heading(3, host.getString(R.string.confirm), host.getString(R.string.sound_help));
        String issue = app.soundIssue();
        if (issue != null && !heard) {
            note(issue, host.getString(R.string.adjust_sound));
            navigation(host.getString(R.string.settings), () -> host.system(new Intent(Settings.ACTION_SOUND_SETTINGS)));
            return;
        }
        note(app.sound.displayName(), heard ? host.getString(R.string.already_heard)
                : host.getString(R.string.play_hint));
        if (!app.screening()) note(host.getString(R.string.next_role),
                host.getString(R.string.role_hint));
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
        heading(4, host.getString(R.string.role), host.getString(R.string.regular_phone));
        if (app.screening()) {
            note(host.getString(R.string.role_held), host.getString(R.string.screening_hint));
            alternate(host.getString(R.string.manage_id), this::defaultSettings);
            navigation(host.getString(R.string.finish), () -> move(0));
            return;
        }
        note(host.getString(R.string.one_role), host.getString(R.string.screening_choice));
        note(host.getString(R.string.counting), host.getString(R.string.counting_hint));
        if (roleCancelled) alternate(host.getString(R.string.default_settings), this::defaultSettings);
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
