# Rewind System

The rewind system lets a gameplay session return to an earlier frame by restoring a
stored keyframe and replaying deterministic inputs forward to the requested frame.
It was built as a debugger and trace-validation tool first, and the same
gameplay-scoped primitives now also support optional live in-game rewind.

## Where It Can Be Used

Today rewind is safe to use in gameplay-scoped sessions that install a
`PlaybackController` through `GameplayModeContext.installPlaybackController(...)`.
Production use cases are visual Trace Test Mode, headless validation, and
config-gated live gameplay rewind.

Good uses:

- Trace visualisation and trace replay tooling.
- Headless tests that need to seek backward and replay a deterministic segment.
- Live gameplay rewind when `rewind.liveEnabled` is true.
- Rewind determinism debugging for player, sidekick, object, ring, level, palette,
  parallax, and zone-runtime state.
- Presentation debugging for reverse audio and graphical fades during live and
  visual trace rewind.

Avoid using it for:

- Menu/title/data-select state. Rewind is owned by `GameplayModeContext`, not the
  global application shell.
- Rewinding across level, act, or mode boundaries. Those events reset the rewind
  buffer by design.
- Editor undo/redo. The level editor uses its own `MutableLevel` snapshot and command
  history semantics.

## User-Facing Behaviour

### Trace Test Mode

Visual Trace Test Mode installs the rewind controller automatically after a trace
launches. To use it:

1. Enable Trace Test Mode in `config.yaml`:

   ```yaml
   startup:
     masterTitleScreen: true
   debug:
     testMode:
       enabled: true
       catalogDir: "src/test/resources/traces"
   ```

2. Launch the engine and choose a trace from the Playback browser with `Enter`.
3. Hold `debug.traceRewind.key` while the trace is running. The default key is `R`.

The HUD shows `Hold R Rewind` while rewind is available and changes to `REWIND <frame>`
while the key is held. Releasing the key resumes the BK2-driven replay from the
restored frame. `Enter` still pauses/resumes the trace, `Q` still frame-steps while
paused, and `Esc` exits the trace back to the Playback browser.

While the key is held, trace rewind also enters reverse presentation for both
audio and fades. Audio drains the PCM history ring backward and keeps updating
while the trace frame is consumed by rewind. The graphical fade pass suppresses
normal display-driven fade advancement and renders the restored fade snapshot,
so fade-from-black/fade-to-black transitions move with the rewound frame instead
of continuing forward.

#### Fast-forward

While the trace is playing — not paused, not rewinding — the `LEFT`/`RIGHT` bindings
(arrow keys by default) walk a playback speed ladder: `Right` steps up through
1x, 1.5x, 2x, 3x, 5x and `Left` steps back down. Those same keys keep their paused-only
meaning for the camera-focus cycle, so the two never contend.

The current rate shows as `Rate: < 1.5x >` in the trace HUD's transport block, pinned
right-aligned to the top-right corner alongside the movie name, mode, and frame counter.
That block replaces the legacy `== PLAYBACK ==` debug panel for the whole of a trace
session — the panel neither draws nor reserves overlay state while a session is active.

Fast-forward folds extra gameplay steps into each rendered frame, and the audio speeds
and pitches up with the picture the way rewind at speed already does. The VHS tape effect
comes on above 1x and scales with the rate, scrolling its tear bands the opposite way
from a rewind. Rewind itself stays at one step per frame; changing the ladder while the
rewind key is held only takes effect on release.

### Live Play

Supported live gameplay enables rewind by default with a ten-second allowance
per act. The default configuration is:

```yaml
rewind:
  liveEnabled: true
  budgetScope: act
  budgetSeconds: "10"
  liveKey: R
```

While playing a level, hold `rewind.liveKey` to step backward through the live
gameplay buffer. Releasing the key resumes normal gameplay from the restored frame.
`budgetScope: off` disables the live key; `budgetScope: never` keeps it armed but never
refills the main allowance (it starts full for a new run or session, and checkpoints, acts,
zones and life loss restore nothing; each bonus/special-stage visit still gets its own fresh
pool); `budgetSeconds: "unlimited"` removes the
allowance limit. The allowance is separate from the retained history buffer and
is not restored by seeking backward.

The small live HUD sits above the lives counter, with a translucent navy plate
and outlined status glyph. Its content follows the allowance:

| Live state | Plate |
| --- | --- |
| Finite allowance while rewinding | `REW <seconds>s` and a two-pixel meter; amber at one quarter or less |
| Allowance exhausted, including a fresh denied press | Red skip-to-start glyph and label with `0.0s` over a solid empty track; a one-pixel outline round the track pulses red twice during the one-second notice (full red easing to a half mix) while the plate edge stays the shared edge; shown even without an active frame counter |
| Unlimited allowance while rewinding | `REW` with the authored infinity mark and a full meter; the edge line breathes toward cyan once a second while the key is held |
| Refill restored spent time (new checkpoint, act or zone boundary, or life lost with refill on) | Normal cyan plate whose meter and seconds fill from the pre-refill amount to the maximum in half a second, hold full for one, then hide |
| Ordinary idle play or module-scripted rewind | Hidden |

