#!/usr/bin/env python3
"""Build, package and optionally run an example mod from examples/<name> against this checkout.

Usage:
  python3 examples/build_example.py hello-scene          # compile and package target/examples/hello-scene/hello-scene.jar
  python3 examples/build_example.py hello-scene --run    # ...then launch the engine with it as a development mod
  python3 examples/build_example.py slay-the-robotnik --skip-engine   # reuse the engine already built in target/
  python3 examples/build_example.py flappy-tails/tutorial/part-4-flight --run   # a nested tutorial checkpoint

It compiles the engine once through the Maven queue (unless --skip-engine), compiles the
example's src/main/java against it with javac, copies src/main/resources (including the
i18n/ text catalog, checked first) beside the classes,
and packages the jar with `ggfmod package`, which runs the mod validator. Needs Java 25.
Examples use the player's ROM at runtime; some also ship original creator audio assets.

Origin: Slay the Robotnik's build script (2026-10-05), shared by the examples on 2026-10-06.
"""
import argparse
import os
from pathlib import Path
import shutil
import subprocess
import sys

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT / "tools/modding"))
import build_project as portable  # noqa: E402


def check_catalog(project):
    """Fail fast on a structurally broken i18n/ catalog; the packaged jar ships it at i18n/."""
    root = project / "src/main/resources/i18n"
    if not (root / "source").is_dir():
        return
    sys.path.insert(0, str(ROOT / "tools/i18n"))
    import catalogs  # noqa: E402
    try:
        catalogs.inspect(root)
    except catalogs.CatalogError as error:
        sys.exit(f"Text catalog error: {error}\nCheck it with: python3 tools/i18n/catalogs.py --root {root} check")


def build(name, run=False, skip_engine=False, engine=None, sdk=None, roms=None, output=None):
    project = ROOT / "examples" / name
    if not (project / "src/main/resources/META-INF/openggf-mod.yaml").exists():
        sys.exit(f"{project} is not an example mod (no src/main/resources/META-INF/openggf-mod.yaml)")
    check_catalog(project)
    if engine or sdk:
        if not engine or not sdk:
            raise ValueError("Supply both --engine and --sdk from the same candidate commit")
        return portable.build(project, engine, sdk, run=run, roms=roms)
    output = Path(output) if output is not None else ROOT / "target" / "examples" / name
    java_home = os.environ.get("JAVA_HOME")
    suffix = ".exe" if os.name == "nt" else ""

    def java_tool(tool):
        return str(Path(java_home) / "bin" / (tool + suffix)) if java_home else tool

    def call(command, cwd=ROOT):
        subprocess.run(command, cwd=cwd, check=True)

    classpath_file = ROOT / "target" / "examples-classpath.txt"
    if not skip_engine or not classpath_file.exists():
        call([sys.executable, "tools/testing/maven_queue.py", "-B", "-q", "-Dmse=off", "-DskipTests",
              "compile", "dependency:build-classpath", "-Dmdep.outputFile=target/examples-classpath.txt"])
    classes = output / "classes"
    if classes.exists():
        shutil.rmtree(classes)
    classes.mkdir(parents=True)
    classpath = os.pathsep.join([str(ROOT / "target/classes"), classpath_file.read_text().strip()])
    call([java_tool("javac"), "--release", "25", "-cp", classpath, "-d", str(classes),
          *map(str, sorted((project / "src/main/java").rglob("*.java")))])
    portable.copy_resources(project, classes, classpath)
    jar = output / f"{Path(name).name}.jar"
    jar.unlink(missing_ok=True)
    cli = [java_tool("java"), "--enable-native-access=ALL-UNNAMED", "-cp", classpath, "com.openggf.tools.modsdk.GgfModCli"]
    call([*cli, "package", "--input", str(classes), "--out", str(jar)])
    print(f"Built {jar}", flush=True)
    if run:
        call([*cli, "run", str(classes)],
             cwd=portable.runtime_directory(output, roms) if roms and any(roms.values()) else ROOT)
    return jar


def main(default_name=None, output=None):
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("name", nargs="?" if default_name else None, default=default_name,
                        help="the example's directory under examples/, e.g. hello-scene or "
                        "flappy-tails/tutorial/part-2-first-scene")
    parser.add_argument("--run", action="store_true", help="launch the JVM engine with this development mod")
    parser.add_argument("--skip-engine", action="store_true", help="reuse the existing engine build in target/")
    parser.add_argument("--engine", type=Path, help="matching absolute universal engine jar (artifact-only mode)")
    parser.add_argument("--sdk", type=Path, help="matching absolute SDK jar (artifact-only mode)")
    for name in portable.CARTRIDGE_INPUTS:
        parser.add_argument("--" + name, type=Path, help="explicit ROM path for an isolated development launch")
    args = parser.parse_args()
    build(args.name, run=args.run, skip_engine=args.skip_engine, engine=args.engine, sdk=args.sdk,
          roms={key: getattr(args, game) for game, (key, _) in portable.CARTRIDGE_INPUTS.items()},
          output=output)


if __name__ == "__main__":
    main()
