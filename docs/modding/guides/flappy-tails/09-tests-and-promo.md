# Part 9, tests, autopilot and the promo

*[Flappy Tails tutorial](README.md), scene path. Checkpoint is the finished game at [`examples/flappy-tails`](../../../../examples/flappy-tails/README.md).*

The final part proves the game's rules stay solid, lets the game fly itself cleanly, and films synchronised video and audio. All three rely on the part 6 decision to keep `Run` as plain Java driven by one boolean per tick.

## Tests that need no ROM

Because `Flight`, `Course`, `Run` and `Records` have no graphics or ROM dependencies, their JUnit 5 test suite runs in seconds without a ROM or display. The finished example keeps these tests in [`examples/flappy-tails/src/test/java/flappytails`](../../../../examples/flappy-tails/src/test/java/flappytails).

- **`FlightTest`** verifies the flight port line by line against `Tails_Move_FlySwim` (part 4).
- **`CourseTest`** verifies seeded reproducibility, on-screen gap bounds and that every gap transition stays within Tails' flight reach.
- **`RunTest`** flies full runs without a screen, checking that `GET READY` waits for a press, falling hits the ground, **SONIC RULES** knocks Tails back and scatters 32 rings in the ROM's exact pattern, and completing a lap turns Tails Super so he smashes pillars.
- **`PersistenceTest`** verifies `records.txt` round-tripping, safe preservation of damaged or future-version files, retry behaviour and practice-mode exclusions.
- **`DefinitionReuseTest`** verifies that `Zone.Tour` reuses immutable zone definitions cleanly across laps.

### Run the tests from an unpacked creator kit

From the root of an unpacked creator kit, run the portable launcher with the matching `mod-testkit.jar` (no ROM required).

```bash
python3 tools/build_project.py examples/flappy-tails --doctor --test --testkit mod-testkit.jar
python3 tools/build_project.py examples/flappy-tails --test --testkit mod-testkit.jar
```

**How you know it worked.** Doctor passes with zero errors, `build_project.py` compiles and validates the mod jar, and JUnit runs all five test classes with zero failures.

**If something goes wrong.** If `--doctor` complains about a missing JUnit console jar or Maven, ensure Maven 3.8+ is installed on your `PATH` so the launcher can put JUnit in this project’s `target/test-libs/` folder. See [Testing a mod](../../testing.md) for the full testkit setup, including the Maven `-Pcreator-tests` option.

### Checking the real S3K scene

The plain-Java tests prove your rules, not that your ROM art looks right. To verify visuals and audio in a real S3K session, build and launch the finished game (or any part 2 to 5 checkpoint in a source checkout) and check that backdrops, pillars, title cards, badniks, HUD digits and sound effects all load without fallback rectangles or missing-ROM blue skies. You can also record an automated tour with `ExampleModCapture` below.

## Debug jumps

Implementing `DebuggableScene` lets tests and capture tools jump straight to any state through text commands. Flappy Tails understands `title`, `records`, `play` (with optional `:classic` or `:sonic` and `:zone` index, such as `play:sonic:2` for Hydrocity), `seed:<n>`, `autopilot:on` or `autopilot:off`, `daring:<percent>`, `rings:<n>` and `results`.

Commands that need audio or storage are queued and applied on the next `update`, keeping everything inside the scene's normal lifecycle. Unknown or malformed commands return `false` cleanly.

## An autopilot that plays fair

[`Autopilot`](../../../../examples/flappy-tails/src/main/java/flappytails/Autopilot.java) plays using the exact same rules a human obeys. On any tick where pressing the button would have an effect, it tests plans of the form "wait *w* ticks, then flap" (`w = 0, 2, 4, ... 62`) on a **copy of the live `Flight`**, simulating 110 ticks ahead along the upcoming gates. After that first planned flap, each simulated future follows a simple habit, flapping whenever gliding Tails would dip below his target height 16 ticks later. The autopilot presses now only if `w = 0` beats waiting, and breaks ties in favour of waiting so it never flaps pointlessly.

Its target height aims as close to the gap *after* next as the current gap safely permits, so Tails leaves each pillar already lined up for the next one.

Three real game improvements came directly from building the autopilot.

1. **Aiming at each gap's centre caused constant crashes.** Tails is too floaty to fly one pillar at a time. Players have to set up early for the next gap too, so the game's README now teaches that upfront.
2. **When every plan crashed, an early version panicked and spammed flap.** Preferring the earliest tied plan drove Tails straight into the ceiling. Breaking ties in favour of waiting fixed it.
3. **Large drops after a flap were unfair.** The first course generator allowed steeper drops than climbs, assuming gravity makes drops easy. The autopilot proved that a recovery flap carries Tails into the next roof, leading to part 5's symmetric rise/drop cap.

