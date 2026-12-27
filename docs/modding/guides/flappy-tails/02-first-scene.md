# Part 2, a scene of your own

*[Flappy Tails tutorial](README.md), scene path. Source-checkout checkpoint at [`tutorial/part-2-first-scene`](../../../../examples/flappy-tails/tutorial/part-2-first-scene).*

By the end of this part, picking Sonic 3 & Knuckles opens your own screen instead of the stock title. Angel Island's sky and sea scroll past with the zone's real parallax, a strip of grass cut straight from the level rolls along the bottom, and Angel Island's music plays. It takes about eighty lines of Java and zero image files.

## Run the checkpoint first

From the root of an OpenGGF source checkout, build and launch part 2 before reading the code.

```bash
python3 examples/build_example.py flappy-tails/tutorial/part-2-first-scene --run
```

If you have not configured your S3K ROM in `config.yaml` yet, pass `--s3k /absolute/path/to/your/s3k.gen` at the end of that command. The first build compiles the engine through the Maven queue, which takes a couple of minutes. On later rebuilds, add `--skip-engine` so it finishes in seconds.

*(Using an unpacked creator kit without a source checkout? The `tutorial/` checkpoints are checkout-only. You can still follow every explanation here and compare it against `examples/flappy-tails/src/main/java/flappytails/FlappyScene.java` in your kit, building with `python3 tools/build_project.py examples/flappy-tails --run --s3k /absolute/path/to/your/s3k.gen`.)*

When the engine opens, choose **Sonic 3 & Knuckles**.

**How you know it worked.** The terminal prints `Built .../part-2-first-scene.jar`, Angel Island's sky, clouds and ocean scroll smoothly with `FLAPPY TAILS` centred near the top, green grass rolls along the bottom, and Angel Island Act 1's theme plays. Hold **Escape** to return to the master title.

**If something goes wrong.** If you see a flat blue screen with a solid green bar at the bottom, your scene loaded fine, but OpenGGF could not read your S3K ROM. Check your `s3k` path in `config.yaml` or re-run with `--s3k /absolute/path/to/your/s3k.gen`.

## The manifest and the entry point

Every mod jar includes a **manifest**, a short YAML file that tells OpenGGF what your mod is called, which game it targets, and which Java class starts it. Flappy Tails is a `patch` on `s3k`.

```yaml
# src/main/resources/META-INF/openggf-mod.yaml
formatVersion: 1
id: flappy-tails-part2
name: Flappy Tails tutorial, part 2
version: 0.2.0
authors: [OpenGGF contributors]
description: A scrolling view of Angel Island.
engineApiRange: ">=0.8.0 <0.9.0"
type: patch
baseGame: s3k
entrypoint: flappytails.FlappyTailsMod
dependencies: []
audioOverrides: {}
artOverrides: {}
```

The entry point class implements `GgfMod`. It does just two things, asking for the wider 400-pixel 16:9 display (so the player can see further ahead) and registering `FlappyScene` as the startup scene. The engine switches the display width for your session and restores the player's own setting when they return to the master title.

```java
public final class FlappyTailsMod implements GgfMod {
    @Override
    public void register(ModContext context) {
        context.requireDisplayWidth(400);
        context.registerStartupScene(FlappyScene::new);
    }
}
```

This file never needs another edit. The finished game uses the exact same entry point. Each checkpoint manifest gives itself a distinct `id`, such as `flappy-tails-part2`, so you can install checkpoints alongside the finished game without clashes.

## The scene's four methods

A `ModScene` revolves around four callbacks, `enter` (runs once when the scene opens), `update` (runs sixty times a second, one **tick** per step), `draw` (runs whenever the engine paints a frame) and `exit` (runs once when the scene closes).

One rule shapes the whole course. **Change game state only inside `update`.** The engine may skip or repeat `draw`, so `draw` should only read your fields and paint them. Here, `update` advances the tick counter and scroll distance, and `draw` paints from those numbers.

