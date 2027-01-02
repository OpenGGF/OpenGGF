package com.openggf.level.objects;

import com.openggf.graphics.SpriteSatEntry;
import com.openggf.graphics.SpriteSatInternalAccess;
import com.openggf.level.render.SpriteSlotEmission;

import java.util.List;

/**
 * The last picture of an object a runway has retired. It holds sprite pieces
 * and no object, so it cannot move, touch, sound or start anything, and it
 * takes no object slot. Positions are in the world it was captured in.
 */
public record RunwayRemnant(int slot, int bucket, int occlusionMask, List<SpriteSatEntry> pieces) {
    public RunwayRemnant { pieces = List.copyOf(pieces); }

    public int right() {
        int right = Integer.MIN_VALUE;
        for (var entry : pieces) right = Math.max(right, entry.piece().endXExclusive());
        return right;
    }

    /** Sorts behind every live slot, in the order the objects themselves had. */
    public SpriteSlotEmission emission(SpriteSatInternalAccess.Engine table, int dx) {
        return new SpriteSlotEmission(DormantObjectLayer.SLOT_BASE / 2 + slot, bucket, occlusionMask,
                () -> table.submitWithheld(pieces, dx));
    }
}
