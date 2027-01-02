#!/usr/bin/env python3
"""Run rendered level benchmarks, check control state and locate frame-level outliers.

Origin: December 2026 Android frame pacing and private ART/iOS opening benchmark.
Inputs: Java 25 classes and classpath, local verified media, stock stage catalogue,
recorded traces and BK2 routes. See docs/guide/contributing/testing.md#reproducing-a-slow-frame for commands.
"""
import argparse
import csv
import hashlib
import json
import math
import os
from pathlib import Path
import re
import subprocess
import sys
import time

import frame_tasks
import level_sweep as sweep

TOOLS = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(TOOLS / "testing"))
import rom_inputs

# The same 14 fields, in ArtFeasibilityProbe's output order. A missing leader
# must not compare equal to one standing at (0, 0).
STATE = "mode zone act level_tick main_x main_y x_speed y_speed ground_speed camera_x camera_y rng rings score".split()
ART_HEADER = "mode,zone,act,clock,x,y,xSpeed,ySpeed,groundSpeed,cameraX,cameraY,rng,rings,score"
MEDIA = {"s1": "sonic1.rom.path", "s2": "sonic2.rom.path", "s3k": "s3k.rom.path", "scd": "soniccd.disc.path"}
STAGES = Path("src/main/resources/soniccd/stage-catalogue.tsv")

# ZoneRegistry gameplay indices. Omit credits, placeholder slots, competition
# and bonus scenes that require a different host. Include the separate boss
# and Hidden Palace entries that do not have a normal second act.
OPENINGS = {
    "s1": "ghz3 mz3 syz3 lz3 slz3 sbz3 fz1",
    "s2": "ehz2 cpz2 arz2 cnz2 htz2 mcz2 ooz2 mtz3 scz1 wfz1 dez1",
    "s3k": "aiz2 hcz2 mgz2 cnz2 fbz2 icz2 lbz2 mhz2 soz2 lrz2 ssz2 dez2 ddz1",
}


def openings(frames):
    def case(game, name, zone, act, main="sonic", extra=()):
        return dict(id=f"{game}-{name}-open", kind="opening", game="s2" if game == "kis2" else game,
                    level=name, zone=zone, act=act, main=main, extra=list(extra), frames=frames)

    for game, groups in OPENINGS.items():
        for zone, group in enumerate(groups.split()):
            for act in range(int(group[-1])):
                name = group[:-1] + str(act + 1)
                extra = []
                if game == "s3k" and name == "aiz1":
                    extra = ["--intros"]
                if game == "s3k" and name == "ddz1":
                    extra = ["--emeralds", "1111111"]
                main = "knuckles" if game == "s3k" and name == "ssz2" else "sonic"
                yield case(game, name, zone, act, main, extra)
                if game == "s2":
                    yield case("kis2", name, zone, act, "knuckles")
    yield case("s3k", "lrz-boss", 22, 0)
    yield case("s3k", "hpz", 22, 1)
    yield case("s3k", "dez-boss", 23, 0)
    # The shared trace reader cannot drive special stages. Exercise live entry
    # instead, without pretending it reproduces the recorded special-stage run.
    for game in ("s1", "s2", "kis2", "s3k", "scd"):
        yield case(game, "special", 0, 0, "knuckles" if game == "kis2" else "sonic",
                   ["--enter", "SPECIAL_STAGE"])
    for bonus in ("GUMBALL", "GLOWING_SPHERE", "SLOT_MACHINE"):
        yield case("s3k", bonus.lower().replace("_", "-"), 0, 0, extra=["--enter", bonus])
    with STAGES.open() as f:
        for row in csv.DictReader((s for s in f if not s.startswith("#")), delimiter="\t"):
            stage = row["stage"]
            yield case("scd", stage.lower(), stage, 0)


def cases(group, pattern, frames, jump=False):
    chosen = []
    if group in ("all", "openings"):
        for case in openings(frames):
            if jump:
                if "--enter" in case["extra"]:
                    continue
                case["extra"].append("--jump")
                case["id"] = case["id"].removesuffix("-open") + "-jump"
            chosen.append(case)
    if group in ("all", "routes"):
        chosen.extend(sweep.matrix())
        for game, names in {
                "s1": ["ghz1_fullrun", "mz1_fullrun"],
                "kis2": ["ehz1"],
                "s3k": ["aiz1_to_hcz_fullrun", "cnz", "mgz", "ssz1_cold_route_native"],
        }.items():
            for name in names:
                suffix = "-reset" if name in ("cnz", "mgz") else ""
                chosen.append(dict(id=f"{game}-{name}{suffix}", kind="trace",
                                   game="s2" if game == "kis2" else game, level=name,
                                   path=str(sweep.TRACES / game / name)))
        chosen.append(dict(id="scd-ppz1-route", kind="route", game="scd", level="R11A", zone="R11A",
                           act=0, main="sonic", sidekick="", extra=[],
                           path="src/test/resources/routes/scd/ppz1-opening.txt"))
    selected = [c for c in chosen if re.search(pattern, c["id"])]
    if not selected or len({c["id"] for c in selected}) != len(selected):
        raise ValueError("select at least one case, with no duplicate identifiers")
    return selected


