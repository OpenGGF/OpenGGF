# Getting Started

This guide follows the `next` branch (`0.9.prerelease`). The latest release,
0.7.20261105, may have different menus; use the documentation included with your
download for that release.

```mermaid
flowchart LR
    A[Get your ROMs] --> B[Download a package<br/>or build from source]
    B --> C[Choose a folder for your games]
    C --> D[Start OpenGGF]
    D --> E[Pick a game on the title screen]
```

## What You Need

- **A graphics driver that supports OpenGL core.** On Windows and Linux, the
  development build tries 4.1, 4.0 and 3.3 in that order. macOS requires 4.1.
  The 0.7 release requires 4.1 on all platforms.
  Support depends on both the GPU and its operating-system driver.
- **ROM files** for the games you want to play. The engine does not include any game data.
  You must supply your own legally obtained copies.
- **Java only for JAR builds.** Native release packages include their own runtime.
  The universal JAR and source builds need Java 25 or later; source builds need
  JDK 25. Download one from [Adoptium](https://adoptium.net/) or your preferred
  distribution, and run `java -version` to check.

OpenGGF runs every mod, including data packs and **Included** first-party modes
such as Time Attack, in a separate isolated game process launched from **Mods**
on the game shelf. The normal player disables in-process mod discovery and the
old Trust and Apply flow. Keep the bundled folders, native libraries and
[OS isolation runtime](../../../tools/mod-isolation/README.md) together. The
packaged Java client requires its separate matching OS runtime beside the JAR,
and unqualified platforms refuse to launch mod sessions. Modes that rely on
unrestricted networking run offline in the player, with
[controller pairing](../../modding/installing-mods.md#pair-a-second-controller)
available for desktop two-player sessions.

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

Filenames do not matter. Put your images next to `config.yaml` (or in the folder named by
`roms.directory`) and the engine recognises each one by its size and cartridge header.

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

Sonic CD is a disc, not a ROM. On the `develop` and `next` development lines, set `roms.soniccd` to
your USA disc image's `.cue` sheet (its 35 track files beside it) or a lossless `.chd` of it, or leave it blank
and put the disc in a folder inside the ROM folder; Sonic CD then appears on the
master title shelf. See
[Sonic CD](game-status.md#sonic-cd-development-preview).

REV00/REV01 selection is automatic from the original bytes. If both are available,
set the per-game file to the revision you want to play. A revision name in a
filename or header alone does not verify a modified image. Console-region
differences and later rerelease patches are separate from this revision choice.

</details>

## Install and Run

Choose one option. Native release packages need no Java install.

### Option A: Download a Release

1. Download a package for your platform from [OpenGGF Releases](https://github.com/OpenGGF/OpenGGF/releases):

   | Platform | Package | Start it with |
   |---|---|---|
   | Windows | `OpenGGF-windows.zip` | Double-click `OpenGGF.exe`, or run `.\OpenGGF.exe` in a terminal |
   | Linux | `OpenGGF-linux.tar.gz` | `cd OpenGGF` then `./OpenGGF` |
   | macOS | `OpenGGF-macos.zip` when the release has one | Open `OpenGGF.app` |
   | Any, including macOS for 0.7 | `OpenGGF-universal.jar` (needs Java 25) | `java -jar OpenGGF-universal.jar`; on macOS `java -XstartOnFirstThread -jar OpenGGF-universal.jar` |

   When available, choose `OpenGGF-universal-all-mods.jar` to get the first-party mods
   in one download, including the Advent showcase mods. Pair the JAR with the
   separate matching [OS isolation runtime](../../../tools/mod-isolation/README.md)
   for your system, as unqualified platforms refuse mod sessions. Use the same Java
   command with the all-mods filename, add the game ROMs each mod requires, then
   open **Mods** on the game shelf to launch an **Included** package in an isolated
   session. See [Installing mods](../../modding/installing-mods.md).

   The 0.7.20261105 release has no macOS native package, so use the universal JAR there.
2. Extract the native package to a writable folder. For a universal JAR, run it
   from the folder where you want to keep your settings and saves.
3. Put your game files in that folder or locate them from the game picker.
   OpenGGF creates `config.yaml` on first launch. Native packages include
   `config.yaml.example` as a reference.
4. Start OpenGGF with the command in the table.
5. If a game card says its ROM is missing, set the path in Settings or `config.yaml`.
   In development builds, **Locate ROM** and **Add your games** also locate images
   or scan a folder; filenames need not match the defaults.

**Upgrading from an earlier release?** Close OpenGGF and back up your
`config.yaml` and `saves/` folder first. To try the beta alongside the
old version, extract it to a new folder and copy those backups there
before starting. Keep the old install for rollback. If your old install
has only `config.json`, copy that file for automatic migration. Check
relative ROM paths if you change folders.

### Option B: Build from Source

Source builds also need Git, Python 3 and Maven; see
[Developer Setup](../contributing/dev-setup.md#prerequisites). Run these from a
terminal:

```bash
git clone --branch develop https://github.com/OpenGGF/OpenGGF.git
cd OpenGGF
tools/testing/install-hooks.sh
python3 tools/testing/maven_queue.py -Dmse=off -DskipTests package
```

The last command packages without running tests. For development validation,
follow the [testing guide](../contributing/testing.md).

To build the all-mods universal JAR from source, add
`-Puniversal-jar,all-builtin-mods` to the package command. The JAR uses the same
versioned filename shown below. To launch mods from the packaged JAR, also stage
the matching [OS isolation runtime](../../../tools/mod-isolation/README.md).

Place your ROM files in the project root directory (next to `pom.xml`); any filename
works. Then run:

```bash
java -jar target/OpenGGF-0.9.prerelease-jar-with-dependencies.jar
```

On macOS, add `-XstartOnFirstThread` before `-jar`. The filename follows the
version in `pom.xml`; use the artifact produced by your checkout.

**It worked if** the legal disclaimer appears, followed by the master title screen.
If the window does not open, see [Troubleshooting](troubleshooting.md).

## First Launch

The legal disclaimer appears first by default. You can change the language or
turn pages during the five-second wait. On the last page, a gold bar fills
beneath **Continue**. When **Continue** lights up, press Enter or the
controller button shown.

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
with the closest fit for your screen highlighted. Desktop players can also
go straight to multiplayer. If OpenGGF finds your existing settings,
the guide offers **Keep my settings**. Reopen it from **Extras › Setup guide**.

Afterwards, if no ROMs are found, **Add your games** lets you locate a game or scan a folder
for all three supported games. A missing game's card also opens its ROM browser.
The browser has Home, Downloads and Last folder shortcuts and lists likely ROM
files first. Your files stay in their original locations.

<details>
<summary>Master title screen tour</summary>

Each game card shows the game's original animated title logo. Under the card,
**setup chips** show what Start will launch, such as `SONIC & TAILS`, `4:3` or
`REWIND ON`; amber chips are set for that game only. The chips are status only;
change them in **Game Setup**. If they do not all fit, a `+N MORE` chip counts the
rest and the line under the buttons names them on the card
and on Start, with set-for-this-game values in amber.

| From the game card | Reaches |
|---|---|
| Down | **Start**, **Game Setup** and **Recordings** |
| Up | Engine-wide tabs for **Mods**, **Settings**, **Extras** (such as **Blue Spheres**), **Advanced** and **Quit** |
| Back | Asks whether to quit (from any other row, Back returns to the game card) |

The footer shows only the keys that work on the focused row, as key caps or your
controller's buttons. Games without a ROM stay on the shelf and name the file to add.

**Mods** opens the isolated mod library, including **Included** first-party modes
such as Time Attack, imported files, desktop files in `mods/` and installed
downloads. Open **Discover → Online mods** and select **WebZone packs** or
**Marketplace** to check that source for signed listings. Desktop and
Android session builds include both sources. [WebZone](https://openggf.com/mods/)
shows the same data packs in a browser. A connected gallery can be empty,
and Marketplace only lists compatible releases.
Choosing a package or group starts a separate isolated game
session with explicit cartridge grants. Selecting **Open game menu** inside a mod
session shows mod-added items in **Extras**. See
[Installing mods](../../modding/installing-mods.md). When audio is enabled,
navigation, confirmation and errors use short host-owned cues that do not depend
on the selected game's ROM.

The hub remembers the game you last focused. **Start** opens the selected game's
title screen; use the paused card to resume a live session at its exact position.
After a short idle, a ROM terrain preview pans inside the card. Optional **Hub
music** and its volume are under Settings → Sound.

</details>

## Quick Configuration

| Menu | Scope | What you set there |
|---|---|---|
| **Game Setup** (on the hub, or `Tab`) | One game | [Team and borrowing](configuration.md#how-do-i-enable-cross-game-features), aspect ratio, rewind, debug tools and the Sonic 3 & Knuckles soundtrack |
| **Settings** | Every game | Tabs for Display, Sound, Controls, Gameplay, Files and Capture |
| **Advanced** | Every game | Expert ROM loading and rewind tuning |

In Game Setup, rewind, debug tools and aspect ratio show **Default** and follow
Settings until you choose a value for that game.

To hear the original Sonic 3 music, select **Sonic 3 & Knuckles** on the hub,
open **Game Setup → Soundtrack**, choose **Sonic 3** and save. Start the game
to hear the change. Both soundtracks are in the same ROM. Choose **Sonic 3&K**
to switch back.

Settings and Game Setup both keep a draft. The footer counts unsaved changes, and
Back lists the old and new values before asking **Save**, **Discard** or
**Keep editing**. Mods are launched in separate isolated sessions from **Mods**
on the game shelf.

To try editing a mod, open Details on a **SOURCE** card in Discover.
The [example guide](../../modding/guides/discover-examples.md) shows how
to make and test a copy from the Creator Kit.

To change a mod's settings, select **Play** in **Mods**, choose the
cartridge and select **Open game menu**. Open **Settings → Mods** inside
that session. The tab appears when a selected mod provides controls.
Try [changing the ring count in Hello Scene](../../modding/settings.md).

<details>
<summary>Navigating Settings and its editors</summary>

Press Up from the first row to switch Settings tabs. Controls groups player
bindings and warns about duplicate keys. Gameplay keeps the Rewind scope, budget
and stage/life-loss options together. Values that differ from the default have an
amber dot. Each tab offers a confirmed reset, which remains a draft until saved.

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
| `roms.default` | Which game boots when the master title is bypassed (`"s1"`, `"s2"`, or `"s3k"`) | `"s2"` |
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
