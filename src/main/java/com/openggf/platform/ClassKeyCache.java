package com.openggf.platform;

import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.WeakHashMap;
import java.util.function.Function;

/** Caches metadata per class without keeping its loader alive. Values must not retain the key. */
public final class ClassKeyCache<V> {
    private final ClassLoader engineLoader = ClassKeyCache.class.getClassLoader();
    private final ConcurrentMap<Class<?>, V> stableValues = new ConcurrentHashMap<>();
    private final WeakHashMap<Class<?>, V> unloadableValues = new WeakHashMap<>();
    private final Function<Class<?>, V> compute;

    public ClassKeyCache(Function<Class<?>, V> compute) {
        this.compute = compute;
    }

    public V get(Class<?> type) {
        Objects.requireNonNull(type, "type");
        ClassLoader loader = type.getClassLoader();
        if (loader == null || loader == engineLoader) {
            return stableValues.computeIfAbsent(type, compute);
        }
        synchronized (unloadableValues) {
            return unloadableValues.computeIfAbsent(type, compute);
        }
    }
}
