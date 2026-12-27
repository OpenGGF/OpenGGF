# `ModLevelDefinition` formats v1 and v2

The strict field sets are defined by
[`ModLevelDefinitionParser`](../../../src/main/java/com/openggf/mods/code/ModLevelDefinitionParser.java).
Unknown, duplicate, or missing JSON fields are errors. Integer fields in the binary
assets are big-endian, every reader requires exact lengths, and runtime-allocated mod
indices are never persisted.

## Format v1: Sonic 1, Sonic 2, and standalone levels

Format v1 is the current unpublished format for authored Sonic 1 levels,
additive Sonic 2 zones, and game-agnostic standalone levels. Sonic 1 uses
`blockGridSide: 16`; Sonic 2 uses `blockGridSide: 8`. Its exact inventory is:

```text
level.json
patterns.bin
chunks.bin
blocks.bin
fg-map.bin
bg-map.bin                 # optional
solid-heights.bin
solid-widths.bin
solid-angles.bin
collision-primary.bin
collision-secondary.bin
palettes.bin
```

The `assets` object must name `palettes.bin`, and `ggfmod convert level` rejects a v1
export without that file. Objects use exactly one `stockObjectId` or namespaced
`objectKey`; music uses exactly one stock id or owned track key.

V1 placement words use the canonical export encoding. The selected host reconstructs
its native placement semantics; S1's respawn flag and flip layout are not copied
from Sonic 2 raw words. Individual exported rings become S1 object-backed ring
placements at load time. Its primary/secondary collision assignments must agree
because the S1 host has one profile path. The bounded S1 adapter supports flat
scroll and independently usable stock factories; stock-zone events and loop
collision remaps are rejected rather than approximated.

## Format v2: additive Sonic 3&K levels

Format v2 adapts a bounded level to the S3K host. It removes the monolithic
`palettes.bin` asset and adds typed host metadata plus sparse palette claims. A
minimal exact definition is:

```json
{
  "formatVersion": 2,
  "zoneName": "Demo Zone",
  "zoneIndex": 64,
  "levelIndex": 1024,
  "blockGridSide": 8,
  "width": 1,
  "height": 1,
  "bounds": {"minX": 0, "maxX": 127, "minY": -32, "maxY": 96},
  "start": {"x": 32, "y": 48},
  "music": {"stockId": 129},
  "settings": {"background": null, "waterHeight": null, "team": null},
  "assets": {
    "patterns": "patterns.bin",
    "chunks": "chunks.bin",
    "blocks": "blocks.bin",
    "foregroundMap": "fg-map.bin",
    "solidHeights": "solid-heights.bin",
    "solidWidths": "solid-widths.bin",
    "solidAngles": "solid-angles.bin",
    "collisionPrimary": "collision-primary.bin",
    "collisionSecondary": "collision-secondary.bin"
  },
  "hostMetadata": {"s3k": {"objectZoneSet": "S3KL"}},
  "paletteClaims": [{"line": 2, "color": 0, "sega": 0}],
  "objects": [],
  "rings": []
}
```

`bg-map.bin` and its `backgroundMap` field remain optional. The other ten files are
required. `palettes.bin` is forbidden in a v2 inventory, and `assets.palettes` is an
unknown field.

`hostMetadata.s3k.objectZoneSet` accepts exactly `S3KL` or `SKL` and is required in
the exact v2 JSON shape. A level containing only namespaced `objectKey` spawns should
write `S3KL` as the default. A level containing any `stockObjectId` must deliberately
select the intended set, and registration rejects stock factories that require a
real ROM-zone identity. Prefer namespaced objects for portable custom zones.

`paletteClaims` owns individual `(line, color)` cells, not whole lines. Each entry
contains `line` (1-3), `color` (0-15), and a Genesis color word `sega` whose only
allowed bits are `0x0EEE`. Claims must be unique. Every nonzero indexed color
reachable through the foreground or background art must be claimed. Because indexed
zero is transparent, reachable zero pixels also require the visible backdrop claim
at line 2, color 0.

