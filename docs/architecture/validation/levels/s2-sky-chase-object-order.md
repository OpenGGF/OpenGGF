# Sky Chase object order

## Sonic 2 and Knuckles in Sonic 2, 16 December 2026

A missed enemy can change the path of a lost ring. Later hits reuse
the vacant slot, and its number sets the phase of the floor probe. Five
original recordings exercise Sky Chase at 320 pixels, including a
restart, a level select and the continuous campaigns.

| Object | Contract | Control |
| --- | --- | --- |
| Balkiry | ObjAC_Init (s2.asm:77394-77404) requests the jet on the parent's first turn. | Two adjacent parents get their slots first. An exhausted tail leaves a flying parent. Restore the pair during flight and check the jet still follows the same parent. |
| Turtloid | A rider goes with its parent across the coarse left edge. Touch_KillEnemy (s2.asm:85514-85535) gives the explosion the rider's slot. | Test the edge with an offset rider, then the earlier animal slot and the score object on its next pass. |
| Turtloid shot | loc_37ABE (s2.asm:75158-75170) starts the search at the first free slot. | A lower slot waits until the next pass. Keep the shot's native ID as it moves. |
| Nebula | Obj98_Init (s2.asm:74790-74799) initializes the projectile before the first visibility decision. | An offscreen bomb lives through initialization and its first submission. Check the lifetime again after rewind. |
| Flying group | Obj_DeleteBehindScreen (s2.asm:73099-73109) tests the left edge. | Crossing the right edge alone keeps the parent and jet alive. Competition retains its separate branch. |

## Recorded outcome

A temporary same-slot observer checked the 29,229 physical rows from
the five recordings, including two interrupted rows with rings. The
previous version missed 1,759 samples, produced 1,759 extras and
differed in 573 more. With the lifetime and allocation corrections
all 7,765 moving and 150 collected samples agree on slot, position,
fractions, velocity and state. In the lock-on replay the ring at row
803 now occupies slot 26. Slot 40 is still occupied on rows 3,708 and
3,709 and is vacant at 3,710.

Across the six object IDs, nearby slot, type and position differences
fell from 36,826 to four in 82,825 observations. Complete dumps with
a difference fell from 554 to 17 of 614. A separate experiment using
the pre-scroll camera for sprite visibility cleared the four nearby
differences and six dumps. The other eleven dumps involve returning
past a still-live placement. The object changes here cover neither
the camera copy nor placement on reverse travel. Alternate widths,
other inputs and competition play remain outside the recording check.
