# Music packs

**[Replace your first tune in Emerald Hill](quickstarts/emerald-hill-music.md)** or
[change the music in Angel Island](quickstarts/music-pack.md).
Come back here for the folder layout, limits or another game.

A music pack leaves the game files alone. It tells OpenGGF which tune to play
when the game asks for a particular song. Use a WAV or Ogg Vorbis file you
can share. A music pack contains data, so there's no Java to write or trust.

1. [Match the music ID](#meta-infopenggf-modyaml) (129 for Emerald Hill in Sonic 2) and put the
   replacement's short name in `audioOverrides`.
2. [Use the same name](#audioaudio-manifestyaml) to point to your sound file.
   Check the [size and duration limits](#production-limits) before packaging.
3. [Build, test and share](getting-started.md#verify-and-share). If you still
   hear the original song, compare the game, ID, short name and file path
   against the [sample](#checked-in-sample).

For sequenced music see [SMPS packages](formats/smps-package.md). For your
own game see [standalone audio](standalone-games.md#streamed-music-and-one-shot-sfx).
Use WAV or Ogg Vorbis. Apply changes at the title.

## Replace a sound effect

On OpenGGF 0.9 you can make a sound pack without writing code. Try replacing
the jump with a click you recorded. Put a short 16-bit PCM WAV in
`audio/click.wav` and save these two files alongside it.

In `META-INF/openggf-mod.yaml`, name the game and the sound you want to change.

```yaml
formatVersion: 1
id: clicks
name: Clicks
version: 1.0.0
authors: [Tester]
description: A click when you jump.
engineApiRange: "0.9.0"
type: patch
baseGame: s2
dependencies: []
audioOverrides: {}
artOverrides: {}
sfxOverrides:
  jump: click
```

In `audio/audio-manifest.yaml`, give the recording the same short name.

```yaml
formatVersion: 1
tracks: []
sfx:
  - id: click
    assetPath: audio/click.wav
    gain: 0.5
```

If the three files are under `clicks/` alongside your extracted [0.9
Creator Kit](getting-started.md#tools-and-artifacts), run this from the kit
directory on macOS or Linux.

```sh
sh ./ggfmod package --input ../clicks --out ../clicks.jar --warnings error
```

In PowerShell use `.\ggfmod.ps1` in place of `sh ./ggfmod`.
[Install the JAR](installing-mods.md#install-a-local-jar), enable it in
**Mods** and apply. Jump in Sonic 2, then pick up a ring. You should hear your click
and the usual ring sound. To use your click for both, add `ring: click` below
`jump: click`. You can also keep music and effects in one pack.

Choose one `baseGame` from `s1`, `s2`, `s3k` and `scd`. These are the names
you can use under `sfxOverrides`.

| When | Name |
| --- | --- |
| Jump, roll or skid | `jump`, `rolling`, `skid` |
| Collect a ring or lose rings | `ring`, `ring-spill` |
| Take damage or touch spikes | `hurt`, `hurt-spike` |
| Bounce on a spring or pass a checkpoint | `spring`, `checkpoint` |
| Break a badnik | `badnik-hit` |

Each name follows an event. Both ring speakers use `ring`. Sonic CD also
uses its badnik sound when a monitor breaks. A special object that plays
a sound by number can still use its own sound. If two packs change the same
event, the last working one in the load order wins. Disable it to hear the
previous pack or the game again.

For a jump, badnik or boss in just one level, use the editor's
[Sound effects menu](../guide/creating/level-editor.md#add-your-own-sounds).

## Source and packaged layout

Package the source tree as a JAR and place the JAR in the process `mods/`
directory. Paths in both manifests are case-sensitive, forward-slash-separated,
normalized JAR paths.

```text
META-INF/openggf-mod.yaml
audio/audio-manifest.yaml
audio/emerald-hill.wav
```

Open the Mod Manager through the master title's `MODS` action. Newly discovered
mods start disabled. Enable, disable, or reorder entries; dependency cascades
require confirmation. Apply saves the pending state to `mods/modstate.json` and
reloads the catalog and runtime at the title; Back asks before discarding unsaved changes.
A failed owner is disabled for the next reload while independent
owners and stock fallbacks continue.

## `META-INF/openggf-mod.yaml`

Every field below is required unless marked optional. Unknown fields, duplicate
mapping keys, YAML aliases, anchors, tags, merge keys, and trailing documents are
rejected.

```yaml
formatVersion: 1
id: example-music
name: Example Music Pack
version: 1.0.0
authors:
  - Example Author
description: Replaces Emerald Hill music with an original recording.
engineApiRange: ">=0.8.0 <0.9.0"
type: patch
baseGame: s2
dependencies: []
audioOverrides:
  129: emerald-hill
artOverrides: {}
# Optional for code-bearing/future content:
# entrypoint: org.example.ExampleEntrypoint
# insertAfter: a-stock-key
# patternWindows: 1
```

- `formatVersion` is exactly `1`.
- `id` matches `[a-z0-9][a-z0-9-]{0,63}`. `name`, `description`, and each of
  1–32 `authors` must be nonblank.
- `version` is a strict `MAJOR.MINOR.PATCH` triple of nonnegative decimal
  integers: no `v` prefix, missing component, leading zero, prerelease, or build
  suffix.
- `engineApiRange` and dependency `versionRange` accept `*`, one exact version,
  or at most four whitespace-separated `<`, `<=`, `=`, `>=`, or `>`
  comparators. Ranges must not be empty or contradictory. Maintained
  manifests use `>=0.8.0 <0.9.0`.
- The schema accepts `type: patch` or `standalone`. A music pack uses `patch` and
  requires `baseGame: s1`, `s2`, `s3k`, or `scd`; a standalone manifest omits `baseGame`,
  requires a trusted entrypoint, and follows the separate
  [standalone-game contract](standalone-games.md).
- Each dependency is `{id, versionRange}`. Dependency ids must be unique.
- `audioOverrides` is an explicit mapping from a canonical nonnegative decimal
  stock music id to a track's mod-local `id`. Use decimal keys (`129`), not YAML
  hexadecimal (`0x81`). The id must exist in the selected game's stock music
  domain and the local track must be declared in the audio manifest.
- `artOverrides` is required even for music-only packs; use `{}`.
- Leave out `entrypoint`, `insertAfter` and `patternWindows`. An explicit value
  makes the pack ineligible for this data-only route.

Stock ids are game-specific. The authoritative lists are `Sonic1Music`,
`Sonic2Music`, and `Sonic3kMusic`; for example, Sonic 2 Emerald Hill is decimal
`129` (`0x81`). When multiple enabled packs replace the same stock id, the later
pack in effective load order wins and the manager reports the conflict.

## `audio/audio-manifest.yaml`

```yaml
formatVersion: 1
tracks:
  - id: emerald-hill
    assetPath: audio/emerald-hill.wav
    loop: true
    loopStartFrame: 22050
    loopEndFrame: 110250
    gain: 0.8
    tempoEffects: true
sfx: []
```

The root fields are exactly `formatVersion`, `tracks`, and optional `sfx`.
`formatVersion` is exactly `1`. Every track requires exactly `id`, `assetPath`,
`loop`, `loopStartFrame`, `gain`, and `tempoEffects`; `loopEndFrame` is optional.
Each sound effect needs `id`, `assetPath` and `gain`. An optional
[`dac` setting](formats/audio-manifest.md) changes how the recording sounds.
Use `sfx: []` for music alone. Put any [replacements](#replace-a-sound-effect)
in `sfxOverrides` in the mod manifest.

- A local `id` matches `[a-z0-9][a-z0-9._/-]{0,127}` with no empty, `.` or
  `..` path segment. At runtime it becomes the namespaced `TrackKey`
  `manifest-id:local-id`. Author manifests use the local id; engine registries,
  saved logical playback, and rewind use the full `TrackKey`. A namespaced key
  does not allocate or hijack a stock numeric id.
- `assetPath` is a lower-case normalized path under `audio/` ending in `.wav`
  or `.ogg`. The file must be inside the same JAR.
- `gain` is finite and in `0.0..4.0`.
- For a non-looping track, set `loop: false`, `loopStartFrame: 0`, and omit
  `loopEndFrame`.
- Loop positions are zero-based PCM frame offsets in the decoded source (one
  frame contains all channels), before conversion to the audio device rate.
  For a looping track, the start must be before the end; omit `loopEndFrame` to
  loop through decoded EOF. Both bounds must fit the decoded source.
- `tempoEffects: true` opts into the current streamed speed-shoes approximation:
  any requested multiplier above 1 plays at `1.25x`. `false` keeps `1.0x`.
  This is rate/pitch coupling, not independent time stretching.

## Production limits

Limits are applied before or during decoding and cannot be raised by a mod:

| Resource | Limit |
|---|---:|
| Manifest/audio metadata | 1 MiB each |
| JAR size / entries | 1 GiB / 16,384 |
| Entry-name UTF-8 bytes / aggregate entry-name bytes | 512 / 4 MiB |
| Single JAR entry after inflation | 64 MiB |
| Validation bytes per mod | 512 MiB |
| Music duration / decoded PCM | 600 s / 256 MiB |
| SFX duration / decoded PCM | 30 s / 32 MiB |
| SFX voices / prepared audio cache | 16 / 512 MiB |
| Source sample rate | 8,000–192,000 Hz |
| Source channels / gain | 1–2 / 0.0–4.0 |
| Collection entries / YAML depth / aliases | 10,000 / 32 / 0 |
| YAML document code points | 1,048,576 |
| Metadata string characters / numeric digits | 65,536 / 20 |

The repository is also capped at 1,024 mod JARs and 8 GiB of aggregate
validation input. Audio is decoded and resampled during launch, never on the
presentation thread.

## Runtime, rewind, and deterministic modes

The backend owns either stock SMPS music or one streamed foreground source.
Stock jingle/override stack behavior, pauses, fades, drowning replacement, and
restoration rules are preserved. Presentation mixing performs no filesystem I/O.

Rewind keyframes store logical streamed state: `TrackKey`, logical stock id,
source-frame position, pause mask, fade cadence/gain, playback rate, and the
aligned override stack. PCM buffers are presentation-only and are not copied
into keyframes. Restore resolves the saved key against the still-open prepared
session; a missing key fails closed to stock SMPS or silence. Re-simulation
bypasses live mod resolution so replay cannot overwrite the restored stream.

Tests, headless tools, and trace processes choose a startup-deterministic policy
before resolving or scanning `mods/`. Attempt replay, recording playback, trace
capture, and all Time Attack modes entered after a normal boot atomically install
an empty external-content view, release prepared PCM, invoke no mod callback,
and perform no new scan before deterministic stepping. Returning to the title
keeps the process catalog visible but does not hot-restore content into the old
session; the next normal launch prepares a fresh audio session at the negotiated
device rate.

Standalone one-shots are presentation-only. They use a bounded 16-voice pool, are
not recorded in the SMPS rewind command timeline, and are suppressed during rewind.
They do not allocate numeric stock ids and cannot replace a stock game's sound
effect. See [Standalone games](standalone-games.md) for the launch and ownership
rules.

## Checked-in sample

[`samples/phase4-gallery-music-pack`](samples/phase4-gallery-music-pack/README.md)
is a self-contained source sample for future gallery CI. Its audio is generated
from an original mathematical waveform, so it carries no game or third-party
assets.

### Sonic CD

Use `baseGame: scd` and native sub-CPU **music command IDs**, not audio-track
numbers. For example, decimal 15 (`SCMD_R1AMUS`) selects PP Present and decimal
128 (`SCMD_PASTMUS`) selects the loaded stage's Past song. CDDA and PCM song
commands accept streamed replacements; FM and PCM effects remain on the disc
pipeline. Unreplaced music returns to the native route. Stop, fade and CDDA
pause/resume commands control an active replacement. FM effect IDs, PCM voices
and system commands are not music override targets. The sound catalog lists
music commands separately from FM effects, whose IDs may overlap.

## Native SMPS packages

A data-only Sonic 1, Sonic 2, or Sonic 3 & Knuckles patch can replace a stock
music ID with a native song exported by a tool such as OpenSMPSDeck. Match
the patch's `baseGame` to the export driver (`s1`, `s2`, or `s3k`).
Extract the package into your mod staging tree, keeping its entry names and
bytes. For the example below, the package's JSON manifest will be at
`audio/smps/new-zone/manifest.json`.

Set `baseGame: s3k` in `META-INF/openggf-mod.yaml` and map the desired stock
music ID to `new-zone` in `audioOverrides`. Use this declaration in
`audio/audio-manifest.yaml`:

```yaml
formatVersion: 2
tracks:
  - id: new-zone
    smpsPackage: audio/smps/new-zone/
    gain: 1.0
    tempoEffects: true
sfx: []
```

Package the staging tree with the usual `ggfmod package` command. The native
sequence controls its own playback. `tempoEffects` enables the driver's
speed-shoes behavior. S1 and S2 use the package's optional tempo byte. S3K
uses its native frame multiplier. A native replacement participates in the
game's fades, jingles and rewind.

A stock reference is resolved from the game cartridge already loaded for the
session. The Mod Manager reports invalid packages and missing or mismatched
assets. An affected track drops out of the override order, leaving the prior
valid override or stock music.
Packages marked as containing retail song or ROM-derived bytes are for personal
use only. Use stock references when preparing a package for distribution.

See the [SMPS package format](formats/smps-package.md) for the entry layout,
driver contract and limits.
