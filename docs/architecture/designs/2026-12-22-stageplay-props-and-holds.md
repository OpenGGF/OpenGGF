# Stageplay props and holds

Status: design, prototype on `feature/ai-stageplay-props` (2026-12-22).

## Problem

Door 23 wants native characters on a Stageplay set holding Sitar Hero's
instruments. The general need behind it: a scene can show only ROM characters
and ROM objects, and nothing can travel with an actor. Creators who want a
character to carry, hold, wear or hand over something have no tool for it.

## What Stageplay already does

- Cast: Live/Posed players; ROM objects as Live, Held (slid) or Posed roles,
  keyed per shot with position, `Facing`, visibility, animation/pose and part
  poses. Held/Posed objects draw through `StageplayObjectDirection` visuals
  (`VisualTemplate` of 8×8 patterns, ≤4 16-colour lines, per-part bucket and
  priority bit), so native sprite priority and tile occlusion already apply.
  The direction's rewind adapter already snapshots visuals.
- Creator pictures exist only as dialogue portraits and nine-slice panel
  decorations (screen space, never in the world).
- Nothing attaches one cast member to another. Keys are absolute positions.

## Evidence

- `three-islands/death-egg-escape.screenplay.json`: the Master Emerald (a
  ROM object, Posed) is hand-keyed every two frames to follow Live Knuckles,
  258 keys in one shot and 50 in another. `knuckles-joins` and
  `beach-reunion` key the same emerald by hand. This is the real workaround
  for "an actor carries something", and it breaks as soon as a route or
  physics change moves Knuckles.
- Sitar Hero (`PerformerArt`, `PerformerRig`, `PerformerCutout`) can't use
  Stageplay at all for performers with instruments. It draws the instrument as
  new art in its own `SceneCanvas` and cuts the ROM sprite into body and arms
  so the hands sit in front of the neck. That is a ModScene-only answer, with
  no set, camera, tiles or priority.
- No screenplay in the repo uses an in-world creator picture. Requests for
  signs, held items or set dressing have so far been met with captions or
  screen overlays.

## Options

1. **Instrument feature.** Too narrow, and rejected by the brief.
2. **Picture props only.** Creator PNGs placed and keyed in the world. This
   solves dressing but not carrying: the emerald case would still need 258
   keys.
3. **Holds only.** Any Held/Posed object role follows an actor. This fixes the
   emerald but can't show a sitar.
4. **Props + holds (recommended).** Two small, orthogonal ideas:
   - a **picture prop** is a cast member whose picture is a creator PNG
     (still or a sheet of frames), keyed like a Posed object;
   - a **hold** is a cue: from a frame, an item (a picture prop *or* a
     Held/Posed ROM object role) is held by a holder (a player or an object
     role) at an offset, in front of or behind the holder. A later hold hands
     the item to someone else; a hold with no holder drops it where it is.
   Holds give the emerald case one cue instead of 258 keys, and props give
   the sitar. Together they cover signs, held items, hats, thrown or dropped
   objects and set dressing.

## Behaviour

- **Facing.** The offset is authored for a holder facing right. When the holder
  faces left, the offset's X is negated and the item flips: the `Facing`
  mirror is logical, and native presentation owns the flip.
- **Layer and priority.** `FRONT` draws the item one sprite bucket in front of
  the holder and `BEHIND` one bucket behind it (native bucket order, no new
  draw path). The item copies the holder's tile-priority bit, so a holder
  hidden by high-priority scenery hides its item too.
- **Pose.** The item follows the holder's centre each frame, after physics, so
  Live players and routes work. The prop's own keys still choose its frame,
  animation and visibility.
- **Drop.** The item stays at the position where it was released, then follows
  its own keys again from its next key. The release position is runtime state
  and is included in the rewind snapshot.
- **Hands over the item.** For v1, draw the prop in two pieces (two props held
  by the same actor, one `BEHIND` and one `FRONT`), or leave transparent holes
  where the hands go. A per-frame grip table is deferred.

## Format (saved scene and screenplay)

Both files gain two optional top-level arrays. They are omitted when empty,
so a canonical v10 scene without props decodes, round-trips and encodes
byte-identically; that is the whole of the byte-identity claim. `VERSION`
stays 10 and the screenplay stays at 8. A scene that has props is rejected
by an engine from before this change (its strict reader sees unknown
fields); the reference says so.

```json
"props": [{"id": "sitar", "name": "Sitar", "picture": "props/sitar.png",
           "frameWidth": 48, "frameHeight": 32, "originX": 24, "originY": 16,
           "frameDelay": 8, "bucket": 3, "highPriority": false,
           "keys": [{"frame": 0, "x": 0, "y": 0, "facing": "RIGHT",
                     "visible": true, "pose": -1, "interpolation": "LINEAR"}]}],
"holds": [{"id": "grab", "frame": 0, "item": "sitar", "holder": "sonic",
           "offsetX": 6, "offsetY": 4, "layer": "FRONT"}]
```

