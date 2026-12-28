# OSKV Voice for Android

**0.2.0-alpha04** · [Roadmap](ROADMAP.md) · [Changes](CHANGELOG.md) · [Test a Galaxy S10](TESTING.md) · [Architecture](DESIGN.md)

This independent contribution to [RoomKit OSKV](https://github.com/roomkit-live/roomkit-oskv) lets you control an unlocked Android phone with a small set of commands. Try **OK RoomKit** followed by **Ouvre la calculatrice**. Wait for the confirmation cue and say **Oui**. After the calculator opens, say **Accueil** at the next cue.

The client uses OSKV's [Rust gesture guard](../desktop/src/intent.rs) and [control vocabularies](../desktop/i18n). It works without a desktop, model server or API key. It cannot plan multi-step tasks or understand a screenshot.

## RoomKit wake phrases

The default uses the upstream [RoomKit French detector](https://github.com/roomkit-live/roomkit-providers/tree/339731b3c82ab77642a747475e194b32391cc03d/crates/roomkit-providers-sherpa-onnx/src/wake) via JNI with the [Kroko wake model chosen by RoomKit Assistant](https://github.com/roomkit-live/roomkit-assistant/blob/main/src/roomkit_assistant/model_catalog.py). Vosk still recognizes commands and confirmation answers. Both engines run locally during hands-free use. The single-command bubble is a separate Android recognition path.

**Noncommercial test build.** The [Kroko ONNX weight terms](https://huggingface.co/Banafo/Kroko-ASR/blob/de5691bd6bc42533dd620fca38ee09edb96b8e29/README.md) differ from the code license. Verify distribution rights before sharing a binary. The public workflow tests Voice and only publishes the permission-free demo. The [notices](voice/src/main/assets/licenses/speech.txt) identify the exact export.

## Try Voice on a spare phone

Use a 64-bit ARM phone running Android 9 or later, or an x86_64 emulator. A Galaxy S10 is the first physical test target. See the [device checklist](TESTING.md) for what still needs verification on One UI.

1. Install a trusted local build. The standard debug package is `io.github.dsjohnny.oskv.voice`. An ARM64 side-by-side build called **OSKV Voice Lab** (`io.github.dsjohnny.oskv.voice.lab`) uses separate storage, favorites and permissions. If testing Lab, leave the original app installed and disable its accessibility service first. Select Lab throughout these instructions.
2. Open **OSKV Voice** and tap **Set up voice control**. Read the disclosure. If you accept, find **OSKV Voice** under installed services or apps in Android Accessibility and enable it. Return to the app. No root, USB debugging or separate overlay permission is required.
3. Leave **Review every action** enabled. Pick one of the two input modes below. The interface follows the phone's language.

### Hands-free in French

**Wake phrase** (Déclenchement vocal) stops the current session before making changes. RoomKit starts with **OK RoomKit** and balanced sensitivity. Use a short French phrase such as **Salut Marcel** (2 to 6 words, at least five spoken sounds, 48 characters maximum). Try cautious for false activations or responsive for missed wakes. Save and restart hands-free mode. Choose Vosk to compare the original fixed **OK RoomKit** detector. A RoomKit startup failure stops the session and reports an error. It never silently switches engines.

Select **Start hands-free** (Activer le mode mains libres). Read the disclosure, select **Start listening** and grant microphone access. Allow notifications on Android 13 or later. Leave space for the local model to unpack on first use. Wait for **Say OK RoomKit** or **Dis « OK RoomKit »** with the default phrase. Substitute your own phrase below if configured.

1. Say **OK RoomKit** on its own, pronounced “OK roum kit”. Wait for **Je t’écoute** or a short beep. Speak after the cue.
2. Say **Ouvre la calculatrice**. Check the displayed action. After the prompt say **Oui** or **Non**.
3. At the next cue say **Accueil** or **Monte le volume**. There is no need to repeat the wake phrase during the 15-second command window.
4. Say **En veille** or let that window expire to resume wake detection. The microphone stays active in standby. To stop listening, say **Stop** after a cue, use the notification, stop from Voice or lock the phone. Start again manually when needed.

Review accepts **Oui** for navigation, app launches, media and scrolling. Say **Je confirme** for calls, SMS drafts, timers, alarms, directions and searches. Check the details on screen first. Dictation and taps on other apps require a touch. Say **Non** to cancel during any review. The spoken decision window lasts 15 seconds after the cue, within the overall 30-second gesture deadline.

The microphone is live while listening for a wake phrase, command or answer. Wake detection is software-based and consumes battery. A nearby voice, recording or TV can trigger it. Do not rely on voice to authenticate the speaker. Test without personal accounts. Use a short press on the bubble to exit hands-free mode and switch to the Android recognizer.

### Bubble or keyboard

Tap the floating microphone for one command. Grant microphone access when requested. Drag the bubble to move it. Long-press it to type instead. Choose **Approve** or **Cancel** within 30 seconds. Say **Stop** in the bubble to pause it. Choose **Show bubble** to resume. French is the default. English recognition is available for this mode, independently of the French hands-free engine.

### Call a favorite or dictate a message

Open **Mes favoris vocaux** (Voice favorites). Choose a short, distinctive nickname and pick one phone number from Contacts or enter it yourself. Save the favorite. Reopen hands-free mode after editing favorites. Start with a number you control and leave direct calling off.

* **Appelle Camille**. Verify the name and full number on screen. **Je confirme** opens the default dialer. A number spoken or typed directly always takes this route, even if it matches a favorite. Short codes, emergency numbers and service codes are unsupported.
* **Envoie un message à Camille**. Wait for **Quel message ?** and dictate one sentence. **Annule** cancels. Check the recipient and text, then say **Je confirme** to open a draft in the default SMS app. Review it there before manually sending. Some SMS apps may ignore the prefilled body. In the bubble or keyboard, include the message in the same command or fill it in the SMS app.
* **Envoie un message à Camille pour lui dire que j’arrive**. This one-shot form also works hands-free. Prefer *message* to spelling out *SMS* with the offline model.

To allow actual calls, edit an individual favorite, enable direct calls, save, confirm the warning and grant Android phone permission. Only ordinary ten-digit French numbers with prefixes 01 to 07 or 09, or their +33 equivalent, are eligible. When the review says **Appeler maintenant ?**, **Je confirme** or touching **Appeler** requests a real call and charges may apply. Android may still ask for a SIM. Missing permission leaves the dialer path available. Disable the option per favorite or revoke phone permission for the entire app.

Voice stops hands-free listening before handing off calls or SMS drafts. Start listening again from Voice when ready. Voice never reads names, numbers or message contents aloud. Do not approve a communication without checking the screen. Similar sounding names can be confused.

## Commands

| Français | English | Scope |
| --- | --- | --- |
| Ouvre la calculatrice | Open Calculator | One launcher entry with a matching label or known alias |
| Ouvre les paramètres | Open settings | Open the system settings page |
| Écran d’accueil, Retour, Applications récentes | Home, Back, Recent apps | Say one navigation command |
| Descends, Remonte | Scroll down, Scroll up | One supported scroll area |
| Appuie sur Détails | Tap Details | One visible, enabled control with that exact label |
| Écris bonjour | Type hello | A selected, empty, editable field |
| Appuie sur le premier bouton | Tap the first button | Visible, identifiable first or second button, with touch review |
| Monte le volume, Baisse le son | Volume up, Volume down | One media volume step outside calls |
| Mets la vidéo en pause, Reprends la lecture | Pause playback, Resume playback | Request an action from the current media player |
| Recherche sur YouTube jazz | Search YouTube for jazz | Search in the installed YouTube app |
| Recherche météo Paris | Search for Paris weather | Open a Google query in a browser |
| Appelle Camille | Call Camille | Review a favorite, then dial or call according to its setting |
| Envoie un message à Camille pour lui dire que je pars | Text Camille saying I am leaving | Open a draft for manual sending |
| Minuteur de cinq minutes | Timer for 5 minutes | Request a timer in Clock, between 1 second and 24 hours |
| Réveil à sept heures trente | Alarm at 07:30 | Next local occurrence in Clock, no date or recurrence |
| Itinéraire vers Lyon | Directions to Lyon | Share the destination with Google Maps for a route preview |
| Quelle heure est-il ? | What time is it? | Local time |
| Quel jour sommes-nous ? | What day is it? | Local date |
| Niveau de batterie | Battery level | Remaining charge when available |
| Aide, Stop | Help, Stop | Show Voice or end the current listening mode |

Time, date and battery answers appear immediately and are spoken in French during hands-free use if an offline voice is installed. Clock and Maps handle their own user interface. Verify timers and alarms in Clock before relying on them.

Unchecking **Review every action** lets app launches, navigation, media and scrolling run immediately. Searches, calls, drafts, clock requests and directions still require confirmation. Taps and dictation always require touch approval. Some controls are reserved for manual input. Ambiguous names, changing screens, complex views and apps without accessible labels can prevent a command from running. Avoid personal accounts, sensitive data and consequential actions on this test build.

## Privacy and permissions

The accessibility service can read the foreground interface, including private content, and perform actions. Stopping hands-free mode turns off its recorder. To revoke accessibility access, disable OSKV Voice in Android settings. The APK declares microphone access, two foreground service permissions, the permission to post notifications, the Clock alarm permission and optional runtime call access. It has no permission to read the address book, send SMS or read location. Voice stores up to 50 manually selected favorites encrypted in private, non-backup storage. Remove entries in Voice without changing the system address book. Voice does not request Internet access, save recordings, persist transcripts or take screenshots.

Hands-free mode uses offline French recognition and French prompts or device readings, with a beep when no compatible offline synthesis voice is available. The **bubble** uses Android's speech provider, which may send audio off the device. Its local-only option requires Android 12 or later and an installed on-device recognizer with language support. There is no automatic cloud fallback in local-only mode. The keyboard, receiving app and search providers have their own data policies.

## Build from a clean checkout

Use Linux x86_64 with JDK 17 or 21, the Android SDK command-line tools, `ANDROID_HOME`, Rustup, Python 3.9 or later, curl and a host C linker. The build script also includes a macOS host path. The repository pins [Rust](../rust-toolchain.toml) and the Gradle wrapper. Run from the repository root with the SDK tools on your path.

```sh
sdkmanager "platforms;android-36" "build-tools;35.0.0" "platform-tools" "ndk;28.2.13676358"
rustup toolchain install
rustup target add aarch64-linux-android x86_64-linux-android
cd android
python3 voice/scripts/prepare-speech.py
./gradlew :voice:testDebugUnitTest :voice:lintDebug :voice:assembleDebug
```

The [preparation script](voice/scripts/prepare-speech.py) verifies the two AARs, Vosk, Kroko, Android Sherpa-ONNX libraries and the ONNX notices against pinned digests. Native and model archive members are verified individually. Cargo builds the [separate Android workspace](voice/native/wake/Cargo.toml) with its committed lockfile and pinned upstream revisions. A first build needs network access. For a cached build use Gradle `--offline` after populating both ABI targets.

For a separate ARM64 test installation run `./gradlew -PoskvLab=true :voice:assembleDebug`. Both variants write to the same output path. Copy the first APK before building another variant.

The APK is at `voice/build/outputs/apk/debug/voice-debug.apk`. Transfer it to the test device or run `adb install -r voice/build/outputs/apk/debug/voice-debug.apk` with a single authorized test device connected. The native build compiles the wake and gesture bridges for both ABIs, a host library for JVM tests and the upstream Rust tests. Set `ANDROID_NDK_HOME` if the NDK is installed outside the SDK.

## Offline demo and automated checks

The separate **OSKV Demo** package, `io.github.dsjohnny.oskv.demo`, has no permissions. It works offline and changes only a sample note. It can coexist with Voice. From the `android` directory, run `./gradlew :app:testDebugUnitTest :app:lintDebug :app:assembleDebug` to build it without Rust or the NDK.

The [workflow](../.github/workflows/android.yml) builds both debug apps, checks signatures, permissions and native libraries, and exercises the service on a disposable Android 12 emulator. The downloadable archive contains the demo APK and its SHA256SUMS for seven days. The test-only recognition service is excluded. No release is published. See [testing](TESTING.md) for coverage and [release checks](RELEASING.md) before sharing a build.

## Contributing

Follow the repository [contribution guide](../CONTRIBUTING.md) and [security policy](../SECURITY.md). Update English and French UI resources together. Keep keystores, personal screenshots and raw logs out of commits. Explain any changes to permissions, cancellation, consent or data flow. Report tests run and outstanding device checks.

OSKV is maintained by Sylvain Boily and the RoomKit project. This fork is an independent contribution under the repository's [MIT license](../LICENSE). The Gradle wrapper is distributed under [Apache 2.0](https://github.com/gradle/gradle/blob/v8.13.0/LICENSE).
