"""The life of a published list, with throwaway keys and a folder in place of the website."""

import base64
from datetime import timedelta
import contextlib
import hashlib
from http.server import BaseHTTPRequestHandler, HTTPServer
import importlib.util
import io
import json
import os
from pathlib import Path
import subprocess
import sys
import tempfile
import threading
import unittest
from unittest import mock
import zipfile

try:
    from cryptography.hazmat.primitives.asymmetric.ed25519 import Ed25519PrivateKey
    from cryptography.hazmat.primitives.serialization import load_der_private_key
except ImportError as missing:
    raise unittest.SkipTest("market.py needs python3-cryptography") from missing

spec = importlib.util.spec_from_file_location("openggf_market", Path(__file__).parent / "marketplace/market.py")
market = importlib.util.module_from_spec(spec)
sys.modules[spec.name] = market
spec.loader.exec_module(market)


class MarketTest(unittest.TestCase):
    def setUp(self):
        folder = tempfile.TemporaryDirectory()
        self.addCleanup(folder.cleanup)
        self.root = Path(folder.name)
        self.site, self.home, self.backup = self.root / "site", self.root / "home", self.root / "backup"
        self.backup.mkdir()
        self.test_key = Ed25519PrivateKey.generate()
        self.moment = market.now()
        self.used = []
        self.credits = {"cloud": "Sky"}
        for name, value in {"now": lambda: self.moment, "fetch": self.fetch}.items():
            self.patch(market, name, value)
        # systemd keeps the real keys encrypted and signs apart from this process.
        self.patch(market.Market, "install_key", lambda me, role, der: market.write(me.home / "keys" / f"{role}.cred", der))
        self.patch(market.Market, "sign", lambda me, role, messages: self.sign(me, role, messages))
        self.patch(market.getpass, "getpass", lambda prompt: "a phrase for tests")
        self.patch(market.time, "sleep", lambda seconds: None)
        self.run_market("setup", "--url", "https://mods.example", "--directory", str(self.site), "--go")
        self.run_market("keys", "--backup", str(self.backup), "--go")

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
        if not file.is_file():
            raise market.NotThere(f"{name}: 404", market.MISSING)
        return file.read_bytes()

    def run_market(self, *arguments):
        out = io.StringIO()
        with contextlib.redirect_stdout(out):
            market.main(["--home", str(self.home), *arguments])
        return out.getvalue()

    def refused(self, *arguments):
        with self.assertRaises(market.Stop) as stopped:
            self.run_market(*arguments)
        return str(stopped.exception)

    def build(self, **versions):
        """What build.py leaves, signed with its own test key."""
        output = Path(tempfile.mkdtemp(dir=self.root))
        files, releases, official = {}, [], []
        for name, version in versions.items():
            package, cover = f"{name} {version}".encode(), name.encode()
            digest, picture = hashlib.sha256(package).hexdigest(), hashlib.sha256(cover).hexdigest()
            files |= {f"packages/{digest}.jar": package, f"previews/{picture}.png": cover}
            releases.append({"id": name, "version": version.partition("+")[0], "sha256": digest, "size": len(package),
                             "authors": ["Sky", "River"] if name == "cloud" else ["OpenGGF"]})
            details = {"id": name, "minimumEngine": "0.8.0", "unavailable": {}, "whatsNew": "",
                       "requires": {"base": "1.0.0"} if name == "addon" else {},
                       "cover": {"sha256": picture, "size": len(cover)}}
            if name in self.credits:
                details["whatsNew"] = "Player-made by " + self.credits[name]
                details["minimumEngine"] = "0.8.1"
            details["signature"] = self.sign_test(market.statement(releases[-1], details))
            official.append(details)
        files["catalogue.json"] = market.encode({"formatVersion": 3, "revision": 1, "expires": market.stamp(self.moment),
                                               "releases": releases, "revokedSha256": [], "listings": [],
                                               "official": official})
        files["catalogue.sig"] = base64.b64decode(self.sign_test(files["catalogue.json"]))
        for name, data in files.items():
            market.write(output / "feed" / name, data)
        key = market.public(self.test_key)
        (output / "test-feed.args").write_text(
            f"-Dopenggf.marketplace.codeKeys={key}\n-Dopenggf.marketplace.listKeys={key}\n")
        return output

    def sign_test(self, message):
        return base64.b64encode(self.test_key.sign(message)).decode()

    def publish(self, **versions):
        self.run_market("prepare", str(self.build(**versions)), "--go")
        self.run_market("upload", "--go")

    def live(self):
        index = json.loads((self.site / "catalogue.json").read_bytes())
        return index["revision"], {mod["id"]: mod["version"] for mod in index["releases"]}

    def test_nothing_happens_without_go(self):
        build = str(self.build(base="1.0.0"))
        before = self.snapshot()
        self.assertIn("Add --go", self.run_market("prepare", build))
        self.assertEqual(before, self.snapshot())
        self.run_market("prepare", build, "--go")
        before = self.snapshot()
        self.assertIn("Add --go", self.run_market("upload"))
        self.run_market("discard")
        self.assertEqual(before, self.snapshot())
        self.run_market("upload", "--go")
        before = self.snapshot()
        self.run_market("withdraw", market.sha256(b"base 1.0.0"))
        self.run_market("check")
        self.assertEqual(before, self.snapshot())

    def snapshot(self):
        return {path: path.read_bytes() for folder in (self.home, self.site) for path in folder.rglob("*") if path.is_file()}

    def test_the_new_signatures_are_ours_and_the_test_ones_are_gone(self):
        self.publish(base="1.0.0", addon="1.0.0")
        settings = json.loads((self.home / "market.json").read_bytes())
        files = {path.relative_to(self.site).as_posix(): path.read_bytes() for path in self.site.rglob("*") if path.is_file()}
        market.verify(files, settings["listKeys"], settings["codeKeys"])
        with self.assertRaises(market.Stop):
            market.verify(files, settings["listKeys"], settings["codeKeys"][1:])
        self.assertNotIn(self.sign_test(market.statement(*self.pair(files))).encode(), files["catalogue.json"])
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
        old = market.sha256(b"base 1.9.0")
        self.publish(base="1.10.0", addon="1.0.0")
        self.assertEqual((2, {"base": "1.10.0", "addon": "1.0.0"}), self.live())
        self.assertTrue((self.home / f"revisions/2/public/packages/{old}.jar").exists(), "downloads in progress can end")

    def test_prepare_checks_owners_even_after_a_drop(self):
        self.publish(base="1.0.0", cloud="1.0.0")
        self.run_market("prepare", str(self.build(base="1.0.0")), "--drop", "cloud", "--go")
        self.run_market("upload", "--go")
        self.credits["cloud"] = "River"
        self.assertRegex(self.refused("prepare", str(self.build(base="1.0.0", cloud="2.0.0"))), "cloud.*Sky.*River")
        self.credits["base"] = "Sky"
        self.assertRegex(self.refused("prepare", str(self.build(base="2.0.0"))), "base.*OpenGGF.*Sky")

    def test_a_withdrawal_is_for_good_and_needs_only_the_list_key(self):
        self.publish(base="1.0.0", addon="1.0.0", other="1.0.0")
        self.publish(base="1.1.0", addon="1.0.0", other="1.1.0")
        self.assertIn("addon needs base", self.refused("withdraw", market.sha256(b"base 1.1.0")))
        (self.home / "keys/code.cred").unlink()
        bad = market.sha256(b"other 1.1.0")
        choices = self.refused("withdraw", "other", "--go")
        self.assertIn(f"{bad}  other 1.1.0 (offered now)", choices, "an ID is never enough")
        self.assertIn(f"{market.sha256(b'other 1.0.0')}  other 1.0.0", choices)
        self.run_market("withdraw", bad, "--go")
        self.run_market("upload", "--go")
        self.assertEqual((3, {"base": "1.1.0", "addon": "1.0.0"}), self.live())
        self.assertFalse((self.home / f"revisions/3/public/packages/{bad}.jar").exists())
        self.assertIn("was withdrawn", self.refused("prepare", str(self.build(base="1.1.0", addon="1.0.0", other="1.1.0"))))
        self.run_market("rollback", "2", "--go")
        self.run_market("upload", "--go")
        self.assertEqual((4, {"base": "1.1.0", "addon": "1.0.0"}), self.live(), "a rollback can't bring it back")
        self.run_market("rollback", "1", "--go")
        self.run_market("upload", "--go")
        self.assertEqual((5, {"base": "1.0.0", "addon": "1.0.0", "other": "1.0.0"}), self.live())
        self.assertEqual([bad], json.loads((self.site / "catalogue.json").read_bytes())["revokedSha256"])

    def test_an_older_file_can_be_withdrawn_while_the_new_one_stays(self):
        self.publish(base="1.0.0")
        self.publish(base="1.1.0")
        self.publish(base="1.2.0")
        old = market.sha256(b"base 1.0.0")
        self.run_market("withdraw", old, "--go")
        self.run_market("upload", "--go")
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
        self.assertIn("Nothing to renew", self.run_market("renew", "--go"))
        self.moment += timedelta(days=57)
        self.used.clear()
        self.run_market("renew")
        self.assertEqual([], self.used, "a dry run signs nothing")
        self.run_market("renew", "--go")
        self.assertEqual({"list"}, set(self.used))
        after = json.loads((self.site / "catalogue.json").read_bytes())
        self.assertGreater(after["expires"], before["expires"])
        self.assertEqual(before | {"revision": 2, "expires": after["expires"]}, after)

    def fail_upload(self, *command, halfway=False):
        def broken(me, files, marker):
            if halfway:
                market.write(self.site / "catalogue.json", files["catalogue.json"])
            raise market.Stop("no connection")
        with mock.patch.object(market.Directory, "upload", broken):
            self.assertIn("no connection", self.refused(*command, "--go"))

    def test_a_failed_upload_is_repeated_by_a_person_and_never_by_the_timer(self):
        self.publish(base="1.0.0")
        self.run_market("prepare", str(self.build(base="1.1.0")), "--go")
        saved = (self.home / "revisions/2/public/catalogue.json").read_bytes()
        for halfway in (False, True):
            self.fail_upload("upload", halfway=halfway)
            before = self.snapshot()
            for days in (0, 57):
                self.moment += timedelta(days=days)
                self.assertIn("changes more than the date", self.refused("renew", "--go"))
                self.moment -= timedelta(days=days)
            self.assertEqual(before, self.snapshot())
        self.assertIn("waiting", self.refused("withdraw", market.sha256(b"base 1.0.0"), "--go"))
        self.run_market("upload", "--go")
        self.assertEqual(saved, (self.site / "catalogue.json").read_bytes())
        self.run_market("check")

    def test_the_timer_never_publishes_a_prepared_revision(self):
        self.publish(base="1.0.0")
        self.run_market("prepare", str(self.build(base="1.1.0")), "--go")
        self.assertIn("Nothing to renew", self.run_market("renew", "--go"))
        self.moment += timedelta(days=57)
        self.assertIn("changes more than the date", self.refused("renew", "--go"))
        self.assertEqual((1, {"base": "1.0.0"}), self.live())

    def test_the_timer_finishes_its_own_new_date(self):
        self.publish(base="1.0.0")
        self.moment += timedelta(days=57)
        self.fail_upload("renew", halfway=True)
        self.run_market("renew", "--go")
        self.assertEqual((2, {"base": "1.0.0"}), self.live())
        self.run_market("check")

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
        self.run_market("prepare", str(self.build(base="1.1.0")), "--go")
        self.run_market("discard", "--go")
        self.assertIn("Nothing is waiting", self.refused("upload", "--go"))
        self.run_market("prepare", str(self.build(base="1.1.0+fixed")), "--go")  # Nobody saw the first one.
        self.fail_upload("upload")
        self.run_market("discard", "--go")
        self.assertIn("already published", self.refused("prepare", str(self.build(base="1.1.0+again"))))
        self.publish(base="1.2.0")
        self.assertEqual((4, {"base": "1.2.0"}), self.live())
        self.assertIn("earlier revision: 1", self.refused("rollback", "3"))

    def test_a_withdrawal_which_may_have_been_seen_is_not_given_up(self):
        self.publish(base="1.0.0")
        self.publish(base="1.1.0")
        self.run_market("withdraw", market.sha256(b"base 1.0.0"), "--go")
        self.fail_upload("upload")
        self.assertIn("may have been seen", self.refused("discard", "--go"))
        self.run_market("upload", "--go")

    def test_the_first_list_never_replaces_another_one(self):
        self.run_market("prepare", str(self.build(base="1.0.0")), "--go")
        market.write(self.site / "catalogue.json", b"someone's")
        self.assertIn("already serves a list", self.refused("upload", "--go"))
        (self.site / "catalogue.json").unlink()
        self.fail_upload("upload", halfway=True)
        self.run_market("upload", "--go")

    def test_the_first_list_waits_for_a_clear_answer(self):
        """The reviewer's case: the site has a list, and only the first look at it times out."""
        self.run_market("prepare", str(self.build(base="1.0.0")), "--go")
        market.write(self.site / "catalogue.json", b"someone's")
        looks = []

        def slow(settings, name, limit):
            looks.append(name)
            if len(looks) == 1:
                raise market.Stop(f"{name}: timed out")
            return self.fetch(settings, name, limit)
        with mock.patch.object(market, "fetch", slow):
            self.assertIn("timed out", self.refused("upload", "--go"))
        self.assertEqual(b"someone's", (self.site / "catalogue.json").read_bytes())
        (self.site / "catalogue.json").unlink()
        market.write(self.site / "catalogue.sig", b"someone's")
        self.assertIn("already serves a list", self.refused("upload", "--go"))

    def test_only_our_own_site_can_say_it_has_no_list(self):
        settings = {"url": "", "project": "openggf-market", "account": "0" * 32}
        token = self.root / "token"
        market.write(token, b"none")
        self.patch(market, "TOKEN", token)
        answers = {"ours": market.MISSING, "changed on the way": market.MISSING + b"<script></script>", "a parked address": b"Not found"}
        for name, page in answers.items():
            def answer(*_, page=page):
                raise market.NotThere("404", page)
            with self.subTest(name), mock.patch.object(market, "fetch", answer):
                if name == "a parked address":
                    with self.assertRaisesRegex(market.Stop, "not from our own site"):
                        market.nothing_there(settings, None)
                else:
                    market.nothing_there(settings, None)

    def test_setup_leaves_a_site_without_a_list_and_can_be_repeated_until_then(self):
        self.assertEqual({"_headers", "404.html"}, {path.name for path in self.site.iterdir()})
        home, site = self.root / "second", self.root / "second-site"
        again = ["--home", str(home), "setup", "--url", "https://mods.example", "--directory", str(site), "--go"]
        with contextlib.redirect_stdout(io.StringIO()):
            with mock.patch.object(market.Directory, "upload", side_effect=market.Stop("no connection")), self.assertRaises(market.Stop):
                market.main(again)
            market.main(again)
            self.assertEqual(market.MISSING, (site / "404.html").read_bytes())
            with self.assertRaisesRegex(market.Stop, "already set up"):
                market.main(again)

    def test_setup_takes_the_addresses_which_builds_take(self):
        for line in (Path(__file__).parents[2] / "src/test/resources/mods/market-addresses.txt").read_text("utf-8").splitlines():
            verdict, kind, address, *_ = [*line.split(" ", 2), ""]
            if kind == "address" and address.endswith("/") and "://" in address:
                self.assertEqual(verdict == "good", market.address(address), address)

    def test_a_command_reads_the_settings_after_it_has_the_lock(self):
        lock = market.fcntl.flock

        def another_command_ends(file, how):
            settings = json.loads((self.home / "market.json").read_bytes())
            market.write(self.home / "market.json", market.encode(settings | {"live": 7}))
            lock(file, how)
        with mock.patch.object(market.fcntl, "flock", another_command_ends):
            opened = market.Market(self.home)
        opened.lock.close()
        self.assertEqual(7, opened.live)

    def test_nothing_private_goes_into_a_checkout(self):
        checkout = self.root / "checkout"
        (checkout / "backup").mkdir(parents=True)
        (checkout / ".git").write_text("gitdir: elsewhere")
        with self.assertRaises(market.Stop) as stopped, contextlib.redirect_stdout(io.StringIO()):
            market.main(["--home", str(checkout / "market"), "setup", "--url", "https://mods.example", "--directory", "x"])
        self.assertIn("Git checkout", str(stopped.exception))
        self.assertIn("Git checkout", self.refused("spare", "list", "--backup", str(checkout / "backup"), "--go"))

    def test_the_printed_settings_are_what_a_build_accepts(self):
        from marketplace import settings
        text = self.run_market("check", "--pins").partition("\n\n")[2]
        self.assertTrue(settings.parse(text)["open"])

    def test_the_host_checks_the_sandbox_output_against_its_inputs(self):
        self.patch(sys, "path", [str(Path(__file__).parent / "marketplace"), *sys.path])
        import build
        output = self.build(base="1.0.0", cloud="1.0.0")
        for name in ("base", "cloud"):
            (self.root / (name + ".jar")).write_bytes(f"{name} 1.0.0".encode())
            (self.root / (name + ".png")).write_bytes(name.encode())

        def check():
            build.check_output(output, self.root, self.root, {"base", "cloud"})

        check()
        extra = output / "feed/packages/extra.jar"
        extra.touch()
        with self.assertRaisesRegex(SystemExit, "extra"):
            check()
        extra.unlink()
        cover = output / f"feed/previews/{market.sha256(b'cloud')}.png"
        cover.write_bytes(b"changed")
        with self.assertRaisesRegex(SystemExit, "cloud.png"):
            check()
        cover.write_bytes(b"cloud")
        (self.root / "base.jar").write_bytes(b"different input")
        with self.assertRaisesRegex(SystemExit, "base.jar"):
            check()

    def test_creator_sandbox_mounts_only_the_inputs_and_has_no_network(self):
        self.patch(sys, "path", [str(Path(__file__).parent / "marketplace"), *sys.path])
        import build
        self.patch(build, "OUTPUT", self.root)
        self.patch(build, "MARKET_HOME", self.home)
        self.patch(build, "TOKEN", self.root / "config/openggf/token")
        for private in (self.home, build.TOKEN.parent, build.TOKEN.parent.parent):
            with self.assertRaisesRegex(SystemExit, "credentials"):
                build.isolated(["true"], [], [(private, "/keys")])
        with mock.patch.object(build.shutil, "which", return_value=None), self.assertRaisesRegex(SystemExit, "bubblewrap"):
            build.isolated(["true"], [], [])
        try:
            subprocess.run(["bwrap", "--unshare-all", "--ro-bind", "/usr", "/usr", "--ro-bind", "/lib", "/lib",
                            "--ro-bind-try", "/lib64", "/lib64", "/usr/bin/true"], check=True, capture_output=True)
        except (FileNotFoundError, subprocess.CalledProcessError) as error:
            self.skipTest(f"Bubblewrap cannot run here: {getattr(error, 'stderr', error)}")
        probe = f"""
import os
from pathlib import Path
assert Path('/input').read_text() == 'read only'
assert not Path({str(self.home)!r}).exists()
assert not os.access('/input', os.W_OK)
assert Path('/proc/self/ns/net').readlink() != Path('{os.readlink("/proc/self/ns/net")}')
assert all('lo:' in line for line in Path('/proc/net/dev').read_text().splitlines()[2:])
Path('/out/result').touch()
"""
        source = self.root / "input"
        source.write_text("read only")
        build.isolated(["/usr/bin/python3", "-c", probe], [(source, "/input")], [(self.backup, "/out")])
        self.assertTrue((self.backup / "result").exists())

    def test_only_our_pinned_creator_build_and_cover_enter_packaging(self):
        self.patch(sys, "path", [str(Path(__file__).parent / "marketplace"), *sys.path])
        import build
        _, data = build.settings()
        creator = {"id": "cloud-jump", "credit": "Sky", "kind": "CHALLENGE", "version": "1.0.0",
                   "sha256": market.sha256(b"ours"), "coverSha256": market.sha256(b"picture")}
        folder = self.root / "cloud-jump"
        folder.mkdir()
        (folder / "submitted.jar").write_bytes(b"theirs")
        (folder / "cover.png").write_bytes(b"picture")
        owners = json.loads((build.HERE / "owners.json").read_bytes())
        owners.update({"retired": "OpenGGF", "cloud-jump": "Sky"})
        (self.root / "owners.json").write_bytes(market.encode(owners))
        approvals = self.root / "creators.json"
        with mock.patch.object(build, "HERE", self.root):
            for reserved in [*data["mods"], *data["builtIn"], *data["heldBack"], *market.GAME_ONLY, "../other"]:
                approvals.write_bytes(market.encode([dict(creator, id=reserved)]))
                with self.assertRaisesRegex(SystemExit, "creator ID"):
                    build.creators(data)
            for changed in (dict(creator, id="retired"), dict(creator, credit="River"), dict(creator, id="unclaimed")):
                approvals.write_bytes(market.encode([changed]))
                with self.assertRaisesRegex(SystemExit, "permanent owner"):
                    build.creators(data)
            for bad in [[creator, creator], [dict(creator, notes="private")]]:
                approvals.write_bytes(market.encode(bad))
                with self.assertRaises(SystemExit):
                    build.creators(data)
            approvals.write_bytes(market.encode([creator]))
            approved = build.creators(data)

        def stage():
            work = Path(tempfile.mkdtemp(dir=self.root))
            return build.stage_creators(approved, self.root, work, work)

        with self.assertRaisesRegex(SystemExit, "built.jar"):
            stage()
        (folder / "built.jar").symlink_to(folder / "submitted.jar")
        with self.assertRaisesRegex(SystemExit, "regular built.jar"):
            stage()
        (folder / "built.jar").unlink()
        (folder / "built.jar").write_bytes(b"theirs")
        with self.assertRaisesRegex(SystemExit, "SHA-256"):
            stage()
        (folder / "built.jar").write_bytes(b"ours")
        staged = stage()
        (folder / "built.jar").write_bytes(b"changed")
        self.assertEqual(b"ours", staged["cloud-jump"].read_bytes())
        (folder / "built.jar").write_bytes(b"ours")
        (folder / "cover.png").write_bytes(b"another")
        with self.assertRaisesRegex(SystemExit, "cover.png"):
            stage()

    def test_creator_may_be_absent_or_newer_but_unknown_ids_are_refused(self):
        self.patch(sys, "path", [str(Path(__file__).parent / "marketplace"), *sys.path])
        import offline
        pins = offline.settings.parse(self.run_market("check", "--pins").partition("\n\n")[2])
        approved = {"cloud": {"version": "1.0.0", "credit": "Sky"}}
        self.patch(offline.market, "fetch", self.fetch)
        self.patch(offline, "inventory", lambda: {"base": ("1.0.0", set())})
        self.patch(offline, "creators", lambda: approved)

        def check(engine="0.8.1"):
            offline.check(offline.collect(pins), pins, engine)

        self.publish(base="1.0.0")
        check()
        self.publish(base="1.0.0", cloud="2.0.0")
        check()  # Older checkout with this ID, newer signed version.
        with self.assertRaisesRegex(offline.market.Stop, "cloud needs OpenGGF 0.8.1"):
            check("0.8.0")
        with mock.patch.dict(approved["cloud"], credit="River"), self.assertRaisesRegex(offline.market.Stop, "owner"):
            check()
        with mock.patch.dict(approved["cloud"], version="3.0.0"), self.assertRaisesRegex(offline.market.Stop, "cloud 2.0.0"):
            check()
        with mock.patch.dict(approved["cloud"], unavailable={"android": "Keyboard"}), self.assertRaisesRegex(
                offline.market.Stop, "where it runs"):
            check()
        with mock.patch.object(offline, "creators", lambda: {}), self.assertRaisesRegex(offline.market.Stop, "cloud"):
            check()
        self.run_market("prepare", str(self.build(base="1.0.0")), "--drop", "cloud", "--go")
        self.run_market("upload", "--go")
        check()
        self.publish(base="1.0.0", cloud="2.0.0")
        self.run_market("withdraw", market.sha256(b"cloud 2.0.0"), "--go")
        self.run_market("upload", "--go")
        check()
        self.publish(base="1.0.0", unknown="1.0.0")
        with self.assertRaisesRegex(offline.market.Stop, "unknown"):
            check()

    def test_the_offline_file_is_the_whole_verified_list(self):
        self.publish(base="1.0.0", addon="1.0.0")
        self.publish(base="1.1.0", addon="1.0.0")
        offline = importlib.util.module_from_spec(importlib.util.spec_from_file_location(
            "marketplace_offline", Path(__file__).parent / "marketplace/offline.py"))
        offline.__spec__.loader.exec_module(offline)
        pins = offline.settings.parse(self.run_market("check", "--pins").partition("\n\n")[2])
        output = self.root / "OpenGGF-mods.zip"
        with mock.patch.object(offline.market, "fetch", self.fetch), mock.patch.object(offline.market, "now", lambda: self.moment), \
                mock.patch.object(offline.settings, "load", lambda: {"open": False}), \
                mock.patch.object(offline, "inventory", lambda: {"base": ("1.1.0", set()), "addon": ("1.0.0", set())}), \
                contextlib.redirect_stdout(io.StringIO()):
            offline.main(["--output", str(output)])
            self.assertFalse(output.exists(), "a closed marketplace makes nothing")
            offline.settings.load = lambda: pins
            offline.main(["--output", str(output)])
            with zipfile.ZipFile(output) as archive:
                names = set(archive.namelist())
                self.assertEqual((self.site / "catalogue.json").read_bytes(), archive.read("catalogue.json"))
            offline.main(["--check", str(output), "--engine", "0.8.0"])
            with self.assertRaises(offline.market.Stop):
                offline.main(["--check", str(output), "--engine", "0.7.9"])
            digests = [market.sha256(data) for data in (b"base 1.1.0", b"addon 1.0.0")]
            covers = [market.sha256(data) for data in (b"base", b"addon")]
            self.assertEqual({"catalogue.json", "catalogue.sig", *(f"packages/{each}.jar" for each in digests),
                              *(f"previews/{each}.png" for each in covers)}, names)
            (self.site / f"packages/{digests[0]}.jar").write_bytes(b"other")
            with self.assertRaises(offline.market.Stop):
                offline.main(["--output", str(self.root / "bad.zip")])
            self.assertFalse((self.root / "bad.zip").exists())

    def test_changing_the_list_key_keeps_every_revision_and_withdrawal(self):
        self.publish(base="1.0.0")
        self.publish(base="1.1.0")
        old = market.sha256(b"base 1.0.0")
        self.run_market("withdraw", old, "--go")
        self.run_market("upload", "--go")
        self.run_market("use-key", str(self.backup / "openggf-market-list-spare.pem"), "--go")
        self.run_market("renew", "--now", "--go")
        self.assertEqual((4, {"base": "1.1.0"}), self.live())
        more = self.root / "more"
        more.mkdir()
        before = json.loads((self.home / "market.json").read_bytes())["listKeys"]
        self.run_market("spare", "list", "--backup", str(more), "--go")
        now = json.loads((self.home / "market.json").read_bytes())["listKeys"]
        self.assertEqual((before, 3), (now[:2], len(now)))
        self.publish(base="1.2.0")
        files = {path.relative_to(self.site).as_posix(): path.read_bytes() for path in self.site.rglob("*") if path.is_file()}
        self.assertTrue(market.signed(before[1:], files["catalogue.json"], files["catalogue.sig"]))
        self.assertFalse(market.signed(before[:1], files["catalogue.json"], files["catalogue.sig"]))
        self.assertEqual([old], self.index()["revokedSha256"])
        self.run_market("check")

    def test_changes_made_elsewhere_stop_everything(self):
        self.publish(base="1.0.0")
        self.run_market("prepare", str(self.build(base="1.1.0")), "--go")
        live = self.site / "catalogue.json"
        good = live.read_bytes()
        live.write_bytes(good + b" ")
        self.assertIn("is not what revision 1 holds", self.refused("upload", "--go"))
        self.run_market("restore")
        self.assertEqual(good + b" ", live.read_bytes(), "only with --go")
        self.run_market("restore", "--go")
        self.assertEqual(good, live.read_bytes())
        saved = self.home / "revisions/2/public/404.html"
        saved.write_bytes(b"changed")
        self.assertIn("was changed", self.refused("upload", "--go"))

    def test_the_backup_puts_the_spare_in_service(self):
        self.publish(base="1.0.0")
        (self.home / "keys/code.cred").unlink()
        self.run_market("use-key", str(self.backup / "openggf-market-code-spare.pem"), "--go")
        self.publish(base="1.1.0")
        self.assertEqual((2, {"base": "1.1.0"}), self.live())
        self.assertIn("use spare", self.refused("keys", "--backup", str(self.backup), "--go"))


