"""Compact the packaged i18n/ ARB copy so all 19 locales fit inside OpenGGF's 8 MiB mod catalog budget.

Authored catalogs under src/main/resources/i18n/ remain untouched pretty-printed ARB with full
authoring metadata (origin, reviewed) for tools/i18n/catalogs.py. Only the build output under
classes/i18n/ is minified, retaining sourceHash (and review stamps when reviewed=true) as required
by CatalogRepository at runtime.
"""
import argparse
import json
from pathlib import Path

COMPACT = (",", ":")


def compact_catalog(classes: Path) -> None:
    i18n = classes / "i18n"
    source_dir = i18n / "source"
    locales_dir = i18n / "locales"
    if not source_dir.is_dir():
        return
    source_patterns = {}
    for src_file in sorted(source_dir.glob("*.arb")):
        doc = json.loads(src_file.read_text(encoding="utf-8"))
        for key, value in doc.items():
            if not key.startswith("@") and isinstance(value, str):
                source_patterns[key] = value
        src_file.write_text(json.dumps(doc, ensure_ascii=False, separators=COMPACT), encoding="utf-8")

    if not locales_dir.is_dir():
        return
    for loc_file in sorted(locales_dir.glob("*.arb")):
        doc = json.loads(loc_file.read_text(encoding="utf-8"))
        out = {}
        for key, value in doc.items():
            if key.startswith("@@"):
                out[key] = value
                continue
            if key.startswith("@"):
                continue
            if value == source_patterns.get(key):
                continue
            out[key] = value
            meta = doc.get("@" + key)
            if isinstance(meta, dict):
                xg = meta.get("x-openggf")
                if isinstance(xg, dict):
                    slim = {}
                    if "sourceHash" in xg:
                        slim["sourceHash"] = xg["sourceHash"]
                    if xg.get("reviewed") is True:
                        slim["reviewed"] = True
                        if "translationHash" in xg:
                            slim["translationHash"] = xg["translationHash"]
                    if slim:
                        out["@" + key] = {"x-openggf": slim}
        loc_file.write_text(json.dumps(out, ensure_ascii=False, separators=COMPACT), encoding="utf-8")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("classes", type=Path)
    args = parser.parse_args()
    compact_catalog(args.classes)
