"""Run with python3 -m unittest discover -s tools/android."""

import base64
import hashlib
import json
import os
import re
from pathlib import Path
import shutil
import struct
import subprocess
import sys
import tempfile
import unittest
from unittest.mock import patch
from zipfile import ZIP_STORED, ZipFile

import android_mods
import check_portability
from check_portability import (api_failures, catalog_failures, compare_exceptions, d8_library,
                               dependency_failures, dex_references, shader_failures)
from common import HERE, ROOT, java_source, jdk, tool
from package_mod_dex import (DEX_ENTRY, RECORD_TAG, check_dex_classes, check_package_entries, dex_classes,
                             package_classes, package_mod, synthetic_context, without_package_info, write_package)
from package_engine import (BUNDLED_MANIFEST, ISOLATED_FEED, JACKSON_DATABIND_METADATA, LICENCE_INDEX, merge, package_engine,
                            require_jackson_record_accessor_version, runtime_jars)


def rewrite_classpath():
    return [tool("asm.jar"), tool("asm-commons.jar")]


def compile_helpers(work):
    """The packager's replacements for JDK types, and the engine classes they call."""
    engine, helper = work / "engine-platform", work / "helper"
    platform = ROOT / "src/main/java/com/openggf/platform"
    subprocess.run([jdk("javac"), "-proc:none", "-implicit:class", "-sourcepath", str(ROOT / "src/main/java"),
                    "-d", str(engine), str(platform / "HexBytes.java"), str(platform / "EngineThreads.java")], check=True)
    subprocess.run([jdk("javac"), "-proc:none", "--release", "17", "-cp", str(engine), "-d", str(helper),
                    str(HERE / "AndroidCompat.java"), str(HERE / "AndroidModCompat.java")], check=True)
    return engine, helper


