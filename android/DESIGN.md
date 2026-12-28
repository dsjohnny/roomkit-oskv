# Android interaction model

## What runs where

`:voice` is a standalone Android app. `:app` is a separate, permission-free sample target. `:voicefixture` supplies one synthetic recognition result to the CI emulator and is never bundled with Voice. The desktop workspace stays unchanged.

[VoiceHome](voice/src/main/java/io/github/dsjohnny/oskv/VoiceHome.kt) explains the service and opens Android settings. Only the user can enable Voice on the phone. The accessibility service owns a movable, non-focusable bubble. A tap opens a foreground input activity for one utterance. Holding the bubble opens a keyboard instead. The separate hands-free service starts only from the visible setup screen with explicit consent.

## Hands-free lifecycle

[HandsFreeService](voice/src/main/java/io/github/dsjohnny/oskv/HandsFreeService.kt) uses an unexported microphone foreground service and an ongoing notification. A user starts it from VoiceHome while unlocked. It checks accessibility, microphone access, the keyguard, screen power and audio mode. It is not sticky. Removing the task, stopping the service, pausing Voice, disabling accessibility or locking the screen invalidates the listening session.

[LocalSpeech](voice/src/main/java/io/github/dsjohnny/oskv/LocalSpeech.kt) stages the verified French models in app-private storage and owns a single audio worker. PCM is consumed in 100 ms frames at 16 kHz. A generation counter rejects late callbacks from a previous recording. The worker releases the recorder before delivering a final result. No transcript or recording is written to storage.

| Listening state | Accepted input | Next action |
| --- | --- | --- |
| Standby | RoomKit phonetic detection of the configured phrase, or an explicit Vosk selection with a final “ok room kit” and each word at confidence 0.85 or higher | Stop capture and play a fixed cue |
| Cue | No user speech | Wait for synthesis or a tone to end, then enable the next decoder |
| Command | One final French transcript within 15 seconds | Submit a fresh OSKV turn. Silence returns to standby |
| Review | One complete allowed answer with every word at or above 0.93 confidence | Check the proposal ID and deadlines. Unrecognized speech cannot extend the window |
| Dispatch | No microphone input | Consume once and recheck the target before sending an action |
| Stopped | No capture | Require a new explicit start |

[SpokenCue](voice/src/main/java/io/github/dsjohnny/oskv/SpokenCue.kt) uses fixed French phrases and locally formatted time, date and battery values with an installed offline voice, or a short tone. It does not read arbitrary UI text through the speaker. The original tap-to-speak route still uses the platform speech recognizer. Touching the bubble ends a hands-free session before switching inputs.

[SpokenReview](voice/src/main/java/io/github/dsjohnny/oskv/SpokenReview.kt) accepts an isolated “Oui” for ordinary actions. Searches, calls, SMS drafts, timers, alarms and route previews require “Je confirme” or “Oui je confirme”. A tap in another app or a dictation can be rejected by voice but cannot be approved by voice. A review expires on the earlier of the spoken deadline and the overall proposal deadline. Two consecutive failed commands return to standby to limit retries in a noisy room. The microphone stays off during dispatch. A manual decision consumes the same proposal as a spoken one.

## RoomKit integration

[RoomKitWake](voice/src/main/java/io/github/dsjohnny/oskv/RoomKitWake.kt) installs four pinned Kroko files in a private non-backup directory. On first use they are staged and verified before an atomic rename. The [Rust bridge](voice/native/wake/src/lib.rs) uses the upstream `SherpaOnnxWakeWordDetector::kroko_fr` directly. Its temporary vocabulary uses the app cache. A bounded JNI call copies up to 1,600 signed 16-bit mono samples at 16 kHz. Only a hit, miss or failure returns to Android. The Android worker keeps sole ownership of the microphone. The provider handles phonetic matching. Android controls when to stop, prompt, listen and review.

Starting a new detector invalidates the previous session ID. An old callback cannot close or feed the new detector. There is no rolling replay into command mode. Wait for the cue even if the wake phrase occurs in the middle of a sentence. The wake result cannot approve a gesture. A fresh Vosk review recognizer handles the subsequent answer.

The three maximum phonetic distances (0.0625, 0.125 and 0.16) follow RoomKit Assistant. A lower distance is stricter. The selected engine and phrase live in private preferences. The ongoing notification omits custom phrases. Changing the detector stops listening. The two engines are alternatives during standby, never parallel wake listeners.

## One command, one decision

