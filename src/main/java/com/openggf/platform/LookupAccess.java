package com.openggf.platform;

import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodHandles.Lookup;

/** Checks the privileges of a lookup before a caller-specific capability is issued. */
public final class LookupAccess {
    // MODULE is an inlined constant. A real lookup exposes that bit only on
    // runtimes with modules, so the check needs no reflective field access.
    private static final int REQUIRED =
            Lookup.PRIVATE | (MethodHandles.lookup().lookupModes() & Lookup.MODULE);

    private LookupAccess() { }

    public static boolean hasFullPrivilege(Lookup lookup) {
        return (lookup.lookupModes() & REQUIRED) == REQUIRED;
    }
}
