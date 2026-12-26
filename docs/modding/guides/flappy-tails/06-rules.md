# Part 6, the rules

*[Flappy Tails tutorial](README.md), scene path. From this part onwards, the working checkpoint is the finished game at [`examples/flappy-tails`](../../../../examples/flappy-tails/README.md).*

Part 5 kept everything in one 150-line scene that read input, scrolled gates, checked collisions, played audio and painted the screen. That is great for a prototype, and it gets tangled fast once you add two rule sets, scattering rings, Super Tails, a live title demo and an autopilot.

This part shows the single architectural split that keeps the finished game tidy, and walks through how Sonic's real ring rules work inside it.

## Play both modes first

Before reading the code, launch the finished game and try both **CLASSIC** and **SONIC RULES** (use left and right on the title menu to switch modes).

From an unpacked **creator kit** root, run this command.

```bash
python3 tools/build_project.py examples/flappy-tails --run --s3k /absolute/path/to/your/s3k.gen
```

From an OpenGGF **source checkout** root, run this command.

```bash
./launch-flappy-tails.sh --skip-engine
```

**How you know it worked.** In **CLASSIC**, one hit ends the flight and Tails never tires. In **SONIC RULES**, a `FLIGHT` bar drains as you fly, collecting rings refills it, and hitting a pillar while holding rings knocks Tails back and scatters up to 32 rings that you can catch back once his blinking settles.

## Splitting decisions from presentation

The finished game separates gameplay rules from rendering and audio across two classes.

- [`Run`](../../../../examples/flappy-tails/src/main/java/flappytails/Run.java) **decides.** Every tick it accepts one boolean (`pressed`, whether the flap button was pressed) and updates the phase, course, flight, score, rings and collisions. It never draws a pixel and never touches audio.
- [`FlappyScene`](../../../../examples/flappy-tails/src/main/java/flappytails/FlappyScene.java) **presents.** It reads keyboard, gamepad and mouse input, passes `pressed` into `Run`, and turns the events `Run` reports into sound effects, music, sparkles, screen shakes and title cards.

This split pays off three times later. Plain-Java tests fly whole runs with no window or ROM, the title screen's attract mode is just a silent `Run` behind the menu, and part 9's autopilot plans ahead by simulating copies of the rules.

## Phases and events

A `Run` moves through five phases.

```java
enum Phase { READY, FLYING, HURT, CRASHED, OVER }
```

`READY` holds Tails bobbing while the backdrop and grass keep scrolling and the pillars wait (Flappy Bird's "GET READY"). `FLYING` is normal flight. `HURT` plays the knock-back arc with controls locked. `CRASHED` plays the death fall. `OVER` signals the scene to open the results screen.

Whenever something noteworthy happens during a tick, `Run` appends an `Event` to its tick list instead of performing audio or visual work directly.

```java
record Event(Type type, int value, int x, int y) { }
enum Type { SFX, MUSIC, GATE, RING, SPILL, HIT, CRASH, ZONE, ZONE_CLEAR, FLAP, SUPER, SUPER_END, SMASH, CLOSE_CALL }
```

Collecting a ring emits `RING` (carrying the coordinates for a sparkle) plus `SFX` with `sfx_RingRight`. Reaching a new zone emits `ZONE` plus `MUSIC`. Inside `FlappyScene`, `present` is a straightforward `switch` over each event from that tick.

## Two rule sets

[`Mode`](../../../../examples/flappy-tails/src/main/java/flappytails/Mode.java) defines the two rule sets. Its string fields are translation keys looked up in the mod's text catalogue under `src/main/resources/i18n/`, so the menus work across all 19 OpenGGF languages.

```java
enum Mode {
    CLASSIC("mode.classic.label", "mode.classic.blurb", false),
    SONIC("mode.sonic.label", "mode.sonic.blurb", true);

    final String labelId;
    final String blurbId;
    final boolean sonicRules;

    Mode(String labelId, String blurbId, boolean sonicRules) {
        this.labelId = labelId;
        this.blurbId = blurbId;
        this.sonicRules = sonicRules;
    }
}
```

Note a Mod API rule here. A mod may declare an `enum` only when its fields are immutable primitives or strings, as above, because the validator rejects enums with mutable static state.

**CLASSIC** matches part 5 and the native sample. One touch ends the flight, and the flight timer refills every frame.

**SONIC RULES** ports the real Mega Drive rules, with every constant taken from the ROM.

- **Rings protect you.** Taking a hit while holding rings runs `HurtCharacter`, launching Tails upwards at `-$400` under `$30` hurt gravity with no control until his arc peaks, followed by `$78` (120) frames of blinking invulnerability. Tails blinks on the exact frames `Tails_Display` draws him, whenever bit 2 of the invulnerability timer is set.
- **Rings scatter in the ROM's pattern.** `Obj_Bouncing_Ring` throws at most 32 rings in mirrored pairs, starting at angle `$88` with speed shift 2, stepping `$10` per pair for the first sixteen rings and repeating at shift 1 for the remaining sixteen. Each ring falls under `$18` gravity, checks floor bounce every eighth frame (losing a quarter of its vertical speed) and vanishes after 255 frames. `Run.spill()` ports this loop, and `RunTest` verifies the first pair against it. You can catch spilled rings back after the first 30 frames (half a second) of blinking.
- **Flight tires.** The eight-second ROM flight timer counts down normally, and every ring collected buys back `$28` (a little over a second). Once tired, Tails cannot flap. With zero rings, the next hit (or touching the ground) ends the flight.

## The crash

A fatal hit mirrors `Kill_Character`, starting with a hop at `-$700` followed by standard `$38` gravity until Tails drops off the bottom of the screen. Flappy Tails adds a 12-frame hit-stop freeze before the fall so the impact lands clearly. `Run` reports `CRASH`, and `FlappyScene` answers with a screen shake, a white flash, the ROM's explosion sprite and a music fade.

## Records

[`Records`](../../../../examples/flappy-tails/src/main/java/flappytails/Records.java) stores each mode's best score, the furthest zone reached and lifetime totals in `saves/mods/flappy-tails/records.txt` using the Mod API's `VersionedSettings` helper (ordered `key=value` lines with a format version). If it encounters a damaged file or an unknown newer format version, it starts clean in memory and keeps the existing file untouched on disk rather than overwriting it.

Flights started from the **PRACTICE** menu (including practice runs starting at Angel Island) still add to your lifetime totals and furthest zone, while never overwriting a best score or awarding medals. Normal **PLAY** flights starting at Angel Island remain eligible for both.

## Try changing it

Edit `examples/flappy-tails/src/main/java/flappytails/` and rebuild (with `tools/build_project.py` in a kit, or `./launch-flappy-tails.sh --skip-engine` in a checkout).

- Raise `RING_FLIGHT` in `Run.java` from `0x28` to `0x80` to make **SONIC RULES** much more forgiving.
- Delete the `refill` call in `Run.fly` so **CLASSIC** uses the ROM's eight-second flight timer too.
- Add a third `Mode` constant with its own primitive flag and branch inside `Run`. Remember to add matching translation keys in `src/main/resources/i18n/source/flappy-tails.arb` if you want custom menu labels.

Next up is **[Part 7, the tour](07-the-tour.md)**, which expands Angel Island into a five-zone journey with real title cards, recovered lettering and zone badniks.
