# Build a ROM-art remix

This source-first guide follows the maintained
[`sample-rom-art-remix`](../../../src/test/resources/mods/sample-rom-art-remix-src/README.md)
project. It builds a small additive Sonic 2 patch whose object displays Tails' two
flight frames without putting those graphics, mappings, or DPLCs in the mod jar.
The engine reads the bounded inputs from the player's own ROM only when gameplay
launches.

Build OpenGGF before the sample so both artifacts expected by the scripts exist:

```powershell
python tools/testing/maven_queue.py -Dmse=off -DskipTests package
$out = Join-Path $PWD ("target/sample-remix-" + [guid]::NewGuid())
& .\src\test\resources\mods\sample-rom-art-remix-src\build.ps1 `
  (Resolve-Path "target/OpenGGF-0.8.prerelease.jar") `
  (Resolve-Path "target/OpenGGF-0.8.prerelease-openggf-mod-sdk.jar") `
  $out
```

The project targets the Mod API range `>=0.7.0 <0.8.0`, whose
surface includes ROM-art intake. Start from the checked-in source rather than copying a built jar;
its registration, object, level source, build scripts, and package checks are all
part of the maintained example.

## 1. Register the object and zone

`RomArtRemixMod` makes three transactional contributions: the display
object, its ROM-art request, and a zone inserted after EHZ2. The relevant shape is:

```java
context.registerObject("tails-flight-art",
        (spawn, registry) -> new TailsFlightArtObject(spawn));
context.registerRomObjectArt("tails-flight", new RomArtRequest(
        0x64320, RomArtCompression.UNCOMPRESSED, 0xB8C0,
        0x739E2, 0x7446C, 0, 1));
context.registerZone(ModZoneContribution.singleAct("rom-art-gallery",
        new BakedLevelRef("levels/rom-art-gallery/level.json"), "ehz2", null, false));
```

Registration remains inside `ModContext`; the engine assigns the owner and
namespaces both local keys. The object obtains the prepared renderer by its owned
`tails-flight` key rather than reading the ROM or opening files itself.

## 2. Keep the request Sonic 2-only

`registerRomObjectArt` is accepted only for an additive patch declaring
`baseGame: s2`. Standalone games and patches for another base game fail
registration. Registration happens before a player's ROM is open, so the engine
can validate the request only against its static Sonic 2 address bounds at this
stage. Actual byte reads and format parsing remain launch-time work.

This separation is deliberate: the source project can compile, package, and pass
catalog validation without possessing a ROM, while a gameplay launch still fails
with an owner-attributed diagnostic if the supplied Sonic 2 image cannot satisfy
the request.

## 3. Request the bounded ROM window

Every field in `RomArtRequest` contributes to the allocation and parsing boundary:

| Field | Sample value | Contract |
| --- | ---: | --- |
| `artAddress` | `0x64320` | Start of the uncompressed Tails pattern bytes. |
| `compression` | `UNCOMPRESSED` | Decoder selected for the art window. |
| `uncompressedByteSize` | `0xB8C0` | Positive multiple of 32 for uncompressed Genesis patterns. |
| `mappingAddress` | `0x739E2` | Start of the bounded Sonic 2 mapping table. |
| `dplcAddress` | `0x7446C` | Start of the player-format DPLC table; `0` means no DPLC flattening. |
| `paletteLine` | `0` | Genesis palette line index, restricted to `0` through `3`. |
| `bankSize` | `1` | Positive static-sheet bank count. |

The address literals correspond to the Sonic 2 Tails art, mappings, and DPLC
constants. For a different stock object, find the correct labels and compression
with `RomOffsetFinder --game s2`; do not widen the request speculatively. Sheet
patterns, frames, and pieces remain subject to `ModInputLimits` after decoding.

## 4. Materialize only at launch

When the patched game launches, `ModBackedGamePatch` asks the ROM-art materializer
to read the player's active Sonic 2 data source. It decodes the requested art,
parses the mapping frames, parses the optional player DPLC table, and applies the
static DPLC flattener. The result is an in-memory `ObjectSpriteSheet` served through
the ordinary object-art provider.

No ROM-derived sheet is written to disk, added to a cache, or persisted in a save.
The mod package contains only its original Java bytecode, metadata, and baked level
data. This launch-memory boundary is what makes the example redistributable.

## 5. Preserve mapping and DPLC frame order

Mapping frame `N` pairs with DPLC frame `N`. The materializer preserves the ROM
table order while flattening the dynamic tile loads into a static sheet; never sort,
deduplicate, or renumber one table independently of the other. In this sample,
frames 94 and 95 are the two Sonic 2 Tails flight poses, so the materialized sheet
must contain more than 95 frames.

Sonic 2 palette line 0 is Pal_SonicTails, shared by Sonic and Tails, so the
sample works with the default Sonic team. A Knuckles-main lock-on changes line
0 indices 2-5 and may recolour borrowed Tails art.

For Sonic 2 patch zones, the host supplies active ROM palette line 0 after the
creator level is decoded; creator-owned lines 1 through 3 remain unchanged. This
keeps the shared Sonic/Tails colors accurate without making palette bytes part of
the mod.

## 6. Check the decoded pictures

If Tails is blank, inspect frames 94 and 95. Both need at least one
`SpriteMappingPiece`. The first piece in each should select palette 0.
Check that every mapped set of tiles has at least one non-zero pixel.
Blank tiles can point to a wrong address or to mappings and DPLCs that
don't match. Once the tiles look right, watch the object in play to check
it switches between the two poses.

## 7. Keep object animation rewind-safe

`TailsFlightArtObject` stores `animTick` as a non-final instance scalar. Each update
increments it modulo eight and chooses frame `94 + animTick / 4`, yielding four
ticks per flight pose. The object implements `ModRewindRecreatable`, so recreation
uses the same mod classloader and object identity path as the live instance.

The engine captures `animTick` during rewind. In a test, start at tick 0
on frame 94, advance five updates and look for frame 95. Rewind to the start.
Check the object's reference, frame 94 and tick 0, then replay. Keep `animTick`
as a mutable field on each object so that it can be restored.

## 8. Inspect the redistributable package

After building, inspect the jar itself rather than trusting the source tree:

```powershell
jar tf (Join-Path $out "target/sample-rom-art-remix-mod.jar")
```

The listing may contain the mod manifest, classes, and baked level binaries. It
must not contain a `.gen` ROM or an `art/tails-flight.ggfs` baked copy of the
borrowed sheet. `TestSampleModsPackage` builds and validates the sample.
To check more than the package, play Sonic 2 with your own World REV01 ROM.
Finish Emerald Hill Act 2. In the new zone, check that the object alternates
the two Tails frames. Rewind, release and check the same frames again.
If a picture is missing, compare the tile requests with
[the ROM window](#3-request-the-bounded-rom-window) before changing the palette.
