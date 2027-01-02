"""Resolve the checkout's own Maven classpath and verified media without loading ROM data here."""
import os
import shlex
import sys
from pathlib import Path
from xml.etree import ElementTree

sys.path.append("tools/testing")
import rom_inputs

root = Path.cwd()
tmp = Path(os.environ["TMPDIR"])
media = dict(arg[2:].split("=", 1) for arg in rom_inputs.rom_args(root))
report = max(Path("target/coop-survey").glob("TEST-*.xml"), key=lambda f: f.stat().st_mtime)
properties = {item.get("name"): item.get("value")
              for item in ElementTree.parse(report).getroot().find("properties")}
classpath = properties.get("surefire.test.class.path") or properties["java.class.path"]
paths = {"cp": str(tmp / "classes") + os.pathsep + classpath}
for code, key in [("s1", "sonic1.rom.path"), ("s2", "sonic2.rom.path"),
                  ("s3k", "s3k.rom.path"), ("scd", "soniccd.disc.path")]:
    paths[code] = media[key]
(tmp / "env").write_text("".join(f"export {k}={shlex.quote(v)}\n" for k, v in paths.items()))
