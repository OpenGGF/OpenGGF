"""Record one desktop release's files before archiving it for updates (#1539).

Pass the staged package root and release asset name. The updater checks the
installed copy before changing anything. Its authority for incoming bytes
is the digest of the complete archive on the release.
"""
import hashlib
from pathlib import Path
import sys


def write_inventory(root, asset):
    paths = sorted(root.iterdir())
    if asset == "OpenGGF-macos.zip":  # The bundle is assembled in the Maven output directory.
        paths = [root / name for name in ("OpenGGF.app", "config.yaml.example", "LICENSE",
                                          "LICENSES", "NOTICE.md", "CREDITS.md")]
    inventory = root / "OpenGGF.files"
    with inventory.open("w", encoding="utf-8", newline="\n") as output:
        print(f"OpenGGF/1 {asset}", file=output)
        for item in paths:
            if item == inventory:
                continue
            if item.is_symlink():
                raise ValueError(f"Linked path in release package: {item}")
            for path in sorted(item.rglob("*")) if item.is_dir() else [item]:
                if path.is_symlink():
                    raise ValueError(f"Linked path in release package: {path}")
                if path.is_dir():
                    continue
                with path.open("rb") as file:
                    digest = hashlib.file_digest(file, "sha256").hexdigest()
                print(digest, path.relative_to(root).as_posix(), sep="  ", file=output)


if __name__ == "__main__":
    write_inventory(Path(sys.argv[1]), sys.argv[2])
