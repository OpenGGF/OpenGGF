# Mod manifest v1

Every jar contains `META-INF/openggf-mod.yaml`. The authoritative accepted field set
is `ModManifestParser.ROOT_FIELDS` in
[`ModManifestParser`](../../../src/main/java/com/openggf/mods/ModManifestParser.java),
and input limits come from
[`ModInputLimits`](../../../src/main/java/com/openggf/io/ModInputLimits.java).

Required fields are `formatVersion`, `id`, `name`, `version`, `authors`,
`description`, `engineApiRange`, `type`, `dependencies`, `audioOverrides`, and
`artOverrides`. `baseGame` is required only for `patch`; it is forbidden for
`standalone`. `entrypoint` is syntactically optional, but validation requires it when
the jar contains classes. `insertAfter` is valid only with a supported patch-game
stock anchor. `patternWindows` and `composition` are optional.
An optional `campaign` path names a data-only campaign. Set `type: patch`
and name one stock game. Omit `entrypoint` and `insertAfter`.
Unknown, duplicate, null, alias/merge, shorthand dependency, and alternate-union
shapes are errors.

Use the checked [music](../samples/phase4-gallery-music-pack/META-INF/openggf-mod.yaml),
[reskin](../../../src/test/resources/mods/sample-reskin-src/META-INF/openggf-mod.yaml),
[badnik/zone](../../../src/test/resources/mods/sample-mod-src/project/src/main/resources/META-INF/openggf-mod.yaml),
[character](../../../src/test/resources/mods/sample-character-src/project/src/main/resources/META-INF/openggf-mod.yaml),
and [standalone](../../../src/test/resources/mods/sample-standalone-src/project/src/main/resources/META-INF/openggf-mod.yaml)
manifests. They exercise the maintained API range across patch/standalone,
music/art maps, entrypoints, and progression.

Manifest format version `1` is independent of the engine Mod API version.
OpenGGF 0.8 publishes Mod API `0.8.0`. Maintained manifests use
`>=0.8.0 <0.9.0`. Rebuild any code compiled against the 0.7.0 candidate
with the 0.8 Creator Kit before declaring that range.

## Sound replacements in 0.9

For the 0.9 candidate use `engineApiRange: "0.9.0"` and the optional
`sfxOverrides` map. Its keys are [named events](../music-packs.md#replace-a-sound-effect).
Each value must be an `sfx` ID declared in this mod's
[audio manifest](audio-manifest.md). Set `type: patch` and a single
`baseGame`. A standalone game or `baseGame: any` cannot bind these events.
A sound has no numeric music ID. Keep `audioOverrides: {}` if you replace
no music.

A data-only campaign must qualify every key with its act's position in
the campaign, starting at 1. The editor exports these bindings for you.

```yaml
sfxOverrides:
  act-1/jump: click
  act-2/sprite/king/action: launch
  act-2/sprite/king/hit: clang
  act-2/sprite/king/defeat: crash
```

For a Sprite Studio creation use its ID after `sprite/`. The moment can
be `action` (such as throwing), `hit` (damage it survives) or `defeat`.
The binding applies to copies of that sprite in that act. A local choice
takes priority over a game-wide replacement. Other acts, campaigns and
stock play keep their own choices.

## Playable poses

For a [single playable pose](../quickstarts/playable-skin.md), use
`playable:<character>:<frame>` under `artOverrides`. For example, a patch
with `baseGame: s2` can replace frame 1 for the stock character `sonic`.

```yaml
artOverrides:
  playable:sonic:1: art/pose-1.ggfs
```

This uses a single-frame GGFS sheet. The active game supplies the palette,
animations and gameplay. A pack can combine these keys with object sheets.
An exclusive claim for this pose is `"art:playable:sonic:1"`.

To add settings beside the manifest, pick either
[`META-INF/openggf-settings.yaml`](../settings.md) for options or
[`META-INF/openggf-settings.json`](../guides/mod-scenes.md#add-a-page-to-settings)
for grouped controls and bindings. Keep these declarations out of
`openggf-mod.yaml`.

`composition` describes optional application order and explicit incompatible or
exclusive contributions. Omit it to preserve ordinary enablement order.

```yaml
composition:
  before: [other-owner]
  after: [shared-art-owner]
  conflictsWith: [incompatible-owner]
  exclusiveContributions: [startup-scene, "art:signpost"]
```

Each field is optional and contains a bounded list of unique strings. Owner lists
use manifest IDs; self references reject. `before` and `after` affect the same
actual data and compiled patch order. Missing, disabled or blocked optional
neighbors add no edge. These edges do not grant class visibility or cause a
neighbor to be disabled when a callback faults. Required `dependencies` retain
those separate hard dependency semantics. Combined ordering cycles produce
`ORDERING_CYCLE` and block the affected preparation. `conflictsWith` produces
`MOD_DECLARED_CONFLICT` warnings with sorted participants; the declaration alone
does not establish a crash or prevent enabling the combination.

Exclusive claims accept `startup-scene`, `display-width`, `game-start`,
`art:<stock-key>` or `audio:<nonnegative-stock-id>`. Claims require the owner's
actual corresponding contribution. Unknown/game-inapplicable stock art keys and
unused claims reject. Competing successful contributions with any exclusive
claim produce `MOD_EXCLUSIVE_OVERLAP` warnings and retain the ordinary later-wins
policy. Valid competing claims do not block owners or required dependents.
Stock data claims are validated before audio preparation; compiled scene/display/
start claims are checked against successful registration transactions. Later
application wins for these singular targets. Owner-qualified zones, objects, character identities,
service bundles and decoded patches compose additively. See
[content composition and runtime services](../content-mods.md) and the
[two-act worked campaign](../guides/two-act-campaign.md).
