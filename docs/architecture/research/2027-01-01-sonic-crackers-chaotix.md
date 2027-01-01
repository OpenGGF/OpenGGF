# Sonic Crackers and Knuckles' Chaotix

[Sonic Crackers #1866](https://github.com/OpenGGF/OpenGGF/issues/1866) gives us a
Mega Drive test for the linked players in [Chaotix #1741](https://github.com/OpenGGF/OpenGGF/issues/1741).
We can reuse OpenGGF's map objects, Nemesis and Enigma decoders.
Techno Tower tests linked movement and Speed Slider tests collision paths.
Both games need finer motion precision than our main games use, and
Chaotix adds a segmented link. Crackers and Chaotix now share an angle
calculation. The [retail checks](#both-corners-and-the-path-change)
also reproduce two-corner bends and the indexed 32X picture. We can now
[play Isolated Island 1](#play-knuckles-chaotix) from the
controller alone. This doesn't establish a common source history with
Sonic 1–3 or CD.

## Play Sonic Crackers

Open **Extras → Sonic Crackers → Choose file** in the desktop launcher.
Pick the April prototype as a raw image, ZIP or 7z. A single image and
a small readme can share an archive. The reader checks the cartridge
in memory. It never extracts files to the ROM directory. The launcher
remembers the last choice until you leave the hub. Neither BizHawk nor
32X firmware is required.

**Start** skips the logo and confirms the highlighted title option.
The first two options start Techno Tower with one or two controllers.
When the animated card covers the screen, press Start again. In solo
play the second character follows the first pad after 16 updates.

- **Level select** starts on Rainbow Field. Right selects Electric Field.
  Up selects a side stage in the same column, Speed Slider or Techno
  Tower respectively. Different attraction numbers reuse the stage.
  Some change the palette and music. B returns to the title.
- **In a field**, press Start, then a jump button to enter the attraction.
  While paused, the directional pad moves the pair together. Start resumes.
- **On a side stage**, get closer than 24 pixels, hold a jump button,
  aim and release to throw your partner. A throw upwards from below a
  ledge can lift both characters. To charge a dash, stand still, hold
  Down, press a jump button and release Down.
- **Sound test** starts at $0080. Left and Right change the number by
  one and Up and Down by sixteen. A jump button plays the selected
  program. Try $0081 through $0086. Start returns to the title.

The clock counts 64 updates per displayed second. Reaching the top with
either character or running out of time holds the last view while the
result music plays. The game then opens the other field. See the
[route checks](../validation/levels/crackers-side-stages.md) and
[remaining differences](../../status/known-discrepancies.md#sonic-crackers-preview).
The desktop hub uses your player bindings, music volume, display colours
and live rewind settings. Escape or the controller's Back button returns
to Extras. Hold A, B and C when pressing Start to reset the prototype.

### Play the side stages

[CrackersPlay](../../../src/main/java/com/openggf/tools/crackers/CrackersPlay.java)
also runs the game in a separate window. With no stage argument it
starts at the logo. Supply `speed-slider` or `techno-tower` to start
directly in the stage, optionally with `--two-player`. Add `--silent`
to run without opening a speaker.

Build once with Java 25 from the root of the checkout. These examples
use a Unix classpath.

```sh
python3 tools/testing/maven_queue.py -Dmse=off compile dependency:build-classpath \
  -DincludeScope=runtime -Dmdep.outputFile=target/crackers.cp
play_crackers() {
  java --enable-native-access=ALL-UNNAMED -cp "target/classes:$(cat target/crackers.cp)" \
    com.openggf.tools.crackers.CrackersPlay "$@"
}
play_crackers "/path/to/Crackers.7z"
play_crackers "/path/to/Crackers.gen" speed-slider --two-player
```

On macOS, add `-XstartOnFirstThread` after `java`. The window has its
own fixed bindings and leaves the launcher and saves alone.

| Key | Action |
| --- | --- |
| Arrows and Z, X, C | Move and use A, B, C with player one |
| WASD and Space, F, G | Move and use A, B, C with player two |
| Enter | Start, including on the stage card |
| Backspace | Hold to rewind up to a minute |
| P | Freeze or resume the window. Changing windows also freezes play. |
| R | Restart the stage |
| Tab | Switch between Techno Tower and Speed Slider |
| T | Restart with one or two controllers |
| Home | Reset to the logo |
| Escape | Quit |

### Sound and cartridge data

The loader reads one image in memory. A ZIP or 7z can be up to 8 MiB
with at most 128 members and 8 MiB of declared contents. The picker
doesn't import anything into the stock games library. Raw images or a
single member piped to the tools also work.

[OptionSoundTest](https://github.com/Newpersonhere/scrackers-disasm/blob/61a4bbcbe0f086c9025f5da4ccad52a69561d79b/sonic.asm#L7267-L7369) passes a command byte
to [PlayMusic](https://github.com/Newpersonhere/scrackers-disasm/blob/61a4bbcbe0f086c9025f5da4ccad52a69561d79b/sonic.asm#L4103-L4111). The active program table in the
driver at `$51EC` has six slots, starting at command `$81`.
[Fields](https://github.com/Newpersonhere/scrackers-disasm/blob/61a4bbcbe0f086c9025f5da4ccad52a69561d79b/sonic.asm#L5547-L5576) and [Speed Slider](https://github.com/Newpersonhere/scrackers-disasm/blob/61a4bbcbe0f086c9025f5da4ccad52a69561d79b/sonic.asm#L6606-L6622)
use the first. Techno Tower uses the next four and
[the result](https://github.com/Newpersonhere/scrackers-disasm/blob/61a4bbcbe0f086c9025f5da4ccad52a69561d79b/sonic.asm#L17151-L17171) uses the last. The
[reader](../../../src/main/java/com/openggf/game/crackers/CrackersSoundBank.java)
uses the cartridge's program pointers, envelopes and samples.
The sequencer uses the existing S3-family branch and tempo rules on
its own stream. No other game ROM is needed.

The disassembly also names [unused sounds](https://github.com/Newpersonhere/scrackers-disasm/blob/61a4bbcbe0f086c9025f5da4ccad52a69561d79b/sonic.asm#L19023-L19058)
at `$18000`. The driver's effect lookup at offset `$063A` points to
`$1C000`, which has no usable table here. The game leaves those slots
silent. The sound checks cover playback, stopping and rewind. We haven't
compared the audio waveform against the original hardware.

## Play Knuckles' Chaotix

On desktop, open **Extras → Knuckles' Chaotix → Choose file**. Choose
the Japan/USA or Europe version as a raw 32X image, ZIP or 7z. The
same [reader](../../../src/main/java/com/openggf/game/common/LinkedCartridge.java)
checks both Extras. It keeps the cartridges separate. The launcher
needs no 32X firmware. The [reference recorder](../../../tools/bizhawk/README.md#check-the-32x-link)
does.

This starts **Isolated Island 1** with Knuckles and Mighty, the default
pair in Training. Press Start to drop in. Move right and use jumps to
get past the first vertical spring and the rails. You can climb a wall
by gliding into it, then pressing Up or Down. Either character can
touch the sign.

| Default keyboard | Button | Action |
| --- | --- | --- |
| Enter | Start | Drop in, pause or resume. After the sign, start another attempt. |
| C | C | Jump. Press again in the air and hold to glide. |
| X | B | Hold Mighty nearby, aim and release to throw. At a distance, have him brace. |
| Space | A | Call Mighty back for ten rings. |
| Space + Enter | A + Start | Restart a run. |
| Esc | Back | Return to Extras. |

Both Extras show your [configured buttons](../../guide/playing/controls.md#cartridge-extras)
before you play. The keyboard gets local alternatives for any missing
A, B or C actions. There's no change to the saved settings.

At the sign, the desktop game offers another attempt. The original
returns to the title. The practice run is silent and has no rewind,
save data or second controller. See
the [routes and limits](../validation/levels/chaotix-isolated-island.md)
for the two cartridges.

## Run the check

[CrackersProbe](../../../src/main/java/com/openggf/tools/crackers/CrackersProbe.java)
accepts a raw image on standard input or a file by path, including
ZIP and 7z. It reports counts and fingerprints for the April
prototype and both Chaotix regions. Use the classpath built above.

```sh
java -cp "target/classes:$(cat target/crackers.cp)" com.openggf.tools.crackers.CrackersProbe "/path/to/Crackers.7z"
java -cp "target/classes:$(cat target/crackers.cp)" com.openggf.tools.crackers.CrackersProbe "/path/to/Chaotix.32x"
```

For a multi-image archive, pipe just the member you want.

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

The optional [Java comparison](../../../src/main/java/com/openggf/game/crackers/CrackersMotion.java)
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
first player's pull was 168. The [Java check](../../../src/main/java/com/openggf/game/chaotix/ChaotixLink.java)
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

### Where the first bend comes from

A separate check read the Japan/USA demo on **every** input from 2,994
to 3,004, even when all three lengths were zero. The length check above
misses the moment the corner appears and the moment it clears.
I used the centres at offsets 8 and 12, the foreground
[layout and chunk pointers](https://github.com/sonicretro/chaotix/blob/46300f42849ba83f440d4d7e06e70e5c88bb0674/src/variables.inc#L308-L326)
and the path bit at `+$25`. I compared the result with
[the first corner and its sign](https://github.com/sonicretro/chaotix/blob/46300f42849ba83f440d4d7e06e70e5c88bb0674/src/variables.inc#L723-L725)
at `$FFFCF0`, `$FFFCF2` and `$FFFCF4`.

At input 2,998 both players used the first collision path. The line
from (1,263, 3,049) to (1,304, 3,088) crosses a solid tile.
[`sub_928A54`](https://github.com/sonicretro/chaotix/blob/46300f42849ba83f440d4d7e06e70e5c88bb0674/src/main.asm#L122331-L122440)
tests four points along this line. The second, (1,283, 3,068), hit
mode 3 and shape 1. The [shape mask](https://github.com/sonicretro/chaotix/blob/46300f42849ba83f440d4d7e06e70e5c88bb0674/src/main.asm#L122458-L122495)
allowed that contact and the one 16 pixels to its right. The point 16
pixels below was clear. This picks the tile's bottom left corner at
(1,280, 3,071).

For player centres A and B and corner C,
[`sub_928780`](https://github.com/sonicretro/chaotix/blob/46300f42849ba83f440d4d7e06e70e5c88bb0674/src/main.asm#L121965-L122106)
takes the signed cross product of B − A and C − B. This corner had
sign +1. The cross product was 239, 270 and 197 on inputs 2,998
through 3,000. On 3,001 it fell to 54, below the threshold of 96.
The predicted coordinates and sign matched all eleven observations,
including the clear. This checks one approach to one corner. There
can also be a second corner, and the two players can be on different
paths.

### Both corners and the path change

The [stage check](../../../tools/bizhawk/README.md#check-the-32x-link)
starts at power-on. `chaotix` follows five attract demos. `chaotix-island`
uses the [colour test](https://github.com/sonicretro/chaotix/blob/46300f42849ba83f440d4d7e06e70e5c88bb0674/src/main.asm#L12362-L12382) and Level Select to enter
Isolated Island 1 and hold Right. Both routes use controller input
alone. The island run reaches a vertical wrap and a change of path
that the five demos miss.

[ReadControllers](https://github.com/sonicretro/chaotix/blob/46300f42849ba83f440d4d7e06e70e5c88bb0674/src/main.asm#L7042-L7060)
marks the start of the update. The callback can repeat during one
controller read. Take the first poll for each update counter, require
consecutive counters and check the results at the next poll. Taking one
sample at each display boundary produced six inconsistent observations.
A boundary can fall between the writes to the three segment lengths.

[ChaotixMap](../../../src/main/java/com/openggf/game/chaotix/ChaotixMap.java)
follows the [relative stage index](https://github.com/sonicretro/chaotix/blob/46300f42849ba83f440d4d7e06e70e5c88bb0674/src/main.asm#L88255-L88266)
and the [groups of Enigma streams](https://github.com/sonicretro/chaotix/blob/46300f42849ba83f440d4d7e06e70e5c88bb0674/src/main.asm#L87661-L87725).
The two 1 KiB shape banks, 128×128 block descriptors and foreground
layout matched the game in memory at entry to all six stages in each
region. All 100 selections for the five attractions, five levels and four
times of day decoded in each cartridge, with 25 distinct sets of collision
data. The check covers stored rows even when the mask skips one.
Botanic Base 3 stores 33 rows and wraps at 32.

[ChaotixPair](../../../src/main/java/com/openggf/game/chaotix/ChaotixPair.java)
takes both centres, movement conditions and controller states at each
update. It tracks the pair's focus, both contacts and the last measured
lengths from stage entry. Each check compares the focus before camera
limits, both corners and their signs, three lengths, distance, marker,
angles and both deferred pulls. A character with no deferred pull can
still take a direct change to speed. Those velocity changes and the
player paths themselves need a separate movement check.

| Route | Region | Updates matched | Bent | Two corners | At cap | Both on alternate path |
| --- | --- | ---: | ---: | ---: | ---: | ---: |
| Five demos | Japan/USA | 9,576 | 47 | 0 | 15 | 0 |
| Five demos | Europe | 9,695 | 15 | 0 | 50 | 0 |
| Island | Japan/USA | 1,023 | 29 | 17 | 0 | 285 |
| Island | Europe | 1,048 | 0 | 0 | 0 | 303 |

On the Japan/USA cartridge, Techno Tower input 4,557 produced the
opposite turn at (1,280, 3,008). The two lengths were 44 and 56.
[CalcAngle](https://github.com/sonicretro/chaotix/blob/46300f42849ba83f440d4d7e06e70e5c88bb0674/src/main.asm#L116271-L116337)
gave directions 208 and 88. Crackers shares this angle search and
takes the opposite direction for the partner on a straight band.
Chaotix aims each end at its nearest contact. Both regions later
caught the corner at (896, 1,344) in Marina Madness.

On Island input 3,609, the Japan/USA pair crossed the vertical seam.
The focus moved from Y = 2,046 to Y = 1,024. Sampling unwrapped
positions gave the right length but put the contact 1,024 pixels too
low. [The game moves both players and both live corners together](https://github.com/sonicretro/chaotix/blob/46300f42849ba83f440d4d7e06e70e5c88bb0674/src/main.asm#L32484-L32545).
At 3,610 the corners were (2,560, 1,120) and (2,560, 1,151).
The three legs measured 21, 31 and 42 pixels. The game stored 94.
Both players changed to the alternate path at 3,915 in Japan/USA and
3,897 in Europe. Only the synthetic tests separate the two paths.

### Finding the 32X picture

Yes, for specific frames. In a separate local run I enabled video on
every input without changing the pads. All 1,544 link samples stayed
identical. I compared BizHawk's `32X FB` memory domain after one input
with its displayed RGB picture after the next. For each of the two
128 KiB halves, read the first 224 big-endian words as row offsets
in words. Take 320 bytes per row and group the displayed colours by
nonzero index at the same (X, Y). The European picture has another 16
rows which this check doesn't cover.

For each picture on inputs 2,994–3,003 in both demos, one half had
nonzero indices and exactly one displayed colour per index. At 2,999
in Japan/USA the second half from 2,998 accounted for 8,196 pixels
across 62 indices. Of those pixels, 7,959 used an index seen at 2,997.
All 7,959 retained its colour. The other 237 used new indices.
In Europe all 2,957 nonzero pixels at 2,999 retained their index's
colour from 2,997. The result depends on the scene. At 3,552 in
Europe, 241 pixels used an earlier index with a different colour.

This identifies useful reference frames. It doesn't tell us how the
game builds the sprites, changes palettes or combines the planes in
every priority case.

### Checking every indexed picture

The [Java drawing code](../../../src/main/java/com/openggf/game/chaotix/ChaotixSprites.java)
takes the camera target and live objects as inputs to an isolated
drawing test. It follows [layer order](https://github.com/sonicretro/chaotix/blob/46300f42849ba83f440d4d7e06e70e5c88bb0674/src/main.asm#L898-L1045)
and [piece mappings](https://github.com/sonicretro/chaotix/blob/46300f42849ba83f440d4d7e06e70e5c88bb0674/src/main.asm#L1373-L1651).
It reads the sparse art, palette offsets and frame tables from the
cartridge. The extra inputs for generated pieces and solid shapes are
their offsets and vertices. The comparison never imports game state,
pixels or a list of 32X draw commands into a running game.

The five demos visit Techno Tower, Botanic Base, the Isolated Island
intro, Amazing Arena and Marina Madness. They exercise both span
encodings, scaling and reflection, the HUD and item strips, disappearing
monitors, solid lines and polygons, rotating hands and the striped sky.
The island route checks the separate Training stage.

| Route | Region | New pictures matched | Polls without a new picture | Size |
| --- | --- | ---: | ---: | --- |
| Five demos | Japan/USA | 9,516 | 60 | 320 × 224 |
| Five demos | Europe | 9,687 | 8 | 320 × 240 |
| Island | Japan/USA | 1,023 | 0 | 320 × 224 |
| Island | Europe | 1,048 | 0 | 320 × 240 |

The probe checks the SHA-1 of every completed index plane. It
identifies the page by the game's draw list. Draw count parity alone
selected the wrong page after changing stages. At Europe input 2,923
the next submission had already cleared two rows of the previous
picture. Reading the last poll for each draw avoided that race. At
3,792 the live ring count had dropped to zero while the HUD still showed
41. Reading the [HUD object's own count](https://github.com/sonicretro/chaotix/blob/46300f42849ba83f440d4d7e06e70e5c88bb0674/src/main.asm#L1310-L1372)
preserved that picture.

These 21,274 comparisons cover palette indices, including transparent
pixels. The [island picture check](../validation/levels/chaotix-isolated-island.md#pictures)
also covers the scrolling planes, palette changes and priorities on two
routes. It separates the animation phase from the composite itself.

## What the playable check adds

[CrackersSession](../../../src/main/java/com/openggf/game/crackers/CrackersSession.java)
starts from the two stage headers. In [`loc_89E0`](https://github.com/Newpersonhere/scrackers-disasm/blob/61a4bbcbe0f086c9025f5da4ccad52a69561d79b/sonic.asm#L6685-L6706)
the link measures the distance and sets the camera target before either
player moves. Player one updates first. A throw can therefore move player
two again in the same update. The camera follows the earlier midpoint.
Our usual ground physics would also lose part of the movement before
the next collision check.

The game reuses the decoded levels, palettes, patterns and
[`NativeMenuRaster`](../../../src/main/java/com/openggf/game/competition/NativeMenuRaster.java)
for drawing. The sensors, motion, partner delay, linked player states,
placement responses and sprite lists stay in the Crackers package.
On the straight Speed Slider run the second character changed path seven updates
before the first. A jump reversed their order and took them up the wall at X = 8,531.
Both runs matched the native state and picture checksums. A third run used
the partner to get past the wall. Both centres reached X = 16,200.
The [route matrix](../validation/levels/crackers-side-stages.md) lists the
cases, comparison commands and known gaps.

In Techno Tower the pair climbed to the [summit test](https://github.com/Newpersonhere/scrackers-disasm/blob/61a4bbcbe0f086c9025f5da4ccad52a69561d79b/sonic.asm#L17123-L17151).
Two throws and the springs took them through the tower in 2,812 updates.
The second player reached Y = 135. Either centre with Y less than 143
ends the run before the clock advances or the final sprite list is built.
OpenGGF holds those last sprite positions while applying the new
scroll. [The result wait](https://github.com/Newpersonhere/scrackers-disasm/blob/61a4bbcbe0f086c9025f5da4ccad52a69561d79b/sonic.asm#L17151-L17171) leads to Rainbow
Field. Finishing Speed Slider leads to Electric Field.

[The field loop](https://github.com/Newpersonhere/scrackers-disasm/blob/61a4bbcbe0f086c9025f5da4ccad52a69561d79b/sonic.asm#L5596-L5613) uses the same link, with
[overhead movement](https://github.com/Newpersonhere/scrackers-disasm/blob/61a4bbcbe0f086c9025f5da4ccad52a69561d79b/sonic.asm#L5870-L5971) and [separate camera and colour updates](https://github.com/Newpersonhere/scrackers-disasm/blob/61a4bbcbe0f086c9025f5da4ccad52a69561d79b/sonic.asm#L5980-L6102).
Start opens the pause window. An action button in that window
[loads the attraction](https://github.com/Newpersonhere/scrackers-disasm/blob/61a4bbcbe0f086c9025f5da4ccad52a69561d79b/sonic.asm#L5741-L5806). In Electric Field
that also advances the Tower palette and music. The level selector
[derives the variant from the attraction number](https://github.com/Newpersonhere/scrackers-disasm/blob/61a4bbcbe0f086c9025f5da4ccad52a69561d79b/sonic.asm#L7175-L7196).
The two side stages are the only decoded attractions. Other columns
can reuse Electric Field, and the final column points to an empty mode.

Crackers is a useful test for a separate linked-player implementation.
The shared model already handles the map and graphics. We need the
prototype's own sensors and state transitions to reproduce the runs.
The [32X comparisons](#chaotix-on-32x)
give us a starting point for Chaotix, but the two players there can pull
along different segments of the link.

### Which routines match other games?

I compared the April image with both retail Chaotix images, the project's
Sonic 1 and 2 REV01 images, Sonic 3 & Knuckles and all 70 stage programs
on the USA Sonic CD disc. For each range below, start at every even file
offset in the range and look for the longest identical run of whole words
at any even offset in the other file. Stop at the end of the range or
the first different word. The table gives bytes, with the end address
excluded and a minimum match of eight words. Each column groups files
which gave the same results.

| Sample | April offsets | S1, S2, S3&K and each CD stage | Both Chaotix regions |
| --- | --- | ---: | ---: |
| Nemesis | `$0DC8–$0EF4` | 246 | 22 |
| Enigma | `$105C–$11D2` | 194 | 32 |
| Shape lookup | `$1B3E–$1BF6` | <16 | 34 |
| [Angle](https://github.com/Newpersonhere/scrackers-disasm/blob/61a4bbcbe0f086c9025f5da4ccad52a69561d79b/sonic.asm#L3235-L3301) | `$41AA–$4220` | <16 | 118 |
| Down, right, up, left sensors | `$BF84`, `$C048`, `$C116`, `$C1DA`, end `$C29E` | all <16 | 54, 64, 52, 52 |
| Ground movement | `$CBC0–$CC5C` | <16 | 24 |
| Link and initial response | `$CCCA–$CEF2` | <16 | 36 |

The full 118-byte angle calculation occurs at `$759DC` in both 32X images.
The longer decoder matches in the other games start at `$0DFE` and
`$1110` in Crackers. Changing one address can break a match even when
two routines do the same work. The lengths tell us where to compare
the code. They don't measure how much of an engine we can reuse.

## Scenario Quest

I followed **Scenario Quest → No Save** separately on both cartridges.
[The input script](../../../tools/bizhawk/README.md#check-the-scenario-quest-opening)
starts a new game, runs to the rescue, pauses the lesson and chooses
**A → Leave**. This is a reference for the campaign opening. The desktop
Extra starts at the spin on the first stage of [Training](../validation/levels/chaotix-isolated-island.md#training-and-the-title).

[No Save](https://github.com/sonicretro/chaotix/blob/46300f42849ba83f440d4d7e06e70e5c88bb0674/src/main.asm#L111312-L111340)
selects scene `$58` with [Knuckles and Espio](https://github.com/sonicretro/chaotix/blob/46300f42849ba83f440d4d7e06e70e5c88bb0674/src/main.asm#L16152-L16160).
[PracticeStage](https://github.com/sonicretro/chaotix/blob/46300f42849ba83f440d4d7e06e70e5c88bb0674/src/main.asm#L6966-L6974)
reads the level from [a word cleared on entry](https://github.com/sonicretro/chaotix/blob/46300f42849ba83f440d4d7e06e70e5c88bb0674/src/main.asm#L110293-L110304).
The first map is therefore 6/0/0 (attraction, level, time of day).
Knuckles starts alone. Espio has a player slot but stays off screen
until the rescue.

| Event | Japan/USA display | Europe display |
| --- | ---: | ---: |
| First active poll with Knuckles at (184, 841) | 1,810 | 1,800 |
| Espio first reaches the ground at (3,248, 819) | 3,363 | 2,942 |
| Lesson starts in 6/5/0 | 4,267 | 3,845 |
| After leaving, the game selects 6/1/0 | 5,001 | 5,001 |
| Both players on the ground after the spin | 5,192 | 5,185 |
| Both have moved to the right | 5,551 | 5,551 |

Those are displays from power-on with the same buttons in both regions.
The script presses Start on display 4,900 and A on 5,000. The
[lesson](https://github.com/sonicretro/chaotix/blob/46300f42849ba83f440d4d7e06e70e5c88bb0674/src/main.asm#L83425-L83447)
keeps a copy of the rings. [Leave](https://github.com/sonicretro/chaotix/blob/46300f42849ba83f440d4d7e06e70e5c88bb0674/src/main.asm#L85131-L85151)
[restores the balance and sets level 1](https://github.com/sonicretro/chaotix/blob/46300f42849ba83f440d4d7e06e70e5c88bb0674/src/main.asm#L85079-L85088).
Japan/USA went in and came out with 19 rings and 2,409 on the time
counter. Europe kept 18 and 1,970. After the spin both runs put Knuckles
at (4,024, 813) and Espio at (3,976, 815) before the next Right input.
I repeated the run from power-on. Each region gave the same report
on both attempts. As a control, I tried C (Skip) in place of A. Both
runs failed the check for the return to 6/1/0. These measurements
come from the original game only.

## What to try next

The April prototype now covers the full circuit. The remaining
[map and display limits](../../status/known-discrepancies.md#sonic-crackers-preview)
matter most at the edge of a stage and when a spike scatters all 32 rings.

For [#1741](https://github.com/OpenGGF/OpenGGF/issues/1741), the
[Isolated Island runs](../validation/levels/chaotix-isolated-island.md)
now take both players from the opening spin to the sign. We can share
the ROM readers, decoders, angle calculation and launcher. The movement
and the way the two players pull one another still need their own code.

For [Scenario Quest](#scenario-quest), start with Knuckles on 6/0/0.
Check the solo movement, the rescue and Espio joining the pair before
attempting the lesson or the return to 6/1/0. Training ends at the title
and skips all three maps. Music, sound effects, other teams, the world
entrance, attractions and special stages are still open.
