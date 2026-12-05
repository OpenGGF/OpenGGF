"""Run with python3 -m unittest discover -s tools/android."""

import os
from pathlib import Path
import shutil
import struct
import subprocess
import tempfile
import unittest
from zipfile import ZipFile

from check_portability import compare_exceptions, dex_references, shader_failures
from common import HERE, java_source, jdk, tool
from package_engine import (JACKSON_DATABIND_METADATA, merge,
                            require_jackson_record_accessor_version, runtime_jars)


class PackagingTest(unittest.TestCase):
    def test_runtime_filter_and_resources(self):
        with tempfile.TemporaryDirectory() as directory:
            work = Path(directory)
            classes = work / "classes"
            classes.mkdir()
            (classes / "engine.properties").write_text("engine=true")
            library = work / "runtime-1.jar"
            with ZipFile(library, "w") as archive:
                archive.writestr("META-INF/services/example.Plugin", "example.First\n")
                archive.writestr("library.properties", "library=true")
                archive.writestr("META-INF/services/com.sun.source.util.Plugin", "example.DesktopCompiler\n")
                archive.writestr("META-INF/services/jdk.javadoc.doclet.Taglet", "example.Taglet\n")
                archive.writestr("com/ibm/icu/dev/tool/docs/Taglet.class", b"desktop")
            another = work / "another.jar"
            with ZipFile(another, "w") as archive:
                archive.writestr("META-INF/services/example.Plugin", "# comment\nexample.Second\nexample.First\n")
            classpath = os.pathsep.join(map(str, [library, work / "lwjgl-1.jar", work / "junit-api-1.jar", another]))
            merge(classes, runtime_jars(classpath), work / "merged.jar")
            with ZipFile(work / "merged.jar") as archive:
                self.assertEqual(set(archive.namelist()), {
                    "engine.properties", "library.properties", "META-INF/services/example.Plugin"})
                self.assertEqual(archive.read("META-INF/services/example.Plugin"),
                                 b"example.First\nexample.Second\n")

    def test_jackson_record_accessor_rejects_a_different_databind_version(self):
        with tempfile.TemporaryDirectory() as directory:
            jar = Path(directory) / "jackson-databind-2.22.4.jar"
            with ZipFile(jar, "w") as archive:
                archive.writestr(JACKSON_DATABIND_METADATA, "version=2.22.4\n")
            require_jackson_record_accessor_version([jar])
            with ZipFile(jar, "w") as archive:
                archive.writestr(JACKSON_DATABIND_METADATA, "version=2.23.0\n")
            with self.assertRaisesRegex(SystemExit, r"jackson-databind 2\.22\.4.*found: 2\.23\.0"):
                require_jackson_record_accessor_version([jar])

    def test_rewrites_and_excluded_dependency_closure(self):
        with tempfile.TemporaryDirectory() as directory:
            work = Path(directory)
            classes = work / "classes"
            helper = work / "helper"
            needed = work / "Needed.java"
            needed.write_text("package com.openggf.tools; public class Needed {} class Unused {}")
            link = work / "Link.java"
            link.write_text("class Link { com.openggf.tools.Needed needed; }")
            subprocess.run([jdk("javac"), "-d", str(classes), str(HERE / "RewriteFixture.java"),
                            str(needed), str(link)], check=True)
            subprocess.run([jdk("javac"), "--release", "17", "-d", str(helper),
                            str(HERE / "AndroidCompat.java")], check=True)
            merge(classes, [], work / "input.jar")
            output = work / "rewritten.jar"
            java_source("Rewrite.java", [tool("asm.jar")], work / "input.jar", helper, output)
            with ZipFile(output) as archive:
                self.assertIn("com/openggf/tools/Needed.class", archive.namelist())
                self.assertNotIn("com/openggf/tools/Unused.class", archive.namelist())
                fixture = archive.read("RewriteFixture.class")
                self.assertIn(b"com/openggf/platform/android/AndroidCompat", fixture)
                self.assertIn(b"$openggfAndroid$", fixture)
            bytecode = subprocess.check_output(
                [jdk("javap"), "-p", "-c", "-classpath", str(output), "RewriteFixture"], text=True)
            for method in ("getFirst", "getLast", "addFirst", "addLast", "removeFirst", "removeLast",
                           "reversed", "isEmpty", "readString", "writeString", "position",
                           "mark", "reset", "flip", "clear", "limit", "rewind", "clamp"):
                self.assertIn(f"AndroidCompat.{method}:", bytecode)
            for call in ("java/nio/file/Files.readString", "java/nio/file/Files.writeString",
                         "java/util/List.getFirst", "java/util/ArrayList.removeFirst"):
                self.assertNotIn(call, bytecode)
            self.assertNotIn("EngineList.getFirst:", bytecode)
            self.assertNotIn("EngineList.reversed:", bytecode)
            self.assertNotIn("EngineDeque.reversed:", bytecode)
            self.assertIn("OverrideList.getFirst:", bytecode)
            subprocess.run([jdk("java"), "-cp", str(output), "RewriteFixture", str(work / "content")], check=True)


    def test_api29_rewrites_match_jdk(self):
        with tempfile.TemporaryDirectory() as directory:
            work = Path(directory)
            classes = work / "classes"
            helper = work / "helper"
            subprocess.run([jdk("javac"), "-d", str(classes), str(HERE / "Api29RewriteFixture.java")], check=True)
            subprocess.run([jdk("javac"), "--release", "17", "-d", str(helper),
                            str(HERE / "AndroidCompat.java")], check=True)
            merge(classes, [], work / "input.jar")
            output = work / "rewritten.jar"
            java_source("Rewrite.java", [tool("asm.jar")], work / "input.jar", helper, output)

            def run(path):
                return subprocess.check_output([jdk("java"), "-Xverify:all", "-cp", str(path),
                                                "Api29RewriteFixture"], text=True)

            self.assertEqual(run(classes), run(output))
            bytecode = subprocess.check_output(
                [jdk("javap"), "-p", "-c", "-v", "-classpath", str(output), "Api29RewriteFixture"], text=True)
            for method in ("lines", "toList", "formatted", "getPackageName", "of", "encode", "onSpinWait",
                           "toUnmodifiableSet", "toUnmodifiableMap", "toArray", "compareUnsigned", "readAllBytes", "readNBytes",
                           "skipNBytes", "transferTo", "writeBytes", "toString", "nullOutputStream", "slice",
                           "indexMessage", "indexException", "failedFuture", "copy", "orTimeout",
                           "delayedExecutor"):
                self.assertIn(f"AndroidCompat.{method}:", bytecode)

    def test_record_methods_match_javac(self):
        with tempfile.TemporaryDirectory() as directory:
            work = Path(directory)
            classes = work / "classes"
            helper = work / "helper"
            helper.mkdir()
            subprocess.run([jdk("javac"), "-d", str(classes), str(HERE / "RecordRewriteFixture.java")],
                           check=True)
            merge(classes, [], work / "input.jar")
            output = work / "rewritten.jar"
            java_source("Rewrite.java", [tool("asm.jar")], work / "input.jar", helper, output)

            def run(path):
                return subprocess.check_output([jdk("java"), "-Xverify:all", "-cp", str(path),
                                                "RecordRewriteFixture"], text=True)

            self.assertEqual(run(classes), run(output))
            with ZipFile(output) as archive:
                for record in ("All", "Empty", "Ordered", "Custom"):
                    bytecode = archive.read(f"RecordRewriteFixture${record}.class")
                    self.assertNotIn(b"java/lang/runtime/ObjectMethods", bytecode)
                    self.assertIn(b"$openggfRecord$", bytecode)

    def test_min_api_29_dex_has_no_native_record_dependency(self):
        with tempfile.TemporaryDirectory() as directory:
            work = Path(directory)
            record = work / "Payload.java"
            record.write_text("public record Payload(int count) {}")
            subprocess.run([jdk("javac"), "-d", str(work), str(record)], check=True)
            helper = work / "helper"
            helper.mkdir()
            with ZipFile(work / "input.jar", "w") as archive:
                archive.write(work / "Payload.class", "Payload.class")
            rewritten = work / "rewritten.jar"
            java_source("Rewrite.java", [tool("asm.jar")], work / "input.jar", helper, rewritten)
            gradle = (HERE.parents[1] / "android/gradle.properties").read_text()
            self.assertNotIn("com.android.tools.r8.emitRecordAnnotationsInDex", gradle)
            subprocess.run([jdk("java"), "-cp", str(tool("r8.jar")), "com.android.tools.r8.D8",
                            "--min-api", "29", "--output", str(work), str(rewritten)],
                           check=True)
            dex = (work / "classes.dex").read_bytes()
            self.assertNotIn(b"Ldalvik/annotation/Record;\x00", dex)
            self.assertNotIn(("type", "java/lang/Record"), set(dex_references(dex)))


