# Segment carried run state (2026-11-03)

**Status:** implemented and qualified in wave 8; final composition is recorded below.
**Owner:** `com.openggf.trace.replay.TraceSegmentCarriedStateImport`.
**Supersedes:** the "Run-Level Progression Is Absent" consequence and
known-discrepancies §30 (Super Emerald special-stage identity).

## Ruling

User ruling, 2026-11-03, verbatim: "State can be carried from a previous
segment into a new one. It's basically required for sync. State must not be
invented mid-run, and this is invalid according to our invariants."

A standalone run segment therefore starts with the run state the ROM carried in
from the previous segment. That state is imported once, at segment entry,
through one named mechanism, from recorder observations. Nothing is written into
engine gameplay after entry, and no value is hand-authored for a fixture.

## Mechanism

`TraceSegmentCarriedStateImport` has two halves:

- `resolve(...)` turns recorder observations into an immutable
  `TraceSegmentCarriedState`. Unestablished variables stay `null` and are listed
  in `unresolved()` with the reason; nothing is defaulted.
- `importAtSegmentEntry(trace, player)` writes it into the engine owners the ROM's
  own restore writes. It is called once, from
  `TraceReplaySessionBootstrap.applyStartPositionAndGroundSnap`, the cold
  declared-position entry. That is the analogue of `Load_Starpost_Settings`
  (loc_2D2C2, sonic3k.asm:61835-61856) and the `SpawnLevelMainSprites` power-up
  restore (loc_69E0, sonic3k.asm:8311-8355), before camera, level events and the
  first row. `importAtSpecialStageEntry(carried)` is the special-stage entry. It
  imports the emerald state and returns the stage that `sub_85B0` selects.

Run-chain walks never call it. A continuation segment's state lives in the
engine that played the previous segment.

The selected restore block's camera maximum must reach camera initialization
before its first snap. A special-stage return can use `Saved2_*` while the
imported death checkpoint retains different `Saved_*` bounds; the latter must
not clamp the current return. `initializeCameraAtEntry` supplies that bound
through the same entry mechanism. The checkpoint remains available unchanged
for a later death, and the post-initialization import still restores the live
bounds, event routine and water after event setup.

The run is found from the segment's own metadata (`run_id`, `segment_index`):
`run_manifest.json` beside the segment directory, or `runs/<run_id>/` for a
standalone copy. The manifest segment must agree on `bk2_frame_offset` and
`trace_frame_count`.

## Imported variables and their recorded source

