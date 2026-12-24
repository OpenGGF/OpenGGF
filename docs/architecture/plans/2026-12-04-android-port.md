# Android version of OpenGGF

Date: 2026-12-04. Status: round 1 in progress on `feature/ai-android-port`.
Measured on `next` at `426db5ecc7`.

## Summary

OpenGGF can reach Android without a fork. The desktop build's own class files
convert to Android's DEX format today with no source changes. What needs
replacing is the thin layer between the engine and the operating system: the
window, OpenGL, sound output, files and networking.

The plan is:

- **One engine, two hosts.** All game, level, physics, audio synthesis and
  rendering logic stays where it is. Desktop and Android each supply a small
  host layer behind shared interfaces.
- **The Android app consumes the Maven build's output.** It never compiles its
  own copy of engine source.
- **Every pull request checks portability**, so a desktop change that would
  break Android fails before it merges.
- **Each phase merges into `next` by itself** and leaves desktop working. There
  is no long-lived Android branch.

Phase 0 answers the main open question, whether Android's runtime is fast
enough and has enough memory. Nothing else should start until it does.

## Round 1: an APK for the emulator

Round 1 takes the shortest path through Phases 0 to 5. Phase 0's checks run alongside the other
work instead of before it. The phase exit checks still apply before any public build.

**Done when** a debug APK, on Android 14 and Android 16 emulators:

1. Opens the real OpenGGF hub, drawn by the engine through OpenGL ES.
2. Adds a ROM with Android's file picker.
3. Starts and plays the first level of Sonic 1, Sonic 2 and Sonic 3 & Knuckles, with sound.
4. Can be played with simple touch controls and with the emulator's keyboard.
5. Survives going to the background and returning.

Not in round 1: multiplayer, separate mods, editors, video capture, Sonic CD, text shaping for
scripts that need FreeType, layout editing for touch controls.

### Shared contract

All new interfaces live in `com.openggf.platform` and mention neither LWJGL nor Android types.

| Piece | Contract |
| --- | --- |
| `platform.gl.GL` | Static methods and constants with the names the engine already uses. Delegates to one installed `GlDriver`. Semantics are the subset shared by desktop GL 4.1 core and ES 3.0 |
| `platform.memory` | Stands in for the `MemoryStack`, `MemoryUtil` and `BufferUtils` calls engine code makes |
| `platform.PlatformHost` | Installed once before the engine starts. Supplies the window, storage locations, capabilities, PCM device and gamepad source. Desktop is the default |
| `platform.HostWindow` | Everything `Engine` asks of GLFW: events, sizes, safe area, refresh rate, swap, focus, clipboard, text input. Key codes keep their GLFW values |
| `platform.StorageLocations` | Resolves `saves`, `mods`, `config.yaml`, ROMs and similar. Desktop results stay exactly as they are |
| `com.openggf.desktop` | GLFW windows, desktop GL, OpenAL, and desktop runtime services |
| `android/` | Gradle project with the Android host. Consumes Maven's classes |

## Android 10 support

Measured on the packaged engine at `dd5c7e8f16`: D8 converts it at minimum API 29 with no errors, but
about 1,380 calls remain to Java APIs that Android 10 lacks. The largest groups are `Stream.toList`
(576), `Optional.orElseThrow` (147), `HexFormat` (134), `Path.of` (87) and record reflection (67).

| Gap | Answer |
| --- | --- |
| Record reflection (`Class.isRecord`, `getRecordComponents`), used by rewind, saves, settings and the Mod API surface | An engine-owned `com.openggf.platform.Records` facade. Desktop uses the JDK. The minSdk 29 APK uses an index generated from class files' `Record` attributes across all API levels because D8 desugars records for the entire APK. The Android-only Jackson binding uses the same index |
| Simple newer methods (`Stream.toList`, `Optional.orElseThrow`, `readAllBytes`, `String.lines`, `Collectors.toUnmodifiable*` and similar) | Rewritten while packaging, or Android's core library desugaring, whichever the checker proves complete |
| `HexFormat`, `ClassValue`, `StackWalker`, `MethodHandles.privateLookupIn` | Small engine-owned equivalents in shared code |
| Android 11 to 14 host APIs (window insets, frame rate, back handling, backup rules) | Version checks in `android/` only |

