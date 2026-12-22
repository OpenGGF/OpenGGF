# Part 4, flight

*[Flappy Tails tutorial](README.md), scene path. Source-checkout checkpoint at [`tutorial/part-4-flight`](../../../../examples/flappy-tails/tutorial/part-4-flight).*

Now one button flies Tails. Instead of a snappy Flappy Bird hop, this part ports Sonic 3 & Knuckles' real flight routine into [`Flight`](../../../../examples/flappy-tails/src/main/java/flappytails/Flight.java), so anyone who has played S3K already recognises the feel in their hands.

## Fly the checkpoint first

From the repository root, launch part 4 and feel how Tails handles before reading the routine.

```bash
python3 examples/build_example.py flappy-tails/tutorial/part-4-flight --run --skip-engine
```

Choose **Sonic 3 & Knuckles**. Press **A**, **B**, **C**, **Space** or click the **left mouse button** to start flying and flap.

**How you know it worked.** Tails bobs until your first press, then climbs gently with his familiar flying buzz sound. Notice that tapping rapidly does not rocket him upwards, and hitting the top of the screen stops him smoothly instead of hurting him. Let him fall into the grass and the death sound plays, his hurt pose holds for a second, and he resets back to bobbing.

**If something goes wrong.** If Tails never leaves the hover, click inside the game window first so it has keyboard focus, or tap **Space** once rather than holding it down (flight responds to a fresh press, not a held key).

## Three rules that make Tails feel like Tails

Before looking at the Mega Drive code, keep three facts in mind. Every quirky moment you just felt comes straight from these three rules in the ROM.

1. **A flap is a gradual push, not an instant jump.** Rather than setting an upward velocity in one frame, a flap shaves a small amount off Tails' speed every frame until he is rising faster than one pixel per frame (or thirty frames have passed). Turning round from a fast fall takes a moment.
2. **Mashing mid-flap does nothing.** A new flap can only begin while Tails is gliding, and only when he is not already rising fast.
3. **Gravity while gliding is tiny.** Tails sinks slowly and picks up downward speed slowly, with less than a sixth of Sonic's normal gravity.

## Read the ROM routine

In the disassembly, `Tails_FlyingSwimming` runs each frame while Tails flies, and its vertical physics live in `Tails_Move_FlySwim`. Leaving out the underwater and carrying-a-partner branches, here is the core routine.

```text
Tails_Move_FlySwim:
    ; every other frame, the flight timer counts down
    btst #0, Level_frame_counter+1 / beq  ->  tst double_jump_property / subq #1
    cmpi.b #1, double_jump_flag
    beq   gliding
flapping:                              ; flag 2..$1F
    cmpi.w #-$100, y_vel / blt done_flapping
    subi.w #$20, y_vel                 ; push up
    addq.b #1, double_jump_flag
    cmpi.b #$20, double_jump_flag / bne ceiling
done_flapping:
    move.b #1, double_jump_flag
    bra ceiling
gliding:                               ; flag 1
    A, B or C newly pressed, and y_vel >= -$100, and timer > 0?  ->  flag = 2
    addi.w #8, y_vel                   ; gravity, gentle
ceiling:
    y_pos <= Camera_min_Y + $10 and rising?  ->  y_vel = 0
; then MoveSprite2 adds y_vel to y_pos, with no further gravity
```

When flight begins, `Tails_Test_For_Flight` sets `double_jump_flag` to `1` (gliding) and the flight timer (`double_jump_property`) to `(8 * 60) / 2`, which is `240`. Because it counts down only on odd frames, that gives Tails eight seconds of flight.

## Port it in the ROM's own units