```java
@Override public void update(SceneContext ctx) {
    ticks++;
    scroll += SPEED;          // two pixels a frame
}
```

## A zone's background, with its parallax

`ctx.art().rom()` gives your scene access to the running game's ROM art. For any act that OpenGGF knows how to picture, `zoneBackdrop(zone, act)` returns the background split into horizontal bands, each carrying the scroll speed from the stock game. Angel Island Act 1 is zone `0`, act `0`.

```java
SceneRomArt rom = ctx.art().rom();
if (rom != null && rom.hasZonePictures(0, 0)) {
    backdrop = rom.zoneBackdrop(0, 0);
}
```

In `draw`, `drawBackdrop(backdrop, top, scrollX, ticks)` draws the rows starting at `top`, scrolling every band at its own depth (clouds drift on their own too).

```java
canvas.drawBackdrop(backdrop, BACKDROP_TOP, scroll, ticks);
```

`BACKDROP_TOP` (`220`) was picked by eye so the ocean horizon sits low and the jungle peeks out right behind the grass. Always check `rom` and `backdrop` for `null` so your scene still renders cleanly (here, a plain blue sky) if a ROM is missing or an act has no pictures.

## The ground, cut from the level

Flappy Bird needs a scrolling floor under everything. Instead of drawing one from scratch, this scene cuts a slice of Angel Island's own floor with two calls.

1. `levelStages(zone, act, width, headroom, maxRise)` scans the level and returns flat-enough stretches of floor at least `width` pixels wide, with `headroom` pixels clear above them and rising at most `maxRise` pixels. Each stage can report the exact floor height at any column.
2. `levelForeground(zone, act, x, y, width, height)` renders a rectangle of the act's foreground tiles with transparent sky behind them.

```java
List<SceneLevelStage> stages = rom.levelStages(0, 0, 400, 96, 8);
SceneLevelStage stage = stages.get(0);
int x = stage.x() + 150;                       // past a waterfall at the stage's left end
int floor = stage.floorAt(x + 125);
ground = rom.levelForeground(0, 0, x, floor - 12, 250, 48);
```

Starting 12 rows above the floor keeps the blades of grass on top, and 48 rows of height keeps plenty of earth beneath. The `+ 150` offset is there because the first time this ran, a waterfall poured right through the strip. Real levels contain waterfalls, loops and scenery, so always look at what you cut.

To scroll the strip forever with no visible seam, draw copies side by side and flip every second copy horizontally (`withFlipX`). A strip and its mirror image meet at the exact same column of pixels, so the join disappears.

```java
for (int i = 0, x = -offset; x < width; i++, x += tile) {
    canvas.draw(ground, x, GROUND_Y - 12, SceneDraw.plain().withFlipX(i % 2 == 1));
}
```

## Music

`ctx.audio()` plays the running game's music and sound effects using the driver IDs from the disassembly's `sonic3k.constants.asm`. Angel Island Act 1 (`mus_AIZ1`) is `0x01`.

```java
ctx.audio().playMusic(MUSIC_AIZ1);
```

## Try changing it

Open [`examples/flappy-tails/tutorial/part-2-first-scene/src/main/java/flappytails/FlappyScene.java`](../../../../examples/flappy-tails/tutorial/part-2-first-scene/src/main/java/flappytails/FlappyScene.java), make a quick edit and re-run with `--skip-engine`.

- Change `BACKDROP_TOP` to `0`, then to `400`. The backdrop is one tall picture and you are sliding the camera window up and down it.
- Swap `(0, 0)` for Hydrocity (`1, 0`, music `0x03`) or Sky Sanctuary (`10, 0`, music `0x15`).
- Set `SPEED` to `6`. Every parallax layer speeds up in proportion automatically.

Next up is **[Part 3, Tails from the ROM](03-tails.md)**, where Tails hovers over this scrolling island.
