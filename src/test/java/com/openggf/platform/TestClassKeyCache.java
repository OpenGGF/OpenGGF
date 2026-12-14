package com.openggf.platform;

import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

class TestClassKeyCache {
    @Test
    void engineClassesAreCachedAndComputedOnce() {
        AtomicInteger calls = new AtomicInteger();
        ClassKeyCache<Integer> cache = new ClassKeyCache<>(type -> calls.incrementAndGet());

        assertEquals(1, cache.get(String.class));
        assertEquals(1, cache.get(String.class));
        assertEquals(1, calls.get());
    }

    @Test
    void concurrentReadsComputeOnce() throws Exception {
        AtomicInteger calls = new AtomicInteger();
        ClassKeyCache<Integer> cache = new ClassKeyCache<>(type -> {
            calls.incrementAndGet();
            return 42;
        });
        int workers = 12;
        var ready = new CountDownLatch(workers);
        var start = new CountDownLatch(1);
        try (var pool = Executors.newFixedThreadPool(workers)) {
            var results = new java.util.ArrayList<java.util.concurrent.Future<Integer>>();
            for (int i = 0; i < workers; i++) {
                results.add(pool.submit(() -> {
                    ready.countDown();
                    start.await();
                    return cache.get(TestClassKeyCache.class);
                }));
            }
            ready.await();
            start.countDown();
            for (var result : results) assertEquals(42, result.get());
        }
        assertEquals(1, calls.get());
    }

    @Test
    void customLoaderClassUsesWeakCacheAndIsNotStoredInStableMap() throws Exception {
        ClassLoader loader = new ClassLoader(getClass().getClassLoader()) { };
        Class<?> proxyClass = Proxy.getProxyClass(loader, Runnable.class);
        AtomicInteger calls = new AtomicInteger();
        ClassKeyCache<Integer> cache = new ClassKeyCache<>(type -> calls.incrementAndGet());

        assertEquals(loader, proxyClass.getClassLoader());
        assertEquals(1, cache.get(proxyClass));
        assertEquals(1, cache.get(proxyClass));
        assertEquals(1, calls.get());
        var stableValues = ClassKeyCache.class.getDeclaredField("stableValues");
        stableValues.setAccessible(true);
        assertFalse(((java.util.Map<?, ?>) stableValues.get(cache)).containsKey(proxyClass));
    }

    @Test
    void nullResultsAreNotCached() {
        AtomicInteger calls = new AtomicInteger();
        ClassKeyCache<String> cache = new ClassKeyCache<>(type -> {
            calls.incrementAndGet();
            return null;
        });

        assertNull(cache.get(String.class));
        assertNull(cache.get(String.class));
        assertEquals(2, calls.get());
    }
}
