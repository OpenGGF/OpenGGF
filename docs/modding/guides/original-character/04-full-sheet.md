# Part 4, the full sheet

*[MICA and TALON tutorial](README.md), part 4 of 9. Checkpoint is the finished example's [`art/mica/sheet`](../../../../examples/mica-and-talon/art/mica/sheet).*

| You build | You learn | Checkpoint |
| --- | --- | --- |
| Every gameplay animation the games request, including slope cycles | Canonical animations, script reuse, shared families, `assemble.py` and fallbacks | MICA's full sheet (274 frames, 53 animation keys) |

Part 2's starter sheet only had four animations. Real zones ask for many more poses, from skidding and pushing blocks to balancing on ledges, hanging from vines and drowning. This part shows how to grow a four-animation sheet into a complete one without drawing redundant frames, and how to check what is still missing.

![MICA's full sheet showing one row per animation including WAIT, WALK, RUN, ROLL, SPINDASH, SKID, PUSH, BALANCE, HURT and HOMING_DIVE, each aligned on its engine centre.](images/sheet-overview.png)

## Steps

### 1. Draw the core set first

OpenGGF uses a standard set of pose names called the **canonical vocabulary** so one character sheet works across Sonic 1, Sonic 2 and Sonic 3 & Knuckles. Draw the assembler's default core set before tackling rare zone-specific poses.

| Group | Canonical animations |
| --- | --- |
| Moving | `WALK`, `RUN`, `ROLL`, `PUSH`, `SPINDASH`, `SKID`, `STOP` |
| Standing | `WAIT`, `DUCK`, `LOOK_UP`, `BALANCE` |
| Hit and air | `SPRING`, `HURT`, `DEATH`, `DROWN`, `GET_AIR`, `HANG` |

Animation names describe poses, never permissions. Drawing `SPINDASH` frames does not grant a spindash unless your archetype and `CharacterDefinition` enable it. `WAIT` is mandatory (there is no `idle` alias). See the full list in the [canonical vocabulary reference](../../characters.md#canonical-vocabulary).

Match each native *script*, not just individual stills. Sonic's `ROLL` alternates each pose frame with a solid blur frame, while `SPRING` and `HURT` are single poses. Check foot alternation and every ground-contact beat frame by frame so cycles loop cleanly.

### 2. Add slope cycles

When Sonic runs up a hill or through a loop, the game switches to rotated sprite drawings at 45, 90 and 135 degrees. `WALK` and `RUN` therefore carry four equal-length cycles in the engine's expected order, `flat`, `up45`, `steep` and `inverted`. Every frame names its angle group in `angle_set`.

![MICA's four walk cycles stacked one row each for flat, up45, steep and inverted slopes.](images/walk-slopes.png)

**Derive slopes mathematically from your flat cycle rather than generating them with an image model.** The 90-degree (`steep`) set is an exact quarter turn, and the 45- and 135-degree sets use RotSprite-style indexed rotation that never blurs or blends palette colours. In a source checkout, [`derive_slopes.py`](../../../../tools/modding/playable_art/derive_slopes.py) generates those rotated frames so you only need light hand cleanup to keep the feet seated on the slope. The [slope tests](../../../../tools/modding/test_playable_art_slopes.py) verify the result automatically.

### 3. Reuse frames with animation scripts

An animation script plays existing frame IDs in any order with explicit timings and an end action, so you never have to duplicate PNG files. MICA's `WAIT` script runs for 179 steps using only nine drawings, matching Sonic's standing pause, blink and impatient toe-tap loop.

```json
"scripts": {
  "ROLL": { "frames": ["roll-00", "roll-blur", "roll-01", "roll-blur",
                       "roll-02", "roll-blur", "roll-03", "roll-blur"], "end": "loop" }
}
```

Supported end actions are `loop`, `loop-back` (repeat the last `N` steps), `hold` and `next` (chain straight into another animation). `WALK`, `RUN`, `ROLL`, `ROLL2` and `PUSH` take their playback speed from the player's velocity, while every other animation specifies fixed tick durations. See [authoring the animation table](../../characters.md#authoring-the-animation-table) for every rule.

![MICA's flat walk cycle animated across eight frames sharing one centre.](images/walk-cycle.png)

### 4. Cover object poses with shared families

Some poses are set directly by level objects rather than normal animations, such as Angel Island's swinging vines, spinning poles or cranes. Adding a `nativeFrames` map to `frames.yaml` binds those object poses to your drawings.

```json
"nativeFrames": { "hang/0": "hang-00", "wait/stand": "wait-00", "twist/0": "native-pose-55" }
```

**Shared families** save even more work. For example, `family-float2/0` represents one phase of a floating pose reused by several host scripts. Supply each phase once, and every matching script across all three games binds to your drawings while keeping the host's own timing. Read [shared animation families](../../characters.md#shared-animation-families) and [object-owned native mapping poses](../../characters.md#object-owned-native-mapping-poses) for the complete list of keys.

### 5. Assemble and verify the sheet

From the root of an OpenGGF source checkout, assemble MICA's sheet and run the Python playable-art tests (no ROMs required).

```bash
python3 tools/modding/playable_art/assemble.py examples/mica-and-talon/art/mica/sheet target/mica-and-talon/generated
python3 -m unittest discover -s tools/modding -p 'test_playable_art_*.py'
```

**How you know it worked.** `assemble.py` prints `{"frames": 274, "maxTilesPerFrame": 30, "animations": 53}` and the Python test suite reports `OK` across all assembly, slope, scale, line-art, noise and idle checks.

**If something goes wrong.** Watch `maxTilesPerFrame` closely. Each frame must fit inside the player's pattern bank budget, or `ggfmod convert art --playable` will reject the sheet when you build the jar. Trimming empty transparent padding around wide poses usually fixes an over-budget frame.

### 6. Find what is missing with the coverage audit

A sheet can assemble cleanly and still leave rare zone animations or object poses falling back to stand-ins. In an OpenGGF source checkout, [`tools/modding/character_art_audit.py`](../../../../tools/modding/character_art_audit.py) turns ROM probe JSONs into a filterable HTML report (`index.html`) showing every host animation, direct object pose and screen surface classified as authored, aliased, fallback or not applicable, along with the exact native frame list behind any missing cycle.

*(Note that the older checkout probe runner `TestCharacterArtCoverageAudit` was retired when the main test suite was trimmed. While working on your own character, use `assemble.py`'s required-animation check, the `test_playable_art_*.py` suite, and live playtests or captures from [part 9](09-proving-it.md) to spot any pose still falling back to `WAIT`.)*

## How fallbacks keep partial sheets playable

Whenever the game requests an animation your sheet does not supply, OpenGGF uses the host's safe stand-in for that pose (for example, `STOP` and `SKID` can share one authored pose), falling back to `WAIT` if the stand-in is missing too. A missing pose never crashes the engine and never flashes Sonic's or Tails' sprite by mistake, so you can playtest a partial sheet early and fill in rarer poses gradually.

<details>
<summary>Tails-archetype characters use Tails' animation vocabulary</summary>

A `TAILS_ALONE` sheet binds to the host's native Tails scripts (with their own phase counts and loop points) rather than Sonic's. That is why TALON's sheet authors flight families (`TAILS_FLY`, `TAILS_FLY_CARRY`, `TAILS_SWIM` and their variants) that MICA does not need. Hosts without a native Tails route (such as Sonic 1) fall back to their default vocabulary.

</details>

<details>
<summary>Hotspots, ground contact and the tile budget</summary>

- Every frame's hotspot is the engine centre measured from the image's top-left corner (`top_left = centre - hotspot`). MICA's standing feet end at `centre + 18`, making `centre + 19` the exclusive bottom edge. Spin-balls are centred.
- On slopes, a rotated frame's furthest opaque pixel along the slope normal must not poke past the native frame's footprint. `test_playable_art_slopes.py` enforces this on every slope frame.
- `assemble.py` slices each frame into hardware-style pieces of at most 32×32 pixels. MICA's largest frame takes 30 tiles.

</details>

<details>
<summary>Where MICA's production records live</summary>

Every frame entry in `frames.yaml` carries a short note recording how it was made. The recipes behind those notes live under [`production/mica/`](../../../../examples/mica-and-talon/production/mica), including `native-pose-core.json` for the core set, `motion.py` for run, spring and wait refinements, and dated batch folders for later families. Avoid re-running older batch recipes over approved art, because some rebuild superseded manifests.

</details>

Next up is **[Part 5, moves and the duo](05-moves-and-duo.md)**, where Java hooks give MICA her homing attack and pair her with TALON.
