# Task recipes

Use this page when you know what you want to build and need the best place to start. Each recipe has
a small first change, the reason for doing it that way, and what to test. They assume you've
[set up the kit](getting-started.md) and finished [the object lesson](quickstarts/object.md) or
something like it. If you haven't written a mod before, choose a lesson from the
[handbook's front page](index.md) instead.

| I want to | Start with |
|---|---|
| [Put a badnik in an original level](#badnik-in-a-stock-act) | A placement plan, or a swap for an original enemy |
| [Change how one character moves](#one-characters-movement) | A small edit to that character's physics |
| [Stop the game while a menu is open](#hold-gameplay-for-a-menu) | A frame controller |
| [Keep an upgrade between sessions](#persistent-upgrade) | A save slot in the mod's own storage |
| [Reuse an original enemy with a twist](#parameterized-native-enemy) | A ready-made enemy factory |
| [Build an original act or campaign](#original-act-or-campaign) | The level editor |

These words come up a lot.

- **Stock** and **native** both mean from the original game.
- A **factory** is a small piece of code that makes a new object when the engine asks for one.
- An **owner** is the mod that added something. The engine works this out itself.
- **Rewind** takes the game back a few seconds. Anything that can change during play has to be saved
  for it, which is called **capturing** the state.

Read one recipe and the source it links to before you write anything. Only use classes that the API
documents. An engine class isn't part of the API just because your code can see it, and the kit's
build rejects unsupported ones.

## Badnik in a stock act

### Start here

Follow [the object lesson](quickstarts/object.md). It registers an enemy and places it in Emerald
Hill with one call.

```java
context.registerLevelPlacementPlan(0, new LevelPlacementPlan(
        new LevelPlacementPlan.Bounds(240, 620, 280, 660),
        List.of(),
        List.of(new LevelPlacementPlan.ObjectAddition("sample-badnik", 260, 644, 0, 0))));
```

This works for Sonic 2 and Sonic 3 & Knuckles. The first number picks the level, and positions are
the centre of the object. Any original ring inside `Bounds` disappears unless you list it, so keep
the box small. See [native placements](content-mods.md#bounded-native-placements) for the limits.

### Swap an original enemy for yours

This keeps the original position and changes what appears there. It uses `decodedLevelPatch` with
[LevelPatch](../../src/main/java/com/openggf/level/LevelPatch.java).

```java
context.decodedLevelPatch("my-swap", LevelPatch.empty().nativePlacements()
        .forZone(zone)
        .select(spawn -> spawn.x() == originalX && spawn.y() == originalY)
        .bind("sample-badnik"));
```

`select` picks the original objects to replace and `bind` names your factory. `forZone` covers every
act in the zone, so make `select` exact or use `whenInventory` to check which act you're in. The
`register` and `nativeOpening` methods in
[SecondStrikeMod](../../examples/second-strike/src/main/java/secondstrike/SecondStrikeMod.java) show a
real one.

### Why do it this way

The level loads exactly as it always did, with its own terrain, events and art. You only change the
list of objects. `nativePlacements()` can add your objects, swap in your factories and choose which
original rings to keep. It can't move, delete or rewrite original objects in other ways.

`LevelPatch` also has `addObject`, but take care with it. It puts new objects at the end of the
level's list. Sonic 1, 2 and 3 & Knuckles read that list in order, so an object added near the start
of a level may never appear. Use a placement plan for those.

If you need to change much more, experts can assemble a level through
[GameModule](../../src/main/java/com/openggf/game/GameModule.java) and
[MutableLevel](../../src/main/java/com/openggf/level/MutableLevel.java)`.snapshot`. That doesn't promise
that the zone's original scripts will still work, so you'd have to test events, camera, water,
collision and reloading yourself.

### Write the enemy

Start from [SampleBadnik](../../src/test/resources/mods/sample-mod-src/project/src/main/java/example/phase2sample/SampleBadnik.java).
Use `services()` only after the constructor has finished. Keep changing values in fields on the
object, never in `static` ones. Keep `ModRewindRecreatable`, and never give your object one of the
original numeric ids.

### Check it

- The enemy appears in the right act and nowhere else.
- It can be beaten, it can hurt you, and it behaves after you lose a life and come back.
- Rewinding past its defeat brings it back in the right state.

Seeing no errors when it registers doesn't prove that it's in the level.
[TestNativeDecodedPlacementPatchHost](../../src/test/java/com/openggf/mods/code/TestNativeDecodedPlacementPatchHost.java)
shows how the engine tests the rules for patches.

## One character's movement

### Start here

Change the numbers for one character and leave everyone else alone. Return this from a
[DelegatingGameModule](../../src/main/java/com/openggf/game/patch/DelegatingGameModule.java), which
passes everything else through to the original game.

```java
@Override public PhysicsProvider getPhysicsProvider() {
    return super.getPhysicsProvider().transform("sonic"::equals, p -> p.withMax(0x0C00));
}
```

That doubles Sonic's normal top speed, which is `0x0600` in Sonic 2. To put it in the game, register a
[GamePatch](../../src/main/java/com/openggf/game/patch/GamePatch.java) whose `apply` method returns
your module. `SampleCharacterPhysicsPatch.java` in the [character starter](quickstarts/character.md)
is a short example of one.

### Why do it this way

[PhysicsProvider](../../src/main/java/com/openggf/game/PhysicsProvider.java)`.transform` edits the
values the game already uses. It keeps effects such as water and speed shoes, and it also edits the
separate starting values that some games have.
[PhysicsProfile](../../src/main/java/com/openggf/game/PhysicsProfile.java)`.toBuilder()` lets you change
several numbers at once. Pass the `base` module that `apply` gives you to your own module's
constructor, then start from `super` as the code above does. That way your mod can work alongside
others. Use the patch's `activatesFor` method to decide which launches it applies to.

This only changes numbers. For a new character or a new move, use the
[character lesson](quickstarts/character.md) and the [character reference](characters.md).

### If the change is an upgrade

A fixed change has nothing extra to save. If the player earns it, the effect during play has to be
captured for rewind, and the purchase belongs in storage. The
[persistent upgrade recipe](#persistent-upgrade) covers both halves.

### Check it

- The right character is faster and another character isn't.
- It's still right after losing a life, in water and with speed shoes. In Sonic 3 & Knuckles, check
  the start of a level too.
- Rewinding and playing forward again gives the same result.

[TestPhysicsProfileEditing](../../src/test/java/com/openggf/game/TestPhysicsProfileEditing.java) tests
the numbers. Only playing a level shows how they feel.

## Hold gameplay for a menu

### Start here

Write a [GameplayFrameController](../../src/main/java/com/openggf/game/mode/GameplayFrameController.java).
The engine asks its `beforeFrame` method what to do on every frame.

```java
@Override public GameplayFrameDisposition beforeFrame(CourseControl course, LogicalInputSnapshot input) {
    return menuOpen ? GameplayFrameDisposition.HOLD
                    : GameplayFrameDisposition.ADVANCE_NATIVE_INPUT;
}
```

`HOLD` freezes the world, and `ADVANCE_NATIVE_INPUT` gives the player normal control. This is the
part that decides whether to advance. Your controller must also implement
`beforeTick(CourseControl, LogicalInputSnapshot)`, `afterTick(CourseControl, boolean)` and
`RewindSnapshottable` with your snapshot type. Register it with a
[GameServiceBundle](../../src/main/java/com/openggf/game/GameServiceBundle.java) through
`ModContext.registerServiceBundle`, using `builder().frameController(localKey, controller)`. That also
connects it to rewind, so use the same controller object for both.

### Why do it this way

The level stays loaded behind the menu and carries on from the same moment. `HOLD` stops physics,
objects, clocks, animation and ordinary art loading. Fades, title cards and the engine's own pause
still follow their own rules, which are in the
[controlled level reference](content-mods.md#controlled-level-modes-and-course-views).

Two similar options cause confusion. `ADVANCE_CONTROLLED` runs the game with input that you supply,
which is no input at all by default. If you use the default `beforeFrame`, returning `true`
from `beforeTick` selects `ADVANCE_CONTROLLED`. To pass through player input, return
`ADVANCE_NATIVE_INPUT` from your own `beforeFrame` as shown above.

### Look after the menu

- Capture whether the menu is open, what's selected and which buttons were already down.
- Create a new controller each time the engine asks for the bundle, and close anything it opened when
  the session ends.
- Draw the menu in `drawOverlay`. Use `presentationPaused()` if the sound should pause too.
- Follow the [interface design guidance](../../.agents/skills/ui-design-language/SKILL.md) for a menu
  that fits in with the engine's own.

If your whole game is a full-screen menu or board, use a [mod scene](guides/mod-scenes.md) instead. It
doesn't need any of this.

### Check it

- Open, hold and close the menu, and check that nothing in the level moved.
- Close it with a button held down, and check that Sonic doesn't jump by accident.
- Rewind across the menu and play forward again.
- Look at the picture and listen to the sound separately.

[TypingHedgehogMod](../../examples/typing-of-the-hedgehog/src/main/java/typinghog/TypingHedgehogMod.java)
shows a real bundle, though the game around it is large.
[TestOwnerFrameDisposition](../../src/test/java/com/openggf/mods/code/TestOwnerFrameDisposition.java)
covers how the engine handles each answer.

## Persistent upgrade

### Start here

Decide which facts have to survive after the game closes, and save only those. "The player owns the
double jump" is one. "The player is in the middle of a double jump" isn't.

1. Get [ModStorage](../../src/main/java/com/openggf/mods/ModStorage.java) from `ModContext.storage()`
   and keep hold of it.
2. Write a [ModSaveCodec](../../src/main/java/com/openggf/mods/state/ModSaveCodec.java), which turns
   your data into a file and back. Put a version number in the file from the first day.
3. Keep one [ModSaveSlot](../../src/main/java/com/openggf/mods/state/ModSaveSlot.java) that uses it.
4. Load once when your mod or scene starts. Save when a purchase or reward is final.

### Why do it this way

Rewind can undo what happens in a level, but it can't undo a file on disk. If you saved every time the
player touched a reward, they could rewind and collect it again. Give each reward its own fixed name,
and keep a list of the ones already paid out that rewind doesn't touch. Temporary effects go the other
way. Capture those with
[GameServiceBundle](../../src/main/java/com/openggf/game/GameServiceBundle.java)`.capturedService`.

### When saving goes wrong

- Check `saved()` before you tell the player that it worked.
- If it failed, the slot keeps the data. Use `pending()` and `retry()` to write it again, and don't
  charge for the purchase a second time.
- Loading can report `VALID`, `CORRUPT` or `INCOMPATIBLE`. Don't write over a file you can't read. Call
  `allowReplacement()` only after the player has chosen to start again.

Each file is written safely, but several files aren't saved as one step.

### Check it

- Start fresh, buy the upgrade, close the game and open it again.
- Try a damaged file, a file from a newer version and a save that fails.
- Rewind to just before and just after a purchase. Nothing should be charged or awarded twice.

The [saving reference](guides/creator-helpers.md#captured-state-and-persistent-settings) has the full
rules, and Three Islands has a [real save format](../../examples/three-islands/src/main/java/threeislands/core/SaveCodec.java)
to learn from. [TestModSaveSlot](../../src/test/java/com/openggf/mods/state/TestModSaveSlot.java) tests
failure and recovery. Saving through `ModStorage` directly is possible, but you'd have to handle those
failures yourself.

## Parameterized native enemy

### Start here

Some original enemies come with a ready-made factory and a short list of approved changes. The
Caterkiller Jr from Sonic 3 & Knuckles is one, and you can make it twice as long.

```java
context.registerObject("long-caterkiller", (spawn, registry) ->
        CaterkillerJrFactory.create(spawn, CaterkillerJrRecipe.DOUBLE_LENGTH));
```

Then place it with either method from [the first recipe](#badnik-in-a-stock-act).
[SecondStrikeCaterkiller](../../examples/second-strike/src/main/java/secondstrike/enemies/SecondStrikeCaterkiller.java)
is a complete example.

### Why do it this way

The original enemy is several objects working together. The engine's
[factory](../../src/main/java/com/openggf/mods/objects/CaterkillerJrFactory.java) looks after its
movement, its body parts, its collisions and rewind. Copying that code or extending the enemy's own
class would leave all of it to you.

The choices are deliberately few.
[CaterkillerJrRecipe](../../src/main/java/com/openggf/game/sonic3k/objects/badniks/CaterkillerJrRecipe.java)
offers `STOCK` and `DOUBLE_LENGTH`, and nothing for speed, art or the timing of its shots. It also
needs the Caterkiller Jr and Monkey Dude art to be loaded, which normally means Angel Island. It won't
work in just any zone.

If you want something the factory doesn't offer, write your own enemy or ask for the API to be extended.
Matching an original enemy exactly takes research into the ROM. Inventing your own rules doesn't.

### Check it

- Fight it in each zone you're supporting, and check that the player can still get past.
- Make sure every body part goes when it's beaten.
- Leave the screen and come back, then rewind through the fight.

[TestCampaignNativeFactories](../../src/test/java/com/openggf/mods/objects/TestCampaignNativeFactories.java)
tests the factories themselves.

## Original act or campaign

### Start here

Use the [level editor](../guide/creating/level-editor.md) before you write any code.

1. Make a level and press **F5** (**Playtest from level start**).
2. Put the goal, `openggf:authored-goal`, where the act should end. The editor doesn't add one for you.
3. Add your saved levels to **Campaign levels** in order, then choose **Export playable campaign**.

That gives you a finished mod without any Java. Every level in the campaign has to use the same game and
the same team, and the last one ends with the credits. These campaigns begin from a save screen, so a
Sonic 2 one needs [the borrowed screen](quickstarts/zone.md#3-walk-into-your-level). The
[two-act guide](guides/two-act-campaign.md) has the details.

### When you need Java

Use code if your level needs its own events, water or animation, or if it should appear between original
zones. The [zone lesson](quickstarts/zone.md) shows the smallest version. For more than one act,
[ModZoneContribution](../../src/main/java/com/openggf/mods/code/ModZoneContribution.java)`.multiAct`
takes the levels in order, and `withRuntime` creates the
[ModZoneRuntimeServices](../../src/main/java/com/openggf/game/modzone/ModZoneRuntimeServices.java) for each
one. Read the `register` method in
[TideCircuitMod](../../src/test/resources/mods/sample-two-act-campaign-src/project/src/main/java/example/tide/TideCircuitMod.java)
first.

- Choosing a game to build on doesn't bring its zone events with it. Your level starts plain.
- Keep a zone's name the same between versions, because saves use it. Don't save its number.
- Create fresh event code on each load. Keep changing values in `ZoneRuntimeState` and events in
  `RewindableZoneEvents`, so rewind can restore them.
- Original Sonic 2 signposts don't work in later acts. Tide Circuit uses its own finish gate, which calls
  `ObjectServices.advanceToNextLevel()` after the results.

For a game that needs no ROM, start with the [standalone lesson](quickstarts/standalone.md).
[StandaloneGameSpec](../../src/main/java/com/openggf/game/StandaloneGameSpec.java) describes the whole
game, and experts can extend `AbstractStandaloneGameModule` instead.

### Check it

- Finish each act by itself, then play the whole campaign from a new game.
- Test checkpoints, losing a life, saving and loading, and rewind in every act.
- Repeat that for each character and screen shape you say you support.

[TestModZoneLoader](../../src/test/java/com/openggf/mods/code/TestModZoneLoader.java) covers loading and
saves. The [level testing standard](../guide/contributing/level-test-standard.md) and the
[Tide Circuit checklist](../architecture/validation/levels/tide-circuit.md) show how thorough a full test
can be. A level that loads hasn't been shown to work from start to finish.

## Focused verification and evidence

Test the exact JAR you're going to share. Keep the engine, SDK and testkit
from the same kit. If you use a development build, record its commit too.

1. Build it and read every finding, including warnings.
2. Play the part you changed, following the **Check it** list in the recipe.
3. Add an automated test for anything that would be easy to break again. The
   [testing guide](testing.md) explains how, using the testkit in the kit.
4. Write down what you tested, which ROM you used and what you didn't get to.

If a test needs a ROM and can't find it, it may be skipped and the run can still pass. Look at the list of
skipped tests before you trust the result.

### If you're working in the OpenGGF source

The test classes linked above are in the engine's repository, not the kit. Run the ones that match your
change through the project's queue.

```sh
python3 tools/testing/maven_queue.py -Dmse=off -Dtest=TestPhysicsProfileEditing test
```

Tests that need a ROM find a verified copy in the project folder. You can point to another one with an
absolute path, such as `-Dsonic2.rom.path=/absolute/original.gen`. In a report, give the command, the
commit, the tests that ran, anything skipped and what's still untested.
