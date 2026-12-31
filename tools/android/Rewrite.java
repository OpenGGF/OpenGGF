import java.io.BufferedOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Pattern;
import java.util.zip.Deflater;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;
import org.objectweb.asm.*;
import org.objectweb.asm.commons.ClassRemapper;
import org.objectweb.asm.commons.Remapper;
import static org.objectweb.asm.Opcodes.*;

class Rewrite {
    private static final String HELPER = "com/openggf/platform/android/AndroidCompat";
    private static final String MOD_HELPER = "com/openggf/platform/android/AndroidModCompat";
    private static final Set<String> LIST_METHODS = Set.of(
            "getFirst()Ljava/lang/Object;", "getLast()Ljava/lang/Object;",
            "removeFirst()Ljava/lang/Object;", "removeLast()Ljava/lang/Object;",
            "addFirst(Ljava/lang/Object;)V", "addLast(Ljava/lang/Object;)V",
            "reversed()Ljava/util/List;");
    private static final Set<String> CLAMPS = Set.of("(JII)I", "(JJJ)J", "(FFF)F", "(DDD)D");
    private static final Pattern EXCLUDED = Pattern.compile(
            "com/openggf/(?:(?:tools|bench|desktop|mods/testing|isolation/multiplayer)/[A-Za-z0-9_$/]+"
                    + "|isolation/IsolatedGameMain)");

    private static final String DESKTOP_CALLERS = "com/openggf/game/session/EngineCallerInspectionBootstrap";
    // Engine references these platform-neutral entry points on otherwise desktop-only tool classes.
    private static final Map<String, Set<String>> TOOL_ENTRY_POINTS = Map.of(
            "com/openggf/tools/EngineRouteHosts", Set.of("addConfiguredMedia(Ljava/util/Map;)V"),
            "com/openggf/tools/HeadlessGameBoot", Set.of(
                    "openStandaloneSessionForBoot(Lcom/openggf/game/session/EngineContext;Lcom/openggf/game/GameModule;"
                            + "Lcom/openggf/game/GameDataSource;)Lcom/openggf/game/session/GameplayModeContext;",
                    "openStandaloneSessionForBoot(Lcom/openggf/game/session/EngineContext;Lcom/openggf/game/GameModule;"
                            + "Lcom/openggf/game/GameDataSource;Lcom/openggf/game/save/SaveSessionContext;)"
                            + "Lcom/openggf/game/session/GameplayModeContext;"));
    private static final Set<String> COVARIANT_BUFFERS = Set.of(
            "java/nio/ByteBuffer", "java/nio/CharBuffer", "java/nio/FloatBuffer",
            "java/nio/IntBuffer", "java/nio/LongBuffer", "java/nio/ShortBuffer",
            "java/nio/DoubleBuffer", "java/nio/MappedByteBuffer");

    private static final Map<String, Set<String>> STATIC_API29 = Map.of(
            "java/nio/file/Path", Set.of("of(Ljava/lang/String;[Ljava/lang/String;)Ljava/nio/file/Path;",
                    "of(Ljava/net/URI;)Ljava/nio/file/Path;"),
            "java/io/OutputStream", Set.of("nullOutputStream()Ljava/io/OutputStream;"),
            "java/lang/Thread", Set.of("onSpinWait()V"),
            "java/util/Arrays", Set.of("compareUnsigned([B[B)I"),
            "java/net/URLEncoder", Set.of("encode(Ljava/lang/String;Ljava/nio/charset/Charset;)Ljava/lang/String;"),
            "java/util/concurrent/CompletableFuture", Set.of(
                    "failedFuture(Ljava/lang/Throwable;)Ljava/util/concurrent/CompletableFuture;",
                    "delayedExecutor(JLjava/util/concurrent/TimeUnit;)Ljava/util/concurrent/Executor;"),
            "java/util/HashMap", Set.of("newHashMap(I)Ljava/util/HashMap;"),
            "java/util/stream/Collectors", Set.of(
                    "toUnmodifiableSet()Ljava/util/stream/Collector;",
                    "toUnmodifiableMap(Ljava/util/function/Function;Ljava/util/function/Function;)Ljava/util/stream/Collector;")
    );

    private static final Map<String, Set<String>> INSTANCE_API29 = Map.ofEntries(
            Map.entry("java/lang/String", Set.of("formatted([Ljava/lang/Object;)Ljava/lang/String;",
                    "lines()Ljava/util/stream/Stream;")),
            Map.entry("java/lang/Class", Set.of("getPackageName()Ljava/lang/String;", "isSealed()Z")),
            Map.entry("java/time/Duration", Set.of("toSeconds()J")),
            Map.entry("java/nio/ByteBuffer", Set.of("slice(II)Ljava/nio/ByteBuffer;")),
            Map.entry("java/nio/MappedByteBuffer", Set.of("slice(II)Ljava/nio/MappedByteBuffer;")),
            Map.entry("java/io/ByteArrayOutputStream", Set.of("writeBytes([B)V",
                    "toString(Ljava/nio/charset/Charset;)Ljava/lang/String;")),
            Map.entry("java/io/InputStream", Set.of("readAllBytes()[B", "readNBytes(I)[B", "readNBytes([BII)I",
                    "skipNBytes(J)V", "transferTo(Ljava/io/OutputStream;)J")),
            Map.entry("java/util/Collection", Set.of("toArray(Ljava/util/function/IntFunction;)[Ljava/lang/Object;")),
            Map.entry("java/util/stream/Stream", Set.of("toList()Ljava/util/List;")),
            Map.entry("java/util/concurrent/ExecutorService", Set.of("close()V")),
            Map.entry("java/util/concurrent/CompletableFuture", Set.of(
                    "copy()Ljava/util/concurrent/CompletableFuture;",
                    "orTimeout(JLjava/util/concurrent/TimeUnit;)Ljava/util/concurrent/CompletableFuture;"))
    );

