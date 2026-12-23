package com.openggf.platform;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.openggf.serialization.EngineMappers;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.RecordComponentVisitor;

import java.io.File;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;
import java.util.zip.ZipFile;

import static org.junit.jupiter.api.Assertions.*;

class TestRecords {
    @TempDir
    static Path work;
    private static Path packaged;

    public static class Fixture {
        private record All<T>(double z, boolean b, byte bt, short s, char c, int i, long l,
                              float f, int[] a, String[] text, T generic, T[] genericArray,
                              List<? extends T> list, Empty nested, Kind kind) {}
        private record Empty() {}
        private enum Kind { SAMPLE }

        private record Settings<T>(@JsonProperty("renamed") T value, List<T> list, String defaulted) {
            Settings {
                if (defaulted == null) defaulted = "default";
            }

            public String getExtra() {
                return "derived";
            }
        }

        private record Entry(int index) {}

        public static List<String> shape() throws ReflectiveOperationException {
            var shape = Records.shape(All.class);
            if (shape == null || shape != Records.shape(All.class) || Records.isRecord(String.class)
                    || Records.shape(String.class) != null || !Records.components(Empty.class).isEmpty()
                    || !Records.isRecord(Empty.class)) {
                throw new AssertionError("Invalid record identity or caching");
            }
            var constructor = shape.canonicalConstructor();
            constructor.setAccessible(true);
            Object record = constructor.newInstance(1.5, true, (byte) 2, (short) 3, 'x',
                    4, 5L, 6f, new int[]{7}, new String[]{"a"}, "generic", new String[]{"g"},
                    List.of("list"), new Empty(), Kind.SAMPLE);
            var results = new ArrayList<String>();
            for (var component : shape.components()) {
                component.accessor().setAccessible(true);
                Object value = component.accessor().invoke(record);
                String display = switch (value) {
                    case int[] array -> Arrays.toString(array);
                    case String[] array -> Arrays.toString(array);
                    case Empty ignored -> "empty";
                    default -> value.toString();
                };
                results.add(component.name() + ":" + component.type().getTypeName()
                        + ":" + component.genericType().getTypeName() + "=" + display);
            }
            return results;
        }

        public static byte[] json() throws Exception {
            return roundTrip(EngineMappers.json(), """
                    {"renamed":{"index":1},"list":[{"index":2}]}""");
        }

        public static byte[] yaml() throws Exception {
            return roundTrip(EngineMappers.yaml(), """
                    renamed:
                      index: 1
                    list:
                      - index: 2
                    """);
        }

        private static byte[] roundTrip(ObjectMapper mapper, String document) throws Exception {
            var type = new TypeReference<Settings<Entry>>() {};
            Settings<Entry> settings = mapper.readValue(document, type);
            if (settings.value.index != 1 || settings.list.getFirst().index != 2
                    || !settings.defaulted.equals("default")) {
                throw new AssertionError("Record binding lost a name, type, or constructor default");
            }
            // A regular bean getter is serialized by Jackson too. Read the result with
            // the same unknown-property configuration on desktop and Android.
            mapper.disable(com.fasterxml.jackson.databind.DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES);
            byte[] bytes = mapper.writeValueAsBytes(settings);
            var restored = mapper.readValue(bytes, type);
            if (restored.value.index != settings.value.index || !restored.defaulted.equals(settings.defaulted)) {
                throw new AssertionError("Round trip changed the generic record value");
            }
            return bytes;
        }
    }

