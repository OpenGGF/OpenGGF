#!/usr/bin/env python3
"""Check signed catalogue playback with a private loopback server and a staged distribution.

Inputs: JDK 25, the assembled engine JAR, its installed worker and disk-backed scratch.
Origin: December 2026 isolation checks for catalogue, revocation and trial handling.
"""
import argparse
import os
from pathlib import Path
import secrets
import subprocess
import tempfile


HERE = Path(__file__).resolve().parent


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("engine", type=Path)
    parser.add_argument("--scratch", required=True, type=Path)
    args = parser.parse_args()
    engine = args.engine.resolve(strict=True)
    with tempfile.TemporaryDirectory(prefix="check-catalogue-", dir=args.scratch.resolve(strict=True)) as tmp:
        root = Path(tmp)
        classes = root / "classes"
        classes.mkdir()
        env = dict(os.environ, LOCAL_TEST_STORE=secrets.token_hex(20))
        # Keep the probe on its private classpath even on a configured distributor's machine.
        for name in ("PUBLIC_MOD_CATALOGUE_URL", "PUBLIC_MOD_CATALOGUE_KEY"):
            env.pop(name, None)
        subprocess.run(["javac", "--release", "25", "-proc:none", "-cp", str(engine), "-d", str(classes),
                        str(HERE.parent / "CheckProfile.java"), str(HERE / "SignCatalog.java"),
                        str(HERE / "CheckSignedSession.java")], cwd=root, check=True)
        # Use a fresh certificate pinned only in the probe JVM. Never touch a user's trust store.
        subprocess.run(["keytool", "-genkeypair", "-alias", "local", "-keyalg", "EC", "-groupname",
                        "secp256r1", "-validity", "1", "-storetype", "PKCS12", "-keystore", "test.p12",
                        "-dname", "CN=localhost", "-ext", "SAN=IP:127.0.0.1",
                        "-storepass:env", "LOCAL_TEST_STORE"], env=env, cwd=root, check=True)
        subprocess.run(["java", "-Xmx256m", "--enable-native-access=ALL-UNNAMED",
                        f"-Djava.io.tmpdir={root}", "-cp", os.pathsep.join((str(classes), str(engine))),
                        "CheckSignedSession"], env=env, cwd=root, check=True, timeout=300)


if __name__ == "__main__":
    main()
