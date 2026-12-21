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

All local variants compile the engine with Maven in a fresh directory under
`target/android/`. This keeps obsolete classes from earlier desktop builds
out of the APK. The Gradle wrapper writes the debuggable build to
`android/app/build/outputs/apk/debug/app-debug.apk`.
For signed release packaging (`com.openggf.android`, R8 shrinking enabled),
supply keystore credentials via `OPENGFF_KEYSTORE_PATH`,
`OPENGFF_KEYSTORE_PASSWORD`, `OPENGFF_KEY_ALIAS` and `OPENGFF_KEY_PASSWORD`
(or the matching `openggf*` Gradle properties) and run `./gradlew :app:assembleRelease`
from `android/` after packaging the engine.
The packager rewrites newer Java calls against the APIs available on Android
10. Run `python3 tools/android/check_portability.py` after packaging to check
the resulting DEX against the app's minimum API. Add `--min-api 34` to check
the Android 14 baseline. Pass `--apk PATH` to inspect an assembled app.

## Build with example mods

To try the example mods on a phone, run these commands from the repository root.

```sh
python3 tools/android/build_apk.py --with-example-mods
adb install -r android/app/build/outputs/apk/exampleMods/app-exampleMods.apk
```

This non-debuggable APK uses the same `com.openggf.android.dev` ID and debug
signing key as the other local builds. It can replace a local build signed
with that key while keeping your games, settings and saves.

Open **Mods** on the game shelf, swipe up or down to browse, tap an example
to switch it on and choose **Apply**. The app remembers your choices.
For example, **Act Practice** appears under **Extras**. **Flappy Tails**
launches when you open Sonic 3 & Knuckles. Try one startup replacement at a
time for each game. Mods still require their usual games and play settings.

In mod scenes, steer with the directional pad and use **A**, **B**, **C**
and **Start**. Tap or drag on the picture for mouse controls. Android Back
opens the pause menu. Keyboard-specific actions still need a keyboard.
Android's multiplayer restrictions still apply.

The build discovers complete projects at
`examples/*/src/main/resources/META-INF/openggf-mod.yaml`. It validates and
compiles their Java code into the APK and keeps each mod's assets in its
own verified archive. Examples start switched off. Android runs only code
linked into the APK at build time and skips external mod discovery and
installation. The ordinary Android builds omit the example catalog.

### Which examples run separately?

