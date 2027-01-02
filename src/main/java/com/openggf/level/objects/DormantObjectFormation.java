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

    /** A single object split across slots. Its pieces retire with the root. */
    interface Linked extends DormantObjectFormation {
        default boolean awaitingFirstDisplay() { return false; }
    }

    /**
     * ObjPosLoad can admit an already drawable root after ExecuteObjects.
     * Keep its pieces together in the extra width until its first turn.
     */
    static boolean inMargin(ObjectServices services, int x) {
        var manager = services.objectManager();
        if (manager == null || !manager.dormantLayer.active()) return false;
        var camera = manager.camera();
        return x < camera.getX() || x >= camera.getX() + camera.getWidth();
    }

    /** Objects read the angle before the level loop adds the signed delta. */
    static int swingPhase() {
        int value = com.openggf.game.OscillationManager.getWord(0x18);
        int delta = com.openggf.game.OscillationManager.getWord(0x1a);
        return ((value - delta) >>> 8) & 0xff;
    }

    /** Reach extends the culling bounds around a pivot for a moving assembly. */
    record Part(int x, int y, int bucket, int tileOcclusionPaletteMask,
                BooleanSupplier visible, Runnable draw, int reach) {
        public Part(int x, int y, int bucket, int mask, BooleanSupplier visible, Runnable draw) {
            this(x, y, bucket, mask, visible, draw, 0);
        }

        public Part(ObjectSpawn pivot, int bucket, int mask, int reach, Runnable draw) {
            this(pivot.x(), pivot.y(), bucket, mask, () -> true, draw, reach);
        }
    }
}
