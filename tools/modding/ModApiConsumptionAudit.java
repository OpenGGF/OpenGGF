package com.openggf.tools;

import com.openggf.game.EngineOnly;
import com.openggf.mods.code.ModApiSignatureSurface;
import com.openggf.mods.validation.SupportedModContract;

import java.lang.invoke.MethodType;
import java.lang.reflect.AnnotatedElement;
import java.lang.reflect.Constructor;
import java.lang.reflect.Executable;
import java.lang.reflect.Field;
import java.lang.reflect.Member;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Compare the packaged compatibility surface with the strict creator contract.
 * Origin: December 2026 develop audit, ahead of the first Mod API publication.
 * Inputs: one unpacked creator kit on the class path and its reviewed signature pin.
 * Set KIT to the unpacked kit directory and PIN to that build's signature file.
 * From the repository root with JDK 25
 * <pre>
 * javac -cp "$KIT/engine.jar:$KIT/sdk.jar" -d target/api-audit tools/modding/ModApiConsumptionAudit.java
 * java -cp "target/api-audit:$KIT/engine.jar:$KIT/sdk.jar" com.openggf.tools.ModApiConsumptionAudit "$PIN"
 * </pre>
 * This is a read-only inventory. A rejected member can be deliberate. Exit success
 * means the inventory matched the pin and the scan ran. Check actual consumers separately.
 */
public final class ModApiConsumptionAudit {
    private final SupportedModContract contract = new SupportedModContract();
    private final List<String> rejected = new ArrayList<>();
    private int checked;

    public static void main(String[] args) throws Exception {
        if (args.length != 1) {
            throw new IllegalArgumentException("Supply the signature pin for the engine being inspected");
        }
        var snapshot = ModApiSignatureSurface.snapshotLines();
        if (!Files.readAllLines(Path.of(args[0])).equals(List.copyOf(snapshot))) {
            throw new IllegalStateException("Signature pin does not match the packaged engine");
        }
        var audit = new ModApiConsumptionAudit();
        for (Class<?> owner : ModApiSignatureSurface.recursiveTypes()) {
            for (var constructor : owner.getDeclaredConstructors()) audit.examine(constructor);
            for (var method : owner.getDeclaredMethods()) audit.examine(method);
            for (var field : owner.getDeclaredFields()) audit.examine(field);
        }
        long pinnedMembers = snapshot.stream().filter(line -> line.startsWith("CONSTRUCTOR ")
                || line.startsWith("METHOD ") || line.startsWith("FIELD ")).count();
        if (audit.checked != pinnedMembers) {
            throw new IllegalStateException("Inspected " + audit.checked + " members for " + pinnedMembers
                    + " pin entries. Review the member selection against ModApiSignatureSurface.");
        }
        audit.rejected.stream().sorted().forEach(System.out::println);
        System.out.printf("Checked %d pinned declarations. Strict contract rejected %d.%n",
                audit.checked, audit.rejected.size());
    }

    // Match snapshotLines() visibility, including protected members and compiler bridges.
    // The strict check needs the JVM descriptor, so overloads are evaluated independently.
    private <T extends Member & AnnotatedElement> void examine(T member) {
        int access = member.getModifiers();
        if (!Modifier.isPublic(access) && !Modifier.isProtected(access)) return;
        if (member.isAnnotationPresent(EngineOnly.class)) return;
        String name = member.getName();
        String descriptor;
        if (member instanceof Field field) {
            descriptor = field.getType().descriptorString();
        } else {
            var executable = (Executable) member;
            if (member instanceof Constructor<?>) name = "<init>";
            Class<?> result = member instanceof Method method ? method.getReturnType() : void.class;
            descriptor = MethodType.methodType(result, executable.getParameterTypes()).descriptorString();
        }
        checked++;
        if (!contract.consumableMember(member.getDeclaringClass().getName().replace('.', '/'), name, descriptor)) {
            rejected.add(member.toString());
        }
    }
}
