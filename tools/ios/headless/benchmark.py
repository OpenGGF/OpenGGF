#!/usr/bin/env python3
"""Compare OpenGGF's Android headless workload on the JVM and in a native isolate.

Origin: iOS feasibility #1333. Inputs are the local prepared benchmark and the
verified S1/S2/S3K images. Each process has its own working directory and log.
"""
import argparse
import csv
import hashlib
import json
import os
from pathlib import Path
import shutil
import statistics
import subprocess
import sys
import tempfile
import time

from build_probe import OUT, ROOT, check_toolchain

sys.path.insert(0, str(ROOT / "tools/testing"))
from rom_inputs import rom_args

GAMES = {"s1": "sonic1.rom.path", "s2": "sonic2.rom.path", "s3k": "s3k.rom.path"}
FIELDS = "mode zone act clock x y xSpeed ySpeed groundSpeed cameraX cameraY rng rings score".split()


def read_rows(path, frames):
    with path.open(newline="") as f:
        reader = csv.reader(f)
        if next(reader, []) != FIELDS:
            raise ValueError(f"Bad state header in {path}")
        rows = list(reader)
    if len(rows) != frames or any(len(row) != len(FIELDS) or not all(row) for row in rows):
        raise ValueError(f"Expected {frames} complete rows in {path}, got {len(rows)}")
    return rows


def compare(expected, actual, label):
    for frame, (left, right) in enumerate(zip(expected, actual, strict=True), 1):
        if left != right:
            diff = ", ".join(f"{field} {x} -> {y}" for field, x, y in zip(FIELDS, left, right)
                             if x != y)
            raise ValueError(f"{label} diverged at frame {frame}: {diff}")


def check_rewind(sample, label):
    result, frames = sample["restore"], sample["frames"]
    if not sample["rewind"]:
        if result != "off" or sample["history"]:
            raise ValueError(f"{label} unexpectedly captured rewind")
        return
    if sample["history"] < 4:
        raise ValueError(f"{label} captured no usable rewind history")
    if sample["game"] == "s1" and frames == 3600 and result == "no-controller":
        return  # The short opening checks the actual restore before the title transition.
    prefix = f"restored-row-{frames - 4}-retained-"
    if not result.startswith(prefix) or not 4 <= int(result[len(prefix):]) <= sample["history"]:
        raise ValueError(f"{label} failed to restore: {result}")


def measure(home, folder, kind, game, rom, rewind, frames, heap_mib, *, prepared=OUT):
    folder.mkdir(parents=True)
    env = dict(os.environ, HOME=str(folder), OPENGGF_DISCORD_PRESENCE="off")
    for key in ("DISPLAY", "WAYLAND_DISPLAY", "JDK_JAVA_OPTIONS", "_JAVA_OPTIONS", "JAVA_TOOL_OPTIONS"):
        env.pop(key, None)
    switch = str(rewind).lower()
    args = [rom, folder, game, switch, str(frames)]
    heap = f"-Xmx{heap_mib}m"
    if kind == "native":
        # Native config.yaml lives beside the executable. Only copy the small C launcher.
        command = [shutil.copy2(prepared / "host", folder / "host")]
        if heap_mib != 512:  # Leave the default isolate's compiled setting intact.
            args.append(heap)
    else:
        command = [home / "bin/java", heap, "-XX:+UseSerialGC", "-XX:ActiveProcessorCount=3",
                   f"-Duser.home={folder}", f"-Djava.io.tmpdir={env.get('TMPDIR', folder)}",
                   "--enable-native-access=ALL-UNNAMED",
                   "--add-modules", "org.graalvm.nativeimage", "-cp", (prepared / "classpath.txt").read_text(),
                   "com.openggf.tools.HeadlessBenchmark"]
    name = f"{game}-off-{switch}"
    log = folder / "process.log"
    reports = []
    ready = None
    with log.open("w") as output:
        start = time.monotonic_ns()
        with subprocess.Popen([*command, *args], cwd=folder, env=env,
                              stdout=subprocess.PIPE, stderr=subprocess.STDOUT, text=True) as proc:
            for line in proc.stdout:
                if line.strip() == f"ARTPROBE frames-begin {name}":
                    ready = (time.monotonic_ns() - start) / 1e6
                if line.startswith("HEADLESS "):
                    reports.append(line.split())
                output.write(line)
            # Reap this process separately. RUSAGE_CHILDREN would keep the peak of earlier trials.
            _, status, usage = os.wait4(proc.pid, 0)
            proc.returncode = os.waitstatus_to_exitcode(status)
    if proc.returncode or not ready or len(reports) != 1:
        raise RuntimeError(f"{kind} {name} failed (exit {proc.returncode}), see {log}")
    rows, stats = read_result(folder, kind, game, rewind, frames, heap_mib, reports[0])
    stats.update(readyMs=ready, rssMiB=usage.ru_maxrss / (2**20 if sys.platform == "darwin" else 1024))
    return rows, stats


