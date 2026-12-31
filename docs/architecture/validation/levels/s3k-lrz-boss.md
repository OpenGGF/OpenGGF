# S3K Lava Reef boss act coverage matrix

[Campaign death check](../../../../src/test/java/com/openggf/tools/TestS3kSpecialEventsDeath.java)

The test starts at the late entrance and waits for the diagonal scroll
before killing Sonic. `loc_59E46` (sonic3k.asm:119749-119760) stops
dispatching the camera movement on both axes and the player clamps.

[Recorded route, December 2026](../trace/2026-12-14-five-game-trace-validation.md).
The legacy movie carries 144 rings and 4 minutes, 19 seconds, 36 frames in
the PreLevel bank. The one-time timer restore on the destination event
removes 39 extra tally frames. Check Tails’ platform edge against the native
sprite width, separately from the solid width.

A 528 Native checkpoint probe (30 December 2026) advanced the boss special
event with the player kept ahead of the camera. The mask remained through
all 45 stationary updates, cleared on the first moving update and stayed
clear through 341 scrolling updates. The event restored the lower bound
at `$A00`. This checks the mask geometry independently of platform traversal
and the full fight.

Routine selection update (2026-10-27): the reviewed full configuration products
and long cold-campaign qualifications in the [local budget record](../../research/2026-10-27-local-validation-cost.md#thirty-minute-local-command-target)
now require explicit `exhaustive-audit`. Short real contact, lifecycle and
restore/forward witnesses remain routine. Historical qualification rows retain
their original source/input scope; a current smoke pass does not renew deferred
cold reachability, accumulated route state or every replay window.

Game / canonical zone / act: S3K `S3K_LRZ_BOSS`, engine zone `$16` act index 0,
ROM `Current_zone_and_act = $1600`, SKL object set. The act shows the Lava Reef title card
on a level-select load and none on the Act 2 handover (`Act3_flag`, `loc_62B6`).
Character route: Sonic + Tails and Tails alone only — Knuckles never enters `$1600`.
Flash sequence, autoscroll, end boss, capsule and `Obj_StartNewLevel $2D` at `($FE8,$5E0)` to
Hidden Palace `$1601`. Owning plan: [LRZ bring-up](../../plans/2026-09-17-lrz-bring-up.md).
Status: carry/title suppression, screen stages, flash, autoscroll, platforms/lava,
end boss and HPZ exit implemented. A12820-frame fresh boss-act route completes
with declared initial fire shield/37rings. Native presentation/timing and the full
route product remain incomplete; see the dated evidence below. The ordinary
native320 Sonic+Tails cold Act1 chain now completes both acts and this boss act
in53047 inputs, zero deaths, reaching playable HPZ. The route arrives without
a shield and collects the placed fire shield before the fight; see
[cold completion](#ordinary-cold-lrz-completion-2026-09-25).

Incoming: LRZ2 `loc_63C14` with the Act 3 carry (`Act3_flag`, `Act3_ring_count`, `Act3_timer`,
`Saved2_status_secondary`), level select `$1600`, star-post respawn (`LRZ3_ScreenInit` P1 X >=
`$480`). Outgoing: `$1601`, which closes the Hidden Palace entry dependency recorded in the
[HPZ matrix](s3k-hpz-act.md).

Widths / donors / characters / teams (support authority `LaunchProfile.sanitizedFor`,
same roster as HPZ and DDZ): widths 320/352/400/528/800; supported character/donor pairs
off x {Sonic, Tails, Knuckles}, S1 x Sonic, S2 x {Sonic, Tails}; teams: solo, Sonic+Tails,
S1 Sonic+Sonic duplicate, S2 Sonic+Tails, Sonic+Tails+Knuckles at 800.

Five claims are tracked separately and never aggregated: **implemented**, **cold-reachable**,
**rewind-verified**, **native behaviour matched**, **visually matched**. Nothing below certifies
the act.

Placement baseline (`TestS3kLrzPlacementCensus`): 35 placed objects, of which **0 build a
`PlaceholderObjectInstance`** (8 before the September 22 platform work); 52 live rings (53 records minus the
leading `(0,0)` sentinel). The end boss, capsule, `StartNewLevel`, dome platform and Death Egg sprite are
event-spawned and are not in the placement list.

## Native widescreen checkpoint return (2026-12-28)

`TestLrzBossBonusReturn` starts Sonic with Tails and Knuckles at the boss
checkpoint with 50 rings and a 352-pixel Native picture. It jumps into the
stars, lets Sonic fall out of Gumball and checks the checkpoint, team and
camera when play resumes. `LRZ3_ScreenInit` (sonic3k.asm:119356-119388) puts
the camera at `($920,$2F0)` beyond the opening autoscroll. The return title
card needs all four module slots. An offscreen preview of the opening
controller must leave them alone. This positioned test covers the return
only. The cold route and native timing gaps below remain separate.

## Boss Rush departure (2026-12-14)

TestBossRushIsland holds the next load on every departure from the
pool, including Tails, retries and combined routes. Compare the
background and sprite-free terrain to the wrapped pre-fight plane
at both widths. The capsule test keeps the palette child alive outside
the runway and checks that only its own line changes after the exit.
The registry-free test takes the fire line directly from the ROM. The 426-wide preset on
`f77ffc8510` first differed at (75, 0), where the boss palette made
a dark grey tile black. See the [palette ownership and wait samples](../../designs/2026-12-12-boss-rush-cartridges.md#lava-reef-2-departure-on-14-december).
This test covers the hosted exit. The campaign route below still owns
the ordinary capsule and map transition.

## Current route qualification (2026-10-13)

On common dependency `d9b11f7db` (from `8438d7040`),
`TestLrzWideBossColdRouteCapture#coldWideTeamClearsBossAndReleasesHiddenPalaceWithRepeatableWorld`
now passes the original 50,659-input pair800 cold chain and its full-registry
restore/forward checks. The native HPZ endpoint Y2796 remains unchanged. The
combined Knuckles/pair800 command passes two tests, zero failures/errors/skips,
in 46.445 seconds Maven time. The source/movies/assertions in these route tests
are unchanged.

The prior Y524 failure came from deferred assembly after the omitted title:
the same actor stayed registered/camera-focused but was parked at 0/0, selecting
HPZ's upper-route camera branch. Completing the production boundary closes
that negative. On `f7d1aea0b`, the repaired native320 Sonic+Tails53,047-input
cold chain also passes `TestLrzBossColdRouteCapture` with its unchanged boss
health, placed fire-shield, ring28 approach, capsule/results, HPZ393/2796/ring3
and full-registry restore/forward assertions. The four-case run has three green
HPZ identities and one arrival-door failure; the separate actual-open checkpoint
repair now passes that fourth identity. Source HUD rings are borrowed only during
the locked fresh boundary: destination HPZ publishes its captured zero, while
LRZ's native Act3 ring5 continuation bank remains intact.

Ordinary native320 solo Tails now completes the whole cold chain in62,524 inputs
on parent `dd563ef67` plus the final input/checkpoint changes. It preserves the
qualified36,714-input middle prefix, loads the boss act at53058, arrives without
a shield and collects the placed FIRE shield with12 rings before the arena.
`TestLrzTailsColdRouteCapture#coldTailsCompletesBossActAndReachesPlayableHiddenPalace`
passes all health values0..14, real capsule/results, no hurt after that earned
approach, and HPZ393/2800/ring3 with released player control. All62 boss/HPZ
45-input full-registry restore/forward spots pass. Native HPZ load62402 borrows
source HUD rings only during presentation; release62403 publishes destination
zero before ordinary pickup. The final Act1/Act2/boss three-method selection
completes3 tests,0 failures/errors/skips,37.95 seconds in class (1:02 minutes
Maven time). Broader products and native/pixel claims remain open.
See the [October 13 follow-up](../../plans/2026-09-17-lrz-bring-up.md#playable-completion-follow-up-2026-10-13)
for exact execution and remaining blockers.

## Obligations

| Obligation + spot | Contract / oracle | Config cases | Test binding | Implementation | Result (revision) | Gap / action |
| --- | --- | --- | --- | --- | --- | --- |
| BASELINE: placed object and ring census | `LRZ3_Sprites` `$1FCBA2` (35), `LRZ3_Rings` `$1FCD82` (53 records, 52 live) | native | `TestS3kLrzPlacementCensus` | implemented | pass, `3418eba6e` | Ratchet target 0 placeholders |
| ENTRY: `$1600` resources, title card, Act 3 carry | `Sonic3kLevelResourceProfile`; `Act3_flag` skips the title card and the `loc_62CC` Kos/Nem drain loop; `LRZ3_ScreenEvent` stage 0 (`loc_59B1C`) restores rings and timer | native | `TestS3kLevelContinuationHeadless`, `TestLevelContinuationCarry`, `TestS3kLrzBoulderCutsceneHeadless` | implemented | focused pass, 2026-09-22 | DEZ adoption, native entry-loop timing and remaining screen stages still open |
| ENTRY: star-post respawn branch | `LRZ3_ScreenInit` P1 X >= `$480`: camera `($920,$2F0)`, `Special_events_routine = $14`, `Events_bg+$00 = $10`, `Events_bg+$02 = $2D`, `Events_routine_fg = $C`, `Pal_LRZBossFire` -> `Target_palette_line_2`; preserves saved player position (the `$9C0/$36C` writes address stack RAM) | native + wide/donor | `TestS3kLrzBossCameraHeadless` | implemented | 17 checkpoint cases pass, 2026-09-22 | Full respawn route still needs the platform/boss graph |
| PRESENT: scroll handler registration | `$1600` must not use `SwScrlHpz`; `$1601` must keep it | native | `SwScrlLrzTest`, `TestS3kLrzScrollRegistrationHeadless` | implemented (`$1600` selects `SwScrlLrz3`; `$1601` retains HPZ) | focused pass, 2026-09-22 | stage reachability remains open |
| PRESENT: `SwScrlLrz3`, shimmer and per-column VScroll | `LRZ3_BackgroundEvent` five stages `0,4,8,$C,$10`; `word_5A106` = `$310` then 18 x `$10`; `sub_59D82/59DA2/59DBC`, `sub_59DDE` | native + wide | `SwScrlLrz3Test` | scroll/shimmer/column rendering implemented | 581 native frames matched, 2026-09-22 | stage owner and boss allocation implemented; complete native timing/pixel matching remains open |
| PRESENT: animated tiles and palette | `AnimateTiles_LRZ3` channel 0 only at tile `$170` (`loc_2833C` returns for `Current_zone $16`); `$1600` AniPLC entry is `AniPLC_NULL`; `AnPal_LRZ3` gate `Palette_cycle_counters+$00` in {0, `$80`, 1} | native | `TestS3kLrzPatternAnimation`, `TestS3kLrzBossPaletteCycling` | implemented | ROM pixel/color oracles pass, 2026-09-22 | flash graph publishes palette modes; complete native frame alignment remains open |
| EVENT: Death Egg flash sequence | `LRZ3_BackgroundEvent` stages, `Obj_CollapsingBridge` spawn at `($60,$4D0)` | five widths | `TestLrzAutoscrollGraphHeadless` | implemented | flash, release, missile graph and full-world replay passed in the September22 campaign | Native art-admission timing and matched pixels remain open |
| EVENT: autoscroll | `Special_events_routine $14` (`loc_59E46`), seven stages; thresholds X `$410`, Y <= `$330`, X `$650`, Y <= `$2F0`, X `$910`, Y >= `$320`, X `$BBF` with P1 X >= `$C50`; `sub_59F82` push at `Camera_X + $10`, kill on `Status_Push`, right cap `Camera_X + $120` | native + wide/donor | `TestLrzBossAutoscroll`, `TestS3kLrzBossCameraHeadless` | implemented | focused pass, 2026-09-22; 1635 native moving dispatches match arithmetic | Preserve 32px right margin at wide widths; flash graph implemented; ordinary native320 Sonic+Tails cold chain now completes; other cold products remain open |
| OBJECT: `$9E` autoscroll controller, `$AD` platforms (7), `$6E` lava blocks (6), `$8B` sprite masks (2) | `Obj_LRZ3Autoscroll`, `Obj_LRZ3Platform`, `Obj_InvisibleLavaBlock`, `Obj_SpriteMask` | native | `TestS3kLrzPlacementCensus`, `TestSonic3kInvisibleHurtBlockHObjectInstance` | `$6E` and `$AD` implemented; `$8B` reads ROM mapping frame and enables SAT masking | platform graph/rewind and 900-frame checkpoint capture, 2026-09-22 | `$9E` and boss-driven stream implemented; allocation failure, reused-slot reads and graph replay covered by `TestLrzAutoscrollGraphHeadless` and `TestLrzEndBossEncounterHeadless`; native320 Sonic+Tails cold route completes; broader products remain open |
| OBJECT: `$0F` collapsing bridges (8) use `Map_HPZCollapsingBridge` | `Obj_CollapsingBridge` picks the HPZ mappings for `Current_zone $16` by ROM design | native | — | implemented (shared switch already matches) | classification pass | Art under it unverified: open question, slice 9 |
| BOSS: end boss and lava surface | `Obj_LRZEndBoss` `collision_property $E` (14 hits), `off_79812` six routines; `Obj_59FC4` `SolidObjectTopSloped2`, push `Events_bg+$14`; shared `HScroll_table+$110` table | native | `TestLrzBossLavaSurface`, `TestS3kLrzBossCameraHeadless` | lava surface and14-hit boss/mine graph implemented | `TestLrzEndBossEncounterHeadless`:25 positioned width/donor/roster completions with peak/defeat/capsule/results replay passed in September22 campaign | Native320 Sonic+Tails cold carry now completes; native320 solo Sonic completes cold with the placed fire shield ([2026-10-16](#solo-sonic-cold-fight-2026-10-16)); other route products and native capsule slot/pose/timing remain open |
| LOAD: defeat -> capsule -> `$1601` handoff | `loc_79998`/`loc_79A30`, `mus_LRZ2` fade, `$EC0` gradual, `StartNewLevel $2D` | five widths and five supported donor/roster cases | `TestLrzEndBossEncounterHeadless#realMineFightCapsuleAndResultsPublishTheHiddenPalaceTransition` | implemented |25 positioned completions and declared-shield fresh route reach HPZ | Native320 Sonic+Tails cold carry now completes; lifecycle/route breadth and native capsule slot/pose remain open |
| ORACLE: strict segment replay | `TestS3kSonicTailsHpz22SegmentTraceReplay` (LRZ3 autoscroll), `TestS3kSonicTailsHpz222SegmentTraceReplay` (boss -> `$1601`), Tails equivalents | `-Ptrace-segments` | — | — | see [trace frontier log](../../../status/trace-frontier-log.md) | Slice 11 |

## Execution evidence

Worktree `.worktrees/ai-lrz-bring-up`. Slice 0 evidence is shared with the
[Act 1 matrix](s3k-lrz-act1.md). Baseline media: `~/Videos/OGGF/lrz-bring-up/raw-00-lrz3-before/`.

## September 22 camera/event slice

Worktree `.worktrees/ai-sk-zone-completion`, parent `59baeab3c`. Queued
`TestLrzBossAutoscroll,TestS3kLevelContinuationHeadless,TestS3kLrzBoulderCutsceneHeadless`
passed 39 tests at 16:30 BST, no failures/errors/skips. Expanded real-world
`TestS3kLrzBossCameraHeadless` passed 18 at 16:34 BST, no failures/errors/skips:
17 checkpoint viewport/donor/team cases plus foreground signals, terrain edits,
and full-world restore/forward comparison. Initial fixture failures came from
post-load ground snap (Tails) and capturing an unstepped sprite graph; the tests
now use the fresh-entry lifecycle and advance the complete world before capture.
No runtime adjustment was made for those fixture failures.

The native original movie observer recorded 20201 consecutive frames. It includes
the initial autoscroll, bonus-stage detour/checkpoint re-entry and the full boss
completion. All 1635 moving special-event dispatches agree with the ported fixed
point arithmetic; unchanged emulator frames were excluded from that motion check.
This does not certify frame-clock admission, the unimplemented flash/boss graphs
or visual parity. See the campaign audit for the native encounter observations.

## September 22 end-boss candidate (not certified)

On parent `3fbb61e7c`, the background arena owner and 14-hit boss/mine graph are
implemented in the working tree. Short startup lifetime and removed-parent/child
restore/forward checks pass (`TestS3kLrzBossPlatformsHeadless`, 19 tests, 18:10 BST).
The original checkpoint movie reaches defeat but hurts the player at capture
frame 2777 and dies at 5903 before results. Clip 43 shows only the first cycle.
A native stalled frame precedes a consistent one-frame boss offset; diagnostic
alignment matches 4584 root state rows but is not a strict replay pass.

Startup/launch allocation prefixes, negative player/fire-shield attacks, mine
publication and explosion failure/RNG order now pass. A real authored checkpoint
fight reaches capsule/results and playable `$1601`; full-world restoration and
forward replay pass at peak graph (13), defeat, capsule opening and results.
The 96-test focused selection passed at 18:41 BST without failures/errors/skips.
Clip 44 records the completion with explicit initial fire shield and 37 rings,
native Sonic + Tails, width 320; no hurt/death in 7300 frames.
At 18:46 BST, 25 complete checkpoint fights pass across five widths and native
Sonic solo/team, native Tails solo, S1 Sonic and S2 Sonic + Tails; every case
includes the four restore/forward checks. Stream allocation failure/retry and
reused-slot reads also pass. Palette disable/pause/resume is covered at 18:49 BST.
Capsule child-slot fidelity, native palette row timing, hardware admission and
cold entry remain open. See the [campaign audit](../../audits/2026-09-22-sk-zone-bring-up.md)
for failures, rejected approaches and provenance. The obligation rows above now reflect this implemented state; their open
acceptance limits remain separate from the historical candidate narrative.


The subsequent cold-entry candidate implements `$9E` and reduces the census to
zero placeholders. Five widths pass the flash/release and whole-world
remove/restore/forward checks; failed flash allocation and partial missile
allocation have independent short tests. Clip 45 covers the first 1500 frames.
The native comparison matches 203 frames before an art-loading admission stall;
this is not full trace parity. The extended route found a real bonus-return
load-order defect and a mistaken stack-write/player-position interpretation in
the earlier checkpoint setup. Those fixes and renewed route evidence are in
progress; see the campaign audit. Earlier clips retain their recorded setup.


The corrected candidate now has a continuous fresh boss-act route through the
bonus detour, all boss phases, capsule/results and playable HPZ: 12820 recorded
frames, no hurt/death, HPZ load at 12700. Clip 46 replaces the earlier positioned
setup as current route evidence. Initial fire shield and 37 rings are declared;
input alignment at bonus return is authored, not a strict native replay claim.
125 camera/encounter/rewind/required S3K checks, 106 cold graph/return/art/burst
checks and 23 structural checks pass (19:17–19:19 BST). The earlier fixed shield
rebind order was replaced with captured dynamic-list ordering. Remaining native
capsule slot/pose, timing-admission and full route-product obligations remain.


## September24 status reconciliation

On7691f0eb3, reconciled the obligation rows with the production flash/controller,
boss/mine/platform-stream and capsule/results owners and their existing tests.
Earlier rows incorrectly retained “not implemented” after the September22
encounter gate and fresh route evidence. This is a documentation correction,
not a new test pass or native certification. The ordinary cold carry
continuation now clears the initial lava gap, staircase and upper corridor,
then lands on the first lava platform at2700/901 with18 rings. Controller
authoring continues without seeded shield/rings.


### Cold autoscroll traversal (2026-09-24)

Fresh replay on7691f0eb3 uses45523 inputs from cold Act1, zero deaths, and
ends on the first lava platform at2700/901 with18 rings and live Tails. Input:
`$VIDEO_ROOT/lrz-bring-up/campaign-20260924-route-author/cold-boss-checkpoint-wait/variant-1.bk2`.
Video `$VIDEO_ROOT/lrz-bring-up/campaign-20260924-cold-boss-autoscroll-320/capture.mp4`
films43761–45522 (1762frames). All state rows checked for death, stills44806
and45522 inspected, and the full video decodes. This is cold reachability and
engine presentation evidence, not a new rewind or native-parity pass.

Running continuously against the autoscroll's native right cap gives shorter
world-space jumps than Sonic's nominal X velocity suggests. The successful
route jumps again from the collapsing bridge before its edge, climbs the
solid steps, and delays the final checkpoint-ledge jump to land on the lava
platform. Continuous early hops miss later platforms; the remaining platform
crossing and cold boss fight are still open. No camera, movement or geometry
logic was changed to accommodate these controller attempts.


### Ordinary cold LRZ completion (2026-09-25)

Onfcd861c25 plus the preserved input/test slice, native320 Sonic+Tails completes
Act1, Act2 and the boss act from ordinary cold entry in53047 inputs, zero
deaths. There are no initial position, shield, rings or emerald writes. The
placed fire-shield monitor at2792/1153 is broken during the route, after
arriving in this act without a shield. The encounter retains28 rings without
hurt; the exit loads HPZ at52926 and ends at393/2796, three rings, live Tails
and player control. Input: `lrz-boss-sonic-tails-cold-hpz-320.script`/`.bk2` in
`src/test/resources/routes/s3k/`; both pads through43761 match the preserved
Act2 arrival fixture exactly and the author/loader round trip passes.

`TestLrzBossColdRouteCapture` adds62 full-registry restore/45-input replay
spots over flash, missile release, autoscroll changes, bridges/stairs/platforms,
monitor pickup, arena descent, mine cycles, defeat, capsule, results and HPZ.
No replay crosses a load; destination spots are independent after the handoff.
The test observes real boss/capsule/results publication and asserts earned
fire shield, no encounter hurt, destination state and roster.

Fresh video `$VIDEO_ROOT/lrz-bring-up/campaign-20260925-cold-boss-hpz-320/capture.mp4`
films45523–53046 (7524frames). All53047 CSV rows have zero deaths and there
is no hurt from46515 onward. Stills47340,51840 and53046 inspected; full video
decode passes. This is engine presentation evidence, not matched native pixels.

Rejected controller attempts are useful distinctions: running off each moving
platform misses the next landing; riding the final right platform all the way
down leaves the camera atX3008 and does not spawn the boss. `LRZ3_BackgroundEvent`
requires cameraX$A00 and maximumY. The leftward route must reach that boundary
before the entry platform passes its claim height. A controller targeting2720
with a four-pixel tolerance settled at2721 and delayed entry until knockback;
target2688 reaches the native boundary while the platform is still usable.
The unshielded corrected entry reaches the active boss but the attempted mine
avoidance dies. The successful route obtains its fire shield from the real
monitor; it does not inject immunity. Follow-up validation required the runtime
fixes described below.

The change-based plan fromfcd861c25 selects2913 ordinary classes plus guards
for unclassified route resources. This began as a controller-fixture/test slice,
but the shared contact-state repair below also requires normal combined campaign
validation. Focused results here do not replace that outstanding broad run. Native timing/pixel/capsule
slot matching and remaining width/donor/roster/lifecycle obligations stay open.

### Cold completion follow-up defects (2026-09-25, work in progress)

The first full boss-route rewind run exposed an unused missile parent reference
that outlived its registered object. `loc_791FE`, `loc_7931E` and
`Go_Delete_Sprite` no longer read `parent3` after their respective transition.
The Java implementation now releases those links at that boundary; it does not
change the ROM callback lifetime or motion. `TestLrzAutoscrollGraphHeadless`
passes 14 tests, zero skips. The next run failed at input 47640 on
`latchedSolidObjectReleased`: restoring treated ID zero as no contact, even
though LRZ's event-created solid platforms legitimately use that ID. A two-case
short test reproduced the failure only for ID zero. Snapshots now preserve an
explicit binding bit independently of ID and the sticky ROM interact slot;
a separate cleared-contact case prevents accidentally relinking an old slot.

`TestSpriteManagerRewindCapture,TestAbstractPlayableSpriteRewindCapture,TestLrzBossColdRouteCapture`
then passed 23 tests, zero failures/errors/skips, including all 62 full-registry
restore/replay spots through HPZ. Command: queued Maven `-Dmse=off`, the above
`-Dtest` selection and `-Ds3k.rom.path=$PROJECT_ROOT/s3k.gen`, on `fcd861c25`
plus these working changes. The unpublished 0.7 API pin includes the new binding
field and the earlier campaign's captured tile/sprite priority fields; its
version remains 0.7.0.

The user identified a missing sloping lava floor in the fight video. Native
`native-boss-20260922/run2/f437200.png` confirms the surface. Investigation found
that LRZ3 was not selecting a moving Plane B source window: `sub_59DA2` reads
layout X = camera X - $700, with the pool beyond the initial 512px strip.
There are three interacting omissions: the source window did not follow the
boss camera; `Refresh_PlaneFull` retained the initial 64x32 image despite the
later `DrawBGAsYouMove`/`DrawTilesVDeform2`; and the pool's high-priority Plane B
pixels had no replay above Plane A's opaque low-priority lava wall. The correction
selects the ROM source window, releases the initial image back to the layout
renderer, and registers the existing shared high-background replay plus sprite
mask for `$1600` only. It leaves the ROM tile priority bits unchanged and passes
the existing per-column VScroll into both draws. `SwScrlLrz3Test,TestLrzBossBackgroundStageMachine,TestSonic3kZoneFeatureProvider`
passes 13 tests with zero failures/errors/skips on the combined correction
(`fcd861c25` plus working changes), with the absolute S3K ROM property.
A fresh cold 48000-input replay films inputs 47200–47999 at native320:
`$VIDEO_ROOT/lrz-bring-up/campaign-20260925-lava-pool-fix-320/capture.mp4`.
Inspected frames 47340 and 47900 show the pool and changing slope; the 800-frame
MP4 fully decodes with ffmpeg. These frames have no death/hurt, retain 28 rings,
and keep camera (2560,1376). Native `f437200.png` establishes the plane ordering,
not phase-synchronized pixel parity. Widescreen visual coverage remains open. The earlier cold-completion video is route evidence, not visual
acceptance for the pool.

Reusing the native320 controller movie at width800 died in Act1 at input4827
(4888 inputs including death grace), before the boss footage window. No PNG or
video was produced. This is an unsuccessful width-specific route attempt, not
evidence that the lava correction regressed widescreen. Its state CSV remains
under `$VIDEO_ROOT/lrz-bring-up/campaign-20260925-lava-pool-cold-800/`; a suitable
wide route or bounded arena presentation check is still needed.


The related stability/API selection passed 169 tests across 21 classes with no
failures, errors or skips (`fcd861c25` plus working changes). It includes all four
mandatory S3K loading/bootstrap/AIZ checks; LRZ autoscroll, scroll, encounter and
boss rewind; the shared high-background command pool; API signature, SDK and
Javadoc checks; and the maintained platformer, standalone, character, phase2,
ROM-art and Flappy sample checks. All ROM paths were absolute existing root ROMs.
This is focused validation. The combined plan against actual integration base
`e6c6ac79a8b411f32998ae13c8e5c94099c1818c` still selects all 2913 ordinary classes
plus guards and has not been run for the final campaign candidate.

A second width800 attempt used the historical fresh boss-act movie with its
declared initial fire shield and 37 rings. It died at input2685 before the
recording window; this also supplies no wide pool footage. No route or timing
values were adjusted to disguise either unsuccessful input reuse.

The targeted fresh-JVM `-Pguards` selection
`TestRewindFieldAudit,TestRewindFieldDispositionGuard,TestRewindTransientGuard`
passed 8 tests, no failures/errors/skips, after queue admission. This is not the
full guard suite. The corrected campaign base SHA above supersedes an invalid
transcribed SHA in an earlier attempted plan command; that failed before testing.


## September 25 widescreen platform activation correction

On `6b1667adc`, matched positioned checkpoint sessions (Sonic+Tails, fire shield,
37 rings, position `$9C0/$368`, historical movie starting at input2428) have
identical player/camera state through input174 at widths320 and800. At input175,
native320 lands at Y935 while width800 falls through to Y943. Width800 dies at257.
These are bounded presentation sessions, not cold-route certification.

`sub_7A040` admits the invisible platform generators only within the unsigned
half-open camera rectangle `$140 x $E0`. The implementation incorrectly widened
this gameplay trigger to the display width, advancing the platforms' lifetime
before Sonic reached them. The correction preserves the native320 trigger while
leaving rendering and culling aware of the real viewport. A focused boundary
regression fails on all four wide widths before the correction (4 failures,
0 errors/skips); it covers the excluded right edge and first admitted pixel for
all three generator subtypes at320/352/400/528/800. Existing platform graph and
camera full-world rewind checks accompany it. Queued
`-Dmse=off -Dtest=TestLrzBossPlatforms,TestS3kLrzBossPlatformsHeadless,TestS3kLrzBossCameraHeadless
-Ds3k.rom.path=$REPO_ROOT/s3k.gen test` passes47 tests,
0 failures/errors/skips on `6b1667adc` plus this correction.

The corrected width800 checkpoint replay matches all2634 native320 player rows
(X/Y, velocity, ground speed, air, hurt, death and rings). The camera first differs
at387 during the wider free-follow region; player state remains identical. Both
sessions eventually die at2633 from this inherited controller/setup combination;
this is not a completed route. The ten-second excerpt records1500–2099, before
that death, and shows the restored floor pool:
`$VIDEO_ROOT/lrz-bring-up/campaign-20260925-platform-window-fixed-800/capture.mp4`.
Its full ffmpeg decode passes. Frame1900 was inspected. The arena remains
left-aligned with a large right mask at800; presentation centering remains open.


## September 25 centered boss presentation

Parent `8455bcc70` fixes generator timing. The following presentation correction
uses the existing native-arena projection for the separate `$1600` boss act.
`loc_59C8C` admits the boss only at native camera X=`$A00` and the final Y;
on that same transition the wide viewport moves left by half its excess width.
The ROM min/max X words remain `$A00`, preserving player walls. This is a
widescreen presentation extension, not cartridge behavior. The captured runtime
flag resets with the destination runtime on the Hidden Palace load.

The lava column sampler translates its two-pixels-per-byte native lookup by the
same inset, so the drawn floor remains aligned with the world-space solid.
Generator activation and the mines' native coarse deletion range convert the
projected camera back to its native origin. Ordinary viewport rendering retains
its actual visible bounds. There is no change to the accepted mask fade logic.

The first focused selection passes78 tests with no failures/errors/skips;
this includes existing encounter, camera and rewind checks plus centered lava
sampling at all five widths. A subsequent selection adds the actual entry-gate
capture/restore check at five widths and centered-state defeat/results/HPZ
completion, then repeats the cold native route and S3K stability requirements.
The subsequent selection ran128 tests:123 passed and five new entry tests failed
because the fixture reused a cached camera width and captured its manually staged
camera before a coherent world update. Clearing the session before boot and
stepping the staged pre-entry state repairs that fixture; the five-case focused
rerun passes with no failures/errors/skips. Production code did not change for
these failures. The123 passing cases include25 centered positioned encounters
through defeat/results/HPZ, all62 rewind spots of the53047-input cold native route,
and the four required S3K loading/bootstrap/AIZ checks. These are focused checks,
not the combined campaign suite.

At widths528 and800 the bounded checkpoint replays each match
all2634 original native player rows, including the inherited death at2633.
Each recorded fight excerpt is1500–2099; neither is a complete route.
Both MP4s fully decode, and input1900 was inspected at both widths:
`$VIDEO_ROOT/lrz-bring-up/campaign-20260925-platform-arena-centered-528/capture.mp4`
and
`$VIDEO_ROOT/lrz-bring-up/campaign-20260925-platform-arena-centered-800/capture.mp4`.
The earlier left-aligned footage above records the prior implementation, not
current presentation acceptance. Native timing/pixel alignment and remaining
cold-route products/lifecycle coverage are still open.

## Tails ordinary cold completion (2026-09-25)

On `f7815a1de` plus this test/input extension, solo Tails completes cold LRZ1,
LRZ2, the boss act and playable HPZ in68,977 inputs,zero deaths. Native320,
donor off; no initial position, shield, ring or emerald writes. The placed
fire-shield monitor is broken normally;12 rings remain without encounter/exit
hurt from62400 onward. HPZ loads at68856 and ends(393,2800),three rings,
no followers and player control released. Input:
`lrz-tails-cold-hpz-320.script`/`.bk2` in `src/test/resources/routes/s3k/`.

`TestLrzTailsColdRouteCapture.coldTailsCompletesBossActAndReachesPlayableHiddenPalace`
passes62 immediate full-registry restore/45-input replay spots over the arrival
flash, missiles, flight/landings, checkpoint, shield, left-bound arena entry,
mine cycles, defeat/capsule/results and destination. It observes all health
values14→0 and real capsule/results publication. Existing Tails Act1/Act2 tests
retain51 and85 spots respectively; those were not repeated by this addition.
No replay window crosses a callback-bearing host fade/load boundary.

Command: `JAVA_HOME=<JDK21> LUA_BIN=lua5.4 DISPLAY=:0 python3
tools/testing/maven_queue.py -Dmse=off -Dopenggf.test.gl.native=true
-Ds3k.rom.path=$PROJECT_ROOT/s3k.gen
-Dtest=TestLrzTailsColdRouteCapture#coldTailsCompletesBossActAndReachesPlayableHiddenPalace test`.
One test passes,zero failures/errors/skips,41.15seconds test,61seconds Maven.
Script regeneration gives an identical BK2 input payload. The inspected change
plan selects2917 classes because route assets are unclassified; full playback,
all new rewind spots and independent capture are proportionate validation for
this test/input-only extension. No runtime change or new broad-suite claim.

Fresh `$HOME/Videos/OGGF/lrz-bring-up/campaign-20260925-tails-cold-boss-hpz-320/capture.mp4`
records62173–68976:6804frames,60fps,113.4seconds. All68,977 rows match authoring
on x,y,xvel,yvel,gspeed,air,hurt,dead,rings,cam_x,cam_y,high_priority with zero
differences/deaths. Full decode passes; stills62460,63300,67600,68400,68976
were inspected. They show the earned shield, arena lava pool, defeat, results
and playable HPZ. The external README records exact command/provenance.

Rejected input attempts distinguish route tuning from defects: ordinary repeated
jumps missed the rising platforms, and prolonged flight passed the final safe
checkpoint landing before fatigue. Shorter flight lands at the checkpoint,
then crosses to the far-right platform. A leftward flight lands above the fire
monitor; a separate jump breaks it before the native left-bound arena descent.
The final fight inputs were recorded from a controller-only live-observation
probe, then independently replayed as fixed input. No production movement,
collision, boss or camera logic was changed. Knuckles' cold main-act chain,
broader viewport/donor/roster/lifecycle products and native presentation remain
separate obligations.


## Cold 800px Sonic+Tails complete route (2026-09-28, candidate)

`lrz-boss-sonic-tails-cold-hpz-800.{script,bk2}` freezes50,659 ordinary inputs
from cold LRZ1, donor off and no gameplay seeds. It retains both main acts,
earns the placed fire shield, consumes all14 mine hits (defeat49177), opens
the capsule, completes results, loads HPZ at50538 and reaches playable388/2796
with three rings and Tails. Authoring replay has zero deaths and no hurt from
shielded arena entry44686 through the exit.

The route exposed a widescreen capsule-origin error: `loc_8657A/loc_8662A`
uses the native Camera_X for spawn and patrol, but presentation centering had
shifted those anchors into the static mask. The LRZ capsule now projects back
to the native arena origin only while that mode is active; all other capsule
consumers retain their existing origin. The five-width patrol regression
failed four wide cases before the fix and passes all five afterward, preserving
the ROM's one-pixel right overshoot. The capsule-family/native-route/mandatory
S3K focused selection passes137 tests with zero failures/errors/skips, including
25 positioned width/roster/donor encounters and the native full clear.

`TestLrzWideBossColdRouteCapture` adds two-cycle whole-registry windows around
approach, shield pickup, arena initialization, mine cycles, defeat, capsule,
results and HPZ. It also checks real outgoing live-history retirement on the
full HPZ load. It passes71 checkpoints, two45-input replay cycles each, zero failures/errors/
skips (173.4s test,3m15 Maven). Independent capture matches all50,659 CSV rows,
zero deaths. The6779-frame film43880–50658 is1600x448 at60fps,112.983333s;
full ffmpeg decode passes and49177/49500/50000/50658 stills were inspected.
External video: `lrz-bring-up/campaign-20260928-wide-cold-boss-hpz-800/capture.mp4`.
This is engine presentation evidence, not synchronized native pixel parity.
Remaining roster/donor/viewport/native-scene breadth stays open. See the campaign audit for exact validation
lane accounting and the rejected controller-export attempt.

Integrated as source `074dafe84`, merge `46666b019`. Destination combined LRZ/
mandatory-S3K selection passes114 tests with zero failures/errors/skips,
including all three coldwide routes and their complete rewind/history checks.
Final candidate guards pass672 checks. This records the delivered slice;
remaining roster/donor/viewport and native-scene obligations are unchanged.


### Route drawing policy follow-up (2026-10-09)

The affected cold-route/checkpoint JUnit checks now simulate every input and
service queued render work every tick, with drawing at snapshot/replay and
playable/load checkpoints. Complete forward/replay branches stay fully drawn;
discarded screenshot readback is omitted. Their normal result establishes route
behavior and these drawn checkpoints, not presentation on every intervening frame.
For every-frame drawing use `-Dopenggf.tests.drawEveryFrame=true`. The bounded
state/pixel controls and their limits are described in the
[headless testing guide](../../../guide/contributing/headless-testing.md).
This performance change supplies no new native reference, full-route visual
certification or missing viewport/donor/character coverage; inherited gaps remain.


## Physical checkpoint products and incoming replay (2026-10-14)

The ROM post1 at($9C0,$368) receives55 products:25 supported Sonic/Tails solo
and30 explicit-roster cases. Knuckles exits Act2 directly to HPZ and does not
own this boss-act route. Local incoming replay covers the fresh boss-act world;
a whole boss fight for each configuration remains separate.

Each product approaches the literal ROM-placed star post through ordinary
movement, captures the full registered world on both sides of contact, and
replays and reverses it twice. It then invokes the production pit-death owner
twice, waits for actual GameLoop reload/title/fade/control release, and verifies
one lost life, saved coordinates/index, fresh runtime/object manager, retained
ordered roster/CPU leader identities, donor art and retired outgoing history.
Each incoming world independently captures and replays a45-input neutral window
twice in both restore directions, without hiding a second death or life loss.
All comparisons retain every registry key; no incoming raw restore crosses a
load. The configured rosters include duplicate names and seven followers;
these are finite examples of the uncapped API, not proof of every possible team.

The five cases per configuration use the actual320/352/400/528/800 presets.
Supported solo pairs are off×{Sonic,Tails,Knuckles}, S1×Sonic and
S2×{Sonic,Tails}, where the act has that character route. Six explicit configured
rosters cover native mixed/duplicate/large teams, S1 duplicate Sonic, and S2
mixed/large teams. The common test is `TestLrzSszCheckpointRoutes`; independent
census, layout witnesses and an S2 Tails/seven-follower800 witness run before
the long product method. The combined class passes888 tests, zero failures,
errors or skips, on `a8c9f892e855855f96c7ecad368e127880c9af3e` plus the final
class (SHA256`3ed4c7346c79cd06d694e7fc17cf625aaa941d4951db606702734d631115f818`),
request99024, completed2026-10-14 12:40:30 UTC. Exact commands, prerequisites,
rejected setups and the distinction from earlier qualification are recorded in
[the completion plan](../../plans/2026-10-13-s3k-playable-completion.md#checkpoint-product-qualification-2026-10-14).

This qualifies local physical contact and reload/replay products. It supplies
no cold route for every configuration, native whole-scene/audio acceptance or
combined smoke/guard/integration claim. Other matrix obligations stay open.

## Native single-fade retiming (2026-10-15)

8179ccd80 stopped `GameplayCaptureSession.step` from advancing a runtime-ready
loop's FadeManager a second time. Movies authored before it budget half of each
frozen fade-out (11 of the native 22 frames, during which gameplay and object
VInt do not advance), so their later inputs landed early. `FadeWindowRetimeTool`
(41405e073, 5333aece6) measured each owned frozen window in the production harness,
inserted the native remainder as repeats of the held input and verified every
movie by one uninterrupted replay with no death. On the LRZ Knuckles and Tails
chains the retimed rows equal the 22d5e6ffc rows shifted by the inserted frames,
VInt included (0 differing rows). Test frame constants move by 11 at and after each
old load frame. Base: Root ef61a560f; no runtime behaviour changed.

| Movie | Old SHA-256 | New SHA-256 | Windows `start:native→+inserted` | Frames | New full loads | Verified end |
|---|---|---|---|---|---|---|
| `lrz-boss-sonic-tails-cold-hpz-320.bk2` | `54160714c91d5b6568b9a74c1453ab26ce1facaaaca035674c9e05e45040f1a5` | `b0c9d21a5166f336e8bdd509da03c9f784d92ea84a4df2ee37189bde420a0bc9` | 43555:23→+11 52925:22→+11 | 53069 | 30285, 43577, 52947 | 393,2796, 3 rings, zone 22/1 |
| `lrz-tails-cold-hpz-320.bk2` | `a492bba20249c59ed3d451ccc489bb19af10b9cd1da2e93a18be2cde89f0ffd6` | `229c5036eb936aacb38603fd2195e76baa0c150c36deae900f1fc37e9ec0ec94` | 53047:23→+11 62402:22→+11 | 62546 | 28507, 53069, 62424 | 393,2800, 3 rings, zone 22/1 |

Validation on ef61a560f plus the retimed fixtures (`TestLrzBossColdRouteCapture`, `TestLrzTailsColdRouteCapture`), focused selectors through
`tools/testing/maven_queue.py` with the S3K ROM: run `cold-fade-verify` (Maven
Finished 04:15:51Z) passed `TestDezIncomingFinalRouteCapture` 7/0/0/0,
`TestDezSoloActTwoColdRouteCapture` 4/0/0/0, `TestLrzActTwoColdRouteCapture` 2/0/0/0,
`TestLrzTailsColdRouteCapture` 4/0/0/0 and the fade rows of `TestLrzKnucklesColdRouteCapture`
and `TestSszSoloColdRouteCapture`; run `cold-joined-retimed` (Finished 04:21:19Z) passed
`TestS3kHpzJoinedColdRouteCapture` 2/0/0/0 (pair 66 spots, HPZ 52947/52948, SSZ1
67037/67038, release 67211; Knuckles 27 spots, HPZ 49297/49298, SSZ2 50160/50161,
release 51586). That test's LRZ live-history tail now starts 36 frames before the HPZ
load (14 live frames before the native 22-frame fade-out). Rows still red there are
not fade timing and are owned elsewhere: the Knuckles act-2 restore at 37130 and the
LRZ boss sidekick overlap parity at 47471 (rewind-snapshot rows) and solo Tails' SSZ1
opening camera (behaviour row). No skips.

### Wide boss movie retimed (2026-10-15)

The 800px sibling was missed by the first retiming pass and still died at input
42769 under the single fade owner. `FadeWindowRetimeTool` (same method, base Root
ce571151d) found two owned frozen windows and verified one uninterrupted replay
with no death. Test frame constants move by 11 at and after old 41116 and by 22 at
and after old 50527 (the second window's start in the original movie).

| Movie | Old SHA-256 | New SHA-256 | Windows `start:native→+inserted` | Frames | New full loads | Verified end |
|---|---|---|---|---|---|---|
| `lrz-boss-sonic-tails-cold-hpz-800.bk2` | `b269c788d6e8229fa6afed76bc031759d77f777bdbcb3d4ecd77a335bb90d3b1` | `5e99307ba7098dc7029a37ffca208641c400579b50ae9c0002b34cbbfb53782d` | 41116:23→+11 50538:22→+11 | 50681 | 24349, 41138, 50560 | 388,2796, 3 rings, zone 22/1 |

`TestLrzWideBossColdRouteCapture` on the retimed movie (run `probe-new`, focused
queued selector, S3K ROM, 0 skips) no longer dies; it stops at the first rewind
window that diverges, input 42011 (old 42000), `touchResponseOverlap.sidekickEntries[0].paritySwapped`
— the same rewind-snapshot row as the 320 sibling's 47471, owned by the rewind lane.

## Solo Sonic cold fight (2026-10-16)

Cold3's solo Sonic attempt ([SSZ1 matrix](s3k-ssz-act1.md#cold-lrzhpzssz1-solo-sonic-campaign-first-attempt-stopped-2026-10-15),
2026-10-15) stopped in `Obj_LRZEndBoss`'s shot phase after three searches lost all 77
rings. Round 2 first tested the engine-bug hypothesis (kill condition: a concrete
ROM-vs-engine difference with a red-first test) and rejected it:

- Routine-by-routine reading of `Obj_LRZEndBoss` (`sonic3k.asm` 161568–162590) against
  `LrzEndBossObjectInstance`, `LrzEndBossChild`, `LrzEndBossPlatformStream`,
  `LrzBossPlatformObjectInstance`, `LrzBossActState` and `LrzBossLavaSurfaceObjectInstance`:
  routines 0–`$A` and their `Obj_Wait` callbacks (`loc_798C6`, `loc_798EA`, `loc_798FA`,
  `loc_79942`, `loc_7995E`), `sub_79F58` (flash, `loc_79F9A` defeat), the mines
  (`loc_79AAE`/`79AC4`/`79B22`/`79B4A`/`79B54`, `loc_79EC4`'s signed half-open
  `Check_InTheirRange` ±`$30`), `sub_79F14` drift, `sub_79F30` lava follow (boss
  `angle -$12`), the platforms (`loc_79DEA`, `sub_79FFE`, `sub_7A064`), the stream
  (`loc_79A54`/`79A70`) and `Obj_59FC4`'s table rebuild, amplitude and P1-only fire-shield
  exemption all match. The ROM has no player targeting: each mine moves at its apex to
  `$9E0+$40` (`+$140` when flipped) and drifts on the lava; boss (`$B8`) and mines (`$9A`) are
  hurt-type, so only the mines damage the boss.
- Execution evidence (comparison-only aux `object_appeared` code pointers, printed by
  `tools/traces/aux_code_pointer_timeline.py`): the Tails-alone fixture
  `runs/s3k-tails-full-chain-all-emeralds/hpz22` and the pair fixture
  `runs/s3k-sonic-tails-complete-emeralds/hpz22_2` take the 14 hits at the same offsets from
  `loc_797FA`: +409/+507/+594, +1363/+1461/+1548, +2317/+2415/+2502, +3272/+3370/+3457,
  +4226/+4324, defeat (`loc_79988`) at +4325; the stream object is re-created every 954–955
  frames. A temporary engine probe on the committed pair and Tails movies and the cold3 solo
  partial gives the same offsets (pair defeat 51626 = 47301 + 4325, Tails 61118 = 56793 + 4325).

The solo cause was the shield. The pair's Sonic breaks the placed fire-shield monitor
(`LRZ3_Sprites` `Obj_Monitor` subtype 5 at `($AE8,$481)`) at pair input ≈46416 and keeps FIRE
through the fight; `loc_5A0AC` skips `sub_24280` for Player 1 with `Status_FireShield`, and the
pair's path touches the sloped lava (first at activation + 160, on the entry platform's left
edge). Cold3's solo route crossed above the monitor at input 23951 without breaking it, so its
copies of the pair's path were hurt by the lava at the first touch. With the monitor broken,
solo Sonic follows the pair's P1 pads aligned on activation through all 14 hits without a
hurt; no engine change was made. Movie, boundaries and authoring:
[SSZ1 matrix](s3k-ssz-act1.md#cold-lrzhpzssz1dez1-solo-sonic-campaign-2026-10-16),
`TestS3kLrzHpzSszColdCampaign#sonicColdCampaignLeavesSkySanctuaryForDeathEggWithIsolatedHistory`.


### Coarse camera discontinuity recovery — 2026-10-17

The composed source2056 retained the correct native first-chunk backward borrow
but regressed this matrix's existing800px cold route. The loader now rebuilds
its current window when signed visible-camera movement and its masked coarse
movement disagree; native backward loads keep the ROM borrow branch. The full
route is requalified without changing the movie or supplying gameplay state.
See the [repair and validation record](../../plans/2026-10-13-s3k-playable-completion.md#wide-route-coarse-camera-discontinuity--2026-10-17)
for the matched baseline, causal controls, exact commands and remaining limits.


## R9 current terrain owner after restoration — 2026-10-17

The short `TestS3kLrzBossCameraHeadless#freshEntryConsumesTwoIndependentSignalsAndRewindsTerrainEdits`
now resolves the actual current level/map after whole-world restore. The S3K
encoded-layout rewind adapter deliberately installs a new Map; the prior Java
reference is detached. Native `loc_59B46` writes the first five row9 bytes,
then `loc_59BA4` writes literal `$17` at `(requestX>>7)` and its next byte.
On disassembly pin `044fa46725c71187399e13f5ddb70e11d32dc024`, original ROM
layout `$0A766C` row9 points to `$FF81A8`; target bytes `$FF81A9/$FF81AA`
start at `$14`. Independent ROM reads anchor those addresses and values.
The production mutation pipeline must update both current decoded cells and
encoded bytes, preserve prior captured COW data, and leave the detached Map
unchanged. Both signal and edit boundaries force whole-world recreation and
replay twice, comparing every registered key and keyset.

Pre-edit `58042` on qualified R13 `0cd178d8f4bf8e9ea54e10b133aa2260a68483be`
reproduced this stale-reference failure (23 expected/20 actual) alongside the
separate ICZ assertion:2/2F/0E/0S. Reviewed LRZ test SHA-256
`c5c3ed462fb006f397c8b5130810b8393eef2bdb617948e6d5300e79e7ed94ed`
passes in `54296` at16:40:51UTC, .107s. That full invocation is **72/1F/0E/0S**:
71 pass, solely ICZ's newly reached deferred16x16 index0 assertion remains red.
This green slice changes no runtime or public API and does not certify ICZ,
new route/configuration products, native pixels or the whole campaign.
[Exact commands, source epochs and limits](../../plans/2026-10-13-s3k-playable-completion.md#r9-green-lrzddz-split-and-r10-icz-evidence-boundary--2026-10-17).

## Object-pipeline performance follow-up (2026-10-22)

Boss platform break checks and the platform stream dereference their existing saved owned slots with the previous live-occupant predicate. Empty/reset-vector handling and replacement types remain unchanged. `TestLrzEndBossEncounterHeadless` is the focused encounter owner.

The [query/allocation audit](../../audits/performance/2026-10-22-native-object-query-performance.md)
and its companion implementation records own exact tested states, commands and
remaining delivery checks. These local checks do not close inherited viewport,
donor/team, full-route, load/respawn, audiovisual or whole-world rewind products.

## Music ownership follow-up (2026-11-02)

The [cross-game music audit](../../audits/2026-11-02-music-transitions.md)
records corrected native request IDs and/or level-restore selection affecting
this route. Restoration selects the apparent playlist and P1 invincibility at
the native boundary. These local checks do not requalify this matrix’s inherited
route, viewport/donor/team, lifecycle or audible-comparison gaps.

## Autoscroll controller and lava placement (2026-12-01)

The autoscroll flash sets the signed controller locks and clears both logical
controller words at `loc_78F82` (sonic3k.asm:160993-160998). The flash completion
releases both locks at `loc_78FAE` (sonic3k.asm:161009-161014).
`TestLrzAutoscrollGraphHeadless` checks Tails' held and pressed latches and both
the gameplay and visual-direction release paths.

`LRZ3_BackgroundInit` (sonic3k.asm:119492-119498) allocates the lava surface
before sprite placement.
`TestLevelEntryProvenance#standaloneFreshAssemblyDispatchesLateZoneStartupObjects`
checks that cold standalone replay retains the same lava object from level load
through the initial dispatch.

Both standalone Sonic+Tails segments reach their comparison gates. The
`hpz22` replay needs a live predecessor for its opening ring bank, and
its first movement difference is frame 769. The `hpz22_2` checkpoint
return first differs at frame 935. Other teams and the continuous route
remain open.
[Trace measurements](../../../status/trace-frontier-log.md#2026-12-02--s3k-standalone-startup-retains-the-level-load).

## Missile contact and lava recovery (2026-12-02)

`TestLrzAutoscrollGraphHeadless` checks the first missile collision-list
publication after impact. `TestSidekickCpuDespawnParity` checks the lava
surface's code word through a normal Tails CPU update. The Sonic+Tails
checkpoint return reaches f1633 before the next movement mismatch. The
fresh approach still requires the predecessor's ring bank and reaches
f810 before the first other mismatch. Wider roster and route coverage
remain open.
[Trace measurements](../../../status/trace-frontier-log.md#2026-12-02--lava-reef-collision-registration-and-mecha-sonic-art).

## Stream platform standing ownership (2026-12-03)

`TestS3kLrzBossPlatformsHeadless` allocates two stream platforms with the
same spawn record and seats the player on the later slot. When the first
platform hits the boss and breaks, the later slot keeps the standing bit
and the player keeps that support. The existing same-slot control verifies
that the platform still dismounts its own rider when it breaks.

The Sonic+Tails checkpoint return now matches the native carry at f2043.
Its next strict mismatch is f2764. Other roster and continuous-route
obligations remain open.
[Trace measurements](../../../status/trace-frontier-log.md#2026-12-03--lava-reef-stream-platform-standing-ownership).

## Hurt recovery at the arena wall (2026-12-03)

The lava can catch Tails during the hurt routine. On the next dispatch,
the player checks the level bounds after recovery clears the recoil speeds.
The lava object then samples its slope at the clamped X and applies its
fractional current. `TestPlayableHurtObjectControlMovement` covers this
order with a standing player whose stopped recoil leaves him inside the
wall's clamp range.

The Sonic+Tails checkpoint return now matches the native wall and lava
writes at f2764. Its next strict mismatch is Tails' animation at f4032.
[Trace measurements](../../../status/trace-frontier-log.md#2026-12-03--hurt-recovery-still-checks-the-arena-wall).

## Boss explosion art

The autoscroll arena needs its own binding to the explosion tiles at
`$500`, even when entered without Act 1. `TestS3kBossExplosionArt` checks
the renderer and its response to that tile range on a fresh load.
