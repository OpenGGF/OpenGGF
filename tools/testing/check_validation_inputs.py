#!/usr/bin/env python3
"""Check whether a completed Maven run applies to an exact integration candidate.

Inputs: pinned PR commits, a frozen checkout, a candidate and the declarations
in tools/testing/README.md. Origin: OpenGGF #235, merge-only test and stale
incremental compilation. Read-only. No command in the evidence is executed.
"""
import argparse
import hashlib
import json
import os
from pathlib import Path
import re
import subprocess
import sys
import time
import xml.etree.ElementTree as ET

import rom_inputs
from compare_release_traces import EvidenceError, completed_summary, fresh, git, read_json, require


def digest(value):
    return hashlib.sha256(json.dumps(value, sort_keys=True).encode()).hexdigest()


def files(root):
    require(not root.is_symlink(), f"unsupported symlink: {root}")
    if root.is_dir():
        for entry in sorted(root.iterdir()):
            yield from files(entry)
    else:
        require(root.is_file(), f"missing or nonregular input: {root}")
        yield root


def fingerprint(tree, paths, changes=None, *, completed_by=None):
    def stamp(stat):
        return (stat.st_dev, stat.st_ino, stat.st_ctime_ns, stat.st_mode)

    result = hashlib.sha256()
    for path in paths:
        require(path.is_file() and not path.is_symlink(), f"invalid input: {path}")
        name = path.relative_to(tree) if path.is_relative_to(tree) else path
        result.update(os.fsencode(name) + b"\0")
        with path.open("rb") as stream:
            start = os.fstat(stream.fileno())
            result.update(hashlib.file_digest(stream, "sha256").digest())
        end = path.stat()
        require(stamp(start) == stamp(end), f"input changed while hashing: {name}")
        if completed_by is not None:
            require(max(end.st_mtime_ns, end.st_ctime_ns) <= completed_by,
                    f"compiled output changed after Surefire produced its first report: {name}")
        if changes is not None:
            changes.update(repr(stamp(end)).encode())
    return result.hexdigest()


def revision(tree, args):
    require(Path(git(tree, "rev-parse", "--show-toplevel")) == tree, "expected checkout root")
    for pin in (args.head, args.base, args.commit):
        require(re.fullmatch("[a-f0-9]{40}", pin)
                and git(tree, "rev-parse", "--verify", pin + "^{commit}") == pin,
                "need full local PR head, base and checkout commit IDs")
    commit, tree_id, *parents = git(tree, "show", "-s", "--format=%H %T %P", "HEAD").split()
    require(commit == args.commit, "different checkout commit")
    if commit == args.head:
        require(git(tree, "merge-base", args.head, args.base) == args.base,
                "branch head lacks the declared base")
    else:
        require(parents == [args.base, args.head], "wrong merge parents (expected base, head)")
    require(not git(tree, "status", "--porcelain", "--untracked-files=all",
                    "--ignore-submodules=none"), "dirty checkout")
    return dict(head=args.head, base=args.base, commit=commit, tree=tree_id, parents=parents,
                short=git(tree, "rev-parse", "--short=9", "HEAD"))


