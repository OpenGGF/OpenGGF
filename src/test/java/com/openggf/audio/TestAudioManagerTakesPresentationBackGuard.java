package com.openggf.audio;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.lang.classfile.ClassFile;
import java.lang.classfile.ClassModel;
import java.lang.classfile.MethodModel;
import java.lang.classfile.instruction.FieldInstruction;
import java.lang.classfile.instruction.InvokeInstruction;
import java.lang.reflect.AccessFlag;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * A second thread may own the audio presentation between two updates. Every way
 * into {@link AudioManager} must therefore take it back before anything else.
 * A method that skips this would read or change the driver while it runs.
 */
class TestAudioManagerTakesPresentationBackGuard {
    private static final Path CLASSES = Path.of("target/classes/com/openggf/audio");
    private static final String TAKE_BACK = "awaitPresentation";

    /** Methods that must not wait, each with the reason it is safe. */
    private static final Map<String, String> MAY_SKIP = Map.of(
            "forwardPresentationInProgress", "checks only the handover, which lends forward frames exclusively",
            "isSpeakerRateRegulated", "asked on every scheduler pass; answers from the last host-side reading",
            "servicePresentationDevice", "polled while the host idles; the lent work services the device itself",
            "update", "closes the outer frame that lent the presentation");

    /** Nested types whose methods never meet a lent presentation. */
    private static final Map<String, String> NESTED_MAY_SKIP = Map.of(
            "AudioManager$CaptureLeases$ManagerLiveCaptureAudioHandle", "an attached capture prevents lending",
            "AudioManager$DiagnosticObserverLease", "installed observers prevent lending",
            "AudioManager$MovementAudioRequest", "its overlay prevents lending",
            "AudioManager$SceneAudioSamples", "its overlay prevents lending",
            "AudioManager$ShadowSources", "the presentation itself looks sources up through it",
            "AudioManager$PresentationBinding$DriverPlan", "builds on its own thread from values copied on the host");

    @Test
    void everyEntryPointTakesThePresentationBackFirst() throws IOException {
        var violations = new TreeSet<String>();
        Set<String> skipped = new TreeSet<>();
        int checked = 0;
        for (MethodModel method : entryPoints(parse("AudioManager.class"))) {
            String name = method.methodName().stringValue();
            checked++;
            if (takesBackFirst(method)) continue;
            if (MAY_SKIP.containsKey(name)) skipped.add(name);
            else violations.add(name + method.methodType().stringValue());
        }
        assertTrue(checked > 100, "AudioManager's methods were found");
        assertEquals(Set.of(), violations, "call " + TAKE_BACK + "() first");
        assertEquals(new TreeSet<>(MAY_SKIP.keySet()), skipped, "exemptions still in use");
    }

    @Test
    void nestedTypesTakeItBackOrStateWhyNot() throws IOException {
        var violations = new TreeSet<String>();
        List<Path> nested;
        try (var files = Files.list(CLASSES)) {
            nested = files.filter(file -> file.getFileName().toString().startsWith("AudioManager$")).toList();
        }
        assertTrue(nested.size() > 10, "nested types were found");
        for (Path file : nested) {
            ClassModel type = ClassFile.of().parse(file);
            String name = file.getFileName().toString().replace(".class", "");
            String parent = type.superclass().orElseThrow().asInternalName();
            if (parent.equals("java/lang/Record") || parent.equals("java/lang/Enum")) continue;
            if (NESTED_MAY_SKIP.containsKey(name)) continue;
            for (MethodModel method : entryPoints(type)) {
                // Only state shared with the manager matters; a value type has none.
                if (readsManager(type) && !takesBackFirst(method)) {
                    violations.add(name + "." + method.methodName().stringValue());
                }
            }
        }
        assertEquals(Set.of(), violations, "call " + TAKE_BACK + "() first, or list the type with its reason");
    }

    private static ClassModel parse(String file) throws IOException {
        return ClassFile.of().parse(CLASSES.resolve(file));
    }

    private static List<MethodModel> entryPoints(ClassModel type) {
        var result = new ArrayList<MethodModel>();
        for (MethodModel method : type.methods()) {
            var flags = method.flags();
            if (flags.has(AccessFlag.PRIVATE) || flags.has(AccessFlag.STATIC) || flags.has(AccessFlag.SYNTHETIC)
                    || flags.has(AccessFlag.ABSTRACT) || method.methodName().stringValue().startsWith("<")) continue;
            result.add(method);
        }
        return result;
    }

    private static boolean readsManager(ClassModel type) {
        return type.fields().stream().anyMatch(field -> field.fieldType().stringValue().startsWith("Lcom/openggf/audio/AudioManager"));
    }

    /** The first call is the take-back, and no field of the manager is read or written before it. */
    private static boolean takesBackFirst(MethodModel method) {
        for (var element : method.code().orElseThrow()) {
            if (element instanceof InvokeInstruction call) {
                return call.name().stringValue().equals(TAKE_BACK)
                        && call.owner().asInternalName().equals("com/openggf/audio/AudioManager");
            }
            if (element instanceof FieldInstruction field && !field.name().stringValue().startsWith("this$")) return false;
        }
        return false;
    }
}
