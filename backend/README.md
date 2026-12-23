# On-device repeat-call policy

The [Android app](../app) uses the Java engine locally. See the [device test plan](../TESTING.md) for installation and hardware checks.

## Background monitoring

Android binds the caller ID and spam service for eligible calls. Screening immediately allows each incoming call, then passes its number to the running monitor. With Meeting active and monitoring ready, the response also requests silence via setSilenceCall(true), including for calls without a usable number. This keeps the call answerable. Outgoing calls cancel a pending identity match and are never counted. The usual Phone app handles all call controls. No dialer role, call log, answering permission or network is needed.

Turning on protection starts a foreground service with a visible notification and stop control. A protected phone-state broadcast tracks call changes. While a screened call is pending, the service also checks state for ringing every 250 ms. Ringing must be observed before 4,000 ms of elapsed time from screening. This covers the reproduced 3.5-second delay. A terminal broadcast, outgoing call or conflicting screen cancels a pending match. The extra second also increases exposure to stale matches if Android omits all evidence of the transition. Phone state alone carries no caller identity. While ringing it checks every 750 ms in case a broadcast is lost. A two-minute safety timeout ends the session. There is no periodic phone-state polling between calls. A sticky service restart and a boot and package update receiver can resume monitoring when opted in. Android or device power management may delay or stop it.

The worker checks the local key, private file writes and history on launch. The screening callback checks cached storage readiness and monitor availability before requesting silence. A known fault leaves the Phone app in control. An idle retry rechecks storage without deleting rules or clearing valid history. A missing key is never silently regenerated while caller rules depend on it. A process death or a new storage failure after the response can still suppress both sounds.

The monitor refreshes warnings on reported ringer, audio device, interruption filter and power changes. Media volume updates depend on Android settings notifications. The app also rechecks on resume and before playback. A background sound confirmation includes the output category, tone and media volume for up to 24 hours. It stores no device address. A separate anonymous playback warning lasts at most until the next date check or process restart.

## Rules

The current attempt counts along with unanswered calls from the same number in the previous 15 minutes. Each timestamp expires separately at the exact cutoff. Eligible misses count in normal, vibrate and silent modes. Outside Meeting, only silent mode can start extra live audio. An observed answer clears the matched caller’s prior misses even if the current attempt is excluded by a rule. Filtered misses do not increase the count. A transition from ringing directly to idle counts as unanswered and may include a deliberate decline. The companion cannot distinguish these reliably. Unconfirmed events and known overlaps are skipped. Phone state is shared across SIMs and calls, so missed events, simultaneous calls and call waiting can affect counting.

Android screening does not identify the receiving SIM. Local numbers use the default SIM, network or device region. Use international numbers for VIPs and exclusions, especially when using SIMs from different countries. The same normalized caller shares one counter across SIMs.

| Mode | Eligible callers | Default short / full attempts |
| --- | --- | --- |
| Always on | All eligible callers | 3 / 5 |
| Sleep | Selected start days, initially every day from 22:00 to 07:00 local time | 3 / 5 |
| Study | VIPs only | First call gets full alert |
| Meeting | VIPs only | No brief sound. Full alert on call 5 only. |

In Meeting a VIP qualifies once on the first call with exactly four prior eligible misses in the rolling window. The app records the decision before playback, even if a sound filter prevents audio. Each further matched call from that number refreshes the quiet interval, including a filtered call that adds no miss. Old misses expiring cannot trigger a second Meeting alert. An observed answer or a gap of at least 15 minutes between detected call starts resets that caller. Other modes ignore the Meeting restriction. This works in normal, vibrate and silent ringer modes. The phone keeps its global settings. The app cannot silence calls that Android skips. Switching into or out of Meeting cancels pending and playing alerts while retaining completed misses.

In other modes VIPs receive a full alert on their first eligible call in the active schedule. Local spam exclusions and failed carrier verification suppress extra alerts. Verification depends on the carrier. Call Assistant has no access to Android’s blocked list. Private numbers and calls without a usable identity are excluded. Without Contacts access, Android may skip saved callers, including VIPs. If unsaved numbers are disabled, only verified local contact matches and reported VIPs qualify.

An overnight Sleep interval belongs to its start day. Custom thresholds override the ordinary thresholds for a single caller. All filters still apply. A number has at most one saved rule across VIPs, exclusions and custom thresholds. A 30-minute mute from the notification silences the current alert and filters subsequent attempts for the same identifier. The app never rejects calls.

The brief threshold can be 2–7, the full threshold 3–8 and always greater. Meeting ignores these thresholds. Brief alerts stop after ten seconds or sooner if the call stops ringing. Full alerts continue while ringing within the session timeout. Audio uses the media output only after test confirmation and explicit activation. It leaves system settings untouched and skips playback with zero media volume or an active interruption filter. Headphones, Bluetooth and Android audio policy can affect audibility.

## Alert audio

The dashboard offers twelve locally synthesized sounds and an Android document picker. A separate thread decodes the chosen audio using MediaExtractor and MediaCodec, then mixes it into a mono 16 kHz PCM clip. Only a confirmed custom selection is saved, in the no-backup directory, up to 320,000 bytes outside the call history limit. No broad media permission is required. The same sound loops for the brief alert, preview and full alert. Brief alerts, previews and the background sound check each play for up to ten seconds.

## Private storage and nightly cleanup

AndroidCallHistory runs on one worker. The phone keeps up to nine miss timestamps per caller and one time for the most recent call after a Meeting exception. The file has a maximum of 128 local caller identifiers. When full, the oldest ordinary count is evicted first. If all 128 callers have active Meeting exceptions, new missed-call counts wait for space. The history file is at most 14,488 bytes, with a temporary copy during atomic replacement. This bound excludes settings, user-managed lists and filesystem overhead. Android Keystore supplies the HMAC key. VIP, custom and spam entries include a local nickname, last two digits and keyed identifier. Backups are disabled. There is no internet permission, call recording or system call-log access.

Version 2 of the history file reads version 1 misses from v0.9. Older versions did not record whether a Meeting alert had been used. New decisions survive process restarts within the same boot. The quiet interval expires on the same cleanup schedule as other timestamps. The usual history resets also remove Meeting state.

Temporary mutes use elapsed time and keyed identifiers in memory. Optional explanations retain a single reason in memory without caller details. The app discards it on the next date check or when explanations are disabled. Stopping protection clears mutes, the explanation and repeat history while keeping the daily alert total. Explicitly clearing history resets the total and background test result too.

Daily totals restart at local midnight. Midnight protection is on by default so recent misses remain eligible for the rest of their 15 minutes across midnight. Turn it off in Ring rules for a strict reset. Changing the setting clears history. A date-change listener and a single delayed expiry callback handle cleanup without polling or waking the device. If Android suspends the app, deletion can wait until it runs again. The next event or launch checks expiry before use. Reboot or invalid file contents discard history.

## Local tests

Run from this directory with a JDK installed.

```sh
mkdir -p build
javac -d build src/app/emergency/*.java test/app/emergency/*.java
java -cp build app.emergency.RepeatCallsTest
java -cp build app.emergency.DailyCallsTest
java -cp build app.emergency.PolicyTest
java -cp build app.emergency.AudioTest
```
