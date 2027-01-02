package com.openggf.level;

import java.util.Objects;

/** Native load profiles install object/HUD art without admitting campaign player DPLCs. */
public final class LevelArtInternalAccess {
    private LevelArtInternalAccess() { }

    /** Local presentation fallback only. No palette lease is needed to query it. */
    public static String stockLookSeats(LevelManager manager) {
        return manager != null && manager.getCurrentLevel() instanceof AbstractLevel level
                ? level.stockLookSeats() : "";
    }

    public static void initializeObjectArt(LevelManager level) {
        Objects.requireNonNull(level, "level").initObjectArt();
    }

    /** Query the rows submitted for this picture, including held and rewound pictures. */
    public static boolean mayShowHighBackgroundTiles(LevelManager level) {
        return level.spritePresentationRenderer().mayShowHighBackgroundTiles();
    }

    /** World origin of the foreground being drawn, including held and interpolated pictures. */
    public static int foregroundLeft(LevelManager level) {
        return (int) level.spritePresentationRenderer().foregroundOriginX();
    }

    public static int foregroundTop(LevelManager level) {
        return (int) level.spritePresentationRenderer().foregroundOriginY();
    }

    /** Install dual-camera ring cursors before the new manager's first placement reset. */
    public static void initializeNativeCompetitionRings(LevelManager level,
            com.openggf.level.rings.NativeCompetitionRingStreaming streaming) {
        LevelManagerInitializationSupport.initializeNativeCompetitionRings(
                Objects.requireNonNull(level, "level"), Objects.requireNonNull(streaming, "streaming"));
    }
}
