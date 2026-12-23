# Emergency-Call-Assistant
Have you ever experienced a situation in which your phone is silent while sleeping and your phone gets blowed by calls which were actually important and you couldn't attend them . This becomes really risky when the call is something important . In order to prevent the situation from coming I'm building this app

## Android test build 0.8

[Get the Android 10+ test APK](testing/CallAssistant-0.8-test.apk) · [Test on a phone](TESTING.md) · [Rules and private storage](backend/README.md)

**Keep your regular Phone app.** Call Assistant uses Android's separate **Caller ID & spam** role to notice incoming calls while the dashboard is closed. Your usual Phone app makes and answers calls. Android allows a single screening app, so choosing Call Assistant can replace a spam filter. Call Assistant allows calls through.

**If you installed v0.3 or another dialer build**, restore your usual Phone app in Settings → Apps → Default apps → Phone app before updating. Launch v0.8 to review access and switch protection on again.

### Make it yours

Tap the **palette** at the top right of the dashboard, or scroll down to **Appearance**. Tap a scene to apply it instantly. The check mark shows the selected design. The illustrations and preference are stored on the phone. No download, login or extra permissions are required.

<img src="testing/themes.png" width="238" alt="Appearance gallery with six original scenes"> <img src="testing/dashboard.png" width="238" alt="Midnight lake dashboard"> <img src="testing/sunset-dark.png" width="238" alt="Sunset lighthouse with dark controls">

Choose Midnight, Evergreen, Sunset, Blossom, Ocean or Graphite. **System** follows the phone’s day and night settings. **Light** and **Dark** override the display for this app. The scene changes the dashboard, accents, setup illustration and widget colors. It leaves call settings and the selected tone intact.

Tap the illustrated card to open **Background**. Its switch controls protection. **Bedtime check** highlights problems such as muted audio or battery restrictions. The four mode buttons and the alert settings below them show which rules apply.

### Choose your language

Tap the globe during setup or on the dashboard. The **Language** button is also available below the theme gallery. Select **Phone language** to follow Android, or choose one of the seven languages below. The app uses English as its fallback. Language changes stay on the phone and leave your call rules and selected sound in place.

English · తెలుగు (Telugu) · தமிழ் (Tamil) · हिन्दी (Hindi) · ಕನ್ನಡ (Kannada) · മലയാളം (Malayalam) · मराठी (Marathi)

<img src="testing/dashboard-te.png" width="238" alt="Dashboard in Telugu"> <img src="testing/dashboard-ta.png" width="238" alt="Dark dashboard in Tamil"> <img src="testing/dashboard-hi.png" width="238" alt="Dashboard in Hindi">

The translations are included in the APK. Android 13 and later also offer a per-app language setting. Android 10–12 remember the selection in the app. Android controls permission prompts and system settings, which may appear in the phone’s language.

### First launch

Android opens the phone, notification and optional Contacts prompts automatically. Once required access is granted, setup moves on. Use **Back** or **Next** to revisit a step. After you confirm the sound, Android opens its caller ID chooser. Selecting Call Assistant takes you to the dashboard.

Upgrading from v0.4 through v0.7 keeps your completed steps. Open **Privacy & data → Review permissions** to revisit the [four-step setup](testing/setup-navigation.png). A declined permission stays declined until you choose to retry.

### Before you sleep

<img src="testing/dashboard.png" width="290" alt="Protection dashboard in light mode"> <img src="testing/bedtime.png" width="290" alt="Bedtime check in dark mode with an unconfirmed audio output">

Open **Bedtime check** to review the monitor, schedule, volume, audio output, saved callers and battery restrictions. Tap a row to investigate. Android may only report connected devices, so listen for the test before relying on a route. By default the app follows the system light or dark setting.

Turn on **Explain the latest decision** under **Why was it quiet?** to see one recent reason without a phone number or contact name. The reason stays in memory and disappears when you stop protection, disable explanations, clear history, restart the process or open it on a new day. Calls Android never sends to the app cannot be explained.

The home screen widget shows the saved protection switch. Tap its text to check the running service or its shield to open Bedtime check.

### Try the background check

1. Set a comfortable media volume and check your audio route. Allow Contacts if you want to include saved callers.
2. Turn on protection. Look for the ongoing notification. The app requests a restart after reboot only if you left protection on.
3. Go to **Background → Start 10-second check** and press Home. Listen for your chosen sound after the countdown. Return and record whether you heard it.
4. Use the [device test plan](TESTING.md) to check repeated calls while locked. Android can limit background work, screen out calls or mute audio. Use a spare phone and do not depend on this experimental build for urgent calls.

<img src="testing/first-launch.png" width="290" alt="First launch and permission choices"> <img src="testing/background.png" width="290" alt="Monitor status and background sound check">

### When it rings

In silent mode, the third and fourth eligible calls from the same number within 15 minutes get up to ten seconds of sound. From the fifth call the sound continues while ringing, until silenced or stopped by the safety timeout. Eligible misses before switching to silent still count. An observed answer clears that caller’s earlier misses, even if the current mode filters the call. Android can report a declined call as unanswered.

Choose Always on, Sleep, Study or Meeting. In **Ring rules**, select which nights Sleep starts. A Friday evening schedule can continue into Saturday morning. Under **Emergency contacts**, set a caller’s brief and full thresholds, make them a VIP or exclude them. Adding a rule replaces their previous rule.

During a live alert, **Silence** stops this sound. **Mute 30 min** also pauses extra alerts for that caller. Undo temporary mutes in Emergency contacts. Mutes end early if you stop protection, clear history or Android ends the app process.

Preview 12 built-in sounds or import up to ten seconds of a local audio file. Audio uses media volume and respects Do Not Disturb. Settings and history stay on the device. There is no internet or call-log permission.

### Build verification

The signed test APK uses Android SDK platform 36, Build Tools 35 and ECJ. It has the same test certificate as v0.7. Local Gradle builds use their own debug keys.

SHA-256 for v0.8 is `3ffcbc1bdded74a0facdae6924bd3847b6f5a8b277920adc99cb45281623eab4`.

Four Java suites and 205 Robolectric test runs passed. Background and initial permission tests cover simulated Android 10, 13, 14, 15 and 16. Language and appearance tests cover simulated Android 10, 13 and 16. Other UI tests cover simulated Android 14 through 16. Carrier delivery, audible output, widget behavior on real launchers and overnight reliability still need physical testing.
