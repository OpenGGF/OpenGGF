#!/usr/bin/env python3
"""Look at and drive OpenGGF on a connected Android phone or emulator over adb.

Purpose: repeat a hands-on check of the app (install, setup, play, menus,
crashes) without rediscovering what `adb shell input` can and cannot do to it.
Inputs: a running device with USB or wireless debugging on, and its serial.
Coordinates are screen pixels in the current rotation. Read them off a fresh
screenshot, because the controls are sized in millimetres and the menus move
between builds.
Origin: the 0.8 beta check on a Galaxy S21 Ultra (24 December 2026).
Procedure and limits: .agents/skills/android-device-control/SKILL.md

It refuses to touch or photograph the screen while the device is locked or
while another app is in front.
"""

import argparse
import html
import os
from pathlib import Path
import re
import shutil
import subprocess
import sys
import time

PACKAGES = "com.openggf.android"
# ApplicationExitInfo reasons that mean something went wrong.
BAD_EXITS = {"3": "low memory", "4": "crash", "5": "native crash", "6": "not responding",
             "7": "failed to start", "9": "used too many resources"}
DIRECTIONS = {"right": (1, 0), "left": (-1, 0), "up": (0, -1), "down": (0, 1)}
KEYS = {"right": "DPAD_RIGHT", "left": "DPAD_LEFT", "up": "DPAD_UP", "down": "DPAD_DOWN"}


def find_adb():
    sdk = Path(os.environ.get("ANDROID_HOME") or Path.home() / "Android/Sdk")
    adb = sdk / "platform-tools/adb"
    found = str(adb) if adb.is_file() else shutil.which("adb")
    if not found:
        raise RuntimeError(f"No adb in {adb} or on PATH. Set ANDROID_HOME to an SDK with platform-tools.")
    return found


def is_openggf(package):
    return package == PACKAGES or package.startswith(PACKAGES + ".")


def foreground(activities):
    """Package in front, from `dumpsys activity activities`, or an empty string."""
    match = re.search(r"(?:topResumedActivity|mResumedActivity)\S*?[=:]\s*ActivityRecord\{\S+ u\d+ ([^/\s]+)/",
                      activities)
    return match[1] if match else ""


def is_locked(trust, window):
    """True unless the device says it is unlocked. Falls back to the keyguard state."""
    match = re.search(r"\(current\).*?deviceLocked=(\d)", trust) or re.search(r"deviceLocked=(\d)", trust)
    if match:
        return match[1] != "0"
    match = re.search(r"(?:mShowingLockscreen|isKeyguardShowing|showing)=(true|false)", window)
    return not match or match[1] == "true"


def labels(xml):
    """Yield (x, y, text) centres for every labelled node in a uiautomator dump."""
    for node in re.findall(r"<node [^>]*>", xml):
        fields = dict(re.findall(r'([\w-]+)="([^"]*)"', node))
        text = fields.get("text") or fields.get("content-desc")
        edges = [int(value) for value in re.findall(r"-?\d+", fields.get("bounds", ""))]
        if text and len(edges) == 4:
            yield (edges[0] + edges[2]) // 2, (edges[1] + edges[3]) // 2, html.unescape(text)


def bad_exits(info):
    """Return one line for each crash, hang or kill recorded by `dumpsys activity exit-info`."""
    found = []
    for entry in re.split(r"ApplicationExitInfo #\d+:", info)[1:]:
        reason = re.search(r"\breason=(\d+)", entry)
        if reason and reason[1] in BAD_EXITS:
            when = re.search(r"timestamp=(\S+ \S+)", entry)
            process = re.search(r"process=(\S+)", entry)
            detail = re.search(r"description=(.*?) state=", entry, re.S)
            found.append(" ".join((when[1] if when else "unknown time", process[1] if process else "",
                                   BAD_EXITS[reason[1]] + ":", detail[1].strip() if detail else "")).strip())
    return found


