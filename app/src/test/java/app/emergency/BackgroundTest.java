package app.emergency;

import android.app.*;
import android.app.role.RoleManager;
import android.content.*;
import android.media.AudioManager;
import android.net.Uri;
import android.os.Looper;
import android.provider.Settings;
import android.telecom.Call;
import android.telephony.TelephonyManager;
import java.time.Duration;
import java.util.concurrent.*;
import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;
import org.robolectric.android.controller.ServiceController;
import org.robolectric.shadow.api.Shadow;
import org.robolectric.shadows.ShadowCallScreeningService;
import org.robolectric.util.ReflectionHelpers;
import static android.telephony.TelephonyManager.*;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

@RunWith(RobolectricTestRunner.class)
@Config(sdk={29,33,34,35,36},application=BackgroundTest.LocalApp.class)
public class BackgroundTest {
    /** Robolectric does not provide the device AndroidKeyStore. Keep the real file and policy. */
    public static class LocalApp extends Assistant {
        @Override public void onCreate() {
            Settings.Global.putInt(getContentResolver(), Settings.Global.BOOT_COUNT, 5);
            super.onCreate();
        }
        volatile boolean unavailable;
        @Override SecretKey callerKey() throws Exception {
            if (unavailable) throw new java.security.KeyStoreException("Unavailable");
            return new SecretKeySpec(new byte[32], "HmacSHA256");
        }
    }

    private Assistant app;
    private TelephonyManager phone;
    private Screening screens;
    private ProtectionService monitor;
    private ServiceController<ProtectionService> control;
    private long next;
    private static final String NUMBER = "+12025550123";

    private void drain() throws Exception {
        drainWorker();
        assertFalse("Local call history failed", app.prefs.getBoolean("fault", false));
    }

    private void drainWorker() throws Exception {
        CountDownLatch latch = new CountDownLatch(1);
        app.worker.post(latch::countDown);
        assertTrue(latch.await(5, TimeUnit.SECONDS));
        shadowOf(Looper.getMainLooper()).idle();
    }

