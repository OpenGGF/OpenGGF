# Flappy Tails, a tutorial in nine parts

This course builds **Flappy Tails**, a one-button flying game starring Tails from Sonic 3 & Knuckles. Tails flies on the game's own flight routine through five real zones, with backdrops, pillars, badniks, title cards and music all pulled from your own ROM at runtime. You start from a blank scene, pick your approach in part 1, and finish with the complete [`examples/flappy-tails`](../../../../examples/flappy-tails/README.md) game plus a way to test and film it.

If you have never built an OpenGGF mod before, finish [Make your first game](../../getting-started.md) first. That guide walks you through your first no-ROM standalone starter from an unpacked creator kit so you already know the build loop before you add a ROM.

## Before you start

You need three things to follow along.

- **Java 25 (a JDK) and Python 3** to compile and run the build scripts.
- **Your own locked-on Sonic 3 & Knuckles ROM** (S3K). Nothing from the ROM is stored in the mod jar, because the engine reads the art and music from your copy when the game runs.
- **An unpacked creator kit or an OpenGGF source checkout**, depending on how you want to follow the course.

Code mods run in both the default native engine and the JVM build. Compiling a code mod still needs the Java 25 toolchain.

### Creator kit vs source checkout

The unpacked **creator kit** exports the finished `examples/flappy-tails` project, ready to build, test and play from the kit root.

Run these two commands from the kit folder. When OpenGGF opens, set up your own
Sonic 3 & Knuckles ROM if prompted, choose **Sonic 3 & Knuckles** and look for Tails flying over Angel Island.

```sh
python3 tools/build_project.py examples/flappy-tails
sh ./ggfmod run examples/flappy-tails/target/classes
```

In Windows PowerShell, use

```powershell
py -3 tools/build_project.py examples/flappy-tails
.\ggfmod.ps1 run examples/flappy-tails/target/classes
```

[Run the optional tests](09-tests-and-promo.md) when you start changing the rules.