    private static final String INDEX_EXCEPTION = "java/lang/IndexOutOfBoundsException";

    private static boolean indexConstructor(String owner, String name, String desc) {
        return owner.equals(INDEX_EXCEPTION) && name.equals("<init>")
                && (desc.equals("(I)V") || desc.equals("(J)V"));
    }

    private record Declaration(String parent, String[] interfaces, Set<String> methods) {}

    /** Read hierarchy metadata without loading engine or library classes. Earlier archives win. */
    private static final class Hierarchy {
        private final List<ZipFile> inputs;
        private final Map<String, Declaration> classes = new HashMap<>();

        Hierarchy(ZipFile... inputs) {
            this.inputs = List.of(inputs);
        }

        private Declaration declaration(String type) {
            return classes.computeIfAbsent(type, this::read);
        }

        private Declaration read(String type) {
            String path = type + ".class";
            ZipFile input = null;
            ZipEntry entry = null;
            for (ZipFile candidate : inputs) {
                entry = candidate.getEntry(path);
                if (entry != null) {
                    input = candidate;
                    break;
                }
            }
            try (var bytes = entry == null ? ClassLoader.getPlatformClassLoader().getResourceAsStream(path)
                    : input.getInputStream(entry)) {
                if (bytes == null) return new Declaration(null, new String[0], Set.of());
                var reader = new ClassReader(bytes);
                Set<String> methods = new TreeSet<>();
                reader.accept(new ClassVisitor(Opcodes.ASM9) {
                    @Override public MethodVisitor visitMethod(int access, String name, String descriptor,
                            String signature, String[] exceptions) {
                        if ((access & (ACC_ABSTRACT | ACC_STATIC | ACC_PRIVATE)) == 0) {
                            methods.add(name + descriptor);
                        }
                        return null;
                    }
                }, ClassReader.SKIP_CODE | ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
                return new Declaration(reader.getSuperName(), reader.getInterfaces(), methods);
            } catch (IOException error) {
                throw new java.io.UncheckedIOException("Reading hierarchy for " + type, error);
            }
        }

        boolean inherits(String type, String target) {
            return inheritedFrom(type, target, new HashSet<>());
        }

        private boolean inheritedFrom(String type, String target, Set<String> visited) {
            if (type == null || !visited.add(type)) return false;
            if (type.equals(target)) return true;
            Declaration current = declaration(type);
            if (inheritedFrom(current.parent(), target, visited)) return true;
            for (String contract : current.interfaces()) {
                if (inheritedFrom(contract, target, visited)) return true;
            }
            return false;
        }

        boolean declaresEngineMethod(String type, String method) {
            var interfaces = new ArrayDeque<String>();
            // Virtual resolution checks the class chain before interface methods.
            for (String current = type; current != null; ) {
                Declaration details = declaration(current);
                if (details.methods().contains(method)) return !current.startsWith("java/");
                for (String contract : details.interfaces()) interfaces.add(contract);
                current = details.parent();
            }
            Set<String> visited = new HashSet<>();
            while (!interfaces.isEmpty()) {
                String contract = interfaces.removeFirst();
                if (contract.startsWith("java/") || !visited.add(contract)) continue;
                Declaration details = declaration(contract);
                if (details.methods().contains(method)) return true;
                for (String parent : details.interfaces()) interfaces.add(parent);
            }
            return false;
        }
    }

