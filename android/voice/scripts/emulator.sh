#!/usr/bin/env bash
# GitHub-hosted CI only. No physical device or saved AVD should be used.
set -euo pipefail
[[ "${GITHUB_ACTIONS:-}" == true && "${RUNNER_ENVIRONMENT:-}" == github-hosted ]]
export PATH="$ANDROID_HOME/platform-tools:$ANDROID_HOME/emulator:$ANDROID_HOME/cmdline-tools/latest/bin:$PATH"
export ANDROID_AVD_HOME="$RUNNER_TEMP/avd"
mkdir -p "$ANDROID_AVD_HOME"
image='system-images;android-31;google_apis;x86_64'
sdkmanager "$image" "emulator" "platform-tools" >/dev/null
echo no | avdmanager create avd --name voice_ci --package "$image" --device pixel_4
if ! test -w /dev/kvm; then
    sudo chgrp "$(id -gn)" /dev/kvm
    sudo chmod g+rw /dev/kvm
fi
export ANDROID_SERIAL=emulator-5554
adb start-server
emulator -avd voice_ci -port 5554 -accel on -cores 2 -memory 2048 -no-window -no-snapshot \
  -no-boot-anim -no-audio -gpu swiftshader -no-metrics > "$RUNNER_TEMP/emulator.log" 2>&1 &
pid=$!
trap 'adb emu kill >/dev/null 2>&1 || true' EXIT
for n in {1..100}; do
    if ! kill -0 "$pid"; then tail -30 "$RUNNER_TEMP/emulator.log"; exit 1; fi
    if [[ "$(adb shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" == 1 ]]; then break; fi
    sleep 3
done
[[ "$(adb shell getprop sys.boot_completed | tr -d '\r')" == 1 ]]
adb shell input keyevent KEYCODE_WAKEUP
adb shell wm dismiss-keyguard
adb install packages/app-debug.apk
adb install packages/voice-debug.apk
adb shell pm grant io.github.dsjohnny.oskv.voice android.permission.RECORD_AUDIO
adb install -t -g voicefixture/build/outputs/apk/debug/voicefixture-debug.apk
python3 voice/scripts/smoke.py --hands-free
