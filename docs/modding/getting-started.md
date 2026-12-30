# Make your first game

[Creator handbook](index.md) · [I just want to install a mod](installing-mods.md)

You'll start a tiny platform game, move the player to a new starting point and play
again. The starter provides the level, the player and the code. **You don't need a
ROM, Maven or any Java experience for this lesson.**

Already set up? [Create the project](#first-project). If you'd prefer to change Sonic 2
without touching code, follow the [music](quickstarts/emerald-hill-music.md) or
[signpost](quickstarts/reskin.md) lesson after setup.

If you have Sonic 3 & Knuckles, [change the opening music in Angel Island](quickstarts/music-pack.md).
You can [preview music and sprite changes](quickstarts/preview.md) before starting the game.
To work from a mod you've seen in Discover, [copy its source from the kit](guides/discover-examples.md).
You can also [change one playable pose](quickstarts/playable-skin.md) or
[add player settings to a mod](settings.md).

## Tools and artifacts

1. Install a **Java 25 JDK** and **Python 3**. The JDK includes `javac`, which turns
   Java files into code the game can run. A player installation of OpenGGF alone
   doesn't include the tools to build a mod.
2. Get **one creator kit**. Download `OpenGGF-creator-kit.zip` from the
   [0.8 release](https://github.com/OpenGGF/OpenGGF/releases/tag/v0.8.20261229.1)
   for the first published API, `0.8.0`.
   For a development build, sign in to GitHub, open [Candidate creator kit](https://github.com/OpenGGF/OpenGGF/actions/workflows/creator-kit.yml)
   and choose a successful build of a revision you trust. Under **Artifacts** download
   `OpenGGF-unpublished-creator-kit`. If the download contains another ZIP, unpack
   that too. [No matching download? Build a kit from source](tools/project-setup.md#build-a-kit-from-source).
3. Unpack it into a folder you can write to, away from your normal game and saves.
   Open a terminal **in the folder containing `ggfmod`, `engine.jar`, `sdk.jar` and
   `tools/`**. Keep that folder open. Run all the commands below from there.

Choose **one** set of commands for your computer. On macOS or Linux, check the tools with

```sh
java -version
javac -version
python3 --version
```

On Windows, open PowerShell and run

```powershell
java -version
javac -version
py -3 --version
```

Both Java commands should report 25 and Python should report 3. If you get a
different version or a command is missing, [fix setup first](troubleshooting.md#before-the-game-opens).

## First project

Create the files once, check your setup, then build and play. Run one line at a
time and stop if it reports an error. **Turn your volume down first.** The sample
sound is a short loop that buzzes.

**macOS or Linux**

```sh
sh ./ggfmod init ../first-game --id first-game --kind standalone --package example.firstgame
python3 tools/build_project.py ../first-game --doctor
python3 tools/build_project.py ../first-game
sh ./ggfmod run ../first-game/target/classes
```

**Windows PowerShell**

```powershell
.\ggfmod.ps1 init ../first-game --id first-game --kind standalone --package example.firstgame
py -3 tools/build_project.py ../first-game --doctor
py -3 tools/build_project.py ../first-game
.\ggfmod.ps1 run ../first-game/target/classes
```

| After this line | What to look for |
| --- | --- |
| 1. `init` | A new `first-game` folder **beside** the kit. The `../` means go up one folder. |
| 2. `--doctor` | `Doctor: pass`. Lines beginning `Limit:` explain what the check leaves for you to test. |
| 3. Build | `Packaged` followed by the path to `first-game-mod.jar`. |
| 4. `run` | An OpenGGF window. The launcher trusts your project's code for this run. Only run projects you trust. |

### Find your game

1. Read the opening notice. Press **Enter** when prompted and choose your language.
2. If you see **No games found yet**, choose **Set up later**. On **Leave setup?**,
   choose **Skip for now**. If **Add your games** appears, press **Escape**.
3. Use **Left** or **Right** to find **Phase 3 Standalone Sample**. That's the
   starter's display name. Ignore the missing ROM cards. Choose **Start** and **New Game**.
4. Look for a small white square near the left edge above a white floor. That's you.
   Try the arrow keys and **Space** to jump. Close the game.

This is a test level. There isn't a finish line, and a moving enemy has no picture
yet. If the square disappears and comes back, you hit it.

### Make one visible change

Open `first-game/src/main/java/example/firstgame/SampleStandaloneModule.java`
in a text editor. Find the line that begins with `.zone`. Change **only** the
`32` after `level,` to `64`. The line should now read

```java
                .zone("SAMPLE PLAINS", new StandaloneGameSpec.Act(0x400, level, 64, 96,
```

Save the file. **Repeat only the last two commands** in your block above. Choose
**New Game** so you see the new start. The square now starts twice as far from the
left edge. The first number sets its horizontal position. The second sets its height.

If nothing moves, check that you edited `SampleStandaloneModule.java` under `src/`.
This starter supplies its starting point when it registers the act, so changing the
similar `start` field in `level.json` alone won't move the player. To undo the change,
put `32` back and build again.

### What to try next

- [Change the jump and replace the buzz with your own music](quickstarts/standalone.md).
  Keep `first-game` and skip the project creation step.
- [Give the player proper art and a double jump](guides/standalone-platformer.md)
  by following a bigger example.
- [Choose another project](index.md#what-you-can-build) or
  [look up a particular change](task-recipes.md).

## Verify and share

Edit files under `src/`. A build recreates `target/classes/` for testing and puts
the file to share in `first-game/target/first-game-mod.jar`. Its name comes from
the project folder. **Rebuild after every edit.** A failed build can leave an older
JAR behind.

Check the latest JAR from the kit folder on macOS or Linux with

```sh
sh ./ggfmod validate ../first-game/target/first-game-mod.jar --warnings error
```

Or in PowerShell with

```powershell
.\ggfmod.ps1 validate ../first-game/target/first-game-mod.jar --warnings error
```

[Read any findings](troubleshooting.md) before sharing. Validation checks the
package. Try the installed JAR in a separate game folder too. Check appearance,
controls, rewind and saving. See [testing](testing.md) for repeatable checks.

**Ready for players?** [Share your mod on the Marketplace](guides/share-your-mod.md).

To give someone the JAR yourself, send it with its engine build and commit, required
games and dependencies, credits, licence, changes and [installation instructions](installing-mods.md).
Keep your own ROMs, extracted stock assets, paths, settings, trust records and saves out.

### Choosing a licence

The engine is GPL-3.0-only. The [OpenGGF Mod Exception](../../LICENSES/OpenGGF-Mod-Exception.txt)
lets you choose the terms for a mod that calls, implements or extends engine types.
It doesn't cover copying engine code. `ggfmod init` adds no licence to your project.
Its output is [MIT-0](../../LICENSES/MIT-0.txt). Keep the `LICENSE` notice with
any parts you reuse from the MIT example mods. Check the terms for each asset too.

## More ways to work

### Optional local paths

If you build for several games, [save your kit and media paths](tools/project-setup.md#optional-local-paths)
in `ggfmod.local.json`. The same page explains [the two launch commands](tools/project-setup.md#choose-where-to-keep-settings)
and the setup checks.

### Advanced Maven workflow

Use the [Maven build](tools/project-setup.md#advanced-maven-workflow) for projects
with custom plugins. For the starter above the portable build is enough.

### Open the API reference

Extract `api-docs.jar` into its own directory. Open the extracted `index.html`.
It describes the API in this kit. [See the extraction command and kit contents](tools/project-setup.md#inside-the-kit).

## Updating an older project

Keep `engine.jar`, `sdk.jar` and `mod-testkit.jar` from one build. Look up
`apiVersion`, `apiStatus` and `sourceCommit` in `creator-kit.json`. If you
used the 0.7.0 candidate, rebuild with the 0.8 kit, update `engineApiRange`
to `">=0.8.0 <0.9.0"` and test your new JAR in the matching engine.
The two common import changes below apply to older projects only.

## Game contract import migration

Replace `import com.openggf.data.Game;` with `import com.openggf.game.Game;`.
The class now lives beside `GameModule` and `ModGame`. Its methods, exceptions and
behaviour are unchanged. There is no forwarding class.

Rebuild mods, donors and callers together. The superclass of `ModGame` and the
return types in compiled factories and getters changed. Even inferred types and
`StandaloneGameSpec` callers can be affected. The loader can't identify every old
binary by its `0.7.0` version range. See the [compatibility decision](../architecture/mod-api-compatibility.md#game-contract-candidate-migration)
and [standalone guidance](standalone-games.md).

## Player-art provider import migration

In mods and donor implementations, replace these imports

```java
import com.openggf.data.PlayerSpriteArtProvider;
import com.openggf.data.SpindashDustArtProvider;
```

with their current equivalents.

```java
import com.openggf.sprites.art.PlayerSpriteArtProvider;
import com.openggf.sprites.art.SpindashDustArtProvider;
```

Rebuild every caller, including donor factories. The compiled interface names and
return types changed even for candidates with the same `engineApiRange`. There are
no forwarding interfaces. Provider methods, default palettes and the `Palette` and
`SpriteArtSet` models are unchanged. [Read the migration notes](../architecture/mod-api-compatibility.md#player-art-provider-candidate-migration).
