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

## Archived entries still linked from live docs

Other documents link to these entries by heading. Each heading is kept
unchanged so those links resolve, with a one-line summary. The full entry is
at the given line of the pinned ledger. Do not add new entries to this
section.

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
