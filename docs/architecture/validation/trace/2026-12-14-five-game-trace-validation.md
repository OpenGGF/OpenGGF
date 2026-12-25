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
recorded queue and art axes over the bridge. The summary checks that
the preceding special stage exited into this level and its gameplay
counter never advanced after the first sample. Both checks require the
installed special stage to match the run, movie, stage index, offset and
recorded length. They check the return against the same movie. The Java
audit also validates the manifest and the replay policy for those rows.
Labelling all 3,710 rows of the first
Emerald Hill segment as presentation used to pass both checks. They
now reject that result and the same substitution on the gameplay return.
Report the number of compared rows separately from the total on disk.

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

### Position fractions

A whole-pixel match can hide a change on the next input. The
standalone player comparison now receives both low words from
the live position. The regression moves each word by one unit
while the whole coordinates stay fixed. Both differences fail.
In the Sonic 2 halfpipe, compare `ss_x_sub` and `ss_y_sub`
as unsigned words for each player in the same object pass as
the integer coordinates. The stage check reports a one-unit
difference for either player, including a change from zero.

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
check to all 33 bonus stages. At the time, each standalone bonus replay
ended on the last row before departure from game mode 12. The continuous
run compared three more rows per stage, including the departure.

The fresh starts compared 1,864,297 rows in total. The other 230 entries
matched the lengths of their continuous comparisons exactly. We joined
the standalone results by recording path and ran `TraceWindowAuditTool`
again with both sets of attempts.
The continuous runs covered the 99 departure rows. Each had a lead
observation. Three also had a partner, giving 102 actor comparisons. The extra
replays add no rows to the fleet total.

### Bonus exit review, 17 December 2026

The original standalone totals above predate #849. The recorder can
observe the reload bit on the final playable update. `LevelLoop`
(sonic3k.asm:7916-7928) increments the level counter and processes the
objects before checking for a restart. `Level` (sonic3k.asm:7536-7537)
then sets bit 7 of the game mode.

On all 33 installed bonus exits, the raw frame and 16-bit level counter
each advanced by one on the transition to `0x8C`. The next observation
held the level counter. The standalone checks compared 62,461 rows.
Continuous play compared 62,527, including two more updates per exit.
The fleet still counts each recording once.

The old window audit stopped before the final update. On Gumball it
expected 1,277 rows from a replay that compared 1,278. The audit now
counts the departure only for a contiguous, full level update at the
reload boundary with a single counter step. It rejects both a missing
update and an extra one. The tests also cover counter wrap, a hold, a
counter jump, a missing physical row and a change of mode without a
reload.

## Native evidence

