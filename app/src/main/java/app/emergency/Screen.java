package app.emergency;

import android.app.Activity;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.*;
import android.widget.*;

abstract class Screen extends Activity {
    static final int INK = 0xff182037, MUTED = 0xff58637a, PAPER = 0xfff5f7fb, WHITE = Color.WHITE;
    static final int RED = 0xffad3443;
    Palette palette;
    int accent, deep, pale;
    boolean dark;

    void applyPalette() {
        palette = Palette.chosen(app.prefs);
        accent = palette.accent;
        deep = palette.deep;
        pale = Palette.mix(WHITE, palette.bright, .35f);
        scroll.setBackgroundColor(surface(PAPER));
        getWindow().setStatusBarColor(surface(PAPER));
        getWindow().setNavigationBarColor(surface(PAPER));
    }
    int inkColor(int color) {
        if (!dark) return color;
        if (color == INK) return 0xfff2f5ff;
        if (color == MUTED) return 0xffb6bfd4;
        if (color == RED) return 0xffffb5af;
        if (color == accent) return palette.bright;
        return color;
    }
    int surface(int color) {
        if (color == PAPER) return dark ? Palette.mix(0xff0b0f17,deep,.15f) : Palette.mix(WHITE,accent,.045f);
        if (color == WHITE && dark) return Palette.mix(0xff1a202e,deep,.19f);
        if (color == pale && dark) return Palette.mix(surface(WHITE),palette.bright,.16f);
        return color;
    }
    int lineColor() { return Palette.mix(surface(WHITE),inkColor(MUTED),dark?.17f:.13f); }

