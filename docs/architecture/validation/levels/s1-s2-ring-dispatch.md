# Ring loss during object dispatch

## Ordinary cartridge levels · 16 December 2026

An injury claims one free slot. That object becomes the first ring when
its turn arrives. It takes the remaining free slots in ascending order,
including slots below its own. A child behind the cursor cannot move
until the next pass. A child ahead of it can move immediately. The
slot also sets the phase of later floor checks.

* In Sonic 1, HurtSonic (docs/s1disasm/_incObj/Sonic ReactToItem.asm:375-385)
  creates the owner. ExecuteObjects (docs/s1disasm/_inc/ExecuteObjects.asm:10-30)
  reaches RLoss_Count (docs/s1disasm/_incObj/25, 37 Rings.asm:234-254)
  before objects in later slots can leave.
* In Sonic 2, HurtCharacter (s2.asm:85604-85622) and Obj37_Init
  (s2.asm:25125-25147) have the same split. The post-camera loader
  follows RunObjects in Level_MainLoop (s2.asm:5095-5112). The matching
  lock-on routines are in `docs/kis2disasm/s2.asm` at 88901–88923,
  25725–25747 and 5418–5435 on `c336fede`.
* A direct hit from a later object can put the owner behind the cursor.
  Until its first update it has no fan velocity. If admission fails the
  player keeps the rings. Outside the native object pass an immediate
  spill request still runs immediately.

## What distinguishes the two orders

| Route and row | Before | Verified change |
| --- | --- | --- |
| Star Light Act 3, 3,249–3,250 | Waiting until the end of the pass gave fan member 15 slot 81. Its first downward probe ran two updates early. | Owner 53 runs while the explosion still occupies 81. The ring takes 95 and bounces at 3,255. The cartridge is partway through the object pass on 3,249. |
| Knuckles in Sonic 2, Casino Night Act 2, 690–944 | Camera placement claimed slots ahead of the fan. Row 692 was the first of 253 with different movement, even pairing rings without slot numbers. | All 2,746 observations of the spill and all 6,846 in the segment agree by slot on independent and continuous playback. Slot 37 reaches (791, 1,399) at speed (−848, −480) on 692. |
| Mystic Cave Act 2, 877 | Fourteen children appeared early. | The spike leaves one stationary owner in slot 23. |
| Oil Ocean Act 1, 1,231 | Ten children appeared early. | The owner waits in slot 16. |
| Oil Ocean 5,368, Metropolis 2 6,024, Metropolis 3 5,180 and lock-on Metropolis 1 2,420 | The recorded interrupt catches the ring loop while it is running. | Across these four inputs 54 observations still differ and 16 appear only in Java. All agree at completion. |

The [behavioral tests](../../../../src/test/java/com/openggf/level/rings/TestLostRingObjectInstance.java)
cover both orders of damage, a disappearing earlier object, a later
retirement, monitor placement, exhaustion and a spill outside dispatch.
All six new cases exposed the old order on the affected path. The
separate first-act Mystic Cave mount and Sky Chase lifetimes need
their own checks.

The Sonic 2 and lock-on comparison used seven independent recordings
from `acc9650853` with the new dispatch order, then repeated the
lock-on campaign. All 81,206 completed ring observations in those
independent starts agreed. For Star Light the combined check also
included the corrected offscreen fragment lifetime. A separate control
changed fragment retirement alone and left all four ring logs identical.
The cartridge observations came from the unshifted power-on movies.
A completed observation is the last row with the same gameplay counter
before it advances, within the recorded level. A difference at an
earlier interrupt remains a difference at that input.

Competition uses separate participant slots. The spawner-first CD
layout and the retained collision list in Sonic 3 & Knuckles have
separate dispatch paths. These results leave those paths, other widths
and unrecorded approaches outside the comparison.
