# Widescreen camera comparisons, 2 January 2027

I checked the four games at develop `c8cd27cc69`. Edge moves the simulation
camera left by half the extra width. This puts a script that reads the
left edge up to 240 pixels behind the original camera at 800 pixels.
In Native the simulation still runs at 320.

I searched zone events, level limits, water and art loaders, palette and
pattern animation, objects and scroll handlers for reads of camera X,
its saved copies, local aliases and parameters. I followed the callers of
threshold tables and the two scroll paths (live and projected). The tables
group comparisons that read the same coordinate for the same purpose.
Positions are hexadecimal. The code review covers more than the sampled
routes. An unchanged entry doesn't certify every approach to that event.

## Sonic 1

| Owner and gate | Verdict |
| --- | --- |
| Green Hill 1–3, Marble 1–3, Spring Yard 2 and Scrap Brain height tables | Already use `limitCameraX`. The boss approaches in Green Hill, Marble, Spring Yard and Star Light have their own projected arena gates. |
| Labyrinth water, `DynWater_LZ1` ($600, $C00/$C80, $1080, $1300, $1380, $1500), LZ2 ($500, $B00), LZ3 ($600, $770, $1400, $1770, $1860, $1AF0, $1BC0, $1E00) and Scrap Brain 3 ($F00) | Changed the camera input for the water routines, including the switches between paths. Player Y, switches and wind tunnels retain their own inputs. See `_inc/LZWaterFeatures.asm`. |
| Labyrinth 3 chase ($1CA0) | Changed the spawn check. It loads the boss and music without moving the left wall. |
| Scrap Brain 2 ($1E00 and the floor sequence), Final Zone | Keep the visible floor and its collapsing section together. Final Zone already uses the original window for Robotnik. |
| Signpost art at the right boundary minus $100 | Keep. This also clamps the returning picture to the visible left edge. |
| Scroll, cycling and tile animation | No further fixed foreground X switch found. Cloud and mountain bands use layer positions, counts and phase. |

## Sonic 2

| Owner and gate | Verdict |
| --- | --- |
| Metropolis 3 ($2530) | Changed the start of the bottom-limit adjustment. The later $2980 and $2A80 checks already use the boss approach. See `LevEvents_MTZ3_Routine1`. |
| Wing Fortress ($2700, $2880, $2BC0) | Changed the normal/transition table choice, boss art and left lock, and the start of the platform ride. Keep the scroll deltas in picture coordinates. See `LevEvents_WFZ_Routine5` and `LevEvents_WFZ_Routine2`. |
| Hill Top 1 ($1800–$1F00), Hill Top 2 ($14C0–$1B00, $2B00, $30E0) | Keep. Act 1 and both Act 2 lift windows already project their triggers. Act 2 also uses the drawn strip for earthquake setup, teardown and reversal. The capsule camera follows the wall. |
| Sky Chase ($1180, $1400, Tornado finish) | Keep. The script advances camera X itself and steers the plane relative to it. |
| Other boss gates, including Casino Night $2A00 and Death Egg $140/$300 | Already use the boss window. Moving sidekick and camera walls still track the actual bounds. Chemical Plant's water trigger reads the player. |
| Signpost preload, object loading, Hill Top streamed mountains/clouds | Keep the actual edge for the closing wall, placement strip and art entering the picture. No other fixed X palette or tile switch found. |

## Sonic 3 & Knuckles

