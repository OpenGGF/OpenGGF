#!/usr/bin/env python3
"""Generate the shared Japanese/European stage tables for Sonic CD.

Inputs are the three user-supplied split retail CUE sets. The original generators
locate each operand in the selected program. A shared catalogue is emitted only
after comparing the entire 70 stage and three demo files. The USA tables and
the positions of missing columns are checked too. No disc bytes are exported.
Origin: regional player support, December 2026.
"""
from __future__ import annotations

import argparse
from contextlib import ExitStack
from pathlib import Path
import sys

sys.path.insert(0, str(Path(__file__).resolve().parent))
import ccz_cycle_catalogue
import mmz_presentation_catalogue
import object_catalogue
import player_stage_tables
import ppz_cycle_catalogue
import qqz_cycle_catalogue
import ssz_presentation_catalogue
import stage_catalogue
import ttz_catalogue
import wwz_presentation_catalogue
from regional_program_catalogue import open_region
from stage_inventory import require


def verify_shared_stages(root: Path) -> None:
    with ExitStack() as stack:
        discs = [open_region(stack, root, region) for region in ("USA", "Japan", "Europe")]
        files = [stage + "__" for stage in stage_catalogue.STAGES] + ["DEMO11A", "DEMO43C", "DEMO82A"]
        for name in files:
            usa, jp, eu = (disc.file(name + ".MMD;1") for disc in discs)
            require(jp == eu, f"European and Japanese {name} differ")
            require(usa != jp, f"{name} has no regional layout difference")


def catalogues(root: Path, region: str):
    for module in (stage_catalogue, player_stage_tables, ccz_cycle_catalogue, ppz_cycle_catalogue,
                   qqz_cycle_catalogue, ttz_catalogue, wwz_presentation_catalogue,
                   ssz_presentation_catalogue, mmz_presentation_catalogue):
        yield module.OUTPUT, module.generate(root, region)
    yield stage_catalogue.DEMO_OUTPUT, stage_catalogue.generate_demos(root, region)
    for owner in object_catalogue.OWNERS:
        yield object_catalogue.output_path(owner), object_catalogue.generate(owner, root, region)


def check_schema(path: Path, usa: str, shared: str) -> None:
    def rows(text):
        return [line.split("\t") for line in text.splitlines() if not line.startswith("#")]

    a, b = rows(usa), rows(shared)
    require(a[0] == b[0], f"{path.name}: columns differ")
    for x, y in zip(a[1:], b[1:], strict=True):
        require(x[0] == y[0], f"{path.name}: different stages")
        for name, old, new in zip(a[0], x, y, strict=True):
            require((old == "-") == (new == "-"), f"{path.name} {x[0]}: missing regional {name}")
            if name.endswith(("Id", "Tile", "Priority")) or name in ("kind", "slot"):
                require(old == new, f"{path.name} {x[0]}: shared value differs for {name}")


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    parser.add_argument("--media-root", type=Path, required=True)
    parser.add_argument("--check", action="store_true")
    args = parser.parse_args()
    root = args.media_root.expanduser()
    verify_shared_stages(root)
    originals = dict(catalogues(root, "USA"))
    for path, shared in catalogues(root, "Japan"):
        usa = originals[path]
        require(usa == path.read_text(), f"Stale USA table: {path}")
        check_schema(path, usa, shared)
        target = path.parent / "jp-eu" / path.name
        if shared.splitlines()[1:] == usa.splitlines()[1:]:
            require(not target.exists(), f"Redundant table: {target}")
            continue
        shared = shared.replace("from the Japan disc", "from the identical Japanese and European stage programs")
        if args.check:
            require(target.read_text() == shared, f"Stale regional table: {target}")
        else:
            target.parent.mkdir(parents=True, exist_ok=True)
            target.write_text(shared)
        print(f"{'Checked' if args.check else 'Wrote'} {target.name}")


if __name__ == "__main__":
    main()
