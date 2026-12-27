"""The life of a published list, with throwaway keys and a folder in place of the website."""

import base64
from datetime import timedelta
import contextlib
import hashlib
import importlib.util
import io
import json
from pathlib import Path
import sys
import tempfile
import unittest
from unittest import mock
import zipfile

try:
    from cryptography.hazmat.primitives.asymmetric.ed25519 import Ed25519PrivateKey
    from cryptography.hazmat.primitives.serialization import load_der_private_key
except ImportError as missing:
    raise unittest.SkipTest("store.py needs python3-cryptography") from missing

spec = importlib.util.spec_from_file_location("marketplace_store", Path(__file__).parent / "marketplace/store.py")
store = importlib.util.module_from_spec(spec)
sys.modules[spec.name] = store
spec.loader.exec_module(store)


class StoreTest(unittest.TestCase):
    def setUp(self):
        folder = tempfile.TemporaryDirectory()
        self.addCleanup(folder.cleanup)
        self.root = Path(folder.name)
        self.site, self.home, self.backup = self.root / "site", self.root / "home", self.root / "backup"
        self.backup.mkdir()
        self.test_key = Ed25519PrivateKey.generate()
        self.moment = store.now()
        self.used = []
        for name, value in {"now": lambda: self.moment, "fetch": self.fetch}.items():
            self.patch(store, name, value)
        # systemd keeps the real keys encrypted and signs apart from this process.
        self.patch(store.Store, "install_key", lambda me, role, der: store.write(me.home / "keys" / f"{role}.cred", der))
        self.patch(store.Store, "sign", lambda me, role, messages: self.sign(me, role, messages))
        self.patch(store.getpass, "getpass", lambda prompt: "a phrase for tests")
        self.patch(store.time, "sleep", lambda seconds: None)
        self.run_store("setup", "--url", "https://mods.example", "--directory", str(self.site), "--go")
        self.run_store("keys", "--backup", str(self.backup), "--go")

    def patch(self, owner, name, value):
        patched = mock.patch.object(owner, name, value)
        patched.start()
        self.addCleanup(patched.stop)

    def sign(self, owner, role, messages):
        self.used.append(role)
        key = load_der_private_key((owner.home / "keys" / f"{role}.cred").read_bytes(), None)
        return [base64.b64encode(key.sign(message)).decode() for message in messages]

    def fetch(self, settings, name, limit):
        file = self.site / name
        store.require(file.is_file(), f"{name}: 404")
        return file.read_bytes()

    def run_store(self, *arguments):
        out = io.StringIO()
        with contextlib.redirect_stdout(out):
            store.main(["--home", str(self.home), *arguments])
        return out.getvalue()

    def refused(self, *arguments):
        with self.assertRaises(store.Stop) as stopped:
            self.run_store(*arguments)
        return str(stopped.exception)

    def build(self, **versions):
        """What build.py leaves, signed with its own test key."""
        output = Path(tempfile.mkdtemp(dir=self.root))
        files, releases, official = {}, [], []
        for name, version in versions.items():
            package, cover = f"{name} {version}".encode(), name.encode()
            digest, picture = hashlib.sha256(package).hexdigest(), hashlib.sha256(cover).hexdigest()
            files |= {f"packages/{digest}.jar": package, f"previews/{picture}.png": cover}
            releases.append({"id": name, "version": version.partition("+")[0], "sha256": digest, "size": len(package)})
            details = {"id": name, "minimumEngine": "0.8.0", "unavailable": {}, "whatsNew": "",
                       "requires": {"base": "1.0.0"} if name == "addon" else {},
                       "cover": {"sha256": picture, "size": len(cover)}}
            details["signature"] = self.sign_test(store.statement(releases[-1], details))
            official.append(details)
        files["catalogue.json"] = store.encode({"formatVersion": 3, "revision": 1, "expires": store.stamp(self.moment),
                                               "releases": releases, "revokedSha256": [], "listings": [],
                                               "official": official})
        files["catalogue.sig"] = base64.b64decode(self.sign_test(files["catalogue.json"]))
        for name, data in files.items():
            store.write(output / "feed" / name, data)
        key = store.public(self.test_key)
        (output / "test-feed.args").write_text(
            f"-Dopenggf.marketplace.codeKeys={key}\n-Dopenggf.marketplace.listKeys={key}\n")
        return output

    def sign_test(self, message):
        return base64.b64encode(self.test_key.sign(message)).decode()

    def publish(self, **versions):
        self.run_store("prepare", str(self.build(**versions)), "--go")
        self.run_store("upload", "--go")

    def live(self):
        index = json.loads((self.site / "catalogue.json").read_bytes())
        return index["revision"], {mod["id"]: mod["version"] for mod in index["releases"]}

    def test_nothing_happens_without_go(self):
        build = str(self.build(base="1.0.0"))
        before = self.snapshot()
        self.assertIn("Add --go", self.run_store("prepare", build))
        self.assertEqual(before, self.snapshot())
        self.run_store("prepare", build, "--go")
        before = self.snapshot()
        self.assertIn("Add --go", self.run_store("upload"))
        self.run_store("discard")
        self.assertEqual(before, self.snapshot())
        self.run_store("upload", "--go")
        before = self.snapshot()
        self.run_store("withdraw", store.sha256(b"base 1.0.0"))
        self.run_store("check")
        self.assertEqual(before, self.snapshot())

    def snapshot(self):
        return {path: path.read_bytes() for folder in (self.home, self.site) for path in folder.rglob("*") if path.is_file()}

    def test_the_new_signatures_are_ours_and_the_test_ones_are_gone(self):
        self.publish(base="1.0.0", addon="1.0.0")
        settings = json.loads((self.home / "store.json").read_bytes())
        files = {path.relative_to(self.site).as_posix(): path.read_bytes() for path in self.site.rglob("*") if path.is_file()}
        store.verify(files, settings["listKeys"], settings["codeKeys"])
        with self.assertRaises(store.Stop):
            store.verify(files, settings["listKeys"], settings["codeKeys"][1:])
        self.assertNotIn(self.sign_test(store.statement(*self.pair(files))).encode(), files["catalogue.json"])
        self.assertFalse((self.home / "keys/code-spare.cred").exists(), "the spare stays in the backup")

    @staticmethod
    def pair(files):
        index = json.loads(files["catalogue.json"])
        return index["releases"][0], index["official"][0]

    def test_updates_keep_the_last_packages_and_refuse_what_players_could_not_use(self):
        self.publish(base="1.9.0", addon="1.0.0")
        self.assertIn("already published", self.refused("prepare", str(self.build(base="1.9.0+changed", addon="1.0.0"))))
        self.assertIn("older", self.refused("prepare", str(self.build(base="1.8.0", addon="1.0.0"))))
        self.assertIn("--drop addon", self.refused("prepare", str(self.build(base="1.10.0"))))
        damaged = self.build(base="1.10.0", addon="1.0.0")
        next((damaged / "feed/packages").iterdir()).write_bytes(b"other bytes")
        self.assertIn("damaged", self.refused("prepare", str(damaged)))
        old = store.sha256(b"base 1.9.0")
        self.publish(base="1.10.0", addon="1.0.0")
        self.assertEqual((2, {"base": "1.10.0", "addon": "1.0.0"}), self.live())
        self.assertTrue((self.home / f"revisions/2/public/packages/{old}.jar").exists(), "downloads in progress can end")

    def test_a_withdrawal_is_for_good_and_needs_only_the_list_key(self):
        self.publish(base="1.0.0", addon="1.0.0", other="1.0.0")
        self.publish(base="1.1.0", addon="1.0.0", other="1.1.0")
        self.assertIn("addon needs base", self.refused("withdraw", store.sha256(b"base 1.1.0")))
        (self.home / "keys/code.cred").unlink()
        bad = store.sha256(b"other 1.1.0")
        choices = self.refused("withdraw", "other", "--go")
        self.assertIn(f"{bad}  other 1.1.0 (offered now)", choices, "an ID is never enough")
        self.assertIn(f"{store.sha256(b'other 1.0.0')}  other 1.0.0", choices)
        self.run_store("withdraw", bad, "--go")
        self.run_store("upload", "--go")
        self.assertEqual((3, {"base": "1.1.0", "addon": "1.0.0"}), self.live())
        self.assertFalse((self.home / f"revisions/3/public/packages/{bad}.jar").exists())
        self.assertIn("was withdrawn", self.refused("prepare", str(self.build(base="1.1.0", addon="1.0.0", other="1.1.0"))))
        self.run_store("rollback", "2", "--go")
        self.run_store("upload", "--go")
        self.assertEqual((4, {"base": "1.1.0", "addon": "1.0.0"}), self.live(), "a rollback can't bring it back")
        self.run_store("rollback", "1", "--go")
        self.run_store("upload", "--go")
        self.assertEqual((5, {"base": "1.0.0", "addon": "1.0.0", "other": "1.0.0"}), self.live())
        self.assertEqual([bad], json.loads((self.site / "catalogue.json").read_bytes())["revokedSha256"])

    def test_an_older_file_can_be_withdrawn_while_the_new_one_stays(self):
        self.publish(base="1.0.0")
        self.publish(base="1.1.0")
        self.publish(base="1.2.0")
        old = store.sha256(b"base 1.0.0")
        self.run_store("withdraw", old, "--go")
        self.run_store("upload", "--go")
        self.assertEqual((4, {"base": "1.2.0"}), self.live())
        self.assertEqual([old], self.index()["revokedSha256"])
        self.assertIn("already withdrawn", self.refused("withdraw", old))
        self.assertIn("never published", self.refused("withdraw", "0" * 64))
        self.publish(base="1.3.0")
        self.assertEqual([old], self.index()["revokedSha256"], "later lists keep it")
        self.assertIn("was withdrawn", self.refused("prepare", str(self.build(base="1.0.0"))))

    def index(self):
        return json.loads((self.site / "catalogue.json").read_bytes())

    def test_time_attack_is_never_signed(self):
        build = str(self.build(**{"time-attack": "2.0.0"}))
        self.used.clear()
        self.assertIn("only ever comes with the game", self.refused("prepare", build, "--go"))
        self.assertEqual([], self.used)

    def test_renewal_waits_until_it_is_due_and_changes_only_the_date(self):
        self.publish(base="1.0.0")
        before = json.loads((self.site / "catalogue.json").read_bytes())
        self.assertIn("Nothing to renew", self.run_store("renew", "--go"))
        self.moment += timedelta(days=57)
        self.used.clear()
        self.run_store("renew")
        self.assertEqual([], self.used, "a dry run signs nothing")
        self.run_store("renew", "--go")
        self.assertEqual({"list"}, set(self.used))
        after = json.loads((self.site / "catalogue.json").read_bytes())
        self.assertGreater(after["expires"], before["expires"])
        self.assertEqual(before | {"revision": 2, "expires": after["expires"]}, after)

    def fail_upload(self, *command, halfway=False):
        def broken(me, files, marker):
            if halfway:
                store.write(self.site / "catalogue.json", files["catalogue.json"])
            raise store.Stop("no connection")
        with mock.patch.object(store.Directory, "upload", broken):
            self.assertIn("no connection", self.refused(*command, "--go"))

    def test_a_failed_upload_is_repeated_by_a_person_and_never_by_the_timer(self):
        self.publish(base="1.0.0")
        self.run_store("prepare", str(self.build(base="1.1.0")), "--go")
        saved = (self.home / "revisions/2/public/catalogue.json").read_bytes()
        for halfway in (False, True):
            self.fail_upload("upload", halfway=halfway)
            before = self.snapshot()
            for days in (0, 57):
                self.moment += timedelta(days=days)
                self.assertIn("changes more than the date", self.refused("renew", "--go"))
                self.moment -= timedelta(days=days)
            self.assertEqual(before, self.snapshot())
        self.assertIn("waiting", self.refused("withdraw", store.sha256(b"base 1.0.0"), "--go"))
        self.run_store("upload", "--go")
        self.assertEqual(saved, (self.site / "catalogue.json").read_bytes())
        self.run_store("check")

    def test_the_timer_never_publishes_a_prepared_revision(self):
        self.publish(base="1.0.0")
        self.run_store("prepare", str(self.build(base="1.1.0")), "--go")
        self.assertIn("Nothing to renew", self.run_store("renew", "--go"))
        self.moment += timedelta(days=57)
        self.assertIn("changes more than the date", self.refused("renew", "--go"))
        self.assertEqual((1, {"base": "1.0.0"}), self.live())

    def test_the_timer_finishes_its_own_new_date(self):
        self.publish(base="1.0.0")
        self.moment += timedelta(days=57)
        self.fail_upload("renew", halfway=True)
        self.run_store("renew", "--go")
        self.assertEqual((2, {"base": "1.0.0"}), self.live())
        self.run_store("check")

    def test_the_timer_signs_nothing_when_the_site_was_changed(self):
        self.publish(base="1.0.0")
        site = self.site / "catalogue.json"
        good = site.read_bytes()
        self.moment += timedelta(days=57)
        self.used.clear()
        site.write_bytes(good + b" ")
        self.assertIn("Someone else changed the site", self.refused("renew", "--go"))
        self.assertEqual(([], good + b" "), (self.used, site.read_bytes()))
        site.write_bytes(good)
        self.fail_upload("renew")
        site.write_bytes(good + b" ")
        for command in ("renew", "upload"):  # Not even to finish what it began.
            self.assertIn("Someone else changed the site", self.refused(command, "--go"))
        self.assertEqual(good + b" ", site.read_bytes())

    def test_a_number_is_used_once(self):
        self.publish(base="1.0.0")
        self.run_store("prepare", str(self.build(base="1.1.0")), "--go")
        self.run_store("discard", "--go")
        self.assertIn("Nothing is waiting", self.refused("upload", "--go"))
        self.run_store("prepare", str(self.build(base="1.1.0+fixed")), "--go")  # Nobody saw the first one.
        self.fail_upload("upload")
        self.run_store("discard", "--go")
        self.assertIn("already published", self.refused("prepare", str(self.build(base="1.1.0+again"))))
        self.publish(base="1.2.0")
        self.assertEqual((4, {"base": "1.2.0"}), self.live())
        self.assertIn("earlier revision: 1", self.refused("rollback", "3"))

    def test_a_withdrawal_which_may_have_been_seen_is_not_given_up(self):
        self.publish(base="1.0.0")
        self.publish(base="1.1.0")
        self.run_store("withdraw", store.sha256(b"base 1.0.0"), "--go")
        self.fail_upload("upload")
        self.assertIn("may have been seen", self.refused("discard", "--go"))
        self.run_store("upload", "--go")

    def test_the_first_list_never_replaces_another_one(self):
        self.run_store("prepare", str(self.build(base="1.0.0")), "--go")
        store.write(self.site / "catalogue.json", b"someone's")
        self.assertIn("already serves a list", self.refused("upload", "--go"))
        (self.site / "catalogue.json").unlink()
        self.fail_upload("upload", halfway=True)
        self.run_store("upload", "--go")

    def test_nothing_private_goes_into_a_checkout(self):
        checkout = self.root / "checkout"
        (checkout / "backup").mkdir(parents=True)
        (checkout / ".git").write_text("gitdir: elsewhere")
        with self.assertRaises(store.Stop) as stopped, contextlib.redirect_stdout(io.StringIO()):
            store.main(["--home", str(checkout / "store"), "setup", "--url", "https://mods.example", "--directory", "x"])
        self.assertIn("Git checkout", str(stopped.exception))
        self.assertIn("Git checkout", self.refused("spare", "list", "--backup", str(checkout / "backup"), "--go"))

    def test_the_printed_settings_are_what_a_build_accepts(self):
        from marketplace import settings
        text = self.run_store("check", "--pins").partition("\n\n")[2]
        self.assertTrue(settings.parse(text)["open"])

    def test_the_offline_file_is_the_whole_verified_list(self):
        self.publish(base="1.0.0", addon="1.0.0")
        self.publish(base="1.1.0", addon="1.0.0")
        offline = importlib.util.module_from_spec(importlib.util.spec_from_file_location(
            "marketplace_offline", Path(__file__).parent / "marketplace/offline.py"))
        offline.__spec__.loader.exec_module(offline)
        pins = offline.settings.parse(self.run_store("check", "--pins").partition("\n\n")[2])
        output = self.root / "OpenGGF-mods.zip"
        with mock.patch.object(offline.store, "fetch", self.fetch), mock.patch.object(offline.store, "now", lambda: self.moment), \
                mock.patch.object(offline.settings, "load", lambda: {"open": False}), contextlib.redirect_stdout(io.StringIO()):
            offline.main(["--output", str(output)])
            self.assertFalse(output.exists(), "a closed store makes nothing")
            offline.settings.load = lambda: pins
            offline.main(["--output", str(output)])
            with zipfile.ZipFile(output) as archive:
                names = set(archive.namelist())
                self.assertEqual((self.site / "catalogue.json").read_bytes(), archive.read("catalogue.json"))
            digests = [store.sha256(data) for data in (b"base 1.1.0", b"addon 1.0.0")]
            covers = [store.sha256(data) for data in (b"base", b"addon")]
            self.assertEqual({"catalogue.json", "catalogue.sig", *(f"packages/{each}.jar" for each in digests),
                              *(f"previews/{each}.png" for each in covers)}, names)
            (self.site / f"packages/{digests[0]}.jar").write_bytes(b"other")
            with self.assertRaises(offline.store.Stop):
                offline.main(["--output", str(self.root / "bad.zip")])
            self.assertFalse((self.root / "bad.zip").exists())

    def test_changing_the_list_key_keeps_every_revision_and_withdrawal(self):
        self.publish(base="1.0.0")
        self.publish(base="1.1.0")
        old = store.sha256(b"base 1.0.0")
        self.run_store("withdraw", old, "--go")
        self.run_store("upload", "--go")
        self.run_store("use-key", str(self.backup / "openggf-store-list-spare.pem"), "--go")
        self.run_store("renew", "--now", "--go")
        self.assertEqual((4, {"base": "1.1.0"}), self.live())
        more = self.root / "more"
        more.mkdir()
        before = json.loads((self.home / "store.json").read_bytes())["listKeys"]
        self.run_store("spare", "list", "--backup", str(more), "--go")
        now = json.loads((self.home / "store.json").read_bytes())["listKeys"]
        self.assertEqual((before, 3), (now[:2], len(now)))
        self.publish(base="1.2.0")
        files = {path.relative_to(self.site).as_posix(): path.read_bytes() for path in self.site.rglob("*") if path.is_file()}
        self.assertTrue(store.signed(before[1:], files["catalogue.json"], files["catalogue.sig"]))
        self.assertFalse(store.signed(before[:1], files["catalogue.json"], files["catalogue.sig"]))
        self.assertEqual([old], self.index()["revokedSha256"])
        self.run_store("check")

    def test_changes_made_elsewhere_stop_everything(self):
        self.publish(base="1.0.0")
        self.run_store("prepare", str(self.build(base="1.1.0")), "--go")
        live = self.site / "catalogue.json"
        good = live.read_bytes()
        live.write_bytes(good + b" ")
        self.assertIn("is not what revision 1 holds", self.refused("upload", "--go"))
        self.run_store("restore")
        self.assertEqual(good + b" ", live.read_bytes(), "only with --go")
        self.run_store("restore", "--go")
        self.assertEqual(good, live.read_bytes())
        saved = self.home / "revisions/2/public/404.html"
        saved.write_bytes(b"changed")
        self.assertIn("was changed", self.refused("upload", "--go"))

    def test_the_backup_puts_the_spare_in_service(self):
        self.publish(base="1.0.0")
        (self.home / "keys/code.cred").unlink()
        self.run_store("use-key", str(self.backup / "openggf-store-code-spare.pem"), "--go")
        self.publish(base="1.1.0")
        self.assertEqual((2, {"base": "1.1.0"}), self.live())
        self.assertIn("use spare", self.refused("keys", "--backup", str(self.backup), "--go"))


if __name__ == "__main__":
    unittest.main()
