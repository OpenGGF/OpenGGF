# Mod API compatibility surface

Mod API `0.8.0` is the first published contract. OpenGGF 0.8 supports that
version alone, on `master` and `develop`. On `next`, OpenGGF 0.9 supports `0.8.0`
and its own unpublished candidate, `0.9.0`, so a mod built for 0.8 still loads. The runtime-visible, type-only
`com.openggf.game.ModApi` annotation marks the API roots.

If you built a code mod with the 0.7.0 candidate, rebuild it with the
[0.8 Creator Kit](../modding/getting-started.md#updating-an-older-project)
before declaring `engineApiRange: ">=0.8.0 <0.9.0"`. The old SDK changed
between builds. Editing the manifest alone cannot repair a binary compiled
against a different method or record shape. A translation or catalogue edit
changes resources and needs no new API version.

The [release policy](../../mod-api-release-policy.properties) records
`publishedBaselines=0.8.0`. The [published signature list](../../src/test/resources/mods/mod-api-signatures-0.8.0.txt)
is immutable. Maintenance releases on the same line must match it exactly.
The [candidate list](../../src/test/resources/mods/mod-api-signatures-0.9.txt) on `next`
may add to it and must match the source. It can't remove or change a published signature.

## Sound effects in the 0.9 candidate

[Sound packs](../modding/music-packs.md#replace-a-sound-effect) can use
`sfxOverrides` in the mod manifest. Use `engineApiRange: "0.9.0"` with this
field or the new methods. The 0.8.0 signature list and existing manifest
requirements stay unchanged.

- `ModContext.soundEffect(localName)` creates a reference owned by the
  registering mod for the existing `ObjectServices.playSfx(SfxRef)`.
- `StreamedMusicPort.stockSfx(cue)` returns an optional recording. Its
  default is empty, so existing port implementations opt out.
- `ObjectServices.playStockSfx(cue, nativeId)` names a sound whose original
  request uses a specific operand. Its default passes that operand through
  unchanged. Use `playSfx(GameSound)` for a regular named event.

## Development history and migration notes

### Hard boss encounters in the 0.9 candidate

Use `GameplayRunPolicy.isolatedAct().withHardBosses()` to request the
challenge variants in a hosted act. `RunSpec` preserves the `hardBosses`
component, as do `withFastRestarts()` and `withoutZoneIntros()`. The option
switches monitors off and suppresses ordinary ring pickups. Flight fuel
remains collectible. The host owns the life budget, loadout and records.
See [Boss Rush](../../bossrush/boss-rush/README.md#difficulty) for the bundled rules.

Campaign progression, competition, arenas, checkpoint restarts, live rewind,
editor entry, special and bonus stage entry, player swaps and team switching
are incompatible with this option. Existing constructor signatures still
produce ordinary fights. The published 0.8.0 pin stays unchanged. A mod
calling the new method needs the 0.9 kit and
`engineApiRange: ">=0.9.0 <0.10.0"`.

### Earlier 0.7 candidate

The entries below record how the 0.7 candidate evolved before publication.
References to regenerating its pin or sharing a version across branches
describe that development period. For the current rules, see
[release policy and compatibility checks](#release-policy-and-compatibility-checks).

`com.openggf.mods.ui.MenuSounds` lets creator title providers and level input overlays
play menu sounds where no gameplay observation callback exists. `playNative(int)` plays
a native sound queue ID of the current game and rejects IDs outside 1..255;
`play(GameSound)` plays the current game's mapping of a semantic sound. Neither hands
creators the audio manager, a session or a service locator. `MutatorConfigurationScreen`
cues use the same entry point. The descriptor and `ModApiVersion` remain unpublished
candidate `0.7.0`; the normalized signature pin includes the new class.

`LevelOverlayCanvas.levelPicture(GraphicsManager)` builds a level overlay over the whole
drawn picture of the level camera bound to that graphics manager; creators pass no camera. In NATIVE widescreen draw mode that picture is wider than the
camera's 320-pixel gameplay window; `worldX()` and `worldY()` name the world pixel at the
canvas's top-left, including camera shake, so creators draw world-anchored pictures without
reading the engine's presentation inset. `SceneContext.hudEdgeAnchored()` reports the
player's widescreen HUD anchor (`display.hudAnchor`: `LEFT_EDGE` pins HUD content to the
screen edges, `DEFAULT` keeps it in the centred native frame), matching what
`LevelOverlayCanvas.hudOriginX()` gives level overlays. The descriptor and
`ModApiVersion` remain unpublished candidate `0.7.0`; the signature pin includes the
four members.

`NativeLettering` (with its `Face` enum) draws the host's ROM menu, title-card and HUD
lettering on a `PixelCanvas` during a level. A module supplies faces through the internal
`NativeLetteringSource` game service; Sonic 2 and Sonic 3 & Knuckles do, and `load` returns
null elsewhere. It extends the unpublished candidate `0.7.0`, and the signature pin includes the
class, the enum and their members. `load(SceneRomArt, Face)` gives mod scenes the same faces
through the scene host's ROM art (internal `NativeLetteringHost`); it returns null for ROM art
the host did not build from a game module.

`PixelCanvas` gains default `text` and `textWidth`, so canvases that creators receive only
as `PixelCanvas` (`LevelOverlayCanvas`, `GameplayObserver.drawOverlay`,
`TitleScreenProvider.drawOverlay`) draw text in every script the host interface supports;
`SceneCanvas` keeps both abstract. `SceneCanvas` gains default `textHeight`, the line pitch of
a string, because Arabic, Urdu, Devanagari, Bengali and Thai need 20-22 pixels where menu-font
text needs 10. Strings covered by the outlined menu atlas keep its cells; other strings are
shaped by host text in the active interface language and drawn as one cached image (scene
canvases) or its pixel runs (fill-only canvases), through the engine-internal `SceneText`.
Mod bitmap fonts decide fallback from their own glyph sets; no coverage query is added. The
three members extend the unpublished candidate `0.7.0`, and the signature pin includes them.

`GameModule` can ask the host to blend a fractional `gameplayStepsPerFrame` budget.
`requestsPresentationInterpolation` admits that render-only picture for unpaused
forward level play, and `presentationRemainderHundredths` (0..99) is the blend
phase. An out-of-range remainder, rewind, and a step budget Game Speed
already owns decline the module phase. The player's saved interpolation
preference then decides the picture. The request does not change that saved
preference and does not enable above-rate smoothing. The descriptor and
`ModApiVersion` remain unpublished candidate `0.7.0`; the signature pin includes
the two methods.

Creator ergonomics adds `LevelPatch.addObject` for verified owned factory placements on
native levels, `AuxiliaryObjectCollection` for derived non-rewindable visuals, and
`SceneMenuChrome`/`MenuTheme` for scene menu drawing. Ownership and placement identities
remain engine-assigned; native geometry/event owners are retained. Auxiliary collections
reconcile current desired identities after checkpoint removal without restoring model state.
The descriptor and `ModApiVersion` description remain unpublished candidate `0.7.0`;
the normalized signature pin includes these additions. No published baseline changes.

Hosted arena runs gain `ArenaOptions` and `ArenaMode` in `com.openggf.game.arena`.
`RunSpec` appends an `arenaOptions` component: a native solo mode (`MATCH_RACE` or
`TIME_ATTACK`) and a lap total from 1 to 9. Every previous `RunSpec` constructor remains and
supplies `ArenaOptions.DEFAULT` (`MATCH_RACE`, five laps); act runs must keep that default.
`TrackValidationProfile` accepts lap counts up to `MAX_LAP_COUNT` (9) instead of 5.
The former eight-argument canonical constructor keeps its descriptor as a delegating
constructor; `equals` and `hashCode` now include the new component. The descriptor and
`ModApiVersion` remain unpublished candidate `0.7.0`; the signature pin is regenerated.

Racing rooms carry their arena lap total. `ControlMessage.RoundConfig` appends an `int laps`
component (1 to 9, `DEFAULT_ARENA_LAPS` 5, with `MIN_ARENA_LAPS`/`MAX_ARENA_LAPS`); the
previous 10- and 6-argument constructors remain and the new 11-argument constructor supplies
five laps. `TrackValidationProfile.maxSwapSourcesFor(int laps)` scales an arena profile's swap
budget to a room's lap total. Racing protocol 10 carries the field, so protocol 9 peers are
refused at the handshake. The descriptor and `ModApiVersion` remain unpublished candidate
`0.7.0`; the signature pin is regenerated. No published baseline changes.

`EndingSpriteSet.Surface` gains four constants, appended to preserve existing ordinals:
`S2_SOLO_PHOTOS` (a solo lead's companion search photos), `S3K_MINI_TORNADO_PILOT` and
`S3K_SOLO_MINI_TORNADO_PILOT` (the mid-size Tornado's cockpit head, native selectors 12 and 13),
and `S3K_SOLO_EYECATCH` (the partner's seat on the final S3 graphics card). Three existing
constants change meaning. `S3K_TORNADO_PILOT` and its solo form also accept selector 11, the
Sonic seat a Tails-role lead flies with. `S3K_EYECATCH` also accepts the Tails-seat body
selectors 10 and 11. `S3K_PASSENGER` now addresses the mid-size Tornado's rider, native
selectors 14 and 15; it previously addressed selectors 22 and 23, which are that plane's exhaust
flame, so any set authored for those selectors must be redrawn for the rider. The mutable `0.7`
signature pin and `ModApiVersion` description include the additions; the descriptor remains
unpublished candidate `0.7.0` with no published baseline.

Heroes mode appends three saved keys to `SonicConfiguration`: `HEROES_MODE`
(`characters.heroesMode`, off by default), `HEROES_SWITCH_BACK_KEY` and
`HEROES_SWITCH_FORWARD_KEY` (`characters.heroesSwitchBackKey` and
`characters.heroesSwitchForwardKey`, A and S). `GameSound` appends `TEAM_SWITCH` and
`TEAM_SWITCH_REFUSED`, which each game's audio profile maps to one of its own sound effects.
`GameplayRunPolicy` appends a `teamSwitch` component: `stock()` sets it, `isolatedAct()`,
`competition()` and every earlier constructor leave it off, and `RunSpec` carries it through.
`SpriteManagerSnapshot` appends a nullable `teamRoles` component (the new nested `TeamRoles`
record: the switched leader, follower order, controller owners and the buffered switch); its
earlier constructors remain and supply `null`, which restores no roles. `InputHandler` adds
`heroesSwitchPress(int, int)`, the edge-triggered switch press from keys or triggers. Existing ordinals are
preserved; the mutable `0.7` signature pin and the `ModApiVersion` description include the
additions, and the descriptor remains unpublished candidate `0.7.0`.

The engine saves `display.japaneseGraphics` and shows it in Display settings.
Appending `SonicConfiguration.DISPLAY_JAPANESE_GRAPHICS` preserves existing
ordinals. Java enum iteration can expose this value, but `@EngineOnly` excludes
the field from the Mod API signature and supported mod references.
The source check omits only a trailing run of plain `@EngineOnly` constants.
It keeps every field through the last public option, including earlier host
fields, so moving a public option to another ordinal still triggers the check.

The five saved rewind allowance preferences (`REWIND_BUDGET_SCOPE`,
`REWIND_BUDGET_SECONDS`, `REWIND_REFILL_ON_LIFE_LOSS`, `REWIND_BONUS_STAGES`,
`REWIND_SPECIAL_STAGES`) are appended to `SonicConfiguration`, preserving existing
ordinals. The mutable `0.7` signature pin and candidate description include them;
the release descriptor remains candidate `0.7.0`, with no publication or topology change.

`SonicConfiguration.DISPLAY_SPRITE_SCANLINE_LIMIT` adds the saved presentation
preference `display.spriteScanlineLimit`, enabled by default. It is appended
to preserve existing enum ordinals. The mutable `0.7` signature pin and
`ModApiVersion` candidate description include the addition; the reviewed
release descriptor remains unpublished candidate `0.7.0` with no published
baselines or branch-policy changes.

`SonicConfiguration.WIDESCREEN_DRAW_MODE` (`display.widescreenDrawMode`, `EDGE` or
`NATIVE`) and `SonicConfiguration.WIDESCREEN_DORMANT_STYLE`
(`display.widescreenDormantStyle`) are appended to preserve existing ordinals. Their
renderer helpers live in non-API access classes, so `Camera`, `RewindRegistry` and
`ObjectManager` gain no members. The mutable `0.7` signature pin and `ModApiVersion`
candidate description include the two constants; descriptor candidate `0.7.0` and the
empty published-baseline set are unchanged.

The saved `SonicConfiguration.UI_LANGUAGE` preference adds an open-ended BCP 47
host-interface language tag, with `auto` following the system language. Language catalogs,
selection, layout and activation remain internal host owners. Existing enum ordinals are
preserved. The mutable `0.7` signature pin includes the new constant; descriptor candidate
`0.7.0` and the empty published-baseline set are unchanged.

`SonicConfiguration.SONIC_CD_DISC` adds the saved key `roms.soniccd`: the path of the
Sonic CD (USA) disc image's `.cue` sheet (or, later on the same candidate with no surface
change, a lossless `.chd`), listed beside the other games' ROM keys. It
is appended to preserve existing enum ordinals. The mutable `0.7` signature pin
(regenerated with `ModApiSignatureSurface --snapshot`) and the `ModApiVersion`
candidate description include it; descriptor candidate `0.7.0` and the empty
published-baseline set are unchanged.

The mutable 0.7 candidate exposes the hosted run's drawn camera rectangle via
`RunHandle.viewport()` and admits a bounded set of retiring ghost poses via
`GhostPose.retiring()`. The existing `GhostPose` constructors still produce
live poses. Time Attack hosts with relevance filtering advertise viewport
reports with an empty protocol 9 ghost aggregate at tick −1. Peers that do
not send a viewport retain player-centred relevance. Existing aggregate and
frame batches keep their wire layouts.

The appended `SonicConfiguration.LEVEL_DEBUG_MODE` key sets
`debug.flags.levelDebugMode`. The `rom` default selects cartridge item
placement when the game module supplies it. The `engine` value selects free-fly.
This addition retains candidate 0.7.0 and existing enum ordinals.

`SonicConfiguration.SETUP_GUIDE` adds the saved key `hub.setupGuide`: the hub-owned state of
the first-run setup guide (blank, `done` or `skipped`). It is appended to preserve existing
enum ordinals. The mutable `0.7` signature pin (regenerated with
`ModApiSignatureSurface --snapshot`) and the `ModApiVersion` candidate description include
it; descriptor candidate `0.7.0` and the empty published-baseline set are unchanged.

Stageplay uses the engine's unpublished 0.7.0 candidate. Canonical documents
are version 10 and screenplays version 8. OpenGGF 0.7 wrote document version 9
and screenplay version 7, so those still decode: a v9 document gains empty
`puppets[].modes` (its Live players never switch to Posed) and a v7 screenplay
cannot carry key `mode` fields. Older versions are rejected. `PlayerMode`,
`PlayerModeKey`, the `PuppetTrack.modes` component, `PuppetStatus.POSED`,
`playerModeAt` and `PREVIOUS_VERSION` are candidate additions; the four-argument
`PuppetTrack` constructor and the serialized `FREE`/`PUPPET`/`POSE` and
`puppets` names are kept, and the editor labels them Live, Held and Posed. Every set uses the same native
world, camera, donor cast, activation and hand-back behavior. A terrain-only shot
uses an ordinary `CLEAR_OBJECTS` command; rings retain their separate native owner.
`WorldPolicy` contains only `LIVE`. The mutable candidate signature pin reflects
the current format directly. Preview/export processes and ROM transport remain
engine internals; publication state and branch topology are unchanged.

Creator dynamic objects implement `ModRewindRecreatable` and receive
`ObjectReconstructionContext`: captured spawn and typed payload, restore-time
services, read-only object/player queries and deferred player-bound admission.
The low-level `RewindRecreateContext` and the complete `ObjectManagerSnapshot`
family are explicitly reviewed engine-internal terminals. Their allocation,
restore-queue and whole-world bookkeeping shapes carry no creator compatibility
promise. The legacy low-level hook remains available to native subclasses. The validator
warns on raw reconstruction signatures authored outside an existing native
reconstruction hierarchy; it keeps them loadable for compatibility. Native expert
overrides remain admitted without that migration warning. Maintained standalone creator fixtures and the SDK starter use the bounded
facade. Public `ObjectManager` methods no longer expose consumption of pending
player-bound entries or direct reconstruction-object registration. The mutable
candidate remains 0.7.0; its normalized and engine-internal pins change together.

Second Strike extends the candidate with explicit native decoded-placement
bindings and original-ring retention, preserving concrete level identity for
native transition consumers. Native-owned S3K policies admit bounded late-boss,
Blue Sphere layout and Gumball spring variants inside the canonical owner boundary.
Invalid values are creator faults; offered arrays and admitted returns are isolated.
Small candidate roots also cover Caterkiller recipes/factories, Eggman monitor
contents, shield radial motion, native combat-policy queries and semantic powered
attack/field callbacks. Title overlays and attached-effect rendering retain host
presentation ownership, including deferred palette replay. The Caterkiller preset,
S3K monitor factory and destruction config belong to the native game package;
the shared destruction pipeline consumes factories rather than native classes.
Native AI implementations remain internal. Typed factories expose finite AIZ log/tree
and HCZ/MGZ/CNZ/ICZ/LBZ object presets, selecting authentic original records while
native owners retain AI, art, collision, child allocation, defeat and rewind.
An immutable MGZ recipe also selects the native event-created boss; it does not
expose an arbitrary schedule or a second original-placement Knuckles boss factory.
These roots do not imply admission of later campaign proposals.

Fresh enum and AIZ miniboss-policy lookups withdraw after owner quarantine; cached
values and direct/cached callbacks retain their established semantics. A successful
native boss birth may capture its immutable preset for native lifetime and rewind.
An absent or already-withdrawn optional recipe uses stock behavior. A new creator
provider fault must propagate to the engine's frame-abort recovery, which discards
that frame and tears down the world; quarantine alone does not retire the assembled
callback graph. AIZ authored live attack descendants additionally recheck their
current owner service and retire when it withdraws.
The normalized mutable `0.7` pin is regenerated from the compiled inventory; the
descriptor remains unpublished candidate `0.7.0`, with no published pin edited.
Every engine type reachable through those roots' public or protected
constructors, methods, fields, generic bounds, annotations, nested types,
supertypes, interfaces, record components, and sealed permits clauses belongs to
the same recursive contract and must also be annotated.

Colour expansion adds the independent `DisplayColorExpansion` enum, a saved
`DISPLAY_COLOR_EXPANSION` preference and GraphicsManager range accessors.
Full preserves current output; Limited changes only palette upload RGB. The
mutable `0.7` pin is regenerated from the compiled inventory after qualification;
the descriptor and runtime description retain unpublished candidate `0.7.0`.
No published contract exists or is changed.

`GameRules.paletteWhiteFade` adds the typed, host-owned `PaletteWhiteFadeModel`
with screen-overlay and native-ROM-palette values. The prior ten- and
eleven-argument constructors keep their overlay default; character donation and
player-rule composition retain the host's model. `PaletteFadePresentation` adds
`FROM_WHITE`, `TO_WHITE` and the all-lines mask, leaving prior enum ordinals intact.
Native white steps precede profile/range conversion, including backdrop and derived
water colours. The normalized mutable `0.7` pin and runtime description are updated
together; descriptor candidate `0.7.0` and published baselines are unchanged.

Repeated Time Attack attempts add `RunHost.retryOnActCompletion()` (default
`false`): when a host-returning run completes its act, a host may restart the act as
a retry instead of ending the run, and a retry requested on that frame now wins over
the return. A pending leave or host failure still ends the run; a host failure
pending at act completion now reports `ABORTED` rather than `ACT_COMPLETED`.
`GhostHub.onAttemptFinished(int,int)` records a finished attempt's roster status. The
normalized mutable `0.7` pin changes with them; descriptor candidate `0.7.0` and
published baselines are unchanged.

`GameModule.getTitlePreviewProvider()` supplies a detached CPU-only title-preview
capability, explicitly forwarded by `DelegatingGameModule`. Its image and sequence
contracts describe RGBA pixels, dimensions, the still tick and reusable animation
tokens. Providers read the supplied ROM before returning and leave live services
untouched. The stock hub resolves its card's provider directly at the composition
root, so gameplay patches and donor choices do not replace stock-card art.
This is an additive unpublished 0.7 candidate change; the descriptor and
`ModApiVersion` remain at 0.7.0, with the candidate signature pin regenerated.

`TestModApiSignatureSurface` compares the sorted, canonical UTF-8 inventory
with the dependency-complete runtime surface. The retired `0.7` major/minor
pin and earlier provisional 1.x and 2.x labels carry no compatibility promise.

`RunInput.physicalInput()` adds an immutable physical snapshot for an admitted
run-host frame, matching the existing scene input value types. Its default is
neutral, so existing run hosts remain source compatible. The engine captures
once for the frame and keeps repeated reads stable; disabled controllers supply
no pad state or transitions, while physical keyboard and logical replay input
remain independent. This supports Time Attack's controller race Quick Chat
without changing movement, jump, pause or replay mappings. Run keyboard queries
also use `InputHandler.isPhysicalKeyPressed(int)` rather than engine shortcut
substitutions, preventing a bumper from impersonating Q. The default-false
`RunInput.resumedAfterPause()` marks the first callback after pause, letting a
host rebaseline physical controls held while it was not being polled. The mutable
`0.7` pin gains these three methods; descriptor candidate `0.7.0` and published baselines
stay unchanged.

The commit hooks compare source declarations without running Maven or reading
compiled signatures. For nested engine-internal terminals, their shared lexical
probe reads `ENGINE_INTERNAL_TYPES` in `ModApiSignatureSurface` from both compared
Git trees (or HEAD and the index). Only classifications present in both snapshots
omit component and member implementation details; nested identity, visibility and
owning relationship still participate, as do outer and sibling API declarations.
Adding a classification in the same edit cannot exempt a public-surface change.
Malformed or unsupported registry initializers fail admission; historical trees
without the registry retain conservative declaration checks. The normalized
signature and engine-internal inventory tests remain authoritative, with version,
descriptor and candidate/published pin coupling unchanged.

## Release policy and compatibility checks

The root [`mod-api-release-policy.properties`](../../mod-api-release-policy.properties)
descriptor is the sole authority for branch topology, current version and status,
and the published baselines. This release lists only `0.8.0`.

`targetBranch` identifies the primary destination checked by CI. An optional
`candidateBranchAliases` comma-separated list admits the other development branch
when both intentionally share one commit and engine version. Aliases are explicit,
unique `develop`/`next` names, exclude the primary target, and are allowed only for
non-master candidates. Omission or an empty value retains single-destination
checking. Master and published policies cannot have aliases, and a candidate API
cannot lead either the primary or any aliased engine line. Feature-branch pushes
validate the descriptor without a destination; pull requests check their base.

`develop` ships updates to 0.8 on master's line, so its descriptor names the same
published API. `ModApiReleasePolicy` allows that only while `develop` has no
candidate and lists no other API on the line. The published list must then match
the engine exactly, and even an addition fails. API additions go to `next`,
where 0.9 starts its own candidate. The
[rollover guide](../project/release-rollover.md#updates-to-the-released-line) and
[publication runbook](../project/v0.8-mod-api-publication-runbook.md)
describe both branches.

Manifest `formatVersion: 1` names a separate wire format. Use this range
for mods rebuilt with the 0.8 SDK.

```yaml
engineApiRange: ">=0.8.0 <0.9.0"
```

## Earlier gameplay and presentation changes

`PlayerLandingRules.hurtLandingClearsObjectControl` selects the shipped S2/S3K
hurt-landing release; S1 leaves that byte intact. The five-argument constructor
sets this gate explicitly, while the existing four-argument constructor retains
the former behavior. Its accessor, component and constructor extend the mutable
`0.7` signature pin. The descriptor and runtime description remain aligned at
unpublished candidate `0.7.0`.

The controlled-entry follow-up changes `CourseControl.advanceEntryPresentation()`
from `void` to `boolean`: it reports whether the row advanced an active entry
fade. `presentationReady()` includes completion of the native released title
overlay. Modes can hold a settled world during that final presentation and capture
a reusable checkpoint afterward. This is an unpublished candidate signature
change; rebuild compiled mods. The `0.7` pin and `ModApiVersion` description
are updated together while the descriptor retains candidate `0.7.0`.

The KiS2 trace-readiness follow-up adds semantic movement and checkpoint-ring
rules, the saved ring bank in checkpoint/load snapshots, separate boss duck-frame
selection, and an explicit title-to-level-select action plus post-reset menu
handoff. Movement policies now group air and ground-pose decisions separately.
Candidate records use canonical constructors; owning factories pass stock defaults
explicitly. These are
changes to the unpublished candidate; version `0.7.0` remains unchanged and its
normalized `0.7` signature pin is replaced in place.

The SOZ completion extends `PersistentRespawnState` with the object-owned lower
respawn-table bits so bonus/special-stage returns preserve activated mechanisms.
Its canonical constructor now accepts those bytes. Placement ownership transfer
is also exposed by `ObjectManager` for children that retain a parent's layout
entry. These update the mutable `0.7` pin; the descriptor's candidate version
remains `0.7.0` and no published baseline is created.

The Hidden Palace completion adds `SpecialStageProvider.resultsExitFadesToWhite()` (default
`true`: the Sonic 1/2 exit SFX and white fade; Sonic 3&K leaves silently through black) and
`GameLoop.debugCompleteSpecialStageWithEmerald()`, the debug completion that capture tools
request without reading a key binding. Both update the mutable `0.7` pin.

The Survivors v2 follow-up adds `LevelInputOverlay`, an optional module service dispatched
before host and native ROM pause handling in LEVEL mode. `handleInput(InputHandler)` returns whether a modal
UI owns Start/Enter for that frame; the UI remains responsible for freezing its gameplay.
Modules without the service retain normal pause behavior. This replaces no input bindings
and changes only the mutable `0.7` pin; the descriptor and `ModApiVersion` remain at `0.7.0`.

The Mutator Lab prototype extends that overlay with host-owned configuration
holds, rendering and explicit Resume/full-restart/game-hub commands. Commands
wait visibly across an active native fade. Typed mutator definitions declare
independent enable/disable and option scopes; atomic session publication, safe
capabilities and requested preferences are separate from effective rewind state.
`LevelLoadCause` identifies a qualifying full assembly; a cause alone cannot
promote preview, decode-only or restoration work. The common configuration UI
and support profile are candidate API roots. The normalized `0.7` pin and
`ModApiVersion` description change together; the descriptor retains unpublished
candidate `0.7.0` and no published baseline is edited.

Title providers may own Escape/back through the additive, stock-false
`ownsEscapeInput()` default. Owned modal titles route their saved exit command
through the same overlay service; the host clears its global prompt and treats
a null overlay command as `NONE`. Existing title implementations retain their
host Escape shortcut.

The controlled-level additions expose `GameplayFrameController`, `CourseControl`,
opaque session/hole/layout-tagged `CourseCheckpoint`, `MenuInput`, title act
selection, and typed ROM-backed scene values/presenters. The default controller
is absent, retaining stock admission. Controlled HOLD is a recorded mode row;
SETUP_ONLY is not. Opaque course rollback excludes the engine-bound controller
adapter by identity and preserves past debug history; actual act loads reset it.
Prepared scenes carry value/art identities, never ROM bytes or mutable snapshots.
The additive `PlayerPresentationPose.Kind.IDLE` selects a ROM-backed held idle
view immediately after a roster switch; appendage selection remains internal
and shares native tail scripts with the live renderer.
Compiler-generated immutable enum constants and switch tables are now accepted
by the static initializer validator; arbitrary author static objects remain rejected.
These extend the mutable candidate pin and keep `0.7.0` unpublished.

The Survivors music follow-up adds `PowerUpRules.restoreLevelMusicAfterInvincibility`.
Stock rule factories pass `true`, retaining the native expiry request. Modes whose
invincibility never interrupts music can pass `false`; protection/visual cleanup
still occurs normally. The canonical record constructor gains this boolean, so
rebuild compiled mods using that constructor. Candidate `0.7.0` remains unpublished;
the runtime candidate description and normalized pin are updated together. The
release descriptor retains its existing candidate version and publication state.

`PowerUpRules.invincibilityTimerDecimation` gives the level frames per decrement of
the invincibility timer: 1 for Sonic 1 and Sonic 2, 8 for Sonic 3&K, whose byte timer
counts `(20*60)/8` down only when `Level_frame_counter & 7` is zero. The canonical
record constructor gains this int, so rebuild compiled mods using that constructor.
Candidate `0.7.0` remains unpublished.

The bundled-mod lane adds bounded binary owner storage: `ModStorage.readBytes`,
`ModStorage.writeBytes`, and the `MAX_TEXT_BYTES` (1 MiB) and `MAX_BINARY_BYTES` (4 MiB)
caps. Binary files share the text namespace and name rules, are staged and renamed
into place like text, and reads return a fresh copy. `SceneStorage` inherits both
methods, so creator test doubles implementing it must add them. These are additions
to the unpublished `0.7.0` candidate; the runtime description and normalized pin are
updated together and the descriptor is unchanged.

The Chaos Mode additions expose captured gameplay observers, callback-scoped
transient mutator leases, typed motion/input/native encounter/presentation/audio
policies, bounded native ROM art and terminal outcomes. Native object presentation
metadata qualifies post-SAT transforms, and private trail atlas ranges retain
historical poses. The source timing contract admits one instantaneous action per
zero-duration lease and bounded positive timed bundles. These extend the mutable
`0.7` signature pin and runtime candidate description; `0.7.0` remains unpublished
and the release descriptor and published baselines are unchanged. Rebuild compiled
mods against the current candidate. See the [mutator guide](../modding/guides/mutators.md)
and [Chaos implementation](plans/2026-10-13-sonic3k-chaos-mode-implementation.md).

The runtime intentionally consumes exact detached Mod API policy records, support
contracts, `TemporaryMutators`, `PixelCanvas` and `SceneImage`. The architecture
ratchet enumerates these targets rather than allowing a general dependency on
mod host implementations. Verified observer snapshots and prepared-policy presence
cross game-owned service projections; save-launch error translation stays in the
outer host, and ROM mapping pixels use the shared level rasterizer. Graphics accepts
resolved palette/flip/priority values and the renderer receives already resolved
input intent. Caller provenance uses the existing stateless internal utility.


## What the 0.7 candidate includes

The candidate exposes the accumulated creator capabilities together:

- restart-loaded music packs and trusted, code-backed patches;
- namespaced object factories, bounded baked object art, Sonic 2 ROM-derived art,
  complete Sonic 2 zones, and host-adapted Sonic 3&K custom zones;
- owner-tagged playable characters, playable-subclass rewind payload hooks, and
  no-ROM standalone modules over durable bounded assets;
- exclusive custom game-start destinations, destination-scoped launch teams,
  deterministic input filters, and row-only HUD profiles;
- tagged saves, game-agnostic baked levels, deterministic TMX conversion, and
  the two-artifact `ggfmod` workflow.

The zone seam uses `LevelDescriptor` in creator-facing signatures; stock
`LevelData` values implement that interface without becoming creator ABI. Dynamic
object rewind entries retain their owning compiled-mod loader through
`DynamicObjectEntry.ownerModId` and `RewindClassResolver`. Creator callbacks stay
transactional, owner-fault-bounded, and engine-authoritative.

## SMPS construction compatibility

`AbstractSmpsData(byte[], int)` retains its legacy constructor-time `parseHeader()`
hook for existing extensions. The new protected overload with a
`deferHeaderParsing` boolean lets extensions initialize their own fields before
parsing. Passing `true` leaves the default header state installed and suppresses
the hook; the subclass then owns explicit initialization.

Built-in S1, S2 and S3K music data use this deferred path and a format decoder,
so their construction never dispatches overridden `parseHeader()` or `read16()`.
Their byte order, signed key/volume offsets, voice-bank resolution and existing
truncated-input policies remain distinct where required. The decoder's temporary
result is private; it adds no creator-facing header or array API. The existing
`FrozenSmpsData` snapshot boundary remains unchanged. This is an additive change
to the unpublished 0.7.0 candidate, with its candidate pin replaced in place.
Distinct SFX header parsers retain their legacy initialization path in this change;
their offset-dependent reparsing is a separate construction migration.

## Reviewing, maintaining, and publishing the recursive surface

Full-song scene preparation adds `SceneMusicPreparation` and its state enum,
reached through the default `SceneMusic.prepareAsync` and `preparePartAsync`
methods. The host keeps ROM loading and playback on the scene owner while one
bounded worker synthesizes independent audio. Jobs expose progress, cancellation,
bounded errors and READY publication. Ten-minute duration, 256 MiB combined PCM
and 200,000 completed note-event limits apply before playback. Legacy defaults
remain synchronous. These are additive changes to the mutable 0.7 candidate;
the descriptor/runtime version remains unpublished 0.7.0 and the normalized
signature pin is regenerated in place.

Native act controllers can use `NativePositionOps` for ROM centre/subpixel writes
and implement `SolidObjectProvider` with `SolidObjectParams` for real platforms.
`Camera.setViewportMaxX` captures a visible right-edge cap separately from ROM
movement walls and releases it on reset; CameraSnapshot includes that state.
The exposed solid routine profile/adapter types are annotated and included in
the recursive candidate pin. These additions preserve existing runtime behavior
and the unpublished 0.7.0 version; no published baseline is replaced.

`SceneAudio.setMusicTempoPercent(int)` adds opt-in ROM music pacing (25–100,
default 100) to the unpublished 0.7 candidate. The recursive inventory gains
fourteen additive lines, including the validated rewind command. The release
descriptor and `ModApiVersion` remain on unpublished 0.7.0. Scene disposal
restores normal pacing; retained native acts keep the active scene's setting.
SFX, chip pitch, sample clocks and gameplay timing remain on their normal clocks.
The percentage and fractional phase participate in audio capture/restore.
Continuous scene music adds the default `SceneAudio.playMusic(String, int)` overload.
It returns false on host implementations without the capability. The integrated host
uses the shared ROM driver and scoped cross-game donor routes, preserving native
intros/loops without a finite PCM render and retaining audible base-game SFX.
Its lifetime follows scene audio stop/fade/close. This is an additive change to candidate 0.7.0, with the normalized 0.7
pin regenerated. The release descriptor's version/status remain unchanged, as required
for ordinary candidate regeneration.

Scene songs and moving samples (2026-12-24) add four default `SceneAudio` methods and one
interface. `playMusic(Map<String, byte[]>)` reads an SMPS package from memory with the
bundled packages' reader and limits, refuses stock references, and plays it through the
donor route. `setMusicVolumePercent(int)` scales that scene's music under the player's
setting until the scene closes. `playSfx(String, int)` reaches a stock ROM's effects with
no running game. `playSample` returns a `SceneVoice` whose volume and position can change;
its 32 voices share the scene sample pool. Hosts without the capabilities validate the
arguments and return false or empty.

Typing of the Hedgehog (2026-10-09) adds four candidate capabilities. Multi-game
code mods: `baseGame: any` may register objects, object art, service bundles and
per-game patches (each patch names `s1`, `s2` or `s3k` and expands only into that
game's plan); single-game content (characters, mod zones, ROM art intake, zone
policies, decoded level patches) stays rejected. Scene navigation:
`SceneContext.startStockAct`, `currentLaunch` and `relaunch` with the `SceneLaunch`
record, backed by the engine-internal `SceneNavigator`; a controlled course's title
request reopens the startup scene, and a relaunch carries its team as session-only
overrides through the programmatic master-title exit. Controlled input:
`GameplayFrameController.nativeInput` (neutral by default) supplies the advanced
row's pad. Text capture: `InputHandler.captureKeyboardText`/`consumeTypedText` and
the claim-owner reads, `GameplayFrameController.capturesKeyboardText`,
`CourseControl.typedText/keyDown/keyPressed` and `SceneContext.typedText/
captureKeyboardText`. All are additive defaults; the descriptor/runtime version
remains unpublished 0.7.0 and the normalized signature pin is regenerated in place.

Hostname-only multiplayer endpoints (2026-11-01, user-authorized) replace
`MasterClient.connect(URI, ...)` with `connect(String address, ...)`: the address is a
bare DNS host name, whose port comes from `_openggf._tcp` SRV records naming that same
host, or an explicit `ws(s)` URL. `MasterClient.endpoint()` returns the admitted URI,
`CONNECT_DEADLINE_MILLIS` bounds the whole operation, and `MasterDiscoveryException`
(with its `Reason`) reports fail-closed discovery. Every caller was migrated; no URI
overload is retained. DNS types stay package-private. This changes the unpublished 0.7
candidate; the normalized pin is regenerated in place and the descriptor/runtime
version remains 0.7.0.

Before changing a future candidate surface on a development branch, follow these steps.

1. Run `TestModApiSignatureSurface` and inspect every added or changed line.
2. Annotate every newly reachable engine type.
3. Narrow third-party signatures to JDK or engine-owned contracts instead of
   allowlisting dependencies.
4. Add a JDK type only to the explicit platform allowlist after compatibility
   review. Package-prefix exemptions are forbidden.
5. Regenerate the sorted LF snapshot and rerun the Javadoc, SDK packaging, and
   maintained sample tests.

On PowerShell, write a comparison copy under `target`. The snapshot tool
needs both compiled engine classes and ASM. Keep published pins read-only.

```powershell
mvn "-DskipTests" compile
mvn dependency:build-classpath "-Dmdep.outputFile=target/mod-api-snapshot-classpath.txt"
$cp = "target/classes;$((Get-Content target/mod-api-snapshot-classpath.txt -Raw).Trim())"
java -cp $cp com.openggf.mods.code.ModApiSignatureSurface --snapshot |
    Set-Content -Encoding utf8NoBOM target/mod-api-snapshot.txt
```

The commit-message and CI policy hooks require the candidate pin when a `@ModApi`
source changes its retained declarations. Both shell and PowerShell track nested
owners: a private or package-private nested implementation, including public
members beneath it, contributes only when retained declarations reference its
name or it carries `@ModApi`. Public/protected nested types and implicitly public
interface members remain guarded. References follow annotations, signatures,
generic bounds, record components and sealed permits, including source-local
subtypes of a sealed type with inferred permits. Each retained declaration carries
its complete enclosing type path; retaining ancestor headers alone does not
preserve which owner declares a nested type or member.

Comments and ordinary executable bodies are excluded; declaration continuations,
annotation values/defaults and compact-constructor annotations are retained.
Ordinary field initializer values and bodies are excluded. `snapshotLines()` pins
field owner, modifiers, generic type, name and annotations; it does not read a
field or constant value. All declarators and their individual array dimensions
remain in the staging comparison, including after multiline/lambda/anonymous
initializers. Annotation defaults and annotation values remain pin content.
Enum bodies remain conservative because enum constant subclasses can enter the
sealed closure. Unrecognized annotated generic initializer syntax also falls
back to complete source rather than guessing at declarator boundaries.
Simple-name collisions may retain an otherwise hidden type. When an established
internal-terminal projection applies, Unicode escapes fail closed at that earlier
boundary rather than guessing terminal identity. Otherwise Unicode escapes,
non-ASCII identifiers and unbalanced lexical scopes compare the complete source
rather than silently discard a declaration; Unicode punctuation in comments and
literals is supported. This source-only staging heuristic does not resolve
cross-file references, imports or the curated compiled inventory, and does not
evaluate constant expressions used by annotations/defaults.
`TestModApiSignatureSurface` remains the exact recursive contract check; a hook
pass alone does not prove pin equality or waive that check.

The R2 policy correction (2026-10-18) rejected the flat declaration emitter in
`6df0c52ba218b2b18ed25b94ad48c3a305d41c6d`: moving `Api$A$B` to `Api$B`
kept identical declaration text despite changing the compiled type identity.
Before changing either hook, the focused Python tests
`SnapshotPolicyTests.test_retained_nested_type_owner_movement_requires_pin` and
`SnapshotPolicyTests.test_retained_nested_type_owner_movement_accepts_changed_pin`
each produced four failures: shell and installed PowerShell, each in `commit-msg`
and `ci-push`. The former wrongly admitted the move without a pin; the latter
wrongly rejected a changed candidate pin as having no detectable surface change.
Run either identity with `python3 -m unittest tools.testing.test_release_snapshot_policy.<identity> -v`.
Owner paths now distinguish these declarations without making hidden
implementations part of the surface. The safety harness reports missing `pwsh`
as explicit skipped PowerShell subtests while still executing the shell checks.

The R3 reconciliation (2026-10-18) rejected the R1/R2 assumption that public
initializer values should demand a pin. The authoritative field emission in
`ModApiSignatureSurface.snapshotLines()` includes no initializer/constant value;
changing a preset value differs from changing a declaration annotation/default.
Root reported one genuine HCZ R67 composed run with the exact `6970113` shell and
PowerShell hooks and composed test SHA-256
`2436906789946fd0c2c76661ca814a4e73167f9c77812e3cb464d67b58c6d856`:
66 tests in 138.763 seconds, eight failing subtests, zero errors/suite skips.
Each of these retained identities failed in both shell and installed PowerShell
7.6.5, expecting admission but receiving a candidate-pin requirement:

- `test_actual_game_rules_preset_initializer_change_does_not_require_pin`
- `test_class_multiline_initializer_does_not_capture_following_private_body`
- `test_record_initializer_lambdas_arrays_and_multiple_fields_keep_only_declarations`
- `test_record_preset_initializer_and_implementation_bodies_do_not_require_pin`

That composed old-red run was retained as evidence, not repeated unchanged.
The seven retained HCZ tests and their two staging helpers were imported exactly;
all 39 pre-existing HCZ test bodies remain unchanged. Only the newer
`test_public_field_initializers_remain_conservative` oracle was corrected and
renamed to `test_public_field_initializer_values_do_not_require_a_pin` to match
the compiled exporter. Field name/type/modifier/annotation/declarator changes
still require a changed candidate pin; initializer exclusion does not waive the
compiled signature guard or expand the hook into a full Java resolver.

R3 read-back also found that array defaults next to punctuation could be mistaken
for executable bodies. The new
`test_annotation_default_arrays_at_punctuation_boundaries_remain_pin_content`
produced 24 genuine focused failures before the token-boundary correction: three
layouts, both pin operations, shell/PowerShell and commit-message/CI modes. A
Java keyword boundary, rather than surrounding whitespace, now identifies
`default`; these values remain part of the pin when ordinary preset values do not.

The R4 correction (2026-10-18) preserves the rejected R3 candidate
`5d115a0e5d2bcc5f56859e7b752717534f9ef9cc`. Its independent review reported four
genuine failing subtests: shell and installed PowerShell, each in `commit-msg`
and `ci-push`. In `public static final Object VALUE = new <String, Hidden> Box();`
with a private generic-constructor `Box` and private `Hidden`, changing the public
member `Hidden.value` from `int` to `long` wrongly required a pin. The lexer
recognized type arguments after a class name but not directly after `new`, so
their comma ended initializer omission and leaked `Hidden` into reachability.
Both hooks now recognize that Java keyword boundary before constructor type
arguments, including adjacent `<` and comment-separated layouts. This retains
the existing comparison/generic-invocation handling and conservative unknown
syntax fallback; it does not resolve Java types or change compiled authority.
The independent four-subtest result supplies pre-edit evidence without repeating
the unchanged full suite. The new tests
`test_explicit_constructor_type_arguments_do_not_expose_hidden_implementation_types`
and `test_explicit_constructor_nested_generics_preserve_following_field_declarators`
exercise the actual reproducer, nested constructor/class type arguments and
multiple declarators. Initializer values/references remain excluded, while
following field names, removal, types, modifiers, dimensions and method signatures
reject an unchanged pin and accept a changed candidate pin. All previous 70 test
bodies and helpers are preserved.

The final `python3 -m unittest tools.testing.test_release_snapshot_policy -v`
run passed all 72 tests in 173.600 seconds, with zero failures, errors or suite
skips. Paired shell/installed PowerShell 7.6.5 execution covers 59 policy test
identities; the remaining coverage is 11 tree-audit tests, one audit CLI test and
the missing-PowerShell reporting control (which captures two expected skips
internally). The two new identities exercise 20 source-change cases across both
implementations and both policy modes: 80 actual policy checks. Shell/PowerShell
syntax, LF and diff checks passed. No engine/JVM validation was run for this
bounded source-hook correction; the compiled signature guard remains required
when the delivery components are composed.

Release packaging generates exact-inventory Javadoc and attaches
`openggf-mod-sdk` and `openggf-mod-sdk-javadoc` classifier jars beside the engine
artifact. Architecture guards ignore only the `@ModApi` marker edge and the
release tool's exact inventory lookup; the annotation does not establish runtime
ownership.

The 0.8 promotion retires the mutable 0.7 pin. Published pins use the
full-version form `mod-api-signatures-MAJOR.MINOR.PATCH.txt`. Change the
descriptor, `ModApiVersion.CURRENT` and pin inventory together. The published
API line must equal `masterLine`. A later engine accepts a manifest when
`engineApiRange` contains its current contract or a retained published
contract. See the [Dec 25 runbook](../project/v0.8-mod-api-publication-runbook.md)
for the first rollover.

On a later configured release line,
additions are allowed but removals and signature changes are not. A maintenance
patch on the same release line must have exactly the same recursive surface as the
previous published baseline. Any incompatible successor requires an explicit
migration and compatibility decision.

New creator APIs should prefer narrow engine-owned facades and immutable value
types. A public or protected signature may not leak an unannotated engine type or
an unreviewed third-party type. Before publication, removals, narrowing changes,
record-shape changes, and unannotation require intentional candidate review and a
pin rewrite; after publication they require an explicit compatibility decision.

## Level event provider candidate migration

The unpublished 0.7.0 candidate removes
`LevelEventProvider.restoreEventOwnedObjectsAfterPlacementReset()` and its mod
wrapper. Mods that implemented or called this method should remove the override
or call and rebuild against the candidate. Native level startup keeps the
installed event objects through the first dispatch. The normalized 0.7
signature pin removes the method.

## Game contract candidate migration

The reviewed unpublished 0.7 candidate intentionally moves the complete annotated
abstract class `com.openggf.data.Game` to `com.openggf.game.Game`, beside
`GameModule`, `ModGame` and `StandaloneGameSpec`. Its twelve abstract methods,
implicit public constructor, checked exceptions, generic sound map, nullable ROM
contract and default no-op runtime-art callback are preserved. No forwarding class
is provided. The standalone owner wrapper keeps its existing identity, fault and
ROM boundaries and inherits the same no-op runtime-art callback.

This changes class identity, `ModGame`'s superclass and factory/getter JVM return
descriptors. Replace explicit imports and rebuild all compiled mods, donor
implementations and callers against matching SDK and engine artifacts. Callers
using inferred types and declarative standalone specifications also need rebuilding.
An unchanged `>=0.7.0 <0.8.0` manifest cannot distinguish the old binary contract;
this migration does not add automatic rejection of every old binary. Existing
native compiled-mod policy is unchanged. See the
[creator migration](../modding/getting-started.md#game-contract-import-migration)
and [standalone guidance](../modding/standalone-games.md).

This is an intentional incompatible candidate-pin rewrite. `ModApiVersion.CURRENT`
remains `0.7.0`; the release descriptor stays byte-identical with candidate status,
`develop`/`next` and no published baseline. Regeneration changes exactly 26 old
Game-bearing rows to 26 renamed rows, preserving the 22,482 unique sorted rows and
1,246 annotated types/classfile markers. The accepted art-provider migration's 14
rows are disjoint. Curated roots, internal terminals and platform allowlists stay
unchanged. Qualified retention as a compatibility-sensitive loader boundary was
reviewed; intact relocation earns the candidate migration because this contract
assembles source-backed levels and runtime capabilities rather than low-level bytes.

## Player-art provider candidate migration

The reviewed unpublished 0.7 candidate intentionally relocates both complete
`@ModApi` interfaces to their existing sprite-art domain:

| Previous import | Replacement import |
| --- | --- |
| `com.openggf.data.PlayerSpriteArtProvider` | `com.openggf.sprites.art.PlayerSpriteArtProvider` |
| `com.openggf.data.SpindashDustArtProvider` | `com.openggf.sprites.art.SpindashDustArtProvider` |

This breaks old source imports and compiled interface names, including the return
descriptors of donor factories. Rebuild all compiled mods, donor implementations
and callers against the same updated engine candidate; old candidate binaries are
retired, with no forwarding interfaces. An unchanged manifest `engineApiRange`
accepting `0.7.0` cannot distinguish the old binary contract from this replacement.
See the [creator migration steps](../modding/getting-started.md#player-art-provider-import-migration).

This is an intentional incompatible candidate-pin rewrite under the unpublished
policy above, not an API-neutral refactor. `ModApiVersion.CURRENT` remains `0.7.0`;
its description records the break. The release descriptor is byte-identical:
`candidate`, no published baselines, and the existing `develop`/`next` topology.
There are exactly 14 removed signature lines and 14 replacements differing only
in the two provider FQNs after sorting. The recursive annotated inventory retains
its cardinality, canonical `Palette`/`SpriteArtSet` closure, roots, internal
terminals and platform allowlist. The palette method retains its default-null
body and its existing declaration without a checked exception; the two art-load
methods retain `throws IOException`.

Construction and donation stay with game modules. Supplied-ROM scene decoding,
configured donor selection, registered mod suppliers, palette refresh/order,
Tails banks, aliases and restoration retain their existing implementations.
No factory, registry, callback, facade or model replacement is introduced.

## Game policy ownership candidate migration

The reviewed unpublished 0.7 candidate moves game-wide behavioural rules from the
physics provider to the module ([design](designs/2026-11-15-game-policies.md),
0.8 roadmap Milestone 1). `GameModule.getPolicies()` is a new abstract method
returning the immutable `com.openggf.game.rules.GamePolicies` record.
Slice 1 introduced `GameRules rules`. `GameModule.getRules()`,
`DelegatingGameModule.getRules()` and the abstract `PhysicsProvider.getRules()` are
removed, `PhysicsProvider.fixed` drops its `GameRules` parameter, and
`StandaloneGameSpec` gains `policies()` and `Builder.policies(GamePolicies)`
(defaults to Sonic 2-compatible game and audio rules).
`CrossGameFeatureProvider.getHybridRules()` becomes `getHybridPolicies()`.
`GameRules` and its narrow records are unchanged.

Creators move rule edits from physics wrappers to `getPolicies()`; patches built on
`DelegatingGameModule` inherit the base value. Rebuild compiled mods: the removed
methods and changed `fixed` descriptor are binary-incompatible, and an unchanged
`>=0.7.0 <0.8.0` manifest cannot distinguish the old contract. The maintained
standalone samples, the `infinite-sonic` and `sonic-survivors` examples and the
creator guides change in the same commit.

Slice 2 adds the required `AudioRules audio` component. Supply the base value when
a patch changes only `GameRules`. Standalone games can use `AudioRules.DEFAULT`.
Move playback-mode overrides and the SMPS fade timing from `GameAudioProfile` to
the module's `AudioRules`. The profile still supplies ROM catalogues, loaders and
driver services. Direct users of `AudioManager.setAudioProfile(profile)` move to
`setAudio(profile, rules)`. The record constructor, removed profile methods and
changed installation method require recompilation against the regenerated
candidate pin. The release descriptor and `ModApiVersion.CURRENT` remain
at unpublished candidate 0.7.0. The donation composer is engine-owned.

## 0.7 reset inventory

The reset removed provisional compatibility shims before establishing the first
baseline. The signature pin tracks the current creator API. This is the
historical inventory of removed members.

- Legacy `CheckpointState.RewindState` constructor
- Legacy `CameraSnapshot` constructor
- Legacy `GameStateSnapshot` constructor
- Legacy `WaterSystemSnapshot.DynamicWaterEntry` constructor
- Legacy `CollisionRules` constructor families
- Legacy `ObjectInteractionRules` constructor
- Legacy `PlayerAnimationRules` constructor
- Legacy `PlayerCapabilityRules` constructor
- Legacy `RingRules` constructor families
- Legacy `SidekickCpuRules` constructor
- Legacy `PerObjectRewindSnapshot.SidekickCpuRewindExtra` constructor
- Legacy `PerObjectRewindSnapshot.PlayerRewindExtra` constructor
- Legacy `ModZoneContribution` constructor
- Legacy `PlayableSpriteMovement.RewindState` constructor
- Legacy `PlayableSpriteController.RewindState` constructor
- Legacy `TraceMetadata` constructor
- `SpriteManager.drawUnifiedBucketWithPriority(int, GraphicsManager, Runnable, Runnable)`
- `ObjectManager.snapshotPersistentDynamicObjectsForTransition()`
- `AbstractPlayableSprite.mgzTopPlatformCarrySolidContactObject`
- `AbstractPlayableSprite.mgzTopPlatformSpringHandoffPending`
- `AbstractPlayableSprite.mgzTopPlatformSpringHandoffXVel`
- `AbstractPlayableSprite.mgzTopPlatformSpringHandoffYVel`

Zone declarations use named `ModZoneContribution.singleAct(...)` and
`multiAct(...)` factories.

## Historical development corpus

The following dated documents preserve development history and scope provenance.
They are not current version authority:

- `docs/superpowers/specs/2026-07-10-mod-support-format-security-contracts.md`
- `docs/superpowers/specs/2026-07-13-example-mods-design.md`
- `docs/superpowers/specs/2026-07-14-flappy-native-tails-design.md`
- `docs/superpowers/specs/2026-07-14-mod-gap-fixes-design.md`
- `docs/superpowers/specs/2026-07-14-rom-art-remix-sample-design.md`
- `docs/superpowers/specs/2026-07-14-s3k-mod-zone-adapter-design.md`
- `docs/superpowers/specs/2026-07-22-mod-api-0-7-reset-design.md`
- `docs/superpowers/plans/2026-07-13-mod-rom-art-intake.md`
- `docs/superpowers/plans/2026-07-13-sample-flappy-mod.md`
- `docs/superpowers/plans/2026-07-13-sample-platformer-mod.md`
- `docs/superpowers/plans/2026-07-14-mod-gap-fixes.md`
- `docs/superpowers/plans/2026-07-14-mod-gameplay-policies.md`
- `docs/superpowers/plans/2026-07-14-native-tails-flappy.md`
- `docs/superpowers/plans/2026-07-14-rom-art-remix-sample.md`
- `docs/superpowers/plans/2026-07-14-s3k-mod-zone-adapter.md`

The root release-policy descriptor is the sole current Mod API version authority.
The maintained
creator workflow and format documentation begins at
[`docs/modding/index.md`](../modding/index.md).

The KiS2 touch continuation adds explicit `glideAttacksEnabled` player capability
and `bossHitEndsActiveGlide` interaction components to the unpublished 0.7
candidate. Rule producers pass both values explicitly. No older constructor
overload is retained; the current candidate signature pin is regenerated in
place and the descriptor/runtime version remains 0.7.0.

Player rewind snapshots now distinguish an actual solid-contact binding from a
zero placed-object ID. Event-created S3K solids can use ID zero; clearing contact
also leaves the ROM interact slot intact. `PlayerRewindExtra` carries the explicit
binding bit (alongside the campaign’s captured tile priority and display bucket),
and `AbstractPlayableSprite.hasLatchedSolidObjectBinding()` exposes
it to restore reconciliation. This updates the unpublished 0.7 candidate pin in
place; the descriptor and runtime version remain 0.7.0, with no published baseline.

`PlayerRewindExtra.forcedInputMask()` keeps its `int` signature but now carries
two bytes of the forced logical pad word: the held byte (`Ctrl_*_held_logical`)
in bits 0-7, as before, and the separate pressed byte (`Ctrl_*_pressed_logical`)
in bits 8-15. Scripted objects such as loc_86334 can hold a button without
pressing it, so the two bytes differ. A creator reading the value as a held mask
should mask it with `0xFF`. The signature pin is unchanged; the descriptor and
`ModApiVersion` description remain unpublished candidate `0.7.0`, and no published
baseline changes.

Player raw-frame ownership now separates object scripts from player abilities.
`AbstractPlayableSprite.setAbilityMappingFrameControl(boolean)` and
`PlayerRewindExtra.abilityMappingFrameControl` preserve that distinction through
rewind, while the existing raw-frame query continues to cover both owners.
The unpublished 0.7 candidate pin is regenerated in place; the release descriptor
and runtime API version remain 0.7.0, with no published baseline changed.

The unpublished 0.7 candidate also exposes `GameModule.gameplayStepsPerFrame()`
(default one, delegated by `DelegatingGameModule`). Interactive forward level play
accepts 1–32 complete simulation steps per presentation frame. Fractional-rate
accumulators belong to a registered module rewind adapter. Canonical `GameLoop.step()`
remains one tick for deterministic tools and traces; pause, rewind, externally driven
movies, transitions and non-level scenes retain their existing pacing. The candidate
version remains 0.7.0 and its normalized pin is regenerated in place.

`GameModule.scriptedRewind()` (default `null`, delegated by `DelegatingGameModule`)
returns a `com.openggf.game.rewind.ScriptedRewind`, which lets a module run the live
rewind itself in level play: the host records history whenever one is returned, rewinds
while `requested()` holds (`stepsThisFrame()` steps per presentation frame, stopping at the
first step whose restored state passes `reachedTarget()` or at the history floor), then
calls `ended(boolean)`. The player's live rewind setting still alone arms the rewind key,
and stock modules return `null`, so their rewind is unchanged. Additive to the unpublished
0.7 candidate; the descriptor and `ModApiVersion` remain 0.7.0 and the pin is updated in place.

`GameModule.gameplayAudioPlaybackRate()` supplies the matching continuous audio
rate for interactive custom pacing, delegated through `DelegatingGameModule`.
The host bounds it to 1–32 and releases ownership outside paced play. This is an
additive change to the unpublished 0.7 candidate; the descriptor and
`ModApiVersion` remain 0.7.0 and the normalized candidate pin is updated in place.

`TitleScreenProvider.startZoneIndex()` (default 0) lets a title choose the zone a
one-player exit starts on (act 0; out-of-range values start zone 0), and
`GameModule.showsTitleCardActNumber(int, int)` (default true, delegated by
`DelegatingGameModule`) lets a module hide the act number on Sonic 1 and Sonic 2
title cards. Both are additive to the unpublished 0.7 candidate; the pin is updated in place.

`GameModule.onNewGameFromTitle(GameStateManager)` supplies game-owned initialization
after the shared title/level-select new-game reset. Its default is inert and
`DelegatingGameModule` forwards it to the wrapped module. S1 uses it to clear its
emerald inventory and special-stage cursor, matching `PlayLevel`; Continue and
ordinary level resets do not invoke it. This is additive to the unpublished 0.7
candidate: the normalized pin is updated in place, while the descriptor,
`ModApiVersion` and published pins remain unchanged.

`GameModule.requiredDisplayAspect()` (default `null`) names a `display.aspect` preset
the session requires; interactive launches apply it as a session override after patch
resolution, so the master title restores the player's aspect and trace test mode still
resolves native 4:3. `GameModule.suppressesLevelSelect()` (default `false`) makes the
host ignore `LEVEL_SELECT_ON_STARTUP`, route a title level-select exit to one-player
play, and ignore the in-level level-select key. `GameModule.requiresSkippedActIntros()`
(default `false`) makes interactive launches pin the skip of scripted act intros (the S3K
skip-intros setting) as a session override, cleared at the master title like the aspect.
All three are delegated by `DelegatingGameModule` and additive to the unpublished 0.7
candidate; the pin is updated in place.

Putt Putt Paradise's course controller and bounded scene values extend this same
unpublished candidate. Atlas residency lookup and packed `PatternVersion` data
remain engine-internal presentation details; creators use the ROM-backed scene
contract instead. The candidate pin is regenerated in place when removing the
initial internal-sampler exposure; version/status and published pins are unchanged.


Final Putt Putt Paradise polish keeps the mutable candidate controller facade
semantic: `CourseControl.PlayerState` / `playerState`, `launchRolling` with native
signed 8.8 velocities, and explicit `loadLevel(zone, act)` replace provisional
ball/loft/EHZ-specific operations. Exact registered character construction is
completed before the single live roster is replaced. Sound, shot limits and
scoring remain creator-owned. `MenuInput.Pointer` adds shared logical menu mouse
coordinates without adding a window handle to the creator signature. Both changes
are represented by the regenerated `0.7` candidate pin; published pins and the
release policy descriptor remain unchanged.

The final presentation follow-up adds the bounded `RewindPresentation` record
and optional controller request to the mutable 0.7 candidate. Default/null
requests retain stock rendering. This is a view-only value: native admission,
world checkpoints and undo permission remain unchanged. Candidate pins and
`ModApiVersion` are refreshed while the release descriptor is retained; API version/status
and immutable published baselines do not change.

The turn-handoff follow-up adds `ButtonPrompts` (with its `Button` enum) and
`CourseControl.buttonLabel(player, button)`. A prompt names one local player's own
binding on that player's last intentional device: the bound key ("Space", "Right
Shift"), or the physical pad button that produces the action in the assigned pad's
family ("X", "Square", "West"); `REWIND` names the shared rewind key or the primary
pad's bumper. Labels are presentation values derived from live bindings and never
alter input, replay rows or gameplay. The regenerated 0.7 candidate pin adds 17
signature lines; `ModApiVersion` documents the capability; the release descriptor,
API version/status and published baselines are unchanged.

The scene-prompt follow-up adds one default method, `SceneContext.buttonLabel(button,
controller)`, so scenes (which track their own last device from physical input) name
player 1's bound key or assigned pad's physical button for the device they show. It reads
the same live bindings and pad families as `ButtonPrompts`; contexts without live input
(before the first tick, headless and test contexts) return empty and callers name the
Genesis button. The 0.7 candidate pin adds that one signature line and `ModApiVersion`
documents it; the release descriptor (`currentApi=0.7.0`, candidate), API version/status and
published baselines (none) are unchanged.


Shot-audio follow-up promotes bounded reverse presentation into the mutable 0.7
candidate. `SceneReplay` records immutable value scenes with adaptive interior
sampling; `CourseControl.recordAudioReplay` returns a session-owned `AudioReplay`
that records the final heard PCM and reverses it at the caller's view rate.
The producer retains ownership of PCM buffers, cursors and sink transitions.
Neither resource supplies gameplay state or changes developer rewind ownership.
Creator rules still select permission, duration, checkpoint restore and score
refund. Session teardown closes forgotten audio resources even after a creator
cleanup failure. The candidate signature pin and `ModApiVersion` commentary are
updated together; the release descriptor, candidate version and published pins
remain unchanged. See the [creator replay recipe](../modding/content-mods.md#replay-a-view-and-its-audio).

Mod scenes add the `com.openggf.mods.scene` package to the candidate surface:
`ModScene`, `ModSceneFactory`, `SceneContext`, `SceneCanvas`, `SceneDraw`, `SceneImage`,
`SceneSprite`, `SceneArt`, `SceneRomArt`, `SceneSpriteSet`, `RomSpriteRequest` (with its
`Compression` and `DplcLayout` enums), `SceneBackdrop` (with its `Band` record),
`SceneLevelStage`, `SceneMouse`, `SceneButtons`, `SceneKeys`, `DebuggableScene`,
`SceneAudio` and `SceneStorage`, plus
`ModContext.registerStartupScene`, `ModContext.requireDisplayWidth` and
`GameMode.MOD_SCENE`. The mouse wheel stays off the pinned `InputHandler`: the engine-internal
`control.MouseWheel` (one per input handler, `MouseWheel.of(input)`) collects scroll movement
for whichever screen reads the mouse, the master title or a scene. The engine finds the registered scene as the effective module's
`getGameService(OwnedSceneFactory.class)`, so native scene discovery does not depend on mod host implementation types.
`mods.code.OwnedSceneFactory` is engine-internal and only that package can construct it, so a
patch cannot forge a scene's owner or run one outside the owner's fault boundary; a
`ModSceneFactory` served under its own type is ignored. The creator package holds only the API;
the host (`ModSceneHost`, `SceneServices`, `SceneRomArtFactory`, the renderer, recording canvas,
texture cache, storage, PNG and sprite rasterisers) lives in the engine-internal
`com.openggf.mods.scene.host` package, which no signature reaches. It reads image pixels
through `SceneImage.pixels()` (one copy per upload) and builds `SceneMouse` values through a
private-constructor lookup, so the API types need no package-private hooks. `GameLoop`'s scene
entry points are package-private for the same reason. The engine closes an open scene at shutdown (so `ModScene.exit` runs) and
deletes a scene image's GPU texture once the image goes 120 frames undrawn, uploading it again
if it is drawn later.

Value types are built to evolve without breaking callers: `SceneDraw`, `SceneMouse` and
`SceneLevelStage` are final classes rather than records, so no canonical constructor is pinned.
`SceneDraw` is built only from `plain()` and its `with...` methods; `SceneMouse` only by the
engine (`none()` for tests), with left and right `Down`/`Pressed`/`Released` edges and
`lastInputWasMouse()` (the latest input was the mouse rather than a key or pad press) in place
of the old latching `active`; `SceneLevelStage` keeps its `(x, floorY, width, floor)`
constructor and gains value equality. `RomSpriteRequest` stays a record but its constructor
rejects a null DPLC layout, a DPLC address below `-1` and a size on compressed art, and gains
the `uncompressed` and `compressedWithDplc` factories. Images built from pixels have one
constructor, `new SceneImage(width, height, argb)`; `SceneArt` keeps `png` and `rom`.

Input and drawing helpers replace the raw numbers and loops scenes used to copy.
`SceneButtons` (the pad's own `SACBRLDU` bits) and `SceneKeys` (the engine's GLFW key codes
under stable names) are constant holders; no signature names them, so they are curated roots
in `ModApiSurfaceInventory`. `SceneContext.buttonDown`, `buttonPressed` and `buttonRepeated`
read player 1's pad by those bits; `buttonRepeated` uses the engine menus' own repeat
(`control.MenuRepeat`, now a public engine-internal class: 24 ticks, then every 4). Scenes
settle the back button on the Genesis convention: in a scene `input().menuAccept()` is A, C or
Start and `menuBack()` is B (the engine's own menus keep C as back). `SceneCanvas.drawBackdrop`
(a window and a full-screen overload) draws a `SceneBackdrop` exactly inside its rectangle as
default methods built on `drawRegion`, so test canvases need not implement them.
`SceneRomArt.tiles(address, compression, firstTile, widthTiles, heightTiles, columnMajor,
palette)` decodes raw 8x8 tiles in row or column order. A palette-lines helper was considered
and left out: it would save one `System.arraycopy` per line.

`ModContext.requireDisplayWidth(width)` lets a patch mod fix its session's logical width to a
`display.aspect` preset width without a `GamePatch`: the frozen `ModRegistrationPlan` carries
the preset name (a new trailing component with a compatibility constructor for the previous
shape) and `ModBackedGamePatch`'s module returns it from `requiredDisplayAspect()`, so the
existing session-override and window-refit path applies it. Registration rejects other widths,
a second call and standalone manifests. `DebuggableScene` is an optional `@ModApi` interface
(`boolean debugJump(String)`) a scene implements so tools reach its screens without
reflection; the engine-internal host's `debugJump(String)` runs it inside the owner's fault
boundary through `OwnedSceneFactory`.

`SceneContext`, `SceneCanvas`, `SceneArt`, `SceneRomArt`, `SceneSpriteSet`, `SceneStorage` and
`SceneAudio` are implemented by the engine; creators use them (and may fake them in tests) but
the candidate may add methods to them. `SceneRomArt`'s zone pictures are abstract methods with
an explicit support query instead of defaults that returned `null`: `hasZonePictures(zone, act)`
is true exactly where `zoneBackdrop`, `levelOverview(zone, act, maxHeight)`,
`levelStages(zone, act, width, headroom, maxRise)` and `levelForeground(zone, act, x, y, width,
height)` produce pictures. Today that is five Sonic 3 & Knuckles acts, each in one
representative presentation state its Javadoc names (AIZ1 after the intro, AIZ2 as a fresh act
2 load, HCZ1 below the waterline, LBZ1 as loaded, SSZ1's backdrop as the cloud sea); they are
the acts the Slay the Robotnik example visits, and further acts or states are extension points.
`hasTitleCard(zone, act)` and `titleCard(zone, act)` return an act's stock title card as four
sprites (banner, zone name, "ZONE", act) from the card's own KosM art and mappings
(`game.sonic3k.titlecard.Sonic3kTitleCardArt`, reusing `Sonic3kTitleCardMappings` and the VRAM
layout `Sonic3kTitleCardManager` loads), with the ROM's slide-in, hold and exit timings
documented so a scene can animate it; Sonic 1 and Sonic 2 have neither yet. Stages come from the
engine-internal `level.render.LevelFloorScanner`, which reads the act's primary-path collision
the way a floor sensor does (layout cell, block, chunk descriptor flips and solidity bits, solid
tile height) and never touches a live level. The stock implementation converts values from the
engine-internal `level.render.ZonePictureSource`, which a game module offers as
`getGameService(ZonePictureSource.Factory.class)` (shared engine code has no per-game switch);
for S3K, `Sonic3kZoneArt` builds a detached
level from explicit inputs (no session, settings or live graphics), primes animated tiles into a
private tile array and rasterises on the CPU with `PlaneRasterizer`. Keeping the source in
`level.render` leaves `game` free of `mods` dependencies (the ArchUnit cycle ratchet). These are
in-place changes to the unpublished 0.7 candidate; the descriptor and `ModApiVersion` remain
0.7.0 and the normalized pin is updated in place.

### Mixed-ROM rhythm scenes

Sitar Hero extends the unpublished 0.7 candidate with `SceneArt.availableGames`
and `rom(gameId)`, `SceneContext.physicalInput` and `music`, immutable
`PhysicalInput`/`PhysicalInputEvent`/`PhysicalGamepad`, and the bounded
`SceneMusic`/`ScenePreparedMusic`/`SceneNoteEvent`/`SceneMusicPart`/`SceneMusicPlayer`
contracts. Existing scene implementations retain their default legacy behavior;
the production host supplies the new capabilities. The normalized candidate pin gains 183 additive signature lines and
is regenerated in place, with descriptor/runtime version still 0.7.0 and no
published baseline change.

The physical input values live in the canonical `control` package. Input capture
does not depend on `mods`; the scene host consumes those values through the
existing `mods -> control` boundary, without introducing a parallel device model
or expanding the frozen package-cycle baseline.

`baseGame: any` expands shared startup scenes or typed mutator catalogues into
separately indexed stock-game plans. A mutator catalogue may register concrete
stock-game decorators; each expanded plan receives only its own game's decorators.
Objects, zones, characters, art overrides and zone-specific gameplay policies
remain forbidden in an `any` transaction. Scene-only registration cannot add
ordinary game patches. Extra ROMs are
scene-owned catalog views; active session ROMs are borrowed, and disassembly
assets are never runtime fallbacks. S1/S2 detached stock pictures use explicit
ROM inputs, including first-frame animated tiles, without graphics/session
mutation.

The host's final-PCM override `audio.presentation.ScenePcmSource` is an explicitly
audited engine-internal terminal reached through the legacy `AudioManager` root.
Its members remain outside the creator signature surface and SDK, although
the legacy host method names the type; creators receive bounded song preparation and player operations instead of arbitrary mixer injection. The
engine-internal pin adds that one type; platform allowlists stay unchanged.
Music judgments follow consumed samples, input follows monotonic observed events,
and the example alone owns curated charts, GH III reference rules and calibration.
No diagnostic/trace rows become gameplay authority.

### Bounded native placement plans

The unpublished 0.7 candidate adds `ModContext.registerLevelPlacementPlan` and
immutable `LevelPlacementPlan`/`Bounds`/`ObjectAddition`/`RingAddition` values. The registration
publisher derives owner and base game from the frozen transaction. Its opaque
`RegisteredLevelPlacements` service is engine-internal, has no public constructor,
and is not recursively reachable from a creator signature. The level assembly
boundary replaces only detached placement lists on the concrete decoded native
level; it does not wrap native S3K levels or supersede prepared/deferred resources.
Runtime validation executes in the registration owner's fault boundary and commits
all active disjoint plans atomically. Added native-ring identities are engine-allocated
above the original decoded identity range, never supplied by creators. The descriptor and runtime version remain
candidate `0.7.0`; the mutable `0.7` pin is regenerated without published baselines.

### Controlled course boss reads and directed attacks

`CourseControl.bosses()` lists the row's live hit-counting bosses by slot as
`BossState` values: centre position, remaining hits, whether the boss is beaten,
whether its native defeat presentation is still playing, and `attackReady`.
`attackReady` is true only while the boss's own state accepts a player attack.
For touch-hit bosses that means a live attackable collision category, which their
routines clear through post-hit invulnerability, entry, defeat and escape. Bosses
struck through solid contact report their own hit window instead, such as Final
Zone's cylinder phase with `BossFinal_HitFlash` clear. `attackCycle` identifies the
attack the boss's own routine is running and changes when the next one begins. By
default it packs `routine` and `routineSecondary`. Emerald Hill's drill car adds its
facing, which `loc_2F484` flips at each turn. The Death Egg Robot reports its body
routine and attack index, which `loc_3D640` advances once per attack. A controller can
use it to allow one reaction per attack without a timer of its own.
`CourseControl.touchBoxes()` lists the row's live touch boxes that the native
touch pass would test against the main player. Each `TouchBox` is a slot, a
semantic `TouchRole` (`BOSS`, `BADNIK` or `HAZARD`), a centre and half-sizes.
Special boxes are left out. Both are read-only views of the frame and expose
no object instances.

`CourseControl.directAttack()` arms one controlled row. The held main player
then meets the native touch response and new solid contacts as an attacking free
player would. Harmful contact cannot hurt him on that row, and the arm clears when
the frame closes. A controller can therefore place its held player against a boss,
and the boss's own hit routine decides the outcome (flash, sound, cooldown, count
and defeat). Bosses whose hit is a solid side contact, such as Sonic 1 Final Zone's
`BossFinal_Eggman_Crush`, take it through their solid routine. The change is
additive to the mutable `0.7` pin. The descriptor and `ModApiVersion.CURRENT`
remain candidate `0.7.0`, and no published baseline changes.

### Controlled course retries and entry art

`CourseControl.restartFromCheckpoint()` runs the native checkpoint reload in
a no-save course with an active checkpoint. It leaves life accounting to the
controller. It rejects calls outside the frame and before checkpoint activation.
The reload replaces the level visit. Resolve services again via
`CourseControl.objectServices()` before requesting a new fade.

`CourseControl.levelEntryArtReady()` reads the active gameplay context's
coordinator during the controlled frame.

`RuntimeArtCoordinator.levelEntryArtReady()` is an additive query with default
`true`. A controlled entry may advance ordinary neutral rows, then release input
only after its presentation and game-owned art producers have finished. The S3K
implementation includes not-yet-submitted terrain, physical and prepared module
work, direct work, unconsumed fresh handoffs, and deferred title/enemy producers.
It submits or services no work and consumes no diagnostic or trace state. The
native coordinator's provider reference is resolved lazily, preserving stock
initialization. Other controlled modes retain their existing input defaults.
This refreshes the mutable `0.7` signature pin and runtime description while the
release descriptor continues to declare candidate `0.7.0`; no published baseline
or version bump is introduced.

### Scene-owned direct peer messaging

`SceneContext.network()` reaches `SceneNetwork`, `ScenePeer`, `ScenePeer.State`
and `ScenePeer.Message` through the recursive creator surface. The default
context method remains unsupported for existing fixtures. These four annotated
types enter the normalized 0.7 candidate pin and exact-inventory SDK Javadoc;
`mods.scene.host.network.ManagedSceneNetwork` and its sockets/selector worker
remain outside that surface. No platform allowlist expansion is required.
`ModApiVersion` remains 0.7.0, matching the unchanged candidate descriptor;
there is no publication or new version baseline.

The transport is explicitly admitted by user host/connect actions, with one
active endpoint, bounded strict UTF-8 messages/queues and one lazy selector
worker per scene. Numeric addresses and `localhost` avoid a resolver whose
native blocking could outlive cancellation. Selector I/O was chosen over
blocking read/write threads because write deadlines and cancellation must
remain enforceable even when a peer stops reading. Scene callbacks only
exchange bounded queues and state. The scene host closes networking on exit
requests and every callback fault, rather than depending on a later caller
cleanup. The [scene handbook](../modding/guides/mod-scenes.md#direct-peer-messaging)
owns framing, deadlines, clock meaning and direct-connect limitations.

### Mutator Lab catalogue expansion (unpublished candidate)

The expansion adds typed scatter, head-presentation, semantic monitor removal,
checkpoint/ring suppression, independent stage-entry gates, defeat knockback and
whole-step speed contributions. Existing `DrySonicGravity` and `PlayerStealth`
constructors remain available. Capability-specific character eligibility and
module-owned native location/option support metadata extend the common settings
contract through backward-compatible default methods. All effects still declare
independent enable, disable and option scopes; placement/death-bank filters require
LOAD. Engine consumers use world-owned semantic ports rather than concrete mod
state. The mutable `0.7` signature pin is regenerated from compiled source;
`0.7.0` remains unpublished and no published baseline changes. Consumer behavior
and the three-game example are tracked in the dated expansion plan.

The unpublished 0.7 native head presentation reserves `PatternAtlasRange.PLAYER_PRESENTATION`
for ROM-derived body/head fragment tiles. Dynamic mod windows continue to start above the
maximum declared native range. `GraphicsManager.playerHeadFragmentBase(int)` assigns a
companion fragment bank to an existing native player bank; it does not change the mod
window budget or authority. `PlayerSpriteRenderer.headProfileId()` identifies reviewed
normal Sonic source art, and `headPresentationReason(int)` exposes an explicit stock-pose
fallback reason (empty for reviewed/empty poses). Anatomical polygons, frame kinds and
neck anchors remain engine internals. The candidate remains 0.7.0, and its normalized
signatures must come from the actual compiled composition.

The unpublished mutator candidate adds a current-world common-screen factory
with four bounded native ROM SFX IDs. It returns the host-owned settings screen
without exposing global engine services. This is an ordinary candidate surface
regeneration; `0.7` remains unpublished, and the final pin is generated from
compiled classes.

`MutatorPolicy.BigHead` gains a `scaleWithRings` record component for a head that
grows from native size at zero rings to its `percent` at 100 native rings. The
original `(int, Target)` constructor remains and declares a fixed size. The host
reads each eligible target's live native ring count at presentation, so rewind and
reloads need no extra state. This regenerates the mutable `0.7` pin with three
additive entries and no removals; `0.7.0` stays unpublished. Saved preferences for
a same-schema mutator that later adds an option take that option's declared
default; unknown options and changed schema versions are still rejected.

`MutatorPolicy.Ringfall` gains a `fullInventory` record component that lifts the
native 32-ring scatter ceiling. The original `(int, int)` constructor remains and
keeps the ceiling. The engine-only spill seams are reached through the
unannotated `RingManagerInternalAccess`, so `RingManager`'s creator surface is
unchanged. This regenerates the mutable `0.7` pin with three additive entries
(constructor, accessor, record component) and no removals; `0.7.0` stays unpublished.

Starting-state and ring hunger mutators add five capabilities: `STARTING_RINGS`,
`STARTING_TIME` and `RING_HUNGER` at LIVE scope, and `STARTING_SCORE` and
`STARTING_LIVES` at LAUNCH scope, so score and lives can only change when a new
game session launches. The sealed `StartingStatePolicy` (records `Rings`, `Time`,
`Score`, `Lives`, with bound constants) and the record `RingHungerPolicy` join
`MutatorPolicy`'s permitted types. Their consumers are engine-owned
(`StartingStateRuntime`, `RingHungerRuntime`) and write through the native counter
owners. Capture hosts use the unannotated `MutatorLaunchRequests`, which is not
creator surface. This regenerates the mutable `0.7` pin with additive entries only
and no removals; `0.7.0` stays unpublished.

## Bounded ROM-part cue candidate

Sitar Hero's fumble follow-up adds `SceneMusicPlayer.PLAYHEAD` and the default
`cuePart(long,int,double,double,double,double)` method. It exposes no PCM, synth,
thread or mod-specific instrument type. The production host mixes at most six
enveloped, pitch-gliding residual fragments, validates duration/rate/gain/balance,
smooths audibility over 4 ms, freezes cues on pause and releases them on stop.
Unsupported legacy hosts decline a cue instead of losing basic playback. The
normalized 0.7 candidate pin gains exactly two additive entries, with no removals.
`ModApiVersion` documents the capability; the policy-generated release descriptor
retains unpublished candidate `0.7.0` and its existing schema/publication state.
See the [creator recipe](../modding/guides/mod-scenes.md) and
[fumble implementation plan](plans/2026-10-08-sitar-hero-fumble-feedback.md).

### Part echo (post-freeze exception)

Sitar Hero's Star Power adds the default `setPartEcho(int,double,double)` method,
the one post-freeze exception approved on 22 December 2026. The production host
runs a bounded ping-pong feedback delay over the selected part's audible residual
(after part muting and whammy), with band-limited repeats, a smoothed send, a
one-second line allocated once per player on first use and nothing allocated per
audio callback. The backing, cues and song clock are untouched; the finite tail
fades the repeats. A player implementation that does not override it ignores the call. The candidate pin gains
exactly one additive entry, with no removals. A mod built against it needs an
engine with the method: on an older engine the call fails with `NoSuchMethodError`.

## Scene music from any supplied ROM candidate

Starpost Valley adds the default `SceneAudio.playMusic(String,int)`. The running game's
songs take the base route. Another supplied game's song takes the existing cross-game
donor route (`AudioManager.playDonorMusic`), under a donor registration scoped to the
scene. The scope is the engine-internal `com.openggf.audio.ScopedDonorAudio`, backed by
package-private `AudioManager` state capture. Closing it restores that key's previous
route and music and sound bindings, so cross-game donation survives the scene. The method
exposes no loader, ROM or driver type. Legacy hosts return false. The int-only
`playMusic`, `stopMusic` and `fadeOutMusic` keep their meaning and act on whichever song
is current. The normalized 0.7 candidate pin gains exactly one additive entry, with no
removals. `ModApiVersion` documents the capability, and the policy-generated release
descriptor keeps unpublished candidate `0.7.0`, as for every additive candidate change.
See the [creator recipe](../modding/guides/mod-scenes.md#5-audio-and-storage) and the
[design note](designs/2026-10-09-starpost-valley.md#331-background-music-engine-addition).

## Stock dash dust recipe candidate

Starpost Valley adds `StockSceneArt.S3K_DASH_DUST`, a named recipe for Obj_DashDust's art
(`ArtUnc_DashDust`, `Map_DashDust`, `DPLC_DashSplashDrown`, player DPLC layout, palette line 0)
on the verified S3&K locked-on ROM. Like the other recipes it is ROM-qualified and decodes the
user's bytes; it adds a private enum constructor for requests that are not compressed art. The
normalized 0.7 candidate pin gains exactly one additive enum-constant entry, with no removals,
and the release descriptor keeps unpublished candidate `0.7.0`. Skid children use
an existing raw uncompressed request for the bank their parent's cue `$15` preloads;
no additional API surface is needed. The descriptor accepts strict `key=value` lines,
so candidate notes belong here, rather than in descriptor comments. See the
[creator recipe](../modding/guides/creator-helpers.md#rom-art-without-repeated-decoding) and the
[design note](designs/2026-10-09-starpost-valley.md#20-rom-art-polish-lane).

## Mod text catalog candidate

`ModMessages` (`com.openggf.mods`) is the owner-bound reader for a mod's own ARB
catalog at `i18n/source/*.arb` and `i18n/locales/<tag>.arb`, reached only through
`ModContext.messages()` and the default `SceneContext.messages()`. It adds four
abstract members (`text(id)`, `text(id, arguments)`, `languageTag()`)
and two accessors to the unpublished `0.7` pin. The implementation,
`ModMessageCatalog`, is engine-only: validation reads the catalog from the mod's
bounded snapshot (64 documents, 1 MiB each, 8 MiB together, the collection-entry
limit for messages), records problems as WARNING findings and degrades a broken
locale or source to English. The host reads reserved `mod.*` and `mutator.*` IDs
for its own mod text, so mutator descriptors and the manifest gain no fields.
`languageTag()` is the player's language as a BCP 47 string (`java.util.Locale` is not
on the platform allowlist); it doubles as the cache key for laid-out text, so there is no
separate revision counter. Catalog content, language lists and message IDs are resources
and internal code, outside the signature pin. See the [creator workflow](../guide/contributing/translations.md#translate-a-mod).

## Scene SFX candidate

`SceneAudio.playSfx(String)` plays a declared one-shot using the scene owner's
trusted namespace. It returns whether playback was admitted; unknown clips,
suppressed playback, closed contexts and hosts without audio return false.
The default preserves silent compatibility with existing context implementations
while still rejecting invalid local names. Patch scenes use the same bounded
manifest validation and launch decode transaction as standalone games.

This adds one entry to the mutable unpublished `0.7` signature pin.
`ModApiVersion` records the capability; the release descriptor retains candidate
`0.7.0` and its existing publication state. See the
[scene guide](../modding/guides/mod-scenes.md#5-audio-and-storage) and
[Eggman's Sky voice record](designs/2026-10-07-eggmans-sky.md#original-system-voice-2026-10-08).

Scene/act round trips extend the same unpublished 0.7.0 candidate: `ActLaunch` and
`ActResult` live in `com.openggf.mods.scene`; `ActExit` lives in `com.openggf.game`,
already shared by scene and level code. `SceneContext.startAct` and `ModScene.resume` are default methods, as is
`ObjectServices.requestActExit`. The destination must be registered by the scene's
owner; the engine validates it inside the scene callback's fault boundary. Launch
records copy team/state collections. A retained scene visit keeps its context and
ROM library, parks audio playback/borrowed routes and releases GPU textures.
Pending level exits are rewindable until consumed; entry uses the normal level-load
boundary and exit reports the non-rewindable mode boundary. The candidate pin is
regenerated in place; no new published baseline or version promise is introduced.

Compact record constructor validation is implementation, already represented by
the canonical component signature. The Bash and PowerShell coupling checks
exclude its body; component and member declaration changes still require the
candidate pin. The exact compiled signature inventory remains the final check.

### Named ROM object art (Starpost Ruins E2)

The unpublished 0.7 candidate adds
`ModContext.registerRomObjectArt(String, LogicalRom, RomArtRequest)` and a
source-qualified `RomArtRequest` constructor/accessor. Its existing constructor
and registration remain Sonic 2 defaults, using the already-open S2 host without
an additional resolver. Cross-ROM intake must use its named logical source.
Named S1 intake uses S1 mapping
pieces, source-specific address bounds and the production `PatchContext` logical
ROM resolver; S1 DPLCs and standalone intake are rejected. Missing logical ROMs
fail the existing creator launch boundary. The mutable 0.7 signature pin and
`ModApiVersion` description are updated together. The strict key=value policy descriptor is verified unchanged:
`currentApi=0.7.0`, `currentStatus=candidate`, with no published baseline.

The Big Head polish keeps the candidate at 0.7.0 and retains the old `BigHead`
`Target` constructors/accessor and five-argument checkbox constructor. Its record
component becomes immutable `afflicts: Set<HeadTarget>`; source deconstruction
patterns must rebuild against the candidate. Additions include independent target
roles, grouped checkboxes and a declarative retired-choice migration. The actual
compiled signature export and normalized candidate pin are updated together;
no published baseline is changed.

The Three Islands background correction adds `SceneRomArt.levelBackground(zone, act)`
and `SceneBackground.draw(canvas, cameraX, cameraY, ticks)`. The provider creates a private
stock scroll handler and ROM-backed presentation plane per view; the host composes native
scanline offsets with complete wrapping instead of guessing parallax from static postcards.
The default returns null for providers without a profile. No live level event state is
consumed, and no engine implementation type enters the creator signature surface. The
unpublished descriptor remains candidate 0.7.0, with `ModApiVersion` and the mutable `0.7`
signature pin updated together (five additive lines, no removed signatures).


## Hosted stock runs and shared network contracts

The unpublished 0.7 candidate exposes `SceneGameplay` and the immutable `mods.run`
contracts for scene-owned stock runs. A scene visit retains its run host across fresh
stock sessions; creator callbacks and ghost-list validation run inside that owner's
fault boundary. Closing or exiting the scene revokes its launch capability, and commands
are restricted to the engine thread. An owner failure ends the run and returns to the
master title instead of resuming the disabled scene.

Reusable `com.openggf.net` client, room-host, identity, protocol and ghost-transport
contracts are explicit annotated API roots. Netty/SQLite operator servers and verifier
tools are outside that surface. `RuntimeException` (typed connection/protocol rejection)
and `IntSupplier` (room capacity callbacks) are individually audited JDK signature types;
no third-party signature or package-prefix exemption is added.

Protocol v3 replaces repeated whole-room membership snapshots with `PlayerUpsert` and
`PlayerLeft` messages after the joining client receives its initial `RoomState`. The
candidate surface therefore adds those two immutable control records and incremental
`RemoteGhostRegistry` hooks. This protocol has not shipped, so v2 compatibility is not
retained. Ghost packet compression is an internal wire encoding: decoded public frame
records and canonical stream hashing remain unchanged.

The mutable `mod-api-signatures-0.7.txt` pin is regenerated against the shared development line's complete
surface, including its existing scene art/audio capabilities. `ModApiVersion` describes
the additions; the policy descriptor remains unpublished candidate `0.7.0` and published
baselines remain untouched.

### Mod audit text-slot and presentation helpers (2026-10-12)

The unpublished `0.7.0` candidate adds owner-handle text `ModSaveSlot`, explicit
load/write results and a creator codec. Incompatible primary bytes never select an
older writable recovery generation; incompatible backups also require explicit
replacement, and unreadable/failed required backups block publication.
Retries retain encoded checkpoints. This is per-file atomic replacement, not a
multi-file transaction. Codec/programming and revoked-handle failures remain faults.
Three Islands and Slay profile formats demonstrate independent consumer adoption.
If a corrupt primary arrives after an absent load, publication still requires explicit
replacement unless the slot holds a genuinely validated recovery generation and
has a configured backup that can preserve it. A no-backup slot also protects corrupt
bytes that arrive after an earlier successful publication.

`SpriteComposition` shares ordered pure sprite placement/bounds while boss recipes
remain local. `SceneCanvasTransform` provides per-draw nested translation/opacity
and restores the prior clip on close. `SceneCanvas.clipBounds` supplies the host clip
state; custom canvases must expose it to use the scope. The mutable `0.7` pin is
regenerated; descriptor version/status and published baselines remain unchanged.
Closing an outer transform revokes all descendant views. Their later close cannot
reintroduce a retired clip; ordinary nested try-with-resources also restores each scope
after a creator fault.

`TitleCardPresentation` supplies pure provider-piece positions; callers retain
their clock, loading hold, release/hurry/completion and missing-piece policies.
`AtlasFont.GlyphCase.EXACT_FIRST` with an explicit fallback retains distinct
upper/lowercase glyphs while existing calls keep uppercase lookup and blank
unknown-character advances. The descriptor was reviewed and retains `0.7.0`
candidate with no published baselines; its strict key/value schema does not carry
surface prose. `ModApiVersion`, curated roots and the exact mutable pin describe
the additions together.


### Player names and looks (2026-10-22)

The unpublished `0.7.0` candidate adds Unicode player text and player looks for Time
Attack and other multiplayer mods. `NameFont` draws any Basic Multilingual Plane text
from bundled, unmodified Fusion Pixel 10px and GNU Unifont glyphs (left to right, no
shaping); `DisplayNames` defines the canonical name every host enforces;
`SceneContext.typedText()` delivers typed code points to scenes. `PlayerAppearance`
carries a base colour and the palette entries that differ from stock in a canonical
wire form, `CharacterLooks` builds body-ramp looks from disassembly-cited tables,
`GhostPose.appearance` colours a ghost and `RunHandle.setPlayerAppearance` recolours
the run's own character through private palette rows. Protocol version 4 adds
`Hello.appearance`, `UpdateProfile` and `PlayerLook`, and `RoomHostHooks` gains a
`ProfileListener`. The descriptor keeps `0.7.0` candidate with no published
baselines; `ModApiVersion`, curated roots and the regenerated mutable pin describe
the additions together.

The October 15 hub polish adds twelve `SonicConfiguration` enum constants for
optional hub music, volume, focused-game history and per-game Continue zone,
act and leader. The normalized mutable `0.7` pin and runtime candidate description
are updated together. The release descriptor was reviewed and remains byte-identical
at unpublished candidate `0.7.0`: ordinary signature regeneration must not edit
its publication or branch policy. No published baseline changes.

### Drowned player routine rule (2026-10-16)

`DrowningBubbleRules` gains `drownInstallsDedicatedPlayerRoutine`. S3K's
`AirCountdown_ReduceAir` installs player routine $C, whose dispatch never runs
`Sonic_Water`/`Tails_Water`, so a drowning S3K player keeps `Status_Underwater`.
S1 and S2 keep the control routine, and its water check still runs.

The record's canonical constructor now takes the flag; the four-argument candidate constructor remains available and defaults it to false. The stock factories in
`GameRules` pass `false` for S1/S2 and `true` for S3K. The normalized mutable
`0.7` pin and the `ModApiVersion` description change together. The descriptor
remains the unpublished candidate `0.7.0`, and no published baseline changes.

### Native-mode host modes (2026-10-22)

The October 22 native-mode host adds four `GameMode` enum values: `OPTIONS`,
`COMPETITION_MENU`, `COMPETITION`, and `COMPETITION_RESULTS`. They are appended
so existing enum positions remain stable. The internal menu, launch and native
participant services are outside the creator surface. The exact mutable `0.7`
pin gains only those four fields, checked against the compiled surface. The
candidate remains `0.7.0`; descriptor topology/status and published baselines
are unchanged. Competition activation still requires a connected native session,
arena and results provider; the mode names alone expose no playable product.

### Blue Spheres host mode (2026-11-12)

The S&K Blue Spheres extra adds one appended `GameMode` value, `BLUE_SPHERES`,
for its native title, level-code menu and results screens. Existing enum
positions are unchanged. The Blue Spheres session, stage generator and
special-stage return route are engine internals outside the creator surface.
The exact mutable `0.7` pin gains only that field; the candidate remains
`0.7.0`, and descriptor topology/status and published baselines are unchanged.

### Sonic CD creator presentation and Peel Out (2026-12-06)

Two appended enum values extend the candidate. `CharacterPresentation.Host.SCD`
lets a character supply Sonic CD's HUD life icon, 1-up face, signpost poses and
results-name glyphs (`Font(SCD, RESULTS)`); CD's title, special stage, time warp
and endings stay native. `CanonicalAnimation.PEELOUT` is an optional
speed-driven sheet key with four slope sets, bound to Sonic CD's top-speed tier;
other hosts and sheets without it keep `RUN`. Existing enum positions are
unchanged. The mutable `0.7` pin gains only those two fields; the candidate
remains `0.7.0`, and descriptor topology/status and published baselines are
unchanged.

### Scene Stageplay cutscenes (2026-12-20)

A full-screen mod scene can play a Stageplay scene and get control back on the same scene
instance. `StageplayCutscene.load(ModContext, String)` reads a compiled `.stageplay` and the
files it names through the owner's bounded `ModAssetRoot` and typed `LoadOp`s during
registration, recording the owner from the context (never from creator input).
`SceneContext.playStageplay(StageplayCutscene, boolean skippable)` starts it after the current
callback; the scene host plays it full-screen through the scene's ROM library, and the same
scene and context receive `ModScene.stageplayEnded(SceneContext, StageplayCutscene.Result)` once,
inside the owner's fault boundary. `Result` carries the asset, an `Outcome`
(`COMPLETED`, `SKIPPED` by player 1 Start, `FAILED` when the scene cannot read a ROM the
cutscene needs), the frames shown and a failure message; other stage failures are engine faults
and propagate. Input is reset at both ends and driver music is restored.
Actors are detached; native player binding stays with `StageplayPlayback`. The mutable `0.7`
pin gains the `StageplayCutscene` type with its nested `Outcome` and `Result`, one
`SceneContext` default and one `ModScene` default; the candidate remains `0.7.0`, and
descriptor topology/status and published baselines are unchanged.

### Scene keyboard layout (2026-12-20)

Two default `SceneContext` methods extend the candidate. `keyboardLayoutAvailable()`
reports whether the host can read the player's operating-system keyboard layout, and
`keyCharacter(int key)` returns the code point an existing `SceneKeys` key (a US
position) types without Shift in that layout, or 0. There are no new types, key
constants, layout tables, script or language values in the SDK: mods derive a script
with `Character.UnicodeScript` and keep their own layout lists. The desktop host
installs the engine-internal `SceneKeyNames` port backed by GLFW's
`glfwGetKeyName(key, 0)` on the main thread; headless runs, tests and hosts without
layout-aware key names keep `SceneKeyNames.unavailable()`, so both methods report
nothing. The host snapshot rereads at most every 30 ticks while a scene asks and on
focus gain. The mutable `0.7` pin gains only those two method lines; the candidate
remains `0.7.0`, and descriptor topology/status and published baselines are unchanged.

### Stageplay dialogue skin fonts (2026-12-20)

`StageplayDocument.DialogueSkin` gains an optional `font` record component and the
engine-owned `StageplayDocument.DialogueFont` enum: `SCENE` (`""`, the default scene
font), `S2_MENU` (`"s2-menu"`) and `S3K_MENU` (`"s3k-menu"`), the 8x8 level-select
lettering decoded from that game's ROM. The nine-argument skin constructor remains
and chooses `SCENE`; unknown ids are rejected. Canonical documents and screenplays
write `font` only when it names a ROM face, so scenes that choose none keep their
exact bytes and the Stageplay version stays 10. Menu fonts lay out in fixed 8 px
cells on a 10 px row pitch under a 12 px name row, fold lowercase to capitals, and
draw any grapheme the face lacks in its own scene-font cell. `StageplayDialogue`
adds `menuGlyph`, `advance` and `textWidth` for that layout. The mutable `0.7` pin
gains only these additions; the candidate remains `0.7.0`, and descriptor
topology/status and published baselines are unchanged.

A Java record pattern must match all ten components. The constructor overload
does not preserve nine-component source patterns. See the
[dialogue skin migration](../modding/guides/mod-scenes.md#updating-a-java-dialogue-skin-pattern)
before rebuilding a mod that destructures a skin.

### Stageplay unified worlds (2026-10-22)

The unpublished engine-aligned 0.7.0 candidate has one `LIVE` world policy.
Populated and explicitly cleared sets share the native-world owner and all
presentation, donor, activation and hand-back capabilities. Unsupported old
schemas fail instead of selecting compatibility execution. The mutable `0.7`
signature pin is regenerated in place. ROM transport, donor ownership and
compositing helpers remain engine internals. No publication/version bump occurs.

### Stageplay object directing (2026-10-22)

The unpublished 0.7.0 candidate appends immutable `ObjectActor` and `WorldCommand`
tracks to the Stageplay document. Object source kinds, Free/Puppet/Pose keys,
visual move/stop commands and portable child-part frame selections are typed
creator data. The prior root constructor and earlier overloads remain available;
all current document copy helpers retain the appended tracks. Current screenplay
v6 compiles canonical v7 directly; unsupported prior schemas are rejected.
The mutable `0.7` pin is regenerated in place. Registry enumeration, visual graph
capture, load suppression, palettes and object-manager direction ports stay outside
annotated types. Descriptor and runtime API version remain candidate `0.7.0`.


The unpublished 0.7 candidate now includes `StageplayDocument.RouteMotion` on
Puppet commands and `CharacterDefinition.MovementAbility` declarations. Old Java
convenience constructors retain ordinary native intent defaults and declare no
new movement abilities. Canonical Stageplay v7 requires the new motion field;
current screenplay v6 actions supply an explicit policy or their normal defaults.
There is no serialized-format migration. The mutable 0.7 signature pin and runtime
candidate description change together; API version/status and the release policy
descriptor remain unchanged, as required for ordinary candidate regeneration.

Stageplay character speech adds required canonical `voices` and screenplay root
`voices` overrides, `SpeakerVoice`/tone/rhythm types, and cast IDs on native object
observations. Object cast IDs now resolve as dialogue speakers. Generated, bounded
transient PCM uses the existing scene sample lifetime. These unpublished shapes
change directly; the candidate remains 0.7.0 and its normalized `0.7` pin is replaced
in place. Rebuild compiled mods that construct or consume these records.

### Multiplayer authority and lifecycle protocol 8 (2026-10-26)

The unpublished 0.7 candidate exposes protocol 8 room and broker messages for
one-use grant redemption, direct-room activation after host bridge installation,
route retirement and renewal, committed vote plans and
participant-frozen launches. JDK room hosting exposes a retirement receipt so a
blocked owner callback cannot appear fully closed. `DirectRoomRegistration.register`
owns direct-room creation, exact host-link installation, listener activation and
broker acknowledgement. Its close retires that registration; callers retain
ownership of the listener and master socket. Client activation and redemption
are package-private. The public, pinned
`HostMasterLink` and `RoomHost` callbacks mutate only the mod's own room and
require their owning host context. Direct-route failure classification
remains internal to the common client. A successful direct leave also retires
its exact broker route before another join on that master session.
`DirectRoomRegistration.joinOwner` uses the registered host's loopback listener
with the broker's prepared grant for the owner's self-join. It does not use the
advertised public address or turn a failed local join into a self-tunnel.
Release-only retirement acknowledges the old route even after access or invite
policy changes. Fallback renewal separately rechecks the current policy before
issuing another route generation.
Failed route-retirement fences have a bounded session lifetime: reaching the
pending-operation limit retires the master connection and requires reconnecting.
Tunnel ingress retains byte/item reservations through owner execution or discard;
each guest incarnation reserves its cleanup cell before admission.
`PlayerPose.toGhostFrame` projects the shared live or replay pose without a
network-to-gameplay dependency or exposing native sprite capture to creator mods.
The mutable `0.7`
signature pin is regenerated in place; the descriptor and runtime API version
remain candidate `0.7.0`. Compiled multiplayer mods must rebuild and use the
protocol 8 admission and launch shapes. Published pins remain unchanged.

### Supported member consumption

`@EngineOnly` marks methods, fields and constructors used by the engine itself.
These members are excluded from recursive signature traversal, annotation traversal
and normalized compatibility pins, even on an `@ModApi` type. Candidate 0.7
consumption additionally requires a reachable engine-owned marked declaring type
and a signature without engine-internal terminals (including generic bounds and
throws). Inherited references resolve to the declaring owner. Merely inheriting a
terminal-bearing default bridge is allowed; calling, referencing or overriding it
is unsupported. Creator annotations and the legacy validator allowlist grant no
supported access. The SDK's `OpenGGFSupported` javac plugin checks attributed source
before constant folding; `ModValidator.SUPPORTED_ONLY` checks compiled payloads.
The class-size ratchet excludes standalone Mod API markers and counts their
declarations in the effective source budget.

The 0.7 candidate audit uses the bundled mod declarations in `pom.xml`,
maintained example projects, SDK starters and the creator handbook as the evidence
for supported consumption. The
[API signature surface guard](../../src/test/java/com/openggf/mods/TestModApiSignatureSurface.java)
checks the compiled `@ModApi` surface against the versioned signature pin. The
[pending migration list](../../tools/modding/supported-consumption-pending.txt)
tracks the existing expert-legacy examples.

The sprite's raw protected state, per-frame manager dispatch and movement
controller plumbing are engine-only. Character authors retain the construction,
drawing, ability and subclass rewind hooks. Objects and scenes retain their
`PlayableEntity`, `ObjectServices`, `LevelPatch` and `SceneAudio` contracts.
`RewindTransient` remains a direct creator contract for fields that deliberately
do not participate in rewind.

The two trace event roots pulled in their sealed parent and sibling records.
The candidate drops that hierarchy. Multiplayer keeps the typed control-message
hierarchy and Time Attack's ghost and room APIs. JSON codecs, authentication and
relay records, and route-maintenance helpers are internal. The sealed declaration
still names those variants so clients can receive typed messages through the
existing peer APIs.

The table counts declared fields, constructors and methods for each of the five
classes. Package rows count lines owned by types in that package, including
annotations and record components.

| Pin scope | Before | After |
| --- | ---: | ---: |
| All pin lines | 24,750 | 21,256 |
| AbstractPlayableSprite | 595 | 154 |
| LevelManager | 300 | 48 |
| ObjectManager | 181 | 15 |
| AudioManager | 113 | 56 |
| PlayableSpriteMovement | 21 | 0 |
| trace | 1,452 | 0 |
| net.protocol | 1,924 | 1,562 |

The unpublished playable-sheet v2 animation record now carries canonical timing,
end-action, next-animation and slope-set metadata. The 0.7 candidate signature
pin is regenerated from the compiled surface; the API version remains 0.7.0.
Host animation binding remains engine-owned and art suppliers need no game context.

S3K Competition miniature body/tail surfaces reuse `StageSpriteSet` native IDs
and hotspots, with missing-ID native fallback. Configured registered creator
characters substitute their archetype wheel slot without supplying miniature
physics. This additive change updates the mutable 0.7 signatures and runtime
description under the release descriptor's unchanged unpublished candidate
0.7.0 policy. No published baseline changes.

## Sonic CD media capabilities

The 0.8.0 contract includes file-addressed scene art, program object-art intake,
placement-addition ordering and native run/host capabilities. Shared orchestration consumes module/media
capabilities. A missing cartridge capability never means standalone assets can
supply stock CD bytes. See [CD mod contracts](../modding/ggfmod.md#sonic-cd-runtime-mods)
for supported formats and explicit refusals.
