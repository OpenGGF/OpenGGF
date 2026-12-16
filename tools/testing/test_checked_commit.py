"""Real Git and policy controls for #230, adapted from the 2c0fd73b2c fixtures."""

import json
import os
from pathlib import Path
import shutil
import subprocess
import sys
import tempfile
import unittest


SOURCE = Path(__file__).resolve().parents[2]
AUTHOR = "OpenAI Codex GPT-6.1 <noreply@openai.com>"
SECOND = "Another Model 1.0 <other@example.invalid>"
MESSAGE = ("chore: exercise checked commit\n\n"
           "Changelog: n/a\nGuide: n/a\nKnown-Discrepancies: n/a\n"
           "S3K-Known-Discrepancies: n/a\nAgent-Docs: n/a\n"
           "Configuration-Docs: n/a\nSkills: n/a\n\n"
           f"Co-authored-by: {AUTHOR}\n")


class CheckedCommitTests(unittest.TestCase):
    def setUp(self):
        temp = tempfile.TemporaryDirectory()
        self.addCleanup(temp.cleanup)
        self.root = Path(temp.name)
        self.env = {k: v for k, v in os.environ.items() if not k.startswith("GIT_")}
        self.env.update(GIT_CONFIG_NOSYSTEM="1", GIT_CONFIG_GLOBAL=os.devnull, GIT_ALLOW_PROTOCOL="file")
        self.git("init", "-b", "feature/ai-test")
        self.git("config", "user.name", "Test")
        self.git("config", "user.email", "test@example.invalid")
        self.stage("base.txt")
        self.git("commit", "-m", "initial")
        self.before = self.git("rev-parse", "HEAD")
        shutil.copytree(SOURCE / ".githooks", self.root / ".githooks")
        disasm = self.root / "tools/disasm"
        disasm.mkdir(parents=True)
        shutil.copy2(SOURCE / "tools/disasm/disasm_citations.py", disasm)
        self.git("config", "core.hooksPath", ".githooks")
        self.stage("change.txt")

    def git(self, *args):
        return subprocess.check_output(["git", *args], cwd=self.root, env=self.env,
                                       stderr=subprocess.PIPE)

    def stage(self, path):
        file = self.root / path
        file.parent.mkdir(parents=True, exist_ok=True)
        file.write_bytes(b"test\n")
        self.git("add", "--", path)

    def invoke(self, *paths, message=MESSAGE, authors=(AUTHOR,), invoked=False, success=False):
        prepared = self.root / "message"
        prepared.write_bytes(message.encode())
        trace = self.root / "events.jsonl"
        trace.write_bytes(b"")
        command = [sys.executable, str(SOURCE / "tools/testing/checked_commit.py"),
                   "--message-file", str(prepared)]
        for author in authors:
            command.extend(["--co-author", author])
        result = subprocess.run([*command, "--", *paths], cwd=self.root, capture_output=True,
                                env=dict(self.env, GIT_TRACE2_EVENT=str(trace)))
        names = [event["name"] for event in map(json.loads, trace.read_bytes().splitlines())
                 if event["event"] == "cmd_name"]
        self.assertIn("write-tree", names, result.stderr)
        self.assertEqual(int(invoked), names.count("commit"), result.stderr)
        self.assertEqual(success, result.returncode == 0, result.stderr)
        if success:
            raw = self.git("cat-file", "commit", "HEAD")
            self.assertEqual(message.encode(), raw.split(b"\n\n", 1)[1])
        else:
            self.assertEqual(self.before, self.git("rev-parse", "HEAD"))
        return result

    def validator(self, body):
        (self.root / ".githooks/run-policy").write_text("#!/bin/sh\nset -eu\n" + body + "\n")

    def test_failing_validator_never_invokes_commit(self):
        self.validator("exit 19")
        self.assertIn(b"19", self.invoke("change.txt").stderr)

    def test_ordinary_hook_can_reject_after_preparation(self):
        hook = self.root / ".githooks/pre-commit"
        hook.write_text("#!/bin/sh\nprintf ran > hook-ran\nexit 23\n")
        hook.chmod(0o755)
        self.invoke("change.txt", invoked=True)
        self.assertEqual("ran", (self.root / "hook-ran").read_text())

    def test_policy_is_separate_from_the_final_trailers(self):
        self.invoke("change.txt", message=MESSAGE.replace("Guide: n/a\n", ""))
        self.stage("docs/guide/new.md")
        self.invoke("change.txt", "docs/guide/new.md")
        self.invoke("change.txt", "docs/guide/new.md", message=MESSAGE.replace("Guide: n/a", "Guide: updated"),
                    invoked=True, success=True)
        self.assertEqual(b"change.txt\ndocs/guide/new.md\n",
                         self.git("diff-tree", "--no-commit-id", "--name-only", "-r", "HEAD"))

    def test_coauthors_must_be_complete_contiguous_and_in_order(self):
        both = MESSAGE + f"Co-authored-by: {SECOND}\n"
        for message in (MESSAGE + "after block\n", MESSAGE.replace("\n\nCo-authored", "\nCo-authored"),
                        MESSAGE.replace(AUTHOR, SECOND), both):
            with self.subTest(message=message):
                self.invoke("change.txt", message=message)
        self.invoke("change.txt", authors=(AUTHOR, SECOND))
        self.invoke("change.txt", authors=(SECOND, AUTHOR), message=both)
        self.invoke("change.txt", authors=(AUTHOR, SECOND), message=both, invoked=True, success=True)

    def test_scope_is_literal_and_includes_both_rename_paths(self):
        for paths in (("missing",), ("change.txt", "extra"), ("change.txt", "change.txt"), ("*.txt",)):
            with self.subTest(paths=paths):
                self.invoke(*paths)
        name = "literal * space.txt"
        self.git("mv", "base.txt", name)
        self.invoke("change.txt", name)
        self.invoke("change.txt", "base.txt", name, invoked=True, success=True)

    def test_existing_policy_still_rejects_a_newline_path(self):
        self.stage("line\nbreak.txt")
        self.invoke("change.txt", "line\nbreak.txt")

    def test_validator_drift_prevents_commit(self):
        for script in ('printf changed > "$2"', "printf changed > change.txt\ngit add change.txt",
                       "git branch other\ngit symbolic-ref HEAD refs/heads/other"):
            with self.subTest(script=script):
                self.validator(script)
                self.invoke("change.txt")

    def test_validator_cannot_turn_an_ordinary_commit_into_a_merge(self):
        self.validator("git rev-parse HEAD > .git/MERGE_HEAD")
        self.invoke("change.txt")

    def test_local_diff_preferences_cannot_hide_a_staged_gitlink(self):
        self.git("config", "diff.ignoreSubmodules", "all")
        self.git("update-index", "--add", "--cacheinfo", "160000", self.before.decode().strip(), "vendor")
        self.invoke("change.txt")


if __name__ == "__main__":
    unittest.main()
