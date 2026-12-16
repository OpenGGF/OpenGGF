package com.openggf.tools.challenge;

import java.util.Arrays;
import java.util.List;

/** Close the host's small, bounded groups in the supplied order, just like nested resources. */
final class ChallengeCleanup {
    @FunctionalInterface
    interface Action<E extends Exception> extends AutoCloseable {
        @Override void close() throws E;
    }

    private ChallengeCleanup() {}

    @SafeVarargs
    static <E extends Exception> void closeAll(Action<E>... owners) throws E {
        closeAll(Arrays.asList(owners));
    }

    static <E extends Exception> void closeAll(List<Action<E>> owners) throws E {
        closeInOrder(owners, owners.size());
    }

    // The last release encloses all earlier ones. Java propagates the first failure
    // and adds each later one as suppressed, even when the primary is an Error.
    private static <E extends Exception> void closeInOrder(List<Action<E>> owners, int count) throws E {
        if (count == 0) return;
        try (var owner = owners.get(count - 1)) {
            closeInOrder(owners, count - 1);
        }
    }
}
