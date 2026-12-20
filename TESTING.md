# Android test build

**Use a spare Android 10+ phone with a second phone for ordinary test calls.** This prototype takes over the default Phone role, including calls when protection is off. Keep your usual phone available. Do not rely on this build for urgent calls. Never use emergency numbers for testing.

## Build and setup

Use JDK 17 and Android SDK 35. Open this repository in Android Studio or run `./gradlew :app:assembleDebug`. The generated debug APK is under `app/build/outputs/apk/debug/`. The [backend tests](backend/README.md) run independently. Run `./gradlew :app:testDebugUnitTest` for the Robolectric screens.

1. Open **Set up**. Read the role warning. Allow call notifications and phone access. Enable full-screen notifications for locked-screen testing. Select the assistant as the default Phone app on the test device.
2. Allow SIM detection if you use different regional SIMs. Use international numbers for manually added VIPs and spam entries. Contact lookup is optional and only needed to distinguish saved numbers from unsaved numbers.
3. Check the media route and volume. Run **Test emergency ring**. Confirm only if you heard it, then enable protection on the home screen. The test uses the same audio path as live alerts but does not prove Telecom delivery.
4. Set the phone to silent and check the dashboard. Keep Do Not Disturb off for the baseline test. If the device links silent mode to Do Not Disturb, extra audio may be unavailable.
5. When finished, restore your original Phone app under Android Settings → Apps → Default apps → Phone app. Turning off protection or clearing local data alone does not restore that role.

## Sound selection in version 0.2

Open **Alert sound** on the home screen. Check your media volume and headphones before previewing. Tap **Play** beside any of the 12 built-in sounds, or tap **Choose audio file** and pick a local audio document. Confirm playback. Select **Use sound** if the preview is clear. **Stop** closes the preview without saving. The test button works before enabling protection.

The imported clip starts at the beginning of the file. The app keeps up to 10 seconds as private mono audio on the phone (up to 320,000 bytes), without retaining access to the original. It repeats shorter clips. Selecting a built-in tone, replacing the clip or resetting all data removes the previous custom audio. Clearing repeat-call history leaves the selected sound in place.

## Hardware checks still required

| Scenario | Expected observation |
| --- | --- |
| Built-in and imported sounds | Check each preview, stop, select, reopen, change volume and play again. Try MP3, AAC and 16-bit WAV. Actual codec support varies by device |
| Short and long audio | A two-second clip loops, a long song plays its opening ten seconds. Full alerts repeat the selected clip. Check playback after moving the original |
| Cancel, silence or unreadable file | Cancelling or failing import keeps the previous choice. Stop, decline and answer should release audio immediately |
| Five unanswered calls within 15 minutes | No extra alert on 1–2, ten seconds on 3–4, continued sound on 5 until silenced or the call ends |
| Answer, decline, disconnect or silence during an alert | Sound stops immediately. Answer and decline clear the caller count |
| Sleep schedule through midnight | Only the selected hours qualify. With midnight protection enabled, only still-valid misses carry over. Daily total resets |
| Study or Meeting | Study admits only VIPs. Meeting adds two to both ordinary thresholds |
| VIP and spam lists | VIP rings on first eligible call. Moving the number to exclusions prevents extra sound |
| Denied contacts permission with unsaved disabled | Only VIPs qualify |
| Calls alternating between two SIMs | Same normalized caller shares a single count. Check SIM selection for outgoing calls |
| Normal, vibrate, media muted, Do Not Disturb | No extra sound. Device volume and mode remain unchanged |
| Lock screen, Bluetooth, headphones, battery saver, app restart | Verify notification visibility, route, audibility, counters, stop controls and disconnect cleanup |
| Dialing and incoming calls | Check answer, decline, end, mute, keypad, hold where supported, return from notification, call waiting, and phone role changes |

The app supports basic ordinary voice calling. Carrier services, conference and video features, missed-call notifications and emergency-call handoff have not been certified. The Android system and carrier may suppress, reroute or classify calls differently. Verify every intended device before relying on the feature.
