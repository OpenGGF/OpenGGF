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
the Android 14 baseline. Pass `--apk PATH` to inspect an assembled app.

## Build with a data pack catalogue

The default app has no catalogue endpoint or internet permission. To enable
[Discover](../docs/modding/installing-mods.md#discover-a-data-pack) for a
reviewed feed, set both variables before building. Obtain the public key
independently from the operator. Use the HTTPS directory for the signed
assets and the Base64 Ed25519 public key (X.509 SPKI DER).

```sh
export OPENGGF_CATALOGUE_URL=https://catalogue.example.invalid/
export OPENGGF_CATALOGUE_KEY=$(openssl base64 -A -in /path/to/trusted-public.der)
python3 tools/android/build_apk.py --non-debuggable
```

The equivalent Gradle properties are `openggfCatalogueUrl` and
`openggfCatalogueKey`. A configured APK adds internet permission and a
signature verifier for API 29+. It stores data packs in private app storage,
excluded from backup. The app connects only when the player chooses
**Online mods** in Discover, which fetches the signed listings. Tap a pack for
details and confirm the install, then enable it in Mods and choose **Apply**.
Updates keep one eligible previous version. Android ignores loose JARs.
Downloaded packages cannot add Java classes or native libraries. The
example build continues to run only the code already compiled into the APK.

## Signed release with the built-in mods

The `releaseMods` build type is the signed release with the built-in mods. It
uses the release ID `com.openggf.android`, the release signing settings and the
same R8 rules as `release`. It is not debuggable and links the engine package
that carries the mods. With the keystore variables set, run from the
repository root:

```sh
python3 tools/android/build_apk.py --release-mods
python3 tools/android/android_mods.py --apk android/app/build/outputs/apk/releaseMods/app-releaseMods.apk
```

The second command checks the APK. Its built-in mods must be exactly the
desktop all-mods edition's list (the `all-builtin-mods` profile in `pom.xml`)
less the projects in
[`tools/android/android-mods-excluded.json`](../tools/android/android-mods-excluded.json).
Each archive must match its pinned hash, no mod may start switched on and
the package may hold no WAD file. Every mod starts off until the player turns
it on in **Mods**. The app runs only the code compiled into the APK. It never
downloads or imports code.

The first start with a voiced mod decodes its Vorbis clips, which can take
several seconds; a spinner shows over the game while it runs. Decoded clips go
to `vorbis-pcm` in the app's cache folder, keyed by each clip's SHA-256, the
cache format, sample rate and channel count, and capped at 128 MB with the
oldest removed first. Each entry carries a digest of its samples. A missing,
short or damaged entry, a full disk or a cleared cache means a normal decode.

The exclusion file gives each left-out mod's reason. **Will It Run?** is left
out because Android has no way to supply its Doom WAD. **Stageplay Demo** is
left out because Stageplay scenes need a second program that Android cannot
run. For the same reason no Stageplay scene plays on Android: **Three Islands**
shows its written version of each cutscene instead. **Time Attack** offers
solo runs only on Android: the app has no multiplayer, so the Mode row with its
LAN, hosting and online room choices is hidden and online racing stays on
desktop. **Putt-Putt Paradise** shows only Practice and Local Two Players on
Android: Host and Join need a typed address and show no message when nobody
answers. The plain `release` type still builds without mods.

Three more built-in mods have Android limits:

- **Post Two Ambush** (`hardened-s3k`) starts only with Sonic alone and a 4:3
  picture. Choose both in the Sonic 3&K **Game Setup** before you press
  **Start**; otherwise the start fails and the mod is switched off.
- **Typing of the Hedgehog** needs a physical or Bluetooth keyboard. The
  on-screen keyboard covers most of the game.
- **Sitar Hero**'s menus work by touch, but playing a song needs a controller
  or a keyboard. The touch buttons cannot be bound to its frets or drums.

## Build with example mods

To try the example mods on a phone, run these commands from the repository root.

```sh
python3 tools/android/build_apk.py --with-example-mods
adb install -r android/app/build/outputs/apk/exampleMods/app-exampleMods.apk
```

This non-debuggable APK uses the same `com.openggf.android.dev` ID and debug
signing key as the other local builds. It can replace a local build signed
with that key while keeping your games, settings and saves.

Open **Mods → Discover** on the game shelf. Swipe left and right to change
category or up and down to browse. Tap an example to read its description, then
tap **Show in Mods**. Tap its row to switch it on and choose **Apply**.
The app remembers your choices.
For example, **Act Practice** appears under **Extras**. **Flappy Tails**
launches when you open Sonic 3 & Knuckles. Try one startup replacement at a
time for each game. Mods still require their usual games and play settings.

In mod scenes, steer with the directional pad and use **A**, **B**, **C**,
**X**, **Y**, **Z** and **Start**. Tap or drag on the picture for mouse controls. Android Back
opens the pause menu. Keyboard-specific actions still need a keyboard.
Android's multiplayer restrictions still apply.

The build takes the same list as the signed mod release: the desktop all-mods
list less the Android exclusions. It validates and
compiles their Java code into the APK and keeps each mod's assets in its
own verified archive. Examples start switched off. Android runs only code
linked into the APK at build time and skips external mod discovery and
installation. The ordinary Android builds omit the example catalog.

For background on running mods in a separate process, see the
[draw list benchmark](../docs/architecture/validation/performance/2026-12-20-android-mod-sandbox.md)
and [startup scene measurements](../docs/architecture/validation/performance/2026-12-21-android-isolated-scenes.md).
Both reports describe experiments.

## Build the isolated mod player

The builds above run built-in mods inside the game, as in 0.8. For development,
a separate app runs every mod in its own [isolated service](https://developer.android.com/guide/topics/manifest/service-element).
Nothing in the other apps can start one: they carry no isolated service and
cannot import or load a creator's own code.

```sh
python3 tools/android/build_apk.py --isolated-mods
adb install -r android/app/build/outputs/apk/isolatedMods/app-isolatedMods.apk
```

The app's ID is `com.openggf.android.isolated`, so it keeps its own library and saves
beside the other builds. It is signed with the debug key.
Check it with `tools/android/check_portability.py --isolated --apk PATH`.
The flag allows this app's extra libraries. The other apps never get them.

Open **Mods**, choose a package, then follow [Isolated mod sessions](../docs/modding/isolated-sessions.md).
The worker owns the game loop, mod callbacks, rendering and rewind. The player
sends input and presents the results.

`(cd android && ./gradlew :app:assembleSideload)` builds the same app as
`com.openggf.android.sideload`, signed with the release key when the keystore settings
above are present and unsigned otherwise. It is not a release: it cannot replace
the developer build or `com.openggf.android`.

The isolated worker uses [J-Ogg Vorbis](../NOTICE.md#android-isolated-sessions)
for music pack checks and playback. It can decode a single Vorbis stream in
memory without access to Android's media extractor service.

### Import a mod

The isolated apps accept data packages on Android 10 and later. Imported Java code requires Android 14 or later. Use **Import a file** to choose a JAR through the system document picker. The picker needs no general storage grant. **Try once** uses a temporary copy. **Install** keeps it in the private library.

For Java packages, authors should run the ordinary SDK packaging and validation first. Build the Android engine JAR with the normal local build, then use JDK 25 and the Android SDK to add a DEX entry to a new package.

```sh
python3 tools/android/package_mod_dex.py --isolated path/to/mod.jar path/to/mod-android.jar
```

Repackage older hybrids that use native DEX record annotations. Android 14
refuses them because its collector can crash when a scene opens. Conversion
keeps the original desktop classes and stores the component names on each
Android record for Jackson and rewind. The converter handles `Class.isRecord()`.
Direct `Class.getRecordComponents()` reflection on the converted class is
unavailable. The new JAR needs a fresh catalogue digest and signature.

The worker checks the package and links its Android bytecode only inside the isolated process. Platform-specific desktop APIs and unsupported classes can still prevent launch. Keep executable downloads out of [Google Play builds](https://support.google.com/googleplay/android-developer/answer/9888379).

### Check session isolation

The isolated apps verify catalogue signatures with Bouncy Castle on all
devices. The Android [system signature provider](https://developer.android.com/reference/java/security/Signature)
only supports Ed25519 from API 33. They include WebZone's public key. No build
carries a [Marketplace feed](../tools/mod-isolation/catalog/README.md).

After building and installing the isolated app, run the instrumentation on a disposable device. It restarts the app and uses private test storage.

```sh
(cd android && ./gradlew :app:assembleIsolatedModsAndroidTest)
adb install -t -r android/app/build/outputs/apk/androidTest/isolatedMods/app-isolatedMods-androidTest.apk
adb shell am instrument -w com.openggf.android.isolated.test/com.openggf.android.SessionIsolationCheck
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

To require a creator DEX test, use a freshly built Boss Rush JAR and the normal Android engine JAR. The isolated app leaves Boss Rush and Time Attack out of its built-in mods so the check can import them. Generate this fixture before assembling the instrumentation APK. Only the test APK includes it.

```sh
mkdir -p target/android/isolated-test-assets
python3 tools/android/package_mod_dex.py --isolated target/bundled/boss-rush-*.jar target/android/isolated-test-assets/creator.jar
(cd android && ./gradlew :app:assembleIsolatedModsAndroidTest)
adb install -t -r android/app/build/outputs/apk/androidTest/isolatedMods/app-isolatedMods-androidTest.apk
adb shell am instrument -w -e requireHybrid true com.openggf.android.isolated.test/com.openggf.android.SessionIsolationCheck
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

In an isolated game the shelf and its menus accept taps and swipes. During play the pad, A, B, C, X, Y, Z and Start return. Rewind appears on its chosen side when the game permits it. The player keeps control of Pause and Android Back, including at the shelf.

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
view, or tap any other ratio. With **Fit**, a 2400 × 1080 phone gets **Fill
the screen** as its closest match. It shows 496 × 224 game pixels. If you
fold or unfold the phone, return to the hub and resume a regular level to
fit the new shape. Thin borders can remain. Fill the screen, 21:9 and 32:9
are experimental.
**Stock** and **Performance (Fast FM)** both use Native 4:3. Stock uses
Accurate FM, which takes more processor time. Performance selects Fast FM,
turns off interpolation and rewind and sets FPS and display pacing to Auto.
You can review the changes before saving. Game-specific overrides still apply.

For local measurements see the [Android performance checks](../docs/architecture/validation/performance/2026-12-26-android-performance.md).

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
same choice again to confirm. On the Sonic CD title screen, tap either
arrow to change the option, then tap the option itself to choose it.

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
| Jump | Right | Confirm and the six action buttons |
| Pause | Right | Back and Skip |
| Rewind | Left | — |

If Jump and the pad share a side, Jump sits above the pad. Pause and Rewind
sit next to each other when assigned to the same side. The controls can
shrink to fit the available space. You can also adjust size, opacity and
vibration on this page.

Mod scenes, modded levels and Heroes mode show six buttons on the Jump side.
You'll see X, Y and Z above A, B and C, or in a second column if the space
is narrow. Start sits opposite Pause. In Heroes mode, tap X to switch to the
previous team member or Z for the next one. Regular levels keep the single
Jump button.

Tap **Save changes** to apply the layout or **Cancel** to discard edits.
The app remembers the layout across restarts. An upgrade keeps your previous
left-handed layout if you had it enabled.

On a 20:9 phone, choosing **Wide 16:9** fills the screen height and leaves
room for the touch controls outside the central 320 game pixels.
Controls use the physical display density and stay clear of the system's gesture areas.

The separate [ART feasibility probe](art-feasibility/) exercises the engine
without the Android UI. Its [measurements and commands](../docs/architecture/validation/2026-12-04-android-art-feasibility.md)
cover simulation, audio synthesis and heap usage.

### Performance report

On the main menu, open Advanced → Performance report and choose Start report.
Play for 30 seconds where the game slows down. Pausing stops the timer.
When the ready message appears, pause to share the text file or return to
Performance report later. The pause shortcut lasts until you choose a share
target or restart the app. The app keeps only the latest report in private
storage. You choose whether to share it and with whom.

The report describes the first gameplay scene, settings and device, then
summarises the whole run. Stay in the same act for comparisons. The verdict
is an estimate. Graphics chip time is unavailable, because the timer queries can
crash a phone's own graphics driver (seen on a Mali-G78).

Advanced → Show performance panel turns on the live panel that desktop players
open with P. It stays on through game launches and level loads until you turn
it off or close the app.
