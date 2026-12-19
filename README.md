# Emergency-Call-Assistant
Have you ever experienced a situation in which your phone is silent while sleeping and your phone gets blowed by calls which were actually important and you couldn't attend them . This becomes really risky when the call is something important . In order to prevent the situation from coming I'm building this app 


## Android test build

**This is an experimental default Phone app. Test on a spare phone only.** Live call handling, audible alerts in silent mode and locked-screen delivery still require hardware validation. Do not depend on this build for urgent calls.

- [Setup, build instructions and hardware test plan](TESTING.md)
- [Calling rules, privacy and storage](backend/README.md)
- [Test APK for Android 10 and later](testing/CallAssistant-0.1-test.apk)

The dashboard includes Always on, Sleep, Study and Meeting modes. Add VIPs and spam exclusions, decide whether unsaved numbers qualify and adjust the two ring thresholds. The default third and fourth calls trigger up to five seconds of sound. The fifth and later calls request a full alert. The 15-minute window applies separately to each number across both SIMs.

The optional media chime never changes the global ringer volume. It requires setup, a confirmed sound test and explicit activation. Android audio policy, Bluetooth and Do Not Disturb can prevent audible playback. Settings and history stay on the device.

The included test APK was built directly from the Java and resource sources using ECJ and Android SDK 35 build tools, then signed with a local test key. A local Gradle build uses its own debug key. The test APK SHA-256 is `6328770b3b18dd92fcae8c58cfc60c5cb4fc7bdf66a6f0284bf999c7e55dc3e1`.
