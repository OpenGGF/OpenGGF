import java.io.BufferedOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;
import org.objectweb.asm.*;

class Rewrite {
    private static final String HELPER = "com/openggf/platform/android/AndroidCompat";
    private static final Set<String> LIST_METHODS = Set.of(
            "getFirst()Ljava/lang/Object;", "getLast()Ljava/lang/Object;",
            "removeFirst()Ljava/lang/Object;", "removeLast()Ljava/lang/Object;",
            "addFirst(Ljava/lang/Object;)V", "addLast(Ljava/lang/Object;)V",
            "reversed()Ljava/util/List;");
    private static final Set<String> CLAMPS = Set.of("(JII)I", "(JJJ)J", "(FFF)F", "(DDD)D");
    private static final Pattern EXCLUDED = Pattern.compile(
            "com/openggf/(?:tools|bench|platform/desktop)/[A-Za-z0-9_$/]+");

    private record Declaration(String parent, String[] interfaces, Set<String> methods) {}

    /** Read hierarchy metadata without loading engine or library classes. */
    private static final class Hierarchy {
        private final ZipFile input;
        private final Map<String, Declaration> classes = new HashMap<>();

        Hierarchy(ZipFile input) {
            this.input = input;
        }

        private Declaration declaration(String type) {
            return classes.computeIfAbsent(type, this::read);
        }

