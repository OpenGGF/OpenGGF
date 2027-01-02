# Draw your own sprites

The Sprite Studio is the drawing room of the [level editor](level-editor.md). Draw an
enemy, a block, a friend who talks or a gem to collect, choose what it does, and
put it in your level. You can also redraw the characters and objects the game
already has, and paint the ground. None of it needs code or another program.

This guide describes the **0.9.prerelease development line**. The studio is
experimental.

| If you want to… | Go to |
| --- | --- |
| Make a sprite and play with it | [Your first sprite](#your-first-sprite) |
| Draw, animate and colour | [Draw](#draw), [Animate](#animate), [Colours](#colours) |
| Choose what a sprite does | [Behaviour](#behaviour) |
| Make a new enemy from the game's pictures | [Poses from this game](#poses-from-this-game) |
| Give Sonic, a ring or a badnik a new look | [Redraw a character or object](#redraw-a-character-or-object) |
| Draw new terrain and slopes | [Paint the ground](#paint-the-ground) |
| Bring in a PNG or give a sprite to a friend | [Pictures and sprite files](#pictures-and-sprite-files) |

## Your first sprite

1. Open a project in the [level editor](level-editor.md). Press `Tab` for the
   library and choose **Objects**, **My sprites**, then **Draw a new sprite**. **Sprite
   Studio** in the menu (`F1`) gets you there too. If the level isn't a project yet, choose **Make a
   project** and carry on.
2. Pick one of the ready-made sprites, such as **Dawdle** the snail, or start
   from a blank one and say what it will be.
3. Draw on it. Everything you do can be undone with `Ctrl+Z`.
4. Open the **Behaviour** page and choose what it does.
5. Choose **Place in level** (`Ctrl+Enter`), then click where it should go.
6. Press `Shift+Tab` to play from there, and `Shift+Tab` again to return.

![The Sprite Studio with an orange snail on a large pixel grid, drawing tools on the left, colours on the right and five animation frames along the bottom.](images/sprite-studio/drawing.png)

*Dawdle on the **Draw** page.*

Your sprites wait under **My sprites** in the library. To change one, press `E` there, or
double-click it in the level. Every copy of it in the level changes too.

## Draw

The picture is in the middle, the tools are on the left, and the panel on the right
changes with the page you have open: **Draw**, **Animate**, **Colours** or
**Behaviour**.

| Key | Tool | Key | Tool |
| --- | --- | --- | --- |
| `B` | Pencil | `M` | Select |
| `E` | Eraser | `V` | Move |
| `G` | Fill | `I` | Pick a colour |
| `L` | Line | `C` | Change one colour everywhere |
| `R` | Rectangle | `H` | Touch area |
| `O` | Ellipse | `[` `]` | Brush size |

- With the pencil, line and shapes, the right mouse button erases. With the other
  drawing tools it picks a colour. `Alt` picks a colour with every tool.
- Hold `Shift` for straight lines, even shapes, or to fill every matching pixel.
- `X` and `Y` mirror what you draw, from left to right and from top to bottom.
- `Esc` gives up a line or stroke while you still hold the button.
- Turn the wheel to zoom. Drag with the middle button, or with `Space` held, to
  slide the picture.
- `Z` changes the size of the canvas. Choose which side stays where it is.

Copy a selection with `Ctrl+C` and paste it with `Ctrl+V` in another sprite, a new
look or the ground. The studio uses the closest colours there and says so if some had
to change. From a new look, only the pixels you drew can be copied.

The **touch area** is the part the player can bump into. **Fit to picture** sets it
for you.

On a controller, South draws, North opens the tool wheel, the bumpers change colour,
the triggers change frame, the right stick zooms, and Menu lists everything the
studio can do. The help page (`?`, View on a controller) shows the keys or buttons you are using.

## Animate

`N` adds a frame and `D` copies the open one. `S` shows the frames before and
after faintly behind your drawing, and `P` plays the animation.

A sprite can have a different animation for resting, moving, acting, getting hit and
being beaten. Any you leave out use the resting animation. Each step can show for as
long as you like, and an animation can run over and over, back and forth, or once.

## Colours

A sprite uses up to fifteen colours and one see-through one, picked from the 512
colours of the Mega Drive. Use a ready-made set, share a set between sprites, or give
a sprite its own. You can blend from one colour to another, swap two, or copy one to
a different place.

A new blank sprite has its own colours. If you change colours that other sprites use
too, the studio asks once whether to change **Only this sprite** or **All of them**.

You can also use the level's own colours. If you change one of those, the sprite
gets its own set and the level keeps its colours.

## Behaviour

| Enemies and dangers | Blocks and gadgets | Finds, friends and more |
| --- | --- | --- |
| Walks around | You stand on it | You collect it |
| Hops around | Carries you along | Talks to you |
| Flies around | Falls when you land | Just looks nice |
| Chases you | Bounces you | Sends out sprites |
| Hurts to touch | Works as a switch | |

Sprites that walk, hop or chase use your blocks and platforms as ground, and turn
around at walls. Flying enemies pass through them.

Each behaviour has a few settings, such as speed, how far it goes and how many hits it
takes. **More settings** has the rest:

- **Throwing.** An enemy can throw a plain ball or another of your sprites, straight
  ahead, at the player, in an arc or in a ring.
- **Bosses.** Mark an enemy as a boss, give it more hits, and let it speed up at half
  health. The screen stays at the fight until every boss there is beaten. A boss that
  falls out of the level comes back once to where the fight began; if it falls out
  again, it counts as beaten.
- **Swoop and fire.** Choose **Flies around**, turn on **This is a boss** and
  set **Throws** to **Swoop and fire**. Draw the right-side form first and
  the left-side form last in the idle animation. The drawings between them
  play in order on the way left and in reverse on the way back. The crossing
  sets the timing. Turn on **Last pose faces left** if you drew the two forms
  facing opposite ways.
  - For each side, choose **Dive and leap**, **Fly across** or **Nothing**.
    Diving shots pass under the floor before jumping out. They cannot hurt you
    while submerged. Use **Lower left side** or **Lower right side** to put
    one form closer to the ground.
  - **Mini copy** throws a small version of the current form. Choose another
    sprite to use its artwork instead. **At most at once** limits live shots
    and **Seconds** sets the pause on each side. Bosses flash white when hit.
- **Afterwards.** Beating, collecting or talking to a sprite can give rings, a
  shield, invincibility, speed shoes or a life. It can also make another sprite
  appear, flip a switch or finish the level.
- **Sounds.** Choose what is heard when a sprite throws, bounces, breaks, switches,
  talks or is collected, and when an enemy is beaten. Press a sound to hear it before
  you take it. **The usual sound** is what the game would play by itself, and **No
  sound** keeps it quiet. Every sound exists in all three games, so a shared sprite
  sounds much the same in each of them.
  To use a recording instead, open [Sound effects](level-editor.md#add-your-own-sounds)
  in **Projects and files**. Choose your sprite and the moment to change. All copies
  of that sprite in the act share the recording. It goes with the level and stays
  out of the standalone `.ogfsprite` file.
- **Switches and keys.** There are four switches, each with its own colour and mark. A
  block, platform, enemy or hazard can be there only while a switch is on or off, or
  until the player has enough keys. Any sprite the player collects can count as a key.
- **Paths.** Platforms and flying enemies go back and forth, in a circle or in a
  wave. A platform can wait for a rider first.

Time limits, starting rings, ring and enemy goals, weather, darkness, low gravity and
the moves the player may use belong to the level. Set them in **Level settings**
(`F3`).

## Poses from this game

In a Sonic 1 project, choose **New sprite** and look under **Poses from this
game**. On small screens, open **Ready-made** first.

- **Birds and fish** gives you six 64 × 64 frames from the special stage
  background. The bird is first and the fish is last. The four frames in
  between show them changing shape.
- **Chopper** gives you the jumping fish's two 32 × 32 poses.

You get a new flying enemy. The original object and the special stage stay as
they were. Try duplicating a frame, drawing closed eyelids on the copy and
putting that frame between two open eyes in **Animate**. Press `P` to watch.
Choose how the enemy moves, attacks or reacts to a hit in **Behaviour**. Set
the touch area to fit it, then use `Ctrl+Enter` to place it.

The pictures use the level's colours. If the level cycles a colour, it moves on
the enemy too. Pick a different line or give the sprite its own set in **Colours**.
Hold `A` to compare your drawing with the game. `Shift+A` restores the current
pose and `Ctrl+Shift+A` restores all the linked poses in this sprite. You keep
the animation, behaviour and any frames you drew from scratch.

When a sprite includes a game pose, choosing new colours keeps every frame on
the same numbered swatches. You can't swap two swatches in a set that a game
pose uses. Give a drawn sprite its own copy of the set if you want to swap them.

A game pose has a fixed size and position. Copy takes only the ink you added.
You can move a pasted drawing as often as you like before you put it down.
Use **Share this sprite** or **Share level**. You can't save these poses as a
PNG or sprite sheet. For each linked frame the file keeps the game and pose,
a check that identifies the picture, and the pixels you changed or erased.
Your friend needs a matching Sonic 1 ROM and a build with these poses. If the
picture is missing or different, check the selected game and ROM version.

## Redraw a character or object

Choose **Redraw a character or object** in the editor menu, or press `Ctrl+L` in the
studio. Pick a character, badnik, ring or other object from the level, and draw over its
poses with the usual tools. It keeps doing what it always did. You can also double-click
an object in the level to redraw it.

- Hold `A` to see the original.
- `Shift+A` puts the original back for one pose, and `Ctrl+Shift+A` for all of them.
- A new look can use the level's colours or have its own.

The look works in every level of this project and in what you share from it, including
a campaign. The game itself doesn't change. Your project and shared files hold only the
pixels you changed, and the rest comes from each player's own ROM.

To share a character's look for use outside your project, make a
[playable skin](../../modding/quickstarts/playable-skin.md) with the Creator Kit.
For a separate character with their own moves, start with the
[Sonic 2 character lesson](../../modding/quickstarts/character.md).

Some objects can't be redrawn in every level. The game gives each pose a fixed amount
of room, and the studio says so if a drawing needs more.

## Paint the ground

Point at some ground in the level view and press `D`, or choose **Paint the ground** in the
editor menu (`F1`). Here the picture is the level itself. To lay out new ground quickly,
use the level editor's [ground brush](level-editor.md#draw-ground) instead.

**Picture** draws on the tiles. A tile is often used in many places, and the studio
tells you how many. Choose **Change it only here** to leave the others alone, or
**Change it everywhere**. The **Select** tool cuts, copies, pastes and nudges a part of
the picture.

Tiles with a pink frame move in play, such as waterfalls and flowers. You can paint one in
one place, and it stands still there. You can't change it everywhere unless you turn off
**Moving tiles** in **Level settings**.

**Shape** decides where the ground is solid. Blue is solid, and you can jump up
through gold.

- Pull the ground up or down by hand, or place a ready piece: flat, a gentle or steep
  slope, a hill, a half pipe or a ceiling (`1` to `6`).
- **Take the shape from the picture** makes the ground follow what you drew.
- **Draw the ground too** paints the piece as well as making it solid.
- **Roll a ball over it** (`P`) tries out the slope.
- Loops need two tracks. Everything else uses both.

These changes belong to the level, so the level's own undo takes them back. A level has
room for a limited number of new pieces. If it runs out, use a piece it already has or
change it everywhere.

## Pictures and sprite files

- **Import picture or sprite** (`Ctrl+O`) opens a PNG or a shared sprite file. You see
  how it will look before you add it. It can clear the background, cut a sheet into
  frames, make the picture smaller and mix in-between shades with dots. You can also
  drop a file on the window.
- **Save picture** (`Ctrl+E`) writes the open frame and **Save sheet**
  (`Ctrl+Shift+E`) every frame, both as PNG. These work on your own drawings.
- **Share this sprite** (`Ctrl+Shift+S`) writes one `.ogfsprite` file with the
  drawing, animations, colours, behaviour and anything it throws or sends out. Your
  friend imports it the same way.

Your sprites also travel inside every
[level you share](level-editor.md#share-your-level). Only share pictures you made or
have permission to use.

## Limits

| | At most |
| --- | --- |
| Size of a sprite | 128 × 128 pixels |
| Frames in a sprite | 32 |
| Steps in an animation | 64 |
| Sprites in a project | 64 |
| Sets of colours in a project | 8 |
| 8 × 8 tiles in all frames of all sprites together | 8,192 |
| PNG picture | 16 MiB, 2048 × 2048 pixels in all, 4096 on the longest side |
| Sprite file (`.ogfsprite`) | 8 MiB |

The names of the games' own objects are in English in every language.
