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
TouchPerformanceTest covers a simultaneous chord and strum, drum hits
with kick and pause isolation. The screen pointer supplies one contact,
so chords use the independent button contacts. Multi-finger play has
not been judged on a physical phone.