**Hello Scene**, **Flappy Tails** and **Eggman's Sky** each get a fresh
[isolated Android service](https://developer.android.com/guide/topics/manifest/service-element)
every time you open them. You use the same Mods screen and the same saves.
The other 19 examples run as trusted application code. Only install an
example build from someone you trust. This build cannot import a Java mod.

The app schedules each tick and supplies the game controls. The service
runs the scene's game loop and sends a drawing list only when the app asks
for a picture. The app checks the list, renders it and handles audio and
save requests. The service receives the logical Sonic 3 & Knuckles cartridge
in memory. Eggman's Sky can also use Sonic 1 and Sonic 2 when available.
It receives no paths to your games or saves.

If a worker stops responding, the app closes that visit and uses its usual
mod failure handling. It never retries an isolated scene as local code.
When adding a project, review its entrypoint and required capabilities in
[`ExampleApplication`](app/src/exampleMods/java/com/openggf/android/scene/ExampleApplication.java)
and [`BundledScene`](app/src/exampleMods/java/com/openggf/android/scene/BundledScene.java).
An unknown Java entrypoint fails registration.

The isolated path currently supports a single startup scene with an optional
display width. It supplies scene buttons, keys and pointer input, cartridge
art, audio requests and fixed text save slots. A mod that patches gameplay,
registers objects or starts other runs needs more interfaces. Keep it out
of the isolated list until those operations have their own checks.

### Check scene isolation

After building and installing the example APK above, build its matching
test APK and run it on a test phone or emulator. This restarts the app.
The check uses temporary saves and needs no imported games.

```sh
(cd android && ./gradlew :app:assembleExampleModsAndroidTest)
adb install -t -r android/app/build/outputs/apk/androidTest/exampleMods/app-exampleMods-androidTest.apk
adb shell am instrument -w com.openggf.android.dev.test/com.openggf.android.scene.SceneIsolationCheck
```

Look for `SCENE_ISOLATION_OK`. The check opens the bundled catalog, tries
invalid requests, runs all three scenes, disconnects a worker and opens a
fresh visit. With the three verified cartridges available locally, also run
`python3 tools/android/check_scene_sessions.py` on the development machine.
It exercises the Android engine's ROM art, input and drawing packets on the
JVM with skipped and repeated pictures. It never installs a ROM on a device.

To compare the same scenes with and without isolation, run the optional
timing check. Only the test APK can select the in-process control.

```sh
adb shell am instrument -w -e timing full com.openggf.android.dev.test/com.openggf.android.scene.SceneIsolationCheck
```

Use `quick` instead of `full` to check the setup. A full run takes about
four minutes and alternates which version goes first. Look for `PAIRED_OK`
and one JSON object per visit. The test compares checksums of each visit's
drawing lists and sampled pixels. It times through off-screen GLES completion
and excludes those checks, the display compositor, live audio and ROM decoding.
Times are in nanoseconds. `first` includes scene startup, `update` is the
median tick and `slow` counts measured frames longer than 1/60 second.
See the [measurements and limitations](../docs/architecture/validation/performance/2026-12-21-android-isolated-scenes.md).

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
data and survive restarts. **Locate a game** can import files from Download.
Folder scans need a different folder or a subfolder.

## Choose the game picture

In the setup guide, choose **Balanced** or **Enhanced** to see **Aspect ratio**.
The guide shows the size of the Android game surface in pixels. **Best fit**
marks the preset that uses the most space without cropping or stretching the
picture. The small previews show where borders will appear. Both use your
current scaling setting. On a 1200 × 900 screen, for example, **Fit** favours
**Native 4:3** while **Integer** gives **Wide 16:9** the largest picture.

Tap the highlighted ratio to use it, choose **Native 4:3** for the original
view, or tap any other ratio. For example, a 2400 × 1080 phone gets **Ultra-wide
21:9** as its closest match. The 21:9 and 32:9 presets are experimental.
**Stock** always uses Native 4:3.

Check your choice on **Ready to play**. Finishing setup saves the ratio as
the default for games that use the global setting. It stays the same when you
resize the window or unfold the device. To change it later, open **Settings →
Display → Aspect ratio** or run **Extras → Setup guide** again. **Keep my
settings** leaves your current choices alone.

## Touch controls

Swipe horizontally across the game cards to browse one game at a time. Tap
the centre card to open it, or tap **Help** for the touch guide. In Settings,
swipe up or down to scroll and tap the option you want. In **Game Setup**, tap
a value's left or right arrow to change it. Tap its label to select the row
without changing it. Choose **Use global** or **Use stock** to reset an override.

Tap the title to start. Native menus show a directional pad, a gold check to
confirm, and Back where available. Tap a Data Select slot, a visible title
choice, a level row or a Sonic 2 Competition card to select it, then tap the
same choice again to confirm.

On the Blue Spheres menu, tap **Back** to return to the game shelf. If the
shelf shows a paused card, choose **Resume** to return to the same level
and code.

During gameplay, press and hold the movement pad, on the left by default.
A cyan ring confirms contact. Slide without lifting your thumb until the direction lights up
gold. Keep holding to move, slide back to the centre to stop or lift to
release. The first-use hint disappears once you steer. Tap the round up-arrow
with your other thumb to jump. Sliding the steering thumb across another
button keeps steering. Hold rewind when its button is available.

The controls fade when idle and brighten on touch. Touch still controls
Player 1 when physical controllers are disabled or unassigned.

Tap Pause or use Android Back to open **Paused**. From there you
can resume, open Settings, or return to the main menu. If OpenGGF can keep the
game in memory, the shelf offers Resume. When leaving would lose unsaved
progress, the panel asks before leaving.

### Choose a side for each control

Open **Settings → Touch controls** from the game shelf or while paused.
Tap **Left** or **Right** beside a control. A gold check marks the selected
side. **Swap sides** mirrors the whole layout in one tap. To steer with your
right thumb and jump with your left, choose **Right** for **Movement pad**
and **Left** for **Jump / Confirm**.

| Control | Default side | Also used for |
| --- | --- | --- |
| Movement pad | Left | Native menu directions |
| Jump | Right | Confirm |
| Pause | Right | Back and Skip |
| Rewind | Left | — |

If Jump and the pad share a side, Jump sits above the pad. Pause and Rewind
sit next to each other when assigned to the same side. The controls can
shrink to fit the available space. You can also adjust size, opacity and
vibration on this page.

Tap **Save changes** to apply the layout or **Cancel** to discard edits.
The app remembers the layout across restarts. An upgrade keeps your previous
left-handed layout if you had it enabled.

On a 20:9 phone, choosing **Wide 16:9** fills the screen height and leaves
room for the touch controls outside the central 320 game pixels.
Controls use the physical display density and stay clear of the system's gesture areas.

The separate [ART feasibility probe](art-feasibility/) exercises the engine
without the Android UI. Its [measurements and commands](../docs/architecture/validation/2026-12-04-android-art-feasibility.md)
cover simulation, audio synthesis and heap usage.