    private static Handle replacement(Handle call, Hierarchy hierarchy, boolean creator) {
        String owner = call.getOwner();
        String name = call.getName();
        String desc = call.getDesc();
        if (creator && owner.equals("java/lang/Class") && name.equals("isRecord") && desc.equals("()Z")) {
            return new Handle(H_INVOKESTATIC, "com/openggf/platform/Records", name, "(Ljava/lang/Class;)Z", false);
        }
        if (call.getTag() == Opcodes.H_INVOKESTATIC) {
            if (owner.equals("java/lang/Thread") && name.equals("ofVirtual")
                    && desc.equals("()Ljava/lang/Thread$Builder$OfVirtual;")) {
                return new Handle(H_INVOKESTATIC, MOD_HELPER, name, desc, false);
            }
            if (STATIC_API29.getOrDefault(owner, Set.of()).contains(name + desc)
                    || (owner.equals("java/nio/file/Files") && Set.of("readString", "writeString").contains(name))
                    || (owner.equals("java/lang/Math") && name.equals("clamp") && CLAMPS.contains(desc))) {
                return new Handle(Opcodes.H_INVOKESTATIC, HELPER, name, desc, false);
            }
            return call;
        }
        if (call.getTag() == H_NEWINVOKESPECIAL && indexConstructor(owner, name, desc)) {
            return new Handle(H_INVOKESTATIC, HELPER, "indexException",
                    desc.replace("V", "L" + INDEX_EXCEPTION + ";"), false);
        }
        if (call.getTag() != H_INVOKEVIRTUAL && call.getTag() != H_INVOKEINTERFACE
                && call.getTag() != H_INVOKESPECIAL) {
            return call;
        }
        String receiver = instanceReceiver(owner, name, desc, hierarchy);
        if (receiver == null || hierarchy.declaresEngineMethod(owner, name + desc)
                || (receiver.equals("java/util/List") && !name.equals("reversed")
                        && hierarchy.inherits(owner, "java/util/Deque"))) {
            return call;
        }
        if (call.getTag() == H_INVOKESPECIAL) {
            throw new IllegalStateException("Unsupported non-virtual call to shimmed JDK method: "
                    + owner + "." + name + desc);
        }
        return new Handle(H_INVOKESTATIC, HELPER, name, "(L" + receiver + ";" + desc.substring(1), false);
    }

    private static ClassReader retainToolEntryPoints(ClassReader reader, Set<String> methods) {
        var writer = new ClassWriter(0);
        var retained = new HashSet<String>();
        // Copy the original bodies so changes to the shared entry points reach Android.
        reader.accept(new ClassVisitor(ASM9) {
            @Override public void visit(int version, int access, String name, String signature, String parent,
                    String[] interfaces) {
                writer.visit(version, access, name, null, "java/lang/Object", null);
            }

            @Override public MethodVisitor visitMethod(int access, String name, String desc, String signature,
                    String[] exceptions) {
                if (!methods.contains(name + desc)) return null;
                if ((access & (ACC_PUBLIC | ACC_STATIC)) != (ACC_PUBLIC | ACC_STATIC)) {
                    throw new IllegalStateException("Android tool entry point must be public and static: "
                            + reader.getClassName() + "." + name + desc);
                }
                retained.add(name + desc);
                return writer.visitMethod(access, name, desc, signature, exceptions);
            }
        }, 0);
        if (!retained.equals(methods)) {
            throw new IllegalStateException("Missing Android tool entry points in " + reader.getClassName()
                    + ": found " + retained);
        }
        writer.visitEnd();
        return new ClassReader(writer.toByteArray());
    }

    private static String instanceReceiver(String owner, String name, String desc, Hierarchy hierarchy) {
        for (var api : INSTANCE_API29.entrySet()) {
            if (api.getValue().contains(name + desc) && hierarchy.inherits(owner, api.getKey())) {
                return api.getKey();
            }
        }
        if (owner.equals("java/lang/StringBuilder") && name.equals("isEmpty") && desc.equals("()Z")) {
            return "java/lang/CharSequence";
        }
        String bufferParameters = switch (name) {
            case "position", "limit" -> "(I)";
            case "clear", "flip", "mark", "reset", "rewind" -> "()";
            default -> null;
        };
        if (bufferParameters != null) {
            for (String buffer : COVARIANT_BUFFERS) {
                if (desc.equals(bufferParameters + "L" + buffer + ";") && hierarchy.inherits(owner, buffer)) {
                    return buffer;
                }
            }
        }
        if (name.equals("reversed") && desc.equals("()Ljava/util/LinkedList;")
                && hierarchy.inherits(owner, "java/util/LinkedList")) {
            return "java/util/LinkedList";
        }
        if (name.equals("reversed") && desc.equals("()Ljava/util/Deque;")
                && hierarchy.inherits(owner, "java/util/Deque")) {
            return "java/util/Deque";
        }
        if (LIST_METHODS.contains(name + desc) && hierarchy.inherits(owner, "java/util/List")) {
            return "java/util/List";
        }
        return null;
    }

    private static void verifyOverrides(String owner, Hierarchy hierarchy) {
        for (String declaring = owner; declaring != null && !declaring.startsWith("java/"); ) {
            Declaration declaration = hierarchy.declaration(declaring);
            for (String method : declaration.methods()) {
                // A superclass method can implement a JDK interface introduced by its subclass.
                int parameters = method.indexOf('(');
                String name = method.substring(0, parameters);
                String desc = method.substring(parameters);
                if (!name.startsWith("<")) {
                    String receiver = instanceReceiver(owner, name, desc, hierarchy);
                    if (receiver != null) {
                        throw new IllegalStateException("Concrete override of shimmed JDK method: "
                                + owner + "." + method + " (declared by " + declaring + ", receiver " + receiver + ")");
                    }
                }
            }
            declaring = declaration.parent();
        }
    }