def inputs(tree, args):
    state = revision(tree, args)
    # Git's tree includes all committed files and gitlinks. Also hash disk bytes,
    # including ignored fixtures, source files and local Maven configuration.
    changes = hashlib.sha256()
    # The default POM's build-helper test sources and bundled notices live
    # outside src. A clean Git status says nothing about ignored files there.
    for name in ("pom.xml", "src", ".mvn", "racing/time-attack/src", "racing/server/src",
                 "bossrush/boss-rush/src", "LICENSE", "LICENSES", "NOTICE.md", "CREDITS.md"):
        state[name] = fingerprint(tree, files(tree / name), changes)
    processors = tree / "target/compiler-processors"
    if processors.exists() or processors.is_symlink():
        state["processorpath"] = fingerprint(tree, files(processors), changes)
    generated = sorted((tree / "target").glob("generated-*"))
    # Ant rewrites catalogs.list each lifecycle, even with identical contents.
    state["generated"] = fingerprint(tree, (file for root in generated for file in files(root)))
    state["extra"] = fingerprint(tree, (file for name in args.input for file in files(tree / name)), changes)
    require(not rom_inputs.caller_rom_properties(args.command, tree),
            "cannot prove implicit launcher or explicit media overrides")
    if "--no-roms" not in args.command and args.coverage != "guards":
        dirs = [tree / v for k, v in zip(args.command, args.command[1:]) if k == "--rom-dir"]
        require(len(dirs) <= 1, "ambiguous media roots")
        flags = rom_inputs.rom_args(tree, *dirs)
        state["media"] = fingerprint(tree, (Path(f.split("=", 1)[1]) for f in flags), changes)

    env = tree / args.environment
    require(env.is_file() and env.stat().st_size and env.read_bytes().strip(),
            "missing environment selection")
    state["environment"] = fingerprint(tree, [env], changes)
    cp = tree / args.classpath
    dependencies = [Path(p) for p in cp.read_text().strip().split(os.pathsep)]
    require(all(p.is_absolute() and p.suffix == ".jar" for p in dependencies),
            "expected ordered absolute test dependency JARs")
    state["dependencies"] = fingerprint(tree, [cp, *dependencies], changes)
    state["coverage"] = args.coverage
    state["command"] = digest(args.command)
    state["reports"] = args.reports
    state["log"] = digest(str(args.log.resolve()))
    require(revision(tree, args)["commit"] == state["commit"], "checkout changed while hashing")
    return state, changes.hexdigest(), dependencies


def compiled(tree, short, *, completed_by=None):
    classes = tree / "target/classes"
    tests = tree / "target/test-classes"
    build = (classes / "version.properties").read_text().splitlines()
    require(f"app.commit={short}" in build and "app.dirty=false" in build,
            "compiled version.properties does not describe the clean tested commit")
    require(all(any(p.rglob("*.class")) for p in (classes, tests)), "missing compiled classes")
    return fingerprint(tree, (file for root in (classes, tests) for file in files(root)),
                       completed_by=completed_by)


def completed(tree, args, start, dependencies):
    fresh(args.log, start)
    log = args.log.read_text(errors="replace")
    require(log.count("[INFO] BUILD SUCCESS") == 1 and "[INFO] BUILD FAILURE" not in log,
            "need one successful Maven test invocation")
    total, _, _, skips = completed_summary(log, 0)
    expected = os.pathsep.join(map(str, [tree / "target/test-classes", tree / "target/classes", *dependencies]))
    cases = []
    first_report = None
    for path in sorted((tree / args.reports).glob("TEST-*.xml")):
        fresh(path, start)
        written = path.stat().st_mtime_ns
        first_report = written if first_report is None else min(written, first_report)
        suite = ET.parse(path).getroot()
        reported = suite.findall("./testcase")
        counts = {key: suite.get(key) for key in ("tests", "skipped", "failures", "errors")}
        require(suite.tag == "testsuite" and counts == dict(
            tests=str(len(reported)), skipped=str(sum(case.find("skipped") is not None for case in reported)),
            failures="0", errors="0"), f"inconsistent Surefire totals: {path.name}")
        cp = suite.findall("./properties/property[@name='java.class.path']")
        surefire = suite.findall("./properties/property[@name='surefire.test.class.path']")
        require(len(cp) == 1 and len(surefire) <= 1, f"missing or ambiguous Surefire classpath: {path.name}")
        # Surefire 3.2.5 Classpath.writeToSystemProperty terminates every
        # entry, including the last one. Keep any other empty entry visible.
        require(all(p.get("value", "").removesuffix(os.pathsep) == expected for p in cp + surefire),
                f"Surefire classpath differs: {path.name}")
        for case in reported:
            require(case.find("failure") is None and case.find("error") is None,
                    f"failed case: {path.name}")
            cases.append((case.attrib["classname"], case.attrib["name"], case.find("skipped") is not None))
    require(len(cases) == total and sum(row[2] for row in cases) == skips,
            "Surefire inventory differs from completed run")
    if "-Dtest=" + args.coverage in args.command:
        require(not skips, "focused checks skipped")
        remaining = set(cases)
        for target in args.coverage.split(","):
            cls, _, methods = target.partition("#")
            for method in methods.split("+"):
                matched = {case for case in cases if cls in (case[0], case[0].rsplit(".", 1)[-1])
                           and (not method or case[1].split("(", 1)[0] == method)}
                require(matched, f"missing focused selection {target}")
                remaining -= matched
        require(not remaining, "unexpected focused tests")
    return dict(tests=total, skipped=skips, inventory=digest(sorted(cases))), first_report


