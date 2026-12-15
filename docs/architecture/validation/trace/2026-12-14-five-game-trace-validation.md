# Five-game trace validation, December 2026

## What counts as a pass

The inventory covers Sonic 1, Sonic 2, Knuckles in Sonic 2, Sonic 3 & Knuckles
and Sonic CD. Each installed fixture is identified by its path relative to
`src/test/resources/traces`. A chain can stop before its last fixture, and
several tests can replay the same segment. A count of JUnit methods or the
sum of their frame counts answers a different question.

Run from the repository root with the verified inputs available.

```sh
python3 tools/testing/maven_queue.py --suite trace-torture --forks 2 --fill-missing
python3 tools/testing/summarize_trace_torture.py --reports target/trace-reports --require-complete --json target/trace-summary.json
python3 tools/testing/maven_queue.py -Dmse=off compile exec:java -Dexec.mainClass=com.openggf.tools.TraceWindowAuditTool -Dexec.args=target/trace-summary.json
```

The queue gives each sweep its own ID. The summary retains every error and
incomplete replay and counts each fixture's longest measured comparison once.
An isolated retry supplies evidence for a segment the chain never reached.
It cannot repair a failed transition. A dynamic art observation alone does
not establish coverage. A presentation bridge checks movie input and the
recorded queue and art axes over the bridge. Comparison counts exclude rows
outside the applicable comparison window. Report those counts separately
from the total number of rows present on disk.

In each cartridge chain the live special stage consumes the same movie
as the surrounding acts. The driver binds the active stage before each
step, then compares it after that step. The final step can change the
active provider. Looking it up a second time loses the last sample.
A standalone pass on a run member with no live comparison keeps that
member incomplete. The summary and the window audit both check this.
All 69 cartridge special stages in the runs passed both this check and
a separate replay. They count once. In scratch copies of three trace fixtures,
changing one comparison field failed the corresponding live check.
Sonic 1 reported `vel_x` at row 507, Sonic 2 reported `current_segment`
at row 502 and Blue Sphere reported `player_x` at row 507. The original
controllers produced the original gameplay in each case.

### State and graphics checks in special stages

A lag row can still change the art queue. Counting all compared rows
cannot tell us whether the stage itself was checked. Before combining
the results, both the live and dedicated replays require a field from
each expected stage sample. The regression control repeats one valid
sample and supplies matching art on the next row. The missing state
comparison still fails on that second row. Both the live and standalone
counts require at least one compared field on a row. A heartbeat that
checks an empty queue counts. An observation with no fields does not.

| Cartridge recording | Stages | Rows with any comparison | Required state samples | Other compared rows |
| --- | ---: | ---: | ---: | ---: |
| Sonic 1 runs | 7 | 24,929 | 24,438 | 491 |
| Sonic 2 runs | 9 | 61,970 | 34,236 | 27,734 |
| Sonic 2 direct start | 1 | 5,299 | 3,204 | 2,095 |
| Knuckles in Sonic 2 | 7 | 46,535 | 27,608 | 18,927 |
| Blue Sphere | 46 | 216,114 | 216,114 | 0 |
| Total | 70 | 354,847 | 305,600 | 49,247 |

These rows are already in the fleet count. A separate count from the
recorded poll flags, positions, routines and finish events gave the same
windows. In Sonic 1 the 154 observations during the initial fade check
stage globals. The 491 other rows include 486 lag rows and five partial
observations where the velocity change preceded the angle update.
The halfpipe checks begin after setup. The final pass checks the rings
still needed at its published observation, including a lag label. Art
checks extend through the recorded results. In Blue Sphere eight
interrupted draws expose a second timer sample on the following row.

### Movie and controller checks

The 20 run manifests describe 371 fixtures. The other 71 have independent
replays. The run movies have 2,519,580 input rows. There are 29,759 before
the first segments, 2,332,307 in segments, 116,260 between them and 41,254
after the final segments. Each segment starts at its declared offset.
There are 267 explicit transitions and 84 adjacent level pairs without a
separate transition record. Of those pairs, 21 belong to Sonic 1 and 63
to Sonic 3 & Knuckles. Each of the latter has a one-row gap.

