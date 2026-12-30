# Briefing a trace round

Use the current measurement table before reporting a number. Retrieve a
failure pattern by its observed condition, not by reading this file end to
end.

Companion to [trace-replay-bug-fixing](../../.agents/skills/trace-replay-bug-fixing).
That skill is the procedure. This page is how to hand the work over, and the
measurement hazards that produce plausible output.

The worked examples and the full text of rules 1–135 are the pre-rotation file
at `origin/develop` commit `bf78856ef800dfa45594d8e349a532942614fba7`:

```
git show bf78856ef800dfa45594d8e349a532942614fba7:docs/agent-workflow/briefing-trace-rounds.md
```

## Index

Read the current table, then open only the matching condition. Historical
counts and commands do not replace the current owning contracts.

### Measurement hazards — all produce plausible output

Read this current table before reporting a measurement. Use the
[four-step replay route](../guide/contributing/testing.md#diagnose-one-trace-replay)
for a concrete invocation, then open only the matching conditions below.

| Before measuring or reporting | Current rule | Details when needed |
| --- | --- | --- |
| Select the test and inputs | Use Java 25 and the queued command. Confirm the concrete class, owning profile, fixture/movie and verified ROM. An explicit `-Dtest` changes filename selection; tags still filter. The command alone never proves execution or matrix coverage. | [Selection](#selection-and-executed-coverage) |
| Own a stable execution | Keep sources and runtime inputs unchanged until the admitted job ends. Give each worktree its own output tree. Respect queue/build ownership and concurrency limits; never delete locks or stop another owner's process to gain admission. | [Ownership](#freshness-ownership-and-isolation) |
| Check which recordings ran | An installed tree and a recapture can have the same movies, relative paths and frame counts. Pass the same absolute directory to `-Dopenggf.trace.fixtureRoot` and the summary's `--traces-root`. Check the Maven result as well as the coverage total. | [Candidate replay](../guide/contributing/trace-v5-publication.md#candidate-root-java-replay) |
| Establish fresh completion | Use unused Surefire and trace directories. Check this class's fresh results, errors, skips and process completion, then its prescribed replay gate. An incomplete prefix is not complete; absent gate means UNKNOWN. Saved triage, a file name or owner hash does not establish freshness. | [Freshness](#freshness-ownership-and-isolation) |
| Locate slow pictures | Compare measured frame work with consecutive starts and with device presentations separately. A return to the title screen can launch a demo in another level. A long GL call may include time waiting for CPU or a buffer. Check game mode, repeat state and thread time before attributing the delay. | [Frame timing](../guide/contributing/testing.md#reproducing-a-slow-frame) |
| Attribute against matched controls | Pin source SHAs and match commands, inputs, environment, run order and relevant owner/catalogue state. Compare full test identities, assertions and skips at matched coverage. New/worsened failures block delivery; keep unresolved attribution and missing coverage explicit. | [Attribution](#matched-baselines-and-failure-attribution) |
| Name the metric and its scope | Grouped spans/counts are not raw row/field errors; start values do not describe every span row. Inspect all relevant fields at the actual first compared key. Headline order is presentation, not causality. Preserve selected scope, global totals and unmatched suffix/aux coverage. | [Report meaning](#report-groups-scope-and-evidence-parsing) |
| Name clocks and sample points | Separate CSV `TraceFrame.frame()`, row ordinal, movie input, completed-frame provenance and ROM counters. Align an independently observed event/boundary before converting or subtracting them; do not apply a universal row-offset formula. | [Sampling](#clocks-sampling-and-timing-boundaries) |
| Qualify the observer | Prove the instrument compiled, ran in the intended harness and can disagree on a known control. Compare actual measured values and coverage, not a proxy or empty output. Reproduce the disputed unobserved outcome before attributing an observer-assisted result. | [Controls](#probes-surveys-and-controls) |
| Preserve authority and ROM behavior | Observations grant no new input authority. Use only the named once-at-entry carried-state import and exact hardware-timing contract at their declared boundaries; retain production submission, matching kind/ordinal/stable fingerprint/service boundary and genuine resumability restrictions. Never hydrate mid-run, fit frame/route constants, simulate forbidden hardware protocols or infer implemented coverage from contract scope. | [Authority](#rom-causality-and-input-authority) |
| Bound the claim and handoff | Report command, tested SHA, completed selection, failures/skips, gate, compared fields/rows and limits. A standalone segment, partial pass, video or matching picture establishes only its observed contract, not run-chain/route parity. Hand off the measured symptom; a hypothesis remains a hypothesis. | [Handoff](#briefing-and-handoff) |

### Find the matching failure pattern

| Observable condition | Start here; follow only the matching note or rule |
| --- | --- |
| Requested test is absent/zero or selection is wider | [Filename and tag gates](#selection-and-executed-coverage) |
| Output may be old, inputs moved, or ownership/setup is disputed | [Freshness and ownership](#freshness-ownership-and-isolation) |
| A changed failure, count or depth is being attributed | [Matched controls](#matched-baselines-and-failure-attribution) |
| Headline field/count or saved scope is misleading | [Groups, fields and scope](#report-groups-scope-and-evidence-parsing) |
| Suspected frame offset, callback phase or load/return mismatch | [Clocks and sampling](#clocks-sampling-and-timing-boundaries) |
| New probe, comparator, null result or survey | [Instrument controls](#probes-surveys-and-controls) |
| Implementing a causal fix, entry import or timing change | [ROM and input authority](#rom-causality-and-input-authority) |
| Slot/object identity, intra-frame dispatch or restore | [Object lifecycle](#object-slots-dispatch-and-lifecycle) |
| Pixels, audio, native debugger, memory/CPU or desktop | [Capture and native tools](#capture-native-and-performance-tools) |
| Delegating or reporting a frontier | [Briefing and handoff](#briefing-and-handoff) |

The current table and finder end here. The catalogue is conditional reference,
not additional linear reading before every number. Applicable detailed
obligations still apply; this boundary grants no test, cleanup or input authority.

## Failure-pattern catalogue

Open the matching section. The [briefing and evidence rules](#briefing-and-framing)
and the [numbered index](#numbered-measurement-hazard-index) are the rule
statements. Sections below add the procedure the one-line rule does not carry.
Rule numbers search the pre-rotation file.

[AGENTS](../../AGENTS.md), the [testing guide](../../tools/testing/README.md),
the [carried-state design](../architecture/designs/2026-11-03-segment-carried-run-state.md)
and the [hardware-timing contract](../architecture/designs/2026-07-27-cross-game-hardware-timing-trace-contract.md)
govern over historical commands and row formulas.

### Selection and executed coverage

Java 25, through `python3 tools/testing/maven_queue.py`. Confirm the class,
profile, fixture or movie, and verified ROM. `-Dtest` changes filename
selection and does not prove matrix coverage (rules 64, 98, 111). Includes
bound a sweep (rule 15). A guard that never reads the files at risk passes
(rule 8). CLI `-D` values, including `-Dmse=off`, reach the fork only when the
queued command forwards them (rules 25, 35, 122). Pass
`-Dopenggf.headless.gl=surfaceless-egl` into the test JVM; `MAVEN_OPTS` alone
does not (rule 25a).

#### Surefire validation prerequisites

`surefire:test` skips Maven `validate`. Create both fork temp directories and
the report directory the category runner creates. The shared parent is not
enough under `-Ptest-concurrent`. Keep the broken invocation as invalid setup,
repair it, and rerun the same selection before comparing outcomes.

#### ArchUnit selector identities

A selector naming two `TestArchUnitRules` members can run every field rule
plus the selected method. Count physical XML identities. Jupiter and the field
engine can report different class names for one suite.

### Freshness, ownership and isolation

Do not change sources or inputs until the admitted job ends. Each worktree
owns its `target/` tree. Do not delete queue locks or stop another owner's
process. Resetting the tree leaves `target/` in place (rule 73). A failed run
leaves the previous output (rule 103). Two Maven runs in one worktree clobber
`target/test-classes` (rule 34). The branch is the artifact; the worktree is
scratch (rule 36). Create round worktrees copy-on-write (rule 39). Pin controls
by commit; `origin/develop` moves (rules 16, 97).

`target/trace-reports/<runId>_seg<N>_report.json` is keyed only on run id and
segment index. With `forkCount` above 1, two classes overwrite each other's
reports. Quote those files only from single-class runs. The default suite
carries a standing red set and order-dependent churn of about three classes
between two runs of the same tree.

#### ROM catalogue inputs

Some catalogue readers scan filenames and `roms.directory`, defaulting to the
working directory, in addition to the six ROM properties. Match catalogue and
working directory before attributing a UI or creator difference. Never create
or move ROM links to force a result.

For a lock-on special stage, verify the catalogue after the last
`configureRomFixture` call. It resets the directory even when
`kis2.rom.path` is valid. A checkout containing the cartridge in its
working directory can hide the missing binding. Exercise the recorded
team and the resolved stage provider in a checkout without those files.

#### Sources during compilation

An edit during compilation can be written back as the old class, after which
Maven reports the tree up to date. Keep sources stable until the job exits.
`cp -p` restores files older than the classes just compiled, and Maven skips
them. Touch restored files, or clean, before the next build. A newer class
timestamp does not prove it contains the current source.

#### Fixtures are live inputs

BK2 files and scripts are live inputs. A fixture merge during a run makes that
invocation incomplete even when the compiled engine did not change. Compare
the input delta before reusing the evidence.

### Matched baselines and failure attribution

Pin SHAs. Match command, inputs, environment and run order. Compare full
identities, assertions and skips. Diff the whole failure message, not the
class name or a shared prefix (rules 24, 42, 50). Prove the arm was not
truncated (rule 41) and that both arms reached the same depth (rules 44, 55)
before comparing counts. New or worse failures block. A mass-error run is an
environment artefact until proven otherwise (rule 30). Only a same-tree revert
separates the change from the checkout (rule 21).

### Report groups, scope and evidence parsing

A headline field, a grouped count, or a saved scope can name the wrong fact.
Read the rows the comparator actually compared. Preserve unmatched suffix and
auxiliary coverage in the report.

#### Grouped counts and raw observations

`DivergenceReport` counts groups and keeps each group's starting values. A
later change inside the span is invisible in that summary. Live comparator
counts accumulate field mismatches. For an exact added-error gate, compare
complete `FrameComparison` fields at the compared rows.

#### Exact movement and contact

For an ordinary physics claim, require both centres, both fractions, X
and Y speed, ground speed, angle, air and roll on the same compared row
for each present player. A report's field list can combine different
calls. An eight-field call can pass even if it never checked either
fraction. Count complete samples separately, keep the first different
input and verify that earlier targets, including zeroes, are still
checked. Move one observed value by one unit in a control and require
that field to fail.

Check actor presence separately from the stored motion words. In S1 a
giant ring can clear the player ID while old motion remains in the slot.
Equal centres and velocities can also hide a different supporting object
or a missed push. Check status, routine and contact against the live owner.
When one gameplay step spans several inputs, identify the step that
produced the compared state. Report physical input alignment separately.
See the [worked checks](../architecture/audits/2026-12-15-develop-release-readiness.md#does-gameplay-match-the-rom-one-for-one).

#### One recording can appear in several reports

A chain, a prefix and a standalone test can all visit the same recording.
The same zone and act can also occur at several positions in one movie.
Use the installed path and sweep ID to group attempts. Keep the longest
comparison count per recording and retain every failure. A consumed movie
row might have no gameplay comparison. In particular, an art check inside
a special stage leaves its physics untested. Use the
[fleet check](../guide/contributing/trace-replay.md#verifying-the-installed-fleet)
to find those cases and keep the chain's Maven result alongside the totals.

#### Observer-assisted reproduction

Reproduce the disputed unobserved outcome before assigning its cause. Two
observed sources prove equality only for those runs. The field comparator does
not turn a grouped summary into a universal parity proof.

#### Prefix comparison gates

`ReplayPrefixReached` can pass while the first returned row logs strict
animation errors, because it stops before source-closure reporting. Read the
logged comparison and the completed segment reports.

### Intentional prefix return can omit the unfinished comparator report

`AbstractRunChainTest` aborts timing and clears the active comparator without
writing the unfinished segment. Read the comparator after the final playable
and dynamic-art comparisons and before the abort. A short mismatch ring is not
the full error list. Record the compared cursor separately from the reference
frame count.

### Clocks, sampling and timing boundaries

Do not subtract these with a universal offset: CSV `TraceFrame.frame()`, row
ordinal, movie input row, completed-frame provenance, and the ROM counter the
probe actually read.

Sample where the comparator samples (rule 54). Anchor on a landmark, not on
row arithmetic (rule 62). A sign-flipping pixel is phase (rule 53). Measure
the quantity; do not reconstruct it (rule 47). A single-point clock conversion
is not a measurement (rule 101). BizHawk reports the PC after the storing
instruction (rule 33). A `loc_` label is a ROM address, not a source line
(rule 56).

The formula `bk2_frame_offset + row + 1` (rule 32) holds only at the recorder
boundary where it was measured. It does not override the hardware-timing
contract. In the old interstitial file, `bk2_frame` is completed-frame
provenance. Dedicated initialization `raw_frame` is zero-based: completed
advance N belongs to input N−1 (rule 122a). One physical frame can contain
more than one clock service (rule 122b). Do not price movie rows as interrupts
or use a diagnostic counter delta as timing input.

#### Callback sampling boundaries

`productionOutputRowObserver` runs from `stateMovieLogicalRow()` before
`loop.step()`. A pre-step print labelled N observes completed input N−1. Use
`afterProductionStep`, or translate the label. Do not fit a one-frame
correction. A probe log without a frame delimiter fits two readings (rule
121). Print the driver row index per frame.

### Probes, surveys and controls

Prove the instrument compiled, ran in the intended harness, and can disagree
on a known control (rules 45, 46, 49, 71, 81, 123, 125, 127). Break a new
comparison on purpose before trusting green. A probe that cannot disagree is
not evidence (rule 78).

### ROM causality and input authority

Name the fitted-constant trap (rule 3). The fix is the ROM operation at a
cited line, not the observed delta. A comment about which hook runs first is
the tell (rule 40). Do not undo a landed fix unless it is itself a fitted
constant or a compensation stack (rule 17). Read both arms of a `FixBugs`
conditional (rule 95). Model shipped `fixBugs = 0`.

The only carried-state import is the named once-at-entry import. Hardware-timing
input stays inside its contract and supplies no gameplay values. Never hydrate
mid-run, and do not infer implemented coverage from the contract's scope.

Red with an unlocated owner: hold. Red with a traced chain from a cited fix
can be documented and landed. "The green was thin" is not that chain. Put a
knowingly red marker in the class javadoc, not in an inverted assertion.

### Object slots, dispatch and lifecycle

Execution order is observable (rule 48). An in-place routine change is not a
spawn (rule 68). `stand_on_obj` is a slot index (rule 128). Installing a
routine costs the rest of that dispatch (rule 107). The symptom frame and the
intra-frame slot are different (rule 108).

#### Live object references after restore

Reacquire objects from the object manager after a whole-world restore. A local
reference can still point at the retired instance while the replayed pixels
match.

### Capture, native and performance tools

Native observations are diagnostic. They are not engine implementation authority.

#### Window and audio observations

Use Xlib's `KeyRelease` class. A `KeyPress(type=KeyRelease)` still serialized
type 2 in the Three Openings UI probe, leaving keys held. Check type 3, the
owned window's PID, visibility and dimensions, and the captured frames.

Measure variation in each audio channel separately. Constant samples of +400
on the left and -400 on the right give pooled RMS 400 with no audible change.
After fades and menu cues, compare the selected worker's PCM with the host
mix and the loopback recording.

#### RGB pixel evidence

A luminance conversion can drop a channel-only difference: `(0, 0, 1)` has
luminance zero. Do not call that path exact pixel evidence.

#### Retained engine clocks

When a fixture reset replaces the engine root, a custom gameplay context can
still own the previous root's object clock. Rebind the owning engine context,
check that the native object clock is bound and compare the complete registry
over two restores. The Post Two Ambush tests exposed this mismatch.

#### Graphics-backend ownership

Restoring the caller's GL backend includes an absent or empty property. One
test clearing `openggf.headless.gl` selects GLFW for the next test in the same
JVM. `JAVA_TOOL_OPTIONS` also prefixes child stderr and breaks exact CLI
assertions.

#### Audio backend ownership

EGL and `java.awt.headless` isolate no audio devices. Verify the backend and
the no-device sink through launch and return, and check production PCM.
Startup identity is not isolation for the recording.

#### Audio publication and capture

Final PCM belongs to the current presentation producer. A shot change can
retire the producer and its capture lease while the audio manager survives.
Nonzero samples can be the previous song. Pair energy with source identity and
both fade states.

#### Audio signal evidence

Nonzero PCM can be constant DC. Inspect mean, AC variance, flat windows and
the sequencer requests, not RMS alone.

#### Memory observer qualification

Exit zero with a full case list can still be an invalid memory report. Accept
a teardown race only with matching process identity, a positive exit, zero
address space and RSS, and at most one remaining thread.

#### Native debugger sampling

Use an external timer. gdb's `continue` holds the GIL, so an in-process timer
does not fire. Load stripped DSO symbols before classifying unknown PCs. PC
frequencies include waits unless the window excludes them.

#### Process CPU timing

HotSpot's Linux process-CPU bean resolves in clock ticks, so sub-millisecond
medians become zeros and 10 ms spikes. Use `CLOCK_PROCESS_CPUTIME_ID` for
cross-runtime per-frame CPU. `glFinish` includes GPU waits. Surfaceless EGL
can select the integrated GPU that also drives the desktop; rerun a GPU-call
stall with `DRI_PRIME=1`, and count a spike only when it recurs at the same
frame. `mesa_glthread=false` separates sync points from earlier queued work.

#### Mutator captures and validation

Pacing is not correctness: count cuts, and measure decoded true peak. Do not
apply a title-first driver contract to direct-level capture. A bare headless
loop is not Engine's data-select UI. Desktop input needs an owned display;
never fall back to the shared desktop. Restore process-global GLFW hints in
`finally`. An unfocused Engine drops synthetic keys. A menu cue can lose to a
higher-priority sound; compare PCM with a matched control. Identify a queue
holder by inode and `/proc/<pid>/fd`, and do not delete locks.

### Clearing display variables does not isolate desktop services

Clearing `DISPLAY` and `WAYLAND_DISPLAY` leaves `XDG_RUNTIME_DIR` on the
desktop, and the JVM can still open PipeWire. Deny desktop sockets with a
task-owned runtime directory and verify the installed audio backend. A legacy
GLFW baseline that ignores EGL needs its own framebuffer, never the user's
display.

### Anatomy review: mapping order is not animation order (2026-10-11)

A frame with no DPLC upload inherits the previous bank. Walk the ROM
animation's frame order, not mapping indices. A glove-shaped hole in the
source art is occlusion.

### Briefing and handoff

Report the command, tested SHA, completed selection, failures, skips, gate,
compared fields and rows, and limits. Hand off the symptom (rule 1). Stamp the
commit (rule 6). Found-not-fixed is a full result (rule 4). Brief how to
measure, not what to expect (rule 135).

Report order is presentation, not causality (rule 2).
`DivergenceReport.buildGroups` sorts by `startFrame`, then movement, subpixel
and speed, routine, ordinary fields, and status bytes. Bootstrap errors come
before per-frame groups. Neither order is a cause. Read every differing field
on the first compared key (rule 23). "No field reported" names which check
fired (rule 31).

### Briefing and framing

| Rule | In one line |
|---|---|
| The one that matters most | Supply the measured symptom, never your hypothesis |
| 1 | Supply the measured symptom, never your hypothesis |
| 2 | Report order is presentation, not causality; inspect all relevant fields |
| 9 | A latent correction can be worth more as evidence than as a fix |
| 17 | A compensation stack is load-bearing — remove it in one move |
| 3 | Name the fitted-constant trap explicitly, in the brief |
| 4 | Make "found-not-fixed" a full success, in writing |
| 6 | Stamp every number with the commit it was measured at |
| 7 | Tell the round you are probably wrong |
| 31 | "No field reported" states which check fired, not what is wrong |

### Evidence and inference

| Rule | In one line |
|---|---|
| 5 | Verification instructions that have actually caught things |
| 24 | Diff failure *messages*, never class names |
| 28 | Check whether an absence is in the data or only in your view |
| 29 | Check a suspicious delta against both endpoints |
| 33 | BizHawk reports the PC *after* the storing instruction |
| 32 | A row's emulator frame is `bk2_frame_offset + row + 1` |
| 40 | A comment reasoning about which engine hook runs first — in either direction — is the tell for a fitted constant; they come in families |
| 10 | The symptom's axis is not evidence about the cause's axis |
| 11 | Build the disconfirming case by hand before trusting a ratio |
| 12 | Some divergences are not frame-derivable; hunting a predicate is itself the error |
| 13 | "A did not match B" has a third answer — the index is broken |
| 14 | Closure ownership is the row after, never the row before |
| 18 | An identical error fingerprint means the same lever, whatever the site |
| 19 | Port the READ, not the event that last wrote the field |
| 23 | The headline field is not the earliest divergence — read the histogram |
| 47 | Measure the quantity, do not reconstruct it |
| 48 | Object execution order is observable behaviour |
| 53 | A sign-flipping single pixel is phase — a creation frame early or late — not a wrong constant |
| 56 | `loc_XXXX` is a ROM address; citing it as a line number lands on plausible unrelated code |
| 57 | A cited frame number can itself be an artefact of the defect it justifies |
| 58 | The count of cancelling errors is usually understated; two is rarely the whole set |
| 59 | When the engine looks right and the recording looks broken, the engine is probably missing a ROM bug |
| 60 | Right family, wrong mechanics is still wrong — test the mechanism's own prediction |
| 61 | An absence in a routine is not a positive fact about it; read one level deeper |
| 63 | Resolve a divergence's values to their disassembly names before hypothesising |
| 64 | A profile no matrix runs is covered by nothing; know which ones yours omits |
| 65 | A shared exception type is not a shared defect; instrument the throw's contents |
| 66 | A substring match is not a value match; `0 errors` matches inside `5840 errors` |
| 67 | A ratchet only checked at raise time will always be raised; ask for its whole history |
| 68 | An in-place routine change is not a spawn; look for a routine byte changing on an occupied slot |
| 69 | Check that your two numbers are the same kind of measurement before differencing them |
| 70 | Review the artifact, not the account of it; a rejected candidate never rides a merged branch |
| 71 | Validate a classifier against a hand-verified control, or discard its output |
| 72 | Prove a new assertion fires; never place one where a `finally` can swallow the real failure |

### Numbered measurement-hazard index

| Rule | Signature | What it looks like |
|---|---|---|
| 25 | `-Dmse=off` missing | CLI `-D` properties silently never reach the fork |
| 25a | A graphics flag only in `MAVEN_OPTS` | Tool preflight passes, but the test fork selects GLFW and skips an EGL picture test. Pass the backend to the test JVM and inspect skips; `JAVA_TOOL_OPTIONS=-Dopenggf.headless.gl=surfaceless-egl` reaches both processes. |
| 26 | Self-report about process state | A suite *is* running when you were told none was |
| 27 | `git checkout -- <path>` | Restores from the **index**, not HEAD |
| 30 | Mass errors | An environment artefact until proven otherwise |
| 34 | Two Maven runs in one worktree | `target/test-classes` clobbered; "No tests matching pattern" reads as a bad filter |
| 8 | A check blind on the files at risk | A guard that passes because it never looked |
| 15 | A profile's includes bounding a sweep | Classes silently outside the run, read as absent |
| 16 | A control pinned to a moving ref | `origin/develop` shifts under the arm mid-round |
| 20 | An unstable class used to attribute | Flapping read as the change's effect |
| 21 | A cross-tree revert | The checkout's own differences attributed to the diff |
| 22 | Rebasing a stacked branch | Append-only files duplicated silently |
| 45 | A null from an instrument nobody installed | Absence of output read as absence of the thing |
| 46 | A silent probe | A build that never compiled, reported as a clean run |
| 49 | An edit assumed to be on the path | A null result from code that never ran |
| 51 | A parked measurement quoted for a diff | A verdict about a whole tree, attributed to one patch |
| 52 | A caveat written down but never checked | A limitation that reads as handled |
| 73 | A tree reset or rebase with a live `target/` | Stale reports that read as current — right names, plausible numbers, another commit |
| 74 | A timing fix validated on one recording | ROM-derived, cited, improves its fixture, and one frame wrong |
| 75 | "Nothing touches your path" vouched for comparability | Totals shift because the shared reporting surface moved |
| 76 | A candidate judged on a derived column | A correct fix rejected by a fixture already failing the axis in bulk |
| 77 | A target downstream of the segment's first error | Rounds spent on inherited lateness that no local fix can reach |
| 78 | A probe aligned end-to-end on two monotone series | "N of N rows agree" — one comparison restated, reversing under a real reference |
| 79 | A citation whose numbers were refreshed but whose claim was not re-read | A false statement wearing a freshly-audited look |
| 80 | A derivation that explains everything | One unchecked premise, fitted so tightly it convinces — and points the wrong way |
| 81 | A new comparison that has never been seen to fail | Green from a code path the suite never enters |
| 82 | A stream whose every byte is comparable | Blocked anyway — rows not attributable to an engine object |
| 83 | A stream promoted from untyped to typed | Untyped-keyed formatters and probes stop firing, silently |
| 84 | A duration in frames from an on-change stream | The sampler's period reported as the defect's duration |
| 85 | An object aligned to the recording by its own coordinate | Perfect agreement that survives inserting an idle frame |
| 86 | A ranking whose metric embeds a parsing choice | Relocation counted as absence; the wrong object at the top of the list |
| 87 | A delta read at the wrong intra-frame write of a folded object | A plausible defect, and a guard that would make the fixture pass wrongly |
| 88 | A probe's text report parsed as data | Correct code at the top of a defect ranking, twice recommended |
| 89 | A folded class documenting N ROM slots and reserving none | Every later object's slot index shifted; a deficit that is 100% structural |
| 90 | "Not observable" asserted for a whole run | Rounds scoped around a gap that does not cover the rows in question |
| 91 | Two threads merged because their symptoms match | An inherited framing that already cost the first thread its rounds |
| 92 | A greppable tell quoted as a defect count | Fifteen candidates, one confirmed, four matching exactly with zero divergence |
| 93 | A correction that changes no value anywhere | An unverifiable edit to verified code, indistinguishable from a wrong one |
| 94 | A one-directional deficit metric | An over-count larger than the shortfall, invisible; the wrong defect named |
| 95 | A `FixBugs` block read as a gate | Correct retail code reported as a defect; both arms did the work |
| 96 | A reading that lets the round end | Findings and blockers both stop the check that would overturn them |
| 97 | A control arm pinned to `origin/develop` | Two arms built from different trees, reported as reach-proven-equal |
| 98 | A class measured with `-Dtest=` under a profile that would not select it | A green read as matrix coverage, from an arm that never ran the class |
| 99 | A `jmp` target read as a one-line helper | A fall-through past an end-of-function banner, hiding the write everyone was hunting |
| 100 | A directory sized by grepping one idiom's name | Five idioms, one greppable; the correct group understated by half |
| 101 | A clock conversion calibrated at one point | A one-row error in a nine-link causal chain, invisible and load-bearing |
| 102 | A cross-game ranking grouped by raw object id | Two names for one defect, in two tables, as both a shortfall and an over-count |
| 103 | Artefacts analysed after a build that never ran | The previous run's files, right names, right count, wrong commit |
| 104 | A true invariant enforced in the shared helper | Live-but-unwired objects at the callers that keep the reference |
| 105 | A comment citing a ROM line and a number the code never produces | The defect, documented by its own author, with its acceptance test attached |
| 106 | A green matrix quoted for a change nothing compares | Inertness inferred from a suite that measures no field the change touches |
| 107 | A routine installed mid-frame and run in the same frame | One tick early, structurally; the fitted fix is a skipped tick |
| 108 | The symptom is one frame; the class is one intra-frame slot | Q1 cuts most false positives by reading; survey by role |
| 109 | On a moving object, `spawn` is not an identity | Re-key on slot; an inverted verdict looks clean |
| 110 | A batch instrument needs a positive control | "Nothing moved" also means the arm never ran |
| 111 | `-Dtest=` overrides patterns, not tag filters | A tag-excluded class runs nothing and still says BUILD SUCCESS |
| 112 | Adjacent SST bytes hide word writes from a byte survey | Check neighbours; "invisible at frame granularity" may be a missing column |
| 113 | A citation can be wrong and still agree with the right answer | Reach the row through the object that loads it, not the first matching grep |
| 114 | A true general principle can explain away the key evidence | "Downstream by construction" dismissed the job naming the same subsystem |
| 115 | A proxy that survives one question silently answers a different one | Three inversions in one family; measure the quantity directly |
| 116 | A classification keyed on one game's vocabulary misses the others | S1 spells it obRender; 2 sites became 6 |
| 117 | A constant in a shared class is not a constant of every game | 0x3FF was Sonic 1's; check the callers before picking a disassembly |
| 118 | A stale native temp dir reports as a catastrophic regression | rm -rf target/test-tmp; grep for UnsatisfiedLinkError before quoting Errors |
| 118a | Clearing `target/test-tmp` costs the NEXT run | The first classes to run in the cleared tree fail to extract the natives and report mass `UnsatisfiedLinkError`; discard that run and rerun with the natives present rather than quoting it. Three separate runs today. Rule 118 is still right -- the cost is one throwaway run, not a reason to keep a stale dir |
| 119 | "No arithmetic exists between them" is an argument, not a measurement | Measure both ends first; a chain read bounds only that chain |
| 120 | Model coverage is a per-branch question, not a per-routine one | Two +4 writes on two arms; the engine implemented one and cited the routine |
| 121 | A probe log without a frame delimiter fits two readings | Print the driver row index per frame; both groupings match the bytes. Capture that row before production: a post-step playback cursor can already name the next row and hide the terminal fade tick. |
| 122a | Interstitial completed-frame provenance resembles a raw input row | `bk2_frame` in the old interstitial file is completed-frame provenance. Dedicated initialization `raw_frame` is zero-based: completed advance N belongs to input N−1. Verify both on the same advance; do not turn provenance into readiness input or adjust terrain to compensate for the apparent row difference. |
| 122b | One physical frame need not contain one clock service | The independent S3K special-stage startup has 113 flat counter rows followed by one two-tick row. Sample the named ROM counter at frame end and retain multiple same-row services; do not price movie rows as interrupts or use this diagnostic counter delta as timing input. |
| 122 | A CLI `-DargLine` never reaches the surefire fork | A silent probe, indistinguishable from a branch that never ran; gate on an env var |
| 123 | Run a survey so the known member must appear in its output | An empty result and a broken matcher look identical |
| 124 | A stall in the reference series makes two offsets match identically | Classify only where it is strictly monotonic; walk, do not sample |
| 125 | A probe that never compiled looks exactly like a predicate that never fires | No Tests-run line and no probe file; ask why the file is absent |
| 126 | A uniquely-fitting event is not evidence it is *your* event | Rarity is not identity; put a clock on it before believing it |
| 127 | A probe can fire in the right class and the wrong harness | Plausible output from a path the test does not use |
| 128 | `stand_on_obj` is a slot index, not an object id | Both readings name a real object; resolve through slot_dump |
| 129 | The origin may be in a field nobody walked | Carry neighbouring fields; print velocity beside position |
| 130 | Read the candidate mechanism's constant before probing for it | An empty probe on the wrong path reads as "not modelled" |
| 131 | A red unit test beside an already-landed fix | It may be encoding the old behaviour, or it may simply never supply the per-frame state the new code reads (`snapshotPreUpdatePosition`); both look like a stale assertion. Complete the harness before inverting anything, and run the revert-first proof -- a repaired test that passes against BOTH trees is not evidence for the fix |
| 132 | A gate probe must cover the early returns you were not thinking about | The suspected branches log; the deciding one has no line at all |
| 133 | A field can be the origin though a walk shows it not propagating | Propagation is a property of a path; ask what reads it |
| 134 | A defect's own consequence contaminates its own count | 154 of 253 rows were the post-restart death animation |
| 135 | Brief HOW to measure, not WHAT to expect | Four forks, four "neithers"; the measurement instructions changed every answer |
| 54 | A probe read mid-frame | A clean, consistent, plausible offset that does not exist |
| 62 | A probe anchored by row arithmetic | Stable self-consistent state on the wrong rows entirely |
| 55 | An error count compared across different depths | A count that rises on a fix, or falls on a truncation |
| 35 | Failed compile | A small log that reads as a short test run; also `-Ptrace-replay` silently ignores a CLI `-Dsurefire.argLine=` |
| 37 | Run-order swap | Equal totals, different members, all passing alone |
| 38 | Backgrounded `mvn` dies with its shell | The wrapper's exit 0 with a log that just stops |
| 41 | Truncated arm | Prove completeness by class-name set and `Tests run: 0,` lines, not by totals |
| 42 | Truncated message diff | Two different failures compare equal on a shared prefix |
| 50 | A failing-set diff that drops nested `$` class names | Two different failures collapsing into one row |
| 43 | Too many concurrent rounds | OOMs, GLFW init failures and contended arms that report *fewer* red |
| 44 | An axis count across arms of different depth | A count comparison that was never like-for-like |


## Historical round narratives

Worked examples, the full text of rules 1–135, and the dated notes are the
pre-rotation file at `origin/develop` commit
`bf78856ef800dfa45594d8e349a532942614fba7`:

```
git show bf78856ef800dfa45594d8e349a532942614fba7:docs/agent-workflow/briefing-trace-rounds.md
```

Search that file by the rule heading. Its counts and commands are evidence
from the round that wrote them. They do not replace the contracts named above.
