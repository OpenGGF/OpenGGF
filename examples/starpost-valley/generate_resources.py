"""Compact the packaged i18n/ ARB copy so all 19 locales fit inside OpenGGF's 8 MiB mod catalog budget.

Keep all messages, locale parents, source hashes and review stamps. The build copy can omit
authoring provenance and the default reviewed=false. The original files keep both.
"""
import argparse
import json
from pathlib import Path


def unique_keys(pairs):
    # The runtime rejects duplicates. Don't let a JSON rewrite hide one.
    result = {}
    for key, value in pairs:
        if key in result:
            raise ValueError(f"Duplicate catalog key: {key}")
        result[key] = value
    return result


def compact_catalog(classes: Path) -> None:
    i18n = classes / "i18n"
    for path in sorted(i18n.glob("*/*.arb")):
        doc = json.loads(path.read_text(encoding="utf-8"), object_pairs_hook=unique_keys)
        if path.parent.name == "locales":
            for key, meta in doc.items():
                if not key.startswith("@") or key.startswith("@@") or not isinstance(meta, dict):
                    continue
                stamp = meta.get("x-openggf")
                if isinstance(stamp, dict):
                    stamp.pop("origin", None)
                    if stamp.get("reviewed") is False:
                        del stamp["reviewed"]
        path.write_text(json.dumps(doc, ensure_ascii=False, separators=(",", ":"), allow_nan=False),
                        encoding="utf-8")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("classes", type=Path)
    args = parser.parse_args()
    compact_catalog(args.classes)