Across the inventory, 51 BK2 paths resolve to 43 distinct SHA-256 hashes.
The input check compared all 3,294,650 stored controller samples in 427
fixtures with the corresponding movie rows. It uses each recorder's button
order and Start-bit policy. Eight Sonic 1 credits demos use the ROM's own
input for 4,303 rows. Seven CD title recordings have 6,961 rows without a
controller column. These counts describe input coverage. A row can supply
an input even when it has no gameplay comparison.


### From the first sweep to full coverage

The original sweep at `f77ffc8510` reported 1,012 tests, 7 failures,
15 errors and 10 skips. It could not prove coverage of every installed
fixture. The first sweep with per-fixture accounting found 365 passes, 74
failures and three incomplete replays. The second reached 396 passes, 45
failures and one incomplete replay. The third and fourth sweeps reached
412 and 420 passes respectively. Both covered all 442 fixtures. A failure
on a continuous run remains a failure even if each member passes alone.

## Comparison windows

The sixth sweep was the first to pass all 442 recordings. The window audit
read the installed recordings and found the same number of eligible rows
for each fixture. It checks each attempt, so a longer run cannot hide a
shorter comparison of the same kind.

| Game | Passed | Recorded rows | Compared rows | Outside the comparison |
| --- | ---: | ---: | ---: | ---: |
| Sonic 1 | 66 | 422,034 | 422,004 | 30 |
| Sonic 2 | 61 | 455,460 | 455,460 | 0 |
| Knuckles in Sonic 2 | 37 | 249,859 | 249,859 | 0 |
| Sonic 3 & Knuckles | 244 | 2,084,064 | 2,055,147 | 28,917 |
| Sonic CD | 34 | 94,497 | 92,799 | 1,698 |
| Total | 442 | 3,305,914 | 3,275,269 | 30,645 |

Sonic 1's two demo timers expire 28 and two rows before their recordings
end. Seven presentation bridges account for 5,369 of its compared rows.
S3K has 17,556 ordinary level rows and 5,120 bonus rows outside the
gameplay comparison phases. The sphere stages have 6,210 setup rows and
31 lag rows without a second flyaway sample. The CD stages have 1,698
rows without a gameplay step. Movie consumption still covers those rows.

Four bonus recordings had both chain and standalone results in the
full sweep. Running every cartridge entry separately extended that
check to all 33 bonus stages. Each standalone bonus replay ends on
the last row before departure from game mode 12. The continuous run
compares three more rows per stage, including the departure.

The fresh starts compared 1,864,297 rows in total. The other 230 entries
matched the lengths of their continuous comparisons exactly. We joined
the standalone results by recording path and ran `TraceWindowAuditTool`
again with both sets of attempts.
All 99 departure rows were present in the live results. The extra
replays add no rows to the fleet total.

## Native evidence

