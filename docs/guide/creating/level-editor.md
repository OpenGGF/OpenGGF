# Make your own levels

Build a level, play it, and give it to a friend as one file. You don't need to write
code or use another program.

You need OpenGGF on a computer and your own copy of Sonic 1, Sonic 2 or
Sonic 3 & Knuckles. You can use that game's art, music and sounds or add your own.
[Sonic CD](level-editor-reference.md#sonic-cd-native-projects) works a little differently.

This guide describes the **0.9.prerelease development line**. The editor is
experimental, and a published version may have less in it.

```mermaid
flowchart LR
    A[Pick a starting point] --> B[Build]
    B --> C[Play]
    C --> B
    C --> D[Save]
    D --> E[Share]
```

| If you want to… | Go to |
| --- | --- |
| Get going right now | [Your first level in ten minutes](#your-first-level-in-ten-minutes) |
| Draw ground and place things | [Build](#build) |
| Change the weather, music or rules | [Set the rules and the mood](#set-the-rules-and-the-mood) |
| Try it out | [Play your level](#play-your-level) |
| Keep it safe, or get lost work back | [Save and get work back](#save-and-get-work-back) |
| Give it to a friend | [Share your level](#share-your-level) |
| Put several levels in a row | [Bundle several levels](#bundle-several-levels) |
| Look up a key | [All editor keys](../playing/controls.md#experimental-level-editor) |
| Know the exact rules and limits | [Level editor reference](level-editor-reference.md) |

## Your first level in ten minutes

1. **Open the editor.** On the OpenGGF title, choose **Advanced**, then **Editor
   projects**. In a narrow window, **Advanced** is called **More**.
2. **Pick a starting point.** On your first visit, choose a game you have a ROM for
   and open **Flat ground**. If the hub already lists your projects, choose **New
   project** first. You can then pick a game and zone, choose **Flat ground** and
   select **Start building**.
3. **Follow the tour.** It shows one small step at a time and moves on when you've
   done it. You can pause or skip it, and start it again later from the menu (`F1`).
4. **Draw some ground.** Press `G`. Hold the left mouse button and drag to draw.
   Drag with the right button to rub out. Press `Esc` to put the brush away.
5. **Add an enemy.** Press `O` to switch from the ground to objects. Press `Tab` to
   open the library, choose **Enemies**, pick one and click where it should go.
6. **Play.** Press `F5` to play from the start, or `Shift+Tab` to play from where you
   are. Press `Shift+Tab` again to come back.
7. **Save.** Press `Ctrl+S`. The first time, the editor suggests a file name. Choose
   **Save**.

That's a level! If something goes wrong, `Ctrl+Z` takes it back, step by step. Try
things out. You can't break anything.

### Starting points

| Starting point | What you get |
| --- | --- |
| **Flat ground** | Easy flat ground with rings and a goal |
| **Hills** | Rolling slopes, or steps to hop up where the zone has no slopes |
| **Sky platforms** | Floating islands with rings and a goal |
| **Loop run** | A fast run into a loop, then a goal (not in Sonic 1) |
| **Empty** | Nothing yet |
| **Copy a level from the game** | One of the game's own levels, to change as you like |

The **Zone** you choose gives your level its ground, objects, music and moving
background. The pictures on the page show what you'll get. If a zone has no loop, **Loop
run** gives you hills instead, and the page says so.

Some levels can't be copied, such as the Sonic 1 ones with loops. The editor then
offers **Start fresh in this style**: a new flat level with the same look and music.
A copy keeps the look of its stage, and its waterfalls and flowers keep moving, too. A few
objects that can't work in a level of your own are left out.

## Build

### Find your way around

The level fills the screen. The bar at the bottom holds ten **brushes**, the things
you can place. Press `1` to `0` to pick one. `O` switches between the **ground**,
**objects** (enemies, springs, monitors) and **rings**.

| Do this | To |
| --- | --- |
| Press the arrow keys | Move the cursor |
| Drag with the middle mouse button | Slide the level around |
| Turn the mouse wheel | Zoom in and out |
| Press `Tab` | Open the library, with a picture of everything |
| Press `Q` | Open a wheel of tools for what you're doing |
| Press `F` | Hide the bars to see more of your level |
| Press `W` | See the whole level at once |
| Press `F1` | Open the menu |

Forgot a key? Choose **All commands and shortcuts** in the menu.

**With a controller**, the left stick moves the cursor and the bottom button (A on
Xbox, Cross on PlayStation) places. The top button opens the library. Hold View for the
tool wheel, and press Menu for the menu. The bottom of the screen always shows what the
buttons do.

### Draw ground

The **ground brush** is the easy way to make ground. Press `G`, or click **Ground**
beside the brushes, and draw where the ground should be. Edges, corners and slopes
join up by themselves.

| Do this | To |
| --- | --- |
| Drag with the left button | Draw |
| Drag with the right button | Rub out |
| Press `[` or `]` | Make the brush smaller or larger |
| Press `N` | Switch between slopes and ledges |
| Press `Esc` | Take back the stroke you're drawing, or put the brush away |

Some zones have no gentle slopes, so the brush only draws ledges there. A few places,
such as the Doomsday Zone, have
[no ground to draw with](level-editor-reference.md#ground-brush) at all.

If a stroke would change blocks you placed by hand, the editor marks them first, so
you can stop in time.

A level has room for a limited number of new ground pieces. The editor tells you when
you're running low. If you run out, shapes you've already used still work.

### Place blocks yourself

You can also place the game's **blocks** one by one. Put the ground brush away, open
the library with `Tab` and pick a block. Click to place it, or drag to place a row.

- Right-click a block in the level to use the same one again.
- `H` and `J` flip parts of a block when you're
  [inside it](level-editor-reference.md#blocks-chunks-and-patterns).
- `Del` clears the block under the cursor.
- **Goes beside** in the library shows what the game itself puts next to that block.
- `C` shows where the ground is solid. Use it when a floor looks right but you fall
  through.

To draw your own ground and change its shape, point at it and press `D`. That opens
[Paint the ground](sprite-studio.md#paint-the-ground).

### Place enemies and objects

Press `O` to switch to objects. Pick one from the library and click in the level.

| Do this | To |
| --- | --- |
| Click a thing | Select it |
| Drag it | Move it. Hold `Ctrl` as well to place it exactly |
| `Alt` + drag, or press `Ctrl+D` | Copy it |
| Press `B` | Draw a box around several things |
| Press `F2` | Change what it does, such as what's in a monitor |
| Double-click it, or press `Enter` | Change how it looks |
| Press `H` or `J` | Flip it |
| Press `Del` | Remove it |

Your level needs a **goal**. Place the **Goal sign** where the level should end. **Flat
ground**, **Hills**, **Sky platforms** and **Loop run** already have one.

The library has **areas** too. They can hold the camera, change the music, send the
player somewhere else or start a scene. Drag the square handles to resize one.

While you're placing objects, you can also drag the **start**, the **water surface** and
the **camera limits**. The camera limits decide how much of the level the player can
see.

### Lay out rings

Press `O` again for rings. `N` changes the shape: one ring, a line, an arc or a circle.
Click for one ring, or drag to draw a shape. `[` and `]` move the rings closer together
or further apart.

### Use ready-made pieces and stamps

Press `U`, or open **Stamps** in the library. Under **Ready-made** are loops, hills,
bridges and other pieces from the game, if your zone has any. Pick one and click where
it should go. It brings its rings and objects along, but no enemies. You may need a
spin dash or a good run-up to get around a loop.

You can make your own, too. Hold `Shift` and drag over a part of your level, then press
`K`. Now it's a **stamp** you can use again and again.

### Draw your own sprites

In the library, choose **Objects**, **My sprites**, then **Draw a new sprite**. This
opens the Sprite Studio. Draw an enemy, a block or a friend who talks, choose what it does, and
put it in your level. [Draw your own sprites](sprite-studio.md) shows you how.

![The Sprite Studio with an orange snail on a large pixel grid, drawing tools on the left, colours on the right and five animation frames along the bottom.](images/sprite-studio/drawing.png)

*Dawdle the snail is one of the ready-made sprites. Change it as much as you like.*

### Lock and hide things

It gets hard to click the right thing in a full level. `Ctrl+L` **locks** an object or
ring so you can't move it by accident. Point at it and press `Ctrl+L` again to unlock
it.

Press `X` for a wheel that **hides** objects, rings or level marks. They're only hidden
while you build. When you play, everything is there. `Ctrl+Shift+L` shows and unlocks
everything.

### See the whole level

`W` shows your whole level as a map. Click a place to go there. `Home` finds the start
and `End` finds the goal. On that map, `M` turns on a small one that stays in the
corner while you build, if your window has room for it.

## Set the rules and the mood

Open **Level settings** with `F3`. You can choose:

- the background, and whether there's water and how high it is
- the weather, wind and darkness
- a time limit, and how many rings you start with
- how many rings to collect or enemies to beat before the level can end
- who may play it, and which moves they may use
- low gravity

For music, open the menu and choose **Projects and files**, then **Level music**. Move
through the list to hear each track. **Add your own music** takes a WAV or OGG file. Save
your project first.

## Add your own sounds

Save your level. Open **Projects and files → Sound effects**. Try **Jump**,
then **Choose a sound file**. Pick a 16-bit WAV or Ogg Vorbis recording up to
30 seconds long. The editor copies it into your project and plays it. Choose
**Listen** to hear it again, or press `F5` back in the editor and jump.

Scroll down past **Player** and **Level** to find your sprites. You can give a
badnik its own shot, or a boss one sound when hit and another when beaten.
Only moments that make sense for that sprite appear. A one-hit enemy goes
straight to its defeat sound.

**Use the usual sound** removes the recording from that event and keeps the
file in your project. You can also undo the change. Save before sharing.
Recordings travel with the level, including when someone remixes it.

## Play your level

| Key | What happens |
| --- | --- |
| `F5` | Play from the start |
| `Shift+Tab` | Play from the cursor. Press it again to come back |

Playing never changes your level. When you come back, everything is where you left it,
and you can still undo. You also come back when you finish the level or get a GAME OVER.

The title card shows the name of your level. Any letters and digits work, in any
language. The [reference](level-editor-reference.md#title-card) has the details.

Back in the editor, a line shows where you ran. It marks where you jumped, got hurt or
lost a life. To turn it off, choose **Show where you ran** in the menu.

**Level check** in the menu looks for problems, such as a start inside a wall or a goal
you can't reach. **Take me there** jumps to the spot.

## Save and get work back

Press `Ctrl+S` to save. Your level is one `.ogfproject` file. It shows up under
**Your projects** the next time you open the editor.

| What happened | What to do |
| --- | --- |
| OpenGGF closed before you saved | Open **Editor projects**. Under **Unsaved work found**, choose **Restore**. The editor makes a backup every two minutes |
| You saved something you didn't want | Press `F2` on the project and choose **Saved versions**. The last five are there |
| You threw a level away | Open **Trash** and put it back |
| You want to try something wild | Press `F2` on the project and choose **Duplicate** |

Getting old work back never replaces your saved file until you save. Scenes you make in
[Stageplay](stageplay.md) are backed up the same way, and Stageplay offers them when you
open it again.

If another program saves your project while you move it to **Trash**, OpenGGF
checks the version you agreed to remove. If it can't put a changed file back,
for example because a newer save already has that name, look for a project
starting with `Recovered-` in the same folder.

To leave, choose **Exit to title** in the menu. If you haven't saved, it asks first.

## Share your level

1. Open the menu (`F1`) and choose **Share level**. The editor checks your level first
   and shows anything you need to fix.
2. Type a title, a nickname and a few words about your level.
3. Choose a picture for the cover: the start of the level, or what you see now.
4. Choose whether **Others may edit it**.
5. Choose **Make the file**. Then try **Play it as a friend would**, and use **Show
   file** to find it.

Give the file to your friend any way you like. They need OpenGGF and their own copy of
the same game. They drop the file on the OpenGGF window and choose **Play now**, or **Add
to my mods** to keep it for later. To play it again, they open **Mods**, find your level
and choose **Play**. It keeps no save.

The file holds your level, sprites, music and sounds. It contains no code.
Your friend's **New Game** still starts the normal game. Only share recordings,
music and pictures you made or have permission to use.

Sonic CD levels can't be shared this way.
[Export them](level-editor-reference.md#sonic-cd-native-projects) instead.

## Bundle several levels

You can put several levels in one file and play them in a row.

1. Save each level as its own project. They must all be for the same game.
2. Open one of them. In the menu, choose **Projects and files**, then **Campaign
   levels**.
3. Add the levels, including the open one, and put them in order.
4. Save, then choose **Share bundle** in **Projects and files**.

Check that each level has a **Goal sign**. If a sign disappeared in a later level
of an older Sonic 1 or Sonic 2 bundle, open the project and share the bundle
again. The editor fixes a single plain sign in the new file and leaves the saved
levels alone. If the level has several goals, place the **Goal sign** yourself.

After the last level, the player is back where they started the bundle.

## Where next?

- [Draw your own sprites](sprite-studio.md)
- [Make films and cutscenes](stageplay.md) with Stageplay (`F4`)
- [Level editor reference](level-editor-reference.md) for sizes, limits, single tiles,
  colours, imports and exports
- [Make a mod](../../modding/index.md) when you want to write code
