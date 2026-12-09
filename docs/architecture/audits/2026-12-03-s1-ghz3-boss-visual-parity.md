# Sonic 1 Green Hill Act 3 boss and capsule sprites

The matched section covers replay rows 8303–8842 of the Sonic 1 complete-run
movie on REV01. The develop baseline at `24cc978965` passed the GHZ3 comparison
across all 9,678 rows. In the same build, the full-versus-tiles sprite audit
found differences on 475 of the 540 selected rows.

## ROM ownership

- The finishing hit writes the defeated status before the ship dispatch.
  `BGHZ_ChgDir` still moves the ship on that pass. `BGHZ_ShipUpdate` publishes its
  position and advances the sine phase, then `BGHZ_Defeated` sets the next routine
  and countdown. The previous engine deferral skipped the movement as well as
  the countdown. The native hull goes from `$2A17,$0321` to `$2A18,$0321` on the
  final hit, and its sine counter stops at `$10`. `BGHZ_Explode` leaves the
  position and phase alone through the pass that selects recovery.
  `BGHZ_Recover` resumes movement and bobbing. See
  `BGHZ_ShipUpdate` (`docs/s1disasm/_incObj/3D, 48 Boss - GHZ Main and Wrecking Ball.asm:99-110`),
  `BGHZ_Defeated` (same file, 140–145), `BGHZ_ChgDir` (204–220),
  `BGHZ_Explode` (224–243), and `BGHZ_Recover` (247–287).
- `BGHZ_Display` (same file, 401–412) copies the ship position into the face
  and flame. `GBall_UpdateBase` (545–565) reads the same position to anchor the
  chain. `GBall_Ball` (583–602) calls `BossDefeated` from the ball's position.
  `BossDefeated` (`docs/s1disasm/_incObj/sub BossDefeated & BossMove.asm:6-35`)
  adds random offsets to the caller's displayed coordinates, so the ship and
  chain displacement also moves their blasts.
- At row 8319 the admitted native pieces use 272 pixels on scanlines
  200–202. The capsule body is loaded at X = camera X + 512, so the native
  list excludes it. Without the body admission check, its two 32-pixel
  pieces enter the sprite list ahead of the ball and bring the demand to
  336 pixels, above H40's 320-pixel line budget. Removing only that check
  from the candidate reproduced the 45 missing ball pixels at row 8319
  while the gameplay trace stayed green. The candidate and native lists
  agree on all 46 drawable pieces in order and geometry on that row.
  See `Pri_Var` (`docs/s1disasm/_incObj/3E Prison Capsule.asm:32-36`),
  `BuildSprites` (`docs/s1disasm/_inc/BuildSprites.asm:47-59`) and
  `.capsule` (`docs/s1disasm/_maps/Prison Capsule.asm:13-21`).
- The exhaust mapping extends past the ship's 32-pixel admission margin.
  At row 8653 the native ship origin reaches camera X + 352, which is the
  exclusive right edge for the ship, face and flame. Native `BuildSprites`
  rejects the whole object before expanding its mapping. The previous engine
  picture could draw the visible tip even after the origin left that margin.
  See `BGHZ_LoadBoss` (boss file, 39–49), `BGHZ_Escape` (291–318) and
  `BuildSprites` (`docs/s1disasm/_inc/BuildSprites.asm:47-59`).
- In the shipped `FixBugs = 0` branch, `Sonic_Animate` leaves pushing status
  alone when the animation changes. Its negative-delay dispatch tests the
  frame timer before reaching `SAnim_RollJump`, which copies logical facing
  to the render flags when it publishes the next mapping. Rows 8834–8835 can
  therefore retain a right-facing roll after the status changes to left.
  See `Sonic_Animate` (`docs/s1disasm/_incObj/01 Sonic.asm:2176-2204`),
  `.walkrunroll` (2254–2259) and `SAnim_RollJump` (2321–2352).
- `Pri_Main` sets the placed switch's first mapping without stepping its
  animation. The first `Pri_Switch` pass runs `AnimateSprite` with an empty
  timer and selects that same mapping from `Ani_Pri`. Thereafter each of the
  two entries gets three passes. See `Pri_Main`
  (`docs/s1disasm/_incObj/3E Prison Capsule.asm:39-61`), `Pri_Switch` (88–109),
  `Ani_Pri` (`docs/s1disasm/_anim/Prison Capsule.asm:5-10`), and `Anim_Run`
  (`docs/s1disasm/_incObj/sub AnimateSprite.asm:20-31`).
- `Pri_Explosion` allocates a fiery Obj3F in the lowest free slot. At row
  8841 that slot is already behind the object walk, so initialization runs
  at 8842. `Expl_Main` sets up the bomb mapping and sound and returns.
  The first `ExItem_Animate` display can therefore occur at 8843. The
  capsule now uses the same fiery explosion implementation as the bosses.
  See `Pri_Explosion` (`docs/s1disasm/_incObj/3E Prison Capsule.asm:115-137`),
  `Expl_Main` (`docs/s1disasm/_incObj/27, 3F Explosions.asm:72-84`) and
  `ExItem_Animate` (44–53).

## Comparison method

The native reference pairs engine row `r` with GPGX movie frame
`10887 + r`. The RAM position, speeds and camera register at movie frame
`10886 + r`; the prepared sprite table is published at the following
VBlank. See `VBlank_Levels` (`docs/s1disasm/sonic.asm:815-835`) and
`Level_MainLoop` (`docs/s1disasm/sonic.asm:2998-3029`).

The [sprite probe](../../../tools/traces/compare_s1_ghz3_sprites.py) checks
both registrations before comparing RGB quantized to three bits per channel.
It measures the union of native-visible gameplay sprite pixels and engine
pixels changed by the sprite pass. It excludes the HUD. Tile plane scrolling
and the display's RGB expansion are outside the comparison. Pixels sharing a
color with the underlying plane can be ambiguous.

```bash
python3 tools/traces/compare_s1_ghz3_sprites.py "$native_capture" "$engine_capture" \
  --first 8303 --last 8842 --vram-endian big --out "$comparison_csv"
```

## Pixel results

The GPGX recapture reproduced all 540 previously archived native pictures
before the one-picture correction. Its 540 published sprite tables match the
corresponding RAM tables byte for byte after alignment. The engine observer's
six position, speed and camera fields match native RAM at every compared row.
The full GHZ3 replay remained green with the render observer active.

| Scope | Develop differing rows | Candidate differing rows |
| --- | ---: | ---: |
| Gameplay sprite union | 475 | 0 |
| Native-visible gameplay mask | 472 | 0 |
| Hull | 350 | 0 |
| Face | 339 | 0 |
| Exhaust | 248 | 0 |
| Ball and chain | 89 | 0 |
| Explosions | 210 | 0 |
| Sonic, including object overlap | 74 | 0 |
| Capsule, including early burst overlap | 121 | 0 |

The first native capsule burst at row 8843 also matched the candidate,
one row beyond the audit window. The clipped escape edge, premature burst
and opposite roll facing each had zero differing rows on the candidate.
