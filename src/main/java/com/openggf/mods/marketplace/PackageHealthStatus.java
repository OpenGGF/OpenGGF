package com.openggf.mods.marketplace;

/** Live integrity and eligibility status computed by reverifying installed files on disk. */
public enum PackageHealthStatus {
    VERIFIED,
    REVOKED,
    TAMPERED,
    MISSING_ARTIFACT,
    DEPENDENCY_BROKEN,
    API_INCOMPATIBLE
}
