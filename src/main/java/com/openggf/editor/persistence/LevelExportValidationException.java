package com.openggf.editor.persistence;

import java.util.Objects;

/**
 * Typed {@link IllegalArgumentException} describing known creator-reachable failures during
 * {@link FullLevelExporter#prepareHostData} preflight validation.
 */
public final class LevelExportValidationException extends IllegalArgumentException {
    public enum Reason {
        S1_NATIVE_LOOP_FLAG,
        S3K_PALETTE_LINE_ZERO,
        ASSET_LIMIT_EXCEEDED,
        SPAWN_LIMIT_EXCEEDED,
        START_OUT_OF_BOUNDS,
        PALETTE_COLOR_INVALID
    }

    private final Reason reason;
    private final int detailX;
    private final int detailY;

    public LevelExportValidationException(Reason reason, String message) {
        this(reason, -1, -1, message);
    }

    public LevelExportValidationException(Reason reason, int detailX, int detailY, String message) {
        super(message);
        this.reason = Objects.requireNonNull(reason, "reason");
        this.detailX = detailX;
        this.detailY = detailY;
    }

    public Reason reason() { return reason; }
    public int detailX() { return detailX; }
    public int detailY() { return detailY; }
}
