package com.openggf.audio;

import com.openggf.audio.driver.SfxContentionObserver;
import com.openggf.audio.driver.SmpsDriverServiceObserver;
import com.openggf.audio.synth.ChipWriteObserver;

import java.lang.reflect.Array;
import java.lang.reflect.RecordComponent;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.IntSupplier;

import static org.junit.jupiter.api.Assertions.*;

/** Snapshots copy mutable chip arrays. Compare their contents as well as the record fields. */
public final class AudioSnapshotAssertions {
    private AudioSnapshotAssertions() { }

    /** The live presentation and the director's music lease are outside the logical snapshot. */
    public static int assertIsolatedPreparation(AudioManager audio, IntSupplier prepare) {
        assertTrue(LevelMusicAccess.allowsEntryMusic(audio));
        var observers = new AudioManager.DiagnosticObserverSet(
                (type, id) -> fail("Rehearsal reached the live observer: " + type + " " + id),
                AudioAdmissionObserver.NONE, SmpsDriverServiceObserver.NONE, ChipWriteObserver.NONE,
                SfxContentionObserver.NONE);
        int result;
        try (var lease = audio.acquireDiagnosticObservers(observers);
             var gate = LevelMusicAccess.suppressAutomaticEntry(audio)) {
            var factory = audio.shadowFactoryForTesting();
            var producer = audio.releaseStateForTesting().producer();
            var driver = audio.shadowSmpsDriverSnapshotForTesting();
            result = prepare.getAsInt();
            assertFalse(LevelMusicAccess.allowsEntryMusic(audio));
            assertTrue(lease.active());
            assertSame(factory, audio.shadowFactoryForTesting());
            assertEquals(producer, audio.releaseStateForTesting().producer());
            assertDeepSnapshotEquals(driver, audio.shadowSmpsDriverSnapshotForTesting());
        }
        assertTrue(LevelMusicAccess.allowsEntryMusic(audio));
        return result;
    }

    public static void assertDeepSnapshotEquals(Object expected,
            Object actual) {
        assertDeepSnapshotEquals(expected, actual,
                new IdentityHashMap<>());
    }

    private static void assertDeepSnapshotEquals(Object expected,
            Object actual, Map<Object, IdentityHashMap<Object, Boolean>> seen) {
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
        if (seen.computeIfAbsent(expected, ignored -> new IdentityHashMap<>()).put(actual, true) != null) {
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
