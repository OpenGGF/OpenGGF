import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import org.codehaus.mojo.animal_sniffer.SignatureChecker;
import org.codehaus.mojo.animal_sniffer.logging.Logger;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Label;
import org.objectweb.asm.Opcodes;

/** Feed surviving DEX signatures to Animal Sniffer in a synthetic class. */
class ApiCheck {
    public static void main(String[] args) throws Exception {
        var writer = new ClassWriter(0);
        writer.visit(Opcodes.V17, Opcodes.ACC_PUBLIC, "DexReferences", null, "java/lang/Object", null);
        int index = 0;
        // Each method holds one reference. The synthetic class is only parsed, never executed.
        for (String line : Files.readAllLines(Path.of(args[1]))) {
            String[] ref = line.split("\t");
            var method = writer.visitMethod(Opcodes.ACC_STATIC, "ref" + index++, "()V", null, null);
            method.visitCode();
            var location = new Label();
            method.visitLabel(location);
            method.visitLineNumber(index, location);
            switch (ref[0]) {
                case "type" -> method.visitTypeInsn(Opcodes.CHECKCAST, ref[1]);
                case "field" -> method.visitFieldInsn(Opcodes.GETSTATIC, ref[1], ref[2], ref[3]);
                case "method" -> method.visitMethodInsn(Opcodes.INVOKESTATIC, ref[1], ref[2], ref[3], false);
                default -> throw new IllegalArgumentException(line);
            }
            method.visitInsn(Opcodes.RETURN);
            method.visitMaxs(0, 0);
            method.visitEnd();
        }
        writer.visitEnd();
        Path synthetic = Path.of(args[2]);
        Files.write(synthetic, writer.toByteArray());
        Logger logger = new Logger() {
            public void info(String message) {}
            public void info(String message, Throwable cause) {}
            public void debug(String message) {}
            public void debug(String message, Throwable cause) {}
            public void warn(String message) { System.err.println(message); }
            public void warn(String message, Throwable cause) { System.err.println(message); }
            public void error(String message) { System.out.println(message); }
            public void error(String message, Throwable cause) { System.out.println(message); }
        };
        try (var signature = Files.newInputStream(Path.of(args[0]))) {
            var checker = new SignatureChecker(signature, new HashSet<>(), logger);
            checker.setSourcePath(List.of());
            checker.process(synthetic.toFile());
        }
    }
}
