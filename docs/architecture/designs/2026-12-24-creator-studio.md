# Creator studio

Status: built, 25 December 2026; follow-up lanes are still being merged. Target: `next` (0.9). One engine PR from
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

Behaviours stay a closed set of small records. What they share (throwing, switches, keys, bosses,
paths, what happens afterwards) is one `CreationBehaviour.Actions`: bounded numbers under named
options, plus the ids of the sprite sent out and the sprite that appears. Adding a choice adds an
option, not a class. A sprite cannot send out itself, directly or through others.

Sounds are two of these options: one for what the sprite does, one for being beaten. `CreationSound`
is the only list of choices, in menu order and append-only, because a project stores the position.
Each game maps the list to its own effects in one `CreationSounds` service. A choice replaces the
usual effect where that would have played, so the engine's effect priority applies unchanged.

`CreationArena` alone owns a boss fight's locked screen and music. As at the ROMs' own bosses,
invincibility does not replace that music and a lack of air does; a music zone waits for the end. The first boss takes them and
the last one gives them back, whether it is beaten, unloaded or lost. A boss that falls out of the
level returns once to where the fight began, with its wounds, and counts as beaten the second time.
Counting the first fall as a win would hand out keys and goals without a fight.

Level goals and rules (`AuthoredRules`) belong to the level settings, not to a sprite: time limit,
starting rings, rings or enemies to finish, weather, darkness, low gravity and allowed moves. Goal
counters are shown beside the native HUD and are captured for rewind. The level check reports goals
that cannot be reached with what is placed.

## New looks for things the game already has

A **look** redraws a character or a stock object: "Redraw a character or object" in the editor
menu and the Sprite Studio, or a double click on an object in the level.

1. A look opens in the ordinary `SpriteStudioSession` as an ordinary `CreationLibrary`, read from the
   player's ROM: one creation per animation ("Walking", "Rolling"), whose frames are the stock
   poses in play order, plus "Other poses" for the rest. A pose belongs to the first group that
   shows it. That library is never saved.
2. `EditorLooks` (runtime lane) owns the conversion both ways. On each finished edit it compares
   with the stock poses and keeps **only the changed pixels**, with the pose they belong to and
   a hash of the stock pose. Projects, level exports, campaigns and shared files store that and
   nothing else, so no ROM art leaves the player's machine. A changed pose is put together from
   the player's own ROM when the level loads.
3. A look belongs to the project and applies while its level or campaign is played. Every act of
   a campaign gets the same one. It never changes the stock game, and it is a data-only feature:
   no creator code and no trust prompt.
4. The drawing area may grow beyond the stock pose. Collision, animation timing, frame count and
   the tile limits of the owning renderer stay native, and the studio refuses what does not fit
   in plain words. Behaviour, frames, resizing and touch area are hidden for a look.
5. A character keeps the level's own palette line by default. A look may instead carry its own
   sixteen colours through the private palette rows (`AppearancePalettes`), which follow fades
   and water.
6. "Show the original" and "Put the original back" work per pose and for the whole look, and are
   undoable.

The studio asks `SpriteStudioWorkspace` what is open through one small type, so the desktop editor
behaves the same: a title, which pages apply, the library to edit and where finished edits go.

## Painting the ground

Terrain painting uses the studio's drawing tools on level tiles instead of a sprite.

1. Paint from the level view: point at terrain, "Paint this", and the block under the pointer
   opens with its neighbours around it. The picture edited is what is on screen, including flips
   and palette lines; each 8x8 tile keeps its own line.
2. A tile is usually used in many places. The studio says how many, and offers "everywhere" or
   "only here". Only here makes copies through the existing derive commands. Tiles the game redraws
   in play are framed. They can be painted in one place, where the copy stands still, but not
   everywhere, because the game would draw over the change. New tiles never take their slots.
3. The same page has a "Shape" view that draws the solid surface over the picture: drag column
   heights, or pick a ready slope. The angle follows from the shape, can be set by hand, and both
   collision paths are reachable where the game has two.
4. Edits are level edits: they use the level's undo history through `MutableLevel` setters and
   the existing commands, and are stored with the project's tiles as imported art already is.

## Drawing ground

The ground brush (`GroundBrush`) lays terrain in the level view that joins itself.

1. It has no tile tables. When a project opens, `ZoneLessons` studies the act its art comes from
   and learns which pieces stand next to each other, so the ground looks like the zone.
2. New pieces take free block and chunk numbers. The brush says when few are left and stops when
   there are none. Shapes that exist already still work.
3. A zone without gentle slopes gets ledges. A stage without ordinary ground gets a sentence that
   says so instead of a brush.
4. The level shows the stroke while it is drawn. Letting go makes it one undo step, cancelling
   takes it back. Hand-placed blocks it would change are marked first.

