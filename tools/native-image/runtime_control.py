"""Build the external native mod check from the SDK being qualified.

Both the release recipe and the friends packages need the same off-classpath
control. Inputs are Java 25, the engine classpath and the repository API policy.
Origin: the December 2026 Sitar Hero crash on a direct call to Pattern.compile.
"""
from pathlib import Path
import re
import subprocess

ROOT = Path(__file__).resolve().parents[2]


def bootstrap_manifest(policy):
    """This probe loads only in the engine being built. Pin its exact contract."""
    values = [line.removeprefix("currentApi=") for line in policy.read_text(encoding="utf-8").splitlines()
              if line.startswith("currentApi=")]
    if len(values) != 1 or not re.fullmatch(r"(?:0|[1-9][0-9]*)(?:\.(?:0|[1-9][0-9]*)){2}", values[0]):
        raise ValueError("Expected exactly one currentApi version in " + str(policy))
    return ('formatVersion: 1\nid: native-bootstrap-control\nname: Native bootstrap control\n'
            'version: 0.1.0\nauthors: [OpenGGF contributors]\n'
            'description: Runtime-loaded JDK bootstrap regression control.\n'
            f'engineApiRange: "{values[0]}"\n'
            'type: patch\nbaseGame: s2\nentrypoint: nativecontrol.BootstrapControl\n'
            'dependencies: []\naudioOverrides: {}\nartOverrides: {}\n')


def compile_bootstrap_control(work, javac, classpath):
    classes = work / "bootstrap-control-classes"
    classes.mkdir()
    subprocess.run([javac, "--release", "25", "-cp", classpath, "-d", classes,
                    ROOT / "tools/modding/native-linux/BootstrapControl.java"], check=True)
    manifest = classes / "META-INF/openggf-mod.yaml"
    manifest.parent.mkdir()
    manifest.write_text(bootstrap_manifest(ROOT / "mod-api-release-policy.properties"), encoding="utf-8")
    return classes
