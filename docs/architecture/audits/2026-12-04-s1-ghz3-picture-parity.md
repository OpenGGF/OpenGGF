# Sonic 1 REV01 Green Hill Act 3 picture parity

The [background deformation audit](2026-12-04-s1-ghz-background-deformation.md)
qualified the scroll tables and fixed background rows at `48ee1b7a57`. The remaining
differences in the 320×224 picture came from the streamed hills, animated flowers,
and the TIME and RINGS readouts.

## Shipped routine behavior

- **Background.** `Draw_GHZ_BG` and `DrawBG_RowForBGIndex`
  (`docs/s1disasm/_inc/Level Drawing (REV01).asm`, lines 933–955 and
  1028–1047) draw
  the fixed rows from layout X zero. `DrawBlocks_LR` (lines 543–562) seeds
  the moving rows with 22 blocks, including both margins. `DrawBG_Bottom`
  and `DrawBG_Block3` (lines 238–274 and 354–389) replace the entering
  block in the corresponding band at a scroll-boundary crossing.
  `Deform_GHZ` starts the water shear at source Y 152, eight lines before
  the stationary water rows. The shear can therefore select a hill column
  that retained its earlier source when its neighbors were redrawn.
  The engine records those source columns in the scroll owner and resolves
  their descriptors through the existing retained background renderer.
  This models the level's draw decisions and their visible result using
  decoded tiles and includes the column history in rewind. It requires
  no VDP registers, bus operations, interrupts or timing simulation.
- **Animated tiles.** `AniArt_GHZ_Waterfall`,
  `AniArt_GHZ_Bigflower`, and `AniArt_GHZ_Smallflower`
  (`docs/s1disasm/_inc/AnimateLevelGfx.asm:43-108`) run in order.
  The waterfall and big flower tail-call the transfer routine when
  their timer expires. Later timers keep their value on that pass.
  The ROM advances this chain during `VBlank_TitleCards` as well as
  `VBlank_Levels`. The primary GHZ and Main2 ROM PLCs require 150
  nine-pattern-budget passes plus the initial arm pass. They drain
  after the ACT piece reaches its target, which is the shipped
  `FixBugs = 0` gate in `Level_TtlCardLoop`
  (`docs/s1disasm/sonic.asm:2814-2843`). The fixed branch checks every
  piece and inserts another wait before loading level data. The
  engine accounts for the initial queue, the four `Level_Delay`
  passes and the first level publication during entry assembly.
  Native observation confirmed that the animation state survives the
  level timer reset and holds during the palette fade.
- **HUD.** `Map_HUD_internal`
  (`docs/s1disasm/_maps/HUD.asm:4-19`) selects tiles $10–$17 for TIME
  and $08–$0F plus $00–$01 for RINGS. The previous shared mapping
  reused the R from SCORE and used one I for both labels. The S1 HUD
  now uses the decoded native label pieces. `Level_SkipClr` starts
  the timer before the four `Level_Delay` passes
  (`docs/s1disasm/sonic.asm`, lines 2901–2919 and 2957–2966). The following
  `VBlank_UpdateScreen` publishes the prepared picture and updates
  the TIME digits. The timer retains its gameplay value while the
  direct renderer projects that next HUD counter update. The model
  leaves the pause and timer-freeze gates in effect.

## Comparison

Compared all 540 complete-run replay rows 8303–8842 against the matching
BizHawk 2.11/GPGX run of Sonic 1 World REV01. The comparator uses prepared RAM
at movie frame `10886 + row` and the published picture at `10887 + row`.
It validates the prepared sprite list against the published list. It crops
native overscan, quantizes both RGB images to cartridge precision and masks
only SCORE from the full-picture count.

```sh
python3 tools/traces/compare_s1_ghz3_sprites.py "$native_capture" "$engine_capture" \
  --first 8303 --last 8842 --vram-endian big --full-picture --out "$comparison_csv"
```

| Region | PR #701 baseline | With this change |
| --- | ---: | ---: |
| Streamed hills sampled by water shear | 213,209 | 0 |
| Flower tiles | 50,257 | 0 |
| TIME and RINGS | 25,655 | 0 |
| Full picture with SCORE masked | 289,121 | 0 |
| Gameplay sprites | 0 | 0 |

The first pass with retained columns, label art and chained animation
left 275 differences in the sheared strip and 1,355 in the HUD region.
Adding the animation entry phase cleared the remaining scenery pixels.
The four timer passes left 271 TIME pixels across eight rollover frames. Applying the HUD
publication projection cleared those differences. The comparison and observations
only read native and engine state.

An additional clock comparison matched the published waterfall and flower
counters on all 540 rows. The gameplay timer matched the prepared native
timer through row 8837. The capsule stops the engine timer one tick earlier
than the native timer because the engine advances the timer after objects.
Both stop during the same displayed second, so their stock TIME digits agree
through row 8842.