1. [OskvService](voice/src/main/java/io/github/dsjohnny/oskv/OskvService.kt) removes the bubble, records the focused app window ID and starts a fresh session. The input activity has a separate task affinity and is private to the app.
2. [VoiceInputActivity](voice/src/main/java/io/github/dsjohnny/oskv/VoiceInputActivity.kt) requests microphone permission for speech only. It accepts a final transcript or typed command. Interrupting the activity cancels the request. Late results cannot complete a newer session.
3. [VoiceCommand](voice/src/main/java/io/github/dsjohnny/oskv/VoiceCommand.kt) recognizes a finite grammar. Dictation, message and search payloads are data. The dispatcher consults both desktop control vocabularies for stop phrases and labels requiring manual action.
4. App launches resolve a unique launcher activity. Back, scroll, tap and dictation require the original focused window after input. [ScreenActions](voice/src/main/java/io/github/dsjohnny/oskv/ScreenActions.kt) resolves a single semantic target for the last three. Home and Recents are global Android actions.
5. [GestureReview](app/src/main/java/io/github/dsjohnny/oskv/GestureReview.kt) binds an ID, a description and a monotonic deadline. The bubble requires touch review by default. Hands-free uses the answer policy above. Quick mode skips the prompt only for launches, navigation, media and scrolling. Stopping and opening help do not need approval.
6. After dismissing the review overlay, the dispatcher checks lock state, expiry and window identity. The [JNI adapter](voice/native/bridge.rs) uses [OSKV GestureTurn](../desktop/src/intent.rs) to allow one claim for the current turn. Only numeric identifiers cross the gesture JNI interface. An app launch checks the resolved component again. A semantic gesture rechecks the visible app, tree revision and target before calling Android's accessibility action.
7. Cancellation, locking, a configuration change or service disconnection discards pending state. There is no automatic retry of a dispatched action.

## Calls and drafts

[Communication](voice/src/main/java/io/github/dsjohnny/oskv/Communication.kt) recognizes a complete alias or an unambiguous supported dial string. It rejects service codes and short numbers. [VoiceContacts](voice/src/main/java/io/github/dsjohnny/oskv/VoiceContacts.kt) uses an atomic, AES-GCM encrypted file in private non-backup storage with a key in Android Keystore. Matching uses the whole normalized alias. A favorite stores a snapshot of a selected number. Edits in the system address book do not update this snapshot.

A hands-free SMS request without a body resolves the target before asking for the message. The next utterance is data or a cancellation, never a new command. A timeout discards the turn. New text requires a fresh review with the same recipient. A previously captured answer cannot approve it.

[PhoneActions](voice/src/main/java/io/github/dsjohnny/oskv/PhoneActions.kt) snapshots the recipient, opt-in and action. The receiver must be an exported activity in the current default phone or SMS app. After approval, the service ends capture, rechecks the selection and rejects a changed target, component or action. Literal numbers use the dialer. Only eligible, opted-in favorites with call permission can use Android Telecom to request an immediate call. An approval can incur charges. The voice is not authenticated. The call prompt does not speak the name, so read the number before accepting.

SMS uses [ACTION_SENDTO](https://developer.android.com/guide/components/intents-common#Messaging) with a single smsto URI and a separate message extra. The app cannot send messages itself. Generic screen actions exclude the default dialer and SMS app and common communication package names. Voice never reads back a draft. The receiving app may keep drafts and call history.

[DailyActions](voice/src/main/java/io/github/dsjohnny/oskv/DailyActions.kt) rechecks the Clock or Maps component before dispatch. Android handles alarm and timer requests with the Clock UI requested. A Maps URL includes only the route API version and reviewed destination. Local device questions perform no external action and require no review.

## Trust boundaries

The service can read potentially private UI data. It requests window events and inspects a tree on demand for a semantic gesture. It does not collect screenshots, write transcripts to disk, log view trees or issue network requests. A revision is an in-memory digest of selected fields, including labels. Preferences persist locally. Android’s recognizer, synthesis engine, keyboard, browser and target app are separate trust boundaries. A local wake phrase is not speaker verification. Nearby people or recordings can speak commands and approve them. A confirmed search hands a query to the browser or YouTube.

Voice declines incomplete trees, mixed packages, more than 300 nodes, password controls, certain sensitive packages and ambiguous targets. It uses no coordinate fallback. Android 14 and later can also flag sensitive accessibility nodes. These checks cannot identify all private content or guarantee what another app will do. An app can change between the last check and dispatch. A successful framework action does not prove a business operation succeeded. Keep the prototype on a spare device.

## Upstream scope

The shared guard and vocabularies are a small subset of desktop OSKV. The mobile build has no visual planner, model provider or arbitrary gesture executor. Discuss any broader integration with maintainers before submitting changes upstream. Keep provider data flow, consent and cancellation explicit in future proposals.
