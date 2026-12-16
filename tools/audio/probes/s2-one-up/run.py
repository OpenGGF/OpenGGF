#!/usr/bin/env python3
"""Run the device-free December 2026 S2 1-up observer from the repository root.

First compile TestSonic2OneUpService through tools/testing/maven_queue.py so the
checkout has current classes and the verified ROM path in its Surefire report.
Supply --transfers, --reference and a fresh --out under a private task directory.
The compiled probe receives only a projected mailbox CSV and its output directory.
"""
import os
from pathlib import Path
import subprocess
import sys
import xml.etree.ElementTree as ET
from hashlib import sha1

from check import ROM_SHA1, arguments, compare, project, read_reference, require

HERE = Path(__file__).resolve().parent
PROBE = "TestSongTailEffectsProbe"


def launch(out):
    report = Path("target/surefire-reports/TEST-com.openggf.audio.TestSonic2OneUpService.xml")
    props = {p.get("name"): p.get("value") for p in ET.parse(report).findall("properties/property")}
    rom = Path(props["sonic2.rom.path"])
    require(sha1(rom.read_bytes()).hexdigest() == ROM_SHA1, "expected the S2 REV01 ROM")
    cp = props["surefire.test.class.path"]
    require(cp.split(os.pathsep)[:2] == [str(Path.cwd() / "target" / d)
                                         for d in ("test-classes", "classes")],
            "Surefire classpath belongs to another checkout")
    for name in ("DISPLAY", "WAYLAND_DISPLAY"):
        os.environ.pop(name, None)
    os.environ["TMPDIR"] = str(out)
    os.environ["JAVA_TOOL_OPTIONS"] = os.environ.get("JAVA_TOOL_OPTIONS", "") + f" -Djava.io.tmpdir={out}"
    subprocess.run(["javac", "-proc:none", "-cp", cp, "-d", str(out), str(HERE / (PROBE + ".java"))],
                   cwd=out, check=True)
    subprocess.run(["java", "-Xmx768m", "--enable-native-access=ALL-UNNAMED", "-Djava.awt.headless=true",
                    "-Dopenggf.headless.gl=surfaceless-egl", f"-Dsonic2.rom.path={rom}",
                    f"-Dopenggf.test.tmpdir={out}", f"-Dorg.lwjgl.system.SharedLibraryExtractPath={out}/lwjgl",
                    f"-Dsong.dir={out}", "-cp", str(out) + os.pathsep + cp,
                    "org.junit.platform.console.ConsoleLauncher", "execute", "--disable-ansi-colors",
                    "--fail-if-no-tests", "-c", "com.openggf.audio." + PROBE], cwd=out, check=True)


def main():
    sys.path.insert(0, str(Path.cwd() / "tools/testing"))
    import maven_queue as mq

    args = arguments()
    services = read_reference(args.reference)
    inputs = project(args.transfers, services)
    out = args.out.resolve()
    out.mkdir()
    (out / "commands.csv").write_text("".join("%d,%d,%d\n" % entry for entry in inputs), encoding="ascii")
    with mq.worktree_build_slot(Path.cwd()) as fd:
        command = mq.wrap_with_agent_run(
            [sys.executable, "-B", str(Path(__file__).resolve()), "--launch", str(out)],
            cores=5, mem="512M", est="8s")
        subprocess.run(command, check=True, **mq.inherited_slot(fd))
    compare(out, services, inputs)


if __name__ == "__main__":
    if len(sys.argv) == 3 and sys.argv[1] == "--launch":
        launch(Path(sys.argv[2]))
    else:
        main()
