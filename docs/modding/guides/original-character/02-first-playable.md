# Part 2, a first playable

*[MICA and TALON tutorial](README.md), part 2 of 9. Source-checkout checkpoint at [`tutorial/part-2-first-playable`](../../../../examples/mica-and-talon/tutorial/part-2-first-playable).*

| You build | You learn | Checkpoint |
| --- | --- | --- |
| MICA standing, walking, running and rolling in Sonic 2 | Mod registration, `CharacterDefinition`, physics, a minimal 4-animation sheet and the build loop | `part-2-first-playable` (two Java classes, a manifest and 26 frames) |

By the end of this part, MICA is running and jumping through Emerald Hill Zone using her own sprites and Sonic's real physics. Everything else in the game remains stock for now, including the lives counter (which still says `SONIC` until [part 6](06-every-screen.md)).

![Three close-ups from the part 2 checkpoint in Emerald Hill showing MICA standing, running and curled into a jade ball mid-jump, alongside a fourth crop showing the lives counter still reading SONIC.](images/part2-first-playable.png)

## Try it first

From the root of an **OpenGGF source checkout**, build and launch the part 2 checkpoint.

```bash
python3 examples/build_example.py mica-and-talon/tutorial/part-2-first-playable --run
```

If your Sonic 2 ROM is not configured in `config.yaml` yet, add `--s2 /absolute/path/to/your/sonic2.gen` to the end of the command. The first build compiles the engine once through the Maven queue, which takes a couple of minutes. On later rebuilds, add `--skip-engine` so it finishes in seconds.

*(Using an unpacked **creator kit** without a source checkout? The minimal `tutorial/` checkpoint lives only in a source checkout. From your kit root, you can play the finished mod with `python3 tools/build_project.py examples/mica-and-talon --run --s2 /absolute/path/to/your/sonic2.gen`, or scaffold a fresh character starter of your own with `sh ./ggfmod init /absolute/path/my-character --id my-character --kind character --package example.mychar`.)*

If a game starts automatically, hold Escape to return to the game list.
Choose **Sonic 2**, open **Game Setup → Team** and choose **MICA** on the
first card. Select each follower and choose **Advanced → Remove**.
Choose **Done**, save any changes and press **Start**.

**How you know it worked.** The terminal prints `Validation passed` (with `0` findings) and `Built .../part-2-first-playable.jar`, and MICA walks, runs, jumps and rolls through Emerald Hill.

**If something goes wrong.**

- If the build stops with `OPENGGF_CLI_CLASSPATH is unset`, you ran `generate_resources.py` directly. Run `examples/build_example.py` instead, because it sets up the engine and SDK classpath automatically.
- If MICA does not appear in **Game Setup**, check that you launched with `--run` (or enabled and trusted the packaged jar inside **Mod Manager** and clicked **Apply**).
- If Sonic 2 refuses to start, check that your Sonic 2 World REV01 ROM path is configured in `config.yaml` or supplied with `--s2`.

## What is inside the checkpoint

```text
part-2-first-playable/
  art/sheet/
    frames.yaml            26 frames naming each animation, order, file and hotspot
    palette.yaml           MICA's 15 colours plus transparent index 0
    frames/*.png           indexed PNG drawings (MICA's own frames, byte-for-byte)
  src/main/java/micaandtalon/
    MicaMod.java           registers MICA with OpenGGF
    MicaCharacter.java     defines her identity, physics and drawing hook
  src/main/resources/META-INF/openggf-mod.yaml
  generate_resources.py    bakes art/sheet into art/mica.ggfp during the build
```

## Steps

### 1. The manifest

A character mod is a code-bearing **patch**. Setting `baseGame: any` makes this single mod work across Sonic 1, Sonic 2 and Sonic 3 & Knuckles without duplicating code.

```yaml
# src/main/resources/META-INF/openggf-mod.yaml
formatVersion: 1
id: mica-and-talon-part2
name: MICA tutorial part 2
version: 0.1.0
authors: [OpenGGF contributors]
description: The first playable MICA example.
engineApiRange: ">=0.8.0 <0.9.0"
type: patch
baseGame: any
entrypoint: micaandtalon.MicaMod
dependencies: []
audioOverrides: {}
artOverrides: {}
```

