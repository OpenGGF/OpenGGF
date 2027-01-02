# Configuration Reference

This reference follows **0.8 on develop**, which matches 0.8.20270102. Published 0.7 packages may
have fewer settings and different menus.

The native build keeps `config.yaml` beside the executable. On macOS
the file sits beside `OpenGGF.app`. The universal JAR uses the working
directory. When you move an installation, put your settings in the
new location before the first launch. If you have only `config.json`,
put it there for migration.

The file holds **only the settings you have changed**. Each missing
key uses its built-in default, including changes in later versions.
Native downloads include the [reference template](src/main/resources/config.yaml)
as **`config.yaml.example`**. OpenGGF refreshes this example on
each launch. Copy the settings you want into `config.yaml` and keep
your changes there.

The file opens with `configFormat: 2`, which marks this sparse format. A `config.yaml`
written by an older build (one that copied every default into it) is converted once on
first load: keys still at their default are dropped, keys you changed are kept, and the
marker is written. One default changed before this format existed —
`gameplay.loadTimeSimulation` moved from `NONE` to `FAST` — so that value is treated as
the former default during the conversion; set `NONE` again afterwards if you want it and
it stays. On first run, a legacy `config.json` is migrated to `config.yaml` and backed up
to `config.json.bak`. Keys are grouped into nested YAML sections rather than flat enum
names.

When the engine cannot read an existing configuration, it leaves the
file in place and skips writes and legacy migration for that session.
This includes the hub's last selection. Discord Rich Presence stays
off until a later launch can read your preferences.

For development configurations where keeping the complete editable setting list is more
useful, set `config.preserveExplicitDefaults: true` before starting the engine. The
one-time sparse conversion will then retain every explicitly listed recognized setting.
The flag defaults to `false`, preserving the release behavior described above.

**Changing a default** (maintainers): change the `putDefault` line in
`SonicConfigurationService`, the value in `src/main/resources/config.yaml`, and the row in
this file. Nothing else: no migration, no version bump. `TestSparseUserConfig` fails if the
bundled template and the registered default disagree.

