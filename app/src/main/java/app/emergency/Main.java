package app.emergency;

import android.Manifest;
import android.app.*;
import android.content.*;
import android.net.Uri;
import android.os.*;
import android.view.*;
import android.widget.*;
import java.util.*;

public final class Main extends Screen {
    private SharedPreferences p;
    private int page;
    private LaunchFlow launch;
    private boolean entering = true;
    private AlertDialog testing;
    private static final int PICK_AUDIO = 42;
    private int previewGeneration;
    private boolean importing;
    private boolean visible;
    private static final int[] NAMES = {R.string.always, R.string.sleep, R.string.study, R.string.meeting};
    private final Runnable tick = new Runnable() {
        public void run() { if (!entering && (page == 0 || page == 6) && testing == null) draw(); app.ui.postDelayed(this, 30000); }
    };

    @Override protected void attachBaseContext(Context base) {
        super.attachBaseContext(Language.context(base));
    }

    void languageButton(LinearLayout box) {
        String label = getString(R.string.language);
        if (!Language.english(this)) label += " / Language";
        button(box, label + "  ·  " + Language.currentName(this),
                WHITE, () -> Language.choose(this));
        gap(box, 12);
    }

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        p = app.prefs;
        page = state == null ? ProtectionWidget.page(getIntent()) : state.getInt("page");
        launch = new LaunchFlow(this);
        if (Build.VERSION.SDK_INT >= 33)
            getOnBackInvokedDispatcher().registerOnBackInvokedCallback(
                    android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT, this::navigateBack);
        launch.start(state);
    }
    @Override protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        int destination = ProtectionWidget.page(intent);
        if (destination != 0) go(destination);
    }
    @Override protected void onSaveInstanceState(Bundle state) {
        state.putInt("page", page);
        launch.save(state);
        super.onSaveInstanceState(state);
    }
    @Override protected void onStart() {
        super.onStart();
        app.visibleScreens++;
        if (app.monitor != null && !app.monitor.checking()) app.monitor.cancelProbe();
    }

    @Override protected void onStop() {
        app.visibleScreens--;
        super.onStop();
    }

    @Override protected void onResume() {
        super.onResume();
        visible = true;
        app.refresh = this::draw;
        app.ui.postDelayed(tick, 30000);
        draw();
    }
    @Override protected void onPause() {
        app.ui.removeCallbacks(tick);
        visible = false;
        app.refresh = null;
        if (testing != null) testing.dismiss();
        super.onPause();
    }
    @Override public void onBackPressed() { navigateBack(); }

    private void navigateBack() {
        if (entering && launch.back()) return;
        if (entering || page == 0) moveTaskToBack(true);
        else go(0);
    }

    boolean canPrompt() { return visible && !isFinishing() && !isDestroyed(); }

    void go(int next) {
        previewGeneration++;
        importing = false;
        page = next;
        draw();
        scroll.scrollTo(0, 0);
    }
    void draw() {
        if (isFinishing() || isDestroyed()) return;
        root.removeAllViews();
        boolean previous = entering;
        entering = launch.showIfNeeded();
        if (entering) {
            if (!previous) page = 0;
            scroll.scrollTo(0, 0);
            return;
        }
        if (previous) scroll.scrollTo(0, 0);
        LinearLayout header = row(root);
        if (page != 0) {
            button(header, "‹  " + getString(R.string.back), WHITE, () -> go(0));
            gap(header, 12);
            flex(text(header, new String[]{"", getString(R.string.rules), getString(R.string.callers), getString(R.string.privacy), getString(R.string.tone), getString(R.string.background), getString(R.string.bedtime)}[page], 22, INK, true));
        } else {
            ImageView logo = new ImageView(this);
            logo.setImageResource(R.drawable.shield);
            header.addView(logo, dp(36), dp(36));
            gap(header, 8);
            flex(text(header, getString(R.string.app_name), 18, INK, true));
            gap(header, 10);
            button(header, getString(R.string.background), WHITE, () -> go(5));
        }
        gap(root, 18);
        switch (page) {
            case 1: rules(); break;
            case 2: people(); break;
            case 3: privacy(); break;
            case 4: tones(); break;
            case 5: background(); break;
            case 6: new Bedtime(this).render(); break;
            default: home();
        }
        gap(root, 20);
    }

    String time(int minutes) { return String.format(getResources().getConfiguration().getLocales().get(0), "%02d:%02d", minutes/60, minutes%60); }
    String description(Policy policy) {
        switch (policy.mode) {
            case SLEEP: return time(policy.start) + " – " + time(policy.end) + "  ·  " + sleepDays();
            case STUDY: return getString(R.string.only_vip);
            case MEETING: return getString(R.string.meeting_hint);
            default: return getString(R.string.always_hint);
        }
    }
    void home() {
        Policy policy = app.policy();
        String issue = app.protectionIssue();
        boolean on = app.enabled();
        boolean active = app.scheduled(policy, java.time.LocalDateTime.now());
        LinearLayout hero = card(PINE);
        LinearLayout top = row(hero);
        TextView name = text(top, getString(R.string.protection).toUpperCase(getResources().getConfiguration().getLocales().get(0)), 12, 0xffa2eacb, true);
        if (Language.english(this)) name.setLetterSpacing(.12f);
        flex(name);
        Switch toggle = new Switch(this);
        toggle.setContentDescription(getString(R.string.enable_toggle));
        toggle.setChecked(on);
        toggle.setMinimumHeight(dp(48));
        toggle.setThumbTintList(android.content.res.ColorStateList.valueOf(on ? 0xff88efbd : WHITE));
        toggle.setTrackTintList(android.content.res.ColorStateList.valueOf(0xff63837e));
        top.addView(toggle);
        toggle.setOnCheckedChangeListener((v, value) -> {
            if (value && issue != null) {
                app.toast(issue);
                if (policy.mode == Policy.Mode.STUDY && app.entries("vip").isEmpty()) go(2);
                else if (p.getBoolean("fault", false)) go(3);
                else draw();
                return;
            }
            if (value) app.startProtection();
            else app.disableProtection();
            draw();
        });
        boolean waiting = on && app.monitor == null;
        text(hero, !on ? getString(R.string.widget_off) : waiting ? getString(R.string.inactive) : issue != null ? getString(R.string.check) :
                !active ? getString(R.string.scheduled) : app.silent() ? getString(R.string.active) : getString(R.string.standby), 29, WHITE, true);
        gap(hero, 8);
        text(hero, waiting ? getString(R.string.restart_monitor) :
                issue != null ? issue : !on ? getString(R.string.service_hint) :
                !active ? getString(R.string.schedule) + "  ·  " + description(policy) : app.silent() ?
                getString(R.string.ready_silent) : getString(R.string.silent_hint),
                15, MINT, false);
        gap(hero, 18);
        LinearLayout bottom = row(hero);
        flex(text(bottom, getString(R.string.today_count, app.today()), 15, WHITE, true));
        flex(button(bottom, getString(R.string.privacy), MINT, () -> go(3)));

        languageButton(root);
        LinearLayout status = card(WHITE);
        link(status,getString(R.string.bedtime), issue != null ? issue : app.restricted() ? getString(R.string.check_battery) :
                !app.allowed(Manifest.permission.READ_CONTACTS) ? getString(R.string.skips_saved) :
                        getString(R.string.check_all),6);
        section(getString(R.string.mode));
        for (int i = 0; i < 4; i += 2) {
            LinearLayout line = row(root);
            for (int j = i; j < i + 2; j++) {
                final int index = j;
                boolean selected = policy.mode.ordinal() == j;
                Button option = button(line, (selected ? "✓  " : "") + getString(NAMES[j]), selected ? GREEN : WHITE,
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
        link(options, getString(R.string.rules), policy.mode == Policy.Mode.STUDY ? getString(R.string.first_vip) :
                getString(R.string.rule_summary, policy.brief, policy.full), 1);
        divider(options);
        link(options, getString(R.string.tone), getString(R.string.sound_summary, app.sound.displayName()), 4);
        divider(options);
        link(options, getString(R.string.contacts), getString(R.string.people_summary, app.entries("vip").size(), app.entries("block").size()), 2);
        button(root, getString(R.string.test), GREEN, this::test);
        gap(root, 10);
        TextView info = text(root, getString(R.string.offline), 13, MUTED, false);
        info.setGravity(Gravity.CENTER);
        info.setWidth(getResources().getDisplayMetrics().widthPixels);
    }
    void divider(LinearLayout box) {
        gap(box, 13);
        View rule = new View(this);
        rule.setBackgroundColor(dark ? 0xff324942 : 0xffe4ebe7);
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
        control.setTextColor(inkColor(INK));
        control.setMinimumHeight(dp(48));
        control.setChecked(p.getBoolean(key, def));
        box.addView(control, -1, -2);
        text(box, hint, 14, MUTED, false);
        control.setOnCheckedChangeListener((v, checked) -> {
            p.edit().putBoolean(key, checked).apply();
            if (key.equals("bridge")) app.clear(false, false, this::draw);
            if (key.equals("diagnostics")) {
                if (!checked) app.forgetDecision();
                draw();
            }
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
        minus.setContentDescription(getString(R.string.decrease, title));
        plus.setContentDescription(getString(R.string.increase, title));
    }
    void chooseTime(String key, int value, int other) {
        new TimePickerDialog(this, (v,h,m) -> {
            int t = h*60+m;
            if (t == other) { app.toast(getString(R.string.invalid_time)); return; }
            p.edit().putInt(key, t).apply();
            draw();
        }, value/60, value%60, true).show();
    }
    String sleepDays() {
        int days = p.getInt("days",127);
        if (days == 127) return getString(R.string.daily);
        if (days == 31) return getString(R.string.weekday);
        if (days == 96) return getString(R.string.weekend);
        StringJoiner names = new StringJoiner(", ");
        for (java.time.DayOfWeek day : java.time.DayOfWeek.values())
            if ((days & (1 << day.ordinal())) != 0)
                names.add(day.getDisplayName(java.time.format.TextStyle.SHORT,getResources().getConfiguration().getLocales().get(0)));
        return names.toString();
    }
    private void chooseDays() {
        String[] names = new String[7];
        boolean[] selected = new boolean[7];
        for (java.time.DayOfWeek day : java.time.DayOfWeek.values()) {
            names[day.ordinal()] = day.getDisplayName(java.time.format.TextStyle.FULL, getResources().getConfiguration().getLocales().get(0));
            selected[day.ordinal()] = (p.getInt("days",127) & (1 << day.ordinal())) != 0;
        }
        AlertDialog dialog = new AlertDialog.Builder(this).setTitle(getString(R.string.days))
                .setMultiChoiceItems(names,selected,(d,i,on) -> selected[i]=on)
                .setNegativeButton(getString(R.string.cancel),null).setPositiveButton(getString(R.string.save),null).show();
        dialog.getButton(DialogInterface.BUTTON_POSITIVE).setOnClickListener(v -> {
            int mask = 0;
            for (int i=0; i<7; i++) if (selected[i]) mask |= 1 << i;
            if (mask == 0) { app.toast(getString(R.string.empty_days)); return; }
            p.edit().putInt("days",mask).apply();
            dialog.dismiss();
            draw();
        });
    }
    void rules() {
        int first = p.getInt("short", 3), full = p.getInt("full", 5);
        Policy policy = app.policy();
        LinearLayout box = card(WHITE);
        threshold(box, "short", getString(R.string.short_ring), first, 2, full-1);
        gap(box, 10);
        threshold(box, "full", getString(R.string.full_ring), full, first+1, 8);
        gap(box, 14);
        text(box, getString(R.string.rules_hint), 14, MUTED, false);
        divider(box);
        setting(box, "gradual", getString(R.string.gradual), getString(R.string.gradual_hint), true);
        section(getString(R.string.schedule));
        box = card(WHITE);
        pair(box, getString(R.string.from_time, time(policy.start)), () -> chooseTime("start", policy.start, policy.end),
                getString(R.string.until_time, time(policy.end)), () -> chooseTime("end", policy.end, policy.start));
        gap(box, 12);
        button(box, sleepDays(), MINT, this::chooseDays);
        gap(box,10);
        text(box, getString(R.string.days_hint), 14, MUTED, false);
        section(getString(R.string.night));
        box = card(WHITE);
        setting(box, "bridge", getString(R.string.midnight), getString(R.string.midnight_hint), true);
    }

    void people() {
        LinearLayout box = card(WHITE);
        setting(box, "unknown", getString(R.string.unknown), getString(R.string.unknown_hint), true);
        if (!app.contactsEnabled()) {
            gap(box, 12);
            button(box, getString(R.string.contact_options), MINT, () -> go(3));
            gap(box, 6);
            text(box, getString(R.string.no_contacts), 13, MUTED, false);
        }
        if (app.muteCount() > 0) {
            section(getString(R.string.mutes));
            LinearLayout paused = card(WHITE);
            text(paused,getString(R.string.muted_count, app.muteCount()),15,INK,true);
            gap(paused,10);
            button(paused,getString(R.string.unmute),MINT, app::undoMutes);
        }
        list("custom", getString(R.string.user_rule), getString(R.string.custom_hint));
        list("vip", getString(R.string.vip), getString(R.string.vip_hint));
        list("block", getString(R.string.spam), getString(R.string.spam_hint));
    }
    void list(String key, String title, String hint) {
        section(title);
        LinearLayout box = card(WHITE);
        text(box, hint, 14, MUTED, false);
        for (String entry : app.entries(key)) {
            gap(box, 10);
            LinearLayout line = row(box);
            String label = entry.substring(entry.indexOf('|')+1);
            if (key.equals("custom")) {
                String[] fields = entry.split("[|]",4);
                if (fields.length == 4) label = fields[3] + "\n" + getString(R.string.rule_pair, fields[1], fields[2]);
            }
            flex(text(line,label,16,INK,true));
            button(line, getString(R.string.remove), PAPER, () -> {
                Set<String> items = app.entries(key);
                items.remove(entry);
                p.edit().putStringSet(key, items).apply();
                draw();
            });
        }
        gap(box, 14);
        if (key.equals("custom")) {
            button(box, getString(R.string.add_rule), MINT, this::customDialog);
            return;
        }
        button(box, key.equals("vip") ? getString(R.string.add_vip) : getString(R.string.add_block), MINT, () -> {
            LinearLayout form = stack();
            pad(form, 22, 8);
            EditText name = input(form, getString(R.string.nickname), false);
            EditText number = input(form, getString(R.string.number_hint), true);
            text(form, getString(R.string.stored_details), 13, MUTED, false);
            new AlertDialog.Builder(this).setTitle(title).setView(form).setNegativeButton(getString(R.string.cancel), null)
                    .setPositiveButton(getString(R.string.add), (d,w) -> app.add(key, number.getText().toString().trim(),
                            name.getText().toString().trim(), this::draw)).show();
        });
    }

    private void customDialog() {
        LinearLayout form = stack();
        pad(form,20,8);
        EditText name = input(form,getString(R.string.nickname),false);
        EditText number = input(form,getString(R.string.number_hint),true);
        text(form,getString(R.string.replace_rule),14,MUTED,false);
        LinearLayout line = row(form);
        int[] values = {3,5};
        for (int i=0;i<2;i++) {
            int index = i;
            LinearLayout column = stack();
            line.addView(column);
            flex(column);
            text(column, i == 0 ? getString(R.string.short_ring) : getString(R.string.full_ring),15,INK,true);
            NumberPicker picker = new NumberPicker(this);
            picker.setMinValue(2+i);
            picker.setMaxValue(7+i);
            picker.setValue(values[i]);
            picker.setWrapSelectorWheel(false);
            picker.setDescendantFocusability(ViewGroup.FOCUS_BLOCK_DESCENDANTS);
            picker.setOnValueChangedListener((v,b,a) -> values[index]=a);
            column.addView(picker);
        }
        ScrollView container = new ScrollView(this);
        container.addView(form);
        AlertDialog dialog = new AlertDialog.Builder(this).setTitle(getString(R.string.user_rule))
                .setView(container).setNegativeButton(getString(R.string.cancel),null).setPositiveButton(getString(R.string.save),null).show();
        dialog.getButton(DialogInterface.BUTTON_POSITIVE).setOnClickListener(v -> {
            if (values[0] >= values[1]) { app.toast(getString(R.string.invalid_rule)); return; }
            app.add("custom",number.getText().toString().trim(),name.getText().toString().trim(),
                    values[0],values[1],() -> { dialog.dismiss(); draw(); });
        });
    }

    void tones() {
        LinearLayout current = card(PINE);
        text(current, getString(R.string.current_sound), 12, MINT, true);
        gap(current, 7);
        text(current, app.sound.displayName(), 25, WHITE, true);
        gap(current, 8);
        text(current, getString(R.string.duration_hint), 14, MINT, false);
        gap(current, 14);
        button(current, getString(R.string.test_sound), MINT, this::test);

        LinearLayout custom = card(WHITE);
        text(custom, getString(R.string.import_title), 17, INK, true);
        gap(custom, 8);
        text(custom, getString(R.string.import_hint), 14, MUTED, false);
        gap(custom, 12);
        Button pick = button(custom, importing ? getString(R.string.preparing) : getString(R.string.pick), GREEN, () -> {
            Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                    .setType("audio/*").putExtra(Intent.EXTRA_LOCAL_ONLY, true)
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            try { startActivityForResult(intent, PICK_AUDIO); }
            catch (ActivityNotFoundException e) { app.toast(getString(R.string.no_picker)); }
        });
        pick.setEnabled(!importing);

        section(getString(R.string.built_in));
        text(root, getString(R.string.preview_hint), 14, MUTED, false);
        gap(root, 12);
        LinearLayout list = card(WHITE);
        for (Tones tone : Tones.values()) {
            if (tone.ordinal() > 0) divider(list);
            LinearLayout line = row(list);
            boolean selected = tone.label.equals(app.sound.name());
            flex(text(line, (selected ? "✓  " : "") + app.sound.display(tone.label), 16, selected ? GREEN : INK, true));
            Button preview = button(line, "▶  " + getString(R.string.play), MINT, () -> preview(tone, null));
            preview.setContentDescription(getString(R.string.preview_name, app.sound.display(tone.label)));
        }
    }

    @Override public void onRequestPermissionsResult(int request, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(request, permissions, results);
        if (request == LaunchFlow.ACCESS) launch.permissionsReturned(permissions);
    }

    @Override protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request == LaunchFlow.ROLE) {
            launch.roleReturned();
            return;
        }
        if (request != PICK_AUDIO || result != RESULT_OK || data == null || data.getData() == null) return;
        Uri uri = data.getData();
        new AlertDialog.Builder(this).setTitle(getString(R.string.preview_question))
                .setMessage(getString(R.string.preview_length))
                .setNegativeButton(getString(R.string.cancel), null)
                .setPositiveButton(getString(R.string.play), (d,w) -> preview(null, uri)).show();
    }

    private boolean idlePhone() { return app.callState() == android.telephony.TelephonyManager.CALL_STATE_IDLE; }

    private void preview(Tones tone, Uri uri) {
        if (!idlePhone()) { app.toast(getString(R.string.busy_call)); return; }
        String issue = app.soundIssue();
        if (issue != null) { app.toast(issue); return; }
        int request = ++previewGeneration;
        String name = tone == null ? Sound.CUSTOM : tone.label;
        if (tone == null) { importing = true; draw(); }
        // Decode off both the UI and the incoming call worker.
        new Thread(() -> {
            short[] result;
            try { result = tone == null ? AudioImport.read(app, uri) : tone.render(); }
            catch (Exception e) { result = null; }
            short[] samples = result;
            app.ui.post(() -> {
                if (request != previewGeneration || isDestroyed() || isFinishing()) return;
                importing = false;
                if (!visible || page != 4 || testing != null) return;
                draw();
                if (samples == null) {
                    app.toast(getString(R.string.bad_clip));
                    return;
                }
                if (!app.sound.play(-2, true, this::idlePhone, samples)) {
                    app.toast(getString(R.string.no_preview));
                    return;
                }
                testing = new AlertDialog.Builder(this).setTitle(app.sound.display(name))
                        .setMessage(getString(R.string.use_hint))
                        .setNegativeButton(getString(R.string.stop_audio), null)
                        .setPositiveButton(getString(R.string.use_sound), (d,w) -> app.sound.select(name, samples, () -> {
                            app.toast(getString(R.string.selected_name, app.sound.display(name)));
                            draw();
                            scroll.scrollTo(0, 0);
                        })).create();
                testing.setOnDismissListener(d -> { app.sound.stop(-2); testing = null; });
                testing.show();
            });
        }, "Alert preview").start();
    }

    void test() {
        if (!idlePhone()) { app.toast(getString(R.string.busy_call)); return; }
        String issue = app.soundIssue();
        if (issue != null) { app.toast(issue); return; }
        new AlertDialog.Builder(this).setTitle(getString(R.string.test_name, app.sound.displayName()))
                .setMessage(getString(R.string.test_hint))
                .setNegativeButton(getString(R.string.cancel), null).setPositiveButton(getString(R.string.play), (d,w) -> playTest()).show();
    }

    void playTest() {
        if (testing != null || !idlePhone()) { app.toast(getString(R.string.busy_preview)); return; }
        if (!app.sound.play(-1, true, this::idlePhone)) {
            app.toast(getString(R.string.check_volume));
            draw();
            return;
        }
        testing = new AlertDialog.Builder(this).setTitle(getString(R.string.heard_question))
                .setMessage(getString(R.string.stop_hint))
                .setNegativeButton(getString(R.string.heard_no), (a,b) -> {
                    p.edit().putBoolean("heard", false).apply();
                    if (app.enabled()) app.disableProtection();
                    app.toast(getString(R.string.retry_volume));
                    draw();
                })
                .setPositiveButton(getString(R.string.heard_yes), (a,b) -> {
                    p.edit().putBoolean("heard", true).apply();
                    if (entering) launch.soundConfirmed();
                    else draw();
                })
                .create();
        testing.setOnDismissListener(v -> { app.sound.stop(-1); testing = null; });
        testing.show();
    }
    void system(Intent intent) {
        try { startActivity(intent); } catch (RuntimeException e) { app.toast(getString(R.string.app_settings)); }
    }
    private void background() {
        ProtectionService service = app.monitor;
        boolean live = service != null && app.enabled();
        LinearLayout box = card(PINE);
        text(box, live ? getString(R.string.monitor_on) : getString(R.string.monitor_off), 23, WHITE, true);
        gap(box, 9);
        text(box, app.batteryStatus(), 16, MINT, true);
        gap(box, 10);
        text(box, getString(R.string.phone_unchanged), 15, WHITE, false);
        gap(box, 12);
        button(box, live ? getString(R.string.stop) : getString(R.string.start), MINT, () -> {
            if (live) app.disableProtection();
            else if (app.protectionIssue() != null) app.toast(app.protectionIssue());
            else app.startProtection();
        });

        section(getString(R.string.background_sound));
        box = card(WHITE);
        text(box, getString(R.string.background_steps), 15, INK, false);
        gap(box, 12);
        text(box, getString(R.string.test_scope), 14, MUTED, false);
        gap(box, 12);
        boolean testing = live && service.checking();
        Button check = button(box, testing ? getString(R.string.cancel_probe) : getString(R.string.start_probe), GREEN, () -> {
            if (testing) { service.cancelProbe(); return; }
            if (!idlePhone()) { app.toast(getString(R.string.busy_call)); return; }
            if (app.soundIssue() != null) { app.toast(app.soundIssue()); return; }
            service.scheduleProbe();
        });
        check.setEnabled(live);
        if (!live) check.setAlpha(.45f);
        gap(box, 12);
        if (testing) text(box, getString(R.string.press_home), 15, GREEN, true);
        else if (!live) text(box, getString(R.string.test_disabled), 14, MUTED, false);
        else if (p.contains("probe")) {
            String stamp = java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.SHORT,
                    java.text.DateFormat.SHORT, getResources().getConfiguration().getLocales().get(0))
                    .format(new Date(p.getLong("probeTime", 0)));
            text(box, stamp + "  ·  " + app.probeMessage(), 14, MUTED, false);
        }

        if (live && !testing && app.probeStarted()) {
            gap(box,10);
            text(box,p.contains("probeHeard") ? (p.getBoolean("probeHeard",false) ?
                    getString(R.string.heard_ok) : getString(R.string.unheard)) :
                    getString(R.string.heard_test),15,INK,true);
            gap(box,8);
            pair(box,getString(R.string.no), () -> recordProbe(false),getString(R.string.yes),() -> recordProbe(true));
        }
        section(getString(R.string.battery_settings));
        box = card(WHITE);
        text(box, getString(R.string.battery_help), 15, MUTED, false);
        gap(box, 12);
        button(box, getString(R.string.battery_review), MINT, launch::appSettings);
        gap(box, 8);
        button(box, getString(R.string.optimize), PAPER, launch::batterySettings);
    }

    private void recordProbe(boolean heard) {
        p.edit().putBoolean("probeHeard",heard).apply();
        draw();
    }

    void privacy() {
        button(root, getString(R.string.review), GREEN, launch::review);
        gap(root, 14);
        LinearLayout box = card(PINE);
        text(box, getString(R.string.role), 19, WHITE, true);
        gap(box, 9);
        text(box, getString(R.string.restore_filter), 15, MINT, false);
        gap(box, 14);
        button(box, getString(R.string.defaults), MINT, launch::defaultSettings);
        section(getString(R.string.optional_access));
        box = card(WHITE);
        if (app.allowed(Manifest.permission.READ_CONTACTS))
            setting(box, "useContacts", getString(R.string.saved), getString(R.string.saved_hint), true);
        else text(box, getString(R.string.contacts_disabled), 15, MUTED, false);
        gap(box, 12);
        button(box, getString(R.string.android_settings), PAPER, launch::appSettings);
        section(getString(R.string.device_data));
        box = card(WHITE);
        text(box, getString(R.string.data_hint), 14, MUTED, false);
        gap(box, 12);
        button(box, getString(R.string.clear_history), PAPER, () -> confirm(false));
        gap(box, 8);
        button(box, getString(R.string.reset), RED, () -> confirm(true));
    }
    void confirm(boolean all) {
        new AlertDialog.Builder(this).setTitle(all ? getString(R.string.reset_question) : getString(R.string.clear_question))
                .setMessage(all ? getString(R.string.reset_warning) :
                        getString(R.string.clear_warning))
                .setNegativeButton(getString(R.string.cancel), null).setPositiveButton(getString(R.string.clear), (d,w) ->
                    app.clear(all, () -> { app.toast(getString(R.string.cleared)); go(0); })).show();
    }
}
