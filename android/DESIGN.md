# Android interaction model

## What runs where

`:voice` is a standalone Android app. `:app` is a separate, permission-free sample target. `:voicefixture` supplies one synthetic recognition result to the CI emulator and is never bundled with Voice. The desktop workspace stays unchanged.

[VoiceHome](voice/src/main/java/io/github/dsjohnny/oskv/VoiceHome.kt) explains the service and opens Android settings. Only the user can enable Voice on the phone. The accessibility service owns a movable, non-focusable bubble. A tap opens a foreground input activity for one utterance. Holding the bubble opens a keyboard instead. No wake word or continuous listening is implemented.

## One command, one decision

1. [OskvService](voice/src/main/java/io/github/dsjohnny/oskv/OskvService.kt) removes the bubble, records the focused app window ID and starts a fresh session. The input activity has a separate task affinity and is private to the app.
2. [VoiceInputActivity](voice/src/main/java/io/github/dsjohnny/oskv/VoiceInputActivity.kt) requests microphone permission for speech only. It accepts a final transcript or typed command. Interrupting the activity cancels the request. Late results cannot complete a newer session.
3. [VoiceCommand](voice/src/main/java/io/github/dsjohnny/oskv/VoiceCommand.kt) recognizes a finite grammar. Dictation and search payloads are data. The dispatcher consults both desktop control vocabularies for stop phrases and labels requiring manual action.
4. App launches resolve a unique launcher activity. Back, scroll, tap and dictation require the original focused window after input. [ScreenActions](voice/src/main/java/io/github/dsjohnny/oskv/ScreenActions.kt) resolves a single semantic target for the last three. Home and Recents are global Android actions.
5. [GestureReview](app/src/main/java/io/github/dsjohnny/oskv/GestureReview.kt) binds an ID, a description and a monotonic deadline. The default is touch approval within 30 seconds. Quick mode skips the prompt only for launches, navigation and scrolling. Stopping and opening help do not need approval.
6. After dismissing the review overlay, the dispatcher checks lock state, expiry and window identity. The [JNI adapter](voice/native/bridge.rs) uses [OSKV GestureTurn](../desktop/src/intent.rs) to allow one claim for the current turn. Only numeric identifiers cross JNI. An app launch checks the resolved component again. A semantic gesture rechecks the visible app, tree revision and target before calling Android's accessibility action.
7. Cancellation, locking, a configuration change or service disconnection discards pending state. There is no automatic retry of a dispatched action.

## Trust boundaries

The service can read potentially private UI data. It requests window events and inspects a tree on demand for a semantic gesture. It does not collect screenshots, write transcripts to disk, log view trees or issue network requests. A revision is an in-memory digest of selected fields, including labels. Preferences persist locally. Android's recognizer, the keyboard, the browser and the target app are separate trust boundaries.

Voice declines incomplete trees, mixed packages, more than 300 nodes, password controls, certain sensitive packages and ambiguous targets. It uses no coordinate fallback. Android 14 and later can also flag sensitive accessibility nodes. These checks cannot identify all private content or guarantee what another app will do. An app can change between the last check and dispatch. A successful framework action does not prove a business operation succeeded. Keep the prototype on a spare device.

## Upstream scope

The shared guard and vocabularies are a small subset of desktop OSKV. The mobile build has no visual planner, model provider or arbitrary gesture executor. Discuss any broader integration with maintainers before submitting changes upstream. Keep provider data flow, consent and cancellation explicit in future proposals.
