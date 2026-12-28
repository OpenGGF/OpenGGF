# Getting Started

This guide covers [OpenGGF 0.8.20261228.1](../../changelog/v0.8-release-summary.md).
Earlier versions may have different menus.

```mermaid
flowchart LR
    A[Get your ROMs] --> B[Download a package<br/>or build from source]
    B --> C[Choose a folder for your games]
    C --> D[Start OpenGGF]
    D --> E[Pick a game on the title screen]
```

## What You Need

- **A graphics driver that supports OpenGL core.** On Windows and Linux,
  OpenGGF tries 4.1, 4.0 and 3.3 in that order. macOS requires 4.1.
  Support depends on both the GPU and its operating-system driver.
- **ROM files** for the games you want to play. The engine does not include any game data.
  You must supply your own legally obtained copies.
- **Java only for JAR builds.** Native release packages include their own runtime.
  Both universal JARs need Java 25 or later. Source builds need JDK 25.
  [Download Java 25 from Adoptium](https://adoptium.net/temurin/releases/?version=25)
  or use your preferred distribution. Run `java -version` to check.

Native packages load code and data mods and include the Time Attack example, with the same
trust prompts as the JVM. Keep the bundled folders and native libraries together.

### Expected ROM Files

The development engine recognizes these original ROM revisions. Supported revision
differences use the supplied image's own data; other editions remain unverified.

| Game | Expected revision and hash |
|------|----------------------------|
| Sonic 1 REV00 | World; CRC32 `F9394E97`; SHA-1 `6DDB7DE1E17E7F6CDB88927BD906352030DAA194` |
| Sonic 1 REV01 | World; CRC32 `AFE05EEE`; SHA-1 `69E102855D4389C3FD1A8F3DC7D193F8EEE5FE5B` |
| Sonic 2 REV00 | World; CRC32 `24AB4C3A`; SHA-1 `14DD06FC3AA19A59A818EA1F6DE150C9061B14D4` |
| Sonic 2 REV01 | World; CRC32 `7B905383`; SHA-1 `8BCA5DCEF1AF3E00098666FD892DC1C2A76333F9` |
| Sonic 3&K | World lock-on combined ROM; CRC32 `63522553`; SHA-1 `CFBF98C36C776677290A872547AC47C53D2761D6` |

Put cartridge images directly in `roms.directory` (the working folder by
default). Any file name works as long as it ends in `.gen`, `.bin` or `.md`.
For another extension, set the per-game file path.

<details>
<summary>Accepted image layouts, revision choice and per-game overrides</summary>

The engine accepts:

- a standalone Sonic 1, Sonic 2, Sonic 3 or Sonic & Knuckles image;
- a Sonic 3 & Knuckles lock-on dump (4 MiB), which also serves as Sonic 3 and Sonic & Knuckles;
- a Sonic & Knuckles + Sonic 1 or + Sonic 2 lock-on dump, which also serves the game it carries;
- a separate Sonic 3 image plus a separate Sonic & Knuckles image, which together boot
  Sonic 3 & Knuckles with no joining on disk.

The per-game keys (`roms.sonic1`, `roms.sonic2`, `roms.sonic3k`) remain as explicit
overrides through master-title **Settings** or `config.yaml`. Leave them at their
defaults or blank to let the engine find your images, or set one to a file that must
exist. See the [image identity table](../../../CONFIGURATION.md#image-identity)
for all recognised layouts.

For the Sonic CD preview, set `roms.soniccd` to your USA disc image's `.cue`
sheet (with all 35 track files beside it) or a lossless `.chd` of the disc.
You can also leave it blank and put the disc image in its own folder inside
your ROM folder. Sonic CD then appears on the master title shelf. See
[Sonic CD](game-status.md#sonic-cd-development-preview).

REV00/REV01 selection is automatic from the original bytes. If both are available,
set the per-game file to the revision you want to play. A revision name in a
filename or header alone does not verify a modified image. Console-region
differences and later rerelease patches are separate from this revision choice.

</details>

## Install and Run

The [experimental Android app](../../../android/README.md) runs on Android 10
or newer with OpenGL ES 3.0. The app imports a copy of each game into
private storage. For solo races, use the Android build with examples and
enable the Time Attack example in **Mods**. All Android examples start off.
Use the desktop player for LAN and online racing and for the **Will It Run?**
and **Stageplay Demo** examples.

For desktop, choose one of the two options below. Native packages need no Java install.

### Option A: Download a Release

1. Download a package for your platform from [OpenGGF Releases](https://github.com/OpenGGF/OpenGGF/releases):

   | Platform | Package | Start it with |
   |---|---|---|
   | Windows | `OpenGGF-windows.zip` | Double-click `OpenGGF.exe`, or run `.\OpenGGF.exe` in a terminal |
   | Linux | `OpenGGF-linux.tar.gz` | `cd OpenGGF` then `./OpenGGF` |
   | Apple Silicon | `OpenGGF-macos.zip` when the release has one | Open `OpenGGF.app` |
   | All platforms, including Intel Macs | `OpenGGF-universal.jar` (needs Java 25) | `java -jar OpenGGF-universal.jar`; on macOS `java -XstartOnFirstThread -jar OpenGGF-universal.jar` |

   Every package includes Time Attack, Boss Rush and MICA and TALON. Get our other
   mods, including the Advent examples, from **Mods → Discover** in the game. Add
   the game ROMs each mod requires.

   `OpenGGF-universal-all-mods.jar` has all our mods inside, including Second Strike
   and Post Two Ambush, which aren't finished. Start it like the other JAR. Discover
   still offers newer versions. This is the last release with this file.

   To switch from it, choose any package above and keep your `config.yaml` and your
   `saves/` and `mods/` folders. OpenGGF remembers which mods you had switched on in
   `mods/`. Open **Mods** and choose **Get all** to download them. Without a connection, choose **Import** there and pick
   `OpenGGF-mods.zip` from the same release page. It has every mod in one file.
   Second Strike and Post Two Ambush aren't finished, so they aren't there yet.

   If the release has no macOS package, use the universal JAR on Apple Silicon too.
2. Extract the native package to a writable folder. For a universal JAR, run it
   from the folder where you want to keep your settings and saves.
3. Put your game files in that folder or locate them from the game picker.
   OpenGGF creates `config.yaml` on first launch. Native packages include
   `config.yaml.example` as a reference.
4. Start OpenGGF with the command in the table.
5. If a game card says its ROM is missing, set the path in Settings or `config.yaml`.
   **Locate ROM** and **Add your games** also locate images
   or scan a folder; filenames need not match the defaults.

**Upgrading from an earlier release?** Close OpenGGF and back up your
`config.yaml` and your `saves/` and `mods/` folders first. To try the beta alongside the
old version, extract it to a new folder and copy those backups there
before starting. Keep the old install for rollback. If your old install
has only `config.json`, copy that file for automatic migration. Check
relative ROM paths if you change folders.

### Option B: Build from Source

Source builds also need Git, Maven and Python 3 with Pillow for the
MICA and TALON example art. See
[Developer Setup](../contributing/dev-setup.md#prerequisites). Run these from a
terminal:

```bash
git clone --branch v0.8.20261228.1 https://github.com/OpenGGF/OpenGGF.git
cd OpenGGF
tools/testing/install-hooks.sh
python3 tools/testing/maven_queue.py -Dmse=off -Dmaven.test.skip=true -Dopenggf.multiplayer.channel=master package
```

The last command packages without running tests. For development validation,
follow the [testing guide](../contributing/testing.md).

To build the all-mods universal JAR from source, add
`-Puniversal-jar,all-builtin-mods` to the package command. The JAR uses the same
versioned filename shown below.

Put your `.gen`, `.bin` or `.md` cartridge images beside `pom.xml`.
Then run the game.

```bash
java -jar target/OpenGGF-0.8.20261228.1-jar-with-dependencies.jar
```

On macOS, add `-XstartOnFirstThread` before `-jar`. The filename follows the
version in `pom.xml`; use the artifact produced by your checkout.

**It worked if** the legal disclaimer appears, followed by the master title screen.
If the window does not open, see [Troubleshooting](troubleshooting.md).

## First Launch

The legal disclaimer appears first by default. You can change the language or
turn pages during the five-second wait. On the last page, a gold bar fills
beneath **Continue**. When **Continue** lights up, press Enter or the
controller button shown. On further launches that day you can continue
straight away. Use Left and Right to reread a notice with several pages.

After your first visit, press Tab or View (Share on PlayStation), or tap
**Don't show again**, then continue to skip the notice on future launches.
You can turn **Show the startup disclaimer** back on in Settings.

1. **Master title screen.** A shelf of game cards. Left/right changes game and
   Enter (A) starts it.
2. **Game title screen.** The selected game's original title screen (e.g., the Sonic 2
   "PRESS START BUTTON" screen).
3. **Gameplay.** The first zone of the selected game.

The first time you reach the master title, the **setup guide** opens once. It
asks for your language (the choice applies at once), finds your games (scan a folder or locate one file; a Sonic CD disc is its USA
`.cue` with all 35 track files beside it, or a `.chd` made from them), asks how you
want to play, then starts a game. **Stock** uses the original 4:3 view.
**Balanced** keeps the original gameplay with a 16:9 picture on desktop.
**Enhanced** adds smooth motion and rewind. On Android, both offer a
[choice of aspect ratio](../../../android/README.md#choose-the-game-picture)
with the closest fit for your screen highlighted. If play slows down on Android,
try **Performance (Fast FM)**. It selects 4:3, sets FPS and display pacing to
Auto and turns off rewind and interpolation. Stock uses Accurate FM, which
takes more processor time. Desktop players can also
go straight to multiplayer. If OpenGGF finds your existing settings,
the guide offers **Keep my settings**. Reopen it from **Extras › Setup guide**.

If the shelf is empty, **Add your games** lets you locate one game
or scan a folder for all four. A missing game's card also opens the
file picker. Android imports a private copy and keeps the original. For Sonic CD
it accepts a `.chd`, not a `.cue`.
On desktop, the browser has Home, Downloads and Last folder shortcuts and lists likely ROM
files first. Your files stay in their original locations.

<details>
<summary>Master title screen tour</summary>

Each game card shows the game's original animated title logo. Under the card,
**setup chips** show what Start will launch, such as `SONIC & TAILS`, `4:3` or
`REWIND ON`; amber chips are set for that game only. The chips are status only;
change them in **Game Setup**. If they do not all fit, a `+N MORE` chip counts the
rest and the line under the buttons names them ("Also debug on, 12 mods") on the card
and on Start, with set-for-this-game values in amber.

| From the game card | Reaches |
|---|---|
| Down | **Start**, **Game Setup** and **Playback** for stock games. Hosted games have the first two actions. Standalone games have **Start**. |
| Up | **Mods**, **Settings**, **Extras**, **Advanced** and **Quit**. Look in **Extras** for **Blue Spheres**. |
| Back | Asks whether to quit (from any other row, Back returns to the game card) |

The footer shows only the keys that work on the focused row, as key caps or your
controller's buttons. Games without a ROM stay on the shelf and name the file to add.

Opening Mods from Game Setup shows mods for that game, including shared mods. The
header Mods tab shows the full catalog. Choose [**Discover**](../../modding/installing-mods.md#mods-bundled-with-openggf)
to browse bundled examples by category when your build includes them.
**Show in Mods** selects the example so you can enable it and choose **Apply**.
A playable mod then has [its own card](../../modding/installing-mods.md#playing-a-mod) on the games shelf.
Choose **Online mods** to
[install and update data packs](../../modding/installing-mods.md#discover-a-data-pack)
from WebZone when available. Builds with an official feed show downloads
and bundled examples in one list. Select a download and choose **Get**.
A badge shows the target game for each mod. Shared mods are marked **ALL**.
With audio enabled, navigation, confirmation and errors use short host-owned cues
that do not depend on the selected game's ROM.

The hub remembers the game you last focused. **Start** opens the selected game's
title screen; use the paused card to resume a live session at its exact position.
After a short idle, a ROM terrain preview pans inside the card. Optional **Hub
music** and its volume are under Settings → Sound.

</details>

## Quick Configuration

| Menu | Scope | What you set there |
|---|---|---|
| **Game Setup** (on the hub, or `Tab`) | One game | [Team and borrowing](configuration.md#how-do-i-enable-cross-game-features), aspect ratio, rewind, debug tools and the Sonic 3 & Knuckles soundtrack |
| **Settings** | Every game | Display, Sound, Controls, Gameplay, Files, Capture and, when available, Mods |
| **Advanced** | Every game | Expert ROM loading and rewind tuning |

**Settings → Mods** appears when an enabled mod offers preferences.
Each mod saves separately from engine settings. Try [changing the ring
count in Hello Scene](../../modding/settings.md) or [remapping both players
in Sitar Hero](../../../examples/sitar-hero/README.md#controls). To enable
or disable the mods themselves, use **Mods** and choose **Apply**.

In Game Setup, rewind, debug tools and aspect ratio show **Default** and follow
Settings until you choose a value for that game.

To hear the original Sonic 3 music, select **Sonic 3 & Knuckles** on the hub,
open **Game Setup → Soundtrack**, choose **Sonic 3** and save. Start the game
to hear the change. Both soundtracks are in the same ROM. Choose **Sonic 3&K**
to switch back.

Engine settings, Game Setup and the mod manager keep drafts. The footer counts unsaved changes,
and Back lists the old and new values before asking **Save**, **Discard** or
**Keep editing**. Applied mod changes reload the mods at the title.

To try editing a mod, open Details on a **SOURCE** card in Discover.
The [example guide](../../modding/guides/discover-examples.md) shows how
to make and test a copy from the Creator Kit.

<details>
<summary>Navigating Settings and its editors</summary>

Press Up from the first row to switch Settings tabs. Controls groups player
bindings and warns about duplicate keys. Gameplay keeps the Rewind scope, budget
and stage/life-loss options together. Values that differ from the default have an
amber dot. A reset stays in the draft until saved.

In text editors, Down enters the keypad and Up from its top row returns to the
text field. Enter/A chooses a key or accepts the focused field; you can also type
normally. Number fields use a numeric keypad, and Up in path fields opens a
controller file browser. **Details** (`F1` or controller north button) shows
complete help, values and errors with manual scrolling, including when a setting
takes effect. Hold directions for repeated navigation.

Controller prompts follow Xbox/PlayStation labels or physical button positions.
See [configuration](../../../CONFIGURATION.md#engine-settings-from-the-title)
for details.

</details>

The native build reads `config.yaml` beside the executable (beside
`OpenGGF.app` on macOS). The JAR reads it from the working directory.
OpenGGF stores only your overrides.
`config.yaml.example` lists the bundled reference settings. Missing keys use built-in
defaults. A few settings you might want to change immediately:

| Setting | What it does | Default |
|---------|-------------|---------|
| `roms.default` | Which game boots when the master title is bypassed (`"s1"`, `"s2"`, `"s3k"` or `"scd"`) | `"s2"` |
| `roms.directory` | Folder scanned for ROM images, identified by size and header rather than name | `"."` |
| `startup.masterTitleScreen` | Show game picker on launch | `true` |
| `display.windowAutosize` | Derive the window size from the aspect preset | `true` |
| `audio.enabled` | Enable or disable sound | `true` |
| `characters.sidekick` | CPU sidekicks for direct launches, comma-separated in follow order (edit as a list in Settings > Advanced); hub launches use each game’s Game Setup | `"tails"` |
| `characters.heroesMode` | Heroes mode: with a sidekick team, `A`/`S` (gamepad LT/RT) hand control to another team member | `false` |
| `debug.flags.editor` | Allow `Shift+Tab` to open the experimental editor overlay | `false` |

Key bindings can be written as names like `"SPACE"` and `"F9"` instead of raw numeric key codes.

For the full list, see [Configuration](configuration.md) or the
[Configuration Reference](../../../CONFIGURATION.md).

## Export a replay or a BK2 clip

From a source checkout, `TraceCaptureTool` exports existing traces from Sonic 1,
Sonic 2, Sonic 3 & Knuckles and Sonic CD (USA) by name, index or directory.
It writes lossless video, synchronized audio and a state CSV for Sonic CD.
For CD, configure your USA disc and use the BK2 that belongs to the trace.
To film stock BK2 input from a chosen CD stage without a trace, use
`GameplayCaptureTool --game scd --zone R11A --act 1 --input route.bk2`.
[Trace export](../contributing/trace-replay.md#rendering-an-existing-trace-segment) ·
[Gameplay capture](../../../.agents/skills/gameplay-capture/SKILL.md)

## What Next?

- [Controls](controls.md) -- Learn the keyboard layout
- [Game Status](game-status.md) -- See what works in each game
- [Troubleshooting](troubleshooting.md) -- If something went wrong
