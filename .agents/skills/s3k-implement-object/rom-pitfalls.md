# Sonic 3 & Knuckles Object Implementation — ROM Behavioural Pitfalls

Source-cited examples accumulated from trace fixes. Search headings and symptoms,
then read entries relevant to the object or divergence being investigated:

```bash
rg -n '^##|timer|standing|touch|child|slot|camera' <skill-dir>/rom-pitfalls.md
```

Entries describe historical fixes, not universal implementation requirements.
Verify the current code and the target game's ROM routine before applying a
cross-game analogy. Preserve useful citations when adding or correcting an entry;
read-only investigation does not require expanding this catalog.

---

## P1 — Touch-response directional/state guards diverge from ROM

**Symptom.** Object rejects a rolling / spindash / invincible / shield
touch under a condition ROM doesn't gate on.

**Root cause.** Engine adds an extra gate (player below object, specific
direction, specific timer state) that ROM's touch-response routine doesn't
apply. ROM uses overlap-only for the kill; position only chooses bounce
direction.

**What to check.** When porting `onPlayerAttack` for an S3K badnik or
interactive object, list every gate ROM applies in `Touch_ChkValue` /
`Touch_KillEnemy` (or the S3K equivalent in `sonic3k.asm`). Reproduce only
those.

**ROM citation.** Sonic 3 & Knuckles touch-response routines live in
`docs/skdisasm/sonic3k.asm` near the `Touch_ChkValue` / `Touch_KillEnemy`
labels. S2 equivalent at `docs/s2disasm/s2.asm:84807-84890`.

**Originating commit (S2).** `c2d998751 fix(s2): CPZ Grabber badnik
rolling-kill independent of vertical position`.

---

## P2 — ROM multi-frame init collapsed into one engine frame

**Symptom.** Trace divergence appears N frames before the ROM state
transition fires, then the transition is one frame early. `scriptTimer` /
counter values differ by exactly N.

**Root cause.** ROM dispatches object init across multiple frames: outer
`ObjXX_Init` writes routine and returns, the next frame enters the inner
case 0 which performs the real init. The engine constructor often does
both in zero frames, collapsing ROM's two-frame init into one.

**What to check.** When porting init that has both an outer dispatch label
(`Obj_Init`) and an inner main-routine case 0 with non-trivial setup,
preserve the frame count. Don't pre-resolve the inner init in the
constructor unless ROM's dispatch never actually returns between them.

**ROM citation.** S3K object init pattern lives near each `ObjXX_Index`
table. Search for `bsr.w Obj_Init` or analogous. S2 origin example at
`docs/s2disasm/s2.asm:78271-78284, 78368-78372`.

**Originating commit (S2).** `44d7939e1 fix(s2): WFZ Tornado collapsed
two-frame init compensation`.

---

## P3 — Global object state vs ROM per-player object state bytes

**Symptom.** Knuckles or Tails (player 2) interaction with an object is
suppressed by a state flag Sonic set, or vice versa. Sidekick fails to
trigger a spring / hover-platform / bumper Sonic just used.

**Root cause.** Engine uses a single field for state that ROM tracks
per-player at SST offsets. When the first player flips the global, the
second player sees "already triggered".

**What to check.** List every SST byte ROM reads/writes. If the offset is
`objoff_36`, `objoff_37`, or any per-player pair, the engine must use a
per-sprite map (`IdentityHashMap<AbstractPlayableSprite, Integer>`), not a
global field.

**ROM citation.** S3K per-player object state at the `objoff_36/37`
convention; search `sonic3k.asm` for `objoff_36(a0)` and `objoff_37(a0)`.
S2 origin example at `docs/s2disasm/s2.asm:57870-57879`.

**Originating commit (S2).** `3cb72b6af fix(s2): CNZ Flipper per-player
launch cooldown + ROM-accurate y_pos`.

---

## P4 — Character-dependent coordinate adjustments where ROM uses a fixed offset

**Symptom.** Sidekick Y diverges from leader Y by a character-specific
amount after a rolling launch or hurt — usually 1-5 px.

**Root cause.** Engine reaches for a helper like
`getRollHeightAdjustment()` when ROM has a literal `addq.w #N, y_pos(a1)`
(constant for all characters).

**What to check.** When ROM source shows `addq.w #<literal>, y_pos(a1)`,
port that as a literal `NativePositionOps.addYPosPreserveSubpixel(player,
<literal>)`. Don't substitute a character-aware helper. Reserve raw
`setCentreYPreserveSubpixel(...)` calls for lower-level sprite internals or
non-playable/object-local state.

**Originating commit (S2).** `3cb72b6af` (secondary).

---

## P4b — Rolling status/radius writes without a ROM y_pos write

**Symptom.** A player or sidekick shifts vertically by 1-5 px on an object
release frame even though the ROM trace keeps `y_pos` unchanged. The frame
often also flips `Status_Roll`, `Status_InAir`, or collision radii.

**Root cause.** Engine `setRolling(true)` changes top-left-based sprite
dimensions, which changes `getCentreY()` unless the object restores the
pre-change center. ROM status/radius writes do not imply a `y_pos` write.

**What to check.** If the ROM block writes `y_radius`, `x_radius`,
`Status_Roll`, `jumping`, or `anim` but does not write `x_pos`/`y_pos`,
capture the native center before the engine dimension change and restore it
with `setCentreYPreserveSubpixel(...)` after `setRolling(...)`. Do not use
`getRollHeightAdjustment()` unless the ROM explicitly adjusts `y_pos`.

**ROM citation.** `Obj_HCZConveyorBelt` release `loc_312D4`
(`docs/skdisasm/sonic3k.asm:66480-66497`) writes status/radii/animation but
does not write `y_pos`.

**Originating commit.** `fix: preserve HCZ conveyor release center y`.

---

## P4c — Camera culling uses ROM coarse-back camera registers

**Symptom.** An object disappears one frame before the ROM would process it,
often causing a missed same-frame sidekick/player interaction near the right
edge of the object's cull window.

**Root cause.** Engine code compares against `camera.getX() & $FF80`, while
the S3K object routine reads `Camera_X_pos_coarse_back`, which `Load_Sprites`
sets to `(Camera_X_pos - $80) & $FF80` before `Process_Sprites`.

**What to check.** When an S3K object routine cites
`Camera_X_pos_coarse_back`, compute the same `$80`-shifted coarse value before
left/right cull comparisons. Do not substitute the current raw camera coarse
unless the ROM routine actually reads `Camera_X_pos`.

**ROM citation.** `Obj_HCZConveyorBelt` cull check
(`docs/skdisasm/sonic3k.asm:66395-66404`) and `Load_Sprites`
coarse-back setup (`docs/skdisasm/sonic3k.asm:37512-37518`).

**Originating commit.** `fix: model HCZ conveyor coarse-back culling`.

**Related viewport boundary (2026-10-17).** A negative widened visible origin
masks to `$FF80`; returning to zero reverses the apparent coarse direction and
can strand placement cursors. Reconstruct the window when raw and masked
movement disagree. Keep the genuine backward `$80` borrow skip at
`loc_1B864` (sonic3k.asm:37644-37645), including the Knuckles credits return
`$1CF -> 0`; do not relax it by viewport width. This also applies to shared
non-counter placement using S2 boundary strategies; controller checks do not
certify a full S2 lifecycle. See the existing implementation-pitfall catalogue
and 2026-10-13 playable-completion plan for exact regression evidence.

---

## P5 — SolidObject returns non-solid prematurely on state transition

**Symptom.** Rider drops from a moving solid on the exact frame of an
internal state-machine transition. Trace shows a 1-px y divergence at the
transition frame.

**Root cause.** Engine's `isSolidFor()` gates on internal state
(`routineSecondary != STATE_FALL`). ROM's main dispatcher calls the solid
positioning unconditionally; the object stays solid until it physically
warps off-screen.

**What to check.** `isSolidFor()` for S3K moving solids (AIZ collapsing
platforms, MGZ falling pillars, HCZ retractable spikes, CNZ platforms,
etc.) should track physical existence, not state-machine routine.

**Originating commit (S2).** `719c4034e fix(s2): HTZ Lift
solid-while-falling + ROM-order gravity/move`.

---

## P6 — Gravity-before-move vs ROM's move-before-gravity ordering

**Symptom.** A falling object's y_pos rolls over one frame earlier than
ROM. Surfaces as a one-frame off-by-one on a rider's y at the transition
frame.

**Root cause.** Engine free-fall does `yVel += gravity; yFixed += yVel`.
ROM consistently does `ObjectMove` (move) first, then `addi.w #$<gravity>,
y_vel(a0)`.

**What to check.** When porting an S3K free-fall routine, preserve the
`ObjectMove` → gravity order. S3K's `ObjectMoveAndFall` equivalent will
have the same pattern.

**Originating commit (S2).** `719c4034e` (secondary).

---

## P7 — Centre Y vs top-left Y for kill / boundary checks

**Symptom.** Sidekick fails to die crossing the bottom kill plane, or dies
one frame late.

**Root cause.** Engine compares `sprite.getY()` (top-left) against the
kill plane. ROM compares centre Y (`y_pos(a0)`).

**What to check.** Kill / boundary / out-of-bounds checks must compare
against `getCentreY()` not `getY()`. Same for X-axis side boundaries:
`getCentreX()` not `getX()`.

**ROM citation.** `Tails_Check_Screen_Boundaries` (sonic3k.asm:28447-28483)
and `sub_15716` (sonic3k.asm:29257-29273) read the live camera
limits on the player's slot. With normal gravity, equality at
`Camera_max_Y_pos + $E0` is safe. In reverse gravity equality at the
upper limit kills. A resize can place the live word between the
controller's cached copy and the camera target. Keep that distinction
when testing both sides of a restore. Sonic 2 has its own
`Tails_Max_Y_pos` in `Tails_Boundary_CheckBottom` (s2.asm:40280-40296).

**Originating commit (S2).** `4361de0e8 fix(s2): sidekick level-bound
bottom kill uses centre Y to match ROM` (fix applied universally for CPU
sidekicks; S3K already used centre Y on its physics path, so the change
is symmetric).

---

## P8 — Per-game post-event flow divergence (S3K immediate vs S2 deferred)

**Symptom.** Sidekick despawn / level-end / boss-defeat flow differs
between S3K and S2 in a way that the engine generalised over.

**Root cause.** Some post-event flows have intentionally different ROM
semantics across games. The most prominent in trace work:

- **Sidekick death**: S3K `sub_13ECA` warps the sidekick to the despawn
  marker (x=0x4000) on the frame after kill. S2 `Obj02_Dead` defers the
  warp until the sidekick falls past `Tails_Max_Y_pos + 0x100` (several
  frames of gravity-only execution after the kill).

**What to check.** When implementing or modifying post-event flows
(despawn, results-screen handoff, level-end), look at each game's ROM
equivalent separately. If they diverge, route the behavior through the smallest
accurate owner from `docs/architecture/per-game-rule-placement.md`. Never gate on
`gameId`.

**ROM citation.** S3K immediate-warp baseline at
`docs/skdisasm/sonic3k.asm:26840-26849` (`sub_13ECA`). S2 deferred flow at
`docs/s2disasm/s2.asm:40736-40759`.

**Originating commit.** `a4aca7d6f fix(s2): sidekick death uses
deferred-despawn flow to match S2 Obj02_Dead`.

---

## P9 — Integer math drops y_sub carry in 16:16 position updates

**Symptom.** Post-warp / post-teleport y_pos is exactly 1 pixel low (or
high) relative to ROM. The error appears only when the pre-event
`y_sub_pos + (y_vel & 0xFF00)` overflows the 16-bit subpixel boundary.

**Root cause.** ROM `ObjectMoveAndFall` / `MoveSprite` treats `y_pos:y_sub`
as a single 32-bit long and executes `add.l d0,d3` where `d0 = y_vel<<8`
(sign extended). Subpixel overflow carries into `y_pos`. Java code that
does `y_pos += (y_vel >> 8)` after a `setCentreYPreserveSubpixel(...)`
warp treats the halves as independent integers and DROPS the carry. The
overflowed low byte still lands in `y_sub` (because `setCentreY*`
preserves it), but `y_pos` is short by 1.

**What to check.** Any code path that:
1. Writes playable-sprite native `x_pos` / `y_pos` with `NativePositionOps`
   (or lower-level/raw preserve-subpixel setters in sprite internals),
2. THEN integrates by a velocity stored in subpixel units (`x_vel` / `y_vel`),
must use `AbstractSprite.move(xSpeed, ySpeed)` — which mirrors ROM's
`add.l d0, x_pos(a0)` / `add.l d0, y_pos(a0)` — rather than manual
`centreY += (ySpeed >> 8)` arithmetic.

**ROM citation.** S3K `MoveSprite` (`docs/skdisasm/sonic3k.asm:36072-36082`)
and `ObjectMoveAndFall`. Same 16:16 fixed-point convention as S1 / S2.
Engine equivalent: `AbstractSprite.move` in
`src/main/java/com/openggf/sprites/AbstractSprite.java`.

**Originating commit.** `<pending>` (S2 trace frontier advancement loop
iter 1: HTZ F538 + MCZ F443 deferred-despawn sub-pixel & solid-contact
gating; cross-applies to S3K objects warping & integrating velocity).

---

## P10 — Solid object contacts must skip dead / despawning players

**Symptom.** A dying CPU sidekick (or main player) "lands" on a moving
solid object (lift / platform / drawbridge) under the impact point while
ROM would have him fall past it. Engine's sidekick `y` freezes at the
platform top and `y_speed` drops to 0, while ROM keeps Tails falling
through the platform.

**Root cause.** ROM `SolidObject_ChkBounds` (S3K equivalent of S2
`s2.asm:35178-35182`) gates the full bounding-box check with:

```
SolidObject_ChkBounds:
    tst.b    obj_control(a1)
    bmi.w    SolidObject_TestClearPush   ; bit 7 set => skip
    cmpi.b   #6,routine(a1)              ; routine >= 6?
    bhs.w    SolidObject_NoCollision     ; Dead/Gone/Respawning => skip
```

The two gates are independent. The `obj_control bit 7` path covers
respawning / object-controlled states. The `routine >= 6` path covers the
Dead / Gone / Respawning routines themselves.

For S3K, `obj_control` is set on frame N+1 immediately via `sub_13ECA`
(`docs/skdisasm/sonic3k.asm:26840-26849`), which means the `obj_control`
gate covers most of the dead-fall window. The S2 deferred-despawn flow
spends multiple frames in routine = 6 BEFORE `obj_control` flips, so the
`routine >= 6` gate is required there. An engine that ports only the
`obj_control` gate will still apply solid contacts to a sidekick mid-
deferred-death-fall (S2-specific), but the rule is universal.

**What to check.** `blocksSolidContacts(player, candidate)` (or whatever
the engine's SolidObject pre-filter is named) needs BOTH gates:
1. `player.isTouchResponseSuppressedByObjectControl()` — the engine’s bit-7
   predicate. `isObjectControlled()` also includes positive native control
   values and is too broad: DEZ turbine `$01` must still trigger `Obj_Door`
   (`sub_30F58` uses `TST.B` / `BMI`). Apply the same signed-byte distinction
   when porting a trigger independently of solid-contact filtering.
2. CPU sidekick state `DEAD_FALLING` (engine equivalent of ROM Tails
   routine = 6) — must short-circuit even though `obj_control` is still
   0 during S2 deferred-despawn.

**ROM citation.** S3K `SolidObject_ChkBounds` in
`docs/skdisasm/sonic3k.asm` (mirrors S2 `s2.asm:35178-35182`). Engine
equivalent: `ObjectManager.SolidContacts.blocksSolidContacts` in
`src/main/java/com/openggf/level/objects/ObjectManager.java`.

**Originating commit.** `<pending>` (S2 trace frontier advancement loop
iter 1: HTZ F538 + MCZ F443).

---

## P11 — Solid object break/trigger condition leaks main-player state into sidekick contact

**Symptom.** Sidekick (Tails / Knuckles) is suddenly knocked airborne +
rolling + Y shifted by 1 px while the main player is rolling through
nearby terrain. Trace shows ROM keeps the sidekick grounded with
`status.standing` and `status.pushing`, while the engine reports
`status.in_air | rolling` and a fresh downward `y_vel`. The divergence
appears on the exact frame the main player passes a breakable /
launchable object even though the sidekick isn't standing on that
object.

**Root cause.** The engine cached `playerWasRolling = player.getRolling()`
inside the object's per-frame `update(...)` method, with `player` being
whichever sprite the object manager happened to pass (typically the main
player). The break/launch decision in `onSolidContact(player, contact)`
then OR'd the cache with the contacting player's own `getRolling()`. When
the main player was rolling, the cache made the OR true even for the
sidekick's side / bottom contact, so the object's break path fired with
the sidekick as the victim.

**What to check.** Any S3K solid object with a state-dependent break /
launch / monitor-pop / trigger:
1. Per-player conditions must read the *contacting* player's state, not
   a per-frame cached "saw rolling once" flag. Use the player parameter
   of `onSolidContact` directly.
2. ROM equivalents in S3K cache main / sidekick anim per-player in the
   object's SST and check `status(a0) & standing_mask` — never a global
   "was rolling" cache.
3. Side / bottom contact rarely breaks ROM solids. Most breakable
   objects only fire on `contact.standing()`. Rolling player into the
   underside gets a CEILING collision via `SolidObject`, not a break.

**ROM citation.** S2 `docs/s2disasm/s2.asm:48889-48959` (Obj32 / breakable
block). S3K equivalents in `docs/skdisasm/sonic3k.asm` use the same
SolidObject + per-player anim cache pattern; check for `standing_mask`
and per-character anim bytes (objoff_32 / objoff_33 equivalents) in the
object's main routine.

**Originating commit.** `<pending>` (S2 trace frontier advancement loop
iter 3: HTZ F979 BreakableBlock; cross-game mirror for S3K-implementable
objects following the same pattern).

---

## P12 -- Angle-based player detection ported as simplified bounding-box + facing guard

**Symptom.** A patrolling badnik that should attack the player when in
horizontal range either never attacks (player always on "wrong" facing
side), attacks at completely wrong frames, or its position drifts from
the ROM trace's position by tens of pixels over the trace lifetime
because it skips ROM attacks. Trace shows ROM badnik moving with periodic
stationary attack pauses; engine badnik continuously oscillates with no
pauses.

**Root cause.** ROM uses `Obj_GetOrientationToPlayer`
(`docs/s2disasm/s2.asm:72320-72346`) which picks the *closest* player
(MainCharacter vs Sidekick) by absolute horizontal x distance, then
returns `d2 = obj.x - closest_player.x` (signed word). The badnik's
attack-trigger condition is typically:

```
addi.w #$60, d2          ; d2 += 0x60 (offset)
cmpi.w #$C0, d2          ; compare against 0xC0
blo.s <attack>           ; branch if (d2 + 0x60) < 0xC0 unsigned
```

This is the canonical "is player within roughly +/-96px horizontally"
test. **There is no Y-axis check and no facing-direction guard.** The
test is symmetric around the badnik's x_pos.

A naive engine port replaces this with `Math.abs(player.x - obj.x) <=
DETECT_X_RANGE && Math.abs(player.y - obj.y) <= DETECT_Y_RANGE &&
playerIsLeft == facingLeft`. The added Y check is wrong (ROM has none).
The `playerIsLeft == facingLeft` guard is fundamentally wrong: it means
the badnik only attacks when the player is "in front" of it, but ROM
attacks regardless of facing. Plus the engine usually only reads
MainCharacter, ignoring the Sidekick selection ROM does.

**What to check.** When porting any badnik that uses
`Obj_GetOrientationToPlayer` followed by an `addi.w/cmpi.w/blo` pattern:

1. The check is horizontal-only -- do NOT add a Y bounds gate.
2. Compare against the *closest* of MainCharacter and Sidekick. Iterate
   `services().sidekicks()` and pick the sprite with minimum
   `Math.abs(currentX - sprite.getCentreX())`, preferring MainCharacter
   on ties (ROM `bls.s` keeps MainCharacter when distances equal).
3. The detection result is `(currentX - player.getCentreX() + 0x60) &
   0xFFFF < 0xC0`. Implement as a literal unsigned 16-bit window, not
   as separate "in front" + "in range" Java conditionals.
4. Preserve ROM ordering inside the patrol routine: detection runs
   BEFORE the direction-timer decrement and BEFORE `ObjectMove`. When
   attack triggers, the badnik enters attack state and does NOT move
   on the trigger frame.
5. ROM does NOT update `render_flags` / `x_flip` when transitioning to
   attack; the badnik continues to face whichever direction it was
   patrolling. Don't reset facing on attack entry.
6. Projectile fire direction in `loc_38C22`-style spawn routines uses
   ONLY MainCharacter (not the closest player) to decide left vs right.
   ROM `cmp.w x_pos(a2),d0 ; blo.s + ; neg.w d1` with `a2 = MainCharacter`.
7. Position at spawn for the projectile is `x_pos/y_pos` (no -8 or other
   offset) unless the ROM explicitly adds one.

**ROM citation.** S3K shares this idiom for several patrolling-shooter
badniks. Search `docs/skdisasm/sonic3k.asm` for the
`GetOrientationToPlayer` analogue (same closest-player selection
pattern by `mvabs.w` of horizontal delta) and `addi.w #$60, d2 ; cmpi.w
#$C0, d2 ; blo` gating in the badnik's main routine. S2 original at
`docs/s2disasm/s2.asm:75923-75976` (ObjA5 Spiny) and
`docs/s2disasm/s2.asm:72320-72346` (`Obj_GetOrientationToPlayer`).

**Originating commit (S2).** `<pending>` (trace frontier advancement loop iter
4: S2 CPZ F844 Spiny detection ported with simplified bounding-box +
facing guard instead of ROM closest-player horizontal-only gate). Cross-
applied to S3K here because S3K reuses the same `GetOrientationToPlayer`
pattern in numerous patrolling-shooter badniks. Verify each S3K badnik
implementation against its specific routine before relying on the
pattern.

---

## P13 -- SlopedSolidProvider.getSlopeBaseline() returning halfHeight when ROM slope table encodes absolute offsets

**Symptom.** Player rolling-air-falls toward a sloped platform / bridge /
ICZ snowpile that ROM cleanly lands them on, but the engine fires "no
contact" and lets them fall through. Frontier divergence appears as a y /
y_speed / air mismatch on the exact landing frame: ROM has `y_speed=0`,
`air=0`, snapped y position; engine still has `y_speed = previous +
gravity`, `air=1`, kept falling.

**Root cause.** `SlopedSolidProvider.getSlopeBaseline()` controls
`resolveSlopedContact`'s shift between the raw slope sample and the
effective surface Y:

```
slopeOffset = slopeSample - slopeBase
baseY       = anchorY - slopeOffset
relY        = playerCenterY - baseY + 4 + playerYRadius
```

S3K slope-sampling helpers (`SolidObjCheckSloped`,
`SolidObjCheckSloped2`, `loc_19EB6`-style direct surface compares)
read the slope sample directly: `move.b (a2,d0.w),d3 / ext.w d3 /
move.w y_pos(a0),d0 / sub.w d3,d0`.  There is no baseline subtraction;
the slope table value IS the offset from object_y to the surface.
S3K's slope tables (e.g. `IczBigSnowPile_HeightTable`, AIZ flipping
bridge tables) already encode that convention, so `getSlopeBaseline()`
must return `0` for any S3K slope object whose data is sampled
directly by these helpers.

The `COLLISION_HEIGHT` baseline pattern came from S1's GHZ bridge /
SLZ seesaw slope tables, which encode the surface offset relative to
the object's bottom edge.  S3K slope data does NOT follow that
convention -- positive values lift the surface above object_y,
negative values drop below.

**What to check.** When porting any S3K SlopedSolidProvider:

1. Find the ROM routine that samples the slope and computes the
   surface.  S3K uses `SolidObjCheckSloped` (sonic3k.asm:42108-42141),
   `SolidObjCheckSloped2` (sonic3k.asm:42101-42128), or the
   per-object loc_19EB6-style direct subtraction.
2. Look at the slope data values relative to ROM `y_pos(a0) - d3`:
   - If slope[mid] ~= 0 and the surface visually sits at object_y,
     the table encodes absolute offsets -> `getSlopeBaseline()` returns 0.
   - If slope[mid] ~= halfHeight and the surface visually sits at
     `object_y - halfHeight`, the table is relative to object bottom
     -> `getSlopeBaseline()` returns halfHeight (rare; S1 only).
3. Check existing S3K SlopedSolidProvider impls: `IczBigSnowPileInstance`
   and `AizFlippingBridgeObjectInstance` both return 0 with the
   comment "Height table values are absolute offsets from obj_y" --
   that is the S3K-standard pattern.
4. Confirm via trace replay: compute `surfaceTop = anchorY - rawSlopeSample`
   and `playerBottom = playerY + yRadius + 4`. ROM lands when
   `surfaceTop - playerBottom` is in `(-16, 0]`. The engine's `relY`
   must equal `playerBottom - surfaceTop` for `relY` to land in
   `[0, 16)`. If `slopeBase != 0` shifts the apparent surface by
   halfHeight, the landing window shifts the same amount and the
   player misses.

**ROM citation.** `docs/skdisasm/sonic3k.asm` (SolidObjCheckSloped /
SolidObjCheckSloped2 / per-object loc_19EB6 equivalents -- slope
sample -> surface Y, direct subtraction, no baseline).  Engine
equivalent: `SlopedSolidProvider.getSlopeBaseline()`, `ObjectManager.
resolveSlopedContact` (`baseY = anchorY - slopeOffset`).

**Originating commit.** `<pending>` (cross-game mirror of S2 P13 entry;
the same pattern applies to any S3K SlopedSolidProvider whose slope
table encodes absolute offsets from object_y.  The S2 case fixed was
HTZ1 trace F988 Sonic missing the Seesaw landing because
SeesawObjectInstance returned `COLLISION_HEIGHT` from
`getSlopeBaseline()`, shifting the effective surface 8 px below
ROM's.)

---

## P14 -- Engine edge-triggers ENEMY touch response but ROM polls every frame

**Symptom.** A badnik (or other ENEMY-category object) that should be
destroyed when the player transitions into an attacking state while
already overlapping the badnik stays alive instead. Trace shows ROM
killed the badnik AND applied the canonical Touch_KillEnemy bounce
(typically `y_vel -= $100` for side, `y_vel = -y_vel` for top, `y_vel +=
$100` for upward); engine has the badnik still in the active list and
the player's y_vel/x_vel unchanged. The S2 MCZ trace surfaced this
at frame 825 when Sonic was standing in the Crawlton's bounding box
with `invulnerable_time != 0` (Touch_NoHurt path), then pressed
B+Down to start a Spindash; ROM re-checked anim on f825, saw
Spindash, ran Touch_KillEnemy and set `y_vel = -$100`. The same
pattern applies to S3K badniks whose touch response decisions are
keyed on the current player animation (e.g. Lance / spear-type
badniks that bounce rolling players, multi-sprite bosses whose
`boss_hitcount2` check fires from Touch_Enemy).

**Root cause.** The engine's `ObjectManager.TouchResponses.
processCollisionLoop` historically edge-triggered ENEMY (and SPECIAL)
touch callbacks. ROM has no such gate: the touch loop iterates every
frame and `Touch_Enemy` re-reads `status_secondary(a0)` and
`anim(a0)` each call, so the decision between Touch_KillEnemy and
Touch_ChkHurt is made per-frame. The same applies to S3K where
`Collision_response_list` is pre-built during ExecuteObjects and then
re-walked every frame -- there is no overlap-memory gating.

**What to check.** When implementing an S3K badnik or any object that
uses the `ENEMY` `TouchCategory`:
1. Make `onPlayerAttack` idempotent and self-gating (`isDestroyed()`
   check up front, capture pre-destruction state before mutating).
2. Read the player's current animation/state inside
   `onPlayerAttack`, not from a cached `update()` value. ROM
   Touch_Enemy reads `anim(a0)` each call.
3. S3K bosses with `boss_hitcount2` must accept multiple touches per
   overlap. The continuous polling lets the rolling/spindash player
   land subsequent hits without the engine suppressing the callback.
4. The fix is ENEMY-only. SPECIAL (collision_flags 0x40-0x7F) is
   still edge-triggered to keep monitors / object-controlled
   SolidObjects from firing responses every frame. If an S3K SPECIAL
   object needs every-frame polling, opt-in via
   `TouchResponseProvider.requiresContinuousTouchCallbacks()`.

**ROM citation.** `docs/skdisasm/sonic3k.asm` `Collision_response_list`
walking + `Touch_Enemy` equivalent (S3K mirrors S2 line 84807-84890;
S3K's `loc_1E600` Touch_Enemy variant reads anim per-call). Cross-game
S2 cite: `docs/s2disasm/s2.asm:84502-84548` (`Touch_Loop`),
`s2.asm:84807-84890` (`Touch_Enemy` / `Touch_KillEnemy`). Engine
equivalent: `ObjectManager.TouchResponses.processCollisionLoop`
(`shouldTrigger` decision).

**Originating commit.** `<pending>` (cross-game mirror of S2 P14
entry; ENEMY-continuous polling restored a per-frame Touch_Enemy
re-check that any future S3K badnik with state-dependent kill / hit
behaviour will rely on. Originating S2 trace: MCZ F825 Crawlton with
Sonic transitioning to Spindash during overlap.)

---

### Polling a spike after an attack

Preserve the child’s collision writes between the player and object passes.
`Touch_Enemy` (sonic3k.asm:20945-20958) clears the flags and decrements
the property on a live Chainspike tip. Recomputing them from the phase
alone allows false rebounds. A real second hit is possible on the next
pass when `loc_91E40` (sonic3k.asm:199442-199450) restores the flags.
Check which direction is outward on the flipped child, and take the
terrain branch first. The Act 1 and 2 controls in `TestChainspikeContact`
distinguish the two directions.

---

## P15 -- Object update() resolves solid contacts BEFORE refreshing slope / collision state

**Symptom.** A sloped solid (seesaw, bridge, tilting platform, flipping
platform) ports the ROM logic but the rider's Y trails ROM by one frame
during a state transition.  Frontier divergence appears the frame the
slope changes shape: ROM has snapped to the new surface; the engine
still uses the previous frame's surface and lags 1-8 px depending on
the slope-table delta.  The state itself transitioned at the right
time -- it just happened AFTER the engine had already finished its
slope sample.

**Root cause.** ROM `Obj_Main` for sloped solids updates the
mapping_frame / slope-table choice BEFORE the SolidObjCheckSloped2 /
loc_19EB6 call.  A naive engine port often inverts this:

```java
public void update(int frame, PlayableEntity player) {
    SolidCheckpointBatch batch = services().solidExecution().resolveSolidNowAll();
    // ... read standing players from batch ...
    int target = calculateTargetAngle();
    updateAngle(target);   // <-- TOO LATE: mapping_frame changes
                            //     after collision has already run
}
```

Because `getSlopeData()` and `isSlopeFlipped()` both key off
`mappingFrame`, sampling them inside `resolveSolidNowAll` returns the
previous frame's surface; the rider's Y lands one transition behind
ROM.  See S2 P15 / cross-game mirror for the full S2 case study
(HTZ Seesaw, mapping_frame 2 -> 1 transition, Sonic 3 px low for one
frame).

**What to check.** When implementing any S3K solid object whose
collision geometry depends on a tickable state byte (mapping_frame,
animation frame, internal angle, depression amount, slope offset
table choice), look at the ROM `Obj_Main` to see where the state
update happens relative to the SolidObjCheckSloped2 / loc_19EB6 /
PlatformObject call:

1. If ROM updates the state *before* the collision call, the engine
   must update its equivalent *before* `resolveSolidNowAll()` /
   `checkpointAll()`.  Compute the target from the PREVIOUS frame's
   standing-player references (kept as instance fields) plus the
   CURRENT player x positions -- ROM does that via per-player
   standing bits on `status(a0)` and reads of `x_pos(a1)` for the
   selected character.
2. The previous-frame standing references are valid because ROM
   itself reads them before the collision call clears / re-sets them.
   In the engine, the latched `standingPlayer1` / `standingPlayer2`
   fields from the end of the prior `update()` give the same view.
3. Watch for sibling helpers that already follow the ROM order:
   `BridgeObjectInstance` (S2 EHZ bridge) calls
   `updateDepressionState()`, `rebuildBridgeShape()`,
   `updateSlopeData()` FIRST and only then runs `checkpointAll()`.
   `Sonic3kCollapsingPlatformObjectInstance` and
   `AizFlippingBridgeObjectInstance` follow analogous patterns and
   are good templates for new S3K sloped solids.
4. The fix is purely a reorder; no new state, no new flags.  Don't
   try to "buffer" the previous-frame slope -- match ROM order and
   the divergence disappears.

**ROM citation.** S2 originating fix: `docs/s2disasm/s2.asm:47037-47115`
(Obj14_Main + Obj14_UpdateMappingAndCollision).  S3K analogues live
in `docs/skdisasm/sonic3k.asm` per-object: AIZ flipping bridge
state-update routine + `loc_19EB6` SolidObjCheckSloped2 call, MGZ
tilting blocks, ICZ segment columns.  Engine equivalent: any S3K
solid object's `update(int, PlayableEntity)` that calls
`services().solidExecution().resolveSolidNowAll()` should perform
slope-shape state updates BEFORE that call, mirroring ROM order.

**Originating commit.** `<pending>` (cross-game mirror of S2 P15
entry; HTZ Seesaw mapping_frame transition surfaced the ordering
issue.  S3K state-driven sloped solids share the same idiom -- ROM
updates state, then calls collision -- and a future S3K trace will
surface the same bug if the engine port reverses the order.)

---

## P17 -- Child object out_of_range uses own X instead of parent anchor, causing chunk-boundary unload

**Symptom.** A parent object's child (e.g. a multi-piece boss arm, attached
segment, swung weapon, fixed-offset projectile spawner) silently vanishes
shortly after the parent appears on screen. The parent stays alive and behaves
normally, but a feature that depends on the child (contact, launch, swing
attack) never fires. Trace replay shows the parent's state advancing
correctly while a hit/launch event that requires the child silently fails.
The engine's `parent.child` reference is non-null and `child.destroyed=false`,
but the child is no longer in `ObjectManager.dynamicObjects`.

**Root cause.** ROM dispatchers for parent+child objects often share one
`Obj_Index` table whose tail uses `move.w objoff_30(a0),d0 / jmpto
JmpTo_MarkObjGone2`. The child's init routine stores the PARENT's `x_pos`
into `objoff_30(a0)` BEFORE applying the `addi.w` offset that moves the
child relative to the parent. So both parent and child use the same camera-
relative chunk reference and unload together.

A naive engine port adds the child via `addDynamicObjectAfterCurrent` and
lets it default to `getOutOfRangeReferenceX() = getX()` (the child's
current position). The default `ObjectManager.isOutOfRangeS1` rounds X to
128-byte chunks. If the child's offset puts it into a different chunk than
the parent, the child can be unloaded as soon as the camera enters the
parent's chunk -- leaving the parent with an orphaned `child` reference and
permanent disablement of the child-dependent feature.

**What to check.** For any parent+child pair where ROM's `Obj_*_Init` does:

```
move.w x_pos(a0),objoff_30(a0)  ; save parent x BEFORE offset
addi.w #$xx,x_pos(a0)            ; apply child offset
```

the child must override `getOutOfRangeReferenceX()` to return the parent's
x position. S3K parent+child idioms to audit:
- Multi-piece boss children spawned by the main boss init
- AIZ battleship attachments (turrets, arms)
- Body segments on Caterkiller-style badniks
- Any projectile that fires from a fixed parent-relative offset and reads
  the parent via `objoff_3C`

The fix is one method:

```java
@Override
public int getOutOfRangeReferenceX() {
    return parentCenterX;  // ROM objoff_30(a0) = parent x_pos
}
```

**ROM citation.** S2 originating bug: `docs/s2disasm/s2.asm:47151`
(`Obj14_Ball_Init`), `s2.asm:46996` (Obj14 dispatcher tail with
`move.w objoff_30(a0),d0 / jmpto JmpTo_MarkObjGone2`), `s2.asm:30040-30057`
(`MarkObjGone2` chunk-rounded comparison). S3K analogue is the standard
multi-piece boss / hazard pattern; cite the specific
`Obj_Init` block when porting an S3K instance. Engine equivalent: any
`AbstractObjectInstance` subclass spawned at a positional offset from a
parent should override `getOutOfRangeReferenceX()` to return the parent's
centre X.

**Originating commit.** `<pending>` (cross-game mirror of S2 P17 entry;
HTZ Seesaw ball alone got unloaded when its chunk-boundary crossed the
camera threshold, while the parent stayed loaded.  S3K parent+child
objects share the ROM idiom and will surface the same trace divergence if
the engine port relies on the default `getX()` reference X.)

---

## P18 -- Shared monitor icon rewards use pre-move velocity tests

**Symptom.** A monitor reward applies one frame too early. The same shared
engine helper is used by S2 and S3K monitors, so a timing fix in the base
routine must be proven against all monitor-content ROM routines.

**Root cause.** The ROM monitor-content routine tests the icon's `y_vel`
before moving it. If the current rise step adds `$18` and lands exactly on
zero, the routine returns; the reward branch runs on the next object update.
A shared engine helper that applies the reward immediately after changing
`iconVelY` from negative to zero is one frame early.

**What to check.** For shared monitor code, verify S1, S2, and S3K before
changing the base routine. S3K has both S&K-side and S3-side monitor-content
code; cite the side that applies to the object being ported. If one game
differs, gate the behaviour at the owning abstraction instead of changing
every game implicitly.

**ROM citation.** S3K `docs/skdisasm/sonic3k.asm:40763-40793`; S3-side
`docs/skdisasm/s3.asm:33447-33476`; S2 analogue
`docs/s2disasm/s2.asm:25618-25631`; S1 analogue
`docs/s1disasm/_incObj/26, 2E Monitors and Power-Ups.asm:35-43`.

**Originating commit.** `<pending>` (cross-game mirror of S2 P19 entry;
CNZ speed-shoes monitor reward timing advanced the S2 CNZ frontier from f976
to f1146 after confirming S1, S2, and S3K all use the same pre-move velocity
test).

---

## P19 -- AllocateObject ported as FindNextFreeObj changes same-pass dispatch

**Symptom.** A newly created child runs one frame too early, often exposing a
queue submission, state transition, or collision side effect on the parent's
trigger frame instead of the following frame.

**Root cause.** ROM `AllocateObject`/`FindFreeObj` scans from the lowest dynamic
SST, while `FindNextFreeObj` scans forward from the running owner. Replacing an
`AllocateObject` call with engine `spawnChild()` can place the child after the
parent, where `Process_Sprites` reaches it in the same pass. The ROM may have
chosen an already-visited lower slot and deferred the child's first dispatch.

**What to check.** Match the allocation primitive literally:

1. ROM `AllocateObject` or `FindFreeObj` uses `spawnFreeChild()`.
2. ROM `FindNextFreeObj` uses `spawnChild()` (or `spawnChildAfterSlot()` when
   the ROM temporarily changes the owner pointer before searching).
3. Do not replace the distinction with an unconditional one-frame delay. Slot
   occupancy decides whether a lowest-free child runs now or next pass.
4. When timing matters, guard both the selected slot and whether it has already
   been visited in the current object pass.

**Later contact order.** CNZ's `loc_6E6E4`
(`docs/skdisasm/sonic3k.asm:146084-146099`) allocates the upright capsule
before the after-current camera child. A capsule below the boss checks
solids while the players still have results control on the release pass.
Its first unlocked contact then runs on the following pass.

**ROM citation.** Upright egg-capsule `sub_868F8` calls `AllocateObject` before
publishing `Obj_LevelResults` (`docs/skdisasm/sonic3k.asm:182069-182081`).
`Obj_LevelResultsInit` immediately queues three KosM archives on its first
dispatch (`sonic3k.asm:62582-62615`). Engine equivalents are
`spawnFreeChild()` and `spawnChild()` in `AbstractObjectInstance`.

**Originating commit.** `fix(s3k): preserve results-owner lowest-free slot`.

---

## P20 -- ROM global publication relayed through an engine-only proxy owner

**Symptom.** A control restore, camera change, or follow-up spawn happens one
or more frames late even though the producer publishes its global flag on the
correct frame. Each extra engine object in the notification chain commonly
adds one object-pass delay.

**Root cause.** ROM consumers read a shared RAM flag directly in their own SST
dispatch. An engine port instead asks an intermediate object to observe the
flag, latch it, and notify the real consumer. Slot ordering then turns a
same-pass producer-to-consumer edge into one or more deferred callbacks.

**What to check.** When a ROM object reads a global (`_unkFAA8`,
`End_of_level_flag`, `Boss_flag`, event bytes, or equivalent):

1. Let the owning engine object consume the semantic shared state directly.
2. Preserve producer/consumer SST ordering; a lower-slot write must be visible
   to a later-slot reader in the same object pass.
3. Keep proxy callbacks only for lifecycle retirement, and make them immediate
   and idempotent. Do not make gameplay timing depend on them.
4. Do not replace the shared predicate with a zone/frame timer or trace value.

**ROM citation.** CNZ end-boss `loc_6E724`
(`docs/skdisasm/sonic3k.asm:146102-146118`) writes the current camera
minimum before reading `_unkFAA8`. When `Obj_LevelResultsWait2` clears
the flag, the boss restores both players and installs `loc_6E778`
for its next dispatch. Keep the current minimum separate from the
stored bound and preserve the return after installing the callback.
When the callback leaves a live bound set by its predecessor, check for any
engine easing still targeting the previous value. Settle that easing at the
last native write and retain the event's stored bound for its own consumers.
In CNZ2, `loc_6E778` (sonic3k.asm:146121-146136) leaves the horizontal
minimum alone, as does `CNZ2_Resize` (sonic3k.asm:39454-39458).

**Originating commit.** `fix(s3k): consume CNZ results publication in boss slot`.

---

## P19 -- HurtCharacter spill may be a next-object-tick effect

**Symptom.** A trace enters hurt on the correct frame but the engine spends
rings one frame earlier than the ROM, or spilled Obj37 rings appear as fully
initialized ring objects on the hit frame instead of after the ROM owner object
runs.

**Root cause.** Some S3K solid hurt paths call `sub_24280`, which rewinds the
player's 16:16 `y_pos` by `y_vel<<8`, swaps the hurt object/player registers,
and calls `HurtCharacter`. `HurtCharacter` allocates an `Obj_Bouncing_Ring`
owner but does not itself clear `Ring_count`; the owner object's init routine
spawns the visible lost rings and zeroes the counter on its next execution.
Directly calling the engine's eager `spawnLostRings(...)` from the hurt contact
spends rings on the same comparison row.

**What to check.** When porting S3K objects that hurt via `sub_24280` or
`HurtCharacter`, confirm whether the ROM path allocates an owner object before
the visible spill. Model both the pre-hurt Y rewind and the delayed ring-spend
ordering; do not special-case the trace frame or zone.

**ROM citation.** `Obj_InvisibleHurtBlockHorizontal` routes contact through
`sub_1F58C` (`docs/skdisasm/sonic3k.asm:43308-43471`), which calls
`sub_24280` (`docs/skdisasm/sonic3k.asm:49240-49260`) before
`HurtCharacter` (`docs/skdisasm/sonic3k.asm:21101-21124`). The S3K
`Obj_Bouncing_Ring` init path reads `Ring_count`, creates spilled rings, and
clears the counter at `docs/skdisasm/sonic3k.asm:35530-35656`.

**Originating commit.** `<pending>` (ICZ hidden hurt block moved the
complete-run trace from f3174 same-frame ring spend to f3273 lost-ring
re-collection after adding delayed spill ordering and the `sub_24280` Y rewind).

---

## Why picked-up rings can free a slot four steps early

`Ani_RingSparkle` (sonic3k.asm:35884-35887) gives a delay of five.
`loc_1AC00` (sonic3k.asm:36206-36215) pre-decrements, so each mapping
lasts six passes. Elapsed-frame drawing needs six. A counter that already
tests underflow, such as a lightning pickup's, reloads five.

Check the slot again after all four frames. On pass +24 the `$FC` command
advances the routine and leaves the mapping intact at `loc_1AC68`
(sonic3k.asm:36254-36260). The caller still draws the ring. Only the
following dispatch runs `loc_1A7E4` (sonic3k.asm:35705-35712) and frees
the slot. `TestS3kLostRingSparkle` checks both the final tiles and reuse.

## P20 -- `SolidObjectFull`/`SolidObject_cont` right edge is inclusive when the ROM reject is `bhi`

**Pattern.** S3K solid helpers that route through the standard
`SolidObjectFull`/`SolidObject_cont` side bounds reject only when the relative X
comparison is strictly higher than the doubled half-width. A contact at
`relX == width*2` is still a ROM contact, so the engine object must opt into an
inclusive right edge when the disassembly shows the `bhi` reject.

**Engine symptom.** Player or sidekick state loses `Status_Push` at the exact
right edge of a solid. The AIZ2 rock case had Sonic at the edge after a
roll-stop animation clear; ROM re-set `Status_Push` through the inclusive
side-contact path, while the engine default exclusive edge let the push bit
stay clear until the object opted into `usesInclusiveRightEdge()`.

**What to check.** When porting an S3K solid:
1. Read the object's helper call and the helper's X reject branch. If it uses
   the standard `bhi` reject, implement `usesInclusiveRightEdge()`.
2. Keep the rule object-local; bespoke collision handlers and objects using a
   different helper may have different edge semantics.
3. Add an exact-edge test where the player's native `x_pos` satisfies
   `relX == width*2`, and assert the player/object push state matches ROM.

**ROM citation.** AIZ/LRZ/EMZ rock uses the standard solid side-contact path;
the S&K-side helper rejects the X bound with `bhi` and then sets `Status_Push`
in the side branch (`docs/skdisasm/sonic3k.asm:41443-41446,41534-41540`).
The S2 Obj42 SteamSpring mirror is documented in the S2 pitfall catalogue.

**Originating commit.** `<pending>` cross-game mirror of the S2 MTZ SteamSpring
inclusive right-edge fix; prior AIZ2 rock fix advanced `TestS3kAizTraceReplay`
from frame 14193 to frame 14299.

**Cross-game back-ref.** Same `bhi`-inclusive-right-edge rule confirmed in S1
`SolidObject` (`docs/s1disasm/_incObj/sub SolidObject.asm:167-168`), commit
`caf70abb7` (FZ boss exact-edge roll-bounce, f837 -> f1724). See
`s1-implement-object/rom-pitfalls.md` P14.

---

## P21 -- Multi-piece objects spawn a real OST slot per part via `AllocateObject`/`AllocateObjectAfterCurrent`, not internal arrays

**Pattern.** A chain / multi-segment / multi-piece object must spawn each part as
a genuine SST-slot object through `AllocateObject` (lowest free slot) or
`AllocateObjectAfterCurrent` (next free after parent), exactly as ROM does.
Modeling the pieces as one object carrying internal position arrays (or reserving
slots without occupying them) under-allocates the dynamic object RAM, shifting
every later `AllocateObject`/streaming slot → cascading slot drift and a
downstream object mis-slotted much later. Count matters: a ROM `dbf d1` loop with
`d1 = N` runs N+1 times (body + fall-through).

**What to check.** Trace the ROM spawn loop; each `AllocateObject*` +
`obID` write is a real child object the engine must spawn as a real
`ObjectInstance` on its own slot (`spawnFreeChild` for `AllocateObject`,
`spawnChild` for `AllocateObjectAfterCurrent` — see P46 in the S2 catalogue for
the allocator mapping). Render-only children still occupy a slot. Parent-recreated
render-only children resolve via `TestRewindCoverageGuard` baseline entries.

**ROM citation.** `docs/skdisasm/sonic3k.asm:37951` (`AllocateObject`, lowest
free) / `:37917` (`AllocateObjectAfterCurrent`, after parent).

**Originating commit (S1 origin).** `9f47f557f` (S1 swinging-platform chain links
spawned as real OST slots; `docs/s1disasm/_incObj/15 Swinging Platforms.asm:67-105`).
See `s1-implement-object/rom-pitfalls.md` P8.

**S3K confirmation.** CNZ Batbot's render-only body and lamp are also real
`CreateChild1_Normal` SSTs. Restoring their after-parent slot occupancy and
independent raw animation advanced the complete-run physics frontier from
f3129 to f4100 (`docs/skdisasm/sonic3k.asm:186288-186500`).

---

## P22 -- Object delete/cancel checks run only in the routines that `bsr` them, not every frame

**Pattern.** A child/projectile delete-or-cancel subroutine (`*_ChkCancel`,
`*_ChkDel`) is reached by ROM only from specific `Obj_routine` jump-table entries,
not from the active/in-flight routine. Calling it from the engine object's
per-frame update unconditionally deletes the object during a phase ROM keeps it
alive → its slot frees at the wrong time → slot drift.

**What to check.** Find every `bsr`/`jsr` to the delete/cancel subroutine and note
which `Obj_routine` values reach it. Gate the engine call to the equivalent
engine routine/state; do not run it from the shared per-frame entry.

**ROM citation.** S3K objects dispatch through `Obj_routine` index tables; a
delete/cancel subroutine belongs only in the routines that `bsr` it (same dispatch
structure as S1/S2). S1 origin:
`docs/s1disasm/_incObj/22, 23 Badnik - Buzz Bomber and Missile.asm:162-194,220-249`.

**Originating commit (S1 origin).** `53da8c24a` (S1 Buzz Bomber Missile cancels
only in flare phase, not active — deleted ~840 frames early). See
`s1-implement-object/rom-pitfalls.md` P9.

---

## P23 -- Dormant / consumed objects must not be in `Collision_response_list` until active

**Pattern.** S3K only touch-checks objects that added themselves to
`Collision_response_list` during ExecuteObjects. So an object in a pre-activation
waiting state, or a broken/consumed terminal state, must not be present in the
response list (equivalently, its engine `getCollisionFlags()` returns `0`) until
it activates — otherwise it can hurt the player while dormant, or preempt an
adjacent live object's contact. This is the S3K analog of S1's `obColType ==
col_none` / S2's `collision_flags == 0` skip.

**What to check.** For any object with a waiting state or a consumed terminal
state: trace when ROM adds it to / removes it from the response list (or writes
its `collision_flags`). Gate the engine's `getCollisionFlags()` to `0` outside
the active window, derived from the (monotonic) activation routine — no new
rewind field.

**ROM citation.** `docs/skdisasm/sonic3k.asm` `Collision_response_list` (built
during ExecuteObjects; only added objects are touch-checked). S1 origin:
`Sonic ReactToItem.asm:52-53` (`tst.b obColType / bne`).

**Originating commits (S1 origin).** `466f408a8` (S1 broken monitor clears col
type — *consumed* case) + SYZ Roller dormant case. See
`s1-implement-object/rom-pitfalls.md` P7 and P11.

**Cross-game note.** Off-screen-delete render-bound (S1 P10 / S2 P52: use the ROM
render box / `out_of_range` camera-coarse bound, not a raw `isOnScreenX(<N>)`
margin) is already covered for S3K by P17 (child uses own X vs parent anchor) and
the inline `out_of_range` camera-coarse checks (`docs/skdisasm/sonic3k.asm`
`.enemy_out_of_range` family). Verify each short-lived object deletes on the ROM
camera-coarse bound keyed on its width, not a fixed engine margin.
The same rule applies to behavior gates that read retained `render_flags` bit 7:
CNZ Clamer's frame-8 projectile needs the full `$14x$10` render box, not an
X-only visibility check (`docs/skdisasm/sonic3k.asm:186023-186035`).

---

## P24 -- Object pushes the player: `add.w speed,x_pos(a1)` / `move.w pos,x_pos(a1)` preserve the rider's sub-pixel -- never `setCentreX`/`setCentreY` (they ZERO it)

**Symptom.** A frontier reads as a "sub-pixel RAM-gated" small constant X/Y residual: the engine is byte-exact with ROM until an object first pushes/carries the player (conveyor, fan, moving solid, `MvSonicOnPtfm`-style carry, `SolidObject` side-push), then a CONSTANT fraction behind, crossing an integer boundary 1 frame off.

**Root cause.** S3K object->player position writes operate on the PIXEL word only -- `add.w <speed>,x_pos(a1)` / `sub.w d0,x_pos(a1)` / `move.w <pos>,x_pos(a1)` write the `x_pos`/`y_pos` pixel word and leave the sub-pixel word UNTOUCHED. S3K positions are 16.16 (`x_pos` pixel word at `$10`, sub-pixel word at `$12`; `y_pos` at `$14`/`$16`), so a `.w` write to the pixel word preserves the 16-bit fraction, just like S1/S2. The engine's `setCentreX(short)` / `setCentreY(short)` ZERO the sub-pixel; any object-push path using them discards fraction every frame.

**What to check / fix.** For any S3K object that pushes/carries the player or sets him to a pixel position the ROM writes via `add.w`/`sub.w`/`move.w` to the pixel word: use `player.shiftX/shiftY` (incremental push) or `setCentreXPreserveSubpixel`/`setCentreYPreserveSubpixel` / `setX`/`setY` (set-to-position). Keep `setCentreX`/`setCentreY` ONLY where ROM explicitly clears the fraction (e.g. `move.w #0,x_sub(a1)` or a full 32-bit replace that overwrites the sub word). FAITHFUL-OR-BOUNCE per call site against the object's actual routine in `docs/skdisasm/sonic3k.asm`. (Note: HCZ conveyors and moving platforms are the prime S3K candidates.)

**Also covers object SELF-motion.** Same rule when an object moves ITSELF (`add.w speed,x_pos(a0)` preserves its own 16.16 sub-pixel word): a rideable object that self-moves via a sub-pixel-zeroing centre setter drifts ~1px and surfaces it where the player rides/hits it. Use `SubpixelMotion.moveSprite`/`shiftX`/`shiftY`. (Objects that move in integer pixel steps with no sub-pixel accumulator need no change.) See S1 P15 for the `-Dobjsubpxaudit` method.

**Originating commit (S1 origin).** `b5bc778d4` (S1 Conveyor preserves rider sub-pixel via `shiftX`; SBZ2 f2224 -> f2323). See `s1-implement-object/rom-pitfalls.md` P15 / `s2-implement-object/rom-pitfalls.md` P53.

---

## P25 -- Obj37 post-owner ring allocation is S3K after-current, unlike S2

**Pattern.** S3K `Obj_Bouncing_Ring` keeps the HurtCharacter-created owner slot
for ring 0, then allocates each remaining ring with
`AllocateObjectAfterCurrent`. Do not replace this with S2's plain
`AllocateObject` remainder semantics.

**Engine symptom.** A hurt spill appears with the right count but the post-owner
ring slots fill earlier low holes instead of following the owner/previous ring.
This shifts the dynamic-object countdown phase and can move ring floor probes,
collection windows, or same-frame object execution.

**What to check / fix.**
1. Treat owner preallocation and post-owner allocation as separate ROM facts.
2. For S3K, keep the post-owner chain anchored to the owner/previous Obj37 slot
   via `AllocateObjectAfterCurrent`.
3. Cross-check S2 separately: S2 also preallocates an Obj37 owner, but its
   `Obj37_Init` calls plain `AllocateObject` for the remaining rings.

**ROM citation.** S3K `HurtCharacter` creates the first Obj_Bouncing_Ring owner
(`docs/skdisasm/sonic3k.asm:21101-21124`). `Obj_Bouncing_Ring` then loops with
`AllocateObjectAfterCurrent` for the remaining rings
(`docs/skdisasm/sonic3k.asm:35589-35631`). S2 analog:
`docs/s2disasm/s2.asm:85444-85461,25125-25146`.

**Originating commit (S2 origin).** `d27307e27` S2 ARZ2 Obj37 allocation split:
see `s2-implement-object/rom-pitfalls.md` P79.

---

## P26 -- Obj_WaitOffscreen consumes retained Render_Sprites state

**S3K-specific.**

**Symptom.** A dormant badnik begins its patrol one object dispatch early or
late, so its touch box misses an exact-edge player contact much later even
though its velocity and collision size are correct.

**Root cause.** `Obj_WaitOffscreen` replaces the operation pointer with
`loc_85AD2`. That routine reads render bit 7 left by the preceding
`Render_Sprites` pass, restores the saved pointer on its own dispatch, and
only runs the original object's setup on the following dispatch. Recomputing
visibility inside `update()` collapses the render/restore boundary and can also
sample the pre-scroll camera instead of the render-visible camera.

**What to check.** For every object that calls `Obj_WaitOffscreen`:

1. Keep the placeholder, pointer-restore, and object-setup dispatches separate.
2. Retain visibility from the post-camera render phase; do not infer render bit
   7 from a fresh camera query inside the next object update.
3. Use the placeholder's authored render extent and include any camera motion
   between object execution and the render pass.
4. Keep collision disabled until the setup dispatch writes the object's real
   collision flags.

**ROM citation.** `Obj_WaitOffscreen` and `Render_Sprites` at
`docs/skdisasm/sonic3k.asm:180357-180389,36358-36405`; Jawz caller at
`183518-183570`.

**Originating commit.** `<pending: HCZ milestone 46>`.

**CNZ confirmation.** The retained routine also performs its coarse-X deletion
while still dormant. A never-visible Batbot wrapper otherwise held slot 6 until
the later near Batbot loaded, shifting the complete-run allocation order
(`docs/skdisasm/sonic3k.asm:180370-180391`).

---

---

## IceCap miniboss child counts under slot pressure

`loc_711EC` (sonic3k.asm:149771-149782) asks for eight orbs and six
shards. Only successful allocations receive an update. Derive the active
arrays from the admitted slots before drawing random numbers or building
touch regions. Compare the empty, partial and full families after a
destructive restore. The body can outlive the debris if cleanup waits on
an explosion controller that never found a slot.

When a rising orb steps in the wrong direction, compare the low bit of
`V_int_run_count` at `loc_7151E` (sonic3k.asm:150065-150074). One
interrupt between object passes can change that bit independently of
the orb's age. `TestIczMinibossSlots` covers both failure modes.

## P27 -- Animation callbacks own child allocation and routine handoff

**Symptom.** A child object becomes visible or interactive dozens of frames
early even though its parent has entered the apparently correct routine. Later
player movement diverges when the premature child first overlaps or applies a
force.

**Root cause.** The parent routine starts an `Animate_Raw*` script and stores a
callback in `$34`; the callback performs the child allocation and routine
advance only after the animation command/counter completes. Spawning the child
on routine entry collapses the animation-owned boundary. Accelerating scripts
such as `Animate_RawGetFaster` can make this error much larger than one frame.

**What to check.**

1. Read the complete animation data, including delay, loop/end command, and any
   extra counter byte consumed by the animation helper.
2. Keep routine entry, animation completion, callback dispatch, child
   initialization, and first active child dispatch as distinct boundaries.
3. If a consolidated engine object folds the child into its parent, determine
   whether allocation lands above or below the current SST slot. An above-slot
   child can consume routine 0 in the callback's same ExecuteObjects pass, so
   the callback itself may already represent its initialization boundary.
4. Allocate from the callback's native slot/order path, not merely when the
   parent first appears active.
5. When a parent callback mutates its routine, retain any later child-slot work
   from that same ExecuteObjects pass; do not re-gate folded child behavior on
   the parent's post-callback routine.

**ROM citation.** HCZ end-boss turbine `loc_6B1E6` installs
`byte_6BDF4` and callback `loc_6B212`; that callback alone creates the water
column. The column later creates spray child `loc_6B3DE`, whose
`loc_6B3FC` setup returns before `loc_6B410` begins suction
(`docs/skdisasm/sonic3k.asm:141095-141134,141270-141294,142306-142312,
177749-177792`).

**Originating commit.** `<pending: HCZ milestone 51>`.

---

## P28 -- Preserve mutable data registers across sequential P1/P2 helper calls

**Symptom.** Player 1 matches an object force or carry routine while Player 2
moves in the wrong direction or by the wrong amount, despite both calls using
the same helper and apparently identical geometry.

**Root cause.** The parent routine initializes a data register once and invokes
the helper for P1 and P2 without restoring it. If the helper negates,
increments, shifts, or otherwise mutates that register, P2 consumes the value
left by P1. Recomputing an absolute result independently per player changes the
native behavior.

**What to check.** Trace every input/output register across the full caller,
not only inside the helper. Port native player order and thread every mutated
value through eligibility early returns as well as the active branch.

An identity-keyed contact batch is a lookup, not that dispatch order. ICZ's
`sub_8BA1C` invokes P1 then P2, while `sub_8BA7E` changes the platform's shared
Y velocity between riders (`sonic3k.asm:190449-190485`). Iterating the batch's
`IdentityHashMap` can swap their impulses across allocations or diagnostic
builds. Consume the semantic player roster in native order, validate that it
matches the fresh checkpoint, and process engine extensions afterward. A
regression fixture can assign P1 last in the actual map traversal while keeping
the declared P1/P2 roster fixed; it must not depend on random identity hashes.

**ROM citation.** HCZ `sub_6B9AC` initializes `d2=+$20000` once, then calls
`sub_6B9C8` for P1 and P2. A player right of the column negates `d2`, so the
second player's direction depends on the first call. Its sibling `sub_6B9E2`
likewise shares `a1`; P1 carry consumes `(a1)+`, shifting P2's grab-zone table
view by one word (`docs/skdisasm/sonic3k.asm:141822-141946,141990-141995`).

**Originating commit.** `<pending: HCZ milestone 53>`.

---

## P29 -- Touch-list coordinates follow the add-to-list call site

**Symptom.** A moving hazard hurts one frame early or late at an exact vertical
or horizontal edge even though its final rendered position matches ROM.

**Root cause.** Collision-response membership and coordinate timing are
separate facts. A routine can move or refresh a child immediately before
`Add_SpriteToCollisionResponseList`; that entry must expose the refreshed live
coordinate, while objects that add before movement retain their earlier sample.

**What to check.** Read the entire operation tail and locate movement/child
refresh relative to the exact list-add helper. Opt the specific object into
current touch state only when the ROM adds after movement; do not globally
change previous-list snapshot semantics.

**ROM citation.** HCZ turbine `loc_6B1A8` dispatches its routine, calls
`Refresh_ChildPosition`, then tail-calls
`Child_DrawTouch_Sprite2_FlickerMove`, which adds the refreshed child
(`docs/skdisasm/sonic3k.asm:141084-141098,178230-178244`). CNZ Batbot likewise
runs `Chase_Object` and `MoveSprite2` before its draw/touch tail
(`docs/skdisasm/sonic3k.asm:186405-186412,20692-20746`).

**Originating commits.** `<pending: HCZ milestone 56>`; CNZ f2920 Batbot live
touch-coordinate milestone.

---

## P30 -- Controller persistence must follow the ROM's active-state gate

**Symptom.** A distant controller no longer affects players, yet its SST slot
remains occupied for the rest of the act. A much later boss child or lost-ring
spill then allocates into a different slot and observes a different object-loop
countdown phase.

**Root cause.** Invisible controller objects are often persistent only while a
player-owned phase/capture byte is nonzero. If the idle tail explicitly calls
`Delete_Sprite_If_Not_In_Range`, unconditional engine persistence converts a
temporary capture safeguard into a permanent slot leak.

**What to check.** Trace every per-player state byte tested immediately before
the range-delete helper. Make persistence depend on those active states, and
let ordinary off-screen deletion clear placement-loaded state so the controller
can respawn if the camera returns.

**ROM citation.** HCZ twisting loop `loc_3909C` tests both player phase bytes
and calls `Delete_Sprite_If_Not_In_Range` only when both are zero
(`docs/skdisasm/sonic3k.asm:76523-76546,37302-37317`).

**Originating commit.** `<pending: HCZ milestone 57>`.

---

## P31 -- Routine handoff does not imply immediate collision disable

**Symptom.** A spinning or animated hazard becomes harmless as soon as its
parent clears an activation flag, while ROM still permits one or more contacts
during the visible slowdown/retraction animation.

**Root cause.** The routine handoff installs an `Animate_Raw*` script but does
not write `collision_flags`. Collision remains owned by the later animation
callback, so clearing it on routine entry shortens the native touch lifetime.

**What to check.** Track the collision byte separately from the routine and
animation speed. Locate the exact instruction that clears it and preserve the
old value through every intermediate animation dispatch.

**ROM citation.** HCZ end-boss turbine `loc_6B244` selects routine 8 and
`byte_6BE01`; `loc_6B262` alone clears collision after
`Animate_RawGetSlower` completes (`docs/skdisasm/sonic3k.asm:141149-141171,
142249-142257,177749-177792`).

**Originating commit.** `<pending: HCZ milestone 59>`.

---

## P32 -- Operation-pointer handoff can transfer reference ownership

**Symptom.** Rewind capture reports a stale reference after a former parent
unloads, or an independently launched child disappears early because it still
uses the generic lifetime of its attached phase. A downstream effect can also
outlive the launched child it still reads.

**Root cause.** A child can read `parent3` while attached, then replace its
operation pointer with a launched routine that never reads the former parent
again. Retaining that Java reference invents an ownership edge after the ROM
handoff. Conversely, a separately allocated trail that still reads the
launched child's status remains owned by that child until its native delete
marker becomes visible.

**What to check.** Trace every parent-pointer read before and after the
operation-pointer write. Sever both directions only when the new operation no
longer consumes the old parent; keep downstream children attached to the
object whose state they still read. Reproduce the exact
`Sprite_CheckDeleteTouchXY` bounds and one-entry delete-marker timing, and opt
only the independent operation out of generic culling. Rewind recreation must
use the captured `RewindObjectContext.spawn()` metadata rather than probe
constructor defaults.

**ROM citation.** Turbo Spiker's attached shell reads `parent3`; `loc_87D72`
installs independent `loc_87DA4`, while the separately allocated trail at
`loc_87DC0` continues reading the shell's status bit 7
(`docs/skdisasm/sonic3k.asm:184127-184176`). The range helper installs the
delete operation and sets that marker before the slot is freed on its next
entry (`docs/skdisasm/sonic3k.asm:179123-179138,179227-179230`).

**Originating commit.** `<pending: Turbo Spiker HCZ closure repair>`.

---

## P33 -- Standing-bit consumers can run before the solid helper

**Symptom.** A launcher, switch, or platform reacts on the exact landing frame,
anchoring or accelerating the player one frame before the ROM.

**Root cause.** The object routine tests its existing p1/p2 standing bits before
calling `SolidObjectTop` or `SolidObjectFull`. A compatibility callback after the
engine resolves contact observes the newly established bit instead. Use a manual
solid checkpoint: consume `previousStanding` first, then resolve the helper.

**What to check.** Preserve the instruction order around every standing-bit test
and solid-helper call. Do not treat an object-local standing test as a post-contact
listener unless the disassembly actually calls the helper first.

**ROM citation.** FBZ/DEZ player launcher `loc_3B97A` calls `sub_3B9D8` for both
players before `SolidObjectTop` (`docs/skdisasm/sonic3k.asm:79456-79468`).

**Originating commit.** `<pending: FBZ complete-run trace f202>`.

---

## P34 -- Byte access to a word field selects a big-endian half

**Symptom.** A word accumulator reverses, clamps, or changes phase far too early,
although its word-sized integration and final position formula look correct.

**Root cause.** A 68k byte instruction at the word field's base address reads the
word's high byte. Java `value & 0xFF` reads the low byte instead. For a word at
`$32(a0)`, `cmp.b $32(a0),d2` compares `(value >>> 8) & 0xFF`.

**What to check.** Record both the operand size and the exact SST address for every
mixed byte/word access. Model 16-bit wrapping separately from selecting the high or
low byte; never infer the byte half from the Java variable name.

**ROM citation.** FBZ floating-platform drop routine integrates word `$32(a0)` but
compares byte `$32(a0)` at `loc_3A6D0` (`docs/skdisasm/sonic3k.asm:78308-78357`).

**Originating commit.** `<pending: FBZ complete-run trace f681>`.

---

## P35 -- Predictive terrain helpers probe the next centre, not a sprite edge

**Symptom.** A walking badnik turns at a nonexistent ledge, patrols in the wrong
direction, and misses a later player collision even though its velocity and timers
match the disassembly.

**Root cause.** `ObjHitFloor2_DoRoutine` predicts one additional X integration
(`x_pos + x_vel << 8`) and passes that centre X to `ObjCheckFloorDist2`. Replacing
it with `currentX +/- width_pixels` changes both the coordinate and the cadence.

**What to check.** Follow the exact helper body before choosing a generic patrol
probe. Preserve its fixed-point prediction, centre/edge semantics, y-radius use,
and signed acceptance band (`-1 <= distance < $C`).

**ROM citation.** `ObjHitFloor2_DoRoutine` and `ObjCheckFloorDist2`
(`docs/skdisasm/sonic3k.asm:178077-178098,20090-20104`); FBZ Blaster calls it at
`loc_89512` (`docs/skdisasm/sonic3k.asm:186551-186565`).

**Originating commit.** `<pending: FBZ complete-run trace f868>`.

---

## P36 -- Directional grab endpoints can exclude a capture cell

**Symptom.** A player releases from a horizontal grab at the correct endpoint,
then is re-captured on the next frame even though the ROM remains free.

**Root cause.** The same subtype/orientation bit that selects the endpoint can
also exclude one quantized capture cell. Porting only the endpoint release test
leaves the generic capture box active at that boundary. The ROM aligns the
relative coordinate to a $20-pixel cell before testing the one-sided exclusion.

**What to check.** Trace both the release branch and the subsequent capture
routine. Preserve signed relative-coordinate wrapping, the exact
`(delta + range) & ~$1F` quantization, and which outer cell is rejected for
each orientation. Keep this separate from any generic post-release cooldown;
the exclusion is positional and remains valid when the cooldown is zero.

**ROM citation.** FBZ horizontal chain capture `loc_3ACEA` quantizes the
relative X coordinate and rejects the leftmost or rightmost cell according to
subtype bit 6 / status bit 0
(`docs/skdisasm/sonic3k.asm:78824-78859`).

**Originating commit.** `<pending: FBZ complete-run trace f1658>`.

---

## P37 -- A prior collision list can still expose live object coordinates

**Symptom.** A moving object is present in the expected collision-response
list, but a player misses it by one movement step at an exact hitbox edge.

**Root cause.** S3K's `Collision_response_list` preserves prior-pass
membership as SST pointers, not copied position records. When the player slot
runs before the next object pass, dereferencing the pointer reads the object's
live frame-start `x_pos` / `y_pos`. Pairing the prior membership with an
older engine pre-update snapshot makes coordinates two object passes stale.

**What to check.** Separate list membership timing from pointed-to state timing.
For pointer lists, preserve which objects were published by the prior pass but
read fields from the live object at the consuming slot. Use a retained
pre-update position only for pipelines whose list/snapshot contract actually
copies coordinates. Include inclusive-edge tests because a one-step error can
otherwise remain invisible.

Check the consuming slot as well. Player touch and screen attacks run before
`Obj_ResetCollisionResponseList`. The Super Tails Flickies run after the reset
and read the entries earlier objects have already published in the current pass.
A stale entry can let a Flicky consume a boss hit one dispatch before the
player's next touch. See `SpawnLevelMainSprites` (sonic3k.asm:8144),
`Obj_ResetCollisionResponseList` (sonic3k.asm:8499-8501), and
`Obj_SuperTailsBirds_FindTarget` (sonic3k.asm:35333-35360).

**ROM citation.** `Touch_Process` reads an SST pointer from
`Collision_response_list`, then reads `x_pos(a1)` and `y_pos(a1)` live
(`docs/skdisasm/sonic3k.asm:20697-20753`). FBZ complete-run f2038 exposes
the distinction with a TechnoSqueek moving from $04CA to $04C8 at the
Insta-Shield's inclusive 48x48 edge.

**Originating commit.** `<pending: FBZ complete-run trace f2038>`.

---

## P38 -- Object update counters are not automatically `Level_frame_counter`

**Symptom.** A globally phased moving object is consistently one step ahead or
behind the ROM, and a player receives an otherwise-correct landing or ride-seat
offset from that displaced surface.

**Root cause.** `ObjectManager` passes its free-running VBlank-style execution
counter to `ObjectInstance.update(...)`. A disassembly routine that explicitly
reads `Level_frame_counter` must instead use the gameplay counter exposed by the
injected level manager. Treating both clocks as interchangeable can survive
unit tests that call `update(frame, ...)` directly, then drift after replay
bootstrap, title-card preludes, lag frames, or seamless transitions.

**What to check.** Identify the exact ROM counter symbol and whether the object
runs before the engine's late-frame gameplay-counter increment. For S3K
`Process_Sprites`, `services().levelManager().getFrameCounter() + 1` is the
currently visible `Level_frame_counter`; keep the update argument only as an
isolated-test fallback. Do not introduce a zone, route, or trace-frame phase
offset. Add a test whose update argument deliberately differs from the injected
gameplay counter.

**ROM citation.** FBZ floating platform mode 3 reads
`(Level_frame_counter+1).w` at `loc_3A664`
(`docs/skdisasm/sonic3k.asm:78270-78284`). FBZ complete-run f2641 shows the
engine platform at Y `$0AA6` while its retained prior position and the ROM's
current position are `$0AA7`; both solid routines apply the correct `$2D`
landing-seat delta.

**Originating commit.** `<pending: FBZ complete-run trace f2641>`.

---

## P39 -- `Oscillating_table` addresses include a two-byte control word

**Symptom.** An oscillating object jumps between extreme positions, misses an
otherwise-valid ride contact, or appears to read `$00`/`$FF` where the ROM
uses a smoothly changing oscillator value.

**Root cause.** S3K labels the complete structure `Oscillating_table`: a
two-byte control word followed by interleaved oscillator values and deltas.
The engine's `OscillationManager.getByte(...)` and `getWord(...)` address only
the data payload after that control word. Passing a raw disassembly address
such as `Oscillating_table+$0A` therefore reads payload offset `$0A` instead of
the correct `$08`, commonly selecting a delta high byte rather than the value
high byte.

**What to check.** Establish whether the abstraction accepts an address into
the complete ROM table or into its payload. For `OscillationManager`, subtract
two from an `Oscillating_table+offset` expression. Use a test snapshot whose
value and delta high bytes are intentionally different; default oscillator
data can hide the error when adjacent bytes happen to agree. Prefer named
constants documenting both the ROM expression and the translated payload
offset.

**ROM citation.** FBZ floating platform modes 1 and 2 read
`Oscillating_table+$0A` and `Oscillating_table+$1E` at `loc_3A63A` and
`loc_3A646` (`docs/skdisasm/sonic3k.asm:78252-78269`). The engine payload
offsets are `$08` and `$1C`. FBZ complete-run f2795 exposed the incorrect raw
offsets as a subtype `$10` platform alternating between Y `$0A80` and `$0B7F`
instead of presenting the ROM landing surface near `$0A9D`.

**Originating commit.** `<pending: FBZ complete-run trace f2795>`.

---

## P40 -- Object-controlled frames still advance global controller edges

**Symptom.** A player correctly escapes an object by pressing jump, but on the
first free frame an elemental-shield move, flight, glide, or another
second-press action fires even though the button was only held.

**Root cause.** The ROM's V-int controller update derives `Ctrl_1_Press` from
the global held-state transition every frame. `object_control` can skip the
player movement routine, but it does not pause that controller edge detector.
An engine-local movement edge latch that returns before observing input during
object control remains stale; when movement resumes, the still-held button is
mistaken for a new press.

**What to check.** Separate controller edge generation from whether normal
player physics runs. On every object-controlled movement-suppression frame,
advance the held-state latch used to derive the next press edge. Do not replay
or synthesize a press when the button remains held after the object consumes
it. Test a press on the final controlled frame followed by the same held input
on the first uncontrolled frame, using a visible second-press ability so the
failure cannot hide as an internal boolean.

**ROM citation.** FBZ horizontal chain Obj72 tests the A/B/C press bits in
`Ctrl_1_logical` and releases the player in `sub_3AA7E`
(`docs/skdisasm/sonic3k.asm:78554-78609`). In the complete run, f3061 has
`Ctrl_1_logical=$1810` and performs the chain jump; f3062 has `$1800`, so the
held B is not a second press. The stale engine edge instead invoked Fire Shield
dash and wrote `x_vel=ground_vel=$0800`, `y_vel=0`.

**Originating commit.** `<pending: FBZ complete-run trace f3062>`.

---


## P41 -- Moving solids need a stable live-SST latch owner

**Symptom.** A jump from a moving platform receives S3K's one-pixel
upward-contact lift, or a continuing rider loses standing/pushing ownership,
even though the previous frame ended on the same object instance.

**Root cause.** ROM standing and pushing bits live in the object's SST status
byte, so moving the object does not change their owner. In the engine,
`AbstractObjectInstance.updateDynamicSpawn(...)` replaces `getSpawn()` with
an immutable `ObjectSpawn` containing the new coordinates. The generic solid
latch normally uses that spawn value as its key. A moving object that does not
opt into an instance-scoped key therefore publishes each coordinate as a new
latch owner; the next `SolidObjectFull` pass cannot observe the prior standing
bit and can fall through into new-contact classification.

**What to check.** Any solid that calls `updateDynamicSpawn` while it can carry
or push a player should declare `usesInstanceSolidStateLatchKey() == true`.
This is a provider/profile decision, not a zone or trace-frame branch. Add a
contract test alongside the object's movement-profile tests. Do not globally
replace spawn keys with instance keys: placed-object latches intentionally use
stable spawn identity across unload/reload, while a live moving SST slot owns
its transient status locally.

Use the same opt-in for dynamic solids that can share equal spawn records.
Lava Reef's stream platforms repeat their initial X in separate slots.
`sub_79FFE` (sonic3k.asm:162424-162438) calls
`Displace_PlayerOffObject` (sonic3k.asm:180142-180159), which checks
the breaking slot's standing bits. A regression should seat the player on
one platform and break the other to verify the rider retains that support.

**ROM citation.** FBZ Obj71 updates `x_pos`/`y_pos` through its movement
callbacks and then calls `SolidObjectFull_Offset`
(`docs/skdisasm/sonic3k.asm:78205-78340`); its standing bits remain in that
same object's `status(a0)`. At complete-run f3199, the subtype `$30` platform
moved from X `$0BBB` to `$0BBD`. Losing the old coordinate-keyed standing
bit let `SolidObject_cont -> loc_1E154` apply `subq.w #1,y_pos` to Sonic's
otherwise exact jump. Instance-scoped ownership advanced the strict frontier
to f3222.

The same rule applies independently to every real child/member SST slot. FBZ
Obj77 rotating-platform members update their circular `x_pos`/`y_pos` and call
`SolidObjectFull` from `loc_3B86A`/`loc_3B8C2`
(`docs/skdisasm/sonic3k.asm:79374-79429`). At complete-run f15331 the special
member's native P2-pushing bit clears in its unchanged slot status byte
(`$C0->$80`), and `sub_1E0C2` clears Tails' `Status_Push`. A coordinate-keyed
engine latch instead remained under the member's prior dynamic spawn after it
moved from Y `$0186` to `$0184`. Instance-scoped ownership lets the same live
member clear its old push bit without conflating sibling members.

DEZ's vertical conveyor independently reproduces this at original cold row
3268: `loc_47A14 (sonic3k.asm:93712-93733)` moves Y before
`loc_47A58 (sonic3k.asm:93735-93749)` calls the full-solid helper. Preserve
its live instance key and keep the riding record until its own checkpoint
(only the ridden object's own helper releases an airborne rider); an earlier
solid's call must not consume this owner's return. Native `loc_1DC98 (sonic3k.asm:41075-41081)` clears support without changing the correct jump Y.
Check both participants, moving metadata, replacement-slot allocation and real
recreation/forward replay, as in `TestS3kDezConveyorPadSolidOwnership`.

**Originating commits.** `<pending: FBZ complete-run traces f3199 and f15331>`.

---

## P42 -- SolidObject_cont's unsigned BHI keeps the exact right edge solid

**Symptom.** A player at the precise right-hand boundary of a platform or trap
fails to stand or push for one frame, while positions one pixel farther inward
behave correctly.

**Root cause.** The shared ROM routine compares the unsigned horizontal
distance and rejects it with `bhi`, not `bhs`. Equality therefore remains
inside the solid span. Expressing the test as a conventional half-open range
silently excludes the exact boundary.

**What to check.** Read the branch mnemonic at the shared solid callsite and
encode its equality semantics in the object's `SolidRoutineProfile`. Add a
test at exactly `d1 * 2`, not only at interior and exterior coordinates.

**ROM citation.** FBZ ObjE4 passes `d1=$1B` to `SolidObjectFull`; the shared
`SolidObject_cont` rejects only with unsigned `bhi`
(`docs/skdisasm/sonic3k.asm:41439-41447`). Complete-run f3637 exposed the
incorrect half-open right edge.

**Originating commit.** `<pending: FBZ complete-run trace f3637>`.

---

## P43 -- Manual RideObject_SetRide must perform the complete native reset

**Symptom.** A player lands on a manually controlled carrier at the correct
position but retains stale airborne velocity, status, or flip state, causing a
later transfer or launch to diverge.

**Root cause.** `RideObject_SetRide` is a state transition, not merely a
standing-bit assignment. A hand-written carrier path that sets ownership while
omitting the routine's velocity and movement-state resets leaves state that the
ROM clears atomically.

**What to check.** When an object reproduces `RideObject_SetRide` outside the
shared solid path, mirror every native write before publishing the ride
relationship. Test the player's velocities and status immediately after
landing and through a transfer to another carrier. If `Status_OnObj` was set,
clear the previous `interact` object's standing bit and the engine's scoped
ride record before installing the new carrier; clearing only same-family
participant tables leaves ordinary solids live.

**ROM citation.** FBZ wire-cage handling reaches `RideObject_SetRide` from
`sub_39F7E` after its custom surface check
(`docs/skdisasm/sonic3k.asm:77244-77282`). Complete-run f3887 retained stale
state until the full reset was mirrored.

**Originating commit.** `<pending: FBZ complete-run trace f3887>`.

---

## P44 -- Unsigned two-branch landing ranges can deliberately exclude zero

**Symptom.** A player lands one frame early when their feet are exactly flush
with a moving carrier's surface.

**Root cause.** Translating a pair of unsigned 68k branches into an intuitive
inclusive range can change its endpoints. In FBZ's cage routine, `bhi`
rejects positive gaps and the following unsigned `blo` also rejects zero.
The accepted band is `-$10..-$01`, not `-$10..$00`.

**What to check.** Evaluate each comparison in 16-bit unsigned ordering and
write boundary tests for `-$11`, `-$10`, `-$01`, `$00`, and `$01`.
Do not infer inclusivity from the geometric meaning of the values.

**ROM citation.** `sub_39F7E` performs `bhi` followed by
`cmpi.w #-$10,d0; blo` before `RideObject_SetRide`
(`docs/skdisasm/sonic3k.asm:77244-77282`). A BizHawk state probe at
complete-run f3936 confirmed that an exact zero gap is rejected until f3937.

**Originating commit.** `<pending: FBZ complete-run trace f3936>`.

---

## P45 -- S3K rideables must publish the native Tails_CPU_interact pointer bank

**Symptom.** Sonic remains exact while CPU Tails later diverges around an
object that Tails previously rode, often long after the object has left the
screen.

**Root cause.** S3K stores the high word of the interacting object's code
pointer in `Tails_CPU_interact`. The value can persist beyond the contact and
affect the CPU routine. A rideable object without
`RomObjectCodePointerProvider` leaves the engine bank word at zero even when
all visible solid behavior is correct.

**What to check.** For objects that can become Tails' native interaction
target, implement `RomObjectCodePointerProvider` with the disassembly code
bank and test it on every counted subtype/family. Preserve the latch according
to native lifetime; do not clear it merely because contact ended. Separate
active standing/control cleanup from persistent `interact`: a dismount routine
that never writes `interact(a0)` must retain the last object identity and slot.

**ROM citation.** FBZ Obj71 executes at `$0003A5DA`, and the complete-run ROM
latched `Tails_CPU_interact=$0003` at f1053 and retained it through f3990.
The floating platform and both wire-cage families therefore publish bank
`$0003`.

**Originating commit.** `<pending: FBZ complete-run trace f3990>`.

---

## P46 -- Object cadence may read Level_frame_counter+1, not the update clock

**Symptom.** Periodic child objects are consistently phase-shifted even though
their interval and movement math are correct, producing hazards at positions
that never exist in the ROM.

**Root cause.** The object gates allocation on the low byte at
`(Level_frame_counter+1).w`. A manager-supplied update counter is a different
clock and can be one or more phases away during trace playback.

**What to check.** Preserve the exact counter address and byte selection from
the disassembly. When an engine API exposes the stored level counter, apply the
native `+1` explicitly and mask to a byte before cadence tests. Use a unit
test where the manager clock is divisible by the interval but the native
counter byte is not.

**ROM citation.** FBZ ObjE4 reads `(Level_frame_counter+1).w` at
`loc_3CD4C` and `loc_3CDD0` before its four-frame flame allocations
(`docs/skdisasm/sonic3k.asm:80749-80813`). FBZ Obj7F independently reads the
same native clock at `loc_3C534` before arming a ballistic-projectile burst
(`docs/skdisasm/sonic3k.asm:80201-80215`); using ObjectManager's VBla clock
removes the `$9E` projectile that hurts Tails at complete-run f15235. Focused
regressions deliberately make the object-update and native clock gates
disagree, proving that only the native byte may allocate children.

**Originating commit.** `<pending: FBZ exact-cadence regression>`.

---

## P47 -- GetSineCosine callers may deliberately consume d1 cosine

**Symptom.** A rotating or lateral child follows a plausible orbit, but its
horizontal offset and velocity are near zero at the exact frame where the ROM
places it near the orbit's horizontal extreme.

**Root cause.** `GetSineCosine` returns sine in `d0` and cosine in `d1`.
Treating the helper as a scalar sine lookup ignores which output register the
caller subsequently moves or scales. The resulting motion can look coherent
while being phase-shifted by a quarter turn.

**What to check.** Follow data flow from both output registers after every
trigonometric helper call. Test a discriminating angle where sine and cosine
differ substantially, including the spawned coordinate after its first native
movement update.

**ROM citation.** FBZ ObjE4's `sub_3CEC0` and `loc_3CF4C` consume `d1` after
`GetSineCosine` (`docs/skdisasm/sonic3k.asm:80897-80952`). At complete-run
f4262, angles `$7C/$FC` therefore produce the ROM child X coordinates
`$097C/$09A2`; using sine instead produced a near-centre flame and the f4276
Tails damage divergence.

**Originating commit.** `<pending: FBZ complete-run trace f4276>`.

---

## P48 -- Keep native width_pixels separate from expanded solid-call widths

**Symptom.** Standing collision is correct, but the player faces the wrong
direction or enters a balancing animation at the wrong point on an object.

**Root cause.** An object may widen the `d1` argument passed to
`SolidObjectFull` without changing its stored `width_pixels`. Shared player
logic such as `Sonic_Balance` reads the stored object field, so reusing the
expanded collision span changes later behavior.

**What to check.** Track the source of every width independently: mapping
dimensions, `width_pixels`, render bounds, and each solid-routine argument.
Expose separate engine values when the disassembly does. Add a regression at
a coordinate that changes the sign of the balance calculation between the two
widths.

**ROM citation.** FBZ Obj78 loads `width_pixels` from `byte_3B6D8`, while
`loc_3B718` adds `$B` only to the `SolidObjectFull` width
(`docs/skdisasm/sonic3k.asm:79281-79313`). At complete-run f4545, subtype 2
must use native width `$18`; the expanded width incorrectly flipped Sonic's
facing bit.

**Originating commit.** `<pending: FBZ complete-run trace f4545>`.

---

## P49 -- render_flags bit 7 gates use the render box, not the object centre

**Symptom.** An on-screen-gated hazard or sound has the correct cadence but is
consistently phase-shifted as the camera approaches it from an edge.

**Root cause.** The disassembly tests `render_flags` bit 7, which
`Render_Sprites` derives from the object's `width_pixels` and
`height_pixels` extents. A centre-point viewport test becomes true later on
entry and false earlier on exit.

**What to check.** When a routine tests the sign of `render_flags`, use the
engine's ROM-style render-box predicate with the object's native extents and
the correct previous-render-pass timing. Add a boundary test with the centre
outside the viewport but the sprite box overlapping it.

**ROM citation.** FBZ ObjE4 tests `render_flags(a0)` before allocating flames
at `loc_3CD6E` and `loc_3CDEC`, after setting `width_pixels=$10`
(`docs/skdisasm/sonic3k.asm:80695-80813`). A centre-point check delayed the
complete-run flame phase by 16 pixels/frames and caused the f5882 sidekick
hurt divergence.

**Originating commit.** `<pending: FBZ complete-run trace f5882>`.

---

## P50 -- only the ridden solid may consume an airborne ride latch

**Symptom.** A jumping player is pulled down by one pixel or freshly lands on
a moving platform after an unrelated, earlier SST solid slot runs.

**Root cause.** `SolidObjectFull` processes objects in slot order, but the
standing ownership belongs to one specific object. Letting any solid clear the
player's airborne ride record consumes the ridden object's native standing
latch before its own routine executes.

**What to check.** Couple airborne unseat logic to identity equality between
the executing solid and the recorded riding object. Regress with two solids in
slot order: an unrelated earlier solid followed by the actual ridden platform.

**ROM citation.** S3K `SolidObjectFull_1P` clears `Status_OnObj` and the
object's standing bit only while executing that object's own state
(`docs/skdisasm/sonic3k.asm:41057-41075`). The complete-run FBZ snake-platform
case at f5857 exposed the folded-engine ordering bug.

**Originating commit.** `<pending: FBZ complete-run trace f5857>`.

---

## P51 -- S3K SolidObjectFull accepts its exact right X boundary

**Symptom.** A player is separated to the correct solid edge and has zero
velocity, but loses the pushing bit on the next frame while remaining at that
same coordinate.

**Root cause.** S3K `SolidObjectFull` rejects horizontal range with unsigned
`BHI`, so `relX == d1*2` is still inside. A shared profile with an exclusive
right edge resolves the inbound frame but reports no contact once equality is
reached.

**What to check.** For every direct S3K `SolidObjectFull` caller, preserve its
inclusive right edge independently of the object's stored render width. Regress
the provider profile and a stationary grounded contact at exact equality.

**ROM citation.** FBZ Egg Prison `sub_89D9C` passes `d1=$2B` directly to
`SolidObjectFull` (`docs/skdisasm/sonic3k.asm:187278-187284`). At complete-run
f5916, Sonic reaches `x_pos = prison_x + $2B`; ROM retains both P1 pushing
bits while an exclusive engine profile cleared them.

**Originating commit.** `<pending: FBZ complete-run trace f5917>`.

---

### A continued ride uses a different boundary

The Carnival Night miniboss top accepts a new side contact at the
inclusive edge. A player already riding the top loses the ride at
`x_pos = top_x + d1`. `SolidObjectFull_1P` branches on unsigned **below**
for a continuing ride. `loc_1DC98` clears the player's ride **and**
the slot's per-player bit (sonic3k.asm:41061-41080). Clearing only the
player makes the next pass skip the side contact. Check the first two
updates off the top for each rider in `TestS3kCnz1MinibossCompletionEdge`.
Keep this decision on the solid that owns the bit.

---

## P52 -- Do not carry S2's approximate render height into S3K

**S3K-specific:**

**Symptom.** A moving object that should fall just below the screen remains
collision-active, bounces on terrain outside the visible area, and later
returns to affect gameplay.

**Root cause.** S2 `BuildSprites` uses a 32-pixel approximate vertical band
when `render_flags` bit 4 is clear. S3K `Render_Sprites` instead always reads
the object's `height_pixels`. Reusing S2's margin in S3K keeps
`render_flags` bit 7 set below the native bottom edge.

**What to check.** Identify which game's sprite renderer latches the on-screen
bit and which object field or fallback it reads. Put the difference in a typed
per-game rule. Regress the exact bottom-edge coordinate and consume the
latched bit on the following object update.

**ROM citation.** S3K Obj_Bouncing_Ring initializes radii and
`width_pixels=8` but leaves cleared `height_pixels=0`, and its floor probe is
gated by `render_flags` (`docs/skdisasm/sonic3k.asm:35619-35631,
35624-35650`). S3K `Render_Sprites` reads `height_pixels` directly
(`sonic3k.asm:36377-36410`), unlike S2's 32-pixel approximate path
(`docs/s2disasm/s2.asm:30560-30611`). At FBZ complete-run f7333, the extra
margin let one spilled ring bounce back and be collected.

**Originating commit.** `<pending: FBZ complete-run trace f7333>`.

---

## P53 -- Allocate ScreenInit-owned objects before initial placement

**S3K-specific:**

**Symptom.** Fresh zone load assigns every placed object one SST slot earlier
than the ROM, so later slot-sensitive interactions and persistent object
identities diverge even though every placed object exists.

**Root cause.** Some S3K zone `ScreenInit` routines allocate a persistent
event-owned object before `Load_Sprites` performs its initial placement pass.
Creating the controller after placement changes native allocation order.
Trace replay or manager reset can expose a second bug by deleting that owner
without letting the event runtime reconcile it.

**What to check.** Audit the zone's `ScreenInit` and event-entry routines for
`Create_New_Sprite` calls. When present, defer initial object placement until
the event runtime has created or adopted the owner. Make reset reconciliation
an event-provider lifecycle hook driven by zone state, not by trace route or
frame. Regress fresh load, act transition, and placement-manager reset: the
owner must retain one identity and the native slot without duplication.

**ROM citation.** FBZ `ScreenInit_FBZ` creates `Obj_FBZOutdoorBGMotion`
before its initial sprite placement. Native FBZ1 therefore has the motion
controller in SST slot 4; allocating it after placement shifted the engine to
slots 6/7 and moved the complete-run lost-ring allocation at f7340.

**Originating commit.** `<pending: FBZ complete-run trace f7340>`.

---

## P54 -- render_flags consumers observe the previous render pass

**Symptom.** An on-screen-gated countdown starts one frame or several pixels
too early even after its width and height extents match the ROM.

**Root cause.** Object update reads the `render_flags` value latched by the
previous `Render_Sprites` pass. Replacing it with a fresh, expanded
`isOnScreen` query changes both the native bounds and the phase at which the
countdown becomes active.

**What to check.** Trace where the disassembly last wrote `render_flags` and
which render pass produced bit 7. Reproduce the exact render box, including
right/bottom exclusivity and native `width_pixels`/`height_pixels`, and preserve
previous-pass timing. Add boundary tests immediately outside each edge.

**ROM citation.** FBZ wall-missile launcher `loc_3C828` gates its countdown on
the prior `render_flags` value produced with width `$10` and height `4`. The
engine's `$20`-margin query began the countdown 17 frames early, causing the
sidekick to be hit at complete-run f7409.

**Originating commit.** `<pending: FBZ complete-run trace f7409>`.

---

## P55 -- Direction and render flip bits are separate native state

**Symptom.** A captured player is placed on the opposite side of a rotating
object for one frame even though the engine has already set the intended
logical direction.

**Root cause.** ROM code may clear `render_flags` flip bits directly before a
position helper runs. In the engine, changing the direction field does not
necessarily clear cached horizontal/vertical render flips, and that stale
render state can negate a freshly computed offset.

**What to check.** Follow every native write to `render_flags` bits 0-1
independently of status-facing and logical direction. If the routine masks or
clears those bits, mirror the cached render-flip write before the same-frame
position calculation. Regress capture while entering with the opposite facing
and render flip.

**ROM citation.** FBZ spinning pole `loc_3C0DC` clears `render_flags` bits 0-1
before placing the player at angle `$E0`. Retaining the engine's cached
horizontal flip changed the native `pole_x + $A` placement to `pole_x - $A`
at complete-run f7849.

**Originating commit.** `<pending: FBZ complete-run trace f7849>`.

---

## P56 -- Preserve routine-pointer wait states that stop shared movement

**Symptom.** A moving object reaches the correct surface once, then shifts by
one pixel on a later frame even though its gravity, radii, and floor-distance
math all match the disassembly.

**Root cause.** The native collision branch changes the object's routine
pointer to a dedicated wait state. That state no longer falls through the
shared movement, gravity, or terrain-probe code. A folded engine boolean such
as `rising=false` can look equivalent while continuing to execute the falling
branch every frame, so a second probe with post-landing radii moves the object
to a coordinate the ROM never visits.

**What to check.** Treat every native routine/address write as a control-flow
transition, not merely a descriptive mode. List which helpers each destination
routine calls and model a distinct engine state whenever a destination omits
movement or collision work. Regress the first landing and then verify that the
next wait update performs no terrain interaction until its actual activation
condition changes.

**ROM citation.** FBZ magnetic platform `loc_3B3C0` changes its routine to
`loc_3B3EC` after the first negative `ObjCheckFloorDist`. `loc_3B3EC` only
waits for magnetic activation; it does not call `MoveSprite2`, gravity, or a
second floor probe. Re-running the falling branch with radius `$10` moved the
engine platform from native Y `$0370` to `$036F`, causing the complete-run
player landing divergence at f8909.

**Originating commit.** `<pending: FBZ complete-run trace f8909>`.

---

## P57 -- Engine ordering bridges must prove local contact, not pointer liveness

**Symptom.** A CPU sidekick misses a native one-pixel follow correction even
though its speed, facing, delayed leader sample, and object-control byte all
match the disassembly.

**Root cause.** An engine-only ordering bridge uses a live `interact` object as
evidence that the sidekick is still locally supported. Native interact pointers
can remain latched after the object is hundreds of pixels away. Pointer
liveness alone therefore suppresses behavior that the ROM routine does not
gate on that pointer.

**What to check.** Separate native pointer semantics from engine-only collision
bridges. If a bridge exists solely to preserve a same-frame or prior-pass local
contact, require the native contact state or a bounded spatial overlap in
addition to object liveness. Regress both a genuinely local support and a live
but vertically remote stale pointer; do not special-case a zone, route, object
ID, or trace frame.

**ROM citation.** S3K `loc_13E0A`/`loc_13E34` gates the grounded +/-1 `x_pos`
nudge on ground speed, facing, and `object_control` bit 0, not `interact(a0)`
(`docs/skdisasm/sonic3k.asm:26747-26781`). At FBZ complete-run f9389, Tails'
live button pointer was `$574` pixels vertically remote; treating it as local
support suppressed the native +1 correction. The same bridge remains valid for
the proven AIZ local-contact case inside its existing `$80`-pixel band.

**Originating commit.** `<pending: FBZ complete-run trace f9389>`.

---

## P58 -- Preserve SolidObjectFull_Offset's symmetric live-radius lower bound

**S3K-specific:**

**Symptom.** A rolling player receives a side push from a full-solid object one
frame before the ROM, then returns to the native coordinate on the following
frame. Object position, horizontal width, and upper overlap boundary are exact.

**Root cause.** The shared resolver applies normal `SolidObject_cont` vertical
geometry to a `SolidObjectFull_Offset_1P` caller. The offset routine adds the
player's live `y_radius` to d2 and doubles that sum for the lower reject bound;
it does not add `default_y_radius` for the lower half. Using the normal lower
half makes a rolling player's collision box one pixel too tall at the boundary.

**What to check.** Identify the exact solid routine, including `_Offset` and
one-player variants, before selecting a shared geometry profile. Preserve d2
and d3 roles independently, and expose a provider capability when the shared
resolver otherwise uses `default_y_radius`. Regress exact equality at the lower
reject boundary and the next entering frame.

**ROM citation.** FBZ Obj71 calls `SolidObjectFull_Offset_1P`; after adding live
`y_radius(a1)` to d2, the routine copies and doubles d2 to form the symmetric
vertical span (`docs/skdisasm/sonic3k.asm:41334-41357`). At complete-run f9624,
normal-solid geometry side-pushed rolling Tails from `$1486` to `$148B` one
frame early; the ROM performs that push at f9625.

**Originating commit.** `<pending: FBZ complete-run trace f9624>`.

---

## P59 -- Resume routines preserve state unless the destination reloads it

**Symptom.** A badnik completes an attack or interrupt at the correct frame,
then walks farther than the ROM before its next turn even though its velocity,
turn delay, and recurring timer constant are individually correct.

**Root cause.** The engine treats a return to a named state as a fresh state
entry and reloads a countdown. The native continuation routine only changes
the routine byte and callback pointer, preserving the partially consumed
countdown from before the interrupt. A reload exists, but only in a different
turn-completion callback.

**What to check.** For every attack, magnetism, hurt, and wait-state return,
list the exact fields written by the destination label. Do not infer
initialization from the semantic state name. Preserve timers and accumulators
that the label does not write, and test both the resume frame and the later
callback that legitimately reloads them.

**ROM citation.** FBZ Blaster `loc_8956A` writes routine 2 and restores the
turn callback, but does not copy recurring `$3A` into patrol countdown `$2E`;
that reload occurs only in `loc_8955A` (`docs/skdisasm/sonic3k.asm:186583-186594`).
At complete-run f9965, resetting `$2E` from 64 to 128 after the attack let the
engine Blaster walk to `$1406` instead of turning near the ROM's `$13E0`, where
it incorrectly hurt Tails.

**Originating commit.** `<pending: FBZ complete-run trace f9965>`.

---

## P60 -- Apply Player_TouchFloor radius deltas from the pre-resize native centre

**Symptom.** A rolling player lands on an object at the correct frame and keeps
the correct subpixel fraction, but the engine's centre Y is exactly twice the
rolling-to-standing radius difference away from the ROM (10 pixels for Sonic).

**Root cause.** `Player_TouchFloor` saves the live `y_radius`, installs the
default radii, then adds `live_y_radius - default_y_radius` once to native
`y_pos`. Engine `setRolling(false)` also changes top-left-backed sprite
dimensions, moving `getCentreY()` in the opposite direction before an object
applies the ROM delta. Computing from that already-shifted centre therefore
inverts and doubles the error.

**What to check.** When a custom object calls `RideObject_SetRide` or otherwise
reproduces `Player_TouchFloor`, capture native centre Y and live Y radius before
clearing rolling state. After installing standing dimensions, write
`capturedCentreY + liveYRadius - standYRadius` through
`NativePositionOps.writeYPosPreserveSubpixel(...)`. Do not derive the write
from the centre returned after `setRolling(false)`.

**ROM citation.** `Player_TouchFloor` saves `y_radius`, installs
`default_y_radius`, subtracts the default from the saved value, and adds the
result to `y_pos` (`docs/skdisasm/sonic3k.asm:24375-24403`). FBZ wire cage
`sub_39F7E` seats the player and calls `RideObject_SetRide`, which invokes that
floor reset only when clearing `Status_InAir`
(`docs/skdisasm/sonic3k.asm:77659-77700`, `42027-42049`). At complete-run
f10499, native rolling Sonic moves from the cage's pre-reset `$AED` to `$AE8`;
the engine moved to `$AF2` before this correction.

**Originating commit.** `<pending: FBZ complete-run trace f10499>`.

---

## P61 -- Preserve native sign-bit sentinels that preempt shared thresholds

**S3K-specific:**

**Symptom.** Shared movement reaches the same numerical threshold as the ROM
and changes animation, facing, sound, or child-object state, but a player owned
by a transport object should have kept the prior state. The first mismatch is
often a one-bit status difference followed by position drift from a later
direction-dependent branch.

**Root cause.** The threshold port is numerically correct but omits a native
signed-byte guard immediately before the threshold's effects. Objects publish
negative sentinel values such as `$80`; the native `BMI` treats that state as
authoritative and returns before otherwise-valid shared logic runs.

**What to check.** Audit every `tst.b field / bmi` or `bpl` adjacent to a shared
threshold. Preserve the field's sign bit as a semantic runtime state and place
the guard at the same effect boundary: after calculations the ROM still
performs, but before animation, facing, SFX, dust/child allocation, or state
transition writes. Prefer the native state field over zone, object-id, route,
or frame conditions.

**ROM citation.** S3K `sub_14C20`/`sub_14CAC` perform the retail high-byte skid
threshold comparison, then test `flip_type(a0)` and return on `BMI` before
writing Stop animation, facing, SFX, or dust
(`docs/skdisasm/sonic3k.asm:28081-28207`). FBZ moving wire cage writes
`flip_type=$80`; at complete-run f11804, omitting the sentinel guard flipped
Tails left despite native status remaining `$08`, causing the next frame's
direction-dependent follow nudge.

**Originating commit.** `<pending: FBZ complete-run trace f11804>`.

---

## P62 -- Do not translate signed 68K arithmetic shifts as Java division

**Symptom.** An object moving at half speed matches the ROM on positive and
even negative displacements, but is one pixel behind on every odd negative
displacement. The position error can change a boundary collision or leave a
native per-player solid latch active for one extra frame.

**Root cause.** 68K `asr.w #1` sign-extends and rounds an odd negative word
toward negative infinity. Java integer `/ 2` truncates toward zero. They agree
for positive and even values but differ for values such as `-$03`: native ASR
produces `-$02`, while Java division produces `-$01`.

**What to check.** When porting a signed `asr.w` object displacement, use a
signed arithmetic shift (`value >> 1`) after preserving the native word-width
semantics. Do not replace it with `/ 2`. Keep logical shifts (`lsr`) distinct,
and add odd-negative, even-negative, and positive boundary cases to the focused
test whenever the shifted coordinate participates in collision.

**ROM citation.** FBZ screw door `loc_3BCB4` negates negative-direction
displacement before `asr.w #1` in both the bit-5 half-speed horizontal branch
and the vertical branch (`docs/skdisasm/sonic3k.asm:79729-79751`). At complete-
run f12435 the native subtype `$12` door moved from Y `$846` to `$845`, clearing
its Player 2 pushing bit and Tails' `Status_Push`; Java `/ 2` left the door at
`$846` for one extra frame.

**Originating commit.** `<pending: FBZ complete-run trace f12435>`.

---

## P63 -- Keep delayed native status snapshots separate from live contact state

**S3K-specific:**

**Symptom.** A push-driven object moves one frame early even though its live
solid contact and the player's Push bit both appear correct. The premature
whole-pixel move can also erase a non-zero subpixel fraction and create a
camera mismatch on the same frame.

**Root cause.** The object routine combines two different temporal samples:
object standing/pushing bits left by the prior SolidObject pass, and player
status bytes explicitly saved before that pass. Reading the player's current
Push flag collapses those samples and admits movement one frame early. A
separate error is translating a native `addq.w` position write with a setter
that resets the fractional word.

**What to check.** Model every saved status byte (`$3E/$3F`-style scratch) as
its own rewindable per-participant latch. Consume native P1/P2 in ROM order,
then process additional engine sidekicks as a labelled extension. Snapshot
current player status at the same pre-SolidObject point, and use
`NativePositionOps` for word-only `x_pos`/`y_pos` writes so subpixels survive.

**ROM citation.** S3K subtype-$03 `Obj_Spikes` reads the prior object's
pushing bits and saved Player 1/2 status bytes in `loc_24356`/`sub_2438A`, then
refreshes `$3E/$3F` before the current `SolidObjectFull` calls
(`docs/skdisasm/sonic3k.asm:49279-49383`). Its successful push uses
`addq.w #1,x_pos` for both spike and player. At FBZ complete-run f13766, using
live Push moved the spike/player one frame early and reset Sonic's `$A300`
fraction; native first moves them on f13767 with the fraction preserved.

**Originating commit.** `<pending: FBZ complete-run trace f13766>`.

---

## P64 -- Manual solid checkpoints return same-entry contact state; they do not emit compatibility callbacks

**Symptom.** A player visibly lands on an object during its solid pass, but the
object-local reaction in the next instruction does not run until a later frame
or never runs. The resolved player may be grounded with zero vertical speed
while the native routine would already have launched or released them.

**Root cause.** `MANUAL_CHECKPOINT` deliberately exposes the current
`SolidCheckpointBatch` to the executing object without invoking
`SolidObjectListener` compatibility callbacks. Ignoring the returned batch and
waiting for `onSolidContact(...)` therefore loses the standing/pushing bits that
the ROM reads immediately after its `SolidObjectFull` call.

**What to check.** When a native SST routine calls a solid helper and then tests
its standing/pushing bits in the same entry, consume `standingNow()` or
`pushingNow()` from the returned manual checkpoint at that exact program point.
Treat that fresh batch as authoritative: never fall back to an older listener
latch when a participant result is absent. The checkpoint and player-query
identity sets must match exactly (or fail closed before reactions), so neither a
query-only nor batch-only participant is silently ignored. Keep native P1/P2
reaction order before labelled multi-sidekick extensions. If
the reaction launches or transfers a rider, release the exact ride owner through
`ObjectManager.releaseRidingObject(...)` so the folded engine ride record and
the object's native standing bit clear together. Test through the real
post-movement `ObjectManager` pipeline; direct listener calls are supplemental
only.

**ROM citation.** FBZ spring plunger `loc_89C86` calls `sub_86A3E`
(`SolidObjectFull` with d1=$1B, d2=$04, d3=$06), then immediately tests Player 1
and Player 2 standing bits and calls `sub_8635E` to launch each at y-speed
`-$0A00` (`docs/skdisasm/sonic3k.asm:187187-187212`). At complete-run f14411,
the engine landed both players but ignored the checkpoint batch, leaving
P1 y-speed zero instead of launching in the same SST entry.

**Originating commit.** `<pending: FBZ complete-run trace f14411>`.

---

## P65 -- Preserve observable 68K register clobbers between sequential tests

**Symptom.** Native P1 reacts correctly, but P2 does not react even though the
disassembly's following `btst` appears to test an object status bit that is not
set for P2. Replacing the routine with independent per-player booleans looks
cleaner but disagrees with retail behavior.

**Root cause.** A subroutine between the two tests can overwrite the data
register that originally held object status. The later test observes the
clobbered register value, not a fresh status read. If a bit in an SFX id,
constant, return code, or helper scratch value aliases the later mask, the
second branch becomes coupled to the first branch's execution.

**What to check.** Track live 68K registers across every `jsr`/tail `jmp` and
subsequent conditional test. Do not assume the compiler-like intent was to keep
an earlier field value unless the assembly saves or reloads it. Model an
observable clobber in the smallest object-local owner, cite the exact constant
bit, and add a complete truth table. Keep extension-only players outside native
register accidents unless the ROM has a corresponding slot.

**ROM citation.** FBZ `Obj_FBZSpringPlunger` loads `status(a0)` into d0, tests
P1, and calls `sub_8635E`. That helper replaces d0 with `sfx_Spring=$B1` before
tail-jumping `Play_SFX`; on return, `loc_89CC4` tests P2 standing bit 4 in the
clobbered `$B1`, whose bit 4 is set. Consequently P1 standing launches both
players even when plunger status is only `$08` and P2's interact pointer names
another object (`docs/skdisasm/sonic3k.asm:187191-187209`, `181311-181320`;
`docs/skdisasm/sonic3k.constants.asm:1647`). FBZ complete-run f14411 exposes
this retail quirk.

The clobber can also change which persistent object-status bit a helper reads,
sets, or clears. Do not reduce that case to "skip P2 on dirty frames": retain
independent latches for the intended and aliased bits, select exactly one from
the observed register value for each native P2 invocation, and let capture and
release mutate only the selected latch. Aggregate lifetime/ownership may need
to count either latch. Rewind-capture every persistent aliased bit, but keep
same-call register dirtiness invocation-local. Additional engine sidekicks use
deterministic extended-P2 state and must not inherit a retail two-slot register
accident.

FBZ `Obj_FBZWireCageStationary` calls P1 with d6=standing bit 3, then—when
`FixBugs` is disabled—only increments d6 before P2. A changed non-empty P1
player DPLC leaves d6 at the player-art base (low bits zero), so P2 receives
bit 1 rather than standing bit 4. `sub_3A270` uses that same bit for its entry
`btst`, `RideObject_SetRide` uses it for `bset status(a0)`, and both release
paths use it for `bclr`. BizHawk at complete-run f16894 records
`$00100000->$00100001`; unchanged P1 mapping returns before the clobber and
restores d6 `$03->$04` on the next call
(`docs/skdisasm/sonic3k.asm:77916-77931,77937-78178,42067-42088`).

**Originating commit.** `<pending: FBZ complete-run trace f14411 P2>`.

---

## P66 -- Preserve branches that skip shared collision and impact tails

**Symptom.** A launched projectile is missing long before the player reaches
its later collision point, even though launch cadence, velocity, gravity, hurt
flags, and descending impact math all look correct in isolation.

**Root cause.** The native rising branch jumps past the shared target/floor
impact tail. A flattened port updates rising velocity and then falls through
that tail on every frame, so the projectile collides with the launch surface it
is specifically meant to pass through and deletes itself immediately.

**What to check.** Draw the control-flow edges around every movement sign test,
not just the arithmetic in each block. Record which branches reach target,
terrain, collision-list, draw, and delete tails. Test a deliberately penetrated
surface throughout the full sign transition: the last negative-velocity call
must still skip the impact helper even when its gravity add reaches zero; the
next call, which enters with zero/nonnegative velocity, may run the helper.
Apply the same branch oracle to special target-height and ordinary terrain
paths rather than testing only one subtype. If impact installs a new callback,
keep the detection frame live through every shared tail it still reaches and
convert on the next object callback. Audit parent counters separately: a target
branch may decrement family state immediately while an ordinary floor branch
only installs the pending callback.

**ROM citation.** FBZ missile child `loc_3C6CC` calls `MoveSprite2`, then its
negative `y_vel` branch adds `$18` and jumps directly to `loc_3C740`. Only the
nonnegative entry at `loc_3C6F4` adds `$10` and reaches the target-height or
`ObjCheckFloorDist` impact paths. Both install `loc_3C768` and continue through
`loc_3C740`; target impact also decrements parent `$40` immediately. On the next
callback, `loc_3C768` adds Y+4 and converts the same slot to `Obj_Explosion`
(`docs/skdisasm/sonic3k.asm:80323-80389`). At complete-run f15235, flattening
those branches removed all three native projectiles before slot 9's `$9E` hurt
overlap with Tails.

**Originating commit.** `<pending: FBZ complete-run trace f15235>`.

---

**Opted-in warning presentation.** A parent timer scheduled after its timer-update
step starts decrementing next pass, while a later-slot raw-animation child already
consumes an update in its birth pass. Test through the real manager's native
scheduling boundary and invoke the render producer after each pass; counting live
children before updates can hide an invisible final pose. Second Strike's AIZ
follow-up exposed a one-presentation gap with the ordinary sixteen-update flare.
Its semantic opt-in cue captures a birth-update allowance and bounded final-pose
hold; ordinary ROM flares retain their constructor and sequence. Verify exact
anchor/remaining hold rewind, both parent/barrel slot orders, exhaustion and
policy-disabled graph/timing equality. Origin: 2026-10-14 Second Strike expansion.

## P67 -- Solid checkpoints before same-entry deletion require manual execution

**Symptom.** A player remains grounded and `Status_OnObj` stays set after the
solid beneath them explodes or moves off screen, even though the native object
slot is recycled on that same callback. Position and velocity may remain frozen
because the engine deletes the object before its ordinary post-update solid
pass can release the rider.

**Root cause.** The native routine relocates or mutates the object, calls
`SolidObjectFull`, and only then executes its delete/cull tail. Engine
`AUTO_AFTER_UPDATE` resolution is structurally later than that tail and is
suppressed once `isDestroyed()` becomes true, so the native release pass never
runs.

**What to check.** Trace every collision helper and delete/cull edge in exact
instruction order. When a solid helper precedes possible same-entry deletion,
use `MANUAL_CHECKPOINT` and resolve the all-participant batch at the native
program point before culling, on both destructive and ordinary callbacks. Do
not also leave the automatic pass enabled. Preserve native P1 then P2 ordering,
then process labelled multi-sidekick extensions, and test through the real
`ObjectManager` path that every standing/on-object/ride latch clears and Air
is set before the object becomes destroyed.

**ROM citation.** FBZ missile-launcher companion `loc_3C636` moves
`x_pos(a0)` and cull anchor `$44(a0)` to `$7F00` when parent `$40` is zero;
regardless of that branch, it calls `SolidObjectFull` and then tail-jumps to
`Sprite_OnScreen_Test2`
(`docs/skdisasm/sonic3k.asm:80272-80310`). At complete-run f16682, both native
players changed from grounded/on-object to Air before slot 16 was recycled; the
engine culled first and left both latched.

**Originating commit.** `<pending: FBZ complete-run trace f16682>`.

---

## P68 -- Native coarse-X culling is part of SST allocation order

**Symptom.** A later dynamic system diverges even though its own movement and
collision math are exact. Lost rings, child objects, explosions, or other
`FindFreeObj` users can occupy consistently earlier slots than ROM, changing a
slot-derived loop counter, velocity ordinal, or update order.

**Root cause.** An earlier object used a convenient two-dimensional visibility
test or a held/ridden exemption where the native tail used
`Delete_Sprite_If_Not_In_Range`. The engine therefore removed an SST occupant
because it was vertically off screen, or retained it because a participant was
attached, while native lifetime depended only on the coarse X anchor. The
apparently unrelated slot drift then propagated into later allocation.

**What to check.** Port the exact delete tail separately from rendering
visibility. For `Delete_Sprite_If_Not_In_Range`, compare the spawn/cull anchor
with the camera using native unsigned `$80` chunks and the `$280` horizontal
window; do not add a Y test or a held-player exemption. Extend only the visible
viewport term for widescreen, retain the coarse margins, and destroy placement
objects through the respawnable offscreen path. Before changing a later
slot-sensitive system, compare the complete native and engine SST occupancy and
identify the first missing or extra occupant.

**ROM citation.** FBZ stationary wire cage `loc_3A164` ends with
`Delete_Sprite_If_Not_In_Range`; it does not call a two-dimensional on-screen
test and does not exempt an active rider. In the complete run near f18257, two
vertically distant cages remained in native slots 5 and 9 but were absent in
the engine. Every later object shifted earlier, so lost-ring slot/d7 cadence
selected a velocity ordinal 18 pixels above the native ring and Tails missed
it even though the lost-ring implementation itself was correct.

**Originating commit.** `<pending: FBZ complete-run trace f18257>`.

---

## P69 -- Routine changes do not implicitly reset raw-animation state

**Symptom.** An object performs the correct attack once, then repeats it too
early or too late. A duplicate child can appear on an otherwise exact
trajectory because the parent returned to its detection routine before ROM.

**Root cause.** The port treated a routine transition as a new animation and
cleared its animation index/timer, even though the native transition wrote only
`routine`, `mapping_frame`, or a separate wait counter. S3K raw-animation state
is stored in independent SST fields; it survives until an explicit script
setup, terminal command, or clear. A carried delay from the prior routine can
therefore be intentional timing state for the next routine.

**What to check.** List every SST field written on each transition and preserve
all others. Model both `anim_frame` and `anim_frame_timer`; preserving only the
timer is insufficient when entry can occur during more than one source frame.
Port terminal commands separately: for `Animate_RawNoSSTMultiDelay`, `$FC`
restarts at the setup pair, while `$F4` clears the timer, invokes the callback,
and then clears the animation index. Test entry from every reachable source
pair, not only the trace-observed delay, and count child allocations through a
complete return-to-detection cycle.

**ROM citation.** FBZ Blaster `loc_89528` starts its attack wait by writing
routine 6, mapping frame 0, and counter `$39=$10`; `loc_8957A` enters routine 8
and creates children without clearing `anim_frame` or `anim_frame_timer`.
Consequently `byte_89768` first consumes the carried `byte_8975E` state. Near
complete-run f18766, clearing a carried `$11` timer ended the engine attack 17
frames early and produced a second primary projectile that native did not
create until f18783.

**Originating commit.** `<pending: FBZ complete-run trace f18766>`.

---


## How to add a new entry
## P33 -- Object-controlled players retain object-owned mapping frames

**Symptom.** A player or CPU sidekick has the right position, velocity, raw
animation byte, and object-control state, but displays an ordinary player
animation frame instead of the literal mapping frame written by an intro,
cutscene, or capture object. A later routine handoff can also replace the
displayed frame one object slot too early.

**Root cause.** S3K tests `object_control` bit 1 before calling
`Animate_Sonic`/`Animate_Tails`. An object that writes a literal
`mapping_frame` together with a bit-1 control byte therefore owns the displayed
frame until that bit is cleared. Separately, an object running after the player
slot can write a new raw `anim` byte on release without retroactively running
the animator or changing the frame already published that tick. Engine forced
animation helpers that clear or recompute mapping state during placement,
release, or CPU routine changes collapse those native ownership boundaries.

**What to check.** For any object-controlled player sequence:

1. Record the exact `object_control`, `anim`, and `mapping_frame` writes; do not
   infer one from another.
2. If bit 1 is set, preserve the literal mapping frame and suppress the normal
   player animator until the ROM clears bit 1.
3. Keep CPU-routine changes separate from animation ownership. A routine write
   that does not write `anim`, `mapping_frame`, or `object_control` must retain
   all three.
4. Respect slot order on release: a post-player object may publish the next raw
   animation byte while the old displayed frame remains visible until the next
   player dispatch.
5. Do not clear an event-authored animation merely because a sidekick is being
   installed as an established follower; verify whether the native init path
   actually writes that byte.
6. Treat an engine forced-animation value as an owner, not as the native byte
   itself. If a level-start/event owner must release on landing, consume that
   explicit owner from the landing path before the same player slot reaches
   Animate and publish the native raw animation write there. Do not clear every
   matching Hurt/Fall or Fly value globally: unrelated CPU recovery can carry
   the same numeric animation through a different native routine.

**ROM citation.** `Sonic_Control` and `Tails_Control` skip their animators for
bit 1 (`docs/skdisasm/sonic3k.asm:22103-22112,26297-26312`). The AIZ plane
intro writes player `mapping_frame=0` with `$53`, later publishes Hurt after
the player slot, and its CPU-sidekick dormant marker writes `$83` without an
animation write; Fly begins only at the catch-up trigger
(`docs/skdisasm/sonic3k.asm:26429-26437,26514-26574,
135492-135495,135609-135619`). HCZ level-start setup writes `$1B` before the
ordinary sidekick init path; the landing routine writes Walk before Animate,
and flight recovery writes Walk during its routine-4-to-6 handoff
(`docs/skdisasm/sonic3k.asm:8143-8180,24365-24369,26671-26688`).

**Fixed countdown ownership.** S3K `AirCountdown_Countdown` tests active `$30`
before routine/shield/underwater guards; `loc_1857C` writes raw `anim=$17` on
each active predeath pass. `AirCountdown_ReduceAir` writes the same byte after
`Player_TouchFloor` at natural underflow (`sonic3k.asm:33530-33544,33579-33614`).
Keep those publications in the fixed countdown owner. A common movement
animation fallback may never execute under scripted object control. Preserve
the mapping already selected by the player pass, then let the next ordinary
player pass consume the ROM Drown script; do not force its mapping or restart
animator history. `TestS3kFixedCountdownDrownAnimationOwnership` uses declared
Blank and real natural air exhaustion to separate raw publication from later
mapping for Tails and P1. Its component old-red/green is not a canonical writer
observation or route certificate. See the existing dated HCZ audit R77–R80.

**Originating commits.** `b18c254e3`; `<pending: S3K intro landing milestone>`.

---

## P34 -- Public animation bytes can select private velocity tiers

**Symptom.** A player's trace-visible raw animation byte and physics are both
correct, but the displayed mapping frame comes from the ordinary Walk or Run
script instead of a short private script. The mismatch begins only above a
specific ground-speed threshold and can alternate among slope-frame banks.

**Root cause.** A negative animation-table entry is executable selection logic,
not merely a reference to the public animation ID. S3K Tails' Walk entry `$FF`
handler leaves the public `anim` byte at Walk but changes the internal script
pointer at `|ground_vel| >= $700` to private `AniTails1F`. That two-frame script
uses `$C3/$C4`, whose slope-bank stride differs from both ordinary Walk and Run.
Treating every velocity tier as a public raw-animation substitution makes the
trace byte wrong; omitting the private tier makes only the mapping frame wrong.

**What to check.** Follow every negative entry in the character's animation
pointer table through its speed comparisons and private pointer selections.
Record the exact threshold, whether the public animation byte is rewritten,
and the slope-frame stride selected for each branch. Load private scripts even
when no public animation constant names them, and test the production
ROM-backed profile as well as the shared animator helper.

**ROM citation.** `Animate_Tails` selects `AniTails1F` at absolute
`ground_vel >= $700` without changing the Walk byte
(`docs/skdisasm/sonic3k.asm:29502-29529`); `AniTails1F` is `$FF,$C3,$C4`
(`docs/skdisasm/General/Sprites/Tails/Anim - Tails.asm:79`).

**Originating commit.** `<pending: S3K Tails high-speed animation tier>`.

---

+## P35 -- Objects that read global oscillators must not advance them

**Symptom.** Every oscillating platform or hazard in the level changes phase
while one particular object is active. The target object can look locally
plausible, but a later unrelated platform is hundreds of oscillator ticks away
from ROM.

**Root cause.** The object port calls the engine's global oscillator update
before reading the table. ROM object routines read `Oscillating_table` only;
`OscillateNumDo` advances the shared table once at the level-loop tail after
all object slots. An object-local update therefore adds a second tick per frame,
and a different counter domain can defeat frame-number deduplication entirely.

**What to check.** When an object reads `Oscillating_table+N`, port only the
read and local position calculation. Keep the single global update under the
level loop's owner. Add a test that snapshots the complete oscillator table,
executes the object once, and proves the table is unchanged.

**ROM citation.** S3K calls `OscillateNumDo` once after
`Process_Sprites` at the `LevelLoop` tail, while
`Obj_MGZMovingSpikePlatform` only reads `Oscillating_table+$12`
(`docs/skdisasm/sonic3k.asm:7941,71069-71112`).

**Originating commit.** `<pending: MGZ moving-spike oscillator ownership milestone>`.

---

+## P36 -- S3K rideable objects must expose their operation-pointer high word

**S3K-specific.**

**Symptom.** CPU Tails lands on the correct live solid with matching position,
standing bit, and SST slot, but `Tails_CPU_interact` retains the preceding
object's value. The next off-screen `sub_13EFC` comparison can then despawn
Tails incorrectly, and trace replay first reports an interact-word mismatch.

**Root cause.** S3K stores the high word of the stood-on object's operation
pointer, not its object ID, in `Tails_CPU_interact`. An engine solid that does
not implement `RomObjectCodePointerProvider` cannot refresh that latch even
when the ride instance is otherwise correct.

**What to check.** Every S3K object that can set Player 2's standing bit must
expose the high word of its live locked-on-ROM operation pointer through
`RomObjectCodePointerProvider`. Use the pointer for the exact routine installed
in word 0 of that SST state; do not substitute the object ID or zone name. Add a
focused assertion for the returned word.

**ROM citation.** `TailsCPU_UpdateObjInteract` copies `(a3)` into
`Tails_CPU_interact`, and `sub_13EFC` compares that word against the current
stood-on slot (`docs/skdisasm/sonic3k.asm:26856-26883`).
`Obj_MGZ2LevelCollapseSolid` runs at `$0005180A`
(`docs/skdisasm/sonic3k.asm:107001-107016`), so its high word is `$0005`.

**Originating commit.** `<pending: MGZ collapse-carrier interact milestone>`.

---


## P37 -- A zero velocity is not symmetric across SolidObject side branches

**Symptom.** An airborne player is separated from the left edge of a full
solid at the correct pixel, but retains a stale nonzero `ground_vel` even
though native `x_vel` is zero. Physics and fall-animation cadence then diverge
together despite matching position and vertical velocity.

**Root cause.** S3K `SolidObject_cont` uses sign branches, not an abstract
strict "moving into" test. On the object's left edge (`d0 > 0`), only
`x_vel < 0` skips `loc_1E056`; therefore `x_vel == 0` clears both
`ground_vel` and `x_vel`. On the right edge (`d0 < 0`), `x_vel == 0`
does skip the clear. Treating zero identically on both sides preserves stale
ground speed on left-side contacts.

**What to check.** For every full-solid port that reaches the standard S3K
left/right branch:

1. Preserve the exact signed branch boundaries from the helper, including
   whether zero falls through or branches away.
2. If the shared engine predicate keeps legacy strict-sign behavior, opt the
   concrete provider into `zeroXSpeedStopsOnLeftSideContact()` with a citation.
3. Test `x_vel == 0` with nonzero `ground_vel`; asserting position alone will
   miss the bug.
4. Do not make the right-side zero case symmetric unless that object's ROM
   routine uses a different helper.

**ROM citation.** S3K `SolidObject_cont` left/right classification and stop
path at `docs/skdisasm/sonic3k.asm:41508-41523`. The MGZ invisible block calls
`SolidObjectFull2` at `docs/skdisasm/sonic3k.asm:42696-42731`.

**Originating commit.** `<pending: MGZ invisible-block zero-speed side-stop
milestone>`.

---

## P38 -- Player `routine=2` writes must clear the engine hurt state

**Symptom.** An object launch matches native position and velocity on its trigger
frame, but the next player tick uses hurt gravity/routine 4 instead of normal
air control. Trace replay reports a routine mismatch first, followed by velocity
and position drift.

**Root cause.** S3K objects can write `move.b #2,routine(a1)` unconditionally
after taking over a player that arrived in routine 4. The engine represents that
outer routine with `AbstractPlayableSprite.hurt`; copying only the launch
velocity leaves the wrong player dispatcher active.

**What to check.** Whenever an object routine writes player `routine=2`, call
`player.setHurt(false)` at the same state boundary. Do not apply this broadly to
interactions such as horizontal springs whose ROM tail does not write the
routine, and do not clear the separate invulnerability timer.

**ROM citation.** S3K up, down, diagonal-up, and diagonal-down spring tails at
`docs/skdisasm/sonic3k.asm:47760-47769,48179-48183,48253-48257,48344-48348`.
Cross-game origin: `s2-implement-object/rom-pitfalls.md` P36.

**Originating commit.** `<pending: CNZ spring routine-handoff milestone>`.

---

## P39 -- Preserve `blo`/`bhs` half-open trigger endpoints

**Symptom.** A player exactly N pixels from an object triggers one frame early,
even though all nearby positions and approach velocity match.

**Root cause.** ROM coordinate windows commonly compare the lower endpoint with
`blo` and the upper endpoint with `bhs`, producing `[lower, upper)`. Translating
that to a symmetric absolute-distance `<= N` check admits the exclusive upper
edge.

**What to check.** Port each signed/unsigned comparison in order. Test both
`upper-1` and `upper`; do not infer symmetry merely because the constants are
written as `origin-N` and `origin+N`.

**ROM citation.** S3K horizontal spring `sub_2326C` rejects its computed upper
X bound with `bhs` (`docs/skdisasm/sonic3k.asm:47997-48064`).

**Originating commit.** `<pending: CNZ horizontal-spring boundary milestone>`.

---

## P40 -- Moving touch objects publish live SST coordinates

**Symptom.** A moving or oscillating S3K touch object overlaps the player at an
exact boundary in the ROM, but the engine callback fires one frame late even
though the shared overlap comparison itself is correct.

**Root cause.** S3K `Collision_response_list` stores SST pointers rather than
copied coordinates. When an object moves before calling a draw-and-touch helper,
the next player-slot `Touch_Loop` reads the object's live post-move `x_pos/y_pos`.
Using the engine's older pre-update coordinate adds an unintended second frame
of position latency.

**What to check.** Confirm the object's routine order around movement and its
collision-list publishing helper. If movement precedes publication, opt the
object into `usesCurrentTouchResponseState()` and test an edge that differs by
one movement unit. Do not change the global overlap geometry or bypass the
previous-list membership rule.

**ROM citation.** CNZ `Obj_CNZBalloon` updates its sine-bobbed `y_pos` before
`Sprite_CheckDeleteTouch3` at
`docs/skdisasm/sonic3k.asm:66816-66835`; `Touch_Loop` dereferences the queued
SST pointer at `docs/skdisasm/sonic3k.asm:20692-20746`.

**Originating commit.** `<pending: CNZ balloon live-touch milestone>`.

---

## P41 -- Persistent interact words require providers on every ridden solid

**Symptom.** CPU Tails remains attached to, or merely walks away from, an
off-screen solid where the ROM performs its `$7F00` marker warp. The current
solid's native pointer word may appear correct in isolation, but the cached
comparison word is zero or was refreshed too late.

**Root cause.** S3K stores word 0 of the ridden object's SST code pointer in
`Tails_CPU_interact` and retains it after contact ends. A later off-screen ride
compares the new SST word against that persistent value. Modeling only the
solid visible at the failing frame misses the earlier support that established
the latch; an SST slot may also have been recycled, so current slot contents
are not evidence of the cached object's type.

**Correct pattern.** Implement `RomObjectCodePointerProvider` on every solid
that genuinely participates in this CPU-Tails ride path, using the high word
of the installed ROM routine pointer. Reconstruct the latch history from
frames where `Status_OnObj` is set and the interact slot is live, not from the
slot's contents at the eventual mismatch. Test both the earlier provider and
the mismatch target.

**ROM citation.** `sub_13EFC` retains and compares `Tails_CPU_interact` at
`docs/skdisasm/sonic3k.asm:26856-26883`; CNZ door routines occupy
`$00030xxx-$00031xxx` at lines 66036-66167, while spring variants occupy
`$00022xxx-$00023xxx` at lines 47500-47540.

**Originating commit.** `<pending: CNZ persistent interact-word milestone>`.

**Non-solid ride owners also participate.** DEZ's invisible gravity tube uses
`RideObject_SetRide` without `SolidObjectProvider`; it still needs the same live
code-word provider. `Obj_DEZGravityTube (sonic3k.asm:95215-95238)` installs
`loc_48EEC` or `loc_4906A`, both word4. Fresh original-input callbacks at row14502
execute `sub_13EFC`'s previous-launcher-word3/current-tube-word4 mismatch while
the tube is live and offscreen, timer120. Missing provider data is unknown in the
shared compare, so it cannot trigger that native branch. Keep the correction on
the object, not in shared CPU or visibility logic; see the 2026-10-30 DEZ live
interact-word entry in `docs/status/trace-frontier-log.md`.

---

## P42 -- Direct mapping flips are not gameplay facing writes

**Symptom.** A player-controlled object displays the correct direct mapping
frame but changes the player's status byte, movement direction, wall-push
semantics, or later animation branch when the mapping visually flips.

**Root cause.** ROM object routines can write flip bits directly to the
player's `render_flags` while leaving `Status_Facing` unchanged. Treating every
visual horizontal flip as `setDirection(...)` aliases two independent native
state fields.

**Correct pattern.** When an object owns direct player mappings, translate
native `render_flags` writes with `setRenderFlips(...)`. Call
`setDirection(...)` only when the disassembly explicitly modifies the player
status facing bit. Test a flipped direct frame with the opposite gameplay
direction retained.

**ROM citation.** CNZ cylinder `loc_32610` writes `PlayerTwistFrames` to
`mapping_frame`, masks `render_flags`, and ORs `PlayerTwistFlip` without
touching `status` at `docs/skdisasm/sonic3k.asm:68118-68140`.

**Originating commit.** `<pending: CNZ cylinder render-flip milestone>`.

---

## P43 -- Respawnable self-deletes must remain in the S3K Camera-Y scan

**Symptom.** An object correctly deletes after moving off-screen but never
reappears when vertical camera motion exposes its layout row. Later shared-RNG
objects may initialize with shifted phases even when player physics still
matches for hundreds of frames.

**Root cause.** S3K has independent X-cursor and Camera-Y placement passes.
`Sprite_CheckDelete*` clears the live entry's respawn bit; if the layout entry
is still between the X cursors, a later `loc_1B982` Y-strip scan can recreate
it. Removing the engine spawn from both the live set and deferred Y-pass set
loses that native rescan opportunity.

**Correct pattern.** For a respawnable off-screen self-delete under S3K's
two-axis placement, remove the dead SST but retain the layout entry in the
deferred Camera-Y set. Let ordinary X-cursor trimming clear it when the entry
actually leaves the horizontal range. Test delete, a Y-coarse transition away,
and a later strip transition that recreates a distinct instance.

**ROM citation.** `Sprite_CheckDeleteTouch3` reaches the respawn-bit-clearing
delete path at `docs/skdisasm/sonic3k.asm:37302-37316`; the independent Y-strip
scan is `loc_1B982` at lines 37723-37762.

**Originating commit.** `<pending: S3K Y-pass self-delete respawn milestone>`.

---

+---

## P44 -- Grounded squash-edge escapes can still publish push while moving away

**Symptom.** A grounded player is separated sideways from the lower half of a
full-solid object and all positions and velocities match ROM, but
`Status_Push` is missing for that frame. This often occurs beside upright
spikes or another short solid when the player is moving away from the nearer
edge.

**Root cause.** `SolidObject_Squash` / the S3K lower-half branch sends an
`abs(d0) < $10` overlap back through the normal left/right helper. The later
AtEdge path publishes the player and object push bits for any grounded side
separation; it does not require the player to be moving into the solid.
Treating the squash escape as correction-only loses the transient status bit.

**Correct pattern.** For concrete `SolidObjectFull` callers whose disassembly
uses this shared escape, implement
`groundedSquashEdgeSideContactSetsPush()`. Keep position correction and speed
zeroing under their existing movement-direction gates; only the grounded push
publication is unconditional. Test a lower-half overlap within $10 pixels
while moving away.

**ROM citation.** S3K `SolidObjectFull` escapes the lower-half squash at
`docs/skdisasm/sonic3k.asm:41604-41608` and publishes grounded push through
`loc_1E06E` at lines 41473-41495. S2 follows the corresponding
`SolidObject_Squash -> SolidObject_LeftRight` path at
`docs/s2disasm/s2.asm:35336-35402`.

**Originating commit.** `<pending: shared spike squash-edge push milestone>`.

+---

## P45 -- Every S3K layout entry owns a respawn-table byte

**S3K-specific:**

**Symptom.** A destroyed or broken object reloads as a fresh live object after
vertical or backward camera movement even though ROM reloads its remembered
shell/state. The layout Y word may have bit 15 clear, which makes the same
record look non-tracked under S1/S2 parsing rules.

**Root cause.** S3K `Load_Sprites` advances the `a3` respawn-table cursor for
every six-byte layout entry and stores `a3` into the spawned SST's
`respawn_addr`. Persistence is therefore not conditional on the S1/S2 layout
high-bit convention. Reusing `ObjectSpawn.respawnTracked()` as the S3K
persistence gate discards native remembered state.

**Correct pattern.** When `ObjectPlacementController` is in S3K two-axis
cursor mode, allow every real layout entry to persist remembered destruction.
Keep the explicit `respawnTracked` gate for S1/S2 modes and for synthetic
non-layout objects. Test an entry with bit 15 clear, mark it remembered, unload
it, and verify a later load observes the remembered state.

**ROM citation.** S3K initializes and advances `Object_respawn_table` alongside
every layout record at `docs/skdisasm/sonic3k.asm:37553-37696`; the Camera-Y
loader sets bit 7 and writes `respawn_addr(a1)` at lines 37741-37758.

When a break routine transforms a placed object into debris in its own
slot, preserve the placement address until that fragment retires.
`AIZLRZEMZRock_SpawnDebrisPieces` (sonic3k.asm:44561-44611) reuses the
original slot. `Clear_SpriteRingMem` (sonic3k.asm:37988-38002) can clear
the respawn bit through a live slot's address when entering a special
stage. `Delete_Current_Sprite` (sonic3k.asm:36148-36164) clears only the
slot, leaving the bit set if retirement occurs before entry.

**Originating commit.** `<pending: S3K all-entry respawn persistence milestone>`.

---

## P46 -- `Obj_WaitOffscreen` uses the render box, not the placement window

**S3K-specific:**

**Symptom.** An object whose normal routine begins with a formation, timer, or
child allocation starts that sequence before the sprite is visibly on-screen.
The object may become interactive while its ROM counterpart is still using the
inert off-screen mapping.

**Root cause.** S3K `Obj_WaitOffscreen` replaces the operation pointer and sets
`width_pixels`/`height_pixels` to `$20`. It restores the saved operation only
after Render_Sprites publishes the sign bit in `render_flags`. A generic
placement margin, spawn window, or point-in-camera test is not equivalent to
that render-box overlap.

**Correct pattern.** Preserve the object's wait state until its native render
box overlaps the viewport, including the ROM's exclusive touching edge. Start
normal animation and gameplay work only after that boundary; do not use a wider
object-placement margin as an activation proxy.

**ROM citation.** `Obj_WaitOffscreen` installs the `$20` extents and restores
the saved operation from the render flag at
`docs/skdisasm/sonic3k.asm:180362-180394`; the special-stage entry ring invokes
it before animation/collision dispatch at lines 128219-128269.

**Originating commit.** `<pending: S3K entry-ring render activation milestone>`.

---

## P47 -- Check which player passes have run before a cooperative contact

**S3K-specific:**

**Symptom.** A moving object rebounds from the CPU sidekick a frame early,
even though both independently follow the recorded movement through the
preceding frame.

**Root cause.** The CNZ miniboss top's bounce probe sees each player's
completed movement. Projecting P2's velocity again shifts the overlap box.
Resolving the solid contact after the rebound also samples a later object
state than the ROM uses.

**Correct pattern.** Identify the position and velocity published by each
player at the native call site. In the CNZ top, call the solid checkpoint
immediately after movement, with the entry X for carry, and then use the
published player coordinates for the later bounce probe. Compare the native
animation and signed bounds in P1-then-P2 order.

**ROM citation.** CNZ's top calls `MoveSprite2`, `SolidObjectFull`, and only
then `CNZMinibossTop_CheckPlayerBounce`; that helper probes Player 1 followed
by Player 2 at `docs/skdisasm/sonic3k.asm:145118-145168,145595-145643`.

**Originating commit.** `fix(s3k): follow CNZ miniboss spark and contact order`.

---

## P70 -- Fixed-slot player-bound aggregate inherits ordinary manager culling

**Symptom.** A player-bound visual appears correctly, then disappears after
the player has travelled for a few seconds. Repeating the action that creates
the visual makes it reappear at the player's new location.

**Root cause.** Direct object tests exercise `update()`, but `ObjectManager`
can cull the aggregate before that method runs. The aggregate remains anchored
at its creation position while its child render positions follow the player,
so ordinary spawn-anchor `out_of_range` handling eventually deletes it. In the
ROM, fixed power-up slots can deliberately omit an `out_of_range` tail and live
until a semantic state flag clears.

**Correct pattern.** Audit every lifetime owner: manager pre/post-update
culling, remembered-placement unload, fixed-slot rules, `isPersistent()`, and
the out-of-range reference. Treat the absence of ROM culling as behavior. Make
a fixed-slot aggregate persistent when the ROM does, while retaining its
explicit form/state deletion condition. If the ROM does cull it, update or
override the reference anchor accurately instead. Add a manager-level test
that moves the player and camera beyond the ordinary culling window and checks
that the object remains registered, plus a test for its semantic deletion.

**ROM citation.** `Obj_HyperSonic_Stars` is installed in the fixed
`Invincibility_stars` slots during Hyper transformation. Its main and child
routines draw without an `out_of_range` tail and delete only after
`Super_Sonic_Knux_flag` clears at `loc_19486`.

**Originating commit.** `<pending: Hyper Sonic fixed-slot lifetime fix>`.

## How to add a new entry
When a trace-replay-bug-fixing iteration commits an object fix whose root
cause is a class of bug (not a one-off):

1. Identify which pitfall pattern category fits, or pick the next P-number
   if none fit.
2. Append a new entry following the template above.
3. Reference the originating commit hash so future readers can see the full
   diff and test cases.
4. Mirror to the other skill tree's copy of `s3k-implement-object/rom-pitfalls.md` in the
   same commit. Use the commit trailer `Skills: updated`.
5. If the pattern is cross-game, copy the entry into
   the `s2-implement-object` skill's `rom-pitfalls.md` with the analogous
   S2 disasm citation.

S3K-specific considerations: many patterns surface differently in S3K
because of (a) zone-set-aware object IDs, (b) the dual S&K-side / S3-side
ROM addresses, and (c) S3K's larger animated-state and PLC system. When
adding an entry that's specifically S3K-flavoured (e.g. zone-set
mis-resolution, S&K-vs-S3 address confusion), tag it with a leading
"**S3K-specific:**" marker so it doesn't get duplicated to the S2 file.

## P48 -- Only the horizontal spring locks the player's grounded controls

**Symptom.** After a vertical or diagonal launcher, the player's first grounded
frames ignore held left/right. The trace shows both sides landing with the same
`inertia`, then the ROM applying acceleration on the very next frame while the
engine holds the landing value for several frames before catching up. The drift
is small at first and compounds for the rest of the act.

**Root cause.** `move_lock` is the ROM's only grounded-input lock, and in the
spring family only the horizontal spring `sub_23190` (`loc_231BE`, `move.w #$F,$32(a1)`) writes it. The vertical/diagonal launch `sub_22F98` (sonic3k.asm:47740-47812)
write no lock of any kind. An engine "springing"/"recently launched" marker used
by objects for their own re-contact and carry tests must not also gate
horizontal input -- doing so invents a control lock the ROM has nowhere. It is
easy to miss because `move_lock` is decremented only in the grounded
slope-repel step, so an invented timer that ticks every frame looks harmless in
the air and then bites on the landing frame, several hundred rows from the
object that set it.

**Correct pattern.** Gate grounded input on the modelled `move_lock` timer
alone. A spring that really does set `move_lock` should call the engine's
move-lock setter; keep any launch marker free of input semantics.

**ROM citation.** docs/skdisasm/sonic3k.asm:47947. Cross-game: S2 `loc_18B1C` at
`docs/s2disasm/s2.asm:34031`, S3K `loc_231BE` at
`docs/skdisasm/sonic3k.asm:47947`, S1 `.doBounce` at
`docs/s1disasm/_incObj/41 Springs.asm:144`.

**Originating commit.** `<pending: spring grounded control lock milestone>`.

## P49 -- Child object omits the `Child_*_Sprite` parent-destroyed delete

**Symptom.** A parent badnik is destroyed correctly -- the player bounces, the
explosion spawns, the score is awarded -- but its attached children (orbiting
spikes, spinning arms, held projectiles) keep running and keep hurting. The
divergence shows up nowhere near the kill: the trace stays byte-identical for
several seconds and then the player is suddenly in the hurt routine with the
rings lost, while the ROM sails on. A `slot_dump`/`object_removed` diff shows
the ROM removing the child slots exactly **one frame after** the parent's
destruction.

**Root cause.** ROM child objects do not check their own lifetime. Their tail
call does it for them: `Child_Draw_Sprite`, `Child_DrawTouch_Sprite`,
`Child_CheckParent` and `Child_AddToTouchList` all begin
`movea.w parent3(a0),a1 / btst #7,status(a1) / bne.w Go_Delete_Sprite`
(`docs/skdisasm/sonic3k.asm:178137-178163`), and `Touch_EnemyNormal` sets that
bit on the badnik it destroys (`sonic3k.asm:20988-20989`). In
`Child_DrawTouch_Sprite` the test runs **before**
`Add_SpriteToCollisionResponseList`, so a child deleted on that pass never
publishes a touch entry. An engine child that models only the parent's
*position* inherits none of this and outlives its parent forever.

**What to check.** For every child object, read which tail call its routine
`jmp`s to, **per routine**. The delete is not a property of the object; it is a
property of the routine. A child commonly starts on `Child_DrawTouch_Sprite`
while attached and switches to `Sprite_CheckDeleteTouchXY` once launched or
breaking -- at which point it is genuinely independent and must **not** be
deleted with the parent. Porting the check to the whole class instead of the
attached branch is the mirror-image bug.

**Correct pattern.** In the branch whose ROM routine ends in a `Child_*` tail
call, after the movement step, test the parent's destroyed state, suppress this
frame's touch-list publication, and destroy the child.

**ROM citation.** `docs/skdisasm/sonic3k.asm:178137-178163`
(`Child_Draw_Sprite` family), `:20952-20953` (`Touch_EnemyNormal` setting status
bit 7). Worked example: `Obj_StarPointer`'s orbit routine `loc_8BEE6` tails into
`Child_DrawTouch_Sprite` (`:190853-190858`) while its launched `loc_8BF4C`
(`:190860-190866`) and breaking `loc_8BF74` (`:190873-190876`) routines tail into
`Sprite_CheckDeleteTouchXY` and do not.

**Cross-game.** S1/S2 have no `Child_*_Sprite` helper family; their children use
per-object parent checks, so this exact idiom is **S3K-specific**, but the
underlying question -- *what deletes this child, and in which routine?* -- is
universal.

**Originating commit.** `<pending: ICZ Star Pointer orphaned orbit points>`;
`OrbinautBadnikInstance.OrbinautOrbInstance` is the pre-existing correct example
in the same file family.

---

## P50 -- Some object branches read persistent *run* state, not level state

**Symptom.** An object behaves consistently and plausibly in the engine, matches
its disassembly line for line, and still takes the wrong branch in a mid-run
trace segment. Nothing about the object, the zone, the player or the frame
explains it.

**Why.** A handful of S3K objects branch on save/run-scoped globals that no
level-local state implies: `Chaos_emerald_count`, `Super_emerald_count`,
`Collected_special_ring_array`, `SK_alone_flag`. Those hold whatever the *whole
playthrough* has accumulated. A standalone segment replay arms one zone in
isolation, so every such global reads as its power-on default and the object
takes the "nothing collected yet" branch forever.

**Worked example.** `SSEntryRing_Main`'s collision handler `loc_6170A`
(`docs/skdisasm/sonic3k.asm:128330-128347`) awards 50 rings at `loc_61794`
(`:128325-128333`) when `Chaos_emerald_count` is 7 and `SSEntry_CheckLevel`
(`:128433-128443`) reports an S3-half level; otherwise it runs the special-stage
capture at `loc_6173A` (`:128295-128298`). Same ring, same zone, same player --
the only discriminator is a counter set by earlier special stages.

**What to check.** When porting a branch, classify each tested global as
*level-scoped* (reset on level load) or *run-scoped* (survives level loads).
Note the run-scoped ones in the port's Javadoc. If a trace frontier lands on one
of them, the object is probably right and the harness is missing progression:
verify against the run manifest's `emeralds_before` / `rings_before` before
touching the object. **Do not** seed the counter from trace data to make a
segment green -- that is hard rule 4 hydration; the ordered run chain is where
those branches are legitimately reachable.

**Cross-game.** S1 and S2 have the same shape with `Emerald_count` /
`Got_emerald` gating their special-stage and ending branches, so the
classification habit is universal; only the specific globals are S3K's.

**Originating commit.** `<pending: ICZ frame 2336 giant-ring diagnosis>`.

## P51 — `Obj_WaitOffscreen` suppresses every routine, including Init

**Contract.** Any S3K object whose entry point begins with `jsr (Obj_WaitOffscreen).l` runs **no
routine at all** — not even Init — until `Render_Sprites` has set `render_flags` bit 7, and the
release frame itself still runs no routine.

`Obj_WaitOffscreen` (`docs/skdisasm/sonic3k.asm:180362-180393`) pops its return address into
`$34(a0)` and overwrites `(a0)` with a placeholder that only draws a `$20x$20` `Map_Offscreen`
and deletes itself past coarse-X `$280`. Once bit 7 is set it takes the restore path, puts
`$34(a0)` back and `rts`.

**There are 52 call sites in `sonic3k.asm`.** Check the object's first instruction before porting.

**Symptom when missed.** The engine starts the object's behaviour on its spawn frame, so it
travels tens to hundreds of pixels away from where the ROM has it. This does **not** look like an
object bug in a trace: it surfaces as an unrelated-looking **single-field player divergence**
much later, when the object the ROM was about to interact with simply is not there. A measured
case sat motionless for 173 frames in the ROM while the engine swam `0x100+` px away, and printed
as a lone `y_speed` sign flip 218 frames later.

**Engine pattern.** Use the established `waitingForOnscreen` / `placeholderRenderedOnscreen` +
`refreshPostCameraRenderState` shape — see `RibotBadnikInstance`, `CorkeyBadnikInstance`,
`MantisBadnikInstance`.

**Unit-test consequence.** Existing tests that drive the object's behaviour directly will fail
once the gate is added, because they never release it. That is the tests pinning pre-gate
behaviour, not the gate being wrong — add a test-only release hook, as `ClamerObjectInstance:931`
already does.

**Beware the second defect.** A badnik whose ObjDat flags classify it SPECIAL takes the object's
own touch path, so the engine's ENEMY-category `applyEnemyBounce` never runs. In the ROM the
player's ±`$100` bounce comes from `EnemyDefeated` (`sonic3k.asm:179843-179862`), which the badnik
calls itself. Fixing the offscreen gate alone can leave the bounce still missing.

---

## P52 — A missing KosM producer deadlocks every *later* art consumer, and prints as player physics

**Symptom.** A single player field diverges mid-run — `x_speed`, or a status bit — with no
object anywhere near the reported frame. The real cause is an object several hundred frames
earlier that queued Kosinski art and is still waiting for it, holding a global byte that gates
something else entirely.

**Mechanism.** S3K art readiness is released through the recorded hardware-timing port, and a
release requires **kind + ordinal + submission fingerprint** to match. Ordinals are assigned in
submission order. So if the engine fails to submit *any* `Queue_Kos_Module` job the ROM issued,
every subsequent submission is assigned an ordinal that is N too low, its fingerprint will never
match the recorded row for that ordinal, and **it never becomes ready — for the rest of the
run**. One missing producer bricks every art consumer after it.

**Why it hides.** An object stuck in its art-wait routine is not visibly broken: it simply does
not act. If its post-art work writes a cross-object global, the divergence surfaces in whatever
consumes that global. The measured case: `Obj_HCZLargeFan` (sonic3k.asm:65628-65674) clears
`(_unkF7C7).w` after its eight-frame drop; `HCZ_WaterTunnels` (sonic3k.asm:8880-8931) is gated on
that byte at `:8870`. A KosM ordinal four behind left the fan waiting forever, so the water tunnel
never engaged, so the trace reported `x_speed 0x0400 vs 0x0300` — a player physics field, 1000+
frames after the actual defect.

**What to check, in this order.**
1. Inventory the existing canonical descriptors and completion edges separately for
   physical module parents and direct children. Completion rows do not record native births.
2. Observe actual successful production submissions with service/handle identity,
   immutable ROM descriptor and caller. An attached last OUTSIDE clock is not a submit clock.
3. Treat the first sequence disagreement as a producer question, then prove its native
   branch and an independent component old-red. Do not infer a unique missing caller or
   repair the complete offset by relabelling later ordinals.

**Undrawn title art still has a real submission.** Obj_TitleCardInit queues four
archives even for the two-label bonus banner. In the shipped locked-on Gumball
entry, current/apparent `$1300` selects Num1 at `$53D` between Zone and Bonus;
`Apparent_act` nonzero selects Num2. Do not derive work count from visible child
count, omit the unused glyph, or fake readiness for a later matching descriptor.
R23 observed three actual engine births at this owner; R25 independently failed
its actual-ROM four-descriptor oracle and R28 passed all120 affected cases,
including that oracle, after restoring the submission. The pending five-key partition restores/forwards
twice, not whole-world/route parity. The separate97-case guard phase has one
source-size failure and blocked the maintained route; neither the full remaining
offset nor native birth timestamps/readiness were established. Source:
skdisasm044fa46725c71187399e13f5ddb70e11d32dc024 Obj_TitleCardInit62143..62200,
portal61952..61959; [existing owner record](../../../docs/architecture/plans/2026-10-13-s3k-playable-completion.md#r28-reviewed-native-bonus-number-affected-focus--2026-10-17).

**Presentation, SST graph and terrain handoff are separate owners.** Native
Level/loc_6310 -> LoadLevelLoadBlock queues bonus terrain after title/Nemesis
readiness too (skdisasm044 :7793, :9737..9783). A plain bonus load must retain its
existing captured title resource index without toggling a fresh-load flag that
also enables an ordinary four-child SST graph; initializeBonus has two labels.
Use actual active-bonus semantics, with onEnter before load/onExit before return,
and preserve omitted(false)/initialization until the gate consumes that index.
Prove the ROM primary/unique-secondary descriptor at VRAM0 through ordinary public
entry; equal pointers deduplicate. Do not fit ordinals or infer jobs from eager
CPU-decoded art. Observe initial TITLE_CARD and no pending request before calling
LEVEL/card-complete/empty FIFO boot quiescent: otherwise a later origin title
batch contaminates the component oracle. R34 clean old-red -> R36 five terrain/
resource controls and145 focused cases qualify this component; recorded route,
whole-world and full remaining ordinal difference do not follow. A water-only
private-enter/immediate-private-exit fixture may pass its assertion while logging
FIFO-full on both Main and candidate; attribute it with a matched method instead
of waiving or changing the runtime queue. [Existing evidence](../../../docs/architecture/plans/2026-10-13-s3k-playable-completion.md#r37-qualified-component-preservation-and-inherited-warning--2026-10-18).

**Do not** "fix" the consumer, and do not release the handle by relaxing the fingerprint match —
that is the hardware-timing exception leaking outside its port. Find the unimplemented producer.

**Cross-game.** S1 PLC and S2 DPLC queues use the same ordinal-keyed port, so the same
one-missing-producer-deadlocks-the-rest failure applies to all three games.

**Originating investigation.** HCZ Sonic+Tails segment frame 2478 (1135 errors). RESOLVED
2026-08-15: the missing producer was `HCZGeyser_ReloadEnemyArtAndDelete`'s
`jsr (LoadEnemyArt).l` (`docs/skdisasm/sonic3k.asm:65042-65045`), lost because the
engine camera-unloaded the geyser 29 frames into its 150-frame countdown. See P53 and
`docs/status/trace-frontier-log.md`, 2026-08-15.

---

## P53 -- An object with NO `out_of_range` may be holding a global timer whose expiry is an art submission

**S3K origin, cross-game shape.** This is the well-known "ROM object never unloads"
family (P23 cross-game note / S1 P10 / S2 P52) with a much more expensive failure mode
than a missing sprite.

**Symptom.** A player physics field diverges more than a thousand frames after anything
visible happens, and the KosM/PLC ordinal ledger is N behind the recording from some
earlier point onward (see P52). Chasing the ordinal skew leads to a "missing producer"
that turns out to be *implemented* -- it simply died before it could run.

**Mechanism.** Several S3K objects that overwrite shared VRAM restore it on the way out,
and the restore is the *last* thing a long countdown does. `Obj_HCZWaterWall`'s
horizontal geyser is the measured case: `HCZWaterWall_Horizontal_UpdateChildSprites`
arms `move.w #150,$30(a0)` and installs `HCZGeyser_CleanupDelay`
(`docs/skdisasm/sonic3k.asm:65032-65040`), which is a bare `subq.w #1,$30(a0)` with
**no range test at all**, and whose expiry runs
`HCZGeyser_ReloadEnemyArtAndDelete` -> `jsr (LoadEnemyArt).l`
(`:65002-65005`), re-queueing all four `PLCKosM_HCZ1` archives (`:64354-64359`).
The geyser scrolls off screen long before 150 frames elapse. An engine that applies its
shared camera unload therefore deletes the object mid-countdown, the four
`Queue_Kos_Module` submissions never happen, and **every later KosM job in the run is
four ordinals behind** -- the P52 deadlock, with the "missing producer" being an object
that was fully implemented and simply killed early.

**What to check / fix.**
1. Audit the object's ENTIRE body for `out_of_range`, `MarkObjGone`,
   `Delete_Sprite_If_Not_In_Range` and `Go_Delete_SpriteSlotted`. Count the deletes and
   name each one, including helper bodies. `Sprite_OnScreen_Test` **does unload**:
   it masks object X with `$FF80`, compares the unsigned distance from
   `Camera_X_pos_coarse_back` with `$280`, then clears respawn bit7 and deletes
   at `loc_1B5A0` when outside (sonic3k.asm:37302–37318). `Sprite_OnScreen_Test2`
   uses caller-provided X and has the same release path. Only its in-range
   branch draws. The former claim that this helper only draws was disproved
   during the LRZ cold-route campaign based on `bc4e3285d`: retained rocks,
   spikes and bridges changed native slot order, delaying a button-driven door.
   Do not suppress shared unload for those tails. Audit routine-specific
   exceptions separately; a collapsed bridge or geyser cleanup countdown that
   genuinely returns without this helper may still require persistence.
2. If none of the deletes is the shared camera macro, set
   `usesCustomOutOfRangeCheck() = true` and have `isCustomOutOfRange()` return the ROM's
   answer (often just `false`; the object already owns its own delete tests).
3. Range behaviour can be ROUTINE-dependent within one object. `Obj_HCZWaterWall`'s
   vertical branch DOES call `Delete_Sprite_If_Not_In_Range`, but only from
   `HCZWaterWall_Vertical_WaitPlayer` (`:65135-65136`); the horizontal branch never does.
   Model per phase, not per object, when the routines disagree.
4. Sibling audit: any object whose tail restores shared art
   (`Restore the overwritten badnik explosion art`, `sonic3k.asm:128541`, is another
   instance of the same shape) is a candidate for the same defect.

**A second, cheaper failure mode of the same defect: the freed SLOT re-phases every
later child allocation.** `Obj_SlotBonus`'s live routine `loc_4BF9A`
(`docs/skdisasm/sonic3k.asm:99370-99606`) likewise has no `out_of_range`,
`MarkObjGone` or `Delete_Current_Sprite` on any path, and the fixture's `slot_dump`
shows it holding SST slot 4 continuously for the whole stage. The engine's shared
camera unload retired it, and slot 4 is the LOWEST dynamic slot the ROM keeps
occupied -- so the next `AllocateObject` (`:37911-37914`, forward scan from the
first slot) handed slot 4 to a freshly spawned `Obj_SlotRing`. That ring now sits
at the cage's own index rather than above it, the ascending object walk has already
passed it, it loses the routine-0 tick it should have run on its spawn frame, and
its `$40` countdown reaches zero one frame late. Only the FIRST ring of a batch is
affected, which reads as an isolated non-cascading one-frame reward delay rather
than as an occupancy defect -- so when a single reward in a batch is late and the
rest are on cadence, check the parent's slot before the child's timer.

**Diagnostic that settles it in one run.** Probe the object's phase machine each
dispatch AND probe `ObjectManager.unloadIfOutsideLifetimeWindow` for that class. If the
phase log simply stops with a countdown still running, and the unload probe's last line
is `outOfRange=true custom=false`, you have it.

**Originating commit.** HCZ Sonic+Tails segment frame 2478, 1135 errors -> 0; see
`docs/status/trace-frontier-log.md`, 2026-08-15.

---

## P54 -- `SolidObjectTop`'s d4 decides whether the rider is dragged, and it is per routine

**Symptom.** A moving top-solid platform is ported correctly -- the right speed
ramp, the right timers, the right release -- and the rider ends up exactly one
pixel further along the direction of travel than the ROM, every frame the
platform moves. A probe on the object itself shows the platform's own `x_pos`
and the value it writes to the rider are both correct; something after the
object's update adds the platform's per-frame delta a second time.

**Root cause.** `MvSonicOnPtfm` (`docs/skdisasm/sonic3k.asm:41687-41724`) ends
with `sub.w x_pos(a0),d2 / sub.w d2,x_pos(a1)`, where `d2` is the `d4` the
caller passed to `SolidObjectTop`. `d4` is a *carry reference*, not the
platform's position: the rider is dragged by `d4 - x_pos(a0)`. A caller that
loads `d4` **after** moving the platform produces a zero carry and does not drag
the rider; a caller that stacks `x_pos` **before** moving and pops it into `d4`
produces the full delta and does.

**Both forms appear in one object.** `Obj_FBZDEZPlayerLauncher`'s launch routine
`loc_3B9AC` does `move.w x_pos(a0),d4` after `MoveSprite2`
(`sonic3k.asm:79469`) -- no carry, because `sub_3B9D8` has already written the
rider's `x_pos` explicitly. Its return-to-home routine `loc_3BA4A` instead does
`move.w x_pos(a0),-(sp)` before stepping and `move.w (sp)+,d4` after
(`:79475`, `:79486`) -- full carry. `Obj_FBZRotatingPlatform`'s `loc_3B86A`
(`:79328`) is another pre-move stacker.

**DEZ final arena (2026-09-23).** `loc_5A860` and `loc_5A8C4` also
load the current X after repositioning the invisible support/falling block.
The default carry moved a grounded player by $20 at camera-column crossings.
A native/wide replay first exposed this as different X at frame 443, because
the intentional proportional camera deadzone crossed that column at different
times. Fix the solid's zero-carry contract, not the camera setting or input.
`TestDezFinalArenaFloor.movingSupportRepositionsItsCollisionWindowWithoutDraggingTheRider`
reproduces the extra $20 with a real rider before the fix.

**What to check.** For every top-solid port, find the instruction that loads
`d4` and ask whether the platform has already moved at that point. Then set
`SolidObjectProvider.carriesRiderOnHorizontalMove` accordingly -- and make it
routine-dependent (a field latched by whichever routine ran this frame) when the
object's routines disagree, exactly as with `usesCustomOutOfRangeCheck` in P53.
The engine default is `true`, so a post-move-`d4` object silently gets a carry
it should not have.

**Second trap in the same family.** `SolidObjectTop` takes one vertical
parameter, `d3`, and both the landing test and `MvSonicOnPtfm`'s per-frame
re-seat use that same value. When the ROM caller passes a bare `d3`, the engine
params are `SolidObjectParams.of(d1, d3, d3)` -- not `of(d1, d3, d3 + 1)`. The
`+1` shape copied from other platforms costs exactly one pixel on the ride
frames while the landing frame still matches, which reads as a landing bug and
is not one.

**Cross-game.** S1 `MvSonicOnPtfm` / S2 `SolidObject`'s `objoff_2E` carry
reference are the same mechanism; `carriesRiderOnHorizontalMove`'s own javadoc
documents the S2 `Obj65` subtypes that differ. The habit -- *find the
instruction that loads the carry reference* -- is universal.

**Originating commit.** FBZ Sonic+Tails segment frame 64: `Obj_FBZDEZPlayerLauncher`
implemented; see `docs/status/trace-frontier-log.md`, 2026-08-15.

---

## P55 -- "The ROM skipped `SolidObjectTop` this frame" is NOT "the object is not solid"

**Symptom.** A top-solid object is ported correctly and its own frontier clears,
then a *new* divergence appears on exactly the frame the object changes routine:
both characters report `air` 1 against an expected 0 and `status_byte` `0x0002`
against `0x0008`, and the camera follows them a couple of pixels the wrong way.
The object itself is in the right state; its riders have been thrown off it.

**Root cause.** Many S3K objects change phase with a `bra.w` that jumps *over*
their `SolidObjectTop` call, so the ROM performs no solid processing at all on
that one frame. In 68k that is a no-op for the rider: `status(a0)`'s standing
bits and the player's `Status_OnObj` are simply left alone, and the next
frame's routine picks the rider straight back up. In the engine, a
`SolidObjectProvider` that reports `isSolidFor() == false` is telling the
*generic platform path* the ride has ended, and it unseats the player.
"No solid call this frame" and "not solid this frame" are opposite statements.

**Measured case.** `Obj_LRZCollapsingBridge`'s break routine `loc_39D84`
(`docs/skdisasm/sonic3k.asm:77537`) is entered by `bra.w loc_39D84` at `:77416`,
skipping `loc_39CCC`'s `SolidObjectTop` (`:77429-77435`); `loc_39CE8` calls it
again on the following frame (`:77440-77445`), and only `sub_39D1A` (`:77458`)
ever clears a rider's bits. Modelling the skip as `isSolidFor() == false` moved
the LRZ segment frontier only from 100 to 110 instead of to 208.

**What to check.** Read what the skipping routine *does to rider state*. If it
neither writes the standing bits nor moves the object, the accurate engine model
for a stationary platform is to stay solid: a skipped re-seat and a performed
re-seat are indistinguishable in position, and staying solid preserves the
"rider untouched" semantics the ROM actually has. Only report not-solid when the
ROM routine genuinely releases the rider.

**The tempting wrong fix.** `preservesObjectManagedRideWhileNotSolidFor` looks
like it is for this, and it is not -- it is the object-control capture contract
(S2 CNZ `Obj85`, `obj_control=$81`). Setting it on a plain top-solid platform
changed the *landing seat* and drove the same frontier backwards, from 110 to
101. Measure before adopting a flag whose javadoc describes a different object
family.

**Cross-game.** S1/S2 `SolidObject` callers have the same skip-the-call idiom;
the question -- *does this ROM routine release the rider, or merely not touch
it?* -- is universal.

**Originating commit.** `<pending: LRZ collapsing bridge, segment frame 100 -> 208>`;
see `docs/status/trace-frontier-log.md`, 2026-08-15.

---

## P56 -- S3K `SolidObjectTop` rejects the zero-distance boundary: the player must already have penetrated by 1px

**Symptom.** A top-solid object is ported correctly -- right `d1`, right `d3`,
right routine -- and a rider lands **exactly one frame early**. The trace prints
this as a whole cluster of fields flipping together on one frame (`y_speed`
expected non-zero actual `0`, `air` 1 vs 0, `rolling` 1 vs 0, `status_byte`
`0x0006` vs `0x0008`, `y` off by a couple of pixels), and the engine's state on
frame *N* is bit-for-bit the recording's state on frame *N+1*. The sub-pixel
column matches on the failing frame and only diverges on the next one, so it
reads like sub-pixel accumulation and is not.

**Root cause.** Every S3K top-solid new-landing entry point -- `sub_1E410`,
`loc_1E42E`, `SolidObjCheckSloped` and `SolidObjCheckSloped2` -- converges on
`loc_1E45A` (`docs/skdisasm/sonic3k.asm:42045-42055`):

```
        sub.w   d1,d0          ; d0 = objTop - (y_pos(a1) + y_radius(a1) + 4)
        bhi.w   locret_1E4D4   ; C=0 and Z=0 -> reject.  d0 == 0 has Z=1, falls through
        cmpi.w  #-$10,d0
        blo.w   locret_1E4D4   ; UNSIGNED compare against $FFF0
```

The `cmpi.w #-$10,d0` is an **unsigned** compare. For `d0 == 0` it computes
`0 - $FFF0`, which borrows, sets C, takes `blo` and returns. The `bhi` above it
lets `d0 == 0` through precisely *because* `Z` is set, so the zero case is
filtered by the second test, not the first. The accepted window is therefore
`d0` in `[-$10,-1]` -- **the player must already be at least one pixel inside
the surface**. Touching it exactly is not a landing; the ROM waits one more
frame and lands from further in.

The landing then writes `y_pos(a1) = y_pos(a1) + d0 + 3`, so a `d0 == 0`
landing would seat the rider `+3` px -- a distinctive 3-pixel `y` error if an
engine accepts the boundary where the ROM does not.

**What to check.** Compute `d0` yourself at the failing frame:
`d0 = (object y_pos - d3) - (player y_pos + player y_radius + 4)`. If it is
exactly `0`, this is the defect. Remember the rolling `y_radius` (Sonic `$E`,
Tails `$E`) and that unrolling on landing adjusts `y_pos` by the radius delta
(`1` for Tails, `5` for Sonic) *after* the `+3`.

**Engine mapping.** `ObjectSolidContactController`'s `distY` is `-d0`, and the
boundary lives in `GameRules`' `CollisionRules.topSolidLandingAllowsZeroDist`.
S2 already sets it `false`; **S3K currently sets it `true`, which contradicts
the ROM above.** Flipping it is correct in isolation but reds
`TestS3kAizTraceReplay`, `TestS3kCnzTraceReplay` and their complete-run
siblings, because `CnzTrapDoorInstance` and `AizTransitionFloorObjectInstance`
model the same one-frame-early symptom with a *second* mechanism
(`getTopSolidPlayerPositionHistoryFrames() == 1`, sampling the previous frame's
player position) layered on top of the wrong boundary. The two must be resolved
together -- do not "fix" it per object with
`providerAllowsZeroDistanceTopSolidLanding`, which just re-adds the
compensation.

**Cross-game.** S1's `UNIFIED` `PlatformObject` path genuinely does accept the
boundary, so this is an S3K/S2 contract, not a universal one. The habit --
*read the condition codes, not the mnemonic's name* -- is universal: `blo`
after `cmpi.w #-$10` is unsigned and excludes zero, which is invisible if you
read the pair as "d0 >= -16".

**Originating investigation.** LRZ Sonic+Tails segment frame 208 (11942
errors). Flipping the flag alone moves it to frame 361 / 6480 errors; see
`docs/status/trace-frontier-log.md`, 2026-08-15. NOT landed -- held pending the
phase-model resolution above.

---

## P57 -- A solid object's acquire-time exemptions are tested only when its standing bit is CLEAR

**Symptom.** A player lands correctly on a solid object, then is unseated the
moment they change state on top of it -- most visibly on the roll-entry frame,
where the trace prints `air` expected 0 / actual 1 and `status_byte` expected
`0x000C` / actual `0x0006` on the same frame. `camera_y` diverges by ~3px on
that frame too, *before* any player position field does, because `MoveCameraY`
picks its grounded arm from the air bit: the camera is the symptom, the ride is
the cause.

**Root cause.** S3K's per-object solid wrappers open with the object's OWN
standing bit and branch away before any exemption test:

```
SolidObject_Monitor_SonicKnux:
        btst    d6,status(a0)        ; already standing on the monitor?
        bne.s   Monitor_ChkOverEdge  ; -> continued ride; NOTHING below runs
        cmpi.b  #2,anim(a1)          ; rolling animation? -> rts (not solid)
        ...                          ; Knuckles glide / slide exemptions
```
(`docs/skdisasm/sonic3k.asm:40599-40616`; `SolidObject_Monitor_Tails` has the
identical shape at `:40583-40590` with the competition-mode test.)

So the roll/glide/competition exemptions are **acquire-time gates only**.
`Monitor_ChkOverEdge` (`:40594-40612`) releases the rider on exactly two
conditions: `Status_InAir` set, or the rider leaving the `[-d1, +d1*2]`
horizontal span. An engine `isSolidFor()` that evaluates the exemptions
unconditionally, every frame, unseats a rider who merely starts rolling.

**What to check.** For every ported per-object solid wrapper, find the first
instruction. If it is `btst d6,status(a0)`, everything after the `bne` belongs
in the *acquire* path only, and `isSolidFor()` must short-circuit to `true`
while that object is the player's ride.

**The second half of the same contract.** The standing bit must then be
*cleared* when the rider leaves -- `Monitor_ChkOverEdge`'s `.notonmonitor` arm
does `bclr d6,status(a0)` (`:40613-40617`). If the engine latches its
equivalent bookkeeping and never clears it, `Obj_MonitorBreak`
(`:40628-40634`) later forces `Status_InAir` on a player who is nowhere near
the object: it releases P1/P2 purely on `standing_mask|pushing_mask`. The
measured case surfaced ~60 frames after the ride, as the player rolled into the
same monitor at speed and was thrown airborne by their own break. **Fixing the
acquire gate without the clear just relocates the divergence.**

**Cross-game.** Not yet verified against S1/S2 wrappers, but the habit --
*read what the first `btst`/`bne` skips over, and ask whether the routine it
skips to still clears the bit on exit* -- is universal.

**Originating commit.** MGZ Sonic+Tails segment frame 321 -> 1909; see
`docs/status/trace-frontier-log.md`, 2026-08-15.

---

## P58 -- S3K `ObjCheckCeilingDist` is the `eori.w #$F` / `FindFloor` probe, not the legacy object-ceiling entry

**Symptom.** An object that rises into the ceiling and then does something
periodic there ends up **one frame late and one pixel low, forever**. Nothing
about the object looks wrong: its phase parity is right, its step values are
right, its routine transitions happen. The trace prints this nowhere near the
object -- as a *player* velocity divergence on the frame the player's path first
grazes the object's hitbox, typically a whole-vector sign inversion if the
object is a boss (`neg.w x_vel / y_vel / ground_vel`,
`docs/skdisasm/sonic3k.asm:20949-20951`).

**Root cause.** `ObjCheckCeilingDist` (`docs/skdisasm/sonic3k.asm:20387-20402`)
is not a generic "distance to ceiling":

```
        move.w  y_pos(a0),d2
        sub.w   d0,d2            ; d0 = y_radius
        eori.w  #$F,d2           ; <-- low-nibble inversion
        movea.w #-$10,a3
        move.w  #$800,d6
        moveq   #$D,d5
        bsr.w   FindFloor
```

The `eori.w #$F,d2` changes the low-nibble arithmetic inside `FindFloor`, and
collision data still comes from the height map indexed by X. In the engine that
is `ObjectTerrainUtils.checkNativeUpwardCeilingDist`.
`ObjectTerrainUtils.checkCeilingDist` is a **different contract** -- the legacy
S1/S2 object-ceiling path -- and at the same geometry it can report one pixel
more clearance. A `bpl`-style "keep going while `d1 >= 0`" loop therefore takes
one extra step.

**What to check.** Any S3K object porting `jsr (ObjCheckCeilingDist).l` must use
`checkNativeUpwardCeilingDist` (or `checkCeilingDistWithFlipAwareAngle` when the
ROM consumes `Primary_Angle` afterwards). Grep for `checkCeilingDist(` in the
`sonic3k` packages: any hit is a candidate defect.

**Measured case.** `Obj_Tunnelbot`'s `TunnelbotMiniboss_CeilingRise`
(`:184769-184778`) rises `subq.w #1,y_pos` per frame and hands off when `d1`
goes negative. `TunnelbotBadnikInstance` used the legacy entry and stopped one
frame late, so every frame of the following `TunnelbotMiniboss_RumbleWait`
(`:184790-184796`) `-2/+1` ladder sat 1px low and the player's boss bounce fired
one frame early. `MgzMinibossInstance` ports the *same* ROM routine and was
already on the native probe -- **two ports of one routine disagreeing is itself
the tell**; when you find a duplicated routine, diff the two ports first.

**Cross-game.** S1/S2 object ceiling checks legitimately use the legacy entry,
so this is an S3K contract. The habit -- *a helper's name is not its contract;
read which ROM entry point it models* -- is universal.

**Bonus trap in the same file family.** `move.b (V_int_run_count+3).w,d1` is an
**address**: `V_int_run_count` is a longword (`addq.l #1,(V_int_run_count).w`,
`:543`), so `+3` selects its low byte. Porting it as `vIntRunCount + 3` inverts
bit 0 -- and therefore inverts any `btst #0,d1` two-way step -- and rotates any
`andi.b #7,d1` gate by three frames. Four engine sites carried this misreading;
`MgzMinibossInstance` (both rumble routines) was fixed with the above,
`AizFlippingBridgeObjectInstance:304` and `CluckoidBadnikInstance:171` are still
outstanding.

**Originating commit.** MGZ Sonic+Tails segment frame 1909 -> 4603; see
`docs/status/trace-frontier-log.md`, 2026-08-15.

---

## P59 -- A one-shot "arm" guard on a ROM timer that is re-armed every frame

**Symptom.** A timed object works: it arms on the right frame, does the right
thing for the right number of frames, and its own unit tests pass. Then a
*second* character interacts with it slightly later than the first and gets
nothing. The trace prints this as a lone sidekick velocity field -- a large
value expected, `0x0000` actual -- with no object field diverging at all,
because the object's status and position were correct throughout.

**Root cause.** ROM object routines are straight-line code executed top to
bottom every frame. A `move.w #$3C,$30(a0)` sitting above the routine's
`tst.w $30(a0)` countdown is therefore a **re-load**, not a one-shot arm: as
long as the trigger condition holds, the timer is refreshed to its full value
on every one of those frames, and the countdown only starts from the *last*
frame the condition held. An engine port that guards the arm with
`if (timer == 0)` -- an entirely natural-looking "don't re-trigger while
active" -- shortens the window by exactly the duration of the triggering
action.

**Measured case.** `Obj_MGZDashTrigger`'s `loc_25D9C`
(`docs/skdisasm/sonic3k.asm:51533-51585`) probes contact with `sub_1DD0E`, then
stores `#$3C` into `$30(a0)` for P1 (`:51502-51521`) and again for P2
(`:51527-51545`), and only *then* falls into `loc_25E22`'s
`tst.w $30(a0)` / `subq.w #1,$30(a0)`. Sonic held the spindash animation
against the trigger for eight frames, so the ROM's window ran 60 frames from
the eighth; the engine's ran from the first. Tails landed on the trigger 62
frames after the first spindash frame and was launched by `sub_25EA6`
(`:51580-51608`) in the ROM and not in the engine -- printing as
`tails_y_speed` expected `-0428`, actual `0x0000`, MGZ segment frame 4603.

**Second half of the same shape.** The ROM tested P1 and P2 with two separate
masks (`andi.b #$11,d6` then `andi.b #$22,d6`) and ran both arms; the engine
`break`ed out of its player loop after the first player armed. Where the ROM
falls through two independent blocks, do not short-circuit -- later blocks
often overwrite shared per-arm state (here `$32(a0)`, the child-sprite step).

**What to check.** For every ported timer, locate the store and the countdown
in the ROM listing and note their **order within one execution of the
routine**. A store *above* the countdown re-arms; a store reached only through
a branch that the countdown's non-zero case skips is a genuine one-shot. Never
add a `timer == 0` guard the ROM does not have.

**Cross-game.** Universal. S1/S2 objects have the same straight-line structure;
the habit -- *read the routine top to bottom and ask what runs on a frame where
the timer is already non-zero* -- applies everywhere.

**Originating commit.** MGZ Sonic+Tails segment frame 4603 -> 4716; see
`docs/status/trace-frontier-log.md`, 2026-08-15.

---

## P60 -- `getOnScreenHalfWidth()` defaults to 16, and the offscreen gate makes a wide object non-solid

**Symptom.** A character walks straight *through* a solid object that is
correctly implemented, correctly sized for collision, and visible on screen.
Nothing about the object is wrong -- its `getSolidParams()` half-width is right,
its routine is right, it is loaded in the right slot. The trace prints this
some frames later as a lone sidekick field (here `tails_x_speed` expected
`0x0000` / actual `0x04E6`), because the ROM's consequence was a death the
engine never performed.

**Root cause.** Two different ROM widths are in play and the engine only
overrides one of them.

* `SolidObject`'s X extent comes from the `d1` the caller loads --
  `width_pixels(a0) + $B` for the `Obj_Spikes` family
  (`docs/skdisasm/sonic3k.asm:49057-49059`). The engine models this in
  `getSolidParams()`.
* Whether the solid helper runs **at all** comes from `render_flags(a0)` bit 7,
  which `Render_Sprites` sets from `width_pixels(a0)` -- `SolidObject`'s own
  entry is `tst.b render_flags(a0) / bpl.w loc_1E0A2`
  (`sonic3k.asm:41430-41432`). The engine models this in
  `isWithinSolidContactBounds()` via `getOnScreenHalfWidth()` /
  `getOnScreenHalfHeight()`.

`AbstractObjectInstance.getOnScreenHalfWidth()` returns a flat **16**. Any
object whose ROM `width_pixels` exceeds `$10` and does not override it is
judged offscreen too early: its assumed footprint clears the camera edge while
its real one still straddles it, `isWithinSolidContactBounds()` returns false,
and the object performs **no solid processing whatsoever** on the frames where
the ROM is still solid.

**Measured case.** MGZ1's floor-spike strip at `(0x1050, 0x0220)` is layout
subtype `$30`, so `Obj_Spikes` stores `Spikes_Dimensions[6]` = `$40, $10`
(`sonic3k.asm:48966-48974` table, `:48937-48939` store): half-width `$40`,
footprint `0x1010-0x1090`. `Sonic3kSpikeObjectInstance` overrode
`getOnScreenHalfHeight()` but not `getOnScreenHalfWidth()`, so the engine used
`0x1040-0x1060`, entirely left of a camera at `0x106E`. Tails, whose own
`SolidObjectFull` P2 gate (`sonic3k.asm:41051-41052`
`tst.b render_flags(a1) / bpl.w locret_1DCB4`) had just released him back
on-screen, ran through the strip instead of being crushed by
`loc_1E126`'s `cmpi.w #$10,d4 / Kill_Character` (`sonic3k.asm:41635-41642`).

**What to check.** For every object with a ROM `width_pixels` (or
`height_pixels`) other than `$10`, override **both** `getOnScreenHalfWidth()`
and `getOnScreenHalfHeight()` from the same ROM table the object's init reads.
A `getOnScreenHalfHeight()` override with no width sibling is a strong tell.
The failure is silent: the object still renders, still reports the right solid
params, and simply stops being solid a few pixels early.

**Cross-game.** Universal. S1/S2 `Render_Sprites` equivalents read the same
width byte, and the same default lives in the shared
`AbstractObjectInstance`.

**Originating commit.** MGZ Sonic+Tails segment frame 4716 -> 10709; see
`docs/status/trace-frontier-log.md`, 2026-08-15.

**Full2 exception (HCZ R11, 2026-10-17).** Identify the actual helper before
changing bounds. `Obj_HCZBlock` / `loc_1F3CA` (:43287–43297) calls
`SolidObjectFull2`: its Player2 dispatch (:41091–41102) omits the player
render_flags gate, and `SolidObjectFull2_1P` (:41110–41112) enters
`SolidObject_cont` directly, bypassing the object's `loc_1DF88` gate
(:41430–41434). Both require the existing object-local
`bypassesOffscreenSolidGate()` capability, rather than wider geometry or a shared
rule change. Calibrate an independent real-object checkpoint against an on-screen
control: the object's initial first-dispatch guard can otherwise make every case
red before either visibility gate is reached. R11's corrected controls distinguish
P2-visible/object-offscreen from both offscreen, and twice-forced whole-world
recreation/replay verifies the static capability survives normal reconstruction.

## P61 -- `swap` on a register `GetSineCosine` only word-wrote carries an inherited residue

**Shape.** A ROM routine calls `GetSineCosine`, then does `swap dN` and a long
shift or add on the result. `GetSineCosine` writes only `d0.w` and `d1.w`
(`move.w SineTable(pc,d0.w),d1`, `sonic3k.asm:3067`), so after `swap` the *low*
word of the register is whatever the caller -- or, for `d1`, whatever the
**previously executed object slot** -- happened to leave in the high word. A
straight `sin << 12` port silently models that residue as zero.

**Why it bites.** `Obj_MGZSwingingPlatform`'s `sub_34074` (`sonic3k.asm:70572`)
does `swap d0 / swap d1 / asr.l #4` and then accumulates five steps, so the
residue reaches the integer part:

```
platformX = pivotX + ((20480*C + 5*(H >> 4)) >> 16)
```

with `C` the cosine word and `H` the inherited high word. The carry is at most
one pixel and is only *possible* when `k = (5 * (C & $F)) & $F >= 11`; whether
it actually happens needs `H`. A rider standing on the object inherits the whole
error, so it surfaces as a one-pixel player `x` with a byte-identical `x_sub` --
never as an object field.

**What to check.** Whenever you port a `swap`/`asr.l`/`add.l` sequence applied
to a `GetSineCosine`, `Random_Number` or similar word-writing helper's output,
work out where the register's high word came from before deciding it is zero.
`move.l (a0),d0` in `Process_Sprites`' `sub_1AAFC` (`sonic3k.asm:36023-36028`)
makes `d0`'s high word the high word of the object's own routine pointer --
deterministic and usually small. `d1` is *not* set by the dispatcher and carries
across object slots.

**Do not fit an angle table for it.** The residue is not a function of the angle
alone, so any per-angle table is right on the recording it was measured against
and wrong on the next one. See
`docs/S3K_KNOWN_DISCREPANCIES.md`, "MGZ swinging platform endpoint".

**Cross-game.** S1/S2 `CalcSine` has the same word-write shape; check any
`swap` that follows one.

**Originating commit.** MGZ Sonic+Tails segment frame 10709; see
`docs/status/trace-frontier-log.md`, 2026-08-15.

## P62 -- a range table read with `(a2)+` is often *cumulative*, not four offsets

**Shape.** A routine loads a coordinate into `dN`, then walks a `dc.w` table
with `add.w (a2)+,dN` **twice per axis without reloading the coordinate**. The
second word is the window *span*, not a second offset from the object.

`Obj_HiddenMonitorMain` (`sonic3k.asm:176137-176171`) is the canonical case:

```
        move.w  x_pos(a0),d0      ; d0 = monitor x
        move.w  x_pos(a1),d1      ; d1 = signpost x
        add.w   (a2)+,d0          ; d0 = monX - $E
        cmp.w   d0,d1
        blo.s   loc_8374C         ; out
        add.w   (a2)+,d0          ; d0 = monX - $E + $1C = monX + $E
        cmp.w   d0,d1
        bhs.s   loc_8374C         ; out
```

with `word_8379E: dc.w -$E, $1C, -$80, $C0` (`:176098`). The real windows are
`x ∈ [monX - $E, monX + $E)` and `y ∈ [monY - $80, monY + $40)` -- **half** the
X width and a third of the downward Y reach that the literal table words
suggest. Comparisons are unsigned word compares (`blo` / `bhs`).

**Why it bites.** A too-wide accept box silently takes the *other* ROM branch.
Here `loc_83760` reveals the monitor and does `bclr #0,$38(a1)`, clearing the
signpost's landed bit; `Obj_EndSignLanded` then re-launches the sign
(`:176203-176228`), so the whole end-of-act -- `Set_PlayerEndingPose`, the
results owner, the seamless act transition -- slips by tens of frames. The
symptom is far from the cause: zeroed player velocities and animation `$13`
arriving late, with no object field compared anywhere near it. In MGZ1 the
monitor at `$2F00` is `$10` from the sign at `$2F10` -- rejected by the ROM,
accepted by the naive box.

**How to spot it in the fixture.** The out-of-range branch rewrites the object's
code pointer to `Sprite_OnScreen_Test`, so a monitor that resolved out of range
shows up in `object_near` / `object_state` as `Sprite_OnScreen_Test`
(`$0001B588`) rather than `Obj_Monitor`. That is a direct ROM readout of which
branch the recording took -- check it before porting the box.

**What to check.** Any `(a2)+` bounds walk. If the base register is not
reloaded between the two adds, the table is `low, span`. Ports that read it as
`low, high` are wrong on every object that uses the shape.

**Originating commit.** MGZ Sonic+Tails segment frame 12932; see
`docs/status/trace-frontier-log.md`, 2026-08-15.

---

## P63 -- An object branch gated on save-game inventory cannot be reached by a standalone segment replay

**Symptom.** A per-zone segment trace diverges hard and permanently at the
frame the player touches one specific object, with a huge error mass and no
warning beforehand. The player's *physics* is fine on both sides -- positions
and speeds agree to within a pixel across the touch -- but `rings` takes a
large one-frame step in the ROM that the engine never takes, and
`player_animation_id` / `player_mapping_frame` snap to values the engine
produced from an entirely different ROM routine. Everything after cascades.

**Root cause.** Several S3K objects branch on **inventory that lives outside
the level** -- `Chaos_emerald_count`, `Super_emerald_count`,
`Collected_special_ring_array`, `SK_alone_flag`. `Obj_SSEntryRing`'s collision
arm `loc_6170A` (`docs/skdisasm/sonic3k.asm:128337-128345`) is the canonical
case:

```
        cmpi.b  #7,(Chaos_emerald_count).w
        bne.s   loc_6173A          ; fewer than 7 -> special-stage capture
        tst.w   (SK_alone_flag).w
        bne.s   loc_61794          ; S&K alone -> claim 50 rings
        bsr.w   SSEntry_CheckLevel
        beq.s   loc_61794          ; an S3 level -> claim 50 rings
        cmpi.b  #7,(Super_emerald_count).w
        beq.s   loc_61794          ; S&K level, all Super Emeralds -> 50 rings
```

`loc_61794` (`:128318-128327`) does `moveq #50,d0 / jmp (AddRings).l` and
`bset #5,$38(a0)` so the ring retires itself. `loc_6173A` (`:128290-128295`)
instead writes `mapping_frame = 0`, `anim = $1C`, `object_control = $53`.
`SSEntry_CheckLevel` (`:128433-128443`) returns 1 for `Current_zone >= 7` or
exactly 4, else 0.

A per-zone **segment** fixture is a slice out of the middle of a long movie.
Its `metadata.json`, its `physics.csv` and its frame `-1` bootstrap aux events
carry position, RNG, oscillator phase and frame counters -- but **no inventory
counters**. So the engine starts the segment with an empty save state and takes
the low-inventory arm of every such branch, however faithfully the branch
itself is ported.

**What to check.** Before opening an object's implementation, check whether the
ROM branch reads a global that survives across zones. If it does, and the
fixture is a segment (`segment_index` present in `metadata.json`, a
`run_manifest.json` in the parent run directory), the object is probably
correct and the **bootstrap** is the gap. Instrument the predicate and print
each term rather than assuming which one failed -- in the measured case the
engine's zone test, its S3-half test and its Super-Emerald test were all right
and only `hasAllEmeralds()` was false.

**Do not** repair it by keying on the run id, the fixture name, the zone or a
frame index -- that is a route carve-out. The value is usually recoverable from
the parent `run_manifest.json`, whose transitions carry `emeralds_before` /
`emeralds_after` and `rings_before` / `rings_after`, but seeding an inventory
counter from recorded data is gameplay-state hydration and a hard-rule-4
policy decision, not something to land inside a trace round.

**The readout trick that identifies the object (see P62).** When the diverging
fields are player fields, the responsible object is still nameable: an
`object_state` aux row whose `object_code` **changes** on the divergence frame
is the ROM rewriting that slot's code pointer. Here slot 4 went
`0x00061682 -> 0x0001ABB6` on the touch frame and vanished the next.
`0x0001ABB6` is `Delete_Current_Sprite` (`sonic3k.asm`, immediately before
`Delete_Referenced_Sprite` and `Draw_Sprite`), so the *previous* code is the
identity you want. Bracket a raw address by grepping the disassembly for
`loc_<hex>` / `sub_<hex>` labels either side of it and counting instruction
bytes inward.

**Corollary worth keeping.** Both arms of such a branch write distinct,
compared values, so the fixture tells you which arm each side took without any
instrumentation at all: the ROM's `rings +50` is `loc_61794`, and the engine's
`anim = $1C` with `mapping_frame = 0` is `loc_6173A`. Look for a branch whose
two arms write *different compared fields* before writing any probe.

**Cross-game.** S1's `Chaos_emerald_count` / S2's `Emerald_count` gate
end-of-act and special-stage behaviour the same way, and S1/S2 complete-run
segment fixtures have the same bootstrap shape.

**Originating investigation.** MGZ Sonic+Tails segment, frame 17383 (3410 of
3446 errors); see `docs/status/trace-frontier-log.md`, 2026-08-15.

## P64 -- S3K Tails' off-screen "landed on something" respawn compares against a *zero* latch

`sub_13EFC` (`docs/skdisasm/sonic3k.asm:26856-26883`) is Tails' off-screen
watchdog. Its usually-quoted arm is the 5-second timer (`cmpi.w #5*60`), but the
arm that actually fires in practice is the other one:

```
        tst.b   render_flags(a0)
        bmi.s   loc_13F28              ; ON-screen: flight_timer = 0, then latch refresh
        btst    #Status_OnObj,status(a0)
        beq.s   loc_13F18              ; not on an object: just tick the timer
        movea.w interact(a0),a3
        move.w  (Tails_CPU_interact).w,d0
        cmp.w   (a3),d0                ; word 0 of the stood-on object SST = its CODE POINTER high word
        bne.s   loc_13F24              ; ANY difference -> sub_13ECA, immediately
```

Three things trip engine ports here:

1. **There is no "latch is armed" precondition.** `Tails_CPU_interact` is zeroed
   with the whole CPU block at level init (`clearRAM Tails_CPU_interact,$100`,
   `:5415,7621`), and the refresh at `loc_13F2E` only runs on a frame where
   Tails is *already* on an object. So the **first** off-screen on-object CPU
   frame always compares `0` against a live code word (>= `$0003`) and
   mismatches. Tails landing on anything at all while off-screen sends him
   straight to `sub_13ECA`. Suppressing that as "unarmed" is an engine
   invention, and it silently defers the respawn by however long the trace runs.
2. **`sub_13ECA` is a sentinel, not a physics event** -- `x_pos = $7F00`,
   `y_pos = 0`, `Tails_CPU_routine = 2`, `object_control = $81`,
   `status = 1<<Status_InAir` (`:26800-26809`). In a trace this reads as a wild
   `x`/`y` jump with the sub-pixels **unchanged** (`move.w` touches only the
   integer word), which is why it can first surface as a `tails_x_sub`
   mismatch. If a sidekick divergence reports `x` expected `0x7F00` and `y`
   expected `0x0000`, stop looking at physics: that is this respawn.
3. **The compared value is the code pointer high word, not the object id.** S2's
   equivalent compares `id(a3)`; S3K compares a *pointer*. An engine object must
   publish it (`RomObjectCodePointerProvider`), and an object that does not is
   invisible to the compare -- the branch cannot fire however correct the
   surrounding logic is. Check the provider before concluding the branch model
   is wrong; a probe at the decision site distinguishes the two in one run.

The high word is stable across an object's own code-pointer rewrites as long as
they stay in one bank: `Obj_FBZDEZPlayerLauncher` cycles `loc_3B97A` ->
`loc_3BA4A` (`sonic3k.asm:79527,79457`), both `$0003xxxx`, so its published word
is `$0003`.

**Originating investigation.** FBZ1 Sonic+Tails segment, frame 116 (frontier
`116 -> 180`); see `docs/status/trace-frontier-log.md`, 2026-08-15.

---

## P65 -- A spawn-frame fallthrough runs the object's Animate tail too, not just its physics

**Symptom.** A player-substitute object's position, velocity and sub-pixels match
the recording from row 0, but its `mapping_frame` runs exactly one *executed*
frame behind for the whole stage. The errors land on a fixed period (every N-th
row, `frame_span: 1`) and never drift, and the emitted script is the correct one
-- a phase offset, not a wrong animation.

**Mechanism.** S3K's bonus-stage player `Obj_Sonic_RotatingSlotBonus`
(`docs/skdisasm/sonic3k.asm:98701`) dispatches its routine and then, at
`loc_4B97C` (`:98669-98671`), **unconditionally** does `move.b #2,anim(a0)` and
`bsr.s sub_4B99E` -> `Animate_Sonic`/`_Tails`/`_Knuckles` (`:98679-98695`). Its
routine-0 handler `loc_4B9CE` (`:98710-98741`) has no `rts` and falls straight
through into the movement dispatcher, so the object's **creation call** performs
a whole physics tick *and* the animation tail. On that call `anim` ($02) differs
from the `prev_anim` left by `clearRAM Object_RAM` (`:7619`), so
`Animate_Sonic`'s change branch (`:24741`) clears `anim_frame`/
`anim_frame_timer` and falls through to `loc_12A2A`'s
`subq.b #1,anim_frame_timer(a0)` (`:25151`), which underflows at once: the first
script frame is published and the timer is loaded with
`($400 - |ground_vel|) >> 8` on that same call.

That creation call is the one-shot `Process_Sprites` pass `Level:` runs at
`loc_6468` (`:7849-7855`) **before** `LevelLoop` first increments
`Level_frame_counter` (`:7885-7889`), so it precedes the first recorded row of a
bonus segment (whose row 0 already carries `gameplay_frame_counter == 1`).

**The trap.** An engine bootstrap that reconstructs this represented pass will
naturally model the *physics* half -- it is the visible one, since without it
`y_speed` is half the recorded value on row 0. The animation half is invisible
at row 0 (the published frame is script index 0 either way) and only shows up as
a one-frame phase error on the *next* script step, hundreds of rows of identical
values later.

**What to check.** For any object whose routine-0 handler falls through, port
the **whole** invocation, including whatever the object's shared tail
(`Animate_*`, `Perform_Player_DPLC`, `Draw_Sprite`) does after the routine
dispatch. Read past the `jsr ...Index(pc,d1.w)` to the end of the object's entry
point before deciding what a spawn frame does.

**Why a "+1 frame" fix would have been wrong.** The delay is not a constant: it
is `($400 - |ground_vel|) >> 8` evaluated at the spawn call, where `ground_vel`
is still 0. Modelling the pass reproduces both the value and the phase for any
recording; adding one to a duration reproduces neither.

**Cross-game.** S1/S2 have the same "one `Process_Sprites`/`ObjectsLoad` pass
before the level loop" shape, and the same rule applies to any engine
reconstruction of it.

**Originating commit.** S3K Sonic+Tails Slots bonus segment, frontier
`5 -> 913`, 900 -> 829 errors; see `docs/status/trace-frontier-log.md`,
2026-08-15.

---

## P66 -- Whether a spawned child runs on its spawn frame is decided by its SLOT, and it is worth exactly one frame of every countdown it owns

**Symptom.** An object's timed effect -- a ring award, a drop, a detonation --
lands consistently one frame later (or earlier) than the ROM, with every position,
velocity and animation field byte-identical. In a trace it prints as a lone
counter/score field with nothing else diverging, and the delta stays constant
because the parent re-spawns on a fixed cadence.

**Mechanism.** The main object pass walks slots in ascending index order.
`AllocateObject` (`docs/skdisasm/sonic3k.asm:37951-37954`) scans
`Dynamic_object_RAM` forward from its first slot, so a child can land **either
side** of its parent. Above the parent's slot, the walk has not reached it yet and
the child runs its routine 0 **in the same frame it was created**; below, it has
already been passed and does not run until the next frame. A child whose routine 0
is a countdown therefore expires at `spawn + N - 1` or `spawn + N` purely by slot
position -- `Obj_SlotRing` seeds `$40` to `$1A` (`:99482`) and decrements once per
tick (`subq.w #1,$40(a0) / bne.w Draw_Sprite`, `:35883-35884`), and lands on
spawn+25 because the cage occupies slot 4 while every ring allocates into 5+.

**What to check.** Do not hardcode either answer, and do not infer it from one
fixture: compare the child's allocated slot index against the parent's, using the
engine's own ROM-modelled allocation. `ObjectManager.isSlotAlreadyExecutedThisFrame`
already exists for objects on the normal dispatch; runtimes that tick their objects
themselves must make the same comparison explicitly. The fixture's `slot_dump` aux
gives you the ROM's answer directly -- read it before theorising.

**The trap that makes this expensive.** Getting it wrong is worth one frame, and
one frame is also what a mis-phased frame-counter gate costs. Two such errors of
opposite sign cancel completely in whichever recording happens to start on the
right parity, so the class goes green over both defects and a second fixture on
the other parity shows them **added**. If a spawn-frame-dispatch change moves a
green class by one frame, look for the phase error it was cancelling rather than
reverting.

**Originating commit.** `<pending: S3K slots bonus ring-award cadence>`; see
`docs/status/trace-frontier-log.md`, 2026-08-15.

**Cross-game.** S1's `FindFreeObj` and S2's `FindFreeObj`/`FindNextFreeObj` have
the same lowest-free semantics and the same ascending pass, so the rule is
universal; only the allocator names differ.

---

## P67 -- `Level_frame_counter` is incremented BEFORE the object pass, so a ported gate needs the object-visible value

**Symptom.** An object gated on `btst #n,(Level_frame_counter+1).w` does the right
thing at the right rate but on the wrong parity/phase, so everything it drives is
consistently one frame out.

**Mechanism.** Every ROM main loop does `Wait_VSync` then
`addq.w #1,(Level_frame_counter).w` then `Process_Sprites`
(`docs/skdisasm/sonic3k.asm:10778-10780`, `:63207-63209`; the level and
competition loops have the same shape). Objects running this frame therefore read
the **already-incremented** value, which is also what a recorder sampling per frame
writes into `gameplay_frame_counter`. The engine advances its counter in
`LevelManager.update()`, *after* object execution, so `getFrameCounter()` during an
object update is one below the ROM's. This is why the engine's ported gates read
`getFrameCounter() + 1` -- `LevelManager`:922 passes exactly that into
`ObjectManager.update`, and `CnzBumperObjectInstance`,
`AizFallingLogObjectInstance`, `PointPokeyObjectInstance`,
`Sonic1SpinPlatformObjectInstance` and others follow it.

**What to check.** Any new `Level_frame_counter` gate must read the object-visible
value, and any *local* counter standing in for it is suspect on two counts: it is
seeded at some arbitrary phase, and it does not stall on lag frames the way the ROM
counter does (a lag row repeats the counter while the V-blank count advances).
A free-running `counter++` passed down from a coordinator is the shape to grep for.

**Cross-game.** Identical in S1 and S2 (`Level_frame_counter` / `v_framecount`),
same loop ordering.

**Originating commit.** `<pending: S3K slots bonus ring-award cadence>`.

---

## P68 -- an early `rts` inside a ROM routine also skips that routine's TAIL, including a tail the engine hosts in another class

**Symptom.** One frame near a state change does the right thing for position or
velocity but *also* performs an interaction the ROM did not, so a re-arm, a pickup
or a trigger fires exactly one frame early and everything after it is phase-shifted
by one step.

**Mechanism.** A ROM routine's terminating `bsr`/`jsr` is not a separate pass: it is
the last thing the routine does, and **every** earlier `rts` or `bra locret_*`
suppresses it. `sub_9580` (`docs/skdisasm/sonic3k.asm:11950-12116`) is the worked
case. Its bumper different-cell unlock, `loc_96CE`, is
`move.w d2,(Special_stage_velocity).w / rts` (`:12037-12039`) -- an `rts`, where its
same-cell siblings `loc_96F2`/`loc_96F8` `bra` into the shared tail at `loc_96FA`.
So that frame skips the position update *and* `bsr.s sub_972E` (`:12078`), the cell
check. The player neither moves nor interacts, which is precisely what lets the ROM
re-arm on the same bumper one frame later, from the far side of the sphere. Two
other exits do the same: the fade rotation's `rts` (`:11921-11922`) and the mid-turn
`bne.w locret_972C` (`:11949`).

**What to check.** When the engine splits a ROM routine across classes -- a "player"
object holding the movement and a "manager" holding the routine's tail call -- the
manager's gate reproduces only the tail's *own* conditions
(`tst.b jumping / bmi`, `tst.b clear_routine / bne`) and silently loses every
earlier exit. Enumerate the routine's `rts` / `bra locret_*` sites and have the
first half report whether execution reached the tail, rather than re-deriving each
exit's condition at the call site. A gate that returns `null`/`false` to mean "skip
the position update" is the tell: the same exit almost certainly skips more.

**Cross-game.** The shape is universal wherever a routine ends in a `bsr` to its
collision/interaction helper; S1's `Sonic_Loops`-style tails and S2's
`SSPlayer_*` movement routines have the same structure.

**Originating commit.** `<pending: S3K special-stage bumper cell-check skip>`;
`TestS3kSonicTailsSs7SpecialStageTraceReplay` 26 errors -> green,
`…Ss3…` 113 -> 45. See `docs/status/trace-frontier-log.md`, 2026-08-16.

---

## P69 -- modelling `object_control` with the engine's CONTROL LOCK freezes the recorded `Ctrl_1_logical` word the sidekick follows

**Symptom.** A CPU sidekick reacts to the leader's button press exactly one frame
late (or not at all) while the leader is being held by an object. The report shows
a one-frame `tails_cpu_ctrl2_held` / `tails_cpu_ctrl2_pressed` divergence with a
long tail of `tails_x/y/x_speed/y_speed/rolling/status_byte` errors behind it, and
it is tempting to read that as a follow-delay phase bug.

**Mechanism.** `Ctrl_1_locked` and `object_control` are different bytes with
different effects. `Obj01_Control` copies `Ctrl_1 -> Ctrl_1_logical` and only *then*
tests `btst #0,object_control(a0)` (`docs/skdisasm/sonic3k.asm:22004-22009`), so an
object-controlled player still refreshes the logical pad word every frame, and
`Sonic_RecordPos` (`:22132`) writes that live word into `Stat_table`. The sidekick
reads it back 16 entries later at `Pos_table_index - $44`
(`loc_13DA6`/`loc_13DD0`, `:26682-26700`). `Ctrl_1_locked`, by contrast, makes the
engine's ROM-faithful short-circuit in `AbstractPlayableSprite.setLogicalInputState`
skip the copy, so the recorded word freezes at whatever it held when the lock was
set -- and 16 frames later the sidekick replays a word that never happened.

**What to check.** When an object holds a player, port the exact byte the ROM
writes. `sub_4A428`'s Pachinko magnet-orb capture (`:97086-97097`) writes only
`move.b #1,object_control(a1)`; its release tail (`:97024-97042`) clears
`object_control` bits 0-1. Neither touches `Ctrl_*_locked`, so neither may call
`setControlLocked`. Movement suppression is already carried by
`ObjectControlState`; reaching for the control lock as well is what breaks the
follow replay. The tell is a leader history entry whose value matches **no** BK2
row in the window -- a latch, not a lag.

**Cross-game.** S2 `Obj01_Control` has the same ordering (`s2.asm:36222-36224`),
and the S2 sidekick reads the same delayed `Stat_table`, so any S2 object capture
modelled with a control lock has the identical defect.

**Originating commit.** `<pending: S3K Pachinko magnet-orb control-lock removal>`;
`TestS3kSonicTailsPachinko3BonusTraceReplay` 41 errors -> 22,
`…PachinkoBonus…` 2280 -> 2166, `…Pachinko2Bonus…` 2120 -> 1969. See
`docs/status/trace-frontier-log.md`, 2026-08-16.

**Second instance, same stage, different object.** `Obj_PachinkoEnergyTrap`'s
`sub_49FE4` (`:96640-96678`) writes only `move.w y_pos(a0),y_pos(a1)`,
`move.b #$81,object_control(a1)` and `bset #Status_InAir,status(a1)`. The engine
also called `setControlLocked(true)`, zeroed `x_vel`/`y_vel`/`ground_vel`, cleared
the on-object bit, and wrote Y through the sub-pixel-resetting setter. Note the
generalisation: **the invented writes travel in a pack**, and the velocity clears
are as damaging as the lock — a zeroed `ground_vel` also changes the rolling
animation's frame duration, which surfaces as a `player_mapping_frame` oscillation
that looks like a separate animation defect. `TestS3kSonicTailsPachinko3BonusTraceReplay`
22 -> green.

## P70 -- an object's per-player subroutine is called once per player, and the
main-player-only part is only the tail after `cmpa.w #Player_1,a1`

**Symptom.** A `tails_*` field diverges at the object's own coordinate (for example
`tails_y` expected exactly the object's `y_pos`) while the equivalent `player_*`
field is correct, and the object's engine class takes a single `PlayableEntity`.

**Mechanism.** The S3K idiom is a main routine that does
`bsr sub_X / lea (Player_2).w,a1 / bsr sub_X`, with the subroutine branching on
`cmpa.w #Player_1,a1` only for the *global* consequences. `Obj_PachinkoEnergyTrap`
`loc_49FD6` (`docs/skdisasm/sonic3k.asm:96685-96688`) is the clean example: both
players are snapped to the beam and given `object_control = $81`, and only the rise
latch, the exit countdown and the level restart are gated on Player 1
(`:96665-96677`). `Obj_PachinkoMagnetOrb` `loc_4A408` (`:96943-96949`) has the same
shape with no Player-1 gate at all.

**What to check.** Port the subroutine, then run it over
`services().playerQuery().playersFor(MAIN_PLUS_ENGINE_SIDEKICKS_AS_NATIVE_P2_EXTENDED)`
rather than over the single `update()` participant, and pass down an
`isMainPlayer` flag for the tail. Check at the same time whether the ROM has a
capture *latch*: `sub_49FE4` has none — a player outside the band returns at
`locret_4A078` with nothing written — so an engine `capturedPlayer` field that
keeps applying the capture is a second invention.

**Originating commit.** `<pending: S3K Pachinko energy-trap capture port>`;
`TestS3kSonicTailsPachinko2BonusTraceReplay` first error frame 137 -> 242,
1725 -> 1605 errors; `…PachinkoBonus…` 1743 -> 1698.

## P71 -- state the ROM re-establishes on the LEVEL SPAWN, restored by the engine only on the way back out

**Symptom.** A gameplay effect that depends on a persistent player power-up simply
never happens inside a bonus/special sub-level: rings are not attracted, a fire dash
does not fire, a bubble bounce does not bounce. The trace symptom is usually a
`rings` off-by-one many frames after the real event, because the missing effect only
becomes observable when a scoring branch runs.

**Mechanism.** S3K stores the player's elemental shield across a level reload in
`Saved_status_secondary` / `Saved2_status_secondary`, and re-gives it in
`SpawnLevelMainSprites_SpawnPowerup` (`docs/skdisasm/sonic3k.asm:8296-8322`), which
runs on EVERY level spawn. The bonus zones are not exceptions to it -- they have
their own explicit arms into the restore (`cmpi.b #$13,(Current_zone).w / beq
loc_69E0`, and the same for `#$14`, :8312-8315), so the shield is live for the
DURATION of the bonus stage. The engine had captured the value at entry and consumed
it only when returning to the level, which reads as a plausible "save and restore"
pair and is half the ROM's behaviour.

**What to check.** When the engine models a ROM `Saved_*` variable, find every ROM
READER of it, not just the one that matches the engine's save/restore intuition. A
value written on the way in and read on the way out is the shape you expect; a value
written on the way in and read by the *destination's own spawn code* is the shape
that gets missed. Here `loc_2D4CA` (:61965-61970) writes both saved slots, the
bonus spawn consumes `Saved_status_secondary` (clearing it), and the return-to-level
spawn consumes `Saved2_status_secondary` -- two readers, two restores.

**Cross-game.** S1/S2 have no elemental shields, but the pattern -- a destination
level spawn re-establishing state the engine only restores on the return trip -- is
game-agnostic.

**Originating commit.** `<pending: S3K bonus-stage entry shield restore>`;
`TestS3kSonicTailsPachinkoBonusTraceReplay` 1698 errors -> 1692, first error frame
122 `rings` -> 180. See `docs/status/trace-frontier-log.md`, 2026-08-16.

## P72 -- objects placed before `LevelLoop` have already run once when the first frame is recorded

**Symptom.** An object-owned countdown fires exactly one gameplay pass late, for the
object's whole life, with everything else in the level aligned. If the object writes a
player field the fix looks like a one-pixel physics drift; it is not physics at all.
The classic tell is a trace error whose expected/actual differ by the object's own
per-frame step (1 for a `subq.w #1,y_pos`), starting at the exact frame the countdown
constant predicts.

**Mechanism.** S3K's level-init path runs a full object pass BEFORE the main loop
exists. After `SpawnLevelMainSprites` (`docs/skdisasm/sonic3k.asm:7881`) it calls
`Load_Sprites`, `Load_Rings`, `Draw_LRZ_Special_Rock_Sprites` and then
`Process_Sprites` once (`:7853`), and only afterwards does `LevelLoop` (`:7885`) begin
`addq.w #1,(Level_frame_counter).w` / `Process_Sprites` (`:7889`, `:7894`). So every
object placed by `SpawnLevelMainSprites` executes once at `Level_frame_counter == 0`,
before any recorded row. An object whose Init falls through into its main body with no
`rts` -- `Obj_PachinkoEnergyTrap` does `move.l #loc_49F5C,(a0)` and drops straight into
`loc_49F5C` (`:96602-96612`) -- burns a countdown tick on that pass too.

**What to check.** For any object placed at level init rather than by the layout
cursor, ask whether the engine gave it the pre-`LevelLoop` pass. A bootstrap that
"reconstructs the state after the setup pass" and then discards the pending pass
authority reconstructs the *placement* but not the *execution*, and the object starts
one pass behind. Do NOT close the gap by initialising the counter one lower: run the
represented pass for the object, or the value desyncs the first recording whose
countdown you did not measure.

**How to prove it without the engine.** The ROM counter, not the row index, is the
invariant. Find the row where the behaviour first appears in two different fixtures and
compare `gameplay_frame_counter`, not `frame`: for the Pachinko trap both fixtures step
`y_pos` first where the counter reads `0x00F0` (= `4*60`, the ROM's `move.b #4*60,$25(a0)`
at `0x49F4C`: `117C 00F0 0025`), at row 240 in one and row 242 in the other. Two
fixtures agreeing on the ROM counter and disagreeing on the row index is a derivation;
one fixture's row index is a fit.

**Cross-game.** S1 and S2 declare `InitialProcessSpritesLifecycle.NONE` -- they have no
equivalent pre-loop pass -- so this is S3K-scoped. The general lesson (an object placed
outside the main loop may have executed before frame 0) is not.

**Originating commit.** `<pending: Pachinko trap represented setup pass>`;
`TestS3kSonicTailsPachinko2BonusTraceReplay` 1605 errors -> 1418, first error frame 242
`tails_y` -> 469 `x_speed`. See `docs/status/trace-frontier-log.md`, 2026-08-16.

---

## P73 -- the on-object balance width is `width_pixels`, not the solid half-width and not the engine default

**Symptom.** A rider stands still on a solid object and the trace reports a
one-frame `animation_id` `0x0005` vs `0x0006` (plus its `mapping_frame`), which
self-heals immediately and looks like a transient worth ignoring. It is a real
object defect, and while it stands it MASKS every later frontier in the class,
because the comparator reports the lowest failing frame.

**Root cause.** When ground velocity reaches zero the ROM sets the standing
animation `#5` and then, if `Status_OnObj` is set, runs the balance test against
the interacting object's OWN `width_pixels(a1)` byte:

```
        move.b  width_pixels(a1),d1
        move.w  d1,d2
        add.w   d2,d2
        subq.w  #4,d2            ; Sonic: subq.w #2,d2
        add.w   x_pos(a0),d1
        sub.w   x_pos(a1),d1
        cmpi.w  #4,d1            ; Sonic: cmpi.w #2,d1
        blt.s   <balance left>
        cmp.w   d2,d1
        bge.s   <balance right>  ; else fall through, anim stays 5
```

Sonic's copy is `Sonic_Move` (`docs/skdisasm/sonic3k.asm:22495-22508`); Tails' is
`Tails_InputAcceleration_Path` (`:27820-27831`) with the shift of 4 rather than 2.
`width_pixels` comes from the object's `SetUp_ObjAttributes*` data block
(field order at `:176907-176912`) and is **independent of the `d1` the object
passes to `SolidObject*`**. The two genuinely differ: `Obj_ICZSegmentColumn`'s
segment has `width_pixels = $20` (`word_8ACEE`, `:188863-188864`; ROM image
`0x8ACEE: 02 80 20 10 0A 00`) while `sub_8AC70` passes `moveq #$2B,d1` to
`SolidObjectFull` (`:188811-188815`).

**Why it bites.** `AbstractObjectInstance.getBalanceWidthPixels()` defaults to the
top-solid `SolidObjectParams.halfWidth()`, or to `getOnScreenHalfWidth()`'s generic
16 for everything else. A full-solid object therefore silently balances on a 16px
half-width. With the ICZ column, `d1 = 16 + 14 = 30` against `d2 = 28` reads as
"past the right edge" where the ROM's `d1 = 32 + 14 = 46` against `d2 = 60` is
comfortably mid-platform.

**What to check.** For every rideable object, read the `width_pixels` byte out of
its attribute block (verify it in the ROM image -- it is one byte at a known
address) and override `getBalanceWidthPixels()` whenever it differs from whatever
the default would return. Do not reuse the solid `d1`, the top-landing half-width,
or the rendered footprint; all three are separate ROM quantities.

**Cross-game.** S1 `obActWid` (`docs/s1disasm/_incObj/01 Sonic.asm:340-351`) and
S2 (`s2.asm:36259-36271`) use the same byte for the same test, so the habit is
universal; only the edge margin differs per game and per character.

**Originating commit.** `<pending: ICZ segment-column balance width>`;
`TestS3kSonicTailsIczSegmentTraceReplay` 2862 errors -> 2860, first error frame
1983 `tails_animation_id` -> 2336 `player_animation_id` (the giant-ring emerald
boundary of known-discrepancies section 21). See
`docs/status/trace-frontier-log.md`, 2026-08-17.

---

## P74 -- a `subq #1 / bpl` countdown waits N+1 frames, and the branch that ARMS it does not publish

**Symptom.** An animation-driven layout/collision byte settles on its resting value
exactly one frame before the ROM does, thousands of frames into a stage, and the only
compared field that notices is whatever that byte gates -- here a `routine` bump.
Every earlier contact looks fine because the phase error only matters at a knife
edge.

**Mechanism, two halves, and they compound.**

*The countdown.* The 68000 idiom is pre-decrement and test-for-negative:

```
        subq.b  #1,2(a0)
        bpl.s   (return)        ; 0 is non-negative, so the reload of N buys
        move.b  #N,2(a0)        ; N waiting passes, then the (N+1)th steps
```

A reload of `#1` therefore steps every **2** passes, `#5` every **6**, `#7` every
**8**. An engine `if (--timer > 0) return; timer = N;` steps every **N**, so
transcribing the ROM's literal reload gives a period one short -- and "fixing" that
by storing `N+1` in the constant hides the real convention and leaves the constant
looking like a fitted number.

*The arming pass.* In S3K's slot machine the branch that claims a transient
animation slot (`loc_4BF30`, `sonic3k.asm:99329-99346`, and its ring/bumper/spike
siblings) writes only the type, the target byte's pointer and the restore id. It
does **not** publish the first animation frame. A slot released with
`clr.l (a0) / clr.l 4(a0)` (`:98511-98512`) starts with countdown 0, so the first
`sub_4B592` pass falls straight through and publishes frame 0 -- later the same game
frame, from `Slots_RenderLayout` (`:98159-98161`). Publishing frame 0 eagerly at
creation AND letting that frame's pass decrement the countdown spends the creation
pass twice, so every subsequent step and the terminating restore land one frame
early.

**What to check.** Model the idiom, not the period: initialise the countdown to 0,
`if (--timer >= 0) return;`, then reload with the ROM's own literal. Keep the arming
branch write-free unless the listing shows a store. And read the terminator: all four
handlers (`loc_4B5C2`/`loc_4B5F2`/`loc_4B65A`/`loc_4B626`, `:98420-98513`) publish a
table entry of `0` and only then write the resting id, so the restore costs one
further step beyond the last visible frame.

**Cross-game.** `subq/bpl` countdowns are everywhere in all three disassemblies; the
period-vs-reload trap applies to every one of them.

**Originating commit.** `<pending: slot transient-animation countdown>`;
`TestS3kSlotsBonusTraceReplay$SonicAndTails$Segment1` frame 5106
`routine 0x0002 vs 0x0004` -> GREEN, 5259 rows compared.

---

## `clr.b spin_dash_flag` is a BYTE write, and the engine splits that byte across three flags

**Symptom.** A player or sidekick that once passed through a spin tube, flipper or dash
trigger never decelerates again while rolling. Ground velocity is changed only by slope
gravity: it climbs on a slope and then sits perfectly flat on level ground, where the ROM
loses a few units per frame. The reported field is usually `x_sub` or `x` — a sub-pixel or
one-pixel drift — because those cross an integer boundary first, but `x_speed` and
`g_speed` diverge on the *same* frame and are the real origin.

**The ROM shape.** `spin_dash_flag` is one byte with several meanings: bit 0 is pinball
mode, bit 7 is the speed lock, and a nonzero value also marks a spindash charge.
`Obj_AutoSpin` writes `$01` or `$81` to it; the roll routines then test it at their own
entry and skip their whole body when bit 7 is set:

```
Tails_RollSpeed:
        ...
        tst.b   spin_dash_flag(a0)
        bmi.w   loc_14DF0          ; skip input, friction AND deceleration
```

(`docs/skdisasm/sonic3k.asm:28220-28221`; `Sonic_RollSpeed` at `:22935-22936` is identical.)
Every ROM site that releases the player writes the whole byte — `move.b #0,spin_dash_flag(a1)`
or `clr.b spin_dash_flag(a1)` — so all three meanings clear together.

**What to check.** The engine represents that one byte as `pinballMode`,
`pinballSpeedLock` and `spindash`. **Any port of a `clr.b`/`move.b #0` to `spin_dash_flag`
must clear all three.** Clearing a subset leaves a latch that no later code will remove,
and the symptom appears thousands of frames later in a completely different object's
neighbourhood — the AIZ ride vine's grab (`AIZRideVineHandle_CheckGrab`,
`docs/skdisasm/sonic3k.asm:46783`) cleared only the charge, and a lock set by a spin tube
~3,100 rows earlier survived to the end of the level.

**How to find it fast.** Put a stack probe on the *setter* and count transitions across the
whole segment. One `-> true` and no `-> false` in four thousand rows is conclusive on its
own, and takes one run. Do not start from the reported field: check whether `x_speed` and
`g_speed` diverge on the same frame, and if they do, the sub-pixel is downstream.

**Do not assume the constant is wrong.** The engine's rolling friction here was already
exactly right (`getRunAccel() / 2`, matching `Acceleration_P2 asr #1`). Instrument the
branch before touching a value — the defect was that a correct computation was being
skipped, and any "correction" to the friction number would have been a fitted model.

**Known remaining sites (audit, unverified).** `ForcedSpinObjectInstance` (S2),
`MGZDashTriggerObjectInstance` and `CnzCannonInstance` clear pinball mode and the charge
but not the bit-7 lock. Check each against its own ROM write before changing it.

**Originating commit.** AIZ ride-vine grab clears the full byte; S3K complete-emeralds
chain segment 6 `1,955 -> 0` errors (segment green).

---

## A grab-and-hold object drops a rider whose `render_flags` bit 7 is clear

**Symptom.** A player or CPU sidekick is captured by a grab object (vine handle, grapple,
pulley, parachute) and never gets off. The recorded row shows the ROM's rider frozen where
it was, `x_vel`/`y_vel` zero, and `y_vel` then accumulating the ordinary `0x38` gravity step
per frame while `x_pos` does not move at all — a plain resumption of normal physics from a
standstill — while the engine keeps writing the object's hold position and hold mapping
frame. Because the object's frame table keeps running, the *animation* and *mapping_frame*
divergences look like an animation defect rather than a lifetime one.

**The ROM shape.** These objects test the held player's render flag at their own entry,
*before* the routine check and *before* they read the buttons:

```
        tst.b   (a2)                    ; grab byte
        beq.w   ..._CheckGrab
        bmi.w   ..._ForcedRelease
        tst.b   render_flags(a1)
        bpl.w   ..._ReleasePlayer       ; rider not drawn last frame -> drop it
        cmpi.b  #4,routine(a1)
        bhs.w   ..._ReleasePlayer
```

`AIZRideVineHandle_ProcessPlayer` (`docs/skdisasm/sonic3k.asm:46526-46536`) and
`sub_266B0` (LBZ ride grapple) are the same routine shape. Bit 7 is written by the
*preceding* display pass, so the drop lands on the handle's next pass — natural one-frame
visibility, not a latency to model.

**The release target is the quiet one.** `AIZRideVineHandle_ReleasePlayer`
(`docs/skdisasm/sonic3k.asm:46588-46592`) is
`clr.b object_control(a1) / clr.b (a2) / move.b #$3C,2(a2) / rts`. It sits two lines below
`AIZRideVineHandle_ForcedRelease`, which *does* write `x_vel=$300`, `y_vel=$200` and
`Status_InAir` — reaching for the wrong one gives the rider a launch the ROM never
performs. The off-screen release writes no velocity, no status and no animation.

**What to check.** For any object that holds a player under `object_control`, enumerate
*every* branch out of its hold routine, not just the ones the player can trigger. The
engine had the forced eject, the hurt/dead release (standing in for `routine >= 4`) and the
jump release, and was missing only the render-flag one — invisible until a route carried a
CPU sidekick off the top of the screen while held. Use the existing playable-sprite
contract `hasRenderFlagOnScreenState()` / `isRenderFlagOnScreen()`; do not invent a
visibility test.

**Corollary — check the sibling.** `LbzRideGrappleInstance.updateHeldPlayer` already
modelled this exact predicate, with the same helper and the same ROM idiom, while
`AizVineHandleLogic` did not. When a grab object is missing a release branch, diff it
against every other grab object in the tree before deriving the branch from scratch.

**Originating commit.** AIZ giant ride vine off-screen release; S3K complete-emeralds chain
segment 6 `7,434 -> 1,955` errors, frontier f3339 -> f3887.

---

## The touch pass sets a flag; the object's OWN pass performs the reaction

**Symptom.** A ROM-correct knockback/reward is computed with the right magnitude and
angle, on the right frame, and the recorded row still shows a different value -- usually
one written by a *different* object. The engine's value is often the suspiciously round
one, because the overwriting object writes whole-pixel deltas.

**The ROM shape.** A `$C0`-category object's `Touch_Response` entry does nothing but set
`collision_property(a0)`. The reaction runs later, from the object's own SST slot pass.
`Obj_PachinkoItemOrb`'s converted reward is the canonical example: `loc_4A312`
(`sonic3k.asm:96889-96891`) and `loc_4A34C` (`:96866-96869`) both open with
`tst.b collision_property(a0) / bsr sub_4A362`, and `sub_4A362`/`sub_4A384`
(`:96874-96916`) then dispatch through `loc_61100`. `Obj_Bumper`'s pachinko branch
(`loc_32EF0`, `:68906-68908`) and the gumball items have the identical shape.

**Why the phase is load-bearing.** The engine's touch pass runs at the player's slot,
ahead of every object. Dispatching the reaction there puts it *before* every object that
executes after the player -- so any of them that writes the same player field wins. At
Pachinko `pachinko_2` row 469 the reward orb's `sub_61176` push (`muls.w #-$700`,
`:127882-127887`) is immediately overwritten by `Obj_PachinkoMagnetOrb`'s attraction step
(`loc_4A464`, `:96975-96986`, `sub.w x_pos(a1),d1 / asl.w #8,d1 / neg.w d1`). In ROM the
magnet is a LOWER slot (17 vs 25), so the push lands last and survives. Latch the touch
and dispatch from `update()`, at the ROM's position within the routine -- for `loc_4A34C`
that is *before* `MoveSprite2`.

**The tell in the fixture.** Every row written by an attraction/position-copy step has a
velocity that is an exact multiple of `0x100`, because the write is `delta << 8`. The one
row that is not is the row some other object wrote. Sorting the CSV that way names the
writer before any engine reasoning starts.

**Related, same routine.** `sub_4A384`'s `move.l #Delete_Current_Sprite,(a0)` (`:96888`)
is UNCONDITIONAL and its callers never inspect `d2`, so even the subtype-4 push deletes
the Pachinko orb -- unlike the gumball-machine path `loc_60F28`, whose delete is skipped
on `d2 = 0`. Reusing the gumball dispatch wholesale leaves a collected orb alive and
touch-eligible forever. Two adjacent ROM paths through one dispatch table can disagree
about deletion; read both callers, not just the table.

**Originating commit.** `<pending: Pachinko reward dispatch phase>`. Measured neutral on
the target class (the bonus-stage slot occupancy still orders the magnet after the reward
in the engine -- see `docs/status/trace-frontier-log.md`, 2026-08-16), and neutral across
`-Ptrace-replay` (29 red), `-Ptrace-replay-r7` (32 red) and the default sweep.

## S3K has no opt-in "remember" flag -- every layout entry is respawn-tracked, and `Delete_Current_Sprite` latches it forever

S1 and S2 make destruction persistence opt-in per layout entry (S1: bit 7 of the object-id
byte; S2: bit 15 of the layout Y word). **S3K does not.** `Load_Sprites` gives every
six-byte entry its own `Object_respawn_table` byte, unconditionally `bset #7,(a3)` on load
and unconditionally stores the address in `respawn_addr(a1)`
(`docs/skdisasm/sonic3k.asm:37785-37806`; the sibling loaders at `:37804`, `:37847`,
`:37892` do the same). Bit 15 of the S3K Y word is not a remember flag at all -- the
loader masks position with `d5 = $FFF` and takes render flags from bits 14/13 only
(`rol.w #3,d2 / andi.w #3,d2`).

Only the `Go_Delete_SpriteSlotted` family clears the bit again (`bclr #7,(a2)`,
`:179056-179061`), and that is the *alive-goes-offscreen* path. An object that ends
through plain `Delete_Current_Sprite` -- a rock smashed by the player
(`AIZLRZEMZRock_BreakFromTop` -> `AIZLRZEMZRock_Delete`, `:44022-44057`), a badnik that
became an explosion -- leaves bit 7 set and **never reloads for the rest of the level**.

Two consequences when implementing an S3K object:

- Do not gate persistence on the shared parser's `respawnTracked` flag; for S3K it is
  reading a bit the ROM ignores. The engine's S3K model is the placement controller's
  permanent-destroy latch, not the S1/S2 `remembered` set.
- The latch has to survive a giant-ring special-stage round trip. That entry sets
  `Respawn_table_keep = 1` (`:128409-128412`), which makes the reload skip the table wipe
  at `:37429-37438`, so the table is already populated when `Load_Sprites` first scans the
  entry window. Anything that re-establishes the state *after* the entry-window scan is
  one scan too late.

The same keep byte also covers `Ring_status_table`. Starpost bonus entry
`loc_2D4CA` sets it before `Clear_SpriteRingMem` commits ring consumption
(`sonic3k.asm:61954-61966,37983-38013`); Gumball `loc_61076` restores the origin
without clearing it (`:127803-127814`). `sub_EB1A` skips the ring-table wipe
when keep is set (`:18599-18616`), independently of the saved starpost index.
Carrying only object bits or restoring the HUD count loses collected placements.

Preserve both tables in the existing immutable respawn token. Object-window
initialization can consume that token before ring initialization; the existing
retained token for the later camera resnap must remain readable through InitRings.
Apply ring bits immediately after reset and before touch/draw, without consuming
the camera token or introducing another sticky keep flag. Keep the legacy giant-
ring fallback and ordinary/death clearing independent. An empty capture restores
nothing; a missing canonical placement must not masquerade as an uncollected bit.

R88/R90 independently test natural input-driven acquisition before a public bonus
request, saved return and final retained-bit assertion, plus a fresh-session
ordinary reload that clears the bit. No cross-load snapshot, teleport, direct
collection call, HUD-only oracle or current-route pickup attribution is involved.
See the existing S3K completion Plan's R87-R90 evidence and bounded qualification.

**Originating commit.** `<pending: S3K destroy-latch round trip>` -- AIZ1's rock at
`(0x1D00, 0x04A9)`, smashed before the segment-0 giant ring, came back intact on the
segment-2 return and blocked Sonic at `x = 0x1CDD` from frame 94. Chain frontier
80379 errors @ f94 -> 74575 @ f384.

## A routine that reads its own standing bits at entry has one dispatch of trigger latency

`Obj_CollapsingPlatform`'s trigger looks like "start the countdown when a player stands on
me", and porting it that way collapses the platform one frame early -- because the ROM does
not read the standing bits at contact time. `loc_20594` (`docs/skdisasm/sonic3k.asm:44859`)
tests `$3A`, and only if it is already set does it touch the `$38` countdown. It then falls
through to `loc_205A6` (`:44826-44830`), which reads `status(a0) & standing_mask` and sets
`$3A` -- **before** reaching `sub_205B6` (`:44835`), whose `SolidObjectTopSloped2` is the
thing that writes those bits.

So the read at the top of dispatch N observes what dispatch N-1's solid helper wrote. The
landing dispatch sets nothing; the next dispatch sets `$3A` and does not decrement; the one
after that is the first decrement. Fragments land on `landing + 9`, not `landing + 8`.

Generalise the shape, not the object: **whenever a routine both reads a field at entry and
writes it via a later sub-call in the same dispatch, the read is one dispatch stale, and a
port that reacts inside the contact callback loses that latency.** The engine's
`update()`-then-solid-pass split already mirrors the routine-body-then-`sub_205B6` order, so
the fix is to let the callback set only the flag and let the next `update()` act on it --
never a counter tweaked by one.

Watch for the compensations such an early trigger accretes downstream. This one had grown
three: a one-frame deferral of the CreateFragments slope skip, a `+1` on the post-collapse
solid-stay timer, and a saved-standing-bit escape hatch letting P1 re-acquire during the
deferral. Each was individually plausible and each was absorbing the same frame. Removing
the trigger defect alone made segment 4 of the S3K chain **worse** (292 -> 50,060 errors);
the pair, plus the timer, restored 292 exactly. Two wrongs that cancel come out together.

**Originating commit.** `<pending: S3K collapsing-platform trigger latency>` -- AIZ act 2
(`aiz_4`, chain segment 6), where the ROM seats Tails on the platform at frame 118 on the
dispatch the engine had already fragmented. Frontier f118 `sidekick_y` -> f150.

## A player rides exactly one object, and re-seating clears the previous object's standing bit

`RideObject_SetRide` (`docs/skdisasm/sonic3k.asm:42067-42086`) is the tail every top-solid
landing goes through, and it opens by *un-seating* the player from whatever they were on:

```
RideObject_SetRide:
        btst    #Status_OnObj,status(a1)
        beq.s   loc_1E4A0
        movea.w interact(a1),a3
        bclr    d6,status(a3)          ; clear the PREVIOUS object's standing bit
loc_1E4A0:
        move.w  a0,interact(a1)
        ...
        bset    d6,status(a0)          ; set THIS object's standing bit
```

So an object's own standing bit is not private state it can rely on across frames. Any
other solid object that seats the same character clears it. And because objects run in slot
order, **the lower-slot object wins the read the higher-slot object depends on**: where two
solids overlap one character, the lower slot clears the higher slot's bit every frame,
before the higher slot's routine gets to read it.

Measured instance: AIZ act 2 has two collapsing platforms whose spans overlap Tails. Slot 05
has already fragmented and sits in `loc_205DE`, which still calls `SolidObjectTopSloped2`;
slot 08 is intact. Per frame, slot 05 clears slot 08's bit and slot 08 re-sets it. A
V-blank sample therefore shows slot 08's bit **set** for 35 straight frames while slot 08's
own `loc_20594` reads it **clear** on every one of those entries, so its `$3A` trigger never
latches and its `$38` countdown never starts. Slot 08 fragments 35 dispatches after Tails
lands; nineteen P1 landings elsewhere in the corpus fragment after 9.

Two things to take from it when implementing any S3K object that reads its own standing bit:

- **Do not model the standing bit as per-object state the object controls.** It is one
  shared "who is this character riding" relation, and the object's bit is a projection of
  it. An engine that gives each object an independent flag will latch triggers the ROM never
  latches — and the symptom appears in the *other* object, frames later.
- **A V-blank-sampled fixture cannot see this.** The recorder samples after every object has
  run, so it records the last writer's value. Only a routine-entry read shows what the
  object's own code saw. When a recorded bit and an object's behaviour disagree, suspect
  intra-frame ordering before suspecting the object.

**Originating commit.** `<pending: S3K single-rider standing-bit invariant>` — S3K
complete-emeralds chain segment 6, frame 150. See `docs/status/trace-frontier-log.md`,
2026-08-20, for the PC-execute and write-hook probe output naming both writers.

### Follow-up: the engine had every piece of state right and still got it wrong

Worth reading with the entry above, because the fix was not where any of it pointed. Three
plausible engine defects were proposed and each was refuted by a probe: that the engine
stopped re-claiming the rider (it does re-claim, every frame, in slot order); that it never
cleared the previous object's bit (it does, twice per frame); that it batched all object
updates before all solid passes (the interleaving is already ROM-correct).

The defect was that the object's own trigger was a **sticky flag set from the contact
callback** rather than a **fresh read at dispatch entry**. `loc_205A6` re-reads
`status(a0) & standing_mask` every dispatch; a latch taken when the contact happens can
never observe a clear that arrives afterwards.

**So when porting any ROM routine that reads a field at its own entry, port the READ, not
the event that last wrote the field.** They differ exactly when something else writes
between the two, which is precisely the case the trace catches and code review does not.

## The standing bit selects the surface formula, not just the trigger — and the two differ by a pixel

A sloped solid seats a player through one of two routines, and **which one runs depends on
the object's own standing bit**, the same bit any other solid can clear out from under it
(see the single-rider entry above):

| path | routine | formula |
|---|---|---|
| fresh landing | `RideObject_SetRide` / `loc_1E45A` (`docs/skdisasm/sonic3k.asm:42044-42059`) | `surface - y_radius - 1` |
| continued ride | `SolidObjSloped2` / `loc_1E260` (`:41744-41752`) | `surface - y_radius` |

The fresh-landing formula looks relative but is not: `d0 = surface - (y_pos(a1) + y_radius
+ 4)` then `d2 = y_pos(a1) + d0 + 3`, so `y_pos(a1)` cancels and it resolves to
`surface - y_radius - 1`. The continued-ride path writes `y_pos(a0) - slope[d0] - y_radius`.
**They are one pixel apart, permanently.**

The consequence is easy to miss and hard to debug: a player standing still on an unchanging
slope can move one pixel purely because the object *re-landed* them instead of *carrying*
them, or vice versa. Measured instance: two overlapping AIZ collapsing platforms, where the
lower slot clears the higher slot's bit every frame, so the higher slot re-lands the sidekick
fresh every frame; the moment the lower one stops being solid the bit survives, the seat
becomes a continued ride, and the sidekick drops a pixel with nothing else having changed.

When porting a solid object, therefore:

- **Route the two formulas on the object's standing bit as the ROM does**, not on an engine
  "who is riding what" record. Those agree only while nothing else touches the bit.
- **A one-pixel `y` on a stationary player is a routing symptom**, not a rounding one. Check
  which of the two routines wrote the value before touching any arithmetic. A write hook on
  the player's `y_pos` logging PC and `a0` names it immediately — same writer, different PC.

**Originating commit.** `<pending: S3K f167 handover>` — see `docs/status/trace-frontier-log.md`,
2026-08-20, for the PC evidence and the unresolved engine-routing contradiction.

## A per-player release must not withdraw the other player's solid pass from the same dispatch

ROM object routines that release a rider do it **after** the dispatch's solid pass, and the
solid pass covers both players in one call. `loc_205DE` (`docs/skdisasm/sonic3k.asm:44890-44899`)
is the canonical shape:

```
loc_205DE:
        bsr.w   sub_205B6          ; SolidObjectTopSloped2 -- BOTH players seated here
        subq.b  #1,$38(a0)
        bne.s   locret_2061E
        move.l  #loc_20620,(a0)    ; object stops being solid from the NEXT dispatch
        lea     (Player_1).w,a1
        moveq   #p1_standing_bit,d6
        bsr.s   sub_205FC          ; release P1
        lea     (Player_2).w,a1
        moveq   #p2_standing_bit,d6
                                   ; falls through: release P2
```

The engine splits that one pass into a **per-player** solid callback. So an engine object
that flips its own "no longer solid" state inside Player 1's release callback silently
withdraws the pass Player 2 was entitled to on the same dispatch — the ROM had already
seated them before the release was even considered.

The symptom is not a missing collision. It is the *next* object in the batch taking a
different path: the player it should have re-landed becomes a continued ride instead (see
the standing-bit/formula entry above), and the sidekick moves one pixel a frame early. Nothing
looks broken at the release site; the damage shows up in a different object.

When porting any ROM routine of this shape:

- **Keep the whole dispatch solid.** Mark the release dispatch with a flag set when the
  release fires and cleared at the top of the next `update()`, and report solid while it is
  set. The ROM's guarantee is per-*dispatch*, not per-*player*.
- **Do not gate that on "was already riding".** `sub_205B6` is unconditional; a rider record
  the engine happens not to hold is not a ROM predicate.
- **Check the release's own guard mirrors `sub_205FC`'s `btst d6,status(a0)`.** A release
  loop that runs for both players releases neither one that the object does not actually
  hold the standing bit for.
- **Suspect this whenever a two-player trace diverges on the frame an object stops being
  solid, and the diverging player is the one the engine processes second.** Log the object's
  per-player solid callbacks with identity, state and pending-release: the missing callback
  is visible immediately.

**Originating commit.** S3K complete-emeralds segment 6, first non-camera mismatch
f167 -> f3245. See `docs/status/trace-frontier-log.md`, 2026-08-20.

## Port every field a ROM state block writes — an omitted clear can fire hundreds of frames later

When a ROM routine installs a state by writing a block of player fields, porting "the fields
that obviously matter" is not enough. `Tails_Catch_Up_Flying`'s `loc_13B50`
(`docs/skdisasm/sonic3k.asm:26538-26569`) writes velocities, `status`, radii, the flip
selector, `double_jump_flag`, `object_control`, facing, animation — and also:

```
move.b  d0,spin_dash_flag(a0)
move.b  d0,spin_dash_flag(a0)     ; ROM writes it twice; harmless, but it IS written
move.w  d0,spin_dash_counter(a0)
```

The engine's port had every other field and omitted those two. Nothing failed for **769
frames**, because `spin_dash_flag` is only read at the top of `Tails_Spindash`
(`:28696`), which runs solely from the grounded routine — and the whole recovery flight is
airborne. The charge sat in RAM across the entire flight and detonated on the first grounded
frame after landing: `doUpdateSpindash` saw the down button released, took the release path,
and read the speed table at index `(counter >> 8) = 0`, launching Tails at `0x800`.

What makes this class expensive to debug is the delay and the disguise. The reported
divergence was `sidekick_y` off by **one pixel** — the roll-height adjustment applied on the
way out of the spindash — hundreds of frames from the omission, in a different subsystem,
wearing the signature of an unrelated known bug.

When porting a ROM block-write:

- **Diff the routine's writes against your port field by field.** A missed *clear* is far
  more dangerous than a missed *set*, because a clear only matters when the field was
  already dirty, which is exactly the case no unit test sets up.
- **A duplicated ROM instruction is still an instruction.** Do not treat the second
  `move.b d0,spin_dash_flag(a0)` as noise to be tidied away; it tells you the field is in
  the block.
- **Ask where the omitted field is READ.** If the reader is gated to a state the block's
  own state excludes (grounded vs airborne here), the bug is guaranteed to be latent and
  delayed rather than immediate. That is a reason to be more careful, not less.
- **When a trace's headline field is a small positional delta, read the per-field error
  histogram before theorising.** Here the same frame carried `g_speed 0x0800 vs 0x0024`,
  `rolling 1 vs 0` and a roll animation; the one-pixel `y` was the least informative field
  of the set and the only one in the headline.

**Originating commit.** S3K complete-emeralds segment 6, 8,940 -> 7,663 errors, frontier
f3245 -> f3339. See `docs/status/trace-frontier-log.md`, 2026-08-20.

## VDP windows replace Plane A; they do not inherit its scroll

**Evidence:** S3&K `SpecialVInt_LBZ2WindowCopy`, `SpecialVInt_LBZ2ScrollAClear`,
`SpecialVInt_LBZ2WindowClear`, and `LBZ2BGE_PlatformDetach`.

An ending can scroll Plane A while keeping its standing platform fixed in the
VDP window. Copying the terrain into a sprite overlay and giving that overlay
the foreground scroll lifts the platform into a correctly grounded player.
Read the VDP window-position registers and the actual source/destination
nametable cells. The window replaces the foreground even where its pixels
are transparent, and its priority bits must feed the sprite-occlusion mask.
Count the row-copy VBlanks separately from subsequent clear/restore VBlanks.
A captured nametable also needs rewind-safe dimensions and GPU invalidation
when its contents are restored.

LBZ2 uses 28 copies plus one clear, then a window starting at screen Y=40.
Only the exposed upper strip takes the detach scroll; two final VBlanks clear
Plane A and restore the hidden rows before disabling the window. See
`docs/architecture/audits/2026-09-09-lbz2-ending-sequence.md` and the pixel test
`TestForegroundWindowRendering`. The rendering principle also applies to S1/S2
scenes that use the hardware window.

## Sanctuary routes must exercise the ROM destination, not only an engine alias

`SSEntryFlash_GoSS` / `loc_618AC` writes `$1701` before restarting the level.
The engine also exposes the sanctuary through its legacy `$1601` alias. A
headless test loading only the alias can pass while giant-ring entry has no
controller, emeralds, custom palette, camera setup, or background handler.
`ScreenEvents` dispatches `$1701` to `HPZS_*`; connect the resource profile
and stock object factories to that destination and test both entry identities.
Keep the paired `$1700` Death Egg boss act outside the sanctuary profile.

## Deferred deletion still has a final draw/touch pass

**Evidence:** MHZ Madmole `loc_8D602`, `loc_8D6D6` and `Go_Delete_Sprite`;
MHZ end-boss fragments `loc_766CA`, `Obj_FlickerMove`, `Go_Delete_Sprite_3`.

Installing a deletion routine does not free the object immediately. Read the
caller after the helper returns: Madmole still publishes body touch at its
final submerged position. A folded parent/body must retain that position and
its reserved slot until the next pass, rather than restoring parent fields
early. Fragment boundary deletion similarly retains its slot for one pass.

Read child initialization separately from its installed update routine.
`loc_766CA` initializes and draws; movement begins next pass. Do not inherit
parent flip flags unless the allocation helper copies them: `CreateChild6_Simple`
copies mappings/art tile but leaves these fragments unflipped. These lifetime
and copy-contract checks also apply to S1/S2 helpers; verify each owning routine.


## Seamless carry must replace freshly initialized fixed SST occupants

A replacement object manager may install fixed-slot defaults during reset even
when the act transition will retain the original occupants of those slots.
Keeping both duplicates gameplay owners and can collide their rewind identities
at the immediate transition-boundary capture. MHZ pollen (slot 4) and HCZ water
splash (slot 5) exposed this together. In exact-slot carry, discard the freshly
initialized occupant of each carried slot before importing the original
identity and registering the carried object. Preserve fixed defaults in slots
that are not carried. Do not weaken identity-table uniqueness checks or merely
renumber duplicate owners. Verify one owner, retained slot/identity, and
capture/restore immediately after a real resource reload.

## Preserve the operand width of animation and clock accesses

FBZ completion (2026-09-14): `move.w #1,anim(a1)` stores big-endian bytes
`anim = 0`, `prev_anim = 1`; it does not select animation 1. The stationary and
moving wire cages use this release/entry word write. Preserve both writes,
including donor animation translation, rather than translating the word as an
animation ID. Likewise `(Level_frame_counter+1).w` is an address expression
selecting the low byte of the counter, not an arithmetic increment of its
value. FBZ floating-platform mode 3 reads that byte after the engine has already
advanced the level clock. Test equal low bytes with different high bytes to
catch an incorrectly widened or incremented port. The horizontal chain's timed
hand-step writes are separate byte writes and must not inherit cage semantics.

DEZ gravity tubes use the same word at horizontal mount, zero-inertia ride and
vertical mount: `sub_48F12 / loc_49022 / loc_49120`
(sonic3k.asm:95292-95296,95359-95365,95448-95454). Preserve `anim=0` **and**
`prev_anim=1` through the existing animation owner. `Animate_Tails_Part2`
(sonic3k.asm:29396-29404) consumes the difference on its next dispatch and clears
Status_Push; treating the word as animation ID1 can retain push, suppress the next
CPU follow nudge and change a later wall/launcher contact. The object must not
clear push eagerly, and a nonzero-inertia ride must not publish the word. Test
both native Tails slots and restoration of the pending animation comparison.

## Preserve unsigned angle clamps and the exact parent-bit owner

FBZ miniboss completion (2026-09-14): `sub_6F830` and `sub_6F8C8`
advance an angle byte by two, compare unsigned bounds, and clamp to the target.
Equality-only ports miss odd-angle crossings or keep rotating after arrival.
Do not assume mirrored branches share equality: `sub_6F8F2` accepts left
`angle <= $80`, but right `angle > $80`, before clamping. Test before, at,
and across each boundary, including odd angles and repeated clamped updates.

ICZ swinging-platform release (2026-10-13, GitHub #203): `loc_8AD5C` and
`loc_8ADE6` compare the velocity **word unsigned** with `$200` and use `bhs`.
A negative word passes even when its absolute magnitude is below `$200`.
Replacing this with `Math.abs(velocity)` suppresses flipped detachment; a
signed positive-only test also loses unflipped release on the return arc.
Keep the angle comparisons unsigned too, and exercise a negative-velocity
release alongside its neighboring angle/positive-velocity non-trigger.

Follow every pointer hop before translating a control-bit write. In
`sub_6F85A`, `$44 -> arm -> parent3 -> root` publishes root bit 2; it does
not publish arm bit 2. The terminal recycle tail at `loc_6F64E` owns arm
readiness later. Arm routine `$E` runs only `Obj_Wait`; its `loc_6F360`
callback clears arm bit 3 before root bit 2. Advancing patrol during that
wait, clearing the wrong owner, or publishing readiness early can compensate
for each other while producing a wrong attack. Regress the whole hold/recycle
handoff as well as individual angle boundaries.

## Full-resolution sloped helpers and radius-independent landing windows

SOZ spring-vine bring-up (2026-09-15): `SolidObjectTopSloped` /
`SolidObjSloped` / `SolidObjCheckSloped` sample one byte per pixel; their
`Sloped2` counterparts shift X by one. Preserve the particular helper's sample
resolution and `NOT.W` flip. An even-X-only test can hide a wrong shift.
`loc_1E45A` accepts feet overlap 0 through 16 inclusive, independently of player
radius. Routing that overlap through a full-solid top/bottom classifier can
reject a valid Tails or rolling landing. Test odd X, both flips and radii 19,
15 and 14 at overlaps 15/16/17. Existing providers keep their helper selection.

`Delete_Sprite_If_Not_In_Range` returns without drawing: the SOZ vine parent
is invisible and its later-slot child draws eight pieces. Do not infer drawing
from a culling helper's name or add a ninth parent piece. Preserve the child's
own coarse-X deletion check.

## Fresh contact is not always the native object standing bit

SOZ sand rock (`loc_41760`, 2026-09-15) reads the object's standing mask after
SolidObjectFull. Offscreen P2 can bypass fresh contact while retaining the prior
standing bit. When the ROM branches on that latch, query the explicit object's
standing bit after the checkpoint; `standingNow()` alone is insufficient, and
player OnObj may belong to a different object. Test a retained offscreen rider
with a no-contact checkpoint. This also matters when one rolling rider breaks a
shared platform and every standing rider must be released.

## Add `art_tile` to the complete mapping word before decoding its fields

**Evidence:** FBZ `Obj_FBZChainLink` / `Map_FBZChainLink` (2026-09-15
chain-art follow-up). The object installs
`make_art_tile(ArtTile_FBZMisc,2,0) = $4379`; each repeated link piece stores
`$E0EE`. `Draw_Sprite` adds those words as unsigned 16-bit values, so
`$E0EE + $4379 = $12467`, truncated to `$2467`. The carry clears priority,
selects palette line 1, and resolves source tile `$467`.

Parsing tile index, flips, palette, and priority first and then adding each field
independently loses carries between the fields. The FBZ chain consequently keeps
the raw high-priority bit and appears in front of scenery that should occlude it,
even though its object priority remains the correct `$80` bucket.

When mapping words contain large or apparently negative tile offsets, add the
object's full `art_tile` word modulo `$10000` first, then decode the final tile,
flip, palette, and priority fields. Test both the resolved attributes and the
actual level-pattern identity; a correct-looking tile index alone does not catch
the priority carry. This applies across S1/S2/S3K mapping consumers that use the
same word-addition path.


## End the carry before selecting the temporary fly-off

When Sonic lands after jumping free, `loc_14016` (sonic3k.asm:26963-26986)
clears Tails' speed before the temporary and permanent paths separate.
Keep the existing flight timer through that step. In solo play, check
`Tails_FlyingSwimming` (sonic3k.asm:27610-27627) before scheduling a
second carry update on release. A correct leader track can hide a
mistimed partner exit.

## Post-solid movement is not the next checkpoint's carry delta

SOZ pushable rock (`Obj_SOZPushableRock`, `$40546`; `loc_405D8`) pushes itself
one pixel after SolidObjectFull, then saves its current X immediately before the
next falling MoveSprite. A controller record still holding the last checkpoint's
X includes that old push, whereas native d4 excludes it. Initial X velocity is
zero: suppress horizontal carry on that fall and refresh the checkpoint baseline.
Later track falls retain their nonzero horizontal velocity and must carry riders.
Verify a rider plus a separate side pusher across the transition; testing only a
walking pusher misses the stale carry. See `TestSolidObjectManager`'s SOZ push-to-fall
regression and the 2026-09-15 SOZ methodology-v2 execution plan.


## Object floor probes do not inherit the focused player's path bits

`ObjCheckFloorDist2` sets d5 to `$C` before `FindFloor`; a SOZ pushable rock
therefore probes the primary solidity path even while the focused player uses
another path. Pass that native bit selection explicitly to `ObjectTerrainUtils`.
The shared `FindFloor` still honors `Background_collision_flag`, so preserve the
injected background-collision provider independently. Do not equate foreground vs
background planes with primary vs secondary solidity paths. Covered by
`TestSozPushableRock` with the service's focused-player path set secondary.

The reciprocal player entry is distinct: Sonic_CheckFloor selects its collision
array from the querying player's live top_solid_bit and supplies that bit to both
FindFloor calls (pinned044 sonic3k.asm:19875..19927). Reverse sub_11FD6 retains the
caller's live LRB bit through Sonic_CheckCeiling:20278..20311. Carry the selected
bit and array through extension, regress and edge scans; keep FG/BG layout and
provider translation independent. The legacy camera-focused object entry cannot
stand in for this player contract. Independently vary player bits, camera focus,
scan branch and gravity, and retain an object-default control. Equal probe XY or
a helper distance does not identify the native winning tile or a route cause.
Origin: FDF player-query component and local `8bcf0ab6`, 2026-10-18; its 113-test
isolated qualification is a separate source epoch. Root's combined component
lifecycle71445 subsequently passed379T0F0E0S; the maintained original route remains
red, without a native winning-tile or route-cause attribution.


## SOZ1's entry lock requires a jump, not an idle delay

`Obj_LevelIntro_PlayerFallIntoGround` ($41FF4) owns P1/P2 controls during the
fall into sand. `loc_420A6` holds both locks and waits for a newly pressed A/B/C;
`loc_4213C` clears the locks and deletes the intro actor after emergence. An
LFC35 save can advance indefinitely while controls remain locked. Clearing a
lock byte once does not bypass an actor which writes it every frame. For a
native positioned probe, first finish the intro through its ordinary jump,
then normalize the explicitly declared player setup. The reusable
`tools/bizhawk/capture_soz_pushable_rock.lua` records that entry handshake.


## SOZ golem children do not share one dynamic priority rule

The SOZ priority audit (2026-09-16) distinguishes sprite bucket order from the
art word's terrain-priority bit. `sub_770EA` changes body/cover attributes at
X `$4200`, but dust's `ObjDat3_773CA` remains bucket3/high and the hitbox's
`loc_76F6A` remains bucket5 with the art word copied at creation. Detached parts
apply the X gate once before `loc_849D8` replaces their routine with
`Obj_FlickerMove`; their last attributes must then remain fixed, including
through rewind. Applying the parent's dynamic getter to every child causes
layer changes the native child routines never perform. Audit the routine after
a generic debris dispatch, not only the originating object's setup table.

## Adjacent mapping pointer tables can share frame data

Do not infer a mapping frame count from its first offset when multiple pointer
tables precede shared frame data. LRZ turbine `Map_445A6` has five pointers and
`Map_445B0` has four, both followed by data starting at `$445B8`. Register explicit
counts; the automatic inference otherwise decodes pointer/data words as frames.
`TestSonic3kPlcArtRegistry#s3kArtRegistryMappingsStayWithinSaneSpriteSheetLimits`
caught a bogus frame with 16428 pieces in the September 22 LRZ bring-up audit.
This applies to all games using offset-table mappings.

## MOVEM.W between native player calls truncates long arguments

Trace the register save width between P1 and P2 calls, not only the common routine.
LRZ3 `loc_59F3C` preserves `d0/d2` with `movem.w` before `sub_59F82`; P1 sees the
full 16:16 camera velocity in `d2`, but the restore sign-extends its low word for
P2. On a left clamp, `asr.l #8` therefore writes `$16A` ground speed to P1 and
`$6A` to P2 during an upward diagonal (and `$1D9` versus `-$27` on the downward
diagonal). Keep the shipped behavior; do not normalize both players to the same
argument. Origin: September 22 LRZ3 camera bring-up; focused regression
`TestLrzBossAutoscroll.nativeMovemWordRestoreTruncatesSecondaryVelocityAndPushingCrushes`.

## Multisprite aliases and failed child pointers need address-space checks

DEZ lift `sub_4748E` reads `$24/$26` after its joint loop. The constants table
identifies these as `sub4_x_pos/sub4_y_pos`, so this is sprite ordering, not a
previous-frame lag buffer. Resolve raw offsets before assigning semantic names.
Its failed `AllocateObjectAfterCurrent` leaves `$3E` zero: `movea.w` then points
at ROM, not an absent abstract child. The count read at `$16` is a ROM vector
word; child writes are ignored but the parent's computed position still changes.
For FixBugs=0, trace reads and writes through their actual address space before
replacing failed allocation with an early return. Cross-game applicable.
Origin: September 23 DEZ lift bring-up; `TestS3kDezLiftPadHeadless`.

## Invisible transition owners do not carry world-coordinate render flags

An AbstractObjectInstance defaults to world-positioned participation. Invisible
S3K SST routines such as DEZ `loc_7E25C` never set render_flags bit 2, so explicitly
exclude them from `Offset_ObjectsDuringTransition`. Giving them a coordinate
interface just to satisfy reload would incorrectly rebase scratch words. Verify
the actual surviving graph through the reload, not only its isolated restore.
Origin: September 23 DEZ miniboss; `TestDezMinibossEncounter`.

## Locked scripted walks need an explicit logical-input owner

S3K `Ctrl_1_locked` suppresses the hardware-to-logical copy, while transport
routines can still write `Ctrl_1_logical` and move normally. Use the existing
forced-input mask to admit that scripted input; a plain logical setter while
locked intentionally preserves the old latch. Clear the mask at arrival. Test
finishes on both sides of the target: a centre-only check never executes the
walk and can conceal a permanent stall. Origin: DEZ `loc_7E2C0/7E2DE`, September
23; `TestDezMinibossEncounter` left/centre/right connected regressions.


## Raw `$2B` writes belong to shield response, not projectile lifetime

Resolve raw offsets through `sonic3k.constants.asm` before assigning semantics.
`$2B` is `shield_reaction`; `bset #3,$2B(a0)` enables projectile deflection by
`Touch_ChkHurt_HaveShield` / `Touch_ChkHurt_Bounce_Projectile`. It does not enable
`Sprite_CheckDeleteTouchXY` or any other offscreen lifetime behavior. The latter
routine operates independently. Preserve the native radial velocity calculation
and permanent clearing of `collision_flags`, including through recreation.

The LRZ miniboss shot at `loc_78A02` had the wrong comment and no deflection
capability. A real-controller shield test left its damage byte at `$98` instead
of clearing it; isolated movement/culling tests could not expose this. Similar
raw bit3 writes exist on the LRZ shooting trigger and Iwamodoki fragments. Use
actual contact dispatch as well as callback tests. Origin: September24 cold LRZ
miniboss route; `TestLrzMinibossHitPath#shieldContactDeflectsAHandShotAndRewindsItsHarmlessFlight`.


## A transition position-contract error can expose missing child retirement

Before adding a world-offset contract to an unexpectedly carried object, trace
its native lifetime. LRZ crusher pieces tail-call
`Child_DrawTouch_Sprite_FlickerMove` from `loc_903BA`: parent status bit7 sends
`loc_849D8` through collision clear and Set_IndexedVelocity, then Obj_FlickerMove
moves, applies gravity, flickers and schedules deletion outside native bounds.
Ignoring that tail kept pieces alive for the whole act; the ordinary cold
miniboss clear then failed the Act2 rebase on a stale crusher piece. Positioned
boss tests never contained it. Model the lifecycle, not a transition exclusion.
Detached pieces no longer need parent3; latch copied drawing priority and test
recreation without retaining a dead parent. Origin: September24 LRZ cold clear,
`TestLrzRockCrusher` and `TestLrzColdRouteCapture`.


## Unused native parent words must not retain deleted Java owners

LRZ3 missiles stop reading `parent3` after the final `loc_791FE` impact write,
after `loc_7931E` detaches them from `Refresh_ChildPosition`, and after
`Go_Delete_Sprite` installs the retirement callback. The cartridge can leave
that unused RAM word behind; a rewind identity table cannot resolve a deleted
Java object. Release the Java reference at the last native use, preserving the
callback timer and one-frame deletion semantics. Test snapshot/replay after the
former owner is removed, not just while the allocation graph is intact.
Origin: September25 cold LRZ boss completion.


## Gravity flags that select a native routine are initialization state

`Obj_Spikes` at `loc_23FE8` (sonic3k.asm:48996–49008) XORs a copy of status
Y-flip with Reverse_gravity_flag and installs `loc_2413E`. It does not toggle
the art, change movement, or reevaluate the flag on every contact. The selection
overrides the sideways routine installed earlier. Preserve that precedence and
capture the selected routine semantics for rewind; test a gravity change while
the same object remains loaded. `SolidObjectFull` reports gravity-relative
standing/underside contacts, so applying a second world-face mirror to its result
would undo the native choice. Origin: September25 DEZ gravity-reference audit.


## Direct sloped entries bypass the flat platform gravity branch

S3K `SolidObjCheckSloped2`/`SolidObjCheckSloped` (sonic3k.asm:42116–42160)
compute an absolute sampled top and branch directly to `loc_1E45A`, bypassing
`loc_1E44C`'s Reverse_gravity_flag test. Mirroring every top-solid position
correction therefore invents behavior for these direct entries. The existing
direct-top-helper contract identifies them: keep their upright correction even
under reverse gravity, while flat `SolidObjectTop` selects `loc_1E4D6` and its
different snap constant. Test entry labels and exact unsigned 1..16 windows,
not just geometrically mirrored-looking surfaces. Origin: September25 DEZ audit.


## Hyper sparkle size can be an art-admission phase mismatch

`Obj_HyperSonic_Stars_Init` (S3K :34473-34495) waits for global
`Kos_modules_left` before decrementing each child's startup timer. A decoded
standalone sheet does not prove this gate is clear. Submit the native archive
through the runtime module scheduler and retain its ordinal across rewind.
`Main.child` (:34511 onward) does not poll the queue again: later uploads hold
only children still in Init. A DDZ native probe found the correct frames and
orbital arithmetic running two gameplay ticks early before this distinction
was restored; changing sprite scale would have hidden the actual defect.


## Direct Ring_count writes need not redraw the HUD

`loc_8160A` (S3K :173296-173312) adds50 directly and leaves
`Update_HUD_ring_count` unchanged; `UpdateHUD/loc_DD36` (:17687-17700)
only rewrites digits when that flag is set. The DDZ entry retains zero until
the first drain requests a redraw. Do not route this through GiveRing or a
debug ring award (those also have life-threshold semantics), and do not make
a zone-specific HUD exception. `LevelRingDisplay` separates retained digits
and the dirty request from live rings at the existing counter-publication
phase. A silent write preserves any already-pending redraw. Capture both
states; rendering or rewind restore must not manufacture a redraw request.


### Native camera words versus widescreen boss coordinates (MHZ)

`loc_54B4E` gates MHZ1 at native Camera_X_pos `$4298`; `loc_75220`
spawns the miniboss at that origin + `$110`, and `loc_54CB0` wraps the
native origin/player/object world by `$200`. Using a wide visible-left edge
for any one of these can block admission or move the encounter. Preserve native
bound words and convert through `NativeViewportFraming` at the display boundary.
`MHZ1_BackgroundEvent` then subtracts `$4200` while retaining the results owner:
Act 2 replaces the boss flag before the `$98` maximum releases. Scope the
projection to that retained boundary through `Change_Act2Sizes`; neither a new
act runtime nor the earlier results-active clear proves the lock has ended.
The 800px visible origin is negative during this handoff, so an unsigned raw
visible-X comparison can incorrectly select a late-level event branch.


### MHZ pillar ramp division carries the first DIVU remainder

`loc_55586` divides the high word by `$30`, then replaces only the low word of
the DIVU result before dividing again. The first remainder remains in the high
word and is part of the second dividend. Dividing the original words separately
loses the fractional ramp: at native camera `$4180`, line 47 must be `-$4118`,
not `-$4100`. `loc_555D2` derives solid/spike helper positions from these scroll
words, so this is collision math as well as presentation. Widescreen projects
only displayed scroll words; helpers consume unprojected native words. The
read-only MHZ pillar exporter corroborates both against the original emulator.

### Converted FBZ defeat debris has no live parent dependency

`loc_6F3C4` replaces an arm/link's routine with `Obj_FlickerMove` (`$85102`).
Dispatch the captured converted phase before looking up its old root/arm: those
parents can already be deleted when a rewind snapshot is restored. The generic
routine calls `MoveSprite` (`$1AB32`), which moves using the old velocity and then
adds `$38` gravity; `MoveSprite2` is the no-gravity alternative. It also deletes
when unsigned `(y - Camera_Y_pos + $80) > $200`. Missing this vertical test kept
fallen links alive far below the arena and exposed a parentless replay freeze.
Check short conversion/cull cases and whole-world replay during results; merely
replaying the boss while all parents are alive misses this lifetime boundary.


## Twisted-vine standing bits cannot be reconstructed from contact

`Obj_MHZTwistedVine` (`sub_3DCD0`, `sub_3DE80`) stores independent P1/P2
standing bits until release. An engine identity set carrying those bits is
persistent state, even though it resembles a contact cache. After recreation,
a player in the middle of the curve is outside the entry window and cannot
reacquire the object. Capture stable player references; test both curve halves,
replacement participant instances and one rider releasing while the other stays.
The2026-09-27 cold800px MHZ route exposed the missing rider collection.

## Multi-sprite mapping frame zero suppresses the main image

ROM `Render_Sprites` (`sonic3k.asm`, `loc_1AEE4` → `loc_1AF1C`) tests
`mapping_frame` before resolving the main image: zero skips it and goes straight
to `mainspr_childsprites`. This differs from ordinary sprites, where frame0 is
a real mapping. `Obj_TeleporterBeamExpand` keeps its main frame0, so only its
beam columns draw; blindly rendering mapping0 creates a floating teleporter pad.
Regression: `TestTeleporterBeamRendering` (SSZ arrival presentation,2026-09-30).

## Badnik rendering must use the live native position owner

**Symptom.** A body remains at its spawn while attached parts follow movement,
or a child appears on the opposite side and points the wrong way.

**What to check.** A subclass with its own x/y fields must override the base body
anchors used by drawing, touch and destruction, not just `getX/getY`. Child
position offsets and child mapping flips must copy the parent's render bits;
logical `facingLeft` may be their inverse. Preserve each child's independent
anchor/history and firing-latch rules rather than rigidly attaching everything.

**ROM citation.** SSZ EggRobo `loc_9159A` records `$30/$32` hover Y; `sub_91930`
uses `$32` or live Y when zero and copies render bit0 while mirroring `child_dx`.
The flame uses live Y through `Refresh_ChildPositionAdjusted`. `loc_9173A`
draws the gun's latched position/flags without refreshing them.

When the native position is held outside base currentX/Y, also synchronize the
base badnik position before standard capture. Its restore resyncs dynamicSpawn
from BadnikRewindExtra; stale base coordinates corrupt immediate capture after
recreation even when drawing uses the correct native anchors. Prefer the
existing generic/badnik restore over a new per-object override, which requires
explicit architecture triage. The SSZ moving-graph test checks both surfaces.

**Origin.** SSZ issue4 follow-up on develop, 2026-09-30, based on `012acaaee8`.

## Synthetic child spawn metadata still obeys normalized field widths

SSZ `loc_44E52`/`loc_44CDE` give fragments word delays6..48 in `$2E`. Encoding
those delays in `ObjectSpawn.renderFlags` truncates them to two bits before the
child constructor reads them, and also loses the parent's actual flips. Keep
flip bits in renderFlags and document the child's separate delay metadata.
`SszBridgeDebrisObjectInstance` uses the synthetic spawn's16-bit rawYWord so
spawn-based recreation retains both. Regress the complete delay range, mirrored
ROM tile composition and deleted-child forward replay. Origin: SSZ issue5
on develop, 2026-09-30, based on `39645745aa`.

`loc_44E80` also tests the long sign of d6 but advances only its low word.
Preserve the upper word through zero; testing a Java int after an unrestricted
addition instead reverses the slope. Exact intact-to-fragment ROM tile-set
comparison across both collapse sides and flips exposes this width error.


## Raw animation callbacks observe the advanced counter

`SSEntryFlash_Main` calls `Animate_RawAdjustFlipX` first, then tests the changed
mapping and `anim_frame == 3`. Testing the counter before the animator advances
it marks the parent ring one dispatch late. Because the ring then restores
explosion art (`loc_6196A`), the first visible symptom is a Kosinski queue
mismatch, not a motion error. (Knuckles AIZ, row 1615.)

## Manual solid mode must dispatch the native collision helper

`MANUAL_CHECKPOINT` installs a resolver but does not run it. LBZ cup
`loc_26EEA` calls `SolidObjectFull2_1P` inside each player's control routine,
after the cooldown and angle gates and before the capture test. Use a
per-participant checkpoint in that position. Test through real ObjectManager
dispatch, because seeding the standing state hides a missing collision call.

HCZ hand launcher ordering is the opposite of a fresh-contact grab check:
`HCZHandLauncher_UpdateSolid` (sonic3k.asm:65864-65872) writes the final Y before
its solid call; `HCZHandLauncher_TryGrabPlayer` (sonic3k.asm:66006-66008)
reads the prior pass's retained standing bit. Query the authoritative solid
manager latch: a later support's RideObject_SetRide clears the old object's
status bit. A private boolean copied after a checkpoint misses that external
clear. The manager already captures the latch and object/player identity for
rewind; preserve grab ownership when native/extension bindings move. A pre-motion checkpoint
both misses rising landings and changes grab/release timing.

Drowning changes the primary player routine, not just control flags.
`AirCountdown_ReduceAir` (sonic3k.asm:33579-33606) installs routine `$0C`;
`loc_15828` (sonic3k.asm:29362-29367) moves Tails before adding `$10` even
when object control remains `$81`. A shared normal-control early return must
not intercept that primary routine. Releasing a local controlling object or
changing only the reported routine byte conceals the wrong dispatch owner.
Select the primary routine before input publication, CPU steering and normal
control side effects. Its fixed AirCountdown still owns the $78 lifetime and
pending bubble/RNG burst. S1/S2 differ: their fixed countdown also owns the
old-velocity move and $10 gravity, while the shipped FixBugs=0 player routine
remains unchanged. Use a semantic profile, not a shared unconditional pre-death
CPU return; that return blocks stale-state respawn and changes S2's native call.
Test the actual next input consumer too: legacy forced-right priority is not a
native logical word when both Left/Right must execute independently.
A drowning CPU control needs an already-initialized native secondary state:
constructor INIT legitimately writes a spawn position and is not proof of
normal-routine steering during drowning. A controlled leader also blocks
ordinary respawn. Use the native manual A/B/C/Start bypass for that physical
case, or provide an eligible leader, and name which path was measured.

## Object deletion is not rider release

LBZ rolling drum `loc_2C3CA` runs both participant routines before
`Delete_Sprite_If_Not_In_Range`. `Delete_Current_Sprite` clears only the drum's
own SST, without `loc_2C48A`'s rider writes. Do not release live native riders
in `onUnload`. Use the post-routine range check. Keep explicit cleanup for
extension participants and dead players.

## Death suppression does not request a bonus-stage exit

`Disable_death_plane` makes `Player_Boundary_CheckBottom` return before the kill.
It does not set `Restart_level_flag`; the gumball exit child (`loc_61076`) owns
that write. `word_610AE` is left/width/top/height (`-$100,$200,-$10,$40`), giving
X `[-$100,+$100)` and Y `[-$10,+$30)`. The upper bound is exclusive (`bhs`; see
P39).

## Capture-time control writes are not held-state writes

Cup capture `loc_26F26` writes `object_control=$03` once. The held routine
`loc_26FF4` publishes only position, priority and mapping. Reasserting control on
every held tick overrides later writers: `sub_62800` writes `$81`, which clears
bit 1 (animation), and `loc_6278A` writes `$00`. Track the animation bit with the
same byte ownership; a raw mapping write is not an animation claim.

## A fatal-hit dispatch installs the wait; it does not decrement it

LBZ miniboss `loc_7289A` installs `Wait_NewDelay`, and `BossDefeated` writes
`$3F` and returns. The first decrement is on the next dispatch. A DEFERRED helper
field does not restore the explosion controller's timer or pending emissions.
Snapshot the helper and rebind it to the shared RNG.

## Results child retirement is a real object-graph boundary

`Obj_LevelResultsWait2` counts the twelve live child SSTs (`$30`). `loc_2DD06`
clears `_unkFAA8`, swaps in `Obj_TitleCard` and returns. Title init runs on the
next owner dispatch, and `Obj_EndSignControlAwaitStart` restores P1/P2 when it
next observes the latch. Do not add a render-retirement counter, an early control
shortcut or same-pass title init. Keep ICZ2's folded `loc_71DE2` hook.

## Linked child positions and attack flags own the projectile

Monkey Dude's five arm children keep 16.16 positions through four
`MoveSprite_CircularSimple` additions. `sub_875B4` throws once (bit 0) from the
hand's previous position, before that child updates. `sub_87524` gates on
absolute horizontal distance only. Followers propagate attack bit 1 and halve or
double their delay (`sub_8756A`/`sub_87592`).

## Native top helpers use the landing surface before floor reset

`SolidObjectTop/loc_1E44C` subtracts caller d3 for NEW contact, not d2.
`loc_1E45A` accepts unsigned negative word overlap`[-$10,-1]`, rejects zero
and writes`y_pos += d0+3` before Player_TouchFloor. `sub_45026` supplies
`$60/$10/$09`; using d2 misses Sky Sanctuary's16-pixel boundary. Select
existing ground-height/reject-zero/relative-snap provider semantics, as
FloatingPlatform does. PlatformObject's absolute post-radius snap differs.
Test d2≠d3, both overlap boundaries, exclusive right edge, actual standing
ownership and complete-world forward/reverse replay.

## Literal player radii may differ from character defaults

`AIZTree_FallOff` writes x/y radii 9/`$13` for every character, and
`Tails_TouchFloor` restores the defaults on landing. Restoring Tails' standing
`$0F` at release shortens the falling sensors.

`Obj_Bubbler` has the inverse trap: its `cmpi.l #Obj_Sonic,(a1)` branch
(sonic3k.asm:64759) clears Sonic's Roll and writes9/19,Y−5, whereas
`loc_2FC5A` retains Roll and writes9/15,Y−1 even for Knuckles. Do not
substitute each character's ordinary standing radii. Resolve native character
identity independently of registration aliases such as`sonic_p2`; a generic
unit sprite named`tails` still identifies as Sonic unless its typed identity
is explicitly provided. Compare literal radii and native center displacement
with actual character subclasses and both main/follower registration names.

## Global title resets do not restart the owner clock

`Obj_TitleCardWait/loc_2D810` resets Timer, Ring_count, air and music after the
child movement latch clears. It does not rewrite the owner's `$2E`. Retained
owners must wait for the real ROM art and the final stationary child poll, and
keep their presentation clock running.

## Standalone mode gates can precede a retained locked-on placement

`CutsceneKnux_SKIntro` tests character 2 and a clear checkpoint, then BEQ-deletes
when `SK_alone_flag` is zero before camera/P1 writes. The locked-on placement still
contains subtype `$30`; player identity and placement presence do not authorize
the standalone intro. Keep the supported ROM-mode prerequisite and declare a
standalone mode explicitly in component fixtures; capture it through recreation.

## AIZ post-boss owners keep their native dispatch slots

`Obj_AIZEndBossWait` has no range-delete tail. Retain its original SST through
camera backtracking, then change its routine in place for the capsule/results
continuation. `AIZEndBoss_StartDefeat` owns `_unkFAA3`; the ROM-loaded button and
bridge consume the shared flags from their own slots. Do not replace those owners
or borrow a later capsule's restore routine (`loc_7D078` belongs to Sky Sanctuary).
`sub_86984` and `AIZEndBoss_StopPlayer` use lowest-free `AllocateObject`; their
selected slots determine same-scan versus next-scan dispatch without added delays.
`Obj_LevelResultsWait2`, not the last result child, clears `_unkFAA8`.

## Countdown-only routines retain object standing latches

AIZ drawbridge `loc_2B452` decrements and returns without `SolidObjectFull2`.
`loc_2B45E`/`loc_2B478` later consume the parent's standing bits even if a player
jumped and cleared their own OnObj bit. Place solid resolution at the normal
routine checkpoint, consume manual checkpoint results (which omit compatibility
listener callbacks), and capture the rider latch for rewind. A transient list
cannot be rebuilt during the countdown. Functional test setups need a real solid
registry and an in-range owner before establishing the first contact.

## A fixed-slot address includes its object-RAM base

Ending `loc_5D96A` writes Tornado and Master Emerald owners at
`Dynamic_object_RAM+object_size*5` and `*45`, not at `Object_RAM+...`.
The locked-on constants place `Dynamic_object_RAM` three SSTs after
`Object_RAM`, so those native writes target global slots 8 and 48. The current
S3K object manager takes global slot indexes directly. Preserve the base before
translating the offset; neither subtracting three nor treating the relative
5/45 as global indexes is correct. The short ending-init test exposed this as a
missing Tornado owner (one actor instead of two), before any flight timing test.
See the 2026-10-13 ending lifecycle design for the rejected translations and
the production fixed-role/rewind checks.


## Native P2 erasure requires roster retirement, not presentation suppression

`loc_815DC` clears the whole Player_2 SST in DDZ. A module's CPU/input/render
suppression can hide that sprite while leaving the registered follower alive.
The owning object must retire the actual roster through injected services; a
short before-init snapshot must restore its same identity and replay the native
erasure. Scene-local retirement uses the internal rewind bridge, not a shared
zone-name branch. Also keep post-restore scroll reconciliation pure:
`sub_59648/DDZ_ScreenEvent` advances foreground RAM, so `SwScrlDdz` rebuilds
output from saved words without dispatching it a second time. This matters
for valid snapshots taken before the first ordinary controller/scroll update.
Origin: 2026-10-13 S3K playable completion, DDZ native-entry and composed-route lane.

## A placed prelude can change code without resetting the native wait

LBZ `Obj_LBZFinalBossKnux` (`$CD`) uses the first `word_72FEA` record for
unsigned camera admission and the following record for the arena lock.
`loc_7304C` changes the same SST code pointer to CA; its negative music timer
survives into CA init and `Obj_Wait`. Do not seed CA's Sonic delay for Knuckles
or return before that wait can dispatch. `loc_7498E` reads the second record's
FAB0 (`$328`), so its carrier threshold is `$528`, not the admission word plus
`$200`. Camera comparisons use native coordinates before viewport projection.

Pure CA child reconstruction needs exact captured parent/sibling object IDs;
retaining the slots alone leaves null gameplay links. Register each owning edge
explicitly and clone captured arrays. Reconstruction must not allocate children,
run gameplay init or consume shared RNG. Snapshot the defeat explosion helper
and rebind its RNG separately from its parent-child links.

## A moving player can reach a handle after its parent runs

A child with an apparent fixed offset can sample a later player position.
Mushroom Hill's lift reserves the left and then the right handle at
`loc_3E2B0` (sonic3k.asm:82400-82438). A failed allocation skips the remaining
attempts. Each admitted handle runs `loc_3E472` (sonic3k.asm:82552-82580)
in its own slot. Compare player words before the lift, after any wind and
at each handle. Recreate the slot and its parent link together on rewind.
`TestMhzPulleyLiftObjectInstance` checks all three allocation outcomes.

Similarly a child can have a collision byte without a collision list entry.
At `loc_76674` (sonic3k.asm:157511-157519) both boss spikes clear their
collision bytes on a hit flash. The separate `loc_76698`
(sonic3k.asm:157521-157534) branch selects one by V-int parity during a
dash. A visible, listed spike can still be harmless.

## Route selection can retire a parent before its switch child dispatch

MHZ2 `loc_6311A` allocates `ChildObjDat_665BC` and deletes the press actor for
Knuckles. `loc_632CA` gives that child `Sprite_OnScreen_Test`, its own position,
frame 0, palette 0 and a one-time copied respawn index. It never enters the
parent-reading `loc_63308` branch. Holding the deleted Java parent therefore
adds a gameplay dependency absent from the ROM and makes live rewind capture
fail with an unregistered ObjectRef. Detach the Knuckles child's parent authority;
recreate a pure shell from its own spawn. Sonic/Tails keep `Child_Draw_Sprite`
and require exact captured parent identity, not a nearest-parent reconstruction.
The five-width actual MHZ2 entry regression reproduces the deleted-parent error
before the fix and verifies fresh child recreation plus whole-registry replay.

On the Sonic/Tails exit, `loc_6244C` marks the press actor through
`Go_Delete_Sprite`. A switch in a lower slot can only observe that mark on
the next object pass. Keep the parent identity until its own clearing dispatch.
When the switch observes the mark in `Child_Draw_Sprite`, release its parent
reference and keep its slot until its next dispatch. An immediate parent clear
leaves an unresolvable switch reference at the end of the pass. Exercise both
slot orders. See `loc_6244C` (sonic3k.asm:129232-129235),
`Child_Draw_Sprite` (sonic3k.asm:178137-178142) and
`Go_Delete_Sprite` (sonic3k.asm:179227-179230).

### MHZ end boss finishes at native health one after the hit flash

`Obj_MHZEndBoss` initializes `collision_property=9`, but that is not nine
required attacks. `sub_76782` / `loc_767A0` clamps accepted damage to two until
`loc_760C4` sets `$38` bit7 for the camera chase. An accepted vehicle hit from
two to one disables both touch slots and starts the `$20` countdown at `$20`.
`loc_767F6` selects `loc_76822` only when that 32-update flash expires, retaining
health one. The old routine movement and `Level_repeat_offset` run first in
`loc_75FD4`; escape movement starts on the next update. Knuckles escapes at
`$500`, Sonic/Tails at `$400`. `loc_76164` awards the boss score and stops the
clock at `x_pos >= $44D0`, not on the last accepted attack.

The generic zero-health boss handler caused a real cold Knuckles route to
remain vulnerable at health one 75 inputs after its legitimate terminal hit.
Older component fixtures seeded one and attacked to zero, accidentally proving
the same mistake. Keep encounter damage and delayed escape local; test the
pre-chase floor, disabled hit proxy, exact flash expiry, all three character
speeds, and fresh object recreation/replay through a mid-flash snapshot.

The clamp reads the arena bit at the routine tail: an accepted touch may
transiently publish health one before the same movement dispatch sets bit7.
A touch-time clamp silently rejects that admitted final hit. After escape,
`loc_761A4` subtracts `Level_repeat_offset` once, after the unrebased threshold
comparison, while preserving `x_pos`'s fractional word. This boss owns that
subtraction; it does not opt into the manager's generic repeat shift.

`BossDefeated_StopTimer` falls through `BossDefeated`: stop the HUD timer,
write `$2E=$3F`, then add the score. `Wait_FadeToLevelMusic` holds for 63 updates
and allocates its music-fade helper on the 64th signed-underflow update. The
old component oracle expected that helper on the next dispatch from a borrowed
zero dash timer. Short negatives independently expose the admission edge,
borrowed timer, both escape wrap boundaries and destructive fractional reset;
requalification must observe new route/load windows rather than retain old
frame numbers.

`loc_764C4` follows a specific `parent3`, not the nearest ship. A fresh proxy
must retain its captured immutable spawn and resolve its captured parent
identity after constructing a pure shell. A two-boss negative catches the
old nearest-parent shortcut. Update both moving actors in component replay:
leaving the proxy undispatched creates stale spawn metadata and can falsely
attribute a fixture error to production restoration. Keep immediate full-object
capture equality and the subsequent forward replay, including that metadata.

`loc_76164` also sets parent `status` bit7 at that threshold. The hit proxy's
`Child_AddToTouchList` and both spike children's `loc_76674` / `loc_766C4`
consume it and delete those children while the escape body and Robotnik head
remain live; the head consumes parent `$38` bit5 instead. Terminal damage alone
does not retire these children. Capture this semantic signal separately from
Java object destruction. A fixture that only calls `setDestroyed(true)` does
not prove the native status-bit boundary. Restore and replay both the
pre-threshold linked graph and post-threshold absent-child graph. Include the
production RNG when continuing through randomized explosion allocations.
Both spike subtypes also need pure captured placement and exact `parent3`
restoration: independent two-parent negatives prove that the old nearest-boss
factory can attach either spike to the wrong retirement owner. This is distinct
from the passing single-parent boundary replay and earlier partial-dispatch
proxy fixture error; do not describe either as a demonstrated metadata defect.

## Screen-only sprite coordinates are completed SAT fields

`Render_Sprites` bit2-clear bypasses world/camera clipping. `loc_1AF76` adds the
mapping piece offset, masks X to 9 bits and changes X 0 to 1; ordinary Mode5 Y is also
9-bit. IslandLift subtype `$41`'s camera conversion can retain native Y `$FF44`, which
still displays at 196. Preserve raw words/fractions and normalize the derived
one-piece origin after its mapping offset. Test natural even-VInt admission and
publication: current CPU positions/mappings need not describe the published SAT.
The 2026-10-13 ending repair tests both wrapping and the completed piece X 0 edge.

## Registration does not consume every zone's ROM tables

Applies across game providers; observed in S3K ending bring-up. The scroll
provider creates every zone handler during load. Eager ending tables therefore
broke unrelated FBZ/CNZ registration, which intentionally accepts an unopened
ROM until a relevant native owner uses it. Follow the existing SOZ/LRZ3 pattern:
retain the ROM reference, read and validate both ending banks on actual use,
publish one immutable cache only after success, and propagate invalid bytes
before changing RAM/output. Cache construction during pure post-restore rebuild
must not advance captured scroll state. Missing required data still fails; no
fallback table or ROM-required fixture skip replaces that boundary.


## Optional title presentation still occupies the native SST graph

`Level/loc_62B6` writes `Obj_TitleCard` at `Dynamic_object_RAM+5` (absolute
SST8), not absolute slot5. `Obj_TitleCardCreate` then allocates four children
with `AllocateObjectAfterCurrent` before `loc_6468` loads ordinary placements.
`loc_64DC` seeds the surviving owner's `$2E` wait with `$16` after the initial
sprite pass. Omitting visual presentation does not retire those objects.
Children consume their preceding `Render_Sprites` visibility; their lower-slot
owner sees the final `$30` decrement only on its next dispatch. Preserve exact
captured parent2 links and pure recreation without allocating another graph.

Do not substitute the intro-controller slot: `Dynamic_object_RAM+2` is absolute
SST5. D01's `Obj_TitleCardInit` deletes before child/art creation, leaving SST8
for the ending owner. Use semantic fresh-level admission and the actual loaded
destination; production `LevelLoadContext` zone/act can be unset.
`loc_63C14/loc_7F310` set `Act3_flag` before `$1600/$1700`: `loc_62B6`
bypasses the entire graph, not merely its visual presentation. Reuse the
captured LOADING continuation admission without consuming it. Creating an
owner on that path produces a later teardown with no runtime-art lease;
do not hide it with a missing-lease fallback.

The maintained `SlotOccupancyProbe` masks native code pointers to a low byte for
its type display. Use that channel to compare occupancy only; identify native
routines from the full auxiliary pointer or a source-backed native observation.
The [2026-10-14 audit](../../../docs/architecture/audits/trace/2026-10-14-s3k-fresh-title-sst.md)
records the matched graph repair and its unchanged strict trace frontier.
## Unchecked AllocateObject keeps the last physical SST

`Create_Continue_Sprite` (`$5FE1E`) deliberately ignores AllocateObject's failure
branch. Retail `$1BAF2` preincrements Dynamic_object_RAM `$B0DE` in `$4A` strides:
90 occupied probes leave A1 atglobal SST93 (`$CAE2`), not a null/zero destination.
The caller writes only code, subtype/ordinal and X/Y words; fractions, mapping
cursor/timer, flags, status, priority and art stay live until the new code writes
them. An empty Java object or a skipped allocation changes shipped-ROM behavior.
Prove both the literal byte-write footprint and actual old-owner residue.

A code-pointer write is not delete/onUnload. Preserve occupied slot, numeric
identity, existing child links and current ExecuteObjects cursor. A child holding
parent3 must read the current physical SST owner after replacement, not stale
Java fields. Children may execute before that new owner initializes, so copied
status/priority/art cannot be borrowed from the replacement's eventual defaults.
Test old→replacement→old full-world restoration and both earlier/later slot
admission. Synthetic sentinels test the manager contract only; certify native
scene pressure with the actual legal managed child types. Unknown consumed
residue must never be silently replaced with zero or supplied by a trace.

Pressure fixtures must retain the actual dispatch boundary. In the D01 small
plane pass, director4 allocates while the large children are still occupied;
those children consume flag4 and release their slots later in that same pass.
An after-pass population of86 does not mean a missing admitted prefix. Likewise
Master48 reads catcher93 before the latter's current update; compare the value
available at that read, not the later live child position. The 2026-10-14 native
graph pressure fixtures assert both boundaries before declaring later full-table
occupancy. Never move gameplay clocks or suppress native retirement to preserve
a pressure fixture's presumed population or position.

## Scene controller RAM belongs to its active binding (2026-10-14)

Preserving controller references is not preserving matching RAM. Generic
playable restoration can temporarily target the resource attached in the future
world before the scene adapter swaps it. Reapply ordinary/native RAM after
detach/attach and reject the foreign unset/packed tier shape locally. Otherwise
ordinary S2 state can become S3 quake255, or a scene snapshot can overwrite
Tails' captured jump `$680` with `$800`. Packed S3 tiers can be signed-negative;
compare the exact unset sentinel, not the sign.

A bound scene owns presentation before its first powered writer sets a form
flag, so restoration must preserve already captured player physics at that
early boundary. While inactive its cached controller is a derived resource,
not a RAM owner; fresh ensure must return to its own immutable constructor/load
baseline, while active snapshots restore actual progressed RAM. The real
17-frame palette→before-entry→first-frame replay catches this lifecycle risk.

## Linked MonkeyDude arms read the current physical predecessor

`CreateChild4_LinkListRepeated` gives `Obj_MonkeyDude` five actual SST actors;
each arm/hand owns its dispatch, fractional position and native parent3 numeric
address. `Child_Draw_Sprite` reads predecessor status7 only after that actor's
routine, publishes its own pending deletion and clears on its next dispatch.
A normal body `Sprite_CheckDeleteTouch/loc_85094` has the same delayed marker;
its unreleased `Obj_WaitOffscreen/loc_85AFC` instead clears immediately.

`Touch_EnemyNormal` overwrites the body's code/routine/status in place with
`Obj_Explosion`. Arms can run before that lower slot initializes: its retained
mapping remains the body byte until `loc_1E626` writes explosion frame0. Read the
actual current owner by physical slot through the injected callback boundary;
do not hold a stale Java body, recreate a nearest parent or claim a full native
header producer when only Y/mapping/priority/status are verified. Empty cleared
slots are zero; unknown live owners fail before movement mutation. Pure recreation
restores captured numeric links without creating another graph.

The trace label `aiz_2` denotes first AIZ1 special-stage return segment2, not
runtime act2. The real `$1E58/$0490/$8E/$10` placement is AIZ1 record `$1E45E2`.
See [the graph audit](../../../docs/architecture/audits/trace/2026-10-14-s3k-monkey-dude-sst.md)
for source, negative controls and unchanged strict frontiers.


## MonkeyDude body orientation is the placement flip

`Obj_MonkeyDude` dispatches WAIT to `loc_85652` (Animate_Raw/Obj_Wait) and ACTIVE
to vertical Y stepping; neither writes body x_pos or render_flags bit0. Its
`Sprite_CheckDeleteTouch` tail and `Touch_Width` consume literal body x_pos.
`MonkeyDudeArm_CheckPlayerRange` uses Find_SonicTails on the independent root,
not on the body. Keep both literal spawn orientations when P1 crosses sides;
a synthetic body turn or32-pixel collision/render shift invents behavior.
The [native graph audit](../../../docs/architecture/audits/trace/2026-10-14-s3k-monkey-dude-sst.md#separate-body-orientation-correction)
records the negative old oracles and unchanged strict trace frontiers.


## Fresh native Level entry clears RNG before sprite assembly

`Level/loc_60DE` uses `clearRAM Lag_frame_count,$58`: `$F62A..$F681` includes
`RNG_seed` `$F636`. This runs for stage returns, death/restart and ending Level
loads, not preview or seamless in-place continuation. Clear the retained global
RNG owner at semantic native fresh entry before Process_Sprites; art/title
presentation admission is not the authority for this RAM clear. Preserve the
V-int clock and AIZ vine angle outside this range.

`Random_Number`'s returned folded D0 low word and its swapped stored seed low
word differ: a cleared S3K seed returns `$8010` and stores `$8010B493`. Align
PRE_ROW observers with completed native rows through the actual level counter
and owner call ordinal, not movie-frame subtraction.

Origin: 2026-10-14 S3K parity, fresh-entry RNG follow-up over `ddbc651e0`.


## S3K projectile XY culling marks its SST before clearing

`S3KBadnikProjectile_Init` reads ObjDat and sets shield bit3, then falls through
Main/motion in the same dispatch. `CreateChild2_Complex` does not copy collision
from the parent; it stays0 until Init. `Sprite_CheckDeleteTouchXY` accepts
unsigned coarse X through `$280` and unsigned `(Y-CameraY+$80)` through `$200`,
both inclusive. Its Y window is−128..384, not a visible-screen rectangle or
symmetric margin. Retain the existing declared viewport extension only in X.

The admitted path calls AddList/Draw independently of hurt flags; shield
deflection must not hide the sprite. `Go_Delete_Sprite` sets status7 and the
next code pointer without clearing that SST. The following `Delete_Current_Sprite`
dispatch clears without another move. Capture INIT/pending retirement and replay
both sides of the physical-slot boundary through the full manager: a direct
object update cannot prove that subsequent generic camera culling preserves the
marked record. Declare the native owner's custom lifetime rather than adding a
wait or changing shared culling. Stable ObjectRefId does not encode a dynamic
object's current physical slot; resolve its captured dynamic record for list
association assertions. A pointer-low-byte occupancy label
is not a type oracle; exact RAM code and owning routine resolve it.

Origin: 2026-10-14 S3K parity projectile slice over `85ca2a3c6`.


## Cork fragments keep a0, its typed link, and the prior render phase

`BreakObjectToPieces2` initializes a1=a0 before N−1 checked
AllocateObjectAfterCurrent calls. A partial pool admits a mapping prefix; failure
never borrows a lower free slot. `loc_2A5D8`/`loc_2A6BC` then move a0 once in the
same dispatch through `loc_2A5F8`. Retain the Cork Java identity as a captured
fragment role: CNZ loc_65D46 compares its saved child to this native code owner.
Do not keep an inert parent plus N new fragments or replace its typed link.

MoveSprite2 uses the old velocity on the full fractional long; +$18 is for the
next dispatch. Deletion reads the previous Render_Sprites sign bit, after motion.
The post-camera phase reads Camera_X/Y_pos_copy: fixture mocks must publish
those words as well as physical coordinates. Parent priority word$0080 is
bucket1; the shipped high-byte copy leaves a cleared sibling's word0, while art
bit15 is independent. Each static mapping selects one piece.

ICZ Init stores the subtype nibble directly. loc_2A816 offsets word_2A84C by the
pre-break frame*4; frames0/2/4/6/8 select14/12/10/8/6 pieces and the high-launch
suffix. The bit4 small-floor branch uses word_2A884, including frameA→B. Check
literal branch/table values, partial allocation and both-way recreation; a failed
local approach is setup evidence, not grounds to change native contact.

Origin: 2026-10-14 Cork parity follow-up over `d8025e094`.


## Offscreen waiter sign and release have separate range phases

`Obj_WaitOffscreen` installs an empty $20×$20 mapping; `loc_85AD2` reads its
previous Render_Sprites sign, including Y and copied-camera bounds. The scan sets
bit7 before checking a zero mapping count, so zero pixels do not mean no sign.
A newly installed but undispatched object has not queued that scan. Preserve
inclusive left/top and exclusive right/bottom edges, both placement flip bits,
and the cleared priority word until the actual attribute-loader dispatch.

`loc_85B02` restores the saved operation and RTS before any coarse-X tail. A new
camera cutoff on that release pass cannot erase the object. The undrawn waiter
uses immediate `loc_85AFC` clear; a later `Sprite_CheckDeleteTouchSlotted` tail
publishes status7/Delete_Current code, then clears next dispatch. Keep captured
semantic phases in the owning object and use the existing respawn bridge;
manager culling must not collapse them. Test both-direction recreation across
wait/publication/release/Init/delete markers, not just current visibility.

Origin: 2026-10-14 Rhinobot parity slice over `6fc85aab8`.

Saved continuation slots can later become fixed-point operands. EggRobo's shipped
JSR at `$91518` is six bytes; Wait stores `$0009151E` at `$34`. `loc_91874` writes
only the high Y word there, so `$36=$151E` survives into `sub_86180`'s long add.
Replacing that partial write with a freshly cleared 16.16 anchor loses a real
carry. Establish the residue from the actual caller address/instruction width at
the continuation's initialization boundary, then preserve the existing captured
field across restore. Test public motion at a literal carry and destructive
replay on both sides of initialization. Do not transplant this return address
into another caller/game or infer a route cause from the shared source omission.
Origin: 2026-10-21 EggRobo waiter-fraction correction over `b078214e`; focused
`TestSszEggRoboPresentation` component controls, not a native trajectory capture.


## Multipart SAT order and displayed scroll generation (2026-10-14)

`Render_Sprites` loc_1AEE4 draws the main mapping before loc_1AF2A draws
sub2/sub3. Earlier opaque SAT entries win. For a direct painter path, reverse
the complete group as well as the pieces within each mapping; main-first frame
calls otherwise hide the Tornado wheel behind its later propeller. Preserve
native collection order. Use actual ROM mapping/pattern opacity for overlap
oracles; never mask coordinates selected from an image difference.

The folded S3 eyecatch must make the same distinction for its whole child
group: emit Sonic, Tails, Knuckles, tail during SAT collection, and reverse
that group only for direct painting. Native `$F800` displayed tail frame 8 while
CPU SST already held frame 9; treating CPU state as the displayed generation
would invent animation drift. The 2026-10-17 independent GPU regression
reproduces 70 opaque-overlap differences and the corrected original-RGB
checkpoint matches all 71680 pixels. Convert canonical Full palette RGB through
the actual display range before judging a Limited framebuffer oracle.

A high-background replay also needs the same published scroll as the rear
plane draw, not the CPU deformation produced later in that frame. Rebuild pure
restored output without advancing captured scroll RAM. The S3K ending repair
reproduced both publication and multipart defects at320/800 and retained exact
original native RGB differences as pending rather than fitting color output.
`loc_5E1F0` separately sets Player1 render_flags bit0; its status-facing write
alone is insufficient when scripted object mappings bypass playable mapping.


**Capture every legal palette-timer byte, not only ordinary reloads.**
S3K `Palette_timer` belongs to Sonic and Tails' Flickies, while Tails' body uses
`Palette_timer_Tails`. The rescue wrapper Obj_5D86A writes the former$7F every
pass; only terminal reunion loc_5E4E2 repeats that hold. Holding the body timer
or every reunion routine changes a different native owner. Existing four-bit
companion snapshot packing silently truncated127→15 and126→14; retain source-
legal byte breadth and verify pre-existing flag masks/ordinary representations
when extending an internal packed word. The2026-10-14 ending tests independently
check all three progress values, normal colors, live body cycling, both registry
restore directions and ordinary0/6/15 versus held/released127/126.

## Raw-animation F4 and physical child links retain their own dispatch

The AIZ flare wrapper refreshes numeric parent3, calls its routine, then draws.
Init only loads attributes/script and returns; Animate_RawMultiDelay starts at
cleared cursor/timer0, skips the first pair, and advances on signed underflow.
F4 calls Go_Delete_Sprite; that dispatch still draws the last frame, while the
next Delete_Current clears the physical slot. Premature clear changes a later
AfterCurrent pair even if its firing clock already matches.

Callers can use the terminal return as an animation advance.
`loc_84600` (sonic3k.asm:177706-177711) returns `d2=-1` after the
callback, and `loc_845CC` (sonic3k.asm:177678-177683) clears the cursor.
Mushmeanie's `loc_8DB64` (sonic3k.asm:193668-193677) still subtracts
three from Y on that pass. `loc_8DBF8` (sonic3k.asm:193728-193736)
uses offset-table index zero after the reset. Check both the setup
callback and the original caller's remaining work before returning.

Refresh_ChildPositionAdjusted has no destroyed-parent gate. Read the current
physical SST XY/lower-two flip bits and signed offsets; a cleared slot is zero,
a recycled verified header is its new data, and unknown nonempty residue must
not silently become zero. Capture the numeric parent link and raw state, recreate
from ctx.spawn without a nearest-parent seed, and test moving metadata plus
live/cleared/recycled restoration. A declared inert boss checkpoint must publish
its native lastUpdatedVIntRunCount for real children to execute; idle child
vectors cannot certify motion or constructor metadata.

Origin: 2026-10-14 AIZ flare parity slice over8f7ec20a1; asm137029–137047,
177300–177332,177563–177617,179136–179140.


## Shot INIT can preserve a misleading primed animation sequence

AIZ common and Falling shot Init load attributes/script and Draw/RTS without
movement. Cleared Animate_RawNoSST cursor/timer advances on the first ordinary
movement; a wrong birth move plus a primed delay can accidentally publish the
same frames. Correct both owners together, using the exact ROM bytes. Obj_Wait
expiry follows movement/animation; StartPause and Launch preserve script30,
cursor and timer, so a new phase must not reset the raw delay. Test stationary
birth, zero-versus-underflow dispatch and the first post-pause mapping separately.

Origin:2026-10-14 AIZ shot INIT slice over6932189b9; asm137065–137126,
137474,177341,179640.


## A shared shot factory must retain both native live graphs

Common AIZ barrel shots can belong to the cutscene or fight boss. Searching only
the fight type drops legitimate cutscene objects; nearest-barrel inference after
camera-relative launch can select another graph and corrupt immutable metadata.
Use a pure ctx.spawn shell with no SFX, allocation or animation advancement,
then capture exact logical live parent/barrel ObjectRefs for phase-two hydration
before dispatch. Test distinct graphs, movement, every spawn field and complete
restore/replay. This proves exact live dependencies, not numeric parent reads
after physical slot reuse; keep that pressure contract separate.

Origin:2026-10-14 AIZ shot recreation over a06056a0b; asm137110,137450.


## Obj_Wait tail-jumps are callbacks on the current dispatch

AIZ WaitAfterShot calls Obj_Wait, then tests byte39 every pass. On word2E signed
underflow, Obj_Wait jumps to callback34 and returns to the caller's tail. Execute
FireShot's timer publication, signed-byte decrement and checked child allocation
immediately; scheduling a future firing state adds a pass and delays Return.
The fourth callback allocates before its negative-counter tail selects Return.
Qualify zero-versus-underflow and same-pass closure through ordinary activation,
then restore/replay both boundaries. First raw animation/FireLoop timing is a
separate owner and must not be fitted to compensate the callback delay.

Origin:2026-10-14 AIZ barrel callback over829588298; asm136996,137010,177949.


## A byte reused by a later routine remains one captured field

AIZ barrel FireLoop/FireShot and SetShotPosition share native byte39. Splitting
burst count from position cycling changes the first drop column even when every
burst time matches: fourth fire leavesFF; unsigned +4 wraps3, then masksC to0.
Keep one unsigned captured byte and use signed casts only at owning signed
branches. Test both-facing literal columns, negative writes seen by the wait
tail, byte wrap and restore/replay across the role change. A Java -1 oracle is
not the underlying native byte valueFF.

Origin:2026-10-14 AIZ byte39 slice overa0b70f969; asm136991,136996,137688.


## A nondrawing controller still owns and dispatches a real SST

AIZ's ChildObjDat cutscene explosion creates Obj_BossExplosionSpecial as a real
AfterCurrent actor. Replacing it with a parent-ticked helper changes slot
occupancy, child scan origin, RNG ordering and recreation even without pixels.
Special writes physical camera+160/+112 and wait2, then tail-enters Obj_Wait in
Init. Preserve subtype02's39 attempts, consumed allocation failures, low/high
random words, child-owned sound and terminal marker before next-pass clear.
A cleared-parent gate is absent for this independent Obj_Wait operation. Apply
native act-clear ownership separately, and test real admission/metadata plus
manager and RNG restoration. Helper-only draw counts cannot prove composition.

Origin:2026-10-14 AIZ physical Special owner over6661b9b8b; asm136870,137926,
176661–176835. Shared legacy helper consumers are outside this local repair.


**PalLoad line suffixes are zero-based.** Native `PalLoad_Line1` ($85940,
sonic3k.asm:180128) selects `Normal_palette_line_2` and copies16 words. Ending
loc_5DD0E/loc_5E984 therefore load Pal_SmallPlane into engine line1, preserving
player line0. Reading the helper name as a one-based label corrupted both
lines and the small island figure. Literal destination/retained-line tests
and full viewed frame comparisons caught it; retain CPU versus published
CRAM separately, since a matching counter or later-produced palette does
not prove framebuffer pixels. Origin: 2026-10-14 ending v5 follow-up over
a66ccb0cbd62febf5618c1867c93e7e4d2172577.


**Playable mapping order must distinguish native SAT and painter output.**
Render_Sprites/sub_1B070 emits mapping pieces in their ROM order; the first
opaque piece wins. PlayerSpriteRenderer's painter path must reverse complete
pieces, like PatternSpriteRenderer, while SAT collection stays forward and
head masks keep each original piece index. A Tails C4 pose had34 differing
shoe pixels despite identical published native/engine patterns and CRAM.
Independent opacity oracles and flip×SAT/painter controls reproduced the
actual owner; full-world/pixel replay and S1/S2/S3 head-art consumers qualify
the correction. Compare original RGB separately from logical palette indices.
Origin: 2026-10-14 ending v6 over bf7361a3a3ce2b6fc71256fc2059c29d8402f163.


**Continuation DBEQ state can belong to a preceding palette helper.**
At SSZ loc_57D18, CreateNewSprite4 receives Player1 in A1 and the D0 word
left by sub_45866, not the standard allocator's full-table count. Native
byte39 divides the ROM light writes; word3A is the byte offset into word_4670C.
Keep both captured. The native occupied collision-reset slot2 is not empty
merely because the engine executes it implicitly. Scan through the carried
budget, count live zero-ID owners and respect held slots; do not replace this
local continuation with a shared allocator or fitted frame delay. A helper in
slot3, behind parent4, naturally first runs next pass; higher pressure slots
can run this pass. loc_57DB6 checks active byte38 and index3A before the final
sub_45866 fallthrough, so writing cycle zero does not delete until next dispatch.
A fixture which preloads placements must assert the execution relationship,
not pretend its controller occupies the independently observed cold slot4.
Palette checks must advance real ownership epochs. Source: native allocation
observer72373 and2026-10-14 arrival qualification on558e74833; palette asset
words remain ROM-backed rather than copied from the disassembly.


## A callback's Go_Delete marker does not clear its own outer draw/touch tail

AIZ FallingShot dispatches its routine, then tests grandparent status7. Floor
impact marks the shot itself, but that new bit does not satisfy the grandparent
gate: the live-parent wrapper still adds touch/draw, and the next code-owner
dispatch clears its physical SST. BossExplosionHitbox Animate similarly returns
from F4/Go_Delete to Draw_And_Touch, retaining the final mapping/collision pass.
Capture the terminal marker separately from destruction, and never substitute
an immediate expire or a pre-routine parent test. Its cutscene Init compares
the barrel operation and clears collision; seven Hitboxes copy that parent
byte, retain their own stagger, and use low art priority without generic Init
explosion sound. Clear raw cursor/timer on F4 while retaining the mapping byte.
CreateChild1's child subtype02 is independent of the barrel subtype0/2/4.
Qualify pure complete ctx.spawn shells, live links and forward/reverse world
replay; logical links alone do not certify recycled physical-parent pressure.

Origin:2026-10-14 FallingShot slice over1db1ebd89; asm137450–137586,176923,
177563,178041,179136. Native Go_Delete marker versus next physical clear is
visible at actual seg2 rows3067/3084; the latter remains the common-shot owner.


## A hidden Draw_Sprite does not own a MoveWait lifetime

AIZ common BarrelShot MoveWait runs Move_AnimateRaw_Wait then Draw_Sprite.
Launch arms Go_Delete with a word60 wait; underflow completes move/animation,
marks the code/status and still draws. Clear only on the next code-owner pass.
Adding isOnScreen128 to the timer branch fits the locked-camera path while
inventing an earlier retirement when the camera changes. Prove actual+copy Y
versus merely copied Y, and isolate the first hidden update from the final
marker assertion. Preserve manager culling and captured raw/position/marker
state; test two-way graph and full-world replay around physical release.
Low routine-code bytes at a scene boundary cannot distinguish actor families;
resolve full pointers and the publication clock before fixing the next context.

Origin:2026-10-14 common SIMPLE marker slice overcf19f8506; asm137079,137091,
179136. Actual seg2 row3084 marker is repaired; next presence disagreement3244
is transition-context evidence rather than proof of a particular teardown bug.


### AIZ Load_Level retains the scene; status7 defeats stale edge balancing

AIZ1BGE_Finish reads level resources without clearing Object_RAM. Its normal
Offset_SomeObjects branch scans no slots; active SuperTails scans only102..105.
Do not destroy the old cutscene graph on that seamless reload. Its End writes
Go_Delete_Sprite_2/38bit4 and child Draw tails mark their own code before next
physical clear. Debris StartMove only replaces code/RTS; moving-state alone does
not grant that dispatch a draw. The retained transition floor writes X7FFF and
Delete_Current then still calls SolidObjectTop. Its statusbit7 makes native
Sonic_Move skip object-edge balance; use the existing object semantic rather
than resetting player facing or changing shared collision math. Exact source,
negative/replay evidence and pending composed RESULTS dependency are in the
2026-10-14 s3k-monkey-dude-sst audit; this local owner proof is not a whole trace
or cold-route pass.


## Spawned donor art keeps its native palette line

The 2026-10-14 Chaos revision exposed wrong-colour CNZ bumpers and SOZ ghosts
in AIZ. A correct donor pattern sheet is insufficient when its native mapping
still indexes the host act's CRAM. `Obj_Bumper` selects CNZ Misc + `$13`, palette
2 (`sonic3k.asm:68868–68900`); `Hyudoro_init_tbl` selects ghost palette 1
(`sonic3k.asm:196169`). Do not apply SOZ darkness to that line: `AnPal_SOZ2`
updates `Normal_palette_line_3/4`, engine indices 2/3
(`sonic3k.asm:3524–3582`), while the ghost's index 1 stays in `Pal_SOZ2`.
Read runtime colours from the verified ROM, and preserve host/donor consumers
with an owner-scoped private palette projection. Retained SAT records must keep
native palette bits and semantic donor ownership, never a leased GPU row number;
restore may allocate banks in a different order. Check actual ROM-backed pixels
at native/wide viewports and unchanged ordinary actors, not only loaded art.

**KosM completion is a queued DMA, and equal descriptors are not FIFO identity.**
Process_Kos_Module_Queue waits for the complete direct FIFO, then calls
Add_To_DMA_Queue. The paired production pattern facade must wait for the actual
submitted child receipts and publish only at a supported VInt. Keep receipts
after parent claim and capture pending DMA separately from presented memory.
Two identical source/destination entries need their admitted native FIFO
position; Java identity is lost on copied snapshot restore and descriptor-only
matching lets an unpaired predecessor borrow a later job's readiness. Shift
only at actual archive retirement. Preflight both banks before admitting a
global producer so failure cannot leave unpaired physical work. Preserve
initial resident ingress separately: correct new upload timing does not prove
retained pre-upload VRAM bytes. Origin: 2026-10-14 ending transfer69e4f51.


## A ROM bank must preserve both resource ownership and the steady draw contract

Slot layouts/start words and prize/reel/cell-animation tables belong to the
active immutable ROM reader, not copied disassembly arrays. Preflight all banks
before mutating bootstrap state; terminate animations at their first zero.
Explicit synthetic banks belong only to pure test fixtures. Public defensive
array getters can still allocate on every draw: give package-owned read-only
consumers stable immutable views and retain the independent allocation oracle.
Origin:2026-10-14 Slot resource repair over0a05aa118; native SlotBonusLayout,
Slots_CycleOptions, sub_4C7A2 and sub_4B592.


## Recreation probes do not supply structural art selectors

ObjectRewindDynamicCodecs may construct a harmless default instance before
calling recreateForRewind. TeleporterBeam's parent-null constructor selects
HPZ art, while native Obj_57C1E selects the SSZ art bank. Reading that probe's
final artKey recreated equal motion/child RAM with invisible columns. Capture
the owning art selector in the per-object extra and construct from that value;
fail closed if it is absent. Native Obj_TeleporterBeam's default art word is
make_art_tile(ArtTile_SSZMisc+$88,3,1); loc_45908 changes HPZ to priority0.
SSZ transport and fully expanded arrival retain priority1 independently of
bucket1. Five-width whole-world replay and a literal harmless-HPZ-probe negative
verify both the structural art and the publication, not merely object counts.
Origin:2026-10-14 SSZ sky496→304 prepared tiles on17b47cb48; asm91244–91265
and116772–116786.

### AIZ results keep a real title SST, not a reset countdown

`loc_2DD06` replaces results code with `Obj_TitleCard` and returns; Init retains
that physical owner. Create polls global `Kos_modules_left` before checked
after-current allocation, preserving retry or admitted prefix. Real table
children write `$34` even on their final `$10` move. The lower parent clears
that latch and returns before a later stationary poll clears rings/timer.
Wait2's90 and `$30`/prior-render retirement belong to that graph. A slotless24/
VBlank correction can reset rings early while player physics matches. Pure
recreation keeps exact parent2/ctx.spawn, not another results owner. Complete
actual initial lease and admitted enemy FIFO before declaring later results;
an empty fresh-SST query alone does not prove completion. [Native graph and
strict closure](../../../docs/architecture/audits/trace/2026-10-14-s3k-monkey-dude-sst.md#aiz-retained-resultstitle-sst-and-real-child-latches--2026-10-14).


HCZ's carried reload uses the same `loc_2DD06`/Wait owner: an original-BK2
instruction observer sees slot15 retain children16/18/19/20, the act child's
final move still writes$34, the next parent clears it, and only the following
poll clears rings. Carry the existing NATIVE_WAIT_GATE semantic intact through
request normalization; clamping it to zero silently selects a countdown. A
real allocation-hole component test restores/recreates every world key twice.
[2026-10-17 HCZ observation and bounded closure](../../../docs/architecture/audits/trace/2026-10-14-s3k-monkey-dude-sst.md#r4-retained-title-parent-and-child-movement-latch--2026-10-17).


## Same-SST code replacement must detach the obsolete Java handle

Obj_HiddenMonitor loc_83760 changes the current SST to Obj_Monitor without
freeing occupancy (sonic3k.asm176074–176099). Installing a new Java owner at
that slot while the old handle still owns it lets its manager destruction tail
free the live replacement. Use the existing detachSlotForTransfer before
addReplacementAtTransferredSlot. Prove the old handle is detached, the new
physical owner remains unique after cleanup, and the next allocation skips its
occupied slot; capture/restore both sides and replay the full registered world.
Do not conceal duplicate physical owners by selecting a convenient list entry.

## Historical spawn guards survive legitimate owner retirement

A captured one-shot guard can mean that an event already happened, rather than
that its actor must remain live forever. AIZ's `AIZMiniboss_SpawnEndSign` reuses
its owner as `Obj_EndSignControl` (`sonic3k.asm:137460–137463`); after the native
results/title handoff, `Obj_EndSignControlDoStart` calls `Change_Act2Sizes` and
`Delete_Current_Sprite` (`:180420–180424`). Clearing `minibossSpawned` merely
because that actor is absent corrupts valid completed history on rewind.

Distinguish such history from an active sequence that still requires a live
driver, such as a camera auto-scroll lock. Preserve the captured history; retain
separate liveness recovery only for an invariant that actually requires it.
Test completed/no-owner, uncommitted and active/recreated states independently,
then compare the actual reached prefix and its ordinary forward replay. Compare
all registered keys with the existing semantic diff, and name any normalization
rather than advertising unrestricted byte equality. Origin: Second Strike
continuation19119 and focused red86205/green42171, 2026-10-16.

## Fixed teams can still register native ability objects

Sonic's first ordinary status update can register its existing persistent
InstaShieldObjectInstance. A solo roster therefore does not imply an unchanged
ObjectManager population. The owner can legitimately have no ObjectSpawn:
log class, slot and ObjectRefId before asking for spatial coordinates. Keep it
in complete tuples, slot multisets and rewind comparisons. If a fixture admits
this initialization, identify the exact pending handle and assert that it is the
only population delta, rather than excluding a class from the comparison.
Second Strike ICZ92726 exposed the bad gate;28579 measured the same registration
in WARNED and STOCK (slot100/dynamicId8), 2026-10-16.

Standing entry also needs both native feet, not just the centre column. In that
ICZ lane, centreY1EF gives opposite-foot distances1/-1; centre1EE gives2/0 and
remains still through ordinary updates. Count setup-only calls separately from
Level/V-int advances. A correct floor query or an unlocked boot is not proof
that the first ordinary object pass has completed.

Rewinding the world does not rewind an external observer's previous population
or phase memo. ICZ97772's first replay event line reported roster/phase changes
from its future memo while complete tuples and every registered key matched.
Restore the observer memo separately or label that restoration event; do not
exclude real objects or snapshot entries to suppress it. The same fixed input
policy can also emit different pads after native outcomes diverge: WARNED landed
on call147 and selected braking on148, while STOCK remained airborne/neutral.
Compare actual pad masks before claiming identical-input control coverage.

## Historical interaction pointers do not prove current support

Native terrain attachment uses two current, rotated foot results. An arbitrary
future point queried world-DOWN is not a prediction of the next native state on
a curve (AIZ29024/81356). Native angle rounding is asymmetric and includes exact
`$20/$E0` ground boundaries; a narrower author guard is not a ROM rule. Landing
can also change groundMode after the current scans, so the last sensor direction
can still describe the preceding mode. Preserve the observation phase instead of
forcing a rescan or declaring native support invalid from a newer mode alone.

Do not require both scan distances to satisfy the native selected-foot bound.
Player_Angle chooses the nearer signed result. AIZ45291's RIGHTWALL pair15/1
selects1 within its positive threshold5 (`abs(yVel>>8)+4`); the farther15 is not
lost support. A stronger two-foot recovery-endpoint check can remain separate.
Native slope slip may also rearm moveLock without settingAir; preserve that
control state rather than changing physics or lengthening a failed witness.

S3K can clear Status_OnObj while preserving the last interact address. An input
author must use current OnObject and the manager's actual rider/standing relation
before deciding that a platform supports the player; a non-null historical Java
latch alone must not suppress terrain probes. Do not clear native history to
repair the observer. Second Strike AIZ29449 retained a prior platform pointer
while walking on terrain, 2026-10-16.

When authoring a normal S3K roll, SonicKnux_Roll requires held Down, neither
Left nor Right, and abs ground speed>=0x100. The generic Sonic threshold0x80 is
not this rule. Crouch animation does not shrink the S3K touch box; Down+Right
cannot initiate that roll, and Down+jump can jump first. Observe the actual
rolling state and native radii7/14 before treating a response as acquired.
Source availability and geometric clearance are not executed survival evidence.

## A horizontal clearance guard is not a two-dimensional contact

An author's body-X guard can reject two vertically separated bodies. AIZ49520 stopped
at8722/1355 in RIGHTWALL mode because its rotated body startedX8703 while the
log's draw extent ended8704. The radius envelope startedY1346 and the inferred
engine container1345, below the original mapping's1344 bottom; native solid and
hurt-touch X gates were separately clear. Preserve that failed author witness,
but do not report its guard as a native hit. Rotated radii, engine width/height,
ROM mapping-piece bounds and opaque rendered pixels are different measurements.
Use current/prior native geometry and both axes for contact attribution, keep
actual health/support observations, and qualify the recovery endpoint separately.

## HCZ conveyor end markers do not each own a live actor

HCZ1 originals99/116 are two loading markers for one subtype04 belt, and100/117
likewise share subtype14. Obj_HCZConveyorBelt deduplicates by the full subtype;
04 and14 remain distinct owners. Require the genuine initialized representative
with canonical marker metadata, current bounds/Y and a managed slot, rather than
one live actor per marker.31538 observed99/100 while116/117 were absent. Its
shared load bytes were false, so those bytes alone are not an actor-identity
proof. Native ID3E is non-rendered conveyor logic; ID68 spinning-column art or
dimensions cannot establish its body, motion or clearance.


## A late owner callback cannot clear an earlier physical parent

S3K `Child_Draw_Sprite` reads the physical parent SST's status bit7 after the
child routine. `loc_85094` and `Go_Delete_Sprite` publish that bit plus a later
`Delete_Current_Sprite` dispatch; they do not immediately clear the record.
An authored owner can run after its lower-slot native body and higher linked
arms. Immediate destruction then clears the parent before the arms observe it;
setting the ordinary pending flag late is also too early, because the next
body dispatch clears before the arms run. Capture a distinct withdrawal request,
consume it at the body's own dispatch, retain native pending status for that
whole pass, and clear on its following own dispatch. This is slot ordering,
not an arbitrary frame delay. Prove requested/published restore and replay,
all linked children, idempotence and actual reuse of the freed physical slot.
Keep already launched independent projectiles on their own lifetime. Do not
hide an orphan by inventing empty fields for an unsupported replacement owner.
Origin: AIZ tree25/body4 with five higher arms, current-prefix34784 SkidDust slot4 abort;
focused75404's setup failure and corrected29965 lifecycle cases, 2026-10-16.


## Multipart parents and allocation holes survive simplified result graphs

`LevResults_DisplayScore` keeps its mapping-frame1 parent zero plus seven BCD
children; clearing `mainspr_childsprites` removes only the children. Native
`Render_Sprites` draws that parent first, and the first opaque SAT sprite wins.
A GL painter reverses the complete row group and each mapping, not just pieces.
A declared results twin exposed420 geometry pixels and then30 overlap pixels;
ROM-backed geometry/raster oracles and17 original-RGB checkpoints separate them.
Do not assign a later actor the first slot after an initial table by counting
rows. Conditional rows may already have deleted themselves. In the ordinary
won/all-seven product, `loc_2EAC8` frees failure-message43 before the continue
allocator scans; the icon takes43, not49, and both reveal tables preserve it.
Trace the actual allocator and deletion branches before changing lifetime.
Origin: S3K seven-Chaos results investigation, Root57774b451 plus correction,
2026-10-17. The parent/priority/allocation lessons apply across games; the
specific slots and conditional branches belong to this S3K product.

## Special-stage projection and shadow operators

`sub_953E` projects native player height/depth through ROM ScalarTable2 before
signed DIVS. A ground screen offset plus linear jump scaling loses both integer
truncation and perspective; P1 and P2 also have different depths. Load those
scalar bytes through the ROM pipeline. `Draw_SSShadows` uses fixed screen
coordinates and palette3/index15 shadow operators behind the ordinary SAT,
not opaque black art tied to the jumping body. Its first regular-loop publication
is absent from the boot fade and must rewind with the presentation phase.


`Map_SStageSphere_` has19 pointers even though Draw_SSSprites admits only0..15;
10/11,12/13 and14/15 deliberately alias the same pieces. Equal geometry across
successive perspective depths is shipped data, not a linear shrinking formula.
Read the ROM pointers, including their signed piece offsets and column-major
art. Native frame-end SAT/VRAM separates mapping defects from composition:
fixing those aliases reduced the actual stage picture330→46 pixels, exposing
low-priority far-sphere/overlap behavior as a separate remaining gap. Never
reshape the reference or fit the asset mapping to hide it. This table is S3K;
the pointer-alias versus inferred-geometry lesson applies across games.
Origin: Root Blue Sphere original-RGB mapping comparison,2026-10-17.


## Keep the Hydrocity miniboss water slot through sign handoff

`Obj_HCZMiniboss` (sonic3k.asm:139294-139304) allocates the column before
the post's next orbit. An inline effect steals an update from the second
bonus star. A reservation freed with the boss also ends a pass early.
`loc_6A636` (sonic3k.asm:139945-139952) arms deletion on the water child.
Check its next dispatch and rewind both sides of the handoff. Compare
stars by birth order for a standalone entry and by slot after the full
predecessor history. See `TestHczMinibossWaterChild`.

## HCZ carrier targets and release-owned camera bounds

`loc_6A80C` captures `Camera_X_pos + $A0` once in the carrier word `$3A`;
`sub_6A916` compares that word on every swing pass. Persist the captured target
for each native player and rewind it with that carrier. A camera move after
capture is a useful disconfirming regression for a recomputed target; restore
and forward-replay the actual manager/player/camera snapshots through release.

`Change_Act2Sizes` stores HCZ2's sizes but explicitly skips applying HCZ's
current X bounds. P1 release at `loc_6A8AE` creates `Child1_Act2LevelSize`, whose
children own the later widening. An engine reload that overrides current X
bounds must also retain the X easing targets until that owner runs; leaving the
new level's targets active releases the lock early. Keep the real stored act-2
sizes available to those children. This is an HCZ owner fact; the captured-read
and current/target-bound distinction is reusable across games.
Origin: retained HCZ repair `b6c4898e2`, merged with Root at `b9c1c8b3d`,
2026-10-17; native owners verified in the locked-on disassembly.


## Physical pointer replacement and literal allocation primitive at AIZ defeat

A retained allocation cursor is insufficient if the Java flow still dispatches
from a later auxiliary SST: a lower sign then misses its native birth-pass INIT.
`loc_68C02` calls Obj_EndSignControl in the same physical a0; use the existing
slot-transfer/replacement lifecycle, then beginNativeReplacement. Keep independent
SongFade and subtype-$10 explosion controllers alive across that replacement.
Wait_FadeToLevelMusic uses global AllocateObject, whereas the engine helper named
spawnDynamicObject is AfterCurrent. Use existing spawnDynamicObjectLowestFreeSlot
for this caller; a naturally freed lower hole must wait until the next scan.

Follow tail calls through fallthrough writers: BossDefeated_StopTimer falls through
BossDefeated, which writes literal$3F to$2E. The rejected 'invented63' hypothesis
missed that writer. Preserve64 later decrement/branch passes, fresh$77 and results90;
remove displaced-entry compensation only with the actual poll/physical owner.
Full slot_dump can establish occupants that filtered object_state omits. Read the
bound ObjectManager Vbla clock, actual phase/LF/execution/cursor independently;
an unbound timing facade's0 cannot prove object timing.

Origin: AIZ R3 on7ed6ba5b8,2026-10-17; skdisasm pin
044fa46725c71187399e13f5ddb70e11d32dc024, sonic3k.asm137287–137292,
137455–137458,137826–137869,179742–179759,180900–180913. The physical dispatch,
allocator-name and fallthrough lessons apply across games. Native debris/full-SST
and the alternate's newly exposed ring1/2 frontier remain separate unqualified
obligations; see the existing AIZ2 matrix's R3 record.


## Freed animals consume a previous render flag, with zero render height

R5 AIZ allocation attribution (2026-10-17) found ordinary subtype0 Obj_Animal
in native SST5 retiring9375 while the engine kept the same animal until9418.
That occupied a hole later used by PathSwap, decor and camera-worker owners;
changing the allocator or fitting ring phases would hide the wrong lifetime.

At skdisasm044fa46725c71187399e13f5ddb70e11d32dc024, loc_2C9E0 polls
render_flags bit7 before MAIN motion; loc_2CA68/loc_2CAD0 poll after walk/flight
work. Init draws and returns first. Render_Sprites (36376–36417) publishes the
bit from copied camera words: signed16 X, width8, rightedge0 inclusive and
leftedge320 excluded. Animal init writes collision y_radius=C but leaves
height_pixels=0, so Y is centre-only: unsigned `(y-copyY)&Screen_Y_wrap_value`
must be below224. S2's approximate32px band and a fresh64px lifetime margin
are different contracts. Keep the flag and first-init scalar captured through
recreation; do not recompute the prior flag while restoring a world.

The independent component uses real allocation and ROM terrain for natural
pop/landing/flight and next-pass hole reuse, copied-camera/vertical-wrap edge
cases, and twice forced whole-world recreation/forward replay. Shared nonzero
animal subtypes have additional player-relative branches; ending/capsule animal
owners are separate. Neither is certified by the subtype0 correction.


## Child_DrawSprite2 lifetime is separate from defeated-parent touch gating

AIZ normal body/arm/three barrels remain live through the defeated parent's
64-pass fade wait. Child_Draw_Sprite2/Child_DrawTouch_Sprite2 consume parent38
bit4, install Delete_Current and clear on the next own SST entry. Status7 only
suppresses body touch; loc_686E8 still runs Animate_Raw, while loc_68C12 runs its
own barrel routine and may create a flare/FallingShot even on the flag-observing
replacement pass. A formerly immediate parent cleanup can mask both wrong gates.

Use a captured physical parent slot and only known consumed x/y/render/$38/status
fields across same-slot control replacement, with native bclr1 supported before
the tail. Do not retain an unregistered Java boss or fabricate unknown full RAM.
FallingShot runs its own INIT/motion before reading physical grandparent status7;
a final-pass birth needs that same retained-header contract. Test active routine
work as well as occupancy, naturally allocated holes, pending deletion and twice
forced whole-world recreation before/after replacement. A default Sonic scene
cannot qualify the Knuckles-only natural barrel activation branch.

Origin: AIZ R7,2026-10-17,skdisasm044fa46725c71187399e13f5ddb70e11d32dc024,
loc_686E8/68720/68C12,Child_Draw*Sprite2,Go_Delete_Sprite_2,Obj_EndSignControl.
Independent body/barrel red-first controls and the AIZ2 matrix record the exact
line ranges, rejected inlet assumptions and bounded replay closure. No allocator,
ring phase or general boss-dispatch rewrite follows from a later slot mismatch.


## Bumper score credit, popup allocation and the zero-respawn branch

`sub_32F56` / `loc_32FC4` (locked-on `sonic3k.asm`, pinned skdisasm
`044fa46725c71187399e13f5ddb70e11d32dc024`) tests the `$8A` hit-credit cap
only when `respawn_addr(a0)` is nonzero. A zero address branches directly to
`HUD_AddToScore`, then `AllocateObject`; allocation failure loses the popup,
not the score. An unconditional Java ten-hit counter does not model that path.
The popup receives the bumper centre and mapping frame4. Existing S3K points
must also carry `Obj_EnemyScore`'s priority `$80` (bucket1) separately from
`make_art_tile(ArtTile_StarPost,0,1)`'s high plane bit; ROM-backed mapping art
alone does not override the render consumer's object header defaults.
Origin: 2026-10-17 bounded Pachinko popup producer task over Root28fd18de8;
real-contact old-red and twice-recreated whole-world lifetime evidence are in
`docs/architecture/validation/levels/s3k-bonus-stage-transitions.md`.


## Encoded collision word pointers can select ROM or adjacent resident assets

Find_Tile_BG/FG ($EFB6/$EFF0, sonic3k.asm19151–19201) adds unsigned word X>>7
to an encoded layout pointer, then MOVEA.W sign-extends the selected byte
address.0000–7FFF selects ROM, not FF0000 RAM. After reading that byte, the
separate ChunkAddrArray calculation deliberately retains D1's FFFF upper word
for128×128 definition RAM. Do not merge these two address-space operations.
A zero row pointer may therefore read current ROM bytes; width modulo, an empty
row default, and treating every word as RAM can all yield plausible wrong data.

A negative column can instead spill from layout8000–8FFF into live16×16 data
at9000. The selected128×128 descriptor may come from a prior level's unwritten
destination tail: HCZ2's shorter load preserves HCZ1's703E=0179. Trace both ROM
producers and exact write extents; a cold target load cannot prove residency.
Use immutable production asset carry and coherent map/definition mutations,
with per-game restoration metadata and two forced whole-world replay controls.
Observation RAM and trace rows never supply gameplay bytes. Unknown regions
remain explicit limits. The reviewed safe ROM refusal was hit by the original
route before HCZ; supporting aliases requires current-ROM pipeline ownership,
not hardcoded observed zeros. Origin: HCZ R9/R10, e757 epoch, dated trace audit.


## Slot row preparation is not VInt_DrawLevel publication

`Slots_BackgroundEvent` (skdisasm044fa46725c71187399e13f5ddb70e11d32dc024,
sonic3k.asm:119193 onward) starts with +$400 and takes `bpl` even for zero.
Its `sub_4ECAA` rows prepare Plane_buffer_2. The visible row copy belongs to
VInt_DrawLevel after Process_DMA_Queue/SpecialVInt_Function; next scroll update
is not an equivalent publication boundary. DMA-only lag and output rebuild do
not provide DrawLevel authority. Reusing the same physical service token must
also reject work queued after its first service, not merely an empty queue.

Capture pending and published visible data together. A scalar-only snapshot can
restore the queue but replay from a later Plane B, failing complete-world forward
equivalence. Use the existing plane capture/restore owner and immutable/COW
values: retain the initial baseline and replace it after real writes, invalidating
on actual manager/level/runtime identity. Defensive accessor clones alone should
not cause an entire retained-plane copy in every rewind tick. Test unchanged
value reuse, caller mutation and two forced world cycles around both boundaries.
Origin: bounded Slot R2 over Roote8f2,2026-10-17; exact native phase controls,
rejected next-update draft and original-RGB residuals are in the existing bonus
transition validation matrix. No claim of complete RGB parity follows.


## Slot cell order and opaque black require different checks

Native Slots_RenderLayout/sub_4B490 (skdisasm044fa46725c71187399e13f5ddb70e11d32dc024,
:98271–98343) appends row-major cells to the linked SAT. Earlier opaque pixels
win. Slot's non-SAT direct painter must traverse cells in reverse while preserving
PatternSpriteRenderer's existing piece traversal within each frame. A correct
within-frame reversal does not fix inter-cell ordering. Nonzero palette indices
remain opaque even when CRAM maps them to RGB black; only pattern index0 is
transparent. Retained native row1017's SAT13/14 $63E4 black/blue overlap is the
concrete witness. Map_SB_ColoredWall frame11, not1, supplies $A9+$33B=$3E4.

An actual-ROM GPU test must flush its pattern batch and distinguish requested
fade clear from displayed CRAM publication. A magenta clear plus controlled
nonzero black/blue palette makes opacity explicit without treating fixture
setup failure as the intended old-red. Keep capture comparison in the original
pixel domain: this bounded correction recovers137 pixels across five fixed
pictures, while the larger578/267 components remain unchanged and unattributed.
Origin: Slot R3/R4,2026-10-17 over670cf; exact failed setup, genuine old-red,
source hashes and residual limits are in the existing bonus validation matrix.


## Results wait assertions must follow the production handoff

`loc_2DCC0` writes literal90 before falling through into
`Obj_LevelResultsWait2` (skdisasm044fa46725c71187399e13f5ddb70e11d32dc024,
sonic3k.asm:62715–62730). After physical EndSignControl ownership is modeled,
a test must not reflect a removed compensation constant or manufacture a
results object with the former13-entry adjustment. Start the declared
production EndSignControl component, let normal allocation/signpost/art/tally
reach Wait2, then observe its first fallthrough, retained89th entry and90th
transition without private timer/routine writes. This is a test migration, not
a reason to retune the literal runtime wait. Origin: bounded R5 smoke repair,
2026-10-17; actual production inlet passes, existing full fatal/handoff replay
coverage remains qualified only at its recorded R7 epoch.


## Resident pattern provenance is not decoded chunk capacity

ICZ1BGE_Transition on skdisasm044fa467 calls Load_Level (layout-only copy), then
LoadSolids (current collision pointers); neither clears Block_table. A deferred
constructor may decode129 entries while retained128 definitions reference687,
causing validation to allocate688 Chunks. Those empty placeholders are not ROM
pattern writers. Carry only known native8byte groups within Block_table1800bytes,
apply target ROM writes over them, and decode with target collision tables rather
than copying predecessor metadata. Keep unknown gaps distinct from real zero writes.

Provenance must follow geometry COW, collision-only updates, value snapshots and
whole-world restore. An owned688-entry opaque snapshot temporarily overlaid to718
must restore its saved extent too: prefix-only restore leaves temporary717 falsely
known. Preserve external full-state prefix semantics separately. Private geometry
markers and immutable sparse values can avoid changing public snapshot contracts.
Async prepared builds lack predecessor identity/generation; do not silently reuse
this synchronous inlet there. ICZ R11 (2026-10-17,077767+repair) proves the handoff
and opaque counterexample with independent old-reds and twice-restored replay;
see the existing ICZ1 matrix. No trace/observation bytes supply gameplay assets.


## Cached offscreen release can preserve the object's standing latch

HCZSpinningColumn sub_32784/loc_327FC checks the held player's cached render_flags
sign before routine and standing. loc_328AC sets Air/priority100/control0;
loc_328BE clears only held. Neither release clears OnObj or velocities. Active
!standing branches directly to ClearHeldFlag, preserving control; inactive
capture checks only this column's standing bit, with no positive-control3 gate.
SolidObjectFull's offscreen P2 return precedes Full_1P, retaining native standing
without publishing a new contact callback (skdisasm044fa46725c71187399e13f5ddb70e11d32dc024,
sonic3k.asm sub_32784/loc_327FC/loc_328AC/loc_328BE and SolidObjectFull).

Use the existing managed hasObjectStandingBit(player,this) for that native bit,
not callback freshness, player-only OnObj or another object's sticky interaction.
Keep unmanaged callback compatibility separate. Do not reuse a generic release
that clears OnObj, reject retained positive control on inactive capture, or
recalculate fresh visibility to bypass the existing cache-validity contract.
Changing control bit1 may release its engine mapping-ownership projection while
preserving the last published mapping/animation values.


Retaining the native standing bit does not make an airborne offscreen rider a
floor for pre-movement support recovery. SolidObjectFull_1P's Air branch returns
through loc_1DC98; the earlier cached-P2 skip can leave that branch unconsumed.
The column must opt into the existing airborneStaleStandingBitReturnsNoContact
capability so the existing offscreen support filter preserves the next airborne
player dispatch. Do not repair its consequence by freezing a global timer or
changing CPU/facing arithmetic. Origin: R38 independent real-bubble/column
old-red (final next-player lock35/34 after all forced-world controls), R39 local
capability and R40 affected76green; R41 remains strict-red at11920.

An object-only component setup can also reach the correct offscreen CPU despawn
branch before its intended physics oracle: actual stored interact0 versus live
column code word3, despite a real standing record. If the scenario requires a
previously observed visible ride, express one ordinary visible CPU slot before
the held/offscreen-release boundary and assert its stored projection. Do not
seed or refresh the CPU latch through a setter, suppress the mismatch, move the
leader to fit a guard, or reinterpret CATCH_UP as an ordinary movement result.

Prove capture through real factory/allocation/SST FullSolid contact, visibility
through the actual copied-camera/body publisher, and whole-world recreation/
forward replay before visibility flip and after release/recapture. Manual
onSolidContact tests alone miss this retained managed latch. Origin: HCZ R18
owner witnessdf2bbf, R19 genuine oldred57dd6a035 and R20/R21 local qualification,
2026-10-17; existing dated trace audit/HCZ2 matrix record strict residual limits.


## A special animal caller can own launch mode and render flags

EggRobo loc_915F6 → ChildObjDat_919E6 → loc_917C0..9181C (skdisasm
044fa46725c71187399e13f5ddb70e11d32dc024, sonic3k.asm198614..198638/198774..198819)
does not call the generic MAIN pop initializer. Its own child dispatch uses one
full Random_Number: lowbit selects fixed word_2C7EA Rabbit/Chicken, original high
word gives negative max(100,high&1FF), parent renderbit0 signs X, and frame1/
routine4or6 draws once without translating. SetUp_ObjAttributes only sets bit2,
so a parent conversion does not erase the consumed facing bit. Native flags5
keeps render hFlip set for BOTH velocity signs, beyond the deferred RNG gate.
Persist the semantic mode/profile/facing, not a fixture slot or Java parent link.

Keep existing RNG-free recreation constructor selection intact: adding a longer
constructor with required enum arguments can make generic default-argument
recreation pass null. Existing private mutable enum/scalar codecs can preserve
pending-before-own-init and already-initialized state without a snapshot/API change.
Test both snapshots with forced whole-world recreation/forward replay, no redraw,
and actual renderer arguments plus generic POP negative. An independent parent
component proves its callback by construction; matching source coordinates in a
campaign pool does not prove that campaign child's unique parent or retirement
branch. R29 (2026-10-17) closes this launch unit, while original colddeath49613
still blocks the campaign. Keep its first post-fix producer question separate.


## A scene-owned layout clear is not decoder truncation

DEZ3 Load_Level copies a full `$1000` layout bytes from ROM; the actual layout
asset is `$F8` bytes and the following MHZ asset contributes nonzero tail bytes.
DEZ3_ScreenInit then multiplies unsigned header words (20*4+8*4 decimal), keeps
the low-word sum plus `$88`, and clears `$FF80F8..$FF8FFF` with inclusive DBF.
Missing that separate owner can select following-asset bytes through valid native
word row pointers. Preserve the full initial copy and put the clear once in the
scene event, synchronizing encoded COW and flattened mutation aliases. Global
loadMap truncation, visual-width wrapping or blanking collision profiles hides
the missing writer. SensorResult.tileId is a collision-profile index, not a raw
layout/128/16 descriptor. Retained16 patterns still use the destination LoadSolids
bank (`$09CFC0/+1` for final DEZ), never predecessor indices.

Qualify a real first production ScreenInit, preserve meaningful prefix/resources,
then force two whole-world recreations/forwards and a later legitimate terrain
edit before discriminating all tail bytes. Do not infer definition0 emptiness or
native route equality from a clear or a successful authored route. The separate
native four alias-word writes remain unimplemented. Origin: DEZ final residency/
first-difference task,2026-10-17; see existing trace audit and final-boss matrix.


## Literal CPU status writes preserve independent body and physics fields

S3K Tails_FlySwim_Unknown (pinned044 sonic3k.asm:26574–26588) and S2
TailsCPU_Flying (pinned34fc s2.asm:39142–39155) both write literal status02
at the offscreen300-update timeout. Ordinary steering may legitimately face
LEFT, and the on-screen branch only ORs InAir. A timeout that merely sets Air
therefore retains status03 even though its integer-position marker is correct.

Project the literal status through existing status-only operations: clear roll
without restoring radii, clear underwater without restoring water speed constants,
and clear rollingJump/OnObj/push/facing. Do not call generic setRolling(false),
setInWater(false), a floor/ride reset or a global facing correction. The existing
push setter clears derived push bookkeeping; it does not scan geometry.

An independent component oracle can start at the public routine4 bootstrap with
timer0, let299 actual updates establish LEFT, then check the native full-status
write after update300. Keep the initial status fields declared independently of
recorded rows; preserve ordinary/on-screen/handoff controls. Local sprite/CPU
restore-forward coverage is not whole-world recreation or the actual route
caller's witness. Origin: HCZ R43/R44 genuine S2/S3K status02/03 old-red after
two local replay cycles per case; R45 timeout-only projection, R46 exact156green
including separate declared7F/radii/water controls, R47 strict first13322.


## Restore the producer before rebuilding its retained publication

A saved Camera shake value is insufficient when post-restore parallax rebuild
publishes an uncaptured mutable scroll handler. HCZ2 wall-chase shake/offset
state belongs to SwScrlHcz; restore that private value through its existing
capture/restore contract before derived reconciliation. An event's cached wall
reference must then bind to the unique actual managed wall after ObjectManager
recreation, without advancing the event or assuming the first arbitrary actor.
Native044 HCZ2_BackgroundInit/HCZ2_BackgroundEvent/HCZ2_Deform own normal updates;
rewind must reproduce those owners, not seed native clocks or published values.

Prepared presentation equality can still fail when fixed player effects retain
uncaptured producer state. Keep the published snapshot/API contract separate
from an engine-owned supplementary immutable value, and bind it to the actual
restored roster/controller. A borrowed ROM renderer resource is an identity
binding, not a copy of its mutable art/cache; qualify that lifetime separately.
Do not add cache snapshots, drop full-world keys or assign a draw caller from
pattern ranges alone. Origin: HCZ R56 genuine joint red, R58 two-owner partial,
R60 scalar witness, R61 supplementary owner and R62 unchanged joint142-case
focused green (2026-10-18); existing dated trace audit/HCZ2 matrix retain limits.


## Native object deletion can retain held player fields

Do not reuse an ordinary player-release helper merely because an object unloads.
HCZ native044 loc_30C76 calls Sprite_OnScreen_Test then Delete_Referenced_Sprite:
only the object's $4A-byte SST is cleared, without player status/control/pose or
interaction writes. Retire the engine object's native grab/standing/owner
references without clearing the players. Keep explicitly tested extra-player
extension cleanup separate; that engine policy need not become a native rule.

Prove the lifecycle through ordinary managed ROM birth, SolidObjectTop capture,
a real visible CPU latch update and manager range unload, with recreated-world
and same-input forward controls before the final native oracle. A prior restore
prerequisite failure is not an unload old-red. Origin: HCZ R64's genuine eight
native control/status leaves after all four world cycles, sole local Hand817c,
R66 exact149-green focus; existing dated audit and HCZ2 matrix retain the route,
post-delete ride/freed-SST marker and actual native-caller limits.



## Semantic interior-return cause belongs immediately before the actual load

A bonus exit request/fade is earlier than its saved-origin synchronous load.
After prepareReturnLoad succeeds, mark the existing interior-return load cause
immediately before loadZoneAndAct; the successful receipt publication consumes
that cause once. Do not mark method entry, null-saved-state fallback or ordinary
loads. Prove natural public bonus entry/exit/title release/new generation/history
retirement before the final cause oracle, then independently load another ordinary
level to reject cause leakage. A green component does not serialize the receipt
from an earlier failed route, or waive coordinator mode/title/readiness gates.

Origin: bounded FDF R40–R45,2026-10-18, GameLoop529012/test74f65. Actual original
Mega progress into returned AIZ ends in a separate KosM FIFO-full exception; the
incomplete reports and unmatched completions are not native producer-birth proof.
See the existing playable-completion Plan for exact epochs and stopping boundary.


## An exited bonus provider cannot identify the saved-origin terrain load

GameLoop calls the bonus provider's onExit before the synchronous saved-origin
reload; activeType is already NONE. The existing checkpoint-derived bonus-return
signal remains true during that load and is cleared finally. Use that semantic
signal to arm the existing title terrain handoff. Do not turn the entire load
into a fresh-runtime context: that can also install the ordinary four-child SST
graph where a bonus owner has its own graph. Preserve ordinary host-load negatives.

A title can mark terrainStarted before its publisher returns for a missing handoff
index; that boolean alone proves no ROM queue submission. Require real public
entry/return/title/Nemesis/history/receipt prerequisites and independent ROM
primary/secondary descriptors before the final oracle. Fresh cached descriptor
reads do not qualify a memoizing getter after rewind; retain full FIFO context.
A component old-red-to-green and fresh guards do not prove current route submit/
lease-consume/service timing or reassign historical physical occupants to a new
source epoch. Native044 Level saved path7575..7577 -> loc_6310/LoadLevelLoadBlock
7793/9737; Knuckles/AIZ1 selects table26. Origin: FDF R51–R57,2026-10-18,
LM b36ebe/testfbb120,144 affected+99 guards green; original AIZ2 FIFO error and
unvisited SS/FDF limits remain in the existing Plan/caller audit/frontier.


## Saved-origin return title ownership is separate from fresh-load art eligibility

Native044 saved restore7575..7577 reaches loc_62B6 at7762..7767, installing the
fixed SST8 Obj_TitleCard; loc_64DC7906..7910 retains the same parent into Wait2.
The ordinary saved-origin public load need not carry queueFreshLevelRuntimeArt.
Use its existing synchronous bonus-return semantic signal for this narrow
installer eligibility, preserving FULL/include-post/assembly, every exclusion,
and the existing graph/owner code. Do not turn the whole load fresh to install
this owner: art submission and the SST graph have distinct admission contracts.

Make an absent expected graph the final oracle after real return prerequisites,
not a seeded object or an early prerequisite that prevents the old-red. Retained
destroyed references are history, not physical live SST. Outside sampled drained
children/retired parent/consumed lease can support a public component test but
do not identify an in-service consume callback or explain current route FIFO
occupants. Origin FDF R58–R63: genuine unchanged503-line public-return test,
168 affected/99 guards green; original Mega FIFO error and20 unmatched timing
identities remain. See the existing playable-completion Plan for source epochs.


## Event admission, object arming and raw PLC work have separate owners

CNZ2 native044 `loc_5216C` admits actual Player_1 Knuckles at centre X >= `$4880`,
Y >= `$B00`. This is earlier than `Obj_CNZTeleporter`’s `$4A38/$4A40` arm and
airborne overshoot rule. Do not use a route-active flag or focused CPU to widen
that object gate. Retain the two actual allocation results: the capsule searches
after the teleporter’s slot, and only its success appends raw PLC `$083D74`; both
failures still advance FG4 and publish the clamp.

Keep arbitrary preceding FIFO descriptors/progress/order in the producer oracle.
An empty-queue prerequisite can fail before reaching the question. Independent
raw ROM count/source/destination/header values establish the expected append;
readiness-only title/results drains do not prove ordinary Nemesis art publication.
Check descriptor capacity before allocating/decoding rejected work. Ordinary
service is after queued DMA and NemInit follows animated tiles; a producer-only
pass leaves those stages, renderer refresh, world ownership and full-capacity
retained-slot behavior open. Origin: Root2026-10-18 CNZ2 admission/raw-producer
old-red/control gates, existing playable-completion Plan and CNZ2 coverage matrix.


## Native second-player damage ownership is independent of CPU input

Pinned044 HurtCharacter (sonic3k.asm:21101..21153) selects the non-competition
secondary-player hurt tail by native slot before checking rings. S2 has the same
ownership distinction (s2.asm:85604..85670). Use the actual first
playerQuery.nativeP2OrNull identity with the existing companion-support and touch
profile contracts; changing CPU input ownership does not turn that actor into P1.
Do not reroute its whole touch pass: overlap, attack, listener, protection and
damage-cause decisions retain their own owners. Keep P1, extra/unregistered
actors and MAIN_ONLY profiles distinct; competition needs an explicit contract.

A real candidate list alone does not prove damage eligibility. Render-gated
hazards require ordinary managed execution to establish their visibility and
first-touch state, independent ROM overlap geometry and actual roster binding.
Public touch-disabled preparation can establish those prerequisites without
prior damage; do not privately prime visibility or clear hurt/death. Origin:
HCZ real-manager/ROM old-red and local `dae6c29e`, 2026-10-18. Its 195-test isolated
qualification covers both P2 input variants and bit7/P1 controls. Root's combined
component lifecycle71445 subsequently passed379T0F0E0S; the original route, native
row 442 caller, competition and extra-player breadth remain unqualified.

## Packed art scaling samples bytes, with a separate partial-tail boundary

`sub_246DA` advances byte offsets, then masks alternating high/low nibbles.
For modified scale 8, `loc_24984` merges HIGH(byte0)|LOW(byte1): literal
`12 34` becomes `14`, not `13`. Modified 9 skips every ninth source byte;
the smaller specialized branches mix whole-byte copies and nibble merges.
Do not replace them with a pixel-coordinate sampler.

Only `sub_24802` clears the just-read sample after ADD/ADDX makes the NEW
byte index reach `$40`; `loc_2479C` full blocks retain that last sample.
Both stock MGZ and EggRobo source banks duplicate every byte's nibbles,
concealing interior nibble mistakes. At original scale `$7C`, MGZ row 16
bytes `00/44/55/BB` at offsets `0/16/32/48` still produce `04 50`, not `04 5B`,
because the fourth sample is cleared. Use literal instruction controls and
separate full-block/tail tests; a second coordinate formula or an unexplained
output CRC is not an independent oracle. Origin: packed-scaler correction,
2026-10-20; `TestMgzEndBossArtScaler` and the MGZ2 coverage matrix. The Java
caller is MGZ only; this does not establish an SSZ producer or scene parity.

## Shared animation owners can advance after an SST copied their frame

`loc_1A75C` (sonic3k.asm:35664–35667) and `loc_1A7E8`
(sonic3k.asm:35715–35718) copy `Ring_spill_anim_frame` into `mapping_frame(a0)`
before motion. `LevelLoop` later calls `ChangeRingFrame` before `Render_Sprites`.
A converted attracted ring must retain its conversion mapping until its first
actual bouncer dispatch, then capture the shared scalar on every such dispatch.
Reading the live shared owner while drawing selects the following animation
phase. Advancing global spin without another SST dispatch, paused drawing and
registered destructive restore must all preserve the copied frame. Ordinary
legacy approximations are a separate contract. Neither existing attracted-ring
routine has a P1-dead gate; do not copy a host helper's early return into the
native per-slot producer without checking that branch.
Origin: native sprite/ring phase follow-up to `323239a13`, 2026-10-22; both ROM
copy instructions independently verified as `11 78 FE B7 00 22`.


## Rejected monitor contents have neither an icon nor a reward

`Obj_MonitorSpawnIcon` (sonic3k.asm:40685-40710) attempts contents first and
branches to `.skipiconcreation` on allocation failure, then independently attempts
the explosion. Both allocations follow the monitor's SST, including when Java
enters the break path through a player callback. Preserve that anchor and order.
Java construction can prepare embedded icon state before admission, but rejected
contents must clear icon/reward activation and must not become the retained child.
ObjectManager marks rejected children destroyed before identity registration and
never calls their unload hook. Keeping one makes strict rewind capture fail;
keeping its activation can grant a reward the native failure branch never creates.
Use real manager pressure for zero, one and two free tail slots and capture before
another object dispatch. Do not weaken the reference codec or replace the bridge
solely to change its spelling. Origin: 2026-10-24 monitor admission audit,
`529b348aecf8884c0677f12c6aa64583883ffe81`.


HCZ Act 2 carrier targets are captured words, not live camera expressions.
`loc_6A80C` (sonic3k.asm:140086-140100) stores camera X+$A0 once;
`sub_6A916` (sonic3k.asm:140178-140196) reads that word after the camera moves.
Retain it per native participant and include it in registered event rewind.
A direction test against the live camera can reverse at equality and change
acceleration even when player velocities are suppressed by object control.


HCZ water skim receives the current logical controller word.
`HCZWaterSplash_CheckSkimPlayers` (sonic3k.asm:75408-75424) loads d5 separately
for P1/P2; `HCZWaterSplash_UpdateSkimmingPlayer` (sonic3k.asm:75471-75474)
masks its low A/B/C press bits. Use the logical press API: held input exits
one pass late after activation, while raw controller press loses CPU/scripted
logical edges. Rewind both the existing skim adapter and player logical state;
do not rewrite the earlier follower-history slot to publish this late object read.


A waiting badnik has not published its ObjDat collision byte.
`Obj_Jawz` (sonic3k.asm:183616-183622) reaches SetUp_ObjAttributes only after
Obj_WaitOffscreen has restored its entry and returned; use the existing captured
initialized state for attribute visibility. That is not touch-list publication:
Obj_Jawz returns through Set_VelocityXTrackSonic without reaching
Sprite_CheckDeleteTouch. Only Jawz_Main with collision_property zero publishes
(sonic3k.asm:183625-183632); its contact response branches do not. Use the existing
object-owned publication predicate, and test the real previous-list player pass
with both previous-list selection and inline/pre-update consumption enabled.
Recreate initialized-but-unpublished and first-published graphs separately, then
replay their next player/object passes. Touch_Special queues
collision_property; Jawz_Main owns the later harmful-child response. A hurt stack
with source X identifies a position, not an object class: verify the original ROM
placement ID before attributing the route (HCZ2 $2880,$07F0 is Turbo Spiker $96,
not Jawz $93).


Primary-routine bypass does not freeze physical controller RAM.
`HCZBreakableBar_VerticalCheckPlayers` (sonic3k.asm:42821-42830) reads current
Ctrl_1/2 even while a captured player drowns; its held release masks fresh ABC
at HCZBreakableBar_VerticalHeld_CheckRelease (sonic3k.asm:42859-42865).
Refresh the physical sample before dispatch without publishing a logical word
or running AI. Keep normal CPU AI-held fields until their ordinary publication;
only refresh their separate raw physical cache early. Test stale/held edges,
independent scripted pads and forced logical words through the real next object
consumer, including restore/forward. Existing player/controller state already
captures these fields; no second input history or timing owner is needed.


The same initialization gate belongs to Turbo Spiker's body, independently of
its shell. `Obj_TurboSpiker` (sonic3k.asm:183959-183965) waits before dispatch;
`TurboSpiker_Init` (sonic3k.asm:183978-183983) publishes ObjDat attributes.
Do not advertise inherited body collision while the waiting placeholder is
uninitialized. Preserve the initialized body's inherited flags and existing
shell lifecycle; the captured initialized state already provides rewind authority.


## Preserve an admitted birth when the next-slot search exhausts

S3K's backward `Load_Sprites` pass at `loc_1B892`
(sonic3k.asm:37649-37671) can create an actor in the final free SST before the
following `CreateNewSprite4` search reports failure (sonic3k.asm:37934-37944).
The return flag describes the next available slot; it does not undo that birth.
`loc_1B8A4` then adjusts the backward layout/ORT cursors independently. Collapsing
them into a source-index map, or rolling back the live actor on that return,
removes the shipped duplicate-placement behavior. The forward tail has different
cursor ordering at `loc_1B8D2` (sonic3k.asm:37685-37718).

Keep source placement, actual ORT byte and live occurrence identity distinct.
Within a pass search only later slots, and restart the slot scan on the next
pass. Prove zero/one/two-free-slot controls, ordinary unload, independent
standing/pushing lifetime, and strict restore before and after the exhausted
birth. Equal immutable placement values must not alias live graph/contact keys.
This is a placement algorithm contract, not permission to emulate adjacent RAM
overwrites or relax the separate S2 Sideways safe-admission exception.


Native lifetime transfer must also copy the occurrence's captured respawn
address to the replacement. `loc_41D12` (sonic3k.asm:87117-87123) and
`loc_41D82` (sonic3k.asm:87161-87166) copy `respawn_addr` to the final sand
column; the original retains its address for its later lower-bit write.
Moving only source maps can appear correct until strict restore rebuilds
associations from per-instance addresses. Then unloading the replacement
leaves the ORT high bit set and a later real reload disappears. Exercise a
canonical and duplicated occurrence transferred to separately allocated
children, strict cyclic graph replay and one-owner unload; preserve SST slots,
object IDs and the other occurrence's latch.

## HCZ fan/platform initialization changes the original slot's role

`Obj_HCZCGZFan` (sonic3k.asm:65354-65400) allocates after a0, changes a0 into
`HCZCGZFan_Platform`, installs fan Main in a1, and returns. Do not reverse these
roles or allocate from a placement constructor: all streamed originals must be
present before their initializers allocate later fans. A failed allocation
leaves the original initializer installed for retry. The allocated fan can run
Main later in the same pass, while the original platform does no latch/solid
work until its next dispatch. Keep those separate object-manager dispatches:
`HCZCGZFan_Platform_PlayerAbove` (sonic3k.asm:65590-65604) preserves its latch
at exactly `-$30`, so an intervening fan's lift changes which later platforms
unlatch. The HCZ row-2500 witness distinguishes earlier left platforms from
later right platforms without a global delay. See the
[causal audit](../../../docs/architecture/audits/2026-10-29-s3k-campaign-terminal-certification.md#live-baseline-discrimination-and-object-repair)
and `TestHczFanNativeDispatch` for generic-coordinate allocation, threshold and
fresh-recreation controls. Preserve the historical `FanPlatformChild` class
name used by the rewind inventory while recognizing that it now occupies a0;
creator-callback restore checks must follow the actual dynamic fan identity.

For `HCZSpinningColumn_Main` (sonic3k.asm:68176-68198), declare the native
SolidObjectFull zero-X left-side stop through the existing solid-provider
contract. `loc_1E042` / `loc_1E056` (sonic3k.asm:41513-41528) accept zero X
velocity on a nonzero left overlap, clear ground/X velocity, and still separate
the player. Negative left velocity, zero right velocity and exact zero overlap
bypass that clear. An airborne P2 can therefore have matching X/Y and X velocity
while retaining an incorrect nonzero ground velocity if the owner omits this
opt-in. Test the real full-solid contact and fresh world restoration at generic
coordinates, including those sign/edge controls; do not clear inertia from an
object-specific trace row or alter the shared default for unrelated callers.


## A bonus request leaves the other stars in the sprite pass

Check the contact list after the request. `loc_2D4CA`
(sonic3k.asm:61959-62053) falls through to movement and registration.
The request blocks duplicate entry. It leaves the touched star and its
siblings visible to later slots until the restart. In Lava Reef 2,
dropping slot 12 one pass early changed two Super Tails targets even
though the player entered the right bonus stage.

## Starpost bonus invitation eligibility is independent of Chaos Emerald completion

`sub_2D028` (sonic3k.asm:61648-61692) checks contact and checkpoint order,
allocates the ordinary orbiting child, then tests 20 rings before calling
`sub_2D3C8`. It does not test the Chaos Emerald count. Do not borrow a giant-ring
or special-stage completion gate for this bonus-stage invitation: the original
continuous Sonic+Tails movie activates it with seven emeralds and 180 rings.
`loc_2D436` / `loc_2D474` (sonic3k.asm:61901-61926) select and submit art even
when a bonus-child allocation fails. Keep native allocation and art owners;
removing an erroneous eligibility predicate must not invent timing jobs from
recorded completions. See the original-input and matched-route evidence in
`docs/architecture/audits/2026-10-29-s3k-campaign-terminal-certification.md`.


## Object-owned terrain calls need current motion-dependent probes

`object_control` can bypass ordinary player movement while an object changes
velocity and calls airborne terrain collision itself. The engine's sensor
activation then belongs to the object's call preparation; a grounded or previous
quadrant's inactive ceiling pair must not suppress the ROM's explicit helper.
Refresh through the existing player sensor activation owner after movement and
angle preparation, immediately before the terrain call. Do not change shared
collision math, add a fitted offset or enable probes based on a trace row.

`loc_49730` (sonic3k.asm:95984-95998) moves each turbine-room participant and
calls `SonicKnux_DoLevelCollision`. Its right-moving `loc_1211A` (sonic3k.asm:24320-24326) and
`loc_1212A` (sonic3k.asm:24328-24335) check the ceiling even with positive Y
velocity and applies the signed separation without clearing that velocity.
The original-input DEZ12622 observation found the engine's ceiling pair still
inactive from earlier player state. Test both native slots, already-active and
clear-space controls, and restoration/recreation before the contact. Native
reference data remains comparison-only.


The terrain query and its landing callback have separate responsibilities.
In the turbine's horizontal-motion dispatch, geometry correctly separated a
floor overlap while an empty callback retained vertical velocity and stale
inertia. Native `loc_12158` (sonic3k.asm:24352-24357) zeros Y velocity, copies X
to ground velocity and calls `Player_TouchFloor_Check_Spindash` (sonic3k.asm:24364-24430)
before the room reasserts InAir. Observe numeric paired distances, dispatch
quadrant and values before/after the actual callback; correct final position
alone does not qualify its velocity or tumble reset. Keep a reached local tail
separate from unqualified downward-motion and grounded-seat activation paths.


## Suppressed normal dispatch can retire a CPU-published ability after takeover

Tails_Control `loc_1384A (sonic3k.asm:26250-26269)` tests object_control bit0
AFTER CPU control, clearing only double_jump_flag. Clearing flight only in the
object-control setter misses a flag the CPU publishes later in the same player
pass. After release, `Tails_Stand_Freespace (sonic3k.asm:27593-27604)` chooses
ordinary `+$38` gravity from that byte; retaining it selects flight `+$08`.
This applies to both native player slots. Do not move the clear into the grabbing
object, erase fuel/radii or strip the independent CPU/object animation owner;
bit1 still owns animation and bit7 separately gates CPU behavior. Hurt/death
routines bypass this normal-control tail.

Cross-game application follows the existing FLY dispatch-byte owner. Manual
flight availability is a donated capability, while CPU recovery stays host-owned;
capability availability is not a gate for retiring this byte. Stock S2 has no
manual-flight byte branch (`Obj02_Control_Part2 (s2.asm:38972-39003)`), so do not
claim its synthetic engine byte is a newly discovered S2 ROM write. KiS2's dormant
Tails routines retain the S2 branch; native KiS2 removes the Tails roster. See
`docs/status/trace-frontier-log.md`'s 2026-10-30 Tails suppressed-control entry for
native bytes, configuration controls, old-red and destructive replay evidence.


## Suppressed touch must gate attraction before allocation, not just pickup

S3K `loc_10C7E (sonic3k.asm:22054-22061)` and
`loc_138E4 (sonic3k.asm:26302-26309)` skip the entire TouchResponse call when
object_control masks with $A0. Its first Test_Ring_Collisions call owns both
lightning attraction and allocation-failure direct awards. Guarding only the
later collected-ring collision permits phantom objects to follow the player
and award rings hundreds of rows after control is released. Gate the shared
attraction owner before it consumes a placement or attempts allocation. Use the
semantic touch-suppression predicate; positive control values that suppress
movement can still admit touch, including for CPU P2. Previously attracted
rings continue moving, converting or deleting in their own SST passes.

The 2026-10-30 DEZ attracted-ring entry in `docs/status/trace-frontier-log.md`
separates the row15625 phantom birth from row16216 acceptance/award and from
inherited slot drift. Source identities include the native ring-list sentinel;
engine source indices exclude it. Do not infer allocation or motion parity
from matching player fields alone.


## Synchronous loading can split an object's initial pass (2026-11-03)

`Obj_GumballMachine (sonic3k.asm:127458-127482)` copies the longword
`V_int_run_count` into `RNG_seed` before `CreateChild1_Normal`. A native
zero-routine interrupt can occur between those operations. Completing loading
in one host call and seeding at the destination's first gameplay row therefore
uses the wrong clock, even if terrain and art queues match. Preserve the actual
seed owner and the ordering of the real work around the interrupt; copying the
recorded seed would conceal the missing work.

Loading rows and serviced interrupts are different measurements: masked rows
advance neither clock, while a serviced zero-routine interrupt advances the ROM
clock without executing the normal level loop. PLC completion receipts describe
work readiness; they do not price unrelated synchronous decoding or object
initialization into interrupt counts. A callback in the SST scan is not proof
that all object work has finished: inspect remaining live routine heads and
their clock/RNG dependencies before moving an interrupt across the pass. See
`docs/architecture/designs/2026-11-03-synchronous-load-vint-accounting.md` for the
native observations and the bounded timing-input contract.


A fresh bonus title must also revoke an earlier in-level title's external child
dispatch ownership. `loc_60DE (sonic3k.asm:7649-7652)` clears the old SST before
`loc_62B6 (sonic3k.asm:7762-7767)` installs its new title owner. Retaining that
presentation-only delegation across `initializeBonus()` leaves the new card in
SLIDE_IN even with empty resource queues; it is an ownership bug, not evidence
for another loading delay. A regression should enter from a real externally
owned in-level card and verify the new bonus card progresses.


## Preserve the last submitted draw during a geyser burst

The new debris and spray start with bit 7 set. After the first dispatch,
use the preceding sprite pass, including for a stationary surface effect.
The crossing pass can change the routine without retiring the child.
`HCZGeyserSpray_Fall` and `HCZGeyserSpray_OnWater` (sonic3k.asm:65100-65125)
consume that change on different passes. Keep the debris animation timer
and both motion fractions across the waterline. Exercise the right edge
and a forced recreation with `TestHCZWaterWallChildren`.

## Saved water height does not replace movement state (2026-11-04)

Both `Load_Starpost_Settings` saved-block paths (sonic3k.asm:61800-61856)
restore `Mean_water_level` and the full-screen flag without writing the target
or movement speed. Restore apparent identity before destination loading so
water initialization sees the saved level context, then restore the saved mean
without replacing the initialized target. This applies both to production bonus
returns and the sanctioned standalone entry import. The recorded HCZ Saved2
mean 1664 versus initialized target 1280 discriminates an invented target write;
a return with equal heights cannot. Never import comparison rows after entry.

Native camera word writes likewise do not clear the low word of the persistent
camera long. Keep the fraction through ordinary loads and word writes, reset it
only for the native full clear, and capture it for rewind. Recorded PreLevel
camera longs supply standalone entry state; hand-injecting a fraction proves a
hypothesis, not a recorded-data replay result.


Restoration tests must also name their observation boundary. Bonus entry
completes assembly at title release; LEVEL retains it for the first LevelLoop
iteration. Observe saved water after title release and before that gameplay
water update. Draining the LEVEL boundary first can legitimately move the mean
or select a new dynamic height, concealing the restore that the test intended
to inspect. Check both destination mode and the correct pending-boundary owner.

## Test swing-angle carry before checking detachment

A signed angular velocity can take the 16-bit angle past zero on the return
swing. If the unsigned detachment checks run first, the wrapped word can look
like a large outbound angle and release a platform that should recentre.

ICZ uses the carry from the angle word addition and the updated velocity's
sign in `loc_8AD40` (sonic3k.asm:188995-189014) and `loc_8ADCA`
(sonic3k.asm:189050-189069). Those checks select `loc_8AD82`
(sonic3k.asm:189026-189032) before either detachment branch. Exercise a short
return with a nonzero release subtype and verify both the final position and
the absence of falling chain links.

## Clear native tunnel control on the final movement pass

`Obj_AutoTunnelLastMove` (sonic3k.asm:57376-57384) clears the native rider's
control byte unconditionally when the exit timer expires. Player 2 can enter
the catch-up marker routine during traversal. `sub_13ECA`
(sonic3k.asm:26840-26849) then writes `$81` again while the tunnel still owns
the remaining path movements. An engine ownership-generation check can leave
ordinary physics frozen after release. Native final dispatch and cleanup on
engine unload or roster change need their own release semantics.

## Apply the first gravity step even at zero burst speed

The Mushroom Hill landing table can exactly cancel the random upward
impulse. `loc_3DC18` (sonic3k.asm:81846-81853) adds the rising gravity
step unconditionally and then branches on its sign. The first floating
pass uses the smaller step. Missing the initial addition delays retirement,
which can block the next pollen spawn and change a later enemy's random
draw. Check speed immediately and position after the subpixel carry.

## Keep a palette-owned release outside the preceding object pass

`Sonic_Transform` (sonic3k.asm:23521-23527) arms the palette countdown and
writes `object_control=$81` during player dispatch. `LevelLoop`
(sonic3k.asm:7916-7926) calls `Animate_Palette` before the object pass, and
`SuperHyper_PalCycle_FadeIn` (sonic3k.asm:4664-4672) clears the control byte
on its sixth fade step. Advancing the fade at the tail of the preceding
player update can preserve the next player dispatch's input timing while
allowing a later solid slot to move Sonic one frame early. The LBZ smashing
pillar exposes this difference. Check control both after the last locked
object pass and before the first unlocked player dispatch.

## Read the leader status byte at Tails' periodic catch-up gate

`Tails_Catch_Up_Flying` (sonic3k.asm:26514-26533) tests bit 7 of the
leader's `object_control` and `status` at the 64-frame mark. The distinct
Super flag can be set while both bits are clear. A powered Sonic just
released by the LBZ elevator still admits a catch-up warp. Check an
unpowered leader with status bit 7 set and a powered leader with both bits
clear, with no controller-2 button edge in either case.

## Keep the allocator, first dispatch and handoff separate

`CreateChild1_Normal` (sonic3k.asm:177015-177044) starts its search
after the parent. A global allocation can instead reuse an earlier slot.
When a boss jumps into another routine in its own slot, retain that slot
for the new owner. A new child in a higher slot can still run this pass.
A child in a lower one waits for the next pass. Compare the slot of the
last writer as well as the value at the end of a frame. An earlier
results object can release control before a later capsule button checks
the solid. Moving the button to the parent's update loses that contact.

For transitions that call `Offset_ObjectsDuringTransition`
(sonic3k.asm:104212-104227), check the actual live objects at the move.
A ring attracted by a lightning shield already has an object slot, speed
and fractional position. The ring status table alone cannot reconstruct
its next step. Transfer the live object once and let the ordinary slot
pass advance it.

## A carried platform can still use its original placement (16 December 2026)

`FBZ1BGE_Normal` (sonic3k.asm:108859-108867) carries live objects.
`Offset_ObjectsDuringTransition` (sonic3k.asm:104212-104227) moves their
position words. `Obj_FBZFloatingPlatform` (sonic3k.asm:78195-78204)
stores separate origin words in `$44/$46`. `loc_3A616`
(sonic3k.asm:78232-78234) still uses the earlier X for retirement and
`loc_3A620` (sonic3k.asm:78237-78244) bobs from the saved Y.

Update the live position and dynamic spawn together. If a rewind
rebuilds the object from that new spawn, preserve the origin separately.
Exercise the next object pass after reconstruction. An assertion on the
boundary position alone would miss a platform that now stays in range.

## Collapsing platforms can release their placement before the pieces fall

`FragmentsDrawAndPlaySfx` (sonic3k.asm:45477-45483) and `loc_39E08`
(sonic3k.asm:77588-77593) clear the respawn bit when the platform
breaks. The original slot can still be a falling fragment. Its later
offscreen deletion looks just like an intact object leaving the camera.

Keep the native reload rule. Record the breakup while the parent still
owns its placement so the native widescreen margins stay empty until
the game creates a replacement. Check both edges after the last fragment
leaves and rewind across the reload, as in `TestDormantObjectLastState`.
