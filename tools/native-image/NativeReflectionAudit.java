package com.openggf.tools.nativeimage;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.openggf.game.rewind.schema.RewindCodecs;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.lang.reflect.RecordComponent;
import java.nio.file.Path;
import java.util.Arrays;

/**
 * Derive the expected reflection surface on the JVM, before dead code elimination.
 * An empty getDeclaredFields() in the image can otherwise look like a valid snapshot.
 */
public final class NativeReflectionAudit {
    private NativeReflectionAudit() {}

    /** Preparation only. Inputs are the compiled rewind schema and the destination resource. */
    public static void main(String[] args) throws Exception {
        ObjectMapper mapper = new ObjectMapper();
        ObjectNode contract = mapper.createObjectNode();
        var rewind = mapper.readTree(Path.of(args[0]).toFile());
        contract.set("rewind", rewind);
        for (var entry : rewind) {
            Class<?> type = resolve(entry);
            // A field can still be visible when the metadata for its contents is missing.
            // Compare the codec chosen on the JVM, independently of the retained-type list.
            for (var field : entry.path("fields")) {
                Field member = type.getDeclaredField(field.required("name").asText());
                ((ObjectNode) field).put("codec", codec(member));
            }
            if (entry.path("allDeclaredConstructors").asBoolean()) {
                ((ObjectNode) entry).put("constructors", type.getDeclaredConstructors().length);
            }
            if (type.isRecord() && entry.has("methods")) describeRecord((ObjectNode) entry, type);
        }
        var json = contract.putArray("jackson");
        for (Class<?> type : NativeJsonMetadata.types()) {
            var entry = json.addObject().put("name", type.getName());
            if (type.isRecord()) describeRecord(entry, type);
        }
        contract.set("samples", NativeSaveCheck.exercise());
        mapper.writeValue(Path.of(args[1]).toFile(), contract);
        verify(contract);
    }

    private static void describeRecord(ObjectNode entry, Class<?> type) {
        var names = entry.putArray("components");
        for (var component : type.getRecordComponents()) names.add(component.getName());
    }

    static void verifyPackaged() throws Exception {
        try (var input = NativeReflectionAudit.class.getResourceAsStream("/native-reflection.json")) {
            if (input == null) throw new IllegalStateException("Missing JVM reflection inventory");
            verify(new ObjectMapper().readTree(input));
        }
    }

    private static void verify(JsonNode contract) throws Exception {
        for (var group : new String[] {"rewind", "jackson"}) {
            var entries = contract.required(group);
            if (!entries.isArray() || entries.isEmpty()) throw new IllegalStateException("Empty inventory: " + group);
            for (var entry : entries) {
                Class<?> type = resolve(entry);
                for (var field : entry.path("fields")) {
                    Field member = type.getDeclaredField(field.required("name").asText());
                    String expected = field.required("codec").asText();
                    String actual = codec(member);
                    if (!expected.equals(actual)) {
                        throw new IllegalStateException(member + " has codec " + actual + ", expected " + expected);
                    }
                    checkReadable(member);
                    checkArrayElements(member.getType());
                }
                for (var method : entry.path("methods")) {
                    String name = method.required("name").asText();
                    if (name.equals("<init>")) type.getDeclaredConstructor();
                    else type.getDeclaredMethod(name);
                }
                for (var method : entry.path("queriedMethods")) {
                    String name = method.required("name").asText();
                    if (Arrays.stream(type.getDeclaredMethods()).noneMatch(m -> m.getName().equals(name))) {
                        throw new NoSuchMethodException(type.getName() + "." + name);
                    }
                }
                if (entry.has("constructors") && entry.get("constructors").asInt() != type.getDeclaredConstructors().length) {
                    throw new IllegalStateException("Incomplete constructor metadata: " + type.getName());
                }
                if (entry.has("components")) checkRecord(type, entry.get("components"));
            }
            System.out.println("PASS " + group + " reflection: " + entries.size() + " types");
        }
        if (!contract.required("samples").equals(NativeSaveCheck.exercise())) {
            throw new IllegalStateException("Packaged saves or editor files differ from the Java build");
        }
        System.out.println("PASS cartridge slot, CD backup RAM, editor formats 1-3, art import, campaign package and control greeting");
    }

    /** The array codec reads its helpers' fields directly, whatever the retained-type list says about them. */
    private static void checkArrayElements(Class<?> type) {
        if (!type.isArray()) return;
        while (type.isArray()) type = type.getComponentType();
        if (!RewindCodecs.supportsInPlaceStateHolder(type)) return;
        for (var field : type.getDeclaredFields()) {
            if (!Modifier.isStatic(field.getModifiers()) && !Modifier.isTransient(field.getModifiers())) checkReadable(field);
        }
    }

    /**
     * Native Image can list a field it did not retain and only fail on access. A null owner
     * resolves the accessor first, so a retained field gets as far as the null check.
     */
    private static void checkReadable(Field field) {
        try {
            field.setAccessible(true);
            field.get(null);
        } catch (NullPointerException retained) {
            // Expected: these are instance fields.
        } catch (IllegalAccessException e) {
            throw new IllegalStateException("Unreadable rewind field: " + field, e);
        }
    }

    private static Class<?> resolve(JsonNode entry) throws ClassNotFoundException {
        return Class.forName(entry.required("name").asText(), false, NativeReflectionAudit.class.getClassLoader());
    }

    private static String codec(Field field) {
        return RewindCodecs.codecFor(field).map(c -> c.getClass().getName()).orElse("none");
    }

    private static void checkRecord(Class<?> type, JsonNode expected) throws ReflectiveOperationException {
        RecordComponent[] components = type.getRecordComponents();
        if (components == null || components.length != expected.size()) {
            throw new IllegalStateException("Incomplete record: " + type.getName());
        }
        for (int i = 0; i < components.length; i++) {
            var component = components[i];
            if (!component.getName().equals(expected.get(i).asText()) || component.getAccessor() == null) {
                throw new IllegalStateException("Missing component " + expected.get(i) + " of " + type.getName());
            }
        }
        type.getDeclaredConstructor(Arrays.stream(components).map(RecordComponent::getType).toArray(Class<?>[]::new));
    }
}
