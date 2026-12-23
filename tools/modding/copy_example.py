#!/usr/bin/env python3
"""Copy one editable project listed by an unpacked Creator Kit. See Discover's source lessons."""

import argparse
import hashlib
import json
from pathlib import Path
import re
import sys
import tempfile


def copy_example(kit: Path, example: str, destination: Path):
    """Copy exactly the exported source files. Ignore local builds, config and other additions."""
    kit = kit.resolve(strict=True)
    if not re.fullmatch(r"[a-z0-9][a-z0-9._-]*", example):
        raise ValueError("Use a directory name from the kit's examples folder")
    if destination.is_symlink() or destination.exists() or destination.resolve().is_relative_to(kit):
        raise ValueError("Choose a new directory outside the Creator Kit")
    manifest = json.loads((kit / "creator-kit.json").read_text(encoding="utf-8"))
    if not isinstance(manifest, dict) or manifest.get("formatVersion") != 1 or not isinstance(manifest.get("sha256"), dict):
        raise ValueError("Unsupported creator-kit.json")
    prefix = f"examples/{example}/"
    files = {key[len(prefix):]: digest for key, digest in manifest["sha256"].items()
             if key.startswith(prefix)}
    if "src/main/resources/META-INF/openggf-mod.yaml" not in files:
        raise ValueError(f"No exported project named {example}")
    source = kit / "examples" / example
    if "LICENSE" not in files:
        raise ValueError("Licence missing from creator-kit.json")
    destination.parent.mkdir(parents=True, exist_ok=True)
    with tempfile.TemporaryDirectory(dir=destination.parent) as scratch:
        project = Path(scratch) / "project"
        for name, expected in files.items():
            if "\\" in name or ":" in name or any(p in ("", ".", "..") for p in name.split("/")):
                raise ValueError(f"Invalid path in kit: {name}")
            path = source / name
            if path.resolve(strict=True) != path or not path.is_file():
                raise ValueError(f"Expected a regular source file: {path}")
            data = path.read_bytes()
            if hashlib.sha256(data).hexdigest() != expected:
                raise ValueError(f"Kit source changed: {path}. Unpack a fresh matching kit.")
            output = project / name
            output.parent.mkdir(parents=True, exist_ok=True)
            with output.open("xb") as stream:
                stream.write(data)
        if destination.is_symlink() or destination.exists():
            raise FileExistsError(destination)
        project.rename(destination)
    return destination


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("example", help="project directory under examples/")
    parser.add_argument("destination", type=Path, help="new project folder outside the kit")
    args = parser.parse_args()
    try:
        print(copy_example(Path(__file__).resolve().parents[1], args.example, args.destination))
    except (OSError, ValueError) as error:
        print(f"Could not copy example: {error}", file=sys.stderr)
        return 1
    return 0


if __name__ == "__main__":
    sys.exit(main())
