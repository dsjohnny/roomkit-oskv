# Preparing an Android test build

Only the Android fork owner distributes preview builds. These steps do not change upstream desktop publishing.

## Before packaging

1. Review the [changes](CHANGELOG.md), [trust boundaries](DESIGN.md) and [roadmap](ROADMAP.md). Document any change to permissions, network behavior, confirmation, model inputs or data retention.
2. Increment the Android version code and name together. Check the Gradle wrapper, NDK and Rust pins, model archive, speech libraries, licenses and SHA-256 values. Compare dependency changes against their original distributions.
3. Build from a clean checkout using [the build guide](README.md#build-from-a-clean-checkout). Run both test suites, lint, packaging, native tests and the Android 12 emulator workflow on the candidate commit. The microphone fixture belongs only on the isolated CI emulator.
4. The public artifact contains the permission-free demo and its checksum. Verify it separately. Inspect the privately built Voice test APK in its output directory on Linux.

```sh
tools="$ANDROID_HOME/build-tools/35.0.0"
sha256sum voice-debug.apk
"$tools/apksigner" verify --verbose --print-certs voice-debug.apk
"$tools/zipalign" -c -P 16 4 voice-debug.apk
"$tools/aapt" dump permissions voice-debug.apk
unzip -Z1 voice-debug.apk | grep -E '^(lib/|assets/)'
```

Check both 64-bit ABIs for the standard build, or ARM64 only for Lab. Each ABI needs six libraries. Verify both control vocabularies, notices, the Vosk archive and the four Kroko files. The only allowed permission names are listed in the [workflow](../.github/workflows/android.yml). Reject credentials, keystores, recordings, test speech services and local paths in deliverables.

## Distribution and rollback

Kroko legacy ONNX weights are restricted to noncommercial use. No Voice APK is attached to the public workflow. Clear redistribution rights before any wider release. CI creates a fresh debug signer. A separately built APK can be signed with a different development key. Compare signer certificates before attempting an in-place update. Never commit signing material. Share a build with its exact source revision, APK hash, channel, known issues and test results. A debug binary is for testing only. Do not tag an upstream desktop version.

Test first install and upgrade separately. Confirm hands-free mode is off on launch after an upgrade. Run the [physical protocol](TESTING.md) on the same APK. Stop distribution on unintended actions or a microphone that survives shutdown. Disable the accessibility service and remove the test build before reinstalling a previously trusted version if needed. Removing Voice deletes its local settings, encrypted favorites and extracted speech model.

## Before proposing upstream

Require the measured results listed in the roadmap. Keep Android patches separate from desktop release tooling. Summarize device coverage, unsupported screens, model provenance and outstanding issues. Follow [CONTRIBUTING.md](../CONTRIBUTING.md) and let the fork owner initiate the discussion.
