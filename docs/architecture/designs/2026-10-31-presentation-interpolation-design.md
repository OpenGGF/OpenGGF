# Presentation interpolation

Status: design synthesized 2026-10-31; implementation on `feature/ai-presentation-interpolation`
(stacked on `feature/ai-live-frame-pacing`, PR #243). Grounding read at `36684ade1`.

## Problem

Gameplay runs fixed 60/50 Hz region services. The live-frame-pacing work normally locks one service to one
picture on ~60 Hz panels and draws tick-gated pictures elsewhere. On fixed 75/144/165 Hz panels
without VRR a picture can only change at tick rate, so motion judders. Interpolation draws, at each
refresh, a picture whose continuous positions (camera and scroll, players, objects) are blended
between the two latest **displayed** generations by `alpha`. It is render-only and opt-in
(`display.interpolation`, default off).

Constraints found in grounding:

- Sprite tiles are already screen-relative. `SpritePresentation.Builder` subtracts the collection
  camera; replay adds the live camera and `GraphicsManager.flush()` subtracts it again, so changing
  the replay camera alone moves nothing.
- S3K displays the *published* table, one tick behind the prepared one, and lag phases do not
  publish (`LevelSpritePresentation`, `LevelFrameStep`). S1 collects at draw time. Single-player S2 holds the
  completed scroll until the following service collects its sprites with the newly resident art.
- Tiles carry no cross-tick identity. `Subject` is empty or `name:slot`. `ObjectRefId` (creation
  ordinal) and `PlayerRefId` exist but never reach tiles. About 1,050 object files emit tiles.
- Terrain, the priority FBO, the waterline and the background read one `currentScrollPresentation`
  seam through the `presentation*()` accessors.
- Capture pictures double as window pictures (pinned by `TestLiveFrameRuntime`). Offline tools call
  the renderer directly. Reverse-audio restores skip the scheduler's `restoreEpoch`.
- Draw purity is guarded by `TestDrawPathFieldWriteGuard` and `TestRepeatedPictureDrawPurity`.
- `@ModApi` types (`Camera`, `GraphicsManager`, `SpriteManager`, `ObjectManager`,
  `TilemapGpuRenderer`, `SonicConfiguration`) must not gain engine-internal public members. The new
  `SonicConfiguration.DISPLAY_INTERPOLATION` constant *is* an API addition and goes through the
  candidate pin workflow.

## Usage (caller's view)

**Player.** Display → Picture → Interpolation: On. The adjacent Rendering limit defaults to
Auto (display refresh), falling back to the region rate when refresh is unknown. Positive numeric
limits remain supported. On 60 Hz
panels (`Locked`, interval 1) nothing changes. On 75/144/165 Hz, and on 120/240 Hz where the lock
interval would be 2 or more, the runtime uses `Exact` at interval 1 and blends. The picture trails
the newest service by `(1 - alpha)` of a tick. Recording and F12 screenshots always show exact
pictures; while recording, the window shows the exact capture picture, as today.

**Live runtime** (`runExact`, after all reserved services):

```java
var phase = scheduler.observePhase(clock.getAsLong() - anchor);   // read-only; never reserves ticks
LivePictureRequest picture = selectPicture(host, phase, changed, forcedPicture, drawn);
if (!drawn && !owner.draw(picture)) return aborted(completed);
```

**Engine**, the only live caller of the level bridge:

```java
public boolean tick() { ... advanceFrame();
    LevelMotionAccess.observeService(levelManager, spriteManager, interpolationActive); ... }
private void renderScheduledFrame(LivePictureRequest picture) { ...
    LevelMotionAccess.present(levelManager, picture.selection(),
            () -> renderAdvancedFrame(frame, perf, picture.capture())); ... }
```

**A new object written tomorrow** by an agent copying the nearest example writes ordinary
`appendRenderCommands` in world coordinates and moves smoothly with no motion code: the central
dispatcher stamps its tiles with its `ObjectRefId` and ROM centre position. If its draw positions
tiles from the camera, `TestCameraRelativeDrawGuard` fails until it carries
`@CameraRelativeDraw(SCREEN_POSITION)` (or `CULL_ONLY` when the camera read only culls).

**Offline tools and tests** change nothing and stay exact by default: they never call
`LevelMotionAccess.present`, and a guard pins its production callers. Engine is the only live caller.
The one offline exception (0.8) is `GameplayCaptureSession`, and only for an explicit
`GameplayCaptureTool --pictures-per-frame N --interpolation` capture, which exists to film this feature:
it observes after each step and presents picture k at `PictureSelection.between(k/N)`, a phase taken
from the picture index, never a clock. Without that flag the session calls neither method. Every other
tool stays rejected by `TestLevelMotionCallerGuard`. A pixel test that wants a blend calls `present`
explicitly with `PictureSelection.between(a)`.

## Shape

### Types

```java
// com.openggf — runtime
sealed interface LivePictureRequest {
    record CaptureLatest() implements LivePictureRequest { }          // exact; consumes a capture interval
    record Window(PictureSelection selection) implements LivePictureRequest { }
    default boolean capture() { return this instanceof CaptureLatest; }
    default PictureSelection selection() { return this instanceof Window w ? w.selection() : PictureSelection.LATEST; }
}
// FixedSimulationScheduler
Phase observePhase(long unaccountedElapsedNanos);   // pure; Available(alpha) | Unavailable
interface LiveFrameRuntime.Owner { boolean draw(LivePictureRequest picture); ... }   // was draw(boolean)

// com.openggf.level — level presentation (not @ModApi)
public sealed interface PictureSelection {             // Latest | Between(alpha in [0,1))
    PictureSelection LATEST = new Latest();
    static PictureSelection between(double alpha) { ... }   // alpha >= 1 returns LATEST
}
public final class LevelMotionAccess {                 // the only cross-package entry
    public static void observeService(LevelManager level, SpriteManager sprites, boolean active);
    public static void present(LevelManager level, PictureSelection selection, Runnable draw);
    public static void cut(LevelManager level, MotionCut cut);   // explicit relocation events
}
final class LevelMotionHistory { ... }                 // package-private field of LevelRenderer
```

### Data: one owner

`LevelMotionHistory` is a package-private field of `LevelRenderer`. Only `observeService` (once per
live service) and invalidation write it. Draws never do, and it is never a `RewindSnapshottable`.

It holds two **display slots**, each `(serviceStamp, frame, MotionPacket, scroll, collectionCamera)`,
plus one precomputed `Pair` (matched owner deltas, camera delta, BG compatibility), which is built
once at observation so a draw only evaluates `alpha`. The older slot is compacted to its packet and
scroll after pairing; only the current slot keeps tile and art payload.

A slot is exactly what a latest picture drawn now would show:

| Game | Frame | Scroll | Cost |
|---|---|---|---|
| S3K (`SpriteTablePublication`) | `published()` by reference | `publishedScroll()` | References only. Lag outputs rotate `B→B`, so the picture holds. |
| S2 single-player gameplay | `SpriteTablePublication.OnService` collects after queued player art retires | Scroll from the preceding loop tail | Reuse the same picture for exact and interpolated draws. |
| S1/CD | one `captureSceneSpriteTable` per service | `LevelScrollPresentation.capture` | One producer pass per service, **only while interpolation is active**. Adopted pictures replay it and skip the per-draw recapture. |

For S2, capturing live state at draw time put both planes a tick ahead of the displayed
player art. Freezing the sprite patterns at the loop tail instead captured the previous
mapping's art. The service between those points has both the finished scroll and the
right patterns. It runs before objects move again. The first draw before a completed
loop, editor views and private runway strips can still use live state. The competition
profile keeps its own two views. See the [Chemical Plant checks](../validation/levels/s2-cpz.md).

**Identity lives in a sidecar, not in native frames.** `Frame`, `Tile`, `Subject` and
`Tables.State` stay unchanged, so rewind payloads and equality are untouched, and the feature-off
path does no extra work. While interpolation is active, collection produces `(Frame, MotionPacket)`.
The packet holds the collection camera (the actual projection origin: render-copy camera with shake,
both axes), an owner table (`ObjectRefId`, or `PlayerRefId` plus a player-instance incarnation),
each owner's ROM centre anchor, its `Anchoring`, and an identity-keyed tile→owner association. For
S3K the packet is frozen when the table is **prepared** and follows it to publication: the history
selects the packet whose frame is reference-equal to the published frame. A frame with no packet
(after a restore, or before priming) draws exact until a fresh pair forms.

**Stamping** happens at the two dispatch funnels every object and player passes through:
`ObjectRenderParts.appendRenderCommands` and the `SpriteManager` player loop. Ownership rides on the
transient SAT entry (`SpriteSatEntry`) through clipping, fragments and replay, as `presentationSubject`
does today, and central head/HUD composition helpers carry the association to replacement tiles.

`Anchoring` is decided by the dispatcher from class metadata, never by producers:

- `FOLLOW` (default): engine objects and players, including `@CameraRelativeDraw(CULL_ONLY)`
  classes. The owner's own motion blends.
- `WORLD`: no identity: rings and other external emissions, ghosts, mod-loaded classes. World
  geometry moves with the camera only.
- `SCREEN`: HUD layers and `@CameraRelativeDraw(SCREEN_POSITION)` classes. Stays fixed on screen.

`@CameraRelativeDraw` is not inherited; a subclass that reads the camera needs its own.

### Per-picture math

Let `w = 1 - alpha`, `step = previous - current` (16-bit arithmetic), and round with `Math.rint`.
Version 1 snaps to whole native pixels.

```
camD   = rint(cameraStep * w)        // render-copy camera, shake from the current generation
ownerD = rint(ownerStep  * w)        // FOLLOW owners that are paired and not cut, else 0

terrain : current.forCinematicCamera(cam + camD)        // existing FG reframe, current deformation
          + BG per-line/column lerp, whole-layer snap on topology/period/residency change
scene   : GraphicsManager.flush() subtracts (camera + camD)   // every world submission moves together
sprites : tile + ownerD (FOLLOW) | tile + camD (SCREEN, cancels the flush offset) | tile (WORLD)
```

- A camera-followed player has `ownerStep == cameraStep`, so it stays exactly where the latest
  picture puts it.
- In `NATIVE` widescreen the flush origin also subtracts the picture's left margin. At a level
  edge that margin can change between pictures while the scenery holds still. Native sprite
  admission uses the collection camera. The admitted HUD tiles and counters store picture
  coordinates, so replay subtracts the displayed margin once and `camD` still cancels camera motion.
- Terrain, the priority FBO, the waterline, zone features and debug geometry all shift by the same
  integer `camD`, so priority composition stays aligned.
- At `alpha = 1` (`PictureSelection.LATEST`) the exact path runs unchanged. `Between` with zero
  deltas must be bit-identical to it: that is the anchor test.

Discrete state always comes from the current generation: art, DPLC `PatternVersion`s, animation
frames, palette and fade latch, tile edits, visibility, SAT admission and row clips, masks,
priority, painter order, ghosts, pixel operations, HUD digits, primitives and screen shake.

### Discontinuities

| Signal | Mechanism | Result |
|---|---|---|
| Restore, seek, reverse (including reverse-audio restores) | Own post-restore callback registered beside the sprite tables | Invalidate; latest |
| Fresh load, in-place act reload, renderer reset | The call sites that already reset or invalidate `spriteTables` | Invalidate (the native SAT is kept on act reload; only pairing clears) |
| Pause, frame step, capture, screenshot, boundary change, Locked/Probing, setting off, aborted frame | Runtime selection | Exact picture; history dropped when inactive |
| Exact barrier picture (screenshot, forced) | Pair marked presented-latest | Later pictures of the same pair stay latest: no backward step |
| Unsupported scene: special stage, competition, cinematic/Stageplay, editor, mutator scene policies, profiles without `LevelMotionPresentation` | `supportsMotion()` at observe and at adoption | Nothing recorded; latest |
| Explicit relocation: respawn, teleport, scripted camera set, act rebase | `LevelMotionAccess.cut(level, MotionCut)` from the relocating owner, bound to the generation that publishes it | That owner, or the whole picture for a camera cut, snaps |
| Camera step above the ROM `fastScrollCap` (16 S1/S2, 24 S3K), vertical wrap, viewport change | Pair construction | Whole picture latest |
| Owner step above the owner tolerance, unpaired key, slot reuse | Pair construction | That owner drawn at its current position |
| Created or deleted object | Unpaired key, or absent from the current frame | Appears in place; never a ghost |

The camera bound is ROM-derived: native camera follow never steps further than `fastScrollCap`
except S1's uncapped leftward move, which then snaps. The owner tolerance is a **presentation
tolerance, not a ROM law**: one named constant (`2 × fastScrollCap`) with its rationale in the
source and tests on both sides. A relocation that is smaller than the tolerance and has no explicit
cut shows as one tick of motion. That is the accepted residual risk; explicit cuts close it at the
known relocation owners.

### Scheduling

- **Cadence.** Host-phase interpolation is usable when the setting is on, the cap exceeds the region
  rate, the panel can show extra pictures, and the scene is not paused, capturing or stepping.
  While usable, nomination accepts a lock only at interval 1. `Probing` and `Locked` do not use
  host phase. Fractional Game Speed can still blend at the phase of the last admitted service.
- **Wake.** A full-rate batch requires a picture even between render deadlines. While the
  current pair can still blend, wake at the earlier of the tick and optional render deadlines.
  An optional deadline can present a blend with no new service.
- **Load.** `InterpolationLoadPolicy` sheds optional work first. During
  [automatic recovery](2026-10-31-live-frame-pacing-design.md#automatic-recovery)
  overdue services run without host interpolation and share a window picture.
  The batch counts as late even when no wall time is discarded.
  Draw and swap times are measured separately. The live window always swaps
  at interval one, so a blocking swap can hold until the next vblank. An optional redraw starts
  only when its draw plus one advertised refresh period ends before the next service is due;
  a longer recent swap hold replaces that period. With an unknown refresh, the runtime leaves
  out inter-service redraws because measured waits do not bound the next swap. A single service at least
  half a period late, or one that discarded wall time, is also a miss. Three misses within one
  second suspend host-phase interpolation: services then run with `interpolationActive == false`,
  which drops history work, and the diagnostic status is `LOAD`, including while fractional
  Game Speed draws its native phase. Restoration needs a two-second hold in which every service
  left idle time longer than one measured draw; the idle time already excludes a blocking swap's
  wait. A suspension within two seconds of a restoration doubles the next hold, up to 32
  seconds; a clean probation resets it. Holds, probation and the miss window count eligible
  time only: unfocused, paused, capture, stepping, probing, locked and boundary intervals break
  the headroom streak and do not age it, while suspension and backoff persist across them. The
  policy never writes configuration. It resets when interpolation is turned off, the region,
  cap or panel class changes, or the output identity or advertised refresh changes at a fixed
  cap. Screenshots, capture and stepping still draw their exact pictures.
  `TestLiveFrameLoadShedding` holds same-load timelines, including blocking-swap and
  host-transition cases.
- **Alpha.** `observePhase` runs after service work, immediately before the draw. It observes the
  clock without reserving services. When a whole tick is due or scheduling discarded wall time,
  host phase is unavailable. Ordinary interpolation falls back to latest. Once latest has been
  shown, optional redraws of that pair wait for the next service. If a tick became due during
  work, its deadline is already past. Following a stall reset, the next tick is due one full
  period after the reset.
- **Fractional Game Speed.** The native tick remainder advances only with admitted services. Paced
  zero-tick services keep the native pair. A window picture can use that remainder on its own or
  add available host phase on a high-refresh `Exact` cadence. The required picture after a stall
  reset uses just the native remainder. Discarded wall time never enters the Game Speed accumulator.
- **VRR.** `DisplayOutput` makes no VRR claim today. When it can, a qualified VRR display selects
  tick-gated latest without changing these interfaces.

### What deliberately does not happen

- The history never reads the prepared table, the camera copy words, or `Tables` timing, and never
  enters `RewindRegistry`.
- No producer runs per picture, and the gameplay camera is never moved for a draw.
- No image crossfade, no extrapolation, no VDP emulation.

## Synthesis decision

Two candidates were sketched independently: Opus (`/tmp/arena-interp/candidate-opus`) and Sol
(`/tmp/arena-interp/candidate-sol`). The cross-judge (Sol, the only other-family route available,
so it judged its own candidate) scored Sol 23/30 and Opus 17/30 and recommended Sol. The Opus runner
saw the picker rubric while listing the directory and reported it. The coordinator chose **Opus as
the base**, against the judge, because:

- Sol's fail-closed continuity makes every object tick-stepped until its motion family is certified.
  Moving objects keep the judder the feature exists to remove, and the judge named certifying every
  position writer as Sol's riskiest assumption.
- Sol's float raster mode, float scroll uploads and per-family `ScrollMotion` adapters are a
  programme across every zone of three games, not a modest series of commits.
- Opus's alpha-1 bit-exact anchor and single integer camera delta give one strong, cheap oracle for
  terrain, priority and sprite alignment.

Grafted from Sol:

1. Identity and collection camera in a sidecar keyed to the frame, frozen at preparation, selected
   by publication, dropped on restore; native frames and rewind payloads unchanged; zero feature-off
   cost.
2. The sealed `LivePictureRequest` (`CaptureLatest | Window(selection)`), so capture cannot be
   paired with a blend, plus the screenshot barrier.
3. A fresh post-work `observePhase` returning `Unavailable` under debt, instead of predicting the
   next swap and clamping alpha to 1.
4. Explicit relocation cuts (`MotionCut`) at known relocation owners, bound to the publishing
   generation, on top of the bounds. The owner bound is relabelled a presentation tolerance.
5. Interpolation-usable displays lock only at interval 1, so 120/240 Hz panels blend instead of
   repeating each tick.

Also adopted from the judge: the collection camera is the render-copy projection origin in both
axes, and an exact barrier marks the pair presented-latest so no picture steps backward.

Rejected from Sol: certification-gated continuity, float terrain rendering (deferred, see open
questions), and per-family temporal scroll adapters (version 1 uses per-line lerp with whole-layer
snap). Rejected from Opus: `Motion` inside native `Frame`/`Tile`, swap-return phase prediction, and
always-on identity collection.

## Tradeoffs accepted

- We accept whole-native-pixel steps in exchange for bit-exact latest pictures and aligned priority
  composition; slow pans of one pixel per tick gain little.
- We accept a one-tick slide for an unannounced relocation below the owner tolerance in exchange
  for smooth motion on every ordinary object without per-family certification.
- We accept exact window pictures while recording and for screenshots in exchange for keeping the
  capture/window reuse and recordings equal to what was seen.
- We accept that pieces a parent draws at per-tick offsets (chains, boss sub-sprites) move
  discretely relative to their smoothly moving anchor, rather than matching tiles across animation
  frames.
- We accept a one-pixel background band-edge artifact for one refresh when a line selector moves,
  in exchange for not writing a scroll adapter per zone.
- We accept `(1 - alpha)` of a tick of added latency on top of S3K's native publication lag.

## Alternatives considered

- **Previous-position fields on objects, producers re-run per picture.** The classic engine shape;
  it lost because it re-runs ~1,261 producers per refresh under moved gameplay state, which draw
  purity forbids.
- **Camera-only interpolation.** The followed player would jitter against the screen.
- **Interpolating published→prepared on S3K.** No added latency, but it shows the next VBlank's
  table early and erases native lag frames.
- **Certified continuity with float rendering (Sol).** Stronger discontinuity guarantees, but most
  motion stays stepped and the scope is per zone family.
- **World-space scene graph rebuilt from two simulation snapshots.** Clean for new code, but it
  replaces the native SAT pipeline and gives agents a second presentation model.
- **Image crossfade or optical flow.** Cannot keep current art, priority or occlusion.

## Open questions and risks

- Should enabling interpolation raise the FPS limit automatically? At the default 60 it does nothing.
- Is whole-pixel stepping enough on large windows, or is fractional rendering worth its shader and
  upload work later?
- Is an S1/S2 picture drawn through a captured `LevelScrollPresentation` pixel-identical to today's
  live-accessor draw in every zone? A mismatch is a capture bug, never a zone carve-out.
- Which owner declares bonus stages unsupported?
- What does the S1/S2 per-service capture cost in high-object scenes? Measure before claiming it.
- Do compositors that return swaps out of phase with scan-out make the CPU-submission alpha visibly
  uneven? Real-display qualification is a user step.

## Next implementation step

Add `LivePictureRequest`, `observePhase` and the `Exact`-only selection and wake, with fake-clock
tests proving services are identical with interpolation on or off.

## Implementation units

1. **Runtime and setting** (lane `runtime`): `LivePictureRequest`, `observePhase`,
   `Owner.draw(LivePictureRequest)`, usable-interpolation selection, render-deadline wake, interval-1
   lock rule, `display.interpolation` (catalog, YAML, i18n, `CONFIGURATION.md`, candidate pin). Engine
   accepts the request and draws latest for every picture until unit 3 wires it. Tests:
   `TestLiveFrameRuntime`, `TestFixedSimulationScheduler`, configuration round-trip.
2. **Level presentation** (lane `level`): `PictureSelection`, `LevelMotionAccess`, identity stamping
   and SAT carriage, `MotionPacket` sidecar, `LevelMotionHistory`, pure blend math, adoption in
   `LevelRenderer`, the flush offset, invalidation and cuts, `@CameraRelativeDraw` and its guard.
   Tests: ROM-free math and propagation tests; ROM-backed EGL pixel tests in S1 GHZ1, S2 EHZ1, S3K
   AIZ1 (alpha-1 anchor, followed player fixed, repeated draws pure, restore/reload/load snap, lag
   hold, unsupported scenes exact).

   #### Implementation notes (level)

   `LevelScrollPresentation.forCinematicCamera` normally rebuilds arena-mask geometry from raw
   bounds. Motion uses its mask-taking overload with the current tick's opacity sample, projected
   with the camera, so interpolation cannot advance or discard the native mask fade. Zero motion
   returns the current scroll presentation directly.

   Motion ownership is resolved centrally. A bound `PowerUpObject` shares its player's roster
   identity, incarnation and centre anchor, including shields and stars with null spawns. Other
   objects follow their native centre only with a non-null spawn or cached overrides of both
   position getters. Nonspatial objects carry no identity or anchor and receive WORLD camera
   compensation; `@CameraRelativeDraw(SCREEN_POSITION)` instead carries an anchor-free SCREEN tag.
   No default position getter is called on a null spawn. The guard derives null-spawn classes and
   concrete descendants from compiled constructor/source inventory, including insta-shield.

   Graphics carries opaque owner keys; `LevelMotionOwners` resolves object and player identities.
   Forced camera centering increments a camera-local presentation serial, sampled into each
   picture's metadata at collection. A changed serial rejects pairing at publication without a
   camera-to-level dependency or an added `Camera` mod API member.

   Player attachment draw bridges also stamp the player owner during collection, including the
   no-mutator `drawCommands` fast path. A shield can inherit the null `boundPlayer()` default;
   ownership must follow the semantic player supplied to its actual draw bridge, not depend on
   a mocked resolver binding or the outer object dispatcher. Body, appendage, shields,
   insta-shield, invincibility and super/hyper effects use the same player anchor on those paths.

   Special effects run outside the collected SAT and may use physical or secondary cameras.
   `SpecialRenderMotionPolicy` is an engine-internal, read-only declaration checked both when
   observing a service and when adopting a picture. A secondary-camera effect implements it and
   refuses blending while its overlay is active. AIZ's curtain and battleship do so. The active
   battleship keeps the entire scene exact, including the strip, overlay-owned propellers and
   attached bombs, until a secondary-camera presentation model exists. Leaving an exact scene
   primes fresh history. Effects without a declaration keep blending. Requiring every effect to
   opt in was rejected: registration lasts for the whole act, so it would have turned
   interpolation off throughout Hydrocity, Casino Night, Aquatic Ruin, Sandopolis and others.

3. **Integration** (lead): Engine wiring of `observeService` and `present`, exact-consumer guard,
   docs and changelog, cost measurement, change-based smoke.

## AIZ background continuity follow-up (2026-11-16)

The initial same-screen-row background comparison rejected 105 of 180 published
pairs in a positioned AIZ1 pan: 60 horizontal steps followed by 60 descending and
60 ascending steps (X +4, Y +/-2). A row crossing into another deformation band
looked like a horizontal jump exceeding the 16-pixel presentation tolerance.

When camera Y changes and a previous immutable projection phase is available,
compose that previous phase at its original camera X and the current camera Y.
Compare its horizontal words against the current raster. This compares the same
band selection while retaining each phase's native horizontal motion and clock.
It runs during pair construction, never per draw, and does not advance native
handlers or change gameplay. Native scroll dispatch retains the immutable phase
while live interpolation is active, without enabling directed-scene descriptor or
column capture; with interpolation off the existing no-capture path remains. Period, topology, residency and motion bounds still
reject unsafe pairs; phases without projection support retain the old fallback.
The current raster's discrete band selection remains authoritative. Integer
rounding and the documented band-edge/slow-pan limitations remain in scope as
limitations, not solved by this correction.

`TestLevelMotionPixels.aizBackgroundContinuityProbe` is a ROM-backed positioned
320px scroll-publication check, not a cold gameplay route or native-pixel parity
certificate. Existing pixel tests retain repeated-draw, exact-frame, lag and
restore coverage for S1 GHZ1, S2 EHZ1 and S3K AIZ1.

### Verification and inherited failures

Base: `89820f78e8baca0a2301ae4e13841186a9a2cb97` (`origin/develop` at task start).
The AIZ probe changes from 105/180 rejected pairs on that base to 0/180.

Commands used Java 25, `-Dmse=off`, the Maven queue and surfaceless EGL:

- `LUA_BIN=/usr/bin/lua5.4 python3 tools/testing/run_categories.py --base 89820f78e8 --workers 2 --headless-gl surfaceless-egl --run`:
  4,963 candidates, 100 ordinary batches, 40,364 ordinary tests; 36 failures,
  4 errors, 562 skips (559 allowed, three display-dependent unclassified skips).
  Guards: 860 tests, no failures/errors/skips. Final **VERDICT FAILED**.
  Ordinary execution: 1,988.51 seconds; guards: 193.78 seconds. Queue waits
  were separate and intermittent; this is bounded smoke, not full-suite validation.
- A detached worktree at the base reran the same failing methods from all 20
  affected classes: 38 original failure/error identities reproduced. The two
  additional errors were null-renderer fixtures and were corrected with an
  inactive-motion null guard.
- Final queued focused run with `DISPLAY` and `WAYLAND_DISPLAY` unset selected
  those affected methods, `TestLevelMotion*`, the four required S3K keep-green
  classes and `TestTestReelExtension`: 187 tests, 29 failures, two errors, no skips.
  All 31 remaining identities and assertions match the baseline (ignoring only
  object addresses and set print order); there are no new/worsened failures.
  The seven display-precondition failures passed under the corrected environment;
  all six reel cases executed, resolving the three earlier unclassified skips.
  All seven motion pixel cases, both null-renderer regressions and required S3K
  keep-green classes pass. No broad green verdict or whole-route parity is claimed.

Remaining baseline failure identities (grouped by class):

- `TestAizCollectorPublicRewind`: `publicIntroBeforeInitRoundTripsWithoutACollector(boolean)[1]`; `publicIntroBeforeInitRoundTripsWithoutACollector(boolean)[2]`.
- `TestDezIncomingFinalRouteCapture`: `incomingFinalFightRestoresAndReplaysEveryPhase(int)[1]`; `incomingFinalFightRestoresAndReplaysEveryPhase(int)[2]`.
- `TestIcz2ColdCubeBridgeRoute`: `coldSonicShattersThePlacedCubePressesButton2AndCrossesTheFallingBridgeWithWorldReplay`.
- `TestLrzSszCheckpointRoutes`: `ordinarySszOpeningPhysicallySavesTheFirstAuthoredPost`.
- `TestPrivateLobbyScreenRendering`: `actualLobbyAndFullTextPixelsSupportMultipleReadablePages`.
- `TestS3kCnz1MinibossCompletionEdge`: `placedMinibossOrdinaryHitsDriveDefeatResultsAndReleasedCnz2(Row)[2]`; `placedMinibossOrdinaryHitsDriveDefeatResultsAndReleasedCnz2(Row)[4]`; `recordedOrdinaryInputReplaysAndRewindsEveryEdgeBoundaryTwice(Row)[2]`; `recordedOrdinaryInputReplaysAndRewindsEveryEdgeBoundaryTwice(Row)[4]`; `truncatedAfterApproachNeverCompletesTheEdge`.
- `TestS3kCompleteRunReferenceProducer`: `fixedProducerRejectsEveryMismatchedTypedRequestBeforePublication`.
- `TestS3kFreshLevelRngState`: `actualFreshBoundaryClearsRngAndTheRegisteredWorldRestoresIt(int, int)[2]`.
- `TestS3kIcz1PhysicalLowerPlatformReplay`: `nativeSonicContactsAndRidesTheLowerPieceWithTwoFreshWorldReplays`.
- `TestS3kMhzAct2AuthoredRoute`: `incomingRoutesCompleteActTwoWithLiveRewindBoundaries(String, int)[1]`; `incomingRoutesCompleteActTwoWithLiveRewindBoundaries(String, int)[2]`; `incomingRoutesCompleteActTwoWithLiveRewindBoundaries(String, int)[3]`.
- `TestS3kMhzAct2EntryHeadless`: `coldEntryPressesLiftsAndReleasesNativeTeamWithReplay(WidescreenAspect, String, String)[12]`.
- `TestS3kMhzAuthoredRoute`: `freshSonicCompletesActOneAndReplaysItsLiveInteractions`.
- `TestS3kMhzTailsAuthoredRoute`: `freshTailsCompletesActOneAndReplaysItsLiveInteractions`.
- `TestS3kMhzTeamAuthoredRoute`: `nativePairCompletesActOneAndReplaysItsLiveInteractions`.
- `TestS3kMhzWideAuthoredRoute`: `wideSonicCompletesActOneAndReplaysItsLiveInteractions`.
- `TestThreeIslandsScene`: `tailsJoinsInTheFieldAndTheTravellingShopReturnsToTheSameSpot`; `aSonic1ZonePlaysItsOwnRomSongWithoutPlaceholderSwitches`; `startupIsPlayableAndArrivalDialogueAndRestStayInTheField`; `greenHillMysteriesUseRealInteractionsAndPersistThroughContinue`; `physicalTrailsConnectFieldsAndBattleUsesTheEncounterField`; `allStoryLandmarksHavePlayableInteriorsWithIndependentGatesSavesAndRewards`; `travellerDialogueWaitsForTheDiscoveryOrRescueItDescribes`; `explorationUsesTwoAxesAndStoryDiscoveriesPersistAcrossContinue`.

## Review follow-up after PR 345 (2026-11-16)

Host `prepareService` installs motion capture intent before native advancement;
`observeService` retains the post-service observation contract. Parallax no longer
reads `LevelRenderer.motionPackets.active`. Capture intent survives picture-history
invalidation; disabled/unsupported handlers do not construct a motion projection.
A phase must retain immutable inputs before the following service is known: it
cannot safely be captured retroactively only when the next camera Y changes.
Eligible handlers still incur this bounded snapshot cost; no allocation benchmark
or claim that the cost is eliminated is made. Descriptor/column ownership capture
remains director-only. The off path retains no motion phase after scroll dispatch.

Aligned background line and column arrays are now retained with horizontal rows;
incompatible projected array topology snaps the background. Scalar background Y
still supplies vertical displacement independently. `TestLevelMotionPair` checks
explicit deltas and midpoint values for all three arrays and rejects a frozen
negative control. Additional cases check the last row of both 224- and 448-row
rasters. The AIZ probe checks the known band-11 midpoint (0 to -2 gives -1),
actual moving pictures, and the first resumed dispatch's captured phase. Its
rejection diagnostic no longer reports misleading unaligned deltas.

Review claims were checked rather than adopted wholesale:

- HCZ and LBZ currently publish null background vertical line/column arrays, so
  they do not themselves reproduce the discarded-array defect. They remain
  valuable mode/band coverage targets.
- Camera cuts mark continuity and do not themselves clear the active flag. The
  ordering dependency on enabling/resuming interpolation was real and is removed
  by the pre-service host intent.
- Phase sampling occurs in `LevelMotionPair.between` during service observation,
  not drawing. The cited "Missing LBZ launch frame" is a restore decoder check;
  valid launch phase capture checks its immutable dispatch separately. No
  recoverable sampler exception was demonstrated. Programming errors continue to
  propagate through the existing engine fault boundary; no broad exception
  swallowing fallback is added (see implementation pitfalls).
- Motion sampling requests the captured horizontal raster length, not viewport
  metadata height. Tall rasters are explicitly checked; this is not a general
  tall-viewport visual certification.
- Current-generation shake remains discrete by the original presentation
  contract, keeping foreground, masks, sprites and background composition aligned.
  Smoothing shake independently would be a separate behaviour change.

HCZ and CD temporal validation is delegated only after this candidate's focused
checks. No additional zone parity is claimed by the shared pair tests.

Initial focused verification of this review follow-up: 187 tests pass, no skips,
using Java 25 and queued Maven with `-Dmse=off`, display variables unset and
`-Dopenggf.headless.gl=surfaceless-egl`. Selection: `TestLevelMotion*`,
`TestSonic1StomperDoorRewindOwnership`, `TestNativeCompetitionParticipantDispatch`,
`TestSonic3kScrollProjection`, `TestS3kAdditionalScrollProjection`, and the four
required S3K keep-green classes. The new aligned-array regression failed on the
merged base before implementation. HCZ/CD validation and rendering/common smoke
plus guards are subsequent bounded checks, not claimed by this initial result.

### HCZ/CD validation results

Sol medium workers added `TestHczMotionContinuity` (12 ROM-backed cases) and
`TestCdMotionContinuity` (11 logic cases), each passing without skips in its
isolated checkout. HCZ checks exact amounts, negative controls, both-act bands,
held publications, wall-plane shake, completion and an expected mode snap; it
uses typed publications and does not establish event lifecycle/history/rewind
integration or rendered pixels. HCZ1/2 route matrices retain those gaps.

CD validation corrects the earlier static audit: all seven ordinary CD handlers
are excluded by the module's motion-profile gate. Their lack of projection
phases is therefore a future-enablement gap, not a reproduced user-visible bug.
The four PPZ periods have exact native vertical-pan and frozen-raster restoration
checks. Six other handlers' runtime amounts, disc/native-reference output and
transitions remain outside these tests. No new zone production fix was needed.

The lead rendering/common smoke command was:
`env -u DISPLAY -u WAYLAND_DISPLAY LUA_BIN=/usr/bin/lua5.4 python3 tools/testing/run_categories.py --category rendering --guards --workers 2 --headless-gl surfaceless-egl --run`.
At candidate `c21c0128e9`, it selected 757/4963 classes and completed 16 ordinary
batches: 5,418 tests, one failure, no errors, seven policy-allowed skips, no
unexplained skips. All 860 guard tests passed without skips. Final **VERDICT
FAILED**: 6,278 total tests, one failure, seven allowed skips. This is bounded
rendering/common smoke, not a whole-repository or full-suite pass. Ordinary
execution was 250.74 seconds and guards 195.15 seconds; queue waits are separate.
The failure is `TestPrivateLobbyScreenRendering.actualLobbyAndFullTextPixelsSupportMultipleReadablePages`
("Right reaches new full-text pixels", expected false, actual true); it reproduces on the exact base `144f3fa28a` with the same test identity and
assertion (one test, one failure, no skips). There are no new/worsened failures
in the bounded selection. The original failed verdict is retained, not relabelled
green.

After integrating both workers' commits, the lead reran
`env -u DISPLAY -u WAYLAND_DISPLAY LUA_BIN=/usr/bin/lua5.4 python3 tools/testing/maven_queue.py -Dmse=off -Dopenggf.headless.gl=surfaceless-egl -Dtest=TestCdMotionContinuity,TestHczMotionContinuity test`:
23 passed, no failures/errors/skips. Execution took 35.834 seconds, separate from
queue wait. The 187 earlier focused tests and 860 guards also pass. No whole-route
or full-suite result is inferred from these checks.

## Sonic CD interpolation enablement (2026-11-16)

The initial CD audit found an existing exclusion; the requested delivery now
removes it. `SonicCdLevelInitProfile` opts into `LevelMotionPresentation` only with
projection support implemented for PPZ, CCZ, QQZ, WWZ, SSZ, MMZ and TTZ. Each phase
captures native scroll state and required disc-backed tables/external facts, then
composes camera-selected bands on private scratch without UpdateScroll, cloud or
water advancement, live dependency reads during sampling, swap callbacks or
mutation of gameplay owners. QQZ/WWZ reuse factored native camera arithmetic;
TTZ retains the published water/deformation phase in rewind state. Native
224-row output is retained for extended presentation sampling, without a second
native dispatch. Native assets continue to come from the user's disc pipeline.

Capture freezes the common native scroll-lock/dead gate: a held phase preserves
background registers and words even if sampling occurs after release. A real
PPZ test first failed with background Y 1818 projected to 1834 during a frozen
hold; all seven handlers now use the shared held phase for that native gate.
These are semantic guards, not frame/fixture keys. Ordinary period/load changes
retain existing history invalidation and scroll period/topology/step guards.
Exhaustive swap/wrap and time-travel/load lifecycle certification remains open.

`TestCdLiveMotionPixels` deliberately starts from each native Act 1 Present view
rather than placing a camera in empty scenery. A first probe at arbitrary camera
($0300,$0100) could not distinguish a followed player from a stationary background;
the real-view pixel witness and exact-pan control remove that false witness.
The test checks positive live eligibility, zero-motion exact pixels, midpoint
scroll amounts and actual pictures, repeated render-only draws, exact output
after blending, deep equality of native scroll state, unchanged player/frame and
held-gate capture independent of later gate release. A profile-disabled negative
run failed both eligibility checks before enabling the marker. `TestCdMotionContinuity`
now asserts provider support/positive eligibility and a non-capable negative
profile, replacing the former exclusion pin.

Initial combined verification: 54 tests pass without skips, including eight live
eligibility/pixel cases (one capability check plus seven disc-backed zones), 11
provider/PPZ-semantic cases and all seven handlers' phase cases. Commands use
queued Maven, Java 25, `-Dmse=off`, display variables unset and surfaceless EGL.
The disc-backed method has a specific optional-disc skip rule and is required
when the USA disc is supplied. Composition coverage is broader than the seven
Act 1 Present pixel views; neither certifies native pixel parity or new routes.
Whole-pixel stepping and discrete shake remain the shared presentation contract.

### CD delivery verification

At Java implementation `26c0c02a02` (same Java as the final policy/docs follow-up),
the queued regression selection passed 215 tests without skips: all new frozen
phase/live-picture/eligibility cases, existing PPZ/CCZ/QQZ/WWZ/MMZ/SSZ scroll-stage
checks and all-payload loading, shared motion/HCZ tests and the required S3K
keep-green classes. The exact selector was
`Test*FrozenProjection*,Test*ImmutableScrollPhase,TestCd*Motion*,TestLevelMotion*,TestHczMotionContinuity,TestPpzPeriodsScroll,TestCczStagesScroll,TestQqzPeriodsScroll,TestQqzScrollPrograms,TestWwzStagesScroll,TestMmzStagesScroll,TestSszStagesScroll,TestSszScrollHandler,TestCdStageLoaderAllPayloads,TestS3kAiz1SkipHeadless,TestSonic3kLevelLoading,TestSonic3kBootstrapResolver,TestSonic3kDecodingUtils`.
It ran through `maven_queue.py -Dmse=off -Dopenggf.headless.gl=surfaceless-egl`
with display variables unset and `LUA_BIN=/usr/bin/lua5.4` (90 seconds Maven execution,
separate from admission wait).

The subsequent rendering/common category run selected 757/4973 classes and
completed all 16 ordinary batches: 5,418 tests, one failure, no errors and seven
allowed skips; 860 guards passed without skips. Final **VERDICT FAILED**:
6,278 tests, one failure and seven allowed skips, no unexplained skips. The sole
failure remains `TestPrivateLobbyScreenRendering.actualLobbyAndFullTextPixelsSupportMultipleReadablePages`,
with the same expected-false/actual-true assertion previously reproduced on the
exact PR base. No new/worsened failure was observed in this bounded selection.
Ordinary execution: 241.37 seconds; guards: 166.57 seconds. This does not replace
full-suite, native pixel or route/warp certification.

The final policy follow-up declares all 40 new optional-disc identities explicitly
(33 composition cases and seven live pixel cases), with source evidence checked.
A generated classifier contract accepts all 40 only when the disc is absent and
rejects all 40 as required skips when it is supplied; no unknown/undeclared/stale
cases occur. The classifier's 21 Python unit cases pass with one existing optional
preserved-report-fixture skip. The rule-count pin is updated to 1042. No Java
source changes followed the successful regression and guard runs.