class PackagingTest(unittest.TestCase):
    def test_examples_link_classes_and_keep_each_verified_asset_archive_private(self):
        with tempfile.TemporaryDirectory() as directory:
            work = Path(directory)
            classes = work / "classes"
            manifest = classes / BUNDLED_MANIFEST
            manifest.parent.mkdir(parents=True)
            jar = work / "bundled" / "example.jar"
            jar.parent.mkdir()
            with ZipFile(jar, "w") as archive:
                archive.writestr("example/Game.class", b"code")
                archive.writestr("art.png", b"asset")
            data = jar.read_bytes()
            manifest.write_text(json.dumps({"mods": [{"file": jar.name, "size": len(data),
                "sha256": hashlib.sha256(data).hexdigest(), "enabledByDefault": False}]}))
            destination = work / "merged.jar"
            merge(classes, [], destination, with_example_mods=True)
            with ZipFile(destination) as result:
                self.assertEqual(json.loads(result.read(BUNDLED_MANIFEST)), json.loads(manifest.read_bytes()))
                self.assertEqual(result.read("openggf-bundled/example.jar"), data)
                self.assertEqual(result.read("example/Game.class"), b"code")
                self.assertNotIn("art.png", result.namelist())
            merge(classes, [], destination)
            with ZipFile(destination) as result:
                self.assertEqual(result.namelist(), [])
            # First-party extras that start switched on in desktop editions start off on Android.
            manifest.write_text(json.dumps({"mods": [{"id": "boss-rush", "file": jar.name, "size": len(data),
                "sha256": hashlib.sha256(data).hexdigest(), "enabledByDefault": True}]}))
            merge(classes, [], destination, with_example_mods=True)
            with ZipFile(destination) as result:
                self.assertFalse(json.loads(result.read(BUNDLED_MANIFEST))["mods"][0]["enabledByDefault"])
            jar.write_bytes(b"changed")
            with self.assertRaisesRegex(ValueError, "manifest"):
                merge(classes, [], destination, with_example_mods=True)

    def test_time_attack_links_solo_only_without_changing_the_verified_archive(self):
        with tempfile.TemporaryDirectory() as directory:
            work = Path(directory)
            classes = work / "classes"
            manifest = classes / BUNDLED_MANIFEST
            manifest.parent.mkdir(parents=True)
            jar = work / "bundled/time-attack.jar"
            jar.parent.mkdir()
            uploader = "openggf/timeattack/mp/RecordingUploader"
            with ZipFile(jar, "w") as archive:
                archive.writestr(uploader + ".class", b"desktop")
                archive.writestr(uploader + "$HttpTransport.class", b"desktop HTTP")
                archive.writestr(uploader + "Support.class", b"separate class")
            data = jar.read_bytes()
            entry = {"id": "time-attack", "file": jar.name, "size": len(data),
                     "sha256": hashlib.sha256(data).hexdigest(), "enabledByDefault": False}
            manifest.write_text(json.dumps({"mods": [entry]}))
            packed = work / "android.jar"
            merge(classes, [], packed, with_example_mods=True)
            with ZipFile(packed) as apk:
                self.assertEqual(data, apk.read("openggf-bundled/" + jar.name))
                self.assertNotIn(uploader + "$HttpTransport.class", apk.namelist())
                self.assertEqual(b"separate class", apk.read(uploader + "Support.class"))
            probe = work / "Solo.java"
            probe.write_text("""
                import openggf.timeattack.mp.RecordingUploader;
                class Solo {
                    public static void main(String[] args) {
                        try (var uploader = new RecordingUploader("test", false)) {
                            throw new AssertionError("Android started a recording uploader");
                        } catch (UnsupportedOperationException expected) { }
                    }
                }
            """)
            subprocess.run([jdk("java"), "--limit-modules", "java.base,jdk.compiler", "-cp", str(packed),
                            str(probe)], check=True)
            # This build choice belongs to the first-party mod, never a similarly named creator class.
            entry["id"] = "other"
            manifest.write_text(json.dumps({"mods": [entry]}))
            merge(classes, [], packed, with_example_mods=True)
            with ZipFile(packed) as apk:
                self.assertEqual(b"desktop", apk.read(uploader + ".class"))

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
            classpath = os.pathsep.join(map(str, [library, work / "lwjgl-1.jar", work / "netty-all.jar", another]))
            merge(classes, runtime_jars(classpath), work / "merged.jar")
            with ZipFile(work / "merged.jar") as archive:
                self.assertTrue(all(entry.compress_type == ZIP_STORED for entry in archive.infolist()))
                self.assertEqual(set(archive.namelist()), {
                    "engine.properties", "library.properties", "META-INF/services/example.Plugin"})
                self.assertEqual(archive.read("META-INF/services/example.Plugin"),
                                 b"example.Second\nexample.First\n")

    def test_the_isolated_code_mod_feed_is_never_packaged(self):
        with tempfile.TemporaryDirectory() as directory:
            work = Path(directory)
            feed = work / "classes" / ISOLATED_FEED
            feed.parent.mkdir(parents=True)
            feed.write_text("catalog.url=https://example.invalid/catalog.json\n")
            with self.assertRaisesRegex(ValueError, "feed must not be packaged"):
                merge(work / "classes", [], work / "input.jar")
        self.assertFalse((ROOT / "src/main/resources" / ISOLATED_FEED).exists())

    def test_licence_index_lists_what_the_package_holds(self):
        with tempfile.TemporaryDirectory() as directory:
            work = Path(directory)
            root = work / "classes/META-INF/openggf"
            (root / "LICENSES").mkdir(parents=True)
            for name in ("LICENSE", "NOTICE.md", "CREDITS.md", "LICENSES/Jackson-NOTICE.txt",
                         "LICENSES/FreeType-FTL.txt", "LICENSES/GLFW.txt"):
                (root / name).write_text(name)
            library = work / "jackson-core-2.22.4.jar"
            with ZipFile(library, "w") as archive:
                archive.writestr("META-INF/maven/com.fasterxml.jackson.core/jackson-core/pom.properties",
                                 "groupId=com.fasterxml.jackson.core\nartifactId=jackson-core\nversion=2.22.4\n")
            asm = work / "asm-9.9.1.jar"
            with ZipFile(asm, "w") as archive:
                archive.writestr("META-INF/MANIFEST.MF",
                                 "Bundle-SymbolicName: org.objectweb.asm\nBundle-Version: 9.9.1\n")
            merge(work / "classes", [asm, library], work / "merged.jar")
            with ZipFile(work / "merged.jar") as archive:
                names = set(archive.namelist())
                self.assertNotIn("META-INF/openggf/LICENSES/FreeType-FTL.txt", names)
                self.assertNotIn("META-INF/openggf/LICENSES/GLFW.txt", names)
                self.assertEqual(archive.read(LICENCE_INDEX).decode().splitlines(), [
                    "library\tasm\t9.9.1\tBSD-3-Clause", "library\tjackson-core\t2.22.4\tApache-2.0",
                    "document\tNOTICE.md", "document\tLICENSE", "document\tLICENSES/Jackson-NOTICE.txt",
                    "document\tCREDITS.md"])
            unknown = work / "mystery-1.jar"
            with ZipFile(unknown, "w") as archive:
                archive.writestr("META-INF/maven/org.example/mystery/pom.properties",
                                 "groupId=org.example\nartifactId=mystery\nversion=1\n")
            with self.assertRaisesRegex(SystemExit, "org.example:mystery"):
                merge(work / "classes", [unknown], work / "merged.jar")

    def test_host_catalog_packaging_ships_compact_pack_and_strips_raw_arbs(self):
        with tempfile.TemporaryDirectory() as directory:
            work = Path(directory)
            classes = work / "classes"
            (classes / "i18n/source").mkdir(parents=True)
            (classes / "i18n/locales").mkdir(parents=True)
            (classes / "i18n/openggf-host-catalog.list").write_text("# host\n")
            (classes / "i18n/catalogs.list").write_text("source/ui.arb\nlocales/fr.arb\n")
            (classes / "i18n/source/ui.arb").write_text("{}")
            (classes / "i18n/locales/fr.arb").write_text("{}")
            with self.assertRaisesRegex(SystemExit, "i18n/catalogs.json"):
                merge(classes, [], work / "missing.jar")
            (classes / "i18n/catalogs.json").write_text('{"version":1}')
            (classes / "i18n/catalogs.index.json").write_text('{"version":1,"languages":[]}')
            merge(classes, [], work / "packed.jar")
            with ZipFile(work / "packed.jar") as archive:
                names = set(archive.namelist())
                self.assertEqual(names, {
                    "i18n/openggf-host-catalog.list",
                    "i18n/catalogs.json",
                    "i18n/catalogs.index.json",
                })
            self.assertEqual(catalog_failures(work / "packed.jar"), {})

            bad_apk = work / "raw.apk"
            with ZipFile(bad_apk, "w") as archive:
                archive.writestr("i18n/openggf-host-catalog.list", "# host\n")
                archive.writestr("i18n/catalogs.list", "source/ui.arb\n")
                archive.writestr("i18n/locales/fr.arb", "{}")
            failures = catalog_failures(bad_apk)
            self.assertIn("catalog raw i18n/catalogs.list", failures)
            self.assertIn("catalog raw i18n/locales/fr.arb", failures)
            self.assertIn("catalog missing i18n/catalogs.json", failures)

    def test_missing_runtime_classpath(self):
        with tempfile.TemporaryDirectory() as directory:
            work = Path(directory)
            (work / "classes").mkdir()
            with self.assertRaisesRegex(SystemExit, "Generate the runtime classpath"):
                package_engine(work)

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
            needed.write_text("""
                package com.openggf.tools;
                public class Needed {
                    public static CatchType make() { return new CatchType(); }
                    public static class CatchType extends RuntimeException {}
                }
                class Unused {}
                """)
            annotation = work / "Marker.java"
            annotation.write_text("package com.openggf.tools; public @interface Marker { Class<?> value(); }")
            provider = work / "Service.java"
            provider.write_text("package com.openggf.tools; public class Service {}")
            link = work / "Link.java"
            link.write_text("""
                import com.openggf.tools.*;
                @Marker(Needed.class)
                class Link {
                    String ignored = "com.openggf.tools.Unused";
                    Runnable catchType = () -> {
                        try { throw Needed.make(); }
                        catch (Needed.CatchType ex) { }
                    };
                    java.util.function.Supplier<?> handle = Needed::make;
                }
                """)
            subprocess.run([jdk("javac"), "-d", str(classes), str(HERE / "RewriteFixture.java"),
                            str(needed), str(link), str(annotation), str(provider)], check=True)
            subprocess.run([jdk("javac"), "--release", "17", "-d", str(helper),
                            str(HERE / "AndroidCompat.java")], check=True)
            services = classes / "META-INF/services"
            services.mkdir(parents=True)
            (services / "example.Service").write_text("# com.openggf.tools.Unused\ncom.openggf.tools.Service\n")
            merge(classes, [], work / "input.jar")
            output = work / "rewritten.jar"
            java_source("Rewrite.java", rewrite_classpath(), work / "input.jar", helper, output)
            with ZipFile(output) as archive:
                for name in ("Needed", "Needed$CatchType", "Marker", "Service"):
                    self.assertIn(f"com/openggf/tools/{name}.class", archive.namelist())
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
            self.assertNotIn("FirstElement.getFirst:", bytecode)
            for descriptor in ("(Ljava/util/LinkedList;)Ljava/util/LinkedList;", "Ljava/nio/MappedByteBuffer;"):
                self.assertIn(descriptor, bytecode)
            subprocess.run([jdk("java"), "-cp", str(output), "RewriteFixture", str(work / "content")], check=True)

    def test_rejects_concrete_overrides_and_nonvirtual_jdk_calls(self):
        cases = {
            "OverrideList": ("""
                class OverrideList extends java.util.ArrayList<String> {
                    @Override public String getFirst() { return "override"; }
                    static String read(java.util.List<String> list) { return list.getFirst(); }
                }""", "Concrete override of shimmed JDK method: OverrideList.getFirst"),
            "InheritedOverride": ("""
                class FirstBase<T> {
                    public T getFirst() { return null; }
                }
                abstract class InheritedOverride extends FirstBase<String> implements java.util.List<String> {}
                """, "Concrete override of shimmed JDK method: InheritedOverride.getFirst"),
            "SuperList": ("""
                class SuperList extends java.util.ArrayList<String> {
                    String first() { return super.getFirst(); }
                }""", "Unsupported non-virtual call to shimmed JDK method: java/util/ArrayList.getFirst"),
            "SuperInterface": ("""
                interface SuperInterface extends java.util.List<String> {
                    default String first() { return java.util.List.super.getFirst(); }
                }""", "Unsupported non-virtual call to shimmed JDK method: java/util/List.getFirst"),
            "SuperStream": ("""
                class SuperStream extends java.io.InputStream {
                    public int read() { return -1; }
                    byte[] readWhole() throws java.io.IOException { return super.readAllBytes(); }
                }""", "Unsupported non-virtual call to shimmed JDK method: java/io/InputStream.readAllBytes"),
        }
        for name, (source, failure) in cases.items():
            with self.subTest(name=name), tempfile.TemporaryDirectory() as directory:
                work = Path(directory)
                java = work / (name + ".java")
                java.write_text(source)
                subprocess.run([jdk("javac"), "-d", str(work / "classes"), str(java)], check=True)
                merge(work / "classes", [], work / "input.jar")
                result = subprocess.run([jdk("java"), "-cp", os.pathsep.join(map(str, rewrite_classpath())),
                                         str(HERE / "Rewrite.java"), str(work / "input.jar"),
                                         str(work / "helper"), str(work / "output.jar")],
                                        capture_output=True, text=True)
                self.assertNotEqual(result.returncode, 0)
                self.assertIn(failure, result.stderr)

    def test_replaced_types_must_have_every_method_that_is_called(self):
        with tempfile.TemporaryDirectory() as directory:
            work = Path(directory)
            engine, helper = compile_helpers(work)

            def rewrite(name, body):
                java = work / (name + ".java")
                java.write_text("import java.util.HexFormat; class " + name + " {"
                                "public static void main(String[] args) { byte[] bytes = {1, (byte) 0xab, 3, 4};"
                                + body + "}}")
                classes = work / (name + "-classes")
                subprocess.run([jdk("javac"), "-d", str(classes), str(java)], check=True)
                merge(classes, [], work / (name + ".jar"))
                output = work / (name + "-android.jar")
                return output, subprocess.run(
                    [jdk("java"), "-cp", os.pathsep.join(map(str, rewrite_classpath())), str(HERE / "Rewrite.java"),
                     str(work / (name + ".jar")), str(helper), str(output)], capture_output=True, text=True)

            # Boss Rush names a custom route's records with part of a digest.
            output, result = rewrite("Used", "var hex = HexFormat.of();"
                                     "System.out.println(hex.formatHex(bytes, 1, 3) + hex.formatHex(bytes)"
                                     " + hex.withUpperCase().formatHex(bytes, 1, 2) + hex.parseHex(\"ff\")[0]);")
            self.assertEqual(result.returncode, 0, result.stderr)
            self.assertEqual(subprocess.check_output([jdk("java"), "-Xverify:all", "-cp",
                                                      os.pathsep.join((str(output), str(engine))), "Used"], text=True), "ab0301ab0304AB-1\n")

            _, result = rewrite("Gap", "System.out.println(HexFormat.ofDelimiter(\":\").formatHex(bytes));")
            self.assertNotEqual(result.returncode, 0)
            self.assertIn("Gap calls a method the Android replacement does not have: "
                          "com/openggf/platform/android/AndroidModCompat$Hex.ofDelimiter", result.stderr)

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
            java_source("Rewrite.java", rewrite_classpath(), work / "input.jar", helper, output)

            def run(path):
                return subprocess.check_output([jdk("java"), "-Xverify:all", "-cp", str(path),
                                                "Api29RewriteFixture"], text=True)

            self.assertEqual(run(classes), run(output))
            subprocess.run([jdk("java"), "-cp", str(output), "Api29RewriteFixture", "duplicate-null"],
                           check=True)
            bytecode = subprocess.check_output(
                [jdk("javap"), "-p", "-c", "-v", "-classpath", str(output), "Api29RewriteFixture"], text=True)
            for method in ("lines", "toList", "formatted", "getPackageName", "of", "encode", "onSpinWait",
                           "toUnmodifiableSet", "toUnmodifiableMap", "toArray", "compareUnsigned", "readAllBytes", "readNBytes",
                           "skipNBytes", "transferTo", "writeBytes", "toString", "nullOutputStream", "slice",
                           "indexMessage", "indexException", "close", "failedFuture", "copy", "orTimeout",
                           "delayedExecutor"):
                self.assertIn(f"AndroidCompat.{method}:", bytecode)

    def test_record_methods_match_javac(self):
        with tempfile.TemporaryDirectory() as directory:
            work = Path(directory)
            classes = work / "classes"
            helper = work / "helper"
            platform = ROOT / "src/main/java/com/openggf/platform"
            jackson = "com.fasterxml.jackson.databind"
            class_util = work / "ClassUtil.java"
            class_util.write_text(f"""
                package {jackson}.util;
                public class ClassUtil {{
                    static final java.lang.reflect.Method PROBE;
                    static {{
                        try {{ PROBE = Class.class.getMethod("isRecord"); }}
                        catch (NoSuchMethodException ex) {{ throw new AssertionError(ex); }}
                    }}
                    public static boolean isRecordType(Class<?> type) {{ return type.isRecord(); }}
                }}
                """)
            accessor = work / "JDK14Util.java"
            accessor.write_text(f"""
                package {jackson}.jdk14;
                public class JDK14Util {{ static class RecordAccessor {{}} }}
                """)
            subprocess.run([jdk("javac"), "-d", str(classes), str(HERE / "RecordRewriteFixture.java"),
                            str(class_util), str(accessor),
                            *(str(platform / name) for name in ("Records.java", "JdkRecords.java",
                                                                "IndexedRecords.java"))], check=True)
            subprocess.run([jdk("javac"), "--release", "17", "-d", str(helper),
                            str(HERE / "AndroidCompat.java")], check=True)
            merge(classes, [], work / "input.jar")
            output = work / "rewritten.jar"
            java_source("Rewrite.java", rewrite_classpath(), work / "input.jar", helper, output)
            indexed = work / "indexed.jar"
            java_source("PackageRecords.java", [tool("asm.jar")], output, classes, indexed)

            def run(path):
                return subprocess.check_output([jdk("java"), "-Xverify:all", "-cp", str(path),
                                                "RecordRewriteFixture"], text=True)

            self.assertEqual(run(classes), run(indexed))
            with ZipFile(indexed) as archive:
                names = archive.namelist()
                self.assertNotIn("com/openggf/platform/JdkRecords.class", names)
                self.assertIn("META-INF/openggf/records-v1.bin", names)
                rules = archive.read("META-INF/proguard/openggf-records.pro").decode()
                self.assertIn("-keep class RecordRewriteFixture$Empty {\n    <init>();\n}", rules)
                self.assertIn("-keep class RecordRewriteFixture$All {", rules)
                self.assertIn("java.lang.String text();", rules)
                self.assertIn("char[] array();", rules)
                self.assertIn("<init>(boolean,byte,short,char,int,long,float,double,"
                              "java.lang.String,java.lang.Object,char[]);", rules)
                for record in ("All", "Empty", "Ordered", "Custom"):
                    bytecode = archive.read(f"RecordRewriteFixture${record}.class")
                    self.assertNotIn(b"java/lang/runtime/ObjectMethods", bytecode)
                    self.assertIn(b"$openggfRecord$", bytecode)
            with patch.dict(os.environ, TZ="Pacific/Auckland"):
                shifted = work / "shifted.jar"
                java_source("Rewrite.java", rewrite_classpath(), work / "input.jar", helper, shifted)
                self.assertEqual(output.read_bytes(), shifted.read_bytes())
                java_source("PackageRecords.java", [tool("asm.jar")], shifted, classes, work / "shifted-indexed.jar")
                self.assertEqual(indexed.read_bytes(), (work / "shifted-indexed.jar").read_bytes())

    def test_android_caller_bootstrap_preserves_exact_identity(self):
        with tempfile.TemporaryDirectory() as directory:
            work = Path(directory)
            classes = work / "classes"
            helper = work / "helper"
            fixture = work / "CallerFixture.java"
            fixture.write_text("""
                import com.openggf.game.session.EngineCallerInspectionBootstrap;
                import com.openggf.platform.HostModClasses;
                import com.openggf.util.EngineCallerAccess;

                class CallerFixture {
                    static class Boundary {
                        static Class<?> caller() { return EngineCallerAccess.callerOutside(Boundary.class); }
                    }
                    static class Allowed {
                        static Class<?> caller() { return Boundary.caller(); }
                    }
                    static class Other {
                        static Class<?> caller() { return Boundary.caller(); }
                    }
                    interface Api { Class<?> call(); }
                    static class Handler implements java.lang.reflect.InvocationHandler {
                        public Object invoke(Object proxy, java.lang.reflect.Method method, Object[] args) {
                            return Boundary.caller();
                        }
                    }
                    public static void main(String[] args) throws Exception {
                        if (EngineCallerInspectionBootstrap.allowsExternalCode()) throw new AssertionError();
                        java.util.function.Supplier<Class<?>> reference = Boundary::caller;
                        // The JVM hides lambda frames from stack traces, so the creator answers;
                        // D8 lambdas on Android are ordinary classes and answer themselves.
                        Class<?> viaReference = reference.get();
                        if (viaReference != reference.getClass() && viaReference != CallerFixture.class) {
                            throw new AssertionError("Method-reference caller left its creator: " + viaReference);
                        }
                        // A downloaded mod's frames resolve through its own loader, and only while it is open.
                        var url = new java.io.File(args[0]).toURI().toURL();
                        for (int reload = 0; reload < 2; reload++) {
                            try (var mod = new java.net.URLClassLoader(new java.net.URL[] {url})) {
                                HostModClasses.open("mod", mod, java.util.Set.of("example.Mod"));
                                Class<?> type = mod.loadClass("example.Mod");
                                if (type.getMethod("caller").invoke(null) != type) throw new AssertionError("Mod caller changed");
                                try {
                                    HostModClasses.open("other", CallerFixture.class.getClassLoader(), java.util.Set.of("example.Mod"));
                                    throw new AssertionError("Two mods share a class name");
                                } catch (IllegalArgumentException expected) { }
                                HostModClasses.close(mod);
                                if (HostModClasses.find("example.Mod") != null) throw new AssertionError("Closed mod found");
                            }
                        }
                        // A proxy frame is never the first caller: its handler's frame comes first.
                        Api proxy = (Api) java.lang.reflect.Proxy.newProxyInstance(
                                CallerFixture.class.getClassLoader(), new Class<?>[] {Api.class}, new Handler());
                        for (int i = 0; i < 3; i++) {
                            if (proxy.call() != Handler.class) throw new AssertionError("Proxy chain caller changed");
                        }
                        for (int i = 0; i < 100; i++) {
                            if (Allowed.caller() != Allowed.class || Other.caller() != Other.class) {
                                throw new AssertionError("Caller identity changed");
                            }
                        }
                    }
                }
                """)
            nested = work / "EngineCallerInspectionBootstrap$DesktopOnly.java"
            nested.write_text("""
                package com.openggf.game.session;
                class EngineCallerInspectionBootstrap$DesktopOnly {}
                """)
            main = ROOT / "src/main/java/com/openggf"
            subprocess.run([jdk("javac"), "-d", str(classes), str(fixture), str(nested),
                            str(main / "game/session/EngineCallerInspectionBootstrap.java"),
                            str(main / "platform/HostModClasses.java"),
                            str(main / "util/EngineCallerAccess.java")], check=True)
            mod = work / "Mod.java"
            mod.write_text("""
                package example;
                import com.openggf.util.EngineCallerAccess;
                public class Mod {
                    public static Class<?> caller() { return EngineCallerAccess.callerOutside(EngineCallerAccess.class); }
                }
                """)
            mod_classes = work / "mod-classes"
            subprocess.run([jdk("javac"), "-cp", str(classes), "-d", str(mod_classes), str(mod)], check=True)
            subprocess.run([jdk("javac"), "--release", "17", "-cp", str(classes), "-d", str(helper),
                            str(HERE / "AndroidCompat.java"),
                            str(HERE / "EngineCallerInspectionBootstrap.java")], check=True)
            merge(classes, [], work / "desktop.jar")
            output = work / "android.jar"
            java_source("Rewrite.java", rewrite_classpath(), work / "desktop.jar", helper, output)
            with ZipFile(output) as archive:
                bootstrap = "com/openggf/game/session/EngineCallerInspectionBootstrap"
                self.assertNotIn(bootstrap + "$DesktopOnly.class", archive.namelist())
                for name in archive.namelist():
                    if name.startswith(bootstrap):
                        self.assertNotIn(b"java/lang/StackWalker", archive.read(name))
            subprocess.run([jdk("java"), "-cp", str(output), "CallerFixture", str(mod_classes)], check=True)

    def test_min_api_29_dex_has_no_native_record_dependency(self):
        with tempfile.TemporaryDirectory() as directory:
            work = Path(directory)
            record = work / "Payload.java"
            record.write_text("""
                public record Payload(int count) {
                    public static Object virtualThread() { return Thread.ofVirtual(); }
                    public static boolean unsupported(Thread worker) { return worker.isVirtual(); }
                }
                """)
            subprocess.run([jdk("javac"), "-d", str(work), str(record)], check=True)
            _, helper = compile_helpers(work)
            with ZipFile(work / "input.jar", "w") as archive:
                archive.write(work / "Payload.class", "Payload.class")
            rewritten = work / "rewritten.jar"
            java_source("Rewrite.java", rewrite_classpath(), work / "input.jar", helper, rewritten)
            gradle = (HERE.parents[1] / "android/gradle.properties").read_text()
            self.assertNotIn("com.android.tools.r8.emitRecordAnnotationsInDex", gradle)
            subprocess.run([jdk("java"), "-cp", str(tool("r8.jar")), "com.android.tools.r8.D8",
                            "--min-api", "29", "--output", str(work), str(rewritten)],
                           check=True)
            dex = (work / "classes.dex").read_bytes()
            self.assertNotIn(b"Ldalvik/annotation/Record;\x00", dex)
            references = set(dex_references(dex))
            self.assertNotIn(("type", "java/lang/Record"), references)
            # The example worker builder is portable. Retain a real unhandled API as a negative control.
            failures = api_failures(references, work, 29)
            self.assertNotIn("jdk method java/lang/Thread ofVirtual ()Ljava/lang/Thread$Builder$OfVirtual;", failures)
            self.assertIn("jdk method java/lang/Thread isVirtual ()Z", failures)