In a screenplay, prop keys are written per shot (`"props": {"sitar": [...]}`,
with frames local to the shot like other keys) and holds per shot
(`"holds": [...]`). The screenplay compiles to the scene and decompiles back
without loss.

Pictures are bounded PNGs read through the scene's `ModAssetRoot`-normalised
asset reader (`StageplayAssets`). Each picture uses at most 15 colours plus
transparency (one palette line), frames are at most 256×256, and the scene's
existing PNG pixel budget applies. The PNG is cut into native 8×8 patterns and
one palette line, and becomes a `VisualTemplate` with one pose per frame and
one looping animation. No ROM bytes are involved.

## API impact

**No public API change is recommended.** `StageplayDocument`'s shape and
every `@ModApi` signature stay as they are, and `mod-api-signatures-0.7.txt`
and its digest don't change.

- Props and holds live in a new non-API record, `StageplayStaging(props,
  holds)`, carried beside the document, never inside it. Its single owner in
  the editor is `StageplayController`, whose undo/redo revisions become
  (document, staging) pairs. Document edits can't drop staging, because they
  never touch it. Saving, loading, rebasing relative assets and
  compiling/decompiling carry both.
- Mods use Stageplay through asset paths (`StageplayCutscene.load`,
  `StageplayPlayback.register`/`registerOnEntry`), so creators get props and
  holds from files with no new API. The only gap is a mod that builds a
  `StageplayDocument` in Java and calls `new StageplayPlayback(document)`: it
  gets no props.
- An optional additive API, if Farrell wants Java construction before the
  lock, would add the `StageplayStaging`, `Prop`, `PropKey`, `Hold` and
  `HoldLayer` types plus one constructor,
  `StageplayPlayback(StageplayDocument, StageplayStaging)`. It is purely
  added signatures, with none removed. I recommend leaving it until a
  creator needs it.

The release lane's loss risk is that a copy, save or undo path carries only
the document. The tests cover every `with…` copy, editor edits, save/load,
screenplay round trips with and without props, and undo/redo.

## Risks

- The sidecar must reach every path that reads or writes a scene. All 24
  `StageplayStore` call sites are audited, and a test fails if a store
  round trip loses staging.
- Bucket ±1 may place an item in front of an unrelated object that shares the
  holder's neighbour bucket. This is native-consistent, but documented.
- Holder offsets are fixed per hold, so a walk cycle's hand bob isn't
  followed. Grip tables are deferred.
- The desktop OpenGGF-Editor is a separate repo. It shares
  `StageplayController` and the forms, but its new panel wiring isn't part of
  this PR.

## Ships now (PR today)

- Runtime: picture-prop visuals, holds for props and Held/Posed object roles
  following Live or Posed players and object roles, layer and priority, drop
  position in the rewind snapshot.
- Format: scene and screenplay `props`/`holds`, compiler, decompiler and
  validation with clear errors (unknown holder or item, a Live object as an
  item, a missing picture, too many colours).
- In-engine editor: the controller's revisions are whole scenes, so props
  survive every document edit, undo/redo and save, a props-only edit marks the
  scene dirty, and the preview cache is keyed on the props too. Removing a
  holder or shortening the scene drops what it strands, and undo restores it.
  Authoring props in the editor UI (*Add picture prop*, *Hold / hand over*,
  *Drop here*) is a follow-up PR; until then props are written in the
  screenplay.
- Tool and skill: `stageplay-authoring` skill, the reference and the
  directing guide.
- Example: `examples/stageplay-demo` sitar prop and a short scene. The clip
  shows Sonic carrying the sitar while walking, turning and passing behind
  high-priority scenery.

## Later

Measured on the sitar clip (Sonic, S1 GHZ1): a fixed offset reads as held
when standing, walking, running, skidding and turning in both directions, and
native foreground covers holder and item together. It looks pasted on in two
ways: the item doesn't bob with the run cycle (the torso moves 1–2 px), and it
doesn't tilt when the holder rotates on a slope.

Per-holder-frame grip points (the hand follows the walk cycle): an optional
table on a hold from the holder's mapping frame to a dx/dy correction, about
150 lines across format, compiler and runtime plus tests, roughly half a day;
the runtime already reads the live sprite each frame. Slope tilt; masks that
draw the holder's hands over the item; multi-line (≤4 × 15 colour) pictures;
scaled props; holds on cast players (Tails carrying Sonic is native already);
desktop-editor panel wiring; in-engine editor UI for props and holds; the
optional Java API above.