def compare(expected, actual, label):
    changed = [key for key in expected.keys() | actual.keys() if expected.get(key) != actual.get(key)]
    require(not changed, f"{label} changed: {', '.join(sorted(changed))}")


def check(args):
    tree = args.tested.resolve()
    require(args.command[:3] == ["--", "python3", "tools/testing/maven_queue.py"]
            and len(args.command) > 3, "supply the literal queued test argv after --")
    require(re.fullmatch(r"[\w.$#+,:/-]+", args.coverage), "expected suite or test selection")
    selected = [a[7:] for a in args.command if a.startswith("-Dtest=")]
    if not selected:
        selected = [v for k, v in zip(args.command, args.command[1:]) if k == "--suite"]
        require(args.coverage in ("main", "guards", "trace"), "need a single supported Maven suite")
    require(selected == [args.coverage], "coverage must name the suite or explicit -Dtest selection")
    if args.mode == "before":
        state, changes, dependencies = inputs(tree, args)
        require(not args.before and not args.candidate, "before does not consume evidence")
        require(not args.log.exists() and not any((tree / args.reports).glob("TEST-*.xml")),
                "start with fresh log and report paths")
        for name in ("classes", "test-classes"):
            require(not (tree / "target" / name).exists(), "start with an uncompiled checkout")
        return dict(inputs=state, changes=changes, started_ns=time.time_ns())

    require(args.before and args.candidate, "need --before and --candidate")
    marker = read_json(args.before)
    require(type(marker["started_ns"]) is int and 0 < marker["started_ns"] <= time.time_ns(),
            "invalid start time")
    tested = argparse.Namespace(**vars(args))
    tested.head, tested.base, tested.commit = (marker["inputs"][k] for k in ("head", "base", "commit"))
    state, changes, dependencies = inputs(tree, tested)
    compare(marker["inputs"], state, "tested inputs during compilation or validation")
    require(marker["changes"] == changes, "inputs were touched during compilation or validation")
    summary, first_report = completed(tree, args, marker["started_ns"], dependencies)
    candidate = args.candidate.resolve()
    other, _, _ = inputs(candidate, args)
    compare(state, other, "candidate inputs")
    classes = compiled(tree, state["short"], completed_by=first_report)
    require(classes == compiled(candidate, state["short"]), "compiled artifacts differ")
    return dict(status="matching_inputs_only", inputs=state, classes=classes, **summary)


def main(argv=None):
    os.environ.update(GIT_OPTIONAL_LOCKS="0", GIT_NO_REPLACE_OBJECTS="1")
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("mode", choices=("before", "compare"))
    parser.add_argument("--tested", type=Path, default=Path.cwd())
    parser.add_argument("--candidate", type=Path)
    parser.add_argument("--before", type=Path)
    for pin in ("head", "base", "commit", "coverage"):
        parser.add_argument("--" + pin, required=True)
    parser.add_argument("--classpath", default="target/validation.cp")
    parser.add_argument("--environment", default="target/validation.env")
    parser.add_argument("--input", action="append", default=[], help="extra file or tree, repeatable")
    parser.add_argument("--reports", default="target/surefire-reports")
    parser.add_argument("--log", type=Path, required=True)
    parser.epilog = "End with -- python3 tools/testing/maven_queue.py ... (literal arguments only)."
    argv = sys.argv[1:] if argv is None else argv
    end = argv.index("--") if "--" in argv else len(argv)
    args = parser.parse_args(argv[:end])
    args.command = argv[end:]
    try:
        print(json.dumps(check(args), indent=2))
    except (EvidenceError, OSError, ValueError, TypeError, KeyError, AttributeError,
            ET.ParseError, subprocess.CalledProcessError) as error:
        print(f"Cannot reuse {args.coverage}: {error}. Invalidate stale outputs, rebuild and "
              "rerun the affected selection.", file=sys.stderr)
        return 1
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
