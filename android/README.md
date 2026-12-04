# OpenGGF on Android

The Android app runs the shared OpenGGF engine with OpenGL ES 3.0. The APK
contains no ROMs and retains a minimum SDK of 34. The Android 14 (API 34)
emulator currently crashes in Android Runtime. Use Android 16 (API 36)
or Android 15 (API 35) for emulator play.

## Build

Install JDK 25, Maven, Python 3, and the Android SDK with platform 37 and
build-tools 37.0.0. Set `JAVA_HOME` to JDK 25, put `mvn` on `PATH`, and
set `ANDROID_HOME` if the SDK is outside the default location used by Gradle.

For routine play or performance checks, build the non-debuggable variant from
the repository root:

```sh
python3 tools/android/build_apk.py --non-debuggable
```

The APK is at `android/app/build/outputs/apk/localRelease/app-localRelease.apk`.
It uses the same application ID and debug key, so it can replace the debuggable
APK without clearing imported games, settings, or saves.

For attaching a debugger, build the debuggable variant:

```sh
python3 tools/android/build_apk.py
```

This compiles the engine with Maven, packages it for Android, and uses the
Gradle wrapper to write `android/app/build/outputs/apk/debug/app-debug.apk`.

## Run in an emulator window

Start an API 36 or API 35 phone AVD in Android Studio's Device Manager. You can
also use the SDK's `emulator -avd <name>` command. From the repository root:

```sh
adb install -r android/app/build/outputs/apk/localRelease/app-localRelease.apk
adb shell am start -n com.openggf.android.dev/com.openggf.android.MainActivity
```

If more than one device is connected, pass `-s <serial>` to each `adb` command.

In **Your Games**, choose **Locate a game** and select your Sonic 1, Sonic 2 and
Sonic 3 & Knuckles ROMs. Long-press the first file in the picker to select
multiple files. The app copies the selections into private storage excluded
from backup. Settings and saves live in the app's data and survive restarts.

Touch down on the lower left and drag to steer the floating directional pad.
Jump with the up-arrow on the lower right. Use the top-right button to pause
and resume. When live rewind is available, hold the top-left button to rewind.
Tap a game title screen to start, or tap an action in a menu footer. Keyboard
or controller input restores its button prompts. Android Back pauses gameplay
or goes back in menus.

The default Balanced 16:9 Native preset fills a 20:9 phone's screen
height and keeps the touch controls outside the central 320 game pixels.
Controls use the physical display density and stay clear of the system's gesture areas.

The separate [ART feasibility probe](art-feasibility/) exercises the engine
without the Android UI. Its [measurements and commands](../docs/architecture/validation/2026-12-04-android-art-feasibility.md)
cover simulation, audio synthesis and heap usage.
