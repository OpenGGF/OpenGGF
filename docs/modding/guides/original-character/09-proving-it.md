# Part 9, proving it

*[MICA and TALON tutorial](README.md), part 9 of 9. Checkpoint is the finished [MICA and TALON example](../../../../examples/mica-and-talon/README.md).*

| You build | You learn | Checkpoint |
| --- | --- | --- |
| Concrete proof that your character works on every screen you replaced | Stock-vs-mod lockstep captures, creator-kit and Python checks, surface verification and filming | `examples/mica-and-talon` |

A sprite that looks spotless in an image viewer can still break inside the real game with a shifted hotspot, a misbound palette row or an animation frame that never triggers. Real proof comes from the engine's own pixels and automated checks. This final part walks through each check, how to run it and what it genuinely proves.

## Steps

### 1. Capture stock and mod in lockstep (source checkout)

The fastest way to catch visual bugs is placing the stock game and your mod side by side on the exact same frame from the exact same controller input. Because MICA runs on Sonic's exact physics, both runs follow the exact same trajectory, so every single pixel difference comes from your art.

From the root of an **OpenGGF source checkout**, build `target/mica-and-talon/mica-and-talon.jar` with `python3 examples/mica-and-talon/build.py`, author a short input log, and capture it twice (once stock and once modded).

```bash
python3 tools/testing/maven_queue.py exec:java "-Dexec.mainClass=com.openggf.tools.InputLogAuthorTool" \
  "-Dexec.args=--inline '30 -; 240 R; 660 -' --out target/capture/sign.txt"

for run in stock mod; do
  extra=""; main=sonic
  [ "$run" = mod ] && extra="--mod target/mica-and-talon/mica-and-talon.jar" && main=mica-and-talon:mica
  python3 tools/testing/maven_queue.py exec:java "-Dexec.mainClass=com.openggf.tools.GameplayCaptureTool" \
    "-Dexec.args=--game s2 --zone ehz --act 1 --x 9900 --y 400 --main $main $extra \
      --input target/capture/sign.txt --out-dir target/capture/sign-$run"
done
```

Each capture writes numbered PNG frames, a `state.csv` recording player coordinates and state every tick, and an MP4 video whenever `ffmpeg` is available on your `PATH`. Put the same frame from `sign-stock` and `sign-mod` next to each other. Every comparison screenshot in this course was made this way.

![Result of a lockstep capture showing the Sonic 2 lives counter stock on the left and modded on the right.](images/hud-lives-s2.png)

**How you know it worked.** The player positions in both `state.csv` files match, and the PNGs differ only where your art replaces Sonic. Note that presentation animations can settle a few frames apart (for instance, a Sonic 2 signpost can land slightly earlier or later), so compare the frame where each screen finishes settling.

<details>
<summary>Capturing title screens and running display-free on Linux</summary>

Add `--title-screen --interactive-pacing` to boot from the game's real title screen with menu timing. Add `--sidekick mica-and-talon:talon` (or `tails`) to show the partner on the Sonic 2 title screen or in-level. On Linux with no window attached, `maven_queue.py` already strips display variables and enables `-Dopenggf.headless.gl=surfaceless-egl`. If you invoke Java directly, prefix with `env -u DISPLAY -u WAYLAND_DISPLAY` and pass `-Dopenggf.headless.gl=surfaceless-egl`. See the [gameplay capture skill](../../../../.agents/skills/gameplay-capture/SKILL.md) for every flag, including `--emeralds`, `--rings` and `--stills`.

</details>

### 2. Run the automated checks

Choose the commands that match your setup.

**From an unpacked creator kit root**, validate and run the exported project's integration test with `mod-testkit.jar` (see [Testing a mod](../../testing.md) for adding your own `ModTestKit` tests).

```bash
python3 tools/build_project.py examples/mica-and-talon --doctor --test --testkit mod-testkit.jar
python3 tools/build_project.py examples/mica-and-talon --test --testkit mod-testkit.jar
```

**From an OpenGGF source checkout root**, run the Python art, slope, scale, palette, glow and title checks (no ROMs required), then rebuild and validate the mod jar.

```bash
python3 -m unittest discover -s tools/modding -p 'test_playable_art_*.py'
python3 -m unittest tools/modding/test_mica_gilded_sync.py tools/modding/test_talon_solar_sync.py \
  tools/modding/test_title_art.py tools/modding/test_powered_inventory.py tools/modding/test_powered_character_glow.py
python3 examples/mica-and-talon/production/powered_palettes.py --check
python3 tools/modding/playable_art/style_audit.py examples/mica-and-talon/production/style-audit.json --check
python3 examples/mica-and-talon/build.py
```

**How you know it worked.** Every unittest run ends with `OK`, the `--check` scripts exit with status `0`, and `build.py` finishes with `Validation passed` and `Built target/mica-and-talon/mica-and-talon.jar`.

**If something goes wrong.** If a Python test raises `SkipTest` mentioning Pillow, install Pillow (`pip install pillow`) for your Python 3 environment and re-run. If `build_project.py --test` fails in `--doctor`, check that `mod-testkit.jar` came from the exact same creator kit as `engine.jar` and `sdk.jar`.

