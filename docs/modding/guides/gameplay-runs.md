# Title entries and gameplay runs

A **run** lets your mod send a player into a normal act of Sonic 1, Sonic 2,
Sonic 3 & Knuckles or Sonic CD. Your mod can time the player and show the result.
The bundled Time Attack mod does this.

1. [Add a choice to the title screen](#register-a-title-entry). Players open it from your mod's card
   on the games shelf, or from **Extras**.
2. [Launch an act](#launch-a-run) and choose where to start. For your first
   attempt, stick to one game, one character and one act.
3. [Choose the rules](#the-run-policy) and [handle the result](#the-run-host)
   when play returns to your scene.
4. [Check repeatability](#determinism-and-fairness) before comparing times.
   Then try [a short stretch](#a-fenced-part-of-the-act) or
   [a boss encounter](#boss-encounters-and-entry-supplies).

Use the engine and SDK from one kit. Rebuild older mods with the 0.8 kit.

## Register a title entry

```java
public final class DrillsMod implements GgfMod {
    @Override public void register(ModContext context) {
        context.registerTitleEntry("Practice Drills", DrillsScene::new);
    }
}
```

- One entry per mod. Any patch mod may register one, including `baseGame: any` mods.
  A title entry, startup scene or concrete stock-game patch gives an `any` package a
  code role that may share objects, object art, previews and service bundles across
  games, alongside an optional mutator catalogue. Catalogue-only packages cannot
  publish that runtime content. Playable characters can also stand alone in an
  `any` patch. Per-game patches need no scene. Zones, ROM-art intake,
  launch teams, input/HUD policies and decoded level patches still
  require a single base game.
- The entry never replaces a game's title screen. An enabled mod gets its own card on the
  games shelf, which opens the entry. **Extras** lists the registered entries too,
  including when only one mod contributes an entry.
- The scene opens without a loaded game, so `ctx.art().rom()` is null.
  Use `ctx.art().availableGames()` and `ctx.art().rom(gameId)` to draw from a
  supplied cartridge or disc. The host opens each source on demand and
  owns it until the scene closes. Handle a missing reader with a null check.
- `exitToMasterTitle()` (and `exitToGameTitle()`) return to the master title.
- While a scene takes keyboard text (a name, an address, chat), return `true` from
  `ModScene.capturesTextInput()`: the engine then holds back its global keyboard shortcuts
  (display profile, shaders, capture) so typing cannot trigger them.

## Launch a run

```java
RunSpec spec = new RunSpec("s2", 0, 0, "sonic", GameplayRunPolicy.isolatedAct());
RunHandle handle = ctx.gameplay().launch(spec, myHost);
```

- `ctx.gameplay().availableGames()` lists available stock games including
  `scd` when the disc is present. A hosted CD act returns after its native
  tally. Use `ctx.gameplay().determinismFingerprint(gameId)` to match rooms
  or recordings for cartridges. Treat an absent cartridge fingerprint
  as unavailable.
- The character must be a stock character of that game.
- The scene is suspended while the run plays (no `update`/`draw`) and is resumed through
  `ModScene.resumed(ctx, reason)` when it ends: `ACT_COMPLETED`, `LEFT`, `ABORTED` (the player
  quit or the host failed) or `LOAD_FAILED`.
- The run is a stock, non-saving session. It contains **no mod gameplay content** — not yours and
  not any other enabled mod's — so its simulation is the shipped game's. Your code takes part only
  through the `RunHost` callbacks and the `GameplayRunPolicy`.

### A fenced part of the act

`new RunSpec(game, zone, act, character, policy, area)` holds the run in a `RunArea`: every load
of the act (launch, retry and a death reload) places the character at the area's spawn (ROM
centre coordinates), and the engine holds the camera inside the area's bounds (the camera's
top-left corner) on every frame, after the act's own level events, so the character cannot leave,
as at a boss arena. The character's walls follow the camera as in the shipped game: 16 pixels
inside the left bound, near the right edge of a native 320-pixel screen at the right bound, and a
fall below the screen at the bottom bound is a death. The act's own events still run against the
held bounds; Sonic 1's `SignpostArtLoad`, for one, locks the left boundary once the camera is
within `$100` of the right bound, so keep a Sonic 1 area's camera X range at most `$100` wide.
The five-argument constructor plays the whole act from its usual start.

Use `RunArea.entryAt(x, y)` for a custom spawn with the level's own camera bounds.
To stop the player walking back into the rest of the act, use an unfenced area with a
positive `minX`, such as `new RunArea(x, y, left, left, 0, 0, false)`. The camera stops
there, as at a level's normal left limit, until the act starts its first arena. A wide
picture stops half its extra width further left. The act's own nearer limits still apply.
The act still chooses the facing through its stock level initialization. For
example, a zone boss's event code can lock the native camera once the player
reaches the trigger after a positioned launch or a death restart.

### A run behind your scene

`ctx.gameplay().launchBehind(spec, host)` starts the run without suspending your scene: it keeps
receiving `update` once per level frame (before `admitStep`) with the live controller and
keyboard, and its `draw` paints over the level, the HUD and your host's overlay on a canvas the
size of the run's screen. Do not `clear` the canvas if the level should show through. Start and
the pause key never pause such a run; they reach your scene. `RunHandle.holdControls(true)` gives
the run's characters a released controller while your menu owns it (the level keeps running), and
`holdControls(false)` hands it back. While your menu covers the level,
`RunHandle.setLevelCovered(true)` stops the engine drawing the stock HUD and ghost nameplates,
which would otherwise read through a translucent menu; it is presentation only (the act's timer
and everything else keep running). `RunHandle.setHudTime(frames)` shows your run's own clock in
the stock HUD's TIME instead of the act's timer (a negative value restores the act's timer); set
it from `afterStep` and the HUD shows it that frame. `RunHandle.setHudTimeHundredths(true)` adds
hundredths (`0:00.00`), as Sonic CD shows them, in the game's own HUD digits. Both are
presentation only: the act's timer, its time-over and its warning flash do not change, and both
clear when the run ends. If the host calls `leave()` from a scene-launched run,
the outgoing level retains the last displayed time through its return fade. When the run ends, `resumed` follows as usual; launching the
next run from `resumed` keeps the screen black between the two loads. Time Attack's lobby level is
built this way.

Draw the HUD in its normal colours. The engine applies screen fades after
`drawOverlay` and the scene's `draw`. A native palette fade affects those
overlays only when it includes the player's HUD palette line. For example,
Green Hill can reveal the terrain while the HUD stays bright.

Use `RunHandle.setHudLives(attempts)` when the run owns a stock of
lives independently of the act. The HUD reads those lives and the
player's held rings even while the act is paused for a stop. Without
an explicit HUD profile the run gets all four stock rows, including
the life icon on fast retries. Pass -1 to give the act back control.
This changes presentation only. The run still decides when an
attempt is spent. The stock TIME row adds room for a second minute
digit once a hosted clock reaches ten minutes.

During a prepared change, `drawRunwayJoin(canvas, join)` can draw a
marker between the gameplay sprites and the HUD. Use `join.x()` as
the edge in the full screen picture. The outgoing stock HUD remains
to its left and the incoming HUD appears from that column onward.
The two HUDs keep their respective palettes. Screen coordinates
already include the widescreen inset and shake.

### A player picture that follows the terrain

In a loaded act, read `handle.playerMotion()` from `onLevelReady` or
`afterStep`. One clockwise turn is 256 angle units. Ground, X and Y
speeds are signed 8.8 values. Use the Y radius in pixels to align the
tyres or feet when the player rolls. Facing, air, water and reverse
gravity are separate flags. `powered()` covers Super and Hyper forms.
When `objectDriven()` is true, a stage object controls movement. The
angle may describe a spin in place even with `airborne()` false.

In an act with live rewind disabled, submit an already oriented
`SceneSprite` with `handle.setPlayerSprite(sprite)`. Rewind history does
not include the scene's private palette or animation state.
The engine snapshots the image, so you can reuse a streaming image on
the next step. Keep the origin inside the picture, both dimensions at
most 96 pixels, and the palette to 15 opaque colours plus transparency.
Partly transparent pixels are rejected. The normal player draw supplies
the centre, visibility and priority, including foreground cover in a loop.
Collision and movement keep using the native player. Passing null, loading
another act or retrying restores the original art.

In a loaded act without live rewind, call `handle.setSignpostFace(face)`
to replace the winning portrait on a native signpost. Supply a
`CharacterPresentation.SignFrame` with a tile-aligned image up to 48 pixels
wide and exactly 32 pixels tall. Include the rim and use the player palette
for the face. The sign keeps its pole, other poses and spin timing.
Passing null restores the character's portrait independently of the body.
Set it again in `onLevelReady` after a retry or level change.

When a scene-launched run finishes or the player leaves, the handle expires
immediately. The outgoing level keeps the custom player and sign until the
return fade reaches black. After an act clear, the last visible
`RunHost.drawOverlay` and any `launchBehind` scene drawing fade with the
level. The engine replays the drawings without calling the retired host or
polling the scene for input. Mark covering menus with `setLevelCovered(true)`
so they stay out of the replay. Calling `leave()` also dismisses the overlay.

[Tractor Factor](../../../examples/tractor-factor/README.md) gives the
tractor and its rider a shared body but puts only the tractor on the
sign. The scene draws the visiting mechanic and upgrade meter over the
level with `launchBehind`.

### A rolling boost

In a loaded act with live rewind disabled, call `handle.boostPlayer()`
inside `RunHost.admitStep`. Repeat on each step that needs thrust.
A true result queues the request for this step only. A held step,
suppressed input or a retry cancels the request. The method returns
false while the player is hurt, charging a move or under scripted control.
Calls outside admission or in a rewindable act throw `IllegalStateException`.

On the ground the player rolls along the surface. A rolling jump keeps
its vertical velocity. The normal attack handles enemies and breakable
objects. A powered hit on a badnik skips the rebound. Only the powered
step can break a spike rack on contact. A fast roll after release leaves
the next rack intact.

Keep fuel and effects in the host. Update them in `afterStep` so that
a paused or skipped frame costs nothing. Tractor Factor uses the same
pickup count for its tank and upgrades.

### Sonic CD runs

CD runs admit native Sonic alone. Zone indices are 0–6; act indices include time
period (0–3 for act 1, 4–7 for act 2, 8–9 for act 3). The launcher opens the
verified USA disc and keeps backup RAM local to the session. When an act
returns to its host, the selected period stays fixed and time posts are
inactive. The special-stage ring follows `specialStageEntry`. CD does not
provide hosted arenas. Stageplay, route tapes and editor imports remain
outside this launch path.

## The run policy

`GameplayRunPolicy` is fixed when the run starts and survives retries:

| Component | `stock()` | `isolatedAct()` |
|---|---|---|
| `specialStageEntry` (giant rings, S2 star-post stars, S3K entry rings) | yes | no |
| `bonusStageEntry` (S3K star-post stars) | yes | no |
| `actCompletion` | `CONTINUE` (next act/zone/ending) | `RETURN_TO_HOST` |
| `liveRewind` | yes | no |
| `editorEntry` | yes | no |
| `deathRestart` | `STOCK` | `STOCK` |
| `livesCounter` | yes | yes |
| `zoneIntros` (S3K Angel Island 1's plane intro as Sonic) | yes | yes |

`withFastRestarts()` turns any policy into one with unlimited attempts (Time Attack uses
`isolatedAct().withFastRestarts()`): `deathRestart` becomes `FAST_FROM_START` and the lives
counter is hidden. A death then takes no life and never reaches GAME OVER or TIME OVER; the
death animation plays, and once the player has been dead for
`GameplayRunPolicy.FAST_RESTART_SKIP_FRAMES` (30) executed steps a jump press cuts the rest
short. The act then reloads at once from its start, star-post progress cleared and with no
title card, and `onLevelReady` follows with `RunLevelStart.deathRestart()` set so the host can
show a countdown (hold steps from `admitStep`). Hold after the first step if the act should be
visible during the countdown: the reloaded act's player and objects are drawn from its first
step, and an S3K act also fades its own palette in over its first steps, which
`RunInput.levelFadingIn()` reports. Return `true` from `RunHost.holdsPlayerInput()` to run such
lead-in steps with the player's controller released; their `RunStep` reports no buttons. The skip counts the player's own dead steps, so
it lands on the same step when the same inputs are replayed.

`withoutZoneIntros()` starts acts where their intro cutscene would hand the player control,
on the first load and every reload (the engine's skip-intros start); Time Attack uses
`isolatedAct().withFastRestarts().withoutZoneIntros()`.

Objects consult the policy where the shipped game would enter a stage or leave the act, and the
player's death routine where it would take a life, before any of their own state changes;
nothing else about the simulation differs.

## The run host

All callbacks run on the engine thread inside your mod's fault boundary and must not block.
A thrown exception ends the run with `ABORTED` instead of crashing the engine.

| Callback | When |
|---|---|
| `onLevelReady(RunLevelStart)` | after the level loads, on launch, every retry and every fast death restart; carries the spec, a determinism fingerprint (engine build + ROM), whether a debug aid was already on, the act's size and whether this load is a fast death restart |
| `admitStep(RunInput)` | before every level step, return `false` to hold the run this frame (countdowns, lobby waits). `RunInput` exposes the logical controller state and `SceneKeys` key state |
| `onSpikeBreak(int centreX, int centreY)` | immediately before `afterStep`, once per spike object broken by a boost. The coordinates are world pixels. |
| `afterStep(RunStep)` | after every executed step: admitted player-1 buttons, Start, the player's pose, boss arena and defeat signals, the act-completion signal, the last star post and a debug-assist flag. Held, paused, setup-only and lag-skipped frames produce no step |
| `ghosts()` | each frame: up to eight `GhostPose`s the engine draws translucently with stock character art in the correct sprite layer. A stock `appearance` draws a desaturated ghost; any other look draws it in that player's palette. A `nameplate` floats above it in the player's name colour (`NameFont`) and fades with it |
| `drawRunwayJoin(LevelOverlayCanvas, RunHandle.RunwayJoin)` | draw a marker on a visible runway seam beneath the HUD |
| `drawOverlay(LevelOverlayCanvas)` | screen-space drawing above the level and HUD (use `CompactFont`) |
| `retryOnActCompletion()` | when a `RETURN_TO_HOST` run completes its act; return `true` to restart the act as a retry (`onLevelReady` follows) instead of ending the run. Defaults to `false` |
| `onRunEnded(RunEndReason)` | once, just before control returns to your scene |

At act completion a pending `leave()` or host failure still ends the run (a failure as
`ABORTED`), and a `retry()` requested on that frame restarts the act without asking.

`retry()` reloads the current encounter at its entry position and clears star-post
progress. `leave()` ends the run. After the act-completion signal, `spectate(active, dx, dy)`
can pan the camera within the level bounds.
`setPlayerAppearance(PlayerAppearance)` draws the run's own character in a player's look from
the next frame: its palette line with the look's entries applied wherever the live colour is
still the stock one, so Super/Hyper cycles still show. Only that sprite changes; rings, the HUD
and objects keep their colours, and the simulation is untouched. `CharacterLooks.withBaseColour`
builds a look from one colour; `PlayerAppearance.STOCK` restores the stock palette.

`setHudProfile(HudProfile)` overrides the native HUD rows for this run, including on retries
and death reloads. Pass `null` to restore the current zone's profile; ending the run also
restores it. The run's lives policy still applies. This changes presentation only: hiding
SCORE or moving TIME does not change the score, act timer or warning rules. Debug mode
retains its stock readouts and bonus stages retain their dedicated layout.

For example, a host can hide SCORE and LIVES and move the stock TIME and RINGS rows to
`y=8` and `y=24`. Keep TIME's `maxDigits=4`: this describes its ordinary format, while the
renderer measures its extended hundredths format from the loaded separator art.
`LevelOverlayCanvas.hudOriginX()` returns the native HUD origin in screen coordinates for
that canvas width, honouring the HUD anchor setting. Add native offsets (such as `16`) to
align compact overlay text beneath the native rows. With no native HUD installed it returns
the centered 320-pixel origin; a bonus-stage HUD uses zero.

### Boss encounters and entry supplies

`RunStep.bossArenaActive()` reports the live encounter at the end of the step.
Most Sonic 2 fights start when the camera-lock sequence sets the boss ID
and keep it until the next level load. For example, Emerald Hill sets it when the
arena's horizontal bounds lock, while Aquatic Ruin sets it when the approach locks the
left bound ahead of the final arena lock. Wing Fortress uses the laser
case's music fade. The Death Egg keeps a single ID, so the signal drops on
Silver Sonic's defeat and rises at the robot's arena lock. The repeated
runway never reports the old fight as active.
Sonic 1 clears its ID on the boss's own release
path or at the prison, depending on the fight. Sonic 3&K clears its flag at the native
unlock or event update. `afterStep` sees each change on the step that writes the flag.

`RunStep.bossDefeated()` is true for the single step on which a supported boss's native
routine confirms the killing hit. A boss that checks the hit in its own update, such as
Aquatic Ruin, reports it after that update in the same step. If defeat entry waits for its
required work to be admitted, the pulse is on the step that confirms entry. Mushroom Hill's
Sonic 3&K act boss confirms defeat when its last hit flash ends. In Sonic 2 the
game also has a separate flag for escape. The defeat pulse is already over when the escape
begins and `actComplete()` follows its usual prison or end-of-act timing.

Record the split on the defeat pulse. If the encounter has an escape or
destruction sequence, keep admitting gameplay steps while
`handle.bossDefeatPlaying()` is true. Check it again after each step.
The clock can stay paused through that sequence and the next approach.

The defeat pulse covers the eleven Sonic 2 encounters and the seven
Sonic 1 encounters. Labyrinth's chase also resolves by reaching the
summit. Scrap Brain resolves when Eggman commands the floor to collapse.
Final Zone reports the last hit on the exposed cylinder. Hosted race
arenas leave both signals false. Check support in the game owner before
relying on either signal for other fights.

From `onLevelReady`, call `RunHandle.setPlayerLoadout(rings, shield)` to give the main player
entry supplies before their first step. The call takes effect immediately on the engine
thread. Use `null` for no shield or `ShieldType.BASIC` for a plain shield. `FIRE`, `LIGHTNING`
and `BUBBLE` require the player's game or active donor to support elemental shields. An
unsupported shield is rejected before the loadout changes. The game creates the shield
through its normal monitor-reward path, and setting rings gives no ring-collection bonus.
Read the live supplies through `playerRings()` and `playerShield()` in `afterStep`. Apply
supplies again when `onLevelReady` announces a retry or restart. These operations require
a loaded act and an active run handle.

During hosted acts, `RunStep.playerDead()` reports the native death state after
the executed step. A host can pause a timer on the first dead step and wait for
`onLevelReady` to restore its encounter loadout after a fast death restart.
Competition arenas report their own respawns through `RunLevelStart.cause()`.

### Runways and seamless encounter advance

For a planned route, return the first `RunHandle.Destination` for each
cartridge from `RunHost.routeEntries()`, including the starting game.
For an act with zone intros and live rewind disabled, the engine asks
once during the initial load before `onLevelReady`. It exercises the
selected stock decoders on disposable readers and a private sound
driver. This pays first-use costs on the launch screen. The hint gives
the host no media access or installed state. A missing cartridge is
skipped at setup. If a declared entrance on a verified cartridge is
invalid or fails to decode, the run ends before the ready callback.
Still call
`prepareEncounter` with the actual destination while running.
The default empty list keeps the ordinary on-demand behaviour.

Call `prepareEncounter(zone, act)` during the loaded act to submit a stock
destination on a ready-only loader. The return value reports submission.
`encounterReady()` reports the most recently submitted destination's readiness,
sampled before the host's admission callback and held through `afterStep`.
Starting a new preparation clears the sample. Keep running while the sample is false.
Worker timing makes a run that polls readiness non-frame-deterministic. Readiness
belongs to hosted orchestration outside trace-visible and native gameplay paths.

Call `startRunway(new RunHandle.Runway(sourceX, sourceWidth, left, right, wrapCameraX))`
between steps in a loaded act. Cover the current camera and use native
layout-block boundaries for `left` and `right`. Start with the whole
column under the signpost or capsule. The blocks are 256 pixels wide
in Sonic 1 and 128 in Sonic 2 and Sonic 3 & Knuckles. Pick a bank that
meets itself on both sides. It can dip or rise in between. Check the
seam with both floor sensors, including when rolling. A source can also
span several columns or a 16-pixel-aligned slice whose width divides
a single block.

Use the six-argument constructor to identify the 16-pixel row containing
the surface. For example, Emerald Hill's capsule bank starts at
`sourceX = 0x2B00` and has its surface in row `floorY = 0x440`. Its palms
start above the collision row. The strip keeps connected scenery up to
a gap or another solid storey. Zero keeps the whole column. On a moving
platform the strip takes only the deck so its sky scrolls independently.

The engine retires arena objects and suppresses placed rings on the strip.
The strip opens the horizontal camera bounds, including an active `RunArea` fence. Choose `wrapCameraX` so that the
whole viewport fits and subtracting one repeat stays inside the strip. The engine
shifts the team and its position history with the camera and keeps the outgoing
background moving through each wrap.

Use a `RunHandle.Destination` for the continuous approach below. The
original `RunHandle.Encounter` overload keeps the dissolve for existing
hosts. In that path, call `prepareEncounter(encounter)` to provide the
arrival early enough for a background crossfade. On a loader that supplies a
preview, the engine starts the fade when it samples a completed build and reports
`encounterReady()` after 22 level frames of crossfade. Keep stepping the run
until the sample is ready. Pass the same encounter to `advanceEncounter`.
The preview uses the destination's prepared art and scroll handler under the
running foreground and sprites. Installation dissolves from the displayed
background and outgoing foreground into the live destination terrain.
Preparing by zone and act keeps the original installation dissolve.

Call `advanceEncounter(new RunHandle.Encounter(zone, act, centreX, centreY, musicId))`
when the player reaches your departure condition and the matching destination is ready.
The command returns false if the sampled build is unavailable, belongs to another
destination, or an advance is already queued. It leaves the current act running in those
cases. A successful command reserves the prepared build for the next boundary.
Use the destination's engine zone and act indices, an arrival centre in world pixels,
and its native music ID. Pass `-1` to keep
the current music. The reload preserves the team's relative screen positions and the main
player's loadout. The tile planes dissolve over 22 level frames. The destination's
sprites use their normal opacity and tile priority, and the HUD and run overlay draw
normally. The destination's native events
take over on the next gameplay step. The host stays active and retries start at the new encounter's arrival position.
`onLevelReady` still announces full loads such as retries. Record runway and advance
commands with their step numbers if you replay a hosted attempt.

### Running into the next arena

For a continuous approach within or across cartridges, wrap the encounter in a
`RunHandle.Destination(gameId, encounter)`. Use the overload with an
`apparentAct` when the boss runs on later act data before the tally.
For example, Angel Island's first boss runs on the second map with the first
act still displayed. Zone and act indices start at zero. Pick the centre of
a standing player on flat ground before the native fight trigger. The host
extends that surface to the left and keeps the original terrain to its right.
The example below uses the fire map approach to the first Angel Island boss.

```java
var fireMap = new RunHandle.Encounter(0, 1, 0x0F60, 0x02FB, 1);
var next = new RunHandle.Destination("s3k", fireMap, 0);
// Once, at the start of the runway
boolean submitted = handle.prepareEncounter(next);
// In a later afterStep, once the player has cleared the arena
if (handle.encounterReady() && handle.advanceEncounter(next)) {
    // The same RunHandle now owns the next encounter.
}
```

Check the game's availability and choose a character supported by both games.
Use a hosted act with zone intros and live rewind disabled. The destination
needs a native music ID because the outgoing driver retires after the mix.
A missing runway or unsupported policy returns false. An asynchronous load
error ends the run with `ABORTED`. Leaving or retrying before the switch
discards the reservation. A successful switch replaces the level, player,
camera and object references. Read them again after the boundary.

The worker can take as long as it needs. Keep the outgoing runway moving
until the level, audio and graphics all report ready. Avoid a timer or a
blocking wait. The next input still runs on the outgoing ground. The new
world takes over with the join beyond the right edge of the picture. The
player reaches the native arena by moving forward. Only the music mixes
over 22 ticks. The incoming character keeps its motion, rings and shield.
A character without elemental shield support receives the plain shield.
The outgoing shield keeps its own colours. The new world prepares a
separate copy for its palette.

A device or output settings change can invalidate a reserved sound driver.
Keep stepping and drawing the outgoing world. The engine rebuilds only the
driver and waits for the same stride again. Do not resubmit the encounter
or start its clock on acceptance. A device that rejects the destination
profile ends the hosted run with `ABORTED` before the old world retires.

With a `Destination`, `encounterReady()` includes the player's
running stride. Run right at full speed. A completed load
can wait through a jump, a roll or a turn until the next steady run.
Plain and elemental shields finish whole animation cycles. This keeps
the running pose, shield flash and velocity independent of the worker.
The input on the last outgoing step can still launch a jump or a roll.
When the departure bank has a long enough straight, the last two steps
use it. A short destination room extends its entrance bank back to the
join, so its original camera and boss triggers keep their world positions.

![Native end sections, retained scenery and the next approaches](images/native-runway-banks.png)

The first column shows the publication step. The destination is still
off screen. In the second column the support passes through the clock.
The new cartridge's art and palette start at the join column.
The last column shows the attackable boss after its native introduction.
The test holds the time at 856 frames to make the digit change visible.

![Three approaches from publication through an attackable boss](images/continuous-runway.png)

![The same three HUD changes at 426 pixels](images/runway-hud-426.png)

### Playable stops

For a stop along an active runway, call `handle.openRunwayStop()`
after `startRunway`. The room starts beyond the right edge and scrolls
in with the terrain. Keep admitting the usual gameplay steps. A stop
uses the current game's monitor objects and the player's usual controls.
It needs a hosted act without live rewind.

Place up to two monitors on each of two platforms. The platform
centres are at X 80 and 208. Use the centre for one monitor or
add and subtract 16 for a pair. When the player breaks one box,
keep the other at its original position. Players can jump from
either side of each platform or run along the clear floor.
Calling `setRunwayMonitors` replaces the offers and preserves the
animation of unchanged boxes. Here is a plain shield and a ring grant.

```java
handle.openRunwayStop();
handle.setRunwayMonitors(Map.of(
        RunHandle.StopView.LEFT_PLATFORM, MonitorContent.RINGS,
        RunHandle.StopView.RIGHT_PLATFORM, MonitorContent.BASIC_SHIELD));
```

Read `handle.runwayStop()` in `admitStep`. A broken box reports its
content in `hit()` for one step. Reserve stock then and remove spent
offers with `setRunwayMonitors`. The broken shell and rising icon stay
in the room. The native contents object grants ten rings or the shield
to the live player when the icon reaches its apex. **Never call
`setPlayerLoadout` to reward a hit.** That would grant the item twice.

Anchor a roadside sign to `left()` and `floorY()` in the level overlay.
These are picture coordinates and include the widescreen margin.
Keep stepping the stop until the room has scrolled off the left edge
and the last icon has paid out. Boss Rush uses this exit condition for
both kinds of stop.

```java
if (room.runnerX() >= 288 && room.left() <= -320
        && !handle.runwayRewardPending() && (!linked || room.grounded())) {
    handle.closeRunwayStop();
}
```

A live runway lets the runner jump out. For a linked fight, begin the
linked approach, then call `handle.openLinkedStop(bankX, bankRow)` with
an aligned block and a walkable 16-pixel floor row in the current act.
Return false from `admitStep` while the room is open. This holds the act
while an independent runner takes the player's inputs. Wait for that
runner to land as well, then close the room and admit the next input to
the live corridor. Leave the race clock suspended until the new arena locks.

![Rest stops and the linked approach at both viewport widths](images/playable-stops.png)

If two fights share a live corridor, call `handle.startLinkedApproach()`
between steps once the first fight resolves. The original terrain,
retry position, event script and objects stay live. The next native
lock ends the timing hold. Silver Sonic and the Death Egg Robot
share one act. Keep the original retry supplies and undo the first
split on a retry of the pair.

The first five rows show the stop, the change of ownership on flat
ground, the join and the destination. The last row follows the
corridor and the entrance to the second room. The dark edges in the
last column are outside the locked arena.

![Five continuous approaches and a linked corridor at 426 pixels](images/continuous-cartridges.png)

### Short approaches and linked fights

Use `RunArea.entryAt(x, y, apparentAct)` for a positioned launch or retry
on later map data. For example, use act index 1 in the run specification
and apparent act 0 in the area for Angel Island's first boss. The same
pair goes into the encounter and its destination for a moving entry.
Both paths run the first act's events. Gameplay owns the lock, fade
and fight.

For a room that locks before the join can scroll off screen, pass a
fourth argument to `RunHandle.Destination`. This is the length in pixels
of the flat ground to draw in the destination's own tiles before the
marker. It must be a multiple of 16. At zero the two zones meet at
the marker. A positive length moves the join to the left without
moving the retry point, the room's objects or its controls.

```java
var iceCap = new RunHandle.Encounter(5, 1, 0x43B0, 0x6B0, 12);
var room = new RunHandle.Destination("s3k", iceCap, 1, 128);
```

In a scripted transfer, neutral input alone can start the next fight.
Use `openLinkedStop(bankX, bankRow)` after `startLinkedApproach()`.
Choose one whole walkable block of the current act and its floor
row. Hold the act by returning false from `admitStep` while the room
is open. The engine steps a local runner before each call. Closing
the stop returns control to the held actor on that exact script step.
The last three rows show fights that share an act and retry point.

![Angel Island, flooded terrain, shield selection and three linked fights](images/island-approaches.png)

### Approaching scripted finales

Some approaches start before the left edge of the map. Let the runner
cross the origin and pick up the native floor. Keep the encounter's
arrival as the retry point. Saving the player's position on the
incoming strip can leave the next attempt outside the map.

![Mushroom Hill, Sandopolis, the Lava Reef descent and both Sky Sanctuary routes](images/late-approaches.png)

When a boss can die on either deck, choose a departure that matches
the actual floor after defeat. In Death Egg the next room starts with
a walk on moving platforms. The robot and the chase share a retry,
so neither the room nor the chase controller should reload in between.
Sonic then runs off the deck into flight. Apply inventory restrictions
before entering the last fight or linked pair. Keep the same entry
loadout for retries. Apply the flight's minimum ring count after
the final stop. The outgoing HUD keeps the chase’s last published
count until the barrier reaches RINGS. The incoming HUD shows the
flight loadout.

![Death Egg exits, the giant, the chase and flight into The Doomsday](images/late-finales.png)

Exercise waits longer than a full scroll of the scenery. The host can
stay on the same track while the next encounter prepares. Check that
submerged runners keep their air, the background keeps moving, and
the foreground leaves the player visible through each wrap.

![Hydrocity, four later waits and the approach to Hidden Palace](images/late-waits.png)

### Combining cartridges

The bundled [Boss Rush](../../../bossrush/boss-rush/README.md) reads
`SceneGameplay.availableGames()` when you open the scene. The Games
row cycles through the available sets in a fixed order and the
Character row offers runners who can finish the entire set. Changing
either row rebuilds the route. If the selected runner becomes
unavailable, the scene selects Sonic.

Build one list of encounters for the whole run. Use the first
encounter for the initial `RunSpec` and submit each later playable
entrance to the same `RunHandle`. A linked fight continues in the current
level. The next split starts at its native trigger. A change of
cartridge preserves the clock, supplies and life count. Include the
games and runner in the record key to keep the same boss's best split
separate across different routes.

The full Sonic route has 49 fights. Skipping Sonic 2 goes directly
from Final Zone to Angel Island. Tails can run the last two cartridges
together for 41 fights. The results let you page through the entire
list of splits.

![Selecting games, crossing between all three pairs and reading the results](images/combined-routes.png)

The results use the last fight's cartridge for the heading, total label and
digits. The split list and comparisons use the scene's own text so even a
49-fight run can show every encounter by name.

![A win and a game over for each cartridge at both widths](images/cartridge-results.png)

### Timing and drawing a runway

The first step on the strip and every step through the new arena trigger
report `step.race().suspended()`. Freeze the attempt clock, checkpoints
and ghost recording for these steps. The first chargeable step follows
the trigger. The outgoing boss's retained ID cannot trigger the next
split. `step.ordinal()` still counts executed steps including the runway.
Use the clock signal for scoring. A pre-race countdown has
`running() == false` and `suspended() == false` and still belongs in a
recording. A Boss Rush split closes on native defeat, so the escape to
the strip is also free for that mode.

Use `handle.runwayJoin()` in `drawOverlay` to anchor a support or other
foreground decoration where the two banks meet. The returned `x()` and
`floorY()` are logical pixels in the displayed picture and can be outside
the viewport. The result is null outside the crossing. Movement and
collision use the world coordinate of the join, so stopping or turning
around reverses the view naturally. The single-cartridge `Encounter`
overload retains its existing preview and dissolve.

## Determinism and fairness

`RunLevelStart.determinismFingerprint()` combines the engine build and the checksum
of the cartridge attached to the run. Computing it never opens the default
cartridge. Without a cartridge the checksum is zero, so a Sonic CD fingerprint
alone cannot identify the disc.

Hosted runs use stock gameplay and record their policy. To replay or verify a
run, keep the same game data, build and policy. Record the admitted
`RunStep.heldMask()` per step and any loadouts your host applies.
