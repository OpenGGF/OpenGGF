package com.openggf.platform;

import java.io.BufferedInputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

final class IndexedRecords implements Records.Backend {
    private static final String RESOURCE = "/META-INF/openggf/records-v1.bin";

    private final Map<String, List<String>> index = readIndex();
    private final Map<Class<?>, Records.Shape> shapes = new ConcurrentHashMap<>();

    @Override
    public boolean isRecord(Class<?> type) {
        return type.getClassLoader() == IndexedRecords.class.getClassLoader()
                && index.containsKey(type.getName());
    }

    @Override
    public Records.Shape shape(Class<?> type) {
        return isRecord(type) ? shapes.computeIfAbsent(type, this::resolve) : null;
    }

    private Records.Shape resolve(Class<?> type) {
        try {
            var components = new ArrayList<Records.Component>();
            for (String name : index.get(type.getName())) {
                var accessor = type.getDeclaredMethod(name);
                // Javac copies the Record attribute's component type to the accessor signature.
                components.add(new Records.Component(name, accessor.getReturnType(),
                        accessor.getGenericReturnType(), accessor, List.of()));
            }
            return Records.shape(type, components);
        } catch (NoSuchMethodException e) {
            throw new IllegalStateException("Record index does not match " + type.getName(), e);
        }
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
