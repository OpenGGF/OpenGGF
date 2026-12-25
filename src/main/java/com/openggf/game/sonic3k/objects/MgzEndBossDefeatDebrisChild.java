package com.openggf.game.sonic3k.objects;

import com.openggf.game.PlayableEntity;
import com.openggf.game.sonic3k.Sonic3kObjectArtKeys;
import com.openggf.graphics.GLCommand;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.ObjectVisualFacing;
import com.openggf.level.objects.SpawnRewindRecreatable;
import com.openggf.level.render.PatternSpriteRenderer;

import java.util.List;

/**
 * Three flying MGZ end-boss fragments spawned at defeat.
 *
 * <p>ROM: {@code ChildObjDat_6D822 -> loc_6CFBE} (sonic3k.asm:143833-143849).
 * First pass configures {@code Map_MGZEndBoss} frames $2E-$30, priority
 * ($300 for index 0, $200 for indices 1-2), and {@code Set_IndexedVelocity}
 * starting at velocity index $28, then switches to {@code Obj_FlickerMove}
 * (sonic3k.asm:179086-179100) for subsequent passes.
 */
public class MgzEndBossDefeatDebrisChild extends MgzEndBossLoosePart
        implements SpawnRewindRecreatable, ObjectVisualFacing.PoseOwned {
    private static final int[][] OFFSETS = {
            {0x0C, -0x14},
            {-0x10, 0x08},
            {0x14, 0x08},
    };
    private static final int[][] VELOCITIES = {
            {0x300, -0x300},
            {-0x400, -0x300},
            {0x400, -0x300},
    };
    private static final int FIRST_FRAME = 0x2E;
    private int index;
    private boolean flipX;

    public MgzEndBossDefeatDebrisChild(int parentX, int parentY, int index, boolean flipX) {
        this(spawnFor(parentX, parentY, index, flipX));
    }

    public MgzEndBossDefeatDebrisChild(ObjectSpawn spawn) {
        super(spawn, "MGZEndBossDefeatDebris");
        // loc_6CFE2 (sonic3k.asm:143843-143848) converts 0, 2, 4 into consecutive frames.
        this.index = normalizedIndex(spawn.subtype() >>> 1);
        this.flipX = (spawn.renderFlags() & 1) != 0;
        visibleThisFrame = false;
    }

    private static ObjectSpawn spawnFor(int parentX, int parentY, int index, boolean flipX) {
        int normalizedIndex = normalizedIndex(index);
        return new ObjectSpawn(
                parentX + renderOffsetX(OFFSETS[normalizedIndex][0], flipX),
                parentY + OFFSETS[normalizedIndex][1],
                0, normalizedIndex * 2, flipX ? 1 : 0, false, 0);
    }

    private static int normalizedIndex(int index) {
        return Math.max(0, Math.min(index, OFFSETS.length - 1));
    }

    @Override
    public boolean isPersistent() {
        return true;
    }

    @Override
    public void update(int vIntRunCount, PlayableEntity player) {
        if (updateIfReleased()) return;
        // loc_6CFBE (sonic3k.asm:143833-143848) installs the velocity
        // without moving or drawing the fragments on the creation pass.
        startFlight(renderOffsetX(VELOCITIES[index][0], flipX), VELOCITIES[index][1], false);
    }

    @Override
    public int getPriorityBucket() {
        // loc_6CFBE (sonic3k.asm:143834-143842): word_6D782 $300 for index 0, $200 for indices 1-2.
        return index == 0 ? 6 : 4;
    }

    @Override
    public boolean isHighPriority() {
        // make_art_tile(ArtTile_MGZEndBossDebris,2,1).
        return true;
    }

    @Override
    public void appendRenderCommands(List<GLCommand> commands) {
        if (!visibleThisFrame) {
            return;
        }
        PatternSpriteRenderer renderer = getRenderer(Sonic3kObjectArtKeys.MGZ_ENDBOSS);
        if (renderer != null && renderer.isReady()) {
            renderer.drawFrameIndex(FIRST_FRAME + index, getX(), getY(), flipX, false);
        }
    }

    private static int renderOffsetX(int value, boolean flipX) {
        return flipX ? -value : value;
    }
}