def selection_digest(selection):
    return hashlib.sha256(json.dumps(selection, sort_keys=True).encode()).hexdigest()


def shard(selection, spec):
    """Keep repeats together and distribute adjacent, often similar, cases."""
    if spec is None:
        return selection, None
    if not re.fullmatch(r"[0-9]+/[0-9]+", spec):
        raise ValueError("expected --shard INDEX/COUNT, for example 1/4")
    index, count = map(int, spec.split("/"))
    if not 1 <= index <= count <= len(selection):
        raise ValueError(f"expected 1 <= index <= count <= {len(selection)} selected cases")
    return selection[index-1::count], dict(index=index, count=count, selection=selection_digest(selection))


def state_bytes(rows):
    """Export state in the format consumed by the JVM/native/ART comparator."""
    return (ART_HEADER + "\n" + "".join(",".join(row[k] for k in STATE) + "\n" for row in rows)).encode()


def state_check(rows, reference):
    if not all(row["has_player"] == "1" for row in rows):
        return "missing player"
    source = reference.decode().splitlines()
    if not source or source[0] != ART_HEADER:
        raise ValueError("expected the 14-field ART benchmark CSV")
    if len(rows) != len(source) - 1:
        return f"length {len(rows)} vs {len(source) - 1}"
    for i, (row, expected) in enumerate(zip(rows, source[1:])):
        values = expected.split(",")
        if len(values) != len(STATE):
            raise ValueError(f"invalid state row {i + 1}")
        mismatch = [k for k, value in zip(STATE, values) if row[k] != value]
        if mismatch:
            return f"frame {i + 1}: {', '.join(mismatch)}"
    return None


def checked_frames(path, count):
    """A successful exit alone does not prove a complete capture."""
    with path.open(newline="") as stream:
        reader = csv.DictReader(stream, strict=True)
        header = reader.fieldnames or []
        index = "measured_frame" if "trace_index" in header else "frame"
        base = sweep.BASE_TRACE if "trace_index" in header else sweep.BASE_ROUTE
        required = sweep.DETAIL_COLUMNS | base
        if not header or header[0] != index or len(set(header)) != len(header) or not required.issubset(header):
            raise ValueError("missing or duplicate frame columns")
        rows = list(reader)
    if count < 1 or len(rows) != count:
        raise ValueError(f"expected {count} frames, read {len(rows)}")
    end = 0
    previous = -1
    timing = sweep.DETAIL_COLUMNS - set(STATE)
    numbers = set(STATE) - {"mode"} | {"gc_count", "gc_ms", "player_x", "player_y"}
    if index == "measured_frame":
        numbers.update({"trace_x", "trace_y"})
    # A trace can consume setup rows before its first rendered gameplay step.
    for i, row in enumerate(rows):
        if None in row or None in row.values() or int(row[index]) != i:
            raise ValueError(f"malformed or out-of-order frame {i}")
        start, work = int(row["start_ns"]), int(row["work_ns"])
        for key in numbers:
            int(row[key])
        if (not re.fullmatch("[A-Z][A-Z_0-9]*", row["mode"])
                or not math.isfinite(float(row["alloc_kb"])) or float(row["alloc_kb"]) < 0
                or int(row["gc_count"]) < 0 or int(row["gc_ms"]) < 0
                or start < end or work <= 0
                or any(int(row[k]) < 0 for k in timing)
                or int(row["step_cpu_ns"]) > int(row["thread_ns"])
                or int(row["finish_ns"]) + int(row["upload_ns"]) > work
                or int(row["upload_max_ns"]) > int(row["upload_ns"])
                or int(row["step_ns"]) + int(row["paint_ns"]) > work
                or row["has_player"] not in ("0", "1")):
            raise ValueError(f"inconsistent timing or counters at frame {i}")
        if "trace_index" in row:
            if int(row["trace_index"]) <= previous:
                raise ValueError(f"non-increasing trace row at frame {i}")
            previous = int(row["trace_index"])
        end = start + work
    return rows


