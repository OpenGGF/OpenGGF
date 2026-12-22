package com.openggf.tools.nativeimage;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.Objects;
import java.util.Set;
import org.graalvm.nativeimage.hosted.Feature;
import org.graalvm.nativeimage.hosted.RuntimeReflection;
import org.objectweb.asm.Type;

/**
 * Compiler-only experiment from the 2026-12-22 Mac runner investigation.
 * Matches the generated member list against the exact classpath used for analysis.
 * This class stays outside the production build's source glob.
 */
public final class ExactNativeMetadata implements Feature {
    @Override
    public void beforeAnalysis(BeforeAnalysisAccess access) {
        try (var input = Objects.requireNonNull(
                ExactNativeMetadata.class.getResourceAsStream("/native-mod-members.tsv"))) {
            Set<String> remaining = new HashSet<>(
                    new String(input.readAllBytes(), StandardCharsets.UTF_8).lines().toList());
            int count = remaining.size();
            var classes = remaining.stream().filter(s -> s.startsWith("C\t")).sorted().toList();
            for (String line : classes) {
                String name = line.substring(2);
                var type = Class.forName(name, false, getClass().getClassLoader());
                RuntimeReflection.register(type);
                remaining.remove(line);
                for (var field : type.getDeclaredFields()) {
                    if (remaining.remove("F\t" + name + "\t" + field.getName() + "\t" + Type.getDescriptor(field.getType())))
                        RuntimeReflection.register(field);
                }
                for (var method : type.getDeclaredMethods()) {
                    if (remaining.remove("M\t" + name + "\t" + method.getName() + "\t" + Type.getMethodDescriptor(method)))
                        RuntimeReflection.register(method);
                }
                for (var ctor : type.getDeclaredConstructors()) {
                    if (remaining.remove("M\t" + name + "\t<init>\t" + Type.getConstructorDescriptor(ctor)))
                        RuntimeReflection.register(ctor);
                }
            }
            if (count == 0 || !remaining.isEmpty()) {
                throw new IllegalStateException("Invalid or unmatched records in " + count
                        + " entries: " + remaining.stream().limit(10).toList());
            }
            System.out.println("Registered individual native members: " + count);
        } catch (IOException | ClassNotFoundException e) {
            throw new IllegalStateException("Could not read native member contract", e);
        }
    }
}
