# Eggman's Sky — a No Man's Sky-style expedition for Dr. Eggman

A code mod for OpenGGF, played as a full-screen **mod scene** over Sonic 3 & Knuckles.
Dr. Eggman crash-lands in an uncharted galaxy. Pilot the Egg Mobile across procedurally
generated planets **remixed from the zones of every Sonic ROM you own**, scan and catalogue alien
badniks and flora, mine and refine resources, upgrade the Egg Mobile at Egg Stations, dogfight
pirates and the Tornado in space, outrun Sonic's wanted-level patrols, follow echidna ruins to the
seven Chaos Emeralds and warp to the galactic core.

Terrain, backgrounds, Eggman, badniks, animals, heroes, the Tornado, monitors, capsules,
Starposts, music and gameplay effects come from your ROMs at runtime. The jar also holds
122 original prerecorded Alice system announcements, generated offline through OpenRouter.
Players need no API key or network connection.

## Requirements

- A matching OpenGGF installation with `SceneRomArt.levelKit`, streaming
  `SceneImage`s and a qualified [isolation runtime](../../tools/mod-isolation/README.md)
  (or a Java 25 checkout for unsandboxed development runs).
- **Sonic 3 & Knuckles** (locked-on), set up as for the stock game. **Sonic 1** and **Sonic 2**
  are optional: when supplied, their zones join the galaxy as more biomes (55 in all).

## Build and run

```bash
python3 examples/build_example.py eggmans-sky          # compile, validate and package target/examples/eggmans-sky/eggmans-sky.jar
python3 examples/build_example.py eggmans-sky --run    # ...then launch the engine with it as a development mod
```

`--run` launches an unsandboxed development session with your own privileges for
trusted local source. To play the packaged JAR as a player, open **Mods** on the
game shelf, import `target/examples/eggmans-sky/eggmans-sky.jar` (or place it in
`mods/` on desktop), grant **Sonic 3 & Knuckles** (or **All three games** when
you have all three), choose **Play** or **Try once**, and choose **Start game**.
Launching a mod session requires a matching
[isolation runtime](../../tools/mod-isolation/README.md), with no in-process
fallback. The mod plays at 16:9 (400×224). Back (B, X,
Backspace or a right click) on its title returns to the stock game inside the
session. Leave through the player's pause menu to return to the ordinary game.
See [Installing mods](../../docs/modding/installing-mods.md).

## Controls

| Action | Keyboard | Pad | Mouse |
|---|---|---|---|
| Fly / steer | Arrows or WASD | D-pad | steer toward the pointer (space) |
| Mining laser / fire | Space or Z | A | left button (aims at the pointer) |
| Scan pulse (tap) / analysis visor (hold) | X | B | right button |
| Boost; hold Up + boost to **launch**; hold boost in space for the **pulse drive** | C or Shift | C | — |
| Open menu | Enter, Tab or I | Start | — |
| Confirm a menu selection / warp | Enter, Space, Z or C | A, C or Start | select a star, then click it again to warp |
| Close menu / galaxy map | Tab or I | B | right button |
| Recharge life support / hazard / launch fuel / hull | 1 / 2 / 3 / 4 | menu | — |
| Back | Backspace or X | B | right button |

## The expedition

1. **Crash landing.** An intro shows the Tornado shooting the Egg Mobile down onto a gentle
   world. The objective panel walks through the first loop: mine Ferrite, laser blue
   Di-hydrogen crystals (regular exposed deposits supplement the random spawns), refine both in the menu, craft **Egg Fuel**, fuel the launch thrusters
   and hold Up + C to blast into orbit.