def sha256(path):
    with path.open("rb") as stream:
        return hashlib.file_digest(stream, "sha256").hexdigest()


def java_version(text):
    # Launcher notices may contain machine-specific temporary paths or private options.
    return "\n".join(s for s in text.splitlines() if not s.startswith(("Picked up ", "NOTE: Picked up ")))


def write_json(path, value):
    pending = path.with_suffix(".tmp")
    pending.write_text(json.dumps(value, indent=2, allow_nan=False) + "\n")
    pending.replace(path)


def command(case, dest, args, disc):
    jfr = dest.with_suffix(".jfr") if args.jfr else None
    jfc = sweep.ensure_jfc(dest.parent, class_loads=args.class_loads) if jfr else None
    cmd = sweep.java_command(case, dest, jfr, jfc, method_trace=args.method_trace)
    cmd += ["--frame-details"]
    if args.gpu_frame is not None:
        cmd.insert(1, f"-Dopenggf.benchmark.gpuFrame={args.gpu_frame}")
    if not args.rewind:
        cmd.remove("--rewind")
    if not args.audio:
        if case["kind"] == "trace":
            cmd.append("--no-audio")
        else:
            cmd.remove("--audio")
    if args.paced:
        cmd.append("--paced")
    if case["kind"] == "trace":
        # Do not allocate the old 200,000-frame ceiling for every small trace.
        meta = json.loads((Path(case["path"]) / "metadata.json").read_text())
        length = int(meta["trace_frame_count"])
        cmd[cmd.index("--measure-frames") + 1] = str(min(length, args.limit or length))
    elif case["kind"] == "route" and args.limit:
        cmd += ["--frames", str(args.limit)]
    if case["game"] == "scd" and disc:
        cmd.insert(1, disc)
    cmd[1:1] = ["-XX:ActiveProcessorCount=4", "-Xmx2400m", f"-Djava.io.tmpdir={dest.parent.resolve()}"]
    return cmd


def field(log, label):
    match = re.findall(r"^" + re.escape(label) + r": (.+)$", log, re.MULTILINE)
    if len(match) != 1:
        raise ValueError(f"expected one {label} in the probe log")
    return match[0].strip()


GL_COLUMNS = "frame,call,source,bytes,width,height,host_ns,gl_span_ns"


def upload_csv(log, frame, rows):
    """Cross-check the optional GPU recording against the ordinary host counters."""
    lines = [s[10:] for s in log.splitlines() if s.startswith("GL_UPLOAD ")]
    if frame is None:
        if lines:
            raise ValueError("unexpected GL upload diagnostic")
        return None
    if not 0 <= frame < len(rows) or not lines or lines[0] != GL_COLUMNS:
        raise ValueError(f"missing GPU recording for measured frame {frame}")
    expected = rows[frame]
    totals = dict.fromkeys(("texture", "buffer", "unpack"), 0)
    host = []
    for i, line in enumerate(lines[1:]):
        index, call, source, size, w, h, duration, span = line.split(",")
        if (int(index) != frame or int(call) != i or source not in totals
                or min(map(int, (size, w, h, duration, span))) < 0):
            raise ValueError("invalid GL upload record")
        totals[source] += int(size)
        host.append(int(duration))
    if (len(host) != int(expected["upload_calls"]) or sum(host) != int(expected["upload_ns"])
            or max(host, default=0) != int(expected["upload_max_ns"])
            or any(n != int(expected[k + "_bytes"]) for k, n in totals.items())):
        raise ValueError("GL upload diagnostic disagrees with frame totals")
    return "\n".join(lines) + "\n"


