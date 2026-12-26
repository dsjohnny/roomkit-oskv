# From an offline demo to a supervised Android client

## Current boundary

The demo contains one activity and an in-memory approval check. The activity supplies sample notes, renders the decision and owns cancellation. A tap can update a sample star. No data leaves the activity. No service is registered and there are no runtime permissions.

The sample note ID is local to this activity. It cannot identify a live Android window or prove what an external tap would do. Treat every label on a real screen as data. A label, model response or transcript must never approve a gesture.

## Proposed integration

1. **Share review semantics.** Start with a fixture that both the Rust and Kotlin tests consume. Cover a single approval, cancellation, timeout, interruption, a replaced proposal and a changed target. Consult the maintainers before extracting Rust code from the desktop workspace. Keep policy in OSKV, including the final human decision.
2. **Test a native adapter in isolation.** Use a separate sample app with a known button. Resolve a target from the visible app, window and control identity. Bind the proposal to a fresh screen revision and the intended effect. Recheck all of them immediately before acting. Stop on any mismatch, ambiguous control, secure window or unsupported target. No fallback to unverified coordinates. Keep reusable control primitives separate for discussion with [RoomKit Tools](https://github.com/roomkit-live/roomkit-tools).
3. **Add voice and a planner independently.** Begin with typed requests and recorded synthetic fixtures. Evaluate [RoomKit Providers](https://github.com/roomkit-live/roomkit-providers) on Android before selecting a native bridge. Document every input a provider would receive before enabling an opt-in connection. Provide a visible stop action. An interrupted or old response cannot resume the task.
4. **Validate on devices.** Run each new capability in English and French on a spare phone and a current Android emulator. Keep the offline demo permission-free. Review Android distribution rules and the data flow before enabling any service in a separate build.

## Contribution scope

Keep the desktop build unchanged while the platform boundary is under review. Propose the integration approach in an upstream issue before submitting live-control changes. Split patches by responsibility, include test evidence and describe any permission, consent, data flow or cancellation changes in the pull request. See [CONTRIBUTING.md](../CONTRIBUTING.md).
