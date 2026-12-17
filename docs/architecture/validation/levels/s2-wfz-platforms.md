# Wing Fortress moving platforms

## Object $BD (16 December 2026)

A matching rider can hide a moving platform one pixel above or below
its correct position. On the combined tree `dc251983a8`, both players'
movement matched the recordings. The platform did not.

| Check | Evidence | Limit |
| --- | --- | --- |
| First dispatch | `ObjBD_Init` (s2.asm:80598-80601) sets a timer of one and returns. `loc_3BC3C` (s2.asm:80604-80610) counts down on the next turn, reloads 64 and asks for a later slot. | The two directions in `TestWfzPlatformTravel` had a child on the first turn before the change. The test leaves the next slot free. |
| First movement | `Ani_objBD` (s2.asm:80712-80717) shows the three frames for four turns each. The next animation call advances the routine. `loc_3BCDE` (s2.asm:80685-80692) moves the platform before the landing and carry checks. | The test uses the object manager, a rider and the first two moving turns. It does not check art. |
| Recorded movement | Read the nearby routine 4 objects and compare X and Y on the same input, counting each live position at most once. Check the lead's ridden deck separately by its standing slot and the live solid result. | A nearby deck can be unoccupied. The full engine dump only includes object details at selected disagreements. |

### Before the change

| Recording | Exact positions | Off by one pixel | Off by one while ridden |
| --- | ---: | ---: | ---: |
| `s2/wfz` | 33 | 214 | 25 |
| `s2/runs/s2-sonic-tails-complete-emeralds/seg27_wfz1` | 1 | 8 | 0 |
| `kis2/runs/kis2-full-run-all-emeralds/seg28_wfz1` | 23 | 102 | 11 |

On all 36 ridden samples the platform moved one turn early. Checking
the rider before movement had concealed the offset. Keep the child
allocation, the direction of travel and the collision order together.
Using the same numerical slot on both sides would have missed 26 of
those ridden samples.

### Landing and carrying

The first correction moved the child to the right height but lost
the standing bit when its dynamic spawn changed. The bit belongs to
the moving object. The test checks the bit on landing and the rider's
position before and after the first carry in each direction.

## Object $C0

A wider check on `2e18695232` followed the live support on every
comparable rider turn. At row 5986 of the Knuckles recording the
catapult's slot was 25 in both games. Knuckles was at X 7189 on
both sides. The deck was at X 7184 in the engine and 7180 on the
cartridge. It had started travelling home a turn late.

`loc_3C034` (s2.asm:80983-81000) releases the rider and falls
through into `loc_3C062` (s2.asm:81001-81020). The first four
pixels of the return happen immediately. The word writes change
the whole position and keep the fraction for the next trip through
`ObjectMove` (s2.asm:30191-30204). In `TestWfzPlatformTravel`
the two directions used to give 96 and 160 on the launch turn.
The test checks 100 and 156, the release speeds, arrival at home
and the next departure with the retained fraction.

Remaining coverage includes a full slot table, a second rider through
folding and deletion, wider views and direct comparison of rendered
pixels. See the [level backlog](../../../status/level-test-coverage.md)
for the boss, grabber and end-of-act checks.

## Replay after both changes

On the three recordings above the live supporting metal deck
matched all 1,191 comparable rider observations. All 1,191
had been a pixel out on `2e18695232`. The catapult went from
three wrong to zero in 381 observations. It was at X 7180 on
row 5986 of the Knuckles recording. The supporting slot number
differed 429 times for the deck and 45 for the catapult. Read the
position from the live support and the reference position from
the recorded support independently.

These counts come from the 34-recording check on that base with
these changes and the Ice Cap and Sky Sanctuary changes. The
separate run in this checkout with just the Wing Fortress changes
passed all three replays. Its sparse object dumps had 367 matching
nearby positions and 35 matching ridden positions. Allocation
changes can change which rows have a detailed dump, so use the
continuous observations for paired counts.
