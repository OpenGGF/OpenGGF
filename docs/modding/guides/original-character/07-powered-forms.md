# Part 7, powered forms

*[MICA and TALON tutorial](README.md), part 7 of 9. Checkpoint is the finished example's [`MicaGilded`](../../../../examples/mica-and-talon/src/main/java/micaandtalon/MicaGilded.java) and [`TalonSolar`](../../../../examples/mica-and-talon/src/main/java/micaandtalon/TalonSolar.java).*

| You build | You learn | Checkpoint |
| --- | --- | --- |
| MICA's Open Cone Gilded form (plus Prism Gilt Hyper) and TALON's Corona Crest Solar form across all three games | `SuperFormProfile`, Mega Drive palette cycles, powered sheets, game gates and particle effects | `examples/mica-and-talon` |

Super Sonic is built mainly from palette cycling, fading blue into shimmering gold, plus altered sprites where his quills spike upwards. Your character's powered form works the exact same way, swapping in your own palette rows and optional redrawn poses (MICA's jade scales flare open like a pine cone). Collect all the Chaos Emeralds and 50 rings, press Jump in mid-air, and she transforms.

![Six close-ups of MICA transforming in Angel Island showing her airborne, curled tight in jade plates, gold light shining through the seams, a white flash silhouette, her gold plates snapping open, and finally settled.](images/gilded-transform.png)

## Steps

### 1. Opt into powered forms

Two arguments on `CharacterDefinition` switch powered forms on, setting `supportsSuperForm` to `true` and supplying a prepared `SuperFormProfile`.

Inside the example's `MicaCharacter.definition`, keep the factory that
sets the trail. The last seven arguments after `true` supply art, palette,
abilities, the underwater palette, presentation, the powered profile and the partner.

```java
CharacterKey key = CharacterKey.mod(owner, "mica");
return new CharacterDefinition(
        key, "MICA", (code, x, y) -> {
            var mica = new MicaCharacter(code, x, y);
            mica.trail = trail;
            return mica;
        },
        null, PlayerCharacter.SONIC_AND_TAILS, SecondaryAbility.NONE, true,
        ignored -> materialized.art(), ignored -> materialized.palette(),
        Set.of(CharacterDefinition.MovementAbility.SPINDASH), null,
        ignored -> presentation, ignored -> gilded,
        CharacterKey.mod(owner, "talon"));
```

Build the profile during `register(ModContext)` and return that already-loaded instance from the supplier. OpenGGF closes the mod's asset root once registration ends, so reading files inside the supplier later would fail.

### 2. Define one form per game and tier

`SuperFormProfile` maps each `GameId` to its available tiers (`SUPER`, plus `HYPER` in Sonic 3 & Knuckles). Each `Form` record pairs your palette rows, timing, powered physics, optional redrawn sheet and particle effects.

```java
// MicaGilded.java (Sonic 3 & Knuckles Super form)
new SuperFormProfile.Form(
        fade,                                    // fade rows played while transforming
        colors.get("s3k"),                       // cycle rows repeated while powered
        List.of(),                               // underwater cycle (empty derives from the zone)
        7,                                       // ticks per cycle row
        2,                                       // ticks per fade row
        PhysicsProfile.SONIC_3K_SUPER_SONIC,     // powered physics
        CanonicalAnimation.SUPER_TRANSFORM,      // transformation animation
        Map.of(),                                // animation overrides
        false, false,                            // no after-images, no Sonic stars
        s3kBank,                                 // optional powered drawings
        gilded);                                 // optional strike colours and particles
```

MICA's Hyper form reuses the same `s3kBank` drawings, cycles her `hyper` Prism Gilt rows (gold, white-hot, gold, jade, gold, rose-gold), turns on `afterImages` (`true`) for the native Hyper echo trail, and loads the denser `hyper` effects. Her homing attack turns into Instagib (one-shotting bosses and shattering badniks) only in `HYPER`, while `SUPER` Gilded keeps her normal homing strike. During a Hyper strike, `PoweredEffects.strikePalette` holds her jade row while `StrikeTrailStyle.echoPhaseSlot` tints each spawned after-image with the cycle colour active when it appeared, creating banded echoes.

