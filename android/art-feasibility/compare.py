"""Compare frame state with HotSpot and report the first differing fields."""

import csv
import hashlib
from pathlib import Path
import sys

desktop, device = map(Path, sys.argv[1:])
failed = False
for game in ("s1", "s2", "s3k"):
    for fm in ("off", "fast", "accurate"):
        for rewind in ("false", "true"):
            name = f"{game}-{fm}-{rewind}"
            try:
                expected, actual = [
                    list(csv.DictReader((folder / f"{name}.csv").read_text().splitlines()))
                    for folder in (desktop, device)
                ]
            except FileNotFoundError as error:
                print(f"{name}: missing {Path(error.filename).name} in {Path(error.filename).parent.name}")
                failed = True
                continue
            if len(expected) != 3600 or len(actual) != 3600:
                print(f"{name}: incomplete ({len(expected)} desktop, {len(actual)} device)")
                failed = True
            for frame, (left, right) in enumerate(zip(expected, actual), start=1):
                if left != right:
                    fields = sorted(left.keys() | right.keys())
                    details = ", ".join(f"{field} {left.get(field)} -> {right.get(field)}"
                                        for field in fields if left.get(field) != right.get(field))
                    print(f"{name}: frame {frame}: {details}")
                    failed = True
                    break
            else:
                digest = hashlib.sha256((device / f"{name}.csv").read_bytes()).hexdigest()
                print(f"{name}: {min(len(expected), len(actual))} equal rows, SHA-256 {digest}")
sys.exit(failed)
