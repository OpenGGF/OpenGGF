# Sonic 1 lost rings and the objects that share their slots

## REV01 at 320 pixels, 16 December 2026

The object table sets the order of updates. A ring checks the floor on
one pass in four, selected by its slot. A projectile, countdown or moving
platform that leaves a free slot on the wrong pass can change a bounce
long after the player has left that object behind.

| Crossing in the original recording | Distinguishing observation | Production check |
| --- | --- | --- |
| Green Hill 1, row 552 | Slot 53 reaches X $FFB5 at Y 962 with vertical speed 588. The old probe bounced at 957. | Use the cleared tail of the interleaved layout row. Check the last foreground column and the start of the background separately. Keep authored maps on their decoded layout. |
| Green Hill 3, second visit | At 3,561 the 19 rings take slots 39, 41, 43–45 and 114–127. | The green Newtron shoots at age 61 and leaves at 141. Its missile initializes on its own turn before its first movement. All 200 nearby missile observations and 107 complete dumps from 800 through 3,600 agreed. |
| Labyrinth 1, 3 and 4 | Breathing at 4,844 removes the first number on its next air check at 4,856. The Act 4 pickup at 4,973 leaves the displayed number alive through 5,013. | Reset the fixed generator on the music-resume path. Check remaining air during the number's rise, then let its display timer finish. Exercise the last wobble and both sides of the transition. |
| Labyrinth and Spring Yard | Each moving group uses its own base, door or pivot. A wrong anchor can leave a live hazard in the next window. | Exercise both edges of the range check and the separate wheel case. Repeat the second Spring Yard 2 crossing. Counting returning copies alone admitted a spurious Crabmeat hit at 2,191. |
| Spring Yard 3 | The unflagged door at ($1BB8,$0549) stays in slot 38. A second visit needs slot 51 at 7,041–7,074 and 7,108–7,149. The hit at 7,929 then takes slot 53. | Only entries with a loaded bit suppress another visit. Restore the source index of each live copy on rewind. A turn near X zero must leave the first entry alone. Star Light 2 checks that boundary with a 16-ring spill. |
| Star Light 3 | All 706 nearby bomb and explosion samples agree. | A fragment starts with the bomb's visibility until the first submitted animation frame. Its lifetime and the order in which the spill owner runs have independent checks. |
| Scrap Brain 1 | Four platforms from the same eight-member conveyor used to outlast the rest as the camera crossed $E80 to $E7F. | Test the whole group against its base. All 11,854 raw slot assignments agree, with 14 velocity or position differences during the interrupted update at 5,547 and none on completion. |
| Scrap Brain 2 | Row 6,968 has velocity (+256,−768). The next X is 5,417. At 7,094 the ring in slot 70 reaches (5,863,999) with vertical speed 40. | Reverse the horizontal component on the flat and keep the cannonball until its fuse goes. All 29 birth and explosion pairs and 1,020 ring samples in four slots across the completed passes from 7,058 through 7,313 agree. |

## Evidence and limits

The isolated change based on `acc9650853` passed 333 focused cases,
five replay or campaign cases and 19 standalone complete-run segments
without skips. The targeted tests include live placement, rewind,
the native map loader and the changed object owners.

For the combined check, add the injury dispatch order and the earlier
death-display correction. Compare the 44 ordinary Sonic 1 segments with
the same power-on inputs, keeping each loss in its original slot. On
387,433 physical rows there were 3,915 repeated gameplay counters. Take
the last observation of each counter for the completed pass. All 304,036
moving samples there agreed on position, both fractions and velocity.
Five stationary owners awaiting their first turn were checked separately.

The raw check still finds differences on 15 interrupted rows. A collected
sparkle in Marble 3 lasts one extra update. It is outside the moving
count. A separate Green Hill 3 visit still differs in unrelated object
identity at 1,531. These checks leave other widths, revisions, player
inputs, decorative slots and the intermediate state of an interrupted
object loop open. A match on the player's route alone cannot settle any
of those questions.
