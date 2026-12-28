# Your first mod in 30 minutes

Build Sweet Spot, a one-button timing game. A white marker slides along a rail.
Tap Jump when it crosses the gold strip. Do it three times in a row to win.
Each hit makes the next pass faster. A miss resets the streak.

This desktop lesson targets the published Mod API 0.8.0. It opens a scene before
the Sonic 2 title. You need your own supported Sonic 2 cartridge image, even
though you draw the whole game yourself. Nothing from the cartridge goes in
your mod.

You need a little Java. [Set up the kit](../getting-started.md#tools-and-artifacts)
if this is your first project.

## Minutes 0–5 — Check your kit

Unpack the Creator Kit for your build into a writable folder. Open a
terminal there.
Keep this separate from your usual game and saves. A development launch runs
your Java code with your user's permissions.

Use these commands on Linux or macOS. In Windows PowerShell, replace
`sh ./ggfmod` with `.\ggfmod.ps1` and `python3` with `py -3` throughout.

```sh
java -version
javac -version
python3 --version
```

Both Java tools should report 25. Python should report 3. Check that you see
`ggfmod`, `tools/`, `engine.jar` and `sdk.jar` in this folder. The
`apiVersion` in `creator-kit.json` should be `0.8.0`.

## Minutes 5–10 — Open the starter

Run these from the kit folder. Use a new project directory.

```sh
sh ./ggfmod init ../sweet-spot --id sweet-spot --package example.sweet --kind scene
python3 tools/build_project.py ../sweet-spot
sh ./ggfmod run ../sweet-spot/target/classes
```

The first line creates `sweet-spot` beside the kit. The second produces
`target/classes` and a JAR inside that project. The last opens OpenGGF.
Complete setup if prompted. Choose **Locate a game** for your Sonic 2 image.
If you see the game list, select Sonic 2 and start it.

Look for **MY SCENE** and a rising number. Close the game window.

Open `../sweet-spot/src/main/java/example/sweet/SceneMod.java`. Its
`register` method tells the host to create a fresh `StarterScene` on launch.
Leave that file and the generated manifest alone.

## Minutes 10–15 — Give the game its words

Replace the contents of
`../sweet-spot/src/main/resources/i18n/source/mod.arb` with this JSON.
Each message has a matching description for translators. The `@@locale`
line says these messages are in English.

```json
{
  "@@locale": "en",
  "mod.name": "Sweet Spot",
  "@mod.name": {"description": "Name in the mod manager."},
  "mod.description": "Stop the marker in the gold strip three times.",
  "@mod.description": {"description": "Summary in the mod manager."},
  "play.aim": "Stop on gold",
  "@play.aim": {"description": "Goal above the rail."},
  "play.win": "Three hits! Tap to replay",
  "@play.win": {"description": "Shown after the third hit."},
  "play.exit": "Start opens the game list",
  "@play.exit": {"description": "Start is the controller button."}
}
```

You should have five messages and five descriptions. The counter still
uses the old message. Finish the next step before building again.

## Minutes 15–25 — Make the rail move

The scene needs three numbers. `offset` measures how far the marker is
from the centre. A negative value puts it on the left. `direction` is 1
for right and −1 for left. `hits` counts your streak.

Replace all of `../sweet-spot/src/main/java/example/sweet/StarterScene.java`.

```java
package example.sweet;

import com.openggf.mods.scene.ModScene;
import com.openggf.mods.scene.SceneButtons;
import com.openggf.mods.scene.SceneCanvas;
import com.openggf.mods.scene.SceneContext;

public final class StarterScene implements ModScene {
    private int offset;
    private int direction;
    private int hits;

    @Override
    public void enter(SceneContext ctx) {
        reset();
    }

    private void reset() {
        offset = -120;
        direction = 1;
        hits = 0;
    }

    @Override
    public void update(SceneContext ctx) {
        if (ctx.buttonPressed(SceneButtons.START)) {
            ctx.exitToMasterTitle();
            return;
        }
        if (ctx.buttonPressed(SceneButtons.ACTIONS)) {
            if (hits == 3 || Math.abs(offset) > 16) {
                reset();
            } else {
                hits++;
                if (hits < 3) {
                    offset = -120;
                    direction = 1;
                }
            }
            return;
        }
        if (hits == 3) return;

        offset += direction * (2 + hits);
        if (offset >= 120 || offset <= -120) direction = -direction;
    }

    @Override
    public void draw(SceneContext ctx, SceneCanvas canvas) {
        int mid = ctx.width() / 2;
        canvas.clear(0x102039);
        String title = ctx.messages().text(hits == 3 ? "play.win" : "play.aim");
        String exit = ctx.messages().text("play.exit");
        canvas.text(title, mid - canvas.textWidth(title) / 2, 40, 0xFFFFFFFF);
        canvas.fill(mid - 124, 108, 249, 8, 0xFF4C658A);
        canvas.fill(mid - 16, 102, 33, 20, 0xFFFFC83D);
        canvas.fill(mid + offset - 2, 96, 5, 32, 0xFFFFFFFF);
        for (int i = 0; i < 3; i++) {
            canvas.fill(mid - 26 + 20 * i, 146, 12, 12,
                    i < hits ? 0xFF62EABB : 0xFF4C658A);
        }
        canvas.text(exit, mid - canvas.textWidth(exit) / 2, 190, 0xFFFFFFFF);
    }
}
```

The host calls `update` to advance play. A press checks the last marker
position before it moves. `buttonPressed` fires once when you press a button,
so holding Jump won’t score twice. `ACTIONS` accepts A, B or C.

The 33 gold pixels run from −16 to +16, inclusive.
The centre of the marker decides the hit. Its speed rises from two to three
to four pixels per tick. All three divide the 240-pixel trip exactly.

`draw` reads those fields. It never changes them. The host can redraw the
same moment twice without giving you another turn. Using the middle of the
current screen keeps the rail centred in widescreen too.

## Minutes 25–30 — Prove the result

Run all three lines from the kit folder. Stop on any error.

```sh
python3 tools/build_project.py ../sweet-spot
sh ./ggfmod validate ../sweet-spot/target/sweet-spot-mod.jar --warnings error
sh ./ggfmod run ../sweet-spot/target/classes
```

1. Check that validation succeeds. If asked, start Sonic 2. Expect a navy screen,
   a gold strip and three empty squares. The marker should reverse at both ends.
2. Press Jump (Space on the standard keyboard layout) as the marker crosses
   gold. Keep holding it through the next pass. Just one square should light
   up. Release Jump when the marker is well outside the gold strip.
3. Press Jump again while outside the strip. The lights go out. Make three
   hits in a row. The marker stops and **Three hits! Tap to replay** appears.
   Tap once to start a new round.
4. Press Start (Enter) to return to the game list. Close the window.

To try the packaged mod, close the development window and
[install the JAR](../installing-mods.md#install-a-local-jar) in a separate
desktop installation with Sonic 2 configured. In **Mods**, select Sweet Spot.
Check that it's your JAR and choose **Trust and enable**, then **Apply**.
Start Sonic 2 and repeat the round. Press Start to return to the game list.
Disable the mod, apply again and start Sonic 2. The normal title should return.

## Three common mistakes

- **The shell can't find the launcher.** Run commands from the kit folder.
  The project lives one directory up and beside it.
- **The counter still appears.** Edit the file under `src/main/java`. Close
  the old window, rebuild successfully and launch the new classes directory.
- **Another scene opens.** Every enabled playable mod has its own card on the
  games shelf. Go back to the title and start Sweet Spot's card.
