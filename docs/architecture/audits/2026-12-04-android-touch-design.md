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
[rewind budget review](../../archive/2026/audits/2026-11-02-rewind-budget-hud-design.md#scores).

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

## Owner follow-up

The owner reviewed the merged build at `7e1a726cf3`. The table records that
review's overall scores and this pass's 3× assessment. Original 2400 × 1080
phone captures are under `target/touch-finish/` and the 3× copies under
`target/touch-finish/3x/`. The isolated tablet used 1920 × 1440. The
`contrast-*.png` captures use the production renderer over controlled white
and navy test fields or the recorded Angel Island intro backdrop. The black
side mattes expose seams through translucent controls.

| Surface | Pass | Type | Hierarchy | Spacing | Colour | Icons | Consistency | Clarity | Overall |
| --- | --- | ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: |
| Menu controls | Merged | 7 | 7 | 8.5 | 6.5 | 7 | 7.5 | 6.5 | **7** |
| Menu controls | Finish | 8.5 | 9 | 8.5 | 9 | 9 | 9 | 9 | **9** |
| Gameplay resting | Merged | 8.5 | 9 | 8.5 | 8 | 8 | 9 | 7.5 | **8** |
| Gameplay resting | Finish | 8.5 | 9 | 8.5 | 9 | 9 | 9 | 8.5 | **9** |
| Hub footer | Merged | 8.5 | 7.5 | 7 | 8.5 | 8.5 | 7 | 7.5 | **7.5** |
| Hub footer | Finish | 8.5 | 9 | 9 | 9 | 8.5 | 9 | 9 | **9** |
| Leave-game warning | Merged | 8.5 | 8 | 7.5 | 8.5 | 8.5 | 8 | 8 | **8** |
| Leave-game warning | Finish | 9 | 9 | 9 | 9 | 8.5 | 9 | 9 | **9** |

- **Menu controls.** The previous label was small and thin, and its grey
  fill and transparent disc lost contrast over both the title blue and
  the last save card. A gold authored check now reads as the primary action.
  Solid matching navy discs carry the check and the smaller Back arrow across
  the matte. Neither action fades at rest. Back has the same arrow silhouette
  as the pad's left direction. The pad itself can still cross the picture edge.
  Native examples are `s3k-data-select-bright` and `s2-menu-final-blue`.
  `contrast-menu-white` and `contrast-menu-dark` isolate the plate edges.
  The check and disc measured 12.96:1 on the white split-field capture.
- **Gameplay resting.** A fine ink keyline keeps the right and down arrows
  legible over grass and sky at the existing idle opacity. The light glyph
  stays visible over dark terrain. Across the controlled right-arrow samples,
  the keyline measured 13.85:1 against the plate on white and the interior
  measured 2.38:1 against the plate on navy. The latter limits dark-state
  clarity. The small pause and rewind marks have less internal clearance than
  the pad arrows. The fixed positions can put the pad over textured terrain.
  See `green-hill-rest`, `emerald-hill-rest`, `s3k-angel-rest` and `slots-rest`.
  `green-hill-pressed` and `emerald-hill-pressed` show the gold jump feedback.
- **Hub footer.** The single Help target floated beyond the hub's content
  edge and competed with the top navigation. Touch Help now lives with the
  other Advanced actions. The shelf keeps its compact text-only navigation
  and existing card spacing. Compare the bright Green Hill thumbnail in
  `hub-shelf-green-hill` with the navy title thumbnail in `hub-final-s2`.
- **Leave-game warning.** The single consequence line now shares the
  title's centre and closes the gap before the two choices. Amber links the
  consequence to the leaving action; the safe default keeps the gold focus
  frame. The authored warning icon still relies on text for the specific
  consequence. `leave-slots-dark` and `tablet-leave-slots` show the live
  warning. `contrast-leave-bright-scene` renders the same panel over the bright
  Angel Island intro as a controlled comparison.

Direct taps use the selection highlight already supplied by each game. The first
tap moves the highlight, and a second tap on the selected row confirms. The
gold check also confirms the selected choice. Hidden title choices still use the
pad to become visible. The S3&K Competition picker needs per-player selection
and animated arena hit targets, and the supplied dump cannot enter that mode.
Standalone Sonic 3 and Knuckles in Sonic 2 use separate title layouts and
retain pad navigation. The captures `s2-menu-final-row`, `s3k-title-row`,
`s1-level-row-selected`, `s2-level-row-selected`, `s3k-level-row-selected`,
and `s2-competition-mystic-highlight` show the resulting native focus.
The S1 and S2 level rows loaded their chosen Green Hill and Emerald Hill acts.
The S3&K row entered Slots, where Stay paused and Main menu were both exercised.
In Sonic 2 Competition, direct taps highlighted and confirmed Mystic Cave.
The same launch failed through the pad and check, at
`Sonic2CompetitionScroll.rows` with index 24 in an array of length 24.
The matching crash reports are `s2-competition-mystic-crash.txt` and
`s2-competition-pad-crash.txt`. The competition renderer stays outside this pass.

The Slots failure predates the Android touch pass. On an unmodified source
archive at `426db5ecc7`, the desktop build ran with Java assertions enabled on an
isolated X11 display. Open Slots from the debug level select, hold Escape as the
cage begins, wait about nine seconds at the shelf, then resume. The next reward
cage sound failed with the same `AudioCommandTimeline.record` frame-order
assertion. An earlier, faster resume logged a DAC snapshot warning and continued.
See `target/touch-finish/baseline-slots-assertions.log` and
`baseline-slots-shelf-long.png`. A resumed Sonic 2 title also hit the
frame-order assertion on its next music fade on Android. That separate
observation is in `android-s2-shelf-crash.txt`. No audio timeline fix is part of
this pass.

The implementation build at `1bc2f7bd51` passed all 867 cases in the full
`-Pguards` profile. The first run identified seven ownership, size and
package-boundary failures. The touch dispatcher now lives outside the
GameLoop root, the host preferences type lives with the platform, and the
mode table lives with the game layer. The guard rules were left intact. The
focused menu run recorded 127 passes and 13 cartridge skips in 140 cases,
including all 12 Mod API signature cases. Logs are `guards-first.log`,
`guards-final.log` and `focused-final.log`.

## Android follow-up, 2026-12-13

Reviewed the merged Android host at `ad8b5bd227`. The device checks used an
isolated Android 16 x86-64 emulator, SwiftShader, and Android tap and swipe
events at 2400 × 1080, 1600 × 720 and 1920 × 1440. No physical device was tested.

- On the original shelf a horizontal swipe did nothing, and tapping **Native
  4:3** in the Settings list left the picker open. The revised shelf moves
  one card on release. Vertical drags scroll lists without clicking a row.
  Settings draws and hits the same visible options within its centred page.
  Game Setup steps on either side of the value. The earlier whole-row split
  put both arrows on the same side. Tapping the label, resetting an override
  and saving back to the shelf all worked with touch.
- Tested with hardware controllers disabled. The virtual pad still drives
  Player 1. In Emerald Hill, first contact showed a cyan rim and **Slide**.
  Dragging right moved the thumb marker, lit the right arrow gold and moved
  the player. A steering contact stays assigned until release. Independent
  jump and steering contacts are covered by `TestTouchControls`. On the 4:3
  tablet layout the left-handed jump button covered the lives counter. The
  lower-left clearance now follows the control occupying that side.
- The Mystic Cave failure above reproduced while preparing the two-player
  level. Drawing the native menu zeroed the live player camera. Act 1 uses
  one third of camera Y minus 320 for the background in
  `SwScrl_MCZ_2P (s2.asm:16645-16672)`. The zeroed position put the row lookup
  beyond its 24 entries. The screen-space flush already supplies the draw
  origin. Preserving the camera allowed a direct-tap launch into split-screen,
  movement, pause, return to the shelf and resume.
- The baseline debug build reproduced the sound assertion after parking the
  Sonic 2 title, opening and closing Game Setup, spending about 15 seconds at
  the shelf, resuming and starting a one-player game. The next music fade
  tried to append behind sounds from the shelf. A regular rewind seek needs
  the later commands for replay. A shelf resume instead discards later events
  at the captured command and native-event positions, including a fade on the
  capture frame itself. The rebuilt debug APK resumed after 24 seconds at the
  shelf, reached Emerald Hill and accepted touch steering. The existing Slots
  confirmation remains in place.
- Both the original APK and an incremental rebuild failed the API 29 check
  with seven unreviewed references from four obsolete class files. Each
  Android build now compiles into a fresh temporary directory. The assembled
  APK passed the API check and the 30 bundled ES shader checks without new
  exemptions.

Local evidence is under `target/touch-review/`, including the `before-` and
`after-` menu captures, `r3-setup`, `r3-pressed`, `r3-steer`,
`mystic-before.log`, `mystic-after.log`, `title-resume-before.log`,
`title-resume-after.log` and `portability-baseline.log`.

### Independent control positions

The old handedness switch moved every control together. The updated
[Touch controls page](../../../android/README.md#choose-a-side-for-each-control)
sets the side of each control separately and keeps a one-tap **Swap sides**
action. Movement and Jump can share a side. Jump then sits above the
movement pad, outside the region where a new finger starts steering.
Pause and Rewind share the top edge with separate touch targets.

The Android 16 phone emulator upgraded from `cf96e45133` with the previous
left-handed layout enabled, 80% opacity and vibration off. All three settings
survived. Cancelling a swap restored the draft's original values. Saving all
four controls on the left and restarting kept that choice. Moving only
Movement and Pause to the right while paused took effect on resume. The
4:3 tablet loaded those positions and ran with all four controls on the right
at 125% size. Confirm, steering, Rewind and Pause responded on that side.
`TestTouchControls` checks all 16 combinations at the largest size on phone
and tablet geometry and tests simultaneous Jump and steering with two contacts.

The hosted test job on `cf96e45133` failed `TestNetIsolationRules.NET_STACK_IS_ENGINE_FREE`.
Running that test against the PR and its unmodified base `ad8b5bd227` reproduced
the same 11 calls on both. Ten reference `HexBytes` and one references
`EngineMappers`. They arrived with the original Android port. The network
isolation rule and its callers are unchanged in the touch follow-up.
