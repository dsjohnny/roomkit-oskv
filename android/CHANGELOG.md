# Android changelog

Android builds use their own version sequence. See the [desktop changelog](../CHANGELOG.md) for upstream releases.

## Unreleased

See the [roadmap and acceptance criteria](ROADMAP.md). No physical device is listed as verified yet.

## 0.2.0-alpha04 - 2026-12-28

* Connect the RoomKit Rust wake detector to the existing Android microphone worker. Load the pinned French Kroko model locally and use Vosk for follow-up speech and confirmation.
* Add a custom phrase and three sensitivity levels. Allow explicit selection of Vosk standby. No change to device permissions.
* Offer a separate ARM64 Lab install for comparing builds with different signers. Voice binaries with noncommercial weights stay out of public CI downloads.

## 0.2.0-alpha03 - 2026-12-26

* Create encrypted voice favorites by hand or pick one phone number. Default to the dialer. Direct calling requires a separate opt-in per eligible French favorite, Android call permission and explicit approval on every request.
* Dictate an SMS in one or two utterances. Check the name, number and message before opening a draft. Sending stays in the SMS app. Stop hands-free listening before phone and SMS handoff.
* Set timers and alarms through Clock and preview directions in Google Maps after review. Ask for the time, date or battery level locally.
* Extend tests for ambiguous names, numbers, opt-in, message boundaries, review and clock parsing. Check the favorites screen on an emulator without granting call permission. Physical S10 acceptance remains open.

## 0.2.0-alpha02 - 2026-12-26

This is a test build for an unlocked 64-bit phone. It keeps both the floating microphone and keyboard from alpha 1.

* Start hands-free mode explicitly. Say “OK RoomKit”, wait for a cue and speak French. A 15-second window after a cue lets you give the next command without touching the phone. Silence returns to wake detection. Say “Stop” during a command or review to turn off the microphone.
* Say “Oui” or “Non” to decide a navigation, media or launch proposal. A search requires “Je confirme” or touch approval. Dictation and taps on other apps still require touch. The wake phrase cannot authenticate a person.
* Adjust media volume one step at a time, request pause or playback, search the YouTube app and identify the first or second accessible button on a simple screen. An ordinal is a button position, not a video rank.
* Hands-free recognition uses the bundled French Vosk model. The first activation unpacks it in private storage. A local French Android speech synthesis voice provides fixed cues when available. Otherwise, listen for a short beep. Keyboard and bubble recognition remain available independently.
* Android shows a persistent notification for the microphone foreground service. The app asks for notification access on Android 13 and later. Locking the phone, removing the task, disabling accessibility or stopping the service ends listening. There is no boot receiver.
* Additional tests cover spoken approvals, negative answers, media control, the French speech model and microphone lifecycle. See the [synthetic benchmark](voice/benchmark/README.md) and [manual S10 checks](TESTING.md).

### Limits

The French model can miss words or wake on a near homophone. A loud television or a second speaker can trigger a real command. Keep review enabled. Confirmed browser or YouTube searches send the query to another app. Voice cannot unlock Android, interpret arbitrary video results or carry out general multi-step requests. Media players decide whether to accept playback controls.

## 0.2.0-alpha01 - 2026-12-26

The first live Android client added push-to-talk via the system recognizer, a keyboard fallback, exact-label controls, app launching, navigation, web search, empty-field dictation and a time-limited review. The APK includes the desktop gesture guard and the English and French control vocabularies.

## 0.1.0 demo

A separate permission-free sample app demonstrates approval, expiry, cancellation and a changed target on a fictitious note.
