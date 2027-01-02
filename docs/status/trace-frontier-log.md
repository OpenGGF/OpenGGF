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

The [cartridge contact checks](#cartridge-contact-and-partner-status-16-december-2026)
cover Sonic 1's fatal hit, wall smash, teleport and both Scrap Brain
edges, the last barrier push on both Sonic 2 cartridges and the facing
of an offscreen Tails in Sonic 3 & Knuckles. The comparison reports
routine and status differences even when the motion agrees.

These results cover the installed recordings and their declared comparison
windows. The [December validation](../architecture/validation/trace/2026-12-14-five-game-trace-validation.md)
lists the exclusions, inputs and independent controls. The [beta follow-up](../architecture/audits/2026-12-16-develop-beta-fixes.md)
checks handoffs and distinguishes completed movement from a physical
interrupt within an update. For the previous
table and its references to the pinned ledger, see this file at `831ee6dc39`.

The [last star update in Lava Reef](../architecture/validation/levels/s3k-lrz-act2.md#super-tails-on-the-last-bonus-star-update-2026-12-16)
now agrees for both birds at row 9,401. The separate boss comparison
matched 31,795 native observations on each entry path (2026-12-16).

### Sonic 1

| Replay | Latest recorded state | Recorded | Evidence |
| --- | --- | --- | --- |
| `TestS1CompleteEmeraldRunChain` and standalone replays | All 66 fixtures passed. The 422,004 comparisons include 5,369 rows in seven presentation bridges. The credits demos have 30 rows outside the comparison windows. | 2026-12-15 | [December sweep](#december-five-game-sweep) |

### Sonic 2 and Knuckles in Sonic 2

| Replay | Latest recorded state | Recorded | Evidence |
| --- | --- | --- | --- |
| `TestS2CompleteEmeraldRunChain` and standalone replays | All 61 fixtures passed, with 455,460 rows compared. The stock REV01 movie exercises 27 measured loads and all 34 art windows. | 2026-12-15 | [December sweep](#december-five-game-sweep) |
| Sonic 2 stage one, Emerald approach | Both decisions matched 2,217 completed passes on ring totals, speed and release. The failure message matched all 1,360 letter observations. | 2026-12-16 | [Final ring check](../architecture/designs/2026-10-22-s2-special-stage-slot-topology.md#stage-one-at-the-final-ring-check-2026-12-16) |
| `TestKis2CompleteEmeraldRunChain` and standalone replays | All 37 fixtures passed, with 249,859 rows compared. The lock-on run reaches Death Egg through all seven special stages. | 2026-12-15 | [December sweep](#december-five-game-sweep) |

### Sonic 3 & Knuckles

The 16 December [Hydrocity bonus-entry check](../architecture/validation/levels/s3k-hcz1-sonic.md#miniboss-water-column-and-bonus-star-order-2026-12-16)
found 134 Tails and 250 Knuckles star-position differences. The miniboss
water child closes both gaps. Absolute slots require the earlier act history.

| Replay | Latest recorded state | Recorded | Evidence |
| --- | --- | --- | --- |
| Star-post bonus returns | The engine restores the saved post in every zone. The bonus and Mega chains agree with the return recordings. | 2026-12-29 | [Return checks](#star-post-bonus-returns-29-december-2026) |
| Knuckles Super `slots_2` | A cage payout crossed 50 at row 1150. The pickup at 1490 awarded a Continue. X, Y and award deltas agree over 2,072 active samples. | 2026-12-16 | [Both visits and return](../architecture/validation/levels/s3k-bonus-stage-transitions.md#slot-machine-continue-and-return) |
| `TestS3kSonicTailsCompleteEmeraldRunChain` | All 63 members passed, including Carnival Night, the Launch Base transition and the Sky Sanctuary interrupted passes. | 2026-12-15 | [December sweep](#december-five-game-sweep) |
| Fresh Mushroom Hill team | The landing burst retires on the native slot pass. The next RNG difference is the boss clock read at 29,454. | 2026-12-16 | [Pollen](../architecture/validation/levels/s3k-mhz-act1.md#first-movement-of-a-level-pollen-burst) |
| `TestS3kMegaRunChain#multiBonusSpecialStageRoundTrip` | All 25 members passed. The Angel Island reload keeps the ring and object state and the run crosses Hydrocity. The new capture corrects Player 1's name in 14 segments. | 2026-12-30 | [December sweep](#december-five-game-sweep) and [solo labels](#2026-12-30--player-1-in-solo-knuckles-and-tails-recordings) |
| Tails in Mushroom Hill Act 2 | Held movement matched on both late lifts. Hit flash disarms both spikes. The next knockback depends on interrupt parity. | 2026-12-16 | [Lift and spike checks](../architecture/validation/levels/s3k-mhz-act2.md#pulley-grab-and-boss-damage-during-a-flash) |
| S3K upright capsule | The button has its own slot. All 27 animals and 21 explosion draws match across three recorded Mushroom Hill openings. | 2026-12-16 | [Opening order](../architecture/validation/levels/s3k-mhz-act2.md#capsule-contact-and-opening-order-2026-12-16) |
| `TestS3kKnucklesSuperEmeraldRunChain` | All 67 members passed, including the two Launch Base module completions and the Sky Sanctuary ending. The new capture corrects Player 1's name in 25 segments. | 2026-12-30 | [December sweep](#december-five-game-sweep) and [solo labels](#2026-12-30--player-1-in-solo-knuckles-and-tails-recordings) |
| IceCap miniboss and snow | Three segments passed. All 27 reconstructions retained actor and random state. Earlier freezer differences on the team route remain open. | 2026-12-16 | [Miniboss slots and snow](../architecture/validation/levels/s3k-icz-act1.md#miniboss-slots-and-snow-after-rewind-2026-12-16) |
| `TestS3kTailsFullChainRunChain` | All 70 members passed, including the Launch Base interrupt sequence and Death Egg. The new capture corrects Player 1's name in 32 segments. | 2026-12-30 | [December sweep](#december-five-game-sweep) and [solo labels](#2026-12-30--player-1-in-solo-knuckles-and-tails-recordings) |
| Fresh Death Egg from the original movie | Sonic and Tails agree through 17,685 at 320. The campaign beam hits one step sooner on 17,686. | 2026-12-16 | [Cold route](../architecture/validation/levels/s3k-dez-act1.md#original-movie-from-a-fresh-death-egg-start-2026-12-16) |
| Standalone S3K replays | All 19 passed, including 15 independent entries from the older complete movie. | 2026-12-15 | [December sweep](#december-five-game-sweep) |
| Recollected loose rings | In 95 pickups the slot now frees on update +25, up from +21. All 64 matching native lifetimes agree. The four checked controller streams retained player motion. | 2026-12-16 | [Sparkle and slot check](../../src/test/java/com/openggf/game/sonic3k/TestS3kLostRingSparkle.java) |
| Fixed-input S3K captures | The final gameplay state survives both a death and input exhaustion on a fresh level start. | 2026-12-16 | [Capture checks](#fixed-input-cartridge-closure) |

The [solo Mushroom Hill carrier](../architecture/validation/levels/s3k-mhz-act1.md#temporary-carrier-on-solo-entry-16-december-2026)
now retains its cooldown on input 20, stops on input 54 and leaves the
partner slot on 89. The comparison uses the separate fresh solo start
at 320. It adds no assumptions about the installed run-chain entries.

All three [fresh Death Egg starts](#16-december-2026--the-last-death-egg-update-before-respawn)
agree through the fatal hit, including both players' contact status.

The [placement checks](../architecture/validation/levels/s3k-lrz-act1.md#push-break-before-the-special-stage)
and [IceCap activation checks](../architecture/validation/levels/s3k-icz-act1.md#freezer-activation-and-penguinator-contact-16-december-2026)
track the 16 December object comparisons alongside the campaign results.

### Sonic CD

| Replay | Latest recorded state | Recorded | Evidence |
| --- | --- | --- | --- |
| `TestSonicCdRunChain` and `TestSonicCdStageTraceReplay` | All 34 fixtures passed. The inventory includes 32 run members and two standalone stages. The replays compared 92,799 rows. Movie consumption and stage timing are checked separately. | 2026-12-15 | [December sweep](#december-five-game-sweep) |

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

#### Hydrocity background reload follow-up, 16 December 2026

`python3 tools/testing/maven_queue.py --suite segment --segment s3k/runs/s3-knux-multibonus-ss/hcz_2`
and the `s3k/hcz_completerun` control pass on `13e2844a9b` with the
carrier changes. The separate [slot check](../architecture/validation/levels/s3k-hcz2.md#act-change-and-air-bubbles-2026-12-16)
at the act change on row 4,156 removes 1,222 differences in bubble slots.
On `40723bc89e` with the follow-up, [both sign slots](../architecture/validation/levels/s3k-hcz1-sonic.md#signpost-and-base-after-results-2026-12-16)
survive the last draw on 4,848. [Jawz's impact](../architecture/validation/levels/s3k-hcz2.md#jawz-and-blade-impacts-2026-12-16)
stays visible through 7,596. The ten segment checks, including five
other Hydrocity segments and the Tails Sandopolis hold, pass alongside
the AIZ inlet test. Seven sign and base pairs started in different
slots at this point.

#### Launch Base sign and collapse follow-up, 16 December 2026

The four [Launch Base pairs](../architecture/validation/levels/s3k-lbz-act1.md#collapse-and-signpost-allocation-16-december-2026)
now occupy their recorded slots. At 12,045 on the team run, 25 and 26
became 29 and 30. The comparison on `a0f0bf370f` with the corrections
matched all 490 eligible dumps in the selected windows. Other rows
still differ. On `d9916c49f4` with the changes, `--suite segment`
passed all 48 ordinary sign selections and
`-Ptrace-replay -Dtest=TestS3kAizTraceReplay#replayMatchesTrace`
passed the armed start. The [sparkle check](../architecture/validation/levels/s3k-mhz-act1.md#sparkles-on-the-falling-sign-16-december-2026)
covers the first move and the final deletion pass. The other three
pairs belong to the platform, rock and IceCap checks.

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

On 2026-12-16, `TestS3kDezColdRoutes` on develop `d39dffefeb` plus the
test observed both camera samples through the split pass. Both players
matched for 17,686 inputs from offset 468,982. The first difference is
Sonic's routine on the campaign beam hit. See the [Death Egg matrix](../architecture/validation/levels/s3k-dez-act1.md#original-movie-from-a-fresh-death-egg-start-2026-12-16)
for the command, interrupt phase, beam positions and remaining cold route.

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

### 2026-12-03 — Death Egg gravity hub launch animation

L12's reverse-gravity landing correction `dee6f3a26c` seats solo Tails at
$0380 on the energy bridge at f17056. `loc_1E4D6`
(sonic3k.asm:42093-42114) cancels the two 4-pixel offsets on that landing.

The next mismatch, f17479, was the first object pass outside the gravity
hub after launch. `loc_49408` (sonic3k.asm:95710-95717) clears the control
byte. `loc_138C8` (sonic3k.asm:26291-26300) therefore runs Animate_Tails in
the next player slot. While the hub can still publish its own mapping
through `loc_493C6` (sonic3k.asm:95689-95694), `loc_49430`
(sonic3k.asm:95726-95740) skips that write outside the window. Tails now
keeps the ordinary mapping $08 on f17479.

`TestS3kTailsFullChainSszSegmentTraceReplay` advances to f17841 y 0x04D4/0x04D2.
The matched replay uses the 23,249-row all-fields gate.

### 2026-12-04 — Reverse-gravity unroll on object landings

At f17841 solo Tails rolls into the inverted DEZ2 `Obj_Spring_Up` at
($1130,$04C4). `RideObject_SetRide` (sonic3k.asm:42067-42090) calls
`Tails_TouchFloor`, which negates the old-minus-standing `y_radius` word
under `Reverse_gravity_flag` (sonic3k.asm:29181-29185). The object
landing path now mirrors that delta, as `Player_TouchFloor` does
(sonic3k.asm:24388-24392). The two-pixel Y error at f17841 is gone.

On `53031ea581` with the measurement-only overlays L1 `68090462c9`,
L7 `97172c7432` and the deferred L12 carrier change in both arms,
`TestS3kTailsFullChainSszSegmentTraceReplay` advances to f19572 status
$03/$02, 110 -> 100 groups, with 376 field-row pairs removed and none
added. Both arms compare 23,110 of 23,249 rows. All 23 DEZ2 and DEZ
complete replays, the SSZ complete run and solo Tails SSZ2 are
byte-identical. `TestS3kSonicTailsSszSegmentTraceReplay` keeps its
first mismatch at f21187. It removes 62,068 pairs and adds 99,835, all
from f22032 on rows that were already divergent (18,805 in both arms),
which the 2026-12-04 gate amendment allows.

### 2026-12-04 — Reverse-gravity Tails catch-up teleport

In the Sonic and Tails SSZ segment at f21187, the CPU Tails re-enters
flight in DEZ2 under reverse gravity. `loc_13B50`
(sonic3k.asm:26534-26537) subtracts $C0 from the player's Y and adds
2*$C0 back under `Reverse_gravity_flag`, so Tails starts at $0491,
$C0 below Sonic's $03D1. The catch-up teleport now mirrors the offset.

On `5f176bef35` with the same measurement-only overlays in both arms,
`TestS3kSonicTailsSszSegmentTraceReplay` advances from f21187 Tails Y
$0491/$0311 to f21476 Tails X speed $0000/-$02DE. It goes from 2,192 to
2,178 groups, removing 15,901 field-row pairs and adding 841 on rows
that were already divergent, with no newly divergent rows. Both arms
compare 40,049 planned rows. The 27 other DEZ and SSZ replays in the
selection are byte-identical.

### 2026-12-04 — Death Egg teleporter pose flip is render-only

At f19572 solo Tails rides a DEZ2 teleporter facing left. `loc_48D78`
(sonic3k.asm:95089-95096) writes the spin pose's flip byte to
`render_flags` and never touches `Status_Facing`. The engine wrote the
pose flip to the player's facing, so status bit 0 toggled during the
spin. The teleporter now writes only the render flips, adding the
vertical flip under `Reverse_gravity_flag` as the ROM does.

On `20dc2b23dd` with the same measurement-only overlays in both arms,
`TestS3kTailsFullChainSszSegmentTraceReplay` is green: 100 groups to
none, 160 field-row pairs removed, and all 23,249 planned rows reached.
`TestS3kSonicTailsSszSegmentTraceReplay` stays at f21476 and loses 114
pairs with none added. The other 26 DEZ and SSZ replays in the
selection are byte-identical.

### 2026-12-04 — DEZ vertical gravity tube hands Player 2 dirty registers

At f21476 Sonic mounts a DEZ2 vertical gravity tube (subtype $98) and
Tails, $153 pixels above it, is caught on the same frame. Shipped
`loc_4906A` (sonic3k.asm:95385-95404) builds Player 2's d6 with
`addq.b #p2_standing_bit-p1_standing_bit,d6` because `FixBugs` is 0.
Player 1's ride ends at `loc_491CE` (sonic3k.asm:95505-95508) in `jmp Perform_Player_DPLC`,
and when the frame changes Sonic_Load_PLC2 (sonic3k.asm:25255-25296) leaves
d6 = `ArtUnc_Sonic`, d5 = $FFFF from the spent `dbf` and d4 past the
loaded tiles. Player 2's `sub_49090` then tests and sets `status(a0)`
bit 1 against a window that admits almost any Y, and `sub_33C34`
(sonic3k.asm:70207-70227) clears Tails's X speed. The tube now derives
those registers from the loader and the ROM DPLC tables. Each player's
standing bits are tracked separately, so a clean pass tests bit 4.

On `b1539fdec6` with the same measurement-only overlays in both arms,
`TestS3kSonicTailsSszSegmentTraceReplay` moves from f21476 Tails X speed
$0000/-$02DE to f21477 Tails X $0C31/$7F00. The engine's CPU despawns
Tails there. Groups go from 2,094 to 2,190, with 2,616 field-row pairs
removed and 5,173 added. All added pairs are on rows that were already
divergent, so there are no newly divergent rows. Both arms compare the
same planned rows. The other 39 classes in the selection are unchanged.

### 2026-12-04 — DEZ energy bridge publishes its code word to the Tails CPU

At f20314 native Tails lands on a DEZ energy bridge (`loc_47E8C`), and the
next visible CPU pass copies its code high word $0004 into
`Tails_CPU_interact` (`sub_13EFC`, sonic3k.asm:26856-26883). The engine's
bridge exposed no ROM code word, so the latch kept the $0003 it held from
earlier. The comparison ignores that field while neither Tails is on an
object, so the stale word stayed hidden until f21477. There a gravity tube
(word 4) catches Tails off screen, and the engine compared 3 against 4 and
despawned Tails. `Obj_DEZEnergyBridge` (sonic3k.asm:93955) installs only
`$0004xxxx` routines, so the bridge now reports $0004.

On `5b245e4c75` with the same measurement-only overlays in both arms,
`TestS3kSonicTailsSszSegmentTraceReplay` moves from f21477 Tails X
$0C31/$7F00 to f21529 Tails X $0C50/$0C4D, where Tails swings in the
tube one pose step out of phase. Groups go from 2,190 to 3,960, with 107,117
field-row pairs removed and 68,321 added. The group count rises because
long despawn runs split into shorter ones. All added pairs are on rows
that were already divergent, so there are no newly divergent rows. The
other 39 classes in the selection are unchanged. About 19 other DEZ
object classes still expose no ROM code word.

### 2026-12-04 — Rideable DEZ objects publish their code words to the Tails CPU

`sub_13EFC` (sonic3k.asm:26856-26883) latches the code high word of any
object that a CPU Tails stands on with `Status_OnObj`. A census of the DEZ
classes that exposed no word found five that riders stand on in the ROM:
the staircase (`Obj_DEZStaircase`, :93368), the gravity switch
(`Obj_DEZGravitySwitch`, :94846), the gravity puzzle
(`Obj_DEZGravityPuzzle`, :96133) and the bumper wall
(`Obj_DEZBumperWall`, :96004), all solid
through `SolidObjectFull`/`SolidObjectFull2` with `$0004xxxx` routines,
and the miniboss arm, which rides players through `SolidObjectTop` in
`loc_7EC24` (:169156) with `$0007xxxx` routines until `loc_7EC3C` (:169164)
turns it into `Obj_FlickerMove` debris (`$0008`). Those now report their
words. The teleporter writes `interact` without setting `Status_OnObj`, so
its word is never compared. The hang carrier, conveyor belt, curved energy
bridge, hover machine and rotor, gravity hub, gravity room, gravity swap,
lightning, torpedo and launcher, and tunnel launcher are not stood on.

Against the energy-bridge parent with the same measurement-only overlays,
`TestS3kSonicTailsSszSegmentTraceReplay` goes from 3,960 to 3,957 groups,
with 77 field-row pairs removed, none added and no newly divergent rows.
The first mismatch stays at f21529 Tails X $0C50/$0C4D. The other 39
classes in the selection are unchanged.

### 2026-12-04 — DEZ vertical tube re-catches a dirty-bit Tails in its band

From f21476 native Tails rides the upper vertical tube on a dirty status
bit. `loc_4906A` (sonic3k.asm:95385-95404) hands Player 2 the d6 that
Sonic's DPLC load left dirty, and only passes where Sonic's frame changes
reach that load, whose scratch d6 names bit 1. On clean passes Player 2 tests bit 4, which is clear,
so `sub_49090` (:95409) falls through to the catch. Above the tube's $C0
band the Y test rejects it. At f21529 Tails's Y reaches the band, and the
ROM catches him again. `sub_33C34` sets bit 4 (tube status $1A), and
`(a2)` restarts at 0 because Tails is right of the tube, which gives Tails
X $0C50 and frame $6D. The catch rejects only `object_control` bit 7
(`tst.b object_control(a1)` / `bmi`, :95426-95427), and the tube's own $42
leaves that bit clear. The engine rejected any object-controlled player,
so Tails kept swinging from angle $18 ($0C4D, frame $6E).

Against the rideable-objects parent with the same measurement-only
overlays, `TestS3kSonicTailsSszSegmentTraceReplay` moves from f21529
Tails X $0C50/$0C4D to f21549 Tails frame $73/$72. Groups go from 3,957
to 2,190, with 57,646 field-row pairs removed and 128,953 added. All
added pairs are on rows that were already divergent, so there are no
newly divergent rows. The other 39 classes in the selection are unchanged
and fail the same 8 classes as the parent. At f21549 native Tails has
passed to the lower tube in slot 11 (@$0C40,$0670, status $0A), while the
engine still holds the upper tube in slot 6.

### 2026-12-05 — Stacked DEZ vertical tubes share the rider angle

At f21548 Sonic drops into the lower vertical tube (slot 11, $0C40,$0670).
His first ride loads new art, so the lower tube's Player 2 pass inherits
the dirty d6 and catches Tails far above its band on bit 1. `sub_33C34`
clears only that bit on Tails's old interact (`bclr d6,status(a3)`,
sonic3k.asm:70207-70211), so the upper tube keeps bit 4 from the f21529
re-catch. Every `Obj_DEZGravityTube` points a2 at the absolute
`_unkF7B0+0`/`+1` bytes (`loc_48EEC` :95239-95251, `loc_4906A`
:95385-95404), so both tubes swing Tails from one shared angle. The upper
tube passes him on every clean frame. On frames where Sonic's art
changes, both tubes pass him and the angle advances by 16. Native Tails
shows exactly that pattern from f21549. The engine kept one angle per
tube and dropped every bit an old tube held once another object latched
the rider. The upper tube therefore re-caught Tails at $80 instead of
riding him at $88. The angle now lives in `S3kDezZoneRuntimeState` and
is captured for rewind. A tube catch clears only its own d6 bit on a
previous tube; other new owners still drop the latch as before.

Against the f21529 parent with the same measurement-only overlays,
`TestS3kSonicTailsSszSegmentTraceReplay` moves from f21549 Tails frame
$73/$72 to f21615 Tails X speed $0000/$0004. Groups go from 2,190 to
3,937, with 132,739 field-row pairs removed and 47,238 added, and no
newly divergent rows. The added pairs follow from the same Tails
divergence: Tails pairs fall from 227,929 to 204,671 and Player 1 pairs
from 252,474 to 190,231. Player 1's first non-ring divergence stays at
f23566, and the shared ring counter's mismatch moves back to f23180,
where Tails collects a ring. The other 39 classes in the selection are
unchanged and fail the same 8 classes as the parent. At f21615 native
Tails has X speed 0 while the engine's has $0004.

### 2026-12-05 — The DEZ gravity hub holds a CPU Tails with bit 7

From f21600 both players sit in the gravity hub at $0C40,$05C0. The
capture writes `move.b #$83,object_control(a1)` (`sub_492D4`,
sonic3k.asm:95631), and bit 7 makes `loc_13D78` skip the Tails CPU's
input replay (`tst.b object_control(a0)` / `bmi`, :26712-26713). Native
`Ctrl_2_logical` therefore stays 0, so the hub, which launches on the
held player's direction, never launches Tails. The engine's hub applied
the CPU-allowed bits 0-6 state, so its Tails CPU replayed Sonic's recorded Left,
and at f21615 the hub launched Tails with X speed
-$0C00. The hub now applies the bit 7 state.

Against the shared-angle parent with the same measurement-only overlays,
`TestS3kSonicTailsSszSegmentTraceReplay` moves from f21615 Tails X speed
to f22813 Tails CPU respawn counter $27/$00. Groups go from 3,937 to
3,268, with 51,462 field-row pairs removed, 44,211 added and no newly
divergent rows. The added pairs follow from the remaining Tails
divergence. Tails pairs fall from 204,671 to 195,431. Player 1 pairs rise
from 190,231 to 192,220, but every Player 1 row still starts at or after
f23566, where Player 1 already diverged in both arms; the shared ring
counter's f23180 mismatch is gone. The other 39 classes in the selection
are unchanged and fail the same 8 classes as the parent.

### 2026-12-05 — A teleporter's timer write keeps the display tick's skip

At f22813 native `Tails_CPU_flight_timer` (the respawn counter) is $27
and the engine's is 0. `sub_13EFC` (sonic3k.asm:26856-26883) counts it up
while `render_flags` bit 7 is clear and resets it once Tails is drawn.
During the DEZ teleporter ride `loc_48DF6` (:95127-95135) rewrites
Tails' `invulnerability_timer` to 0 or 1 every frame. `Tails_Display`
(:26318-26324) decrements the timer first and skips `Draw_Sprite` when
bit 2 of the pre-decrement value is clear, so a timer of 1 hides Tails
for that frame even when the teleporter later writes 0. The engine's
`setInvulnerableFrames(0)` cleared the flag recording that tick, so its
draw test read timer 0 and drew Tails a frame early, which reset the
counter. A zero write now keeps the tick's skip.

Against the gravity-hub parent with the same measurement-only overlays,
`TestS3kSonicTailsSszSegmentTraceReplay` moves from f22813 Tails CPU
respawn counter $27/$00 to f23566 Player 1 X speed $0000/-$00AD, the
first Player 1 divergence present in both arms. Groups go from 3,268 to
3,267, with 1 field-row pair removed, none added and no newly divergent
rows. Tails pairs fall from 195,431 to 195,430 and Player 1 pairs stay
at 192,220. The other 39 classes in the selection are unchanged and fail
the same 8 classes as the parent.

### 2026-12-05 — The DEZ gravity switch presses inline and releases both players

At f23566 Sonic lands on the gravity switch in slot 5 (`loc_48AD6`,
$0E30,$08D8). `loc_48AD6` (sonic3k.asm:94855-94863) calls
`SolidObjectFull` and tests `$14`, Player 1's landing and underside bits,
in the same call. On a press it calls `sub_48B40` (:94892-94911) for
Player_1 and then Player_2 (:94875-94882). Each call clears `anim`,
`jumping` and the speeds and sets `Status_InAir` whenever
`object_control` is clear, and adds the pad's 8 px only when that
player's own bits (`$14`, `$28`) are set. Natively Sonic leaves the
landing frame airborne at Y $08C4, 8 px below the landing height, and
Tails, nowhere near the pad, loses his speed on the same frame. The
engine latched the contact in a solid pass after the pad's update,
pressed a frame late, released only the presser and never nudged it.
The pad now resolves its solid inline (`loc_48B7E` makes no solid call)
and releases both players.

Against the display-tick parent with the same measurement-only overlays,
`TestS3kSonicTailsSszSegmentTraceReplay` moves from f23566 Player 1 X
speed $0000/-$00AD to f24241 Player 1 mapping frame $000F/$000A. Groups
go from 3,267 to 13, with 387,516 field-row pairs removed, none added and
no newly divergent rows. Tails pairs fall from 195,430 to 1 and Player 1
pairs from 192,220 to 133. The other 39 classes in the selection are
unchanged and fail the same 8 classes as the parent.

### 2026-12-05 — DEZ tilting bridge sections keep and clear their own standing bits

S+T SSZ first mismatch moves from f24241 (Player 1 mapping frame) to
f40006 (routine). Each bridge section now keys its solid bits on its SST
instance, so `loc_1E0A2` (sonic3k.asm:41557-41577) still finds the pushing
bit of a falling section whose dynamic spawn moves every frame. A section
also clears its standing bit in the same `SolidObjectFull_1P` call that
unseats a walking-off rider (`loc_1DC98`, sonic3k.asm:41075-41080). Before,
the engine cleared it a frame later, and `loc_46E4C` (sonic3k.asm:92823-92830)
fed one extra frame of Player 1 weight into the tilt at f29992. The sections
then stepped at f30036 instead of f30037 and both riders sat 1 px low.

S+T SSZ groups fall from 13 to 10, with 123 pairs removed and none added.
The SSZ complete run falls from 8,144 to 8,141 groups (10 pairs removed,
none added); its first mismatch moves from f969 to f1774. No newly divergent
rows. The other classes in the 40-class selection are unchanged and fail
the same 8 classes as the parent.

#### 16 December 2026 — The last Death Egg update before respawn

* On `dfe0ce7014` plus the changes in `bugfix/ai-death-object-contact`,
  `python3 tools/testing/maven_queue.py -Dmse=off -Ptrace-segment -Dtest=TestTraceSegmentLocalizer -Dopenggf.trace.fixtureRoot=<capture-root> -Dtrace.segment=@<three-starts> test`
  passed all three fresh recordings. Use the three `ssz` entries reached
  through the selector with start delays of 80, 81 and 102.
* At row 18,189 of the middle start, `status_byte` changed from 0A to 02,
  `tails_status_byte` from 06 to 02 and `tails_rolling` from 1 to 0.
  All three errors are gone. The [arm contact observations](../architecture/validation/levels/s3k-dez-act1.md#a-fatal-hit-on-the-miniboss-arm-16-december-2026)
  cover the first death. The next route obligation is to survive it.

### 2026-12-04 — Standalone primary Bubble Shield through loc_6A4E

`SpawnLevelMainSprites_SpawnPowerup` (sonic3k.asm:8299-8310) reaches
`loc_69E0` (sonic3k.asm:8311-8322) on ordinary Hydrocity returns. The
primary `Saved_status_secondary` byte wins, and `loc_6A4E`
(sonic3k.asm:8348-8355) installs its Bubble Shield. The byte survives only
when `Last_star_post_hit` is nonzero at `loc_63B4` (sonic3k.asm:7826-7835).
Native BizHawk 2.11 callbacks on the original power-on movies show Knuckles
HCZ4 (BK2 64461) and solo Tails HCZ3 (BK2 55301) entering with primary `$41`,
Saved2 `$00`, and leaving loc_6A4E with `$41` and the Bubble callback.

The standalone import now restores that Bubble arm once, at entry. Every
other arm stays as on develop. The Bubble Shield stops the air countdown
before it allocates, so Knuckles' results object takes the native slot.

| Standalone replay | Compared | Before → after | Field/row pairs |
| --- | --- | --- | --- |
| Knuckles Super HCZ4 | 11,055 | f3505 X speed `$0000/−$0103` → green | −106,048 / +0 |
| Solo Tails HCZ3 | 6,692 | f473 rings `149/0` → green | −3,230 / +0 |

Nine controls keep byte-identical reports: Knuckles AIZ4, HCZ2 and FBZ2,
Mega AIZ3, AIZ4 and HCZ2, Sonic and Tails ICZ2, and solo Tails LRZ2 and
SSZ3. Across all 244 S3K fixtures, only four entries meet the new gate:
the two replays above plus ICZ2 and LRZ2.

The Lightning arm, `loc_6A28` (sonic3k.asm:8337-8345), also restores natively
on Knuckles AIZ4 and HCZ2 (BK2 32698 and 50813). Restoring it from either bank
gives seven replays newly divergent ring rows (L12 trial and the bundle-4
verification). The shield attracts rings the earlier visit collected, and no
standalone segment can import `Ring_status_table`. Each of those entries
starts within a few pixels of predecessor ring pickups. For example, Mega
AIZ4 enters at `($2060,$069A)` and its AIZ3 predecessor collected a ring at
`($205F,$069A)`. `TestStandaloneSegmentCarries` keeps three of those Lightning
entries shieldless and fails when the gate is widened.

### 2026-12-04 — Standalone Fire, Bubble and bonus-stage Lightning shields

The standalone import now follows loc_69E0's own bank selection
(sonic3k.asm:8311-8322). A primary byte that survives loc_63B4 wins.
Otherwise Saved2 is read unless loc_63FC clears it
(sonic3k.asm:7826-7849). Fire and Bubble are carried wherever the load
restores them. Lightning is carried only into Pachinko and Gumball.
Pachinko keeps its rings in `Ring_status_table_2`, which loc_EB30 clears on
every load (sonic3k.asm:18610-18623). Gumball's ring layout holds no rings.
Act 3 entries keep their existing carry.

A static census finds 47 changed S3K entries. The matched pair over their
51 classes has zero newly divergent rows and 40 byte-identical reports.

| Standalone replay | Before → after | Field/row pairs |
| --- | --- | --- |
| Sonic and Tails DEZ236 | f105 → green | −2,200 / +0 |
| Sonic and Tails Pachinko | f122 → green | −439 / +0 |
| Pachinko (third arm) | f151 → green | −2,439 / +0 |
| Tails MGZ3 | f692 → f4559 | −48,518 / +19,714 |
| MHZ | f3246 → f4730 | −61,660 / +44,619 |
| Knuckles FBZ4 | f4348 unchanged | −10,891 / +8,259, all on already-red rows |
| Knuckles LRZ3 | ring gap f49 on both arms; first gameplay f1028 → f3237 | −41,977 / +3,139, all on already-red rows |

The FBZ4 and LRZ3 additions fall under the 2026-12-04 gate amendment.

### 2026-12-04 — MGZ twisting loop release threshold and radius

`MGZTwistingLoopObjectInstance` no longer adds a fitted $10 "turn pitch" to
the release threshold for rolling entries. loc_33DFE compares the live
`y_pos` minus the loop's `y_pos` with `$3C(a0)` (subtype × $10) for every
entry (sonic3k.asm:70368-70372). The release also writes `y_radius` $13 and
`x_radius` 9 for any character (loc_33E88, sonic3k.asm:70419-70422); Java had
restored Tails' standing $0F, which put him 4 px off the wall in left-wall
mode on the next frame.

Matched pair on the nine MGZ trace classes, with the twisting-loop unit and
route tests and the four S3K keep-green tests:

| Replay | First mismatch | Pairs |
| --- | --- | --- |
| Tails full-chain MGZ3 | f4559 → f6469 | −8,780 / +55 |
| Other eight MGZ replays | unchanged | byte-identical reports |

Zero newly divergent rows. `TestS3kMgzTwistingLoopSpindashRouteRegression`
had a 790 first-free-frame floor that encoded the retired pitch; it now uses
the existing 775 release floor. The native MGZ3 trace on the same loop
($0980,$0240, subtype $0C) is the frame-exact evidence.

### 2026-12-04 — Forced input keeps separate held and pressed bytes

`SpriteManager.publishInputState` treated a forced held jump as a fresh
press on every frame. Scripts that write only the held byte therefore
published a stale press. loc_76404 (sonic3k.asm:157316-157317), for example,
writes `$2000` every frame. With the S3K air-ability overlap rule, that press
reached Tails' flight check (sonic3k.asm:28663-28668).

`AbstractPlayableSprite` now stores a forced pressed mask beside the held
mask and captures it for rewind. `setForcedInputMask` keeps held = pressed for
scripts that write `(mask<<8)|mask`. `setForcedInputMasks(held, pressed)`
serves the callers whose routines write different bytes:

| Caller | ROM write |
| --- | --- |
| MHZ end boss walk-off | loc_763D8 `$2020` once, loc_76404 `$2000` (157304-157317) |
| SSZ launch controller | sub_58002 `$2020`, loc_58034/loc_58044 `$2800`/`$2400` (117154-117182) |
| SOZ/FBZ end boss walk-off, MGZ Knuckles post-results | loc_86334 A held+pressed while pushing, held only on the $1F timer (181382-181396) |
| HPZ teleporter helper | `$2424` (91715), `$2404` (91754) |
| HPZ emerald theft | latched held word, empty pressed byte |
| S2 WFZ lock, DEZ robot defeat | Control_Locked latches the whole logical word, pressed byte included |
| Sonic CD stage/capsule/Amy | playerCtrlHold/playerCtrlTap; ROM writes `$0808` or 0 (Level End/Main.asm:501, 831-834) |

The CNZ end boss (loc_6E7E4 `$7070`), SOZ miniboss, DEZ transport and S2
Tornado (s2.asm:79163, 79178, 79235) write equal bytes, so they keep their
existing behaviour.

Matched pair against cc4df594b7: 0 newly divergent rows. The 85-class S3K
selection had 67 byte-identical reports. The 36 extra S3K
MGZ/FBZ/SOZ/SSZ/HPZ/MHZ segments, the 6 S2/KiS2 WFZ/DEZ classes and 11 Sonic CD
boss/act-end classes (run locally with the disc and native root) matched too.

### 2026-12-04 — S3K air abilities accept a fresh press over a held jump button

`GameRules.SONIC_3K` now sets `airAbilityAcceptsOverlappingJumpPress`. Each
air ability reads the pressed byte of the logical pad word:
Sonic_ShieldMoves (sonic3k.asm:23435), Tails_Test_For_Flight (28663-28668)
and Knux_Test_For_Glide (32582). A new A edge therefore starts flight while
the B that began the jump is still held; Java had waited for every jump
button to be released first. KiS2 already used this rule.

The first attempt (r4) sent Sonic+Tails MHZ9 from green to f6915. The MHZ end
boss's held-only C (loc_76404) had been published as a press every frame.
The forced held/pressed split above removes that press, and MHZ9 stays green.

Matched pair against 528202bfcf, over the 67-fixture overlap census (85
classes) plus 36 MGZ/FBZ/SOZ/SSZ/HPZ/MHZ segments: 0 newly divergent rows.

| Replay | Result | Pairs |
| --- | --- | --- |
| Tails full-chain FBZ3 | f4342 → green | −38,884 / +0 |
| Tails full-chain MGZ3 | f6469 → f14353 | −171,258 / +1,326 |
| Tails full-chain SSZ | first f7566 unchanged | −122,084 / +10 |
| Tails full-chain LRZ2 | first f1004 unchanged | −10,266 / +6,004 |
| Tails full-chain SOZ2 | first f976 unchanged | −449 / +1,526 |

All additions are on rows that were already red (the 2026-12-04 gate
amendment). Every other report is byte-identical.

### 2026-12-05 — MGZ2 drilling Robotnik stays hittable while escaping

`MgzDrillingRobotnikInstance.getCollisionFlags` no longer zeroes the body's
collision through ceiling-escape routines $16 and $18. Obj_MGZ2DrillingRobotnikStart
still calls MGZ2_SpecialCheckHit and Draw_And_Touch_Sprite after those routines
(sonic3k.asm:142484-142490). The mini-event body keeps mapping_frame 0
(ObjDat_MGZDrillBoss), so the expired $20 flash restores collision_flags
from $25 (sonic3k.asm:144465-144470). Native Tails full-chain MGZ3 hits the
escaping ship at f14321, the flash ends at f14352, and Tails bounces off it again at
f14353 (Touch_Enemy, sonic3k.asm:20945-20958). Java had no second hit.

Matched pair against 80b51e81da over 12 MGZ trace classes (11 reports):
0 newly divergent rows. Tails full-chain MGZ3 moves f14353 -> f18023
(-21564/+1378 pairs, the additions on already-red rows); the other 10 reports are identical,
and the same 7 classes fail on both arms. The regression test
`escapingShipBodyBecomesHittableAgainWhenTheHitFlashEnds` fails on the parent.

### 2026-12-05 — MGZ2 Tails-alone boss transition and CPU routines $1A-$1E

The Tails-alone worker loc_163F4 / loc_1640A (sonic3k.asm:30320-30340) writes
Player_1 with word moves only. Java had used `setCentreY`, which clears y_sub.
Native Tails full-chain MGZ3 keeps y_sub $6C00 at f18023. The worker's x
stays at Camera_X_pos+$40. On the pass that empties $30 it copies that x to
Player_1 once; native snaps to x $3CC0 at f18149. It neither touches velocity
nor sets the air bit. Its `move.w #$1A,(Tails_CPU_routine).w` takes effect on
Player_1's next dispatch, because Tails_Control runs Tails_CPU_Control for
Player_1 at routine >= $1A (sonic3k.asm:26230-26248).
`Sonic3kMGZEvents.updatePrePhysics` now models that dispatch:
- loc_141F2 (27110-27117) primes flight and writes status $02 with zero speeds.
- It falls into loc_1421C (27119-27136). That routine replaces Ctrl_2_logical
  with A/B/C on every eighth Level_frame_counter, until Camera_Y_pos+$90
  reaches y_pos.
- loc_14254 (27139-27141) then only refreshes the flight timer.

Native presses at f18153 ($46E8) and ignores the recorded Right at f18244.

Matched pair against the 4b786d996b candidate reports over 12 MGZ trace
classes: 0 newly divergent rows. Tails full-chain MGZ3 moves f18023 -> f18350
(-7627/+2200 pairs, the additions on already-red rows). The other 10 reports
are identical, and the same 7 classes fail on both arms.

### 2026-12-05 — MGZ2 end boss air approach moves y in both MoveSprite2 calls

loc_6C5C4 (sonic3k.asm:143004-143012) opens with MoveSprite2, which adds both
x_vel and y_vel (36093-36102). While Player_1 is still left of the ship, it then
calls Swing_UpAndDown and MoveSprite2 again. Java's first move applied x only, so
the swing reached y_pos once per pass instead of twice. At native f18350 the ship
was at y $0709; Java's was at $0704, 5px higher. Tails' flying Touch_Enemy bounce
(sonic3k.asm:20929-20950) therefore landed five frames late.

Matched pair against the 440dab8f76 candidate reports over 12 MGZ trace classes:
0 newly divergent rows. Tails full-chain MGZ3 moves f18350 -> f18867
(-19430/+483 pairs, the additions on already-red rows; 931 -> 306 error groups).
The other 10 reports are identical, and the same 7 classes fail on both arms.

### 2026-12-05 — Tails-alone MGZ2 transition: loc_141F2 writes the whole status byte

After loc_1640A sets Tails_CPU_routine $1A, loc_141F2 runs on Player_1's next
dispatch. Its `move.b #1<<Status_InAir,status(a0)` (sonic3k.asm:27113) writes
the whole byte, not just the in-air bit, so facing-left, roll, on-object,
roll-jump, push and underwater all clear. At native f18867 the status byte was $02;
Java set in-air only, kept Status_Facing and read $03.

Matched pair against the decabaa11f candidate reports over 12 MGZ trace classes:
0 newly divergent rows. Tails full-chain MGZ3 moves f18867 -> f21057
(-118/+0 pairs; 306 -> 293 error groups). The other 10 reports are identical,
and the same 7 classes fail on both arms. The new first divergence is a sign
flip on both x_speed and y_speed (native -$0069/-$0118, Java +$0069/+$0118).

### 2026-12-05 — MGZ2 end boss: hit ordering, attack-cycle wait and live touch positions

At f21057, Tails full-chain MGZ3 bounced off Robotnik's drill ship while the
native player flew past it. Java's ship was four frames behind native (3D68,06A2
vs 3D6A,069A). Native's attack cycle is exactly 448 game frames (its
Level_frame_counter delta, with no lag); Java's object updates took 449.

- loc_6C646 (sonic3k.asm:143040-143043) installs a $1F wait, and Obj_Wait
  calls back on the 32nd pass (178040-178046). Java waited 0x20 (33 passes).
- Touch_Enemy only clears collision_flags. Status bit 6 comes from
  MGZ2_SpecialCheckHit (loc_6D5D6, 144456-144457), which Obj_MGZEndBoss runs after
  its routine dispatch (142785-142791). loc_6C5C4's btst #6 therefore sees the hit
  one pass later. The Sonic+Tails MGZ slice records this at native f36085/f36086.
  Java's end-boss hit was visible to the routine on the touch pass, so the
  first sweep started one frame early (Tails FC f18350/f18351).
- Two body and drill-tip touch anchors projected the ship one or two MoveSprite2
  steps ahead. They had been fitted while the ship ran off the native cycle.
  Collision_response_list holds SST addresses, and Touch_Loop reads live
  x_pos/y_pos (20696-20731). Players run before the boss, so every region now
  sits at the previous-pass position. Applying only the first two fixes made the
  Sonic+Tails MGZ slice regress at f37410 (drill tip one frame early). With the
  projections removed, that slice matches its parent report.

Matched pair against the 6d34d7821d reports over 12 MGZ trace classes: 0 newly
divergent rows. Tails full-chain MGZ3 moves f21057 -> green (-11195/+0 pairs;
the compared row count drops by 16, because the replay now reaches the CNZ load
at f23011 and the segment's tail rows belong to that destination load). The other
11 reports are identical, and 6 classes fail on both arms.

### 2026-12-04 — Lava Reef drill position and hit flash

The older LRZ reproduction omitted the powered-Sonic touch guard from
`c2e342951f` (bundle 4's `795961029f`). Upward `Sonic_HyperDash`
(sonic3k.asm:23553-23574) sets the secondary-ability flag. The
regular touch scan still uses the body box because
`TouchResponse` (sonic3k.asm:20650-20667) checks the invincibility
status before that flag. Without this guard Java uses the $30-wide
Insta-Shield box, hits the drill hand, and reverses Sonic's Y velocity
two rows early. Restoring only that existing hunk moves the old
reproduction from row 24183 to row 24580.

The joint parent is `6a62188fd5` merged with develop `7e8a3a0337` (merge `4d7e2a9156`), with the released rock, spike, hand-shot,
and completed cloud allocation changes through `74c4754971` and the
`c69301ef24` Tails flight hunk. The candidate adds only the drill's
Y-word stores and the native hit-flash push latch.

- Complete LRZ advances from row 18819 (Tails animation) to row 19208
  (rings, 1 expected and 0 actual). The matched 38,637-row gate clears
  45 rows and removes 54 field pairs. Groups go from 2,731 to 2,729.
- Sonic + Tails LRZ advances from row 24580 (Tails Y) to row 24581
  (Tails animation, `$1A` expected and `$00` actual). The matched
  38,813-row gate clears 71 rows and removes 154 field pairs. The two
  added pairs are animation on row 24581 and mapping on row 24582.
  Both rows already diverged. Groups go from 2,034 to 2,036.
- Solo Tails LRZ2 remains at row 8404 with a byte-identical report at
  the 9,405-row gate. No replay has a newly divergent row.

Java 25 ordinary qualification uses
`python3 tools/testing/maven_queue.py -Dmse=off -Ptrace-replay-r7,trace-segments`
with the three replays, focused Lava Reef and contact tests, and the
S3K keep-green set. It passes 318 of 321 tests. The
three strict replay assertions show the remaining frontiers above,
with zero execution errors or skips.

### 2026-12-04 — Rising top lift keeps the solid's push latch

After the hit-flash latch landed, Sonic + Tails LRZ first differed at row
24581: Tails's animation was Walk `$00` where the ROM kept Hurt `$1A`. A
native BizHawk 2.11 probe on the original movie shows Player_2 entering
`loc_1DF88` for the slam on rows 24580 and 24581 at Y `$07AA` and `$07A1`
against the boss at `$2C8A,$07B8`. Neither pass reaches `loc_1E0A2` or
`sub_1E0C2`. With `y_vel` negative, `loc_1E154` lifts him to `$07A4` and
returns through `loc_1E198` (sonic3k.asm:41651-41681), leaving the
slam's bit 6 set. The next pass at `$07A0` misses, reaches `loc_1E0A2`
(41557-41577), and writes Walk on row 24582.

The engine applied the same lift, but its `return null` did not mark the
push latch as preserved. The caller treated the lift as an ordinary miss
and released the latch one pass early. The lift now preserves the latch,
as the narrow-width `loc_1E198` branch already did.

- Sonic + Tails LRZ moves from row 24581 (Tails animation) to row 25454
  (Sonic animation, `$13` expected and `$09` actual). Groups go from 2,036
  to 2,031, with six newly matching rows and no added pairs.
- Complete LRZ, solo Tails LRZ2 and solo Tails LBZ produce byte-identical
  reports.
- An observer sweep of all 289 S3K trace replay tests found this branch
  with a live push latch only in the LRZ slam and once on a spike in solo
  Tails LBZ. That LBZ report is the one confirmed byte-identical above.

`TestSolidObjectManager` fails on the previous controller at the pushing-bit
assertion and passes with the change.

### 2026-12-04 — Lava Reef miniboss defeat reseeds its wait

Sonic + Tails LRZ then first differed at row 25454. Sonic's animation was
Run `$09` where the ROM shows Victory `$13`. A native BizHawk 2.11 probe
of the original movie puts `Set_PlayerEndingPose` at V-int `$6502C`. The
native signpost was created at `$64F92`, landed at `$64FEA` and started
its results at `$6502B`. The engine reached each of those steps 32 or 33
frames later.

Both runs defeat the drill at `$64EDB` with `$5F` left in `$2E`.
Natively, `BossDefeated` (PC `$85F90`) writes `$3F`
(sonic3k.asm:180905-180914). `Obj_Wait` then writes `$3E` the same frame,
`Wait_FadeToLevelMusic` counts down, and `loc_787E0` runs at `$64F1A`.
The engine modelled `BossDefeated_StopTimer` without that fall-through
write, so the fade spent the slam's `$5F` and reached `loc_787E0` at
`$64F3A`. The other S3K bosses already apply the `$3F`.

- Sonic + Tails LRZ moves from row 25454 (Sonic animation) to row 27912
  (Tails status, `$00` expected and `$20` actual). 2,420 rows newly match
  and none newly diverge. Groups go from 2,031 to 2,225, because the
  replay now runs further: the added pairs fall only on rows that were
  already divergent.
- Complete LRZ and solo Tails LRZ2 produce byte-identical reports.

Three `TestLrzMinibossInstance` cases fail on the previous boss, and all 34
pass with the change.

### 2026-12-04 — Lava Reef moving platform keeps its side push latch

Sonic + Tails LRZ then first differed at row 27912 in act 2. Tails's status
was `$20` (pushing) where the ROM shows `$00`. Tails touches the right edge
of the subtype 5 `Obj_LRZSolidMovingPlatforms` on row 27911. `loc_1E06E`
(sonic3k.asm:41533-41545) sets the slot's pushing bit and his
`Status_Push`. On row 27912 he steps one pixel past the edge. The miss
reaches `loc_1E0A2` / `sub_1E0C2` (41557-41577), finds the slot's bit and
clears both.

A Java observer showed the latch present after the row 27911 contact and
gone at the next frame's solid entry, with no removal from the latch set.
The engine keyed the latch by the platform's dynamic spawn, and
`updateDynamicSpawn` rebuilds that spawn whenever `loc_2588C` moves the
platform. The miss looked up the new key, found nothing, and left Tails
pushing. The platform now opts into the live-instance latch key, as the
other moving S3K solids do.

- Sonic + Tails LRZ moves from row 27912 (Tails status) to row 30701
  (Tails animation, `$06` expected and `$05` actual). Groups go from 2,225
  to 1,331. 6,819 rows newly match and none newly diverge. The added pairs
  fall only on rows that were already divergent.
- Complete LRZ, solo Tails LRZ, LRZ2 and LRZ3, and Super Knuckles LRZ,
  LRZ2 and LRZ3 produce byte-identical reports.

The new `TestSolidObjectManager` case fails on the old key at the push-bit
assertion and passes with the change.

### 2026-12-05 — Tails balances toward the ROM's edge after a hurt landing

Sonic + Tails LRZ then first differed at row 30701 in act 2: Tails's
animation was `$05` where the ROM shows the balance animation `$06`. A native
probe showed Tails's `next_tilt`/`tilt` stayed `$01`/`$03` through the hurt
frames. The hurt routine `loc_1569C` (sonic3k.asm:29214-29226) lands through
`Tails_DoLevelCollision` and never reaches the copy at `loc_138AA`
(26283-26284). The engine refreshed the pair from the hurt landing (`$94`/`$01`).
Skipping the copy on hurt dispatches made Tails balance, but facing right.

A second probe of the frames before the hit showed the pre-hit `$01`/`$03`
was Sonic's wall AnglePos output: Tails's own floor search found no tile and
left the shared registers alone. Sonic was on a left wall, where
`Player_WalkVertL` (19079-19109) and `Player_WalkVertR` (18920-18949) write
the upper probe to `Primary_Angle`. The engine sent the second ground sensor
to `Primary_Angle` in every mode, which on a wall is the lower edge, and
published the pair reversed. Wall-mode AnglePos now publishes the upper
sensor first. S1 and S2 probe in the same order.

- Sonic + Tails LRZ moves from row 30701 (Tails animation) to row 32226
  (Tails mapping frame, `$07` expected and `$02` actual). Groups go from
  1,331 to 1,328. Row 30701 newly matches and no row newly diverges. No
  mismatch pairs were added.
- Complete LRZ and Tails LRZ2 produce byte-identical reports.

Both new `TestPlayableSpriteMovement` cases fail without their change.

### 2026-12-05 — Iwamodoki keeps an off-screen sidekick's push

Sonic + Tails LRZ then first differed at row 32226 in act 2. Tails's walk
mapping frame was `$02` where the ROM shows `$07`. Native probes showed that
`loc_1E0A2` (sonic3k.asm:41557-41566) on the Iwamodoki at slot `$B3C2`
wrote `$0001` to Tails's `anim`/`prev_anim` on row 32225, which restarts his
walk script. The rock had kept his pushing bit since row 32205, when his idle
branch (27830-27854) cleared only his own `Status_Push`. The Player_2 pass
was skipped while he was off screen (41045-41054). An engine observer showed
the latch surviving to row 32225 and then clearing through the engine's
off-screen gate, whose ownership heuristic dropped the word. Iwamodoki now
opts into the existing `preservesNativePushLatchAcrossSkippedSolidCheckpoints`
hook.

- Sonic + Tails LRZ moves from row 32226 (Tails mapping frame) to row 34801
  (`x_speed`). Groups go from 1,328 to 1,327, rows 32226-32294 newly match,
  and no row newly diverges.
- Complete LRZ and Tails LRZ2 produce byte-identical reports.

`loc_1DF88` (41435-41436) sends every off-screen S3K full solid to
`loc_1E0A2`, so the same suppressed word can affect other S3K solids. This
change does not alter the shared gate.

### 2026-12-05 — LRZ swinging platforms are range-checked by their anchor

Sonic + Tails LRZ then first differed at row 34801 (`x_speed`). In the ROM,
Sonic pushes against a swinging platform anchored at `$2020` that the engine
had deleted at row 34512. `loc_2588C` (sonic3k.asm:51075-51089) passes the
anchor `$30(a0)` to `Sprite_OnScreen_Test2` (37321-37326). The engine had
tested the swinging `x_pos`. `LrzSolidMovingPlatformObjectInstance` now
reports its anchor as the out-of-range reference.

- Sonic + Tails LRZ moves from row 34801 to row 38840 (`routine`, at the act's
  handover to the next zone). Errors go from 1,327 to 12, rows 34801-38817 newly
  match, and the one added pair (`air`) is on row 38840, which was already
  divergent. No row newly diverges.
- The other seven LRZ replays (Complete LRZ, Tails LRZ/LRZ2/LRZ3, Knuckles
  LRZ/LRZ2/LRZ3) produce byte-identical reports.

The off-screen push release noted in the previous entry does not cause this
row: the platform was missing, not releasing a push.

### 2026-12-04 — CNZ1 end sign allocated on the native frame

The solo Tails full-chain CNZ segment first differed at f13088, where an
underwater balloon missed Tails because its bob phase was one
`Random_Number` draw ahead. The recorded frame-end `rng_seed` and a Java
seed observer agree through f10526 and split at f10530. There, Java's end
sign spawned one more sparkle. The native first balloon takes seed
`$3E46E243` (angle `$15` plus one step, recorded as `$16`).

Native slot 4 allocates `Obj_EndSign` at f10457 and lands it at f10528.
The engine allocated it at f10458 and its whole fall ran one frame late.
`loc_51DAE` falls through into `CNZ1BGE_FGRefresh2` and draws that pass's
first row in the same frame (sonic3k.asm:107593-107651). The engine waited
one more frame. Its landing-sparkle gate and one-entry post-land catch-up
made up for that delay and are removed. `loc_838AA` arms the full `$40`
countdown (sonic3k.asm:176282-176285).

On develop `7e8a3a0337`, the solo Tails segment moves from f13088 (2199
groups) to f26317 X speed (869 groups) with zero newly divergent rows,
all 40,090 compared rows retained. With the fall-through alone, Tails'
ending pose came one frame early at f10593. That is the removed catch-up.
Knuckles Super CNZ and CNZ2 reports are byte-identical. The Sonic
complete run (27 cases), the Sonic and Tails segment and the zone slice
stay green with identical reports.

### 2026-12-04 — Off-screen Sparkle fires no projectiles

After the end-sign fix, the solo Tails CNZ segment first differed at
f26317, where the engine hurt Tails while he hovered at X `$242A`. The
engine had a Sparkle projectile drifting into him, but the native movie
records no projectile object in that window. The Sparkle's warning child
appears natively at f26183 at X `$2370` with the camera's left edge at
`$239E`-`$23A1`. `loc_89212` fires only when `render_flags` bit 7 is set
(sonic3k.asm:186206-186222), and the `$C`-wide box (186334-186338) was off
screen. The engine now applies that gate using the pre-teleport position.

The solo Tails segment moves from f26317 (869 groups) to f31765 `g_speed`
(459 groups) with zero newly divergent rows. Knuckles Super CNZ and CNZ2
reports are byte-identical. The Sonic complete run (27 cases), the Sonic
and Tails segment and the zone slice stay green with identical reports.

### 2026-12-04 — Hurt players ride CNZ cylinders

After the Sparkle fix, the solo Tails CNZ segment first differed at
f31765 `g_speed`. Natively, hurt Tails lands on cylinder slot 9
(`loc_32188`, subtype `$49`) at Y `$03EB`, and `object_control` becomes
`$03` on f31766. The engine treated every hurt player as an invalid
rider, so Tails fell through. `SolidObject_cont` rejects only
`routine >= 6` (sonic3k.asm:41483-41487). The `sub_324C0` capture path has
no routine check (68030-68056); only `loc_32538` releases an active rider
at `routine >= 4` (68064-68068).

The solo Tails segment moves from f31765 (459 groups) to f32005
`camera_y` (`$0321` against `$031E`) with zero newly divergent rows.
Removed pairs total 41,545 and added pairs 1,839, all on rows that were
already divergent; the group count rises to 811 because the old long runs
split. Knuckles Super CNZ and CNZ2 reports are byte-identical. The Sonic
complete run (27 cases), the Sonic
and Tails segment and the zone slice stay green with identical reports.

### 2026-12-05 — S3K air abilities accept overlapping jump presses

After the cylinder fix, the solo Tails CNZ segment first differed at
f32005. Natively, Tails holds B from a cylinder jump, presses A on f31997
and presses C on f32005. Native aux records `ctrl2_pressed=$20`, and Tails
starts flying (anim `$21`, rolling clear, y_vel `-$300` then `+8` per
frame). `Tails_Test_For_Flight` reads only `Ctrl_2_pressed_logical`
(sonic3k.asm:28663-28668). `Sonic_ShieldMoves` (23432-23436) and
`Knux_Test_For_Glide` (32579-32584) read the same per-button edge. The
engine required a full release in S3K. The physics input column folds
A/B/C into `$10`, so the press appears only in the aux row.

Turning the rule on exposed `MhzEndBossInstance`: forced `INPUT_JUMP`
publishes a press every frame, but `loc_76404` writes C held only
(157316-157317). The Sonic and Tails MHZ2 segment went red at f6915. An
air ability fired on the repeated press and Sonic dropped into the grab
early. The phase now
suppresses the press, and that segment is green again.

Every S3K trace class except the run chains ran on both arms. That was
109 replay, 63 segment and 158 r7 tests, with no newly divergent rows. The
replay and segment reports are identical. In r7:

- The solo Tails CNZ segment moves from f32005 (811 groups) to f36570
  `x_speed` (`$0024` against `-$0024`, 274 groups), with pairs -35,456/+3.
- The solo Tails FBZ3 segment becomes green; it was first red at f4342.
- LRZ2 (pairs -10,266/+6,004) and SOZ2 (-449/+1,526) add pairs only on
  rows that were already divergent. Their first mismatches are unchanged.
- The solo Tails SSZ segment keeps its f7566 first mismatch. Its divergent
  rows before f15312 drop from 2,274 to 173, because the base arm diverged
  at the f13087 overlapping press. The candidate now stays in sync until a
  pre-existing KosM queue drift overflows the FIFO at f15312 and throws.
  The drift is visible on both arms as a KOS completion mismatch at f13607.
  The base arm reached f23127 only because it was already off course; its
  rows after f15312 were 99.8% divergent.

### 2026-12-05 — Flying Tails measures boss attacks from the touched centre

After the overlapping-press fix, the solo Tails CNZ segment first differed
at f36570. Natively, the end boss (slot 5, `$488B`,`$026E`) is directly
above flying Tails, and `Touch_Enemy`'s flight branch bounces Tails off
it (sonic3k.asm:20929-20951). The engine boss touches through one region
at its centre, but the flight-attack angle used `getCollisionX()`/`Y()`.
Those default to the boss's top-left, `$40` left and `$14` up. Tails read
as off-angle, took damage and dropped a ring at f36577. An engine-side
observer confirmed the boss's centre matched native; only the angle origin
was wrong.

The fix uses the matched region's centre for multi-region touches. The
solo Tails CNZ segment moves from f36570 (274 groups) to f40177, a single
`y` row in the ICZ handoff tail, with 36,380 pairs removed and none added.
Every other S3K replay, segment and r7 report is identical, and the r7
pass/fail set is unchanged.

### 2026-12-05 — Solo Tails ICZ1 start waits for SpawnPlayers' +4

The solo Tails CNZ segment's last mismatch was its first ICZ handoff tail
row, f40177: native y_pos `$1E0`, engine `$1E4`. `loc_1BEC6` writes the
ICZ1 alternate start at `$1E0` (sonic3k.asm:38243-38244), and SpawnPlayers'
`loc_6B42` adds Tails-alone's four later (sonic3k.asm:8415-8422); the movie
shows `$1E4` only at f40222. The engine had folded the +4 into the start
step and excluded ICZ1 from the ordinary SpawnPlayers +4.

The start step now writes `$1E0` and the ordinary +4 covers ICZ1. The solo
Tails CNZ segment passes. The solo Tails ICZ segment, which enters ICZ1
through the same load, is row-identical (1432 groups, first f3865, no pairs
added or removed). No other committed S3K run enters ICZ1 as solo Tails.

### 2026-12-05 — The DEZ end boss's rising path no longer holds the boss

With L3's Death Egg changes (`1f602ec58a`), solo Tails reaches the end
boss's `loc_7F2FE` exit test while path subtype 2 is still rising. The boss
deletes itself at f3811 and the Tails SSZ3 segment threw "Invalid rewind
reference closure" on `DezEndBossEscape#parent`. Develop `ff372c5201` never
reached that order (441 errors, first f115).

The ROM path never reads `parent3`. `loc_7F854` (sonic3k.asm:170383-170393)
is its last boss interaction: subtype 0 sets bit 1 of `_unkFAB8`.
`loc_7F872` (sonic3k.asm:170395-170408) rises and deletes itself below y
$240 alone. The Java path now drops the reference at that transition, as
the door and Robotnik children do. On the composition with L3's tip, the
SSZ3 segment compares again: 21 groups against develop's 441, first f115
both, 18,508 pairs removed, none added, no newly divergent rows. Every
other SSZ/DEZ report is row-identical to the unfixed parent.

### 2026-12-04 - Solo Tails flight skips the jump-height cap

`Tails_Stand_Freespace` (sonic3k.asm:27593-27595) branches on
`double_jump_flag` to `Tails_FlyingSwimming` before `Tails_JumpHeight`.
The engine ran the jump-height check before its flight update, so the
first frame after a fast flight start with the button released clamped
y_vel to -$0400 before adding flight gravity (-$03F8 against native
-$0628). The native GPGX probe of the original BK2 (BK2 282648, f1165)
shows only the +$08 flight step, with double_jump_flag set and the
player not rolling.

- Solo Tails FBZ1 segment: f1165 y_sub $1A00/$4A00 -> f2417 y
  $0A28/$0A29, 989 -> 616 errors, -17,059/+4,525 field/row pairs, zero
  newly divergent rows, same 10,652-row gate.
- The 20 other selected S3K Sonic+Tails and solo Tails reports are byte
  identical, including the green FBZ, ICZ, LBZ and HCZ controls.

### 2026-12-04 - FBZ platform blocks report their balance width

Solo Tails FBZ1 lands on `Obj_FBZPlatformBlocks` slot 8 at X $0EE0
with Tails at X $0EF0 (f2752). `loc_14A16` (sonic3k.asm:27847-27866)
uses the block's `width_pixels` ($20 for this subtype, set at
sonic3k.asm:80079-80085), so the cartridge keeps the Wait pose. The
engine fell back to a 16-pixel width and chose Balance at f2753.

- On the lane alone the replay still stops at f2417, where native Ctrl
  logical $5810 starts flight from a fresh B press while C is held. L3's
  published c69301ef24 owns that edge. With that hunk composed in
  scratch, f2417 moves to f2753 (616 -> 373, zero newly divergent rows).
- With both changes: f2753 anim $05/$06 -> f9235 y_speed -$0400/$0000,
  373 -> 371 errors, -24/+0 field/row pairs, zero newly divergent rows.
- Lane alone, all nine FBZ replays (solo Tails, Sonic+Tails, complete
  run and Knuckles Super) are byte identical to the parent.

### 2026-12-04 - FBZ magnet ceiling probes and spike ball waits

With L3's c69301ef24 composed, solo Tails FBZ1 stopped at f9235, where
native magnetic spike ball s33 falls onto Tails at Y $085F. The engine
ball was 8 pixels higher ($0857) and the Blaster beside it showed the
same offset. Both ROM rising routines (`loc_3B1C4`, `loc_895C6`) call
`ObjCheckCeilingDist`, the upward `FindFloor` entry, while the engine
used the generic ceiling probe. The ball also keeps moving after contact
in the engine; the ROM wait pointers `loc_3B1EA`/`loc_3B1B2` hold it.

- Rejected first: the Blaster probe alone aligns the engine Blaster
  (Y $0843, speed $0140 at f9235) but leaves the f9235 hit unchanged.
- Composed with L3: f9235 y_speed -$0400/$0000 -> f9367 rings 3/4,
  371 -> 12 errors, -6,343/+1 field/row pairs, zero newly divergent rows.
- Lane alone: Knuckles Super FBZ3 moves f6593 -> f6739, -46,444/+1,199
  pairs, zero newly divergent rows. The other eight FBZ reports are byte
  identical.

### 2026-12-04 - Top-solid landings keep the live radius

Knuckles Super FBZ3 stopped at f6739 (y $08E4/$08DB). Climbing Knuckles,
still on the $A glide radius, lands on `Obj_FBZTrapSpring` through
SolidObjectTop. `loc_1E45A` snaps with the live radius and
`Knux_TouchFloor` moves y only when rolling; the engine's final top-solid
override recomputed the snap after the radius restore, with $13.

- Lane alone: f6739 -> f8891 y $01EC/$01EE, 1034 -> 908 errors,
  -10,276/+1,382 field/row pairs, zero newly divergent rows, same
  13,990-row gate.
- The other 47 reports (every Knuckles Super segment, the Knuckles LBZ2
  arm and the FBZ set) are byte identical.

### 2026-12-04 - FBZ sliding platform blocks cull on their anchor

Knuckles Super FBZ3 stopped at f8891 (y $01EC/$01EE): native lands Knuckles
on Obj_FBZPlatformBlocks slot $0C, which the engine no longer had. The slot
occupancy probe (`OGGF_SLOT_PROBE`) showed the engine spawning the block at
f8444 and deleting it by f8451. The block's tail culls on its `$44` anchor;
the engine's unload used the slid X, $1020, which is $300 past the camera's
coarse back edge.

- Lane alone: f8891 -> f14005 routine $00/$02, 908 -> 14 errors,
  -47,362/+0 field/row pairs, zero newly divergent rows, same 13,990-row gate.
- The other 47 reports are byte identical.

### 2026-12-04 - FBZ bent pipes keep the X-only lifetime

With L3's c69301ef24 composed, solo Tails FBZ1 stopped at f9367 (rings 3/4):
one of the rings spilled at f9235 bounced at a different time and Tails caught
it early. The slot occupancy probe showed every later allocation two slots
lower than native, so lost rings landed in slots with different floor-check
phases. Native keeps two Obj_FBZBentPipe objects whose layout Y word loads
them at any height; the engine pipe deleted itself with a vertical on-screen
test that `loc_3B718`'s `Sprite_OnScreen_Test` does not make.

- Composed with L3: f9367 rings 3/4 -> f10669 y $03AC/$03B0 (segment-end
  row), 12 -> 11 errors, -1,280/+0 field/row pairs, zero newly divergent rows,
  same 10,652-row gate.
- Lane alone: all 48 reports (every Knuckles Super segment, the Knuckles
  LBZ2 arm and the FBZ set) are byte identical; solo Tails FBZ1 still waits
  on L3 at f2417.

### 2026-12-04 - Knuckles' curled landing replaces the transform pose

Knuckles Super FBZ4 stopped at f4348 (player_animation_id $00/$1F). Knuckles
pressed B on the frame he landed curled. `Knux_Transform` wrote anim $1F,
then `Knux_TouchFloor`'s roll branch stored Walk in the same pass. Native
keeps Walk through the $81 freeze, and its 60-frame ring clock starts there.
The engine kept $1F in the forced-animation slot. Sonic's transform already
uses the plain byte.

- Lane alone: f4348 anim $00/$1F -> f5852 `queue.s3k_kos_direct.busy`,
  137 -> 135 errors, -50/+0 field/row pairs, zero newly divergent rows, same
  8,188-row gate.
- The other 51 reports (every Knuckles Super segment and bonus stage) are
  byte identical.
- Composed with L3's c69301ef24, Tails full-chain FBZ3 is fully green. L6's
  b37d134a38 does not move Knuckles Super FBZ1 f1610 or FBZ2 f152.

### 2026-12-04 - The FBZ Knuckles pilot head queues its art

Knuckles Super FBZ4 then stopped at f5852. Native Kos module and direct
queues turned busy with `ArtKosM_EggRoboHead` ($15FDDC) bound for
`ArtTile_RobotnikShip`. `Obj_FBZRobotnikHeadInit` reaches `sub_67B14`
for Knuckles, but the engine's FBZ head had no init step.

- Lane alone: f5852 `queue.s3k_kos_direct.busy` -> f6562 (Knuckles hurt
  during the boss: native `x_speed` $0000, engine -$0200, routine $02/$04,
  rings 155/0), 135 -> 128 errors, -10/+0 field/row pairs, zero newly
  divergent rows, same 8,188-row gate.
- The other eight FBZ reports (Knuckles Super FBZ1-FBZ3, S+T FBZ and the
  Tails full-chain FBZ set) are byte identical.

### 2026-12-05 - The FBZ capsule-wait left edge holds

Knuckles Super FBZ4 f6562 is the boss's last flame column touching an
unshielded Knuckles. Native Knuckles has the Fire Shield
(`level_entry_ram.saved2_status_secondary` $11). The flame's shield_reaction
$10 makes `Touch_ChkHurt` ignore it. L6's Saved2 restore (eeecf094a5) carries
that shield. Composed with it, FBZ4 stopped only at f7796, camera_x $2FDC
native against $2FDA. `loc_708AA` (sonic3k.asm:148990-148993) leaves
`Camera_min_X_pos` at its last write. The engine's easing target was stale
and pulled the boundary back.

- Lane alone: all nine FBZ reports are byte identical. FBZ4 still stops at
  f6562 without the Fire Shield carry.
- Composed with eeecf094a5: Knuckles Super FBZ4 goes from 1 error to fully
  green, -40/+0 field/row pairs, zero newly divergent rows, same 8,170-row
  gate.

### 2026-12-04 — S2 title-card slots dispatch one callback at a time

The stock Sonic-and-Tails replay stopped at load 6, BK2 57004, initial-object
phase 10. The engine ran all six Obj34 slots as one grouped step. The ROM's
`RunObject` (s2.asm:29833-29846) dispatches each live title slot separately.
On the original REV01 movie, a dry routine-zero interrupt lands on BK2 57005
before the fifth slot (`$B180`). The first four callbacks and both player
DPLC submissions have already run on 57004. `Obj34_Init`
(s2.asm:27328-27353) fills the later slots, and the walk then continues to
them. The prepared title pass now gives each live slot its own
`initial_objects` phase under the existing callback fingerprint. No timing
kind, recorder or fixture changed.

BizHawk 2.11 recaptured KiS2 loads 1–9 with per-slot observations. Each
load records six Obj34 callbacks. Collapsing them gives back all 1208 prior
observations exactly. In matched Java 25 `-Ptrace-replay` arms, the
`TestSonic2NativeTitleStart` witness fails with 6/1 on the parent and passes
on the candidate. All 55 stock S2, KiS2 and S3K chain reports are
byte-identical, and the three inherited chain assertions keep their
identities. On the off-tree stock projection, load 6 now completes. All 12
reached stock reports match canonical, and all 11 strict gaps are exact,
including SS5 to EHZ2 (submitted 57004, drained 57006). The replay then
fails closed at load 7, whose decode phases are not in the bounded packet.

### 2026-12-04 — Solo Tails MHZ4 swing-vine return through rest

`TestS3kTailsFullChainMhz4SegmentTraceReplay` first failed at f3731 with
Tails X speed `$097B/$0000`: Java let Tails grab a released swing vine one
handle position early. The original V5 row has the handle at `$23AB,$058B`
with Tails at `$2393,$05B1`, so the grab range check in `loc_22B06`
(sonic3k.asm:47496-47510) rejects. Java had the handle at `$23A3,$0590`.

The vine's return oscillator compares the signed high byte of its `$42`
accumulator. `loc_22748` (sonic3k.asm:47135-47157) crosses on a
non-negative byte. `loc_227AC` (sonic3k.asm:47166-47177) branches with
`ble` and crosses only on a negative byte. Java crossed the return stroke
at zero. From the return entry (accumulator 0, velocity `-$300`, strength
`$1000`) both rules reach exactly zero on return pass 188. The ROM keeps
moving, and by pass 700 (f3731) it reaches angle `$E1A9`, which places the
handle at the recorded X through `sub_22898` (sonic3k.asm:47250-47265).
Java's early damping reached `$F929`.

On the branch merged with develop `7e8a3a0337`, MHZ4 advances to f5946
Y `$03AC/$03B0`, the same Hidden Palace load stop as Tails MHZ2 f4750 and
MHZ3 f5170. The report falls from 287 to 11 error groups, removing 28,812
field-row pairs with no additions and no newly divergent rows. Both arms
retain 5,933 of 6,007 rows. The other six MHZ reports are byte-identical:
Tails MHZ2 and MHZ3, Sonic and Tails MHZ3, MHZ5 and MHZ9, and ZoneSlice.
The released-vine witness fails on the parent (handle X `$2603`, expected
`$2606`). The same merged develop also moves Tails MHZ3 from f2667 to
f5170, through the live-slot handoff in #697.

### 16 December 2026 — Mushroom Hill landing burst

The [paired entry check](../architecture/validation/levels/s3k-mhz-act1.md#first-movement-of-a-level-pollen-burst)
uses the original 320-pixel team controller recording from a fresh start.
At input 27,685 the native particle gained 12 units of speed and the
engine gained zero. The first random-state difference moved from 27,749
to the interrupt-driven miniboss reseed at 29,454. A cold controller run
has its own interrupt clock. No counter was fitted or imported.

Run `python3 tools/testing/maven_queue.py -Dmse=off -Dtest=TestMhzPollenParticle,TestS3kMhzSpillRecollection test`.
The recording's earlier ring count differences remain outside the
isolated motion test. No canonical fixture changed.

### 16 December 2026 — Mushroom Hill capsule opening

Starting at `7be4d49382` on `bugfix/ai-mhz-egg-capsule`, the button
occupied no separate slot on the solo Sonic route at row 25413.
On the opening pass the nine animals also advanced the random state.
The [three recorded openings](../architecture/validation/levels/s3k-mhz-act2.md#capsule-contact-and-opening-order-2026-12-16)
now agree on the first free button slot and all seven successful
explosion draws per capsule. This comparison includes the earlier
route repairs and uses observed readiness for submitted load jobs.

`python3 tools/testing/maven_queue.py -Dmse=off -Pfull-suite -Dtest=TestS3kUprightCapsuleRelease test`
checks actual contact, failed allocations and forced restoration. A separate
`-Ptrace-segment -Dtest=TestTraceSegmentLocalizer -Dtrace.segment=@<list>`
run passed all 308,528 compared rows in eleven existing segments. They
cover the complete-run AIZ, FBZ, HCZ, CNZ, ICZ, MHZ and SOZ directories,
multi-bonus Knuckles HCZ 6 and Super Knuckles HCZ 7, MGZ 2 and FBZ 4.
The estimate-only Mushroom Hill approach remains a separate check.

### 2026-12-04 - Standalone Mushroom Hill leaves through the titleless Hidden Palace load

Eleven standalone MHZ leaves end during the titleless zone $17 load. They are
solo Tails MHZ1-4 (f1389, f4750, f5170, f5946), Knuckles MHZ (f544) and Sonic
and Tails MHZ1, MHZ2, MHZ3, MHZ4, MHZ6, MHZ7 and MHZ8 (f1276, f3707, f1260,
f1021, f4454, f2107, f1930). All eleven now reach their gates with no
divergences. Previously each leaf had no initialization companion, so Java
finished the load at once. Native was still in routine 0 with the old ring
count, and eight Kosinski queue completions went unmatched.

BizHawk 2.11 captured each leaf's companion from the original power-on
recording. Each records `display_clear` HOLD on the first load row and the
literal holds through the final row. The recording driver had spent the
row after the fade-callback load as the titled playerless boundary, which
left the held display clear unconsumed. `loc_62B6` branches to `loc_62FE`
(sonic3k.asm:7762-7767), so the driver now continues a pending titleless
load on that row, as GameLoop does. A consumed production zone/act request
now certifies the held destination at leaf end, alongside a bonus entry.

The six Sonic and Tails leaves that reach initial presentation declare
the `Obj_HPZSSEntryControl` modules (sonic3k.asm:197849-197855) as their
terminal handoff. Each next `dez23_*` segment completes both ordinals on
rows 1 and 3-4. Knuckles MHZ2 f6356 and MHZ4 f2696 keep no companion. Native
queues two more Kosinski modules (#457/#458 and #525/#526) before the
Hidden Palace pair, and Java does not. That initial-object gap is the next
frontier. The other ten MHZ replays are byte-identical to the parent.

### 2026-12-05 — S3K: FBZ titleless Hidden Palace companions

Two FBZ leaves end on the same load. The solo Tails `fbz` leaf (f10669)
now has its companion: 33 events, from the `display_clear` HOLD on f10668
to the `level_setup` HOLD on f10729, before any object pass, so it needs no
terminal handoff. Composed with L3 `c69301ef24`, which the run needs to
reach f10669, the leaf goes from 11 errors at f10669 `y` to none
(13 mismatch pairs removed, none added). Without L3 the run diverges at
f1165 and never begins the exit load, so the companion adds one
`initialization_timing.unbegun_load` row at f10668. Merge it after L3.

The Knuckles Super `fbz_3` leaf (f14005) keeps no companion. Its capture
holds at `initial_presentation` on f14066 after the Hidden Palace entry
art, so it would declare ordinals 649/650. The August `dez23_7` fixture,
recorded before the corrected loc_64DC observer, numbers that pair
651/652, the same +2 renumbering as Knuckles MHZ2-5. It waits on the
run-wide Knuckles recapture, which in turn waits on the Gumball-cut
timing kind.

### 2026-12-04 — S3K complete run: the Super Emerald rounds keep the V-int clock

The four-tick seed error at the second Gumball return comes from the four
Super Emerald rounds. Each loses one `V_int_run_count` tick. The walk got
two things wrong in each `SpecialStage_Results` gap:

- It serviced a V-int on the two rows that `j_LevelSetup` spends masked
  (sonic3k.asm:63224-63226). That added two ticks per round.
- It lost the tick of the `loc_2E0C4` wait (sonic3k.asm:63143-63152) on the row where
  the engine rebuilds the Hidden Palace backdrop. The reload swaps the
  object manager and carries the counter through unchanged, and
  `suppressedRowOwesVint` refused every swapped row. That lost one tick per
  round.

The new recorder field `gap_unserviced_vint_runs` (TraceChaser `a4408cc`)
marks the masked rows. Where it is present, a serviced row owes its tick
across a counter-carrying reload. The BizHawk 2.11 recapture matched every
decoded payload in the canonical fixture. Only the manifest field was
installed. Each Super Emerald results gap reads `[87, 2, 1705, 2, 2]`.

The native and Java clocks now agree at the first and last compared row of
every level segment from AIZ through `dez23_5`. Before the change they
agreed only through `dez23` and fell one tick further behind on each round.
This was measured with the lane branch plus L11's unbundled ICZ/LBZ branch
(`bugfix/ai-trace-s3k-icz-lbz-fbz`); without it the walk still stops at
ICZ f12930 and the LBZ exit (BK2 226307). Second Gumball and MHZ6 now
compare clean. The next walk failure is unconsumed initialization timing
before raw frame 277591 in `mhz_7`. Segments 28 (`mhz_3` f172
`sidekick_x`) and 31 (`mhz_4` f100) diverge as before, with identical
error counts.

Per-row clock probes mislead inside a special stage. The interior drive
and suppressed gap rows service their V-int after the production hook,
while engine rows service it before. A probe therefore reads one tick
low through each special stage. Chaos rounds show a compensating +2 at
the engine hand-back. Compare compared level rows instead.

### 2026-12-04 — L10 reds on the S3K run-chain lane: guards, Mega MGZ and Tails HPZ22

L10 merged run-chain head `d218a0c4a6` and reported three reds. The lane
fixes or attributes each one. The matched pair compares develop
`7e8a3a0337` (the lane's merge base) with the lane branch.

- **Guards.** The lane had moved the `tools/tracechaser` gitlink without the
  `TestTraceChaserBoundaryGuard` pin. The lane now pins TraceChaser `a4408cc`,
  which records the V-int census. A broad `catch (Throwable)` in
  `TraceSessionLauncher.finishRunReplayLaunch` also became a new,
  uninventoried site. Its only caller already catches the same failures
  and runs `abortLaunchFailure`, so the inner catch is gone.
  `TestTraceChaserBoundaryGuard`, `TestBuildToolingGuard` and
  `TestBroadCatchSwallowingGuard` pass in both arms.
- **Mega MGZ.** The segment diverges at f1516 on develop (529 errors). The
  lane added its initialization companion, and the diverged engine never
  starts the starpost bonus load that the ROM's `Level:` entry
  (`loc_6000`, sonic3k.asm:7531-7573) begins at f8592. The strict port then
  aborted with "unconsumed initialization timing before raw frame 8593".
  An unstarted load is now recorded as `initialization_timing.unbegun_load`
  on its row, and the port detaches. The engine never asked for admission,
  so nothing was held or released. The lane reports 530 errors: the same
  529 groups plus that row, still first at f1516.
- **Tails HPZ22.** The FIFO error is identical on develop. `Obj_SuperTailsBirds`
  (sonic3k.asm:35045-35059) submits `ArtKosM_SuperTailsBirds` as module 710;
  the engine's flock never does, so the LRZ end boss art takes ordinal 710
  and waits forever. L7's `93e227db82` adds the submission, but Bundle 4
  deferred it until the native Flicky contact order lands (see the
  2026-12-03 Super Tails Flicky entry). The lane does not take it alone.

### 2026-12-05 — S3K initial object pass splits at its first clock read

The Knuckles complete run's Gumball load (BK2 row 63809) takes routine zero
inside slot 17's `Obj_GumballTriangleBumper` init, between its `lea` and
its attribute-setup call (sonic3k.asm:127693-127695). The recorder at
TraceChaser `055bf65` aborted there. A diagnostic recapture listed the
remaining heads: more bumper inits, then `Obj_GumballMachine` in slot
`$B65C`, which had not yet run. The machine copies `V_int_run_count` into
`RNG_seed` at `$60C7A` (127458-127466). The interrupt therefore precedes the
seed, and moving it to the end of the pass would raise the seed by one.

The lead ruled on 2026-12-04 under the user's timing ruling. The fix is
generic and keyed on the clock read. The pass now splits into two
`initial_objects` operations at the dispatch of a reviewed clock reader.
Production prepares the read in the second operation (`NativeInitialClockRead`,
`Sonic3kLevelInitProfile.initialClockReadOperation`). The recorder at
TraceChaser `b3b7ccc` admits a dry cut before the read only when every
callback dispatched before the reader is reviewed clock- and RNG-free. An
unreviewed callback, a wet cut, or a reader that is never dispatched rejects
the capture. The bumper suffix reads ROM attributes, `$FF2020` and the
players, and dry `VInt_0_NoWater` (633-670) changes none of them.

Both committed run-wide initialization streams that contain Gumball loads
were recaptured at `b3b7ccc`: `s3-knux-multibonus-ss` in 9 minutes 27
seconds, and `s3k-sonic-tails-complete-emeralds` in 50 minutes 24 seconds.
In each, the Gumball loads gain one `initial_objects` boundary at the
machine's dispatch. Their interrupts stay after the seed. Every other
decoded payload and both hardware streams are byte-identical, so only the
two `initialization_timing.jsonl.gz` files changed. The second-Gumball seed
drift (`$3FC4D` against `$3FC49`) is not explained by this split: those
loads service after the seed. The gap V-int census already closed that
drift. Only the Knuckles load serves the seed one earlier interrupt.

Matched pair (lane `ce0f52615a` against the amended lane at TraceChaser pin
`4f535a3`):

- All ten Gumball segment replays (Sonic and Tails, Mega, Knuckles super and
  Tails full chain) pass in both arms.
- `TestS3kMegaRunChain`'s failure is identical in both arms: segment 8 loses
  production ownership at BK2 cursor 27480.
- `TestS3kSonicTailsCompleteEmeraldRunChain`'s two findings are identical in
  both arms: the walk failure at raw frame 226307, and segment 18 diverging
  first at f12930 `rings` with 11353 errors.
- `TestTraceChaserBoundaryGuard` and `TestBuildToolingGuard` pass at the new
  pin.

Not yet run: the Knuckles recapture itself. L10 owns it.

### 2026-12-10 — S3K: standalone kept ring tables, entry shields and LRZ3

- SHA: `bde09938ea` on `bugfix/ai-trace-b7-lrz3` (lane L1, no PR),
  base `4930182598`. Head `d5d78c5cf6` only scopes a test assertion.
- Command: `python3 tools/testing/maven_queue.py -Dmse=off -P<profile>
  -Dtrace.context.diagnosticChars=full test -B` for `trace-replay-r7`,
  `trace-segments` and `trace-replay`, matched against the same profiles
  on the base.
- Verdict / first divergence: zero newly divergent rows in all three
  profiles. `trace-replay`: 992 tests, identical outcomes including the run
  chains (9 failures, 7 skips on both arms); one report changes.
  `trace-segments`: 72 tests; Sonic and Tails AIZ5 goes from f324 rings to
  green. `trace-replay-r7`: 215 tests; Knuckles LRZ3 goes from f49 rings to
  green. Other moves, all from a first `rings` row:

  | Replay | Before → after | Errors |
  | --- | --- | --- |
  | Solo Tails LRZ3 | f73 → f8938 Y speed `-$024C/-$0202` | 1122 → 636 |
  | Solo Tails SOZ2 | f976 → f13600 X speed | 1234 → 193 |
  | Solo Tails HPZ2 | f208 → f2648 Y speed | 683 → 677 |
  | Solo Tails HPZ22_2 | f138 → f4464 hardware-timing completions | 251 → 13 |
  | Solo Tails SSZ3 | f115 → f3834 Y | 21 → 10 |
  | Sonic and Tails HPZ2 | f119 → f2082 Y speed | 203 → 193 |
  | Sonic and Tails AIZ3 | f519 → f619 Y speed | 1436 → 1431 |
  | Knuckles AIZ4 | f47 → f6271 Kosinski direct queue | 375 → 12 |
  | Knuckles SOZ2 | f99 → f11390 Kosinski direct queue | 2288 → 88 |
  | Knuckles MGZ2 | f223 → f6317 Y | 3416 → 2587 |
  | Knuckles HCZ2 | f51 → f1310 animation | 178 → 161 |
  | Knuckles MHZ5 | f256 → f1548 routine | 15 → 14 |
  | Knuckles FBZ2 | f152 → f812 rings | 15 → 13 |
  | Knuckles LBZ2 | f76 → f1454 Kosinski module queue | 337 → 331 |
  | Mega AIZ2 | f92 → f2025 Kosinski direct queue | 16 → 12 |
  | Mega AIZ3 | f97 → f105 X subpixel | 516 → 514 |
  | Mega AIZ4 | f96 → f3124 Kosinski direct queue | 213 → 12 |
  | Mega HCZ2 | f91 → f9012 Y speed | 28 → 1 |
  | Mega MGZ3 | f267 → f2845 Y | 919 → 917 |

  The behaviours, each with its own commit and test: the kept
  `Ring_status_table` rebuild (sub_EB1A, sonic3k.asm:18599-18609), which
  follows seamless act reloads (loc_4FD62, 104776-104784) and the kept
  Hidden Palace shrine load; the Player 1 slot label for the entry shield
  (s3k-aux-events.md section 3.10); LRZ miniboss hands listed only from
  loc_789BE (160483-160508); and the LRZ miniboss balance width `$30`
  (ObjDat_LRZMiniboss, 160872-160876). Ring reconstruction alone added
  newly divergent rows (Lightning attracts without the shield), so the
  checkpoint carries all of them. The rings come from L2's recaptured
  `ring_consumed` aux in the Tails, Sonic and Tails, Mega and Knuckles runs.
- Next owner: L1, Tails LRZ3 f8938 (Tails Y speed after the miniboss).

### 2026-12-10 — Angel Island and Lava Reef rock push latch after a push slide

The rock's own push release, which bundle 6 left out, cleared the player's
push whenever the checkpoint reported no current contact. That release
hid a separate defect. On the Sonic + Tails AIZ zone slice without it,
f4352 keeps Sonic's status at `$21` where the cartridge records `$01`.
Slot 10 holds pushable rock `$1FAF2` (subtype `$22`, status `$60`) at
`($28AF,$0442)`. At f4351 `AIZLRZEMZRock_UpdatePlayerPushOffset`
(sonic3k.asm:44513-44539) moves the rock and Tails one pixel left. Sonic,
still at X `$28D2`, is outside the rock's side range on the next pass.
The cartridge then takes `loc_1E0A2` / `sub_1E0C2`
(sonic3k.asm:41557-41577): the rock's status byte still has P1's push
bit, so it writes Walk and clears `Status_Push`, and the rock's status
becomes `$00`.

A probe on the engine showed the solver reaching its miss tail with no
object push bit for Sonic. The rock's `updateDynamicSpawn` had rebuilt
its spawn after the move, and the solid latch key that held the bit
changed with it. The rock now keys its solid latches on the instance, as
the Lava Reef moving platform already does, and the release stays in the
solid routine.

Strict reports on base `4930182598` and on candidate `7cbb7a851f`:

| Strict replay | Base first mismatch | Candidate first mismatch | Errors |
| --- | --- | --- | ---: |
| Sonic + Tails AIZ zone slice | green | green | 0 → 0 |
| Sonic + Tails LRZ | f12000 Tails X `$1CCC/$1CCD` | f38840 routine `$00/$02` | 4,821 → 12 |
| Complete LRZ | f15065 Tails X `$21FF/$2200` | f19208 rings `1/0` | 3,308 → 2,729 |

Neither LRZ replay has a newly divergent row. Sonic + Tails LRZ clears
26,816 rows and complete LRZ clears 4,122. Their added pairs (2 and 18)
are all on rows that already failed on base. The focused tests cover a
pushed rock that slides and then sees an out-of-range miss, and the
offscreen sidekick case from `6c8f3de241` / `be00ea1ea1`.

```bash
python3 tools/testing/maven_queue.py -Dmse=off -Ptrace-replay-r7,trace-segments \
  "-Dtest=TestS3kAizZoneSliceTraceReplay,TestS3kSonicTailsLrzSegmentTraceReplay,TestS3kLrzCompleteRunTraceReplay,TestSolidObjectManager,TestAizLrzRockPlayerParticipation" test -B
```

### 2026-12-10 — S3K: LBZ Orbinaut orbit carry and the solo Tails FBZ2 companion

The parked Orbinaut wake fix (2026-12-05) turned the LBZ zone slice red at
f10857 `tails_x_speed`. Slot order was not the cause. Native Tails is hurt
there by orbs at `$216D`/`$2183`; Java's orbs sat one pixel short at
`$216C`/`$2182` and missed his touch box. The orb routine `loc_8C6B0`
(sonic3k.asm:191771-191786) calls `MoveSprite_CircularSimple`
(178515-178532) with d2 = 4, which adds `sin<<12` to the parent's whole 16.16 position,
so the Orbinaut's MoveSprite2 subpixel (`$80` here) carries into the orb's
pixel. Java added a truncated pixel offset to the parent's pixel. Before
the wake fix the orbs were not yet present at f10857. Reverting only the
orbit math reproduces the regression exactly (f10857, 1527 errors).

With the wake fix, the orbit carry and the coarse-X tunnel exhaust delete
(loc_29AB8 / loc_29B36 -> Delete_Sprite_If_Not_In_Range, 37341-37347),
solo Tails full-chain LBZ moves from f2205 `x` to f12474 `status_byte`
(a tube elevator ride), and Knuckles Super LBZ from f10308 `y_speed` to
f12327 `x_speed` (a wall Java lacks at x `$39F5`). The slice and Sonic and
Tails LBZ stay green.

That wall is Knuckles' own LBZ1 layout. `LBZ1_ScreenInit`
(sonic3k.asm:110892-110918) sends Knuckles straight to `loc_53F06`, which
always calls `LBZ1_ModEndingLayout` (111116-111142), the routine that
"doubles as the layout used by Knuckles in his version of the level". Java
returned early for Knuckles and kept Sonic's building. With the layout
applied at init, Knuckles Super LBZ moves from f12327 to f12940
`queue.s3k_kos_direct.busy` (1383 -> 772 errors, no newly divergent rows).
Every other r7, segment and release report is unchanged.

The solo Tails `fbz_2` leaf now has its titleless Hidden Palace
companion, captured as `fbz` was: 33 events, `display_clear` HOLD on f14420
through `level_setup` HOLD on f14481. The leaf goes from 11 errors at
f14421 `y` (`$03AC`/`$03B0`) to green (13 pairs removed, none added).

Against develop `4930182598`, r7 changes only these three reports, with no
newly divergent rows. The other 235 reports are byte-identical, run chains
included. Segments (69 reports) and release (129 reports) are
byte-identical, with the same failing cases and skips.

### 2026-12-10 — S3K: r7 Ice Cap leaves, breakable wall, side spring and wrapped camera

- SHA: the commit that adds this entry, on `bugfix/ai-trace-b7-icz`, base `4930182598`.
- Command: `python3 tools/testing/maven_queue.py -Dmse=off -Ptrace-replay-r7 "-Dtest=TestS3kTailsFullChainIczSegmentTraceReplay,TestS3kKnucklesSuperIczSegmentTraceReplay" test -B`
- Verdict / first divergence: both still red, both later, with zero newly
  divergent rows against base reports.
  - Solo Tails `icz`: f3865 `player_animation_id` $08/$00 → f10794
    `player_animation_id` $05/$13 (act-end signpost pose), 1,432 → 150
    errors, 215,018 mismatch pairs removed, 19 added on rows already red.
    Two causes. `IczBreakableWallObjectInstance` used the default 16×16
    render box, so its on-screen bit dropped while the camera looked down
    and loc_1DF88 skipped the wall's side push; ObjDat gives $20/$40. Then,
    with `Camera_min_Y_pos` at −$100, `MoveCameraY` masks the player-camera
    distance unsigned, so a player above the camera top scrolls the camera
    down through the wrap (f3893 `camera_y` $057E/$0566).
  - Knuckles Super `icz`: f6971 `x_sub` $2D75/$5D75 → f8824
    `queue.s3k_kos_direct.busy` (one-row KosM readiness), 1,108 → 272
    errors, 246,136 pairs removed, 1,686 added on rows already red. The
    side spring's loc_2324C clears `double_jump_flag` and loc_231BE writes
    the walking pose, ending the glide fall.
- Next owner: L13 (bundle 7).

### 2026-12-10 — S3K: r7 Ice Cap end boss damaged phase (checkpoint 2)

- SHA: the commit that adds this entry, on `bugfix/ai-trace-b7-icz`, base `4930182598`.
- Command: `python3 tools/testing/maven_queue.py -Dmse=off "-Dtest=TestS3kTailsFullChainIczSegmentTraceReplay,TestS3kKnucklesSuperIczSegmentTraceReplay" test`
- Verdict: solo Tails `icz` stays first-red at f10794 with 150 → 136
  errors; the later run moves from f21002 (missed end-boss hit) to f21047.
  Zero newly divergent rows against base `4930182598`. Knuckles is unchanged.
  - f21002: `loc_71C16` dispatches the routine before `sub_7225C`, so the
    hit that leaves `collision_property` at 2 still runs that frame's swing
    (x $43D1.8 → $43D2) before routine 6 (sonic3k.asm:150672-150676,
    151275-151285). The engine entered the damaged phase from the touch
    callback and stopped at $43D2 − 1, one pixel outside Touch_Width for the
    next hit.
  - f21038: `loc_71D64` decrements `$3C` before `bmi`, so `$7F` gives 127
    descent steps (sonic3k.asm:150776-150786). The engine took 128 and swung
    one frame late.
  - Next: f21047 — the engine freezes Tails (`player_animation_id` $1A)
    right after the final hit while native keeps falling. Suspect a damaged
    top-steam capture window (loc_71E82) still active after defeat.
- f10794 finding (not fixed): two compensating one-frame errors. The engine's
  touch runs before the miniboss's update in the same frame, and
  `IczMinibossInstance.applyHit` lets that update decrement the defeat wait.
  `sub_718DA` only installs `Wait_FadeToLevelMusic` and returns
  (sonic3k.asm:150453-150487). Knuckles hides it: the engine's sign control
  runs from a later child slot (28) than the sign (8), so the sign's Init
  slips a frame. In the ROM the control stays in the boss's slot
  (`loc_713E8`, 149935-149938). Fixing only the decrement regressed
  Knuckles (f8824 anim $13/$05, 850 errors), so both changes must land
  together. That needs the miniboss's debris moved off its slot.
- Knuckles f8824 KosM readiness row: hardware-timing finding, left for the
  timing contract owner.
- Next owner: L13 (bundle 7).

### 16 December 2026 — Tails at a moving camera limit

Four movement checks reproduced the delayed death in ordinary and
hurt movement, with normal and reversed gravity. Sonic 2 retained its
independent CPU limit in the control. The [Angel Island boundary
check](../architecture/validation/levels/s3k-aiz2.md#live-sidekick-death-boundary-16-december-2026)
covers a resize and replay. The production change also completed all
442 recordings against `d39dffefeb` with 3,275,269 compared rows,
including 5,369 presentation rows. The synthetic resize exercises an
edge outside those ordinary recordings. The engine keeps its existing
logical lower-bound arithmetic for the unbounded camera sentinel.

### Fixed-input cartridge closure

On 16 December the [local capture](../../tools/bizhawk/README.md#capture-the-last-playable-input)
based on `312aa5a88d` omitted the last played input when the complete-run
writer reached the end of the stream. Sandopolis team died on input
15,103 with eight intervening holds. The last row now records that death
at 15,111. All earlier rows are retained. A separate Sonic run from
Mushroom Hill preserved the earlier segment byte for byte after
decompression and added the final input to the Flying Battery segment.

The Death Egg interval exported 39,979 polls from 39,984 movie inputs.
The unpolled offsets were 16,449, 17,383, 18,671, 19,370 and 39,825.
The exported controller log matched the independent transport. On
re-entry with 81 menu waits the physics, auxiliary and work timing
streams matched after decompression. The route needs the same menu
selection host. The recorder rejects a positioned input and cannot
supply a campaign's carried state. Keep these runs separate from the
canonical sweep.

### December five-game sweep

#### 15 December baseline before the recording changes

**Update after the palette, runway and CD donor merges.** I repeated
the stock sweep on `99786869cf8ff782b2139dd1c7236c096d2cc52f` with all
seven verified media. The first 388 passes and 54 outstanding entries
became 435 passes and seven failures after `--fill-missing`. The same
seven independent KiS2 special stages failed. The ring count, hit and
track motion in the seventh first differed at 6,133, 6,190 and 6,199
respectively. The 144,133 groups still include 141,198 dynamic art
groups. The full suite passed with 49 accepted skips, but policy rejected
29 of 67 skips with the three workflow cartridges. Both trace selections
ran 968 cases with two failures and the collector rejected both results.
[The current audit](../architecture/audits/2026-12-15-develop-release-readiness.md#what-was-tested)
records the exact tests and the different media-dependent failure.
I repeated the diagnostic on `99786869cf`. All 442 recordings passed
after the additional starts. The 354 selected movement streams and 323
contact streams matched `34b3e0ade3` byte for byte. The check also
matched all 452 movement and 420 contact observations by digest,
including repeated attempts. This preserves the same contact gaps.

**Menu and glide merges.** I repeated the unmodified and diagnostic
checks on `e3fa9246e4` and `d39dffefeb218c82620634a65cee683ecaf6a468`.
The unmodified sweeps passed 435 of 442 with the same seven KiS2
special stages failing. Both replay profiles again returned two
failures. Policy rejected 30 of 68 full-suite skips with the three
cartridges. The extra lock-on menu test accounts for the increase.
With the additional media all 30 passed.

The separate diagnostic passed all 442 and all 452 movement and 420
contact streams reproduced by value and multiplicity. From 29 power-on
movies I independently rebuilt the [movement digest](../architecture/audits/2026-12-15-develop-release-readiness.md#reproduce-the-movement-counts)
for 2,809,532 lead and 1,295,752 partner samples. The 22 validated
partial object passes affect 36 samples. Six differ at the literal
input and all match with the recorded completion. Always choosing the
last row with the same counter would create 161 differences.

On `e3fa9246e4` I repeated all 14 joined starts in the normal Sonic and
Tails movie. All 47 movement and 47 contact streams reproduced. In
Marble Garden, Mushroom Hill and Sandopolis I checked both characters
across 21 inputs around each first difference with the cartridge.
On all three windows the separate starts matched. The joined ones did
not. These windows overlap the full set.

**Independent entries on 16 December.** The stock and instrumented
segment runs on `d39dffefeb` both passed 263 of 263 without skips.
The [comparison with the same recordings in continuous play](../architecture/audits/2026-12-15-develop-release-readiness.md#comparing-independent-starts-with-continuous-play)
found identical movement in 2,436,290 shared actor samples. The
standalone window ends before 102 further samples at 33 bonus exits.
All matched on the continuous path. In nine other recordings 497
supported samples changed slot number after an independent start.
The same two status observations can conceal different slots.
I logged the ride owner on the nine entries. On all 497 supported
samples the recorded subtype and code high word agreed. Coordinates
agreed directly on 433. The other 64 were the Mushroom Hill button
with a four-pixel drawing offset, cancelled at the solid surface.
No different support surface was established in this subset.

**Post-merge check on `34b3e0ade39eaa56922cf8c7bc66350ec33ef4fa`.**
The installed movement result reproduced. The stock suite and release
runner still need work. The results below distinguish fresh checkouts,
test-only changes and the earlier evidence.

- The unmodified seven-media `-Ptrace-replay` ran 968 cases. Two
  lock-on bootstrap checks failed and eight cases skipped. Coverage
  passed. The collector rejected the Maven conclusion and a separate
  control exposed a required CD replay skip. With the three workflow
  cartridges `-Pfull-suite` ran 19,209 cases without failures or errors.
  The policy rejected 29 of 67 skips.
- The unmodified two-fork sweep with `--fill-missing` passed 435 of
  442 recordings. All seven failures are independent KiS2 special stages.
  Their continuous entries passed. Of 144,133 errors grouped as physics,
  141,198 concerned artwork. The seventh stage measured different
  movement on 809 rows after the wrong character selection. Verify
  cartridge and character identity before investigating the halfpipe.
- In a separate test copy I kept the verified lock-on catalogue across
  the environment reset, restored both fractions on standalone entries
  and recorded the comparisons. All 442 installed recordings passed,
  including 54 additional starts. All [5,648 earlier movement differences](../architecture/audits/2026-12-15-develop-release-readiness.md#measured-movement-after-the-merge)
  cleared on the original keys and targets. Of the 2,895,345 lead
  samples, 2,809,532 had paired cartridge actor evidence. All ten fields
  matched on those and on 1,295,752 partner samples. The rest were
  S1 demos, empty slots and CD rows. They also matched the comparator.
- [Separate contact checks](../architecture/audits/2026-12-15-develop-release-readiness.md#what-the-contact-checks-found)
  found 442 lead and 26 partner status differences. Start with the two
  trapdoor approaches and three entries to the collapsing floor in SBZ2.
  Keep the two characters, collisions and continuous handoffs separate
  from art and clock-only differences.
- In the catalogue control, all 102,461 observed pairs of halfpipe
  fractions matched. Preserve the two players and the lock-on start
  as separate checks.
- Against the physical input, [six Hidden Palace samples](../architecture/audits/2026-12-15-develop-release-readiness.md#is-the-reference-right-at-those-inputs)
  differed despite matching the completed gameplay step. Do not call the
  result exact on all literal inputs.
- The [S1 support controls](../architecture/audits/2026-12-15-develop-release-readiness.md#what-the-contact-checks-found)
  cleared 12 trapdoor and 228 pushing differences without changing the
  observed movement. They did not clear the 199 post-hit support
  differences. Keep the controls separate from shipped behaviour.
- On the [continuous Sonic and Tails movie](../architecture/audits/2026-12-15-develop-release-readiness.md#continuous-normal-sonic-gameplay),
  applying the preceding Start poll and publishing paused inputs restored
  the Hydrocity comparisons. A scattered ring then bounced one input
  early on Marble Garden row 9,185. The walk reached results with one
  extra ring. Both players first differed in speed on input 75,166.
  On the [five-spill comparison](../architecture/audits/2026-12-15-develop-release-readiness.md#a-scattered-ring-bounces-before-its-recorded-floor-check)
  all 15,169 paired ring samples matched at step end in the independent
  starts. The walks differed on 8,516. The first early bounces are
  confirmed against velocities in the power-on replay.
- Across [81 losses at independent starts](../architecture/audits/2026-12-15-develop-release-readiness.md#independent-ring-motion)
  on `99786869cf`, matching rings by their distinct velocity pairs
  identified 75 first motion differences at 11 losses. Slot differences
  changed the bounce for 14. In the Lava Reef boss encounter 32 started
  with different X. In Death Egg 2, 29 first differed on the ceiling
  check. Review these separately from the handoff. All 460,219 observed
  lead and 460,191 partner samples and all ring counts agreed.
  [The offline comparison](../../tools/bizhawk/README.md#compare-the-14-standalone-s3k-gameplay-recordings)
  preserves the method and its limits.
  I repeated all 14 starts through `d39dffefeb`. A [ceiling control](../architecture/audits/2026-12-15-develop-release-readiness.md#independent-ring-motion)
  in a separate build cleared all 29 reverse-gravity differences
  and matched all 6,423 moving rings in the two reverse-gravity
  losses. Applying the live lava current to the new ring owner
  cleared the 32 initial position differences. Holding an expired
  fragment in slot 28 until its next update then matched all 1,877
  samples at that impact and removed the 28 extra early ends. The
  other 43 early ends and 14 bounces at nine losses remained. Use
  another movie before adopting these changes.
- [Starting at each of the 14 gameplay recordings](../architecture/audits/2026-12-15-develop-release-readiness.md#starting-at-every-gameplay-recording)
  separated later Mushroom Hill and Sandopolis differences from that
  first stop. Check interrupt ownership across the handoff and which
  gameplay step actually ran. Do not seed the clock from comparison
  fields. The missing transition journals limit what this walk can prove.

**Earlier evidence and controls**

- Tested `0a3cd48887b41eee9c6cafcf8de07c0c9e389530` on GitHub develop
  with all seven verified inputs, Java 25 and surfaceless EGL.
- Ran `python3 tools/testing/maven_queue.py -Dmse=off test -Ptrace-replay -B`
  and `python3 tools/testing/maven_queue.py --suite trace-torture --forks 2`
  in separate checkouts.
- Canonical replay ran 957 cases with six failures, no errors and ten skips.
  The same six failures reproduced on `831ee6dc39`. MZ1 had no slot dump
  at 517. Two lock-on bootstraps selected the wrong implementation. S2
  failed ten art gaps starting at movie edge 46,347. The S3K team first
  differed in HCZ at 2,677. Big Arm first differed at 1,454. See the
  [compared fields and outcomes](../architecture/audits/2026-12-15-develop-release-readiness.md#which-recordings-actually-finish).
- Torture ran 1,012 cases with nine failures, 15 errors and ten skips.
  The additional three failures are the two Knuckles boundaries and
  solo Tails. The 15 errors were in the standalone S3K harness.
  KiS2's full run and the 27 CD cases passed.
- The [disposable combination](../architecture/audits/2026-12-15-develop-release-readiness.md#what-happens-if-the-proposed-fixes-land-together)
  at `43be207e88` with #775, #776 and a test-only catalogue rebind
  compared 3,275,269 rows across all 442 paths. A second run on
  `ea295e99d5` with #776 at `036b2ec8a2` gave the same result.
  Neither run moves the develop baseline.
- On `3a51ea7170`, [ten-field movement checks](../architecture/audits/2026-12-15-develop-release-readiness.md#does-gameplay-match-the-rom-one-for-one)
  found 5,648 different primary samples among 1,165,908 observed, all
  in four S3K recordings. All 754,745 complete partner samples matched.
  On `eb8760f44c` all those keys and targets remained present and all
  differences cleared. That trial matched 2,505,600 complete primary
  samples and 1,295,752 complete partner samples. Check fractions on
  the 389,745 other movement rows. A diagnostic with both fractions
  restored passed 41 cases on `ea295e99d5`.
- From power-on, the eight cartridge movies matched all ordinary fields
  sampled by the [native movement check](../../tools/bizhawk/README.md#movie-endpoint-diagnostic)
  across 279 files. The 2,338,623 primary and 1,033,031 occupied partner
  rows verify the reference, including the first differences above.
- The normal Sonic and Tails [continuous rehearsal](../architecture/audits/2026-12-15-develop-release-readiness.md#continuous-normal-sonic-gameplay)
  cleared Angel Island and stopped at HCZ2 input 50,681 on the first
  pause. Both `3a51ea7170` and `eb8760f44c` attempted a second
  `VINT_SERVICE` on local row 23,511. The normal S3K movie reaches the
  ending with zero Chaos emeralds. Its `ddz_completerun` data begins
  after the switch to the ending. Use the emerald route to measure DDZ.
  Title-screen timing and terminal art are outside this decision.
- The [same-movie DEZ1 check](../architecture/audits/2026-12-15-develop-release-readiness.md#the-original-cold-death-egg-input)
  on `0a3cd48887` survived 18,670 original Sonic and Tails inputs from
  offset 468,982 at width 320. The camera first differed at row 16,448,
  X `$3554` against `$354E`. The following row held native gameplay while
  the cold runner advanced. This confirms the October boundary.
- For Tails `lrz_3`, changing only the recorded `interact_state` character
  label to match the current producer lost the recorded entry shield
  in both readers. The [controlled comparison](../architecture/audits/2026-12-15-develop-release-readiness.md#what-a-passing-cold-start-report-leaves-open)
  returned 32 on the original and repacked control and null on the variant.
- Replay owners should verify the clean-checkout catalogue, merged
  recording windows and release collector. Campaign owners should
  establish continuous gameplay across the 14 playable normal segments
  with the existing movie and check both characters across handoffs.

#### Playback after the recording changes

The 15 December sweep ran on `207efc9db2`. On 16 December the
follow-up from develop `d39dffefeb` used the unabridged native files
and [TraceChaser PR 21](https://github.com/OpenGGF/TraceChaser/pull/21)
at `f2ef27b285`. The [validation record](../architecture/validation/trace/2026-12-14-five-game-trace-validation.md)
lists the file digests, control runs, earlier failures and verification.

* `python3 tools/testing/maven_queue.py --suite trace-torture --forks 2 --fill-missing`
  passed 442 of 442 fixtures with zero errors and no incomplete reports.
  The first complete inventory had 365 passes, 74 failures and three
  incomplete reports. The last gameplay failure in that inventory
  involved the Launch Base bolt trail on frame 42732 and a ring
  collection on frame 43217.
* `TraceWindowAuditTool` accounted for all 3,305,914 recorded rows.
  There were 3,275,269 comparisons, including 5,369 presentation rows,
  and 30,645 rows outside the gameplay windows. All 69 cartridge special
  stages in the runs passed both the live and independent comparisons.
  Each of the seven presentation bridges has a recorded special stage
  immediately before it. Both checks verify the movie and row ranges.
* On the Emerald Hill return, `run_gap.edge[1].movie_logical_frame`
  moved from 22633 to 22644. The terminal graphics edges agree with the
  observed queue clears on both stock and lock-on cartridges.
* The separate `--suite segment` run from the summary's `--cold-list`
  passed all 263 cartridge entries. It compared 1,864,297 rows. Each of
  the 33 bonus stages leaves three departure rows to the continuous
  run. All 99 were checked there. The last three regressions dropped
  from 1,560 errors to zero. Aquatic Ruin 2 restored seven rings at row
  zero. Angel Island returned to the saved apparent act, restoring
  `x_sub` to `$4100` at row 105 in the multibonus movie and `x_speed`
  to `$021C` at row 1169 in the Knuckles Super movie.
* On 16 December the platform, rock and IceCap changes on
  `fdb640574c` passed twelve `--suite segment` starts plus
  `-Ptrace-replay -Dtest=TestS3kAizTraceReplay#replayMatchesTrace`.
  The queued focused checks passed 1,781 cases without skips.
  The combined object comparison on `455842c6b4` moved the first
  [Angel Island sign slot](../architecture/validation/levels/s3k-aiz2.md#first-falling-fragment-16-december-2026)
  at 4,033 from 15 to 14, Lava Reef at 2,407 from 13 to 15 and
  IceCap at 12,039 from 17 to 19. All three match the cartridge.
  Remaining animal slots are recorded with the IceCap checks above.
* The CD stage and chain checks passed all 34 fixtures. The Quartz
  continuation kept the same ring placement indices after restore.
  All 6,758 fallback placement searches disappeared.
* The [visual launcher](../architecture/validation/trace/2026-12-14-five-game-trace-validation.md#visual-playback-through-the-production-game-loop)
  completed all nine cartridge runs. The Angel Island start, Tails’
  first title, both Hidden Palace boss loads and the Death Egg graphics
  submissions now reach their recorded boundaries. The two long Sonic 2
  runs end their comparisons at the mode change out of Death Egg.
* The [release comparison](../architecture/audits/2026-12-16-develop-beta-fixes.md#comparing-dropped-rings) also checks pending, moving and collected
  rings by slot, including interrupted inputs. It reports both the first
  physical difference and the first difference after a completed update.
* The older [Sonic and Tails movie](../architecture/validation/trace/2026-12-14-five-game-trace-validation.md#the-older-movie-as-one-continuous-run)
  reached input 466333. Fourteen loads and 1,967 paused inputs retained
  the movie clock. All 224,503 moving-ring samples matched after each
  level step. At seven inputs the cartridge was still inside an object
  pass. Eight ring samples differ at those physical interrupts.

### Cartridge contact and partner status (16 December 2026)

Base `d39dffefeb`. The ordinary reports passed before the correction.
A second, read-only check sampled the actor on each gameplay comparison.
It found 442 lead and 26 partner status differences. The first affected
rows in each group are below. No sampled movement field diverged.

| Route | First row and field | Before → after |
| --- | --- | ---: |
| S1 emerald `lz1` | 3197, standing after a fatal hit | 199 → 0 |
| S1 emerald `sbz2` and `sbz2_completerun` | 4099 and 1134, standing on a trapdoor or the crumbling floor | 12 → 0 |
| S1 `ghz3_completerun` and `sbz2_completerun` | 2691 and 6435, pushing after smashing a wall or entering a teleporter | 228 → 0 |
| S2 `seg28_dez1`, KiS2 `seg29_dez1` and S2 `dez_ending` | 1391, 1330 and 1558, pushing on the barrier's final solid tick | 3 → 0 |
| S3K `aiz1_to_hcz_fullrun` | 16217, parked Tails facing right instead of left | 26 → 0 |

`python3 tools/testing/maven_queue.py -Dmse=off -Ptrace-torture` with
`-Dtest=TestS1CompleteEmeraldRunChain,TestS2CompleteEmeraldRunChain,TestS2DezEndingLevelSelectTraceReplay#replayMatchesTrace,TestS3kAizTraceReplay#replayMatchesTrace,TestS2Ehz1TraceReplay#replayMatchesTrace,TestTraceFleetTorture`,
`-Dtrace.torture.filter=^s1/(ghz3|sbz2)_completerun$` and `test`
selected seven cases. The segment localizer added the lock-on Death
Egg and six S3K control paths. All 14 passed without skips on both
sides. Across 609,249 paired lead and 368,387 paired partner samples,
the status corrections changed no position word or fraction, speed,
angle, air or roll value. This paired run still used the one-way floor
with a separate landing-width override. A rising-player control then
exposed the missing underside. `FFloor_Solid` (_incObj/82, 83 SBZ Eggman Cutscene and Crumbling Floor.asm:265-280)
calls the full solid routine. Using that routine keeps the same
shrinking landing interval and stops upward motion. Downward motion
continues on the shipped branch.

The final focused `-Pfull-suite` selection passed all 491 cases,
including the two underside directions, the [parked partner](../architecture/validation/levels/s3k-aiz1-sonic.md#parked-partner-after-a-timeout-16-december-2026)
and seven former exceptions in `TestTraceBinder`. The binder now
compares partner status even when movement matches. The table includes
diagnostics outside the ordinary report. An absent actor is excluded
from movement pairs. Slot equality and support identity remain separate
object-lifetime checks.

### Primary contact in the replay report

The live observer used a formatted context without routine or status.
The standalone path for Sonic 1 and 2 similarly reduced a complete
snapshot to a display string and a few fields. A temporary negative
control changed only comparison data after the step in Green Hill 1
and Emerald Hill 1. Changing routine by XOR 4 on row 200 and status by
XOR $20 on row 201 first produced no errors. Comparing the captured
state directly reported exactly the two errors on each replay. The
control is absent from ordinary runs. `LiveTraceComparatorTest` keeps
independent motion-identical cases for the two fields. No recorded
actor values feed the simulation.

### 2026-12-16 — Contact checks on the updated cartridge recordings

I merged `acc9650853` into the contact branch and tested `a5d00e844e`.
Standalone comparisons retain the complete actor with position fractions,
lives, routine, status and diagnostic context. The new movie and load
identities remain in force. All 485 focused cases passed without skips.
The queued `--suite trace-torture --forks 2 --fill-missing` sweep on each
revision passed 442 recordings and 3,275,269 rows, with eight skipped
profile cases in the first 1,034 and all 54 additional cases executed.
These totals include presentation comparisons. They are separate from
the direct ten-field sample counts above.

### Star-post bonus returns, 29 December 2026

On `bugfix/ai-aiz2-current-music`, after merging `69d743d8f5`, I ran
`python3 tools/testing/maven_queue.py -Dmse=off -Ptrace-replay -Dtest=TestS3kBonusRoundTripChain,TestS3kMegaRunChain,TestTraceRunBoundaryComparator test`.
At `cdf34d86a1`, three of 21 tests failed on `run_boundary.checkpoint`.
Pachinko first differed at BK2 frame 32700 (post 7), and both Mega runs at
10343 (post 3). The entry sample was zero in all 33 recorded bonus entries.

With the saved post restored in every zone, all 22 tests passed. The comparator
checks the [return sample](../architecture/designs/2026-11-03-segment-carried-run-state.md#last_star_post_hit)
and omits only the post check if the recording lacks that byte. The engine
uses its own checkpoint throughout. No follow-up remains for this comparison.

### 2026-12-30 — Player 1 in solo Knuckles and Tails recordings

[Issue #758](https://github.com/OpenGGF/OpenGGF/issues/758) covered 71 segments
that still called Player 1 `sonic`. TraceChaser `f2ef27b285` reads
`Player_mode`. Two complete captures of each of the three movies on
BizHawk 2.11 matched across all 666 files. All 853,401 interactions now name
the recorded player. The 469,705 corrected rows retained every other field.

On `next` at `b0a7c8a54c` I tested the fixture tree `b4bd452e792f` with
`tools/testing/maven_queue.py`. Both `--suite trace` and `-Ptrace-replay-r7`
passed. The `--suite trace-torture --forks 2 --fill-missing` sweeps before and
after the change both passed 442 fixtures and 3,275,269 compared rows.
There was no first divergence. All 542 attempts and eight skips matched.
The independent starts passed for all 263 cartridge segments, including
the 130 solo segments with interaction data. All 263 reports matched the
[replay from scratch](../guide/contributing/trace-v5-publication.md#candidate-root-java-replay)
byte for byte.

With stock BizHawk 2.11, `test.sh --jobs 4` gave the same 957 passes,
49 audio observer failures and seven skips on both inventories. The
outstanding failures belong to TraceChaser's audio tooling.