def stick_script(x, y, direction, seconds, reach):
    """Press the pad, slide and hold. The app ignores a press that never moves."""
    dx, dy = (round(axis * reach) for axis in DIRECTIONS[direction])
    return "; ".join((f"input motionevent DOWN {x} {y}",
                      f"input motionevent MOVE {x + dx // 2} {y + dy // 2}",
                      f"input motionevent MOVE {x + dx} {y + dy}",
                      f"sleep {seconds}",
                      f"input motionevent UP {x + dx} {y + dy}"))


def key_script(names, ms):
    """Hold one key, or several together, as a hardware keyboard would."""
    keys = [KEYS.get(name, name.upper()) for name in names.lower().split("+")]
    if not all(re.fullmatch(r"[A-Z0-9_]+", key) for key in keys):
        raise ValueError(f"Unknown key in {names!r}")
    codes = " ".join(f"KEYCODE_{key}" for key in keys)
    return (f"input keycombination -t {ms} {codes}" if len(keys) > 1
            else f"input keyevent --duration {ms} {codes}")


class Device:
    def __init__(self, serial):
        self.command = [find_adb(), "-s", serial]

    def shell(self, command, timeout=60):
        return subprocess.run(self.command + ["shell", command], check=True, text=True,
                              capture_output=True, timeout=timeout).stdout

    def front(self):
        return foreground(self.shell("dumpsys activity activities"))

    def locked(self):
        return is_locked(self.shell("dumpsys trust"), self.shell("dumpsys window"))

    def require_unlocked(self):
        if self.locked():
            raise RuntimeError("The device is locked. Ask its owner to unlock it.")

    def require_app(self):
        self.require_unlocked()
        front = self.front()
        if not is_openggf(front):
            raise RuntimeError(f"{front or 'No app'} is in front, not OpenGGF. Nothing was sent or saved.")
        return front


def status(device, args):
    print("Model:", device.shell("getprop ro.product.model").strip(),
          "/ Android", device.shell("getprop ro.build.version.release").strip())
    print("Screen:", " / ".join(device.shell("wm size; wm density").split("\n")[:-1]))
    print("Locked:", "yes" if device.locked() else "no")
    front = device.front()
    # Naming the owner's other apps would say more than the check needs.
    print("In front:", front if is_openggf(front) else "another app")
    battery = device.shell("dumpsys battery")
    level, heat = (re.search(rf"\b{name}: (\d+)", battery) for name in ("level", "temperature"))
    if level and heat:
        print(f"Battery: {level[1]}%, {int(heat[1]) / 10:.1f} C")
    for line in device.shell(f"pm list packages --show-versioncode {PACKAGES}").splitlines():
        package = re.match(r"package:(\S+)", line)
        if package and is_openggf(package[1]):
            memory = re.search(r"TOTAL PSS:\s+(\d+)", device.shell(f"dumpsys meminfo {package[1]}"))
            print("Installed:", line.removeprefix("package:"),
                  f"(running, {int(memory[1]) // 1024} MB)" if memory else "(not running)")


def shot(device, args):
    device.require_app()
    picture = subprocess.run(device.command + ["exec-out", "screencap", "-p"], check=True,
                             capture_output=True, timeout=30).stdout
    args.output.parent.mkdir(parents=True, exist_ok=True)
    args.output.write_bytes(picture)
    print(args.output)


def show_labels(device, args):
    device.require_unlocked()
    path = "/data/local/tmp/openggf-labels.xml"
    try:
        device.shell(f"uiautomator dump {path}")
        found = [entry for entry in labels(device.shell(f"cat {path}")) if re.search(args.match, entry[2])]
    finally:
        device.shell(f"rm -f {path}")
    for x, y, text in found:
        print(x, y, text)
    if not found:
        print("No matching Android labels. The game draws its own menus, so use `shot` for those.", file=sys.stderr)


