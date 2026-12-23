---
name: s1disasm-guide
description: Use when locating Sonic 1 disassembly routines, labels, compression types, or verified ROM offsets.
---

# Sonic 1 disassembly lookup

The root is `docs/s1disasm/sonic.asm`. Object routines are split under
`_incObj/`; mappings and animation scripts are under `_maps/` and `_anim/`.
Art labels commonly begin `Nem_`; object fields use `obRoutine`, `obX`, `obY`.

Disassemblies are optional research submodules; initialize the relevant one if
needed. Runtime data comes from the user-supplied ROM, not these reference files.

## Lookup commands

Run from the worktree root with the matching submodule initialised.
Set `ROM_PATH` to the verified absolute REV01 image path. For another
reference checkout pass `-Ddisasm.path` with its absolute directory.
Queued test properties do not set `-Drom.path` for `exec:java`.

```bash
python3 tools/testing/maven_queue.py -Dmse=off compile exec:java "-Drom.path=$ROM_PATH" \
  -Dexec.mainClass=com.openggf.tools.disasm.RomOffsetFinder \
  "-Dexec.args=--game s1 search Nem_Crabmeat" -q
python3 tools/testing/maven_queue.py -Dmse=off exec:java "-Drom.path=$ROM_PATH" \
  -Dexec.mainClass=com.openggf.tools.disasm.RomOffsetFinder \
  "-Dexec.args=--game s1 verify Nem_Crabmeat" -q
```

Look for `VERIFIED` at `0x35EB0` for this example. The tool can return
success even on `MISMATCH` or `NOT FOUND`. With a binary include, use
`find <label>` to search the ROM directly if the calculated offset fails.
Check the owning pointer before relying on a match.

Use `rg -n 'Nem_Crabmeat' docs/s1disasm/sonic.asm` to inspect callers and dispatch tables.
For split files, use `rg --files` under the relevant disassembly directory.

When citing disassembly lines in code or docs, name the label beside the numbers
(`Label (_incObj/18 Platforms.asm:N-M)`) and count lines in the pinned revision; your local checkout
may differ. `python3 tools/disasm/disasm_citations.py check <paths>` verifies them.

## Porting details

S1 mapping frames have a byte piece count and 5-byte pieces (signed byte X).
Y offsets are signed bytes. Decode the size byte and flags using the existing
mapping loader; sprite tiles are column-major. Do not reuse a parser for a
different mapping format solely because the art looks similar.

The shipped disassembly build uses `FixBugs = 0`.
Model that branch, including its bugs. When porting a conditional, comment the
flag, chosen branch, and what the fixed branch changes. Preserve instruction
width, signedness, carry, and fallthrough where they affect the routine.

## Conditional routing

For object/boss integration, use the matching implementation skill.
For PLC/DPLC queue ownership use `../plc-system/SKILL.md`; for compared trace
fields or timing admission use `../trace-replay-bug-fixing/SKILL.md` and the
current timing contract it references. This lookup skill does not select replay behavior.
