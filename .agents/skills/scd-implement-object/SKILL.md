---
name: scd-implement-object
description: Use when implementing or changing a Sonic CD object or badnik from the scddisasm, on the shared object engine.
---

# Sonic CD objects

Sonic CD's object system is Sonic 1's: 32 reserved slots, then 96 `dynObjects`;
5-byte mapping pieces; `AnimateObject` is AnimateSprite. Port the routine, not
the slot: never model `oVar` bytes or addresses.
Find routines and the stage's dialect with `scddisasm-guide`.

## Where things go

- Extend `objects/common/CdObject` under `game/soniccd/objects/`. Register
  in the owning fragment, e.g. `PpzObjects`, `SharedObjects` or `CommonObjects`.
  The act 3 boss fragment takes precedence, then the applicable zone,
  shared and common registrations.
- Resolve IDs from the stage's object index. Use `registrar.object` for a
  fixed ID and `registrar.stageObject` with the catalogue column for a varying
  ID. See `SharedObjects` and `object_catalogue_shared.py` for `rollTunnelId`.
- Examples: `CdRing` (children with `addDynamicObjectAfterCurrent` =
  FindNextObjSlot), `CdMonitor` (touch, solid, break, children with
  `addDynamicObject` = FindObjSlot), `CdSpring` (four orientations, player
  writes), `CdSpikes`/`CdBoulder` (SetObjectTileID), `CdFloatBlock` (time
  zone, TopSolidObject), `CdCheckpoint` (child, saved state), `CdTestBadnik`
  and `PpzBadnik` (`killAsEnemy(player, layer, fromBadnik)`), `CdExplosion`/`CdPoints` (script + delete),
  `CdTitleCard`/`CdHud`/`CdResults` (reserved slots, screen space).
- In-place slot rewrites (`move.b #id,oID(a0)`): `detachSlotForTransfer` +
  `addReplacementAtTransferredSlot` (`CdExplosion` -> `CdFlower`).

## Slots and execution order

- Allocate as the routine does: `findObjSlot(child)` for `FindObjSlot` /
  `SpawnObject` (first free dynamic slot; the child may run next frame),
  `findNextObjSlot(child)` for `FindNextObjSlot` / `SpawnObjectAfter` (after
  this slot; the child runs later in this pass). Both return false when full.
- A child that tests its parent (`movea.w var,a1; cmpi.b #id,oID(a1)`) keeps
  the parent's **slot number** and calls `slotHoldsId(slot, id)` every turn
  (`slotOccupant(slot)` for the object there). Never hold the parent by Java
  reference: a parent removed by `CheckObjDespawn` is unloaded, not destroyed,
  and a child holding it outlives native's. Examples: `ObjSnakeBlocks`, the
  spike chain, tube door caps.
- A byte copy of a spawner's slot copies its draw state too: `copyDrawState`.
- The spawner walks the layout in stored order (`StoredOrderObjectLayout`), and
  the spawner runs before the object pass (`SpawnerBeforeObjectPass`).

## Semantics `CdObject` already gives you

- `x`, `y` (centre, `oX`/`oY`), `priority` (`oPriority` → `RenderPriority.bucket`),
  `tileWord` (`oTile`: palette and priority), `width`, `yRadius`.
