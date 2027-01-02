# Sonic Crackers and Knuckles' Chaotix

[Sonic Crackers #1866](https://github.com/OpenGGF/OpenGGF/issues/1866) gives us a
Mega Drive test for the linked players in [Chaotix #1741](https://github.com/OpenGGF/OpenGGF/issues/1741).
We can reuse OpenGGF's map objects, Nemesis and Enigma decoders.
Start with Techno Tower for motion and Speed Slider for collision paths.
Both games need finer motion precision than our main games use, and
Chaotix adds a segmented link. The evidence supports investigating them
together. It doesn't establish a common source history with Sonic 1–3 or CD.

## Run the check

[CrackersProbe](../../../src/main/java/com/openggf/tools/crackers/CrackersProbe.java)
accepts one raw image by path or on standard input. It reports counts and
fingerprints, leaves the image untouched and doesn't register a playable game.

```sh
python3 tools/testing/maven_queue.py -Dmse=off compile
java -cp target/classes com.openggf.tools.crackers.CrackersProbe "/path/to/Crackers.gen"
java -cp target/classes com.openggf.tools.crackers.CrackersProbe "/path/to/Chaotix.32x"
```

For an archive, name the entry explicitly so only one image goes down the pipe.

```sh
7z x -so -- "/path/to/Crackers.7z" "Sonic and Crackers (Beta).gen" |
  java -cp target/classes com.openggf.tools.crackers.CrackersProbe -
```

The probe checks size, CRC32 and SHA-1 against the No-Intro entries for
[Crackers](https://github.com/libretro/libretro-database/blob/ebd053693daaf0b355afad39ef9a0d4d0c892f2f/metadat/no-intro/Sega%20-%20Mega%20Drive%20-%20Genesis.dat#L13034-L13037)
and [Chaotix](https://github.com/libretro/libretro-database/blob/ebd053693daaf0b355afad39ef9a0d4d0c892f2f/metadat/no-intro/Sega%20-%2032X.dat#L111-L123)
before following pointers. The April prototype says `SONIC STUDIUM` and
[declares a 2 MiB ROM](https://github.com/Newpersonhere/scrackers-disasm/blob/61a4bbcbe0f086c9025f5da4ccad52a69561d79b/sonic.asm#L42-L50).
The verified image is 1 MiB (`7FADA88D`). For a 2 MiB input the probe checks
only the first MiB and ignores the rest, since the [original overdump](https://hiddenpalace.org/Sonic_Crackers_%28Apr_1%2C_1994_prototype%29)
contains unrelated material. Both 3 MiB [Chaotix releases](https://github.com/libretro/libretro-database/blob/ebd053693daaf0b355afad39ef9a0d4d0c892f2f/metadat/no-intro/Sega%20-%2032X.dat#L111-L123)
use the [fixed bank base of $880000](https://github.com/sonicretro/chaotix/blob/46300f42849ba83f440d4d7e06e70e5c88bb0674/src/md.inc#L25).

### What the disassemblies can verify

The [Crackers build](https://github.com/Newpersonhere/scrackers-disasm/blob/61a4bbcbe0f086c9025f5da4ccad52a69561d79b/build.bat)
uses ASM68K. Its [comparison script](https://github.com/Newpersonhere/scrackers-disasm/blob/61a4bbcbe0f086c9025f5da4ccad52a69561d79b/chkbitperfect.bat)
uses `sc.bin` as the reference. The Git blob hash of the local 1 MiB image
matched that reference. The [Chaotix build](https://github.com/sonicretro/chaotix/blob/46300f42849ba83f440d4d7e06e70e5c88bb0674/make.bat)
has 68000 and Z80 source. The [authors](https://github.com/sonicretro/chaotix/blob/46300f42849ba83f440d4d7e06e70e5c88bb0674/README.md)
describe PWM as the only buildable SH-2 code. A matching image can still
contain binary inputs. The measurements below use the
two verified retail images. I haven't rebuilt a whole game.

I assembled the relevant code separately with SN 68k 2.53 and the
Crackers build options. The 1,172 bytes from [`sub_CBC0` through the
pull table](https://github.com/Newpersonhere/scrackers-disasm/blob/61a4bbcbe0f086c9025f5da4ccad52a69561d79b/sonic.asm#L13500-L14069) matched the local image at
`$CBC0`. The four external references used their labelled ROM addresses.
The two sine routines, including their tables, assembled to identical
662-byte sequences. These are checks of the selected routines only.

### Regional offsets

The releases have the same header serial, `GM MK-84503-00`. These are
file offsets verified against both images. The disassembly labels refer
to Japan/USA.

| Chaotix | CRC32 | Sine data | Profiles | Ground projection | Pull table |
| --- | --- | --- | --- | --- | --- |
| Japan/USA | `D0B0B842` | `$7575C` | `$22C000` | `$B6DE` | `$11B06` |
| Europe | `41D63572` | `$7575C` | `$22C000` | `$B718` | `$11B18` |

The [link routine](https://github.com/sonicretro/chaotix/blob/46300f42849ba83f440d4d7e06e70e5c88bb0674/src/main.asm#L32563-L32566)
selects its table with a PC-relative address at `$112CA` or `$112DC`.
The table has the same bytes in both regions. Adding `$12` to every
Japan/USA address would miss the ground projection, which moves by `$3A`.
Both copies of the 662-byte sine routine and table match the assembled code.

## Stage data

The [stage headers](https://github.com/Newpersonhere/scrackers-disasm/blob/61a4bbcbe0f086c9025f5da4ccad52a69561d79b/sonic.asm#L8177-L8268) point to separate Nemesis art and Enigma
maps for each plane. [`DecEniMapLocs`](https://github.com/Newpersonhere/scrackers-disasm/blob/61a4bbcbe0f086c9025f5da4ccad52a69561d79b/sonic.asm#L8299-L8324)
adds the plane's pattern base only to the 16×16 descriptors. OpenGGF
calls those [chunks](../../../src/main/java/com/openggf/level/Chunk.java)
and calls the 128×128 groups [blocks](../../../src/main/java/com/openggf/level/Block.java).
Each decoded layout byte selects one block, including ID zero.

The foreground model fits the 8×8 grid of 16×16 chunks used in
[Sonic 2](../../../src/main/java/com/openggf/game/sonic2/Sonic2Level.java) and
[3 & Knuckles](../../../src/main/java/com/openggf/game/sonic3k/Sonic3kLevel.java).
[Sonic 1](../../../src/main/java/com/openggf/game/sonic1/Sonic1Level.java) and
[CD](../../../src/main/java/com/openggf/game/soniccd/level/CdLevel.java) group 16×16 chunks into
256×256 blocks. Even in Sonic 2, [`Find_Tile`](https://github.com/sonicretro/s2disasm/blob/34fc7f130a96db171e1a1c43e28e0bad81cd6ca7/s2.asm#L43366-L43397)
assumes a particular layout stride. [Crackers `sub_1BF6`](https://github.com/Newpersonhere/scrackers-disasm/blob/61a4bbcbe0f086c9025f5da4ccad52a69561d79b/sonic.asm#L2731-L2749)
reads the shift and both map pointers from the active plane.

| April ROM | Stored layout (blocks) | 128×128 blocks | 16×16 chunks | 8×8 patterns |
| --- | ---: | ---: | ---: | ---: |
| Speed Slider foreground | 128×12 | 230 | 759 | 755 |
| Speed Slider background | 4×8 | 7 | 88 | 192 |
| Techno Tower foreground | 16×32 | 183 | 458 | 303 |
| Techno Tower background | 16×24 | 32 | 319 | 363 |

Two details matter for reading the tables safely.

* [`sub_9E84`](https://github.com/Newpersonhere/scrackers-disasm/blob/61a4bbcbe0f086c9025f5da4ccad52a69561d79b/sonic.asm#L8440-L8481) derives the row shift from the first
  dimension. The header's height can exceed the stored rows. Count the
  decoded bytes and use the stride to find the last row.
* Bounding every stream at the next pointer failed on Techno Tower's
  background. Four bits remain at the last three-bit Nemesis code.
  [NemesisReader](../../../src/main/java/com/openggf/data/compression/NemesisReader.java)
  needs an eight-bit prefix, so the tool allows one byte of lookahead into
  the ROM for art. Each Enigma stream ends at its own boundary.

### Collision paths

[`sub_9DA2`](https://github.com/Newpersonhere/scrackers-disasm/blob/61a4bbcbe0f086c9025f5da4ccad52a69561d79b/sonic.asm#L8330-L8346) copies two 1,024-byte banks.
[`sub_1B3E`](https://github.com/Newpersonhere/scrackers-disasm/blob/61a4bbcbe0f086c9025f5da4ccad52a69561d79b/sonic.asm#L2638-L2693) pairs the first with bits 15–14 and
the second with bits 13–12. [ChunkDesc](../../../src/main/java/com/openggf/level/ChunkDesc.java)
calls the lower pair primary. The loader preserves each descriptor word
and swaps the shape banks when constructing the chunk.

In Speed Slider, 51 of 528 distinct chunk IDs used by the foreground
select different shape IDs between banks. The two mode fields differ
at 3,987 placements. In Techno Tower the corresponding counts are 0 of
298 and 0 placements. These counts cover the stored map, including empty
cells. They don't measure which tiles either player actually touches.

### Why shape IDs matter

There's a stronger link between the games than matching block sizes.
[Crackers `sub_1B3E`](https://github.com/Newpersonhere/scrackers-disasm/blob/61a4bbcbe0f086c9025f5da4ccad52a69561d79b/sonic.asm#L2638-L2693) and
[Chaotix `sub_8F5384`](https://github.com/sonicretro/chaotix/blob/46300f42849ba83f440d4d7e06e70e5c88bb0674/src/main.asm#L115717-L115775)
both select a bank, read a shape ID, then toggle a flip bit for IDs
`$F0`–`$FF`. Even IDs toggle X and odd IDs toggle Y. Chaotix also
[remaps mode 2 by attraction](https://github.com/sonicretro/chaotix/blob/46300f42849ba83f440d4d7e06e70e5c88bb0674/src/main.asm#L116099-L116129).
[Sonic 2 `FindFloor`](https://github.com/sonicretro/s2disasm/blob/34fc7f130a96db171e1a1c43e28e0bad81cd6ca7/s2.asm#L43414-L43471)
tests a solidity bit and uses the descriptor flips directly.

That rule matters at four Speed Slider placements, all at Y = 1,104.
At X = 4,896 and 4,944 the second bank selects shape `$FF`. At X = 5,536
and 5,584 the first bank does. The other bank selects `$02` at each.
Those two shapes have identical profiles and angle, so merging them by
contents would lose the vertical flip. Techno Tower has no such placements.

To compare raw profiles, group each shape's two 16-byte records with its
angle and count each distinct tuple once. Exclude tuples with one constant
value across all 32 profile bytes. Of 46 remaining Crackers tuples, 21
also occur among Chaotix's 113. Neither set has an exact match in
[Sonic 2's tables](https://github.com/sonicretro/s2disasm/blob/34fc7f130a96db171e1a1c43e28e0bad81cd6ca7/s2.asm#L90280-L90283).
This tests byte compatibility only. For instance, [Crackers `sub_BF84`](https://github.com/Newpersonhere/scrackers-disasm/blob/61a4bbcbe0f086c9025f5da4ccad52a69561d79b/sonic.asm#L12072-L12114)
treats a vertical sample of 16 as a reason to look below and zero as a
reason to look above. Sonic 2 uses a different convention.

The profile SHA-1 covers the two arrays in ROM order and the angle table,
8,448 bytes in total. The [Crackers tables](https://github.com/Newpersonhere/scrackers-disasm/blob/61a4bbcbe0f086c9025f5da4ccad52a69561d79b/sonic.asm#L3004-L3012)
start at `$1E14` (`D3CF548E56BB8E1A3F2918AD78DD72A2849075E9`).
[Chaotix's `unk_92C000`](https://github.com/sonicretro/chaotix/blob/46300f42849ba83f440d4d7e06e70e5c88bb0674/src/main.asm#L134271-L134275)
starts at file offset `$22C000` under its [bank 2 mapping](https://github.com/sonicretro/chaotix/blob/46300f42849ba83f440d4d7e06e70e5c88bb0674/README.md).
The source tables and both 32X images give `C846FCB39BAB75DF978F922FD681DEF2F8B2DB40`.

## Player movement

[Crackers `sub_CBC0`](https://github.com/Newpersonhere/scrackers-disasm/blob/61a4bbcbe0f086c9025f5da4ccad52a69561d79b/sonic.asm#L13500-L13531) and
[Chaotix `ObjPlayer_UpdateGroundPos`](https://github.com/sonicretro/chaotix/blob/46300f42849ba83f440d4d7e06e70e5c88bb0674/src/main.asm#L18847-L18883)
use the same 320 signed sine words, including the 64 extra words for
cosine. All three images and both disassemblies
([`word_3F2A`](https://github.com/Newpersonhere/scrackers-disasm/blob/61a4bbcbe0f086c9025f5da4ccad52a69561d79b/sonic.asm#L3019-L3232), [`word_8F575C`](https://github.com/sonicretro/chaotix/blob/46300f42849ba83f440d4d7e06e70e5c88bb0674/src/main.asm#L116215-L116266))
agree word for word. The big-endian table CRC32 is `8B200997`.

With 8.8 ground speed, both multiply by a sample peaking at `$4000` and
shift right six bits for 16.16 velocity. OpenGGF's
[`calculateXYFromGSpeed`](../../../src/main/java/com/openggf/sprites/managers/PlayableSpriteMovement.java)
uses a peak of `$100` and shifts right eight for 8.8 velocity. At six
pixels per frame, 252 of 256 angles differ on at least one axis. The
largest component difference is 2,904 units of 1/65,536 pixel per frame.
This isolates projection before adding other motion, pull or collision.

[Crackers](https://github.com/Newpersonhere/scrackers-disasm/blob/61a4bbcbe0f086c9025f5da4ccad52a69561d79b/sonic.asm#L6693-L6699) and [Chaotix](https://github.com/sonicretro/chaotix/blob/46300f42849ba83f440d4d7e06e70e5c88bb0674/src/main.asm#L7050-L7058) update the link
before the players. The [prototype](https://github.com/Newpersonhere/scrackers-disasm/blob/61a4bbcbe0f086c9025f5da4ccad52a69561d79b/sonic.asm#L13618-L13664) uses straight-line
distance with a [pull table](https://github.com/Newpersonhere/scrackers-disasm/blob/61a4bbcbe0f086c9025f5da4ccad52a69561d79b/sonic.asm#L13938-L13945) spanning 128–255 pixels.
[Chaotix](https://github.com/sonicretro/chaotix/blob/46300f42849ba83f440d4d7e06e70e5c88bb0674/src/main.asm#L32563-L32624) can sum several segments around a corner.
Its [default table](https://github.com/sonicretro/chaotix/blob/46300f42849ba83f440d4d7e06e70e5c88bb0674/src/main.asm#L33483-L33490) spans 100–175 pixels.
Both games [scale the selected byte](https://github.com/sonicretro/chaotix/blob/46300f42849ba83f440d4d7e06e70e5c88bb0674/src/main.asm#L32611-L32629)
by adding one and shifting left three bits before applying a response.
[Chaotix caps the index](https://github.com/sonicretro/chaotix/blob/46300f42849ba83f440d4d7e06e70e5c88bb0674/src/main.asm#L33628-L33639)
at 75, even though the table has four more bytes at the end.

## Native check

The [BizHawk commands](../../../tools/bizhawk/README.md#compare-crackers-and-chaotix-in-bizhawk)
start each route from power-on in stock 2.11 with Genesis Plus GX. A
fresh Start press dismisses the [stage title](https://github.com/Newpersonhere/scrackers-disasm/blob/61a4bbcbe0f086c9025f5da4ccad52a69561d79b/sonic.asm#L18241-L18269).
Without it I got one player update and what looked like a stalled core.

Compare the two 1 KiB banks at `$FF0200` followed by the map bytes from
the foreground chunk pointer at `$FFCA08` up to the first free byte
given by `$FFFBC2`. Each plane contributes its chunks, blocks and layout,
foreground first. Java writes the descriptors back out as big-endian words
from the decoded model. These hashes exclude art and the profile arrays.

| Stage | Bytes | SHA-1 from Java and native RAM |
| --- | ---: | --- |
| Techno Tower | 36,680 | `9E3C79464080D75B29D1FC521790FE130677DB15` |
| Speed Slider | 40,728 | `396F1FDF9EA5AF893D72D22B8EA869F020200D0C` |

The input index starts at zero and counts every controller sample, including
lag. Each row shows the distance saved by the link and both raw 8.8 pull
words after that input. All three routes hold Right on player one.

| Route | Input | Distance (px) | P1 | P2 |
| --- | ---: | ---: | ---: | ---: |
| Techno Tower, idle second pad | 372 | 128 | 8 | 0 |
| Speed Slider, CPU partner | 612 | 132 | 72 | 0 |
| Techno Tower, second pad holds Left | 366 | 128 | 8 | 8 |
| Same run at the cap | 495 | 255 | 2,040 | 2,040 |

[The link calculation](https://github.com/Newpersonhere/scrackers-disasm/blob/61a4bbcbe0f086c9025f5da4ccad52a69561d79b/sonic.asm#L13657-L13686)
stores distance before clamping. Index the table by distance minus
128, capped at 127. The magnitude is zero below the threshold and
`(entry + 1) << 3` otherwise. The opposed run reached 269 pixels
with the same 2,040 pull. The cap also corrects player one's position.

For the idle-pad run I also checked the call boundary at `$CCCA` and
`$A178`. The player pointers are at `$FFD862` and `$FFD864`. On input
372 the link changed the distance at `$FFFAE0` from 125 to 128. Player
one's pull at `+$2E` became 8. Player two's ground speed at `+$2C`
went from 0 to 7, then back to 0 in the player update. An end-of-input
sample alone misses that impulse. Player one's Y advanced by 100 units
of 1/65,536 pixel. Repeating the two non-opposed routes without execute
callbacks preserved the sampled end-of-input player fields.

### Movement arithmetic

The optional [Java comparison](../../../src/main/java/com/openggf/tools/crackers/CrackersMotion.java)
takes each player's arguments at `$CBC0` and checks the change in X and Y
at `$CC5A`, before any subsequent collision adjustment. The
[ground routine](https://github.com/Newpersonhere/scrackers-disasm/blob/61a4bbcbe0f086c9025f5da4ccad52a69561d79b/sonic.asm#L13500-L13565)
skips the pull when ground speed is zero or when ground projection cancels
existing motion, then clamps each axis to ±16 pixels per frame.

| Route | Matched calls | Calls using bits below 8.8 |
| --- | ---: | ---: |
| Techno Tower, idle second pad | 832 | 302 |
| Speed Slider, CPU partner | 772 | 334 |
| Techno Tower, opposing inputs | 832 | 728 |

A check using only the start and end of each player update also included
floor corrections. Watching the routine boundaries isolates the arithmetic.
The test doesn't predict inputs, acceleration, partner decisions or terrain.

### Chaotix on 32X

Stock BizHawk 2.11 [PicoDrive requires three BIOS files](https://github.com/TASEmulators/BizHawk/blob/2.11/src/BizHawk.Emulation.Cores/Consoles/Sega/PicoDrive/PicoDrive.cs#L35-L45)
for deterministic runs. Without them the game booted, but the initial
timing differed. For example, Japan/USA's first stretch occurred on input
2,465 without the BIOS files and 2,769 with them. The probe requires
deterministic mode. The following results all use the verified firmware.

Hold Start on inputs 100–102, then leave both controllers alone through
input 3,599. In the first [demo scene](https://github.com/sonicretro/chaotix/blob/46300f42849ba83f440d4d7e06e70e5c88bb0674/src/main.asm#L4166-L4201)
(`$38`, attraction 3, level 2), the probe reads the
[three segment lengths, distance and marker](https://github.com/sonicretro/chaotix/blob/46300f42849ba83f440d4d7e06e70e5c88bb0674/src/variables.inc#L709-L713)
after each input with both players present and a nonzero link. PicoDrive
exposes RAM and the 32X framebuffer here, but no execute callbacks.
This checks end-of-input state only.

| Region | Samples | First stretch | Samples with a bend | At the cap |
| --- | ---: | ---: | ---: | ---: |
| Japan/USA (NTSC) | 512 | 2,769 | 2 | 0 |
| Europe (PAL) | 1,032 | 2,701 | 0 | 19 |

Both first stretches measured 105 pixels. The marker was 21 and the
first player's pull was 168. The [Java check](../../../src/main/java/com/openggf/tools/crackers/ChaotixLink.java)
matched the stored distance and marker for all 1,544 samples. Two
differences from the prototype matter for a future implementation.

* At input 2,999 in Japan/USA the [two segments](https://github.com/sonicretro/chaotix/blob/46300f42849ba83f440d4d7e06e70e5c88bb0674/src/main.asm#L32586-L32616)
  measured 27 and 29 pixels. The game stored 56. One input later
  they measured 24 and 36, with 60 stored.
* At input 3,552 in Europe a single segment measured 184 pixels. The
  [cap routine](https://github.com/sonicretro/chaotix/blob/46300f42849ba83f440d4d7e06e70e5c88bb0674/src/main.asm#L33628-L33639) wrote 175
  back to the distance and set the marker to `$FFFF`. Both pulls were
  2,048. Crackers keeps the original distance in its corresponding field.

The movement calculation also differs. [Chaotix](https://github.com/sonicretro/chaotix/blob/46300f42849ba83f440d4d7e06e70e5c88bb0674/src/main.asm#L18847-L18921)
can raise ground speed to `$500` before projection and uses a
parameter for the component limit. The fixed ±16 check above applies
only to Crackers.

## What to try next

Keep the current decoders and map objects. Use the 16.16 calculation
to test how both players respond around the first stretch, starting with
the idle partner's ground speed. Check a Speed Slider sensor crossing
against both paths before sharing the collision response. These measurements cover the two side-scrolling
stages, excluding the overhead fields.

For [#1741](https://github.com/OpenGGF/OpenGGF/issues/1741), work out
how the game chooses and releases the bend point and check the [32X sprite layer](https://github.com/sonicretro/chaotix/blob/46300f42849ba83f440d4d7e06e70e5c88bb0674/README.md)
against a reference frame. PWM and special stages need separate work.
Neither result justifies a launcher entry yet.