    private static Object rewriteConstant(Object value, java.util.function.UnaryOperator<Handle> rewriteHandle) {
        if (value instanceof Handle handle) {
            return rewriteHandle.apply(handle);
        }
        if (value instanceof ConstantDynamic dynamic) {
            Object[] args = new Object[dynamic.getBootstrapMethodArgumentCount()];
            for (int i = 0; i < args.length; i++) {
                args[i] = rewriteConstant(dynamic.getBootstrapMethodArgument(i), rewriteHandle);
            }
            return new ConstantDynamic(dynamic.getName(), dynamic.getDescriptor(),
                    rewriteHandle.apply(dynamic.getBootstrapMethod()), args);
        }
        return value;
    }

    /** A javac ObjectMethods call site. Its arguments describe the actual fields and their order. */
    private record RecordMethod(String owner, String operation, String descriptor, List<Handle> fields) {
        private static final Map<String, String> SIGNATURES = Map.of(
                "equals", "Ljava/lang/Object;)Z", "hashCode", ")I", "toString", ")Ljava/lang/String;");

        static RecordMethod match(String owner, String operation, String descriptor, Handle bootstrap, Object[] args) {
            String suffix = SIGNATURES.get(operation);
            if (suffix == null || !descriptor.equals("(L" + owner + ";" + suffix)
                    || bootstrap.getTag() != H_INVOKESTATIC
                    || !bootstrap.getOwner().equals("java/lang/runtime/ObjectMethods")
                    || !bootstrap.getName().equals("bootstrap")
                    || args.length < 2 || !Type.getObjectType(owner).equals(args[0])
                    || !(args[1] instanceof String names)) return null;
            List<Handle> fields = new ArrayList<>();
            for (int i = 2; i < args.length; i++) {
                if (!(args[i] instanceof Handle field) || field.getTag() != H_GETFIELD
                        || !field.getOwner().equals(owner)) return null;
                fields.add(field);
            }
            // Only lower the javac shape, including names used by ObjectMethods.toString.
            if (!names.equals(String.join(";", fields.stream().map(Handle::getName).toList()))) return null;
            return new RecordMethod(owner, operation, descriptor, fields);
        }

        void emit(MethodVisitor method) {
            method.visitCode();
            switch (operation) {
                case "equals" -> compare(method);
                case "hashCode" -> hash(method);
                case "toString" -> stringify(method);
                default -> throw new AssertionError(operation);
            }
            method.visitEnd();
        }

        private void compare(MethodVisitor method) {
            Label equal = new Label();
            Label different = new Label();
            method.visitVarInsn(ALOAD, 0);
            method.visitVarInsn(ALOAD, 1);
            method.visitJumpInsn(IF_ACMPEQ, equal);
            method.visitVarInsn(ALOAD, 1);
            method.visitTypeInsn(INSTANCEOF, owner);
            method.visitJumpInsn(IFEQ, different);
            method.visitVarInsn(ALOAD, 1);
            method.visitTypeInsn(CHECKCAST, owner);
            method.visitVarInsn(ASTORE, 2);
            // ObjectMethods' guard chain visits components in reverse declaration order.
            for (Handle field : fields.reversed()) {
                read(method, field, 0);
                read(method, field, 2);
                switch (Type.getType(field.getDesc()).getSort()) {
                    case Type.OBJECT, Type.ARRAY -> {
                        method.visitMethodInsn(INVOKESTATIC, "java/util/Objects", "equals",
                                "(Ljava/lang/Object;Ljava/lang/Object;)Z", false);
                        method.visitJumpInsn(IFEQ, different);
                    }
                    case Type.LONG -> {
                        method.visitInsn(LCMP);
                        method.visitJumpInsn(IFNE, different);
                    }
                    case Type.FLOAT, Type.DOUBLE -> {
                        String type = field.getDesc();
                        method.visitMethodInsn(INVOKESTATIC, type.equals("F") ? "java/lang/Float" : "java/lang/Double",
                                "compare", "(" + type + type + ")I", false);
                        method.visitJumpInsn(IFNE, different);
                    }
                    default -> method.visitJumpInsn(IF_ICMPNE, different);
                }
            }
            method.visitLabel(equal);
            method.visitFrame(F_SAME, 0, null, 0, null);
            method.visitInsn(ICONST_1);
            method.visitInsn(IRETURN);
            method.visitLabel(different);
            method.visitFrame(F_SAME, 0, null, 0, null);
            method.visitInsn(ICONST_0);
            method.visitInsn(IRETURN);
            method.visitMaxs(4, 3);
        }

