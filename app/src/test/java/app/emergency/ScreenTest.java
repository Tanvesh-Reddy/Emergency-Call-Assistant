package app.emergency;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;
import android.widget.*;
import android.view.*;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk={34,35},application=Assistant.class)
public class ScreenTest {
    private TextView find(View v,String name){
        if(v instanceof TextView && ((TextView)v).getText().toString().equals(name))return (TextView)v;
        if(v instanceof ViewGroup){
            ViewGroup group=(ViewGroup)v;
            for(int i=0;i<group.getChildCount();i++){
                TextView match=find(group.getChildAt(i),name);
                if(match!=null)return match;
            }
        }
        return null;
    }
    @Test public void modesAndPages(){
        Main a=Robolectric.buildActivity(Main.class).setup().get();
        assertNotNull(find(a.root,"Protection off"));
        find(a.root,"Sleep").performClick();
        assertEquals(Policy.Mode.SLEEP,a.app.policy().mode);
        find(a.root,"Meeting").performClick();
        assertEquals(7,a.app.policy().full);
        find(a.root,"Study").performClick();
        assertEquals(Policy.Mode.STUDY,a.app.policy().mode);
        a.go(1);
        find(a.root,"+").performClick();
        assertEquals(4,a.app.policy().brief);
        TextView bridge=find(a.root,"Midnight protection");
        assertTrue(a.app.bridge());
        bridge.performClick();
        assertFalse(a.app.bridge());
        a.go(2);
        assertNotNull(find(a.root,"VIP contacts"));
        find(a.root,"Allow unsaved numbers").performClick();
        assertFalse(a.app.policy().unsaved);
        a.go(3);
        assertNotNull(find(a.root,"Clear call history"));
        a.go(0);
        assertNotNull(find(a.root,"Test emergency ring"));
    }
    @Test public void dialpad(){
        Dial a=Robolectric.buildActivity(Dial.class).setup().get();
        find(a.root,"2").performClick();
        find(a.root,"3").performClick();
        assertNotNull(find(a.root,"23"));
        find(a.root,"Delete").performClick();
        assertNull(find(a.root,"23"));
    }
    @Test public void toneBrowserAndPicker() {
        Main a = Robolectric.buildActivity(Main.class).setup().get();
        ((View) find(a.root, "Alert sound").getParent().getParent()).performClick();
        assertNotNull(find(a.root, "Built-in sounds"));
        for (Tones tone : Tones.values()) assertNotNull(find(a.root, tone.label));
        find(a.root, "Choose audio file").performClick();
        android.content.Intent intent = Shadows.shadowOf(a).getNextStartedActivityForResult().intent;
        assertEquals(android.content.Intent.ACTION_OPEN_DOCUMENT, intent.getAction());
        assertTrue(intent.getBooleanExtra(android.content.Intent.EXTRA_LOCAL_ONLY, false));
        assertEquals("audio/*", intent.getType());
        a.onActivityResult(42, android.app.Activity.RESULT_CANCELED, null);
        assertEquals("Classic", a.app.sound.name());
    }

    @Test public void selectedRawDocument() throws Exception {
        Assistant app = (Assistant) RuntimeEnvironment.getApplication();
        android.net.Uri uri = android.net.Uri.parse("content://test/selected.wav");
        java.nio.ByteBuffer pcm = java.nio.ByteBuffer.allocate(12 * 44100 * 4)
                .order(java.nio.ByteOrder.nativeOrder());
        while (pcm.hasRemaining()) pcm.putShort((short) 4000).putShort((short) 2000);
        org.robolectric.shadows.ShadowMediaExtractor.addTrack(
                org.robolectric.shadows.util.DataSource.toDataSource(app, uri, null),
                android.media.MediaFormat.createAudioFormat("audio/raw", 44100, 2), pcm.array());
        short[] samples = AudioImport.read(app, uri);
        assertEquals(160000, samples.length);
        assertEquals(3000, samples[1000]);
    }

    @Test public void privateClipStorage() throws Exception {
        Assistant app = (Assistant) RuntimeEnvironment.getApplication();
        short[] wave = Tones.ORBIT.render();
        AudioImport.save(app, wave);
        assertArrayEquals(wave, AudioImport.load(app));
        AudioImport.remove(app);
        try {
            AudioImport.load(app);
            fail("Custom clip survived removal");
        } catch (java.io.IOException expected) { }
    }

    @Test public void alertLifetime() {
        Assistant app = (Assistant) RuntimeEnvironment.getApplication();
        org.robolectric.shadows.ShadowNotificationManager notifications = Shadows.shadowOf(app.notifications());
        notifications.setNotificationPolicyAccessGranted(true);
        app.notifications().setInterruptionFilter(android.app.NotificationManager.INTERRUPTION_FILTER_ALL);
        app.getSystemService(android.media.AudioManager.class).setStreamVolume(3, 5, 0);
        assertNull(app.soundIssue());
        org.robolectric.shadows.ShadowLooper clock = Shadows.shadowOf(android.os.Looper.getMainLooper());
        assertTrue(app.sound.play(10, true, () -> true));
        clock.idleFor(java.time.Duration.ofMillis(9999));
        assertTrue(app.sound.playing());
        clock.idleFor(java.time.Duration.ofMillis(1));
        assertFalse(app.sound.playing());
        assertTrue(app.sound.play(11, true, () -> true));
        app.sound.stop(11);
        assertFalse(app.sound.playing());
        assertTrue(app.sound.play(12, false, () -> true));
        clock.idleFor(java.time.Duration.ofSeconds(11));
        assertTrue(app.sound.playing());
        app.sound.stop(12);
        assertFalse(app.sound.playing());
    }
}