| Owner and gate | Verdict |
| --- | --- |
| Angel Island 1, main level | Changed the $2B00 colour and $2C00 ceiling checks to share the floor-table coordinate. Keep the $2D80 fire colour on the drawn left edge so the hollow tree keeps its outline. See `loc_1C550`. |
| Angel Island 1, plane exit, tree, fire | Keep $1000, $1308, $1400 with the intro scroll lock, palette and foreground reload. The $2D30 tree clear, $2D80 moving wall, $2E00 overlay and $2F10 fixed room stay with the terrain being drawn. |
| Angel Island 2, `AnPal_AIZ2` and `AnimateTiles_AIZ2` | Changed both $1C0 branches together. The same camera selects the two $3800 water and torch tables. |
| Angel Island 2, resize and ship | Changed Sonic's $1500, $3C00, $3F00 and $4000 height/art gates. Knuckles' $11A0 target already uses the native window. Keep the direct-start skip at $2E0, miniboss limits ($ED0/$F50, $E80/$1040), Knuckles' $3B80/$3F80 walls and $4160 ship handover with their camera locks. The $44D0 trees and $4670 siren follow the moving ship origin. |
| Water handlers | Changed the position passed to the stock tables. Angel Island 2 uses $2440/$2850/$2900, Hydrocity 1 uses $900/$2A00/$3500, Hydrocity 2 uses $3E00 or $4100, and Launch Base 2 uses $D80 for Knuckles. The pipe plug still overrides its table. Contributed zones keep their camera input. |
| Hydrocity 1, `HCZ1_Resize` | Changed both the event and cycle reads at $360 and $900. Colour values and vertical tests are unchanged. Hydrocity 2's $C00 wall plane keeps the coordinates of the copied foreground. |
| Launch Base 2, `loc_1CA52` ($3BC0) | Request the tower on the original schedule. Edge keeps copies of the outgoing building’s visible blocks and tiles until the left edge reaches $3BC0. Delaying the whole request leaves the tower garbled. Delaying only the empty blocks lets the new patterns overwrite the building. Rewind restores both pattern loads with their corresponding geometry. The $3B60 restart and $4390 launch already use projected coordinates. |
| Ice Cap 2, `loc_1CA20` | Changed the $740 entrance lock below Y $400. `Player_LevelBound` adds $10. The extra picture stays visible behind the wall. The separate $720 outdoor palette choice is covered by PR #2038. |
| Ice Cap scenery and handoff | Keep Act 1's $3580/$3700/$3940 transitions together with the snow pile, scroll history, indoor palette and tile phase. The $6900 handoff translates the live origin by $6880. Act 2's $1000/$1900/$1B80/$3600 regions also drive indoor scroll and pattern addressing. |
| Mushroom Hill 1, Knuckles | The ring at ($1C0,$680) enters the 528 and 800 pictures. `PalSPtr_SSEntry` and `PalSPtr_SSEntry2` animate line 2 slots 5, 6 and 15. `SSEntryRing_Display` restores $0EE/$088/$044 outside the picture. The three words read $ECA/$A86/$864 on frame 40 and return to normal on frame 41. Keep the visibility check. |
| Mushroom Hill 2 | The $380/$3600 heights and ship loops use the native window. $3C90 also positions the closing wall. Seasons read player X. |
| Marble Garden, Carnival Night and Flying Battery | Boss and tunnel gates already project the original camera. Keep the column copies and the Flying Battery scroll publication tied to the picture. |
| Lava Reef boss | Keep $410/$650/$910/$BBF and $A00. The script owns X, moves the camera and its limits together, then centres the room. |
| Sky Sanctuary | Changed the $1800 near/far choice in `sub_579F0`. The two planes still move with the drawn edge. The $160/$1660/$19A0 encounters have their own camera projection. The launch columns index world positions. |
| Sandopolis, Hidden Palace, Death Egg and Doomsday | Sand walls and cloud art use layer positions. Changed the $460 switch in `Obj_HPZPaletteControl`. The pan still ends at the scripted wall. Death Egg has projected arena gates. Doomsday wraps the moving flight strip. |

## Sonic CD

| Owner and gate | Verdict |
| --- | --- |
| Palmtree Panic 1 Present ($840, $E00) | Changed the return lock at $820 and the bottom limits together. The second ramp uses player X. See `LevEvents_PPZ1`. |
| Tidal Tempest 1 Present ($280) | Changed the upper palette, animated tiles and background height together, including initialisation and scroll projection. Layer deltas still come from the picture. See `CyclePalette`, `AnimateStageGfx` and `R41A Legacy Scroll.asm`. |
| Tidal Tempest 2 ($200) | Changed the wrapping bottom limit. The water tables use player position. |
| Section art | Changed the camera input to the disc's section tables for Palmtree Panic, Collision Chaos, Tidal Tempest, Quartz Quadrant, Stardust Speedway and Metallic Madness. Palmtree Panic’s individual sheet lookups use the same input. Collision Chaos 1 Present reuses $31E for the next section’s spikes. Only the opening barrier follows the drawn edge, so both spike sheets can appear together. Wacky Workbench selects a single sheet. |
| Other stage events and scrolling | Keep player-based boss bounds, Wacky Workbench's player range, Metallic Madness visibility rectangles, tile crossings, scanline spans and parallax phase. They do not select an independent event by foreground X. |