        private void hash(MethodVisitor method) {
            method.visitInsn(ICONST_0);
            for (Handle field : fields) {
                method.visitIntInsn(BIPUSH, 31);
                method.visitInsn(IMUL);
                read(method, field, 0);
                String wrapper = switch (Type.getType(field.getDesc()).getSort()) {
                    case Type.BOOLEAN -> "java/lang/Boolean";
                    case Type.LONG -> "java/lang/Long";
                    case Type.FLOAT -> "java/lang/Float";
                    case Type.DOUBLE -> "java/lang/Double";
                    case Type.OBJECT, Type.ARRAY -> "java/util/Objects";
                    default -> null; // Byte, short, char and int hash to their int value.
                };
                if (wrapper != null) {
                    String argument = wrapper.equals("java/util/Objects") ? "Ljava/lang/Object;" : field.getDesc();
                    method.visitMethodInsn(INVOKESTATIC, wrapper, "hashCode", "(" + argument + ")I", false);
                }
                method.visitInsn(IADD);
            }
            method.visitInsn(IRETURN);
            method.visitMaxs(3, 1);
        }

        private void stringify(MethodVisitor method) {
            String builder = "java/lang/StringBuilder";
            method.visitTypeInsn(NEW, builder);
            method.visitInsn(DUP);
            method.visitLdcInsn(Type.getObjectType(owner));
            method.visitMethodInsn(INVOKEVIRTUAL, "java/lang/Class", "getSimpleName", "()Ljava/lang/String;", false);
            method.visitMethodInsn(INVOKESPECIAL, builder, "<init>", "(Ljava/lang/String;)V", false);
            for (int index = 0; index < fields.size(); index++) {
                Handle field = fields.get(index);
                method.visitLdcInsn((index == 0 ? "[" : ", ") + field.getName() + "=");
                append(method, "Ljava/lang/String;");
                read(method, field, 0);
                String argument = switch (Type.getType(field.getDesc()).getSort()) {
                    case Type.ARRAY, Type.OBJECT -> "Ljava/lang/Object;";
                    case Type.BYTE, Type.SHORT -> "I";
                    default -> field.getDesc();
                };
                append(method, argument);
            }
            method.visitLdcInsn(fields.isEmpty() ? "[]" : "]");
            append(method, "Ljava/lang/String;");
            method.visitMethodInsn(INVOKEVIRTUAL, builder, "toString", "()Ljava/lang/String;", false);
            method.visitInsn(ARETURN);
            method.visitMaxs(3, 1);
        }

        private static void append(MethodVisitor method, String argument) {
            method.visitMethodInsn(INVOKEVIRTUAL, "java/lang/StringBuilder", "append",
                    "(" + argument + ")Ljava/lang/StringBuilder;", false);
        }

        private static void read(MethodVisitor method, Handle field, int slot) {
            method.visitVarInsn(ALOAD, slot);
            method.visitFieldInsn(GETFIELD, field.getOwner(), field.getName(), field.getDesc());
        }
    }

    private record Bridge(Handle target, String descriptor) {}

    private static final Remapper ANDROID_TYPES = new Remapper(ASM9) {
        @Override public String map(String internalName) {
            return switch (internalName) {
                case "java/lang/ScopedValue" -> "com/openggf/platform/android/AndroidScopedValue";
                case "java/lang/ScopedValue$Carrier" -> "com/openggf/platform/android/AndroidScopedValue$Carrier";
                case "java/lang/ScopedValue$CallableOp" -> "com/openggf/platform/android/AndroidScopedValue$CallableOp";
                case "java/util/HexFormat" -> MOD_HELPER + "$Hex";
                case "java/lang/Thread$Builder$OfVirtual" -> MOD_HELPER + "$Worker";
                default -> internalName;
            };
        }
    };

    // Native record annotations crash the Android 14 collector during scene entry.
    // Retain java.lang.Record, accessors and the canonical constructor.
    // IndexedRecords reads the ordered names directly from the defining class.
    private static ClassVisitor creatorRecord(ClassVisitor target) {
        return new ClassVisitor(ASM9, target) {
            private final List<String> names = new ArrayList<>();

            @Override public void visit(int version, int access, String name, String signature,
                    String parent, String[] interfaces) {
                super.visit(version, access & ~ACC_RECORD, name, signature, parent, interfaces);
            }

            @Override public RecordComponentVisitor visitRecordComponent(String name, String desc, String signature) {
                names.add(name);
                return null;
            }

            @Override public void visitEnd() {
                var annotation = super.visitAnnotation("Lcom/openggf/platform/IndexedRecords$Components;", true);
                var values = annotation.visitArray("value");
                for (String name : names) values.visit(null, name);
                values.visitEnd();
                annotation.visitEnd();
                super.visitEnd();
            }
        };
    }

