package app.emergency;

import android.Manifest;
import android.app.*;
import android.app.role.RoleManager;
import android.content.*;
import android.net.Uri;
import android.os.*;
import android.provider.Settings;
import android.view.*;
import android.widget.*;
import java.util.*;

public final class Main extends Screen {
    private SharedPreferences p;
    private int page;
    private AlertDialog testing;
    private static final String[] NAMES = {"Always on", "Sleep", "Study", "Meeting"};
    private final Runnable tick = new Runnable() {
        public void run() { if (page == 0 && testing == null) draw(); app.ui.postDelayed(this, 30000); }
    };

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        p = app.prefs;
        if (state != null) page = state.getInt("page");
    }
    @Override protected void onSaveInstanceState(Bundle state) {
        state.putInt("page", page);
        super.onSaveInstanceState(state);
    }
    @Override protected void onResume() {
        super.onResume();
        app.refresh = this::draw;
        app.ui.postDelayed(tick, 30000);
        draw();
    }
    @Override protected void onPause() {
        app.ui.removeCallbacks(tick);
        app.refresh = null;
        if (testing != null) testing.dismiss();
        super.onPause();
    }
    @Override public void onBackPressed() {
        if (page == 0) super.onBackPressed();
        else go(0);
    }

    void go(int next) {
        page = next;
        draw();
        scroll.scrollTo(0, 0);
    }
    void draw() {
        if (isFinishing() || isDestroyed()) return;
        root.removeAllViews();
        LinearLayout header = row(root);
        if (page != 0) {
            button(header, "‹  Back", WHITE, () -> go(0));
            gap(header, 12);
            text(header, new String[]{"", "Ring rules", "Callers", "Device setup"}[page], 22, INK, true);
        } else {
            ImageView logo = new ImageView(this);
            logo.setImageResource(R.drawable.shield);
            header.addView(logo, dp(36), dp(36));
            gap(header, 8);
            flex(text(header, "Call Assistant", 20, INK, true));
            button(header, "Dial", WHITE, () -> startActivity(new Intent(this, Dial.class)));
        }
        gap(root, 18);
        switch (page) {
            case 1: rules(); break;
            case 2: people(); break;
            case 3: setup(); break;
            default: home();
        }
        gap(root, 20);
    }

    String time(int minutes) { return String.format(Locale.getDefault(), "%02d:%02d", minutes/60, minutes%60); }
    String description(Policy policy) {
        switch (policy.mode) {
            case SLEEP: return time(policy.start) + " – " + time(policy.end) + "  •  Daily, local time";
            case STUDY: return "Only VIPs can trigger an alert";
            case MEETING: return "Two extra calls for non-VIPs";
            default: return "All day, including overnight";
        }
    }
    void home() {
        Policy policy = app.policy();
        String issue = app.setupIssue();
        boolean on = app.enabled();
        boolean active = policy.active(Assistant.minute());
        LinearLayout hero = card(PINE);
        LinearLayout top = row(hero);
        TextView name = text(top, "PROTECTION", 12, 0xffa2eacb, true);
        name.setLetterSpacing(.14f);
        flex(name);
        Switch toggle = new Switch(this);
        toggle.setContentDescription("Enable repeat-call protection");
        toggle.setChecked(on);
        toggle.setMinimumHeight(dp(48));
        toggle.setThumbTintList(android.content.res.ColorStateList.valueOf(on ? 0xff88efbd : WHITE));
        toggle.setTrackTintList(android.content.res.ColorStateList.valueOf(0xff63837e));
        top.addView(toggle);
        toggle.setOnCheckedChangeListener((v, value) -> {
            if (value && issue != null) { go(3); app.toast(issue); return; }
            p.edit().putBoolean("enabled", value).apply();
            if (!value) app.clear(false, this::draw);
            draw();
        });
        text(hero, !on ? "Protection off" : issue != null ? "Check setup" :
                !active ? "Scheduled" : app.silent() ? "Protection on" : "On standby", 29, WHITE, true);
        gap(hero, 8);
        text(hero, issue != null ? issue : !on ? "Switch on to watch for repeat calls." :
                !active ? "Starts at " + time(policy.start) : app.silent() ?
                "Ready for repeat calls in silent mode." : "Extra alerts start when you set your phone to silent.",
                15, MINT, false);
        gap(hero, 18);
        LinearLayout bottom = row(hero);
        flex(text(bottom, app.today() + " alerts today", 15, WHITE, true));
        button(bottom, issue == null ? "Device status" : "Set up  ›", MINT, () -> go(3));

        section("Protection mode");
        for (int i = 0; i < 4; i += 2) {
            LinearLayout line = row(root);
            for (int j = i; j < i + 2; j++) {
                final int index = j;
                boolean selected = policy.mode.ordinal() == j;
                Button option = button(line, (selected ? "✓  " : "") + NAMES[j], selected ? GREEN : WHITE,
                        () -> { p.edit().putInt("mode", index).apply(); draw(); });
                option.setSelected(selected);
                flex(option);
                if (j == i) gap(line, 9);
            }
            gap(root, 9);
        }
        text(root, description(policy), 14, MUTED, false);
        gap(root, 17);
        LinearLayout options = card(WHITE);
        link(options, "Ring rules", policy.mode == Policy.Mode.STUDY ? "VIPs ring on the first call" :
                "Brief on call " + policy.brief + "  ·  Full on " + policy.full + "  ·  15 min", 1);
        divider(options);
        link(options, "Emergency contacts", app.entries("vip").size() + " VIPs  ·  " +
                app.entries("block").size() + " marked as spam", 2);
        button(root, "Test emergency ring", GREEN, this::test);
        gap(root, 10);
        TextView info = text(root, "Private to this phone  ·  Works offline", 13, MUTED, false);
        info.setGravity(Gravity.CENTER);
        info.setWidth(getResources().getDisplayMetrics().widthPixels);
    }
    void divider(LinearLayout box) {
        gap(box, 13);
        View rule = new View(this);
        rule.setBackgroundColor(0xffe4ebe7);
        box.addView(rule, -1, dp(1));
        gap(box, 13);
    }
    void link(LinearLayout box, String title, String caption, int target) {
        LinearLayout line = row(box), labels = stack();
        line.addView(labels);
        flex(labels);
        text(labels, title, 17, INK, true);
        gap(labels, 5);
        text(labels, caption, 14, MUTED, false);
        text(line, " ›", 24, GREEN, true);
        line.setMinimumHeight(dp(52));
        line.setOnClickListener(v -> go(target));
    }

    void setting(LinearLayout box, String key, String label, String hint, boolean def) {
        Switch control = new Switch(this);
        control.setText(label);
        control.setTextSize(16);
        control.setTextColor(INK);
        control.setMinimumHeight(dp(48));
        control.setChecked(p.getBoolean(key, def));
        box.addView(control, -1, -2);
        text(box, hint, 14, MUTED, false);
        control.setOnCheckedChangeListener((v, checked) -> {
            p.edit().putBoolean(key, checked).apply();
            if (key.equals("bridge")) app.clear(false, this::draw);
            if (key.equals("unknown") && !checked && !app.allowed(Manifest.permission.READ_CONTACTS))
                requestPermissions(new String[]{Manifest.permission.READ_CONTACTS}, 7);
        });
    }

    void threshold(LinearLayout box, String key, String title, int value, int min, int max) {
        LinearLayout line = row(box);
        flex(text(line, title, 16, INK, true));
        Button minus = button(line, "−", PAPER, () -> { p.edit().putInt(key, value-1).apply(); draw(); });
        text(line, "   " + value + "   ", 18, INK, true);
        Button plus = button(line, "+", MINT, () -> { p.edit().putInt(key, value+1).apply(); draw(); });
        minus.setEnabled(value > min);
        plus.setEnabled(value < max);
        minus.setAlpha(value > min ? 1 : .4f);
        plus.setAlpha(value < max ? 1 : .4f);
        minus.setContentDescription("Decrease " + title);
        plus.setContentDescription("Increase " + title);
    }
    void chooseTime(String key, int value, int other) {
        new TimePickerDialog(this, (v,h,m) -> {
            int t = h*60+m;
            if (t == other) { app.toast("Choose different start and end times"); return; }
            p.edit().putInt(key, t).apply();
            draw();
        }, value/60, value%60, true).show();
    }
    void rules() {
        int first = p.getInt("short", 3), full = p.getInt("full", 5);
        Policy policy = app.policy();
        LinearLayout box = card(WHITE);
        threshold(box, "short", "Brief ring", first, 2, full-1);
        gap(box, 10);
        threshold(box, "full", "Full ring", full, first+1, 8);
        gap(box, 14);
        text(box, "Within 15 minutes, brief rings last up to 5 seconds. Full rings last until the call ends or you silence them. Meeting adds 2 to both settings.", 14, MUTED, false);
        divider(box);
        setting(box, "gradual", "Gradual volume", "Start softly and build up within your media volume.", true);
        section("Sleep schedule");
        box = card(WHITE);
        pair(box, "From " + time(policy.start), () -> chooseTime("start", policy.start, policy.end),
                "Until " + time(policy.end), () -> chooseTime("end", policy.end, policy.start));
        gap(box, 12);
        text(box, "Applies daily when Sleep mode is selected. Outside these hours, even VIPs get no extra ring.", 14, MUTED, false);
        section("Nightly reset");
        box = card(WHITE);
        setting(box, "bridge", "Midnight protection", "Keep only the last 15 minutes across midnight. Turn off for a strict reset. Changing this clears current history.", true);
    }

    void people() {
        LinearLayout box = card(WHITE);
        setting(box, "unknown", "Allow unsaved numbers", "When off, only saved contacts and VIPs qualify. Private numbers never qualify.", true);
        if (!app.allowed(Manifest.permission.READ_CONTACTS)) {
            gap(box, 12);
            button(box, "Allow contact checks", MINT, () -> requestPermissions(new String[]{Manifest.permission.READ_CONTACTS}, 7));
            gap(box, 6);
            text(box, "Without access, turning off unsaved callers leaves only VIPs.", 13, MUTED, false);
        }
        list("vip", "VIP contacts", "Full ring on the first eligible call, including in Study and Meeting.");
        list("block", "Spam exclusions", "No extra alerts for these numbers, system blocks or failed caller verification. This does not reject calls.");
    }
    void list(String key, String title, String hint) {
        section(title);
        LinearLayout box = card(WHITE);
        text(box, hint, 14, MUTED, false);
        for (String entry : app.entries(key)) {
            gap(box, 10);
            LinearLayout line = row(box);
            flex(text(line, entry.substring(entry.indexOf('|')+1), 16, INK, true));
            button(line, "Remove", PAPER, () -> {
                Set<String> items = app.entries(key);
                items.remove(entry);
                p.edit().putStringSet(key, items).apply();
                draw();
            });
        }
        gap(box, 14);
        button(box, key.equals("vip") ? "+  Add VIP" : "+  Mark spam", MINT, () -> {
            LinearLayout form = stack();
            pad(form, 22, 8);
            EditText name = input(form, "Nickname (optional)", false);
            EditText number = input(form, "+ country code and number", true);
            text(form, "Adding a number moves it out of the other list. Only the nickname, last two digits and a private identifier are saved.", 13, MUTED, false);
            new AlertDialog.Builder(this).setTitle(title).setView(form).setNegativeButton("Cancel", null)
                    .setPositiveButton("Add", (d,w) -> app.add(key, number.getText().toString().trim(),
                            name.getText().toString().trim(), this::draw)).show();
        });
    }

    void test() {
        if (app.phone != null && !app.phone.sessions.isEmpty()) { app.toast("Wait until the call ends"); return; }
        String issue = app.soundIssue();
        if (issue != null) { app.toast(issue); return; }
        new AlertDialog.Builder(this).setTitle("Play a 5-second chime?")
                .setMessage("Uses media volume, even in silent mode. Check the volume and connected headphones first. This test checks sound only.")
                .setNegativeButton("Cancel", null).setPositiveButton("Play", (d,w) -> {
                    if (!app.sound.play(-1, true, () -> app.phone == null || app.phone.sessions.isEmpty())) {
                        app.toast("Unable to start sound"); return;
                    }
                    testing = new AlertDialog.Builder(this).setTitle("Did you hear the chime?")
                            .setMessage("Either button stops the test immediately.")
                            .setNegativeButton("No · stop", (a,b) -> {
                                p.edit().putBoolean("heard", false).putBoolean("enabled", false).apply(); draw();
                            })
                            .setPositiveButton("Yes · stop", (a,b) -> { p.edit().putBoolean("heard", true).apply(); draw(); })
                            .create();
                    testing.setOnDismissListener(v -> { app.sound.stop(-1); testing = null; });
                    testing.show();
                }).show();
    }
    void system(Intent intent) {
        try { startActivity(intent); } catch (RuntimeException e) { app.toast("Open Android settings for this app"); }
    }
    void setup() {
        String issue = app.setupIssue();
        LinearLayout status = card(PINE);
        text(status, issue == null ? "Setup complete" : "Setup needed", 22, WHITE, true);
        gap(status, 9);
        text(status, issue == null ? "Test a real call on a spare device before relying on alerts." : issue, 15, MINT, false);
        gap(status, 10);
        text(status, "Test build. This replaces the Phone app for ordinary calls. It uses a media chime in silent mode and respects Do Not Disturb. Bluetooth may change where it plays.", 14, WHITE, false);
        LinearLayout box = card(WHITE);
        button(box, app.notified() ? "✓  Call notifications" : "Allow call notifications", MINT, () -> {
            if (Build.VERSION.SDK_INT >= 33 && !app.allowed(Manifest.permission.POST_NOTIFICATIONS) &&
                    !p.getBoolean("asked", false)) {
                p.edit().putBoolean("asked", true).apply();
                requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 8);
            } else system(new Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
                    .putExtra(Settings.EXTRA_APP_PACKAGE, getPackageName()).putExtra(Settings.EXTRA_CHANNEL_ID, Assistant.CHANNEL));
        });
        gap(box, 8);
        button(box, app.allowed(Manifest.permission.CALL_PHONE) ? "✓  Phone permission" : "Allow phone calls", MINT,
                () -> requestPermissions(new String[]{Manifest.permission.CALL_PHONE}, 9));
        gap(box, 8);
        button(box, app.dialer() ? "✓  Default phone · change" : "Choose default phone", MINT, () -> {
            if (!app.notified() || !app.allowed(Manifest.permission.CALL_PHONE)) {
                app.toast("Enable call notifications and phone access first"); return;
            }
            RoleManager roles = getSystemService(RoleManager.class);
            if (app.dialer()) system(new Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS));
            else if (roles.isRoleAvailable(RoleManager.ROLE_DIALER)) system(roles.createRequestRoleIntent(RoleManager.ROLE_DIALER));
            else app.toast("This device cannot change its phone app");
        });
        gap(box, 8);
        button(box, p.getBoolean("heard", false) ? "✓  Test again" : "Test emergency ring", GREEN, this::test);
        divider(box);
        text(box, app.fullScreen() ? "Full-screen calls allowed" : "Full-screen calls disabled", 16, INK, true);
        if (!app.fullScreen()) button(box, "Review lock screen access", MINT, () ->
                system(new Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, Uri.parse("package:" + getPackageName()))));
        gap(box, 10);
        text(box, "Both SIMs share one caller history. Phone state helps match local numbers across regions.", 14, MUTED, false);
        gap(box, 8);
        button(box, app.allowed(Manifest.permission.READ_PHONE_STATE) ? "✓  SIM access" : "Allow SIM detection", PAPER,
                () -> requestPermissions(new String[]{Manifest.permission.READ_PHONE_STATE}, 10));
        gap(box, 8);
        button(box, "Android app permissions", PAPER, () -> system(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.parse("package:" + getPackageName()))));
        section("On this device");
        box = card(WHITE);
        text(box, "No uploads, tracking or recordings. Clearing data leaves your system call log and Android permissions unchanged.", 14, MUTED, false);
        gap(box, 12);
        button(box, "Clear call history", PAPER, () -> confirm(false));
        gap(box, 8);
        button(box, "Reset all app data", RED, () -> confirm(true));
    }
    void confirm(boolean all) {
        new AlertDialog.Builder(this).setTitle(all ? "Reset the assistant?" : "Clear repeat calls?")
                .setMessage(all ? "Remove VIPs, exclusions and settings, clear counters and turn off protection." :
                        "Reset repeat calls and today’s count. Keep contacts and preferences.")
                .setNegativeButton("Cancel", null).setPositiveButton("Clear", (d,w) ->
                    app.clear(all, () -> { app.toast("Cleared"); go(0); })).show();
    }
}
