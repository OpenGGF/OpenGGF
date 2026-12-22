"""Pinned install, rollback, backup and restore in racing/deploy/amp_production.py; temp dirs, no AMP."""
import hashlib
import io
import json
import os
from pathlib import Path
import sqlite3
import tarfile
import tempfile
import unittest
import zipfile

import amp_production as ap



def sha(data):
    return hashlib.sha256(data).hexdigest()


def distribution_zip(path, commit="abc123def", dirty="false", launcher=b"#!/bin/sh\necho racing\n"):
    """A minimal relocatable racing distribution with a consistent distribution.json."""
    version = f"app.version=0.8.test\napp.commit={commit}\napp.dirty={dirty}\n".encode()
    engine = io.BytesIO()
    with zipfile.ZipFile(engine, "w") as jar:
        jar.writestr("version.properties", version)
    files = {"bin/racing-server": launcher, "lib/openggf-engine.jar": engine.getvalue(),
             "lib/racing-server.jar": b"server classes"}
    manifest = {"formatVersion": 1, "buildPlatform": "linux/amd64", "versionPropertiesSha256": sha(version),
                "files": {name: sha(data) for name, data in files.items()}}
    with zipfile.ZipFile(path, "w") as bundle:
        for name, data in files.items():
            bundle.writestr(name, data)
        bundle.writestr("distribution.json", json.dumps(manifest))
    return sha(path.read_bytes())


def java_tar(path, version="25.0.5.1+2"):
    with tarfile.open(path, "w:gz") as bundle:
        for name, data in ((f"jdk-{version}-jre/release", f'JAVA_RUNTIME_VERSION="{version}"\n'.encode()),
                           (f"jdk-{version}-jre/bin/java", b"java")):
            info = tarfile.TarInfo(name)
            info.size = len(data)
            bundle.addfile(info, io.BytesIO(data))
    return sha(path.read_bytes())


