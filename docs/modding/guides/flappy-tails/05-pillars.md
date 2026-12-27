# Part 5, pillars

*[Flappy Tails tutorial](README.md), scene path. Source-checkout checkpoint at [`tutorial/part-5-pillars`](../../../../examples/flappy-tails/tutorial/part-5-pillars).*

This part turns your flying sandbox into a real game. Pillars cut from Angel Island's own ground slide in from the right, passing a pair adds a point, touching a pillar or the grass ends the flight, and your best score saves to disk. That is the whole core of Flappy Bird in about 150 lines of scene code plus three classes shared directly with the finished game, [`ZoneArt`](../../../../examples/flappy-tails/src/main/java/flappytails/ZoneArt.java), [`Zone`](../../../../examples/flappy-tails/src/main/java/flappytails/Zone.java) and [`Course`](../../../../examples/flappy-tails/src/main/java/flappytails/Course.java).

## Play the checkpoint first

From the repository root, launch part 5 and fly through a few gaps.

```bash
python3 examples/build_example.py flappy-tails/tutorial/part-5-pillars --run --skip-engine
```

Choose **Sonic 3 & Knuckles**, then press **A**, **B**, **C**, **Space** or click to start flying.

**How you know it worked.** Grass-topped pillars cut from Angel Island slide across the screen. Clearing a pillar plays the Blue Sphere ding and increments the centred score. Crashing shows Tails' hurt pose for a second and a half before resetting, and `BEST` in the top-right corner updates and persists across restarts.

**If something goes wrong.** If you see plain green rectangles instead of leafy pillars, OpenGGF could not load your S3K ROM (pass `--s3k /absolute/path/to/your/s3k.gen`). If you see `BEST NOT SAVED - RETRYING` on screen, storage could not write `best.txt` yet, so check folder permissions under `saves/mods/flappy-tails-part5/`.

## Cutting a pillar from the ground

Flappy Bird's green pipes would clash with Angel Island, and an S3K patch cannot ship Sega's art anyway. Instead, `ZoneArt` builds a pillar out of the act itself using the same two ROM calls from part 2.

1. **Find a flat stretch of floor.** Among the stages returned by `levelStages`, pick the one whose floor varies least, then find the first pillar-wide window where the floor is completely flat.
2. **Cut its surface and its body.** Just beneath a floor's surface sits solid wall texture. Cutting a 48-pixel-wide patch 48 rows below the floor grabs the zone's interior tiles, such as Angel Island's leaves, Hydrocity's bricks or Launch Base's girders. Cutting from 12 rows above the floor grabs the surface edge itself, such as grass, a railing or a ledge.
3. **Stack and shade them.** Put the surface on top and repeat the interior texture beneath to 256 rows tall so a pillar's bottom never shows. Darken the outer two columns on each side slightly so the column looks rounded.

A **bottom** pillar draws that sprite with its surface line at the gap's lower edge. A **top** pillar draws the exact same sprite flipped upside down (`withFlipY(true)`), putting the grass edge along the gap's upper edge.

```java
canvas.draw(art.pillar, x, gate.bottom() - 12, SceneDraw.plain());
canvas.draw(art.pillar, x, gate.top() + 12 - ZoneArt.PILLAR_HEIGHT, SceneDraw.plain().withFlipY(true));
```

Because `ZoneArt` only asks where an act's floor is, the same method works for every act the engine can picture with zero hand-drawn art. Part 7 walks through all five zones side by side.

The ground strip comes from the same floor stages. Because some stages contain waterfalls or machinery, each `Zone` names a stage and column range picked by eye (`Zone.Cut`). Angel Island's two acts also specify a pillar cut, since their flattest floors sit inside hollow trees whose dark background walls would come along above the grass. Every other act uses its flattest floor automatically. Unlike part 2, `ZoneArt` mirrors the ground strip into one seamless image once during `enter`, so `draw` simply tiles it without flipping every second copy.

## A course that is always fair

