#!/usr/bin/env python3
"""OpenGGF #1333. Compare one private Emerald Hill opening on the JVM and the app.

probe.py supplies one compiler directory and an explicit, local REV01 path.
check-apple.sh owns the Simulator and its lifetime. With no cartridge, only
exercise the cross-process read and rejection of a synthetic file.
"""
import argparse
import hashlib
import os
from pathlib import Path
import subprocess
import tempfile
import time

import benchmark
from rom_inputs import ROM_PROPERTIES

FRAMES = 3600
HEAP_MIB = 192


def private_image(path):
    if os.environ.get("CI") or os.environ.get("GITHUB_ACTIONS"):
        raise ValueError("Run private benchmarks locally, outside CI")
    image = Path(path).resolve(strict=True)
    if image.is_file() and image.stat().st_size == 0x100000:
        with image.open("rb") as stream:
            digest = hashlib.file_digest(stream, "sha1").hexdigest()
        if ROM_PROPERTIES.get(digest) == benchmark.GAMES["s2"]:
            return image
    raise ValueError("Expected a verified Sonic 2 World REV01 cartridge")


def compare_opening(home, prepared, image, runtime, launch):
    """One fresh JVM and one fresh native process for each rewind setting."""
    baseline = None
    for rewind in (False, True):
        label = "rewind" if rewind else "plain"
        expected, control = benchmark.measure(
            home, prepared / label / "jvm", "jvm", "s2", image, rewind, FRAMES, HEAP_MIB,
            prepared=prepared)
        benchmark.check_rewind(control, "JVM " + label)
        if baseline is None:
            baseline = expected
        else:
            benchmark.compare(baseline, expected, "JVM rewind")
        folder, code = launch(image, rewind)
        if code != 0:
            raise RuntimeError(f"{runtime} {label} exited with status {code}")
        report, = (folder / "headless.txt").read_text().splitlines()
        actual, sample = benchmark.read_result(folder, runtime, "s2", rewind, FRAMES,
                                               HEAP_MIB, report.split())
        benchmark.compare(expected, actual, runtime + " " + label)
        benchmark.check_rewind(sample, runtime + " " + label)
        if any(sample[k] != control[k] for k in ("restore", "history")):
            raise ValueError(f"{runtime} {label} rewind outcomes differ from JVM")
        print(f"PASS {runtime} {label}: {FRAMES} paired rows, {sample['restore']}, "
              f"SHA-256 {sample['sha256']}", flush=True)
        for row in (control, sample):
            print(f"  {row['runtime']} boot {row['bootMs']:.2f} ms, "
                  f"step median {row['medianMs']:.3f} ms, p99 {row['p99Ms']:.3f} ms, "
                  f"sampled heap {row['heapMiB']:.1f} MiB", flush=True)


def reject_synthetic(launch):
    # Match the size so Native Image has to read and identify the entire file.
    # An inaccessible Mac path or a broken launch must fail this control.
    with tempfile.TemporaryDirectory(prefix="openggf-input-") as scratch:
        path = Path(scratch) / "invalid image.bin"
        with path.open("wb") as stream:
            stream.truncate(0x100000)
        _, code = launch(path, False)
        if code != 5:
            raise RuntimeError(f"Expected wrong-revision status 5, got {code}")
    print("PASS benchmark read and rejected synthetic input", flush=True)


def host(work, home, image):
    def launch(path, rewind):
        output = work / "result" / ("rewind" if rewind else "plain")
        result = subprocess.run([work / "probe", output, path, str(int(rewind))], cwd=work)
        return output, result.returncode

    reject_synthetic(launch)
    if image is not None:
        compare_opening(home, work, image, "host", launch)


def simulator(device, bundle, directory, image, prepared):
    def launch(path, rewind):
        mode = "rewind" if rewind else "plain"
        output = directory / mode
        marker = directory / (mode + "-result")
        if output.exists() or marker.exists():
            raise ValueError(f"Stale {mode} output in Simulator")
        # The previous SwiftUI app stays open after the marker. Each case needs a new isolate.
        subprocess.run(["xcrun", "simctl", "terminate", device, bundle], check=True)
        log = directory / (mode + ".log")
        env = dict(os.environ, SIMCTL_CHILD_OPENGGF_EHZ_IMAGE=str(path),
                   SIMCTL_CHILD_OPENGGF_EHZ_REWIND=str(int(rewind)))
        subprocess.run(["xcrun", "simctl", "launch", f"--stderr={log}", device, bundle],
                       check=True, env=env)
        deadline = time.monotonic() + 120
        while not marker.exists():
            if time.monotonic() >= deadline:
                raise TimeoutError(f"No {mode} result after 120 seconds")
            time.sleep(0.2)
        actual, code = marker.read_text().split()
        if actual != mode:
            raise ValueError(f"Expected {mode}, got {actual}")
        if int(code) not in (0, 5) and log.exists():
            print(log.read_text(errors="replace")[-4000:])
        return output, int(code)

    if image is None:
        reject_synthetic(launch)
    else:
        home = Path(os.environ["JAVA_HOME"]).resolve()
        benchmark.check_toolchain(home)
        compare_opening(home, prepared, private_image(image), "simulator", launch)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("device")
    parser.add_argument("bundle")
    parser.add_argument("directory", type=Path)
    parser.add_argument("--benchmark", nargs=2, type=Path, metavar=("IMAGE", "PREPARED"))
    args = parser.parse_args()
    simulator(args.device, args.bundle, args.directory, *(args.benchmark or (None, None)))
