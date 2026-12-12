# Boss Rush across three cartridges

Implementation plan for 12 December 2026, based on develop `dde70d41c0` and
[the Boss Rush design](2026-12-06-boss-rush-design.md), especially sections 2, 6 and 9.

## What the player sees

Pick any non-empty subset of Sonic 1, Sonic 2 and Sonic 3 & Knuckles that is
available locally. A single hosted run owns the fight clock, rest card, supplies,
lives, retries, splits, results and records. Finish a fight, run on its ground
while the next background appears, then run into the new arena. The clock stays
stopped from the killing hit or native resolution until the next native trigger.
Only the first launch, death recovery and exit may use the scene fade.

## Implementation order and stop conditions

1. **Switch games first.** Exercise Emerald Hill into Angel Island and Green Hill
   into Emerald Hill with the real run host, stock modules, ROM-backed level
   builds, player, level events, renderer and synthesiser. Queue a detached
   destination while the source is live. No worker may publish to current
   services or touch GL. Keep running until the complete matching destination
   is ready. At one frame boundary publish the new module, gameplay owners,
   player, palette, patterns, scroll and music, retaining the host, camera
   alignment, movement, rings and shield. Keep the old background and outgoing
   audio only for the dissolve and mix. Exercise cancellation, retry and teardown.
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

## Review stack

Each branch targets develop and includes the preceding changes. Review the
increment over the previous tip. Leave merging to the reviewer.

| Layer | Change | Evidence |
| --- | --- | --- |
| 1 | Prepared cross-game encounter handoff, frame publication, audio mix and runway rendering | Both cross-game spikes, stale work, teardown, sound and EGL frames |
| 2 | Sonic 1 prepared loader and runways, Sonic 1 and remaining Sonic 2 encounters including linked finales | Load parity, cold/retry/advance and in-game transitions |
| 3 | Sonic 3 & Knuckles entries from Angel Island through Launch Base, including act reloads and route restrictions | Native triggers, defeat signals, reload and runway frames |
| 4 | Mushroom Hill through Doomsday, special resolutions and final supply rules | Finale, retry, ring floor and exit tests |
| 5 | Bundled selection, complete runs, presentation and records | Scope matrix, rest, splits, results, full chain and integrated suite |

Use the queue with at most two forks. Run focused behavioural checks and the
repository's audio, GL, sprite priority, facing and Sonic 3 & Knuckles guards
for each layer. Run `python3 tools/testing/maven_queue.py --suite all --forks 2`
on the final head. Attribute failures against the same selection on the base.
Capture on surfaceless EGL with both display variables absent. Check the
approach, runway, background blend, install, dissolve and arena for lag, old
sprites, wrong palettes, scroll jumps and missing art. Attach representative
frames to the relevant review. Scope is the three cartridges only.

## Working record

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
  -Dopenggf.test.coldHandoff=true -DforkCount=1 -DreuseForks=false test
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

## Source ownership and disabled sound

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
