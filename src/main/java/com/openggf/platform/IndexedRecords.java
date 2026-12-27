package com.openggf.platform;

import java.io.BufferedInputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

final class IndexedRecords implements Records.Backend {
    private static final String RESOURCE = "/META-INF/openggf/records-v1.bin";

    /** package_mod_dex.py keeps a downloaded mod's component order on the class itself. */
    @Retention(RetentionPolicy.RUNTIME)
    @Target(ElementType.TYPE)
    @interface Components {
        String[] value();
    }

    private final Map<String, List<String>> index = readIndex();
    private final Map<Class<?>, Records.Shape> shapes = new ConcurrentHashMap<>();

    @Override
    public boolean isRecord(Class<?> type) {
        if (type.getClassLoader() == IndexedRecords.class.getClassLoader()) {
            return index.containsKey(type.getName());
        }
        // Our packager writes this for every record. D8 may have moved those to RecordTag.
        if (type.isAnnotationPresent(Components.class)) return true;
        Class<?> parent = type.getSuperclass();
        if (parent == null || !Records.BASE_TYPE_NAME.equals(parent.getName())) return false;
        // Older hybrids on newer ART can still carry native records. Keep the API 29
        // engine free of static references to native record reflection.
        try {
            return Boolean.TRUE.equals(Class.class.getMethod("isRecord").invoke(type));
        } catch (ReflectiveOperationException unavailable) {
            return false;
        }
    }

    @Override
    public Records.Shape shape(Class<?> type) {
        return isRecord(type) ? shapes.computeIfAbsent(type, this::resolve) : null;
    }

    private Records.Shape resolve(Class<?> type) {
        try {
            var components = new ArrayList<Records.Component>();
            List<String> names = type.getClassLoader() == IndexedRecords.class.getClassLoader()
                    ? index.get(type.getName()) : creatorNames(type);
            for (String name : names) {
                var accessor = type.getDeclaredMethod(name);
                // Javac copies the Record attribute's component type to the accessor signature.
                components.add(new Records.Component(name, accessor.getReturnType(),
                        accessor.getGenericReturnType(), accessor, List.of()));
            }
            return Records.shape(type, components);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Record index does not match " + type.getName(), e);
        }
    }

    private static List<String> creatorNames(Class<?> type) throws ReflectiveOperationException {
        Components ordered = type.getDeclaredAnnotation(Components.class);
        if (ordered != null) return List.of(ordered.value());
        Object[] components = (Object[]) Class.class.getMethod("getRecordComponents").invoke(type);
        var names = new ArrayList<String>(components.length);
        for (Object component : components) {
            names.add((String) component.getClass().getMethod("getName").invoke(component));
        }
        return names;
    }

    private static Map<String, List<String>> readIndex() {
        var stream = IndexedRecords.class.getResourceAsStream(RESOURCE);
        if (stream == null) {
            throw new IllegalStateException("Missing packaged record index " + RESOURCE);
        }
        try (var input = new DataInputStream(new BufferedInputStream(stream))) {
            int count = input.readInt();
            var entries = new HashMap<String, List<String>>();
            for (int i = 0; i < count; i++) {
                String type = input.readUTF();
                int componentCount = input.readUnsignedShort();
                var names = new ArrayList<String>(componentCount);
                for (int j = 0; j < componentCount; j++) {
                    names.add(input.readUTF());
                }
                entries.put(type, List.copyOf(names));
            }
            return Map.copyOf(entries);
        } catch (IOException e) {
            throw new IllegalStateException("Cannot read packaged record index " + RESOURCE, e);
        }
    }
}
