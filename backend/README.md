# Repeat-call backend for Android

The Java engine runs on the phone, including offline. It needs no account, server, contacts upload or call log. This first version implements the decisions only. Android call handling, persistence and playback still need implementation and device testing.

## Rules

For one eligible number, count previous missed calls that started within the last 15 minutes and add the incoming call immediately. An attempt exactly 15 minutes old expires. Other callers have independent histories.

| Incoming attempt | Extra sound when silent |
| --- | --- |
| 1 or 2 | None |
| 3 or 4 | Up to five seconds |
| 5 and later | Until ringing ends or the user silences the alert |

For example, missed calls at 01:00 and 01:02 trigger a short alert when the same number calls at 01:04. If calls continue unanswered at 01:06 and 01:08, the 01:08 call gets the full alert. Answering or deliberately declining resets that number. Only confirmed misses advance the count.

The window, fourth-call behavior and reset rules are proposed defaults. The constructor accepts a different window in milliseconds. A rolling window can drop below a threshold again.

## Android integration plan

1. Target Android 10+ and prototype [InCallService](https://developer.android.com/reference/android/telecom/InCallService) with the user-selected default dialer role. This requires a complete dial pad and incoming and ongoing call UI. Explain that commitment before requesting the role. A screening service alone cannot reliably observe the end of ringing. Limit the first release to ordinary incoming cellular calls that Android Telecom exposes.
2. Serialize events on one worker. Assign a unique session ID per Telecom Call, register callbacks and inspect its current state immediately. Process the first ringing transition once. Reject withheld, blocked, unparseable and known spoofed numbers. Normalize permitted tel handles to E.164 with the SIM country. Never combine anonymous callers. Offer a trusted-only setting because repeated calls do not prove urgency or identity.
3. Call ringing(id, key, elapsedRealtime()) even in normal mode to record attempts. In normal or vibrate mode leave audio to Android. In silent mode, require explicit opt-in and a successful test alert. NONE starts nothing. SHORT schedules a stop after SHORT_MS. UNTIL_CALL_END has no five-second cutoff. Never delay the system call while making a decision.
4. Keep one audio owner and bind timers to its call ID. Stop on answer, disconnect, rejection, leaving ringing, volume-key silence, loss of authorization or service teardown. Cancel stale timers and release audio resources. Recheck ringing before starting playback. Never change global volume or ringer mode. Prototype a user-approved audible alert using appropriate Android audio attributes. Normal ringtone audio may itself be muted. Respect Do Not Disturb, zero volume and routing restrictions. Do not use an alarm stream to bypass user policy. If sound is unavailable, show a visible warning and keep normal calling functional.
5. On answer call finish with ANSWERED. For an unanswered disconnect map Telecom DisconnectCause.MISSED to MISSED and REJECTED to DECLINED. Use UNKNOWN for ambiguous outcomes. Remove callbacks and ignore late events. Never count individual ring pulses.

## Storage and recovery

The prototype keeps the four most recent eligible missed start times per caller in RAM. It discards history on process death. Call expire periodically while running and clear on opt-out. Do not log caller numbers.

For production, persist only missed attempts in private Room storage, excluded from backups. Use a device-keyed HMAC of the canonical number as caller key. Store caller key, boot count, start elapsed milliseconds and a unique attempt ID. In one transaction delete expired rows, insert a confirmed miss once and retain the latest four per key. Delete a caller's rows on reset. Restore valid history before processing calls and discard rows from a previous boot. Never replay audio from stored history.

## Verification

From the backend directory with a JDK installed, run

```sh
javac -d build src/app/emergency/RepeatCalls.java test/app/emergency/RepeatCallsTest.java
java -cp build app.emergency.RepeatCallsTest
```

Before release, use two real phones and ordinary test numbers. Verify locked-screen silent mode, exact duration, early hang-up, answer, manual silence, dual SIM, Bluetooth, process restart, role loss and Do Not Disturb. Check that sound settings stay unchanged. Do not promise reliable emergency notification until device behavior is established.
