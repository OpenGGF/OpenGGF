"""Store DEX and classloader resources in the standalone probe APK."""

from pathlib import Path
import sys
from zipfile import ZIP_DEFLATED, ZIP_STORED, ZipFile

out, engine = map(Path, sys.argv[1:])
with ZipFile(out / "base.apk", "a", compression=ZIP_DEFLATED) as apk:
    for dex in sorted((out / "dex").glob("classes*.dex")):
        apk.write(dex, dex.name, compress_type=ZIP_STORED)
    with ZipFile(engine) as jar:
        for entry in jar.infolist():
            if not entry.is_dir() and not entry.filename.endswith((".class", ".gen")):
                apk.writestr(entry.filename, jar.read(entry))
