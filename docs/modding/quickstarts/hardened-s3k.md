# Change a finished encounter

This is the last lesson, and the hardest. Instead of a starter you'll use **Post Two Ambush**, a
complete example that adds one short fight to Mushroom Hill in Sonic 3 & Knuckles. You'll play it,
change its timing, and then look at how it's put together.

Finish [the object lesson](object.md) first. You need the [creator kit set up](../getting-started.md)
and your own locked-on Sonic 3 & Knuckles ROM. The example checks for either of the two
[matching images](../../../examples/hardened-s3k/README.md) and explains what to change if yours differs.

## 1. Copy the example

Run this from the unpacked kit folder. Working on a copy means you can always go back to the original.

**macOS or Linux**

```sh
cp -r examples/hardened-s3k ../my-ambush
```

**Windows PowerShell**

```powershell
Copy-Item -Recurse examples/hardened-s3k ../my-ambush
```

## 2. Play it

Build the copy and start the game with it.

**macOS or Linux**

```sh
python3 tools/build_project.py ../my-ambush
sh ./ggfmod run ../my-ambush/target/classes
```

**Windows PowerShell**

```powershell
py -3 tools/build_project.py ../my-ambush
.\ggfmod.ps1 run ../my-ambush/target/classes
```

If the setup guide appears, use **Locate a game** to add your ROM.
If the example starts at once, hold Escape to reach the game list.
Set up solo Sonic at the original aspect ratio. You only have to do this once.

1. Choose **Sonic 3&K** in the list, then **Game Setup**.
2. Set **Borrow from** to **Off** and **Aspect ratio** to 4:3.
3. Open **Team**. Choose **Sonic** on the first card. Select each follower and
   choose **Advanced → Remove** until only Sonic remains.
4. Choose **Done**, save any changes in Game Setup, then choose **Start**.

