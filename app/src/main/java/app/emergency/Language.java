package app.emergency;

import android.app.AlertDialog;
import android.app.LocaleManager;
import android.content.Context;
import android.content.res.Configuration;
import android.os.Build;
import android.os.LocaleList;
import java.util.Locale;

/** Let Android 13+ own the setting. Older phones use a local, app-only override. */
final class Language {
    private static final String[] TAGS = {"", "en", "te", "ta", "hi", "kn", "ml", "mr"};
    private static final String[] NAMES = {"", "English", "తెలుగు", "தமிழ்", "हिन्दी", "ಕನ್ನಡ", "മലയാളം", "मराठी"};
    private static final String KEY = "language";

    private static int index(String tag) {
        for (int i = 1; i < TAGS.length; i++) if (TAGS[i].equals(tag)) return i;
        return 0;
    }

    static String selection(Context context) {
        if (Build.VERSION.SDK_INT >= 33) {
            LocaleList list = context.getSystemService(LocaleManager.class).getApplicationLocales();
            return list.isEmpty() ? "" : list.get(0).getLanguage();
        }
        return context.getSharedPreferences("language",Context.MODE_PRIVATE).getString(KEY,"");
    }

    static Context withLocale(Context base, Locale locale) {
        Configuration override = new Configuration();
        override.setLocale(locale);
        return base.createConfigurationContext(override);
    }

    static Context context(Context base) {
        if (Build.VERSION.SDK_INT >= 33) return base;
        String tag = selection(base);
        return index(tag) == 0 ? base : withLocale(base, Locale.forLanguageTag(tag));
    }

    static String currentName(Context context) {
        int i = index(context.getResources().getConfiguration().getLocales().get(0).getLanguage());
        return NAMES[i == 0 ? 1 : i];
    }

    static boolean english(Context context) { return currentName(context).equals(NAMES[1]); }

    static void choose(Main screen) {
        String[] names = NAMES.clone();
        names[0] = screen.getString(R.string.system_language);
        new AlertDialog.Builder(screen).setTitle(screen.getString(R.string.language))
                .setSingleChoiceItems(names,index(selection(screen)),(dialog, position) -> {
                    dialog.dismiss();
                    change(screen, TAGS[position]);
                }).setNegativeButton(R.string.cancel,null).show();
    }

    static void change(Main screen, String tag) {
        if ((!tag.isEmpty() && index(tag) == 0) || tag.equals(selection(screen))) return;
        if (Build.VERSION.SDK_INT >= 33) {
            screen.getSystemService(LocaleManager.class).setApplicationLocales(LocaleList.forLanguageTags(tag));
        } else {
            screen.getSharedPreferences("language", Context.MODE_PRIVATE).edit().putString(KEY,tag).apply();
            screen.app.refreshLanguage();
            screen.recreate();
        }
    }
}
