# Sonic 2 Chemical Plant with Sonic

Partial [level matrices](../../../guide/contributing/level-test-standard.md) for
the stock World REV01 cartridge, 23 December 2026. Both openings start at the
act entrance with Sonic alone, no donor, Right held and the title card skipped.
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
measured positions. The opening banner, HUD, ring animation and ripple phase
can differ between starts. The reference supplies no engine state.

For REWIND and PRESENT, `TestSwScrlCpz` restores a clipped seam, rebuilds
the lines and repeats the same service. A skipped eighth wait must leave the
phase alone. The handlers follow `SwScrl_CPZ` (s2.asm:17311-17316, 17395-17420).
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
  -Dtest=TestChemicalPlantPresentation,TestSwScrlCpz,TestS2BossRushRunwayAdvance,TestS2CpzLevelSelectTraceReplay,TestS2Cpz2LevelSelectTraceReplay test
```