- `renderFlagOnScreen()` = `tst.b oSprFlags` (last frame's DrawObjects).
- Despawn: override `despawnsByCheckObjDespawn()` → true when the routine ends
  in `CheckObjDespawn`; otherwise the object is never range-unloaded. Override
  `isCustomOutOfRange` for an own check (see `CdSpring`, initial X).
- `subtype2()` = `oSubtype2` of the layout entry; `timeZone()`, `zone()`, `act()`.
- `flags()` = `CdLevelFlags`: `ctrlLocked`, `scrollLock`, `goodFuture`,
  `specialStage`, `timeOver`, `projDestroyed`, `playerCtrlHold`.
- `animator(e -> e.someAnimations(), anim)` → `CdAnimator.step()` returns 2 on
  `$FC` (add it to your routine).

## Art

- Object art is VRAM: `CdObjectArtProvider` decodes the level PLC and PLC 1 into
  `CdStageVram`; a sheet is the window at the object's `oTile`. Draw with
  `drawFrame(key, frame, hFlip, vFlip)` (uses `tileWord`'s palette line).
- Keep a zone's anchors in `tools/soniccd/object_catalogue_<z>.py`. The
  generated `src/main/resources/soniccd/object-catalogue-<z>.tsv` and
  `objects/<z>/<Z>ObjectCatalogue.java` accessor belong together. Register
  sheets in `<Z>Objects.registerArt` and keep per-load state in
  `art.zoneArt(Type.class, ...)`. See `PpzObjectArt`.
- Anchors: the instruction that loads the table, e.g. `217C AAAAAAAA 0004 317C
  05A8 0002`; `PPPP` = d16(PC), `00QQ` = d8(PC,Xn); modes `required`,
  `optional`, `ambiguous`. To check PPZ against a USA CUE/BIN layout, set
  `MEDIA_ROOT` to the directory containing `USA/` and run
  `python3 tools/soniccd/object_catalogue.py --media-root "$MEDIA_ROOT" --owner ppz --check`.
  Omit `--check` only when regenerating that owner's table. Never transcribe
  tables or read the disassembly at runtime.
- Later-PLC or copied art: build the sheet from `art.vram().copy()` with the cue
  decoded or the bytes written (`CommonObjectArt.registerLevelEnd`).
- Badnik art comes from later cues (title card: PLC 2; section art:
  `Section Art Load.asm`). Load them through `CdStageVram.loadPlc` before
  registering the sheet; queue timing is not modelled.
- `SetObjectTileID`: `provider.objectTileId(index, subtype2())`; sheets: `art.objectTileIds(index)`.

## Rules

- Cite every constant and branch as `Label (File.asm:a-b)`. The label must sit
  at or before the range (≤250 lines); `python3 tools/disasm/disasm_citations.py check`
  runs in the pre-commit hook. Model `FixBugs = 0`.
- No zone-name tests in shared code; a per-stage difference is catalogue data or
  a profile value (e.g. the explosion tile word column).
- Player writes use the shared playable API as `CdSpring` does; touch via
  `TouchResponseProvider`/`Listener` (enemy kill: `TouchResponseAttackable` +
  `killAsEnemy`).
- Collision types `$C0` decode as BOSS; a special (non-boss) `$C0` object
  overrides `usesS3kTouchSpecialPropertyResponse()`. Native tests a special
  touch on **every** frame of overlap, so such an object also overrides
  `requiresContinuousTouchCallbacks()` to return true; the engine default fires
  once per overlap (`CczBumper`, `ObjBreakableWall`, the bumper platform).
- PLC waits (`tst.l plcBuffer`): `CdPlcQueue.framesToDrain` (level frames;
  lag frames do not decode). `CdTitleCard` and `CdResults` show the countdown.

## Solids: CD's SolidObject, exactly

- Implement `ReevaluatingSolidObject` and call `solidObject(Entry.SOLID | TOP |
  BOTTOM)` from `update` where the routine calls `SolidObject`,
  `TopSolidObject` or `BtmSolidObject`. It returns d0 (top/bottom contact).
  Call it twice if the routine does (`CdFloatBlock`).
- The routine reads `oWidth`/`oYRadius` (`width`, `yRadius`), the retained
  on-screen bit, and `solidXVelocity()`/`solidYVelocity()` for riders. Never
  return a `SolidObjectParams` of your own.
- ID tests in Object Solid.asm are `solidRole()`: `SPRING` ($A),
  `MONITOR` ($19), `PASS_UNDER` (spinning disc, 9), `CRUSH_EXEMPT` (capsule,
  $15); `solidSpringFacesUp()`, `solidVerticallyFlipped()`.
- Object bits: `stoodOn(player)` (bit 3), `pushedBy(player)` (bit 5),
  `clearStoodOn()`, `clearPushedBy(player)`; an object's own `jsr
  GetOffObject` is `ObjectManagerInternalAccess.releaseFromReevaluatingSolid`.
- `.CheckFloor` runs for still objects: a solid whose top is level with the
  terrain releases its rider. The routine is
  `level/objects/ReevaluatingSolidRoutine` (S1 differences in its javadoc).
- Two dialects exist (`src/Level/_Objects` and `src/objects` + `rN`); check
  which one the stage includes (`<Zone>/Act N <Period>.asm`).

## Tests and native checks

Use the [Maven queue](../../../tools/testing/README.md) and check disc
discovery and skips. The USA CHD suffices for the installed stages. Optional
R52B controls also need local recordings (`-Dsoniccd.native.root` or
`<media root>/../native`). Keep those files outside the repository.

```bash
python3 tools/testing/maven_queue.py -Dmse=off -Dtest=TestPpzDynamicRewind,TestCdChildRestoreFidelity test
python3 tools/testing/maven_queue.py --suite trace \
  "-Dtest=TestSonicCdStageTraceReplay#canonicalStage+oneExtraRingOnTheCompletedSampleFailsAtThePhysicalRow"
```

- Exercise the changed behaviour, including a destructive restore for dynamic
  children. The examples cover PPZ fragments and missiles, CCZ shards, time
  stars and checkpoint links. Extend the relevant case for the actual object.
- `canonicalStage` covers R11A and R51A. The negative control changes a
  temporary copy of R11A and checks that the extra ring fails at the physical
  row. Never edit the committed observations to force a failure.
- For slot evidence, see `TestSonicCdRunChain.campaignMovieCrossesItsNativeBoundary`.
  `CdStageObjectCheck` processes each physical row through
  `CdStageReplaySession.Row.comparisonIndex()`, removals before appearances.
  It compares IDs in slots 32–127 and positions for recorded near samples.
  Use `requireSeen` to prove the intended class was sampled. Compare at the
  completed pass without moving gameplay to match a row.
- For pictures, establish the exporter’s sampling point first. In the original
  local recordings a `probe.sh` shot at offset + row + 1 paired with engine
  level frame `lf(row + 1) - 1`. A `record_boss.py` shot of its own row paired
  with `lf(row) - 1`. The display uses the preceding pass's sprite and scroll
  data. Do not pick the closest-looking frame. Report unpaired shots as
  uncertified.
