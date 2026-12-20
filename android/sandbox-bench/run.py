#!/usr/bin/env python3
"""Run or recheck a matched Android scene sandbox experiment. No third-party packages."""

import argparse
import errno
import hashlib
import json
import math
import os
from pathlib import Path
import statistics
import subprocess

HERE = Path(__file__).resolve().parent
APK = HERE.parents[1] / "target/android/sandbox-bench/sandbox-bench.apk"
PACKAGE = "com.openggf.android.sandboxbench"
MODES = ("LOCAL", "SPLIT", "BATCH", "SESSION")
SCENES = ("HELLO", "FLAPPY", "SKY")


def capture(args):
    sdk = Path(os.getenv("ANDROID_HOME", Path.home() / "Android/Sdk"))
    adb = [sdk / "platform-tools/adb", "-s", args.serial]
    subprocess.run([*adb, "install", "--no-incremental", "-r", APK], check=True)
    if args.compile_speed:
        status = subprocess.check_output([*adb, "shell", "cmd", "package", "compile", "-m", "speed",
                                          "-f", PACKAGE], text=True)
        if "Success" not in status:
            raise RuntimeError(status)
    proc = subprocess.run([*adb, "shell", "am", "instrument", "-w",
                           "-e", "frames", str(args.frames), "-e", "warmup", str(args.warmup),
                           "-e", "rounds", str(args.rounds), "-e", "render", str(args.render).lower(),
                           "-e", "paced", str(args.paced).lower(),
                           PACKAGE + "/com.openggf.android.SandboxBenchmark"],
                          text=True, stdout=subprocess.PIPE, timeout=args.timeout)
    if proc.returncode or "SANDBOX_COMPLETE" not in proc.stdout:
        raise RuntimeError("Instrumentation failed. See adb logcat -s SandboxBench.\n" + proc.stdout[-2600:])
    header, *rows = [json.loads(line[len("SANDBOX "):]) for line in proc.stdout.splitlines()
                     if line.startswith("SANDBOX ")]
    header["apkSha256"] = hashlib.sha256(APK.read_bytes()).hexdigest()
    header["compileSpeed"] = args.compile_speed
    if (header["frames"], header["warmup"], header["rounds"], header["paced"], header["renderer"] != "none") != (
            args.frames, args.warmup, args.rounds, args.paced, args.render):
        raise ValueError("Instrumentation did not honour the requested settings")
    return {"header": header, "trials": rows}


def validate(data):
    header = data["header"]
    frames = header["frames"]
    expected = {(r, s, m) for r in range(header["rounds"]) for s in SCENES for m in MODES}
    if not expected or frames < 1:
        raise ValueError("Empty experiment")
    digests = {}
    for row in data["trials"]:
        key = row["round"], row["scene"], row["mode"]
        if key not in expected:
            raise ValueError(f"Duplicate or unexpected trial {key}")
        expected.remove(key)
        if row["mode"] != "LOCAL":
            if (row["workerUid"] == header["hostUid"] or row["workerPid"] == header["hostPid"]
                    or row["errno"] not in (errno.EPERM, errno.ENOENT, errno.EACCES)
                    or not 0 < row["bytes"] <= frames * 1024 * 1024):
                raise ValueError(f"Isolation or frame handoff failed at {key}")
        if (len(row["prepareNs"]) != frames or len(row["totalNs"]) != frames or row["ops"] < frames
                or any(not 0 < a <= b for a, b in zip(row["prepareNs"], row["totalNs"]))):
            raise ValueError(f"Missing or invalid frame at {key}")
        digest = row["commands"], row["pixels"], row["ops"]
        if digests.setdefault(row["scene"], digest) != digest:
            raise ValueError(f"Output mismatch at {key}, got {digest}, expected {digests[row['scene']]}")
    if expected:
        raise ValueError(f"Missing trials {sorted(expected)}")


def percentile(ordered, percent):
    return ordered[math.ceil(len(ordered) * percent / 100) - 1] / 1e6


def summary(data, metric):
    for scene in SCENES:
        for mode in MODES:
            trials = sorted((r for r in data["trials"] if r["scene"] == scene and r["mode"] == mode),
                            key=lambda r: r["round"])
            times = sorted(t for r in trials for t in r[metric])
            medians = [statistics.median(r[metric]) / 1e6 for r in trials]
            p50, p95, p99 = (percentile(times, p) for p in (50, 95, 99))
            if mode == "LOCAL":
                baseline = p50
                baseline_p99 = p99
                controls = medians
            shifts = [a - b for a, b in zip(medians, controls)]
            yield dict(scene=scene, mode=mode, p50=p50, p95=p95, p99=p99, delta=p50 - baseline,
                       tail_delta=p99 - baseline_p99, worst=times[-1] / 1e6,
                       low=min(shifts), high=max(shifts), over=sum(t * 60 > 1_000_000_000 for t in times),
                       n=len(times), payload=sum(r["bytes"] for r in trials) / len(times))


def resources(data):
    for mode in MODES:
        trials = [row for row in data["trials"] if row["mode"] == mode]
        yield dict(mode=mode,
                   first=statistics.median(r["firstNs"] for r in trials) / 1e6,
                   bind=statistics.median(r.get("bindNs", 0) for r in trials) / 1e6,
                   worker=statistics.median(r.get("workerKiB", 0) for r in trials) / 1024,
                   combined=statistics.median(r["hostKiB"] + r.get("workerKiB", 0) for r in trials) / 1024)


def report(data):
    validate(data)
    print(data["header"])
    for metric in ("prepareNs", "totalNs"):
        if metric == "totalNs" and data["header"]["renderer"] == "none":
            continue
        print(metric, "in ms. Δ compares with the local percentile. Range compares paired round medians.")
        print("Scene   Mode        p50     Δp50     p95     p99     Δp99     max   >16.67ms     Δ range (ms)   B/frame")
        for r in summary(data, metric):
            print(("{scene:7} {mode:7} {p50:7.3f} {delta:+8.3f} {p95:7.3f} {p99:7.3f} {tail_delta:+8.3f} "
                   "{worst:7.3f} {over:5}/{n:<6} {low:+7.3f}..{high:+7.3f} {payload:8.0f}").format(**r))
    print("Medians across all three scenes. First frame includes binding. Memory is PSS.")
    print("Mode     bind ms  first ms  worker MiB  combined MiB")
    for r in resources(data):
        print("{mode:7} {bind:8.1f} {first:9.1f} {worker:11.1f} {combined:13.1f}".format(**r))


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("result", type=Path, help="output JSON, or existing JSON with --read")
    source = parser.add_mutually_exclusive_group(required=True)
    source.add_argument("--read", action="store_true")
    source.add_argument("--serial", help="ADB serial of a dedicated test device")
    parser.add_argument("--frames", type=int, default=600)
    parser.add_argument("--warmup", type=int, default=180)
    parser.add_argument("--rounds", type=int, default=4)
    parser.add_argument("--timeout", type=int, default=1200, help="instrumentation timeout in seconds")
    parser.add_argument("--render", action="store_true", help="also time offscreen GLES through glFinish")
    parser.add_argument("--paced", action="store_true", help="space measured frames at least 1/60 s apart")
    parser.add_argument("--compile-speed", action="store_true", help="ask ART to AOT compile the probe before timing")
    args = parser.parse_args()
    if args.read:
        data = json.loads(args.result.read_text())
    else:
        if args.result.exists():
            parser.error("Choose a new output file")
        data = capture(args)
        with args.result.open("x") as output:
            json.dump(data, output)
    report(data)


if __name__ == "__main__":
    main()
