package com.openggf.game.sonic3k.objects;

import com.openggf.game.PlayableEntity;
import com.openggf.game.sonic3k.Sonic3kObjectArtKeys;
import com.openggf.graphics.GLCommand;
import com.openggf.level.objects.AbstractObjectInstance;
import com.openggf.level.objects.ObjectLifetimeOps;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.RewindRecreateContext;
import com.openggf.level.objects.RewindRecreatable;
import com.openggf.level.render.PatternSpriteRenderer;

import java.util.List;

/** loc_6D16A (sonic3k.asm:143986-144013) sets up Obj_Wait before the first emission. */
final class MgzEndBossKnuxCollapseEmitter extends AbstractObjectInstance
        implements RewindRecreatable {
    private int emissionsRemaining = 9;
    private boolean highBand;
    private int emissionTimer = 1;

    MgzEndBossKnuxCollapseEmitter() { this(0, 0, false); }

    MgzEndBossKnuxCollapseEmitter(int x, int y, boolean highBand) {
        super(new ObjectSpawn(x, y, 0, highBand ? 1 : 0, 0, false, 0), "MGZKnuxCollapseEmitter");
        this.highBand = highBand;
    }

    @Override
    public void update(int vIntRunCount, PlayableEntity player) {
        if (emissionTimer-- > 0) return;
        // loc_6D1A6 decrements before its signed test. The tenth callback
        // deletes the emitter without creating another random-number consumer.
        if (--emissionsRemaining < 0) {
            ObjectLifetimeOps.expireDynamic(this);
            return;
        }
        emissionTimer = 3;
        spawnChild(() -> new Particle(getX(), getY(), highBand));
    }

    @Override public void appendRenderCommands(List<GLCommand> commands) { }
    int emissionsRemainingForTesting() { return emissionsRemaining; }

    @Override public AbstractObjectInstance recreateForRewind(RewindRecreateContext ctx) {
        return new MgzEndBossKnuxCollapseEmitter(ctx.spawn().x(), ctx.spawn().y(), ctx.spawn().subtype() != 0);
    }

    static final class Particle extends AbstractObjectInstance implements RewindRecreatable {
        private int xFixed, yFixed, xVel, yVel, frame;
        private boolean initialized;
        Particle() { this(0, 0, false); }
        Particle(int x, int y, boolean highBand) {
            super(new ObjectSpawn(x, y, 0, highBand ? 1 : 0, 0, false, 0), "MGZKnuxCollapseParticle");
            this.xFixed = x << 8; this.yFixed = y << 8;
        }
        @Override public void update(int vIntRunCount, PlayableEntity player) {
            // Only an admitted particle runs sub_6D1DE (sonic3k.asm:144014-144055).
            if (!initialized) {
                initialized = true;
                int random = services().rng().nextRaw();
                frame = switch (random & 3) { case 1 -> 1; case 2 -> 2; default -> 0; };
                xVel = random & 0x3FF;
                if ((xVel & 1) != 0) xVel = -xVel;
                if (getSpawn().subtype() != 0) {
                    yVel = ((random >>> 16) & 0x1FF) + 0x200;
                    if ((yVel & 1) != 0) yVel = -yVel;
                }
            }
            xFixed += xVel;
            yFixed += yVel;
            yVel += 0x20; // MoveSprite_LightGravity (sonic3k.asm:178448-178460).
            if (getY() > services().camera().getY() + 0x140) ObjectLifetimeOps.expireDynamic(this);
        }
        @Override public int getX() { return xFixed >> 8; }
        @Override public int getY() { return yFixed >> 8; }
        @Override public int getPriorityBucket() { return 2; }
        @Override public boolean isHighPriority() { return true; }
        @Override public void appendRenderCommands(List<GLCommand> commands) {
            PatternSpriteRenderer renderer = getRenderer(Sonic3kObjectArtKeys.MGZ_ENDBOSS_DEBRIS);
            if (renderer != null && renderer.isReady()) renderer.drawFrameIndex(frame, getX(), getY(), false, false);
        }
        @Override public AbstractObjectInstance recreateForRewind(RewindRecreateContext ctx) {
            return new Particle(ctx.spawn().x(), ctx.spawn().y(), ctx.spawn().subtype() != 0);
        }
    }
}