class PortabilityTest(unittest.TestCase):
    def test_new_and_stale_exceptions(self):
        self.assertEqual(compare_exceptions({"new": "error", "agreed": "error"},
                                            {"old": "fixed", "agreed": "pending"}), (["new"], ["old"]))
        with self.assertRaises(ValueError):
            compare_exceptions({"new": "error"}, {"new": " "})

    def test_dex_overload_descriptors(self):
        data = bytearray(256)
        strings = [b"Ljava/lang/String;", b"I", b"V", b"test"]
        struct.pack_into("<10I", data, 56, 4, 112, 3, 128, 2, 140, 0, 0, 2, 164)
        offset = 200
        for index, string in enumerate(strings):
            struct.pack_into("<I", data, 112 + 4 * index, offset)
            record = bytes([len(string)]) + string + b"\x00"
            data[offset:offset + len(record)] = record
            offset += len(record)
        struct.pack_into("<3I", data, 128, 0, 1, 2)
        struct.pack_into("<6I", data, 140, 0, 2, 0, 0, 2, 180)
        struct.pack_into("<HHIHHI", data, 164, 0, 0, 3, 0, 1, 3)
        struct.pack_into("<IH", data, 180, 1, 1)
        self.assertEqual(set(dex_references(data)), {
            ("type", "java/lang/String"), ("method", "java/lang/String", "test", "()V"),
            ("method", "java/lang/String", "test", "(I)V"),
        })

    @unittest.skipUnless(shutil.which("glslangValidator"), "glslangValidator unavailable")
    def test_shader_checks_bundled_sources(self):
        with tempfile.TemporaryDirectory() as directory:
            work = Path(directory)
            jar = work / "shaders.jar"
            with ZipFile(jar, "w") as archive:
                archive.writestr("shaders/good.vert", "#version 410 core\nvoid main(){gl_Position=vec4(0);}")
                archive.writestr("shaders/bad.frag", "uniform sampler1D palette;\nvoid main(){}")
            failures = shader_failures(jar, work)
            self.assertEqual(len(failures), 1)
            self.assertIn("shader shaders/bad.frag", next(iter(failures)))
