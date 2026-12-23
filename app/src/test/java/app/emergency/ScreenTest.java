package app.emergency;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;
import android.widget.*;
import android.view.*;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk={34,35,36},application=Assistant.class)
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
    private static final String PHONE = android.Manifest.permission.READ_PHONE_STATE;
    private static final String CONTACTS = android.Manifest.permission.READ_CONTACTS;
    private static final String NOTIFY = android.Manifest.permission.POST_NOTIFICATIONS;

    private Assistant device() {
        Assistant app = (Assistant) RuntimeEnvironment.getApplication();
        Shadows.shadowOf(app.getPackageManager()).setSystemFeature(
                android.content.pm.PackageManager.FEATURE_TELEPHONY, true);
        Shadows.shadowOf(app.getSystemService(android.app.role.RoleManager.class))
                .addAvailableRole(android.app.role.RoleManager.ROLE_CALL_SCREENING);
        Shadows.shadowOf(app.notifications()).setNotificationPolicyAccessGranted(true);
        app.notifications().setInterruptionFilter(android.app.NotificationManager.INTERRUPTION_FILTER_ALL);
        app.getSystemService(android.media.AudioManager.class).setStreamVolume(3, 5, 0);
        return app;
    }

    private void holdRole(Assistant app) {
        Shadows.shadowOf(app.getSystemService(android.app.role.RoleManager.class))
                .addHeldRole(android.app.role.RoleManager.ROLE_CALL_SCREENING);
    }

    private Main launch() {
        Main a = Robolectric.buildActivity(Main.class).setup().get();
        java.util.concurrent.CountDownLatch loaded = new java.util.concurrent.CountDownLatch(1);
        a.app.worker.post(loaded::countDown);
        try { assertTrue(loaded.await(5, java.util.concurrent.TimeUnit.SECONDS)); }
        catch (InterruptedException failure) { throw new AssertionError(failure); }
        Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
        return a;
    }

    private Main returningUser() {
        Assistant app = device();
        Shadows.shadowOf(app).grantPermissions(PHONE, NOTIFY);
        holdRole(app);
        app.prefs.edit().putBoolean("companionAccess", true).putBoolean("heard", true)
                .putBoolean("powerReview", true).apply();
        return launch();
    }

    @Test public void showsLoadingWhileLocalDataIsPending() throws Exception {
        Assistant app = device();
        java.util.concurrent.CountDownLatch pending = new java.util.concurrent.CountDownLatch(1);
        app.worker.post(() -> {
            try { pending.await(15, java.util.concurrent.TimeUnit.SECONDS); }
            catch (InterruptedException e) { Thread.currentThread().interrupt(); }
        });
        try {
            Main a = Robolectric.buildActivity(Main.class).setup().get();
            assertNotNull(find(a.root, "Checking your phone…"));
            assertNull(find(a.root, "Protection off"));
            assertNull(Shadows.shadowOf(a).getLastRequestedPermission());
        } finally { pending.countDown(); }
    }

    @Test public void pausedSoundTestAndDenialDoNotConfirmHearing() {
        Assistant app = device();
        Shadows.shadowOf(app).grantPermissions(PHONE, NOTIFY);
        app.prefs.edit().putBoolean("companionAccess", true).putBoolean("powerReview", true).apply();
        Main a = launch();
        find(a.root, "Play test sound").performClick();
        assertTrue(app.sound.playing());
        org.robolectric.shadows.ShadowAlertDialog.getLatestAlertDialog()
                .getButton(android.content.DialogInterface.BUTTON_NEGATIVE).performClick();
        Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
        assertFalse(app.sound.playing());
        assertFalse(app.prefs.getBoolean("heard", false));
        assertNull(find(a.root, "Caller ID & spam"));
        assertNotNull(find(a.root, "Play test sound"));
        find(a.root, "Play test sound").performClick();
        a.onPause();
        Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
        assertFalse(app.sound.playing());
        assertFalse(app.prefs.getBoolean("heard", false));
    }

    @Test public void disabledNotificationChannelIsNotReady() {
        Main a = returningUser();
        Shadows.shadowOf(a.app.notifications()).setNotificationsEnabled(false);
        a.draw();
        assertNotNull(find(a.root, "Open notifications"));
        assertNull(find(a.root, "Ring rules"));
        Shadows.shadowOf(a.app.notifications()).setNotificationsEnabled(true);
        a.draw();
        assertNotNull(find(a.root, "Ring rules"));
    }

    @Test public void reviewBeforeDashboard() {
        Assistant app = device();
        Shadows.shadowOf(app).denyPermissions(PHONE, CONTACTS, NOTIFY);
        Main a = launch();
        assertNotNull(find(a.root, "Keep your Phone app"));
        assertNull(find(a.root, "Ring rules"));
        org.robolectric.shadows.ShadowActivity.PermissionsRequest prompt =
                Shadows.shadowOf(a).getLastRequestedPermission();
        assertArrayEquals(new String[]{PHONE, NOTIFY, CONTACTS}, prompt.requestedPermissions);
        assertEquals(LaunchFlow.ACCESS, Shadows.shadowOf(a).getNextStartedActivityForResult().requestCode);
        Shadows.shadowOf(app).grantPermissions(PHONE, NOTIFY);
        a.onRequestPermissionsResult(LaunchFlow.ACCESS, prompt.requestedPermissions, new int[]{0,0,-1});
        assertNotNull(find(a.root, "Background access"));
        find(a.root, "Next").performClick();
        assertNull(find(a.root, "Ring rules"));
        assertNotNull(find(a.root, "Check the alert sound"));
        find(a.root, "Play test sound").performClick();
        org.robolectric.shadows.ShadowAlertDialog.getLatestAlertDialog()
                .getButton(android.content.DialogInterface.BUTTON_POSITIVE).performClick();
        Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
        assertTrue(app.prefs.getBoolean("heard", false));
        assertFalse(app.screening());
        assertNull(find(a.root, "Protection off"));
        assertNotNull(find(a.root, "Caller ID & spam"));
        assertEquals(LaunchFlow.ROLE, Shadows.shadowOf(a).getNextStartedActivityForResult().requestCode);
        a.onActivityResult(LaunchFlow.ROLE, android.app.Activity.RESULT_CANCELED, null);
        a.draw();
        Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
        assertNull(Shadows.shadowOf(a).getNextStartedActivityForResult());
        assertNotNull(find(a.root, "Choose again"));
        assertNull(find(a.root, "Emergency contacts"));
        holdRole(app);
        Shadows.shadowOf(app).grantPermissions(CONTACTS);
        a.onActivityResult(LaunchFlow.ROLE, android.app.Activity.RESULT_OK, null);
        assertNotNull(find(a.root, "Protection off"));
        assertFalse(app.contactsEnabled());
        assertNull(find(a.root, "Set up  ›"));
        assertNotNull(find(a.root, "Privacy & data"));
    }

    @Test public void missingRequiredAccessKeepsDashboardClosed() {
        Assistant app = device();
        Shadows.shadowOf(app).denyPermissions(PHONE, CONTACTS, NOTIFY);
        Main a = launch();
        a.onRequestPermissionsResult(LaunchFlow.ACCESS, new String[]{PHONE,NOTIFY,CONTACTS}, new int[]{-1,-1,-1});
        find(a.root, "Try again").performClick();
        org.robolectric.shadows.ShadowActivity.PermissionsRequest prompt =
                Shadows.shadowOf(a).getLastRequestedPermission();
        assertArrayEquals(new String[]{PHONE, NOTIFY}, prompt.requestedPermissions);
        a.onRequestPermissionsResult(LaunchFlow.ACCESS, prompt.requestedPermissions, new int[]{-1,-1});
        assertNotNull(find(a.root, "Try again"));
        assertNotNull(find(a.root, "Open app settings"));
        assertNull(find(a.root, "Ring rules"));
        assertFalse(app.enabled());
        assertFalse(app.screening());
    }

    @Test public void revocationRechecksRequiredAccess() {
        Main a = returningUser();
        assertNotNull(find(a.root, "Protection off"));
        assertNull(Shadows.shadowOf(a).getLastRequestedPermission());
        a.app.prefs.edit().putBoolean("enabled", true).apply();
        Shadows.shadowOf(a.app).denyPermissions(PHONE);
        a.draw();
        assertNotNull(find(a.root, "Check call access"));
        assertNotNull(find(a.root, "Manage caller ID apps"));
        assertNull(find(a.root, "Ring rules"));
        assertFalse(a.app.enabled());
        Shadows.shadowOf(a.app).grantPermissions(PHONE);
        a.draw();
        assertNotNull(find(a.root, "Protection off"));
    }

    @Test public void meetingCanQuietCallsEvenWithMutedMedia() {
        Main a = returningUser();
        Assistant app = a.app;
        app.prefs.edit().remove("fault").apply();
        app.getSystemService(android.media.AudioManager.class).setStreamVolume(3,0,0);
        assertNotNull(app.activationIssue());
        find(a.root,"Meeting").performClick();
        assertNull(app.activationIssue());
        assertEquals(app.text(R.string.muted_media),app.protectionIssue());
        a.go(5);
        find(a.root,a.getString(R.string.start)).performClick();
        assertTrue(app.enabled());
    }

    @Test public void modesAndPages(){
        Main a=returningUser();
        assertNotNull(find(a.root,"Protection off"));
        find(a.root,"Sleep").performClick();
        assertEquals(Policy.Mode.SLEEP,a.app.policy().mode);
        find(a.root,"Meeting").performClick();
        assertEquals(Policy.Mode.MEETING,a.app.policy().mode);
        assertNotNull(find(a.root,a.getString(R.string.meeting_info)));
        assertNotNull(find(a.root,a.getString(R.string.meeting_hint)));
        a.go(1);
        assertNull(find(a.root,"+"));
        assertNotNull(find(a.root,a.getString(R.string.meeting_backup)));
        find(a.root,"VIP contacts").performClick();
        assertNotNull(find(a.root,a.getString(R.string.vip_hint)));
        a.go(0);
        assertEquals(5,a.app.policy().full);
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
    @Test public void companionDashboard() {
        Main a = returningUser();
        assertNull(find(a.root, "Dial"));
        ((View)find(a.root, "Background").getParent().getParent()).performClick();
        assertNotNull(find(a.root, "Monitor stopped"));
        assertFalse(find(a.root, "Start 10-second check").isEnabled());
        find(a.root, "Review app battery settings").performClick();
        assertEquals(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Shadows.shadowOf(a).getNextStartedActivity().getAction());
    }

    @Test public void toneBrowserAndPicker() {
        Main a = returningUser();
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

    @Test @Config(sdk={29,33,34,35,36})
    public void firstLaunchRequestsOnlyApplicablePermissionsOnce() {
        Assistant app = device();
        Shadows.shadowOf(app).denyPermissions(PHONE, NOTIFY, CONTACTS);
        Main a = launch();
        String[] expected = android.os.Build.VERSION.SDK_INT >= 33
                ? new String[]{PHONE,NOTIFY,CONTACTS} : new String[]{PHONE,CONTACTS};
        assertArrayEquals(expected, Shadows.shadowOf(a).getLastRequestedPermission().requestedPermissions);
        a.onRequestPermissionsResult(LaunchFlow.ACCESS, new String[0], new int[0]);
        assertNotNull(find(a.root,"Try again"));
        Main resumed = launch();
        assertNull(Shadows.shadowOf(resumed).getLastRequestedPermission());
        assertNull(find(resumed.root,"Ring rules"));
        Shadows.shadowOf(app).grantPermissions(PHONE,NOTIFY);
        resumed.draw();
        assertNotNull(find(resumed.root,"Background access"));
    }

    @Test public void partialDenialOnlyRetriesMissingRequiredAccess() {
        Assistant app = device();
        Shadows.shadowOf(app).denyPermissions(PHONE, NOTIFY, CONTACTS);
        Main a = launch();
        Shadows.shadowOf(app).grantPermissions(PHONE);
        a.onRequestPermissionsResult(LaunchFlow.ACCESS, new String[]{PHONE,NOTIFY,CONTACTS}, new int[]{0,-1,-1});
        assertNull(find(a.root,"Next"));
        find(a.root,"Try again").performClick();
        assertArrayEquals(new String[]{NOTIFY}, Shadows.shadowOf(a).getLastRequestedPermission().requestedPermissions);
        Shadows.shadowOf(app).grantPermissions(NOTIFY);
        a.onRequestPermissionsResult(LaunchFlow.ACCESS, new String[]{NOTIFY}, new int[]{0});
        assertNotNull(find(a.root,"Background access"));
        find(a.root,"Back").performClick();
        find(a.root,"Allow contacts").performClick();
        assertArrayEquals(new String[]{CONTACTS}, Shadows.shadowOf(a).getLastRequestedPermission().requestedPermissions);
        Shadows.shadowOf(app).grantPermissions(CONTACTS);
        a.onRequestPermissionsResult(LaunchFlow.ACCESS, new String[]{CONTACTS}, new int[]{0});
        assertTrue(app.contactsEnabled());
        assertNotNull(find(a.root,"Background access"));
    }

    @Test public void backAndNextKeepProgressWithoutRepeatingQuestions() {
        Main a = returningUser();
        a.go(3);
        find(a.root,"Review permissions").performClick();
        assertNotNull(find(a.root,"1 of 4"));
        find(a.root,"Next").performClick();
        assertNotNull(find(a.root,"2 of 4"));
        find(a.root,"Next").performClick();
        assertNotNull(find(a.root,"3 of 4"));
        a.onBackPressed();
        assertNotNull(find(a.root,"2 of 4"));
        find(a.root,"Back").performClick();
        assertNotNull(find(a.root,"1 of 4"));
        for (int i=0;i<3;i++) find(a.root,"Next").performClick();
        assertNotNull(find(a.root,"4 of 4"));
        find(a.root,"Back").performClick();
        find(a.root,"Next").performClick();
        find(a.root,"Finish").performClick();
        assertNotNull(find(a.root,"Ring rules"));
        assertNull(Shadows.shadowOf(a).getLastRequestedPermission());
        assertNull(Shadows.shadowOf(a).getNextStartedActivityForResult());
        assertFalse(a.app.sound.playing());
    }

    @Test public void automaticBatteryAdvanceRequiresAChange() {
        Assistant app = device();
        Shadows.shadowOf(app).grantPermissions(PHONE,NOTIFY);
        app.prefs.edit().putBoolean("companionAccess",true).apply();
        Main a = launch();
        find(a.root,"Review app battery settings").performClick();
        a.onPause();
        a.onResume();
        assertNotNull(find(a.root,"Background access"));
        find(a.root,"Review app battery settings").performClick();
        a.onPause();
        Shadows.shadowOf(app.getSystemService(android.os.PowerManager.class))
                .setIgnoringBatteryOptimizations(app.getPackageName(),true);
        a.onResume();
        assertNotNull(find(a.root,"Check the alert sound"));
        assertTrue(app.prefs.getBoolean("powerReview",false));
        find(a.root,"Back").performClick();
        assertNotNull(find(a.root,"Background access"));
    }

    @Test public void weeklySleepUsesStartDayAcrossMidnight() {
        Assistant app = device();
        app.prefs.edit().putInt("mode",Policy.Mode.SLEEP.ordinal()).putInt("days",16).apply();
        Policy policy = app.policy();
        java.time.LocalDateTime friday = java.time.LocalDateTime.of(2026,1,2,22,0);
        assertTrue(app.scheduled(policy,friday));
        assertFalse(app.scheduled(policy,friday.minusMinutes(1)));
        assertTrue(app.scheduled(policy,friday.plusHours(8)));
        assertFalse(app.scheduled(policy,friday.plusHours(9)));
        assertFalse(app.scheduled(policy,friday.plusDays(1)));
        app.prefs.edit().putInt("days",64).apply();
        assertTrue(app.scheduled(policy,friday.plusDays(2).plusHours(7)));
    }

    @Test public void readinessShowsMutedVolumeAndCanForgetDecision() {
        Main a = returningUser();
        a.app.getSystemService(android.media.AudioManager.class).setStreamVolume(3,0,0);
        ((View)find(a.root,"Bedtime check").getParent().getParent()).performClick();
        assertNotNull(find(a.root,"Media volume is muted"));
        a.app.prefs.edit().putBoolean("probeHeard",false).apply();
        a.draw();
        assertNotNull(find(a.root,"You reported no sound. Check your audio output and repeat the background test."));
        find(a.root,"Explain the latest decision").performClick();
        a.app.note(R.string.waiting);
        assertNotNull(find(a.root,a.getString(R.string.waiting)));
        find(a.root,"Explain the latest decision").performClick();
        assertNull(find(a.root,a.getString(R.string.waiting)));
        assertTrue(a.app.lastDecision().contains("No recent"));
        assertEquals(R.string.bluetooth,Bedtime.outputLabel(android.media.AudioDeviceInfo.TYPE_BLUETOOTH_A2DP));
        assertEquals(R.string.headphones,Bedtime.outputLabel(android.media.AudioDeviceInfo.TYPE_USB_HEADSET));
    }

    @Test @Config(qualifiers="night")
    public void nightThemeAndWidgetLinks() {
        Main a = returningUser();
        assertTrue(a.dark);
        assertNotEquals(Screen.INK,a.inkColor(Screen.INK));
        a.onNewIntent(new android.content.Intent(ProtectionWidget.CHECK));
        assertNotNull(find(a.root,"Audio output"));
        a.onNewIntent(new android.content.Intent(ProtectionWidget.CONTROL));
        assertNotNull(find(a.root,"Start protection"));
        assertFalse(a.app.enabled());
        android.view.View widget = a.getLayoutInflater().inflate(R.layout.protection_widget,null);
        assertNotNull(widget.findViewById(R.id.service_control));
        assertNotNull(widget.findViewById(R.id.widget_check));
    }

    @Test public void openCallerEditorAndSleepDayPicker() {
        Main a = returningUser();
        a.go(2);
        find(a.root,"+  Add caller rule").performClick();
        android.app.AlertDialog editor = org.robolectric.shadows.ShadowAlertDialog.getLatestAlertDialog();
        assertTrue(editor.isShowing());
        editor.dismiss();
        a.go(1);
        find(a.root,"Every day").performClick();
        android.app.AlertDialog days = org.robolectric.shadows.ShadowAlertDialog.getLatestAlertDialog();
        assertEquals(7,days.getListView().getCount());
        days.getButton(android.content.DialogInterface.BUTTON_POSITIVE).performClick();
        assertTrue(a.app.prefs.getInt("days",0) == 127);
    }

    private void measureScreen(Main a) {
        int width = a.dp(a.getResources().getConfiguration().screenWidthDp);
        a.scroll.measure(View.MeasureSpec.makeMeasureSpec(width,View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(a.dp(820),View.MeasureSpec.EXACTLY));
        a.scroll.layout(0,0,width,a.dp(820));
    }

    @Test @Config(sdk={29,33,36},qualifiers="w390dp-h820dp-mdpi")
    public void themesAreVisibleAndPreserveProtectionSettings() {
        Main a = returningUser();
        a.app.prefs.edit().putInt("short",2).putInt("full",6).putInt("mode",1).apply();
        measureScreen(a);
        assertTrue(find(a.root,"Meeting").getHeight() >= a.dp(48));
        ((View)find(a.root,"Appearance").getParent().getParent()).performClick();
        for (Palette scene : Palette.values()) {
            measureScreen(a);
            TextView title=find(a.root,a.getString(scene.name));
            ViewGroup tile=(ViewGroup)title.getParent().getParent();
            assertTrue(tile.getChildAt(0).getHeight() > a.dp(60));
            tile.performClick();
            assertEquals(scene,a.palette);
            assertEquals(scene,Palette.chosen(a.app.prefs));
            assertFalse(a.app.enabled());
            assertEquals(2,a.app.policy().brief);
            assertEquals(6,a.app.policy().full);
            assertEquals(Policy.Mode.SLEEP,a.app.policy().mode);
        }
        assertEquals(Palette.GRAPHITE,launch().palette);
    }

    @Test @Config(sdk={29,33,36},qualifiers="night")
    public void displayChoiceCanOverrideAndRestoreSystemDark() {
        Main a=returningUser();
        assertTrue(a.dark);
        a.go(Main.APPEARANCE);
        find(a.root,"Light").performClick();
        Main light=launch();
        assertFalse(light.dark);
        light.go(Main.APPEARANCE);
        find(light.root,"System").performClick();
        assertTrue(launch().dark);
    }

    @Test @Config(sdk={29,33,36},qualifiers="ta-rIN-w320dp-h720dp-mdpi")
    public void compactTranslatedLayoutKeepsControlsReachable() {
        Main a=returningUser();
        measureScreen(a);
        assertTrue(find(a.root,a.getString(R.string.always)).getWidth()>=a.dp(125));
        a.go(Main.APPEARANCE);
        measureScreen(a);
        TextView title=find(a.root,a.getString(R.string.scene_blossom));
        ViewGroup tile=(ViewGroup)title.getParent().getParent();
        assertTrue(tile.getWidth() > a.dp(250));
        tile.performClick();
        assertEquals(Palette.BLOSSOM,a.palette);
        assertEquals("மொழி",a.getString(R.string.language));
    }
}