Your mod `id` becomes the prefix of your character's unique key. This checkpoint registers `mica-and-talon-part2:mica`, so you can install it side by side with the finished example's `mica-and-talon:mica`.

### 2. The minimal sheet

A sprite sheet is simply a folder of indexed PNG frames paired with `frames.yaml`, which describes every frame. Just four animations are enough to make a playable character.

| Animation | Frames | Used for |
| --- | --- | --- |
| `WAIT` | 9 | Standing, blinking and idle fidget. Every character sheet must include `WAIT`. |
| `WALK` | 8 | Walking (movement speed controls playback rate). |
| `RUN` | 4 | Full-speed running. |
| `ROLL` | 4 + 1 blur | Rolling **and jumping**, because a Sonic-style jump uses the roll ball. |

Each frame entry names its animation, order in the loop, image file and **hotspot** (the character's centre point measured in pixels from the PNG's top-left corner).

```json
{ "id": "walk-02", "animation": "WALK", "order": 2,
  "file": "frames/walk-02.png", "hotspot": [17, 21], "angle_set": "flat" }
```

At the top of `frames.yaml`, `"requiredAnimations": ["WAIT", "WALK", "RUN", "ROLL"]` tells the assembler that this trimmed-down four-animation sheet is intentional. The file also copies MICA's `WAIT` and `ROLL` scripts so she keeps Sonic's idle blink/fidget timing and alternating roll blur. Open [`art/sheet/frames.yaml`](../../../../examples/mica-and-talon/tutorial/part-2-first-playable/art/sheet/frames.yaml) to inspect both scripts.

### 3. The build bakes the sheet

`examples/build_example.py` compiles the Java files, copies `src/main/resources` and then invokes the project's `generate_resources.py` script. That script turns your loose PNGs into the engine's baked `.ggfp` container.

```python
# generate_resources.py (shortened)
assemble.assemble(PROJECT / "art/sheet", work)        # atlas PNG + sheet YAML
subprocess.run([java, "-cp", classpath, "com.openggf.tools.modsdk.GgfModCli",
                "convert", "art", "--playable", "--image", str(work / "mica.png"),
                "--sheet", str(work / "mica-sheet.yaml"), "--out", str(out)], check=True)
```

`assemble.py` packs all 26 frames into one atlas PNG, slices each frame into Mega Drive hardware-sized pieces and writes the animation table. `ggfmod convert art --playable` validates the sheet and produces `art/mica.ggfp` inside the build output (keeping generated files out of your source folder). Finally `ggfmod package` runs the mod validator and writes the finished jar.

### 4. Registration

The entry point loads `art/mica.ggfp` through the mod's bounded asset reader and registers the character with `ModContext`.

```java
// Inside MicaMod.register
try {
    byte[] bytes = context.modAssets()
            .readBounded("art/mica.ggfp", context.modAssets().limits().maxAssetBytes());
    var sheet = PlayableSheetMaterializer.read(bytes);
    context.registerCharacter("mica", MicaCharacter.definition(context.ownerModId(), sheet));
} catch (java.io.IOException failure) {
    throw new IllegalStateException("Cannot load MICA's sheet", failure);
}
```

Registration runs inside a transaction. If loading or validation throws an exception, none of the mod's registrations take effect.

### 5. The definition and the sprite

`CharacterDefinition` bundles the character's entire contract into one record, covering key, display name, sprite constructor, respawn strategy, archetype route, secondary ability, super-form flag, art and palette.

```java
// MicaCharacter.java
return new CharacterDefinition(
        CharacterKey.mod(owner, "mica"),
        "MICA",
        MicaCharacter::new,
        null,                              // the standard Sonic respawn strategy
        PlayerCharacter.SONIC_AND_TAILS,   // Sonic's route; solo launches use SONIC_ALONE
        SecondaryAbility.NONE,
        false,                             // no powered form yet
        ignored -> sheet.art(),
        ignored -> sheet.palette());
```