    private static byte[] rewrite(ClassReader reader, Hierarchy hierarchy, boolean creator) {
        var writer = new ClassWriter(0);
        var remapped = new ClassRemapper(writer, ANDROID_TYPES);
        boolean isInterface = (reader.getAccess() & Opcodes.ACC_INTERFACE) != 0;
        Map<Bridge, Handle> bridges = new LinkedHashMap<>();
        Map<RecordMethod, String> recordMethods = new LinkedHashMap<>();
        boolean isRecord = "java/lang/Record".equals(reader.getSuperName());
        java.util.function.BiFunction<Handle, Type, Handle> rewriteHandle = (original, capturedReceiver) -> {
            Handle target = replacement(original, hierarchy, creator);
            if (target == original || original.getTag() == H_INVOKESTATIC
                    || original.getTag() == H_NEWINVOKESPECIAL) {
                return target;
            }
            // Javac may name a superclass in the method handle while the lambda
            // captures its subclass. LambdaMetafactory requires that exact type.
            Type receiver = capturedReceiver == null ? Type.getObjectType(original.getOwner()) : capturedReceiver;
            String descriptor = "(" + receiver.getDescriptor() + original.getDesc().substring(1);
            return bridges.computeIfAbsent(new Bridge(target, descriptor), key -> new Handle(Opcodes.H_INVOKESTATIC,
                    reader.getClassName(), "$openggfAndroid$" + bridges.size(), descriptor, isInterface));
        };
        var target = creator && isRecord ? creatorRecord(remapped) : remapped;
        reader.accept(new ClassVisitor(Opcodes.ASM9, target) {
            @Override public MethodVisitor visitMethod(int access, String name, String descriptor,
                    String signature, String[] exceptions) {
                if ("com/openggf/game/sonic3k/Sonic3kHostedEntry".equals(reader.getClassName())
                        && "loadFactoryTargets".equals(name) && "()V".equals(descriptor)) {
                    MethodVisitor stub = super.visitMethod(access, name, descriptor, signature, exceptions);
                    stub.visitCode();
                    stub.visitInsn(RETURN);
                    stub.visitMaxs(0, 0);
                    stub.visitEnd();
                    return null;
                }
                return new MethodVisitor(Opcodes.ASM9, super.visitMethod(access, name, descriptor, signature, exceptions)) {
                    @Override public void visitMethodInsn(int opcode, String owner, String called,
                            String desc, boolean isInterface) {
                        if (opcode == INVOKESPECIAL && indexConstructor(owner, called, desc)) {
                            super.visitMethodInsn(INVOKESTATIC, HELPER, "indexMessage",
                                    desc.replace("V", "Ljava/lang/String;"), false);
                            super.visitMethodInsn(opcode, owner, called, "(Ljava/lang/String;)V", isInterface);
                            return;
                        }
                        int tag = switch (opcode) {
                            case INVOKESTATIC -> H_INVOKESTATIC;
                            case INVOKEVIRTUAL -> H_INVOKEVIRTUAL;
                            case INVOKEINTERFACE -> H_INVOKEINTERFACE;
                            case INVOKESPECIAL -> H_INVOKESPECIAL;
                            default -> throw new IllegalArgumentException("Unexpected invocation opcode " + opcode);
                        };
                        var before = new Handle(tag, owner, called, desc, isInterface);
                        var after = replacement(before, hierarchy, creator);
                        if (after == before) {
                            super.visitMethodInsn(opcode, owner, called, desc, isInterface);
                        } else {
                            super.visitMethodInsn(INVOKESTATIC, after.getOwner(), after.getName(), after.getDesc(), false);
                        }
                    }

                    @Override public void visitInvokeDynamicInsn(String name, String descriptor, Handle bootstrap,
                            Object... args) {
                        if (isRecord) {
                            var record = RecordMethod.match(reader.getClassName(), name, descriptor, bootstrap, args);
                            if (record != null) {
                                String helper = recordMethods.computeIfAbsent(record,
                                        unused -> "$openggfRecord$" + recordMethods.size());
                                super.visitMethodInsn(INVOKESTATIC, reader.getClassName(), helper, descriptor, false);
                                return;
                            }
                        }
                        Type[] captured = Type.getArgumentTypes(descriptor);
                        boolean lambda = bootstrap.getOwner().equals("java/lang/invoke/LambdaMetafactory");
                        for (int i = 0; i < args.length; i++) {
                            Type receiver = lambda && i == 1 && captured.length > 0 ? captured[0] : null;
                            args[i] = rewriteConstant(args[i], handle -> rewriteHandle.apply(handle, receiver));
                        }
                        super.visitInvokeDynamicInsn(name, descriptor, rewriteHandle.apply(bootstrap, null), args);
                    }

                    @Override public void visitLdcInsn(Object value) {
                        super.visitLdcInsn(rewriteConstant(value, handle -> rewriteHandle.apply(handle, null)));
                    }
                };
            }
            @Override public void visitEnd() {
                for (var entry : bridges.entrySet()) {
                    Handle bridge = entry.getValue();
                    Handle target = entry.getKey().target();
                    int visibility = isInterface ? Opcodes.ACC_PUBLIC : Opcodes.ACC_PRIVATE;
                    var method = super.visitMethod(visibility | Opcodes.ACC_STATIC | Opcodes.ACC_SYNTHETIC,
                            bridge.getName(), bridge.getDesc(), null, null);
                    method.visitCode();
                    int slots = 0;
                    for (Type argument : Type.getArgumentTypes(bridge.getDesc())) {
                        method.visitVarInsn(argument.getOpcode(Opcodes.ILOAD), slots);
                        slots += argument.getSize();
                    }
                    method.visitMethodInsn(Opcodes.INVOKESTATIC, target.getOwner(), target.getName(),
                            target.getDesc(), false);
                    Type result = Type.getReturnType(bridge.getDesc());
                    method.visitInsn(result.getOpcode(Opcodes.IRETURN));
                    method.visitMaxs(Math.max(slots, result.getSize()), slots);
                    method.visitEnd();
                }
                recordMethods.forEach((record, helper) -> record.emit(super.visitMethod(
                        ACC_PRIVATE | ACC_STATIC | ACC_SYNTHETIC, helper, record.descriptor(), null, null)));
                super.visitEnd();
            }
        }, 0);
        return writer.toByteArray();
    }