    Assistant app;
    ScrollView scroll;
    LinearLayout root;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        dark = (getResources().getConfiguration().uiMode &
                android.content.res.Configuration.UI_MODE_NIGHT_MASK) == android.content.res.Configuration.UI_MODE_NIGHT_YES;
        app = (Assistant) getApplication();
        scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        applyPalette();
        scroll.setVerticalScrollBarEnabled(false);
        root = stack();
        scroll.addView(root);
        scroll.setOnApplyWindowInsetsListener((v, insets) -> {
            v.setPadding(insets.getSystemWindowInsetLeft(), insets.getSystemWindowInsetTop(),
                    insets.getSystemWindowInsetRight(), insets.getSystemWindowInsetBottom());
            return insets;
        });
        setContentView(scroll);
        int screenWidth = getResources().getConfiguration().screenWidthDp;
        pad(root, Math.max(screenWidth < 360 ? 14 : 20, (screenWidth - 590)/2), 12);
    }
    int dp(int n) { return Math.round(n * getResources().getDisplayMetrics().density); }
    void pad(View v, int x, int y) { v.setPadding(dp(x), dp(y), dp(x), dp(y)); }
    LinearLayout stack() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        return box;
    }
    LinearLayout row(LinearLayout box) {
        LinearLayout line = new LinearLayout(this);
        line.setGravity(Gravity.CENTER_VERTICAL);
        box.addView(line, -1, -2);
        return line;
    }
    void gap(LinearLayout box, int n) { box.addView(new Space(this), dp(n), dp(n)); }
    <T extends View> T flex(T v) { v.setLayoutParams(new LinearLayout.LayoutParams(0, -2, 1)); return v; }
    GradientDrawable bg(int color, int radius) {
        GradientDrawable g = new GradientDrawable();
        g.setCornerRadius(dp(radius));
        g.setColor(surface(color));
        return g;
    }
    LinearLayout card(int color) {
        LinearLayout box = stack();
        GradientDrawable fill = bg(color, 21);
        if (color == WHITE) fill.setStroke(dp(1),lineColor());
        if (color == deep) {
            fill.setOrientation(GradientDrawable.Orientation.TL_BR);
            fill.setColors(new int[]{deep, palette.sky});
        }
        box.setBackground(fill);
        pad(box, 17, 15);
        root.addView(box, -1, -2);
        gap(root, 14);
        return box;
    }
    TextView text(LinearLayout box, String value, int size, int color, boolean bold) {
        TextView v = new TextView(this);
        v.setText(value);
        v.setTextSize(size);
        v.setTextColor(inkColor(color));
        if (bold) v.setTypeface(Typeface.create(Typeface.DEFAULT,size >= 17 ? 680 : 580,false));
        if (size >= 20 && Language.english(this)) v.setLetterSpacing(-.025f);
        v.setIncludeFontPadding(true);
        v.setLineSpacing(dp(2), 1);
        box.addView(v);
        return v;
    }
    void section(String value) {
        gap(root, 6);
        text(root, value, 18, INK, true).setAccessibilityHeading(true);
        gap(root, 10);
    }
    Button button(LinearLayout box, String label, int color, Runnable action) {
        Button b = new Button(this);
        b.setAllCaps(false);
        b.setText(label);
        b.setTextSize(15);
        b.setTypeface(Typeface.create(Typeface.DEFAULT, 600, false));
        b.setTextColor(color == accent || color == RED || color == deep ? WHITE : color == pale ? inkColor(accent) : inkColor(INK));
        b.setMinHeight(dp(48));
        b.setMinimumWidth(0);
        b.setMinWidth(0);
        pad(b, 12, 10);
        b.setStateListAnimator(null);
        b.setBackground(new android.graphics.drawable.RippleDrawable(
                android.content.res.ColorStateList.valueOf(0x33000000), bg(color, 15), null));
        b.setOnClickListener(v -> action.run());
        if (box.getOrientation() == LinearLayout.HORIZONTAL) box.addView(b, -2, -2);
        else box.addView(b, -1, -2);
        return b;
    }
    android.graphics.drawable.Drawable icon(int id, int tint, int size) {
        android.graphics.drawable.Drawable drawable = getDrawable(id).mutate();
        drawable.setTint(tint);
        drawable.setBounds(0,0,dp(size),dp(size));
        return drawable;
    }

    ImageView glyph(LinearLayout parent, int id, int tint, int size) {
        ImageView image = new ImageView(this);
        image.setImageDrawable(icon(id,tint,size));
        image.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        parent.addView(image,dp(size),dp(size));
        return image;
    }

    ImageView badge(LinearLayout parent, int id, int tint, int size, int inner) {
        ImageView image = glyph(parent,id,tint,size);
        pad(image,(size-inner)/2,(size-inner)/2);
        image.setBackground(bg(Palette.mix(surface(WHITE),tint,dark?.17f:.11f),size/3));
        return image;
    }

    void tap(View view, Runnable action, int radius) {
        view.setForeground(new android.graphics.drawable.RippleDrawable(
                android.content.res.ColorStateList.valueOf(0x263d5099),null,bg(WHITE,radius)));
        view.setClickable(true);
        view.setFocusable(true);
        view.setOnClickListener(v -> action.run());
    }

    void actionIcon(LinearLayout parent,int id,String label,Runnable action) {
        ImageView image = glyph(parent,id,inkColor(INK),48);
        image.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_YES);
        image.setContentDescription(label);
        image.setTooltipText(label);
        pad(image,12,12);
        tap(image,action,24);
    }

    void tintSwitch(Switch toggle, boolean hero) {
        int[][] states = {{android.R.attr.state_checked},{}};
        toggle.setTrackDrawable(bg(WHITE,18));
        GradientDrawable thumb = bg(WHITE,18);
        thumb.setSize(dp(24),dp(24));
        toggle.setThumbDrawable(new android.graphics.drawable.InsetDrawable(thumb,0,dp(3),0,dp(3)));
        ((GradientDrawable)toggle.getTrackDrawable()).setPadding(dp(3),dp(3),dp(3),dp(3));
        ((GradientDrawable)toggle.getTrackDrawable()).setSize(dp(52),dp(30));
        toggle.setSwitchMinWidth(dp(52));
        toggle.setSplitTrack(false);
        toggle.setThumbTintList(new android.content.res.ColorStateList(states,
                new int[]{hero ? deep : WHITE, WHITE}));
        toggle.setTrackTintList(new android.content.res.ColorStateList(states,
                new int[]{hero ? palette.glow : accent, dark || hero ? 0xff727c92 : 0xff818ba1}));
        toggle.setSwitchPadding(dp(8));
        toggle.setMinimumHeight(dp(48));
    }

    // Long translations or large system fonts get fewer columns instead of ellipses.
    int columns(int[] titles, int max, int font) {
        Paint measure = new Paint();
        measure.setTypeface(Typeface.create(Typeface.DEFAULT,600,false));
        measure.setTextSize(getResources().getDisplayMetrics().scaledDensity * font);
        float widest = 0;
        for (int title : titles) widest = Math.max(widest,measure.measureText(getString(title)));
        int width = Math.min(590,getResources().getConfiguration().screenWidthDp-40);
        float needed = Math.max(72, widest/getResources().getDisplayMetrics().density + 14);
        if (needed <= (width-8*(max-1))/max) return max;
        if (max == 4 && needed <= (width-8)/2) return 2;
        return 1;
    }

    void choices(int[] labels, int[] icons, int selected, java.util.function.IntConsumer choose) {
        int count = columns(labels,labels.length,13);
        LinearLayout line = null;
        for (int i=0; i<labels.length; i++) {
            if (i%count==0) {
                if (i>0) gap(root,8);
                line=row(root);
                line.setBaselineAligned(false);
            } else gap(line,8);
            int index=i;
            boolean active = i == selected;
            Button tile = button(line,getString(labels[i]),active ? accent : WHITE,() -> choose.accept(index));
            tile.setTextSize(13);
            tile.setSelected(active);
            tile.setMinHeight(dp(count==1 ? 52 : 80));
            tile.setCompoundDrawablePadding(dp(6));
            android.graphics.drawable.Drawable icon = icon(icons[i],active ? WHITE : inkColor(MUTED),23);
            tile.setCompoundDrawables(count==1 ? icon : null,count==1 ? null : icon,null,null);
            pad(tile,count==1 ? 18 : 3,10);
            tile.setLayoutParams(new LinearLayout.LayoutParams(0,-2,1));
        }
    }

    void pair(LinearLayout box, String left, Runnable a, String right, Runnable b) {
        LinearLayout line = row(box);
        flex(button(line, left, pale, a));
        gap(line, 8);
        flex(button(line, right, accent, b));
    }
    EditText input(LinearLayout box, String label, boolean phone) {
        EditText field = new EditText(this);
        field.setHint(label);
        field.setSingleLine(true);
        field.setTextSize(17);
        if (phone) field.setInputType(android.text.InputType.TYPE_CLASS_PHONE);
        box.addView(field, -1, -2);
        return field;
    }
}
