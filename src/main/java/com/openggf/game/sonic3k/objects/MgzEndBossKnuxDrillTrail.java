package com.openggf.game.sonic3k.objects;

import com.openggf.game.PlayableEntity;
import com.openggf.game.rewind.RewindCapturedReference;
import com.openggf.game.sonic3k.Sonic3kObjectArtKeys;
import com.openggf.graphics.GLCommand;
import com.openggf.level.objects.AbstractObjectInstance;
import com.openggf.level.objects.ObjectLifetimeOps;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.ObjectVisualFacing;
import com.openggf.level.objects.RewindRecreateContext;
import com.openggf.level.objects.RewindRecreatable;
import com.openggf.level.objects.TouchResponseProvider;

import java.util.List;

/** A moving, then stationary, drill spark. loc_6CD42 (sonic3k.asm:143616-143679). */
final class MgzEndBossKnuxDrillTrail extends AbstractObjectInstance
        implements RewindRecreatable, TouchResponseProvider, ObjectVisualFacing.NonDirectional {
    @RewindCapturedReference(reason = "Only the emitting drill can stop and retire its trail")
    private MgzEndBossKnuxDrillChild drill;
    private int x;
    private int y;
    private int dx;
    private int dy;
    private int life = 0x2F;
    private boolean initialized;
    private boolean stopped;

    MgzEndBossKnuxDrillTrail(MgzEndBossKnuxDrillChild drill, int x, int y, int dx, int dy) {
        this(new ObjectSpawn(x, y, 0, dy < 0 ? 2 : 0, 0, false, 0));
        this.drill = drill;
        this.dx = dx;
        this.dy = dy;
    }

    private MgzEndBossKnuxDrillTrail(ObjectSpawn spawn) {
        super(spawn, "MGZKnuxDrillTrail");
        x = spawn.x();
        y = spawn.y();
    }

    @Override
    public void update(int vIntRunCount, PlayableEntity player) {
        if (drill.isDestroyed()) {
            ObjectLifetimeOps.expireDynamic(this);
        } else if (!initialized) {
            initialized = true;
        } else if (stopped) {
            // loc_6CDB0 tests the joint's Y only on the matching pass.
            if (drill.retireTrail(dy < 0, y)) ObjectLifetimeOps.expireDynamic(this);
        } else if (drill.trailStopped(dy < 0)) {
            stopped = true;
        } else {
            x += dx;
            y += dy;
            if (--life < 0) ObjectLifetimeOps.expireDynamic(this);
        }
    }

    // word_6D794 (sonic3k.asm:144629-144631) supplies both the frame and touch size.
    @Override public int getCollisionFlags() { return 0x98; }
    @Override public int getCollisionProperty() { return 0; }
    @Override public int getX() { return x; }
    @Override public int getY() { return y; }
    @Override public int getPriorityBucket() { return 6; }

    @Override
    public void appendRenderCommands(List<GLCommand> commands) {
        var renderer = getRenderer(Sonic3kObjectArtKeys.MGZ_ENDBOSS);
        if (renderer != null && renderer.isReady()) renderer.drawFrameIndex(0x16, x, y, false, false);
    }

    @Override
    public AbstractObjectInstance recreateForRewind(RewindRecreateContext context) {
        return new MgzEndBossKnuxDrillTrail(context.spawn());
    }
}
