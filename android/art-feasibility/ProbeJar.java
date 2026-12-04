import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;
import org.objectweb.asm.*;

/// Applies ART-only adapters to a disposable copy of the packaged engine.
class ProbeJar {
    private static final String COMPAT = "com/openggf/android/artprobe/ArtCompat";
    private static byte[] rewrite(byte[] bytes, StringBuilder nests) {
        ClassReader reader = new ClassReader(bytes);
        ClassWriter writer = new ClassWriter(0);
        reader.accept(new ClassVisitor(Opcodes.ASM9, writer) {
            @Override public void visitNestHost(String host) {
                nests.append(reader.getClassName().replace('/', '.')).append('=')
                        .append(host.replace('/', '.')).append('\n');
                super.visitNestHost(host);
            }

            @Override public MethodVisitor visitMethod(int access, String name, String desc,
                    String signature, String[] exceptions) {
                return new MethodVisitor(Opcodes.ASM9, super.visitMethod(access, name, desc, signature, exceptions)) {
                    @Override public void visitMethodInsn(int opcode, String owner, String name, String desc, boolean itf) {
                        if (owner.equals("com/openggf/game/sonic1/objects/Sonic1RingSpawnList")
                                && name.equals("getFirst") && desc.equals("()Ljava/lang/Object;")) {
                            super.visitMethodInsn(Opcodes.INVOKESTATIC, "com/openggf/platform/android/AndroidCompat",
                                    name, "(Ljava/util/List;)Ljava/lang/Object;", false);
                        } else if (owner.equals("java/lang/Class") && name.equals("getNestHost")) {
                            super.visitMethodInsn(Opcodes.INVOKESTATIC, COMPAT, name,
                                    "(Ljava/lang/Class;)Ljava/lang/Class;", false);
                        } else if (owner.equals("java/lang/Math") && name.equals("clamp")) {
                            super.visitMethodInsn(Opcodes.INVOKESTATIC, COMPAT, name, desc, false);
                        } else {
                            super.visitMethodInsn(opcode, owner, name, desc, itf);
                        }
                    }
                };
            }
        }, 0);
        return writer.toByteArray();
    }

    public static void main(String[] args) throws Exception {
        try (ZipFile input = new ZipFile(args[0]);
             ZipOutputStream output = new ZipOutputStream(Files.newOutputStream(Path.of(args[1])))) {
            StringBuilder nests = new StringBuilder();
            var entries = input.entries();
            while (entries.hasMoreElements()) {
                var entry = entries.nextElement();
                String name = entry.getName();
                output.putNextEntry(new ZipEntry(name));
                try (var data = input.getInputStream(entry)) {
                    if (name.startsWith("com/openggf/") && name.endsWith(".class")) output.write(rewrite(data.readAllBytes(), nests));
                    else data.transferTo(output);
                }
                output.closeEntry();
            }
            output.putNextEntry(new ZipEntry("META-INF/openggf-art-probe-nests.properties"));
            output.write(nests.toString().getBytes(StandardCharsets.UTF_8));
            output.closeEntry();
        }
    }
}
