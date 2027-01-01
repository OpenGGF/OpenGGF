# Android touch layout editor, first review

The aim of [#1938](https://github.com/OpenGGF/OpenGGF/issues/1938) is to put
every control within reach of one finger. From Settings, open **Touch
controls**. Tap a control, drag it or use the arrows, then adjust its diameter
with **−** and **+**. The tools move between the controls and disappear
during a drag. If there is too little space when the finger lifts, tap
**Tools** to reopen the panel. **Try** sends presses to a separate virtual
pad, so even Pause and Rewind are safe to test.
**Edit** returns to the draft. **Undo** reverses a whole drag or a preset.
**Done** writes the draft once. Back or **Cancel** discards it.

**Buttons** selects a preview of Jump, ABC + XYZ or Debug. It is a separate
tab because most players only need Jump. The other layouts are available
before unlocking debug mode or installing a mod. The game still decides
which buttons to use. Jump has its own position. A, B, C and Start share positions between
six-button play and debug placement. X, Y and Z appear only with six buttons.
On a controller, go up from the Settings tabs to Touch controls, then use the
directions and confirm. Tap **Control** or confirm there to cycle
through the controls, even if two targets coincide. The arrows only move
the selected control.

## Choices and trade-offs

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

## Review evidence and open questions

The first review set covers 2400 × 1080 at 420 dpi with 92/0/44/48 px safe
insets (left/top/right/bottom), 1340 × 800 at 170 dpi with 20 px below,
and 1600 × 720 at 270 dpi with 22 px at both sides and 30 px below.
For each device the set pairs the four editors with Emerald Hill in play.
The second set adds the Buttons tab, six buttons and debug on each preset,
and a drag that leaves X in the middle of the picture. The Try view shows
a simultaneous Right and Z press. These renders use headless EGL with
simulated screen metrics.

- Does the CD mobile preset put the fixed pad and Jump far enough in from the edges?
- Can players comfortably reach Tools after moving a button into the middle?
