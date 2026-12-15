# S2 Casino Night act 1: partial Sonic matrix

[Recorded level setup, December 2026](../trace/2026-12-14-five-game-trace-validation.md).
The continuous stock movie enters Casino Night with the preceding campaign’s
art state. The level setup check separates block mapping, both player
dispatches and the first sprite table visible to the interrupted animated-art
routine.

Canonical slot: `CASINO_NIGHT_1`, engine zone 3 / act 0. This is a local regression
matrix under the [level standard](../../../guide/contributing/level-test-standard.md),
not an act-completion certificate. Evidence and exact commands are in the
[2026-10-22 validation record](../2026-10-22-native-gap-assertions.md).

| Obligation | Executable assertion / inlet | Qualified configuration | Remaining gap |
| --- | --- | --- | --- |
| OBJECT / local ROUTE forced-spin tunnel | `TestS2Cnz1Headless.testForcedSpinTunnelEntry`: positioned approach at top-left (7787,921); initially standing with pinball mode clear; Right-only input must produce rolling plus pinball mode and reach X>7915 | Shared production CNZ1; Sonic; default fixture viewport/donor/team only | All five production width presets, supported donors/characters and team ownership remain unqualified |
| OBJECT roll ownership elsewhere | [Launcher/flipper/cage record](../../research/2026-10-16-s2-object-roll-ownership.md) | Historical local evidence, not rerun here | This tunnel assertion does not recertify those separate interactions |
| ENTRY / EVENT / CAMERA / LIFE / LOAD / BOSS / whole ROUTE | No new whole-act obligation discharged by this change | Unrun | Alternate routes, slot outcomes, native competition, checkpoint/death/reload and exit composition |
| REWIND | No new tunnel before/active/after replay in this slice | Unrun | Trigger crossing state, forced-roll release, participant authority and supported width/donor products |
| PRESENT / ORACLE | ROM placement plus actual roll/pinball state; Obj84 `loc_212C4` owns forced entry | Logic only | Native pixels/audio and timing comparison remain separate |

Arrival alone cannot satisfy the tunnel row: disabling the forced-roll action
must fail even if Sonic still reaches the far-side coordinate. The test never
presses Down and asserts the initial clear state, so pre-existing rolling cannot
satisfy the outcome.

Obj86 local landing regression (2026-11-08):
`TestFlipperRollOwnership.bothFlipperTypesRetainTheirRomWidthByteForNewLandings`
reads the ROM's width byte and distinguishes horizontal collision width19 from
standable width24; vertical collision width35 still uses the same24-pixel top.
The production two-human planner witness independently exercises the offset
landing. This closes that object geometry edge only; supported width/donor
products, complete native slot/flip goals and whole-act certification remain
outside this local check. Existing flipper graph rewind and both rewind guards
are included in the focused validation selection.

The same two-human route exercises Obj44 with human P2 after the landing.
`TestBumperObjectInstance.touchLatchUsesNativePlayerSlotForHumanAndCpuTails`
asserts the ROM's slot-based pending bits for both human and CPU P2; complete
slot-machine/flip goals still require a fresh planner qualification. This adds
no whole-act or viewport/donor coverage claim.
