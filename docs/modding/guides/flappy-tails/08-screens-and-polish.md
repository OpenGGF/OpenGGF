# Part 8, screens and polish

*[Flappy Tails tutorial](README.md), scene path. Checkpoint is the finished game at [`examples/flappy-tails`](../../../../examples/flappy-tails/README.md).*

Solid mechanics make a prototype. Screens and feedback make a game feel finished. This part walks through the screens around a flight (title, results, records and pause) and the finishing touches that make every beat land, including S3K's own HUD digits, medals, sparkles, screen shakes and the reward for clearing all five zones, Super Tails.

## Four screens in one scene

[`FlappyScene`](../../../../examples/flappy-tails/src/main/java/flappytails/FlappyScene.java) manages four screens through one enum.

```java
enum Screen { TITLE, PLAY, RESULTS, RECORDS }
```

Both `update` and `draw` switch on `screen`, and `show(next)` resets `screenTick` to zero so every screen animates smoothly from the moment it opens. Transitions are computed directly from `screenTick` instead of blocking input. A panel slides up over its first thirty ticks, while buttons respond immediately as soon as the screen permits.

- **The title screen** doubles as a live attract mode. Behind the menu, the autopilot flies a silent `Run` endlessly through real pillars and rings. The logo reuses real title-card elements, with the red banner dropping down on the left while `FLAPPY TAILS` (from `CardFont`) and the card's `ZONE` sprite slide in from the right at 16 pixels a frame. Occasionally Eggman cruises across the background in his Egg Mobile with flickering exhaust. The menu sits to the right of Tails' flight column so he never disappears behind it, and accepts keyboard, gamepad and mouse input.
- **The flight screen** layers the scrolling world, the HUD, the active title card, `GET READY` with a tapping hand prompt, medal toasts and the pause overlay.
- **The results screen** opens like S3K's Game Over, with `GAME` sliding in from the left and `OVER` from the right to meet in the middle. The panel rises, your score ticks up with a click every other step and a register chime at the end, any earned medal stamps down with `sfx_BigRing`, and a new best plays the 1-up jingle. Pressing a button during the count finishes it immediately, and the next press flies again.
- **The records screen** shows your best score and medal for each mode, furthest zone reached and lifetime flights, gates and rings.

**Check it in the game.** Launch the finished game and watch the title attract mode for a few seconds, then fly a short run and crash into a pillar to see the `GAME OVER` convergence, score tally and instant retry.

## Big score digits from the HUD

Unlike characters and badniks, S3K's HUD digits (`ArtUnc_HUDDigits`) are raw 8×16 tiles with no sprite mappings, stored as two stacked 8×8 tiles per digit. Calling `rom.tiles` decodes raw tile blocks directly.

```java
digits = rom.tiles(HUD_DIGITS, RomSpriteRequest.Compression.UNCOMPRESSED, 0, 10, 2, true, palette);
```

That call decodes ten digits wide by two tiles tall in column-major order, yielding one strip with digits `0` through `9` side by side. [`Hud`](../../../../examples/flappy-tails/src/main/java/flappytails/Hud.java) draws them at double scale near the top of the screen for the classic arcade score, pulsing each digit up by half a scale for eight ticks whenever you pass a gate.

## Medals from a tinted ring

Every ten gates cleared earns a medal, **bronze** (10), **silver** (20), **gold** (30), **platinum** (40) and the rainbow **SUPER** medal (50). Each medal is the ROM's ring drawn at three times normal size, washed in the tier's colour with `SceneDraw.withFlash` and topped with a glinting sparkle frame at its rim.

Notice why `withFlash` matters here instead of `withTint`. `withTint` multiplies colours together, and multiplying a yellow ring by silver turns it muddy olive rather than silver. `withFlash` blends towards the target colour while preserving the ring's shading.

## Visual feedback and deterministic shake

[`Effects`](../../../../examples/flappy-tails/src/main/java/flappytails/Effects.java) holds short-lived visual dressing spawned when `Run` reports an event and advanced each tick in `update`.

| Run event | Visual and audio feedback |
| --- | --- |
| Ring collected | The ROM ring's sparkle animation drifting left with the course |
| Gate passed | Score digits pulse up for eight ticks |
| Ten gates cleared | A medal toast slides down from the top |
| New zone entered | White flash, zone title card and zone music |
| Hit with rings | Light screen shake, orange flash and scattering rings |
| Crash | Heavy screen shake, white flash, ROM explosion and music fade |
| Super Tails | Gold flash and `SUPER TAILS` sliding across the screen |

Screen shake uses a deterministic sine wave of the tick count that decays as the timer ends, rather than random jitter, so capturing the same run twice produces identical frames.

## Super Tails

Clear all fifty gates of the five-zone tour and Tails turns **Super Tails** for twenty seconds, mirroring the game's fifty-ring Emerald transformation. He plays `sfx_SuperTransform`, switches to the invincibility theme, sheds sparkles and gains four circling Flickies.

[`SuperTails`](../../../../examples/flappy-tails/src/main/java/flappytails/SuperTails.java) drives the colours straight from the ROM's own palette-cycle tables. Tails' fur cycles through `PalCycle_SuperTails` every 12 frames, while his Flickies (`ArtKosM_SuperTailsBirds`) fade from blue to gold through `PalCycle_SuperSonic` every 7 frames. Any pillar or badnik he hits bursts into an explosion, and touching the ground bounces him safely back up. His invincibility theme keeps playing through the next zone's title card, returning to the zone's normal music once the twenty seconds end.

Because Super Tails is the payoff for the entire tour, everything lands on the exact same tick (sound, gold flash and banner), and the autopilot intentionally aims *into* pillars while Super so attract mode and captures show off the smashing.

## Try changing it

- Add a second line to the results panel naming the zone where the flight ended (for example, `BEST IN HYDROCITY`).
- Swap the medal's ring sprite for the special stage's Chaos Emerald (`ArtKosM_SStageChaosEmerald` and `Map_SStageChaosEmerald` in the disassembly listing).
- Make Super Tails last until the next crash instead of counting down `SUPER_FRAMES`.

Next up is **[Part 9, tests, autopilot and the promo](09-tests-and-promo.md)**, where you run the automated test suite, see how the autopilot plans ahead and film pixel-exact footage.
