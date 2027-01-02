# Android touch layout editor

The aim of [#1938](https://github.com/OpenGGF/OpenGGF/issues/1938) is to put
every control within reach of one finger. From Settings, open **Touch
controls**. Tap a control, drag it or use the arrows, then adjust its diameter
with **−** and **+**. The toolbar disappears during a drag. If it no longer
fits when the finger lifts, the pencil reopens it. Tap the background to
fold it away again. Play tests the controls on a separate virtual pad,
so even Pause and Rewind are safe. The pencil returns to the draft.
Undo reverses a whole drag or a preset. The tick saves once. Back from
the editor or the cross discards the draft.

The button cluster selects a preview of Jump, ABC + XYZ or Debug. Most
players only need Jump. The other layouts are available before unlocking
debug mode or installing a mod. The game still decides which buttons to
use. Jump has its own position. A, B, C and Start share positions between
six-button play and debug placement. X, Y and Z appear only with six buttons.

On a controller, go up from the Settings tabs to Touch controls, then use
directions and confirm. The disc with an arrow cycles through controls,
even if two targets coincide. The four arrows move the selected control.
Pressing or focusing a symbol reveals its caption. Only the size percentage
and any overlap or save warning stay visible.

## Choices and trade-offs

- The first panel covered X and A on the tablet. Moving it aside fixed
  that, but five rows of labels still dominated the picture on the phone.
  Two rows of icons keep the narrowest targets at least 30 logical pixels
  wide on the review screens. Placing **−** and **+** beside a moving
  control would crowd its neighbours, particularly against an edge.
  Keep them together on the toolbar. The preset icons scale the actual
  gameplay layouts, including the chosen pad and look.
- Keep the old automatic calculation for existing players. Read both generations
  of handedness settings and keep the original size, opacity and vibration.
  Store overrides by name in the same Android preference transaction.
- Store each centre as a fraction of the distance it can travel between the safe
  edges. Raw pixels drift on rotation. Using a fraction of the whole screen
  would crop a larger button against an edge. Clear the active contacts on
  geometry changes and cancel an unfinished drag.
- The old gutter limited the stick to about 24 mm on a tall phone. Custom
  controls can cover the picture. Aim for at least 8 mm diameter, 16 mm for
  movement, and cap at 300% of nominal size or 80% of the shorter usable
  dimension. Show the actual diameter as a percentage of the Standard
  layout on this screen for the same button set. On the 1600 × 720 phone,
  Large controls gives roughly 38 mm of steering. This reads as 170%
  because the old gutter constrained the automatic pad.
- Large controls and Left-handed keep the current opacity, look and choice
  of stick or fixed pad. CD mobile sets a fixed pad with a transparent
  centre. A dark outer edge separates its light rim from bright scenery.
- Moving a neighbour automatically would undo a deliberate adjustment for
  limited reach. Warn about overlaps instead. Pause draws on top and takes
  the first hit. The system Back action remains available. Menus keep their
  automatic spacing and use the edited side, a bounded size and the chosen look.
- The original sunset scene needs no game data. The editor uses the gameplay
  viewport and the same layout, hit testing and drawing as play. A fixed cross
  uses the existing wider Down sector. Pinching or holding to enter edit mode
  would exclude some of the players this is for.

## Android edges

Automatic controls and menus still respect system gesture insets. For
custom positions Android reports the physical cut-out separately. The
rectangle inside the rounded corners starts at the 45° point of the largest
corner. Add about 1 mm for the control rim. The toolbar stays outside
the gesture strips. Apply the minimum diameter only to a control the player
placed. On Android 14 at 1600 × 720 and 320 dpi, moving Jump used to grow
the six automatic buttons from a radius of 10 to 16 logical units at
30-unit spacing. Even with no edits to that preview they overlapped. Keep
automatic controls, including Start and Rewind, at their fitted size.
`TestTouchSettingsPanel.movingJumpDoesNotResizeTheAutomaticControlsInOtherLayouts`
checks both separate and shared placements.

Android [guarantees ordinary taps outside the system windows](https://developer.android.com/reference/android/view/WindowInsets.Type#systemGestures())
even inside the gesture strips. OpenGGF uses sticky immersive mode on
Android 10 and [transient bars by swipe](https://developer.android.com/reference/android/view/WindowInsetsController#BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE)
on newer devices. [An edge swipe can reveal navigation](https://developer.android.com/develop/ui/views/touch-and-input/gestures/gesturenav).
No gesture exclusions yet. They could protect a narrow side drag from Back
if device testing shows a conflict. They cannot override mandatory bottom
gestures. Test taps, held steering and inward or upward drags from the
outer rims on the phone, both with the bars hidden and after revealing them.

## Review evidence and open questions

The first review set covers 2400 × 1080 at 420 dpi with 92/0/44/48 px safe
insets (left/top/right/bottom), 1340 × 800 at 170 dpi with 20 px below,
and 1600 × 720 at 270 dpi with 22 px at both sides and 30 px below.
For each device the set pairs the four editors with Emerald Hill in play.
The second set adds the Buttons tab, six buttons and debug on each preset,
and a drag that leaves X in the middle of the picture. The Try view shows
a simultaneous Right and Z press. These renders use headless EGL with
simulated screen metrics. The third set compares the toolbar with the
previous panel, including a 3200 × 1440 phone at 600 dpi, system insets
212/90/112/120 px and a 100 px left cut-out. No corner radii were supplied
for that render.

- Does the CD mobile preset put the fixed pad and Jump far enough in from the edges?
- Can players comfortably reach the pencil after moving a button into the middle?
