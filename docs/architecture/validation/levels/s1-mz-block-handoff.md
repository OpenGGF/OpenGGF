# Marble Zone block handoff

## Why the slot matters

A player can stand on two objects with the same top surface in
successive updates. The position alone does not identify the one
that owns the ride. In the Sonic 1 complete run with emeralds,
Marble Zone 2 segment `mz2_3`, the player moved left from the
moving block onto the one drifting on lava. At `2e18695232` all
nine player positions matched on updates 8314 through 8322. The
last object claiming the ride in the engine was still the moving
block. The recording switched from slot 54 to 34 on 8314.

## Contact order

* `Solid_ResetFloor` (_incObj/sub SolidObject.asm:353-370) clears
  the previous owner's standing bit and second routine. The moving
  block's main routine remains 4. A top platform's `Plat_NoCheck`
  (_incObj/sub PlatformObject & SlopeObject.asm:67-79) would also
  lower the old routine from 4 to 2.
* `MBlock_StandOn` (_incObj/52 Moving Blocks.asm:80-98) checks the
  old bounds, moves, then carries. It makes no new landing check.
  On 8323 the player leaves the moving block's range. That block
  clears the player's standing flag. The push block has already
  run and still has its bit set.
* On 8324 the player is airborne. `PushB_SolidAction`
  (_incObj/33 MZ, LZ Pushable Blocks.asm:290-306) uses
  `ExitPlatform2` (_incObj/sub ExitPlatform.asm:13-34) to clear
  the push block's own bit. The push flag is separate.

## Checks on 16 December 2026

`TestS1MovingBlockHandoff` puts the two real blocks in different
slots from the recording. It crosses the overlap from both sides,
tests the exact left and right edges and checks each owner's bit.
On the previous implementation both directions failed immediately
after the push block took the ride.

The 23 recorded Marble, Labyrinth and Scrap Brain segments passed
the segment localizer. An independent comparison with both object
changes applied to `2e18695232` matched all 227,976 populated
player samples. Another 1,212 samples had no live player to
compare. Slot 34 owned updates 8314 through 8322. The recorded
contact point matched on every paired sample for the push block
(6,584) and the moving block (1,890). These are pairs with a
recorded owner and a live support. A position match elsewhere
cannot by itself establish which object owns a ride.

The object test covers a single rider, the smaller push block and a
stationary subtype of the moving block. Moving, falling and
switch-driven variants, custom rosters and other pairs of objects
need separate evidence. See the [level backlog](../../../status/level-test-coverage.md).