The S3K host owns all of line 0 for the selected character and reserves the actual
palette cells used by the lives HUD under `host:s3k-hud`; creator claims cannot
replace either. The bridge submits only those used HUD cells, so every other line
1-3 cell remains available to sparse creator claims. HUD cells use the host's lives
palette override when present and otherwise use the character palette. Terrain may
use the HUD's own cells on line 1 without a claim, and shows the game's colours
there. This ownership composition is also applied after editor resume and rewind restore.

The host runtime profile defaults to flat scroll with no inherited stock-zone
animation channels, PLC loads, features or events. Unsupported nonempty host
profiles fail before publication. Creator code may explicitly attach a verified
owner runtime factory with `ModZoneContribution.withRuntime`: water, custom
scroll, runtime state, tile and palette animation, staged render effects, render
modes and rewind adapters execute through their ordinary consumers and fault
boundaries. `ZoneEventFactory` separately supplies fresh owned event handlers;
`RewindableZoneEvents` adds capture, restore, missing reset and final reconciliation.
Namespaced objects remain available for interactions and authored finish behavior.
For the ordinary authored finish, the engine provides `openggf:authored-goal`.
It is an engine-owned object key, available without a separate creator mod, and
triggers the native signpost/results graph in a custom S3K level. Use that key
instead of assigning authored finish behavior to a numeric stock object ID;
creator code must not register or impersonate the engine key.
See [content runtime and composition](../content-mods.md) and the executable
[two-act campaign](../guides/two-act-campaign.md); these contracts do not inherit
arbitrary stock-zone scripts or PLC programs.

S3K saves persist a mod zone as the tagged identity
`savedZone.mod.{owner,local}`, never its synthetic runtime index. Reopening the slot,
editor round-trips, and rewind therefore retain the zone identity while the owner is
enabled. If the owner is disabled or the key cannot be resolved, data select safely
starts at AIZ1 (zone 0, act 0) rather than trusting a stale synthetic index. Historical
numeric stock-zone payloads remain readable unchanged.

Create either format through the [project editor](../../guide/creating/level-editor.md)
and `ggfmod convert level`; the converter parses the JSON first and enforces the
version-specific exact inventory before publishing its retained snapshot.

An `.ogfproject` is the complete editable working document, not a baked level
export or stock gameplay save. It retains exact RGB/native library data and
unavailable keyed records. Export applies the tighter Genesis format limits,
canonical placement encoding, palette ownership, and selected game-host checks;
a successful project save alone does not establish that it can be exported.


A native-source `.ogfproject` also retains a bounded `nativeSource` in its
checksummed payload: media identity, stage, zone, act, period, program and block
grid side. It contains no filesystem path or executable provider name. Missing
`nativeSource` in older flat projects means the original flat contract; it does
not authorize native collision remaps. Source-backed runtime materialization must
validate the reference against opened media and reload native stage data before
applying edits. Directory/ZIP level exports have no such contract and cannot
represent these projects. Internal CD replay now reloads through the native game
owner and applies the saved authored state, retaining source loop/layout semantics
and object secondary bytes by placement ID. New object IDs use second subtype
zero and the current period mask. A layout can have any size the stage's own memory
holds: up to 64 columns, and as many rows as its collision map covers (16 at most).

## Editor palette authoring

The level editor edits creator-owned palette cells using exact Genesis 9-bit
colors, with eight values per RGB channel. Existing projects keep their complete
RGB data; edits and undo preserve the save/reopen contract. Baked v1 exports retain
`palettes.bin`, while v2 retains sparse `paletteClaims` with the ownership rules
above. Environment and typed placements extend these unpublished formats directly;
there are no new format versions or migration branches.


## Authored environment and typed placements

Both baked versions accept optional `settings` (omitting it gives the default):

```json
"settings": {
  "background": {"zone": 0, "act": 0},
  "waterHeight": 512,
  "team": {"main": "sonic", "sidekicks": ["tails"]},
  "rules": {"TIME": 300, "FINISH_RINGS": 50}
}
```

