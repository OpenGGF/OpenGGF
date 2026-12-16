# Can develop ship on 25 December?

**15–16 December 2026 · 0.8.20261225 · Develop release audit**

**The December 25 beta is going ahead.** Read the
[16 December follow-up](2026-12-16-develop-beta-fixes.md) first for
the current risks, changes in review and results on combined builds.
The findings, priorities and proposed sequence below describe the
earlier revisions. Several failures have since been corrected.

## Baseline before the fixes

The [15 December replay merge](https://github.com/OpenGGF/OpenGGF/commit/34b3e0ade39eaa56922cf8c7bc66350ec33ef4fa)
cleared the 5,648 movement differences I had measured in four S3K
recordings. I checked the same rows, both players and the same recorded
targets. The remaining gameplay risks include continuous play across
Hydrocity into Marble Garden, contact differences and deaths at wider
display sizes.

In diagnostic copies of `34b3e0ade3`, `99786869cf`, `e3fa9246e4`
and `d39dffefeb`, all 442 installed recordings passed.
The test setup preserved the verified lock-on cartridge and supplied
missing fractions to the comparator. It made no changes to gameplay.
On all four builds the unmodified sweep
[passed 435 of 442 recordings](#which-recordings-actually-finish).
The seventh independent KiS2 special-stage start used the wrong
character and measured different movement. Across ordinary cartridge
play in each diagnostic copy the completed gameplay steps showed
**zero movement differences in
2,809,532 lead and 1,295,752 partner samples** with corresponding actors.
The [measurement](#measured-movement-after-the-merge) includes repeated
states and excludes S1 demos and empty slots. [Six Hidden Palace samples](#is-the-reference-right-at-those-inputs)
match the completed step but differ on the literal hardware input.
CD and special stages are separate. Title-screen duration and terminal
art are outside the release decision.

**Problems found on the original candidate**

- Joining the normal route with the stock driver stops at the first
  in-level pause in HCZ2. A diagnostic change reproduced the ROM pause
  and restored exact movement through Hydrocity. **At input 75,166 in
  Marble Garden both players then started moving on the cartridge while
  the engine held them still.** [Later starts](#starting-at-every-gameplay-recording)
  expose differences in Mushroom Hill and Sandopolis too.
- A scattered ring bounces one input early and the joined run reaches
  results with an extra ring. In five spills,
  [8,516 of 15,169 ring samples](#a-scattered-ring-bounces-before-its-recorded-floor-check)
  differ at step end in the joined runs. Those same samples match
  from independent starts. A [wider standalone check](#independent-ring-motion)
  found 75 rings with different motion across 11 of 81 losses,
  despite exact player motion and ring counts. In a diagnostic build I cleared
  29 reverse-gravity differences in Death Egg and 32 initial position
  differences in Lava Reef. Delaying debris removal then matched all
  1,877 ring samples at that impact. The 14 bounces in different slots remain.
- The [468 status differences](#what-the-contact-checks-found) include
  231 pushing differences, 12 live S1 support differences, 199 after
  a fatal hit and 26 while Tails was parked. The [width checks](#supported-widths-after-the-merge)
  also found a death on the supported 352-wide Flying Battery approach.
- At `d39dffefeb` the full suite with seven media passed 19,250 tests
  with 49 accepted skips. All 774 guards passed. With the three
  release cartridges, 19,186 passed and 68 skipped. Policy rejects
  30 of them. All 30 passed with the additional media.
  The [required route runner](#a-required-check-no-longer-exists) is
  missing and the [pinned trace comparison](#why-the-release-trace-job-cannot-answer-the-regression-question)
  cannot run as written.
- The [first API publication rehearsal](#rehearsal-of-the-version-switch)
  broke packaging. Changing the Boss Rush manifest let packaging
  pass. The full suite then had 49 failures and errors, three beyond
  the original 284-case selection. Correcting fixtures in nine
  test classes cleared 48. Updating two filenames in one guide then
  cleared the last case. All 136 affected-class checks passed in the
  focused rerun. These changes were confined to the rehearsal.
  [Four of 22 exported projects](#consumer-checks-beyond-the-workflow-example)
  failed checks in the latest development kit.
- The [racing deployment smoke](#multiplayer-deployment-will-reject-its-reference-finish)
  rejects its own finish. The [publication job](#a-green-build-cannot-presently-enforce-all-publication-conditions)
  can publish despite a failed policy check. Promotion also needs
  [four merge resolutions](#rehearse-the-actual-merge) and final platform evidence.

[Results by revision](#what-was-tested) separate stock runs from diagnostic
changes and work still in review. The initial baseline was `0a3cd48887`.
The detailed movement counts agree on `34b3e0ade3`, `99786869cf`,
`e3fa9246e4` and `d39dffefeb`.
I followed the branch through `d39dffefeb` including #775, #776, #782,
#783, #786 and #784.

[Initial priorities](#priorities-from-the-initial-audit) ·
[Gameplay physics](#does-gameplay-match-the-rom-one-for-one) ·
[Post-merge measurements](#measured-movement-after-the-merge) ·
[Contact](#what-the-contact-checks-found) ·
[Continuous normal run](#continuous-normal-sonic-gameplay) ·
[Independent ring motion](#independent-ring-motion) ·
[Proposed dates](#ten-days-to-the-proposed-cut) ·
[Removed tests](#what-the-smaller-suite-stopped-telling-us) ·
[Campaigns](#which-recordings-actually-finish) ·
[Combined changes](#what-happens-if-the-proposed-fixes-land-together) ·
[Racing](#multiplayer-deployment-will-reject-its-reference-finish) ·
[Creator API](#the-first-public-api-is-a-separate-release-decision) ·
[Player checks](#what-else-needs-qualification) ·
[Publication](#can-we-make-and-publish-the-release-safely) ·
[Open work](#what-is-already-in-flight) ·
[Audio and tools](#which-independent-checks-still-run) ·
[Reproduction](#how-to-repeat-the-checks)

The first pass examined [GitHub develop at `0a3cd48887`](https://github.com/OpenGGF/OpenGGF/commit/0a3cd48887b41eee9c6cafcf8de07c0c9e389530).
The [roadmap](../../project/v0.8-roadmap.md), [release procedure](../../project/release-publishing.md),
[trace scope](../../status/trace-scope-release-8.md) and
[API publication runbook](../../project/v0.8-mod-api-publication-runbook.md)
define what counts. An inherited failure in a promised gate still needs
resolution. An optional stress failure, retired assertion or missing manual
record needs triage before anyone calls it a shipping defect.

## Priorities from the initial audit

**How to triage the outstanding work**

- **Required now.** Restore the exact-candidate route check and a
  baseline comparison that actually compares gameplay. Close the
  media and skip failures. Verify both characters through continuous
  play and the supported widths. These are missing or failed release
  checks even if no open PR lands. The [roadmap](../../project/v0.8-roadmap.md#milestone-6--release-and-publication)
  also calls for service, creator, audio and packaging evidence.
- **Before freezing the candidate.** Decide the API surface and
  migrate the fixtures. Reconcile the verified-racing claim with a
  signed result. Get an explicit disposition on [Casino Night](#casino-night-launcher),
  [saved sidekicks](#saved-sidekicks-in-sonic-2), loading and live FM
  switching. Bound the claims for CD, experimental modes and untested
  hardware. A failed assertion in a removed test needs attribution
  before it can be called a new regression.
- **During promotion.** Resolve the four conflicts and review the
  automatic merges. Make a failed policy check prevent publication.
  Qualify the resulting commit, including its release metadata, creator
  kit, versioned assets and packages. A green run on an ancestor does
  not transfer to the candidate.
- **Keep separate.** [#752](#protect-borrowed-roms-at-the-creator-boundary)
  would introduce 16 replay errors. Those errors are specific to the
  proposed merge. The outstanding work on `next` and the 0.9 two-player
  recording programme are outside the 25 December decision.

These are work owners by area. No individual assignment or approval is implied.
Start the long runs and service work immediately. Keep the freeze reversible
until all six rows have evidence on the agreed revision.

| Release owner | Current exposure | Evidence needed to sign off |
| --- | --- | --- |
| Gameplay and replay | The installed S3K comparisons now pass. Joining the 14 gameplay entries exposes a pause problem, then early ring bounces and a speed mismatch. The S1, S2 and lock-on checks omit some fractions. Contact can differ even with exact movement. Wider views expose deaths. | Verify exact movement for both players on the same inputs, including returns and continuity on all four long S3K routes. Recheck S1, S2 and lock-on separately. Qualify saves and supported widths. Document any unchecked fields and intervals. |
| Test infrastructure | The required pilot runner is gone. Both sides of the trace gate fail before a valid comparison. Clean worktrees expose wrong media selection. | Restore an enforceable route gate and media resolution. Demonstrate a real baseline comparison on the runner, including a deliberately worse case it rejects. |
| Runtime and rendering | The merged palette fix passed the earlier reproduction. The [complete merge rehearsal](#palette-runway-donor-and-knuckles-together) passed the two EGL selections. [Casino Night #818](#casino-night-launcher) reproduces on the Act 2 launcher. The save and rewind evidence has gaps. | Isolate all worker publication, verify abort and adoption, reproduce and resolve supported failures, and test interactive loads on release hardware. |
| Creator API | The first immutable contract is imminent. The proposed flip breaks a bundled mod and multiple tests. Four exported projects failed checks on `d39dffefeb`. | Settle the supported surface and migration, rebuild and exercise the entire kit and all mods on the exact promotion revision. Record deliberate exclusions. |
| Racing and operations | The deployment smoke submits an invalid finish. Production could not be reached from the audit host. | Pass offline, LAN, authenticated hosted, replay verification, failure and recovery checks on matching server and client builds. Otherwise explicitly remove the hosted claim and validate a safe disabled path. |
| Release engineering | Conflicts with master, a publication dependency gap and outstanding platform qualification. | Resolve the real merge, prove that failed gates prevent publishing, pass the final package and installation matrix and obtain explicit release authority. |

If the date is fixed, decide early which optional features to remove from
the announcement. Deferring an advertised baseline, the first public API,
or a required platform changes the release plan and needs an explicit decision.
Cutting optional features alone cannot supply missing campaign evidence.
If those gates stay open, delay promotion. Do not tag a rehearsal.

## Ten days to the proposed cut

These dates are a suggested sequence. The checks come from the linked
release procedure and roadmap. They do not authorise a push or an exception.

| When | Decision and proof |
| --- | --- |
| 15–16 December | Name one coordinator and an owner for each row above. Reproduce the pause and the subsequent MGZ movement split on the existing normal movie. Isolate the independent bounce and ceiling differences. Keep the corrected movement checks and investigate the first contact differences. Freeze additions to the API, fixed routes and public feature list. Reserve the fixture runner and actual Windows, Linux, Mac and controller time. Decide how to handle hosted racing and the creator contract if either slips. |
| 17–19 December | Recover the route gate and real baseline comparison. Restore lock-on discovery in a fresh checkout and check prepared loads on that base. Repair #752's identity regression before integrating its changes. Repeat the joint suite. Verify Hidden Palace, HCZ1, FBZ, the Casino Night spring, the creator exports and a complete signed race. Record every remaining failure by case, severity and first difference. |
| 20–21 December | Resolve `master` in an isolated rehearsal. Exercise the version change, clean creator build, native contract, notices, older client and save upgrade, rollback and failed publication conditions. Review performance, audio and manual device checks. Cut optional work without evidence from the advertised scope. |
| 22–23 December | Review the complete versioned candidate including regenerated atlas, release notes and policy. Bind local and hosted qualification, platform packages and services to that exact SHA. Rerun affected gates if it changes. Compare checked downloads with the release inventory. |
| 24 December | Review the remaining exceptions against published promises. If the mandatory gates are incomplete, delay. If clear, obtain the release decision and line up a release operator, service owner and recovery plan. |
| 25 December | Publish only the authorised revision. Confirm downloads, installed smoke checks, site and verified service. Complete branch rollover after publication. Never reuse a version to repair a partial release. |

**Keep these decisions separate.** The S3K gameplay gaps, catalogue and
baseline failures, exact-candidate tests and required packages concern the
agreed release. Optional probes and inherited defects inform the decision
about what to fix or disclose. A deliberate change in scope needs updated
commitments, player and creator guidance and tests for the retained path.
A locally green combination of PRs alone settles none of those decisions.

## What was tested

### The glide merge

[GitHub develop at `d39dffefeb`](https://github.com/OpenGGF/OpenGGF/commit/d39dffefeb218c82620634a65cee683ecaf6a468)
includes [#784](https://github.com/OpenGGF/OpenGGF/pull/784), merged
at 22:45 UTC. Its tree is `91ad2c5668`, exactly the merge calculated
against the menu and audio build. From the 0.7 tag this is 3,256
commits and 2,782 changed production Java paths. The five affected
files include shared player animation, object control of mapping
frames and Knuckles' respawn. The new tests cover glide reversal in
S3K and KiS2, gravity and handoff of the pose to an object.

The full suite with seven media ran 19,299 tests. **19,250 passed
and 49 skipped**. The release classifier accepted all 49. All 774
guards passed. I matched the class, test name and result of every
test from `e3fa9246e4` and checked the skip reasons. All 19,296
previous cases and 774 guards agreed. The three new glide tests passed.

With the three workflow cartridges 19,186 of 19,254 passed. The 68
skips matched `e3fa9246e4` by test and reason. Policy accepted 38
and rejected **30**. I matched those names to the seven-media run.
All 30 rejected cases and 34 accepted cases passed there. Four stayed
skipped and 45 additional CD cases skipped. The same three new glide
tests passed even with the smaller set of media.

The focused selections passed with no skips. The palette, runway
and donor checks ran 211 cases, the menu and sound selection 58 and
the [glide, animation and respawn selection](#how-to-repeat-the-checks)
236. The worker palette probe returned 32, 64, 32, 32. These cases
overlap the main suite.

The `-Ptrace-replay` cases, their outcomes and first failure or
skip messages agreed with the previous revision for each media
selection. Both coverage checks accepted 92 of 92. Both collectors
rejected the Maven conclusion with exit 2.

| Selection at `d39dffefeb` | Passed | Failed | Skipped |
| --- | ---: | ---: | ---: |
| Replay profile, three cartridges | 927 | 2 | 39 |
| Replay profile, seven media | 958 | 2 | 8 |
| Stock sweep with seven media | 1,015 | 2 | 8 |
| Additional independent starts on stock | 47 | 7 | 0 |
| Instrumented sweep with catalogue and fraction controls | 1,017 | 0 | 8 |
| Additional starts with those controls | 54 | 0 | 0 |

The stock sweep, strict summary and window audit all exited 1.
The first differences across all seven independent KiS2 stages matched
`e3fa9246e4`. I checked all 144,133 error groups. The seventh still
had 1,276 position and angle errors on 809 distinct rows. In the
separate diagnostic I preserved media identity and checked both
fractions. No candidate gameplay changes are included.

All 442 paths in that diagnostic were complete. I compared all 452
movement and 420 contact observations including repeat attempts against
the replay merge. Every stream had the same content and multiplicity.
The [paired movement digest](#reproduce-the-movement-counts) also agreed
with the independent cartridge observations.

Both follow-up runs of the [263 independent starts](#comparing-independent-starts-with-continuous-play)
passed without skips. This separate selection does not include the
seven KiS2 special stages.

**Count executions, test names and recordings separately.** The
19,299 executions above had 19,143 distinct class and method-name
pairs. Some parameterised cases share names. The 968 replay profile
names were unique. The two-fork sweep logged 1,025 executions for
1,021 such pairs, before the independent starts. Each
[nested slot bonus case](../../../src/test/java/com/openggf/tests/trace/s3k/TestS3kSlotsBonusTraceReplay.java#L39-L87)
ran three times. All six executions passed in each of the stock,
instrumented and [#752 runs](#protect-borrowed-roms-at-the-creator-boundary).
The XML retained six, two and four corresponding testcase elements
respectively. The suite attributes reported only two in each run.
Reconcile the Maven log, XML and individual fixture reports before
inferring that a case disappeared or that an extra path was covered.

### The menu and audio merge

[GitHub develop at `e3fa9246e4`](https://github.com/OpenGGF/OpenGGF/commit/e3fa9246e432de159329c7d216741a00dea2ea1c)
includes [#786](https://github.com/OpenGGF/OpenGGF/pull/786), merged
at 22:10 UTC. It has the same tree as `5fc189883f`. The 13 changed
files include seven production Java files. These changes concern menu
entry and cheats, audio initialisation and sound requests. No recording
or trace comparison changed. From the 0.7 tag the totals are 3,254
commits and 2,782 changed production Java files.

The three-cartridge full suite ran 19,251 cases. Of these 19,183 passed
and 68 skipped. The release classifier accepted 38 and rejected **30**.
The additional skip is the lock-on case in
[`TestRetailMenuCheats`](../../../src/test/java/com/openggf/game/sonic2/kis2/TestRetailMenuCheats.java#L248-L266).
That brings the rejected count to 21 lock-on, six earlier-revision and
three CD cases. Decide which media the runner actually requires and
prove the other intended selections explicitly before accepting any
optional skips.

With all seven media the full suite passed **19,247 of 19,296** and
the skip classifier accepted all 49 skips. I matched the cases by class
and test name. All 30 rejected cases and 34 of the 38 accepted skips
now ran and passed. The four remaining skips and 45 newly discovered
CD special-stage cases account for all 49. The 45 need native references.
All 774 guards passed. The 211 tests selected for the previous three
merges and the [58 menu and sound checks](#how-to-repeat-the-checks)
passed with no skips. The worker palette probe again read 32, 64, 32, 32.

Both `-Ptrace-replay` runs discovered 968 cases. With three media
927 passed, 39 skipped and two failed. With seven, 958 passed, eight
skipped and two failed. I matched the case names. The recorded-team
assertion failed both times. The lock-on launch assertion failed with
three media and passed with seven. With seven the independent special
stage provider assertion failed instead. Both coverage checks accepted
92 of 92. Both evidence collections exited 2.

The seven-media sweep reported 1,025 cases with 1,015 passes, two
failures and eight skips. The 54 additional starts gave 47 passes
and seven failures. I checked all seven first fields, the 144,133
grouped errors and the 809 rows of [special-stage position or angle
differences](#which-recordings-actually-finish). The strict summary
and the window audit both failed.

### The merged palette, runway and donor changes

[`99786869cf`](https://github.com/OpenGGF/OpenGGF/commit/99786869cf8ff782b2139dd1c7236c096d2cc52f)
contains #776 at `9694963228`, #782 at `72bb17d7bc` and #783.
It is 3,251 commits beyond the 0.7 tag with 2,781 changed production
Java paths. The three merges affected 22 paths, ten of them production
Java. They include prepared colours, hosted game handoff, the runway
approach and Sky Sanctuary events. They changed no recording, trace
driver or comparison code. The table reports fresh runs at this
revision without test edits or checkout aliases.

| Independent selection at `99786869cf` | Cases | Passed | Failures | Errors | Skipped |
| --- | ---: | ---: | ---: | ---: | ---: |
| `-Pfull-suite` with all seven media | 19,290 | 19,241 | 0 | 0 | 49 |
| `-Pguards` with develop policy | 774 | 774 | 0 | 0 | 0 |
| Three-cartridge release inputs, `-Pfull-suite` | 19,245 | 19,178 | 0 | 0 | 67 |
| Seven verified media, `-Ptrace-replay` | 968 | 958 | 2 | 0 | 8 |
| Three-cartridge release inputs, `-Ptrace-replay` | 968 | 927 | 2 | 0 | 39 |
| Merged graphics, runway, media and bootstrap selection | 211 | 211 | 0 | 0 | 0 |
| Seven media, `--suite trace-torture --forks 2` | 1,025 | 1,015 | 2 | 0 | 8 |
| `--fill-missing`, independent special stages | 54 | 47 | 7 | 0 | 0 |

**The clean CD donor error cleared.** The 49 full-media skips passed
policy. The three-image job again rejected 29 skips, comprising 20
lock-on, six earlier-revision and three CD tests. The CD donation test
now succeeds with the required media and remains unclassified without
the disc. Resolving the setup error and meeting the release runner's
skip policy are two separate tasks. The
[worker palette probe](#the-merged-fix-keeps-prepared-colours-off-the-live-scene)
also cleared on this build.

Both trace runs failed the recorded-team bootstrap with the ordinary
S2 module. With seven media files, the special stage provider also resolved
to S2. I compared all 968 case names and outcomes including skip reasons
with [the proposed four-patch combination](#palette-runway-donor-and-knuckles-together).
They matched. With three images the lock-on launch contract expected a verified
launch and got an aborted test instead. The coverage script accepted
92 of 92 replay cases. The trace evidence collector rejected the Maven
result with exit 2 in both configurations. The [separate sweep](#which-recordings-actually-finish)
reproduced all seven lock-on failures on the merged commit.

### Earlier revisions

The last shipped tag `v0.7.20261105` (`1dfdfdf941`) is also the merge base with
`master`. The first reviewed revision was 3,220 commits past that tag, with 2,711
engine production Java paths changed. The older remote's `develop` was `831ee6dc39`
when fetched. The primary moved to GitHub in `2f52c6b357`. The first set of figures below describes `0a3cd48887`.
Later results are dated and attributed separately. [The next tip, `43be207e88`](https://github.com/OpenGGF/OpenGGF/commit/43be207e880a6c5c20692fb29ac75c504af7ca8e),
merged [#778](https://github.com/OpenGGF/OpenGGF/pull/778) during the audit.
It changed 15 paths including the Boss Rush pit-stop cadence and no engine
production Java. The focused rerun passed 363/363. Both portable editions
and all 1,738 declared kit checksums passed again.

[The subsequent tip, `ea295e99d5`](https://github.com/OpenGGF/OpenGGF/commit/ea295e99d58b39b41473b342dab23714a9a1d247),
merged [#779](https://github.com/OpenGGF/OpenGGF/pull/779). Its ten paths
change Boss Rush, tests and documentation. The engine and trace fixtures
remain identical. The refreshed selection passed 374/374, including
six custom-route tests, 97 Boss Rush island checks and six runway timing
checks. Both JVM editions passed archive and startup checks again, and
all 1,738 kit hashes matched the new export. Broad results below remain
attributed to `0a3cd48887`.

[The tally revision, `3a51ea7170`](https://github.com/OpenGGF/OpenGGF/commit/3a51ea71701707e0823723c5f3c94ff137222718),
merged [#781](https://github.com/OpenGGF/OpenGGF/pull/781). Its seven
paths change Boss Rush timing and presentation, tests and documentation.
Across the three merges, 22 distinct paths changed. No engine
production source or trace input changed. At this point develop was
3,231 commits past the last release. The same focused selection passed
374/374 without skips. All 1,738 kit hashes and both JVM archive checks
passed. Each edition opened and closed successfully with a clean home and
with the 0.7 French configuration.

The ordinary, guard, trace, package and kit runs below used
unchanged production source. Further observations in disposable trees are
labelled separately.
Tests, temporary consumers, restored checks and promotion experiments ran in
separate checkouts or outside source. No live deployment, promotion, tag,
player-data migration or authenticated submission was attempted.

Linux, JDK 25.0.5, Maven 3.10.0, Lua 5.4.9, surfaceless EGL. The queue found
verified S1 and S2 revisions 00 and 01, S3K, KiS2 and the USA Sonic CD CHD.
No ROM aliases in the checkouts, extra regional discs or local native CD
recordings. I reconciled the Maven counts with individual Surefire XML files.
The selections overlap and their totals must stay separate. The
post-merge two-fork run logged three passing singleton executions for
each of the two `TestS3kSlotsBonusTraceReplay` teams. The final XML
retains one per team. This accounts for the four fewer tests in those
XML totals across the two phases.

[The replay merge, `34b3e0ade3`](https://github.com/OpenGGF/OpenGGF/pull/775),
changed 508 paths, including 234 production Java paths. It took develop
to 3,234 commits and 2,779 changed production Java paths since the tag.
I repeated the release checks in fresh checkouts at that commit. The
three-cartridge selection passes Maven and fails skip policy. With all
media, **both failures in the required trace suite concern the lock-on
module selection**. The movement errors behind the earlier S3K failures
[cleared on the same targets](#measured-movement-after-the-merge).
The [Linux native image](#linux-native-build-and-playable-entry) and both
portable editions passed archive checks and the six clean and upgrade
launches. A separate Boss Rush menu check still fails. I started the
packaged game twice through the native menu. All 1,738 checksums
matched the new creator kit.
The same 406 of 1,311 generated pages lacked a type description.

| `34b3e0ade3` · unmodified selection | Cases | Passed | Failures | Errors | Skipped |
| --- | ---: | ---: | ---: | ---: | ---: |
| `-Pfull-suite` with media | 19,254 | 19,204 | 0 | 1 | 49 |
| `-Pguards` with develop policy | 774 | 774 | 0 | 0 | 0 |
| `--no-roms -Pfull-suite` control | 19,065 | 18,365 | 0 | 0 | 700 |
| Opt-in July regression control | 2 | 2 | 0 | 0 | 0 |
| Three-cartridge release inputs, `-Pfull-suite` | 19,209 | 19,142 | 0 | 0 | 67 |
| Three-cartridge inputs, `-Ptrace-replay` | 968 | 927 | 2 | 0 | 39 |
| Required `-Ptrace-replay` | 968 | 958 | 2 | 0 | 8 |
| Additional `--suite trace-torture --forks 2`, first pass | 1,025 | 1,015 | 2 | 0 | 8 |
| `--fill-missing`, independent special-stage starts | 54 | 47 | 7 | 0 | 0 |

**The two sets of failures differ.** Both failed the recorded-team KiS2
bootstrap. With all seven media the determinism check got the Sonic 2
provider. With just the three release inputs that check skipped.
`TestKis2CompleteEmeraldRunChain.initialGameplayUsesTheRecordedPatch`
expected its launch sentinel and got a missing-cartridge abort instead.
The 39 skips include 32 CD cases, two KiS2 cases and five opt-ins.
In both environments the coverage check passed and the separate regression
collector stopped before comparing any movement.
See [the release job](#why-the-release-trace-job-cannot-answer-the-regression-question)
for the other independent failure points.

**Initial runs on `0a3cd48887`**

| Independent selection | Cases | Passed | Failures | Errors | Skipped |
| --- | ---: | ---: | ---: | ---: | ---: |
| `-Pfull-suite` with media | 19,183 | 19,133 | 0 | 1 | 49 |
| Fresh `--suite guards` | 767 | 767 | 0 | 0 | 0 |
| `--no-roms -Pfull-suite` control | 18,994 | 18,306 | 0 | 0 | 688 |
| Three-cartridge release inputs, `-Pfull-suite` | 19,138 | 19,071 | 0 | 0 | 67 |
| Three-cartridge inputs, `-Ptrace-replay` | 957 | 912 | 6 | 0 | 39 |
| Required `-Ptrace-replay` | 957 | 941 | 6 | 0 | 10 |
| Additional `--suite trace-torture --forks 2` | 1,012 | 978 | 9 | 15 | 10 |
| Restored AIZ1 and HCZ1 pilot cases | 26 | 25 | 1 | 0 | 0 |
| Other selected retired checks | 362 | 338 | 19 | 5 | 0 |
| Additional end, setup, result and save checks | 298 | 286 | 1 | 0 | 11 |
| Retired Flying Battery route profile | 25 | 18 | 6 | 1 | 0 |
| Exported projects with the matching testkit | 815 | 810 | 5 | 0 | 0 |

**Both earlier release-runner selections also failed skip classification.** With only S1
REV01, S2 REV01 and S3K supplied, the full suite passed Maven. The workflow's
declared capabilities allowed 38 skips. Another 29 had no matching rule,
covering 20 KiS2, six REV00 and three CD cases. These include
`TestStageplayMenuPresentation` and `TestCdHostedMenuRendering`. The [donor
rule](../../../tools/testing/release-skip-policy.json#L436) omits the
`(Path)` parameter in the reported identity. This blocks the optional
ROM validation job before the trace steps. On `0a3cd48887` running those steps separately
repeated five failures from the full-media selection. The KiS2
initial-patch diagnostic also failed. The lock-on determinism case
skipped. Both collection and coverage checks rejected the results. I matched the workflow's media and GL
capability declaration under surfaceless EGL. The self-hosted machine
and its window-system check still require a dispatch. Supply the required verified
images or make a reviewed decision about optional inputs. Retain positive
coverage with those images present and explicit evidence for exclusions.

With all seven media on both revisions, the full-suite skip classifier
accepted all 49 with evidence checking. Forty-five
skips concerned optional CD recordings. The others were isolated OpenAL,
native slot diagnostics, a shader diagnostic and a rewind benchmark. Discovery
itself changes with available media. The no-ROM count cannot measure ROM
coverage. The launcher's media discovery also does not prove that every
consumer uses those files.

`TestCdDonatedDataSelect.titleOpensBorrowedMenuAndResumesNativeCheckpoint`
failed opening `s3k.gen` on both revisions. It also failed in isolation
on the original revision. `CrossGameFeatureProvider.initialize`
reaches `RomManager` at line 224 via the configured donor file. The test sets
the donor choice and leaves `SONIC_3K_ROM` at its default. Supplying the
already verified `s3k.rom.path` as that session setting in a test-only copy
made it pass. [The merged donor fix](https://github.com/OpenGGF/OpenGGF/pull/783)
binds the verified donor in a local test catalogue and restores the
session. The broader cache change from a previous revision did not land.
This is evidence of a setup defect. It does not
establish a broken native CD checkpoint.

A focused control on `831ee6dc39` ran 22 cases. All six trace failures and
the donor error matched by case, exception and assertion, ignoring checkout
paths and one Java object identity. These symptoms predate the first audited GitHub revision. This comparison cannot establish equivalence to the September
trace baseline or the November release.

## Does gameplay match the ROM one for one?

**We cannot certify 1:1 physics across continuous play.** On the
installed ordinary paths, every complete ten-field movement sample in
the diagnostic matched the target for the completed gameplay step.
The same movie can diverge on an act handoff that the installed tests
do not exercise. Contact, pushing and facing also differ, as do some
literal input samples. The independent lock-on special stages have a
separate [character selection problem](#which-recordings-actually-finish).

A single different bit in an observed movement field breaks an exact
match at that sample. One divergence can cause thousands of later differences.
Use the first difference and the last matching input to diagnose it.

The priority is gameplay from the first controllable step through the last.
That includes momentum after control returns, collisions, object support,
special stages, deaths, restarts, checkpoints and act handoffs. Keep clock
and input alignment whenever they change which gameplay step executes.
Title-screen timing, credits duration and terminal art are outside this
decision. A camera or animation difference needs independent evidence of a
movement, interaction or progression consequence before calling it a
physics failure.

### What counts as an exact movement sample

Compare both centre coordinates and their 16-bit fractions, horizontal
and vertical velocity, ground speed, terrain angle, airborne and rolling
flags. Require all ten on the **same row**, separately for each present
character. Include stops and zeroes. Use the native field widths and
signed speed convention. Keep player presence, CPU decisions, routine,
status, rings, damage, lives, contact and object state as separate checks.
Matching motion alone cannot certify each underlying contact or AI decision.

[TraceBinder](../../../src/main/java/com/openggf/trace/TraceBinder.java)
compares the eight non-fractional fields on an ordinary movement call.
Fractions require both diagnostics. The partner needs both character
states. The ground mode comparison derives both values from angle, so it
adds no independent measurement of the stored mode. [The default
tolerances](../../../src/main/java/com/openggf/trace/ToleranceConfig.java)
classify a unit movement difference as an error. A reported field list is
a union across rows. A passing fixture alone cannot certify this ten-field
test on every row.

I challenged the comparator with pristine S2 and S3K pairs, then changed
each numeric field by one in each direction and flipped each flag for
each character. All **72 of 72** changes produced errors. Removing an
expected partner also failed. Omitting the primary fractions passed.
Changing just the supplied ground mode or standing-object number passed
this comparison as well. Neither is an independent contact check.

Keep a complete run and its independently started segments separate.
A fresh start can conceal a missing handoff. A row with only queue, art
or controller checks contributes no movement evidence. A special stage
uses its own coordinates and rules. Compare it in that domain. Do not
add its frame count to the number of ordinary movement samples.

### Measured movement after the merge

I ran a second diagnostic on the exact source tree of `34b3e0ade3`
(`fc67daada8`). This time #776 was absent. I kept the verified KiS2
catalogue across the test reset, passed both standalone fractions to the
binder and observed the comparisons and character states. None of these
changes writes to gameplay. The two-fork sweep passed 1,025 cases with
eight skips. The 54 additional starts passed. All 442 paths were complete.
The window check counted 3,275,269 comparisons. The [unmodified runs](#what-was-tested)
measure whether a fresh checkout can deliver the same result on its own.

| Game | Ordinary paths | Ten-field lead samples | Ten-field partner samples | Lead differences | Partner differences |
| --- | ---: | ---: | ---: | ---: | ---: |
| S1 including eight credits demos | 52 | 387,791 | 0 | 0 | — |
| S2 | 51 | 387,662 | 328,158 | 0 | 0 |
| KiS2 | 30 | 203,281 | 0 | 0 | — |
| S3K | 198 | 1,839,033 | 967,594 | 0 | 0 |
| CD | 23 | 77,578 | 0 | 0 | — |
| **Total** | **354** | **2,895,345** | **1,295,752** | **0** | **0** |

I joined this result to the pre-merge observations by recording, row
and character. All **5,648 previous differences cleared**, including the
four specific first differences. Every previous complete movement target
remained present and unchanged. I also compared the recorded sequences of
sample keys and ten-field values byte for byte with the combination of
#775 and #776 including the 41 fraction reruns. They agree on all 354
paths. The same eleven completed-step projections apply. This separates
the movement result from the proposed palette change.

On `99786869cf` I repeated both passes with the same diagnostic changes.
The sweep again passed with eight skips and 54 additional starts.
The 442 paths contained 3,305,914 rows, including 3,275,269 comparisons.
All 354 selected movement streams and 323 contact streams matched the
`34b3e0ade3` observations byte for byte. Including repeated attempts
and partial observations, all 452 movement and 420 contact streams
had identical digests and multiplicity by recording and comparison path.
I repeated the same comparison on `e3fa9246e4` after #786. The same
442 recordings passed and all four stream counts and contents agreed.
After #784, on `d39dffefeb`, I repeated the full diagnostic again.
It passed all 442 recordings. The window audit counted 3,275,269
comparisons and 30,645 rows outside comparison. All selected streams
and all repeated observations matched `34b3e0ade3` by content. The
three new glide tests do not replace the need for new recordings of
manoeuvres that the current movies omit.

**These totals count samples, including repeated states.** For the 323
ordinary cartridge recordings excluding the eight S1 demos, I paired
each movement sample with a separate snapshot of the actor. On 3,962 S1
rows the engine reported an empty player slot. They occur in seven spans
at six emerald-route exits and one GHZ round trip. Each span has only one
distinct ten-field tuple. The records match, but counting them as moving
players would overstate coverage. Excluding those rows leaves **2,809,532
lead and 1,295,752 partner samples** with a corresponding actor and all
ten fields exact. The other counts are 4,273 S1 demo and 77,578 CD
samples. The separate actor probe did not cover those two sets.

**How much movement did those rows exercise?** I paired only consecutive
recorded rows with complete comparisons for the same character in the
same recording. There were 2,802,927 such lead pairs and 1,294,101
partner pairs. Both ends agreed with the targets. A change in multiple
fields counts once in the first row of this table. The other rows overlap.

| Change between adjacent samples | Lead | Partner |
| --- | ---: | ---: |
| Any of the ten movement fields | 2,365,420 | 1,086,686 |
| Centre or fraction | 2,356,004 | 1,082,281 |
| X, Y or ground speed | 2,060,599 | 705,056 |
| Air flag | 39,858 | 17,158 |
| Rolling flag | 31,061 | 10,955 |

Some complete samples concern damage, death, setup or a parked partner.
For a narrower count I took routine 2 only and excluded the origin and
the two partner parking coordinates. This leaves 2,783,380 lead and
1,211,916 partner samples. The partner exclusions from routine 2 were
10,252 at the origin, 19,252 at `($4000,0)` and 23,115 at `($7F00,0)`.
See `TailsCPU_Despawn` (s2.asm:39397-39406) and
`sub_13ECA` (sonic3k.asm:26840-26849). This filter still cannot tell whether a player
had control. No recording was dropped from the original counts.

#### Comparing independent starts with continuous play

**All 263 independent starts passed twice at `d39dffefeb`.** I ran the
stock segment driver and the instrumented one on the same list with
seven media. Both ran without skips. Each reported 1,864,297 comparisons.
By report owner, the case names, frame totals, warnings, errors, gate
and carried-state results agreed across the two runs. These level and
bonus entries exclude the seven failing independent KiS2 special stages.

I then compared the independent observations with the continuous ones
from the same diagnostic build. For each recording I matched on row
and character. With the 3,962 empty S1 rows removed, all **2,436,290**
shared movement samples had the same ten-field reference and result.
All agreed with the reference. This is a second way of starting a subset
of the existing recordings. Do not add it to the 4,105,284 samples.

| Game | Independent starts | Lead with an actor | Partner with an actor |
| --- | ---: | ---: | ---: |
| S1 | 23 | 180,471 | 0 |
| S2 | 32 | 198,819 | 171,257 |
| KiS2 | 29 | 201,464 | 0 |
| S3K | 179 | 1,277,437 | 406,842 |
| **Total** | **263** | **1,858,191** | **578,099** |

**The comparison windows differ.** On 230 recordings the entire movement
stream was identical. On the other 33 the independent run omitted
99 lead and three partner samples found in continuous play. All were
at S3K bonus exits, ten Gumball, eleven Slots and twelve Pachinko.
Each [standalone comparison](../../../src/test/java/com/openggf/tests/trace/s3k/AbstractS3kBonusStageTraceReplayTest.java#L74-L105)
ends before the first departure from mode `$0C`. At all 33 departures
the mode changed to `$8C`. The continuous comparison included that
row and two later rows. The latter 66 lead rows all had routine zero.

Movement changed from the preceding row for 19 leads and two partners
on the departure itself. For instance, on the Knuckles multi-bonus
movie at Gumball row 1,277, X changes from `$0102` to `$0101` and Y
from `$034D` to `$035C`. The two later lead observations are the
clear at 1,300 and return position at 1,380. All 102 comparisons
matched in the continuous run. A passing independent test cannot
supply the missing exit evidence.

**The same position can have a different owner slot.** All shared
routine and status observations agreed between starts, including 205
lead status differences from the cartridge in both. The engine
reported a different ride slot on 502 samples across nine other S3K
recordings. Of these 497 were supported on both sides. In all 497
the continuous slot matched the recorded one and the independent slot
differed. The other five lacked a shared support flag. The table gives
all 502 observations, including 23 partner observations. A first and
last row do not imply uninterrupted contact.

| Movie | Segment | First to last row | Different samples | Example slot, continuous → independent |
| --- | --- | ---: | ---: | --- |
| Knuckles multi-bonus | `hcz_4` | 73–103 | 31 | 22 → 23 |
| Knuckles emerald | `fbz_4` | 7,065–7,095 | 31 | 16 → 21 |
| Knuckles emerald | `mhz_2` | 146–1,733 | 21 | 19 → 21 |
| Sonic and Tails emerald | `aiz_5` | 644–848 | 8 | 35 → 28 |
| Sonic and Tails emerald | `icz_2` | 1,183–1,216 | 34 | 7 → 6 |
| Sonic and Tails emerald | `mhz_2` | 221–259 | 53 | 8 → 9 |
| Tails emerald | `lrz_2` | 280–552 | 273 | 19 → 17 |
| Tails emerald | `mgz_2` | 619–928 | 40 | 10 → 7 |
| Tails emerald | `mhz_2` | 273–283 | 11 | 8 → 9 |

At Tails `lrz_2` row 280, both the native interact event and the
physics file give slot 19. Native slot 19 contains `$42F78` at
`($08A0,$052C)`. Native slot 17 contains `$2B962` at
`($08BC,$0568)`. Looking up slot 17 on the cartridge alone cannot
tell us what owned it in the independent engine run.

**What was actually under the players.** I repeated these nine
recordings and logged the live ride owner. All nine passed without
skips. The movement and contact streams were byte identical with
the earlier independent runs. On all 497 supported samples the
owner's subtype and high word of its code pointer matched those of
the recorded object in the recorded slot. The engine coordinates
matched directly on 433. These include all 273 observations of the
Lava Reef dash elevator, `$42F78`, subtype `$B6`.

The other 64, including all 23 partner observations, involved the
Mushroom Hill switch. The cartridge object was at (1,018, 1,660).
The engine [draws the button](../../../src/main/java/com/openggf/game/sonic3k/objects/Mhz1CutsceneButtonInstance.java#L84-L103)
at (1,018, 1,664). Its [solid box](../../../src/main/java/com/openggf/game/sonic3k/objects/Mhz1CutsceneButtonInstance.java#L51-L62)
uses a vertical offset of −4. The [rider calculation](../../../src/main/java/com/openggf/level/objects/ObjectSolidContactController.java#L1575-L1579)
applies that offset. The resulting anchor agrees with the cartridge.
`MHZ1CutsceneButton_Main` (sonic3k.asm:130182-130188) and
`MHZ1CutsceneButton_WaitRelease` (sonic3k.asm:130202-130209) both call
`sub_65DEC` (sonic3k.asm:134162-134167) with the same solid dimensions
`($1B,4,5)`. There is no four-pixel error to correct in this contact.

These 497 slot changes give no evidence of standing on the wrong
surface. A high word, subtype and position cannot establish unique
object identity or future update order. The [earlier bounces](#a-scattered-ring-bounces-before-its-recorded-floor-check)
show why lifetime and dispatch order still matter.

### What the contact checks found

Exact motion can coexist with different internal state. I compared
routine, status bits and support separately using the
[engine character projection](../../../src/main/java/com/openggf/trace/TraceCharacterState.java#L58-L165).
It derives routine and status from the live actor. On the paired cartridge
samples, routine, air, roll, rolling jump and water state all agreed.
**442 primary and 26 partner status bytes differed.** No measured movement
split accompanied these differences. Reproduce the live interactions
before changing shared collision behaviour.

| Difference | Rows | Where to look |
| --- | ---: | --- |
| S1 support after a fatal hit | 199 | Emerald route `lz1` at 3,197–3,395. Sonic is already in routine 6, later 8. The recorded status keeps bit 3 (`$4A` versus `$42`) and slot 42 points to spikes at the start. Keep this separate from live platform contact. |
| S1 support during normal play | 12 | `sbz2` at 4,099–4,100 and 11,536–11,537. `sbz2_completerun` at 1,134, 9,041–9,044 and 9,222–9,224. The engine acquires support late on two trapdoor approaches, early on three approaches to the collapsing floor. |
| S1 pushing | 228 | The engine adds bit 5 on 63 rolling samples in `ghz3_completerun` at 2,691–2,759, another 67 at 5,966–6,036, and 98 airborne samples in `sbz2_completerun` at 6,435–6,532. |
| S2 and KiS2 pushing | 3 | The engine clears bit 5 one sample earlier at X `$03E5` and Y `$016C`. Check `seg28_dez1` at 1,391, `seg29_dez1` at 1,330 and `dez_ending` at 1,558. |
| S3K Tails facing | 26 | All 26 samples at 16,217–16,242 in `aiz1_to_hcz_fullrun` have Tails parked at `($7F00,0)`. The status is `$03` versus `$02`. Facing agrees again on his return at 16,243. |

**Scrap Brain gives a specific test of contact.** In the emerald run
at 4,099, the native support is object `$69` in slot 60 at X `$0540`.
Sonic is at `$04FA`, 70 pixels left of centre. At 4,100 the distance
is 66. At 4,101 it is 63 and the engine first reports the same support.
The other run has the same object type in slot 98 at X `$0640`, with
Sonic 69 pixels to its left at row 1,134.

`Spin_Trapdoor` (_incObj/69 SBZ Spinning Platforms and Trapdoors.asm:66-88)
uses a broad half-width of 75. `Solid_Landed` (_incObj/sub SolidObject.asm:316-333)
then reads `obActWid`, set by `Spin_Main` (_incObj/69 SBZ Spinning Platforms and Trapdoors.asm:22-31)
to 128 on the shipped branch. The fixed branch uses 64. The
[engine object](../../../src/main/java/com/openggf/game/sonic1/objects/Sonic1SpinPlatformObjectInstance.java#L434-L476)
exposes 128 for visibility. Its [inherited landing width](../../../src/main/java/com/openggf/level/objects/SolidObjectProvider.java#L499-L501)
is 75 minus 11, so the [second check](../../../src/main/java/com/openggf/level/objects/ObjectSolidContactController.java#L3376-L3416)
admits 63 but excludes 66, 69 and 70. Preserve the first width and
the separate spinning variant when testing this.

The other nine differences are new landings on object `$83`.
`FFloor_Solid` (_incObj/82, 83 SBZ Eggman Cutscene and Crumbling Floor.asm:265-280)
sets `obActWid` to the remaining half-width before adding 11 for collision.
At centre `$2080` the initial widths are 128 and 139. The [engine
floor](../../../src/main/java/com/openggf/game/sonic1/objects/bosses/Sonic1FalseFloorInstance.java#L288-L332)
already uses the moving width for balance. As a top-only solid it
inherits the larger width for landing. That extends the left edge from
`$2000` to `$1FF5`. In the emerald run the engine reported support at
`$1FF6` and `$1FFB` while the cartridge waited for `$2001`. In the other
recording both early approaches began in the same 11-pixel strip.

**Pushing has three different owners in these cases.** On GHZ3 the
two roll impacts start at X `$0831` and `$1D31`. The cartridge restores
inertia and explicitly clears bit 5 on both objects in
`Smash_Solid` (_incObj/3C GHZ, SLZ Smashable Wall.asm:30-73). The [breakable wall](../../../src/main/java/com/openggf/game/sonic1/objects/Sonic1BreakableWallObjectInstance.java#L244-L254)
expects an implicit clear. At `($1294,$0690)` in SBZ2 the teleporter
snaps Sonic into place and both velocities become zero.
`Tele_Action` (_incObj/72 SBZ Teleporter.asm:47-87) clears bit 5 before setting air.
The [capture code](../../../src/main/java/com/openggf/game/sonic1/objects/Sonic1TeleporterObjectInstance.java#L301-L313)
clears support, bit 3. These are distinct properties.

The three DEZ cases have the same barrier in slot 23. The final
`object_near` event for `$C6` at `$03F8` has status `$20` on the differing
row and `object_removed` follows one row later. Contact reaches exactly
`$03F8 − $13 = $03E5`. `ObjC6_State3_State2` (s2.asm:82391-82395) runs
the solid check before the animation and
`ObjC6_State3_State3` (s2.asm:82398-82401) clears pushing on deletion. Trace the [opening
handoff](../../../src/main/java/com/openggf/game/sonic2/objects/bosses/Sonic2DEZEggmanInstance.java#L617-L650)
and `isSolidFor` through that last active tick. The recorded location and
owner agree across Sonic and Knuckles. These observations alone cannot
distinguish early retirement from the loss of an active push.

**I tested the four S1 changes in disposable trees.** On tree
`eb8760f44c`, using the object's active width for the second landing
check removed all three late trapdoor samples. Using the current
shrinking floor width removed all nine early samples. I left the first
collision check and the top-only classification intact. Neither change
depended on a movie, level position or frame. In a final run I also
cleared pushing when breaking the wall and entering the teleporter. All
228 affected pushing samples matched. The changes left the 199
post-hit support differences intact.

The trapdoor pair had 189,758 complete lead comparisons each. The
floor-only and both-width runs added GHZ3 and each reached 199,412.
The last run repeated all 199,412 and added 5,852 complete samples
per player in S2 Emerald Hill. All the collected movement tuples
matched and repeated streams were byte-identical. I compared the new
[per-actor counter](../../../tools/traces/MovementSampleAudit.java)
with the saved vectors for 24, 24 and 25 paths respectively. Every
count agreed, with zero different complete samples. These checks give
four bounded changes to test more widely. None ships in this audit.
Exercise the small spin platform, a shrinking floor and both sides
of the landing interval before changing the shared contact contract.

**The support flag cannot identify the supporting object.** When both
actors reported support I compared the positive slot numbers separately.
Of 419,633 lead samples, 328,639 had equal positive numbers, 41,757 had
different positive numbers and 49,237 lacked a positive pair. The
100,640 partner samples split 77,867, 8,005 and 14,768 respectively.
The engine obtains an index only when the ride owner exposes one.
A different slot can represent the same object. Compare placement,
type, position, current owner and lifetime before inferring the wrong
support. A match by number alone can also conceal slot reuse.

### Is the reference right at those inputs?

I played the original movies on the verified cartridges from power-on
and sampled both slots after each input. [The independent comparison](../../../tools/bizhawk/compare_movie_motion.py)
found **zero differences** across the first 279 disjoint V5 windows.
I repeated the comparison on `34b3e0ade3` with the same result.
This includes 2,338,623 primary rows and 1,033,031 occupied partner rows.
All ten movement fields, routine, status and second-slot presence agreed.
This measures reference integrity. It includes stored setup rows where
the engine may make no movement comparison. Each movie has its own clock.

| Cartridge movie | Ordinary recordings | Primary | Occupied partner |
| --- | ---: | ---: | ---: |
| S1 with emeralds | 28 | 186,748 | 0 |
| S2 with emeralds | 28 | 189,620 | 162,057 |
| KiS2 with emeralds | 29 | 201,507 | 0 |
| S3K normal, Sonic and Tails | 15 | 465,378 | 463,018 |
| S3K Knuckles, long | 53 | 335,772 | 0 |
| S3K Knuckles, multi-bonus | 22 | 90,909 | 0 |
| S3K Tails | 55 | 426,720 | 0 |
| S3K Sonic and Tails with emeralds | 49 | 441,969 | 407,956 |

As a control I moved only the reference lookup one movie input earlier,
then one later. That broke agreement on 1,926,056 and 1,925,941 primary
rows respectively. The unshifted inputs also reproduce the specific
stops and velocities below. At 44,245–44,247 Tails' horizontal speed is
`$01AE`, `$0000`, `$0018`. A single stopped frame matters. At
224,593–224,595 Knuckles' X speed stays positive, `$016A`, `$015F`,
`$0155`. At 434,034 the player position becomes nonzero with routine
zero. The format-specific checks for the 66 special stages in those
movies are separate.

I extended this to **all 29 unique movies behind the 323 ordinary
cartridge recordings** outside the S1 credits demos. The other 21
movies supplied 51 further V5 windows, with 507,403 primary rows and
267,488 occupied partner rows. Across the 330 windows, all 2,846,026
primary and 1,300,519 occupied partner records agreed with the separate
power-on observations. This reference check includes seven S1
presentation windows with 5,369 stored primary rows. Excluding those
leaves 2,840,657 stored primary rows for those 323 gameplay recordings.
It still includes setup and unoccupied slot contents.

I then matched the engine result directly to the sample from the cartridge
for the same movie, actor and completed input. The 2,813,494 primary
and 1,295,752 partner comparisons contained no duplicate movie-input
keys for the same actor. All 3,962 S1 cases lacking an engine player
had native slot ID zero. The other 379,556 S1 comparisons had ID one.
`Flash_Collect` (_incObj/4B, 7C Giant Ring and Flash.asm:110-135)
clears the slot header. Reading the old coordinates alone misses that.
On S3K there were 121 all-zero lead tuples. Keep setup in the sample
counts and out of any claim about player control.

**Six samples need a distinction between the physical input and the
completed gameplay step.** In the Tails run they are `hpz_2` at inputs
437,425 and 437,427. In the emerald team run they are `hpz` at 456,172
and 456,174, both players at the latter, and `hpz_2` at 462,416. Five
lead and one partner sample match the completed step and differ from
the literal same-input snapshot. No other ten-field sample in these
323 recordings differed from the physical observation. This is why the
lead result is stated against the completed gameplay step.

**The recording identifies each completed pass independently of player
position.** I rebuilt the 323-recording comparison directly from the 29
power-on movies. I used the original observation keys and the 22
`partial_object_pass` events in the three Hidden Palace files. Fourteen
were in the team movie and eight in the Tails movie. Together they map
22 lead and 14 partner samples to the next input. Thirty of those
samples had identical movement on both inputs. The other six are the
ones listed above. The [marker checks](../../../src/main/java/com/openggf/trace/TraceData.java#L321-L380)
and the [gameplay rule](../../../src/main/java/com/openggf/trace/TraceReplayBootstrap.java#L1066-L1103)
determine the pairs before any comparison of movement.

The [combined SHA-256](#reproduce-the-movement-counts) of all **4,105,284**
paired samples was identical for the engine and the marker-based cartridge
comparison. As a negative control I took the final row of **every**
uninterrupted span with the same gameplay counter. This produced
161 differences, all in S3K. A stationary counter alone cannot identify
the end of an object update. Keep any grouping of scattered rings by
counter separate from this player test.

**One profile needs two indices.** In `aiz_end_to_end` the
[recorder keeps its arming frame](https://github.com/OpenGGF/TraceChaser/blob/24fc9d4b319ed435aa88cdbccd5dbde8ac322596/bizhawk-headless/src/Recording/S3KTraceCaptureRunner.cs#L417-L435)
and [writes the next command](https://github.com/OpenGGF/TraceChaser/blob/24fc9d4b319ed435aa88cdbccd5dbde8ac322596/bizhawk-headless/src/Recording/S3KTraceCaptureRunner.cs#L472-L482).
Row zero contains the state **after** input 510 and the controller
for input 511. All 20,798 commands agreed at `511 + row`. Moving the
commands one earlier broke 670 of them. Checking the state after
`511 + row` instead of `510 + row` gave 16,227 primary movement
differences. The documented arming rule gave zero for both characters.
I applied the rule to the independent reader only.

### Where movement first diverges

I repeated the full sweep on `3a51ea7170` with an observer that reads
comparison results. It reproduced 1,012 cases, nine failures, 15 errors
and ten skips. I counted one attempt per fixture, preferring the longest
movement window. **5,648 of 1,165,908 complete primary samples differed.**
All four affected recordings are in S3K. None of the 754,745 complete
partner samples differed. These are the windows I could observe. The
suite stops early on some routes and never reaches others.

| `3a51ea7170`, ordinary movement | Paths with samples | Primary, ten fields | Primary, eight only | Partner, ten fields |
| --- | ---: | ---: | ---: | ---: |
| S1 | 52 | 188,706 | 199,085 | 0 |
| S2 | 51 | 198,819 | 188,843 | 328,158 |
| KiS2 | 30 | 201,464 | 1,817 | 0 |
| S3K | 63 | 504,819 | 0 | 426,587 |
| CD | 21 | 72,100 | 0 | 0 |

The S2 transition failures did not show a movement error in these
samples. The eight-field rows still need their fractions checked. In
the table below a row counts once even when several fields differed.
The absolute input index is the segment's BK2 offset plus its zero-based row.

| Route and recording | First movement difference, ROM → engine | Different / sampled | What it means |
| --- | --- | ---: | --- |
| Knuckles, multi-bonus `aiz_5` | Row 2,564, input 26,615. Y `$067D` → `$0677`. | 865 / 3,423 | Rings differ earlier, 1 → 0 at 1,911. The player becomes airborne only in the engine at 2,613. X speed, Y speed, ground speed and X fraction differ at 2,614. The later loss of the source level is not the first problem. |
| Solo Tails, long route `aiz_5` | Row 7,606, input 44,246. X `$4AF5` → `$4AF7` and X speed `$0000` → `$01B8`. | 306 / 7,909 | The ROM stops Tails. The engine carries on. X fraction differs at 7,607 and the airborne flag at 7,834. The animation split at 6,633 precedes the first movement difference. |
| Sonic and Tails, `pachinko` | Row 3,033, input 434,034. Centre `($09C0,$0368)` → `($0000,$0000)`. | 1 / 2,910 | The recorded routine, gameplay counter and speeds are zero. The discrepancy is at destination setup. Check when the next controller step can run. The sample does not show a moving player drifting. The 2,908 complete partner samples matched. |
| Knuckles, standalone `lbz_2` Big Arm | Row 1,815, input 224,594. X speed +351 → −351, Y speed −16 → +16. | 4,476 / 6,291 | The queue first differs at 1,454. Both velocity signs flip on one step. Integer X and both fractions then differ at 1,816. The standalone report counts 331 groups across all fields. A group can span many rows. Check boss contact and the preceding load sequence separately. |

For Tails, the recorded slot 9 at row 7,606 is `$620EA` at
`($4B08,$0178)`. Its X distance from the stopped centre is `$13`.
`ChildObjDat_6655A` (sonic3k.asm:135027-135029) names the child.
`loc_620EA` (sonic3k.asm:128958-128967) checks its parent and dispatches
`SolidObjectFull2` with `$13`, `$20` and `$40`.
[The proposed child](https://github.com/OpenGGF/OpenGGF/blob/e5b841a86cc8547b87a21af3f61f264b69fb3207/src/main/java/com/openggf/game/sonic3k/objects/CutsceneKnucklesAiz2Instance.java#L112-L159)
was absent from `3a51ea7170`. I isolated this change using only
`CutsceneKnucklesAiz2Instance.java` from `e5b841a86c` on that base.
Running `TestS3kTailsFullChainRunChain` under `-Ptrace-replay-r7` now
completed `aiz_5` with **zero physics errors**. The remaining three
errors at 6,633, 6,634 and 6,650 were animation or mapping fields.
The run later lost the source in `gumball`, segment 12, at movie cursor
54,684. The collision explains the failed stop. That one change alone
does not qualify the route. It is now part of the merged replay changes.

Treat the long Knuckles `aiz_2` loss at movie cursor 12,780 as a separate
progression failure. The recorded routine is `$08` and the level counter
is held on either side of the preceding sample. The HCZ sidekick
animation and Marble Garden camera errors also stay separate. Those
counts are poor substitutes for failed movement samples.

### What the ordinary checks missed

In [the standalone driver](../../../src/test/java/com/openggf/tests/trace/AbstractTraceReplayTest.java)
`captureEngineDiagnostics` obtains both raw fractions. The following
`formattedWithCameraAnimationAndRings` call drops them before binding.
I found 41 unique recordings with an exact check of eight fields on
**389,745 rows** and no primary fraction comparison. The counts are
199,085 rows in 21 S1 recordings, 188,843 in 19 S2 recordings and
1,817 in one lock-on recording. The repeated GHZ1 and EHZ1 attempts
were counted once. Other paths, including sidekick checks, can compare
fractions on the same input. Distinguish this omission from an observed
physics error.

In a test-only copy of `ea295e99d5` I passed both fractions to the
existing comparator. All 41 cases passed with no skips and all 41 reports
now named all ten fields. There were no errors or warnings. The reports
totalled 392,088 frames. The difference of 2,343 from the movement count
comes from rows that never made the ordinary primary comparison. A field
list alone cannot prove coverage of the remaining rows.

I repeated the diagnostic on `eb8760f44c` with the per-row observer.
It found **all 389,745 previously omitted fraction pairs present and
equal**, on exactly the 41 affected paths. All 156,901 partner samples
on those paths matched too. The 2,343 rows without primary comparisons
were 1,975 S1 and 368 S2 inputs. None changed the recorded ten movement
values from the previous row. Restore fraction checking permanently and
retain the one-unit controls. These rows give no reason to retune physics.

### Do the proposed changes still check those same samples?

Yes, for the movement fields I collected. I compared the unchanged
reference tuple and the observed engine tuple at each fixture, row and
player on `3a51ea7170` and [the proposed combination](#what-happens-if-the-proposed-fixes-land-together)
at tree `eb8760f44c`. The latter includes a test-only repair to keep the
verified lock-on catalogue across a reset. All 1,165,908 complete primary
samples and 754,745 partner samples observed before the merge remained present.
**No expected movement value changed. All 5,648 earlier differences
cleared.** The same holds for Big Arm using either the separate start
or the long chain. The table counts it only once.

| Proposed combination | Primary, ten fields | Primary, eight only | Partner, ten fields | Other rows within these comparisons |
| --- | ---: | ---: | ---: | ---: |
| S1 | 188,706 | 199,085 | 0 | 3,915 |
| S2 | 198,819 | 188,843 | 328,158 | 529 |
| KiS2 | 201,464 | 1,817 | 0 | 43 |
| S3K | 1,839,033 | 0 | 967,594 | 0 |
| CD | 77,578 | 0 | 0 | 0 |
| **Total** | **2,505,600** | **389,745** | **1,295,752** | **4,487** |

All fields in these movement samples matched the comparison targets.
The first two columns and last column partition 2,899,832 ordinary
comparison rows from 354 paths. Partner samples overlap. 1,138,851
had both sets of ten fields. The other 156,901 partner checks were on
the S2 path that omitted the primary fractions. For every complete primary
sample with an occupied partner slot, the partner check was complete
too. Substituting the 41 fraction reruns for their earlier attempts gives
**2,895,345 complete and matching primary samples**. Keep that diagnostic
total separate from the standard result. Only 643,348 primary rows
compared routine and status. The cartridge chain omitted those two independent checks.

There were **eleven differences from simply reading the same physical
row**, all explained by when the remaining work on that step completes.
For five CD primary samples, five S3K primary samples and one S3K partner
sample the expected and actual tuple matched the final record with the
same gameplay counter. The S3K cases occur on Hidden Palace returns.
The CD cases are in R11A and R81A. Check those boundaries against the
[replay phase rules](https://github.com/OpenGGF/OpenGGF/blob/e5b841a86cc8547b87a21af3f61f264b69fb3207/src/main/java/com/openggf/trace/TraceReplayBootstrap.java).
These are completed-step comparisons. An assertion of equality at
every physical row would be false.

I checked **all remaining ordinary rows** in the combined diagnostic,
including setup, held frames and recording boundaries. Count a change
against the preceding row of the same recording only while that slot
stays occupied. A newly occupied slot has no such predecessor.

| Occupied rows without a full movement sample | Unchanged | Changed | First present | Total |
| --- | ---: | ---: | ---: | ---: |
| Lead | 28,815 | 75 | 1 | 28,891 |
| Partner | 4,720 | 14 | 33 | 4,767 |

This reconciles the 2,924,236 stored primary and 1,300,519 occupied
partner rows in the 354 ordinary recordings. A held value in the file
does not prove the engine held it. In the middle of compared play there
were **eleven changed lead rows and one changed partner row** without a
direct sample. The counter was held on all twelve. Eleven match the
preceding comparison through the completed-step rule above. For the
remaining Tails `hpz22` row, the centre moves from Y `$0AEC` to `$0AF0`
at 8,749 while the counter stays at zero. The routine changes from zero
to two. Comparison resumes at 8,750 with Y `$0AF0`. Treat the first row
as a setup observation.

Before the first movement comparison, all three lead changes and all
13 partner changes were in `s3k/aiz1_to_hcz_fullrun`. The partner slot
changes at rows 162–174, with routine zero and no speed. After the last
comparison, the 21 lead changes in two S1 credits demos are outside
ordinary player control. No occupied partner changed movement after its
last comparison. Check newly occupied slots separately. For instance the
last row of `slots` in the S3K emerald team run is the only row there
with a partner. There is no partner sample for that recording.

Forty S3K recordings have a movement-field change after their last
primary comparison. Each changed once, with the gameplay counter held
and native mode `$8C`. Three change speed, all from Carnival Night into
Ice Cap. For Sonic and Tails at movie inputs 138,115 (normal) and
168,513 (emeralds), X, Y and ground speeds become `$0800`, `$0280`,
`$0800`. For Tails at 174,393 they become `$0800`, `$0480`, `$0800`.
In every case the next recording's first observed movement sample is
two inputs later and matches those speeds. The normal route uses a fresh
start here. The other two preserve the handoff. Check the first resumed
step even where a transition itself has no comparison.

Some other fields differ even on a pass. I counted 48,101 unequal
`tails_cpu_interact` values and 21 unequal held-input values reported as
matches. The [binder](../../../src/main/java/com/openggf/trace/TraceBinder.java#L1018-L1141)
has exceptions for stale interaction state, controls and status.
There were 26 unequal `tails_status_byte` comparisons in
`s3k/aiz1_to_hcz_fullrun`, first `$03` versus `$02` at row 16,217.
That particular bit describes facing. Review when it can affect the next
contact before claiming exact CPU behaviour. No measured movement split
accompanied those differences.

### Continuous normal Sonic gameplay

I connected the 14 gameplay recordings from the normal Sonic and Tails
movie in their original order. Their 464,659 stored rows span Angel
Island through Death Egg. I excluded the 719 rows after the normal
ending already started. The independent entries passed on the proposed
combination, with 460,938 complete primary comparisons including the
ending and 460,191 complete partner comparisons. Restarting every
recording separately would miss the following failure.

**The continuous test stopped on the first in-level Start press** in
Hydrocity Act 2 on both `3a51ea7170` and `eb8760f44c`. Angel Island
completed with no error or warning. The proposed combination reported
26,041 comparisons in Angel Island followed by 23,441 in Hydrocity with
no recorded mismatch before the interruption. The replay rejected a
second `VINT_SERVICE` on local row 23,511. The [order guard](../../../src/main/java/com/openggf/trace/timing/HardwareTimingReplayPort.java#L193-L199)
caught it. That guard belongs in the test.

The BK2 holds Start on inputs 50,681–50,688 and presses it again at
52,648. The ROM holds the level counter at `$5B92` from 50,681 through
52,648 and advances it on input 52,649. At the first press the centre
is `($37D4,$026C)` and all three speeds are zero. A pause that prevents
further comparison is a replay coverage problem. This observation does
not show position drift or a freeze in ordinary play.

**Publishing the held inputs alone does not recover the route.** In a
test copy I let the movie cursor consume a successfully polled pause
input when the ordinary movement step left the cursor unchanged. No
gameplay state was imported. On `3a51ea7170` and `eb8760f44c` the first
1,967 held inputs were 50,681–52,647 and play resumed on 52,648. The
duration matched the ROM. The interval was one input early at each end.

On both builds all 26,041 lead and 26,039 partner samples in Angel Island
matched. Of 24,172 compared lead samples in Hydrocity, 657 differed.
The partner had 683 differences. Tails' mapping frame first differed at
25,486. The first movement differences were later.

| Character | Hydrocity row | Movie input | Recorded → observed |
| --- | ---: | ---: | --- |
| Tails | 25,526 | 52,696 | X `$37BA` → `$37B9`. X speed 0 → −36. Ground speed 0 → −12. |
| Sonic | 25,552 | 52,722 | X `$37B9` → `$37B8`. |

The source was lost at cursor 53,379. In a standalone start on the same
recording 29,285 primary and 29,283 partner samples matched. Those
standalone results do not answer the continuity question.

The input order matters here. `Pause_Main` (sonic3k.asm:1557-1574)
and `Pause_ChkStart` (sonic3k.asm:1603-1617) are reached from the
head of `LevelLoop` (sonic3k.asm:7916-7926). A Start edge from the
preceding poll can affect the next iteration. Compare the
[playback edge](../../../src/main/java/com/openggf/GameLoopPauseInput.java#L180)
with [pause admission](../../../src/main/java/com/openggf/LevelIterationAdmissionController.java#L217-L226).
Do not change the duration to fit the file.

**The previous Start poll restores the measured HCZ movement in this test.**
I repeated both controls and changed the pause decision in a third copy
of `34b3e0ade3`. It used the preceding Start edge on ordinary level polls
and kept the same movie, guards and gameplay code for movement. It held
50,682–52,648 with the counter at `$5B92` and advanced to `$5B93` on
52,649. **All 29,285 Sonic and 29,283 Tails movement comparisons passed
in continuous Hydrocity play**. The interruption and early-resume
differences reproduced on the two controls. This experiment did not
enable input playback from any comparison column.

**The continuous route then exposed a movement difference in Marble
Garden.** The independent entry passed. In the continuous experiment
the first unequal ring count was on row 9,259, input 67,912. The engine
already had one ring. The recording goes from zero to one on the following
row. That is an interaction difference. The first measured movement
difference came 7,254 recording rows later.

On row 16,512, input 75,165, Sonic's animation was `$13` against `$05`.
The recorded direct decompression job had no matching active destination
in the engine. Both centres still matched. On the next input both
characters started moving on the cartridge while their measured engine
speeds remained zero.

| First motion difference at row 16,513 · input 75,166 | Cartridge | Continuous experiment |
| --- | --- | --- |
| Sonic X fraction, X speed, ground speed | `$8C00`, 12, 12 | `$8000`, 0, 0 |
| Tails X and Y fractions | `$9E00`, `$8800` | `$9300`, `$8A00` |
| Tails X speed, Y speed and ground speed | 11, −2, 12 | 0, 0, 0 |

Tails' first whole X difference came one row later. Sonic's came at
16,517. X alone would miss the first four Sonic differences. I found
2,375 different lead samples among 39,183 and 3,988 different partner
samples among 39,181 in Marble Garden. The walk continued into Carnival
Night, with the first Y difference at row 5,525 and an order-guard stop
at row 9,035. Treat subsequent failures as potentially dependent until
controlled. This synthetic manifest has no recorded transition journals.
These observations identify a continuity risk to resolve on both sides
of the act handoff. They do not establish a defect in live player controls.

#### A scattered ring bounces before its recorded floor check

The first scattered-ring difference after Hydrocity is **earlier than
the pickup**. I repeated the walk from Hydrocity, from Marble Garden and
with the ordinary standalone driver. I logged both characters at every
comparison and the scattered rings after Sonic took damage. Starting
with Hydrocity reproduced every measured movement sample from the Angel
Island start through the interruption in Carnival Night. Starting at
Marble Garden instead matched standalone movement in both of those zones.

- Sonic loses 139 rings on Marble Garden row 9,175. On row 9,184 slot
  34 is at (7,361, 2,869) in all three measurements and in the recording.
- **Row 9,185, movie input 67,838.** In the continuous run the ring is
  already moving up. Its Y position is 2,860 and its Y speed is −606.
  The cartridge and the direct start have Y 2,872. The direct start
  still has a downward speed of 808. On row 9,186 it bounces and matches
  the cartridge at Y 2,859. The recording stores ring positions here.
  I checked the speeds separately against native play below.
- The [falling ring check](../../../src/main/java/com/openggf/level/rings/LostRingObjectInstance.java#L375-L390)
  uses the interrupt counter and ring phase.
  See `loc_1A75C` (sonic3k.asm:35664-35682). The two engine runs have the same phase,
  75, and no additional phase offset. At the split, 67,797 + 75 is a
  multiple of eight. 67,796 + 75 is one short. This changes when the
  engine tests the floor. The gameplay frame counters agree.
- The first recovered ring is slot 51, on row 9,259 in the walk and
  9,260 from the direct start. The difference changes sign. By row
  9,334 the walk has nine against eight. It reaches the results with
  60 against 59. The direct start has 59.
- [Results](../../../src/main/java/com/openggf/game/sonic3k/objects/S3kResultsScreenObjectInstance.java#L426)
  award ten units per ring. [Each dispatch](../../../src/main/java/com/openggf/game/sonic3k/objects/S3kResultsScreenObjectInstance.java#L702-L745)
  removes ten and an empty dispatch finishes the count. On row 16,170
  time is ten in both runs but the ring totals are 600 and 590.
  The walk first reaches state `$04` on 16,493 against 16,492 in
  the direct start. The last child is gone on 16,511 against 16,510.
  This accounts for a dispatch of delay before the speed split above.

The phase differs before the first Marble Garden movement. On the
Hydrocity side both counters agree at the last sampled gameplay before
the load. During the load, row 31,358 has 58,488 against 58,489 and
row 31,436 has 58,566 against 58,567. On the first Marble Garden
gameplay row the engine has **58,612 against 58,611**. The direct
start has 58,611. Both starts have level counter 1.

**The effect repeats.** In three handoffs the source recording ends
with three successive inputs on which the interrupt count does not
advance. They lead into Marble Garden, Launch Base and Sandopolis. In
each the next recording starts two increments after the final stored
source value, spanning one uncovered movie input. The walk starts the
destination one ahead. On the two-hold handoffs from Marble Garden and
Carnival Night the same test stays aligned. An offset through Launch
Base persists into Mushroom Hill. The table only compares the same
physical slot and row where the V5 scattered-ring object and both
engine observations exist and the standalone position matches V5.

| First different bounce in that comparison | Local row | Slot | Recorded and standalone Y | Walk Y | Standalone → walk Y speed |
| --- | ---: | ---: | ---: | ---: | ---: |
| Marble Garden 1 from Hydrocity | 9,185 | 34 | 2,872 | 2,860 | 808 → −606 |
| Launch Base 1 from Marble Garden | 1,544 | 28 | 1,529 | 1,527 | 944 → −708 |
| Launch Base 2 from Marble Garden | 23,563 | 47 | 1,688 | 1,684 | 1,388 → −1,041 |
| Mushroom Hill 1 from Marble Garden | 3,336 | 55 | 1,848 | 1,847 | 1,100 → −825 |
| Sandopolis 1 from Flying Battery | 13,192 | 33 | 1,912 | 1,911 | 688 → −516 |

In all five cases the floor check is due in the walk and one step away
in the independent start. The direct Launch Base start also matches
the recorded positions at both Launch Base splits and removes the
Mushroom Hill split in the table. Two Mushroom Hill slot observations
already differ on the spill row, including slot 71 at (4,207, 1,833)
against (4,208, 1,832). Both engines agree with each other there. Do not
attribute those to carry-in. The ring sample is bounded to 130 rows
after each loss. Missing slots and changes in object code are outside
that comparison.

**I verified the velocities against a new power-on replay.** I played
all 466,334 movie inputs with the pinned native core. For all 464,659
rows of the 14 gameplay recordings the interrupt count, level counter
and ring count agreed with V5. I also read every occupied normal-gravity
scattered-ring slot during the five losses above. The native position
and both native speeds matched the independent start at each listed
bounce. The ring is falling on the cartridge while the walk has already
reflected it upward.

For each spill I took the input where the count dropped to zero and
the next 129 inputs. I compared integer X and Y and both signed speeds
on the same slot. One ring at one input contributes one sample.
A missed pickup, the wrong trajectory and a different lifetime can
affect many samples. These are five selected windows where we had a
reason to investigate. They cannot estimate a failure rate elsewhere.

| Spill | First early bounce, movie input | Paired samples | Direct differences at last input of step | Joined differences at last input of step |
| --- | ---: | ---: | ---: | ---: |
| Marble Garden 1 | 67,838 | 4,047 | 0 | 2,781 |
| Launch Base 1 | 165,055 | 1,907 | 0 | 1,215 |
| Launch Base 2 | 187,074 | 2,373 | 0 | 679 |
| Mushroom Hill 1 | 213,092 | 3,867 | 0 | 2,372 |
| Sandopolis 1 | 295,387 | 2,975 | 0 | 1,469 |
| **Total** | | **15,169** | **0** | **8,516** |

- On the literal input the direct starts differed twice and the joined
  walks differed 8,518 times. In 730 of the latter samples across 383
  inputs, checking position alone would have missed a velocity difference.
  On Mushroom Hill input 213,088, slots 71 and 72 both had Y speed 502
  on the cartridge and 526 in both engine runs. The cartridge reaches
  the latter values one input later on the same gameplay counter, 3,333.
  The lag count increments on that input. These are the only two
  differences removed in the last-input comparison. The normal movie
  has no `partial_object_pass` event for this pair. This diagnostic
  grouping cannot authorise an input shift or a replay exception.
- There were 16,984 native ring observations in the five windows.
  Of the 1,815 outside the common set, 1,637 had no corresponding
  observer row in either engine run. The other 178 lacked a matching
  slot in one or both. Mushroom Hill has 128 observations where engine
  slot 8 follows the trajectory in cartridge slot 7. All four fields
  agreed on this separate comparison. I kept them out of the table.
- A ring velocity comparison is separate from a player comparison.
  The player comparison stays exact for thousands of steps after the
  first early bounce. Include spill, recovery and results in regression
  coverage even when a route's position checks pass.

**The extra count is already present on the last source input.**
I repeated all three approaches with a passive observer around the
production step and gap service. Movement streams were identical with
and without this observer. The three recording tails show the same
pattern. Six inputs from the end the walk is two counts behind. It
keeps advancing while the recorded count stands still for three
inputs. It is one ahead on the last covered source input.

| Last source input | Recorded low word | Walk after step | Gap input | Next gameplay input | Recorded → walk |
| ---: | ---: | ---: | ---: | ---: | ---: |
| 58,651 | 58,609 | 58,610 | 58,652 | 58,653 | 58,611 → 58,612 |
| 163,509 | 32,388 | 32,389 | 163,510 | 163,511 | 32,390 → 32,391 |
| 282,193 | 19,993 | 19,994 | 282,194 | 282,195 | 19,995 → 19,996 |

In each walk the intervening input is a single `UNOBSERVED` gap.
The counter advances once across it and once on the next gameplay
input. The gap maintains an existing difference. Blaming the uncovered
input alone would send the investigation too late. In the two-hold
Launch Base to Mushroom Hill control the walk is one ahead on both
sides, with no further growth.

Investigate the last represented load rows before
[the plain handoff](../../../src/test/java/com/openggf/tests/trace/runs/AbstractRunChainTest.java#L1488-L1503)
and [its admission check](../../../src/test/java/com/openggf/tests/trace/runs/AbstractRunChainTest.java#L4586-L4614). The measured relationship
is strong enough to explain why a matching level start can hide a later
movement failure. It does not identify an authorised way to reconstruct
the absent transition records. Never set clocks from comparison data,
fit a delay to a zone or move the bounce to a selected input.

#### Independent ring motion

**The five windows above do not cover every bounce.** I checked
all 14 standalone gameplay recordings in the same Sonic and Tails
movie on `99786869cf`, `e3fa9246e4` and `d39dffefeb`. The earlier
test asks what changes at a handoff. This one asks whether the separate starts themselves reproduce
object movement. It found **75 first motion differences across 11 losses**.
The ordinary replay passed all 14 recordings.

I compared directly to a fresh power-on run. Across 460,219 observed
inputs the lead matched 460,219 times, the partner 460,191 times.
Presence, ten movement fields, routine, status, ring count and level
counter all matched. The interrupt counter differed 22 times. None of
those inputs had a ring being followed. An exact ring count cannot
establish where the next ring will be available to collect.

**What the 81 losses cover.** Count a positive ring total falling to
zero with a moving scattered ring on that input. At 67 losses all slots
and motion matched at the end of the step. At 13 more the same motion
appeared in different slots. One loss already had different positions.
Each active pair of X and Y speeds at each loss was unique in that
snapshot, with the same set on both sides. This gave 1,300 pairs at
loss, including some rings already in flight. Compare X and Y, their
fractions and both speeds. Follow those two slots until the first
difference, a vacancy, a recording or observation gap or the next loss.
In 43 cases one side ceased to show the moving ring first. Keep those
ends separate. They can hide later differences.

| First movement difference | Pairs | Losses | What to check |
| --- | ---: | ---: | --- |
| Different slot, then different bounce | 14 | 9 | First free slot and the order in which objects are retired. |
| Lava Reef boss, different initial X | 32 | 1 | Apply the live current to the new owner and check which slots are still occupied. |
| Death Egg 2, reverse gravity | 29 | 1 | Ceiling distance and the adjacent tile check. These rings used the same slots. |

**Different slot.** The cartridge and engine agreed on both clocks
at all 14 splits. Each ring matched for at least 40 observations first.
Eight bounced on the cartridge while still falling in the engine.
Six did the opposite. Both the recorded velocity change and the
slot-dependent floor check agree with `loc_1A75C` (sonic3k.asm:35664-35682).
For every split only the bouncing side had a multiple of eight after
adding its descending slot counter. See the [phase calculation](../../../src/main/java/com/openggf/level/rings/RingManagerInternalAccess.java#L10-L17).
The table gives cartridge / engine. Positive speed points down here.

| Act | Loss input | First split | Slots | Previous matches | Y speeds |
| --- | ---: | ---: | ---: | ---: | ---: |
| Hydrocity 2 | 57,180 | 57,267 | 23 / 9 | 87 | +1,108 / −831 |
| Marble Garden 2 | 82,228 | 82,317 | 25 / 16 | 88 | +1,568 / −1,176 |
| Marble Garden 2 | 82,228 | 82,342 | 17 / 13 | 113 | −1,416 / +1,888 |
| Marble Garden 2 | 96,065 | 96,158 | 17 / 16 | 92 | −1,038 / +1,384 |
| IceCap 2 | 162,141 | 162,212 | 60 / 59 | 56 | +800 / −600 |
| IceCap 2 | 162,141 | 162,234 | 58 / 57 | 78 | +1,048 / −786 |
| Launch Base 2 | 189,542 | 189,582 | 19 / 18 | 40 | +136 / −102 |
| Mushroom Hill 1 | 216,631 | 216,724 | 7 / 6 | 92 | +1,228 / −921 |
| Flying Battery 1 | 246,661 | 246,722 | 34 / 37 | 60 | −672 / +896 |
| Flying Battery 2 | 261,708 | 261,788 | 12 / 13 | 80 | −822 / +1,096 |
| Sandopolis 2 | 332,916 | 332,962 | 15 / 16 | 46 | −699 / +932 |
| Sandopolis 2 | 332,916 | 332,984 | 13 / 14 | 68 | −816 / +1,088 |
| Sandopolis 2 | 332,916 | 333,005 | 10 / 11 | 89 | −984 / +1,312 |
| Sandopolis 2 | 332,916 | 333,014 | 11 / 12 | 98 | −1,146 / +1,528 |

Hydrocity is an especially small reproduction. There was one moving ring
left. At input 57,266 both versions had Y 2,042 and downward speed 1,084.
At 57,267 the interrupt word was 57,228. Slot 23 gave remainder two,
slot 9 gave zero. The cartridge reached Y 2,046. The engine bounced
to Y 2,039. Changing the clock to compensate for a slot difference
would disturb correctly allocated objects.

**When the slots disappear.** The 43 pairs that ended on one side
first came from ten losses. Every one occupied different slots. In
31 cases the engine lost the slot first, in 12 the cartridge did.
Each disappearance coincided with the slot’s own boundary check.
The second slot disappeared on its next check, 34 times one input later and nine times two to seven
inputs later. Both interrupt counters agreed through these intervals.

For example, in Marble Garden at input 96,136 slot 21 on the cartridge
and slot 20 in the engine agreed in all six fields, including Y speed
+1,508. At 96,137 slot 20 was absent and slot 21 still moved at +1,532.
Slot 21 was gone at 96,138. The eight-input check in
`loc_1A75C` (sonic3k.asm:35664-35682) also controls access to the
deletion checks in `loc_1A79C` (sonic3k.asm:35684-35690). The
[engine follows the same ordering](../../../src/main/java/com/openggf/level/rings/LostRingObjectInstance.java#L569-L591).
This identifies a second effect of changing slots. The samples alone
do not distinguish a shared timeout from a boundary crossing.

**Initial X.** Input 388,432 is row 7,973 of `hpz22_completerun`,
mode $0C, zone and act $1600, the [Lava Reef boss](../../../src/main/java/com/openggf/game/sonic3k/constants/Sonic3kZoneIds.java#L29-L35).
The recording shows Sonic's support changing from the floating
platform in slot 9 to the lava in slot 4. His routine changes from
2 to 4. He goes from 196 rings to zero. The player finishes that
input at X 2,715 plus `$8500` and Y 1,491 plus `$6800` on both sides.

All 32 velocity pairs agree. Subtracting the first movement step
places all the rings at Y 1,491. In the engine all start at X 2,715.
On the cartridge slot 10 starts at 2,716½ and the other 31 at 2,716.

**Follow the current after damage.** The standing check in
`loc_5A0AC` (sonic3k.asm:120000-120011) calls
`sub_24280` (sonic3k.asm:49245-49262). With rings and a free slot,
`loc_102A8` (sonic3k.asm:21109-21121) copies the position words to
the new ring and leaves that object in `a1`. The return restores
`a0`. Then `loc_5A0D6` (sonic3k.asm:120013-120015) adds the full
16.16 current to the X position addressed by `a1`. The first ring
is its own source in `loc_1A68C` (sonic3k.asm:35594-35600).
`loc_1A6B6` (sonic3k.asm:35618-35627) copies only the position
words. This can preserve a fraction on the first ring while giving
its children the shifted whole position.

The [engine's lava contact](../../../src/main/java/com/openggf/game/sonic3k/objects/LrzBossLavaSurfaceObjectInstance.java#L63-L85)
already explains why the player misses the current. It returns at
the spill. The [pending ring](../../../src/main/java/com/openggf/level/rings/RingManager.java#L2527-L2544)
keeps the original integer position. [Initialisation](../../../src/main/java/com/openggf/level/rings/LostRingObjectInstance.java#L184-L210)
sets its fractional position to zero. Review the owner and the
[child positions](../../../src/main/java/com/openggf/level/rings/RingManager.java#L2621-L2628)
together. Moving Sonic would break a recorded match.

**A test on `d39dffefeb` recovered all 32 starting positions.**
At the hit I measured a live current of `$00018000`, or 1½ pixels.
I applied it to the pending owner alone, retaining the fraction on
that ring and using whole positions for the children. Slot 10 started
from 2,716½. After the first move it reached the recorded 2,715 plus
`$BC00`. The unmodified engine had 2,714 plus `$3C00`. The next
five losses in this recording matched both before and after the
change, all 4,391 moving rings over 588 observed steps.

That still leaves the order of allocation. At input 388,432 the
first four slots agree, 10, 15, 21 and 26. The fifth is 38 on the
cartridge and 28 in the engine. The difference shifts every remaining
pair. Over 112 steps the 1,877 cartridge samples went from no motion
matches to 420 matches in the same slots and 1,380 in other slots.
The remaining 77 had no corresponding motion at that step. Counts
respect multiplicity.

**Why 28 more ends become visible.** With matching initial motion,
all 28 pairs in different slots can now be followed until one slot
is empty. The engine loses its ring first 22 times and the cartridge
six times. In every case the remaining ring disappears at its next
eligible check. The previous 43 early ends are unchanged.

The delay can exceed eight inputs. At 388,480 cartridge slot 49
disappears first. Engine slot 48 is still moving. Its turn would
fall at inputs 388,487 and 388,495, but neither advances gameplay.
The next eligible check is 388,503, when it disappears. For cartridge
slot 50 against engine 49 the delay is 33 inputs in the other
direction. Grouping by the phase alone would miss these delays.

**The first different slot held debris.** In the
[auxiliary log](../../../src/test/resources/traces/s3k/hpz22_completerun/aux_state.jsonl.gz)
slot 28 changes to `$1ABB6` on row 7,972 and disappears on 7,973.
`Obj_FlickerMove` (sonic3k.asm:179086-179097) checks the range.
`Go_Delete_Sprite_3` (sonic3k.asm:179245-179249) installs
`Delete_Current_Sprite` (sonic3k.asm:36148-36150) for the next
dispatch. While slot 10 is allocating the children,
`loc_1A6AE` (sonic3k.asm:35614-35616) calls
`AllocateObjectAfterCurrent` (sonic3k.asm:37957-37971) and the
pending slot still counts as occupied. The [engine’s debris update](../../../src/main/java/com/openggf/game/sonic3k/objects/LrzBossPlatformObjectInstance.java#L55-L66)
instead calls [immediate expiry](../../../src/main/java/com/openggf/game/sonic3k/objects/LrzBossPlatformObjectInstance.java#L211-L215)
when the debris leaves the vertical range. Check the occupied slots
before the owner runs. A snapshot after removal would hide the cause.

**Reverse gravity.** Two losses in Death Egg 2 use
`Obj_Bouncing_Ring_Reverse_Gravity` (sonic3k.asm:35574-35585). The
recording directory is `ssz_completerun`. The actual zone and act
at the first loss are $0B01. On input 455,325 in slot 30 both versions
bounce to speed −708, at Y 584 on the cartridge and 594 in the engine.
Of 29 first differences after this loss, 27 affect only Y. At 455,331
and 455,333 the cartridge also bounces while the engine misses.
`RingCheckFloorDist_ReverseGravity` (sonic3k.asm:20447-20460) mirrors
the within-tile Y and uses an upward probe. The [ring calculation](../../../src/main/java/com/openggf/physics/ObjectTerrainUtils.java#L202-L225)
uses an upright height and a distance from the top of the tile.
The [existing test](../../../src/test/java/com/openggf/level/rings/TestLostRingObjectInstance.java#L235-L250)
counts probe calls. It cannot check where an actual ceiling places a ring.

**A controlled change removed the reverse-gravity differences.** In a
separate copy of `99786869cf` I changed just the single-layer distance
calculation to the existing [upward scan](../../../src/main/java/com/openggf/physics/ObjectTerrainUtils.java#L679-L746).
I kept the same solidity, layer selection, clock, slot, motion and input
code. Both runs passed the same 14 tests. Only the independent observations
exposed what changed.

| Reverse-gravity spill | Cartridge samples of moving rings at step end | Same slot and all six motion fields before | With the upward scan |
| --- | ---: | ---: | ---: |
| 455,321 · 32 moving rings at loss | 6,340 | 1,075 | 6,340 |
| 458,836 · one moving ring at loss | 83 | 83 | 83 |

At 455,325 slot 30 reached the recorded Y 584. At 455,331 slot 28
bounced to speed −606 instead of continuing at +808. During the first
loss the original code had 190 additional moving slot observations.
The control had none. All slot and motion sets agreed on all 269
observed steps with moving rings around the first loss and 83 around the
second. Comparing the engine streams directly, the only changes were in
`ssz_completerun` between inputs 455,325 and 455,611. Neither player,
the clocks nor the ring total changed on any of the 460,219 samples.

All 29 first differences from the first reverse-gravity loss cleared.
The 46 others and the 43 early ends were identical by loss, slot and
input. This narrows the investigation to a collision calculation.
It is still a single movie. Across all 244 installed S3K auxiliary
files only `ssz_completerun` recorded object-state events for `$1A662`.
Test a second independent reverse-gravity spill and adjacent tiles
before adopting a gameplay change.

On `d39dffefeb` I repeated the 14 recordings with both controls.
The current changed only the 112 steps in the Lava Reef recording.
Adding the upward scan changed 266 in the Death Egg recording.
Both actors, the counters, ring total and compared rows agreed
between all three passes. **Only the 14 different-slot bounces at
nine losses remained** of the original 75 first motion differences.
The 71 ends remained, including the 28 newly visible in Lava Reef.
None of these experiments changes the release build.

**Holding the occupied slot through allocation resolved this impact.**
The live engine fragment in slot 28 had the recorded coordinates
(2,964, 1,770). The camera was at (2,560, 1,376). The horizontal
check passed and the vertical test gave 522, beyond the 512 limit.
The fragment expired at interrupt counter 60,691. On 60,692 the ring
owner in slot 10 ran before slot 28 could process a pending deletion.

I changed just the vertical expiry of these fragments in the test
build, leaving a pending deletion for the next dispatch. With the
current and ceiling controls still enabled, **all 1,877 moving ring
samples across those 112 steps matched in the same slots**, with no
extra rings, both at the literal input and the completed step. Only
85 steps in that recording changed. The 28 extra early ends vanished.
Both players, clocks and counts stayed identical over all 460,219
steps. Logging alone had left the previous observations byte identical.

This moves the exact losses from 67 to 68 of 81. The other 43 early
ends and 14 bounces remain individually unchanged. Even disregarding
slot order, 1,727 completed steps still have different sets of moving
rings, counting repeated values. The next test needs a second movie
and another fragment leaving the viewport before changing gameplay.

**Coverage limits.** On literal inputs there were 224,503 observed
moving ring samples on the cartridge and 224,680 in the engine.
220,477 shared a slot. Of those, 209,628 matched all six fields.
A further 5,522 motion samples matched in different slots. The two
sets of motions still differed on 2,106 inputs after accounting for
multiplicity. Grouping by the last input of the same gameplay step
raises same-slot matches to 209,630 and leaves 2,105 unequal inputs.
This inventory includes additions and removals. The 75 first
differences use only the pairs that could be followed from a loss.
No player divergence or change in the final tally follows from those
75 observations alone.

#### Starting at every gameplay recording

To separate dependent failures I repeated the same experiment from
each of the 14 gameplay recordings. **No starting point certified a
continuous finish.** The traces overlap. Never sum the rows as extra
coverage. A start partway through the movie also discards earlier
state. It can both remove a defect and expose setup differences that
a real run would never encounter.

| Start in the normal movie | First movement evidence and stopping condition |
| --- | --- |
| Angel Island or Hydrocity | With the previous Start poll, both reach the same Marble Garden split on input 75,166 and stop in Carnival Night at row 9,035. |
| Marble Garden | Both players match through Marble Garden, Carnival Night, IceCap and Launch Base. The first movement split is Tails in Mushroom Hill at input 220,929. The walk cannot enter Flying Battery on input 237,913. |
| Carnival Night | Row zero already has Y speed 56 against zero. Playback loses ownership at cursor 102,026. Check launch state first. |
| IceCap | Both players match in IceCap and Launch Base. The same Tails split appears at 220,929. Entry to Flying Battery is refused. |
| Launch Base | Both match throughout Launch Base. The first split in Mushroom Hill is now at 223,784 for both characters. Entry to Flying Battery is refused. |
| Mushroom Hill | Row zero has Y speed 56 against zero again. Entry to Flying Battery is refused. |
| Flying Battery | Both match for 44,134 lead and 44,132 partner comparisons. Sandopolis first differs in movement at 326,225. Playback loses ownership at 327,542. |
| Sandopolis or Lava Reef | Sandopolis alone gives 59,317 and 59,315 exact samples. In both walks only the last compared lead air flag changes in Lava Reef, at row 38,710. Both then match 3,502 samples each in `hpz22` before the module queue fills. |
| `hpz22` | Both match 9,290 samples each. The second interrupt service on row 9,333 is rejected. |
| `hpz` | On row 2,459 the lead lands at Y 2,623 against an airborne 2,626. Ground speed is −280 against −375. The partner first differs at 2,481. The module queue fills. |
| Sky Sanctuary | Only the last lead sample differs, row 44,104. X is 48 against 96 and ground speed is 1,536 against zero. A pending transfer needs a matching next-segment record. |
| Death Egg | The 6,035 lead and 6,033 partner samples match. A pending transfer remains when the synthetic run ends. |

From Marble Garden, the four complete pairs before Mushroom Hill are
39,183/39,181, 39,878/39,876, 25,226/25,224 and 46,057/46,055.
Movement matches even with the first missing Launch Base ring at
row 3,647. All five recorded movement streams through Mushroom Hill
reproduce byte for byte with both pause controls disabled. There is
no further Start press after input 52,648.

**Mushroom Hill has two distinct observations.** At local row 11,173
Tails is at Y 1,904 against 1,905. His velocity is (512, −1,024)
against (288, −992) and he is no longer rolling. That split disappears
from the Launch Base start. At row 14,028 both players in that walk are
16 pixels low, at Y 2,028 and 2,032 against 2,012 and 2,016. Sonic
also has this split after the earlier starts. The matching ring
cadence in the shorter walk does not resolve it.

**Sandopolis warrants its own replay.** From Flying Battery the first
ring deficit is on row 13,283. At 44,030 the recording has Sonic
grounded at speed 192. The engine has him airborne with velocity
(512, −1,024) and zero ground speed. Tails first differs at 44,032.
The standalone run passes. Test the point of contact and the preceding
state before changing movement.

**Recheck after #786.** On `e3fa9246e4` I repeated all 14 starts, the
two additional pause controls and the second Marble Garden start
with ordinary input handling. The 17 joined tests reproduced their
earlier stopping points. All eight separate control recordings passed.
The 47 movement streams and 47 contact streams matched the earlier
runs on `34b3e0ade3` byte for byte, including partial observations.
I compared object, ring count and clock records from the five instrumented
starts and the separate runs. All three sets matched by value and
multiplicity.

I also went back to the power-on recording for both players from six
inputs before to 14 after each of 75,166, 220,929 and 326,225. These
are the first movement differences in their respective Marble Garden,
Mushroom Hill and Sandopolis walks. On all 63 inputs the target in
the joined report agreed with both the direct cartridge observation
and the separate start on all ten fields for each player.

**Recheck after the Knuckles change.** On `d39dffefeb` the same
17 joined checks again failed and all eight separate controls passed.
I compared the run summaries, pause observations and stopping messages
with `e3fa9246e4`. They agreed. I also read all 47 new movement streams
and matched the first differences to the starting points above.
The three walks from Hydrocity, Marble Garden and Flying Battery had
respectively 6,363 differing actor samples within Marble Garden,
30,779 within Mushroom Hill and 2,624 within Sandopolis. These include
the effects of earlier differences. Never count them as independent bugs.

The three 21-input windows reproduced the same ten fields on each side
for both players. All 126 separate-start observations matched the
cartridge. At the five spills I independently repeated the same-slot
comparison. It again found 8,518 joined differences and two separate
differences on literal inputs, then **8,516 and zero** at step end.
All 35 points in the five seven-input bounce examples agreed with the
earlier measurements. I did not retain the earlier full streams for
a second byte comparison.

The two row-zero differences, last-only differences and incomplete
transfers are separate setup or coverage questions. Retain the ordinary
driver as a control. Obtain the missing transition evidence, then repeat
the unbroken movie and the independent starts. The experiment cannot
establish which of these differences occur in ordinary live play.

### Special stages and other rows

The remaining **375,437** of the 3,275,269 reported comparisons divide
as follows. Each stage family uses its own comparator. Count a coordinate
only where the test actually checked it.

| Path | Rows in the reports | Direct motion evidence on this combination |
| --- | ---: | --- |
| Seven S1 special stages | 24,929 | 24,284 comparisons of position, velocity and inertia. Rotation has its own window. |
| Ten S2 special stages | 67,269 | 37,430 checks of X, Y, depth and angle for each character. X and Y here are the integer words. |
| Seven KiS2 special stages | 46,535 | 27,601 checks of the lead character in the same track coordinates. |
| 46 S3K special stages | 216,114 | 216,114 checks of player X, Y, angle and velocity. |
| Two CD special stages | 7,250 | The [CD session](../../../src/main/java/com/openggf/trace/replay/runs/CdSpecialProgramReplay.java#L119-L150) compares X, Y, Z, both speeds and programme state and rejects an altered position. |
| Other checks | 13,340 | 5,369 presentation rows in S1, 6,961 CD title rows and 1,010 CD result rows. Exclude from movement counts. |

**I also checked the missing halfpipe fractions.** The ten S2 and
seven KiS2 stages passed in a test copy of `34b3e0ade3` with the verified
cartridge restored. I read each player's two 16-bit position fractions
from the live player at the same point as the existing comparison and
compared them with the selected recorded state. **All 102,461 pairs
matched.** The two S2 characters contributed 37,430 each and Knuckles
27,601. In 23,818, 23,677 and 14,654 respectively at least one of the
two fractions was nonzero. A constant-zero reader would fail this check.
This augments the original coordinate checks for those windows only.

These are passing windows. They do not establish continuous physics on
an unrecorded route. An engine can pass a dedicated stage replay while
losing carried state when it returns to the level.

## What the smaller suite stopped telling us

The [0.7 release record](../../changelog/v0.7-release-summary.md) reported
38,120 cases with 30 inherited failures, 49 skips and 835 passing guards.
`60fa8b63b3` removed 3,370 files under `src/test/java` on 11 December. Of those,
3,366 paths were still absent on `34b3e0ade3` and 3,365 on `d39dffefeb`.
The one returning path contains [three new sound tests](../../../src/test/java/com/openggf/game/sonic2/audio/TestSonic2SoundRequestPipeline.java).
None shares a method name with the 13 tests that used to be there.
Commit `71f0c6e4e2` also removed the pilot runner and its inventory. `-Pfull-suite` remains the required local profile,
but the reviewed source has no ordinary `@Tag("slow-suite")` cases left.
The count alone cannot show how much risk was retired or transferred.

**Three optional profiles succeed with zero tests.** On `ea295e99d5` I
ran `python3 tools/testing/maven_queue.py -Dmse=off -P<profile> test -B`
for `exhaustive-audit`, `fbz-routes` and `audio-stress` in independent
report directories. Each selected JUnit Platform, reported zero tests,
wrote no testcase XML and exited successfully. The AIZ and HCZ entry
matrices, Flying Battery cases and audio stream check below required
their earlier sources. Either retire the commands and claims or retain
the intended checks and reject empty selections. These profiles are
separate from the required release suite.

I also compared every Java path under the main, racing and Boss Rush
test-source roots on `4dc3f63510` and `34b3e0ade3`. This includes helpers
and probes. The table counts paths, so a change of name can contribute
to both *absent* and *added*. The game rows cover only the corresponding
`com/openggf/game` subtree. Shared tests and recordings elsewhere can
exercise the same game. The example projects are assessed separately.

| Source directory | Before | Absent in `34b3e0ade3` | Added | In `34b3e0ade3` |
| --- | ---: | ---: | ---: | ---: |
| `game/sonic1` | 220 | 205 | 0 | 15 |
| `game/sonic2` | 483 | 408 | 2 | 77 |
| `game/sonic3k` | 1,110 | 1,059 | 6 | 57 |
| `game/soniccd` | 312 | 293 | 0 | 19 |
| `game/rewind` | 240 | 140 | 0 | 100 |
| `tests/trace` | 531 | 334 | 8 | 205 |
| Other `tests` | 579 | 419 | 4 | 164 |
| `level` | 379 | 105 | 15 | 289 |
| `mods` | 270 | 176 | 2 | 96 |
| `tools` | 334 | 266 | 3 | 71 |
| `audio` and `graphics` | 327 | 84 | 2 | 245 |
| `editor` and `stageplay` | 142 | 37 | 0 | 105 |
| Racing | 118 | 7 | 0 | 111 |
| Boss Rush | 0 | 0 | 7 | 7 |
| Remaining paths | 1,029 | 174 | 28 | 883 |
| **Total** | **6,074** | **3,707** | **77** | **2,444** |

The 3,707 comprise the 3,366 above, seven more in racing and 334 in a
separate consolidation, `f8b0adedae`. Trace consolidation has a replacement
in the segment localiser and fleet sweep. Restoring every former class
would obscure which behaviour still lacks an owner. The four paths that
returned after the main cut were `TestOfficialModsSupportedSurface`,
`TestPurposeStarters`, `TestSampleModsPackage` and `TestMgzEndBossKnuxInstance`.
The last returned in #775, which also added nine other paths.

I extracted distinct `Test[A-Z]` names from the 43 Markdown files in
[the level validation directory](../validation/levels/) and matched them to
tracked Java test basenames at `4dc3f63510` and the audited tip. Of 1,151
names with an earlier file, 963 no longer resolve. Forty-one documents have
unresolved names. Historical prose, renamed cases, nested classes and
consolidation all limit this metric. It measures broken evidence links,
not 963 broken behaviours. For each release-critical route, record the
current executable owner, an equivalent selection and its observed result,
or mark the evidence historical.

The same problem occurs in decision documents. Using exact Java basenames
under `src/test/java`, `racing`, `bossrush` and `examples`, the following
references existed just before the removal. Only names beginning with
`Test` followed by a capital letter are counted. A later replacement with
another name requires a manual map.

| Reference | Earlier names | Now absent |
| --- | ---: | ---: |
| [Level coverage backlog](../../status/level-test-coverage.md) | 45 | 28 |
| [S3K bugs](../../status/s3k-known-bugs.md) | 47 | 30 |
| [Known discrepancies](../../status/known-discrepancies.md) | 47 | 14 |
| [Audio log](../../status/audio-frontier-log.md) | 13 | 13 |
| [API publication runbook](../../project/v0.8-mod-api-publication-runbook.md) | 9 | 0 |
| [0.8 roadmap](../../project/v0.8-roadmap.md) | 6 | 2 |

The two roadmap references, `TestFastFmCoreTolerance` and
`TestSetupGuideLibrary`, passed when restored. Restore or identify their
current owners before citing them as active safeguards.

**The missing tests also affect instructions people run.** I checked fenced
`-Dtest` selections in 101 Markdown files under `docs/modding`,
`docs/guide/contributing` and the example READMEs. Matches required a Java
test file on `4dc3f63510` and no corresponding class declaration anywhere
in the audited Java sources. Across 13 documents, 23 commands name 32
distinct missing tests. Fourteen commands name only missing tests.
The other nine mix live and missing names, so an apparently successful
selection can cover less than the reader expected.

Start with [proving a character](../../modding/guides/original-character/09-proving-it.md#L64),
[the standalone platformer](../../modding/guides/standalone-platformer.md#L702),
[the golf example](../../../examples/putt-putt-paradise/README.md#L327)
and [the rewind guide](../../guide/contributing/rewind-system.md#L508).
The [tools index](../../../tools/README.md) also links to 20 removed
Java files, including the character art coverage audit. Run each replacement
from the published instructions and verify the test identities actually
selected. On `ea295e99d5` I ran all 20 distinct `-Dtest` selections from
those 23 commands, with a fresh report directory each. Thirteen failed
with no matches and zero test cases. **All seven mixed selections
returned success**. Their XML contained 285 case executions, zero failures
or skips, and omitted one to three named classes per selection. Executions
overlap. The creator and contributor instructions should name a maintained
replacement and check the expected class list.

### A required check no longer exists

The [publishing procedure](../../project/release-publishing.md#local-exact-candidate-rom-qualification)
still calls `tools/testing/check_route_obligations.py --run` with a reviewed
SHA and a verified S3K ROM. Its script, `aiz-hcz-route-obligations.json`
and six JUnit entry points are absent. Restore this contract or replace it
with one that checks source, build and fixture contents, revision, media
and the exact non-skipped case inventory before and after execution.
A preflight, an old report and the following historical probes cannot grant
that approval.

### What changed when I reran the retired checks

**The total hid a change in risk.** On `34b3e0ade3` the 26-case pilot
again passed 25. This time the 400-wide HCZ1 rewind approach passed.
At 800 the player died on `LOWER_BRIDGE` at step 6,018, opening row 1,522
at `($319F,$06ED)`, before the rewind. On `0a3cd48887` these two results
were reversed. In both runs the original matrix used widths 320, 400,
512, 640 and 800. Only 320 and 400 are in both this matrix and the
supported menu set.

The related compatibility test changed in the same way. The entries
with no donor and with the S2 donor now passed at 400 and died at 800
at the same step as the 800 rewind case. The S1 donor timeouts at 320
and 640 persisted. Keep the two *supported* questions distinct. The
stock 400 route recovered in this test. A borrowed S1 character at 320
still fails to finish.

In the separate 362-case sample, I compared the individual failures
and errors. All 24 identities matched the first run, including five
Hidden Palace exceptions. The only difference in the first lines of
those 24 failure messages was the ordering of two sets in the wide
Mushroom Hill test. The same nine of 17 required milestones appeared.

I also repeated the following selections on `34b3e0ade3`. They overlap.

| Recovered checks | After the replay merge |
| --- | --- |
| Extended Angel Island and Hydrocity entries | All 57 passed. |
| Flying Battery route profile | 18 passed. The same six assertions and the slot 35 exception described [below](#more-lifecycle-and-flying-battery-checks) remained. |
| Setup, saves, results and endings | 286 passed, 11 CD cases skipped and the English setup guide check still failed. |
| Team and capture | 35 passed. The separate 12 team switch seeds passed too. |

**I repeated all eight selections on `d39dffefeb`.** Each total,
failure count, error count and skip count matched `34b3e0ade3`.
I checked the retained failure summaries and read the new individual
reports. The earlier abbreviated log preserves only eight of the 24
failure and error lines for the large sample. I cannot attest to
byte equality of every old message.

The original pilot again passed 25 of 26. The 400-wide Hydrocity
approach reached admission on frame 8,432 and replayed twice. The
800-wide death at 6,018 remained. The entry tests passed 26, failed
four and skipped the opt-in case. The two S1 donor timeouts and two
800-wide deaths were still present. In the 362-case sample, 338
passed, 19 failed and five errored. All five exceptions came from
the Hidden Palace restore. I checked the failure families against
the [individual dispositions](#independent-recovery-of-28-more-classes),
including the same deaths at 1,342, 1,396, 14,680, 25,508 and 25,848.
These are historical tests, separate from the green full suite.

### Supported widths after the merge

The menu-preset check on `34b3e0ade3` passed all three supported
Hydrocity approaches. The 528 case also passed. Only 800 failed.
All six opt-in AIZ1 compatibility routes passed. Together with the
30 executed ordinary checks, 32 of 36 passed. The four remaining
failures are the two 800 deaths and two S1 donor timeouts above.

**The 400 recovery took a different path from 0.7.** Against
`0a3cd48887` the masks, centre coordinates, X and Y speeds and ring
counts matched through step 6,459. On 6,460 the new build still had
zero rings. At `(12599,1689)` velocity was `(13,550)`, the player was
alive and the test continued. Both earlier builds were at `(12599,1684)`
on that input. The old tag had an extra ring before impact. A pass now
does not establish that ring recovery or contact matched the cartridge.

In Flying Battery Act 1, 320 and 400 passed. The 352 death, 528 timeout
and 800 slot 35 error reproduced. In Act 2 the four additional menu
widths reproduced the three full-frame edge misses and the 528 hit
described [below](#more-lifecycle-and-flying-battery-checks).

I logged the post-step movement tuple for both players from the first
input. The following indices start at zero in each approach. Each cell
is the first difference from the same route at 320. A comparison ends
at the first different input for purposes of attribution. A route can
still finish after a difference.

| Approach | Width | Partner motion | Lead motion | First different input |
| --- | ---: | ---: | ---: | ---: |
| HCZ1 | 352 | 1,032 | 6,120 | 6,181 |
| HCZ1 | 400 | 1,032 | 1,969 | 1,996 |
| FBZ1 | 352 | 520 | 613 | 2,775 |
| FBZ1 | 400 | 520 | 613 | 2,554 |

At HCZ1 index 1,032 Tails is parked at `($7F00,0)` in 320 and still
in the water at `(836,1462)` in both wider modes. At 400 Sonic's first
movement difference is Y speed 176 versus 432. At 352 his first
different velocity is `(−512,−1024)` versus `(0,1983)`.

In FBZ1 Tails is parked at 320 on index 520 but still in play at
352 and 400. On index 613 Sonic is at X 1,781. At 320 he is airborne
at Y 1,775 with Y speed 336. At both wider sizes he is standing on
a floating platform at Y 1,778 with Y speed zero. The adaptive driver
has not yet changed input. Start by checking partner retirement and
platform activation. This is a difference between engine widths.
Only the original width has a direct cartridge counterpart, and the
early difference alone does not explain the later death.

**The menu-width rerun on `d39dffefeb` gave the same results.**
All twelve first-difference indices in the table reproduced. The six
AIZ1 cases and the Hydrocity cases at 320, 352, 400 and 528 all passed.
The 800 failure left ten passes in eleven cases. In the 400 recording
step 6,460 (index 6,459) again gave (12,599, 1,689), speed (13, 550)
and zero rings.

The two Flying Battery checks ran nine cases without skips. Only
the 320 and 400 Act 1 routes passed. At 352 Sonic died on frame
2,836 at `($08FB,$0BD8)`. At 528 the route timed out. At 800 the
slot 35 exception reproduced. In Act 2 the leftmost offsets were
again 27, 49 and 96 for 352, 400 and 800. At 528 the hurt state
stopped the test at 7,523. The 352 death is an outstanding supported
route failure even though it predates the suite reduction.

### What failed on the earlier revisions

The following controls explain the failures on `0a3cd48887` and the
earlier builds. Use the post-merge results above for current triage.

- I recovered the six classes and seven missing helpers from `4dc3f63510`.
  All ten referenced input paths existed. Class and testcase name multisets
  matched all 26 entries from `71f0c6e4e2^`. The shipped tag passed 26/26.
  Develop passed nine AIZ1 and 16 of 17 HCZ1 checks.
- `TestS3kHcz1RouteRewind.horizontalArenaAdmissionRestoresAndReplaysTwice`
  fails at width 400. P1 dies in `UPPER_BRIDGE` at frame 6,460, opening row
  1,997, **before** the arena rewind. It repeats in isolation and on the
  pre-removal commit. The route helper and test match the shipped tag.
  The other original widths (320, 512, 640 and 800) passed.
- To check the real menu choice, I changed only the parameter list and
  configuration overload in a test copy. `LaunchProfile` with the five
  production `WidescreenAspect` presets passed 5/5 on 0.7. On develop 320,
  352, 528 and 800 passed and 400 failed at precisely the same point.
  This is loss of a supported route check. It does not establish that the
  level is impassable. On identical input the first difference in the
  sampled positions, velocities, camera, water, air or route stage is the
  velocity at frame 6,460. At centre (12,599, 1,684) velocity is (256, −512)
  on 0.7 and (0, −1,792) on develop.

The first ring-count difference is much earlier. At frame 2,612 the tag
has two rings and develop has one. Both lose everything at 6,005.
Of the 32 scattered rings, the first observed difference after that hit
is slot 21 at 6,012. At X 12,286 the tag bounces to Y 1,527 at −291.
Develop continues to 1,528 at +388. Both players lose all their rings
again at 6,224 (17 on the tag, 15 on develop). The 17th spilled ring
in slot 76 is collected on 0.7 at 6,403. No ring is recovered on
develop. The fatal hit occurs with zero rings, no shield and the same
player motion as the earlier successful traversal.

Check `loc_1A75C` (sonic3k.asm:35664-35696). A falling ring tests the
low three bits of the V-int counter plus the slot-loop count and checks
the previous render bit before testing the floor. A penetration of one
and a rebound from +388 to −291 match this branch. At 6,012 both builds
reported counter 6,012, slot-loop offset 88, mask 7 and a set render flag.
The tag additionally applied a fixed phase of four. This gives a masked
sum of zero, so the probe ran. Develop used zero phase. The masked sum
was four and the ring continued down.

I ran `TestLostRingObjectInstance` and the original five-width method on
the two commits either side of [the phase change](https://github.com/OpenGGF/OpenGGF/commit/e12070b6e5c74419abcfb2264ceff50349d32cfd).
All 43 passed on `4e0ae32a2d`. On `e12070b6e5` only the 400 case failed,
at exactly the same death. That patch removed the old bias from
[GameRules](../../../src/main/java/com/openggf/game/rules/GameRules.java#L480-L486)
with native evidence from Mushroom Hill. Compare HCZ1 with the native
clock and geometry before deciding whether the route needs to change.
Reinstating the old constant to recover one input would undo a documented
correction.

I separately restored the AIZ1 fire reload, AIZ1 and HCZ1 entry and
compatibility classes. The two expanded `-Pexhaustive-audit` entry matrices
passed 57/57. Of 36 ordinary checks, four HCZ1 routes failed. At 400 both
no donor and S2 donor died at 6,460. S1 donor ran to the watchdog in
`LOWER_TUNNEL` at 320 and `FINAL_CURVE` at 640. The latter width belongs to
the historical matrix. The passing entry checks do not cover those exits.
These additional selections overlap the earlier risk sample.

### Independent recovery of 28 more classes

The other 362 checks were selected for routes, save/load, visual state,
replay, audio, setup, CD and shipped examples. Only missing test sources
and their helpers were restored. This is a risk sample. It does not
represent the entire removed suite.

Across both selections, **388 exact case identities** also ran on
`4dc3f63510` immediately before removal. That tree had 14 failures and five
errors. `0a3cd48887` had 20 failures and five errors. All 19 older
problems repeated with matching assertions, allowing for set order and
Java object identity. All six additions hit the same CNZ1 assertion.

A second control on the shipped tag used the 14 unchanged classes and
the five production preset cases (242 matching identities, no skips).
Seven MHZ and DEZ cases already failed in November. The same seven failed
on develop, sometimes much earlier. For example, Act 2 Tails died at
36,000 on the tag and 1,396 on develop. Seven previously passing checks now
fail, covering five Hidden Palace restores, the Stageplay boss cast and
HCZ1 at 400. These deserve priority over exploratory input differences.

| Case family | What reproduced | Disposition |
| --- | --- | --- |
| Sandopolis end boss | Three of six route cases failed. Tails at 400 and S2-donor Tails at 800 died on frame 1,342 after hit seven. Knuckles at 800 died on frame 306. | Check 400 first, then separate wider geometry, input changes and boss timing. |
| Mushroom Hill | Act 1 Tails died at 1,396. Wide Sonic missed the boss and release milestones. Act 2 failed all three 320 routes. Sonic missed admission through FBZ, Tails died at 1,396 and the team at 25,848. | Verify the shared incoming path before counting separate defects. Recover a current route through the transition. |
| Death Egg | Both incoming final routes died, at 14,680 (320) and 25,508 (800). | Keep cold checkpoint passes separate. Recheck the original movie and final handoff, including [#229](https://github.com/OpenGGF/OpenGGF/issues/229). |
| Hidden Palace saves | Five of seven `TestS3kSaveRouteRoundtrip` cases throw on replay after restore. `Sonic3kTitleCardManager` line 1684 reports a missing runtime-art admission lease. | Isolate title-owner restoration from route viability. Inspect both the provider and restored lease at owner retirement. |
| Carnival Night | Six of 14 cases, all 800, stop at frame 288 on the `$31E0` camera gate. | The old test reads the left edge. `78e5eb30f7` switched the owner to `NativeViewportFraming.nativeX`. Changing only that predicate let all six reach later deaths. Both Sonic teams died at 3,306 and Knuckles at 2,423, twice each across two tests. The other eight passed. Requalify the route before blaming camera logic. |
| Lobby and racing | The Hidden Palace lobby fence assertion expected no movement with held controls. A Competition death replay simulated 1,488 of 1,800 live frames before the ghost hash assertion. | Establish whether the current rules end that attempt early. Compare matching live and verifier sessions with a real checkpoint. |
| Stageplay | The frozen Emerald Hill boss cast had six child visuals. The shipped tag had seven. Path `root/5` is missing and several priority buckets changed. | Compare visible parts and offscreen culling with the native frame. Do not certify the image by changing a count. |

The save control went through the title, Data Select, an isolated real slot
and released play. The original 45 neutral frames ran before restore. Removing
the replay entirely, or keeping just that first 45-frame run, avoided the
lease exception. In **both** controls all seven launched, two no-exit reloads
and two giant-ring checks passed, Knuckles failed to reach the exit and the
Tails and Sonic-with-Tails inputs died. The three SSZ handoffs therefore
remain unverified. There is no evidence here of corrupt on-disk saves.

A closer check of the two simple HPZ reloads found the same registered
provider and title manager across restore. In 0.7 the owner had retired
by capture. On develop, `LevelTransitionCoordinator.isTitleCardRequested()`
was true, the object still existed and art lease zero was unbound.
At the first neutral step [the capture session](../../../src/main/java/com/openggf/tools/GameplayCaptureSession.java#L573)
consumes that request. The [level](../../../src/main/java/com/openggf/level/LevelManager.java#L3625-L3651)
starts residual teardown. On restore the object and lease came back, but
the request stayed false and the first step never started teardown.
Snapshot equality alone missed this difference.

In a separate test copy, recording the pending flag, zone and act and
re-requesting only that missing transition after restore removed **all
five exceptions**. Three of seven checks then passed. Both Knuckles
checks differed on camera maximum X, target and pre-easing maximum after
45 frames (2,720 versus 6,272). Sonic with Tails and solo Tails still
died. Check whether capture is legal at this point, define which owner
restores the pending request or defers capture and prove the camera and
handoff twice. The experimental re-request must not become a runtime
workaround.

Useful positives include 140 fast-FM tolerance checks, nine setup library
checks, both CD payload tests opening all 70 USA stage variants, three ending
lifecycle cases, 45 Golf presentation checks, 18 Three Islands cases,
and bounded LRZ, SSZ, DEZ, ICZ, fresh RNG, audio-fixture, private lobby and
Sandopolis title checks. Loading and a cold transition can pass while a
continuous route still fails.

### The original cold Death Egg input

I repeated [#229](https://github.com/OpenGGF/OpenGGF/issues/229) on
`0a3cd48887` with the recorded Sonic and Tails inputs, fresh DEZ1
lifecycle, asserted 320 width and zero-based BK2 offset 468,982.
The segment named `ssz` in `s3k-sonic-tails-complete-emeralds` is DEZ.
The recovered `TestS3kDezColdRoutes` stops its parity assertion before
row 16,448. For the diagnostic I kept the input assertion and recorded
the first difference in each of the 13 main, camera and clock fields
and ten companion fields up to the Act 2 load. No comparison value was
used to initialise or advance the engine.

- The reported death after 1,008 inputs did not recur. The measured
  fields matched through row 16,447, including the early Tails positions
  and main velocity cited in the ticket.
- A second pass compared all 18,670 recorded Tails `cpu_routine` values.
  Every row had an event and matched, including routine 6 at 546. The
  engine's Chainspike family in slots 9–13 was present through 582 and
  gone at 583. Native slots 8–12 changed there too. This addresses the
  reported persistence at that point. It does not establish exact slot
  numbering or every CPU input.
- At 16,448 camera X was `$3554` against `$354E`. At 16,449 the
  recording held gameplay counter `$4041` while VBlank advanced from
  `$6180` to `$6181`. The cold run advanced to `$4042`. Sonic X was
  `$35FB` versus `$35F4` and Tails X `$35C6` versus `$35C0`.
  Ring counts first differed at 17,083, zero versus 131.
- All 18,670 inputs matched. The engine reached that limit alive at
  `($37E8, $032C)` with one ring. This confirms the [October camera
  and lag boundary](../../status/trace-frontier-log.md#2026-10-30--dez-original-input-camera-and-lag-frontier-at-row-16448)
  on the original cold route. Rows after the first difference describe
  consequences of advancing once per input. They are not independent
  diagnoses or an assertion of act completion.

Preserve the same-movie regression and establish the physical-frame
correspondence across that hold before changing gameplay or the test.

### More lifecycle and Flying Battery checks

A separate comparison used the same 298 test identities from 70 classes
covering setup, ending, credits, checkpoint, results, continues, game over
and CD save and boss flow. The 11 skipped CD checks matched on both
revisions. All 287 executed checks passed before the reduction. On develop
the only failure was `TestSetupGuideRendering`, missing the expected S3K
name in English at both 320 and 400. Since `45d67542d0` a new guide
opens on language selection. Selecting `Step.GAMES` in the two restored
test factories made the layout test and all 17 current menu tests pass.
Keep the new language test when restoring the scan and layout coverage.

The separate `-Pfbz-routes` profile had 25 matched cases, no skips.
Neither the Sonic 1 donor Act 1 timeout nor Knuckles' Act 2 failure
at frame 22,172 was new. Four more assertions and one exception appeared
after the reduction.

- At 800, `TestFbzAct1ColdRoute` reached the act transition with a
  `FbzFloatingPlatformObjectInstance` in slot 35. The object advertised
  world positioning but [transition offsetting](../../../src/main/java/com/openggf/level/LevelActTransitionExecutor.java#L310-L333)
  could not move it through the native position contract. Verify its
  position and carried anchor or show that it should already have retired.
  Do not turn off the ownership check.
- The Act 2 compatibility test reached the mandatory route milestones at
  400, 512, 640 and 800 but now fails the requirement to touch the left
  16 pixels of the full frame. It samples `playerX - cameraX`. With
  today's menu widths the minima were 27, 49 and 96 at 352, 400 and 800.
  The 528 case stopped before that assertion at 7,523 in the descending
  elevator corridor, hurt with zero rings. Preserve the distinction
  between an unexercised screen edge and failure to complete a route.

I then checked the resolved display preset, camera and framebuffer with
the same route inputs on `4dc3f63510` and `0a3cd48887`. The Act 1
320 and 400 runs passed on both. At 352 both died on frame 2,836 at
`($08FB, $0BD8)`. At 528 both exhausted the budget at 35,399. Only
the 800 transition exception was new in this five-width comparison.
**Requalify 352** and retain the HCZ1 400 control. Keep 528 as best effort and
800 as an exploratory width.

For Act 2, the old full-frame minimum was 16 at 352, 400 and 800. On
develop I changed only the measurement to subtract the native viewport
origin, `NativeViewportFraming.nativeX`. The minima were 11, 9 and
−144 respectively. All three passed the original inequality. A negative
value is outside the native window and cannot certify visibility. Both
builds still recorded the 528 hurt at 7,523. Maintain separate checks
for route completion, visibility in the full frame and native framing.

## Which recordings actually finish?

Inventory on the reviewed commit is 442 recording directories, with 371
members of 20 continuous runs and 71 standalones. The game counts are
66 S1, 61 S2, 37 KiS2, 244 S3K and 34 CD. A recording, a JUnit case, a
compared row and a finished playthrough measure different things. Segment
numbers below are zero-based manifest indices. Movie offsets and local
comparison rows are labelled separately.

**The stock sweeps on `34b3e0ade3`, `99786869cf`, `e3fa9246e4` and
`d39dffefeb` each passed 435 of 442 recordings.**
With seven verified media in a fresh worktree, the 54 extra entries
ran after the main sweep. All paths had complete observations. All
66 S1, 61 S2, 244 S3K and 34 CD passed. KiS2 passed 30 of 37. The
summary counted 3,275,269 compared rows and 3,228,734 in clean replays.
On `99786869cf` the initial sweep had 388 passes and 54 incomplete
entries. Filling those entries yielded 47 passes and seven failures.
The sweep, strict summary and window audit each returned exit 1.
The totals and the first failing fields below reproduced on the merged build.

**The seven failures are independent starts of the seven KiS2 special
stages.** All seven passed inside the complete run. Six independent
entries first selected `ss-sonic` in place of `ss-knuckles` at row 108.
In `ss_3` the first failure was a missing outstanding transfer at row zero.

I read the individual error groups. All **144,133** were labelled
`physics`. In fact 141,198 concern dynamic art. Of the remaining 2,935,
the first four stages had none. Stages five and six first differed on
the remaining ring requirement at rows 1,551 and 1,918. Stage six also
reported a speed factor of 0 against 12 at 6,954. **The seventh
stage has a real movement difference in this configuration.** Its
remaining ring requirement differed at 1,973. On `99786869cf`, `e3fa9246e4`
and `d39dffefeb` I found 156 rings against 157 at 6,133. At 6,190
it reported a hit, with eight
hurt ticks against zero, when the reference reported no hit.
At 6,199 the expected track X, Y and angle were `(36,103,50)`. The
engine had `(41,101,48)`. The 1,276 grouped X, Y and angle errors span
809 distinct rows from 6,199 to 7,448. Depth agreed. These are separate from ordinary level
movement. I could no longer reproduce them after preserving the verified
lock-on cartridge across reset in a diagnostic checkout.

Prioritise **correct partner and character selection in a clean checkout**
and retain those first failing rows. This result demonstrates a way to
exercise the wrong character and then measure different movement. It
does not justify adjusting Knuckles' movement to match the wrong setup.

The pinned TraceChaser validator `aa55b4b55a` rejected the corpus with
`--require-frame-keyed-auxiliary`. One of 982 gzip headers was
non-deterministic, `s2/special_stage/physics.csv.gz`. The fixture carried
a filename and timestamp. On the #775 and #776 tree, validator
`24fc9d4b31` passed and all 1,030 gzip headers cleared those checks.
The decoded physics SHA-256 remained
`f14db9ede35b87941fbf83a76c4afe65249bff27ae30bf360edc443ac9c48cd3`.
I compared the two Git trees. All 54 BK2 files and 441 of 442 compressed
physics files were byte-identical. The remaining payload matched after
decompression as shown above.
Across the 18 metadata changes I found only entry placement, starpost,
entry RAM and auxiliary capability changes. No file changed the movie
offset or row count. Review the auxiliary, scheduling and carry changes
separately. Equal movement references can still be sampled differently.

**Where the earlier failures occurred.** All previously failing movements
in the four existing S3K campaigns now pass. Verify the same points on
the final promotion build. No installed test yet joins all normal Sonic
segments into a single run.

| Route | Observed before #775 | Follow-up on the release candidate |
| --- | --- | --- |
| S1 Sonic with emeralds | All 34 members passed the continuous run. | MZ1 slot evidence is separately red. Check score, rings and results independently. |
| S2 Sonic and Tails with emeralds | Ten dynamic art transition mismatches. First `ss_4` to `seg6_ehz2` at movie edge 46,347 versus 46,348, with larger differences later. | Check both players before and after each special stage. The visual event count alone says nothing about their velocities. |
| KiS2 all emeralds | Continuous check passed. Two isolated bootstrap checks picked the S2 module or provider. | Fix lock-on identity in a clean worktree. Check the saved state and results separately. |
| S3K Knuckles to SSZ | 67 members. Torture stopped in `aiz_2` at BK2 cursor 12,780 when production lost the source level early. The 25-member multi-bonus movie loses its source at cursor 27,480 in `aiz_5`. | Verify entry and return state and the next playable step. Follow the long route through Mecha Sonic. The shorter one stops in MGZ. |
| S3K Tails to DEZ | 70 members. Torture found 1,561 errors in `aiz_5`. First non-camera X mismatch at local row 7,606 is `$4AF5` versus `$4AF7`. Return Y also differs. | Recheck the earliest split, conserved state at return and downstream movement through the last boss. |
| S3K Sonic normal | The installed path uses 15 standalones. A temporary continuous run [stopped on pause in HCZ2](#continuous-normal-sonic-gameplay). | Verify pause, resume, the MGZ release and all the handoffs through the final playable DEZ step. |
| S3K Sonic emerald with Tails | 63 members. `hcz_4` has 1,314 animation mismatches, first at row 2,677 on `sidekick_animation_id` (`$13` versus `$05`). `mhz_7/8/9` have 50, 26 and 69 camera-Y mismatches starting at row zero. `pachinko` at index 52 differs on X at 3,033 and stops with unconsumed initialisation timing before raw frame 434,061. | Isolate the bonus movement difference. Resolve the interrupted transition, then reach DDZ with uninterrupted comparison. |
| Sonic CD USA preview | All 27 `TestSonicCdRunChain` cases passed. Eleven run manifests include an R81A → R82A → R83D bad-ending return. | Account for R11A and R51A standalones, R81C, the good ending, longer routes and optional external recordings. Retain preview wording. |

Other canonical failures on `0a3cd48887` were `TestS1Mz1SlotLayoutRegression`
(no slot dump at frame 517, `S1Mz1SlotLayoutHarness` lines 156–163), the
lock-on cases in `S2SpecialStageReplayDeterminismTest` and
`TestS2SpecialStageRecordedTeamBootstrap`, and
`TestS3kKnucklesLbz2BigArmTraceReplay` (331 grouped errors, first at frame
1,454 on `queue.s3k_kos_module.queued_fingerprints`). See the [velocity
reversal](#where-movement-first-diverges) as well. The additional
15 errors are all standalone S3K cases in `TestTraceFleetTorture`.
Eleven requested a Sonic 2 retail revision and four indexed outside an
11-entry table at `LevelManager` line 3865. Correct the harness and rerun
them before diagnosing each level.

The two lock-on failures have an isolated cause. The recorded-team extension
installs the catalogue before the test, then `AbstractS2SpecialStageTraceReplayTest`
calls `TestEnvironment.configureRomFixture`. A test-only check of
`RomIdentity.KIS2` saw availability change from true to false across that
reset. Restoring just the verified image directory and reloading the catalogue
made all four cases in the two classes pass. Use the existing scoped fixture
reapply and teardown, then verify both stock and lock-on from an empty
checkout. Do not require root filename aliases.

The pre-merge summary produced 223 of 236 reports and attributed 1,747,653
of 3,305,914 rows. [The summariser](../../../tools/testing/summarize_trace_torture.py)
can count a fixture's declared length for partial, repeated and art-only
reports. It omits CD in this run and can exceed the S1 inventory. Reject
these numbers as a percentage of unique frames compared. Require one
receipt per installed path, a complete live comparison within its declared
window and independent checks of continuity and final state.

Even after every installed recording passes, three coverage questions remain.

- None of the 408 cartridge physics headers has a score column. Establish
  score and ring evidence for pickups, awards, tallies, restarts, death,
  returns and carry. Check each game and lock-on independently against the
  [inherited requirements](../../project/v0.7-roadmap.md#milestone-6--complete-the-full-run-trace-chains).
- The [frame-zero projection](../../../src/main/java/com/openggf/trace/replay/TraceReplayEngineSnapshot.java#L18-L35)
  supplies an empty per-slot map. The [comparator](../../../src/main/java/com/openggf/trace/TraceBinder.java#L1910-L1949)
  skips a missing engine slot. I counted 802 `object_state_snapshot`
  records at frame –1 in the initial event blocks of 85 of 431 compressed
  auxiliary files, with no repeated slot in a file. S2 has 467 in 51
  files, KiS2 319 in 30 and S3K 16 in four. The counts match on develop
  and `eb8760f44c`. All 81 S2 and KiS2 files enable the [native prelude
  check](../../../src/main/java/com/openggf/trace/TraceBinder.java#L1599-L1611).
  The four S3K files do not. I tested `compareBootstrapFrame0` directly on
  both implementations. For `s2/runs/s2-ehz-halfpipe-roundtrip/seg4_ehz2`,
  a synthetic map matching the four recorded slots passed the object check.
  Flipping the low bit of type, X, Y, routine and status in slot 1 produced
  five errors. Removing slot 1 or every slot produced neither a warning
  nor an error about objects. For `s3k-tails-full-chain-all-emeralds/cnz`,
  even the five wrong values went unreported because the prelude gate
  returned early. The maps went into the comparator only. Require explicit
  evidence or a reported gap for missing occupied slots. Dedicated object
  tests may still check individual cases.
- The [chain test](../../../src/test/java/com/openggf/tests/trace/runs/AbstractRunChainTest.java#L4114-L4122)
  can run an interior without its per-frame comparator. Its default emerald
  carry check also excludes those interiors. State exactly which interiors
  and fields were checked. Trace rows remain comparison-only. Neither a
  forced state nor a wider tolerance qualifies a route.

### Where the native inputs stop

The original `s3k-complete-sonic-tails.bk2` has 466,334 inputs. From
power-on on the verified cartridge, the first Death Egg `$1700` observation
was after input 459,443. The game switched to the ending (`$0D01`) at
465,543, with zero Chaos emeralds. This covers the normal gameplay route.
The movie's SHA-256 is
`82eabfbc65e33c160ce209baa1ca3f967cb677fe22350bc100625d8c41a8e1bf`.
See `GameModes` (sonic3k.asm:440-452) and
`Ending_ScreenInit` (sonic3k.asm:120904-120911).

All 15 `*_completerun` recordings using that input describe the route as
AIZ to Doomsday. The last directory is `ddz_completerun`. It starts at
movie offset 465,614, **after the normal ending has begun**. Use the
separate emerald movie for playable DDZ. In that movie DDZ `$0C00` occurs
at input 514,135 and the ending at 524,270. Directory names alone would
overstate the coverage.

I replayed eight BK2 files in BizHawk 2.11 with Genplus-gx and the
[read-only probe](../../../tools/bizhawk/README.md#movie-endpoint-diagnostic)
using TraceChaser `aa55b4b55a`. Each produced one final row after consuming
all inputs. No neutral steps were appended. The S1, S2, KiS2 and normal
S3K mode observations reproduced byte for byte. An intentionally wrong
cartridge failed before playback.

<details>
<summary>Post-game observations, excluded from the physics decision</summary>

The S2 and KiS2 movies reached ending mode at inputs 245,021 and 253,736.
The [recorder](https://github.com/OpenGGF/TraceChaser/blob/24fc9d4b319ed435aa88cdbccd5dbde8ac322596/bizhawk-headless/src/Recording/S2RunCaptureRunner.cs#L353-L364)
stops there. Their final 14,569 and 14,565 inputs are outside the
[installed comparison](../../../src/main/java/com/openggf/trace/replay/runs/TraceRunReplayWalker.java#L889-L904).
A scratch manifest with only `expected_movie_end_mode` set to
`title_screen` reached the correct mode on `0a3cd48887` and `1bc5d9eb79`.
The terminal art journals observed 462 and 406 edges against one each.
The recorder lacks the tail, so these counts cannot establish engine
defects. No new title recording or art comparison is requested for this cut.

</details>

### Why the release trace job cannot answer the regression question

The [workflow](../../../.github/workflows/release.yml#L207-L256) checks out
the SHA in [the baseline pin](../../../tools/testing/release-trace-baseline.txt),
runs the same profile in each tree and then compares the receipts. There
are independent failure points.

1. `1f61f57467` is a 6 September 0.6 tree. Its `verify-build-jdk` rejected
   the runner's Java 25 before running any tests. A diagnostic run under
   its own Java 21 with the three release cartridges ran 850 cases, seven
   failures, no errors and 17 skips. The failures spanned the S1 and S2
   emerald chains, S2 halfpipe return, replay walker control flow, S3K AIZ,
   Sonic and Tails emeralds and S3K reference closure. Collection still
   rejected the Maven conclusion. Those counts cannot authorise a waiver.
2. On `0a3cd48887`, [coverage discovery](../../../tools/testing/assert_release_trace_coverage.py#L69-L76)
   expects a `TestTraceFleetTorture` report even though the canonical profile
   excludes its tag. The parser splits at “class ” in Javadoc on line 24
   before the annotation on line 37. Ignoring block comments in a diagnostic
   copy found all 139 expected reports. The merge replaced that preamble.
   On `34b3e0ade3` the tag precedes the first class token. The unmodified
   coverage check found all 141 expected policy reports with all media.
3. [Collection](../../../tools/testing/compare_release_traces.py#L98-L99)
   expects `[INFO] BUILD FAILURE` for an assertion exit. Maven 3.10 emitted
   `[ERROR] BUILD FAILURE`. Accepting only that prefix change in memory
   exposed a second rejection, a skipped `TestSonicCdStageTraceReplay`.
   On `0a3cd48887` the ten skips comprise three external R52B cases, two unrecorded S3K
   bonus round trips, an opt-in baseline and four performance cases. On
   `34b3e0ade3` the two round-trip skips were gone. The other eight
   remained. Repeating the prefix-only control against the archived XML
   again rejected `TestSonicCdStageTraceReplay#replayMatchesTrace`. With
   only the release inputs the first rejected skip was
   `TestSonicCdRunChain#candidateCampaignMovieIncludesSpecialStage`.
   The release declaration explicitly excludes CD media. Align
   the required and optional identities across both scripts, including the
   release host's declared media. Preserve hard failures for crashes and
   missing required data. Neither diagnostic adjustment counts as a pass.
4. [Equality checks](../../../tools/testing/compare_release_traces.py#L244-L259)
   include fixture hashes, test inventory, suite executions and individual
   outcomes. Between the pin and `0a3cd48887`, 939 paths under the trace
   fixtures changed. On `34b3e0ade3` that becomes 1,039 paths (425 added,
   198 removed and 416 modified, rename detection off). The trace test
   subtree had 355 Java files at the pin, 199 at `0a3cd48887` and 205
   after the merge. Running each side with a suitable JDK cannot by itself
   make the inventories equal.

The narrower July control is still usable. Immediately after the
seven-media sweep on `34b3e0ade3` I ran `-Ptrace-replay` with
`-Dtest=TestTraceBaselineRegression -Dtrace.baseline.enabled=true`.
Both tests passed, including comparison of all seven
[historical entries](../research/2026-07-12-fbz-trace-baseline.json).
This test allows improvement over a recorded failure. It has neither
the release job's pin nor its full inventory.

Have the release and replay owners review a migration between baselines.
Keep historical failure identities, compare retained cases on compatible
inputs, map renames and retirements, review new data and establish the first
accepted result for every new case. Exercise missing reports, changed input,
a regressed first frame, an unexpected skip and a crashed JVM as negative
controls. Only then change the pin under review. A candidate compared with
itself would erase the question this gate is meant to answer.

## What happens if the proposed fixes land together?

### Palette, runway, donor and Knuckles together

The four source patches on `34b3e0ade3` were #776 at `a2f04a353a`,
#782 at `65529cdd48`, #783 at `4766ed4935` and #784 at `7ed45fd5a7`.
All four have since merged. The source-only tree was
`3bbff8e0cf1671e474f11b174ebb860aca00b282`. I compared it with
`d3d7b69dc732b6ef7b83df1ae60b31657723135f`, the complete merge tree
Git calculates for `99786869cf` and #784. Only four documentation files
differ, including the architecture ledger.

- **19,244 tests passed** in the full suite. All 49 skips in the
  19,293 cases passed policy. The donated Data Select case passed.
  The 193 cases in an overlapping single-fork selection passed without
  skips, including all 11 prepared palette tests. This selection also
  exercised ROM location, glide facing, camera wrap and runway approach.
  All 19,290 full-suite cases on `99786869cf` had matching outcomes.
  The only additions here were the three passing Knuckles glide cases
  from #784. Skip reasons also matched.
- **Two trace failures remain.** Of 968 cases, 958 passed and eight
  skipped. The same two independent KiS2 bootstrap checks failed as on
  `34b3e0ade3` and `99786869cf`. The release coverage check passed.
  A full suite pass and 92 executed coverage entries can still miss
  incorrect player selection.
- **I omitted the architecture document from the source-only test.**
  Of 774 guards, only
  `TestArchitecturalReviewGuard.archUnitPublishedBaselineCountsMatchFrozenStore`
  failed. The architecture text counted an allowance that #776
  removed from the frozen store. That discrepancy belongs to the
  rehearsal. After I restored all four documents, **774 of 774 guards
  passed** on the complete `d3d7b69dc7` tree. Only this one outcome
  changed. All guard names and outcomes matched `99786869cf`.
- **164 of 164 passed in each of two EGL configurations** on the same
  complete tree. The paired checks covered the 11 palette cases, a
  foreground occlusion case, 145 glide cases and seven backend and audio
  checks. No tests skipped or changed outcome. A separate context probe
  immediately before each run identified the AMD Radeon RX 9070 XT
  and Mesa llvmpipe respectively. This supports the worker fix under
  hardware and software GL. It cannot qualify an interactive display,
  a different driver or every cancellation point.

### Earlier donor and runway revisions

I tested a new **source-only** combination on `34b3e0ade3`. I applied
the donor fix #783 at `23cd9eadf2`, the Boss Rush change #782 at
`37940d3af4` and the palette change #776 at `036b2ec8a2`. The result
was tree `4e6ef00cdf9581497774a6e7949ef0c98f7bea0b` with 17 paths
changed. I made no lock-on test change here. No PR was merged.

- The 17 ROM location and lifetime checks and the donated Data Select
  case passed together in one fork. The CD checkpoint error in the
  [stock full suite](#what-was-tested) did not recur.
- A broader, overlapping selection passed 465 cases without a skip.
  It covered Boss Rush, runway, worker preparation, game handoff,
  media discovery, boot, decoding, bundled mods and the API pin.
- Of 46 selected replay cases, 44 passed and none skipped. All 27 CD
  cases, Big Arm, both Sky Sanctuary cases, S3K chains and both KiS2
  campaign cases passed. The same two lock-on bootstrap assertions
  failed. The donor cleanup does not resolve that separate test reset.

The final donor, palette and runway revisions differ from these.
Require intact package checks on the complete merged revision. Do not infer a successful #752 integration or a
qualified graphics driver from this combination.

### Earlier combinations

These were disposable combinations made before #775 merged. The
experiments did not modify `develop`. Starting at `0a3cd48887`, use the tree from `git merge-tree
--write-tree` with [#775 at `e5b841a86c`](https://github.com/OpenGGF/OpenGGF/pull/775).
Apply the three-way merge-base diffs for `src/main` and `src/test` from
[#752 at `d85abfb4e2`](https://github.com/OpenGGF/OpenGGF/pull/752) and
[#776 at `99304dcbf9`](https://github.com/OpenGGF/OpenGGF/pull/776), in that
order. Omit #752 for the control. No documentation conflict resolution or
approval of any PR is implied.

| Combined source | What ran | What happened |
| --- | --- | --- |
| #775 + #776, tree `ce6aee4836` | 120 focused cases | The two KiS2 bootstrap assertions failed and three CD cases skipped. S2 emeralds, S1 slot data, S3K emeralds, Big Arm and CD donor loading passed. |
| #775 + #752 + #776, tree `8209283fde` | Same selection plus nine API checks | The nine added checks passed. Both KiS2 failures and three skips remained. The S3K emerald and Big Arm cases now threw during queue admission. |
| #775 + #776, `--suite trace-torture --forks 2` | 1,021 cases | Two bootstrap failures, zero errors and eight skips. All 442 paths had observations. 388 were complete and 54 special stages still needed the independent entry check. |
| All three, `--suite trace-torture --forks 2` | 1,021 cases | Two failures, 16 errors and eight skips. All four installed S3K manifests, ten standalone cases, Big Arm and cold SSZ1 hit the ROM-owner exception. Of 442 recording paths, 269 completed cleanly, 44 were incomplete and 129 lacked observations. |

On the two-PR control I then ran the summary's 54 pending segment entries
with the original sweep identifier. 47 passed. Six KiS2 starts first reported
`ss-sonic` instead of `ss-knuckles` at frame 108. In `ss_3`,
`dynamic_art.outstanding_transfer_ids` differed at frame zero
(expected `[0]`, got `[]`). That left **435 complete clean recordings, seven failures** and
no missing or incomplete observations. All other games were clean. A row
count alone would have missed the failures.

I repeated the experiment at `43be207e88` with the same #775 tip
and #776 at `a002421d52`, without #752 (combined source tree `1bc5d9eb79`).
The one extra test change was to rebind the verified lock-on directory if
a fixture reset lost it. There were no changes to the gameplay,
comparison windows or expected data.

- 75 focused checks passed, including all eight prepared-palette cases,
  the donor menu, both lock-on classes and the four S3K bootstrap groups.
- `--suite trace-torture --forks 2 --fill-missing` ran 1,025 cases with
  eight skips and no failures or errors. The 54 independent starts all
  passed. Every installed path had a complete clean result.
  `TraceWindowAuditTool` verified 3,275,269 comparisons across 3,305,914
  stored rows. 5,369 presentation rows compare only input, queues and art.
  30,645 rows fell outside comparison windows, including setup, lag and
  non-gameplay steps. These figures agree with [the PR's comparison
  windows](https://github.com/OpenGGF/OpenGGF/blob/e5b841a86cc8547b87a21af3f61f264b69fb3207/docs/architecture/validation/trace/2026-12-14-five-game-trace-validation.md#comparison-windows).

- All 263 independent cold starts selected by `--cold-list` passed.
  A separate canonical `--suite trace --forks 2` run passed 962 cases
  with eight skips. Coverage discovery passed and the strict report check
  accepted 283 owner-keyed reports. Neither check performs the pinned
  cross-revision comparison.

The next palette revision was a substantial rewrite. On `ea295e99d5`
with #775 and the `src/main` and `src/test` changes from #776 at
`036b2ec8a2` (tree `eb8760f44c` with the same separate lock-on test
change), 507 focused checks passed without skips. These included all
nine palette deferral cases, prepared loading, the Boss Rush changes and
both lock-on classes. The fresh torture run passed again, with 1,025 cases,
eight skips and all 54 independent starts passing. The window check
confirmed the same 3,275,269 comparisons and 30,645 exclusions. All
442 fixtures had complete clean results.

This is evidence that the proposed work can clear the current recordings.
It does not qualify the individual PRs, the release runner, an absent
continuous normal Sonic run or fields outside those windows.

### What a passing cold-start report leaves open

I checked the individual [entry diagnostics](../../guide/contributing/testing.md#L700-L709)
on the 263 independent starts at `1bc5d9eb79`. Of 256 reporting that
evaluation, none reported a disagreement and **156 reported unresolved
entry information**. Seven had no evaluation in the report. Those are
unknown. The following are overlapping notes, not failed replay frames.

| Unresolved evidence | Reports |
| --- | ---: |
| Object respawn bit 7 beyond verified placement history | 79 |
| Ring taken on a predecessor's first recorded row without a consumption event | 79 |
| Missing level-entry RAM for restore blocks, lives and counters | 54 |
| Incomplete Act 3 continuation flag, rings or timer | 35 |
| No run manifest naming the segment | 23 |

I repeated the check on `d39dffefeb` in both stock and instrumented
runs. The five counts, 156 unresolved reports and seven without an
assessment all reproduced. All seven without an assessment are S2.
The [comparison of both entry paths](#comparing-independent-starts-with-continuous-play)
shows where motion coverage and object slots still differ. Both
`icz` reports and Tails `lrz_3` below again had the same frame counts
and notes.

For [#757](https://github.com/OpenGGF/OpenGGF/issues/757) the independent
and continuous runs both compared 22,342 rows in Tails `icz` and 19,989
in Knuckles `icz`, with no reported errors. Both independent evaluations
had empty note lists. Review the replacement slot, defeat wait and live
boss before closing. For [#756](https://github.com/OpenGGF/OpenGGF/issues/756)
both runs compared 15,166 rows in Tails `lrz_3`. The independent report
has the two placement and ring notes above. Movement comparisons alone
cannot establish the initial bird cursor or directly verify its value.

**Re-recording risk for [#758](https://github.com/OpenGGF/OpenGGF/issues/758).**
I read the first `interact_state` per file against `main_character` in
all 244 S3K segments, on develop and the combination. Of 198 with an
event, all first events were at frame zero with the label `sonic`.
The actual main was Sonic in 68, Tails in 55 and Knuckles in 75. Of
the 130 non-Sonic cases, 57 had a fire, lightning or bubble bit set
in `status_secondary`. The remaining 46 of the 244 segments had no
`interact_state` event.

[The pinned producer](https://github.com/OpenGGF/TraceChaser/blob/24fc9d4b319ed435aa88cdbccd5dbde8ac322596/bizhawk-headless/src/Recording/S3KAuxEventEngine.cs#L926-L954)
labels the first player from `Player_mode`. This file did not change
between the two producer pins. Both engine trees'
[shield readers](../../../src/main/java/com/openggf/trace/replay/TraceSegmentCarriedStateImport.java#L1661-L1679)
still require the literal `sonic`. I passed the actual Tails `lrz_3` segment
through `TraceData.load` and `recordedEntryShield` on `0a3cd48887`
and `eb8760f44c`. The original and a repacked control returned 32.
Changing only the 15,233 `interact_state` character labels from `sonic`
to `tails` in a scratch copy returned `null` on both. This isolates a
reader incompatibility. It is not a fresh recording or a gameplay test.
Test both representations against the same character, shield, role and
checkpoint before a bulk recapture.
Preserve the limit on authorised, one-time entry state. Keep continuous
replay independent and use no recorder-version switch.

### Protect borrowed ROMs at the creator boundary

**Rechecked after all six merges.** I applied only [#752](https://github.com/OpenGGF/OpenGGF/pull/752)
at `d85abfb4e2` to `d39dffefeb`. The resulting tree was `aad6961d31`,
with 11 changed paths. All nine `TestModApiPreFreezeFixes` cases and
both `TestHeroesSuperAndTortureDedup` cases passed. The first two-fork
sweep logged 1,025 executions, two failures, **16 errors** and eight
skips. I matched the 1,021 distinct class and testcase name pairs to
the unmodified first sweep. The same two failures and eight skips
remained. The 16 errors replaced passes. All 16 stacks contained the
same ROM-owner rejection, including two wrapped as level load errors.

This still affected all four S3K manifests, ten fleet cases, Big Arm
and cold Sky Sanctuary. The strict summary reported 269 of 442 complete,
44 incomplete and 129 without any observation. Every missing recording
was S3K. That identifies how much play the exception prevents checking.
Do not count those missing observations as additional movement differences.

This is a direct integration blocker for #752 as tested. Its
`DefaultObjectServices.rom()` creates a view for each call.
`S3kRuntimeArtCoordinator.queuePairedPatternModule` supplies that value to
the physical queue. [The queue](../../../src/main/java/com/openggf/level/resources/KosinskiModuleQueue.java#L167-L185)
deliberately requires a single ROM owner while there is pending work.
The second view has a different identity even for the same backing bytes.

A small independent control used a 64-byte array with value 32 at offsets
1 and 17. Build one `Rom.fromReader`, set it on a `LevelLoadContext`, call
`getRom()` twice and enqueue addresses 0 and 16 to destinations 0 and 64
without a transfer between them. Both admissions succeeded on develop and
closing the first handle closed the host. With #752 the host survived close,
but the second admission threw `A gameplay KosM queue cannot mix ROM owners`.
Reusing the first handle admitted both. The test requires no recording.

Preserve stable ownership for trusted internal work and expose independently
closable views at the creator boundary. Check the unchecked fallback which
returns the host on a read error. Keep the queue's cross-owner rejection
and cover two different hosts, a closed mod view, multiple producers and
restore with pending work. Re-run the combined sweeps before merging.

### The merged fix keeps prepared colours off the live scene

I put red value 32 in palette row 2, colour 2. I then prepared an
uninstalled level on a single worker. On the earlier code, ordinary
`cachePaletteTexture` left the observed red at 32. Calling
[`PaletteUploadPresentation.cacheLevelPalette`](../../../src/main/java/com/openggf/graphics/PaletteUploadPresentation.java)
from the same worker changed the live value to 96 before installation.
Discard left it at 96.

**The same probe on `99786869cf` left the live value at 32 both before
installation and after discard.** The worker itself saw 64 after the
ordinary write. This is expected. The [palette lookup](../../../src/main/java/com/openggf/graphics/GraphicsManager.java#L656-L669)
now selects the private palette set while the worker owns it. The
[11 prepared palette tests](../../../src/test/java/com/openggf/TestPreparedLevelPaletteDeferral.java)
passed. They cover texture readback, discard, installation, fades,
underwater colours and callbacks after publication. The native crash
reported on #776 was not induced. Test driver-specific behaviour,
shutdown and cancellation during real loads, save reload, preview,
ghost rendering and rewind. Compare time, peak memory and responsiveness
on the same routes before claiming any loading improvement.

### Multiplayer deployment will reject its reference finish

The [deployment smoke](../../../racing/server/src/main/java/openggf/racing/server/tools/RacingDeploymentSmokeTool.java#L163-L168)
uses a seven-argument `AttemptFinish` constructor. The constructor supplies
empty lap and split lists. [The verifier](../../../racing/server/src/main/java/openggf/racing/server/verifier/VerifierWorker.java#L170-L176)
checks both lists. The [game client](../../../racing/time-attack/src/main/java/openggf/timeattack/mp/MultiplayerRaceCoordinator.java#L909)
sends the full form.

Using the deployment guide's `ghz1_fullrun.bk2` at movie offset 840 and
the verified S1 cartridge, the real replay finished after 3,230 frames,
with no laps and one split at 2,766. Calling the verifier decision on the
same encoded recording and hashes returned `FAIL_TIME_MISMATCH` with the
smoke message, then `PASS` with the replay's lap and split lists. This first check ran in process.

I then built the portable server on `43be207e88` and used a fresh trusted
fixture per run, a private test certificate and separate master, client
and verifier processes. A test build of the master restricted Netty to
loopback. The packaged client replayed and uploaded successfully. The
client reported a disconnect and exited 1. The master's verdict table
held one `FAIL_TIME_MISMATCH`. With only the finish constructor changed
to pass `result.lapFrames()` and `result.splitFrames()`, the same movie
produced a signed `PASS`, the client reached `verified` and exited 0.
Correct the smoke submission and add this round trip to the deployment
test. Keep the independent verifier strict.

The [deployment inventory](../../../racing/deploy/README.md#multiplayer-testbed-amp)
describes a testbed without a verifier and lists the production instance as
uncreated. The [GitHub deployment for `99786869cf`](https://github.com/OpenGGF/OpenGGF/actions/runs/49645501368/job/152938161259)
published the rolling build and logged a successful WebSocket upgrade
at `wss://multi-dev.openggf.com:27910/master`. The [deployment on
`d39dffefeb`](https://github.com/OpenGGF/OpenGGF/actions/runs/49666576794/job/153006709158)
reached the same endpoint and passed the same upgrade check.
[That check](../../../racing/deploy/amp_deploy.py#L144-L192) requires
a trusted TLS connection and HTTP 101. It stops before player admission,
submission or a signed verdict. It does not resolve the smoke tool failure.
Both SRV records passed two local checks over an hour apart. A certificate-validating
TLS connection to `multi.openggf.com:27900` was refused, while
`multi-dev.openggf.com:27910` negotiated TLS 1.3. This is a point-in-time
host observation. It cannot distinguish infrastructure, routing and access
policy. DNS, certificate negotiation and a working verified race are three
different checks.

The shipped protocol was 8. [The current version](../../../src/main/java/com/openggf/net/protocol/Protocol.java#L16)
is 10 and `HostHandshake` rejects a mismatch. [Deployment instructions](../../../racing/deploy/README.md#L42-L43)
still say 6. The [racing guide](../../../racing/README.md#L137) says 9 and
later 10. Agree an upgrade and rollback plan for clients, direct hosts,
master, relay and verifier. Pin the precise engine and build fingerprints.
Keep old clients from silently entering an incompatible session.

There is a separate inherited checkpoint issue. I restored seven server
and track-test classes and compared the 19 cases on `4dc3f63510` and
`0a3cd48887`. Eighteen passed on each, with no skips. Both failed
`TestAttemptReplayHarnessCheckpoint.inputOnlyCompetitionDeathReplaysToLiveGhostHash`
at the length check, 1,488 of 1,800 inputs. That assertion precedes
the ghost comparison. It establishes neither a hash mismatch nor a
recent regression. Check the live and replay stop conditions for this
specific death and require the hash check to execute.

Before claiming hosted play, verify an isolated trusted account from
authentication through admission, ready, start, split, ghost, upload and
signed verdict. Include loss, reconnect, timeout, rejected replay and
shutdown. Review service credentials, trust boundaries, moderation, privacy,
capacity and recovery with the service owner. Also exercise disconnected
solo play, direct LAN, mismatched clients, the unavailable-service UI,
Competition and a certifying run without external mods. A public endpoint
was never sent an authenticated request or recording during this audit.

## The first public API is a separate release decision

The [branch policy](../../../mod-api-release-policy.properties) still declares
`0.8.prerelease` with mutable `0.7.0`. The planned `0.8.20261225` promotion
publishes `0.8.0` as the first immutable baseline. No existing candidate
binary has a supported upgrade guarantee. Explain the rebuild requirement
in the release notes, SDK, example instructions and mod manager.

There has been real progress. Module-owned audio rules landed in `f70819f479`
for all four games. The SMPS factory remains on `GameAudioProfile`. The
`@EngineOnly` review landed in stages, including `830cdce118`, `44237943c3`
and `8d8576ccb7`. Eight selected API, sample and policy test classes
account for 88 passing checks across ordinary and guard runs. The
[supported-consumption list](../../../tools/modding/supported-consumption-pending.txt)
contains no exemptions. Update the roadmap's outstanding implementation
language and review the final combined diff.

### Decide what creators may rely on

- The candidate pin contains 22,490 lines, 1,311 types, 11,067 methods and
  480 class-file constants. Compared with `f256827d0e` it adds 138 lines
  and removes none. In particular it pins `Protocol.VERSION = 10` and
  `StageplayDocument.VERSION = 9`. Decide explicitly whether those evolving
  wire and document versions, alongside 71 Stageplay types, should be frozen
  for creators. The [Stageplay roadmap](../../project/v0.8-roadmap.md#stageplay-retained-experimental-workflow)
  still calls for a compatibility decision.
- The [packaged API probe](../../../tools/modding/ModApiConsumptionAudit.java)
  regenerated a line-for-line matching signature list and checked 14,061
  fields, methods and constructors. The production strict policy refused 85
  declarations (74 methods and 11 constructors). The same count and
  rejections reproduced on `ea295e99d5`. The diagnostic rejected a
  truncated pin and a missing argument. A second scan found 41
  internal types in 92 referenced signatures, including seven record component
  lines. These sets overlap. One refused method is protected. For all **84
  public** cases a separate Java consumer using typed null or zero arguments
  compiled normally and failed the strict compiler check at the member.
  `ObjectServices.romManager()` appears in the exported API docs and fails
  strict compilation. `ObjectServices.rom()` passes. Conversely a strict
  call through `EngineContext.fromLegacySingletonsForBootstrap().audio()`
  compiled. Decide which public entry points and authority a mod should have.
  Do not widen validation simply to make the two counts match.
- Compatibility metadata can intentionally cover more than the supported
  SDK. Label those differences in the generated documentation, exclude
  internal declarations where appropriate and supply supported alternatives.
  In the `d39dffefeb` standard kit both
  Javadoc indexes list each of the 1,311 pinned types once. All 3,933
  links resolve inside the archive. **479 type pages have no description
  for the type itself.** Of those, 406 contain no description anywhere
  and 73 document at least one member. I counted 16,904 generated member
  sections, including constructors and record components exposed as methods. Of these
  13,674 have no description. On 233 pages `{@link` appears as literal
  text. The [generator](../../../src/main/java/com/openggf/tools/modsdk/ModApiJavadocTool.java)
  exports an inventory. Review ownership, nullability, thread and
  lifetime requirements on the public entry points.
- One strict consumer closed a synthetic 64-byte host ROM via
  `LevelLoadContext.getRom().close()`. A separate test cleared the source
  mapping's piece list and the supposedly detached frame fell from one piece
  to zero (`DetachedSectionArtBank` line 94). Keep creator handles closable
  without exposing the host lifetime, copy the mutable mappings and verify
  terrain bounds in `TerrainRehearsal`. Test engine identity across loaders
  and art queues with [PR #752](https://github.com/OpenGGF/OpenGGF/pull/752)
  before accepting its fix.
- Review the [level format](../../modding/formats/level-definition.md)
  (flat S1 v1 and bounded S3K v2), [audio manifest](../../modding/formats/audio-manifest.md),
  [SMPS packages](../../modding/formats/smps-package.md), saves and
  [baked containers](../../modding/formats/baked-containers.md). State the
  limits of stock events and base-game streamed SFX overrides. Keep trusted
  code, content-only packs, standalone content and network certification
  distinct in the release claims.

### Consumer checks beyond the workflow example

On `99786869cf`, `e3fa9246e4` and `d39dffefeb` each kit recorded
the correct source commit,
`sourceDirty=false`, engine `0.8.prerelease` and API candidate `0.7.0`.
All 1,738 listed hashes verified. The exported MICA project still had
no `.ggfp` sheets. Both portable editions contained the six nonempty
sheets in their bundled MICA JARs. That isolates a problem with
the creator export. The two player packages tested here contain that art.
Since the initial baseline no files in `tools/modding` or `examples`
changed on develop.

The [kit builder](../../../tools/modding/build_creator_kit.py#L308-L316)
reads whichever assembled JAR was built last. On `99786869cf` two
exports with unchanged inputs were byte-identical. Rebuilding with
`all-builtin-mods` between exports changed the kit. All 1,738 checksums
still verified. Only `engine.jar` and its digest changed. Its bundled
manifest changed and it gained 20 JARs. After the exporter's normalisation,
each engine matched its respective portable edition byte for byte.
The [hosted workflow](../../../.github/workflows/release.yml#L575-L600)
exports only in the standard job. Keep that isolation when producing
a kit by hand and check the edition as well as the commit.

I repeated the consumer checks using the extracted **standard** kit.
On `99786869cf`, 810 of 815 passed. The five failures were in the
same three projects as on the earlier revision. On `d39dffefeb`
**809 of 815 passed**. The same five failed and Chaos Mode failed
one more. Neither run skipped or aborted any tests.

Music, reskin, object, character, zone, scene and standalone starters
each packaged twice. A changed description reached the second JAR
and strict validation passed. All 22 exported projects built with the
matching engine, SDK and testkit. Of these 19 passed all tests on
`99786869cf`, 18 on `d39dffefeb`. The workflow's hello-scene consumer
would miss the following failures.

| Export | Reproduced behaviour | Needed check |
| --- | --- | --- |
| MICA and TALON | `StarterIntegrationTest.packedModRegistersWithoutFaults` fails at `MicaMod.register`. The JAR built from the exported project lacks 754 generated art files, including all six `.ggfp` sheets. The exporter supplies neither the prepared tree nor the source build's generator. | Export the required generated resources or a working portable generation step. Require registration from the unpacked kit. |
| Putt Putt Paradise | Checks 46 and 47 cast the Java 25 application class loader to `URLClassLoader` at `TransportProbe` lines 237 and 253. Check 64 expects music at initialisation, while `GolfMenu` defers the cue until audio is attached. | Use the intended disposable loader and verify the first active update with audio. Check socket teardown and buffered reads. |
| Second Strike | `TestSecondStrikeRoutes` line 87 expects 11 registered factories and finds 26. The count stops the test before its ownership checks. | Review the registration keys, checkpoints, special entrance and character mechanics. Keep assertions on actual bindings. |
| Sonic 3K Chaos Mode | Exported `CreatorChecksTest.check13` found a pixel on row 118 at width 320. The [assertion](../../../examples/sonic3k-chaos-mode/src/test/java/chaos/ChaosControllerChecks.java#L488-L517) requires all nonempty overlay pixels to be above row 67. | Separate the five-effect panel from the simulated chat and check each for overlap at both widths. Record the seed. |

**I reproduced the intermittent failure with fixed seeds.** By default
[the controller](../../../examples/sonic3k-chaos-mode/src/main/java/chaos/ChaosController.java#L47-L52)
takes its seed from `System.nanoTime()`. At each width, 320 and 400,
the same 23 of 64 seeds failed. The first pixel below the allowed
height was always (6, 118), the origin of [simulated chat](../../../examples/sonic3k-chaos-mode/src/main/java/chaos/ChaosController.java#L376-L384).
Seed 3 reproduces at presentation 600. Seed 2 takes until 780.
Seed 1 passed.

The assertion combines two separate questions. At both widths the
chat violates the height limit for the effect list. At 320 I also
counted **42 painted pixels inside the test's reserved player area**
in every failure, X 112–125 on rows 118–120. At 400 there were none.
Clearing just chat in the test snapshot let all 64 seeds pass at each
width with the existing assertions. Two fresh JVMs agreed exactly.
Keep the panel height test isolated and check the combined overlay
separately. The overlap is with the test rectangle. I did not measure
obscured character pixels in a live session.

Compared resource names and ZIP CRCs in all 21 shared example JARs.
Excluding class files, manifest metadata and the distribution's
`network-defaults.properties`, only MICA and TALON differed. The kit adds
Tide Circuit. The bundled edition also includes Time Attack and Boss Rush.

On `ea295e99d5` I also checked the kit as an unpacked reference.
All 480 relative file and directory links found in its Markdown
resolved. All 213 links into the project named that exact commit and
an existing path. All 3,933 local links in the generated API pages
resolved in the archive. These checks cover paths, leaving anchors,
external services and the meaning of the text for review. The 1,739 ZIP
entries had no case-folding or Unicode-normalisation collisions,
reserved Windows components, path traversal or symbolic links. Repeat
on actual platforms with the versioned package.

Controls on separate copies passed 71/71. Supplying the 754 generated
resources alone restored MICA registration. Two disposable URL class
loaders and a first update with silent audio exercised the intended Putt
Putt checks. Listing the registration keys and updating only the count to
26 allowed every downstream Second Strike binding check to pass. These
are causes and proposed regression checks. The clean export is still red.

### Rehearsal of the version switch

A throwaway tree applied the runbook's master policy, POM and plist, current
version and renamed pin, then moved the exact candidate range to
`>=0.8.0 <0.9.0` in the listed examples, racing, modding, main and test
resource paths. Java test sources were deliberately left alone to measure
the remaining work. This is a diagnostic rehearsal of the metadata change.
The runbook itself calls for updating successful fixtures.

1. Standard `verify` stopped at `ENGINE_API_INCOMPATIBLE`. The
   [inventory command](../../project/v0.8-mod-api-publication-runbook.md#prepare-the-master-promotion)
   misses `bossrush/boss-rush`. Updating that one additional manifest let
   the build and archive smoke pass. There are 39 manifests to account for,
   including 21 top-level examples, five nested examples, ten test fixtures,
   one documentation example and both bundled game modes.
2. A matched selection of 284 tests was green before the flip. The rehearsal
   had 41 failures and five errors, with no skips. The affected classes were
   `TestModManagerScreen` (20), `TestModTestKit` (11), `TestJarPackager` (4),
   `TestModJarValidator` (4), `TestEffectiveCatalogBuilder` (2),
   `TestSampleModsPackage` (2), `TestModCompatibilityRuntime`,
   `TestBundledModPackager` and `TestDiagnosticReports` (one each).
   Migrate fixtures by intent. Retain negative coverage of older candidate,
   future, malformed and incompatible versions.
3. Export correctly rejected the dirty tree. With explicit local
   `--allow-dirty` the test archive identified its dirty source and
   `0.8.0` published contract. All 1,738 hashes, the unchanged pin and a new
   scene registration passed. Every one of the 22 exported project READMEs
   still said “mutable candidate” at [the generator](../../../tools/modding/build_creator_kit.py#L144).
   Require a clean release export and inspect the unpacked instructions on
   the actual promotion SHA. No simulated artifact qualifies for distribution.

**The full suite found another three affected cases.** On `d39dffefeb`
I repeated the promotion rehearsal in an isolated tree. I changed
the release and API metadata, renamed the signature pin without
changing its contents and moved the exact range in 56 files. Standard
verification again failed at the bundled API range. After moving only
the Boss Rush manifest as well, the standard verification passed.

With this metadata and the original Java tests I ran all 19,299 cases
with seven media. **19,201 passed, 44 failed, five errored and 49
skipped**. All 49 skips were allowed. The 49 failures and errors
replaced passing cases in the unmodified control. Of those, 46 were
in the original selection above. The other three were in
[`TestModManagerScreenCodeMods`](../../../src/test/java/com/openggf/mods/ui/TestModManagerScreenCodeMods.java#L43-L112).
They cover enabling a trusted code mod, a data mod and a data mod with
a trusted code dependency. This file contains no old range literal.
It uses [the shared descriptor helpers](../../../src/test/java/com/openggf/mods/ui/TestModManagerScreen.java#L1234-L1264).
Searching for the version string alone would miss those callers.

The original 284 cases consisted of 273 in the full suite and 11
guards. All 774 guards passed on the promotion metadata, including
those 11. All 116 Python release snapshot checks passed. The modding
tools ran 139 tests with four skips and no failures. Both standard
and all-mods `verify` passed after correcting the Boss Rush manifest.
This isolates a migration obligation that an archive build or the
guards alone would miss.

**What cleared 48 of the 49 cases.** On the same metadata I corrected
the intended positive inputs, replacement strings and expected manifests
in the original nine test classes. The old candidate still had to fail
against the new runtime. I kept a valid manifest for the older contract
in the packaging test, which accepts more than the running engine can
load. The shared descriptor change also cleared the three dependent
tests without changing their source.

I repeated the full suite. The result was **19,249 passes, one failure
and 49 allowed skips**. All 774 guards passed. By individual case and
skip reason the only difference from unmodified develop was the
[guide check](../../../src/test/java/com/openggf/tools/modsdk/TestSampleModsPackage.java#L138-L141).
It still saw `OpenGGF-0.8.prerelease` in the
[build command](../../modding/guides/rom-art-remix.md#L15-L16).
The actual files were `OpenGGF-0.8.20261225.jar` and
`OpenGGF-0.8.20261225-openggf-mod-sdk.jar`.

I changed only those two filenames in the guide, then repeated all
ten affected test classes. **136 of 136 passed**, including each of
the original 49 failures and errors, with no skips. The executed case
list matched the unmodified control. This last run was focused. Repeat
the full suite on the actual candidate.

The command is only one instance. In the branch README, player and
creator guides, modding documentation and examples I counted 16
occurrences of the prerelease prefix across nine files. Those names
are correct on develop. On promotion check the release instructions
against the files actually supplied, including the fat JAR and SDK.
I checked the contents of the standard rehearsal JAR, its nested
mods, the SDK, testkit and API reference. None contained that prefix
or the former candidate range. The [compatibility constructor](../../../src/main/java/com/openggf/game/rules/PlayerMovementRules.java#L62-L63)
mentions an earlier unpublished shape. That historical reference
is distinct from the exported READMEs describing the current kit.

I re-exported the standard kit from the `d39dffefeb` promotion
rehearsal. The default export correctly refused the uncommitted
changes. The local `--allow-dirty` kit declared `0.8.20261225`,
API `0.8.0` and `sourceDirty=true`. The engine matched the normalised
standard JAR and all 1,738 file hashes verified. All 1,313 HTML
files, including both indexes, matched the development kit byte for
byte. All 22 project READMEs still described a mutable candidate.

All 22 projects built. The same five checks failed in MICA and
TALON, Putt Putt Paradise and Second Strike as in the earlier
development export. Of 815 checks, 810 passed with no skips or
aborts. Chaos Mode passed all 22 this time. All seven starter
edits, rebuilds and strict validations passed. A version change
cannot be credited with curing an intermittent failure.

## What else needs qualification?

The [game status](../../guide/playing/game-status.md),
[known bugs](../../status/known-bugs.md), [S3K list](../../status/s3k-known-bugs.md)
and [discrepancies](../../status/known-discrepancies.md) include both active
and resolved entries. The following list turns those records and the
current test coverage into decisions about claims. Only the reproductions
above and the specific tests below were rerun. No manual sign-off is implied.

| Area | Evidence and unresolved work |
| --- | --- |
| Stock lifecycle | Verify clean launch, real controller and keyboard, pause, death, starpost, game over, continue, act change, results, save slot, quit, fresh-process reload, ending, credits and title. Run the native rosters and the agreed representative donor teams. Rewind before and after every state transfer. Check offline progression in the installed build. |
| S1 | The emerald chain is useful end-to-end evidence. Recheck the documented SFX priority and extra-life interruption, debug placement gaps, pause-cheat recording and credits behaviour. Bound the claim to the tested revisions and territory. |
| S2 and KiS2 | Check the [seven unresolved halfpipe items](../../status/special-stage-bug-list.md#open-bugs), including shadows, HUD, first checkpoint and failed exit. Results timing and rewind, recording, debug HUD, compressed music loads, voice-table changes, game-over audio fade and the [Sideways exception](../../status/known-discrepancies.md#s2-sideways-platform-safe-admission-and-owned-child-retirement) remain explicit limits. The [saved team check](#saved-sidekicks-in-sonic-2) reproduced the missing renderer reported in [#264](https://github.com/OpenGGF/OpenGGF/issues/264). |
| S3K | In addition to the routes above, check the slot bonus at 50 rings (Continue versus deferred life), saved life byte after special-stage return, HUD above 99, sidekick death bounds, live and restored Ice Cap children, Hydrocity geyser and boss teardown. Recheck PAL fades with no song, level-select boundaries and [Hidden Palace discovery](../../status/s3k-known-bugs.md#hidden-palace-is-missing-from-s3k-object-discovery). Verify presentation and audio against the intended ROM branch. See [award and persistence details](../../status/s3k-known-bugs.md#special-stage-award-presentation-and-persistence-details). |
| CD | Keep the USA [development preview](../../guide/playing/game-status.md#sonic-cd-development-preview). Reconcile the R82A signpost-to-exit claim with the newer bad-ending chain and [stage matrix](../validation/levels/scd-stages.md). Keep full-run, R81C exit, optional native recordings, Japan/Europe play, hub playback, backup RAM, time travel, special-stage, D.A. Garden and presentation limits visible. Short loads and disc identification cannot certify those paths. |
| Rendering and input | Match the [viewport contract](../../project/v0.8-roadmap.md#s3k-rendering-and-compatibility-foundations). Use 320, 352 and 400 as supported widths. Check equal-frame semantic 320/400/528 AIZ transitions, tall aspect clipping, HUD, controller focus, menus, title cards, results, endings and resize. Keep 528 best-effort and 800 exploratory. Check interpolation and high refresh on real hardware before promising vendor VRR. |
| Heroes mode | It is off by default. The two Heroes-named classes ran five cases in the ordinary suite, including trace deduplication. I restored 28 team checks and ran 12 switching and rewind seeds of 1,800 frames each on both `4dc3f63510` and `0a3cd48887`. All passed without skips. These sessions check team invariants. Check [leader handoff](../../status/known-discrepancies.md#heroes-mode-team-switching-2026-12-06), rejected switches, camera, movement, team Super, shields, warp returns, rewind and the documented restrictions in recordings and multiplayer. Exercise stock play with the setting off as well. |
| Audio and loading | Live FM switching landed, including a 20 ms crossfade. The [listening checklist](../validation/audio/2026-08-21-smps-playback-listening-checklist.md) has 30 unchecked rows and a pending verdict. Run sustained notes, percussion, DAC, SFX, fades, mute, switching both ways and rewind on the release audio backend. Update stale JDK instructions. Verify prepared loads against synchronous loads, wrong media, cancellation, late completion and shutdown. Defer unmeasured extensions. |
| Hub and locale quality | Setup-related class names accounted for 35 passing cases. Exercise an empty library, wrong and duplicate images, media moved after setup, disc discovery, path permissions, disconnected input, trust prompts, first launch after upgrade and rollback. Across 19 non-source locales the two FM-toggle strings are missing in each. Five critical strings per locale, including legal and mod-trust text, still lack review. Arrange human review or declare fallback. |
| Boss Rush, lobby and Competition | Boss Rush and Competition class names accounted for 196 and 431 cases respectively before the cadence change. Check stock loss, pit-stop settings and records, carry, hosted entry, round reset, monitor state, split cameras, more than five laps and exit through both installed frontends. Keep [native two-player trace qualification](../../status/trace-scope-release-8.md#deferred-competition-recordings) outside 0.8. |
| Stageplay and editor | The Stageplay selection by class name accounted for 537 checks. Keep the workflow experimental. All ten checked-in scenes and `StageplayDocument` use 9. The [reference](../../guide/creating/stageplay-reference.md#L9) says scene 8 and screenplay 7. Check round trip, dialogue, asset lookup, draw priority, orientation, skip, cancel and rewind hand-back. Verify editor save, import, undo, reload and export. [Object property coverage](../../status/editor-object-property-coverage.md) is 19/20/13 schemas and 237/236/243 raw fallbacks for S1/S2/S3K. Automatic application of saved S3K editor edits on ordinary loads remains disabled. |
| Shared ownership | The four required S3K bootstrap/loading selectors passed 61 cases. The headless backend, audio identity, Stageplay priority and facing safeguards passed. Rewind class names matched 2,489 cases including one skip. Preserve caller GL state and no-device audio. [REL-035](release-architecture-review-issues.md) still distinguishes partial sidekick and object-slot evidence from strict parity. Counted classes overlap and do not replace the missing route owners. |

Prioritise corrections for the supported paths during the freeze.
The [deferred scope](../../project/v0.8-roadmap.md#scope-moved-to-09-or-later)
includes standalone S3 and S&K, Japanese console presentation, large class
decomposition, MICA and TALON beyond the agreed CD minimum and native
two-player traces. Android is on `next`. Do not turn those into late 0.8
blockers. The broken exported minimum still needs repair.

### Casino Night launcher

**Reproduced on `99786869cf`.** [Forgejo #818](https://git.openggf.com/OpenGGF/OpenGGF/issues/818)
asks for a fix and a regression test before 0.8. The coil covers the
launcher head. The separate claim about compression needs qualification.
The vertical coil changes. The two diagonal coil frames have the same
mapping in REV01.

- The [object](../../../src/main/java/com/openggf/game/sonic2/objects/LauncherSpringObjectInstance.java#L1096-L1121)
  submits the child before the head, expecting the later draw to win.
  `BuildSprites_MultiDraw` (s2.asm:30664-30752) emits the main sprite before
  the children. The earlier sprite wins their overlap here.
- In Act 2 I used the level's own object $85 at ($1A30, $0428). With
  a 320-wide view I dropped Sonic from ($1A30, $03D0), held jump on
  steps 38 through 191, then released it. Of 14 sampled poses, 11 had
  overlap with distinct colours. **All 576 such pixels showed the coil.**
  Reversing only these two draw submissions showed the head at all 576.
  A repeat of the ordinary draw was pixel-identical in every pose.
- The 206-step movement streams with and without those extra renders
  were identical on all ten fields. At full load the head moved down
  32 pixels. Sonic reached Y $041A, then launched at Y speed −6,144
  one step after release. The [CNZ2 recording](../../../src/test/resources/traces/s2/cnz2)
  shows the same held input length, Y and launch velocity on rows
  4,070–4,225. This check isolates the draw order. The drop did not replay
  the approach or establish identical starting fractions.
- In a second test I placed the same object in Act 1 without surrounding
  objects. Vertical, diagonal and flipped diagonal poses gave 317, 395
  and zero measurable overlap pixels respectively. Again the coil won
  every one of the 712 overlaps, the reversed draw won all 712 for
  the head and all 22 normal renders repeated exactly. The flipped poses
  cannot establish priority.
- `Obj85_Up` (s2.asm:58070-58078) and `Obj85_Diagonal` (s2.asm:58224-58237)
  switch the coil at load 16. Isolating the vertical coil changed 107
  pixels at that threshold. The diagonal coil had no change, consistent
  with frames 2 and 3 both selecting
  `Map_obj85_b_0028` (mappings/sprite/obj85_b.asm:1-20).

Keep a test using the actual spring under load. Check the head at
distinct overlap pixels on compression and return, the vertical coil
change at 16, the diagonal mapping and the launch result. Keep the
existing `TestStageplayObjectPriorityRendering` alongside it. That
test passed on this revision while the launcher fault was present.

### Saved sidekicks in Sonic 2

The menu sanitised `tails,knuckles` to `tails` with donation off and
kept both with S3K selected. I checked a second path on `0a3cd48887`.
A private `configFormat: 2` YAML file set `characters.main` to Sonic
and supplied `characters.sidekick`. I parsed it with
`SonicConfigurationService.createStandalone`, passed the parsed value
to a fresh session and sampled the registered sidekicks after three
idle EHZ1 frames. There was no menu step.

Tails had a renderer. With either `knuckles` or `tails,knuckles`
and no donor, Knuckles spawned without one. The [art initialiser](../../../src/main/java/com/openggf/level/LevelPlayableArtInitializer.java#L509-L517)
logged unavailable art. With the verified S3K donor both renderers
were present. [The fallback draw path](../../../src/main/java/com/openggf/sprites/playable/Knuckles.java#L36-L62)
requests a white rectangle. I observed the missing renderer, not the
final pixels. Apply the same eligibility decision at session entry and
verify both settings and direct launch on the installed build. Keep valid
donor teams and confirm the visible result.

### What carries forward from earlier audits

- The [September blockers](2026-09-06-release-blockers.md) covered five
  concerns. The September run reported 27 unexpected skips. The
  current three-cartridge check rejected 30, with a different list.
  The full-media control clears that check. The runner's declared
  subset still fails. The regression comparator now exists but does not
  complete on the selected inputs. Final-candidate, gameplay and listening
  evidence must all be renewed for this build.
- Revisit [the August object inventory](../../status/object-occupancy-frontier.md)
  before treating its shortfalls as current. It used two older builds
  and 94 reports. Its statement that no occupancy is compared has aged.
  [The S2 oracle](../../../src/test/java/com/openggf/tests/trace/TestS2ObjectOccupancyOracle.java#L44-L76)
  has both measurements and narrow assertions. Its 58 cases passed on
  `0a3cd48887`. They cannot certify all object IDs, boot or release.
  With the optional full occupancy probe on eight replays, both
  `0a3cd48887` and the `eb8760f44c` experiment emitted seven identical
  summaries. Each contained just one sample. The S1 pair and one S2
  summary matched. Four S3K summaries differed at frame zero. The
  [probe](../../../src/test/java/com/openggf/tests/trace/SlotOccupancyProbe.java)
  reduces IDs to their low byte and reports by module and act. The two
  EHZ selections do not have separate evidence in those outputs.
  Keep this diagnostic separate from movement and from a full slot
  comparison. The underlying replay cases went from seven passes and
  the known Big Arm failure to eight passes.
- Treat the [TAS limits](../../status/known-discrepancies.md#tas-hardware-level-limits)
  separately from ordinary play. A fix to the [local underflow
  comparison](../../status/known-bugs.md#L363-L371) cannot certify a
  complete wrap route. The [Death Egg reverse-gravity inventory](../../status/s3k-known-bugs.md#L730-L745)
  covers individual behaviours. It leaves whole-route and presentation
  evidence open. For rewind, distinguish explicit removal of an MHZ
  visual child from ordinary retirement. Require the exact owned child
  slots and forward state after a destructive [ICZ2 boss restore](../../status/s3k-known-bugs.md#L587-L611).
- The [S3K presentation record](../../status/s3k-known-bugs.md#L7255-L7335)
  describes specific repairs under an open heading. Verify the remaining
  entry fades and PAL cases separately from the repaired Super stage
  layout and results column. Check [ending reunion and title-card
  differences](../../status/s3k-known-bugs.md#L7012-L7102) by roster,
  region and load path. A title mode alone proves none of these pictures.
- The [3 December benchmarks](2026-12-03-wave1-wave2-runtime-performance-audit.md#combined-benchmark)
  measured `cc04f47826` against `24cc978965`. All 19 matched workload
  pairs agreed on trajectory. Allocation dropped across all six workloads.
  AIZ on discrete graphics had a worse 99th percentile frame time,
  2.916 to 3.087 ms. Sky Sanctuary at 800 stopped before the last load.
  Repair the isolated runner, repeat the paired loads through the last
  transition and check cold start, peak memory, rewind and missed frames
  before carrying these results into release claims. Consolidate the two
  “Frame-deadline performance” headings in the development changelog.

## Can we make and publish the release safely?

### Rehearse the actual merge

GitHub `master` at `9b250d20d6` has two commits outside the shared history,
changing links in 39 files since the 0.7 tag. A read-only
`git merge-tree --write-tree --name-only` against each reviewed develop
tip reported the same four conflicts. The real promotion cannot be a fast-forward.

- Resolve `README.md`, [getting started](../../guide/playing/getting-started.md)
  and [the project history](../../project/ai-journey.md) in favour of the
  current hosting decision while preserving useful corrections.
- Review [TestBuildToolingGuard](../../../src/test/java/com/openggf/tests/TestBuildToolingGuard.java)
  by intent. The conflict spans a rewrite. The current file is 615 lines.
  Restoring the older side could revive thousands of lines of assumptions
  about retired workflows. Verify the actual CI triggers and job edges.
- Inspect even the automatic merges. Compared with `d39dffefeb` the
  uncommitted merge tree `09665a5c0f` adds 22 lines mentioning
  `git.openggf.com` outside the four conflicts. Review the other 13 files,
  including setup, TraceChaser, media, AMP and both skill trees. Some links
  can be intentional. Confirm the host of each repository and check the
  two skill mirrors together. Confirm the **push URL**, especially in a
  checkout where `origin` still points at the old host.

The [rollover example](../../project/release-rollover.md) predates this first
publication. Use the [0.8 runbook](../../project/v0.8-mod-api-publication-runbook.md)
and branch descriptor for current version and baseline decisions. Qualify
the actual resolved candidate in an isolated release worktree. No merge
resolution or release branch was created in this audit.

The [post-release branch sync](../../project/release-rollover.md#L52-L59)
also needs its own rehearsal. I compared GitHub `next` at `9320d31cad`
with `develop` at `d39dffefeb`. Each has commits the other lacks,
118 and 36 respectively. The current candidate signature files are
byte identical, Git blob `68bc430ba5`. A direct merge of develop into
next at those revisions reports **three conflicts**, separate from the
four involving master.

- `PaletteTextureOwner` combines different buffer lifetime rules with
  the guard against clearing live underwater selection during preparation.
  Repeat the [preparation check](#the-merged-fix-keeps-prepared-colours-off-the-live-scene)
  after resolving it, including abort, install and cleanup.
- `PreparedLevelGraphics` conflicts in imports. Review deferred writes
  and the scoped palette owner together. Compile with both platform
  backends and verify disposal after the rendering thread takes over.
- `RingManager` conflicts on the logger and the former fixed capacity
  for attracted rings. Preserve the changed slot handling and check
  collection, rewind and ring counts across transitions.

I used `git merge-tree --write-tree --name-only github/next d39dffefeb`.
This is a check on the present trees. The versioned release and any
further changes can alter the eventual conflict set.

### A green build cannot presently enforce all publication conditions

[The push policy](../../../.github/workflows/release.yml#L23-L47) and the
test job start separately. The native and JVM jobs depend on tests. The
[publication job](../../../.github/workflows/release.yml#L715-L740) needs the
two build jobs, checks cancellation and the JVM outcome, and never checks
the policy result. A failed policy job can coexist with a publication.
This is a finding from the workflow graph and [Actions dependency rules](https://docs.github.com/en/actions/reference/workflows-and-actions/workflow-syntax#jobsjob_idneeds).
I parsed all nine workflows and walked the publication job's dependencies.
The only ancestors were `test`, `build` and `universal-jar`. I did not push
to a publishing branch.

1. Require policy success explicitly. Test a rejected policy with otherwise
   complete packages. Preserve both required native downloads and the
   intended exception for macOS. Check missing artifacts, cancellation,
   failed tests and an incomplete creator kit. A manual dispatch packages
   without publishing and skips the push-only policy. It needs separate
   checks of these conditions.
2. The preflight treats every nonzero `git ls-remote --exit-code` result
   as an absent tag. Distinguish a confirmed no-match (2) from a transport
   or access error. I ran the exact shell step locally with a stubbed Git
   command. Return codes 0, 2 and 128 respectively produced step exits
   1, 0 and 0. The proposed tag was absent when checked on 15 December. Repeat on the intended primary just before authorisation.
   Remove the message suggesting deletion. Never pre-tag, move or reuse a
   published tag. Inspect partial releases before any retry.
3. [ROM validation](../../../.github/workflows/release.yml#L130-L172)
   is opt-in for manual dispatch on `release-fixtures`. Normal PR and master
   builds cannot attest to it. Tie the runner and local results to the
   reviewed commit. Re-run on changed source, metadata or merge resolutions.

### What the packages contain

- Rebuilt the standard and all-mods JVM packages with the production
  multiplayer channel. The actual [workflow archive checks](../../../.github/workflows/release.yml#L602-L704)
  passed. Both carry the required native library families and matching
  manifest sizes, hashes and enablement defaults. Standard has three
  modules. Time Attack and Boss Rush start enabled, MICA and TALON disabled.
  The larger edition has 23 modules, with the same two enabled. Update
  [the operator guide](../../project/release-publishing.md#bundled-first-party-mods)
  and product descriptions for Boss Rush and the actual catalogue.
- Both JARs on `43be207e88`, `ea295e99d5`, `3a51ea7170`, `34b3e0ade3`,
  `99786869cf`, `e3fa9246e4` and `d39dffefeb` opened a nonblank
  640 × 448 legal screen with no
  ROMs and closed with exit code zero on a window-close request. I
  repeated this in fresh directories with spaces and a non-ASCII character
  with the shipped 0.7 template set to French. Both migrated to format 2,
  dropped 176 default settings and kept French. These 28 launches used
  private Xvfb displays, software GL, null OpenAL and separate homes. No
  terms were accepted. This checks first launch and configuration migration,
  leaving input, playback, content discovery and real saves outstanding.
- **Notice review needed.** The 24 source notices across both modes,
  the top-level examples and the kit campaign have one normalised MIT text.
  A recursive scan through both JVM archives and their nested JARs found
  neither that notice nor its copyright line. `LICENSES/MIT-0.txt` is a
  different text. All 22 exported kit projects carried theirs. Verify
  [NOTICE](../../../NOTICE.md#L25-L27), include the corresponding notices
  in each distribution and add an archive check. Have the release owner
  review redistribution and attribution before signing off.
- The clean source-tree audit passed on `43be207e88` (17,867 paths)
  on `ea295e99d5` and `3a51ea7170` (17,870 each), on `34b3e0ade3`
  (17,897), on `99786869cf` (17,900) and on `e3fa9246e4` and
  `d39dffefeb` (17,901 each).
  Continue to exclude game data, local credentials, generated reference
  fixtures, personal settings and build outputs. Check both contents and
  file permissions on the actual release downloads.

### Linux native build and playable entry

On `ea295e99d5`, `34b3e0ade3` and `99786869cf` I built the x64 image with the
pinned Community GraalVM and the default 8 GiB build heap. The release
archive check passed on all three. I extracted the archive, compared the tree and executable byte for byte,
checked executable permissions and dynamic library resolution and verified
the sizes and hashes of all three external mods. Clean launch and upgrade
from the 0.7 French template passed in separate homes. None of the three
Linux archives contained the source notice.

- The retention audit passed 29,887 entries across 2,431 types on the
  first build and 30,033 entries across 2,442 types on both later builds.
  All three rejected a deliberately missing class. The normal boot and separate
  registration checks passed for both enabled mods. Master discovery
  returned `wss://multi.openggf.com:27900/master`. That checks DNS, not
  server availability.
- I ran the same AIZ1 recording through the [rendered benchmark](../../../tools/native-image/GameplayBenchmark.java#L47-L75)
  on all three revisions, on the JVM and the native executable. After 2,000
  frames, 4,000 measured
  frames gave the same centre, ring and camera digest `b20b4a74af557992`,
  84,300 total object observations, final centre `(2928,939)` and final
  pixel hash `−1556913707`. The framebuffer was nonblank. This is a
  portability check on software GL with no audio or rewind. It does not
  compare speed, fractions or all intervening pixels with the ROM.
- The additional rendered `--check-gameplay` passed for Time Attack.
  On all three revisions Boss Rush drew its menu, then threw on Enter. The [check](../../../tools/modding/native-linux/NativeGameplayCheck.java#L128-L146)
  puts the loop in `LEVEL` and [opens the menu](../../../tools/modding/native-linux/NativeGameplayCheck.java#L211-L218)
  with a [menu-only launcher](../../../tools/modding/native-windows/ExperimentalEngineBootCheck.java#L12-L20).
  Enter starts a run. The [launcher](../../../src/main/java/com/openggf/SceneRunLauncher.java#L74-L75)
  requires `MOD_SCENE`. The [ordinary entry](../../../src/main/java/com/openggf/ModSceneLauncher.java#L80-L96)
  sets that mode. Keep the menu check within its stated contract and
  separately test the real launch, exit and retry on the native image.
  The [release workflow](../../../.github/workflows/release.yml#L327-L342)
  exercises Time Attack boot only.

On both `ea295e99d5` and `34b3e0ade3` I repeated the failing check on
the JVM with the same JAR from each Linux package. It threw the same
exception. Changing only the initial menu key from Enter to Up passed,
including scene reopen. In a separate JVM control I passed that packaged
mod to `Engine.openTitleEntryScene`, waited for the menu and pressed
Enter. The real launcher reached `LEVEL` and the run was still active
180 ticks later, without a finding or disabled owner.

**The real Linux entry worked twice on each of two builds.** I extracted
the packages from `34b3e0ade3` and `99786869cf`, opened Extras in the hub, selected
Boss Rush, confirmed its default run and reached play. The HUD showed
three rings and the timer advanced. I held Escape, returned to the
hub and reopened the same entry. The menu pixel hash matched and the
second run again showed the HUD with three rings. All four launches logged
the same player start `(6304,1242)`. No exception or severe error was
logged. Closing the window exited zero. This distinguishes a broken
automation path from starting play. It does not cover death, retry
within a run, later bosses, completion or a physical display.

For `99786869cf` the command wrapper disconnected during compilation.
The scheduled process kept running. I verified the archive, test and
launch results in its output files and checked the actual window exit.
The three recorded results were 1 for the group containing the menu
failure, 0 for the JVM comparison and 0 for real entry. There was no
clean overall native smoke result.

### Installation and publication checklist

1. Finalise `pom.xml`, the macOS plist, API descriptor, runtime, signature
   pins, manifests and distribution names together. Freeze the versioned
   changelog, update the index, README, summary and release notes. Align
   supported revisions, modes, ports, compatibility, known issues, required
   Java and actual downloads. Date the release when cut.
2. The [atlas](project-source-atlas.html) was last refreshed for 0.7 in
   `e7aafca11b`. Generate it from the reviewed versioned source. Check the
   embedded input SHA, labels, timeline, imports, repository views and
   missing evidence. Commit it, then qualify the resulting final SHA.
   Prepare and review new [website reels and posters](../../../tools/media/README.md#website-hero-reels)
   from that candidate. Track the matching WebZone branch separately.
3. Dispatch preparation with ROM validation on the candidate and review
   every expected job and skip. Require Windows x64, Linux x64, standard
   and all-mods JVM downloads, and the creator kit for a published API.
   Record the Apple Silicon result explicitly. Its 45-minute build can
   fail without blocking publication. If unavailable, document the Java 25
   route and the [manual package procedure](../../project/release-publishing.md#manual-macos-package).
   Windows and macOS were not built or played during this Linux audit.
4. Install from the archives into an empty directory with spaces and a
   non-ASCII name. Check executability, shared libraries, config discovery,
   first launch, stock/offline operation, optional mods, appearance imports,
   trust prompts, logs and clean shutdown. Upgrade a copy of a real 0.7
   profile. Check slots, replays, records, controls, old candidate mods,
   editor data and rollback without overwriting a user's profile.
5. Only an authorised push to GitHub `master` should publish. Confirm the
   release and tag point at the tested SHA. Download each asset again,
   verify its digest against the tested artifact and repeat launch checks.
   The [website notification](../../../.github/workflows/release.yml#L830)
   can fail after publication. Retry that job or the website refresh alone.
   Check the actual version, links, media and fallback copy on the site.
6. After publication carry the byte-identical `0.8.0` pin into both lines.
   Move develop to `0.9.prerelease` and next to `0.10.prerelease`. Both
   use the `0.9.0` candidate. Advance policy, runtime, plist, pins, notes,
   changelogs and trace scope together. Preserve the published surface
   when rebuilding samples against the released kit.

## What is already in flight?

At 01:02 UTC on 16 December GitHub had three open PRs against develop
and 15 open issues, excluding this audit. The counts are a triage aid.
Missing campaign, packaging and service work is not fully represented by
those tickets. Both the [integration smoke](https://github.com/OpenGGF/OpenGGF/actions/runs/49536842452)
and [push policy](https://github.com/OpenGGF/OpenGGF/actions/runs/49536842646)
passed for `43be207e88`. On `ea295e99d5` the
[push policy](https://github.com/OpenGGF/OpenGGF/actions/runs/49552211101)
and [integration smoke](https://github.com/OpenGGF/OpenGGF/actions/runs/49552211138)
both passed. On `3a51ea7170` the [push policy](https://github.com/OpenGGF/OpenGGF/actions/runs/49582795416)
and [integration smoke](https://github.com/OpenGGF/OpenGGF/actions/runs/49582795510)
also passed. On `34b3e0ade3` both the
[push policy](https://github.com/OpenGGF/OpenGGF/actions/runs/49613482187)
and [integration smoke](https://github.com/OpenGGF/OpenGGF/actions/runs/49613482135)
passed. Neither workflow checks the entire release procedure.
The push policy passed for the next two merges. GitHub cancelled
the integration smoke for [`9694963228`](https://github.com/OpenGGF/OpenGGF/actions/runs/49644266507)
and [`72bb17d7bc`](https://github.com/OpenGGF/OpenGGF/actions/runs/49645490411)
during subsequent merges. On `99786869cf` the
[push policy](https://github.com/OpenGGF/OpenGGF/actions/runs/49645502241)
and [integration smoke](https://github.com/OpenGGF/OpenGGF/actions/runs/49645501368)
passed. The [hosted smoke log](https://github.com/OpenGGF/OpenGGF/actions/runs/49645501368/job/152903709002)
shows 18,363 executed out of 19,082, with 719 skips. Of the 774 guards,
773 passed and one skipped in `TestTraceChaserBoundaryGuard`. That
class's [Lua assumption](../../../src/test/java/com/openggf/tests/TestTraceChaserBoundaryGuard.java#L151-L154)
is the only explicit skip I found there. The local Lua 5.4 run passed
all eleven in that class. Keep the hosted count separate from the
full-media tests.

On `e3fa9246e4` [push policy](https://github.com/OpenGGF/OpenGGF/actions/runs/49660156602)
passed and [integration smoke](https://github.com/OpenGGF/OpenGGF/actions/runs/49660156580)
was cancelled. On `d39dffefeb` [push policy](https://github.com/OpenGGF/OpenGGF/actions/runs/49666576874)
passed. [Integration smoke](https://github.com/OpenGGF/OpenGGF/actions/runs/49666576794)
also passed. Its [test log](https://github.com/OpenGGF/OpenGGF/actions/runs/49666576794/job/152979307578)
reports 18,368 executed out of 19,089 and 721 skips. Of 774 guards,
773 executed. Again the single skip was in `TestTraceChaserBoundaryGuard`.

| Proposed change | Disposition for the freeze |
| --- | --- |
| [#775](https://github.com/OpenGGF/OpenGGF/pull/775) · `e5b841a86c` | **Merged at 18:19 UTC** in `34b3e0ade3`. Excluded from the open count. Its 508 changed files include a new recorder pin. [TraceChaser #20](https://github.com/OpenGGF/TraceChaser/pull/20) merged. A depth-one fetch of its exact pin `24fc9d4b31` from the configured URL into an empty repository passed `git fsck` and matched tree `cfebfe06d1`. |
| [#776](https://github.com/OpenGGF/OpenGGF/pull/776) · `a2f04a353a` | **Merged at 20:50 UTC** in `9694963228`. The worker now builds its own palette reservation. CI and kit passed. Verify cancellation under load and repeat the packaged transition on target hardware. |
| [#752](https://github.com/OpenGGF/OpenGGF/pull/752) · `d85abfb4e2` | **Original result.** CI passed. The [kit job](https://github.com/OpenGGF/OpenGGF/actions/runs/49037734394/job/150836498029) failed on the old upload action, superseded by `baa23e7108`. Refresh the job after solving the separate runtime ownership failure. On `d39dffefeb` the 11 focused tests passed but the [full sweep added 16 errors](#protect-borrowed-roms-at-the-creator-boundary). #783 no longer proposes a shared cleanup. |
| [#753](https://github.com/OpenGGF/OpenGGF/pull/753) · `2b956fda14` | Conflicts. The leader lookup and typed PLC assertion already have equivalents. Six retained classes from its failure list passed 173 cases. The water-motion, fixed-end-card and secondary-audio tests are gone. Reproduce any remaining S1 air countdown issue with a current caller before taking the lazy roster change. Preserve the later pause guard. |
| [#754](https://github.com/OpenGGF/OpenGGF/pull/754) · `cddd7b13a0` | Conflicts. Defer the larger Stageplay expansion unless explicitly selected. The 65-file change would add 31 lines to the candidate signature pin and reopen the migration and API review. |
| [#782](https://github.com/OpenGGF/OpenGGF/pull/782) · `65529cdd48` | **Merged at 20:56 UTC** in `72bb17d7bc`. CI and kit passed. Verify the Carnival Night gap and Sky Sanctuary camera jump at 426 × 240 in both ordinary and retry routes. The retired 800-wide Carnival Night case is separate. |
| [#783](https://github.com/OpenGGF/OpenGGF/pull/783) · `4766ed4935` | **Merged at 20:56 UTC** in `99786869cf`. CI passed. This revision confines the change to the CD test. It no longer changes the product's shared secondary ROM cache. The [kit download failure](https://github.com/OpenGGF/OpenGGF/actions/runs/49620924652/job/152815663862) was on the earlier revision. |
| [#784](https://github.com/OpenGGF/OpenGGF/pull/784) · `7ed45fd5a7` | **Merged at 22:45 UTC** in `d39dffefeb`. [CI](https://github.com/OpenGGF/OpenGGF/actions/runs/49641034488) and [kit](https://github.com/OpenGGF/OpenGGF/actions/runs/49641034520) passed. Check mid-glide reversal in both directions including object-owned frames, reverse gravity and the sidekick. The reported symptom is a sprite facing right after movement has turned left. Keep rendering separate from movement. |
| [#786](https://github.com/OpenGGF/OpenGGF/pull/786) · `5fc189883f` | **Merged at 22:10 UTC** in `e3fa9246e4`. [CI](https://github.com/OpenGGF/OpenGGF/actions/runs/49656479381) and [kit](https://github.com/OpenGGF/OpenGGF/actions/runs/49656479398) passed. This ports Forgejo #881, including the continue-code sound latch and music header handling. Check a cold menu, 1-up interruption and restore, sound-test 00, both S1 revisions and ordinary S2 music requests. Keep the deliberate latch distinguishable from a silent first request. |

On `d39dffefeb` I recalculated each open develop merge. #752 combines
without file conflicts at `aad6961d31`. #753 still conflicts in
the sprite access class and two tests. #754 conflicts in the
changelog. The actual #784 merge differs from the earlier
[combined check](#palette-runway-donor-and-knuckles-together)
by the 13 files of #786. The stable patch IDs of those differences
matched (`5270566788`).

Before #781 merged I checked pairwise Git merges without changing
a branch. The earlier #781 revision (`2ae740c552`) and #782 combined
cleanly. #782 also combined separately with #775 and #776.
#753 and #754 conflicted with each other in the sprite access class
and two tests. Textual compatibility cannot settle runtime behaviour,
as the #752 control demonstrates.

[Android #780](https://github.com/OpenGGF/OpenGGF/pull/780) merged on next
as `caa17e5a60` (`0.9.prerelease`). [Android #785](https://github.com/OpenGGF/OpenGGF/pull/785)
also targets next. Both are outside this release.
This review does not grant merge approval.

### Work still on Forgejo

At 01:02 UTC on 16 December GitHub was at `d39dffefeb` and Forgejo
still reported `99786869cf`.
I checked the open PRs and issues on both hosts again. GitHub is
the publishing host since [`2f52c6b357`](https://github.com/OpenGGF/OpenGGF/commit/2f52c6b357).
Of the 13 Forgejo issues, 12 have matching numbers and titles on GitHub.
That leaves **16 distinct issue reports** across both trackers. The
three GitHub-only reports are #756 to #758. The outstanding Forgejo-only
report is [Casino Night #818](https://git.openggf.com/OpenGGF/OpenGGF/issues/818).
It explicitly requests a fix and regression coverage before 0.8. Keep
[the reproduced layering fault](#casino-night-launcher) on the release list even if GitHub's bug count is zero.

[Forgejo #881](https://git.openggf.com/OpenGGF/OpenGGF/pulls/881)
is closed. `git range-diff` against the merged #786 shows only
discrepancy-list numbering and context changes. The second patch
is identical. The [earlier kit failure](https://git.openggf.com/OpenGGF/OpenGGF/actions/runs/665/jobs/0)
belongs to the closed revision. Count the work once.

All three remaining Forgejo proposals target develop. I compared
their heads against `d39dffefeb` with `git rev-list --left-right --count`,
`git cherry` and `git merge-tree --write-tree --name-only`. Each had
unique changes and a conflict. None was included in the tested revision.

| Forgejo proposal | Commits behind / ahead | Decision |
| --- | ---: | --- |
| [#265](https://git.openggf.com/OpenGGF/OpenGGF/pulls/265) · `96f1146fe6` | 3,278 / 2 | Draft for 0.7. The changelog conflicts. Do not apply old native reachability limits without testing creator mods on the actual macOS runner. [The present job](../../../.github/workflows/release.yml#L288-L325) allows macOS to fail. Decide whether the download is promised. |
| [#214](https://git.openggf.com/OpenGGF/OpenGGF/pulls/214) · `a74478f4c6` | 6,627 / 26 | Post Two Ambush changes shared session and controlled gameplay code. Conflicts include level state and camera start. Defer the prototype. |
| [#213](https://git.openggf.com/OpenGGF/OpenGGF/pulls/213) · `c0b3c048fe` | 7,111 / 29 | Three Openings conflicts in input, the game loop and audio, among others. Keep its multi-process host outside the freeze. |

Those three returned no check results. Counts include merge commits
and give no measure of how much code should be carried across.

### Open issues by decision

- **Replay owners** should reconcile [#758](https://github.com/OpenGGF/OpenGGF/issues/758)
  (fresh P1 interact labels), [#757](https://github.com/OpenGGF/OpenGGF/issues/757)
  (Tails ICZ miniboss slots, reported at 10,794) and
  [#756](https://github.com/OpenGGF/OpenGGF/issues/756) (Super Tails bird
  cursor on independent LRZ3 entry, reported at 8,938) against the final
  receipts. These are the original ticket observations. See the
  [new results and label hazard](#what-a-passing-cold-start-report-leaves-open)
  before closing any of them. No ad hoc import of auxiliary state.
- **Campaign and menu owners.** For [#229](https://github.com/OpenGGF/OpenGGF/issues/229),
  preserve the original [cold DEZ1 comparison](#the-original-cold-death-egg-input)
  and resolve the row 16,448 boundary. For [#264](https://github.com/OpenGGF/OpenGGF/issues/264)
  fix the [saved no-donor case](#saved-sidekicks-in-sonic-2) as well
  as checking the menu.
- **Creator tools.** [#232](https://github.com/OpenGGF/OpenGGF/issues/232)
  and [#234](https://github.com/OpenGGF/OpenGGF/issues/234) concern an
  authoring path outside the reviewed branch. The checkpoint identified
  by #232, `8d160dc903`, contains `TypingHedgehogNativeCourseCompiler`
  and `NativeSectionTravel`. It is not an ancestor of the audited tip.
  Neither class exists on develop. The [shipped travel class](../../../examples/typing-of-the-hedgehog/src/main/java/typinghog/play/SectionTravel.java#L16-L23)
  uses `TerrainRehearsal`. Keep the compiler and matching launcher work
  with the branch proposing it. For [#233](https://github.com/OpenGGF/OpenGGF/issues/233),
  I reproduced the **ownership discrepancy** on `34b3e0ade3`. In a
  native registration outside a callback all three dynamic entries had
  no mod owner. Inside a `boss-rush` callback the platform, fan and
  bubble carried `boss-rush` even though the spawns had no owner and the
  defining classes belonged to the engine. [Inherited registration](../../../src/main/java/com/openggf/level/objects/ObjectCallbackRouter.java#L359-L365)
  can take a scoped owner and [capture](../../../src/main/java/com/openggf/level/objects/ObjectRewindLifecycle.java#L155-L168)
  saves that value. A normally placed platform itself occupies a
  placement slot. Its two dynamic children showed the same discrepancy.
  The [parent-first JVM loader](../../../src/main/java/com/openggf/mods/code/ModDependencyClassLoader.java#L11-L27)
  resolved all the classes. All four graph restores and the next bubble
  movements passed. The missing solid reference from the paused Typing
  build remains unverified. Reproduce that paired restore on its own
  branch with its actual resolver. Keep the strict reference check.
- **Commit and checkout tooling.** The [checked commit helper](../../../tools/testing/checked_commit.py)
  for [#230](https://github.com/OpenGGF/OpenGGF/issues/230) and
  [integration owner](../../../tools/git/INTEGRATION.md) for
  [#256](https://github.com/OpenGGF/OpenGGF/issues/256) already landed
  in `2c0fd73b2c` and `024c55f531`. I restored the 14
  `test_run_category_checked_commit.py` cases on the old and new helpers
  in disposable repositories. All passed on both. The 20 current
  `test_integrate.py` cases also passed. Review the remaining rollout
  requirements before closing the tickets.
- **Queue and compilation.** [#231](https://github.com/OpenGGF/OpenGGF/issues/231)
  has a correction in `602107b067`. The five trace skills have no direct
  Maven test command and the mirrors agree. The S1 GHZ1 example selected
  the intended class in a dry run. But 29 Python test files disappeared
  from `tools/testing` since `4dc3f63510`, including the checked-commit
  and skill controls. The old `test_run_category_skill_examples.py`
  passed eight tests there and failed to import `maven_queue.build_only`
  on the new queue. Preserve the useful checks in the current framework.
  For [#235](https://github.com/OpenGGF/OpenGGF/issues/235), a worktree lock
  cannot attest to all compilation inputs or prevent external edits during
  a build. For [#261](https://github.com/OpenGGF/OpenGGF/issues/261) the old
  `--lean` request now goes through to Maven in a dry run. Check clean
  compilation of the current selection against the declared memory budget
  before closing it. The old source count no longer describes develop.
- **Capture tools.** [#254](https://github.com/OpenGGF/OpenGGF/issues/254)
  and [#255](https://github.com/OpenGGF/OpenGGF/issues/255) need paired
  instrumented and uninstrumented controls, common inputs, build identity
  and a common clock. [TraceCaptureManifest](../../../src/main/java/com/openggf/tools/TraceCaptureManifest.java#L98-L105)
  can relate a lag-filtered clip to rows. The [comparison utility](../../../tools/traces/compare_frame_comparisons.py#L15-L21)
  explicitly leaves input and environment equivalence to the caller.
  Preserve that distinction in the release evidence.

## Which independent checks still run?

### Audio controls

I checked all 98 files against the byte counts and SHA-256 values in
[the external fixture manifest](../../../src/test/resources/audio/contracts/external-fixtures-v1.json).
The original resources came from `718c3311f2^`. For
`audio/nuked-opn2/port/expected.txt` the matching payload is the part
removed from that file, lines 469–620. No audio generated by the current
engine was used as a reference.

- `-Paudio-reference` selected just two cases on develop, both in
  `TestSmpsPhysicalPolicy`. Both passed. Restoring missing tests and helpers
  from the 24 historical tagged classes brought the selection to 282.
  All 282 passed on both the 0.7 tag and the current runtime. The 25
  measurement lines were identical. Several of these tests check that
  a known difference remains correctly measured.
- S1 matched eight of 20 song windows. The first mismatch in `w015-id87`
  was `PSG3.overridden` at tick zero, true in the reference and false
  in the engine. S2 CPZ matched 719 ticks with writes. In `w20107-23600`
  writes differed on 2,323 of 3,483 ticks from row 20,114. Ignoring writes
  left 490 differences starting at row 22,997 on `PSG1.volFlutter`.
  The [audio log](../../status/audio-frontier-log.md) retains the S3K
  AIZ1 residual and the older PCM packet 43 result. I did not recapture PCM.
- The restored `-Paudio-stress` comparator streamed 434,417 frames on a
  32 MiB child heap. The optional `-Paudio-local-wave` comparison failed all
  seven legacy WAVs on both revisions. First mismatch, maximum and RMS
  error matched in each pair. For instance `sfx_ring.wav` differs at
  sample zero, 361 versus zero, maximum 7,248 and RMS 1,384.07. These are
  historical files from `c09442d018^`. They cannot establish an audible
  regression in 0.8. Use a reviewed reference, preserve intentional
  tolerances and obtain the listening verdict.

**Sonic 2 music requests.** The three tests added in
[#786](https://github.com/OpenGGF/OpenGGF/pull/786)
covered sound-test zero, a second 1-up and the previous song header.
I also ran the 13 former tests from the same path. They all passed
on `99786869cf`. On the two later revisions the historical source
needed five call-site adjustments for the new voice-table pointer.
With zero for the new argument, all 13 passed on `e3fa9246e4` and
`d39dffefeb`. I matched their identities and left all assertions
unchanged. These cover requests and state, with no audible comparison.
Use the new tests as well to exercise a nonzero saved pointer.

**Live FM changes.** All eight `TestSwitchableFmChip` cases passed.
The [sustained chord check](../../../src/test/java/com/openggf/audio/synth/TestSwitchableFmChip.java#L170-L221)
measures its largest sample step in the last 2,205 of 26,460 frames.
The 20 ms mix has already finished then. I repeated its LFO chord on
the packaged engine at 44,100 Hz in both directions after 2,205, 6,615,
14,862 and 44,100 frames. Rendering one frame at a time identified
the end of the transition. Blocks of 512 and 26,460 produced identical
samples throughout. All samples before the mix matched the source.

The 882-frame mix began 25.06, 85.19, 500 and 500 ms after the request
in both directions. The last two reached the [warm-up limit](../../../src/main/java/com/openggf/audio/synth/SwitchableFmChip.java#L18-L32).
Across the eight trials, the largest adjacent stereo sample step during
the mix, including both boundaries, was 532. With no switch the maximum
in those windows was 645. Relative to a never-switched destination core,
mixed RMS ranged from 0.754 to 0.913. The cosine similarity of the two
channels' combined Hann-windowed magnitude spectra was 0.8640 to 0.9916.
In the final 2,205 frames the ratios were 0.990 to 1.054 and similarity
was 0.9962 to 0.9987. These are measurements of one synthetic chord.
Agree limits and listen to the dip, latency, SFX and DAC across actual
songs. The [FM gate](../../project/v0.8-roadmap.md#acceptance) also
requires rewind and a fast-core control. No listening verdict was inferred.

### Tooling and localisation

On `34b3e0ade3`, `99786869cf`, `e3fa9246e4` and `d39dffefeb` the
`tools/testing` selection passed 232 tests and skipped one on each
revision. The catalogue quick check passed on all four.

The following are separate `unittest discover` runs before #775. Directories under
`tools/` are named relative to that directory unless a root path is given.
A passing Python package test on Linux cannot certify a native build.
These counts include the listed skips. They are independent of the JUnit
and export results.

| Selections | Outcome |
| --- | --- |
| `testing`, `i18n`, `native-image`, `modding` | 225 (one skip), 13, 6 and 139 (four skips). No failures. |
| `git`, `project_atlas`, `disasm`, `traces`, `soniccd` | 27, 14, 23, 19 and 213 (27 skips). No failures. |
| `media`, `test_reel`, `audio/tests` | 58, 21 and 75 with NumPy and SciPy available. No failures. |
| `racing/server`, `racing/deploy`, `examples/second-strike` from the root | 10, 8 and 5. No failures. |
| `modding/native-linux`, `modding/native-windows` | Three each. No failures. |
| `timing`, `timing/m68k-closure`, `timing/native-ledger` | 30, 53 and 33. No failures with the pinned disassemblies and GPGX source at `051d430d` available. |
| Eleven separate `timing/s3k-instruction-ledgers` selections | 169 cases. 73 passed. 96 skipped for missing optional inputs including cold-entry and native reference data. |
| `bizhawk`, `performance`, `parity` | Discovery counted 51, 8 and 44 respectively, each with one import error. The affected module's tests never ran. |
| `modding/playable_art` | Three passed, four errors. All seven passed after correcting paths in a disposable tree. |

Three entry points also failed at `--help`. Both
[run_s2_fixed_tail_pressure.py](../../../tools/bizhawk/run_s2_fixed_tail_pressure.py#L26)
and [run_isolated.py](../../../tools/performance/run_isolated.py#L13) import
the removed `maven_slot`. [measure_native.py](../../../tools/parity/measure_native.py#L30)
needs `category_artifacts.stop_process_tree`. Migrate callers to the queue
and the supported process owner, or retire the commands and all references.
In the MICA path control I pointed `wave3/build.py` and the S1 endings
builder to `art/mica/sheet/palette.yaml`, the S1 reference script to
`production/mica/wave3/build.py`, and the handoff test to that palette
and `production/mica/native-pose-pilot`. This recovered the Python tests
only. The packaged creator project still needs its own fix.

`tools/i18n/catalogs.py check` passed. Comparing with `v0.7.20261105`,
`warn-gaps` flagged 204 locale/key pairs across 22 changed English keys.
I repeated that comparison on `34b3e0ade3` with the same totals.
I ran `com.openggf.i18n.CatalogTool` against the source directory and
from both packaged JVM editions on that commit. The runtime ICU parser
accepted all 3,482 English messages and 20 catalogues. The two packaged
reports matched the source report byte for byte.

On `d39dffefeb` I checked both JVM editions, the standard versioned
rehearsal and the test fixture control. In each archive the generated
`i18n/catalogs.list` named every input exactly once. All seven source
files and 19 translations matched the checkout byte for byte. All
eleven catalogue classes matched across the archives. No source
catalogue, translation, loader or catalogue tool changed since
`34b3e0ade3`.

Fallback-aware reporting leaves
two missing keys in every translation, the label and help for
`settings.key.audio_fm_core_toggle_key`. The 19 locales had no stale
messages and no recorded human reviews. Each still needs review of
`legal.body` and four trust strings. `es-419` has 91 translated entries
of its own and inherits from Spanish. Check the actual fallback on screen.
Decide which locales to advertise and which quality limits to disclose.
The warnings do not fail CI.

## How to repeat the checks

Use the [testing guide](../../../tools/testing/README.md), JDK 25 and
Lua 5.4. Keep each large selection in a fresh checkout or give it its own
report paths. Use a task directory on disk for temporary files. Require
the wrapper to find the intended media by hash. Save the effective
selection, media declaration and SHA with each result. Preserve failures
before trying a fix. Overlapping selections and parameterised tests make
raw totals unsafe to add.

### Required and diagnostic selections

Each line below is an independent selection. For the final release use
the actual resolved candidate and rerun the exact
[local qualification](../../project/release-publishing.md#local-exact-candidate-rom-qualification)
once it exists again.

```bash
python3 tools/testing/maven_queue.py -Dmse=off -Pfull-suite test -B
python3 tools/testing/maven_queue.py --suite guards
python3 tools/testing/maven_queue.py --no-roms -Dmse=off -Pfull-suite test -B
python3 tools/testing/maven_queue.py -Dmse=off test -Ptrace-replay -B
python3 tools/testing/assert_release_trace_coverage.py
python3 tools/testing/maven_queue.py --suite trace-torture --forks 2
python3 tools/i18n/catalogs.py check
python3 tools/i18n/catalogs.py warn-gaps --base v0.7.20261105
python3 .githooks/audit-release-tree.py HEAD
```

For the three-image control, use `--no-roms` to turn off auto-discovery
and explicitly pass `-Dsonic1.rom.path`, `-Dsonic2.rom.path` and
`-Ds3k.rom.path` with absolute paths and `-Dopenggf.test.gl.native=true`.
Use [the release skip declaration](../../../.github/workflows/release.yml#L181-L204)
from the same checkout. Before #775 this included two missing bonus
fixtures, both set false. The merge removed those two declarations. Compare individual XML
testcase identities, status, skipped reason and first failure. Wrap the
trace run in [begin and collect](../../../tools/testing/compare_release_traces.py)
with the original Maven log and exit code on each revision. Retain both
results even if the first command fails.

For #775, use the matching producer pin and
`python3 tools/tracechaser/traces/validate_trace_v5.py src/test/resources/traces --require-frame-keyed-auxiliary`.
Add `--fill-missing` to the torture command. Pass its report directory to
`summarize_trace_torture.py --require-complete --json target/trace-summary.json`.
Run `com.openggf.tools.TraceWindowAuditTool` on that summary. Generate the
separate `--cold-list target/trace-cold.list` and run the resulting list with
`--suite segment --segment @target/trace-cold.list` and fresh report paths.
The ordinary profile, summary and cold list answer different questions.

To compare independent starts, keep the sweep's movement and contact
streams in one directory and the separate segment run's in another.
Require exactly one independent observation per named path. Pair it
with the complete chain occurrence for that path. Check for duplicates,
missing or additional keys before comparing the recorded and observed
fields. For all unmatched keys compare `zone_act_state` at departure
with the metadata and the last independent row. Check support only
when both statuses have bit 3. Report an unavailable slot separately.
Do not substitute the live index for the reference or equate an index
change with an object substitution.

For the nine recordings with slot changes, observe
`ObjectManager.getRidingObject` at the same comparison call.
Log the character, frame, live slot, object class, coordinates,
spawn ID, subtype and `romObjectCodePointerHighWord()` where present.
First compare the movement and contact streams against the prior
independent pass. For shared support use the recorded slot and
the same row's `object_state` in `aux_state.jsonl.gz`. Check the
engine's observed slot against its own contact stream. Reject duplicate
keys. Compare the high 16 bits of `object_code` and the raw subtype.
Where coordinates differ, inspect collision offsets separately from
drawing and compare the contact anchor.

For the #752 comparison use the merge tree `aad6961d31`. Run
`-Pfull-suite -Dtest=TestHeroesSuperAndTortureDedup,TestModApiPreFreezeFixes`,
then the two-fork sweep without `--fill-missing`. Compare to the first
stock sweep before `TestTraceSegmentLocalizer`.

For the Python matrix use `python3 -m unittest discover -s DIR -p 'test_*.py'`
in each listed directory. Run the eleven instruction-ledger directories
separately, including `vint` and its `drawlevel`, `hint`, `hud` and `nem`
children. Inspect optional-input skips explicitly.

For the Linux check use the [pinned native build](../../../tools/native-image/README.md)
and the prepare, compile, Linux package and archive validation steps in
`release.yml`. Keep the staging tree for the byte comparison. The mods
are external in `target/native-mods/mods`. My first check looked for
them inside `engine-input.jar`, which contains the manifest instead. A
nonstandard 6 GiB compile exhausted the heap on `ea295e99d5`. Retain the
8 GiB setting. Run `--audit` and the workflow checks from an empty
directory using the extracted executable. Test the negative control
with `--audit` on a one-line file containing `C`, a tab and a non-existent
class name. For `--check-mods` place each selected archive in `mods` beside
the binary. For `--check-gameplay` use an isolated working directory with
just the selected mod in `mods` and pass the three absolute ROM paths.
Use private homes and a separate display for each window test.

For the JVM menu control run `NativeGameplayCheck` on the matching
native host classpath with `boss-rush` and no optional scene commands.
In a diagnostic classpath override replace the first synthetic Enter
with Up. For the launch control extend `BossRushSceneFixture` and call
`boot(false, List.of("s1", "s2", "s3k"))`. Use `ModTestKit.openTrusted`
on just the packaged Boss Rush mod with temporary storage and the
registered ROM manager. Open the title entry through the engine.
Require `MOD_SCENE`, finish the fade, press and release Enter, wait for
a live hosted run in `LEVEL` and check it again after 180 ticks.

For the packaged launch use a fresh extraction, a private home, null
audio driver, software GL and an owned Xvfb window. Use the [capture
helper](../../../tools/media/engine_window_capture.py#L27-L75) to create the
display and check the PID and focus before sending any keys. Give the
separate config three absolute verified ROM paths, English, a settled
setup guide and the disclaimer off. Use the default two enabled mods.
From the game card go up to the tabs and right twice to Extras. Select
Boss Rush by label. Here Blue Spheres and Time Attack preceded it.
Confirm the highlighted start, wait for play, press Right and hold
Escape until the hub returns. Select the same entry and run again.
Check both runs, the output log and the window close status.

Run both versions of `GameplayBenchmark` with
`examples/second-strike/walkthroughs/routes/aiz1-sonic-solo-native-cold.bk2`,
the same S3K cartridge, `2000 4000 0` and surfaceless EGL. Compare the
trajectory, active object total, final centre, pixel hash, renderer and
GL version. Shared host timings are unsuitable for a performance claim.

### Reproduce the movement counts

Use the [cartridge diagnostic](../../../tools/bizhawk/README.md#movie-endpoint-diagnostic)
and its comparison on the movies named in `source_bk2` under
the S1, S2 and KiS2 complete emerald runs, the four S3K runs and the
S3K normal route. Use the exact movie from that run, or the matching
`_movies` file where required. The main sweep used TraceChaser
`aa55b4b55a`. Replaying with the optional movement output reproduced all
eight mode logs byte for byte. Use the [offset contract](https://github.com/OpenGGF/TraceChaser/blob/aa55b4b55a4565139f37083a9285dacf51073970/bizhawk-headless/docs/s3k-completerun-profiles.md#L70-L77)
for these post-input samples. Count each file once. Keep the two shifted
lookups as negative controls only.

I tested the final reader on ordinary, AIZ and local-movie inputs
with and without identical copies of the same movie under the trace
root. All six controls passed. It rejected all 118 adverse cases,
including differences in both actors' fields, bad offsets, truncation,
a different same-named movie, unpaired data and missing hashes.
These reader controls use synthetic data.

For the extended comparison, take the source of every ordinary S1,
S2, KiS2 and S3K recording except the S1 credits demos. Resolve a
missing name from the single local BK2 and group the files by SHA-256.
Pass the original file and the two outputs from the same invocation to
the Python reader. Give `--root` the trace directory. Count the seven
S1 presentation recordings when checking reference integrity and remove
them when counting ordinary movement. Compare the input column at
`bk2_frame_offset + frame`. For `aiz_end_to_end` use one less **only**
for the state. Check the input masks independently against the original
controller stream. Preserve lag and all pause inputs.

For the direct engine cross-check, join by movie digest, state input
and player. Verify uniqueness. Compare each ordinary movement tuple
against the ten fields from the probe, keeping its raw status and
routine separate. For S1 look up the last logged ID at or before the
input. Count an empty slot separately.

For the player check preserve the original row and report the literal
comparison first. In a second pass use only an advertised V5 S3K
`partial_object_pass` pair validated by `TraceData` for a gameplay
step. I verified disjoint adjacent rows, the even return address
in the permitted interval, a new gameplay step at the partial row,
the held gameplay counter and both interrupt and lag counters advancing
once on the next row. Use that row for the state only. Keep the
original command and row number.

I also computed a digest on each side with the same observed row keys.
For each fixture below the trace root in ascending path order, append
the relative directory name (UTF-8, slash separators, no trailing slash),
a zero byte and the number of paired samples in that fixture as a
big-endian unsigned 32-bit word. Append each record in increasing
local row order with lead before partner. Encode the row as four
big-endian bytes, the actor as one byte (lead 0, partner 1), then
ten big-endian 16-bit values in the order `x y x_sub y_sub x_speed
y_speed g_speed angle air rolling`. Use the low 16 bits for signed
speeds and 0 or 1 for flags. Exclude empty slots, demos and disc rows.
Take SHA-256 of the concatenation. The two targets are

| Cartridge sample selection | SHA-256 |
| --- | --- |
| Literal input | `f519c4673d9e2126f2fd60bcbb35a9b3e02c33ed117035ea1654372d532966fb` |
| Validated completions, also the observed engine result | `c040e3d2607c4fc84d807de7b8e325dd2cc21b403a1a9482dbcb2d4776e33165` |

The digest tests the selection and values together. It cannot establish
coverage of any unobserved row. Keep first differences by recording and
input for diagnosis.

I rebuilt the movement-only version of the probe against a clean fetch of `24fc9d4b31` and
repeated the Angel Island check with and without `--root`. The mode
file and decompressed movement file matched the earlier probe byte
for byte. The 20,798 lead and 20,698 partner records agreed. The
probe refused to overwrite an existing mode file.

With the final ring-capable probe I repeated the 4,806-input S1 GHZ1
movie in mode-only and movement modes. The mode files were identical.
All 3,905 stored player rows agreed. The program rejected an existing
output path and the S3K-only observer on S1. For the 466,334-input
normal Sonic and Tails movie the new mode file and decompressed
movement output matched the earlier observer byte for byte. All
465,378 primary and 463,018 occupied partner rows across all 15 files
agreed. I checked the logged compressed-file digests and the counters
on every input. All 172,862 overlapping ring records matched the
narrower probe, as did the five selected spill comparisons. A further
run included both position fractions, routine and render flags. The
first nine columns of every row matched the previous export exactly,
including the counters on inputs with no observed ring. All 228,634
normal-gravity slot observations were on 17,471 inputs. Cross-checking
the counters and ring total on all 464,659 stored rows of the 14
gameplay recordings also found no difference. These runs reuse the same movie.

**Observe live engine results before grouping.** The following was
temporary instrumentation in the diagnostic trees. It is absent from
the production build. Do not feed comparison data to gameplay.

1. Collect the map from each `FrameComparison`. For standalone replays, S1 demos and
   special stages, read `DivergenceReport.allComparisons` just before
   writing the full report. For each live run collect the result passed
   to `LiveTraceComparator.absorbDivergentFields` before it discards
   matches. Save at the segment summary. For CD levels, observe the
   result of `CdStageTraceComparison.compareRow` in `TestSonicCdRunChain`.
   Exclude artificial negative tests and reports outside the fixture root.
2. Key by fixture path, invocation, zero-based row and character. Require
   `x y x_sub y_sub x_speed y_speed g_speed angle air rolling` together
   in one map. For the partner use the declared prefix, including
   `sidekick_` or `tails_`. Count a second call on the same key only if
   the first had no complete sample. Keep the first eight-field case
   separate when only the two fractions are absent. Record name, expected,
   actual, numerical delta, severity and observed mismatch before grouping.
3. Read the matching compressed physics file independently. Use the
   `player_` or `sidekick_` columns and require `frame` to equal the
   ordinal. Compare at native width. When the target differs from the
   physical row, verify the actual replay phase and the independently
   recorded completion. Never search forward for an arbitrary match.
   Keep the offsets and first differences. For stage-specific maps count
   occurrences of their named fields, excluding art-only and result calls.
4. For incomplete develop coverage prefer the most primary samples per
   fixture, then the most partner samples and observed rows. For the
   complete run prefer the full chain over an independent entry and exclude
   prefix tests. Check the retained counts against the receipt for each
   fixture. Join the two results by path, row and character. Require every
   prior expected tuple and report missing keys separately.

For a repeatable field count, copy [MovementSampleAudit](../../../tools/traces/MovementSampleAudit.java)
beside `FrameComparison.java` in a disposable checkout. Create one
`new MovementSampleAudit("")` for the lead and one with the corresponding
prefix, such as `"tails_"` or `"sidekick_"`, for the partner. Keep one
pair per invocation and recording. Call `observe(result)` at the points
above. Print `result()` for each actor at the end of the recording.
The probe counts a complete row once, exposes additional full calls and
records the first unequal field even when severity is `MATCH`. Read
the actual prefix from the map. Zero partner checks cannot establish
absence. Save the raw comparisons separately to check coverage, contact,
target changes or agreement with separate native captures.

I checked the counter separately against 36 deliberately different
comparisons across the three prefixes, including nonzero deltas and
observed mismatches with matching display values. I also tested split
fields on two calls, partial results, duplicate calls, negative bootstrap
rows and an unrelated actor prefix. None inflated the complete count.

For the comparator challenge, use `seg1_ehz1` row 0 of the S2 complete
emerald run and `ssz` row 16 of the S3K emerald team run. Call
`TraceBinder.compareFrame` with default tolerances, a pristine pair
and diagnostics containing both fractions. Change one argument on the
observed side for each repeat. Check the named field's severity directly.
For the standalone fraction experiment, use the same call to
`formattedWithCameraAnimationSubpixelAndRings` as the live comparator in
`AbstractTraceReplayTest.replayGeneralTrace` and pass `engineDiag.xSub()`
and `engineDiag.ySub()` before the ring count. Use `-Ptrace-torture`,
`-Dtrace.torture.filter=^s1/` and the following selection.

```text
TestTraceFleetTorture TestS1Ghz1TraceReplay TestS1Mz1TraceReplay
TestS2Ehz1TraceReplay TestS2*LevelSelectTraceReplay TestKis2Ehz1TraceReplay
```

For S2 and KiS2 run the 17 special stages with `--suite segment`.
Expose read-only unsigned views of `ssXSub` and `ssYSub` on
`Sonic2SpecialStagePlayer`, carry them through the manager's comparison
snapshot and read each present actor in [the gameplay comparison](../../../src/test/java/com/openggf/tests/trace/s2/AbstractS2SpecialStageTraceReplayTest.java#L353-L358).
Use the existing `SpecialStageExpectedState.from` result after the
`run_objects_end` selection, including rows without that event. Compare
both fractions on the same call. Key by movie offset, row and actor,
reject absent live fields and duplicates and count nonzero controls.
Use the same test-only catalogue reapplication as for the bootstrap
control. The source cartridge remains the only game input.

For the normal Sonic continuity check use the existing S3K `_movies` BK2.
Select the 15 `metadata.json` files with its `source_bk2`, order by
`segment_index` and check `offset + trace_frame_count + 1` against the
next offset. In a disposable directory use the first 14 recording
directories, preserving the files unchanged. Build a temporary V5 manifest
with the first metadata file's game, source, ROM checksum and recorder
fields. Give it a fresh run ID. Each segment has its original directory,
profile, BK2 offset, count, zone and act with `kind=level`. Leave
`transitions` and `dynamic_art_gap_transitions` empty. This exercises
continuity without claiming to have recorded the missing edge journals.

Use a test subclass of `AbstractRunChainTest` with `@RequiresRom(SONIC_3K)`,
resolve the source in `s3k/_movies`, and call `assertChainReplay` on that
directory. Start with the existing driver. For the publication control,
after a successful production step and before `afterProductionStep.run()`,
check `isGamePaused()` and call `PhysicalMovieRowDrive.advanceIfPending`
with the cursor saved before the step. Log the cursor, both Start edges
and the level counter. Preserve every guard and all controller bits.
For the input-order control also save the previous ordinary Start edge
in `LevelIterationAdmissionController.holdsPause`. With no campaign input,
pass that previous value to `GameLoopCampaignPause.holds` and retain the
current value for the next call. Do this for every such poll. Keep the
result separate from the installed sweep.

For the starts inside the movie, use
[`assertChainReplayFromSegment`](../../../src/test/java/com/openggf/tests/trace/runs/AbstractRunChainTest.java#L1106-L1122)
with start index 0 through 13, each in a fresh process. The pause
controls are needed at indices 0 and 1. Repeat index 2 both ways.
Compare the decompressed observer bytes for each overlapping segment
and report the first unequal movement field by player. For the object
check repeat indices 1, 2, 5, 7 and 11 and run the corresponding
standalone recordings with `TestTraceFleetTorture`. These five runs
reproduced all 13 overlapping movement streams before and after the
additional observations. On `e3fa9246e4` I compiled once with
`-Ptrace-replay test-compile` and used separate queued `surefire:test`
invocations with fresh reports. Compare test identities, outcomes and
first errors, then the raw observations by recording, comparison path
and player. I checked 270,039 ring slot observations, 58,506 lines
for ring count changes or disagreements and 785 clock records as
multisets. These are overlapping probes, not new movement samples.

At the same sample point log the object manager's interrupt counter
modulo 65,536, both phase offsets, level counter, ring count, results
state, child count, time and ring bonus. For 130 observations from each
loss to zero, also collect each `LostRingObjectInstance` slot, X, Y,
velocity, phase and collection flag. Match position to the same row
and slot with `object_code=0x0001A64A` in `aux_state.jsonl.gz`. Check
the first unequal position against both engine runs. For each join,
count repeated values in the final `vblank_counter` sequence and
compare the next recording's first counter with the preceding final one.
Read all stored counters as hexadecimal. Keep these observations outside
the playback inputs.

For the cartridge spill comparison, add an absolute path for the
optional S3K ring file to the [movie probe](../../../tools/bizhawk/README.md#movie-endpoint-diagnostic)
after the motion file. Use the same power-on input. For each recording,
map its local rows to `bk2_frame_offset + row`. Compare the low word,
level counter and rings to the raw CSV. In the order of the table
take 130 inputs from local rows 9,175, 1,541, 23,534, 3,332 and 13,187
respectively. Use starts 1, 2, 2, 2 and 7, each paired with the
independent launch. Require all three observations on that input and
slot. Compare X, Y and both signed speeds. Count the literal input
first, then use the final input with the same uninterrupted level
counter for a second comparison of the same keys. Record vacancies
and extra slots separately. The observer never drives the engine.

For [the 81-loss check](#independent-ring-motion) follow the
[standalone instructions](../../../tools/bizhawk/README.md#compare-the-14-standalone-s3k-gameplay-recordings).
I first tried the live comparator. Its hook saw no samples in these
standalone starts despite 14 passing tests. I discarded that result
for measurement purposes and used the actual binder call. With both
earlier observers the same 14 test identities passed and all shared
recorded values matched before and after I added the two fractions.
I checked the JSON comparison against a separate analysis of the
binary observations. All 75 first differences agreed by input, slot
on each side and all six values on both sides. One synthetic match
returned zero. All 13 controlled differences returned one. All 31
invalid inputs returned two, including incomplete samples, failed
replays, duplicate slots and incorrect recording identities.

On `e3fa9246e4` I ran the two hooks and `SpillSampleAudit` as documented.
The 14 test identities matched. After adding the same header, footer
and pending marker to the earlier binary, the decompressed observations
matched byte for byte. The two offline JSON results matched as well,
including all 75 first differences and all 43 one-sided ends. Both
the decompressed samples and the JSON result reproduced byte for byte
on the `d39dffefeb` control.

A native rerecording found 228,634 normal and 6,555 reverse-gravity ring records on 17,874
inputs. Normal-gravity observations stayed identical. I checked the
two cartridge routines separately. Treat initialisation, collection
and sparkle as different stages from movement.

For a normal-gravity split check that the previous input still matches,
both clock words agree, the faster downward speed is the previous Y
speed plus 24, and the bouncing speed is the negative of that sum
less its arithmetic quarter. Confirm the bounce phase independently
using the interrupt word and 109 minus the slot. For a reverse-gravity
split verify upward movement with
`MoveSprite_TestGravity2` (sonic3k.asm:36128-36143) and the sign of
the distance adjustment in `loc_1A7E8` (sonic3k.asm:35715-35733).

For the ceiling control I used the same layer and coordinates in
the private `checkReverseGravityRingDist` overload. Its body in the
temporary tree was

```java
TerrainCheckResult current = scanCeilingTile(lm, layer, x, y, y, false, false,
        SOLIDITY_TOP, secondaryCollisionPath, null);
return current != null ? current : TerrainCheckResult.noCollision();
```

There was no extra scan after a miss. Compare the signed metric with
`loc_F42C` (sonic3k.asm:19466-19475) and the reverse-gravity mask set in
`RingCheckFloorDist_ReverseGravity` (sonic3k.asm:20447-20460). Repeat
the 14 starts. Compare both actors and all three counters on every
sample, then each moving slot against the native state at step end.
Group the two reverse-gravity losses separately. Intervening loss
456,686 and subsequent loss 460,884 used normal gravity.

For the lava control I used three passes in one temporary build.
Observe the actual `boss.lavaFlow()` only during the synchronous
`spawnLostRings` call on a spilling contact with the Lava Reef boss
surface. Pass it to the owner created in that call and clear it on
return even on error. Keep the player and every ordinary spill
unchanged. For the second and third passes add `flow >> 16` to
`pendingSpillX` and initialise the owner's fixed-point position with
the fractional byte `(flow >>> 8) & 255`. Leave child allocation on
the integer position. Enable the ceiling control only on pass three.
Use the live current from the level. No fixture value, row, slot,
clock or recorded ring count selects the change.

Check the loss and every active moving slot afterwards through
vacancy, with both speeds and both fractions. Keep other losses in
the same recording as controls. Compare the two actor tuples,
interrupt and level counters and ring total on every compared row
between builds. Match first differences by loss, input and both
slot identities, retaining the original records on each side.

After the third pass, log the first failed range check on a Lava
Reef boss platform fragment. Compare its slot, coordinates and clock
with the auxiliary log before deletion. Verify the previous dump is
identical. On a separate pass, if horizontal culling has not already
retired the fragment and the vertical check fails, set `nativeStatus7`
and `pendingDelete`, suppress display and let the existing next update
retire it. Repeat all 14 entries. Compare the full moving-slot maps
at both endpoints, including extra slots, before grouping by motion.
Pair remaining ends and bounces by loss, input and both slots.

For each of the 43 `one_sided_ends` I checked the previous movement,
the vacancy and the other slot until it disappeared. Both sides
advanced one interrupt per input throughout each interval. For each
missing slot, `(interrupt + 109 - slot) & 7` was zero on the first
absent input. The slot that remained had a positive Y speed and a
nonzero remainder until its next check. Both slots were absent then.

For the last-source-row check use starts 1, 4 and 7. Record the input,
mode, level and interrupt counters either side of `stepEngineFrame`,
including steps after the source comparator is exhausted. Log the
movie input, lag flag and service classification on every gap step.
Compare post-step values at the same final six source inputs and the
first input in the next recording. Do not count a gap twice when both
the movie and step hooks see it.

For the S1 contact controls use `TestS1CompleteEmeraldRunChain` and
`TestTraceFleetTorture` with `-Ptrace-torture`. Restrict the latter
to `^s1/sbz2_completerun$` for the trapdoor pair. Repeat with
`^s1/(ghz3|sbz2)_completerun$` for the floor and pushing controls.
For the last run also select `TestS2Ehz1TraceReplay#replayMatchesTrace`.
Keep one output directory per run. In test copies only, override
`getTopLandingHalfWidth` on `Sonic1SpinPlatformObjectInstance` to
return `getOnScreenHalfWidth()`, then independently on
`Sonic1FalseFloorInstance` to return `currentHalfWidth`. Test both
together before adding `player.setPushing(false)` to the successful
wall break and teleporter capture. Compare complete movement streams
by path, actor and row before counting the changed status bits.

To inspect status, record `TraceCharacterState.fromSprite` on the same
comparison call as the two movement vectors. Pair it with the comparison
target and first registered partner. Keep missing actors distinct from a
zero-valued status. Group by path, row and player. Compare bits 0–6 and
routine before exceptions in the binder. Check slot numbers separately
only when both status bytes have bit 3. For gaps, subtract observed keys
from the full per-player set of occupied recording rows. Use each row's
immediate predecessor, including another unobserved row. Treat the first
row on entry or reappearance separately. Keep prefixes, interiors and
tails distinct.

### Exact follow-up selections

For the [Casino Night check](#casino-night-launcher) use a diagnostic
copy with software surfaceless EGL, S2 REV01 and `GameplayCaptureSession`.
Use the 320-wide Sonic-only view. Start the Act 2 drop in the air with
zero speed. Step from zero, passing jump only during the stated interval.
On every change of head displacement to 0, 8, 15, 16, 20, 24, 28 or 32,
render the same state six times. Hide both draws for that object, draw
only the head, only the coil, both normally, both reversed, then both
normally again. Count only pixels where both isolated draws differ
from the hidden pass and from each other. Repeat the input run without
rendering. Compare the complete signed movement stream. In Act 1 clear
other objects and place the three variants at (482, 594), camera (240,
504). Drive the same values of load, ending the diagonals at 28. Call
the object's own position update before sampling. These temporary
checks are distinct from a permanent regression test.

For focused runs pass the names as one comma-separated `-Dtest=...`
argument. The three Boss Rush refreshes used the same selector on each
revision with `-Pfull-suite -DmodApi.destinationBranch=develop`.

```text
TestBossRush* TestRunwayTiming TestBundledMod* TestModApiSignatureSurface
TestOfficialModsSupportedSurface TestSampleModsPackage TestPurposeStarters
TestRacingDeploymentSmokeTool TestVerifierWorker
TestMultiplayerRaceCoordinator TestS3kAiz1SkipHeadless
TestSonic3kLevelLoading TestSonic3kBootstrapResolver TestSonic3kDecodingUtils
```

On `99786869cf` the focused `-Pfull-suite` command selected
`TestPreparedLevelPaletteDeferral`, `TestSonic3kLevelLoading`,
`TestS3kAiz1SkipHeadless`, `TestSonic3kBootstrapResolver`,
`TestSonic3kDecodingUtils`, `TestCdDonatedDataSelect`,
`TestSonic3kSszNegativeCameraWrap`, `TestRunwayApproachLeadIn`,
`TestBossRushIsland` and `TestRomManagerLocationResolution`.
For #786 I also ran a separate `-Pfull-suite -Dtest=…` selection with
`TestSonic2SoundRequestPipeline`, `TestRetailMenuCheats`,
`TestAudioManagerRewindSuppression`, `TestAudioPresentationProducerRewind`,
`TestSonic2CompetitionRingExtraLifeMusic` and `TestAudioTimelineNativePause`.
On `d39dffefeb` I repeated both selections and ran the same command
with `-Dtest=TestKnucklesRespawnStrategy,TestKnucklesGlidePreludeContract,TestPlayableSpriteAnimation,TestKnucklesGlideCollisionContract`.

For the worker control, compile a probe in `com.openggf.graphics` on
the same test classpath. Use a fresh headless `GraphicsManager` and
three `Palette` objects with red values 32, 64 and 96 at index 2.
Cache the first at row 2. On a single executor thread call
`PreparedLevelGraphics.Reservation.prepare`. Inside it cache the
second with `cachePaletteTexture` and sample the worker value. Call
`PaletteUploadPresentation.cacheLevelPalette` for the third on that
thread. Join the future without adopting the result. Sample
`paletteTextures().cachedPaletteLine(2).red(2)` on the main thread
before and after `discard()`. Keep this CPU-side control separate
from the texture readback tests.

For the four-PR experiment, in the stated order apply each binary
diff from its merge base with `34b3e0ade3` to its head, restricted to
`src` and `bossrush`. Use `git apply --3way --index` in a disposable
checkout. Check `git write-tree`. Run `-Pfull-suite` and `-Pguards` with
the develop API policy. For the one-fork control set
`-Dsurefire.forkCount=1 -Dsurefire.reuseForks=true` and select
`TestRomManagerLocationResolution,TestCdDonatedDataSelect,TestKnucklesGlidePreludeContract,TestPreparedLevelPaletteDeferral,TestSonic3kSszNegativeCameraWrap,TestRunwayApproachLeadIn`.
Run the ordinary trace profile and the coverage command separately.
To restore all documents, use `git merge-tree --write-tree` on
`99786869cf` and `7ed45fd5a7`. Compare the two trees, apply only
the four document differences and require an identical complete tree
before running the guards again.

On that complete tree use `-Pfull-suite` with
`-Dtest=TestPreparedLevelPaletteDeferral,TestStageplayObjectPriorityRendering,TestKnucklesGlidePreludeContract,TestHeadlessBackendPropertyIsolation,TestHeadlessGameBootAudioIdentity`.
Run once with the default driver and again with `LIBGL_ALWAYS_SOFTWARE=true`.
Use surfaceless EGL with no display variables both times. On the same
test classpath I opened `PresentationOffscreenTestContext.openConfigured`
with `CORE_41`, then recorded the GL vendor, renderer and version for
each configuration. The two context probes used Mesa 26.3.1.

For the earlier post-merge three-PR experiment restrict the three-way patches
to `src/main`, `src/test` and `bossrush`. In `-Pfull-suite` first select
`TestCdDonatedDataSelect,TestRomManagerLocationResolution` with one fork.
Then use the following overlapping selection, followed separately by
the `-Ptrace-torture` block with two forks.

```text
TestBossRush* TestRunway* TestPreparedLevel* TestSonic3kSszRunwayEvents
TestS3kAiz1SkipHeadless TestSonic3kLevelLoading TestSonic3kBootstrapResolver
TestSonic3kDecodingUtils TestRomManager* TestRomCatalogue*
TestHostedCartridgeHandoff TestHostedRunwayLifetime TestCdDonatedDataSelect
TestModApiSignatureSurface TestOfficialModsSupportedSurface TestBundledMod*
TestHostedRun* TestHostedGameHandoff*

S2SpecialStageReplayDeterminismTest TestS2SpecialStageRecordedTeamBootstrap
TestS3kSsz1ColdRouteNativeTrace TestS3kKnucklesLbz2BigArmTraceReplay
TestS3k*RunChain TestKis2CompleteEmeraldRunChain TestS3k*ChainRunChain
TestSonicCdRunChain
```

For the extra racing comparison use `-Pfull-suite` with the following
restored selectors. Keep the seven test sources and any test-only support
from the earlier revision separate from the two production trees.

```text
TestRacingScaleTool TestRacingSocketStress
TestAttemptReplayHarnessArena TestAttemptReplayHarnessCheckpoint
TestAttemptReplayHarnessPlannedArena TestTrackProfileArenaExport
TestTimeAttackTrackCatalogRomValidation
```

For the supplementary occupancy sample set `OGGF_SLOT_PROBE=1`,
`OGGF_SLOT_PROBE_FULL=1` and `OGGF_SLOT_PROBE_OUT` to a fresh directory.
Run `#replayMatchesTrace` in `TestS1Ghz1TraceReplay`, `TestS1Mz1TraceReplay`,
`TestS2Ehz1TraceReplay`, `TestKis2Ehz1TraceReplay`, `TestS3kAizTraceReplay`,
`TestS3kCnzTraceReplay`, `TestS3kKnucklesLbz2BigArmTraceReplay` and
`TestS3kMgzTraceReplay` with `-Ptrace-replay`.

For the 284-case metadata rehearsal, run the following on both the
unmodified control and the version-switch tree with the corresponding
branch policy. Use `verify -Puniversal-jar -DskipTests` and
`package -Puniversal-jar,all-builtin-mods -DskipTests` via the queue
with `-Dmse=off -Dopenggf.multiplayer.channel=master` for the portable
packages. Test versioned candidate metadata before extracting the kit.

```text
TestBundledModPackager TestDevelopmentModSource TestDiagnosticReports
TestEffectiveCatalogBuilder TestExternalContentPolicy
TestGameplayCaptureDataSelectLaunch TestJarPackager
TestMasterTitleSecondaryActions TestModApiHookPolicy TestModApiPinPolicy
TestModApiReleasePolicy TestModApiRuntimePolicy TestModApiSignatureSurface
TestModCompatibilityReporter TestModCompatibilityRuntime TestModJarValidator
TestModManagerScreen TestModManifestParser TestModTestKit
TestOfficialModsSupportedSurface TestPurposeStarters TestSampleModsPackage
TestSemanticVersionAndRange
```

On `d39dffefeb` repeat the whole `-Pfull-suite` and `-Pguards` profiles
with `-DmodApi.destinationBranch=master` in a temporary copy after
the metadata and Boss Rush changes. Compare the testcase names and
results with unmodified develop. Independently run
`python3 -m unittest tools.testing.test_release_snapshot_policy` and the
`tools/modding` Python tests. Use `verify` for both portable editions.
Build standard last before extracting the standard kit.

For the positive control use the nine test classes in the version
switch list. Move the positive range from `>=0.7.0 <0.8.0` to
`>=0.8.0 <0.9.0`, including the old anchors that build malformed
or incompatible inputs by substitution. In `TestEffectiveCatalogBuilder`
move the exact current version to `0.8.0`, future to
`>=0.9.0 <0.10.0` and add the former candidate to the rejected
set. Preserve the retained baseline example. In `TestModJarValidator`
require both valid manifest ranges to survive structural validation.
Repeat both full profiles against the unchanged control. Count current
guide references with `git grep -oF OpenGGF-0.8.prerelease HEAD -- README.md docs/guide docs/modding examples`.
Change only the two guide filenames. Select the nine classes plus
`TestModManagerScreenCodeMods` under `-Pfull-suite` and compare names
and multiplicity with the originals, including all failures and errors.

Export the kit twice with `python3 tools/modding/build_creator_kit.py --out FILE`
on the same clean source with identical build outputs. Compare the ZIPs
and check every listed digest. For the edition control save each universal
JAR before building the other edition. Compare `engine.jar` in the
corresponding kit to `normalize_jar` of that saved JAR.
From the extracted kit run `python3 tools/build_project.py PROJECT --test --testkit TESTKIT`
for every example with the verified `--s1`, `--s2`, `--s3k` and `--scd` paths.

For Chaos Mode I used the exported project's compiled code, SDK,
testkit and test classes. Compile a separate copy of
`ChaosControllerChecks` and put it first on the classpath. Exercise
`fiveActiveEffectsKeepTheChaosPanelClear` with saved settings
`(1,4,5,catalogue.defaults(),true,seed)`. Test seeds 1 through 64
at each width separately for up to 900 presentations. Keep the
announcer suppressed as in the test. Count all painted pixels
overlapping the player rectangle at the first failed height check.
Repeat with only `chat` cleared in the [snapshot helper](../../../examples/sonic3k-chaos-mode/src/test/java/chaos/ChaosControllerChecks.java#L436-L438).
Compare failures, first coordinates and step numbers across JVMs.

Exercise `ggfmod init` once per starter, package, edit the description,
package again and require `ggfmod validate JAR --format json --warnings error`.
Inspect the second JAR to exclude stale success. The [signature diagnostic](../../../tools/modding/ModApiConsumptionAudit.java)
includes its own JDK commands. Generate a typed call for each accessible
rejection and compare ordinary compilation to `-Xplugin:OpenGGFSupported`.

In `api-docs.jar` map the raw binary name on each `TYPE` line to
a page. Strip the generic suffix, turn package dots into slashes and
nested class dollars into dots. Resolve each `href` relative to its
page. Check both indexes for missing and duplicate targets, including
the link back from each type. Count `div class="doc"` before the first
members heading and within each `section` separately. Check also for
literal inline tags in the rendered text. Count sections as exported.
They are not the same population as the strict consumption audit.

### Recovered test selections

Use isolated trees for `4dc3f63510`, `0a3cd48887`, `34b3e0ade3` and
`d39dffefeb`. Resolve classes by basename and declared package. For each missing file and missing test
dependency use `git show 4dc3f63510:path` and retain the same path. Leave
existing production, helpers and test files in place. Some classes use
packages different from their directory. For instance
`TestFbzAct1RouteHeadless` lives under `com/openggf/tests` but declares
`com.openggf.game.sonic3k.objects`. Use the JDK 25 queue and verify that
the same original identities really executed. Compare with 0.7 only for
the common controls identified above.

For the latest combined selection I restored 157 historical sources,
including test dependencies, and used three additional copies for
width and movement observations. Include `TestFbzSqueezeOrdinaryRoll`
even if its own tests are not selected. `TestFbzAct1RouteHeadless`
uses its `assertSnapshotsEqual` helper. My first reconstruction
omitted it and failed test compilation. No cases ran in that attempt.

The first block is the pilot. The second is the 28-class sample. The
third is the additional AIZ and HCZ selection, also exercised with
`-Pexhaustive-audit` for the entry matrices. Pass `-Dopenggf.aiz1.routes=true`
for the ordinary `TestS3kAiz1CompatibilityRoutes` selection. Without it
JUnit records one skip instead of executing six cases.

```text
TestS3kAiz1ReloadRewind TestS3kAiz1RoutePilot TestS3kAiz1RouteRewind
TestS3kHcz1ReloadRewind TestS3kHcz1RoutePilot TestS3kHcz1RouteRewind

TestSozEndBossInputRoute TestS3kMhzAct2AuthoredRoute TestS3kMhzAuthoredRoute
TestS3kMhzTailsAuthoredRoute TestS3kMhzTeamAuthoredRoute
TestS3kMhzWideAuthoredRoute TestDezIncomingFinalRouteCapture
TestS3kSaveRouteRoundtrip TestLobbyAreaRunHeadless
TestAttemptReplayHarnessCheckpoint TestS3kCnz1MinibossCompletionEdge
TestS3kFreshLevelRngState TestS3kCompleteRunAudioFixture
TestS3kIcz1PhysicalLowerPlatformReplay TestDezCheckpointRoutes
TestLrzSszCheckpointRoutes TestS3kDezColdRoutes TestStageplayObjectCastRom
TestSetupGuideLibrary TestFastFmCoreTolerance TestCdStageLoaderAllPayloads
TestS3kEndingLifecycleCapture TestGolfScenePresentation
TestThreeIslandsExample TestThreeIslandsScene
TestThreeIslandsFontPresentation TestPrivateLobbyScreenRendering
TestSozHyudoroTitleLifecycle

TestS3kAiz1EntryMatrix TestS3kAiz1CompatibilityRoutes TestS3kHcz1EntryMatrix
TestS3kHcz1CompatibilityRoutes TestS3kAiz1FireTransitionPreparedReload
```

The following selects the 70 additional lifecycle classes from deleted
test files. The five FBZ classes use `-Pfbz-routes` separately.

```bash
git diff --no-renames --name-only --diff-filter=D 4dc3f63510 0a3cd48887 -- src/test/java |
  sed -E 's,.*/,,;s/\.java$//' |
  grep -E \
    -e '^TestCd(BossResultsMusic|CheckpointSaveData|DurableSaves|Ending.*)$' \
    -e '^TestCd(GameFlowNative|InitialSaveAssets|RetailRouteReplay|RouteTape)$' \
    -e '^TestCd(SaveManagerScreen|TimeWarpSaveData)$' \
    -e '^Test(CheckpointStarpostGraphRewind|ContinueScreenRoundTrip)$' \
    -e '^Test(FreshLevelBoundaryAfterSetup|GameLoopDeferredSetupRewind)$' \
    -e '^TestKis2(EndingContinue|ResultsMessageHandoff)$' \
    -e '^TestS1(EndingSonicGraphRewind|SpecialStageResultsClock)$' \
    -e '^Test(SettingsFrameRendering|SetupGuideRendering)$' \
    -e '^TestSonic3k(ContinueScreen|GameOver).*' \
    -e '^TestSonic[12](ContinueScreen|Credits|Ending|GameOver|Results).*' \
    -e '^TestSonic[12]SpecialStage(Continue|Results|SuperResults).*' \
    -e '^TestSonic[12](CompetitionGame|NativeEndingEntry|NativeMailboxMusicRoutes).*' |
  sort
```

```text
TestFbzAct1ColdRoute TestFbzCompatibilityMatrix
TestFbzMainCharacterCompletion TestFbzKnucklesColdRouteCapture
TestFbzTailsColdRouteCapture
```

For the menu comparison feed `WidescreenAspect.values()` through
`Hcz1Route.withConfiguration` and apply each aspect in
`TestFbzAct1ColdRoute` with `LaunchProfileApplier`. Apply the
`SONIC_3K` profile with `false, "off", false, aspect.name(), "sonic", "tails"`
then call `configuration.resolveDisplayAspect()` before fixture setup. In `TestFbzCompatibilityMatrix` give
`widthCases` the pairs of aspect and pixel width. The additional
widths exclude 320, already exercised by the team selection. Log the
actual mask, `NativeViewportFraming.nativeX`, camera Y, both ten-field
tuples, health, rings, support, pushing, water and the latched object
type after each approach step. Capture the last step even if the route
throws. Compare from the first input and retain the shorter prefix.
The latched type alone does not establish support.

For team play, recover `TestS3kHeroesShieldOwnerBankAdmissionRom`,
`TestHeroesModeSonic2`, `TestHeroesModeSwitch`, `TestHeroesModeTeamSuper`,
`ExampleMutatorsPackage` and `TestGameplayCaptureInterpolation` from
`4dc3f63510`. Select the five test classes under `-Pfull-suite`.
The 28 team cases and seven capture interpolation cases passed on both
revisions. Recover `TestHeroesModeSwitchFuzz` from the same commit and run
`-Pexhaustive-audit -Dtest=TestHeroesModeSwitchFuzz -Dopenggf.heroes.fuzz.seeds=12`.
Keep the extra DEZ diagnostic on develop separate from those totals.

For #233 I recovered `TestS3kHczCgzFanGraphRewind` from `4dc3f63510`.
Run the original and `TestHostObjectKeys`. In a diagnostic copy open
the packaged Boss Rush JAR in `ModTestKit.openTrusted`. Install its
rewind resolver and a `ModDecoratedObjectRegistry` over the real S3K
registry with a `ModFaultBoundary`. Test both the normal placed spawn
and an empty placement list with `createDynamicObject` calling the
registry on that spawn after reset. Run each setup and initial update
inside and outside `boundary.run("boss-rush", ...)`. Compare the slot
and dynamic populations separately, including spawn, saved and class
owners. Resolve every dynamic class with its saved owner, diverge the
graph and perform the original destructive restore and next bubble
update. The combined selection ran 13 checks without failures or skips.

For the isolated Sonic 2 request check, compile the historical
`TestSonic2SoundRequestPipeline` beside each revision's
`Sonic2SoundRequestPipeline`, `Sonic2SmpsConstants` and `Sonic2Sfx`
with `javac -proc:none`. Use JUnit Platform Console Standalone 1.10.3
and select the fully qualified test class. On the revisions including
#786 pass 0 to the three calls to `onMusicPlaybackInitialized` and
supply 0 for `savedOneUpVoiceTablePointer` in the two snapshots.
The original test expects a cleared voice pointer. Missing the
`Sonic2Sfx` source prevents compilation even with the call sites fixed.

Select audio owners with `git grep -l 'Tag("audio-reference")' 4dc3f63510 -- src/test/java`
and add `TestCompleteRunAudioComparator` for stress. For `-Paudio-reference`,
`-Paudio-stress` and `-Paudio-local-wave` pass the verified external
fixture directory as `-Dopenggf.audio.fixtures`. Keep raw movies, game
data, diagnostic outputs and recovered tests out of the release tree.
