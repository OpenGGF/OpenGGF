---
name: scd-implement-boss
description: Use when implementing or changing a Sonic CD boss (act 3 Good/Bad Future) or its capsule, on the shared object engine.
---

# Sonic CD bosses

Each act 3 links its own object index with the boss and its parts. A boss is
CD objects (`scd-implement-object` applies) plus a fragment, an arena, a hit
graph and a hand-off. Worked example: Palmtree Panic, `objects/boss/ppz/`
(Eggman $2A, body, legs, shoulder, arms, bumpers) and `objects/boss/CdCapsule`.

## Where things go

- The `objects/boss/<zone>/` package contains `<Zone>BossObjects`. Its
  `CdBossFragment` implementation supplies `register` (IDs from `<Zone>/Object Index
  (Act 3).asm` or `rN/object_index_3.asm`, ID = entry position + 1),
  `registerArt`, `levelEvents`, `hostsLevelEvents`. On act 3 the registry asks
  it first, then stage-scoped zone, shared, common.
- Catalogue owner `boss<zone>`: `tools/soniccd/object_catalogue_boss<zone>.py`
  (found by name), generated `object-catalogue-boss<zone>.tsv`, accessor like
  `PpzBossCatalogue`. Anchor every mapping, script and data table (walk,
  explosion offsets, speeds). Verify the generated table with e.g.
  `python3 tools/soniccd/object_catalogue.py --media-root "$MEDIA_ROOT" --owner bossppz --check`.
  `MEDIA_ROOT` contains the USA CUE/BIN layout under `USA/`. Omit `--check`
  when regenerating the selected table. Never transcribe disc data.
- Register `CdCapsule` at the ID in the index and use `CdCapsule.registerArt`.

## Parts

- Extend `CdBossPart`: 16.16 position (`xLong/addXLong`), `routine`,
  `mapFrame`, `colType/colStatus` (`TouchResponseProvider`), `animate(table)`,
  `spawn` (FindObjSlot), `explode` (explosion $18, `st oRoutine2`, FM $9E),
  `fmSound`, `subCpu`, `loadPalette(id)`, `loadCapsulePalette()`,
  `RewindRecreatable` via `shell(spawn)`. Name scratch bytes by use in a zone
  base (`PpzBossPiece`); never model slot offsets.
- Keep links (`var_2e/30/32`) in typed mutable fields. Check
  `DefaultObjectRewindPolicies`. Structural names such as `arm`, `shoulder`,
  `parent` and `boss` default to transient for object references unless a
  specific policy applies. Use `@RewindCapturedReference` where the exact
  object must survive restore. Clear links once a part stops reading them.
  When the routine checks a slot occupant's ID, retain the slot and use
  `slotHoldsId` as in [Sonic CD objects](../scd-implement-object/SKILL.md).
- Allocate in the asm's FindObjSlot order inside the parent's routine.
- Same offset as byte and long (thigh `var_3c`) is one field with accessors.
- Read what a subroutine leaves in registers: `sub_20C500` returns a1/a2 on a
  bumper and the shoulder, so the routine's first pass stops (FixBugs = 0).
- `bset/bclr/bchg` return the old bit (`testAndSet`/`clear`/`toggle`);
  `addq.l #4,sp; rts` skips AnimateObject/DrawObject: override `drawn()`.

## Arena, events, presentation

