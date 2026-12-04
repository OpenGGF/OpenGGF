# Sonic 1 REV01 Green Hill background deformation

The [boss and capsule sprite audit](2026-12-03-s1-ghz3-boss-visual-parity.md)
matched the gameplay sprite pixels on GHZ3 complete-run rows 8303–8842.
The full 320×224 picture at that revision (`d0ccddaecf`) differed on all 540
rows, with 4,949–9,418 differing pixels per row after masking SCORE and
quantizing to three bits per RGB channel.

## ROM ownership

- `BgScroll_GHZ` (`docs/s1disasm/_inc/LevelSizeLoad & BgScrollSpeed.asm:313-328`)
  clears the three cloud accumulators on every REV01 level load.
  `Level_SkipTtlCard` (`docs/s1disasm/sonic.asm:2859-2866`) calls `DeformLayers`
  once before loading the level data. In the shipped `FixBugs = 0` branch,
  `LevelLayoutLoad` (`docs/s1disasm/_inc/LevelLayoutLoad.asm:66-77`) clears
  $800 bytes from a $400-byte layout buffer. The clear reaches the following
  cloud counters and resets the phase again. The fixed branch would limit
  the clear to $400 bytes. The engine keeps the shipped starting phase
  through its existing per-load scroll reset.
- `BG_ScrollBlockMap_GHZ`
  (`docs/s1disasm/_inc/Level Drawing (REV01).asm:952-954`) selects fixed
  background rows for layout Y 0–63 and 160–255.
  `DrawBG_RowForBGIndex`
  (`docs/s1disasm/_inc/Level Drawing (REV01).asm:1028-1047`) fills those
  rows from X zero across 512 pixels. The render-side layout addressing
  repeats those source rows every 512 pixels. The mountain and hill rows
  between them continue to read along the background layout.
- The water loop in `Deform_GHZ`
  (`docs/s1disasm/_inc/DeformLayers (REV01).asm:143-163`) divides a signed
  8.8 distance by $68, keeps the signed word quotient, then shifts by
  eight before accumulating. The previous combined 16-bit shift retained
  extra fractional precision and changed the source pixel on some lines.

REV00 uses its dedicated scroll routine and level drawing path. The REV01
operations above have no `FixBugs` conditional. The stock title-card loop in
this measurement uses the shipped `FixBugs = 0` branch
(`docs/s1disasm/sonic.asm:2814-2843`).

## Comparison

For replay row `r`, the prepared RAM state is read at movie frame
`10886 + r`, and the image and published graphics state at `10887 + r`.
The scroll observations use the RAM H-scroll table at $CC00, the following
published H-scroll table at $FC00, and the camera and cloud words. The
engine observer samples the scroll after stepping the standalone trace.
Neither observer supplies input to the engine.

```sh
python3 tools/traces/compare_s1_ghz3_sprites.py "$native_capture" "$engine_capture" \
  --first 8303 --last 8842 --vram-endian big --full-picture --out "$comparison_csv"
```

The full-picture column uses the same color quantization and SCORE rectangle
as the baseline. The comparator validates the RAM registration and published
sprite list before comparing images.

## Results

Native RAM showed one pre-loop cloud step followed by a reset before the
first main-loop pass. The upper cloud integer matched the native level
counter throughout the audit window. The replay and native level counters
both advanced from 8280 to 8819 over these 540 rows. Both planes' 224
H-scroll words and the background vertical offset matched on every row.
The native prepared and following published H-scroll words also matched
at the display's 10-bit precision. Applying the old water slope to the
observed native camera state changes 1,626 scanlines across 498 rows.
The new slope changes zero.

The full picture has **250–1,086 differing pixels on each of the 540
rows**, down from 4,949–9,418. The minimum is at row 8330 and the maximum
at row 8823. The sum fell from 4,225,653 to 289,121 pixels across the window
(93.2%). Gameplay sprite differences stayed at zero.

| Remaining region | Replay rows | Differing pixels across the window |
| --- | --- | ---: |
| Last eight source scanlines of the streamed hills, sampled by the water shear (background Y 152–159) | 8303–8842 | 213,209 |
| TIME and RINGS label region | 8303–8842 | 25,655 |
| Outside those regions | 8624–8631, 8643–8647, 8652–8842 | 50,257 |

The first eight water scanlines still draw from the streamed hill rows.
`DrawBG_Bottom` draws three 16-pixel blocks starting at Y 112, updating
only the entering column at each boundary. The native background retains
earlier column contents where the water shear reaches beyond those
updates. The current engine builds the hills directly from the wider
layout. The fixed cloud and lower-water rows have no differences away
from foreground and HUD coverage.

All 50,257 differences outside the hill and HUD regions fall on the
foreground flower tile addresses ($35C–$377). The native flower pixels
are opaque at 32,288 of those locations and show the background at the
others. The ROM's
`AniArt_GHZ_Bigflower` and `AniArt_GHZ_Smallflower`
(`docs/s1disasm/_inc/AnimateLevelGfx.asm:62-78, 81-104`) are reached only if
earlier handlers on the same pass did not transfer art, while the engine's
animator advances the handlers independently. The HUD differences stay
within the native TIME and RINGS letter area. Further work on retained
hill columns, flower transfers and HUD rendering is needed for a
zero-difference picture.