class ProductionToolTests(unittest.TestCase):
    def setUp(self):
        self.scratch = tempfile.TemporaryDirectory()
        self.root = Path(self.scratch.name)
        instance = self.root / "instances" / "OpenGGFMulti-Prod01"
        (instance / "openggf-multi").mkdir(parents=True)
        (instance / "GenericModule.kvp").write_text(
            'App.Ports=[{"Ref":"MasterPort","Port":27900},{"Ref":"AdminPort","Port":27901}]\n')
        self.instance = ap.Instance(self.root / "instances", "OpenGGFMulti-Prod01")
        self.base = self.instance.base

    def tearDown(self):
        self.scratch.cleanup()

    def install(self, commit="abc123def", dirty="false"):
        archive = self.root / f"server-{commit}.zip"
        digest = distribution_zip(archive, commit, dirty)
        return ap.install_server(self.instance, archive, digest, "test build record", probe=lambda _p: False)

    def install_runtime(self):
        archive = self.root / "jre.tar.gz"
        digest = java_tar(archive)
        return ap.install_java(self.instance, archive, digest, "test runtime record", probe=lambda _p: False)

    def test_install_pins_release_and_verify_detects_tampering(self):
        release = self.install()
        self.install_runtime()
        self.assertTrue(release.startswith("0.8.test-abc123def-"))
        self.assertEqual(f"releases/{release}", os.readlink(self.base / "server"))
        self.assertEqual(release, ap.verify(self.instance)["server"])
        (self.base / "server" / "bin" / "racing-server").write_text("#!/bin/sh\necho changed\n")
        with self.assertRaisesRegex(ap.OpsError, "does not match its recorded digest"):
            ap.verify(self.instance)

    def prestart(self):
        """Runs the shipped pre-start against the pinned test install and returns master.yaml."""
        import subprocess
        (self.base / "tls").mkdir(exist_ok=True)
        for pem in ("fullchain.pem", "privkey.pem"):
            (self.base / "tls" / pem).write_text("pem")
        script = Path(__file__).resolve().parent / "amp-production" / "prestart.sh"
        result = subprocess.run(["bash", str(script), f"{self.base}/", "27900", "27901", "QUICK_CHAT", "3", "512"],
                                capture_output=True, text=True, check=True)
        return result.stdout, (self.base / "master.yaml").read_text()

    def test_prestart_passes_official_rooms_only_when_the_operator_list_exists(self):
        self.install()
        self.install_runtime()
        console, yaml = self.prestart()
        self.assertNotIn("\nofficialRoomsFile:", yaml)
        self.assertIn("no official rooms", console)
        self.assertFalse(ap.status(self.instance)["officialRoomsFile"])
        (self.base / "ops").mkdir()
        (self.base / "ops" / "official-rooms.yaml").write_text("[]\n")
        console, yaml = self.prestart()
        self.assertIn(f"\nofficialRoomsFile: {self.base}/ops/official-rooms.yaml\n", yaml)
        self.assertIn("official rooms from ops/official-rooms.yaml", console)
        self.assertIn("verifier registration off", console)
        self.assertTrue(ap.status(self.instance)["officialRoomsFile"])

    def test_verify_rejects_an_added_file(self):
        self.install()
        self.install_runtime()
        (self.base / "server" / "lib" / "extra.jar").write_bytes(b"x")
        with self.assertRaisesRegex(ap.OpsError, "added or removed"):
            ap.verify(self.instance)

    def test_second_install_keeps_previous_and_rollback_swaps(self):
        first = self.install("aaaaaaa01")
        second = self.install("bbbbbbb02")
        self.assertEqual(f"releases/{second}", os.readlink(self.base / "server"))
        self.assertEqual(f"releases/{first}", os.readlink(self.base / "server.previous"))
        ap.rollback(self.instance, probe=lambda _p: False)
        self.assertEqual(f"releases/{first}", os.readlink(self.base / "server"))
        self.assertEqual(f"releases/{second}", os.readlink(self.base / "server.previous"))

    def test_refuses_wrong_digest_dirty_build_and_running_master(self):
        archive = self.root / "server.zip"
        distribution_zip(archive)
        with self.assertRaisesRegex(ap.OpsError, "does not match the expected"):
            ap.install_server(self.instance, archive, "0" * 64, "record", probe=lambda _p: False)
        with self.assertRaisesRegex(ap.OpsError, "dirty"):
            self.install("ccccccc03", dirty="true")
        digest = sha(archive.read_bytes())
        with self.assertRaisesRegex(ap.OpsError, "master port 27900 is accepting"):
            ap.install_server(self.instance, archive, digest, "record", probe=lambda port: port == 27900)
        self.assertFalse((self.base / "server").exists())

    def test_template_directory_is_kept_as_the_rollback_target(self):
        (self.base / "server" / "bin").mkdir(parents=True)
        self.install()
        previous = os.readlink(self.base / "server.previous")
        self.assertTrue(previous.startswith("server.unpinned-"))
        self.assertTrue((self.base / previous / "bin").is_dir())

    def seed_data(self):
        data = self.base / "data"
        (data / "master-identity").mkdir(parents=True)
        (data / "master-identity" / "player-identity.key").write_bytes(b"secret key")
        (data / "master-identity" / "player-identity.pub").write_bytes(b"public key")
        with sqlite3.connect(data / "master-identities.db") as db:
            db.execute("CREATE TABLE identities (fingerprint TEXT PRIMARY KEY, tier TEXT)")
            db.execute("INSERT INTO identities VALUES ('ab', 'ESTABLISHED')")
        db.close()
        return data

    def test_backup_and_restore_round_trip_keeps_identity_and_store(self):
        self.install()
        self.seed_data()
        archive, digest = ap.backup(self.instance, self.root / "backups", probe=lambda _p: False)
        self.assertEqual(0o600, archive.stat().st_mode & 0o777)
        self.assertEqual(0o700, (self.root / "backups").stat().st_mode & 0o777)
        (self.base / "data" / "master-identities.db").unlink()
        manifest = ap.restore(self.instance, archive, digest, probe=lambda _p: False)
        self.assertEqual({"identities": 1}, manifest["store"]["rows"])
        self.assertEqual(b"secret key", (self.base / "data" / "master-identity" / "player-identity.key").read_bytes())
        replaced = [p.name for p in self.base.iterdir() if p.name.startswith("data.replaced-")]
        self.assertEqual(1, len(replaced))
        with sqlite3.connect(self.base / "data" / "master-identities.db") as db:
            self.assertEqual([("ab", "ESTABLISHED")], db.execute("SELECT * FROM identities").fetchall())
        db.close()

    def test_backup_refuses_while_running(self):
        self.seed_data()
        with self.assertRaisesRegex(ap.OpsError, "accepting connections"):
            ap.backup(self.instance, self.root / "backups", probe=lambda _p: True)

    def test_restore_rejects_wrong_digest_and_paths_outside_data(self):
        archive = self.root / "evil.tar.gz"
        with tarfile.open(archive, "w:gz") as bundle:
            info = tarfile.TarInfo("../escape")
            info.size = 1
            bundle.addfile(info, io.BytesIO(b"x"))
        digest = sha(archive.read_bytes())
        with self.assertRaisesRegex(ap.OpsError, "does not match the expected"):
            ap.restore(self.instance, archive, "f" * 64, probe=lambda _p: False)
        with self.assertRaisesRegex(ap.OpsError, "unexpected path"):
            ap.restore(self.instance, archive, digest, probe=lambda _p: False)
        self.assertFalse((self.root / "instances" / "OpenGGFMulti-Prod01" / "escape").exists())

    def test_restore_rejects_contents_that_differ_from_the_manifest(self):
        self.seed_data()
        archive, _ = ap.backup(self.instance, self.root / "backups", probe=lambda _p: False)
        tampered = self.root / "tampered.tar.gz"
        with tarfile.open(archive, "r:gz") as source, tarfile.open(tampered, "w:gz") as target:
            for member in source.getmembers():
                data = source.extractfile(member).read() if member.isfile() else None
                if member.name == "data/master-identity/player-identity.key":
                    data = b"other key"
                    member.size = len(data)
                target.addfile(member, io.BytesIO(data) if data is not None else None)
        with self.assertRaisesRegex(ap.OpsError, "do not match its manifest"):
            ap.restore(self.instance, tampered, sha(tampered.read_bytes()), probe=lambda _p: False)


if __name__ == "__main__":
    unittest.main()
