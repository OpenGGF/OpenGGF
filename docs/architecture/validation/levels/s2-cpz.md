# Sonic 2 Chemical Plant with Sonic

Partial [level matrices](../../../guide/contributing/level-test-standard.md) for
the stock World REV01 cartridge, 23 December 2026. The direct openings start at
the act entrance with Sonic alone, no donor, Right held and the title card
skipped. A second Act 1 check enters through the game's own menus.
The display checks use surfaceless EGL. Engine zone 1 maps to ROM zone `$0D`.

## Act 1 · engine act 0 · ROM $0D00

| Obligation | Exercise and evidence | Limits |
| --- | --- | --- |
| CAMERA / PRESENT | `TestChemicalPlantPresentation` drives the 320×224 camera to the first slope without intermediate draws. It checks the previous completed foreground, both scroll words, the skyline height, the six-column period and a fractional draw followed by repeated exact draws. | Opening only. |
| CAMERA / OBJECT | `nativeWidescreenKeepsThePlayerOverTheTrackAsTheLeftMarginOpens` compares actual player pixels in the 320 and 400 Native views during the transition from the left bound. The pylon check uses the camera from before deformation, verifies its low priority and palette, and compares the frame with and without sprites. | Other widths and the right bound are open. |
| ORACLE / ROUTE | `TestS2CpzLevelSelectTraceReplay` checks gameplay. A separate 540-step Sonic-only BizHawk 2.11 GPGX run from level select checks the rendered opening including the descent and the skyline past source column 511. | The cold stage load and the movie carry different clocks into play. Timing details below. |

## Act 2 · engine act 1 · ROM $0D01

| Obligation | Exercise and evidence | Limits |
| --- | --- | --- |
| CAMERA / OBJECT / PRESENT | The second `TestChemicalPlantPresentation` case boots Act 2, drives its first slope and checks the independently loaded layout, scroll, pylon and repeat draw at 320×224. | The later rising pool and wide views need separate qualification. |
| LOAD / PRESENT | `TestS2BossRushRunwayAdvance` compares the outgoing Emerald Hill preview with the installed Chemical Plant background, including a clipped ripple and the exact column wrap in the boss area. | Covers the hosted install. Campaign entry and boss completion remain separate. |
| ORACLE / ROUTE | `TestS2Cpz2LevelSelectTraceReplay` checks the act's own level-select replay. | The native pixel comparison below covers Act 1 only. |

## Shared timing and open coverage

`Level_MainLoop` (s2.asm:5088-5113) runs the objects before it deforms the
layers. `Vint_Level` (s2.asm:754-792) displays the completed result on the next
wait. `Obj7C_Main` (s2.asm:46665-46684) has already saved the steelwork's
screen position. `InitCam_CPZ` (s2.asm:15051-15058) seeds the two horizontal
cameras at one eighth and one half speed and the vertical camera at one quarter.
`Draw_BG3_CPZ` (s2.asm:19129-19166) replaces columns in the visible window.
Both layouts repeat after six 128-pixel columns.

The Act 1 comparison pairs the visible 320×224 image with the same level
counter in the native movie, starting at counter 1. It compares the blue track
and red skyline separately. The skyline previously sat three pixels low relative
to the track on the descent and four high on the climb. Shifting the background
by a constant would make the climb worse. Both layers now line up at all five
measured positions. The opening banner, HUD and ring animation can still
differ. The reference supplies no engine state.

## Ripple timing

`InitCam_EHZ` (s2.asm:14926-14939) clears the first word of
`TempArray_LayerDef`. `InitCam_CPZ` only sets the cameras. `SwScrl_EHZ`
(s2.asm:15305-15322), `SwScrl_Title` (s2.asm:15249-15264) and `SwScrl_CPZ`
(s2.asm:17311-17316,17417-17430) subtract one from that same word when
the low three bits of `Vint_runcount` are zero. Level Select and pause
advance the clock without scrolling. During the card, the scroll calls are
at setup in `Level_TtlCard` (s2.asm:4925-4938) and once on departure in
`Obj34_BackgroundOutInit` (s2.asm:27587-27596).

In the power-on movie, Emerald Hill advances the ripple five times. The
return to the active title adds 29 more. Act 1 opens at −34 with interrupt
count 2,534. Two further movies change just the menu waits. Two extra waits
in Level Select put the departure on 2,528 and give −35. Eight extra waits
on the title and four in Level Select put setup on 2,464 and give −36.
A fixed starting offset would fail both.

For a separate input-only check, choose Sonic alone, play `19 65 09 17`
in the sound test (hexadecimal) and start Emerald Hill. Press Start on
gameplay step 38 and A on the twelfth pause wait. Use A + Start to leave
the active title for Level Select, then start Chemical Plant 1. The comparison
used 234 active title waits and 303 waits between the two Start presses.
Hold Right for 540 steps. Compare the 16 low scroll words starting at
line 288 minus the displayed skyline Y, using the last completed table.

With the same starting phase and counter modulo eight, all 8,624 offsets
matched across the 539 published tables. A cold start has no prior scroll
history. It still differs at 5,744 offsets on this route, as it did on
`63380dd50c`. `TestSonic2NativeMenuLaunch` checks all eight wait alignments,
including the clock on both sides of the pause and through the fade.

The default fast load skips the cartridge's synchronous decode and setup
delays. With two extra waits in Level Select, setup and departure are 24
interrupts apart in the engine and 74 apart in the movie. Both engine
calls then qualify and the phase reaches −36. Only departure qualifies
in the movie. The separate Sonic and Tails campaign replay services
recorded interrupts during its loads. Its first two Chemical Plant entries
have 50 and 49 such interrupts between setup and departure. Adding a
constant delay for all loads would give the wrong result.

For REWIND and PRESENT, `TestSwScrlCpz` restores a clipped seam, rebuilds
the lines and repeats the same service. A skipped eighth wait must leave the
phase alone. Emerald Hill and Chemical Plant both save the shared word and
last service. The incoming boss preview samples a separate copy.
Both opening tests also save on the moving slope, take another step, restore,
and compare both the restored pixels and the replayed step. A real restore
discards the old interpolation pair. Preparing offscreen poses in Native
widescreen leaves the first steps eligible for blending.

In both acts the full rewind route, other
characters and teams, checkpoint and death products, water and event coverage,
all transitions, audio and complete routes remain outside this change.

Run the two openings, scroll check, hosted install and replays with the
verified Sonic 2 ROM available.

```sh
python3 tools/testing/maven_queue.py -Dmse=off \
  -Dtest=TestSonic2NativeMenuLaunch,TestKis2Title,TestChemicalPlantPresentation,TestSwScrlCpz,TestS2BossRushRunwayAdvance,TestS2Ehz1TraceReplay,TestS2CpzLevelSelectTraceReplay,TestS2Cpz2LevelSelectTraceReplay test
python3 tools/testing/maven_queue.py -Dmse=off -Ptrace-replay \
  -Dtest=TestS2CompleteEmeraldRunChain,TestS2EhzHalfpipeRoundTripChain test
```