| ROM variable | Engine owner | Recorded source |
|---|---|---|
| `Ring_count` | `LevelGamestate.setRings` | inbound transition: `rings_after` on a `stage_exit` return, `rings_before` into a bonus stage. A fresh zone has no inbound record; the ROM clears rings there (loc_63B4) and nothing is imported |
| `Chaos_emerald_count` (S3K), `Emerald_count` (S2/KiS2) | `GameStateManager` emerald states (S3K), `NativeGameStateOps.restoreEmeraldCount` (S2/KiS2) | `emeralds_after`/`emeralds_before` of the latest transition at or before the segment (level play cannot change it) |
| `Collected_emeralds_array` (0-3 per emerald), `Super_emerald_count` | `GameStateManager.restoreS3kEmeraldProgress` | folded by `S3kRunEmeraldLedger` over the manifest's earlier special stages (see below) |
| `Collected_special_ring_array` | `GameStateManager.markSpecialRingCollected` | giant-ring touches recorded anywhere in earlier segments of this zone visit, confirmed against the loaded level's giant-ring placements |
| `Object_respawn_table` bit 0 of broken monitors (kept table only) | `ObjectManager.markRemembered` on the monitor placement, in `importAfterLevelInit` | **derived, not imported**: monitor breaks recorded in the earlier level segments of the same zone and act, back to the load that last cleared the table; see [Kept respawn table](#kept-respawn-table-broken-monitors) |
| `Ring_status_table` consumed layout rings (kept table only) | `RingManager.restoreRingStatusTable` on the matching layout rings, in `importAfterLevelInit` | **derived, not imported**: `ring_consumed` events recorded in the earlier level segments of the same zone and act, back to the load that last cleared the table; see [Kept ring-status table](#kept-ring-status-table-consumed-rings) |
| `AIZ_vine_angle` | `AizVineAngleProvider.restoreAizVineAngleWord`, in `importAfterLevelInit` | **derived, not imported**: $180 per `ChangeRingFrame` call since power-on, counted from every earlier level and bonus segment's recorded `Level_frame_counter`; see [Session-lived vine angle](#session-lived-vine-angle) |
| `Object_respawn_table` bit 7 of destroyed placements (kept table only) | `ObjectLifetimeOps.removeSpawnFromActive` on the unique layout placement | Reconstruct [who occupied the same slot](#kept-respawn-table-for-defeated-enemies-and-broken-terrain) from earlier changes since the last table clear. |
| `Camera_X_pos` fraction | `CameraSubpixelAccess` on standalone entry | Low word of the PreLevel observation. Level initialization writes the integer part. |
| `Act3_timer` | `LevelContinuationCarry` at the first eligible destination | Complete PreLevel continuation bank with the native flag set. The destination consumes the bank once. |
| Player 1 shield (`status_secondary` fire/lightning/bubble) | `AbstractPlayableSprite.giveShield` | First `interact_state` on row 0. Require the Player 1 slot label or the recorded solo character. |
| `top_solid_bit`/`lrb_solid_bit` | `setTopSolidBit`/`setLrbSolidBit` | this segment's recorded entry row (`state_snapshot`, row 0); moved here from `seedSegmentEntrySolidBits` |
| `Current_special_stage`, `SK_special_stage_flag` (special-stage segments) | stage selection | recorded `special_stage_index` (sampled at the arm, before the search); the set from the ledger |

### Ordinary placement history

The 2026-12-01 ruling makes ordinary object and ring placement memory
derived state. For standalone entry, reconstruction must replay ROM
placement logic from recorded destruction and collection events in earlier
segments of the same zone visit. The native restart path keeps or clears
that state.
`loc_1B6CA` (`sonic3k.asm:37469-37480`) and `sub_EB1A`
(`sonic3k.asm:18599-18610`) preserve their ordinary placement tables when
`Respawn_table_keep` is set. `Clear_SpriteRingMem`
(`sonic3k.asm:37988-38018`) releases live object latches and finalizes
pending ring consumption before the return.

On 15 December 2026 the user approved the `d8f44c242d` camera import
for a standalone start-table entry only if the preceding level, load or
recording cannot supply the inherited fraction. Continuous play and a
recorded load prefix keep the camera they produced. At a cold start there
is no preceding camera. Physics, auxiliary and checkpoint coordinates
contain only integer X. An earlier entry's fraction can change during play.

The PreLevel latch observes the inherited long before `Get_LevelSizeStart`
writes the integer word at `loc_1BF8C` (sonic3k.asm:38298-38300). In
Doomsday, `loc_82964` adds to the long (sonic3k.asm:175103-175108).
Only the low word of
`camera_x_pos` contributes, once. The engine keeps its own integer position
and any scrolling the load already performed. If the observation is missing,
the camera keeps its cold start. In the solo Tails movie, Death Egg starts
with `$7B00` and Doomsday inherits `$0B00` after the escape scroll.

### Why row 0 for the shield and path bits

No transition record samples `Saved_status_secondary`, `Saved2_status_secondary`
or the saved solid bits. The previous segment's final row is not the restored
value either. Bonus-stage prizes write `Saved_status_secondary` directly
(sonic3k.asm:127993-128002). Measured: `s3k-multibonus` `aiz_2` enters with
`status_secondary 0x21` while `gumball`'s final row reads `0x00`. The level load
restores these values before the first `LevelLoop` iteration. Frame 0 changes
them only by a monitor or a hit on that frame. Row 0 is therefore this
segment's recorded entry state. Only the three elemental bits that loc_69E0 masks
are taken.

### `Collected_emeralds_array` ledger

`S3kRunEmeraldLedger.fold`, owned by `game.sonic3k.specialstage` alongside the
S3K special-stage trace reader, applies only ROM rules to recorder observations, in
manifest order:

1. **Layout set.** A giant ring writes `SK_special_stage_flag` 0 (loc_61892), and
   the Hidden Palace pedestal writes 1 (loc_90926). A giant ring never opens a
   special stage once seven Chaos Emeralds are held. On S3 levels `loc_6170A`
   pays 50 rings; on S&K levels `SSEntryFlash_GoSS` routes to the shrine
   (loc_618AC). So a stage armed with recorded `emeralds_before == 7` is the
   Super set. The demo and level-select writers (sonic3k.asm:5734-5742,
   10138-10166) are not gameplay and cannot occur inside a recorded campaign.
2. **Placement.** The first shrine visit places every Chaos Emerald (1 → 2,
   loc_90A94/loc_90ED0) before a pedestal can arm, so the first Super arm implies
   all seven are placed.
3. **Selection.** `S3kSpecialStageSelection.selectStage` is `sub_85B0` loc_85E4 to
   loc_8630 (sonic3k.asm:10861-10895), applied to the recorded cursor.
4. **Outcome.** The stage's final recorded `clear_routine` is non-zero only after
   the clear path (loc_9CE6). loc_9CCE then sets bit 0 of the played entry unless
   that set's counter is already 7. For the Chaos set the manifest's
   `emeralds_after` must agree; a disagreement marks the ledger inconsistent, and
   no emerald state is imported.

Checked by `TestTraceSegmentCarriedStateResolution`. The tests cover Tails
`ss_8`, which resolves to stage 4 because `ss_5` failed. They cover S+T
`ss_13`, armed on pedestal 6 with the array `3,3,3,3,3,2,2`, and the shrine entry
before any Super stage (`1` × 7).

### Giant-ring memory

A touch leaves a signature an idle ring cannot. `SSEntryFlash_Init` copies the
ring's position into `Obj_SSEntryFlash`, which is allocated in another SST slot.
For a few frames two slots therefore hold the ring's position and subtype on
the same frame, until the flash deletes the ring at its fourth frame. The
flash's subtype is the bit `loc_618D0` sets. Each earlier segment of the zone
visit is scanned in full; there is no row window.

The first version required only "two object routines at one position" in a
segment's last 256 rows. That window was a fitted search constant, and the
weaker test is not exact over a whole segment. `SSEntryRing_Display` deletes a
ring through `Go_Delete_SpriteSlotted` both when it was consumed and when it
went off screen (`loc_61928` → `loc_6196A`). So an off-screen ring also shows
two routines at its position, and so does the 50-ring award (`loc_61794`). The
full-segment measurement found 41 such non-touch positions (for example S+T `fbz`
×4, `lrz` ×3, `cnz` ×3, Knuckles `icz` ×3). The two-slots-on-one-frame
signature, restricted to giant-ring positions, occurs exactly once per segment
that entered a special stage or the shrine through a giant ring, 49 segments
across the five runs. Every occurrence carries the flash, at that segment's
end, and there are none elsewhere.

Rings spent for 50 rings (`loc_61794`) also set their bit but create no flash,
so no recording establishes them. The TraceChaser export of
`Collected_special_ring_array` at each boundary (below) would cover them.

The zone visit runs back through special and bonus stages and the shrine
excursions. A level of another zone that the run left by advancing to the next
level ends it: the act-2 results' full `SaveGame` clears the array
(loc_2DCB6 → loc_C4CC).

### Kept respawn table: broken monitors

The 2026-12-01 user ruling says the object respawn and ring-status tables are
not imported as values; they are reconstructed by replaying the ROM's own
writes from recorded events. A monitor break and a confirmed enemy
defeat leave different bits in `Object_respawn_table`.

The table is cleared by the object manager's first `Load_Sprites` pass
(loc_1B6CA, sonic3k.asm:37469-37478) unless `Respawn_table_keep` is still set
there. The level init clears the flag before that pass when
`Last_star_post_hit` is zero, except for $1701 and the bonus zones
(loc_63B4 to loc_6400, sonic3k.asm:7826-7851; `Load_Sprites` at 7882). The
recorded entry `respawn_table_keep` and `last_star_post_hit` therefore say
whether a load kept the table. A star-post bonus entry sets the flag and runs
`Clear_SpriteRingMem`, which clears only bit 7 of live objects
(sonic3k.asm:61970, 37988-37999), so bit 0 of a broken monitor survives.

`Obj_MonitorBreak` sets that bit 0 (sonic3k.asm:40710), and `Obj_MonitorInit`
then builds the placement as a broken shell with no collision
(sonic3k.asm:40510-40518). `Obj_Monitor` dispatches on `routine`: Main is $02
and Break $04 (sonic3k.asm:40493-40498). A recorded break is a slot whose
`object_state` steps directly from routine $02 to $04 at the same position.
Recorder slot sampling is limited to objects near the player, but a break
needs player contact. Walking back from the target, every earlier level
segment of the same zone and act contributes its breaks, and the walk stops
after the first one whose own load cleared the table. Each break is confirmed
against the loaded level's monitor placements and applied in
`importAfterLevelInit`, after the entry camera snap re-seats placement and
before the first object pass builds a monitor. Run-chain continuations keep
the engine's live table and never come here.

### Kept respawn table for defeated enemies and broken terrain

An offscreen deletion usually clears bit 7. A defeated enemy can leave it
set. For Cluckoid, Spiker and Spikebonker, the recorded slot history can establish
which path ran. The waiting placeholder (`loc_85AD2`) yields its original
position. Its continuation must be the matching enemy at the same position
in the same slot. The next recorded owner must be `Obj_Explosion` or its
first active routine `loc_1E66E`. The explosion can be at the enemy's new
position. The earlier placement still owns the bit.

Sky Sanctuary's EggRobo can also leave the bit set. The waiting object
resumes at `loc_9151E`. The fighter at `loc_9159A` must turn into an
explosion. The fly-by at `loc_91526` has a single exit at `loc_91570`,
which deletes the object without clearing the bit. Only a later removal
of that same fly-by qualifies (sonic3k.asm:198550-198608).

Breakable terrain uses the same placement table. The rock, wall and cork
each replace their own slot with a specific fragment. Its first recorded
position can already differ from the intact placement. Match the intact
position and both routines. A nearby fragment alone proves nothing.

The original slot keeps its respawn address through the explosion or the
first moving fragment. Require a later removal of that same owner. A live
fragment at the transition causes `Clear_SpriteRingMem` to clear bit 7
(sonic3k.asm:37988-37999). Other pieces can disappear independently.

An unrelated owner, missing predecessor or non-increasing frame breaks
the chain. Reconstruction uses only changes since the last clear in the
matching zone and act. It requires one placement by ID and original
position in the active S3KL or SKL layout.
The normal destruction path keeps that placement from spawning. It never
creates an explosion on entry or writes the monitor's bit 0. Other unproven
bit 7 causes remain in `unresolved()`.

### Kept ring-status table: consumed rings

`Load_Rings`' first routine calls `sub_EB1A`, which wipes `Ring_status_table`
unless `Respawn_table_keep` is set (loc_E8BE, sonic3k.asm:18268-18270;
sub_EB1A, 18599-18609). The level init decides the flag before `Load_Rings`
runs (sonic3k.asm:7826-7851, `Load_Rings` at 7883). The walk follows each
predecessor's recorded level-mode `zone_act_state` timeline, not the
manifest's starting act. A predecessor that ends in the destination's zone and
act contributes the events of that final phase. If a seamless act reload began
that phase mid-segment, the walk ends there, because every such reload clears
`Rings_manager_routine` and `Respawn_table_keep` together (loc_4FD62,
sonic3k.asm:104776-104784). A predecessor that ends in another layout, such as
the Hidden Palace shrine ($1701) whose load keeps the table, is transparent
when it consumed no ring; otherwise the walk stops there as unresolved.
`Test_Ring_Collisions` writes `$0604` on a touch (loc_EAC6, 18549) or -1 on a
Lightning attract (18588), and skips any nonzero word
(Test_Ring_Collisions_NextRing, 18514-18516). A sparkle ends at -1 (sub_E994,
18395-18418), as does one still running at a star-post bonus entry
(Clear_SpriteRingMem, 37988-38017). TraceChaser records each zero-to-nonzero
write as a `ring_consumed` aux event with the table index, the layout ring's
position and the kind. Each kept predecessor contributes its events; the
engine marks the layout ring at each position collected, without a sparkle.

Unresolved, and listed in `unresolved()`:

- The recorder's first row of each segment is its diff baseline, so a ring
  consumed on that row has no event.
- A predecessor recorded before `ring_consumed_per_frame` contributes nothing
  and is named.

### Session-lived vine angle

`AIZ_vine_angle` drives the resting swing of the Angel Island giant vines
(loc_2248A, sonic3k.asm:46880-46894; the anchor adds `subtype & $F0`,
46810-46812). Power-on clears all RAM (Init_ClearRAM, sonic3k.asm:161-163;
the cold-boot `CrossResetRAM` clear, 405-410). After that, Level and the
special stage clear `Oscillating_table` only up to this word
(sonic3k.asm:7654, 10642), so it runs for the whole session. Its only writer is
`ChangeRingFrame`, which adds $180 (sonic3k.asm:9729) once per `LevelLoop`
iteration (7942). The engine's session-lived `Sonic3kGlobalAnimationState`
already carries it across loads, so a run-chain continuation needs nothing. A
standalone segment starts the word at zero and enters with the wrong swing
phase.

The 2026-12-01 ruling covers this as reconstruction: the count of
`ChangeRingFrame` calls is replayed from recorded predecessor rows, not taken
from a recorded value of the word. The same iteration increments
`Level_frame_counter` (7921), which Level clears at every load (7570). The
per-row `gameplay_frame_counter` therefore counts loop iterations, and lag
frames, which run no iteration, are already excluded. Pause loops inside
`Pause_Game`. Each level or bonus segment contributes its epochs:

- **Reload inside the loop** (death, next zone, bonus stage). `Restart_level_flag`
  leaves after the counter increment and before `ChangeRingFrame` (7926), and
  Level fades (7556) before it clears the counter, so the rows show the epoch's
  maximum. The epoch contributes maximum - 1. **This edge comes from the
  listing alone.** No recorded vine follows such a reload, so no fixture
  witnesses it.
- **Exit to a special stage.** The recorder starts the special-stage segment on
  the first `Game_mode` $34 sample. The level's final iteration, which set that
  mode, lands in the frame that belongs to neither segment. The epoch
  contributes maximum + 1.

Every recorded S3K level and bonus segment starts at counter 1. Every
level-to-level or level-to-bonus boundary shows its reload in the tail rows,
so these two edges cover every recorded run. Any other shape leaves the word
unresolved. The run must start at power-on, with its first level row before
the title's 900-frame demo wait could expire (sonic3k.asm:5552, 5654-5660),
because attract demos also run `LevelLoop`.

The derived count was checked against the recorded vine chains (comparison
only), using the ROM's segment placement (`PositionFromParent`,
sonic3k.asm:46955-46969). In the Tails full chain, aiz_4's subtype $06 vines
fit 11504 iterations exactly, the unique best of 512 phases (357 of 363
segment offsets equal). aiz_2's subtype $C9 vine fits 1367 (29 of 29). The
word is seeded in `importAfterLevelInit`, before the first iteration's
anchors read it.

## Special stages

`S3kSpecialStageReplayHarness` no longer defaults to the Chaos set. It calls
`importAtSpecialStageEntry(carried)` and initialises
`Sonic3kSpecialStageProvider.initializeStage(stage, FAST, reward)` with the
stage and set that `sub_85B0` chooses from the carried state. No recorder export
was added.

## Reviewed row-0 imports

| import | verdict |
|---|---|
| `applyBonusStageEntry` rings (row 0) | **Moved.** Ring_count survives the bonus reload. The import reads the manifest's `rings_before` on the start-table entry. The bonus entry hands that count to the provider. S3K returns and the [KiS2 checkpoint paths](#s2-family-checkpoint-entry) have separate rules. |
| `seedSegmentEntrySolidBits` (row-0 path bits) | **Moved** under the import. These are carried `Saved_solid_bits`/`Saved2_solid_bits`. |
| `seedSegmentEntryVelocity` (row-0 angle, `anim`, `prev_anim`, `mapping_frame`) | **Removed.** These are not carried state. `Level` clears `Object_RAM` on every load (loc_60DE, sonic3k.asm:7649-7651), so row 0 holds what `SpawnLevelMainSprites` and frame 0 compute. The method's comment claimed they "survive the load"; the clear contradicts it. Measured: with the seed removed, the full `-Ptrace-replay-r7` and `-Ptrace-segments` profiles were identical in every class (status, error count, first error) to the same tree with the seed kept. The engine already computes these values. |

## Recorded entry RAM (`level_entry_ram`, 2026-11-04)

TraceChaser a9f8b94 (branch `bugfix/ai-trace-saved-block-export`, `d89e30b8d`)
adds `level_entry_ram` to every S3K level and bonus segment's metadata. It is
sampled on the same first PreLevel frame as `last_star_post_hit` and holds the
full `Saved_*` and `Saved2_*` blocks plus the carried counters. Special-stage
segments do not carry it.

The live counters are sampled before the level's own initialisation. On a
fresh, start-table entry, `Ring_count` and `Timer` still hold the previous
zone's values, which loc_63B4 then clears, so they are not imported. Only
what the ROM itself carries is used:

| ROM variable | Engine owner | Source |
|---|---|---|
| `Ring_count`, `Extra_life_flags`, `Timer` on a restore entry | `LevelGamestate` | `Load_Starpost_Settings`: the `Saved2_*` block when `special_bonus_entry_flag` is set (loc_2D2C2), otherwise `Saved_*`. The `Saved_*` rings and extra-life flags are zeroed without `respawn_table_keep`; the timer is reloaded with `Timer_frame` 59 and the second stepped back one |
| `Ring_count` in a bonus stage | `LevelGamestate` | live `ring_count` (the bonus reload keeps it) |
| path bits on a restore entry | Player 1 | the restore block's `solid_bits` |
| `Camera_max_Y_pos` / `Camera_target_max_Y_pos` | `Camera.setMaxY` / `setMaxYTarget` | restore block |
| `Dynamic_resize_routine` | `restoreEventRoutineState` (the big-ring return's owner) | restore block |
| `Mean_water_level`, `Water_full_screen_flag` (water levels only) | `WaterSystem` | restore block |
| `Last_star_post_hit` checkpoint | `CheckpointState.restoreFromSaved` (index, `Saved_X/Y_pos`, `Saved_camera_X/Y_pos`), activation mark, saved rings/timer/bounds/path bits | `last_star_post_hit` & `$7F`; `Saved_*` block |
| `Life_count` | `GameStateManager` (via `NativeGameStateOps`) | live `life_count` |
| `Collected_emeralds_array`, `Chaos_emerald_count`, `Super_emerald_count` | `GameStateManager` | live counters (replace the ledger) |
| `Collected_special_ring_array`, `Current_special_stage` | `GameStateManager` | live counters (replace the touch derivation) |

Bounds, resize routine and water are written after the engine's camera and
level-event initialisation, as `Load_Starpost_Settings` follows
`Get_LevelSizeStart`. Everything else is written at the existing entry point.
Both writes are in the one declared-position entry step, before row 0.

Water restoration writes the saved mean and full-screen flag only.
`Load_Starpost_Settings` (sonic3k.asm:61800-61856) leaves
`Target_water_level` and `Water_speed` as initialized by the destination.
The imported mean must not become a synthetic target. The ROM-backed
`TestTraceSegmentCarriedWaterRestore` uses the recorded HCZ Saved2 entry:
its mean is 1664 while the fresh target is 1280. It fails on the old target
write and passes when only the mean is restored. Continuous bonus returns
use the same mean-only rule through their production owner.

The declared placement still owns the entry camera. The import leaves the
art priority, loaded zone, loaded act and apparent zone alone.

### Apparent act on a standalone checkpoint return

At `Level` (sonic3k.asm:7571-7580) the current zone and act identify the
terrain. The apparent act can differ across a seamless transition.
`CheckLevelForWater` (sonic3k.asm:9787-9795) reads both before the level
events see the player. For example, Knuckles may return to Angel Island
Act 2 terrain with Act 1 still displayed.

On 15 December 2026 the user approved the apparent act at standalone
entry. The import checks the observed placement branch against
`special_bonus_entry_flag` and the return bit of `last_star_post_hit`.
It uses only the selected `Saved` or `Saved2` block. The post number and
destination must match the recording and the loaded ROM level. The
apparent word must name that same zone and a valid act no later than
the loaded act. If any check fails, direct-entry initialization stands.
On a difference, set the apparent act once and run the level's existing
water initialization before the camera and events. The saved mean and
full-screen flag still apply after those initializers. A continuous run
carries its own apparent act.

### Derived versus recorded

- **Emerald array and counts, and ring counts:** every recorded S3K level and
  bonus segment agrees with the ledger and the manifest
  (`recordedEntryRamAgreesWithEveryDerivedValue`).
- **`Collected_special_ring_array`:** the touch derivation never set a bit the
  ROM didn't. It agrees on 117 of 146 recorded level segments and misses bits
  on 29, for two reasons:
  - the zone-visit boundary was wrong for excursions. The array survives into
    the Hidden Palace shrine (`dez23*`) and the LRZ boss act (`hpz22*`, zone
    $16), because no full `SaveGame` runs on those transitions.
  - rings spent for 50 rings (loc_61794) set bits without a flash: S+T `icz_2`,
    `soz_2`; Knuckles `lbz_2`; Tails `mgz_3`, `lrz_3`.
  The recorded value is now imported. The derivation remains only for fixtures
  without `level_entry_ram`.

## `Last_star_post_hit`

A segment that returns from a star-post bonus stage re-enters standing on the
star post it used. The ROM carries `Last_star_post_hit` across the return: the
bonus exit restores it from `Saved_last_star_post_hit` (loc_4A024,
sonic3k.asm:96716-96726), and a special-stage return sets bit 7 (loc_9D02,
sonic3k.asm:12708-12712). Each star post's init compares its subtype with the
byte and starts already hit when the byte is not lower (loc_2CFC0 to loc_2D008,
sonic3k.asm:61613-61633).

Source: `metadata.last_star_post_hit`, the raw `$FFFE2A` byte TraceChaser
d98a2aa latches at the first PreLevel frame of the segment's load. The policy-B
branch's re-recording provides it. The import sets the checkpoint's activation
mark to the byte's low seven bits; the engine's star-post init already models
loc_2D008 through that mark. A zero byte (start-table entry) sets nothing. The
manifest's `starpost_bonus` `last_star_post_hit` cannot stand in. It is sampled
after loc_2D4CA zeroes the byte (sonic3k.asm:61959-61964), and it reads 0 on
every such transition.

Before this was carried, a star-post bonus return re-entered on an un-hit post.
With the carried rings, the post spawned bonus stars on frame 0 where the ROM
spawns none. That aborted Tails `lrz_3` at 2445 (KosM FIFO full) and gave
Knuckles `lbz_2` row-0 queue errors. Measured after carrying the byte: `lrz_3`
is a failure with no abort, 1152 errors from row 73. `lbz_2` has 6 errors
(ring timing) through row 1085, then aborts at 1086 on a separate defect: the
`LbzFinalBoss1Instance$MuzzleLaserChild#head` rewind reference to an
unregistered `LaserHeadChild`. The replay now reaches that boss state.

### The engine's `Last_star_post_hit` (`lastCheckpointIndex`)

Other ROM readers test the byte directly. SSZ ScreenInit (`tst.b
(Last_star_post_hit).w`) is the measured case, modelled in the engine as
`CheckpointState.lastCheckpointIndex`. When only the activation mark was
carried, SSZ1 star-post returns took the fresh-arrival path
(`SszArrivalControllerObjectInstance`), and S+T `hpz_2`/`hpz_3` fell to row-0
first errors. With `level_entry_ram` the import restores the full checkpoint:
the index, the `Saved_*` position and camera pair, and the saved rings, timer,
bounds and path bits. A death reload then restores the ROM's saved state.

## Entry provenance (policy B)

The entry hook takes no position on whether a segment is a fresh start or a
return. Policy B can establish the engine's return state before
`importAtSegmentEntry` runs. The import then writes the same values the engine's
return path would otherwise restore from its saved block.

### Native continuation bank: observed separately from live counters

`start_table` describes player placement, not whether a load carries native
continuation state. LRZ boss entry loc_63C14 (sonic3k.asm:131250-131259) and
DEZ boss entry loc_7F310 (sonic3k.asm:169871-169879) set `Act3_flag` and copy
live rings/time to a separate bank. The title loop tests the flag at loc_62B6
(sonic3k.asm:7762-7767), clears it at loc_62FE (sonic3k.asm:7782-7783), and
loc_63B4 (sonic3k.asm:7826-7833) clears live counters on a zero-star-post entry.
The first screen event consumes nonzero bank values at loc_59B1C
(sonic3k.asm:119410-119424) or loc_5A49A (sonic3k.asm:120364-120378).
These operations have no `FixBugs` conditional; the shipped `FixBugs=0` path
remains the model.

The generic first-PreLevel `level_entry_ram` export now includes the native
byte `act3_flag` at `$FFEE5E`, word `act3_ring_count` at `$FFEF5E`, and long
`act3_timer` at `$FFEF60`. Encoded stores/reads in the pinned locked-on ROM
verify the addresses and widths. This is the existing latch, before the flag
clear and bank consumption, not a sample inferred from a later row. Schema v5
still owns the contract; recorder provenance remains opaque.

Both original Sonic+Tails and Tails complete-chain BK2s were re-recorded with
the native BizHawk2.11 harness, without movie edits, state writes or bounds.
Whole-file audits establish identical logical physics, aux, timing and manifest
contents. Native metadata adds these three fields and the recording date;
deterministic gzip normalization reproduces the old compressed payload bytes.
The native observations are:

| Entry | Flag | Act3 rings | Act3 timer (raw long) |
| --- | ---: | ---: | ---: |
| Sonic+Tails `hpz22` | 255 | 233 | 202496 |
| Tails `hpz22` | 255 | 127 | 199453 |
| Sonic+Tails `dez23_8` | 255 | 163 | 335625 |
| Tails `dez23_8` | 255 | 86 | 264719 |
| Legacy Sonic+Tails `hpz22_completerun` | 255 | 144 | 267044 |
| Legacy Sonic+Tails `dez_completerun` | 255 | 1 | 405557 |

The later `hpz22_2` checkpoint entries observe zero flag/bank and continue to
restore Saved rings335/68. Ordinary fresh MGZ observes zero flag/bank too;
its nonzero preload live counters remain ineligible. Saved2 special-stage
returns retain their independent saved bounds, water and emerald identity.
No native same-destination fresh HPZ movie was manufactured: ROM-backed fresh
entry and zero-flag resolver tests protect that boundary separately.

`TraceSegmentCarriedState.nativeContinuation` resolves only a complete bank
with an observed nonzero byte flag and valid widths/timer bytes. Missing or
invalid observations remain unresolved; zero flag carries no bank. Neither
live counters, predecessor physics rows nor destination identity can fill a
gap. Timer conversion preserves the exact bank, without Saved's second
decrement or forced frame59.

The December 2 rulings add the ring and shield words. At standalone level
entry, `TraceSegmentCarriedStateImport` may stage an observed
`act3_ring_count` when the recorded `act3_flag` is a nonzero byte.
A zero or missing flag makes the recorded word ineligible, including a
stale nonzero word. Ring admission is independent of timer admission.
`LevelContinuationCarry` stages the word without writing the live count.
The destination event consumes it once and the transition snapshot
captures its lifecycle for rewind.
The same exits save Player 1's `status_secondary` to
`Saved2_status_secondary`, which loc_69E0 (sonic3k.asm:8311-8355) reads during
the destination load. Under the same flag condition a recorded
`saved2_status_secondary` gives its fire, lightning or bubble shield through
the load's own restore; an unrecorded word gives none. All four recorded
Act 3 entries in the two manifest runs hold `$21`, a lightning shield.

On 14 December 2026 the user approved the observed `act3_timer` once on
standalone entry with a complete continuation bank. The first PreLevel
latch must supply a nonzero byte flag, an unsigned ring word (zero is
valid), and a minute word from 0 to 9 followed by second and frame bytes
from 0 to 59. A missing or malformed timer contributes no time. There
is no fallback to live counters, row zero or the length of the previous
stage. The same destination event consumes a nonzero timer and resumes
the clock. A continuous run always uses its own saved time.

On the original standalone movie, the latch at raw frame 380390 reads
`$00041324` (4 minutes, 19 seconds, 36 frames) for the Lava Reef boss.
Starting the clock at zero added 39 frames to the tally. At frame 459443
the Death Egg boss receives `$00063035` (6 minutes, 48 seconds, 53 frames).
`TestS3kLegacyCompleteRunEntryProvenance` pins those observations.
`TestTraceSegmentCarriedStateResolution` covers the eligibility rules.

The December 3 amendment admits the primary `Saved_status_secondary` bank
where loc_69E0 restores it. The standalone carry takes only its Bubble arm,
loc_6A4E (sonic3k.asm:8348-8355). The load must pass
SpawnLevelMainSprites_SpawnPowerup (sonic3k.asm:8299-8310) into loc_69E0,
and the primary byte must survive it.
loc_63B4 clears it when `Last_star_post_hit` is zero (sonic3k.asm:7826-7835).
A surviving Fire or Lightning primary wins at loc_69E0, so Saved2 is not read
for an Act 3 entry with one. Native BizHawk callbacks show Knuckles HCZ4
(BK2 64461) and solo Tails HCZ3 (BK2 55301) leave loc_6A4E with `$41` and the
Bubble Shield. Lightning (loc_6A28) is also restored natively, for example
Knuckles AIZ4 and HCZ2. Both layouts emit Player 1 first. The earlier
writer always labelled that slot
`"sonic"`. The current writer follows `Player_mode` and names a solo
Tails or Knuckles (SpawnLevelMainSprites, sonic3k.asm:8389-8426 and
s3k-aux-events.md section 3.10). A sidekick row cannot supply these bits.
A restored Lightning Shield no longer
attracts rings the predecessor already collected, because the kept
`Ring_status_table` is rebuilt (see
[Kept ring-status table](#kept-ring-status-table-consumed-rings)).
`TestStandaloneSegmentCarries` checks those Lightning banks arrive once, at
entry.
Run-chain continuations use the bank created by their live predecessor's
exit. `TestLevelEntryProvenance` exercises standalone and prepared
destinations, including DEZ3 and LRZ3 consumption. `TestLevelContinuationCarry`
exercises the live bank lifecycle.

Player velocity, position fractions, animation and routine fields remain
outside this bank. Level clears player object RAM at loc_60DE
(sonic3k.asm:7649-7653). For example, the Tails ICZ intro writes its own `$0480`
Y velocity at Obj_LevelIntroICZ1Tails (sonic3k.asm:77367-77388), and the ending
director writes `$0800` ground velocity at loc_5D8BC
(sonic3k.asm:123673-123692). Row-0 differences in those fields require their
production initialization/dispatch investigation, not additional carried-state
imports. The recorded `ddz` ending is zone `$0D`, act 2; zone `$0C` Doomsday is
a separate regression control.


## Wave 8 final qualification — 2026-11-04

Runtime `a98857cdb` composes the carried camera/saved-block implementation with
current develop `663b86216`. DDZ's strict recorded-entry oracle is green;
HCZ2 advances from 3422 errors at row 0 to 26 at row 6640. These are fixture
comparisons, not whole-zone or expanded-route certificates.

The still-aborted Sonic+Tails `aiz_2` trace changes 191 to 260 groups but reduces
actual ERROR tuples 22924 to 21803. Fresh baseline/candidate controls reproduce
the complete reports and row-996 closure. Identical observers capture all 996
common rows and 45816 fields per arm, with no expected-value or coverage changes.
There are 6545 added and 7666 removed tuples, with zero additions on a baseline
error-free/all-MATCH row. The baseline already has an ERROR on every captured
row; the candidate has 84 error-free rows. First added row 256 camera Y is ROM
`$042C`, baseline `$0390`, candidate `$0430`, after the candidate's row-84
frontier. Full P1/P2/camera snapshots and raw tuples are preserved outside Git.
No observation of row 996 or its suffix is invented, and the unregistered
Knuckles reference is not repaired by this entry-state work.

The temporary observer uses the existing Jackson serializer on completed
`FrameComparison` records and closes each gzip member before returning.
Unmodified and observed report/body controls match, allowing only separately
evidenced Java identity-hash/source-line differences. All instrumentation is
restored. One earlier unavailable-Gson compilation failed before tests; it is
preserved, not counted as engine evidence. Exact sources, commands, patches,
raw gzip streams and gate results are under
`/tmp/wave8-aiz2-exact-row-gate-20261104/`.

Full current-base trace profiles, inherited ordinary failures, source-qualified
skip accounting and remaining limits are in the
[wave 8 frontier record](../../status/trace-frontier-log.md).

## S2-family checkpoint entry

Standalone S2 and KiS2 import the emerald count and the checkpoint values the
ROM saves across the load. An observed checkpoint entry supplies its placement branch and checkpoint ID to the
level loader. The loader selects the authored Obj79 and runs its normal
checkpoint assembly, including the game's ring and placement rules. A
continuous run keeps the checkpoint bank earned during gameplay.

`Obj79_LoadData` loads `Saved_Ring_count`
(kis2disasm/s2.asm:47978-47985). Stock S2 clears `Ring_count` on the next
instruction, and the `gameRevision<>3` conditional removes that clear in KiS2.
A standalone KiS2 special-stage return (`stage_exit`) imports the manifest's
`rings_after` once. On 15 December 2026 the user approved the saved ring
count after a KiS2 death. A `death_restart` may use the same field when the
destination level and act agree and the observed `starpost_restore` names
the same nonzero checkpoint as the inbound transition. Reject a missing
or out-of-range count. The death frame's ring count is irrelevant.
`RingRules.checkpointRestoresSavedRings()` keeps stock S2 at zero.
Start-table restarts have no saved post. Continuous runs keep their own bank.

The same routine reloads `Saved_Solid_bits` (s2.asm:44788), which `Obj02_Init`
(s2.asm:38929) copies to the sidekick. A cold S2-family special-stage return
imports the recorded path pair. The recorder labels the slots `sonic`
and `tails` even when Knuckles occupies Player 1. Reading the first slot
keeps the secondary path (`$0E0F`) on the Chemical Plant return.
Death restarts and level advances leave
the collision path to the level loader.

## S2-family emerald count

`loc_36172` (s2.asm:72583-72593) awards the emerald and increments the
separate count byte. `Sonic_CheckGoSuper` (s2.asm:37456-37462) reads that byte.
A cold standalone S2 or KiS2 entry applies the latest observed manifest count
through `TraceSegmentCarriedStateImport` before replay. This includes native
start-table placement, where the entry only applies the count. Missing
observations leave the live count alone. The manifest provides no individual
stage collection flags.
