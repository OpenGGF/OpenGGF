#!/usr/bin/env python3
"""Compare isolated Android engine work on one explicit device, without game data.

Inputs are localRelease APKs and their engine class path. Only the release DEX
and a synthetic workload go into each temporary, self-targeted instrumentation.
Origin: Android 10 and entry-level hardware investigation, January 2027.
"""

import argparse
from collections import defaultdict
from dataclasses import dataclass
from hashlib import sha256
import os
from pathlib import Path
import re
import secrets
from statistics import median
import subprocess
import tempfile
import time
from zipfile import ZipFile

from common import HERE, app_min_sdk, jdk, tool
from device import Device

PREFIX = "com.openggf.android.costprobe."
PROBES = HERE / "probes"
CASES = {
    "atlas": ("com.openggf.graphics.AtlasProbe",) * 2,
    "layout": ("com.openggf.android.LayoutProbe", "com.openggf.android.ReusedLayoutProbe"),
    "collision": ("com.openggf.level.objects.CollisionProjectionProbe",) * 2,
}


@dataclass(frozen=True)
class Build:
    package: str
    entry: str
    path: Path


def run(*args):
    subprocess.run(list(map(str, args)), check=True)


def add_dex(base, release, driver):
    with ZipFile(base, "a") as target, ZipFile(release) as app, ZipFile(driver) as probe:
        names = [n for n in app.namelist() if re.fullmatch(r"classes[0-9]*\.dex", n)]
        if not names or [n for n in probe.namelist() if n.endswith(".dex")] != ["classes.dex"]:
            raise ValueError("Expected a multidex-capable engine and one probe DEX")
        for i in range(1, len(names) + 1):
            name = "classes" + (str(i) if i > 1 else "") + ".dex"
            target.writestr(name, app.read(name))
        target.writestr(f"classes{len(names) + 1}.dex", probe.read("classes.dex"))


def compile_platform(sdk):
    # SDK Manager installations use both android-37 and android-37.0.
    for version in ("37", "37.0"):
        jar = sdk / "platforms" / f"android-{version}" / "android.jar"
        if jar.is_file():
            return jar
    raise FileNotFoundError(f"Install Android SDK platform 37 under {sdk}")


def assemble(folder, key, case, index, release, engine):
    sdk = Path(os.environ.get("ANDROID_HOME") or Path.home() / "Android/Sdk")
    build = sdk / "build-tools/37.0.0"
    platform = compile_platform(sdk)
    minimum = str(app_min_sdk())
    entry = CASES[case][index]
    package = f"{PREFIX}{case}{index}p{secrets.token_hex(4)}"
    work = folder / package
    work.mkdir()
    manifest = work / "AndroidManifest.xml"
    manifest.write_text(f"""<manifest xmlns:android="http://schemas.android.com/apk/res/android" package="{package}">
    <uses-sdk android:minSdkVersion="{minimum}" android:targetSdkVersion="37"/>
    <application android:allowBackup="false" android:label="OpenGGF cost probe"/>
    <instrumentation android:name="{entry}" android:targetPackage="{package}"/>
</manifest>
""")
    names = dict.fromkeys(("CostProbe", CASES[case][0].split(".")[-1], entry.split(".")[-1]))
    classes, jar, dex = work / "classes", work / "probe.jar", work / "probe.zip"
    run(jdk("javac"), "-proc:none", "--release", "17", "-cp", os.pathsep.join(map(str, (platform, engine))),
        "-d", classes, *(PROBES / (name + ".java") for name in names))
    run(jdk("jar"), "cf", jar, "-C", classes, ".")
    run(jdk("java"), "-Xmx1g", "-cp", tool("r8.jar"), "com.android.tools.r8.D8", "--release",
        "--min-api", minimum, "--lib", platform, "--classpath", engine, "--output", dex, jar)
    base, aligned, apk = work / "base.apk", work / "aligned.apk", work / "cost.apk"
    run(build / "aapt2", "link", "--manifest", manifest, "-I", platform, "-o", base)
    add_dex(base, release, dex)
    run(build / "zipalign", "4", base, aligned)
    run(build / "apksigner", "sign", "--ks", key, "--ks-pass", "pass:android", "--out", apk, aligned)
    run(build / "apksigner", "verify", apk)
    base.unlink()
    aligned.unlink()
    print(case, "AB"[index], "release SHA-256", sha256(release.read_bytes()).hexdigest(), flush=True)
    return Build(package, entry, apk)


def prepare(folder, baseline, comparisons):
    key = folder / "local.jks"
    run(jdk("keytool"), "-genkeypair", "-noprompt", "-keystore", key, "-storepass", "android",
        "-keypass", "android", "-alias", "probe", "-dname", "CN=OpenGGF test", "-keyalg", "RSA", "-validity", "1")
    for case, candidate, engine in comparisons:
        yield [assemble(folder, key, case, i, apk, Path(engine))
               for i, apk in enumerate((baseline, Path(candidate)))]


def samples(log):
    lines = log.splitlines()
    if "PROBE_OK" not in lines or "INSTRUMENTATION_CODE: -1" not in lines:
        raise ValueError(f"Instrumentation failed\n{log[-2400:]}")
    result = defaultdict(list)
    for line in lines:
        if line.startswith("SAMPLE "):
            _, name, count, i, cpu, wall, allocated, gc, digest = line.split()
            if int(i) != len(result[name]) or int(count) <= 0:
                raise ValueError(f"Invalid sample sequence for {name}")
            result[name].append((int(count), digest, int(cpu), int(wall), int(allocated), int(gc)))
    if not result or set(result) == {"empty"}:
        raise ValueError("No workload samples")
    return dict(result)