Keep one caveat in mind. An autopilot clearing 100 gates proves a course is *possible*, never that it is *pleasant* for human reflexes. Difficulty still has to be tuned by playing with real hands.

The same autopilot powers the title screen's attract mode (with `daring` turned up slightly so it hugs edges dramatically) and aims directly into pillars while Super Tails is active.

## Filming it (source checkout)

In an OpenGGF source checkout, `ExampleModCapture` boots the game headless with OpenGL, opens a scene, runs a script of inputs and debug jumps, and exports PNGs, a WAV rendered by the engine's own sound driver and an MP4. Paired with the autopilot, an entire five-zone tour films itself.

```bash
python3 tools/testing/maven_queue.py -Dmse=off -DskipTests test-compile \
  dependency:build-classpath -Dmdep.outputFile=target/test-classpath.txt
CP="target/test-classes:target/classes:$(cat target/test-classpath.txt)"
java --enable-native-access=ALL-UNNAMED -cp "$CP" com.openggf.mods.code.ExampleModCapture \
  --rom /absolute/path/to/your/s3k.gen --mod examples/flappy-tails \
  --out /abs/out --scale 5 --every 0 --ticks 6400 \
  --script "1:jump=seed:0x5eed 2:jump=autopilot:on 3:jump=play:classic" \
  --audio /abs/out/tour.wav --video /abs/out/tour.mp4
```

**How you know it worked.** The capture finishes without errors and writes `/abs/out/tour.wav` and `/abs/out/tour.mp4` with video and audio locked in step. At `--scale 5`, each 400×224 frame scales cleanly to 2000×1120. Cropping 40 pixels from each side and 20 from top and bottom yields a pixel-exact 1920×1080 video. Capture runs as fast as your machine can render rather than in real time, and audio stays synchronised because both video and sound advance per tick.

**Recording human-replayable input.** Any clip claiming real one-button play should be driven by a controller log rather than the autopilot flag. Run `Run` and `Autopilot` on your chosen seed in a tiny Java snippet to print every tick where a flap occurs, write those presses as a CSV (`frame,held,pressed` in Mega Drive pad bit order, Up, Down, Left, Right, B, C, A, Start from bit 0, so A is `64`), and replay with `autopilot:off` on the same seed using `--input-csv log.csv`. Useful capture flags include `--keep-from n` (run warm-up ticks before saving), `--frames dir` (save numbered 400×224 frames with `--scale 1 --every 0`), `--input-out file` (export kept ticks' input) and `--stem sfx`, `--stem music` or `--stem full` (isolate sound effects or music cleanly using presentation-only mix gains so the driver still plays the exact same notes). Put setup debug jumps (`seed:`, `play:`) on the first ticks before `--keep-from`.

### Putting together a promo

The Flappy Tails promo reel combines four captures (the title screen, a full tour into Super Tails, a **SONIC RULES** ring scatter and a crash into results) with title cards rendered using the mod's own classes. Because a seed plus the autopilot is completely deterministic, a quick headless run printed the exact tick of every zone transition, close call and Super smash before a single frame was filmed.

- **Cards.** PNG sequences drawn at 400×224 with `CardFont`, the red banner, Tails, rings, Flickies, Eggman and zone backdrops. Because `CardFont` lacks `W`, `X` and `Z`, the cards read `THIS SEASON` instead of `IN A WORLD`, `FIVE ZONES` borrows the title card's own `ZONE` sprite for its `Z`, and the end card says `START FLAPPING` (an early draft accidentally read `NO FLAPPING`, so always check words against the available alphabet).
- **Clean sound effects.** Gameplay captures mix SFX with background music. Either use `--stem sfx` above, or film a tiny throwaway scene that triggers one sound effect per second with music stopped.
- **Final edit.** An `ffmpeg` script scales 5× with nearest-neighbour filtering, crops to 1920×1080, slows a close call to 40% with pitched-down audio, punches in on Super Tails smashes, flashes cuts, normalises loudness to -14 LUFS and limits true peak.

Every pixel and every note in the finished game and its trailer came straight out of the ROM through the Mod API.

## Where to go next

You chose an approach in part 1, built a scrolling scene in part 2, loaded Tails and ported his real flight in parts 3 and 4, cut pillars and built a fair course in part 5, split rules from presentation in part 6, expanded to five zones with title cards and badniks in part 7, polished the screens and Super Tails in part 8, and tested and filmed it here.

- Copy `examples/flappy-tails` (or scaffold a fresh scene starter with `sh ./ggfmod init ... --kind scene` from your creator kit) and build a scene game of your own.
- Keep the [mod scene guide](../mod-scenes.md) handy for every canvas, ROM art, audio and storage method.
- Want to build an original playable character that drops straight into Sonic 1, 2 and 3&K instead of a standalone scene? Follow [MICA and TALON, an original character in nine parts](../original-character/README.md).
