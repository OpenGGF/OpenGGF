package com.openggf.game.sonic3k.objects;

import com.openggf.game.PlayableEntity;
import com.openggf.game.sonic3k.Sonic3kObjectArtKeys;
import com.openggf.graphics.GLCommand;
import com.openggf.level.objects.AbstractObjectInstance;
import com.openggf.level.objects.ObjectLifetimeOps;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.SpawnDefaultArgsRewindRecreatable;
import com.openggf.level.objects.SubpixelMotion;
import com.openggf.level.render.PatternSpriteRenderer;

import java.util.List;

/**
 * Falling visual shard spawned by {@link LbzPipePlugObjectInstance}.
 *
 * <p>ROM reference: {@code loc_275B2} and the falling children allocated by
 * {@code PipePlugSmashObject} ({@code sonic3k.asm:53724-53819}).
 */
final class LbzPipePlugShardInstance extends AbstractObjectInstance
        implements SpawnDefaultArgsRewindRecreatable {
    private static final int FALL_GRAVITY = 0x18;
    private static final int PRIORITY_BUCKET = 4;

    private final SubpixelMotion.State motion;
    private boolean animatedSmallShard;
    private int mappingFrame;
    private int framePieceIndex;
    private int animFrame;

    LbzPipePlugShardInstance(ObjectSpawn spawn, int mappingFrame, int framePieceIndex,
            int xVel, int yVel, boolean animatedSmallShard) {
        super(spawn, "LBZPipePlugShard");
        this.mappingFrame = mappingFrame;
        this.framePieceIndex = framePieceIndex;
        this.animFrame = mappingFrame;
        this.animatedSmallShard = animatedSmallShard;
        this.motion = new SubpixelMotion.State(spawn.x(), spawn.y(), 0, 0, xVel, yVel);
    }

    @Override
    public void update(int vIntRunCount, PlayableEntity player) {
        if (animatedSmallShard) {
            mappingFrame = animFrame;
            animFrame++;
            if (animFrame >= 6) {
                animFrame = 0;
            }
        }
        boolean visible = isWithinSolidContactBounds();
        SubpixelMotion.moveSprite2(motion);
        motion.yVel += FALL_GRAVITY;
        updateDynamicSpawn(motion.x, motion.y);
        // loc_27592 and loc_275B2 use the previous draw sign. Both paths
        // retire at loc_275AC (sonic3k.asm:53684-53709).
        if (!visible) {
            ObjectLifetimeOps.deleteNoRespawn(this);
        }
    }

    @Override
    public int getPriorityBucket() {
        return PRIORITY_BUCKET;
    }

    @Override
    public int getOnScreenHalfWidth() {
        // Both child loops copy width_pixels from Obj_LBZPipePlug
        // (sonic3k.asm:53560-53565,53757-53761,53812-53816).
        return 0x10;
    }

    @Override
    public int getOnScreenHalfHeight() {
        // FixBugs = 0 omits the height copy for both newly allocated
        // piece types. Only the reused plug keeps its $20 vertical margin.
        // The fixed build copies both dimensions. Render_Sprites tests
        // the actual height byte (sonic3k.asm:36397-36405).
        return 0;
    }

    @Override
    public void appendRenderCommands(List<GLCommand> commands) {
        PatternSpriteRenderer renderer = getRenderer(Sonic3kObjectArtKeys.LBZ_PIPE_PLUG);
        if (renderer != null) {
            if (framePieceIndex >= 0) {
                renderer.drawFramePieceByIndex(mappingFrame, framePieceIndex, getX(), getY(), false, false);
            } else {
                renderer.drawFrameIndex(mappingFrame, getX(), getY(), false, false, 2);
            }
        }
    }
}
