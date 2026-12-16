# December 25 beta follow-up

The December 25 beta is going ahead. The remaining work focuses on
playability, save integrity and dependable release checks. The [initial audit](2026-12-15-develop-release-readiness.md)
records what failed on earlier revisions. Use the [review list](#changes-in-review)
for the branches that address those findings.

## What needs attention first

1. **Protect normal play.** Retest the fresh Mushroom Hill routes after
   the pulley, foliage and capsule changes are together. In a development
   build Tails missed the handle at input 25,488, caught it a frame
   later and died on input 29,034. The earlier combination `a8c91da07b` passed the same three
   routes. Exact movement on the recorded route alone missed this problem.
2. **Keep the review history intact.** Review the gameplay changes and
   their regressions together. Preserve the commit used as the reference
   by [#796](https://github.com/OpenGGF/OpenGGF/pull/796).
   Repeat the full checks on the selected source after integration.
3. **Qualify the bits that players receive.** Exercise fresh install,
   upgrade, old saves, controller, audio and window behaviour on the
   target systems. Rebuild the public mod kit with the selected API.
   Verify race submission against the service that will be available.
   The [publication guide](../../project/release-publishing.md) covers
   package and download verification.

Both remotes pointed to `fdb640574c` on 16 December. This already
includes [#819](https://github.com/OpenGGF/OpenGGF/pull/819) and
the jump sound change in [#853](https://github.com/OpenGGF/OpenGGF/pull/853).
A passing result on a local combination applies to the named inputs
and source content. The review list is separate from the contents of
the branch. No promotion, version tag or public upload is implied.

## What the recordings establish

The stock sweep after #819 passed all 442 installed recordings.
Before that change the stock sweep passed 435. The seven failures
involved standalone lock-on special stages. Retaining lock-on identity
in the earlier diagnostic explained the difference. The new reader
also recognises the producer's solo character labels on entry. The
carried state rules remain in the
[entry contract](../designs/2026-11-03-segment-carried-run-state.md).
Only an authorised standalone entry can import that state. An ongoing
run keeps the state it produced.

On the local combination `6449a3b9e5`, the queued
`--suite trace-torture --forks 2 --fill-missing` sweep passed all
442 recordings. Of 3,275,269 comparisons, 5,369 cover presentation.
A separate observer compared live actors from the 323 ordinary
cartridge segments against the recorded values. Its counts include
the second player when present and repeated states. The ten fields
were centre X and Y, both fractions, X and Y velocity, ground speed,
angle, airborne and rolling. Angle is one byte. Routine and status
were checked separately.

| Start | Lead samples | Partner samples | Differences in motion, routine or status |
| --- | ---: | ---: | ---: |
| Recorded suite | 2,809,532 | 1,295,752 | 0 |
| 263 independent cartridge starts | 1,858,191 | 578,099 | 0 |

Do not add the two rows together. The independent starts repeat much of
the same play. Empty slots, S1 demos, CD, special stages and presentation
rows are outside those movement counts. The separate observations of
[continuous play](#a-run-through-the-handoffs) cover the gap between
fresh starts and an actual campaign.

### A run through the handoffs

The older Sonic and Tails run reached the last input of its 466,334-input
movie. Fourteen loads and 1,967 paused inputs kept their positions in
the movie. The comparison matched 463,715 lead and 462,996 partner
observations. All 224,503 moving-ring observations agreed at the end
of their gameplay updates. Eight snapshots at seven physical interrupts
still differed while the cartridge was partway through its object pass.
Keep the literal comparison. The pause result supersedes the stop in
Hydrocity and the difference at input 75,166 described in the first audit.

For the AIZ end-to-end recording use
`-Ptrace-replay -Dtest=TestS3kAizTraceReplay#replayMatchesTrace`.
The generic segment runner left four submissions unresolved near the end.
The dedicated replay owns the extra work after the last poll. The
independent movie check covered 20,798 inputs from the armed state.
The input and the state use different origins for that recorder.

### Carnival Night

Seven private paired captures on `c8322646a5` tested the position used
by the third checkpoint exercise. The two runs for each of solo Sonic
and the team differ by three menu waits. Tails and Knuckles each have
a clear and the original Knuckles fall is a negative control. The
observer checked each controller input, the completion of every
recorded load against the production submissions and the end of the
recorded interval. The engine began
from the normal test placement. Only the timing port supplied recorded
readiness. No player, ring or random state was copied from a trace.

Across 28,346 controller updates and eight extra physical inputs, all
28,354 lead samples and 17,594 partner samples matched on all ten
movement fields, including the temporary carrier on the solo routes.
The level counter agreed on every row. All five ordinary menu starts
had identical ring counts. On the earlier menu starts, solo had an
extra ring for 11 samples and the team for ten. The Knuckles camera
differed for 21 rows on each start and Tails for six. On `a8c91da07b`, all seven runs repeated the movement result with
zero routine and status differences for either character. The earlier
[ordinary load estimates](../validation/levels/s3k-cnz-act1.md) still
produce different readiness polls. This comparison isolates a cause.
It gives no reason to insert a fixed delay into gameplay.

### Sonic CD

The earlier trace milestone and the later recording update cover
different parts of the problem. The CD comparison on `c8322646a5`
covered 77,578 completed gameplay updates. It checked 145,065 rings,
1,271 active rides and 2,311,963 dynamic slot observations. The
one-ring negative control failed as intended. Checks on the wider
34-recording inventory include repeated visits. Count physical
interrupts separately. The cartridge can be midway through a step,
including the short movement and camera splits in R81A and R11A.
Title duration was outside this review.

### Comparing dropped rings

The [slot comparison](../../../tools/bizhawk/README.md#compare-every-dropped-ring-by-slot)
checked 330 selected segments. Seven S1 presentation bridges account
for 5,369 rows. They have no gameplay observations. Each of the 323
remaining segments had a complete, unambiguous engine visit. A native
slot must contain the same type of ring. Moving rings must agree on
every position word, both fractions and both velocity words.

| Game and local comparison | Completed rows | Moving | Collected | Pending | Interrupted inputs with a difference |
| --- | ---: | ---: | ---: | ---: | ---: |
| S1, `69e5f44303` with the observer | 383,518 | 304,036 | 4,124 | 5 | 15 |
| S2, `b1ce9c67ea` | 387,666 | 100,204 | 2,500 | 2 | 3 |
| S2 with lock-on, `b1ce9c67ea` | 203,283 | 36,021 | 625 | 0 | 1 |

Every listed moving, collected and pending observation matched at the
end of its update. At each of the 19 listed interrupted inputs, the
unchanged engine observation matched the following cartridge input.
The physical check still reports the difference. It never moves a
comparison to a later row.

The S3K pass on `0d0ee02a8c` found 1,838 different completed rows in ten of 198
segments. The first differences were in Angel Island, Hydrocity, Marble
Garden, Flying Battery and IceCap. The changes below cover the delayed
spill owner, dying player, platform, projectile, enemy and sparkle
lifetimes that changed which slot was free. Compare the actual owners
when investigating a divergence. A correct ring count can coexist
with a different bounce or an incorrect free slot.

## Other risks that affect players

| Area | Verified change | Still to check |
| --- | --- | --- |
| Flying Battery | [#794](https://github.com/OpenGGF/OpenGGF/pull/794) fixes an exception when the 800-wide handoff moves an active platform. Five Act 1 and six Act 2 routes passed. | The two starts are independent. The wider routes can require different inputs. Retest the transitions on the selected build. |
| Campaign progress | Hidden Palace entry, Sky Sanctuary save selection, a fresh Doomsday start and the bonus Continue have focused regressions. | Check an upgrade from 0.7 with real saves. Keep wider display, alternate roster and negative controls separate. |
| Race finish | [#788](https://github.com/OpenGGF/OpenGGF/pull/788) sends the splits from the replay. A local TLS submission returned a verified finish for 3,230 simulated frames and 3,220 timed frames. The worker still rejects missing splits and extra laps. | The master ran on loopback. Repeat against the intended service with the matching packaged client and verifier before announcing its availability. |
| Creator kit | [#789](https://github.com/OpenGGF/OpenGGF/pull/789) restores the missing artwork. Two clean exports were identical. The 22 extracted projects ran 815 tests with no skips. [#790](https://github.com/OpenGGF/OpenGGF/pull/790) fixed the rehearsal's 44 failures and five errors. [#856](https://github.com/OpenGGF/OpenGGF/pull/856) uses the selected API in catalog and registration checks. | Rebuild the published kit and compare its signatures with the chosen contract, including the multiplayer sound methods. The running branch still carries a candidate. |
| Sound | The S1 command host and the S2 note, pointer, jingle and fade changes have driver-level checks. | Listen on target devices. Driver comparisons cannot establish final mix, latency or hardware behaviour. |
| Builds | Both universal JVM archives passed local launch and notice checks. The earlier Linux native check reached Boss Rush through the real hub and returned to it. | Repeat native installation and launch on the target platforms and check the final assets served to players. |

## Preparing the release commit

The [release checks](https://github.com/OpenGGF/OpenGGF/pull/796)
restore the 26-case pilot, include the required media and make the
publication job depend on successful policy, test and build jobs.
The reference is `a5f5d0d50fe4647b08f292aa60c2eb510b2c9ba0`.
Preserve its ancestry. A squash that drops it leaves a fresh runner
unable to check out the named comparison. At `d6e60be1ed` the pilot
passed without skips. The reference and candidate matched on the 977
test identities, eight classified skips and 283 reports. The coverage
check ran 95 of 98 cases, including all 92 cartridge cases. The full
recording sweep exercises more cases than this release profile.

The local merge simulation against `master` at `9b250d20d6` and
the 65-branch combination `a8c91da07b` found seven conflicts across
four files. The earlier host rewrite on master had already been
replaced on develop. Reconcile the following by intent.

* Keep current release prose in `README.md`, the
  [getting started guide](../../guide/playing/getting-started.md) and
  [project history](../../project/ai-journey.md).
* Keep the current tooling checks in
  [TestBuildToolingGuard](../../../src/test/java/com/openggf/tests/TestBuildToolingGuard.java).
  The old version predates the test consolidation.
* Inspect the automatically merged links too. They include 24 host
  changes across 14 files. Resolving the four files against the
  candidate and restoring its link destinations reproduced the candidate
  tree `d698b364cb0618749f5bc09fdecc9b3af94bf21c`.

That exercise involved no update to the release branch. Repeat it
against the actual reviewed SHA, then apply the
[API publication instructions](../../project/v0.8-mod-api-publication-runbook.md)
and release metadata in the proper phase. A push to master publishes.

## Repeating the main checks

Use Java 25 and the [testing guide](../../../tools/testing/README.md).
Check which media were found and retain each test identity, skip reason
and result before changing selections. A missing cartridge can make a
failing route disappear. Use an isolated checkout for each source
revision and a private scratch directory for each set of observations.

```bash
python3 tools/testing/maven_queue.py --suite all --forks 2
python3 tools/testing/maven_queue.py --suite all --forks 2 --no-roms
python3 tools/testing/maven_queue.py --suite trace-torture --forks 2 --fill-missing
python3 tools/testing/maven_queue.py -Dmse=off -Pfbz-routes test
python3 tools/testing/maven_queue.py -Dmse=off -Pexhaustive-audit \
  -Dtest=TestMushroomHillRoutes,TestS3kCnz1MinibossCompletionEdge test
```

Recheck the continuous chains, independent starts and
[negative controls](2026-12-15-develop-release-readiness.md#how-to-repeat-the-checks)
separately. Use the specific revision's release workflow for the pilot
and the pinned profile. A rehearsal on a disposable combination cannot
supply the published build's identity.

## Changes in review

The 67 changes below are grouped by impact. A listed predecessor is
already in the branch history at the revision shown. Review it first.
A blank predecessor column means no other complete head in this list
is included. Branches can still share earlier commits. In particular,
[#796](https://github.com/OpenGGF/OpenGGF/pull/796) includes the earlier
observer in [#828](https://github.com/OpenGGF/OpenGGF/pull/828) through
`6b614816cd`. The later ring output needs the rest of #828. The
Mushroom Hill and Carnival Night checks share `3d7087e3dc`. Each
link gives the change, evidence and limitations at review time.

### Player movement and campaign progress

| PR | Revision | Included changes | Change |
| --- | --- | --- | --- |
| [#791](https://github.com/OpenGGF/OpenGGF/pull/791) | `a89682b753` |  | Restore the Hidden Palace entry and save the correct Sky Sanctuary act after rewind |
| [#794](https://github.com/OpenGGF/OpenGGF/pull/794) | `2202e57a9e` |  | Keep Flying Battery platforms attached through the Act 2 handoff |
| [#795](https://github.com/OpenGGF/OpenGGF/pull/795) | `ea06214c77` |  | Match cartridge contact, barrier lifetime and Tails facing on the release routes |
| [#798](https://github.com/OpenGGF/OpenGGF/pull/798) | `9e9c67b9c0` |  | Read the live Sonic 3 & Knuckles camera limits for falls and reverse gravity |
| [#799](https://github.com/OpenGGF/OpenGGF/pull/799) | `4527e990df` |  | Let Doomsday reach the ending after a skipped fresh entrance |
| [#802](https://github.com/OpenGGF/OpenGGF/pull/802) | `63bae83dee` |  | Keep the temporary carrier on the original Mushroom Hill flight path |
| [#804](https://github.com/OpenGGF/OpenGGF/pull/804) | `efdb72cc54` |  | Check player movement through the Death Egg interrupt |
| [#805](https://github.com/OpenGGF/OpenGGF/pull/805) | `5052820ea7` |  | Keep Hydrocity geyser motion, splash lifetime and freed slots in step |
| [#806](https://github.com/OpenGGF/OpenGGF/pull/806) | `ef23a9e466` |  | Apply gravity to the first Mushroom Hill pollen step at zero speed |
| [#808](https://github.com/OpenGGF/OpenGGF/pull/808) | `0dd1809600` |  | Give Mushroom Hill pulley handles their own turn and disarm flashing spikes |
| [#812](https://github.com/OpenGGF/OpenGGF/pull/812) | `3cc1cc497c` |  | Keep IceCap miniboss hazards in their allocated slots and restore snow after the emitter leaves |
| [#813](https://github.com/OpenGGF/OpenGGF/pull/813) | `54da3b3572` |  | Keep recovered S3K rings in their slots through the last sparkle draw |
| [#817](https://github.com/OpenGGF/OpenGGF/pull/817) | `9c2ca7fc7d` |  | Keep saved lives and the resume level through special stages and Hidden Palace |
| [#818](https://github.com/OpenGGF/OpenGGF/pull/818) | `ef8dbc45cb` |  | Let the bonus stars finish their last update before restarting the level |
| [#820](https://github.com/OpenGGF/OpenGGF/pull/820) | `5cacb0773f` | [#806](https://github.com/OpenGGF/OpenGGF/pull/806), [#808](https://github.com/OpenGGF/OpenGGF/pull/808) | Check Mushroom Hill from the first input through the Flying Battery handoff |
| [#821](https://github.com/OpenGGF/OpenGGF/pull/821) | `c7c68447f0` |  | Keep Hydrocity’s water column in its slot through the end sign |
| [#823](https://github.com/OpenGGF/OpenGGF/pull/823) | `0b5ceabe89` |  | Keep Carnival Night’s temporary carrier in place and release the spinning top on exit |
| [#824](https://github.com/OpenGGF/OpenGGF/pull/824) | `11eeead375` |  | Follow three wide Sandopolis boss routes through the walk into Lava Reef |
| [#827](https://github.com/OpenGGF/OpenGGF/pull/827) | `ee5565c4a8` |  | Stop the extra Death Egg spike rebound and keep the head on the correct frame |
| [#831](https://github.com/OpenGGF/OpenGGF/pull/831) | `2d732ebc86` | [#827](https://github.com/OpenGGF/OpenGGF/pull/827) | Match Sandopolis catch-up flight, door contact and the first death on all four cartridge routes |
| [#832](https://github.com/OpenGGF/OpenGGF/pull/832) | `2be5656679` |  | Keep Mystic Cave’s sliding spikes loaded through the camera crossing |
| [#835](https://github.com/OpenGGF/OpenGGF/pull/835) | `df8642268f` |  | Dispatch lost rings in their object slots in Sonic 1, Sonic 2 and lock-on |
| [#836](https://github.com/OpenGGF/OpenGGF/pull/836) | `2b293dfb11` |  | Keep the Metallic Madness door and falling panel on their recorded paths |
| [#837](https://github.com/OpenGGF/OpenGGF/pull/837) | `0ced52691e` |  | Run Sky Chase shots, riders and jets in their own slots |
| [#838](https://github.com/OpenGGF/OpenGGF/pull/838) | `7c65806da1` |  | Keep Sonic 1 lost rings on the recorded paths across all six zones |
| [#839](https://github.com/OpenGGF/OpenGGF/pull/839) | `9c88ac9d09` |  | Hold ordinary Sonic 3 & Knuckles objects during the death fall |
| [#840](https://github.com/OpenGGF/OpenGGF/pull/840) | `4ae44e0751` |  | Let the IceCap spike take the shield on its own turn |
| [#841](https://github.com/OpenGGF/OpenGGF/pull/841) | `0f6a0f88bb` |  | Give Caterkiller Jr. pulses their place in the object table |
| [#842](https://github.com/OpenGGF/OpenGGF/pull/842) | `6673d21b63` |  | Release falling Angel Island logs when the cartridge stops drawing them |
| [#843](https://github.com/OpenGGF/OpenGGF/pull/843) | `9fbbd4901e` |  | Fix the ring bounces after Mantis and Bubbles leave Marble Garden |
| [#844](https://github.com/OpenGGF/OpenGGF/pull/844) | `10f12cd719` |  | Keep the last visible Sky Chase shot on screen as the Tornado moves |
| [#845](https://github.com/OpenGGF/OpenGGF/pull/845) | `d121ef5401` |  | Fix Sonic CD object order in Palmtree Panic and Quartz Quadrant and catch one-ring replay errors |
| [#846](https://github.com/OpenGGF/OpenGGF/pull/846) | `321490d7fa` |  | Let the first dropped ring release the spill after a solid hit in Sonic 3 & Knuckles |
| [#847](https://github.com/OpenGGF/OpenGGF/pull/847) | `4a8a007162` | [#838](https://github.com/OpenGGF/OpenGGF/pull/838) | Allocate Sonic 2 enemies in cartridge order when the camera turns back |
| [#848](https://github.com/OpenGGF/OpenGGF/pull/848) | `f62c4da768` |  | Keep Marble Zone fire motion and the last animation step when a ring reuses its slot |
| [#849](https://github.com/OpenGGF/OpenGGF/pull/849) | `4ffb408d56` |  | Compare the final playable bonus update and identify Sonic 1 presentation bridges |
| [#850](https://github.com/OpenGGF/OpenGGF/pull/850) | `33a47a7667` |  | Keep Hydrocity bubbles, conveyors, bar pieces and badniks in their cartridge slots |
| [#851](https://github.com/OpenGGF/OpenGGF/pull/851) | `a309c1f467` |  | Release a dying rider on the supporting arm’s turn and clear Tails’ roll |
| [#852](https://github.com/OpenGGF/OpenGGF/pull/852) | `40723bc89e` | [#850](https://github.com/OpenGGF/OpenGGF/pull/850) | Keep Hydrocity’s live objects and lift the player on the carrier’s turn |
| [#854](https://github.com/OpenGGF/OpenGGF/pull/854) | `d9916c49f4` | [#852](https://github.com/OpenGGF/OpenGGF/pull/852) | Carry the signpost through results and let Hydrocity's blades reach the floor |

### Other player and creator changes

| PR | Revision | Included changes | Change |
| --- | --- | --- | --- |
| [#752](https://github.com/OpenGGF/OpenGGF/pull/752) | `79bdeae9fb` |  | Keep borrowed ROM handles and terrain mappings safe inside mod callbacks |
| [#788](https://github.com/OpenGGF/OpenGGF/pull/788) | `5bb29aceb4` |  | Verify race finishes, game overs and cartridge changes on reused workers |
| [#789](https://github.com/OpenGGF/OpenGGF/pull/789) | `788ffab17e` |  | Ship the missing creator art and verify all 22 exported projects |
| [#790](https://github.com/OpenGGF/OpenGGF/pull/790) | `a518ee5801` |  | Keep rebuilt mod fixtures valid across first API publication |
| [#792](https://github.com/OpenGGF/OpenGGF/pull/792) | `880fbcaa5c` |  | Keep the Casino Night launcher visible and use available sidekick art in Sonic 2 |
| [#793](https://github.com/OpenGGF/OpenGGF/pull/793) | `2c84f4fd12` |  | Exercise prepared loads, rollback and live FM switching before release |
| [#797](https://github.com/OpenGGF/OpenGGF/pull/797) | `d937482148` |  | Keep the Emerald Hill drill in Stageplay poses and check the setup guide at five widths |
| [#800](https://github.com/OpenGGF/OpenGGF/pull/800) | `18ce47394a` |  | Keep the Hidden Palace lobby at its spawn while the host holds controls |
| [#801](https://github.com/OpenGGF/OpenGGF/pull/801) | `4eb05d88ac` |  | Finish the Sonic 3 & Knuckles object scan with Hidden Palace |
| [#807](https://github.com/OpenGGF/OpenGGF/pull/807) | `d5b9fbab50` |  | Translate the FM core shortcut in all bundled languages |
| [#809](https://github.com/OpenGGF/OpenGGF/pull/809) | `bb91f20225` |  | Draw the stock S3K lives counter from the cartridge above 99 |
| [#810](https://github.com/OpenGGF/OpenGGF/pull/810) | `ae50fbc537` |  | Award the Slot Machine Continue once and carry it through the checkpoint |
| [#811](https://github.com/OpenGGF/OpenGGF/pull/811) | `8c7d59eef4` |  | Keep stock fan platforms and bubbles restorable inside a creator callback |
| [#816](https://github.com/OpenGGF/OpenGGF/pull/816) | `c26f74fc9c` |  | Keep Sonic 2's Emerald and failure letters moving through the last ring check |
| [#825](https://github.com/OpenGGF/OpenGGF/pull/825) | `c4658ac7cc` |  | Keep Sonic 1 sound requests and the stop command faithful in the comparison host |
| [#829](https://github.com/OpenGGF/OpenGGF/pull/829) | `c33ec75353` |  | Restore Sonic 2 music on the last jingle service and finish the fade before accepting rings |
| [#830](https://github.com/OpenGGF/OpenGGF/pull/830) | `883c38b1eb` |  | Match Sonic 2 note cutoffs on held passes and follow the cartridge’s PSG tone pointers |
| [#855](https://github.com/OpenGGF/OpenGGF/pull/855) | `bac0aabcb5` | [#829](https://github.com/OpenGGF/OpenGGF/pull/829), [#830](https://github.com/OpenGGF/OpenGGF/pull/830) | Keep Sonic 2 effect keys and the music fade through an extra life |
| [#856](https://github.com/OpenGGF/OpenGGF/pull/856) | `5b18fd7f67` | [#790](https://github.com/OpenGGF/OpenGGF/pull/790) | Build the mod registration and catalog checks for the selected API |

### Release and diagnostic tools

| PR | Revision | Included changes | Change |
| --- | --- | --- | --- |
| [#796](https://github.com/OpenGGF/OpenGGF/pull/796) | `d6e60be1ed` | [#795](https://github.com/OpenGGF/OpenGGF/pull/795), [#804](https://github.com/OpenGGF/OpenGGF/pull/804), [#827](https://github.com/OpenGGF/OpenGGF/pull/827) | Restore release checks and fail publication on policy or build failure |
| [#803](https://github.com/OpenGGF/OpenGGF/pull/803) | `e9560fe222` |  | Restore the native comparison, S2 pressure and isolated benchmark runners |
| [#814](https://github.com/OpenGGF/OpenGGF/pull/814) | `ff2933709b` |  | Check staged gitlinks and stop delivery on hidden submodule changes |
| [#815](https://github.com/OpenGGF/OpenGGF/pull/815) | `b37fa3b748` |  | Check queued trace examples and explain retired lean builds before scheduling |
| [#822](https://github.com/OpenGGF/OpenGGF/pull/822) | `963859d2b1` |  | Check the tested commit, compiled classes and Surefire reports before reusing a run |
| [#826](https://github.com/OpenGGF/OpenGGF/pull/826) | `30d60f9c17` |  | Check diagnostic capture outputs and pair original frames at the same event |
| [#828](https://github.com/OpenGGF/OpenGGF/pull/828) | `7aee43aa41` |  | Compare deferred slot dumps and keep each replay’s evidence separate |
| [#857](https://github.com/OpenGGF/OpenGGF/pull/857) | `4eba07cc3f` | [#831](https://github.com/OpenGGF/OpenGGF/pull/831) | Keep the last cartridge update in fixed-controller S3K comparisons |
