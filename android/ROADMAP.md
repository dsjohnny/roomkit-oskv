# Android roadmap

This is the plan for the independent Android fork. It borrows the review loop from [OSKV](../docs/architecture.md), the practice of documenting changes in [release notes](CHANGELOG.md) and the [supervised checks](../docs/validation.md). It makes no commitments on behalf of the upstream project.

**First use case.** On an unlocked Galaxy S10, start a local session, put the phone on a stand and say “OK RoomKit”. Open an app, go back, adjust playback and return home without reaching for the screen. A bystander, TV or recording can issue commands. A wake phrase is not proof of identity.

## Milestones

| Stage | What a tester should be able to do | Evidence required to move on |
| --- | --- | --- |
| Demo | Approve or reject a proposed tap offline with no device permissions | Sample note, cancellation, stale target and expiry tests |
| Voice alpha 1 | Talk or type on demand, then review one action | Desktop Rust guard, Kotlin tests and Android 12 emulator tap and simulated recognition |
| Hands-free alpha 2 | Start an opt-in French session, wake locally, confirm by voice, chain commands and stop | Build from a clean checkout, unit and emulator checks, then the [S10 protocol](TESTING.md) |
| Everyday commands alpha 3 | Review calls and SMS drafts, set timers and alarms, ask for a route, hear time, date and battery | Verify the recipient, opt-in, draft, microphone release and receiving apps with the [S10 checklist](TESTING.md) |
| RoomKit wake alpha 4 | Choose a local RoomKit wake phrase and sensitivity or select the previous Vosk listener | Verify JNI, model integrity and repeat the [A/B protocol](TESTING.md) on the S10 |
| Device beta | Use the phone in quiet and with background speech. Recover from calls, rotation and a busy microphone | Publish aggregate wake, latency, stability and power results. Fix every unintended action before expanding access |
| Assistant preview | Optionally invoke Voice as the Android assistant on a supported test device | Explicit system selection, clean opt-out, no lock-screen actions. Keep the standalone mode available |
| Guided tasks | Resolve a visible result by label or position, then perform a second requested step | New observation after every step. Stop on UI changes, private fields or uncertain effects. Compare a local approach with an optional provider behind separate consent |
| Upstream proposal | Reproduce a short French and English demo from a clean checkout | Independent reviewer, notices, reproducible inputs, [release checks](RELEASING.md) and a written list of limitations |

Stages are gated by evidence. Android release numbers are independent of the desktop version. The current target is **RoomKit wake alpha 4**. Physical acceptance and an upstream discussion are pending.

## Device beta acceptance targets

Run the same build with the same speaker and distance. Keep the original results alongside any retest. These are engineering targets, not measured performance.

* At least 18 successful wakes in 20 attempts at one metre in a quiet room. Log misses and the delay to the ready cue. Target a median below two seconds.
* At least 18 correct outcomes in 20 command trials. Count a refusal separately from a wrong action. Any wrong action blocks promotion.
* No unrequested action during 30 minutes of conversation or media. Count each false wake even if no action follows.
* No microphone capture after stop, screen lock or service removal. No stale approval after cancellation, interruption or a target change.
* Compare two 30-minute runs at fixed brightness and volume, with and without listening. Record battery change and heating before setting a power budget. Test the actual S10 and a recent Android version.

## Candidates after S10 validation

1. Correct a draft before opening Messages. Try *recommence*, *ajoute* and *annule*. The previous message and approval must be invalidated when editing.
2. Offer a flashlight command with a reliable off switch and clear behavior when the camera is busy.
3. Save a few local route shortcuts such as *maison*. Always show the actual destination before passing it to Maps.
4. Compose a calendar event in the calendar app with an explicit date and time. Leave saving to the user.

These are proposals. None of these four workflows ships in alpha 4.

## Contribution boundaries

Keep the desktop build unchanged. Do not collect transcripts or screenshots for metrics. Use synthetic data for shared evidence. Keep credentials, purchases, message submission and unlocking under the user's direct control. Any future model connection must describe exactly what leaves the device, with an off switch and separate tests.

No release tag, issue or pull request is sent upstream by this roadmap. The fork owner decides when to share the work.
