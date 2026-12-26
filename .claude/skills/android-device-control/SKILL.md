---
name: android-device-control
description: Install, drive and check the OpenGGF Android app on a connected phone or emulator over adb. Use when asked to test an APK on a device, reproduce an Android-only bug, take app screenshots, or measure smoothness, memory or crashes on real hardware.
---

# Android device control

Use [`tools/android/device.py`](../../../tools/android/device.py) for the steps
below and [`surface_timing.py`](../../../tools/android/surface_timing.py) for
frame rate. For building, build types and instrumentation checks, read
[android/README.md](../../../android/README.md).

## Someone else owns the phone

- Confirm which device and which build to test. Always pass its serial.
- If the phone is locked, ask its owner to unlock it. Never try a PIN or change
  lock settings. It can lock again mid-test, so check when something stops working.
- Stay in OpenGGF. Do not open, change, stop or uninstall anything else, and leave
  their other OpenGGF installs and saves alone.
- `device.py` refuses to photograph another app. The file picker shows recent
  personal files, so use `labels --match` there and take no screenshots.
- Never rename, copy or delete ROMs on the phone. The app imports its own copy.
- Do not raise the volume. Report sound as unchecked if the phone is muted.
- Write down any system setting you change, such as `stay_on_while_plugged_in`,
  and restore it at the end. Leave the game paused.

## Install the right build

Build from the current tip of the branch under test and check it before
installing. An old APK wastes the owner's time.

```bash
git fetch origin && git rev-parse origin/next     # the commit the APK should come from
export ANDROID_HOME=<sdk> ANDROID_SERIAL=<serial>  # adb is often not on PATH
adb="$ANDROID_HOME/platform-tools/adb"
"$adb" devices -l
python3 tools/android/device.py status            # installed versions, lock state, memory
"$adb" -s "$ANDROID_SERIAL" install -r <apk>
python3 tools/android/device.py launch            # add --package for another build type
```

| Package | Build |
| --- | --- |
| `com.openggf.android` | Signed release |
| `com.openggf.android.dev` | `debug`, `localRelease` and `exampleMods` |
| `com.openggf.android.isolated` | `isolatedMods`, the developer app for isolated mods |
| `com.openggf.android.sideload` | The same isolated app with release signing |
| `com.openggf.android.isolated.test` | Instrumentation for `isolatedMods` |

Different packages install side by side. The same package needs the same signing
key and a `versionCode` no lower than the installed one. If either is wrong,
the install fails. Do not uninstall to get round it: that deletes the owner's
games and saves. Ask first.

## Drive the app

```bash
d() { python3 tools/android/device.py "$@"; }
d shot /path/in/scratch/now.png        # look before every press
d keys right --ms 2000                 # run
d keys right+space --ms 900            # run and jump
d keys enter                           # Start, or pause during play
d hold 2830 1030 --ms 150              # press a touch button
d stick 415 1070 right --seconds 2     # slide the touch pad and hold it
d drag 1300 500 1950 500               # swipe the game shelf
d labels --match 'folder|Allow'        # Android's own dialogs only
d hold 2200 1330 --android-dialog      # press a button in one of those dialogs
```

- The game draws its own menus, so Android sees no labels in them. Take a
  screenshot, read the position and press it. `labels` works only in Android's
  screens, such as the file picker and permission dialogs.
- Coordinates are screen pixels in the current rotation. The example values are
  from a 3200 × 1440 Galaxy S21 Ultra in landscape. Control sizes follow the
  screen's physical size and menus move between builds, so never reuse them
  without a fresh screenshot. If you view a reduced copy, scale the position back up.
- `keys` is the easiest way to play, because `adb shell input` has only one finger:
  a second touch cancels the first. Keyboard input also switches the on-screen
  prompts, so test touch prompts and buttons with `hold` and `stick`.
- The touch pad works by pressing and then sliding. A press on an arrow that never
  moves does nothing, by design.
- Hold for 100 to 400 ms. A plain `input tap` can fall between updates, and
  opening movies often miss it.
- Titles start their attract demo if you wait. Press Skip or `keys enter`.
- `keys p` toggles the performance overlay. Turn it off again afterwards.

## What to check

1. Setup from a clean start, if this phone has none: language, picture,
   finding games. Android refuses a scan of Download itself; choose a subfolder.
2. Each game: title, first level, run, jump, rewind, pause and resume.
   **Do it once by touch alone**, including every title and save menu. A title
   menu with no touch buttons once passed every keyboard test.
3. Home and back during play: it should return paused. Then return to the shelf
   and resume from the card.
4. A second start of each game, since the first one may do extra checks.
5. Smoothness, memory and crashes:

```bash
python3 tools/android/surface_timing.py --serial "$ANDROID_SERIAL" --package com.openggf.android --stages
python3 tools/android/device.py status   # memory and battery temperature
python3 tools/android/device.py exits    # crashes, hangs and memory kills
"$adb" -s "$ANDROID_SERIAL" logcat -d --pid="$("$adb" -s "$ANDROID_SERIAL" shell pidof com.openggf.android)"
```

SurfaceFlinger keeps about two seconds of history. For a longer run, sample
every few seconds while moving, and keep the median, the count over 25 ms and the
longest gap. A paused or idle screen says little about play. Limit logcat to the
app's process, since the full log covers everything on the phone.

## Report and tidy up

Give the phone model, Android version, commit, APK hash, what you tried, what
failed and what you did not check. Delete screenshots you no longer need, and
anything that caught personal content straight away. Turn each bug into a normal
PR with a test, then retest it on the phone.
