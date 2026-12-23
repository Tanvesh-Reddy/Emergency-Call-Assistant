# Test the Android companion

Use the [v0.11 test APK](testing/CallAssistant-0.11-test.apk) on a spare Android 10+ phone with cellular calling and a second phone for ordinary test calls. Never call emergency numbers to test this app. Do not depend on this build for urgent calls.

**Upgrading from a dialer build such as v0.3?** First go to Android Settings → Apps → Default apps → Phone app and select your usual Phone app. After updating, reopen Call Assistant and opt in to background protection. Versions up to v0.3 used the old dialer design. Upgrading from v0.4 through v0.10 preserves completed steps.

## First launch

1. Open the app. Android shows the missing permission prompts automatically. Allow phone state and, on Android 13+, notifications. Contacts is optional. Android may skip saved callers without it, even VIPs. Required grants advance you to the next step automatically.
2. Under **Background access**, tap **Next** to use the current settings. If restricted, tap **Review app battery settings**, choose Battery and allow background activity. Allowing extra battery use may shorten battery life. Return to the app. It advances when Android reports that the restriction was lifted or battery optimization was disabled. If your device does not report the change, tap **Next**.
3. Set media volume to a comfortable level. Check your headphones or Bluetooth route and turn off Do Not Disturb for this test. Tap **Play test sound** and confirm only if audible.
4. Android opens the **Caller ID & spam** chooser after confirmation. Selecting Call Assistant opens the dashboard. This may replace a spam filter. Your regular Phone app still handles calls. If you cancel, tap **Choose again** when ready.
5. Enable **Protection**. Confirm the notification appears and **Background** shows **Monitor running**. Choose **Always on**, leave the thresholds at 3 and 5, and put the phone in silent mode. If silent mode also turns on Do Not Disturb, extra audio may be unavailable.

Use **Back** to revisit a step. **Next** continues through completed steps without asking for access again. If you deny required access, use **Try again** or open app settings if Android suppresses the prompt. The app checks the result on return. To review setup after finishing, go to **Privacy & data → Review permissions**. For a fresh-install test, use a spare phone without a previous version installed.

[First screen](testing/first-launch.png) · [Back and Next](testing/setup-navigation.png) · [Background controls](testing/background.png)

## Check background operation

1. Open **Background → Start 10-second check**, then press Home within ten seconds. Keep the screen awake for this first check. The selected sound should start after the countdown and play for up to ten seconds. Open Background to read the result and tap **Yes** or **No**. If you tap No, check for a warning in Bedtime check, then repeat the test. A playback start cannot confirm what you heard. This check leaves repeat counts untouched.
2. With the screen locked, make five ordinary calls from one visible number within 15 minutes. Use a number outside the VIP and spam lists. Let each call return to idle before redialing. Allow calls 3, 4 and 5 to ring beyond ten seconds if your carrier permits. The first two should produce no additional sound. Calls 3 and 4 should sound for up to ten seconds. Call 5 should continue while ringing. Answer it in your usual Phone app. The next call should start a new count.
3. Repeat after swiping the dashboard out of Recents, after a long idle period on battery and after rebooting and unlocking. Verify the notification and **Monitor running** each time. After reboot, counts start fresh. If monitoring stops, open **Background → Start protection** and check your battery settings. Force stop prevents monitoring.
4. Use **Silence** on the notification during a live alert. The Phone app should keep showing the call. **Turn off** should end monitoring and clear repeat history. Reboot with protection off and verify it stays off. To restore a previous spam filter, open **Privacy & data → Manage default apps** and change the caller ID app.

## Critical reliability checks

These are acceptance checks for v0.11. The automated tests use simulated Android events, a test key and local files. Physical carrier delivery, hardware keys, sound routing, overnight survival and launcher updates remain unverified. Use ordinary test numbers with consent. Record the Android version, model, mode, settings and outcome without sharing phone numbers.