### 3. Author the Mega Drive colour rows

Each palette row holds sixteen Mega Drive colour words written in hexadecimal as `0BGR` (blue, green, red, each digit even from `0` to `E`, matching the 8-step colour ladder from part 1). Rows live in a plain-text table beside the powered art, one row per line.

```text
# bank followed by sixteen Mega Drive colour words, in animation order.
fade 000 222 440 660 680 8A2 AC6 8CE 6AC 68A 44E 22A EEE CCC 88E 024
```

[`art/mica/powered/palettes.txt`](../../../../examples/mica-and-talon/art/mica/powered/palettes.txt) holds 6 `fade` rows, 9 `s2` rows, 9 `s3k` rows and 18 `hyper` rows. Only indices `2` to `6` (her plates) change, leaving her face, belly, gloves and boots untouched. The fade is front-loaded and the transformation's white flash beat uses bright white and cream so her plates are already gold when they snap open. Native Super fades step evenly across the transformation instead (cited inside [`powered_palettes.py`](../../../../examples/mica-and-talon/production/powered_palettes.py)).

In a source checkout, verify that the generated palette tables and Java sync helpers are up to date (no ROM required).

```bash
python3 examples/mica-and-talon/production/powered_palettes.py --check
python3 tools/modding/playable_art/gilded_java.py --check
python3 tools/modding/playable_art/solar_java.py --check
```

**How you know it worked.** All three `--check` commands exit cleanly with status `0` and no diff errors.

### 4. Redraw only the poses that change shape

A palette swap alone is valid for a simple powered form. Wherever your character's silhouette changes (like MICA's flared Open Cone plates or TALON's Corona Crest feathers), attach a `PoweredPlayableSheet` built from a second `.ggfp` bank. MICA's Sonic 2 and Sonic 3 & Knuckles powered banks live in [`art/mica/powered/`](../../../../examples/mica-and-talon/art/mica/powered), baked alongside her normal sheet.

Rather than redrawing all 274 frames, list which normal animations to reuse whole as aliases and remove only the ones you redrew.

```java
var aliases = EnumSet.allOf(CanonicalAnimation.class);
aliases.removeAll(Set.of(
        WALK, RUN, PUSH, WAIT, BALANCE, DUCK, SUPER_TRANSFORM, ROLL, ROLL2));
// Sonic 3 & Knuckles also removes BLINK, BALANCE2, BUBBLE and FLY
return new PoweredPlayableSheet(art, aliases, phaseAliases);
```

`phaseAliases` does the same for single phases of shared families. Any pose left unauthored falls back automatically to the normal sheet. TALON's Solar bank redraws his common poses with a flame crest, lowered goggles and flame-tipped wings sized to his standing skull height, while rarer poses stay normal-bank aliases just like native Super Tails.

### 5. Know each game's transformation gates

| Game | How the form triggers | Notes |
| --- | --- | --- |
| Sonic 1 | Six Chaos Emeralds and 50 rings, then the jump-apex trigger | **Mod-defined**, since Sonic 1 has no native Super form. Plays the invincibility theme. |
| Sonic 2 | Seven Chaos Emeralds and 50 rings, then the jump-apex trigger | Native trigger and ring drain |
| Sonic 3 & Knuckles | Seven Chaos Emeralds for Super, seven Super Emeralds for Hyper, then the air-ability press | Native shield and invincibility gates |

MICA also registers a mutator overlay, `GildedSettings`, letting players relax or adjust those emerald and ring requirements per game. TALON's Solar enables `SUPER_FLIGHT_LIFT` (doubling his flap strength only while Solar) and omits the Hyper tier.

### 6. Add custom trails and sparkles

`PoweredEffects` adds custom strike trails and pixel-art particles driven by triggers. MICA keeps hers in one text file, [`art/mica/powered/effects/effects.txt`](../../../../examples/mica-and-talon/art/mica/powered/effects/effects.txt), loaded by `EffectsTable`.