    @Before public void setup() throws Exception {
        app = (Assistant) RuntimeEnvironment.getApplication();
        shadowOf(app).grantPermissions(android.Manifest.permission.READ_PHONE_STATE,
                android.Manifest.permission.POST_NOTIFICATIONS);
        shadowOf(app.getSystemService(RoleManager.class)).addHeldRole(RoleManager.ROLE_CALL_SCREENING);
        shadowOf(app.getPackageManager()).setSystemFeature("android.hardware.telephony", true);
        shadowOf(app.notifications()).setNotificationPolicyAccessGranted(true);
        app.notifications().setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_ALL);
        AudioManager audio = app.getSystemService(AudioManager.class);
        audio.setStreamVolume(AudioManager.STREAM_MUSIC, 6, 0);
        audio.setRingerMode(AudioManager.RINGER_MODE_SILENT);
        phone = app.getSystemService(TelephonyManager.class);
        shadowOf(phone).setSimCountryIso("us");
        app.prefs.edit().putBoolean("heard",true).putBoolean("companionAccess",true)
                .putBoolean("powerReview",true).putBoolean("enabled",true).apply();
        drain();
        control = Robolectric.buildService(ProtectionService.class).create();
        monitor = control.get();
        assertEquals(Service.START_STICKY, monitor.onStartCommand(new Intent(),0,1));
        assertSame(monitor, app.monitor);
        assertTrue(shadowOf(monitor).isLastForegroundNotificationAttached());
        screens = Robolectric.buildService(Screening.class).create().get();
    }

    @After public void finish() { if (control != null) control.destroy(); }

    private void state(int value) throws Exception {
        shadowOf(phone).setCallState(value);
        app.sendBroadcast(new Intent(ACTION_PHONE_STATE_CHANGED));
        shadowOf(Looper.getMainLooper()).idle();
        drain();
    }
    private void screen(long time, String number) throws Exception {
        screen(time, number, false);
    }
    private void screen(long time, String number, boolean quiet) throws Exception {
        respond(time,number,quiet);
        drain();
    }
    private void respond(long time, String number, boolean quiet) {
        Call.Details call = Shadow.newInstanceOf(Call.Details.class);
        ReflectionHelpers.setField(call,"mHandle", Uri.fromParts("tel",number,null));
        ReflectionHelpers.setField(call,"mCallDirection",Call.Details.DIRECTION_INCOMING);
        ReflectionHelpers.setField(call,"mCreationTimeMillis",time);
        screens.onScreenCall(call);
        ShadowCallScreeningService shadow = Shadow.extract(screens);
        android.telecom.CallScreeningService.CallResponse response =
                shadow.getLastRespondToCallInput().get().getCallResponse();
        assertFalse(response.getDisallowCall());
        assertFalse(response.getRejectCall());
        assertEquals(quiet, response.getSilenceCall());
    }
    private void ring() throws Exception {
        screen(++next, NUMBER);
        state(CALL_STATE_RINGING);
    }

    @Test public void dashboardDestroyedAndFiveIncomingCalls() throws Exception {
        org.robolectric.android.controller.ActivityController<Main> window =
                Robolectric.buildActivity(Main.class).setup();
        window.pause().stop().destroy();
        assertEquals(0, app.visibleScreens);
        for (int i=1; i<=5; i++) {
            ring();
            assertEquals("Call " + i, i>=3, app.sound.playing());
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(11));
            assertEquals(i==5, app.sound.playing());
            state(CALL_STATE_IDLE);
            assertFalse(app.sound.playing());
        }
        assertEquals(3,app.today());
    }

    @Test public void answerResetsAndDuplicateDoesNotAdvance() throws Exception {
        state(CALL_STATE_RINGING);
        screen(++next, NUMBER);
        screen(next, NUMBER);
        state(CALL_STATE_IDLE);
        ring();
        assertFalse(app.sound.playing());
        state(CALL_STATE_IDLE);
        ring();
        assertTrue(app.sound.playing());
        state(CALL_STATE_OFFHOOK);
        assertFalse(app.sound.playing());
        state(CALL_STATE_IDLE);
        ring();
        assertFalse(app.sound.playing());
    }

    @Test public void screeningWithoutRingingCannotCauseAnAlert() throws Exception {
        app.prefs.edit().putInt("short",2).apply();
        screen(++next,NUMBER);
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(9));
        state(CALL_STATE_RINGING);
        state(CALL_STATE_IDLE);
        ring();
        assertFalse(app.sound.playing());
    }

    @Test public void screeningRoleLostStopsMonitor() throws Exception {
        app.prefs.edit().putBoolean("diagnostics",true).apply();
        ring();
        app.mute(app.token(NUMBER));
        assertEquals(1, app.muteCount());
        assertTrue(app.lastDecision().contains("Waiting"));
        shadowOf(app.getSystemService(RoleManager.class)).removeHeldRole(RoleManager.ROLE_CALL_SCREENING);
        state(CALL_STATE_IDLE);
        assertFalse(app.enabled());
        assertTrue(shadowOf(monitor).isStoppedBySelf());
        assertEquals(0, app.muteCount());
        assertTrue(app.lastDecision().contains("No recent"));
    }

    @Test public void screeningWhileMonitorMissingExplainsGap() throws Exception {
        app.prefs.edit().putBoolean("diagnostics",true).apply();
        control.destroy();
        control = null;
        screen(++next, NUMBER);
        assertTrue(app.lastDecision().contains("monitor was stopped"));
        assertFalse(app.sound.playing());
    }

    @Test public void checkRunsWhenActivityStoppedAndIsSilentAfterTimeout() throws Exception {
        org.robolectric.android.controller.ActivityController<Main> window =
                Robolectric.buildActivity(Main.class).setup();
        monitor.scheduleProbe();
        window.pause().stop();
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(10));
        assertTrue(app.sound.playing());
        assertTrue(app.probeMessage().contains("background"));
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(10));
        assertFalse(app.sound.playing());
        assertEquals(0,app.today());
        window.destroy();
    }

    @Test public void noProbeResultWhenVisible() {
        org.robolectric.android.controller.ActivityController<Main> window =
                Robolectric.buildActivity(Main.class).setup();
        monitor.scheduleProbe();
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(10));
        assertFalse(app.sound.playing());
        assertTrue(app.probeMessage().contains("visible"));
        window.pause().stop().destroy();
    }

    @Test public void screenOffAndNotificationControls() throws Exception {
        shadowOf(app.getSystemService(android.os.PowerManager.class)).setIsInteractive(false);
        ring();
        state(CALL_STATE_IDLE);
        ring();
        state(CALL_STATE_IDLE);
        ring();
        assertTrue(app.sound.playing());
        Notification notice = shadowOf(app.notifications()).getNotification(408);
        assertEquals("Silence",notice.actions[0].title.toString());
        notice.actions[0].actionIntent.send();
        shadowOf(Looper.getMainLooper()).idle();
        assertFalse(app.sound.playing());
        assertTrue(app.enabled());
        state(CALL_STATE_IDLE);
        ring();
        assertTrue(app.sound.playing());
        // A delayed notification tap from the previous call cannot stop this one.
        notice.actions[0].actionIntent.send();
        shadowOf(Looper.getMainLooper()).idle();
        assertTrue(app.sound.playing());
        notice.actions[1].actionIntent.send();
        shadowOf(Looper.getMainLooper()).idle();
        assertFalse(app.enabled());
        assertFalse(app.sound.playing());
    }

    @Test public void serviceRestartAndDoNotDisturb() throws Exception {
        ring();
        state(CALL_STATE_IDLE);
        ring();
        state(CALL_STATE_IDLE);
        control.destroy();
        assertNull(app.monitor);
        control = Robolectric.buildService(ProtectionService.class).create();
        monitor = control.get();
        assertEquals(Service.START_STICKY, monitor.onStartCommand(null,0,2));
        app.notifications().setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_NONE);
        ring();
        assertFalse(app.sound.playing());
        state(CALL_STATE_IDLE);
        app.notifications().setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_ALL);
        ring();
        assertTrue(app.sound.playing());
        shadowOf(phone).setCallState(CALL_STATE_IDLE);
        // Simulate losing the terminal broadcast while Android still reports IDLE.
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(1));
        assertFalse(app.sound.playing());
    }

    @Test public void pendingTestYieldsToActualPhoneState() throws Exception {
        monitor.scheduleProbe();
        assertTrue(monitor.checking());
        state(CALL_STATE_RINGING);
        assertFalse(monitor.checking());
        state(CALL_STATE_IDLE);
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(12));
        assertFalse(app.sound.playing());
    }

    @Test public void noCallHandlingOrDialingPrivileges() throws Exception {
        android.content.pm.PackageManager pm = app.getPackageManager();
        android.content.pm.PackageInfo info = pm.getPackageInfo(app.getPackageName(),
                android.content.pm.PackageManager.GET_PERMISSIONS | android.content.pm.PackageManager.GET_SERVICES);
        java.util.List<String> permissions = java.util.Arrays.asList(info.requestedPermissions);
        assertFalse(permissions.contains(android.Manifest.permission.CALL_PHONE));
        assertFalse(permissions.contains(android.Manifest.permission.READ_CALL_LOG));
        assertFalse(permissions.contains(android.Manifest.permission.ANSWER_PHONE_CALLS));
        assertFalse(permissions.contains(android.Manifest.permission.USE_FULL_SCREEN_INTENT));
        assertTrue(pm.queryIntentActivities(new Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + NUMBER))
                .setPackage(app.getPackageName()), 0).isEmpty());
        for (android.content.pm.ServiceInfo service : info.services) {
            assertNotEquals(android.Manifest.permission.BIND_INCALL_SERVICE,service.permission);
        }
    }

    @Test public void rebootHonorsOptIn() {
        RestoreProtection receiver = new RestoreProtection();
        app.prefs.edit().putBoolean("enabled",false).apply();
        receiver.onReceive(app, new Intent(Intent.ACTION_BOOT_COMPLETED));
        assertNull(shadowOf(app).getNextStartedService());
        app.prefs.edit().putBoolean("enabled",true).apply();
        receiver.onReceive(app, new Intent(Intent.ACTION_BOOT_COMPLETED));
        assertEquals(ProtectionService.class.getName(),shadowOf(app).getNextStartedService().getComponent().getClassName());
    }

    @Test public void notificationPermissionLostDuringCountdown() {
        monitor.scheduleProbe();
        shadowOf(app.notifications()).setNotificationsEnabled(false);
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(10));
        assertFalse(app.sound.playing());
        assertFalse(app.enabled());
        assertTrue(shadowOf(monitor).isStoppedBySelf());
        assertTrue(app.probeMessage().contains("Access changed"));
    }

    @Test public void revokingPhoneAccessStopsLiveAlertAndPreventsRestart() throws Exception {
        ring();
        state(CALL_STATE_IDLE);
        ring();
        state(CALL_STATE_IDLE);
        ring();
        assertTrue(app.sound.playing());
        shadowOf(app).denyPermissions(android.Manifest.permission.READ_PHONE_STATE);
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(1));
        assertFalse(app.sound.playing());
        assertTrue(shadowOf(monitor).isStoppedBySelf());
        assertFalse(app.enabled());
        assertEquals(Service.START_NOT_STICKY, monitor.onStartCommand(null, 0, 2));
    }

    @Test public void callersStaySeparateAndOverlappingCallsAreSkipped() throws Exception {
        ring();
        state(CALL_STATE_IDLE);
        ring();
        state(CALL_STATE_IDLE);
        screen(++next,"+12025550128");
        state(CALL_STATE_RINGING);
        assertFalse(app.sound.playing());
        state(CALL_STATE_IDLE);
        ring();
        assertTrue(app.sound.playing());
        screen(++next,"+12025550128");
        assertFalse(app.sound.playing());
        state(CALL_STATE_IDLE);
        screen(++next,"+12025550128");
        state(CALL_STATE_RINGING);
        assertFalse(app.sound.playing());
    }

    @Test public void changingRingerModeStopsAudioAndRemovesSilenceAction() throws Exception {
        app.prefs.edit().putInt("short",2).apply();
        ring();
        state(CALL_STATE_IDLE);
        ring();
        assertTrue(app.sound.playing());
        app.getSystemService(AudioManager.class).setRingerMode(AudioManager.RINGER_MODE_NORMAL);
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(1));
        assertFalse(app.sound.playing());
        Notification notice = shadowOf(app.notifications()).getNotification(408);
        assertEquals(1, notice.actions.length);
        assertEquals("Turn off",notice.actions[0].title.toString());
    }

    private void miss() throws Exception { ring(); state(CALL_STATE_IDLE); }

    @Test public void filteredAnswerResetsOnlyThatCaller() throws Exception {
        miss(); miss();
        String other = "+12025550128";
        for (int i=0;i<2;i++) {
            screen(++next,other);
            state(CALL_STATE_RINGING);
            state(CALL_STATE_IDLE);
        }
        app.prefs.edit().putInt("mode",Policy.Mode.STUDY.ordinal()).apply();
        ring();
        assertFalse(app.sound.playing());
        state(CALL_STATE_OFFHOOK);
        state(CALL_STATE_IDLE);
        app.prefs.edit().putInt("mode",Policy.Mode.ALWAYS.ordinal()).apply();
        ring();
        assertFalse("Answered caller must restart from one",app.sound.playing());
        state(CALL_STATE_IDLE);
        screen(++next,other);
        state(CALL_STATE_RINGING);
        assertTrue(app.sound.playing());
    }

    @Test public void disablingPreservesDailyTotalUntilExplicitClear() throws Exception {
        miss(); miss(); miss();
        assertEquals(1,app.today());
        app.disableProtection();
        drain();
        assertEquals(1,app.today());
        app.clear(false, () -> {});
        drain();
        assertEquals(0,app.today());
    }

    @Test public void staleUnmatchedRingDoesNotUsePreviousIdentity() throws Exception {
        miss(); miss();
        screen(++next,NUMBER);
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(4));
        state(CALL_STATE_RINGING);
        assertFalse(app.sound.playing());
    }

    @Test public void normalMissesCountButPlaybackRequiresSilent() throws Exception {
        AudioManager audio = app.getSystemService(AudioManager.class);
        audio.setRingerMode(AudioManager.RINGER_MODE_NORMAL);
        miss(); miss();
        assertEquals(0,app.today());
        audio.setRingerMode(AudioManager.RINGER_MODE_SILENT);
        ring();
        assertTrue(app.sound.playing());
    }

    @Test public void mutedCallerDoesNotMuteAnotherVipAndExpires() throws Exception {
        String second = "+12025550128";
        app.add("vip",NUMBER,"One", () -> {});
        app.add("vip",second,"Two", () -> {});
        drain();
        ring();
        assertTrue(app.sound.playing());
        Notification note = shadowOf(app.notifications()).getNotification(408);
        assertEquals("Mute 30 min",note.actions[2].title.toString());
        note.actions[2].actionIntent.send();
        shadowOf(Looper.getMainLooper()).idle();
        assertFalse(app.sound.playing());
        assertEquals(1,app.muteCount());
        state(CALL_STATE_IDLE);
        ring();
        assertFalse(app.sound.playing());
        state(CALL_STATE_IDLE);
        screen(++next,second);
        state(CALL_STATE_RINGING);
        assertTrue(app.sound.playing());
        note.actions[2].actionIntent.send();
        shadowOf(Looper.getMainLooper()).idle();
        assertTrue(app.sound.playing());
        state(CALL_STATE_IDLE);
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMinutes(30));
        assertEquals(0,app.muteCount());
        ring();
        assertTrue(app.sound.playing());
    }

    @Test public void customRuleUsesPrivateTokenAndRespectsExclusion() throws Exception {
        app.add("custom",NUMBER,"Family",2,3,() -> {});
        drain();
        assertFalse(app.entries("custom").toString().contains(NUMBER));
        miss(); ring();
        assertTrue(app.sound.playing());
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(11));
        assertFalse(app.sound.playing());
        state(CALL_STATE_IDLE);
        ring();
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(11));
        assertTrue(app.sound.playing());
        state(CALL_STATE_IDLE);
        app.add("block",NUMBER,"", () -> {});
        drain();
        assertTrue(app.entries("custom").isEmpty());
        ring();
        assertFalse(app.sound.playing());
    }

    @Test public void diagnosticIsOptInAnonymousAndClearedOnStop() throws Exception {
        miss();
        assertTrue(app.lastDecision().contains("No recent"));
        app.prefs.edit().putBoolean("diagnostics",true).apply();
        miss();
        assertTrue(app.lastDecision().contains("Waiting"));
        app.notifications().setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_NONE);
        ring();
        assertTrue(app.lastDecision().contains("Do Not Disturb"));
        assertFalse(app.lastDecision().contains(NUMBER));
        assertFalse(app.prefs.getAll().toString().contains(app.lastDecision()));
        app.disableProtection();
        drain();
        assertTrue(app.lastDecision().contains("No recent"));
    }

    @Test public void filteredMissDoesNotInflateHistory() throws Exception {
        miss();
        app.prefs.edit().putInt("mode",Policy.Mode.STUDY.ordinal()).apply();
        miss(); miss();
        app.prefs.edit().putInt("mode",Policy.Mode.ALWAYS.ordinal()).apply();
        ring();
        assertFalse(app.sound.playing());
        state(CALL_STATE_IDLE);
        ring();
        assertTrue(app.sound.playing());
    }

    @Test public void sameTimestampDifferentNumberIsAmbiguous() throws Exception {
        miss(); miss(); ring();
        assertTrue(app.sound.playing());
        screen(next,"+12025550128");
        assertFalse(app.sound.playing());
    }

    private void meetingCall(String caller, boolean expected) throws Exception {
        screen(++next, caller, true);
        state(CALL_STATE_RINGING);
        assertEquals("Call " + next, expected, app.sound.playing());
        if (expected) {
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(11));
            assertTrue("Meeting uses full sound", app.sound.playing());
        }
        state(CALL_STATE_IDLE);
        assertFalse(app.sound.playing());
    }

    @Test public void meetingSilencesOrdinaryAndCustomCallsEvenWithRingerOn() throws Exception {
        app.selectMode(Policy.Mode.MEETING);
        app.prefs.edit().putBoolean("diagnostics",true).apply();
        AudioManager audio = app.getSystemService(AudioManager.class);
        audio.setRingerMode(AudioManager.RINGER_MODE_NORMAL);
        for (int i=0; i<8; i++) meetingCall(NUMBER,false);
        assertEquals(app.text(R.string.meeting_hint),app.lastDecision());
        app.add("custom",NUMBER,"Caller",2,3,() -> {});
        drain();
        for (int i=0; i<6; i++) meetingCall(NUMBER,false);
        meetingCall("unknown",false);
        assertEquals(0,app.today());
        assertEquals(AudioManager.RINGER_MODE_NORMAL,audio.getRingerMode());
        app.selectMode(Policy.Mode.ALWAYS);
        screen(++next,NUMBER,false);
    }

    @Test public void meetingOnlyFifthForSameVipAcrossRingerSettings() throws Exception {
        String other = "+12025550128";
        app.add("vip",NUMBER,"One",() -> {});
        app.add("vip",other,"Two",() -> {});
        drain();
        app.prefs.edit().putInt("short",2).putInt("full",3).apply();
        app.selectMode(Policy.Mode.MEETING);
        AudioManager audio = app.getSystemService(AudioManager.class);
        for (int mode : new int[]{AudioManager.RINGER_MODE_NORMAL, AudioManager.RINGER_MODE_SILENT,
                AudioManager.RINGER_MODE_VIBRATE}) {
            audio.setRingerMode(mode);
            for (int i=1;i<=7;i++) {
                if (i==4) meetingCall(other,false);
                meetingCall(NUMBER,i==5);
            }
            assertEquals(mode,audio.getRingerMode());
            screen(++next,NUMBER,true);
            state(CALL_STATE_RINGING);
            assertFalse(app.sound.playing());
            state(CALL_STATE_OFFHOOK);
            state(CALL_STATE_IDLE);
        }
        assertEquals(3,app.today());
    }

    @Test public void meetingDoesNotRingAgainAsOlderMissesExpire() throws Exception {
        app.add("vip",NUMBER,"One",() -> {});
        drain();
        app.selectMode(Policy.Mode.MEETING);
        // Starting on the sixth call, each attempt has exactly four earlier
        // misses inside 15 minutes. Even a fixed cooldown from call 5 fails here.
        for (int i=1; i<=11; i++) {
            if (i>1) shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(185));
            screen(++next, NUMBER, true);
            state(CALL_STATE_RINGING);
            assertEquals("VIP attempt " + i, i==5, app.sound.playing());
            state(CALL_STATE_IDLE);
        }
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMinutes(15));
        for (int i=1; i<=5; i++) meetingCall(NUMBER,i==5);
    }

    @Test public void meetingResetAndSuppressionArePerVip() throws Exception {
        String other = "+12025550128";
        app.add("vip",NUMBER,"One",() -> {});
        app.add("vip",other,"Two",() -> {});
        drain();
        app.selectMode(Policy.Mode.MEETING);
        for (int i=1; i<=5; i++) meetingCall(NUMBER,i==5);
        for (int i=1; i<=5; i++) meetingCall(other,i==5);
        screen(++next,NUMBER,true);
        state(CALL_STATE_RINGING);
        assertFalse(app.sound.playing());
        state(CALL_STATE_OFFHOOK);
        state(CALL_STATE_IDLE);
        for (int i=1; i<=5; i++) meetingCall(NUMBER,i==5);
        // Keep only the second VIP’s sequence going across two shorter gaps.
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMinutes(10));
        meetingCall(other,false);
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMinutes(6));
        for (int i=1; i<=5; i++) {
            meetingCall(other,false);
            meetingCall(NUMBER,i==5);
        }
    }

    @Test public void meetingHonorsDoNotDisturbAndProtectionSwitch() throws Exception {
        app.add("vip",NUMBER,"One",() -> {});
        drain();
        app.selectMode(Policy.Mode.MEETING);
        for (int i=1; i<5; i++) meetingCall(NUMBER,false);
        app.notifications().setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_NONE);
        meetingCall(NUMBER,false);
        app.notifications().setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_ALL);
        meetingCall(NUMBER,false);
        app.disableProtection();
        screen(++next,NUMBER,false);
        assertEquals(0,app.today());
    }

    @Test public void switchingIntoMeetingCancelsPriorVipSound() throws Exception {
        app.add("vip",NUMBER,"One",() -> {});
        drain();
        ring();
        assertTrue(app.sound.playing());
        app.selectMode(Policy.Mode.MEETING);
        assertFalse(app.sound.playing());
        state(CALL_STATE_IDLE);
        meetingCall(NUMBER,false);
        app.selectMode(Policy.Mode.STUDY);
        ring();
        assertTrue(app.sound.playing());
    }

    private void beforeFifth() throws Exception {
        app.add("vip",NUMBER,"One",() -> {});
        drain();
        app.selectMode(Policy.Mode.MEETING);
        for (int i=0; i<4; i++) meetingCall(NUMBER,false);
    }

    @Test public void delayedFifthAtThreeAndAHalfSecondsStillRingsOnlyOnce() throws Exception {
        beforeFifth();
        screen(++next,NUMBER,true);
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(3500));
        state(CALL_STATE_RINGING);
        assertTrue(app.sound.playing());
        state(CALL_STATE_IDLE);
        meetingCall(NUMBER,false);
        assertEquals(1,app.today());
    }

    @Test public void terminalSignalsPreventReusingVipForUnrelatedRing() throws Exception {
        beforeFifth();
        for (String terminal : new String[]{EXTRA_STATE_IDLE,EXTRA_STATE_OFFHOOK}) {
            screen(++next,NUMBER,true);
            app.sendBroadcast(new Intent(ACTION_PHONE_STATE_CHANGED).putExtra(EXTRA_STATE,terminal));
            drain();
            state(CALL_STATE_RINGING);
            assertFalse(app.sound.playing());
            state(CALL_STATE_IDLE);
        }
        meetingCall(NUMBER,true);
    }

    @Test public void outgoingOrCompetingScreenDiscardsPendingVip() throws Exception {
        beforeFifth();
        screen(++next,NUMBER,true);
        Call.Details outgoing = Shadow.newInstanceOf(Call.Details.class);
        ReflectionHelpers.setField(outgoing,"mCallDirection",Call.Details.DIRECTION_OUTGOING);
        screens.onScreenCall(outgoing);
        state(CALL_STATE_RINGING);
        assertFalse(app.sound.playing());
        state(CALL_STATE_IDLE);
        screen(++next,NUMBER,true);
        screen(++next,"+12025550188",true);
        state(CALL_STATE_RINGING);
        assertFalse(app.sound.playing());
        state(CALL_STATE_IDLE);
        meetingCall(NUMBER,true);
    }

    @Test public void restoringVolumeDoesNotReplayFifthOrForgetWhyItFailed() throws Exception {
        beforeFifth();
        AudioManager audio = app.getSystemService(AudioManager.class);
        audio.setStreamVolume(AudioManager.STREAM_MUSIC,0,0);
        meetingCall(NUMBER,false);
        audio.setStreamVolume(AudioManager.STREAM_MUSIC,6,0);
        meetingCall(NUMBER,false);
        assertTrue(app.blockedMessage().contains(app.text(R.string.muted_media)));
        assertFalse(app.blockedMessage().contains(NUMBER));
        assertEquals(app.blockedMessage(),new Readiness(app).warning());
        app.clearBlocked();
        assertNull(app.blockedMessage());
    }

    @Test public void failedStorageDoesNotSilenceAndRetryPreservesHistory() throws Exception {
        beforeFifth();
        ((LocalApp)app).unavailable = true;
        app.retryStorage();
        drainWorker();
        assertFalse(app.storageAvailable());
        assertEquals(R.string.check,ProtectionWidget.status(app));
        respond(++next,NUMBER,false);
        assertEquals(app.text(R.string.storage_issue),new Readiness(app).warning());
        ((LocalApp)app).unavailable = false;
        app.retryStorage();
        drain();
        assertTrue(app.storageAvailable());
        meetingCall(NUMBER,true);
    }

    @Test public void failedHistoryWriteCanBeRetriedWithoutDeletingMisses() throws Exception {
        beforeFifth();
        java.nio.file.Path temp = app.getNoBackupFilesDir().toPath().resolve("repeat-calls.tmp");
        java.nio.file.Files.createDirectory(temp);
        app.retryStorage();
        drainWorker();
        assertFalse(app.storageAvailable());
        respond(++next,NUMBER,false);
        java.nio.file.Files.deleteIfExists(temp);
        app.retryStorage();
        drain();
        meetingCall(NUMBER,true);
    }

    @Test public void dndChangeUpdatesOngoingWarning() throws Exception {
        beforeFifth();
        app.notifications().setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_PRIORITY);
        app.sendBroadcast(new Intent(NotificationManager.ACTION_INTERRUPTION_FILTER_CHANGED));
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(1));
        Notification notice = shadowOf(app.notifications()).getNotification(408);
        assertEquals(app.text(R.string.dnd),notice.extras.getCharSequence(Notification.EXTRA_TEXT));
    }

    @Test public void missingMonitorCannotSilenceEvenWithSavedSwitch() throws Exception {
        beforeFifth();
        control.destroy();
        control = null;
        assertTrue(app.enabled());
        assertEquals(R.string.inactive,ProtectionWidget.status(app));
        screen(++next,NUMBER,false);
        assertFalse(app.sound.playing());
    }

    @Test public void packageUpdateOnlyRestoresAnEnabledMonitor() {
        RestoreProtection receiver = new RestoreProtection();
        Intent event = new Intent(Intent.ACTION_MY_PACKAGE_REPLACED);
        app.prefs.edit().putBoolean("enabled",false).apply();
        receiver.onReceive(app,event);
        assertNull(shadowOf(app).getNextStartedService());
        app.prefs.edit().putBoolean("enabled",true).apply();
        receiver.onReceive(app,event);
        assertEquals(ProtectionService.class.getName(),shadowOf(app).getNextStartedService().getComponent().getClassName());
    }

    @Test public void listeningCheckRequiresSameVolumeRouteToneAndFreshResult() {
        monitor.scheduleProbe();
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(10));
        app.prefs.edit().putBoolean("probeHeard",true).apply();
        assertTrue(new Readiness(app).heard());
        AudioManager audio = app.getSystemService(AudioManager.class);
        audio.setStreamVolume(AudioManager.STREAM_MUSIC,4,0);
        assertFalse(new Readiness(app).heard());
        audio.setStreamVolume(AudioManager.STREAM_MUSIC,6,0);
        String route = app.prefs.getString("probeRoute","");
        String tone = app.prefs.getString("probeTone","");
        app.prefs.edit().putString("probeRoute","changed").apply();
        assertFalse(new Readiness(app).heard());
        app.prefs.edit().putString("probeRoute",route).putString("probeTone","changed").apply();
        assertFalse(new Readiness(app).heard());
        app.prefs.edit().putString("probeTone",tone).putLong("probeTime",System.currentTimeMillis()-86400000L).apply();
        assertFalse(new Readiness(app).heard());
    }

    @Test public void partialCoverageAndDndSurfaceWithoutChangingSettings() throws Exception {
        beforeFifth();
        shadowOf(app).denyPermissions(android.Manifest.permission.READ_CONTACTS);
        assertEquals(app.text(R.string.skips_saved),new Readiness(app).warning());
        shadowOf(app).grantPermissions(android.Manifest.permission.READ_CONTACTS);
        assertTrue(new Readiness(app).contacts);
        app.notifications().setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_PRIORITY);
        assertEquals(app.text(R.string.dnd),new Readiness(app).warning());
        meetingCall(NUMBER,false);
        assertTrue(app.blockedMessage().contains(app.text(R.string.dnd)));
        assertEquals(NotificationManager.INTERRUPTION_FILTER_PRIORITY,app.notifications().getCurrentInterruptionFilter());
    }
}