    @BeforeAll
    static void packageFixtures() throws Exception {
        Path input = work.resolve("input.jar");
        Path output = work.resolve("indexed.jar");
        Path tools = Path.of(System.getProperty("project.basedir", "."), "tools/android");
        String jackson = location(ObjectMapper.class);
        try (var jar = new JarOutputStream(Files.newOutputStream(input))) {
            for (Class<?> owner : List.of(Records.class, JdkRecords.class, IndexedRecords.class, Fixture.class)) {
                Path classes = Path.of(location(owner));
                Path classFile = classes.resolve(owner.getName().replace('.', '/') + ".class");
                String stem = classFile.getFileName().toString().replace(".class", "");
                try (var files = Files.list(classFile.getParent())) {
                    for (Path file : files.filter(path -> path.equals(classFile)
                            || path.getFileName().toString().startsWith(stem + "$")).toList()) {
                        put(jar, classes.relativize(file).toString().replace(File.separatorChar, '/'),
                                Files.readAllBytes(file));
                    }
                }
            }
            try (var original = new ZipFile(jackson)) {
                for (String name : List.of("com/fasterxml/jackson/databind/util/ClassUtil.class",
                        "com/fasterxml/jackson/databind/jdk14/JDK14Util$RecordAccessor.class")) {
                    put(jar, name, original.getInputStream(original.getEntry(name)).readAllBytes());
                }
            }
        }
        run("javac", "-proc:none", "--release", "17", "-cp",
                input + File.pathSeparator + jackson, "-d", work.toString(),
                tools.resolve("jackson/JDK14Util$RecordAccessor.java").toString());
        run("java", "-cp", location(ClassReader.class), tools.resolve("PackageRecords.java").toString(),
                input.toString(), work.toString(), output.toString());

        // Model D8's erased record reflection on the JVM. The class loader must
        // resolve names and the canonical constructor from the generated index.
        packaged = work.resolve("without-record-attributes.jar");
        try (var jar = new JarOutputStream(Files.newOutputStream(packaged)); var indexed = new ZipFile(output.toFile())) {
            for (var entry : indexed.stream().toList()) {
                byte[] bytes = indexed.getInputStream(entry).readAllBytes();
                if (entry.getName().startsWith(Fixture.class.getName().replace('.', '/'))
                        && entry.getName().endsWith(".class")) {
                    var writer = new ClassWriter(0);
                    new ClassReader(bytes).accept(new ClassVisitor(Opcodes.ASM9, writer) {
                        @Override
                        public void visit(int version, int access, String name, String signature, String superName,
                                          String[] interfaces) {
                            super.visit(version, access & ~Opcodes.ACC_RECORD, name, signature, superName, interfaces);
                        }

                        @Override
                        public RecordComponentVisitor visitRecordComponent(String name, String desc, String signature) {
                            return null;
                        }
                    }, 0);
                    bytes = writer.toByteArray();
                }
                put(jar, entry.getName(), bytes);
            }
        }
    }

    @Test
    void indexedShapeMatchesDesktopOrderAndTypes() throws Exception {
        List<String> desktop = Fixture.shape();
        assertEquals(List.of("z:double:double=1.5", "b:boolean:boolean=true", "bt:byte:byte=2",
                "s:short:short=3", "c:char:char=x", "i:int:int=4", "l:long:long=5", "f:float:float=6.0",
                "a:int[]:int[]=[7]", "text:java.lang.String[]:java.lang.String[]=[a]",
                "generic:java.lang.Object:T=generic", "genericArray:java.lang.Object[]:T[]=[g]",
                "list:java.util.List:java.util.List<? extends T>=[list]",
                "nested:" + Fixture.Empty.class.getName() + ":" + Fixture.Empty.class.getName() + "=empty",
                "kind:" + Fixture.Kind.class.getName() + ":" + Fixture.Kind.class.getName() + "=SAMPLE"), desktop);
        assertEquals(desktop, invokeIndexed("shape"));
    }

    @Test
    void indexedJacksonJsonMatchesDesktopBytes() throws Exception {
        assertArrayEquals(Fixture.json(), (byte[]) invokeIndexed("json"));
    }

    @Test
    void indexedJacksonYamlMatchesDesktopBytes() throws Exception {
        assertArrayEquals(Fixture.yaml(), (byte[]) invokeIndexed("yaml"));
    }

    private static Object invokeIndexed(String method) throws Exception {
        var urls = new ArrayList<URL>();
        urls.add(packaged.toUri().toURL());
        for (String item : System.getProperty("surefire.test.class.path",
                System.getProperty("java.class.path")).split(File.pathSeparator)) {
            urls.add(Path.of(item).toUri().toURL());
        }
        try (var loader = new URLClassLoader(urls.toArray(URL[]::new), ClassLoader.getPlatformClassLoader())) {
            assertFalse(loader.loadClass(Fixture.All.class.getName()).isRecord());
            // A native record with the same binary name arriving from a separate loader must
            // resolve its own constructor and accessors, never those in the packaged index.
            var bridge = loader.loadClass(Records.class.getName());
            var external = bridge.getMethod("shape", Class.class).invoke(null, Fixture.All.class);
            var constructor = (java.lang.reflect.Constructor<?>) external.getClass()
                    .getMethod("canonicalConstructor").invoke(external);
            org.junit.jupiter.api.Assertions.assertSame(Fixture.All.class, constructor.getDeclaringClass());
            return loader.loadClass(Fixture.class.getName()).getMethod(method).invoke(null);
        }
    }

    private static String location(Class<?> type) throws Exception {
        return Path.of(type.getProtectionDomain().getCodeSource().getLocation().toURI()).toString();
    }

    private static void put(JarOutputStream jar, String name, byte[] bytes) throws Exception {
        jar.putNextEntry(new JarEntry(name));
        jar.write(bytes);
        jar.closeEntry();
    }

    private static void run(String command, String... arguments) throws Exception {
        var args = new ArrayList<String>();
        args.add(Path.of(System.getProperty("java.home"), "bin", command).toString());
        args.addAll(List.of(arguments));
        Process process = new ProcessBuilder(args).redirectErrorStream(true).start();
        String log = new String(process.getInputStream().readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
        assertEquals(0, process.waitFor(), log);
    }
}
