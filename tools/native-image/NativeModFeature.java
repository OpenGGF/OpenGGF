package com.openggf.tools.nativeimage;

import com.openggf.Engine;
import com.openggf.tools.NativeModMemberAudit;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import org.graalvm.nativeimage.hosted.Feature;
import org.graalvm.nativeimage.hosted.RuntimeReflection;
import org.graalvm.nativeimage.hosted.RuntimeResourceAccess;

/** Build-time checks for the default native runtime-loading contract. */
public final class NativeModFeature implements Feature {
    @Override public void beforeAnalysis(BeforeAnalysisAccess access) {
        try {
            Class<?> options = Class.forName("com.oracle.svm.core.hub.RuntimeClassLoading$Options");
            var optionField = options.getField("RuntimeClassLoading");
            Object key = optionField.get(null);
            // The pinned builder declares a public shared.option key type. Use
            // that declaration, avoiding both a stale package and the private
            // anonymous subclass of the actual key instance.
            Class<?> keyType = optionField.getType();
            if (!Boolean.TRUE.equals(keyType.getMethod("getValue").invoke(key))) {
                throw new IllegalStateException("RuntimeClassLoading must be enabled");
            }
            RuntimeReflection.register(Engine.class.getDeclaredMethod("initializeExternalContentAtBoot"));
            RuntimeReflection.register(Engine.class.getDeclaredField("modRuntime"));
            registerJsonTypes();
            try (var input = NativeModFeature.class.getResourceAsStream("/native-mod-members.tsv")) {
                if (input == null) throw new IllegalStateException("Native retention contract missing");
                var lines = new String(input.readAllBytes(), StandardCharsets.UTF_8).lines();
                for (Class<?> type : NativeModMemberAudit.platformEnums(lines::iterator)) {
                    RuntimeResourceAccess.addResource(type.getModule(), type.getName().replace('.', '/') + ".class");
                }
            }
            System.out.println("PASS native build contract: RuntimeClassLoading enabled");
        } catch (ReflectiveOperationException | IOException failure) {
            throw new IllegalStateException("Pinned GraalVM/engine runtime-loading contract changed", failure);
        }
    }

    private static void registerJsonTypes() throws ClassNotFoundException {
        for (Class<?> type : NativeJsonMetadata.types()) {
            RuntimeReflection.register(type);
            RuntimeReflection.register(type.getDeclaredFields());
            RuntimeReflection.register(type.getDeclaredMethods());
            if (type.isRecord()) {
                RuntimeReflection.registerAllRecordComponents(type);
                RuntimeReflection.register(type.getDeclaredConstructors());
            }
        }
    }
}