The Post Two Ambush title appears. Read **How to play**, then choose **Begin ambush**. A mushroom
enemy warns you, takes aim and fires twice. Move once its marker turns red, and go to the exit when
it opens. The [example's own guide](../../../examples/hardened-s3k/README.md) explains the controls
and rules in more detail.

## 3. Give the player more warning

Open `src/main/java/hardened/EncounterPlan.java` in your copy and find this line.

```java
    public static final int TELL_TICKS = 36, LOCK_TICKS = 12;
```

A **tell** is the warning before an attack. A **tick** is one step of the game, and there are 60 in
a second, so the enemy gives you about half a second. Change 36 to 60.

```java
    public static final int TELL_TICKS = 60, LOCK_TICKS = 12;
```

Build and run again. You now get a full second before it takes aim, and the fight feels fairer.

## Try one experiment

Change `TELL_TICKS` to 24, which is the shortest warning the example allows, and see whether the
fight is still fun. Then try 20. The build passes but the mod won't load, because it checks its own
numbers before it adds anything to the game. That check is `validatePattern`, further down the same
file. It's a good habit to copy, since it catches an unfair fight before a player does.

Set it back to a number between 24 and 120 when you've finished.

## Checkpoint

You're done when these are all true.

- You can finish the original fight.
- Your version gives a longer warning.
- You know where the fight's positions and timings are kept.

## If something goes wrong

| What you see | What to do |
|---|---|
| A message about solo Sonic, donor off or a 320px view | Go back to the Game Setup choices in step 2 |
| A message about the surveyed ROM | You need the locked-on Sonic 3 & Knuckles World ROM, not Sonic 3 or Sonic & Knuckles alone |
| `Tell must be 24..120 gameplay ticks` | Choose a number in that range |
| The normal Sonic 3 & Knuckles title | Check that you ran `my-ambush`, and that the build passed |

## Find your way around

All of these are in `src/main/java/hardened/`.

| File | What it does |
|---|---|
| `EncounterPlan.java` | Positions and timings. Start here |
| `HardenedS3kMod.java` | Adds the fight to the level and checks the player's settings |
| `Sentry.java` and `Spore.java` | The enemy and what it fires |
| `EncounterState.java` | Remembers how the fight is going, in a form that rewind can restore |
| `AmbushFlow.java` | Entry, pause menu, retry and exit |
| `Title.java`, `Canvas.java` and `Marks.java` | Menus, text and the shapes drawn around the enemy |

## Make it your own

Do these together before you share a changed copy, or it will clash with the original.

1. Change `id` and `name` in `src/main/resources/META-INF/openggf-mod.yaml`.
2. Change every use of the old id, `hardened-s3k`, in the Java files to match. It's part of the names
   used for the enemy and for rewind.
3. Keep the example's `LICENSE` file with any parts you reuse.
4. Build, then play the whole fight again, including losing and retrying.

The jar contains code but nothing from the ROM, and it should stay that way. The art and sound come
from the player's own ROM while the game is running. Players have to
[trust the jar](../concepts/trust.md) before it runs.

## Where to go next

- Look up smaller changes, such as swapping an enemy or adding a menu, in the
  [task recipes](../task-recipes.md).
- Test your own version with the [testing guide](../testing.md).

The rest of this page is reference. You don't need it for the change above. Come back when you're
building an encounter of your own.

## Reference for your own encounter

### Survey the place first

Write down the engine commit and the exact ROM you're using. Load the level and look at the real
floor, headroom, camera edges, original objects and rings before you choose any positions. Record the
checkpoint's position separately from the area that's safe to fight in, because they aren't the same thing.

Object numbers depend on which half of the game a level belongs to. In the Sonic & Knuckles half,
known as SKL, `0x8D` is Mushmeanie. In the Sonic 3 half, known as S3KL, it's Rhinobot. The original
Mushmeanie's loose shell is harmless, so if you borrow that art for something harmful, give it an
obvious warning such as spikes.

Use art that the level has already loaded from the ROM. A label in a disassembly is useful for
research, but it isn't something your mod can load.

### Placement plans

`HardenedS3kMod.register` registers the enemy with `ModContext.registerObject`, then places it with
`registerLevelPlacementPlan`. The plan can't change once it's registered. These are its limits.

| Part of the plan | Limit |
|---|---|
| Area covered by `Bounds` | 1,024 pixels in each direction, edges included |
| Original rings kept, as `RingSpawn` | 64, and each must match a real ring exactly |
| New objects, as `ObjectAddition` | 32, all registered by the same mod |
| New rings, as `RingAddition` | 8, given only as positions |
| Plans per mod | 8, one for each level |

- Original rings inside the area disappear unless you list them. Rings outside it, and every
  original object, are left alone.
- The engine numbers new rings and objects itself. Never make up an identity for one.
- A new object goes in before the first original object that's further right, so the game reaches it
  at the right time.
- The level's own terrain, events and art loading carry on as normal.

This shelf has no original rings. The plan keeps none and adds one recovery ring at `(0x1D70,0x01A8)`.

Try these separately. Most fail on construction or when you call `validatePattern`.
The ring identity check happens later.

```java
// A plan cannot name another owner's factory.
new LevelPlacementPlan.ObjectAddition("other-owner:shot", 100, 100, 0, 0);

// Bounds wider than the bounded authoring contract are rejected.
new LevelPlacementPlan.Bounds(0, 0, 1025, 200);

// A coordinate match does not authorize inventing a native placement identity.
// This constructs a ring. Putting it in a retention list fails at level load
// if the decoded level has no matching ring inside the bounds.
var inventedRing = new RingSpawn(100, 100, 999999);

// Added rings must be inside their plan and must not duplicate any native ring.
new LevelPlacementPlan.RingAddition(-1, 100);

// The example validates its authored pattern before registering anything.
EncounterPlan.validatePattern(0, 4, 180);   // tell too short
EncounterPlan.validatePattern(36, 5, 180);  // too many live spores
EncounterPlan.validatePattern(36, 4, 181);  // lifetime above the pilot budget
```

If any part of a plan is wrong, none of it is used, so a player never sees half an encounter. The full
rules are in [native placements](../content-mods.md#bounded-native-placements).

### Remembering state for rewind

`EncounterState` belongs to the play session and has its own rewind adapter. `Sentry` and `Spore` get
the engine through `services()` and know how to recreate themselves. Test rewind in the middle of a
warning, an aim and a shot, not only at the start. Restore the same moment twice, play the same input
forward and check that the results match.

Also test what happens when an object can't be created, goes off screen and returns, or runs before
its art is ready. Count your own timers in game ticks. Original objects keep using their own clocks.

### Controlling the action

`AmbushFlow` is a `GameplayFrameController`. On each frame, `beforeFrame()` decides what the game does.

| State | What the example does |
|---|---|
| ENTRY | Runs the level without the player's input, so the fade, terrain and enemy art can finish loading |
| PLAY | Returns `ADVANCE_NATIVE_INPUT`, so the player has normal control |
| Menus | Return `HOLD`, which freezes the world |

- Give control back only when the minimum entry time has passed, `presentationReady()` is true and
  `CourseControl.levelEntryArtReady()` says that the art has loaded. Don't use `HOLD` to wait for art,
  because it stops the loading too.
- On a retry, call `CourseControl.finishInitialPresentation()` in the same callback as the reload.
  Otherwise the normal title card can start first.
- `LevelInputOverlay` lets the example's menu use Start before the engine's own pause does.
- `getSidekickCarryTrigger()` returns `null`. Without that, Mushroom Hill's opening brings in a
  temporary Tails, who can pick up the recovery ring.
- `freshLevelStartPosition` applies only to a fresh start. Deaths and checkpoints use the level's own positions.
- `requiresNoSaveSession` keeps the challenge away from the player's saved games.
- Call `course.restartFromCheckpoint()` only after the player has touched the checkpoint. Afterwards,
  ask for `course.objectServices()` again, and don't keep it once the callback ends.
- A fatal hit can show the normal death animation, but stop before the row where the game restarts the
  level, at `Camera_Y_pos+$100`. Otherwise its own lives and game over code runs behind your retry menu.

### Making it readable

Check everything in a 320 by 224 picture. `CompactFont` letters are 5 by 7 pixels and take 6 pixels
each. The example uses normal size for text, double size for headings and at most 31 characters per
line. Keep clear of the score, time, rings and lives.

Draw a dark outline round anything that marks the world, so it shows up on both bright grass and dark
trees. The player is drawn on top of object marks, so don't hide a warning behind them. Give each
warning a change of shape or sound as well as colour, and tie it to the actual rule. In the example
the spiked crown turns red only while touching the enemy hurts.

### Testing before you share

Change one rule at a time. Check the build, the contents of the jar and the validator, then test
winning, losing, retrying, returning to the title and starting again. Listen to the real sound output,
since asking for a sound doesn't prove that it played.

The [recorded walkthroughs](../../../examples/hardened-s3k/walkthroughs/README.md) replay a safe run and
a failed one through the real game. If you're contributing to OpenGGF itself, follow its
[level testing standard](../../guide/contributing/level-test-standard.md) too. This example covers one
small room. It doesn't show that all of Mushroom Hill has been tested.