    private static void put(ZipOutputStream archive, String name, byte[] data) throws IOException {
        var entry = new ZipEntry(name);
        // One millisecond avoids ZipEntry's unset sentinel without changing the DOS timestamp.
        entry.setTimeLocal(LocalDateTime.of(1980, 1, 1, 0, 0, 0, 1_000_000));
        archive.putNextEntry(entry);
        archive.write(data);
        archive.closeEntry();
    }

    /**
     * Whole JDK types replaced by a helper only have the methods the helper declares. A call to
     * any other method would package cleanly and then crash on the device.
     */
    private static final class Replacements {
        private static final Set<String> OBJECT_METHODS = Set.of("equals(Ljava/lang/Object;)Z", "hashCode()I",
                "toString()Ljava/lang/String;", "getClass()Ljava/lang/Class;");
        private final java.util.function.Function<String, byte[]> classes;
        private final Map<String, Set<String>> methods = new HashMap<>();

        Replacements(java.util.function.Function<String, byte[]> classes) { this.classes = classes; }

        void verify(String caller, String owner, String name, String desc) {
            if (!owner.startsWith("com/openggf/platform/android/Android") || owner.equals(caller)
                    || OBJECT_METHODS.contains(name + desc)) return;
            if (!methods.computeIfAbsent(owner, this::declared).contains(name + desc)) {
                throw new IllegalStateException(caller + " calls a method the Android replacement does not have: "
                        + owner + "." + name + desc);
            }
        }

        private Set<String> declared(String type) {
            Set<String> found = new HashSet<>();
            byte[] data = classes.apply(type);
            if (data != null) {
                new ClassReader(data).accept(new ClassVisitor(ASM9) {
                    @Override public MethodVisitor visitMethod(int access, String name, String desc,
                            String signature, String[] exceptions) {
                        found.add(name + desc);
                        return null;
                    }
                }, ClassReader.SKIP_CODE | ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
            }
            return found;
        }
    }

    private static Set<String> classReferences(ClassReader reader, Replacements replacements) {
        Set<String> references = new TreeSet<>();
        var collector = new Remapper(ASM9) {
            @Override public String map(String type) {
                references.add(type);
                return type;
            }

            @Override public String mapMethodName(String owner, String name, String desc) {
                replacements.verify(reader.getClassName(), owner, name, desc);
                Set<String> entryPoints = TOOL_ENTRY_POINTS.get(owner);
                if (entryPoints != null && !entryPoints.contains(name + desc)) {
                    throw new IllegalStateException(reader.getClassName() + " references desktop tool method "
                            + owner + "." + name + desc);
                }
                return name;
            }

            @Override public String mapFieldName(String owner, String name, String desc) {
                if (TOOL_ENTRY_POINTS.containsKey(owner)) {
                    throw new IllegalStateException(reader.getClassName() + " references desktop tool field "
                            + owner + "." + name);
                }
                return name;
            }
        };
        // ClassRemapper traverses descriptors, signatures, frames, annotations and instructions,
        // including bootstrap arguments. The downstream writer makes every visitor available.
        reader.accept(new ClassRemapper(new ClassWriter(0), collector), ClassReader.SKIP_DEBUG);
        return references;
    }

    private static Set<String> serviceReferences(String name, byte[] data) {
        Set<String> references = new TreeSet<>();
        references.add(name.substring("META-INF/services/".length()).replace('.', '/'));
        for (String line : new String(data, StandardCharsets.UTF_8).lines().toList()) {
            int comment = line.indexOf('#');
            String provider = (comment < 0 ? line : line.substring(0, comment)).strip();
            if (!provider.isEmpty()) references.add(provider.replace('.', '/'));
        }
        return references;
    }

