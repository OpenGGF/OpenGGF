# Creator studio

Status: in progress, 24 December 2026. Target: `next` (0.9). One engine PR from
`feature/ai-creator-studio`, one companion PR in OpenGGF-Editor.

## Outcome

Someone who has never opened the editor can start from a template, draw their own enemy, block
or character look, place it, play it, and give a friend one file that works. No code, no other
program, in any of the 20 catalogue languages, with mouse and keyboard or a gamepad.

The feature reference is Mario Multiverse (pixel editor, custom enemies, blocks and NPCs, avatar
painter, direct play, stage sharing). Already delivered before this work: named object
properties, region tools, level settings, gizmos, campaigns, PNG import, Stageplay, route tapes.

Online level hosting is not part of this work. A shared file is the unit of sharing.

## Terms

- **Creation**: a custom sprite with frames, animations, hitbox and one behaviour. UI copy says
  "sprite" for the thing drawn and "Sprite Studio" for the place it is drawn.
- **Creation library**: every creation and private palette one project owns.

## Contracts

1. `com.openggf.level.objects.creation` is the runtime model. It has no editor dependency.
   `CreationLibrary` is immutable; an edit is a new library.
2. `CreationLibraryJson` is the only JSON shape. Projects, level exports and shared sprite files
   embed it unchanged. It is strict: unknown, missing or oversized fields are errors.
3. A creation is data. One engine-owned object interprets every `CreationBehaviour`. A level that
   uses creations needs no creator code, so a shared level JAR stays data-only.
4. A placement is `AuthoredObjectProperties.Creation(width, height, creationId)` under the key
   `openggf:creation`. Its x and y are the **centre** of the picture, like native objects and
   unlike region gizmos, whose x and y are the region's top left.
5. Palettes 0..3 are the level's own lines. 4..11 are the library's palettes, drawn through
   private `RenderContext` rows. A creation never writes a level palette line.
6. `SpriteStudioSession` is pure state: no graphics, input or file access. Both front ends (the
   engine HUD and the ImGui desktop editor) drive the same session through
   `SpriteStudioWorkspace`. Each finished edit publishes one library to the project document.
   A stroke in progress is a preview and publishes nothing.
7. The studio has its own undo history, separate from the level's.
8. Every string goes through `UiMessages.text` with a literal key. Each lane adds to its own
   source ARB file.
9. The keyboard, mouse and gamepad can each reach every command. Shortcuts are never the only way.

## Behaviour rules

Creations use the engine's normal systems, not new physics: solid contact through
`ObjectManager` solid contacts, touch through touch responses, springs with native launch
semantics, defeat with the host game's explosion and animal/points path, movement in 1/256 pixel
steps on `SensorManager`/terrain probes. State is captured for rewind. Creations are original
objects, so they have no ROM parity claim, and stock objects do not change.

## Lanes

| Lane | Owns |
| --- | --- |
| L1 runtime | creation object, placement property, rendering, palettes, project/export/campaign storage |
| L2 studio core | `SpriteStudioSession`, PNG and sheet import/export, starter sprites |
| L3 studio HUD | `SpriteStudioHud` and its layout |
| L4a canvas | direct manipulation in the level view, brush library |
| L4b first run | project hub, templates, tour, autosave, sounds |
| L5 terrain painting | tile pixels and collision profiles |
| L6 share | playable JAR, sprite files, checklist |
| L7 reskin | stock objects and player characters |
| L8 desktop | OpenGGF-Editor: engine bump, catalogue text, studio and creation panels, share |
| L9 languages | 19 locale catalogues, fit at 320 px and right-to-left |
| Lead | design, integration, guide, changelog, verification, PRs |

## Acceptance

- A project made in each of Sonic 1, 2 and 3&K hosts can hold a creation of every behaviour;
  it saves, reopens, playtests, rewinds, exports as a level mod and as a campaign, and the
  exported JAR plays the same creation from a clean mods folder.
- A new user reaches a playable level with their own drawn sprite without opening documentation:
  hub, template, tour, draw, place, play, share.
- Every studio action works from mouse, keyboard and gamepad, and is undoable.
- No clipped or overlapping text at 320 px width in any catalogue language.
- Offscreen pictures of each new surface are reviewed by the lead.
- Focused tests, `--suite all --forks 2`, and the required S3K checks pass against the `next`
  baseline.

## Rejected

- **Generating Java or scripts for behaviours.** It makes every shared level a code mod with a
  trust prompt.
- **Storing creations as object-art overrides.** Overrides replace stock art by key; they cannot
  add an object or carry behaviour. L7 uses overrides for the reskin case only.
- **Reusing the level's undo history.** Undoing in the studio would revert terrain edits made
  before it opened.
- **A UI toolkit in the engine.** The desktop editor owns ImGui; the engine keeps its own HUD.
