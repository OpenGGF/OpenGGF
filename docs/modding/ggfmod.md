# Using `ggfmod`

[First project](getting-started.md) · [Build and test settings](tools/project-setup.md) · [Fix an error](troubleshooting.md)

| To… | Use |
| --- | --- |
| Make a new project | [`init`](#create-a-project) |
| Choose a stock tune | [`music-tracks`](#pick-music-by-name) |
| Start from a Sonic 3 A.I.R. mod you made | [`import-air`](#start-from-a-sonic-3-air-mod-you-made) |
| Watch edits to music or a sprite, or change one pose | [`preview` and `skin`](#preview-edits-and-draw-one-playable-pose) |
| Try a data pack in a particular act | [`run --zone`](#start-a-local-data-pack-in-a-particular-act) |
| Check a catalogue and its signature | [`catalogue`](#check-and-sign-a-catalogue) |
| Turn art, a level or a recording into game files | [`convert`](#convert-art-levels-and-sound) |
| Build a JAR or inspect someone else's file | [`package` and `validate`](#package-and-validate) |
| Find the name of a picture to replace | [`art-keys`](#look-up-an-art-key) |
| Try your build without installing it | [`run`](#play-a-development-build) |
| See a sprite from your own ROM | [`sprites`](#inspect-a-sprite) |

For [Sonic CD](#sonic-cd-runtime-mods) and [campaigns made in the editor](#data-only-editor-campaigns),
see the extra options at the end.

## Create a project

The creator CLI needs both jars from the same build. The engine provides the
public API and runtime dependencies. The SDK supplies the CLI, converters,
packager and project templates. See [getting started](getting-started.md).

**From an extracted creator kit**, the launchers beside `engine.jar` and
`sdk.jar` find both jars automatically. In PowerShell, run the following
from the kit root.

```powershell
.\ggfmod.ps1 init my-mod --id my-mod --package example.mymod
```

On macOS or Linux, use `sh ./ggfmod`. In the commands below, replace
`ggfmod` with that prefix or `.\ggfmod.ps1`. The example above creates
a project inside the kit. The [first lesson](getting-started.md#first-project)
uses `../first-game` to keep the project beside it.

**From a source checkout**, build the universal jar and SDK as described in
setup. The wrappers in `docs/modding` take both jar paths before the command.
Run this from the checkout root in PowerShell.

```powershell
[xml]$pom = Get-Content -Raw -LiteralPath .\pom.xml
$version = $pom.project.version
.\docs\modding\ggfmod.ps1 `
  "target/OpenGGF-$version-jar-with-dependencies.jar" `
  "target/OpenGGF-$version-openggf-mod-sdk.jar" `
  init my-mod --id my-mod --package example.mymod
```

On macOS or Linux, use `sh docs/modding/ggfmod` with the same two jar paths.

The generated project targets the kit's Mod API version and contains a canonical manifest, a
compilable namespaced sample badnik, an inactive character source stub, a Genesis-exact sample
sheet, and a minimal level source in the editor's exact JSON/binary export format.
The character stub is deliberately not registered and has no
playable art or terrain sensors; complete it from the
[character guide](characters.md) before selecting it in gameplay.

`init <project> --id <id> [--package <java.package>] --kind <kind>` selects a complete
starter for `music`, `reskin`, `object`, `character`, `zone`, `scene`, or `standalone`.
Music and reskin projects use original generated assets and need no Java authoring.
Object and zone projects include an object placed in a small playable test zone.
Character and standalone projects contain the maintained playable fixtures, including
art and sensors. Scene projects own the screen through a startup scene. Without
`--kind`, `init` preserves the original object/zone starter. Existing outputs are
never replaced; generate into a new directory.

## Pick music by name

Run these commands from the unpacked kit. In PowerShell use `.\ggfmod.ps1`
in place of `sh ggfmod`.

```sh
sh ggfmod music-tracks --game s3k
sh ggfmod init island-song --id island-song --kind music --game s3k --track AIZ1
sh ggfmod package --input island-song/src/main/resources --out island-song.jar --warnings error
```

The list shows the number, key and name of each track. Pass any one of them
to `--track`. Quote names that contain spaces. Leave out `--track` for the
opening music in the selected game. Leave out both `--game` and `--track` for
Emerald Hill in Sonic 2. Both options apply only to the music starter.

This starter keeps all its runtime files under `src/main/resources`, so you
can package that folder directly. Projects that compile code, convert a sheet
or generate resources need the [normal build](getting-started.md#first-project).
See the [music lesson](quickstarts/music-pack.md) for an edit to try.

## Start from a Sonic 3 A.I.R. mod you made

`import-air` copies the music and art OpenGGF has a place for into a new
project. It does not make A.I.R. mods playable in OpenGGF. You finish the
project, build it and test it like any other mod.

```sh
sh ggfmod import-air "My A.I.R. mod" --out my-mod --rom /path/to/s3k.gen
sh ggfmod package --input my-mod/src/main/resources --out my-mod.jar --warnings error
```

Give it the mod's folder or a `.zip` holding one mod. It needs `--rom`, your
Sonic 3 & Knuckles ROM, when the mod redraws characters or monitors. Add
`--id` to choose the mod ID yourself.

| In the A.I.R. mod | In the new project |
| --- | --- |
| Replacement music | Tracks with their loops and volume |
| Redrawn Sonic, Tails or Knuckles frames | [Poses](quickstarts/playable-skin.md) in the game's own colours |
| A full set of 12 redrawn monitor sprites | One `monitor` sheet |
| Sound effects, Super Sonic, HUD, signposts, title cards, objects | Left out. A data pack has no slot for them |
| ROM changes, level files, palettes | Left out |
| Scripts | The import stops. OpenGGF can't run them |

Read `IMPORT.md` in the new project first. It lists what came across, what is
missing and what to check. Look at the result in play with the pack on,
then repeat the same movement with it off.

- **Transparency.** If a solid rectangle follows the player, check the
  source PNG. The importer hides pixels with alpha below 128. It treats
  opaque magenta as paint, even if you used that colour for the background
  in a [skin template](quickstarts/playable-skin.md). Clear the background
  in your drawing program and import into a fresh folder.
- **Colours.** A pose uses the game's own palette, so other colours change to the
  nearest one. `IMPORT.md` says how much of the character is affected.
- **Slopes.** OpenGGF has separate walking and running frames for slopes. A.I.R.
  turns the flat ones instead, so the importer draws the slope frames you left
  unfinished by turning yours. If at least half are unfinished, it replaces them
  all. `IMPORT.md` lists the replaced frames.
- **Original art.** Sprites that match the game's or A.I.R.'s own template are
  left out. A mod can't include them.

Only publish music and art you made or have permission to share.

## Preview edits and draw one playable pose

Run `sh ggfmod preview audio --project island-song` to hear the starter.
For a reskin, use `sh ggfmod preview sprite --project my-reskin` and open
the PNG path it prints. Both commands watch for saves. Press `r` and Enter
to reload, or `q` and Enter to quit. Use `--once` for a single headless
check. See [preview](quickstarts/preview.md) for explicit source paths,
animation frames and playback controls.

`sh ggfmod skin poses --game s2` lists stock playable characters and frame
ranges. Add `--rom /path/to/s2.gen --char sonic` for the animation scripts.
Use [skin template](quickstarts/playable-skin.md) with `--frame 1` or a
list like `--frame 1,2` to get aligned canvases and palettes. Add
`--id first-pose --out-dir work` to create their shared manifest.
Paint the PNGs, then run `sh ggfmod skin pack --input work --out first-pose.jar`.
The 0.9 kit bakes the poses named in `work/pack/META-INF/openggf-mod.yaml`,
validates the result with warnings treated as errors and writes a new JAR.
The only files inside are the manifest and the freshly baked GGFS sheets.
For a pack that also includes code or other assets, use `convert art` and
`package` separately.

## Start a local data pack in a particular act

From the kit, use `sh ggfmod run island-song/src/main/resources --zone "Angel Island" --act 1`
if the working directory already has the game configured. The
[music lesson](quickstarts/music-pack.md) shows how to supply your ROM and
run in a separate directory with `tools/build_project.py`.

Use the full zone name from the game, without “Zone”. Case and hyphens
are flexible. Act numbers start at 1. In Sonic CD, Acts 1 and 2 start in
the Present. Act 3 starts in the Bad Future because a fresh launch has
no saved Good Future.
Both options go together. Direct entry applies to a data patch for a
single game. Code mods, standalone games and campaigns use normal startup.
Each launch takes a fresh snapshot. Close the game before starting another
run, or keep the preview open for repeated source edits.

## Convert art, levels and sound

Convert an [object sheet](quickstarts/reskin.md) or a
[playable character](characters.md#baked-playable-art) with one of these commands.

```text
ggfmod convert art --image object.png --sheet object-sheet.yaml --out object.ggfs
ggfmod convert art --playable --image runner.png --sheet runner-sheet.yaml --out runner.ggfp
```

`.ggfs` is the ordinary baked object-sheet container. `.ggfp` is playable container
v2: it adds playable animation, palette, bank metadata, and per-frame DPLC sections.
`--playable` must appear exactly once, immediately after `convert art`. The current
converter emits trivial full-frame DPLC runs and prints their pattern-bank cost, so
the result is correct but may use more VRAM than a hand-authored DPLC layout.

`convert level` accepts either the exact full-level export format or the finite Tiled
domain documented by the level reference:

```text
ggfmod convert level --from-export <dir> --out <dir>
ggfmod convert level --from-tmx <map.tmx> --palette <GPAL> [--solid-tiles <profile-dir>] [--music <owner:localName>] --out <dir>
```

`--music <owner:localName>` declares a namespaced streamed track (the `TrackMusic` shape) instead
of the default `StockMusic(0)` placeholder. Standalone levels must carry a namespaced track owned
by the declaring mod (see `ModZoneLoader#loadStandalone`), so any `--from-tmx` level feeding a
standalone module needs this flag.

`convert audio` validates and copies WAV/OGG bytes without transcoding.

## Package and validate

The [portable build](getting-started.md#verify-and-share) already packages
and validates your project. To run those steps by hand, use a new output path.

```text
ggfmod package --input target/classes --out my-mod.jar
ggfmod validate my-mod.jar --warnings error
```

`package`
creates a deterministic jar and validates its staging jar before atomic publication.
Use `ggfmod validate <mod.jar>` to print the sorted findings for an existing jar.

Both `package --input <classes> --out <mod.jar>` and `validate <mod.jar>` accept
`--format text|json` and `--warnings allow|error`. Successful packaging prints all
warnings. JSON uses format version 1, structural `valid`, warning count/policy,
and the same sorted finding records as text. Each finding preserves `severity`,
`code`, `location`, `member`, and `message`, with additive `guidance` metadata:
`documentation` is a repository-relative reference, `nextAction` is a safe suggested
step, and optional `supportedReplacement` names a known supported API alternative.
Unknown codes and internal references receive honest fallback guidance without a
guessed replacement. Text reports include the suggested next action too.
Consumers should ignore unknown metadata fields. For these two commands,
`--format json` also emits a single v1 report on invalid inputs or operational
failure, with an error finding and nonzero exit, without text/stack traces or a
package-success message. Such failures use `CLI_INPUT_INVALID`, `COMMAND_FAILED`,
or `VALIDATION_FAILED` and empty location/member when no source symbol is known.
`valid` describes structural findings, so it remains true for warning-only reports
even when strict warning policy makes the command fail. The default allows warnings; explicit
`--warnings error` returns failure on warnings and prevents package publication.
Internal API references can intentionally warn in experimental examples; review the
actual findings before selecting your CI policy. A successful structural validation
does not prove runtime behavior.

## Check and sign a catalogue

`catalogue check` validates data packs and review folders without a signing key.
`catalogue build` signs a local directory. Use `--listings` for gallery metadata
and optional screenshots. `catalogue verify` checks the signature, revision,
withdrawals, previews and packages, then installs each pack in a disposable
directory. These commands leave your installed mods alone. The
[catalogue walkthrough](formats/catalogue.md) covers the
[schema](formats/catalogue.schema.json), a local test key and submission review.

```text
ggfmod catalogue check --input <jars> --listings <reviews> [--revoke <sha256,...> | --revoke-file <file>]
ggfmod catalogue build --input <jars> --out <new-repo> --signing-key <pkcs8.der> --revision <number> --expires <UTC-instant> [--listings <reviews>] [--revoke <sha256,...> | --revoke-file <file>]
ggfmod catalogue verify --repo <repo> --public-key <x509.der> --state <private-dir>
```

## Look up an art key

`art-keys [--game s1|s2|s3k|scd|any]` lists the known stock object-art identifiers.
Use the game's catalogue: Sonic 2 requests `signpost`, whereas Sonic 3&K also has
`EndSign`. For the Sonic 2 reskin preserve its six consumer frames and the host
palette indices. Keys outside the manifest's game inventory produce
`UNKNOWN_ART_OVERRIDE_KEY` warnings. A known key can still be absent in the
selected game/zone; this list is a catalogue of identifiers, not a loading promise.

## Play a development build

`run <build-output>` is the only development-directory entry point. It launches the
engine with `-Dggfmod.dev.modDir=<absolute-build-output>`. The engine snapshots that
directory once into engine-owned immutable storage and never rereads the creator tree
during the session. Merely enabling test mode does not enable directory loading.
The development mod is enabled and trusted for that launch. Mods on the title
screen shows its details and notices in a read-only view; enable/disable, ordering,
and Apply remain available for normally installed mods. Development launches do
not read or write installed-mod settings.

A patch may open its base game directly. If the game list appears after
setup, choose the game's card. Hold Escape to return to the list. Deterministic
test mode keeps its configured startup.

## Inspect a sprite

`sprites <rom> <s1|s2|s3k> <out.png> art=<addr> map=<addr> [...]` draws every mapping frame
of a ROM sprite into one numbered PNG grid, with each frame's origin marked, so you can check a
mod scene's `RomSpriteRequest` before writing code. Options mirror the request: `comp=`
(`NEMESIS`, `KOSINSKI`, `KOSINSKI_MODULED`, `UNCOMPRESSED`), `size=` (uncompressed bytes),
`dplc=` and `layout=` (`OBJECT` or `PLAYER`), `line=` (the palette line), `offset=` (a tile
offset), and `pal=<addr>:<colours>:<firstLine>`, which may repeat. `char=<sonic|tails|knuckles>`
instead boots the game headless, draws a playable character's frames and prints its animation
scripts. See the [mod scene guide](guides/mod-scenes.md#4-art-from-the-players-rom).

```text
ggfmod sprites s3k.gen s3k ring.png art=0x192AEE comp=NEMESIS map=0x01A99A line=1 pal=0x0A8A3C:16:0 pal=0x0A8B7C:48:1
ggfmod sprites s3k.gen s3k sonic-heads.png char=sonic heads=true first=0 count=32 scale=150
```

With `char=sonic heads=true`, `first`/`count` select native mapping frames and `scale`
accepts 101–200 percent. Each 112px review cell shows stock, enlarged head, unchanged body
and composite panels, with the neck anchor in magenta; stdout lists every pose's mask or
explicit stock fallback. Metadata recognizes the reviewed normal Sonic art in S1 REV01,
S2 REV01 and locked-on S3&K. Balls remain stock; unreviewed special poses, powered forms,
donor and custom art do not receive guessed head masks. All displayed pixels come from
the supplied ROM. The tool rejects opaque-pixel cropping rather than silently producing
an incomplete authoring reference.

For complete Mod API examples, see [Content mods](content-mods.md),
[Playable characters](characters.md), and [Standalone games](standalone-games.md).


## Sonic CD runtime mods

`baseGame: scd` selects the configured Japanese, European or USA disc. `any` content and explicit `scd`
patches also participate in CD sessions through the same owned `ModContext`
transaction and callback fault boundaries. Rebuild the engine, SDK and testkit
together when you change source commits.

Data reskins may target the common CD provider keys (`cd.monitor`, `cd.ring`,
`cd.monitor.item`, `cd.spring.up`, `cd.spring.side`, `cd.explosion`, `cd.points`,
`cd.hud`, `cd.titlecard`). Stage-specific native sheets remain expert overrides.
CD authored zones have no stock campaign insertion anchors, like S1/S3K.

CD stage indices use the zone registry: seven zones, with act indices 0–3 for
act 1 Present/Past/Good Future/Bad Future, 4–7 for act 2, and 8–9 for act 3.
Scenes can launch these stages and hosted gameplay runs with Sonic alone.

`SceneArt.program("scd", "R11A__.MMD;1")` reads that ISO file through the disc
pipeline. Its addresses are **file offsets**, not main-CPU addresses. The default
CD scene art view is PP1 Present. `registerProgramObjectArt(key, nativeFile,
request)` stages owned object sheets from named disc files with direct byte-count
mappings; DPLC requests are rejected. Cartridge `registerRomObjectArt` retains
its named S1/S2 source semantics even on a CD host. No disc bytes are bundled.

Authored CD zones support flat scrolling over 16x16 blocks, one collision path, owned object keys,
and collectible `rings` entries. Ring graphics come from the supplied disc
and use the authored palette's line 1. Coordinates use the CD placement range
(X 0–65534, Y 0–4095).
Set `settings.waterHeight` to add still water at a fixed height. The host reads
the underwater palette from Tidal Tempest act 1 Present on the supplied disc.
Use `stockObjectId: 10` for a fixed vertical or horizontal spring. The spring
uses the disc's common art and the authored level's palette. Keep subtype bit 3
clear. Use `stockObjectId: 25` with `subtype: 1` for a ten-ring monitor. The
monitor, rising item and break explosion use the disc's common art and the
authored palette's line 0. Diagonal springs, time posts, other monitor subtypes,
other stock placements and native ring group edits require a native
decoded-level patch. Authored stock deformation remains
unavailable. CD hosts cartridge-donated S1 Sonic, S2 Sonic/Tails,
and S3K Sonic/Tails/Knuckles through the same donor provider as cartridge hosts.
The host supplies stage-owned animation scripts; all donated drawings and name
lettering come from the donor ROM. Unsupported donor characters fail explicitly.
Leaders and followers use the same donor roster and can even use the same
character. S1 Tails, S1 Knuckles and S2 Knuckles are rejected with a reason.
Host-native followers elsewhere retain host art if the donor lacks that character.
S3K elemental shields keep the CD movement rules. Donated life
icons participate in the object provider's governed allocation; they never use
CD's transparent foreground pattern zero.

CD is unavailable as a donor: it has no cartridge-backed donor provider.
Ordinary CD objects, scenes and content do not require a cartridge.

Stageplay, route tapes, editor projects and content import remain separate work.
They should carry `GameDataSource` and explicit program identity through their
asset preparation and lifetime owners, use `MediaSceneArt` for detached disc
views, and preserve zone/act/period identity. Do not call cartridge detectors for
CD, or infer a cartridge ROM from `GameDataSource.rom()` being empty.

## Data-only editor campaigns

The editor's **Export playable campaign** emits a normal mod JAR with optional
manifest `campaign: campaign.json`, an explicit `baseGame` (`s1`, `s2`, `s3k`),
patch kind and no Java entrypoint. `insertAfter` is forbidden for these terminal
campaigns. The strict JSON declaration has this shape:

```json
{"name":"Two acts","game":"s2","localKey":"campaign","levels":[
  {"id":"act-1","level":"levels/act-1/level.json","next":"act-2"},
  {"id":"act-2","level":"levels/act-2/level.json","next":null}
]}
```

There are 1–256 unique IDs and normalized baked-definition paths. Every next link
must name the following entry and the last must be null. Unknown fields, mixed
hosts and different required teams are errors. Normal mod scanning validates the
assets and registers the existing multi-act contribution in the owner's transaction;
no code trust or generated Java is needed. **Play** in **Mods** starts at the first
level, writes no save slot and shows the title after the last one.
New Game stays the stock game. Built-in
host gizmos and bounded Stageplay dependencies are included; external creator
object/track dependencies still require a separately authored package.

The Sonic CD master-title card decodes its native title from the verified disc.
Optional hub music opens a separate disc/audio source; suspending a game does
not transfer its audio owner to the menu. Native CD editor projects save a bounded
verified-disc/stage reference plus authored edits in `.ogfproject`. Importing that
file through the content importer and saving it again preserves the reference;
reopening/playtesting still requires the matching disc. The reference contains no media path or payload. Saved authoring snapshots can
contain ROM-derived pixels; their original redistribution rights still apply. Zone, act and period selection creates a native stage copy.

Use [Export native project](../guide/creating/level-editor-reference.md#sonic-cd-native-projects)
to share source-backed edits in a folder or ZIP. The recipient opens the package in
the content importer and supplies the matching disc. Packages carry `native-project.json`
and load as editor projects. Separately authored CD zones use the flat mod level
format with owned object keys. Source-backed projects can resize within their
stage's collision limits. Existing placement IDs retain secondary subtype and
time-mask data. Newly added IDs select the active period.