Seconds round upward to a tenth, so a remaining frame never reads as `0.0s`.
The regional simulation cadence supplies the conversion: 60 frames per second
for NTSC, 50 for PAL. Automatic exhaustion stops live rewind and starts empty
feedback; a fresh press with nothing left also shows it for one regional second.
Keeping the key held does not keep extending that feedback. The refill and pulse
timings are OpenGGF UI constants in `LiveRewindHudOverlay`, not ROM timing. Like
the allowance, the refill presentation sits outside the rewind registry: history
replay cannot restore or re-trigger it, pressing rewind cancels it, and a new run,
a pool change (entering or leaving a stage visit) or a level load ends one already
on screen. A life-loss refill waits, hidden, through the respawn's blocked frames
and title card and plays once the player can move. A module's
`ScriptedRewind` controls its own presentation and suppresses both live counter
and budget plates.

For a HUD change, start at `LiveRewindHudOverlay.message`: it owns finite/empty
precedence, the quarter threshold and seconds formatting. `LiveRewindManager`
owns allowance and eligibility and supplies a nullable frame plus its existing
budget snapshot. `TransportHud` owns shared plate geometry, glyphs and drawing;
`MenuChrome` remains the shared visual authority. A budget-to-plate policy edit usually
stays in the adapter and `TestLiveRewindHudOverlay`; use
`TestLiveRewindOwnerLifetime` for manager admission/exhaustion. Layout changes
also need `TestTransportHud`, `TestLiveRewindHudOverlayWidescreen` and
`TestTransportHudPresentation` with surfaceless EGL. Follow the
[testing guide](testing.md) for queued commands, ROM prerequisites and skips.

By default live rewind steps backward one frame per visual frame while the key is
held, with no movement after release. The experimental tape-coast layer remains
opt-in through `rewind.tapeCoastEnabled`; when enabled, the speed starts at
`rewind.tapeCoastMinSteps`, accelerates via `rewind.tapeCoastAcceleration`
up to `rewind.tapeCoastMaxSteps`, and decays via
`rewind.tapeCoastDeceleration` after release. The `RewindSpeedController`
keeps a fractional accumulator so sub-1.0 speeds produce slow-motion rewind
(physics steps land on the visual frames where the accumulator crosses 1.0).
`LiveRewindManager` pushes the current speed into `AudioManager.setReversePlaybackRate`
each visual frame; the `PcmHistoryRing.ReverseCursor` then walks the stored PCM
backward at that rate (>1.0 pitches up, <1.0 stretches into slow-mo).

Live rewind records input rows after normal level ticks and replays them through the
same `LevelFrameStep` path when rebuilding a rewound segment. Seamless level
transition frames reset the buffer, matching the trace-rewind rule that seeks do not
cross committed level or act boundaries.

Live history belongs to its installed `GameplayModeContext`, including the exact
special-stage provider registered in that context. Suspending play parks the
history for that owner; replacing or destroying the owner retires it after any
pending reverse-audio and fade release completes. An old controller reference
cannot advance, seek or record into a replacement owner's history. Replay builds
a fresh frame context from the installed owner for each entry, and external
recording identifies the owner and provider that actually executed the tick.

Live recording and consumed-frame floor capture follow successful PLC frame
publication. Input and pacing are sampled before the host consumes its input
edges; deferred capture revalidates the installation and world before recording.
Binding cannot seed history from an object world that is inactive for transition.
Explicit mode-entry and completed-assembly boundaries retain their own admission.
During replacement, the installed owner's controller can be null until assembly
and the native fade release finish. Reacquire and require the destination's fresh
controller once ready; retained outgoing handles remain rejected.

The live manager admits controller operations before applying snapshots or
changing the cursor. A paused gameplay result still represents an admitted
frame; it is not a lifetime rejection. Ordinary owner-directed history edits,
including course restoration's future invalidation, remain independent of replay
admission. Boundary notifications identify their installation and wait until an
active replay operation finishes before resetting that history.

The playback wrapper has three states:

| State | Behaviour |
| --- | --- |
| `PLAYING` | Step one frame forward, capture keyframes at the configured interval. |
| `PAUSED` | Do not advance until asked to single-step or resume. |
| `REWINDING` | Move the cursor backward, using cached per-frame snapshots inside the active segment. |

The lowest-level API is `RewindController`:

```java
RewindController controller = gameplayMode.getRewindController();

controller.seekTo(900);       // restore nearest keyframe and replay to frame 900
controller.stepBackward();    // move back one frame, clamped to available history
controller.step();            // step forward using the installed InputSource

int frame = controller.currentFrame();
int earliest = controller.earliestAvailableFrame();
```

