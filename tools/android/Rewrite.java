import java.io.BufferedOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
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
    private static final Set<String> LISTS = Set.of("List", "ArrayList", "AbstractList",
            "AbstractSequentialList", "Vector", "Stack", "LinkedList");
    private static final Set<String> DEQUES = Set.of("Deque", "ArrayDeque", "LinkedList",
            "concurrent/BlockingDeque", "concurrent/LinkedBlockingDeque", "concurrent/ConcurrentLinkedDeque");
    private static final Pattern EXCLUDED = Pattern.compile(
            "com/openggf/(?:tools|bench|platform/desktop)/[A-Za-z0-9_$/]+");

    private static Handle replacement(Handle call) {
        String owner = call.getOwner();
        String name = call.getName();
        String desc = call.getDesc();
        if (call.getTag() == Opcodes.H_INVOKESTATIC) {
            if (owner.equals("java/nio/file/Files") && Set.of("readString", "writeString").contains(name)) {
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
        } else if (owner.startsWith("java/util/")) {
            String type = owner.substring("java/util/".length());
            if (DEQUES.contains(type) && name.equals("reversed") && desc.equals("()Ljava/util/Deque;")) {
                receiver = "java/util/Deque";
            } else if (LISTS.contains(type) && (!DEQUES.contains(type) || name.equals("reversed"))) {
                boolean matches = switch (name) {
                    case "getFirst", "getLast", "removeFirst", "removeLast" -> desc.equals("()Ljava/lang/Object;");
                    case "addFirst", "addLast" -> desc.equals("(Ljava/lang/Object;)V");
                    case "reversed" -> desc.equals("()Ljava/util/List;");
                    default -> false;
                };
                if (matches) {
                    receiver = "java/util/List";
                }
            }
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

    private static byte[] rewrite(byte[] bytes) {
        var writer = new ClassWriter(0);
        var reader = new ClassReader(bytes);
        boolean isInterface = (reader.getAccess() & Opcodes.ACC_INTERFACE) != 0;
        Map<Handle, Handle> bridges = new LinkedHashMap<>();
        java.util.function.UnaryOperator<Handle> rewriteHandle = original -> {
            Handle target = replacement(original);
            if (target == original || original.getTag() == Opcodes.H_INVOKESTATIC) {
                return target;
            }
            // A bound lambda requires the exact captured receiver type in its implementation handle.
            String descriptor = "(L" + original.getOwner() + ";" + original.getDesc().substring(1);
            return bridges.computeIfAbsent(original, key -> new Handle(Opcodes.H_INVOKESTATIC,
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
                        var after = replacement(before);
                        if (after == before) {
                            super.visitMethodInsn(opcode, owner, called, desc, isInterface);
                        } else {
                            super.visitMethodInsn(Opcodes.INVOKESTATIC, after.getOwner(), called, after.getDesc(), false);
                        }
                    }

                    @Override public void visitInvokeDynamicInsn(String name, String descriptor, Handle bootstrap,
                            Object... args) {
                        for (int i = 0; i < args.length; i++) {
                            args[i] = rewriteConstant(args[i], rewriteHandle);
                        }
                        super.visitInvokeDynamicInsn(name, descriptor, rewriteHandle.apply(bootstrap), args);
                    }

                    @Override public void visitLdcInsn(Object value) {
                        super.visitLdcInsn(rewriteConstant(value, rewriteHandle));
                    }
                };
            }
            @Override public void visitEnd() {
                for (var entry : bridges.entrySet()) {
                    Handle bridge = entry.getValue();
                    Handle target = replacement(entry.getKey());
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
                put(output, name, name.endsWith(".class") ? rewrite(data) : data);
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