The Mega Drive has no floating-point numbers, so it stores velocity in **1/256 of a pixel per frame** (fixed-point integers). In those units, `0x100` is 1 pixel per frame, `0x20` is 1/8 of a pixel, and gliding gravity `8` is 8/256 of a pixel (compared to Sonic's normal gravity `0x38`). Keeping `yPos` and `yVel` in those exact units makes the Java port line up one-for-one with the assembly.

```java
boolean tick(boolean pressed, boolean oddFrame, int ceilingY) {
    if (oddFrame && timer > 0) timer--;
    boolean flapStarted = false;
    if (flag != 1) {
        if (yVel >= RISE_LIMIT) {              // -$100
            yVel = word(yVel - LIFT);          // $20
            flag++;
            if (flag == FLAP_FRAMES_END) flag = 1;
        } else {
            flag = 1;
        }
    } else {
        if (pressed && yVel >= RISE_LIMIT && timer > 0) {
            flag = 2;
            flapStarted = true;
        }
        yVel = word(yVel + GLIDE_GRAVITY);     // 8
    }
    if ((yPos >> 8) <= ceilingY + 0x10 && yVel < 0) yVel = 0;
    yPos += yVel;
    return flapStarted;
}
```

The `word` helper casts to a signed 16-bit `short` so overflow matches the 68000 CPU. `Flight.java` leaves a comment noting that the underwater and carrying checks are omitted because this scene has neither. Writing down what you left out saves the next reader from guessing.

The animation and sound cues come from `Tails_Set_Flying_Animation` in the same routine. It picks `$24` (tired) when the timer hits zero, `$21` while rising and `$20` otherwise. Every sixteen frames, when `(Level_frame_counter + 8) & $F == 0`, it triggers `sfx_Flying` (or `sfx_FlyTired`). `Flight.animation()` and `Flight.buzzDue()` port both rules.

## Wiring up one button

The scene treats A, B, C, Space and a left mouse click as the same flap input. Tails bobs until the first press, and that first press both starts flight and triggers the first flap.

```java
boolean pressed = ctx.buttonPressed(SceneButtons.ACTIONS) || ctx.keyPressed(SceneKeys.SPACE)
        || ctx.mouse().leftPressed();
if (!flying) {
    if (!pressed) return;
    flying = true;
    flight.start(Math.round(bobY()));
}
flight.tick(pressed, (ticks & 1) == 1, 0);
flight.refill(Flight.FULL_TIMER);   // never tires, as in the native sample (part 6 makes this a rule)
if (Flight.buzzDue(ticks)) ctx.audio().playSfx(SFX_FLYING);
```

Because the screen starts at row `0`, the ROM's ceiling sits 16 pixels (`0x10`) down from the top edge. Flying into it simply zeroes upward speed. The grass at the bottom is a crash. As soon as Tails' feet (his centre plus his standing `y_radius`, `0x0F`) reach `GROUND_Y`, the death sound plays, his hurt pose shows for a second, and the scene resets.

## Prove the port with unit tests

A port is a set of claims about a ROM routine, and plain Java makes those claims easy to verify. The finished game keeps [`FlightTest`](../../../../examples/flappy-tails/src/test/java/flappytails/FlightTest.java) alongside its source, checking one rule per test. Gliding adds 8 per frame, a flap from rest pushes for ten frames and ends at `-$118`, mid-flap or fast-rising presses are ignored, a flap caps at thirty frames, the ceiling stops climbing, the timer ticks only on odd frames, a tired Tails cannot flap, and the buzz fires every sixteen frames. Part 9 shows how to run the whole test suite.

## Try changing it

Edit [`examples/flappy-tails/tutorial/part-4-flight/src/main/java/flappytails/FlappyScene.java`](../../../../examples/flappy-tails/tutorial/part-4-flight/src/main/java/flappytails/FlappyScene.java) or [`Flight.java`](../../../../examples/flappy-tails/tutorial/part-4-flight/src/main/java/flappytails/Flight.java) and re-run with `--skip-engine`.

- Delete the `flight.refill(Flight.FULL_TIMER)` line in `FlappyScene.java`. After eight seconds Tails tires and drops out of the sky under the ROM's real timer. Part 6 turns that into a game mode.
- Double `LIFT` in `Flight.java` from `0x20` to `0x40`. It feels much closer to Flappy Bird, and stops feeling like Tails.

Next up is **[Part 5, pillars](05-pillars.md)**, where obstacles, scoring and a saved best turn this flight sandbox into a playable game.
