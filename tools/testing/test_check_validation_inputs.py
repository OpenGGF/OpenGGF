"""Private Git graphs and synthetic Maven outputs. No builds or live refs."""
import json
import os
from pathlib import Path
import shutil
import subprocess
import sys
import tempfile
import unittest
from xml.etree import ElementTree as ET


SCRIPT = Path(__file__).with_name("check_validation_inputs.py").resolve()
ENV = {key: value for key, value in os.environ.items()
       if not key.startswith(("GIT_", "SONIC_")) and key not in
       ("MAVEN_ARGS", "MAVEN_OPTS", "JAVA_TOOL_OPTIONS", "JDK_JAVA_OPTIONS", "_JAVA_OPTIONS")}
ENV.update(GIT_CONFIG_NOSYSTEM="1", GIT_CONFIG_GLOBAL=os.devnull, GIT_ALLOW_PROTOCOL="file")


def git(root, *args):
    return subprocess.check_output(
        ["git", "-c", "core.hooksPath=/dev/null", "-c", "user.name=Control",
         "-c", "user.email=control@example.invalid", *args], cwd=root, env=ENV, text=True).strip()


def commit(root, *parents):
    git(root, "add", ".")
    args = [part for parent in parents for part in ("-p", parent)]
    oid = git(root, "commit-tree", git(root, "write-tree"), *args, "-m", "control")
    git(root, "update-ref", "HEAD", oid)
    return oid


def write(path, text):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(text, encoding="utf-8")


