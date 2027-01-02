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

When only the Android host changes, keep the engine JAR from the last
successful debug build in this checkout. From `android/`, run
`./gradlew :app:assembleDebug` to repeat the Gradle step. Gradle checks
that the JAR exists but cannot tell whether the engine inputs changed.
Run the Python build again after changing engine sources, resources, mods,
dependencies, packaging tools or revisions, and for final verification.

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
release's list, each archive must match its pinned hash, no mod may start
switched on and the package may hold no WAD file. If the release leaves out
mods, the app must hold the marketplace's address and keys. Every mod starts off until
the player turns it on in **Mods**.

While the [marketplace settings](../src/main/resources/META-INF/openggf/marketplace.properties)
have no address, the list is every example Android can run. Once they have
one, it is the three mods in every desktop download: **Time Attack**, **Boss
Rush** and **MICA and TALON** (`openggf.bundled.mods` in `pom.xml`). A player
who had one of the others switched on is then offered it back as a download in
**Mods**. Their choices, mod order and saves stay either way.

The first start with a voiced mod decodes its Vorbis clips, which can take
several seconds; a spinner shows over the game while it runs. Decoded clips go
to `vorbis-pcm` in the app's cache folder, keyed by each clip's SHA-256, the
cache format, sample rate and channel count, and capped at 128 MB with the
oldest removed first. Each entry carries a digest of its samples. A missing,
short or damaged entry, a full disk or a cleared cache means a normal decode.

[`android-mods-excluded.json`](../tools/android/android-mods-excluded.json)
names the mods that cannot run on Android, each with its reason. Neither build
carries them. **Will It Run?** is left out because Android has no way to supply
its Doom WAD. **Stageplay Demo** is left out because Stageplay scenes need a second program that Android cannot
run. For the same reason no Stageplay scene plays on Android: **Three Islands**
shows its written version of each cutscene instead. **Time Attack** offers
solo runs only on Android: the app has no multiplayer, so the Mode row with its
LAN, hosting and online room choices is hidden and online racing stays on
desktop. **Putt-Putt Paradise** shows only Practice and Local Two Players on
Android: Host and Join need a typed address and show no message when nobody
answers. The plain `release` type still builds without mods.

Three more mods have Android limits:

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
Playable mods such as **Flappy Tails** and **Act Practice** then have their own
cards on the games shelf, or under **All cards** when the shelf is full. You can
leave several switched on. Mods still require their usual games and play settings.

In mod scenes, steer with the directional pad and use **A**, **B**, **C**,
**X**, **Y**, **Z** and **Start**. Tap or drag on the picture for mouse controls. Android Back
opens the pause menu. Keyboard-specific actions still need a keyboard.
Android's multiplayer restrictions still apply.

The build takes every mod in the `all-builtin-mods` profile of `pom.xml` less
the Android exclusions. Check its APK with `android_mods.py --examples --apk PATH`.
It validates and compiles their Java code into the APK and keeps each mod's
assets in its own verified archive. Time Attack offers solo play. Its Android
code cannot start the desktop recording uploader. The original mod archive
stays intact for the asset and ownership checks.
Examples start switched off. Standard builds can also run [verified Marketplace mods](../docs/modding/installing-mods.md).
They cannot load arbitrary code from files. The ordinary Android builds omit the example catalog.

For background on running mods in a separate process, see the
[draw list benchmark](../docs/architecture/validation/performance/2026-12-20-android-mod-sandbox.md)
and [startup scene measurements](../docs/architecture/validation/performance/2026-12-21-android-isolated-scenes.md).
Both reports describe experiments.

## Build the isolated mod player

The builds above run built-in and verified Marketplace mods inside the game. For development,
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
only supports Ed25519 from API 33. They include WebZone's public key. Neither isolated build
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

## Prepared game code

A freshly installed Android app runs interpreted until the system has watched
it for a while, which leaves slow devices short of full speed for minutes.
Every non-debuggable build therefore carries a list of the methods play uses.
Gradle compiles `app/gameplay-profile.txt` against the app's final code and
stops when over 5% of the classes it names are gone. `build_apk.py` then
rejects an APK whose profiles are missing, compressed or made for other code.
To check a finished or signed APK:

```sh
python3 tools/android/gameplay_profile.py check PATH
```

Android 15 and later read the list during any installation. Earlier versions
only accept it from an installer app, so there `ProfileInstall` offers to
install the same APK again with the list beside it. It asks on the first
start, and after an update only if the player accepted before. The same step
stays under Advanced → Speed up this device until Android has used the list.
Devices that are already prepared see neither.

Android closes the app to replace it and does not let it reopen itself. OpenGGF
cannot be opened until Android has compiled the code. That took 3.5 seconds on
a fast emulator and about a minute with every core slowed to 10%, and adds about
50 MB to the installed size. Android then records OpenGGF as its own installer.

### Refresh before a release

Use a recent APK built from the release candidate, the checkout's verified
Sonic 1, Sonic 2 and Sonic 3 & Knuckles ROMs and the US Sonic CD CHD.
On Linux with Java 25 and surfaceless EGL, run this from the repository root.

```sh
python3 tools/android/gameplay_profile.py refresh --apk PATH
```

The command compiles the desktop engine and runs each game's level start
and title screen, Sonic 2's halfpipe and all three Sonic 3 & Knuckles bonus
stages. It keeps earlier trace coverage for classes still in the APK, adds
engine classes that HotSpot initializes or compiles and drops missing classes.
Initialization catches one-off work such as preparing menu art. The source
rules cover all methods of a sampled class and its D8 lambda classes.
It stops if a game is missing or a requested mode never appears.
Build the APK again to include the updated list.