Gameplay must still match desktop frame for frame on every supported version.

## What was measured

| Question | Result | Limit of the evidence |
| --- | --- | --- |
| Do Java 25 class files convert to DEX? | Yes. D8 9.5.34 converted all 12,009 engine classes in 9 seconds with no errors, at minimum API 31, 33 and 34. Output is about 27 MB | Converted only. Nothing has run on Android |
| Do the runtime libraries convert? | Yes: Jackson, SnakeYAML, ICU4J, ASM, Commons Lang and QR code, 5 MB in total | As above |
| Which JDK APIs are missing on Android 14? | About 750 references remain after D8's rewriting, in a few families ([list](#jdk-apis-to-replace)) | Compared by class and method name; excludes `tools` and `bench` |
| How much of the engine touches OpenGL? | 100 source files call 113 distinct functions | Counted from bytecode, excluding `tools` and `bench` |
| How much touches GLFW? | 14 source files. Key constants are inlined by the compiler and need nothing at run time | As above |
| How much touches sound output and fonts? | OpenAL: 1 file. FreeType and HarfBuzz: 1 file. STB image and Vorbis: 4 files | As above |
| Do the shaders work on OpenGL ES? | 21 of 30 compile as ES 3.0 with only a new header. The other 9 fail on 1D textures, uniform initialisers and one `texture2D` call | Compiled with `glslangValidator`; not drawn |
| Is sound synthesis affordable? | The default `fast` FM core is far cheaper than the accurate one, which [cost about 6% of a desktop core](../validation/2026-08-29-nuked-opn2-port-performance.md) before a [later 45% cut](../../archive/2026/research/audio/2026-11-11-nuked-run-clocking.md) | Desktop figures. Phones are several times slower |
| Is the needed graphics level common? | 98.2% of handhelds support OpenGL ES 3.2, and 99.5% support 3.0 or later ([Google](https://developer.android.com/about/dashboards)) | Play Store devices |

Not yet measured: frame time and garbage-collection pauses on a phone, heap use
with rewind on, whether gameplay is bit-identical to desktop, installed size,
and sound and touch latency. [Reproducing the measurements](#reproducing-the-measurements)
has the method.

## Approach

### Chosen: Android's own runtime (ART) with replaceable hosts

The engine already has several of the seams this needs:

| Need | Existing seam |
| --- | --- |
| Frame loop | `Engine.LiveEndpoints` already takes render, swap, swap interval, display output and clock as parameters |
| Sound output | `AudioPresentationSink`, with `OpenAlPcmSink.Device` below it |
| Controllers | `GamepadStateSource` |
| ROM identification | `RomImageCatalogue` finds games by content, not filename |
| First launch | `MenuSetupGuide` already has a "Your games" step |
| Pointer menus | `MenuInput.Pointer` through `MenuPointerRuntime` |

### Alternatives considered

| Option | Why not |
| --- | --- |
| **Bundle a desktop JVM**, as Minecraft Java launchers for Android do. [Java 25 builds exist](https://github.com/AngelAuraMC/angelauramc-openjdk-build/releases/tag/download_jre25) (36 MB for arm64) | Kept as the **fallback** if Phase 0 fails. It would run mods and networking unchanged. But it depends on a small community's patched JVM and LWJGL, still needs an ES renderer or a translation layer, and runs a second VM inside the app |
| GraalVM native image, as desktop native builds use | The current native toolchain targets desktop only. Android would need a different, separately maintained one |
| LWJGL on ART | LWJGL's [own Android branch](https://github.com/LWJGL/lwjgl3/tree/android) last changed in 2017 |
| Rewrite in Kotlin, C++ or another engine | Creates the second engine we want to avoid |

## Keeping one codebase

### Layout

```text
pom.xml, src/main/java        the engine and desktop host (Maven, as today)
  com/openggf/platform/         new: host interfaces, no LWJGL or Android types
  com/openggf/desktop/          new: GLFW, desktop GL, OpenAL, desktop runtime services
android/                      new: Gradle build and Android host only
```

Keep the single Maven module. The Android build takes the packaged engine
classes, leaves out `tools`, `bench` and the desktop host, converts the rest with
D8 and adds the Android host. Splitting Maven into modules would disturb the
test runner, mod SDK and release scripts without helping Android.

### Rules

1. Engine code never asks "is this Android?". It asks the host for a capability,
   such as `canRunExternalProcesses` or `hasTouch`.
2. Only host packages may link to LWJGL, Android or JVM-only APIs. A guard test
   lists today's exceptions and the list may only shrink, like the existing
   architecture ratchets.
3. Android work adds no gameplay branches. A difference in game results between
   the two hosts is a bug.
4. `android/` contains no game logic. Anything useful on desktop, including the
   touch overlay, lives in the shared engine.
5. The platform slice depends only on Java and its own types. Desktop providers
   live in a separate slice and are selected through service descriptors. Android
   supplies its host and GL driver at startup.
6. The Mod API surface does not change. No shipped example mod links to LWJGL at
   run time; only test code does.

### Portability checks on every pull request

These need no ROM, emulator or device:

| Check | Catches |
| --- | --- |
| Convert the engine with D8 | Class-file features Android cannot take |
| Compare JDK calls with the minimum Android version | `List.getFirst()` on Android 14, `java.net.http`, and similar |
| Compile each shader as ES 3.0 | Desktop-only GLSL |
| Host-package guard | New direct LWJGL or JVM-only use |

## Design by area

### Graphics

- Add an engine-owned `GL` class with the same method names the engine already
  calls, backed by a desktop or an ES driver. Most of the 100 files change only
  their imports.
- Target **OpenGL ES 3.0** features so that software-rendered emulators work too.
- Replace the desktop-only uses in shared code, so both hosts run the same path:

  | Desktop only | Replacement |
  | --- | --- |
  | `GL_TEXTURE_1D` (11 files, 4 shaders) | 2D texture, one texel high |
  | Unsized `GL_RED` storage | `GL_R8` |
  | `glGetTexImage` in `PaletteTextureOwner` | Keep a CPU copy, or read through a framebuffer |
  | `glMapBuffer`, `glDrawBuffer` | `glMapBufferRange`, `glDrawBuffers` |
  | `glColorMaski`, `glGetTexLevelParameteri` | Avoid; these need ES 3.1 or 3.2 |
  | Uniform initialisers in GLSL | Set the value from Java |

- Keep one set of shader files. The loader adds the right version and precision
  header.
- Develop and test this **on desktop**. Linux Mesa and NVIDIA drivers offer ES 3.2
  without a display, so the existing offscreen pixel tests can run against both drivers.
- RetroArch display shaders stay off on Android at first.

### Frame loop and app lifecycle

- Run `Engine` on one dedicated thread that owns the GL context, as on desktop.
  The Android UI thread only queues input and lifecycle events.
- Keep the existing pacing code. Feed it the panel's refresh rate and request
  60 Hz (50 Hz for PAL) with `Surface.setFrameRate`.
- Going to the background pauses play, stops sound and finishes pending saves.
  Returning shows the pause menu.
- Keep the GL context when the surface goes away. If Android destroys it, rebuild
  all graphics resources without resetting the game.
- If Android kills the process, the next launch opens the hub with saves intact.
  Restoring mid-level play is out of scope for the first release.

#### Engine host integration

Call `Engine.run(PlatformHost)` on the rendering thread. Open its first drawable
surface and install the graphics driver before returning from `openWindow`.
Deliver window, input and lifecycle events inside `pollEvents`, including while
the app is paused. Report safe insets and framebuffer size in physical pixels,
pointer positions in top-left window coordinates, and output epochs whenever
the panel or surface changes. The engine requests the simulation refresh rate
through `requestFrameRate`.

On suspension the engine stops ticking and presenting, clears held input,
silences audio and flushes pending saves. When a retained surface becomes
current again, send `SURFACE_REGAINED` and `RESUME`. Gameplay resumes in the
existing user-paused presentation. A context loss parks the engine. In-place
recovery still needs resource invalidation and recreation for the graphics
manager, shader and framebuffer owners, atlas and ROM art textures, fonts,
and per-screen and per-level renderer caches. A surviving game session cannot
reuse those GL names. For round 1 retain the context across backgrounding and
restart the engine process after a true context loss. A normal shutdown still
expects a current GL context for renderer cleanup.

Supply private roots through `StorageLocations`. Deliver locally copied ROM
paths, or an empty cancellation result, via the setup picker's engine-thread
callback. Use `QueuedPcmSink` with a host `PcmDevice` to share the speaker queue
and playback-rate controller. The text-input lease calls `editing`, `reset`
and `caretRectangle` on the host; deliver Unicode commits and composition
through the window event interface.

### Screen shape

Playfield height stays 224 pixels. On a 20:9 phone (2400×1080, about 6.5 inches)
filling the height gives:

| Picture | Width on screen | Free space each side |
| --- | ---: | ---: |
| 4:3 (320 wide) | 1543 px | 428 px (27 mm) |
| **16:9 (400 wide)** | 1929 px | 236 px (15 mm) |
| 21:9 (528 wide) | Limited by screen width; picture is 1018 px high | 0 |

**Default to 16:9 with `NATIVE` widescreen drawing**, the same as the setup guide's
Balanced style. Gameplay then happens in the centre 320 pixels and the outer 40 on
each side are scenery. Touch controls can cover the bars and that scenery, again
27 mm each side, without hiding anything the simulation can act on.

Also needed:

- An `AUTO` aspect choice that picks the best preset for the screen. Test whether a
  496-pixel (20:9) preset is worth adding; widths must stay multiples of 16.
- Keep menus and controls clear of camera cut-outs, rounded corners and gesture areas.
- Integer scaling stays optional. It wastes too much of a small screen as a default.
- Tablets and unfolded foldables use 4:3 or 16:10, with controls near the lower corners.
- Handle resizing for split screen and folding. Declare the app as a game: Android 17
  [exempts games](https://android-developers.googleblog.com/2026/02/prepare-your-app-for-resizability-and.html)
  from its large-screen orientation rules.
- Landscape first. Portrait, with the picture above the controls, can follow.

### Touch controls

Present touch as a virtual controller through `GamepadStateSource`. Bindings,
recordings and gameplay code then need no changes.

| Control | Behaviour |
| --- | --- |
| Left thumb | Eight-way pad that follows the thumb, with a fixed option. Down gets a wider zone so spin dash is reliable |
| Right thumb | One large jump button. A second button appears only when the game or character uses it |
| Small buttons | Pause, and rewind when it is enabled |
| Android Back | Pause in play; back in menus |

- Let a thumb slide between buttons without lifting.
- Hold a quick tap until the game has read it once, so taps between frames are not lost.
- Offer size, opacity, position, left-handed layout and vibration settings.
- Hide the overlay when a controller is used; show it again on touch.
- Draw it in the shared engine following the `ui-design-language` skill. It can then be
  tested on desktop with a mouse and captured offscreen.
- Menus: tap selects and confirms, drag scrolls. Audit every screen for targets that
  are too small (about 9 mm) and for anything that relies on hover or a keyboard.
- Text entry connects Android's keyboard to the existing `TextInputSession`.

The round 1 engine pad uses a fixed directional pad, jump and Start, drawn
in native pixel units. A touch host sends stable pointer IDs to `Events.touch`
and sends system Back to `Events.backRequested`. Menu taps and drag scrolling
use the existing pointer path. The GLFW host can feed the same path with
`-Dopenggf.touch.mouse=true`. On an existing desktop setup, choose Balanced
display geometry before checking gameplay touch placement. Floating position,
secondary actions, rewind, layout editing and vibration are outside this slice.

### ROMs and other files

1. "Your games" opens Android's file picker. The app never asks for general storage
   access, and no ROM is bundled, linked or downloaded.
2. Accept any file type, several at once, since ROMs have no reliable type. Also accept
   files shared or opened from another app.
3. Copy each chosen ROM into private app storage, then let `RomImageCatalogue` identify
   it. Report unknown or wrong revisions with the existing messages.
4. Offer a folder choice that finds every supported game in it.
5. For a Sonic CD `.chd`, check free space and show progress. Reading it in place is worth
   testing, because `ChdHunkDecoder` already works from a file channel.
6. Exclude ROMs from Android cloud backup; include saves and settings.
7. Add save export and import, since uninstalling deletes private storage.

Today many paths are relative to the working directory (`saves`, `mods`, `projects`,
`crash-reports`). One storage-locations interface should own them all. Desktop keeps its
current folders.

### Sound

Add an `AudioTrack` implementation of `OpenAlPcmSink.Device`, moving the interface out of
the OpenAL class first. Keep the current queue and rate control. Handle audio focus,
headphone removal and Bluetooth changes. Use `fast` FM by default and keep `accurate` as
an option. Move to the native Oboe library only if latency measurements call for it.

### Native code

Aim for none in the first release, which avoids 16 KB page and per-processor builds.
Use Android's image decoder, text shaping and Vorbis support in place of STB, FreeType
and HarfBuzz. Decoded audio must match desktop closely enough for music loops.

### Mods

Mods are Java JARs, and Android cannot load those directly.

- **First release:** bundled mods only, converted when the app is built.
- **Later:** validate the JAR as today, convert it on the device with D8, then load the
  read-only result. The existing trust prompt stays.
- Google Play [forbids apps downloading executable code](https://support.google.com/googleplay/android-developer/answer/16559646)
  from elsewhere. A Play build would need this feature removed, while a direct-download
  build would not.

### Multiplayer

Move `java.net.http` and the JNDI server lookup behind a transport interface, then supply
Android versions. Apps targeting Android 17 also need permission to use the local network.
This is not needed for the first release.

### Off on Android at first

Level and Stageplay editors, video capture through FFmpeg, Discord status, the development
patch loader, and anything that starts another process. Menus hide these through host
capabilities.

### JDK APIs to replace

References left on Android 14 after D8, excluding `tools` and `bench`:

| Family | References | Answer |
| --- | ---: | --- |
| `List.getFirst`, `getLast` and similar | 306 | Rewrite to a helper while packaging; built in from Android 15 |
| Buffer methods such as `ByteBuffer.flip` | 169 | Probably a checker false alarm. Confirm in Phase 0 |
| Virtual and built threads | 63 | Engine thread factory |
| `java.net.http` | 52 | Transport interface |
| Process control | 42 | Desktop host only |
| `StringBuilder.isEmpty`, `Files.readString` and `writeString` | 50 | Packaging rewrite |
| JNDI, memory statistics, `ScopedValue`, `System.Logger`, `Lookup.hasFullPrivilegeAccess` and others | 64 | Small replacements |

## Device support

| | Proposed |
| --- | --- |
| Minimum | **Android 14** (API 34): 56.3% of active devices in [October 2026](https://composables.com/android-distribution-chart) |
| Target | Android 17 (API 37) |
| Processors | No native code, so any; arm64 is the tested one |
| Graphics | OpenGL ES 3.0 |
| Memory | Set from Phase 0 |
| Devices | Phones, tablets, foldables, gaming handhelds. Chromebooks and Android TV untested at first |

Android 14 is the first version with the record reflection that rewind depends on.
Android 13 would raise coverage to 68.1%, and some gaming handhelds still run it, but needs
generated record metadata plus replacements for `Stream.toList` (573 uses) and `HexFormat`.
Decide after Phase 0.

## Testing

| Layer | What it covers | Where it runs |
| --- | --- | --- |
| Existing JVM tests | Gameplay, audio, menus | As today |
| Portability checks | D8, JDK calls, shaders, host guard | Hosted CI, every pull request |
| ES renderer on desktop | Existing pixel tests with the ES driver | Local and CI, no Android needed |
| Emulator, no ROM | Install, launch, lifecycle, rotation, file picker with a fake provider, touch, the standalone sample game | Hosted CI, nightly and for Android changes |
| Emulator with ROMs | Trace replays and state digests compared with desktop | Local or self-hosted only; ROMs never go to hosted CI |
| Real devices | Speed, heat, sound and touch latency, controllers, cut-outs | By hand before each public build |

The emulator is right for correctness and lifecycle work; on Linux it needs KVM. It
cannot judge speed, latency or touch feel, so **real hardware is
required**: at least one mid-range phone from Phase 0, plus a tablet or foldable and a
gaming handheld before beta. Emulator images: Android 14 and 17 phone, and one tablet.

## Phases

Sizes compare the phases with each other; they are not time estimates. Each phase ends only
when its exit check passes.

| Phase | Outcome | Size | Needs |
| --- | --- | --- | --- |
| 0 | Proof the engine runs well on ART | S | A mid-range phone |
| 1 | Portability checks and JDK clean-up | M | 0 |
| 2 | ES renderer, proven on desktop | L | 0 |
| 3 | Android app opens to the hub | L | 1, 2 |
| 4 | Playable with a controller | M | 3 |
| 5 | Playable by touch: **public alpha** | L | 4 |
| 6 | Reliable across devices: **beta, then release** | L | 5 |
| 7 | Mods and multiplayer | L | 6 |

Phases 1 and 2 can run in parallel.

### Phase 0: feasibility

- [ ] Throwaway Android app containing the converted engine: no graphics, silent sound.
- [ ] Run one level each from Sonic 1, 2 and 3&K from recorded input, on the emulator and a phone.
- [ ] Record frame time (median and 99th percentile), garbage-collection pauses, heap with
      rewind on and off, and cost of both FM cores.
- [ ] Compare per-frame game state with desktop.
- [ ] Confirm record reflection, the buffer methods and Jackson work.

**Exit:** on the phone, game logic plus `fast` sound stays under 8 ms at the 99th percentile,
half of a 60 Hz frame. Heap fits the app limit with rewind on, at a reduced history if needed.
State matches desktop, or each difference has a known cause. Record the results in
`docs/architecture/validation/`. If speed or memory fails and profiling finds no reasonable
fix, test the bundled JVM before going further.

### Phase 1: portability

- [ ] Add the four [portability checks](#portability-checks-on-every-pull-request) to CI.
- [ ] Add `com.openggf.platform` with capabilities, storage locations, threads and transport.
- [ ] Remove the remaining [JDK gaps](#jdk-apis-to-replace) from shared code.
- [ ] Generate the Android engine package from the Maven build.

**Exit:** the checks pass with no exceptions beyond the recorded list; desktop smoke is unchanged.

### Phase 2: renderer

- [ ] Add the `GL` class and desktop driver; move the 100 files over in small groups.
- [ ] Replace the desktop-only OpenGL uses.
- [ ] Add the ES driver and an ES option for the offscreen test context.

**Exit:** the pixel tests pass on both drivers, and desktop frame time does not regress.

### Phase 3: Android app

- [ ] Extract the window from `Engine` into a host interface; move GLFW behind it.
- [ ] Create `android/`: activity, engine thread, surface and lifecycle.
- [ ] Add image, font and text-entry hosts.
- [ ] Add the emulator CI job.

**Exit:** on the emulator, the hub opens and the standalone sample game plays. It survives
backgrounding, resizing and a lost GL context.

### Phase 4: ROMs, sound and controllers

- [ ] File and folder picking, sharing, backup rules and save export.
- [ ] `AudioTrack` output with focus and device changes.
- [ ] Controllers with the existing mappings and prompts.

**Exit:** a clean install can add its own ROMs and finish the first act of Sonic 1, 2 and 3&K
on a phone, with correct sound and saves that survive a restart.

### Phase 5: touch and public alpha

- [ ] Touch overlay, layout editor and settings.
- [ ] `AUTO` aspect, safe areas and tablet layouts.
- [ ] Touch audit of every reachable menu.
- [ ] Signing, an APK in the release workflow, and an install guide.

**Exit:** people who have not seen the app can install it, add a ROM and clear a first act by
touch without help.

### Phase 6: hardening and release

- [ ] Test the device list for speed, heat, memory and latency. Add quality presets if needed.
- [ ] Optional crash-report sharing through the existing crash files.
- [ ] Accessibility: control size, contrast, reduced motion and vibration off.
- [ ] Full first-party routes by touch and by controller.

**Exit:** no known crash or save loss on the device list, and a 30-minute session holds 60 FPS
on the mid-range phone.

### Phase 7: mods and multiplayer

- [ ] On-device mod conversion, validation and loading.
- [ ] Android transport, local-network permission and Time Attack rooms.

**Exit:** a JAR built for desktop loads unmodified, and a phone and a PC can race each other.

## Risks

| Risk | Response |
| --- | --- |
| ART is too slow or pauses too often | Phase 0 measures first; `fast` FM; reduce rewind history; bundled JVM fallback |
| Heap limit. Desktop assumes far more memory than Android gives an app | Phase 0; configurable rewind and sound history |
| Game results differ from desktop, for example through floating-point maths | Digest comparison; use `StrictMath` where it matters |
| `GL` migration conflicts with other work | Small import-only pull requests; a guard stops new direct use |
| Desktop work breaks Android | Checks on every pull request |
| A future Java release outpaces D8 | The D8 check fails first; pin the D8 version |
| Trademark complaints or store removal | Ship direct downloads first; no Sega art in the icon, listing or screenshots |

## Distribution

Publish a signed APK with each GitHub release. Consider F-Droid next, since the engine is
GPLv3, and Google Play last because of the mod restriction and trademark exposure.

Android now [requires verified developers](https://developer.android.com/developer-verification/guides)
for normal installs in four countries, and globally from 2027. Unregistered apps can still be
installed through a longer warning flow or by ADB. Registering means verifying an identity and
claiming a permanent app ID.

## Owner decisions (2026-12-04)

- No baseline phone. The emulator gates round 1; the engine should suit most phones.
- Minimum version was Android 14; on 2026-12-05 the owner lowered it to **Android 10 (API 29)**, so
  older phones such as a Huawei P30 Pro on EMUI 12 can run it. See [Android 10 support](#android-10-support).
- Separate mods are out of scope. The app may ship bundled mods later.
- Developer verification and the permanent app ID wait until public distribution. Debug-signed
  APKs are enough for now.

## Reproducing the measurements

Use JDK 25 and a compiled checkout. Phase 1 turns the first three into permanent tools.

```bash
# DEX conversion. r8.jar: com.android.tools.r8:r8:9.5.34 from Google's Maven repository.
jar cf engine.jar -C target/classes com
java -cp r8.jar com.android.tools.r8.D8 --release --min-api 34 \
  --lib "$JAVA_HOME" --classpath <each runtime jar> --output dex engine.jar
```

- **JDK calls:** animal-sniffer 1.29.2 with ASM 9.9.1 and the
  `com.toasttab.android:gummy-bears-api-34:0.16.0` signatures, ignoring engine and library
  packages. Call `setSourcePath(List.of())` first or the checker fails. Then drop any reference
  absent from the generated DEX method table, because D8 has rewritten it.
- **Shaders:** replace the `#version` line with `#version 300 es` and high-precision defaults,
  then run `glslangValidator` on each file in `src/main/resources/shaders`.
- **LWJGL use:** visit every method with ASM and count references to `org/lwjgl`. Source imports
  overstate it because constants are inlined.
