package app.emergency;

import android.app.Activity;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.*;
import android.widget.*;

abstract class Screen extends Activity {
    static final int INK = 0xff122f2c, MUTED = 0xff536c67, PAPER = 0xfff4f6f4, WHITE = Color.WHITE;
    static final int PINE = 0xff104740, GREEN = 0xff076f5b, MINT = 0xffd4f3e6, RED = 0xffaa3335;
    boolean dark;
    int inkColor(int color) {
        if (!dark) return color;
        if (color == INK) return 0xffe3f4ef;
        if (color == MUTED) return 0xffb0c8c2;
        if (color == RED) return 0xffffac9e;
        if (color == GREEN) return 0xff8ceac9;
        return color;
    }
    private int surface(int color) {
        if (!dark) return color;
        if (color == WHITE) return 0xff192c29;
        if (color == PAPER) return 0xff0d1918;
        if (color == GREEN) return 0xff087665;
        return color;
    }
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
        scroll.setBackgroundColor(surface(PAPER));
        root = stack();
        scroll.addView(root);
        scroll.setOnApplyWindowInsetsListener((v, insets) -> {
            v.setPadding(insets.getSystemWindowInsetLeft(), insets.getSystemWindowInsetTop(),
                    insets.getSystemWindowInsetRight(), insets.getSystemWindowInsetBottom());
            return insets;
        });
        setContentView(scroll);
        pad(root, 20, 16);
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
    void flex(View v) { v.setLayoutParams(new LinearLayout.LayoutParams(0, -2, 1)); }
    GradientDrawable bg(int color, int radius) {
        GradientDrawable g = new GradientDrawable();
        g.setCornerRadius(dp(radius));
        g.setColor(surface(color));
        return g;
    }
    LinearLayout card(int color) {
        LinearLayout box = stack();
        box.setBackground(bg(color, 22));
        pad(box, 17, 16);
        root.addView(box, -1, -2);
        gap(root, 14);
        return box;
    }
    TextView text(LinearLayout box, String value, int size, int color, boolean bold) {
        TextView v = new TextView(this);
        v.setText(value);
        v.setTextSize(size);
        v.setTextColor(inkColor(color));
        if (bold) v.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        v.setIncludeFontPadding(false);
        v.setLineSpacing(dp(2), 1);
        box.addView(v);
        return v;
    }
    void section(String value) {
        gap(root, 6);
        text(root, value, 19, INK, true);
        gap(root, 10);
    }
    Button button(LinearLayout box, String label, int color, Runnable action) {
        Button b = new Button(this);
        b.setAllCaps(false);
        b.setText(label);
        b.setTextSize(15);
        b.setTextColor(color == GREEN || color == RED || color == PINE ? WHITE : color == MINT ? PINE : inkColor(INK));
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
    void pair(LinearLayout box, String left, Runnable a, String right, Runnable b) {
        LinearLayout line = row(box);
        flex(button(line, left, MINT, a));
        gap(line, 8);
        flex(button(line, right, GREEN, b));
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
