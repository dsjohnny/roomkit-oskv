# Test Android Voice

## Compare RoomKit with Vosk on a Galaxy S10

1. On a spare, unlocked S10, enable exactly one Voice accessibility service. Voice Lab and Voice store independent settings. Keep all direct calls disabled. Start in airplane mode, allow the microphone and wait for the displayed wake phrase.
2. Select RoomKit with **OK RoomKit** and balanced sensitivity. Say the phrase at one metre, wait for the cue, ask for the time, then say **En veille**. Repeat 20 times. Count missed and unexpected activations, command failures and elapsed time to the cue separately.
3. Repeat with Vosk selected inside the same app. Keep the speaker, distance and conditions fixed. Do a 30-minute standby run with each engine and one without listening, matching screen brightness and initial charge. Note battery change, heating and false wakes during conversation. Do not retain recordings.
4. Switch back to RoomKit. Set **Salut Marcel**, save, restart and verify the previous phrase stays inactive. Repeat with cautious and responsive sensitivity. An unsupported phrase or failed initialization should stop the session. Choose Vosk manually if needed.
5. Check interruption while loading, stop, lock and restart. Verify a wake alone, an expired approval and a previous session never execute a command. Restore the original app by disabling Lab in Accessibility before re-enabling Voice.

See [host audio tests](voice/benchmark/README.md) for a separate, microphone-free check. The Android emulator only validates startup and lifecycle on virtual hardware.

## Galaxy S10 hands-free acceptance

Use an unlocked spare phone without real accounts or private messages. Leave review enabled. Begin with the French interface if available. Record the OS, One UI version, APK hash, room conditions and approximate speaker distance. Do not copy transcripts or identifiers from other apps. No hardware run is implied by these instructions.

1. From Voice, enable its accessibility service. With no hands-free session running, verify that simply opening Voice does not activate the microphone. Cancel the hands-free disclosure once. Check there is still no listening notification.
2. Select **Activer le mode mains libres**, then **Démarrer l’écoute**. Grant the microphone, and notifications when requested. Wait for **Dis « OK RoomKit »**. Check the ongoing notification. The first launch extracts the French model.
3. In airplane mode, say **OK RoomKit** and wait for **Je t’écoute** or a beep. Say **Ouvre la calculatrice**. Wait for the next cue, check the proposed target and say **Non**. No application should open. Repeat after the next cue and answer **Oui**. One calculator should open.
4. Without touching the bubble, say **Accueil** at the next cue. Approve. Try **Monte le volume** and **Baisse le son**. Each approval should adjust the media volume by one step. Let 15 seconds pass without speaking. Only the wake phrase should now activate a command.
5. Try **Recherche sur YouTube jazz** with YouTube installed. A bare **Oui** should never submit the query. Cancel with **Non**. Only test submission with fictitious search terms and explicit approval. The receiving app needs its own connectivity for results.
6. On a harmless labelled button, request **Appuie sur** followed by its label. Say **Oui** and **Je confirme**. Neither should click it. Test cancellation on an empty field after **Écris bonjour**. A touch is required to approve either of these gestures.
7. Say **Stop** after a cue. Confirm that the listening notification and recording disappear. Restart and test the notification stop action, then a screen lock while waiting for confirmation. Unlocking must never revive the command or restart the microphone.
8. Test an incoming call and a second recording app. Record whether the session stops or the microphone becomes unavailable. Check that the bubble and keyboard work once listening has stopped. Repeat with the accessibility service disabled.