Most UI code should use `PlaybackController` instead:

```java
PlaybackController playback = gameplayMode.getPlaybackController();

playback.pause();
playback.stepBackwardOnce();
playback.stepForwardOnce();
playback.play();
```

### Isolated cartridge sessions

[The Sonic Crackers extra](../../architecture/research/2027-01-01-sonic-crackers-chaotix.md#play-sonic-crackers)
can run while the hub holds a suspended game. Its input, stage and audio
are independent of that game. `GameplayModeContext.IsolatedHistory`
binds the cartridge and its optional sound stream to a separate registry,
controller and live input buffer. It keeps a keyframe every ten updates and
prunes both inputs and keyframes to the requested history in whole intervals.

`CrackersPlayback` records both pads after each successful update. Rewinding
can cross the title, a field, a card, the result and the next stage. Replay
advances the private synthesizer without sending packets to the device.
Changing course after a rewind discards future inputs and snapshots. A
window restart opens a new history at frame zero. Returning to Extras drops
the cartridge history and leaves the suspended game alone.

### Audio And Visual Presentation

Rewind has two state layers:

- **Deterministic gameplay state** is captured/restored by registered
  `RewindSnapshottable` adapters and replayed through the normal forward frame
  path.
- **Presentation state** is allowed to be presentation-only. It must not mutate
  future gameplay intent while internal rewind replay expands a segment.

Audio uses that presentation-only path. `AudioManager` records durable audio
intent through `AudioCommandTimeline`, captures logical SMPS/backend state for
keyframes, suppresses live backend commands during internal replay, and exposes
`beginReverseAudioPresentation()` / `afterRewindRestore(...)` for realtime
rewind. LWJGL forward playback still uses the normal production stream path; a
bounded PCM history ring is populated from the mixed output and drained backward
only while reverse presentation is active. On release, the consumed reverse
cursor is committed so successive rewinds continue from the audio position where
the previous rewind ended.

`VirtualSynthesizer` saves which FM and PSG channels were last written by a
sound effect. A restored note can sustain for several frames without another
write. Restoring the channel owners with the notes lets the mixer use the
current music and effects volumes immediately, even when one is muted. The
volume settings themselves stay at the player's latest values.

`LiveRewindManager` owns this lifecycle for ordinary live play. Visual Trace Test
Mode has its own path in `TraceSessionLauncher`, so it must explicitly enter
reverse audio presentation, call `GameServices.audio().update()` for each
consumed held-rewind frame, and clean up with `afterRewindRestore(...)` on
release.

Graphical fades are gameplay-scoped and are snapshotted through `FadeManager`.
The engine display pipeline also calls `FadeManager.update()` once per visual
frame, so rewind presentation must suppress that normal forward advancement while
live or trace rewind is active. `FadeManager.beginReversePresentation()` freezes
display-driven fade updates until the rewind presentation is released; restored
snapshots still carry the actual fade frame/color to render.

## Limits And Guarantees

Rewind is deterministic only for state captured by registered
`RewindSnapshottable` adapters or derived from captured state on the next forward
frame. The current covered state includes:

- Camera, timers, game state, RNG, fades, oscillation, water, parallax, and solid
  execution state.
- Playable sprites, CPU sidekick state, and sidekick follow-history.
- Object manager placement state, slot inventory, per-object state, dynamic object
  entries, and restorable child/projectile state.
- Rings, collected-ring bitsets, sparkle state, and lost-ring state.
- Level event state, level layout state, and mutation-pipeline pending work.
- Runtime-owned zone state, palette ownership, animated tile channels, special
  render effects, advanced render modes, and S2 PLC art progress.

Known limitations:

- Audio rewind is presentation-level, not a promise of exact YM/PSG/DAC
  sample-accurate reverse synthesis. Logical SMPS/backend snapshots keep restore
  and replay deterministic, while audible reverse playback comes from the PCM
  history ring.
- OpenGL/VRAM state is not captured. Rendering is re-derived after restore.
- Level/act changes reset the rewind buffer, so seeks cannot cross act boundaries.
- Death can be rewound until the level reset commits at the end of the death flow.
  Once the level reload boundary is reached, the old buffer is gone.
- Some fields are deliberately annotated `@RewindTransient` because they are derived,
  structural, or live object links. Fields annotated `@RewindDeferred` are known
  synchronization risks that need explicit identity/value codecs before they are
  treated as fully covered.

## Keyframe Interval

The keyframe interval is the number of forward frames between stored full snapshots.
When seeking to frame `F`, the controller restores the nearest keyframe `K <= F` and
replays forward to `F`.

| Interval | Worst replay after restore | Memory use | Seek responsiveness |
| ---: | ---: | --- | --- |
| 60 | 59 frames | lowest | lowest |
| 30 | 29 frames | about 2x interval-60 | better |
| 15 | 14 frames | about 4x interval-60 | best |

For the current S2 EHZ1 benchmark trace, 1200 frames of retained data measured:

| Interval | Stored keyframes | Retained bytes | Bytes per keyframe |
| ---: | ---: | ---: | ---: |
| 60 | 21 | 123,544 | 5,883 |
| 30 | 41 | 232,472 | 5,670 |
| 15 | 81 | 449,232 | 5,546 |

For a 10-minute act budget of 36,000 frames, this projects to roughly:

- Interval 60: 601 keyframes, about 3.37 MiB.
- Interval 30: 1201 keyframes, about 6.49 MiB.
- Interval 15: 2401 keyframes, about 12.70 MiB.

The practical default is interval 60. Use interval 30 if live scrubbing latency
becomes visible under heavier S3K object loads. Interval 15 is useful for stress
testing and very responsive debugging, but it spends more history memory.

## Running The Rewind Tests

Run the normal rewind suite:

```bash
python3 tools/testing/maven_queue.py -Dmse=off "-Dtest=*Rewind*" test
```

Generate the full runtime-owner field inventory as a tool, not as a JUnit test:

```bash
python3 tools/testing/maven_queue.py -Dmse=off -DskipTests test-compile exec:java \
  "-Dexec.mainClass=com.openggf.tools.rewind.RewindFieldInventoryTool"
```

The command exits non-zero while unsupported fields remain, so redirect its
output when generating a migration worklist.

To list legacy scalar-rollout candidates for default object subclasses (the
full inventory above also covers ordinary badniks):

```bash
python3 tools/testing/maven_queue.py -Dmse=off -DskipTests test-compile exec:java \
  "-Dexec.mainClass=com.openggf.tools.rewind.RewindFieldInventoryTool" \
  "-Dexec.args=--object-rollout-candidates"
```

Use this candidate list before adding per-object rewind annotations or overrides.
Most scalar object state should be handled by the central default-capture path;
leaf-object changes should be reserved for bespoke identity links, child/projectile
lifecycle, or state that requires a custom value record.

To audit annotation density and redundant transient annotations:

```bash
python3 tools/testing/maven_queue.py -Dmse=off -DskipTests test-compile exec:java \
  "-Dexec.mainClass=com.openggf.tools.rewind.RewindFieldInventoryTool" \
  "-Dexec.args=--annotation-density"
```

To identify child/spawn graph hotspots that still need an explicit parent-owned,
independent, deterministic, or cosmetic policy decision:

```bash
python3 tools/testing/maven_queue.py -Dmse=off -DskipTests test-compile exec:java \
  "-Dexec.mainClass=com.openggf.tools.rewind.ChildGraphPolicyInventoryTool"
```

`RewindBenchmark` is opt-in so default test runs stay fast:

```bash
python3 tools/testing/maven_queue.py -Dmse=off "-Dtest=RewindBenchmark" \
  "-Dopenggf.rewind.benchmark.run=true" test
```

To compare keyframe intervals:

```bash
python3 tools/testing/maven_queue.py -Dmse=off "-Dtest=RewindBenchmark" \
  "-Dopenggf.rewind.benchmark.run=true" \
  "-Dopenggf.rewind.benchmark.keyframeInterval=30" test
```

The benchmark writes `target/rewind-benchmark-results.json` and prints:

- Forward playback overhead with rewind off/on.
- Capture and restore cost.
- Cold seek cost.
- Hot held-rewind cost within and across segments.
- Retained resident-size estimate by subsystem.
- Audio logical snapshot, restore, and replay phases, with JSON `counters` for
  timeline entries, replayed commands, allocation support, heap delta, and GC deltas.
- Long-tail determinism result, currently expected to stay clean for 1200 frames.

Audio budget gates are disabled unless explicitly opted in:

```bash
python3 tools/testing/maven_queue.py -Dmse=off "-Dtest=RewindBenchmark" \
  "-Dopenggf.rewind.benchmark.run=true" \
  "-Dopenggf.rewind.benchmark.audioBudgets=true" test
```

The audio gate properties can be overridden with
`openggf.rewind.benchmark.audio.maxCaptureMeanNs`,
`openggf.rewind.benchmark.audio.maxRestoreMeanNs`,
`openggf.rewind.benchmark.audio.maxReplayMeanNs`, and
`openggf.rewind.benchmark.audio.maxAllocatedBytes`.

## Ordinary dynamic objects and constructor children

Start at `level.objects.ObjectRewindLifecycle`: capture → reconstruct/adopt and
publish identities → restore fields/references → settle. `ObjectPopulation` owns
membership and identity publication, not the reconstruction recipe. Generic
`RewindRecreatable.recreateForRewind` calls run inside the construction-services
context. Use `SpawnRewindRecreatable` for an exact `ObjectSpawn` constructor;
`SpawnConstructionContextRewindRecreatable` is the compatible old name, not a
second recipe. Parent-linked hooks still supply their actual construction logic.

Captured placed and dynamic actors restore the saved population; they do not
request fresh scene admission. Factory and creator-provenance checks still run.
Stageplay restores the target's authored names and graph after the population
exists, so future claims cannot decide which captured actors return.
[TestCapturedPlacedPopulationRestore](../../../src/test/java/com/openggf/level/objects/TestCapturedPlacedPopulationRestore.java)
checks real routine and constructor families, recapture and confirmed warm reuse.

For a routine-spawned child, first check `ctx.hasKnownConstructionFamily()`.
When true, `ctx.capturedParent(ExpectedParent.class)` resolves only that captured
identity in the admitted population. A reconstruction-table identity alone does
not establish live membership. Do not
replace a null result with a nearby object or filter a parent's destroyed flag
before its captured fields restore. Only legacy or explicitly
unknown families retain the concrete hook's compatibility lookup. This rule
concerns the captured owner, not a sibling relink.

The child owns the absence policy. A parent-required Clamer spring or Orbinaut
satellite returns `null` when its captured parent is unavailable or the wrong
type; existing retries/drop handle that result. A Shellcracker claw can instead
construct with a null parent: phase 2 restores its independent FALLING state, and
an active claw treats absence as ordinary parent loss. Never inspect compact
reference fields in the recreate hook to decide its future state.

Owned `spawnChild`, `spawnFreeChild`, `spawnChildAfterSlot` and direct child wrappers
record the actual parent without running external child notifications during
restore/probes. `DynamicObjectEntry.constructionFamily` captures its stable id
only if the parent is in the captured population. Restore waits for that parent
before adopting a constructor child, then matches class/creator/subtype and FIFO
within that family. Fixed-point retries handle nested generations. Moving XY is
not family evidence. Known missing/excluded owners cannot borrow another family's
candidate. Fresh uninstrumented admissions are explicitly unknown; only candidates
without a known parent are eligible. Old 4–9 argument entry constructors retain
legacy FIFO behavior and stay explicitly legacy on recapture. They cannot provide
the family guarantee of current owned-helper captures.

Adoption preserves constructor-established links in both directions. For mutable
identity links, start with the [field-local capture rule](#ordinary-field-capture)
and check the concrete class's selected projection. Unmarked fields retain the
compatibility rules in `DefaultObjectRewindPolicies`; general/manual schemas
consult `schema.RewindPolicyRegistry`. Captured reference fields resolve in phase 2;
excluded structural/final links need construction or an explicit class contract.
Children without constructor candidates need their own recreate path. After
family retries stop making progress, independent recreation may proceed even when
a captured parent failed or defers to later player refresh; adoption remains blocked
for that missing parent. Family metadata distinguishes parents, not construction
from routine births. A same-class/subtype routine child can still consume a
constructor candidate within its own family according to capture order; an explicit
class contract is needed when those roles must be distinguished.

A child can retire while its ordinary dynamic parent survives. Clear captured
owner links during ordinary `onUnload`/removal: a captured link to an already
unregistered retired child fails strict identity capture. Also implement
`onDroppedAsUnmatchedRewindReconstructionChild()` when reconstruction creates a
child that was absent from the snapshot. That notification must detach the
candidate from any owner-held active inventory and retire it as its lifetime
requires. The default callback does nothing. An uncaptured inventory is not
cleared by phase-2 field restore, so restoring a separate captured link to `null`
does not prevent an untracked live child from remaining in the owner's update list.

[TestConstructorChildFamilyRewind](../../../src/test/java/com/openggf/level/objects/TestConstructorChildFamilyRewind.java)
checks the ordinary surviving-parent/retired-child contract, including the
uncaptured inventory after the captured link restores to null.
`TestRewindCoverageAnalyzer` and `TestParentDependentGraphCoverageGuard` enforce
the same contract across concrete production object graphs.

Runtime adoption does not itself give a new production child a coverage route.
The current analyzer and round-trip harness require a recognized recreate path:
`RewindRecreatable` or an exact registered dynamic codec. The hook-less children
in the constructor-family unit fixture demonstrate adoption, not production
coverage. The committed `src/test/resources/rewind/coverage-baseline.txt` is empty;
a placeholder hook or exemption does not establish graph coverage.

Give each concrete production class one honest round-trip disposition:

- Add its binary name to `src/test/resources/rewind/isolated-round-trip-classes.txt`
  when the real isolated round-trip can execute and prove it.
- For a graph-dependent class, name its focused graph test in
  `RewindRoundTripHarness.GRAPH_COVERED_ISOLATED_PROBE_CLASSES`, and actually run
  that test. `probeClass` returns `GraphCovered` for the row without executing the
  named graph test; the row alone is not proof. The recreate-path gate still
  precedes that graph lookup.

`TestRemainingRewindTailInventory` compares discovered class identities with those
two declarations; `TestRewindHarnessCoverageRatchet` checks each declared outcome.
These are ordinary-suite checks, not aggregate totals to adjust. A graph outcome
still requires the separately executed named test. The four related guards are
[TestRewindCoverageGuard](../../../src/test/java/com/openggf/game/rewind/coverage/TestRewindCoverageGuard.java)
for recreate/state gaps,
[TestParentDependentGraphCoverageGuard](../../../src/test/java/com/openggf/game/rewind/TestParentDependentGraphCoverageGuard.java)
for the unexpected parent-dependent tail and named evidence,
[TestRewindFieldDispositionGuard](../../../src/test/java/com/openggf/game/rewind/schema/TestRewindFieldDispositionGuard.java)
for actual field capture/exclusion, and
[TestCapturedPolicyCompactReachabilityGuard](../../../src/test/java/com/openggf/game/rewind/schema/TestCapturedPolicyCompactReachabilityGuard.java)
for explicit identity collections that would be lost to scalar fallback. Select
the affected checks; a passing guard or a declaration is not a substitute for the
retirement/graph witness.

Run the ordinary family witnesses and neighbors through the queue:

```bash
python3 tools/testing/maven_queue.py -Dmse=off '-Dtest=TestConstructorChildFamilyRewind,TestObjectManagerDynamicChainRewindRestore,TestTwoPhaseRestoreOrdering,TestObjectManagerRewindSnapshot,TestModOwnedDynamicObjectRewind,TestS3kClamerGraphRewind,TestS1BadnikChildGraphRewind' test -B
```

For exact parent lookup, scene admission and detached claws, also select:

```bash
python3 tools/testing/maven_queue.py -Dmse=off '-Dtest=TestRewindRecreateContext,TestCapturedPlacedPopulationRestore,TestCourseRestoreCreatorOwnerScope,TestS2BadnikChildGraphRewind,TestShellcrackerClawInstance' test -B
```

For retirement changes, also select the real boss and TurboSpiker neighbors:

```bash
python3 tools/testing/maven_queue.py --normal -Dmse=off '-Dtest=TestEHZBossWheelOrphanAfterSiblingDestroy,TestS3kBadnikChildGraphRewind#turboSpikerCaptureIgnoresShellAfterDynamicChildRemoval+turboSpikerTrailRetiresWhenLaunchedShellUnloads' test -B
```

`TestObjectRewindExactAdoption` covers the separate FBZ exact-SST adoption surface;
it does not establish ordinary constructor-family adoption. Recreate probes must
remain side-effect-free; unmatched constructed children receive the drop
notification above before being discarded.

## Technical Architecture

The main classes live under `com.openggf.game.rewind`:

| Type | Purpose |
| --- | --- |
| `RewindController` | Public seek/step API. Restores keyframes, replays forward, and owns the segment cache. |
| `PlaybackController` | UI-oriented state machine over the controller. |
| `InputSource` | Supplies deterministic per-frame inputs. Trace mode uses `TraceInputSource`; live mode will need a recorder-backed implementation. |
| `EngineStepper` | Runs one engine frame for a supplied input sample. |
| `KeyframeStore` | Maps frame numbers to `CompositeSnapshot`s. Current implementation is in-memory. |
| `SegmentCache` | Expands one keyframe segment into per-frame snapshots for cheap held rewind. |
| `RewindRegistry` | Ordered registry of subsystem `RewindSnapshottable` adapters. |
| `CompositeSnapshot` | Per-frame map from stable subsystem key to immutable snapshot record. |

Audio rewind lives outside `com.openggf.game.rewind`:

| Type | Purpose |
| --- | --- |
| `com.openggf.audio.rewind.AudioCommandTimeline` | Durable audio-intent log used when restoring/replaying keyframes. |
| `com.openggf.audio.rewind.AudioLogicalSnapshot` | Logical audio manager snapshot covering frame/counter/timeline/backend state. |
| `com.openggf.audio.rewind.Smps*Snapshot` | SMPS driver, sequencer, and track state records used by logical restore. |
| `com.openggf.audio.runtime.DeterministicAudioRuntime` | Frame-clocked audio runtime seam used by tests and deterministic replay plumbing. |
| `com.openggf.audio.runtime.PcmHistoryRing` | Bounded mixed-PCM history used for audible reverse presentation. |

Automatic field capture currently has two side-by-side implementations:

| Type | Purpose |
| --- | --- |
| `GenericFieldCapturer` | Audit-first reflection capturer used while migrating manual object/player extras. Stores ordered `FieldKey` entries and deep-cloned values in `GenericObjectSnapshot`. |
| `RewindTransient` | Reason-bearing annotation for structural, derived, or externally restored fields that must be excluded from automatic capture. |
| `RewindDeferred` | Reason-bearing annotation for fields that are known rewind state but need an explicit identity or value codec before automatic capture is safe. |
| `RewindScanSupport` | Source scanner shared by tests and tools for runtime-owner field audits. |
| `GenericRewindEligibility` | Central eligibility helper for audit classes and default object subclass capture decisions. |
| `com.openggf.game.rewind.identity` | Stable value ids and a per-capture `RewindIdentityTable` for player, object, and spawn references. |
| `com.openggf.game.rewind.schema` | Compact schema foundation: cached per-class field plans, little-endian scalar buffers, value/reference codecs, policy registry, context-aware capture, and `CompactFieldCapturer`. Ordinary object and badnik subclass fields use the compact projection when it is nonempty and fully supported; otherwise the whole subclass projection falls back to legacy scalar capture. The badnik base owns its separate hand-written state. |

Compact capture supports primitives/wrappers, `String`, enums, primitive/enum
arrays, `BitSet`, simple immutable records, value-only `List` / `Set` / `Map`
fields, selected helper state (`SubpixelMotion.State`, `ObjectAnimationState`,
`PlatformBobHelper`, `AnimationTimer`), and player/object references when a
`RewindCaptureContext` with a populated `RewindIdentityTable` is supplied.
These are codec capabilities, not admission guarantees for ordinary actor fields.
Final values need an in-place restore contract; object/player links and their
collections additionally need the owning field policy and identity context.
Check the concrete selection before relying on a codec or structural default.

`RewindSchemaRegistry` owns ordinary subclass hierarchy traversal and compact
schema planning. `GenericFieldCapturer` owns the legacy scalar cache, value
admission and cloning. The registry's scalar derivation returns independent
reflection metadata; it does not expose the runtime cache. `GenericRewindEligibility.usesDefaultSubclassCapture(...)` selects the
ordinary object or badnik route; concrete capture/restore overrides own their bespoke
state.

<a id="ordinary-field-capture"></a>

For a field change, start with
`RewindSchemaRegistry.defaultObjectFieldSelectionForAudit(...)`: it reports the
concrete class's selected projection and captured field keys. Registering a codec
alone does not admit a field to ordinary capture. General/manual schemas consult
`RewindPolicyRegistry`; ordinary fields use `DefaultObjectRewindPolicies` and their
actual projection. The shared built-in catalogue identifies replaceable renderer
caches and final engine handles as structural, without claiming they are captured.
A replaceable tile descriptor needs captured state or an explicit exclusion.

For an ordinary actor's mutable `ObjectInstance` link that must retain its exact
managed identity, declare `@RewindCapturedReference(reason = "...")` on the field.
Mantis declares both its `child` and the child's `parent` this way, replacing their
two central string-keyed exceptions. `DefaultObjectRewindPolicies` interprets the
declaration before its legacy catalogue and field-name defaults; those defaults
remain compatibility rules for unmarked fields. The declaration uses the existing
strict object-reference codec and does not supply a constructor or parent lookup.

Static, Java-transient, synthetic, `@RewindTransient` and `@RewindDeferred` fields
remain excluded before invalid-marker validation. Other marked final references
and non-`ObjectInstance` fields are invalid when the default policy is resolved.
The exact-policy guard rejects a field with both a local declaration and a central
disposition or exceptional codec contract; remove the stale central rule during migration.
General/manual schemas retain their existing higher-priority registry policies.
The marker is engine-internal and is not a creator Mod API annotation.

The declaration requests capture in the compact projection. It does not add a
reference to legacy scalar fallback: an unsupported field elsewhere in a concrete
subclass can still make that class omit the link. Check the concrete selection
API above, and keep the coverage, inventory and disposition checks reporting that
omission. Constructor-established links and recreation remain separate contracts.

The inventory and coverage checks use this selection. Coverage also inspects the
badnik base under its separate manual rules. Queries can initialize cached runtime
schemas and allocate schema IDs; planning errors fail the inventory. The selection
API exposes captured membership as immutable keys, not runtime reflection handles.
The older `GenericFieldCapturer` scalar-audit API retains its cached-handle contract;
use the selection API for current ordinary capture decisions. Annotation
density still counts actor annotations, but does not recommend removing them:
current membership cannot prove the selection after an annotation edit.
`@RewindDeferred` excludes state until its identity/value capture is implemented.

`PerObjectRewindSnapshot.compactGenericState` stores the compact sidecar for
default object subclass fields. Restore prefers that blob when present and uses
`genericState` only as compatibility fallback. Classes with concrete
`captureRewindState` / `restoreRewindState` overrides remain responsible for
their own bespoke state.

Encounter validation lives under `src/test/java/com/openggf/game/rewind/encounter`.
Those tests compare engine forward-only snapshots against engine rewind+replay
snapshots for selected subsystem keys. Trace/BK2 data may supply inputs, but ROM
trace state is not used as a rewind oracle.

The controller never runs the game backward. It always restores an earlier state and
then advances forward using the same simulation path as normal play. This is the
central determinism guarantee: if seek+replay diverges from original forward play,
some synchronization-relevant state is missing, restored incorrectly, or derived from
an untracked source.

## Adding Rewind Coverage

When adding a new gameplay-scoped subsystem, decide whether its state is:

- Captured directly: add a snapshot record and a `RewindSnapshottable`.
- Derived: mark structural/derived fields with `@RewindTransient` and ensure the
  next forward frame recreates them from captured state.
- Deferred: annotate with `@RewindDeferred` only when a stable identity/value codec
  is required but not implemented yet.

For object and badnik work, synchronization-relevant fields include routine/state
bytes, timers, velocities, phase counters, child/projectile spawn state, RNG-derived
choices, collision latches that affect future frames, and any player/object link that
cannot be cheaply re-derived. Do not store raw live object references in snapshots;
store stable identities such as object slots, spawn records, player role, or explicit
value records.

Prefer extending the central capture stack before editing many leaf object classes:
extend the owning field-admission rule, codec, or shared base-class snapshot when
the same field shape repeats. Confirm actual selected membership afterward;
a general policy or codec registration alone does not establish ordinary capture. Add per-object annotations or rewind overrides only for genuinely
bespoke state, identity links, or child lifecycle that cannot be represented by the
generic scalar path.

Choose focused checks for the behavior changed. For example, schema/codec work
uses the first selection below; encounter validation uses the second. These are
alternatives to select as needed, not a requirement to repeat unchanged coverage:

```bash
python3 tools/testing/maven_queue.py -Dmse=off "-Dtest=TestRewindStateBuffer,TestRewindSchemaRegistry,TestCompactFieldCapturer,TestCompactFieldCapturerPolicy,TestRewindRecordCodecs,TestRewindHelperCodecs,TestRewindCollectionCodecs,TestRewindPolicyRegistry,TestRewindPlayerReferenceCodecs,TestRewindObjectReferenceCodecs,TestRewindIdentityTable" test
python3 tools/testing/maven_queue.py -Dmse=off "-Dtest=TestRewindEncounterValidation" test
```

When touching audio/fade presentation specifically, also run the focused
presentation suite:

```bash
python3 tools/testing/maven_queue.py -Dmse=off "-Dtest=com.openggf.TestTraceSessionLauncherRewindPresentation,com.openggf.graphics.TestFadeManagerRewindSnapshot,com.openggf.game.rewind.TestLiveRewindManagerAudioCleanup,com.openggf.audio.TestAudioManagerRewindSuppression" test
```

Run `RewindBenchmark` only for a timing, footprint or long-tail determinism task,
not as a routine subsystem coverage gate. Timing evidence must follow the
[testing guide's measurement isolation policy](../../../tools/testing/README.md),
including prebuilt commands and `tools/performance/run_isolated.py` for isolated
measurements. If a benchmark reports a divergent key, investigate it as a coverage
gap unless the comparator itself is demonstrably wrong.

### Derived terrain caches

S3K collision-layout restoration preserves the captured map-byte reference. A new
array containing identical bytes would manufacture a geometry change for the next
shared level restore and force both tilemaps to rebuild. Encoded layout bytes,
map dimensions and layer dimensions still trigger geometry rebinding when changed.
The ending scene resource adapter restores resident art; the later collision-layout
adapter restores scene geometry. Calling `setLevel` from both owners would reset
animated-content ownership and invalidate otherwise reusable tilemaps on every step.
Full-layout backgrounds can retain their derived image across unchanged restores.
Camera-window, descriptor-owned and retained-plane backgrounds keep their separate
restore rules. The rendered performance probe is listed in the
[agent workflow index](../../agent-workflow/README.md).

### Performance attribution

When the debug performance overlay is enabled, the rewind hot path
appears under five sections:

- `rewind.capture` — `RewindRegistry.capture()` (snapshot bundle build).
- `rewind.restore` — `RewindRegistry.restore()` (snapshot apply).
- `rewind.step` — `RewindController.stepBackward()` outer body
  (audio bookkeeping, segment-cache array alloc, primer calls).
- `rewind.seek` — `RewindController.seekTo()` outer body.
- `rewind.tick` — each `engineStepper.step(...)` call replayed during
  segment-cache cold expansion or seek forward-stepping.

The profiler does not nest sections (`PerformanceProfiler.beginSection`
implicitly ends the active one), so `rewind.step` / `rewind.seek` are
re-opened explicitly after each inner section closes. Every `beginSection`
is paired with `endSection` in a `try/finally` so exceptions cannot leave
a dangling active section.

Production rewind code depends on the `SectionProfiler` interface
(`com.openggf.debug.SectionProfiler`), not the `PerformanceProfiler`
singleton directly — keeps tests cheap and avoids singleton coupling.
