---
name: s3k-disasm-guide
description: Use when locating Sonic 3 & Knuckles disassembly routines, labels, compression types, or verified ROM offsets.
---

# Sonic 3 & Knuckles disassembly lookup

The primary locked-on source is `docs/skdisasm/sonic3k.asm`.
Prefer its S&K-half addresses below `0x200000`; `s3.asm` describes the S3 half.
If both halves match, choose the reference actually used by the locked-on routine.
Some objects legitimately point into the S3 half; do not invent an S&K substitute.
Look for compression markers in labels such as `ArtKosM_`, `ArtKos_`
and `ArtNem_`. Confirm the format at the loader or PLC. A `.bin`
extension alone tells you little.

Disassemblies are optional research submodules; initialize the relevant one if
needed. Runtime data comes from the user-supplied ROM, not these reference files.

## Lookup commands

Run from the worktree root with the matching submodule initialised.
Set `ROM_PATH` to the verified absolute locked-on image path. For another
reference checkout pass `-Ddisasm.path` with its absolute directory.
Queued test properties do not set `-Drom.path` for `exec:java`.

```bash
python3 tools/testing/maven_queue.py -Dmse=off compile exec:java "-Drom.path=$ROM_PATH" \
  -Dexec.mainClass=com.openggf.tools.disasm.RomOffsetFinder \
  "-Dexec.args=--game s3k search ArtNem_LRZBigSpike" -q
python3 tools/testing/maven_queue.py -Dmse=off exec:java "-Drom.path=$ROM_PATH" \
  -Dexec.mainClass=com.openggf.tools.disasm.RomOffsetFinder \
  "-Dexec.args=--game s3k find ArtNem_LRZBigSpike" -q
```

Look for `FOUND` at `0x15183A` for this example. The S3K profile starts
without offset anchors. `search` lists sources and can print “not found in
ROM” when `verify` cannot calculate an address. Use `find` for a binary
include. It reports a candidate match, so check the half, decompression and
owning pointer. A label-only result cannot prove a byte match.

Use `rg -n 'ArtNem_LRZBigSpike' docs/skdisasm/sonic3k.asm` to inspect callers and dispatch tables.
For split files, use `rg --files` under the relevant disassembly directory.

When citing disassembly lines in code or docs, name the label beside the numbers
(`Label (sonic3k.asm:N-M)`) and count lines in the pinned revision; your local checkout
may differ. `python3 tools/disasm/disasm_citations.py check <paths>` verifies them.

## Porting details

Standard S3K mapping frames have a word piece count and 6-byte pieces (signed word X).
Stock S2 uses 8-byte pieces with an extra 2P tile word. Y offsets are signed bytes.
Decode the size byte and flags using the existing
mapping loader; sprite tiles are column-major. Do not reuse a parser for a
different mapping format solely because the art looks similar.

The shipped disassembly build uses `FixBugs = 0`.
Model that branch, including its bugs. When porting a conditional, comment the
flag, chosen branch, and what the fixed branch changes. Preserve instruction
width, signedness, carry, and fallthrough where they affect the routine.

## Zone-set distinction

`S3kZoneSet.forZone(zone)` follows `loc_1B6A8` (sonic3k.asm:37451-37469).
For the unsigned zone byte, `$00–$06` and `$0E–$15` select the 256-entry
S3KL table (`Sprite_Listing3`). `$07–$0D` and `$16` upwards select the
185-entry SKL table (`Sprite_ListingK`). FBZ is ID 4 and uses S3KL object IDs
while its level is from the S&K half. Resolve IDs with
`Sonic3kObjectRegistry.getPrimaryName(id, zoneSet)`.
Level-half decisions are separate: inspect the owning predicate, such as
`SSEntry_CheckLevel` (`Current_zone < 7 && Current_zone != 4`).

## Conditional routing

For object/boss integration, use the matching implementation skill.
For PLC/DPLC queue ownership use `../plc-system/SKILL.md`; for compared trace
fields or timing admission use `../trace-replay-bug-fixing/SKILL.md` and the
current timing contract it references. This lookup skill does not select replay behavior.
