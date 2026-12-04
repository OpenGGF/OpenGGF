# Android touch controls design review

## Capture provenance

Baseline `c3493e907e` and implementation builds at `d52efcd325`,
`13cb12c4f7`, `0e74a10cb3` and `2810d6301f`. Debug Android APKs were built with `python3 tools/android/build_apk.py`. Captures came from the
headless Android 16 `openggf-touch36` emulator with host GPU rendering. Input
was delivered as Android taps, holds and edge gestures. The phone was
2400 × 1080 at 420 dpi. The tablet check used a 1920 × 1440 display override
at 320 dpi on the same emulator. Original PNGs and nearest-neighbour
3× review copies are in the worktree's `target/touch-validation/` and
`target/touch-validation/3x/`, respectively. See the
[menu rubric](2026-10-27-menu-design-review.md#rubric) and the
[rewind budget review](2026-11-02-rewind-budget-hud-design.md#scores).

| Context | Baseline capture | Implementation capture |
| --- | --- | --- |
| Gameplay resting, bright | `baseline-s1-bright-rest`, `baseline-s2-bright-rest`, `baseline-s3k-bright-rest` | `after-s1-play-rest`, `after-s2-play-rest`, `after-s3k-play-rest` |
| Gameplay held, bright | `baseline-s1-bright-pressed`, `baseline-s2-bright-pressed`, `baseline-s3k-bright-pressed` | `after-s1-play-pressed`, `after-s2-play-pressed`, `after-s3k-play-pressed` |
| Dark or transitioning pictures | `baseline-s1-title`, `baseline-s2-title`, `baseline-s3k-title` | `after-demo-skip`, `final-s3k-native-title` |
| Special stages, darker backgrounds | — | `final-s1-special`, `final-s2-special`, `final-s3k-special` and the corresponding held shots |
| Tablet | `baseline-tablet-s1` | `final-tablet-s3k-rest`, `final-tablet-s3k-pressed`, `final-tablet-s3k-special`, `final-tablet-s2-special`, `final-tablet-s1-results` |
| Bonus stage | — | `final-s3k-bonus`, `final-s3k-bonus-pressed` (Slots) |
| Menu controls | `baseline-s3k-data-select` | `final-s3k-slot-fresh`, `after-s2-options`, `final-s2-competition-menu` |
| Touch pause | Baseline only shows the PAUSE plate | `after-s1-pause` (first pass), `final-pause`, `final-slots-loss-confirm` |
| Touch settings | — | `final-touch-settings`, `final-touch-settings-edited` |
| Touch footers | `baseline-hub`, `baseline-your-games`, `baseline-s3k-notice` | `final-hub`, `final-settings-saved`, `final-s3k-warning` |

The bright gameplay shots cover Green Hill, Emerald Hill and Angel Island.
The dark boot and title shots judge whether controls disappear when the
picture stops accepting play input. They do not substitute for an equivalent
dark gameplay before-and-after pair. Darker playable examples come from
the Special Stages after the change. The first playable captures used the
interaction APK. The current APK retains their 20:9 gameplay geometry and glyphs.
The Pause and menu rows below use the final APK, which tightened the panel and
enlarged the OK label after the first visual pass.

## Scores

Scores describe the weakest pictured state in each row. Overall is holistic.
A dash means the baseline lacked the surface.

| Surface | Pass | Type | Hierarchy | Spacing | Colour | Icons | Consistency | Clarity | Overall |
| --- | --- | ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: |
| Gameplay resting | Before | 8.5 | 8 | 7.5 | 7 | 8 | 8 | 7.5 | **7.5** |
| Gameplay resting | After | 8.5 | 9 | 8.5 | 8.5 | 8.5 | 9 | 8.5 | **9** |
| Gameplay held | Before | 8.5 | 8 | 8 | 8.5 | 8 | 8.5 | 8.5 | **8.5** |
| Gameplay held | After | 8.5 | 9 | 8.5 | 9 | 8.5 | 9 | 9 | **9** |
| Native menu controls | Before | 8.5 | 6.5 | 8 | 7.5 | 6 | 7 | 6 | **7** |
| Native menu controls | After | 9 | 9 | 8.5 | 8.5 | 8.5 | 9 | 9 | **9** |
| Touch pause | Before | — | — | — | — | — | — | — | — |
| Touch pause | After | 9 | 9 | 8.5 | 9 | 8.5 | 9 | 9 | **9** |
| Touch settings | Before | — | — | — | — | — | — | — | — |
| Touch settings | After | 9 | 9 | 8.5 | 9 | 8.5 | 9 | 9 | **9** |
| Touch footers | Before | 8.5 | 7 | 8 | 8.5 | 8.5 | 8 | 7 | **8** |
| Touch footers | After | 8.5 | 9 | 8.5 | 9 | 8.5 | 9 | 8.5 | **9** |

### Gameplay controls

- Baseline Jump used a much larger glyph than the direction arrows, which
  became hard to identify against Green Hill's flowers and Emerald Hill's grass.
  The oversized glyph competed with the playfield at rest and when held.
  The same quiet rim bisected the bright terrain and the black bars. At tablet
  aspect the pad also crossed the lives display.
- The revised arrows have dark underlays and more even apparent weight.
  Gold still identifies the held control. A stronger navy fill separates the
  circle from the scenery, and idle fade drops the whole group together.
  The phone positions stay fixed. The tablet pad sits above the lives lane.
- Type stays at 8.5 for the fixed-grid authored symbols. A tablet still
  spends some picture space on the lower corners. At rest, a faded rim can
  lose definition against dense terrain. The small Pause and Rewind glyphs
  have less internal clearance than the main action glyph.

### Native menus, Pause and Settings

- Baseline Data Select looked like gameplay. An up-arrow implied jumping,
  the upper triangle implied Start, and neither identified how to go back.
  The button intersected the edge of the last visible save card and took
  on the light card's fill colour. The new OK uses the engine label face
  and the secondary circle shows a left-arrow Back. The partial card at
  the far right can still sit behind part of the circle. Selecting a card can
  scroll the list, so the second tap follows the highlighted card. The Back glyph
  shares its shape with the pad's left arrow, and a dimmed edge remains
  less distinct over the light save art.
- The first Pause panel repeated PAUSE in the corner and left excess space
  below its rows. The final panel puts one pause mark at the header and
  gives the three rows matching vertical gaps and action icons. The loss
  prompt leaves more space before its choices than the normal panel.
  The cartridge glyph on Main menu depends on its label for the exact action.
- Touch Settings uses the existing Settings header, focus and toggles.
  Light label/help rows share a column, and percentages and toggles share
  a right edge. The button gap is more generous than the row gaps. The
  picture and balance glyphs identify size and opacity with their labels.

### Footers

- The baseline hub duplicated Start and Quit, and used Game where the cards
  already changed the game. Duplicates made the footer compete with the
  primary launch row. The warning duplicated Continue as Select.
- The hub keeps Help, the warning keeps Back, and Settings gives Details
  and Back larger touch frames. Compact footer caps keep the same fixed
  pixel scale. Touch targets stay within a shallow strip, with text alone
  identifying the action. Some engine pages, including setup steps, still
  repeat a visible confirmation in the footer.


## Interaction and verification

- The first-run guide imported all three cartridges from Download. The folder
  explanation appeared before opening the folder picker. Continue on the S3&K
  warning worked by touching the main button.
- Sonic 1, Sonic 2 and Sonic 3&K all suspended to the shelf through the touch
  pause panel. An Android edge gesture opened it in Sonic 2. Touch Settings
  opened both from the shelf and during a pause. All four values could be
  changed and saved. The emulator does not establish physical vibration feel.
- A tap on an empty S3&K Data Select card highlighted it. A second tap on the
  highlighted card started the game and created its save. Two taps on an
  occupied card loaded the existing game. The Sonic 2 title and Options could
  be operated through the pad, OK and Back. The Sonic 2 Competition menu
  admitted directional navigation and Back. Sonic 1 has no retail Options
  page. Tap-to-select and tap-to-confirm cover Data Select and the Sonic 2
  Options boxes. Title, level select and competition choices use the pad.
- Startup level select was enabled in the isolated emulator's debug config.
  Navigation in all three level selects, all three Special Stage visits and
  the S3&K Slots bonus stage used touch. The Sonic 2 attract demo responded to
  Skip and left the demo. S3&K Competition reached its title exit, which
  rejected the provided dump with `Cannot open ROM-native Competition`.
  That mode requires the pinned original cartridge fingerprint.
- Suspending and resuming Slots before its reward item sound raised
  `AudioCommandTimeline`'s frame-order assertion. The touch pause panel now
  requires confirmation and uses the existing return path for Slots.
  Cancelling stayed paused and confirming returned to the shelf without a
  Resume card. The engine audio timeline fix is still open.
- The focused Maven run at `d52efcd325` recorded 210 passes and 106 media skips
  across 316 cases, with no failures or errors. JUnit ran through
  `tools/testing/maven_queue.py` with `-Dmse=off` and
  `-Dopenggf.headless.gl=surfaceless-egl`. All 53 follow-up cases at
  `13cb12c4f7` passed, including the Mod API signature and platform linkage
  guards. The provided S3&K dump ran on Android but does not match the pinned
  SHA-1 for the ROM-gated Java tests. The matching KiS2 dump was also absent.
- The first suspension run found duplicate published-world reads and a
  rendering fixture that supplied no sprite manager to its mock ready runtime.
  The renderer fault reproduced at the same test line on the exact
  `c3493e907e` source archive. The final suspension run at `f412828cd7`
  passed all 94 cases, including the original picture assertions. Logs
  `suspension-first-run.log`, `suspension-baseline.log` and
  `suspension-final.log` preserve the outcomes.
- Remaining visual limits are the missing baseline dark gameplay matches,
  the incomplete tablet matrix, and no fresh images of credits, competitive
  results or every bonus-stage variant. The scores apply to the pictured
  states. The requested complete bright/dark comparison across both shapes
  remains open.
