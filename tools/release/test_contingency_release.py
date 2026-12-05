"""Exercise the GitHub-outage release staging without contacting R2 or Codeberg."""

import hashlib
import json
import os
from pathlib import Path
import subprocess
import sys
import tarfile
import tempfile
import unittest
from unittest import mock

sys.path.insert(0, str(Path(__file__).resolve().parent))
import contingency_release  # noqa: E402


def git(repo, *args):
    return subprocess.run(["git", "-C", str(repo), *args], check=True, text=True,
                          capture_output=True).stdout.strip()


class StageTests(unittest.TestCase):
    def test_stages_files_source_checksums_and_latest(self):
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            repo = root / "repo"
            repo.mkdir()
            git(repo, "init", "-q")
            (repo / "README.md").write_text("released\n")
            git(repo, "add", "README.md")
            git(repo, "-c", "user.name=t", "-c", "user.email=t@example.invalid", "-c", "core.hooksPath=/dev/null", "-c", "commit.gpgsign=false",
                "commit", "-q", "-m", "release")
            commit = git(repo, "rev-parse", "HEAD")
            (repo / "README.md").write_text("uncommitted edit\n")
            binary = root / "OpenGGF-linux.tar.gz"
            binary.write_bytes(b"linux package")

            latest = contingency_release.stage("1.2", commit, [str(binary)], root / "out",
                                               "https://downloads.example/", date="2026-12-05T00:00:00Z",
                                               repo_root=repo)

            files = root / "out/files"
            self.assertEqual(sorted(p.name for p in files.iterdir()),
                             ["OpenGGF-1.2-source.tar.gz", "OpenGGF-linux.tar.gz", "SHA256SUMS"])
            with tarfile.open(files / "OpenGGF-1.2-source.tar.gz") as archive:
                text = archive.extractfile("OpenGGF-1.2/README.md").read()
            self.assertEqual(text, b"released\n", "the tarball is the committed tree")
            sums = (files / "SHA256SUMS").read_text().splitlines()
            self.assertIn(f"{hashlib.sha256(b'linux package').hexdigest()}  OpenGGF-linux.tar.gz", sums)
            written = json.loads((root / "out/latest.json").read_text())
            self.assertEqual(written, latest)
            self.assertEqual(written["tag"], "v1.2")
            self.assertEqual(written["files"][0]["url"],
                             "https://downloads.example/releases/1.2/OpenGGF-linux.tar.gz")
            notes = (root / "out/release-notes.md").read_text()
            self.assertIn("https://downloads.example/releases/1.2/OpenGGF-1.2-source.tar.gz", notes)
            self.assertIn("https://downloads.example/releases/1.2/SHA256SUMS", notes)

    def test_missing_file_fails(self):
        with tempfile.TemporaryDirectory() as tmp:
            with self.assertRaises(SystemExit):
                contingency_release.stage("1.2", "HEAD", [str(Path(tmp) / "absent.zip")],
                                          Path(tmp) / "out", "https://downloads.example")


class CodebergReleaseTests(unittest.TestCase):
    def run_release(self, existing_status):
        calls = []

        def request(method, url, token, payload=None):
            calls.append((method, url, token, payload))
            if method == "GET":
                return existing_status, {}
            return 201, {"html_url": "https://codeberg.example/r"}

        with tempfile.TemporaryDirectory() as tmp:
            notes = Path(tmp) / "notes.md"
            notes.write_text("notes")
            with mock.patch.dict(os.environ, {"CODEBERG_TOKEN": "secret"}):
                contingency_release.codeberg_release("v1.2", "abc", notes, api="https://cb/api/v1",
                                                     request=request)
        return calls

    def test_creates_release_for_new_tag(self):
        calls = self.run_release(404)
        self.assertEqual(calls[0][:2], ("GET", "https://cb/api/v1/repos/OpenGGF/OpenGGF/releases/tags/v1.2"))
        method, url, token, payload = calls[1]
        self.assertEqual((method, url, token), ("POST", "https://cb/api/v1/repos/OpenGGF/OpenGGF/releases", "secret"))
        self.assertEqual(payload["tag_name"], "v1.2")
        self.assertEqual(payload["target_commitish"], "abc")
        self.assertEqual(payload["body"], "notes")

    def test_existing_release_is_never_reused(self):
        with self.assertRaises(SystemExit):
            self.run_release(200)

    def test_missing_token_fails(self):
        with mock.patch.dict(os.environ, {"CODEBERG_TOKEN": ""}):
            with self.assertRaises(SystemExit):
                contingency_release.codeberg_release("v1.2", "abc", "unused")


if __name__ == "__main__":
    unittest.main()
