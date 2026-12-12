package com.openggf.data;

import java.io.IOException;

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
        if (host == null || !host.isOpen()) {
            return host;
        }
        return Rom.fromReader(host.byteReader(), host.describe());
    }

    /**
     * Non-throwing variant of {@link #borrowedView(Rom)} for accessors that do not declare
     * {@link IOException}. Falls back to {@code host} only if {@code host} cannot be buffered.
     */
    public static Rom borrowedViewUnchecked(Rom host) {
        if (host == null || !host.isOpen()) {
            return host;
        }
        try {
            return Rom.fromReader(host.byteReader(), host.describe());
        } catch (IOException e) {
            return host;
        }
    }
}