def result(case, dest, log, limit=None, gpu_frame=None, sampled=None):
    frames = int(field(log, "Benchmark frames"))
    if case["kind"] == "opening" and frames != case["frames"]:
        raise ValueError("short opening")
    module = field(log, "Game module")
    expected = {"s1": "Sonic1GameModule", "s2": "Sonic2GameModule", "s3k": "Sonic3kGameModule",
                "kis2": "Kis2GameModule", "scd": "SonicCdGameModule"}
    if module != expected[case["id"].split("-", 1)[0]]:
        raise ValueError(f"unexpected game module {module}")
    cartridge = None
    if case["game"] != "scd":
        cartridge = field(log, "Benchmark cartridge")
        if rom_inputs.ROM_PROPERTIES.get(cartridge) != MEDIA[case["game"]]:
            raise ValueError(f"unexpected cartridge identity {cartridge}")
    # Compare the recording Java actually opened, not the first BK2 alongside
    # the trace. A shared movie may live outside the individual fixture.
    movie = None if case["kind"] == "opening" else field(log, "Benchmark recording")
    if movie is not None and not re.fullmatch("[0-9a-f]{64}", movie):
        raise ValueError("invalid movie fingerprint")
    if case["kind"] == "trace":
        consumed, available = (int(v) for v in field(log, "Benchmark trace rows").split("/"))
        if consumed > available or (consumed < available and frames != limit):
            raise ValueError(f"stopped after {consumed}/{available} trace rows")
    rows = checked_frames(dest, frames)
    if ("trace_index" in rows[0]) != (case["kind"] == "trace"):
        raise ValueError("wrong benchmark frame layout")
    if sampled is not None:
        frame, series = sampled
        data = frame_tasks.window(series, rows, frame)
        frame_tasks.summarize(data, rows[frame], frame)
        write_json(dest.with_suffix(".tasks.json"), data)
    uploads = upload_csv(log, gpu_frame, rows)
    if uploads is not None:
        with dest.with_suffix(".uploads.csv").open("x") as out:
            out.write(uploads)
    return dict(frames=frames, renderer=field(log, "OpenGL renderer"), module=module,
                sha256=sha256(dest), state_sha256=hashlib.sha256(state_bytes(rows)).hexdigest(),
                cartridge=cartridge, movie_sha256=movie)


def run(args, selected, part=None):
    tasks = frame_tasks.settings(args, len(selected))
    out = args.out
    # Never treat a stale CSV from another revision or an interrupted process as a pass.
    if not Path("target/classes/com/openggf/tools/BenchmarkFrameDetails.class").is_file() or not Path("target/cp.txt").is_file():
        raise ValueError("compile this worktree and build target/cp.txt first")
    out.mkdir(parents=True, exist_ok=False)
    environment = {k: v for k, v in os.environ.items()
                   if k not in ("DISPLAY", "WAYLAND_DISPLAY", "JDK_JAVA_OPTIONS", "LD_LIBRARY_PATH")}
    media = rom_inputs.rom_args(Path.cwd())
    supplied = rom_inputs.caller_rom_properties([], Path.cwd(), environment)
    disc = next((s for s in rom_inputs.without_caller(media, supplied)
                 if s.startswith("-Dsoniccd.disc.path=")), None)
    manifest = dict(version=1, revision=subprocess.check_output(["git", "rev-parse", "HEAD"], text=True).strip(),
                    dirty=bool(subprocess.check_output(["git", "status", "--porcelain", "--untracked-files=normal"])),
                    repeat=args.repeat, limit=args.limit, rewind=args.rewind, audio=args.audio, paced=args.paced,
                    jfr=args.jfr, method_trace=args.method_trace, class_loads=args.class_loads,
                    gpu_frame=args.gpu_frame, cases=selected, completed=False, runs=[])
    if tasks is not None:
        manifest["tasks"] = tasks
    if part is not None:
        manifest["shard"] = part
    manifest["java"] = java_version(subprocess.check_output([sweep.JAVA, "-version"], env=environment,
                                                            text=True, stderr=subprocess.STDOUT))
    ledger = out / "suite.json"
    write_json(ledger, manifest)
    errors = 0
    for repeat in range(1, args.repeat + 1):
        for case in selected if repeat % 2 else reversed(selected):
            name = f"{case['id']}-r{repeat}"
            row = dict(id=case["id"], repeat=repeat, name=name)
            dest = out / (name + ".csv")
            log = out / (name + ".log")
            start = time.monotonic()
            try:
                cmd = command(case, dest, args, disc)
                sampled = None
                with log.open("x") as output:
                    launch = dict(env=environment, stdout=output, stderr=subprocess.STDOUT, timeout=args.timeout)
                    if tasks is None:
                        code = subprocess.run(cmd, **launch).returncode
                    else:
                        code, sampled = frame_tasks.measure(cmd, tasks, **launch)
                if code:
                    raise ValueError(f"probe exited {code}, see {log.name}")
                row.update(result(case, dest, log.read_text(errors="replace"), args.limit, args.gpu_frame, sampled))
                if tasks is not None:
                    row["tasks_sha256"] = sha256(dest.with_suffix(".tasks.json"))
                if args.gpu_frame is not None:
                    row["uploads_sha256"] = sha256(dest.with_suffix(".uploads.csv"))
                if args.jfr and not dest.with_suffix(".jfr").stat().st_size:
                    raise ValueError("empty flight recording")
                row["status"] = "ok"
                message = f"{row['frames']} frames"
            except (ValueError, TypeError, KeyError, OSError, csv.Error, subprocess.SubprocessError) as exc:
                errors += 1
                message = "timed out" if isinstance(exc, subprocess.TimeoutExpired) else str(exc)
                row.update(status="failed", error=message)
            row["seconds"] = round(time.monotonic() - start, 3)
            manifest["runs"].append(row)
            write_json(ledger, manifest)
            print(f"{len(manifest['runs'])}/{len(selected) * args.repeat} {name} {row['status']}"
                  f" {row['seconds']}s {message}", flush=True)
    manifest["completed"] = True
    write_json(ledger, manifest)
    return int(errors > 0)


