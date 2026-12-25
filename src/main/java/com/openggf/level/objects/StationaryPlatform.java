package com.openggf.level.objects;

/**
 * A native platform whose selected placement stays on one bank. Its object
 * keeps its own collision routine, art, standing history and vertical motion
 * when the runway repeats under it. Only the bank origin changes.
 */
public interface StationaryPlatform extends ObjectInstance {
    void placeStationaryX(int centreX);

    /** A held mount gets contact and drawing immediately, without an object update. */
    default void prepareHeldPose() { }

    /** Additional displacement of the visible deck relative to this object. */
    default int deckDisplacement() { return 0; }

    /** A platform sharing tiles with a later boss can use its retained sheet. */
    default void drawStationary() { appendRenderCommands(java.util.List.of()); }
}