The source for the capture changes is
[TraceChaser PR 20](https://github.com/OpenGGF/TraceChaser/pull/20)
using BizHawk 2.11.
The input movies and the installed physics comparisons are the controls.
The following counts describe unmodified power-on movies and the native
physics payloads checked byte for byte after decompression.

| Movie | BK2 rows | Matching segments | Physics rows |
| --- | ---: | ---: | ---: |
| Sonic 2, Sonic and Tails | 259,590 | 35 | 239,476 |
| Sonic 2, Emerald Hill round trip | 22,819 | 6 | 21,474 |
| Sonic 2, level-select special stage | 8,053 | 1 | 5,299 |
| Knuckles in Sonic 2, all emeralds | 268,301 | 36 | 248,042 |
| S3K, Knuckles multibonus | 114,622 | 25 | 109,270 |
| S3K, Sonic and Tails | 539,492 | 63 | 514,619 |
| S3K, Knuckles Super | 434,417 | 67 | 409,630 |
| S3K, solo Tails | 499,820 | 70 | 484,206 |
| S3K, legacy Sonic and Tails | 466,334 | 15 | 465,378 |

### Sonic 2

The earlier 3,738-event experiment combined sprite assembly with animated
art and omitted the second level setup boundary. Independent review found
that the two playable slots and the pending sprite table both matter to
interrupt service. The final native run separates these boundaries on all
27 loads. It recorded 1,716 holds, 1,447 routine-zero services and 629
resumes, for **3,792 events**. The compressed companion has SHA-256
`26e7698d72a35303c31edcb78c8b799ef8e96b40eddc77c131047117be196c06`.

The 35 segment descriptors and 34 transitions match. The original BK2
has SHA-256
`e850798f882b8c580aad148bc97cb50f260cae1d336dd649fe2f4dfae6796aa5`.
The separate legacy `s2/special_stage` physics gzip header was normalized
for V5. Its compressed data and uncompressed physics are unchanged.

### Sonic 2 graphics queue clears

The native observer reported 38 transfers the cartridge discarded while
the older recordings marked them complete. Nineteen transfers were
discarded in gaps and nineteen in special stages.
In the gaps the native clear occurs one movie row before the earlier completion. The transfer IDs, owners, mapping
frames, request lists and ordering match. Retiring these requests on the
correct row also changes which transfers are outstanding on 708 rows.

| Recording | Gap discards | Stage discards | Changed auxiliary rows |
| --- | ---: | ---: | ---: |
| Sonic and Tails, all emeralds | 13 | 11 | 535 |
| Knuckles, all emeralds | 5 | 3 | 81 |
| Emerald Hill round trip | 1 | 3 | 107 |
| Level-select special stage | 0 | 2 | 1 |

The 15-file publication consists of three manifests, 11 compressed
auxiliary files and one load timing stream. The receipt's SHA-256 is
`57f00d0bb0e065ee3c81591e590b1e5abcc954b9c87cc98038f02f5dbf36c25b`.
The four captures agree with all 514,291 original physics rows across
78 segments. `TestDynamicArtTransferTrace` pins the files and logical
discard rows. For example, the first Emerald Hill halfpipe drops the
two Tails transfers in order at logical row 5214, published on row 5230.
Both the Java and native validators reject reversed discards.

The ninth sweep passed all 442 fixture comparisons but exposed an old
test for the level-select recording that still expected completion. At
`$5322` the game clears transfers 2976 and 2977 on row 5203. The recorder
publishes both discards on row 5219. The test checks both clocks and
rejects a pair of completions even when the ending queue is empty.

The Emerald Hill movie runs for 22,819 rows. Stopping at the historical
cut of 22,612 lost the sixth segment. Two full captures reproduced all
three load boundaries, including the final return. Without its timing
the last level clear fell on row 22633 instead of 22644. The native stream
records 428 events from row 9550 to 22756. `TestCommittedS2InitializationTimingFixture`
pins its bytes, operation counts and load ordinals.

The earlier [discard investigation](../../audits/2026-08-14-s2-dynamic-art-discard-handover.md)
identified why changing the reported phase alone could leave the wrong
tile on screen. The playable renderer now queues the requested mapping
during ordinary play, including when no trace is open. The DMA service
publishes the tiles. A fade without that service leaves the previous tile
resident. An offscreen control that allowed the old draw-time update read
red 160 instead of 96. The corrected test gets 96 before service, 160
after service, 96 after rewind and 96 after a discard.

The first queue snapshot kept renderer identities. Recreating the player
left the new renderer blank and sent pending work to the old one. This
failed all three Sonic 2 variants in `TestGroundedDetachNativeProfiles`.
The replacement renderer also drew zero in the pixel check. The queue
now snapshots the runtime slot and art owner. Rebinding restores the
resident tile at once. Pending writes still wait for service, and two
players using the same art keep independent banks.

`Level` (s2.asm:4857-4858) clears pending work before the title loop.
The native title path must perform that step too. Omitting it delayed
11 stock and five lock-on clears. The shipped `SpecialStage` path
(s2.asm:6590-6611) overruns shared RAM into the queue head. The explicit
write-pointer reset is inside the disabled fix. The player queue retires
the pending transfers without resetting its last requested mappings.
The results load clears after the last fade wait (s2.asm:6759-6761).
There is no recorded input to the DMA queue. The comparison observes
the engine's decisions. Halfpipe sprite composition uses its own ROM
tile mapping. This check does not establish pixel parity for that scene.

### Sonic 3 & Knuckles

The special-stage timing streams describe setup and the first wait.
The Gumball observer checks the position of a service relative to the seed
read. Neither observer supplies a computed clock, seed, gameplay value or
slot choice. See the [timing input contract](../../designs/2026-07-27-cross-game-hardware-timing-trace-contract.md).

* The multibonus movie reproduces 345 special-stage events. All 25
  existing segment hardware streams agree.
* Two fresh captures of Knuckles Super agree on 1,610 special-stage
  observations and 67 hardware streams. The initial 31-file correction
  restored 265 ordinal values, clearing 45 gaps and 33 duplicates. The
  remaining Launch Base failure exposed a separate recorder error.
  The replacement set covers 38 compressed streams. Its reviewed file
  receipt has SHA-256
  `d4e9f1f9dd8a5041d352fe02ec3274ac9095999a6278f902782b9a7dcf74382e`.
* Sonic and Tails reproduces 1,610 special-stage events. At Sky
  Sanctuary, two observations of the same interrupts agree on the four
  partial object passes at rows 2082, 2084, 3073 and 3075 of `hpz_2`.
  Each comparison observation contains the interrupted row and native
  return PC. Removing those four rows recovers the existing auxiliary
  payload byte for byte. A separate additional module hold in Marble
  Garden was unnecessary and was left out.
* Solo Tails reproduces 1,725 special-stage events. The new capture
  supplies the missing initialization timelines and observations of
  unserviced interrupts at 48 transitions. The input stream and old
  auxiliary character labels are preserved. In `hpz_2` two passes each
  across four interruptions were missing. The native pairs are 224/226,
  3950/3952, 5520/5522 and 6241/6243. The compressed auxiliary file has
  SHA-256 `22825531c2cc5581ab57fb7748a7cf06002251d9c7c715056476bc14a8a3ec09`.
  Removing those eight observations reproduces the old auxiliary bytes.
  The other 46 newly observed partial passes in the solo movie were
  outside the affected segments and were left out.

### Identical compressed art requests

In the Knuckles Super movie, Launch Base submitted two copies of the same
art at source `$015FDDC` for destination `$A5C0`. At movie row 228508 the
previous direct job retired. The active and waiting module requests
were both still present. The module count remained `$8100`, the active
source `$015FDDE` and the waiting source `$015FDDC`. The first completion
was at row 228509, when the count fell to `$0100` and the waiting source
cleared. The second was at 228512.

Matching a new queue head to the previous second entry alone fabricated
completion 418 at row 5729 of `lbz_2`. The recorder also checks the
current decompression, remaining module count, destination and previously
occupied tail. A pure append leaves the old prefix alone. A changed
waiting entry or a restarted multi-module job can prove genuine progress
even if the new head has the same address. A byte-identical replacement
with no observable change cannot prove a completion.

Two power-on captures with the corrected observer agree. Against the
first ordinal repair there is one removed completion and 425 subsequent
module ordinals change. Every other observed position, ordering boundary
and job fingerprint agrees. The capture changes through this point are
`344daf887b` and `0ef6250467`. The replay still has to submit both jobs
and produce its own completion sequence.

## Replay and engine changes

### Setup and transfer order

On stock REV01 the two setup boundaries are the block-map call in
`Level_TtlCard` (s2.asm:4937-4945) and the animated-art call after
`BuildSprites` in `Level_FromCheckpoint` (s2.asm:5007-5009). The load program
checks the ROM call sites. Roster assembly chooses which playable
routine occupies each slot. The initial sprite table can then be
published on a dry routine-zero interruption of `AniArt_Load`.
Treating both calls as a single operation hid this first transfer.
The lock-on program retains its own ROM paths.

Standalones and uninterrupted chains have different entry obligations.
Only standalone entry can import approved carried state. A transition
in a running movie must preserve the production owners that survive the
transition. Every installed hardware event still requires matching
production work or a matching suspended load. No timing record chooses
an object, submits a job or sets a player value.

### Checks beyond the first differing frame

* Special stages compare the clear timer on both sides of the interrupted
  flyaway and the speed, speed timer and animation frame. A scratch copy
  of solo Tails' seventh stage changed the timer at rows 3639 and 3640,
  then the other three fields. The original passed and the five edits
  gave exactly the five expected differences.
* Marble Garden's title exit must drain the pending enemy art before
  the boss requests its patterns. In Carnival Night, the teleporter has
  to submit the beam before the palette changes and wait for the module
  queue to finish (`loc_522C2`, sonic3k.asm:108092-108120).
  A decoded sheet alone lets the player leave early.
* In IceCap the stage transition moves a ring already following the
  lightning shield. Both its slot and its fractional motion survive.
  A separate native check followed ring 120 in slot 42 from movie row
  180909 to 187625. The coordinate shift at the act boundary is applied
  once. See `ICZ1BGE_Transition` (sonic3k.asm:110329-110360).
* Results and capsule buttons run in their physical object slots.
  Moving the start of results into the constructor changes which pose
  wins when a button also runs on the allocation pass. Folding a later
  button into its parent can hide the first push after control returns.

### Legacy complete run

The original 466,334-row Sonic and Tails movie has 15 installed standalone
segments. Two fresh captures match all 465,378 physics rows and all
14,003,559 auxiliary rows. At the first PreLevel observation of the Lava
Reef boss, `act3_flag` was `$FF`, `act3_ring_count` was 144 and
`act3_timer` was `$00041324`. Decoding its
three fields gives 4 minutes, 19 seconds and 36 frames. With zero time
the tally took 39 extra frames. The Death Egg bank held one ring and
`$00063035`. Both restores use the existing destination event. The
[carried-state contract](../../designs/2026-11-03-segment-carried-run-state.md)
gives the one-time eligibility and negative controls.

For an initialization stream extracted from a full movie, first establish
the recorded segment's origin, length, stage, act and movie identity. Keep
whole loads with the display clear and first phase present. Translate the
movie frame and load ordinal to standalone coordinates. Turning those
coordinates back into movie coordinates must reproduce **every** field
of the native rows in order. In `lrz_completerun`, observations 380412
through 380457 of load 10 become rows 38709 through 38754 of load 1
after removing the movie origin 341703. Both captures have the same 21
observations. Their compressed standalone SHA-256 is
`bdfc67f37399d79b35dd55c3f83fb58a98716c31e825bba0ee7b2ab3b3263046`.
The separate Lava Reef boss window has 79 observations.
Its compressed SHA-256 is
`b34276855bb739b4ccf04425846b943c2e00a0145d99d75f0e18ec9d56b4111e`.
The Death Egg transition at the end of `ssz_completerun` has 16 load
observations between rows 44103 and 44146. The compressed SHA-256 is
`40d16de1718d07216e4cb8b5644c904f27fdbfe807a0064aadc80a357b565845`.
There is no imported elapsed-time estimate.

Earlier in the same segment, an interrupt returned to `$4EA5E` during
the ordinary level loop. From movie row 453798 to 453799 the level counter
stayed at `$9620`, the interrupt count moved from `$EC62` to `$EC63` and
the lag count advanced from zero to one. A separate observation and the
full recapture at TraceChaser `f6b443d0bf` agree. Segment row 38437
therefore holds the pending module step. It supplies no queue entry or
completion. Removing that single event recovers the previous timing
stream exactly.

The boulder cutscene creates the second controller lock at movie row
379636. The native object stays in slot 9 at `loc_863D6` while Tails
lands, falls and returns. The first difference in logical input came at
segment row 37955. The CPU steered Tails, then the later object cleared
the pad. Clearing the pad before movement would lose the native change
of $18 in X speed. Releasing the lock with flight left $18 visible as
input after movement. Keep the two lifetimes separate and let the later
object clear only the logical word.

The producer at `f6b443d0bf` recorded the revised timing. The validator
at `def77611e8` also checks compressed interstitial timing, rejects
duplicate plain and compressed copies, and checks the new return address
against its ordinary loop constraints.

The consumer pins [TraceChaser PR 20](https://github.com/OpenGGF/TraceChaser/pull/20)
at `24fc9d4b31`. The last change also checks FIFO order on graphics
discards. The observation sites are unchanged.
With the same external fixtures, cartridges and BizHawk 2.11 installation,
`bizhawk-headless/test.sh --jobs 4` passed 952 checks, failed 49 and skipped
seven. At `aa55b4b55a` the counts were 927, 60 and seven. All 14 additional
checks passed. Eleven existing checks recovered after the harness used the
explicit roots, archived credits observations, current multibonus paths,
admission record and native input poll order. The 49 remaining failures
are audio checks. Each failure and skip matched the base after accounting
for the checkout and the SHA-256 of each build's own executable. All 204
source checks, the repository and history checks and V5 conformance passed.

### Collision and object lifetimes

* A revealed monitor has a new visible ID and keeps its original slot.
  `loc_83760` (sonic3k.asm:176171-176183) replaces its routine in place.
  A search for the visible box in the layout lost the hidden marker.
  `Obj_MonitorSpawnIcon` (sonic3k.asm:40707-40711) uses the retained
  respawn address. The regression test moves the revealed box over a
  second monitor and breaks it before and after rewind. Only the marker
  is remembered. The old path failed the first break.
  `Obj_CNZWaterLevelCorkFloor` (sonic3k.asm:134087-134096) allocates a
  separate child with no respawn address. Breaking that child writes
  no placement bit. Twelve independent replays had five missing-placement
  warnings before these corrections and none afterwards.

* The fifth sweep passed 441 fixtures. In the older Sonic and Tails
  Launch Base movie, a left-moving bolt reached X `$4440` at row 42732.
  The native trail began at `$445E`. Placing it at `$4422` sent it past
  the camera early and freed an explosion slot. The trail draws through
  its animation callback, and the bolt retires on its next dispatch.
  The ring spilled into slot 33 at row 43129 now reaches `$4447,$06F4`
  at row 43215 and is collected two rows later, matching the capture.
* At Sky Sanctuary, the resumable load used to place three objects before
  the arrival controller. `SSZ1_ScreenInit` and `SSZ1_BackgroundInit`
  reserve the controller and clouds before `Load_Sprites`. In the solo
  Tails movie, ring 28 reaches `$0787,$0CA4` at the second pickup.
  Both the independent start and the continuous run reach that pickup.

* Launch Base runs the defeated boss's explosion emitter in a child slot.
  It follows the parent and samples the random generator only after a
  successful allocation. The death sequence made 43 calls over 128
  frames. The previous fixed-position emitter stopped at 41. A separate
  extra pair of draws in Sonic and Tails came from an underwater CPU
  partner already in the death fall. The partner's native air countdown
  stayed at $0030. After the correction the attack starts at X $44A0.
* A Lightning Shield's attracted ring, a released boss projectile and a
  retyped enemy can each retain their slot after the source object changes
  state. Record the first allocator mismatch. A later ring collection can
  have the correct overlap and still execute on the wrong side of damage.
* In the Death Egg gravity rooms the vertical probe must follow the
  current gravity direction. A flipped Spikebonker at Y $0588 placed its
  mace pivot at $0574. Placing it at $059C instead hit the player. The
  later mismatches in that replay were consequences of the earlier hit.

### Late campaign checks

* On the second Lava Reef wall ride, a new Sonic mapping holds the
  partner's ride for one pass. At row 33707 Sonic changes from `$DF` to
  `$E0` while Tails keeps X `$2240`. Advancing both players took Tails
  to `$2235`. The shipped `sub_4255E` has the same second-rider bug as
  the corkscrew. In the solo Tails movie, a different wall at X `$22D0`
  reads only the Sonic and Knuckles power flag. Running into it as
  Super Tails stops the player at `$22B5`. The standard spin check
  still applies.
* An offscreen EggRobo waiting at `($1720,$0E20)` had yet to reach
  `Sprite_CheckDeleteTouch`. Including it with zero collision flags
  changed which bird chased the animal releaser in slot 9 at movie
  row 439934. The earlier target selection matters even after that
  enemy has gone. In the native run the second bird hits Mecha Sonic
  at row 441535 and the boss enters its defeat sequence on row 441536.
* In solo Tails' `lrz_3` the second collapsing bridge took the rider
  during row 12042. On the next row the expiring wave on the first
  bridge still released Tails. This changed Y from the expected `$06F1`
  to `$06F0`. The native transfer clears the old bridge's standing bit.
  The wave checks ownership again when it releases a rider
  (`Check_CollapsePlayerRelease`, sonic3k.asm:45394-45399).
* The older Lava Reef movie first differed on row 36744 after the
  wall ride was corrected. Sonic was 23 pixels to the left of the
  flame nozzle. The side collision argument implied a 16-pixel half-width
  for the top. The landing routine reads `width_pixels` again and accepts
  the full 24 pixels (`loc_1E154`, sonic3k.asm:41651-41661). Missing that
  landing put Sonic at Y `$0518` instead of `$0514`.
* The plane in Knuckles' ending changes its motion on the return trip.
  The old swing speed and acceleration gave Y `$450` at movie row 420462
  where the original gave `$451`. The plane keeps its Y fraction and
  calls `sub_6001E` (sonic3k.asm:127082-127088) to start a new swing.
  This checks the moving ending before the title screen handoff.

### Starting a chain member independently

Use the [standalone selection](../../../guide/contributing/trace-replay.md#verifying-the-installed-fleet)
after a completed sweep. It selects 263 gameplay entries. Sonic 1 has 23,
Sonic 2 has 32, Knuckles in Sonic 2 has 29 and Sonic 3 & Knuckles has 179.
These are additional launch checks of existing recordings. They add no
fixtures or frames to the fleet totals.

The Sonic 1 run records some segment identities only in its manifest.
Match the directory, movie, game, zone, act, offset and length before
opening the movie. A missing index never grants permission to import
game state. The tests reject the wrong directory and a changed offset.

Both Sonic 2 movies return from seven special stages. In Emerald Hill,
entering at the recorded position alone left the player at Y `$03F0`
instead of `$03E9`. Restoring the authored post runs the title sequence.
Chemical Plant still diverged at frame 595. Knuckles had taken the wrong
collision path, giving Y `$05DA` and angle `$0C` instead of `$05DC` and
`$0A`. The original `state_snapshot` labels the first slot `sonic`.
Using that slot at entry restores `$0E0F`. All 14 returns passed together.

In Sky Sanctuary the native fly-by transforms in place and retires at
frame 7280. Respawning it on return requested its art at frame 220 and
displaced later requests. In Angel Island an extra intro on a checkpoint
return displaced three enemy art requests before the fire sequence.
On a death, the standalone driver lets the game loop request its own
restart. The fade runs for 22 ticks before the reload. No position or
timer is corrected during play.

Solo Tails broke a rock at `$1918,$044C` on frame 6158 of the third
Angel Island segment. Its first fragment was still alive at the transition.
The ROM clears the slot's respawn bit in that case. Treating every break as
permanent removed the rock on return and lost push contact on frame 101.
The independent replay passed after checking the original slot's removal.

The independent check passed all 263 entries. The last three failures
were two Angel Island returns and a Knuckles in Sonic 2 death. The
[carried-state contract](../../designs/2026-11-03-segment-carried-run-state.md)
specifies the entry checks. None runs during a continuous handoff.

Four Angel Island returns load Act 2 terrain while the saved display
still identifies Act 1. The multibonus run selected the first bank.
The other three selected the second. Without the saved act, Knuckles
missed the water at row 1169 and ran at `$0438` instead of `$021C`.
The multibonus run first differed at row 105 on the X fraction. Use
the matching post and destination before the water and camera setup.

Aquatic Ruin post 1 saved seven rings. Knuckles had ten before the death
and seven after it. The restart requires the matching native post and
transition. Stock Sonic 2 starts at zero. Of 15 entries with a recorded
post, two already carried the placement selector. Thirteen fresh native
metadata records supplied the missing selector. Their 45,756 physics
rows match byte for byte. The selector receipt's SHA-256 is
`80012b35e4ef17744374bbb342566ad4ee1c26338d225c595c98409bf817be62`.

### Sonic CD ring restoration

On the Quartz Quadrant continuation the first ring at `$0090,$0270` had
the level's own placement at creation. After restore its position and
placement ID still matched but its Java identity had changed. Each call
to `isCollected` fell back to a linear search. The focused continuation
and two stage replays logged 6,758 such searches. Rebinding the group
with the shared rewind placement indices brought that count to zero.
The three overlapping-ring control preserves the second ring's collected
bit when two legacy placements are equal and the third has an explicit ID.

### Reproducing the checks

The tests ran on `207efc9db2` with Java 25. The comparison base was
`831ee6dc39`. Use the same verified cartridge and disc inputs in both
checkouts and set `-Dsoniccd.media.root` for the regional disc tests.
The test queue used `agent-run` with separate report directories for
each run.

| Check | Observed result |
| --- | --- |
| Full sweep and window audit | 442 fixtures, zero missing or incomplete replays and zero comparator errors or warnings. |
| Standalone cartridge entries | 263 passed, no skips. |
| Canonical trace profile | 970 tests, five optional skips. All 92 required replays passed and 283 reports passed validation. |
| Opt-in tests | Six passed with the five optional cases enabled, including the July baseline check. |
| `--suite all --forks 2` | 19,221 main tests with four skips. All 774 guards and 13 translation checks passed. |
| `--suite all --forks 2 --no-roms` | 19,176 main tests with 53 skips. All 774 guards and 13 translation checks passed. |
| TraceChaser V5 validation | Passed with frame-keyed auxiliary data required. |

The sweep ran 1,025 tests with five optional skips. It then ran 54
independent checks to complete coverage of the special stages.
The same 442 recordings passed before and after excluding empty
observations from both counters. Every attempt had the same length and
result. The report validator checked 548 files from the sweep and 263
from the independent starts. One extra diagnostic stops at the first
production step to check that the Knuckles patch is active. Its zero-row
report supplies no coverage. The complete invocation of that segment
compared 3,180 rows.

The main suite and guard checks retained every baseline case, accounting
for the test renames and the new checkpoint expectation. The skipped
identities and reasons matched the base with and without media.
The skip classifier found no required or unexplained skips on the
media-enabled suites. Translation gap warnings matched the base in
all 19 locales. The V5 check used the exact trace tree in `207efc9db2`.

The repository citation scan found 1,788 stale, missing-file or
out-of-range references, three fewer than on develop. The staged
citation check passed.

```sh
python3 tools/testing/summarize_trace_torture.py --reports target/trace-reports --require-complete --cold-list target/trace-cold.list
python3 tools/testing/maven_queue.py --suite segment --segment @target/trace-cold.list
python3 tools/tracechaser/traces/validate_trace_v5.py src/test/resources/traces --require-frame-keyed-auxiliary
```

For the five opt-in cases, keep the reports from the full sweep. Run
the benchmarks on an otherwise idle host. The queue handles scheduling.

```sh
python3 tools/testing/maven_queue.py -Dmse=off -Ptrace-replay \
  -Dtest=TestTraceBaselineRegression,TestTraceRunActivePayloadPerformance,TestTraceRunDescriptorPlanningPerformance,TestTraceDataAuxSchemaPerformance \
  -Dtrace.baseline.enabled=true -Dopenggf.trace.auxSchemaBenchmark=true \
  -Dopenggf.trace.segmentDescriptorBenchmark=true -Dopenggf.trace.activePayloadBenchmark=true test
```

Use a clean report directory for the canonical profile.

```sh
python3 tools/testing/maven_queue.py --suite trace --forks 2
python3 tools/testing/assert_release_trace_coverage.py
python3 tools/testing/validate-trace-reports.py --root target/trace-reports --fail-on-warnings --warning-context develop-blocking --require-clean-profile special-stage --require-clean-logical-key s2_special_stage_0 --require-clean-lane s2-0
```

### Scope of the results

The Sonic CD inventory combines the two installed disc stages with the
recorded runs. The canonical-stage check requires the movie, metadata,
physics, auxiliary and VInt files before dispatching the usual replay.
Run coverage follows the movie cursor across ordinary stages and special
programs. The optional Quartz Quadrant controls still require their own
media. The skip classifier identifies the two canonical invocations by
their parameterized names and still requires the disc to be absent.

The results describe these movies, stage entries and recorded transitions.
They make no claim about unrecorded routes, other regions, all character
combinations, graphics outside the comparison axes or release readiness.