    /**
     * Mod mode: apply the engine's API rewrites to one creator package's classes, linked
     * against the packaged Android engine. Writes only the package's own classes, with the
     * same names, and refuses references the Android engine does not provide.
     */
    private static void rewriteMod(Path classes, Path engineJar, Path destination) throws IOException {
        try (var input = new ZipFile(classes.toFile());
             var engine = new ZipFile(engineJar.toFile());
             var output = new ZipOutputStream(new BufferedOutputStream(Files.newOutputStream(destination)))) {
            Hierarchy hierarchy = new Hierarchy(input, engine);
            var replacements = new Replacements(type -> {
                var entry = engine.getEntry(type + ".class");
                if (entry == null) return null;
                try (var stream = engine.getInputStream(entry)) {
                    return stream.readAllBytes();
                } catch (IOException error) {
                    throw new java.io.UncheckedIOException("Reading " + type, error);
                }
            });
            Set<String> missing = new TreeSet<>();
            for (var entry : input.stream().sorted(java.util.Comparator.comparing(ZipEntry::getName)).toList()) {
                String name = entry.getName();
                if (entry.isDirectory()) continue;
                if (!name.endsWith(".class") || name.startsWith("META-INF/") || name.equals("module-info.class")) {
                    throw new IllegalStateException("Mod rewrite accepts only package classes: " + name);
                }
                byte[] data;
                try (var stream = input.getInputStream(entry)) {
                    data = stream.readAllBytes();
                }
                var reader = new ClassReader(data);
                if (!name.equals(reader.getClassName() + ".class")) {
                    throw new IllegalStateException("Class entry does not match its name: " + name);
                }
                if (engine.getEntry(name) != null) {
                    throw new IllegalStateException("Mod class collides with the Android engine: " + name);
                }
                verifyOverrides(reader.getClassName(), hierarchy);
                data = rewrite(reader, hierarchy, true);
                for (String ref : classReferences(new ClassReader(data), replacements)) {
                    if (input.getEntry(ref + ".class") != null) continue;
                    if (ref.startsWith("org/lwjgl/")
                            || (ref.startsWith("com/openggf/") && engine.getEntry(ref + ".class") == null)) {
                        missing.add(ref + " (referenced by " + reader.getClassName() + ")");
                    }
                }
                put(output, name, data);
            }
            if (!missing.isEmpty()) {
                throw new IllegalStateException("Types unavailable in the Android engine:\n  "
                        + String.join("\n  ", missing));
            }
        }
    }

    public static void main(String[] args) throws IOException {
        if (args.length == 4 && args[0].equals("--mod")) {
            rewriteMod(Path.of(args[1]), Path.of(args[2]), Path.of(args[3]));
            return;
        }
        try (var input = new ZipFile(args[0]);
             var output = new ZipOutputStream(new BufferedOutputStream(Files.newOutputStream(Path.of(args[2]))))) {
            // PackageRecords reads this temporary engine archive next and
            // compresses the deliverable. Keep the separate --mod path intact.
            output.setLevel(Deflater.NO_COMPRESSION);
            Hierarchy hierarchy = new Hierarchy(input);
            Path helper = Path.of(args[1]);
            var replacements = new Replacements(type -> {
                Path file = helper.resolve(type + ".class");
                try {
                    return Files.isRegularFile(file) ? Files.readAllBytes(file) : null;
                } catch (IOException error) {
                    throw new java.io.UncheckedIOException("Reading " + type, error);
                }
            });
            Map<String, ZipEntry> included = new LinkedHashMap<>();
            Map<String, ZipEntry> excluded = new LinkedHashMap<>();
            for (var entry : input.stream().toList()) {
                String name = entry.getName();
                if (name.equals(DESKTOP_CALLERS + ".class") || name.startsWith(DESKTOP_CALLERS + "$")) continue;
                if (name.endsWith(".class") && EXCLUDED.matcher(name.substring(0, name.length() - 6)).matches()) {
                    excluded.put(entry.getName(), entry);
                } else {
                    included.put(entry.getName(), entry);
                }
            }
            var pending = new ArrayDeque<>(included.keySet());
            while (!pending.isEmpty()) {
                String name = pending.removeFirst();
                byte[] data;
                try (var stream = input.getInputStream(included.get(name))) {
                    data = stream.readAllBytes();
                }
                Set<String> refs = Set.of();
                if (name.endsWith(".class")) {
                    var reader = new ClassReader(data);
                    Set<String> entryPoints = TOOL_ENTRY_POINTS.get(reader.getClassName());
                    if (entryPoints != null) reader = retainToolEntryPoints(reader, entryPoints);
                    verifyOverrides(reader.getClassName(), hierarchy);
                    data = rewrite(reader, hierarchy, false);
                    refs = classReferences(new ClassReader(data), replacements);
                    if (!reader.getClassName().equals("com/openggf/graphics/text/OpenTypeFace")
                            && refs.stream().anyMatch(ref -> ref.startsWith("org/lwjgl/"))) {
                        throw new IllegalStateException("Unexpected LWJGL reference in " + reader.getClassName());
                    }
                } else if (name.startsWith("META-INF/services/")) {
                    refs = serviceReferences(name, data);
                }
                for (String ref : refs) {
                    String needed = ref + ".class";
                    var entry = excluded.remove(needed);
                    if (entry != null) {
                        System.out.println("Retaining " + needed + " referenced by " + name);
                        included.put(needed, entry);
                        pending.add(needed);
                    }
                }
                put(output, name, data);
            }
            try (var paths = Files.walk(helper)) {
                for (var path : paths.filter(Files::isRegularFile).sorted().toList()) {
                    String name = helper.relativize(path).toString().replace('\\', '/');
                    if (included.containsKey(name)) {
                        throw new IllegalStateException("Android helper duplicates packaged entry: " + name);
                    }
                    put(output, name, Files.readAllBytes(path));
                }
            }
        }
    }
}