Add `--verify-only` to replay the scenes without changing the profile. The check fails
if the APK contains a sampled engine class that the source rules omit.
Each run saves its samples in `target/gameplay-hits.txt`. To check the final
APK and the source rules against this file or saved `-XX:+PrintCompilation`
logs, run
`python3 tools/android/gameplay_profile.py check PATH --samples LOG...`.
The ordinary APK check above still verifies both embedded profiles against
the actual DEX files. For a full replacement from your own recordings,
`collect --apk PATH LOG...` uses only the supplied logs.

## Run in an emulator window

Finish building and checking the APK before booting a shared machine's
emulator. Group checks of the same build and AVD in one session when they
can share app data. Keep cold starts, clean installs and upgrades separate
where the starting state matters. Shut down the emulator you started as
soon as you have collected the results.

Before a long performance run on a new AVD, take a short
[performance report](#performance-report). Check the maximum in
`Java heap used (bytes)` and the blocking GC time. The heap size in the
AVD configuration can differ from the limit the app actually received.

Start an API 29 or later phone AVD in Android Studio's Device Manager. You can
also use the SDK's `emulator -avd <name>` command. From the repository root:

```sh
adb install -r android/app/build/outputs/apk/localRelease/app-localRelease.apk
adb shell am start -n com.openggf.android.dev/com.openggf.android.MainActivity
```

If more than one device is connected, pass `-s <serial>` to each `adb` command.

In **Your Games**, choose **Locate a game** and select your cartridge images
or a Sonic CD `.chd` from Japan, Europe or the USA. If you skip setup and
restart without any games,
**Add your games** opens the same Android picker. Long-press the first file to select
multiple files. If the folder contains only files you want to import, you can
also choose **Select all** in the picker menu. The app copies selections into
private storage excluded from backup. Settings and saves live in the app's
data and survive restarts. **Locate a game** can import files from Download.
Folder scans need a different folder or a subfolder. In **Settings → Files**,
select a game to replace its file or **ROM folder** to scan for games.
Review the changes and choose **Save** to keep them.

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

Tap the title picture to start. To enter a title code, tap the arrows on
the pad and use **A**, **B** and **C**. To press **A** and **Start** together,
hold **A** with one finger and tap the picture or the play button with another.
On Sonic CD, enter the code at **PRESS START**, before opening the menu.

In Sonic 2, choose **Options** and move to **Sound Test**. Use Left and Right
to change the number, **A** to add 10 in hexadecimal and **B** or **C** to
play it. For Level Select, play **19**, **65**, **09**, **17** in order. Tap
**Start** to return to the title, then hold **A** and tap **Start** on
**1 PLAYER**.

Other native menus show a directional pad, a gold check to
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

To play with a friend using one controller, set **Settings → Controls →
Player 1 controller** to **none**. Touch stays Player 1 and the controller
becomes Player 2. On **auto**, using a controller takes over from touch.

Tap Pause or use Android Back to open **Paused**. From there you
can resume, open Settings, or return to the main menu. If OpenGGF can keep the
game in memory, the shelf offers Resume. When leaving would lose unsaved
progress, the panel asks before leaving.

<a id="choose-a-side-for-each-control"></a>

### Arrange the touch controls

Open **Settings → Touch controls** from the game shelf or while paused.
To start from a ready-made layout, open **Presets** and pick **Standard**,
**Left-handed**, **CD mobile** or **Large controls**. The last two give you
a fixed D-pad or more room for your thumbs, respectively.

1. Tap a control and drag it into reach. The toolbar folds away while
   you drag. Tap the pencil to bring it back. Tap the background to hide it.
2. Tap **−** or **+** to resize just that control. Use the four arrows for
   small adjustments. The next-control button cycles through the controls
   even if one covers another. Tap a tool to see its name.
3. Open **Style** to choose the floating stick or fixed D-pad, change the
   outlines, contrast or opacity, or turn vibration on or off.
4. Use **Preview buttons** to switch between Jump, ABC + XYZ and Debug.
   Previewing a layout doesn't unlock debug mode or change the game.
   Jump has its own position. A, B, C and Start share positions between
   the six-button and debug layouts. In Heroes mode X and Z switch team members.
5. Tap the play symbol to try the controls without affecting the game.
   Try a roll or a spin dash. Tap the pencil to return to editing.

An overlap warning means two controls share space in at least one layout.
Check the other previews if you can't see the overlap. Keep your thumbs clear
of the phone's edge gestures when you place a button near the glass. The
layout adapts to the available space and the screen's physical size.

**Undo** reverses one edit, including a whole drag or a preset. Reset just
the selected control to put it back in its automatic position, or use
**Reset all** to start over. The tick saves the layout on this device.
The cross or Back discards the draft. Upgrading keeps existing side, size,
opacity and vibration choices until you change them.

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

The engine CPU percentage compares thread time with elapsed time between
swaps during play. It includes work outside the timed phases. CPU_ONE_UPDATE
shows the timed work for pictures with exactly one game update. SWAP_WALL
includes time waiting in swap, while SWAP measures only CPU time. The report
also counts batches and divides total update time by the number of updates.
Process age and the installed compiler settings help compare runs. Every eleventh
picture splits drawing CPU time into texture and buffer uploads, draws and
target changes, overlays (including touch controls) and the rest. These
samples include the cost of reading the clock. Percentiles needn't add up.
There’s no countdown during measurement. About once a second the game reads
the thread’s last core and that core’s current frequency if available.
The readings are consecutive, so the thread may move between them. A star
marks the driver’s value, which may be the requested speed.

Advanced → Show performance panel turns on the live panel that desktop players
open with P. It stays on through game launches and level loads until you turn
it off or close the app.
