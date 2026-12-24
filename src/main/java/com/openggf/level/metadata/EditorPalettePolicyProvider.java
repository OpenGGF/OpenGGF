package com.openggf.level.metadata;

/** Internal authoring capability; creator API and ownership contracts remain unchanged. */
public interface EditorPalettePolicyProvider {
    boolean isPaletteCellEditable(int line, int color);
    /** Whether a creator's ground may be drawn in this colour, which a game that keeps some for itself refuses. */
    default boolean isPaletteCellPaintable(int line, int color) { return true; }
}
