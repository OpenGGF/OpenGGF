package com.openggf.platform;

import java.util.Map;
import java.util.WeakHashMap;
import java.util.function.Function;

/** Caches metadata per class without keeping its loader alive. Values must not retain the key. */
public final class ClassKeyCache<V> {
    private final Map<Class<?>, V> values = new WeakHashMap<>();
    private final Function<Class<?>, V> compute;

    public ClassKeyCache(Function<Class<?>, V> compute) {
        this.compute = compute;
    }

    public synchronized V get(Class<?> type) {
        return values.computeIfAbsent(type, compute);
    }
}
