#!/usr/bin/env python3
"""Check diagnostic noninterference or pair native and engine capture evidence.

Inputs: two capture sidecars, their unscaled PNGs and any declared output files.
Origin: the AIZ2 ending animation controls and eight-frame mispair (#254, #255).
Read-only. See tools/media/README.md for the observation and review contracts.
"""
import argparse
import hashlib
import io
import json
from pathlib import Path
import re
import sys

from PIL import Image


def require(condition, reason):
    if not condition:
        raise ValueError(reason)


def unique_object(pairs):
    result = {}
    for key, value in pairs:
        require(key not in result, f"duplicate JSON key {key!r}")
        result[key] = value
    return result


def read(path):
    data = json.loads(path.read_text(encoding="utf-8"), object_pairs_hook=unique_object)
    require(isinstance(data, dict), f"{path}: expected a JSON object")
    return data


def number(value, name):
    require(type(value) is int and value >= 0, f"invalid {name}: {value!r}")
    return value


def label(value, name):
    require(isinstance(value, str) and value.strip(), f"missing {name}")
    return value


def identity(data, role):
    require(data["role"] == role, f"expected {role} sidecar")
    keys = ("source", "build_sha256", "movie_sha256", "config_sha256", "clock", "boundary")
    result = {key: label(data[key], key) for key in keys}
    for key in keys[:4]:
        require(len(result[key]) in ((40, 64) if key == "source" else (64,))
                and re.fullmatch("[0-9a-f]+", result[key]), f"invalid {role} {key}")
    require(result["boundary"] in ("completed", "pre-step"), "invalid observation boundary")
    require(isinstance(data["frames"], list) and data["frames"], f"empty {role} selection")
    return result


def clip_rows(clip):
    """Validate TraceCaptureManifest's inclusive clip and optional omission map."""
    match = re.fullmatch(r"frames:(\d+):(\d+)", clip["name"])
    require(match, "expected an explicit frames:START:END clip")
    start, end = map(int, match.groups())
    require(start <= end, "inverted clip")
    require(type(clip.get("tail_frames", 0)) is int and clip.get("tail_frames", 0) == 0,
            "explicit windows cannot have tail frames")
    if clip.get("skip_lag_frames", False) is False:
        require("skipped_lag_rows" not in clip and "frame_rows" not in clip,
                "undeclared lag omissions")
        return range(start, end + 1)
    require(clip["skip_lag_frames"] is True, "invalid skip_lag_frames")
    skipped, kept = clip["skipped_lag_rows"], clip["frame_rows"]
    for rows in (skipped, kept):
        require(isinstance(rows, list) and all(type(n) is int for n in rows)
                and rows == sorted(set(rows)), "invalid or unordered clip rows")
    require(len(skipped) + len(kept) == end - start + 1
            and all(row == start + i for i, row in enumerate(sorted(skipped + kept))),
            "lag omissions do not partition the clip")
    return kept


def capture_file(root, name, files):
    root = root.resolve()
    path = (root / name).resolve()
    require(path.is_relative_to(root), f"{path}: outside capture directory")
    require(path.is_file(), f"{path}: expected a capture file")
    info = path.stat()
    key = info.st_dev, info.st_ino
    require(key not in files, f"{path}: reused capture file {files.get(key)}")
    files[key] = path
    return path


def picture(root, name, record, files):
    path = capture_file(root, name, files)
    raw = path.read_bytes()
    digest = hashlib.sha256(raw).hexdigest()
    require(digest == record["png_sha256"], f"{path}: stale or substituted PNG")
    with Image.open(io.BytesIO(raw), formats=["PNG"]) as image:
        require(image.n_frames == 1 and raw[24:25] == b"\x08" and image.mode in ("RGB", "RGBA"),
                f"{path}: expected a single 8-bit RGB or RGBA PNG")
        pixels = hashlib.sha256(image.convert("RGBA").tobytes()).hexdigest()
        return {"path": str(path.resolve()), "size": image.size, "png_sha256": digest,
                "rgba_sha256": pixels, "tick": number(record["tick"], "clock tick")}


def engine_frame(root, record, rows, files):
    index = number(record["video_index"], "video index")
    row = number(record["trace_row"], "trace row")
    require(index < len(rows) and rows[index] == row,
            f"video index {index} does not show trace row {row}")
    return {"trace_row": row, "video_index": index,
            **picture(root, Path("frames") / f"{index:05d}.png", record, files)}


