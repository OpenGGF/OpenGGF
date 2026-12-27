# Mod session qualification

The [isolated player](../../docs/modding/isolated-sessions.md) is a developer build. Ordinary launches run trusted mods in the game itself, as in 0.8, and never start a worker.

The isolated player starts a separate game for every group chosen in **Mods**. Treat the game process as hostile from its first instruction. The trusted player handles the system window, controllers, audio output, document picker, package store, explicit cartridge grants and profile commits. The game process gets its own engine, mods, decoder, GL context and rewind history. It can terminate unexpectedly or deliberately give a false answer.

## What needs to be installed

| System | Required runtime | Shipping constraint |
| --- | --- | --- |
| Linux | [Launcher and requirements](linux/README.md), a private Java 25 runtime and Mesa software rendering | Needs working user namespaces, bubblewrap, the seccomp filter and a systemd user manager with the required resource controllers |
| Windows | [LPAC supervisor and Job Object](platforms.md), private Java 25 runtime and OSMesa | Requires native qualification and the release marker |
| macOS | [Signed helper, private scratch directory and reaper](platforms.md), Java 25 and OSMesa | Experimental until qualified and signed. The deny-by-default Seatbelt profile uses a deprecated platform interface |
| Android | [Dedicated isolated service](../../android/README.md#check-session-isolation) with offscreen GLES and bounded in-memory storage | Only in the separate isolated apps. Included examples on API 29+. Creator DEX on API 34+. Every other APK omits the service and executable imports |

The desktop launcher resolves its companion directory beside the running binary or JAR. Replacing the installed launcher, runtime, player, or OS compromises that boundary. Install the whole distribution in a directory other users cannot modify. A product without a qualified runtime must refuse to launch a mod. The SDK's local author command is a separate, unsandboxed tool for sources you control.

## Exercise the packaged game on Linux

Run the following from the repository root with Java 25. The build uses the repository queue and produces the distribution JAR and example packages. The staging command requires a fresh output directory and refuses overlays. The examples assume Bash.

```bash
python3 tools/testing/maven_queue.py -Dmse=off -Puniversal-jar,all-builtin-mods -DskipTests package
jar=$(echo target/OpenGGF-*-jar-with-dependencies.jar)
python3 tools/mod-isolation/package_worker.py "$jar"
javac --release 25 -proc:none -cp "$jar" -d target/qa \
  tools/mod-isolation/{CheckSession,CheckProfile}.java \
  tools/mod-isolation/timing/com/openggf/isolation/probe/FrameTransfer.java
java --enable-native-access=ALL-UNNAMED -cp "target/qa:$jar" CheckProfile
java --enable-native-access=ALL-UNNAMED -cp "target/qa:$jar" CheckSession target/bundled/hello-scene-*.jar 90
```

[CheckProfile](CheckProfile.java) builds a disposable Java mod with no cartridge. After checking that the player can read a temporary marker and bind a loopback port, the probe requires both operations to fail inside registration. It visits the same profile three times to check that a trial leaves the save untouched and the next normal visit advances it. The test uses no outside peer or personal file.

For a cartridge run, pass the game ID and a directory containing the original, verified cartridge. The probe selects media by fingerprint. It keeps saves in a private temporary profile. Use an appropriate scheduler allocation for long or repeated runs.

```bash
java --enable-native-access=ALL-UNNAMED -cp "target/qa:$jar" CheckSession target/bundled/mica-and-talon-*.jar 900 S2 "$ROM_DIRECTORY"
```

[CheckSession](CheckSession.java) uses the production launcher and protocol. It checks for a nonuniform picture and a successful save acknowledgement. It counts audio frames and non-silent blocks without playing them. The first picture includes process startup. Later intervals measure the pictures consumed by this probe, including scheduler delays. A missed poll can skip an older picture. The probe sends logical Start, movement and rewind on longer runs. An interval alone cannot establish the incremental cost of isolation, gameplay correctness or an end-to-end mod playthrough.

### Test a signed catalogue through to playback

Use the staged engine JAR from above and a private disk-backed scratch
directory. Run this on a supported Linux host with JDK 25.

```bash
python3 tools/mod-isolation/catalog/check_session.py "$jar" --scratch "$TMPDIR"
```

The [probe](catalog/CheckSignedSession.java) uses the production transport,
signing tool, catalogue, package store and game launcher. Only the test JVM
trusts its temporary loopback HTTPS certificate. It loads both distribution
files and verifies an empty WebZone gallery signed with its own temporary key.
Two separate keys approve two versions of the [storage fixture](CheckProfile.java). No live
catalogue, cartridge or user profile is needed.

Require `PASS signed HTTPS catalogue to isolated game`. Check that the trial
leaves no profile, a failed update preserves the installed bytes and a clean
version still runs after the server stops. The probe also exercises rollback,
uninstall, denied file and socket access, and persistent revocation through
both the installed and loose file paths. The runner removes its keys, store
and compiled classes on exit.

### Compare frame costs

[The paired probe](frame-cost/run.py) takes the assembled engine JAR above
and a private disk-backed scratch directory. It builds a temporary runtime
with a [synthetic worker](frame-cost/IsolatedGameMain.java). Supply only an
engine build you trust. The fixture never loads a mod or cartridge.

```bash
agent-run --exclusive --cores 3 --mem 860M --est 30s --label "Compare mod frames" -- \
  python3 tools/mod-isolation/frame-cost/run.py "$jar" --scratch "$TMPDIR"
```

Both paths draw the same moving rectangle over a clear colour. Each pair
alternates its order and ends both draws with GL completion. The isolated
path includes the input round trip, readback, a fixed PCM block, frame
publication copies and a texture upload. The probe compares pixels outside
the timed region. Use `--smoke` to check the setup without collecting a
timing sample. These numbers measure the frame pipeline on this host.
They exclude real game simulation, audio playback, display and phone input
latency. Compare the [recorded measurements](../../docs/architecture/plans/2026-12-21-isolated-mod-sessions.md#linux)
only under comparable system load.

For Android, use [the standalone instrumentation build](frame-cost/android/build.py)
after building the Android engine JAR. It creates a separate test-only APK
without a launcher activity, storage grant or network permission. Only its
private copy of the service runs the same [synthetic drawing loop](frame-cost/FrameCost.java).
The real service's UID checks, Binder connection, pipes, GL driver and worker
window stay in the measurement. The APK has no package selection or gameplay.

Use a disposable emulator. Set `serial` to that emulator's serial number
and `TMPDIR` to a private disk-backed directory. Leave the device idle and
stop other heavy jobs during the measurement.

```bash
python3 tools/mod-isolation/frame-cost/android/build.py --scratch "$TMPDIR" \
  --output "$TMPDIR/frame-test.apk"
adb -s "$serial" install -t "$TMPDIR/frame-test.apk"
adb -s "$serial" shell am instrument -w \
  com.openggf.isolation.framecheck/com.openggf.android.FrameCostCheck
```

Require `FRAME_COST_OK` and 840 identical pairs. After 120 warm-up pairs the
probe reports the median, p95 and p99 of both paths and their differences
within each of the 720 pairs. Timings from an emulator with a software GPU
cannot predict a physical phone's frame budget.

The [Linux confinement tests](linux/tests/test_openggf_isolate.py) use a disposable fixture. Run the Windows and macOS [qualification probes](windows/probe/qualify.py) on their actual operating systems with [the CI workflow](../../.github/workflows/mod-isolation-platforms.yml). These check the restriction mechanisms using a small worker. Repeat a real game run on the staged, signed product before distributing it. A report or a tier file alone provides no runtime protection.

[FrameTransfer](timing/com/openggf/isolation/probe/FrameTransfer.java)
runs only in the desktop check and Android instrumentation. It times complete
pictures on the player's clock. `response_us` spans request flush to receipt
of the last byte, including any pacing, simulation, rendering and readback.
`tail_us` spans the first to the last completed read of that reply. It includes
scheduling and the remaining picture and audio transfer. It excludes startup,
the initial chunk, GL readback and presentation to the screen. Both give the
median and 95th percentile after warm-up. Neither measures the full cost of
isolation relative to an in-process game.

### Check the Windows and macOS renderer binding

[CheckSoftwareMesa](CheckSoftwareMesa.java) opens an OpenGL 4.1 core context
from a trusted OSMesa library using the same binding as the worker. It checks
all 71,680 pixels in a 320 × 224 clear and readback. It also runs on a
display-free Linux host with an OSMesa-compatible build and its dependencies.
Use the packaged names `osmesa.dll` and `libOSMesa.dylib` on Windows and
macOS respectively. Use a semicolon as the class path separator on Windows.

```sh
javac -proc:none -cp "$jar" -d target/qa tools/mod-isolation/CheckSoftwareMesa.java
java --enable-native-access=ALL-UNNAMED -cp "target/qa:$jar" \
  com.openggf.desktop.CheckSoftwareMesa "$OSMESA_LIBRARY"
```

This standalone test loads the library directly into the test JVM. Use a
trusted distribution only. Verifying the GL binding, running a real session
and qualifying the OS restrictions are three separate checks. The
[platform probes](platforms.md) use a disposable Java fixture.

## What crosses the boundary

* Before sending player data, verify the fixed protocol number and a build identity derived from the base version, revision and dirty flag. This catches mismatches and provides no assurance about package behaviour. The operating system must already have confined the worker.
* A selection contains at most 32 packages, each at most 128 MiB and at most 192 MiB in aggregate. The worker independently checks each digest before it opens the archive. It gets only explicitly granted cartridge bytes and an opaque save for the selected profile. A trial receives an empty profile.
* One request can be in flight. The response has a sequence number, one of three control layouts or the note that a shared level is over, a fixed 320 × 224 RGBA picture and at most 4,096 stereo frames of 48 kHz PCM. The host owns buffer sizes, rejects invalid counts and unknown layouts, and never decodes worker-provided media formats. Only host-defined failure messages reach the player.
* A worker can also be asked what one package is. It answers with a fixed code for a refusal or another kind of mod. For a level without code it sends a card of at most 128 KiB: the mod ID, game, level count, title, author and summary of at most 256 characters each, and a cover of at most 160 × 112 raw ARGB pixels. The host strips control characters, checks every bound and binds the card to the digest that it computed itself. A false card can mislead the player about the level and grants nothing: the level still runs in its own worker, with one cartridge and no save.
* The host retains Pause in every layout. The player supplies mapped buttons, pointer state and optional typing controls. While the game menu is open, F1 and the controller's north button send the same Details action to the local worker. Typing defaults off. Enabling it shares selected game keys and bounded printable ASCII while focused. The worker cannot read the clipboard, browse host files or ask the player to open a URL. A mod can imitate a prompt inside its picture. Never enter credentials into a game.
* Only the host asks for saves. It atomically replaces a bounded profile after a complete reply. The limit is 8 MiB per profile and 128 profiles. Archive contents and file names are interpreted only in the next worker. An update cannot silently inherit another version's saves. Explicit transfer starts from a copy.
* A stalled worker is closed independently of the game thread. Initial startup has a 60-second budget. A frame or save has a 12-second budget. Losing a worker can lose recent progress. Stop a game from the host-owned pause menu.

## Distribution and online play

The [catalogue publisher](catalog/README.md) signs exact metadata bytes offline.
No build carries the Marketplace feed. WebZone packs keep [their own source and
public key](../../CONFIGURATION.md#optional-mod-catalogue). Test with the [offline lifecycle suite](../../src/test/java/com/openggf/isolation/catalog/TestSessionCatalogLifecycle.java).
A signature authenticates the publisher's selection. Every selection still
requires isolation, including a file the engine ships.

[Controller pairing](multiplayer.md) belongs to the trusted desktop players. It exchanges only logical button masks, with explicit consent and timeouts. Each player has a separate isolated game. The service offers no mod-defined network packets, matchmaking, verified scores or deterministic synchronisation.

## Residual risk

Isolation reduces the consequences of a hostile package. It cannot protect the game state, picture, sounds or saves inside the chosen group from its other members. A mod can waste its allowance, refuse to exit, exploit bugs in the OS or renderer, or try to deceive the player. Keep the OS patched. Avoid enabling a platform on the strength of compilation alone. Check [what the boundary covers](../../docs/modding/isolated-sessions.md#what-the-boundary-covers) and require the [seven delivery checks](../../docs/architecture/plans/2026-12-21-isolated-mod-sessions.md) when changing this boundary.