class RealAnswersTest(unittest.TestCase):
    """fetch against a real server: a 404 is the only answer which means that there is nothing."""

    def test_only_a_404_means_nothing_is_there(self):
        class Handler(BaseHTTPRequestHandler):
            def do_GET(self):
                code = int(self.path.strip("/").partition("/")[0])
                if code == 0:
                    self.wfile.write(b"not HTTP")
                    return
                self.send_response(code)
                self.send_header("Location", "/404/")
                self.end_headers()
                self.wfile.write(market.MISSING)

            def log_message(self, *_):
                pass
        server = HTTPServer(("127.0.0.1", 0), Handler)
        self.addCleanup(server.server_close)
        threading.Thread(target=server.serve_forever, daemon=True).start()
        self.addCleanup(server.shutdown)
        address = f"http://127.0.0.1:{server.server_port}/"
        with self.assertRaises(market.NotThere) as gone:
            market.fetch({"url": address + "404/"}, "x", 0)
        self.assertIn(market.NO_FILE, gone.exception.page)
        for url in [f"{address}{code}/" for code in (0, 302, 403, 410, 500, 522)] + ["http://127.0.0.1:1/"]:
            with self.subTest(url), self.assertRaises(market.Stop) as stopped:
                market.fetch({"url": url}, "x", 100)
            self.assertNotIsInstance(stopped.exception, market.NotThere, url)


if __name__ == "__main__":
    unittest.main()