def control(left, right):
    left, right = left.resolve(), right.resolve()
    files = {}
    a, b = read(left), read(right)
    ident = identity(a, "control")
    other = identity(b, "diagnostic")
    for key in ident:
        require(ident[key] == other[key], f"control differs at {key}")
    rows = clip_rows(a["clip"])
    require(a["clip"] == b["clip"] and rows == clip_rows(b["clip"]), "different clip")
    for path, data in ((left, a), (right, b)):
        count = len(data["frames"])
        require(count == len(rows), f"{path}: {count} frames, expected {len(rows)}")
        names = {p.name for p in (path.parent / "frames").glob("*.png")}
        require(names == {f"{i:05d}.png" for i in range(count)}, f"{path}: PNG inventory differs")
    previous = -1
    for i, (first, second) in enumerate(zip(a["frames"], b["frames"])):
        require(first["video_index"] == second["video_index"] == i, f"frame {i}: order differs")
        original = engine_frame(left.parent, first, rows, files)
        observed = engine_frame(right.parent, second, rows, files)
        for key in ("tick", "size", "rgba_sha256"):
            require(original[key] == observed[key], f"frame {i} row {rows[i]}: {key} differs")
        require(original["tick"] >= previous, f"frame {i} row {rows[i]}: clock went backwards")
        previous = original["tick"]
    outputs = {}
    require(isinstance(a["outputs"], dict) and isinstance(b["outputs"], dict)
            and a["outputs"].keys() == b["outputs"].keys(), "declared outputs differ")
    for name in a["outputs"]:
        label(name, "output name")
        paths = [capture_file(sidecar.parent, label(data["outputs"][name], "output path"), files)
                 for sidecar, data in ((left, a), (right, b))]
        with paths[0].open("rb") as first, paths[1].open("rb") as second:
            outputs[name] = hashlib.file_digest(first, "sha256").hexdigest()
            require(outputs[name] == hashlib.file_digest(second, "sha256").hexdigest(),
                    f"output {name!r} differs")
    return {"status": "declared_outputs_match", "identity": ident, "clip": a["clip"],
            "frames": len(rows), "checked": ["order", "trace_row", "tick", "size", "rgba_sha256"],
            "outputs_sha256": outputs}


def pair(native, engine, source, build, native_source, native_build, movie, review):
    native, engine = native.resolve(), engine.resolve()
    files = {}
    a, b = read(native), read(engine)
    original, candidate = identity(a, "native"), identity(b, "engine")
    require(candidate["source"] == source, "stale engine source")
    require(candidate["build_sha256"] == build, "stale engine build")
    for key in ("movie_sha256", "clock", "boundary", "event", "subject"):
        require(label(a[key], key) == b[key], f"different {key}")
    require(original["source"] == native_source, "stale native source")
    require(original["build_sha256"] == native_build, "stale native build")
    require(original["movie_sha256"] == movie, "stale movie")
    rows = clip_rows(b["clip"])
    selected = {}
    previous = -1
    last_tick = -1
    for record in b["frames"]:
        frame = engine_frame(engine.parent, record, rows, files)
        require(frame["video_index"] > previous, "unordered engine selection")
        previous = frame["video_index"]
        require(frame["tick"] not in selected, f"ambiguous engine tick {frame['tick']}")
        require(frame["tick"] > last_tick, "engine clock went backwards")
        last_tick = frame["tick"]
        selected[last_tick] = frame

    # Native checkpoints and engine video have independent frame counters.
    # Never shift a pre-step sample or search for a visually plausible picture.
    counter = "completed_frame" if a["boundary"] == "completed" else "input_ordinal"
    pairs = []
    previous = -1
    for record in a["frames"]:
        ordinal = number(record[counter], counter)
        require(ordinal > previous, "unordered native selection")
        previous = ordinal
        item = picture(native.parent, f"f{ordinal}.png", record, files)
        match = selected.pop(item["tick"], None)
        require(match, f"missing or ambiguous {a['clock']} tick {item['tick']}")
        require(not pairs or match["video_index"] > pairs[-1]["engine"]["video_index"],
                "clock matches reverse the event order")
        pairs.append({"native": {counter: ordinal, **item}, "engine": match})
    require(not selected, "unpaired engine images")
    table = {"event": a["event"], "subject": a["subject"], "native": original,
             "engine": candidate, "clip": b["clip"], "pairs": pairs}
    digest = hashlib.sha256(json.dumps(table, sort_keys=True).encode()).hexdigest()
    result = {**table, "table_sha256": digest, "status": "human_review_required"}
    if review:
        receipt = read(review)
        require(receipt["table_sha256"] == digest, "review covers a different table")
        require(receipt["all_native_visible"] is True and receipt["all_engine_visible"] is True,
                "inspect the named subject in both originals of every pair")
        result.update(status="human_attestation_supplied", reviewer=label(receipt["reviewer"], "reviewer"))
    return result


def main(argv=None):
    parser = argparse.ArgumentParser(description=__doc__)
    modes = parser.add_subparsers(dest="mode", required=True)
    check = modes.add_parser("control", help="compare a diagnostic with uninstrumented output")
    check.add_argument("control", type=Path)
    check.add_argument("diagnostic", type=Path)
    inspect = modes.add_parser("pair", help="join selected images by actual clock for human review")
    inspect.add_argument("native", type=Path)
    inspect.add_argument("engine", type=Path)
    inspect.add_argument("--source", required=True, help="independently expected engine source hash")
    inspect.add_argument("--build", required=True, help="independently expected engine build SHA-256")
    inspect.add_argument("--native-source", required=True, help="independent reference ROM hash")
    inspect.add_argument("--native-build", required=True, help="expected emulator build SHA-256")
    inspect.add_argument("--movie", required=True, help="independently expected input movie SHA-256")
    inspect.add_argument("--review", type=Path, help="human inspection receipt for this exact table")
    args = parser.parse_args(argv)
    try:
        if args.mode == "control":
            result = control(args.control, args.diagnostic)
        else:
            result = pair(args.native, args.engine, args.source, args.build,
                          args.native_source, args.native_build, args.movie, args.review)
    except (ValueError, KeyError, OSError, TypeError, OverflowError, Image.DecompressionBombError) as error:
        print(f"capture rejected: {error}", file=sys.stderr)
        return 1
    print(json.dumps(result, indent=2))
    return 3 if result["status"] == "human_review_required" else 0


if __name__ == "__main__":
    raise SystemExit(main())
