# Engine map

On-demand reference for how the runtime is organised. `AGENTS.md` keeps
only the load-bearing rules and gotchas; this file holds the structural detail you
need when you are actually working inside one of these subsystems.

Companion references:

- [Object implementation reference](object-implementation-reference.md) — objects, badniks, art loading, constants.
- [Headless testing](../guide/contributing/headless-testing.md) — `HeadlessTestRunner` setup and test infrastructure.
- [Per-game rule placement](per-game-rule-placement.md) — where a per-game behavioural difference belongs.
- [AGENTS_S3K.md](../../AGENTS_S3K.md) — Sonic 3&K specifics.

## Contents

- [Reimplementation boundary](#reimplementation-boundary)
- [Entry point and packages](#entry-point-and-packages)
- [Two-tier service architecture](#two-tier-service-architecture)
- [Session ownership](#session-ownership)
- [Level editor](#level-editor)
- [Runtime-shared framework stack](#runtime-shared-framework-stack)
- [LevelManager decomposition](#levelmanager-decomposition)
- [MutableLevel](#mutablelevel)
- [Consolidated subsystems](#consolidated-subsystems)
- [Multi-game support](#multi-game-support)
- [Per-game physics framework](#per-game-physics-framework)
- [Unified level event framework](#unified-level-event-framework)
- [Multi-sidekick system](#multi-sidekick-system)
- [Rewind framework](#rewind-framework)
- [Level resource overlay system](#level-resource-overlay-system)
- [Virtual pattern ID system](#virtual-pattern-id-system)
- [Data select and save system](#data-select-and-save-system)
- [Special stages](#special-stages)
- [Audio engine](#audio-engine)
- [Configuration and startup](#configuration-and-startup)
- [Tooling](#tooling)

## Reimplementation boundary

OpenGGF reproduces shipped game behaviour through its own engine. Accuracy work
implements the game's algorithms, state transitions, update order and observable
output directly from ROM and disassembly evidence. It must not grow a console
hardware emulator to obtain that behaviour.

Do not introduce CPU instruction execution, instruction/cycle timing models,
virtual VDP beam/status polling, or hardware register/bus protocols as an accuracy
strategy. Hardware-facing game routines need explicit engine operations for their
game effects. For example, a startup video-standard check should use the engine's
resolved video-standard semantics where relevant; reproducing a 68000 polling
loop or manufacturing its measured counter is outside scope. An unsupported
effect must remain explicit instead of acquiring a fabricated completion receipt.

ROM-shaped data and game state remain useful: raw palette words, tile and sprite
formats, game-visible frame counters, fade arithmetic, decompression queues and
rewind state can belong to the reimplementation. Engine rendering and asset
scheduling can consume them directly. Their presence does not require emulated
VDP execution, a virtual bus transaction or a physical-peripheral return chain
before ordinary loading or gameplay may proceed. Preserve actual game-level
ordering and resource ownership without inventing hardware prerequisites.

The Sega CD rotation and scaling operation in
[`CdStampGraphics`](../../src/main/java/com/openggf/game/soniccd/device/CdStampGraphics.java)
is rendering. Like the engine renderer that reproduces VDP output, it computes
output pixels directly from its inputs. `CdStampFloor` uses those pixels for the
special-stage floor and `CdTitleClouds` uses them for the title clouds. The pixel
kernel has no CPU, cycle timing, ownership or IRQ logic. Hardware scheduling,
Word RAM ownership, busy/IRQ ordering and cycle costs are outside scope.

Specific sound-hardware synthesis is the narrow exception. The permitted chips
are the YM2612, the PSG and the Sega CD Ricoh RF5C164 PCM chip
([`CdPcmDevice`](../../src/main/java/com/openggf/game/soniccd/device/pcm/CdPcmDevice.java)).
This exception does not authorize CPU execution or timing simulation,
system-bus emulation or video-device simulation around audio. Ordinary
synchronization of the engine's audio producer remains a software ownership
concern.

External emulators are research and verification tools. Native reference
captures, disassembly analysis and trace comparisons remain allowed. During
gameplay, trace comparison data may only be used for comparison. The approved
[carried-state contract](designs/2026-11-03-segment-carried-run-state.md) allows
`TraceSegmentCarriedStateImport` to import authorized state once at standalone
segment entry. Run-chain continuations use the engine state they already have.
The isolated [hardware-timing contract](designs/2026-07-27-cross-game-hardware-timing-trace-contract.md)
governs recorded timing input through its dedicated port and guard. It limits
admission to readiness for matching prepared work, existing ROM loop and
interrupt semantics, and the approved hold, resume and zero-routine interrupt
scheduling of real, prepared ROM-backed initialization phases. Timing input
supplies no gameplay values, counters or decoder progress and cannot create
or select work. The same reimplementation boundary applies to timing input.
Exact synchronous live-play timing is not established by replay scheduling.

## Entry point and packages

`com.openggf.Engine` — GLFW window with a manual timing loop (`display()` → `update()` → `draw()`).
`GameLoopDebugShortcuts` owns debug modifier resolution, checkpoint teleport,
preview-position logging and special-stage completion requests. It receives the
current mode/provider and a results callback. `GameLoopSpecialStageLifecycle`
owns special entry, retained provider identity, captured results, exit latches
and special-return completion for the loop lifetime. Its private root Host reads
typed cached slots and preserves virtual provider/results-entry dispatch;
boundary admission and scoped pacing input stay in GameLoop.
`GameLoopTitleCardLifecycle` owns the lazy title binding, destination, persistent
release result and complete presentation/release sequence. Its typed live Host
preserves virtual entry/control/player/mode seams and narrow shared release effects;
Root captures update arguments only after lazy acquisition. Binding refresh,
parking and teardown retain title state; module reset clears only its cache
after Continue reset. Engine keeps its public virtual title-provider getter calls.
Binding refresh, parking and provider reset retain this owner and its state.
`GameLoopEndingSession` owns the ending provider, shared ending/standalone
transition gate, phase execution, credits-demo loading and ending-only cleanup.
Its private host adapter reads the loop's current managers as the original
choreography requires; GameLoop keeps frame admission and shared frame work.
Engine presentation continues through the virtual `GameLoop.getEndingProvider()`
boundary. Runtime rebinding and suspension retain the ending session.

`GameLoopSuspension` owns the complete suspended-game visit: admission, pending
capture readiness, saved payload, parked gameplay identity/pause, resume and
retirement. Engine retains a final alias to that same loop owner, not visit state.
Its three narrow effect groups read the current application fields at each
operation boundary. A selected effect bundle stays fixed for that operation;
loop completion/resume selects the current binding at its original handoff.
Engine keeps screen construction, framebuffer access, dimensions, common teardown
and general frame execution. MasterTitleScreen retains card/image textures, zoom
publication and input/confirmation state; SuspendedSettings retains settings policy.
The reset hook clears a saved visit before parked-state retirement, then Engine
finishes shared teardown. Application exit adds no separate suspension discard.

Running the engine needs LWJGL (OpenGL/OpenAL/GLFW bindings), already in `pom.xml`.

Package names under `src/main/java/com/openggf` are mostly self-describing. The
non-obvious placements:

| Package / class | Note |
|---|---|
| `level.objects` | Hosts the `ObjectServices` **interface** (not under `game`), the unified `ObjectManager`, shared base classes, and utility helpers |
| `game` | Game-agnostic interfaces incl. `GameServices`, `PlayableEntity`, `DamageCause`. `DataSelectProvider` lives here even though the framework is under `game.dataselect` |
| `game.profiles.*` | Canonical cross-game object behaviour profiles. New solid / touch-response / lifecycle vocabulary belongs here, adapted by `level.objects` execution code — not in game-local profile types |
| `game.zone` / `palette` / `animation` / `mutation` / `render` | Runtime-owned shared frameworks |
| `game.rewind` | Keyframes, deterministic seek/replay, generic field capture, identity ids, policy registry, compact schema capture |
| `level.scroll.compose` | Shared deform/parallax composition around `ScrollEffectComposer` |
| `audio.*` | Split across `audio` (backend), `audio.synth` (chip emulation), `audio.smps` (sequencer/loader), `audio.driver`, `audio.runtime`, `audio.rewind`, `audio.debug` |
| `audio.synth` | `PsgChip` is the sole PSG core (clean-room SN76489 written from `docs/architecture/research/audio/2026-08-29-sn76489-clean-room-spec.md`; band-limited through the LGPL `BlipDeltaBuffer`); `Ym2612Chip` is a facade over the Nuked-OPN2 port in `audio.synth.nuked`, which is the sole FM core |
| `physics` | Sensors, terrain collision, unified `CollisionSystem` |
| `tools` | Compression utilities (Kosinski, Nemesis, Saxman), `ObjectDiscoveryTool`, disassembly tools incl. `RomOffsetFinder` |
| `LevelFrameStep` | Lives at the `com.openggf` package **root**, not under `level` |

Held fade and bonus VBlank service uses the package-private
`LevelFrameStep.serviceHeldVBlank(context, frame, advanceClock)`: resource service
precedes the supplied clock; playback consumption remains caller-owned. Game
VBlank publication is once per token, while bonus lag may request several
service/clock steps under one token. Pause retains its separate first-claim
policy. See the [ownership design](designs/2026-11-03-held-vblank-ownership.md).

`RewindRecreateConstructors` owns the permitted default-argument types and
placeholder values used by the four default-argument marker interfaces. The
markers retain their own constructor prefixes and diagnostic identities.
`DplcStaticFlattener` owns plain static DPLC mapping, including S3K object art;
destination-relative mixed-bank CNZ cannon mapping remains in its S3K owner.

## Two-tier service architecture

**Tier 1 — `GameServices` (static facade).** Global access for managers, event handlers,
and other non-object code. Exposes gameplay-scoped accessors (`camera()`, `level()`,
`parallax()`, `water()`, `gameState()`, `timers()`, `sprites()`, `fade()`, `collision()`, …)
which require an active `GameplayModeContext`, plus engine globals (`rom()`, `audio()`,
`graphics()`, `configuration()`, `module()`, `debugOverlay()`, …) resolved via
`EngineServices`, plus `*OrNull()` variants. See `GameServices.java` for the full surface.

**Tier 2 — `ObjectServices` (injected per-object).** Interface at
`com.openggf.level.objects.ObjectServices`; `DefaultObjectServices` is the production
implementation backed by `GameplayModeContext` and `EngineContext`. Objects receive it via
injection at construction (ThreadLocal context set by `ObjectManager`), and reach it with
`services()` — `objectManager`, `renderManager`, `audioManager`, `camera`, `gameState`,
`zoneFeatureProvider`, plus audio shortcuts, level-transition requests, world session, RNG,
ROM, config.

Objects must never call `getInstance()`; the `TestObjectServicesMigrationGuard` scanner
enforces it, and `TestNoServicesInObjectConstructors` ensures objects don't call
`services()` during construction.

## Session ownership

An ordinary launch runs trusted mods in the game's own process. `ModExecutionHost.ordinaryRole()`
is the one switch for that default. The [isolated player](../modding/isolated-sessions.md) has its own
developer entry point and runs the [whole gameplay session in a restricted worker](../../tools/mod-isolation/README.md).
`SessionScreen` owns the player controls and package selection. `SessionLibrary`
prepares the exact bytes and grants. `SessionClient` exchanges input, pictures,
audio and bounded save snapshots over a `SessionTransport`. The player never
parses the mod's archive. A platform without a qualified launcher refuses
the session. Inside the worker, `WorkerHost` boots the ordinary `Engine`
with those packages and its own offscreen window. Selected mods share that
engine's lifetime, privileges and progress.

Gameplay state is split by lifetime across three layers in `com.openggf.game.session`:

- **`WorldSession`** — durable across editor mode swaps. Owns the active `GameModule`, its
  `GameDataSource` (ROM or bounded standalone assets), both the root and the mod-resolved
  module, the loaded `Level` (incl. `MutableLevel`), and zone/act metadata.
  Metadata setters admit engine lifecycle callers only; creators request level
  changes through services so the live manager and durable world stay aligned.
- **`GameplayModeContext`** — disposable, rebuilt on each gameplay session entry. Owns all
  gameplay-scoped managers (camera, timers, game state, fade, RNG, water, parallax,
  collision, sprites, level, …) plus the runtime-shared registries below. Provides
  `initializeFreshGameplayState()` for editor-exit counter reset.
- **`SessionManager`** — lifecycle (`openGameplaySession`, `enterEditorMode`,
  `resumeGameplayFromEditor`).

Editor entry/exit uses teardown+rebuild (no parking): the mode context is
destroyed/recreated while `WorldSession` survives, then `LevelManager.restoreInheritedLevel()`
reapplies any `MutableLevel` edits. The old `GameRuntime` / `RuntimeManager` façade is
retired — prefer explicit dependencies from `GameplayModeContext`, `GameServices`, or
`ObjectServices`. Full design:
`docs/architecture/designs/2026-04-07-runtime-ownership-migration-design.md`.

## Level editor

`com.openggf.editor.project` owns complete authored documents (`EditorProjectDocument`),
validated atomic `.ogfproject` storage, project menus and the snapshot-only
`EditorProjectRuntimeModule`. **Advanced → Editor projects** supports S1/S2/S3K
create/open/import/save/playtest/export. Authored data and history survive temporary
playtesting; native game hosts run without campaign events or stock save writes.
`FullLevelExporter` validates parser and selected native host before publication.
See the [editor guide](../guide/creating/level-editor.md) and
[completion design](designs/2026-10-14-editor-completion.md).

The legacy in-game sidecar flow remains separate:
`com.openggf.editor` + `GameMode.EDITOR`: `LevelEditorController`, `EditorInputHandler`,
`EditorMouseTransform`, `EditorHistory` (+ `commands.*` undoable strokes),
`persistence.EditorSaveManager` / `EditorSaveEnvelope` / per-version payload DTOs
(`EditorSavePayloadV1`, `EditorSavePayloadV3`, `EditorSavePayloadMigrator`,
`ObjectSpawnStateV3`, `FullLevelExporter`), and the `render` overlays. `GameMode.EDITOR` is
integrated into `Engine` and `SessionManager`.

With `debug.flags.editor` enabled in `config.yaml`, toggle into edit mode mid-play; paint
chunks with the mouse; place, move, or delete stock object and ring spawns; edit block-cell
collision modes and chunk solid-tile indices; and persist edits through the versioned
editor sidecar (historical terrain-only saves migrate on read). Keep mutations on tracked
`MutableLevel` APIs so undo/redo, rewind isolation, renderer dirtiness, and runtime
object/ring resync stay coherent. S3K sidecars are saved but runtime re-apply is
unsupported pending mutable overlay work, and trace-owned sessions refuse editor entry.
Enter/exit rides the teardown+rebuild session path above. In-mode key/mouse bindings are
hardcoded in `EditorInputHandler` — see [CONFIGURATION.md](../../CONFIGURATION.md).

## Runtime-shared framework stack

`GameplayModeContext` hosts the shared registries/controllers that normalise zone-specific
behaviour across games (reached through `GameServices` or `gameplayMode.getX()`):

| Framework | Responsibility |
|---|---|
| `ZoneRuntimeRegistry` | Typed per-zone runtime state adapters over raw event/state bytes |
| `PaletteOwnershipRegistry` | Multi-writer palette arbitration, precedence, underwater mirroring |
| `AnimatedTileChannelGraph` | Shared animated tile channels for script-driven and custom uploads |
| `ZoneLayoutMutationPipeline` | Deterministic queued/immediate live layout edits and redraw sequencing |
| `ScrollEffectComposer` | Deform/parallax composition (with `DeformationPlan`, `WaterlineBlendComposer`) |
| `SpecialRenderEffectRegistry` | Staged additional render passes layered into the normal scene |
| `AdvancedRenderModeController` | Frame-level render-mode state such as per-line/per-cell scroll overrides |

Prefer plugging into these over new zone-local registries or one-off manager state.

Two ROM-state-driven hooks that exist specifically to avoid zone carve-outs:

- **Camera honours the ROM `Fast_V_scroll_flag`.** The vertical camera-tracking cap is
  raised when the player rides a platform that sets it (e.g. the ICZ path-follow / ridden
  moving platforms). Model the flag, not the zone.
- **`ZoneRuntimeState.requiresFullWidthBgTilemap()`.** `LevelTilemapManager` consumes this
  generic default method to decide on a full-width background tilemap instead of probing
  `GameStateManager` directly (introduced when the HTZ earthquake overlay migrated into
  `SpecialRenderEffectRegistry`). Express new such needs as `ZoneRuntimeState` predicates.

## LevelManager decomposition

`LevelManager` remains the public compatibility facade and a substantial level
lifecycle/transition composition root. Extracted collaborators own bounded work,
but the manager still composes load modes and contexts, progression/checkpoint
handoffs, prepared resource adoption, seamless mutation versus reload dispatch,
synchronous ScreenEvents reload context, and frame/rewind boundary publication.
These responsibilities are retained composition authority. Preserve their ordering and partial-failure contracts
when moving behavior; put new bounded work in the collaborator that owns it:

| Class | Responsibility |
|---|---|
| `LevelManager` | Retained load/transition composition and public compatibility entry points; delegates bounded execution while preserving ordering and boundary ownership |
| `LevelTilemapManager` | Tilemap loading, chunk/block management, VRAM upload |
| `LevelRenderer` | Normal level, sprite/object, ending-background render passes |
| `LevelPlayableArtInitializer` | Player/sidekick renderer setup, DPLC bank reservation, dust/tail art |
| `LevelDirtyRegionDispatcher` | `MutableLevel` dirty-set consumption and mutation-effect dispatch |
| `LevelWaterCoordinator` | Water provider loading, dynamic water advancement, playable underwater state |
| `LevelCheckpointCoordinator` | Checkpoint/respawn state, checkpoint restore, rewind checkpoint capture |
| `LevelActTransitionExecutor` | ROM-aligned in-place act-transition reload execution and resource handoff; manager retains dispatch, synchronous context and surrounding frame/rewind boundary composition |
| `LevelLoadPreparer` | One level build running ahead of a seamless transition on a daemon thread; install and retirement join its work before the owner releases ROM resources. Games opt in through `PreparableLevelLoader` (S3K: `Sonic3k.prepareLevelBuild`/`installPreparedLevel`) |
| `LevelTilemapPrebuilder` | Builds FG/BG tilemaps for a not-yet-installed level over its own `LevelGeometry.forLevel` and `LevelLayoutLookup.blockAt`; the live manager adopts them via `adoptPrebuiltTilemaps` and `swapToPrebuiltTilemaps` |
| `LevelLostRingSpawnCoordinator` | Lost-ring scattering, deferred spawn timing and dynamic-slot reservations; resets release reservations, and its level-scoped rewind adapter restores queued owners by sprite code and reclaims external reservations after subsystem restore |
| `LevelTransitionCoordinator` | Transition request/consume and return state for acts, stages, title cards, respawns and host return, plus exact synchronous reload context; it does not execute the load |
| `LevelDebugRenderer` | Debug overlay rendering (collision, chunks, paths) |
| `LevelGeometry` *(record)* | Immutable level dimension/boundary data |
| `LevelDebugContext` *(record)* | Snapshot of debug state for rendering |

Level loading reads from the ROM through classes in `com.openggf.data`.

HCZ2's `Sonic3kHCZEvents` owns the completed camera/background/collision words,
software redraw continuation and three shake words. `HczZoneRuntimeState` exposes
them without a second capture; `SwScrlHcz` projects held views from the published
unshaken origin rather than newer camera metadata. P1, Tails and the
wall's own slot consume the preceding publication before the post-camera event.
Fresh background initialization and the completing HCZ1 reload dispatch have
separate owners. The [HCZ2 matrix](validation/levels/s3k-hcz2.md) records the
same-build payload contract and remaining route/visual obligations.

S3K endings also retain their native level owners: Sonic/Tails use `$0D01` and
Knuckles continues in `$0A01` after SSZ2. `Sonic3kEndingEvents`,
`EndingZoneRuntimeState`/`SszZoneRuntimeState` and `S3kEndingCoordinator` compose
native scene, credits and terminal/title work; the shared ending-provider session
above is not a replacement for them. See the
[native ending lifecycle decision](designs/2026-10-13-s3k-ending-lifecycle.md) and
[bounded qualification matrix](validation/levels/s3k-ending.md).

## MutableLevel

`MutableLevel` (`com.openggf.level`) provides snapshot + mutation + dirty-region tracking
for level tile data, and is the foundation for the level editor. Undo/redo uses
`Block.saveState()` / `restoreState()`. Dirty regions are processed per-frame by
`LevelFrameStep.processDirtyRegions()`.

**Copy-on-write snapshot epoch:** `AbstractLevel.snapshotEpoch` + `cowEnsureWritable` clone
`Block.chunkDescs` / `Chunk.patternDescs` / `Map.data` on first write per epoch so rewind
snapshots stay isolated from later live edits. Integrated through
`DirectLevelMutationSurface.setBlockInMap`.

**Routing rule (enforced):** gameplay-path tile edits (code under `game/sonic1|2|3k`,
`level/objects`) must route through `ZoneLayoutMutationPipeline` / a `LevelMutationSurface`
— never a direct `getMap().setValue(...)`. `TestNoDirectMapMutationsInGameplay` enforces
this; editor commands and initial layout decoders (e.g. `Sonic3kLevel`) are exempt.

## Consolidated subsystems

- **`ObjectManager`** coordinates placement, touch responses and plane switching.
  `ObjectSolidContactController` applies riding/landing/ceiling/side collision;
  package-private `level.objects.SolidContactMemory` owns rides, bits and frame
  history beside its sole runtime caller, `ObjectSolidContactController`. The
  immutable saved form remains `ObjectManagerSnapshot.SolidContactState`.
  `ObjectPopulation` owns membership/identity; `ObjectRewindLifecycle` owns actor
  capture, construction-family adoption and reconstruction. The manager injects
  `ObjectServices` at construction.
- **`RingManager`** inner classes: `RingPlacement` (collection state, sparkle, spawning),
  `RingRenderer` (cached pattern rendering), `LostRingPool` (lost ring physics).
- **`PlayableSpriteController`** (`sprites.playable`) coordinates `DrowningController`
  (same package) and three managers in `sprites.managers`: `PlayableSpriteMovement`
  (physics), `PlayableSpriteAnimation` (animation state), `SpindashDustController`.
- **`CollisionSystem`** (`com.openggf.physics`) orchestrates collision in phases: terrain
  probes via `TerrainCollisionManager` → solid object resolution via
  `ObjectSolidContactController` → post-resolution ground mode / headroom checks. Supports
  trace recording via `CollisionTrace` (`RecordingCollisionTrace` / `NoOpCollisionTrace`).
- **`UiRenderPipeline`** (`graphics.pipeline`) enforces render order: Scene → HUD overlay →
  Fade pass. `Engine.display()` drives screen transitions through it. `RenderOrderRecorder`
  is available for tests.
- **`Sonic2LevelAnimationManager`** implements both `AnimatedPatternManager` and
  `AnimatedPaletteManager` via `Sonic2PatternAnimator` (uses `AniPlcParser` /
  `AniPlcScriptState`) and `Sonic2PaletteCycler`.
- **`CNZBumperManager`** unifies placement windowing and ROM-accurate bounce physics for
  all 6 bumper types.

## Multi-game support

Game-specific behaviour is isolated behind `GameModule`. `GameModuleRegistry` holds the
current module; `RomDetectionService` auto-detects the ROM type.

| Class / interface | Purpose |
|---|---|
| `GameModule` | Central interface defining all game-specific providers |
| `GameModuleRegistry` | Singleton holding the current game module |
| `RomDetectionService` | Auto-detects ROM type and sets the module |
| `RomDetector` | Per-game ROM detection logic |
| `ZoneRegistry` | Zone/level metadata (names, act counts, start positions) |
| `ObjectRegistry` | Object creation factories and ID mappings |
| `SpecialStageProvider` | Chaos Emerald special stage logic |
| `BonusStageProvider` | Checkpoint bonus stage logic (S3K) |
| `ScrollHandlerProvider` | Per-zone parallax scroll handlers |
| `ZoneFeatureProvider` | Zone-specific mechanics (CNZ bumpers, water) |
| `RomOffsetProvider` | Type-safe ROM address access |

`Sonic1GameModule`, `Sonic2GameModule`, and `Sonic3kGameModule` are all merged and
functional; `SonicCdGameModule` is in development on `develop` (see
[Sonic CD](#sonic-cd-module-and-shared-seams)). See `GameModule.java` for the
authoritative provider list.

**Adding a new game:** create the `GameModule` implementation and a `RomDetector`,
implement the required providers, register the detector in
`RomDetectionService.registerBuiltInDetectors()`, and add a `GameProfile` factory method in
`RomOffsetFinder.GameProfile`.

### Sonic CD module and shared seams

`game/soniccd` is one ordinary `GameModule` (`GameId.SCD`, code `scd`) with no
cartridge ROM and no `RomDetector`: `createGame(GameDataSource)` takes a
`CdDiscDataSource` over the user's USA disc image (`data/cd`: the `DiscImage`
interface with `CueDiscImage` and the CHD v5 reader `ChdDiscImage`, whose pure-Java
codecs live in `data/cd/chd`; `DiscTrack`, `Iso9660FileSystem`). The master title lists it from `roms.soniccd`
(`game.launch.HostedMediaLaunch`); tests, trace replay and the capture tools open
the disc through `HostedGameMedia`.
Each of the 70 stage programs carries its own copy of the level engine;
`CdStageLoader` reads one into the shared level model, keyed by
`stage-catalogue.tsv` (generated by `tools/soniccd/stage_catalogue.py`). Zone is
the `CdZone` ordinal, and the act index is 0-3 for act 1 Present, Past, Good
and Bad Future, 4-7 for act 2 and 8-9 for act 3's futures. Inside the module:

| Owner | Role |
| --- | --- |
| `player/SonicCdRules` | `GameRules` built from Sonic 1's records with each routine difference |
| `player/SonicCdPhysicsProvider`, `CdPlayerStage` | Sonic 1 profile plus `PlayerStageRoutines` (3D ramps, special chunks, per-zone player routines) |
| `zones/CdZoneFragment` per zone | Scroll, palette cycles, animated tiles, water, level events and player hooks for one zone |
| `objects/SonicCdObjectRegistry` | Resolves by stage: boss fragment on act 3, then zone, shared, common |
| `program/CdSceneCoordinator`, `CdProgramFlow` | IPX game flow; non-level programs in the `OPTIONS` host ([program contract](plans/2026-11-12-sonic-cd-programs.md)) |
| `timetravel/CdTimeTravel` | Period, warp, generator and projector state, rewind-registered |
| `special/`, `fmv/`, `ending/`, `timeattack/`, `backupram/`, `audio/` | Special stage, video player, endings, Time Attack, backup RAM, FM, CD audio and PCM |

Shared seams this module added. Each is inert for the other games; what
selects it is in the right column.

| Seam | Selected by |
| --- | --- |
| `game.internal.HostedGameMedia` | `getGameService`; capture and trace tools open non-ROM media through it |
| `game.internal.SpawnerBeforeObjectPass` | `getGameService`; the spawner runs before the object pass |
| `game.internal.StoredOrderObjectLayout` | `getGameService`; the spawner walks the layout as stored, not sorted by X |
| `game.internal.UntrackedEntriesSpawnWhileLive` | `getGameService`; a layout entry without a saved-state bit spawns again while its earlier object lives |
| `game.internal.LevelLoadSetsVIntCounter`, `LevelLoadRunsFirstIteration`, `StageLoadClearsStageRam` | `getGameService`; the load owns the object V-INT clock, runs the first main-loop iteration, and starts from cleared stage RAM |
| `game.internal.UnservicedVBlankAdmission`, `trace.timing.VIntServiceTiming{StreamLoader,Schedule,ReplayPort}`, `trace.replay.TraceVIntServiceCoordinator` | `getGameService`; trace replay only: on a row whose recording observed no V-INT entry, no V-INT is serviced (the timing contract's 2026-11-13 lost-V-INT extension). Production never models a handler overrun |
| `trace.timing.HardwareWorkKind.SCD_STAGE_LOAD`, `CD_READ_READY` | Sonic CD's `CdLoadTiming` submits them in normal play; replay cannot record or admit them (the timing contract's 2026-11-13 normal-play load kinds). `gameplay.loadTimeSimulation` selects `FAST`/`PROFILED` (measured manifest in `load-time-profiles/soniccd-v1.json`) or `NONE` |
| `game.internal.LostRingObjectId` | `getGameService`; the object ID a spilled ring carries |
| `game.internal.DurableSaveHost`, `game.launch.HostedMediaLaunch` | `getGameService`; a player's launch attaches the game's own save model |
| `game.internal.ReevaluatingSolidRules`, `level.objects.ReevaluatingSolidObject`, `ReevaluatingSolidRoutine` | `getGameService`; CD's `SolidObject` family on the shared solid owner (its push target lives in `SolidContactState`) |
| `game.internal.ObjectDrawnHud` | `getGameService`; the HUD is a level object, no overlay HUD |
| `game.internal.LoadedLevelFrameCounter` | `getGameService`; the counter a load leaves (CD: 1, its first main-loop pass runs at load) |
| `game.internal.FloorProbeNegativeHeight`, `ObjectFloorProbeBlankBlocks`, `ObjectWallProbeWidth`, `ObjectLeftWallProbeEntry`, `GroundWallCheckAngleGate` | `getGameService`; terrain probe variants, each citing both games' routines |
| `game.internal.ScoreAdditionPolicy.scoreAdded` | `getGameService` (existing seam, new callback); extra life on score |
| `game.internal.PlayerStageRoutines`, `sprites.playable.PlayerStageHooks` | the `PhysicsProvider` implementing it; one call per native call site in the player routine |
| `game.internal.PlayerLoopChunks`, `CollisionLayoutRowWindow`, `CollisionLayoutColumnWindow`, `CollisionChunkOriginReadsBlank`, `VerticalScrollWrapAtTop` | the loaded `Level` implementing it (`CdLevel`) |
| `game.internal.TitleReturningLevelSelect` | the `LevelSelectProvider` implementing it; a stage-select exit to the title |
| `audio.RomlessSmpsSource`, `audio.presentation.GamePcmContributor` | the audio profile or request service implementing it; SMPS from the disc, CD audio and PCM mixed in |
| `CameraRules.horizontalFocusWithoutDeadzone`, `playerSpeedPansHorizontalFocus`; `PlayerCapabilityRules.timedChargeMoves`, `rollEntryRaisesForwardSpeedToMinimum`; `PlayerAirMovementRules.rollJumpKeepsRollRadii`; further `PlayerAnimationRules`, `PlayerLandingRules`, `PlayerLevelBoundaryRules` components | `GameRules` record values; only `SonicCdRules` sets them |
| `level.objects.ObjectLoopSlotBudget` (existing) | a player-slot write before the pass now applies to that pass (CD's `PlaceBlock` exit when glass breaks under the player) |
| `tools.HostedTraceCapture`, `TraceCaptureStateWriter`, `SonicCdEndingCaptureTool` | `TraceCaptureTool` on a trace directory outside the catalogue; `state.csv` for every capture |
| `timer.timers.SpeedShoesTimer` hurt-turn gate (existing, one condition) | Every game: the shoes timer also skips the turn on which the player's hurt state ends (`getHurtAtFrameStart`), as Sonic CD's powerup check runs in the routine that began the frame |
| `--no-hud` on `TraceCaptureTool` and `GameplayCaptureTool` | A capture flag: no HUD in the picture; state untouched |

Two shared fixes rode with it: `GraphicsManager`/`PaletteTextureOwner` clear a
Sonic 3&K palette-upload latch at the session boundary (it affected any later
non-latching session), and `GraphicsManager.init()` drops GL ids of a
destroyed context. How the other games were checked against these seams is
in the re-host plan's Status table.

## Per-game physics framework

| Class | Purpose |
|---|---|
| `PhysicsProfile` | Immutable per-character movement constants (18 fields, subpixels where 256 = 1px) |
| `PhysicsModifiers` | Water / speed shoes multiplier rules (shared `STANDARD` across all games) |
| `CollisionModel` | Enum: `UNIFIED` (S1) vs `DUAL_PATH` (S2/S3K) |
| `PhysicsProvider` | Interface tying the above together, per game module |
| `GamePolicies` | Immutable game-wide policies from `GameModule.getPolicies()`; `rules()` is the typed `GameRules` (not physics) |

**Resolution flow:** `AbstractPlayableSprite`'s constructor calls `defineSpeeds()` (S2
fallback values) → `resolvePhysicsProfile()` queries
`GameModuleRegistry.getCurrent().getPhysicsProvider()` → profile values overwrite
fallbacks, modifiers and the module's `getPolicies().rules()` are cached → getters apply modifiers dynamically
(water / speed shoes).

**Collision model.** S1 (`UNIFIED`): single collision index, solidity bits hardcoded per
routine, no dynamic path switching. S2/S3K (`DUAL_PATH`): dual collision indices (Primary
bits 0x0C/0x0D, Secondary bits 0x0E/0x0F), per-sprite `top_solid_bit` / `lrb_solid_bit`,
plane switchers dynamically swap collision paths. `setTopSolidBit()` /
`setLrbSolidBit()` on `AbstractPlayableSprite` **silently ignore calls under `UNIFIED`**, which
makes springs and plane switchers automatic no-ops for S1.

**Adding a difference:** identify it in the disassembly with exact ROM references, choose
the smallest accurate owner per [per-game-rule-placement.md](per-game-rule-placement.md),
gate at the owning call site (preserving existing fallback behaviour when the owner is
absent in tests), and add focused tests or trace replay coverage.

Physics tests live in `src/test/java/com/openggf/game/`: `TestPhysicsProfile`,
`TestPhysicsProfileRegression`, `TestSpindashGating`, `TestCollisionModel`.

## Unified level event framework

- **`AbstractLevelEventManager`** (`game/`) — shared state machine: dual routine counters
  (`eventRoutineFg` and `eventRoutineBg`; S1/S2 use only Fg, S3K uses both), zone/act
  tracking, `initLevel()` / `update()` lifecycle, boss spawn coordination.
- **`Sonic1LevelEventManager`** (`game/sonic1/events/`) — per-zone handler classes.
- **`Sonic2LevelEventManager`** (`game/sonic2/`) — HTZ earthquake, boss arenas,
  EHZ/CPZ/ARZ/CNZ events.
- **`Sonic3kLevelEventManager`** (`game/sonic3k/`) — per-zone handlers in
  `game/sonic3k/events/`: `Sonic3kAIZEvents`, `Sonic3kCNZEvents`, `Sonic3kHCZEvents`,
  `Sonic3kICZEvents`, `Sonic3kLBZEvents`, `Sonic3kMGZEvents`, `Sonic3kMHZEvents`. Other
  zones use default/no-op behaviour until implemented.
- **`PlayerCharacter`** enum (`game/`) — `SONIC_AND_TAILS`, `SONIC_ALONE`, `TAILS_ALONE`,
  `KNUCKLES`, matching the ROM's `Player_mode` for character-specific branching.

Each `GameModule` returns its subclass via `LevelEventProvider`; call sites use
`AbstractLevelEventManager` polymorphically.

## Multi-sidekick system

The engine extends the ROM's single CPU sidekick (Tails at `$FFFFB040`) to an arbitrary
number of sidekicks via comma-separated `characters.sidekick` in `config.yaml` (e.g.
`"tails,knuckles,sonic,sonic"`). This is a novelty feature, not present in any official
game.

| Class | Purpose |
|---|---|
| `SidekickCpuController` | Per-sidekick AI state machine (INIT, SPAWNING, APPROACHING, NORMAL, PANIC); holds `leader` for daisy-chain following and `getEffectiveLeader()` for chain healing; `SidekickNormalStepDiagnosticRecorder` builds/formats scalar observations while the controller retains decisions, diagnostic snapshot storage and native ending-pose writes |
| `SidekickRespawnStrategy` | Interface for per-character respawn behaviour during APPROACHING |
| `TailsRespawnStrategy` | Flies in from above (ROM-accurate). Default strategy |
| `KnucklesRespawnStrategy` | Glides in from screen edge, drops when X-aligned or after 3s timeout |
| `SonicRespawnStrategy` | Walks/spindashes in from nearest floor at screen edge; `requiresPhysics() = true` |
| `SpriteManager.getSidekicks()` | Ordered list of all CPU-controlled sidekicks |

**Daisy chain.** Each sidekick follows the one in front via a 17-frame position/input
history delay. `getEffectiveLeader()` uses a direct CPU leader immediately once that leader
is in NORMAL — the 15-frame `isSettled()` threshold is only for healing past broken or
not-yet-normal links, never for skipping a direct NORMAL leader while its history warms. If
a middle sidekick despawns before settling, the walk continues up to the nearest settled
leader (or the main player).

**VRAM banks.** Duplicate characters (e.g. multiple Sonics) need separate DPLC pattern
banks to avoid atlas corruption. Banks are allocated at `SIDEKICK_PATTERN_BASE` (`0x38000+`)
with a global running offset; tail appendages (Obj05) for duplicate Tails use `0x39000+`.

**Implementation details that bite:**

- `reset()` must preserve `leader` — it is a structural chain relationship, not per-level
  state. Nulling it permanently breaks the sidekick.
- Strategies relying on ground speed (Sonic) must return `true` from `requiresPhysics()` so
  `SpriteManager` doesn't skip the physics pipeline during APPROACHING.
- Only sidekick[0] receives Player 2 controller input.
- Respawn uses `getEffectiveLeader()` for both condition checks and approach targeting,
  enabling parallel respawn when all sidekicks despawn simultaneously.

## Recording and playback library

`game.playback` owns one bounded artifact library, browser, and typed launch
boundary for native BK2 recordings and ROM trace segments/runs. Both live modes
already use `PlaybackDebugManager`; the browser adds no cursor or frame executor.
`UserRecordingMenu` now owns one recording's options, and `TracePlaybackFeedback`
owns loading and held diagnostics. Bare movies without bootstrap metadata remain
inspectable and cannot launch. Strict trace capture, competitive verification,
live rewind, cinematic presentation, and media output retain their semantic
owners. See the [unification design](designs/2026-10-28-unified-playback-library.md)
for the inventory, rejected alternatives, coordinate units, and trust boundaries.

## Rewind framework

Gameplay-scoped keyframe capture, deterministic seek/replay, held-rewind trace debugging,
and coverage audits: `RewindRegistry` / `RewindController` / `PlaybackController`. Coverage
spans core managers plus player, sidekick, object, ring, level, palette, parallax,
mutation, render-mode, and PLC progress state.

Restore order is part of the ownership contract. Normal adapters restore in
registration order, except that the shared RNG restores after reconstruction and
before post-restore callbacks. Objects rebuild their slot ownership before rings
reserve attracted-ring slots. Level-event state restores before the title owner,
then event extras; post-restore reconciliation runs after the entire graph. A
seamless-transition rebind moves only the replaced object and ring adapters.
Keep these dependencies at the composition root and covered by the registry and
gameplay-context ordering checks when changing registration choreography.

Movement also has explicit state boundaries: the playable-frame start captures
cross-player status, movement dispatch resets its per-tick latches, and grounded
movement retains the inertia values observed before friction and slope repel for
later animation decisions. These are ROM-visible reads of different intra-frame
states, so replacing them with a final-state read changes behavior. Keep reset,
producer and consumer together when extracting an owner; do not move writes
between phases to satisfy a class-size budget. Grounded hurt recovery belongs to
the existing `PlayableHurtRecovery` owner while its call stays after the final
recoil movement.

Automatic capture uses `GenericFieldCapturer`, `GenericRewindEligibility`,
`@RewindTransient` / `@RewindDeferred`, stable identity ids in
`com.openggf.game.rewind.identity`, and compact schema codecs/policies in
`com.openggf.game.rewind.schema` (`CompactFieldCapturer`, `RewindCodecs`,
`RewindPolicyRegistry`, `RewindSchemaRegistry`). Default non-badnik object subclasses use
compact schema-backed sidecar state when all default scalar fields have codecs. Prefer
central eligibility, codecs, and policy-registry rules over per-object annotations or
rewind overrides unless bespoke state genuinely requires it. The standalone
`RewindFieldInventoryTool` lives at `com.openggf.tools.rewind`.

**Object coverage guard.** `RewindCoverageAnalyzer` + the failing new-gap
`TestRewindCoverageGuard` (vs `src/test/resources/rewind/coverage-baseline.txt`) flag any
spawnable object lacking a recreate path, holding an uncaptured `final` scalar, or holding
an object reference not captured as a rewind id. Run `RewindFieldInventoryTool --coverage`
for the report. A new gap fails the guard — fix coverage, or add its gap key to the
baseline only for a separately justified, reviewed exception; adoption alone is
not proof that every admission of a class has a recreate path.

**Static-state guard.** `StaticStateRewindCoverageAnalyzer` +
`TestStaticStateRewindCoverageGuard` (vs
`src/test/resources/rewind/static-state-coverage-baseline.txt`) catch the "level trigger"
bug class: a global static manager (mutable state + `reset()`) consumed by gameplay objects
across frames but never registered with the rewind registry, so a backward seek leaves it
stale while the consuming objects' own instance fields roll back correctly — the MGZ
dash-trigger / trigger-platform desync and its `ButtonVineTriggerManager` / HCZ water-skim /
tunnel / breakable-bar analogs. Fix by adding a `RewindSnapshottable` adapter (see
`Sonic3kLevelTriggerStaticAdapter`) and registering it via the owning
`AbstractLevelEventManager#extraRewindAdapters()`.

## Level resource overlay system

Some zones share level resources with overlays (e.g. HTZ shares base data with EHZ, then
applies HTZ-specific pattern/block overlays). Implemented in `com.openggf.level.resources`:

- `LoadOp` — a single load operation (ROM address, compression, dest offset)
- `LevelResourcePlan` — lists of `LoadOp`s for patterns, blocks, chunks, collision
- `ResourceLoader` — loading with overlay composition (copy-on-write)
- `Sonic2LevelResourcePlans` — factory for zone-specific resource plans

To add overlay support for another zone: add ROM offsets to `Sonic2Constants`, create a
plan in `Sonic2LevelResourcePlans`, and update `getPlanForZone()`.

`PlcParser` in `level.resources` provides game-agnostic PLC parsing — see the `plc-system`
skill (cross-game) and `s3k-plc-system` (S3K specifics).

## Virtual pattern ID system

The VDP uses 11-bit pattern indices (0x000–0x7FF, 2048 tiles). The engine extends this with
a **virtual pattern ID** space so multiple subsystems can cache patterns without colliding.
`PatternAtlas` uses a tiered lookup: a flat array (`fastEntries[8192]`) for dense low IDs
(level tiles) and a `HashMap<Integer, Entry>` for sparse high IDs.

Each category claims a non-overlapping base: level tiles at `0x00000`, special stages
per-game in `0x01000`–`0x10000`, objects at `0x20000`, HUD at `0x28000`, water surface at
`0x30000`, sidekicks at `0x38000+`, title cards at `0x40000` / `0x50000`, results/credits/
special UI in the higher ranges. The owning manager class holds the authoritative
`*_PATTERN_BASE` constant.

Key classes: `PatternAtlas` (storage), `DynamicPatternBank` (fixed-size bank for
DPLC-driven updates), `PlayerSpriteRenderer` (uses `renderPatternWithId()` to bypass the
11-bit limit in `PatternDesc`), and `GraphicsManager.renderPatternWithId(patternId, desc, x, y)`.

The range table and capacity limits are in
[Known discrepancies](../status/known-discrepancies.md).

The engine works in Mega Drive coordinates (Y increases downward);
`BatchedPatternRenderer` flips to the OpenGL convention automatically.

Each `GraphicsManager` owns one package-private `PaletteTextureOwner`. It owns
normal and underwater textures, upload staging and source aliases, requested and
displayed fade generations, publication gates, scoped leases and appearance
residency. GraphicsManager retains the supported typed APIs, virtual dispatch and
render orchestration. Shared `RenderContext` row allocation and mutable CPU bank
colors retain their existing lifetimes; texture disposal does not retire ordinary
CPU banks. Palette rewind remains with its gameplay owner.

## Data select and save system

Full data select (save/load) with cross-game donation. `DataSelectProvider`
(`com.openggf.game`) holds the lifecycle states; `DataSelectSessionController` is the
presentation-independent state machine; each game implements `DataSelectHostProfile` (team
configs, slot counts, zone labels, restart destinations). S3K renders with
`S3kDataSelectManager`; S1/S2 route through `CrossGameDataSelectPresentations.donated(...)`
— there is no simplified fallback presentation. `SaveManager` (`game.save`) persists slots
as JSON with SHA256 integrity and quarantines corrupt files; in-game progression saves go
through `writeSlotAsync` (snapshot encoded on the frame, file written by the single
`save-writer` thread, flushed before any slot read/delete and at shutdown). Title-screen `ONE_PLAYER`
flows through `StartupRouteResolver` → `TitleActionRoute.DATA_SELECT` → controller →
`DataSelectAction` → `Engine.launchGameplayFromDataSelect()`.

S1 and S2 preview cache managers retain their game-specific capture targets,
manifests and image-generation policy. `DataSelectPreviewCapture` owns the
render-thread level load, camera/parallax/object placement synchronization and
framebuffer readback. `PreviewCacheGenerationTask` owns one background job,
failure reporting and retry isolation for both managers.

## Special stages

S2 special stage code lives in `com.openggf.game.sonic2.specialstage`
(`Sonic2SpecialStageManager` plus track animator / decoder / loader / constants). The track
frame format, segment types, orientation triggers, and progression rules are documented in
those classes' Javadoc.

## Audio engine

Emulates Mega Drive sound hardware: **YM2612** (FM synthesis, 6 channels), **PSG/SN76489**
(square wave + noise, 4 channels), and the **SMPS driver** (Sega's sound format, with
`OVERFLOW` / `OVERFLOW2` / `TIMEOUT` tempo modes). Per-game audio data lives under
`game.sonicX.audio`. `audio.runtime` holds the deterministic FIFO/PCM ring buffers used by
gameplay rewind.

SMPS backends receive a non-null `MusicRestoreSink` at construction. Production
passes the manager receiving that backend; the restore-request destination stays
fixed for the backend's usable lifetime, including new sequencers after engine
root replacement. A replacement backend is required when changing that pairing.
Interactive SoundTest windows similarly capture their configured destination for
later WAV exports. Normal snapshot reconstruction preserves the captured sink;
explicit dependency resolvers retain their existing override authority. Explicit
manager restoration records `RESTORE` intent and an accepted timeline command;
presentation-owned natural restoration retains its separate deferred publication
path.

The appended `AudioManager` constructor argument separately fixes the authority
for subsequent legacy explicit-config music and SFX bindings. Each request asks
that manager's current factory, so reset/backend replacement can retire its
handler owner without transferring the backend to a different manager. The old
constructors retain lazy per-binding singleton selection. Ordinary two-argument
music bypasses this binding, and existing source/snapshot config and sink references
remain recorded. This is a composition lifetime contract; it does not isolate all
engine roots or make the restore sink a configuration provider.

Each `AudioManager` retains one private `SourcePublication` for its complete
logical source namespace: the separate volatile base/donor tuples and donor
generation counters, mutation admission, sound/music bindings, installation and
rollback, scoped key restoration and deferred compatibility completion. Its cold
construction captures no backend, factory, producer or session; operations read
the manager's current collaborators at the original callback boundaries. The
owner survives reset, backend replacement and destroy. Existing manager wrappers
retain their monitor and virtual dispatch, and source consumers retain distinct
captured/current/tombstone lookup moments. Reset keeps creator and streamed-session
notifications before admission; the owner clears base, invokes fixed non-source
root effects, clears donors and only then discards counters. Partial failures
remain observable. Physical residency and voice retirement stay session-owned;
logical rewind restores sound bindings through owner effects, without rewinding
music bindings, installed source tuples or generations.

Each `AudioManager` retains one private, final `PresentationBinding` for its
complete physical assembly. It owns all 18 physical slots, lazy incremental
construction, coordination membership, profile-versus-ROM replacement decisions,
sink association/failure, native-capture configuration and counting, current
factory observer/streamed bindings, and retirement clearing. It is cold at manager
construction and adds no monitor. Partial factories, failed session creation,
closed producers retained after teardown failure, and reentrant current-slot
clearing remain observable rather than becoming atomic installs.

SourcePublication prepares an opaque binding-owned coordination preparation
outside its backend rollback catch. Binding applies it through closed base/donor
backend attempts, choosing transactional registration or direct application;
SourcePublication retains attempted-state interpretation, live backend restoration,
suppression and logical publication. Binding membership publishes immediately
before the logical source tuple, and separate post-publication operations preserve
profile admission refresh versus ROM no-op for partial factories. Held target and
capture continuity stay with their existing owners, using current collaborators
from the stable binding. Tempo snapshot still precedes held/capture invalidation;
base replacement retains the virtual manager sink entry point. Scene sample
scopes retain their captured producer and identity-based expiry. Natural restore
intent and transferred launch-port lifetime remain with the manager.

Each `AudioManager` also retains a private `HeldReverseRestore` owner for the
held logical target across selection, detached replay, preparation, producer
replacement, boundary supersession and release retries. It owns held admission
reads and after-restore cleanup ordering through the existing virtual manager
entry points, without adding a lock or capturing producer dependencies. Prepared
acknowledgment can outlive or differ from producer selection; release preserves
partial effects from producer and ledger failures. Selection, managerRingAfter,
preparation, retries and metadata retirement remain held-owned. Its fixed ledger
effect uses LogicalPublication without transferring held decisions. Producer
tokens, restoration algorithms, cursors, history, clocks and output remain below.

Each manager retains one cold private final `LogicalPublication` with exactly two
persistent values: raw fallback ring side and logical restore publication count.
It owns nullable service-preferred ring observation, fallback side selection and
the then-current toggle after normal private dispatch, live snapshot assembly,
the complete eager restore/rollback transaction and the fixed held ledger effect.
It retains no collaborators and adds no monitor. Sampling still copies bindings
before the ring callback, then reads cursor/count, producer and current service.
Eager failures retain their exact diagnostic/partial-effect disposition, including
irrecoverable PCM history loss; held publication remains counter, ring, cursor,
then sound bindings. Fixed reset/stop/replay writes keep their original gate and
ordering points. Timeline identity/history/appends remain with the timeline;
Source owns binding storage, Binding owns physical slots, and Held owns targets.
Frame arbitration, replay/silent scopes, routing, entry-music/playlist policy,
natural restore intent and launch authority remain outside this owner.

Each manager retains one cold private final `LevelMusicAccess`, including
standalone managers. This owner stores the exact manager and both automatic and
entry-music admission counts; it owns acquisition, queries, request-category
admission and the complete token release protocol. Static compatibility methods
forward through a final package-private manager accessor. Every acquisition,
query and close attempt uses that manager's monitor, including duplicate closes;
the category predicate and downstream publication run after the query releases
the monitor. Tokens retain their owner and manager after close. Reset, source,
profile, backend and producer replacement, destruction and reuse leave admission
and old tokens intact. Direct and raw request gates keep their distinct original
positions; this ownership does not add a universal music lock or dispatch filter.

Each manager retains one cold private final `DiagnosticInstallation`, including
silent and standalone managers. It owns the five plain observer slots and active
lease, occupancy/replacement decisions, complete propagation/rollback and ordered
publication, backend reinstallation, leased/unleased reset policy, and token
activity/release decisions. Public compatibility delegates retain their manager
monitor; token operations use that same monitor. Request/admission/lifecycle
emissions and Binding construction read narrow private accessors at their original
evaluation points, without new locks, snapshots or wrappers. Backend setters and
Binding's narrow factory propagation still follow then-current targets, including
reentrant replacement/clearing and partial rollback effects. The owner makes no
in-flight reservation: displaced active tokens and unconditional outer-close
clearing remain observable. Destroy retains diagnostic ownership; ordinary reset
preserves leased observers and directly clears unleased slots before reinstall.
Physical assembly, event classification, quarantine, frame/routing policy and
source publication stay with their existing owners.

Each manager retains one cold private final `AudioMutatorAccess` for the native
mutator binding protocol. Its current-binding slot and plain submission depth
own publication-before-displacement, current identity, exact release, reset
consumption, current-listener dispatch, native SFX/COMMAND classification and
manager-wide feedback exclusion. `Binding` remains the subordinate capability,
strongly retaining its exact manager, listener and acquiring thread. Actual caller
inspection stays at static `bind` and Binding admission/close boundaries before
owner delegation; `active()` remains an unrestricted identity observation.
Native preparation, live virtual profile/warning reads and playback remain with
the manager. Submission brackets only the prepared action and unconditionally
unwinds its shared depth; it adds no ownership recheck after preparation.
Root keeps each notification position and its existing monitor context. Reset
consumes identity before direct STOP even during submission, leaves depth alone,
then continues streamed invalidation/source reset only if that callback returns.
Reentrant replacement and callback failure retain their existing partial effects;
destroy does not unbind. Ordinary callbacks acquire no new monitor. This live
installation state is not part of world rewind snapshots.

Each `AudioManager` retains one private `CaptureLeases` owner across producer
generations. It owns offline/live admission, accepted release, rebuild carry,
retirement and the stable live-recording handle. Compatibility methods retain
their manager monitor; lifecycle and handle operations retain their existing
explicit manager lock regions and unlocked metadata access. Producer-close
reconciliation reads the currently published producer after callbacks. Offline
leases retire with accepted producer close, while a marked live recording carries
its fractional phase and cumulative total into a replacement. A failed rebuild's
pending carry can survive later teardown; extraction preserves that partial state.
The presentation producer still owns attachment mechanics, capture clocks, pending
PCM and delivery. This lifetime bookkeeping is outside gameplay rewind state.

**Accuracy expectation:** implement features identically to hardware. The FM core is the
Nuked-OPN2 port (`audio.synth.nuked`, pinned by `tools/audio/nuked-opn2/PIN.md`); its only
reference is the pinned `ym3438.c`, and `Ym2612Chip` is engine glue over it (write pacing,
frame summation, resampling, DAC streaming, mutes, snapshot) pinned against the C build by
`TestYm2612ChipNukedParity`. For the PSG cross-reference the libvgm `emu/cores/sn76489*.c`
cores, and for the sequencer the SMPSPlay source, rather than simplified versions. Do not
"twiddle knobs" — diagnose against a source of truth.

Reference material: `docs/SMPS-rips/SMPSPlay/` (SMPSPlay source), `docs/SMPS-rips/` (ripped
audio data and SMPSPlay configurations), `docs/YM2612.java.example` (a Gens YM2612 port,
missing PCM functionality, possibly incorrect), and the provenance stubs for external
YM2612/SN76489/SMPS references under `docs/architecture/research/audio/` (each `.md` stub
names the original URL; the pages themselves are not tracked).

## Configuration and startup

`SonicConfiguration` / `SonicConfigurationService` (`com.openggf.configuration`) load
`config.yaml` and migrate a legacy `config.json` to YAML
on first run. Key bindings are stored as GLFW key-name strings (e.g. `"D"` /
`"GLFW_KEY_D"`) and resolved to integer key codes at lookup. Full key list:
[CONFIGURATION.md](../../CONFIGURATION.md).

Settings worth knowing:

- `startup.legalDisclaimer` (default `true`) — `Engine.init()` boots through
  `GameMode.LEGAL_DISCLAIMER` first. That screen owns a `FadeManager` reveal, a 5-second
  readability gate, and a fade-to-black on dismiss; control then chains into the
  master-title or direct-gameplay path inside `Engine.exitLegalDisclaimer()`. **Set this
  `false` in tests that boot the full `Engine`.**
- `debug.testMode.enabled` — replaces the master-title game-select with a trace picker
  (dev-only; requires `debug.testMode.catalogDir`).
- `debug.testMode.catalogDir` — directory scanned by `TraceCatalog` (default
  `src/test/resources/traces`).
- `debug.flags.debugView` (default `false`) — runtime debug shortcuts and overlay
  rendering, incl. sensor and collision info during gameplay.
- `debug.flags.editor` — enables the in-engine level editor toggle.

## Tooling

### RomOffsetFinder

`com.openggf.tools.disasm.RomOffsetFinder` searches disassembly items, calculates ROM
offsets, verifies them against ROM data, and exports verified results as Java constants.
Requires a disassembly tree under `docs/s1disasm/`, `docs/s2disasm/`, or `docs/skdisasm/`.

```bash
mvn exec:java "-Dexec.mainClass=com.openggf.tools.disasm.RomOffsetFinder" "-Dexec.args=<command>" -q
```

Commands: `search <pattern>`, `verify <label>`, `verify-batch [type]`, `list [type]`,
`test <offset> <type>`, `export <type> [prefix]`, `search-rom <hex> [start] [end]`,
`plc <name>`. Status codes: `[OK]` match, `[!!]` mismatch, `[??]` not found, `[ER]` error.
Pass `--game s1|s2|s3k` (auto-detected from the disasm path otherwise).

Per-game quirks: **S1** uses `bincludePalette` directives and `sonic.asm`; most object
mappings are inline `spritePiece` macros. **S2** is the default profile, uses `s2.asm` and
the `palette` macro (expanded to `art/palettes/`). **S3K** uses `sonic3k.asm` and
`binclude` for palettes, and encodes compression type in the label suffix (`_KosM`, `_Kos`,
`_Nem`) since files use a `.bin` extension — the tool auto-infers.

Search results for art labels list which PLCs reference that art; `plc <name>` dumps a PLC
definition's art entries. Permanent anchor offsets live in the
`GameProfile.sonic1()` / `sonic2()` / `sonic3k()` factory methods; verified offsets are
added as runtime anchors during a session. A programmatic API is available in
`com.openggf.tools.disasm` (`RomOffsetFinder`, `DisassemblySearchTool`,
`ConstantsExporter`). The `s1disasm-guide` / `s2disasm-guide` / `s3k-disasm-guide` skills
cover full per-game usage; Sonic CD has no ROM offsets (its data is on a disc) and
`scddisasm-guide` covers its disassembly.

### Agent workflow CLIs

Five `com.openggf.tools` CLIs reduce context loss when implementing objects/zones/trace
fixes: `AgentWorkflowTool` (object-task preflight checklist), `RomArtIntakeTool` (S3K
ROM-backed art/mapping/PLC intake), `ObjectScaffoldTool` (guard-friendly object/badnik +
test skeleton), `TraceTriageTool` (first-divergence brief from a trace report), and
`ZoneSpecNormalizerTool` (normalises a zone-analysis spec). Exact invocations, per-task
runbooks, the CI guard-failure explainer, the pitfall index, the documentation-obligation
checklist, and delegation prompt templates:
[docs/agent-workflow/README.md](../agent-workflow/README.md).

`ObjectDiscoveryTool` (`com.openggf.tools`) enumerates placed objects; for S3K it uses
composite `"objectId:name"` keys so same-ID-different-name objects across zone sets get
separate entries.

## Object presentation collaborators

S3K `NativePlayerSlots` resolves native P1/P2 identity and update-player fallback
for pulley and conveyor mechanics without widening `ObjectPlayerQuery`'s Mod API.
The lowering grapple keeps its live extended-participant ownership path.
`ShieldAnimationArtLifecycle` composes shield cursor playback and lazy DPLC
binding; it advances before publishing and switches animations immediately.
Concrete shields retain ability, orientation, priority and lifetime decisions.
The cursor is rewind state; the renderer binding is invalidated after restore.

S2 `CpzBossPresentation` shares pipe-family animation stepping and art rendering.
Each CPZ boss child keeps its own scheduling, motion, spawning, lifetime and
priority; the helper owns no gameplay state or RNG.

Canonical `game.profiles` helpers own solid-provider forwarding and ordinary
touch-profile construction. Public adapter records retain their declared methods,
components and identities. Compatibility mapping preserves provider getter order;
the level-owned `FORCE_ENEMY` decode branch stays local because the canonical
enum has no equivalent.

## Shared support operations

`SavePayloadReader` owns permissive data-select payload decoding; Engine's
caller-supplied team fallback remains separate. `SolidWireCommands` appends SOLID
fallback geometry; `DebugRenderContext` retains alpha-blended overlay commands.
`SolidColorTexture` creates independent white textures whose callers own disposal.
`StereoPcmWavWriter` serves the FM/PSG render tools.

S2's package-private `Sonic2PlayerParticipants` owns prepend-if-absent plumbing;
objects retain queries, policies and null/type gates. `IndexedPaletteUsage` shares
reachable-art traversal while each mod validator owns domain validation and fault
attribution. `SolidProfileDecoder` constructs copied profiles from height, width
and angle arrays without adding validation.

`SmpsSequencerConfig` keeps frozen settings in private shared storage. Internal
`SmpsConfigBinding` snapshots end flags before lazily resolving the session handler;
no caller enumerates every configuration field when rebinding. The copy-coverage
guard checks public accessors independently of this representation.

`PreviewCacheFiles` owns donated-preview version/hash/zone/PNG checks and image
loading. Game managers retain manifest types, rereads and lazy suppliers;
`PreviewImageFiles` owns scaling and file replacement while generators retain
capture coordinates and publication order. Raw uncompressed S2/S3K object art
uses `PatternDecompressor.fromBytes` after caller-specific validation.

`FmVoiceOperatorOrder` swaps middle operators on caller-owned voice copies;
address resolution and copy/bounds semantics remain in music/SFX owners.
HScrollBuffer and VScrollBuffer each share one private native upload tail between
their array/view paths. `CompleteRunAudioFiles` shares path and digest checks,
leaving producer ordering, snapshot ownership and publication in their callers.
