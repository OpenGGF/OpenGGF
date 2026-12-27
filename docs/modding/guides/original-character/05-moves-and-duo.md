# Part 5, moves and the duo

*[MICA and TALON tutorial](README.md), part 5 of 9. Checkpoint is the finished example's [`MicaCharacter`](../../../../examples/mica-and-talon/src/main/java/micaandtalon/MicaCharacter.java) and [`TalonCharacter`](../../../../examples/mica-and-talon/src/main/java/micaandtalon/TalonCharacter.java).*

| You build | You learn | Checkpoint |
| --- | --- | --- |
| MICA's homing attack, TALON's flight, carry and divebomb, and TALON following MICA | `onMovementTick`, `onAbilityActivate`, `HomingAttack`, the Tails archetype, default sidekicks and carry alignment | `examples/mica-and-talon` |

Adding a signature move takes surprisingly little Java. OpenGGF already handles the messy parts (target scanning, hit detection, enemy defeat, camera lag and rewind), so your character class only decides *when* to trigger the move.

![MICA animated in a level, jumping so the target reticle locks onto a Rhinobot before she strikes it as a spinning shell with a jade after-image.](images/mica-homing.png)

## Try the finished duo first

Before reading the code, launch the finished example and try both moves yourself.

From an unpacked **creator kit** root, run this command.

```bash
python3 tools/build_project.py examples/mica-and-talon --run --s3k /absolute/path/to/your/s3k.gen
```

From an OpenGGF **source checkout** root, run this command.

```bash
python3 examples/mica-and-talon/build.py --run
```

If a game starts automatically, hold Escape to return to the game list.
Choose **Sonic 3 & Knuckles**, open **Game Setup → Team** and choose **MICA**
on the first card. Check that **TALON** follows her. Choose **Done**, save
any changes and start Angel Island. Jump near a badnik and tap Jump again
in mid-air to watch MICA home in on it.

For solo flight, go back to **Team**. Put **TALON** first and remove each
follower with **Advanced → Remove**. Save your changes and start again.

## Steps

### 1. MICA's homing attack

Two short hooks on `AbstractPlayableSprite` wire up the homing attack. `onMovementTick` runs once every live gameplay tick before movement input, so MICA asks the engine to display a target reticle whenever she is airborne. `onAbilityActivate` fires when the player presses Jump again in mid-air, triggering the strike.

```java
// MicaCharacter.java
@Override
protected void onMovementTick() {
    HomingAttack.requestReticle(this, getAir());
}

@Override
protected boolean onAbilityActivate(boolean up, boolean down, boolean left, boolean right) {
    // The S3K form gate owns an eligible transformation press before her strike.
    if (getSuperStateController() != null && getSuperStateController().activateFromAirAbility())
        return true;
    // Only Hyper Gilded strikes are Instagib (one-hit bosses, blown-apart badniks).
    return HomingAttack.start(this, poweredTier() == SuperFormProfile.Tier.HYPER
            ? HomingAttack.Mode.INSTAGIB : HomingAttack.Mode.HOMING);
}

// Jade strike colours, read from art/mica/powered/effects/effects.txt (part 7).
@Override
public StrikeTrailStyle strikeTrailStyle() {
    return trail;
}
```

Returning `true` tells the engine that your move consumed the button press. With a locked target, `HomingAttack.start` strikes it and refreshes the air-action latch so hits can chain together. With no target in range, it performs a short forward air-dash. If you only want to strike when a target is locked (letting a native air move handle empty air), call `HomingAttack.startIfTarget` instead.

The strike animations come straight from MICA's sheet, using `HOMING_DIVE` plus five directional keys (`HOMING_DIVE_FORWARD` through `HOMING_DIVE_DOWN`). OpenGGF picks the matching direction automatically, as documented in the [animation table](../../characters.md#authoring-the-animation-table).

**How you know it worked.** In a level, MICA jumps, a target reticle snaps onto a nearby badnik, and pressing Jump again launches her straight into it with a jade trail.

### 2. TALON, letting the Tails archetype do the flying

TALON's `CharacterDefinition` differs from MICA's in four key arguments.

