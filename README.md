# Emergency-Call-Assistant
Have you ever experienced a situation in which your phone is silent while sleeping and your phone gets blowed by calls which were actually important and you couldn't attend them . This becomes really risky when the call is something important . In order to prevent the situation from coming I'm building this app

## Android test build 0.5

[Get the Android 10+ test APK](testing/CallAssistant-0.5-test.apk) · [Test on a phone](TESTING.md) · [Rules and private storage](backend/README.md)

**Keep your regular Phone app.** Call Assistant uses Android's separate **Caller ID & spam** role to notice incoming calls while the dashboard is closed. Your usual Phone app makes and answers calls. Android allows a single screening app, so choosing Call Assistant can replace a spam filter. Call Assistant allows calls through.

**If you installed v0.3 or another dialer build**, restore your usual Phone app in Settings → Apps → Default apps → Phone app before updating. Launch v0.5 to review access and switch protection on again.

### First launch

Android opens the phone, notification and optional Contacts prompts automatically. Once required access is granted, setup moves on. Use **Back** or **Next** to revisit a step. After you confirm the sound, Android opens its caller ID chooser. Selecting Call Assistant takes you to the dashboard.

Upgrading from v0.4 keeps your completed steps. Open **Privacy & data → Review permissions** to revisit the [four-step setup](testing/setup-navigation.png). A declined permission stays declined until you choose to retry.

### Try the background check

1. Set a comfortable media volume and check your audio route. Allow Contacts if you want to include saved callers.
2. Turn on protection. Look for the ongoing notification. The app requests a restart after reboot only if you left protection on.
3. Go to **Background → Start 10-second check** and press Home. Listen for your chosen sound after the countdown. Return to see the result.
4. Use the [device test plan](TESTING.md) to check repeated calls while locked. Android can limit background work, screen out calls or mute audio. Use a spare phone and do not depend on this experimental build for urgent calls.

<img src="testing/first-launch.png" width="290" alt="First launch and permission choices"> <img src="testing/background.png" width="290" alt="Monitor status and background sound check">

### When it rings

In silent mode, the third and fourth eligible calls from the same number within 15 minutes get up to ten seconds of sound. From the fifth call the sound continues while ringing, until silenced or stopped by the safety timeout. An observed answer resets the count. Android can report a declined call as unanswered.

Choose Always on, Sleep, Study or Meeting mode. Set VIPs, exclusions, thresholds and schedules. Preview 12 built-in sounds or import up to ten seconds of a local audio file. Audio uses media volume and respects Do Not Disturb. Settings and history stay on the device. There is no internet or call-log permission.

### Build verification

The included APK was compiled from Java and Android resources with ECJ and Android SDK 35 tools, then signed with the v0.3 test key. A local Gradle build uses its own debug key. The v0.5 test APK SHA-256 is `f1798ffdd18d1fad5ea63536d7b7a34ce2c582b09476900001a1b3601f262404`.

Four Java test suites and 94 Robolectric test runs passed. Background and initial permission tests cover simulated Android 10, 13, 14 and 15. Other UI tests cover simulated Android 14 and 15. Carrier delivery, hardware audio and overnight reliability still need physical testing.
