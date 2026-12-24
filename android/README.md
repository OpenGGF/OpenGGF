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
For signed release packaging (`com.openggf.android`, R8 keeping the whole engine like the local builds),
supply keystore credentials via `OPENGFF_KEYSTORE_PATH`,
`OPENGFF_KEYSTORE_PASSWORD`, `OPENGFF_KEY_ALIAS` and `OPENGFF_KEY_PASSWORD`
(or the matching `openggf*` Gradle properties) and run `./gradlew :app:assembleRelease`
from `android/` after packaging the engine.
The packager rewrites newer Java calls against the APIs available on Android
10. Run `python3 tools/android/check_portability.py` after packaging to check
the resulting DEX against the app's minimum API. Add `--min-api 34` to check
the Android 14 baseline. Pass `--apk PATH` to inspect a sideload APK
which retains the full engine. Add `--release-apk RELEASE_PATH` to check the distribution APK from
the same build. The sideload app checks for stale exceptions. Every reviewed
exception that survives shrinking must also occur there and belong to the
engine. Sideload dependencies have no exceptions in the distribution APK.

## Build a sideload distribution

Use the `sideload` build for a separately signed APK with isolated sessions.
It includes the example packages and accepts imports. Its application ID is
`com.openggf.android.sideload`, so it has its own private library and saves.
It cannot replace a developer build or the standard release. The standard
`release` build omits the isolated service, creator DEX loader and internet
permission.

```sh
python3 tools/android/build_apk.py --with-example-mods
(cd android && ./gradlew :app:assembleSideload)
```

Use the signed **sideload** output for distribution. The first command
also creates a local build signed with the debug key. The second writes to
`android/app/build/outputs/apk/sideload/`. Without signing credentials it
produces `app-sideload-unsigned.apk`. To produce `app-sideload.apk`, provide
the keystore settings above when running Gradle. Keep that signing key for
future updates.

## Build with a data pack catalogue

