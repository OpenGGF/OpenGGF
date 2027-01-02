# Controls Reference

Gameplay accepts keyboard input and standard GLFW gamepads. Keyboard bindings
can be changed in `config.yaml` (see [Configuration](configuration.md)) using
GLFW integer codes, human-readable key names such as `"SPACE"` and `"F9"`, or a
name carrying its own modifiers such as `"CTRL+SHIFT+O"` — see
[Configuration](configuration.md) for the chord syntax and which shortcuts act on
one.

## Gameplay

| Key | Action |
|-----|--------|
| Arrow Keys | Move left/right, look up, crouch/roll |
| Space | Player 1 action A / jump |
| I / K / J / L | Player 2 up / down / left / right (`input.player2.up/down/left/right`) |
| Right Shift | Player 2 action A / jump |
| Enter | Player 1 Start / pause / unpause (`input.player1.start`) |
| Backspace | Player 2 start |
| Q | Advance one frame (while paused) |

Live Player 1 Start and `input.pause` toggle one visible pause, including audio.
Recorded playback retains ROM-native Start behavior for accurate replays.

In **Settings → Controls**, choose **Player 1** or **Player 2** and scroll
down to bind B, C, X, Y and Z. They start unbound on the keyboard. A, B and C
all jump during platforming. The original games ignore X, Y and Z. Mods can
use all six buttons, and [Heroes mode](#heroes-mode) uses X and Z.

With **Drop Dash** selected on Sonic's [team card](configuration.md#how-do-i-enable-cross-game-features),
hold A (Space by default) after jumping. Keep it held through the spin sound
to roll forward on landing. Release A before landing to cancel. Holding B or
C alone still gives an ordinary jump.

On Android, open [Settings → Touch controls](../../../android/README.md#arrange-the-touch-controls)
to move and resize the buttons, try a fixed D-pad or pick a left-handed layout.
Use the button preview to arrange the six action buttons for mod scenes,
modded levels and Heroes mode. Regular levels keep the large Jump button.
The [input visualiser](configuration.md#how-do-i-show-which-buttons-im-holding)
shows player one's held buttons, including X, Y and Z.

In Sonic 2, outside Competition, these Player 2 bindings control the configured
sidekick/manual-input path. In Competition (2 PLAYER on the title) they control
Tails.

### Two players with one controller

Set **Settings → Controls → Player 1 controller** to `none` and the controller
becomes Player 2. Player 1 uses the keyboard, or the touch controls on Android.
The controller then stops working most menus, so use the keyboard or touch there.

With **Sonic 3 & Knuckles**' Tails as your partner, Player 2 can fly him: jump,
then press jump again in the air. Player 1 jumps up to Tails to hold on. Tails
goes back to following about 10 seconds after Player 2's last input.

## Continue screens

After Game Over, a remaining continue opens the game's countdown screen. Press
Player 1 Start (Enter by default, or the gamepad Start button) to use it;
S3K also accepts Player 2 Start. Jump/action buttons do not accept a continue.
In Sonic 1, Start becomes available after Sonic lands on the floor. Acceptance
plays the departure animation, spends one continue and restores three lives.
S1/S2 restart from the act start; S3K retains the checkpoint. Letting the
countdown expire returns to title without spending the continue. These menu
screens do not support held gameplay rewind.

## Gamepads

Controller input is enabled by default through GLFW's gamepad API. D-pad and
left stick feed movement. Both players use the same button layout.

| Position | Mega Drive action | Xbox label | PlayStation label |
|----------|-------------------|------------|-------------------|
| West | A | X | Square |
| South | B | A | Cross |
| East | C | B | Circle |
| Left trigger | X | LT | L2 |
| Right stick click | Y | R3 | R3 |
| Right trigger | Z | RT | R2 |

The startup disclaimer, master title, and S3K-style data select accept
controller input. On data select screens, east/C is Back; A, B, and Start
confirm.

The master title also takes the mouse: point at a tab or button to highlight it
and click to open it (the setup chips are status only and do not respond), click a side card (or roll the wheel) to change game, click the
centre card to start it, and right-click to go back. Page dots report the
selection and are not clickable controls. The game browser, quit prompt, tools and start choices answer clicks the same way.
Settings and Game Setup accept hover and click on their rows, tabs and prompt buttons.
In the Mod Manager, hover a mod or button to highlight it and click to toggle the mod or
open the button; the wheel moves through the list (or scrolls a details page), clicking a
details or notices page closes it, a second click confirms a pending change, and
right-click goes back.

Additional gamepad bindings are hardcoded (not configurable) on the primary
connected pad:

| Position/Button | Xbox label | PlayStation label | Action |
|------------------|------------|--------------------|--------|
| North face button | Y | Triangle | Toggle movement with **Debug tools** and **Engine free-fly** enabled |
| Left bumper | LB | L1 | Hold to rewind live gameplay (`rewind.liveKey`) |
| Right bumper | RB | R1 | Advance one frame while paused (`debug.keys.frameStep`) |
| Left trigger | LT | L2 | [Heroes mode](#heroes-mode): take control of the previous team member |
| Right trigger | RT | R2 | [Heroes mode](#heroes-mode): take control of the next team member |
| Back button | View | Share / Select | Open or close Game Setup on the shelf (`Tab`). In play, hold alone for one second to return to the shelf. In a special stage, tap to change how it looks. |
| Start | Start | Options | Pause / unpause (`input.pause`, same as Enter -- shows the top-right `PAUSE` plate and halts audio). Keyboard Player 1 Start uses this same pause. |

## Level select

On the **Sonic 1** title screen, press **Up, Down, Left, Right**. REV01
also accepts the Japanese code, **Up, Down, Down, Down, Left, Right**.
Release Down between taps. When you hear the ring, hold **A** and press
**Start**.

In **Sonic 2**, go to **Options → Sound Test**. Play **19, 65, 09, 17**
in order with **B** or **C**. The ring sounds when you play **17**.
Press **Start** on the Sound Test row to return to the title, then hold
**A** and press **Start** on **1 Player**. In Level Select, play
**04, 01, 02, 06** on the Sound Test row for all seven emeralds. The
emerald jingle confirms the code.

If you play **01, 01, 02, 04** for 15 continues first, Oil Ocean keeps
playing until reset, just as on the cartridge. You can still unlock
level select, but you won't hear the ring.

On the **Sonic 3 & Knuckles** level select, highlight an act and press
**C** to cycle through **00** (Sonic and Tails), **01** (Sonic), **02**
(Tails) and **03** (Knuckles). On a touchscreen you can also tap the
number below Angel Island. Press **Start** to play the selected act.
On **Sound Test**, **A** adds 10 in hexadecimal, **B** silences the
sound and **C** plays the selected number.

The **MICA and TALON** example for **Sonic 3 & Knuckles** includes the
full version of *Run Into the Sunshine*. Enable the mod, set MICA or TALON
as your default leader and open Level Select. With debug tools enabled,
press **F9** (the default Level select key) during a level. Press **Up** from the first row to reach
**Sound Test**. From **00**, tap **A** twice and **Right** five times to
reach **25**, then press **C**. The title screen plays a shorter version.

These are Mega Drive buttons. On the keyboard, A defaults to Space and
Start to Enter. Bind B or C to play sounds, or use a [gamepad](#gamepads).

[Knuckles in Sonic 2](#knuckles-in-sonic-2-title-and-sound-test-codes)
has its own title code.

## ROM item placement

In **Sonic 2** Level Select, play `01, 09, 09, 02, 01, 01, 02, 04` in
the Sound Test. For chip-backed Knuckles in Sonic 2, play
`01, 09, 09, 04, 01, 00, 01, 08`.
A ring confirms either code. Debug stays unlocked for the session.
Hold Genesis A through a level load to arm placement. In the act, B enters
and exits placement, A cycles items and C places one. Tap a direction to
nudge the cursor, or hold it to accelerate after a short delay. Hold A and
press C to cycle backward.

In **Sonic 1**, tap Genesis C twice at the title, then press Up, Down, Left,
Right. Hold A as the level loads to arm placement. The
[level select codes](#level-select) work without the C presses.

In **Sonic 3 & Knuckles**, tap Left three times, Right three times, then Up
three times while hanging from the Angel Island Act 1 vine. Repeat the code
on a Mushroom Hill pulley lift to unlock debug. Hold A through a subsequent
level load. Sonic 1 and Sonic 3 & Knuckles use the same placement buttons as
Sonic 2.

In **Sonic CD**, press Down, Down, Down, Left, Right, A at the title to open
the Sound Test. Enter FM 40, PCM 12, DA 11 and press Start. Once back in a stage, B enters or leaves placement, A advances the selection
and C places the current item. The cursor accelerates from the first held
direction frame. The debug controller also reads Start to cycle back when
Start unpauses a stage.

**Level debug mode** defaults to **ROM placement**. Choose **Engine free-fly**
to use the existing D or north face button shortcut with **Debug tools** enabled.

### Using touch controls on Android

- **Sonic 1** — Enter the debug code at the title. Hold **A** and tap
  **Start** with another finger. If Level Select opens, keep holding **A**,
  highlight an act and tap **Start** again.
- **Sonic 2** — Enter the debug code on the **Sound Test** row in
  [Level Select](#level-select). Highlight the act you want, then hold
  **A**. This starts the act.
- **Sonic 3 & Knuckles** — After unlocking debug, highlight **1 Player** or
  **Level Select** on the title screen and tap the tick.
  - In **Data Select**, highlight a save or **No Save**, then hold **A** to start.
  - In **Level Select**, highlight an act, hold **A** and tap **Start**
    with another finger.
- **Sonic CD** — Enter the Sound Test code above. You can start a stage
  without holding **A**.

You can let go of **A** when the title card appears. The **A** on the card
only shows that you’re still holding it.

In the level, tap **B** to enter or leave placement. Use the arrows to move,
**A** to change the object and **C** to place it.

## Rewind

Enable live rewind in **Settings → Gameplay** or the selected game’s **Game Setup**.
The global setting is `rewind.liveEnabled`; a per-game setup can override it.
Visual Trace Test Mode uses the same default key through `debug.traceRewind.key`.

| Key | Action |
|-----|--------|
| R | Hold to rewind live gameplay (`rewind.liveKey`) |
| R | Hold to rewind visual trace playback (`debug.traceRewind.key`) |
| Ctrl + R | Rewind at half speed |
| Shift + R | Rewind at double speed |

Either left or right modifier works; holding both restores normal rewind speed.

## Heroes mode

Turn on **Heroes mode** in **Settings → Gameplay** (`characters.heroesMode`).
With a sidekick team, you can then take control of another team member during a
level. The member you leave behind follows as a CPU sidekick.

| Player 1 button | Gamepad | Keyboard shortcut | Action |
|-----------------|---------|-------------------|--------|
| X | Left trigger (LT/L2) | A (`characters.heroesSwitchBackKey`) | Previous team member |
| Z | Right trigger (RT/R2) | S (`characters.heroesSwitchForwardKey`) | Next team member |

Each press switches once. Pressing both directions together cancels the
switch. The shortcuts work even if X and Z have no keyboard bindings.

Heroes mode needs sidekicks. Sonic 2 and Sonic 3&K have their own; Sonic 1 and
Sonic CD need **Borrow from** in Game Setup or a mod that adds characters. Settings
greys the switch out when the selected game has no sidekicks. Recordings store
X, Y and Z for the input visualiser. Heroes switching stays off while recording,
playing a movie or replaying a trace. It's also off during demos, in Competition
and Time Attack, and in special and bonus stages.

Most boss fights turn switching off until the boss is beaten. It stays off after that
if the act's results, a cutscene or another fight has started. Several fights in
Sonic 3 & Knuckles and every boss in Sonic CD leave it on.

A switch skips members that cannot take over right now, such as one that is hurt,
respawning or riding an object. If nobody can, the press waits about a third of a
second and then gives up with the game's error sound. The camera pans to the new
leader, or cuts when it is far away.

Rings, lives and score belong to the team. In every game the lives counter shows
whoever you control. Borrowed characters bring the icon from their own game, and
mod or Character Workshop characters use theirs. Sonic CD’s icon isn’t lent to
other games, so its Sonic shows the icon of the game you’re playing. If no icon is
available, you keep the one you started with.

In Sonic 2 the signpost, act results and Continue icons also follow the leader.
Sonic and Tails still appear together on the Continue screen. If Tails leads
the team into Sky Chase, Sonic flies the plane. Finish Death Egg as Tails
and you get his ending, even with all seven emeralds.

In Sonic 3 & Knuckles, collect all seven emeralds with Sonic on the team
to reach The Doomsday Zone. Everyone who can turn Super flies with you.
If your current leader can't transform, Sonic takes over. You can switch
between flyers once you can steer. Without Sonic, the character you started
with determines the ending.

If anyone stayed behind, the first of those teammates in team order
pilots the Tornado. Otherwise Super Tails lands in the empty cockpit and
turns back to normal. If Tails wasn't on the team, he flies in to meet you.

A shield always belongs to the member you control. Invincibility and speed shoes
stay with the member who received them. If you switch while an item is still
rising from its monitor, the member you control now gets it.
Air countdowns follow their bodies when you switch.

When the member you control turns Super, the whole team joins in. A follower
can't start the transformation. In Sonic 3 & Knuckles, Tails gets his Super
speed and colours with all seven Chaos Emeralds. Collect all seven Super
Emeralds and his four Flickies join him too. A character without a Super form,
like Sonic 2's Tails, gets invincibility and a gold shield.

The whole team spends one ring per second, even when you switch.
Everyone reverts together when the rings run out. If switching stops, as in a
bonus stage or when a recording starts, the members you are not controlling
leave their Super state and the one you control keeps its own form.

Changing the setting applies from the next game.

## Zone Navigation

These shortcuts require **Debug tools** (`debug.flags.debugView`) and let you
move through the game during development or exploration.

| Key | Action |
|-----|--------|
| Page Down | Cycle to the next zone (`debug.keys.nextZone`) |
| Page Up | Cycle to the next act within the current zone (`debug.keys.nextAct`) |
| F9 by default | Open the level select screen (`debug.keys.levelSelect`) |

Record is F9 by default (`debug.recording.recordKey`). During a level, hold
`Shift+F9` for a second. The level restarts and recording begins. Press Record
alone to stop. On the hub, press `Shift+F9` to open Playback. If Level select
uses the same key, stopping the recording takes priority. The ring-bounds
overlay uses `K`.


### Playback browser

Choose **Playback** under a game card to browse its engine recordings and ROM
trace replays. **Advanced > Playback browser** opens all games. Move Up from the
first list row to **Show**, and Up again to **Game**. Left/Right changes a filter;
Down returns to the list. Enter opens recording options or loads the selected
trace. The footer shows the equivalent controller buttons. Each row shows its
kind, game, and approximate length. **ERROR** and **SETUP** mark entries that
cannot launch. F1 shows the selected entry's details.

Point at a row to highlight it and click to open it. The mouse wheel scrolls the
list; over **Game** or **Show**, it changes that filter. The footer actions are
clickable, and right-click goes back one page. Recording options, their target-frame
keypad and the trace loading/error pages also accept the mouse. Use the wheel to
read long details or change error pages.

Recording options retain the target frame, pause-on-desync, fast-forward, build
warnings, and details. Bare BK2 files in recording folders or at the configured
playback movie path appear with **Needs setup**. They cannot launch without a
declared starting state. Invalid recordings and unreadable sources show details
without hiding healthy entries. Automatic trace test mode locks this browser to
traces; Back exits the mode.

This browser covers engine input recordings, BK2 movie information, and trace
segments/runs. Time Attack ghosts, exported videos, live rewind history, and
Stageplay remain in their existing tools. See the
[recording and playback architecture](../../architecture/designs/2026-10-28-unified-playback-library.md)
for their different contracts.

## Debug Overlays

These toggle visual debug information drawn over the game scene. They require
`debug.flags.debugView` to be `true` in config (it defaults to `false`).

| Key | Overlay |
|-----|---------|
| F1 | **Debug text** -- Player position, velocity, angle, and state information |
| F2 | **Shortcuts** -- On-screen reference for available key bindings |
| F3 | **Player panel** -- Detailed player state readout |
| F4 | **Sensor labels** -- Collision sensor ray positions and directions |
| F5 | **Object labels** -- Names and positions of active objects |
| F6 | **Camera bounds** -- Current camera boundary rectangle |
| F7 | **Player bounds** -- Player collision bounding box |
| F8 | **Object points** -- Object origin and debug points |
| K | **Ring bounds** -- Ring collision areas |
| F10 | **Plane switchers** -- Plane switcher trigger zones |
| F11 | **Touch response** -- Object touch/collision areas |
| Left Shift+F12 | **Art viewer** -- Loaded sprite art atlas |
| Backtick | **Collision view** -- Level collision overlay |
| = | **Tile priority** -- Priority visualization |
| O | **Object debug** -- Object diagnostic overlay |

`P` toggles the performance overlay even when debug tools are disabled. With
debug tools enabled on desktop, press left Ctrl+P to copy a performance
report to the clipboard. It starts with the graphics card OpenGGF is using and
the driver version reported by OpenGL, followed by the OpenGGF version and your
operating system, version and architecture. If OpenGGF can't identify the card,
the report says `Graphics: unknown` and still includes the statistics.

In a special stage the panel also names the display on the screen and the size in
pixels it's drawn at. `display` is the processor time it takes, and `gpu` the time
the graphics chip takes for one picture. To find that out, the panel waits for the
chip once a second, so one picture a second can be a little late.

F12 on its own saves a screenshot as `screenshot_yyyyMMdd_HHmmss.png` in the
working directory, with or without debug tools. PNG encoding and disk writing run in the background, with at most
two screenshots in flight. If both slots are busy, the new request is skipped
and logged. Successful writes and failures are logged; shutdown allows up to
five seconds for accepted writes to finish.

## Debug Mode

| Key | Action |
|-----|--------|
| D | Toggle **Engine free-fly** with **Debug tools** enabled |
| C | Reload at the furthest-right checkpoint in this act, initializing destination events without losing a life. |
| *(unbound)* | Flip `audio.fmCore` between `fast` and `accurate` live for A/B listening (`debug.keys.fmCoreToggle`; requires **Debug tools**, honours configured chords, does not overwrite `config.yaml`) |

For free movement set `debug.flags.levelDebugMode` to `"engine"` and enable
`debug.flags.debugView`. For [native item placement](#rom-item-placement)
keep the default `"rom"` and follow the instructions for your game.

## Experimental Level Editor

Open **Advanced → Editor projects** at the master title. To enter from ordinary
gameplay, set `debug.flags.editor: true` in `config.yaml` and press `Shift+Tab`. The
[level editor guide](../creating/level-editor.md) shows how to build a level. These keys
are fixed. In the editor, **All commands and shortcuts** in the menu (`F1`) lists them
too, for the keyboard or the controller you're using.

### Everywhere in the editor

| Key | Action |
|-----|--------|
| `F1` | Open the editor menu |
| `Tab` | Open the library |
| `Q` | Tools wheel |
| `1`–`0` | Pick a brush from the hotbar. With rings, `1`–`4` pick the shape |
| `O` | Next: terrain, objects, rings |
| `F2` / `F3` | Object properties / level settings |
| `F4` | Switch to [Stageplay](../creating/stageplay.md) and back |
| `F5` | Playtest from the level's start |
| `Shift+Tab` | Playtest from the cursor, and return |
| `Ctrl+Z` | Undo |
| `Ctrl+Y` or `Ctrl+Shift+Z` | Redo |
| `Ctrl+S` | Save the project |
| `Ctrl+Shift+E` | Export the level to a new folder |
| `Alt+Right` / `Alt+Left` | Next / previous step of the tour |
| `Esc` | Cancel what you're doing, clear the selection, or go back |

### Move and look around

| Input | Action |
|-------|--------|
| Arrows | Move the cursor one block, or 8 pixels for objects and rings |
| `Ctrl` + arrows, or middle drag | Pan |
| Mouse wheel, `Ctrl+=` / `Ctrl+-` | Zoom |
| `Ctrl+0` | Zoom back to 1× |
| `F` | Hide or show the bars |
| `W` | Whole level |
| `C` / `P` | Show collision / switch the collision path |
| `L` | Switch between foreground and background |
| `X` | Wheel to lock, and to hide objects, rings or level marks |
| `Ctrl+Shift+L` | Show and unlock everything |

On the whole level page, arrows and `Enter` or a click choose where to go, `Home` and
`End` go to the start and the goal, `M` turns the small map on or off, and `Esc` or `W`
closes the page.

### Terrain

| Input | Action |
|-------|--------|
| `Space`, left click or drag | Place the brush |
| `E` or right click | Pick the block at the cursor |
| `I` or middle click | Pick whatever is there, also an object or ring |
| `Del` | Erase, or delete the selected region |
| `D` | [Paint the ground](../creating/sprite-studio.md#paint-the-ground) here |
| `G` | Take the ground brush, or put it away |
| `Shift` + left drag, or `F6` at two corners | Select a region |
| `Ctrl+C` / `Ctrl+X` / `Ctrl+V` | Copy / cut / paste with a preview |
| `K` / `U` | Save the selection as a stamp / choose a stamp to place |
| `Enter` / `Esc` | Go into the block and its chunk / go back |

| With the ground brush | Action |
|-------|--------|
| Left drag, or `Space` + arrows | Draw |
| Right drag, or `Del` + arrows | Erase |
| `[` / `]` | Smaller / larger brush |
| `N` | Slopes or ledges |
| `Esc` | Take back the stroke, or put the brush away |

| Inside a block or chunk | Action |
|-------|--------|
| `H` / `J` | Flip sideways / upside down |
| `V` | Next collision mode (block) |
| `[` / `]` | Previous / next collision shape (block) |
| `G` | Next palette line (chunk) |
| `T` | Priority (chunk) |

### Objects and rings

| Input | Action |
|-------|--------|
| `Space` or left click | Place the brush, or select what is there |
| Left drag | Move it. Hold `Ctrl` to leave the 8-pixel grid |
| `Alt` + drag, or `Ctrl+D` | Copy it |
| `Shift` + click, or `A` | Add to the selection, or take out of it |
| `B` | Select with a box |
| `Ctrl+A` | Select all objects and rings |
| `G` | Pick up and move with the arrows. `Ctrl` + arrows moves one pixel |
| `M` | Move the selected object to the cursor |
| `H` / `J` | Flip sideways / upside down |
| `=` / `-` | Next / previous subtype. While drawing a ring arc: bend it |
| `R` | Switch respawn tracking |
| `Enter` or double-click | Edit your sprite, or change how a stock object looks |
| `Ctrl+L` | Lock or unlock |
| `Del` | Delete |
| `N` | Next ring shape: single, line, arc, circle |
| `[` / `]` | Rings closer together / further apart |

Copy, cut, paste and stamps work as they do for terrain.

### Library

| Key | Action |
|-----|--------|
| `1` / `2` / `3` | Blocks / objects / stamps |
| `[` / `]` | Previous / next page of the library |
| Arrows, `Page Up` / `Page Down` | Move through the pictures |
| `Enter` or click | Use it |
| `F` | Find by name |
| `S` | Add to or take out of the favourites |
| `E` | Edit your own sprite, or paint a block |
| `X` | Objects: also show internal ones. Your stamps: rename |
| `Del` | Delete your own stamp |

### Controller

Names are for Xbox and PlayStation. The bottom of the screen shows the buttons of your
own controller.

| Controller | Action |
|------------|--------|
| Left stick / right stick / D-pad | Move the cursor / move it fast / one step |
| A / Cross | Place. Hold to paint or drag |
| X / Square | Pick what is under the cursor |
| Y / Triangle | Library |
| B / Circle | Clear the selection, or go back |
| LB / RB | Previous / next brush, or ring shape. While you draw rings: closer together / further apart |
| RT | Terrain: go into the block or chunk. Objects and rings: add to the selection |
| LT | Pick whatever is there. Inside a block: go back |
| Hold View | Tools wheel. Steer and let go |
| Menu | Editor menu |
| L3 / R3 | Switch layer / show collision |
| Hold LB+RB | Left stick pans, D-pad up and down zooms, A hides the bars, X takes the ground brush, Y shows the whole level |

| With the ground brush | Action |
|------------|--------|
| A / Cross, X / Square | Draw, erase |
| LB / RB | Smaller / larger brush |
| RT | Slopes or ledges |
| B / Circle | Take back the stroke, or put the brush away |

In the library, RT and LT switch between blocks, objects and stamps, LB and RB change the
page, X edits or renames, View marks a favourite and Menu finds by name. In object
properties and level settings, up and down choose a row, and left and right change it. In
the level palette, LB and RB choose a colour.

The [Sprite Studio](../creating/sprite-studio.md#draw) and
[Stageplay](../creating/stageplay-reference.md#in-engine-editor-commands-and-keys) have
keys of their own.

## Super Sonic / Emerald Debug

These shortcuts require **Debug tools** and honour their configured modifiers.

| Key | Action |
|-----|--------|
| E | Instantly award all Chaos Emeralds, or all seven Time Stones in Sonic CD |
| U | Toggle the current character’s super transformation (requires the appropriate emeralds) |
| Shift+E | Award all Super Emeralds |
| Shift+U | Toggle the highest unlocked S3K form: Hyper Sonic, Super Tails or Hyper Knuckles |

## Special Stage Debug

These shortcuts require **Debug tools**. Tab enters or exits a Special Stage;
the remaining keys apply during a stage. Unsupported tools are
unavailable for the active game's stage provider and do not silently call a
stage no-op or consume a stage rewind boundary. The global debug-overlay
bindings remain active during the stage; F1/F3/F4 and left Shift+F12 can toggle
their general overlays, so those states may be visible after leaving the stage.
Sonic 2 exposes the sprite, plane, alignment, and lag diagnostics. Sonic 1
exposes only direct movement through the normal debug-mode key. Sonic 3&K
exposes stage/layout navigation; its sprite, plane, alignment, and lag tools
are unavailable.

| Key | Action |
|-----|--------|
| Tab | Enter / exit Special Stage mode |
| End | Complete the current Special Stage (award emerald) |
| Delete | Fail the current Special Stage |
| X | Advance to the next S3K special-stage layout |
| Z | Switch between S3 and S&K special-stage layout sets (S3K) |
| Left Shift+F12 by default | Toggle the Special Stage sprite viewer (S2 only, `debug.keys.specialStageSpriteDebug`; Shift is needed only while the key is F12) |
| F3 by default | Cycle Special Stage plane visibility debug modes (S2 only, `debug.keys.specialStagePlaneDebug`) |
| F4 | Toggle the Special Stage alignment test (S2 only) |
| F1 | Toggle the Special Stage lag-compensation display (S2 only) |

## Host menu and editor navigation

Host menus repeat held directions after a short delay; confirm and Back remain single
presses. Prompt names follow the last device: Xbox A/B/Y, PlayStation
Cross/Circle/Triangle, or South/East/North for unknown controllers.

On the master-title game card, Confirm starts the selected game or resumes its
paused session. Left/Right changes game; Down enters its actions and Up enters
the engine tabs. Settings and text editors expose full manually scrollable Details with F1 or
the north controller button. Numeric values use a numeric keypad; Up from a path
field opens the file browser. Mods requires explicit Apply to save drafts.

### Returning to the master title

Hold **Escape** or hold **View** (Back, Share or Select) on any controller
for one second to return to the games shelf. The bar at the top fills as
you hold. View still takes a full second during fast-forward. Pressing
another button, pulling a trigger or moving either stick past halfway on
that pad cancels the hold until you release View. Once on the shelf,
release View and press it again to open
**Game Setup**.

A tap of Escape shows the hint. A tap of View does nothing in levels. In a
special stage it changes how the stage looks, like `H`.
Mods still receive the button and may use it themselves. On the shelf,
Escape goes back to the game card, then opens **Quit OpenGGF?**.

### Paused games

Sonic 1, Sonic 2 and Sonic 3 & Knuckles games are paused rather than closed: the game
freezes and smoothly shrinks into a **Paused** card, showing the moment you left,
first on the game shelf.
**Resume** (or Enter on the card) zooms the picture back to full size, then carries
on from exactly that moment, music included;
**End game** closes it. Starting another game, watching a recording, changing mods or
opening an extra, trace replays, editor projects or content import asks before ending
the paused game, and **Keep it paused** is the default.

Settings and Game Setup stay open while a game is paused, and the paused card has its
own **Game Setup** button. When you resume, the game takes your changes to **rewind**,
**debug tools**, **controls** (key bindings and controller), **wide camera movement**,
the window's **automatic size** and **capture** settings, and, if you paused in a level,
the **aspect ratio**. Everything else (characters, Borrow from, ROMs, sound, region,
frame rate) is part of how the game was started and applies the next time you start
it. Each row's description says which applies: *Your paused game takes this when it
resumes* or *Applies when you next start a game*. Rewind switched on mid-game records
from the moment you resume, so you can rewind back to there but not further.
Settings show an amber **RESTART** badge only beside values changed from what
OpenGGF is running with. Saved changes keep their badge until you restart OpenGGF
or restore the running value. Game Setup changes take effect on resume or the next
game, as described in each row.

Recordings, trace replays,
editor playtests, mod scenes and standalone mod games still close when you hold Escape or View.

Mod scenes and standalone mod games often use a tap of Escape themselves (for
example, to open their own pause menu). While one is running, a tap reaches the mod
and shows no toast; the toast appears once Escape has been held for a quarter of a
second, and the full one-second hold still returns to the master title.

## Knuckles in Sonic 2 title and sound-test codes

With Knuckles selected as the Sonic 2 main character and the supported lock-on
ROM dump available, enter **Up, Up, Up, Down, Down, Down, Left, Right, Left,
Right** on the KiS2 title, then hold controller **A** and press **Start** to
open level select. These are controller actions, using your configured bindings.

On the sound-test row, A increments the sound number; B or C plays it. Play
**1, 6, 7, 7, 7, 2, 1, 6** to enable all seven emeralds for the selected gameplay
start. Super Knuckles still requires at least 50 rings and a fresh jump-button
press while airborne. A second jump button can be pressed while the first is held.
The placement code is listed under [ROM item placement](#rom-item-placement).
