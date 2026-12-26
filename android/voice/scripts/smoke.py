#!/usr/bin/env python3
"""Exercise the demo, voice and speech fixture debug APKs on a disposable English API 31 CI emulator only."""

import os
import re
import shlex
import subprocess
import time

BASE = "io.github.dsjohnny.oskv"
VOICE = BASE + ".voice"
DEMO = BASE + ".demo"
FIXTURE = BASE + ".voicefixture"
RECOGNIZER = FIXTURE + "/.FixtureRecognizer"
SERVICE = f"{VOICE}/{BASE}.OskvService"
HOME = f"{VOICE}/{BASE}.VoiceHome"
INPUT = f"{VOICE}/{BASE}.VoiceInputActivity"
NOTES = f"{DEMO}/{BASE}.MainActivity"


def adb(*args):
    return subprocess.check_output(["adb", *args], text=True, timeout=20).strip()


class Emulator:
    def __init__(self):
        if os.environ.get("CI") != "true":
            raise RuntimeError("Only run this smoke test in disposable CI.")
        self.serial = adb("get-serialno")
        if not re.fullmatch(r"emulator-\d+", self.serial):
            raise RuntimeError("Expected an Android Emulator serial.")
        if not any(self.shell("getprop", prop) == "1" for prop in ("ro.kernel.qemu", "ro.boot.qemu")):
            raise RuntimeError("Missing emulator property. Refusing all changes.")
        if self.shell("getprop", "ro.build.version.sdk") != "31":
            raise RuntimeError("The test expects the API 31 emulator.")
        if self.shell("am", "get-current-user") != "0":
            raise RuntimeError("Expected a fresh single-user emulator.")
        for package in (VOICE, DEMO, FIXTURE):
            if not self.shell("pm", "path", package).startswith("package:"):
                raise RuntimeError(f"Install the debug APK for {package} first.")

    def shell(self, *args):
        return adb("-s", self.serial, "shell", shlex.join(map(str, args)))

    def resumed(self, component):
        result = self.shell("dumpsys", "activity", "activities")
        return any(component in line for line in result.splitlines()
                   if re.search(r"(?:mResumedActivity|topResumedActivity)[:=]", line))

    def start(self, component):
        self.shell("am", "start", "-W", "-n", component)
        wait("starting " + component, lambda: self.resumed(component))

    def window(self, name):
        # UI Automator's default connection can suspend the service under test.
        # Read only framework geometry. Never save a screenshot or a view dump.
        dump = self.shell("dumpsys", "window", "windows")
        for block in re.split(r"(?m)^\s*Window #\d+ ", dump)[1:]:
            if f"u0 {name}}}" not in block.splitlines()[0] or "mHasSurface=true" not in block:
                continue
            frame = re.search(r"(?:\bframe|mFrame)=\[(-?\d+),(-?\d+)]\[(-?\d+),(-?\d+)]", block)
            if frame:
                left, top, right, bottom = map(int, frame.groups())
                if right > left and bottom > top:
                    return left, top, right, bottom
        return None

    def button_count(self, component):
        dump = self.shell("dumpsys", "activity", "top")
        for block in re.split(r"(?m)^\s*ACTIVITY ", dump)[1:]:
            if block.startswith(component + " "):
                return len(re.findall(r"android\.widget\.Button\{\S+ V", block))
        return 0

    def command(self, density, typed=None):
        wait("the demo in front", lambda: self.resumed(NOTES))
        left, top, right, bottom = wait("the voice bubble", lambda: self.window("OSKV bubble"))
        x, y = (left + right) // 2, (top + bottom) // 2
        if typed is not None:
            self.shell("input", "swipe", x, y, x, y, 900)
            wait("keyboard entry", lambda: self.resumed(INPUT) and self.button_count(INPUT) == 3)
            self.shell("input", "text", typed.replace(" ", "%s"))
            self.shell("input", "keyevent", "KEYCODE_ENTER")
        else:
            # Exercise Android SpeechRecognizer, never the device's real recognition engine.
            if self.shell("settings", "get", "secure", "voice_recognition_service") != RECOGNIZER:
                raise RuntimeError("The test recognizer is not selected.")
            self.shell("input", "tap", x, y)
            wait("the voice input activity", lambda: self.resumed(INPUT))
            wait("the fixture binding", lambda: "FixtureRecognizer" in
                 self.shell("dumpsys", "activity", "services", FIXTURE))
        box = wait("gesture review", lambda: self.window("OSKV review"))
        if not self.resumed(NOTES) or self.window("OSKV review") != box:
            raise RuntimeError("The target or approval window changed before confirmation.")
        left, top, right, bottom = box
        # The lower row has Cancel on the left and Approve on the right.
        x = left + (right - left) * 3 // 4
        y = bottom - round(42 * density / 160)
        if not (left < x < right and top < y < bottom):
            raise RuntimeError("Invalid approval window bounds.")
        self.shell("input", "tap", x, y)
        wait("dismissal of the review", lambda: self.window("OSKV review") is None)


def wait(description, condition, timeout=15):
    until = time.monotonic() + timeout
    while time.monotonic() < until:
        result = condition()
        if result:
            return result
        time.sleep(0.25)
    raise RuntimeError("Timed out waiting for " + description)


def main():
    device = Emulator()
    settings = ("enabled_accessibility_services", "accessibility_enabled", "voice_recognition_service")
    previous = [device.shell("settings", "get", "secure", key) for key in settings]
    if previous[0] not in ("", "null") or previous[1] not in ("0", "null"):
        raise RuntimeError("Refusing to replace existing accessibility settings.")
    density = int(device.shell("wm", "density").split()[-1])
    launcher = device.shell("cmd", "package", "resolve-activity", "--brief",
                            "-a", "android.intent.action.MAIN",
                            "-c", "android.intent.category.HOME").splitlines()[-1]
    if "/" not in launcher or launcher.startswith("android/"):
        raise RuntimeError("No default home app on this emulator.")
    device.start(HOME)
    wait("voice home controls", lambda: device.button_count(HOME) > 0)
    print("Voice home launched.", flush=True)
    try:
        device.shell("settings", "put", "secure", settings[0], SERVICE)
        device.shell("settings", "put", "secure", settings[1], "1")
        device.start(NOTES)
        wait("the sample note", lambda: device.button_count(NOTES) == 1)
        device.command(density, typed="tap propose a gesture")
        # Approve, Cancel, and Simulate a target change replace Propose a gesture.
        wait("the demo's three review controls", lambda: device.button_count(NOTES) == 3)
        print("A confirmed tap changed the demo.", flush=True)
        device.shell("settings", "put", "secure", settings[2], RECOGNIZER)
        device.command(density)
        wait("the emulator launcher", lambda: device.resumed(launcher))
        print("A simulated French recognition result reached Home after approval.", flush=True)
    finally:
        # Undo the engine selection, unbind the service, then restore its master switch.
        for index in (2, 0, 1):
            key, value = settings[index], previous[index]
            if value == "null":
                device.shell("settings", "delete", "secure", key)
            else:
                device.shell("settings", "put", "secure", key, value)
        wait("removal of the voice bubble", lambda: device.window("OSKV bubble") is None)


if __name__ == "__main__":
    main()
