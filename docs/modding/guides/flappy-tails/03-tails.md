# Part 3, Tails from the ROM

*[Flappy Tails tutorial](README.md), scene path. Source-checkout checkpoint at [`tutorial/part-3-tails`](../../../../examples/flappy-tails/tutorial/part-3-tails).*

By the end of this part, Tails hovers over Angel Island with his tails spinning behind him. His body comes from the ROM's character art and animation scripts, and his spinning tails come from the separate tails art, layered in the same order the real game draws them. All of the new code lives in one class, [`TailsArt`](../../../../examples/flappy-tails/src/main/java/flappytails/TailsArt.java), which is identical to the version in the finished game.

## Run the checkpoint first

From the repository root, launch part 3 (add `--s3k /absolute/path/to/your/s3k.gen` if your ROM is not in `config.yaml`).

```bash
python3 examples/build_example.py flappy-tails/tutorial/part-3-tails --run --skip-engine
```

Choose **Sonic 3 & Knuckles** when the engine opens.

**How you know it worked.** Tails floats gently up and down near the left third of the scrolling Angel Island screen, with his twin tails whirring behind his body.

**If something goes wrong.** If you see an orange rectangle bobbing in Tails' place, `TailsArt.load(rom)` returned `null` because the S3K ROM was not loaded. Check your `--s3k` path or `config.yaml` and run again.

## A character is frames plus scripts

Calling `rom.character("tails")` decodes every frame of Tails' sprite (251 frames in Sonic 3 & Knuckles) along with the ROM's animation scripts. Ask any script for its list of frame indices and its delay (how many ticks each frame stays on screen).

```java
SceneSpriteSet body = rom.character("tails");
int[] frames = body.animationFrames(0x20);   // AniTails $20, flying, a single frame
int delay = body.animationDelay(0x20);       // the ROM's delay byte plus one
```

Animation IDs are written in hexadecimal (`$20` in the Mega Drive assembly, `0x20` in Java, which is 32 in decimal) and come from the ROM's `AniTails` table. Flappy Tails uses five of them, named as constants in `TailsArt`.

| ID | ROM name | Used for |
| --- | --- | --- |
| `$20` | `TailsAni_Fly` | Flying, not rising |
| `$21` | `TailsAni_Fly2` | Rising |
| `$24` | `TailsAni_Tired` | Out of flight time |
| `$1A` | `TailsAni_Hurt` | Knocked back (`HurtCharacter` sets it) |
| `$18` | Death pose | The crash (`Kill_Character` sets it) |

Playing an animation script is simple division. Divide the tick counter by the delay, then wrap around the script's length with `%`. Because `ticks` only increments in `update`, picking the frame inside `draw` changes no state.

```java
SceneSprite frame(int animation, long ticks) {
    int[] frames = body.animationFrames(animation);
    int delay = Math.max(1, Math.min(64, body.animationDelay(animation)));
    return body.frame(frames[(int) ((ticks / delay) % frames.length)]);
}
```

## The tails are a second object

In Sonic 3 & Knuckles, Tails' twin tails are not baked into his body frames. They belong to a separate object, `Obj_Tails_Tail`, which copies his position every frame and looks up its own animation from whatever animation Tails' body is playing. Each `dc.b` line below is a byte list from the Mega Drive disassembly.

```text
Obj_Tails_Tail_AniSelection:      (one byte per Tails animation)
    ... dc.b $B,$C   ; TailsAni_Fly,2  -> Fly1, Fly2
        dc.b $B      ; TailsAni_Carry  -> Fly1
        dc.b $C      ; TailsAni_Ascend -> Fly2
        dc.b $B      ; TailsAni_Tired  -> Fly1
AniTails_Tail0B: dc.b 1, $27, $28, $FF    ; frames $27,$28, two ticks each
AniTails_Tail0C: dc.b 0, $27, $28, $FF    ; the same, one tick each
```

While Tails is flying, the tails alternate between mapping frames `$27` and `$28`, the rotor seen from the side, switching every second tick normally and every single tick while rising. Calling `rom.characterAccessory("tails")` decodes the tails' frames. Draw them *before* the body at the exact same coordinates so the body sits in front.

```java
void draw(SceneCanvas canvas, int animation, long ticks, float x, float y, SceneDraw style) {
    if (tails != null && (animation == ANIM_FLY || animation == ANIM_FLY_UP || animation == ANIM_TIRED)) {
        long step = animation == ANIM_FLY_UP ? ticks : ticks / 2;
        canvas.draw(tails.frame(step % 2 == 0 ? ROTOR_A : ROTOR_B), x, y, style);
    }
    canvas.draw(frame(animation, ticks), x, y, style);
}
```

Every decoded sprite carries an origin point, just like Mega Drive hardware sprites, and character origins sit at their **centre**. Drawing at `(x, y)` puts Tails' centre at `(x, y)`, matching the ROM's `x_pos` and `y_pos`. Every position in the rest of this course is a centre too.

## Adding a hover

Until the player presses a button to start flying (coming in part 4), Tails bobs smoothly by four pixels using a sine wave driven by `ticks`.

```java
float y = TAILS_Y + (float) Math.sin(ticks * Math.PI * 2 / 64) * 4;
tails.draw(canvas, TailsArt.ANIM_FLY, ticks, TAILS_X, y, SceneDraw.plain());
```

`TAILS_X` is `112`, just left of a third of the way across the 400-pixel screen, leaving most of the view clear for incoming obstacles.

## Try changing it

Edit [`examples/flappy-tails/tutorial/part-3-tails/src/main/java/flappytails/FlappyScene.java`](../../../../examples/flappy-tails/tutorial/part-3-tails/src/main/java/flappytails/FlappyScene.java) and re-run with `--skip-engine`.

- Swap `TailsArt.ANIM_FLY` for `TailsArt.ANIM_TIRED`. You will see his two-frame drooping pose, changing every twelve ticks.
- Export a contact sheet of every frame in Tails' sprite sheet from the command line. From an unpacked creator kit, run `sh ./ggfmod sprites /absolute/path/to/s3k.gen s3k tails.png char=tails`.
- Replace `SceneDraw.plain()` with `SceneDraw.plain().withFlash(0xA0FFF070)`. That warm golden wash comes back in part 8.

Next up is **[Part 4, flight](04-flight.md)**, where pressing a button puts Tails under the ROM's real flight physics.
