# Release trace baseline review, 16 December 2026

The September reference needs Java 21. Release now uses Java 25, checks
six cartridge images and the USA disc, and selects a different set of
replays. This change proposes `d39dffefeb218c82620634a65cee683ecaf6a468`
as the reference for the current inventory. Review the change before using
it to qualify a release. A new pin never certifies a later candidate.

## What changed

I ran the canonical `-Ptrace-replay` profile at
`1f61f5746743938963113ea87ec561027e1569a4` with its own Java 21
and again at the proposed reference with Java 25. Both used
`python3 tools/testing/maven_queue.py -Dmse=off -Ptrace-replay test`
with the current launcher, surfaceless EGL and all seven verified files.
Both checkouts had the local `kis2.gen` filename available. A host with only
the path property needs a separate boot check.

| Evidence | September | Proposed |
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
external R52B controls. The latest run selected 144 policy reports,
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
