# Repeat-call backend for Android

The Java engine runs on the phone, including offline. It needs no account, server, contacts upload or call log. The backend implements alert decisions and local history. The Android app still needs to connect live calls and audio, and run on-device tests.

## Rules

For one eligible number, count previous missed calls that started within the last 15 minutes and add the incoming call immediately. An attempt exactly 15 minutes old expires. Other callers have independent histories.

| Incoming attempt | Extra sound when silent |
| --- | --- |
| 1 or 2 | None |
| 3 or 4 | Up to five seconds |
| 5 and later | Until ringing ends or the user silences the alert |

For example, missed calls at 01:00 and 01:02 trigger a short alert when the same number calls at 01:04. If calls continue unanswered at 01:06 and 01:08, the 01:08 call gets the full alert. Answering or deliberately declining resets that number. Only confirmed misses advance the count.

The app uses a rolling 15-minute window per caller. Each missed call expires independently. For example, after misses at 10:00 and 10:05, a third call at 10:14:59 qualifies for a short alert. If that third call arrives at 10:15:00 instead, only the 10:05 miss counts and the phone stays silent.

## Android integration plan

1. Target Android 10+ and prototype [InCallService](https://developer.android.com/reference/android/telecom/InCallService) with the user-selected default dialer role. This requires a complete dial pad and incoming and ongoing call UI. Explain that commitment before requesting the role. A screening service alone cannot reliably observe the end of ringing. Limit the first release to ordinary incoming cellular calls that Android Telecom exposes.
2. Serialize events on one worker. Assign a unique session ID per Telecom Call, register callbacks and inspect its current state immediately. Process the first ringing transition once. Reject withheld, blocked, unparseable and known spoofed numbers. Normalize permitted tel handles to E.164 with the SIM country. Never combine anonymous callers. Offer a trusted-only setting because repeated calls do not prove urgency or identity.
3. Call `AndroidCallHistory.ringing(id, canonicalNumber)` even in normal mode to record attempts. In normal or vibrate mode leave audio to Android. In silent mode, require explicit opt-in and a successful test alert. NONE starts nothing. SHORT schedules a stop after SHORT_MS. UNTIL_CALL_END has no five-second cutoff. Never delay the system call while making a decision.
4. Keep one audio owner and bind timers to its call ID. Stop on answer, disconnect, rejection, leaving ringing, volume-key silence, loss of authorization or service teardown. Cancel stale timers and release audio resources. Recheck ringing before starting playback. Never change global volume or ringer mode. Prototype a user-approved audible alert using appropriate Android audio attributes. Normal ringtone audio may itself be muted. Respect Do Not Disturb, zero volume and routing restrictions. Do not use an alarm stream to bypass user policy. If sound is unavailable, show a visible warning and keep normal calling functional.
5. On answer call finish with ANSWERED. For an unanswered disconnect map Telecom DisconnectCause.MISSED to MISSED and REJECTED to DECLINED. Use UNKNOWN for ambiguous outcomes. Remove callbacks and ignore late events. Never count individual ring pulses.

## Private storage and midnight reset

The app remembers at most four missed call times for each of 128 caller identifiers. A fifth miss replaces the oldest timestamp. If a new caller takes the last available slot, the next new caller displaces the least recently updated record. The file is at most 8,344 bytes, plus a temporary copy during replacement and filesystem overhead.

The Android adapter uses a key in Android Keystore to generate HMAC-SHA256 identifiers. Only those identifiers, elapsed times, and file metadata go into the private no-backup directory. Active calls stay in memory. No network, public storage or system call log access is required. Never log phone numbers.

At local midnight all counters start over, even within the rolling window. Two misses before midnight followed by a call at 00:01 produce no extra alert. Calls already ringing are left to the audio owner and their later disconnects cannot seed the new day. A change to a different calendar date in either direction resets history.

While the adapter is open it listens for Android date, time and timezone changes. Android may delay broadcasts or stop the process. The backend checks the date on every open and call event, so yesterday's history is discarded before use even if physical deletion is delayed. Same-day restarts retain unexpired misses. Reboot, detected corruption and opt-out clear the counters. Only the app's repeat-call file is affected.

Include both `src` and `android` as Java source roots. Create one `AndroidCallHistory` on a dedicated HandlerThread and keep all operations on that worker. Use `finish(id, outcome)` for terminal events. Call `clear()` on opt-out and `close()` before stopping the worker. Surface storage errors without blocking Android call handling. The Android adapter has been compiled against API 29 but has not run on a device.

## Verification

From the backend directory with a JDK installed, run

```sh
mkdir -p build
javac -d build src/app/emergency/*.java test/app/emergency/*.java
java -cp build app.emergency.RepeatCallsTest
java -cp build app.emergency.DailyCallsTest
```

Before release, use two real phones and ordinary test numbers. Verify locked-screen silent mode, exact duration, early hang-up, answer, manual silence, dual SIM, Bluetooth, process restart, role loss and Do Not Disturb. Check that sound settings stay unchanged. Do not promise reliable emergency notification until device behavior is established.
