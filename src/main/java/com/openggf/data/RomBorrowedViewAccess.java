package com.openggf.data;

import java.io.IOException;
import java.io.UncheckedIOException;

/**
 * Trusted engine helper that hands out independently closable read-only {@link Rom} views
 * for host-owned ROMs, so creator code calling {@link Rom#close()} on a borrowed ROM never
 * closes the host's underlying channel or memory view.
 */
public final class RomBorrowedViewAccess {
    private RomBorrowedViewAccess() { }

    /**
     * Returns an independently closable read-only view backed by {@code host}'s byte reader.
     * Closing the returned view closes only the view and leaves {@code host} open and operational.
     */
    public static Rom borrowedView(Rom host) throws IOException {
        return host == null ? null : host.borrow();
    }

    /** An accessor that cannot report a checked exception must never return the host on failure. */
    public static Rom borrowedViewUnchecked(Rom host) {
        try {
            return borrowedView(host);
        } catch (IOException e) {
            throw new UncheckedIOException("Could not borrow the active ROM", e);
        }
    }

    /** For engine jobs that accept work from several producers using the same open source. */
    public static boolean sameSource(Rom left, Rom right) {
        return left != null && right != null && left.sharesSource(right);
    }
}
