package com.openggf.platform;

import com.openggf.tests.TestSessionOutputPaths;
import org.junit.jupiter.api.Test;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.Handle;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;

import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertTrue;

class TestRecordReflectionGuard {
    @Test
    void onlyFacadeBackendUsesJvmRecordReflection() throws Exception {
        var violations = new ArrayList<String>();
        var root = TestSessionOutputPaths.compiledClasses().resolve("com/openggf");
        try (var files = Files.walk(root)) {
            for (var file : files.filter(path -> path.toString().endsWith(".class")).toList()) {
                var reader = new ClassReader(Files.readAllBytes(file));
                if (reader.getClassName().equals("com/openggf/platform/JdkRecords")
                        || reader.getClassName().startsWith("com/openggf/platform/JdkRecords$")) {
                    continue;
                }
                reader.accept(new Scan(reader.getClassName(), violations), ClassReader.SKIP_DEBUG);
            }
        }
        assertTrue(violations.isEmpty(), () -> "Use Records for runtime record metadata: " + violations);
    }

    private static final class Scan extends ClassVisitor {
        private final String source;
        private final List<String> violations;

        Scan(String source, List<String> violations) {
            super(Opcodes.ASM9);
            this.source = source;
            this.violations = violations;
        }

        @Override
        public MethodVisitor visitMethod(int access, String name, String descriptor, String signature,
                                         String[] exceptions) {
            return new MethodVisitor(Opcodes.ASM9) {
                @Override
                public void visitMethodInsn(int opcode, String owner, String called, String desc, boolean iface) {
                    inspectCall(owner, called);
                }

                @Override
                public void visitInvokeDynamicInsn(String called, String desc, Handle bootstrap, Object... args) {
                    for (Object arg : args) {
                        if (arg instanceof Handle handle) inspectCall(handle.getOwner(), handle.getName());
                    }
                }

                @Override
                public void visitLdcInsn(Object value) {
                    if (value instanceof Type type && type.getDescriptor().equals("Ljava/lang/Record;")) {
                        violations.add(source + " loads java.lang.Record");
                    }
                }

                @Override
                public void visitTypeInsn(int opcode, String type) {
                    if (type.equals("java/lang/Record")) violations.add(source + " uses java.lang.Record");
                }
            };
        }

        private void inspectCall(String owner, String name) {
            if ((owner.equals("java/lang/Class") && (name.equals("isRecord") || name.equals("getRecordComponents")))
                    || owner.equals("java/lang/reflect/RecordComponent")
                    || (owner.equals("java/lang/Record") && !name.equals("<init>"))) {
                violations.add(source + " -> " + owner + "." + name);
            }
        }
    }
}