Ready-made pieces are places in the stock acts (`ReadyMadePieces`), not copies: zone, act, rectangle
and name. Each is cut from the player's own ROM and behaves like a stamp. It brings objects and
rings but no enemies, and is offered only when the project has the art and objects it needs.

## The level view

- Stamps, favourites, recently used things and locks belong to the project (its shelf). Locking is
  an undo step. Hiding is a view setting: it changes no playtest, save or shared file.
- "Whole level" and the small map draw one picture of the level (`LevelMapPicture`). Clicking it
  moves the view, never the level.
- After a playtest the path the player ran is drawn over the level. It belongs to the session and
  isn't saved.

## Projects and safety

- The project hub is the first page. It lists projects with pictures, keeps the last five saved
  versions of each, and moves deleted ones to a Trash of its own.
- A recovery copy is written every two minutes while there are unsaved changes, never during a
  stroke. Restoring one doesn't touch the saved file, and the first save afterwards asks whether to
  replace it. Stageplay scenes have copies of their own (`SceneRecovery`), offered when Stageplay
  opens. A fault writes copies of the project and the scene before the program ends.
- Templates are built at run time from the art of the zone the creator picks, with the ground
  brush's own lessons about it. The cards show that level, not a drawing of it. A zone without slopes
  gets steps, and one without a loop gets hills.

## Levels made from a stage

A level remembers the stage its tiles come from (`ModLevelSettings.SourceStage`), in the project and
in a shared file.

1. The host loads the pictures of that stage's objects, and they behave as they do there.
2. A copied act keeps its moving tiles and colour cycles, drawn by the game's own animator. Colours
   the creator changed or gave to sprites are listed as steady and stay as they are. "Moving tiles"
   in the level settings turns this off. What a stage's events change stays behind.
3. The library offers only what works in the level. A copied act leaves out what can't work outside
   the original game. The level check names an object that needs another stage, and that finding
   blocks sharing. An object that only works where the game has it gets a warning if it was moved.

## Sharing

1. One shared file is one mod JAR with a cover, credits, `share-info.json` and, when the creator
   allows remixing, the project itself. It has no entrypoint and no classes, so it needs no trust
   prompt. Anything that contains code goes through the normal mod screen instead.
2. The level check runs first and every finding can be jumped to. An export error the check did not
   foresee is a typed reason with its own text, never a raw exception message.
3. Dropping a shared level on the window offers to play it at once. "Play it as a friend would"
   installs the finished file and plays that file, not the project in memory.
   Import runs the whole registration once and refuses a file that could never be switched on.
4. A sprite file (`.ogfsprite`) is the same library JSON for a chosen set of sprites, including
   everything they send out.
5. A shared level's own music and art replace the game's only while one of its zones is played
   (`PlayedZone`), from the zone's load to the next title, menu or ending. Mods without a campaign
   replace them everywhere, as before.
6. Shared levels stand beside the stock game. New Game and No Save never lead into them. They start
   as No Save does (configured or required team, no slot), from **Play** on their row in the mod
   manager, right after import, or as soon as an isolated session with them starts a game. The last
   level and GAME OVER lead to the master title, because the stock title and credits belong to a
   game that was not played.
   Mods with code keep their own start and ending.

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

## Known limits

- Level rules have no forced scrolling and no crushing by the camera.
- An act that only works as its game built it, such as one with Sonic 1 loops, cannot be copied.
  The creator gets a fresh level in the same style.
- Names of stock objects are English in every language.
- Panels are not mirrored for right-to-left languages; their text is.
- The desktop editor has no controller support and can't edit route tapes.
- Sonic CD projects depend on the disc's stage, so they are exported as editable projects and can't
  be shared as one playable file. There are no ready-made pieces for Sonic CD.
- Locks cover objects and rings, not terrain.
- Some zones offer ledges only, and a few bonus and boss stages have no ground to learn from. The
  [reference](../../guide/creating/level-editor-reference.md#ground-brush) lists them.

## Left out

- **Hosting levels online.** One file a creator hands over is the unit of sharing.
- **Forced scrolling.** It would also need crushing by the camera, which the rules don't have.
- **Copying acts with Sonic 1 loops.** Their loops remap collision, which an authored level can't.

## Rejected

- **Generating Java or scripts for behaviours.** It makes every shared level a code mod with a
  trust prompt.
- **Storing creations as object-art overrides.** Overrides replace stock art by key; they cannot
  add an object or carry behaviour.
- **Baking looks into `artOverrides` sheets.** A sheet replaces every frame, so a small change
  would copy ROM art into the shared file.
- **Reusing the level's undo history.** Undoing in the studio would revert terrain edits made
  before it opened.
- **A UI toolkit in the engine.** The desktop editor owns ImGui; the engine keeps its own HUD.
