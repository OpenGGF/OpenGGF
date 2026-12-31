# Boss Rush across three cartridges

Implementation plan for 12 December 2026, based on develop `dde70d41c0` and
[the Boss Rush design](2026-12-06-boss-rush-design.md), especially sections 2, 6 and 9.

## What the player sees

Pick any non-empty subset of Sonic 1, Sonic 2 and Sonic 3 & Knuckles that is
available locally. A single hosted run owns the fight clock, playable stops, supplies,
lives, retries, splits, results and records. Finish a fight, run on its ground
while the new zone scrolls in from ahead, then run into the new arena. The clock stays
stopped from the killing hit or native resolution until the next native trigger.
Only the first launch, death recovery and exit may use the scene fade.

## Hard Boss Rush

Choose **Difficulty** in the bundled scene. [Player rules](../../../bossrush/boss-rush/README.md#difficulty)
cover lives, fuel and timing. [The hosted act policy](../mod-api-compatibility.md#hard-boss-encounters-in-the-09-candidate)
selects Hard when each cartridge binds its own boss objects. The host owns retries,
record keys, splits, lives and the starting loadout. Level rules suppress ordinary
ring collection. The flight stage supplies its own fuel domain and the same
50-ring start on every attempt. The level owns fuel drain and replenishment.

A boss arms its last attack on the penultimate hit or equivalent event. It changes
the next safe attack once. A legal hit can end the fight first. For example, with
precise positioning a single jump can chain ten hits in Chemical Plant. A clear
alone cannot prove the last move works. Exercise the cue, the response to a miss
and the next opening in the encounter tests too. Keep the exit, damage cooldown
and defeat signal with the original object. Stock campaigns and Normal use the
original attacks.

### Encounter and retry matrix

Numbers count successful hits unless a row specifies another condition. The first
number belongs to the first ID. Each row with `+` stays together when selected,
reordered or retried. Each part has its own timed split. The [Custom catalogue](../../../bossrush/boss-rush/src/main/java/openggf/bossrush/BossRushCustomRoute.java)
selects the applicable entries in each cartridge. It offers 45 to Sonic, 37 to
Tails and 20 to Knuckles, including the six possible linked pairs. Together they
cover 59 encounter IDs and 113 legal runner and encounter combinations.

| Sonic 1 | Clear | What to exercise |
| --- | --- | --- |
| GHZ | 10 | Faster sweeps stop over both ledges. Look for a pause at the chain apex and a low return. |
| MZ | 10 | Uneven eruptions and staggered bank fires. The harmless flame precedes the full warning on the same bank. |
| SYZ | 9 | Faster tracking leaves alternate supports in place. Dodge the shift by one column after the false lock. |
| LZ | 9 or summit | Faster climb with visible gargoyle warnings. Pass the upper double shot and try the no-hit ascent. |
| SLZ | 10 | Alternate drop waits. Reflect from the seesaws. The last two marks use different seesaws and leave one clear. |
| SBZ | Floor signal | Shorter laugh, false step, then the real button landing. The first press alone cannot end the split. |
| FZ | 10 | Faster piston stroke and a gap between inner plasma balls. The last outer pair waits at the launcher. |

| Sonic 2 | Clear | What to exercise |
| --- | --- | --- |
| EHZ | 10 | Unequal turn waits, then a brake and a rev before the last pass. |
| CPZ | 10 | Quicker pump cycle. The full bucket feints to the opposite side and tips over the committed bank. |
| ARZ | 10 | Two arrows form steps on one pillar. Climb to the lower ship during its pause. |
| CNZ | 10 | Alternating recovery waits. A charged ball commits to one side before a crossing with the field off. |
| HTZ | 10 | Staggered lava arcs leave the centre reachable. A false nozzle cue precedes the true warning. |
| MCZ | 10 | Debris marks a safe lane. The last dive rattles on the opposite flank before the committed descent. |
| OOZ | 10 | A chain miss still leads to the gun. See the early chain reversal and dodge one low, locked beam. |
| MTZ | 10 | Seven orbiters detach. Avoid two upper lines and hit the low return after the last orb is gone. |
| WFZ | 9 | Faster case. Watch the first lens cue, cross under the slide and use the full charge at the other edge. |
| DEZ1 + DEZ2 | 10 + 14 | Silver Sonic returns low after the high jump. The robot walks faster and commits to a long jet lock with a clear landing opening. |

| Sonic 3 & Knuckles | Clear | What to exercise |
| --- | --- | --- |
| AIZ1 / AIZ1K | 8 each | Shorter breath cycle. A stationary flame marks real ground before it burns. The false turn leaves one bank clear. The floor stays solid for Knuckles too. |
| AIZ2 / AIZ2K | 10 / 9 | Faster submerged return after the opening scroll. Read the adjacent splash or Knuckles' low splash and the longer exposure. |
| HCZ1 | 8 | A faster dive changes banks. The rockets recall and the machine brakes before the last pass. |
| HCZ2 / HCZ2K | 10 / 9 | Tighter patrol and launches. A harmless splash precedes the lift. Check Knuckles' ledge opening. |
| MGZ1 | 8 | Faster climb with a clear central strip. Chips on one side precede the drill warning on the other. |
| MGZ2 / MGZ2K | 9 each | Dodge the false zoom in the air or wait out the drill trail and use the low opening as Knuckles. |
| CNZ1 | 4 impacts | Faster top and a brake before reversal. Keep the lower floor intact and test the actual rebound. |
| CNZ2 | 10 | Faster tracking. The magnet dips, retracts, then drops after the ship crosses the midpoint. |
| ICZ1 / ICZ1K | 8 / 7 | Quicker orbit. Reversal lifts both the orbs and their collision points and leaves a longer gap on the lower path. |
| ICZ2 | 10 | Uneven burst intervals. After detachment the steam marks one side before a single jet. |
| LBZ1 / LBZ1K | 8 / 7 per machine | Quicker arm resets. The last arc hangs at the upper crossing. Knuckles faces two staggered machines and a low return. |
| LBZ2 + BEAM | 10 + 11 | Two tube strokes precede one shot. After the head sections fall, the rocket sweeps high and exposes its base. |
| LBZ2K + BIGARM | 10 + 9 | A surviving gun pod fires high. Big Arm stops, grabs on a low crossing and opens the cockpit after a miss. |
| MHZ1 | 8 | Quicker axe arcs. The head hangs and dips even when the tree has no logs left. |
| MHZ2 | 10 effective | Faster dashes. Retracted spikes mark the feint before a low opening. Only a fresh proxy contact may spend a hit. |
| FBZ1 | 7 self-strikes | Faster arm recovery. The plunger flashes twice and stays committed even if the runner steps off. |
| FBZ2 + HANG | 7 cycles + 9 | The laser reverses before aim lock. The hanging machine holds high and fires a single offset jet. Test Knuckles' automatic volleys. |
| SOZ1 | Sink | Quicker approaches and a short hop near the pit. A valid head knock or sink takes precedence. |
| SOZ2 | 8 exposed hits | The wall pauses at the reversal. One extra charge warning precedes a single projectile. A last hit during closure still counts. |
| LRZ1 | 8 | Faster tracking. One stop and a second pursuit lead into the grounded opening. |
| LRZ3 | 14 mines | Tighter launches. Read the pilot turn before the last side change and the delayed mine. |
| HPZ | 10 | Faster dash. Dust clears before a short guard and a long glide with back and overhead openings. |
| SSZG | 10 | Shorter sweeps. A short chain arc leads into the full return. |
| SSZM | 9 | Quicker radial travel. After seven orb releases use the pause between the second and third laser pairs. |
| SSZE | 10 | Faster ground attacks. A high dive leads into a low return dash and a standing opening. |
| SSZK + SUPER | 9 + 8 | Brake at the apex, pound and stand. In the second room the charged inward pass stops visibly before the unpowered descent. |
| SKDEZ1 | 9 per phase | The first flash leaves all eight orbiters. Watch the high lateral sweep after the last leap. |
| SKDEZ2 | 8 returns | Faster rolling and a short patrol between the final two robot drops. Match the robot to the shield. |
| GIANT + CHASE | 6 × 3 fingers, 10 core + 8 | Hands track faster. The beam cuts out and charges again once. During escape the ship alternates climbs and dips before settling low. |
| DDZ | 8 redirects, 8 carrier hits | Shorter missile gaps and quicker pursuit. Collect fuel, recover a missed missile and follow the last lane change. |

### How to check a change

- The `TestBossRushHardS*` tests drive the owning objects and special endings,
  including indirect hits and missed openings. `TestBossRushHard` covers the
  actual setup, keyboard input, retries, record separation and return to Normal.
- [Controller inputs](../../../src/test/resources/inputs/bossrush) are button holds
  from successful hosted runs. They contain no actor state. The [replay test](../../../src/test/java/com/openggf/TestBossRushHardInputs.java)
  checks the catalogue against the recordings even without ROMs. With verified
  cartridges, replay all 306 cold starts, including both splits for each linked
  pair, with `python3 tools/testing/maven_queue.py -Dmse=off -Dtest=TestBossRushHardInputs -Dopenggf.test.allBossRushInputs=true test`.
  Check all 339 splits, one launch per unit, zero deaths, retries and debug inputs.
  Three more runs carry the same controller through Labyrinth, Scrap Brain
  and Final Zone. At 320 pixels the suite also plays each complete Sonic route
  from launch to results, with 7, 11 and 31 fights respectively. The
  [31-fight run](../../../src/test/resources/inputs/bossrush/hard-s3k-full.txt)
  carries the escape into The Doomsday without resetting the controller.
  In The Doomsday, each combination lasts at least eight ticks and boost
  presses are at least 16 ticks apart. Check fuel and readability on a real
  pad as well. Ordinary test runs replay a smaller sample.
- For continuity use `python3 tools/testing/maven_queue.py -Dmse=off '-Dtest=TestBossRushIsland#hardThroughResults' -Dopenggf.test.allBossRushRoutes=true -Dopenggf.test.trackWidth=496 test`.
  Repeat at 320 and 800. This covers all eleven legal game and runner choices
  with assisted contacts. It checks entrances, transitions, resource rules and
  results. It cannot establish player difficulty.
- At 800, check the right Green Hill ledge, Spring Yard and Scrap Brain floors,
  a reflected Star Light hit, a complete plasma wave, the Angel Island log
  bridge, the IceCap entrance and Flying Battery's laser on a forward approach.
  Retain the native 320 camera and object timing. Replay the ordinary routes too.
- Before release, have people try missed cues, recovery, retries and full runs on
  physical pads, keyboard and touch. Check readability, long translations and
  right-to-left presentation on the target devices. Cold starts and assisted
  marathons do not establish that a player can finish the whole route on three lives.

### Wide room changes

The camera maximum on a repeating strip is its right edge minus the current
view width. Using the native 320-pixel wall there could stop the runner
before the wrap. The full width applies only during free running on the strip.
Star Light uses one more column on the left so the whole repeat fits before
the end of its map at $2300.

An 800-pixel view can still show the previous zone after an arena locks.
Extending Angel Island 2 by 192 pixels repeated a single 16-pixel landing
instead of a complete bank. Keep the real landing. Once the runner and
camera centre have cleared the post, withdraw the old picture across the
extra columns. The post and floor meet at the same place on a reversal.
The incoming room keeps its own walls when it takes over the ground.
In Sky Sanctuary the second room narrows after the six-pixel camera pan.
The picture recentres while Knuckles walks to the Emerald, preserving the
native camera position and the original control release.

## Palette isolation during preparation, 15 December

IceCap 1 and Lava Reef 3 can resolve an event colour before the first
draw. Deferring texture uploads alone still let a worker reserve and clear
rows in the outgoing game. The destination now owns its CPU palettes,
donor and sidekick roster, appearance rows and both fade generations from
assembly through sprite staging. Setup rehearsals discard the same private
owners. Only the render thread adopts the prepared rows and atlas, before
calling the live host. It clears a retiring bank before reusing its rows.

`TestPreparedLevelPaletteDeferral` compares each destination's first GPU
palette with a synchronous entry and checks the outgoing colours through
cancellation. It also exercises a delayed release, restored fade, failed
host callback and render-thread cleanup after an invalid worker discard.

## Continuous approach spike, 12–13 December

The owner approved a continuous track after the first handoff prototype.
This overrides the earlier proposal to dissolve the two pictures. Preserve
the outgoing ground and its motion. While only the runway is visible, shift
the camera and player together onto an extension of the destination's first
flat tile. Reveal the actual zone to the right of a fixed world boundary.
Reversing needs to reveal the same ground. Keep the clock stopped until
movement reaches the native encounter. Crossfade audio only.

Reuse the prepared world, entry, driver and first-use work. Use the IceCap
handoff's separation of resource ownership, readiness and publication. Each
game decodes its own data. The native Kosinski queues continue to govern
their own events. Stream a native map column at a time, up to 16,384
16-pixel cells, with at most 4 KiB of ROM pattern data per tick. Upload the
camera window and 256 pixels of lead before committing. There is no deadline
for the load. A slow machine sees a longer runway. Measure the worst
individual frame including rendering and audio, with a throttled CPU, an
empty shader cache and a four-second delay on the real worker. Count each
missed 60 Hz frame on the runway and through the native approach.
Measure frame-thread allocations against ordinary gameplay and a native
level start. Once opening work is bounded, compare the miss rate over
three sets of six cold crossings with paired native playback, including
any pauses from garbage collection in both measurements.

Keep the destination still until publication. Compare runs with no
artificial delay and with four and fifteen seconds of worker delay.
Stop on any change to a chargeable clock sample, rest-stop inventory,
result, split, player motion, destination random state, spawn, timer,
animation or counter at the join. A ready signal can admit terrain.
Only the in-world trigger can start the next split.

Spike Emerald Hill to Angel Island, Green Hill to Emerald Hill and the
short approach to Silver Sonic at 320 and 426 pixels. Check cold timing,
audio samples, EGL pictures, collision across the join, slow preparation,
jumping, rolling and reversing. Stop and report if a gap, camera snap,
missing or stale art, early boss, duplicate picture, forced placement or
unexplained timing difference remains. Stop if the paired miss rate
exceeds native playback. Keep the original handoff branch untouched.

## Implementation order and stop conditions

1. **Switch games first.** Exercise Emerald Hill into Angel Island and Green Hill
   into Emerald Hill with the real run host, stock modules, ROM-backed level
   builds, player, level events, renderer and synthesiser. Queue a detached
   destination while the source is live. No worker may publish to current
   services or touch GL. Keep running until the complete matching destination
   is ready. At one frame boundary publish the new module, gameplay owners,
   player, palette, patterns, scroll and music, retaining the host, camera
   alignment, movement, rings and shield. Keep the source ground, sky and
   moving actor on their side of the fixed join. Mix only the audio.
   Exercise cancellation, retry and teardown.
   Record install cost separately from preparation and capture readback. Inspect
   every frame around the change and sample both audio streams on a no-device sink.
   **Stop** if either route requires a scene relaunch, a black/loading frame,
   blocking level or driver construction, a second visible install frame, or
   cannot produce a clean, playable destination and continuous audio after
   addressing defects. Report the failed pair, owners, frames, timing and sound
   evidence before doing catalogue work. A fade is never a fallback.
2. **Prepare Sonic 1.** Split construction from publication. Compare prepared
   and ordinary loads for every encounter act, including shared zone data and
   Final Zone. Check cancellation and wrong-target rejection, ensure workers do
   not change live graphics or sounds, and drive a runway into a second Sonic 1
   arena. **Stop** on irreducible publication side effects, mismatched collision,
   art, camera, music or events, or a required synchronous reload.
3. **Qualify entry and resolution.** Derive each approach, lock, event phase,
   linked fight and escape from the game-owned routines. Test cold load, retry
   and prepared arrival. For Sonic 3 & Knuckles, prove an act-one fight whose
   assets come from the next act, then test the late-game special cases. Verify
   the visible act, actual loaded data, boss objects, palette, hit registration,
   native resolution and post-fight runway. **Stop** if the required reload or
   a linked encounter cannot be reached with the right state through supported
   game-owned entry paths. Never manufacture a kill, wait a fitted number of
   frames, carry over stale event state, or quietly omit a stalled encounter.
4. **Integrate the catalogue and setup.** Keep game, route and character choices
   in the bundled mod and game-specific entry rules in the owning games. Preserve
   the existing rules, restock and shared-stock behaviour, handle final carry
   and the Doomsday floor, and separate records by the selected route. Verify
   single games, pairs, all games, retry and restart at boundaries, and the
   complete ordered run. Check results with a long list of splits.

## Review stack after the spike

Supersede [the original handoff](https://github.com/OpenGGF/OpenGGF/pull/751)
with a fresh branch from GitHub develop at `65ecfb7f9d`. The original
branch stays at `c20e3690ae`. The spike
uses its detached session, loader, driver, cancellation and first-use
work. Its teleport, retained arrival, background preview and dissolve
are no longer the path across games. Carry over the ordinary factory fix.
Keep the outgoing fight code and the approach in the same review so
reviewers can see the boundary and the timer evidence together.

Each branch targets develop and includes the preceding layers. Review
the increment over the previous tip. Leave merging to the reviewer.

| Layer | Change | Evidence required before the next layer |
| --- | --- | --- |
| 1 | Continuous cross-game track, native join and driver, status and clock suspension, bounded graphics preparation | The three routes, both widths, motion, cancellation, timed and delayed checks below |
| 2 | Use the same path within a cartridge, prepare Sonic 1 and migrate all Sonic 1 and Sonic 2 approaches including the linked finales | Prepared and ordinary load parity, every adjacent pair, a Sonic 1 destination, retry, native escapes and short tunnels |
| 3 | Sonic 3 & Knuckles through Launch Base, including act-two data under act-one events | Cold load, prepared entry and retry with the correct visible act, art, palette, lock and resolution |
| 4 | Mushroom Hill through Doomsday, including special resolutions and the ring floor | Linked encounters, finales, inventory and exits driven by the game owners |
| 5 | Selection, integrated runs, presentation and records | All seven nonempty subsets, missing-cartridge cases, restart and retry across boundaries, rest, long results, PB separation and the full chain |
| 6 | Playable stops and repeating terrain, added 13 December | Run in, choose supplies in the world and leave to the right. Check stock, paused clocks, both widths and the same join after a short or long wait. |

The later stop change will replace the rest card. Keep the first
integrated run independently reviewable. Choose whole pieces of
native ground that repeat with matching height and collision at
the seam. Any slope must be in the fixed part of the approach,
so time on the treadmill cannot select a different landing.
A separate survey is looking at original act endings such as
the pyramid door. The runway remains the default.

Budget 13–21 hours after approval to a first integrated run if the
remaining entry gates pass. Allow 1–2 hours to re-cut the first layer,
3–5 for the two classic cartridges, 3–4 for the first half of Sonic 3
& Knuckles, 4–6 for the later half and 2–4 for selection and integration.
The largest uncertainty is the native state required by later act reloads
and linked finales. Stop at the first unsupported entry and report it.
No incoming Sonic 1 route, complete cartridge order or menu has been
qualified by these three crossings. The legacy single-game overload
still has its preview and dissolve pending the second layer.

Use the queue with at most two forks. Run focused behavioural checks and the
repository's audio, GL, sprite priority, facing and Sonic 3 & Knuckles guards
for each layer. Run `python3 tools/testing/maven_queue.py --suite all --forks 2`
on the final head. Attribute failures against the same selection on the base.
Capture on surfaceless EGL with both display variables absent. Check the
runway, publication, fixed join, approach and arena for lag, old
sprites, wrong palettes, scroll jumps and missing art. Attach representative
frames to the relevant review. Scope is the three cartridges only.

## Continuous track results, 13 December

The three crossings meet the motion, floor, timing and fairness gates
in the hardware EGL run below. The matrix qualifies these approaches
only. Separate stress observations on the software renderer follow.

### How the continuous track works

The outgoing fight releases the camera. The player can stop, reverse or
run laps of the repeated ground while a single worker resolves the next
stock game and builds an unpublished world. Its own loader decodes the
layout, dictionaries, art, collision and sound. As in IceCap, the producer
retains ownership until it can transfer the complete window once.
`RunwayApproach` uses `SeamlessTransitionResourceHandoff`. All native
archives in this window have already been decoded. There is no pending
native decompression claim. The hosted launch primes the compositor
on its actual target. During play the GL owner submits small transfers,
fences them and polls without waiting.

Staging writes at most one native map column or 16,384 cells of 16 pixels
per tick, whichever is smaller. One column spans 128 pixels in Sonic 2
and Sonic 3 & Knuckles, 256 in Sonic 1. Pattern uploads advance by at most
4 KiB of source tiles. A column resolves real blocks and both collision
paths through the same recorded layout the foreground writer uses. The
layout mutation pipeline commits the column to the private view. Nothing
is visible until the camera window, a further 256 pixels and their art
are ready. Subsequent scrolling uses ordinary coverage and placement.

The next input still belongs to the outgoing world. After that update,
the host moves both the camera and player to a flat extension of the
destination's first walkable cell. The entry coordinate marks the join
and the retry position. It is never used as a placement at the fight.
The strip retains its floor, measured line scroll rates, running
animation and sprite palettes. A foreground support covers the join
between two different skies. Both obstacles and scenery ahead come
from the destination. One status panel stays in place.
The audio driver changes in one transaction and the two streams mix
for 22 ticks.

### Checks and rejected approaches

* Emerald Hill to Angel Island uses the fire map with the first act still
  displayed. AIZ2_SonicResize1 and AIZ2_SonicResize2
  (sonic3k.asm:39091-39125) control the lock and spawn. Green Hill to
  Emerald Hill enters before LevEvents_EHZ2_Routine1
  (s2.asm:20409-20427). The short approach still has to pass
  LevEvents_DEZ_Routine1 (s2.asm:21698-21710). A join at $0150 let a
  long jump land above the tunnel. At $0170 the original wall encloses
  it. The player hits that wall, lands on the extension and runs inside.
* Each crossing checks 48 positions from 32 pixels before to 15 beyond
  the join with the real floor sensor. Each has zero distance and a flat
  attachment angle. Both path lookups agree. The test holds the worker,
  retires and replaces an unready request and rejects a mismatched one.
  Native movement must lead to a visible attackable boss, then retry at
  the destination's entry. It never spawns a boss.
* The first terrain copy exposed an upper storey in a high jump and
  stretched the last sky texel. Clip the column at the old visible top
  and replay four extra background cells. A straight camera reset caused
  a 21-pixel jump on the first airborne tick. Carry the old framing as
  look bias and let the movement owner recentre it. Follow the easing
  top limit inside the short room before it can accumulate a 16-pixel jump.
* Running into the low tunnel worked even when a full jump was almost
  invisible. At the apex the centre was only five pixels below the top,
  behind the status panel. The original support also obscured the body
  against the wall. Keep the open ground's headroom until the player
  enters the room. Move the wide arrow below the floor and the narrow
  post onto the far bank. Keep the trailing foot until it passes the
  clipping edge. Compare the visible half of the airborne mapping to
  framebuffer pixels and require clearance below the status panel.
  Emerald Hill's foreground flowers win over 80 of 128 sampled sprite
  pixels on one short jump. The test checks every opaque texel against
  the last source column and the actual mapping. Remember the final
  running stride before the source camera is retired. Reading its reset
  position shifted the flower pattern on both output widths.
* Both outgoing games skip displacement on take-off. Replaying the
  outgoing sprite on the destination's delayed display clock repeated
  that picture. Keep it on the live movement clock and use the carried
  speed and fraction to choose the origin for the first delayed scroll.
  Check adjacent pictures and compare the ground independently of the
  sprite, shield and HUD.
* The first cold path still resolved the input overlay and Angel Island
  event classes on the next tick, which reached 20.54 ms. Link those
  owners privately. Exercise all three samplers at hosted startup. The
  original unpaced probe skipped hundreds of source draws and left work
  for the runway. Draw the entire source fight, pace between samples and
  isolate the GPU. A concurrent unreserved run had 16–18 ms in EGL even
  before publication. Keep timing out of the general test suite.
* Measuring the whole runway also caught a 17.67 ms opening tick. Separate
  stitching the old layout from preparing the detached actor and sky. A
  tall, narrow edit can cover every row, so the foreground renderer selects
  the cheaper column upload when it moves less data. The measured opening
  includes the synchronous strip and preparation request.

* A cold renderer could still compile different sampling variants for
  a power-of-two plane or a missing scroll table. The descriptor textures
  use a guard texel where necessary, fetch by logical cell and bind a
  full neutral scroll table. The same sampling path runs on both sides.
  Do not draw a hidden destination while the outgoing strip covers the
  viewport. Keep native physics and object placement running underneath.
* Separate the secondary image catalogue lock from reads of the active
  cartridge. Prepare audio coordination, history, assets and the driver
  privately. Bind live observers and capture leases only at publication.
  Keeping those observers on the worker broke the existing ownership
  guard. A second attempt changed construction order for normal sound
  sessions. Preserve that order and adopt only the detached graph.
* The initial bundled HUD check expected the old split position. Check
  the new fixed status row and adjacent split row at both wide-screen
  anchors, including the empty pixel outside each plate. Both failures
  were absent at `dde70d41c0`. The audio architecture guard was unchanged.
* In the first post-shield cold set, the 320-pixel fire map stalled on
  transfer 67 of 86. Staging took 60.09 ms of a 62.27 ms tick with
  61.29 ms of frame-thread CPU and no overlapping GC. The same set
  included a 48.59 ms tick eight steps into the wide boss introduction.
  That one used 47.18 ms of EGL and 1.86 ms of frame-thread CPU. The
  original probe could name only the combined stage. Separate profiler
  buckets place transfer 67 at the first background column. The private
  renderer then allocated a pixel unpack buffer even though the live
  renderer already had one. The measurements do not identify the exact
  driver call in the earlier sample.
* Keep the incoming texture names and mappings private. Append each
  transfer to a fresh range of the live uploader. Retain the atlas
  upload buffer and fences through publication, and exchange just the
  texture storage for each plane. The GPU test cancels a half-filled
  texture, interleaves live and incoming writes and then switches
  between planes of different sizes. It reads both the preserved image
  and the first edit to the new one after the old storage is gone.
* GPU isolation alone did not isolate CPU scheduling. In one instrumented
  wide run the 17.64 ms switch used 8.48 ms on its thread. Linux recorded
  9.14 ms of runnable delay on that thread in the 25.82 ms window around
  it. This sample bounds the interference, without assigning every lost
  cycle to it. Reserve the machine for timings and keep both game and
  worker on the same two logical CPUs. Keep all misses visible in the
  report, including the request and the native introduction.
* On `5e675a362a` five of six fresh hardware runs passed. Green Hill
  to Emerald Hill at 320 missed its first runway step at 17.29 ms.
  Stitching took 3.63 ms, the preparation call 8.76 ms, gameplay
  1.05 ms and EGL 3.85 ms. The frame thread used 7.97 ms of CPU, with
  no overlapping VM pause. The interval alone cannot identify which
  other work delayed it. Publication took 7.77 ms and the rest of the
  route had no misses. The host now accepts only the target on opening.
  The next admission captures output settings. The following one
  supplies the shield and palette and queues the build. The worker
  constructs the deterministic module resolution context. Replacing
  a request between the two admissions retires it without submitting.
  The focused cold replay of the same approach opened in 8.95 ms. The
  request took 0.04 ms, output capture 1.64 ms and submission 0.40 ms.
  All 819 steps passed, with an 11.88 ms peak.

At `aefc5fb324` all 45 motion passes reached the native boss, removed a hit from its
ordinary starting health and retried at the expected entry. Each route
used running, rolling, reversal, short and full jumps, plus a jump and
a roll on the publication input at 320 and 426 output pixels. The other
three passes exercised a 400-pixel logical grid at its native width.
The actual flat joins were `$0F60/$030F` in Angel Island,
`$28A0/$0444` in Emerald Hill and `$0170/$0140` in the short tunnel.
The pairs give the world X coordinate and surface Y. The delay and
timing tests below use the held-right path. The motion matrix also
checks that an intentional final input is still applied.

### Runway opening and Green Hill background review

The first picture in each delay row is tick 0. It is the first completed
gameplay step after the host requests the runway. The preceding locked
fight correctly hid the extra widescreen area. At `e5a3d87468`,
`LevelBoundsMaskTransition` reprojected its outgoing edge into newly
playable space. The first affected output pixel was x=322 on a 426-pixel
output. The rightmost pixel was still 22/23 opaque, then 11/23 on tick 11,
1/23 on tick 21 and clear on tick 22. This happened on the real rest card
as well as the diagnostic run, on both departure games. The later
publication pictures were already clear.

The runway now releases the old mask history once, after stitching its
floor and opening the camera bounds. The next presentation uses the
newly playable interval immediately. Ordinary locks, including the next
boss lock, keep their existing mask. There is no additional fade.

`TestRunwayBackgroundContinuity` holds the real worker for 900 gameplay
steps at each width. It stores the hill band of the **finished** runway
picture, including any unintended masking. A separate boot defeats the
same boss without starting a runway. Its native background advances at
the same level frame, Y and continuous X, reading back after the background
pass so the ordinary arena foreground cannot obscure the comparison.
The fixture infers the continuous coordinate by counting camera wraps and
using the loaded level's block width. It checks the production accumulator
independently. The native comparison moves only this reference camera
through the measured positions. It does not step a second runner through
the original level beyond the boss room.

`Deform_GHZ` (_inc/DeformLayers (REV01).asm:127-144) places 40 lines of
hills and waterfalls below the mountains. On this route those are
scanlines 104 through 143. `PalCycle_GHZ` (_inc/PaletteCycle.asm:47-67)
cycles palette line 3, entries 8 through B every six ticks. All four
shades occur inside the pale spans. The same spans appear on the native
background. The table gives the longest uninterrupted run of these
colours on scanline 128 in each questioned 426-pixel picture.

| Wait tick | Local camera X | Continuous X | Waterfall width in output pixels |
| ---: | ---: | ---: | ---: |
| 53 | `$2A05` | `$2A05` | 170 |
| 106 | `$2ACE` | `$2ACE` | 170 |
| 159 | `$2A03` | `$2C03` | 105 |
| 212 | `$2A41` | `$2D41` | 17 |

All 26,856,000 pixels matched across 1,800 frames, with 19 wraps at
each width. Two controls reproduced the defects the comparison guards
against. With the old mask it detected all 22 affected wide pictures.
With the mask fixed but the background distance temporarily disconnected,
it caught the first wrap at tick 108 at 320 and tick 116 at 426. That
control produced 792 and 784 different pictures respectively. The real
distance is connected in the tested build.

A comparison between the cold runs at `c8fd8eb55e` and `9f212ea471`
found another difference, confined to the **outgoing** sky after
publication. In three cases the last two source pictures matched but
the old scenery scrolled at different speeds once it started leaving
the screen. The scroll-rate sampler took its starting point from the
worker's completion. A different fraction of a running stride changed
the interval over which it measured whole-pixel scroll.

The regression releases the worker on the first wrap or one tick later,
then takes the same departure stride after the third wrap. The original
code first differed on publication at pixel (1, 157) at 320 and (0, 159)
at 426. The renderer now samples at fixed 16-pixel terrain boundaries
and divides by the actual distance travelled, including any overshoot.
Departure was tick 201 at 320 and 213 at 426. All 61 and 74 full
pictures respectively matched, from the last source picture through
the last outgoing column. This comparison includes the whole sky since
both runs travel the same distance for exactly the same number of steps.

To repeat the comparison, run the following command with the verified
cartridges available. Images go under `target/diagnostics/boss-rush-wait-*`.

```bash
env -u DISPLAY -u WAYLAND_DISPLAY python3 tools/testing/maven_queue.py \
  -Dmse=off -Dopenggf.headless.gl=surfaceless-egl \
  -Dtest=TestRunwayBackgroundContinuity -Dopenggf.test.trackFrames=true test
```

At `00185910f5`, the twenty Green Hill wait pictures from the cold
forks also matched the independent band exactly. That check covers
both outgoing routes at both widths at ticks 0, 53, 106, 159 and 212.
The review captures are in `$HOME/scratch/boss-rush-2026-12-13-verified`.
`opening-426.png` pairs the first rest-card picture before and after
the correction. `mask-426.png` pairs ticks 0, 11, 21 and 22. In
`green-hill-320.png` and `green-hill-426.png` the left column is the
visible runway, the right the native background. The last row, at tick
899, comes from the 900-step worker hold. Coordinates are continuous
camera X in hexadecimal. `delay-*`, `publish-*`, `approach-*` and
`clock-*` use the three routes in the same order as the timing table.

### Opening work and allocation

On `00ba05f3f6`, five of the six cold hardware runs passed the strict
single-run check. The other missed one of the 4,450 measured ticks.
Emerald Hill to Angel Island at 426 took 20.85 ms on tick 0, including
13.48 ms in the ground command. The frame thread used 8.41 ms of CPU.
A G1 young evacuation paused the VM for 8.175 ms within the command,
before worker submission. Publication took 14.39 ms and every approach
tick passed. Counting only the approach would hide this opening cost.

For attribution, a frame-thread allocation counter on the same
implementation measured 852,672 bytes on the first Emerald Hill
runway tick at 426, of which 594,264 belonged to the ground command.
For Green Hill at 320 the same counts were 917,576 and 654,824 bytes.
Average allocations during ordinary boss escapes were 51,109 and
49,274 bytes per tick. The first thirty runway ticks averaged 70,357
and 71,527 bytes. Ordinary act loads allocated 3,809,992 and 4,400,720
bytes on the frame thread before the first draw.

A diagnostic Flight Recorder pass used `-XX:-UseTLAB` with allocation
stacks only around the first command and draw. Exclude that pass from
all timing comparisons. At Emerald Hill, linking three callbacks in
`LevelRunway.stitch` cost 411,712 bytes. Constructing the first driver
closure cost 181,624 bytes. The block descriptor copies were a small
fraction of that. A separate recording found three 381,712-byte
readback buffers allocated by the fixture immediately before the
opening. They now exist before the source fight. The source pictures
are read from the completed draws and encoded after the approach.

At `00185910f5` the mutation pipeline receives one typed plan.
A bounded table maps each occupied layout ID to at most one repeated
block. All required slots must be available before the layout changes.
The object router reuses its native callback paths and still checks
creator ownership and initial dispatch on retirement. A typed output
plan delays driver construction and callback linkage until the worker
runs. The binding alone configures the staged graph. A guard caught an
early version writing three fields from the plan. The guard passed on
`dde70d41c0` and on the corrected version without any test changes.

The following values are bytes on the frame thread. The load is the
ordinary source act load. Start and retry are their first full draws,
including gameplay and sound. Escape is the mean per native tick
after defeating the source. Stitch is inside opening. The last two
columns are the mean per full tick over the first 30 runway ticks
including opening, and over all runway ticks. Counters exclude the
worker, readback, assertions after presentation and PNG encoding.

| Approach | Output | Load | Start | Retry | Escape | Stitch | Opening | First 30 | All runway |
| --- | ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: |
| Emerald Hill to Angel Island | 320 | 3762920–3764024 | 11638896–11646328 | 203464–203848 | 51298 | 28648 | 131808–131856 | 46217 | 54998 |
| Emerald Hill to Angel Island | 426 | 3762728–3812336 | 11638952–11647048 | 207608–207736 | 51214 | 28648 | 131096–131192 | 46214 | 54626 |
| Green Hill to Emerald Hill | 320 | 4352624–4354048 | 11167856–11229480 | 451040–451600 | 49030 | 32992 | 139760–139920 | 45440 | 50435 |
| Green Hill to Emerald Hill | 426 | 4351992–4400784 | 11175368–11227824 | 453472–454504 | 49221 | 32992 | 132424–132448 | 43616 | 49458 |
| Green Hill to Silver Sonic | 320 | 4352000–4354208 | 11161048–11221120 | 449768–450704 | 49047 | 32992 | 139728–139920 | 45448 | 51202 |
| Green Hill to Silver Sonic | 426 | 4351880–4353240 | 11215672–11223896 | 449440–450480 | 49295 | 32992 | 132096–132488 | 43573 | 50548 |

The average across the first 30 ticks was 45,085 bytes. The
native escape averaged 49,800. Opening itself used more than a
steady tick, less than the first native escape tick (260696–264672
bytes) and less than the first draw on retry. The two ground commands
took 28,648 and 32,992 bytes. Reuse removed the large per-opening linkage cost.

### Throttled playback

We chose three repetitions of the same six cases before collecting
the data. Each pair used a fresh Java 25 process with class sharing
disabled, an empty shader cache, surfaceless EGL on a Radeon RX 9070 XT,
G1 and an exclusive reservation pinned to two logical CPUs. A four-second
delay on the real worker kept the runway moving for 240 steps.
There is no time limit for the worker in the implementation.

Each sample runs from input through simulation, audio synthesis, drawing
and GL completion. The first tick includes stitching and the request.
The approach includes publication, the run to the native trigger and
the introduction through an attackable boss. The paired control in
each process includes the native escape before the request and the
ordinary retry at the same destination through its native introduction.
It includes the first visible retry draw. The synchronous load is
measured separately and contributes no ticks to either rate. The
escape-only control excludes both the retry draw and introduction.

A tick taking at least 1/60 s fails the individual timing assertion.
For the paired gate, sum missed refresh periods and divide by all ticks
in that path, without removing GC or scheduling outliers. The Boss
Rush rate must be at most the native rate. Missing samples, repeat
pictures, failed motion or collision checks, gaps in the audio or
a failed encounter are separate failures. Times below are in ms.
Tick counts are totals for the three runs. Peaks are the worst single
tick across them.

| Approach | Output | Runway ticks | Approach ticks | Distance during delay (px) | Runway peak | Publish | To trigger peak | Intro peak | Boss Rush misses | Native misses |
| --- | ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: |
| Emerald Hill to Angel Island | 320 | 1107 | 1095 | 1058 | 8.69 | 11.67 | 11.67 | 8.07 | 0/2202 | 0/1920 |
| Emerald Hill to Angel Island | 426 | 1107 | 1131 | 1058 | 11.68 | 9.44 | 9.80 | 10.27 | 0/2238 | 0/1938 |
| Green Hill to Emerald Hill | 320 | 891 | 1566 | 1059 | 8.81 | 7.89 | 8.19 | 11.52 | 0/2457 | 0/2718 |
| Green Hill to Emerald Hill | 426 | 891 | 1605 | 1059 | 16.11 | 7.65 | 8.19 | 10.94 | 0/2496 | 0/2742 |
| Green Hill to Silver Sonic | 320 | 915 | 1050 | 1059 | 8.06 | 9.14 | 9.53 | 6.15 | 0/1965 | 1/2190 |
| Green Hill to Silver Sonic | 426 | 927 | 1089 | 1059 | 8.24 | 7.76 | 7.76 | 5.24 | 0/2016 | 0/2211 |

| Repetition | Boss Rush misses | Peak | Native misses | Peak | Escape only |
| ---: | ---: | ---: | ---: | ---: | ---: |
| 1 | 0/4462 | 10.94 | 0/4573 | 9.95 | 0/1598 |
| 2 | 0/4462 | 16.11 | 0/4573 | 8.01 | 0/1598 |
| 3 | 0/4450 | 10.98 | 1/4573 | 17.41 | 0/1598 |

The paired gate passed. Boss Rush missed 0 / 13,374 (0.00000%)
and native play missed 1 / 13,719 (0.00729%). The escape alone
missed 0 / 4,794 (0.00000%). The longest interval between
completed Boss Rush frames was 30.42 ms, with 0 complete refresh
periods lost to gaps. Staging took 48–88 steps. The largest
stage took 6.02 ms. The worst publication took 11.67 ms.
This is a finite offscreen comparison. It cannot observe scanout
or predict the frame rate of another machine.

The 1,134 pictures from two steps before through 60 after
publication contained no adjacent repeats. The test compares actual
ground displacement at the switch separately from the flashing shield.

The audio tap supplied 800 stereo frames per tick at 48 kHz without a
gap at the switch. The captures retain five consecutive pictures
centred on publication. They show the same moving ground, actor and
status panel, followed by the first destination columns from the right.
The dark side margins visible in the wide locked rooms are the stock
camera mask. The girder in the bundled host is a foreground decoration.
The cold probe draws the bundled status panel at a fixed 856 frames.
The separate timing probe drives the live clock and rest card.

The single native miss occurred on the first retry draw in the third
320-pixel Silver Sonic run. It took 17.41 ms, including 5.22 ms of
frame-thread CPU. G1 logged a 1.17 ms young evacuation and a 3.14 ms
remark overlapping that tick. The native rate includes this sample.

In that run preparation admitted departure at 297 steps instead of
309. An extra stride changes the outgoing hill and water positions.
Across the first 61 pictures starting at publication, the join was
visible in 55. All 2,042,880 pixels from the join to the right edge
matched the first run. Only the outgoing side differed. The complete
pictures matched from step 59 on, including the arena. All six sets
of opening and delayed-runway samples matched in all repetitions.

### Software rendering control

For this supplemental check Mesa llvmpipe shared two logical CPUs
with the game, VM and delayed worker. Set `LIBGL_ALWAYS_SOFTWARE=true`,
`GALLIUM_DRIVER=llvmpipe` and `-Dopenggf.test.nativeControl=true`.
After the approach the fixture plays a normal retry through the same
encounter without another handoff. These are single runs with empty
shader caches and a four-second worker hold. All times are in ms.

| Version | Approach | Output | Runway peak | Publish | Approach peak | Late ticks across both | First retry draw | Retry intro peak |
| --- | --- | ---: | ---: | ---: | ---: | ---: | ---: | ---: |
| Before | Emerald Hill to Angel Island | 426 | 18.76 | 10.17 | 13.76 | 1/746 | 19.90 | 9.52 |
| After | Emerald Hill to Angel Island | 426 | 16.69 | 8.31 | 12.24 | 1/746 | 18.75 | 8.87 |
| Before | Green Hill to Silver Sonic | 320 | 10.30 | 9.38 | 13.11 | 0/659 | 17.00 | 7.66 |
| After | Green Hill to Silver Sonic | 320 | 11.06 | 6.02 | 14.50 | 0/659 | 16.28 | 8.40 |

At `aefc5fb324` a G1 remark pause of 5.19 ms overlapped runway tick
249 in the 426-pixel case. The frame thread used 2.95 ms of CPU.
A separate Flight Recorder run with `jdk.ObjectAllocationOutsideTLAB`
and allocation stacks showed the level worker allocating 11,520,016
bytes in `AudioManager.PresentationBinding.prepareHandoff` via
`PcmHistoryRing`. That is 60 seconds of stereo history at 48 kHz.

At `00ba05f3f6` the detached driver uses one packet. Only after
compatibility checks at publication does it take the live ring. A new
epoch invalidates old cursors and starts with zero readable samples.
Retiring the old driver clears its own packet. An abandoned preparation
does not touch the output timeline. The 256 focused checks passed,
including reverse playback and the mixed packets after retirement.

In the second recording the worker no longer allocated that history.
The remaining large allocations came from opening and pinning ROM
data, ordinary atlas pages and sample indexes, and the foreground
tilemap. The largest was 4,194,320 bytes. The timing runs in the table
had recording disabled. After reuse, a 3.72 ms G1 remark still
overlapped tick 251, which used 2.80 ms of frame-thread CPU. One tick
in 1,405 missed the budget both before and after. The size of the
difference between two samples is not a performance guarantee.

Earlier controls also saw 18.91 ms in the native introduction at +267
without an overlapping collection and two late Emerald Hill escape
draws before the request. The retry draw can exceed a refresh period
without a handoff. The software results describe a limit of this
two-core setup. Use the hardware EGL and equality checks for acceptance.

### Run fairness and the fixed join

Boss Rush ends a split on native resolution. The escape is already free.
The first hosted step on the flat strip sets `RaceClock.suspended()`.
The destination's native arena flag releases the hold **after** the
trigger step. An old boss ID still present on a retiring strip cannot
open the next split. The first step of the fight counts again. Retry
rearms the same rule. `RunStep.ordinal()` still counts executed updates.
It is unsuitable as an attempt clock. Native act and local competition
timers hold, and Time Attack skips inputs, checkpoints, lap events and
ghost poses on suspended steps. A real pre-GO countdown still records.

The worker builds an unstepped session. Native events, randomness, spawn
and animation counters first advance on its own gameplay clock. The
outgoing strip remains interactive. Regardless of readiness, record the
first observed repeat of a steady forward stride. Include the
plain shield's script position and remaining hold. Additional waits
normally repeat complete cycles. A jump breaks the cycle and a Bubble
Shield can extend it across several jumps. Once the build is ready and
the stop is closed, allow 180 forward steps without a match before
offering the live pose. Keep that budget through jumps and rolls.
Only a matching stride can supply saved landing fractions. The
outgoing controller still owns the last input, including a deliberate
jump or roll. Carry the player's screen
offset, height above the floor, fractions, velocity, motion flags and
direction to preserve that input. Carry the player's chosen rings and
shield. The mod keeps supplies, lives, splits and total. Leave the
outgoing RNG, native timers, objects, scores, animation clocks and
world counters behind. A longer wait has no input to a destination clock.

For a midair crossing, centre the camera window on the runner's screen
position. Using the floor moved the camera by a full fast scroll on the
first step. Carry underwater status between submerged positions to avoid
a second water entry. The Hydrocity tunnel current starts on its native
terrain, outside the synthetic approach. When the destination only has
a basic shield, play the outgoing elemental animation until the join
covers it. The destination still owns the new shield.

`TestRunwayTiming` used the bundled host, rest card, real game loop, EGL
and native damage callbacks. An injected hit reduces each boss to its
last hit during the object pass to keep the route short. Native code
owns the defeat signal. Hold right to run and brake at the lock. Take a
plain shield on the rest card before Angel Island and Silver Sonic.
Before Emerald Hill, choose Continue without a pickup. Only the number
of held-right steps on the outgoing strip varies. Apart from the chosen
pickup, every such step must have the same run time, splits, readings
in all three time-attack timing modes, act time, rings,
shield, score and lives. Compare **every** other timing sample and both
results. At the first crossing of the fixed join and again at the trigger,
compare subpixels, velocity, pose and animation state, RNG, registered timers, act timer,
frame and object clocks, V-int phase, ring phase, slot and spawn state,
camera and a hash of destination pixels. Do not compare moving pixels
from the outgoing sky. The test separately measures the worker delay.

Checking the body alone missed a real defect. With a shield taken from
the rest card, 133 and 337 steps gave the same running pose and native
world, but different retained sprite hashes (`65917842` and
`f3d58229`). The plain shield has an independent script. Ani_obj38
(s2.asm:42682-42685) uses mapping 5 repeatedly. Ani_Shield
(_anim/Shield and Invincibility.asm:5-13) repeats mapping 0 and holds
each step for two ticks. Departure now samples the script cursor and
remaining hold along with the running stride. It waits for both to
recur. It never sets the animation to a fitted frame. The timing
probe compares the source script position, the retained actor pixels
and the destination shield phase. Natural motion of the old background
during a longer wait is intentionally outside that comparison.

A second defect held the 426-pixel Silver Sonic approach on the strip
for 4,525 steps. At full speed the first sampled pose was still a walk.
Sonic_Animate.walkrunroll (_incObj/01 Sonic.asm:2255-2259) tests the
hold first. Its .nomodspeed branch (_incObj/01 Sonic.asm:2293-2298)
selects a run at `$600`. Mapping 11 never recurred
after the character reached the running cycle of 30–33. Observing a
repeat before choosing the departure pose removes that dependency.
The ordinary timing regression uses the wide output by default.

All 18 runs passed on two CPU cores. Numbers are in frames. The three
wait columns are the actual number of steps on the old strip at each
injected delay. Trigger counts from the publication picture as frame 1.
Each row had identical splits, total, displayed and recorded clocks,
laps, checkpoints, join state and trigger state across the three delays.
The race index is the last recorded frame in all three timing modes.
The two hashes cover the retained actor and the destination image at
the join.

| Approach | Output | 0 s | 4 s | 15 s | Trigger | Splits | Total | Race index | Actor | Join pixels |
| --- | ---: | ---: | ---: | ---: | ---: | --- | ---: | ---: | --- | --- |
| Emerald Hill to Angel Island | 320 | 193 | 373 | 1033 | 58 | 449 + 308 | 757 | 1030 | `65917842` | `a157f645` |
| Emerald Hill to Angel Island | 426 | 193 | 373 | 1033 | 70 | 449 + 308 | 757 | 1053 | `fe6b261b` | `67cd5007` |
| Green Hill to Emerald Hill | 320 | 143 | 287 | 947 | 74 | 150 + 449 | 599 | 900 | `f584c16d` | `81423dd5` |
| Green Hill to Emerald Hill | 426 | 143 | 299 | 947 | 87 | 150 + 449 | 599 | 923 | `a35e6fba` | `0d5e4544` |
| Green Hill to Silver Sonic | 320 | 145 | 301 | 961 | 91 | 150 + 260 | 410 | 711 | `f584c16d` | `235e0c3c` |
| Green Hill to Silver Sonic | 426 | 147 | 303 | 951 | 104 | 150 + 260 | 410 | 734 | `c2dac3f8` | `29b1ef66` |

All six rows had forward speed `$600` at the join. At 320 output pixels,
Angel Island had level and V-int counters 31 and object frame 32.
Both other destinations had 32 for all three. At 426 they were 38,
38 and 39 for Angel Island, and 39 throughout for the others. The
sampled RNG seed was zero in all three worlds. The test compares the
seed and flavour, including nonzero values if those loaders ever use
randomness before the join. A separate saved-ghost check inserts 240
suspended steps carrying a false finish and checkpoint. The recording
contains just the three live inputs, the real checkpoint and finish.
A separate test advances both native competition banks, holds both for
240 steps, releases them together and checks retry and restored state.

For the timed comparison use the same isolated environment below with
`-Dtest=TestRunwayTiming -Dopenggf.test.fairness=true` and each width.
Allow about 100 seconds per width and set the scheduling estimate
accordingly. Add `-Dopenggf.test.trackFrames=true` for the live rest,
publish, approach, join, trigger, resume and arena pictures. Without the
fairness flag the test holds the worker at a barrier to force a longer
wait without sleeping.

### Reproducing the continuous track

Use one fresh fork per route and width. The following Linux example uses
two available CPU cores, a four-second delay on the shared level worker
and a new empty shader cache. Choose an allowed pair on the host. The
test presents the source fight at 60 Hz before starting the measurement.
It times each complete game, audio and EGL tick from the runway request
until the destination boss is on screen and attackable. The first tick
includes ground stitching, the request and its draw. It also checks the
interval between completions for lost whole refresh periods. Readback and PNG
encoding stay outside the tick timer. Inspect the reported maximum and
the missed count for each phase. Preparation duration is unrestricted.

The cold probe deliberately issues the two runway commands just before
the first admission. This charges the output snapshot to the first step
as well. The bundled host calls them during admission, after that step's
readiness sample. It captures output on the following step. Both paths
charge all staging work to their measured runway ticks.

```sh
scratch=$(mktemp -d "$HOME/scratch/agent-tmp/runtime/task-XXXXXXXX")
unset DISPLAY WAYLAND_DISPLAY
export TMPDIR="$scratch"
export JAVA_TOOL_OPTIONS="-Djava.io.tmpdir=$scratch"
export MAVEN_OPTS="-Djava.io.tmpdir=$scratch"
export MESA_SHADER_CACHE_DIR="$scratch/shaders"
export __GL_SHADER_DISK_CACHE_PATH="$MESA_SHADER_CACHE_DIR"
mkdir "$MESA_SHADER_CACHE_DIR"
agent-run --cores 2 --mem 1250M --vram 128M --exclusive --est 42s --java-cores \
  --label openggf-runway-throttled -- taskset --cpu-list 2,3 \
  python3 tools/testing/maven_queue.py --no-agent-run -Dmse=off \
  -Dopenggf.headless.gl=surfaceless-egl "-Dopenggf.test.tmpdir=$scratch/tests" \
  -Dtest=TestHostedCartridgeHandoff#emeraldHillToAngelIsland \
  -Dopenggf.test.coldHandoff=true -Dopenggf.test.nativeControl=true \
  -Dopenggf.test.workerDelayMs=4000 \
  -Dopenggf.test.trackWidth=320 -Dopenggf.test.trackFrames=true \
  -Dtest.cds.argLine=-Xshare:off -Dsurefire.forkCount=1 -Dsurefire.reuseForks=false test
```

Repeat with `greenHillToEmeraldHill` and `greenHillToSilverSonic` and at
426 pixels. Repeat the set three times with fresh processes and caches.
This is a real EGL output width. The engine's wide tile grid
is 400 logical pixels, aligned to 16-pixel columns. At the arena lock the
existing widescreen mask covers the extra margin. The 320-pixel case is
native. Each route writes images below `target/diagnostics/boss-rush-*`.
Files named `runway-*` show the moving track during the delay, `switch*`
cover the publication and two adjacent ticks on either side, and
`track-*` show the approach. The `arena.png` frame requires an attackable
native boss.

For the unpaced motion matrix, omit cold mode and the delay. Pass
`-Dopenggf.test.trackMotion=` with `RUN`, `ROLL`, `REVERSE`, `JUMP`,
`LONG_JUMP`, `SWITCH_JUMP` or `SWITCH_ROLL`. A test barrier holds the
worker for 24 steps. The fixture replaces the request while it is still
pending and checks that no private build can change the live level.


### Validation and handoff

The local `feature/ai-boss-rush-track` checkout extends the handoff
prototype at `c20e3690ae`. It preserves the reviewed branch and its
workflows. The implementation owner is the Boss Rush spike author.
Use the repeated motion, timed playback and fairness comparisons above
alongside the ordinary tests. The default suite avoids timing assertions.
There is no new menu or enabled cartridge route in this spike.

At `aefc5fb324` a single-fork run with `-Pguards` passed 857 tests in 74
classes without skips. This included the real host and mod, local
competition and Time Attack recording, the shared-data-source and Mod
API pins, audio and presentation ownership, headless teardown, GL setup,
sprite priority, facing and the four required Sonic 3 & Knuckles checks.
The staged citation check passed. The same 23 stale references found by
a whole-file scan are present at the original handoff revision.

The first ROM-free run at `c8fd8eb55e` passed the main suite and
exposed three guard failures. Two architecture checks caught the level
code referring directly to the hosted mod contract and input overlay.
The host now translates the terrain position and prepares its own input
state on the worker. The trace guard caught the runway calling the
private ghost presentation bridge. The playable sprite owner now advances
a detached animation body and exposes only its frame and flips. A real
running player retains its full presentation state and identical pixels
through 30 steps and a reseed of the detached body. The same two guard
classes passed all 45 tests on `dde70d41c0`. No guard was relaxed.

The first broad run at `e5a3d87468` reported 18,938 tests, one failure,
one error and 49 skips. The object-slot ownership guard saw its reserved
search operation used for grouping adjacent dirty map rows. On the
`dde70d41c0` baseline all 11 allocator tests passed. The tilemap now
coalesces adjacent rows directly from the dirty flags. The guard is
unchanged.

At `5e675a362a`, `python3 tools/testing/maven_queue.py --suite all
--forks 2 --base github/develop` discovered every requested ROM property.
The main suite ran 18,941 tests with no assertion failures, one inherited
error and 49 skips. The release skip classifier accepted all 49, covering
45 optional native references and four opt-ins. The error stops the
wrapper before the guard and translation phases.

The secondary catalogue test fails at line 34 with
`Failed to open secondary ROM: s3k.gen` on both `5e675a362a` and
`dde70d41c0`. A verified absolute path in the test property does not
set the runtime catalogue key. As a control, point `roms.sonic3k` at
the same existing cartridge in each otherwise unconfigured checkout.
Run `TestRomManagerLocationResolution#secondaryRomsSelectEachConfiguredGameAndResolveRelativePaths`
then the secondary catalogue test in alphabetical order. The first
test resets configuration to defaults in teardown. In one reused JVM
the second test fails identically on both revisions. In separate JVMs
both tests pass on both revisions. The temporary settings were removed.
No fixture, runtime default or cartridge changed.

The ROM-free run with `--no-roms` passed the main suite with 18,772
tests and 507 skips. The same run passed 767 guards without skips and
all 13 translation tooling tests. The outer process exited with signal
143 after printing the results. A separate `--suite i18n` run completed
with exit code zero and the existing translation gap warnings.

The allocation follow-up passed 482 focused tests before the final
ownership correction. At `00185910f5`, all 276 follow-up checks passed
without skips, including the owner guard, pixel regressions and real
run host. The timing and delayed-worker tables above use that revision.
The stack starts with a clean commit against the newer development
tip. Run the focused checks and both broad selections there before
submitting it for review.

### Review branch

The first layer starts at `7f2859c383` on `65ecfb7f9d`. The new
development commits changed the probe index. Both index changes are
preserved. No workflow change was required. The 1,152-test focused
selection exposed one failure in the session composition guard.
All four tests of that guard passed on the new base. The output plan
retained physical device settings after the allocation fix. Capture
the output rate, frame rate, region, FM core and capture choice instead.
Moving the settings alone exposed the second check in the same test.
The driver plan also constructed a session directly. The presentation
binding now has a single constructor path for live and prepared drivers.
It accepts immutable inputs, so a worker can use it without touching the
live graph. Installation still rejects a changed cadence. The guard is
unchanged.

On `e9fee1ceaa`, the 1,152 focused tests and 18,774 ROM-free main
tests (508 skips) had no failures. The broad run caught a separate
placement guard. All 95 architectural source tests passed on the
base. The callback router was making the placement call directly.
The manager once again delegates removal to its placement controller.
The router still checks the reservation around the call and applies
the creator boundary only for creator objects. The native path keeps
the allocation savings. Neither the guard nor its budget changed.

At `b9c7c764dd`, 1,247 focused tests passed. The ROM-free selection
passed with 18,774 main tests (508 skips), 767 guards and the catalogue
checks. The audio logs nevertheless recorded two rejected commands
during the focused run. The worker ran the ordinary speed-shoes reset
against the live timeline. Hold the worker during submission, record
the timeline length and release it without advancing the game. On
that revision three outgoing commands became four. Move the reset
behind audio publication and before the first music command. A cancelled
load must leave the outgoing driver's timeline unchanged.

### Review of the first continuous track

On `782aef8e6b`, the receiver remapped the source shield in place.
The first different pixel in the staged actor was 1315. The native
sheet drew `#2424b6` and the shared sheet drew `#4949ff`. Compare
the entire actor at the same pose and verify that removing the shield
changes the reference. Only the receiver now remaps a copy.

Changing the sample rate threw during installation after the old mode
had already retired. A same-rate device change also published too
early. The owner checks the source, producer, sink, cadence, FM core,
region, capture and tuning before transferring any world resources.
A stale reservation retires the private graph, rebuilds against the
same cartridge profile on the worker and waits for the same stride.
The test holds that worker for 30 more steps and verifies the old
mode, reader and host. A device that rejects the profile exercises
the existing backend rollback and ends the run on the original world.
A first implementation at `c7022c6ee0` caught that rejection in the level
owner. The broad catch guard rejected it. All four guard tests passed
on `65ecfb7f9d`. Use the existing hosted callback boundary for audio
and keep the subsequent world transfer outside that boundary.

The original reader and the return reader were distinct on the old
branch. Keep the outgoing reader in the cartridge cache, and close
the borrowed view on publication or retirement. The return trip
through Angel Island now uses the original Emerald Hill reader.
An already staged driver and the retained sky, floor and actor also
belong to the reservation until publication. A retry used to leave
the retained planes live after the next draw. It now releases them.

The 128-pixel strip previously built a new 229,376-byte pixel array
on every draw. Cache the strip, compare packed tile contents and
attributes and redraw changed tiles, palette lines or a changed
vertical aperture. Exercise 300 identical draws at 16 and 128 pixels,
change the art and palette in place, clip the picture and restore it.
The unused prepared background, scroll and blend paths were removed
along with the redundant game loop branch.

### Verification after review

The code at `67e5664a2d` passed 1,325 focused tests with
no skips, including the ten new lifetime and strip cases. The ROM-free run
reported 18,783 main tests with 517 skips and no failures. All 767
guard tests and the catalogue check passed. The catalogue check also
reported existing translation gaps in 19 locales. Policy checks passed.

The same two CPUs, Radeon RX 9070 XT, G1 and surfaceless EGL ran each
crossing in a new JVM with a new shader cache. Preparation waited four
seconds on the worker. Times are in milliseconds and include rendering.

| Crossing | Width | Runway ticks | Approach ticks | Peak runway | Publication | Peak approach | Missed | Native missed |
| --- | ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: |
| Emerald Hill to Angel Island | 320 | 369 | 365 | 10.66 | 8.88 | 8.88 | 0 | 0 |
| Green Hill to Emerald Hill | 320 | 297 | 522 | 7.24 | 9.38 | 9.88 | 0 | 0 |
| Green Hill to Death Egg | 320 | 309 | 350 | 7.05 | 9.87 | 9.87 | 0 | 0 |
| Emerald Hill to Angel Island | 426 | 369 | 377 | 7.61 | 7.77 | 10.41 | 0 | 0 |
| Green Hill to Emerald Hill | 426 | 297 | 535 | 13.54 | 8.63 | 8.63 | 0 | 0 |
| Green Hill to Death Egg | 426 | 309 | 363 | 8.89 | 11.17 | 11.17 | 0 | 0 |

The review pass missed 0 of 4,462 runway and approach ticks
(0.00000%) and 0 of 4,573 native ticks (0.00000%).
The worst complete tick took 13.54 ms and the longest interval
between completed frames was 26.18 ms. The measured wait covered
1,052–1,059 pixels. All three bosses became attackable
at both widths. Each of the six sequences contains 143 consecutive
frames from two ticks before publication. None of the 852 adjacent
pairs repeated. The first three publication readbacks agree exactly
with the recorded track in each sequence. The [guide](../../modding/guides/gameplay-runs.md)
shows twelve frames from the reviewed build. The wide captures fill
the aperture during the wait. The native camera mask returns at the
locked room, as in the original crossing.

The same inputs ran with 0, 4 and 15 seconds of worker delay.
Each row compares the complete timer history, split times, join and
trigger snapshots, including the player, shield, RNG and native clocks.

| Crossing | Width | Ticks waiting at 0 / 4 / 15 s | Trigger | Splits | Total |
| --- | ---: | ---: | ---: | ---: | ---: |
| Emerald Hill to Angel Island | 320 | 193 / 373 / 1033 | +58 | 449 / 308 | 757 |
| Green Hill to Emerald Hill | 320 | 143 / 287 / 947 | +74 | 150 / 449 | 599 |
| Green Hill to Death Egg | 320 | 145 / 301 / 961 | +91 | 150 / 260 | 410 |
| Emerald Hill to Angel Island | 426 | 193 / 373 / 1033 | +70 | 449 / 308 | 757 |
| Green Hill to Emerald Hill | 426 | 143 / 299 / 947 | +87 | 150 / 449 | 599 |
| Green Hill to Death Egg | 426 | 147 / 303 / 963 | +104 | 150 / 260 | 410 |

## Sonic 1 and Sonic 2 encounter matrix

The next branch starts at `868a475fb4`. Its scope is the cartridge
catalogue and the host path. The public setup still launches Sonic 2 until
the selection layer. The ordinary encounter overload retains its old
semantics for other creators. Boss Rush uses a destination even when the
two acts belong to one cartridge. That gives every loaded act its own
terrain, event owners, graphics and driver. The incoming session pins the
active image for a same-game load. An unavailable destination aborts the
run.

For the first cartridge, `TestSonic1PreparedLevelLoads` compares ordinary
and detached loads for all seven fights, including loop flags. A prepared
entry rejects a different source or explicit resident-resource policy.
`TestSonic2PreparedLevelLoads` includes Wing Fortress and the Death Egg.
The next two tables distinguish the selected centre of an approach from
the game's event. The marker is a mode choice on the decoded floor.
The camera and boss come from the original event. Coordinates are hex.

| Fight | Approach centre | Native owner |
| --- | --- | --- |
| Green Hill 3 | 29F0 / 03AC | DLE_GHZ3_Boss (_inc/DynamicLevelEvents.asm:168-190) |
| Marble 3 | 16A0 / 0287 | DLE_MZ3_Boss (_inc/DynamicLevelEvents.asm:445-471) |
| Spring Yard 3 | 2BC0 / 054D | DLE_SYZ3_Main (_inc/DynamicLevelEvents.asm:603-635) installs the arena floor |
| Labyrinth 3 | 1D18 / 05EC | DLE_LZ3 (_inc/DynamicLevelEvents.asm:225-264) starts the chase. BLZ_ShipWait (_incObj/77 Boss - LZ Main.asm:304-321) resolves the climb |
| Star Light 3 | 1FF0 / 02CC | DLE_SLZ3_Main (_inc/DynamicLevelEvents.asm:513-542) |
| Scrap Brain 2 | 1FA0 / 05AC | Got_SBZ2_Boundary (_incObj/3A Got Through Card.asm:269-276) opens the corridor. SEgg_Leap (_incObj/82, 83 SBZ Eggman Cutscene and Crumbling Floor.asm:113-153) signals the floor release |
| Final Zone | 2320 / 05AC | DLE_FZ_Main (_inc/DynamicLevelEvents.asm:763-796). BossFinal_Eggman_Crush (_incObj/85,84,86 Boss - FZ Main, Cylinders, and Plasma Balls.asm:235-260) takes the last contact before retraction |

| Fight | Approach centre | Native owner |
| --- | --- | --- |
| Emerald Hill 2 | 28A0 / 042D | LevEvents_EHZ2_Routine2 (s2.asm:20428-20441) |
| Chemical Plant 2 | 2AA8 / 04EC | LevEvents_CPZ2_Routine2 (s2.asm:21637-21650) |
| Aquatic Ruin 2 | 2898 / 0463 | LevEvents_ARZ2_Routine1 (s2.asm:21769-21779) before the final camera lock |
| Casino Night 2 | 2918 / 06EC | LevEvents_CNZ2_Routine2 (s2.asm:21552-21566) |
| Hill Top 2 | 2EC0 / 0510 | LevEvents_HTZ2_Routine7 (s2.asm:21254-21267) |
| Mystic Cave 2 | 2178 / 066C | LevEvents_MCZ2_Routine2 (s2.asm:21445-21469) |
| Oil Ocean 2 | 28C0 / 024C | LevEvents_OOZ2_Routine2 (s2.asm:21356-21369) |
| Metropolis 3 | 2B08 / 04AC | LevEvents_MTZ3_Routine3 (s2.asm:20536-20549) |
| Wing Fortress | 2B10 / 04EC | LevEvents_WFZ_Routine5 (s2.asm:20681-20692) loads the case. ObjC5_CaseStart (s2.asm:81422-81445) fades the music without a boss ID |
| Silver Sonic | 0170 / 012C | LevEvents_DEZ_Routine1 (s2.asm:21698-21710) creates the boss. The corridor keeps the same ID at loc_39BA4 (s2.asm:78063-78075) |
| Death Egg Robot | Live corridor | LevEvents_DEZ_Routine3 (s2.asm:21720-21730) queues art. LevEvents_DEZ_Routine4 (s2.asm:21732-21743) locks the room. ObjC7_CheckHit (s2.asm:83863-83877) leads to ObjC7_Beaten (s2.asm:83899-83908) |

Each half of the Death Egg has a split. The corridor keeps the level,
actor, camera, objects and event script. Retry uses the Silver Sonic
entrance and original supplies, removes a now-incomplete pair from the
split list and keeps charged frames and spent stock. No hidden launch or
second arrival can substitute for that corridor.

### Corrections from the route checks

* A cold Emerald Hill entrance at Y 0430 settled three pixels higher.
  The catalogue uses the standing centre on the measured terrain.
* A prepared Casino Night reached shader construction on the level
  worker. The native driver aborted at `glCreateShader`. The provider
  now keeps slot pictures pending during private assembly. A real display
  request creates the overlay resources on the render thread. The route
  test checks both sides of that request.
* The Star Light source repeated a lamp every 16 pixels. A floor row
  removes the scenery above the floor from both drawing and collision.
  This also removes the door in front of Silver Sonic. Wing Fortress
  exposed separate native ring placements after object retirement.
  Suppress stage ring drawing and collection for the lifetime of the
  repeated strip. The approach retains its own original ring list beyond
  the join.
* At 426 pixels, braking on the Chemical Plant lock left the test runner
  at X 2B0B. The first panel at 2B10 opened during the escape and the
  player fell through the water. The placement is in `level/objects/CPZ_2.bin`.
  Obj0B_Init (s2.asm:45879-45898) supplies the half-width. The player can
  walk back to the permanent bank. Change only the test inputs.
* In the original menu, a short press to continue concealed an input bug. Holding right for
  600 steps while the card was open let the next arena start. The scene
  guard did not forward the host's input hold. The guard now routes
  that callback through the creator boundary. A one-frame supply action
  and the longer hold combine until both release.
* Collision can turn on while a ship is still flying into the picture.
  Wait until the body enters the visible arena before submitting a hit.
  Marble's check waits for the first attack. In Spring Yard the player
  brakes on the central blocks. For a cold Wing Fortress arrival the
  camera starts at Y 048C. ObjC5_CaseBoundary (s2.asm:81399-81411) sets
  the maximum to 0442. Jumping towards the platforms brings the case
  into view. The prepared arrival already has it in view.
* The previous eight-boss total is incomparable with an eleven-boss
  total. Preserve existing files. Scope the new times to the longer
  route and page through groups of eight on the result screen.

### Scope of the checks

The inputs in `TestBossRushCartridges` and `TestBossRushEncounters` operate
the live scene, controller, camera and event routines. They exercise the
native hit windows, accelerate remaining hit counts and submit the last
contact during the actual object pass. Labyrinth uses an assisted climb
after the ship starts moving. Its waypoint sequence runs normally.
Final Zone submits a contact against an exposed cylinder. These checks
qualify entries, resolution signals, rests, retries and transfers. They
do not play complete fights or certify the rest of the acts.

The [426-pixel captures](../../modding/guides/images/continuous-cartridges.png)
include the playable stop and status strip. Each picture is a whole gameplay draw.
The locked arenas show their native margins at the edges. The preceding
runway and the join fill the whole width. The corridor sequence has no
publication between Silver Sonic and the robot.

On the classic-route branch, the focused queue ran 1,591 tests with
no failures or skips, including all four Sonic 3 & Knuckles loading
checks, the headless and object guards, the signature pin and both
cartridges. A second pass of the 23 cartridge cases with
`-Dopenggf.test.trackWidth=426` covered the wider drawings.
The saved figure matches its 24 full-size source frames pixel for
pixel in RGB. The two complete chain tests play Sonic across the
18 encounters at 426 and Tails across the 11 second-cartridge
encounters at 320. The tests check both paths to a linked retry
and an exit into an earlier cartridge.

### Rechecking the classic route

The first ROM-free run on `c210effb36` passed Main. The broad catch
guard caught the old Casino Night shader handler moving into deferred
display setup. The guard passed on the development base. A missing
shader now reports the I/O failure through the caller. Other failures
propagate directly. The previous exception allowance has been removed.

### Reader, atlas and display review

At `94bbd5448a` the temporary primary view could own a second reader
for the same donor. Publishing the world closed that reader with the
view. A detached session now asks the engine to open donors. The
lifetime test opens the first cartridge as a donor while preparing
the third from the second, publishes the prepared session, then reads
the same donor's header again. Logical image queries take the image
catalogue lock without holding the active reader's monitor. A lookup on
another thread completes while the test owns the primary monitor.

Replacing the atlas discarded shared entries even when the destination
had no replacement. Use the same level ranges as ordinary reclamation.
Capture immutable slot addresses before submission and reserve them on
the worker. A destination write takes precedence. Copy up to 128 missing
patterns per runway step before uploading the private pages. Tests
exercise aliases across two pages, verify the player's DPLC address
and read back dust, donor shield and menu texels from the new GL texture
on both Green Hill routes.

Obj01_Init (s2.asm:36179-36185) assigns bucket 2 to Sonic and
Obj38_Main (s2.asm:42394-42401) assigns bucket 1 to the shield.
The outgoing actor drew these in reverse. The new check samples
contrasting pixels over the player near the seam and preserves the
priority of high foreground tiles. The first version of the test
treated an occluding leaf as a shield pixel.

The display resolver always selects 224 logical lines. A direct call
with 240 lines could index beyond the runway shader's table. The pass
and shader now agree on a 240-row capacity. The last-row test moves
the background seven pixels and checks the preceding row stays still.
A 16-pixel shift repeated the source art exactly, so it could not
distinguish a moving row. Unknown game codes now decline both setup
and advance and leave the prepared encounter available.

At `3a8c65ca73` the focused selection passed 1,707 tests with zero
skips. The cold checks used the same two-core reservation, renderer,
four-second delay, fresh JVMs and empty shader caches as the first
review. Times include drawing and are in milliseconds.

| Crossing | Width | Runway ticks | Approach ticks | Peak runway | Publication | Peak approach |
| --- | ---: | ---: | ---: | ---: | ---: | ---: |
| Emerald Hill to Angel Island | 320 | 369 | 365 | 7.54 | 8.80 | 8.80 |
| Green Hill to Emerald Hill | 320 | 321 | 522 | 7.01 | 8.04 | 9.84 |
| Green Hill to Death Egg | 320 | 321 | 350 | 6.71 | 7.63 | 7.63 |
| Emerald Hill to Angel Island | 426 | 369 | 377 | 10.68 | 7.29 | 7.85 |
| Green Hill to Emerald Hill | 426 | 321 | 535 | 8.77 | 7.93 | 10.90 |
| Green Hill to Death Egg | 426 | 333 | 363 | 10.82 | 6.77 | 6.77 |

Boss Rush missed 0 of 4,546 ticks and native play missed 0 of 4,573.
The longest interval between completed pictures was 27.08 ms. No
whole refresh period was lost. There were no adjacent repeats in the
858 consecutive RGB frames. All 20 samples of Green Hill's waterfall
band matched independent native draws at the corresponding camera
coordinates. The 18 runs with 0, 4 and 15 seconds of worker delay agreed
on timer history, splits and destination state for each route and width.
The 426-pixel rerun passed all 28 cartridge and handoff cases. The guide
retains the matching 24 wide frames and updates the 12 shielded frames.

## Angel Island to Launch Base and Flying Battery

The third change builds on `9d9a55de60`, merged in `82d658c90e`.
It adds 16 fights per character. The Flying Battery pair and its
laser sequence are included here to exercise the second type of linked
transfer. Mushroom Hill will precede Flying Battery in the complete
route. Selection still belongs to the integration change.

### Approach matrix

These are world-space player centres in hexadecimal. The second column
covers Sonic and Tails. A shared row uses the same marker for all
three characters. Each [catalogue entry](../../../bossrush/boss-rush/src/main/java/openggf/bossrush/BossRushSonic3k.java)
also records the departure column and the event or object routine
that owns the fight. Paired fights have two splits and one retry point.

| Encounter | Sonic and Tails | Knuckles | What the check exercises |
| --- | --- | --- | --- |
| Angel Island 1 | 0F60 / 02FB | 0F50 / 047A | Fire map under act 1 events |
| Angel Island 2 | 4830 / 01F9 | 40A0 / 067A | Late terrain and palette after the ship |
| Hydrocity 1 | 3550 / 03EC | Shared | Drop from the ledge |
| Hydrocity 2 | 3F10 / 07EC | 44F0 / 036C | Waterline and submarine palette |
| Marble Garden 1 | 2C80 / 0EBC | Shared | Pillar approach |
| Marble Garden 2 | 3C00 / 073C | 3C00 / 007C | Airborne fight or the other drilling machine |
| Carnival Night 1 | 3160 / 022C | Shared | Spin top breaks the floor; enters on the visible corridor ahead of the Plane B tunnel |
| Carnival Night 2 | 4780 / 02EC | Shared | Late height limits, no teleporter |
| IceCap 1 | 0630 / 0370 | 0690 / 096E | First fight on act 2 terrain |
| IceCap 2 | 43B0 / 06B0 | Shared | 128 pixels of flat ice before the room |
| Launch Base 1 | 3D80 / 01EC | 3C80 / 096C | One machine or both machines in the lower room |
| Launch Base 2 | 38D0 / 05EC | 4330 / 03CC | First machine on each route |
| Beam Rocket or Big Arm | Shuttle to Beam Rocket | Big Arm in the same room | Two possible continuations after the first fight |
| Flying Battery 1 | 2D40 / 05EC | Shared | Cage contact, release from the plunger |
| Laser | 2910 / 066C | Shared | Native laser cycles through the last shot |
| Flying Battery 2 | Climb after Laser | Shared | Moving plane, swing and return to the deck |

### What changed after playing the route

* The Angel Island ship changes both the 16×16 table and its patterns.
  Entering beyond it with the initial table left the wrong terrain and
  could overflow the module FIFO. Build the already-crossed load on the
  worker using AIZ2_SonicResize4 (sonic3k.asm:39145-39164) and
  AIZ2_KnuxResize4 (sonic3k.asm:39256-39272). The event code still
  owns the waterfall boss. At Launch Base the opening launch waited
  on a title card that the run omits. The hosted policy now suppresses
  those opening actions on positioned entries.
* The first placement pass can already have spawned an IceCap column's
  children by the time a later resync deletes the parent. Admit only
  reachable spawns before the first pass. Position the approach camera
  before placement so the first miniboss stays eligible.
* Borrowing a level block number for the runway fails when the dictionary
  is full. Use one detached period instead. The layout reader, foreground
  stream, retained floor and both collision paths read it. An exact-edge
  redraw respects the last partial block. With the short lead-in, the
  previous sky and support clear IceCap 2 and both of Knuckles' Launch
  Base arenas before contact. Moving the Carnival Night 2 marker back
  to the earlier bank achieves the same thing there.
* The Spring Yard platform top is lower than the one-way terrain at
  2D60 / 0560. Releasing every mount straight into the air put the
  runner under that surface and killed them. The paired classic and
  bounds fixtures passed 53/53 at `9d9a55de60`. Give the strip the
  decoded top at 0561 and raise feet that would be embedded. The
  same rule covers broken Carnival Night floors. From above a strip,
  release the Flying Battery plunger and let the player fall normally.
  Isolated frame descriptors can have no runway and keep native bounds.
* CNZ1_BossLevelScroll2 (sonic3k.asm:107772-107780) follows a finite
  room and scrolls into empty layout on a long wait. Use the normal
  repeating night sky after the fight. Retire the water wave sprites
  and Flying Battery's temporary plane reversal with the arena. The
  outgoing actor and floor use the published palette at each waterline
  and the floor follows the live line scroll. Shared shields retain
  their animation cursor and front or back priority.

### Checks and limits

`TestBossRushIsland.uninterrupted` runs each solo character in one
hosted world chain and checks the clock, the final total and every
split. `retryWithRestStopShield` uses the controller to select Bubble,
then kills the player in the second Angel Island fight on both routes,
IceCap 1 as Tails and each of the three linked continuations. It
requires the correct retry marker, restored supplies and retained
failed time. `TestHostedElementalShield` exercises Fire, Lightning and
Bubble with a late pickup and compares the animation before and after
publication.

The fixture steers into each room. It protects the player from ordinary
damage, waits for a vulnerable machine and submits a shortened final
contact to the live object. The cage uses its own plunger and spike
contacts. Laser runs through the native cycles. Travel through the
shuttle and moving ship uses player inputs. The rest stop holds those
scripts for 360 host steps before the walk in the check. A route abort, lost split,
unexpected load, fade, duplicated picture at publication or join
remaining at contact fails the check. The floor probe compares the
retained pixels to the actual gameplay frame outside the player.
This does not certify complete fights, damage strategies, whole
levels or frame-by-frame native parity.

Run the following with the three verified cartridges. Set
`-Dopenggf.test.trackWidth=320` for the other viewport. The
[approach captures](../../modding/guides/gameplay-runs.md#short-approaches-and-linked-fights)
show both types of transfer. A second probe can print the terrain
under a resolved boss. Use `-Dopenggf.probe.exit=BEAM` with
`TestBossRushIsland` to inspect the changed Launch Base map. The
ground used after the shuttle is absent on a fresh load.

```bash
python3 tools/testing/maven_queue.py -Dmse=off -Dopenggf.headless.gl=surfaceless-egl \
  -Dopenggf.test.trackWidth=426 -Dopenggf.test.trackFrames=true \
  -Dtest=TestBossRushIsland,TestHostedElementalShield,TestBossRushCartridges,TestHostedCartridgeHandoff,TestHostedRunwayLifetime test
```

### Positioned entry and runway review

The original policy check on `190632b885` also skipped ordinary act
starts in Time Attack. `TestHostedActEntry` launches the real scene
host with the Time Attack policy. The snowboard lock in IceCap and the
forced fall in Marble Garden passed on `9d9a55de60` and failed on
`190632b885`. An explicit encounter marker now distinguishes a
positioned start, a prepared approach or its retry from those ordinary
starts. The two entry paths share the same intro setting.

The same comparison found Oil Ocean's slide still driving the player
after a runway covered the slide block. A repeated strip has no ROM
block number. The layout lookup reports no ID for it and the flat
extension behind a join. The oil, water and ice handlers all use that
lookup. Floor probes and block reads use the collision row mask before
sampling the strip. `TestRunwayForegroundStrip` checks both sides of
the row window and a moving camera that has already passed the first
repeat when the strip opens. That camera and its runner rebase together
at opening.

A confirmed defeat now ends an explicit hosted lock without disturbing
the native boss ID. The route check includes Hydrocity 2, Carnival
Night 1, Big Arm and the swinging machine. The submerged floor keeps
zero for an absent palette row so a normal colour can show through.
`TestScopedUnderwaterPaletteFade` also checks real opaque black.

## Mushroom Hill to The Doomsday

The fourth change starts at `41b5ccbe8d`, merged in `82eba891cb`.
The [catalogue](../../../bossrush/boss-rush/src/main/java/openggf/bossrush/BossRushSonic3k.java)
puts Mushroom Hill before Flying Battery. It now has 31 splits as
Sonic, 30 as Tails and 23 as Knuckles. The menu still starts the
Sonic 2 route until the next change.

### Later approaches

Coordinates below are hexadecimal player centres. An arrow within a
row marks a continuation with a shared retry. A comma separates
different arrivals.

| Fight | Sonic and Tails | Knuckles | What changes at the approach |
| --- | --- | --- | --- |
| Mushroom Hill 1, 2 | 4210/7AC, 3AE0/2EC | same | The second fight ends in a moving section. Release the tree columns with the chase. |
| Sandopolis 1, 2 | 4260/9EC, 5010/72C | same | The first approach begins past the priority switch. Use its front layer through the golem fight. |
| Lava Reef 1 | 2AD0/7B4 | same | The paths divide after the hand. |
| Lava Reef 2, Hidden Palace | 980/36C, F30/42C | — | The boss map starts on the descent. Run and jump the rocks before the duel in the next room. |
| Sky Sanctuary | 170/86C (112 px lead-in), 1670/42C, 19C0/66C | C0/4AC → Super Mecha Sonic | Three camera heights on the main path. Sky Sanctuary 1 starts its join at $100 so the post clears 426 px before the $160 lock. Knuckles sees the crane and stays in the same room for both fights. |
| Death Egg 1, 2 | 34D0/2EC, 3480/32C | — | Exit from either deck when gravity returns. |
| Giant Eggman Robo → chase | 30/CD | — | The native walk crosses a floor made of objects. Tails finishes at the escape ship. |
| The Doomsday | 5140/EC, Sonic only | — | Run off the track into the flight lane. Steer into the pursuit after the missile phase. |

The transfer into the final fight or linked pair applies **Carry
into Final Boss** to rings and shields before offering supplies.
A pair has one entry loadout and retry point. All keeps existing records. Each
other rule has its own key. Spelling out the shield suffix took
65 characters for a total with 50 rings, 99 lives, restart and
restock. The real scene store rejected it at 64. A short carry code
fits all four choices without changing the default name.
An excluded item cannot be bought back
at the stop. The flight then raises rings to 50 if needed. This is
the mode rule. The normal transition still adds 50 in loc_8160A
(sonic3k.asm:173380-173389).

### Findings from the later routes

- A prepared entry has to declare its purpose before the act builds
  its initial object list. A title request on an already positioned
  arrival displaced fight art. The reloaded boss map in loc_63C14
  (sonic3k.asm:131250-131258) and the separate Hidden Palace encounter
  in loc_63D1A (sonic3k.asm:131334-131339) keep their own events.
- Long waits exposed air loss in Hydrocity, foreground columns over
  the runner in Mushroom Hill and Sandopolis, a solid wall in the
  Lava Reef pool and the end of the sky in Sky Sanctuary. Pause air
  before the bubble code can consume randomness. Scroll the distant
  scenery through the wait. In Sandopolis the marker at 41F6/990
  in `Levels/SOZ/Object Pos/1.bin` uses subtype 22. Apply the player
  priority from word_1CD34 (sonic3k.asm:39779-39780) and loc_1CE54
  (sonic3k.asm:39880-39885) on entry.
- In the crane room, a long approach erased the sky read by loc_58D6E
  (sonic3k.asm:118081-118100). Retain the native layout from C0.
  The second phase follows loc_7BBE0 (sonic3k.asm:165015-165033).
- The upper and lower exits after loc_7FBD6 (sonic3k.asm:170802-170814)
  meet the runner at 270 and 340 respectively. A clamp to the start
  of the next map skipped the walk in loc_7FE74
  (sonic3k.asm:171113-171124). Allow signed movement on the approach
  and retain the supporting floor until the walk reaches the arena.
  The escape starts at loc_8011E (sonic3k.asm:171379-171391). A late
  defeat can put the camera past the last column. Wrap the camera
  and player together before opening the track.
- The flight camera advances far beyond the layout. Clipping the
  robot's separate plane to that camera removed its body at 426.
  With the old bounds mask, the edge of the ocean read blue 24
  instead of 255 and only 538 pixels matched the body window from
  loc_596BC (sonic3k.asm:119013-119022). The flight controller now
  owns the wide margins. Check the ocean and compare the body with
  the decoded plane, allowing moving sprites to cover some tiles.

### Reproducing the later route checks

Run the following at 320 and again with `-Dopenggf.test.trackWidth=426`.
The queue supplies surfaceless EGL and the verified cartridge paths.

```bash
python3 tools/testing/maven_queue.py -Dmse=off -Pguards -Dsurefire.forkCount=1 \
  -Dopenggf.test.trackFrames=true \
  -Dtest=TestBossRushIsland,TestBossRushCartridges,TestHostedElementalShield test
```

`TestBossRushIsland` uses the bundled route and the live game loop.
It checks three continuous runs, ten retries, the lower deck and
four cases of carry into flight. It holds the worker for 1,200
steps on each Hydrocity 2 route and on departures from Mushroom
Hill 2, Sandopolis 1, Lava Reef 2 and Sky Sanctuary. Checks at
200, 600 and 1,200 cover the runner and the sky. Both underwater
paths also check air every step. The route helper protects the
runner on the ground and shortens combat with scripted contacts.
The pursuit uses steering and the hit offsets at word_82E92
(sonic3k.asm:175674-175675). The checks establish entry, resolution,
inventory and transfers. A complete unassisted speedrun remains
outside their coverage.

The separate Knuckles Super Emerald replay lost production ownership
in segment 2 at input 12780 with the second Angel Island map loaded.
Running `TestS3kKnucklesSuperEmeraldRunChain` alone at `41b5ccbe8d`
reported the same segment, input and level identity. This inherited
replay discrepancy remains open.

### Review of the later routes

On `e77a7ebd8a`, nine of thirteen targeted cases failed. The final
carry choice came one fight late for three Silver Sonic cases and
both the Knuckles and Tails finales. Resolve the start of the last
linked group once. Filter its loadout before preparing the transfer
and keep restricted items off every stop in the group. Death in the
corridor pair now restores the choice made before Silver Sonic.

Admission normally requires a running stride. The controlled flight
entry itself also needs to work if that speed is gone. Three cases
supply a stop, an airborne stop and a reversal after publication.
The controller advances at the runner's top speed and then follows
its launch arc. Only a positioned flight owns wide margins.
The giant walk still holds the collapse script, but the display
window, queued art and shake have to advance. An approach update
left the old window at 6C0 after it had moved to 6D0.

The suspected clamp during a late opening did not reproduce.
`Camera.setXAfterRenderCopy` and `setXCopy` write the coordinates
directly. In `TestRunwayForegroundStrip`, a lock at 650 and a copy
at 640 rebase to 3D0 and 3C0 with the player at 480 after five
repeats. Checking the rider only after rebasing also covers a chase
that ends past the map. In both viewport checks the camera reached
B0B before the runway opened and returned inside the finite strip
with the runner still visible. The order stays unchanged.

### 240-line approaches

14 December 2026. The usual 426-wide preset draws 400×224 before
scaling. Testing 426×240 directly on `f77ffc8510` exposed two failures
that the preset did not reach.

- Obj_MGZ2_BossTransition (sonic3k.asm:30240-30258) puts the rescue
  origin 256 pixels below the camera. The rescue at loc_16384
  (sonic3k.asm:30287-30302) waits for Sonic's on-screen flag to clear.
  Render_Sprites (sonic3k.asm:36396-36404) tests 224 lines plus the
  sprite margin. Using the 240-line output here kept the flag set at
  256. Keep the native height for the flag, including vertical wrap.
  BuildSprites (_inc/BuildSprites.asm:47-75) and the approximate check
  BuildSprites_ApproxYCheck (s2.asm:30597-30611) also use 224 lines.
  In the first revision, Tails still retained the flag at +256 in a
  240-line frame in the second game. Keep the same vertical limit for
  ordinary objects that retain this flag for the next solid test.
  On X, EDGE expands the playable space. NATIVE keeps the original
  320-pixel window with scenery on either side. Preserve both choices.
- A Sky Sanctuary camera lock could leave the join 11 pixels off
  the left edge. The foot of the sign still painted 13 pixels over
  the left margin. Check the same mask that the terrain pass drew.
  Hiding the entire sign when the terrain was behind the margin
  lost the host callback and left a partial sign above the edge.
  Publish the join throughout the approach. Clip the host rectangles
  against only the opaque columns of the mask drawn in this frame.
  A suppressed mask or an edge still fading in keeps those columns.

`TestCamera.tallViewportKeepsTheNativeRescueBoundary` covers both
vertical wrap settings. `TestBossRushIsland.tallMarbleGardenRescueAndSkySanctuaryEntry`
runs both Sky Sanctuary entries and compares the whole left margin
before and after drawing the HUD. For the complete routes, run
`TestBossRushIsland#uninterrupted+allCartridgesFromSetup+lastTwoCartridgesFromSetup`
with `-Dopenggf.test.trackWidth=426 -Dopenggf.test.trackHeight=240`.
Read the background at the configured height so the gameplay and
background captures start on the same line.

The first tall run then found black pixels at X 421–425 on line
103 in the Lava Reef wait. They were present in the loaded background.
Matching the layout checks the row transform. It cannot detect the
wrong palette on the Death Egg, which needs a pre-fight comparison.
At tick 200 the displayed scroll from sub_59D82
(sonic3k.asm:119649-119659) puts the first column at 267 and the
source row at 198. The shader uses a logical height of 224 for both
scroll and plane lookup. Output row 103 maps to row 96. With the
102-pixel Y scroll, all 426 pixels match at 198. The unscaled row
205 matches only 180 of them on the original capture. The test now
checks every column against the ROM tiles at 200, 600 and 1,200 ticks.
Use the scroll selected for display. In the 400×224 preset the
simulation was already a column ahead at those samples.

One line at 103 missed a second problem. Comparing the upper band
against the original mountain view exposed a different colour at
(57, 7). At a pixel centre exactly on a row boundary, rounding the GPU
reciprocal down made both shaders select the preceding row. At 240
lines the first such centres are 7, 22, 37 and 52. The foreground
coordinate texture in TestShaderPixelCentreSampling reproduced it
independently, reading 16 instead of 32 at framebuffer pixel (0, 7).
Take the integer quotient of the scaled centre and the viewport
height in both passes. The shader test exercises the full 240-line
height with a viewport offset on the same offscreen context as the
cartridge checks.

## Selecting games and finishing a combined run

The fifth change connects the catalogues from `c3b73b7f26` to
**Extras > Boss Rush**. A single setup, host, life count and record
set cover the run. The order on the Games row is independent of
the order in which the ROMs were added. The first choice contains
every configured cartridge. Selecting a smaller set offers only
runners who can finish that whole route.

| Games in play order | Sonic | Tails | Knuckles |
| --- | ---: | ---: | ---: |
| Sonic 1 | 7 | — | — |
| Sonic 2 | 11 | 11 | — |
| Sonic 3 & Knuckles | 31 | 30 | 23 |
| Sonic 1 and 2 | 18 | — | — |
| Sonic 1 and 3 & Knuckles | 38 | — | — |
| Sonic 2 and 3 & Knuckles | 42 | 41 | — |
| All three | 49 | — | — |

The first attempt to package the mod rejected the game lists as
static state inside an enum. Only the label and save code live
on each choice now. The lookup constructs the list when the player
changes the setup. The eleven-fight Sonic 2 code remains `s2`.
All other combinations get their own code, including for the same
split inside a longer run.

### Hill Top on a wide display

On the first wide run Tails passed the lip of the middle island
at `$3000` and landed at `$300C/$0540`. The old test released Right
at the camera lock. LevEvents_HTZ2_Routine7 (s2.asm:21254-21267)
reads the camera position, which reaches its threshold later in
a wide view. The driver now brakes over the island and observes
the native flag and camera lock independently.

A second problem affected play. A protected runner could reach
the exit at `$3090` *under* the grass at `$0504`. Checking X alone
made the runway replace the lava with a floor above the player.
The bank now requires the runner to be above its surface too.
`hillTopKeepsTheRealBankWhileTheRunnerIsBelowIt` starts in Casino
Night, misses the jump after Hill Top's boss, checks for a native
death, retries from rest and reaches Mystic Cave with the earlier
split intact. The test failed before the new height check.

### Observing the setup and the finish

`TestBossRushIsland` forwards the scene's normal gameplay port to
the engine and observes its level starts and run steps. The public
menu selects the route, the host plays the approaches and the
results scene saves the records. The checks reuse the contact
helpers from both cartridge suites.

* `allCartridgesFromSetup` runs Green Hill through The Doomsday
  as Sonic. `lastTwoCartridgesFromSetup` chooses Tails and finishes
  at the Death Egg chase. Both checks require one launch, one run
  handle and a positive split for every fight. The sum must match
  the recorded finish. The results wrap from page one to the last.
* `skipSecondCartridgeAndDieInAngelIsland` crosses from Final Zone
  directly to the burning island. Retry keeps all seven splits and
  reloads Angel Island. Restart takes the same life loss but clears
  the splits and returns to Green Hill. Both keep time spent on the
  failed attempt.
* `setupChangesGamesAndStartsTheChosenCharacter` selects the third
  game from a full installation and plays the first Knuckles fight.
  With no cartridges the scene cannot start a host.
* `TestBossRushRecords` checks each subset, compatible runners,
  default ordering, links between fights, split pagination and
  isolated records through the real file store. Packaging uses
  `TestBossRushModPackage`.

The wide display preset draws a 400-pixel logical scene into the
426-pixel output. The first test capture passed the physical width
as the projection and left 26 transparent columns on the right.
Use the same scene drawing entry as the engine and check the
rightmost header pixel on every setup and results capture.

```bash
python3 tools/testing/maven_queue.py -Dmse=off -Pguards -Dsurefire.forkCount=1 \
  -Dopenggf.test.trackFrames=true -Dopenggf.test.trackWidth=426 \
  -Dtest=TestBossRushRecords,TestBossRushModPackage,TestBossRushCartridges,TestBossRushIsland test
```

Run again at 320. The [setup and combined crossings](../../modding/guides/gameplay-runs.md#combining-cartridges)
use representative frames from the same executions. The scripted
contacts limit what a recorded total proves. Compare runs at the
same viewport with identical input when assessing loading delays.


## Native runway banks

The first candidate on `c1a330557f` picked a column where all floor
samples had the same height. That selected the row under Marble
Garden's grass and Lava Reef's rocks. Green Hill had a repeating strip
of bare lawn. In Emerald Hill the collision flags on the palms also
fooled a test for overhead barriers. The game checks the *shape index*
after checking those flags. Shape zero has no collision
(`loc_1E7F0` (s2.asm:43431-43435)).

Use the bank at the signpost or capsule where possible. Read the
original layout, blocks and 16-pixel descriptors, including priority,
flips and both collision paths. Keep connected cover to the first
empty row or solid storey. Use the floor on the moving deck alone in
the chase. Copying its whole plane repeated pieces of the planet
across the sky. An empty row also separates the foreground hedge at
Mushroom Hill from an unrelated canopy higher up the map.

| Exit | Bank X | Surface row | What to check |
| --- | --- | --- | --- |
| Green Hill | `$2B00` | `$03C0` | Palms, flowers and the dip, with the native 256-pixel period |
| Emerald Hill | `$2B00` | `$0440` | The repeated `$EE` block under the signpost and capsule, including the palms |
| Casino Night | `$2900` | `$0700` | The bottom of the bowl on the arena floor |
| Hill Top | `$3080` | `$0500` | Flowers on the first grass ledge past the lava |
| Marble Garden 1 | `$2E80` | `$0ED0` | The shallow grass profile above the stone |
| Launch Base 2, Knuckles | `$4380` | `$03E0` | The flat upper deck at the Big Arm exit, block `$50` |
| IceCap 2 | `$4500` | `$06C0` | Four pixels of relief across the ice |
| Lava Reef 1 | `$2B80` | `$07C0` | The intact boulder surface |

For Knuckles, `word_72FEA` and `Obj_LBZFinalBossKnux`
(sonic3k.asm:152567-152576) place the fight on the upper deck.
`loc_73070` (sonic3k.asm:152619-152624) sets up the approach.
The layout at $4380 has six clear rows above $F12B–$F12E.
The same-height cells in $CC at $3780 have overhead masonry and
lie outside the exit corridor.

The existing approach owns the hidden landing extension. A short
room now continues the entrance block or the adjacent full bank on
the visible side of the join. Match the walkable surface at both ends
and require continuous contact inside. The mod's camera thresholds,
native event coordinates and foreground upload allowance stay the same.

Clearing stride history at each grade stranded the runner at Emerald
Hill and Marble Garden. A later lap could also change both position
fractions and the first camera bias. Observe the running and shield
cycles across a gentle grade. Where the bank offers a straight, keep
both feet on it through admission and the last input. For an
uninterrupted run use the first recurring stride's fractions and
camera bias at the runner's ordinary speed limit. The last outgoing
input can still jump or roll. Retain only the decoded floor shapes and
flip flags with the outgoing image. Use the two feet at X plus and
minus the radius, as in `Sonic_CheckFloor` (s2.asm:44036-44078),
to position the old pose until the support covers it.

`RunwayGroundCheck` walks the real player's floor sensor across the
repeat and short approaches in `TestBossRushIsland` and the classic
harness. It compares the exposed descriptors with the original bank.
`TestRunwayTiming` also compares the visible top of the runway against
the untouched layout independently of the retained strip. This catches
missing palms even when two delayed runs produce identical join frames.

Check height at the **opening** as well as the repeat. Casino Night's
capsule stands at X `$2BB8` on a platform a whole block above the boss
floor. Repeating its bank lifted the runner from Y `$06EC` to `$066C`
in one tick. Use the middle of the bowl at `$2900/$0700`. Its surface
meets the released runner where they stand. LevEvents_CNZ2_Routine4
(s2.asm:21593-21602) raises the target camera limit farther to the right.

Hill Top's pine bank at `$3200/$04E0` lies up a second rise.
LevEvents_HTZ2_Routine9 (s2.asm:21293-21309) starts easing the
vertical bounds once the camera reaches `$30E0`. Waiting for the
crest and then matching the slope, stride and shield cursor took
671 runway steps in the eight-fight check. Relaxing the animation
hold still took 311. The whole `$98` block on the first grass ledge
meets the jump at the right height, before that camera change.
It took 173 steps from release to the next approach, matching
`c1a330557f`. Keep the flowers and their four priority rows.
`TestBossRushEncounters` checks their descriptors against the
untouched grass block and still excludes a lava overlay above it.

`TestRunwayBackgroundContinuity` compares the complete rear pass
before foreground cover. These are the same 40 native scanlines over
900 ticks and 19 wraps at each width. The final picture includes the
repeated palms on those lines. Check them separately against the
original bank every 30 ticks. Neither an identical hole in two captures
nor a palm drawn over a gap can conceal a missing background column.

The complete foreground also made the first retained draw expensive.
In the first six cold JVMs four runway ticks exceeded the budget.
They were all on the first retained draw. The worst was 22.27 ms,
including 19.75 ms in the render path. Two display periods were lost.
The open, the publish and the approaches were within budget. The
native escape and retry control missed no ticks out of 4,573.

Build four rows of patterns per draw into the private strip, keeping
the visible plane live. The last pass checks all the original pattern
words, palettes, deformation and camera position again before the
strip is eligible for upload. `TestRunwayForegroundStrip` changes the
tile after its row has been staged and before the first upload. Copy
packed ARGB rows into one reusable native buffer and keep the texture
storage through subsequent colour and position changes. This covers
the full 256-pixel bank without converting each channel individually.

Verification used the same six two-core, empty shader cache runs
described above. Each one injected a four-second delay on the worker.

| Crossing | Width | Runway ticks | Peak runway | Publish | Approach ticks | Peak approach |
| --- | ---: | ---: | ---: | ---: | ---: | ---: |
| Emerald Hill to Angel Island | 320 | 380 | 8.67 ms | 7.95 ms | 365 | 8.65 ms |
| Green Hill to Emerald Hill | 320 | 331 | 8.53 ms | 7.25 ms | 521 | 7.25 ms |
| Green Hill to Silver Sonic | 320 | 331 | 8.44 ms | 5.82 ms | 350 | 5.82 ms |
| Emerald Hill to Angel Island | 426 | 442 | 8.03 ms | 7.20 ms | 377 | 7.20 ms |
| Green Hill to Emerald Hill | 426 | 331 | 6.19 ms | 8.20 ms | 535 | 9.14 ms |
| Green Hill to Silver Sonic | 426 | 331 | 8.54 ms | 7.98 ms | 363 | 7.98 ms |

There were no missed ticks in 4,657 on the runway and approach,
and none in 4,573 on the same native escapes, retries and intros.
The longest interval between presents was 24.24 ms. No whole period
was lost. All 852 adjacent pairs in the six 143-frame captures differ.
The frame thread allocated 164,600 to 172,504 bytes on opening and
1,419,600 to 1,499,544 bytes over 30 steps. Native escape used
261,272 to 265,048 bytes and 2,026,072 to 2,196,768 respectively.
Stitching took 58,280 to 59,928 bytes, compared with 3,764,016 to
4,353,600 for an ordinary act load.

Load-dependent movement has no effect on the timed parts. Each
entry below represents three runs at 320 and three at 426. Within
each viewport the saved states and rendered join agree at all three
worker delays. The trigger column counts from the publish frame.

| Crossing | Runway ticks at 0 / 4 / 15 s | Trigger at 320 / 426 | Timed frames | Splits |
| --- | --- | --- | ---: | --- |
| Emerald Hill to Angel Island | 239 / 369 / 1009 | 58 / 70 | 757 | 449 + 308 |
| Green Hill to Emerald Hill | 165 / 333 / 981 | 73 / 87 | 599 | 150 + 449 |
| Green Hill to Silver Sonic | 166 / 334 / 982 | 91 / 104 | 410 | 150 + 260 |

The seven motion cases above also passed for each crossing and
width, 42 in all. Run the same cold, motion and fairness procedures
with the new banks. For the gallery and the floor and cover checks,
use this selection at each width on the tree based on `c1a330557f`
(the same tree as the merge at `acac926a9b`).

```bash
python3 tools/testing/maven_queue.py -Dmse=off -Pguards -Dsurefire.forkCount=1 \
  -Dopenggf.test.trackFrames=true -Dopenggf.test.trackWidth=426 \
  -Dtest=TestBossRushIsland,TestBossRushCartridges,TestHostedCartridgeHandoff,TestHostedRunwayLifetime,TestHostedElementalShield,TestRunwayForegroundStrip,TestBossRushRecords,TestBossRushModPackage,TestRunwayTiming test
```

At 320 the broader selection also includes `TestBossRushEncounters`,
`TestRunwayBackgroundContinuity` and the guards. All 2,833 passed.
The 426 selection above passed all 92 checks. Neither run skipped a test.

The two-fork run at `cf41ecbe10` found the legacy dissolve check
drawing a translucent runner at pixel 30,452. The same two tests on
`c1a330557f` left the same colour mismatch on frame zero. The first
method left a 0.4 ghost effect on the shared renderer. Restore the
priority, mask and previous ghost settings in its cleanup. The original
pixel assertions then passed both alone with their predecessor and in
the same 529-test sequence from that fork.

```bash
python3 tools/testing/maven_queue.py -Dmse=off -Dsurefire.forkCount=1 \
  -Dtest=TestPlayableMutatorPresentation#liveSuppressionRunsProducerAndRestoresGraphicsStateAcrossFramesAndFaults,TestEncounterDissolveSpritePixels test
```

### Slope, camera and rewind checks after the bank review

On `3c5914f129`, observing an eligible stride also reset the runner's
fractions. On the Marble Garden 1 bank the first difference from
leaving the controls alone occurred at tick 160. The unobserved
X and Y fractions were 37,120 and 47,616. Observing the same run
gave 48,384 and 59,136. `TestRunwayGrade` now compares both runs
for 480 steps, including speed, angle and both feet crossing the dips.
The waiting runner keeps normal physics. Save the recurring pose and
fractions, then apply them once to an uninterrupted run on the
destination's flat landing. Check both feet and one more stride
against the decoded landing first. The host may reserve before the
last controller step. When the
pose check ran at reservation, jumping on that step changed a
vertical speed of -1664 to zero. Read the outgoing pose and both
fractions at publication after the input has run.

A moving platform has no floor profile in the foreground. Capture
the opening profile and the last contact height together. The Death
Egg chase lost its $E0 contact height after a restore. Rebuilding the
profile from the player would also depend on which owner restored
first. The Hydrocity check opens a ledge at $3680 on the secondary
path, then restores the floor before the player. The same piece has
no top on the primary path.

The picture now stays anchored to the selected row. Camera movement
during the four-row build only changes the exposed band. A new bank
restarts the hidden build. The cold check moves the camera through
8 pixels at Emerald Hill and 14 at Green Hill while building, then
8 and 12 more respectively during retained draws. At Green Hill
the camera can already have returned to its lower limit on the
first retained draw. Ease away from that limit and assert motion
in both phases. Also require the feet to cross a dip.

Two preliminary runs without that second camera movement showed
outliers of 28.47 and 65.87 ms in the destination sprite stage. A
diagnostic split measured 2.97 ms for sprite resolution, 0.01 ms
for the fence and 0.04 ms for the flush on the same crossing. The
outliers remain unexplained. Keep the complete stage in the timing
gate. Its worst time in the three complete sets was 5.86 ms.

Before moving the last input check, we ran the six cold cases above
three times with native controls. Each used two cores, a new shader
cache, a fresh JVM, hardware EGL and a four-second worker delay.
Peak seeding and retained ticks took 7.83 and 15.94 ms. The slowest
publish took 12.19 ms. All runway ticks fit in a refresh period.
In the first set two approach ticks took 23.65 and 29.82 ms (5.29 and
3.48 ms of frame thread CPU). One native escape took 62.94 ms with
2.79 ms of CPU. The two later sets passed all six strict checks.
The combined lost periods were 2 in 14,721 gameplay steps (0.0136%)
against 3 in 13,719 native steps (0.0219%). Opening allocation ranged
from 164,552 to 171,968 bytes. None of the 2,574 captured frames
repeated its predecessor within a crossing.

With the last input preserved, all 42 movement cases passed. Both
widths and all three routes agreed at 0, 4 and 15 seconds of worker
delay (18 runs). The total and two splits were 757 (449 + 308) into
Angel Island, 599 (150 + 449) into Emerald Hill and 410 (150 + 260)
into Silver Sonic. The native fractions, trigger state and join
pixels agreed even when the wait reached 1,109 steps.

The last three cold sets lost 4 periods in 14,757 steps (0.0271%)
against 12 in 13,719 native steps (0.0875%). Fourteen of the 18
cases passed the stricter individual check. Opening allocation was
164,624 to 172,336 bytes, and the first 30 steps allocated 1,418,136
to 1,498,728 bytes in total. Peak frame times during seeding and the
first retained draws were 22.91 and 15.46 ms. The former included
17.57 ms collecting the outgoing actor, with 5.27 ms of thread CPU
for the whole step. Audio binding took 17.42 ms on a separate
20.03 ms tick (4.17 ms CPU). One 426-wide Silver Sonic publication
took 25.58 ms, including 18.59 ms waiting for the EGL picture and
7.08 ms of frame thread CPU.

The worst tick was 29.70 ms, of which 27.36 ms was the private
Angel Island sprite pass and 28.07 ms was thread CPU for the tick.
The same transfer, number 104, took 23.51 ms on the develop source
tree `a379c59a06` in a separate JFR run at 320 pixels (26.50 ms
for the tick, 25.01 ms CPU). That tree is identical at `acac926a9b`
and `c1a330557f`. This pass dates to `7f2859c383`. Ten of the twelve
JFR samples inside `prepareSpriteTable` spanned 19.16 ms in
`PixelUnpackStream.stage` calling `glBufferData`. Sonic's initial
DPLC upload requests a fresh private unpack buffer before the usual
buffer exchange. A second run with method timings on that same
tree measured 21.765 ms in the GL allocation, 21.581 ms of CPU and
no Java allocation in the call itself. The complete table used
23.821 ms of CPU and 98,168 bytes on the Java heap. Reuse the active
upload stream for that stage in the following layer. The instrumented controls are excluded from
the rates above. All 2,574 captures in the three final sets were
distinct from their immediate neighbours.

The reverse trip in `TestHostedRunwayLifetime` also uses an earlier
runway format with no row. The original staged copy at `3c5914f129`
could finish with a full repaint. Restarting on each new contact
height could leave the return to Emerald Hill waiting forever on
Angel Island's incline. Anchor these pictures to the first retained
contact. The cartridge routes all supply explicit rows.

## Playable supply stops

The host owns stock, splits and carry. Run or roll straight through
on the floor. Jump onto either platform for supplies. A single
roadside arrow shows the next fight, the last split and any shared
stock left. The full list of splits lives on the results screen.

* Use the outgoing cartridge's monitor animations, mappings and
  palette. Restock gives up to three rings once per stop. Shared
  stock offers another box when the attack ends until all ten rings
  are gone. The last box can hold a single ring. Taking a shield
  removes all the other shields. A carried shield and the final carry
  rule suppress ineligible boxes before entry.
* On a live runway put the stop ahead of the camera. The monitor and
  its touch point use the same unwrapped X through a camera rebase.
  Keep the runner on the same level with the same controls. Arm the
  next approach only past the right edge. Preparation can run while
  the player chooses.
* A scripted transfer can take control immediately after the last
  hit. Hold that precise step. Let an isolated native runner cross a
  short section of the same act over the held scenery. The linked
  actor and event remain in place. Return control to them when the
  runner exits. The act's retry point and the shared stock rules
  survive the intermission.
* Exercise each grant through movement, verify the 320 and 426 views,
  and compare another set of 0, 4 and 15 second loads at the next
  native trigger. Keep the split and results checks on the complete
  49 and 41 fight routes.

### Lava Reef 2 departure on 14 December

The Death Egg on the approach belongs to the boss map. The ordinary
Act 2 sprite at loc_57130 (sonic3k.asm:115864-115884) has its own
art. loc_63C14 (sonic3k.asm:131250-131258) changes maps before the
fight. In the boss map, sub_59D82 (sonic3k.asm:119649-119659) scrolls
the mountains and loc_59D24 (sonic3k.asm:119608-119638) shows the
lava pool. Only the hosted departure brings the mountains back here.

The black rectangles in the step 200 readback on `f77ffc8510` were
already in the background. The loaded layout and the picture agreed
even where the colours were wrong. Obj_LRZEndBoss
(sonic3k.asm:161646-161659) replaces the displayed second palette row
through PalLoad_Line1 (sonic3k.asm:180128-180136). Entry 14 changes
from dark grey to black. The checkpoint's loc_59A9A
(sonic3k.asm:119360-119368) or the flash at loc_7944C
(sonic3k.asm:161374-161380) leaves Pal_LRZBossFire in the target row.
Restore all 16 colours once at departure. If the target registry is
absent, use the same ROM line as checkpoint entry. The flash ends at
loc_79486 (sonic3k.asm:161395-161417) before the descent. The boss
loads the line at spawn, then stops hit flashes on defeat at loc_79FC6
(sonic3k.asm:162397-162401). After the capsule opens at loc_7A100
(sonic3k.asm:162535-162548), the surviving script word_78EAA
(sonic3k.asm:160963-160969) writes the third row. AnPal_LRZ3
(sonic3k.asm:3929-3961) cycles the third and fourth rows.

TestBossRushIsland keeps the native capsule child outside the runway
strip through 64 more object passes and observes its write. On every
rendered departure, including Tails and retries, compare the upper 64
lines of the background and the terrain without sprites against the
wrapped pre-fight plane at steps 200, 600 and 1200. Comparing two
draws after defeat alone missed the defect.

### On the track

Floating monitors gave no indication where to land. Moving them to
the ground made an accidental roll spend supplies. A full raised
shelf kept the road clear but left no approach from the sides.
The room now has two platforms at X 80 and 208 with an exit at
X 288. The common 64-pixel platform gives a 48-pixel run-up at
either end and a 64-pixel gap in the middle. Even the 96-pixel
platform leaves 32 pixels on each side. Centre a single monitor,
or pair two at offsets −16 and +16. A spent box leaves its neighbour
in place. The sign stands beyond both platforms.

Raise the decks 72 pixels above the bank. The deeper IceCap platform
needs 80 pixels. The Mushroom Hill cap and the Lava Reef boss platform
need 88. A high arena floor such as the Death Egg's leaves as little
as 88 pixels above ground. Ease the framing up during the approach
to leave room for the runner, boxes and sign. Keep the platforms
above scenery such as the Angel Island waterfall and restore the
previous sprite mask afterwards.

### Platforms by act

Each entry names the object and subtype in hexadecimal. The same
registry that places ordinary level objects creates both instances.
Use the stationary subtype when possible. The runner can still push
a deck down. Keep the monitors on its visible surface as it moves.
For a held pose, keep the object's mapping and solid contact and
skip the step that would move the platform away, break it, start a
chain or take over the camera. The linked room gives the local runner
its own object contacts while the boss script stays paused.

| Game | Stop after | Object / subtype | Routine and placement |
| --- | --- | --- | --- |
| 1 | GHZ, SYZ | 18/00 | Plat_Main (_incObj/18 Platforms.asm:25-43) selects the zone sheet. Plat_Stationary (_incObj/18 Platforms.asm:154-155) permits sag. |
| 1 | MZ | 52/10 | MBlock_Main (_incObj/52 Moving Blocks.asm:26-68), stationary double block. |
| 1 | LZ | 61/10 | LBlk_Var (_incObj/61 LZ Blocks.asm:23-54), LBlk_Stationary (_incObj/61 LZ Blocks.asm:96-97). |
| 1 | SLZ | 59/00 | Elev_Var2 (_incObj/59 SLZ Elevators.asm:30-48), held before travel. |
| 1 | SBZ, FZ | 52/28 | Hold the short striped block before MBlock_UpDown (_incObj/52 Moving Blocks.asm:231-243). |
| 2 | EHZ, HTZ, ARZ | 18/00 | Obj18_Init (s2.asm:23176-23190), Obj18_Stationary (s2.asm:23341-23361) and Obj18_Nudge (s2.asm:23311-23319). |
| 2 | CPZ | 19/05 | Obj19_Init (s2.asm:47957-47983), Obj19_MoveRoutineNull (s2.asm:48110-48111). |
| 2 | OOZ, WFZ | 19/35 | Same stationary routine with frame 3 from Obj19_SubtypeProperties (s2.asm:47948-47954) and the act's lift art. |
| 2 | CNZ | D5/00 | ObjD5_Main (s2.asm:59007-59035), held at the start of the lift. One monitor spans its full width. |
| 2 | MCZ | 1F/00 | Obj1F_Main (s2.asm:23806-23827), held intact. |
| 2 | MTZ | 65/10 | Obj65_Properties (s2.asm:52844-52876), stationary at return_26C8E (s2.asm:52964-52976). |
| 3 & K | AIZ | 51/20 | byte_254FA (sonic3k.asm:50794-50799), Platform_Stationary (sonic3k.asm:50235-50248). |
| 3 & K | HCZ | 40/01 | HCZBlock_SizeData (sonic3k.asm:43271-43276), 64-pixel block. |
| 3 & K | CNZ | 43/00 | Obj_CNZRisingPlatform (sonic3k.asm:67171-67189), held before ascent. |
| 3 & K | ICZ | B0/04 | Stopped at byte_89FB2 (sonic3k.asm:187501-187503). Hold to avoid camera writes from sub_8A3C4 (sonic3k.asm:187958-187971). |
| 3 & K | LBZ including Beam Rocket and Big Arm | 11/00 | byte_24E34 (sonic3k.asm:50104-50107), LBZMovingPlatformIndex (sonic3k.asm:50203-50204). |
| 3 & K | MHZ | 11/00 | loc_3F3CC (sonic3k.asm:83852-83868), non-falling mushroom. The crown compresses by two pixels per frame in Map_MHZMushroomPlatform_Frame0 (Levels/MHZ/Misc Object Data/Map - Mushroom Platform.asm:5-22). |
| 3 & K | FBZ including the laser and hanging boss | 7E/10 | Obj_FBZPlatformBlocks (sonic3k.asm:80079-80094), size 1 with zero travel. |
| 3 & K | SOZ | 43/00 | Hold the parent before Obj_SOZSwingingPlatform (sonic3k.asm:86370-86394) creates the chain. |
| 3 & K | LRZ1, HPZ | 0F/00 | loc_20862 (sonic3k.asm:45085-45105), held intact. |
| 3 & K | LRZ boss act | AD/04 | LRZ3Platform_Index (sonic3k.asm:162070-162079), wide platform held at placement. |
| 3 & K | SSZ | 7F/00 | Obj_SSZFloatingPlatform (sonic3k.asm:90014-90049), dips underfoot. |
| 3 & K | Death Egg 2 | 4A/00 | Obj_DEZFloatingPlatform (sonic3k.asm:51234-51267), animated with the second act's art. |

Keep a private copy of the act's original platform patterns in two
places. The Big Arm load at loc_742A8 (sonic3k.asm:154338-154359)
overwrites the LBZ2 platform from PLC_24 (sonic3k.asm:199887-199890).
In MHZ1, loc_7529E (sonic3k.asm:155730-155740) replaces all 32 mushroom
patterns at $3CD from PLC_26_27_28_29 (sonic3k.asm:199896-199900).
Keep the original mapping frames too, including the pressed cap.

These stops use two short ledges of four complete 16-pixel cells
from the top of the exit bank. Preserve flips and palette selection.

* In Sonic 2 the Death Egg corridor and Robot have no lift of their
  own. Obj19_Init (s2.asm:47957-47983) would select Chemical Plant.
* In Marble Garden, loc_25548 (sonic3k.asm:50821-50825) selects
  Map_MGZFloatingPlatform_Frame0 (Levels/MGZ/Misc Object Data/Map - Floating Platform.asm:3-11).
  Its 64-pixel depth would obscure a runner below the platform.
* The first Death Egg act's Obj_DEZConveyorPad (sonic3k.asm:93665-93694)
  spans 128 pixels. Two leave no middle gap. In the Giant Eggman
  Robo fight and chase, Obj_5A872 (sonic3k.asm:120745-120757)
  fixes the breakup columns to Y $F0.

### Contact and release

The ordinary contact controller handles both ledges, the sides and
the top of each box. PlatformObject (_incObj/sub PlatformObject & SlopeObject.asm:21-51),
PlatformObject_ChkYRange (s2.asm:35968-35984) and
loc_1E45A (sonic3k.asm:42044-42060) admit a descending player from above.
A held corridor gives its private runner a separate contact table
on the private collision system. Only the two platform instances
step there. Their sprites use the same presentation offset as the
runner. Each support retains its identity across a wrap.
Only a runner actually riding a retired support loses that ride.

With FixBugs off, React_Monitor (_incObj/Sonic ReactToItem.asm:211-241)
and Touch_Monitor (s2.asm:85439-85476) deflect an upward hit onto
the knock-loose path. The grounded box breaks on the Roll animation
with nonnegative Y velocity. The shipped first game tests this
even on an uphill slope. Its fixed branch checks the air bit first.
Touch_Monitor (sonic3k.asm:20836-20910)
also accepts rising rolls and Knuckles' glide and slide. Negate the
runner's Y velocity on the break. The old Mystic Cave jump now clears
the box. The long Casino Night jump lands on the ring monitor.
In Chemical Plant a spin dash on the lift breaks the refilled box
once. The host grants the contents immediately. It waits for
the attack to end and the runner to clear the casing before showing
a refill, so one continuous roll cannot spend the whole stock.

The sign follows the room's travelled X and the bank height. The
capture test compares the native gameplay picture with the sign pass.
It requires visible ink and a complete arrow in the room, and fails
on fixed plates, per-box labels or prompts elsewhere on the screen.

The host places a stop beyond the visible right edge. It uses
travelled pixels for the room and the ordinary runway rebase for the
view. Crossing X 288 in the stop releases the camera. A native event
could still move the player and camera independently. The Mushroom
Hill arena repeated by $200 under the runner, and after the second
fight the camera could still be locked. Give the runway exclusive
control of the wrap and release the camera on entry. In Sandopolis
the upper pillar overlay could hide a lightning monitor. Retain the
background there and retire the arena's extra occlusion pass.

For a linked corridor freeze the world at the resolved step. Keep
the real actor, camera, object slots, map, shield cursor and script
in the act. Translate the runner's position, fractions and velocity
onto the same act's ground. Give the local runner its own movement
bounds, body, tail and shield playback. The initial room is two
native screens ahead. Camera travel depends on the runner's X.
Expose all the boxes together and hold the view while choosing.
When the room has passed the left edge and the runner lands back
at the held actor's screen X, release the local banks. The next
input belongs to the corridor. Inputs and the display can repeat
while paused without advancing the held act.

| After | Next | Native block X / floor Y |
| --- | --- | --- |
| Silver Sonic | Death Egg Robot | 0300 / 0180 |
| Launch Base 2 | Beam Rocket | 3800 / 0660 |
| Launch Base 2, Knuckles | Big Arm | 4380 / 03E0 |
| Flying Battery laser | Flying Battery 2 | 2400 / 0680 |
| Sky Sanctuary, Knuckles | Super Mecha Sonic | 0200 / 04C0 |
| Giant Eggman Robo | Death Egg Chase | 0100 / 00E0 on the moving plane |

The act references sit beside each block in `BossRushEncounter`.
Flying Battery uses the repeated $10 bank at capsule height.
The laser corridor at $2B80 has solid priority art over the boxes.
The first retained version also used the held act's reversed plane
and window settings. The deck check found 4,451 of 4,604 opaque
pixels wrong in Flying Battery and 2,420 of 5,120 on the Death Egg
deck. Render the isolated floor with its own origin and restore the
script's presentation on exit. Check every opaque pixel in the first
16 rows underfoot both while scrolling in and at the boxes.

### First draw and first use

The 4 MiB unpack buffer identified in the native bank review
belongs to an upload stream. The private initial sprite draw can
borrow the live stream on its GL owner, return it in a finally block
and retain the advanced cursor. Texture pages remain separate.
`TestTilemapGpuRendererAtlasPages` checks the lease on success and
failure. The same first Emerald Hill to Angel Island transfer at 320
pixels took 2.48 ms for sprite staging after the change, against
27.71 ms on the earlier development tree. In the instrumented table
the CPU cost went from 23.821 to 1.830 ms and Java allocations from
98,168 to 97,720 bytes. The old 21.581 ms CPU allocation of the
unpack buffer was absent from the calls taking at least 60 µs.

A separate cold fork of
`TestBossRushIsland#retryWithRestStopShield` measured the opening
of a linked stop on the frame thread. Initializing its types in the
existing runway preparation job brought that opening from 9.963 ms
(8.920 ms CPU, 1,160,744 bytes) to 2.456 ms (2.390 ms CPU, 238,024
bytes). The first measured draw took 1.416 ms. The measurement used
Java 25 method instrumentation, elapsed time, thread CPU time and
the thread allocation counter. These are inclusive attribution
samples, with drawing on a later fixture tick. Use the paced gates
for run timing.

### Cold strip and publication

The first three sets of six trips missed 10 periods in 14,721
runway and approach ticks. The accompanying escape, native intro
and retry draws missed 3 in 13,719 ticks. Fourteen trips were clean
under the strict single-run check. On the slowest publish the
step took 5.04 ms and the draw took 89.30 ms. That tick used
5.83 ms of frame-thread CPU. There was no overlapping collection.

Two gaps were visible under instrumentation.

* PalCycle_GHZ (_inc/PaletteCycle.asm:47-66) changes entries 8 to B
  on the third palette line every six frames. The first update
  after seeding repainted 105,088 pixels when only that line changed.
  Cache a 16-bit mask per tile when its four pattern words change.
  Repaint if a changed entry occurs in the tile, with the same checks
  for changes in the art, attributes, waterline and camera. The
  instrumented first update then visited 1,024 pixels. Its CPU time
  fell from 7.624 to 0.875 ms. The counting-pattern test exercises
  both an unrelated entry on the same line and an entry in use.
* The empty warm-up on the display discarded every fragment before
  sampling. At hosted level launch also draw one full strip on a
  disposable target and update the existing runner texture. This
  exercises sampling and the second upload before the track opens.
  The 240-line test checks the launch picture byte for byte, GL
  status and ownership. The diagnostic run did not reproduce the
  89.30 ms draw, so these measures do not identify its precise cause.

Repeat the three routes at 320 and 426 pixels three times. Use
fresh JVMs, empty shader caches, the hardware EGL renderer, G1,
cores 2 and 3 under the same exclusive reservation and a four-second
worker delay. Count all missed 60 Hz periods. The acceptance check
compares runway plus approach against the native controls in those
same forks. A single slow tick still fails the strict diagnostic.

| Six trips per set | Runway and approach | Native controls | Strict passes |
| --- | ---: | ---: | ---: |
| First | 0 / 4,907 | 1 / 4,573 | 6 / 6 |
| Second | 0 / 4,907 | 5 / 4,573 | 6 / 6 |
| Third | 1 / 4,907 | 3 / 4,573 | 5 / 6 |
| Total | 1 / 14,721 (0.0068%) | 9 / 13,719 (0.0656%) | 17 / 18 |

The single late tick was Green Hill to Emerald Hill at 320,
runway tick 240. It took 17.25 ms with 2.87 ms on the frame-thread
CPU. A G1 safepoint overlapped its start. The two longest native
intro ticks took 93.38 and 53.01 ms. Keep them in the comparison.
Opening allocated 164,552 to 172,408 bytes and the first 30 runway
ticks together allocated 1,418,352 to 1,502,072 bytes. Native
retries allocated 201,888 to 465,200 bytes on the first tick and
1,559,840 to 1,856,968 bytes over 30. A native level start allocated
11,229,280 to 11,757,680 bytes on its first tick.

Worst sprite stage 3.56 ms, strip seeding tick 7.32 ms, retained
tick 10.76 ms, publication 11.61 ms and approach 12.20 ms.
No two adjacent pictures matched across the 2,574 switch and
approach frames. This measurement covers the three cold cartridge
handoffs. It does not certify every fight on every machine.

### Checks on the two platforms

At both 320 and 426, the Green Hill and Angel Island inputs run and
roll under both platforms without a hit. A separate attempt jumps
from each side of each platform and takes exactly one item. Green
Hill checks the rider dip, solid sides and rebound. In Angel Island
the outer box breaks while the runner is airborne and the neighbour
keeps its position. The 24 routes also check that the clock stays
paused. Six more climbs cover the stopped IceCap platform, the
Mushroom Hill cap and the Lava Reef boss deck. Knuckles takes the
first two. Four climbs in Flying Battery and Launch Base verify
that only the local runner moves and captures a shield while the
linked boss script waits. Chemical Plant also covers a spin dash
into a refilled monitor.

A long deliberation at a stop can hide the entire worker delay.
For the paced fixture, hold the worker even for the zero-delay
case until the same room exit. Then inject the delay. This makes
the treadmill extend for each comparison. Normal runs still start
preparation when opening the stop. Each row compares all three
runs at one width. The join and trigger snapshots, race clocks,
timed steps, splits, result and destination pixels match within
each row. Wait ticks include the stop. Splits exclude it.

| Destination | Width | Wait ticks at 0 / 4 / 15 s | Trigger from publish | Splits | Total |
| --- | ---: | ---: | ---: | ---: | ---: |
| Angel Island | 320 | 424 / 634 / 1294 | 58 | 449 + 308 | 757 |
| Angel Island | 426 | 460 / 950 / 1330 | 70 | 449 + 308 | 757 |
| Emerald Hill | 320 | 199 / 451 / 1099 | 73 | 150 + 449 | 599 |
| Emerald Hill | 426 | 247 / 463 / 1135 | 87 | 150 + 449 | 599 |
| Silver Sonic | 320 | 351 / 603 / 1251 | 91 | 150 + 260 | 410 |
| Silver Sonic | 426 | 399 / 615 / 1263 | 104 | 150 + 260 | 410 |

All 120 guide panels are unscaled RGB matches. The pictures show
different attempts at each width, including the normal static
frames of the monitor scripts. The complete routes use real movement
and gameplay events with scripted hits on attackable boss objects.


### Camera and sprite order after review

On `615a172913` an Oil Ocean stop left both the current top bound
and its target at $1D0. The arena sets $1D8 at
LevEvents_OOZ2_Routine3 (s2.asm:21376-21381). Save both bounds on the first frame that needs
extra headroom and restore them on close. A load or rewind owns its
incoming camera. Only a moving platform or an open stop needs to
release a scroll lock. The plain Emerald Hill exit now keeps a host
lock, while a stop can still take over a fixed floor after
loc_7F2DC (sonic3k.asm:169851-169857). When an exit has no explicit
bank row, use the resolved surface for the two ledges. A Marble Garden
check compares each rendered tile against the explicit bank at $ED0.

The previous order covered the runner at both widths in Green Hill
and the held Launch Base room. The painter now draws the platform,
monitor and runner in the order of Obj18_Init (s2.asm:23176-23195),
Obj26_Init (s2.asm:25541-25549) and Obj01_Init (s2.asm:36179-36184).
Retain both layers of scenery but omit the outgoing foreground from
the sprite mask during the stop. Moving the room along the bank would
clear a single palm in Green Hill, but the Angel Island waterfall
covers the entire available stretch. Keep the original floor and
camera positions. Compare the full picture with the runner, objects
and scenery in isolation on the same tick, including a standing
contact. Check the centre of each monitor as well as its border.

A spent ring box is absent from the offer. Repeated contact after
the last ring leaves the remaining shield untouched. This also passed
on `615a172913`, so the stock logic stays unchanged. The review pass
ran 472 checks at 320 and 355 at 426, all with the cartridges and
surfaceless EGL, with no failures or skips. The two new pairs of
pictures show the runner standing and rising through a platform.

## Cartridge HUD and results

The scoreboard reads the run's timed frames, current rings and
remaining attempts. Score comes from the active world. Keep all
four rows at the native anchor, including lives when the run owns
retries. Selecting the stock rows leaves the act's timer, time-over,
lives and ring publication alone. In particular a player can break a
monitor while a linked encounter is held. Sample the live ring count
for that picture without republishing the held sprite table. Keep
the run's time and attempts on its final outgoing picture.

The HUD uses the original score, time, ring and lives art. The
cartridge time rows count one minute digit and two second digits.
For hundredths multiply the frame within the second by 100 and
divide by 60, rounding down. Keep exact frames for records and split
deltas. Make room for further minute digits after 9:59. The normal
act clock still saturates.

* In the first game HUD_Update (_inc/HUD Update.asm:6-81) keeps
  the subsecond count in the timer. Extend the display with the
  cartridge's own digits. There is no separate competition row.
* In the second game HudUpdate (s2.asm:87867-87930) drives the
  ordinary timer. Both loc_410BC (s2.asm:88195-88202) for two players
  and loc_41222 (s2.asm:88402-88431) read Art_Hud (s2.asm:88564).
  Use these same cells and the cartridge punctuation.
* In the third game Render_HUD (sonic3k.asm:17616-17675) and
  UpdateHUD (sonic3k.asm:17708-17781) own ordinary play. Competition
  skips these writes at loc_DE7E (sonic3k.asm:17848-17851).
  Its timer takes five digits from word_37E2A (sonic3k.asm:74895-74905)
  in word_37E90 (sonic3k.asm:74912-74920). The two punctuation pieces
  sit eight pixels higher than the digits in that separate display.

### How the barrier moves

Use one displayed X for the bank, its support, the runner and the
stock HUD. At the last source frame keep the outgoing HUD in its
own transparent colour target. It retains the old palette after the
atlas goes away. Transfer that picture with the runway. Render the
destination HUD to the other target. At each pixel draw the first
picture strictly left of the displayed column and the second picture
from that column onward. Transparent points reveal the level. Both
targets are available before publication. The support draws between
the level sprites and the HUD so it cannot cover the counters.
Moving back reverses the cut. Camera shake and the widescreen inset
apply once. The join does not read a worker clock.

### Stops and results

The native goal face and stub are scenery. They cannot end the act,
start a tally or award a bonus at the stop. Keep a single caption
with the next name, last split and any remaining shared stock. These
phrases and the shared-stock abbreviations have no goal mapping on
the cartridges. The join marker also belongs to the route. It spans
the exposed edges of both banks. Nothing interrupts a boss entrance
for a title card.

Returning to the master title retires the gameplay world. Use named
art for the finishing cartridge on the scene visit. Limit title
access to stock cartridges that the launcher actually offers. Release
those readers on closing the visit. Read the clear heading or game
over picture, total label and digits from the matching image. Keep
the split comparisons, page number and buttons in the scene's own
type. Those rows have no corresponding stock tally. An unrecognised
revision still gets complete text results without guessing at offsets.

### Results layout on 15 December

The letters in the Sonic 3 & Knuckles TOTAL graphic sit on the same
baseline as the digits. The ball starts 36 pixels to their right and
10 pixels above them. See word_2F332 (General/Sprites/Results/Map - Results.asm:82-85).
The old 40 × 16 crop took only the letter row, leaving a sliver of the
ball. Keep all 52 × 26 pixels of the mapped frame and reserve the space
above the letters when placing the last split. The 80-pixel table holds
six 13-pixel NameFont lines. Eight rows left only ten pixels each and
crowded the descenders into the next line. The eleven Sonic 2 encounters
still fit on two pages, with TOTAL and the controls fixed at both widths.

The stock words share one line above the splits. The page number and
mode sit in the divider below the title. The gold rule keeps the one-pixel
shadow used by the text heading. Art_Hud (sonic.asm:4339-4340),
Art_Hud (s2.asm:88564-88566) and ArtUnc_HUDDigits (sonic3k.asm:18241-18243)
supply the colon. Its lower dot spans rows 7–9 including the shadow.
Moving those three rows down two pixels gives the hundredths separator
the same baseline as the clock on the runway.

The results screen reads the completed run and its prior personal best.
Rearranging those entries does not change the clock or update a record.

### HUD verification on 13 December

These measurements describe the first HUD build. For the current clock
art, reward timing and counts see [Native monitor and defeat timing](#native-monitor-and-defeat-timing).

The first framing left a monitor behind RINGS in
Spring Yard and Labyrinth. Reserving the extra space from the moment
the runway opened put Sonic at screen Y 142 in Hill Top. Starting
at room entry left Oil Ocean at 142. Keep the ordinary camera until
the first platform reaches mid-screen. Then ease up to make space
above both boxes. Both first wraps now have Sonic at 118, within the
64 through 128 follow window of ScrollVerti (s2.asm:18144-18155).
Check the moving boxes against the RINGS row on both sides of a stop.
Check the sign face and its foot separately against their mappings.

In the held Flying Battery room, drive a jump into the ring monitor.
Compare the same picture with and without the HUD, before contact and
on the hit tick. Match the native patterns for RINGS, lives and the
competition timer at 320 and 426. The ring count increases by three.
The clock and the held world's frame count stay put. During the
approach a two-colour control checks every column, including a reversal,
and the live capture checks the support and labels over the Final Zone wall.

In the initial 4,212 focused checks, the level renderer's reference
to the mod canvas failed both package ownership rules. All 34
architecture checks passed on the base at `be8e275163`. Let the level
own the draw position and pass the surface size to the run host.
The host creates the canvas within its fault boundary. All 145
affected checks then passed, including both rules.

The final route and presentation run passed 198 checks at each
width, with real movement and scripted hits on attackable bosses.
All 178 panels in the eleven galleries matched the test frames.
The wrong capture set and a single unframed PNG both failed as
expected. To check the RGB pixels locally after capturing the corresponding
routes, pass the diagnostics directory and gallery PNGs to
`tools/modding/verify_boss_rush_panels.py`. It checks individual panels.
The order, titles and choice of frames still need a visual review.

### HUD review on 13 December

Four tests failed on `833f852`. Forcing the ending's hidden HUD still
drew the hosted rows. A silent write of 50 rings drew the 5 before
the game published it. A death after the Final Zone split selected
Emerald Hill art while the first cartridge was still live. Resizing
from 320 by 224 to 426 by 240 lost the source cell at (69, 8).

Keep an invisible side of a handoff transparent, including when
the act itself hides the HUD. The sanctuary clears the level-start
flag at loc_6460 (sonic3k.asm:7870-7878). With that flag clear,
Render_Sprites (sonic3k.asm:36358-36371) skips the HUD and rings.
During ordinary play use the displayed ring count. Only the linked
supply room reads a grant while the act is held. On the moving deck,
the chase still displays three rings when the flight loadout rises
to fifty. The next HUD shows the grant as the barrier crosses RINGS.
The earlier galleries had shown fifty on both sides of the barrier.
Check both captured digits when the player carries eighty rings into
flight. The island tests passed all 74 cases at each width, and the
refreshed galleries matched all 178 panels.

The first ROM-free rerun exposed an unnecessary dependency on a
runway in all three sprite preparation ownership tests. Ordinary
counter publication always uses the native latch. Only the hosted
draw needs to ask whether a linked stop is holding the act.

On the monitor hit in Angel Island 1, ordinary publication and
the displayed units both change from three rings to six. In the
linked Flying Battery room the stored count stays at three while
the HUD shows six. Check the pixels against the displayed palette.
Angel Island can already have cycled a colour for the next upload.
The flight test checks the destination's published minimum before
the first draw, with the outgoing digits still visible until the
barrier passes.

The encounter index advances on leaving the runway, so use it for
the result cartridge even when the previous kill earned a split.
If the view changes during the wipe, copy the retained cells once at
the new horizontal anchor and the same distance from the top. A new
outgoing capture replaces the old cells.

Three other reported failures did not reproduce.

* A bounded view ending one byte into ArtNem_2PTime (s3.asm:119323-119325)
  rejects the competition read. The named Nemesis loader returns an
  empty sheet. The ordinary digits, labels and lives still load.
* Reader lookup returns a cached immutable view. A failed scene
  closes its owned wrapper. Repeating a rejected open leaves the
  same view readable.
* The install call applies the level cover before publishing the
  entry sprites. The painter runs on the first picture, with the
  join 32 logical pixels offscreen. The first visible corner of
  the base enters at +3 and the bright upright at +6 in all six
  running captures. Check the first picture and the visible pixels
  separately. At 320 the initial column is 352 and the upright first
  appears at 316. At 426 the 400-column view gives 432 and 396,
  placing the first bright pixel at output column 422.

### First use and frame pacing, 13 December

The first wide Emerald Hill → Angel Island capture had a 34.17 ms
gap between finished pictures. Its slowest tick took 14.79 ms with
2.76 ms of CPU. The old probe did not time the park or record
safepoints, so we cannot attribute the original gap exactly.
Surfaceless EGL has no window swap or scanout. The measured boundary
is return from `glFinish`. A long interval can leave the previous
picture on a display for another refresh even when every rendered
picture is distinct.

Before changing launch, we measured three sets of six transitions.
The passage lost two periods in 14,703 intervals. The paired native
escapes and retries lost none in 13,683 intervals, with a maximum
of 26.34 ms. A second Angel Island gap at 320 lasted 36.168 ms.
The previous readback took 0.127 ms and other work 0.234 ms.
Pacing took 19.762 ms for 14.087 ms requested. Simulation took
13.667 ms, drawing 0.739 ms and GL completion 1.639 ms. An
8.318 ms metadata safepoint and 3.386 ms G1 remark overlapped the
interval. In the same set both Angel Island runways had metadata
collections. No native control did. In the wide case the worker
was linking the destination's art and module queues. The JVM's
initial 21 MiB metadata threshold had grown to about 53 MiB.
Moving those loads onto a worker alone leaves a global pause.

The other lost period, 33.468 ms on the 320 Green Hill → Silver
Sonic approach at +83, had no matching safepoint. It spent
17.646 ms in the update, 16.39 ms of that in physics, with only
2.690 ms of frame-thread CPU. Both late pictures changed and
advanced one recorded step. We could not retroactively collect
scheduler data for +83.

For the follow-up, enable JFR events `jdk.JavaMonitorEnter`,
`jdk.JavaMonitorWait`, `jdk.ThreadPark` and `jdk.FileRead` at a
1 ms threshold with stacks. Pass `-Dopenggf.test.tickWindows=true`
to get tick number, monotonic start, step, completion duration and
frame CPU in nanoseconds under each window. Sample the capture PID's
per-thread `schedstat` and task state on a separate core. Align
JFR's wall time to the monotonic clock with paired readings. The
CPU and run-queue deltas include the samples bracketing the tick,
within 1.1 ms on each side in the examples below.

Across the three diagnostic runs (4,634 ticks), there was no
frame-thread monitor wait, contended entry or unintended park of
1 ms or more. The longer file reads were class loads. The cartridge
catalogue returns immutable reader views. Even the disk path in
`Rom.readBytes` reads at an explicit offset. At Silver Sonic +83
the new sample took 3.974 ms, with 2.832 ms on the frame thread,
1.57 ms on C1 and no worker, C2 or GC time. At Angel Island +56
the frame took 8.436 ms with 2.936 ms CPU and 4.75 ms runnable
wait. C2 used 5.42 ms and C1 used 1.24 ms with the worker and GC
idle. An instrumented Angel Island publication also crossed two
ordinary G1 pauses (2.608 and 3.965 ms) with 7.28 ms runnable wait.
These observations do not establish contention on the ROM reader or
justify changing worker priority.

The first candidate added class initialisation to route setup.
Registering object factories alone moved a collection to the
opening of the runway. Linking the level, sound, object and input
types appeared to solve it across three sets of six. A subsequent
fresh 320-pixel Emerald Hill → Angel Island JVM crossed its
60,608 KiB metadata threshold 16.118 seconds after release. G1
stopped for 5.527 ms, then 3.196 ms at remark. A passing trace
with a different high-water mark had hidden the remaining growth.

To see which code ran for the first time, add the following
options to the test fork's `-Dtest.cds.argLine` after `-Xshare:off`.
Keep these diagnostic captures separate from the timing samples.

```sh
-Xlog:class+load=info:file=$scratch/$name-jvm-%p.classes:timenanos,uptime,tid,tags:filecount=0
-Xlog:metaspace=debug,gc+metaspace=trace:file=$scratch/$name-jvm-%p.mem:timenanos,uptime,tid,tags:filecount=0
-Xlog:methodhandles+indy=debug:file=$scratch/$name-jvm-%p.indy:timenanos,uptime,tid,tags:filecount=0
```

Use `--loads 15 16.2` on the report below. The window is relative
to release of the launch screen. On 64-bit HotSpot the report
totals committed and uncommitted words, checking against each
GC's committed byte count. The initial diagnostic found 75 named
classes, 19 hidden lambdas, 10 method-handle adapters, two
generated concatenation classes and no reflection accessors.
Ten of the 31 invokedynamic resolutions were concatenation sites.
The worker made all eight 64 KiB commits, taking the total from
60,544 to 61,056 KiB. In this repeat G1 had raised its threshold
from 54,336 to 90,816 KiB during setup. Most of those call sites
had never run. Initialising their enclosing classes did not link
them.

`RunHost.routeEntries()` gives the controller the first entrance
on each selected cartridge during the initial launch. The controller
accepts one entrance per stock cartridge through the host's fault
boundary. Before the first ready callback it links the factories
and owners, verifies the media in a private catalogue and executes
the stock level, object-art, timing-profile and music paths. The
unbound world never installs a team, plays an object tick or writes
to graphics. The profile parser and resource cache are private.
The decoder skips population of the shared archive inspection
cache. A device-free sound graph produces one frame and closes.
No reader, prepared asset, live driver or world is transferred
from setup into the run. The real asynchronous level build still
runs on the treadmill. No launcher override, explicit GC,
priority change or change to the timers is involved.

For each cold command in [Reproducing the continuous track](#reproducing-the-continuous-track),
give it a separate name, redirect the wrapper's console to
`"$scratch/$name.log"` and add this logging option before running it.

```sh
export JAVA_TOOL_OPTIONS="-Djava.io.tmpdir=$scratch -Xlog:gc,safepoint,gc+metaspace=debug:file=$scratch/$name-jvm-%p.events:timenanos,tags"
```

Run `python3 tools/testing/report_runway_timing.py "$scratch/$name.log"`.
The report matches the fork's PID, checks the release-to-retry
interval for metadata pauses and reports safepoints crossing the
slowest picture or any missed period. For the before/after comparison
use identical reservations, worker delay, shader-cache state and JVM
settings. Use separate runs for profiling, since recording itself
changes the loaded classes and GC schedule.

The class-initialisation candidate ran three sets on a Radeon RX
9070 XT with two CPU cores,
fresh shader caches, the default G1 metadata thresholds and the
four-second preparation delay. All 18 pairs passed. Initial setup
took 50–223 ms before release. All 36 metadata collections and
47 metadata allocation safepoints finished before the first input.
There were none in the first fights, runways, approaches, controls
or gaps between them.

| Measured after setup | Runway and approach | Native escape and retry |
| --- | ---: | ---: |
| Ticks over 16.67 ms | 0 / 14,721 | 2 / 13,719 |
| Intervals losing a full period | 0 / 14,703 | 1 / 13,683 |
| Longest tick | 15.14 ms | 25.59 ms |
| Longest completion interval | 28.781 ms | 38.621 ms |
| Wide Emerald Hill → Angel Island pair, longest interval | 24.140 ms | 21.984 ms |

The longest publish took 13.50 ms. The worker delay added 239–240
moving ticks, or 930–1,056 pixels. Each passage image changed and
every step advanced once. The native 38.621 ms gap was on the
320-pixel Green Hill → Emerald Hill control during the retry's
intro. It advanced one step and changed the image. Readback and
other work took 0.158 ms, pacing 15.361 ms for 15.304 ms requested,
update 0.427 ms, draw submission 22.075 ms and completion 0.599 ms.
No safepoint crossed it. The other slow native tick opened a retry,
before the first measured interval.

Three separate recordings of that candidate covered another 4,634
ticks. The eight frame-thread reads over 1 ms came from class files.
There was no monitor contention or non-pacing park over the threshold,
and no metadata collection after setup. Silver Sonic +83 took
3.506 ms with 1.940 ms frame CPU, 1.37 ms runnable wait and 1.59 ms
C1 time. The preparation worker, C2 and GC were idle in that sample.
These samples bound the observed cost. They cannot recover the cause
of a tick that predated recording.

### Running the first entrance during setup

The next candidate used the disposable worlds described above. Its
first two sets caught two late ticks in 9,814, compared with none in
9,146 control ticks. The 17.95 ms Angel Island publish included
6.13 ms in ordinary G1 evacuation. Frame CPU was 7.46 ms. It
allocated 1,131,496 bytes compared with 1,161,064 on the same
route without setup. The same JVM spent 8.119 ms in an evacuation
during the native escape. This publish lost no complete period.

The other late tick was Green Hill → Emerald Hill at 320 pixels,
33 steps after publication. One of 9,802 passage intervals lost a
period, against none of 9,122 native intervals. The picture changed
and the input advanced once. The 43.506 ms interval included
0.150 ms of readback, 0.460 ms of other work, 13.627 ms of pacing
for 13.572 ms requested, 0.928 ms of simulation, 0.595 ms of draw
submission and **27.745 ms waiting for GL**. No safepoint crossed
it. The frame thread used 1.804 ms of CPU.

We traced the application's LWJGL calls in two more fresh JVMs,
matching program creation, shader compilation and linking,
`glUseProgram`, framebuffer binds, texture storage, attachments
and draws to the tick windows. The first trace recorded 51,853
program binds. All 14 programs linked during setup. The wipe
already drew into a temporary target in
`ScenePresentationPass.prepareRunway`. The tile, parallax and
sprite programs first drew during the fight. Both HUD framebuffers
were in use on runway step 260, the incoming HUD texture at +0
and the barrier program at +3. Neither trace found a first bind,
new storage format, new draw target or shader link at +33. Both
captured the same PNG bytes as the late tick. GL completion took
1.765 and 1.307 ms. These two instrumented runs each missed a
different tick, at opening and +162 respectively. They are outside
the timing samples. The original GPU wait remains unexplained.
There is no evidence for a second shader warm-up.

The isolation check did find one side effect before the final
measurements. Initialising the third game's module registered its
data-select presentation even when no menu had requested it.
Registration now belongs to the data-select owner, which the
provider loads on demand. The focused regression compares the
registration, live managers, atlas, player, timing, RNG and audio
snapshots across preparation, including PCM buffers. It also
requests the presentation after setup to exercise the real path.
The native image also needs the name of the class that registers
the donor. At `b9cc3f9422` the metadata test still looked for the
game module. Checking the live bootstrap list against the packaged
reflection metadata caught the missing `S3kDataSelectManager`.

### Independent camera commands

Three sets of six with that registration fix had no late runway
or approach ticks in 14,721 and no metadata pauses after release.
A second comparison went beyond the consecutive-frame check. With
identical publication ticks, two out of three 320-pixel Emerald Hill
→ Angel Island runs matched throughout. The other had 33 different
pictures from +2 to +34. Its terrain was four pixels lower. All five
other route and width pairs matched across the three JVMs.

The cold test commanded Look Up on the first staged draw, then
changed direction on the first retained draw. This made the test
input depend on worker progress. We traced the camera, stored stride,
player and displayed join. On `6afdff7996` a 4.0 s versus 3.8 s wait
moved Look Up from runway tick 254 to 244. The first recurring stride
at 249 therefore saved a camera bias of 160 versus 168. Both runs
published at 630. With the route hint omitted in the new build the
same waits put the command at 255 and 245, saving 160 and 166.

With the command at 246 we reproduced the original four-pixel
difference. Every picture from +0 to +140 matched the odd run.
A command after the saved stride matched all 141 pictures from the
other runs. Both comparisons held with and without setup.

| Sample | Saved bias 160 | Saved bias 164 |
| --- | ---: | ---: |
| Camera Y at publication | 603 | 603 |
| Camera Y at +1 | 605 | 601 |
| Displayed floor at +2 | 178 | 182 |
| Camera Y at +33 | 667 | 665 |
| Camera Y at +34 | 667 | 667 |
| Displayed floor at +34 | 116 | 118 |
| Displayed floor at +35 | 116 | 116 |

The runner's world position, motion, mapping, camera bounds and
landing matched through all 47 sampled steps. Centre Y was 763
and landing Y was 783 through +34. The one-step presentation delay
explains the first difference at +2 and last at +34. The camera
followed different commands correctly. No runtime correction was
needed. The test now reverses the look every four runway steps and
only observes staging. It still requires vertical motion during
seeding and retained draws, and ground relief under the runner.

To repeat this comparison, copy `track-000.png` through
`track-140.png` from each capture to `"$scratch/$name-pictures/"`
before the next run. Pass the same input for every repeat. Run
`python3 tools/testing/report_runway_timing.py --pictures` with
the corresponding log paths. The report groups by renderer, width,
source, boss and publication step. It rejects unpaired trials and
lists the exact mismatching steps. It caught +2 through +34 on
the original set.

The assertion also needed two observations. While the camera is
scrolling, the last outgoing input can move it two pixels. Comparing
against the preceding picture failed with 162 versus 164. The test
now captures the outgoing top in `afterStep` before disposal. It
checks the native bound for that step and requires exact equality
between the final outgoing and first incoming player offsets.

### Isolation and elapsed time

`TestRunwayTiming` starts with a control without a route hint, then
launches the same input with setup enabled and real 0, 4 and 15 s
delays. It compares each first-fight RGBA digest and player state
through the runout. The wide view takes 23 more steps to reach the
runway. Each cell below is a separate comparison with its own
control at **each** delay.

| Passage | 320 matched | 426 matched | Timed frames | Splits |
| --- | ---: | ---: | ---: | ---: |
| Emerald Hill → Angel Island | 723/723 | 746/746 | 757 | 449 + 308 |
| Green Hill → Emerald Hill | 452/452 | 475/475 | 599 | 150 + 449 |
| Green Hill → Silver Sonic | 452/452 | 475/475 | 410 | 150 + 260 |

All 9,969 picture and state comparisons matched. All 18 passages
matched their complete clock histories, including the competition
rules, the actor, inventory, shield, RNG, object placement, counters,
timers and destination image region at the join and the native
trigger, and the two-fight results. With a shield pickup at 320 the
Angel Island trial spent 424, 634 and 1,294 steps waiting. The trigger
still arrived 58 steps after publication.

The full menu test uses
`-Dtest=TestBossRushIsland#allCartridgesFromSetup`,
`-Dopenggf.test.trackWidth=426`,
`-Dopenggf.test.measureRouteSetup=true` and
`-Dopenggf.test.omitRouteHint=true` or `false`. Use a fresh JVM
and empty shader cache for each arm, with the two-core reservation
above. The measurement starts when the host is asked for the
route and ends at the first ready callback. The three 49-fight
menu comparisons took 31, 28 and 50 ms with setup omitted and
314, 381 and 257 ms with setup enabled. Paired increases were
283, 353 and 207 ms, a median of 283 ms. These times exclude the
ordinary level launch before that callback sequence.

### Final cold measurements

The final class trace at +15.000 to +16.200 s contained 45 loads.
There were 17 named classes, 25 hidden lambdas, three method-handle
adapters and no generated concatenation classes or reflection
accessors. Two of the 27 invokedynamic resolutions were for
concatenation. Committed metadata rose from 61,184 to 61,440 KiB.
There were 194 loads in the worker's first 200 ms, down from 333
with class initialisation alone. The exact overlap with the fixed
time window depends on when the worker starts. The threshold in the
final trace had risen to 90,688 KiB 91 ms before play. An earlier
trace of the disposable setup started with the same 60,608 KiB
threshold that had caused the failure and raised it to 91,328 KiB
57 ms before play.

We also ran all six routes and widths without a route hint. The
Angel Island trials at 320 and 426 both collected metadata in play,
at +16.219 and +16.578 s. The two late passage ticks in those
4,907 steps occurred elsewhere. No native tick was late in 4,573.
This control predates the data-select registration and test camera
corrections.

The first trials with fixed camera commands had no late passage
ticks or lost periods in three runs of all six pairs. The longest
tick took 14.81 ms including a 4.285 ms ordinary G1 pause.

A guard then caught an error path in setup. A verified cartridge
with an invalid declared entrance could reach the ready callback.
The test reproduced that with the stock loader. The host now aborts
through its existing error handler before play, with the original
cause available. An undeclared cartridge needs no setup.

We repeated the six pairs three times after that change, with two
reserved cores, fresh JVMs, default G1 settings, class sharing off,
empty shader caches and a four-second worker delay. We kept the
safepoint logs and switched off class tracing and GL instrumentation.
All 36 metadata collections and 44 metadata allocation safepoints
occurred before play. The six Angel Island JVMs entered play with
thresholds of 90,496–91,136 KiB and finished with 63,232–64,320 KiB
committed. Two-cartridge setup took 89–298 ms, median 129 ms.

| Final measurements | Runway and approach | Native escape and retry |
| --- | ---: | ---: |
| Ticks over 16.67 ms | 0 / 14,721 | 0 / 13,719 |
| Intervals losing a full period | 0 / 14,703 | 0 / 13,683 |
| Longest tick | 12.71 ms | 7.68 ms |
| Longest completion interval | 26.568 ms | 22.177 ms |
| Wide Emerald Hill → Angel Island, longest interval | 25.254 ms | 22.177 ms |
| Longest GL finish | 9.07 ms | 3.72 ms |

The longest tick opened the 320-pixel Green Hill runway. The
longest publish took 10.53 ms and sprite staging peaked at 3.41 ms.
The 9.07 ms GL finish on wide Angel Island runway step 240
overlapped an 8.763 ms ordinary G1 allocation safepoint. The
earlier +33 stall did not recur. The worker wait added 239–240
moving ticks and 936–1,056 pixels. The camera moved 4–8 pixels
during seeding and 4–8 pixels during retained draws, crossing
4–6 pixels of ground relief. Every approach reached an attackable
boss. There were no repeated passage pictures or skipped steps,
and no adjacent duplicates across 2,574 saved frames. All six
combinations matched 141/141 PNGs across all three JVMs,
846/846 positions in total.

## Native monitor and defeat timing

14 December 2026, based on `f77ffc8510`. This supersedes the original instant
three-ring grant and the single-tick results exit. A stop reserves stock when
a monitor breaks. The registered cartridge object owns contact, the shell,
the burst and its sound. Its contents slot pays the live runner at the apex,
after 32 upward steps. The room has its own slots and touch list so a linked
act can remain held. Running out cannot discard a pending award. Shared
stock has one ten-ring box and three shields for the run.

- Sonic 1 uses React_Monitor (_incObj/Sonic ReactToItem.asm:211-241) and
  Pow_Move (_incObj/26, 2E Monitors and Power-Ups.asm:248-259).
- Sonic 2 uses Touch_Monitor (s2.asm:85439-85476) and Obj2E_Raise
  (s2.asm:25745-25813). Both classic games pop a box hit from below.
- Sonic 3 & Knuckles breaks an upright box from below too. See
  Touch_Monitor (sonic3k.asm:20836-20910) and loc_1D850
  (sonic3k.asm:40730-40791). The hosted clock now uses the regular
  ArtUnc_HUDDigits (sonic3k.asm:18241-18243) and slices the normal
  colon for both separators. Competition mode keeps its own art.

The split and total freeze on the resolving hit. A separate observation
follows the live defeat owner, including a replacement ship or sign
controller. Arena unlock and the boss ID alone both release too early.
The old runway retired the ship inside the view and could advance the
camera 16 pixels on its first step. Keep the native camera and actors
through BGHZ_Escape (_incObj/3D, 48 Boss - GHZ Main and Wrecking Ball.asm:291-318)
and loc_2F46E (s2.asm:63719-63725). Extend the exit bank ahead of the
runner where the outgoing arena ends, then ease the stop into view.
Hill Top needs the upper grass bank before the drop and no camera lift
for the incline it replaces. A lower bank left the runner airborne.

Green Hill and Emerald Hill now project the native camera into the
wide picture too. DLE_GHZ3_Boss (_inc/DynamicLevelEvents.asm:168-198)
locks a 320-pixel window. LevEvents_EHZ2_Routine2 (s2.asm:20428-20445)
leaves $50 pixels of travel between $28F0 and $2940. The accessible
room spans 400 pixels, so a 426-pixel display leaves 13 on each side.
The moving native origin remains available to the event and sidekick
owners. The camera rewind state includes the difference between
that origin and the displayed centre.

A first pass used the fast scroll cap for the whole correction. Holding
Right from the hit exposed a 16-pixel step as the left wall caught up.
Dropping the projection at zero offset then let the one-way boundary
overtake the right wall by 53 pixels. Keep the inset until the room is
open wide enough. Match native travel while running and ease the rest
at the boundary rate. LevEvents_EHZ2_Routine4 (s2.asm:20470-20477)
copies the native origin while loc_2F460 (s2.asm:63712-63716) opens
the wall by two pixels. Checking only the centre of the escaping
ship removed the visible tail. Obj56_Init (s2.asm:63372-63379)
sets its half-width to $20. Read the previous sprite pass as
loc_2F46E (s2.asm:63719-63725) does and wait for that edge to clear.

`TestClassicBossCameraRelease` checks the same moving walls without
a host. On `3fc2263ff5`, holding Left through escape and reversing
after a short run were smooth at 424 and 426. Switching between those
widths during the reversal dropped the projection. The next leftward
clamp pushed both cameras right by the new half-margin, 52 or 53 pixels.
Use the native centre window to test an approaching gate. Write a
native left wall only while the camera still projects that wall.

An active runway owns the whole view. On `48df22a1e3`, using the
native inset there let DLE_GHZ3_Boss (_inc/DynamicLevelEvents.asm:168-190)
start at $292B in a 426-pixel picture, 53 pixels before $2960.
Both classic games now read the strip origin on the strip and the
native window on the approach. `TestHostedBossGates` exercises that
boundary through a hosted act.

LevEvents_HTZ2_Routine9 (s2.asm:21293-21309) eases the camera up
two pixels from $30E0. The climb reaches the next map block at $3100.
Checking for any exit on `48df22a1e3` kept the camera low even when
the replacement began at $3180. Check the actual ground at the
trigger and the next block edge. The test moves the extended bank
to each side of that edge and checks both vertical bounds.

Route setup assembles each cartridge's first room, runs the first
sprite pass into a private atlas and exercises a private sound driver.
Decoding alone left first-use classes unlinked until the first escape.
A metadata collection in that window pauses gameplay even when the
worker triggered it. This rehearsal discards its world and starts no
gameplay ticks. TestHostedCartridgeHandoff checks isolation and the
delay matrix compares the actual opening pictures with setup disabled.

The first rehearsal used `AudioManager.createSilent()`. That path
suppresses requests before the native mailbox. On `3fc2263ff5` a
metadata collection landed 5.19 seconds into the opening Emerald Hill
fight. The camera correction alone still left one at +4.27 seconds.
The setup now submits the room's music and a ring to an isolated
no-device driver, presenting each packet before the driver is retired.
`TestAudioManagerPresentationModes` checks the ring alternation
and the unchanged live output. The route setup check also holds a
live music gate and a diagnostic observer lease throughout the
rehearsal. Neither changes. It compares the shadow producer,
source factory and driver as well as the logical snapshot.

### Emerald Hill control

The ordinary retry starts with two cartridges already linked. To isolate a
cold first fight, run `TestHostedCartridgeHandoff#emeraldHillStockOpening`
in its own JVM using the same arguments as the cold switch. It boots just
Sonic 2. It arms the same Emerald Hill 2 entry through the normal spawn
owner, loads the act without a host and uses the same inputs, sound drain,
draws, final hit and escape. Use `report_runway_timing.py --stock-opening`
with its console and event logs. Add `--loads 0 5` on a class trace.

On `d5ff752773` the 320-pixel route reached a metadata collection
4.264 seconds into the first fight, a 9.769 ms pause. It lost no periods
during escape or the run to Angel Island. The collection still matters
because a worker cannot run a global safepoint in isolation.

Each of four fresh stock processes, one with class tracing, took 475
ticks to reach the last hit and 247 to release the camera. None collected
metadata between act load and release of the camera. The trace committed
46,400 KiB at the first input and 50,880 KiB five seconds later.
The equivalent hosted trace rose from 58,176 to 60,928 KiB, then
collected at +5.35 s. Of its 370 loads during those five seconds,
187 were named classes, 155 lambdas, 27 method-handle adapters and
one generated concatenation class. Stock loaded 176 of the same 187,
including all fourteen Sonic 2 classes. The eleven differences were
host input, controller, race, step, pose and canvas types. A second
hosted control with the opening tick recorder collected at +3.875 s.
These instrumented launches isolate class loading. Only the exclusive
pairs below measure frame pacing.

Omitting module prelinking cut commitment at the first input to
54,272 KiB but left 61,312 KiB by the end of the test JVM, above
the 60,480 KiB threshold seen in the second hosted control. That
approach also left other bosses unprepared.

Stepping a throwaway runner on a monitor during setup moved 36
named classes but only 256 KiB. We left contact to the playable stop.
Resolving the constructor targets of all the selected cartridges
raised commitment on the classic routes to 60,608–60,672 KiB by
the end of the probe, too close to the observed thresholds.

Both island zone sets populate one stock registry. Registering the
factory lambdas leaves their constructor targets unloaded until the
first spawn. Sonic3kHostedEntry now reads the constructor references
in that one engine class through the JDK class file API. It loads
only local targets, without running static initializers or constructors.
This covers the registered objects without a second list of classes.
It reads no creator code and does not scan the class path. Native
images already have the classes linked. Classic routes do no extra
work. The first setup reads the registry once per class loader.
The package filter deliberately excludes the competition factories
and the engine's shared placeholder. None belong to the campaign
object sets tested here.

In the separate class trace this moved 293 object classes into
setup for the island cartridge. Six had loaded during the short
route or its retry, including the path switcher, spikes and the
collapsing platform. The other 287 were outside the short sample.
The VM committed 62,272 KiB by the first input against a threshold
of 100,800 KiB. It reached 68,608 KiB by +35 s. With full class
and linkage diagnostics enabled, two ticks ran late on this shared
host. The first approach tick wrote 783 linkage log records. This
trace diagnoses class loading and does not measure frame pacing.

On three exclusive two-core repeats, setup took 498, 430 and 467 ms.
No metadata collection or allocation safepoint ran after release. One
JVM collected at 60,800 KiB, 106 ms before play. The other two had
already increased their thresholds. There were no late runway or
approach ticks. One control interval between escape draws lasted
36.42 ms, including 33.39 ms outside the measured render and tick.
The ordinal advanced by one, the pictures differed and no safepoint
overlapped it. The gap remains unattributed. The headless first
draw also exceeds a frame in both stock and hosted cold launches.
It is outside the escape and passage measurements.

### Clock and framing checks

Replaying both captures on `541ce9f8e1` exposed two changing pixels
at X 88–89, Y 34 in the classic view and X 141–142, Y 34 at 426.
Drawing the lower colon tile twice made its shadow and fill overlap.
The retained HUD and the direct draw disagreed on which one won.
Use rows 7–9 of Art_Hud (sonic.asm:4339-4340), Art_Hud
(s2.asm:88564-88566) and ArtUnc_HUDDigits (sonic3k.asm:18241-18243)
in a single tile after the ordinary HUD patterns. `TestRunwayTiming`
compares the complete three-by-three point with the lower colon
dot before and during retention. Until that separate tile is installed,
keep the cell empty. On `48df22a1e3` a HUD without the installation
drew the lower half of the colon instead. `TestHudRenderManager`
checks that the hundredths keep their positions in that case.

The first Angel Island arena also sat against the left edge in ordinary
wide play. The whole 106-pixel margin appeared on the right at 426×240.
AIZMiniboss_WaitForCamera (sonic3k.asm:137321-137336) compares the native
window's origin with $10E0 or $10C0. Cap the last wide scroll at the
projected edge and centre that window while the two native bounds match
AIZMiniboss_LockCameraAndFade (sonic3k.asm:136844-136850). This keeps
both player walls intact and gives 53 pixels on each side. The ordinary
post-fire test is `TestS3kAizMinibossFraming`.

On Angel Island the root disappears before its last effects. Follow
AIZMiniboss_StartDefeat (sonic3k.asm:137862-137873) through
Wait_FadeToLevelMusic (sonic3k.asm:179747-179762). The sign handoff releases results.
In Final Zone the collapsing machine and last puffs own the exit. The interactive
chase that follows can wait indefinitely for player movement.

Reproduce with `TestBossRushCartridges` (hold Right from the hit at
both widths), `TestBossRushIsland` (contact, payoff, HUD and final
sequence), `TestBossRushEncounters` (retry and chain) and
`TestRunwayTiming` (the delay matrix above).

## Wide boss arenas

The live camera limits set the player walls. A fixed room gets
53 + 320 + 53 pixels at 426×240 and 40 + 320 + 40 at 400×224.
Emerald Hill has 80 pixels of travel, so its 400-pixel room
gets 13 pixels per side at 426. The native camera can move inside it
even when the whole room fits. The gate, moving walls and attacks
read that position. The view follows the current walls as they reopen.
A 320-pixel camera, including NATIVE draw mode, skips this projection.
Compare the displayed view, including shake, with the interval from
the left limit to 320 pixels beyond the right limit. Even in a wide
room a pan can leave part of the picture outside one wall. Mask just
that part and clear the opposite edge immediately. Once the whole
view fits, neither edge can retain static from a previous lock.

| Game | Gates checked |
| --- | --- |
| Sonic 1 | Green Hill, Marble, Spring Yard, Star Light and Final Zone. DLE_MZ3_Boss (_inc/DynamicLevelEvents.asm:445-476) starts $10 before the right limit. DLE_FZ_Arena (_inc/DynamicLevelEvents.asm:789-801) stops raising the left limit once it passes $2450. |
| Sonic 2 | The eight zone bosses from Emerald Hill through Metropolis, Silver Sonic and the Death Egg Robot. LevEvents_MTZ3_Routine3 (s2.asm:20536-20553) closes the room $30 ahead of the trigger. LevEvents_DEZ_Routine4 (s2.asm:21732-21743) leaves $C0 of travel. |
| Sonic 3 & Knuckles | Angel Island 2, both acts of Hydrocity, Marble Garden, Carnival Night, IceCap and Launch Base, Flying Battery 1 and Hang Mobile, Sandopolis 1 on defeat, Sandopolis 2, Hidden Palace and Death Egg 1. This covers both routes through Launch Base and its linked fights. The two-pixel pan uses loc_7399E (sonic3k.asm:153488-153501). Marble Garden's ship flies back from outside the room at loc_6C598 (sonic3k.asm:142993-143013). |
| Existing framing | Fire Breath, Mushroom Hill, Lava Reef, Sky Sanctuary and the later Death Egg fights keep their own scrolling, fixed origin or extended artwork. |

Labyrinth is a chase in DLE_LZ3 (_inc/DynamicLevelEvents.asm:225-265).
Scrap Brain 2 drops the floor in DLE_SBZ2_End (_inc/DynamicLevelEvents.asm:737-745).
Wing Fortress and the Flying Battery laser leave an open corridor
in LevEvents_WFZ_Routine5 (s2.asm:20681-20692) and Obj_FBZ2Subboss
(sonic3k.asm:148098-148126). The live Sandopolis 1 fight keeps the right
edge against the pyramid until loc_77364 (sonic3k.asm:158724-158733).
The battleship and Doomsday scroll with the action. Cutscenes, signposts
and hosted supply stops keep their existing cameras.

In Sky Sanctuary, loc_7BA38 (sonic3k.asm:164887-164909) opens the
right wall by $140 and creates the Master Emerald and pan controller.
At 426×240 the approach still covered 11 pixels of overscan. Scanning
for old runway objects when the right wall moved deleted both new
controllers, which do not start at a world position. The camera held
for 255 ticks, then jumped up to 24 pixels a tick. The left wall alone
keeps the runner off the bank. Once it has passed the bank, stop
scanning even when the room opens on the right.

Keep the native six-pixel pan at loc_7C9F6 (sonic3k.asm:166229-166243).
At X $240 a 426-pixel view has already stopped at $1D6, but the owner
still reads $240. loc_7BB20 (sonic3k.asm:164959-164978) moves the
left wall from $100 to $1A0. The resulting 480-pixel room covers both
wide views. At the start of the pan the view still starts at 203 and
the left wall is at 256. The right edge clears immediately. The 53
columns on the left shrink to zero as the camera crosses the wall.
`TestBossRushIsland#restrictTheWholeFinalPair` checks both sides and
the six-pixel native advance. `TestLevelBoundsMaskTransition` checks
every column during the pan, then restores the lock and repeats it.

`TestOrdinaryBossCamera` exercises the following cases outside Boss Rush.
These regressions were reproduced on `add319a7b2`.

- In Sandopolis, loc_56676 (sonic3k.asm:114719-114731) opens the far
  wall to $52C0. During escape loc_7789A and loc_778F2
  (sonic3k.asm:159043-159074) copy the current camera into the left
  limit. Resizing from 424 to 426 released the old projection. Every
  subsequent copy pushed the player and camera 53 pixels right even
  with Left held. Use the origin the active camera clamp consumes.
  Keep reading the native word for the ship's $1A0 escape test.
- A 336-pixel room can leave an eight-pixel offset at 426. Copying the
  next script position straight to the display applied that offset again
  on each read. Launch Base moved six pixels right instead of two left.
  loc_73984 and loc_7399E (sonic3k.asm:153477-153501) install both walls
  at $39F0 first. Preserve all 24 steps from $3A20 before unlocking.
  LBZ2_DeathEggMoveScreen (sonic3k.asm:112111-112142) follows the rider
  at $A0 until the $4390 release. Marble Garden's loc_887DA
  (sonic3k.asm:185113-185120) adds one, copies the result into the left
  wall and compares with $2E00, even if the old maximum is behind it.
  The parked Marble Garden ship keeps its original admission on resize
  and rewind.
- In Flying Battery, loc_5333A and loc_53348
  (sonic3k.asm:109908-109920) wait for both pairs of limits to match.
  A steady 640-pixel view reached $32B8. Resizing during the lift
  produced $3340 at the left and $32B8 at the right. Beyond 592 pixels
  the normal follow point can fall short of the gate at the last legal
  player position. Use the original right limit when the player reaches
  the $128 boundary in Player_LevelBound (sonic3k.asm:23207-23221).
  The regression also stops the view one pixel short and checks both
  sides of that player threshold.

In the first classic captures the support still split Chemical Plant,
Casino Night, Mystic Cave, Oil Ocean and Metropolis during the fight.
The widest part of the sign extends 24 pixels beyond the join. A
centred Star Light lock also exposed 37 pixels of Labyrinth at the
outside edge. Checking the drawn join also caught eight pixels of
the sign in Wing Fortress and 13 hidden behind Spring Yard's left
margin. Avoid depending on a mask while it is fading in. Give
Spring Yard and Star Light a 256-pixel bank each, Oil Ocean and Wing
Fortress a 128-pixel bank each, and the other four two 128-pixel
banks apiece. The camera limits still come from the arena owners
above. Check the published join in each rendered resolution.

Carnival Night's two rooms are 448 pixels wide. A 426-pixel view
still includes 53 pixels left of the native camera when the first
gate closes. The foot of the post remained visible for eight pixels
at first contact. The first gate uses $31E0 at Obj_CNZMiniboss
(sonic3k.asm:144893-144906). The second can start inside the left
wall at $4760 in word_6E476 (sonic3k.asm:145862-145864).
Use the destination's existing lead-in for one complete 128-pixel
bank in each act. The floor marker, trigger and walls stay in place.

Knuckles' Launch Base 1 room spans 512 pixels. Its entrance marker
is $C0 pixels beyond the left wall at word_8CF70
(sonic3k.asm:192636-192638). With a single bank the last two pixels
of the post remained in the picture. Repeat two whole banks. This
also lets a player run back to the left wall without uncovering it.
The shared loader can use the same marker and lead-in at both widths.

In Knuckles' IceCap room the camera stops 43 pixels past the bank
at 426×240. Once the
wall closes and the whole decoration is out of view, the approach
can retire before the defeat starts the palette script at loc_71420
(sonic3k.asm:149954-149962).

`TestBossArenaFraming` walks into ordinary fights.
`TestS3kBossCameraFraming` checks the approach from the right, rewind
and release. Run `TestBossRushCartridges#classicChain` and
`TestBossRushIsland#uninterrupted+wideGateFinishesBeforeTheFirstHit`
with `-Dopenggf.test.trackWidth=426` for the wide preset. The gate cases
and `wideApproachClearsTheBankBeforeTheIceCapDefeat` use 426×240
directly. The hosted checks script contacts. Full fights and native
comparisons remain with the individual act checks.

Add `-Dopenggf.test.trackArenas=true` to record the mask for each
active room. `BossArenaSurvey` allows half the extra width or the
distance from the trigger to the room, whichever is larger, at two
pixels per step after each change of bounds. Metropolis takes 23
steps at 400 pixels to cover its $30 lead. It reports the widest
imbalance and the two visible margins on that frame. Check rooms
that pan or wrap against their own event before treating a margin
as a fault. The fixed-room assertions run with the survey off too.

On 14 December, the combined 426×240 capture with the viewport and
Lava Reef changes covered 113 runner and fight combinations. It
sampled the mask even during camera movement. The first pass on
`add319a7b2` counted every room at least 426 pixels wide as clear
regardless of camera position. Repeating the same 77,909 fight ticks
against the actual picture gave 65,106 views wholly inside the walls
and 9,943 views with independent Giant or Doomsday artwork. All were
clear. The remaining 2,860 clipped exactly the overhanging columns.
The camera and limits agreed across all 133,469 fight frames. All
2,505 second Mecha Sonic fight ticks were clear. The trigger image
previously had 213 pixels of static on the left. The first fight still
needs 53 pixels per side. The settled fixed and short-travel samples
were centred to within a pixel.

The first visual pass alone missed the foot of the sign. The classic
route now checks the join after rendering each resolution. At each
new approach it also checks the complete source block, its upper
art and the floor sensors across both seams. These checks passed
on the 14 classic and combined route cases before the wider sweep.

The timing probe also needs the native camera. Silver Sonic spawns
at $348 in LevEvents_DEZ_Routine1 (s2.asm:21698-21710). The lock
at $224 in loc_397BA (s2.asm:77671-77680) puts him at native
X 292. The wide preset shows him at X 332. Reading the leftmost
320 pixels skipped his landing at loc_39830 (s2.asm:77717-77722)
and waited for him to move left. In the first wide trial the probe
reported contact at +710. Using the native window found him at
+356 and the hit reduced his health at the original X. Check the
landing position in both the ordinary and the paced handoff test.

In three sets of six cold pairs on `2af76949d0`, two wide Green Hill
departures into Silver Sonic took 22.22 and 21.02 ms on the first
runway tick. Frame CPU was 5.99 and 7.68 ms. The longest section changed
from terrain to HUD. Neither overlapped a safepoint. The JFR replay had
no frame-thread monitor, file, socket or park event of 1 ms or more
on the runway. Three further replays without JFR took 7.46–7.88 ms.
The original two ticks had no scheduler samples, so the source of their
off-CPU time remains unknown.

The first redraw did walk the same chunks once per repeat. In
`TestRunwayForegroundStrip` a 2,048-pixel Emerald Hill strip required
16,384 lookups for both 128- and 256-pixel banks. In a flat foreground,
copy tile rows from one period to the left only if that whole cell
was refreshed in this pass and both live block lookups still match
the strip. A consecutive copy already verified its own destination
so it can supply the next repeat without a second lookup. Recheck the
source after any gap, partial cell or live edit. The test limits lookups
to one period plus one per cell, compares a changed block and its next
repeat with a fresh build, and checks the original image after rewind.

## Pit stop cadence, 15 December

Owner ruling (Farrell, 2026-12-15): Boss Rush should not offer a pit
stop (a staged rest room with native monitors and a paused clock) after
every boss. The default is every few bosses.

### Ruleset setting and cadence rule

Setup adds a **Pit stops** setting directly above **Rest stop supplies**
with four values:

| Setting | Code | Cadence |
| --- | --- | --- |
| Every boss | (unsuffixed) | After every boss except the final boss |
| Every 2nd boss | `-p2` | After every 2nd boss, plus right before the final boss |
| Every 3rd boss *(default)* | `-p3` | After every 3rd boss, plus right before the final boss |
| Off | `-p0` | Never |

For a route of $N$ encounters indexed $0 \dots N - 1$, a pit stop is due
after defeating encounter $i$ (moving to $i + 1$) if and only if:

- the setting is not `Off`,
- $0 \le i < N - 1$ (never after the final boss), and
- $i + 1 = N - 1$ (right before the final boss) **or** $(i + 1) \bmod k = 0$
  for cadence $k \in \{1, 2, 3\}$.

Because each boss transition evaluates a single boolean, when the cadence
and the before-final rule coincide (such as a 2-boss run on `Every boss`,
a 3-boss run on `Every 2nd boss`, a 4-boss run on `Every 3rd boss`, or the
7-, 31- and 49-boss routes), the before-final stop never doubles up with a
cadence stop.

### Direct joins, supplies and records

When no pit stop is due, `BossRushRun` skips opening a stop room and lets
the runner travel directly from the outgoing runway (or live linked
corridor) into the next arena. The engine still suspends `RaceClock` on
`startRunway` / `startLinkedApproach`, publishes the prepared destination
at the same departure opportunity as a run with a stop, and resumes
the fight clock on the next native arena trigger.

Existing supply rules (**Restock** / **Shared stock**, shield choices and
native monitor breaks) are unchanged except where stops occur. **Shared
stock** carries across skipped transitions and counts only stops that
actually appear. **Carry into Final Boss** still applies once on entry to
the final boss or linked final pair regardless of whether a pit stop opens.

In setup, **Rest stop supplies** sits indented beneath **Pit stops** and
dims while **Pit stops** is `Off` (remaining editable). Nine setup rows
fit above the footer at 320×224 using an 18-pixel row pitch. Local record
fingerprints preserve the unsuffixed key for `Every boss`, append
`-p2`, `-p3` or `-p0` for the other values, and use a fixed `none`
supplies token when `Pit stops` is `Off` so `Restock` and `Shared stock`
share the same record, staying within scene storage's 64-character
filename limit (worst case 63 characters for Knuckles S3K with `BIGARM`).

## Earlier handoff prototype

The following record describes the first prototype on the handoff branch.
Its visual dissolve, install-only benchmark and publication target were
superseded by the continuous approach and whole-frame checks above.

The implementation owner is the Boss Rush task branch author. The first
checkpoint is the paired handoff spike. No catalogue is qualified by this plan
alone. Budget roughly 3–5 hours for the handoff and 10–16 hours for the
remaining layers and verification, subject to the stop conditions above.

### Paired handoff spike

On develop `dde70d41c0`, `TestHostedCartridgeHandoff` drives solo Sonic at
320 × 224 through Green Hill 3 → Emerald Hill 2 and Emerald Hill 2 → Angel
Island's first boss. Each source receives the final hit through its attack
callback. The test waits for the escape to release the camera. It blocks and
replaces a worker request, rejects a mismatched reservation, and drives the
new world to a visible, attackable boss and a retry. A separate case leaves
after reservation and checks that a failed destination ends only its owner.

Moving the player after a normal level start left undrawn rectangles in
Green Hill. The test now arms the positioned spawn before loading the level,
as the launcher does. This gives the first background draw its actual camera
and restores the full mountain and hill rows. See Draw_GHZ_BG
(_inc/Level Drawing (REV01).asm:933-955).

The incoming world starts its own scroll clock. Reusing the source frame
counter changed 771 Emerald Hill pixels and 7,325 Angel Island pixels on
the first background. The final preview now matches the live background
byte for byte in RGB. The entire retained terrain also matches at install,
and its GL texture is released at the end of the 22-frame dissolve.
Sonic 3 & Knuckles keeps the plain shield mappings but has no plain shield
art. The private copy of the source sheet uses the nearest colours on the
target player palette. No palette entries are replaced.

The level worker builds the stock module under the launcher's deterministic
patch policy, with an unpublished world, team, ROM view, level, object art,
scroll provider and sound driver. The frame thread installs the matching
source through its normal audio transaction and owns all GL work. The driver
mix sends one continuous packet to the same sink. The capture tap received
800 stereo frames at 48 kHz on every tick and non-zero audio throughout the
dissolve. `TestAudioPresentationProducer` checks the gain ramp with opposite
input signals and verifies disposal of the outgoing driver.

### First change of game in a fresh JVM

The original switch cost 32–48 ms on this host. Building only the decoded
level still left module and driver linking, object and event setup, history
allocation and terrain uploads for the install frame. A further slow frame
came from looking up the diagnostic ROM identity at the first level event.
Prepare now builds those owners, binds the ROM identity and fills private
pattern and plane data. The GL owner stages the textures over preceding
runway ticks. Installation consumes the matching world once.

Run each method alone in a fresh fork. Use
`greenHillToEmeraldHill` for the other direction tested here. The timed
mode lets the player keep running during preparation. It checks two frames
on either side as well as the switch, from gameplay through PCM and EGL
completion. Readback and PNG encoding are outside the timed section. This
is an opt-in benchmark because unrelated GPU work affects the result.

```sh
unset DISPLAY WAYLAND_DISPLAY
agent-run --cores 3 --mem 3G --vram 128M --gpu-exclusive --est 30s --java-cores \
  --label openggf-boss-rush-cold -- python3 tools/testing/maven_queue.py \
  --no-agent-run -Dmse=off -Dopenggf.headless.gl=surfaceless-egl \
  -Dtest=TestHostedCartridgeHandoff#emeraldHillToAngelIsland \
  -Dopenggf.test.coldHandoff=true -Dsurefire.forkCount=1 -Dsurefire.reuseForks=false test
```

| First transition | Install frame including drawing (ms) | Longest adjacent frame (ms) | Missed 60 Hz frames |
| --- | --- | --- | --- |
| Emerald Hill → Angel Island | 9.26, 8.26, 8.21 | 13.44 | 0 |
| Green Hill → Emerald Hill | 11.02, 11.20 | 7.24 | 0 |

The five isolated forks produced 25 distinct adjacent pictures within the
16.67 ms budget. The step alone took 4.90–7.63 ms. Including EGL,
all five switches exceeded the 8 ms stretch target. In an earlier
unreserved run with concurrent GPU work, even the outgoing picture took
over 21 ms, the switch took 62.70 ms (52.54 ms in EGL) and a subsequent
draw exceeded 113 ms. Keep the GPU reservation when comparing results.
These measurements qualify the two routes on this host only.

### Source ownership and disabled sound

On `91ade21e3c`, the ROM-free main suite found one failure among 18,761
tests (501 skipped). The shared-fetch guard expected the ordinary factory call
in `LevelManager`. All 14 cases in `TestGameDataSourceSharedFetches` passed on
develop `dde70d41c0`. The fix keeps the world source and ordinary factory
together. Only the prepared path retrieves the private game and verifies
both module and data-source identity. The guard is unchanged.

The bundled scene also exposed an output case the timing probe missed.
Without a bound device the old and new producers have separate no-device
sinks. Requiring object identity for those sinks stopped the first switch.
The mix now accepts them at matching sample and frame rates, keeps the
single-sink requirement for devices, and exercises the mixed PCM packet
through the capture tap. The focused ROM and EGL rerun passed 359 checks
with no skips, including the shared-fetch and signature guards.

The corrected ROM-free run with the develop project properties passed
18,762 main tests (501 skipped), 767 guards and 13 catalogue tests.
The independent queue tooling selection passed 15 tests. A second
reserved cold pair took 14.49 ms for Emerald Hill to Angel Island and
13.02 ms for Green Hill to Emerald Hill. The longest adjacent frame took
15.80 ms. All ten pictures stayed within the budget and each differed
from its neighbour. The first hosted GitHub run failed at Maven bootstrap
before tests, independently of the local shared-fetch failure.
