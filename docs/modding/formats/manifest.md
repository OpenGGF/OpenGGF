# Mod manifest v1

Every jar contains `META-INF/openggf-mod.yaml`. The authoritative accepted field set
is `ModManifestParser.ROOT_FIELDS` in
[`ModManifestParser`](../../../src/main/java/com/openggf/mods/ModManifestParser.java),
and input limits come from
[`ModInputLimits`](../../../src/main/java/com/openggf/io/ModInputLimits.java).

Required fields are `id`, `name`, `version`, `engineApiRange` and `type`.
A `patch` or `game` also requires `baseGame` (`s1`, `s2`, `s3k`, `scd`,
or `any` for compatible compiled mods). A `standalone` omits it.
`formatVersion` defaults to `1`. Omitted `authors` and `dependencies` default
to empty lists, `description` to empty text, and `audioOverrides` and
`artOverrides` to empty maps. A supplied description must be nonblank.

For a compiled mod with one concrete `GgfMod`, omit `entrypoint` in the source
manifest. `ggfmod package` writes the inferred binary class name into the jar's
manifest. The source stays intact. `ggfmod run` also infers it for exploded
development builds. If several concrete implementations are present, select
one with an explicit `entrypoint`. Packaged jars with classes always need the
field. A data-only patch targeting a single stock game can omit it.

`insertAfter` is valid only with a supported patch-game stock anchor.
`patternWindows` and `composition` are optional. Unknown fields, duplicate keys,
nulls, aliases, merges and shorthand dependencies are errors.

A game or standalone manifest can declare up to 16 hub cards. Patch manifests
cannot declare `cards`.

```yaml
cards:
  - id: online
    title: Online Time Attack
    subtitle: Race other players
    art: art/card.png
    entry: online
```

`id` is unique within the manifest. Keep it stable to retain that card's
recent-play and shelf preferences. `title` is required. When the subtitle is
omitted, the hub describes the base game or standalone game. `art` is optional
and names a package-relative ROM-free PNG with the 124 × 76 aspect ratio, a
maximum size of 256 × 160 pixels and a 128 KiB byte limit. The catalogue reads
this metadata and validates the image before code trust.
The library draws the title at its native text size and crops the lower half of
the image at integer scale. Put the scene or motif there to keep it visible.

A patch may supply top-level `art: art/preview.png` for its Mod Manager Details
page. It uses the same package-relative PNG, dimensions and byte limit as card art.
The manager shows it before code trust. A patch preview never adds a game card.

Pass the exact `entry` key to `ModContext.registerTitleEntry` as its first
argument. The card's `title` supplies the visible label. Cards can share an
entry. A card without an entry follows its mod's default launch, and
a game or standalone mod can omit the list for one implicit card. The
[scene guide](../guides/mod-scenes.md) describes both launch paths and fallback art.

Use the checked [music](../samples/phase4-gallery-music-pack/META-INF/openggf-mod.yaml),
[reskin](../../../src/test/resources/mods/sample-reskin-src/META-INF/openggf-mod.yaml),
[badnik/zone](../../../src/test/resources/mods/sample-mod-src/project/src/main/resources/META-INF/openggf-mod.yaml),
[character](../../../src/test/resources/mods/sample-character-src/project/src/main/resources/META-INF/openggf-mod.yaml),
and [standalone](../../../src/test/resources/mods/sample-standalone-src/project/src/main/resources/META-INF/openggf-mod.yaml)
manifests. They exercise the maintained API range across patch/standalone,
music/art maps, entrypoints, and progression.

Manifest format version `1` is independent of the engine Mod API version. The
current unpublished candidate is Mod API `0.7.0`; maintained manifests use
`>=0.7.0 <0.8.0`.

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
