"""Offline submission boundary tests. The SDK tests cover actual JAR and PNG contents."""

import hashlib
import json
from pathlib import Path
import tempfile
import shutil
from unittest import TestCase, mock

import prepare_catalogue as catalogue


class TestPrepareCatalogue(TestCase):
    def setUp(self):
        workspace = tempfile.TemporaryDirectory()
        self.addCleanup(workspace.cleanup)
        root = Path(workspace.name)
        self.repo = root / "repo"
        self.work = root / "work"
        self.objects = root / "objects"
        self.objects.mkdir()
        self.mod = self.repo / "submissions/music-pack"
        self.mod.mkdir(parents=True)
        self.withdrawn = self.repo / "withdrawn.txt"
        self.withdrawn.touch()

    def add(self, version):
        folder = self.mod / version
        folder.mkdir()
        content = version.encode()
        digest = hashlib.sha256(content).hexdigest()
        (self.objects / (digest + ".jar")).write_bytes(content)
        (folder / "listing.json").write_text(json.dumps({"version": version, "sha256": digest,
                                                         "baseGame": "s2", "kind": "MUSIC"}))
        (folder / "source.txt").write_text(f"https://github.com/owner/test/releases/download/v{version}/test.jar\n")
        return digest

    def prepare(self):
        return catalogue.prepare(self.repo, self.work, self.objects)

    def test_retains_only_the_newest_two_in_numeric_order(self):
        old = self.add("1.9.0")
        new = self.add("1.10.0")
        (current, previous), _ = self.prepare()
        self.assertEqual([new + ".jar"], [f.name for f in (current / "input").iterdir()])
        self.assertEqual([old + ".jar"], [f.name for f in (previous / "input").iterdir()])
        self.assertFalse((current / "listings/music-pack/source.txt").exists())
        self.work = self.work.with_name("too-many")
        self.add("2.0.0")
        with self.assertRaisesRegex(ValueError, "Too many"):
            self.prepare()

    def test_withdrawn_digest_is_rejected_before_a_transfer(self):
        self.withdrawn.write_text(self.add("1.0.0") + "\n")
        with mock.patch.object(catalogue, "package", side_effect=AssertionError("must not fetch")):
            with self.assertRaisesRegex(ValueError, "withdrawn"):
                self.prepare()

    def test_no_substitution_between_reviews_and_public_assets(self):
        digest = self.add("1.0.0")
        (self.objects / (digest + ".jar")).write_bytes(b"edited after review")
        with self.assertRaisesRegex(ValueError, "bytes changed"):
            self.prepare()
        self.work = self.work.with_name("mismatched")
        (self.mod / "1.0.0").rename(self.mod / "1.1.0")
        with self.assertRaisesRegex(ValueError, "version mismatch"):
            self.prepare()

    def test_only_direct_release_assets_and_their_bounded_redirects_are_fetched(self):
        for url in ("file:///tmp/pack.jar", "https://github.com/a/b/releases/download/../x.jar",
                    "https://github.com@example.org/a/b/releases/download/v1/x.jar",
                    "https://github.com/a/b/releases/download/v1/x.jar?token=private"):
            with self.subTest(url=url), self.assertRaisesRegex(ValueError, "direct GitHub"):
                with catalogue.package(url, "a" * 64, self.objects):
                    self.fail()
        handler = catalogue.AssetRedirect()
        for url in ("http://release-assets.githubusercontent.com/a", "https://example.org/a",
                    "https://release-assets.githubusercontent.com@example.org/a"):
            with self.subTest(url=url), self.assertRaisesRegex(ValueError, "redirect"):
                handler.redirect_request(None, None, 302, None, None, url)

    def test_oversize_and_unexpected_files_fail_before_staging(self):
        self.add("1.0.0")
        (self.mod / "1.0.0/extra.jar").touch()
        with self.assertRaisesRegex(ValueError, "Unexpected"):
            self.prepare()
        self.work = self.work.with_name("oversize")
        (self.mod / "1.0.0/extra.jar").unlink()
        with mock.patch.object(catalogue, "MAX_PACKAGE", 4):
            with self.assertRaisesRegex(ValueError, "Oversized"):
                self.prepare()

    def test_pr_cannot_silently_replace_a_version_or_drop_a_withdrawal(self):
        digest = self.add("1.0.0")
        self.withdrawn.write_text("a" * 64 + "\n")
        baseline = self.repo.with_name("approved")
        shutil.copytree(self.repo, baseline)
        self.add("1.1.0")
        catalogue.check_history(self.repo, baseline)
        self.withdrawn.write_text("")
        with self.assertRaisesRegex(ValueError, "earlier withdrawals"):
            catalogue.check_history(self.repo, baseline)
        self.withdrawn.write_text("a" * 64 + "\n")
        review = self.mod / "1.0.0/listing.json"
        review.write_text(review.read_text().replace(digest, "b" * 64))
        with self.assertRaisesRegex(ValueError, "new version"):
            catalogue.check_history(self.repo, baseline)

    def test_new_versions_keep_the_approved_game_and_kind_even_if_prior_version_is_removed(self):
        self.add("1.0.0")
        baseline = self.repo.with_name("approved")
        shutil.copytree(self.repo, baseline)
        self.add("2.0.0")
        review = self.mod / "2.0.0/listing.json"
        data = json.loads(review.read_text())
        for key, value in (("kind", "CAMPAIGN"), ("baseGame", "s1")):
            with self.subTest(change=key):
                review.write_text(json.dumps({**data, key: value}))
                self.work = self.work.with_name("work-" + key)
                with self.assertRaisesRegex(ValueError, "new ID"):
                    self.prepare()
        shutil.rmtree(self.mod / "1.0.0")
        with self.assertRaisesRegex(ValueError, "new ID"):
            catalogue.check_history(self.repo, baseline)

    def test_last_withdrawal_reserves_identity_across_a_gap_in_publication(self):
        digest = self.add("1.0.0")
        approved = self.repo.with_name("approved")
        shutil.copytree(self.repo, approved)
        self.withdrawn.write_text(digest + "\n")
        shutil.rmtree(self.mod)
        with self.assertRaisesRegex(ValueError, "retired.json"):
            catalogue.check_history(self.repo, approved)

        unknown = self.repo.with_name("unpublished")
        shutil.copytree(self.repo, unknown)
        self.mod.mkdir()
        marker = self.mod / "retired.json"
        marker.write_text('{"baseGame":"s2","kind":"MUSIC"}')
        with self.assertRaisesRegex(ValueError, "previously approved"):
            catalogue.check_history(self.repo, unknown)
        catalogue.check_history(self.repo, approved)
        (current, previous), _ = self.prepare()
        for root in (current, previous):
            self.assertEqual([], list((root / "listings").iterdir()))
            self.assertEqual([], list((root / "input").iterdir()))

        retired = self.repo.with_name("retired")
        shutil.copytree(self.repo, retired)
        marker.unlink()
        self.add("2.0.0")
        catalogue.check_history(self.repo, retired)
        review = self.mod / "2.0.0/listing.json"
        review.write_text(review.read_text().replace("MUSIC", "RESKIN"))
        with self.assertRaisesRegex(ValueError, "new ID"):
            catalogue.check_history(self.repo, retired)