`Course` lays out pillar gates along an endless horizontal track. Gate `n` always sits at a position determined purely by `n`, spaced 176 pixels apart, with 640 pixels of open sky after every tenth gate (part 7 uses that breather for the next zone's title card). Gap heights come from one seeded random generator (`SnapshotRandom`) read in gate order, so the same seed always builds the exact same course.

The key fairness rule limits how far each gap can jump from the previous one. Part 4 showed that Tails climbs at most about one pixel a frame, and a flap that rescues him from one pillar's floor keeps lifting him for half a second. Each gap's centre therefore shifts by at most two-fifths of the frames between gates (capped at 40 pixels) either up or down.

```java
int frames = SPACING * 256 / zone.speed();
int maxRise = Math.min(40, frames * 2 / 5);
int maxDrop = maxRise;
```

An early version allowed bigger drops than climbs on the assumption that falling is easy. Testing with the autopilot (part 9) proved that wrong. After flapping to clear a low pillar, Tails was still rising when he reached the roof of the next one. Making rises and drops share one limit fixed it, and `CourseTest` now verifies reachability over many seeds.

To keep memory small, `Course` generates gates just before they enter the right edge of the screen and drops them once they scroll off the left. The scene builds one immutable `Zone.Tour` holding all zone and later-lap settings and hands it to `Course`. Because `Course` and `Zone` are exact copies of the finished game's files, this checkpoint already shares the same course rules while keeping its own simpler scene and scoring loop.

## Scoring and crashing

Tails' hitbox comes from the ROM's player touch box (`Touch_NoInstaShield`), extending 8 pixels left and right of his centre and `y_radius - 3` (12 pixels) above and below. A gate scores as soon as its midpoint passes Tails' centre, playing `sfx_BlueSphere` (the special stage's chime). Tails crashes if his touch box overlaps a pillar outside the gap or if his feet touch the ground.

```java
if (!gate.passed && gate.x + ZoneArt.PILLAR_WIDTH / 2 < x) {
    gate.passed = true;
    score++;
    ctx.audio().playSfx(SFX_GATE);
}
if (x + HALF_WIDTH > gate.x && x - HALF_WIDTH < gate.right()
        && (y - HALF_HEIGHT < gate.top() || y + HALF_HEIGHT > gate.bottom())) crash = true;
```

## Saving the best score safely

`ctx.storage()` stores small text files for your mod under `saves/mods/<mod id>/`. Part 5 saves your best score in `best.txt`, while guarding against two easy bugs.

- **Never clobber a damaged or unreadable file.** When `loadBest` sees that `best.txt` exists on disk but cannot parse it as a nonnegative integer, it leaves the file untouched, shows `EXISTING BEST PRESERVED` on screen and disables automatic overwrites for this session.
- **Retry if a write fails.** Updating `best` in memory sets `bestDirty = true` and calls `saveBest`. If storage throws or returns `false`, `bestDirty` stays set, the scene shows `BEST NOT SAVED - RETRYING`, retries once a second while running, and tries one last time in `exit`.

```java
if (score > best) {
    best = score;          // kept for this visit even if storage is unavailable
    bestDirty = true;
    saveBest(ctx);         // bestDirty stays true if storage.write fails
}
```

Open [`examples/flappy-tails/tutorial/part-5-pillars/src/main/java/flappytails/FlappyScene.java`](../../../../examples/flappy-tails/tutorial/part-5-pillars/src/main/java/flappytails/FlappyScene.java) to see `loadBest` and `saveBest` in full.

## Try changing it

Edit part 5's source and re-run with `--skip-engine`.

- Seed the course with `ticks` when the first flap happens so every flight lays out a fresh course.
- Widen `PILLAR_WIDTH` in `ZoneArt.java` to `64`, or cut the wall texture from deeper underground (`BODY_DEPTH`).
- Narrow `Zone.tour()`'s first gap from `100` to `72`, then try `60`. The autopilot from part 9 can still thread `60`, and part 9 explains why "possible for a bot" is not the same as "fun for a person".

You now have a complete playable game. From part 6 onwards, the course switches to the finished game and walks through how it grows into a five-zone release.

Next up is **[Part 6, the rules](06-rules.md)**.
