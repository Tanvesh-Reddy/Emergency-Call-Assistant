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
            text(header, new String[]{"", getString(R.string.rules), getString(R.string.callers), getString(R.string.privacy), getString(R.string.tone), getString(R.string.background), getString(R.string.bedtime)}[page], 22, INK, true);
        } else {
            ImageView logo = new ImageView(this);
            logo.setImageResource(R.drawable.shield);
            header.addView(logo, dp(36), dp(36));
            gap(header, 8);
            flex(text(header, getString(R.string.app_name), 20, INK, true));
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

    String time(int minutes) { return String.format(Locale.ENGLISH, "%02d:%02d", minutes/60, minutes%60); }
    String description(Policy policy) {
        switch (policy.mode) {
            case SLEEP: return time(policy.start) + " – " + time(policy.end) + "  ·  " + sleepDays();
            case STUDY: return "Only VIPs can trigger an alert";
            case MEETING: return "Two extra calls for non-VIPs";
            default: return "All day, including overnight";
        }
    }
    void home() {
        Policy policy = app.policy();
        String issue = app.protectionIssue();
        boolean on = app.enabled();
        boolean active = app.scheduled(policy, java.time.LocalDateTime.now());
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
        text(hero, waiting ? "Open Background to restart monitoring." :
                issue != null ? issue : !on ? "Switch on for a background service with a visible notification." :
                !active ? "Sleep schedule  ·  " + description(policy) : app.silent() ?
                "Ready for repeat calls in silent mode." : "Extra alerts start when you set your phone to silent.",
                15, MINT, false);
        gap(hero, 18);
        LinearLayout bottom = row(hero);
        flex(text(bottom, app.today() + " alerts started today", 15, WHITE, true));
        button(bottom, getString(R.string.privacy), MINT, () -> go(3));

        LinearLayout status = card(WHITE);
        link(status,getString(R.string.bedtime), issue != null ? issue : app.restricted() ? "Check battery restrictions" :
                !app.allowed(Manifest.permission.READ_CONTACTS) ? "Saved callers may be skipped" :
                        "Check audio, battery and permissions",6);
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
        link(options, getString(R.string.rules), policy.mode == Policy.Mode.STUDY ? "VIPs ring on the first call" :
                "Brief on call " + policy.brief + "  ·  Full on " + policy.full + "  ·  15 min", 1);
        divider(options);
        link(options, getString(R.string.tone), app.sound.name() + "  ·  10 sec brief ring", 4);
        divider(options);
        link(options, getString(R.string.contacts), app.entries("vip").size() + " VIPs  ·  " +
                app.entries("block").size() + " marked as spam", 2);
        button(root, getString(R.string.test), GREEN, this::test);
        gap(root, 10);
        TextView info = text(root, "Private to this phone  ·  Works offline", 13, MUTED, false);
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
    String sleepDays() {
        int days = p.getInt("days",127);
        if (days == 127) return getString(R.string.daily);
        if (days == 31) return getString(R.string.weekday);
        if (days == 96) return getString(R.string.weekend);
        StringJoiner names = new StringJoiner(", ");
        for (java.time.DayOfWeek day : java.time.DayOfWeek.values())
            if ((days & (1 << day.ordinal())) != 0)
                names.add(day.getDisplayName(java.time.format.TextStyle.SHORT,Locale.ENGLISH));
        return names.toString();
    }
    private void chooseDays() {
        String[] names = new String[7];
        boolean[] selected = new boolean[7];
        for (java.time.DayOfWeek day : java.time.DayOfWeek.values()) {
            names[day.ordinal()] = day.getDisplayName(java.time.format.TextStyle.FULL, Locale.ENGLISH);
            selected[day.ordinal()] = (p.getInt("days",127) & (1 << day.ordinal())) != 0;
        }
        AlertDialog dialog = new AlertDialog.Builder(this).setTitle(getString(R.string.days))
                .setMultiChoiceItems(names,selected,(d,i,on) -> selected[i]=on)
                .setNegativeButton(getString(R.string.cancel),null).setPositiveButton(getString(R.string.save),null).show();
        dialog.getButton(DialogInterface.BUTTON_POSITIVE).setOnClickListener(v -> {
            int mask = 0;
            for (int i=0; i<7; i++) if (selected[i]) mask |= 1 << i;
            if (mask == 0) { app.toast("Choose at least one day"); return; }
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
        text(box, "Eligible misses in the last 15 minutes count even before you switch to silent. Extra sound plays only on silent. Brief rings last up to 10 seconds. Meeting adds 2 to each threshold.", 14, MUTED, false);
        divider(box);
        setting(box, "gradual", getString(R.string.gradual), "Start softly and build up within your media volume.", true);
        section(getString(R.string.schedule));
        box = card(WHITE);
        pair(box, "From " + time(policy.start), () -> chooseTime("start", policy.start, policy.end),
                "Until " + time(policy.end), () -> chooseTime("end", policy.end, policy.start));
        gap(box, 12);
        button(box, sleepDays(), MINT, this::chooseDays);
        gap(box,10);
        text(box, "Choose the days Sleep starts. An overnight window continues into the next morning, even on a day off.", 14, MUTED, false);
        section(getString(R.string.night));
        box = card(WHITE);
        setting(box, "bridge", getString(R.string.midnight), "Keep only the last 15 minutes across midnight. Turn off for a strict reset. Changing this clears current history.", true);
    }

    void people() {
        LinearLayout box = card(WHITE);
        setting(box, "unknown", getString(R.string.unknown), "When off, only saved contacts and VIPs qualify. Private numbers never qualify.", true);
        if (!app.contactsEnabled()) {
            gap(box, 12);
            button(box, "Contact preferences", MINT, () -> go(3));
            gap(box, 6);
            text(box, "Android may skip saved callers without Contacts access. Turning off unsaved numbers leaves only VIPs that Android reports.", 13, MUTED, false);
        }
        if (app.muteCount() > 0) {
            section(getString(R.string.mutes));
            LinearLayout paused = card(WHITE);
            text(paused,"Callers muted for up to 30 minutes · " + app.muteCount(),15,INK,true);
            gap(paused,10);
            button(paused,getString(R.string.unmute),MINT, app::undoMutes);
        }
        list("custom", getString(R.string.user_rule), "Set brief and full call numbers for one caller. Schedule and caller filters still apply. Meeting adds two.");
        list("vip", getString(R.string.vip), "Full ring on the first eligible call, including in Study and Meeting.");
        list("block", getString(R.string.spam), "No extra alerts for these numbers or failed caller verification. This does not reject calls.");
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
                if (fields.length == 4) label = fields[3] + "\nBrief " + fields[1] + "  ·  Full " + fields[2];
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
            EditText name = input(form, "Nickname (optional)", false);
            EditText number = input(form, "+ country code and number", true);
            text(form, "Adding a number removes its other rules. Only the nickname, last two digits and a private identifier are saved.", 13, MUTED, false);
            new AlertDialog.Builder(this).setTitle(title).setView(form).setNegativeButton(getString(R.string.cancel), null)
                    .setPositiveButton("Add", (d,w) -> app.add(key, number.getText().toString().trim(),
                            name.getText().toString().trim(), this::draw)).show();
        });
    }

    private void customDialog() {
        LinearLayout form = stack();
        pad(form,20,8);
        EditText name = input(form,"Nickname (optional)",false);
        EditText number = input(form,"+ country code and number",true);
        text(form,"Replace any VIP or spam rule for this number.",14,MUTED,false);
        LinearLayout line = row(form);
        int[] values = {3,5};
        for (int i=0;i<2;i++) {
            int index = i;
            LinearLayout column = stack();
            line.addView(column);
            flex(column);
            text(column, i == 0 ? "Brief" : "Full",15,INK,true);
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
            if (values[0] >= values[1]) { app.toast("Full must be higher than brief"); return; }
            app.add("custom",number.getText().toString().trim(),name.getText().toString().trim(),
                    values[0],values[1],() -> { dialog.dismiss(); draw(); });
        });
    }

    void tones() {
        LinearLayout current = card(PINE);
        text(current, "CURRENT SOUND", 12, MINT, true);
        gap(current, 7);
        text(current, app.sound.name(), 25, WHITE, true);
        gap(current, 8);
        text(current, "Brief alerts play for up to 10 seconds. Full alerts repeat until silenced or the call stops ringing.", 14, MINT, false);
        gap(current, 14);
        button(current, "Test current sound", MINT, this::test);

        LinearLayout custom = card(WHITE);
        text(custom, "From your phone", 17, INK, true);
        gap(custom, 8);
        text(custom, "Preview the first 10 seconds of a local audio file. Short clips loop. Saving a new sound replaces any custom clip.", 14, MUTED, false);
        gap(custom, 12);
        Button pick = button(custom, importing ? "Preparing preview…" : getString(R.string.pick), GREEN, () -> {
            Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                    .setType("audio/*").putExtra(Intent.EXTRA_LOCAL_ONLY, true)
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            try { startActivityForResult(intent, PICK_AUDIO); }
            catch (ActivityNotFoundException e) { app.toast("No audio picker available"); }
        });
        pick.setEnabled(!importing);

        section(getString(R.string.built_in));
        text(root, "Previews use media volume, even in silent mode. Check headphones before playing.", 14, MUTED, false);
        gap(root, 12);
        LinearLayout list = card(WHITE);
        for (Tones tone : Tones.values()) {
            if (tone.ordinal() > 0) divider(list);
            LinearLayout line = row(list);
            boolean selected = tone.label.equals(app.sound.name());
            flex(text(line, (selected ? "✓  " : "") + tone.label, 16, selected ? GREEN : INK, true));
            Button preview = button(line, "▶  Play", MINT, () -> preview(tone, null));
            preview.setContentDescription("Preview " + tone.label);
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
        new AlertDialog.Builder(this).setTitle("Preview your audio?")
                .setMessage("Plays at media volume for up to 10 seconds. Check your volume and headphones first.")
                .setNegativeButton(getString(R.string.cancel), null)
                .setPositiveButton("Play", (d,w) -> preview(null, uri)).show();
    }

    private boolean idlePhone() { return app.callState() == android.telephony.TelephonyManager.CALL_STATE_IDLE; }

    private void preview(Tones tone, Uri uri) {
        if (!idlePhone()) { app.toast("Wait until the call ends"); return; }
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
                    app.toast("Cannot use that clip. Try a local MP3, AAC or 16-bit WAV with audible sound.");
                    return;
                }
                if (!app.sound.play(-2, true, this::idlePhone, samples)) {
                    app.toast("Preview unavailable. Check calls and media volume.");
                    return;
                }
                testing = new AlertDialog.Builder(this).setTitle(name)
                        .setMessage("If you heard this preview clearly, use it for brief and full alerts. Either button stops playback.")
                        .setNegativeButton("Stop", null)
                        .setPositiveButton("Use sound", (d,w) -> app.sound.select(name, samples, () -> {
                            app.toast(name + " selected");
                            draw();
                            scroll.scrollTo(0, 0);
                        })).create();
                testing.setOnDismissListener(d -> { app.sound.stop(-2); testing = null; });
                testing.show();
            });
        }, "Alert preview").start();
    }

    void test() {
        if (!idlePhone()) { app.toast("Wait until the call ends"); return; }
        String issue = app.soundIssue();
        if (issue != null) { app.toast(issue); return; }
        new AlertDialog.Builder(this).setTitle("Test " + app.sound.name() + " for 10 seconds?")
                .setMessage("Uses media volume, even in silent mode. Check the volume and connected headphones first. This test checks sound only.")
                .setNegativeButton(getString(R.string.cancel), null).setPositiveButton("Play", (d,w) -> playTest()).show();
    }

    void playTest() {
        if (testing != null || !idlePhone()) { app.toast("Wait until the call or preview ends"); return; }
        if (!app.sound.play(-1, true, this::idlePhone)) {
            app.toast("Check media volume and Do Not Disturb, then try again");
            draw();
            return;
        }
        testing = new AlertDialog.Builder(this).setTitle("Did you hear the sound?")
                .setMessage("Either button stops playback immediately.")
                .setNegativeButton("No · stop", (a,b) -> {
                    p.edit().putBoolean("heard", false).apply();
                    if (app.enabled()) app.disableProtection();
                    app.toast("Check media volume and connected headphones before retrying");
                    draw();
                })
                .setPositiveButton("Yes · stop", (a,b) -> {
                    p.edit().putBoolean("heard", true).apply();
                    if (entering) launch.soundConfirmed();
                    else draw();
                })
                .create();
        testing.setOnDismissListener(v -> { app.sound.stop(-1); testing = null; });
        testing.show();
    }
    void system(Intent intent) {
        try { startActivity(intent); } catch (RuntimeException e) { app.toast("Open Android settings for this app"); }
    }
    private void background() {
        ProtectionService service = app.monitor;
        boolean live = service != null && app.enabled();
        LinearLayout box = card(PINE);
        text(box, live ? getString(R.string.monitor_on) : getString(R.string.monitor_off), 23, WHITE, true);
        gap(box, 9);
        text(box, app.batteryStatus(), 16, MINT, true);
        gap(box, 10);
        text(box, "Protection uses phone state and call screening. Your usual Phone app handles incoming and outgoing calls.", 15, WHITE, false);
        gap(box, 12);
        button(box, live ? getString(R.string.stop) : getString(R.string.start), MINT, () -> {
            if (live) app.disableProtection();
            else if (app.protectionIssue() != null) app.toast(app.protectionIssue());
            else app.startProtection();
        });

        section(getString(R.string.background_sound));
        box = card(WHITE);
        text(box, "Start the check and press Home within 10 seconds. Leave this app in the background. The selected sound will play for up to 10 seconds at media volume.", 15, INK, false);
        gap(box, 12);
        text(box, "Tests the running service and audio only. Check your headphones before playing.", 14, MUTED, false);
        gap(box, 12);
        boolean testing = live && service.checking();
        Button check = button(box, testing ? getString(R.string.cancel_probe) : getString(R.string.start_probe), GREEN, () -> {
            if (testing) { service.cancelProbe(); return; }
            if (!idlePhone()) { app.toast("Wait until the call ends"); return; }
            if (app.soundIssue() != null) { app.toast(app.soundIssue()); return; }
            service.scheduleProbe();
        });
        check.setEnabled(live);
        if (!live) check.setAlpha(.45f);
        gap(box, 12);
        if (testing) text(box, "Press Home now. Return after you hear the sound.", 15, GREEN, true);
        else if (!live) text(box, "Start protection to run this check.", 14, MUTED, false);
        else if (p.contains("probe")) {
            String stamp = java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.SHORT,
                    java.text.DateFormat.SHORT).format(new Date(p.getLong("probeTime", 0)));
            text(box, stamp + "  ·  " + p.getString("probe", ""), 14, MUTED, false);
        }

        if (live && !testing && p.getString("probe","").startsWith("Playback started")) {
            gap(box,10);
            text(box,p.contains("probeHeard") ? (p.getBoolean("probeHeard",false) ?
                    "You confirmed hearing this test." : "Sound not heard. Check output and media volume.") :
                    "Did you hear the test?",15,INK,true);
            gap(box,8);
            pair(box,getString(R.string.no), () -> recordProbe(false),getString(R.string.yes),() -> recordProbe(true));
        }
        section("Battery settings");
        box = card(WHITE);
        text(box, "If protection stops overnight, allow background activity for Emergency Call Assistant in Android’s battery settings. Force stop prevents monitoring.", 15, MUTED, false);
        gap(box, 12);
        button(box, getString(R.string.battery_review), MINT, launch::appSettings);
        gap(box, 8);
        button(box, "Battery optimization", PAPER, launch::batterySettings);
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
        text(box, "Your Phone app stays in place. To restore another spam filter, switch the caller ID app in Android. This stops repeat-call monitoring.", 15, MINT, false);
        gap(box, 14);
        button(box, getString(R.string.defaults), MINT, launch::defaultSettings);
        section("Optional access");
        box = card(WHITE);
        if (app.allowed(Manifest.permission.READ_CONTACTS))
            setting(box, "useContacts", getString(R.string.saved), "Check saved numbers when you filter unknown callers.", true);
        else text(box, "Contact checks are off. Allow contacts in Android to use them.", 15, MUTED, false);
        gap(box, 12);
        button(box, "Android app settings", PAPER, launch::appSettings);
        section("On this device");
        box = card(WHITE);
        text(box, "No uploads, tracking or recordings. Clearing data leaves your system call log and Android permissions unchanged.", 14, MUTED, false);
        gap(box, 12);
        button(box, getString(R.string.clear_history), PAPER, () -> confirm(false));
        gap(box, 8);
        button(box, getString(R.string.reset), RED, () -> confirm(true));
    }
    void confirm(boolean all) {
        new AlertDialog.Builder(this).setTitle(all ? "Reset the assistant?" : "Clear repeat calls?")
                .setMessage(all ? "Remove custom audio, caller rules and settings, clear counters and turn off protection." :
                        "Reset repeat calls and today’s count. Keep contacts and preferences.")
                .setNegativeButton(getString(R.string.cancel), null).setPositiveButton("Clear", (d,w) ->
                    app.clear(all, () -> { app.toast("Cleared"); go(0); })).show();
    }
}
