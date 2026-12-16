# Mystic Cave Act 1 · Sliding spikes and lost rings

## Sonic and Tails at native width · 16 December 2026

The spike assembly (`$76`) moves relative to its mount. Obj76_Init
(s2.asm:55847-55864) saves that X. After movement loc_28EC2
(s2.asm:55899-55901) passes the saved position to MarkObjGone2
(s2.asm:30237-30248). ObjectsManager_Main (s2.asm:33032-33036) latches
the camera for the next pass. Testing the moving tip or reading the new
camera before placement releases a slot too soon.

| Check | Observed result |
| --- | --- |
| Camera crosses from `$077F` to `$0782` | A mount at `$06B0` survives the current pass and leaves on the next pass. |
| The tip moves left of `$0680` | The mount remains loaded. Both [boundary tests](../../../../src/test/java/com/openggf/tests/objects/TestS2MarkObjGoneUnloadDecision.java) failed on `acc9650853` and pass with the fix. |
| [Act 1](../../../../src/test/resources/traces/s2/mcz/metadata.json), row 735 | The mount keeps slot 20 through the placement pass. The incoming crate can no longer take that slot. |
| Row 772 | The scattered ring appears in slot 20. Previously it took slot 32 with the same initial movement. |
| Row 815 | At X 2,140 the ring reaches Y 1,159 with vertical speed −21. The old slot yielded Y 1,176 and speed +28. |
| All 6,085 rows | All 7,907 ring observations agree on occupied slots and moving state. All 7,657 moving samples also agree on both coordinates, both fractions and both velocities. The old build differed on 160 rows even when ignoring slot numbers. |

Obj37_Main (s2.asm:25209-25231) adds the object loop counter to the
interrupt count for the floor test. Moving by twelve slots changes which
updates can bounce. The fix changes only the assembly's unload decision.

The reference used the REV01 cartridge and `s2-lvl-select-MCZ.bk2` from
power-on. Row zero is input 2,811. I compared the same ring observations
before and after changing the spike on a combined release rehearsal based
on `acc9650853`. The observer read completed Java updates and every native
input, including repeated gameplay counters. Neither supplied state to
gameplay. The focused checks also ran separately on this branch.

The second act and both full emerald runs passed their regular replay
assertions. The Act 2 hit at row 877 still needs a separate check of when
a newly allocated ring starts moving. These checks leave competition,
other widths, alternate approaches and complete act coverage open.