def hold(device, args):
    if args.android_dialog:
        device.require_unlocked()
    else:
        device.require_app()
    # A plain `input tap` can fall between two game updates, so hold for a moment.
    device.shell(f"input swipe {args.x} {args.y} {args.x + 1} {args.y} {args.ms}")


def drag(device, args):
    device.require_app()
    device.shell(f"input swipe {args.x} {args.y} {args.to_x} {args.to_y} {args.ms}")


def stick(device, args):
    device.require_app()
    reach = args.reach
    if reach is None:
        density = re.findall(r"density: (\d+)", device.shell("wm density"))
        reach = int(density[-1]) * 0.175  # about 4.5 mm, well past the pad's dead zone
    device.shell(stick_script(args.x, args.y, args.direction, args.seconds, reach), timeout=args.seconds + 30)


def keys(device, args):
    device.require_app()
    device.shell(key_script(args.keys, args.ms), timeout=args.ms / 1000 + 30)


def exits(device, args):
    found = bad_exits(device.shell(f"dumpsys activity exit-info {args.package}"))
    print("\n".join(found) if found else f"No crashes, hangs or memory kills recorded for {args.package}.")


def launch(device, args):
    device.require_unlocked()
    device.shell(f"am start -n {args.package}/com.openggf.android.MainActivity")
    for _ in range(20):
        if device.front() == args.package:
            print(args.package, "is in front")
            return
        time.sleep(0.5)
    raise RuntimeError(f"{args.package} did not come to the front within 10 seconds.")


def build_parser():
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("--serial", default=os.environ.get("ANDROID_SERIAL"),
                        help="adb serial (default: ANDROID_SERIAL)")
    commands = parser.add_subparsers(dest="command", required=True)

    def add(name, run, text, point=False):
        command = commands.add_parser(name, help=text, description=text)
        command.set_defaults(run=run)
        if point:
            command.add_argument("x", type=int)
            command.add_argument("y", type=int)
        return command

    add("status", status, "Show the device, lock state, OpenGGF versions and memory")
    command = add("launch", launch, "Start or return to the app")
    command.add_argument("--package", default=PACKAGES)
    command = add("shot", shot, "Save a screenshot of the app")
    command.add_argument("output", type=Path)
    command = add("labels", show_labels, "List labels in Android's own screens, such as the file picker")
    command.add_argument("--match", default="", help="Only print labels matching this pattern")
    command = add("hold", hold, "Press a button on the game screen", point=True)
    command.add_argument("--ms", type=int, default=150)
    command.add_argument("--android-dialog", action="store_true",
                         help="Allow a press in Android's file picker or permission dialog")
    command = add("drag", drag, "Swipe, for example across the game shelf", point=True)
    command.add_argument("to_x", type=int)
    command.add_argument("to_y", type=int)
    command.add_argument("--ms", type=int, default=300)
    command = add("stick", stick, "Slide the touch pad from its centre and hold it", point=True)
    command.add_argument("direction", choices=DIRECTIONS)
    command.add_argument("--seconds", type=float, default=0.2)
    command.add_argument("--reach", type=int, help="Slide distance in pixels (default: about 4.5 mm)")
    command = add("keys", keys, "Hold keyboard keys, for example right+space to run and jump")
    command.add_argument("keys", help="Key names joined with +: right, left, up, down, space, enter, escape, a...")
    command.add_argument("--ms", type=int, default=150)
    command = add("exits", exits, "List recorded crashes, hangs and memory kills")
    command.add_argument("--package", default=PACKAGES)
    return parser


def main():
    parser = build_parser()
    args = parser.parse_args()
    if not args.serial:
        parser.error("Pass --serial or set ANDROID_SERIAL, so the right device is used.")
    try:
        args.run(Device(args.serial), args)
    except subprocess.CalledProcessError as error:
        sys.exit((error.stderr or str(error)).strip())
    except (OSError, RuntimeError, ValueError, subprocess.SubprocessError) as error:
        sys.exit(str(error))


if __name__ == "__main__":
    main()
