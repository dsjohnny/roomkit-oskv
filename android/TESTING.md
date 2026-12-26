# Test Android Voice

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

The [Android workflow](../.github/workflows/android.yml) starts a fresh API 31 x86_64 emulator. The [smoke test](voice/scripts/smoke.py) checks for an emulator with no other accessibility services enabled. It installs no software on a physical phone. It temporarily selects the test service, checks a confirmed tap in the separate demo, then submits **Écran d’accueil** via the Android speech API and checks for the launcher after confirmation. A separate test-only instrumentation uses the on-screen controls to start hands-free mode. The test checks the loaded-model status, microphone AppOps, foreground state while the demo is in front, and release after stopping. The test restores the emulator settings. The emulator has no host audio input. The [fixture](voicefixture/src/main/java/io/github/dsjohnny/oskv/voicefixture/FixtureRecognizer.kt) supplies a final string without recording audio.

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