def compare(runs):
    """Require matching work and output across all four processes before reporting a gain."""
    if len(runs) != 4 or any(run.keys() != runs[0].keys() for run in runs):
        raise ValueError("Incomplete A/B/B/A run")
    for name in runs[0]:
        groups = [run[name] for run in runs]
        if any(len(group) != (3 if name == "empty" else 7) for group in groups):
            raise ValueError(f"Incomplete samples for {name}")
        if len({row[:2] for group in groups for row in group}) != 1:
            raise ValueError(f"Work count or output changed for {name}")
    for name in runs[0]:
        for index, run in enumerate(runs):
            rows = run[name]
            units = rows[0][0]
            cpu = median(row[2] for row in rows) / units
            wall = median(row[3] for row in rows) / units
            allocation = [row[4] for row in rows]
            size = "n/a" if min(allocation) < 0 else f"{median(allocation) / units:.1f}"
            print(name, "ABBA"[index], f"cpu_ns={cpu:.1f} wall_ns={wall:.1f} process_B={size}",
                  "digest=" + rows[0][1])


def temperatures(device):
    match = re.search(r"temperature: (\d+)", device.shell("dumpsys battery"))
    status = device.shell("dumpsys thermalservice | grep 'Thermal Status:' || true")
    print("battery_C", int(match[1]) / 10 if match else "n/a", status.strip(), flush=True)


def valid_uploads(lines):
    expected = ("atlas-previous", "atlas-current")
    return len(lines) == len(expected) and all(
        re.fullmatch(rf"UPLOAD {name} frames=64 calls=\d+ bytes=\d+", line)
        for name, line in zip(expected, lines))


def batch(device, pairs, out):
    device.require_unlocked()
    planned = [build.package for pair in pairs for build in pair]
    if len(set(planned)) != len(planned) or any(not name.startswith(PREFIX) for name in planned):
        raise ValueError("Only distinct temporary packages are allowed")
    before = set(device.shell("pm list packages -u " + PREFIX).splitlines())
    if any("package:" + name in before for name in planned):
        raise RuntimeError("A probe is already installed. Nothing was replaced.")
    owned = []
    temperatures(device)
    start = time.monotonic()

    def remaining():
        seconds = 150 - (time.monotonic() - start)
        if seconds <= 0:
            raise RuntimeError("Device batch exceeded its time budget")
        return seconds

    try:
        for group, pair in enumerate(pairs):
            for build in pair:
                # -R rejects an existing package even if it appeared after the check.
                result = subprocess.run(device.command + ["install", "--no-incremental", "-R", str(build.path)],
                                        capture_output=True, timeout=min(90, remaining()), text=True)
                if result.returncode or "Success" not in result.stdout.splitlines():
                    raise RuntimeError(result.stdout + result.stderr)
                owned.append(build.package)
            rows, devices, uploads = [], set(), {}
            for i, index in enumerate((0, 1, 1, 0)):
                build = pair[index]
                log = device.shell(f"am instrument -w -r {build.package}/{build.entry}", timeout=min(60, remaining()))
                (out / f"{group}-{i}-{'AB'[index]}.log").write_text(log)
                rows.append(samples(log))
                lines = log.splitlines()
                info = next((s for s in lines if s.startswith("DEVICE ")), "")
                renderer = next((s for s in lines if s.startswith("GLES ")), "")
                devices.add((info, renderer))
                if not info or len(devices) != 1:
                    raise ValueError("Device, ABI, heap limit or renderer changed during comparison")
                traffic = [s for s in lines if s.startswith("UPLOAD ")]
                if build.entry == CASES["atlas"][0]:
                    if not renderer or not valid_uploads(traffic) or uploads.setdefault(index, traffic) != traffic:
                        raise ValueError("Missing or inconsistent upload counts within a build")
                for line in (info, renderer, *traffic):
                    if line:
                        print(group, i, line, flush=True)
            compare(rows)
        temperatures(device)
    finally:
        for name in owned:
            try:
                subprocess.run(device.command + ["uninstall", name], timeout=45, check=True)
            except (subprocess.SubprocessError, OSError) as error:
                print(f"Check cleanup of {name}: {error}")
        after = set(device.shell("pm list packages -u " + PREFIX).splitlines())
        # A timed out install can still complete. Never remove an unconfirmed package.
        left = [name for name in planned if "package:" + name in after]
        if left:
            raise RuntimeError(f"Temporary packages still present: {left}")
    print("Device seconds", round(time.monotonic() - start, 1))


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--baseline", type=Path, required=True, help="Control localRelease APK")
    parser.add_argument("--compare", action="append", nargs=3, metavar=("CASE", "APK", "ENGINE_JAR"),
                        required=True, help="Once per workload. Choices are " + ", ".join(CASES))
    parser.add_argument("--out", required=True, type=Path, help="New directory for per-process logs")
    target = parser.add_mutually_exclusive_group(required=True)
    target.add_argument("--serial", help="One unlocked, explicitly selected test device")
    target.add_argument("--build-only", action="store_true", help="Check driver builds without device access")
    args = parser.parse_args()
    names = [case for case, _, _ in args.compare]
    if set(names) - CASES.keys() or len(set(names)) != len(names):
        parser.error("Select each supported workload at most once")
    args.out.mkdir(parents=True, exist_ok=False)
    with tempfile.TemporaryDirectory(dir=args.out) as scratch:
        pairs = list(prepare(Path(scratch), args.baseline, args.compare))
        if not args.build_only:
            batch(Device(args.serial), pairs, args.out)


if __name__ == "__main__":
    main()
