# Android test build

**Use a spare Android 10+ phone with a second phone for ordinary test calls.** This prototype takes over the default Phone role, including calls when protection is off. Keep your usual phone available. Do not rely on this build for urgent calls. Never use emergency numbers for testing.

## Build and setup

Use JDK 17 and Android SDK 35. Open this repository in Android Studio or run `./gradlew :app:assembleDebug`. The generated debug APK is under `app/build/outputs/apk/debug/`. The [backend tests](backend/README.md) run independently. Run `./gradlew :app:testDebugUnitTest` for the Robolectric screens.

## First launch in version 0.3

[Preview the opening screen](testing/first-launch.png)

1. Open Call Assistant. The loading screen checks local data and permissions before showing any dashboard controls. Tap **Review all permissions** to include optional SIM and contact checks or **Required permissions only** to skip both. Android shows only missing runtime permissions. Allow phone calls and incoming call notifications. Android 13 and newer can show a notification permission prompt.
2. On Android 14 and newer, review full-screen access if needed or choose **Use notifications only**. If you skip it, you may need to tap a notification to answer.
3. Check headphones and media volume. Tap **Play test sound** and confirm only if you heard it. This test does not confirm live call delivery.
4. Read the Phone role notice. To proceed on the test device, tap **Choose default Phone app** and select Call Assistant in Android. Cancel or exit to leave the current default unchanged. The dashboard stays closed until required access and the sound check are complete.
5. Turn protection on from the dashboard. Set the phone to silent and keep Do Not Disturb off for the baseline test. If silent mode also activates Do Not Disturb on your phone, Android may suppress the extra alert.
6. Restore your original dialer after testing using **Privacy & data → Change default Phone app** or Android Settings → Apps → Default apps → Phone app. Turning off protection alone leaves Call Assistant in charge of ordinary calls.

Completed steps are skipped on later launches. Missing required access returns you to the relevant check. In **Privacy & data**, use Android app settings and the optional switches to change your choices. Emergency call handling and carrier features have not been validated.

## Sound selection

Open **Alert sound** on the home screen. Check your media volume and headphones before previewing. Tap **Play** beside any of the 12 built-in sounds, or tap **Choose audio file** and pick a local audio document. Confirm playback. Select **Use sound** if the preview is clear. **Stop** closes the preview without saving. The test button works before enabling protection.

The imported clip starts at the beginning of the file. The app keeps up to 10 seconds as private mono audio on the phone (up to 320,000 bytes), without retaining access to the original. It repeats shorter clips. Selecting a built-in tone, replacing the clip or resetting all data removes the previous custom audio. Clearing repeat-call history leaves the selected sound in place.

## Hardware checks still required

| Scenario | Expected observation |
| --- | --- |
| First launch, denial and re-entry | Reject required permissions, return from Android settings, skip optional checks, cancel the default Phone choice and retry. No dashboard until all required checks pass. Verify reopening skips completed steps. |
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