class ValidationInputs(unittest.TestCase):
    def setUp(self):
        temp = tempfile.TemporaryDirectory()
        self.addCleanup(temp.cleanup)
        self.root = Path(temp.name).resolve()
        self.a, self.b = self.root / "tested", self.root / "candidate"
        self.a.mkdir()
        git(self.a, "init", "-q", "--object-format=sha1")
        for name in ("pom.xml", ".mvn/maven.config", "src/main/Game.java", "src/test/TestPlay.java",
                     "racing/time-attack/src/Stage.java", "racing/server/src/Server.java",
                     "bossrush/boss-rush/src/Arena.java", "LICENSE", "LICENSES/COPYING",
                     "NOTICE.md", "CREDITS.md"):
            write(self.a / name, name)
        write(self.a / ".gitignore", "/target/\n*.ignored\n")
        self.base = commit(self.a)
        write(self.a / "src/main/Game.java", "feature")
        self.head = self.current = commit(self.a, self.base)
        self.log = self.root / "maven.log"
        self.marker = self.root / "before.json"
        self.jars = [self.root / "one.jar", self.root / "two.jar"]
        for jar in self.jars:
            write(jar, jar.name)
        self.cp = os.pathsep.join(map(str, self.jars))
        write(self.a / "target/validation.cp", self.cp)
        write(self.a / "target/validation.env", "JDK 25, Maven 3, surfaceless EGL, no ROMs")
        write(self.a / "target/generated-resources/i18n/catalogs.list", "en")
        write(self.a / "src/test/local.ignored", "input")
        write(self.a / "target/fixture.bin", "external selection")
        self.argv = ["python3", "tools/testing/maven_queue.py", "--no-roms", "-Dmse=off",
                     "-Dtest=TestPlay", "-Dliteral=$(touch MUST_NOT_EXIST)", "test"]

    def invoke(self, mode, expected=None, coverage="TestPlay"):
        cmd = [sys.executable, "-B", str(SCRIPT), mode, "--tested", str(self.a),
               "--head", self.head, "--base", self.base, "--commit", self.current,
               "--coverage", coverage, "--input", "target/fixture.bin", "--log", str(self.log)]
        if mode == "compare":
            cmd.extend(["--candidate", str(self.b), "--before", str(self.marker)])
        result = subprocess.run([*cmd, "--", *self.argv], text=True,
                                capture_output=True, cwd=self.root, env=ENV)
        self.assertFalse((self.root / "MUST_NOT_EXIST").exists())
        self.assertNotIn("Dliteral", result.stdout)
        if expected:
            self.assertEqual(1, result.returncode, result.stdout + result.stderr)
            self.assertIn(expected, result.stderr)
            self.assertIn("rerun", result.stderr)
        else:
            self.assertEqual(0, result.returncode, result.stderr)
            return json.loads(result.stdout)

    def prepare(self):
        write(self.marker, json.dumps(self.invoke("before")))
        for key in ("classes/Play.class", "test-classes/TestPlay.class"):
            write(self.a / "target" / key, "compiled")
        self.version(self.a)
        shutil.copytree(self.a, self.b)
        write(self.log, "[INFO] Tests run: 1, Failures: 0, Errors: 0, Skipped: 0\n"
                        "[INFO] BUILD SUCCESS\n[INFO] Finished at: 2026-12-15\n")
        self.report = self.a / "target/surefire-reports/TEST-TestPlay.xml"
        suite = ET.Element("testsuite", tests="1", errors="0", failures="0", skipped="0")
        cp = [self.a / "target/test-classes", self.a / "target/classes", *self.jars]
        ET.SubElement(ET.SubElement(suite, "properties"), "property",
                      name="java.class.path", value=os.pathsep.join(map(str, cp)))
        ET.SubElement(suite, "testcase", classname="TestPlay", name="plays")
        write(self.report, ET.tostring(suite, encoding="unicode"))

    def version(self, tree):
        write(tree / "target/classes/version.properties",
              f"app.commit={self.current[:9]}\napp.dirty=false\n")

    def test_equivalent_merge_in_another_checkout(self):
        self.current = commit(self.a, self.base, self.head)
        self.prepare()
        result = self.invoke("compare")
        self.assertEqual("matching_inputs_only", result["status"])
        self.assertEqual([self.base, self.head], result["inputs"]["parents"])
        self.assertEqual((1, 0), (result["tests"], result["skipped"]))
        self.assertEqual(self.current, result["inputs"]["commit"])

    def test_local_head_cannot_cover_a_merge_with_a_new_base_test(self):
        self.prepare()
        write(self.b / "src/test/TestNewBase.java", "new base test")
        self.base = commit(self.b, self.base)
        self.current = commit(self.b, self.base, self.head)
        self.version(self.b)
        self.invoke("compare", "candidate inputs changed: base, commit, parents, short, src, tree")
        self.base, self.head = self.head, self.base
        self.invoke("compare", "wrong merge parents")

    def test_tree_alone_cannot_cover_a_different_filtered_build_identity(self):
        self.prepare()
        self.current = commit(self.b, self.base, self.head)
        self.version(self.b)
        self.invoke("compare", "candidate inputs changed: commit")

    def test_edits_during_compile_with_restored_mtime(self):
        self.prepare()
        source = self.a / "src/main/Game.java"
        old = source.stat()
        write(source, "changed")
        os.utime(source, ns=(old.st_atime_ns, old.st_mtime_ns))
        self.invoke("compare", "dirty checkout")
        write(source, "feature")
        os.utime(source, ns=(old.st_atime_ns, old.st_mtime_ns))
        self.invoke("compare", "touched during compilation")

    def test_ignored_fixtures_generated_inputs_and_compiled_bytes(self):
        self.prepare()
        for path, error in (("src/test/local.ignored", "src"),
                            ("target/generated-resources/i18n/catalogs.list", "generated"),
                            ("target/fixture.bin", "extra"),
                            ("target/classes/Play.class", "compiled artifacts differ"),
                            ("target/validation.env", "environment")):
            with self.subTest(path=path):
                target = self.b / path
                prior = target.read_bytes()
                write(target, "changed")
                self.invoke("compare", error)
                target.write_bytes(prior)
        write(self.b / "src/test/TestUntracked.java", "extra")
        self.invoke("compare", "dirty checkout")

    def test_recompiling_after_surefire_cannot_substitute_an_untested_class(self):
        self.prepare()
        # A second compile updates both trees after the run, without touching sources.
        # Equal output bytes alone would let the later classes stand in for the tested ones.
        for tree in (self.a, self.b):
            path = tree / "target/classes/Play.class"
            write(path, "recompiled")
            newer = self.report.stat().st_mtime_ns + 2_000_000_000
            os.utime(path, ns=(newer, newer))
        self.invoke("compare", "compiled output changed after Surefire")

    def test_distinct_report_failures_override_a_clean_summary(self):
        self.prepare()
        suite = ET.parse(self.report).getroot()
        suite.set("errors", "1")
        write(self.report, ET.tostring(suite, encoding="unicode"))
        self.invoke("compare", "inconsistent Surefire totals")

    def test_changed_command_coverage_dependency_contents_and_order(self):
        self.prepare()
        self.argv.append("-Pguards")
        self.invoke("compare", "command")
        self.argv.pop()
        self.invoke("compare", "coverage", coverage="main")
        write(self.b / "target/validation.cp", os.pathsep.join(map(str, reversed(self.jars))))
        self.invoke("compare", "dependencies")
        write(self.jars[0], "replaced")
        self.invoke("compare", "dependencies")

    def test_missing_or_contradictory_evidence(self):
        self.prepare()
        report = self.report.read_text()
        write(self.report, report.replace("TestPlay", "TestUnrelated"))
        self.invoke("compare", "missing focused selection TestPlay")
        write(self.report, report.replace("one.jar", "other.jar"))
        self.invoke("compare", "Surefire classpath differs")
        self.report.unlink()
        self.invoke("compare", "Surefire inventory")
        write(self.log, "unfinished")
        self.invoke("compare", "successful Maven")
        write(self.marker, "{}")
        self.invoke("compare", "started_ns")

    def test_surefire_separator_after_last_jar_is_not_an_extra_dependency(self):
        self.prepare()
        report = self.report.read_text()
        write(self.report, report.replace(self.cp, self.cp + os.pathsep))
        self.invoke("compare")
        for cp in (self.cp + os.pathsep * 2, self.cp.replace(os.pathsep, os.pathsep * 2)):
            with self.subTest(cp=cp):
                write(self.report, report.replace(self.cp, cp))
                self.invoke("compare", "Surefire classpath differs")

    def test_duplicate_or_conflicting_reported_classpaths(self):
        self.prepare()
        original = self.report.read_text()
        for name in ("java.class.path", "surefire.test.class.path"):
            with self.subTest(name=name):
                suite = ET.fromstring(original)
                ET.SubElement(suite.find("properties"), "property", name=name, value="wrong.jar")
                write(self.report, ET.tostring(suite, encoding="unicode"))
                self.invoke("compare", "Surefire classpath")

    def test_ignored_build_helper_and_compiler_inputs(self):
        self.prepare()
        for directory in ("racing/server/src", "racing/time-attack/src",
                          "bossrush/boss-rush/src", "LICENSES", "target/compiler-processors"):
            with self.subTest(directory=directory):
                hidden = self.b / directory / "extra.ignored"
                write(hidden, "invisible to git")
                self.assertEqual("", git(self.b, "status", "--porcelain"))
                self.invoke("compare", "candidate inputs changed")
                hidden.unlink()

    def test_refuse_stale_classes_before_compilation(self):
        write(self.a / "target/classes/Old.class", "old")
        self.invoke("before", "uncompiled")

    def test_local_preferences_cannot_hide_dirty_submodule_inputs(self):
        remote = self.root / "local-source"
        remote.mkdir()
        git(remote, "init", "-q", "--object-format=sha1")
        write(remote / "asset", "original")
        commit(remote)
        git(self.a, "submodule", "add", "-q", remote.as_uri(), "vendor")
        self.head = self.current = commit(self.a, self.head)
        git(self.a, "config", "submodule.vendor.ignore", "all")
        write(self.a / "vendor/asset", "dirty")
        self.assertEqual("", git(self.a, "status", "--porcelain"))
        self.invoke("before", "dirty checkout")

    def test_suite_and_generated_input_changed_during_run(self):
        self.argv[3:] = ["--suite", "main"]
        write(self.marker, json.dumps(self.invoke("before", coverage="main")))
        write(self.a / "target/generated-resources/i18n/catalogs.list", "changed")
        self.invoke("compare", "generated", coverage="main")


if __name__ == "__main__":
    unittest.main()
