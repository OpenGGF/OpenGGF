package com.openggf.game.sonic3k.objects.bosses;

import com.openggf.game.CharacterKey;
import com.openggf.game.PlayableEntity;
import com.openggf.game.rewind.RewindTransient;
import com.openggf.game.sonic3k.Sonic3kObjectArtKeys;
import com.openggf.game.sonic3k.constants.Sonic3kObjectIds;
import com.openggf.graphics.GLCommand;
import com.openggf.level.objects.AbstractObjectInstance;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.RewindRecreateContext;
import com.openggf.level.objects.RewindRecreateObjectLinks;
import com.openggf.level.objects.RewindRecreatable;
import com.openggf.level.render.PatternSpriteRenderer;
import com.openggf.sprites.playable.AbstractPlayableSprite;

import java.util.List;

/**
 * Robotnik head child for S3K {@code Obj_MHZEndBoss}.
 *
 * <p>ROM reference: {@code ChildObjDat_7699C -> Obj_RobotnikHead4}. The child
 * follows the parent at offset {@code (0,-$1C)}, uses {@code Map_RobotnikShip}
 * frames 0/1/2/3, inherits child priority, and deletes when parent {@code $38}
 * bit 5 is set during the post-capsule ship handoff.
 */
public final class MhzEndBossRobotnikHeadChild extends AbstractObjectInstance implements RewindRecreatable {
    private static final int Y_OFFSET = -0x1C;
    private static final int PARENT_FLAGS_OFFSET = 0x38;
    private static final int DELETE_WHEN_PARENT_FLAG = 0x20;
    private static final int HEAD_FRAME_HURT = 2;
    private static final int HEAD_FRAME_DEFEATED = 3;
    private static final int HEAD_ANIMATION_DELAY = 5;
    private static final int RENDER_HALF_WIDTH = 0x10;
    private static final int RENDER_HALF_HEIGHT = 0x08;

    @RewindTransient(reason = "Structural parent link; position, priority, and hurt state derive from parent boss.")
    private final MhzEndBossInstance parent;
    private int x;
    private int y;
    private int animationTimer;
    private int rawMappingFrame;
    private int mappingFrame;
    private boolean initialized;
    private boolean eggRobo;

    private MhzEndBossRobotnikHeadChild() {
        this(placeholderParentForRewindProbe());
    }

    public MhzEndBossRobotnikHeadChild(MhzEndBossInstance parent) {
        super(new ObjectSpawn(parent.getX(), parent.getY() + Y_OFFSET,
                        Sonic3kObjectIds.MHZ_END_BOSS, 0, 0, false, 0),
                "MHZEndBossRobotnikHead");
        this.parent = parent;
        refreshFromParent();
    }

    @Override
    public com.openggf.game.mutators.ObjectHeadRole headPresentationRole() {
        return com.openggf.game.mutators.ObjectHeadRole.BOSS;
    }

    @Override
    public AbstractObjectInstance recreateForRewind(RewindRecreateContext ctx) {
        MhzEndBossInstance liveParent = RewindRecreateObjectLinks.nearestLiveObject(
                ctx, MhzEndBossInstance.class);
        return liveParent != null ? new MhzEndBossRobotnikHeadChild(liveParent) : null;
    }

    private static MhzEndBossInstance placeholderParentForRewindProbe() {
        return new MhzEndBossInstance(new ObjectSpawn(
                -0xC0,
                0,
                Sonic3kObjectIds.MHZ_END_BOSS,
                0,
                0,
                false,
                0));
    }

    @Override
    public boolean isPersistent() {
        // Obj_RobotnikHead4 tests parent $38 bit 5, then Draw_Sprite.
        // Those routines have no range cull; update owns native retirement.
        return true;
    }

    @Override
    public void update(int vIntRunCount, PlayableEntity player) {
        refreshFromParent();
        if ((parent.getCustomFlag(PARENT_FLAGS_OFFSET) & DELETE_WHEN_PARENT_FLAG) != 0) {
            setDestroyed(true);
            return;
        }
        if (!initialized) {
            // ChildObjDat_7699C creates Obj_RobotnikHead4. Its first dispatch
            // uses Obj_RobotnikHead3Init and samples Player_1.character_id
            // (sonic3k.asm:157834-157837,136312-136315,136254-136260).
            initialized = true;
            var players = services().playerQuery();
            eggRobo = players != null && players.mainPlayerOrNull() instanceof AbstractPlayableSprite main
                    && CharacterKey.KNUCKLES.equals(main.characterKey());
            if (eggRobo) {
                EggRoboHeadArt.submit(services());
            }
        } else {
            updateMappingFrame();
        }
        updateDynamicSpawn(x, y);
    }

    private void refreshFromParent() {
        x = parent.getX();
        y = parent.getY() + Y_OFFSET;
    }

    private void updateMappingFrame() {
        // Obj_RobotnikHead3End (sonic3k.asm:136290-136295) holds the
        // animation timer on frame 3 until the ship clears its defeat flag.
        boolean defeatedPose = parent.showsDefeatedHead();
        if (mappingFrame == HEAD_FRAME_DEFEATED && defeatedPose) {
            return;
        }
        // Animate_RawNoSST (sonic3k.asm:177432-177454) advances before
        // reading the frame and keeps the last mapping until timer underflow.
        if (--animationTimer < 0) {
            // The end routine selects AniRaw_RobotnikHead even for Egg Robo
            // (sonic3k.asm:136290-136295,136785-136789).
            animationTimer = eggRobo && !parent.isDefeated() ? 0x0F : HEAD_ANIMATION_DELAY;
            rawMappingFrame ^= 1;
            mappingFrame = rawMappingFrame;
        }
        if (defeatedPose) {
            mappingFrame = HEAD_FRAME_DEFEATED;
        } else if (parent.getState().invulnerable) {
            mappingFrame = HEAD_FRAME_HURT;
        }
    }

    @Override
    public int getX() {
        return x;
    }

    @Override
    public int getY() {
        return y;
    }

    @Override
    public void appendRenderCommands(List<GLCommand> commands) {
        if (isDestroyed()) {
            return;
        }
        PatternSpriteRenderer renderer = getRenderer(eggRobo
                ? Sonic3kObjectArtKeys.EGG_ROBO_HEAD : Sonic3kObjectArtKeys.ROBOTNIK_SHIP);
        if (renderer == null) {
            return;
        }
        boolean flipX = (parent.getState().renderFlags & 1) != 0;
        renderer.drawFrameIndex(mappingFrame, x, y, flipX, false);
    }

    @Override
    public int getPriorityBucket() {
        return parent.getPriorityBucket();
    }

    @Override
    public int getOnScreenHalfWidth() {
        return RENDER_HALF_WIDTH;
    }

    @Override
    public int getOnScreenHalfHeight() {
        return RENDER_HALF_HEIGHT;
    }

    @Override
    public boolean isHighPriority() {
        return parent.isHighPriority();
    }
}
