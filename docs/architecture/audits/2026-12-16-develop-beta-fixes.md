# December 25 beta follow-up

The December 25 client beta is going ahead. I found no movement
differences on the paired player samples. That result covers the
states and inputs described [below](#what-the-recordings-establish).
It can miss a failure on a different path, an ordinary start or a
later update that uses a different object or random value.

The [random state comparison](#a-matching-player-can-leave-different-random-state)
caught changes to later attacks and debris. Rewind exposed other
problems. The [Oil Ocean launcher](#oil-ocean-launcher-contact)
could move Sonic twice per update. A [Sonic CD restore](#the-wider-cd-recording-check)
could lose a platform or the results tally needed to leave an act.

The [initial audit](2026-12-15-develop-release-readiness.md) records
the earlier failures. The [change list](#changes-by-area) separates
landed fixes from review branches.

## What needs attention first

1. **Protect progress and preferences.** The three
   [failed-read corrections](#an-interrupted-read-can-look-like-a-new-installation)
   have landed. Check the [native upgrade](#updating-the-native-installation)
   as well. [#875](https://github.com/OpenGGF/OpenGGF/pull/875) keeps
   extraction from overwriting a player's preferences before first launch.
2. **Exercise ordinary routes.** The [Hydrocity pilot](#when-the-release-route-passed-and-then-broke)
   passed after the route stopped depending on a second conveyor
   catch. [Tails's Mushroom Hill route](#mushroom-hill-on-two-clocks)
   needed a different pulley approach to pass on both clocks. Keep
   ordinary starts as separate tests.
3. **Check the release builds.** Repeat the upgrade, controller,
   window and sound checks on the final installations. Check both
   [Java downloads](#both-java-downloads). One build succeeded with
   a mod missing from the archive. Compare the
   exported creator kit with the published contract. Rehearse
   [multiplayer](#public-multiplayer) with the intended service
   before announcing its availability.

At the 17 December check, GitHub `develop` at `90fe1e5b0a` contained
134 of the 136 reviewed changes below. Forgejo `develop` pointed
to `a861a01ac7`, 223 commits behind. Use the
[publication guide](../../project/release-publishing.md) to verify
the destination. All local combinations in this report were rehearsals.
None published a build, updated master or created a tag.

## What the recordings establish

The stock sweep after #819 passed all 442 installed recordings.
Before that change the stock sweep passed 435. The seven failures
involved standalone lock-on special stages. Retaining lock-on identity
in the earlier diagnostic explained the difference. The new reader
also recognises the producer's solo character labels on entry. The
carried state rules remain in the
[entry contract](../designs/2026-11-03-segment-carried-run-state.md).
Only an authorised standalone entry can import that state. An ongoing
run keeps the state it produced.

On the local combinations `6449a3b9e5` and `dc251983a8`, the queued
`--suite trace-torture --forks 2 --fill-missing` sweep passed all
442 recordings. Of 3,275,269 comparisons, 5,369 cover presentation.
A separate observer compared live actors from the 323 gameplay
cartridge segments against the recorded values. Its counts include
the second player when present and repeated states. The ten fields
were centre X and Y, both fractions, X and Y velocity, ground speed,
angle, airborne and rolling. Angle is one byte. Routine and status
were checked separately.

| Start | Lead samples | Partner samples | Differences in motion, routine or status |
| --- | ---: | ---: | ---: |
| Recorded suite | 2,809,532 | 1,295,752 | 0 |
| 263 independent cartridge starts | 1,858,191 | 578,099 | 0 |

Do not add the two rows together. The independent starts repeat much of
the same play. Empty slots, S1 demos, CD, special stages and presentation
rows are outside those movement counts. The separate observations of
[continuous play](#a-run-through-the-handoffs) cover the gap between
fresh starts and an actual campaign.

I repeated the sweep on GitHub `develop` at `4a6ca7f965` with the
observer installed. All 442 recordings passed again. The main
selection ran 1,046 tests with eight skips. The 54 additions ran
without skips. The skips were three CD cases, a baseline check and
four performance cases. The recording report had no empty, incomplete
or structural-only results. The cartridge movement digest and the
separate CD digest matched the earlier combination.

I checked the release fixes together on 17 December. This local
build used GitHub `develop` at `6415a8ff9f`, the changes in
[#924](https://github.com/OpenGGF/OpenGGF/pull/924) through
[#930](https://github.com/OpenGGF/OpenGGF/pull/930) and the
[ride correction](https://github.com/OpenGGF/OpenGGF/pull/932). The replay
checks passed all 442 recordings again. The instrumented sweep ran
1,052 cases with eight skips and all 54 additional cases. The two
cartridge player counts for the recorded suite and the movement
digest were unchanged. The separate [disc comparison](#sonic-cd)
caught a difference in how the observer read a past contact.

I also repeated the 263 independent starts. The reader rejected
the earlier digest. [#849](https://github.com/OpenGGF/OpenGGF/pull/849)
added the last active update before leaving 33 bonus stages. I
checked the departure mode and counter advance in the recordings.
There were 12 Pachinko, 11 slot machine and 10 Gumball exits.
They added 33 lead and three partner samples. Selecting the earlier
rows reproduced the earlier hash exactly. All 1,858,224 lead and
578,102 partner samples agreed on motion, routine, status, animation
and mapping frame with the extra updates included.

Across the 1,862,186 rows common to these starts and the group
run, the only changing player field was the number of the supporting
slot. It changed on 479 lead and 23 partner samples across nine
recordings. A slot number can move when a fresh start has different
objects in memory. The [Mushroom Hill example](#a-matching-player-can-leave-different-random-state)
shows why this is worth checking even when the player stays on the
same surface.

### A matching player can leave different random state

I paired the shared S3K seed from the auxiliary recording with the
engine after its update. On `4a6ca7f965` all 198 recordings with
eligible observations supplied a seed for every paired row. Of
1,839,033 pairs, 164,324 differed across 57 recordings. In 19 of
those recordings there were only 143 differences altogether. Eight
Lava Reef recordings accounted for 106,501. These counts group the
recordings by directory. Some recordings include a handoff into a
different stage.

One missed draw can leave the seeds out of step for thousands of updates.
I also compared the distance between adjacent seeds on each side,
using up to 128 applications of `Random_Number`
(sonic3k.asm:3024-3041). Of 1,837,037 adjacent pairs of observations,
3,282 showed a different number of steps. In 16 more cases neither
transition resolved. A direct assignment, including a reseed, can
produce that result. A recording gap ends a comparison. It says
nothing about whether the two states recovered.

I found 447 stretches of unequal seeds. In 297 cases a single
difference had equal seeds immediately before and after it. In 303
cases, including those 297, the next row agreed. The other 144
ended at a gap or the end of the comparison.

On the combined build the same 1,839,033 pairs yielded **163**
different seeds across 23 recordings. No recording had more
differences than before. The step counts differed on 171 adjacent
pairs. There were still 16 unrecognised transitions. Of the 66
stretches with unequal seeds, 62 lasted one row with matching
neighbours. All four others occurred on the Angel Island approach
to Hydrocity. We cannot see draws between observations that have
identical starting and ending values.

| Recording group | Pairs | Different seeds | Recordings with differences |
| --- | ---: | ---: | ---: |
| Angel Island to Hydrocity | 20,463 | 119 | 1 of 1 |
| Slot machine | 22,601 | 25 | 8 of 11 |
| Other stages and bonuses | 1,795,969 | 19 | 14 of 186 |

I replayed the 14 recordings in the last group individually and
recorded the Java call sites. All 366,091 observed seeds agreed
with the combined run. In each of the 19 cases I checked both
intervals, from the last equal seed through the difference and
back to agreement. The 38 lists of live calls each account for
the change between observations.

- Eleven involved the animal released by a defeated enemy. Eight
  initialised one update earlier in the engine and three later.
  `loc_1E5F6` (sonic3k.asm:42215-42222) asks for the first free
  object slot. The animal chooses its art on its own turn at
  `loc_2C924` (sonic3k.asm:61089-61095). At row 25,383 in
  `fbz_completerun` the cartridge animal in slot 24 had already
  reached routine 2. The engine made that call on the next turn.
- Seven involved bubbles, three in Hydrocity and four in Carnival
  Night. Each new bubble chooses its angle at `loc_2F996`
  (sonic3k.asm:64523-64528). At Carnival Night row 18,930 all
  four cartridge bubbles were still in routine 0. The engine ran
  one bubble on the same update as the balloon's four calls.
- In the Sonic and Tails Launch Base recording at row 31,102,
  the cartridge made three calls and the engine made two. The
  engine ran two explosion controllers, then a falling fragment
  on the next update. The cartridge already had the fragment in
  slot 26 at `MoveChkDel`. Its setup at `loc_72E54`
  (sonic3k.asm:152438-152454) chooses its frame and X position.

The caller list describes the engine. For the cartridge I checked
the observed seeds, slots and routines against the disassembly.
A matched seed on the next update does not put a bubble back where
it should have been on the preceding update.

The only player field that differed between those individual starts
and the combined run was the supporting slot for Tails in Mushroom
Hill. On rows 273 through 283 of `mhz_2` he stood on the same
button at (1,018, 1,664). In the individual start, the Knuckles
cutscene actor at (905, 1,452) took slot 8 on row 129. The button
took slot 9. Knuckles retired on his first turn and the button
allocated its door in slot 8. In the continuous run and on the
cartridge the button was in slot 8. I left these raw readings
intact. Movement agreed on all 4,729 sampled rows.

On the preceding visit `mhz`, slot 12 held the Knuckles actor
from row 190. It switched to deletion on 907 and was empty on
908. `loc_62D70` (sonic3k.asm:130050-130062) records the restart
and schedules that deletion. The return after the special stage
has `respawn_table_keep` set. The independent entry can reconstruct
some spent placements from the earlier recording. It does not
reconstruct this one. `Obj_MHZ1CutsceneKnuckles`
(sonic3k.asm:129966-129972) checks the saved checkpoint once the
actor gets its turn. By then the button already has a slot.

I tried changing the door allocation alone in a disposable build.
`Obj_MHZ1CutsceneButton` (sonic3k.asm:130112-130117) calls
`CreateChild6_Simple` (sonic3k.asm:177210-177217), which searches
after the button. With that rule the door took slot 10. The
button stayed in slot 9 and another 12 interaction readings
changed, starting at 813. Movement and random values were
unchanged. I left this adjustment out. Recheck the carried
placement and child order together before changing that route.

The correction belongs to the object that did or did not run.
A capsule animal selected from its subtype needs no random value.
An explosion needs one only if the game first finds a slot for it.
Adding a compensating draw to the next object can match a seed and
still send the wrong animal or debris across the player's path.
The reader never supplies a value to gameplay.

The long Angel Island recording has a separate clock difference.
`Obj_EndSignFall` (sonic3k.asm:176240-176245) tries to create a sparkle
when the low two bits of the interrupt counter are zero.
`loc_839B8` (sonic3k.asm:176389-176394) draws its random offset.
From rows 7,971 through 8,155 in `aiz1_to_hcz_fullrun`, the cartridge
drew 42 times and the engine 41 times. Every observed draw followed
its own clock. The engine counter was 19 ahead. The clocks selected
different turns around the interrupted updates at 8,032 and 8,135.
The seeds agreed again at 8,136 and after the last sparkle at 8,152.

The difference already exists on entering the level. The recording's
counter stays put on rows 23 through 40 and 287 through 288, and
advances twice on row 41. Its first hardware work event is at 358.
There is no earlier event authorising a change to the live interrupt
count. Copying the observed counter or moving the sparkle would hide
the cause. [#881](https://github.com/OpenGGF/OpenGGF/pull/881)
keeps the level counter initialised by a fresh load when the replay
starts in an earlier mode. That counter and the interrupt clock
measure different things.

One timing difference resolves before the next player interaction.
In 11 slot-machine recordings there were 25 differences in 22,601
pairs. In all 25, the cartridge advanced once, then the engine advanced
once on the next row. Both seeds agreed immediately before and after
each pair of rows, including the last sample of every recording.
The cartridge picks reel targets at the end of the loop
(`loc_4C4F8`, sonic3k.asm:99766-99785). The runtime runs that work
at the start of the next update, before the cage and reward objects,
with the previous tail's interrupt count. These observations alone
do not show a different prize.

The Lava Reef recordings exposed two other patterns.

- In the Knuckles run through the first act, the cartridge took 160
  draws across comparable intervals and the engine took four. Each
  of the 39 bursts from row 528 through 948 produced four chips.
  The four draws per burst account for the entire deficit. The
  rolling and grinding boulders call a different routine that can
  produce one chip at a time. A fix to those boulders alone cannot
  correct the crusher.
- In the eight recordings, I followed 178 Fireworm flames from the
  appearance of `loc_8F95C` in a slot to the deletion routine. Of
  these, 145 reached the first callback. I counted turns by changes
  in the level clock, allowing a final callback on a turn that
  installed deletion. At 133 of these callbacks the engine drew
  once on turn 12 after creation and the cartridge drew once on
  turn 13, with no other draws on either turn. The other 12 have
  overlapping draws. At Tails's row 4807, the head and all four
  flames switched to deletion. They vacated their slots at 4808.
  The remaining body pieces became harmless debris.

### Following the first changed object

I replayed the affected recordings again after each correction. Some
checks used several changes together. The sample counts below overlap
the earlier sweep and each other.

- **Lava Reef.** A boulder's edge can still be on screen after its
  centre disappears. The game checks the previous drawing pass
  before it can throw a chip. A crusher piece, on the other hand,
  emits two children, and each draws on its own turn. The crusher's
  explosion controller starts as soon as it gets its slot.
  [#894](https://github.com/OpenGGF/OpenGGF/pull/894) covers the
  boulders and crusher. [#892](https://github.com/OpenGGF/OpenGGF/pull/892)
  gives a new Fireworm flame its initial frame before moving its
  animation on. Together these matched all 125,300 seeds in the eight
  recordings, including the 106,501 that differed earlier. The
  125,300 lead and 77,430 partner movement samples also agreed.
- **Hydrocity.** A missing rocket can change an act transition more
  than a thousand updates later. The team recording needs four
  rockets, four exhausts and an engine. The engine and exhausts
  leave while the rockets are still falling. At row 5,678 those
  holes put the controller in slot 17. With only four touch objects
  it had ended up in slot 56. Each bubble needs a slot after that
  controller. [#893](https://github.com/OpenGGF/OpenGGF/pull/893)
  recovered the five missed draws out of 48 between 6,784 and 6,832.
  At the end of the next act the killing hit closes collision but
  the boss finishes moving. [#888](https://github.com/OpenGGF/OpenGGF/pull/888)
  checks the 64 updates to release the ship, 27 to ignite the flame
  and 257 to leave, matching 30,280 through 30,628.
- **Carnival Night.** The spinning top contacts the miniboss after
  the boss has taken its turn. The hit lands on the next turn in
  all 18 examples checked for [#891](https://github.com/OpenGGF/OpenGGF/pull/891).
  In Act 2 the escape starts when the machine breaks up. Waiting
  for the capsule costs 120 turns and takes 40 extra random numbers.
  [#887](https://github.com/OpenGGF/OpenGGF/pull/887) also exercises
  the ship, explosion controller and camera after a rewind.
- **Death Egg.** The search for a target counted a guard which
  was still waiting off screen. That changed which bird reached
  the next guard. In the Tails recording the bird in slot 104 takes
  the target at 4,337 and destroys it at 4,407. Of 7,618 nearby
  bird positions, 1,085 differed before [#884](https://github.com/OpenGGF/OpenGGF/pull/884)
  and none afterwards. That check cannot see birds outside the
  recording's range. The sinking core has a separate problem.
  Its explosions need the core's moving position. The check with
  [#879](https://github.com/OpenGGF/OpenGGF/pull/879) and the
  correction to keep explosions alive off screen matched all
  16,622 seeds in three ending recordings.
- **Marble Garden.** The five recordings in
  [#895](https://github.com/OpenGGF/OpenGGF/pull/895) include
  the Knuckles route. The drill, its fragments and the escape ship
  stop using their slots at different times. In the team recording
  the capsule takes slot 8. Knuckles sees it in slot 6. On the
  floating capsules, [#896](https://github.com/OpenGGF/OpenGGF/pull/896)
  gives the button its own turn. The body responds to a press on its
  next turn. The nine animals take their direction from their position
  and their appearance from their subtype. Only the explosion
  controller needs a random value and only when it finds a slot.

- **Launch Base.** When the floor settles, three objects start
  changing the camera bounds. Updating the bounds in the stage
  event left those slots free. In the Knuckles Act 2 recording,
  that let three explosions start where only one should fit.
  The seeds disagreed on 248 of 6,291 paired updates, from
  6,041 through 6,288. Running the three objects in the floor's
  own pass ([#908](https://github.com/OpenGGF/OpenGGF/pull/908),
  `loc_74DA4` at sonic3k.asm:155271-155284) cleared all 248.
  A separate power-on capture agreed on all 441 frames from 5,859
  through 6,299 around the ending.

### Which Launch Base slots differ

The same Knuckles recording has 749 full slot reports. Three are
holds. I compared occupancy in slots 4 through 92 on the other 746.
This check can miss two different occupants using the same slot.
It complements the player, random state and position comparisons.

| Cumulative changes in the local experiment | Reports with at least one different slot |
| --- | ---: |
| Before the camera change | 309 |
| Three camera workers | 30 |
| Keep the nine departing animals until their next dispatch | 22 |
| Keep the dormant boss until its arena opens or its X leaves range | 5 |

I ran these comparisons on the earlier instrumented `a64fb9a5ed`
checkout with selected current classes compiled over it. The workers
and the [animal deletion](https://github.com/OpenGGF/OpenGGF/pull/909)
had separate replay runs on `2039e832fe`. The five remaining rows
are samples, so they cannot bound the number of differences between
reports.

The waiting boss at `$3B00,$5F8` could overwrite a palette line and
enable collision before its first turn, then disappear when the
camera was at `$3900,$40C`. The camera window determines when to
start the boss. The coarser horizontal test determines when to discard
it. The corrected instance kept slot 6 while dormant without changing
the palette or spawning its children. A full restore with the boss
placed from the layout also exercised admission a second time.

On rows 594, 1,252, 1,454, 5,218 and 5,223 the cartridge still
held `Delete_Current_Sprite` while the engine had already freed
the slot. The previous occupants include Ribot's children, the
first boss's orbiting part, ship and head, and falling debris.
I found no effect on paired movement or random state in this run.

### Other allocation checks

The first random check in Mushroom Hill still runs when later slots
are full. A pollen particle needs a free slot before it can take
its own draw. Four pressure cases failed before
[#880](https://github.com/OpenGGF/OpenGGF/pull/880). The seven cases
now pass. [#890](https://github.com/OpenGGF/OpenGGF/pull/890)
corrects a different problem in Hidden Palace. The crane's first
sparkle moves on creation. All 45 scatter draws in the three
recordings matched once that turn was included.

I checked the capsule animals on the same 198 recordings. Of
239,494 recorded observations, 239,458 had a live sample at that
time. The animal's subtype and position matched in the same slot
on 202,100 observations and in a different slot on another 34,052.
There were 3,306 unmatched observations, all in Carnival Night.
On the earlier run 90,014 were unmatched. This counts only children
visible in the recorded object list. It cannot certify everything
else in the object table.

I checked the direction of the next hop in Carnival Night. On the
team run, four animals turned right on the cartridge and left in
the engine. The first difference follows contact at row 35,153.
On the Knuckles route the six differing turns went the other way.
The first followed contact at row 10,222. I required matching
positions at the bottom of the bounce, a descent before and a rise
after, and a two-pixel horizontal step in both runs.

The boss sets `_unkFAA8` before creating the capsule at
`loc_6E6E4` (sonic3k.asm:146084-146099). The Knuckles event
creates its capsule before `loc_521BE` without that write
(sonic3k.asm:107980-107994). At `loc_86854` (sonic3k.asm:181923-181940)
a clear byte sends the animal left. A set byte lets it turn towards
the nearer player. The engine consults the flag that starts results
instead. I found no change to either player in these recordings.
This accounts for the observed turns. It does not explain every
unmatched animal sample.

### What a movement match covers

At `dc251983a8` all 4,105,284 actor samples also agreed on the
animation and mapping frame. This does not check the rendered pixels.
The recorded ground mode is calculated from the angle and airborne
flag. The three native cartridge writers at `f2ef27b285` emit zero
in the air. Otherwise they add 32 to the angle, wrap to one byte
and take the upper two bits. Recomputing that expression from live values
matched the label for every actor.

The cached collision direction in the engine differed from that label
36,355 times. It is a different measurement. For example, 8,777
observations fall on the asymmetric boundaries at angles `$20` and
`$A0`. Inverted gravity also changes the direction used for a probe.
The [collision rules](../../../src/main/java/com/openggf/physics/CollisionSystem.java)
and the [comparison](../../../src/main/java/com/openggf/trace/TraceBinder.java)
serve different purposes. Keep the count visible. The recordings
cannot prove the internal direction of every collision query.

### What the original cartridge rows contain

For an independent check at `2e18695232`, I read the compressed CSV
files directly. I compared each of the 17 actor fields with the value
the replay reader supplied and with the engine at the same physical
row. Each row counted once across overlapping visits.

| Recordings | Original rows | Observed by the gameplay comparison | Outside the comparison |
| --- | ---: | ---: | ---: |
| S1 | 387,433 | 383,518 | 3,915 |
| S2 | 388,191 | 387,662 | 529 |
| Lock-on S2 | 203,324 | 203,281 | 43 |
| S3K | 1,861,709 | 1,839,033 | 22,676 |
| **Total** | **2,840,657** | **2,813,494** | **27,163** |

Of those 27,163 rows, 27,057 repeated the previous gameplay counter.
The other 106 are the initial sample, 104 counter advances and the reset
in the prefix of `aiz1_to_hcz_fullrun`. The recorder reports the save
screen at row 0, loading at 202 and level mode at 289. The first gameplay
comparison is row 290. See `GameMode_SaveScreen` and `GameMode_Level`
(sonic3k.asm:466,450). The 3,962 S1 rows with no live lead are **inside**
the observed column and excluded from the paired motion total.

I found six rows where the replay's expected player data differed from
the original file. All six are in Hidden Palace. I checked the
`partial_object_pass` event, adjacent row numbers, equality of the
gameplay counters and the return address inside `sub_246DA`
(sonic3k.asm:49570-49811). On each, the expected actor fields matched
the original *completion* of that update exactly.

| Recording | Interrupted rows | Affected actors |
| --- | --- | --- |
| Sonic and Tails, `hpz` | 7,252 and 7,254 | Sonic on both, Tails on the second |
| Sonic and Tails, `hpz_2` | 2,082 and 2,084 | Sonic |
| Solo Tails, `hpz_2` | 3,949 and 3,951 | Tails |

For example, at 7,254 the recording shows Tails falling at Y 1,046.
At 7,255 he has landed at 1,047 and has zero vertical speed. The counter
is still `$1C3C`. The engine matched the landing. Comparing it to the
mid-update sample would report the wrong floor height, motion and
animation. The [trace reader](../../../src/main/java/com/openggf/trace/TraceData.java)
checks the recorded pairing before using it in the comparison.
No player values from either row go into gameplay.

### The eight S1 credits demos

I measured these separately on `202c0b54d0`. The engine matched
movement, routine, status, animation, mapping frame, rings and both
counters on **4,273** of the 4,303 original rows. Of those paired
rows, 3,900 had a different interaction slot with the standing bit
clear. The 33 ground-mode differences followed the same angle rule
as the regular stages. No row with a standing player had a different
slot.

The comparison ends at the smaller of the recording length and
the demo timer. In `Level_Demo` (sonic.asm:2935-2944) the normal
timer is 540 updates. Labyrinth gets 510. This leaves 28 recorded
rows at the end of Labyrinth and two at the end of Scrap Brain
Act 1 outside the check. I did not count those as matches.

### A run through the handoffs

The older Sonic and Tails run reached the last input of its 466,334-input
movie. Fourteen loads and 1,967 paused inputs kept their positions in
the movie. The comparison matched 463,715 lead and 462,996 partner
observations. All 224,503 moving-ring observations agreed at the end
of their gameplay updates. Eight snapshots at seven physical interrupts
still differed while the cartridge was partway through its object pass.
Keep the literal comparison. The pause result supersedes the stop in
Hydrocity and the difference at input 75,166 described in the first audit.

For the end-to-end Angel Island recording the dedicated replay
checks the exact four submissions still pending at 20,792.
The segment localizer had required an empty queue even there.
[#897](https://github.com/OpenGGF/OpenGGF/pull/897) now uses the
dedicated check when it resolves that recording at the selected
fixture root. A copy elsewhere still failed on the four jobs.
The independent movie check covered 20,798 inputs from the armed
state. The input and state have different origins for that recorder.

A separate change in the same PR accounts for the last playable
bonus update. The [window audit](../../../src/main/java/com/openggf/tools/TraceWindowAuditTool.java)
checks mode, phase, level counter and continuity at the reload.
Keep the extra two updates in the continuous check. All 33 standalone
bonus ranges end two compared updates earlier.

### Two older stopping points

I checked the original starting offsets, since several similarly
named recordings cover different acts. The observations below
came from the full sweep at `2e18695232`.

| Recording | Movie offset | Compared lead | Compared partner | Check at the old stopping point |
| --- | ---: | ---: | ---: | --- |
| Knuckles Super `lbz_2` | 222,779 | 6,291 | — | Knuckles reached X `$43BC` on row 2,909. |
| Sonic and Tails emerald run `ssz` | 468,982 | 39,980 | 39,979 | The directory starts at Death Egg Act 1. On row 18,670 the lead was at `($01E8,$072C)` in Act 2. |

All ten movement fields, routine and status matched for both selections.
The first recording covers the [Launch Base investigation](../../status/s3k-known-bugs.md#lbz-final-boss-laser-heads-skip-their-obj_flickermove-flight--2026-11-01).
The player check alone cannot tell us whether every piece of the
turret followed the correct path. The second recording includes the
earlier inputs which the [fresh Death Egg checks](../validation/levels/s3k-dez-act1.md#three-fresh-cartridge-controls)
lack. Three fresh cartridge starts died at three different points in
the fight. Their initial clock and random state matter. Keeping the
player alive by changing the engine to suit this cut of the movie
would break the reference.

### Carnival Night

Seven private paired captures on `c8322646a5` tested the position used
by the third checkpoint exercise. The two runs for each of solo Sonic
and the team differ by three menu waits. Tails and Knuckles each have
a clear and the original Knuckles fall is a negative control. The
observer checked each controller input, the completion of every
recorded load against the production submissions and the end of the
recorded interval. The engine began
from the normal test placement. Only the timing port supplied recorded
readiness. No player, ring or random state was copied from a trace.

Across 28,346 controller updates and eight extra physical inputs, all
28,354 lead samples and 17,594 partner samples matched on all ten
movement fields, including the temporary carrier on the solo routes.

The first observer on `c8322646a5` reported one extra ring for
11 samples on solo Sonic and ten on the team route at the earlier
menu start. I had started the observer's object clock at zero.
On `a8c91da07b` I initialised it once, using the replay bootstrap's
`vblankCounterBeforeRowZero` before the first update. With the existing
timing contract, the ring count and level counter matched at every
observation across all seven runs. Both players' routines and status
bytes also matched. This corrected the measurement. It supplied no
movement, random or ring values to the game.

The Knuckles camera differed for 21 rows on each start and Tails
for six. The [ordinary load estimates](../validation/levels/s3k-cnz-act1.md)
still produce different readiness polls. The fixed-controller capture
tool in [#857](https://github.com/OpenGGF/OpenGGF/pull/857) covers
fresh level starts. The positioned Carnival Night approach needs the
separate observer. Neither result justifies a fixed delay in gameplay.

### Sonic CD

The earlier trace milestone and the later recording update cover
different parts of the problem. The CD comparison on `c8322646a5`
covered 77,578 completed gameplay updates. It checked 145,065 rings,
1,271 active rides and 2,311,963 dynamic slot observations. The
one-ring negative control failed as intended. Checks on the wider
34-recording inventory include repeated visits. Count physical
interrupts separately. The cartridge can be midway through a step,
including the short movement and camera splits in R81A and R11A.
Title duration was outside this review.

On `dc251983a8` I compared each completed stage sample again, this
time directly against the original compressed CSV. All 23 stage
recordings matched across 77,578 completed updates, including
fractions, angle, ground mode, routine, status, standing slot, animation
and mapping frame. With no ride, the live missing slot uses −1 where
the CD writer uses zero. The check accepts that representation only
when the standing flag is clear.

The [ride correction](#holding-and-releasing-rewind) exposed a
limitation in that check. The player retains the last interaction
slot after the object leaves the table. In 13 of the 23 stage
recordings, comparing the active ride with the stored slot reported
a difference on 13,176 updates. In every case the player had already
left the object.

I repeated the 23 recordings with both values recorded separately.
The interaction slot agreed on all 77,578 completed updates. The
check also requires the ride to match whenever the player stands
on an object or the engine reports a ride. All 77,578 actor records
were identical between the two runs. The movement digest matched
the earlier check. The two replay classes ran 33 cases, including
three skips.

There are another 1,698 inputs inside those updates. On five of them
the recording itself shows a change in movement by the time the game
finishes that update. These are row 2,484 of the R81A ending approach
and rows 5,872 and 5,880 of the R11A approach in each of the two
special stage runs. The live observer samples at the end of the update.
It cannot verify an intermediate state. Include those five in the
limits of an exact movement claim.

### The wider CD recording check

I also ran the local USA stage collection through the full input
of each movie. The shorter movies start a stage in each playable
time period. The longer ones cover more of the level. The fights
include different approaches, deaths, wins and waiting for the boss.

| Selection | Recordings | Physical frames | Completed updates | Updates on an object |
| --- | ---: | ---: | ---: | ---: |
| Stage starts | 70 | 57,049 | 55,320 | 520 |
| Longer routes | 28 | 149,633 | 145,237 | 3,854 |
| Boss routes | 41 | 160,099 | 158,173 | 4,959 |
| Total | 139 | 366,781 | 358,730 | 9,333 |

Of 8,051 extra interrupts inside an update, 27 had an intermediate
movement difference and 409 a camera change within the recording.
This comparison covers the end of the update. Do not add these
counts to the earlier suite. Some play is covered more than once.
The separate [stage opening checks](../validation/levels/scd-stages.md)
ran all 70 stage starts at widths 320, 352, 400, 528 and 800, including
a jump and rewind. All 350 passed on the branch for
[#889](https://github.com/OpenGGF/OpenGGF/pull/889).

The [CD observer](#reproducing-the-cd-observations) exposed different
problems depending on when it asked the game to save or restore.
On `5ab77b7a91` a capture failed in 15 of 139 recordings on the
forward run. With forced restores, 50 recordings stopped early.
The completed trials also exposed 530 missing or wrong-class objects.
A run that stopped early cannot establish how its remaining inputs
would have played.

- In both idle Tidal Tempest fights the first hurt scattered rings
  before the ring object's turn. An underwater bubble had yet to leave
  slot 35. The original game finds that slot free when the ring takes
  its turn. In R43C, using the wrong slot for the next missile moved
  a hit from update 4,536 to 4,537. Each recording had 67 movement
  differences and one additional ring difference.
  [#899](https://github.com/OpenGGF/OpenGGF/pull/899) leaves the rest
  of the allocation to the ring.
- In R71A a restore during the tally could leave the level running
  forever because the object that requests the next act disappeared.
  [#898](https://github.com/OpenGGF/OpenGGF/pull/898) restores all
  three lines with one shared tally. The test crosses the end of the
  count from each phase and checks the request happens once.
- In R81B Sonic missed the moving platform on update 2,590 of the
  longer recording. Six updates later he missed a ring. Restoring
  the spinning platform fixed the landing. Other recordings still
  lost the disappearing platform. In R81A the solid registry could
  then fail at update 3,681.
  [#904](https://github.com/OpenGGF/OpenGGF/pull/904) restores both.
- In Collision Chaos, the chase character's four-pixel bob had
  been applied as over a thousand pixels. The game adds a fractional
  displacement to a saved height. Its low word also holds Amy's slot
  address. Using zero instead missed 111 of 130 observed heights.
  [#902](https://github.com/OpenGGF/OpenGGF/pull/902) retains that
  fraction and reads facing from the status bit on the turn it changes.

The first combined forward run had correct movement on every
completed update but still differed on 2,832 updates in object
allocation or nearby positions. The audit counted an update once
even when several objects differed.

| Updates | Cause |
| ---: | --- |
| 2,556 | The Stardust Speedway race spark takes a slot until its own turn even when it draws nothing. |
| 192 | The Collision Chaos drum could not see the animated tile timer. |
| 66 | The first Tidal Tempest drawing pass had yet to publish visibility, so an off-screen bubble lived too long. |
| 18 | The Quartz Quadrant spike tested its bottom edge instead of the top. |

Correcting those four behaviours cleared the forward comparison.
Of 9,333 updates with support, 271 used a live flipper latch. The
other 9,062 had a ride registered with the object manager. The
player's retained interaction slot agreed even when airborne.

A slot difference can also hide a missed hit. The falling spike in
Quartz Quadrant samples the floor 24 pixels above its centre. The
old check ran 24 pixels below it. All ten R5 programs on the USA
disc use the upper point. The spike in slot 33 of the long R51C
recording starts to fall on update 2050 and leaves on 2087. The
old build removed it on 2081.

I tested contact separately on the first two extra updates. I
placed Sonic on the same X with ten rings, starting 24, 28 or 32
pixels above the spike. He lost the rings on all six trials with
the corrected object and kept them on the old build. At 48 pixels
he kept them on both builds. The input recording establishes the
lifetime. The contact trials used other positions.

The first complete forced run still had six differences across four
Quartz Quadrant movies. When a companion had a lower slot than
its platform's head, it needed one more turn to notice the head
was gone. After reconstruction it was instead running the head's
own camera check. Keeping the parent slot as the authority fixed
all six. Replaying the four recordings covered 14,175 updates,
197 updates with support and 49 forced restores.

With the [tile clocks](https://github.com/OpenGGF/OpenGGF/pull/905),
[moving supports](https://github.com/OpenGGF/OpenGGF/pull/906)
and [underwater changes](https://github.com/OpenGGF/OpenGGF/pull/907)
together, all 139 recordings finished on both the forward and
immediate rebuild runs. In each run, all
358,730 completed updates matched on player movement, pose, state,
ring count, camera and the interaction byte. The 9,333 active
supports agreed. The object checks found no difference in the
reported slots or nearby positions.

The forward run made 21,319 captures. The second made 22,197.
It completed 978 forced restores, checking 38,057 active object
identities across those restores. None disappeared, changed class
or changed slot. This includes 257 restores on the short stage
starts, 385 on the longer routes and 336 in fights. The sampling
rule can select a different frame when an object has just been
rebuilt. Compare results against the recording on each run.

The local combination used the 80 changed gameplay sources from
`9761c49bd9` through #904, plus #905, #906 and #907. All 80 matched
the corresponding files in a local merge of the three review
branches above `2039e832fe`. The later base also changed the
command-line window audit, which the stage comparison does not run.

### Rewinding after the world has changed

Restoring a capture immediately can leave the correct value in
an unsaved field by accident. I repeated the local combination above
and played more of the movie before restoring. Each attempt used
the original captured input position when resuming.

| Earlier build with the 80 source changes | Discard up to 61 rows, allow reuse | Discard up to 120 rows, force reconstruction |
| --- | ---: | ---: |
| Completed restores | 924 | 925 |
| Physical inputs discarded | 55,916 | 109,420 |
| Recordings with any observed difference | 22 | 23 |
| Recordings with changed movement | 17 | 17 |
| Completed updates with changed movement | 28,721 | 28,788 |

All 139 completed both runs. Different delays change the interruption
point and can change the later sampling choices. The two columns
cannot isolate the effect of reusing an object.

- In Stardust Speedway a rewind to the title card could leave the
  player locked after it finished. Rewinding across the signpost
  could do the reverse and force a free player to walk right.
  The player lock and the stage's responsibility for releasing it
  can change in separate parts of the update. Saving the flags
  alone missed the last release.
- In Wacky Workbench the restored colors could look right while
  the floor kept the timer from the discarded play. With the
  Past timer on step 60 instead of 1, a platform could miss its
  launch. In Act 2 the player missed the `-$1600` bounce on
  update 577 of R62B. The palette cycle owns this counter.

With the stage control and floor fixes, all 139 recordings agreed
on all 358,730 completed updates at both delays. Each run completed
978 restores with 38,057 object checks and 9,333 active supports.
The two runs discarded 59,126 and 115,519 inputs respectively.

Playing ahead by up to **600 inputs** caught a separate problem.
All 139 recordings had movement differences at that delay before
the two fixes. Afterward only Collision Chaos Act 1 Present did.
At row 439 of the long R31A route, the discarded play had gone far
enough for Metal Sonic to carry Amy away. The stage kept that event
on rewind. Amy disappeared from slot 34 on row 440. Sonic died on
row 909 where the recording had him running right.

Restoring the stage flag brought every one of the 5,128 updates in
that recording back into agreement. This included 19 destructive
restores and 135 active supports. The independent disc test brakes
before the spikes so Sonic survives the scene. It checks both
directions of the restore and all 16 colors in Amy's palette.

I repeated both 600-input checks across all 139 recordings with the
intro correction in place. Each completed 978 restores, discarding
525,108 inputs. All 358,730 gameplay updates agreed, including 9,333
active supports. Each run checked 38,057 object identities and slots.

The first **3,600-input** check found a different problem in six
Wacky Workbench Act 3 recordings. In R63C the first difference was
at update 404. In R63D it was at 480. The floor should have set the
vertical velocity to `-$1600`. The player stayed on the ground.
The movement differences across the six recordings affected 23,181
updates. All 139 movies finished and the test runner reported success.
The first warning came from comparing the saved rows. The runner alone
cannot establish agreement.

In the discarded play, entering the arena had switched off the
electric floor. The early snapshot predated the boss, so no boss
object could put that switch back. Saving it with the stage and
keeping preview objects out of the live stage state restored the
bounce in all six recordings. The focused tests also went back
from the empty stage to a fight already in progress.

I repeated the 139 recordings after the arena correction. Both
restore modes completed 978 restores at the longer delay, discarding
1,948,698 inputs apiece. Both agreed with the original recording on
all 358,730 completed updates. The two 600-input runs and the
uninterrupted comparison also passed. I checked the saved rows,
the 38,057 object checks per restore mode and the slot results
separately. These are repeated runs of the same 139 recordings.

The five runs on the combined build produced identical player and
contact records, byte for byte. The four rewind runs tried the same
objects at the same points. The uninterrupted run sampled some
objects later in 12 recordings. Rebuilding an object gives the
sampler a new instance to inspect. In the short R61D recording it
sampled the snake block on row 824 and again as a solid on 825.
Without a restore it sampled the block on 824 and the recording
ended before the next periodic check.

In the combined build I also checked which object the player's
push record named. There were 12,854 updates with a push target
in 83 uninterrupted recordings. With the discarded play and both
ends of the restore included, each 3,600-input run had 75,574 such
observations. Each 600-input run had 37,940. No checked push
target had left the stage or changed on restore. These checks can
only cover the interactions reached by those controls.

The control check led to two further progress checks. In Palmtree
Panic I entered the giant ring with 50 rings and used live rewind
to return to just before the jump. The old program retained the
Special Stage request. With the stage flags restored, running under
the ring reached Act 2. Jumping again entered the Special Stage.
A separate destructive restore in Stardust Speedway checked that
the flash also came back and ended at the right time.

Destroying a robot generator in the Past changed the stage flag
without updating the campaign. On the USA disc a rolling hit
now carries through a death reload and a warp. In a New Game
test I destroyed both Palmtree Panic generators, visited both
Good Futures and crossed both signposts. The game chose R13C.
After calling the boss-clear routine, I reopened the temporary
save in a second session. Load Game selected Collision Chaos with
Palmtree Panic credited. The test places Sonic for each encounter
and advances the time post timer. It does not play the boss fight.

### Comparing dropped rings

The [slot comparison](../../../tools/bizhawk/README.md#compare-every-dropped-ring-by-slot)
checked 330 selected segments. Seven S1 presentation bridges account
for 5,369 rows. They have no gameplay observations. Each of the 323
remaining segments had a complete, unambiguous engine visit. A native
slot must contain the same type of ring. Moving rings must agree on
every position word, both fractions and both velocity words.

| Game and local comparison | Completed rows | Moving | Collected | Pending | Interrupted inputs with a difference |
| --- | ---: | ---: | ---: | ---: | ---: |
| S1, `69e5f44303` with the observer | 383,518 | 304,036 | 4,124 | 5 | 15 |
| S2, `b1ce9c67ea` | 387,666 | 100,204 | 2,500 | 2 | 3 |
| S2 with lock-on, `b1ce9c67ea` | 203,283 | 36,021 | 625 | 0 | 1 |
| S3K, `dc251983a8` | 1,839,357 | 435,627 | 8,275 | 22 | 7 |

I repeated all four selections on `dc251983a8` with the same
[ring observer](../../../tools/bizhawk/README.md#compare-every-dropped-ring-by-slot).
All 875,888 moving, 15,524 collected and 29 pending observations
matched by slot at the end of their updates. The comparison covered
2,813,824 completed rows and 26,833 interrupt samples. Twenty-six
interrupt samples differed. The unchanged live observation matched
the following cartridge input on all 26. The check still reports the
original difference.

The earlier S3K pass on `0d0ee02a8c` had 1,838 different completed
rows in ten of 198 segments. The first differences were in Angel
Island, Hydrocity, Marble Garden, Flying Battery and IceCap. None
remained in the repeated pass. The fixes cover delayed spill owners
and the lifetime of players, platforms, projectiles, enemies and
sparkles. A correct ring count can hide a different bounce or an
incorrect free slot.

### A platform can move a turn early under a matching rider

I first compared the player with the recording. I then looked up the
supporting object on each side independently. A matching slot number
does not establish a matching position. Different numbers can identify
the correct pair. Here are the paired counts from 34 recordings on
`2e18695232` and on that revision with the three fixes below.

| Object | Comparable samples | Wrong before | Wrong after | Different slot numbers after |
| --- | ---: | ---: | ---: | ---: |
| [Wing Fortress metal deck](../validation/levels/s2-wfz-platforms.md) | 1,191 | 1,191 | 0 | 429 |
| [Wing Fortress catapult](../validation/levels/s2-wfz-platforms.md#object-c0) | 381 | 3 | 0 | 45 |
| [Ice Cap sinking lift](../validation/levels/s3k-icz-act2.md) | 1,459 | 39 | 0 | 180 |
| [Sky Sanctuary flat bridge](../validation/levels/s3k-ssz-act1.md) | 143 | 14 | 0 | 0 |

[#865](https://github.com/OpenGGF/OpenGGF/pull/865) moved the
dispenser's first allocation back a turn and started the catapult's
return on release. [#866](https://github.com/OpenGGF/OpenGGF/pull/866)
let the lift use the standing bits before checking for a new contact.
[#867](https://github.com/OpenGGF/OpenGGF/pull/867) started the
bridge on landing, including when only Tails was there.

The same movements matched before and after those changes, across
411,805 lead and 239,762 partner observations. All 413,263 paired
updates in the second run also matched on gameplay clock, vertical
interrupt count and rings. The count excludes 1,458 rows where the engine
had no live Sonic 1 player. The [method](#which-object-is-carrying-the-player)
preserves
both the parent position and the actual surface. These are samples
of occupied objects. A test that only compares the player would have
missed all four defects.

In [Marble Zone](https://github.com/OpenGGF/OpenGGF/pull/870),
a moving block could still move the player after a push block took
over. Both tops lined up. In the recording the push block owned the
ride from 8,314 through 8,322. The engine let the moving block
claim it again on all nine turns. Keeping its carry separate from
a new landing fixed all nine. On 23 recordings the two blocks'
contact points agreed on all 8,474 paired observations and the
player agreed on all 227,976 populated samples. The two Labyrinth
ring differences were on interrupted inputs already counted above.

### A standing flag can outlive the ride

Across another 23 recordings on the local combination `202c0b54d0`,
all 466,288 lead and 418,940 partner samples agreed. I checked the
last interaction recorded by the player, the engine's current ride
and the present occupant of that slot independently. Of 120,751
standing observations, 32,631 had no current ride slot. Some
objects hold a player directly. Others leave an old reference
when a player is released.

* In Mystic Cave, Tails retained a reference to a rotating platform
  at (5,360, 1,888). On 201 observations from row 3,903 in
  `seg18_mcz1` both games had already put an invisible block at
  (6,320, 1,564) in slot 25. Dereferencing the current slot resolved
  the apparent displacement. Clearing the slot on release would have
  changed the value the sidekick can read.
* In Flying Battery, the attachment point moves while the engine's
  chain anchor stays fixed. The player's Y matched the recorded
  attachment plus `$9C` on all 810 vertical holds, including 800
  with an extended chain. The 1,253 horizontal holds used `$12`.
  I compared the rider at the point where the chain placed it,
  independently of the cached origin.
* In Metropolis the solid owner is the cog. A check on the
  owner alone sees the centre even when the rider is on a tooth.
  The actual points agreed on all 164 observations. They covered
  teeth 0, 5 and 7. The same slot number appeared on 42. On the
  other 122 the reference named an individual tooth.
* In Marble Garden, the scrolling platform at slot 21 moved from
  Y 2,720 to 2,726 on 28,864. The scroll supplier already returned
  2,731 at the end of the update. Reading the position used at
  contact accounted for all 267 occupied observations, including
  242 where the later origin differed. Both slot tables were empty
  for that contact on the next 47 observations. Tails still had
  the number. Reporting an extra ride there would be misleading.

### Checking the remaining contacts

The wider sweep on `4a6ca7f965` recorded 520,475 standing
observations. In 64,000 there was no pair of active ride slots. In
6,611 more the recording did not give a position for the object.
Of the remaining 449,864 pairs, 449,441 had the same support point.
The 423 apparent displacements included 201 references to the reused
Mystic Cave slot and 222 observations with an empty recorded slot.
Treat these separately from a live platform at a different position.

The combined build had the same 520,475 standing observations.
All 449,440 pairs with a live ride and positions to compare agreed
on the point of support. The other 71,035 standing observations
lack a pair of comparable positions.

I checked the 424 old comparisons that no longer had a ride. In
all 424 the engine had released the contact. The 201 reused and
222 empty positions above still had the recorded interaction slot.
In the remaining case both supports had previously reported the
same position at IceCap row 6,032. Tails retained slot 13 where
the cartridge retained 14. The cartridge was deleting that object.
I found no movement difference.

Two direct contacts give useful cross-checks.

* On Flying Battery's vertical chains, the engine reports the
  anchor as the object origin. In 2,228 of 2,255 holds the chain
  had extended below it. Each player used the right chain and its
  moving end was exactly `$9C` above the player's centre on all
  2,255 observations. See `loc_3A87A` (sonic3k.asm:78414-78425)
  and `loc_3A986` (sonic3k.asm:78503-78510).
* On Oil Ocean's surface, the recording uses slot 14. The engine
  uses the oil manager's contact ID and a synthetic slot. All
  1,087 paired player samples agreed there. The object copies X
  from each player just before checking support. In 1,086 samples
  it ended at Player 2's X. At row 395 in `s2/ooz` it still had
  Player 1's X when Player 2 suffocated. See
  `Obj07_CheckSupportChar1` (s2.asm:50166-50173) and
  `Obj07_CheckKillChar2` (s2.asm:50187-50200).

There was a different result at Marble Garden's spiral. In six
recordings all 544 vertical spiral observations agreed on movement.
The player's last contact still named another object in all 544.
For 18 of them the slot had already been reused for the spiral.
Looking only at its occupant would have missed the stale reference.
The spiral writes the contact when it takes control in `sub_33C34`
(sonic3k.asm:70207-70227). The regression places a spring in slot 6
and the spiral in 17. A rejected entry keeps 6. An accepted entry
must change it to 17 and keep 17 on the normal exit and the jump
after restoring the earlier state.

The later [spiral check](https://github.com/OpenGGF/OpenGGF/pull/882)
found the correct slot on all 947 observations. All 544 available
positions agreed. The other 403 establish slot identity only.

A full level load has the opposite obligation. It must forget a
slot retained from the previous level, even when a dismount or a
seamless act change would keep it. I compared the team and Knuckles
campaigns with and without [#883](https://github.com/OpenGGF/OpenGGF/pull/883).
Of 1,174,643 paired player samples, 106,924 changed the old slot to
empty. The corresponding cartridge field was zero on every one,
including 235 standing samples at the start of Sandopolis. The
paired movement bytes stayed the same.

### Oil Ocean launcher contact

There was a real difference when the floor broke. The player kept
the floor slot while the invisible launcher held them. At the
first step of the reproduction, fragment zero had taken that slot.
The launcher writes its own number at `loc_25002`
(s2.asm:51147-51165). The floor contact alone missed that write.

Across the three original recordings I found 169 held contacts
pointing at the wrong position and two pointing at an empty slot.
After the fix all 171 resolved to the launcher at the recorded
position. I expanded the check to six recordings, including
Knuckles in Sonic 2. There were 334 held contacts. All pointed to
the right object at the recorded position. In 20 of those observations
in `seg20_ooz1` the same launcher at (9,920, 1,392) occupied slot 27
in the engine and 37 on the cartridge. The engine keeps its own
allocation order.

The six runs matched 71,953 lead and 44,480 partner samples. The
ring count and both clocks agreed on all 71,953 observed updates.
The object check matters because the original movement hash passed
even while the fragment still owned the interaction.

I then saved a snapshot during the grab, played through a handoff
and restored it after the original objects were gone. A static
lookup still referred to the discarded launcher. The original
movement went from X 160 to 176 to 192. On replay Sonic went
straight from 160 to 192. Both devices moved him. The ball must
retire the previous device through the player's current interaction
as in `loc_252F0` (s2.asm:51331-51342). The regression checks the
16-pixel step on both timelines as well as the next capture and
release. It would have passed the broken code had it checked only
the exit.

The six recordings passed again with the handoff correction on
`33d3a883eb` ([#878](https://github.com/OpenGGF/OpenGGF/pull/878)).
The same source passed two fresh-process checks, 1,561 object and
rewind checks and 157 architecture checks. None skipped.

## Other risks that affect players

| Area | Verified change | Still to check |
| --- | --- | --- |
| Flying Battery | [#794](https://github.com/OpenGGF/OpenGGF/pull/794) fixes an exception when the 800-wide handoff moves an active platform. Five Act 1 and six Act 2 routes passed. | The two starts are independent. The wider routes can require different inputs. Retest the transitions on the selected build. |
| Campaign progress | Hidden Palace entry, Sky Sanctuary save selection, a fresh Doomsday start and the bonus Continue have focused regressions. | Check an upgrade from 0.7 with real saves. Keep wider display, alternate roster and negative controls separate. |
| Race finish | [#788](https://github.com/OpenGGF/OpenGGF/pull/788) sends the splits from the replay. A local TLS submission returned a verified finish for 3,230 simulated frames and 3,220 timed frames. The worker still rejects missing splits and extra laps. | The master ran on loopback. Repeat against the intended service with the matching packaged client and verifier before announcing its availability. |
| Creator kit | [#789](https://github.com/OpenGGF/OpenGGF/pull/789) restores the missing artwork. Two clean exports were identical. The 22 extracted projects ran 815 tests with no skips. [#790](https://github.com/OpenGGF/OpenGGF/pull/790) fixed the rehearsal's 44 failures and five errors. [#856](https://github.com/OpenGGF/OpenGGF/pull/856) uses the selected API in catalog and registration checks. | Rebuild the published kit and compare its signatures with the chosen contract, including the multiplayer sound methods. The running branch still carries a candidate. |
| Sound | The S1 command host and the S2 note, pointer, jingle and fade changes have driver-level checks. | Listen on target devices. Driver comparisons cannot establish final mix, latency or hardware behaviour. |
| Builds | [Both Java downloads](#both-java-downloads) passed after restoring Post Two Ambush to the full catalogue. The [Linux rehearsal](#running-the-linux-package) matched the Java route. | Repeat native installation and launch on the target platforms and check the final assets served to players. |

### When the release route passed and then broke

The release route test exercises the live game with recorded inputs
followed by steering. Neither an exact native replay nor the main test
count covers its path. On `665589ff08`, ten fresh-JVM checks failed
at the Hydrocity spring ascent. The same ten failed on `26ebd3a611`
through the normal 26-case release command. In that second run there
were eight deaths and two timeouts. Six deaths repeated at update
10,147 and X 13,529. Both timeouts reached update 20,000. All ten
failures occurred before the act handoff that the checks exercise.

The tree of `dc251983a8` is identical to applying the head of
[#796](https://github.com/OpenGGF/OpenGGF/pull/796) at `e9d0efef5e`
to `2e18695232`. The earlier pilot at `26ebd3a611` did not yet
include [#754](https://github.com/OpenGGF/OpenGGF/pull/754).
Report the pilot against the revision it actually ran on.

To isolate the cause, I compared the 320-pixel input, position,
velocity, ring, shield and hurt logs before and after
[#850](https://github.com/OpenGGF/OpenGGF/pull/850). The controller
at `5968242fe1` reached Act 2 after 12,259 steps. On `45c725134e`
it died after 10,147. The first difference was the ring count at
6,523. That was the only logged field that differed through 6,665.
Both lost their rings to the same hit at 6,666.

The first movement difference came at 8,252. The earlier game
stopped Sonic on the belt at (13,255, 1,695). The newer game kept
his velocity at (544, 528). He had jumped off that belt on 8,190.
`HCZConveyorBelt_ReleasePlayer` (sonic3k.asm:66485-66491)
prevents a second catch for 90 updates underwater.
`Obj_HCZConveyorBelt` (sonic3k.asm:66351-66363) deletes a
duplicate placement without clearing the first one's claim. The
old duplicate cleared the claim and let a replacement ignore the
cooldown. The new behaviour is correct. A second controller with
extra checks on speed and height passed 17 pilot and rewind cases
at five widths. The version already in #796 also passed these
cases, so there is only one controller change to ship.

At [`c0fef7ad41`](https://github.com/OpenGGF/OpenGGF/commit/c0fef7ad413acec57dc63fd21a7e89a961b2ea77),
the release controller rides the upper conveyor to its last tile
before jumping. The [route notes](../validation/levels/s3k-hcz1-sonic.md)
explain the low ceiling and the second spring. The coordinator ran
all 26 checks successfully with the new inputs. This establishes
that the route works without changing the game. It cannot show
that every earlier input still follows the old trajectory.

### Mushroom Hill on two clocks

The 320-pixel Tails movie matched the game with recorded loading
interrupts through the Act 2 boss into Flying Battery. The live route
test reuses its inputs from a fresh start. Its random state already
differs from the recording at the start of Act 2. Tracking the slots
showed why those two results can disagree.

* The first sticky vine allocated its display child after its own
  slot. The press stopped at its shipped bounds on update 21,091.
  Both changes agree with the recording. With the previous bounds
  an extra leaf took a slot and a random draw.
* On the failing live route there was no six-particle pollen burst
  at input 25,242. The scattered rings three inputs later took slots
  29 through 60. Their bounce and pickup times changed. Cluckoid
  ran in slot 26 after the two pulley handles in 23 and 24.
* Tails caught the handle on 25,489, a turn later than before. He
  reached the last part of the approach 14 turns late and died in
  the fight on 29,034. Swapping just the wind handler back still
  reproduced the death. Adding a delay or changing the wind to
  force that recording through would contradict the slot order.

On the revised route Tails steers left on 28 inputs before the
grab. The change puts him inside the handle before the wind runs.
One further input delays the last jump and keeps the button landing
at 28,579. The menu waits, roster, number of inputs and test window
stay the same. I compared both controller files, then hashed the
first 29,760 movement samples of the new power-on run independently.
The cartridge and the fresh start both gave `a8dc44d813a0` as the
start of the digest.

The automatic walk still starts one poll early. Control returns on
29,162 in the engine and 29,163 in the recording. The first
different movement sample is 29,760. The walk ends with 213
different observations at the original input numbers. Shifting the
comparison one poll matches all 304 remaining samples in the act.
The test uses the original input numbers. The ring counts are 48
and 51 at the end of Act 1, then 16 and 15 at the end of Act 2.

The first results archive needs three services in each of the
three original recordings. The default estimate is two, from
33 samples ranging from one to five. The time from release to
the solo walk agrees. A fixed extra wait would be wrong for other
loads.

The [Act 1](../validation/levels/s3k-mhz-act1.md) and
[Act 2](../validation/levels/s3k-mhz-act2.md) matrices keep the native
comparisons, fresh route and supported widths separate.

### What the rewind inventory proves

Some objects need their parent or their neighbours to exercise a
restore. The isolated round-trip test accepts the name of a test
for the group in place of rebuilding one of those objects alone.
I checked the names in `RewindRoundTripHarness` against the test
sources, including nested declarations.

- At `30f948576a`, 257 of 264 entries pointed to 97 absent classes.
  Those classes were present before the test cleanup in `60fa8b63b3`.
- At `2039e832fe`, 244 of 266 entries still named 94 absent classes.
  The other 22 entries pointed to eight test classes. The Carnival Night
  ship and Hydrocity rockets now have live tests for their groups.

Reinstating the old tests unchanged would give a misleading result.
For example, an old IceCap check expected all 12 ice chips at the
centre before the first restore. The game gives them offsets in three
rows of four. The first X differs by 12 pixels. An old Mushroom
Hill check expected an inactive spike to have a zero collision byte.
The boss can leave the byte set while excluding that spike from the
touch list. These are different conditions.

The old Super Tails test expected vertical acceleration `-$20`
when the bird's downward velocity had reached `$1000` and its
target was four pixels below. The branch to `loc_1A3BC`
(sonic3k.asm:35293-35312) negates the step and doubles it twice
because the velocity is positive. The current `-$80` agrees with
that branch.

Another test can exercise an object whose named test disappeared.
Check that the same class returns to the same slot. Then exercise
its next interaction, such as a player's landing or release.

### Rewinding a game in progress

I recorded which test was running when the object manager resolved
a restored object. On `2039e832fe`, the instrumented Main Suite
ran 20,080 cases with 49 skips and no failures. For 19 of the 266
entries, the named test was on the stack when the same class returned
to the same slot. Some test did this for 53 entries in all. This is
a lower bound. Player-bound objects such as shields can return in a
later phase. Conversely, a call to restore says nothing about which
values the test checked afterward.

I then used all 263 independent cartridge starts from that revision.
At the first sight of a listed class in each recording, I forced a
restore and continued on the original inputs. In 255 starts I saw
at least one such class. In total, 247 of 266 classes triggered a
check. This first run **failed**. Three starts diverged and four
ended with an exception. One of 1,215 restore attempts did not finish.
The [report reader](#repeating-the-group-rewind-check) rejects the
incomplete run. The following findings come from its individual logs.

| Symptom | What went wrong | Check on the correction |
| --- | --- | --- |
| Spring Yard 3 kept shield protection but lost the image | After the second pickup at row 7959, a destroyed shield still claimed slot 6. Restore bound that instance to the player. | At 9850 the corrected capture contained one live shield in that slot. Movement passed on both builds. |
| A lock-on run could miss the last Special Stage | Stars moved away from the coordinates used to find their post. The restore lost four at Chemical Plant 2 row 6277. | All four returned. On the next input after the segment, the fixed run requested entry and the old one did not. |
| A Super Sonic restore stopped in Aquatic Ruin 2 | The boss arrow read the position of an unrelated sparkle with no placement record. | The same restore at 4782 completed with the arrow in slot 20. |
| The Hydrocity boss reappeared on top of itself | Restoring its camera lock at 1445 left the gate empty. The ship and its parts spawned again at 1447. | The ship matched all 2,098 samples in the capture-only control. The four affected starts passed separately. |
| Launch Base lost two laser halves and tunnel exhaust | The constructors the loader tried could not rebuild the saved objects. | The two halves regain their distinct contact flags. Exhaust tests cover both acts and the lifetimes of particles already in flight. |
| A Madmole lost its body before its last turn | The cap had left the screen. Restoring without it dropped the pending body. | In Mushroom Hill `mhz_9` at 1627 the body returned in slot 11 and the drill in slot 19. |

The failed run had 76 missing object observations. They included
64 stars, six laser halves, four exhaust controllers, one shield
and one Madmole body. Several observations can describe the same
problem. A missing slot can matter much later than the restore.
The two remaining exceptions reported unconsumed level load
timing at the end of Launch Base. The 26 recordings with a missing
object or a failure passed when I took the same 178 snapshots and
continued without restoring them. Letting the engine reuse live
objects on those 26 recordings reproduced the same seven failures
and the same 76 missing objects as forced reconstruction.

A placed Launch Base launcher showed why. The snapshot said it had
started closing the arena, but left out the camera bounds and the
countdown itself. Rebuilding just after setup brought the four
platforms and runner out on update 1. The uninterrupted game waited
until update 121. Saving the lock and timer together kept that timing
through a restore after setup, partway through the lock and again
after the runner appeared.

I repeated the check on a local combination based on `5b0a888084`.
Both restore modes finished all 1,248 attempts in the 263 recordings.
They reached 255 of the 266 classes. The two Launch Base recordings
still failed later on. Recording which objects were present on
**both sides** of a restore revealed three more defects.

* In Launch Base the engine flames disappeared from slots 5 and 11
  at 30,949 in the team run, and 14 and 16 at 40,517 in Tails's run.
  The flight sequence creates the flames, debris, small ships and
  smoke while the game is running. The new check follows those
  objects through the departure of the boss that started the flight.
* In Metropolis the check with object reuse lost four cogs. The
  platform moved away from the cog, so looking up the original
  position failed. The regression puts two platforms at the same
  position and checks the frames drawn by each cog as one moves.
* In 46 recordings a shield appeared on restore. The player had the
  shield before the snapshot, but the camera setup had removed the
  object. Rewinding registered it again. A separate check reproduced
  the loss without rewind. On a synchronous level change the player
  received a Fire Shield just before the camera loaded the new
  surroundings. The camera must keep that live shield. A full reset
  still clears it.

With those three corrections I repeated both restore modes. Each
completed 1,254 restores in the 263 recordings. At the sampled
updates all 25,474 objects on the two sides of a restore agreed
on identity, class and slot. Three Metropolis level-select runs
added 15 restores and 390 checks in each mode. Subsequent replay
passed on every recording.

The runs reached 260 of the 266 requested classes. I checked the
remaining six separately. Sixteen tests recovered from before
the cleanup passed for the Chemical Plant puff, Death Egg bomb,
Mecha Sonic spike, Hidden Palace return and Mushroom Hill shard.
For the last class I had an airborne partner finish a level beside
a second boss. The object waiting for him to land kept its slot
and its own boss through two restores, then signalled the victory
pose on landing. These were focused checks. They do not add six
encounters to the recordings.

I checked the two Launch Base departures again against capture
without a restore. Both modes finished 68 restores across the two
recordings. The players, camera and active launch objects agreed.
A diagnostic list on the earlier launcher still counted retired
children in the uninterrupted run. Its child count differed on
665 updates with the team and 1,616 with Tails alone. I found no
different active child or change to movement on those updates.

### Holding and releasing rewind

I checked the [live key](#testing-the-rewind-key) separately. An ordinary
run could stop in Collision Chaos Act 1 Present even before the player
pressed rewind. Metal Sonic had left. Amy was still present until her
next turn. Recording that update tried to capture a link to the removed
actor. Having each actor use the slot stored by the stage kept that
update recordable. With the stage flag and slot corrections together,
holding the key from update 915 to 396 and replaying the controls gave
the same results in both directions.

In Angel Island Act 2 the bridge had collapsed and Sonic was airborne.
The engine still listed the missing bridge in slot 20 as his ride. His
movement matched, but restoring correctly omitted the dead object.
Releasing the bridge's own contact fixed the discrepancy. The last
interaction slot stayed at 20, which matters to the sidekick controller.
The 519-step test and a 686-step test with unlimited rewind both passed
after that change.

I tried the same controls on 154 starts with the controller on its
ordinary ten-second allowance. I used a local build of the pending
changes on top of `b6c7e0ef33`. This run included the Collision Chaos
fix and predated the bridge and Doomsday corrections.

| Game | Starts | Completed the hold | Matched both ways | Differed | No uninterrupted window | Start failed |
| --- | ---: | ---: | ---: | ---: | ---: | ---: |
| Sonic 1 | 19 | 15 | 14 | 1 | 4 | 0 |
| Sonic 2 | 20 | 15 | 15 | 0 | 5 | 0 |
| Knuckles in Sonic 2 | 20 | 16 | 14 | 2 | 4 | 0 |
| Sonic 3 & Knuckles | 25 | 23 | 22 | 1 | 1 | 1 |
| Sonic CD | 70 | 66 | 53 | 13 | 4 | 0 |
| All starts | 154 | 135 | 118 | 17 | 18 | 1 |

In the 18 interrupted runs the last piece of recorded history was
too short. I repeated the test at tick 315 with a 95-update hold.
All 18 passed. With no input all 18 also passed a 519-update hold.
I then delayed the run and jump sequence by 600 ticks. Seventeen
passed 519 updates. Labyrinth Act 3 crossed a new recording
boundary again. It passed with a 720-tick delay. The delayed checks
cover less of each level.

In Aquatic Ruin the sidekick had left a swinging platform. The
engine kept reporting it as a ride after it had left the object list.
A bubble took that slot. One rewind update made the bubble the
reported ride, even after release. Similar contact differences in
Sonic CD involved springs and launchers. In Chemical Plant I found
seven differences in the partner's position while holding the key.
Releasing after six steps reproduced the differences going forward.
The full 519-step hold went farther back and missed that effect on resume.

I found three different causes.

* **Aquatic Ruin and the disc stages.** A ride belongs to one
  object. Retirement now ends that ride. The character keeps the
  status and interaction slot used by the game. This allows the
  slot to be reused without turning the new occupant into a ride.
* **Chemical Plant.** Tails had spent 298 updates off screen when
  the engine recorded the state at 810. The counter had reset by
  the time I rewound. It stayed at zero on restore. Keeping the
  counter with the controller restored the timeout at 812. Holds
  of one, six and 519 updates all passed. Separate tests caught
  a frozen Sonic jumping into play and Knuckles dropping out of
  a glide too early. Both now resume the entry they were making.
* **Marble Zone Act 2.** Loose Caterkiller sections attached to
  a different moving Caterkiller when their own head was gone.
  With no nearby head the pieces disappeared instead. A later brick
  took slot 77 instead of 79. Saving which segment each one follows
  and allowing debris to continue alone cleared all three differences
  on release.

I also changed the controls after rewinding. I compared two separate
starts with the same inputs up to tick 832. In Emerald Hill Act 1 the
first rewind and change of course passed. After a second rewind across
that choice, Tails moved to (0, 0) at tick 836. In uninterrupted play
he was at (3,031, 667). The independent run and the replay agreed
after the partner fix. This check also reproduced the Chemical Plant
failure on the first reverse step.

The 519-step checks used 915 ticks of play, or 1,250 for Sonic 3
& Knuckles. The sweep covered all 70 disc programs. A launch test
does not play a whole level. I used the second Doomsday menu entry,
`s3k:23:0`, as a separate check.

The combined check on top of `6415a8ff9f` included the second
Doomsday entry. On the original input schedule, 138 of 155 starts
completed the hold and replay. All 138 matched on every checked
update in both directions. In the other 17 the recording window
was too short. They all passed a 519-update hold in a separate
850-tick run with the inputs delayed by 638 ticks. Sandopolis
Act 2 passed both schedules. A delayed trial spends more of
its time near the start. Ten selected starts also passed both
the one-step and six-step holds without an unexpected pause.

All 155 starts also passed a change of course after rewind. Each
test compared the new path with a separate start, crossed the
decision a second time and checked one final rewind step.
I required a difference in at least one player's movement.
Ten starts initially followed the same path even when I released
the controls, so I moved the decision in those runs. For Sonic 1
Labyrinth Act 3, two different timings worked. That gave 156
successful trials across the 155 starts.

### Both Doomsday entries could fail before play

Starting either Doomsday entry from the Sonic 3 & Knuckles level
select could fill the art queue before the stage opened. This also
happened with rewind disabled. The title needs all four slots.
The first object pass had already claimed one. The cartridge
finishes the title load before that pass. The correction uses the
existing title release to start the objects. The regression uses
the menu to start the flight, the final Death Egg boss and
Hydrocity Act 1, then plays another 120 updates.

I compared 480 idle steps before and after that change for Act 1
of Angel Island, Hydrocity, Marble Garden, Carnival Night, IceCap,
Mushroom Hill, Lava Reef, Sky Sanctuary and Death Egg. The eight
title cards opened and released one update earlier. Angel Island's
opening had no shift. Starting at release, all 3,669 shared gameplay
updates matched on player state, camera position and object count.
I then triggered a crush death 120 updates after the title released
the player. Both Doomsday entries restarted and ran to the end
of the 1,080-step check. The original and corrected Hydrocity,
IceCap and Lava Reef starts also matched across 1,315 shared
updates after respawn. These checks used idle input.

In Sandopolis Act 2 a one-tick change affected the outcome of a
jump. With the same inputs counted from launch, the earlier build
restarted and reached a maximum X of 1,538. The corrected start
reached 2,357 without a restart. I delayed the controls by one tick
on the earlier build, then tried the reverse experiment by applying
them one tick earlier on the corrected build. Each reproduced the
other route. Aligned at title entry, both players, the camera and
the active object count matched over all 1,250 and 1,249 paired ticks
respectively. The restart still exposed one extra pre-title update
in the older build. A script that starts sending controls on boot
can therefore take a different route with identical movement rules.

### Upgrading a save or settings file

I exercised the tagged 0.7 persistence code at `1dfdfdf941` with
synthetic player data. On `745dc8113a` the relevant save, data select
and configuration sources match the local combination `dc251983a8`.
The 0.7 classes used the same Jackson version, 2.22.4. I kept
each set in its own temporary directory and used separate JVMs for
the old writer, the upgrade and the old reader.

* All eight slots for each built-in team loaded. That gave 24 S1,
  24 S2 and 32 S3K files. Forty had the clear flag set. Half started
  with the provider's new game payload. The other half used progress
  values including lives and emeralds. Every first read left the
  original bytes intact.
* The new code wrote 48 complete records and queued two partial updates
  for each of the 32 S3K files. The lives and continues update came
  first, followed by special-stage progress. I gave the writes different
  lives, destinations, clear flags and teams. The resulting payloads kept
  the intended fields from each operation. All 80 files reopened with
  the old reader, with the expected team and load destination.
* I ran the 0.7 configuration writer for all five display presets with
  Discord presence on, off and unset. The new loader preserved the
  235 explicit settings checked across the 15 files through another
  write and restart. Each saved opt-out remained off. The five files
  without an explicit choice take the new default of on. The separate
  music and sound effect settings also survived the restart.

This checks the file formats and the partial writer. It does not test
an installer, a player directory, a live Discord connection or a
whole campaign. Sonic CD uses its own new backup RAM file. It had no
0.7 equivalent in this selection.

### Updating the native installation

An upgrade can change the player's preferences before first launch.
I put a synthetic 89-byte `config.yaml` containing a Discord opt-out
and an unknown section in a temporary installation. I then extracted
the packages over it. The three archive layouts at `7207b3497f`
replaced that file with the 18,555-byte reference template. This
changed the Discord setting to enabled. A separate save file stayed
intact. All three archives had passed the packaging check.

I used the Linux packaging step, PowerShell on Linux for the Windows
step and the macOS step's file list with a fixture app bundle. These
exercises covered archive contents and extraction. They used dummy
executables and never connected to Discord.

Removing the editable file revealed a second problem. On
`0c48ecaaed` the native loader looked beside the program for
`config.yaml`, but looked in the launch directory for a legacy
`config.json`. I used the real configuration service with a private
Java launcher and selected its native path on the JVM. I kept the
two directories separate.

| Legacy preferences present | First launch before correction |
| --- | --- |
| Only beside the program | Ignored a 50 fps limit and a Discord opt-out. Created a new YAML file with defaults. |
| Only in the other directory | Imported the unrelated 42 fps setting, then renamed that file to a backup. |
| Both | Applied the unrelated settings, renamed that file and left the intended opt-out unused. |

In the corrected Linux and Windows recipes the archive includes only
the reference `config.yaml.example`. The macOS list does the same.
Extraction preserved all 89 bytes of the opt-out, kept the save and
provided an exact copy of the example. All three smoke checks rejected
a second archive containing an extra `config.yaml`.

I repeated the three directory cases. The local JSON gave 50 fps
with Discord off in both runs that had it. When it was absent the
engine used its built-in 60 fps default. The selected JSON was backed
up next to the original, and all unrelated files were unchanged.
The 182 release tooling tests passed on `0c48ecaaed` with the patch.
I repeated the Java checks with [#875](https://github.com/OpenGGF/OpenGGF/pull/875)
at `b0fd6bfe1a` on top of `4a6ca7f965`. The full suite selected
19,899 cases with 49 classified skips. All remaining cases, 781
guards and 13 catalogue checks passed.

### An interrupted read can look like a new installation

The successful upgrade test covers *readable* files. I repeated the
exercise with one simulated I/O failure against the relevant sources
at `745dc8113a`. Those sources also match `3c693c4c32`. I used temporary
directories, the production file readers' injection points and their
ordinary writers. No player save, profile or running Discord client
was involved.

| What the player does | Observed result before the correction | Behaviour to keep |
| --- | --- | --- |
| Starts Sonic CD after a temporary read error | The game reported ready and committed once. On reopening, the level and Time Stones were zero and there was no backup. | Keep the file untouched and the visit playable with temporary progress. A fresh launch can read the old record. |
| Continues or restarts a cleared cartridge game | All six S1, S2 and S3K combinations lost two emeralds and changed nine lives to three. A cleared game also lost its clear flag. | Refuse a slot launch before any fresh progress can be committed. Recheck an empty slot before starting a new game. |
| Changes games in the hub after startup could not read the settings | The hub replaced 638 bytes of settings with 384. Discord presence and audio came back on, and the frame rate changed from 50 to 60. | Keep the original settings and suspend presence until the preferences can be read. |
| Saves preferences or still has an old JSON configuration | A direct save also replaced the file. Migration wrote the older file's 42 fps value over the player's 50 fps preference. | Protect the file during manual saves and migration, including the hub's automatic writes. |

For the cartridge loss I called the slot reader, context creation,
progress restoration and save request in their launch order on real game
modules. This exercised the writes without driving the menu. For the
settings check I read the setting that enables presence. The desktop
policy and Discord connection have their own checks.

The launch check used 60 combinations across the three cartridge
games. It reached host preparation on all 36 unsafe selections before
the change. These included a missing or unreadable Continue slot, a
hash warning and a new game aimed at a slot that had filled. The 24
controls covered a valid load, a genuinely empty slot, No Save and a
retry after recovery. All 24 reached the host as intended.

I repeated two problems through the configured S3K front end with
ordinary controller input. After Data Select had displayed a blank
slot, I wrote a nine-life save to the slot and pressed Start. The
game entered Angel Island and the file contained three lives. On a
second launch I temporarily made an existing slot unreadable after it
appeared on the menu. The game still entered the level. The controls
used the original cartridge in a headless session and private save
directories.

I also tried the settings editor, a file without read permission,
a directory the game could not search, a failed attempt to move a
file after a parse error, and an unreadable legacy JSON file without
a YAML replacement. In the last case new YAML masked the legacy
settings even after access returned. The same JSON with normal
access migrated successfully with the opt-out and 50 fps intact.

On [#864](https://github.com/OpenGGF/OpenGGF/pull/864) the same
Sonic CD startup made zero commits. On reopening I recovered level
`$0401`, the flags and all seven Time Stones. The bytes also survived
five separate permission and failed-quarantine controls. A player can
continue that visit with temporary progress. Saving resumes after a
fresh launch with access. All 40 focused cases ran without skips.

With the cartridge changes all 36 unsafe launches stopped before the
game prepared a session. The 24 controls still reached the host.
When an empty slot filled, the menu came back with nine lives intact.
Retry loaded those nine. With a read failure, No Save started the game
without changing the old file. Competition records have their own
writer. An unreadable or checksum-invalid record now keeps that
visit on temporary records.

A third menu control exposed a different loss. The menu offered
Angel Island Act 1. I replaced the file with a valid
13-life Hydrocity Act 2 save before pressing Start. Checking for a
valid checksum alone still wrote Angel Island Act 1 over Hydrocity.
The corrected launch checks the team, continue destination or choice
of cleared stage against the current save. The menu stayed open with
the new file byte for byte intact. This protects a change before the
second read. It does not provide concurrent writers with a lock
across the entire level load.

I extended the check to a slot linked to another file. With the
target offline, all six new-game attempts initially treated the
link as empty. [#872](https://github.com/OpenGGF/OpenGGF/pull/872)
checks the directory entry before following the link. On
`74a9f36aff`, all 54 unsafe selections stopped before opening a
session. All 30 controls passed, including a successful load after
the linked file returned. These 84 cases include the first 60.
The three S3K menu checks also preserved the files. All 533 focused
tests passed without skips.

I repeated eight settings failures with [#873](https://github.com/OpenGGF/OpenGGF/pull/873).
The files were unchanged and Discord stayed off throughout each
failure. A healthy restart restored 50 fps, muted audio and the
Discord opt-out. In the legacy case the JSON stayed usable for the
next migration. The checks used synthetic preferences without
contacting Discord. A confirmed parse error with a successful
backup still permits recovery. The main suite at the same source
revision as `0bad6d50ea` ran 19,699 tests. All 49 skips were
classified. All 775 guards and 13 translation checks passed.

I repeated the upgrade tests on the local combination `4e636cd1ad`.
After the 48 full and 64 partial writes, the 0.7 reader reopened
all 80 synthetic saves without further writes. All 15 preference
files retained their explicit settings. The 84 launch decisions,
the disc backup check and the three Data Select recovery tests
also passed. A valid replacement still had its 13 lives and
Hydrocity Act 2 destination after the stale selection.

### Both Java downloads

The release check failed on the all-mods archive built from
`4e636cd1ad`, the same source tree as `fbf65ac5dc`. The Maven build
had succeeded, but the Java download contained 23 of the expected
24 mods. Post Two Ambush had a descriptor but no entry in the full
profile. [#935](https://github.com/OpenGGF/OpenGGF/pull/935) adds the
missing example and checks every example directory with a descriptor
against the full profile before packaging. It also checks for
duplicates. The workflow still verifies the assembled mods by ID
and hash.

I built both Java downloads again on `becc10141c` with the master
channel setting. The workflow's smoke check and the licence notice
check passed for three mods in the standard edition and 24 in the
full one. The seven local inputs passed verification. So did
183 release tests and 11 route obligation checks. I repeated the
settings and donor checks on the archives. I also reran all eight
`TestHardenedPrototype` cases using the mod that the production loader
extracted from the download. The bundled digest matched and the mod
was off by default. All eight tests passed.

In a private X display, both editions of Three Openings returned
to the title after a missing-media error. With valid media, each
started three workers, replaced all three on restart and cleaned
them up on exit. On the standard archive, solo and shared play
agreed for 1,800 updates on RGBA, audio before focus mixing and
game state. Changing order or repeating Sonic 1 gave the same
results. Closing, reloading or crashing a neighbour and replaying
a diagnostic checkpoint left the other players' output unchanged.

### Running the Linux package

The release packaging steps at `4e636cd1ad` produced 297 files,
including three external mods. I verified their hashes, the notice
and the executable after extraction. I also checked first launch,
existing preferences, inaccessible files, links, recovery and
old-format settings. Time Attack and Boss Rush registered in the
engine. The Time Attack check reached rendered gameplay and
restored the mod state. The audit also rejected a deliberately missing class.

I ran the packaged Linux executable and the Java 25 build through
the [solo Angel Island opening](../../../examples/second-strike/walkthroughs/routes/aiz1-sonic-solo-native-cold.bk2).
Both runs recorded 2,000 traversal frames and 4,000 measured
frames, 84,313 object observations, movement hash `b20b4a74af557992`,
pixel hash `-1071957873` and final position (2928, 939). This covers
one input sequence on Mesa's software renderer. It says little about
hardware driver differences, controller support or audio latency.

### Public multiplayer

[The separate service assessment](2026-12-16-multiplayer-security-08.md)
found a first-room problem. Nobody on a fresh service had enough
trust to host. The reviewer also demonstrated the consequences of
a failed timing check on a disposable player identity. The updated
deployment replay in [#788](https://github.com/OpenGGF/OpenGGF/pull/788)
verified across a service restart and with a second worker picking up
the next race. Those checks used a trusted fixture on loopback.

The [room notices](https://github.com/OpenGGF/OpenGGF/pull/871)
explain when a master can list a public room, which connections
expose the host's address and when a relay can ask for recorded
inputs. Room members can see names and finish times even in private
rooms. The old label said times were never shared. All 160 focused
checks passed, including the 320 and 400 pixel screens and the text
view. This change leaves the server and its trust policy alone.

Keep the service announcement separate from the client beta. Verify
a first host, a new player joining, privacy notices, moderation and
recovery on the intended service. The tests did not establish live
capacity or what happens to a race already assigned to a worker
that stops.

### A rehearsal of the first published API

I changed the release descriptor, API signature pins, version text
and the projects that declare a published version in a disposable
checkout of `c957749d4a`. Its starting tree matches `dc251983a8`.
The result declared engine `0.8.20261225` and API `0.8.0` for this
exercise. The branch still carries the unpublished candidate.

* All 421 selected policy, consumer and Stageplay tests passed without
  skips. The universal package with built-in mods and the catalogue
  and native registration probes passed. Four Windows and three Linux
  packaging tests ran on the Linux host.
* The export manifest covered 2,492 files. I recomputed each hash and
  ran the tests from all 22 extracted projects. All 815 passed, with
  no skips or aborts. The eight BK2 walkthroughs each contained only
  a text header and a text controller log.
* I also checked names and local build paths in 26,877 entries,
  including four nested archives. I found no duplicate paths after
  folding case, traversal paths, symbolic links, save directories,
  cartridge or disc files with the checked extensions, or references
  to the local build user's home directory.

A second rehearsal on `202c0b54d0` included
[#214](https://github.com/OpenGGF/OpenGGF/pull/214). The placement
work added 82 signatures. It has since landed. I used the proposed surface
for the exercise. The 465 selected tests ran without skips.
All 816 tests from 23 extracted projects passed, including the
new placement example. Successful builds missed a documentation
problem. The generated headers announced the published contract,
but several project notes still directed readers to the older
unpublished API. I checked the engine and SDK paths by creating
five projects with PowerShell and `sh` on Linux. All four patch
manifests were identical. The fifth was a standalone project. All
five declared `>=0.8.0 <0.9.0`.

[#876](https://github.com/OpenGGF/OpenGGF/pull/876) corrected the
kit instructions. The follow-up checked 2,517 exported hashes,
including 46 changed text files. The 28 focused Java tests and
four documentation checks passed. The 816 project tests above
preceded the prose change.

Both exercises used the exporter's `--allow-dirty` rehearsal
option. A clean release export must identify the exact published
commit and keep the final signature list. The packaged native
applications still need checks on their target systems.

## What remains in the issue tracker

The 15 GitHub issues below were open when I checked on 17 December.
A merge can resolve the original symptom while leaving a wider request
open. The linked PRs record which tests ran. I left issue disposition
to their owners.

| Report | Evidence on the release branch | Limit or follow-up |
| --- | --- | --- |
| [#229](https://github.com/OpenGGF/OpenGGF/issues/229) Death Egg | [#804](https://github.com/OpenGGF/OpenGGF/pull/804), [#827](https://github.com/OpenGGF/OpenGGF/pull/827) and [#851](https://github.com/OpenGGF/OpenGGF/pull/851) cover Chainspike, the camera at 16,448 and the player states at death. The same inputs now agree on both players through 17,685 in the original comparison. | The [fresh controls](../validation/levels/s3k-dez-act1.md#three-fresh-cartridge-controls) all die. A movie cut from the middle of a campaign cannot certify a fresh clear. |
| [#264](https://github.com/OpenGGF/OpenGGF/issues/264) Knuckles without a donor | [#792](https://github.com/OpenGGF/OpenGGF/pull/792) keeps the saved preference and chooses a drawable follower on launch. | Both [Java downloads](#both-java-downloads) passed launches with and without the donor. Repeat on the final installations. |
| [#756](https://github.com/OpenGGF/OpenGGF/issues/756) and [#757](https://github.com/OpenGGF/OpenGGF/issues/757) solo Tails | [#812](https://github.com/OpenGGF/OpenGGF/pull/812) corrected the IceCap miniboss slots. [#818](https://github.com/OpenGGF/OpenGGF/pull/818) corrected the star lifetime in Lava Reef. Both original starts complete. | I found no need to import a bird cursor. The success of a standalone entry cannot establish every continuous object identity. |
| [#758](https://github.com/OpenGGF/OpenGGF/issues/758) Player 1 labels | The [full capture](../validation/trace/2026-12-14-five-game-trace-validation.md) changed 130 labels. The selected installation in [#819](https://github.com/OpenGGF/OpenGGF/pull/819) includes all 57 shield starts. | The 71 older labels are outside the installed update. Keep both conventions readable. |
| [#233](https://github.com/OpenGGF/OpenGGF/issues/233) hosted child ownership | [#811](https://github.com/OpenGGF/OpenGGF/pull/811) restores engine ownership of trusted child objects, including the Hydrocity fan and platform. | A creator's own objects still need the creator's fault handling. |
| [#230](https://github.com/OpenGGF/OpenGGF/issues/230) and [#256](https://github.com/OpenGGF/OpenGGF/issues/256) Git delivery | [#814](https://github.com/OpenGGF/OpenGGF/pull/814) passed nine commit and 21 integration cases including staged handoff, a failed pull and a remote race. | The helper can coordinate only the users that run it. |
| [#231](https://github.com/OpenGGF/OpenGGF/issues/231) and [#261](https://github.com/OpenGGF/OpenGGF/issues/261) test admission | [#815](https://github.com/OpenGGF/OpenGGF/pull/815) checks the documented queue invocations and rejects the retired lean option before scheduling. | A narrow selector can still recompile the project. |
| [#235](https://github.com/OpenGGF/OpenGGF/issues/235) results reuse | [#822](https://github.com/OpenGGF/OpenGGF/pull/822) checks the source, compiled classes, environment and reports. | A match applies only to the declared inputs. |
| [#254](https://github.com/OpenGGF/OpenGGF/issues/254) and [#255](https://github.com/OpenGGF/OpenGGF/issues/255) native comparisons | [#826](https://github.com/OpenGGF/OpenGGF/pull/826) checks controls, source identity and sampling clocks. | Keep physical inputs, polls and completed updates distinct. |
| [#232](https://github.com/OpenGGF/OpenGGF/issues/232) and [#234](https://github.com/OpenGGF/OpenGGF/issues/234) Typing authoring | The compiler and the matching playback class belong to checkpoint `8d160dc903` outside this branch. The [shipped class](../../../examples/typing-of-the-hedgehog/src/main/java/typinghog/play/SectionTravel.java) uses terrain rehearsal. | Revisit readiness and the launcher on the branch proposing the compiler. |

### Which player labels are installed?

I checked the installed trace tree `d85d0a7d6a` separately from the full
recapture. For each of the 244 S3K recordings I read the first
`interact_state` in the compressed auxiliary output and compared it
with `main_character`. There were 198 first events, all on row zero.
The 46 special stages have no such event.

| Actual lead | Current label | Historical Sonic label |
| --- | ---: | ---: |
| Sonic | 68 | 0 |
| Tails | 23 | 32 |
| Knuckles | 36 | 39 |

All 57 solo Tails and Knuckles starts with a shield used the current
label, including the 30 lightning starts. None of the 71 older labels
had a shield at entry. The production reader accepts both conventions
for Player 1 under the [entry contract](../designs/2026-11-03-segment-carried-run-state.md).
All 263 independent starts completed. Preserve the distinction between
the selected native files and the full capture when reviewing #758.
Changing a label by hand would invalidate the evidence.

[Forgejo #818](https://git.openggf.com/OpenGGF/OpenGGF/issues/818)
remains open on the other tracker. It concerns the Casino Night
launcher. [GitHub #792](https://github.com/OpenGGF/OpenGGF/pull/792)
puts the head in front of the coil. Its [rendering regression](../../../src/test/java/com/openggf/level/objects/TestCasinoNightLauncherRendering.java)
checks overlap on compression and release, the picture change at
16 pixels, the loaded Y position and the launch speed. In the REV01
cartridge both diagonal coil frames have identical artwork. This
report is separate from the Lava Reef change in GitHub #818.

Two projects marked for deferral in the initial audit have since
landed on GitHub. The commits from the earlier proposals are
ancestors of `6afb2d480d`. The review should include the shipped
[Three Openings](https://github.com/OpenGGF/OpenGGF/pull/213)
and [Post Two Ambush](https://github.com/OpenGGF/OpenGGF/pull/214)
examples.

## Preparing the release commit

The [release workflow](../../../.github/workflows/release.yml)
runs the hosted checks on a push to master. Its publication job
requires the policy check, tests, Windows and Linux builds and
both universal JARs. It accepts a failed macOS build. The older
[macOS memory proposal](https://github.com/OpenGGF/OpenGGF/pull/265)
remained a draft at `96f1146fe6`. I did not apply its changes to
the classes available to mods. Check the Apple Silicon package
separately before advertising it. The [manual build instructions](../../project/release-publishing.md#manual-macos-package)
use the exact release tag.

The automatic job cannot establish local ROM coverage. The manual
`validate_roms` option runs on a private runner. The
[local route pilot](../../project/release-publishing.md#local-exact-candidate-rom-qualification)
also checks that the supplied commit matches the checkout before
and after the run. Use the reviewed commit after resolving the
merge, preparing the API and version, and [refreshing the project atlas](../../project/release-publishing.md#refresh-the-project-atlas-for-a-release).
A green result on a parent revision does not cover those edits.

The [release checks](https://github.com/OpenGGF/OpenGGF/pull/796)
restore the 26-case pilot and include the required media checks.
The old pair `a5f5d0d50f` and `d6e60be1ed` agreed on 977 test
identities, eight classified skips and 283 reports. It predates the
latest work. Read [the pin](../../../tools/testing/release-trace-baseline.txt)
from the selected revision.

The updated release check at `c0fef7ad41` uses
`2e18695232737979c8fc9627f4b63d283626eaf4`, an ancestor of
`develop`. I verified the completed reference against its clean
checkout and recomputed the source, fixture and inventory checks.
All 158 Surefire files used Java 25 and surfaceless EGL. All seven
inputs passed the release identity checks. The run executed 990
cases, with no failures or errors and eight skips. It reported 988
distinct test identities and 283 replay reports. Compare the identities,
skip reasons and individual reports. Comparing totals alone can
miss a replaced test.

The follow-up in [#920](https://github.com/OpenGGF/OpenGGF/pull/920)
pins the comparison to `415196705e86149aa9a5080ed9ce0595e1e88c4d`. I checked its
source and fixtures, all seven media inputs and 158 test reports.
All 988 earlier identities and all 283 replay reports matched.
The six additions exercise Sonic 2 finish and ring checks and the
Angel Island handoff. All passed. The new reference records 996
executions, 994 distinct cases and eight skips.

The reference produced 996 executions with two test processes.
The release command on `4e636cd1ad` used the default settings
and the strict comparison rejected the count. The Sonic and Tails
slot machine segment ran three times on the reference and once
on the candidate. I repeated the reference with the release command.
The check then passed with the same 994 test identities, eight
skips and 283 reports. It kept all earlier warnings. Use the same
fork count and test selection on both builds.

The 26 route checks passed without skips on the local combination
`4e636cd1ad`. The merge of #932 put exactly that tree on GitHub
at `fbf65ac5dc`. Both tree IDs start with `7e62df63e9`. The
full suite found all seven inputs and selected 20,189 tests. Of those,
20,140 passed. The skip check accounted for 45 optional Sonic CD
comparisons, two opt-in tests, a shader diagnostic and a benchmark.
All 781 guards and 13 translation checks passed.

On the same combination, the separate Death Egg start and slot
occupancy checks passed all 14 cases. I also ran the two optional
display checks with a private X server and the other 55 opt-in
cases with the local CD recordings and a silent audio driver.
Those 57 checks passed. I then ran 220 selected test classes with
`-Dsurefire.reuseForks=false` and two forks to check whether the
results depended on other tests running first. All 2,154 cases passed
without skips.

The longer routes found five failures. Flying Battery passed
seven of 11, including all the 320, 352 and 400 pixel runs.
At 528 pixels the first act did not hand back control and the
second act took a hit at input 8,001. At 800 pixels the player
died at inputs 2,651 and 2,267 respectively. The exhaustive
profile passed 416 of 417. The Sonic and Tails recording from
the start of Death Egg died at input 34,503. I reran both profiles
at `6afb2d480d`, before #930 and #932, and matched all five
failures by test and assertion.

The [Death Egg run](../validation/levels/s3k-dez-act2.md#incoming-doomsday-and-ending-loads-16-december-2026)
depended on a Chainspike getting stuck. Its upper spike now checks
terrain on the way out. That let the body patrol again and cost
Sonic his shield at input 24,915. I tested moving the jump later
during the same wait. All 417 cases then passed on `8d3dcc39da`,
including the ending load after 71,120 inputs. I set aside that
155-input change when the parallel route check found a smaller
correction. I compared both controllers on all 71,120 rows of the
new recording. Only first-player inputs 24,906–24,908 changed,
releasing B three frames sooner. The original movie is intact.
The only change to the test in [#933](https://github.com/OpenGGF/OpenGGF/pull/933)
selects the new file.

The four wide Flying Battery movies relied on a TechnoSqueek
disappearing while still visible. In Act 1 at 800 pixels its X
coordinate was 776 pixels from the left edge. The old fixed range
removed it. With the wider range in `0281b6954c`, Sonic bounced off
it at input 1,993. Restoring only the old range in a diagnostic
build let all 11 original movies pass.

The [controller trials](#trying-a-route-change-on-flying-battery) kept
the visibility correction. In [Act 1](../validation/levels/s3k-fbz-act1.md)
the first player changed 55 inputs at 528 pixels and 12 at 800.
[Act 2](../validation/levels/s3k-fbz-act2.md) took three extra inputs
at 528 pixels and one at 800. I decoded all 272,314 inputs. Only
the four wide team movies changed. All second controllers stayed
neutral. The engine and test assertions are unchanged.

On [#937](https://github.com/OpenGGF/OpenGGF/pull/937) at
`6658a84039`, all 11 routes and 61 S3K loading and startup checks
passed without skips. GitHub `develop` gained the shorter Death Egg
jump in `90fe1e5b0a`. I tested that change together with the
catalogue repair and the four wide movies. The local checkout
`7fd4c0eee7` had tree `adfeb85f64043b3854ae3332c0d83b0c762d1432`.
The exhaustive profile found all seven inputs and passed all 417
cases with no skips. This included the three ending checks and 350
Sonic CD start and rewind cases.

The separate display shader diagnostic failed its zero-error
check. I could load 445 of 487 entries in the local external pack.
The report matched the 16 December run byte for byte. Of the 42
failures, 23 used absolute scaling, eight needed unsupported inputs
and eight failed to compile. The other three used an unsupported
wrap mode, an invalid pass count or a newer version of GLSL.
The result applies to that pack and the local software renderer.

I rehearsed a merge into `master` at `9b250d20d6` from GitHub
`develop` at `30f948576a`, then repeated it with the five reviewed
changes for #927–930 and #932 on top of `85ccb27f83`. I checked the
combination of #933, #935 and #937 as well. All three exercises had
eight conflicts across four files. The earlier host rewrite on
master had already been replaced on develop. Reconcile the following
by intent.

* Keep current release prose in `README.md`, the
  [getting started guide](../../guide/playing/getting-started.md) and
  [project history](../../project/ai-journey.md).
* Keep the current tooling checks in
  [TestBuildToolingGuard](../../../src/test/java/com/openggf/tests/TestBuildToolingGuard.java).
  The old version predates the test consolidation.
* Inspect the automatically merged links too. They include 23 host
  changes across 14 files. Resolving the four files against the
  candidate and restoring its link destinations reproduced the candidate
  tree `0cd6a526a2ecbfc0ef076f8df7f1266f503bf52a` in the first
  exercise. I compared the result with the updated candidate tree
  `7e62df63e931964d21e5c7bd427faca71f0e3036` in the second.
  The third exercise gave the same result on `adfeb85f64`.
  After accounting for the same link rewrites, no other changes
  remained.

That exercise involved no update to the release branch. Repeat it
against the actual reviewed SHA, then apply the
[API publication instructions](../../project/v0.8-mod-api-publication-runbook.md)
and release metadata in the proper phase. A push to master publishes.

## Repeating the main checks

Use Java 25 and the [testing guide](../../../tools/testing/README.md).
Check which media were found and retain each test identity, skip reason
and result before changing selections. A missing cartridge can make a
failing route disappear. Use an isolated checkout for each source
revision and a private scratch directory for each set of observations.

```bash
python3 tools/testing/maven_queue.py --suite all --forks 2
python3 tools/testing/maven_queue.py --suite all --forks 2 --no-roms
python3 tools/testing/maven_queue.py --suite trace-torture --forks 2 --fill-missing
python3 tools/testing/maven_queue.py -Dmse=off -Pfbz-routes test
python3 tools/testing/maven_queue.py -Dmse=off -Pexhaustive-audit test
python3 tools/testing/maven_queue.py -Dmse=off -Pfull-suite \
  -Dtest=TestS3kDezColdRoutes,TestSlotOccupancyProbe test
python3 -B -m unittest discover -s tools/traces -p 'test_*.py'
```

Recheck the continuous chains, independent starts and
[negative controls](2026-12-15-develop-release-readiness.md#how-to-repeat-the-checks)
separately. Use the specific revision's release workflow for the pilot
and the pinned profile. A rehearsal on a disposable combination cannot
supply the published build's identity.

### Trying a route change on Flying Battery

The [controller probe](../../../tools/traces/TestFbzPadBranches.java)
uses the same fresh Sonic and Tails setup as the two-act tests.
It takes a zero-based input interval, with the end excluded. Trial
zero runs straight through. Each line in the trial file supplies
one alternative from a restore at the start of the interval. Use
`-` for an unchanged replay. For a button change, give the first
input and one or more `length:hexMask` runs. Separate runs with
commas and separate edits with spaces. The bits are 1 for up, 2
for down, 4 for left, 8 for right and hexadecimal 10 for jump.

In a disposable checkout with the verified S3K cartridge and an
empty task directory, try the first 800-pixel correction on the
original inputs. The comparison needs the source with the wider
enemy range.

```bash
set -eu
: "${TASK_DIR:?}"
export TMPDIR="$TASK_DIR"
export JAVA_TOOL_OPTIONS="${JAVA_TOOL_OPTIONS:-} -Djava.io.tmpdir=$TASK_DIR"
probe=src/test/java/com/openggf/game/sonic3k/objects/TestFbzPadBranches.java
test ! -e "$probe"
cp tools/traces/TestFbzPadBranches.java "$probe"
movie=src/test/resources/routes/s3k/fbz1-team-cold-released-fbz2-800.bk2
git show "fbf65ac5dc:$movie" > "$TASK_DIR/before.bk2"
printf '%s\n' '-' '1986=1:10' > "$TASK_DIR/edits.txt"
python3 tools/testing/maven_queue.py -Dmse=off -Pfull-suite \
    -Dtest=TestFbzPadBranches -Dfbz.act=1 -Dfbz.width=800 \
    -Dfbz.begin=1976 -Dfbz.end=2680 "-Dfbz.movie=$TASK_DIR/before.bk2" \
    "-Dfbz.trials=$TASK_DIR/edits.txt" "-Dfbz.output=$TASK_DIR/pads.csv" \
    "-Dopenggf.test.tmpdir=$TASK_DIR" test
cmp tools/traces/TestFbzPadBranches.java "$probe"
```

Compare the first two trials on every output column except the
trial number. If they differ, use fresh runs and investigate the
restore. On `4e636cd1ad` all 676 rows of the control
matched, including the death at 2,651. Trial two changed only
input 1,986 to jump without holding right and completed all 704
updates alive. A player who clears this interval can still
die later. After authoring a route, run the full movie in
`TestFbzActTransitionRoutes` from the first input. No trace row
supplies the game state or the next input.

### Reproducing the player observations

The [snapshot writer](../../../tools/traces/PlayerSnapshotAudit.java)
and [offline reader](../../../tools/traces/compare_player_snapshots.py)
measure the actors before report formatting. They never supply game
state. Use a disposable checkout with the default fixture root. Keep
an unmodified checkout for the release checks. Set `TASK_PARENT`
to an existing disk-backed scratch directory with room for the
observations.

Put the writer beside `TraceFrame.java` in the disposable checkout.
Call `com.openggf.trace.PlayerSnapshotAudit.record(...)` immediately
before each indicated comparison, using these arguments in order.

| Owner | Site | Arguments |
| --- | --- | --- |
| [LiveTraceComparator](../../../src/main/java/com/openggf/trace/live/LiveTraceComparator.java) | `binder.compareFrame(comparisonExpected, ...)` | `trace, comparisonExpected, sprite, actualSidekick` |
| [AbstractTraceReplayTest](../../../src/test/java/com/openggf/tests/trace/AbstractTraceReplayTest.java) | Both `binder.compareFrame(comparisonExpected, ...)` calls | `trace, comparisonExpected, comparedSprite(fixture), actualSidekick` |

For the S1 credits demos, call the same observer at both
`binder.compareFrame(expected, ...)` sites in
[AbstractCreditsDemoTraceReplayTest](../../../src/test/java/com/openggf/tests/trace/AbstractCreditsDemoTraceReplayTest.java).
The arguments are `trace, expected, sprite, null`. Run
`-Ptrace-replay '-Dtest=TestS1Credits*TraceReplay'` for the eight
demos separately. Their rows are visible in the actor report.

For a separate disc diagnostic, the call before `var result = compare(binder, expected(trace, row), sonic);` in
[CdStageTraceComparison](../../../src/main/java/com/openggf/trace/replay/CdStageTraceComparison.java)
uses `trace, expected(trace, row), sonic, null`. The cartridge reader
excludes CD and the S1 credits demos from the digest.

```bash
TASK_DIR=$(mktemp -d "${TASK_PARENT:?}/task-XXXXXXXX")
export TMPDIR="$TASK_DIR"
export JAVA_TOOL_OPTIONS="-Djava.io.tmpdir=$TASK_DIR"
python3 tools/testing/maven_queue.py --suite trace-torture --forks 2 --fill-missing \
  "-Daudit.contact.dir=$TASK_DIR/actors" "-Dopenggf.test.tmpdir=$TASK_DIR" \
  -Daudit.contact.counters=true -Daudit.contact.supports=true -Daudit.contact.random=true \
  -Daudit.contact.interactions=true -Daudit.contact.words=true
python3 tools/traces/compare_player_snapshots.py "$TASK_DIR/actors" \
  --empty-s1-leads 3962 \
  --expected-digest c040e3d2607c4fc84d807de7b8e325dd2cc21b403a1a9482dbcb2d4776e33165
```

Compare the replay reader and the live actor to each original row
separately. The raw report includes missing rows, the first differing
value for each field and an extra count for standing players whose
slot differed. A missing motion sample can agree with one neighbour
or with neither. These counts do not extend the paired selection.
The clock and ring comparison keeps each visit separate.

```bash
python3 tools/traces/compare_player_snapshots.py "$TASK_DIR/actors" \
  --counters > "$TASK_DIR/counters.jsonl"
python3 tools/traces/compare_player_snapshots.py "$TASK_DIR/actors" \
  --actor-rows > "$TASK_DIR/actor-rows.jsonl"
```

Use the [S3K random seed reader](../../../tools/traces/s3k_random_samples.py)
on the same visits. It pairs the observed seed with the original
Player 1 auxiliary record at that row. For two consecutive observations
it looks for a path of up to 128 calls of `Random_Number`
(sonic3k.asm:3024-3041). It reports the first different seed and the
first differences in step counts. An unrecognised transition can be a
reset. Equal endpoints cannot establish which caller ran. Missing
generators and rows without native seeds are outside the comparison.

The animal counts cover original capsule children visible in the
recorded slot data. Each matching child must have the same subtype,
X and Y. The reader counts a matching child in a different slot
separately. It cannot certify objects absent from the recording.

```bash
python3 tools/traces/s3k_random_samples.py "$TASK_DIR/actors" > "$TASK_DIR/random.jsonl"
```

To identify a live caller, limit the next run to the recordings
where the step count differed. In the disposable checkout only,
save the previous seed immediately before updating it in
[GameRng.nextRaw](../../../src/main/java/com/openggf/game/GameRng.java).
Observe the write before returning its result.

```java
long previousDrawSeed = seed;
seed = d1 & MASK32;
com.openggf.trace.PlayerSnapshotAudit.observe(this, previousDrawSeed, seed);
```

For example, repeat the Tails visit in Mushroom Hill in a fresh
output directory.

```bash
segment=s3k/runs/s3k-tails-full-chain-all-emeralds/mhz_2
python3 tools/testing/maven_queue.py --suite segment --segment "$segment" \
  "-Daudit.contact.dir=$TASK_DIR/callers" -Daudit.contact.random=true \
  -Daudit.contact.draws=true "-Dopenggf.test.tmpdir=$TASK_DIR"
python3 tools/traces/s3k_random_samples.py "$TASK_DIR/callers" --draws
```

Check the seed samples against the earlier run. Each entry in
`draws.differences` covers the interval ending at that row.
The reader checks the starting seed, every draw on the active
generator and the ending seed. It keeps visits separate. An empty
list means the live seed stayed put without a call. A null list
means the calls could not explain the interval or the observations
were in different visits. At row 3,732 the engine chose an animal's
art. At 3,733 the list was empty and the seeds agreed again.

For the independent check, start each of the 263 cartridge segments
in its own level context. The list includes the S3K bonus visits. It
excludes special stages and the seven S1 presentation bridges.

```bash
reader=tools/traces/compare_player_snapshots.py
python3 "$reader" --list-starts > "$TASK_DIR/starts.txt"
python3 tools/testing/maven_queue.py --suite segment --segment "@$TASK_DIR/starts.txt" \
  "-Daudit.contact.dir=$TASK_DIR/starts" "-Dopenggf.test.tmpdir=$TASK_DIR"
python3 "$reader" "$TASK_DIR/starts" --empty-s1-leads 3962 \
  --expected-digest 21b9c34ee728e98d14cdf1288cdfaa74703e781fc173cff0cdfafc1082248bad
```

Use a fresh directory for each run and require the replay itself to
succeed. For a new recording inventory, explain the changes before
adopting a new digest.

The [original selection and encoding](2026-12-15-develop-release-readiness.md#reproduce-the-movement-counts)
explain the interrupt boundary and the S1 slots without a live actor.
The expected digest covers the recording paths, row keys, player
identities and ten movement values. The reader also checks routine
and status, and requires all overlapping visits to agree. The identity
of the object under the player needs a separate comparison.

For Sonic CD, include `-Daudit.contact.words=true`. The reader
requires the interaction slot recorded with each sample, even when
the player has left the object. It independently checks the ride
while the standing flag is set. Use the same fresh fleet output.
The reader enumerates
every `scd_stage` recording, checks the original row numbers and
compares the last row of each consecutive group with the same gameplay
counter. Missing, invented or conflicting samples fail the check.

```bash
python3 tools/traces/compare_player_snapshots.py "$TASK_DIR/actors" --cd-stages \
  --expected-digest 76aa912b2f494f58d6023072417790e9a0192ecfc597b59ee5f17d45a9874f05
```

### Repeating the group rewind check

Use fresh disposable checkouts for the main suite and the segment run
at the same revision. A reused `target/test-classes` can contain deleted
tests. Keep the unmodified runs separately. These probes observe or
exercise a restore. Leave them out of the release build.

In the first checkout put [the inventory test](../../../tools/traces/TestRewindGraphInventory.java)
next to `RewindRoundTripHarness` and [the observer](../../../tools/traces/ObservedRestore.java)
next to `ObjectManager`. At the end of `restoreObjectSnapshot`, after
`dormantLayer.forgetLastStates()`, add
`ObservedRestore.record(s, restoreTable);`. Use one empty, absolute
`TASK_DIR` on disk for both checkouts.

```bash
export TMPDIR="$TASK_DIR"
mkdir "$TASK_DIR"/{index,seen,round}
queue=tools/testing/maven_queue.py
python3 "$queue" -Dmse=off -Pfull-suite -Dtest=TestRewindGraphInventory \
  "-Daudit.graph.dir=$TASK_DIR/index" test
python3 "$queue" -Dmse=off -Pfull-suite "-Daudit.graph.dir=$TASK_DIR/seen" test
cp "$TASK_DIR/index/wanted.txt" "$TASK_DIR/round/"
```

In the second checkout put [the trial](../../../tools/traces/TrialGraph.java)
beside `AbstractTraceReplayTest`. Add the instance field
`private final TrialGraph auditTrial = new TrialGraph();` and call
`auditTrial.step(traceDirectory(), comparisonExpected.frame());`
at both comparison sites. The first call goes just before
`observeFrontierAndShouldStop`, the second between the load queue and
dynamic art comparisons.

```bash
export TMPDIR="$TASK_DIR"
python3 tools/traces/compare_player_snapshots.py --list-starts > "$TASK_DIR/starts.txt"
python3 tools/testing/maven_queue.py --suite segment --segment "@$TASK_DIR/starts.txt" \
  "-Daudit.rebuild.dir=$TASK_DIR/round" -Daudit.rebuild.mode=force
python3 tools/traces/compare_rewind_graphs.py "$TASK_DIR/index" "$TASK_DIR/seen" \
  "$TASK_DIR/round" "$TASK_DIR/starts.txt" > "$TASK_DIR/coverage.tsv"
```

The [reader](../../../tools/traces/compare_rewind_graphs.py) distinguishes
a compiled class, a matching caller on the stack during restore and
an object seen in a recording. One trial covers all the objects live
when a requested class first appears. Several classes can trigger it
together. A class can appear in several trials. `NEW` and `SAME`
count fresh and reused instances in the captured slots. The trial
also checks that each restored object is live and counts unexpected
live objects under `EXTRA`. A slot waiting for deletion can be in
the saved state without a live object. Read losses and replacements
alongside the raw files. For reuse or capture alone,
use a fresh directory and set both the mode property and the reader's
`--mode` to `normal` or `capture`. Check Maven's result independently.
A failure after the final trial can still change gameplay.

### Testing the rewind key

Use a disposable checkout with the local media for the selected games.
Set `TASK_DIR` to a new absolute scratch directory on disk.
[TestHeldRewind](../../../tools/traces/TestHeldRewind.java) drives
`GameLoop.step()` with key transitions. The original inputs hold Right
after ten ticks and press Jump for fourteen ticks every 83. The first
jump starts at tick 56. Each rewind update must move back one step.
After release, the test sends the inputs from the original run and
requires the game to advance one update at a time.

```bash
set -eu
: "${TASK_DIR:?}"
export TMPDIR="$TASK_DIR"
export JAVA_TOOL_OPTIONS="${JAVA_TOOL_OPTIONS:-} -Djava.io.tmpdir=$TASK_DIR"
probe=src/test/java/com/openggf/tests/TestHeldRewind.java
test ! -e "$probe"
cp tools/traces/TestHeldRewind.java "$probe"
python3 tools/testing/maven_queue.py -Dmse=off -Pfull-suite \
    -Dtest=TestHeldRewind -Dheld.stages=sonic1:0:0,sonic2:0:0,kis2:0:0,s3k:0:1,R31A \
    -Dheld.length=915 -Dheld.depth=519 "-Dopenggf.test.tmpdir=$TASK_DIR" test
python3 tools/testing/maven_queue.py -Dmse=off -Pfull-suite \
    -Dtest=TestHeldRewind -Dheld.stages=sonic1:0:0,sonic2:0:0,kis2:1:0 \
    -Dheld.length=915 -Dheld.branch=true "-Dopenggf.test.tmpdir=$TASK_DIR" test
cmp tools/traces/TestHeldRewind.java "$probe"
```

Cartridge entries use game, zone and act, starting at zero. Select
Knuckles in Sonic 2 through the Sonic 2 loader with the lock-on image
in the catalogue. Giving the combined image to the regular loader
directly selected the wrong game. A disc entry uses the stage program.
Check the wrapper's media line and require a result for each requested
start. Run this test in its own JVM. `-Dheld.idle=true` leaves the
movement keys alone. The default ten-second allowance refills per act.
Use `-Dheld.budget=unlimited` for longer holds. A test requesting 686
steps on the ten-second setting ran out after 600, as it should.

Read the `REC` line for the actual number of gameplay updates, how
far the player got and any reset of the recording window. A short or
interrupted history can prevent a trial. Check the first `DIFF` in
each direction and the `HELD` totals before counting a pass. Motion
includes both players' positions, subpixels, velocities, flags, routine
and rings. The full comparison also covers animation, camera, the active
ride, its slot, the latched object and the persistent interaction slot.
A released latch can retain a Java reference to an unloaded platform.
The test checks its release flag, ID and slot. It checks every active
ride even if the latch says the player has left.

The second command checks a change of course. The control run
releases both buttons for 50 ticks, starting 83 ticks before the end.
A second start continues with the usual inputs, rewinds 83 updates
and takes the other path. It then rewinds 118 updates across that
decision, repeats it and checks one last tap. Look for three
`CHANGED_OK` lines. An interrupted window or an input change with
no effect on movement leaves this check inconclusive and fails the test.

For the 155-start check I ran each game separately. The following
selectors use zero-based zone and act numbers except for disc program
names. Each start uses a 519-update hold.

| Game | Zone and act selection | Starts | Opening ticks |
| --- | --- | ---: | ---: |
| `sonic1` | Acts 0–2 in zones 0–5 and act 0 in zone 6 | 19 | 915 |
| `sonic2` | Acts 0–1 in zones 0–6, acts 0–2 in zone 7 and act 0 in zones 8–10 | 20 | 915 |
| `kis2` | Same selection as Sonic 2 | 20 | 915 |
| `s3k` | Acts 0–1 in zones 0–11 and act 0 in zones 12 and 23 | 26 | 1,250 |
| Disc | R1, R3, R4, R5, R6, R7 and R8 with each of 1A–1D, 2A–2D, 3C and 3D | 70 | 915 |

For a short recording window I ran a separate trial with
`-Dheld.wait=638 -Dheld.length=850`. The one- and six-update checks
used 915 ticks each and the following selection.

```text
kis2:1:0,kis2:2:1,sonic1:1:1,R11C,R31A,R62C,R71C,s3k:0:1,s3k:12:0,s3k:23:0
```

This is a consistency check against uninterrupted play. For the
comparison with the original games, use their recorded inputs.

### Reproducing the CD observations

Use a disposable checkout on the revision under test and the local
USA disc. Set `CD_NATIVE` to the directory holding the `rehost-*`
groups and `CD_MEDIA` to the directory holding the regional media.
Set `TASK_DIR` to a new absolute scratch directory. The recording
names below refer to the 70 short stages, 28 longer routes and 41
boss movies available on 17 December. The list describes the local
collection. It is separate from the committed stage suite.

```bash
set -euo pipefail
: "${CD_NATIVE:?}" "${CD_MEDIA:?}" "${TASK_DIR:?}"
export TMPDIR="$TASK_DIR"
export JAVA_TOOL_OPTIONS="${JAVA_TOOL_OPTIONS:-} -Djava.io.tmpdir=$TASK_DIR"
probe=src/test/java/com/openggf/game/soniccd/TestCdLocalDynamicAudit.java
test ! -e "$probe"
cp tools/traces/TestCdLocalDynamicAudit.java "$probe"
python3 - "$CD_NATIVE" "$TASK_DIR/list" <<'PY'
from pathlib import Path
import sys
root, output = map(Path, sys.argv[1:])
names = []
for movie in sorted(root.glob("rehost-*/*/movie.bk2")):
    group = movie.parent.parent.name
    if group in ("rehost-fixtures", "rehost-long") or group.startswith("rehost-boss-"):
        if not (movie.parent / "trace" / "physics.csv").is_file():
            raise SystemExit(f"Missing physics rows for {movie.parent.name}")
        names.append(movie.parent.relative_to(root).as_posix())
if len(names) != 139:
    raise SystemExit(f"Expected 139 recordings, found {len(names)}")
with output.open("x", encoding="utf-8") as stream:
    stream.writelines(name + "\n" for name in names)
PY
for pair in observe-0 restore-0 restore-120 reuse-61 restore-600 reuse-600 restore-3600; do
    mode=${pair%-*}
    advance=${pair#*-}
    python3 tools/testing/maven_queue.py -Dmse=off -Pfull-suite \
      -Dtest=TestCdLocalDynamicAudit "-Dopenggf.test.tmpdir=$TASK_DIR" \
      "-Dsoniccd.native.root=$CD_NATIVE" "-Dsoniccd.media.root=$CD_MEDIA" \
      "-Daudit.cd.list=$TASK_DIR/list" "-Daudit.cd.dir=$TASK_DIR/$pair" \
      "-Daudit.cd.mode=$mode" "-Daudit.cd.advance=$advance" test
    python3 tools/traces/compare_cd_actors.py "$TASK_DIR/$pair" "$CD_NATIVE"
done
cmp tools/traces/TestCdLocalDynamicAudit.java "$probe"
rm -- "$probe"
```

The [observer](../../../tools/traces/TestCdLocalDynamicAudit.java) uses
the normal stage boot, input reader and recorded timing. It never
loads player or object values from the comparison. It records each
completed update before attempting a restore. Its sampler captures
when a new instance appears or every 53 completed updates. Each
restore run tests a dynamic class and its parent class together on
first observation and when that pair first appears in the solid
registry. Several pairs can share a capture.

The second run forces immediate reconstruction. The third advances
up to 120 physical rows on a disposable input cursor before rebuilding.
The fourth lets the engine reuse objects where it ordinarily can,
after up to 61 rows. Two runs use the same limit of 600 rows with
and without reuse. The last one discards up to 3,600 rows before
forced reconstruction. Each restores the registry and resumes from the
original movie position. A repeated gameplay counter can put an
interrupt first on resumption. The reader checks the resume index
and discarded length independently, including short tails at the
end of a recording. It checks that the scheduled captures are
present and that each new object's ID and class agree with its
parent record and, for a restore, its request in the same trial.

The [reader](../../../tools/traces/compare_cd_actors.py) pairs each
update with the last native row for the same consecutive gameplay
counter. It checks both ends of the range. It checks the live
interaction byte on every update and the support when standing.
A flipper can have an active latch without a routine ride.
A released latch cannot establish a ride, and a conflicting ride
fails even if the latch points to the expected slot.

The object comparison covers IDs in slots 32 through 127 and the
positions the recording marked as nearby. One mismatch counts the
update once. A restore also checks captured identities against the
rebuilt classes and slots. This cannot establish that every field
of every off-screen object matches the disc. The observer runs only
where explicitly copied. Keep the movies, scratch outputs and media
outside the repository.

### Which object is carrying the player?

For a fresh run include `-Daudit.contact.supports=true` in the
Maven command that writes the snapshots. After checking the movement
digest, run the [support comparison](../../../tools/traces/player_support_positions.py).

```bash
python3 tools/traces/player_support_positions.py "$TASK_DIR/actors" \
  > "$TASK_DIR/support.csv"
```

The reader follows each player's standing slot independently in
the recording and the live game. It uses a position from the same
row, preserving both parent and piece coordinates where the engine
models several solids with one owner. It rejects conflicting visits.
A shared slot number alone cannot identify the object. Two positions
can coincide. Neither proves that a rider was drawn correctly.

A second mode records the occupant at the player's stored slot.
Add `-Daudit.contact.interactions=true` to the same Maven invocation
and use the same output directory.

```bash
python3 tools/traces/player_support_positions.py "$TASK_DIR/actors" --interactions \
  > "$TASK_DIR/interactions.csv"
```

Inspect the recorded slot, current ride, last interaction and present
occupant separately. A negative slot can indicate a manager-owned
contact. A vacant recorded slot, a released reference and an object
under direct control are different cases. Keep raw origins alongside
the corresponding collision point. Neither an empty field nor an
origin difference alone establishes a gameplay bug.

An optional second argument names a directory of full slot dumps
made with `OGGF_SLOT_PROBE=1`, `OGGF_SLOT_PROBE_FULL=1` and
`OGGF_SLOT_PROBE_OUT` set to that directory. This older check works
without the support files. The slot probe printed engine coordinates
only on dumps with a different occupancy or owner. It also used the
parent position. Do not use that selection to estimate a failure rate.

In the Sonic and Tails IceCap recording on `6449a3b9e5`, 327 such
observations had positions on both sides. Of these, 172 matched
directly. In 153 more, the native lower solid sat eight pixels below
the engine's parent. The lower piece has that offset in
`ChildObjDat_8B164` (sonic3k.asm:189503-189508) and in
[`getPieceY`](../../../src/main/java/com/openggf/game/sonic3k/objects/IczSwingingPlatformObjectInstance.java).
The other two exposed a real error on the
[Act 2 sinking platform](../validation/levels/s3k-icz-act2.md).
Tails's position and status still matched.

## Changes by area

The 136 entries identify the revision reviewed for each fix or check.
The branch column records whether that commit is an ancestor of
GitHub `develop` at `90fe1e5b0a`. A later merge may also
include other changes. Each PR links to the focused results and limits.

### Player movement and campaign progress

| PR | Reviewed commit | In branch | Change |
| --- | --- | --- | --- |
| [#791](https://github.com/OpenGGF/OpenGGF/pull/791) | `a89682b753` | Yes | Restore the Hidden Palace entry and save the correct Sky Sanctuary act after rewind |
| [#794](https://github.com/OpenGGF/OpenGGF/pull/794) | `2202e57a9e` | Yes | Keep Flying Battery platforms attached through the Act 2 handoff |
| [#795](https://github.com/OpenGGF/OpenGGF/pull/795) | `ea06214c77` | Yes | Match cartridge contact, barrier lifetime and Tails facing on the release routes |
| [#798](https://github.com/OpenGGF/OpenGGF/pull/798) | `9e9c67b9c0` | Yes | Read the live Sonic 3 & Knuckles camera limits for falls and reverse gravity |
| [#799](https://github.com/OpenGGF/OpenGGF/pull/799) | `4527e990df` | Yes | Let Doomsday reach the ending after a skipped fresh entrance |
| [#802](https://github.com/OpenGGF/OpenGGF/pull/802) | `63bae83dee` | Yes | Keep the temporary carrier on the original Mushroom Hill flight path |
| [#804](https://github.com/OpenGGF/OpenGGF/pull/804) | `efdb72cc54` | Yes | Check player movement through the Death Egg interrupt |
| [#805](https://github.com/OpenGGF/OpenGGF/pull/805) | `5052820ea7` | Yes | Keep Hydrocity geyser motion, splash lifetime and freed slots in step |
| [#806](https://github.com/OpenGGF/OpenGGF/pull/806) | `ef23a9e466` | Yes | Apply gravity to the first Mushroom Hill pollen step at zero speed |
| [#808](https://github.com/OpenGGF/OpenGGF/pull/808) | `0dd1809600` | Yes | Give Mushroom Hill pulley handles their own turn and disarm flashing spikes |
| [#812](https://github.com/OpenGGF/OpenGGF/pull/812) | `3cc1cc497c` | Yes | Keep IceCap miniboss hazards in their allocated slots and restore snow after the emitter leaves |
| [#813](https://github.com/OpenGGF/OpenGGF/pull/813) | `54da3b3572` | Yes | Keep recovered S3K rings in their slots through the last sparkle draw |
| [#817](https://github.com/OpenGGF/OpenGGF/pull/817) | `9c2ca7fc7d` | Yes | Keep saved lives and the resume level through special stages and Hidden Palace |
| [#818](https://github.com/OpenGGF/OpenGGF/pull/818) | `ef8dbc45cb` | Yes | Let the bonus stars finish their last update before restarting the level |
| [#820](https://github.com/OpenGGF/OpenGGF/pull/820) | `5cacb0773f` | Yes | Check Mushroom Hill from the first input through the Flying Battery handoff |
| [#821](https://github.com/OpenGGF/OpenGGF/pull/821) | `c7c68447f0` | Yes | Keep Hydrocity’s water column in its slot through the end sign |
| [#823](https://github.com/OpenGGF/OpenGGF/pull/823) | `0b5ceabe89` | Yes | Keep Carnival Night’s temporary carrier in place and release the spinning top on exit |
| [#824](https://github.com/OpenGGF/OpenGGF/pull/824) | `11eeead375` | Yes | Follow three wide Sandopolis boss routes through the walk into Lava Reef |
| [#827](https://github.com/OpenGGF/OpenGGF/pull/827) | `ee5565c4a8` | Yes | Stop the extra Death Egg spike rebound and keep the head on the correct frame |
| [#831](https://github.com/OpenGGF/OpenGGF/pull/831) | `2d732ebc86` | Yes | Match Sandopolis catch-up flight, door contact and the first death on all four cartridge routes |
| [#832](https://github.com/OpenGGF/OpenGGF/pull/832) | `2be5656679` | Yes | Keep Mystic Cave’s sliding spikes loaded through the camera crossing |
| [#835](https://github.com/OpenGGF/OpenGGF/pull/835) | `df8642268f` | Yes | Dispatch lost rings in their object slots in Sonic 1, Sonic 2 and lock-on |
| [#836](https://github.com/OpenGGF/OpenGGF/pull/836) | `2b293dfb11` | Yes | Keep the Metallic Madness door and falling panel on their recorded paths |
| [#837](https://github.com/OpenGGF/OpenGGF/pull/837) | `0ced52691e` | Yes | Run Sky Chase shots, riders and jets in their own slots |
| [#838](https://github.com/OpenGGF/OpenGGF/pull/838) | `7c65806da1` | Yes | Keep Sonic 1 lost rings on the recorded paths across all six zones |
| [#839](https://github.com/OpenGGF/OpenGGF/pull/839) | `9c88ac9d09` | Yes | Hold ordinary Sonic 3 & Knuckles objects during the death fall |
| [#840](https://github.com/OpenGGF/OpenGGF/pull/840) | `4ae44e0751` | Yes | Let the IceCap spike take the shield on its own turn |
| [#841](https://github.com/OpenGGF/OpenGGF/pull/841) | `0f6a0f88bb` | Yes | Give Caterkiller Jr. pulses their place in the object table |
| [#842](https://github.com/OpenGGF/OpenGGF/pull/842) | `6673d21b63` | Yes | Release falling Angel Island logs when the cartridge stops drawing them |
| [#843](https://github.com/OpenGGF/OpenGGF/pull/843) | `9fbbd4901e` | Yes | Fix the ring bounces after Mantis and Bubbles leave Marble Garden |
| [#844](https://github.com/OpenGGF/OpenGGF/pull/844) | `10f12cd719` | Yes | Keep the last visible Sky Chase shot on screen as the Tornado moves |
| [#845](https://github.com/OpenGGF/OpenGGF/pull/845) | `d121ef5401` | Yes | Fix Sonic CD object order in Palmtree Panic and Quartz Quadrant and catch one-ring replay errors |
| [#846](https://github.com/OpenGGF/OpenGGF/pull/846) | `321490d7fa` | Yes | Let the first dropped ring release the spill after a solid hit in Sonic 3 & Knuckles |
| [#847](https://github.com/OpenGGF/OpenGGF/pull/847) | `4a8a007162` | Yes | Allocate Sonic 2 enemies in cartridge order when the camera turns back |
| [#848](https://github.com/OpenGGF/OpenGGF/pull/848) | `f62c4da768` | Yes | Keep Marble Zone fire motion and the last animation step when a ring reuses its slot |
| [#849](https://github.com/OpenGGF/OpenGGF/pull/849) | `4ffb408d56` | Yes | Compare the final playable bonus update and identify Sonic 1 presentation bridges |
| [#850](https://github.com/OpenGGF/OpenGGF/pull/850) | `33a47a7667` | Yes | Keep Hydrocity bubbles, conveyors, bar pieces and badniks in their cartridge slots |
| [#851](https://github.com/OpenGGF/OpenGGF/pull/851) | `a309c1f467` | Yes | Release a dying rider on the supporting arm’s turn and clear Tails’ roll |
| [#852](https://github.com/OpenGGF/OpenGGF/pull/852) | `40723bc89e` | Yes | Keep Hydrocity’s live objects and lift the player on the carrier’s turn |
| [#854](https://github.com/OpenGGF/OpenGGF/pull/854) | `d9916c49f4` | Yes | Carry the signpost through results and let Hydrocity's blades reach the floor |
| [#858](https://github.com/OpenGGF/OpenGGF/pull/858) | `8e14b7e29f` | Yes | Give the S3K capsule button its own contact turn and preserve opening order |
| [#859](https://github.com/OpenGGF/OpenGGF/pull/859) | `12d69fc6eb` | Yes | Correct the first falling platform piece, broken rocks and IceCap contact |
| [#863](https://github.com/OpenGGF/OpenGGF/pull/863) | `20dadb039e` | Yes | Restore Launch Base collapse, signpost and sparkle timing |
| [#865](https://github.com/OpenGGF/OpenGGF/pull/865) | `a9162293d2` | Yes | Move the Wing Fortress deck and catapult on the correct turns |
| [#866](https://github.com/OpenGGF/OpenGGF/pull/866) | `266a4ad90a` | Yes | Keep the standing rider on the Ice Cap sinking platform |
| [#867](https://github.com/OpenGGF/OpenGGF/pull/867) | `63c757a91a` | Yes | Start the Sky Sanctuary bridge countdown when a player lands |
| [#870](https://github.com/OpenGGF/OpenGGF/pull/870) | `3c47ef29d9` | Yes | Keep the push block in control when Sonic crosses the Marble Zone overlap |
| [#878](https://github.com/OpenGGF/OpenGGF/pull/878) | `33d3a883eb` | Yes | Keep Oil Ocean launcher transfers intact across rewind |
| [#879](https://github.com/OpenGGF/OpenGGF/pull/879) | `d3a53a8701` | Yes | Keep the Death Egg core’s explosions attached during the escape |
| [#880](https://github.com/OpenGGF/OpenGGF/pull/880) | `41f98dd1f9` | Yes | Only draw for Mushroom Hill pollen that can spawn |
| [#881](https://github.com/OpenGGF/OpenGGF/pull/881) | `14399597ee` | Yes | Keep the new level’s own frame counter when a replay includes the load |
| [#882](https://github.com/OpenGGF/OpenGGF/pull/882) | `26accb17f9` | Yes | Record the actual twisting loop when Marble Garden takes control |
| [#883](https://github.com/OpenGGF/OpenGGF/pull/883) | `5d336a3d3b` | Yes | Clear retained platform contacts on a full level load |
| [#884](https://github.com/OpenGGF/OpenGGF/pull/884) | `134b6a7383` | Yes | Restore Super Tails’ Death Egg hit and retire Chainspike in slot order |
| [#886](https://github.com/OpenGGF/OpenGGF/pull/886) | `da8c80d1e7` | Yes | Keep Mushroom Hill grips, wind, damage and boss parts in object order |
| [#887](https://github.com/OpenGGF/OpenGGF/pull/887) | `e7beb39d72` | Yes | Start the Carnival Night escape on the scatter and restore the ship on rewind |
| [#888](https://github.com/OpenGGF/OpenGGF/pull/888) | `6640100fe9` | Yes | Finish Hydrocity’s fan spin and boss movement on the last hit |
| [#889](https://github.com/OpenGGF/OpenGGF/pull/889) | `f28dc40010` | Yes | Exercise Sonic CD’s opening jump and rewind in all 70 stages at five widths |
| [#890](https://github.com/OpenGGF/OpenGGF/pull/890) | `e69e0ecd4a` | Yes | Scatter Hidden Palace’s emerald sparkles on the correct updates |
| [#891](https://github.com/OpenGGF/OpenGGF/pull/891) | `0a707b7fc4` | Yes | Apply Carnival Night’s spinning top hit on the miniboss turn |
| [#892](https://github.com/OpenGGF/OpenGGF/pull/892) | `c428b6f7cb` | Yes | Keep Lava Reef Fireworms and flames in object order |
| [#893](https://github.com/OpenGGF/OpenGGF/pull/893) | `4854f845fb` | Yes | Give Hydrocity’s miniboss rockets and exhausts their own turns |
| [#894](https://github.com/OpenGGF/OpenGGF/pull/894) | `770db4d07a` | Yes | Match Lava Reef boulder movement and crusher debris to the cartridge |
| [#895](https://github.com/OpenGGF/OpenGGF/pull/895) | `7461564a41` | Yes | Release Marble Garden’s drill, cockpit and escape effects in slot order |
| [#896](https://github.com/OpenGGF/OpenGGF/pull/896) | `491b16eea3` | Yes | Run floating capsule contacts and animal releases in cartridge order |
| [#897](https://github.com/OpenGGF/OpenGGF/pull/897) | `f404f9e92d` | Yes | Apply the recorded Angel Island handoff checks in the segment localizer |
| [#898](https://github.com/OpenGGF/OpenGGF/pull/898) | `7916c31460` | Yes | Keep Sonic CD act completion and boss escapes working through rewind |
| [#899](https://github.com/OpenGGF/OpenGGF/pull/899) | `5ddcff3ec0` | Yes | Keep Sonic CD ring loss and boss hits in disc order |
| [#900](https://github.com/OpenGGF/OpenGGF/pull/900) | `6ceedde8f6` | Yes | Restore Sonic CD platforms, launches and hazards after rewind |
| [#901](https://github.com/OpenGGF/OpenGGF/pull/901) | `c60ff0b739` | Yes | Restore Stardust Speedway fireflies and dispatch race sparks in disc order |
| [#902](https://github.com/OpenGGF/OpenGGF/pull/902) | `d60010a22c` | Yes | Keep the Palmtree Panic swing and Collision Chaos chase intact after rewind |
| [#903](https://github.com/OpenGGF/OpenGGF/pull/903) | `755a0e1c16` | Yes | Restore broken walls, floors and glass in their original Sonic CD slots |
| [#904](https://github.com/OpenGGF/OpenGGF/pull/904) | `6966d26dcc` | Yes | Stop Metallic Madness rewinds dropping platforms and live hazards |
| [#905](https://github.com/OpenGGF/OpenGGF/pull/905) | `64d5eabe2c` | Yes | Keep Sonic CD drums and spark damage in time with the animated tiles |
| [#906](https://github.com/OpenGGF/OpenGGF/pull/906) | `980e22e863` | Yes | Keep Sonic on Quartz Quadrant platforms and Wacky Workbench seesaws after rewind |
| [#907](https://github.com/OpenGGF/OpenGGF/pull/907) | `be0be69c67` | Yes | Restore Tidal Tempest hazards and keep the next boss hit in time after rewind |
| [#908](https://github.com/OpenGGF/OpenGGF/pull/908) | `ac9d971e68` | Yes | Keep Big Arm’s camera limits and final explosions in cartridge order |
| [#909](https://github.com/OpenGGF/OpenGGF/pull/909) | `28657473bd` | Yes | Keep released animals in their slots through the final turn |
| [#910](https://github.com/OpenGGF/OpenGGF/pull/910) | `f6c82125fb` | Yes | Keep the Launch Base launcher dormant when Knuckles passes above it |
| [#911](https://github.com/OpenGGF/OpenGGF/pull/911) | `29bcae0ccd` | Yes | Restore Sonic CD controls after rewind and keep Good Future progress |
| [#912](https://github.com/OpenGGF/OpenGGF/pull/912) | `5b44018337` | Yes | Keep Wacky Workbench’s electric floor and bounce platforms in time after rewind |
| [#913](https://github.com/OpenGGF/OpenGGF/pull/913) | `4b2bdd8a0c` | Yes | Keep the Sonic 2 Special Stage entrance open after a rewind |
| [#914](https://github.com/OpenGGF/OpenGGF/pull/914) | `1e23aacfa8` | Yes | Prevent an Aquatic Ruin rewind crash while Sonic is Super |
| [#915](https://github.com/OpenGGF/OpenGGF/pull/915) | `51ef8f89a3` | Yes | Keep the Launch Base laser and tunnel exhaust in play after rewind |
| [#916](https://github.com/OpenGGF/OpenGGF/pull/916) | `211f1d5b6b` | Yes | Keep Sonic’s shield visible after a second pickup and a rewind |
| [#917](https://github.com/OpenGGF/OpenGGF/pull/917) | `77eeeb0340` | Yes | Keep Madmole’s body in the right slot when rewinding Mushroom Hill |
| [#918](https://github.com/OpenGGF/OpenGGF/pull/918) | `68ada4b153` | Yes | Bring Amy back when rewinding past the Collision Chaos chase |
| [#919](https://github.com/OpenGGF/OpenGGF/pull/919) | `3c6a3c72be` | Yes | Resume Launch Base’s arena countdown after rewind |
| [#921](https://github.com/OpenGGF/OpenGGF/pull/921) | `0799ecca15` | Yes | Keep the camera lock and a single boss ship on rewind in Hydrocity and IceCap |
| [#922](https://github.com/OpenGGF/OpenGGF/pull/922) | `e05c958bc0` | Yes | Keep rewind running as Metal Sonic leaves Collision Chaos |
| [#923](https://github.com/OpenGGF/OpenGGF/pull/923) | `865b9f2c28` | Yes | Release Sonic and Tails when the Angel Island log bridge falls |
| [#924](https://github.com/OpenGGF/OpenGGF/pull/924) | `65461e725a` | Yes | Resume the Death Egg launch after a rewind |
| [#925](https://github.com/OpenGGF/OpenGGF/pull/925) | `b5f4999210` | Yes | Bring the floor bounce back after rewinding out of Wacky Workbench’s boss fight |
| [#926](https://github.com/OpenGGF/OpenGGF/pull/926) | `bdf099c12c` | Yes | Keep Metropolis cogs turning with the right platforms after rewind |
| [#927](https://github.com/OpenGGF/OpenGGF/pull/927) | `fdde2cd984` | Yes | Keep carried shields on screen when the level camera moves into place |
| [#928](https://github.com/OpenGGF/OpenGGF/pull/928) | `b9976f0f22` | Yes | Resume a partner’s flight, jump or glide after rewind |
| [#929](https://github.com/OpenGGF/OpenGGF/pull/929) | `a9699de387` | Yes | Keep Caterkiller pieces moving after a rewind in Marble Zone |
| [#930](https://github.com/OpenGGF/OpenGGF/pull/930) | `dc85fb96cc` | Yes | Start both Doomsday entries from level select without overflowing the art queue |
| [#932](https://github.com/OpenGGF/OpenGGF/pull/932) | `efb773492b` | Yes | Keep a replacement object from inheriting a player after rewind |
| [#937](https://github.com/OpenGGF/OpenGGF/pull/937) | `6658a84039` | Pending | Restore the wide Flying Battery team routes past the visible TechnoSqueeks |

### Other player and creator changes

| PR | Reviewed commit | In branch | Change |
| --- | --- | --- | --- |
| [#752](https://github.com/OpenGGF/OpenGGF/pull/752) | `79bdeae9fb` | Yes | Keep borrowed ROM handles and terrain mappings safe inside mod callbacks |
| [#788](https://github.com/OpenGGF/OpenGGF/pull/788) | `5bb29aceb4` | Yes | Verify race finishes, game overs and cartridge changes on reused workers |
| [#789](https://github.com/OpenGGF/OpenGGF/pull/789) | `788ffab17e` | Yes | Ship the missing creator art and verify all 22 exported projects |
| [#790](https://github.com/OpenGGF/OpenGGF/pull/790) | `a518ee5801` | Yes | Keep rebuilt mod fixtures valid across first API publication |
| [#792](https://github.com/OpenGGF/OpenGGF/pull/792) | `880fbcaa5c` | Yes | Keep the Casino Night launcher visible and use available sidekick art in Sonic 2 |
| [#793](https://github.com/OpenGGF/OpenGGF/pull/793) | `2c84f4fd12` | Yes | Exercise prepared loads, rollback and live FM switching before release |
| [#797](https://github.com/OpenGGF/OpenGGF/pull/797) | `d937482148` | Yes | Keep the Emerald Hill drill in Stageplay poses and check the setup guide at five widths |
| [#800](https://github.com/OpenGGF/OpenGGF/pull/800) | `18ce47394a` | Yes | Keep the Hidden Palace lobby at its spawn while the host holds controls |
| [#801](https://github.com/OpenGGF/OpenGGF/pull/801) | `4eb05d88ac` | Yes | Finish the Sonic 3 & Knuckles object scan with Hidden Palace |
| [#807](https://github.com/OpenGGF/OpenGGF/pull/807) | `d5b9fbab50` | Yes | Translate the FM core shortcut in all bundled languages |
| [#809](https://github.com/OpenGGF/OpenGGF/pull/809) | `bb91f20225` | Yes | Draw the stock S3K lives counter from the cartridge above 99 |
| [#810](https://github.com/OpenGGF/OpenGGF/pull/810) | `ae50fbc537` | Yes | Award the Slot Machine Continue once and carry it through the checkpoint |
| [#811](https://github.com/OpenGGF/OpenGGF/pull/811) | `8c7d59eef4` | Yes | Keep stock fan platforms and bubbles restorable inside a creator callback |
| [#816](https://github.com/OpenGGF/OpenGGF/pull/816) | `c26f74fc9c` | Yes | Keep Sonic 2's Emerald and failure letters moving through the last ring check |
| [#825](https://github.com/OpenGGF/OpenGGF/pull/825) | `c4658ac7cc` | Yes | Keep Sonic 1 sound requests and the stop command faithful in the comparison host |
| [#829](https://github.com/OpenGGF/OpenGGF/pull/829) | `c33ec75353` | Yes | Restore Sonic 2 music on the last jingle service and finish the fade before accepting rings |
| [#830](https://github.com/OpenGGF/OpenGGF/pull/830) | `883c38b1eb` | Yes | Match Sonic 2 note cutoffs on held passes and follow the cartridge’s PSG tone pointers |
| [#855](https://github.com/OpenGGF/OpenGGF/pull/855) | `bac0aabcb5` | Yes | Keep Sonic 2 effect keys and the music fade through an extra life |
| [#856](https://github.com/OpenGGF/OpenGGF/pull/856) | `5b18fd7f67` | Yes | Build the mod registration and catalog checks for the selected API |
| [#864](https://github.com/OpenGGF/OpenGGF/pull/864) | `8bd6585660` | Yes | Keep Sonic CD backup RAM safe when a save is temporarily unreadable |
| [#871](https://github.com/OpenGGF/OpenGGF/pull/871) | `d917e9c97b` | Yes | Show room visibility and who sees Time Attack results before hosting |
| [#872](https://github.com/OpenGGF/OpenGGF/pull/872) | `74a9f36aff` | Yes | Protect cartridge saves if a slot changes while Data Select is open |
| [#873](https://github.com/OpenGGF/OpenGGF/pull/873) | `0bad6d50ea` | Yes | Keep settings and Discord opt-outs when configuration files are unreadable |

### Release and diagnostic tools

| PR | Reviewed commit | In branch | Change |
| --- | --- | --- | --- |
| [#796](https://github.com/OpenGGF/OpenGGF/pull/796) | `d6e60be1ed` | Yes | Restore release checks and fail publication on policy or build failure |
| [#803](https://github.com/OpenGGF/OpenGGF/pull/803) | `e9560fe222` | Yes | Restore the native comparison, S2 pressure and isolated benchmark runners |
| [#814](https://github.com/OpenGGF/OpenGGF/pull/814) | `ff2933709b` | Yes | Check staged gitlinks and stop delivery on hidden submodule changes |
| [#815](https://github.com/OpenGGF/OpenGGF/pull/815) | `b37fa3b748` | Yes | Check queued trace examples and explain retired lean builds before scheduling |
| [#822](https://github.com/OpenGGF/OpenGGF/pull/822) | `963859d2b1` | Yes | Check the tested commit, compiled classes and Surefire reports before reusing a run |
| [#826](https://github.com/OpenGGF/OpenGGF/pull/826) | `30d60f9c17` | Yes | Check diagnostic capture outputs and pair original frames at the same event |
| [#828](https://github.com/OpenGGF/OpenGGF/pull/828) | `7aee43aa41` | Yes | Compare deferred slot dumps and keep each replay’s evidence separate |
| [#857](https://github.com/OpenGGF/OpenGGF/pull/857) | `4eba07cc3f` | Yes | Keep the last cartridge update in fixed-controller S3K comparisons |
| [#860](https://github.com/OpenGGF/OpenGGF/pull/860) | `564cb97480` | Yes | Verify the GitHub remote before publishing a release |
| [#861](https://github.com/OpenGGF/OpenGGF/pull/861) | `eabe0edd51` | Yes | Give the Mushroom Hill pulley rewind tests their own session |
| [#875](https://github.com/OpenGGF/OpenGGF/pull/875) | `b0fd6bfe1a` | Yes | Keep player settings and Discord opt-outs when upgrading a native build |
| [#876](https://github.com/OpenGGF/OpenGGF/pull/876) | `12a0e534fc` | Yes | Give creators build instructions that match the exported SDK |
| [#935](https://github.com/OpenGGF/OpenGGF/pull/935) | `becc10141c` | Pending | Include Post Two Ambush in the all-mods Java download |
