# Release trace baseline review, 16 December 2026

The September reference needs Java 21. Release now uses Java 25, checks
six cartridge images and the USA disc, and selects a different set of
replays. The [halfpipe and handoff review](#review-of-halfpipe-returns-and-the-angel-island-handoff)
sets the reference to `415196705e86149aa9a5080ed9ce0595e1e88c4d`.
A new pin never certifies a later candidate.

## From September to the first December reference

I ran the canonical `-Ptrace-replay` profile at
`1f61f5746743938963113ea87ec561027e1569a4` with its own Java 21
and again at `d39dffefeb218c82620634a65cee683ecaf6a468` with Java 25. Both used
`python3 tools/testing/maven_queue.py -Dmse=off -Ptrace-replay test`
with the current launcher, surfaceless EGL and all seven verified files.
Both checkouts had the local `kis2.gen` filename available. A host with only
the path property needs a separate boot check.

| Evidence | September | First December run |
| --- | ---: | ---: |
| Installed trace directories | 399 | 442 |
| Java files under `tests/trace` | 355 | 205 |
| Surefire suites on disk | 164 | 157 |
| Executions reported by Maven | 852 | 968 |
| Distinct class and test names in XML | 850 | 968 |
| Failures | 7 | 0 |
| Errors | 0 | 0 |
| Skips | 6 | 8 |

The September log records the nested Slots Sonic and Tails segment 1
three times. Its report contains one result. Count the two extra
executions once each in the Maven total and only one identity in the map.
The old run is diagnostic. Neither its seven failures nor the overwritten
reports justify exceptions in the candidate collector.

Of the 819 identities retained, 806 passed on both sides, four optional
measurements still skipped, both deferred bonus round trips ran and passed,
and all seven previous failures passed. The seven were

- `TestS1CompleteEmeraldRunChain.ghz1ToScrapBrainAcrossEverySpecialStage`
- `TestS2CompleteEmeraldRunChain.ehz1ToDeathEggAcrossEverySpecialStage`
- `TestS2EhzHalfpipeRoundTripChain.ehzHalfpipeRoundTrip`
- `TestS3kSonicTailsCompleteEmeraldRunChain.aiz1ToDoomsdayCollectingEverySevenEmeralds`
- `TestS3kAizTraceReplay.replayMatchesTrace`
- `TestS3kReplayReferenceClosureIntegration.replayMatchesTrace`
- `TestTraceRunReplayWalkerControlFlow.metadataOnlySpecialStagePlanRejectsNonContiguousStoredRows`

All 31 removed names previously passed. The replacements change the scope.

| Retired checks | Where to verify the behaviour now |
| --- | --- |
| 19 S1 complete-run wrappers | The installed `*_completerun` directories still cover three acts in each of six zones and Final Zone. Use the full fleet or the segment localizer. |
| Eight S2 segment wrappers | Check EHZ 1 and 2, CPZ 1 and 2 and ARZ 1 on the emerald chain, plus the EHZ 1 halfpipe return. Use the full fleet to exercise the individual segments removed in `f8b0adedae`. |
| MTZ 1 twin stomper | `086a7052c3` checks the live surface at 1268 instead of the pre-move surface at 1267. |
| S1 closure guard | `6d5c41e4b7` requires S1 inside the closure guard. |
| S3K moving partner | `c5cf568312` checks a complete walk dispatch when the mapping repeats. |
| S2 special-stage finish | `207efc9db2` separates setup and queue clearing from results service. The fade must preserve both pending transfers. |

The 149 additions include 145 passes, the opt-in July baseline and three
external R52B controls. The first December run selected 144 policy reports,
including the two disc suites. Both installed CD stage replays and
the 27 CD chain checks ran. The collector owned 283 trace reports.

## Input review

With rename detection off, 425 fixture files were added, 198 removed and
416 edited. Counting directories that contain `metadata.json` gives a
different view of the change.

| Game | Old | Added | Retired | Current |
| --- | ---: | ---: | ---: | ---: |
| S1 | 67 | 0 | 1 | 66 |
| S2 | 60 | 1 | 0 | 61 |
| KiS2 | 0 | 37 | 0 | 37 |
| S3K | 272 | 1 | 29 | 244 |
| CD | 0 | 34 | 0 | 34 |

The [duplicate review](../audits/2026-11-06-trace-coverage-deduplication.md)
maps the 30 removed directories to retained data. The two new stock
directories are the EHZ 2 halfpipe continuation and the Sky Sanctuary
cold entry. Git similarity connects multibonus HCZ metadata to Sky
Sanctuary. Those are different routes. Changes inside retained directories
still affect the fixture digest.

## December inventory after the continuous capture update

The initial proposal used `a5f5d0d50fe4647b08f292aa60c2eb510b2c9ba0`.
It includes the complete capture update from develop, the contact fixes,
both Death Egg controls and the optional physical slot probe. This commit
remains in the PR history so the original comparison can be reproduced.

I ran the full `-Ptrace-replay` profile with seven verified media files
at each revision below. Each run used Java 25 and its own output
directory. I checked test identity, outcome, fixture digest, selected
classes and the contents of all 283 owned reports.

| Revision | Java sources under `tests/trace` | Test identities | Skipped | Failed or errored |
| --- | ---: | ---: | ---: | ---: |
| First December reference `d39dffefeb` | 205 | 968 | 8 | 0 |
| Develop after #819 `acc9650853` | 207 | 977 | 8 | 0 |
| Contact and movement #795 `ea06214c77` | 207 | 977 | 8 | 0 |
| First combined run `8ded9fe151` | 207 | 977 | 8 | 0 |
| First probe revision `73a2d61830` | 209 | 977 | 8 | 0 |
| Proposed reference `a5f5d0d50f` | 209 | 977 | 8 | 0 |

* Between the first two rows, 17 files under the trace root were added,
  35 removed and 213 changed, with rename detection off. The
  [native capture record](trace/2026-12-14-five-game-trace-validation.md)
  describes those replacements. All 968 shared test identities retained
  their outcomes. The nine new ones passed. They cover controller latches
  during pause, gap and bonus transitions, contained launch failures and
  unsigned special-stage fractions. Two probes for continuous runs entered
  the source inventory.
* Eight S2 special-stage reports gained both fractions for each player.
  Three S1 and 21 S2 level reports gained both lead fractions. The LBZ2
  report removed the unresolved Act 3 bank diagnostic. Its placement and
  ring-history limits remain. No other report changed.
* The contact changes made seven previously ignored sidekick status
  differences errors. I checked the seven old tests against their
  replacements and kept the 970 unchanged identities and outcomes.
  The same 24 level reports also gained `routine` and `status_byte`.
  The previously measured fields and values still agree.
* The first combined run contained the Chainspike control from #827.
  The comparator still rejected the larger rehearsal because the
  original Death Egg comparison from #804 adds a separate source,
  `TestS3kDezColdRoutes.java`. The slot probe repair from #828 adds
  `TestSlotOccupancyProbe.java`. Both enter the source inventory.
  Neither changes the selection for this profile. Run those controls
  separately with `-Pfull-suite -Dtest=TestS3kDezColdRoutes,TestSlotOccupancyProbe`.
* I repeated the profile after the optional slot observer learned to
  describe controllers without a placement. The first observer stopped
  on IceCap's palette controller when I enabled it across the fleet.
  The corrected observer accepts both dump formats and leaves gameplay
  state alone. I checked it separately with the observer enabled. All
  442 fixtures completed, including IceCap.

At the proposed reference the fixture digest is
`8d421354477af443efe5cc7fca02a563ed1200e71a034abd1341b9bc37a92a68`.
The 157 suite executions, 977 test outcomes and 283 reports match
`ea06214c77`. I retained the inventory check that rejected the first
attempt. The reference is distinct from the commit updating the pin.

The first pilot after the update rejected a missing Hydrocity timing
file before it could run the level. The recorder had compressed the
companion. The SHA-256 of the original file at `d39dffefeb` and the
decoded file at `acc9650853` is
`f055e4863d0048dd5143d353ad5946544a09da9d14325fe0fdf113a3d002a811`.
The route list now names the installed gzip file. The fixture test
runs preflight against the checked-in files as well as the synthetic
tree. The gate still requires all ten inputs and 26 test identities.

## Review after the December merge queue

I replayed the previous reference `a5f5d0d50f` and the merged
`develop` commit `2e18695232737979c8fc9627f4b63d283626eaf4` in separate
clean checkouts with Java 25 and the same seven verified media files.
The existing comparator rejected the changed inventory. I compared the
test identities, outcomes and reports before moving the pin.

| Revision | Trace sources | Test identities | Executions | Skipped | Failures or errors |
| --- | ---: | ---: | ---: | ---: | ---: |
| `a5f5d0d50f` | 209 | 977 | 979 | 8 | 0 |
| `2e18695232` | 211 | 988 | 990 | 8 | 0 |

All 976 shared identities kept their outcomes, including the eight
classified skips. The 12 new identities passed. Adding the segment
selection suite raised the suite count from 157 to 158.

- #849 replaced the sparse-frame bonus boundary test with nine cases.
  They check the last represented update and reject a departure inferred
  from a later row. Two segment-selection tests distinguish an ordinary
  exit from a bridge with no independent gameplay.
- #845 added a negative control for the Sonic CD ring comparison.
- `TestTraceSegmentSelection.java` and `RingSlotAudit.java` account for
  the two additions under `tests/trace`. The fixture digest is unchanged.

Both runs produced the same 283 report paths. Of those, 280 matched
exactly. The `scd_ppz1` and `scd_qqz1` reports now compare `rings`.
Neither reported any errors. The `s3k_slots1` report compares 5,260
updates, one more than before. Row 5,265 has the reload bit set (`0x8C`).
It is contiguous with the preceding row, advances the gameplay counter
by one and represents a full level frame. The following hold stays
outside the comparison. The extra row produced no error or warning.

Both coverage checks ran all 92 cartridge cases. Replay coverage rose
from 95 of 98 to 96 of 99 with the extra ring control. The same three
optional native Sonic CD cases skipped in each selection. The comparison
rules and the release requirements are unchanged. Keep the new reference
in the candidate's history and compare the candidate itself before
publication.

## Review of halfpipe returns and the Angel Island handoff

On 17 December 2026 I compared `2e18695232737979c8fc9627f4b63d283626eaf4`
with `415196705e86149aa9a5080ed9ce0595e1e88c4d` using Java 25, all seven
verified media files and the same release collector. The comparison
stopped on six new checks. I reviewed each one before changing the pin.

- Two Sonic 2 returns check the ring shortfall at the finish and the
  live emerald count. A loss must preserve the count. A win adds one.
- Three controls reject a missing finish event, a late event and a
  duplicate. The only valid observation is the rise of the flag, which
  can fall on a lag row after the logical finish.
- The Angel Island recording ends with four jobs pending during the
  Hydrocity load. Only that recording uses its dedicated terminal
  checks. A copy with the same name and metadata must still drain
  the queue.

The six additions passed. All 988 existing test results matched,
including the eight classified skips. Maven reported 996 executions,
up from 990. The XML contained 994 distinct test identities. Both runs
reported 158 suites. The inventory of 211 source paths, the fixture
digest and all 283 trace reports matched.

Both runs covered 96 of 99 replay cases, including all 92 cartridge
cases. The three optional native Sonic CD cases still lacked the R52B recording.
The reference includes the revised checks from #885 and #897. The
candidate must pass the same comparison against this ancestor.

## Requalification

Run the [private checks](../../project/release-publishing.md#media-on-the-private-fixture-runner)
against the committed release candidate and a distinct ancestor. Keep
the baseline and candidate clean and separate. Use the candidate's
`compare_release_traces.py` for both. Check the start marker before running
Maven, collect each exit, log and report set, run
`assert_release_trace_coverage.py` in each checkout and compare both exact
commit IDs. Missing reports, changed inputs, changed names or outcomes
require investigation. In particular, a correction that renames a test
can require another baseline review even if both builds pass.

Run `python3 tools/testing/maven_queue.py --suite trace-torture --forks 2 --fill-missing`
separately. Confirm every installed directory has a complete replay.
A canonical profile result alone cannot replace the individual segment
evidence. Keep the [route pilot](../../project/release-publishing.md#local-exact-candidate-rom-qualification),
full suite, guards, skip audit and continuous campaign checks separate.
