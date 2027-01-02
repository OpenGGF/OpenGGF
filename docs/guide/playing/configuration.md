# Configuration

The native build reads `config.yaml` beside the executable or beside
`OpenGGF.app` on macOS. The universal JAR looks in the folder you run
it from. OpenGGF creates this file on first launch. If that folder
has a legacy `config.json` and no YAML file, OpenGGF migrates the JSON
first.

Only your overrides go into `config.yaml`. Missing keys use built-in
defaults. Each run refreshes `config.yaml.example`, so copy a setting
into `config.yaml` before editing it. See the
[Configuration Reference](../../../CONFIGURATION.md) for every key.

Most answers name a menu first and then the equivalent `config.yaml` keys. Menu
choices you save are written to `config.yaml`.

If another program locks your settings at startup, the game keeps the
original file and runs with temporary settings. Discord Rich Presence
stays off during that session. Close the game, check that the file is
accessible, then restart before saving any changes.

- [How do I change the interface language?](#how-do-i-change-the-interface-language)
- [How do I show Miles instead of Tails?](#how-do-i-show-miles-instead-of-tails)
- [How do I change the window size?](#how-do-i-change-the-window-size)
- [How do I change fullscreen mode?](#how-do-i-change-fullscreen-mode)
- [How do I turn off the screensaver?](#how-do-i-turn-off-the-screensaver)
- [How do I skip the title screen?](#how-do-i-skip-the-title-screen)
- [How do I start on a specific zone?](#how-do-i-start-on-a-specific-zone)
- [How do I play as Tails?](#how-do-i-play-as-tails)
- [How do I enable cross-game features?](#how-do-i-enable-cross-game-features)
- [How do I change controls?](#how-do-i-change-controls)
- [How do I show which buttons I’m holding?](#how-do-i-show-which-buttons-im-holding)
- [How do I enable the editor overlay?](#how-do-i-enable-the-editor-overlay)
- [How do I enable live rewind?](#how-do-i-enable-live-rewind)
- [How do I mute audio?](#how-do-i-mute-audio)
- [How do I make colors less bright?](#how-do-i-make-colors-less-bright)
- [How do I switch special stage displays?](#how-do-i-switch-special-stage-displays)
- [How do I make Sonic 2's special stage smoother?](#how-do-i-make-sonic-2s-special-stage-smoother)
- [How do I make Blue Spheres smoother?](#how-do-i-make-blue-spheres-smoother)
- [How do I make Sonic CD’s UFO stages smoother?](#how-do-i-make-sonic-cds-ufo-stages-smoother)
- [How do I use a wider display aspect?](#how-do-i-use-a-wider-display-aspect)
- [How do I switch between NTSC and PAL?](#how-do-i-switch-between-ntsc-and-pal)
- [How do I use different ROM filenames?](#how-do-i-use-different-rom-filenames)
- [How do I skip S3K intro cutscenes?](#how-do-i-skip-s3k-intro-cutscenes)

---

## How do I change the interface language?

Open **Settings > Display > Language / Idioma**, choose a language by its own name,
then save your changes. **Automatic** follows your system language. Cancelling the
picker or Settings leaves the active language unchanged; a failed save can be retried.

The startup legal notice also shows a **Language / Idioma** shortcut, so a language
can be chosen before any ROM loads. Confirming there saves immediately. The preference
is `ui.language` in `config.yaml`; `auto`, `pt-BR` and `zh-Hant` are examples.
Original game text remains ROM-owned. A partial translation uses English for missing
or outdated messages.

## How do I show Miles instead of Tails?

Turn on **Settings > Display > Picture > Japanese graphics**, save your
changes and start Sonic 2 or Sonic 3 & Knuckles. The games use the Japanese
artwork from your ROM, including the Miles name on the lives counter and
results screens. They also hide the trademark symbols the Japanese versions
omit. You can keep any menu language and your usual PAL or NTSC timing.

The setting is off by default. In `config.yaml`, set `display.japaneseGraphics`
to `true` to enable it. A suspended game keeps its original graphics.

## How do I change the window size?

You can resize or maximise the window normally. **Settings → Display → Scaling**
chooses integer scaling or a proportional fit. For a fixed startup size, set
`display.windowAutosize` to `false`, then set `debug.window.width` and
`debug.window.height` to the window dimensions you want in OS pixels.
For pixel-perfect 2x scaling of the native 320x224 resolution:

```yaml
display:
  windowAutosize: false
debug:
  window:
    width: 640
    height: 448
```

For 3x:

```yaml
display:
  windowAutosize: false
debug:
  window:
    width: 960
    height: 672
```

Logical pixel dimensions are derived from `display.aspect` and are not writable
configuration keys. All current aspect presets are 224 pixels high.

## How do I change fullscreen mode?

In **Settings > Display**, choose **Window mode**.
When saving a changed **Window mode**, choose **Keep changes** within 15 seconds
to save the settings. **Revert display**, Back or timeout restores the old mode
and leaves your changes available to edit. Unconfirmed modes are not saved.

## How do I turn off the screensaver?

Turn off **Settings → Display → Picture → Hub screensaver** and save.
The small logo in the corner still animates.

By default, the O and F fly through space after a minute without input
on the games shelf. Move the mouse, tap the screen or press a key or
controller button to return. The first input only wakes the shelf, so
you can press Start without launching a game. You get a fresh minute when
you return from a game or another menu.

## How do I skip the title screen?

To skip the master title screen (game picker) and boot directly into a game:

```yaml
startup:
  masterTitleScreen: false
roms:
  default: "s2"
```

To also skip the game's own title screen and go straight to gameplay:

```yaml
startup:
  masterTitleScreen: false
  titleScreen: false
roms:
  default: "s2"
```

## How do I start on a specific zone?

For a direct launch, skip both title screens and choose a game that offers
level select. This example uses Sonic 2.

```yaml
startup:
  masterTitleScreen: false
  titleScreen: false
roms:
  default: "s2"
debug:
  startup:
    levelSelectOnStartup: true
```

After initial setup, a normal launch opens level select. A mod's card opens that mod instead.

## How do I play as Tails?

For Sonic 2, open **Game Setup → Team**. Choose Tails on the first card,
then select the second card and choose **Advanced → Remove** to play solo.
For Sonic 3&K, select Tails on Data Select. Available characters depend on the
game, donor and any installed character patches.

For a direct Sonic 2 launch that bypasses the hub, set the main character:

```yaml
characters:
  main: "tails"
  sidekick: ""
```

To keep Sonic as the main character and add a CPU Tails follower instead, use
`main: "sonic"` and `sidekick: "tails"`. A comma-separated value such as
`"tails,knuckles"` adds several CPU sidekicks in follow order. In the engine,
**Settings > Advanced > Direct-launch sidekicks** edits that line as a list:
change each sidekick's character, add, move or remove sidekicks, then save Settings.
Hub launches use their per-game setup; these global character keys configure
direct launches.

On the cartridge games' Data Select screen, press **Up** or **Down** on **No Save**
or an empty slot to change teams. A [custom team](#how-do-i-enable-cross-game-features)
takes its players directly from Game Setup instead. Built-in teams come first, followed by your
extra teams and then characters from enabled mods. For example, enabling MICA
and TALON adds the pair, MICA alone and TALON alone. A team already in your
list keeps its place. Existing saves keep their own teams.

The setting `characters.dataSelectExtraCombos` lists extra teams as
`main,sidekick;main,sidekick` (for example `"sonic,knuckles;knuckles,tails"`).
**Settings > Advanced > Extra character teams** edits them without typing: add a
team, choose its player and sidekicks, and reorder or remove teams. Both team
editors warn above 32 sidekicks. Launching a team requires enough space for its
character art, which depends on the characters and the level. The main
character and the first sidekick use their own art space. Later followers share
one copy of a character's art (its body, Tails' tails and, in Sonic 3 &
Knuckles, the insta-shield and Super Sonic) when that takes less space than
giving each of them their own; the games' spindash dust is never shared. So
many followers of the same characters take little more space than one, while a
team of many different characters still needs space for each. With
[Heroes mode](controls.md#heroes-mode) on, any member can become the leader, so
no follower shares art, and in Sonic 3 & Knuckles every member needs two shield
banks: such a team fits at most 56 members. A team that does not fit is refused
at launch; the
error says how many of its first sidekicks fit and, for a team from Settings,
Game Setup, a save slot or the extra teams, offers to reduce it to that many.

Player 2 bindings control Tails in Sonic 2's Competition mode (2 PLAYER on the
title) and the configured sidekick/manual-input paths elsewhere. **Level debug
mode** selects [ROM placement](controls.md#rom-item-placement) by default.
Choose **Engine free-fly** to use the `D` shortcut with Debug tools enabled.

## How do I switch between team members (Heroes mode)?

Turn on **Settings → Gameplay → Heroes mode**, or set:

```yaml
characters:
  heroesMode: true
  heroesSwitchBackKey: A      # previous team member; gamepad LT also works
  heroesSwitchForwardKey: S   # next team member; gamepad RT also works
```

During a level, the switch keys hand control to another member of your team, and
the one you leave follows as a CPU sidekick. Change the shortcuts in **Settings →
Controls → Shortcuts**. Player 1 can also press X for the previous member or Z
for the next, including on the touch pad. Heroes mode needs a sidekick team: Sonic 2 and Sonic 3&K
have one by default. In Sonic 1 or Sonic CD, add a second player under
**Game Setup → Team** or use a mod that adds characters. Settings shows the row as unavailable when the selected game
has no sidekicks. Switching is off during trace replay and recording, in
Competition and Time Attack, and in special and bonus stages. The setting takes
effect when you next start a game.

## How do I enable cross-game features?

Select the game whose levels you want to play and open **Game Setup**.
**Borrow from** picks a whole-game preset. **Team** lets you choose a different
game for each player. Each game you use needs its own media.

To play Sonic 1 with Sonic 2 Tails and Sonic 3&K Knuckles, open **Team**,
choose **Tails** on the first card and set **Borrow from** to **Sonic 2**.
Select **+**, choose **Knuckles**, then choose **Done** and **Save changes**.
The first card leads. The others follow in order. Use **Advanced** to move
a player earlier or later, or remove them. Back from the team page cancels
your edits.

On Sonic's card, use **Special move** to choose what happens after a jump.
Choose **Done**, then **Save changes**. Two Sonics can have different moves.
In Heroes mode, the choice follows the character when you switch leaders.

- **Default** keeps the jump ability from **Advanced**.
- **Insta-Shield** uses Sonic 3&K. Release Jump and press it again in the air.
- **Drop Dash** charges when you hold action **A** after takeoff. Listen for
  the spin, then keep holding A until you land. Release early to cancel.
  You can jump with B or C and switch to A in midair.
- **Homing Attack** looks for a nearby target. Release Jump and press it again
  to strike. With no target in reach, Sonic dashes forward.

You can also mix features from different games.

- **Advanced** changes the selected player's sprites, moves or sounds. For
  example, keep Tails' Sonic 2 sprites and choose Sonic 3&K moves for flight.
  The charge and Insta-Shield choices follow Moves until you change them.
- In **Gameplay**, **Keep extra speed** defaults to **Automatic**. If Sonic
  borrows Sonic CD's Peel-Out, holding forward keeps his extra speed on the
  ground. Air movement and other players follow the game you're playing.
  Choose **Sonic 3&K** to keep extra speed in the air too, or **Sonic 1**
  to cap it on the ground and in the air. **Sonic 2** and **Sonic CD** keep
  it on the ground only. Your choice applies to the whole team. Steering
  after jumping from a roll is a separate setting.
  Select the Sonic 3&K save screen here independently of the characters.
  New games and No Save use your configured team. Existing slots keep their
  roster and use your shared movement rules. If your choices cannot supply a
  saved character in that position, the configured team plays this run and
  the slot keeps its roster.
- To try four versions of Sonic, add four Sonic cards and pick a different
  game on each. Turn on **Settings → Gameplay → Heroes mode** to take turns
  controlling them. Each keeps its own abilities.

For a direct launch, this preset gives Sonic 1 Sonic 2's sprites and spin dash.

```yaml
crossGame:
  enabled: true
  source: "s2"
```

For the mixed Tails and Knuckles team above, use the following direct-launch
settings. Each source goes with the character in the same position.

```yaml
roms:
  default: "s1"
characters:
  main: "tails"
  sidekick: "knuckles"
crossGame:
  enabled: true
  source: "custom"
  donations: "s2,s3k"
```

See the [configuration reference](../../../CONFIGURATION.md#cross-game-donation)
for individual overrides and hub profiles.

Use `source: "scd"` to borrow CD Sonic's
sprites, timed spin dash, super peel-out and charge sounds in Sonic 1, 2 or 3&K.
Sonic CD uses the disc configured under `roms.soniccd` (CHD or CUE).
The disc determines which [release](game-status.md#disc-setup) you play.
**Japanese graphics** has no effect on that choice.
Gameplay capture accepts `--donor scd` and can take a disc path via `--donor-media`.
In Sonic CD, whole-game cartridge presets retain the super peel-out.
With a custom team, choose Sonic CD charge moves to keep it.
Hold Up, press Jump and keep holding Up through the charge, then release Up.
In Mushroom Hill, release a full CD spin dash to free the sticky vine. With
a donor that has no spin dash, press Jump while holding Left or Right to escape.
With a donor that has no spin dash, roll along the ground into the base of a
segmented column to lower it in IceCap Act 1. In Act 2, a moving ground roll
also breaks a snow pile after a short run-up.
In Lava Reef Act 1, charge CD's spin dash while standing on a dash lift to
move it. With a donor that has no spin dash, stand on the lift and hold Down
with Left to lower it or with Right to raise it. If Toxomister gas attaches
to you, alternate Left and Right to shake it off. A full CD spin-dash release
also scatters the gas.

In the Sonic CD campaign, all seven Time Stones unlock Super Sonic with the S2
or S3K donor and Super Knuckles with the S3K donor. The donor's ring requirement
and activation input still apply. Hyper and Super Tails are disabled in CD.
With CD as the donor, cartridge games retain their own collectible progression
and CD Sonic has no powered form.

With the S3K donor, Sonic 1, Sonic 2 and Sonic CD can use the borrowed Data Select
screen. Each host owns its save and progression rules. CD shows one campaign
slot and a No Save option. Continue resumes at Act 1 Present of the stored zone
with its Time Stones and good-future flags. The selected card shows a generated
view of that stage without the title card or HUD. The row above the character
uses the Time Stone artwork, colours and order from CD's special stage results.
Each stone keeps its place as you collect the others. Deleting the CD campaign
checkpoint preserves Time Attack records and unlocks. Choose CD's character
team in Game Setup.

Cartridge save cards use host zone metadata and emerald colors. If a cartridge
slot names a character the current donor cannot supply, the launch uses an
available team while subsequent saves preserve the slot's original team.

## How do I change controls?

Key bindings accept GLFW key codes (integers), human-readable names, or a name
qualified by modifiers. The following formats all work:

- `81`
- `"81"`
- `"Q"`
- `"SPACE"`
- `"LEFT_SHIFT"`
- `"GLFW_KEY_F9"`
- `"SHIFT+O"`
- `"CTRL+SHIFT+O"`

<details>
<summary>Modifier names and which shortcuts honour chords</summary>

The modifier names are `CTRL`/`CONTROL`, `SHIFT`, `ALT`/`OPTION`, and
`META`/`SUPER`/`CMD`/`COMMAND`/`WIN`, all case-insensitive. For the chord-aware
shortcuts listed below, matching is exact: a binding fires only with the modifiers
it names. Because `+` is the separator, bind the plus key as
`"EQUAL"` or `"KP_ADD"`.

Live viewport recording (`capture.toggleKey`, default `"SHIFT+O"`) and the four
form/emerald debug shortcuts (`superSonic`, `giveEmeralds`, `hyperForm`,
`giveSuperEmeralds` under `debug.keys`) honour chords. Other configured bindings
currently read the bare key: their modifiers are dropped, and some also require
that no modifier is held. The full per-binding
table is in [CONFIGURATION.md](../../../CONFIGURATION.md).

</details>

Invalid names log a warning and fall back to the default binding for that action.
Leaving a binding empty (`""`) is different: it switches that shortcut off, and no
default is substituted.

<details>
<summary>Numeric GLFW key codes</summary>

For raw numeric values, find the code for your preferred key in the
[GLFW key reference](https://www.glfw.org/docs/latest/group__keys.html).
Common key codes:

| Key | Code | Key | Code |
|-----|------|-----|------|
| Arrow Up | 265 | Space | 32 |
| Arrow Down | 264 | Enter | 257 |
| Arrow Left | 263 | Tab | 258 |
| Arrow Right | 262 | Escape | 256 |
| A | 65 | Z | 90 |
| S | 83 | X | 88 |

</details>

Example: rebind Player 1 action A (jump) to the A key:

```yaml
input:
  player1:
    a: "A"
```

Each player has six action buttons. Only A has a default key. Bind the others
in **Settings → Controls → Player 1** or **Player 2**, or set `b`, `c`, `x`,
`y` and `z` under `input.player1` or `input.player2` in the same way as `a`.
A, B and C all jump during platforming. The original games ignore X, Y and Z.
On a gamepad use the west, south and east face buttons for A, B and C. Use
the left trigger, right stick click and right trigger for X, Y and Z.

Controller input is controlled by `input.controller.enabled`,
`input.controller.deadzone`, `input.controller.player1`, and
`input.controller.player2`. Player assignments currently accept `"auto"` or
`"none"`.

See [Controls](controls.md) for the full list of bindable actions and
`CONFIGURATION.md` for current YAML key names.

## How do I show which buttons I’m holding?

Turn on **Settings > Display > HUD > Input visualiser** and save. A small
controller at the bottom of the screen lights up the directions, A, B, C,
X, Y, Z and Start while you hold them. It shows the Mega Drive buttons your keys,
controller or touch controls map to. During a replay it shows the recorded
buttons. In a two-player game it always shows player one.

The setting is off by default. In `config.yaml`, set `display.inputVisualiser`
to `true` to turn it on.

## How do I enable the editor overlay?

```yaml
debug:
  flags:
    editor: true
```

With that enabled, press `Shift+Tab` during gameplay to enter the experimental
level editor. Project creation/open/import is also available from **Advanced →
Editor projects** at the master title. In a project, `Shift+Tab` switches between
the authored document and its isolated playtest; `F5` restarts that project from
its authored start. See the [level editor guide](../creating/level-editor.md).

## How do I enable live rewind?

Choose **Rewind** in Settings → Gameplay, or override it for one game in
**Game Setup**. The equivalent global setting is:

```yaml
rewind:
  liveEnabled: true
  budgetScope: act
  budgetSeconds: "10"
  refillOnLifeLoss: true
  bonusStages: true
  specialStages: true
  liveKey: R
```

With that enabled, hold the configured live rewind key during normal level play to rewind the live
gameplay buffer. The on-screen live rewind HUD is hidden during ordinary play and
shows remaining seconds and a draining bar while rewinding. At zero, rewind stops immediately; the plate turns red and its empty bar's outline pulses red for one second, and pressing again shows it again. When a checkpoint, act, zone or life lost refills time you had spent, the plate appears briefly and its bar and seconds fill back to the maximum. With an **Unlimited** budget the plate shows a full bar with an infinity mark instead of seconds, and its border pulses gently while you hold the key.

Choose **Off**, **Per checkpoint**, **Per act** (default), **Per zone** or **Never** to set when the consumable allowance refills. **Off** disables rewind. **Never** (`budgetScope: never`) keeps rewind on but gives you one allowance for the whole game: it starts full when you start a new game or load a save, and no checkpoint, act, zone or lost life refills it. **Refill on life loss** has no effect under **Never**, and Settings shows it dimmed with that reason. **Rewind budget** defaults to **10 seconds**, with **Unlimited** available instead of zero. Starting a new game always starts a fresh allowance. Forward play does not refund time, and replaying the same refill boundary does not refill again. **Refill on life loss** defaults to On and refills after respawn completes.

**Bonus-stage rewind** and **Special-stage rewind** both default to On. Each supported stage visit gets a fresh allowance using the same maximum, also under **Never**; your main-stage balance is preserved until you return, and a stage visit never refills it. These options and the budget controls are inactive while Rewind is Off. Unlimited still uses the retained gameplay history; it does not remove storage limits. Rewind history resets at committed level and act transition boundaries.

Live rewind currently requires native level geometry. Standalone creator levels using custom geometry run normally without live rewind.

Live rewind also reverses audio presentation from the recent mixed PCM history
and freezes graphical fade progression to the restored rewind snapshots. The
game resumes normal forward audio/fade presentation when the key is released.

Held rewind defaults to one rewind step per visual frame and stops immediately when
released.

<details>
<summary>Experimental tape-coast rewind speed</summary>

Experimental tape-coast rewind is available only when
`rewind.tapeCoastEnabled` is set to `true`. With coast enabled, the rewind
speed starts at `rewind.tapeCoastMinSteps` on press (values below 1.0 give
a slow-motion start), accelerates while held using
`rewind.tapeCoastAcceleration` up to `rewind.tapeCoastMaxSteps`,
and decays after release using `rewind.tapeCoastDeceleration`. Reverse audio
is resampled in lockstep with the current rewind speed, so fast rewind pitches up
and slow-motion rewind plays back lower and stretched in time.

</details>

## How do I play Sonic CD with another disc’s music?

Add both releases in [disc setup](game-status.md#disc-setup). Set the game
in **Settings → Files → Sonic CD disc** and the music in **Settings → Sound →
Sonic CD soundtrack**. Save, then start Sonic CD. For example, choose the
USA game disc and **Japan** for the music. The equivalent music setting is

```yaml
audio:
  sonicCdSoundtrack: JAPAN
```

**Game disc** (`GAME`) is the default. If the music disc is unavailable,
the game uses its own music. The opening and ending movies always keep
their original sound.

## How do I mute audio?

```yaml
audio:
  enabled: false
```

## How do I make colors less bright?

In **Settings → Display**, choose **Colour expansion → Limited** to cap palette RGB
channels at 238. **Full** is the default and preserves the current output up to 255.
Apply saves the choice and refreshes resident normal and underwater palettes and the
backdrop colour without changing native palette bytes or gameplay. Headless gameplay
captures render with the same saved setting. You can also set it in `config.yaml`:

```yaml
display:
  colorExpansion: "LIMITED"
```

<details>
<summary>How Limited expansion interacts with colour profiles</summary>

Expansion is separate from **Colour profile**. Limited applies a rounded 238/255
output gain after palette fades and the selected profile, including arbitrary
creator palette colours. With Raw RGB, the eight ROM channel levels become
0, 34, 68, 102, 136, 170, 204 and 238, matching GPGX normal digital output.
It does not emulate shadow/highlight or a 16–235 video range. Shader effects and
UI colours drawn outside the palette pipeline retain their own colour contracts.

</details>

The default colour profile is Raw RGB. You can independently select a darker
analogue-style presentation or a softer NTSC-style presentation:

```yaml
display:
  colorProfile: "MD_ANALOG"
```

Accepted values are `"RAW_RGB"`, `"MD_ANALOG"`, and `"NTSC_SOFT"`. During play, press
`V` to cycle profiles; the selected profile is saved to `config.yaml` and a short
confirmation appears in the bottom-left corner. The key can be rebound with
`display.colorProfileToggleKey`.

## How do I switch special stage displays?

Open **Settings → Display → Picture** and choose a display for
[Sonic 2’s half-pipe](#how-do-i-make-sonic-2s-special-stage-smoother),
[Blue Spheres](#how-do-i-make-blue-spheres-smoother) or
[Sonic CD’s UFO stages](#how-do-i-make-sonic-cds-ufo-stages-smoother).
Each starts on **Original**. OpenGGF remembers your choices separately.

To compare the same scene, pause a stage and switch displays. You can
also use the keyboard or controller while you play.

| Device | How to switch |
|--------|---------------|
| Keyboard | Press `H`. You can change this key under **Controls**. |
| Controller | Tap **View** (Back, Share or Select). |
| Phone or tablet | Tap **Special stage** in the pause menu. |

The three **3D** settings and **Modern** can follow a 120 or 144 Hz screen
on a computer, even with interpolation off. On phones and tablets the
default target is 60 frames a second. **Modern** uses up to 720 lines
for the scene to save power. If your device struggles with **3D (H)** or
**Modern**, OpenGGF can draw fewer pixels or show each picture twice.
The counters stay sharp and the stage plays at the same speed.

## How do I make Sonic 2's special stage smoother?

Sonic 2's half-pipe is a set of 56 pictures, so it moves in steps. Choose
**Settings → Display → Picture → S2 Special Stage display** to draw the track in
3D instead:

| Choice | What you see |
|--------|--------------|
| **Original** | The game's own pictures. This is the default. |
| **3D (L)** | A track that moves smoothly, as blocky as the original |
| **3D (M)** | The same track with twice the detail, so its dots match the characters' |
| **3D (H)** | The same track, sharp at your window's full resolution |
| **Modern** | A new look for the whole stage: a glass track with glowing lamps, solid rings and bombs, smoother characters and sharp counters |

Only the picture changes. The stage plays exactly the same, and so do recordings
and rewinds. All five fill a wide screen. In two-player Competition, the special
stage always uses the original pictures.

In `config.yaml` the choices are `ORIGINAL`, `3D_LOW`, `3D_MEDIUM`, `3D_HIGH` and `MODERN`:

```yaml
display:
  s2SpecialStage: "3D_HIGH"
```

## How do I make Blue Spheres smoother?

In **Settings → Display → Picture → S3K Special Stage display**, choose
how the ball rolls and turns. The choice applies to Sonic 3 & Knuckles,
Sonic & Knuckles and the separate Blue Spheres game.

| Choice | What you see | `display.s3kSpecialStage` in `config.yaml` |
|--------|--------------|------------------------------------------|
| **Original** | The game's own pictures. This is the default. | `"ORIGINAL"` |
| **3D (L)** | Smooth movement with the original 224 lines of detail | `"3D_LOW"` |
| **3D (M)** | A finer chequered pattern with 448 lines of detail | `"3D_MEDIUM"` |
| **3D (H)** | A sharp picture at your window's full resolution | `"3D_HIGH"` |
| **Modern** | Spheres of crystal, steel and rubber on a globe of cut glass in the stage's own colours | `"MODERN"` |

Try pressing `H` while you play, or pause and press it to compare the same
scene. In Modern you can see the crystals glowing inside the blue and red
spheres, and watch red spread through a blue one once you've run over it. Look
for the little springs on the yellow ones that launch you into the air.

Jumps, turns and pickups work the same in all five displays.

## How do I make Sonic CD’s UFO stages smoother?

Press `H` while you play or pause a stage. You can also choose **Sonic CD
Special Stage display** under **Settings → Display → Picture**. The game
saves this choice separately from Sonic 2 and Blue Spheres.

| Choice | What you see | `display.scdSpecialStage` in `config.yaml` |
|--------|--------------|-----------------------------------------|
| **Original** | The game’s own pictures, extended on wide screens. This is the default. | `"ORIGINAL"` |
| **3D (L)** | The floor turns smoothly and keeps its chunky 224-line pixels | `"3D_LOW"` |
| **3D (M)** | Smaller pixels with the same sharp edges at 448 lines | `"3D_MEDIUM"` |
| **3D (H)** | The floor at the full resolution of your window | `"3D_HIGH"` |
| **Modern** | A solid course with moving bumpers, springs, fans and trapdoors. Each stage has its own materials and new scenery. | `"MODERN"` |

In 3D and Modern the ground, scenery and UFOs move smoothly. Sonic and
the counters stay sharp even if the game draws the floor at a lower
resolution. Jumps, hits and the clock work the same in every display.

## How do I use a wider display aspect?

Choose **Settings → Display → Aspect ratio**, or override it for one game in
**Game Setup**. Native 4:3, 16:10 and 16:9 are supported presentation targets;
Fill the screen, 21:9 and 32:9 are experimental. Support does not imply every route, boss,
character and donor combination has been verified at that width.

For a global 16:9 setting:

```yaml
display:
  aspect: "WIDE_16_9"
```

Available presets:

| Value | Pixel width | Notes |
|-------|-------------|-------|
| `"NATIVE_4_3"` | 320 | Default; native presentation |
| `"WIDE_16_10"` | 352 | Supported |
| `"WIDE_16_9"` | 400 | Primary widescreen target |
| `"ULTRA_21_9"` | 528 | Experimental; best-effort coverage |
| `"SUPER_32_9"` | 800 | Experimental; exploratory coverage |
| `"FILL_SCREEN"` | 320–800 | Experimental. Chooses a width for the current window or screen. |

### Fill the screen

Choose **Fill the screen** for a wider view without stretching or cropping.
With **Fit** on a 1600 × 720 phone, the game shows 496 × 224 pixels with just
three screen pixels left on each side. A 1340 × 800 tablet shows 368 × 224.
The width changes in steps of 16. **Integer** picks a width that keeps each
game pixel a whole number of screen pixels across whenever 320 × 224 fits.
On the same phone that gives you 528 × 224 at 3×. Smaller windows can still
scale down to show the whole picture.

If you resize the window, change display mode or fold the device, the current
picture scales to fit. Fill chooses a new width when you start a game, even
if you skip the hub, or when you resume an ordinary level from the hub.
A suspended special stage keeps its original width. Fill keeps the gameplay
area at 320 pixels wide, even if you chose Edge for fixed presets. A mod can
still require a particular width.

In **Blue Spheres**, a wider screen shows more of the ball and the stars on
both sides of the original picture. The sphere and ring counters stay where
they were on a 4:3 screen. Set `display.hudAnchor` to `"LEFT_EDGE"` to put
them in the top corners instead. This works in both widescreen draw modes.

In **Sonic CD**’s special stages you can see the UFOs and their shadows
coming from either side. The same HUD setting puts the UFO count in the
top left and the rings in the top right. The clock stays in the middle,
including in Time Attack.

### Same game at every width

Wide screens normally wake objects up across the whole screen, so a 16:9 game plays a
little differently from a 4:3 one. To play exactly the original game at any width:

```yaml
display:
  aspect: "WIDE_16_9"
  widescreenDrawMode: "NATIVE"
  widescreenDormantStyle: "NORMAL"
```

`NATIVE` keeps the game on the original 320-pixel screen and draws the extra width as
scenery. Objects and rings there that the original game has not woken up yet are shown
where they start in `NORMAL` colours (the default). Choose `GREYSCALE` to desaturate
them or `HIDDEN` to hide them. Rings spin in step with the live rings. Objects that
animate in place play their animation, while moving objects are shown still. They come
to life when the original
screen reaches them. An object that stood still when the original screen left it keeps
the look it had then; one that moved goes back to where it starts, because that is where
the game will bring it back. None of this changes the game itself. `EDGE` (the default
draw mode) keeps the existing behaviour. Both settings take effect at the next level load.

By default (`display.windowAutosize: true`), the OS window is automatically sized to
twice the preset pixel width (e.g. `WIDE_16_9` → 800×448). To keep a custom window size,
set `display.windowAutosize` to `false` and configure `debug.window.width` /
`debug.window.height` manually.

## How do I switch between NTSC and PAL?

```yaml
audio:
  region: "PAL"
```

PAL selects 50 updates per second for gameplay and audio, NTSC 60.
`display.fps` limits how often the window draws and applies immediately.
`display.pacing: "AUTO"` can follow a display that refreshes at a whole
multiple of the region rate. With both settings on Auto, overdue updates can
share a picture. `"EXACT"` uses the system clock and keeps a separate picture
per update at full picture rate.
The logical display height stays 224 pixels.
This setting does not select a different ROM revision or establish complete PAL parity.

## How do I use different ROM filenames?

The engine scans `.gen`, `.bin` and `.md` cartridge files directly inside
`roms.directory` (`"."` by default). Set a per-game path to pick one file
or to use a different extension.

```yaml
roms:
  sonic1: "my-sonic1.bin"
  sonic2: "my-sonic2.bin"
  sonic3k: "my-s3k.bin"
```

Paths are relative to the working directory, or may be absolute. An explicit
non-default path that does not exist is an error; blank/default hints allow
discovery. The hub also offers **Locate ROM** and **Scan a folder**. See the
[image identity table](../../../CONFIGURATION.md#image-identity) for verified dumps
and separate Sonic 3 + Sonic & Knuckles support.

## How do I skip S3K intro cutscenes?

```yaml
debug:
  startup:
    s3kSkipIntros: true
```

This skips zone introductions such as the Angel Island biplane sequence.
To start without the hub or game title, also [skip both title screens](#how-do-i-skip-the-title-screen).

Sonic CD's Game Setup profile is saved under `launch.cd`: `crossGameSource`
(`off`, `s1`, `s2`, `s3k`, `custom`), `donations`, `mainCharacter`, `sidekick`,
`aspect`, `rewind` and `debugTools`. Defaults are donation off, Sonic alone, and global display,
rewind and debug preferences. The chosen donor's media is required when donation is on.
