"""Exercise only rootless screens on a disposable CI emulator."""
from pathlib import Path
import re
import subprocess
import time
import xml.etree.ElementTree as ET

OUT = Path("build/navigation")
PACKAGE = "com.victorious.victorroot"


def adb(*args):
    return subprocess.check_output(["adb", *args], timeout=60)


def screenshot(name):
    (OUT / (name + ".png")).write_bytes(adb("exec-out", "screencap", "-p"))


def find(label):
    for _ in range(5):
        time.sleep(0.6)
        try:
            adb("shell", "uiautomator", "dump", "/sdcard/navigation.xml")
            xml = adb("exec-out", "cat", "/sdcard/navigation.xml")
            (OUT / "last.xml").write_bytes(xml)
            root = ET.fromstring(xml)
        except (ET.ParseError, subprocess.CalledProcessError):
            continue
        for node in root.iter("node"):
            if node.get("package") == PACKAGE and node.get("text") == label:
                print("Found", label, flush=True)
                return node
    raise AssertionError("Missing visible label " + label)


def tap(label):
    node = find(label)
    x, y, right, bottom = map(int, re.findall(r"-?\d+", node.attrib["bounds"]))
    assert right > x and bottom > y, label
    adb("shell", "input", "tap", str((x + right) // 2), str((y + bottom) // 2))


def main():
    OUT.mkdir(parents=True, exist_ok=True)
    adb("shell", "wm", "density", "280")
    adb("install", "-r", "app/build/outputs/apk/debug/app-debug.apk")
    adb("shell", "am", "start", "-W", "-n", PACKAGE + "/.MainActivity")
    find("SUPERUSER CHECK")
    screenshot("dashboard")
    tap("Superuser")
    find("Close")
    screenshot("local-approvals")
    tap("Close")
    tap("Root installer")
    find("Root method")
    for name, expected in [
        ("KernelSU", "KernelSU-V · Loadable module"),
        ("APatch", "APatch configuration"),
        ("Magisk", "Preparation only · No patching, unlocking or flashing"),
    ]:
        tap(name)
        find(expected)
        if name == "Magisk":
            find("This path checks raw boot or init_boot images with a ramdisk. Recovery, vendor_boot and Samsung AP packages need separate handling.")
        screenshot(name)
    adb("shell", "input", "keyevent", "BACK")
    find("SUPERUSER CHECK")


if __name__ == "__main__":
    try:
        main()
    except Exception:
        screenshot("failure")
        (OUT / "crash.txt").write_bytes(adb("logcat", "-b", "crash", "-d"))
        raise
