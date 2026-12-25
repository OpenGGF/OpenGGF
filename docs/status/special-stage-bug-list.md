# Bug List

Last updated 2026-12-16

`Sonic2SpecialStageManager` supports solo Tails and Sonic with Tails,
including team input delay, position swapping and separate ring counts. The
[S2 special-stage renderer](../../src/main/java/com/openggf/game/sonic2/specialstage/Sonic2SpecialStageRenderer.java)
draws the character-specific HUD.

## Open Bugs

- [ ] When Sonic jumps, his shadow should stay on the floor, not follow him up.
- [ ] First Checkpoint for Special Stage 1 comes too quickly, so rings are hidden to prevent rainbow pattern on them
- [ ] "SONIC RINGS" text is incorrectly hidden during "GET XX RINGS" text
- [ ] Sonic does not animate during start of Special Stage. He should be animated from the start.
- [ ] Check the Emerald shadow and the failed exit on later stages and
  other character choices. The stage-one comparison below covers two inputs.

## Checked against the cartridge

- **Steering.** Holding Left or Right from rest clears either rim on
  the same update. Releasing for one update can put the right side one
  angle step ahead. The signed shift in `SSPlayer_Traction` (s2.asm:69845-69852)
  rounds the two directions differently. Keep that behaviour. The
  [steering tests](../../src/test/java/com/openggf/game/sonic2/specialstage/TestSonic2HalfPipeSteering.java)
  exercise both sides, coasting and recovery.
- **Emerald position and failed exit.** The [stage-one check](../architecture/designs/2026-10-22-s2-special-stage-slot-topology.md#stage-one-at-the-final-ring-check-2026-12-16)
  matched 301 visible Emerald and shadow observations. On the failed
  attempt the speed went from 12 to zero within two movie inputs of
  the decision. The letters continued moving. The two routes agreed
  with the cartridge on ring totals, speed and release flags across
  2,217 passes. This leaves wall-clock pacing unmeasured.

## Resolved Bugs

- [x] "COOL" and "NOT ENOUGH RINGS" checkpoint wings stay fixed while only
  the independent hand peer bobs (`862ed8689`; ROM Obj5A peer-object split,
  renderer and rewind coverage).

## ROM-Accurate Investigation Plan

Each fix must be verified against the original `docs/s2disasm/` disassembly (REV01). Do not tune constants or approximate behavior.

## Verification Approach

1. **Lock revision**: Use REV01 ROM and matching disassembly build (`fixBugs=0`)
2. **Create repro scripts**: Emulator savestate + input movie for each bug
3. **Log RAM variables**: Track key state (player status bits, object routines, timers)
4. **Compare frame-by-frame**: ROM vs recreation until first divergence
5. **Translate exact logic**: Match condition ordering, sign handling, and early-outs
