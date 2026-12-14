package com.openggf.audio;

import java.lang.reflect.Array;
import java.lang.reflect.RecordComponent;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

/** Snapshots copy mutable chip arrays. Compare their contents as well as the record fields. */
public final class AudioSnapshotAssertions {
    private AudioSnapshotAssertions() { }

    public static void assertDeepSnapshotEquals(Object expected,
            Object actual) {
        assertDeepSnapshotEquals(expected, actual,
                new IdentityHashMap<>());
    }

    private static void assertDeepSnapshotEquals(Object expected,
            Object actual, Map<Object, Object> seen) {
        if (expected == actual) {
            return;
        }
        assertNotNull(expected);
        assertNotNull(actual);
        assertEquals(expected.getClass(), actual.getClass());
        if (expected.getClass().isArray()) {
            assertEquals(Array.getLength(expected), Array.getLength(actual));
            for (int index = 0; index < Array.getLength(expected); index++) {
                assertDeepSnapshotEquals(Array.get(expected, index),
                        Array.get(actual, index), seen);
            }
            return;
        }
        if (expected instanceof List<?> left
                && actual instanceof List<?> right) {
            assertEquals(left.size(), right.size());
            for (int index = 0; index < left.size(); index++) {
                assertDeepSnapshotEquals(left.get(index), right.get(index),
                        seen);
            }
            return;
        }
        if (!expected.getClass().isRecord()) {
            assertEquals(expected, actual);
            return;
        }
        if (seen.put(expected, actual) != null) {
            return;
        }
        for (RecordComponent component
                : expected.getClass().getRecordComponents()) {
            try {
                assertDeepSnapshotEquals(
                        component.getAccessor().invoke(expected),
                        component.getAccessor().invoke(actual), seen);
            } catch (ReflectiveOperationException failure) {
                throw new AssertionError(failure);
            }
        }
    }
}
