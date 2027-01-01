# Sonic Crackers fields and side stages

The [desktop extra and standalone window](../../research/2027-01-01-sonic-crackers-chaotix.md#play-sonic-crackers)
use the same verified April prototype (1 MiB, CRC32 `7FADA88D`), a fixed
pair at 320 × 224 and the game's own menus. A second pad controls the
partner in two-player mode. In solo play the partner follows after 16
updates. No save, emulator state or recording starts a route.

The initial [side stage comparison](https://github.com/OpenGGF/OpenGGF/commit/873f3121fc9f933f0f0751bbfef7e51132efff7c)
for [#1866](https://github.com/OpenGGF/OpenGGF/issues/1866) started at
the stage headers. On 2027-01-01 I ran those checks again on the
[cartridge implementation](https://github.com/OpenGGF/OpenGGF/commit/6409580bc21aa8c734b22cf99f71507224f2b310),
added a Speed Slider crossing and compared the full cartridge from the logo.
Both entry points still use the same level update.

## The whole cartridge

Run [the screen checks](../../../../tools/bizhawk/README.md#check-the-whole-crackers-cartridge)
with BizHawk 2.11 and Genesis Plus GX. The [Java runner](../../../../tools/bizhawk/CrackersScreens.java)
supplies controller presses and expected RGB checksums. The core never
supplies state to Java. The input numbers in the runner include native
load times. The game itself advances from one poll to the next.

All 60,480 completed pictures across the 13 runs matched. Some runs
share the same opening. These counts include those repeated pictures.
They cover the game at 320 × 224 before the launcher's prompt overlays.

| Route | Pictures | What changed during the run |
| --- | ---: | --- |
| `option` | 99 | Skip part of the logo, choose the sound test, change both digits, return to the title. |
| `rainbow` | 2,275 | Walk, reverse, hold action, reach the scroll limits, pause, resume, exit to Speed Slider. |
| `electric` | 2,291 | Repeat the route with Electric Field's two flash scripts and enter Techno Tower. |
| `pause` | 248 | Move the pair in the Tower pause window, restore the art, continue playing. |
| `slider-time` | 4,713 | All 3,840 timed updates, the result wait and the next field. |
| `tower-time` | 12,386 | All 11,520 timed updates, the result wait and the next field. |
| `tower-1` through `tower-5` | 2,614 | Play all five menu rows. Row 4 uses the initial palette and row 5 repeats row 1. |
| `circuit` | 17,927 | Play both timers in the same session. Visit Rainbow then Electric and return to Tower with the next palette. |
| `pair` | 17,927 | Repeat the circuit with two players. Hold Right on both pads in Speed Slider and land below the drawn map. |

**Partial displays.** With `--with-transitions`, 62,329 of 62,694
pictures matched. The mismatches were one change of selector column,
309 card pictures and 55 pictures during pause window changes. For
example, one display has new labels below the old column. A horizontal
strip of the card can change halfway across the screen. The renderer
draws a complete picture in one pass. The extended check reports the
first difference and exits with an error for each affected route.

**Display clock.** The tether uses the low bit of the count advanced by
[the field](https://github.com/Newpersonhere/scrackers-disasm/blob/61a4bbcbe0f086c9025f5da4ccad52a69561d79b/sonic.asm#L5705-L5722) or [the stage](https://github.com/Newpersonhere/scrackers-disasm/blob/61a4bbcbe0f086c9025f5da4ccad52a69561d79b/sonic.asm#L6800-L6821).
Counting only stage updates misplaced the stars as the card lifted.
[The cover](https://github.com/Newpersonhere/scrackers-disasm/blob/61a4bbcbe0f086c9025f5da4ccad52a69561d79b/sonic.asm#L18196-L18234) ends with a wait. The players
move once, then [the reveal](https://github.com/Newpersonhere/scrackers-disasm/blob/61a4bbcbe0f086c9025f5da4ccad52a69561d79b/sonic.asm#L18241-L18269) waits for Start.
A different palette and music selection can change the phase at entry.
The observed phase of the alternate Tower loads and the direct handoff
to Electric Field is preserved across those waits. This accounts for
visible alternation without modelling the duration of each load.

On closing a side-stage pause [the restore](https://github.com/Newpersonhere/scrackers-disasm/blob/61a4bbcbe0f086c9025f5da4ccad52a69561d79b/sonic.asm#L18033-L18047)
and the [next update](https://github.com/Newpersonhere/scrackers-disasm/blob/61a4bbcbe0f086c9025f5da4ccad52a69561d79b/sonic.asm#L6685-L6706) span two displays. A pad
change on the second display was absent from the native poll. Advancing
once per display moved the pair an update ahead. The pending sample
now survives rewind. Field movement resumes without that extra wait.

## Native comparisons

Follow the [probe and replay commands](../../../../tools/bizhawk/README.md#check-both-players-from-the-start-of-the-stage)
in the same checkout. Use BizHawk 2.11 with Genesis Plus GX. Each
[controller script](../../../../tools/bizhawk/CrackersLinkProbe.cs) ran
twice from power-on. The two observation files for each route were
byte-identical. Only the first two columns supply input to
[CrackersPlay](../../../../src/main/java/com/openggf/tools/crackers/CrackersPlay.java).
The [comparison](../../../../src/main/java/com/openggf/game/crackers/CrackersComparison.java)
checks both players, the tether distance, both cameras, the stage end,
ring count and motion checksum, and a checksum of each 320 × 224 RGB
picture. The last column below gives the final picture checksum in hex.
A hash match checks the composed view at that update. It cannot certify
unvisited paths or exclude hash collisions.

All fourteen runs below passed, 32,480 gameplay updates and as many picture
checksums, with no skips. The update numbers start at zero. They exclude
the menus and title, unlike the input numbers in the
[power-on check](../../research/2027-01-01-sonic-crackers-chaotix.md#native-check).

| Route | Stage | Pads | Updates | What the run exercised | Final RGB |
| --- | --- | ---: | ---: | --- | --- |
| `techno-tower` | Techno Tower | 2 | 1,266 | Second pad idle. First pull at 58. | `0CBC4DBD` |
| `opposed` | Techno Tower | 2 | 1,266 | Run apart. Reach the cap at 181. | `67F90E71` |
| `jump` | Techno Tower | 2 | 1,266 | First player jumps at 46 and lands. | `925744D9` |
| `pass` | Techno Tower | 2 | 786 | First player picks up the second at 34 and throws. | `5B0C1E71` |
| `return` | Techno Tower | 2 | 466 | Second player picks up the first at 156 and throws. | `D0325649` |
| `charge` | Techno Tower | 2 | 786 | Charge at 46, release at 66. | `8C59FA01` |
| `solo` | Techno Tower | 1 | 786 | Jump at 114 with the delayed partner. | `E66327CB` |
| `climb` | Techno Tower | 2 | 2,812 | Bends, ledges, springs, two throws and the summit. | `5BBB9573` |
| `speed-slider` | Speed Slider | 1 | 3,841 | P2 changes path at 455, P1 at 462. Warning and timeout. | `39A92C93` |
| `speed-jump` | Speed Slider | 1 | 3,841 | Jump at 93. P1 changes path at 458, P2 at 465. Wall exit and timeout. | `4B4B63F5` |
| `speed-cross` | Speed Slider | 1 | 3,841 | Jump at entry and use the partner to cross the map. Both players reach the far end. | `6B229D27` |
| `speed-steep` | Speed Slider | 1 | 3,841 | Reverse at 77. Stretch almost vertically. | `9555566B` |
| `speed-return` | Speed Slider | 1 | 3,841 | Reverse at 400. Go off screen and return to the stage. | `4F58D9D1` |
| `speed-top` | Speed Slider | 1 | 3,841 | Both players leave the map at the top and come back down. | `779CCCC9` |

### Outside the picture

I tried going left at the start of Speed Slider. The [earlier game](https://github.com/OpenGGF/OpenGGF/commit/f9c357cf95ee3a20eb241c9a7752d1964806db0a)
stopped at X = −18. On the cartridge I could come back. In `speed-return`
the first player gets to X = −188 and crosses back into positive X at
update 706. The camera stays at the left while the pair is off screen.

- [The block lookup](https://github.com/Newpersonhere/scrackers-disasm/blob/61a4bbcbe0f086c9025f5da4ccad52a69561d79b/sonic.asm#L2731-L2749)
  adds an unsigned column to the row start. At X = −18 that column is
  511. The sum still identifies a block in the 128-column layout.
  [The sprite check](https://github.com/Newpersonhere/scrackers-disasm/blob/61a4bbcbe0f086c9025f5da4ccad52a69561d79b/sonic.asm#L2449-L2479)
  marks a player outside the margin. [The body](https://github.com/Newpersonhere/scrackers-disasm/blob/61a4bbcbe0f086c9025f5da4ccad52a69561d79b/sonic.asm#L13060-L13081)
  and tail hide on the next update, [the arm](https://github.com/Newpersonhere/scrackers-disasm/blob/61a4bbcbe0f086c9025f5da4ccad52a69561d79b/sonic.asm#L10744-L10755)
  one later. Without this check the first player's body appeared at
  the right edge in 59 of the first 550 pictures in `speed-return`.
- Turning back earlier in `speed-steep` puts the centres one pixel
  apart horizontally and 271 vertically at the start of update 238.
  The slope exceeds 65,535. [The tangent search](https://github.com/Newpersonhere/scrackers-disasm/blob/61a4bbcbe0f086c9025f5da4ccad52a69561d79b/sonic.asm#L3235-L3285)
  uses the low word of the scaled rise in that case. The angle is
  194. Using the full quotient gave 193 and shifted the player six pixels.
- Above the map, the same lookup uses a signed 16-bit offset into
  [the preceding foreground block descriptors](https://github.com/Newpersonhere/scrackers-disasm/blob/61a4bbcbe0f086c9025f5da4ccad52a69561d79b/sonic.asm#L8299-L8324).
  In `speed-top` the players reached Y = −121 and −137. They dropped
  back through the top row and played to the time limit.
- The two-player `pair` circuit takes both players below Y = 1,535.
  The header allows 16 rows. Only 12 are drawn. [The next table](https://github.com/Newpersonhere/scrackers-disasm/blob/61a4bbcbe0f086c9025f5da4ccad52a69561d79b/sonic.asm#L7594-L7610)
  contains the background pattern words. Each byte can select a foreground
  block. The centres reached Y = 1,602 and 1,617. In a separate local
  check all 3,841 gameplay updates matched here and another 3,841 matched
  with the second pad idle. The direct start skips the menu and card
  clocks. In that check 3,333 and 3,166 pictures matched respectively.
  The `pair` screen check runs from power-on and keeps those clocks.

OpenGGF uses the decoded descriptors and treats an unknown block ID as
empty. The [retry limit](../../../status/known-discrepancies.md#sonic-crackers-preview)
still applies past the supported tables.

### Running off a wall

The jump route takes the pair up a wall at X = 8,531. The first version
of the [player update](https://github.com/OpenGGF/OpenGGF/blob/953e6f46af8c716f0ade933a26dfa61d79e83b49/src/main/java/com/openggf/tools/crackers/CrackersPlayer.java#L119-L121)
clamped all three speeds. At update 1,029 that gave the first player
4,096 units of ground speed. The ROM kept 4,108. One update later the
second player retained 4,112. [`sub_C6D4`](https://github.com/Newpersonhere/scrackers-disasm/blob/61a4bbcbe0f086c9025f5da4ccad52a69561d79b/sonic.asm#L13012-L13055)
returns early when upward velocity exceeds 16 pixels per update.
It limits Y velocity in both directions. Downward overflow still
reaches the ground speed limit. Both players reached
the later path switch, this time with P2 first at 1,313 and P1 at 1,315.
P1 reached X = 9,603 and P2 reached X = 9,602.

### Stage ends

On the climb both players hit the spring at update 747 with a new Y
velocity of −15 pixels per update. Player two threw player one upwards
at 1,178 and 1,410. At 2,811 the centres were (443, 393) and (378, 135).
The [summit test](https://github.com/Newpersonhere/scrackers-disasm/blob/61a4bbcbe0f086c9025f5da4ccad52a69561d79b/sonic.asm#L17123-L17151)
accepts either Y below 143. On Speed Slider the straight run left
the players pulling against an obstruction. All six Speed Slider runs reached one
minute (3,840 updates) and the next update ended play.

`speed-cross` reached X = 16,202 and 16,207 with the two players.
The last centres were (16,201, 534) and (16,207, 522). The crossing
exposed two errors that a straight run missed.

- [A pickup](https://github.com/Newpersonhere/scrackers-disasm/blob/61a4bbcbe0f086c9025f5da4ccad52a69561d79b/sonic.asm#L9699-L9747) clears the leader's action before
  [the follower checks whether to brake](https://github.com/Newpersonhere/scrackers-disasm/blob/61a4bbcbe0f086c9025f5da4ccad52a69561d79b/sonic.asm#L9793-L9829).
  The delayed pad still needs the earlier sample.
- An entry jump reaches the top clamp in [the camera update](https://github.com/Newpersonhere/scrackers-disasm/blob/61a4bbcbe0f086c9025f5da4ccad52a69561d79b/sonic.asm#L7684-L7710).
  Scaling a negative target without preserving the signed product moved
  the background. Replacing the full view at once also erased rows
  [the next scroll](https://github.com/Newpersonhere/scrackers-disasm/blob/61a4bbcbe0f086c9025f5da4ccad52a69561d79b/sonic.asm#L8373-L8426) hadn't replaced yet.

On either exit [the stage loop](https://github.com/Newpersonhere/scrackers-disasm/blob/61a4bbcbe0f086c9025f5da4ccad52a69561d79b/sonic.asm#L6685-L6706)
has moved the camera and prepared player art but stops before building
the next sprite list. Keeping the previous picture would freeze the
camera too. The game keeps only the previous sprite positions and
uses the current scroll and art.

### Spike hit

The extra `spikes` run releases both pads on the climb. The first player
lands on the spikes at (1,552, 2,544) on update 1,642. All 2,064 gameplay
updates matched, including recoil and recovery. The [hit](https://github.com/Newpersonhere/scrackers-disasm/blob/61a4bbcbe0f086c9025f5da4ccad52a69561d79b/sonic.asm#L13482-L13493)
[scatters 32 rings](https://github.com/Newpersonhere/scrackers-disasm/blob/61a4bbcbe0f086c9025f5da4ccad52a69561d79b/sonic.asm#L13571-L13610).
Each moves for 254 updates. The count and motion hash matched at every
step. I also compared all 8,128 individual centres, velocities and
lifetimes locally. Clipping a ring at the right edge gave 540 wrong
samples. [The index calculation](https://github.com/Newpersonhere/scrackers-disasm/blob/61a4bbcbe0f086c9025f5da4ccad52a69561d79b/sonic.asm#L2731-L2749)
can reach the next row of the decoded map. Following it fixed all 540.

**Picture check failed.** The first difference was at 1,643. Of the
2,064 pictures, 1,877 matched and 187 differed during the scatter. With all
32 rings active, the display clock advanced six extra times. The
[tether](https://github.com/Newpersonhere/scrackers-disasm/blob/61a4bbcbe0f086c9025f5da4ccad52a69561d79b/sonic.asm#L13833-L13898)
and [ring animation](https://github.com/Newpersonhere/scrackers-disasm/blob/61a4bbcbe0f086c9025f5da4ccad52a69561d79b/sonic.asm#L16012-L16068)
read the display clock, which can also advance during a slow update.
The direct stage check advances the display clock once per gameplay update.

An independent local check drew all four ring poses with both tether
offsets. Every one of the 254 pictures with
active rings matched a combination. This check also exposed a pair
of stray pixels when blank stars were omitted from the sprite list.
Even a transparent piece counts towards the line limit. The normal
checker compares one picture per update. It never selects a pose based
on the recording and still exits with an error on this run. See the
[display and map limits](../../../status/known-discrepancies.md#sonic-crackers-preview).

I also brought both players onto the spikes, then tried landing the first
player on them three times. Two recordings from power-on for each route
gave identical results. Each run used the same `--steps` check as above.

| Route | Contacts | Gameplay matched | RGB matched |
| --- | --- | ---: | ---: |
| `spikes-pair` | P1 at 1,642 and P2 at 1,670 | 2,430 / 2,430 | 2,231 / 2,430 |
| `spikes-return` | P1 at 1,642, 1,787 and 1,899 | 2,425 / 2,425 | 1,751 / 2,425 |

Techno Tower has room for 46 rings here. The pair, link, clock, two
palette objects and the spikes occupy the other 18 slots. Both times
the first hit produced 32 rings and the second added 14. At 1,896 the
first 32 expired. On the return, the third hit filled all 32 free slots
and the last rings disappeared at 2,153. The count and motion checksum
matched throughout. Both runs still report their first picture difference
at 1,643.

Moving the turn one display earlier in the return run put two updates
in a single display. The recorder rejects that run. It has no separate
picture to compare for the first update.

## ROM-free checks

From the checkout root with Java 25, run

```sh
python3 tools/testing/maven_queue.py --no-roms -Dmse=off \
  '-Dtest=TestCrackers*,TestDesktopCartridgeFiles,TestMenuPathBrowser,TestNativeMenuRaster,TestLiveRewindInputSource,TestOwnedSmpsAudioStream' test
```

The [Crackers PR](https://github.com/OpenGGF/OpenGGF/pull/1910) passed all 94 tests without a skip. The eight
[inspector tests](../../../../src/test/java/com/openggf/game/crackers/TestCrackersProbe.java)
cover identity, compressed stream bounds, path and shape selection,
signed motion and both pull calculations. The 25
[session tests](../../../../src/test/java/com/openggf/game/crackers/TestCrackersSession.java)
use small synthetic ROM tables and the same session as the launcher.

| Obligation | `TestCrackersSession` methods | Status |
| --- | --- | --- |
| Controls and link | `aSecondControllerOverridesTheDelayOnlyInTwoPlayerMode`, `theLinkDistinguishesResistanceFromBeingPulledAlongTheFloorOrIntoTheAir` | Pass |
| Terrain and paths | `slopeSensorsSelectTheBankAndInvertTheProfileIndependentlyOfArt`, `onlyUpwardOverflowKeepsTheGroundSpeedOnLeavingAWall`, `theTwoPlayersCanCrossAPathSwitchInOppositeDirections`, `slowReversalReplacesTheFirstPlayersPathButOnlyFlipsTheSecondPlayer`, `sliderKeepsUnreplacedBackgroundRowsAndClampsAtTheTop` | Pass |
| Map edges | `aSteepTetherUsesTheLowWordOfTheRiseWhenTheSlopeOverflows`, `aNegativeColumnCanStillSelectSolidGroundInALaterRow`, `jumpingAboveRowZeroUsesTheLastBlockDescriptorsInAFullWidthMap`, `theStoredLayoutCanEndBeforeTheLastPlayableRow`, `theBodyAndTailHideOneUpdateBeforeTheArmAtTheLeftMargin` | Pass |
| Springs and spikes | `onlyTheFrontOfTheSpringLaunchesAndPenetrationKeepsSubpixels`, `aNewSpringCanResumeTheAnimationDelayOfARetiredOne`, `spikeHitScattersMirroredRingsImmediatelyAndRetiresThemOnExpiry` | Pass |
| Pick up, throw and dash | `aNearbyPartnerIsCarriedThenMovesInTheSameStepAsTheThrow`, `releasingDownLaunchesAChargeAndConsumesOneReleaseUpdate`, `aPickupConsumesTheBrakeBeforeTheDelayedPartnerMoves` | Pass |
| Stops and comparison | `timerFreezesThePairUntilANewSessionStarts`, `leavingTheDecodedMapStopsThePreviewBeforeCoordinatesCanWrap`, `incorrectObservationsFailInsteadOfMovingThePlayers` | Pass |
| Sprite composition | `theFirstStretchedArmUsesTheEndOfTheStarLineAndTheSecondUsesItsBody`, `aRawSpriteLoadsForBothPlayersAndMirrorsWithinItsPiece`, `anOffscreenSpringCannotMaskLaterSpritesOnTheSameLine`, `finishingBeforeTheNextDrawKeepsTheLastAdmittedSpritePositions` | Pass |

[Game tests](../../../../src/test/java/com/openggf/game/crackers/TestCrackersGame.java)
exercise the graphics decoder, menus, the partner delay on a field, the
field exit, stage card, a branch from held input and rewind through the
pause art restore. The desktop tests check
raw, ZIP and 7z input, rejection of ambiguous archives, a failed load
and the fixed-library restriction. With the default keyboard the first
desktop build couldn't leave Level Select with X. The hub now supplies
keys for unbound buttons. I repeated this with the 7z, used X to return
to the title and held Space, X and C while pressing Enter. The logo
reappeared and the saved bindings were unchanged.

## Window and boundaries

An offscreen EGL check opened the user's 7z through the Extras loader
and drove 401 inputs at both launcher widths. It compared the game
texture to the software renderer, exercised the Start prompt, paused,
resumed and returned to the menu. An independent 48 kHz run rewound
300 steps, checked each picture and replayed the inputs with identical
picture and stereo packet checksums. I repeated this on `spikes-return`
with a 15-second history. Rewind reached update 1,520, before any of
the hits. All 905 pictures and stereo packets matched on replay.
I also advanced all six sound programs for 3,600 updates each and
verified that restoring each one
reproduced its next 90 packets. Those checks establish replay stability.
They do not measure audio fidelity.

In the original side-stage check, an isolated Xvfb window with software OpenGL accepted both sets of keys,
pause, resume, restart, stage and player changes and quit. Losing focus
paused the game. Two samples while paused matched and the picture
changed after resuming with movement and a jump.

I repeated the local stress check with 336 runs. Each stage had six
input patterns in both modes (run together, pull apart, jump, change
direction, charge and wait), 12 held inputs in solo play and 144 pairs
of held inputs in two-player mode. The [previous version](https://github.com/OpenGGF/OpenGGF/commit/f9c357cf95ee3a20eb241c9a7752d1964806db0a)
stopped 101 of those runs at a map edge. All 336 now reach the timer,
a total of 2,580,816 updates and 38,388 pictures including the last
one in each run. This checks safe termination and skipped draws.
There is no native comparison for this set. Other spring approaches
and movement beyond the decoded tables remain open.
