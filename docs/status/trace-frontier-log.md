# Trace Frontier Log

The live ledger of trace frontiers: where each replay family stands now, and
the entries recorded since the ledger was rotated. Update it in the same
commit as the trace work it documents (see
[item 1 of the documentation checklist](../agent-workflow/documentation-obligation-checklist.md#1-trace-frontier--docsstatustrace-frontier-logmd)).

## Historical archive

On 2026-12-04 the ledger was rotated. The complete history, 136,628 lines and
2,483 dated entries from 2026-05 to 2026-12-04, is kept unchanged in Git at
the pre-rotation `develop` commit
`7e8a3a0337e1fca64d2bbce995bc57f60abfb379`:

```bash
git show 7e8a3a0337e1fca64d2bbce995bc57f60abfb379:docs/status/trace-frontier-log.md
```

Use that blob ("the pinned ledger") for any dated reference to this file
that does not resolve below, for example "see the trace frontier log,
2026-08-15". The pinned ledger is not in chronological order; search it by
date or heading. Line numbers quoted on this page refer to that blob.

`.githooks/machine-local-path-grandfather.sha256` records the pinned
ledger's verified prefix as a `# rotated-prefix`. Its line allowances apply
only to blobs that still begin with that prefix, so replaying pre-rotation
commits still passes. Any other version of this file, this one included,
must contain no machine-local path.

## How to add an entry

Add new entries at the end of [Recent entries](#recent-entries-post-rotation),
oldest first, and update the matching row of
[Active frontiers](#active-frontiers). Use repository-relative paths, `<abs>`
placeholders or environment variables. The policy hooks reject any
user-home path in this file. Use this format:

```markdown
### YYYY-MM-DD — <game>: <replay or route> <what changed>

- SHA: `<tested commit>` on `<branch>` (PR #<n>), base `<develop SHA>`.
- Command: `python3 tools/testing/maven_queue.py -Dmse=off ... test`
- Verdict / first divergence: <pass or fail, error count, first-error
  frame and field, before → after>.
- Next owner: <lane, PR or person>, or "none".
```

Record frame, row and field details here. The causal analysis belongs in
the owning audit or validation document; link it from the entry.

## Active frontiers

This is the latest recorded state of each replay family when the ledger was
rotated. These states come from the cited entries and were not re-measured
at rotation. "Line" is the entry's line in the pinned ledger.

### Sonic 1

| Replay | Latest recorded state | Recorded | Line |
| --- | --- | --- | --- |
| `TestS1CompleteEmeraldRunChain#ghz1ToScrapBrainAcrossEverySpecialStage` | Passes through all 34 segments and 10,943 terminal rows, including the ending and credits. The 45-class S1 trace selection passes all 71 cases with zero skips. | 2026-11-07 | 124714 |
| Standalone S1 replays | GHZ1 passes with the captured-reference closure guard enabled: 3,905 compared frames, zero comparator errors. | 2026-10-22 | 114774 |

### Sonic 2 and Knuckles in Sonic 2

| Replay | Latest recorded state | Recorded | Line |
| --- | --- | --- | --- |
| `TestS2CompleteEmeraldRunChain` (stock REV01) | Red on art-gap windows only. Reaches all 28 gameplay segments and compares all 189,620 rows; on the Dec 3 bundle 3 composition all 28 gameplay reports complete without differences. Ten of the 34 strict art windows still fail (load timing, recorder gaps and inherited ledger drift, classified at line 131540). | 2026-12-03 | 135382 |
| Stock S2 late zones | Oil Ocean Act 1 compares green in the standalone campaign segment and the continuous run. The Wing Fortress departure publishes background X `$0380` on BK2 236788 as native, and all 9,667 Wing Fortress gameplay rows compare green (addendum to the line 131466 entry). Death Egg gameplay rows match. | 2026-12-03 | 135382 |
| `TestS2Ooz2LevelSelectTraceReplay` | Passes all 13,317 rows. | 2026-12-02 | 134864 |
| `TestKis2CompleteEmeraldRunChain` | Red on 11 failing axes, all dynamic art. Reaches Death Egg and compares all 29 gameplay segments and 201,507 rows; OOZ2, MTZ1 and MTZ3 clear and Death Egg's 9,331 rows match. SCZ Seg26, SCZ Seg27 and WFZ Seg28 first differ at f2 because the recorder omits the Tails pilot upload; eight art-gap windows remain. | 2026-12-03 | 135280 |
| KiS2 standalone leaves | The six leaves reach all 50,244 comparison rows with a clean bootstrap. Recorded frontiers are HTZ1 frame 1548, DEZ1 frame 3209, WFZ1 frame 589 and SCZ1 frames 803 and 1499, each analysed in that entry. | 2026-12-02 | 130901 |

### Sonic 3 & Knuckles

| Replay | Latest recorded state | Recorded | Line |
| --- | --- | --- | --- |
| `TestS3kSonicTailsCompleteEmeraldRunChain` | Chain assertion persists at the Carnival Night admission row, BK2 131870. All three prefix cases and reference closure pass. | 2026-12-01 | 128403 |
| `TestS3kSonicTailsMgzSegmentTraceReplay` | Green (30,814 of 30,973 planned rows); the MGZ release and zone-slice replays stay green. | 2026-12-02 | 135112 |
| `TestS3kSonicTailsHcz4SegmentTraceReplay` | Green. | 2026-12-02 | 131864 |
| `TestS3kHczZoneSliceTraceReplay` | Passes. The random-number generator matches the recording to f14209. | 2026-12-02 | 134942 |
| `TestS3kMegaRunChain#multiBonusSpecialStageRoundTrip` | Segments 0–7 are clean. Segment 8 first errors on `rings` at row 1911 and fails source closure at the AIZ2 reload into generation 11. The run does not reach HCZ. | 2026-11-29 | 125454 |
| r7 Knuckles Super and solo Tails, LBZ1 | Flybot slot admission advances Knuckles to frame 10308 (Y speed; 1,600 → 1,008 error groups). The solo Tails elevator path advances Tails to frame 2205 (X; 1,736 → 1,213 groups). | 2026-12-03 | 135205, 135243 |
| `TestS3kKnucklesSuperEmeraldRunChain` | Segment 2 (`aiz_2`) death camera dispatch at frame 4194 recorded and corrected. | 2026-12-02 | 134784 |

### Sonic CD

| Replay | Latest recorded state | Recorded | Line |
| --- | --- | --- | --- |
| `TestSonicCdRunChain` | Passes 17 of 17 with the canonical `quartz-full` run. Both members compare through the final movie row 9697. | 2026-12-02 | 127527 |
| `scd/runs/metallic-ending` | R81A, R82A, R83D and the returning title compare with no divergence. Three negative controls fail the replay as intended. | 2026-12-03 | 134953 |
| `scd/runs/attract-demo` (DEMO11A) | Replays from BK2 row 1332 through 14099 with no divergence. Matched fixture frontiers are green: 70 in `rehost-fixtures` (57,049 rows) and 28 in `rehost-long` (149,633 rows). | 2026-12-02 | 127541 |

## Recent entries (post-rotation)

New entries go here, oldest first, in the format above.

### 2026-12-03 — Lava Reef crusher rebound with Flicky art

Pinned comparison parent `beb1d1a1d8`. Qualification includes the exact code
and focused art test from L7's `97172c74324cd4e2ebaabacf6cc4929cdf9d85c5`.

Native Iwamodoki fragments switch to `Go_Delete_Sprite` after their final
visible update, then release their slots on the following dispatch
(`Sprite_CheckDeleteTouchXY`, sonic3k.asm:179123-179135,179227-179231).
In the complete run this keeps slot 8 occupied through crusher admission.
The crusher takes slot 43, which preserves the f6799 bridge and rider order.
On the solo Tails route, the swing's fixed chain display and Iwamodoki's
same-slot explosion leave the animal and score display in slots 5 and 6.
The crusher takes slot 7 (f1110).

The L7 art gate matches native initialization at f58–64. At f90,
`Obj_SuperTailsBirds_Move` (sonic3k.asm:35259-35281) accelerates a stationary
leftward bird by `-$80`, where the engine used `-$20`. Restoring that turn
repairs the early Fireworm defeat and slot cascade. A later difference comes
from the Flicky target reader. `Obj_SuperTailsBirds_FindTarget`
(sonic3k.asm:35333-35360) reads the list built since the reserved reset slot
(`Obj_ResetCollisionResponseList`, sonic3k.asm:8499-8501). Reading the previous
list sent a bird into crusher piece 19 at f1276. The current-pass reader puts
the earlier bird hit at f1147, as in the original movie. At f1277 the piece
still publishes collision byte `$12` and Tails rebounds from `+$0110` to
`-$0110`. The native s21 f1746–1747 ride and pushing bit also match.

The strict Java 25 composed comparison retains the same field, auxiliary
schema and replay gates with zero warnings.

| Replay | First strict mismatch | Groups | Compared/planned | Frame-field pair change |
| --- | --- | ---: | ---: | ---: |
| Solo Tails LRZ2 | f1004 status `$28/$08` → f2452 X `$137D/$1379` | 847 → 814 | 9405/9552 | −124, +0 |
| Complete LRZ | f15065 Tails X `$21FF/$2200` | 4032 | 38637/38755 | 0 |
| Sonic+Tails LRZ | f7033 Tails Y `$0794/$0795` | 9250 | 38813/38885 | 0 |

Complete LRZ retains clean rows f6799, f7734 and f7751. The three
comparisons contain no newly failing rows.

### 2026-12-03 — Lava Reef falling spike landing width

The Sonic + Tails LRZ replay on `93e227db82` first differs at f7033.
The landed spike at `($11FE,$07B4)` already has the same position and
routine in both runs. Tails reaches `$11EE` and native seats him at
`$0794` on this dispatch. The engine previously seated him at f7035,
when he first reached `$11F6`. `Obj_LRZFallingSpike` sets its sprite
half-width to `$10` (sonic3k.asm:87992-87998), and `loc_42904` passes
`$13` to the general solid routine (sonic3k.asm:88049-88054).
`loc_1E154` rereads the sprite width for the unsigned landing check
(sonic3k.asm:41651-41661). The provider now supplies that stored width.
The focused witness checks the sprite width separately from the
collision arguments.

In the strict comparison, the first Sonic + Tails mismatch moves to
f12000, Tails X `$1CCC/$1CCD`. Error groups drop from 9,250 to 5,907
over the same 38,813 of 38,885 planned rows. The fix clears 4,966 rows.
It removes 103,656 wrong frame-field pairs and adds 118,500 from f12000
onward on rows that already failed. The final unmatched-art-submission
error disappears. `TraceBinder.comparePendingRecordedHardwareSubmissions`
emits that field only when the run ends with pending work. The
comparison gate, bootstrap, and available auxiliary fields are unchanged.

Complete LRZ retains f15065 and drops from 4,032 to 3,944 groups across
38,637 of 38,755 rows. It removes 111,726 wrong pairs and adds 34,022 on
already failing rows from f15546. Solo Tails LRZ2 and HPZ22 keep identical
comparison results. None of the four replays adds a newly failing row.

The queued Java 25 run passed 91 of 95 tests with four strict replay
assertions at the frontiers above and zero execution errors or skips.
It ran the focused selection with `-Dopenggf.headless.gl=surfaceless-egl`.

```bash
tests=TestS3kSonicTailsLrzSegmentTraceReplay,TestS3kLrzCompleteRunTraceReplay,TestS3kTailsFullChainLrz2SegmentTraceReplay,TestS3kTailsFullChainHpz22SegmentTraceReplay
tests=$tests,TestLrzFallingSpikeObjectInstance,TestLrzFallingSpikeRewindSpot,TestS3kLrzRouteRewindSpots,TestRewindArchitectureGuard,TestRemainingRewindTailInventory,TestRewindHarnessCoverageRatchet,TestBroadCatchSwallowingGuard
tests=$tests,TestS3kAiz1SkipHeadless,TestSonic3kLevelLoading,TestSonic3kBootstrapResolver,TestSonic3kDecodingUtils
python3 tools/testing/maven_queue.py -Dmse=off -Ptrace-replay-r7,trace-segments \
  "-Dtest=$tests" -Dopenggf.headless.gl=surfaceless-egl test -B
```

### 2026-12-03 — Lava Reef rock push across an offscreen solid pass

Two strict LRZ replays on `79f2316518` show Tails losing his push state one
dispatch before the first X difference. The recorded Sonic + Tails segment
has subtype `$40` rock slot 19 at `($1CE7,$04C3)`. At f11999 the rock's
status is `$40` and Tails's is `$20`; both runs are still at X `$1CCC`.
The complete replay shows the same states at f15064 with rock slot 5
at `($2219,$0192)` and both runs at Tails X `$21FF`. On the following
row, the engine moves Tails one pixel to the right, with equal velocity
and X subpixel in both replays.

The engine's contact checkpoint returns `NONE` on both offscreen
passes. Inspection immediately after the checkpoint shows Tails still
pushing. The next rock-local callback clears the player and solid latches
on the same dispatch, at engine slot 19 in the segment and slot 7 in the
complete replay. Native observations from both original movies show that
the skipped rock calls see Player 2 render flags `$04` and that the next
player dispatch takes the push shortcut to `loc_13E9C`.

`AIZLRZEMZRock_MainSolid` (sonic3k.asm:43961-43978) calls the general
solid routine. `SolidObjectFull` skips the offscreen Player 2 pass
(sonic3k.asm:41045-41054).
The rock used the absence of a current contact to repeat the release
handled by `loc_1E0A2` and `sub_1E0C2` on a real solid miss
(sonic3k.asm:41557-41577). Keeping release in the solid routine preserves
both push bits across the skip. The CPU's `loc_13DD0` uses the retained
player bit to bypass the steering step when the history entry allows it
(sonic3k.asm:26734-26745). The focused test establishes the push in the
usual object pass, then checks the skip and a subsequent visible miss.

| Strict replay | First mismatch on `79f2316518` | First mismatch after the fix | Error groups | Compared rows |
| --- | --- | --- | ---: | ---: |
| Sonic + Tails LRZ | f12000 Tails X `$1CCC/$1CCD` | f13107 Sonic rolling `0/1` | 5,907 → 5,904 | 38,813 / 38,885 |
| Complete LRZ | f15065 Tails X `$21FF/$2200` | f15124 Tails mapping `$07/$08` | 3,944 → 3,609 | 38,637 / 38,755 |

The Sonic + Tails segment clears 1,107 rows and removes 25,649 wrong
frame-field pairs. Its 1,273 added pairs start at f13482. Complete LRZ
clears 3,222 rows and removes 58,979 wrong pairs. Its 4,777 added pairs
start at f18352. Every added pair is on a previously failing row. The
two comparisons keep their gates, compared fields, bootstrap and
advertised auxiliary inventory. Solo Tails LRZ2 and HPZ22 keep identical
reports. The Sonic + Tails AIZ2 control keeps f93, all 1,204 error groups
and every failing frame-field pair across 4,015 of 4,023 rows.

The focused Java 25 Maven run passed 201 of 206 tests. It reached all
five strict replay assertions with zero execution errors or skips. All
four keep-green selectors and the rewind, broad-catch and solid-contact
checks passed.

```bash
tests=TestS3kSonicTailsLrzSegmentTraceReplay,TestS3kLrzCompleteRunTraceReplay,TestS3kTailsFullChainLrz2SegmentTraceReplay,TestS3kTailsFullChainHpz22SegmentTraceReplay,TestS3kSonicTailsAiz2SegmentTraceReplay
tests=$tests,TestAizLrzRockPlayerParticipation,TestSolidObjectManager,TestLrzFallingSpikeObjectInstance,TestLrzFallingSpikeRewindSpot,TestS3kLrzRouteRewindSpots,TestRewindArchitectureGuard,TestRemainingRewindTailInventory,TestRewindHarnessCoverageRatchet,TestBroadCatchSwallowingGuard
tests=$tests,TestS3kAiz1SkipHeadless,TestSonic3kLevelLoading,TestSonic3kBootstrapResolver,TestSonic3kDecodingUtils
python3 tools/testing/maven_queue.py -Dmse=off -Ptrace-replay-r7,trace-segments \
  "-Dtest=$tests" -Dopenggf.headless.gl=surfaceless-egl test -B
```

### 2026-12-03 — Lava Reef wall-ride capture and release

The Sonic + Tails LRZ segment on `6c8f3de241` first differs at f13107.
Native slot 14 takes control of rolling Sonic at `($1E87,$05F2)`.
The original movie's dispatch enters `sub_42636` (sonic3k.asm:87833-87858)
with status `$04`, angle `$06` and look delay `$0F`. It publishes `$0A`,
`$00` and `$00` without touching either position or fraction. The engine
previously entered the ride with status `$0E` and the old slope angle.
The retained roll bit also affected the camera's vertical follow.

The native release at f13156 leaves mapping `$E3` and writes raw animation
`$00` with previous `$01`. `loc_426DA` (sonic3k.asm:87876-87881) writes
that word after the earlier playable slot skipped `Animate_Sonic` under
object control `$43`. The following player dispatch begins Walk at
mapping `$21`. The wall ride now owns the pose throughout that interval
and publishes the release word through the existing animation API.

The strict Sonic + Tails comparison advances from f13107, Sonic rolling
`0/1`, to f19060, Tails X velocity `-$0033/-$002C`. Error groups fall from
5,904 to 3,320 across the same 38,813 of 38,885 rows. It clears 5,953 rows
and removes 161,596 wrong frame-field pairs. The 8,447 added pairs start
at f19116 on rows that already failed. The gate, bootstrap, compared
fields and advertised auxiliary inventory match the parent. Complete LRZ
at f15124, solo Tails LRZ2 and HPZ22 have identical comparison reports.

The queued Java 25 Maven run passed 129 of 133 tests. The four strict
replay assertions reached their full gates, with zero execution errors
or skips. The wall-ride tests cover capture and release in both normal
and rewind runs. The S3K keep-greens and the route, Stageplay, rewind
architecture and broad-catch checks passed.

```bash
tests=TestS3kSonicTailsLrzSegmentTraceReplay,TestS3kLrzCompleteRunTraceReplay,TestS3kTailsFullChainLrz2SegmentTraceReplay,TestS3kTailsFullChainHpz22SegmentTraceReplay
tests=$tests,TestLrzWallRideObjectInstance,TestLrzWallRideRewindSpot,TestStageplayLateHolderRelease,TestS3kLrzRouteRewindSpots,TestRewindArchitectureGuard,TestRemainingRewindTailInventory,TestRewindHarnessCoverageRatchet,TestBroadCatchSwallowingGuard
tests=$tests,TestS3kAiz1SkipHeadless,TestSonic3kLevelLoading,TestSonic3kBootstrapResolver,TestSonic3kDecodingUtils
python3 tools/testing/maven_queue.py -Dmse=off -Ptrace-replay-r7,trace-segments \
  "-Dtest=$tests" -Dopenggf.headless.gl=surfaceless-egl test -B
```

### 2026-12-03 — Complete Lava Reef delayed rock animation release

On `840d158a24`, both f15123 animation passes enter Walk with previous
Roll, cursor 2 and timer 1. They publish mapping `$07` and leave previous
Walk, cursor 1 and timer 2. The original movie then executes the intact
rock at `($2219,$0192)` in slot 5. Player 2 is visible again and his own
push bit is already clear. The rock remains offscreen with push bit `$40`.
`loc_1DF88` (sonic3k.asm:41435-41438) enters the miss tail, and
`loc_1E0A2` (sonic3k.asm:41557-41567) writes `$0001` to Tails's animation
word before `sub_1E0C2` clears the latch (sonic3k.asm:41573-41577).
The rock is present until f15125 in the native slot observation.

`Animate_Tails` (sonic3k.asm:29393-29404) takes the reset at f15124 and
publishes `$07` again. The engine had cleared the rock latch without
publishing previous Run, so the animator used its existing cursor and
published `$08`. The rock now supplies the retained-latch policy to the
solid solver. The solver checks player visibility before releasing the
latch, then publishes the word for the next animation dispatch.

With the retained-rock code from L8's `f13f55615f` composed, the complete
replay advances from f15124 to f15281, Tails X `$24F1/$24EA`. It removes
exactly three incorrect mappings at f15124, f15127 and f15130. Error
groups fall from 3,609 to 3,606 at the same gate of 38,637 of 38,755 rows.
The ordinary lane comparison gives the same advance and removes the same
three pairs. Each of the four control reports matches its parent,
including the full comparison gate, bootstrap, and auxiliary inventory.

Queued Java 25 Maven passed 195 of 200 tests. The five strict replay
assertions were the only failures, with zero execution errors or skips.
The delayed-release test fails on the parent at previous Run publication
and passes with the rock policy. The focused solid, rewind, broad-catch,
and S3K keep-green checks passed.

```bash
tests=TestS3kSonicTailsLrzSegmentTraceReplay,TestS3kLrzCompleteRunTraceReplay,TestS3kTailsFullChainLrz2SegmentTraceReplay,TestS3kTailsFullChainHpz22SegmentTraceReplay,TestS3kSonicTailsAiz2SegmentTraceReplay
tests=$tests,TestAizLrzRockPlayerParticipation,TestSolidObjectManager,TestSolidOnScreenRenderFlag,TestS3kLrzRouteRewindSpots,TestRewindArchitectureGuard,TestRemainingRewindTailInventory,TestRewindHarnessCoverageRatchet,TestBroadCatchSwallowingGuard
tests=$tests,TestS3kAiz1SkipHeadless,TestSonic3kLevelLoading,TestSonic3kBootstrapResolver,TestSonic3kDecodingUtils
python3 tools/testing/maven_queue.py -Dmse=off -Ptrace-replay-r7,trace-segments \
  "-Dtest=$tests" -Dopenggf.headless.gl=surfaceless-egl test -B
```

### 2026-12-03 — Complete Lava Reef falling spike solid dispatch

On `be00ea1ea1`, the complete replay first differs at f15281. The native
spike centred at `($24FD,$01B4)` finishes its touchdown pass through
`loc_428FE` after `loc_428D6` (sonic3k.asm:88034-88046) clears collision
flags and installs `loc_42904`. Tails ends the pass at `$24F1`.
On f15282, `loc_42904` (sonic3k.asm:88049-88055) runs `SolidObjectFull`
and `loc_1E06E` moves Tails from `$24EF` to `$24EA`
(sonic3k.asm:41533-41536). The parent engine applied that side correction
on touchdown. The spike now invokes its solid checkpoint when its landed
routine is dispatched. The focused object-manager check fails on the
parent's early displacement and passes on the candidate.

The strict complete replay advances to f18337, Sonic Y `$0798/$0793`.
Error groups drop from 3,606 to 3,605. It clears all 44 wrong Tails X
values at f15281–f15324 and adds no wrong frame-field pairs. The full
comparison still covers 38,637 of 38,755 planned rows, with zero warnings
and the same bootstrap, compared fields and auxiliary inventory.

The Sonic + Tails LRZ, solo Tails LRZ2 and solo Tails HPZ22 reports match
their parent byte for byte. Queued Java 25 Maven passed 196 of 200 tests.
The four strict replay assertions were the only failures, with zero
execution errors or skips. The falling spike, solid manager, route
rewind, rewind guards, broad-catch guard and S3K keep-greens passed.

```bash
tests=TestS3kSonicTailsLrzSegmentTraceReplay,TestS3kLrzCompleteRunTraceReplay,TestS3kTailsFullChainLrz2SegmentTraceReplay,TestS3kTailsFullChainHpz22SegmentTraceReplay
tests=$tests,TestLrzFallingSpikeObjectInstance,TestLrzFallingSpikeRewindSpot,TestSolidObjectManager,TestS3kLrzRouteRewindSpots,TestRewindArchitectureGuard,TestRemainingRewindTailInventory,TestRewindHarnessCoverageRatchet,TestBroadCatchSwallowingGuard
tests=$tests,TestS3kAiz1SkipHeadless,TestSonic3kLevelLoading,TestSonic3kBootstrapResolver,TestSonic3kDecodingUtils
python3 tools/testing/maven_queue.py -Dmse=off -Ptrace-replay-r7,trace-segments \
  "-Dtest=$tests" -Dopenggf.headless.gl=surfaceless-egl test -B
```

### 2026-12-03 — Complete Lava Reef miniboss hand-shot contact geometry

On `00696a058b`, Complete LRZ first differs at f18337. The ROM's
`Touch_Height` (sonic3k.asm:20730-20745) reads the hand shot at
`($2D26,$07A8)`. Its top edge is `$07A4` and Sonic's rolling touch box
ends at `$07A3`, so this pass misses. On f18338, the same shot is at
`($2D28,$07A9)` and the scan reaches `Touch_Hurt`. The engine passed
the shot's sprite corner to the scanner, which then subtracted the
collision radii. The projectile now supplies the native centre used
by the scan and the hurt-direction calculation. The focused test
fails at the miss on the parent and passes both scans with the fix.

The complete replay advances to f18604, rings 5/6, and error groups
drop from 3,605 to 2,800. It clears 368 previously divergent rows.
It removes 27,870 wrong frame-field pairs and adds 51,785 on 8,661
previously divergent rows from f18791 through f38710. The all-fields
gate remains 38,637 of 38,755 planned rows, with the same bootstrap,
compared fields and auxiliary inventory and zero warnings. The three
control replay reports are byte-identical to the parent.

Queued Java 25 Maven passed 234 of 238 tests. The four strict replay
assertions were the only failures, with zero execution errors or
skips. The miniboss's hit path, shield deflection and rewind, body and
resource tests, native P2 touch, LRZ route rewind, rewind guards,
broad-catch guard and S3K keep-greens passed.

```bash
tests=TestS3kSonicTailsLrzSegmentTraceReplay,TestS3kLrzCompleteRunTraceReplay,TestS3kTailsFullChainLrz2SegmentTraceReplay,TestS3kTailsFullChainHpz22SegmentTraceReplay
tests=$tests,TestLrzMinibossInstance,TestLrzMinibossHitPath,TestLrzMinibossResources,TestLrzFallingSpikeRewindSpot,TestS3kNativeP2TouchHurtEligibility,TestSolidObjectManager,TestS3kLrzRouteRewindSpots,TestRewindArchitectureGuard,TestRemainingRewindTailInventory,TestRewindHarnessCoverageRatchet,TestBroadCatchSwallowingGuard
tests=$tests,TestS3kAiz1SkipHeadless,TestSonic3kLevelLoading,TestSonic3kBootstrapResolver,TestSonic3kDecodingUtils
python3 tools/testing/maven_queue.py -Dmse=off -Ptrace-replay-r7,trace-segments \
  "-Dtest=$tests" -Dopenggf.headless.gl=surfaceless-egl test -B
```

### 2026-12-03 — Lava Reef boss results name art

`Obj_LevelResultsInit` selects subtype $FFFF for the Lava Reef boss
arena and uses it for both the Act 2 digit and the character-name art
destination at tile $5A0, byte address $B400 (sonic3k.asm:62563-62575,
62587-62594). `Obj_LevelResultsCreate` waits for `Kos_modules_left` to
clear before it allocates the results children (sonic3k.asm:62631-62638).
The queued, synchronous, and restored results art use the same selection.

In the original solo Tails HPZ22 movie, the native subtype is set at
row 7681. The results children appear at 7689, the tally ends at 8140,
and `loc_2DCF8` clears the results wait at 8248. `loc_79A08` restores
control and Tails's $05 animation at 8249 (sonic3k.asm:161847-161861).
The engine's previous $AF00 name-art request left the recorded $B400
completion unmatched, stalling the results in Create. The focused
test checks both queued ROM sources and the $B400 destination.

The queued Java 25 run used `maven_queue.py -Dmse=off -Ptrace-replay-r7
-Dtest=… test -B` from `343869ff7c` with the results-art change, six
replays, three results test classes and the S3K keep-green set. Of 90
tests, 85 passed and five replay assertions remained. No tests skipped
or aborted. Sonic+Tails HPZ22 stayed green. Canonical HPZ, Sonic+Tails
MGZ, and the two solo Tails HCZ controls reproduced their exact parent
reports. The queue witness failed on the parent and passed with the fix.

Solo Tails HPZ22 advances from row 8249, animation $05/$13, to row
8702, Y $0AEC/$0AF0 at the destination load. The comparison gate
still completes, with 12,729 rows compared out of 12,956 planned
versus 12,747 on the parent. The change removes 16,955 mismatched
frame-and-field pairs and adds 2,570 on rows that already failed.
The remaining pairs form 480 groups versus 353 on the parent.

### 2026-12-03 — Sky Sanctuary boss art through the native queue

The native HPZ recording includes the Green Hill and Metropolis
recreations. `loc_7A244` queues the Green Hill misc archive at $8D00
(sonic3k.asm:162666-162678), `Obj_MechaSonicHead` queues the head archive
at $A5C0 (136320-136326), and `loc_7A6DC` queues the Metropolis orbs at
$83E0 (163113-163119). These first-dispatch requests match native module
completion ordinals 757, 758 and 763 at rows 3796, 3828 and 6165.
The existing sprite sheets provide the artwork for drawing. The
production requests also preserve the FIFO order for later loads.

On `d8b0e3ced9`, the blocked queue presents the Hyper stars archive at
ordinal 757 while the recording expects it at 759. Restoring the first
two submissions exposes the missing orb archive. Restoring all three
clears the five unmatched-completion groups and the pending-submissions
group, all starting at row 7512 or later. The canonical HPZ comparison
reaches its full gate at 7,462 compared rows out of 7,638 planned.
The 12 remaining groups start at row 7252 and belong to native partial
object-pass sampling.

The Java 25 run used `maven_queue.py -Dmse=off -Ptrace-replay-r7
-Dtest=… test -B` with the canonical HPZ replay, both SSZ and both
HPZ22 controls, the Green Hill and Metropolis arena and recipe tests,
and the four S3K keep-green classes. Of 127 tests, 123 passed and four
existing replay assertions remained. There were zero skips or execution
errors. Both arena witnesses failed on the parent and passed with the
three requests. The replay removes 13 mismatched frame-and-field pairs
and adds zero. All four control reports retain their parent outcomes.

### 2026-12-03 — Lava Reef Toxomister retirement

`TestS3kSonicTailsLrzSegmentTraceReplay` advances from row 19060 (Tails X
velocity `-$0033` / `-$002C`) to row 23830 (`$0000` / `-$0200`).
The full gate still compares 38,813 of 38,885 rows. The 3,320 error groups
fall to 2,218, with 4,769 rows cleared and no newly divergent rows.

On the original power-on movie in BizHawk 2.11, the coarse-X miss at
row 19059 reaches Sprite_CheckDeleteTouch, loc_85088 and loc_85094
(sonic3k.asm:179103-179110,179039-179048). The body sets status bit 7.
The cloud runs sub_8FFE0 (197024-197038) on Tails before Child_AddToTouchList
(178159-178163) sees that bit and schedules the cloud's deletion. The engine
was releasing the body without publishing its retirement to the cloud.
The two object slots now retain the pending deletion until their next
dispatch, and later puffs see the cloud's dispersal in the same pass.

Java 25 queued `-Dmse=off -Ptrace-replay-r7,trace-segments` qualification
compared the exact L1-composed base `ab1aae8e6e` with the fix. All 92
non-replay cases pass, including 61 S3K keep-green checks and the focused
body, cloud and rewind witness. The four replay assertions complete
without errors or skips. Complete LRZ, solo Tails LRZ2 and solo Tails
HPZ22 reports are byte-identical. The advanced replay reaches a later
pending queue diagnostic on an already divergent row.

### 2026-12-03 — Lava Reef Toxomister puff slots and the spilled ring

On `10b1f5f98f`, Complete LRZ first differs at f18604, rings 5/6.
The cartridge's `loc_8FDD8` (sonic3k.asm:196841-196849) uses
`CreateChild1_Normal` (sonic3k.asm:177015-177044) to allocate after
its cloud. At f17455, the cloud is in slot 40 and the puffs take
slots 41–47. Java put a puff in slot 4, pushing a returning fireball
launcher to slot 5. The launcher, still sprite, starpost and hidden
monitor then occupy different slots on the same route. Sonic's f18338
spill puts the relevant ring in native slot 4 and Java slot 5. The
bounce probe in `loc_1A75C` (sonic3k.asm:35664-35673) depends on the
slot. The cartridge ring crosses the arena's lower bound and retires
at f18546. Java's extra bounce leaves it available for Tails to collect
at f18604. The object test reproduces the earlier slot being taken and
verifies that the corrected allocation leaves it free.

The Complete LRZ replay advances to f18782, Tails X speed
`$0000/-$0200`, which is L7's miniboss drill contact. The 38,637 of
38,755 all-fields comparisons, bootstrap and auxiliary inventory are
unchanged. Error groups drop from 2,800 to 2,799. The fix removes 485
wrong frame-field pairs, clears 403 formerly divergent rows and adds
no divergent pairs or rows. The Sonic + Tails replay is byte-identical
at f23830 when both arms include L7's cloud-retirement `ad72845b8a`.
That commit must precede the puff allocation change. Without it, Sonic
+ Tails retains its f19060 frontier and gains 3,355 wrong field pairs
on already divergent rows, so that composition fails the replay gate.

Queued Java 25 Maven passed 251 of 258 tests. The seven strict replay
assertions account for all failures, with zero execution errors or skips.
The five other replay reports match their exact parents byte-for-byte.
The Toxomister unit, art, presentation and rebound tests, boss and solid
contact tests, rewind guards and S3K keep-greens passed.

```bash
tests=TestS3kLrzCompleteRunTraceReplay,TestS3kSonicTailsLrzSegmentTraceReplay,TestS3kTailsFullChainLrz2SegmentTraceReplay,TestS3kTailsFullChainHpz22SegmentTraceReplay
tests=$tests,TestS3kTailsFullChainLrzSegmentTraceReplay,TestS3kKnucklesSuperLrzSegmentTraceReplay,TestS3kKnucklesSuperLrz2SegmentTraceReplay
tests=$tests,TestToxomisterBadnikInstance,TestToxomisterPresentation,TestToxomisterArt,TestS3kLrzToxomisterReboundHeadless
tests=$tests,TestLrzMinibossInstance,TestS3kNativeP2TouchHurtEligibility,TestSolidObjectManager,TestS3kLrzRouteRewindSpots,TestRewindArchitectureGuard,TestRemainingRewindTailInventory,TestRewindHarnessCoverageRatchet,TestBroadCatchSwallowingGuard
tests=$tests,TestS3kAiz1SkipHeadless,TestSonic3kLevelLoading,TestSonic3kBootstrapResolver,TestSonic3kDecodingUtils
python3 tools/testing/maven_queue.py -Dmse=off -Ptrace-replay-r7,trace-segments \
  "-Dtest=$tests" -Dopenggf.headless.gl=surfaceless-egl test -B
```

### 2026-12-03 — Lava Reef miniboss drop and slam contact

`TestS3kSonicTailsLrzSegmentTraceReplay` advances from row 23830 (Tails X
velocity `$0000` / `-$0200`) to row 24580 (`tails_y`, `0x07A4` /
`0x07A3`) on `ad72845b8a`. The all-fields comparison still covers
38,813 of 38,885 rows. Mismatch groups fall from 2,218 to 2,034. The
patch clears 1,584 whole rows and 16,284 field pairs, and adds 49 pairs
on already divergent rows.

The native wait continuation `loc_786BC` (sonic3k.asm:160232-160237) arms
the drop. `loc_786DA` (sonic3k.asm:160240-160243) adds it to the collision
list on the moving pass. The impact continuation `loc_786EA`
(sonic3k.asm:160246-160255) installs the slam. `loc_7871A`
(sonic3k.asm:160258-160266) first resolves `SolidObjectFull` on its own
dispatch, before its hit and wait logic.

Both fresh parent reports on L1's `10b1f5f98f` match the archived
reports byte for byte. The Sonic + Tails complete-emerald segment report
is unchanged in this pair, with its earlier row 19060 failure. Complete
LRZ keeps the row 18604 ring mismatch and the 38,637 / 38,755 gate.
It has zero newly divergent and zero newly matching rows, with 2,800 to
2,732 mismatch groups. The change removes 1,019 field pairs and adds
1,986 on 1,610 already divergent rows between 18828 and 38249. Rows
19089 through 19207 match in both arms. The isolated publication-only
change had diverged on those 119 rows.

Java 25 ordinary qualification uses
`python3 tools/testing/maven_queue.py -Dmse=off -Ptrace-replay-r7,trace-segments`
with the four LRZ and HPZ22 replay classes, three drill test classes,
and the S3K keep-green set. All focused tests pass, and the four
remaining strict replay assertions reach their comparison gates
with zero execution errors or skips.

### 2026-12-03 — Solo Tails Lava Reef rock side contact

On `84c10cf538`, solo Tails LRZ2 first differs at f2452. Both engines
reach `($137F.6200,$0649.6E00)` with horizontal velocity `$039C`.
The rock's `SolidObjectFull` side path `loc_1E056`
(sonic3k.asm:41526-41539) puts Tails at `$137D.6200` and clears
horizontal and ground velocity. `loc_1E094`
(sonic3k.asm:41548-41554) reports the airborne side contact without
setting the push latch. The rock stays intact on the cartridge. Java
then runs its break path, moves Tails four more pixels left and restores
`$039C` to both velocities.
`AIZLRZEMZRock_CheckP1PushConditions` (sonic3k.asm:44207-44226) reads
`Super_Sonic_Knux_flag`, whereas `Tails_Transform`
(sonic3k.asm:28712-28722) sets `Super_Tails_flag`. The rock now gives
powered Sonic the native Player 1 shortcut and tests Tails's roll and
speed through its ordinary branch.

The focused test fails on the parent at the unexpected shatter.
The candidate keeps the rock solid at `$039C`, breaks it at `$0480`
and preserves the powered Sonic shortcut. The strict replay advances
to f2690, camera Y `$05D8/$05D6`. Error groups drop from 814 to 715.
The pair reports 9,405 of 9,552 planned all-fields comparisons and no
warnings in either arm, with the same bootstrap and comparison fields.
It clears 238 formerly divergent rows and introduces none. There are
2,934 removed field/row pairs and 3,402 added pairs across 2,668
previously divergent rows, all within f2705–f9526.

Queued Java 25 Maven passed 217 of 225 tests, with eight strict replay
assertions, zero execution errors and zero skips. The eight control
reports match their parents byte-for-byte, including green ICZ2. The
rock, solid, route-rewind, bridge, rewind guard and keep-green checks
passed.

```bash
tests=TestS3kTailsFullChainLrz2SegmentTraceReplay,TestS3kTailsFullChainLrzSegmentTraceReplay,TestS3kKnucklesSuperLrzSegmentTraceReplay,TestS3kKnucklesSuperLrz2SegmentTraceReplay
tests=$tests,TestS3kLrzCompleteRunTraceReplay,TestS3kSonicTailsLrzSegmentTraceReplay,TestS3kTailsFullChainHpz22SegmentTraceReplay,TestS3kSonicTailsAiz2SegmentTraceReplay,TestS3kSonicTailsIcz2SegmentTraceReplay
tests=$tests,TestAizLrzRockPlayerParticipation,TestSolidObjectManager,TestS3kLrzRouteRewindSpots,TestS3kAiz1RouteRewind,TestS3kTensionBridgeObject,TestIcz2ColdCubeBridgeRoute
tests=$tests,TestRewindArchitectureGuard,TestRemainingRewindTailInventory,TestRewindHarnessCoverageRatchet,TestBroadCatchSwallowingGuard,TestS3kAiz1SkipHeadless,TestSonic3kLevelLoading,TestSonic3kBootstrapResolver,TestSonic3kDecodingUtils
python3 tools/testing/maven_queue.py -Dmse=off -Ptrace-replay-r7,trace-segments \
  "-Dtest=$tests" -Dopenggf.headless.gl=surfaceless-egl test -B
```

### 2026-12-03 — Death Egg Spikebonker slot lifetime

The Spikebonker pivot at `loc_91AD2` (sonic3k.asm:199086-199092) allocates the collision head as a separate object. `loc_85094` (sonic3k.asm:179045-179048) and `Go_Delete_Sprite` (sonic3k.asm:179227-179230) keep the body and children in their slots until their next dispatch. The merged Java mace freed a slot that the spring took, displacing subsequent tube allocations.

The solo Tails SSZ-labelled replay records the wide tube taking the grounded rider in its lower slot before the narrow tube can release him.

`TestS3kTailsFullChainSszSegmentTraceReplay f7566 player_mapping_frame 0x0032/0x0031 -> f9712 status_byte 0x0028/0x0008 groups 883 -> 882 rows 23127 -> 23127 removed/added 1 0 newly red 0 same payload False same gate True`

### 2026-12-03 — Death Egg conveyor underside escape

At a shallow grounded underside contact, `loc_1E134` (sonic3k.asm:41630-41639) rejoins `loc_1E042`. `loc_1E06E` (sonic3k.asm:41533-41545) sets both push bits while leaving outward horizontal velocity intact. Death Egg's conveyor pad calls `SolidObjectFull` from `loc_47B12` (sonic3k.asm:93821-93832).

In the SSZ-labelled solo Tails replay, the conveyor separates Tails by $0B pixels while he keeps his existing invisible-block support. The push status and the following mapping span now match.

`TestS3kTailsFullChainSszSegmentTraceReplay f9712 status_byte 0x0028/0x0008 -> f13087 camera_y 0x029B/0x0299 groups 882 -> 880 rows 23127 -> 23127 removed/added 49 0 newly red 0 same payload False same gate True`

### 2026-12-03 — Death Egg Tails flight input

`Tails_Test_For_Flight` (sonic3k.asm:28663-28679) reads each newly pressed
action button. On f13087 the controller word is $7820. `loc_1515C`
(sonic3k.asm:28686-28706) restores the standing radii, clears rolling and
starts flight. The resulting centre is inside the vertical follow window.
The replay now uses the new C press while A and B remain held.

With the Super Flicky art producer from `97172c7432` in both arms,
`TestS3kTailsFullChainSszSegmentTraceReplay` advances from f13087 camera Y
$029B/$0299 to f15004 mapping $AD/$B1. Both arms reach the 23,249-row gate.
The delta is 35,340 removed and 4,654 added field mismatches, with all additions
on previously divergent rows.

The report counts 23,127 retained rows on the parent and 23,126 with the
flight fix. Both run f13607 (zero-based BK2 row 457666) as a VBlank-only
row in DEZ1 and skip its gameplay comparison. The parent counts one
structural-only unmatched Kos completion on that row. The flight fix
allows the matching prepared module to complete, so the extra error
entry disappears. Native DEZ2 starts later, at f15359.

### 2026-12-03 — Death Egg Chainspike children and Flicky targeting

The Chainspike body occupies slot 8 at f12644 and creates all four children
in their native slots at f12645. At f13047, the manager removed the left child
when its X reached $2FFB, although the body was still live. `loc_91D52` and `loc_91E72`
(sonic3k.asm:199351-199356,199454-199462) use the parent-status checks in
`Child_DrawTouch_Sprite` and `Child_AddToTouchList` (178144-178163).
The children's lifetime now follows those owner checks.

Broken monitor shells leave the response list when `Obj_MonitorAnimate`
(sonic3k.asm:40548-40556) takes over. `loc_2D5B6` (62051-62053) publishes
the bonus stars with their live orbit position. Flickies use the previous
`Render_Sprites` result for those stars and retain the sampled destination
on the pass `Obj_SuperTailsBirds_GetDestination` (35182-35203) releases it.

With L1's `68090462c9` and L7's `97172c7432` in the composition,
`TestS3kTailsFullChainSszSegmentTraceReplay` moves from f15004 mapping
$AD/$B1 to f17056 Y $0380/$0381. The all-fields gate is 23,249 recorded
rows. The earlier 16 structural unmatched-completion entries occur during
the Slot Machine load and clear as the engine enters the correct load.
The gameplay comparison coverage is unchanged.

### 2026-12-03 — Legacy HPZ22 Act 3 ring observation

The original `s3k-complete-sonic-tails.bk2` was re-recorded from power-on
with BizHawk 2.11 and TraceChaser `6200afe74d` in complete-run mode with
`--load-queue-state`. The `hpz22` leaf begins at BK2 380459 and retains
all 16,260 trace rows. The decoded physics, auxiliary and hardware-timing
streams are byte-for-byte identical to the legacy leaf.

The V5 level-entry recorder samples the Act 3 flag and ring word during
PreLevel at BK2 380390. It observes flag $FF and ring word $0090, which
`loc_59B1C` (sonic3k.asm:119410-119424) consumes during the first screen
event at BK2 380459. The published metadata includes the observed
start-table entry, flag and ring word. The existing standalone import
uses the recorded bank once at entry.

Paired Java 25 runs on `1f493642b4` used
`python3 tools/testing/maven_queue.py -Dmse=off -Ptrace-replay-r7 -Dopenggf.headless.gl=surfaceless-egl -Dopenggf.trace.fixtureRoot=<paired-fixtures> -Dtest=TestS3kHpz22CompleteRunTraceReplay test -B`.
The parent used L7's native start-table and flag declaration from
`dc95640445`. The candidate added the recorded ring word. Both reached
the full gate with 15,960 comparisons, zero warnings and zero skips.
The first divergence moves from frame 0 (144 versus 0 rings) to
frame 111 (146 versus 145 rings). The candidate removes 228 ring
field/row pairs and adds zero. The strict report has 3,791 groups
versus 3,790 on the parent because matching rows split existing groups.
The first other error remains player Y at frame 412.
`TestLevelEntryProvenance`, `TestLevelEntryRamMetadata` and
`TestTraceSegmentCarriedStateResolution` pass all 39 selected cases.
### Stock Sonic 2 display-load phase

The same stock power-on movie recorded in BizHawk 2.11 with TraceChaser
`7f901d668c` produces 352 initialization events across 27 Level loads.
The manifest and logical comparison payloads match the previous capture.
Only the compressed run-root timing companion is installed.

The prepared `display_clear` prefix covers the masked title-art work
in `Level` (s2.asm:4766-4771). Its native resume reaches the DMA clear
in `Level` (s2.asm:4857-4858). The closed-source gap driver publishes
its current movie row before the fade callback enters the load. The
engine retains its title decision across the hold, including when a
death-restart caller returns, and binds the card before its next V-int.

All 13 Level discard stamps match the native rows, including the
MCZ2 to OOZ1 transfer at BK2 170292 and the two routine-zero entries
before the OOZ2 clear at 182025. The Java 25 `-Dmse=off -Ptrace-replay`
gate compared all 28 gameplay segments and seven special stages with
byte-identical comparison reports. It checked all 34 gaps. Strict gap
failures fell from 17 to the existing ten, with no new failing windows.
The gate passed 82 of 83 tests with zero errors or skips. Its sole failure
is the ten inherited timing comparisons in the continuous replay.

Moving only the production queue clear back before the hold in a scratch
build restores all 13 early stamps and all 17 failing windows. That replay
still compares the same gameplay and special-stage reports. The focused
hold test also fails because the submitted DMA retires before resume.

### 2026-12-03 — KiS2 CPZ2 reads the native P1 checkpoint path

`Obj79_SaveData` saves `MainCharacter`'s path and `Obj79_LoadData` restores it
(kis2disasm/s2.asm:47939,47990). The V5 S2 recorder labels that physical slot
`sonic` regardless of the playable occupying it. The standalone special-stage
return importer now uses the slot tag. The CPZ2 entry records `$0E/$0F`; the
previous roster-name lookup missed the observation and kept `$0C/$0D`.

On `53a8d8cf96` and the candidate, Java 25 queued Maven `-Dmse=off -Ptrace-replay`
compared the same four KiS2 cold leaves with `all` verification and unchanged
row counts. The focused resolution witness failed on the parent at the absent
`setTopSolidBit($0E)` call and passed on the candidate. The death-restart witness
preserved the existing path import gate.

| KiS2 leaf | Before | After | Compared rows |
| --- | --- | --- | --- |
| Seg11 CPZ2 | f595 Y `$05DC/$05DA`, 2,275 groups | Green, 28,983 field/row pairs removed | 5,510 |
| Seg14 ARZ2 | f0 rings `7/0`, 12 groups | Identical | 5,183 |
| Seg4 EHZ1b | f155 `dynamic_art.frame` `155/154`, 431 groups | Identical | 2,392 |
| Seg8 EHZ2b | f600 compared Y `$0426/$0425`, 1,726 groups | Identical | 3,222 |

The candidate also passed the stock S2 and KiS2 Seg12 ARZ1 controls, all 17
carried-state resolutions, nine standalone-carry controls and 11 replay
invariant checks. The only three assertions in the 43-test selection were the
unchanged cold-leaf comparisons. There were no execution errors, skips, or
newly divergent rows.

### 2026-12-03 — S2 special-stage return sidekick placement

`Level_ClrRam` clears Tails’ object slot before `Obj79_LoadData` restores
Sonic’s integer position and `InitPlayers` places Tails at Sonic’s center
minus `$20` in X and plus 4 in Y (s2.asm:4806-4808,44776-44779,5191-5195).
The original stock movie records zero Y fraction from spawn through the
leading Obj02 dispatch, all 25 remaining locked dispatches and the first
playing row on each of the first three special-stage returns.

The matched Java 25 `-Dmse=off -Ptrace-replay` controls on `9fa78fe10d` had
a focused placement assertion of Y 174 expected and 170 actual. Using
native center writes with cleared fractions makes that witness pass. All
57 stock S2, KiS2 and stock S3K comparison payloads are byte-identical.
The three inherited chain assertions retain their identities and messages.
Both arms compared six tests with zero execution errors or skips.

The separate held stock prepared title pass also runs `TailsCPU_Init`
before movement at the leading dispatch, as `Obj02_Control` does
(s2.asm:38963-38979,39094-39103). That diagnostic clears all three first-row
Y-fraction differences and all 81,750 previous strict groups across those
three returns. With the first five loads captured, the dry interrupt
inside Obj18 preserves both requests submitted on BK2 46347 until the
native 46349 drain. All eight SS4 return gap edges match. The ordinary
EHZ1-to-EHZ2 title art still differs at BK2 32921, and the sixth load’s
additional timing phases are outside the diagnostic capture. The prepared
continuation remains held.

### 2026-12-03 — S2 ordinary title art after a prepared level load

The ordinary EHZ1 to EHZ2 handoff keeps the same prepared production load
through its completion receipt via `f87ddd8b5c`. Carry that load’s title
ownership into gap admission. The real title loop runs `RunObjects`
between counted interrupts (s2.asm:5060-5066), and `LoadTailsDynPLC`
submits the changed mapping there (s2.asm:41659-41689). Re-arming the
legacy gap hold after the receipt buffered those submissions until the
end of the card.

BizHawk 2.11 on the original stock REV01 movie records mapping `$10`
submitted at BK2 32921 and drained at 32922, then `$11` submitted at
32929 and drained at 32930. The prepared replay now matches all 12 art
edges in the gap, up from ten, and removes 14,289 strict error groups
from the EHZ2 report. All 11 reached segment reports match the stock
reference byte-for-byte, and all ten reached strict gaps pass.

The Java 25 `-Dmse=off -Ptrace-replay` gate selected
`TestS2CompleteEmeraldRunChain`, `TestTraceRunReplayWalkerControlFlow`
and `TestSpecialStageReturnLoadReceipt` in the off-tree stock
composition with the first six native load observations. The 44 focused
cases passed with zero skips. The chain itself stops at load six phase
10 at BK2 57004, where the engine batches Obj34 while the ROM dispatches
each title slot separately. This checkpoint delivers the verified
ordinary handoff alone.
### 2026-12-03 — MHZ1 signpost countdown and results dispatch

The ZoneSlice signpost lands at f12781 in slot 17. `loc_838AA`
(sonic3k.asm:176282-176285) sets `$40`. Java had shortened the countdown
to `$3F`, locking Tails one pass before he could publish delayed Down.
At f12846 `loc_13EB8` (sonic3k.asm:26824-26826) writes `$0200` before
`loc_838D6` (sonic3k.asm:176303-176312) sets the signed lock. Tails retains
that input through f12848.

`Obj_EndSignResults` (sonic3k.asm:176326-176334) applies Sonic's victory pose
and allocates the results object at f12847. Its slot 5 is behind the
signpost in `Process_Sprites` (sonic3k.asm:36005-36034), so
`Obj_LevelResultsInit` (sonic3k.asm:62557-62571) first runs at f12848.
Restoring the full timer and the grounded results dispatch removes the
three input differences with no additions across 28,004 compared rows.
The slice next differs at f16759 in Tails' animation.

### 2026-12-03 — MHZ2 walking pose before slope repel

At ZoneSlice f16759, Tails enters `Tails_Stand_Path`
(sonic3k.asm:27551-27568) with Wait and inertia `$0041`. `loc_14CD4`
(sonic3k.asm:28160-28163) publishes Walk and inertia `$0065`. Then
`loc_11E4E` (sonic3k.asm:23961-23972) arms move lock `$1E` and
`loc_11E70` (sonic3k.asm:23975-23979) kicks inertia to `$00E5`.
Java produced the same inertia and lock but let the new lock suppress
Walk. Publish the pending directional pose before applying the slip.

The movement witness fails on the parent and passes with the fix.
ZoneSlice removes 63 animation and mapping differences and adds zero
across 28,004 compared rows. The first remaining difference is Sonic's
Y at f19873. MHZ5 and MHZ9 remain green.

### 2026-12-03 — Carnival Night balloon contact in object order

On the original Knuckles movie, BizHawk 2.11 input 156075 executes
`loc_31EDE` in hover fan slot 5 and clears Knuckles' Y speed to zero
(sonic3k.asm:67441-67450). Balloon slot 6 then consumes the contact in
`loc_31754` (sonic3k.asm:66809-66824) and reaches `sub_317AE`
(sonic3k.asm:66849-66870). The write changes Y speed to `$F900`,
matching the strict f1389 row.

The balloon owns that launch and its animation in the same dispatch.
The focused witness holds velocity after the touch callback and observes
the launch on the balloon's turn. A second witness restores the pending
contact and reproduces the launch through rewind.

Paired Java 25 verification uses parent `7ddb20ecf7` and the
[same r7 comparison selection](#2026-12-03--hydrocity-platform-wait-and-rider-release),
with the added `TestCnzBalloonInstance`,
`TestS3kCnzLocalTraversalHeadless`, and `TestS3kCnzLocalMechanicsRewind`
selectors. The profile and test command are unchanged.

| Replay | Parent frontier | Candidate frontier | Strict groups | Comparison keys / planned rows |
| --- | --- | --- | --- | --- |
| `TestS3kKnucklesSuperCnzSegmentTraceReplay` | f1389 Y speed `-$0700/$0000` | Green | 466 → 0 | 4,362 / 4,362 |

The [CNZ1 coverage matrix](../architecture/validation/levels/s3k-cnz-act1.md#balloon-contact-after-the-hover-fan)
records the tested contact, rewind, and local traversal scope.

The candidate passes 214 of 234 cases, including all 61 keep-green checks
and 28 additional CNZ controls. The 20 inherited strict assertions are
unchanged, with zero errors or skips. The target removes 47,032 field/row
pairs and adds none. Its cleared pending-submission diagnostic accounts
for the only removed report field. All other 31 replay reports are
byte-identical.

### 2026-12-03 — Marble Garden Lightning ring admission

In the original Knuckles movie, BizHawk 2.11 input 108370 (f1129)
finds Knuckles at Y `$0033`. The player edge becomes `$FFF3` in
`Test_Ring_Collisions` (sonic3k.asm:18488-18498).
`Test_Ring_Collisions_NextRing` (sonic3k.asm:18514-18542) rejects all
three candidates when their Y subtraction borrows and adding back
the ring diameter produces no carry. The same three placements
reach `AllocateObject` at inputs 108371 through 108373. The third
awards the fiftieth ring at input 108374 (f1133). The parent awards
that ring at f1131.

The [MGZ1 coverage matrix](../architecture/validation/levels/s3k-mgz-act1.md#lightning-shield-attraction-across-coordinate-boundaries)
records the focused witness at each side of the wrapped edge.
The paired Java 25 run uses parent `01a477e963` and the
[same 32 replay and component selectors](#2026-12-03--carnival-night-balloon-contact-in-object-order),
adding `TestRingNativeSlotDispatch`, `TestRingManager`,
`TestRingManagerActiveIndices`, `TestRingManagerRewindSnapshot`,
`TestS3kAttractedRingAwardPhase`, and `TestS3kAttractedRingNativeSlotBinding`.
The Maven profile and flags are unchanged.

| Replay | Parent frontier | Candidate frontier | Strict groups | Comparison keys / planned rows |
| --- | --- | --- | --- | --- |
| `TestS3kKnucklesSuperMgzSegmentTraceReplay` | f1131 rings `49/50` | f1458 ground speed `$0000/$034C` | 1,365 → 1,376 | 8,832 / 8,833 |

The candidate removes 5,613 frame-and-field mismatches and adds none.
The group count rises because shorter surviving intervals split
previously contiguous groups. The other 31 reports are byte-identical.

The candidate passes 305 of 325 cases, including all 91 added ring
checks and the 61 keep-green checks. The same 20 strict replay
assertions remain, with zero execution errors or skips.

### 2026-12-03 — Marble Garden standard wall contact

At BK2 input 108699 (Knuckles f1458), the wall in slot 10 calls
`SolidObjectFull` from `loc_21568` (sonic3k.asm:45696-45707).
`loc_1E0F6` and `loc_1E104` (sonic3k.asm:41605-41627) clear ground and
Y speed and move Knuckles to Y `$068B`. The wall receives `D6=$00040003`.
The side-bit mask in `loc_215A4` (sonic3k.asm:45715-45718) reduces that
value to zero after the swap. The wall stays intact. Java previously
reused the saved X speed as ground speed and stepped Knuckles four
pixels to the right as part of the breakup.

The [MGZ1 matrix](../architecture/validation/levels/s3k-mgz-act1.md#standard-breakable-wall-contact)
records the focused underside and airborne side-contact checks. The
paired Java 25 run uses parent `b37d134a38` and the
[same replay and component selectors](#2026-12-03--marble-garden-lightning-ring-admission),
adding `TestS3kBreakableWallPlayerParticipation`,
`TestMhzBreakableWallObjectInstance`, `TestS3kIczBreakableWallObject`,
and `TestObjectSolidContactController`. The Maven profile and flags
are unchanged.

| Replay | Parent frontier | Candidate frontier | Strict groups | Compared keys / planned rows |
| --- | --- | --- | --- | --- |
| `TestS3kKnucklesSuperMgzSegmentTraceReplay` | f1458 ground speed `$0000/$034C` | f1937 status byte `$21/$01` | 1,376 → 3 | 8,832 / 8,833 |
| `TestS3kMegaMgzSegmentTraceReplay` | f1516 ground speed `$0000/$0398` | f6006 X `$0FB5/$0FB6` | 529 → 43 | 8,584 → 8,572 / 8,721 |

Knuckles clears 46,073 frame-and-field pairs and adds zero. Mega
clears 98,178 pairs and adds 21 on ten previously divergent rows.
Nine pairs concern speed on f6006–6025. Eight concern queue state
at f8593 and four at f8695. Both replay gates complete with zero
newly divergent rows. Mega's 12 fewer comparison keys carried
unmatched-completion diagnostics on the parent.

The other 30 replay reports are byte-identical. The candidate passes
344 of 364 cases, including the 61 keep-green checks and all 39 added
component checks. The same 20 strict replay assertions remain, with
zero execution errors or skips.

### 2026-12-03 — Marble Garden Tunnelbot trigger before platform contact

In the original Knuckles movie, `Tunnelbot_SetTriggerAndDelete`
(sonic3k.asm:184903-184906) writes `$FF` to the trigger byte at BK2
109166 (f1925). Both later platform slots move before their solid calls.
The two-pixel platform moves to Y `$061A`, and the one-pixel platform
moves to Y `$0619`, following `loc_3466E` (sonic3k.asm:71034-71071).

At BK2 109178 (f1937), the first platform moves to Y `$0632` and
reaches `loc_1E06E` (sonic3k.asm:41533-41545) with zero X penetration.
It sets the platform's push bit and advances Knuckles' status from `$01`
to `$21`. The focused [platform coverage](../architecture/validation/levels/s3k-mgz-act1.md#tunnelbot-trigger-and-platform-contact)
covers both platform speeds and the separate dash-trigger slot order.

The paired Java 25 run uses parent `841e554ef9` and the
[same selectors](#2026-12-03--marble-garden-standard-wall-contact), adding
`TestS3kSonicTailsMgzSegmentTraceReplay`,
`TestS3kMgzTriggerPlatformObject`, `MgzDashTriggerObjectInstanceTest`,
`TestS3kMgzDashTriggerAdjacentSpindash`,
`TestS3kMgzDashTriggerNoSpindashDonation`, and `TestTunnelbotTouchState`.
The Maven profile and flags are unchanged.

| Replay | Parent frontier | Candidate frontier | Strict groups | Compared keys / planned rows |
| --- | --- | --- | --- | --- |
| `TestS3kKnucklesSuperMgzSegmentTraceReplay` | f1937 status byte `$21/$01` | f1938 status byte `$01/$21` | 3 → 3 | 8,832 / 8,833 |

The candidate clears two frame-and-field pairs and adds 21 Push
mismatches at f1938–1958. Those rows already had mapping mismatches.
The replay has zero newly divergent rows, and its first mismatch is one
frame later.

The other 32 reports are byte-identical, including the Sonic+Tails MGZ
control measured on the same parent. The run passes 371 of 392 cases,
including the keep-green set and 27 additional component checks.
The 21 carried strict replay failures include that control's existing
f29755 mismatch. The run has zero execution errors or skips.

### 2026-12-03 — Pachinko streams placed rings by camera Y

`loc_E904` (`sonic3k.asm:18305-18328`) opens the vertical ring window
and `loc_E9CA` (`sonic3k.asm:18424-18477`) refreshes it. The player
scans the retained ROM-ordered band before the camera refresh. The
previous horizontal window let Tails attract a ring one pass early
in Pachinko 2. The regression check exercises both vertical edges,
ROM order at equal Y, and the next refresh after restoring a capture.

| Segment replay | First ring error before | After | Compared rows |
|---|---:|---|---:|
| Solo Tails Pachinko 2 | f1927 (218/219) | Green | 2,344 |
| Knuckles Super Pachinko 3 | f1962 (123/124) | Green | 2,973 |
| Knuckles Super Pachinko 4 | f2190 (159/160) | Green | 3,177 |

The matched comparison used `ae2eea84a7` with the runtime changes from
`31ee7a05da` and `d73399a3fc` in both builds. All three replays clear
two error groups each, with zero warnings and unchanged comparison gates.
The other nine selected Pachinko reports are byte-identical.

The Java 25 Maven queue run with `-Ptrace-replay-r7,trace-segments`
and exact selectors passed all 154 tests, with zero errors, failures,
or skips. The full AIZ slice, AIZ opening, AIZ1 skip, AIZ2 forest
loop, Gumball replays, nested Knuckles Slots replay, and standard S3K
controls passed.

### 2026-12-03 — Angel Island Act 2's floating capsule for Knuckles

`AIZEndBoss_StartCapsuleSequence` (`sonic3k.asm:138314-138325`) calls
`Boss_LoadEggCapsuleAndAnimals` unconditionally. Using a signpost for
Knuckles revealed a hidden monitor, which lifted him six pixels. Native
floor probes return zero and the monitor stays hidden. The boss retains
its slot through the results, then owns Knuckles' jump and fall.
`AIZEndBoss_KnucklesFallSetup` (`sonic3k.asm:138409-138423`) sets the fall
mapping. `loc_16614` (`sonic3k.asm:30489-30498`) preserves it under
object-control bit 1.

`TestS3kKnucklesSuperAiz5SegmentTraceReplay` goes from 72 error groups
starting at f3021 (`x_speed` `$0217/$0000`) to zero, with 3,868 compared
rows and the full 4,011-row gate. Mega AIZ5 goes from 4,967 errors,
starting at f2564 (`y` `$067D/$0677`), to zero through the last source
gameplay comparison at f3487. Its first eight segment reports and the
eight standalone control reports are byte-identical to their baselines.

The Mega campaign now stops at the Hydrocity load with
`java.lang.IllegalStateException: unconsumed initialization timing before raw frame 27561`.
L2 owns this exposed boundary. The recording starts the `DISPLAY_CLEAR`
hold at BK2 27560. The campaign remains incomplete at that boundary.

Java 25, `python3 tools/testing/maven_queue.py -Dmse=off -Ptrace-replay-r7,trace-segments "-Dtest=<19 focused selectors>" test -B`,
on `bfa8bae917` with this fix and the runtime patches from `31ee7a05da`
and `d73399a3fc`, passes 175 of 176 checks. The Mega boundary is the sole
execution error, with zero assertion failures or skips. Both Mega prefix
checks, capsule and rewind checks, and the AIZ and bonus controls pass.

### 2026-12-03 — Hidden Palace compares completed object passes

Canonical Sonic and Tails HPZ clears all twelve physics groups on f7252
and f7254. The replay reports six groups, down from eighteen, with the
same 7,474 compared rows and full 7,638-row gate. The first error moves
from Sonic Y ($005B/$005A) to the existing unmatched Kosinski completion
at f7512. All six remaining timing groups retain their frames and values.

`VInt_0_Main` (`sonic3k.asm:591-604`) interrupts `sub_246DA`
(`sonic3k.asm:49570-49811`) during `LevelLoop`'s sprite pass
(`sonic3k.asm:7916-7953`). BizHawk 2.11 records the saved return PCs
$24760 and $24984, lag advancing once, and the level clock held at
$1C3B and $1C3C. The full original movie produces ten native pairs in
HPZ. The first eight differ only in the camera fields. All physics,
hardware timing, and pre-existing auxiliary data match the previous
recording. The two updated files carry the exact native observations
and the V5 capability. The original unflagged replay still exposes
the physics errors. The comparison guards also reject flags on complete
rows and verify that inputs and raw clocks stay on their original rows.

Java 25 `python3 tools/testing/maven_queue.py -Dmse=off -Ptrace-segments "-Dtest=<22 exact class and method selectors>" test -B`
on `ffadd1b630` with this change and the matched L7
`da75b58ce8`, `c2e342951f`, `343869ff7c` and L12
`31ee7a05da`, `d73399a3fc` runtime patches passed 192 of 194 checks.
HPZ and SSZ account for the two pre-existing assertions, with zero
execution errors and skips. All nine other replay reports are
byte-identical, including the S1, S2, KiS2, and S3K controls.
The AIZ1 skip, AIZ2 forest loop, and S3K load and decoding checks pass.
The final source represents the auxiliary observation with the existing
`TraceEvent.StateSnapshot` type to preserve the public Mod API. Queued
Java 25 verification recompiled the three affected files over the same
Maven build and repeated all 194 checks. All ten replay reports matched
the Maven reports byte for byte.

### 2026-12-03 — Hydrocity intro hands animation to the spring

In the solo-Tails campaign, HCZ1 segment 9 f137 records the upward spring
in slot 6, subtype `$01`, launching Tails at Y speed `$F000`. The raw
animation changes to Walk `$00` and the mapping remains `$8A` until the
next player dispatch. `Obj_Spring_Up` calls `sub_22F98`, whose `loc_22FE0`
writes Walk and the flip (sonic3k.asm:47701-47721,47759-47794).
`loc_6834` and `loc_685C` seed the falling animation on entry
(sonic3k.asm:8164-8190). Title-card staging clears the intro manager's landing flag while holding
the destination. Restoring the assembled player brings back the `$1B`
override. The upward spring now clears that stale override before its
own animation write. The existing mapping survives until the next player
pass, when the native spring flip selects `$37`.

The focused spring witness fails before the fix because forced `$1B`
survives the launch. With the fix, Walk survives the next player update
while the player is still airborne. All four standalone HCZ1 replay
reports are identical across the pair.

HCZ1 segment 9 now completes with 263 → 0 animation mismatches and
zero physics mismatches in both builds. The solo-Tails campaign still
stops at the shared SS5 return check with five recorded emeralds and
four in the engine.

Java 25 `python3 tools/testing/maven_queue.py -Dmse=off -Ptrace-replay-r7,trace-segments "-Dtest=<49 exact class selectors>" test -B`
tested this patch on `9670a21c62` with the authored runtime patches
from `31ee7a05da`, `d73399a3fc`, `ae7f56a1a6` and `9af6652db0`.
147 of 168 checks passed. The same 20 assertion failures and one
execution error remain, with zero skips. The other 67 replay reports
are byte-identical. All 12 Pachinko replays, the Sonic and Tails AIZ
opening, AIZ zone slice, AIZ1 skip, AIZ2 forest loops and the focused
HCZ1 and spring checks pass.

### 2026-12-03 — Solo Tails records the SS5 loss correctly

The solo-Tails campaign's SS5 enters at BK2 49375 with four Chaos
Emeralds and returns at BK2 52742 with four. Its last recorded
special-stage row has ten blue spheres left and clear routine zero.
`sub_972E` enters the results screen on red-sphere contact
(sonic3k.asm:12124-12164). The clear path checks contact with the
emerald in `loc_9C80`, increments the selected Chaos or Super bank in
`loc_9CCE`, and enters results in `loc_9CE6`
(sonic3k.asm:12665-12703). The recorded fifth Chaos Emerald comes
in SS6, whose return is at BK2 73906.

The live run awarded and kept emerald IDs 0–3 through SS1–SS4 and
kept all four through the SS5 loss. The return assertion's previous
expected 5 came from adding one to the recorded entry count.
Headless and visual replays now check the recorded Chaos progression
against the terminal stage outcome. The recorded no-award return
keeps four, and a Super Emerald clear keeps the full Chaos count.

The campaign passes the SS5 return and reaches Gumball segment 12,
where f283 first differs at X speed ($002A/$0003). Production loses
source ownership at BK2 54684 before SS6. The newly reached Gumball
report has 491 errors before that stop. The six completed campaign
segment reports from before SS5 and the ten common gap entries
match the previous run.

Java 25 `python3 tools/testing/maven_queue.py -Dmse=off -Ptrace-replay-r7,trace-segments "-Dtest=<13 exact class and method selectors>" test -B`
on `e997b15dba` with this change and the authored prerequisite patches
from `31ee7a05da`, `d73399a3fc`, `ae7f56a1a6` and `9af6652db0`
passed 79 of 82 checks with zero skips. The three nonpassing campaign
identities are the same as before. Mega and Knuckles retain their
prior errors, and solo Tails reaches Gumball. The 32 common replay
reports are byte-identical, and the Tails gap report adds two entries
after the unchanged prefix. The comparator, visual return, AIZ and
Pachinko controls pass.

### 2026-12-03 — Marble Garden trigger platform Push release

At BK2 109179 (Knuckles f1938), platform slot 9 moves from Y `$0632`
to `$0634` before its `SolidObjectFull` call
(`loc_346BE`, sonic3k.asm:71061-71071). Knuckles is one pixel outside the
platform's padded width, so `SolidObject_cont` (sonic3k.asm:41439-41446)
branches with `D0=$FFFF` to `loc_1E0A2` (sonic3k.asm:41557-41577).
The miss uses the same slot's Push bit, writes the Walk/previous Run
word `$0001`, and clears both Push bits. Knuckles' coordinates and
speeds stay the same.

The [MGZ1 platform matrix](../architecture/validation/levels/s3k-mgz-act1.md#trigger-platform-push-release)
records the focused two-update witness. The paired Java 25 run uses parent
`4ec7fa4cb4` and the same 33 replay and component selectors as the
[Tunnelbot activation check](#2026-12-03--marble-garden-tunnelbot-trigger-before-platform-contact).
The Maven profile and flags are unchanged.

| Replay | Parent frontier | Candidate frontier | Strict groups | Compared keys / planned rows |
| --- | --- | --- | --- | --- |
| `TestS3kKnucklesSuperMgzSegmentTraceReplay` | f1938 status byte `$01/$21` | f6602 mapping frame `$1F/$9C` | 3 → 1 | 8,832 / 8,833 |

The candidate clears 41 frame-and-field mismatches and adds zero.
The other 32 replay reports are byte-identical. The run passes 372 of 393
cases, including all keep-green checks and the new focused witness.
The same 21 strict replay assertions remain, with zero execution errors
or skips.

### 2026-12-03 — Marble Garden dash trigger before the slow platform

In the original Mega movie at BK2 input 90185 (f5944), the dash trigger
in slot 5 writes `$01` in `loc_25E4A` (sonic3k.asm:51571-51589).
The platform in slot 18 reads it in `loc_3466E` and moves from Y
`$0278` to `$0277` before its solid call (sonic3k.asm:71034-71071).
Java had the same slot order and live byte but deferred the platform's
first step by one pass because it moved at one pixel per frame.

At BK2 90247 (f6006), the native platform reaches Y `$0239` with
vertical overlap `$0005` in `loc_1E034`. The side branch clears X and
ground speed in `loc_1E056`, then moves Knuckles from X `$0FB6` to
`$0FB5` in `loc_1E06E` (sonic3k.asm:41507-41537). The late Java
platform reached Y `$023A`, below the side-contact overlap threshold.
The slow and fast platforms now consume a matching live dash trigger's
visible byte on the same pass, before solid contact.

The [MGZ1 matrix](../architecture/validation/levels/s3k-mgz-act1.md#dash-trigger-and-slow-platform-contact)
records the new focused witness. The Java 25 Maven pair starts at
`dc6c39a4d3` with L10's published `f3c58392e7` source and focused
witness composed in both arms. It uses the
[same selectors](#2026-12-03--marble-garden-tunnelbot-trigger-before-platform-contact),
adding `TestPlayableSpriteMovement#tailsPublishesWalkOnThePassSlopeRepelArmsMoveLock`,
via `python3 tools/testing/maven_queue.py -Dmse=off -Ptrace-replay-r7,trace-segments`
with `-Dopenggf.headless.gl=surfaceless-egl` and `test -B`.

| Replay | Parent frontier | Candidate frontier | Strict groups | Compared keys / planned rows |
| --- | --- | --- | --- | --- |
| `TestS3kMegaMgzSegmentTraceReplay` | f6006 X `$0FB5/$0FB6` | f8593 `queue.s3k_kos_direct.busy` `false/true` | 42 → 12 | 8,572 / 8,721 |

The candidate clears 1,103 frame-and-field mismatches and adds zero.
The other 32 reports are byte-identical. Knuckles Super MGZ stays green.
Separate paired JVM controls `TestS3kMgzTraceReplay` and
`TestS3kMgzZoneSliceTraceReplay` remain green with byte-identical reports.
The lane's Sonic+Tails MGZ report retains f29755. L2's published
`91c695b9a7` closes that frontier in the bundle composition.

The ordinary run passes 375 of 395 cases, including all
keep-green checks and the new focused witness. The same 20
strict replay assertions remain, with zero execution errors or skips.

### 2026-12-03 — Falling signpost terrain rebound in Hydrocity

Knuckles Super HCZ4 matches the signpost's coordinates, fractions, and
incoming velocity at BK2 input 66548 (f2085). The native signpost in slot
15 has moved to `$36BF.D000,$067E.8800`. Its left terrain probe returns
`D1=$FFFF` and `loc_83AFE` reverses X velocity from `$FE50` to
`$01B0`. At BK2 input 66675 (f2212) its right probe returns `$FFFE`
and reverses `$0170` to `$FE90`. These are velocity writes after
movement, following `EndSign_CheckWall` (sonic3k.asm:176507-176533).
The native branch retains the position and its fraction.

The premature Java landing at f2104 led to a results pose at f2176.
Both directional probes now run after falling movement, with the native
camera-edge test first. The original sign lands at f2233 through
`loc_838AA` (sonic3k.asm:176282-176285).

The [HCZ1 matrix](../architecture/validation/levels/s3k-hcz1-sonic.md#falling-signpost-terrain-rebound)
records the focused witness. Java 25 compared the source on
`170e3102bd` with L10's `f3c58392e7` composed in both arms. The
ordinary gate uses the
[same selectors](#2026-12-03--marble-garden-dash-trigger-before-the-slow-platform)
with `TestS3kSignpostInstance`, `TestS3kSignpostStubGraphRewind`,
`TestS3kBossDefeatSignpostFlow`, `TestS3kSignpostNativeControlSst`, and
`TestTasS3kSignpostRng`. The Maven wrapper uses `-Dmse=off`,
`-Ptrace-replay-r7,trace-segments`, and `test -B`.

| Replay | Parent frontier | Candidate frontier | Strict groups | Compared keys / planned rows |
| --- | --- | --- | --- | --- |
| `TestS3kKnucklesSuperHcz4SegmentTraceReplay` | f2176 X speed `$044C/$0000` | f3505 X speed `$0000/-$0103` | 529 → 510 | 11,055 / 11,056 |

The candidate clears 11,563 frame-and-field mismatches and adds 512 on
277 already divergent rows, starting at the new frontier. There are
zero newly divergent rows. The other 32 ordinary replay reports are byte-identical.
Separate paired JVM checks retain byte-identical reports for Sonic+Tails
HCZ2 and the MHZ zone slice.

The ordinary selection passes 407 of 427 cases, including the
focused signpost tests and four S3K keep-green classes. 20 inherited
strict replay assertions remain, with zero execution errors or skips.

### 2026-12-03 — MHZ cap phase and arena helper contact

`MHZ1_BackgroundEvent` (sonic3k.asm:112320-112336) clears the animation
counters through `Clear_Switches` (sonic3k.asm:104330-104338). The ordinary
tile pass advances the mushroom cap counter from `$00` to `$02`. The
engine started the pass at the fresh-load seed `$02`, leading the first
rider-height difference at f19873 by one animation tick.

`loc_555D2` (sonic3k.asm:113293-113306) writes arena helper X in the
screen-event pass. The next player scan sees the updated spike edge
before the spike dispatches. This restores Tails' misses at f25171 and
f25811 and the hit at f25172.

Against `f3c58392e7` with the same `d001ceef59` clock prerequisite on
both sides, ZoneSlice advances from f19873 Sonic Y to f24522 direct
Kosinski queue busy. It compares the same 28,004 of 28,156 rows and
reduces 377 mismatch groups to 159. There are 7,664 removed pairs and
zero newly divergent rows. The corrected spike contact shifts the
ship-escape sequence, changing 15 field/row pairs on 14 rows that
already diverged. MHZ5 and MHZ9 stay green. The parked MHZ6 titleless
load report is identical and serves as an Act 2 handoff control.

### 2026-12-03 — MHZ ordinary level-loop module step

In ZoneSlice, `VInt_0_Main` (sonic3k.asm:588-604) interrupts
`loc_5502C` (sonic3k.asm:112744-112748) after the object pass and before
the module step. The resumed `LevelLoop` (sonic3k.asm:7916-7943) submits
child `$16A926` at held f24523 through `Process_Kos_Module_Queue`
(sonic3k.asm:2758-2774). MHZ9 observes the same pre-step order at f3932
with the interrupt inside `loc_1AB04` (sonic3k.asm:36024-36034). The AIZ
control takes the interrupt after it has already queued its continuation.

The dedicated V5 phase record preserves both native orders. The two
captures add three observations and preserve all 139 original readiness
edges. ZoneSlice moves from f24522 direct Kosinski busy to f27720 Sonic
X speed. Mismatch groups fall from 159 to 156, with three removed field
differences and zero additions across the same 28,004 compared rows.
AIZ, MHZ5, MHZ9, and the eight stock S1/S2 reports match their parents.

The exact Java 25 gate used the same `d001ceef59` clock prerequisite
as the parent. It passed 287 of 288 checks. The only assertion is the
remaining ZoneSlice frontier. The timing guard exercises both the
missing observation and AIZ's post-step return.

### 2026-12-03 — MHZ post-ship capsule jump

On ZoneSlice f27719 (completed movie row 237476), the capsule contact
sets Sonic's pushing bit before the boss dispatch. `loc_763B2`
(sonic3k.asm:157290-157294) calls `loc_86334` (sonic3k.asm:181382-181397),
which reloads its timer from $FFBD to $001F and writes $4848 into the
locked logical pad. Sonic consumes that press on f27720. The boss uses
the existing controller-copy lock to retain held A between passes and
ends the walkoff by clearing the word at $4778.

The Java 25 queued `-Dmse=off -Ptrace-segments` gate on parent
`6394b80bfd` and the same `d001ceef59` clock prerequisite passes all
404 selected checks. ZoneSlice advances from f27720 Sonic X speed to
green, removing 5,519 field differences in 156 groups. No rows newly
diverge. Both arms visit all 28,156 rows and compare the same 27,989
gameplay rows. The parent's fifteen extra report entries are
unmatched completion errors on VBlank-only rows of the Flying
Battery load. The correct exit at f27991 reaches those completions
with their production work prepared. AIZ, MHZ5, and MHZ9 stay green
with byte-identical reports.

### 2026-12-03 — Knuckles enters Mushroom Hill falling

At completed movie row 229223, `loc_693E` (sonic3k.asm:8255-8261)
writes animation $1B and the airborne bit before the initial sprite
dispatch. `Knuckles_Init` (sonic3k.asm:30389-30425) sets routine $02
with Y velocity zero. `Knux_Stand_Freespace` (sonic3k.asm:30698-30712)
applies gravity on f0. The native fall lands at f83. Fresh Knuckles
entry now publishes the same animation and airborne status to Player 1.

On `304532d0b8` with the `d001ceef59` clock prerequisite, the
Knuckles Super Emeralds MHZ replay advances from f0 Y speed to the
inherited f544 Hidden Palace routine mismatch. Mismatch groups fall
from 25 to 14. The correction removes 492 field differences and
introduces zero newly divergent rows. Both arms retain 533 comparison
rows and reach the complete 605-input gate. The queued Java 25
`-Dmse=off -Ptrace-replay-r7` check passes 265 of 268 cases. The
three assertions are the retained Knuckles MHZ and HCZ transitions and
the solo Tails MHZ transition. ZoneSlice, Sonic/Tails MHZ5 and MHZ9
remain green. All five control report payloads match their parents.
### 2026-12-03 — Decoded layout owns vertical wrap

`loc_6310` (sonic3k.asm:7788-7797) runs `Get_LevelSizeStart` before
terrain decode and calls `j_LevelSetup` afterwards. `Get_LevelSizeStart`
(sonic3k.asm:38108-38147) sets the initial bounds and resets the wrap values.
IceCap's `loc_53648` (sonic3k.asm:110114-110119) installs `$07FF` during
ScreenInit. Sonic's `loc_10C26` (sonic3k.asm:22024-22028) uses that mask when
the minimum camera Y is `-$100`.

The resumable loader had taken the camera wrap range from the 32-row
placeholder. It now reapplies the existing rule from the decoded foreground
in `LEVEL_SETUP`, before player and object assembly. Camera bounds and position
retain their normal owners. The bounded continuous witness at IceCap f224
(BK2 168739) moves from Sonic `($0535,$0800)` to the native `($052D,$0000)`.

Matched Java 25 Maven runs used `tools/testing/maven_queue.py -Dmse=off
-Ptrace-replay,trace-segments` on `9af6652db0` with and without the
production change. The fresh-load witness fails at `$0FFF` on the parent and
passes at `$07FF` with the fix. The IceCap zone slice stays green at
25,226 of 25,393 rows. The IceCap segment keeps its f11259 camera Y mismatch
(`$030E` versus `$030A`, 175 error groups) at the same 17,935 of 18,043 rows.
Both full comparison gates and all ten replay reports are byte-identical.
The candidate passes 85 of 86 cases, including all S3K keep-greens, the eight
stock S1 and S2 traces, the Labyrinth wrap checks, and the local Sonic CD terrain
checks. The inherited IceCap assertion is the sole failure. Zero execution
errors or skips.

### 2026-12-03 - Solo Tails HPZ22 destination initialization

The complete standalone HPZ22 leaf reaches its 12,956-row all-field gate
with zero divergences on the published L7 results, L6 player assembly and
L3 camera and flight composition. The previous first mismatch was f8750
Tails Y, $0AF0 expected and $0AEC observed. The cartridge completes the
initial object pass at f8749 and enters LevelLoop immediately after that
row. The BizHawk 2.11 companion records 52 literal phase events from the
original power-on recording and stops during the retained Gumball
initial-object phase at BK2 417880.

Both arms run the same gameplay comparisons. The report goes from 12,729
to 12,717 retained comparison rows because the original had unmatched queue
completions on f12872–f12879, f12942, f12946, f12949 and f12950. Each is a
VBlank-only title or load row. The pending-submission error was on f12950
as well. The replay still drives those rows and services the matched
production jobs. See the [hardware timing contract](../architecture/designs/2026-07-27-cross-game-hardware-timing-trace-contract.md#standalone-leaf-ending-during-a-destination-load).

### 2026-12-03 - Mega AIZ5 fresh Hydrocity display clear

The original continuous Mega run closed the source gameplay loop at BK2
27538. The recorded fade ends at BK2 27560 with the destination display
phase held. The accepted standalone-closure runtime reaches that hold at
the native clock $6B70, then stops on an unconsumed display release before
BK2 27562. The continuous `LEVEL` driver also calls the existing
display-clear continuation before the first title wait. It publishes the
native release at BK2 27561 and reaches the first ordinary Hydrocity
row at BK2 27683 with level clock $0001 and V-int clock $6BE9.

The paired replay completes all AIZ5 comparisons with zero divergences
and reaches the first 24 HCZ1 rows. The eight preceding segment reports
are byte-identical. The focused fresh-level witness fails before the
dispatch change and passes with it, including the zero-routine tick and
first title archive submission order.

### 2026-12-04 - Sonic and Tails titleless sanctuary joins the continuous run

The joined Level and SpecialStage timing inputs let the original campaign
run its own terrain and initial object work when `loc_62B6` bypasses the
title. The first sanctuary begins ordinary gameplay at BK2 227779. The
second's initial presentation finishes at BK2 239720 and gameplay starts
on BK2 239721. The existing recorder treated the loading-bit clear as a
queue reset and assigned new identities to the two pending sanctuary art
jobs. The corrected native observer retains each original submission
across `loc_64DC` (sonic3k.asm:7906-7915). The second visit consumes both
original jobs on local rows 1 and 4 and compares all 139 rows without
divergence.

The first Gumball visit still seeds the machine with `$0002D56C` and
matches the frame 311 rings and frame 323 Tails velocity. IceCap resumes
ordinary play on BK2 187298. The next second Gumball comparison differs
at local frame 233, with 116 rings in the native recording and 106 in
production. Both players still match position and velocity, while V-int
counts differ by four. The engine reaches the next load's display-clear
phase at BK2 263283 and the native phase starts at BK2 263330. The
blocker precedes both MHZ6 at BK2 263465 and Hidden Palace proper at BK2
448920.

The BizHawk 2.11 recapture retained all 63 segment boundaries and identical
physics and auxiliary rows. Its 2,066 ordinary phase observations and 245
readiness edges cover all 539,492 input rows. The module FIFO correction
changed 497 recorded ordinals while retaining each recorded completion's
row, service boundary, kind and fingerprint.

The focused Java 25 Maven run against the packed native fixtures passed
429 of 434 cases, with zero skips or execution errors. The remaining cases
are the full campaign at the second Gumball return and four unchanged
standalone assertions. Prefix, reference closure, the S3K keep-greens,
stock S1/S2 controls and local Sonic CD cases passed. The deep run used
the published L11 Launch Base and L3 movement prerequisites.

### 2026-12-03 S3K IceCap in-level title HUD reset

Matched parent `7bbea91445` and the IceCap title routing fix.
`loc_2DD06` (sonic3k.asm:62753-62765) replaces the results
object's routine and updates Apparent_act. In the original movie,
slot 4 ($FFB128) becomes the title at f12930 (one-based input 181,446)
while rings remain $00A9. The same slot writes Timer and Ring_count
at f12969 (input 181,485), through `loc_2D810`
(sonic3k.asm:62267-62281). The writes follow the child-movement poll
at `Obj_TitleCardWait` (sonic3k.asm:62260-62265).

IceCap now uses the existing retained-results title request at that
gate. The initial request variant cleared the ring span but restarted
the title hold and moved camera release. The retained-results request
preserves the running hold. Matched replays remove exactly the 39
ring differences at f12930–f12968. The next first error is f15412
`x` ($23AE/$23B5), and groups decrease from 652 to 651. There are no
added differences. The full segment still compares 17,947 of 18,043
planned rows, with identical field and auxiliary coverage.

```sh
scratch=$(mktemp -d "${OPENGGF_TRACE_SCRATCH:?set a disk-backed scratch directory}/task-XXXXXXXX")
python3 tools/testing/maven_queue.py -Dmse=off -Ptrace-segments \
  "-Dtest=TestS3kSonicTailsFbzSegmentTraceReplay,TestS3kSonicTailsLbzSegmentTraceReplay,TestS3kLbzZoneSliceTraceReplay,TestS3kSonicTailsAizSegmentTraceReplay,TestS3kSonicTailsAiz2SegmentTraceReplay,TestS3kSonicTailsAiz3SegmentTraceReplay,TestS3kSonicTailsAiz4SegmentTraceReplay,TestS3kSonicTailsAiz5SegmentTraceReplay,TestS3kSonicTailsHczSegmentTraceReplay,TestS3kSonicTailsHcz2SegmentTraceReplay,TestS3kSonicTailsHcz3SegmentTraceReplay,TestS3kSonicTailsHcz4SegmentTraceReplay,TestFbzFinalEggCapsule,TestFbzBossGraphRewind,TestS3kAiz1SkipHeadless,TestSonic3kLevelLoading,TestSonic3kBootstrapResolver,TestSonic3kDecodingUtils,TestFbzPlaneTransition,TestFbzToSandopolisTransition,TestS3kSonicTailsIczSegmentTraceReplay,TestS3kIczZoneSliceTraceReplay,TestS3kResultsScreenObjectInstance,TestS3kHeadlessInLevelTitleCardProgression,TestS3kIczAct1TransitionHeadless,TestSonic1ResultsNativeWaitBoundary,TestActTransitionHeadless,TestTitleCardManagerNativeExitTiming" \
  -Dtrace.print.summary=true -Dopenggf.surefire.reports=target/surefire-l11-round14 \
  -Dopenggf.trace.reports=target/trace-l11-round14 "-Dopenggf.test.tmpdir=$scratch" test -B
```

The queued Java 25 run confirmed the matched result. Of 188 tests,
182 passed, five had unchanged replay assertions, and the ICZ
segment failed at its later frontier. No test had an execution
error or skip. All 11 Sonic 1 results controls, 26 Sonic 2 title
and act-transition controls, 61 required S3K cases and the focused
ICZ checks passed. The other 13 reports were byte-identical,
including the green ICZ and LBZ slices and the green FBZ segment.

### 2026-12-03 S3K Launch Base miniboss hit dispatch

Matched parent `9e5d2c5001`. On the first nonfatal hit, the cartridge
still executes the tracking movement at `loc_724E2`
(sonic3k.asm:151524-151569) before `loc_7285A`
(sonic3k.asm:151879-151891) installs the rising flash routine.
At f11308 this moves the body from ($3EC0,$0160) to
($3EC1,$015F). The parent replay moved it instead to
($3EC0,$015E) because the attack callback changed the routine.
The local fix preserves the tracking step and starts the flash
in the dispatch tail.

At f11483 (one-based movie input 205,184), the native P1 movement
writes -$0358. The native touch top and body hitbox bottom
both reach $01B5. `Touch_Enemy` (sonic3k.asm:20945-20958)
negates the speed to $0358 for contact with slot 28 ($FFB818).
The parent engine body was one pixel too high at the point of
contact. The focused test fails on the parent and passes with
the fix.

The first qualification exposed an earlier hurt in the green zone
slice. In the original slice movie, the outer arm in slot 35 has
position ($3EBC,$018B) before f21228's touch scan, then
($3EBE,$0189) before f21229. Tails reaches ($3EBD,$0197) on the
second scan. `Touch_Width` and `Touch_Height`
(sonic3k.asm:20710-20740) use the child slot's coordinates. The
second scan reaches `HurtCharacter` (sonic3k.asm:21126-21143) with
slot 35 and produces X speed -$0200. The first candidate's old
one-pixel Y offset triggered that contact a frame early. Exposing
raw panel Y alone moved the hit to the right frame and still
produced +$0200. Reading the live P1 `x_pos` word at `loc_72502`
(sonic3k.asm:151539-151543) also restores the arm's X alignment.
The paired replay with both changes restores the byte-identical
green slice and preserves the standalone advance.

The segment advances from f11483 `y_speed` to f14568 `tails_x`
($1330/$1335). Error groups rise from 2,864 to 3,381. The run
removes 147,978 field/row differences and adds 45,598, all on rows
that previously diverged. Both arms compare 32,581 of 32,740 planned
rows. The only removed report field is the pending-submission
diagnostic at the closing row, whose other completion comparison
still runs.

```sh
scratch=$(mktemp -d "${OPENGGF_TRACE_SCRATCH:?set a disk-backed scratch directory}/task-XXXXXXXX")
python3 tools/testing/maven_queue.py -Dmse=off -Ptrace-segments \
  "-Dtest=TestS3kSonicTailsFbzSegmentTraceReplay,TestS3kSonicTailsLbzSegmentTraceReplay,TestS3kLbzZoneSliceTraceReplay,TestS3kSonicTailsAizSegmentTraceReplay,TestS3kSonicTailsAiz2SegmentTraceReplay,TestS3kSonicTailsAiz3SegmentTraceReplay,TestS3kSonicTailsAiz4SegmentTraceReplay,TestS3kSonicTailsAiz5SegmentTraceReplay,TestS3kSonicTailsHczSegmentTraceReplay,TestS3kSonicTailsHcz2SegmentTraceReplay,TestS3kSonicTailsHcz3SegmentTraceReplay,TestS3kSonicTailsHcz4SegmentTraceReplay,TestFbzFinalEggCapsule,TestFbzBossGraphRewind,TestS3kAiz1SkipHeadless,TestSonic3kLevelLoading,TestSonic3kBootstrapResolver,TestSonic3kDecodingUtils,TestFbzPlaneTransition,TestFbzToSandopolisTransition,TestS3kLbz1MinibossAndTransitionHeadless,TestS3kLbz1KnucklesSequenceHeadless,TestS3kLbzMinibossGraphRewind,TestLbz1RobotnikKosOwnerRewind,TestS3kSonicTailsIczSegmentTraceReplay,TestS3kIczZoneSliceTraceReplay" \
  -Dtrace.print.summary=true -Dopenggf.surefire.reports=target/surefire-l11-round15-final \
  -Dopenggf.trace.reports=target/trace-l11-round15-final "-Dopenggf.test.tmpdir=$scratch" test -B
```

The revised Java 25 run confirmed the standalone delta and all 13
other reports matched the parent byte for byte. All 61 S3K keep-green
cases, the focused Sonic and Tails miniboss checks, and the miniboss
rewind tests passed. Of 193 tests, 185 passed, with zero execution
errors or skips. Six failures were strict replay assertions. The
Knuckles camera assertion reproduced on the parent. The old Knuckles
deadband test supplied a pre-movement position directly, so its fixture
now supplies the live position available at the boss dispatch.
The revised test fails on the parent and passes with the fix. A separate
run of all 30 Knuckles cases with the revised test passes 29, leaving
only the inherited camera assertion.

### 2026-12-03 — S3K IceCap sinking platform rebound and fast scroll

The Sonic+Tails segment's f16275 `tails_y` divergence reproduces on
`6f9e87edf6` with L2's `dc9228eb46` wall-attachment change. Both
counterfactuals use the exact L2 runtime classes in isolated scratch output.
A BizHawk 2.11 cartridge watch from power-on on the original complete movie
(BK2 SHA-256 `ad40fb0b0a74fa12b08ab71b2e48a7455b388d14f43f4cded502ac4a15d1b3c0`)
sees Tails' final Y of $0AD9.AA00 at that input (one-based BK2 184791).
Slot 6 runs `loc_8A1AE` (sonic3k.asm:187720-187725), calling
`MoveSprite2` (sonic3k.asm:36093-36102) to subtract $0.2000 from its Y
of $0B00.4000. The engine previously borrowed a pixel from $0B00.0000,
bringing the platform inside `loc_1DFD6`'s Y gate
(sonic3k.asm:41467-41481). `loc_1E154` and `loc_1E17E`
(sonic3k.asm:41651-41677) apply the integer top correction before
testing Tails' upward speed. The cartridge misses the gate and makes
no subsequent write to Tails' Y on that input.

`loc_8A1C6` (sonic3k.asm:187729-187732) preserves the Y fraction and
velocity on return from the previous rebound. The next sink increments the
integer word and clears velocity on release at `loc_8A192` and
`loc_8A1A2` (sonic3k.asm:187706-187717). The focused witness catches the
first $20 rebound step of the second ride borrowing a pixel on the parent.

Preserving the velocity also activates the slot's camera request when P1
lands at f16230. The first candidate removed 15,937 mismatched field/row
pairs and left the zone slice byte-identical, but introduced six new camera
Y mismatches starting at f16230. `sub_8A3C4`
(sonic3k.asm:187958-187971) clears the flag in every path-follow platform
dispatch before testing the object's speeds and P1 standing bit.
The cartridge watch at one-based BK2 input 184746 records slot 6 writing
$00 then $FF to $FFEE39, with its retained Y velocity $FDA0 and Sonic
standing. Stationary slot 15 writes $00 afterward. `loc_1C172`
(sonic3k.asm:38523-38540) then selects the six-pixel grounded camera step
from $0A2D to $0A33.

The rebound, P1-only request, and later-slot clear regressions fail on
the parent and pass with the fix. On the L2 composition the full segment
goes from 169 groups to green across the same 17,935 compared rows of
18,043 planned. The candidate removes 15,937 field/row mismatches with
zero additions and the same recorded fields. The ICZ zone slice stays
green with a byte-identical report across 25,226 compared rows of
25,393 planned.

The ordinary lane qualification uses its own class output and leaves the
L2 dependency in the composed measurement above.

```sh
scratch=$(mktemp -d "${OPENGGF_TRACE_SCRATCH:?set a disk-backed scratch directory}/task-XXXXXXXX")
python3 tools/testing/maven_queue.py -Dmse=off -Ptrace-segments \
  "-Dtest=TestS3kSonicTailsFbzSegmentTraceReplay,TestS3kSonicTailsLbzSegmentTraceReplay,TestS3kLbzZoneSliceTraceReplay,TestS3kSonicTailsAizSegmentTraceReplay,TestS3kSonicTailsAiz2SegmentTraceReplay,TestS3kSonicTailsAiz3SegmentTraceReplay,TestS3kSonicTailsAiz4SegmentTraceReplay,TestS3kSonicTailsAiz5SegmentTraceReplay,TestS3kSonicTailsHczSegmentTraceReplay,TestS3kSonicTailsHcz2SegmentTraceReplay,TestS3kSonicTailsHcz3SegmentTraceReplay,TestS3kSonicTailsHcz4SegmentTraceReplay,TestFbzFinalEggCapsule,TestFbzBossGraphRewind,TestS3kAiz1SkipHeadless,TestSonic3kLevelLoading,TestSonic3kBootstrapResolver,TestSonic3kDecodingUtils,TestFbzPlaneTransition,TestFbzToSandopolisTransition,TestS3kLbz1MinibossAndTransitionHeadless,TestS3kSonicTailsIczSegmentTraceReplay,TestS3kIczZoneSliceTraceReplay,TestS3kIczPathFollowPlatformObject,TestS3kIcz1PathFollowPlatformHeadless,TestS3kIczPlatformHazardRewind,TestCamera,TestModApiSignatureSurface" \
  -Dtrace.print.summary=true -Dopenggf.surefire.reports=target/surefire-l11-round16 \
  -Dopenggf.trace.reports=target/trace-l11-round16 "-Dopenggf.test.tmpdir=$scratch" test -B
```

The Java 25 lane run produced 14 reports byte-identical to the parent.
Without the L2 wall-attachment change, the ICZ segment still first
diverges at f15412 with 651 groups. All 61 S3K keep-green cases, the
platform object and rewind cases, the camera controls, and the Mod API
signature check pass. Of 210 cases, 204 pass with zero execution errors
or skips. Maven exits 1 for the same six strict replay assertions on
the four AIZ segments, standalone ICZ, and standalone LBZ.

### 2026-12-03 — S3K Launch Base spin launcher offscreen contact

On `cbc7aedfcf`, the Sonic+Tails segment first diverges at f14568.
In the original BK2 (SHA-256
`ad40fb0b0a74fa12b08ab71b2e48a7455b388d14f43f4cded502ac4a15d1b3c0`),
BizHawk 2.11/GPGX reaches one-based input 208269 with slot 11 at
($1320,$05A0), code pointer `loc_28DE4` and render flags $04.
Tails likewise has render flags $04 and integrates to
($1335.EE00,$05A7.4F00). The slot reaches the P2
`loc_28E28` call (sonic3k.asm:56549-56556).

`sub_1DD24` (sonic3k.asm:41157-41169) takes the sloped fresh-contact
path `loc_1DECE` (sonic3k.asm:41360-41394). The bottom response at
`loc_1E104` (sonic3k.asm:41613-41627) first moves Tails to
$05AF.4F00 and returns $FFFE in d4. Then `sub_28E76`
(sonic3k.asm:56583-56604) writes ($1330.EE00,$05A0.4F00), Y speed
-$0A00, ground speed $0800, and P2 cooldown $10. The prior engine
applied its general offscreen-object guard before the sloped call.
The launcher now declares that this callback runs with the render bit
clear. It still uses its original slope, contact and launch rules.

The focused regression fails on the parent at the five-pixel X correction
and passes with the change. The full standalone replay advances from
f14568 `tails_x` ($1330/$1335) to f14827 `player_mapping_frame`
($35/$36). Error groups fall from 3,381 to 3,131 across the same 32,581
compared rows of 32,740 planned. The candidate removes 7,635 field/row
mismatches and adds 287, all on rows that already diverged. The recorded
fields are identical. The LBZ zone slice remains green and byte-identical
across 46,057 compared rows of 46,244 planned.

The ordinary lane check uses the same source with separate Maven outputs.

```sh
scratch=$(mktemp -d "${OPENGGF_TRACE_SCRATCH:?set a disk-backed scratch directory}/task-XXXXXXXX")
python3 tools/testing/maven_queue.py -Dmse=off -Ptrace-segments \
  "-Dtest=TestS3kSonicTailsFbzSegmentTraceReplay,TestS3kSonicTailsLbzSegmentTraceReplay,TestS3kLbzZoneSliceTraceReplay,TestS3kSonicTailsAizSegmentTraceReplay,TestS3kSonicTailsAiz2SegmentTraceReplay,TestS3kSonicTailsAiz3SegmentTraceReplay,TestS3kSonicTailsAiz4SegmentTraceReplay,TestS3kSonicTailsAiz5SegmentTraceReplay,TestS3kSonicTailsHczSegmentTraceReplay,TestS3kSonicTailsHcz2SegmentTraceReplay,TestS3kSonicTailsHcz3SegmentTraceReplay,TestS3kSonicTailsHcz4SegmentTraceReplay,TestFbzFinalEggCapsule,TestFbzBossGraphRewind,TestS3kAiz1SkipHeadless,TestSonic3kLevelLoading,TestSonic3kBootstrapResolver,TestSonic3kDecodingUtils,TestFbzPlaneTransition,TestFbzToSandopolisTransition,TestS3kLbz1MinibossAndTransitionHeadless,TestS3kSonicTailsIczSegmentTraceReplay,TestS3kIczZoneSliceTraceReplay,TestLbzSpinLauncherObjectInstance,TestSolidObjectManager#offscreenLbzSpinLauncherStillLaunchesCpuSidekick" \
  -Dtrace.print.summary=true -Dopenggf.surefire.reports=target/surefire-l11-round17 \
  -Dopenggf.trace.reports=target/trace-l11-round17 "-Dopenggf.test.tmpdir=$scratch" test -B
```

The Java 25 run reproduces the isolated LBZ result. All 13 sibling reports
are byte-identical to the parent, including the AIZ/HCZ controls and both
green zone slices. The 61 S3K keep-green cases and all 15 launcher and
solid-dispatch cases pass. Of 157 cases, 151 pass with zero execution
errors or skips. Maven exits 1 on the advanced standalone LBZ assertion
and five unchanged strict assertions in AIZ2–5 and standalone ICZ.

### 2026-12-03 — S3K Launch Base rolling drum jump and catch

The standalone Sonic+Tails replay on `17f5dba979` starts at f14827
`player_mapping_frame` ($35/$36). The original BK2 (SHA-256
`ad40fb0b0a74fa12b08ab71b2e48a7455b388d14f43f4cded502ac4a15d1b3c0`)
shows Sonic leaving slot 5's drum on one-based input 208527. On the
next input, `Player_JumpLeftFlip` (sonic3k.asm:24049-24058) reads
signed flip type $80 and advances the angle from $25 to $29 at speed
$04 despite negative ground velocity $F3BE. `Anim_Tumble` and
`loc_1280A` (sonic3k.asm:24968-24998) publish $35.
L3's `0b82ecbc0f` already implements this branch. Its exact movement
blob was composed in separate local class output. It removes 44
mapping mismatches with zero additions and advances the first
divergence to f14870 Y ($03EE/$03E9).

At f14870 (input 208571), player movement writes $03EE.4000 and
slot 13's drum calls `RideObject_SetRide` (sonic3k.asm:42067-42088).
`Player_TouchFloor` (sonic3k.asm:24375-24403) reads live and default
Y radii of $13. Its word write at PC $121D8 leaves $03EE.4000
intact while clearing the rolling state. The engine had always
subtracted the five-pixel change from rolling to standing dimensions.
The drum now applies the live radius delta to the previous centre.

The focused standing-radius case fails on the parent. Both the
standing-radius and ordinary rolling-radius cases pass with the fix.
With the L3 blob still composed, the independent drum change moves
the replay from f14870 to f16010 `y_speed` ($0038/$0000), removing
one field/row mismatch with zero additions. The three reports have
3,131, 3,130, and 3,129 groups over the same 32,581 compared rows of
32,740 planned with identical recorded fields. The green LBZ slice
is byte-identical in all three runs across 46,057 compared rows of
46,244 planned.

The ordinary lane check uses the independent drum change and its own
Maven output. The published L3 dependency remains in the local
composition above.

```sh
scratch=$(mktemp -d "${OPENGGF_TRACE_SCRATCH:?set a disk-backed scratch directory}/task-XXXXXXXX")
python3 tools/testing/maven_queue.py -Dmse=off -Ptrace-segments \
  "-Dtest=TestS3kSonicTailsFbzSegmentTraceReplay,TestS3kSonicTailsLbzSegmentTraceReplay,TestS3kLbzZoneSliceTraceReplay,TestS3kSonicTailsAizSegmentTraceReplay,TestS3kSonicTailsAiz2SegmentTraceReplay,TestS3kSonicTailsAiz3SegmentTraceReplay,TestS3kSonicTailsAiz4SegmentTraceReplay,TestS3kSonicTailsAiz5SegmentTraceReplay,TestS3kSonicTailsHczSegmentTraceReplay,TestS3kSonicTailsHcz2SegmentTraceReplay,TestS3kSonicTailsHcz3SegmentTraceReplay,TestS3kSonicTailsHcz4SegmentTraceReplay,TestFbzFinalEggCapsule,TestFbzBossGraphRewind,TestS3kAiz1SkipHeadless,TestSonic3kLevelLoading,TestSonic3kBootstrapResolver,TestSonic3kDecodingUtils,TestFbzPlaneTransition,TestFbzToSandopolisTransition,TestS3kLbz1MinibossAndTransitionHeadless,TestS3kSonicTailsIczSegmentTraceReplay,TestS3kIczZoneSliceTraceReplay,TestLbzSpinLauncherObjectInstance,TestLbzRollingDrumInstance,TestLbzRollingDrumDeletion" \
  -Dtrace.print.summary=true -Dopenggf.surefire.reports=target/surefire-l11-round18 \
  -Dopenggf.trace.reports=target/trace-l11-round18 "-Dopenggf.test.tmpdir=$scratch" test -B
```

The Java 25 lane check removes exactly f14870 Y, with f14827 still
the first error on the lane by itself. All 13 sibling reports are
byte-identical. All 61 S3K keep-green cases and all 26 rolling-drum
and rewind cases pass. Of 182 cases, 176 pass with zero execution
errors or skips. Maven exits 1 on the standalone LBZ, ICZ and four
AIZ strict replay assertions.

### 2026-12-03 — S3K Sonic repeat transformation in Launch Base

On L11 parent `0fa753491a`, the isolated exact movement blob from L3
`0b82ecbc0f` (bundle 4 `be609d405a`) reproduces the f16010
`y_speed` frontier ($0038/$0000). The original BK2 and supported ROM
show Sonic's first fade-out underflowing to $FFFA at f11888 and
retaining $00FA after a high-byte clear. `SuperHyper_PalCycle_Revert`
(sonic3k.asm:4697-4722) performs this write in the shipped branch.
`Sonic_Transform` (sonic3k.asm:23521-23539) writes the new timer
and retains the cursor at f15994. `SuperHyper_PalCycle_FadeIn`
(sonic3k.asm:4665-4692) reaches $0100 at f16010 and releases P1 before
its movement writes Y speed $0038. The first active cycle wraps the
cursor to $24 at f16012.

Java cleared the whole cursor at reversion and started the next fade
from zero. It now retains the cursor, reads the original ROM colors
addressed by it, and carries the fade result into the first active
cycle. The focused witness fails on the parent at the fade-out cursor
assertion. It passes on the candidate for fresh and repeat control
release and for rewind through the repeat release.

With the same L3 composition, the standalone advances to f25143
`camera_y` ($05B7/$05B2), from 3,129 to 1,082 groups. It removes
272,405 field/row differences and adds 21,726, all on previously
divergent rows. Both runs compare all 32,562 gameplay rows over the
same 32,740-row full gate with identical recorded fields. The report
total decreases from 32,581 to 32,580 because f25144 is
`VBLANK_ONLY` and its KOS queue completion #489 no longer emits a
structural comparison entry. The green LBZ slice is byte-identical
across 46,057 compared rows of 46,244 planned.

The ordinary lane check uses its own Maven build, with L3 confined to
the local composition above.

```sh
scratch=$(mktemp -d "${OPENGGF_TRACE_SCRATCH:?set a disk-backed scratch directory}/task-XXXXXXXX")
python3 tools/testing/maven_queue.py -Dmse=off -Ptrace-segments \
  "-Dtest=TestS3kSonicTailsFbzSegmentTraceReplay,TestS3kSonicTailsLbzSegmentTraceReplay,TestS3kLbzZoneSliceTraceReplay,TestS3kSonicTailsAizSegmentTraceReplay,TestS3kSonicTailsAiz2SegmentTraceReplay,TestS3kSonicTailsAiz3SegmentTraceReplay,TestS3kSonicTailsAiz4SegmentTraceReplay,TestS3kSonicTailsAiz5SegmentTraceReplay,TestS3kSonicTailsHczSegmentTraceReplay,TestS3kSonicTailsHcz2SegmentTraceReplay,TestS3kSonicTailsHcz3SegmentTraceReplay,TestS3kSonicTailsHcz4SegmentTraceReplay,TestFbzFinalEggCapsule,TestFbzBossGraphRewind,TestS3kAiz1SkipHeadless,TestSonic3kLevelLoading,TestSonic3kBootstrapResolver,TestSonic3kDecodingUtils,TestFbzPlaneTransition,TestFbzToSandopolisTransition,TestS3kLbz1MinibossAndTransitionHeadless,TestS3kSonicTailsIczSegmentTraceReplay,TestS3kIczZoneSliceTraceReplay,TestLbzSpinLauncherObjectInstance,TestLbzRollingDrumInstance,TestLbzRollingDrumDeletion,TestSonic3kSuperStateRewind,TestSonic3kEndingSuperState,TestSonic3kSuperUnderwaterPaletteData,TestSonic3kSuperTransformationEligibility,TestSonic3kModSuperFormGate,TestSonic3kFormPresentation,TestS3kSuperPaletteOwnershipMigrationGuard" -Dtrace.print.summary=true \
  -Dopenggf.surefire.reports=target/surefire-l11-round19 \
  -Dopenggf.trace.reports=target/trace-l11-round19 \
  "-Dopenggf.test.tmpdir=$scratch" test -B
```

The Java 25 lane run finds the locked-on ROM and passes 243 of 249
cases, with six strict replay assertions, no execution errors and no
skips. The lane's LBZ standalone keeps its earlier f14827 mapping
assertion and improves from 3,130 to 1,083 groups with the same
field/row delta as the L3 composition. All 13 sibling reports are
byte-identical, including the green LBZ and ICZ slices, green FBZ, and
the AIZ/HCZ controls. All 61 required S3K cases and 67 powered-form,
palette and rewind cases pass. The five non-LBZ assertions match the
parent by test and message. Maven reports 4m26s of build and test
time after shared machine and Maven queue admission.

### 2026-12-03 — Launch Base launcher gate and runner dispatch

The isolated movement blob from L3 `0b82ecbc0f` (bundle 4
`be609d405a`) on L11 parent `b90b36dddd` reproduces the f25143
`camera_y` frontier ($05B7/$05B2). In the original BK2, the launcher
in slot 11 stores its arena destination at f25141. f25142 is
`VBLANK_ONLY`. On f25143 Tails moves to X $3888.B500 before the
launcher publishes the target Y $05A0 and min X $390E.
`loc_73906` (sonic3k.asm:153440-153456) prepares the gate, and
`loc_7395A` (sonic3k.asm:153459-153460) reaches `loc_85CF2` and
`loc_85D06` (sonic3k.asm:180603-180618) on the next dispatch.
`Do_ResizeEvents` (sonic3k.asm:38806-38835) then eases the live
maximum to $05B4 after camera Y reaches $05B7. At f25145 Tails reads
the updated left bound and clamps X to $391E.

Separating setup from the first gate update fixes these rows. The
gate-only variant exposes a later one-pass delay in the runner and
camera pan at f25348, and it reopens the green slice at f37599.
The original segment and slice show the runner reaching routine $02
in the same sweep that allocates it at X $3B70, then moving to $3B6E
on its next dispatch. `CreateChild1_Normal`
(sonic3k.asm:177015-177032) allocates after the boss, so
`sub_1AAFC` (sonic3k.asm:36024-36032) visits it in the same sweep.
`loc_73D8E` and `loc_73DB6` (sonic3k.asm:153864-153877) account for
one initialization dispatch and subsequent movement. The combined
variant corrects both offsets.

Both focused witnesses fail on the parent and pass with the combined
fix. The composed standalone advances to f25909 `tails_y`
($062A/$062B), from 1,082 to 157 groups. It removes 145,784
field/row differences and adds 902 on previously divergent rows.
The slice stays green and byte-identical at 46,057 compared rows of
46,244 planned. Both standalone arms reach the same full 32,740-row
gate and compare all 32,562 gameplay rows. The 18 report entries
removed are all `VBLANK_ONLY` unmatched hardware-completion diagnostics.

The ordinary lane check uses its own Maven build. The L3 blob was
used only in the isolated replay composition above.

```sh
scratch=$(mktemp -d "${OPENGGF_TRACE_SCRATCH:?set a disk-backed scratch directory}/task-XXXXXXXX")
python3 tools/testing/maven_queue.py -Dmse=off -Ptrace-segments \
  "-Dtest=TestS3kSonicTailsFbzSegmentTraceReplay,TestS3kSonicTailsLbzSegmentTraceReplay,TestS3kLbzZoneSliceTraceReplay,TestS3kSonicTailsAizSegmentTraceReplay,TestS3kSonicTailsAiz2SegmentTraceReplay,TestS3kSonicTailsAiz3SegmentTraceReplay,TestS3kSonicTailsAiz4SegmentTraceReplay,TestS3kSonicTailsAiz5SegmentTraceReplay,TestS3kSonicTailsHczSegmentTraceReplay,TestS3kSonicTailsHcz2SegmentTraceReplay,TestS3kSonicTailsHcz3SegmentTraceReplay,TestS3kSonicTailsHcz4SegmentTraceReplay,TestFbzFinalEggCapsule,TestFbzBossGraphRewind,TestS3kAiz1SkipHeadless,TestSonic3kLevelLoading,TestSonic3kBootstrapResolver,TestSonic3kDecodingUtils,TestFbzPlaneTransition,TestFbzToSandopolisTransition,TestS3kLbz1MinibossAndTransitionHeadless,TestS3kSonicTailsIczSegmentTraceReplay,TestS3kIczZoneSliceTraceReplay,TestLbzSpinLauncherObjectInstance,TestLbzRollingDrumInstance,TestLbzRollingDrumDeletion,TestSonic3kSuperStateRewind,TestSonic3kEndingSuperState,TestSonic3kSuperUnderwaterPaletteData,TestSonic3kSuperTransformationEligibility,TestSonic3kModSuperFormGate,TestSonic3kFormPresentation,TestS3kSuperPaletteOwnershipMigrationGuard,TestLbzEndBossInstance,TestLbzEndBossKosOwnerRewind,TestLbzEndBossLaunchRewind,TestS3kLbzEndBossChildLinksRewind,TestS3kSharedBossCameraGate,TestLbz2EndSequenceRegistry" -Dtrace.print.summary=true \
  -Dopenggf.surefire.reports=target/surefire-l11-round20 \
  -Dopenggf.trace.reports=target/trace-l11-round20 \
  "-Dopenggf.test.tmpdir=$scratch" test -B
```

The Java 25 lane run finds the supported locked-on ROM and passes
285 of 291 cases with zero execution errors or skips. All 61
required S3K cases and 42 launcher, gate, and rewind checks pass.
The same six strict replay cases remain red. In the lane alone,
the LBZ standalone retains the f14827 mapping assertion and
improves from 1,083 to 158 groups with the same field/row delta as
the composition. The five other strict assertions match the
parent by case and message. All 13 sibling reports are
byte-identical, including the green LBZ and ICZ slices, green
FBZ, and the AIZ/HCZ comparisons. Maven build and tests take 3m37s
after shared machine and Maven admission.

### 2026-12-03 — Launch Base launcher platform release

L11 parent `6c64301018`, with the exact movement blob from L3
`0b82ecbc0f` (bundle 4 `be609d405a`) in an isolated class directory,
reproduces the standalone f25909 `tails_y` frontier ($062A/$062B).
BizHawk 2.11 replays the original BK2 from power-on through input
219625. At input 219610, the launcher's last hit is followed by
slot 13 moving from Y $0641.3000 to $0640.E000 through `loc_73D56`
(sonic3k.asm:153838-153848). The `sub_73FCE` solid tail
(sonic3k.asm:154075-154083) reaches `loc_1E1CA` (sonic3k.asm:41712-41724),
which writes Tails' integer Y at $FFB05E. The write changes his
position from $062B.4B00 to $062A.4B00. Slot 13 then changes its
routine to $0856D0 (`MoveChkDel`) at `loc_740AA` (sonic3k.asm:154153-154167).
`Displace_PlayerOffObject` (sonic3k.asm:180142-180159) clears
Tails' support and sets him airborne. He keeps his interact slot,
and the ROM also clears his roll-jump flag. The debris first moves
on the next dispatch.

The parent retired the platform before its last solid call. The
focused rider witness fails at the carry height on the parent and
passes with the final carry, release and same-slot conversion. The
full L3-composed replays use `TestS3kSonicTailsLbzSegmentTraceReplay`
and `TestS3kLbzZoneSliceTraceReplay` in the same scratch runner.
The standalone is green, down from 157 groups. It removes 19,304
field/row pairs without additions. Both arms compare all 32,562
gameplay rows through the 32,740-row gate and report no unmatched
hardware-completion entries. The slice stays green and byte-identical
at 46,057 compared rows of 46,244 planned.

The first lane check exposed three direct-construction boss tests
whose platform children receive services only through the parent.
The platform now uses the boss's injected services for defeat, and
the follow-up qualification builds without the L3 overlay.

```sh
scratch=$(mktemp -d "${OPENGGF_TRACE_SCRATCH:?set a disk-backed scratch directory}/task-XXXXXXXX")
python3 tools/testing/maven_queue.py -Dmse=off -Ptrace-segments \
  "-Dtest=TestS3kSonicTailsFbzSegmentTraceReplay,TestS3kSonicTailsLbzSegmentTraceReplay,TestS3kLbzZoneSliceTraceReplay,TestS3kSonicTailsAizSegmentTraceReplay,TestS3kSonicTailsAiz2SegmentTraceReplay,TestS3kSonicTailsAiz3SegmentTraceReplay,TestS3kSonicTailsAiz4SegmentTraceReplay,TestS3kSonicTailsAiz5SegmentTraceReplay,TestS3kSonicTailsHczSegmentTraceReplay,TestS3kSonicTailsHcz2SegmentTraceReplay,TestS3kSonicTailsHcz3SegmentTraceReplay,TestS3kSonicTailsHcz4SegmentTraceReplay,TestFbzFinalEggCapsule,TestFbzBossGraphRewind,TestS3kAiz1SkipHeadless,TestSonic3kLevelLoading,TestSonic3kBootstrapResolver,TestSonic3kDecodingUtils,TestFbzPlaneTransition,TestFbzToSandopolisTransition,TestS3kLbz1MinibossAndTransitionHeadless,TestS3kSonicTailsIczSegmentTraceReplay,TestS3kIczZoneSliceTraceReplay,TestLbzSpinLauncherObjectInstance,TestLbzRollingDrumInstance,TestLbzRollingDrumDeletion,TestSonic3kSuperStateRewind,TestSonic3kEndingSuperState,TestSonic3kSuperUnderwaterPaletteData,TestSonic3kSuperTransformationEligibility,TestSonic3kModSuperFormGate,TestSonic3kFormPresentation,TestS3kSuperPaletteOwnershipMigrationGuard,TestLbzEndBossInstance,TestLbzEndBossKosOwnerRewind,TestLbzEndBossLaunchRewind,TestS3kLbzEndBossChildLinksRewind,TestS3kSharedBossCameraGate,TestLbz2EndSequenceRegistry" -Dtrace.print.summary=true \
  -Dopenggf.surefire.reports=target/surefire-l11-round21-final \
  -Dopenggf.trace.reports=target/trace-l11-round21-final \
  "-Dopenggf.test.tmpdir=$scratch" test -B
```

The final Java 25 lane qualification finds the locked-on ROM and
passes 286 of 292 cases. It has the same six strict replay failures
as the parent, zero execution errors, and zero skips. All 61
required S3K checks and 43 launcher, camera, and rewind checks pass.
The lane's LBZ standalone improves from 158 to one group at the
existing f14827 `player_mapping_frame` discrepancy. The other 13
reports are byte-identical, including the AIZ/HCZ controls, FBZ and
both zone slices. The final L3-composed recheck reproduces both of
its green reports byte for byte. Maven takes 3m25s to build and test
after machine and Maven admission.

### 2026-12-03 — Lava Reef stream platform standing ownership

`RideObject_SetRide` (sonic3k.asm:42067-42080) clears the prior live
slot's standing bit and sets the selected slot's bit. When a platform
hits the boss, `sub_79FFE` (sonic3k.asm:162424-162438) calls
`Displace_PlayerOffObject` (sonic3k.asm:180142-180159), which detaches
the players indicated by that slot's own status. Two stream platforms
can share the same initial spawn record. Their standing bits now follow
their live object instances.

On f2043 of the Sonic+Tails HPZ222 recording, the first platform breaks
and the second carries Tails from X `$0A73.E000` to `$0A75.E000` at
`loc_1E2F4` (sonic3k.asm:41860-41864). The matched replay on parent
`dc1cbe07c3` first differs there at Tails X `$0A75/$0A73`. The
instance-owned contact advances to f2764 at Tails X `$0A0E/$0A0D`,
from 1,768 to 1,037 groups at the same 14,592 of 14,850 comparison gate.
The change removes 21,927 field/row pairs and adds 581 starting at f7186.

The focused `maven_queue.py -Dmse=off -Ptrace-segments,trace-replay-r7`
run used the verified locked-on ROM and selected 15 test classes.
It passed 171 of 173 cases with zero execution errors or skips. Both
assertions are strict HPZ222 replay comparisons. Solo Tails HPZ222 is
byte-identical to its parent report, as are the green Sonic+Tails
HPZ22, HPZ3, DDZ, and DEZ236 controls.

### 2026-12-03 — Hurt recovery still checks the arena wall

At f2764 of Sonic+Tails HPZ222 (BK2 436834), the lava supports Tails at
X `$0A0E.8000` while his hurt routine is still active. The native
`loc_15700` (sonic3k.asm:29247-29251) calls the boundary helper after
`sub_15716` clears recoil. `loc_14F5C` (sonic3k.asm:28486-28490)
sets X to `$0A10.0000`. The lava samples the slope there at
`loc_1E260` (sonic3k.asm:41784-41794), seats Tails at Y
`$05FD.3800`, then adds `−$00018000` to X at
`loc_5A0FC` (sonic3k.asm:120027-120029).

The engine now runs the existing boundary check after grounded hurt
recovery. The focused `maven_queue.py -Dmse=off
-Ptrace-segments,trace-replay-r7` run advances parent `c4ae9778ad`
from f2764 Tails X `$0A0E/$0A0D` to f4032 Tails animation
`$06/$05`. The comparison gate stays at 14,592 of 14,850 rows.
Mismatch groups fall from 1,037 to 1,029, with eight field/row pairs
removed and zero added. The run passes 123 of 125 cases with zero
execution errors or skips. The two strict HPZ222 assertions remain.
Solo Tails HPZ222 and the four green replay controls are byte-identical.

### 2026-12-04 — S3K: Super Tails Flicky art restored with crusher contact order

- SHA: bundle 5 integration on `bugfix/ai-trace-bundle-5`, base `7e8a3a0337`.
- Verdict: L7 `97172c7432` returns with L1 `68090462c9` after its bundle 4 deferral. The flock submits `ArtKosM_SuperTailsBirds` on its first object dispatch and waits for the physical module queue before initializing (`Obj_SuperTailsBirds`, sonic3k.asm:35045-35080). This keeps the later boss archive off the Flicky art's timing ordinal. The original entry is the archived [Super Tails Flicky art entry](#2026-12-03--super-tails-flicky-art-in-lava-reefs-third-act).
- Next owner: none.

### 2026-09-18 — Death Egg act 2 has a route frontier: 390 frames

Pinned ledger line 111370. Seeded Death Egg act 2 cold route (`TestS3kDezColdRoutes`) first diverged 390 frames in.

### 2026-09-18 — Death Egg act 2's 390-frame divergence is an unimplemented badnik

Pinned ledger line 111414. That 390-frame act 2 divergence traced to a badnik the engine did not yet implement; no engine run was needed.

### 2026-10-03 — S3K trace green campaign summary

Pinned ledger line 111788. Summary of the S3K trace green campaign; rationale and rejected approaches live in the campaign audit.

### 2026-10-08 — Stock parity swarm round 3, native fixes and remaining frontiers

Pinned ledger line 112090. Stock parity swarm round 3: S1, S2 and S3K native lane fixes and the frontiers left after them.

### 2026-10-18 — Root composes player-owned glide and native-P2 hurt tails

Pinned ledger line 114532. Root composition of player-owned glide and native P2 hurt tails, qualified by one combined lifecycle run.

### 2026-10-22 — Current draft AIZ2/HCZ chain refresh

Pinned ledger line 114623. Refresh of the draft AIZ2/HCZ production chain; one chain case remained failing.

### 2026-10-22 — S1 standalone reference-closure validation enabled

Pinned ledger line 114774. Ordinary standalone S1 replay enabled its captured-reference closure guard; GHZ1 passed with zero comparator errors.

### 2026-10-22 — narrow slot reward fidelity controls

Pinned ledger line 114847. Narrow S3K slot-reward fidelity controls, backed by the native parity-gap audit.

### 2026-10-25 — fresh-load PLC order qualifies the continuous AIZ-to-HCZ load boundary

Pinned ledger line 115393. Fresh-load PLC order qualified the continuous AIZ-to-HCZ load boundary.

### Protocol-owner reconciliation and qualification, October 25

Pinned ledger line 115489. Protocol-owner reconciliation and qualification of the AIZ-to-HCZ frontier on a frozen composition.

### 2026-10-29 — DEZ cold opening: Spikebonker child initialization owns the first contact difference

Pinned ledger line 116247. DEZ cold opening: Spikebonker child initialization owned the first contact difference.

### 2026-10-29 — LRZ crusher timer first dispatch and route death attribution

Pinned ledger line 116599. LRZ crusher timer first dispatch, and attribution of the route death.

### 2026-10-29 — LRZ input-723 hold is native lag at direct-plane refresh

Pinned ledger line 117045. LRZ input-723 hold explained as native lag at a direct-plane refresh.

### 2026-10-29 — DEZ cold lift-pad exact-boundary landing

Pinned ledger line 117174. DEZ cold route: lift-pad landing on the exact boundary.

### 2026-10-30 — DEZ lift continued-ride standing latch

Pinned ledger line 117347. DEZ lift continued-ride standing latch.

### 2026-10-30 — DEZ cold conveyor moving standing-bit owner

Pinned ledger line 117615. DEZ cold conveyor: owner of the moving standing bit.

### 2026-10-30 — DEZ original-input continuation and floor-launcher landing boundary

Pinned ledger line 117847. DEZ original-input continuation and the floor-launcher landing boundary.

### 2026-10-30 — DEZ staircase airborne-standing decision at original row 6797

Pinned ledger line 118159. DEZ staircase airborne-standing decision at original row 6797.

### 2026-10-30 — DEZ conveyor walk-off standing-bit retirement at original row 8759

Pinned ledger line 118489. DEZ conveyor walk-off retires the standing bit at original row 8759.

### 2026-10-30 — DEZ turbine-owned terrain preparation after the 12000-row prefix

Pinned ledger line 118752. DEZ turbine-owned terrain preparation after the 12000-row prefix.

### 2026-10-30 — DEZ gravity puzzle native top landing width at row 13251

Pinned ledger line 119009. DEZ gravity puzzle native top landing width at row 13251.

### 2026-10-30 — DEZ turbine direct floor landing at row 13727

Pinned ledger line 119347. DEZ turbine direct floor landing at row 13727.

### 2026-10-30 — DEZ row 13731 shared object-order boundary

Pinned ledger line 119651. DEZ row 13731 shared object-order boundary.

### 2026-10-30 — DEZ puzzle display-child allocation behind row 13731

Pinned ledger line 119841. DEZ puzzle display-child allocation behind row 13731 (research leaf).

### 2026-10-30 — DEZ cold continuation to the shared Tails control frontier

Pinned ledger line 120424. DEZ cold route continued to the shared Tails control frontier.

### 2026-10-30 — Tails suppressed-control flight dispatch

Pinned ledger line 120753. Tails suppressed-control flight dispatch.

### 2026-10-30 — DEZ gravity-tube animation word behind Tails row 14106

Pinned ledger line 120968. DEZ gravity-tube animation word behind Tails row 14106.

### 2026-10-30 — DEZ gravity-tube live interact word at P2 row 14502

Pinned ledger line 121309. DEZ gravity-tube live interact word at P2 row 14502.

### 2026-10-30 — DEZ original-input second staircase ring frontier

Pinned ledger line 121594. DEZ original-input second staircase ring frontier.

### 2026-10-30 — DEZ attracted-ring causal frontier and touch suppression

Pinned ledger line 121875. DEZ attracted-ring causal frontier and touch suppression.

### 2026-10-30 — DEZ original-input camera and lag frontier at row 16448

Pinned ledger line 122170. DEZ original-input camera and lag frontier at row 16448.

### 2026-11-02 — KiS2 glide landing and LBZ2 camera-owned art

Pinned ledger line 122831. KiS2 glide landing and LBZ2 camera-owned art repairs; neither replay frontier went green.

### 2026-11-02 — Solo S2 title-card leader-history passes

Pinned ledger line 122957. Solo S2 title-card passes record leader history through the existing fallback recorder.

### 2026-11-04 — Resumable S3K load ownership and native initialization timing (delivered; bounded qualification)

Pinned ledger line 123727. Resumable S3K load ownership and native initialization timing delivered with bounded qualification.

### 2026-11-05 — Native-frontiers lead qualification

Pinned ledger line 124431. Lead qualification of the native-frontiers corrections for develop; not whole-campaign parity.

### 2026-11-18 — Sonic CD twin-walker top-solid receiver

Pinned ledger line 124929. Sonic CD Metallic Madness act 2 Present route advanced from row 4577 to 5029 via the twin-walker top-solid receiver.

### 2026-11-18 — Sonic CD Tidal Tempest stationary spike ball

Pinned ledger line 125018. Sonic CD Tidal Tempest stationary spike ball (R42A first error at row 4404 before the fix).

### 2026-11-18 — Sonic CD logical input on hurt recovery

Pinned ledger line 125088. Sonic CD logical input during hurt recovery.

### 2026-11-18 — Sonic CD Quartz Quadrant conveyor at warp trigger

Pinned ledger line 125205. Sonic CD Quartz Quadrant conveyor at the warp trigger (short R51B fixture, row 549).

### 2026-11-18 — Sonic CD R11C slope fall-off pose

Pinned ledger line 125251. Sonic CD R11C slope fall-off pose (short fixture, row 677).

### 2026-11-22 — HCZ end-boss platform landing

Pinned ledger line 125329. HCZ end-boss water platform initializes on its spawn pass; Tails lands at the native height.

### 2026-11-22 — Knuckles AIZ glide dust and giant vine capture

Pinned ledger line 125378. Knuckles AIZ glide dust and giant vine capture on the original BK2.

### 2026-11-29 — Mega AIZ2 ordinary boss glide rebound

Pinned ledger line 125454. Mega AIZ2 ordinary boss glide rebound in `TestS3kMegaRunChain#multiBonusSpecialStageRoundTrip`.

### 2026-12-01 — Late-zone startup dispatch

Pinned ledger line 125654. Late-zone startup dispatch for the Sonic+Tails DEZ1 and ending segments.

### CNZ title completion and first camera-worker dispatch

Pinned ledger line 126124. CNZ title completion and the first camera-worker dispatch.

### 2026-12-01 — S2 Hill Top Spiker initialization

Pinned ledger line 126284. S2 Hill Top Spiker initialization in the HTZ1 standalone segment.

### 2026-12-01 - Sonic CD giant-ring camera lock

Pinned ledger line 126782. Sonic CD giant-ring camera lock ordering against level scroll.

### 2026-12-01 — AIZ2 propeller, flame and bomb dispatch

Pinned ledger line 127064. AIZ2 propeller, flame and bomb dispatch.

### AIZ1 saved-return bootstrap — 2026-12-01

Pinned ledger line 127210. AIZ1 saved-return bootstrap.

### 2026-12-01 — Sandopolis miniboss KosM admission

Pinned ledger line 127328. Sandopolis miniboss KosM admission.

### 2026-12-01 — KiS2 object contact and carry

Pinned ledger line 127660. KiS2 object contact and carry across several segments.

### 2026-12-01 — S3K IceCap 2 tension platform landing height

Pinned ledger line 127937. IceCap 2 tension platform landing height; ICZ2 segment moved from frame 2290 to 4313.

### 2026-12-01 — S3K Lava Reef 1 powered release and run animation

Pinned ledger line 127966. Lava Reef 1 powered release and run animation; Tails LRZ2 segment moved from frame 490 to 601.

### 2026-12-01 — S3K IceCap 2 end boss camera and platform dispatch

Pinned ledger line 128001. IceCap 2 end boss camera and platform dispatch; ICZ2 segment moved from frame 4313 to 4822.

### 2026-12-02 — S3K Lava Reef hazard dispatch

Pinned ledger line 128119. Lava Reef Toxomister cloud allocation order.

### 2026-12-02 — S3K Lava Reef sinking-rock rider transfer

Pinned ledger line 128163. Lava Reef sinking-rock rider transfer to the UP spring.

### 2026-12-02 — S3K miniboss and capsule dispatch

Pinned ledger line 128202. Lava Reef miniboss and capsule continuation dispatch.

### 2026-12-01 — LRZ door push release

Pinned ledger line 128331. LRZ door push release keyed to the door object.

### 2026-12-01 — HCZ end-boss water column capture

Pinned ledger line 128359. HCZ end-boss water column capture tests the hurt timer, not combined immunity.

### 2026-12-01 — HCZ saved-return slot order and MGZ title lifetime

Pinned ledger line 128403. HCZ saved-return slot order and MGZ title lifetime; Sonic+Tails chain held at CNZ admission (BK2 131870).

### 2026-12-01 — Hydrocity miniboss victory-to-Wait dispatch

Pinned ledger line 128460. Hydrocity miniboss victory-to-Wait dispatch.

### 2026-12-01 — Hydrocity cutscene exit bounds and Marble Garden launcher contact

Pinned ledger line 128515. Hydrocity cutscene exit bounds and Marble Garden launcher contact.

### 2026-12-02 — Marble Garden clears switches at the Act 2 reload

Pinned ledger line 128559. Marble Garden clears switches at the Act 2 reload.

### 2026-12-02 — Hydrocity column release and Marble Garden platform order

Pinned ledger line 128606. Hydrocity column release and Marble Garden platform order.

### 2026-12-02 — Hydrocity solid contact and Marble Garden collapse pose

Pinned ledger line 128662. Hydrocity solid contact and Marble Garden collapse pose.

### 2026-12-01 — KiS2 Crawl dispatch, Oil Ocean glide and Metropolis ring spill

Pinned ledger line 128713. KiS2 Crawl dispatch, Oil Ocean glide and Metropolis ring spill.

### 2026-12-01 — KiS2 spring-wall glide release, collapse dispatch and reel targets

Pinned ledger line 128805. KiS2 spring-wall glide release, collapse dispatch and reel targets.

### 2026-12-01 — Metropolis twin-stomper first dispatch and cycle

Pinned ledger line 128896. Metropolis twin-stomper first dispatch and cycle.

### 2026-12-01 — KiS2 Casino Night flipper slope-table address

Pinned ledger line 128947. KiS2 Casino Night flipper slope-table address.

### 2026-12-01 — Oil Ocean boss phase fraction and laser collision position

Pinned ledger line 129014. Oil Ocean boss phase fraction and laser collision position.

### 2026-12-01 — Casino Night bumper jump latch

Pinned ledger line 129070. Casino Night bumper jump latch.

### 2026-12-01 — Oil Ocean oil-surface landing animation

Pinned ledger line 129088. Oil Ocean oil-surface landing animation.

### 2026-12-01 — Oil Ocean Octus floor fraction and rise timing

Pinned ledger line 129129. Oil Ocean Octus floor fraction and rise timing.

### 2026-12-02 — Oil Ocean launcher slot handoff

Pinned ledger line 129186. Oil Ocean launcher slot handoff.

### 2026-12-02 — Casino Night boss electrical and body contacts

Pinned ledger line 129291. Casino Night boss electrical and body contacts.

### 2026-12-02 — Metropolis twin-stomper continued ride uses live Y

Pinned ledger line 129325. Metropolis twin-stomper continued ride uses live Y.

### 2026-12-01 - S2 checkpoint rings, Sky Chase contacts and boss slot order

Pinned ledger line 129374. S2 checkpoint rings, Sky Chase contacts and boss slot order.

### 2026-12-01 - Sky Chase ride transfers and Wing Fortress platform release

Pinned ledger line 129520. Sky Chase ride transfers and Wing Fortress platform release.

### 2026-12-02 — S2 HUD clock during locked title-card passes

Pinned ledger line 129789. S2 HUD clock during locked title-card passes.

### 2026-12-02 — KiS2 CPZ2 moving-platform contact

Pinned ledger line 129840. KiS2 CPZ2 moving-platform contact.

### 2026-12-02 — KiS2 ARZ2 death-restart movie-row ownership

Pinned ledger line 129890. KiS2 ARZ2 death-restart movie-row ownership.

### 2026-12-01 — S2 panic despawn, capsule visibility and HTZ hover

Pinned ledger line 130000. S2 panic despawn, capsule visibility and HTZ hover.

### 2026-12-01 — S2 stopped-timer transformation and rising-lava lifetime

Pinned ledger line 130053. S2 stopped-timer transformation and rising-lava lifetime.

### 2026-12-01 — S2 monitor balance in the continuous Mystic Cave route

Pinned ledger line 130103. S2 monitor balance in the continuous Mystic Cave route.

### 2026-12-01 — S2 Obj6A render bit and rider carry

Pinned ledger line 130147. S2 Obj6A render bit and rider carry.

### 2026-12-01 — S2 monitor break reads live contact

Pinned ledger line 130185. S2 monitor break reads live contact.

### 2026-12-02 — S2 Obj57 initial dispatch in the continuous Mystic Cave route

Pinned ledger line 130222. S2 Obj57 initial dispatch in the continuous Mystic Cave route.

### 2026-12-02 — S2 Obj57 drill checks return to the body check

Pinned ledger line 130276. S2 Obj57 drill checks return to the body check.

### 2026-12-02 — S2 Hill Top boss hover dispatch

Pinned ledger line 130379. S2 Hill Top boss hover dispatch.

### 2026-12-02 — KiS2 springboard standing and native checkpoint path

Pinned ledger line 131105. KiS2 springboard standing and native checkpoint path.

### 2026-12-02 — S2 death camera dispatch and KiS2 standalone follow-up

Pinned ledger line 131163. S2 death camera dispatch and KiS2 standalone follow-up.

### 2026-12-02 — Metropolis cog left-face stop

Pinned ledger line 131233. Metropolis cog left-face stop.

### 2026-12-02 — Metropolis steam piston push latch

Pinned ledger line 131267. Metropolis steam piston push latch.

### 2026-12-02 — Metropolis boss decoy facing

Pinned ledger line 131299. Metropolis boss decoy facing.

### 2026-12-02 — Casino Night boss first-hit timer

Pinned ledger line 131322. Casino Night boss first-hit timer.

### 2026-12-02 — Casino Night capsule animal dispatch

Pinned ledger line 131358. Casino Night capsule animal dispatch.

### 2026-12-02 — KiS2 act results slide and Casino Night reel seed

Pinned ledger line 131419. KiS2 act results slide and Casino Night reel seed; chain still stops in CNZ2.

### 2026-12-02 — S2 Tornado advances into Wing Fortress and Death Egg

Pinned ledger line 131466. S2 Tornado advances into Wing Fortress and Death Egg; stock chain compares all 28 gameplay segments.

### 2026-12-02 — Explosion slot lifetime

Pinned ledger line 131619. Explosion slot lifetime.

### 2026-12-02 — Metropolis boss laser pause

Pinned ledger line 131645. Metropolis boss laser pause.

### 2026-12-02 — Hydrocity animation restarts

Pinned ledger line 131826. Hydrocity animation restarts.

### 2026-12-02 — Hydrocity capsule standing through the victory pose

Pinned ledger line 131864. Hydrocity capsule standing through the victory pose; HCZ4 segment went green.

### 2026-12-02 — Hydrocity Knuckles animation

Pinned ledger line 131925. Hydrocity Knuckles animation.

### 2026-12-02 — Sky Sanctuary arrival art

Pinned ledger line 132078. Sky Sanctuary arrival art.

### 2026-12-01 — CNZ Knuckles cutscene opens the camera in the exit pass

Pinned ledger line 132552. CNZ Knuckles cutscene opens the camera in the exit pass.

### 2026-12-02 — HCZ spinning column preserves the animation cursor

Pinned ledger line 132824. HCZ spinning column preserves the animation cursor.

### 2026-12-01 — L11 Launch Base Super palette release

Pinned ledger line 133124. L11 Launch Base Super palette release.

### 2026-12-01 — Ending reunion rings and credits art

Pinned ledger line 133734. Ending reunion rings and credits art.

### 2026-12-01 — Lava Reef autoscroll and lava placement

Pinned ledger line 133814. Lava Reef autoscroll and lava placement.

### 2026-12-02 — S3K standalone startup retains the level load

Pinned ledger line 133900. S3K standalone startup retains the level load.

### 2026-12-02 — Lava Reef collision registration and Mecha Sonic art

Pinned ledger line 134021. Lava Reef collision registration and Mecha Sonic art.

### Death Egg Act 1 gravity tube handoff, 2026-12-02

Pinned ledger line 134278. Death Egg Act 1 gravity tube handoff.

### Death Egg turbine and Sky Sanctuary swinging carrier, 2026-12-02

Pinned ledger line 134326. Death Egg turbine and Sky Sanctuary swinging carrier.

### Death Egg arm balance and Sky Sanctuary cloud recovery, 2026-12-02

Pinned ledger line 134709. Death Egg arm balance and Sky Sanctuary cloud recovery.

### S3K death camera dispatch — 2026-12-02

Pinned ledger line 134784. S3K death camera dispatch in the Knuckles Super Emerald chain.

### 2026-12-03 — Lava Reef crusher sprite mask slot

Pinned ledger line 135026. The crusher mask takes the first free slot after its parent, advancing the complete LRZ replay from frame 6804 to frame 8507.

### 2026-12-02 — Marble Garden boss, capsule and results dispatch

Pinned ledger line 135112. MGZ end-boss defeat ordering, floating-capsule button press and results submission; the Sonic+Tails MGZ segment turns green.

### S2 Oil Ocean Aquis allocation and launcher order

Pinned ledger line 135382. Aquis bullet allocation uses the unsigned Y orientation check and restores launcher order; stock Oil Ocean Act 1 compares green.

### 2026-12-03 — Solo Tails Y at the synchronous title boundary

Pinned ledger line 135487. Solo Tails' assembled start Y (+4) is restored at the synchronous title release; the HCZ2 and HCZ6 full-chain leaves turn green.

### 2026-12-03 — Hydrocity platform wait and rider release

Pinned ledger line 135532. The HCZ end-boss platform runs its last solid pass before its wait underflow releases riders and arms deletion.

### 2026-12-02 — Sky Sanctuary teleporter balance

Pinned ledger line 135579. The teleporter exposes its native standing width to Tails' balance check, moving canonical HPZ from row 4861 to row 6329.

### 2026-12-02 — Legacy S3K complete-run entry branches

Pinned ledger line 135599. Legacy LRZ3, Death Egg 1 and Death Egg boss fixtures declare their observed titleless or titled entry branch.

### 2026-12-03 — Super Tails Flicky art in Lava Reef's third act

Pinned ledger line 135639. The Super Tails flock submits its Kosinski art on first dispatch and waits for the module queue before initializing.

### 2026-12-03 — Powered Sonic touch bounds in canonical HPZ

Pinned ledger line 135669. Super and Hyper Sonic use the ordinary touch box, not the Insta-Shield box, past HPZ row 6329.

### 2026-12-03 — Lava Reef results pose retains the lava ride

Pinned ledger line 135692. An already grounded rider under ending-pose control keeps standing on the invisible lava surface.

### 2026-12-03 — Hyper screen attack visibility in canonical HPZ

Pinned ledger line 135715. The Hyper screen attack tests each target's on-screen render bit before selecting a collision category.

### 2026-12-03 — CNZ1 timed sparks and miniboss contact order

Pinned ledger line 135879. CNZ1 miniboss timed sparks and top-hit contact order follow the native dispatch.

### 2026-12-03 — CNZ2 capsule results hold the live camera minimum

Pinned ledger line 135942. The CNZ2 end boss pins the live camera minimum through the capsule results and release.

### 2026-12-03 — CNZ2 allocates the capsule before the camera child

Pinned ledger line 135992. The CNZ2 egg capsule takes the lowest free slot below the boss before the camera child is allocated.

### 2026-12-03 — CNZ2 retains the released camera minimum

Pinned ledger line 136023. After release, CNZ2 keeps the stored camera minimum instead of easing it toward the old arena target.

### 2026-12-03 — Hidden Palace Master Emerald glow rewind

Pinned ledger line 136572. The Master Emerald glow outlives its parent's deletion through rewind, keeping its slot and no longer drawing.
