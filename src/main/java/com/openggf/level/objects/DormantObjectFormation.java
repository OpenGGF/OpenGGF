package com.openggf.level.objects;

import java.util.List;
import java.util.function.BooleanSupplier;

/**
 * Engine-only presentation for a layout entry that expands into multiple sprites.
 * Parts are derived from the detached instance's layout data without running its
 * update routine. Their visibility and drawing may read live presentation state.
 * Live native members implementing this interface retain the layout index of the
 * formation they belong to, so a remaining child can suppress the dormant pose.
 */
public interface DormantObjectFormation {
    List<Part> dormantParts();

    record Part(int x, int y, int bucket, int tileOcclusionPaletteMask,
                BooleanSupplier visible, Runnable draw) { }
}