- After the object pass the level-event hook runs, in the main loop's order:
  `CdStageExit.afterObjectPass` (levelRestart), then only while `scrollLock`
  is clear `CdBossLevelEvents.run` (your `levelEvents`), then `CdStageEvents`
  (RunLevelEvents' bottom-boundary tail, 4 px a frame, all stages). Return
  `hostsLevelEvents() = true` once you host the act 3 branch: the tail then
  takes the target from the camera's max-Y target that your boss and events
  write, instead of its own act 3 fallback.
- The boss owns `bossFight`/`bossFlags` (`bossFight()`, `bossFlags()`); events
  and zone inputs read it (QQZ `setBossFlags`, WWZ `WwzStageSignals.bossFlags`,
  MMZ `boss_door_flag`, PPZ/CCZ picture masks). `bossFight` also drops the
  player's 56-px right extension: `gameState().setScreenLocked(bossFight)`.
- Camera: `leftBound` = `setMinX`, `rightBound` = `setMaxX`, bottom and
  target = `setMaxY`, target = `setMaxYTarget`, current = `setMaxYCurrent`,
  `camYCenter` = `get/setYPosBias`. CamBounds: +2 left, +4 right.
  `CdBossLevelEvents.checkBossStart` is `CheckBossStart`/`SetBossBounds`.
- Art: `CdBossArt.vramAfter(art, TITLE_CARD_PLC, bossPlc)`, `register`, `key`.
- Sound: FM by native ID, sub-CPU by command ID (`subcpu-audio-commands.tsv`:
  $67 `SCMD_BOSSMUS`, $7E `SCMD_STOMPSFX`, zone future music after escape).

## Touch and hits

- `$C0` types of size $3C-$3F go through `Player_TouchEnemy` while
  `bossFight` is 1: the shared BOSS branch rebounds or hurts. A
  `TouchResponseListener` clears `colType` (`PpzBossEggman.touched`). Other
  `$C0` types: `usesS3kTouchSpecialPropertyResponse() = true`. `$80` hazards.
- The boss polls part `colType`s for hits; keep quirks (PPZ: a non-rolling
  touch hurts the player and still counts).

## Act end

`CdCapsule` runs `StartResults`, holds the player's input while `ctrlLocked`
forces `playerCtrlHold`, and spawns `CdResults`, whose `NextLevel` reports
`CdStageExit.actCleared`; IPX goes to the next zone (stage select: the title).
MMZ hands off from its own last routine.

## Local PPZ recording example

The original tools were user-local under `$NATIVE_ROOT/rehost-boss-ppz/_tools/`.
Check that directory and its README before using these examples. For new
canonical V5 recordings follow [bizhawk-headless-trace](../bizhawk-headless-trace/SKILL.md).

1. `drive.py <R?3C> <name> <inputs.json> <frames>`: boss probe run (~2 s), env
   `BOSS_IDS=2A,2B,..` picks the logged slot IDs; `events.py` summarises.
2. Reach the arena with Right and periodic jumps from `rehost-fixtures`' route.
3. `chunks.py` (greedy random 24-frame chunks scored by hits), copy it for
   other goals (`bumper_search.py`); run one search at a time.
4. `record_boss.py <payload> <name> <inputs.json> <frames> <shots>` with
   `BOSS_OUT=<native dir>`: BK2, v5 trace, `probe/` RAM CSVs, screenshots.
Record a clean fight, a hit, a death, the act end and each special contact.

## Checks

```bash
python3 tools/testing/maven_queue.py -Dmse=off -Dtest=TestCczBossRewindLinks,TestSszBossRewindLinks test
python3 tools/testing/maven_queue.py --suite trace \
  "-Dtest=TestSonicCdRunChain#bossMovieAdvancesToNextRound+bossMovieRejectsEarlyNextRoundReadiness"
```

- The rewind tests check capture after a linked part leaves the scene.
  Exercise the changed boss's own links across removal and restore.
- The USA disc run checks the transition to the next round. Its negative
  control changes readiness in a temporary copy. `CdStageObjectCheck` samples
  R12A on this route. Passing this test alone cannot verify individual boss
  routines, hit counts or pictures.
- When local probes exist, compare player, camera and bounds through the
  capsule break. Check each slot's ID, position, routine, collision and hits
  against the recorded observations. For pictures use the
  [exporter's sampling boundary](../scd-implement-object/SKILL.md#tests-and-native-checks)
  and compare the sprite region against a tiles-only control.
- Run `python3 tools/testing/maven_queue.py --suite guards` for shared changes
  and check citations with `python3 tools/disasm/disasm_citations.py check`.
