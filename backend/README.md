# On-device repeat-call policy

The [Android app](../app) uses the Java engine locally. See the [device test plan](../TESTING.md) for installation and hardware checks.

## Background monitoring

Android binds the caller ID and spam service for eligible calls. Screening immediately allows each incoming call, then passes its number to the running monitor. Outgoing calls are ignored. The usual Phone app handles all call controls. No dialer role, call log, answering permission or network is needed.

Turning on protection starts a foreground service with a visible notification and stop control. A protected phone-state broadcast tracks call changes. While a screened call is pending, the service also checks state for up to eight seconds for ringing to begin. While ringing it checks every 750 ms in case a broadcast is lost. A two-minute safety timeout ends the session. There is no periodic phone-state polling between calls. A sticky service restart and a boot receiver can resume monitoring when opted in. Android or device power management may delay or stop it.

## Rules

The current attempt counts along with unanswered calls from the same number in the previous 15 minutes. Each timestamp expires separately at the exact cutoff. An observed answer resets the count. A transition from ringing directly to idle counts as unanswered and may include a deliberate decline. The companion cannot distinguish these reliably. Unconfirmed events and known overlaps are skipped. Phone state is shared across SIMs and calls, so missed events, simultaneous calls and call waiting can affect counting.

Android screening does not identify the receiving SIM. Local numbers use the default SIM, network or device region. Use international numbers for VIPs and exclusions, especially when using SIMs from different countries. The same normalized caller shares one counter across SIMs.

| Mode | Eligible callers | Default short / full attempts |
| --- | --- | --- |
| Always on | All eligible callers | 3 / 5 |
| Sleep | Only during the daily schedule, initially 22:00 to 07:00 local time | 3 / 5 |
| Study | VIPs only | First call gets full alert |
| Meeting | All eligible callers | 5 / 7 |

VIPs receive a full alert on their first eligible call in the active schedule. Local spam exclusions and failed carrier verification suppress extra alerts. Verification depends on the carrier. Call Assistant has no access to Android’s blocked list. Private numbers and calls without a usable identity are excluded. Without Contacts access, Android may skip saved callers, including VIPs. If unsaved numbers are disabled, only verified local contact matches and reported VIPs qualify.

The brief threshold can be 2–7, the full threshold 3–8 and always greater. Meeting adds two to each. Brief alerts stop after ten seconds or sooner if the call stops ringing. Full alerts continue while ringing within the session timeout. Audio uses the media output only after test confirmation and explicit activation, in silent mode. It leaves system settings untouched and skips playback with zero media volume or an active interruption filter. Headphones, Bluetooth and Android audio policy can affect audibility.

## Alert audio

The dashboard offers twelve locally synthesized sounds and an Android document picker. A separate thread decodes the chosen audio using MediaExtractor and MediaCodec, then mixes it into a mono 16 kHz PCM clip. Only a confirmed custom selection is saved, in the no-backup directory, up to 320,000 bytes outside the call history limit. No broad media permission is required. The same sound loops for the brief alert, preview and full alert. Brief alerts, previews and the background sound check each play for up to ten seconds.

## Private storage and nightly cleanup

AndroidCallHistory runs on one worker. The phone keeps up to nine elapsed timestamps per caller and 128 caller identifiers. The history file is at most 13,464 bytes, with a temporary copy during atomic replacement. This bound excludes settings, user-managed lists and filesystem overhead. Android Keystore supplies the HMAC key. VIP and spam entries include a local nickname, last two digits and keyed identifier. Backups are disabled. There is no internet permission, call recording or system call-log access.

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