| Risk | What to test | Expected behavior and limits |
| --- | --- | --- |
| R001 · Late ringing | In simulation, delay ringing on VIP call 5 by 3.5 seconds. Separately delay a pending ring to 4 seconds. | The first starts audio. The second expires. Longer delays can still lose a call. |
| R002 · Repeated alerts | Follow the 11-call sequence below. | Only call 5 sounds. An answer or 15 quiet minutes resets that VIP. |
| R003 · Muted alert | Mute media for call 5. Restore it for call 6. | Both stay quiet. Bedtime check retains a dismissible playback warning without a caller name. |
| R004 · Missing service | End the monitor in simulation with the saved switch on. Open the app and refresh the widget. Test updating the APK with protection on and off. | An absent monitor shows inactive after refresh. Tap Start to recover. Boot and update restoration require prior opt-in and access. A forced stop may require opening the app. |
| R005 · Saved callers | Compare a saved VIP and an unsaved number with Contacts allowed and denied. | Missing access shows a warning. Android can skip saved callers entirely. |
| R006 · Process loss | In a development build, interrupt the process immediately before and after the screening response. | An absent monitor cannot request silence. A process lost after the response cannot undo the silence or guarantee the VIP sound. |
| R007 · Audio route | At low volume, try speaker, Bluetooth, wired and USB audio. Repeat the listening test on each. | Check the output label. A different reported category, media volume, tone or a result at least 24 hours old requires fresh confirmation. Two devices of the same type can appear identical. |
| R008 · Overnight | Lock an unplugged test phone overnight. Compare battery saver, normal and restricted settings. | Review battery warnings, monitor notification and actual test calls in the morning. Android can still stop the service. |
| R009 · Scheduled quiet hours | Schedule Do Not Disturb across the fifth call and check the notification before and after. | A reported filter blocks extra audio. The app leaves Android settings unchanged. |
| R010 · Unscreened calls | In a controlled setting, compare calls Android skips with the ringer on and silent. | Android handles these calls. Use system silent as a backup in a meeting. |
| R011 · Wrong caller | Abandon a VIP call and immediately try another number. Test call waiting and dual SIM. | Observed terminal signals, outgoing calls and competing screens cancel a pending match. If Android omits the boundary and the second screening, the identity may still be wrong. |
| R012 · Local storage | In simulation, fail the key lookup and history write separately after four misses. Restore access and retry. | Known failures pause Meeting silencing. Retry preserves the four misses and VIP rule. A permanent key loss can require recreating rules. A new fault after screening can still lose the alert. |

## Meeting mode in v0.11

1. Grant Contacts, enable protection and select **Meeting**. Clear call history, add one VIP and confirm the [fixed rule](testing/meeting-rules.png). Check media volume and leave Do Not Disturb off.
2. Have that VIP call seven times in 15 minutes. Let each call end unanswered before the next. Check that only call 5 plays the selected sound, including past ten seconds while still ringing. Confirm that calls remain visible and answerable.
3. Repeat with normal, vibrate and silent ringer settings, clearing history each time. Check the ringer setting remains unchanged. Answer midway and verify the count restarts. Test with a gap of 15 minutes and with two VIP numbers alternating.
4. Try a non-VIP, then a custom rule set to 2 and 3. All screened calls should stay silent. Test with no VIPs. Verify Do Not Disturb, a temporary mute or zero media volume suppresses the exception. Check that leaving Meeting restores ordinary behavior for the next call.
5. Android can skip calls, including saved callers without Contacts permission. Keep the phone on silent as a backup and check the monitor notification. Confirm that stopping protection stops screening-based silencing.

### Check that the fifth call rings only once

1. Start fresh with a VIP test number. Make unanswered calls every 3 minutes and 5 seconds, measured between call starts. Call 5 should trigger the alert. Call 6 starts at 15 minutes and 25 seconds, after call 1 has expired. Calls 6 through 11 should all stay quiet even though call 11 starts more than 15 minutes after call 5.
2. Wait at least 15 minutes from the last call start. Make five more calls within 15 minutes. Only the fifth should alert. Answer it and repeat without waiting. The answer should start a new count.
3. Try alternating two VIPs. Each can trigger its own fifth-call alert. Answering one does not reset the other. Keep protection running throughout, since stopping it clears all local history.

## Appearance in v0.8

1. Note the current protection switch, mode, ring thresholds and sound. Open **Appearance** with the palette icon at the top right. Tap each [scene](testing/themes.png) and return to the dashboard to compare it. The check mark should move to your choice.
2. With the phone in dark mode choose **Light**, then **System**. Repeat with the phone in light mode and choose **Dark**. The selected display mode should affect only this app. Check that rotating and reopening the app preserves both choices.
3. Verify that the mode, sound, thresholds and protection switch are unchanged. Tap the illustrated card away from the switch to check **Background**. Check the home screen widget colors on the device launcher.
4. Increase the Android font size. Try the dashboard and gallery on a narrow screen in Tamil or Telugu. Check that the controls wrap into fewer columns, remain readable and can still be tapped.

## Language checks