The standard release has no internet permission and omits both feeds.
Session builds use the same [packaged settings](../CONFIGURATION.md#optional-mod-catalogue)
as desktop by default. To override [WebZone packs](../docs/modding/installing-mods.md#discover-a-data-pack),
set both variables before building. Obtain the public key
independently from the operator. Use the HTTPS directory for the signed
assets and the Base64 Ed25519 public key (X.509 SPKI DER).

```sh
export OPENGGF_CATALOGUE_URL=https://catalogue.example.invalid/
export OPENGGF_CATALOGUE_KEY=$(openssl base64 -A -in /path/to/trusted-public.der)
python3 tools/android/build_apk.py --non-debuggable
```

The equivalent Gradle properties are `openggfCatalogueUrl` and
`openggfCatalogueKey`. With neither set through Gradle or the Android
environment, the build checks WebZone's `PUBLIC_MOD_CATALOGUE_URL`
and `PUBLIC_MOD_CATALOGUE_KEY` pair before using `webzone-catalogue.properties`.

Choose **Mods → Discover → Online mods → WebZone packs**. Tap a pack for
details and confirm the install. The worker checks the pack before it
enters the private library. WebZone packs cannot add Java or native code.
Choose **Play** in Mods and grant the required game. Updates keep one
eligible previous version. The [Marketplace](../tools/mod-isolation/catalog/README.md)
uses a separate signed source. Both stores are excluded from backup.

## Build with example mods

To try the example mods on a phone, run these commands from the repository root.

```sh
python3 tools/android/build_apk.py --with-example-mods
adb install -r android/app/build/outputs/apk/exampleMods/app-exampleMods.apk
```

This non-debuggable APK uses the same `com.openggf.android.dev` ID and debug
signing key as the other local builds. It can replace a local build signed
with that key while keeping your games, settings and saves.

Open **Mods** and choose an included package. Choose **Play**, select a cartridge if needed, then choose **Start game** or **Open game menu**. The example build compiles the examples into the APK. Each selected group gets its own [isolated service](https://developer.android.com/guide/topics/manifest/service-element). The main player never executes an example. The worker owns the game loop, mod callbacks, rendering and rewind. The player sends input and presents the results.

Use the pad and A, B, C and Start. Tap **II** to open the player's pause menu. Some mods require controls that are unavailable on a phone. See [installing mods](../docs/modding/installing-mods.md) for groups, save recovery and catalogue behaviour.

The isolated worker uses [J-Ogg Vorbis](../NOTICE.md#android-isolated-sessions)
for music pack checks and playback. It can decode a single Vorbis stream in
memory without access to Android's media extractor service.

### Import a mod

The debug, localRelease, exampleMods and sideload variants accept data packages on Android 10 and later. Imported Java code requires Android 14 or later. Use **Import a file** to choose a JAR through the system document picker. The picker needs no general storage grant. **Try once** uses a temporary copy. **Install** keeps it in the private library.

For Java packages, authors should run the ordinary SDK packaging and validation first. Build the Android engine JAR with the normal local build, then use JDK 25 and the Android SDK to add a DEX entry to a new package.

```sh
python3 tools/android/package_mod_dex.py path/to/mod.jar path/to/mod-android.jar
```

Repackage older hybrids that use native DEX record annotations. Android 14
refuses them because its collector can crash when a scene opens. Conversion
keeps the original desktop classes and stores the component names on each
Android record for Jackson and rewind. The converter handles `Class.isRecord()`.
Direct `Class.getRecordComponents()` reflection on the converted class is
unavailable. The new JAR needs a fresh catalogue digest and signature.

The worker checks the package and links its Android bytecode only inside the isolated process. Platform-specific desktop APIs and unsupported classes can still prevent launch. The standard release APK has external code disabled. Keep executable downloads out of [Google Play builds](https://support.google.com/googleplay/android-developer/answer/9888379).

### Check session isolation

The sideload variants verify catalogue signatures with Bouncy Castle on all
devices. The Android [system signature provider](https://developer.android.com/reference/java/security/Signature)
only supports Ed25519 from API 33. Session builds include separate public
keys for WebZone packs and Marketplace. See the [publisher instructions](../tools/mod-isolation/catalog/README.md)
to change the Marketplace settings for a distribution.

After building and installing the example APK, run the instrumentation on a disposable device. It restarts the app and uses private test storage.

```sh
(cd android && ./gradlew :app:assembleExampleModsAndroidTest)
adb install -t -r android/app/build/outputs/apk/androidTest/exampleMods/app-exampleMods-androidTest.apk
adb shell am instrument -w com.openggf.android.dev.test/com.openggf.android.SessionIsolationCheck
```

Look for `SESSION_ISOLATION_OK`. The player and each isolated worker must
agree on the APK version before the player sends any packages.
Each service must see a distinct isolated UID,
no internet permission and no read, write or directory traversal access to
the player's data directory. The check confirms that the player itself
has those permissions and refuses mod code, exercises malformed DEX, starts independent workers, closes a stalled pipe, relaunches and checks real game frames and the save handshake. The test also verifies a signed catalogue, rejects an invalid signature,
consumes a trial once, installs the test bytes and restores a previous
profile on the Android filesystem. It checks that Android 10's app directory
alias permits a fresh launch and that a symbolic link in place of the
catalogue store blocks it. The ROM-free test opens the game menu. It does
not certify every mod or game route.

To require a creator DEX test, use a freshly built Boss Rush JAR and the normal Android engine JAR. Boss Rush is absent from the prelinked example set. Generate this fixture before assembling the instrumentation APK. Only the test APK includes it.

```sh
mkdir -p target/android/isolated-test-assets
python3 tools/android/package_mod_dex.py target/bundled/boss-rush-*.jar target/android/isolated-test-assets/creator.jar
(cd android && ./gradlew :app:assembleExampleModsAndroidTest)
adb install -t -r android/app/build/outputs/apk/androidTest/exampleMods/app-exampleMods-androidTest.apk
adb shell am instrument -w -e requireHybrid true com.openggf.android.dev.test/com.openggf.android.SessionIsolationCheck
```

For the full catalogue check, also package Time Attack as
`target/android/isolated-test-assets/time-attack.jar` with the same command,
rebuild and reinstall the instrumentation APK, and pass both
`-e requireHybrid true -e checkAll true`. This runs each included package
in a fresh service and checks both imported fixtures against the device
policy. No cartridges are transferred. The checks cover registration,
the first 30 pictures at the game shelf, shutdown and the save exchange.
With `requireHybrid` on Android 14 or later, the check also selects Boss
Rush in Extras and waits for 60 more pictures with scene controls.
Cartridge gameplay needs separate play tests.

Android 14 and later must start the hybrid. Earlier versions must refuse it independently in the worker. Both paths also exercise a data-only JAR through a document provider and check that file URIs are refused. The player transfers opaque bytes. The worker checks what kind of package it received before loading any code.

In an isolated game the shelf and its menus accept taps and swipes. During play the pad, A, B, C and Start return. Rewind appears beside Pause when the current game permits it. The player keeps control of Pause and Android Back, including at the shelf.

Add `-e timing true` to measure launch and picture intervals. This extends
each successful visit to 180 frames. The test polls the player's frame
buffer every millisecond and reports the time to first picture, then the
median and p95 intervals after the first 30 observed pictures. Read the
`SessionIsolationCheck` tag in logcat. The same check reports the
[response and transfer durations](../tools/mod-isolation/README.md#exercise-the-packaged-game-on-linux)
on the host clock. Polling can miss pictures. This
measures the full worker and transport at the game shelf. It excludes
display composition and audio playback and gives no in-process baseline.

For the earlier designs, see the [four-way Java scene benchmark](../docs/architecture/validation/performance/2026-12-20-android-mod-sandbox.md)
and the [three-scene prototype](../docs/architecture/validation/performance/2026-12-21-android-isolated-scenes.md).
Both measured scenes drawn by the host. The current worker sends finished pictures.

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
