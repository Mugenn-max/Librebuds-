#!/usr/bin/env python3
"""Drive the simulation package on a dedicated emulator; retain screenshots and failure evidence."""

import argparse
import os
from pathlib import Path
import re
import subprocess
import time
import xml.etree.ElementTree as ET

PACKAGE = "org.librebuds.simulation"
COMPONENT = PACKAGE + "/org.librebuds.MainActivity"


class Driver:
    def __init__(self, adb, port, serial, artifacts):
        if not re.fullmatch(r"emulator-\d+", serial):
            raise ValueError("A dedicated emulator serial is required")
        self.command = [adb, "-P", str(port), "-s", serial]
        self.artifacts = artifacts

    def adb(self, *args, timeout=30):
        return subprocess.run(
            [*self.command, *args], capture_output=True, check=True, timeout=timeout,
        ).stdout

    def launch(self, scenario="STANDARD"):
        self.adb("shell", "am", "force-stop", PACKAGE)
        self.adb("shell", "am", "start", "-W", "-n", COMPONENT, "--es", "scenario", scenario)

    def dump(self):
        self.adb("shell", "uiautomator", "dump", "/sdcard/librebuds-window.xml")
        return self.adb("exec-out", "cat", "/sdcard/librebuds-window.xml")

    def nodes(self):
        tree = ET.fromstring(self.dump())
        self.parents = {child: parent for parent in tree.iter("node") for child in parent}
        return list(tree.iter("node"))

    def find(self, text, nodes, **attributes):
        expected = " ".join(text.split()).casefold()
        for node in sorted(nodes, key=lambda candidate: candidate.get("clickable") != "true"):
            for field in ("text", "content-desc"):
                raw = node.get(field, "")
                candidates = [raw, *raw.splitlines(), *raw.split(", ")]
                if not any(" ".join(value.split()).casefold() == expected for value in candidates):
                    continue
                # Compose exports the label and a radio control's state on separate nodes.
                control = node
                while control.get("clickable") != "true" and control.get("checkable") != "true":
                    parent = self.parents.get(control)
                    if parent is None or parent.get("scrollable") == "true":
                        break
                    control = parent
                if control.get("clickable") != "true" and control.get("checkable") != "true":
                    control = node
                actual = control.attrib.copy()
                if actual.get("checked") == "true":
                    actual["selected"] = "true"
                if all(actual.get(key) == value for key, value in attributes.items()):
                    return control
        return None
    def wait(self, text, timeout=20):
        deadline = time.monotonic() + timeout
        while time.monotonic() < deadline:
            nodes = self.nodes()
            node = self.find(text, nodes)
            if node is not None:
                return node
        visible = [node.get("text") for node in nodes if node.get("text")]
        raise AssertionError(f"Expected {text!r}. Visible: {visible}")

    def tap_node(self, node):
        if node.get("enabled") != "true":
            raise AssertionError(f"Control is disabled: {node.get('text')}")
        left, top, right, bottom = map(int, re.findall(r"\d+", node.get("bounds", "")))
        self.adb("shell", "input", "tap", str((left + right) // 2), str((top + bottom) // 2))

    def tap(self, text):
        self.tap_node(self.wait(text))

    def scroll_to(self, text, **attributes):
        for direction in (1, -1):
            previous = None
            for _ in range(5):
                nodes = self.nodes()
                node = self.find(text, nodes, **attributes)
                if node is not None:
                    return node
                visible = tuple((node.get("text"), node.get("bounds")) for node in nodes)
                if visible == previous:
                    break
                previous = visible
                region = next((node for node in nodes if node.get("scrollable") == "true"), None)
                if region is None:
                    time.sleep(0.25)
                    continue
                left, top, right, bottom = map(int, re.findall(r"\d+", region.get("bounds", "")))
                x = str((left + right) // 2)
                edges = [bottom - 60, top + 60][::direction]
                self.adb("shell", "input", "swipe", x, str(edges[0]), x, str(edges[1]), "330")
        raise AssertionError(f"Could not scroll to {text!r}")

    def screenshot(self, name):
        (self.artifacts / f"{name}.png").write_bytes(self.adb("exec-out", "screencap", "-p"))

    def diagnose(self):
        for filename, action in (
            ("failure.png", lambda: self.adb("exec-out", "screencap", "-p")),
            ("window.xml", self.dump),
            ("logcat.txt", lambda: self.adb("logcat", "-d", "-t", "500")),
        ):
            try:
                (self.artifacts / filename).write_bytes(action())
            except (subprocess.SubprocessError, OSError):
                pass


def exercise(driver):
    driver.launch()
    driver.tap("Device")
    driver.tap("Baseus Bass EP10 Pro")
    driver.wait("Settings read from the earbuds.")
    driver.scroll_to("Firmware · 1.2.23")
    driver.screenshot("device")
    driver.tap("Home")
    for reading in ("80%", "100%", "90%"):
        driver.wait(reading)
    driver.screenshot("home")
    driver.tap("Transparency")
    driver.wait("Verified on the earbuds: Transparency.")
    driver.tap("ANC")
    driver.tap("ANC profile · Choose")
    driver.tap("Adaptive")
    driver.wait("Verified on the earbuds: Adaptive.")
    assert driver.find("Apply intensity", driver.nodes()) is None
    driver.tap("ANC profile · Adaptive")
    driver.tap("Customizable")
    driver.tap_node(driver.scroll_to("Apply intensity"))
    driver.wait("Verified on the earbuds: Custom 1.")

    driver.tap("Sound")
    driver.tap_node(driver.scroll_to("Cinema"))
    driver.wait("Verified spatial audio: Cinema.")
    driver.tap_node(driver.scroll_to("Choose preset"))
    driver.tap("Deep Bass")
    driver.wait("Spatial audio is on")
    driver.screenshot("eq-conflict")
    driver.tap("Cancel")
    driver.scroll_to("Cinema", selected="true")
    driver.scroll_to("Baseus Classic")
    driver.tap_node(driver.scroll_to("Choose preset"))
    driver.tap("Deep Bass")
    driver.tap("Turn off and apply")
    driver.wait("Verified on the earbuds: Deep Bass.")
    driver.screenshot("sound")
    driver.tap_node(driver.scroll_to("Customizable EQ"))
    driver.tap("New profile")
    driver.wait("Edit curve")
    driver.screenshot("equalizer")
    driver.tap("Close")

    latency = driver.scroll_to("Low Latency Mode")
    assert latency is not None
    latency_switch = next(node for node in driver.nodes()
                          if node.get("content-desc") == "Low Latency Mode")
    driver.tap_node(latency_switch)
    driver.wait("Low Latency Mode is on.")
    driver.scroll_to("LDAC")
    ldac_switch = next(node for node in driver.nodes() if node.get("content-desc") == "LDAC")
    driver.tap_node(ldac_switch)
    driver.tap("Continue")
    driver.wait("Verified LDAC on.")
    assert driver.scroll_to("Music").get("enabled") == "false"
    driver.scroll_to("LDAC")
    ldac_switch = next(node for node in driver.nodes() if node.get("content-desc") == "LDAC")
    driver.tap_node(ldac_switch)
    driver.tap("Continue")
    driver.wait("Verified LDAC off.")

    driver.tap("Gestures")
    driver.tap("Right")
    driver.tap_node(driver.scroll_to("Single tap\nNone  ▾"))
    driver.tap("Play / pause")
    driver.wait("Verified gesture: Play / pause.")
    driver.screenshot("gestures")

    driver.launch("FIRST_CONNECT_FAILURE")
    driver.wait("Settings read from the earbuds.")
    driver.scroll_to("Active level 1")
    driver.tap("Gestures")
    driver.tap("Right")
    driver.scroll_to("Single tap\nPlay / pause  ▾")

    driver.launch("MISSING_CASE")
    driver.wait("Settings read from the earbuds.")
    driver.wait("80%")
    driver.wait("Unavailable")
    driver.screenshot("partial-battery")

    driver.launch("CONNECTION_FAILURE")
    driver.wait("Couldn’t connect. Close the Baseus app and try again.")
    driver.screenshot("connection-failure")

    driver.launch("STALLED_READ")
    driver.wait("Read timed out. Make sure the earbuds are awake and nearby.")
    driver.screenshot("timeout")

    driver.adb("shell", "cmd", "uimode", "night", "yes")
    driver.launch()
    driver.wait("Settings read from the earbuds.")
    driver.screenshot("home-dark")
    driver.adb("shell", "wm", "size", "720x1280")
    driver.adb("shell", "wm", "density", "320")
    driver.launch()
    driver.wait("Settings read from the earbuds.")
    driver.screenshot("home-compact-dark")
    driver.tap("Sound")
    driver.scroll_to("Low Latency Mode")
    driver.screenshot("sound-compact-dark")
    driver.tap_node(driver.scroll_to("Customizable EQ"))
    driver.tap("New profile")
    driver.wait("Edit curve")
    driver.wait("Save")
    driver.screenshot("equalizer-compact-dark")


def visual_review(driver):
    driver.adb("shell", "wm", "size", "720x1280")
    driver.adb("shell", "wm", "density", "320")
    driver.adb("shell", "cmd", "uimode", "night", "yes")
    driver.launch()
    driver.tap("Device")
    driver.tap("Baseus Bass EP10 Pro")
    driver.wait("Settings read from the earbuds.")
    driver.screenshot("device-dark")
    driver.tap("Home")
    driver.wait("80%")
    driver.screenshot("home-dark")
    driver.tap("Sound")
    driver.screenshot("sound-dark")
    driver.tap_node(driver.scroll_to("Customizable EQ"))
    driver.tap("New profile")
    driver.wait("Edit curve")
    driver.screenshot("equalizer-dark")
    driver.tap("Close")
    driver.tap("Gestures")
    driver.wait("Left earbud")
    driver.screenshot("gestures-dark")
    driver.scroll_to("Call controls")
    driver.screenshot("call-controls-dark")


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--adb", required=True)
    parser.add_argument("--adb-port", type=int, required=True)
    parser.add_argument("--serial", required=True)
    parser.add_argument("--apk", type=Path, required=True)
    parser.add_argument("--artifacts", type=Path, required=True)
    args = parser.parse_args()
    args.artifacts.mkdir(parents=True, exist_ok=True)
    driver = Driver(args.adb, args.adb_port, args.serial, args.artifacts)
    if driver.adb("shell", "getprop", "ro.kernel.qemu").strip() != b"1":
        raise AssertionError("The ADB target did not identify itself as an emulator")
    try:
        driver.adb("install", "-r", str(args.apk), timeout=90)
        driver.adb("shell", "pm", "clear", PACKAGE)
        if os.environ.get("LIBREBUDS_VISUAL_REVIEW") == "1":
            visual_review(driver)
        else:
            exercise(driver)
    except (AssertionError, subprocess.SubprocessError, ET.ParseError, StopIteration):
        driver.diagnose()
        raise
    if os.environ.get("LIBREBUDS_VISUAL_REVIEW") == "1":
        print("Compact dark visual review captured")
    else:
        print("Simulated EP10 Pro UI scenarios passed")


if __name__ == "__main__":
    main()