1. After the Android permission dialog closes, tap the globe during setup or on the dashboard. Pick Telugu, Tamil, Hindi, Kannada, Malayalam or Marathi. Tap the same globe to change back.
2. Close and reopen the app. Check that the language, protection switch, thresholds and selected tone stay as you left them. Compare a saved background test result before and after switching. Confirm your own contact nicknames have stayed as entered.
3. Check notifications, widget text and the weekday picker. Try dark mode and a larger system font. Check for clipping or missing characters, especially for long labels. Android controls the language of its own dialogs.
4. Choose **Phone language** to remove the override. On Android 13+, also change the app language through Android settings and reopen the app. Test with an unsupported phone language and no other supported language selected to check the English fallback.
5. Have fluent speakers check the wording before release, particularly permission explanations, call filtering and warnings. Omit personal information from screenshots.

## Protection and caller rules

Start each independent test with **Privacy & data → Clear call history**. Restore Always on, the default thresholds and silent mode between scenarios. Use regular calls from known test phones.

| Test | What to look for |
| --- | --- |
| [Bedtime check](testing/bedtime.png) | Mute media, restore it, then connect headphones. Tap **Check again** after each change. Check the route and listen at a safe volume. Some devices report only connected outputs. |
| Optional explanations | Enable **Explain the latest decision**. Miss one call. Look for a reason without caller details. Turn the feature off and back on. The reason should be gone. |
| Temporary mute | On an active alert, choose **Mute 30 min**. The same phone should still be able to call. Verify another eligible caller can still trigger audio. Test **Emergency contacts → Undo all mutes**, then separately test expiry after 30 minutes. |
| Custom rules | Add a caller rule for brief on 2, full on 3. Compare with a different caller using 3 and 5. Adding the same number to spam should replace the rule. |
| Sleep days | Pick one evening and an end time after midnight. Check just before and after midnight and after the end time. The start day determines whether the overnight window runs. |
| Normal to silent | Miss two eligible calls in normal mode. Switch to silent and make a third within 15 minutes. Expect a brief extra alert. |
| Answer during Study | Miss two calls in Always on. Answer a call from the same non-VIP in Study. Return to Always on and verify the next call starts fresh. |
| Daily total | Trigger an alert, turn off protection, then turn it back on. The daily total should stay, and repeat calls should start fresh. Explicitly clearing call history should reset the total. |
| Widget and system Back | Add the Call Assistant widget. Tap the label for Background or the shield for Bedtime check. Compare the last widget update with the live service status. Test Back and the system dark theme. |

## Other checks on your phone

| Scenario | Expected behavior |
| --- | --- |
| Answer or decline | Audio stops. An observed answer resets the count. Android can report a decline as unanswered. |
| A second caller or withheld number | Separate counts by number. No extra alert for a hidden caller. Check call waiting and dual SIM separately because phone state is shared. |
| A saved contact | Test with and without Contacts access. If you disable unsaved numbers, also check **Privacy & data → Contact checks**. |
| Sleep, Study and Meeting | Sleep uses your schedule. Study allows VIPs only. Meeting silences screened calls except for the fifth call from the same VIP. Other modes allow VIPs on the first eligible call. |
| Local spam exclusion | No extra alert. The usual Phone app still receives the call. |
| Always on with normal, vibrate, media muted or Do Not Disturb | No extra live sound. System volume and mode remain unchanged. |
| Sound selection | Preview the 12 built-in sounds and a local MP3, AAC or WAV file. Confirm **Use sound**. Short clips loop. The phone stores up to ten seconds privately. Check after moving the original. |
| Nightly cleanup | Daily totals reset at midnight. Midnight protection keeps only the unexpired part of the 15-minute window. Switch it off for a strict reset. |
| Lost permissions | Revoke phone state, notifications or the screening role. Verify the app prompts to restore access before resuming. |

## Build and automated checks

Use JDK 17 and Android SDK platform 36 and Build Tools 35. Open the repository in Android Studio or run the following commands from the repository root.

```sh
./gradlew :app:assembleDebug
./gradlew :app:testDebugUnitTest
```

The local APK is under `app/build/outputs/apk/debug/`. Local debug keys may differ from the download. The [Java engine tests](backend/README.md) run independently.

Robolectric tests simulate phone state, Telecom callbacks, foreground notifications, lifecycle and playback. They use a test key in place of device Android Keystore. A simulated screen-off state cannot establish real Doze behavior, caller delivery or audible output. Android or a device vendor may stop a service or restrict audio. Record the phone model, Android version, battery setting, media route and observed behavior when reporting issues. Omit phone numbers and contact names.

The app declares a special-use foreground service for Android 14 and later. Distribution through Google Play would require a foreground service declaration and review.
