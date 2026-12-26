# OSKV for Android

An unofficial experiment in reviewing a proposed tap on a phone. The demo asks you to favorite a sample note. It changes the star in the preview only after you approve. English and French follow the device language.

This is the first step towards a mobile contribution to [RoomKit OSKV](https://github.com/roomkit-live/roomkit-oskv). The app runs offline, with no account, model, microphone, screen capture, network permission or accessibility service. It has no access to other apps. **Voice commands and live control are future work.**

## Run the demo

Use a test device with Android 9 (API 28) or later, or an emulator. Start with **Propose a gesture**. Check the note title, then choose **Approve** or **Cancel**. To see why approvals expire, try **Simulate a target change** while a proposal is pending. The other note must stay unstarred.

The [device checklist](TESTING.md) covers timeouts, interruptions, language and layout. Support on any particular model is provisional until that checklist has been run.

## Build from a clean checkout

Use a JDK 17 or 21, the Android SDK platform 36, Build Tools 35.0.0 and Android SDK Platform Tools. Set `ANDROID_HOME` to the SDK path or open the `android` directory in Android Studio. Gradle 8.13 is pinned with a distribution checksum. The first build downloads dependencies. The desktop Rust workspace is independent.

From the repository root, run these commands. On Windows, use `gradlew.bat` in place of `./gradlew`.

```sh
cd android
./gradlew :app:testDebugUnitTest :app:lintDebug :app:assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

You can also install the debug APK directly on your test phone. The application ID is `io.github.dsjohnny.oskv.demo`. A build signed with a different debug key requires uninstalling the previous demo first. No saved notes or credentials are involved.

The [Android workflow](../.github/workflows/android.yml) checks the wrapper, runs tests and lint, assembles the APK, verifies its signature and rejects APKs that request permissions. It keeps the debug APK and SHA-256 checksum for seven days. It does not publish releases or run device tests.

## How it works

The activity displays one proposal at a time. [GestureReview](app/src/main/java/io/github/dsjohnny/oskv/GestureReview.kt) binds an ID, a target and a monotonic timestamp to that proposal. A matching request consumes it, even if the target has changed. A delayed response with an old ID cannot act on a newer request. Leaving the activity cancels the gesture. The 30 second window mirrors [OSKV's session policy](../desktop/src/session.rs).

This Kotlin experiment uses synthetic targets. It does not link the desktop binary or reproduce its full safety policy. A string comparison is sufficient only inside this demo. The [integration plan](DESIGN.md) describes the boundary for live actions.

## Contributing

Follow the repository [contribution guide](../CONTRIBUTING.md) and [security policy](../SECURITY.md). Write code, documentation and tests in English. Update both resource sets for UI changes. Use fictitious content and keep keys, keystores, personal screenshots and raw logs out of commits. State which tests ran, what is unverified and whether a change affects permissions, data collection or consent.

OSKV is maintained by Sylvain Boily and the RoomKit project. This fork is an independent contribution under the repository's [MIT license](../LICENSE). The Gradle wrapper is distributed under [Apache 2.0](https://github.com/gradle/gradle/blob/v8.13.0/LICENSE).
