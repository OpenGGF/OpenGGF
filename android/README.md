# OpenGGF on Android

The Android app runs the shared OpenGGF engine with OpenGL ES 3.0. The APK
contains no ROMs and requires Android 10 (API 29) or later. The minSdk 29
build uses a packaged record index on every Android version. The earlier
Android Runtime collector crash did not recur when this build ran the three
cartridge opening acts on the Android 14 Google APIs x86-64 emulator. An
Angel Island Act 1 ART probe also completed with rewind enabled.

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
The packager rewrites newer Java calls against the APIs available on Android
10. Run `python3 tools/android/check_portability.py` after packaging to check
the resulting DEX against the app's minimum API. Add `--min-api 34` to check
the Android 14 baseline. Pass `--apk PATH` to inspect an assembled app.

Android runs only prelinked Java code. The caller inspection bridge resolves
stack frame names against the APK's loader on older ART, so the engine does
not admit JARs with creator code on Android.

## Run in an emulator window

Start an API 29 or later phone AVD in Android Studio's Device Manager. You can
also use the SDK's `emulator -avd <name>` command. From the repository root:

```sh
adb install -r android/app/build/outputs/apk/localRelease/app-localRelease.apk
adb shell am start -n com.openggf.android.dev/com.openggf.android.MainActivity
```

If more than one device is connected, pass `-s <serial>` to each `adb` command.

In **Your Games**, choose **Locate a game** and select your Sonic 1, Sonic 2 and
Sonic 3 & Knuckles ROMs. Long-press the first file in the picker to select
multiple files. If the folder contains only files you want to import, you can
also choose **Select all** in the picker menu. The app copies selections into
private storage excluded from backup. Settings and saves live in the app's
data and survive restarts.

Touch down on the lower left and drag to steer. Jump with the round up-arrow.
Hold rewind when its button is available. Gameplay controls fade when idle and
brighten as soon as you touch the screen.

Tap the title to start. Native menus show a directional pad, a gold check to
confirm, and Back where available. Tap a Data Select slot, a visible title
choice, a level row or a Sonic 2 Competition card to select it, then tap the
same choice again to confirm.
On Android, **Locate a game** can import files from Download. Folder scans need
a different folder or a subfolder.

During play, tap Pause or use Android Back to open **Paused**. From there you
can resume, open Settings, or return to the main menu. If OpenGGF can keep the
game in memory, the shelf offers Resume. When leaving would lose unsaved
progress, the panel asks before leaving. Use **Settings → Touch controls** to
change control size, opacity, handedness and vibration.

The default Balanced 16:9 Native preset fills a 20:9 phone's screen
height and keeps the touch controls outside the central 320 game pixels.
Controls use the physical display density and stay clear of the system's gesture areas.

The separate [ART feasibility probe](art-feasibility/) exercises the engine
without the Android UI. Its [measurements and commands](../docs/architecture/validation/2026-12-04-android-art-feasibility.md)
cover simulation, audio synthesis and heap usage.