def positive(value):
    if int(value) < 1:
        raise argparse.ArgumentTypeError("expected a positive integer")
    return int(value)


def main():
    cli = argparse.ArgumentParser(description=__doc__)
    commands = cli.add_subparsers(dest="action", required=True)
    for name in ("list", "run"):
        cmd = commands.add_parser(name)
        cmd.add_argument("--group", choices=("all", "openings", "routes"), default="all")
        cmd.add_argument("--only", default=".", help="filter case ids with a regular expression")
        cmd.add_argument("--shard", metavar="INDEX/COUNT", help="one-based part of this selection")
        cmd.add_argument("--jump", action="store_true", help="vary held Right with jumps in ordinary openings")
        cmd.add_argument("--frames", type=positive, default=3600, help="updates per opening")
    cmd.add_argument("--out", type=Path, required=True, help="new directory")
    cmd.add_argument("--gpu-frame", type=int, help="record GL timestamps around each upload of one zero-based frame")
    cmd.add_argument("--task-frame", type=int, help="sample Linux thread scheduling and page faults on one frame")
    cmd.add_argument("--task-delay", type=int, help="start the 30 s sampling window this many seconds after launch")
    cmd.add_argument("--task-name", help=f"full Linux thread name regex (default {frame_tasks.DEFAULT_NAMES})")
    cmd.add_argument("--jfr", action="store_true", help="record a separate Flight Recorder profile per run")
    cmd.add_argument("--class-loads", action="store_true", help="include class loading stacks, requires --jfr")
    cmd.add_argument("--method-trace", help="JDK 25 method filters separated by semicolons, requires --jfr")
    cmd.add_argument("--repeat", type=positive, default=2)
    cmd.add_argument("--timeout", type=positive, default=1800, help="seconds per JVM")
    cmd.add_argument("--limit", type=positive, help="optional cap for recorded routes only")
    cmd.add_argument("--audio", action=argparse.BooleanOptionalAction, default=True)
    cmd.add_argument("--rewind", action=argparse.BooleanOptionalAction, default=True)
    cmd.add_argument("--paced", action="store_true")
    check = commands.add_parser("state", help="compare a complete rendered opening with an ART/JVM control")
    check.add_argument("frames", type=Path)
    check.add_argument("reference", type=Path)
    try:
        args = cli.parse_args()
        if args.action == "state":
            reference = args.reference.read_bytes()
            rows = checked_frames(args.frames, len(reference.splitlines()) - 1)
            mismatch = state_check(rows, reference)
            if mismatch:
                raise ValueError(mismatch)
            print(f"{len(rows)} matching frames, 14 fields, SHA-256 {hashlib.sha256(state_bytes(rows)).hexdigest()}")
            return 0
        if args.jump and args.group != "openings":
            raise ValueError("use --group openings with --jump")
        selected = cases(args.group, args.only, args.frames, args.jump)
        selected, part = shard(selected, args.shard)
        if args.action == "list":
            for case in selected:
                print(f"{case['id']:<30} {case['kind']:<8} {case.get('path') or case['main']}")
            return 0
        if args.gpu_frame is not None and (args.gpu_frame < 0 or len(selected) != 1):
            raise ValueError("use --gpu-frame with a nonnegative frame and exactly one case")
        if args.class_loads and not args.jfr:
            raise ValueError("use --class-loads with --jfr")
        if args.method_trace and not args.jfr:
            raise ValueError("use --method-trace with --jfr")
        return run(args, selected, part)
    except (ValueError, re.error, OSError, csv.Error, subprocess.SubprocessError) as error:
        cli.error(str(error))


if __name__ == "__main__":
    sys.exit(main())
