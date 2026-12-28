# Standalone games

A standalone game supplies its own art, sound and levels. Players can select it
beside the Sonic games, even if they have no ROMs.

1. **First time here?** [Play the starter and move the starting point](getting-started.md).
2. **Ready to experiment?** [Change the jump and music](quickstarts/standalone.md).
3. **Building a full level?** [Follow Bolt Plains](guides/standalone-platformer.md)
   for Tiled maps, sprites, springs and a double jump.

Use the reference below when you need to register the game. A trusted standalone
JAR registers one `GameModule`. It reads its own assets and keeps saves under its
manifest ID.

The checked-in
[`sample-standalone-src`](../../src/test/resources/mods/sample-standalone-src/README.md)
is the executable reference. It packages one baked level, an owner-tagged main and
sidekick, movement settings, one badnik, streamed music and a sound effect.
[Try launching it](getting-started.md#find-your-game) with an empty ROM
folder. Use the [save rules below](#master-title-and-saves) to check when
a saved game should offer Continue.

## Manifest and registration

A standalone manifest has no `baseGame` and uses the maintained API range:

```yaml
formatVersion: 1
id: my-standalone
name: My Standalone Game
version: 1.0.0
authors: [Mod Author]
description: A one-zone original game built on OpenGGF.
engineApiRange: ">=0.8.0 <0.9.0"
type: standalone
entrypoint: example.standalone.MyStandaloneMod
dependencies: []
audioOverrides: {}
artOverrides: {}
```

The entrypoint may register owner-tagged characters and load bounded assets, then
must register exactly one module. The module itself exposes its object registry:

```java
@Override
public void register(ModContext context) {
    String owner = context.ownerModId();
    // Read bounded assets and register characters first.
    context.registerGameModule(new MyStandaloneModule(owner, loadedLevel));
}
```

`registerGameModule` is valid only for a `standalone` owner. The module must report
`GameId.STANDALONE`, and both `getIdentifier()` and `getGameCode()` must equal the
manifest id. A patch manifest cannot register a module; a standalone manifest cannot
register a `GamePatch`. The registration transaction publishes nothing if any
character, object, asset, or module declaration fails.

## Module and game bases

For a declarative game, pass a `StandaloneGameSpec` to
`AbstractStandaloneGameModule`:

```java
public MyStandaloneModule(String owner, Level loadedLevel) {
    super(StandaloneGameSpec.builder(owner)
            .zone("FIRST ZONE", new StandaloneGameSpec.Act(0x400, loadedLevel, 64, 160,
                    MusicReference.namespaced(owner, "zone-theme")))
            .physics(PhysicsProvider.fixed(PhysicsProfile.builder().build(),
                    PhysicsModifiers.STANDARD))
            .policies(new GamePolicies(GameRules.SONIC_2, AudioRules.DEFAULT))
            .object(owner + ":walker", (spawn, registry) -> new MyWalker(spawn)).build());
}
```

The typed spec supplies the identifier/game code, no-ROM game loader, zone/act
registry, initialization, common progression saves and `GameAudioProfile.silentNative()`.
`GameModule.getPolicies()` returns the spec's game-wide rules and audio playback rules.
The default is `new GamePolicies(GameRules.SONIC_2, AudioRules.DEFAULT)`, which
uses Sonic 2-compatible rules for both.
The audio profile supplies the sound catalogue and runtime loading. Physics
providers carry only profiles and modifiers.
Audio profiles can inherit the optional `createSmpsLoader(Rom)` default when they
use only authored audio. Native and expert profiles retain their loader overrides.
Add ordered acts through `.zone(name, acts...)` and
configure touch responses, sidekick support, audio or saves when needed. A declared
act includes its level index, decoded level, start position and owned streamed
music reference, or `MusicReference.stock(-1)` for an act with no music. Duplicate
level indices and empty zone declarations are rejected.

Each `.object(namespacedKey, factory)` contributes one owner-scoped definition to
an immutable registry snapshot. Creation, `hasObjectKey` and sorted
`browsableObjectKeys` use that same definition. Duplicate, malformed and foreign
keys are rejected; unknown or foreign spawns fail before a factory runs. Each
factory must return a fresh object and receives the registry for related dispatch.
The host checks the complete catalogue against the verified manifest owner and
retains callback and returned-object attribution.

Module overrides remain available. Use `.objects(MyObjectRegistry::new)` for a
custom expert registry; it cannot be mixed with declarative `.object(...)` calls.
The Mod API exposes the complete loader abstraction at
`com.openggf.game.Game` (previously `com.openggf.data.Game`). Update explicit
imports and rebuild custom `ModGame` subclasses and all compiled standalone
modules against matching SDK/engine artifacts. Declarative `StandaloneGameSpec`
users and inferred factory callers need rebuilding too: the superclass and
factory/getter JVM descriptors changed. Early and late `0.7.0` candidates shared a
manifest range, so the loader cannot reliably detect every old binary. There is no forwarding class; nullable `getRom()`, owner
identity/fault boundaries and the default no-op runtime-art callback are preserved.
See the [migration steps](getting-started.md#game-contract-import-migration).

An expert module can use the no-argument base constructor and implement `getIdentifier()`, `createGame(GameDataSource)`, its
registry, physics, policies (`getPolicies()`), touch responses and initialization
directly. `ModGame` remains the expert base for a custom loader. Use literal
`GameRules`, `AudioRules` and `PhysicsProfile` values appropriate to your game; do not pretend to be a stock `GameId` to inherit
ROM behavior.

`GameDataSource` is the durable session capability. For standalone sessions,
`rom()` is empty, `openAsset(path)` reads a bounded normalized path from the owning
jar snapshot, and `identity()` is stable for diagnostics and caches. The same source
survives gameplay/editor context rebuilds. Do not call `GameServices.rom()` or assume
a working-directory asset fallback.

`ObjectServices.rom()` and `romReader()` resolve that same owning source. They
throw `IOException` when it has no ROM capability, even if another stock ROM is
open in the process. The world metadata getters expose the current level and
zone identity. Its setters belong to the engine lifecycle and reject creator
callers. Request level transitions through object services instead of changing
world metadata directly.

Extend `ModGame` for the module's `Game`. Its protected `dataSource()` returns the
source passed by `createGame`, while `getRom()` is intentionally `null`. Implement
`loadLevel(int)` and `getMusicId(int)`; override other neutral defaults only when the
game needs them.

## Baked levels and progression

Use the same exact full-level export inventory and `ggfmod convert level` command as
an additive Sonic 2 zone. During registration, load a primary standalone level
through the supported facade:

```java
Level level = StandaloneLevelLoader.load(
        context.modAssets(),
        new BakedLevelRef("levels/first/level.json"),
        context.ownerModId(),
        ringSpriteSheet);
```

`StandaloneLevelLoader` returns a game-agnostic `ModLevel`; it does not require a ROM
or host module. The module's `ZoneRegistry` owns the zone/act topology and maps each
descriptor's `levelIndex()` to `ModGame.loadLevel`. Keep the topology internally
consistent: saved zone and act values are validated against it both when the title
entry is built and again at launch.

Standalone progression is linear across the declared registry. The final declared
act must return the game's terminal result (normally credits/title), not request an
out-of-range next zone. A normal next-act result remains ordinary stock-style
progression and does not save or return to title early.

## Characters, objects, and callback ownership

Register each character with `ModContext.registerCharacter` as described in
[Playable character mods](characters.md). Phase 3 starts a standalone with the
module's default configured team; there is no standalone roster-selection panel.
If the game supports sidekicks, return `true` from `supportsSidekick()` and ensure
the default/saved roster keys resolve in the module's character registry.

Object placements use namespaced keys such as `my-standalone:walker`; never allocate
a stock byte id as persisted mod identity. Creator object callbacks, registry calls,
solid/touch behavior, dynamic children, act-transition transfers, and rewind
recreation retain the engine-authoritative owning mod. Use injected `ObjectServices`
only after construction and implement the normal rewind recreation contract.

The owner-aware standalone wrapper also guards module, game, and provider callbacks.
A nonfatal creator exception records a finding, pending-disables the owner and its
dependents, and returns the current session to title rather than continuing in a
partially failed game.

## Streamed music and one-shot SFX

Declare standalone audio in `audio/audio-manifest.yaml`:

```yaml
formatVersion: 1
tracks:
  - id: zone-theme
    assetPath: audio/zone-theme.ogg
    loop: true
    loopStartFrame: 44100
    loopEndFrame: 220500
    gain: 0.8
    tempoEffects: true
sfx:
  - id: hit
    assetPath: audio/hit.wav
    gain: 0.7
```

Return `MusicReference.namespaced(owner, "zone-theme")` from the module or zone
registry. Standalone music enters the streamed route even when the native SMPS
loader is `null`; it never allocates or steals a numeric stock music id.
Use `MusicReference.stock(-1)` for explicit silence; other stock music references
are rejected for standalone games.

Standalone SFX use namespaced keys from the same manifest and play as decoded PCM
through a bounded 16-voice one-shot pool. They are presentation-only, do not enter
the SMPS command timeline, and are suppressed during rewind. Base-game streamed SFX
overrides are still unsupported; the SFX route described here is for standalone
games. Object code uses the injected service path, for example
`services().playSfx(new SfxKey("my-standalone", "hit"))`.

See [Music packs](music-packs.md) for manifest field rules, loop coordinates,
codec support, gains, and production limits.

## Master title and saves

Each valid enabled standalone mod becomes one master-title entry after the three
stock games. It has no ROM preview or stock launch-configuration panel. Selecting it
offers:

- **New Game**, which starts the module's initial/default state in namespaced slot 1;
  and
- **Continue**, shown only when slot 1 contains a structurally valid payload whose
  team and zone/act topology still resolve.

Saves live under `saves/<manifest-id>/`. Corrupt, fractional, overflowing, negative,
or now-invalid locations hide Continue. Launch validates the payload again so a
catalog or topology change cannot slip through between title rendering and boot.
Completing the terminal credits flow saves and returns to the title; selecting
Continue restores the namespaced main and sidekick identities.

`StandaloneGameSpec`'s default saves preserve that common team/location flow. Use
`.saveSnapshotProvider(SaveSnapshotProvider)` for additional quest flags, inventories or progression.
The provider receives an immutable `RuntimeSaveContext` with captured zone/act,
team and common progress. When a built-in Sonic 1 or Sonic 2 exit saves, that
zone/act is the level the exit leads to, so a slot resumes there. Its optional `captureSaveFields(ZoneRuntimeState)` can
capture additional runtime inputs once; maps/lists and supported JSON scalar values
are defensively frozen inside the provider's owner boundary before publication.
Invalid returned data faults that owner and required dependents. The payload returned
by `capture(reason, context)` remains the game's schema.

## Current boundaries

The following are deliberately not part of the standalone Mod API.

- patch stacking onto standalone games;
- a roster or launch-options UI for standalone entries;
- special stages or bonus stages;
- cross-game feature donation to or from a standalone game;
- standalone trace recording;
- a full data-select presentation; and
- a GUI studio.

A standalone module may use the minimal slot-1 flow without implementing a stock
data-select presentation.

## Acceptance checklist

Before distributing a standalone game:

1. build, package, and validate the jar;
2. test with an empty ROM directory and no accidental working-directory assets;
3. launch through the actual master-title New Game action;
4. exercise every level, character, object, streamed track, and SFX through normal
   engine services;
5. complete the final act and verify credits return to title;
6. verify `saves/<manifest-id>/` slot 1 and Continue restore the team and location;
7. corrupt or invalidate a payload and confirm Continue disappears; and
8. launch stock games with the standalone enabled and confirm their behavior remains
   unchanged.
