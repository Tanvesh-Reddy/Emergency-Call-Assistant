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
    static final int APPEARANCE = 7;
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
        super.attachBaseContext(Palette.applyDisplay(Language.context(base)));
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
        if (app.monitor != null) app.monitor.updateNotice();
        app.syncWidget();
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
        if (Palette.chosen(p) != palette) applyPalette();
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
            actionIcon(header,R.drawable.ic_back,getString(R.string.back),() -> go(0));
            gap(header, 5);
            flex(text(header, new String[]{"", getString(R.string.rules), getString(R.string.callers), getString(R.string.privacy), getString(R.string.tone), getString(R.string.background), getString(R.string.bedtime),getString(R.string.appearance)}[page], 22, INK, true)).setAccessibilityHeading(true);
        } else {
            badge(header,R.drawable.ic_protect,inkColor(accent),38,26);
            gap(header,10);
            flex(text(header,getString(R.string.app_name),21,INK,true));
            actionIcon(header,R.drawable.ic_globe,getString(R.string.language) + " / Language",() -> Language.choose(this));
            actionIcon(header,R.drawable.ic_palette,getString(R.string.appearance),() -> go(APPEARANCE));
        }
        gap(root, 12);
        switch (page) {
            case 1: rules(); break;
            case 2: people(); break;
            case 3: privacy(); break;
            case 4: tones(); break;
            case 5: background(); break;
            case 6: new Bedtime(this).render(); break;
            case APPEARANCE: appearance(); break;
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
        boolean waiting = on && app.monitor == null;
        String warning = on && !waiting ? new Readiness(app).warning() : null;
        boolean meeting = policy.mode == Policy.Mode.MEETING;
        boolean ready = on && !waiting && issue == null && active && (meeting || app.silent());
        LinearLayout hero = stack();
        hero.setBackground(new Scene(palette,false,dp(24)));
        hero.setMinimumHeight(dp(184));
        hero.setPadding(dp(19),dp(12),dp(15),dp(17));
        root.addView(hero,-1,-2);
        LinearLayout top = row(hero);
        int title = !on ? R.string.widget_off : waiting ? R.string.inactive : warning != null ? R.string.check :
                !active ? R.string.scheduled : ready ? R.string.active : R.string.standby;
        flex(text(top,getString(title),25,WHITE,true)).setAccessibilityHeading(true);
        gap(top,7);
        Switch toggle = new Switch(this);
        toggle.setContentDescription(getString(R.string.enable_toggle));
        toggle.setChecked(on);
        tintSwitch(toggle,true);
        top.addView(toggle);
        toggle.setOnCheckedChangeListener((v, value) -> {
            String blocker = value ? app.activationIssue() : null;
            if (blocker != null) {
                app.toast(blocker);
                if (policy.mode == Policy.Mode.STUDY && app.entries("vip").isEmpty()) go(2);
                else if (p.getBoolean("fault", false)) go(3);
                else draw();
                return;
            }
            if (value) app.startProtection();
            else app.disableProtection();
            draw();
        });
        String message = waiting ? getString(R.string.restart_monitor) :
                issue != null ? issue : !on ? getString(R.string.service_hint) :
                !active ? getString(R.string.schedule) + "  ·  " + description(policy) :
                meeting ? getString(!app.silent() ? R.string.meeting_backup :
                        app.entries("vip").isEmpty() ? R.string.meeting_empty : R.string.meeting_hint) :
                getString(ready ? R.string.ready_silent : R.string.silent_hint);
        LinearLayout copy = row(hero);
        flex(text(copy,message,14,0xfff2f5ff,false)).setBreakStrategy(android.text.Layout.BREAK_STRATEGY_BALANCED);
        copy.addView(new Space(this),dp(107),1);
        hero.addView(new Space(this),new LinearLayout.LayoutParams(-1,dp(20),1));
        LinearLayout bottom = row(hero);
        glyph(bottom,R.drawable.ic_bell,palette.glow,17);
        gap(bottom,7);
        text(bottom,getString(R.string.today_count,app.today()),13,WHITE,true);
        pad(bottom,10,7);
        bottom.setBackground(bg(0x25ffffff,16));
        bottom.setLayoutParams(new LinearLayout.LayoutParams(-2,-2));
        hero.setTooltipText(getString(R.string.background));
        tap(hero,() -> go(5),24);
        glyph(bottom,R.drawable.ic_right,WHITE,14);
        gap(root,12);
        if (waiting && app.activationIssue() == null)
            button(root,getString(R.string.start),accent,app::startProtection);
        String alert = waiting ? getString(R.string.restart_monitor) : warning != null ? warning : issue;
        LinearLayout status = card(WHITE);
        pad(status,15,11);
        String detail = alert == null || message.equals(alert) ? getString(R.string.check_all) : alert;
        link(status,getString(R.string.bedtime),detail,
                6,alert == null ? R.drawable.ic_moon : R.drawable.ic_warn,
                alert == null ? inkColor(accent) : (dark ? 0xffffbd7d : 0xffa45218));
        section(getString(R.string.mode));
        choices(NAMES,new int[]{R.drawable.ic_protect,R.drawable.ic_moon,R.drawable.ic_book,R.drawable.ic_case},
                policy.mode.ordinal(), index -> {
                    app.selectMode(Policy.Mode.values()[index]);
                    draw();
                });
        gap(root,10);
        LinearLayout caption = row(root);
        glyph(caption,R.drawable.ic_time,inkColor(MUTED),15);
        gap(caption,6);
        flex(text(caption,meeting ? getString(R.string.meeting_info) : description(policy),13,MUTED,false));
        gap(root,13);
        section(getString(R.string.alert_settings));
        LinearLayout options = card(WHITE);
        pad(options,15,12);
        link(options, getString(R.string.rules), meeting ? getString(R.string.meeting_hint) :
                policy.mode == Policy.Mode.STUDY ? getString(R.string.first_vip) :
                getString(R.string.rule_summary, policy.brief, policy.full), 1,R.drawable.ic_rules,inkColor(accent));
        divider(options);
        link(options, getString(R.string.tone), meeting ? app.sound.displayName() : getString(R.string.sound_summary,app.sound.displayName()),
                4,R.drawable.ic_audio,dark ? 0xff71d8c6 : 0xff008578);
        divider(options);
        link(options, getString(R.string.contacts), getString(R.string.people_summary,
                app.entries("vip").size(),app.entries("block").size()), 2,R.drawable.ic_people,dark ? 0xfff4bc82 : 0xffac6019);
        Button testButton = button(root,getString(R.string.test),accent,this::test);
        testButton.setCompoundDrawables(icon(R.drawable.ic_bell,WHITE,20),null,null,null);
        gap(root,18);
        LinearLayout preferences = card(WHITE);
        pad(preferences,15,12);
        link(preferences,getString(R.string.background),getString(on && !waiting ?
                R.string.monitor_on : R.string.monitor_off),5,R.drawable.ic_pulse,inkColor(accent));
        divider(preferences);
        link(preferences,getString(R.string.appearance),getString(palette.name),APPEARANCE,
                R.drawable.ic_palette,inkColor(accent));
        divider(preferences);
        link(preferences,getString(R.string.privacy),getString(R.string.offline),3,
                R.drawable.ic_lock,inkColor(MUTED));
    }

    private void appearance() {
        section(getString(R.string.display));
        int current = p.getInt(Palette.DISPLAY,Palette.SYSTEM);
        choices(new int[]{R.string.auto_theme,R.string.light_theme,R.string.dark_theme},
                new int[]{R.drawable.ic_device,R.drawable.ic_sun,R.drawable.ic_moon},current,position -> {
                    if (position==current) return;
                    p.edit().putInt(Palette.DISPLAY,position).apply();
                    recreate();
                });
        gap(root,9);
        text(root,getString(R.string.auto_help),14,MUTED,false);
        gap(root,16);
        section(getString(R.string.theme));
        text(root,getString(R.string.theme_hint),14,MUTED,false);
        gap(root,13);
        int columns = getResources().getConfiguration().fontScale>1.35f ||
                getResources().getConfiguration().screenWidthDp < 330 ? 1 : 2;
        LinearLayout line = null;
        for (Palette option : Palette.values()) {
            if (option.ordinal()%columns==0) {
                line=row(root);
                line.setBaselineAligned(false);
            } else gap(line,12);
            boolean chosen = palette == option;
            LinearLayout tile = stack();
            line.addView(tile,new LinearLayout.LayoutParams(0,-2,1));
            android.graphics.drawable.GradientDrawable border = bg(WHITE,18);
            int tint = dark ? option.bright : option.accent;
            border.setStroke(dp(chosen ? 2 : 1),chosen ? tint : lineColor());
            tile.setBackground(border);
            pad(tile,5,5);
            View sample = new View(this) {
                @Override protected void onMeasure(int widthSpec, int heightSpec) {
                    int w = MeasureSpec.getSize(widthSpec);
                    setMeasuredDimension(w,Math.round(w*.58f));
                }
            };
            sample.setBackground(new Scene(option,true,dp(14)));
            tile.addView(sample,-1,-2);
            LinearLayout title = row(tile);
            pad(title,7,9);
            flex(text(title,getString(option.name),15,INK,true));
            gap(title,3);
            if (chosen) badge(title,R.drawable.ic_check,tint,22,16);
            else {
                View swatch = new View(this);
                swatch.setBackground(bg(tint,9));
                title.addView(swatch,dp(14),dp(14));
            }
            tile.setContentDescription(getString(option.name));
            tile.setSelected(chosen);
            tile.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_YES);
            tap(tile,() -> {
                if (chosen) return;
                p.edit().putString(Palette.KEY,option.name()).apply();
                draw();
            },18);
            if (option.ordinal()%columns==columns-1) gap(root,12);
        }
        languageButton(root);
    }

    void divider(LinearLayout box) {
        gap(box,10);
        View rule = new View(this);
        rule.setBackgroundColor(lineColor());
        box.addView(rule, -1, dp(1));
        gap(box,10);
    }

    private void link(LinearLayout box, String title, String caption, int target,int symbol,int tint) {
        LinearLayout line = row(box);
        badge(line,symbol,tint,40,22);
        gap(line,12);
        LinearLayout labels = stack();
        line.addView(labels);
        flex(labels);
        text(labels,title,16,INK,true);
        gap(labels,2);
        text(labels,caption,13,MUTED,false);
        gap(line,5);
        glyph(line,R.drawable.ic_right,inkColor(MUTED),17);
        line.setMinimumHeight(dp(50));
        tap(line,() -> go(target),12);
    }

    void setting(LinearLayout box, String key, String label, String hint, boolean def) {
        Switch control = new Switch(this);
        control.setText(label);
        control.setTextSize(16);
        control.setTextColor(inkColor(INK));
        tintSwitch(control,false);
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
        Button plus = button(line, "+", pale, () -> { p.edit().putInt(key, value+1).apply(); draw(); });
        minus.setMinWidth(dp(48));
        plus.setMinWidth(dp(48));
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
        if (policy.mode == Policy.Mode.MEETING) {
            text(box, getString(R.string.meeting_hint), 17, INK, true);
            gap(box, 10);
            text(box, getString(R.string.meeting_info), 14, MUTED, false);
            gap(box, 10);
            text(box, getString(R.string.meeting_backup), 14, MUTED, false);
            button(box, getString(R.string.vip), pale, () -> go(2));
        } else {
            threshold(box, "short", getString(R.string.short_ring), first, 2, full-1);
            gap(box, 10);
            threshold(box, "full", getString(R.string.full_ring), full, first+1, 8);
            gap(box, 14);
            text(box, getString(R.string.rules_hint), 14, MUTED, false);
        }
        divider(box);
        setting(box, "gradual", getString(R.string.gradual), getString(R.string.gradual_hint), true);
        section(getString(R.string.schedule));
        box = card(WHITE);
        pair(box, getString(R.string.from_time, time(policy.start)), () -> chooseTime("start", policy.start, policy.end),
                getString(R.string.until_time, time(policy.end)), () -> chooseTime("end", policy.end, policy.start));
        gap(box, 12);
        button(box, sleepDays(), pale, this::chooseDays);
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
            button(box, getString(R.string.contact_options), pale, () -> go(3));
            gap(box, 6);
            text(box, getString(R.string.no_contacts), 13, MUTED, false);
        }
        if (app.muteCount() > 0) {
            section(getString(R.string.mutes));
            LinearLayout paused = card(WHITE);
            text(paused,getString(R.string.muted_count, app.muteCount()),15,INK,true);
            gap(paused,10);
            button(paused,getString(R.string.unmute),pale, app::undoMutes);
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
            button(box, getString(R.string.add_rule), pale, this::customDialog);
            return;
        }
        button(box, key.equals("vip") ? getString(R.string.add_vip) : getString(R.string.add_block), pale, () -> {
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
        LinearLayout current = card(deep);
        LinearLayout top = row(current);
        glyph(top,R.drawable.ic_audio,palette.glow,23);
        gap(top,9);
        flex(text(top,getString(R.string.current_sound),13,pale,true));
        gap(current, 7);
        text(current, app.sound.displayName(), 25, WHITE, true);
        gap(current, 8);
        text(current, getString(R.string.duration_hint), 14, pale, false);
        gap(current, 14);
        button(current, getString(R.string.test_sound), pale, this::test);

        LinearLayout custom = card(WHITE);
        text(custom, getString(R.string.import_title), 17, INK, true);
        gap(custom, 8);
        text(custom, getString(R.string.import_hint), 14, MUTED, false);
        gap(custom, 12);
        Button pick = button(custom, importing ? getString(R.string.preparing) : getString(R.string.pick), accent, () -> {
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
            flex(text(line, (selected ? "✓  " : "") + app.sound.display(tone.label), 16, selected ? accent : INK, true));
            Button preview = button(line,getString(R.string.play),pale,() -> preview(tone,null));
            preview.setCompoundDrawables(icon(R.drawable.ic_play,inkColor(accent),16),null,null,null);
            preview.setCompoundDrawablePadding(dp(5));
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
        boolean live = app.live();
        LinearLayout box = card(deep);
        text(box, live ? getString(R.string.monitor_on) : getString(R.string.monitor_off), 23, WHITE, true);
        gap(box, 9);
        text(box, app.batteryStatus(), 16, pale, true);
        gap(box, 10);
        text(box, getString(R.string.phone_unchanged), 15, WHITE, false);
        gap(box, 12);
        button(box, live ? getString(R.string.stop) : getString(R.string.start), pale, () -> {
            if (live) app.disableProtection();
            else if (app.activationIssue() != null) app.toast(app.activationIssue());
            else app.startProtection();
        });

        section(getString(R.string.background_sound));
        box = card(WHITE);
        text(box, getString(R.string.background_steps), 15, INK, false);
        gap(box, 12);
        text(box, getString(R.string.test_scope), 14, MUTED, false);
        gap(box, 12);
        boolean testing = live && service.checking();
        Button check = button(box, testing ? getString(R.string.cancel_probe) : getString(R.string.start_probe), accent, () -> {
            if (testing) { service.cancelProbe(); return; }
            if (!idlePhone()) { app.toast(getString(R.string.busy_call)); return; }
            if (app.soundIssue() != null) { app.toast(app.soundIssue()); return; }
            service.scheduleProbe();
        });
        check.setEnabled(live);
        if (!live) check.setAlpha(.45f);
        gap(box, 12);
        if (testing) text(box, getString(R.string.press_home), 15, accent, true);
        else if (!live) text(box, getString(R.string.test_disabled), 14, MUTED, false);
        else if (p.contains("probe")) {
            String stamp = java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.SHORT,
                    java.text.DateFormat.SHORT, getResources().getConfiguration().getLocales().get(0))
                    .format(new Date(p.getLong("probeTime", 0)));
            text(box, stamp + "  ·  " + app.probeMessage(), 14, MUTED, false);
        }

        if (live && !testing && app.probeStarted() && !new Readiness(app).currentProbe()) {
            gap(box,10);
            text(box,getString(R.string.retest),15,INK,true);
        } else if (live && !testing && app.probeStarted()) {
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
        button(box, getString(R.string.battery_review), pale, launch::appSettings);
        gap(box, 8);
        button(box, getString(R.string.optimize), PAPER, launch::batterySettings);
    }

    private void recordProbe(boolean heard) {
        if (app.live() && new Readiness(app).currentProbe()) {
            p.edit().putBoolean("probeHeard",heard).apply();
            app.monitor.updateNotice();
            app.syncWidget();
        }
        draw();
    }

    void privacy() {
        if (p.getBoolean("fault",false))
            button(root,getString(R.string.retry_storage),accent,app::retryStorage);
        button(root, getString(R.string.review), accent, launch::review);
        gap(root, 14);
        LinearLayout box = card(deep);
        text(box, getString(R.string.role), 19, WHITE, true);
        gap(box, 9);
        text(box, getString(R.string.restore_filter), 15, pale, false);
        gap(box, 14);
        button(box, getString(R.string.defaults), pale, launch::defaultSettings);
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
                    app.clear(all, () -> { app.toast(getString(R.string.cleared)); go(0); if (all) recreate(); })).show();
    }
}
