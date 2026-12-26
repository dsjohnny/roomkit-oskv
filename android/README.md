# OSKV Voice for Android

An experimental Android contribution to [RoomKit OSKV](https://github.com/roomkit-live/roomkit-oskv). Tap the floating microphone on an unlocked phone, say **« Ouvre la calculatrice »** and check the proposed action. Touch **Approve** to open the calculator. Each command starts with a new tap.

The Android client uses OSKV's [Rust gesture guard](../desktop/src/intent.rs) and [control vocabularies](../desktop/i18n), Android speech recognition and a small set of explicit commands. It works without a desktop, model server or API key. It cannot plan multi-step tasks or understand a screenshot.

## Try Voice on a spare phone

Use a 64-bit ARM phone running Android 9 or later, or an x86_64 emulator. A Galaxy S10 is the first physical test target. See the [device checklist](TESTING.md) for what still needs verification on One UI.

1. Install `voice-debug.apk` from your own build or a trusted [Android workflow](https://github.com/dsjohnny/roomkit-oskv/actions/workflows/android.yml?query=branch%3Afeat%2Fandroid) artifact. Choose a successful run. This is a debug build of `io.github.dsjohnny.oskv.voice`. Different signing keys require uninstalling the previous Voice build first, which resets its settings.
2. Open **OSKV Voice** and tap **Set up voice control**. Read the disclosure. If you accept, find **OSKV Voice** under installed services or apps in Android Accessibility and enable it. Return to the app. No root, USB debugging or separate overlay permission is required.
3. Leave **Review every action** enabled. French is the default speech language even on an English phone. Change the speech language in Voice if needed. The interface follows the phone's language.
4. Tap the bubble, grant microphone access while using the app and wait for the listening prompt. Speak one command. Check the target and choose **Approve** or **Cancel** within 30 seconds. Drag the bubble to move it. Long-press it to type instead.
5. Say **Stop** during a new listening session to pause the bubble. Open Voice and choose **Show bubble** to resume. To revoke access, disable the service in Android Accessibility.

## Commands

| Français | English | Scope |
| --- | --- | --- |
| Ouvre la calculatrice | Open Calculator | One launcher entry with a matching label or known alias |
| Ouvre les paramètres | Open settings | Open the system settings page |
| Écran d’accueil, Retour, Applications récentes | Home, Back, Recent apps | Say one navigation command |
| Descends, Remonte | Scroll down, Scroll up | One supported scroll area |
| Appuie sur Détails | Tap Details | One visible, enabled control with that exact label |
| Écris bonjour | Type hello | A selected, empty, editable field |
| Recherche météo Paris | Search for Paris weather | Open a Google query in a browser |
| Aide, Stop | Help, Stop | Show Voice or pause the bubble |

Unchecking **Review every action** lets app launches, navigation and scrolling run immediately. Taps, dictation and web searches always require touch approval. Some controls are reserved for manual input. Ambiguous names, changing screens, complex views and apps without accessible labels can prevent a command from running. Avoid personal accounts, sensitive data and consequential actions on this test build.

## Privacy and permissions

Enabling the accessibility service lets Voice inspect visible app controls and perform actions. A pause hides the bubble and cancels pending work. Android keeps the service enabled until you turn it off. Voice stores preferences, but no screen recordings, command history or audio files.

The only requested app permission is `RECORD_AUDIO`. The app has no Internet permission. The system speech provider can send audio off the device. **On-device speech only** requires Android 12 or later and a compatible recognizer with the selected language installed. If unavailable, Voice offers the keyboard and does not retry online. Your keyboard, the receiving application and the browser have their own data policies. An approved search shares the query with the browser and Google.

## Build from a clean checkout

Use Linux x86_64 with JDK 17 or 21, the Android SDK command-line tools, `ANDROID_HOME`, Rustup and a host C linker. The build script also includes a macOS host path. The repository pins [Rust](../rust-toolchain.toml) and the Gradle wrapper. Run from the repository root with the SDK tools on your path.

```sh
sdkmanager "platforms;android-36" "build-tools;35.0.0" "platform-tools" "ndk;28.2.13676358"
rustup toolchain install
rustup target add aarch64-linux-android x86_64-linux-android
cd android
./gradlew :voice:testDebugUnitTest :voice:lintDebug :voice:assembleDebug
```

The APK is at `voice/build/outputs/apk/debug/voice-debug.apk`. Transfer it to the test device or run `adb install -r voice/build/outputs/apk/debug/voice-debug.apk` with a single authorized test device connected. The native build compiles two Android libraries, a host library for JVM tests and the upstream Rust tests. Set `ANDROID_NDK_HOME` if the NDK is installed outside the SDK.

## Offline demo and automated checks

The separate **OSKV Demo** package, `io.github.dsjohnny.oskv.demo`, has no permissions. It works offline and changes only a sample note. It can coexist with Voice. From the `android` directory, run `./gradlew :app:testDebugUnitTest :app:lintDebug :app:assembleDebug` to build it without Rust or the NDK.

The [workflow](../.github/workflows/android.yml) builds both debug apps, checks signatures, permissions and native libraries, and exercises the service on a disposable Android 12 emulator. The downloadable archive contains the two APKs and SHA256SUMS for seven days. The test-only recognition service is excluded. No release is published. See [design](DESIGN.md) and [testing](TESTING.md) for coverage and limitations.

## Contributing

Follow the repository [contribution guide](../CONTRIBUTING.md) and [security policy](../SECURITY.md). Update English and French UI resources together. Keep keystores, personal screenshots and raw logs out of commits. Explain any changes to permissions, cancellation, consent or data flow. Report tests run and outstanding device checks.

OSKV is maintained by Sylvain Boily and the RoomKit project. This fork is an independent contribution under the repository's [MIT license](../LICENSE). The Gradle wrapper is distributed under [Apache 2.0](https://github.com/gradle/gradle/blob/v8.13.0/LICENSE).