Key bindings accept either **GLFW key codes** (integers) or human-readable key names such as
`"SPACE"`, `"Q"`, and `"GLFW_KEY_F9"`. See the
[GLFW key token reference](https://www.glfw.org/docs/latest/group__keys.html) for the full list.
Common values are shown in the tables below.

---

## Sections

The `config.yaml` is organized into the following top-level sections:

**Normal sections** (relevant to all users):

| Section | Contents |
|---------|----------|
| `display` | Aspect preset, window autosize, display shader library, deadzone mode, color profile and expansion, FPS |
| `ui` | OpenGGF menu and editor language |
| `gameplay` | Normal-play hardware load-time simulation |
| `config` | Configuration-file persistence behavior |
| `input` | `player1` / `player2` key bindings, `pause` key and controller settings |
| `audio` | Enabled flag, hub music, region, FM core, DAC and FM6 settings |
| `multiplayer` | Personal profanity filter and player-chat visibility for every multiplayer scene |
| `characters` | Main character, sidekick, data select combos, Heroes mode and its switch keys |
| `roms` | ROM filenames for S1, S2, S3K; default game selection |
| `capture` | Trace and live video output, codecs, encoder settings and recording shortcut |
| `startup` | Title screen, master title, legal disclaimer flags |
| `hub` | Last focused game, dismissed game support notices and ignored legacy continue values |
| `mods` | Mod-zone title-card behavior |
| `rewind` | Live rewind enable/key, tape-coast parameters, audio history settings |
| `crossGame` | Cross-game feature donation enable and source |
| `launch` | Per-game master-title launch profiles |
| `discord` | Discord Rich Presence enable, show timer, show zone |

**`debug:` block** (developer/debug tooling — safe to ignore for normal play):

| Sub-section | Contents |
|-------------|----------|
| `debug.flags` | Debug subsystem, editor enable, collision view overlay |
| `debug.keys` | All debug/developer keyboard shortcuts |
| `debug.startup` | Level select on startup, S3K skip intros |
| `debug.playback` | BK2 movie path and playback control keys (unbound by default) |
| `debug.recording` | Gameplay input recording shortcut |
| `debug.traceRewind` | Key held during Trace Test Mode to rewind engine state |
| `debug.rewind` | Live-rewind determinism audit |
| `debug.traceRender` | Trace Test Mode / capture visibility flags |
| `debug.testMode` | Test mode enable flag and trace catalog directory |
| `debug.crossGame` | Data-select image regeneration overrides and coord-log key |
| `debug.window` | **DEPRECATED** manual width/height/scale — use `display.aspect` + `display.windowAutosize` instead |

> **Note:** `SCREEN_WIDTH_PIXELS` and `SCREEN_HEIGHT_PIXELS` are **derived** values computed from the
> `display.aspect` preset. They are never stored in `config.yaml`. `debug.window.width` /
> `debug.window.height` / `debug.window.scale` are deprecated; widescreen is driven by
> `display.aspect` profiles.

---

## Interface language

Open **Settings > Display > Language / Idioma** to choose from the installed language
catalogs. Names are shown in their own language. Confirming the choice edits the Settings
draft; **Save changes** applies the new language immediately. Cancelling or a failed save
keeps the current language. The startup legal notice also offers **Language / Idioma**
through its displayed details shortcut, before a ROM is loaded; that picker saves on confirm.

| Key | YAML path | Type | Default | Description |
|-----|-----------|------|---------|-------------|
| `UI_LANGUAGE` | `ui.language` | string | `auto` | `auto` follows the system language; an explicit BCP 47 tag such as `pt-BR` or `zh-Hant` selects a catalog. Missing translations fall back to current English. This changes OpenGGF menus and the editor, preserving original game text, machine identifiers and the JVM's default locale. |

Languages are discovered from packaged catalogs rather than an enum. A valid tag absent
from the current package remains a saved preference and uses the supported fallback.

```yaml
ui:
  language: "pt-BR"
```

## Display

| Key | YAML path | Type | Default | Description |
|-----|-----------|------|---------|-------------|
| `SCREEN_WIDTH_PIXELS` | *(derived)* | int | `320` | Logical pixel width — the Mega Drive native horizontal resolution. Derived from `display.aspect`; never stored. |
| `SCREEN_HEIGHT_PIXELS` | *(derived)* | int | `224` | Logical pixel height. All current aspect presets use 224, including PAL timing; derived and never stored. |
| `SCREEN_WIDTH` | `display` / `debug.window.width` | int | `640` | Actual window width in OS pixels. Derived from aspect preset when `display.windowAutosize=true`. |
| `SCREEN_HEIGHT` | `display` / `debug.window.height` | int | `448` | Actual window height in OS pixels. |
| `SCALE` | `debug.window.scale` | double | `1.0` | **DEPRECATED** additional rendering scale factor. |
| `FPS` | `display.fps` | AUTO or int | `AUTO` | Window rendering limit beside Interpolation in Display → Picture, applied immediately. `AUTO` (case-insensitive) follows the window's display refresh. A windowed Wayland window with several outputs uses the fastest connected refresh as its cap, because the desktop does not say which output it is on. With no refresh information, Auto uses the region rate. Numeric values are bounded to 1–1,000,000,000. Simulation and audio use 60 Hz NTSC or 50 Hz PAL independently of this value. VSync and rendering cost can limit actual presentation. With both controls on `AUTO`, up to four due updates can share a window picture after a delay. A numeric cap at or above the region rate keeps individual pictures on a sufficiently fast display. |
| `DISPLAY_INTERPOLATION` | `display.interpolation` | boolean | `false` | Render-only motion interpolation. Smooths motion above the region rate with the default Auto rendering limit. Also smooths level gameplay at fractional Game Speed settings, including at the region rate and under vsync. Adds up to one native tick of visual latency (about 67 ms at 25% in NTSC). Live recordings and screenshots stay exact. Applied immediately. A module may ask for the same pixel-snapped blend for its own fractional step budget during forward level play; that request does not change this saved setting, and it does not turn on above-rate smoothing or fractional Game Speed blending. |
| `DISPLAY_PACING` | `display.pacing` | enum | `AUTO` | Live window cadence, applied immediately. `AUTO` can lock to a display within 1 Hz of a whole multiple of the region rate when the FPS cap allows full rate and the speaker is rate-regulated. A two-second probe must confirm that swaps block at that rate within 0.2%. Locked play runs at the measured display speed (59.94 Hz is 0.1% slow). Repeated misses, non-blocking swaps or an out-of-band rate return Auto to the host clock, where it can still recover overdue updates. Selecting `EXACT` targets the nominal region rate on the host clock and disables recovery at full picture rate, so a slow draw can slow the game. Video capture keeps one picture and audio interval per admitted update in either mode. Traces use their own clock. |
| `LOAD_TIME_SIMULATION` | `gameplay.loadTimeSimulation` | enum | `FAST` | Normal-play ROM-load timing: `NONE` completes as soon as production preparation allows; `PROFILED` uses the generator-owned measured profile data; `FAST` (default) uses the hand-tuned copy of that data (`load-time-profiles/s3k-fast-v1.json`, which also carries the S3K title-screen Sonic frame decodes taken from the original hardware capture), and warns then behaves as `NONE` for a game without a FAST manifest; `REALISTIC` is a retained reserved alias that warns when the profile is resolved and returns `PROFILED`. Sonic CD has its own pair, `load-time-profiles/soniccd-v1.json` (generator-owned, `tools/soniccd/load_time_manifest.py`, measured on the emulator) and `soniccd-fast-v1.json` (the copy FAST reads): `FAST` and `PROFILED` start each stage's `levelVIntCounter` from the measured V-INTs of its load and delay the three video streams' first sector by the measured read (16 V-ints after the request); `NONE` keeps the counter at 0 and the video's fixed 20-V-int seek. These are estimates from emulator timing; a real disc varies read to read. S1/S2 resolve through their default module factory to the supplied immediate profile; their ROM-derived PLC and dynamic-art/DPLC lifecycles remain game-owned and are not retimed by this setting. Trace replay uses its recorded hardware-timing policy and does not consume this setting; queue-state trace diagnostics are comparison-only and never alter this configuration. |
| `CONFIG_PRESERVE_EXPLICIT_DEFAULTS` | `config.preserveExplicitDefaults` | bool | `false` | Developer override: retain explicitly listed recognized settings, including values equal to defaults, when converting an older full configuration to sparse format. |
| `DISPLAY_COLOR_PROFILE` | `display.colorProfile` | string | `"RAW_RGB"` | Palette presentation profile. `"RAW_RGB"` keeps the current direct 8-bit expansion, `"MD_ANALOG"` applies a darker Mega Drive-style analog ramp, and `"NTSC_SOFT"` applies the analog ramp plus mild desaturation. |
| `DISPLAY_COLOR_EXPANSION` | `display.colorExpansion` | string | `"FULL"` | Independent palette RGB output range, selectable as Full or Limited in Settings → Display. Full preserves current output (maximum 255); Limited applies rounded 238/255 gain after fades and the selected profile, including arbitrary creator palette RGB. The saved choice applies to cached normal and underwater palettes, the palette colour-0 backdrop and clear colour, and headless gameplay captures (applied at each capture boot through the same owner as the window). RAW_RGB + LIMITED matches GPGX normal digital ROM channel levels; this is not video 16–235 range or shadow/highlight emulation. |
| `DISPLAY_INTERPOLATION_TOGGLE_KEY` | `display.interpolationToggleKey` | key | `N` | Runtime key to toggle and save presentation interpolation, with a brief On/Off notification. Rebind under Controls beside the colour-profile shortcut; binding changes apply after restart. |
| `DISPLAY_COLOR_PROFILE_TOGGLE_KEY` | `display.colorProfileToggleKey` | key | `V` | Runtime key used to cycle display color profiles. The selected profile is saved to `config.yaml` and shown briefly in the bottom-left corner. |
| `DISPLAY_ASPECT` | `display.aspect` | string | `"NATIVE_4_3"` | Display aspect preset. Controls the logical pixel width used by the renderer. Accepted values: `"NATIVE_4_3"` (320 px, exact native behavior), `"WIDE_16_10"` (352 px, supported), `"WIDE_16_9"` (400 px, primary supported widescreen target), `"ULTRA_21_9"` (528 px, best-effort smoke tier), `"SUPER_32_9"` (800 px, exploratory) and `"FILL_SCREEN"` (experimental, 320–800 px in steps of 16). Fill chooses the largest picture at the current scaling on launch (including direct launch) or on resuming a regular level from the hub. Integer scaling keeps whole pixels whenever 320×224 fits. Fill uses native gameplay width even with a saved Edge setting. Wider presentation does not widen ROM world boundaries or trace-comparison authority. With sprite limits enabled, gameplay retains H40 sprite capacity (20 pieces/320 fetched pixels per line, 80 table entries), so side pieces compete for that fixed budget; masks still span the wider logical raster. A game module (such as a mod) may pin a preset for its session; the setting itself is unchanged and returns at the master title. |
| `DISPLAY_WINDOW_MODE` | `display.windowMode` | enum | `"WINDOWED"` | `"WINDOWED"` allows normal resizing and maximising; `"BORDERLESS"` covers the current monitor without window borders; `"FULLSCREEN"` uses exclusive fullscreen at the monitor's current resolution. Saving a changed mode previews it for 15 seconds; Keep changes persists it, while Revert, Back or timeout restores the previous mode. Returning to windowed mode restores the previous window placement. |
| `DISPLAY_SCALING` | `display.scaling` | enum | `"INTEGER"` | `"INTEGER"` uses the largest whole-number scale that fits, preserving equal-sized square pixels. `"FIT"` uses the largest proportional fit, allowing fractional scaling. Both preserve the game image's proportions and centre it with bars where necessary. Changes apply when saved. |
| `DISPLAY_WINDOW_AUTOSIZE` | `display.windowAutosize` | bool | `true` | When `true` and a fixed widescreen preset is active, the OS window is derived from the preset at 2x baseline (e.g. `WIDE_16_9` → 800×448). When a launch changes the aspect (a launch profile, or a module's required aspect such as a mod laid out for 16:9), a windowed, non-maximised window is refitted: it keeps its whole-number height scale and takes the new aspect's width, within the monitor, rather than letterboxing. When `false`, `SCREEN_WIDTH`/`SCREEN_HEIGHT` are used verbatim so a custom window size is preserved, and launches never resize the window. At startup it has no effect with `"NATIVE_4_3"`. `"FILL_SCREEN"` always fits the existing window and never resizes it. |
| `DISPLAY_SHADER_LIBRARY_ROOT` | `display.shaderLibraryRoot` | string | `"shaders"` | Root directory scanned for user display shaders, resolved relative to the working directory. |
| `DISPLAY_SHADER_SELECTION` | `display.shaderSelection` | string | `"OFF"` | Last selected display shader. Use `"OFF"` or a root-relative forward-slash path under `DISPLAY_SHADER_LIBRARY_ROOT`. |
| `DISPLAY_SHADER_NEXT_KEY` | `display.shaderNextKey` | key | `RIGHT_BRACKET` | Runtime key used to advance to the next display shader. |
| `DISPLAY_SHADER_PREVIOUS_KEY` | `display.shaderPreviousKey` | key | `LEFT_BRACKET` | Runtime key used to move to the previous display shader. |
| `DISPLAY_SHADER_PICKER_KEY` | `display.shaderPickerKey` | key | `BACKSLASH` | Runtime key used to open the searchable display shader picker. |
| `DISPLAY_SHADER_DEFAULT_PHASE` | `display.shaderDefaultPhase` | enum | `"PRESENTATION"` | Fallback render phase for standalone display shaders. Accepted values: `"SCENE"`, `"PRESENTATION"`, `"FINAL"`. |
| `WIDESCREEN_DEADZONE_MODE` | `display.deadzoneMode` | string | `"PROPORTIONAL"` | Camera horizontal deadzone behaviour on wide screens: `"CENTER_SCALED"` keeps the native 16px deadzone band; `"PROPORTIONAL"` scales the band width with the screen width. **EXPERIMENTAL** — takes effect only when a widescreen preset is active. |
| `WIDESCREEN_DORMANT_STYLE` | `display.widescreenDormantStyle` | string | `"NORMAL"` | Appearance of dormant objects and rings in the extra width when using `display.widescreenDrawMode: "NATIVE"`. Use `"GREYSCALE"` for opaque desaturation or `"HIDDEN"` to hide them. Takes effect at the next level load. |
| `DISPLAY_HUD_ANCHOR` | `display.hudAnchor` | string | `"DEFAULT"` | `"DEFAULT"` keeps the HUD in its original position. `"LEFT_EDGE"` moves the score, time, rings and lives to the left edge of a wide screen. In Blue Spheres it puts the sphere and ring counters in opposite corners. In Sonic CD’s special stages it does the same for UFOs and rings, leaving the timer in the middle. This works in both widescreen draw modes. Both settings give the same picture at 4:3. |
| `DISPLAY_HUD_TIME_HUNDREDTHS` | `display.hudTimeHundredths` | bool | `false` | Show hundredths of a second in the HUD's TIME (`0:00.00`), as Sonic CD does, in each game's own HUD digits (the point is the lower dot of the game's colon). The original three games show whole seconds. Read when a level starts. Mods can also ask for it during a run (`RunHandle.setHudTimeHundredths`). |
| `DISPLAY_INPUT_VISUALISER` | `display.inputVisualiser` | bool | `false` | Highlight player one’s held Mega Drive buttons on a small controller during play and replays. Takes effect on save. |
| `DISPLAY_SPRITE_SCANLINE_LIMIT` | `display.spriteScanlineLimit` | bool | `false` | Settings → Display → Picture: Sprite scanline limit. Enforce the original per-scanline sprite-piece and declared-pixel-width budgets (H40: 20 pieces / 320 pixels; H32: 16 / 256). Turn off to remove both per-line budgets, overflow carry and total sprite-table capacity. Explicit sprite masks still apply. Objects wholly outside the picture take no place in the table, as in the original games, and partners beyond the original roster take none either. Normal play defaults to off. TraceCaptureTool temporarily enables native budgets for ROM image comparisons and restores the caller preference on completion or failure. Other visual parity probes must explicitly enable it. Applies when preparing the next sprite table after saving; does not change gameplay or trace comparison state. |
| `DISPLAY_JAPANESE_GRAPHICS` | `display.japaneseGraphics` | bool | `false` | **Settings → Display → Picture → Japanese graphics** selects the Japanese artwork in Sonic 2 and Sonic 3 & Knuckles on the next launch. The games show Miles where the international graphics say Tails and omit the corresponding trademark symbols. Menu language and PAL/NTSC timing are independent. |
| `DISPLAY_HUB_SCREENSAVER` | `display.hubScreensaver` | bool | `true` | **Settings → Display → Picture → Hub screensaver** shows the flying OpenGGF letters after one minute without input on the games shelf. The first key, controller input, mouse movement, click, scroll or tap returns you to the same selection. Takes effect on save. |
| `S2_SPECIAL_STAGE_DISPLAY` | `display.s2SpecialStage` | enum | `"ORIGINAL"` | **Settings → Display → Picture → S2 Special Stage display** chooses how Sonic 2's special stage is drawn. `"ORIGINAL"` uses the game's own pictures and carries the track on to the edges of a wider screen. `"3D_LOW"`, `"3D_MEDIUM"` and `"3D_HIGH"` (shown as 3D (L), 3D (M) and 3D (H)) draw a track that moves smoothly even with `display.interpolation` off. The track uses 112 lines like the original, 224 lines or the full resolution of the window. Characters, rings and counters are the ROM's own in all four. `"MODERN"` adds a lit glass track, solid rings and bombs, characters smoothed from the ROM’s pictures and sharp lettering. See [how the displays adapt to slower devices](docs/guide/playing/configuration.md#how-do-i-switch-special-stage-displays). The stage, replays and rewinds are identical whichever is showing. Takes effect at once, even during a stage. Competition's split-screen special stage always uses the original pictures. |
| `S3K_SPECIAL_STAGE_DISPLAY` | `display.s3kSpecialStage` | enum | `"ORIGINAL"` | **Settings → Display → Picture → S3K Special Stage display** applies to Sonic 3 & Knuckles, Sonic & Knuckles and the separate Blue Spheres game. `"ORIGINAL"` uses the game's pictures and extends them to the sides of a wide screen. `"3D_LOW"` draws a smoothly rolling ball at 224 lines, `"3D_MEDIUM"` at 448 and `"3D_HIGH"` at the full resolution of the window. `"MODERN"` draws spheres of crystal, steel and rubber, gold rings and cut emeralds on a globe of cut glass. The 3D and Modern displays follow the screen’s refresh rate even with `display.interpolation` off. See [how the displays adapt to slower devices](docs/guide/playing/configuration.md#how-do-i-switch-special-stage-displays). The choice takes effect during play and leaves timing, input, replays and rewinds unchanged. |
| `SCD_SPECIAL_STAGE_DISPLAY` | `display.scdSpecialStage` | enum | `"ORIGINAL"` | **Settings → Display → Picture → Sonic CD Special Stage display** chooses how the UFO stage is drawn. `"ORIGINAL"` keeps the game's pictures and extends them on wide screens. `"3D_LOW"`, `"3D_MEDIUM"` and `"3D_HIGH"` move the floor, scenery and sprites smoothly at the screen's refresh rate, even with interpolation off. The floor uses 224 lines, 448 lines or the window's full resolution. `"MODERN"` turns all eight stages into solid courses with raised kerbs, reflective pools and working springs, bumpers and trapdoors, and gives each one new scenery. The counters and sprites stay sharp even when the [game lowers the floor resolution](docs/guide/playing/configuration.md#how-do-i-switch-special-stage-displays). Switching during play or pause leaves timing, input, replays and rewinds unchanged. |
| `SPECIAL_STAGE_DISPLAY_TOGGLE_KEY` | `display.specialStageToggleKey` | key | `H` | Runtime key to change how a special stage is drawn while you play it, or while it is paused. A tap of View on a controller does the same. The choice is saved to `config.yaml` and shown briefly in the bottom-left corner. |

### Object slots

| Key | YAML | Type | Default | Notes |
|---|---|---|---|---|
| `OBJECT_SLOT_CAPACITY` | `objects.slotCapacity` | enum | `"AUTO"` | `ROM` uses the game's native limit. `EXTENDED` adds up to 128 overflow slots for standard play. `AUTO` uses extended capacity in widescreen EDGE and when a mutator needs it, such as full-inventory Ringfall. Takes effect at the next fresh level load. Traces, timed runs and Competition use ROM capacity. |

### Display shader library

Display shaders are user-supplied post-processing shaders loaded from the root-level
`shaders/` directory. This is separate from `src/main/resources/shaders`, which contains
engine-owned shaders required for normal rendering. The root `shaders/` directory is
gitignored so local shader packs and third-party shader licenses stay outside the repo
unless they are reviewed separately.

Recommended layout:

```text
shaders/
  Custom/
    warm-crt.glsl
  BizHawk/
    BizScanlines.cgp
    BizScanlines.glsl
  libretro-glsl/
    crt/
    scanlines/
    ...
    .openggf-libretro-glsl.properties
```

The engine scans `.glsl`, `.cgp`, and `.glslp` files at runtime and always includes
`Off`. Use `]` and `[` to cycle quickly, or press `BACKSLASH` to open the searchable
picker for large libraries. The picker filters by root-relative path and inferred
category, so typing `crt` narrows entries such as `libretro-glsl/crt/...`.

The optional libretro GLSL pack installer is available from the shader picker: open the
picker with `BACKSLASH`, then press `F5` to install or update the pack. The app downloads
the upstream zip archive from GitHub, extracts it into `shaders/libretro-glsl/`, strips the
archive's top-level folder, stores update metadata in
`shaders/libretro-glsl/.openggf-libretro-glsl.properties`, and rescans the shader library
when the install/update finishes. That folder is owned by the installer; put personal
shaders in a sibling folder such as `shaders/Custom/`.

On macOS, OpenGGF uses OpenGL 4.1 core and GLSL 4.10. Windows and Linux also
use GLSL 4.10 on OpenGL 4.1 and newer, with GLSL 4.00 on OpenGL 4.0 and
GLSL 3.30 on OpenGL 3.3. A preset that explicitly requires a newer
version than the active target is rejected. The previous selection stays active.
If a saved preset fails during startup, the game starts with display shaders off.

Fragment-only shaders can sample the current
scene through declared samplers named `s_p`, `SceneTexture`, or `Texture`. RetroArch and
BizHawk-style uniforms are populated by location when declared: `IN.video_size`,
`IN.texture_size`, `IN.output_size`, `InputSize`, `TextureSize`, `OutputSize`,
`FrameCount`, `FrameDirection`, and `MVPMatrix`. Combined shaders may declare
`VertexCoord`, `TexCoord`, and `COLOR` attributes; the engine binds them to fixed quad
locations. The engine does not inject uniform declarations.

HLSL/Cg-only presets can be discovered but fail on selection unless a loadable GLSL
sibling exists. Unsupported preset inheritance, external LUT textures, previous-frame
history, and malformed shaders fail safely: the selection is rejected, the shader is
remembered as failed for the current process, rendering continues, and the user can return
to `Off`.

Display shaders affect presentation only. F12 screenshots are captured after the display
shader composite, so screenshots include the selected shader. Trace replay/capture uses a
separate render path that stops before display shader application, so trace artifacts stay
shader-free; if trace capture is ever refactored to call the main `Engine.display()` path,
display shader application must be gated off for trace capture.

---

## ROM Files

ROM-backed `baseGame: any` mod scenes use this configured catalogue to combine
available games. Sitar Hero's optional launch script creates an isolated config
for an explicit ROM subset; it packages no ROM data. Its keyboard/gamepad remaps,
lefty mode and input/display calibration belong to owner-scoped mod settings,
rather than global gameplay bindings. Raw standard
gamepads remain available to physical-input scenes when the Genesis mapper is
disabled. Sitar Hero keeps separate player control/calibration files
(`settings.txt`, `settings-p2.txt`), bounded story progress (`career.txt`) and
independent score records (`profile.txt`),
and the explicitly entered peer address (`online-address.txt`) in its owner-scoped
scene storage. With the mod enabled, **Settings → Mods → Sitar Hero** edits the
same two files as the mod's own Settings menu. Choose a player and a profile,
then press Enter or A on an action. The next key, button, trigger or stick
direction replaces the matching binding. Hold B or press Escape to cancel.
Lefty flip, reduced flashes and highway speed are also player-specific. Network
host/join is opened only by the Direct-connect menu, using an explicit IP or
localhost and port. See [Sitar Hero controls](examples/sitar-hero/README.md#controls).

Paths are relative to the working directory (where the JAR is launched).

The engine builds a catalogue of every image it can see: the files named by the
three per-game keys plus every `*.gen`, `*.bin` or `*.md` file in
`roms.directory`. Each image is identified by its size and the cartridge header
titles at `0` and `0x200000`, never by its filename, so nothing needs renaming.
A game boots when any combination of your images contains its bytes: a lock-on
dump serves the games it contains, and Sonic 3 & Knuckles can be assembled from a
separate Sonic 3 image and a separate Sonic & Knuckles image. The assembled view
lives in memory only; the engine never writes, joins, patches or downloads a file.

The per-game keys are explicit overrides. A key that names an existing file is
served as configured (as the window that contains the game, or whole when the
layout is not recognised). A key that names a missing file fails closed with that
value in the error; the engine never silently substitutes another image. The
built-in default names (`s1.gen`, `s2.gen`, `s3k.gen`) are only hints: when the
hinted file is absent, or the key is blank, the directory scan applies. Among
scanned images an image whose hash matches the identity table below wins, then
the first image in name order.
An image whose header matches but whose hash is unknown is still used and is
logged as unverified; a hash mismatch never blocks boot. Hashing happens only
when an image is opened or a tie must be broken, so a folder of unrelated images
costs a few header reads at startup.

| Key | YAML path | Type | Default | Description |
|-----|-----------|------|---------|-------------|
| `DEFAULT_ROM` | `roms.default` | string | `"s2"` | Which game to boot: `"s1"`, `"s2"`, `"s3k"` or `"scd"`. Selects the corresponding ROM key below; `"scd"` boots the Sonic CD disc found in `roms.directory`. |
| `SONIC_1_ROM` | `roms.sonic1` | string | `"s1.gen"` | Explicit image for Sonic 1. May name any image that contains it, including an S&K + Sonic 1 lock-on dump. Blank, or the default name when that file is absent, means the catalogue scan applies; any other missing file is an error. |
| `SONIC_2_ROM` | `roms.sonic2` | string | `"s2.gen"` | Explicit image for Sonic 2. May name any image that contains it, including an S&K + Sonic 2 lock-on dump. Blank, or the default name when that file is absent, means the catalogue scan applies; any other missing file is an error. |
| `SONIC_3K_ROM` | `roms.sonic3k` | string | `"s3k.gen"` | Explicit image for Sonic 3 & Knuckles: a 4 MiB lock-on dump. Blank, or the default name when that file is absent, means the catalogue scan applies (including the Sonic 3 + Sonic & Knuckles composite); any other missing file is an error. |
| `SONIC_CD_DISC` | `roms.soniccd` | string | `""` | Path to a Sonic CD disc from Japan, Europe or the USA, relative to the working directory. Use its `.cue` sheet with the 35 track files beside it, or a lossless `.chd` made from them with MAME's chdman (CHD v5, codecs `cdzl`, `cdlz`, `cdfl`, `cdzs` or none). Blank means the disc is found by its CHD raw-data digest or its data-track header in `roms.directory` and two sub-folders below. Select a file to choose a release. A failed check of that file stops the launch. |
| `SONIC_3_ROM` | `roms.sonic3` | string | `""` | Path to the Sonic 3 half of a split pair. Blank or unrecognized images leave normal catalogue discovery in effect. |
| `SONIC_KNUCKLES_ROM` | `roms.sonicKnuckles` | string | `""` | Path to the Sonic & Knuckles half of a split pair. Blank or unrecognized images leave normal catalogue discovery in effect. |
| `KNUCKLES_IN_SONIC_2_ROM` | `roms.knucklesInSonic2` | string | `""` | Path to the optional Knuckles in Sonic 2 lock-on dump. Blank or unrecognized images leave normal catalogue discovery in effect. |
| `ROMS_DIRECTORY` | `roms.directory` | string | `"."` | Directory scanned for images (`*.gen`, `*.bin`, `*.md`), relative to the working directory. A Sonic CD disc image (`*.cue` with its tracks, or `*.chd`) is found here or up to two sub-folders down. |
| `ROMS_PREFER_COMPOSITE` | `roms.preferComposite` | bool | `false` | When true, a Sonic 3 & Knuckles assembled from separate Sonic 3 and Sonic & Knuckles images is preferred over a single lock-on dump. |

### Image identity

Images are recognised by exact size and header; the hashes below mark the dumps
the engine is verified against. Lock-on dumps are verified per half, so a lock-on
dump whose halves match the standalone rows verifies without a row of its own.

| Image | Size | Layout | Verified dump |
|-------|------|--------|---------------|
| Sonic 1 REV00 | 524,288 bytes (512 KiB) | Sonic 1 at `0` | CRC32 `F9394E97`, SHA-1 `6DDB7DE1E17E7F6CDB88927BD906352030DAA194` |
| Sonic 1 REV01 | 524,288 bytes (512 KiB) | Sonic 1 at `0` | CRC32 `AFE05EEE`, SHA-1 `69E102855D4389C3FD1A8F3DC7D193F8EEE5FE5B` |
| Sonic 2 REV00 | 1,048,576 bytes (1 MiB) | Sonic 2 at `0` | CRC32 `24AB4C3A`, SHA-1 `14DD06FC3AA19A59A818EA1F6DE150C9061B14D4` |
| Sonic 2 REV01 | 1,048,576 bytes (1 MiB) | Sonic 2 at `0` | CRC32 `7B905383`, SHA-1 `8BCA5DCEF1AF3E00098666FD892DC1C2A76333F9` |
| Sonic 3 | 2,097,152 bytes (2 MiB) | Sonic 3 at `0` | CRC32 `9BC192CE`, SHA-1 `75E9C4705259D84112B3E697A6C00A0813D47D71` |
| Sonic & Knuckles | 2,097,152 bytes (2 MiB) | S&K at `0` | CRC32 `0658F691`, SHA-1 `88D6499D874DCB5721FF58D76FE1B9AF811192E3` |
| Sonic 3 & Knuckles (lock-on) | 4,194,304 bytes (4 MiB) | S&K at `0`, Sonic 3 at `0x200000` | CRC32 `63522553`, SHA-1 `CFBF98C36C776677290A872547AC47C53D2761D6` |
| S&K + Sonic 1 (lock-on) | 2,621,440 bytes (2.5 MiB) | S&K at `0`, Sonic 1 at `0x200000` | Verified per half against the S&K and Sonic 1 rows |
| S&K + Sonic 2 (lock-on) | 3,407,872 bytes (3.25 MiB) | S&K at `0`, Sonic 2 at `0x200000`, 256 KiB Knuckles in Sonic 2 chip at `0x300000` | MD5 `3E5E4B18D035775B916A06F2B3DC5031`, SHA-1 `6CD0537A3AEE0E012BB86D5837DDFF9342595004`, CRC32 `2AC1E7C6` |

For Sonic 1 and Sonic 2, exact retail fingerprints select REV00 or REV01 data
locations and shipped behavior automatically. There is no separate revision
setting. When both revisions are present, choose the intended file with
`roms.sonic1` or `roms.sonic2`; a directory scan retains normal catalogue
precedence. Unknown images remain unverified and use the existing compatibility
profile. Revision selection does not select Japanese console presentation or
change the independent PAL/NTSC `audio.region` setting. REVXB and REV02-derived
editions are outside this original-retail support scope.

The S&K + Sonic 2 dump is the only source of the Knuckles in Sonic 2 chip; the
engine identifies it by the size and hashes above and has no other way to obtain
it. The catalogue only exposes the dump's windows to the engine; Knuckles in Sonic 2
playability is tracked by the KiS2 patch design, not by this table.

### Sonic CD disc and native captures

The hub's **Scan a folder** recognizes cartridge ROMs, split Sonic 3 and
Sonic & Knuckles, the optional Knuckles in Sonic 2 lock-on dump, and Sonic CD
disc images from Japan, Europe and the USA. It records the selected paths and leaves the files in place.
A split pair can be in different subfolders. Onboarding saves both component
paths and clears `roms.sonic3k` so the catalogue can assemble them.

A player's Sonic CD disc is resolved in this order, first match wins:

1. the `soniccd.media.root` system property below (tests and tools), else the
   `soniccd.disc.path` system property;
2. `roms.soniccd` (`SONIC_CD_DISC`), the path of the disc's `.cue` sheet or `.chd`;
3. when that key is blank, the ROM folder (`roms.directory`, default the working
   directory) and up to two sub-folders below it: CUE sheets first, then CHDs.
   A USA disc takes precedence when more than one release is present.

The engine verifies all 35 tracks against the release identified by the
data header. If a chosen image fails, it reports that file and stops.
Selecting a European disc runs the game at 50 Hz. Japanese and USA discs
run at 60 Hz. The player keeps the same save across releases.

`audio.sonicCdSoundtrack` selects the source of the CD audio tracks separately.
The default `GAME` uses the game disc. Setup remembers one path per release in
`hub.sonicCdUsa`, `hub.sonicCdJapan` and `hub.sonicCdEurope`, including discs
imported from separate folders. The picker also checks the ROM folder.
An unavailable or unverified music disc leaves the game disc in charge of
the music. The saved preference survives so it works again at the next
launch with that disc available. The game disc still supplies the movie
sound, Past music and sound effects.

For a direct launch set `roms.default` to `scd` and
`startup.masterTitleScreen` to `false`. The hub saves Sonic CD's **Game Setup**
under `launch.cd`. The game keeps its saves in `<save root>/soniccd/slot0.json`. Tests and tools name the disc, and the
native recordings the tests compare with, by JVM system properties
(`-D<name>=<value>`); nothing of either is committed. See
[game status](docs/guide/playing/game-status.md#sonic-cd-development-preview).

| Property | Read by | Meaning |
|----------|---------|---------|
| `soniccd.media.root` | Sonic CD tests, `GameplayCaptureTool --game scd`, `TraceCaptureTool` for CD traces, `SonicCdEndingCaptureTool` and the launcher | Directory containing `USA/`. The launcher prefers the first `.cue` with its track files. If no `.cue` is present it looks for a `.chd` there. When set, it wins over `roms.soniccd` and the ROM-folder search. If unset, the launcher and tools check `soniccd.disc.path` before the configured disc and folder. Tests needing a regional layout still require the root. |
| `soniccd.disc.path` | Sonic CD tests; the same tools and the launcher | A Japanese, European or USA retail disc's `.cue` sheet or `.chd`. Used when `soniccd.media.root` is unset. It wins over `roms.soniccd` and the ROM-folder search. Existing trace replays require the USA disc. The queued test wrappers set it from a USA CHD in the worktree, `--rom-dir` or the main checkout, identified by the CHD v5 header's raw-data SHA-1. Tests that need the regional folders or a CUE sheet still need `soniccd.media.root`. |
| `soniccd.native.root` | Sonic CD tests | Root of the user-local BizHawk recordings (traces, movies, screenshots, RAM probes). Default `<soniccd.media.root>/../native` when a media root is set, else none (the tests skip). Absent files skip the test. |
| `soniccd.fixtures.root` | `TestSonicCdFixtureFrontier`, `TestObj3Probe` | Fixture set to replay. Default `<native root>/rehost-fixtures` (14-second stage fixtures); `<native root>/rehost-long` holds the full-act routes. |
| `soniccd.fixture.payloads` | `TestSonicCdFixtureFrontier` | Comma-separated stage programs (`R11A,R31B`); default all 70. |
| `soniccd.frontier.out` | `TestSonicCdFixtureFrontier` | Also write the per-stage frontier table (Markdown) to this file. |
| `soniccd.frontier.continue` | `TestSonicCdFixtureFrontier` | `true` reports a second-divergence view after each stage's first divergence. |
| `soniccd.trace.frontier`, `soniccd.trace.dumpFrom`, `soniccd.trace.dumpTo` | `TestSonicCdR11aTraceReplay` | Expected first-error row, and a row range to print. |
| `soniccd.special.native.root` | special stage native tests | Special stage recordings. Default `<native root>/rehost-special`. |
| `soniccd.pcm.fixtures`, `soniccd.pcm.musicFixtures` | `TestCdPcmNativeContinuations`, `TestCdPcmNativeMusic` | Native PCM chip captures. Unset: skipped. |
| `soniccd.stamp.fixtures` | `TestCdStampNativeContinuations` | Native stamp renderer captures. Unset: skipped. |
| `obj3.probe`, `obj3.warp`, `obj3.census`, `obj3.idle` and their modifiers (`obj3.dump`, `obj3.slots`, `obj3.poke`, `obj3.warp.from`, `obj3.census.ids`, `obj6.floor`, `obj6.water`) | `TestObj3Probe` | Explicit diagnostics that print engine state beside a fixture's rows; each method skips unless its property is set. |
| `boss1.diagRow`, `qqzboss.diagRow`, `ttzboss.arenaX`, `ttzboss.chaseRewindRow`, `ttzboss.timelineFrames` | boss native, rewind and timeline tests | Diagnostic rows and timeline overrides for one boss check. |

In a category run, test JVMs see these properties only through `MAVEN_ARGS`
or a JVM option variable; the runner itself adds only a discovered
`soniccd.disc.path`. The runner declares the media and native roots present when
their corresponding `soniccd.media.root` and `soniccd.native.root` properties are
set, and classifies skips with
`tools/testing/release-skip-policy.json`.

---

## Startup Flow

| Key | YAML path | Type | Default | Description |
|-----|-----------|------|---------|-------------|
| `SHOW_LEGAL_DISCLAIMER_ON_STARTUP` | `startup.legalDisclaimer` | bool | `true` | Show the legal disclaimer screen on engine startup before the master title screen. The five-second wait applies once per local calendar day. Continuing records the date in `machine-state/startup-notice.date`. After the first visit, **Don't show again** (Tab, View or a tap) sets this to `false` when you continue. Re-enable it in Settings. Set `false` for headless tests, trace replay sessions, or CI runs that should not have to drive past this screen. |
| `MASTER_TITLE_SCREEN_ON_STARTUP` | `startup.masterTitleScreen` | bool | `true` | Show the master title / game-selection screen on launch. When `false`, boots directly into the game set by `DEFAULT_ROM`. |
| `TITLE_SCREEN_ON_STARTUP` | `startup.titleScreen` | bool | `true` | Show the game-specific title screen (e.g. Sonic 2 title screen) before gameplay. Ignored when `MASTER_TITLE_SCREEN_ON_STARTUP` is true and game selection is pending. With both the title screen and level select off, Sonic CD starts a no-save game in Palmtree Panic Act 1 and leaves your saved game intact. |
| `SKIP_MOD_ZONE_TITLE_CARDS` | `mods.skipModZoneTitleCards` | bool | `true` | Skip the Sonic 2 title card of a mod zone whose acts have no name of their own. Levels made in the editor and levels from a level file have one, so they always show their card. |
| `LEVEL_SELECT_ON_STARTUP` | `debug.startup.levelSelectOnStartup` | bool | `false` | Open level select when `startup.titleScreen` is false. Also set `startup.masterTitleScreen` to false to skip the game picker. Ignored (with the level-select key) when the active game module hides the level select. |
| `S3K_SKIP_INTROS` | `debug.startup.s3kSkipIntros` | bool | `false` | Skip Sonic 3 & Knuckles zone introductions such as the Angel Island biplane sequence. The hub and title screen have separate settings. |

---

## Cross-Game Donation

| Key | YAML path | Type | Default | Description |
|-----|-----------|------|---------|-------------|
| `CROSS_GAME_FEATURES_ENABLED` | `crossGame.enabled` | bool | `false` | Enable cross-game feature donation. When `false`, each game uses only its own native frontend and gameplay assets. |
| `CROSS_GAME_SOURCE` | `crossGame.source` | enum | `"s2"` | Direct-launch preset (`"s1"`, `"s2"`, `"s3k"`, `"scd"`) or `"custom"`. Each source needs its own media. |
| `CROSS_GAME_DONATIONS` | `crossGame.donations` | string | `""` | Per-player sources and shared choices for direct launches with `enabled: true` and `source: "custom"`. |
| `CROSS_GAME_S1_DATA_SELECT_IMAGE_GEN_OVERRIDE` | `debug.crossGame.s1DataSelectImageGenOverride` | bool | `false` | Force regeneration of the runtime Sonic 1 donated Data Select screenshot cache on the next eligible boot. |
| `CROSS_GAME_S2_DATA_SELECT_IMAGE_GEN_OVERRIDE` | `debug.crossGame.s2DataSelectImageGenOverride` | bool | `false` | Force regeneration of the runtime Sonic 2 donated Data Select screenshot cache on the next eligible boot. |

### Custom teams

A hub profile uses `crossGameSource: "custom"` and `donations` under the
game's own section. This example puts Sonic 2 Tails and Sonic 3&K Knuckles
in Sonic 1 with the Sonic 3&K save screen.

```yaml
launch:
  s1:
    crossGameSource: "custom"
    mainCharacter: "tails"
    sidekick: "knuckles"
    donations: "s2,s3k;save=s3k"
```

Use one source per player, starting with the leader, then each sidekick in
follow order. `s1`, `s2`, `s3k` and `scd` select that game, including the
host itself. `s2,s2+sprites=s1` gives two Sonic players the same moves with
different artwork. Order matters even when the character codes match.

| Choice | Applies to | Default |
|---|---|---|
| `+sprites=` | Artwork, animations and palette | Player source |
| `+moves=` | Abilities including flight and powered forms | Player source |
| `+sound=` | Movement and ability cues | Player source, with missing cues taken from the ability when available |
| `+charge=` | Spin dash model and Sonic CD's super peel-out | Moves |
| `+shield=` | Sonic's Insta-Shield source for the default move | Moves |
| `+special=` | Sonic's jump ability on this team card | `original` |
| `;speed=` | Keeping excess speed on the ground and in the air while holding a direction | Automatic |
| `;steer=` | Steering after jumping from a roll | Host |
| `;save=` | Save screen, either the host or `s3k` | Host |

Omit `;speed` for **Automatic**. Sonic uses Sonic CD's ground rule when
borrowing its charge moves. Other players and air movement keep the host
rules. An explicit choice applies to the whole team, even if it names the
host. Sonic 1 caps both speeds, Sonic 2 and CD preserve excess speed on the
ground, and Sonic 3&K preserves it in the air too. Recorded runs retain
the earlier ground-only setting and host defaults.

For Sonic, choose `original`, `insta_shield`, `drop_dash` or `homing_attack`.
Omitting `+special` keeps the default ability, including any `+shield` choice.
An explicit Insta-Shield needs Sonic 3&K. With `s2+special=drop_dash,s2`,
the leader has Drop Dash and the partner keeps the usual Sonic 2 moves.
Drop Dash uses the first spin dash speed on landing. If the game and
selected sources lack the release sound, the rolling sound plays instead.

For example, `s1+sprites=s2+charge=scd+shield=s3k;steer=scd` gives one
Sonic the Sonic 2 look, Sonic CD charge moves and roll-jump steering, and
the Sonic 3&K Insta-Shield. The level, collision rules and progress belong
to the host. Stock Tails needs `s2` or `s3k` art and moves. Knuckles needs
`s3k` or the native Knuckles in Sonic 2 patch as lead. Creator characters
keep their own art and moves and use the host code. Sonic 2's Super form
keeps the selected sheet's animations when its sprites come from another
game. An invalid hub selection falls back to native choices as a unit.
Missing media leaves the saved team available to edit in Game Setup.

New games and No Save use the configured roster. On an existing save,
`;speed` and `;steer` still apply to the team. Each player gets individual
overrides only when both the character and position match. If a saved
player has no source for that position, the configured team plays this
run without replacing the roster stored in the slot.

### Cross-Game Debug Key

| Key | YAML path | Default | Key Name | Description |
|-----|-----------|---------|----------|-------------|
| `CROSS_GAME_S1_DATA_SELECT_IMAGE_COORD_LOG_KEY` | `debug.crossGame.s1DataSelectImageCoordLogKey` | `39` | Apostrophe | While playing Sonic 1, log the current camera as a preview override point for donated Data Select screenshot tuning. |

---

## Launch Profiles

The master title stores per-game launch defaults under `launch.s1`, `launch.s2`,
`launch.s3k` and `launch.cd`, edited from **Game Setup** on the hub.

### The hub

The hub is a shelf of game cards. The selected game's card is in the centre with
its original ROM-backed animated title logo; neighbouring games recede to the
sides, and the shelf slides when the selection changes. Logo textures are drawn
directly into the window viewport, so a larger window recovers source detail. The
default logical resolution remains 320x224; wider viewports show more of the shelf.
Games without a ROM stay on the shelf with a **ROM MISSING** card and a
**Locate ROM** action. Images are identified by their contents, not filenames.

Focus moves between three rows with Up/Down:

1. **Header tabs**, engine-wide: **Mods** (with the enabled-mod count),
   **Settings**, **Extras** (when built-in tools, examples, other mods or licences add entries), **Advanced**, **Quit**.
2. **The game card**. Left/Right changes game (wrapping), `Enter`/A starts it.
3. **Actions** for a stock game include **Start**, **Game Setup** and **Playback**.
   Standalone mod games offer Start only. A missing stock ROM replaces Start with
   **Locate ROM**, opening a file picker. The selected image is identified by its
   contents before its path is saved; any filename is accepted. Cancelling leaves
   the selected game and saved preferences unchanged.

The quiet badges below the game name report the saved setup, such as
`SONIC & TAILS`, `4:3`, `REWIND ON` or `2 MODS`; they are not controls.
Amber means a value is set for this game only. Long configurations end with
`+N MORE`. Game Setup shows the full configuration. Pagination dots are also
status only; game selection stays on the carousel. With Extras present at narrow
widths, Advanced is labelled **More** and Mods omits its count to preserve branding.

`Esc`/B returns to the card from any other row; on the card it opens the quit
confirmation (**Return to menu** is selected by default). A line under the
buttons describes the focused action or points to Game Setup. The footer lists only the controls that work on the current row,
as key caps (or controller buttons) with what each does; it never lists Up/Down.
`Tab` (controller Back/Select) opens Game Setup and `M` opens Mods as optional
shortcuts. Error pages wait for `Enter`/A or `Esc`/B.

The mouse works throughout the hub: hovering focuses a tab or button and
clicking runs it, clicking a side card selects that game, clicking the centre card
starts it, the wheel changes game and the right button goes back.

### Game Setup

Game Setup edits one game's launch profile. Its header reads **THIS GAME ONLY**.
**Players** offers a **Borrow from** preset and a **Team** editor. Open
**Team** to choose a character and game on each card. **+** adds a player.
**Advanced** changes a player's [individual choices](#custom-teams) or
position. **Gameplay** controls the shared rules and save screen. A gear
marks a player with overrides. Choose **Done** to return to the draft.
Back from the team page cancels those edits.

**Screen** holds Aspect ratio. **Extras** holds Rewind, Debug tools and Mods.
Sonic 3 & Knuckles groups these under **Options** alongside **Soundtrack**
and **Knuckles intro**.
Up/Down moves between rows. Left/Right or `Enter` changes the value.
`Backspace` (controller north button) resets the focused row.

**Soundtrack** defaults to **Sonic 3&K**. Choose **Sonic 3** and save to use
the original songs from the Sonic 3 half of the same ROM, including the title,
Data Select, Knuckles' theme, minibosses, extra lives and credits. Sound effects
stay the same. The hub's optional music follows the saved choice. A
suspended game keeps its current soundtrack until you start a new game.

**Knuckles intro** is off by default. Turn it on and save, then start
**Sonic 3 & Knuckles**. On Data Select, choose Knuckles alone on **No Save**
or an empty slot. Play starts beside the palm on Angel Island. Press
**Start** on either controller to skip the scene and play from the same
spot. Head left to collect the rings on the way back to the waterfall.

If Knuckles loses a life before the first star post, he starts by the
palm again without replaying the scene. Star posts still work as usual.
Loading a save, using Level Select or setting `debug.startup.s3kSkipIntros`
keeps the usual start.

Rewind, Debug tools and Aspect ratio follow the all-games Settings value until a
game overrides them. Those rows show **Use global (Off)**, with the current all-games
value in brackets; choosing On or Off overrides it for this game only and marks
the row amber. **Borrow from** and **Team** apply only to this game.
The Sonic 3&K preset on a cartridge host leaves team selection to Data Select.
For custom teams, new slots and No Save start with the configured players.
The Mods row lists enabled mods for this game. `Enter` opens the mod manager.

Edits form a draft. A **Save changes** footer button appears while edits are unsaved;
reach it after Mods with Down, before the first row with Up, or click it to save and close. `Esc`/B with unsaved
changes asks **Save**, **Discard** or **Keep editing**; without changes it simply
returns. `Tab` (controller Back/Select) saves and closes. Failed saves keep the
draft open for another try. Fill the screen, 21:9 and 32:9 are marked EXPERIMENTAL.

### Engine settings from the title

**Settings** holds preferences for every game under **Display**, **Sound**,
**Controls**, **Gameplay**, **Files** and **Capture**. The **Mods** tab
appears when an enabled mod has registered a [settings page](docs/modding/guides/mod-scenes.md#add-a-page-to-settings).
Choose a mod, then a group. Back offers to save or discard edits to that
group. The values live in the mod's own save folder and take effect when
it next starts. They stay separate from the engine draft and `config.yaml`.

Press Up from the first row to focus the tabs. Left and Right switch tabs.
Down returns to the rows.
Controls first focuses its Player 1 / Player 2 / Controllers / Shortcuts group
strip; Up again reaches the category tabs.
On a row, Left/Right changes booleans, enums and numbers, and `Enter`/A opens a
value picker, text editor or key-binding menu. Eight rows show at a time, with a
scrollbar for longer pages. Values that differ from the engine default are amber,
and a dot marks tabs that contain them. **Controls** holds the player bindings and
every non-debug shortcut key (display, rewind and capture shortcuts included).
**Gameplay** holds Rewind and Debug tools, which games follow unless their Game
Setup overrides them. Debug, playback, Discord, direct-launch characters and
cross-game keys live in **Advanced > Advanced settings**, alongside the shader
library folder, shader rendering phase, game speed, debug viewer scale, ROM
loading policy and Tape coast tuning. Rewind remains one Gameplay row. Display
keeps everyday screen, shader selection and colour options. Its **Window mode**
and **Scaling** rows apply from the menu, including from a paused game. Saving a
changed window mode opens a 15-second confirmation: **Keep changes** saves the
whole draft; **Revert display**, Back or timeout restores the old mode and keeps
the draft editable. The preview is never written to disk before confirmation.
Scaling applies when saved. Maximising a
window fills the desktop work area; the game image remains proportional, with
square pixels and centred bars where needed. Choose **Integer** scaling for
whole-number pixel multiples or **Fit** for the largest proportional image.

Windows smaller than the native picture downscale to keep the whole picture visible,
even with integer scaling selected. Fullscreen uses the current desktop resolution
and refresh rate. On Wayland, the compositor manages fullscreen and monitor placement;
borderless uses compositor fullscreen without automatic minimisation on focus loss.

Text editing supports ordinary keyboard typing and an onscreen keyboard with all
printable ASCII, case/symbol pages, cursor movement, deletion, and default
restoration. Down moves from the text field onto the keypad; Up from its top row
returns to the field. Arrows and D-pad move the same focus. Enter/A chooses the
highlighted key on the keypad or accepts the value in the text field; the keypad
also has an **OK** key. Typing directly returns focus to the field. Switching input
devices changes prompts without moving focus. This editor is shared with recording
target frames, join addresses, and lobby chat. Key bindings also offer physical
key/chord capture. Hold modifiers with a key for a chord; tap and release a
modifier to bind that key alone.

Each tab has a confirmed **Reset tab to defaults** action; Controls offers
**Reset all bindings**. Resets remain draft edits until saved. Changed rows carry
an amber dot. Save prompts list the old and new values, including per-game
inheritance changes, so you can review what will be saved.

Edits form a draft, counted in the footer. A **Save changes** header button appears
when dirty; click it or navigate Up past the category tabs (or Down past the last
row) and confirm to save and close. `Esc`/B with unsaved changes asks
**Save**, **Discard** or **Keep editing**, the same prompt as Game Setup. Save
writes the draft atomically; save errors retain the draft for retry.

**Details** (`F1` or the controller's north button) opens manually scrollable help,
the complete value/error, and when the setting takes effect: as soon as you save,
when you next start a game, or after a restart.

Settings that only take effect after you close and reopen OpenGGF carry an amber
**RESTART** tag on their row, and their help reads *Needs a restart: close and reopen
OpenGGF.* These are the frame rate, display shaders and their keys, the colour
profile, the rewind VHS effect, Discord, the start-up screens and default ROM, test
mode, window size, and turning sound off. After you save one with a new value, the
Settings and game-shelf footers show **RESTART NEEDED** until you restart. The
Settings tab row names the waiting changes (or counts them when the names do not
fit). Saving a setting back to the value OpenGGF started with clears the notice.
Everything else applies as soon as you save or when you next start a game; Details
says which.
Unchanged ROM previews are retained after saving. Current launch/session overrides
remain authoritative until the next launch. YAML remains an optional editing route.

Number fields use a numeric keypad; join addresses prioritize address punctuation.
For path fields, Up from the text field opens a controller browser. The browser
loads folders asynchronously and can be cancelled; **Use this folder** selects a
directory, while selecting a file returns its path. Type directly to enter a new
path. Unsupported font characters appear as `[U+...]` identities while stored text
remains unchanged. Details shows the full representation without truncation.

Hold a direction to repeat after a short delay; confirmation and Back never repeat.
Prompts use Xbox A/B/Y, PlayStation Cross/Circle/Triangle, or physical button
positions South/East/North for unrecognized controllers.

**Mods** keeps a draft. Back asks before discarding unsaved changes.
**Apply** saves and reloads mods at the title. You can keep OpenGGF open.

The Playback library loads in the background with a visible Cancel action.

**Advanced** offers **Playback browser** for recordings, BK2 movies and ROM trace
replays across all games, **Advanced settings** and **Controls / help** in compact rows.
The per-game **Playback** action opens the same browser filtered to that game.
Automatic test mode locks the browser to traces. Bare BK2 files without recorded
launch metadata show **Needs setup**; invalid files and source errors retain details. Help is also
available directly from the hub footer (`F1` or the controller north button). Each enabled mod may add one
entry of its own, which its card and the **Extras** tab both open, including when only one mod contributes
an entry; existing function-key shortcuts remain optional accelerators. Global
display and capture shortcuts remain available while the game card is focused,
but yield to the other hub rows and child pages so typing or rebinding a key
cannot change unrelated settings. Playback shortcuts do not run on the master title.

In **Playback**, a recording has a separate options page for the target frame, pause-on-desync,
fast-forward, playback, and full recording details. The Time Attack example has its own card on the games shelf and an entry under **Extras**.
See the [Time Attack example](#time-attack-bundled-mod). Mods exposes **Details**, **Order**, **Notices**, and
**Apply**, with paginated findings and confirmations. Trace replay lists,
loading/failure pages, standalone New Game/Continue, and help share the same
native typography and keyboard/controller navigation.

Profiles are persistent defaults for future manual launches, but applying a profile is
session-only. A launch can temporarily override live rewind, cross-game donation, debug
tools, display aspect, main character, and sidekick without writing those values into the
global gameplay keys (`rewind.liveEnabled`, `crossGame.*`, `debug.flags.debugView`,
`display.aspect`, or `characters.*`). `rewind`, `debugTools` and `aspect` set to
`"global"` apply no override, so the game follows the all-games value; `"on"`/`"off"`
(or a pinned aspect) override it for that game. Configs written before these
switches had a Default value are migrated on load: `true` becomes `"on"` and the old
stock `false` becomes `"global"`. Programmatic trace launches clear any stale launch
profile overrides and skip profile application.

`crossGameSource: "off"` disables donation for that game launch and restores the built-in
`crossGame.source` default in the session overlay so the donor choice cannot leak from a
previous launch. **Borrow from** selects this preset. Cartridge Data Select
offers enabled mod characters and their available default pairs after the
built-in and configured teams. With a custom team, the saved roster still
belongs to the slot. See [Custom teams](#custom-teams) for per-player sources.

`aspect: "global"` inherits the normal `display.aspect` setting; pinned
aspect values such as `"WIDE_16_9"` apply only for that game session. They change the
logical projection within the existing window, restoring the global projection
when returning to the master title. In Game Setup, pinned aspects are amber
overrides. Fill the screen, 21:9 and 32:9 are red and marked EXPERIMENTAL.
Fill stores the choice in the profile. Each device works out its own width.

Stock defaults:

| Game | `rewind` | `crossGameSource` | `debugTools` | `aspect` | `mainCharacter` | `sidekick` |
|------|----------|-------------------|--------------|----------|-----------------|------------|
| Sonic 1 | `"global"` | `"off"` | `"global"` | `"global"` | `"sonic"` | `"none"` |
| Sonic 2 | `"global"` | `"off"` | `"global"` | `"global"` | `"sonic"` | `"tails"` |
| Sonic 3&K | `"global"` | `"off"` | `"global"` | `"global"` | `"sonic"` | `"tails"` |
| Sonic CD | `"global"` | `"off"` | `"global"` | `"global"` | `"sonic"` | `"none"` |

| Key | YAML path | Type | Default | Description |
|-----|-----------|------|---------|-------------|
| `LAUNCH_CD_REWIND` | `launch.cd.rewind` | enum | `"global"` | CD live rewind follows the global preference unless on/off is selected. |
| `LAUNCH_CD_CROSS_GAME_SOURCE` | `launch.cd.crossGameSource` | enum | `"off"` | Preset or custom team. Choose off, s1, s2, s3k or custom. |
| `LAUNCH_CD_DONATIONS` | `launch.cd.donations` | string | `""` | Ordered sources and shared options for [custom teams](#custom-teams). |
| `LAUNCH_CD_DEBUG_TOOLS` | `launch.cd.debugTools` | enum | `"global"` | CD debug tools follow the global preference unless on/off is selected. |
| `LAUNCH_CD_ASPECT` | `launch.cd.aspect` | enum | `"global"` | CD display aspect follows the global preference by default. |
| `LAUNCH_CD_MAIN_CHARACTER` | `launch.cd.mainCharacter` | string | `"sonic"` | Main character code for Game Setup, including available mod characters. |
| `LAUNCH_CD_SIDEKICK` | `launch.cd.sidekick` | string | `"none"` | Ordered comma-separated sidekicks for Game Setup. Use `"none"` for solo play. |
| `LAUNCH_S1_REWIND` | `launch.s1.rewind` | enum | `"global"` | Live rewind for manual Sonic 1 launches: `"global"` follows `rewind.liveEnabled`; `"on"`/`"off"` override it. |
| `LAUNCH_S1_CROSS_GAME_SOURCE` | `launch.s1.crossGameSource` | enum | `"off"` | Preset or custom team. Choose off, s2, s3k, scd or custom. |
| `LAUNCH_S1_DONATIONS` | `launch.s1.donations` | string | `""` | Ordered sources and shared options for [custom teams](#custom-teams). |
| `LAUNCH_S1_DEBUG_TOOLS` | `launch.s1.debugTools` | enum | `"global"` | Debug tools for manual Sonic 1 launches: `"global"` follows `debug.flags.debugView`; `"on"`/`"off"` override it. |
| `LAUNCH_S1_ASPECT` | `launch.s1.aspect` | enum | `"global"` | Display aspect for manual Sonic 1 launches: `"global"` or a `display.aspect` preset. |
| `LAUNCH_S1_MAIN_CHARACTER` | `launch.s1.mainCharacter` | string | `"sonic"` | Main character code for Game Setup, including available mod characters. |
| `LAUNCH_S1_SIDEKICK` | `launch.s1.sidekick` | string | `"none"` | Ordered comma-separated sidekicks for Game Setup. Use `"none"` for solo play. |
| `LAUNCH_S2_REWIND` | `launch.s2.rewind` | enum | `"global"` | Live rewind for manual Sonic 2 launches: `"global"` follows `rewind.liveEnabled`; `"on"`/`"off"` override it. |
| `LAUNCH_S2_CROSS_GAME_SOURCE` | `launch.s2.crossGameSource` | enum | `"off"` | Preset or custom team. Choose off, s1, s3k, scd or custom. |
| `LAUNCH_S2_DONATIONS` | `launch.s2.donations` | string | `""` | Ordered sources and shared options for [custom teams](#custom-teams). |
| `LAUNCH_S2_DEBUG_TOOLS` | `launch.s2.debugTools` | enum | `"global"` | Debug tools for manual Sonic 2 launches: `"global"` follows `debug.flags.debugView`; `"on"`/`"off"` override it. |
| `LAUNCH_S2_ASPECT` | `launch.s2.aspect` | enum | `"global"` | Display aspect for manual Sonic 2 launches: `"global"` or a `display.aspect` preset. |
| `LAUNCH_S2_MAIN_CHARACTER` | `launch.s2.mainCharacter` | string | `"sonic"` | Main character code for Game Setup, including available mod characters. |
| `LAUNCH_S2_SIDEKICK` | `launch.s2.sidekick` | string | `"tails"` | Ordered comma-separated sidekicks for Game Setup. Use `"none"` for solo play. |
| `LAUNCH_S3K_REWIND` | `launch.s3k.rewind` | enum | `"global"` | Live rewind for manual Sonic 3&K launches: `"global"` follows `rewind.liveEnabled`; `"on"`/`"off"` override it. |
| `LAUNCH_S3K_CROSS_GAME_SOURCE` | `launch.s3k.crossGameSource` | enum | `"off"` | Preset or custom team. Choose off, s1, s2, scd or custom. |
| `LAUNCH_S3K_DONATIONS` | `launch.s3k.donations` | string | `""` | Ordered sources and shared options for [custom teams](#custom-teams). |
| `LAUNCH_S3K_DEBUG_TOOLS` | `launch.s3k.debugTools` | enum | `"global"` | Debug tools for manual Sonic 3&K launches: `"global"` follows `debug.flags.debugView`; `"on"`/`"off"` override it. |
| `LAUNCH_S3K_ASPECT` | `launch.s3k.aspect` | enum | `"global"` | Display aspect for manual Sonic 3&K launches: `"global"` or a `display.aspect` preset. |
| `LAUNCH_S3K_MAIN_CHARACTER` | `launch.s3k.mainCharacter` | string | `"sonic"` | Main character code for Game Setup, including available mod characters. |
| `LAUNCH_S3K_SIDEKICK` | `launch.s3k.sidekick` | string | `"tails"` | Ordered comma-separated sidekicks for Game Setup. Use `"none"` for solo play. |
| `LAUNCH_S3K_SOUNDTRACK` | `launch.s3k.soundtrack` | enum | `"s3k"` | Use `"s3k"` for Sonic 3 & Knuckles music or `"s3"` for the Sonic 3 versions. Applies on the next manual launch. |
| `LAUNCH_S3K_KNUCKLES_INTRO` | `launch.s3k.knucklesIntro` | bool | `false` | Start a new solo game as Knuckles with the opening by the palm on Angel Island. Applies on the next manual launch. |

Launch profile values

| Field | Values |
|-------|--------|
| `crossGameSource` | `"off"`, `"s1"`, `"s2"`, `"s3k"`, `"scd"`, `"custom"`. A preset naming the host becomes `"off"`. |
| `aspect` | `"global"`, `"NATIVE_4_3"`, `"WIDE_16_10"`, `"WIDE_16_9"`, `"ULTRA_21_9"`, `"SUPER_32_9"`, `"FILL_SCREEN"` |
| `mainCharacter` | `"sonic"`, `"tails"`, `"knuckles"` or an available mod character such as `"mica-and-talon:mica"` from the MICA and TALON example. Choices depend on the host and donor. |
| `sidekick` | `"none"` for solo play or a comma-separated list of available character codes in follow order. |

---

## Characters

| Key | YAML path | Type | Default | Description |
|-----|-----------|------|---------|-------------|
| `MAIN_CHARACTER_CODE` | `characters.main` | string | `"sonic"` | Identity of the player-controlled character for direct launches. Native choices are Sonic in S1, Sonic/Tails in S2, and Sonic/Tails/Knuckles in S3K; donors and registered character patches can change availability. Hub launches use Game Setup or Data Select instead. |
| `SIDEKICK_CHARACTER_CODE` | `characters.sidekick` | string | `"tails"` | CPU-controlled sidekicks spawned alongside the main character, comma-separated in follow order (`"tails,knuckles"`: Tails follows the player, Knuckles follows Tails). Defaults to `"tails"` (Tails AI enabled). Set to `"sonic"` to clone the player, or `""` (empty) to disable sidekicks. Settings > Advanced edits the line as an ordered list. |
| `HEROES_MODE` | `characters.heroesMode` | bool | `false` | Heroes mode. With a sidekick team, `HEROES_SWITCH_BACK_KEY` and `HEROES_SWITCH_FORWARD_KEY` (gamepad LT and RT) hand control to the previous or next team member. It needs a native, custom, borrowed or mod team with a sidekick. Settings > Gameplay greys the row out when the selected game has none. Switching is off during trace replay and recording, Competition and Time Attack, and in special and bonus stages. Applies from the next game start. Applies to hub and direct launches. |
| `HEROES_SWITCH_BACK_KEY` | `characters.heroesSwitchBackKey` | key | `A` | Heroes mode: hand control to the previous team member. Player 1 X (LT/L2 on a gamepad) also switches back. Edited under Settings > Controls > Shortcuts. |
| `HEROES_SWITCH_FORWARD_KEY` | `characters.heroesSwitchForwardKey` | key | `S` | Heroes mode: hand control to the next team member. Player 1 Z (RT/R2 on a gamepad) also switches forward. Edited under Settings > Controls > Shortcuts. |
| `DATA_SELECT_EXTRA_PLAYER_COMBOS` | `characters.dataSelectExtraCombos` | string | `""` | Extra team combinations shown on the S3K Data Select screen. Format is `main,sidekick1,sidekick2;main2,sidekick1`. The first character in each group is the main character; remaining entries are sidekicks. Example: `"sonic,knuckles;sonic,tails,tails;knuckles,tails"`. This only affects Data Select team choices; normal gameplay and Level Select still use `MAIN_CHARACTER_CODE` and `SIDEKICK_CHARACTER_CODE`. Settings > Advanced > Extra character teams edits the list as teams: add, edit, reorder or remove them, choosing each team's player and sidekicks. |

The direct-launch and extra-team editors warn when a team has more than 32 CPU
sidekicks. At launch, the selected team's sprite banks must fit the available
character art space for that scene. The main character and the first sidekick
keep private art banks. Later followers share one resident copy of each art set
(body, Tails' tails and, in Sonic 3 & Knuckles or with it donating, the
insta-shield) wherever that copy takes less space than a private bank for each
follower using it; otherwise they keep private banks, so a team never needs
more space than with private banks alone. In Sonic 3 & Knuckles, Super Sonic
draws from Sonic's shared copy; other powered forms and the games' spindash dust
keep private banks. Many followers of the same
characters therefore fit, while a few followers or many different characters
gain little. In Sonic 3 & Knuckles (or with it donating) the check also counts
shield art banks: one for each insta-shield user that keeps a private bank
(113 fit, 112 with donation), plus the followers' shared insta-shield.
With `HEROES_MODE` on, any member can become the leader, so no follower shares
art, and every member of a Sonic 3 & Knuckles team counts for two shield banks
(a shield that follows the leader and the gold team shield): at most 56 members
fit.
A refused launch offers to keep
the team's first sidekicks that fit and saves that shorter team where it was
chosen.

### Character Workshop developer preview

Start the JVM with `-Dopenggf.characterWorkshop=true` to show **Extras >
Character Workshop**. The preview is off by default and hidden in test mode.
Choose an installed game and a design. **Moves like** offers Sonic in all four
games, Tails in Sonic 2 and Sonic 3 & Knuckles, and Knuckles in Sonic 3 & Knuckles. A saved design works in any game that offers
its moves. The library explains unavailable moves and leaves the file alone.

Choose a colour and adjust its three channels.
The striped swatch changes all fur shades together. The next fifteen swatches
edit individual colours. Select the name to edit it. **Reset** restores the
selected swatch or the whole fur group when the striped swatch is active. **Save**
writes the design on the current device. **Play solo** also works with unsaved
changes.

### Shared-screen co-op developer preview

Start the JVM with `-Dopenggf.sharedScreen=true` to show **Co-op** on each
supported game card. It is off by default and hidden in test mode. The
same switch enables the `-Dopenggf.coop=sonic,tails` direct launch.
Stock characters and saved levels work without the Character Workshop.
Enable both previews to use saved character designs.

To play together, choose **Co-op** on the game's card. Each player joins with
a controller or one of the two keyboard layouts. Use left and right to choose
a stock character or a compatible saved design, then confirm. Player 1 can
change the camera with up and down. Once ready, player 1 can press left or
right to open the level list. Use up and down for the zone, left and right
for the act and confirm to return to the lobby. Back cancels. Everyone sees
the chosen start before player 1 presses Start. Each game remembers the last
confirmed choice until you quit OpenGGF.
Two to four players can join. Choosing the same move set or design more than
once is fine. If player 1 leaves, the next player leads with their own
character. A boss or scripted sequence can delay the change of leader.

The lobby uses a 320-pixel play area and keeps your display aspect. On a
wide display the extra scenery is outside the play area. The experimental
400-pixel session uses the full 16:9 view for play. Returning to the main
menu restores your display settings.

Where Tails can fly, fly just above a teammate to pick them up. The same
move works with Tails-based designs. Each flyer can carry one passenger.
If two players are in reach, the nearer player number wins, then the lower
number on a tie. The passenger presses jump to let go. Hold a direction
while jumping for a longer delay before the same pair can reconnect.
Sonic 2's own Tails cannot fly.

On platforms with the editor, **My levels** lists this game's saved
editor projects. Select the row above the first zone, then choose a level
with left or right. A project plays as a single act. Finishing it or ending
the run returns to Co-op. Open the editor again to make changes.

Use a stock copy or a new level in the cartridge games. Sonic CD offers
stock copies only. Leave clear space over solid ground for the team behind
the start, with 24 pixels per additional player. Remove fixed teams, external
media and Stageplay triggers. Resolve blocking Level Check findings. If the
project changes while the lobby is open, reopen Co-op to see the new version.
Only a digest of the project goes in the session. The local project stays
on this device.

Select **Parts** to try Comet shoes, a Lynx or Rook helmet, a jacket and
a scarf. Use left and right on a row to change one piece or return it to
**Original**. The walking and running previews show each change. Select
**Colours** to return to the swatches. Outfits use the same moves, hitboxes
and timing as the original character. Balls, miniature poses and some scripted
poses retain their original shape. The life counter wears the lead player's
helmet. Short names appear where the native display has room.

Each player can have a separate palette. If private palettes run out, a HUD
message names the players using their original look. In Sonic 3 & Knuckles
the fourth Sonic fur shade becomes shoe trim. The game keeps control of
underwater colours, fades and temporary changes such as Super forms. Results and endings retain
their own artwork.

**My characters** can rename, copy, delete, import and export designs. The library
lives in the host's private machine state under `characters/`. Import makes a new
copy. Export writes a fresh `.ogfoc` file to the chosen folder. Files contain
the name, choices and colour edits. The session carries only the appearance
and move set. The life counter reads the name separately on this machine.
External packs and unsupported attachments are kept as
unavailable references. The preview makes no downloads and rejects badges.

---

## Audio

| Key | YAML path | Type | Default | Description |
|-----|-----------|------|---------|-------------|
| `AUDIO_ENABLED` | `audio.enabled` | bool | `true` | Master switch for all audio output (music and SFX). |
| `AUDIO_MUSIC_VOLUME` | `audio.musicVolume` | int | `100` | Music volume, 0–100 percent. Each sound-chip channel takes the volume of the track type that last wrote to it, so sound effects that borrow a music channel keep the sound-effect volume. `0` gives game audio with sound effects and no music, for example for recordings. Presentation only: the driver, gameplay, rewind and traces are unchanged. Applies as soon as it is saved. |
| `AUDIO_SFX_VOLUME` | `audio.sfxVolume` | int | `100` | Sound-effect volume, 0–100 percent, applied the same way. |
| `AUDIO_HUB_MUSIC_ENABLED` | `audio.hubMusicEnabled` | bool | `false` | Loop music from the selected game's ROM or disc in the hub. |
| `AUDIO_HUB_MUSIC_VOLUME` | `audio.hubMusicVolume` | int | `20` | Hub theme volume, 0–100 percent; the theme is filtered and quieter while a child menu is open. |
| `AUDIO_SONIC_CD_SOUNDTRACK` | `audio.sonicCdSoundtrack` | enum | `"GAME"` | `GAME` follows the [played disc](#sonic-cd-disc-and-native-captures). Select `USA`, `JAPAN` or `EUROPE` to use another supplied disc's music in the hub and on the next Sonic CD launch. |
| `REGION` | `audio.region` | string | `"NTSC"` | Hardware region: `"NTSC"` (60 Hz) or `"PAL"` (50 Hz). Selects the outer simulation/audio service cadence and affects SMPS tempo timing and DAC sample rates. Under NTSC, each region service advances the sound chips by one NTSC hardware frame (896,040 master clocks), so at a 60 Hz service cadence music sounds about 1.29 per mille higher and faster than on a 59.92 Hz console. Under PAL, each region service advances the chips by 1/50 s, because PAL chip clocks are not modelled. |
| `DAC_INTERPOLATE` | `audio.dacInterpolate` | bool | `false` | Optional smoothing with no hardware counterpart: `true` writes a linearly interpolated value between DAC (drum) samples when the chip bus is idle. Off by default to preserve the hardware's stepped output; it never changes sample pitch or length. |
| `AUDIO_FM_CORE` | `audio.fmCore` | string | `"fast"` | Which FM synthesis core renders music and SFX. `"accurate"` is the cycle-exact Nuked-OPN2 port and the audio parity oracle; `"fast"` is the default register-level clean-room core (lower CPU cost, not bit-exact). Existing explicit selections are preserved. Unknown values fall back to `"accurate"`. Changes apply live via a standby warm-up and 20 ms crossfade without restarting the game (either from Settings or via the optional `debug.keys.fmCoreToggle` hotkey); rewind restores whichever core was live at that checkpoint. Physical audio parity captures remain locked to the accurate core. |
| `AUDIO_INTERNAL_RATE_OUTPUT` | `audio.internalRateOutput` | bool | `false` | Output audio at the YM2612 internal sample rate (~53 kHz) rather than the system rate. Useful for bit-accurate captures; may cause issues on some audio drivers. |
| `FM6_DAC_OFF` | `audio.fm6DacOff` | bool | `true` | Silence FM channel 6 whenever a DAC note is active. Matches the SMPSPlay parity hack used in Sonic 2; prevents FM bleed audible during percussion. |

`audio.psgNoiseShiftEveryToggle` was removed in 0.6: the PSG noise LFSR now
always clocks once per rising edge of the noise square wave (the hardware/
libvgm rule), matching the shipped console. If it is still present in an
existing `config.yaml`, it is ignored with a logged warning rather than
rejected.

## Multiplayer Chat

These global personal preferences appear in **Engine Settings → Gameplay** and
apply immediately after saving, including to an already open multiplayer scene.
They are separate from a room's Full Chat, Quick Chat or Off policy.

| Key | YAML path | Type | Default | Description |
|-----|-----------|------|---------|-------------|
| `MULTIPLAYER_CENSOR_PROFANITY` | `multiplayer.censorProfanity` | bool | `true` | **Censor Profanity:** mask listed words in player chat and sender names locally. |
| `MULTIPLAYER_CHAT_DISABLED` | `multiplayer.disableChat` | bool | `false` | **Disable Multiplayer Chat:** hide typed and quick player messages, clear visible chat history and discard incoming player chat. Re-enabling does not reveal a hidden backlog. Connection, race, vote, roster and LAN-invite notices remain visible. Sending remains subject to the room's policy. |

The filter ships a small, original, manually curated starter dictionary for
English, French, German, Spanish, Italian, Portuguese, Polish, Russian, Turkish,
Japanese, Korean and Chinese. All packs apply regardless of UI language. Coverage
is initial, conservative, incomplete and not human-linguist-reviewed.
It compares complete Unicode tokens using NFKC, locale-independent lowercase and
NFKC again; accents, combining marks and internal apostrophes remain significant.
Matched original spans become `***`; all other text keeps its original spelling.
It avoids substring matching and ambiguous short words or names. Whole-run matching
can miss insults embedded in unspaced CJK text, and split words, inflections,
leetspeak, homographs and other evasions can pass through. There is no network,
machine-learning or intent classification. The dictionary loads once and is
limited to 1024 normalized keys and 64 KiB of UTF-8 resource data.

## Capture

OpenGGF has two separate recording systems:

- **Live viewport recording:** press `Shift+O` — or whatever `capture.toggleKey`
  is set to, since the modifiers are part of the value — during normal windowed
  execution to start and press it again to stop. This
  writes `capture-live-<UTC timestamp>.mkv` under `capture.outputDir` using
  lossless FFV1 video and stereo FLAC audio. It captures only the physical game
  viewport—not window borders or letterbox/pillarbox bars—and automatically
  stops if the viewport moves or changes size. Forward play, pause/frame-step
  silence, and held-rewind/release audio are synchronized with the displayed
  frames. The top-right `VIDEO` plate (red record glyph) is window-only: both the
  MKV and F12 screenshots exclude it. If a recording ends for a reason you did not
  ask for, a red `VIDEO STOPPED: RESIZED` or `VIDEO STOPPED: ERROR` plate replaces
  it in the same place for three seconds, so an interrupted recording is
  distinguishable from one you stopped yourself. Pressing the toggle again clears
  the notice. It is window-only on the same terms as the indicator.

### Capture codecs

`capture.codec` selects the video codec and `capture.audioCodec` the audio
codec, for both live viewport recording and trace capture.

| Codec | Lossless | Notes |
|---|---|---|
| `ffv1` (default) | yes | Largest files, most widely playable. |
| `h264` | yes | Much smaller than FFV1. Encoded as RGB — see below. |
| `h265` | yes | Smaller still, slowest to encode. Encoded as RGB. |
| `flac` (default) | yes | Audio matches the engine's output exactly. |
| `aac` | **no** | Lossy. Small files; the audio is not what the engine produced. |
| `mp3` | **no** | Lossy. Most portable, largest quality loss. |

**Why H.264 and H.265 use RGB.** The usual "lossless" settings — `-crf 0`, or
`-x265-params lossless=1` — are lossless in the codec's own colour space, but
the recorder submits RGB frames and converting them to YUV and back does not
return the original pixels. Even 4:4:4, which discards no chroma resolution,
differs. So `h264` uses `libx264rgb` and `h265` uses planar RGB (`gbrp`), which
are byte-exact. The cost is compatibility: RGB H.264/H.265 is valid but some
players will not decode it. If a recording will not play elsewhere, use `ffv1`.

Choosing `aac` or `mp3` means the recording is no longer a faithful capture of
the engine's audio. That is a legitimate choice for sharing a clip; it is not
appropriate for comparing audio against reference material.

### Containers

`capture.container` sets the recording's file extension, and ffmpeg picks its
muxer from it. Recent ffmpeg will write any of the codecs above into either
container — FFV1 and FLAC in MP4 both produce valid files — but *player*
support is far narrower than what ffmpeg will write:

| Container | Plays reliably with |
|---|---|
| `mkv` (default) | Everything here. The safe choice. |
| `mp4` | `h264` or `h265` video with `aac` audio. An MP4 holding FFV1 or FLAC is a valid file that most players will refuse. |

So MP4 is worth choosing when the recording is going somewhere that expects
it, paired with the lossy example below. For anything else, keep `mkv`.

`-movflags +faststart` — the usual "web-optimised" flag — is an MP4 feature
and only takes effect when the container is MP4. Add it through
`capture.ffmpegPass2Args`.

### Overriding the ffmpeg commands

Recording runs ffmpeg twice: the first pass encodes frames arriving on
`pipe:0` into a lossless intermediate, the second muxes that with the raw audio
into the finished file. `capture.ffmpegPass1Args` and `capture.ffmpegPass2Args`
replace the argument list of each pass independently. The executable itself is
resolved from `PATH` and prepended; everything after it is yours.

Each key takes one of three values:

| Value | Effect |
|---|---|
| `default` | The engine's built-in command. Keep this unless you need something specific — it means later improvements still reach you. |
| *(empty)* | Skip the pass. Only valid for pass 2: the encode output is published as-is, so **the recording has no audio**. A fast video-only capture. |
| anything else | Used literally, after placeholder expansion. |

Placeholders for pass 1: `{width}` `{height}` `{fps}` `{scale}`
`{scaledWidth}` `{scaledHeight}` `{videoCodecArgs}` `{videoOut}`.
For pass 2: `{videoIn}` `{audioIn}` `{sampleRate}` `{audioCodecArgs}`
`{output}`.

The unquoted `{videoCodecArgs}` and `{audioCodecArgs}` placeholders expand into
separate ffmpeg arguments. Other placeholder values, including paths containing
spaces, remain single values.

Arguments split on whitespace. Quote a value whose expansion may contain
spaces — `"{output}"` — and the placeholder still expands inside the quotes. An
unknown placeholder fails when the recording starts, rather than reaching
ffmpeg as a filename and failing later with an unrelated error.

Pass 1 cannot be empty: it is where the submitted frames are encoded. Frames
always arrive as `rawvideo`/`rgba` on `pipe:0`, so a replacement command must
still read them from there.

```yaml
capture:
  codec: "h264"
  audioCodec: "flac"
  # Video only, no mux pass:
  ffmpegPass2Args: ""
```

#### Example: small, portable, lossy

The codec keys stay lossless by design, so compressing for sharing means
replacing the encode pass. This writes CRF 24 H.264 in `yuv420p` — the
most widely playable combination there is — and lets the built-in mux
pass add AAC:

```yaml
capture:
  audioCodec: "aac"
  ffmpegPass1Args: >-
    -y -f rawvideo -pix_fmt rgba -s {width}x{height} -r {fps} -i pipe:0
    -vf vflip,scale={scaledWidth}:{scaledHeight}:flags=neighbor
    -c:v libx264 -crf 24 -preset veryfast -pix_fmt yuv420p -an {videoOut}
```

Note what changed relative to the lossless `h264` codec setting: this uses
`libx264` with `yuv420p` rather than `libx264rgb`, and a CRF of 24 rather
than 0. Both make it lossy, which is the point here — the result is a
small file that plays anywhere, and it is no longer a faithful capture.
There is no large lossless intermediate either, since the encode pass
compresses directly and the mux pass only copies the video stream.

For a web-ready file, set `capture.container` to `mp4` as well and add
`-movflags +faststart` to the mux pass:

```yaml
capture:
  container: "mp4"
  audioCodec: "aac"
  ffmpegPass2Args: >-
    -y -i {videoIn} -f s16le -ar {sampleRate} -ac 2 -i {audioIn}
    -c:v copy {audioCodecArgs} -movflags +faststart {output}
```

- **Trace capture:** the headless `TraceCaptureTool` renders a chosen trace.
  Its scale, frame-rate, and video codec can be selected by trace-tool options;
  `capture.container`, `capture.audioCodec`, and the ffmpeg pass settings control
  the published container and audio mux, just as they do for live recording.

Both paths require `ffmpeg` on `PATH`; live media verification and inspection
also use `ffprobe`. Live recording is separate from input recording.
Use Shift with Record (F9 by default, `debug.recording.recordKey`) to
start an input recording. Rewind is blocked while
an input/movie recording is active, because its input log cannot represent
rolling the world back. Stop that recording before rewinding.

Live recording treats an unavailable or failed audio tap as an audio-only
failure: video continues and the MKV retains a phase-correct stereo-silence
track. Encoder, output-file, and mux failures still stop the whole recording.
Stopping waits while queued frames continue encoding, then allows the encoder
to finalize the recording under its own timeout. The five-second queue watchdog
measures stalled frame progress, not total recording-finalization time. Application
shutdown can still cancel an unfinished recording after its bounded wait.
For development validation only, launch the JVM with
`-Dopenggf.debug.liveCaptureAudioFailAfterFrames=N` to inject a tap failure
before drain `N + 1`, after exactly `N` successful audio-frame drains. The
property is not stored in `config.yaml`; it is disabled when absent or set to
`-1`. Invalid values and values below `-1` warn and disable injection.

These keys set the code defaults; trace CLI flags override the trace-specific
ones. The bundled `config.yaml` supplies the live toggle default.

| Key | YAML path | Type | Default | Description |
|-----|-----------|------|---------|-------------|
| `CAPTURE_OUTPUT_DIR` | `capture.outputDir` | string | `"target/trace-videos"` | Output directory for live and trace capture videos. |
| `CAPTURE_TOGGLE_KEY` | `capture.toggleKey` | key | `SHIFT+O` | Live viewport recording toggle. The modifiers live in the value (`CTRL+SHIFT+O`, `META+O`, or a bare key such as `SCROLL_LOCK` for none) and are matched exactly. A bare `O` is reserved — the compatibility migration rewrites it back to `SHIFT+O` on every launch. |
| `CAPTURE_SCALE` | `capture.scale` | int | `4` | Trace capture only: integer nearest-neighbor upscale factor applied to captured frames; live viewport recording always uses scale 1. |
| `CAPTURE_FPS` | `capture.fps` | int | `60` | Trace capture only: output frame rate. Live viewport recording uses the selected region rate (60 Hz NTSC / 50 Hz PAL), with one picture and matching PCM interval per admitted region service, independently of window swaps. |
| `CAPTURE_CODEC` | `capture.codec` | string | `"ffv1"` | Video codec for live and trace capture: `ffv1`, `h264` or `h265`. All three are lossless — see the note below. |
| `CAPTURE_CONTAINER` | `capture.container` | string | `"mkv"` | Recording file extension. ffmpeg selects its muxer from this — see "Containers" below. |
| `CAPTURE_AUDIO_CODEC` | `capture.audioCodec` | string | `"flac"` | Audio codec: `flac`, `aac` or `mp3`. **`aac` and `mp3` are lossy**: the recorded audio will not match what the engine produced. `flac` is lossless. |
| `CAPTURE_QUEUE_BUDGET_MB` | `capture.queueBudgetMb` | int | `192` | Memory budget in MB for the live-recording encoder queue. The queue holds whole frames, so it holds fewer at larger viewports; a deeper queue absorbs longer encoder stalls before backpressure stalls the game loop. |
| `CAPTURE_ENCODER_THREADS` | `capture.encoderThreads` | int | `0` | ffmpeg thread count for the encode pass; `0` lets ffmpeg choose. FFV1 is sliced so it can use threads; x264/x265 already thread internally, so prefer `capture.encoderPreset` for them. |
| `CAPTURE_ENCODER_PRESET` | `capture.encoderPreset` | string | `"fast"` | x264/x265 speed preset (`ultrafast` … `placebo`); blank uses the encoder's own default. Ignored by FFV1. Presets trade encode speed for file size and never affect losslessness. |
| `CAPTURE_FFMPEG_PASS1_ARGS` | `capture.ffmpegPass1Args` | string | `"default"` | **Advanced.** Full ffmpeg argument list for the encode pass. See "Overriding the ffmpeg commands" below. |
| `CAPTURE_FFMPEG_PASS2_ARGS` | `capture.ffmpegPass2Args` | string | `"default"` | **Advanced.** Full ffmpeg argument list for the mux pass; leave empty to skip it and record video only. |

Live recording reuses a bounded pool of RGBA arrays (encoder queue capacity plus
two in-flight frames). On OpenGL 2.1 or newer, two additional GPU pixel-pack
buffers overlap readback with the next presentation; their memory is outside
`capture.queueBudgetMb`. Older contexts use synchronous readback. Video and audio
remain paired, and stopping flushes the final pending frame. Sustained GPU or
encoder overload can still block lossless recording; the queue cannot compensate
for an encoder that remains slower than playback.

Invoke the tool through Maven (requires a ROM in the working directory, an offscreen-capable GL context, and `ffmpeg` on `PATH`):

```bash
mvn exec:java "-Dexec.mainClass=com.openggf.tools.TraceCaptureTool" "-Dexec.args=--trace <id|name|dir> --out-dir target/trace-videos"
```

CLI flags (all optional except `--trace`; unspecified flags fall back to the `CAPTURE_*` defaults above):

| Flag | Default | Description |
|------|---------|-------------|
| `--trace <id\|name\|dir>` | (required) | Trace to capture: a 0-based `TraceCatalog` index, a trace directory name, or a direct path to a trace directory. |
| `--out-dir <dir>` | `CAPTURE_OUTPUT_DIR` | Output directory. The file is written as `capture-<trace-name>-<UTC>.mkv`. |
| `--scale <n>` | `CAPTURE_SCALE` | Integer nearest-neighbor upscale factor. |
| `--fps <n>` | `CAPTURE_FPS` | Output frame rate. |
| `--codec <name>` | `CAPTURE_CODEC` | Capture video codec. |
| `--no-ghosts` / `--ghosts` | `TRACE_SHOW_DESYNC_GHOSTS` | Hide / show the desync ghost(s) in the captured video (overrides the config flag for this run). |
| `--no-sprite-limits` | Native limits on | Render without native sprite dropout (`DISPLAY_SPRITE_SCANLINE_LIMIT=false`, the normal-play default). Captures otherwise enforce the native per-line limits so frames compare with ROM images. |

Desync-ghost / game-HUD / debug-HUD visibility during capture is governed by the `TRACE_SHOW_*` keys in the Debug section; `--no-ghosts`/`--ghosts` is a per-run override for the ghost flag. Game-HUD and debug-HUD visibility are set via those config keys (no CLI flag yet).

Audio: headless capture installs `HeadlessSmpsAudioBackend`, a true no-device SMPS backend that synthesizes the music for the recording but **opens no audio device** (no speaker output; works on machines with no audio hardware). Audio is captured at the engine's 48 kHz synthesis rate and muxed as lossless FLAC, synced 1:1 with video.

## Time Attack (bundled mod)

The **Time Attack** example includes multiplayer racing and starts enabled on desktop.
Open its card on the games shelf, or **Extras → Time Attack**. Switch it off or on in **Mods**.
The engine no longer owns `timeAttack.*` settings. On its first opening, the mod imports
previous retry, network and minimap preferences from `config.yaml` or legacy `config.json`,
including the engine's `.bak` and numbered backup files, if it has no `settings.txt` yet.
Saved complete join addresses are discarded during import and are no longer written.
Other mod settings and the source files are preserved. During a run, **R** retries the
act from its start by default; change **Settings > Retry key** to use another key. The mod keeps best ghosts in `ghosts/<game>/` and the player identity in
`identity/`, the same locations as before the move.

The menu's **Mode** row offers **Solo**, **Host LAN**, **Join LAN** and **Browse** (rooms on a
master server). Select the room's game before joining. The host compares the reported
engine version and ROM checksum for compatibility. Each round plays as its own run.
The lobby returns when the run ends. Leaving the lobby closes the room connection
and, for a host, the room.

**Host LAN** tries to register a DIRECT room with your configured master.
Choose **Off (LAN only)** for the master server to stop automatic registration.
A public DIRECT room can appear in the browser when registration succeeds.
Room members see one another's names and finish times, including in
private rooms. **Times shared in this room · Unverified** (**SHARED TIMES ·
UNVERIFIED** in the browser) means the times stay in the room and nobody has
verified them.
In an official room, the master can ask for a recording of your inputs for a spot
check. Rooms that players create are never spot-checked. A failed check rejects that
time and goes to a moderator; it is not a ban. A second failed check within 30 days
puts the account on hold until a moderator reviews both. While on hold you can still
browse rooms, but you cannot create, join or ready in one.

Room creation offers **Public** and **Private**. Listed public rooms appear in the browser.
Private rooms are unlisted and require the creation password on every new
connection, including joins by invite and relay fallback. Passwords contain
15–128 Unicode code points, at most 512 UTF-8 bytes, without trimming or
normalization. Passwords are never saved in `settings.txt`.

The lobby's invite panel starts masked. Its eye reveals the code for up to ten
seconds; Copy writes it without revealing it. Focus loss, expiry, navigation or
a permission change hides it again. Losing focus or minimizing also replaces
the presented lobby with a neutral frame while updates pause, so an already
revealed code does not remain on screen. Codes have six case-insensitive letters or
digits, displayed in groups of three, and expire ten minutes after issuance.
Looking up or copying a code does not extend its lifetime. After expiry, an
authorized reveal/copy can request a fresh code. Expiry leaves admitted players
connected. The master accepts at most five code lookups per rolling minute per
identity and source IP across connections. Players behind one NAT share the IP
budget and receive retry timing when limited.

**Members can invite** defaults to on. Turning it off rotates the code and
restricts retrieval to the host. Previously shared codes stop resolving, but
recipients can still forward an invitation while it is valid. Code rotation
does not change the private password or remove admitted players. Direct joins
reveal the host's endpoint to the joining peer; relay routing protects it from
that peer. The trusted master still processes routing metadata.

Short codes use the selected master server for remote and player-hosted games.
Without a configured or available master, manual LAN joining retains the longer
pinned invite, such as `HOST_IP:27888#<share-code>`. Replace `HOST_IP` with the
host's reachable LAN IP or name before sharing. Join LAN requires the complete
address, certificate pin and host-identity pin; private rooms also require the
password. Plain addresses and `ws://` room connections are rejected. Invitations
are no longer automatically logged, written to `lan-invite.txt` or saved as a
last join address. Existing user-authored exports are left untouched.

A host-name master is looked up on every Browse or Host: the SRV records must name
that same host (they may point at a CNAME), so DNS chooses only the port and the
certificate is still checked against the typed name. A missing record, a lookup
failure and a record naming another host each show their own message ("No master
server is published at ...", "Could not look up ...", "... points to another host");
there is no fallback port. Recording uploads use the port the connection was
admitted on.

Invite, password, chat, display-name and master-server fields use keyboard text entry.
Enter accepts and Escape cancels. Global display/capture shortcuts stay quiet
while an editor is open. Invite and password fields are masked while typing.

### Time Attack settings

The mod keeps its own settings in `settings.txt` (UTF-8 `key=value` lines) in its storage
folder. Edit them from the **Settings** row of the Time Attack menu; changes save at once.

| Key | Default | Description |
|-----|---------|-------------|
| `retryKey` | `82` (`R`) | Keyboard key that retries the act. The settings page captures a key; the file accepts GLFW key codes or names such as `F6`. |
| `hostPort` | `27888` | Port for player-hosted rooms (manual LAN and master-listed direct rooms), served as a pinned TLS WebSocket. |
| `displayName` | `""` | Multiplayer display name; blank uses the identity prefix. |
| `masterMode` | `default` | Master server for browsing and short invite codes, including player-hosted rooms. `default` follows the running build's master (the Settings row shows, for example, **Build default (multi-dev.openggf.com)**); the host name is never written here, so a profile moved between builds follows the new build. `custom` uses `masterCustom`. `off` disables browsing and listing; manual LAN joining still works. Left/Right on the Settings row cycles the modes. |
| `masterCustom` | `""` | The custom master: a bare host name such as `multi-next.openggf.com`, whose port comes from its `_openggf._tcp` DNS SRV record, or a full `wss://host:port/master` URL (IPv6 literals in brackets). A host name must have at least two labels; IP literals, single-label names and `localhost` need a URL. Plaintext `ws://` is allowed only with a literal loopback IPv4/IPv6 address. Kept while another mode is selected. Editing the row with empty text selects `default`. A pre-release `masterUrl` key is ignored; an old engine `TIME_ATTACK_NET_MASTER_URL` imports as `custom`. |
| `masterTrustInsecure` | `false` | Local development only: trust master-server and recording-upload TLS certificates at literal loopback addresses. It applies only to a `wss://` URL with a literal loopback address, never to a host name, whatever DNS returns. Insecure upload mode rejects remote endpoints before taking custody of a recording; remote masters/uploads require normal certificate validation. |
| `minimap` | `true` | Show the multiplayer minimap progress strip. |
| `chatMode` | `FULL_CHAT` | Requested communication for rooms this player creates: `FULL_CHAT` (typed and quick), `QUICK_CHAT` (quick only), or `OFF`. Public relay hosts may impose a stricter maximum. Personal censorship and chat hiding use the global `multiplayer.*` keys above. |

### Racing server: master verifier settings

These keys belong in the racing server's master YAML (`MasterServerMain
--config`, built from `racing/server`), not the engine's `config.yaml`:

| YAML key | Default | Description |
|----------|---------|-------------|
| `port` | `27900` | Public TLS WebSocket and HTTPS listener for the browser, relay rooms, recordings and verifier API. |
| `chatModeLimit` | `QUICK_CHAT` | Maximum communication in master-hosted relay rooms. `FULL_CHAT` permits typed and quick messages, `QUICK_CHAT` permits quick only, and `"OFF"` disables both. Quote `"OFF"` in YAML. Initial and later owner choices may restrict further. Direct player hosts retain their own policy. |
| `tlsCertPath` / `tlsKeyPath` | required | PEM certificate chain and private key paths. Remote deployments require normal TLS validation. |
| `plaintextForTest` | `false` | Loopback tests only: skip TLS on the public listener. Never set it on a reachable master. |
| `dbPath` | `master-identities.db` | Identity database path; a relative path is beneath the master's `--data` directory. |
| `adminPort` | `27901` | HTTP administration/readiness listener, bound to loopback. Do not publish it from a container. |
| `adminToken` | required | Literal admin bearer token. Prefer `adminTokenFile` for deployment. |
| `adminTokenFile` | unset | Read the admin token from a UTF-8 file instead of `adminToken`. Relative file paths resolve against the YAML directory. |
| `establishedAgeHours` / `establishedCleanRounds` | `48` / `10` | Both requirements apply to ordinary room creation on this master. On a fresh installation, [admit the first host](racing/deploy/README.md#admit-the-first-host) instead of lowering them. A relay round earns at most one clean round every five minutes. In an official room it counts only when at least two admitted players finished that round; in a player's room a solo finish counts. |
| `trustedAgeDays` / `trustedCleanRounds` | `14` / `50` | Both requirements apply to creating and joining verified rooms. Non-positive values for either tier's age or round count restore the corresponding default. |
| `newIdentityCacheSize` | `10000` | Maximum entries in each of the anonymous identity-age cache and the creation-proof reconnect-stamp LRU cache. Stamp eviction requires another creation proof for identities without a durable row. |
| `newIdentityCacheTtlMinutes` | `60` | Anonymous identity-age cache idle TTL and creation-proof reconnect-stamp lifetime from proof completion. Reconnects update stamp recency without extending its expiry. |
| `verifierRegistrationToken` | disabled | Turns worker registration on. A worker needs this shared token **and** an operator enrollment of its own key (see below); the token alone admits nobody. Keep it secret and rotate it if disclosed. Leave both forms unset for the casual relay [launch mode](racing/deploy/README.md#launch-mode); registration then answers 404. |
| `verifierRegistrationTokenFile` | unset | File-backed alternative to `verifierRegistrationToken`, resolved like `adminTokenFile`. |
| `officialRooms` | none | Official rooms: public relay Time Attack rooms the master opens at start-up and runs with no player host. Each entry has `id`, `name`, `game`, `tracks`, `determinismFingerprint`, and optional `maxPlayers` (16), `windowMinutes` (5) and `nextTrack` (`ROTATION` or `VOTE`). Unknown fields, invalid tracks and a fingerprint not shaped like `racing-server fingerprint` output (`0.8.0:afc7`) stop the master. See [official rooms](racing/deploy/README.md#official-rooms). |
| `officialRoomsFile` | unset | The same list in its own YAML file, resolved like `adminTokenFile`. Configure `officialRooms` or `officialRoomsFile`, not both. |
| `maxRecordingBytes` | `65536` | Maximum accepted input-only attempt recording size. |
| `maxRecordingStorageBytes` | `536870912` | Maximum total bytes retained in the content-addressed recording store; new uploads receive HTTP 507 when full. |
| `recordingUploadMinIntervalMillis` | `1000` | Minimum interval between accepted recording uploads from the same player identity. |
| `uploadDeadlineSeconds` | `180` | Casual spot-check upload deadline. |
| `verifiedUploadDeadlineSeconds` | `15` | Verified-room upload deadline. |
| `recordingRetentionDays` | `3` | Recording blob retention before scheduled deletion. |
| `verdictGraceMillis` | `10000` | Extra verified-room result hold after the upload window. |
| `spotCheckTopTimes` | `1` | How many top claims of each official-room round to consider when a matching verifier is available. Rooms that players create are never spot-checked. Non-positive values restore the default. A spot check can trigger an input upload and a moderation item. Shared standings stay unverified. |
| `softBanFailedChecks` | `2` | Undecided failed checks within `softBanWindowDays` that put an identity on hold (a soft ban). One failed check only opens a moderation item, so `1` stops the master; non-positive values restore the default. |
| `softBanWindowDays` | `30` | How far back failed checks count toward `softBanFailedChecks`. Non-positive values restore the default. The hold itself has no expiry. |
| `cheatBanDays` | `0` | Length of the ban a moderator's `confirm` decision applies. A non-positive value means permanent. A failed check never bans by itself. Missing uploads and infrastructure voids carry no ban. |
| `verifierStaleSeconds` | `120` | Worker heartbeat/registration age after which it is unavailable; minimum 120 seconds leaves the 30-second worker heartbeat time to recover from one timed-out request. |
| `verifierLeaseSeconds` | `300` | Job lease duration before requeue. |
| `publicBaseUrl` | `""` | Absolute public HTTPS base for recording requests; blank sends a relative path that clients resolve against their master URL. |

Tokens contain printable non-space ASCII characters and are limited to 16 KiB.
File forms use UTF-8, strip surrounding whitespace, and reject empty, multiline,
malformed or unreadable files. Do not specify both literal and file forms of one
token. YAML token file paths resolve against the YAML directory; the verifier's
CLI token path resolves against its working directory. Secrets are loaded at
startup; recreate services after rotating files.
The authenticated `GET /admin/health` endpoint returns 204 when the master's
listeners are running. `racing-server healthcheck --config master.yaml` checks it
with bounded HTTP timeouts, without exposing the token in its arguments.
The same loopback listener serves aggregate [multiplayer stats](racing/deploy/README.md#multiplayer-stats)
at `GET /admin/stats`. Run `racing-server stats --config master.yaml` on the
master for a summary or add `--json` for the counters. The master keeps up to
seven UTC days in `racing-stats.json` under its `--data` directory.
Operator host admissions use `POST /admin/host-admission/grant` (`fingerprint`,
`approvedBy`, `identityCheck`, `reason`), `POST /admin/host-admission/withdraw`
(`fingerprint`, `withdrawnBy`, `reason`) and `GET /admin/host-admission/list`.
`racing-server host-admission --config master.yaml grant|withdraw|list ...` calls
them the same way; see [admit the first host](racing/deploy/README.md#admit-the-first-host).
Grants and withdrawals are kept in the identity database and `admin-audit.jsonl`.
Verifier enrollments use `POST /admin/verifier-enrollment/enroll` (`fingerprint`,
`enrolledBy`, `operatedBy`, `reason`), `POST /admin/verifier-enrollment/revoke`
(`fingerprint`, `revokedBy`, `reason`) and `GET /admin/verifier-enrollment/list`,
or `racing-server verifier-enrollment --config master.yaml enroll|revoke|list ...`.
Only an enrolled worker key registers, and the worker signs its registration with
that key; its clock must be within five minutes of the master's. Revoking a key
stops its token at once and returns its leased jobs to the queue. The list shows
whether each enrolled worker is registered now and which builds it advertises.
Enrollments and revocations are kept in the identity database and `admin-audit.jsonl`.
A worker reads a stored recording only while it holds the lease on that recording's job.

A failed verification check rejects the time and opens a moderation item with the
identity, room, track, job, recording hash, worker key and time. It does not ban
and keeps the identity's clean rounds. When an identity has `softBanFailedChecks`
undecided items opened within `softBanWindowDays`, it is soft-banned: it is removed
from its rooms, cannot create, join or ready in any room (the refusal reads
"account on hold while a moderator reviews failed verification checks"), and can
still connect and browse. Its clean rounds are held and it earns none. The soft ban
has no expiry and is not the `SANCTIONED` tier; it ends when no item is left open.
Moderators use `GET /admin/moderation/list` (optional `fingerprint` and `worker`
query filters), `POST /admin/moderation/decide` (`item`, `outcome` `clear` or
`confirm`, `by`, `reason`) and `POST /admin/moderation/lift-ban` (`fingerprint`,
`by`, `reason`), or `racing-server moderation --config master.yaml list|decide|lift-ban ...`.
`clear` dismisses an item; clearing the last open one lifts the soft ban and
restores the held clean rounds. `confirm` bans the identity for `cheatBanDays`.
`lift-ban` lifts an identity's active bans, including bans from before moderation,
and recomputes its tier; clean rounds held by a ban return, but bans from before
moderation discarded theirs. Decisions are stamped, never deleted, and every one is
written to `admin-audit.jsonl`.

The verifier CLI takes `--master https://host:27900`, repeated `--rom /path/game.gen`,
`--data /path/worker-identity`, and either `--registration-token-file /path/token`
or the existing `--registration-token TOKEN`. Give every concurrent worker its
own data directory. Continuous workers retry initial registration and subsequent
transport failures. `--shutdown-grace-seconds` (default 30, range 1–300) stops new
polls on shutdown and bounds the wait for an active cycle to finish; allow a longer
container stop timeout. `--once` performs one registration/poll cycle and reports
failure instead of retrying indefinitely. Heartbeats do not renew job leases.
`racing-server verifier --data /path/worker-identity --print-identity` creates the
worker key if needed and prints the fingerprint the master's operator enrolls; it
contacts nothing.
See [Docker deployment](racing/deploy/README.md) for the same configuration with
standalone images or Compose, including TLS, mounts, restart limits and backups.

## Debug

BK2 playback controls are unbound by default and must be rebound in `debug.playback`
before BK2 playback can be controlled from the keyboard.

The allowance and stage/life-loss controls are in Settings → Gameplay and are active only when Rewind is not Off. Existing `liveEnabled: false` preferences remain disabled until changed. The legacy enable gate is retained for launch overrides and tools; a per-game On override uses Per act if the global scope is Off. Unlimited removes the spend limit, not the separate history-storage cap. Stage visits preserve the main-stage balance. Starting a new game always starts a fresh allowance. Forward play and restoring snapshots do not refund spent allowance; reaching the same boundary again does not repeat its refill. Exhaustion immediately stops rewind. A denied press shows the empty meter for one second.

| Key | YAML path | Type | Default | Description |
|-----|-----------|------|---------|-------------|
| `LEVEL_DEBUG_MODE` | `debug.flags.levelDebugMode` | enum | `"rom"` | Use native item placement in Sonic 1, Sonic 2, Knuckles in Sonic 2, Sonic 3 & Knuckles and Sonic CD. Use `"engine"` for the debug movement shortcut. |
| `DEBUG_VIEW_ENABLED` | `debug.flags.debugView` | bool | `false` | Eagerly initialise the debug overlay subsystem. Enables gameplay debug shortcuts and most overlay controls. The visible debug HUD starts hidden until toggled; performance overlay, screenshot and recording controls have their own gates. |
| `EDITOR_ENABLED` | `debug.flags.editor` | bool | `false` | Allow gameplay entry into the experimental level editor with `Shift+Tab`; project authoring is also available from Advanced → Editor projects at the hub. |
| `LIVE_REWIND_ENABLED` | `rewind.liveEnabled` | bool | `true` | Enable held-key rewind during ordinary live level play. Uses gameplay rewind snapshots, records live input while enabled, and presents reverse audio/fade state while held. |
| `REWIND_BUDGET_SCOPE` | `rewind.budgetScope` | enum | `"act"` | Rewind refill scope: `off`, `checkpoint`, `act`, `zone`, `never`. Gameplay shows Off / Per checkpoint / Per act / Per zone / Never. `off` disables rewind; `never` keeps it on and never refills the main allowance after it starts full (bonus/special-stage visits keep their own fresh pools). |
| `REWIND_BUDGET_SECONDS` | `rewind.budgetSeconds` | enum | `"10"` | Shared allowance: `5`, `10`, `15`, `20`, `30`, `60` seconds, or `unlimited`; there is no zero option. Actual game frames rewound consume it, including speed modifiers and coast. |
| `REWIND_REFILL_ON_LIFE_LOSS` | `rewind.refillOnLifeLoss` | bool | `true` | Refill after completed life-loss respawn, never merely entering the death animation. No effect while `budgetScope` is `never`. |
| `REWIND_BONUS_STAGES` | `rewind.bonusStages` | bool | `true` | Enable supported bonus-stage rewind, with an independent fresh allowance each visit. |
| `REWIND_SPECIAL_STAGES` | `rewind.specialStages` | bool | `true` | Enable supported special-stage rewind, with an independent fresh allowance each visit. |
| `LIVE_REWIND_DETERMINISM_AUDIT` | `debug.rewind.determinismAudit` | bool | `false` | Audit live-rewind determinism: re-simulates each completed rewind keyframe segment during live play and logs the first state divergence, pinpointing state that is missing from rewind capture. Disarms after the first divergence because replayed out-of-snapshot state cannot be rolled back. |
| `LIVE_REWIND_TAPE_COAST_ENABLED` | `rewind.tapeCoastEnabled` | bool | `false` | Enable experimental live-rewind coast after releasing the rewind key. Disabled by default, so held rewind remains one step per visual frame. When enabled, reverse audio playback is resampled to match the current rewind speed (>1.0 pitches up, <1.0 plays slow-motion). |
| `LIVE_REWIND_TAPE_COAST_MIN_STEPS` | `rewind.tapeCoastMinSteps` | number | `0.25` | Initial rewind speed (in steps per visual frame) when the rewind key is first pressed. Values below 1.0 produce a slow-motion start: the speed controller's fractional accumulator spreads each physics step across multiple visual frames. Speed then accelerates toward `LIVE_REWIND_TAPE_COAST_MAX_STEPS`. Used only when tape coast is enabled. |
| `LIVE_REWIND_TAPE_COAST_ACCELERATION` | `rewind.tapeCoastAcceleration` | number | `0.25` | Optional tape-coast acceleration in rewind steps per held frame. Used only when tape coast is enabled. |
| `LIVE_REWIND_TAPE_COAST_DECELERATION` | `rewind.tapeCoastDeceleration` | number | `0.5` | Optional tape-coast deceleration in rewind steps per released frame. Used only when tape coast is enabled. |
| `LIVE_REWIND_TAPE_COAST_MAX_STEPS` | `rewind.tapeCoastMaxSteps` | number | `4.0` | Maximum rewind steps per visual frame for optional tape-coast rewind. Values below 1.0 cap the rewind in slow-motion. Used only when tape coast is enabled. |
| `LIVE_REWIND_VHS_EFFECT` | `rewind.vhsEffect` | bool | `true` | Render an authentic VHS picture-search effect (scrolling noise bars, scanline jitter, chroma bleed, tape dropouts, head-switch strip) during live rewind or a controller-owned reverse-playback request. Native live rewind fades out over ~10 frames after release. Applied after the fade pass and before any user display shader. Controller requests work independently of `LIVE_REWIND_ENABLED` and are suppressed by host pause. |
| `LIVE_REWIND_VHS_TEAR_BANDS` | `rewind.vhsTearBands` | bool | `true` | Include the scrolling tear bands in the VHS rewind effect. Set `false` to keep the rest of the effect (scanline jitter, chroma bleed, tape dropouts, head-switch strip, wobble) without the bands. Only meaningful when the VHS effect is enabled. |
| `REWIND_HISTORY_SECONDS` | `rewind.historySeconds` | int | `60` | Seconds of live rewind keyframe and input history to retain. The effective retained window may be up to one keyframe interval longer so replay always has a complete keyframe-to-target input segment. |
| `REWIND_AUDIO_HISTORY_LIMIT_TYPE` | `rewind.audioHistoryLimitType` | string | `"time"` | How the rewind audio PCM history ring is capped. `"time"` caps by `REWIND_AUDIO_HISTORY_SECONDS`; `"size"` caps by `REWIND_AUDIO_HISTORY_SIZE_MB`. Held rewind beyond retained PCM history plays silence. |
| `REWIND_AUDIO_HISTORY_SECONDS` | `rewind.audioHistorySeconds` | int | `60` | Seconds of stereo PCM history kept for held-rewind playback when `REWIND_AUDIO_HISTORY_LIMIT_TYPE` is `"time"`. |
| `REWIND_AUDIO_HISTORY_SIZE_MB` | `rewind.audioHistorySizeMb` | int | `10` | Megabytes of stereo PCM history kept for held-rewind playback when `REWIND_AUDIO_HISTORY_LIMIT_TYPE` is `"size"`. Stereo 16-bit at 48 kHz consumes ~192 KB/s, so 10 MB is roughly 54 s at that sample rate (~57 s at 44.1 kHz). |
| `PLAYBACK_MOVIE_PATH` | `debug.playback.moviePath` | string | `""` | Path to a BizHawk BK2 movie for playback debugging; also inspected by the Playback browser. |
| `PLAYBACK_TOGGLE_KEY` | `debug.playback.toggleKey` | key | `""` / unbound | Toggle playback mode. |
| `PLAYBACK_LOAD_KEY` | `debug.playback.loadKey` | key | `""` / unbound | Load/reload the BK2 movie. |
| `PLAYBACK_PLAY_PAUSE_KEY` | `debug.playback.playPauseKey` | key | `""` / unbound | Toggle playback play/pause. |
| `PLAYBACK_STEP_BACK_KEY` | `debug.playback.stepBackKey` | key | `""` / unbound | Step the BK2 cursor backward by one frame. |
| `PLAYBACK_STEP_FORWARD_KEY` | `debug.playback.stepForwardKey` | key | `""` / unbound | Step the BK2 cursor forward by one frame. |
| `PLAYBACK_JUMP_BACK_KEY` | `debug.playback.jumpBackKey` | key | `""` / unbound | Jump the BK2 cursor backward by a larger interval. |
| `PLAYBACK_JUMP_FORWARD_KEY` | `debug.playback.jumpForwardKey` | key | `""` / unbound | Jump the BK2 cursor forward by a larger interval. |
| `PLAYBACK_FAST_RATE_KEY` | `debug.playback.fastRateKey` | key | `""` / unbound | Cycle playback rate (1x/2x/4x/8x). |
| `PLAYBACK_RESET_TO_START_KEY` | `debug.playback.resetToStartKey` | key | `""` / unbound | Reset the BK2 cursor to `PLAYBACK_START_OFFSET_FRAME`. |
| `PLAYBACK_START_OFFSET_FRAME` | `debug.playback.startOffsetFrame` | int | `0` | Starting frame offset for BK2 playback. |
| `RECORDING_RECORD_KEY` | `debug.recording.recordKey` | key | `F9` | `Shift+F9` starts recording in a level or opens Playback at the hub by default. Press Record alone to stop recording. If Level select uses the same key, stopping takes priority. |
| `TEST_MODE_ENABLED` | `debug.testMode.enabled` | bool | `false` | Open the common Playback browser locked to supported V5 traces and runs in `debug.testMode.catalogDir`, then play the selected trace in the live engine. Back or catalog cancellation/failure releases test mode; successful launch retains it. Dev-only. **When `true`, `DISPLAY_ASPECT` is always forced to `NATIVE_4_3` (320×224) regardless of its configured value** — trace replay and test-mode runs are parity-critical and must always run at 320×224. |
| `TRACE_CATALOG_DIR` | `debug.testMode.catalogDir` | string | `"src/test/resources/traces"` | V5 trace/run directory scanned by the Playback browser, including automatic test mode. Resolved against `user.dir`. |
| `TRACE_SHOW_DESYNC_GHOSTS` | `debug.traceRender.showDesyncGhosts` | bool | `true` | In Trace Test Mode and trace capture, render the desync ghost(s). |
| `TRACE_SHOW_GAME_HUD` | `debug.traceRender.showGameHud` | bool | `true` | Render the game HUD (rings/score/time) during trace replay/capture. |
| `TRACE_SHOW_DEBUG_HUD` | `debug.traceRender.showDebugHud` | bool | `false` | Render the debug HUD during trace replay/capture; individual panels follow the existing `DebugOverlayToggle` states. |
| `DISCORD_RICH_PRESENCE_ENABLED` | `discord.enabled` | bool | `true` | Publish OpenGGF menu and gameplay status through the local Discord desktop client when available. Set this to `false` to opt out. Tests, CI, coding agents, hidden windows and linked Git worktrees skip Discord automatically. For a single launch, set `OPENGGF_DISCORD_PRESENCE=off` or pass `-Dopenggf.discord.presence=off` to Java. |
| `DISCORD_RICH_PRESENCE_SHOW_TIMER` | `discord.showTimer` | bool | `true` | Show the level timer in Discord. Special stages, their results and bonus stages omit the level timer. |
| `DISCORD_RICH_PRESENCE_SHOW_ZONE` | `discord.showZone` | bool | `true` | Show the zone and act, special stage number or bonus stage name in Discord. The special stage number stays visible through results. Turn this off to hide stage details while keeping the game and character or team visible. |

Live rewind stores gameplay checkpoints every 10 ticks and audio checkpoints every
60 ticks. A cold backward step therefore replays at most nine gameplay ticks.
Compared with the previous 60-tick gameplay cadence, this retains roughly six
times as many gameplay snapshots and performs more forward-play capture work.
`rewind.historySeconds` bounds that history; reduce it if memory use matters.
Trace playback retains its configured checkpoint interval.

### Level Editor (experimental)

Open **Advanced → Editor projects** at the master title to create, open or import
levels. The [level editor guide](docs/guide/creating/level-editor.md) shows how, and the
[reference](docs/guide/creating/level-editor-reference.md) has the exact rules for
projects, playtests and exports.

`EDITOR_ENABLED` / `debug.flags.editor` lets `Shift+Tab` open the editor from ordinary
gameplay. It is off by default. Projects opened from the title don't need it.

The editor's keys and controller buttons are fixed. They can't be changed in
`config.yaml` and don't follow the gameplay [Key Bindings](#key-bindings). The ones you
need first:

| Input | Action |
|-------|--------|
| `F1` / Menu | Editor menu, with every command and its key |
| `Tab` / Y or Triangle | Library |
| `O` | Next: terrain, objects, rings |
| `G` | Ground brush |
| `Q` / hold View | Tools wheel |
| `W` | Whole level |
| `F2` / `F3` | Object properties / level settings |
| `Shift+Tab` / `F5` | Playtest from the cursor, and return / playtest from the start |
| `Ctrl+Z` / `Ctrl+Y` or `Ctrl+Shift+Z` | Undo / redo |
| `Ctrl+S` | Save the project |

[Level editor controls](docs/guide/playing/controls.md#experimental-level-editor) lists all
of them. While the editor is open it owns the gamepad, so Genesis mappings, debug and
rewind buttons do nothing.

`F4` switches between the level and the
[Stageplay workspace](docs/guide/creating/stageplay.md), which has its own fixed keys. See
the [Stageplay reference](docs/guide/creating/stageplay-reference.md#in-engine-editor-commands-and-keys).

A separate desktop editor, [OpenGGF-Editor](https://git.openggf.com/OpenGGF/OpenGGF-Editor),
replaces the built-in interface when its jar is on the class path. The engine finds it
through the `EditorWindowChrome` service.

An exported level contains data from the ROM as well as your changes. OpenGGF doesn't
grant redistribution rights to Sega assets. Treat exports as local development material
unless you have permission to distribute every included asset.

---

## Key Bindings

Key bindings accept any of the following formats:

| Format | Example | Notes |
|--------|---------|-------|
| GLFW numeric code | `81` | Traditional format |
| Numeric string | `"81"` | Same as above, as a string |
| Key name | `"Q"` | Human-readable, case-insensitive |
| Named key | `"SPACE"`, `"ENTER"`, `"F9"` | Special keys by name |
| Modifier key | `"LEFT_SHIFT"`, `"RIGHT_CONTROL"` | Modifier keys |
| GLFW prefix | `"GLFW_KEY_Q"` | Full GLFW constant name (prefix stripped) |
| Chord | `"SHIFT+O"`, `"CTRL+SHIFT+O"`, `"META+LEFT_BRACKET"` | Key qualified by modifiers — acted on by the bindings listed under *Modifier support per binding* below |

Invalid key names log a warning and fall back to the default binding for that key.

#### Chord syntax

- **Modifier aliases** (case-insensitive): `CTRL`/`CONTROL`, `SHIFT`,
  `ALT`/`OPTION`, and `META`/`SUPER`/`CMD`/`COMMAND`/`WIN`. Whitespace around
  `+` is tolerated, so `"Shift + O"` and `"shift+o"` are the same value.
- **Canonical order is `CTRL, SHIFT, ALT, META`.** That is the spelling the
  engine writes back when it saves the config, whatever order you typed.
- **Chord-aware matching is exact.** A binding listed as honouring chords below
  fires only when its declared modifiers are
  held *and* the others are released, so a plain `"O"` does not fire while any
  modifier is down.
- **Binding the plus key:** `+` is the separator, so write `EQUAL` (or `KP_ADD`
  for the numpad). A value of only separators (`"+"`, `"++"`) names no key, so
  it is an unresolvable value under the next bullet and falls back to the
  binding's registered default — it does **not** unbind. `capture.toggleKey:
  "+"` leaves recording live on `SHIFT+O`. Only `""` unbinds.
- **Unresolvable values.** A **non-empty** value that resolves to no key —
  `"NOT_A_KEY"`, `"CTRL+"`, an unknown modifier — logs a warning and falls back
  to that binding's registered default. An **explicitly empty** value (`""`) is
  unbound outright: no default is substituted. That asymmetry is how a shortcut
  is deliberately switched off.
- **`O` is reserved for `capture.toggleKey`.** The migration that carries
  existing installs onto the `SHIFT+O` default matches on the value rather than
  on a schema version, so it re-runs on every launch and rewrites every value
  that resolves to an unmodified `O` — `O`, `GLFW_KEY_O`, `KEY_O`, `79` and the
  quoted `"79"` — back to `SHIFT+O`. Binding *this one action* to a bare `O` is
  not possible; pick another key.

#### Modifier support per binding

Modifiers parse everywhere, but only some bindings act on them. There are three
states, and the third is invisible from the config file:

| State | Meaning | Bindings |
|-------|---------|----------|
| Chord honoured | Read as a chord and matched exactly | `CAPTURE_TOGGLE_KEY`, `SUPER_SONIC_DEBUG_KEY`, `GIVE_EMERALDS_KEY`, `HYPER_FORM_DEBUG_KEY`, `GIVE_SUPER_EMERALDS_KEY`, `AUDIO_FM_CORE_TOGGLE_KEY` |
| Modifiers ignored | Read as a bare key code; a chord resolves to its key and the modifiers are dropped, so `"CTRL+P"` fires on plain `P` | every binding not named in the other two rows |
| Chord permanently dead | Read through a "no modifier held" check, so the modifier you must hold to type the chord is exactly what blocks the shortcut. The modifiers are still dropped, so `debug.playback.toggleKey: "CTRL+P"` binds plain `P`: the chord as written never fires, and an unmodified `P` does | the nine `PLAYBACK_*` keys; `SPECIAL_STAGE_KEY`, `SPECIAL_STAGE_COMPLETE_KEY`, `SPECIAL_STAGE_FAIL_KEY`, `SPECIAL_STAGE_SPRITE_DEBUG_KEY` (except on `F12`, below), `SPECIAL_STAGE_PLANE_DEBUG_KEY`, `NEXT_ACT`, `NEXT_ZONE`, `DEBUG_LAST_CHECKPOINT_KEY`, `LEVEL_SELECT_KEY`, `CROSS_GAME_S1_DATA_SELECT_IMAGE_COORD_LOG_KEY` |

`UP`/`DOWN`/`LEFT`/`RIGHT` and `DEBUG_MODE_KEY` are in **two** states at once.
Modifiers are ignored for `UP`/`DOWN`/`LEFT`/`RIGHT` on the gameplay path, and
the chord is dead on the special-stage sprite-debug path, which reads them
through the same unmodified-debug-key check. `DEBUG_MODE_KEY`'s chord is dead in
`GameLoop` (both reads go through that check), but `SpriteManager`'s debug-mode
toggle and the live-rewind input recorder read it with a plain key-pressed
check, so `debug.keys.debugMode: "CTRL+D"` still toggles sprite debug mode on a
plain `D` with the Ctrl neither required nor checked.

Some shortcuts are hardcoded and consume a keystroke whatever a binding says:
Shift/Ctrl/Alt+`B` (bonus-stage debug, exactly one modifier), Shift+`Tab`, left
Ctrl+`P` (copy performance stats — debug-only, see below), the editor's
`Tab`-without-Shift and Ctrl+`Z`/`S`/`Y`, and the display shader picker's confirm
key. The sixteen debug-overlay toggles
(`F1`-`F8`, `F10`-`F12`, `K`, `` ` ``, `=`, `P`, `O`) are hardcoded too. They fire
on their bare key with any modifier held — a modifier is usually held for an
unrelated reason, and player two's jump defaults to right Shift — but stand aside
for the frame a chord bound to the *same* key is satisfied, which is what stops
the `SHIFT+O` capture default toggling the object-debug overlay. The exception is
`F12`: on its own it takes a screenshot, so the art viewer needs left Shift+`F12`,
and so does the Special Stage sprite viewer while it's bound to `F12`.
Binding
`capture.toggleKey` to one of these keys with no modifier makes both fire on the
same keystroke.

A toggle only stands aside for an action that can actually run, so `P` gives way
to the stats copy only while `DEBUG_VIEW_ENABLED` is on. With debug shortcuts
off — the shipped default — Ctrl+`P` toggles the performance overlay and copies
nothing, so no install has a keystroke that silently overwrites the OS clipboard.
The stats copy also needs the **left** Ctrl specifically: `CTRL` in a configured
chord means either Ctrl, but right Ctrl is player two's default Start, so
matching either would let player two's Start turn player one's `P` into a
clipboard write. `RECORDING_RECORD_KEY` is a
configurable binding whose Shift is still hardcoded at its call sites (the
runtime recording controls and the master title screen), so its modifier cannot
be moved into the value yet.

**Under playback:** live rewind records and reproduces real Shift, Ctrl, Alt and
Super states, so a chord behaves the same on replay as it did live. BK2 movies
carry no modifier column at all, so all four read as released under BK2
playback and any chord requiring a modifier does not fire there.

The tables below list each key's name, default code, and the human-readable key name for the default.

### Gameplay Controls

Both players have six action buttons. Only A has a default key, `SPACE` for
Player 1 and `RIGHT_SHIFT` for Player 2. A, B and C all jump in platforming
gameplay. The original games ignore X, Y and Z. Mods can read all six. In
Heroes mode, Player 1 can also use X and Z to switch team members.

Gamepads use GLFW's standard position-based gamepad layout. D-pad and left
stick feed digital movement; the west face button maps to Mega Drive A, south
maps to Mega Drive B, and east maps to Mega Drive C. On an Xbox controller
that is X/A/B respectively; on a PlayStation controller that is
Square/Cross/Circle respectively. The left trigger maps to X, pressing the
right stick maps to Y and the right trigger maps to Z on either player's pad.

On Android, open [Settings → Touch controls](android/README.md#choose-a-side-for-each-control)
to choose the side of the movement pad, Jump, Pause and Rewind independently.
By default the pad and Rewind are on the left, and Jump and Pause are on the
right. The six-button layout in mod scenes, modded levels and Heroes mode
uses the Jump side for the action buttons. **Swap sides** mirrors the layout.
Android saves these choices, control
size, opacity and vibration in the app's device preferences.

| Key | YAML path | Default | Key Name | Description |
|-----|-----------|---------|----------|-------------|
| `UP` | `input.player1.up` | `265` | ↑ Arrow | Look up / enter tubes. |
| `DOWN` | `input.player1.down` | `264` | ↓ Arrow | Crouch / roll / spindash charge. |
| `LEFT` | `input.player1.left` | `263` | ← Arrow | Move left. |
| `RIGHT` | `input.player1.right` | `262` | → Arrow | Move right. |
| `P1_A` | `input.player1.a` | `32` | Space | Player 1 action button A / jump. |
| `P1_B` | `input.player1.b` | `-1` | unbound | Player 1 action button B. |
| `P1_C` | `input.player1.c` | `-1` | unbound | Player 1 action button C. |
| `P1_X` | `input.player1.x` | `-1` | unbound | Player 1 action button X. |
| `P1_Y` | `input.player1.y` | `-1` | unbound | Player 1 action button Y. |
| `P1_Z` | `input.player1.z` | `-1` | unbound | Player 1 action button Z. |
| `START` | `input.player1.start` | `257` | Enter | Player 1 Start. During live gameplay, keyboard and gamepad Start toggle the same visible pause as `PAUSE_KEY`, including audio. In Sonic CD, Start finishes the special-stage results tally and exits the sound-test stage or a special-stage demo. Menus retain Start semantics. Recorded input retains ROM-native pause for replay accuracy. |
| `P2_UP` | `input.player2.up` | `73` | I | Player 2 look up. |
| `P2_DOWN` | `input.player2.down` | `75` | K | Player 2 crouch / roll. |
| `P2_LEFT` | `input.player2.left` | `74` | J | Player 2 move left. |
| `P2_RIGHT` | `input.player2.right` | `76` | L | Player 2 move right. |
| `P2_A` | `input.player2.a` | `344` | Right Shift | Player 2 action button A / jump. In S2 this feeds the configured sidekick/manual-input path; it does not enable native two-player/competition gameplay. |
| `P2_B` | `input.player2.b` | `-1` | unbound | Player 2 action button B. |
| `P2_C` | `input.player2.c` | `-1` | unbound | Player 2 action button C. |
| `P2_X` | `input.player2.x` | `-1` | unbound | Player 2 action button X. |
| `P2_Y` | `input.player2.y` | `-1` | unbound | Player 2 action button Y. |
| `P2_Z` | `input.player2.z` | `-1` | unbound | Player 2 action button Z. |
| `P2_START` | `input.player2.start` | `259` | Backspace | Player 2 Start. |
| `CONTROLLER_ENABLED` | `input.controller.enabled` | `true` | true | Enable physical gamepad input. Android touch controls remain available when disabled. |
| `CONTROLLER_DEADZONE` | `input.controller.deadzone` | `0.35` | 0.35 | Left-stick digital direction deadzone. |
| `CONTROLLER_PLAYER1` | `input.controller.player1` | `"auto"` | auto | Physical controller assignment for Player 1 (`auto` or `none`). The on-screen pad always controls Player 1. On Android, set this to `none` to keep touch as Player 1 and use a controller as Player 2; with `auto` a controller takes over from touch. |
| `CONTROLLER_PLAYER2` | `input.controller.player2` | `"auto"` | auto | Controller assignment for Player 2 (`auto` or `none`). |

On the games shelf, View (Back, Share or Select) on the primary pad opens
Game Setup and saves and closes it, like Tab. In play, hold View alone for
one second on any pad to return to the shelf, even during fast-forward.
Pressing another button, pulling a trigger or moving either stick past halfway
on the same pad cancels the hold until View is released. Release View
before pressing it to open Game Setup. In a special stage, a tap of View
changes how it is drawn, like `SPECIAL_STAGE_DISPLAY_TOGGLE_KEY`. These
shortcuts are fixed.

| `PAUSE_KEY` | `input.pause` | `257` | Enter | Pause / unpause the game (`userPaused`): shows the top-right `PAUSE` plate and halts audio. Live Player 1 Start can also toggle this pause. In campaign levels with the cartridge slow-motion cheat unlocked, both bindings enter the cartridge pause loop, where A exits to title, held B plays every other frame, C advances one frame, and Start resumes. |
| `FRAME_STEP_KEY` | `debug.keys.frameStep` | `81` | Q | Advance one frame while paused. The gamepad right bumper (RB/R1) on the primary connected pad also steps a frame, unconditionally (not remappable). |
| `RECORDING_RECORD_KEY` | `debug.recording.recordKey` | `298` | F9 | `Shift+F9` starts recording or opens Playback by default. Press Record alone to stop recording. |
| `TRACE_REWIND_KEY` | `debug.traceRewind.key` | `82` | R | Hold during visual Trace Test Mode replay to rewind deterministic engine state in real time, including reverse audio presentation and restored fade snapshots. |
| `LIVE_REWIND_KEY` | `rewind.liveKey` | `82` | R | Hold during live level play to rewind deterministic gameplay state when `LIVE_REWIND_ENABLED` is true, including reverse audio presentation and restored fade snapshots. The gamepad left bumper (L1/LB) on the primary connected pad also holds rewind, unconditionally (not remappable). |
| `LIVE_REWIND_HALF_SPEED_KEY` | `rewind.liveHalfSpeedKey` | `341` | Left Ctrl | Modifier held together with the rewind key for half-speed rewind (one engine step every other frame; reverse audio plays slow-motion). The mirrored left/right variant of a modifier key also counts. Holding both speed modifiers cancels back to normal speed. |
| `LIVE_REWIND_DOUBLE_SPEED_KEY` | `rewind.liveDoubleSpeedKey` | `340` | Left Shift | Modifier held together with the rewind key for double-speed rewind (two engine steps per frame; reverse audio pitches up, and the VHS effect shows a third tear band). The mirrored left/right variant of a modifier key also counts. |
| `HEROES_SWITCH_BACK_KEY` | `characters.heroesSwitchBackKey` | `65` | A | With `HEROES_MODE` on and a sidekick team present, hand control to the previous team member. Player 1 X (LT/L2 on a gamepad) also switches back. |
| `HEROES_SWITCH_FORWARD_KEY` | `characters.heroesSwitchForwardKey` | `83` | S | With `HEROES_MODE` on and a sidekick team present, hand control to the next team member. Player 1 Z (RT/R2 on a gamepad) also switches forward. |

Controlled mods can consume the configured `LIVE_REWIND_KEY` shortcut and primary
L1/LB bumper independently of `LIVE_REWIND_ENABLED`. Putt Putt Paradise uses them
for whole-shot undo with its own setup allowances: rewinds per hole
`off / 3 / 5 / *`, rewinds per turn `1 / 3 / *` (`*` is unlimited). Defaults are
three per golfer/hole and one per turn. Unbinding the keyboard shortcut keeps
the bumper available to controlled mods. Start → Rewind Shot provides an
A-operated alternative during WATCH, including for Genesis movie replay. Settled
shots pass the turn automatically; completed turns cannot be rewound. Live shortcut input
is suppressed while a movie owns the controller rows.

### Post Two Ambush example

The [Post Two Ambush example](examples/hardened-s3k/README.md) launches from an
isolated configuration with solo Sonic, donor off, native 320px, `P` for host
pause and Backspace for the ambush Start menu. Its module requires an explicit
no-save session and rejects stock save-slot attachment before replacing the old
session. These are example launch constraints, not new global YAML settings.
Before physical Post Two contact its menu offers a full fresh attempt; afterward
it offers native checkpoint retry. The ambush menu holds the world while ROM
music/menu cues continue; host pause retains the engine's silent presentation.

### Debug Navigation

| Key | YAML path | Default | Key Name | Description |
|-----|-----------|---------|----------|-------------|
| `NEXT_ACT` | `debug.keys.nextAct` | `266` | PAGE_UP | Skip to the next act within the current zone. |
| `NEXT_ZONE` | `debug.keys.nextZone` | `267` | PAGE_DOWN | Skip to the first act of the next zone. |
| `DEBUG_MODE_KEY` | `debug.keys.debugMode` | `68` | D | Toggle free movement. Enable `DEBUG_VIEW_ENABLED` and select `"engine"` for `debug.flags.levelDebugMode` in games with native placement. The primary pad’s north button (Y/Triangle) has the same requirements and cannot be remapped. |
| `DEBUG_LAST_CHECKPOINT_KEY` | `debug.keys.lastCheckpoint` | `67` | C | Reload at the furthest-right checkpoint, initializing destination events without losing a life. |
| `LEVEL_SELECT_KEY` | `debug.keys.levelSelect` | `298` | F9 | Open the level select screen at runtime. |
| `TEST` | `debug.keys.test` | `84` | T | Generic test button used during development. |
| `AUDIO_FM_CORE_TOGGLE_KEY` | `debug.keys.fmCoreToggle` | `""` | *(unbound)* | Optional debug shortcut to flip `audio.fmCore` between `"fast"` and `"accurate"` live without restarting or overwriting `config.yaml` (requires `DEBUG_VIEW_ENABLED`; honours configured modifiers; suppressed in protected sessions). |

### Super Sonic / Emerald Debug

| Key | YAML path | Default | Key Name | Description |
|-----|-----------|---------|----------|-------------|
| `SUPER_SONIC_DEBUG_KEY` | `debug.keys.superSonic` | `85` | U | Toggle Super Sonic transformation (requires `DEBUG_VIEW_ENABLED` and all emeralds). |
| `GIVE_EMERALDS_KEY` | `debug.keys.giveEmeralds` | `69` | E | Instantly award all Chaos Emeralds, or all Time Stones in Sonic CD outside its Time Attack (debug shortcut). |
| `HYPER_FORM_DEBUG_KEY` | `debug.keys.hyperForm` | `SHIFT+U` | Shift+U | Toggle the highest S3K form unlocked by Super Emeralds: Hyper Sonic, Super Tails, or Hyper Knuckles. |
| `GIVE_SUPER_EMERALDS_KEY` | `debug.keys.giveSuperEmeralds` | `SHIFT+E` | Shift+E | Instantly award all Super Emeralds (debug shortcut). |

### Special Stage Debug

These shortcuts require debug tools. Tab enters or exits a Special Stage; the
other shortcuts apply while one is running. Sprite and plane diagnostics are
provided by Sonic 2 only. See the [controls reference](docs/guide/playing/controls.md#special-stage-debug)
for the game-specific tools.

| Key | YAML path | Default | Key Name | Description |
|-----|-----------|---------|----------|-------------|
| `SPECIAL_STAGE_KEY` | `debug.keys.specialStage` | `258` | Tab | Enter / exit Special Stage mode (debug). |
| `SPECIAL_STAGE_COMPLETE_KEY` | `debug.keys.specialStageComplete` | `269` | End | Complete the current Special Stage and award the emerald. |
| `SPECIAL_STAGE_FAIL_KEY` | `debug.keys.specialStageFail` | `261` | Delete | Fail the current Special Stage without awarding the emerald. |
| `SPECIAL_STAGE_SPRITE_DEBUG_KEY` | `debug.keys.specialStageSpriteDebug` | `301` | F12 | Toggle the Special Stage sprite debug viewer. While this is F12, hold left Shift too, because F12 on its own takes a screenshot. |
| `SPECIAL_STAGE_PLANE_DEBUG_KEY` | `debug.keys.specialStagePlaneDebug` | `292` | F3 | Cycle Special Stage plane visibility debug modes. |

---

## Sonic3K Chaos Mode example

The [Chaos Mode mod](examples/sonic3k-chaos-mode/README.md) stores its own settings
through owner-local mod storage, separately from `config.yaml`. Its title and pause
menus provide Available/Selected effect lists and apply settings only after a
successful save. The interval is 1–120 seconds (default 30; the menu steps 1, 2,
3, 5, then every 5 seconds); effect duration is 0.25–3× in quarter steps (default
1×); MAX ACTIVE allows 1–5 effects at once (default 2). Individual effects retain their own bounded
base duration. Five optional sidegames and five demanding context effects start
unselected; an empty selected pool is valid.

The versioned `settings.txt` and `settings-backup.txt` contain `interval`,
`durationQuarters`, `maxActive` (optional; a file without it loads with 2), stable
selected effect IDs, `enabled` and `seed`. A seed of zero
picks a fresh seed for each run; a nonzero seed starts every run from the same random
state. Unrecoverable corrupt or incompatible
preferences remain preserved until explicit Reset defaults; a valid backup can be
recovered automatically. Gameplay rewind
restores the admitted scheduler and effects, while saved player preferences remain
the latest successful publication. The development launcher uses
`target/sonic3k-chaos-mode/player-settings`, or an explicit `--save-root`.

## Three Openings prototype tool

The standalone JVM [Three Openings host](examples/three-openings/README.md)
takes ROM paths with `--s1`, `--s2` and `--s3k`. Optional `--program` and
`--capture-dir` select a held-input program and evidence directory. The host
has its own pause, restart and sound-focus commands. Each worker runs at
320×224, NTSC60 with REALISTIC loading, the usual intros, a fixed roster and
no donor. It keeps these settings in memory and leaves your bindings alone.

## Desktop updates

Change **Extras → OpenGGF updates → When OpenGGF starts** in a desktop
release. The choice belongs to that copy of OpenGGF. The game writes
`.openggf-updates/mode` beside the executable, the macOS app or the universal
JAR. Copying `config.yaml` to another computer leaves this choice behind.

| Mode | On launch |
| --- | --- |
| `ASK` (default) | Check GitHub and ask before downloading. |
| `AUTOMATIC` | Also download updates for the same release line. Ask before changing lines, e.g. from 0.9 to 0.10. |
| `MANUAL` | Contact GitHub for updates only when you choose **Check now**. |

The check requests the public release list. It sends no ROM list, settings or
save data. The game applies a verified, ready update on normal exit. See
[updating and recovery](docs/guide/playing/getting-started.md#update-openggf).
Development builds and Android skip the desktop updater.

## Install location and bundled mods

These JVM system properties (`-D<name>=<value>` on the `java` command line) are not
stored in `config.yaml`.

| Property | Default | Purpose |
| --- | --- | --- |
| `openggf.installDir` | Directory holding the engine jar or native executable (for an exploded class directory such as `target/classes`, its parent) | Application install directory whose `bundled/` folder supplies the jars of mods bundled with this build. The working directory is never used for this. Set it only when the engine jar was moved away from its `bundled/` folder. |
| `openggf.modPairAddress` | `127.0.0.1` | [Isolated mod sessions](docs/modding/isolated-sessions.md#pair-a-second-controller) only, a developer build. Local bind address for controller pairing. For LAN use, set the host's own private IPv4 address in dotted decimal. The player listens only after you choose to host. |

### Optional mod catalogue

On a standard desktop build, **Mods → Discover → Online mods** opens the
[signed data catalogue](docs/modding/formats/catalogue.md) from WebZone.
The [desktop defaults](src/main/resources/META-INF/openggf/webzone-catalogue.properties)
pair the service URL with its Ed25519 public key. Builds with a separate
official feed show [one list in Discover](docs/modding/installing-mods.md#discover-a-data-pack).
That list checks the configured feeds on the first visit.

To turn off the data catalogue, start with `-Dopenggf.catalogue.url=`.
To replace WebZone, supply one source and its independently obtained key.
Setting any property below replaces the whole pair. An incomplete or invalid
override disables the data catalogue. These settings leave a separate official feed alone.

| Property | Value |
| --- | --- |
| `openggf.catalogue.url` | HTTPS directory containing `catalogue.json` and `catalogue.sig`. No credentials, query, fragment or redirects. |
| `openggf.catalogue.directory` | Local directory for an offline rehearsal. Mutually exclusive with the URL. |
| `openggf.catalogue.key` | Base64 Ed25519 public key in X.509 SubjectPublicKeyInfo DER. |

Starting OpenGGF and browsing bundled mods work offline. Choosing **Online
mods** requests metadata. Screenshots and packages load only on request. The preview
limit defaults to 128 MiB. Change it or clear downloaded previews in
**Online mods → Storage**. The cache, receipts, withdrawal history and installed
versions live in `mods/.catalogue/`. Keep the same source and key for that
profile. [Android builds](android/README.md#build-with-a-data-pack-catalogue)
pin the URL and key at build time.

### OpenGGF's own mods

The [marketplace settings](src/main/resources/META-INF/openggf/marketplace.properties) pin
the address and public keys for our own signed mods. Desktop and Android builds read
the same file. While its values are empty the marketplace is off and Discover shows only
the data catalogue.

`-Dopenggf.marketplace.url=` turns the marketplace off in any build. The other properties below only work
in a rehearsal build, made with `mvn -Dopenggf.marketTest=true package`. Its version ends in
`-market-test`. Setting any of them there replaces all the built-in settings. Every other build
ignores them.

Android rehearsals use the Gradle properties `openggfMarketplaceUrl`, `openggfMarketplaceListKeys`,
`openggfMarketplaceCodeKeys` and `openggfMarketplaceRedirectHosts` with an `openggfVersionName`
which ends in `-market-test`. Without that name the build stops. With it the app is
`com.openggf.android.markettest`, installs beside the real one, is signed with the debug key, and the
build stops if it is given a release keystore.

| Property | Value |
| --- | --- |
| `openggf.marketplace.url` | HTTPS directory containing the signed list. |
| `openggf.marketplace.directory` | Local directory for a rehearsal. Mutually exclusive with the URL. |
| `openggf.marketplace.listKeys` | Comma-separated Base64 Ed25519 public keys. Any of them may sign the list and withdrawals. |
| `openggf.marketplace.codeKeys` | Comma-separated public keys. Only these can introduce code. |
| `openggf.marketplace.redirectHosts` | Comma-separated hosts which package downloads may be redirected to. |

### Build properties for bundled mods

These Maven properties (`mvn ... -D<name>=<value>`) shape a build's bundled mods. They are
read at packaging time, not at run time.

| Property | Default | Purpose |
| --- | --- | --- |
| `openggf.multiplayer.channel` | `develop` | Selects the build's default Time Attack master from `racing/deploy/master-channels.properties` (`master` → `multi.openggf.com`, `develop` → `multi-dev.openggf.com`, `next` → `multi-next.openggf.com`). It is written into each bundled mod as `network-defaults.properties` before the mod is validated and hashed. CI passes the branch (pull requests pass their base branch); release builds pass `master`. Local builds of any branch default to develop's master unless the channel is passed. An unknown channel fails the build. |
| `openggf.multiplayer.defaultMaster` | empty | Replaces the channel's host for a private build: a bare host name or a `wss://` URL, checked with the engine's master-address parser (no network I/O). Invalid text fails the build. |

Bundled mods are listed, with their exact SHA-256, in a manifest inside the engine
artifact; only jars matching it are trusted by default (see
[trust](docs/modding/concepts/trust.md#first-party-bundled-mods-a-deliberate-narrowing)).
The universal jar embeds them and extracts them to `bundled-mod-cache/` under the save
root (`saves/` unless `openggf.saveRoot` is set). The cache is re-verified on every
normal start, pruned of earlier builds' jars, and safe to delete. Native packages carry
the same bundled mods in `bundled/` beside the executable. Code mods use the same
trust, validation and fault handling as the JVM. A player's enable/disable choice is stored in `mods/modstate.json`
like any other mod's.

---

## Crash page

An engine fault in the game window opens the crash page instead of closing
OpenGGF, and saves its report under `crash-reports/` in the working directory
(see [Troubleshooting](docs/guide/playing/troubleshooting.md#the-crash-page-appears)).
The JVM property `-Dopenggf.crash.rethrow=true` lets engine faults end the
process as before, for debugging with an attached IDE. It defaults to false and is
separate from `config.yaml`. Tests and headless tools always rethrow.

---

## Strip rendering diagnostics

For a comparison with the original Sonic 2 halfpipe renderer, set
`-Dopenggf.gl.disableStripGrid=true` before creating the stage. The default
is `false`. This JVM switch leaves the normal simulation and audio settings
unchanged and does not write to `config.yaml`.

## Runtime queue diagnostics

The JVM property `-Dopenggf.debug.kosm=true` adds S3K KosM submission messages
at `java.util.logging` INFO level; the logger and its handlers must admit INFO.
It defaults to false and is separate from `config.yaml`. FIFO overflow exceptions
always include pending archive descriptors, direct children and readiness. With
the property enabled they also include local submission timestamps and caller
stacks, which are collected only then because each costs a stack walk. These host
diagnostic receipts are not rewound and never select queue service or readiness.

## Test-only system properties

JVM properties are supplied as `-D<name>=<value>`, separately from `config.yaml`.
The historical `oggf.trace.hydrate` switch no longer has an implementation in the
committed replay path. Leave it unset: `TestTraceHydrateSwitchDefault` rejects it
in test runs. Trace rows remain comparison-only; recorder version metadata does
not enable gameplay hydration. See the [trace replay guide](docs/guide/contributing/trace-replay.md)
for the current replay workflow.

---

## Example `config.yaml`

A user file contains overrides, not a second copy of every default. For example:

```yaml
configFormat: 2
display:
  aspect: "WIDE_16_9"
rewind:
  liveEnabled: true
launch:
  s1:
    rewind: "off"
    debugTools: "on"
```

Omit an override to follow the built-in default. Launch-profile `rewind` and
`debugTools` accept `"global"`, `"on"` or `"off"`; `"global"` is their default.
The [bundled template](src/main/resources/config.yaml), also written to
`config.yaml.example` on startup, is the maintained reference for the full example.

## Settings for enabled mods

**Settings → Mods** appears for enabled mods with a valid settings page.
Changes are stored under `mods/<mod-id>/` in the active save folder,
separately from `config.yaml`. The menu reads one declaration per mod.

- [Hello Scene](examples/hello-scene/README.md) uses
  [`META-INF/openggf-settings.yaml`](docs/modding/settings.md) for switches,
  choices and sliders. It reads `settings.txt` when the scene opens. The menu
  offers a repair for unreadable values and preserves the file until you save.
- [Sitar Hero](examples/sitar-hero/README.md#controls) uses
  [`META-INF/openggf-settings.json`](docs/modding/guides/mod-scenes.md#add-a-page-to-settings)
  for grouped controls and two players' bindings. Reset affects the open
  group. An unreadable file stays untouched.

If a mod declares both, the menu hides its page and reports
`MOD_SETTINGS_CONFLICT`. Other mods keep their own settings.

## Prepared mutator settings

The JVM [Mutator Lab](examples/example-mutators/README.md) keeps requested choices
in `<openggf.saveRoot>/mutators/mutator-preferences-s2.json` (`saves/` by default).
The developer builder uses its own `target/example-mutators/player-settings` root.
In live gameplay, press Pause or Start, then press and hold the bound Player 1
Up control for about half a second to open the catalogue. The pause plate shows
the binding and the hold progress when mutators are available.
These preferences are independent of historical rewind state. Resume admits LIVE
edits; qualifying full rebuilds admit LOAD; a new game session admits LAUNCH.
The current playable examples only expose LIVE edits. Unsupported or unsafe
preference I/O reports a visible error and retains the in-memory draft.
The common title owns Back: Escape backs out of help/options and, from the title,
saves before Return to the game hub. Failed saves keep that title and error;
accepted exits hold menu input throughout the fade. Gameplay configuration also
keeps Start, Resume, Restart and Return behind their persistence boundary.


### Game support notices

Starting a stock game whose OpenGGF support is unfinished first shows a **Please
note** dialog naming its stage (currently Sonic 3 & Knuckles, alpha) and asking
players to report bugs on Discord (`openggf.com/discord`) or GitHub
(`openggf.com/report-issue`); selecting either link opens it in the default
browser, and the address stays on screen if no browser opens. Back returns to the hub without
starting; **Continue** starts the game. **Don't show again** hides that game's
notice for its current stage; the choice is stored in `hub.dismissedNotices`
as comma-separated `game:stage` tokens (for example `s3k:alpha`). Clear the value
to see hidden notices again. A game that moves to another stage shows its new
notice once. Developers gate or release a game in
`GameSupportNotices.DEFAULT_STAGES`.

### Hub history and game discovery

The launcher remembers pinned mod IDs in `hub.keptModGames` and recent
ones in `hub.recentModGames`. Both are comma-separated lists. Only enabled
mods with a playable card appear. Pinning a card keeps it on the shelf.

The hub remembers the last focused game, falling back to Sonic 2 if that entry is
no longer available. History is persisted under `hub.lastGame` and is maintained
by the launcher rather than exposed as an ordinary Settings row. Use the
paused-game card to resume an exact live session. The former `hub.continueS1*`,
`hub.continueS2*` and `hub.continueS3k*` values are retained for configuration
compatibility but are ignored; the hub no longer records or restarts reached acts.

### Setup guide

The first time an eligible build reaches the hub, the **setup guide** opens once:
it opens on **Select Language**, adds games (Sonic 1, Sonic 2, Sonic 3 & Knuckles
and Sonic CD), asks **How do you want to play?** and offers **Play**. It is eligible while `hub.setupGuide` is
blank, never in test mode, and never twice in one run, however often the hub is
rebuilt. **Extras › Setup guide** opens it at any time; Extras is then always shown.

- **Language** is the same list as Settings and the legal screen, with
  Automatic first and the saved `ui.language` preselected. Choosing one saves
  `ui.language` and switches the guide and hub at once; Back skips, as on any
  first page.
- **Games** are found by content, as with Add your games. A scan or a chosen file
  only adds games that do not already work; a different file for a working game
  asks **Keep current file** (default) or **Use the new file**. The ROM folder
  (`roms.directory`) is set only while no game works. A Sonic CD disc (the USA
  release's `.cue` with its 35 track files, or a lossless `.chd`) is written to
  `roms.soniccd` when added. It shows **Found**, not Ready: discovery reads only its
  header and layout, and the whole disc is checked when the game starts. Problem
  discs show their kind (Incomplete, Wrong release, Can't be read) with the exact
  diagnostic and a fix; the other games never need Sonic CD.
- **Play styles** write only these all-games keys, and only values that differ:
  **Stock** `display.aspect: NATIVE_4_3`, `rewind.budgetScope: off`,
  `display.interpolation: false`, `display.spriteScanlineLimit: true`,
  `audio.fmCore: accurate`, `gameplay.loadTimeSimulation: PROFILED`;
  **Performance (Fast FM)** on Android sets `display.aspect` to `NATIVE_4_3`,
  `audio.fmCore` to `fast`, `rewind.budgetScope` to `off`, `display.interpolation`
  to `false`, and both `display.fps` and `display.pacing` to `AUTO`.
  **Balanced** (recommended) uses `display.aspect: WIDE_16_9` and
  `display.widescreenDrawMode: NATIVE` on desktop. **Enhanced** adds
  `display.interpolation: true` and rewind on (the default `act` scope only when
  rewind was off). **Just here for multiplayer** writes nothing and opens **Play
  together** (Extras › Time Attack, or Sonic 2 for its own 2 PLAYER mode).
  Native widescreen is verified frame for frame against 4:3 for Sonic 1, 2 and
  3 & Knuckles only, and the guide says so for Sonic CD. Per-game Game Setup
  values (`launch.*`) are never changed.
- **Android aspect ratio** follows Balanced or Enhanced. The guide highlights
  the preset that covers the most pixels with the current `display.scaling`
  setting. A fixed preset wins a tie with Fill the screen. The guide saves
  your chosen preset in `display.aspect` when you finish.
  A wide choice sets `display.widescreenDrawMode: NATIVE`. Native 4:3 leaves
  the widescreen mode alone. A new Android installation starts with 16:9,
  Native widescreen and Fit scaling if you skip the guide.
- **Upgrades** (a `config.yaml` that existed before the run) and visits from
  Extras add **Keep my settings**, first and recommended; any other style lists
  its before ▸ after changes and applies only after **Apply changes**.
- **Finishing** writes the chosen style and `hub.setupGuide: done` in one save.
  **Skip for now** writes `hub.setupGuide: skipped`. Closing the window mid-guide
  saves only games already added, so the guide opens again next time. Clear
  `hub.setupGuide` to see it at the next start. Design and evidence:
  [first-run setup guide](docs/architecture/designs/2026-11-27-first-run-setup-guide.md).

| Key | YAML path | Type | Default | Description |
|-----|-----------|------|---------|-------------|
| `SETUP_GUIDE` | `hub.setupGuide` | string | `""` | Setup guide state, owned by the hub: blank (opens once at the next start), `done` or `skipped`. |

When the setup guide is finished or skipped and no game is found, or for hubs
built by tools without the guide, **Add your games** offers **Locate a game** and
**Scan a folder**. Discovery recognizes supported images by their contents,
including all supported games found in the selected folder. Original files stay
in place. The browser offers Home, Downloads and Last folder shortcuts and puts
likely ROM extensions ahead of unrelated files; the ROM? marker is a filename
hint, not proof that a file is a supported game. Selecting a file validates it.
