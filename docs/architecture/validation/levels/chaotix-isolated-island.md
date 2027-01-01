# Knuckles' Chaotix – Isolated Island

[Play Isolated Island 1](../../research/2027-01-01-sonic-crackers-chaotix.md#play-knuckles-chaotix)
from the desktop Extras menu. The route is Knuckles with Mighty on the
CPU pad. Its [stage slot](../../../../src/main/java/com/openggf/game/chaotix/ChaotixIsland.java)
is attraction 5, level 1, time 0. These checks cover that route on both
retail images. They don't certify the campaign.

## Controller replays

On 2027-01-01, I ran the [controller scripts](../../../../tools/bizhawk/ChaotixLinkProbe.cs)
in deterministic PicoDrive on BizHawk 2.11, then ran the
[Java comparison](../../../../src/main/java/com/openggf/game/chaotix/ChaotixReplay.java)
against each recording. [Repeat the checks](../../../../tools/bizhawk/README.md#replay-isolated-island-from-the-controllers)
with the Japan/USA image (CRC32 `D0B0B842`) and the European image
(`41D63572`). The recorder needs the three 32X BIOS files. The launcher
and comparison only need the matching cartridge.

The twelve routes below start at power-on and use Level Select. Java starts at
[the spin](https://github.com/sonicretro/chaotix/blob/46300f42849ba83f440d4d7e06e70e5c88bb0674/src/main.asm#L29633-L29726).
Each opening poll advances the spin, including the final poll before
control. Its last scaled pose sets the hit boxes for the first terrain
checks. The stage then gets the **physical buttons only**. One display
may contain two polls, or several displays may share one update.
The display and poll numbers can reject a gap or locate a failure.
They never advance the game.

The [stage loop](https://github.com/sonicretro/chaotix/blob/46300f42849ba83f440d4d7e06e70e5c88bb0674/src/main.asm#L7042-L7060)
updates the tether before the players, then runs the objects. Java
carries the resulting state across the run. The comparison checks the
two centres and velocities including fractions, speed, pull, directions,
routine, flags, pose, graphics, collision size, processed controls and
speed-shoes timer. It also checks camera X and Y, rings, time and sign
contact. Neither player can use the recorded state to correct an error.

All 49,752 gameplay updates matched. This counts 24,647 on Japan/USA
and 25,105 on Europe. The twelve routes share some opening inputs.
The first eleven scripts were recorded again with the shoes counter
added. All earlier fields matched the previous captures byte for byte.

| Route | Japan/USA | Europe | What the controllers exercised |
| --- | ---: | ---: | --- |
| `run` | 1,024 | 1,049 | Hold Right. Cross the vertical seam and change paths. |
| `brace` | 1,474 | 1,499 | Stop Mighty, reverse, then release the pull. |
| `glide` | 1,474 | 1,499 | Take the same approach with the jump button and glide. |
| `throw` | 924 | 949 | Try to pick up Mighty. Europe carries him for 29 updates. Both recall him. |
| `charge` | 1,404 | 1,429 | Charge, release Down, roll and jump. |
| `up` | 1,364 | 1,389 | Hold Up and B, then jump on the way to the springs. |
| `jump` | 2,574 | 2,599 | Vary jump duration on the approach to the rails. |
| `rail` | 3,674 | 3,699 | Balance and jump on the rails. |
| `hop` | 3,014 | 3,039 | Shorten the jumps and reach the next section. |
| `post` | 3,024 | 3,049 | Spin around the posts. The pads lock for 64 updates once on Japan/USA and twice on Europe. |
| `shoes` | 2,104 | 2,129 | Reverse from the spring, glide to the monitor, break it and run until the boost expires. |
| `goal` | 2,593 | 2,776 | Cross the rails, use the posts, glide, climb and reach the sign. |

On `goal`, Japan/USA touched the sign on update **2,450** with 98 rings.
Europe touched it on **2,633** with 104. The recorder kept checking for
143 more updates in each region. The first update after contact locks
the players to the view. The camera takes one more step before returning
to the contact position. The desktop game displays the contact and
offers another attempt. It doesn't run the next scene.

The [speed-shoes monitor](https://github.com/sonicretro/chaotix/blob/46300f42849ba83f440d4d7e06e70e5c88bb0674/src/main.asm#L39400-L39531)
at (1379, 1232) breaks on update 615. Knuckles is at (1357, 1210)
in Japan/USA and (1358, 1210) in Europe. Only the second hit rebounds.
[GetPointDistance](https://github.com/sonicretro/chaotix/blob/46300f42849ba83f440d4d7e06e70e5c88bb0674/src/main.asm#L50734-L50752)
puts a diagonal tie on the side. The [bounce](https://github.com/sonicretro/chaotix/blob/46300f42849ba83f440d4d7e06e70e5c88bb0674/src/main.asm#L63520-L63565)
needs a steeper approach from above. The [boost](https://github.com/sonicretro/chaotix/blob/46300f42849ba83f440d4d7e06e70e5c88bb0674/src/main.asm#L16486-L16496)
doubles forward acceleration for the player who broke the monitor.
The timer reads 1,200 at the hit, one on update 1,814 and zero on 1,815.

## Training and the title

On both cartridges I also selected **Training → Isolated Island 1**
from the title and accepted the default player and partner. This is
the `training` recording. The other twelve routes use Level Select.
The recorder checks the team, the entry and the return to the title on
both `training` and `goal`. Here are the display numbers from power-on.
The sign column gives the first poll with contact. The last column
marks the change of scene, before the title has finished drawing.

| Cartridge | Entry | First pair | Control | Sign | Title requested |
| --- | --- | ---: | ---: | ---: | ---: |
| Japan/USA | Level Select | 2,767 | 3,176 | 5,626 | 5,914 |
| Japan/USA | Training | 1,946 | 2,356 | 4,807 | 5,095 |
| Europe | Level Select | 2,763 | 3,150 | 5,784 | 6,071 |
| Europe | Training | 1,942 | 2,328 | 4,961 | 5,248 |

[Training](https://github.com/sonicretro/chaotix/blob/46300f42849ba83f440d4d7e06e70e5c88bb0674/src/main.asm#L111853-L111874)
writes `TA` to the save slot and chose time of day 4 on these runs.
[Level Select](https://github.com/sonicretro/chaotix/blob/46300f42849ba83f440d4d7e06e70e5c88bb0674/src/main.asm#L116597-L116608)
uses `$FFFF` and time of day 0. Subtracting the difference between
control displays put the first jump a poll early in Japan/USA and a
poll late in Europe. I moved the button presses in the recording script
and kept the gameplay clocks unchanged.

After excluding the display and tick numbers, the recorded buttons
and all the compared fields matched from the spin to the end. That's
the same 2,593 and 2,776 updates as `goal`. They count once in the
49,752 above. This checks an ordinary way into the stage. It doesn't
compare pictures across times of day or run the menus in Java.

[Sign contact](https://github.com/sonicretro/chaotix/blob/46300f42849ba83f440d4d7e06e70e5c88bb0674/src/main.asm#L14259-L14263)
starts [the fade](https://github.com/sonicretro/chaotix/blob/46300f42849ba83f440d4d7e06e70e5c88bb0674/src/main.asm#L14292-L14326).
The game requests scene 8, [the title](https://github.com/sonicretro/chaotix/blob/46300f42849ba83f440d4d7e06e70e5c88bb0674/src/main.asm#L4166-L4182).
Neither entry advances to another stage. [Scenario Quest](../../research/2027-01-01-sonic-crackers-chaotix.md#scenario-quest)
has a separate introduction and a different partner.

## Pictures

I checked pictures separately from the controller replays. In a local
diagnostic I compared the indexed pixels drawn from the live pair with
the same renderer drawing the native object list. I also checked the
composite against PicoDrive's RGB output. The two draw paths used the
same animation phase for the tether, HUD flash and skid dust. Those
clocks have already run through the menus on the original cartridge.
The practice session starts its own clocks at the spin.

The indexed comparison matched all 5,369 pictures on `goal` and 1,793
on the first part of `shoes`. With the same phase, all 5,077 comparable
RGB pictures leading up to the sign and all 1,787 on the monitor route
matched. The indexed picture at one poll appears in the composite
three polls later during steady play. The ring plane and palette have
advanced by one update. The final three pictures in each short capture
have no later sample. At the sign the original starts holding pictures
and fading. The fixed three-poll comparison no longer matches.

| RGB comparison before the transition | Japan/USA | Europe |
| --- | ---: | ---: |
| `goal`, same animation phase | 2,447 / 2,447 | 2,630 / 2,630 |
| `goal`, live practice clocks | 170 / 2,447 | 1,378 / 2,630 |
| `shoes`, same animation phase | 881 / 881 | 906 / 906 |
| `shoes`, live practice clocks | 134 / 881 | 561 / 906 |

A single different pixel fails the picture. The live results show why
matching movement and drawing the right scenery don't imply identical
frames from startup. The [separate inspector test](../../research/2027-01-01-sonic-crackers-chaotix.md#checking-every-indexed-picture)
checks the sprite renderer directly against the original indexed layer.
The published `--play` check compares state only.

The picture check found a wrap error. The [band update](https://github.com/sonicretro/chaotix/blob/46300f42849ba83f440d4d7e06e70e5c88bb0674/src/main.asm#L32515-L32544)
shifts the old camera as well as its target. [Standing rings](https://github.com/sonicretro/chaotix/blob/46300f42849ba83f440d4d7e06e70e5c88bb0674/src/main.asm#L1085-L1147)
use that old, shifted camera and a visibility check on the centre.
The [sparkle](https://github.com/sonicretro/chaotix/blob/46300f42849ba83f440d4d7e06e70e5c88bb0674/src/main.asm#L76763-L76794)
uses [ordinary sprite coordinates](https://github.com/sonicretro/chaotix/blob/46300f42849ba83f440d4d7e06e70e5c88bb0674/src/main.asm#L1769-L1795).
Drawing both as standing rings made the sparkle disappear early.

## Test coverage and limits

Run the focused tests in the checkout with Java 25. Include the standard
ROMs for the existing hub music check. The synthetic island tests need
neither a cartridge nor firmware.

```sh
python3 tools/testing/maven_queue.py -Dmse=off \
  '-Dtest=TestChaotix*,TestCrackers*,TestCartridgeExtra,TestDesktopCartridgeFiles,TestMenuPathBrowser,TestMenuDetailsScreen,TestMenuFullTextAccess,TestOpenSourceLicences,TestMasterTitle*,TestNativeMenuRaster,TestHubMusicController,TestLiveRewindInputSource,TestOwnedSmpsAudioStream' test
```

All 323 tests passed with no skips. [TestChaotixIsland](../../../../src/test/java/com/openggf/game/chaotix/TestChaotixIsland.java)
uses synthetic tables with the production stage and comparison.
[TestCartridgeExtra](../../../../src/test/java/com/openggf/game/TestCartridgeExtra.java)
checks both launcher entries, missing bindings, custom controls, failed
identity checks and the fixed-library restriction.
[TestMenuFullTextAccess](../../../../src/test/java/com/openggf/game/TestMenuFullTextAccess.java)
checks that the desktop list still shows Setup guide below the two
cartridges. With more entries it scrolls and opens the row under the
pointer.

| Obligation | Evidence and limits |
| --- | --- |
| Entry, controls and team | `delayLineIsIndependentAndRecallSpendsTenRingsOnlyOnAPress`, `jumpGrabAndRecallRemainDistinctOnTheSharedController`, `palKeepsATapAndReleasesAGrabOnTheNextAdmittedPoll` and the 24 runs above. [ChaotixGame](../../../../src/main/java/com/openggf/game/chaotix/ChaotixGame.java) always starts the fixed pair on one pad. It has no team or movement donor settings. |
| Objects and terrain | `floorProbesReadSeparateBanksAndHonorTheInclusiveFloorBoundary`, `breakingAMonitorBouncesOnlyAboveTheDiagonalAndAwardsOnePairOfShoes`, `run`, `shoes`, `rail` and `post`. The other monitor and every spring approach haven't been exercised. |
| Events, camera and route | `simultaneousContactCollectsOneRingAndStartsOneCameraLock`, `wrappingRebasesThePreviousCameraBeforeTheRingsAreDrawn`, `goal`. The practice run ends at the sign. Its placement list has no boss. |
| Presentation | The stage stays 320 pixels wide. Japan/USA draws 224 lines and Europe 240. The launcher fits both into its own view. The two launcher layouts at 320 and 426 pixels are menu checks. No widescreen camera, music or effects playback here. |
| Life, load and rewind | A retry starts a fresh spin. The practice run stops at a ring debt over 99 or ten minutes on the game clock. Original death, checkpoint, next-scene behaviour and rewind are outside this session. |
| Oracle | `replaysPhysicalPadsAndRejectsAChangedResultMissingPollOrExtraRow` and the two sets of native runs. The inputs prove the routes exercised, including the region-dependent timing. |

A separate offscreen EGL check opened both ZIPs and drove 641 keyboard
inputs per region through the launcher. It covered launch, movement,
jump, grab, recall, pause, resume, retry and return to Extras. The
Japan/USA game pixels matched all 97 sampled gameplay draws. The PAL
checks exercised the scaled picture. I also opened the Crackers 7z
and repeated its 401-input launcher check. The live session ran all
24 controller scripts through the renderer. It reached the clear prompt
after updates 2,451 and 2,634 on the two goal runs.

I repeated both goals through the keyboard. The inputs were Right, C
and Enter, with the same launch wait and game buttons as `goal`.
The launcher took 2,858 keyboard samples on Japan/USA and 3,624 on
Europe, including the wait. Both reached the same clear prompts.
I started another attempt from each prompt and returned to Extras.