The step-by-step **part 2 to 5 checkpoints** (`examples/flappy-tails/tutorial/`), the native sample in Path A, and the video capture tool in part 9 live in an **OpenGGF source checkout** (see [Build from source](../../../guide/playing/getting-started.md#option-b-build-from-source)). They also use Maven to compile the engine once. From the repository root, you can play the finished game or any checkpoint directly.

```bash
./launch-flappy-tails.sh
python3 examples/build_example.py flappy-tails/tutorial/part-2-first-scene --run
```

If you have not configured your S3K ROM in `config.yaml` yet, pass `--s3k /absolute/path/to/your/s3k.gen` to `examples/build_example.py` for an isolated test run. After the first build compiles the engine, add `--skip-engine` so rebuilds finish in a few seconds.

**Quick sanity check before coding.** Run the finished game once with the kit or checkout command above. If you see Tails flying through Angel Island on the title screen, your Java setup and S3K ROM are working. If you see a plain blue sky instead, the engine could not find your S3K ROM, so check the path before moving on.

## How to follow and resume

You do not have to read all nine parts in one sitting.

- **Start small (parts 1 and 2).** Pick your approach, then run `tutorial/part-2-first-scene` to get Angel Island's scrolling sky and grass on screen in about eighty lines of Java.
- **Reach a playable game (parts 3 to 5).** Add Tails, port his flight, and cut pillars out of the level. Parts 2 to 5 each have a working checkpoint mod under [`examples/flappy-tails/tutorial`](../../../../examples/flappy-tails/tutorial), so you can jump straight into any chapter or reset if an edit breaks.
- **Turn it into a full release (parts 6 to 9).** From part 6 onwards, the finished [`examples/flappy-tails`](../../../../examples/flappy-tails/README.md) project is the working checkpoint. Once you understand the scene loop from part 2, you can read parts 6 to 9 in order or jump straight to the topic you need.

## Part 1, native game or a scene of your own?

Before writing any code, you face one big choice. OpenGGF gives you two very different ways to build a game out of Sonic 3 & Knuckles, and that choice decides everything that comes next.

**Change the native game.** Your mod runs *inside* a real S3K level. Tails is the engine's own player object, so you get his physics, animation, sounds, collision, death, HUD and rewind for free. Your mod wraps small rules around him, such as a controller that pins him horizontally and moves the pipes, an input filter that blocks left and right, a custom HUD layout and a new starting zone.

**Replace the whole screen with a scene.** Your mod draws every pixel itself, sixty times a second, and no normal level runs. Instead, your code asks the engine to decode the exact ROM pieces you want, including Tails' sprites and animations, zone backdrops with their parallax (background layers scrolling at different speeds), title cards and badniks. You own Tails' movement too, so Flappy Tails ports the ROM's flight routine to keep his exact feel.

| | Native game | Scene |
| --- | --- | --- |
| Tails | The engine's real player, with every ROM behaviour built in | Drawn from ROM art, with movement written in your mod (ported from the ROM) |
| Look | A standard level made of tiles and object sprites | Anything you want to draw, including backdrops, sprites, text and effects |
| Zone art | A mod zone cannot borrow a stock zone's background or parallax, and S3K objects cannot pull ROM art | Any pictured act's backdrop, foreground and title card |
| Menus, results, medals | Overlays drawn on top of a running level | Ordinary full screens |
| Death and retry | Stock death and level reload, unless you intercept them | Instant retries under your control |
| Mod API it teaches | Game-start zones, launch teams, input filters, HUD profiles, objects and rewind | Scenes, ROM art, audio, storage, debug jumps and capture |
| Best for | Changing how the real game plays | Making a different game out of the game's parts |

Neither road is better. A native mod keeps everything that makes the game *the game* and bends its rules. A scene can look and play like anything, at the cost of owning every detail yourself.

- **Try the native road first** in **[Path A, the native game](native.md)** (source checkout). It walks through the maintained `sample-flappy` gallery sample, which flies native Tails through recycling pipes, and shows plainly where that approach stops.
- **Build the full scene game** starting at **[Part 2, a scene of your own](02-first-scene.md)**. That is the path for the rest of this course.

You can read both. Path A is one short page, and part 2 picks up the scene road whichever way you arrive.

## Path B, the scene route

| Part | What you build | Checkpoint |
| --- | --- | --- |
| [2. A scene of your own](02-first-scene.md) | A startup scene with Angel Island's parallax backdrop and a strip of real grass | `tutorial/part-2-first-scene` (checkout) |
| [3. Tails from the ROM](03-tails.md) | Tails and his spinning tails, layered the way the game layers them | `tutorial/part-3-tails` (checkout) |
| [4. Flight](04-flight.md) | `Tails_Move_FlySwim` ported line for line, controlled by one button | `tutorial/part-4-flight` (checkout) |
| [5. Pillars](05-pillars.md) | Pillars cut from the act's ground, a fair seeded course, scoring and a saved best | `tutorial/part-5-pillars` (checkout) |
| [6. The rules](06-rules.md) | A headless `Run` that decides and a scene that presents, plus Sonic's ring rules | `examples/flappy-tails` (kit or checkout) |
| [7. The tour](07-the-tour.md) | Five zones, title cards on ROM timing, and custom words cut from title-card letters | `examples/flappy-tails` (kit or checkout) |
| [8. Screens and polish](08-screens-and-polish.md) | Title attract mode, results, medals, records, screen shake and Super Tails | `examples/flappy-tails` (kit or checkout) |
| [9. Tests, autopilot and the promo](09-tests-and-promo.md) | Plain-Java tests, a look-ahead autopilot and filming the tour | `examples/flappy-tails` (kit or checkout) |

Parts 2 to 5 each share their core classes directly with the finished game. From part 6 onwards, you inspect and tweak `examples/flappy-tails` itself, which works in both the creator kit and a source checkout.

Keep the [mod scene guide](../mod-scenes.md) open alongside this course as your API reference.