2. **Planets.** Each planet is a loop of terrain (walk all the way round and you come back)
   remixed from one stock act, in its own Mega Drive palette, with a climate (temperate, lush,
   scorched, frozen, toxic, irradiated, exotic, barren, dead), storms, a day–night cycle,
   parallax sky, procedural flora and minerals, badnik and animal fauna, rings, monitors,
   Egg Capsules, Starposts, echidna ruins, Giant Rings and badnik wrecks. Hydrocity and
   Labyrinth worlds are oceans: the water stands well over the seabed, slows the Egg Mobile and
   tints everything below the surface, with bubbles, caustics and a splash as you break it.
   Desert worlds hide a colossus, a giant Sandworm that very rarely bursts out of the sand when
   you fly low. Landing starts high in the dark with a re-entry glow, and launching climbs
   through the sky as it darkens to space.
3. **Survival.** Life support always drains; hazardous climates drain hazard protection
   (faster in storms — caves shelter you). Recharge from Oxygen and Sodium or crafted gels and
   batteries. The hull takes the rest; if it fails, the Egg Mobile is rebuilt at your last
   Starpost and your cargo waits in the wreck.
4. **Scanning.** Tap scan for a pulse that tags deposits and points of interest; hold it for
   the analysis visor and catalogue each species (rings and Chaos Shards for every discovery,
   a bonus for 100% of a planet). Name planets from the menu.
5. **Sentinels.** Greedy mining and harming wildlife raise a five-star wanted level: Flicky
   drones, then Tails dropping ring bombs, Sonic's homing attacks, Knuckles, and finally Super
   Sonic. Laser a hero to knock rings loose; empty one and it retreats. Hide underground or
   leave and they give up. Launch while wanted and the Tornado follows you into orbit.
6. **Space.** A software-rendered cockpit view: ray-traced planets whose surfaces are mosaics of
   their own zone blocks, rings, atmospheres, nebulae, asteroid fields to mine, the Egg Station
   (a Death Egg with a moustache), pirates (Balkiry, Nebula and Turtloid raiders) and the
   Tornado. Dive into a planet to land; fly into the station to dock.
