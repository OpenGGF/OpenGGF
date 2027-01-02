# Sonic Crackers side stages

Tested on 2027-01-01 at [`873f3121fc`](https://github.com/OpenGGF/OpenGGF/commit/873f3121fc9f933f0f0751bbfef7e51132efff7c)
for [#1866](https://github.com/OpenGGF/OpenGGF/issues/1866). The
[standalone preview](../../research/2027-01-01-sonic-crackers-chaotix.md#play-the-side-stages)
takes the April prototype (1 MiB, CRC32 `7FADA88D`). Both stages
start from the stage headers. `$D834` selects Speed Slider (0) or
Techno Tower (1). Both use the fixed pair at 320 × 224. Player two
either follows player one after 16 updates or takes independent input.

The preview has no game registry slot, donor characters, widescreen or
rewind. It starts at gameplay, holds the final view at the summit or
timeout and lets the player restart or change stages. Title and field
transitions, the result sequence and sound are outside this check.
No OpenGGF save, emulator state or recording starts a route.

## Native comparisons

Follow the [probe and replay commands](../../../../tools/bizhawk/README.md#check-both-players-from-the-start-of-the-stage)
in the same checkout. Use BizHawk 2.11 with Genesis Plus GX. Each
[controller script](../../../../tools/bizhawk/CrackersLinkProbe.cs) ran
twice from power-on. The two observation files for each route were
byte-identical. Only the first two columns supply input to
[CrackersPlay](../../../../src/main/java/com/openggf/tools/crackers/CrackersPlay.java).
The [comparison](../../../../src/main/java/com/openggf/tools/crackers/CrackersComparison.java)
checks both players, the tether distance, both cameras, the stage end,
ring count and motion checksum, and a checksum of each 320 × 224 RGB
picture. The last column below gives the final picture checksum in hex.
A hash match checks the composed view at that update. It cannot certify
unvisited paths or exclude hash collisions.

All ten runs below passed, 17,116 gameplay updates and as many picture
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
the players pulling against an obstruction. Both runs reached one minute
(3,840 updates) and the next update ended play. This verifies the timer, including
the warning, and leaves the far end of the layout untested.

On either exit [the stage loop](https://github.com/Newpersonhere/scrackers-disasm/blob/61a4bbcbe0f086c9025f5da4ccad52a69561d79b/sonic.asm#L6685-L6706)
has moved the camera and prepared player art but stops before building
the next sprite list. Keeping the previous picture would freeze the
camera too. The preview keeps only the previous sprite positions and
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
The preview uses the game clock once play starts.

An independent local check drew all four ring poses with both tether
offsets. Every one of the 254 pictures with
active rings matched a combination. This check also exposed a pair
of stray pixels when blank stars were omitted from the sprite list.
Even a transparent piece counts towards the line limit. The normal
checker compares one picture per update. It never selects a pose based
on the recording and still exits with an error on this run. See the
[display and map limits](../../../status/known-discrepancies.md#sonic-crackers-preview).

## ROM-free checks

From the checkout root with Java 25, run

```sh
python3 tools/testing/maven_queue.py --no-roms -Dmse=off \
  -Dtest=TestCrackersProbe,TestCrackersSession,TestKosinskiNemesisEnigmaChannels,TestPatternDecompressor,TestChunkDesc test
```

The focused run passed all 37 tests with no skips. The eight
[inspector tests](../../../../src/test/java/com/openggf/tools/crackers/TestCrackersProbe.java)
cover identity, compressed stream bounds, path and shape selection,
signed motion and both pull calculations. The eleven existing codec
and descriptor checks exercise the shared data readers. The eighteen
[session tests](../../../../src/test/java/com/openggf/tools/crackers/TestCrackersSession.java)
use small synthetic ROM tables and the same session as the preview.

| Obligation | `TestCrackersSession` methods | Status |
| --- | --- | --- |
| Controls and link | `aSecondControllerOverridesTheDelayOnlyInTwoPlayerMode`, `theLinkDistinguishesResistanceFromBeingPulledAlongTheFloorOrIntoTheAir` | Pass |
| Terrain and paths | `slopeSensorsSelectTheBankAndInvertTheProfileIndependentlyOfArt`, `onlyUpwardOverflowKeepsTheGroundSpeedOnLeavingAWall`, `theTwoPlayersCanCrossAPathSwitchInOppositeDirections`, `slowReversalReplacesTheFirstPlayersPathButOnlyFlipsTheSecondPlayer` | Pass |
| Springs and spikes | `onlyTheFrontOfTheSpringLaunchesAndPenetrationKeepsSubpixels`, `aNewSpringCanResumeTheAnimationDelayOfARetiredOne`, `spikeHitScattersMirroredRingsImmediatelyAndRetiresThemOnExpiry` | Pass |
| Pick up, throw and dash | `aNearbyPartnerIsCarriedThenMovesInTheSameStepAsTheThrow`, `releasingDownLaunchesAChargeAndConsumesOneReleaseUpdate` | Pass |
| Stops and comparison | `timerFreezesThePairUntilANewSessionStarts`, `leavingTheDecodedMapStopsThePreviewBeforeCoordinatesCanWrap`, `incorrectObservationsFailInsteadOfMovingThePlayers` | Pass |
| Sprite composition | `theFirstStretchedArmUsesTheEndOfTheStarLineAndTheSecondUsesItsBody`, `aRawSpriteLoadsForBothPlayersAndMirrorsWithinItsPiece`, `anOffscreenSpringCannotMaskLaterSpritesOnTheSameLine`, `finishingBeforeTheNextDrawKeepsTheLastAdmittedSpritePositions` | Pass |

## Window and boundaries

An isolated Xvfb window with software OpenGL accepted both sets of keys,
pause, resume, restart, stage and player changes and quit. Losing focus
paused the game. Two samples while paused matched and the picture
changed after resuming with movement and a jump.

A separate local stress check used six input patterns in both modes on
both stages. These included holding Right together, pushing in opposite
directions, jumping at different intervals, changing direction with a
fixed random seed, charging and waiting. The check ran 127,515 updates
and drew 21,347 pictures, including
the last one in each run. Sixteen runs reached the time limit. Eight
stopped with a character completely outside the map. These checks cover
safe termination and skipped draws. They have no native oracle. Further
work includes repeated damage, other spring approaches, more of Speed
Slider and the prototype's behaviour beyond the map.
