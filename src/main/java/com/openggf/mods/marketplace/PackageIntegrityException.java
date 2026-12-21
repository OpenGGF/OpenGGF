package com.openggf.mods.marketplace;

import java.util.Objects;

/**
 * Checked exception raised when isolated mod catalog verification, integrity checks,
 * dependency validation, or atomic local package transitions fail.
 */
public final class PackageIntegrityException extends Exception {
    private static final long serialVersionUID = 1L;

    public enum ErrorCode {
        INVALID_METADATA,
        PAYLOAD_TOO_LARGE,
        SIGNATURE_INVALID,
        CATALOG_EXPIRED,
        CATALOG_NOT_YET_VALID,
        CATALOG_VALIDITY_EXCEEDED,
        CATALOG_ROLLBACK,
        DIGEST_REVOKED,
        DEPENDENCY_MISMATCH,
        API_INCOMPATIBLE,
        PACKAGE_NOT_FOUND,
        ALREADY_INSTALLED,
        INVALID_UPDATE,
        ARTIFACT_SIZE_MISMATCH,
        ARTIFACT_HASH_MISMATCH,
        UNSAFE_PATH,
        TRIAL_ALREADY_CONSUMED,
        TRIAL_EXPIRED,
        ROLLBACK_UNAVAILABLE,
        STORAGE_ERROR
    }

    private final ErrorCode errorCode;

    public PackageIntegrityException(ErrorCode errorCode, String message) {
        super(Objects.requireNonNull(message, "message"));
        this.errorCode = Objects.requireNonNull(errorCode, "errorCode");
    }

    public PackageIntegrityException(ErrorCode errorCode, String message, Throwable cause) {
        super(Objects.requireNonNull(message, "message"), cause);
        this.errorCode = Objects.requireNonNull(errorCode, "errorCode");
    }

    public ErrorCode errorCode() {
        return errorCode;
    }
}
