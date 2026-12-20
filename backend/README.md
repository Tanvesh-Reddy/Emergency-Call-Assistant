# On-device repeat-call policy

The Android app in ../app connects Android Telecom to the Java engine. Local tests cover alert decisions, time, storage and recovery. See the [device test plan](../TESTING.md) for the hardware checks still needed.

## Rules

Use the incoming attempt plus confirmed misses from that same number in the preceding 15 minutes. The exact cutoff is excluded. Each attempt expires separately. Answering or deliberately declining resets the caller. Duplicate ringing events and unconfirmed disconnects never add misses. SIM identity is deliberately excluded from the key.

| Mode | Eligible callers | Default short / full attempts |
| --- | --- | --- |
| Always on | All eligible callers | 3 / 5 |
| Sleep | Only during the daily schedule, initially 22:00 to 07:00 local time | 3 / 5 |
| Study | VIPs only | First call gets full alert |
| Meeting | All eligible callers | 5 / 7 |

VIPs get a full alert on attempt one in the active schedule. A blocked number, a failed Android caller verification or a local spam entry overrides VIP status. Caller verification is carrier-dependent. It is not a spam database. Numbers with no usable identity are excluded. Users can disable unsaved numbers. Without contacts permission this leaves only VIPs. The app does not reject calls or silence ordinary Android ringing.

The brief threshold can be 2–7, the full threshold 3–8 and always greater. Meeting adds two to each. Brief alerts stop after ten seconds or sooner if the call stops ringing. Full alerts continue while ringing. Audio uses the media output only after test confirmation and explicit activation, in silent mode. It leaves system settings untouched and skips playback with zero media volume or an active interruption filter. Headphones, Bluetooth and Android audio policy can affect audibility.

## Alert audio

The dashboard offers twelve locally synthesized sounds and an Android document picker. A separate thread decodes the chosen audio using MediaExtractor and MediaCodec, then mixes it into a mono 16 kHz PCM clip. Only a confirmed custom selection is saved, in the no-backup directory, up to 320,000 bytes outside the call history limit. No broad media permission is required. The same sound loops for the brief alert, preview and full alert. Only the brief alert and previews have a ten-second cutoff.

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
