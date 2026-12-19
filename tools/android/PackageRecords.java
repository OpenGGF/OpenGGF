import java.io.BufferedOutputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;

import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.RecordComponentVisitor;
import org.objectweb.asm.Type;

/** Installs the DEX record backend and indexes the packaged class files before D8 runs. */
public class PackageRecords implements Opcodes {
    private static final String PLATFORM = "com/openggf/platform/";
    private static final String RECORDS = PLATFORM + "Records";
    private static final String CLASS_UTIL = "com/fasterxml/jackson/databind/util/ClassUtil";
    private static final String ACCESSOR = "com/fasterxml/jackson/databind/jdk14/JDK14Util$RecordAccessor";
    private static final String IS_RECORD = "(Ljava/lang/Class;)Z";
    private static final String BACKEND = "()L" + RECORDS + "$Backend;";

    public static void main(String[] args) throws IOException {
        Path inputJar = Path.of(args[0]);
        Path bridgeClasses = Path.of(args[1]);
        Path outputJar = Path.of(args[2]);
        var index = new TreeMap<String, List<Component>>();
        var sealed = new java.util.TreeSet<String>();
        var installed = new HashSet<String>();
        try (var input = new ZipFile(inputJar.toFile());
             var output = new ZipOutputStream(new BufferedOutputStream(Files.newOutputStream(outputJar)))) {
            for (var entry : input.stream().toList()) {
                String name = entry.getName();
                if (name.equals(PLATFORM + "JdkRecords.class") || name.startsWith(PLATFORM + "JdkRecords$")) {
                    continue;
                }
                byte[] bytes;
                try (var stream = input.getInputStream(entry)) {
                    bytes = stream.readAllBytes();
                }
                if (name.endsWith(".class")) {
                    var reader = new ClassReader(bytes);
                    indexTypes(reader, index, sealed);
                    if (name.equals(RECORDS + ".class") || name.equals(CLASS_UTIL + ".class")) {
                        bytes = routeMetadata(reader);
                        installed.add(reader.getClassName());
                    } else if (name.equals(ACCESSOR + ".class")) {
                        bytes = Files.readAllBytes(bridgeClasses.resolve(name));
                        installed.add(ACCESSOR);
                    }
                }
                put(output, name, bytes);
            }
            if (!installed.equals(Set.of(RECORDS, CLASS_UTIL, ACCESSOR))) {
                throw new IllegalStateException("Missing record binding classes, found " + installed);
            }
            put(output, "META-INF/openggf/records-v1.bin", encode(index));
            put(output, "META-INF/openggf/sealed-types.txt", String.join("\n", sealed).getBytes(StandardCharsets.UTF_8));
            put(output, "META-INF/proguard/openggf-records.pro", keepRules(index, sealed));
        }
        System.out.println("Indexed " + index.size() + " packaged records");
    }

    private record Component(String name, String type) {}

