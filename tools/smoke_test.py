#!/usr/bin/env python3
"""Uses a finished APK the way its owner would, on an emulator or a phone that has no vault yet.

    python3 tools/smoke_test.py app/build/outputs/apk/release/app-release.apk

The other tests run before the build leaves out what it takes to be unused, and it can be wrong about that. This one runs
on the very file that people will install. It needs only Python and adb. It removes the app from the phone when it is
done, and stops at the beginning if there is one already, because removing it would take the vault with it.
"""

import argparse
import re
import struct
import subprocess
import sys
import time
import xml.etree.ElementTree as ElementTree

APP = "dev.lockfolio.app"
NAME = "Lockfolio"
PASSWORD = "correct-horse-battery"
TITLE = "Cabin"
NOTE = "routerintheattic"


def says(node):
    return node.get("text") or node.get("content-desc")


class Phone:
    def __init__(self, serial, patience):
        self.adb = ["adb", *(["-s", serial] if serial else [])]
        self.patience = patience
        self.closed = 0

    def run(self, *command, check=True):
        done = subprocess.run([*self.adb, *command], capture_output=True, text=True, errors="replace", timeout=600)
        if check and done.returncode != 0:
            raise SystemExit(f"{' '.join(command)} failed: {done.stdout}{done.stderr}")
        return done.stdout

    def shell(self, command, check=True):
        return self.run("shell", command, check=check)

    def nodes(self):
        """What is on the screen, as a screen reader gets it."""
        dump = self.run("exec-out", "uiautomator dump /dev/tty", check=False)
        start, end = dump.find("<?xml"), dump.rfind("</hierarchy>")
        # While something moves, there is no dump.
        if start < 0 or end < 0:
            return []
        return list(ElementTree.fromstring(dump[start:end + len("</hierarchy>")]).iter("node"))

    def first(self, matches, what):
        """The first thing on the screen that [matches]. Gives up at once when the app has crashed or hangs."""
        end = time.monotonic() + self.patience
        while True:
            nodes = self.nodes()
            node = next(filter(matches, nodes), None)
            if node is not None:
                return node
            seen = [says(node) for node in nodes if says(node)]
            hanging = [text for text in seen if text.endswith("isn't responding")]
            crashes = self.crashes()
            if crashes or any(NAME in text for text in hanging) or time.monotonic() > end:
                raise SystemExit(f"Waited for {what}, but there was only {seen}\n{crashes}")
            if hanging:
                # A slow emulator says this about parts of Android, and that has nothing to do with the app. They start again
                # when they are closed. "Wait" would bring the question back, because the home screen hears of that tap as well.
                for node in nodes:
                    if says(node) == "Close app":
                        self.press(node)
                        self.closed += 1
            time.sleep(0.5)

    def wait(self, *texts):
        return self.first(lambda node: says(node) in texts, " or ".join(texts))

    def field(self, label, is_ready=lambda text: True, what=""):
        """The text field with this label, once its text [is_ready]. The label is a part of the field."""
        return self.first(
            lambda node: node.get("class") == "android.widget.EditText" and label in map(says, node.iter("node")) and is_ready(node.get("text")),
            what + label)

    def press(self, node):
        left, top, right, bottom = map(int, re.findall(r"-?\d+", node.get("bounds")))
        self.shell(f"input tap {(left + right) // 2} {(top + bottom) // 2}")

    def tap(self, *texts):
        self.press(self.wait(*texts))

    def type(self, label, text):
        for attempt in range(3):
            self.press(self.field(label))
            if attempt:
                self.shell("input keyevent KEYCODE_MOVE_END" + " KEYCODE_DEL" * len(text))
            closed = self.closed
            # In pieces, because Android 8 drops the end of a text that a slow emulator needs more than ten seconds for.
            for start in range(0, len(text), 8):
                self.shell(f"input text {text[start:start + 8]}")
            # A slow emulator is still busy with it, and whatever comes next would overtake the last letters.
            self.field(label, lambda typed: len(typed) >= len(text) or self.closed > closed, f"{len(text)} characters in ")
            if self.closed == closed:
                break
            # Android had something to say in the meantime, and some of the letters went there.
        # The keyboard would cover what comes next.
        if "mInputShown=true" in self.shell("dumpsys input_method"):
            self.shell("input keyevent KEYCODE_BACK")

    def open(self):
        self.shell(f"am start -W -n {APP}/.ui.MainActivity")

    def leave(self):
        """Goes to the home screen. Android takes a moment until the app is really off the screen, and whoever is back before that has not left it."""
        self.shell("input keyevent KEYCODE_HOME")
        end = time.monotonic() + self.patience
        while not re.search(rf"Hist +#\d+: ActivityRecord{{\S+ \S+ {APP}/(?:(?!Hist +#).)*?\bstate=STOPPED", self.shell("dumpsys activity activities"), re.S):
            if time.monotonic() > end:
                raise SystemExit("The app did not leave the screen")
            time.sleep(0.5)

    def screenshot(self):
        """The middle of the screen, without the bars of Android. Android 8 makes none at all of a protected window."""
        picture = subprocess.run([*self.adb, "exec-out", "screencap"], capture_output=True, timeout=600).stdout
        if len(picture) < 12:
            return b""
        width, height = struct.unpack("<II", picture[:8])
        # Four bytes for each pixel, after a header that is not always as long.
        row = width * 4
        return picture[-row * height:][row * (height // 4):row * (height * 3 // 4)]

    def crashes(self):
        log = self.run("logcat", "-d", "-b", "crash", check=False)
        return log if APP in log else ""


def main():
    options = argparse.ArgumentParser(description=__doc__.split("\n")[0])
    options.add_argument("apk")
    options.add_argument("--serial", help="which phone, if there are several")
    options.add_argument("--patience", type=int, default=60, help="how many seconds to wait for a screen")
    options = options.parse_args()
    phone = Phone(options.serial, options.patience)

    if f"package:{APP}" in phone.shell(f"pm list packages {APP}").split():
        raise SystemExit("The app is on this phone already. Remove it first, if nothing in it matters.")
    phone.run("logcat", "-c", check=False)
    phone.run("install", options.apk)
    try:
        use(phone)
    finally:
        phone.run("uninstall", APP, check=False)


def use(phone):
    def step(text):
        print(f"{time.strftime('%X')}  {text}", flush=True)

    if not phone.screenshot():
        raise SystemExit("This phone does not take screenshots, so it cannot be tried whether the app prevents them")

    step("Setting up a vault")
    phone.open()
    phone.tap("Get started")
    phone.type("Master password", PASSWORD)
    phone.type("The same once more", PASSWORD)
    phone.tap("Continue")
    phone.tap("I understand that a forgotten password cannot be reset")
    phone.tap("Create my vault")
    if says(phone.wait("Add a document", "Not now")) == "Not now":
        phone.tap("Not now")

    step("Adding a note")
    phone.tap("Add a document")
    phone.tap("Secure note")
    phone.type("Title", TITLE)
    phone.type("Note", NOTE)
    phone.tap("Save")
    phone.wait("Edit")

    step("Taking a screenshot, which should show nothing")
    picture = phone.screenshot()
    # Red, green and blue. The fourth byte says how solid a pixel is.
    if any(picture[colour::4].strip(b"\0") for colour in range(3)):
        raise SystemExit("Other apps can take pictures of the vault")

    step("Leaving, and coming back with a wrong password")
    phone.leave()
    phone.open()
    phone.type("Master password", "wrong-horse-battery")
    phone.tap("Unlock")
    phone.wait("This is not the right password")

    step("Ending the app, and coming back with the right one")
    phone.shell(f"am force-stop {APP}")
    phone.open()
    phone.type("Master password", PASSWORD)
    phone.tap("Unlock")
    phone.tap("Secure notes")
    phone.tap(TITLE)
    phone.wait(NOTE)

    crashes = phone.crashes()
    if crashes:
        raise SystemExit(crashes)
    step("Everything works")


if __name__ == "__main__":
    sys.exit(main())