### 3. Capture every surface

Check every screen your mod replaces rather than assuming a clean build means every frame looks right. Pair `GameplayCaptureTool` (in a source checkout) with quick live playtests across your checklist of surfaces.

| Surface | How to check it | What to inspect |
| --- | --- | --- |
| Title screens | `GameplayCaptureTool` with `--game s1`, `s2` or `s3k` plus `--title-screen --interactive-pacing` (and `--sidekick mica-and-talon:talon` for S2) | Emblem masking, ring aperture clearing, timing and title music |
| Gameplay, HUD, 1-up and signposts | Lockstep capture from step 1 across S1, S2 and S3K (`--zone ghz`, `ehz`, `aiz`) | Hotspots, ground contact, HUD letters, signpost backing and palette isolation |
| Powered forms and strikes | `GameplayCaptureTool` with `--rings 70 --emeralds 1111111` (or `3333333` for Hyper) as in [part 7](07-powered-forms.md) | Fade flash, cycle colours, powered sheet poses and particles |
| Duo flight and carry | `GameplayCaptureTool` with `--sidekick mica-and-talon:talon` and a two-player input script (step 5 below) | 28-pixel hand-to-shoe contact across every wingbeat |
| Special stages, snowboard, Competition, slots, continue and endings | Live playtest in each game (or Level Select in S2/S3K) with MICA and TALON enabled | Flipped orientation lighting, palette isolation, seat ownership and native vehicle/text preservation |

### 4. Re-check sizing and missing poses

Whenever you add a new animation family or touch up existing frames, run two quick sanity checks before calling it done.

- Run the pixel-area size check from [part 3](03-drawing-in-style.md#5-run-the-size-check) across the whole new family, because checking individual frames by eye can still miss an entire animation drawn 15% too small.
- Re-assemble your sheet (`assemble.py` and the checks in [part 4](04-full-sheet.md#6-find-what-is-missing-with-the-coverage-audit)) and check in-game that none of your new poses silently fall back to `WAIT`.

### 5. Film it

The same `GameplayCaptureTool` turns any longer input script into crisp 60 fps MP4 footage. Here is how to film TALON flying up to pick MICA up in Angel Island from a source checkout.

```bash
python3 tools/testing/maven_queue.py exec:java "-Dexec.mainClass=com.openggf.tools.InputLogAuthorTool" \
  "-Dexec.args=--inline '30 -; 22 - / R; 1 - / A; 2 -; 1 - / A; repeat 15 { 8 -; 1 - / A }; 120 -' --out target/capture/carry.txt"
python3 tools/testing/maven_queue.py exec:java "-Dexec.mainClass=com.openggf.tools.GameplayCaptureTool" \
  "-Dexec.args=--game s3k --zone aiz --act 1 --x 6040 --y 1040 --main mica-and-talon:mica \
    --sidekick mica-and-talon:talon --mod target/mica-and-talon/mica-and-talon.jar \
    --input target/capture/carry.txt --out-dir target/capture/carry"
```

Inside the input script, `/` separates player 1's inputs from player 2's, so player 2 walks TALON over, jumps into flight and carries MICA. Read the [input authoring skill](../../../../.agents/skills/bk2-input-authoring/SKILL.md) for the full script syntax. Always review motion from the 60 fps MP4 or full-rate frames rather than a low-framerate GIF, which can drop blinking frames or mangle translucent after-images.

## What each kind of evidence actually proves

Be clear about what your checks cover whenever you share results or release a mod.

| Evidence | What it proves | What it does not prove |
| --- | --- | --- |
| A passing build and `ggfmod validate` | The jar structure, manifest and `.ggfp` sheets load cleanly | That any screen looks right visually |
| A positioned gameplay capture | Your art, physics and palette at that spot and moment | That a player can reach that spot from the title screen |
| A live or isolated surface check | That screen's art, mask and palette render cleanly | That the campaign trigger leading into it works end to end |
| Sheet assembly and Python checks | Every required pose binds cleanly within tile and slope rules | That the drawings look great artistically |
| A title-first capture | One real launch route starting from the title screen | Other acts, characters or branches |

MICA and TALON's own checks are positioned and surface-level proofs, not full title-to-ending route certifications.

## Where to go next

- **Start your own character.** In an unpacked creator kit, run `sh ./ggfmod init /absolute/path/my-character --id my-character --kind character --package example.mychar` (or copy `examples/mica-and-talon/tutorial/part-2-first-playable` in a source checkout), swap in your mod ID and four starter animations, and work through parts 3 to 8 at your own pace.
- **Keep the API contract close.** Bookmark the [character reference](../../characters.md) for every presentation slot, animation key and super-form rule.
- **Want to build a whole custom mini-game instead?** Follow [Flappy Tails, a tutorial in nine parts](../flappy-tails/README.md) and the [mod scenes guide](../mod-scenes.md).

Back to the **[course overview](README.md)**.