    private static void indexTypes(ClassReader reader, Map<String, List<Component>> index, Set<String> sealed) {
        reader.accept(new ClassVisitor(ASM9) {
            private final List<Component> components = new ArrayList<>();

            @Override
            public void visit(int version, int access, String name, String signature, String superName,
                              String[] interfaces) {
                if ((access & ACC_RECORD) != 0) {
                    index.put(name.replace('/', '.'), components);
                }
            }

            @Override
            public void visitPermittedSubclass(String permitted) {
                sealed.add(reader.getClassName().replace('/', '.'));
            }

            @Override
            public RecordComponentVisitor visitRecordComponent(String name, String descriptor, String signature) {
                components.add(new Component(name, Type.getType(descriptor).getClassName()));
                return null;
            }
        }, ClassReader.SKIP_CODE | ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
    }

    private static byte[] routeMetadata(ClassReader reader) {
        boolean facade = reader.getClassName().equals(RECORDS);
        var writer = new ClassWriter(0);
        var edits = new ArrayList<String>();
        reader.accept(new ClassVisitor(ASM9, writer) {
            @Override
            public MethodVisitor visitMethod(int access, String name, String descriptor, String signature,
                                             String[] exceptions) {
                MethodVisitor method = super.visitMethod(access, name, descriptor, signature, exceptions);
                if (facade && name.equals("createBackend") && descriptor.equals(BACKEND)) {
                    edits.add(name);
                    method.visitCode();
                    String indexed = PLATFORM + "IndexedRecords";
                    method.visitTypeInsn(NEW, indexed);
                    method.visitInsn(DUP);
                    method.visitMethodInsn(INVOKESPECIAL, indexed, "<init>", "()V", false);
                    method.visitInsn(ARETURN);
                    method.visitMaxs(2, 0);
                    method.visitEnd();
                    return null;
                }
                if (!facade && name.equals("isRecordType") && descriptor.equals(IS_RECORD)) {
                    edits.add(name);
                    method.visitCode();
                    method.visitVarInsn(ALOAD, 0);
                    method.visitMethodInsn(INVOKESTATIC, RECORDS, "isRecord", IS_RECORD, false);
                    method.visitInsn(IRETURN);
                    method.visitMaxs(1, 1);
                    method.visitEnd();
                    return null;
                }
                if (!facade && name.equals("<clinit>")) {
                    return new MethodVisitor(ASM9, method) {
                        @Override
                        public void visitMethodInsn(int opcode, String owner, String called, String desc,
                                                    boolean isInterface) {
                            // Disable Jackson's probe for Class.isRecord. The null value written
                            // to its old Method field is unused after routing isRecordType above.
                            if (opcode == INVOKEVIRTUAL && owner.equals("java/lang/Class")
                                    && called.equals("getMethod")
                                    && desc.equals("(Ljava/lang/String;[Ljava/lang/Class;)Ljava/lang/reflect/Method;")) {
                                edits.add("record probe");
                                super.visitInsn(POP2);
                                super.visitInsn(POP);
                                super.visitInsn(ACONST_NULL);
                            } else {
                                super.visitMethodInsn(opcode, owner, called, desc, isInterface);
                            }
                        }
                    };
                }
                return method;
            }
        }, 0);
        List<String> expected = facade ? List.of("createBackend") : List.of("isRecordType", "record probe");
        if (edits.size() != expected.size() || !edits.containsAll(expected)) {
            throw new IllegalStateException("Unexpected record metadata reader in " + reader.getClassName() + ": " + edits);
        }
        return writer.toByteArray();
    }

    private static byte[] encode(Map<String, List<Component>> index) throws IOException {
        var bytes = new ByteArrayOutputStream();
        try (var output = new DataOutputStream(bytes)) {
            output.writeInt(index.size());
            for (var entry : index.entrySet()) {
                output.writeUTF(entry.getKey());
                output.writeShort(entry.getValue().size());
                for (Component component : entry.getValue()) {
                    output.writeUTF(component.name());
                }
            }
        }
        return bytes.toByteArray();
    }

    private static byte[] keepRules(Map<String, List<Component>> index, Set<String> sealed) {
        var rules = new StringBuilder("# IndexedRecords looks up class and accessor names at runtime.\n");
        rules.append("-keepattributes Signature,InnerClasses,EnclosingMethod\n");
        sealed.forEach(name -> rules.append("-keepnames class ").append(name).append('\n'));
        index.forEach((name, components) -> {
            rules.append("-keep class ").append(name).append(" {\n");
            for (Component component : components) {
                rules.append("    ").append(component.type()).append(' ').append(component.name()).append("();\n");
            }
            rules.append("    <init>(")
                    .append(String.join(",", components.stream().map(Component::type).toList()))
                    .append(");\n}\n");
        });
        return rules.toString().getBytes(StandardCharsets.UTF_8);
    }

    private static void put(ZipOutputStream output, String name, byte[] data) throws IOException {
        var entry = new ZipEntry(name);
        // One millisecond avoids ZipEntry's unset sentinel without changing the DOS timestamp.
        entry.setTimeLocal(LocalDateTime.of(1980, 1, 1, 0, 0, 0, 1_000_000));
        output.putNextEntry(entry);
        output.write(data);
        output.closeEntry();
    }
}