7. **Egg Station.** An Egg Robo trades (prices follow the system's wealth and its wanted good),
   installs 23 technologies (hull, barrier, life support, hazard shielding, laser power and
   coolant, scanner, survey bonus, jets, thrusters, cargo, Egg Blaster, terrain shaper, auto
   recharger, ring magnet, sentinel jammer, pulse engine, deflector, photon cannon, hyperdrive
   range and the Cadmium, Emeril and Indium drives), offers missions and repairs.
8. **The galaxy.** Craft Warp Cells (Antimatter + Antimatter Housing) and warp from the galaxy
   map. Red, green and blue stars need drive upgrades; black holes fling you toward the core;
   Giant Rings are free long jumps. Echidna ruins reveal Chaos Emerald shrines one at a time.
   With all seven emeralds, warp to the **galactic core** for the ending — then a new galaxy
   begins with your technology and fortune intact.

### Expedition tools

- **Recipe tracking:** in CRAFT, confirm a recipe and choose **PIN RECIPE**. The
  surface/cockpit checklist shows owned/required materials; indented steps explain missing
  crafted or refined ingredients. Scan pulses mark needed deposits with a gold `*`.
  TECH lets you pin the next upgrade tier, including its Chaos Shard cost. One objective
  is pinned at a time; select it again to unpin. The tutorial objective remains visible.
- **Batch production:** confirm a refining or crafting row, then choose **1**, **5**, or
  **maximum** batches. The preview shows available inputs and output quantity. A batch
  either fits in full (including slots freed by ingredients) or changes nothing.
- **Cargo reserves:** highlight a cargo item and press **C / pad C** to reserve the amount
  currently held across its stacks; press again to clear it. Refining, crafting and station
  sales leave that quantity untouched. Recharge and installed upgrades can still use it.
  Reserved items cannot be discarded until their reserve is cleared.
- **Menu memory:** reopening the expedition menu restores its tab and selection; each tab
  remembers its row for the session. Refining and station trading track the selected material
  as their lists change; stations remember the last trading tab when you return.
- **Discovery journal:** choose **LOG**, then **A / Enter** to browse visited planets.
  Confirm a planet to inspect fauna, flora and minerals; left/right changes category.
  Each category shows discovered/total counts. Catalogued species have portraits and
  descriptions or resource yields; undiscovered entries stay anonymous. **B / X** returns
  to the planet list, then the menu. Existing saves use their recorded visits and discoveries.
- **Notifications:** resource pickups accumulate by material. Critical red warnings have
  their own panel and temporarily defer discovery banners. Each screen gives notifications
  their own space: beside the vitals panel on a planet (held while the visor card or a dialog
  is up), the hint line in menus, and the hangar floor at a station.

Pins and cargo reserves survive saves; menu position is remembered only within the session.

Progress saves to `saves/mods/eggmans-sky/expedition.txt` (plain `key=value` lines) at
Starposts, landings, launches, docking, warps, every two minutes and on exit.
Version 1 saves are validated before replacing the active expedition: the galaxy seed/number,
system, planet, technology and cargo must be present, numbers and stack counts must be valid,
and cargo capacity follows the existing six Cargo Pod upgrades and 24 capsule slots (64 slots
maximum). Older version 1 saves may omit optional progress fields, including pins and reserves;
unknown fields remain compatible. Unsupported versions, incomplete/corrupt data and oversized
files stay untouched during Continue and exit. Continue appears only for a usable expedition;
New Expedition retains its confirmation before replacing an existing rejected file.

Generated planet and orbit lookups use galaxy seed, galaxy number, system/planet and generation
schema independently of saved discovery/loot IDs. New Expedition and a validated Continue drop
generation-owned lookup references. Orbit textures retain at most 24 entries, recoloured images
256, creature banks 32 per supplied ROM (96 maximum), generated systems 512 and empty-cell lookups 2,048. Eviction leaves
images already held by the active planet valid; the host still owns GPU texture disposal.

Terrain-shaper cuts belong to the current generated Planet instance. Launching and landing again
on that retained planet keeps its cuts. Building a different planet replaces the instance;
returning then rebuilds its terrain. Continue, New Expedition and scene teardown also reset cuts.
Carving is absent from the version 1 expedition save; gathered resources and recorded discoveries
remain saved independently.

The art facade exposes `Art.failures()` as an immutable diagnostic snapshot, capped at 64 entries
with 256-character request/cause text and the host-supplied owner. Missing optional ROMs,
unsupported requests and invalid/corrupt decodes have distinct status. Failed decodes retry after
120 scene ticks instead of every draw; a new scene probes supplied ROMs again. Programming faults
reach the normal owner callback boundary. Creature banks use `SceneArtCache` request/palette
identity; generation resets close those lookup caches without disposing live images.

Repeated verified banks use `StockSceneArt`, retaining the expedition's chosen palettes and
animation poses. The shared definitions cover ship, rings, capsule, explosion, Egg Robo,
monitors, AIZ rocks and six reused S3K fauna banks. Expert streamed DPLC bodies and private
mapping/table variants remain raw requests; each still reads the supplied ROM. The legacy
Blue Flicky auto-frame request remains separate from the named recipe's explicit three-frame
cap until that compatibility decision is qualified independently.

### System voice

The system computer speaks plain status statements in a composed feminine voice: life support,
hazards and storms, launch fuel, hull/shields, travel, security and heroes, discoveries,
manufacturing, cargo, station services, missions and the galactic core. Generated names and
quantities stay on screen. Metallic modulation, 6% vocoder and a strong 7-bit/8 kHz sample-and-hold
effect give it the approved retro DAC sound; this is an artistic effect rather than hardware
emulation. A small consonant recovery mix preserves intelligibility, with no room reverb.

Speech uses one bounded priority queue. Emergencies precede routine confirmations and discoveries;
repeated warnings have a 30-second cooldown, obsolete confirmations expire after 15 seconds,
and resolved vital warnings are removed. The queue waits for each clip's actual PCM duration.
An unavailable audio host leaves the announcement queued until playback is accepted
or the request expires; rejected playback does not start its cooldown. Low hull,
shield and pulse warnings count as announced only after playback is accepted, so
queue pressure or muting pending speech cannot permanently silence an ongoing warning.
The voice is on by default. Choose **SYSTEM → AI VOICE: ON/OFF** to mute announcements separately
from ROM music/effects. Clips play at 0.35 gain (set by the generator in the audio manifest), at or
below the music and effects; they are ordinary sound-effect voices and never duck the music.
This setting persists in `settings.txt`; an already playing short clip finishes when muted.

The text/direction catalogue is [voice-bank.json](voice-bank.json). The jar ships mono 48 kHz
Ogg/Vorbis at quality 4; the 122 clips total about 2.9 MiB. Their encoded identities,
processed-WAV identities, blind word checks and source-edit provenance are in
`audio/voice/provenance.json`. Word checks identify the processed WAV input, before lossy
encoding. Publication verifies the encoded duration, and the engine integration test checks
every clip's exact decoded frame count, queue lease and final mixed PCM.

To regenerate offline, use Python with NumPy/SciPy, FFmpeg and FFprobe. Keep raw takes,
API receipts, clean masters and processed WAV masters outside the repository, and provide
`OPENROUTER_API_KEY` privately in the environment or `.env`:

```bash
python3 tools/audio/eggmans_sky_voice.py \
  --catalogue examples/eggmans-sky/voice-bank.json \
  --cache /absolute/task-directory/eggmans-sky-voice \
  --output examples/eggmans-sky/src/main/resources/audio/voice --env-file .env --clean-takes
python3 tools/audio/eggmans_sky_voice.py \
  --catalogue examples/eggmans-sky/voice-bank.json \
  --cache /absolute/task-directory/eggmans-sky-voice \
  --output examples/eggmans-sky/src/main/resources/audio/voice --publish-only \
  --enum examples/eggmans-sky/src/main/java/eggsky/core/VoiceLine.java
```

Inspect any failed word check before publishing. Synthesis is variable; a fresh bank may need
whole-utterance edits at quiet gaps. The generator preserves completed sources and refuses to
repeat an uncertain paid request. Rendering writes each `processed.wav` into its external cache
folder; `--publish-only` requires that master's current hash and word check, encodes the Oggs
offline, and removes matching legacy shipped WAVs only after verifying the complete bank.
The bit-exact encoder flags keep repeated publication identical with the same FFmpeg version.
Listen to regenerated assets before accepting their performance and encoding quality. WAV
masters stay in the cache; they are excluded from the jar.

## How it is built

- `world/GeneratedAssets` owns the current planet and derived orbit/backdrop lookups; `Game`
  keeps the transition facade and `Player` the expedition state.
- `world/TerrainGen` remixes an act's foreground layout. A planet is a loop of runs of source
  layout columns; a run may jump to another column only where the new neighbours sit side by
  side somewhere in the stock layout, or their facing pixel and collision edges match. Up to a
  sixth of the rows may disagree at a seam; those cells are swapped for a block that fits all
  four neighbours. `world/Terrain` reads collision from the kit's block masks, wraps around the
  planet and supports carving (the terrain shaper).
- `world/Biomes` lists the 55 acts used, each with a climate, weather, music and flora style.
  Mushroom Hill, IceCap 2, Chemical Plant, Oil Ocean, Metropolis and Sandopolis 2 draw a
  procedural, ordered-dithered climate sky because their detached background art is incomplete;
  Sandopolis 1 keeps its own sunset and dunes with the event-uploaded pyramid band cut out.
  Hydrocity 2 is left out for the same reason in its foreground. Sea worlds draw an open sky
  above the water and the act's own background (Hydrocity's and Labyrinth's underwater scenery)
  below it.
- `art/FaunaCatalog` lists 83 creature bodies (badniks and animals from all three games) by ROM
  label, using each animal species’ own ROM mapping table; `art/PixelArt` grows outlined, lit, Genesis-quantised flora, crystals and boulders.
  Flora includes ferns, succulent rosettes, reeds, fan leaves, bell flowers and shelf fungi,
  with six seeded specimens per species and climate-specific shape pools. These are visual
  variations of the existing resources; material types, yields and discovery IDs are unchanged.
- Backgrounds retain their source artwork's parallax boundaries. A single-layer ROM plane is
  split only at rows of one flat colour, and each run of scenery scrolls faster the lower it
  sits; empty sky rows above a zone's scenery become a graded sky. Background motion stays
  continuous when the camera crosses the planet's looping seam.
- Text uses the host game's own lettering through `NativeLettering`: the Sonic 3 & Knuckles
  title-card face for the wordmark, banners and station header, and the level-select face for
  the HUD, menus and labels, in the Sonic and Tails palette. Characters a face lacks fall back to
  the mod's small font.
- Landing picks, of sixty spots, level top floor near the planet's usual ground with open sky
  above it (opaque or dithered foreground art counts against a spot).
- `space/SpaceRenderer` ray traces the sky, sun, planets, rings and the station into one
  half-resolution streaming image each frame and keeps a depth buffer so sprites hide behind
  planets; `space/PlanetTexture` builds each planet's orbital map from shrunken layout blocks.
- `surface/SurfaceMode`, `space/SpaceMode`, `station/StationMode`, `space/GalaxyMode` and the
  `ui/` screens are the game's modes, switched by `Game`.

`TestEggmansSkyScene` builds and validates the jar and plays it headlessly through the scene
host: crash landing, laser, scanner, visor and menus, launch, docking, a warp, a landing on a
planet remixed from every supplied biome, and a save round trip.

Debug commands (for capture tools and tests, through `DebuggableScene`): `new[:seed]`,
`planet:i[:seed]`, `biome:game:zone:act[:seed]`, `space[:i]`, `station`, `galaxy`, `rich`,
`give:item[:n]` (one cargo item by its name in snake case, e.g. `give:warp_cell:1`; rings and shards unchanged),
`wanted:n`, `storm` (`storm:warn` runs the natural approach: warning, then the announced storm),
`night`, `pirates[:tornado][:alert]` (`alert` announces it like a natural encounter) and `title`.

Staging commands for footage (positions are pixels from the centre of the view):
`cine[:on|off]` hides the HUD, prompts, toasts and the system voice, and makes staged hazards
harmless. On a planet: `cam:follow|hold`, `cam:ship:dx:dy`, `cam:sea:dx:dy` (water surface
`dy` pixels below the top of the view), `cam:pan:dx:dy:ticks`, `ship:dx:dy`,
`ship:flat[:dy[:sea]]` (park over the levellest open ground, or a shallow seabed),
`spawn:fauna:count:scale:dx:dy[:vx]` (a herd, flock or school), `worm[:dx[:dir]]` and
`farworm[:sx[:dir[:scale[:row]]]]` (a distant worm burrowing along background row `row`). In
space: `wing[:n[:hull]]` (a pirate wing in formation), `face:i|station` and `dive:i`.

## Art failure classification

Generic provider state/closed-handle faults propagate to the scene owner. Documented
ROM decoder failures with a direct I/O cause remain bounded, retryable `UNAVAILABLE`
status; invalid decode arguments and missing optional ROM retain their own categories.

## Localisation

Player-visible text is loaded through `ModMessages` from
`src/main/resources/i18n/source/eggmans-sky.arb` and `locales/<tag>.arb` across all 19 OpenGGF
locales. When the active locale contains glyphs outside the Sonic 3 & Knuckles `NativeLettering`
faces, `eggsky/ui/Font` falls back to `SceneCanvas.text` / `textWidth` / `textHeight` and wraps
text with `BreakIterator`. The `"EGGMAN'S SKY"` title wordmark, procedurally generated planet and
species names, and the prerecorded Alice voice announcements remain unlocalised.
