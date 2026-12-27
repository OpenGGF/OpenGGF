# Android mod touch checks, 27 December 2026

Base `8385e677a4` on develop. Android 14 (API 34) and Android 10 (API 29)
x86-64 emulators, 1600 × 720 landscape, 280 dpi, hardware keyboard off.
The 0.8.20261227 release APK (`ba2e50fce2`) and this base have the same
Android and shared runtime sources. These are input checks. Timing, sound
quality and physical devices are outside the check.

## Typing of the Hedgehog

1. Enable the mod alone. Start Sonic 3 & Knuckles at 16:9 with Fit scaling.
   Wait for the title and Android's Latin keyboard.
2. On Android 14, compare the top of the visible IME frame in
   `adb shell dumpsys window displays` with the bottom of the game's
   SurfaceView output layer in `adb shell dumpsys SurfaceFlinger`.
   Before the change the keyboard began at y=279 and the game ended at
   y=720, hiding the title prompt and the words over enemies in a level.
   With the change both edges are at y=279.
3. Type START, STORY and GO by tapping the keyboard. The level should fill
   the screen during loading with no keyboard, then fit above the keyboard
   when play starts. Check that the character, words and ground are visible.
4. Dismiss the keyboard with Android Back. The surface returns to 720 pixels
   high. Tap the game to reopen the keyboard without leaving the scene.

Android 10 has no typed IME inset. With adjust-nothing its window reported
the bottom of the visible area at 636, the navigation bar, even with the
keyboard open. With adjust-resize the visible frame ends at 279. Check this
in `adb shell dumpsys window windows` and repeat the hide and reopen steps.

## Sitar Hero

With the Sonic 2 card, open Practice and choose Sonic, Sitar, Easy and
Emerald Hill. Hold the A disc. Before the fix the disc lit up but the first
target stayed green. Now the target also lights up. Tapping the strike line
on API 34 scored 363 points, and tapping Start paused the song. The exact
score depends on timing and is not a test expectation.

The mod reads the virtual pad through PhysicalInput, using the Android
overlay's current device ID and standard button positions. That ID cannot
be saved as a PhysicalBinding. No public API or saved binding changes.
`TouchPerformanceTest` covers a simultaneous chord and strum, drum hits
with kick and pause isolation. The screen pointer supplies one contact,
so chords use the independent button contacts. Multi-finger play has
not been judged on a physical phone.

On the final APK, three simultaneous emulator contacts on A, B and Down
lit both targets and strummed. The unsynchronised chord missed. Single
taps scored 303 in another run. With emulator audio disabled, one resume
showed Audio Interrupted. Retry restored play. This does not establish
latency, calibration or audio recovery on hardware.

## Other bundled mods

API 34, one mod enabled at a time, English, Fit, 16:9 except Post Two
Ambush at 4:3 and the release Survivors check at 21:9. The dev APK bundled the 24 examples. I set the active
mod and starting game in app storage, then sent touch events from the
legal notice onwards. These are short routes, with the last observed
screen or action for each mod. They do not certify entire campaigns,
late unlocks, multiplayer or timing.

| Mod | Touch route and limits |
| --- | --- |
| Sonic Survivors | Sonic 2, camp, tap the small ▶ beside Pause. The run started at 5:00 on the release APK. The larger Pause button opens the host menu. The disc was already present in `d9776c1b82`. The final APK passed the same check at 16:9. |
| Three Islands | New Game, Green Hill, Start to open and close the party menu. |
| Eggman's Sky | Skip the log, reach the stranded Egg Mobile and fire. Some hints show keyboard keys. |
| Flappy Tails | Classic, pause and resume with Start, flap with A. |
| Hello Scene | Start returns to the stock title. Tap to reach Data Select. |
| Robotnik Tower Defence | Start the siege and reach the tower picker. Keyboard shortcuts in the footer have pad or pointer alternatives. |
| Infinite Sonic | Tap through Green Hill on the Sonic 1 title to reach the rolling level. |
| Sonic 3K Chaos Mode | Tap Start Chaos to reach the Angel Island intro with the effect timer. Shield Beat and Badnik Defence read three buttons. I checked the separate inputs at the virtual pad and did not wait for a random side game. |
| Second Strike | Tap the title choice to reach the Angel Island intro. |
| Post Two Ambush | Sonic alone at 4:3. Begin Ambush loads Mushroom Hill. Start opens the retry menu. Tap C to return to play. Before, the C button was missing. |
| Boss Rush | Extras, Start Run, Green Hill Act 3 encounter. |
| Mutator Lab | Start Angel Island, reach the plane sequence. |
| Slay the Robotnik | Tap New Run, choose Sonic, embark and reach the opening choice. |
| Starfall Frontier | New Frontier, Medium, begin. B opens crafting, Start opens the menu including the backpack, journal, map and guide. |
| Emerald Remix | Sonic 2, confirm 1 Player, jump in Emerald Hill. |
| MICA and TALON | Configure MICA with TALON, tap through 1 Player to the plane sequence. |
| Starpost Valley | Start a farm and read both letters. Tap the second slot, then Start for inventory, then C. Before, tapping left the watering can selected and C picked up the stack. The tap now equips Ring Radish Seeds and C opens Options. |
| Super Sonic Bros | Start, tap a portrait, Start, pick Angel Island and wait for Go. Holding the picture while grounded now raised a shield. Portrait selection still worked. |
| Tractor Factor | Extras, confirm twice, Green Hill. Hold the picture clear of the steering pad and buttons. The tractor stood still before the fix. It now fired its jet, moved and spent fuel. The prompt still names RT or R2. |
| Time Attack | Extras, C on Game. Before, this advanced to Zone. Details opened and C closed it with Game still selected. A advanced the selection and the solo run loaded. |
| Act Practice | Extras, Green Hill. Jump to start the timer and hold B and C together. The Green Hill title card returned once and the timer reset to zero. No retry was possible by touch before. |
| Putt-Putt Paradise | Sonic 2, Local Two Players, Ready, Emerald Hill. At Aim Shot, C showed Survey and C returned. Jump charged and B cancelled without spending a stroke. The old layout lacked both controls. |

Stock levels keep their existing button layout. Scenes drawn over a level
now receive touches outside the controls, as standalone scenes do. The new discs
send logical B and C through the existing virtual device. This gives a
mod access to the same actions it already handles on a controller.
`TestTouchControls` checks combinations of control sides and sizes, the
separate actions and clearance from other buttons. The new mod mappings
identify the Android virtual controller through its existing reserved
device ID. Changes to the Time Attack menu do not alter race mechanics
or results.

A few menus and HUDs still show keyboard or controller names. The
Tractor Factor gauge and the Starpost Valley inventory footer are examples.
Rebinding physical keys requires a keyboard. A second simultaneous
player needs another input device. This pass did not test online
sessions, external controllers, all languages, every display cutout,
or all late-game encounters. Will It Run? and Stageplay Demo are not
bundled on Android.
