package app.emergency;

import android.app.AlertDialog;
import android.content.Context;
import android.os.Build;
import android.os.Looper;
import java.util.Locale;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowAlertDialog;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

@RunWith(RobolectricTestRunner.class)
@Config(sdk={29,33,36}, application=Assistant.class)
public class LanguageTest {
    private Assistant app() { return (Assistant) RuntimeEnvironment.getApplication(); }

    @Test public void allLanguagesHaveFormattedRulesAndControls() throws Exception {
        Context english = Language.withLocale(app(),Locale.ENGLISH);
        String[] tags = {"en","te","ta","hi","kn","ml","mr"};
        String[] names = {"Language","భాష","மொழி","भाषा","ಭಾಷೆ","ഭാഷ","भाषा"};
        for (int i=0; i<tags.length; i++) {
            Context c = Language.withLocale(app(),Locale.forLanguageTag(tags[i]));
            assertEquals(tags[i],names[i],c.getString(R.string.language));
            assertTrue(c.getString(R.string.rule_summary,3,5).length() > 5);
            assertTrue(c.getString(R.string.test_name,"ABC").contains("ABC"));
            if (i == 0) continue;
            for (java.lang.reflect.Field field : R.string.class.getDeclaredFields()) {
                if (field.getType() != int.class) continue;
                int id = field.getInt(null);
                assertNotEquals(tags[i]+" "+field.getName(),english.getString(id),c.getString(id));
            }
        }
        assertEquals("Language", Language.withLocale(app(), Locale.JAPANESE).getString(R.string.language));
    }

    @Test public void chooseDuringSetupAndRestorePhoneLanguage() throws Exception {
        Assistant app = app();
        Main first = Robolectric.buildActivity(Main.class).setup().get();
        CountDownLatch ready = new CountDownLatch(1);
        app.worker.post(ready::countDown);
        assertTrue(ready.await(4,TimeUnit.SECONDS));
        shadowOf(Looper.getMainLooper()).idle();
        app.prefs.edit().putInt("short",4).putBoolean("diagnostics",true).apply();
        app.note(R.string.waiting);
        Language.choose(first);
        AlertDialog dialog = ShadowAlertDialog.getLatestAlertDialog();
        assertEquals(8,dialog.getListView().getCount());
        assertEquals("తెలుగు",dialog.getListView().getItemAtPosition(2));
        dialog.getListView().performItemClick(null,2,2);
        shadowOf(Looper.getMainLooper()).idle();
        assertEquals("te", Language.selection(app));
        assertEquals(4, app.policy().brief);
        Main reopened = Robolectric.buildActivity(Main.class).setup().get();
        if (Build.VERSION.SDK_INT < 33) {
            assertEquals("భాష",reopened.getString(R.string.language));
            assertEquals(reopened.getString(R.string.waiting),app.lastDecision());
            assertEquals("క్లాసిక్",app.sound.displayName());
            assertEquals("Classic",app.sound.name());
        }
        Language.change(reopened,"");
        assertEquals("",Language.selection(app));
    }

    @Test @Config(qualifiers="ta-rIN")
    public void localizedLegacyProbeAndDiagnostics() {
        Assistant app = app();
        app.prefs.edit().putString("probe","Playback started in the background. Confirm you heard it.")
                .putBoolean("diagnostics",true).apply();
        assertTrue(app.probeStarted());
        assertEquals("மொழி",app.text(R.string.language));
        assertEquals(app.text(R.string.background_started),app.probeMessage());
        app.note(R.string.waiting);
        assertEquals(app.text(R.string.waiting),app.lastDecision());
        app.prefs.edit().putString("probe","cancelled").apply();
        assertFalse(app.probeStarted());
        assertEquals(app.text(R.string.cancelled),app.probeMessage());
    }
}
