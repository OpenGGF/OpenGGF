# Level editor reference

The exact rules, sizes and limits of the [level editor](level-editor.md). You don't need
this page to build a level. If you're new, start with
[your first level in ten minutes](level-editor.md#your-first-level-in-ten-minutes).

It describes the **0.9.prerelease development line**, including the unpublished
candidate Mod API.

| Looking for | Section |
| --- | --- |
| Ways to start | [New project](#new-project), [Clone a level](#clone-a-level), [Edit a stock layout](#edit-a-stock-layout) |
| Files the editor can open | [Open and import](#open-and-import) |
| Ground and terrain | [Ground brush](#ground-brush), [Blocks, chunks and patterns](#blocks-chunks-and-patterns), [Select, copy and fill regions](#select-copy-and-fill-regions) |
| Objects | [Library and stamps](#library-and-stamps), [Object properties](#object-properties), [Areas](#areas), [Goals](#goals) |
| The level itself | [Properties and resizing](#properties-and-resizing), [Level settings](#level-settings), [Palette colours](#palette-colours) |
| Several levels, your own tiles | [Campaigns](#campaigns), [Import art](#import-art) |
| What a save or a playtest does | [Saves](#saves), [Playtests](#playtests), [Title card](#title-card) |
| Recorded routes | [Edit route tapes](#edit-route-tapes) |
| The desktop app | [OpenGGF Editor on the desktop](#openggf-editor-on-the-desktop) |
| Files for mods | [Export a level](#export-a-level), [Sonic CD native projects](#sonic-cd-native-projects) |

Every key is listed under [level editor controls](../playing/controls.md#experimental-level-editor).

## Start a level

### New project

When the hub has no projects, choose a game and open a starting point to use its
default zone. To choose a different zone, open **New project** under **Projects
and files**. Once you've saved a project, the hub also offers **New project**.

You'll need the ROM of the game you choose. Pick the zone with left and right,
or see all of them in a list. Acts of a zone that
look different are listed one by one.

The new level has the art, palettes, background, music and objects of that act. In Sonic 3 &
Knuckles it also has the act's object family: `S3KL` for Sonic 3 objects or `SKL` for Sonic &
Knuckles objects. The family decides what each object number means. For full control, start
from **Empty**, then set the size, camera limits and music under **Level properties**.

A few places have no ground to build with. The page says which starting points can't be made
there. Acts whose background only works with their own events aren't in the list.

A zone's art can include pieces whose tiles belong to another zone, or arrive later in
the game. The editor leaves those out of a new level.

### Clone a level

**Copy a level from the game**, on the New project page, makes a playable copy. It
leaves out objects that only work in their own stage.

With a stock level open, **Clone native layout as project** makes a strict copy of its
layout and placements. With a project open, **Clone this layout** makes a named copy of
the project.

Both give you an authored level with a fresh runtime. The level remembers the stage it was
made from. That stage's objects keep their pictures and behaviour, its
[moving tiles](#moving-tiles) keep moving, and its background scrolls as it does there. The
stock zone's events, terrain swaps, water programs and PLC scripts don't come along. A
strict clone fails with an explanation if the layout remaps its collision, as Sonic 1 loops
do, or if a placed chunk has missing art. A chunk that isn't placed keeps its index and
collision, and its missing tiles are transparent. An object that doesn't work in an authored
level stops a playtest or an export until you remove it.

### Edit a stock layout

To edit a stock level in place, set `debug.flags.editor: true`, load the zone and act,
and press `Shift+Tab`. This keeps the ROM's collision and camera rules, including Sonic 1
loops.

- `Ctrl+S` saves terrain, object and ring edits. Saving again keeps the earlier ones.
  Put a block, chunk or map cell back to its original value to drop it from the save.
- If another editor has saved the level since you loaded it, your save leaves that file
  alone and says so. Clone the layout as a project to keep your changes.
- Changes that the game makes to the terrain while you play stay out of the file.
- Palettes are read-only. For palettes, imported art and project settings, make a
  project.
- Sonic 3 & Knuckles edits are saved, but the game doesn't apply them when it next
  loads the level. Use a project there.
- Sonic 3 & Knuckles starts from the zone's full art, not from art used only in an
  intro.

### Open and import

**Open file** in the project hub, or **Projects and files → Open project**, opens an
`.ogfproject`. **Import exported level**, also in **Projects and files**, reads a folder
with a `level.json` and its binary files. Choose the game it belongs to. Importing makes
a new project and leaves the export alone.

**Import content**, in the editor menu or under **Advanced** at the master title, takes
one item at a time. Use **Browse files**, or drop the item on the window:

| Item | What happens |
| --- | --- |
| `.ogfproject`, or a native project folder or ZIP | Opens as a project |
| Level folder, `level.json`, or a ZIP with one level | Becomes a new project |
| Shared level, mod or mutator JAR, or a ZIP with one JAR | A shared level offers to play. Others are installed |
| `.ogfsprite` file, PNG picture, WAV or OGG music | Goes into the open project |

A ZIP can hold a level's files at its root or inside one folder. You see what was found
before anything changes, and the editor asks about unsaved work first. Mods and mutators
install at the master title and stay off until you switch them on. See
[installing mods](../../modding/installing-mods.md). Close any open dialog, and leave
gameplay, before you drop something.

## Terrain

### Ground brush

The ground brush (`G`) learns how ground joins up from the act your art comes from, and
draws in the same style. It has four sizes. A stroke is one undo step.

New shapes take up free block and chunk numbers. When fewer than ten are left, the editor
tells you. When there are none, only shapes that exist already can be drawn.

These places have no gentle slopes to learn from, so the brush draws ledges only:

| Game | Ledges only |
| --- | --- |
| Sonic 1 | Green Hill, Labyrinth, Star Light, Final Zone, the ending |
| Sonic 2 | Chemical Plant, Aquatic Ruin, Mystic Cave, Oil Ocean, Sky Chase, Wing Fortress, Death Egg |
| Sonic 3 & Knuckles | Hydrocity, Mushroom Hill 1, Lava Reef 1, Sky Sanctuary 2, the Lava Reef and Death Egg boss stages, Balloon Park, Desert Palace, Chrome Gadget, the ending |

The brush has nothing to learn from in the Doomsday Zone, the Gumball, Glowing Spheres and
Slot Machine bonus stages, and the first Death Egg boss stage. Place blocks there by hand.

### Blocks, chunks and patterns

A level is a map of **blocks**. A block is made of 16×16 **chunks**, and a chunk of four
8×8 **patterns**. `Enter` goes into the selected block and then its chunk. `Esc` goes
back. The library and the hotbar follow along, so inside a block they show chunks.

| Inside | Key | Changes |
| --- | --- | --- |
| Block | `H` / `J` | Flip the chunk |
| Block | `V` | How the chunk is solid |
| Block | `[` / `]` | Which collision shape it has |
| Chunk | `H` / `J` | Flip the pattern |
| Chunk | `G` | The pattern's palette line |
| Chunk | `T` | Whether the pattern is drawn in front |

`L` switches between the foreground (FG) and the background (BG).

An edit here changes only the block you went into. If the same block or chunk is used
elsewhere, the editor makes a new one for this place. If the level has no free number
left, it says so and changes nothing. Use a piece you already have, or start from a zone
with more room.

Erasing uses a piece that is really empty: transparent and not solid. If the zone has
none, the editor says so and leaves the level alone.

Sonic 1 has one collision path, so the primary and secondary shape must match before you
can export. Sonic 2 and Sonic 3 & Knuckles have two. `P` switches which one you see. To
draw a new shape, use [Paint the ground](sprite-studio.md#paint-the-ground).

### Select, copy and fill regions

`Shift` + left drag selects a rectangle of map cells. Without a mouse, use `F6` at one
corner and again at the opposite one. The rectangle covers terrain on the open layer, and
the objects and rings whose centre is inside. Rings that the game stores as one group
always go together.

| Command | Key |
| --- | --- |
| Copy, cut, paste | `Ctrl+C`, `Ctrl+X`, `Ctrl+V` |
| Delete region | `Del` |
| Fill region with brush, Flood fill at cursor | From the menu's command list |
| Clear the selection | `Esc` |

- Pasting shows a preview first. Move it, then click or press `Enter` to place it, or
  `Esc` to cancel. It can't be placed outside the level.
- A flood fill spreads up, down, left and right on the open layer. Both fills change only
  terrain and need a block as the brush.
- Every cut, paste, delete and fill is one undo step.
- The clipboard is cleared when you open another level. Use a stamp to keep something
  for longer.

### Moving the view

Zoom goes through about ¼×, ½×, then whole steps from 1× to 8×. `Ctrl+0` returns to 1×.
Moving the view and zooming are not undo steps.

The arrow keys step one block for terrain and 8 pixels for objects and rings. While you
carry something, `Ctrl` + arrows moves it by one pixel.

## Objects

### Library and stamps

| Limit | |
| --- | --- |
| Size of a stamp | 16×16 blocks, 512 objects and rings |
| Stamps in a project | 128 |
| Length of a name | 32 characters |
| **Recent** | 24 items |
| **Favourites** | 256 items |
| Rings drawn in one go | 128, 12 to 96 pixels apart |

Stamps, favourites and locks are saved in the project. A stamp remembers the sprites you
drew, and brings back one that you have deleted since. Locks work on objects and rings,
not on terrain. Hiding is only a view: hidden things still play, save and share.

There are 48 ready-made pieces: 11 for Sonic 1, 19 for Sonic 2 and 18 for Sonic 3 &
Knuckles. The loop from Angel Island 1 needs a spin dash.

The library shows what works in your level. Scenery drawn with a stage's own tiles is
offered in levels made from that stage. If your level holds something that needs another
stage, the level check names it, and you remove it before sharing. A few objects only work
where the game has them, and the level check tells you if you moved one. `X` also shows
internal objects.

Pictures come from your ROM while you work. Projects and exports hold no copies of stock
sprites.

### Object properties

`F2` opens the properties of the selected object. Up and down choose a row, left and right
change it. Springs show their direction and strength, monitors their contents, and spikes,
checkpoints, platforms and many enemies have rows of their own. This covers 52 object
types: 19 in Sonic 1, 20 in Sonic 2 and 13 in Sonic 3 & Knuckles. The
[coverage list](../../status/editor-object-property-coverage.md) names every one.

Every object also has its **Raw subtype**, the number the game itself reads. Looking at an
object never changes that number, even if the editor has no name for it. `=` and `-`
change it by one, and `R` switches respawn tracking.

A name in this list doesn't mean the object works in an authored level. Some only work in
their own stage.

### Areas

Areas are in the library under **Areas**. Place one, drag its handles to size it, and
press `F2` for its settings.

| Area | What it does |
| --- | --- |
| Camera | Holds the camera inside limits until the player leaves, or passes an X or Y line you set |
| Music | Plays a stock track or your own when the player walks in. Can play once |
| Warp | Sends the player to its pair. Place a second warp for the exit |
| Stageplay | Plays a `.stageplay` scene on entry, or when the player presses **Up** |

- Two warps share a link. A two-way warp changes both ends in one undo step. A copied pair
  gets its own link. A warp without a partner must be fixed before you play or export.
- A Stageplay area can play once, or remove itself. The game always waits while the scene
  plays. The scene must be in the project's folder. A campaign export takes scenes and
  their files along.

### Goals

**Goal sign** (`openggf:authored-goal`) ends a level with the game's own results. It works
in all three cartridge games and in every act, also where the stock signpost would remove
itself.

In Sonic 1 and Sonic 2, the camera stops at **Camera maximum X** and the level ends when the
player's centre is 296 pixels past it. Keep solid ground all the way there. For example,
in a level 1024 pixels wide, use a camera maximum of 704, put the goal near 920, and have
floor up to 1023. The level then ends at 1000. Moving only the sign doesn't move the
camera limit.

You can also ask for rings or beaten enemies before the level can end. See
[Level settings](#level-settings).

## The level

### Properties and resizing

**Projects and files → Level properties** holds the name, start, camera limits, music and,
for Sonic 3 & Knuckles, the object family. Changes can be undone.

- Start, object and ring positions are centres, in level pixels.
- Camera limits hold the camera during play. The editor can still go everywhere. X goes
  from 0 to 65535, and Y from −32768 to 32767. The limits must be
  inside the map, and the start in view: up to one 320×224 screen beyond the right and
  bottom limits.
- A new level leaves one 320×224 screen free beyond the right and bottom limits.
- **Music** is `stock:` and a number, such as `stock:129`, or a track of your own as
  `owner:name`. **Level music** picks either one by name.
- [**Sound effects**](level-editor.md#add-your-own-sounds) in **Projects and files**
  replaces player, level and Sprite Studio sounds in this act. The editor keeps
  the files in `audio/effects/` next to the saved project. Keep that folder
  with it if you move the project. Each file can contain up to 30 seconds
  and 32 MiB of decoded sound. If you change a sprite's behaviour, **Unused
  sounds** lets you remove recordings for moments it no longer has.
- Changing the object family can turn existing object numbers into different objects. Play
  the level again afterwards.

**Resize level** counts in map cells:

| Game | One map cell | Made of |
| --- | --- | --- |
| Sonic 1 | 256×256 pixels | 16×16 chunks |
| Sonic 2, Sonic 3 & Knuckles | 128×128 pixels | 8×8 chunks |

Growing keeps everything and adds empty space on the right and at the bottom. To shrink,
set **Allow cropping** to `yes`. Objects and rings outside the new size are removed, and a
ring group goes as a whole. The start moves inside if it has to. Undo brings everything
back. Camera margins are kept while they fit. After you shrink a level below one screen
and grow it again, check any camera limits you set yourself.

### Level settings

`F3` opens the page. Every change is one undo step, and playtests, exports and shared files
all use it.

| Setting | Choices |
| --- | --- |
| Background | **Flat**, or the scrolling of a stock level (below) |
| Water | Off, or on at a height you choose in steps of 16 pixels |
| Allowed team | Anyone, or one team |
| Time limit | Off, as in the game, or up to 10:00 in steps of 30 seconds |
| Rings | How many you start with, and how many you need to finish |
| Enemies to beat | 0 to 999 |
| Weather | Clear, rain, snow, leaves, embers or fog, in three strengths. Rain and snow can have wind |
| Moves | Spin dash, shield moves, flying, gliding and super form: as in the game, off, or on where the game can |
| Mood | Darkness and low gravity |
| Moving tiles | On or off, in levels whose stage has them (below) |

A background scrolls as it does in its own act, and you can choose that of nearly every
act. The exceptions only work with their act's events: Sky Sanctuary 2, the Lava Reef boss,
the slot machine and the ending of Sonic 3 & Knuckles. A choice sets how your background
layer scrolls. It doesn't bring in that zone's art, so for a zone's whole look, choose it on
the New project page.

Water uses underwater colours from your ROM: those of Labyrinth, Aquatic Ruin or
Hydrocity 1. In Sonic CD they come from Tidal Tempest on your disc. The stock water events
don't run.

#### Moving tiles

Many stages have tiles and colours that change in play, such as waterfalls and flowers. A
copied level keeps them. **Moving tiles** in **Level settings** switches them off, or on in
a level you started another way. What the events of an act change doesn't come along.

You can [paint over a moving tile](sprite-studio.md#paint-the-ground) in one place, and it
stands still there. To change one everywhere, switch **Moving tiles** off first.

### Palette colours

**Level palette (Genesis colors)** in the menu shows four lines of sixteen colours. Choose
a colour, then set its red, green and blue. Each can be **0, 36, 73, 109, 146, 182, 219**
or **255**, the values the Mega Drive can show. Every change is one undo step.

Line 0 belongs to the character. In Sonic 3 & Knuckles some cells also belong to the score
display. The editor locks both. An older colour that isn't a Mega Drive colour stays as it
is until you change it. The editor tells you when a colour changes in play. Pick another
one for it, and it stays that way.

## Campaigns and art import

### Campaigns

**Projects and files → Campaign levels** sets the order. Add `.ogfproject` files by their
path relative to this project, including this one. An empty list means only this level.
All levels must use the same game and the same **Allowed team**.

**Share bundle** makes one file for friends. **Export playable campaign** makes a mod JAR
with a mod ID, title, version and author that you type in. Neither contains code. The
campaign starts from **Play** in **Mods**, and the last level leads back to where you
started it. Levels that share a name become the acts of [one zone](#title-card).

### Import art

**Projects and files → Import art** turns a PNG and its sheet YAML into patterns. Both must
be in the project's folder, or in another folder you choose. The editor checks tile sizes,
colour counts, free pattern slots and locked palette cells first, then adds everything as
one undo step. Then go into a chunk to build with the new patterns.

Imported tiles take empty slots that nothing uses. If you paste copied terrain after its
tiles were replaced, the paste stops and changes nothing. Bring the art back, or copy
again. See [`ggfmod convert art`](../../modding/ggfmod.md) for the file rules.

To change tiles by drawing, use [Paint the ground](sprite-studio.md#paint-the-ground).

## Saves and playtests

### Saves

An `.ogfproject` holds the whole working document: art, both layers, collision, palettes,
objects, rings, sprites, looks, music, settings and campaign order. It can be up to
64 MiB. It is separate from your ROMs and your game saves.

- A save is checked before it replaces the old file, and the old file goes under **Saved
  versions** first. If either fails, the old file stays and your level stays open.
- A damaged file, or one from a newer version, gives an error and isn't changed.
- Undoing back to the last save clears the unsaved mark.
- If a mod that supplies an object or a track is missing, the project remembers it. Turn
  the mod on, or change the object, before you play.
- After you restore unsaved work, the first save asks whether to replace the file or save
  a new level. The replaced one stays under **Saved versions**.
- A save only replaces the file you opened. If another editor or a sync program has changed
  it since, your save leaves it alone. You can save as a new level, or open the changed
  file and give up your changes. The editor compares the file right before it writes, so
  only a change in that very moment can slip past it.
- If a project is already open in another editor, you're usually told when you open it, and
  your save asks for a new name. Editors tell each other through an empty file called
  `.openggf-in-use` in the project's folder. This doesn't work in every folder, such as
  some network drives. Your saves are compared either way.
- Each project or scene with unsaved changes has its own recovery copy, which no other one
  writes to.
- If you make a project from a level you've changed and some of it can't come along, the
  editor first asks whether to save the level.
- Stageplay scenes you haven't saved get recovery copies too. Stageplay offers them the next
  time you open it.
- The hub shows a project on a disconnected drive as **Not reachable**. Try again, open a
  saved version, or take it off the list.

Closing a project offers **Save and continue**, **Discard changes and continue** and
**Continue editing**. Quitting offers **Save and quit**, **Quit without saving** and
**Cancel quit**. **Exit to title** leaves the editor for good, so a game you came from
doesn't carry on.

### Playtests

Every playtest starts from a fresh copy of the level. Nothing you collect, break or trigger
goes back into the project, and nothing is written to your game saves.

`Shift+Tab` starts at the cursor. That can be anywhere the camera can show, which includes
the last screen beyond the right and bottom camera limits. If the cursor is inside the
ground, the player starts at the nearest free spot above or below it. For a stock level,
the whole terrain counts. `F5` always uses the start.

### Title card

The game's own letters write the name of your level when the game has every letter of it.
Otherwise OpenGGF writes the whole name in its own lettering, so digits, accents and other
alphabets work too. A long name takes two lines.

In a campaign or bundle, levels with the same name are the acts of one zone and show their
act number. A level that is alone with its name shows none.

## Edit route tapes

A route tape is a recorded controller route: `<stem>.route.json` (how the route
starts: ROM, level, team, width and start clock) and `<stem>.script` (one row per
controller poll, both pads, physical buttons). Open the **Routes** workspace from
the plate beside **Stageplay** or from the command sheet, then **Open route**
(`Ctrl+O`) or **New route** from the route menu (`F1`), which starts a cold-level
draft over neutral rows.

The timeline shows P1's eight buttons above P2's. Move the cursor with
**Left/Right** (`Shift` steps 60 rows, the bumpers page) and the button with
**Up/Down**; **Space** or South toggles the button, **M** or West marks a range,
North (or `Insert`/`Delete`) opens row actions. Every edit is one undo step.

**Replay** (`R`) plays the working rows from a cold boot in a separate worker and
reports **Qualified**, **Passes replay; not saved** or **Not qualified: stopped
at row N**, moving the cursor to that row. When the editor shows the route's
level, the replayed path is drawn over it and the view follows the cursor.
**Save qualified** (`Ctrl+S`) replays first and writes the files only after a
passing replay. **Save draft** keeps unfinished work: the manifest is marked as a
draft, tests and native checks refuse it, and a draft never replaces a qualified
route. The panel lists the route's goals, which replay checks on every row.

**Repair** keeps the rows before the first editable row, then follows a reference
(the route's saved rows, another route, a route script, a BizHawk movie, or a
track recorded on the engine a movie's rows were authored against) and
searches new rows only where play drifts from it. A solved repair replaces the
working rows as one undo step, reports how many original rows it kept, and marks
kept and searched spans on the timeline; it still needs **Save qualified**. A
stopped repair names the furthest row it reached and offers **Use best attempt**
to inspect that unqualified attempt.

**Goals** are the route's legs, checked on every row of a replay: reach a region,
board or ride an object, attach or hold (grab, hang, tube, airflow and so on),
wait for an object's phase, defeat a boss, or cross into the next level. **Add leg**
builds one; its target is the placed object nearest a point (the player's position
at the cursor by default) or an object picked from **Scan objects here**, which plays
the rows to the cursor in a separate worker and lists the live objects that report
a phase, an attachment or hit points, including ones spawned at runtime such as a
replica boss. **Edit goals as text** edits the whole program in the manifest's format.
**Plan** keeps the rows before a chosen row and searches rows that complete every
leg in order; a solved plan replaces the rows and goals as one undo step and still
needs **Save qualified**.

Stageplay input rows (an applied **Plan route**) open here too, from **Edit input
rows** in Stageplay. Then the panel names the actor and frames, file, replay and
repair commands are off, and **Apply to scene** returns the rows to the scene as
one Stageplay undo step.

Rows are numbered from 0 throughout: the timeline's **Row 156 of 226** is the
157th of 226 rows, as in replay messages and **Go to row**. **Export BK2** writes a new BizHawk movie of the rows and never
overwrites a file. The panel lists the manifest's native observations, such as
lag frames seen on BizHawk; they are display only and never change a replay.

## Export a level

An export writes the level as separate files, for creators who build a mod around it. To
give a level to a friend, [share it](level-editor.md#share-your-level) instead.

Choose **Export level** (`Ctrl+Shift+E`) and a new folder. The form suggests
`exports/editor/<game>/<name>`. An export never replaces a folder. Keep the `.ogfproject`
as the file you edit.

| Game | Format | Also checked |
| --- | --- | --- |
| Sonic 1 | `ModLevelDefinition` v1, 16×16-chunk blocks | Object and ring encoding, supported objects, one collision path |
| Sonic 2 | `ModLevelDefinition` v1, 8×8-chunk blocks | Object encoding, supported objects |
| Sonic 3 & Knuckles | `ModLevelDefinition` v2, 8×8-chunk blocks | `S3KL` or `SKL`, palette ownership, objects that work in a custom zone |

- The export uses the project's name, start, limits, music and settings. Ring groups become
  single rings.
- A project can hold more art and other colours than an export allows. If something doesn't
  fit, the error names it, and neither the project nor the folder is changed.
- Colours must be Mega Drive colours. In Sonic 3 & Knuckles the character's line and the
  score's cells belong to the game. Ground may use the score's colours on line 1, and then
  shows them as the game has them.
- The finished folder is read back and checked before it appears.

To carry on, see the [creator handbook](../../modding/index.md), the
[level formats](../../modding/formats/level-definition.md) and
[`ggfmod`](../../modding/ggfmod.md). An export contains data from the ROM. Exporting it
doesn't give you permission to pass that data on.

### Sonic CD native projects

Sonic CD projects always start from one of the game's own stages: choose **Sonic CD**, a
zone, then an act and time period. Use a verified Japanese, European or USA disc.
Keep the same disc available to reopen or play the project.

- The project keeps a reference to the stage, its size and your edits. A playtest loads the
  stage from the disc and then applies your terrain, tile, object and ring edits.
- Objects you move keep their second subtype and time periods. New ones get second subtype
  zero and only the period you chose.
- **Resize level** goes up to 64 columns and 16 rows. The water rules of Tidal Tempest
  reach only eight rows. Move the start into the part you keep before you crop.
- Sonic CD levels can't be shared as one playable file.

**Export native project** (`Ctrl+Shift+E`) writes a folder, or an archive if the path ends
in `.zip`. It holds one `native-project.json` with the stage reference and your edits. The
unchanged terrain, art and placements stay on the disc. To edit it elsewhere, drop it on
the window and open it with the same verified disc, then save it as a new `.ogfproject`.

## OpenGGF Editor on the desktop

[OpenGGF Editor](https://github.com/OpenGGF/OpenGGF-Editor) is an optional app for mouse and
keyboard. When you install it, it replaces the built-in interface. Projects, undo, saves,
playtests and sharing are the same.

- The ground brush, stamps, the whole-level map and the Sprite Studio are all there.
- Your first project starts a short tour. The **Help** menu brings it back.
- Files open in your computer's own file window, in the folder you used last.
- Panels come back as you left them. **View → Reset layout** puts them where they started.
- If something breaks inside the app, it keeps a copy of your unsaved project and scene
  before it closes, and offers them the next time.

## Known limits

- The editor doesn't change the games' own cutscenes, events or boss scripts.
- The names of stock objects are in English in every language.
- Panels aren't mirrored for languages that are read from right to left. Their text is.
- [OpenGGF Editor](#openggf-editor-on-the-desktop) has no controller support and can't edit
  route tapes.