class ModDexPackagingTest(unittest.TestCase):
    def test_package_classes_and_replaces_only_the_dex_entry(self):
        with tempfile.TemporaryDirectory() as directory:
            work = Path(directory)
            source = work / "mod.jar"
            with ZipFile(source, "w") as archive:
                archive.writestr("example/Entry.class", b"code")
                archive.writestr("example/package-info.class", b"info")
                archive.writestr("module-info.class", b"module")
                archive.writestr("assets/art.png", b"art")
                archive.writestr(DEX_ENTRY, b"stale")
            self.assertEqual(package_classes(source), {"example.Entry", "example.package-info"})
            self.assertEqual(without_package_info(package_classes(source)), {"example.Entry"})
            output = work / "android.jar"
            write_package(source, output, b"fresh")
            with ZipFile(output) as result:
                self.assertEqual(result.read(DEX_ENTRY), b"fresh")
                self.assertEqual(result.namelist().count(DEX_ENTRY), 1)
                self.assertEqual(result.read("assets/art.png"), b"art")
                self.assertEqual(result.getinfo(DEX_ENTRY).date_time, (1980, 1, 1, 0, 0, 0))
            versioned = work / "versioned.jar"
            with ZipFile(versioned, "w") as archive:
                archive.writestr("META-INF/versions/21/example/Entry.class", b"code")
            with self.assertRaisesRegex(ValueError, "Version-specific"):
                package_classes(versioned)

    def test_dex_classes_refuses_containers_and_reads_definitions(self):
        with self.assertRaisesRegex(ValueError, "Unsupported DEX"):
            dex_classes(b"dex\n041\x00" + bytes(0x70))
        descriptor = b"Lexample/Entry;"
        header = bytearray(0x70)
        header[:8] = b"dex\n039\x00"
        string_ids = 0x70
        type_ids = string_ids + 4
        class_defs = type_ids + 4
        data = class_defs + 32
        body = bytearray(struct.pack("<I", data) + struct.pack("<I", 0))
        body += struct.pack("<8I", 0, 1, 0xFFFFFFFF, 0, 0xFFFFFFFF, 0, 0, 0)
        body += bytes([len(descriptor)]) + descriptor + b"\x00"
        struct.pack_into("<10I", header, 56, 1, string_ids, 1, type_ids, 0, 0, 0, 0, 0, 0)
        struct.pack_into("<2I", header, 96, 1, class_defs)
        self.assertEqual(dex_classes(bytes(header + body)), {"example.Entry"})

    def test_only_attributable_compiler_synthetics_join_the_package_classes(self):
        own = {"a.B", "a.B$Inner", "Top", "a.package-info"}
        for name, context in (("a.B$0", "a.B"), ("a.B-IA", "a.B"), ("a.B$Inner$3", "a.B$Inner"),
                              ("a.B$$ExternalSyntheticLambda0", "a.B"), ("Top$0", "Top"),
                              ("a.C$0", None), ("a.Bx$0", None), ("a.B$", None), ("a.B$0.x", None),
                              ("b.B$0", None), ("$0", None)):
            self.assertEqual(synthetic_context(name, own), context, name)
        self.assertEqual(check_dex_classes({"a.B", "a.B$Inner", "Top", "a.B$0", "a.B-IA"}, own),
                         {"a.B$0", "a.B-IA"})
        with self.assertRaisesRegex(ValueError, "lacks package classes"):
            check_dex_classes({"a.B", "Top"}, own)
        # Only D8's own record superclass may stand outside the package.
        self.assertEqual(check_dex_classes({"a.B", "a.B$Inner", "Top", RECORD_TAG}, own), set())
        for stray, isolated in (("com.android.tools.r8.Other", False), ("a.Other", False),
                                ("com.android.tools.r8.Other", True), ("a.Other", True), (RECORD_TAG, True)):
            with self.subTest(stray=stray, isolated=isolated), self.assertRaisesRegex(ValueError, "outside the package"):
                check_dex_classes({"a.B", "a.B$Inner", "Top", stray}, own, isolated)

    def test_refuses_extra_android_bytecode_and_reserved_names_before_conversion(self):
        with tempfile.TemporaryDirectory() as directory:
            work = Path(directory)
            for name in ("classes2.dex", "assets/payload.DEX", "META-INF/openggf/android/extra.bin"):
                source = work / "extra.jar"
                with ZipFile(source, "w") as archive:
                    archive.writestr("example/Entry.class", b"code")
                    archive.writestr(DEX_ENTRY, b"stale")
                    archive.writestr(name, b"bytes")
                with self.assertRaisesRegex(ValueError, "Unexpected Android bytecode"):
                    check_package_entries(source)
            reserved = work / "reserved.jar"
            with ZipFile(reserved, "w") as archive:
                archive.writestr("example/Entry.class", b"code")
                archive.writestr("com/openggf/Engine.class", b"code")
            with self.assertRaisesRegex(ValueError, "reserved class names"):
                package_mod(reserved, work / "out.jar", work)
            self.assertFalse((work / "out.jar").exists())

    def test_converts_a_mod_with_engine_rewrites_indexed_records_and_synthetics(self):
        with tempfile.TemporaryDirectory() as directory:
            work = Path(directory)
            engine_classes = work / "engine"
            platform = ROOT / "src/main/java/com/openggf/platform"
            probe = work / "RecordProbe.java"
            probe.write_text("""
                package com.openggf.platform;
                import java.net.URL;
                import java.net.URLClassLoader;
                import java.nio.file.Path;
                import java.util.List;
                public class RecordProbe {
                    public static void main(String[] args) throws Exception {
                        var records = new IndexedRecords();
                        var path = Path.of(args[0]).toUri().toURL();
                        try (var loader = new URLClassLoader(new URL[]{path})) {
                            var point = loader.loadClass("example.Mod$Point");
                            var shape = records.shape(point);
                            if (point.isRecord() || point.getSuperclass() != Record.class
                                    || !shape.components().stream().map(Records.Component::name).toList()
                                            .equals(List.of("x", "label", "weights"))
                                    || shape.canonicalConstructor().getDeclaringClass() != point
                                    || !records.shape(loader.loadClass("example.Mod$Empty")).components().isEmpty()) {
                                throw new AssertionError("Creator record order or ownership changed");
                            }
                        }
                    }
                }
                """)
            subprocess.run([jdk("javac"), "--release", "17", "-d", str(engine_classes),
                            str(HERE / "AndroidCompat.java"), str(platform / "Records.java"),
                            str(platform / "IndexedRecords.java"), str(platform / "JdkRecords.java"), str(probe)], check=True)
            api = work / "Api.java"
            api.write_text("package com.openggf.api; public class Api { public static int base() { return 40; } }")
            missing = work / "Gone.java"
            missing.write_text("package com.openggf.tools; public class Gone { public static int value() { return 1; } }")
            subprocess.run([jdk("javac"), "-d", str(engine_classes), str(api), str(missing)], check=True)
            engine = work / "engine.jar"
            with ZipFile(engine, "w") as archive:
                archive.writestr("META-INF/openggf/records-v1.bin", bytes(4))
                for path in sorted(engine_classes.rglob("*.class")):
                    name = path.relative_to(engine_classes).as_posix()
                    if name != "com/openggf/tools/Gone.class":
                        archive.write(path, name)
            mod = work / "Mod.java"
            mod.write_text("""
                package example;
                import java.util.*;
                import java.util.function.*;
                public class Mod {
                    record Point(int x, String label, double[] weights) {}
                    record Empty() {}
                    static boolean recordType(Class<?> type) { return type.isRecord(); }
                    private static int secret() { return 2; }
                    static class Nested { int read() { return secret(); } }
                    public static void main(String[] args) {
                        List<Integer> values = new ArrayList<>(List.of(3, 4));
                        Supplier<Integer> first = () -> values.getFirst() + values.getLast();
                        Point point = new Point(1, "a", null);
                        int total = first.get() + new Nested().read() + com.openggf.api.Api.base();
                        if (!point.equals(new Point(1, "a", null)) || total != 49
                                || !point.toString().equals("Point[x=1, label=a, weights=null]")) {
                            throw new AssertionError(point + " " + total);
                        }
                        System.out.println("converted " + total);
                    }
                }
                """)
            classes = work / "mod-classes"
            subprocess.run([jdk("javac"), "-cp", str(engine_classes), "-d", str(classes), str(mod)], check=True)
            source = work / "mod.jar"
            with ZipFile(source, "w") as archive:
                for path in sorted(classes.rglob("*.class")):
                    archive.write(path, path.relative_to(classes).as_posix())
                archive.writestr("assets/art.png", b"art")
            for isolated in (False, True):
                convert = work / ("convert-isolated" if isolated else "convert")
                convert.mkdir()
                output = work / f"{convert.name}.jar"
                dex, expected, synthetics = package_mod(source, output, convert, engine, isolated)
                with ZipFile(source) as original, ZipFile(output) as result:
                    self.assertEqual(sorted(result.namelist()), sorted(original.namelist() + [DEX_ENTRY]))
                    for name in original.namelist():
                        self.assertEqual(result.read(name), original.read(name))
                    self.assertEqual(result.read(DEX_ENTRY), dex)
                self.assertTrue(synthetics)
                self.assertTrue(all(synthetic_context(name, expected) for name in synthetics))
                references = set(dex_references(dex))
                # The isolated worker refuses D8's shared record superclass, so its packages keep the real one.
                self.assertEqual(("type", "java/lang/Record") in references, isolated)
                self.assertEqual(b"com/android/tools/r8/RecordTag" not in dex, isolated)
                self.assertNotIn(("type", "dalvik/annotation/Record"), references)
                self.assertIn(("type", "com/openggf/platform/IndexedRecords$Components"), references)
                self.assertIn(("method", "com/openggf/platform/Records", "isRecord", "(Ljava/lang/Class;)Z"), references)
                self.assertNotIn(("method", "java/util/List", "getFirst", "()Ljava/lang/Object;"), references)
                self.assertFalse(any(ref[1] == "java/lang/runtime/ObjectMethods" for ref in references))
                # The rewritten classes behave like the originals on the JVM.
                classpath = os.pathsep.join(map(str, (convert / "rewritten.jar", engine)))
                self.assertEqual(subprocess.check_output([jdk("java"), "-Xverify:all", "-cp", classpath, "example.Mod"],
                                                         text=True), "converted 49\n")
                subprocess.run([jdk("java"), "-Xverify:all", "-cp", str(engine), "com.openggf.platform.RecordProbe",
                                str(convert / "rewritten.jar")], check=True)

            desktop = work / "Desktop.java"
            desktop.write_text("package example; public class Desktop { int run() { return com.openggf.tools.Gone.value(); } }")
            desktop_classes = work / "desktop-classes"
            subprocess.run([jdk("javac"), "-cp", str(engine_classes), "-d", str(desktop_classes), str(desktop)],
                           check=True)
            desktop_jar = work / "desktop.jar"
            with ZipFile(desktop_jar, "w") as archive:
                archive.write(desktop_classes / "example/Desktop.class", "example/Desktop.class")
            refused = work / "refused"
            refused.mkdir()
            with self.assertRaises(subprocess.CalledProcessError):
                package_mod(desktop_jar, work / "desktop-android.jar", refused, engine)
            self.assertFalse((work / "desktop-android.jar").exists())


