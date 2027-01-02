# Getting Started

This guide covers [OpenGGF 0.8.20270102](../../changelog/v0.8-release-summary.md).
Earlier versions may have different menus.

OpenGGF plays Sonic 1, Sonic 2, Sonic 3 & Knuckles and a preview of Sonic CD from
your own copies of the games. To get going:

1. [Install OpenGGF](#install-and-run) on your computer or Android device.
2. [Add your games](#add-your-games) when it asks for them.
3. Pick how you want to play, choose a game and press **Start**.

## What You Need

- **Your own games.** OpenGGF doesn't include any. You need a ROM file for each
  cartridge game, or a disc image for Sonic CD. [Which files work?](#expected-rom-files)
- **Something to play on:**

| Device | Needs |
|---|---|
| Windows PC | 64-bit Intel or AMD processor and OpenGL 3.3 or later |
| Linux PC | Intel or AMD x64 and OpenGL 3.3 or later. From 0.9, there’s also an ARM64 build and an OpenGL ES 3.0 fallback via EGL |
| Mac | OpenGL 4.1. Intel Macs also need Java 25 |
| Android | Android 10 or later, with OpenGL ES 3.0 |

You only need Java if you use the universal JAR or build OpenGGF yourself.

## Install and Run

Get the newest version from the [download page](https://openggf.com/#download). If you
already have OpenGGF, read [updating](#update-openggf) first.

### Windows

1. Download `OpenGGF-windows.zip`.
2. Extract the whole ZIP to a folder you can save files in, such as one inside
   **Documents**. Don't run it from inside the ZIP.
3. Open `OpenGGF.exe`. Keep it together with the files it came with.

### Linux

On 64-bit ARM Linux (`uname -m` prints `aarch64`), look for
`OpenGGF-linux-arm64.zip` on the 0.9 release. Run `unzip OpenGGF-linux-arm64.zip`,
then `cd OpenGGF` and `./OpenGGF`. The ARM64 package needs glibc 2.35 or
later. The executable needs 2.34 and its bundled FreeType library needs 2.35.
If the ZIP is missing, use the
[universal JAR](#universal-jar) with an ARM64 Java 25 runtime.

The desktop game needs X11 or Wayland. On handheld firmware with only a
framebuffer or DRM/KMS, you’ll need a display server or compositor with
EGL support first. We’ve tested the ARM64 build and the ES fallback with
software rendering on Linux computers. We haven’t tried them on a handheld.
[Check which graphics driver is active](troubleshooting.md).

On Intel or AMD, download `OpenGGF-linux.tar.gz` and run

```bash
tar -xzf OpenGGF-linux.tar.gz
cd OpenGGF
./OpenGGF
```

### Mac

On Apple Silicon, download `OpenGGF-macos.zip`, extract it and open `OpenGGF.app`.
If the release has no Mac download, or you have an Intel Mac, use the
[universal JAR](#universal-jar).

### Android

The Android app is an experimental beta.

1. On your phone or tablet, download `OpenGGF-android-beta.apk` and tap it.
2. Android asks you to allow installs from your browser or file app. Allow it, then
   carry on. You can switch it off again afterwards.
3. Open OpenGGF and [add your games](#add-your-games).

If the game is choppy, open **Advanced** (under **More** on narrow screens) and
choose **Speed up this device** if it's there. You can also run the setup guide again
and pick **Performance (Fast FM)**.

A few things need a computer: online and LAN races, and the **Will It Run?** and
**Stageplay Demo** mods. Time Attack is solo on Android. See
[OpenGGF on Android](../../../android/README.md#touch-controls) for the touch controls.

### Universal JAR

`OpenGGF-universal.jar` runs on Windows, Linux and any Mac. It's on the
[releases page](https://github.com/OpenGGF/OpenGGF/releases/latest).

1. Install [Java 25](https://adoptium.net/temurin/releases/?version=25) or later. Run
   `java -version` to check which one you have.
2. Put the JAR in a folder of its own. Your settings and saves go there too.
3. Open a terminal in that folder and run:

```bash
java -jar OpenGGF-universal.jar
```

On a Mac, run this instead:

```bash
java -XstartOnFirstThread -jar OpenGGF-universal.jar
```

**It worked if** you see the legal notice, followed by the setup guide.
If nothing opens, see [Troubleshooting](troubleshooting.md#black-screen-or-crash-on-startup).

### Try Character Workshop and local co-op in the 0.9 preview

If you have a 0.9 development JAR, you can turn on both previews for one
launch. On a Mac, add `-XstartOnFirstThread` just after `java`.

```bash
java -Dopenggf.characterWorkshop=true -Dopenggf.sharedScreen=true -jar OpenGGF-universal.jar
```

**Make a character.** Open **Extras → Character Workshop** and pick a game
you own. Choose whose moves to use, change the colours and try on parts.
Watch the walking and running previews as you edit. Choose **Play** to
try the design on your own or **Save** to keep it for another session.

**Share a design.** In **My characters**, select a saved design and choose
**Export a file**. The `.ogfoc` file includes your character’s name and
the choices you made. The other player needs their own game with the
chosen moves. They can use **My characters → Import a file** to keep a
local copy.

**Play together.** Choose **Co-op** on a game card. Each person joins
with their own controller or one of the two keyboard layouts. With the
default bindings, press **Space** and **Right Shift** to join on one
keyboard. Choose characters, then confirm again to get ready. Player 1
can pick a level and choose whether the camera follows them or the lead
runner. Press **Start** to play.

Two to four players share one screen and keep separate ring counts.
Co-op skips saves, special stages and bonus stages. If you have the level
editor, try one saved level together from **My levels**. After the goal
you’ll return to the lobby.

## Add Your Games

The setup guide opens the first time you start OpenGGF and helps you find your games:

- **Scan a folder** looks for every game in one folder.
- **Locate a game** lets you pick one file.

File names don't matter. On a computer, your files stay where they are. On Android,
the app makes its own copy and leaves yours alone. Android doesn't let apps scan
the **Download** folder, so use **Locate a game** for files in there.

To add a game later, choose **Locate ROM** on its card. You can also reopen the
guide from **Extras › Setup guide**.

### Expected ROM Files

| Game | What to use |
|---|---|
| Sonic 1 | The original cartridge ROM |
| Sonic 2 | The original cartridge ROM |
| Sonic 3 & Knuckles | One combined ROM, or separate Sonic 3 and Sonic & Knuckles ROMs in the same folder |
| Sonic CD (preview) | A retail disc from Japan, Europe or the USA as a `.chd`. On a computer you can also use the `.cue` with all 35 track files beside it |

ROM files need to end in `.gen`, `.bin` or `.md`. On Android, Sonic CD needs about
330 MB of free space for its copy. To make a `.chd` or check your disc, see
[Sonic CD disc setup](game-status.md#disc-setup).

<details>
<summary>Exact versions and checksums</summary>

These are the versions we test. Other versions and modified ROMs may not work.

| Game | Expected revision and hash |
|------|----------------------------|
| Sonic 1 REV00 | World; CRC32 `F9394E97`; SHA-1 `6DDB7DE1E17E7F6CDB88927BD906352030DAA194` |
| Sonic 1 REV01 | World; CRC32 `AFE05EEE`; SHA-1 `69E102855D4389C3FD1A8F3DC7D193F8EEE5FE5B` |
| Sonic 2 REV00 | World; CRC32 `24AB4C3A`; SHA-1 `14DD06FC3AA19A59A818EA1F6DE150C9061B14D4` |
| Sonic 2 REV01 | World; CRC32 `7B905383`; SHA-1 `8BCA5DCEF1AF3E00098666FD892DC1C2A76333F9` |
| Sonic 3&K | World lock-on combined ROM; CRC32 `63522553`; SHA-1 `CFBF98C36C776677290A872547AC47C53D2761D6` |

- A Sonic & Knuckles ROM combined with Sonic 1 or Sonic 2 works for the game it carries.
- OpenGGF tells REV00 and REV01 apart by their contents. If you have both, choose the
  one you want to play in **Settings → Files**.
- OpenGGF looks for ROMs directly inside the folder you scan. It also looks for a Sonic
  CD disc in folders inside it.

The [image identity table](../../../CONFIGURATION.md#image-identity) lists every file
layout OpenGGF recognises.

</details>

## First Launch

1. **Legal notice.** Wait about five seconds, then choose **Continue**. You can change the
   language here. From the second time on, you can choose **Don't show again**.
2. **Setup guide.** Choose your language, [add your games](#add-your-games) and pick
   how you want to play.
3. **Your games.** Move left and right to choose a game, then press Enter, **A** on
   a controller, or tap **Start**.

| Choose | If you want |
|---|---|
| **Stock** | The original 4:3 picture |
| **Balanced** | A wider picture with the original gameplay |
| **Enhanced** | A wider picture, smoother motion and rewind |
| **Performance (Fast FM)**, on Android | The best speed on a slower device. It uses the 4:3 picture and turns off smooth motion and rewind |

If you're updating, choose **Keep my settings** to leave everything as it is.

You can change your mind later. Choose **Game Setup** under a game to change that
game's team, picture and rewind, or **Settings** to change every game. If a choice in
Game Setup says **Default**, it follows Settings.

A few things to try in **Game Setup**:

- **Play as someone new.** Under **Team**,
  [borrow characters from another game](configuration.md#how-do-i-enable-cross-game-features).
- **Use a wider picture.** Change the
  [aspect ratio](configuration.md#how-do-i-use-a-wider-display-aspect).
- **Rewind mistakes.** Turn on [rewind](configuration.md#how-do-i-enable-live-rewind).
- **Hear Sonic 3's original music.** For Sonic 3 & Knuckles, set **Soundtrack** to
  **Sonic 3**. Both soundtracks are in the same ROM.
- **Give Knuckles an opening scene.** In Sonic 3 & Knuckles, turn on
  **Knuckles intro** and save. On Data Select, choose Knuckles alone on
  **No Save** or an empty slot. He starts asleep under a palm on Angel
  Island. Press **Start** on either controller to skip the scene. Either
  way, you take control beside the palm. Go right after EggRobo or head
  left to pick up the rings back towards the waterfall.

## Achievements

Open **Extras → Achievements** and tap a game or press Left or Right.
Each game has its own five goals. Pick up a shield, get Speed Shoes, hold
100 rings at once, finish an act, and finish with at least 50 rings.
You can earn both finish awards at the same goal.

Press Up or Down, point to a goal or tap its row to see the picture.
OpenGGF stages each scene with art from that game's cartridge or disc.
You'll see a symbol while it loads, or if the game is missing. A gold
border and a check mark show which goals you've earned.

Play a regular campaign with debug tools off. A check mark appears briefly
as you earn each achievement. Demos, replays, editor playtests and hosted
challenges such as Boss Rush don't count. Rewinding keeps an achievement
you've already earned.

Progress stays on this device, separate from your game slots. On desktop,
include `saves/achievements.txt` if you move your saves. If the checklist
shows a save warning, keep your original file and check whether OpenGGF can
write to the saves folder before you close the game.

## Get Mods

Every download includes Time Attack, Boss Rush and MICA and TALON. You can get the rest
of our mods inside the game:

1. Open **Mods → Discover**.
2. Choose a mod to see what it does and which games it needs, then choose **Get**.
3. Switch it on in **Mods** and choose **Apply**.
4. If it's a game of its own, it now has a card beside your other games. Otherwise,
   start the game it changes.

New mods start switched off. On Android, so do the three that come with the app.
See [installing mods](../../modding/installing-mods.md) for updates, removing mods and
adding your own files. To make one, start with
[our example guide](../../modding/guides/discover-examples.md).

## Update OpenGGF

**On Android,** install the new app over the old one. Your games, settings and saves
stay. Don't uninstall the old app first, because that deletes them.

**On a computer**, a 0.9 release checks GitHub when you start OpenGGF. If
there’s a newer release for your download, the start screen asks before
downloading it. The offer shows counts for bug fixes, performance fixes
and new features when the release lists them. Choose **What’s new** to
read the highlights in English. Use the arrow keys, the
D-pad or the mouse wheel to scroll. **Back** returns to the offer.
**Not now** keeps the version you have. To check again,
open **Extras → OpenGGF updates** and choose **Check now**.

Choose **Download** to get the update. You can carry on playing while it
downloads. Wait for **Update ready** before quitting. Choose **Quit and
install** or quit normally when you’re done. OpenGGF won’t start while the
installer is replacing files. Give it a moment and open it again.
To keep this version, choose **Cancel
update** before you quit.

In **Extras → OpenGGF updates → When OpenGGF starts**, choose whether
OpenGGF asks before downloading, downloads updates automatically or only
checks when you ask. Even with automatic downloads, OpenGGF asks before
changing release lines, as some mods may need updating too.

The updater keeps your settings, saves, installed mods, projects, recordings
and game files in place. Leave the files that came with OpenGGF together,
including `OpenGGF.files` in native downloads. If you use the universal JAR,
keep its name, `OpenGGF-universal.jar`.

If an update fails, close other copies of OpenGGF, check that the folder
is writable and has room for the download, the new game and a backup,
then try **Check now**. After a replacement begins, the previous game files
are in `.openggf-updates/previous` beside the program. If the game won't
open, copy that folder's contents to a fresh folder and follow the steps
below from step 3. Leave your original folder intact until you've checked
your saves.

**Updating by hand** works for older versions, development builds and
installations which can’t update themselves.

1. Close OpenGGF and back up `config.yaml` and the `saves` and `mods` folders.
2. Extract the new version to a new folder.
3. Copy your backups into it. If your old version only has `config.json`, copy that instead.
4. Start the new version. If a game is missing, choose **Locate ROM** on its card.

Keep the old folder until you're happy with the new version.

**If you used `OpenGGF-universal-all-mods.jar`,** we don't make that file any more. Switch to any
download above and copy your files across as usual. OpenGGF remembers which mods you had on:
open **Mods** and choose **Get all** to download them.

- **No internet connection?** Download `OpenGGF-mods.zip` from the
  [releases page](https://github.com/OpenGGF/OpenGGF/releases/latest) on another device,
  then choose **Import** in **Mods**. It has all of those mods in one file.
- **Playing Second Strike or Post Two Ambush?** They aren't finished, so you can't download
  them yet. Keep the old JAR to play them.

## Build from Source

You need Git, JDK 25, Maven, and Python 3 with Pillow.
[Developer setup](../contributing/dev-setup.md#prerequisites) explains how to install them.

```bash
git clone --branch next https://github.com/OpenGGF/OpenGGF.git
cd OpenGGF
tools/testing/install-hooks.sh
python3 tools/testing/maven_queue.py -Dmse=off -Dmaven.test.skip=true package
```

The last command packages without running tests. For development validation,
follow the [testing guide](../contributing/testing.md).

To build the all-mods universal JAR from source, add
`-Puniversal-jar,all-builtin-mods` to the package command. The JAR uses the same
versioned filename shown below.

Put your `.gen`, `.bin` or `.md` cartridge images beside `pom.xml`.
Then run the game.

```bash
java -jar target/OpenGGF-0.9.prerelease-jar-with-dependencies.jar
```

On macOS, add `-XstartOnFirstThread` before `-jar`. The JAR's name follows the version in
`pom.xml`. To include every example mod, add `-Puniversal-jar,all-builtin-mods` to the
`maven_queue.py` command.

This skips the tests. If you're changing the code, follow the
[testing guide](../contributing/testing.md). You can also build the
[Android app](../../../android/README.md#build).

## What Next?

- [Controls](controls.md) -- Keyboard and controller buttons
- [Game Status](game-status.md) -- See what works in each game
- [Configuration](configuration.md) -- Answers to common setup questions
- [Features](../features.md) -- Everything else OpenGGF can do
- [Troubleshooting](troubleshooting.md) -- If something went wrong
