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


def check_uid_disabled():
    label = "UID check blocked in Superuser"
    find(label)
    root = ET.parse(OUT / "last.xml")
    disabled = any(
        node.get("package") == PACKAGE and node.get("enabled") == "false"
        and any(child.get("text") == label for child in node.iter())
        for node in root.iter("node")
    )
    if not disabled:
        raise AssertionError("UID button is labeled blocked but still enabled")
    print("UID button disabled", flush=True)


def check_blocks():
    tap("Superuser")
    tap("Block both diagnostics")
    find("Check root access · Blocked")
    find("Scan module folders · Blocked")
    screenshot("blocked")
    tap("Close")
    check_uid_disabled()
    adb("shell", "am", "force-stop", PACKAGE)
    adb("shell", "am", "start", "-W", "-n", PACKAGE + "/.MainActivity")
    check_uid_disabled()
    tap("Superuser")
    find("Scan module folders · Blocked")
    tap("Unblock · Check root access")
    find("Check root access · Ask each time")
    find("Scan module folders · Blocked")
    screenshot("independent-unblock")
    tap("Close")
    tap("Check root access")
    find("Allow once")
    tap("Deny")
    find("Request canceled or expired. No command sent.")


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
    tap("Run recovery self-test")
    find("Recovery self-test passed")
    screenshot("recovery-self-test")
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
    check_blocks()


if __name__ == "__main__":
    try:
        main()
    except Exception:
        screenshot("failure")
        (OUT / "crash.txt").write_bytes(adb("logcat", "-b", "crash", "-d"))
        raise