class AndroidModListTest(unittest.TestCase):
    """The release carries the desktop downloads' mods and the example build every example,
    both less the reviewed Android exclusions."""

    def release_projects(self, market):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            for name in ("pom.xml", android_mods.EXCLUSIONS, android_mods.MARKET):
                (root / name).parent.mkdir(parents=True, exist_ok=True)
                (root / name).write_text((ROOT / name).read_text())
            settings = root / android_mods.MARKET
            settings.write_text(market)
            return android_mods.android_projects(root)

    @staticmethod
    def market_text(**changes):
        keys = [base64.b64encode(android_mods.market_settings.SPKI + bytes([n]) * 32).decode() for n in range(4)]
        values = {"url": "https://market.example.invalid/", "listKeys": ",".join(keys[:2]),
                  "codeKeys": ",".join(keys[2:]), "redirectHosts": ""} | changes
        return "".join(f"{name}={value}\n" for name, value in values.items())

    def test_release_drops_the_examples_only_once_players_can_download_them(self):
        closed = "url=\nlistKeys=\ncodeKeys=\nredirectHosts=\n"
        self.assertEqual(self.release_projects(closed), android_mods.android_projects(examples=True))
        self.assertEqual(self.release_projects(self.market_text()),
                         ["racing/time-attack", "bossrush/boss-rush", "examples/mica-and-talon"])

    def test_unclear_market_settings_stop_the_build_instead_of_dropping_mods(self):
        for unclear in (self.market_text() + "url=\n", self.market_text(listKeys=""), self.market_text(url=""),
                        self.market_text(url="market.example.invalid"), "url=https://market.example.invalid/\n"):
            with self.subTest(unclear), self.assertRaises(SystemExit):
                self.release_projects(unclear)

    def test_an_apk_without_the_mods_must_hold_the_market(self):
        settings = android_mods.market_settings.parse(self.market_text())
        with tempfile.TemporaryDirectory() as directory:
            apk = Path(directory) / "app.apk"
            for text, missing in ((self.market_text(), 0), (self.market_text(url="https://elsewhere.invalid/"), 1), ("", 5)):
                with ZipFile(apk, "w") as archive:
                    archive.writestr("classes.dex", b"dex")
                    archive.writestr("classes2.dex", text)
                self.assertEqual(missing, len(android_mods.market_failures(apk, settings)))
            self.assertEqual([], android_mods.market_failures(apk, {"open": False}))

    def test_example_list_is_all_mods_less_reviewed_exclusions(self):
        projects = android_mods.all_mods_projects()
        excluded = android_mods.excluded_projects()
        listed = android_mods.android_projects(examples=True)
        self.assertEqual(listed, [p for p in projects if p not in excluded])
        self.assertLessEqual(set(android_mods.android_projects()), set(listed))
        self.assertNotIn("examples/will-it-run", listed)
        for project in projects:
            android_mods.mod_id(project)

    def test_release_mods_build_type_links_the_examples_jar_under_the_release_identity(self):
        gradle = (ROOT / "android/app/build.gradle").read_text()
        block = gradle[gradle.index("        releaseMods {"):]
        block = block[:block.index("\n        }\n") + 10]
        self.assertIn("initWith release", block)
        self.assertIn("buildConfigField 'boolean', 'EXAMPLE_MODS', 'true'", block)
        self.assertNotIn("applicationIdSuffix", block)
        self.assertNotIn("debuggable true", block)
        self.assertIn("releaseModsImplementation files(examplesJar)", gradle)
        self.assertIn("releaseImplementation files(engineJar)", gradle)
        self.assertIn("variant.buildType in ['exampleMods', 'releaseMods']", gradle)

    def test_a_market_rehearsal_is_another_app_and_never_has_the_release_key(self):
        gradle = (ROOT / "android/app/build.gradle").read_text()
        self.assertIn("def isRehearsal = appVersionName.endsWith('-market-test')", gradle)
        self.assertIn("if (isRehearsal && keystorePath) {\n    throw new GradleException(", gradle)
        self.assertIn("applicationId isRehearsal ? 'com.openggf.android.markettest' : 'com.openggf.android'", gradle)

    def write_apk(self, path, mods, extra=()):
        entries = []
        with ZipFile(path, "w") as archive:
            for mod_id, enabled in mods:
                data = mod_id.encode()
                archive.writestr(f"openggf-bundled/{mod_id}.jar", data)
                entries.append({"id": mod_id, "file": f"{mod_id}.jar", "size": len(data),
                                "sha256": hashlib.sha256(data).hexdigest(), "enabledByDefault": enabled})
            archive.writestr(BUNDLED_MANIFEST, json.dumps({"formatVersion": 1, "mods": entries}))
            for name in extra:
                archive.writestr(name, b"x")

    def test_apk_check_rejects_lost_extra_enabled_and_wad_content(self):
        with tempfile.TemporaryDirectory() as directory:
            apk = Path(directory) / "app.apk"
            self.write_apk(apk, [("a", False), ("b", False)])
            self.assertEqual(android_mods.apk_failures(apk, ["a", "b"]), [])
            self.assertTrue(android_mods.apk_failures(apk, ["a", "b", "c"]))
            self.write_apk(apk, [("a", False), ("b", True)])
            self.assertTrue(any("switched on" in f for f in android_mods.apk_failures(apk, ["a", "b"])))
            self.write_apk(apk, [("a", False)], extra=["assets/doom1.WAD"])
            self.assertTrue(any("WAD" in f for f in android_mods.apk_failures(apk, ["a"])))
            self.write_apk(apk, [("a", False)], extra=["i18n/openggf-host-catalog.list", "i18n/locales/ja.arb"])
            raw_failures = android_mods.apk_failures(apk, ["a"])
            self.assertTrue(any("raw host i18n catalogs" in f for f in raw_failures))
            self.assertTrue(any("i18n/catalogs.json" in f for f in raw_failures))
            self.write_apk(apk, [("a", False)], extra=["i18n/openggf-host-catalog.list", "i18n/catalogs.json"])
            self.assertEqual(android_mods.apk_failures(apk, ["a"]), [])
            with ZipFile(apk, "w") as archive:
                archive.writestr("classes.dex", b"")
            self.assertTrue(android_mods.apk_failures(apk, ["a"]))


