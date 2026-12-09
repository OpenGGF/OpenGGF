# LBZ laser-head flight — 2026-11-29

The flight candidate stays on the unmerged `bugfix/ai-lbz-laser-heads` branch
at `38c01422e4c21e8ba290c81687847b9588a4fd61`. Its parent, `d3389e3f53`,
records the original decision to park. [Held candidate commit](https://git.openggf.com/OpenGGF/OpenGGF/commit/38c01422e4c21e8ba290c81687847b9588a4fd61)

## Diagnostic run

The input was the native BizHawk 2.11 / Genesis Plus GX Knuckles LBZ2 BK2 at
offset 222779. The three sequential runs of
`TestS3kKnucklesLbz2BigArmTraceReplay` used base `d5335e3b25`, a verified
S3&K ROM, and a read-only post-dispatch slot and RNG probe. The runs compared
6,309 rows each with zero skipped tests. The flight run applied the held
production change. The third run additionally used the ROM's half-open
`[-$10,+$10)` Big Arm grab bounds and exercised the corresponding focused
boundary test. [Recording metadata](../../../src/test/resources/traces/s3k/runs/s3k-knuckles-complete-superemeralds/lbz_2/metadata.json)

- The flight probe measured heads 11 and 12 at Y `$03B1` on row 1086. Native
  records place both at `$03A9` on that row.
- Develop reported 263 error groups. Flight reported 269, with 11 newly
  mismatched row/field cells and 393 corrected. Knuckles's Y first changed
  at row 2110 from `$03AF` to `$03C8` with flight. The recorded Y was
  `$03CC`. The first new mismatch was X at row 2909, where develop and
  native were `$43BC` and flight was `$43B4`.
- The flight-plus-bounds diagnostic measured 317 error groups. The slot probe
  saw Knuckles at `$4389,$03CC` on row 2114 and snapped to slot 23 at
  `$437B,$03C8` on row 2115. Native first grabbed at 2122. The first new
  report cell versus develop was the player mapping frame at row 2123.
  The focused boundary test passed.

The shorter bolt lifetime changes the seed before Big Arm's second movement
selection. The separate phase-one shower lifetime discrepancy and early
grab remain. Flight and the grab-bounds experiment both missed the replay
acceptance threshold, so the candidate stays parked.
[Slot analysis and removal condition](../../status/s3k-known-bugs.md#lbz-final-boss-laser-heads-skip-their-obj_flickermove-flight--2026-11-01)
