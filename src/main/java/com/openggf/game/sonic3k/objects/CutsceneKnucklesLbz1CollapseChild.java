package com.openggf.game.sonic3k.objects;

import com.openggf.level.objects.AbstractObjectInstance;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.RewindRecreateContext;
import com.openggf.level.objects.RewindRecreatable;

/**
 * LBZ1 collapsing building/pillar helper spawned by rival Knuckles.
 *
 * <p>ROM reference: {@code loc_6285A}. The ROM positions four helpers at
 * x=$3BC0/$3B80/$3B40/$3B00, y=$01A0, moves each upward under
 * {@code Obj_Wait}, and routes through {@code Obj_BossExpControl1} to emit
 * visible boss-explosion sprites.
 */
public final class CutsceneKnucklesLbz1CollapseChild extends AbstractS3kBossExplosionObjectInstance
        implements RewindRecreatable {
    private static final int[][] START_POSITIONS = {
            {0x3BC0, 0x01A0},
            {0x3B80, 0x01A0},
            {0x3B40, 0x01A0},
            {0x3B00, 0x01A0}
    };
    private final int subtype;
    private boolean initialized;

    CutsceneKnucklesLbz1CollapseChild(CutsceneKnucklesLbz1Instance parent, int subtype) {
        super(new ObjectSpawn(
                START_POSITIONS[subtype & 3][0],
                START_POSITIONS[subtype & 3][1],
                0,
                subtype & 3,
                0,
                false,
                0), "CutsceneKnuxLBZ1CollapseChild");
        this.subtype = subtype & 3;
    }

    CutsceneKnucklesLbz1CollapseChild(ObjectSpawn spawn) {
        this(null, spawn != null ? spawn.subtype() : 0);
    }

    @Override
    public AbstractObjectInstance recreateForRewind(RewindRecreateContext ctx) {
        CutsceneKnucklesLbz1Instance liveParent = CutsceneKnucklesLbz1RewindLinks.singleLiveParent(ctx);
        if (liveParent == null) {
            return null;
        }
        ObjectSpawn spawn = ctx.spawn();
        int capturedSubtype = spawn != null ? spawn.subtype() : subtype;
        return new CutsceneKnucklesLbz1CollapseChild(liveParent, capturedSubtype);
    }

    @Override public boolean isPersistent() { return true; }

    @Override
    protected boolean prepareExplosionStep() {
        // loc_6285A (sonic3k.asm:129606-129624) only installs the origin
        // and callback. loc_628A0 (sonic3k.asm:129627-129629) then moves
        // before every wait, including the passes without an explosion.
        if (!initialized) {
            initialized = true;
            return false;
        }
        y = (y - 4) & 0xFFFF;
        updateDynamicSpawn(x, y);
        return true;
    }
}