The sprite subclass itself stays tiny. Its constructor passes a physics spec, and `draw()` delegates straight to `drawStandardArt()`.

```java
public MicaCharacter(String code, int x, int y) {
    super(code, (short) x, (short) y, physicsSpec());
}

static CharacterPhysicsSpec physicsSpec() {
    return new CharacterPhysicsSpec(PhysicsProfile.SONIC_2_SONIC);
}

@Override public void draw() { drawStandardArt(); }
```

`PhysicsProfile.SONIC_2_SONIC` is the single-player Sonic profile shared across all three games, so MICA feels identical to Sonic right away, keeping his spindash dust, collision and rewind automatically.

### 6. Verify the sheet and build

Check the checkpoint's sheet assembly without needing any ROMs by running the Python assembly test from the repository root.

```bash
python3 -m unittest tools/modding/test_playable_art_assemble.py
```

**How you know it worked.** The test prints `{"frames": 26, "maxTilesPerFrame": 25, "animations": 4}` for the part 2 checkpoint (and `274` frames for MICA's full sheet) and finishes with `OK`. Pair that with a clean `examples/build_example.py ... --run` playtest in Sonic 2 to confirm everything loads and moves cleanly in-game.

## Try changing it

Edit part 2's source and rebuild with `--skip-engine`.

- In `MicaCharacter.physicsSpec()`, swap `PhysicsProfile.SONIC_2_SONIC` for `PhysicsProfile.SONIC_2_TAILS` and rebuild. MICA keeps her sprites. Her standing collision height drops from 38 to 30 pixels and her ledge balance changes. Both profiles use the same acceleration and jump speed.
- In `art/sheet/frames.yaml`, change `walk-02`'s `hotspot` from `[17, 21]` to `[17, 17]` and rebuild. On that frame she dips four pixels into the grass, because OpenGGF places the frame's top-left corner at `centre - hotspot`. Put `[17, 21]` back when you are done.
- Choose **Sonic 1** or **Sonic 3 & Knuckles** instead of Sonic 2 when the engine opens. Because `baseGame` is `any`, the exact same jar plays in all three games.

<details>
<summary>Why slopes look stiff, and other pieces this checkpoint leaves out</summary>

- **Slopes.** This minimal sheet only includes flat walk and run cycles, so the engine reuses flat frames on slopes. Sonic leans into hills using separate drawings at 45, 90 and 135 degrees, which [part 4](04-full-sheet.md#2-add-slope-cycles) adds.
- **Skid, push, balance, hurt, death and rarer poses.** Whenever a pose is missing, OpenGGF substitutes the game's stand-in animation (or `WAIT` if the stand-in is missing too). Those moments look stiff, and nothing breaks or crashes.
- **Spindash.** This sheet omits `SPINDASH` frames and does not declare `MovementAbility.SPINDASH`. The finished MICA adds both so tools such as Stageplay know she supports spindash.
- **Names, signposts, results and title screens.** Those presentation surfaces come in [part 6](06-every-screen.md).

</details>

<details>
<summary>Understanding the converter's bank-cost line</summary>

During the build, you will see a line reporting the playable art bank cost in patterns (tiles). Each time your character displays a frame, its tiles upload into a per-player pattern bank, and the converter rejects any sheet whose frames exceed the hardware-style budget. Part 2's 26-frame sheet uses at most 25 tiles per frame, well within limits. See [baked playable art](../../characters.md#baked-playable-art).

</details>

<details>
<summary>How the build connects generate_resources.py to the converter</summary>

`examples/build_example.py`, the kit's portable `tools/build_project.py` and the test harness all run a project's `generate_resources.py` with the output resource directory as its argument, setting `OPENGGF_CLI_CLASSPATH` to the matching engine and SDK classpath. That lets your generator invoke `ggfmod` converters without hard-coding where the engine lives. The finished MICA and TALON example uses its own `build.py` in a source checkout to bake six sheets (normal and powered banks for both characters) and copy every presentation folder.

</details>

Next up is **[Part 3, drawing in the game's style](03-drawing-in-style.md)**, where you learn how to produce crisp frames that match the Mega Drive games at exact scale.