def read_result(folder, kind, game, rewind, frames, heap_mib, report):
    """Check the same completion record for subprocess stdout and app-container results."""
    name = f"{game}-off-{str(rewind).lower()}"
    if report[:1] != ["HEADLESS"] or report[2:3] != [name]:
        raise ValueError(f"Expected a HEADLESS result for {name}")
    values = dict(item.split("=", 1) for item in report[1:] if "=" in item)
    if (int(values["frames"]) != frames or values["persistence"] != "pass"
            or int(values["pcmPackets"]) or int(values["nonzeroSamples"])):
        raise RuntimeError(f"{kind} {name} failed the completion or persistence checks in {folder}")
    limit = int(values["limitBytes"]) / 2**20
    # Serial HotSpot excludes its spare survivor space from Runtime.maxMemory().
    if limit > heap_mib or (kind != "jvm" and limit != heap_mib):
        raise RuntimeError(f"{kind} {name} reported a {limit} MiB limit, requested {heap_mib} MiB")
    csv_path = folder / f"{name}.csv"
    state = read_rows(csv_path, frames)
    stats = dict(runtime=kind, game=game, frames=frames, rewind=rewind,
                 bootMs=int(values["bootNs"]) / 1e6, medianMs=float(values["medianMs"]),
                 p99Ms=float(values["p99Ms"]),
                 limitMiB=limit, heapMiB=int(values["peakBytes"]) / 2**20,
                 restore=values["rewind"], history=int(values["mostHistory"]),
                 sha256=hashlib.sha256(csv_path.read_bytes()).hexdigest())
    return state, stats


def run(home, roms, rounds, destination, heap_mib):
    samples = []
    baseline = {}
    # The long run crosses the title screen. Exercise GHZ1 rewind before that transition.
    cases = [(game, 3600, rewind) for game in roms for rewind in (False, True)]
    if "s1" in roms:
        cases.append(("s1", 120, True))
    for round_id in range(1, rounds + 1):
        for game, frames, rewind in cases:
            label = f"{game}-{frames}-{'rewind' if rewind else 'plain'}"
            order = ["jvm", "native"] if round_id % 2 else ["native", "jvm"]
            for kind in order:
                folder = destination / str(round_id) / label / kind
                rows, sample = measure(home, folder, kind, game, roms[game], rewind, frames, heap_mib)
                reference = baseline.setdefault(game, rows)
                trial = f"round {round_id} {label} {kind}"
                compare(reference[:frames], rows, trial)
                check_rewind(sample, trial)
                if kind == order[-1] and any(sample[k] != samples[-1][k] for k in ("restore", "history")):
                    raise ValueError(f"{label} rewind outcomes differ")
                samples.append(dict(round=round_id, **sample))
                print(f"round {round_id} {label} {kind} {sample['restore']} {sample['sha256'][:12]}", flush=True)
    (destination / "samples.json").write_text(json.dumps(samples, indent=2) + "\n")
    print("case runtime launch-to-ready / engine boot / frame median / frame p99 (ms) / "
          "sampled heap / peak RSS (MiB), medians across runs")
    for game, frames, rewind in cases:
        for kind in ("jvm", "native"):
            group = [s for s in samples if (s["game"], s["frames"], s["rewind"], s["runtime"])
                     == (game, frames, rewind, kind)]
            metrics = ("readyMs", "bootMs", "medianMs", "p99Ms", "heapMiB", "rssMiB")
            print(game, frames, rewind, kind, *(f"{statistics.median(s[k] for s in group):.3f}" for k in metrics))
    total = sum(frames for _, frames, _ in cases) * rounds
    print(f"PASS {total} paired rows. Results in {destination}")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--rounds", type=int, default=4)
    parser.add_argument("--rom-dir", type=Path)
    parser.add_argument("--game", choices=GAMES)
    parser.add_argument("--heap-mib", type=int, default=512, help="heap cap for both runtimes (default 512)")
    args = parser.parse_args()
    if args.rounds < 1 or args.heap_mib < 1:
        parser.error("Rounds and heap size must be positive")
    if not os.environ.get("JAVA_HOME"):
        parser.error("Set JAVA_HOME to the pinned GraalVM Community JDK")
    if not (OUT / "host").is_file() or not (OUT / "classpath.txt").is_file():
        parser.error("Run tools/ios/headless/build_probe.py compile first")
    home = Path(os.environ["JAVA_HOME"]).resolve()
    check_toolchain(home)
    media = dict(arg[2:].split("=", 1) for arg in rom_args(ROOT, args.rom_dir))
    games = [args.game] if args.game else GAMES
    missing = [game for game in games if GAMES[game] not in media]
    if missing:
        parser.error("Missing verified ROMs: " + ", ".join(missing))
    folder = Path(tempfile.mkdtemp(prefix="runs-", dir=OUT))
    print(f"Running in {folder}", flush=True)
    run(home, {game: media[GAMES[game]] for game in games}, args.rounds, folder, args.heap_mib)
