package com.openggf.platform;

import java.lang.annotation.Annotation;
import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.lang.reflect.Type;
import java.util.List;

/** Ordered record metadata for JVM classes and the corresponding Android DEX classes. */
public final class Records {
    public static final String BASE_TYPE_NAME = "java.lang.Record";

    public record Component(String name, Class<?> type, Type genericType, Method accessor,
                            List<Annotation> declaredAnnotations) {}

    public record Shape(List<Component> components, Constructor<?> canonicalConstructor) {}

    interface Backend {
        boolean isRecord(Class<?> type);
        Shape shape(Class<?> type);
    }

    private static final Backend BACKEND = createBackend();

    private Records() {}

    // The Android packager replaces this factory and omits the JDK backend from DEX.
    private static Backend createBackend() {
        return new JdkRecords();
    }

    public static boolean isRecord(Class<?> type) {
        return BACKEND.isRecord(type);
    }

    /** Returns the cached, declaration-ordered shape, or null for an ordinary class. */
    public static Shape shape(Class<?> type) {
        return BACKEND.shape(type);
    }

    public static List<Component> components(Class<?> type) {
        Shape shape = shape(type);
        return shape == null ? List.of() : shape.components();
    }

    static Shape shape(Class<?> type, List<Component> components) throws NoSuchMethodException {
        Class<?>[] parameters = new Class<?>[components.size()];
        for (int i = 0; i < parameters.length; i++) {
            parameters[i] = components.get(i).type();
        }
        return new Shape(List.copyOf(components), type.getDeclaredConstructor(parameters));
    }
}