        private Declaration read(String type) {
            String path = type + ".class";
            var entry = input.getEntry(path);
            try (var bytes = entry == null ? ClassLoader.getPlatformClassLoader().getResourceAsStream(path)
                    : input.getInputStream(entry)) {
                if (bytes == null) return new Declaration(null, new String[0], Set.of());
                var reader = new ClassReader(bytes);
                Set<String> methods = new HashSet<>();
                reader.accept(new ClassVisitor(Opcodes.ASM9) {
                    @Override public MethodVisitor visitMethod(int access, String name, String descriptor,
                            String signature, String[] exceptions) {
                        methods.add(name + descriptor);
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

    private static Handle replacement(Handle call, Hierarchy hierarchy) {
        String owner = call.getOwner();
        String name = call.getName();
        String desc = call.getDesc();
        if (call.getTag() == Opcodes.H_INVOKESTATIC) {
            if ((owner.equals("java/nio/file/Files") && Set.of("readString", "writeString").contains(name))
                    || (owner.equals("java/lang/Math") && name.equals("clamp") && CLAMPS.contains(desc))) {
                return new Handle(Opcodes.H_INVOKESTATIC, HELPER, name, desc, false);
            }
            return call;
        }
        String receiver = null;
        if (owner.equals("java/lang/StringBuilder") && name.equals("isEmpty") && desc.equals("()Z")) {
            receiver = "java/lang/CharSequence";
        } else if (Set.of("java/nio/ByteBuffer", "java/nio/CharBuffer", "java/nio/FloatBuffer",
                "java/nio/IntBuffer", "java/nio/LongBuffer", "java/nio/ShortBuffer",
                "java/nio/DoubleBuffer").contains(owner)) {
            String parameters = switch (name) {
                case "position", "limit" -> "(I)";
                case "clear", "flip", "mark", "reset", "rewind" -> "()";
                default -> "";
            };
            if (!parameters.isEmpty() && desc.equals(parameters + "L" + owner + ";")) {
                receiver = owner;
            }
        } else if (name.equals("reversed") && desc.equals("()Ljava/util/Deque;")
                && hierarchy.inherits(owner, "java/util/Deque")
                && !hierarchy.declaresEngineMethod(owner, name + desc)) {
            receiver = "java/util/Deque";
        } else if (LIST_METHODS.contains(name + desc)
                && hierarchy.inherits(owner, "java/util/List")
                && (name.equals("reversed") || !hierarchy.inherits(owner, "java/util/Deque"))
                && !hierarchy.declaresEngineMethod(owner, name + desc)) {
            receiver = "java/util/List";
        }
        if (receiver == null) {
            return call;
        }
        return new Handle(Opcodes.H_INVOKESTATIC, HELPER, name, "(L" + receiver + ";" + desc.substring(1), false);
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

    private record Bridge(Handle target, String descriptor) {}

    private static byte[] rewrite(byte[] bytes, Hierarchy hierarchy) {
        var writer = new ClassWriter(0);
        var reader = new ClassReader(bytes);
        boolean isInterface = (reader.getAccess() & Opcodes.ACC_INTERFACE) != 0;
        Map<Bridge, Handle> bridges = new LinkedHashMap<>();
        java.util.function.BiFunction<Handle, Type, Handle> rewriteHandle = (original, capturedReceiver) -> {
            Handle target = replacement(original, hierarchy);
            if (target == original || original.getTag() == Opcodes.H_INVOKESTATIC) {
                return target;
            }
            // Javac may name a superclass in the method handle while the lambda
            // captures its subclass. LambdaMetafactory requires that exact type.
            Type receiver = capturedReceiver == null ? Type.getObjectType(original.getOwner()) : capturedReceiver;
            String descriptor = "(" + receiver.getDescriptor() + original.getDesc().substring(1);
            return bridges.computeIfAbsent(new Bridge(target, descriptor), key -> new Handle(Opcodes.H_INVOKESTATIC,
                    reader.getClassName(), "$openggfAndroid$" + bridges.size(), descriptor, isInterface));
        };
        reader.accept(new ClassVisitor(Opcodes.ASM9, writer) {
            @Override public MethodVisitor visitMethod(int access, String name, String descriptor,
                    String signature, String[] exceptions) {
                return new MethodVisitor(Opcodes.ASM9, super.visitMethod(access, name, descriptor, signature, exceptions)) {
                    @Override public void visitMethodInsn(int opcode, String owner, String called,
                            String desc, boolean isInterface) {
                        var before = new Handle(opcode == Opcodes.INVOKESTATIC ? Opcodes.H_INVOKESTATIC
                                : Opcodes.H_INVOKEVIRTUAL, owner, called, desc, isInterface);
                        var after = replacement(before, hierarchy);
                        if (after == before) {
                            super.visitMethodInsn(opcode, owner, called, desc, isInterface);
                        } else {
                            super.visitMethodInsn(Opcodes.INVOKESTATIC, after.getOwner(), called, after.getDesc(), false);
                        }
                    }

                    @Override public void visitInvokeDynamicInsn(String name, String descriptor, Handle bootstrap,
                            Object... args) {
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
                super.visitEnd();
            }
        }, 0);
        return writer.toByteArray();
    }

    private static void put(ZipOutputStream archive, String name, byte[] data) throws IOException {
        var entry = new ZipEntry(name);
        entry.setTime(0);
        archive.putNextEntry(entry);
        archive.write(data);
        archive.closeEntry();
    }

    public static void main(String[] args) throws IOException {
        try (var input = new ZipFile(args[0]);
             var output = new ZipOutputStream(new BufferedOutputStream(Files.newOutputStream(Path.of(args[2]))))) {
            Hierarchy hierarchy = new Hierarchy(input);
            Map<String, ZipEntry> included = new LinkedHashMap<>();
            Map<String, ZipEntry> excluded = new LinkedHashMap<>();
            for (var entry : input.stream().toList()) {
                if (EXCLUDED.matcher(entry.getName().replaceFirst("\\.class$", "")).matches()) {
                    excluded.put(entry.getName(), entry);
                } else {
                    included.put(entry.getName(), entry);
                }
            }
            var pending = new ArrayDeque<>(included.keySet());
            while (!pending.isEmpty()) {
                String name = pending.removeFirst();
                byte[] data = input.getInputStream(included.get(name)).readAllBytes();
                if (name.endsWith(".class") || name.startsWith("META-INF/services/")) {
                    // Internal names occur verbatim in class-pool UTF-8 strings, including descriptors.
                    var refs = EXCLUDED.matcher(new String(data, StandardCharsets.ISO_8859_1).replace('.', '/'));
                    while (refs.find()) {
                        String needed = refs.group() + ".class";
                        var entry = excluded.remove(needed);
                        if (entry != null) {
                            System.out.println("Retaining " + needed + " referenced by " + name);
                            included.put(needed, entry);
                            pending.add(needed);
                        }
                    }
                }
                put(output, name, name.endsWith(".class") ? rewrite(data, hierarchy) : data);
            }
            Path helper = Path.of(args[1]);
            try (var paths = Files.walk(helper)) {
                for (var path : paths.filter(Files::isRegularFile).sorted().toList()) {
                    put(output, helper.relativize(path).toString().replace('\\', '/'), Files.readAllBytes(path));
                }
            }
        }
    }
}
