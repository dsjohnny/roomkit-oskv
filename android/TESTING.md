# Test the Android preview

Run the [local build and checks](README.md#build-from-a-clean-checkout) before testing a device. Unit tests use a controlled clock, so they check both sides of the deadline without sleeping. They check the state machine, not Android rendering or touch events.

## First physical test

Use a spare Galaxy S10 with Android 9 or later and fictitious data. Record the model variant, Android version, One UI version, build commit and interface language. Leave accessibility, screen recording and microphone permissions off. This app must work in airplane mode and must never ask for a permission.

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
