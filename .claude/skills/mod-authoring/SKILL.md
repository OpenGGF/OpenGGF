---
name: mod-authoring
description: Choose and implement supported OpenGGF creator workflows for objects, scoped movement edits, gameplay menus, persistent upgrades, native enemy recipes, and original acts or campaigns. Use for authoring mods against the candidate API, not engine parity fixes or installing someone else's mod.
---

# Mod authoring

Find the smallest supported path for the user's requested behavior while retaining
expert Java/runtime overrides. Start from [canonical setup](../../../docs/modding/getting-started.md)
for a new project or artifact mismatch. The mutable candidate requires engine,
SDK and optional testkit with matching embedded build/source identity; a shared
version or filename is insufficient. See [test setup](../../../docs/modding/testing.md)
only when adding verification or checking the exact packed artifact.

## Route by task

Read the matching section of the [task decision guide](../../../docs/modding/task-recipes.md),
then its minimal source links. Do not load every example or handbook chapter.

| User intent | Read first | Key decision |
|---|---|---|
| Enemy in an existing stock act | [Badnik](../../../docs/modding/task-recipes.md#badnik-in-a-stock-act) | Bind an existing slot through owned registration; true additions need explicit expert level assembly |
| Small player-configurable tweak | [Minimal gravity](../../../docs/modding/guides/mutators.md#minimal-gravity-tweak) | `ggfmod init --kind tweak`; one manifest and one `GgfMod` using `registerMutator`; engine hosts Game Setup and Pause |
| Tune one character | [Movement](../../../docs/modding/task-recipes.md#one-characters-movement) | Scoped `ModContext.transformPhysics`, preserving modifiers and optional init profile; game-wide rules stay on `GameModule.getPolicies()` |
| Pause world simulation for a creator menu | [Gameplay hold](../../../docs/modding/task-recipes.md#hold-gameplay-for-a-menu) | One captured `GameplayFrameController`; HOLD versus native or controlled input |
| Keep an earned upgrade after restart | [Persistence](../../../docs/modding/task-recipes.md#persistent-upgrade) | Owned `ModSaveSlot` plus separate reversible effects and durable settlement |
| Reuse native AI with supported parameters | [Native recipe](../../../docs/modding/task-recipes.md#parameterized-native-enemy) | Existing facade/finite recipe; verify donor art and linked-child lifecycle |
| Original level, sequence or no-ROM game | [Act/campaign](../../../docs/modding/task-recipes.md#original-act-or-campaign) | Editor export first, runtime providers for custom behavior, standalone for no ROM |

For an original whole-screen game or menu, route directly to
[mod scenes](../../../docs/modding/guides/mod-scenes.md); do not force it into a
native object, a gameplay frame controller, or ROM behavior research. Typed text
comes from `ctx.typedText()`; an on-screen keyboard or key drill reads the player's
layout with `ctx.keyCharacter(key)` and must still work when
`ctx.keyboardLayoutAvailable()` is false (offer a manual layout choice).
Game and standalone mods can declare up to 16 `cards` with stable IDs, a title,
an optional subtitle and ROM-free 124 x 76 artwork. Omit `entry` for the
default game launch or bind a named hub scene with `ModContext.registerCardEntry`.
Patch mods can ship a ROM-free `art` PNG at the same aspect for Mod Manager
Details. Use the mod's own original artwork and retain its source composition.
See the [manifest contract](../../../docs/modding/formats/manifest.md). For music,
reskins or other creator tasks outside the table, use the
[handbook's existing quickstarts](../../../docs/modding/index.md).

### Play a Stageplay scene from a mod scene

Load the compiled `.stageplay` in `register` with `StageplayCutscene.load(context,
"stageplay/<name>.stageplay")` (decor and voice paths resolve beside it), pass the handle into
the scene factory, call `ctx.playStageplay(cutscene, skippable)` from a scene callback and
continue in `ModScene.stageplayEnded(ctx, result)`, which the same scene receives once. Handle
all three outcomes (`COMPLETED`, `SKIPPED`, `FAILED` for an unsupplied ROM) so the player is never stranded,
and restart `ctx.music()` players there; driver music returns by itself. Native player
binding inside a level is `StageplayPlayback`, not this. See
[mod scenes](../../../docs/modding/guides/mod-scenes.md#playing-a-stageplay-cutscene).

## Apply only the necessary contracts

- Read actual supported API and maintained source before implementing. A class on
  the engine classpath is not automatically a creator contract. If the helper
  cannot express the request, name the gap and choose a documented expert seam
  or a scoped API extension; do not invent support or silently narrow the request.
- Use manifest defaults for omitted metadata and empty maps. Let `ggfmod package`
  infer the sole concrete `GgfMod` entrypoint. For play, enable, trust and Apply at
  the master title before launching a new game.
- Let `ModContext` derive ownership and publish the registration transaction.
  Use injected object services after construction, bounded assets and owner
  storage. A creator-reported owner or numeric id never grants authority.
- Keep gameplay state on the object/session. Use recreation and captured state
  for objects, a shared captured service/controller graph for managers, and
  fresh runtime providers on loads. Durable writes are not rewound; define
  settlement and retry semantics before awarding a persistent reward.
- Player-visible mod text comes from the mod's own ARB catalog
  (`src/main/resources/i18n/source/*.arb`, `i18n/locales/<tag>.arb`) through
  `ModContext.messages()` or `SceneContext.messages()`, never literal strings.
  Look text up as it is drawn, or cache it keyed on `messages().languageTag()`. Use
  reserved IDs (`mod.name`, `mod.description`, `mod.title_entry`,
  `mutator.<id>...`) for host-shown text and check with
  `tools/i18n/catalogs.py --root <catalog>`; see the
  [creator workflow](../../../docs/guide/contributing/translations.md#translate-a-mod)
  and Hello Scene.
- For **native ROM behavior** changes, use the matching `s1-implement-object`,
  `s2-implement-object` or `s3k-implement-object` skill (boss counterpart for a
  boss), and matching disassembly guide when researching routines/offsets.
  These skills live beside this one. Original scene rules and authored campaign
  progression need no disassembly unless they claim native parity.
- For overlays use the sibling `ui-design-language` skill; for offscreen pixels
  use `headless-rendering`; for complete S3K native zone bring-up use
  `s3k-zone-bring-up`. Load only the specialist needed for the actual work.

## Verify the promised outcome

Choose focused checks from the recipe and changed behavior. Repository tests use
the Maven queue and current AGENTS guidance; artifact tests use matching testkit
and the exact packed jar. A registration-only pass does not prove an encounter;
module-state capture is not full gameplay rewind; recorded draw operations do not
prove pixels; positioned checks do not certify cold routes. Inspect ROM skips,
findings and disabled owners. Add route/load/respawn and full-session
capture/restore/replay checks where promised behavior depends on them.

Report supported behavior, changed files/artifact identity, exact checks run,
skips and remaining limits. Follow the task's authorized delivery scope; this
skill adds no approval gate, push authority, or requirement to replace expert APIs.