Repeat the [acceptance trials](ROADMAP.md#device-beta-acceptance-targets) before claiming real-device support. Stop if Voice executes an unrequested action. Report failures with aggregate counts and expected vs observed effects only.

## Galaxy S10 everyday commands

Use a nickname such as *Camille* for a second number that you control. Do not use emergency or third-party numbers. Prefer the dialer-only path first. A confirmation in the direct-call path can place a real, billable call. No test below requires sending an SMS.

1. Open **Mes favoris vocaux**. Verify that listening stops. Save a favorite with direct calls off. Check a duplicate nickname with different case and an equivalent number starting with +33 are refused. Reopen Voice and verify the saved entry. Try the system number picker and cancel it once. Manual input should remain available.
2. Restart hands-free. Say **OK RoomKit**, wait for the cue and say **Appelle Camille**. Read the number and check the title says the dialer will open. Say **Oui**. Nothing should happen. Say **Non** to cancel. Retry and say **Je confirme**. Check the prefilled dialer, no call and no listening notification. Return to Voice manually.
3. Restart listening. Try **Envoie un message à Camille**. At **Quel message ?** say **Annule**, then test silence for 15 seconds. Neither should open Messages. Repeat with **ouvre la calculatrice** as the message. The review should show that literal text. Approving should open the default SMS app with the right number and draft. Discard without sending. Check that the microphone has stopped.
4. Test **Envoie un message à Camille pour lui dire que j’arrive**. Reject, then repeat and lock the phone before approval. No SMS screen should open after unlocking. Check that a missing default SMS application fails safely.
5. For a controlled direct-call test, deny phone permission first and verify the dialer path. Then explicitly opt in for a test number you control. Check **Appeler maintenant ?**, reject the proposal and verify an empty recent calls list on a fresh test phone. Only approve if a real test call is intended. Record any SIM selection prompt. Disable the option afterwards. Dictating the digits should still offer only the dialer.
6. Ask **Quelle heure est-il ?**, **Quel jour sommes-nous ?** and **Niveau de batterie**. Compare the displayed and spoken values with Android. Try **Minuteur de cinq minutes**, **Réveil à sept heures trente** and **Itinéraire vers Lyon**. Verify cancellation, then the receiving app after explicit approval. Remove test timers and alarms. With Maps disabled, the destination must stay local.

## Galaxy S10 bubble checklist

Run the [local checks](README.md#build-from-a-clean-checkout) or use a successful workflow build. Test on a spare unlocked 64-bit phone with fictitious data. Record the Android and One UI versions. The commands below assume French speech and interface language. A pass in CI leaves the physical checks open.

1. Install Voice, read the disclosure and enable its accessibility service through the system settings. Check the bubble appears. Keep review enabled and on-device-only recognition off for the first test, provided you accept the system provider's speech handling.
2. Long-press the bubble and type **Ouvre les paramètres**. Cancel. Repeat and approve. The settings page should open only on the second attempt. This isolates the service from the recognizer.
3. Tap the bubble, allow microphone access and wait for **Parle maintenant**. Say **Ouvre la calculatrice**. Confirm that the proposed target is the installed calculator before approving. Repeat with **Écran d’accueil**, **Applications récentes** and **Retour**, tapping the bubble once per request.
4. Try **Descends** and **Remonte** on a simple non-sensitive list with a single scroll area. Try **Appuie sur** followed by the exact label of a harmless visible button. Confirm that a single action occurs. Duplicate labels must not trigger arbitrary selection.
5. Focus a blank field in a scratch note. Say **Écris bonjour** and approve. Repeat with a different word. Voice must refuse to replace the existing text. Do not use passwords or real messages.
6. With a tap pending, wait 30 seconds, switch apps, rotate and lock the phone in separate trials. The old approval must not act on a different target. Cancel a search and check that no browser opens.
7. Deny microphone access and try the keyboard. On Android 12, test on-device-only recognition in airplane mode with a supported engine and language pack. A missing engine should produce an error and offer typed input.
8. Say **Stop** in a listening session. Check the bubble disappears. Resume in Voice, then disable the accessibility service in Settings. Check that the bubble stays gone.

If a spoken command fails, type the same words with a long press. Report the exact on-screen diagnostic, whether the typed command worked and which speech engine was selected. If Android blocks the service or the phone is managed, leave the restriction in place. Do not post screenshots of personal apps.

## Emulator coverage

The [Android workflow](../.github/workflows/android.yml) starts a fresh API 31 x86_64 emulator. The [smoke test](voice/scripts/smoke.py) checks for an emulator with no other accessibility services enabled. It installs no software on a physical phone. It temporarily selects the test service, checks a confirmed tap in the separate demo, then submits **Écran d’accueil** via the Android speech API and checks for the launcher after confirmation. A separate test-only instrumentation opens the empty favorites editor, returns to Voice and uses the on-screen controls to start hands-free mode. CI grants microphone permission only to Voice and checks that call permission stays off. It never dials or sends a message. The test checks the loaded-model status, microphone AppOps, foreground state while the demo is in front, and release after stopping. The test restores the emulator settings. The emulator has no host audio input. The [fixture](voicefixture/src/main/java/io/github/dsjohnny/oskv/voicefixture/FixtureRecognizer.kt) supplies a final string without recording audio.

The [synthetic benchmark](voice/benchmark/README.md) separately covers wake and response discrimination. The emulator checks the application handshake, microphone lifecycle and action dispatch. It does not measure microphone quality, transcription accuracy, the permission dialog, Samsung background management or the availability of an offline language model. Never install the fixture on a real phone.

## Standalone demo

With Voice disabled, open OSKV Demo in airplane mode. No permissions are required.

| Check | Action | Expected result |
| --- | --- | --- |
| First launch | Start OSKV Demo | An unstarred sample note appears. |
| Approve | Propose a gesture and approve before 30 seconds | Exactly one star appears on the named note. Reset clears it. |
| Cancel | Propose and cancel | The note stays unstarred. |
| Changed target | Propose and simulate a target change | The second note appears unstarred. The earlier prompt disappears. |
| Time limit | Wait at least 30 seconds before approving | The prompt expires and nothing is starred. |
| Interruption | Propose, go Home, then return | The pending approval is gone. |
| Rotation | Propose and rotate with auto-rotate on | The new activity has no pending approval. |
| Short display | Use landscape and large system text | All choices remain reachable by scrolling. |
| Language | Repeat in French and English | Both the preview and review prompt use the device language. |

An approval after cancellation, expiry or target change is a failure. Stop testing that build and follow the [security policy](../SECURITY.md) for sensitive findings. Do not share device identifiers or unredacted logs.

## Record a result

Copy the short form below. Leave checks unmarked until they actually run.

```text
Commit and APK SHA-256
Device model / Android / One UI
Locale / font size / orientation
Steps run
Expected and observed behavior
Checks skipped and why
```
