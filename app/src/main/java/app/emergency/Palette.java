package app.emergency;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.graphics.Color;

/** Stable preference names, shared by the gallery and the on-device UI. */
enum Palette {
    MIDNIGHT(R.string.scene_midnight,0x4856CE,0xACB8FF,0x151D50,0x394993,0x818AF4,0xF4B3C2,0x86F5D4),
    FOREST(R.string.scene_forest,0x087462,0x74DFC0,0x083837,0x10615B,0x57B5A0,0xFFE5A2,0xA4F4BB),
    SUNSET(R.string.scene_sunset,0xB33F2E,0xFFAC92,0x4F1F38,0xA04154,0xFF875E,0xFFDD91,0xFFCA91),
    BLOSSOM(R.string.scene_blossom,0xA3336B,0xFFA7CE,0x4E2048,0x95437F,0xE098BD,0xFFD8CC,0xFFBADC),
    OCEAN(R.string.scene_ocean,0x006C97,0x7EDCFD,0x07324E,0x106A97,0x49BAD6,0xBDF3D6,0x89F3E4),
    GRAPHITE(R.string.scene_graphite,0x394552,0xC1D2E3,0x181E26,0x414D5F,0x99ABBA,0xFFDBAB,0xE0EEFF);

    static final String KEY = "scene", DISPLAY = "display";
    static final int SYSTEM = 0, LIGHT = 1, DARK = 2;
    final int name, accent, bright, deep, sky, horizon, sun, glow;
    Palette(int name,int accent,int bright,int deep,int sky,int horizon,int sun,int glow) {
        this.name = name;
        this.accent = opaque(accent);
        this.bright = opaque(bright);
        this.deep = opaque(deep);
        this.sky = opaque(sky);
        this.horizon = opaque(horizon);
        this.sun = opaque(sun);
        this.glow = opaque(glow);
    }
    private static int opaque(int rgb) { return 0xff000000 | rgb; }

    static int mix(int from, int to, float fraction) {
        return Color.rgb(Math.round(Color.red(from)*(1-fraction)+Color.red(to)*fraction),
                Math.round(Color.green(from)*(1-fraction)+Color.green(to)*fraction),
                Math.round(Color.blue(from)*(1-fraction)+Color.blue(to)*fraction));
    }

    static Palette chosen(SharedPreferences preferences) {
        String choice = preferences.getString(KEY, "");
        for (Palette value : values()) if (value.name().equals(choice)) return value;
        return MIDNIGHT;
    }

    static Context applyDisplay(Context base) {
        int display = base.getSharedPreferences("assistant", Context.MODE_PRIVATE).getInt(DISPLAY,SYSTEM);
        if (display == SYSTEM) return base;
        Configuration cfg = new Configuration();
        cfg.uiMode = display == DARK ? Configuration.UI_MODE_NIGHT_YES : Configuration.UI_MODE_NIGHT_NO;
        return base.createConfigurationContext(cfg);
    }
}