The first capture used [TraceChaser PR 20](https://github.com/OpenGGF/TraceChaser/pull/20).
The follow-up captured with BizHawk 2.11 at `4f073ba2f5`.
[TraceChaser PR 21](https://github.com/OpenGGF/TraceChaser/pull/21)
merged at `f2ef27b285`. The last change at `1781cb8653` corrected
source citations. The two recorder builds differed in 72 bytes of
build identifiers. The executable instructions were identical.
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
| S3K, Angel Island through Hydrocity | 21,309 | 1 | 20,798 |
| S3K, Carnival Night | 45,597 | 1 | 42,253 |
| S3K, Marble Garden | 38,818 | 1 | 35,912 |
| S3K, Sky Sanctuary standalone window | 398,719 | 1 | 1,998 |

### What the recapture verifies

The first sweep to pass all 442 fixtures included files assembled from parts of two
recordings. They left out interrupt observations where playback was
already passing. That result could not establish that replay accepts
the full recording. The follow-up used all 322 installed windows from
these 13 movies, including 2,598,355 physics rows. The Sky Sanctuary
composite repeats 11 earlier windows. Only its 1,998-row destination
belongs to that recording in the installed set. The other 120 fixtures
served as controls.

Across the 263 independent starts, 130 level entries changed their
Player 1 label. Of the 57 with a shield, 30 carried lightning. The earlier
reader missed the renamed shield. Eleven Knuckles and seven Tails
entries then failed. Twelve first
diverged on a ring count and six failed during loading. The corrected
reader passed all 18 with the full recordings. It preserves the first
slot and accepts a renamed player only for a matching solo team.

The remaining four differences were in raw queue observations at
Angel Island, Hydrocity, Marble Garden and Hidden Palace. Resolving the
first two also restored the continuous Sonic and Tails prefix through
the Hydrocity capsule.

For each movie, the same TraceChaser executable ran twice with
`--compress-threshold 0`. Its SHA-256 was
`454de392a56d20e986602b9fa550337ceace386bd8dfa90ad9ee7d2d4f374eee`.
All 1,284 files matched across the two runs, including 261 compressed
timing streams. The repeat inventory SHA-256 was
`f786fbc115d35d7922e5de74c1699c8969fbce14603b97070c7e8d5501747eea`.
The 333 native windows include 11 duplicate prefix windows. Counting
those windows gives 2,994,123 physics rows. In a separate comparison
against the earlier recorder, all 261 timing streams agreed after
decompression and the remaining 1,023 files were identical.
The recorder compresses even empty hardware streams and checks that
they decode to the original bytes. A control on the previous writer
left both a populated segment and an empty interstitial stream plain.
The updated writer passed all 14 compression tests.

Two held object scans still failed on the complete recordings.
After the recorder change at `4f073ba2f5`, all nine S3K movies ran twice
with executable SHA-256
`6107168cd91c49a2ab438b2c812d94248786ac5c447abc6db28e515d4e5a6861`.
The two runs matched on all 1,044 files. Against the earlier capture
1,042 files were unchanged, including the 255 physics streams and all
255 auxiliary streams. The two remaining hardware streams each gained
one native hold. No completion, frame index or comparison value moved.
The full before and after inventory and the two changed native lines
had these SHA-256 digests.

| Evidence | SHA-256 |
| --- | --- |
| All nine S3K movies, both captures | `a22e3ee67591f8ae7fddb33a4aff9ed0c5db71c46a94008fe8555afeffc37892` |
| Added holds with local and movie row, return address and line hash | `4d0f1cc67d2e1ab64fb2f60457878ae42d2ef9ed7fe9d00291078f2889c016f9` |

The four Sonic 2 and lock-on movies use the same recorder code as the
first pass. The combined V5 validation used the unchanged Sonic 2 and
lock-on outputs and the second set of S3K captures.

An independent review checked the raw observations, the emitting code
at `4f073ba2f5` and the file list on 16 December. The user authorised
that exact set after replay. Against the trace tree
`15bda219c9d6dd0f065f954608f50b442262683e` the change replaces 213
files, adds 17 and removes 35. Sixteen plain streams moved to native
gzip. Nineteen excerpts gave way to the complete movie timeline.
The 13 checkpoint records comprise eight Knuckles in Sonic 2 entries
and five stock Sonic 2 entries. All 15 files in the approved Sonic 2
correction stayed byte-identical. No movie or physics value changed.

| Check | SHA-256 |
| --- | --- |
| Approved path list with old and new file hashes | `7912db589531c4b47dad9b357e36e5136a448ab39066fb2f04c13a7c23b86531` |
| Inventory of the complete V5 tree | `7ae96a9c77bb9b47791d9cea12170fd858a6b78fbf6557ba67f71a7ed4954e39` |
| File aggregates from the V5 inventory | `e13b9561ac90b9b21a321c44b401806ce9377f0567518895fb380f42c6e2c22b` |
| Combined change against the original recordings | `e72c9f61a0c74f47c036604456f74ed7ee4bb17fba413b02ff3d1c7f76276596` |

The independent interrupt check joined each physical event back
to the recorded member. All 108 partial passes and all eight module
holds matched. Both Marble Garden holds at `$1AB04` are present.
The complete recapture and the proposed installation each passed
the full fleet and all 263 independent starts. The installer compared
the approved digest, original file hashes and complete inventory
before changing the checkout. It then checked the staged paths and
bytes against the same inventory. The installed Git tree for
`src/test/resources/traces` is `d85d0a7d6abf0470da31d780dd8f25a353844beb`.
An independent read of the old and new Git objects verified all
265 paths against the approved digests. Of the 230 files added or
replaced, 229 match a complete native file byte for byte. The other
file is the publication inventory.

The publication unit is a complete recorder file. Keep all observations
for each changed timing stream. Keep the matching full metadata and
auxiliary stream together for new interrupt observations and the
queue retirement exposed by the complete replay.
Retain the complete legacy run's entry banks and use its unmodified
movie timeline. Leave unrelated recordings and their historical dates
alone. This rule does not depend on whether a replay passes. The only
non-recorder file among the changed trace files is the existing
`hardware-timing-publication.tsv` inventory.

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

The user approved 15 files on 15 December 2026. All 15 still match
that receipt byte for byte. The set contains three manifests, 11 compressed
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

* The multibonus movie reproduces 345 special-stage events and all 25
  segment hardware streams. Its 22 transition records now cover 4,434
  gap rows. Seven had no interrupt service. All seven were lag rows at
  54270–54271, 70586–70587 and 106099–106101. All earlier fields match.
* Knuckles Super has 1,610 special-stage observations and 67 hardware
  streams. The first 31-file correction restored 265 ordinal values,
  clearing 45 gaps and 33 duplicates. The remaining Launch Base failure
  exposed a separate recorder error. On 15 December 2026 the user
  approved the replacement set of 38 streams after replay checks.
  Its receipt was
  `d4e9f1f9dd8a5041d352fe02ec3274ac9095999a6278f902782b9a7dcf74382e`.
  The final publication uses the native compressor. Each of the 38
  uncompressed payloads has the original approved hash. The compressed
  file digests are covered by the 16 December approval above.
* Sonic and Tails has 1,610 special-stage events and 14 interrupted
  object passes. Four of those passes are at rows 2082, 2084, 3073 and
  3075 in `hpz_2`.
* Solo Tails has 1,725 special-stage events, 48 transition records and
  54 interrupted passes. There are 36 in `mgz_3`, ten in `hpz` and eight
  in `hpz_2`. The eight frame numbers are 224, 226, 3950, 3952, 5520,
  5522, 6241 and 6243. The eight native lines, including their LF
  terminators, have SHA-256
  `ee706432b19b5282c9157ce8dd59c03ad472d18cda0ffd83d516a196aea16563`.

The audit found 86 additional interrupted passes. Beyond the 46 solo
Tails passes there were 22 in legacy Marble Garden, 16 in the legacy
Hidden Palace window and two in the Sky Sanctuary composite. Both
omitted LevelLoop module holds return at `loc_1AB04`
(sonic3k.asm:36024-36034). Those are Sonic and Tails Marble Garden at
local row 24858, movie row 125754, and legacy Marble Garden at local
row 36674, movie row 95327. Neither observation supplies a queue job.

Use [the interrupt check](../../../../tools/traces/check_s3k_interrupts.py)
to compare a complete movie against its installed run or standalone
windows. It checks the physical window and physics before comparing
each row, return PC and native line digest. A recorded hold may defer
the module step only across the observed interrupt.

### The last direct queue slot during retirement

The new queue stream for `aiz_5` in the Sonic and Tails emerald run
contains 14,350 observations over 7,175 rows. The prefix replay at
`51f16a1db9` reported three errors on local row 6119, movie row 52551.
The recording still showed one slot, with the sign bit clear and the
cursors at `$15BAB9` and `$FFFFD240`. The engine had retired that slot.

`Obj_LevelResults` selects the results art (sonic3k.asm:62576-62593).
The original `ArtKosM_ResultsSONIC` archive is at `$15B95C` in the
locked-on cartridge. The direct decompressor starts after the two-byte
header. Consuming `$15B` bytes and writing `$240` bytes to `$FFFFD000`
reproduces both cursors. Direct job 143 finishes on row 6119. Module 96
completes on the next row.

Solo Tails shows the same two writes with the sign bit still set.
At local row 4814 of `hcz_6`, movie row 87346, the cursors are
`$391B2E` and `$FFFFE000`. The cartridge file matches
`ArtKosM_HCZGeyserVert` at `$391394`. Starting two bytes in, direct
job 293 reads 1,944 bytes and writes 4,096 bytes. Parent 201
completes on the following row. Its destination is `$6D60`, tile
`$36B` at `HCZEndBossGeyser_LoadArt` (sonic3k.asm:141615-141619).
The same archive at `HCZWaterWall_Vertical_QueueArt` goes to tile
`$500` (sonic3k.asm:65157-65160). The fingerprint distinguishes them.

`Process_Kos_Queue_EndReached` writes both addresses, clears the sign
bit and then decrements the count (sonic3k.asm:2970-2975). The native
timing observer recognizes the retired job by both end cursors. The
queue observation preserves the count at the frame boundary.

Reading the registers after advancing the same movie inputs put Angel
Island at `$1CE0` with count `$0001` and Hydrocity at `$1CDA` with count
`$8001`. These are the count decrement and the instruction clearing the
sign bit. The saved caller was `$651C` in both cases. Both counts were
zero on the next sample. The diagnostic read the existing callbacks
and frame-end state in scratch. Neither return address enters replay.

`LoadQueueComparisonProjection` can describe that last slot from the
sole unclaimed direct job after production has retired it. The pre-loop
edge must be on this row and match the ordinal and fingerprint. Both
calculated cursors must match. The comparison uses the point immediately
before the decrement, after the sign bit clears. The two raw sign bits
remain in the recordings. A different cursor, queued entry, row or job
still fails comparison. No input is supplied to gameplay.

### Object work before the module queue

Five held iterations in the fresh queue recordings started with no
direct child and exposed one on the next row with the same module
parent. Three had a recorded module hold. Only two lacked one. These
were the last two failing standalone starts. The original completion
edges and every queue observation remain in place.

| Movie row at interrupt | Member and held row | Saved return | Module source | First direct completion |
| --- | --- | --- | --- | --- |
| 125743 | Marble Garden 24847 | `$1AB0C` | `$3CA8B4` | 331 on row 24855 |
| 454202 | Hidden Palace 5282 | `$18B3E` | `$17B180` | 1126 on row 5287 |

The movie is the Sonic and Tails emerald run. In both observations,
the scan in `LevelLoop` (sonic3k.asm:7926-7935) had started. The call
to the module queue in `Level_NotLRZ` (sonic3k.asm:7937-7940) had
yet to run. VInt entered
with routine zero. The return address came from its exception frame,
before the register save. The program counter at the preceding
frame boundary was different in both cases.

* Marble Garden ended the preceding row at `$1AB04`. The interrupt
  returns to the final RTS at `locret_1AB0C`. The caller resumes at
  `$6540`, just after `Process_Sprites`.
* Hidden Palace ended its row in `Draw_Sprite` at `$1ABD2`
  (sonic3k.asm:36175-36183). The interrupt returns to
  `Obj_DashDust` (sonic3k.asm:33994-33998). Its caller resumes at
  `loc_1AB04` in the slot scan (sonic3k.asm:36024-36035).
  The next return is `$6540`.

In each case the direct queue count was zero at the interrupt and one
on return from the module call. At the next sample it was `$8001`.
The level counter held while VInt and lag advanced once. The observer
requires the live object scan at all three accepted object locations,
including `$1AB04`. It rejects an inactive scan, a completed module
step and the adjacent unaudited locations. The loader also checks the
row clocks. The engine sees only a pending step across one interrupt.
The timing record contains no object or graphics job.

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
segments. Two fresh captures agree on 465,378 physics rows and
14,003,559 auxiliary rows. The old fixtures had 14,000,426 auxiliary
rows. The recorder added 3,095 ring observations and 38 interrupted
passes. At the first PreLevel observation of the Lava
Reef boss, `act3_flag` was `$FF`, `act3_ring_count` was 144 and
`act3_timer` was `$00041324`. Decoding its
three fields gives 4 minutes, 19 seconds and 36 frames. With zero time
the tally took 39 extra frames. The Death Egg bank held one ring and
`$00063035`. Both restores use the existing destination event. The
[carried-state contract](../../designs/2026-11-03-segment-carried-run-state.md)
gives the one-time eligibility and negative controls.

The shared movie owns all 632 initialization events. The compressed
file has SHA-256
`cc0113dbb092cf3029d92ef49fa34446e293c36acfeb1a683388261430c87e47`.
After checking the metadata, attached movie, cartridge and frame bounds,
the loader translates the offsets and ordinals in memory. The 15 levels
contain 573 events. The other 59 fall in gaps. Recovery of the original
movie coordinates reproduces the native rows with every field intact.
The old three excerpts held only 116 events. For example, the 21
observations on movie rows 380412 to 380457 of load 10 fall on rows
38709 to 38754 of load 1 in `lrz_completerun`. The Lava Reef boss has
79 observations. The transition at the end of `ssz_completerun`
has 16 between rows 44103 and 44146.

In the named runs, 15 of the 16 older level excerpts duplicated the
movie. The last one, solo Tails `hpz22`, had 52 events instead of 53.
On movie row 417880, local row 12955, the native load resumes phase 5
before holding phase 6. Both phases are `initial_objects`.
`Obj_GumballMachine` sets up the object before it reads the clock
(sonic3k.asm:127458-127466). The old excerpt held before setup.
The movie preserves the position of that interrupt relative to the
clock read. No seed or measured counter enters the engine.

In `ssz_completerun` an interrupt returned to `$4EA5E` during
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

The first producer at `f6b443d0bf` recorded the revised timing. The validator
at `def77611e8` also checks compressed interstitial timing, rejects
duplicate plain and compressed copies, and checks the new return address
against its ordinary loop constraints.

The consumer pins the merged recorder at `f2ef27b285`. It checks graphics
discard order and each special-stage
load against its recorded visit. A timed run must name a movie and each
visit must name the same movie. A wider manifest range cannot extend
the indexed physics rows of the visit. Standalone V5 samples can still
start at a nonzero frame. A different archive can replace
the last Kosinski module between samples. The recorder now checks the
new header and count before retiring the old head. After a mode change,
a second replacement can precede the delayed queue clear. The clear
discards outstanding work without issuing a completion.
With the same external fixtures, cartridges and BizHawk 2.11 installation,
`bizhawk-headless/test.sh --jobs 4` passed 957 checks, failed 49 and skipped
seven. The merged PR 20 source passed 952, failed the same 49 and
skipped the same seven. At `aa55b4b55a` the counts were 927, 60 and
seven. All 19 additional checks passed. Eleven existing checks recovered
after the harness used the
explicit roots, archived credits observations, current multibonus paths,
admission record and native input poll order. The 49 remaining failures
are audio checks. Each failure and skip matched the base after accounting
for the checkout and the SHA-256 of each build's own executable. All 208
source checks, the repository and history checks and V5 conformance passed.

### The older movie as one continuous run

The 15 level folders were recorded as independent entries. To test
handoffs, the native recorder also ran the original BK2 in scratch
with `--run-id s3k-complete-sonic-tails --initialization-timing
--load-queue-state --compress-threshold 0`. The BK2 SHA-256 was
`82eabfbc65e33c160ce209baa1ca3f967cb677fe22350bc100625d8c41a8e1bf`.
The run manifest SHA-256 was
`87a4f84c35ce316ff3baca3a848e45aa2cdd2b92818c9186b2465ab762d8b5ec`.
[The probe](../../../../src/test/java/com/openggf/tests/trace/runs/S3kNativeRunProbe.java)
uses the complete campaign assertions with that manifest and movie.
Its optional log samples the running engine after a step. It cannot
change the input, clocks or comparison results.

Three failures separated the causes.

1. On `99786869cf`, Angel Island finished all 26,228 recorded rows.
   Input 27169 was still inside the load. Asking for its completion
   receipt before stepping that row failed. The first Hydrocity row
   is input 27170. Admission waits for that offset and still requires
   the actual receipt. A denial there cannot consume the first row.
2. The first Start press in Hydrocity left input 50681 selected.
   Servicing that input again tried to close the same interrupt twice.
   Each completed pause wait must publish one poll. The visual driver
   already does this after production. A rejected or duplicate wait
   cannot publish a poll.
3. Advancing the input alone paused the level one iteration early.
   The interrupt counter matched, but the level froze at 23441.
   Tails first drifted on input 52696 and Sonic on 52722. The player
   died before input 53379. Applying the previous Start edge left
   all the other controls on the selected poll and stopped that drift.

`LevelLoop` (sonic3k.asm:7916-7921) calls `Pause_Game` before its wait.
Pause_Main sees the completed poll and Pause_Loop requests VInt_10
(sonic3k.asm:1557-1575). During a level this reaches VInt_8
(sonic3k.asm:719-725). Poll_Controllers replaces the pressed bits
(sonic3k.asm:1324-1329). Pause_ChkStart releases the wait before the
next ordinary poll (sonic3k.asm:1603-1617). An action pressed during
the wait must not become a new jump at resume.

The corrected run spent 1,967 input rows paused, 50682 through 52648.
The recorded and engine level counters held at 23442 throughout.
The native initialization stream also distinguishes three waits with
no interrupt at 58649–58651 from the following serviced gap at 58652.
The engine keeps its own clock through the next load.

The movie reached input 466333. Each of the 15 reports matched the
number of comparisons from the corresponding independent replay.
The 465,378 recorded rows yielded 460,938 comparisons. All 14 gaps
passed. The extra run does not increase the installed fixture count.

As a separate check, the post-step log had the same interrupt count
as the native movie on all 465,378 recorded rows. Outside pending loads
the ring count and all ten movement fields matched on 463,715 rows
for Sonic. These include the two coordinates and their fractional
words, both speeds, ground speed, angle, airborne and rolling state.
Tails matched on all 462,996 of those rows where he was present. The 719-row ending has no sidekick. These checks
use a different window from the main comparator and add no rows to it.

For the independent player check, point `RUN` to this native run
and `MOVIE` to the original BK2. Write the poll log to a new file
outside the checkout. The [offline comparison](../../../../tools/traces/compare_s3k_run_polls.py)
requires the whole movie window, including one pending poll per
handoff and the terminal input.

```sh
python3 tools/testing/maven_queue.py -Dmse=off -Ptrace-replay -Dtest=S3kNativeRunProbe \
  -Dopenggf.probe.run="$RUN" -Dopenggf.probe.movie="$MOVIE" \
  -Dopenggf.probe.polls="$POLLS" test
python3 tools/traces/compare_s3k_run_polls.py "$RUN" "$POLLS"
```

### Moving rings in the continuous movie

The comparison reads the cartridge’s object slots after each movie
input. The engine observation is taken after a complete object pass,
before the usual player comparison. A moving ring is in routine 2.
Each sample contains its slot, both position words, both fractions and
both velocities. No nearest-neighbour search or re-pairing is allowed.
For a second check, match the unique launch velocities at each loss
and follow those slots until either ring leaves routine 2, a new loss
occurs or the observation window ends.

All 81 damage spills matched at creation, including 1,271 new slots.
The 1,300 pairs include rings still moving from a previous spill.
None of these trajectories split or ended on only one side. Across all
460,938 compared steps, **224,503 of 224,503 moving-ring samples**
matched at the end of the same level step. This includes rings from
capsules. The last discrepancy was a capsule ring in Flying Battery.
It bounced at input 255900. A damage ring has a cleared height byte.
The capsule loads height 8 from `ObjDat3_89E9C`
(sonic3k.asm:187253-187263,187391-187395). Clearing it hid the sprite
one pass early and skipped a floor correction of 30 pixels.

Comparing the completed engine step directly with the first physical
input of each step gives a different result. **224,495 samples match
and eight differ on seven inputs.** A second native observation logged
the call and return of the object pass in `LevelLoop`
(sonic3k.asm:7922-7927) and the interrupted address at `VInt`
(sonic3k.asm:532-536). All seven passes returned
on the next input with the level counter unchanged.

| First input | Native interruption | Rings still waiting to move |
| --- | --- | --- |
| 96236, 96238, 96242, 96246, 96250 | Marble Garden scaler at `$2499A`, `$24936`, `$24764`, `$247A8`, `$247C0` | Slot 17 |
| 96254 | Slot 15 returns from `sub_246DA` to `$246CA` in `loc_2469A` (sonic3k.asm:49552-49555) | Slot 17 |
| 213088 | Mushroom Hill at `loc_1AB04`, slot 70 (sonic3k.asm:36024-36035) | Slots 71 and 72 |

Only the first five observations have a `partial_object_pass` record.
The scaler caller has already left the recorded block at the sixth
interrupt. The seventh occurs in the ordinary slot walk. The engine
finishes a pass atomically. No partial ring states were imported or
added to the recordings. The literal-input comparison still reports
those seven rows.

Across **all physical inputs**, including repeated steps, 230,234
of 230,242 moving-ring samples match. These are the same eight
differences shown above. They disappear by the end of the pass.

Use the same poll log for the [moving-ring check](../../../../tools/traces/compare_s3k_run_rings.py).
Run the [independent observer](https://github.com/OpenGGF/OpenGGF/blob/fdf9f9aee44ccc19a13112ded5ee54e235e8e190/tools/bizhawk/MovieEndpointProbe.cs)
on the original cartridge and BK2 with the movement and ring outputs
enabled. Keep its standard output and compressed ring file together.
The check verifies the cartridge, movie and ring identities and
requires every input, including those with no moving rings.
It exits with a failure for any physical difference.

```sh
python3 tools/traces/compare_s3k_run_rings.py "$POLLS" "$MOVIE" "$ENDPOINT_LOG" "$RING_CSV_GZ"
```

The fixes follow object allocation, dispatch and removal in the ROM.

* `Load_Sprites` runs before the player slots in `LevelLoop`
  (sonic3k.asm:7922-7927). Reserve two-axis placements there, then
  keep the existing player and object passes. Loading after the
  player had taken a spill slot reversed the order in Mushroom Hill.
* `CreateChild6_Simple` searches above the emitter
  (sonic3k.asm:177210-177225). This matters for the Mushroom Hill
  switch, the Marble Garden pilot and the IceCap boss’s lower jets.
  Children and projectiles also have their own deletion passes. For
  instance, `loc_3C756` still draws the Flying Battery missile after
  its launcher leaves the placement range (sonic3k.asm:80362-80378).
* `loc_1A68C` reuses the spill owner. The later children copy its
  integer position (sonic3k.asm:35594-35599,35614-35624). Displacing
  the owner at a lava contact must happen before those copies.
  The reverse-gravity floor search mirrors the ordinate before
  translating to the second plane. It can regress one block on
  overlap. See `RingCheckFloorDist_ReverseGravity` (sonic3k.asm:20447-20459),
  `Ring_FindFloor` (sonic3k.asm:19405-19415) and `loc_F470` (sonic3k.asm:19497-19502).

The six separate Mushroom Hill release-route comparisons are outside
this movie. Repeating their observations with these changes gave the
same values as `d39dffefeb` on every engine row. The paired route
still has one extra ring at input 15363. The release audit tracks that
separate discrepancy.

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
post, two already carried the placement selector. Eight Knuckles in
Sonic 2 entries and five stock Sonic 2 entries had only the post and
selector added to older recordings. Their full native metadata now
replaces those edits. All 45,756 physics rows still agree.

Player 1 is the first `interact_state` on row zero. The old S3K writer
always called this slot `sonic`. The current writer labels a solo Tails
or Knuckles by character. The old reader missed the lightning shield
on the renamed row. Check the first slot against the recorded team.
A sidekick row cannot supply a shield.

The previous camera at a cold start is unavailable. The earlier physics
and checkpoint records have only integer X coordinates. A cold entry
can recover the inherited low word once from the native PreLevel long.
With a live camera at `$12340400`, applying the same import produced
`$1234DDC0`. The production start and a recorded load prefix must keep
`$12340400`. The cold start retains its own integer coordinate and any
scroll it performed. See the [entry rules](../../designs/2026-11-03-segment-carried-run-state.md).

### Knuckles in Sonic 2 on a clean checkout

The first run used worktree links to the local cartridges. A checkout
without those links at `34b3e0ade3` exposed a second configuration
reset during special-stage setup. Both lock-on team tests and seven
special-stage starts failed even with a verified `kis2.rom.path`.
The test harness now binds the same verified cartridge catalogue after
that reset, through replay of the inherited prefix and stage creation.
Production still resolves the team. The two tests, all seven starts
and two stock Sonic 2 controls passed in the checkout without links.
The five Sonic CD stage tests also ran with the local media root.

### Sonic CD ring restoration

On the Quartz Quadrant continuation the first ring at `$0090,$0270` had
the level's own placement at creation. After restore its position and
placement ID still matched but its Java identity had changed. Each call
to `isCollected` fell back to a linear search. The focused continuation
and two stage replays logged 6,758 such searches. Rebinding the group
with the shared rewind placement indices brought that count to zero.
The three overlapping-ring control preserves the second ring's collected
bit when two legacy placements are equal and the third has an explicit ID.

### Visual playback through the production game loop

[The cartridge probe](../../../../src/test/java/com/openggf/tests/trace/runs/CartridgeVisualRunProbe.java)
starts the same launcher as the trace picker. It uses a display-free
harness and stops on the first comparison error. It checks the final
segment and the shared movie cursor. This exercises title cards,
results, fades, bonus exits and the graphics ledger. It does not check
the output pixels. The nine paths below are separate from the fleet
count. A cursor at movie exhaustion stays on the last input.

| Run | Segments | First input after the final segment | Final cursor |
| --- | ---: | ---: | ---: |
| Sonic 1, Green Hill and maze | 3 | 8,861 | 9,092 |
| Sonic 1, all emeralds | 34 | 214,158 | 225,100 |
| Sonic 2, Emerald Hill and halfpipe | 6 | 22,818 | 22,818 |
| Sonic 2, all emeralds | 35 | 245,021 | 245,022 |
| Knuckles in Sonic 2 | 36 | 253,736 | 253,737 |
| S3K, Knuckles multibonus | 25 | 114,621 | 114,621 |
| S3K, Knuckles Super | 67 | 433,942 | 434,416 |
| S3K, Sonic and Tails | 63 | 539,166 | 539,491 |
| S3K, solo Tails | 70 | 499,678 | 499,819 |

On `831ee6dc39` and `e5b841a86c` the Angel Island plane intro filled
the module queue after 64 inputs. Solo Tails failed while binding title
art. Forcing a fresh transition boundary still filled the queue and
left six differences on the first solo row. The launcher now declares
the same entry provenance as headless replay and asks the level whether
it requested a title. The plane entrance can skip the locked wait
(`loc_6248`, sonic3k.asm:7731-7740 and `loc_62B6`, sonic3k.asm:7762-7769).

A bonus request can be consumed in the iteration that raises it. The
launcher observes its type and input at that point. The return can
start a title while the bonus segment still owns the row. Recognition
requires a stage exit, the saved destination and the matching completed
load (`loc_61076`, sonic3k.asm:127808-127819). During a held act
change the destination can already be visible at the old generation.
Report the pending production load before checking ownership. The
matching completion still has to increment that generation exactly once.
On timed level changes and death restarts, both drivers use the first
pending row of that same load. They record it before comparing it with
the transition window.

The interstitial lag and interrupt records end immediately before the
destination’s first input. Aligning them to the source’s last rendered
frame shifted the clock. An interrupt can be masked only on a lag row.
A completed return load can have consumed zero gameplay inputs. The
return clock counts the inputs already consumed.

Sonic 1 can request the Scrap Brain 2 exit in the last player pass
(`Sonic_LevelBound`, _incObj/01 Sonic.asm:1109-1119). A gap still
has to dispatch that request. In Sonic 2, restoring the players during
a resumed title load cleared both control locks. Holding Right then
moved the player and submitted extra graphics before the title exit.
`Level` installs the locks after the players and keeps them through
the exit loop (s2.asm:4945-4951,5060-5078). The last death countdown
sets `Level_Inactive_flag` inside `RunObjects`. The next wait is
already part of the fade (`Obj01_Gone` and `Level_MainLoop`,
s2.asm:38346-38353,5095-5097,4764-4769,3370-3382). Deferring the branch
by one iteration missed initialization at input 221674 in the stock
movie and 93073 with Knuckles.

In both long Sonic 2 movies the recorder sees a final graphics
submission on the mode change out of Death Egg and stops. See
[the capture loop](../../../../tools/tracechaser/bizhawk-headless/src/Recording/S2RunCaptureRunner.cs#L352-L366).
Closing the comparison with the last physics row lost that submission
and its outstanding fingerprint. Both drivers now run the additional
input through production and compare the terminal ledger. The recorded
extent says where to stop checking. It supplies no graphics work.
Neither manifest declares a final movie mode. The unrecorded remainder
of each BK2 is outside this check. A declared endpoint still requires
the whole movie tail and its final mode.

### Held platforms and title cards

The first full suite against `d39dffefeb` caught seven regressions
outside the recorded routes. All five failing Boss Rush runs drew
the IceCap monitor with zero pixels of supporting ledge. Waiting for
the normal offscreen placeholder was correct in an act. A held runway
platform never runs that routine. The mount now prepares its intact
pose once for contact and rendering, without advancing the path or
spawning a child. Ordinary level placements still wait.

The title lookup asked the module for a provider twice when it
returned none. Reuse the entry’s provider for framing. Also keep
the pause poll and previous Start edge internal to the engine.
The Mod API signature check caught both methods before publication.
The creator interface and signature file stay unchanged.

The source checks caught two further issues. New public functions on
the annotated managers would have changed the creator-facing Java
declarations. The input and frame helpers now own those calls. The
existing method and class size limits still apply.

The broad-catch check fingerprints the guarded code as well as the
handler. Both launcher blocks changed. I checked their failure paths
before updating their fingerprints. A failed launch aborts the
session, closes the payload and reports the primary failure to the
trace picker. A fatal error still propagates. Neither path can continue
with substitute gameplay. Removed the exception handler around the
Hydrocity blade’s explosion allocation. Exhausted slots are an ordinary
allocation result. A construction failure must reach the caller.

### Entry positions in the complete recordings

The startup test still expected the old fallback to the metadata
centre at seven level starts. Each PreLevel sample identifies the
start table with the Act 3 flag clear. The test now requires a native
load at all seven entries and rejects a position override, an early
ground snap and any copy of player state from row zero.

The test also used to filter the auxiliary stream to save memory.
That discarded Marble Garden’s `partial_object_pass` at row 36,193
while retaining the capability that requires it. The policy test now
uses the regular replay loader. The two deliberate metadata conflicts
still run on separate temporary copies.

### Hidden Palace art across a segment boundary

`Obj_HPZSSEntryControl` queues the small emeralds, then the teleporter
(sonic3k.asm:197849-197855). The
[standalone check](../../../../src/test/java/com/openggf/tests/trace/S3kHpzEntryArtHandoff.java)
pins the identities of those two jobs. To reproduce them, inspect the
moduled Kosinski streams on the locked-on cartridge. Include the length
word and the terminator in the compressed size. Multiply each tile
number by 32 to obtain the destination in bytes.

| Job | ROM source | Compressed bytes | Destination | Output bytes | Modules |
| --- | ---: | ---: | ---: | ---: | ---: |
| Small emeralds | `$1759AC` | 237 | `$9580` | 256 | 1 |
| Teleporter | `$17588A` | 281 | `$9100` | 1,088 | 1 |

Encoding those fields with `KOS_MODULE_QUEUE` and `kosinski_moduled`
in [the submission format](../../../../src/main/java/com/openggf/game/timing/HardwareSubmissionFingerprint.java)
reproduced both hashes without reading a trace. I found the same
consecutive module jobs seven times in the Knuckles Super movie
and six times in the Sonic and Tails movie. At the start of
`dez23_2` they have ordinals 456 and 457 in the first movie and
387 and 388 in the second.

A standalone segment may end with these jobs pending only when the
immediate successor owns both completions in order, the movie windows
meet the handoff rule and there is no intervening timing work.
The check also requires two matching exportable production submissions.
It cannot service either job. Continuous playback retires them in
the next segment.

### Reproducing the checks

The base for this rerun was `d39dffefeb`. The main suite ran 19,334
cases with four optional skips. Its ROM-free counterpart ran 19,126
with 715 skips. Both passed 774 guards and 13 catalogue tests. The
same 19 locales had translation gaps on the base. The audio allocation
check measured 72 bytes on the first ROM-free run of the base. It
measured zero on a rerun of that commit and on the changed code.

The canonical profile ran 979 cases, executed all 92 required replays
and produced 283 reports. The full sweep ran 1,034 cases and a further
54 single-segment cases. It produced 548 reports. Each profile skipped
the same five opt-in checks. A separate run of the four classes
passed all six cases, including those five.

All 263 standalone starts passed without skips. Their report owners
matched the test IDs and paths in the full sweep. After the main suite
I changed only the startup policy test, the visual test harness and
its lifecycle test. I reran both trace profiles and verified that the
engine and recording trees stayed identical. I also compared all 1,729
installed files, including all 54 movies, with the scratch set that
passed before installation. The paths and bytes matched exactly.

In a separate scratch copy of each S3K run I removed the final line
feed from `hardware_timing_interstitial.jsonl` after decompression.
All four launches recorded the expected error. Three reached the
title-card handoff. The plane entrance skipped that wait. On this
path the headless harness still took a step after the picker had
received the error and the launcher had closed the session. The
resulting input exception hid the file error.

Both visual and complete-audio checks now read the launch result
before stepping. The two lifecycle tests failed on the extra call
and passed after the change. All four malformed runs then stopped
with the original file diagnostic. The installed companions stayed
byte-identical.

The production launcher completed the nine cartridge runs in
2,338,013 iterations across 339 segments. Running the earlier
Sonic and Tails movie independently produced a byte-identical
poll log. The strict ring check repeated the eight differences
above. It still exits with failure for the physical samples.

Use Java 25, the verified cartridges and the disc. Supply
`-Dsoniccd.media.root` for the regional media. The Linux queue uses
`agent-run`. Keep one report directory per sweep, including its coverage
index.

```sh
python3 tools/testing/maven_queue.py --suite all --forks 2 -Dsoniccd.media.root="$MEDIA"
python3 tools/testing/maven_queue.py --suite all --forks 2 --no-roms
python3 tools/testing/maven_queue.py -Dmse=off -Ptrace-replay -Dtest=CartridgeVisualRunProbe test
```

Run the full sweep at the top of this record before generating the
standalone list and validating the installed recordings.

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
