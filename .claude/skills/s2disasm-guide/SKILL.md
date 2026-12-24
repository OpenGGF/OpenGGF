---
name: s2disasm-guide
description: Use when locating Sonic 2 disassembly routines, labels, compression types, or verified ROM offsets.
---

# Sonic 2 disassembly lookup

The root is `docs/s2disasm/s2.asm`; most object routines are inline.
Look for `ObjXX`, `ObjXX_Index`, `ArtNem_`, and `Map_` labels. Sprite mappings
live under `mappings/sprite/`; object fields use `routine`, `x_pos`, `y_pos`.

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
  "-Dexec.args=--game s2 search ArtNem_SpecialHUD" -q
python3 tools/testing/maven_queue.py -Dmse=off exec:java "-Drom.path=$ROM_PATH" \
  -Dexec.mainClass=com.openggf.tools.disasm.RomOffsetFinder \
  "-Dexec.args=--game s2 verify ArtNem_SpecialHUD" -q
```

Look for `VERIFIED` at `0xDD48A` for this example. The tool can return
success even on `MISMATCH` or `NOT FOUND`. With a binary include, use
`find <label>` to search the ROM directly if the calculated offset fails.
Check the owning pointer before relying on a match.

Use `rg -n 'ArtNem_SpecialHUD' docs/s2disasm/s2.asm` to inspect callers and dispatch tables.
For split files, use `rg --files` under the relevant disassembly directory.

When citing disassembly lines in code or docs, name the label beside the numbers
(`Label (s2.asm:N-M)`) and count lines in the pinned revision; your local checkout
may differ. `python3 tools/disasm/disasm_citations.py check <paths>` verifies them.

## Porting details

Stock S2 mapping frames have a word piece count and 8-byte pieces, including
the two-player tile word. KiS2 and S3K use 6-byte pieces without that word.
Both use signed word X and signed byte Y offsets. Decode the size byte and flags using the existing
mapping loader; sprite tiles are column-major. Do not reuse a parser for a
different mapping format solely because the art looks similar.

The shipped disassembly build uses `fixBugs = 0`.
Model that branch, including its bugs. When porting a conditional, comment the
flag, chosen branch, and what the fixed branch changes. Preserve instruction
width, signedness, carry, and fallthrough where they affect the routine.

## Conditional routing

For object/boss integration, use the matching implementation skill.
For PLC/DPLC queue ownership use `../plc-system/SKILL.md`; for compared trace
fields or timing admission use `../trace-replay-bug-fixing/SKILL.md` and the
current timing contract it references. This lookup skill does not select replay behavior.
