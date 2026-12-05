package com.openggf.platform;

import java.util.ArrayList;
import java.util.Arrays;

final class JdkRecords implements Records.Backend {
    private final ClassValue<Records.Shape> shapes = new ClassValue<>() {
        @Override
        protected Records.Shape computeValue(Class<?> type) {
            var components = new ArrayList<Records.Component>();
            for (var component : type.getRecordComponents()) {
                components.add(new Records.Component(component.getName(), component.getType(),
                        component.getGenericType(), component.getAccessor(),
                        Arrays.asList(component.getDeclaredAnnotations())));
            }
            try {
                return Records.shape(type, components);
            } catch (NoSuchMethodException e) {
                throw new IllegalStateException("Cannot find canonical constructor for " + type.getName(), e);
            }
        }
    };

    @Override
    public boolean isRecord(Class<?> type) {
        return type.isRecord();
    }

    @Override
    public Records.Shape shape(Class<?> type) {
        return isRecord(type) ? shapes.get(type) : null;
    }
}