```java
// TalonCharacter.java (excerpt)
SidekickRespawnStrategy::tails,          // fly back in when lost, like Tails
PlayerCharacter.TAILS_ALONE,             // Tails' route, touch attacks and rolling rules
SecondaryAbility.FLY,                    // the shared flight model
Set.of(
        CharacterDefinition.MovementAbility.SPINDASH,
        CharacterDefinition.MovementAbility.CROSS_GAME_FLIGHT,   // flight in S1 and S2 too
        CharacterDefinition.MovementAbility.SUPER_FLIGHT_LIFT),  // stronger flaps when Solar
```

Flight physics, fatigue, swimming and carrying are all engine-owned, so TALON writes none of them. Because Sonic 1 and Sonic 2 do not give Tails flight natively, `CROSS_GAME_FLIGHT` explicitly switches on the shared flight model in those games too.

### 3. TALON's divebomb

TALON only requests the target reticle while **Down** is held in the air, and divebombs when the player presses **Down + Jump**. Pressing Jump on its own returns `false`, leaving his normal wing flap untouched.

```java
@Override
protected boolean onAbilityActivate(boolean up, boolean down, boolean left, boolean right) {
    if (getSuperStateController() != null && getSuperStateController().activateFromAirAbility())
        return true;
    return getAir() && down && HomingAttack.divebomb(this, HomingAttack.Mode.HOMING);
}
```

With no target locked, `divebomb` swoops steeply forward and downward.

![TALON animated in Angel Island, flapping his wings to climb before folding them back and stooping onto a badnik.](images/talon-flight-divebomb.png)

**How you know it worked.** Playing as TALON, tapping Jump mid-air flaps normally, while holding Down and tapping Jump folds his wings into a fast divebomb.

### 4. Pairing TALON behind MICA

The final argument of `MicaCharacter.definition(...)` names her default sidekick.

```java
// MicaCharacter.definition(...), last argument
CharacterKey.mod(owner, "talon"));
```

Selecting MICA in **Game Setup** now pairs TALON behind her by default, while players can still switch to playing solo if they prefer. Two rules apply. A default sidekick must belong to the same mod, and a `SONIC_ALONE` leader cannot declare one. Because Sonic 1 has no stock sidekick slot, the example's game patch turns sidekicks on there (`supportsSidekick()` in [`GildedSettings.java`](../../../../examples/mica-and-talon/src/main/java/micaandtalon/GildedSettings.java)).

### 5. Lining up the carry pose

When TALON flies beside MICA, MICA can jump into his grip to be carried through the air. The engine holds the carried player exactly **28 pixels** below the carrier's centre, so both sets of drawings must meet cleanly at that spacing, with TALON's shoes gripping MICA's raised gloves. TALON's `TAILS_FLY_CARRY` frames and MICA's `TAILS_CARRIED` family were drawn and verified together.

![Angel Island shown stock and modded. On the left, Tails carries Sonic by the hands. On the right, TALON carries MICA by her raised gloves, gripping with his shoes.](images/carry.png)

**How you know it worked.** On every wingbeat frame, the carrier's feet and the carried character's hands meet cleanly with neither a gap nor awkward overlap. In a source checkout, [`production/mica/carry-contact-check.json`](../../../../examples/mica-and-talon/production/mica/carry-contact-check.json) records the measured clearance across every pairing of carrier and carried frames.

<details>
<summary>Why TALON redirects his flight animation scripts</summary>

Native flight picks Tails' stock flight scripts by ID. Because TALON's sheet uses his own integrated wing frames with his own timing, `TalonCharacter` installs them as private animation scripts starting at `0x200` (above native and homing IDs) and redirects active flight poses there. It asks `TailsFlightController.selectAnimation(carrying)` which flight state is active, so it never duplicates fatigue, swimming or carry rules. Read `installFlightArt` in `TalonCharacter.java` for the exact details, including the 256-frame relocation offset for native pose aliases.

</details>

<details>
<summary>State, rewind and fault boundaries</summary>

Targets, active strikes, air-action latches and their rewind snapshots all live in the engine world rather than on your sprite, so neither class stores them. If a custom action of your own keeps state, store it in instance fields and save/restore it through the subclass rewind hooks (never put gameplay objects in `static` fields). Every hook executes inside the mod's fault boundary, meaning an uncaught exception logs a finding and disables the mod on the next launch. See the [failure, rewind and acceptance checklist](../../characters.md#failure-rewind-and-acceptance-checklist).

</details>

Next up is **[Part 6, every screen](06-every-screen.md)**, where MICA and TALON take over the HUD, signposts, results, title screens, title music and special stages.