```text
# trail <set> <ember-hot> <ember-mid> <ember-cool> <echo-tint|none> <density%>
trail super FFFFDB FFDB49 DB9224 FFD040 100
front super B66D00 23 5 120 8          # heat front, outer haze first

particle glint 3                       # four-point glint cycling small, medium, large, medium
frame 2 2
..4..
..5..
45654
..5..
..4..
# ... three more frames

# emitter <set> <TRIGGER> <particles> <count> <interval> <RING|SCATTER>
#         <offset-x> <offset-y> <radius> <speed-x> <speed-y> <jitter> <gravity> <life>
emitter super TRANSFORM glint 16 1 RING 0 0 6 0x380 0 0x20 0 30
emitter super FAST glint,twinkle 1 4 SCATTER -8 -6 12 -0x80 0 0x50 0 24
```

Each non-dot character in a particle grid is a hex palette index on MICA's live palette row, so her glints shimmer automatically along with her gold or Prism Gilt cycle. Her normal jade strike trail comes from the `normal` set via `strikeTrailStyle()`. TALON's table sheds sun-ember motes in flight, a burst on every wing flap, a flare ring on transformation and a heat trail during divebombs. See [strike colours and powered effects](../../characters.md#strike-colours-and-powered-effects) for every trigger and budget limit.

## Check the transformation in a capture (source checkout)

You can test the transformation in-game (using `GildedSettings` or Level Select/Debug Mode), or capture it headlessly in a source checkout with `GameplayCaptureTool` once `examples/mica-and-talon/build.py` has built `target/mica-and-talon/mica-and-talon.jar`.

```bash
python3 tools/testing/maven_queue.py exec:java "-Dexec.mainClass=com.openggf.tools.InputLogAuthorTool" \
  "-Dexec.args=--inline '30 -; 1 A; 20 -; 1 A; 40 -; repeat 8 { 1 R+A; 16 R }; 120 R' --out target/capture/transform.txt"
python3 tools/testing/maven_queue.py exec:java "-Dexec.mainClass=com.openggf.tools.GameplayCaptureTool" \
  "-Dexec.args=--game s3k --zone aiz --act 1 --x 7100 --y 900 --rings 70 --emeralds 1111111 \
    --mod target/mica-and-talon/mica-and-talon.jar --main mica-and-talon:mica \
    --input target/capture/transform.txt --out-dir target/capture/gilded"
```

The first command writes the inputs to jump, transform in mid-air and chain strikes. [Part 9](09-proving-it.md#5-film-it) shows a two-player recording. Switching `--emeralds 1111111` to `--emeralds 3333333` (seven Super Emeralds) triggers Hyper Gilded and Instagib strikes.

![Hyper MICA animated as a plated ball flashing white-hot, gold, jade and rose-gold, striking Angel Island badniks with Instagib while holding her jade colour and leaving banded echoes.](images/gilded-instagib.png)

**How you know it worked.** The capture frames show the jade-to-gold fade under the white flash, followed by a steady shimmering cycle and custom particles shedding during fast movement and strikes.

<details>
<summary>What the engine's super-state controller owns</summary>

The engine's `SuperStateController` manages the palette cursor, transformation phase, active tier, ring drain and swapping between normal and powered sheets, restoring all of it on rewind and art reloads. Your ability hooks can check `isSuperSonic()` (true from transformation onwards) and `poweredTier()` (`SUPER`, `HYPER` or `null`). See [ability and super-form rules](../../characters.md#ability-and-super-form-rules) for every constraint.

</details>

<details>
<summary>Powered palettes underwater and in endings</summary>

Powered ending poses read the active form palette automatically, so Gilded MICA appears in gold during her Super ending ([part 8](08-competition-reels-endings.md)). Passing an empty list for underwater cycle rows lets OpenGGF derive underwater colours from each zone's dry and water palettes, tracking zone changes and palette cycles automatically. Only supply custom underwater rows if the derived tint clashes with your colours.

</details>

Next up is **[Part 8, Competition, reels and endings](08-competition-reels-endings.md)**, covering the final optional surfaces.