class PortabilityTest(unittest.TestCase):
    def test_signature_diagnostics_cross_class_boundaries(self):
        with tempfile.TemporaryDirectory() as directory:
            work = Path(directory)
            references = [("type", "java/lang/String")] * 65_536
            references.extend([("type", "java/a/Missing"), ("type", "java/z/Missing")])
            self.assertEqual(set(api_failures(references, work, 29)),
                             {"jdk type java/a/Missing", "jdk type java/z/Missing"})
            self.assertGreater(len(list(work.glob("DexReferences*.class"))), 1)

    def test_disallowed_dependencies(self):
        allowed = "type org/lwjgl/PointerBuffer"
        failures = dependency_failures({
            ("type", "org/lwjgl/PointerBuffer"), ("definition", "org/lwjgl/PointerBuffer"),
            ("type", "org/lwjgl/glfw/GLFW"), ("type", "org/junit/Assert"),
            ("method", "org/mockito/Mockito", "mock", "()V"),
            ("type", "com/tngtech/archunit/ArchRule"), ("type", "java/lang/String"),
        }, {allowed})
        self.assertEqual(set(failures), {
            "dependency definition org/lwjgl/PointerBuffer", "dependency type org/lwjgl/glfw/GLFW",
            "dependency type org/junit/Assert", "dependency method org/mockito/Mockito mock ()V",
            "dependency type com/tngtech/archunit/ArchRule",
        })

    def test_d8_library_prefers_sdk_with_jdk_fallback(self):
        with tempfile.TemporaryDirectory() as directory:
            work = Path(directory)
            jar = work / "sdk/platforms/android-34/android.jar"
            jar.parent.mkdir(parents=True)
            jar.touch()
            with patch.dict(os.environ, {"ANDROID_HOME": "", "ANDROID_SDK_ROOT": str(work / "sdk"),
                                         "JAVA_HOME": str(work / "jdk")}):
                self.assertEqual(d8_library(29), jar)
                self.assertEqual(d8_library(36), jar)
            with patch.dict(os.environ, {"ANDROID_HOME": "", "ANDROID_SDK_ROOT": "",
                                         "JAVA_HOME": str(work / "jdk")}):
                self.assertEqual(d8_library(36), work / "jdk")

    def test_new_and_stale_exceptions(self):
        self.assertEqual(compare_exceptions({"new": "error", "agreed": "error"},
                                            {"old": "fixed", "agreed": "pending"}), (["new"], ["old"]))
        with self.assertRaises(ValueError):
            compare_exceptions({"new": "error"}, {"new": " "})

    def test_release_may_strip_but_cannot_gain_exceptions_or_debug_libraries(self):
        engine = {"kept": "reviewed", "stripped": "reviewed", "missingFromApp": "old"}
        app = {"kept": "ref", "stripped": "ref", "debugOnly": "ref"}
        release = {"kept": "ref", "debugOnly": "ref", "missingFromApp": "ref", "unknown": "ref"}
        self.assertEqual(check_portability.compare_release(release, app, engine),
                         ["debugOnly", "missingFromApp", "unknown"])

    def test_ordinary_apps_cannot_use_the_exceptions_of_the_isolated_apps(self):
        inventory = json.loads((HERE / "portability_exceptions.json").read_text())
        isolated = inventory["isolatedApk"] | inventory["isolatedApk29"]
        self.assertTrue(isolated)
        for name in ("common", "29", "34", "apk29", "apk34", "d8"):
            self.assertFalse(isolated.keys() & inventory[name].keys(), name)
        with tempfile.TemporaryDirectory() as directory:
            apk = Path(directory) / "app.apk"
            with ZipFile(apk, "w") as archive:
                archive.writestr("classes.dex", bytes(112))
            for flags, expected in ([], False), (["--isolated"], True):
                with patch.object(check_portability, "compare_exceptions", return_value=([], [])) as compare, \
                        patch.object(check_portability, "shader_failures", return_value={}), \
                        patch.object(sys, "argv", ["check_portability.py", "--apk", str(apk), "--min-api", "29", *flags]):
                    check_portability.main()
                self.assertEqual(isolated.items() <= compare.call_args.args[1].items(), expected)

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
                archive.writestr("assets/shaders/good.vert", "#version 410 core\nvoid main(){gl_Position=vec4(0);}")
                archive.writestr("assets/shaders/sub/bad.frag", "uniform sampler1D palette;\nvoid main(){}")
                archive.writestr("shaders/bad.frag", "void main(){unknown();}")
                archive.writestr("shaders/good.frag", "void main(){}")
            failures = shader_failures(jar, work)
            self.assertEqual([key.split()[1] for key in failures], ["shaders/sub/bad.frag", "shaders/bad.frag"])
            self.assertTrue(all("ERROR:" in diagnostic for diagnostic in failures.values()))

    @unittest.skipUnless(shutil.which("glslangValidator"), "glslangValidator unavailable")
    def test_independent_shaders_and_last_partial_batch(self):
        with tempfile.TemporaryDirectory() as directory:
            work = Path(directory)
            jar = work / "shaders.jar"
            with ZipFile(jar, "w") as archive:
                for i in range(64):
                    archive.writestr(f"shaders/{i}/same.glsl", "void main(){gl_Position=vec4(0);}")
                archive.writestr("shaders/last.frag", "void main(){unknown();}")
            failures = shader_failures(jar, work)
            self.assertEqual([key.split()[1] for key in failures], ["shaders/last.frag"])

    @unittest.skipUnless(shutil.which("glslangValidator"), "glslangValidator unavailable")
    def test_included_files_are_checked_inside_the_shaders_that_use_them(self):
        with tempfile.TemporaryDirectory() as directory:
            work = Path(directory)
            jar = work / "shaders.jar"
            with ZipFile(jar, "w") as archive:
                archive.writestr("shaders/looks/common/tint.glsl", '#include "common/half.glsl"\nvec3 tint(vec3 c){return c*uTint*HALF;}')
                archive.writestr("shaders/looks/common/half.glsl", "const float HALF=0.5;")
                body = '\n#include "common/half.glsl"\n#include "common/tint.glsl"\nout vec4 o;\nvoid main(){o=vec4(tint(vec3(HALF)),1);}'
                archive.writestr("shaders/looks/a/good.frag", "uniform vec3 uTint;" + body)
                archive.writestr("shaders/looks/b/bad.frag", "uniform sampler1D uTint;" + body)
            failures = shader_failures(jar, work)
            self.assertEqual([key.split()[1] for key in failures], ["shaders/looks/b/bad.frag"])
            with ZipFile(jar, "a") as archive:
                archive.writestr("shaders/looks/c/lost.frag", '#include "common/nowhere.glsl"\nvoid main(){}')
            with self.assertRaisesRegex(KeyError, "common/nowhere.glsl"):
                shader_failures(jar, work)

    @unittest.skipUnless(os.name == "posix" and shutil.which("glslangValidator"), "Requires POSIX glslangValidator")
    def test_shader_batch_finds_compiler_on_relative_path(self):
        compiler = Path(shutil.which("glslangValidator")).absolute()
        with tempfile.TemporaryDirectory() as directory, patch.dict(os.environ, PATH="."):
            root = Path(directory).resolve()
            (root / "glslangValidator").symlink_to(compiler)
            work = root / "output"
            work.mkdir()
            jar = work / "shaders.jar"
            with ZipFile(jar, "w") as archive:
                archive.writestr("shaders/ok.frag", "void main(){}")
            previous = Path.cwd()
            try:
                os.chdir(root)
                self.assertEqual({}, shader_failures(jar, work))
            finally:
                os.chdir(previous)

    def test_shader_batch_failure_without_reproducible_error_is_fatal(self):
        with tempfile.TemporaryDirectory() as directory:
            work = Path(directory)
            jar = work / "shaders.jar"
            with ZipFile(jar, "w") as archive:
                archive.writestr("shaders/ok.frag", "void main(){}")
            results = [subprocess.CompletedProcess([], 1, "batch aborted"), subprocess.CompletedProcess([], 0)]
            with patch.object(subprocess, "run", side_effect=results):
                with self.assertRaisesRegex(RuntimeError, "batch aborted"):
                    shader_failures(jar, work)

    @unittest.skipUnless(shutil.which("glslangValidator"), "glslangValidator unavailable")
    def test_apk_mode_checks_shaders_without_engine_jar(self):
        with tempfile.TemporaryDirectory() as directory:
            work = Path(directory)
            apk = work / "app.apk"
            with ZipFile(apk, "w") as archive:
                archive.writestr("classes.dex", bytes(112))
                archive.writestr("assets/shaders/good.vert", "void main(){gl_Position=vec4(0);}")
            with patch.object(check_portability, "JAR", work / "missing.jar"), \
                    patch.object(check_portability, "compare_exceptions", return_value=([], [])), \
                    patch.object(sys, "argv", ["check_portability.py", "--apk", str(apk), "--min-api", "29"]):
                self.assertFalse(check_portability.main())