Each member may be null. `background` uses an unsigned-byte stock zone/act from
the target host's `ModLevelSettingsProvider` catalogue. No arbitrary handler class
is loaded. `waterHeight` is a signed 16-bit fixed surface, using the host's ROM
water palette provider. `team` uses persisted character keys with sidekicks in
follow order. Unavailable characters and unsupported required sidekick teams
fail validation. At launch, the team must fit the host scene's available
character art space. Teams above 32 sidekicks may slow the game down.
`rules` is an object of whole numbers; a rule that is missing or 0 leaves the game as it is:

| Rule | Values |
| --- | --- |
| `TIME` | Seconds on the clock, 1 to 600; -1 for no time limit |
| `START_RINGS`, `FINISH_RINGS`, `FINISH_ENEMIES` | 0 to 999 |
| `WEATHER` | 0 clear, 1 rain, 2 snow, 3 leaves, 4 embers, 5 fog |
| `INTENSITY` | How strong the weather is, 0 to 2 |
| `WIND` | -1 to the left, 1 to the right |
| `DARKNESS`, `LOW_GRAVITY` | 0 or 1 |
| `SPIN_DASH`, `SHIELD_MOVES`, `FLIGHT`, `GLIDE`, `SUPER` | 1 off, 2 on; 2 needs a game that has it |

An optional `source` names the stock stage the level's tiles come from:

```json
"source": {"zone": 0, "act": 0, "movingTiles": true, "steadyColors": [44]}
```

`zone` is the number the game's own level data has for the zone, and `act` counts from
0. The host loads the pictures of that stage's objects, and they behave as they do
there. With `movingTiles`, the stage's tile animations and
colour cycles run too. `steadyColors` lists the colours to leave out of those cycles, each as
palette line × 16 + colour (0 to 63).
Unknown members, coercions and unsupported sources fail. Default settings preserve flat/dry,
unrestricted launches. Explicit runtime factories cannot also own scroll/water
when these settings supply those services.

A keyed host gizmo additionally carries `authoredProperties`, with a `kind` of
`camera-zone`, `music-zone`, `warp` or `stageplay-trigger` and the exact record
fields from `AuthoredObjectProperties`. Common `width`/`height` describe a world
region. Camera bounds/release conditions, stock/owned music, warp link/twoWay and
Stageplay resource/trigger/blocking/once/consume values are typed and validated.
A sprite of the level's own has the kind `creation` and the key `openggf:creation`, with
`width`, `height` and `creationId`, the id of a sprite in `creations` (see below).
A property kind must match its `openggf:` object key. Numeric placements cannot
carry authored properties. Warp links require exactly two distinct stable
placements with matching two-way mode; Stageplay resources must be normalized
relative `.stageplay` paths. Non-blocking playback currently fails explicitly.

## Own sprites and looks

Both baked versions accept two more optional root fields, written only when they hold something:

- `creations` is the level's own sprites: `{"palettes": [...], "creations": [...]}`. A palette
  has a `name` and 16 Genesis `colors`. A sprite has an `id`, a `name`, a `width` and `height`
  from 8 to 128 in steps of 8, a `palette` (0 to 3 for a line of the level, 4 and up for
  `palettes`), `frames`, `animations`, a `hitbox` and a `behaviour`. Each frame is base64 with
  two pixels per byte, high nibble first.
- `looks` is other pictures for characters and objects the game already has, by art key such as
  `playable:sonic`. An entry has optional `colors` and a list of `poses`. A pose names the
  `frame`, its `x`, `y`, `width` and `height`, the `hash` of the game's own picture, and
  `changes`: base64 with three bytes per pixel that differs. The game's own pixels are never
  written.

[Sprite Studio](../../guide/creating/sprite-studio.md) writes both. An exported level is the
easiest way to see a complete example.

The current `.ogfproject` payload metadata retains `settings` plus `campaign`, an
ordered array of relative `.ogfproject` paths. Its assets state retains reserved
imported pattern slots, and keyed object states retain nullable typed properties.
Beside `creations` and `looks`, the payload has `media` (the project's own music and the
files it uses) and `shelf` (saved stamps, favourites, recently used things and locked
placements). These are direct changes to the unpublished format, without migration/version
branches. Project checksums cover all fields. Baked art contains the installed
native patterns, rather than source PNG/YAML paths.
