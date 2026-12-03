package com.openggf.game.sonic3k.objects;

import com.openggf.game.PlayableEntity;
import com.openggf.game.sonic3k.Sonic3kObjectArtKeys;
import com.openggf.graphics.GLCommand;
import com.openggf.level.objects.AbstractObjectInstance;
import com.openggf.level.objects.ObjectLifetimeOps;
import com.openggf.level.objects.ObjectRenderManager;
import com.openggf.level.objects.RewindRecreateContext;
import com.openggf.level.objects.RewindRecreatable;
import com.openggf.level.render.PatternSpriteRenderer;

import java.util.List;

/**
 * Bomb smoke, dispatched by AIZEndBossSmoke_Init / AIZEndBossSmoke_Animate
 * (sonic3k.asm:138733-138749).
 */
public class AizEndBossSmokeChild extends AbstractObjectInstance implements RewindRecreatable {

    // Both AniRaw_AIZEndBossSmoke scripts share the delays. The initial
    // frame/delay pair is skipped by Animate_RawMultiDelay's pre-increment
    // (sonic3k.asm:139240-139251,177654-177668).
    private static final int[] FRAME_DELAYS = {9, 2, 2};
    private final AizEndBossInstance boss;
    // posX/posY/moving are non-final so the rewind field capturer reapplies them
    // after the recreate hook rebuilds the smoke. This object has a null spawn,
    // so its position cannot be derived from spawn data.
    private int posX;
    private int posY;
    private boolean moving;
    private boolean initialized;
    private int animationIndex = -1;
    private int animTimer;
    private int mappingFrame;
    private boolean deletePending;
    private boolean difficultyAttack;

    public AizEndBossSmokeChild(AizEndBossInstance boss, int x, int y, boolean moving) {
        super(null, "AIZEndBossSmoke");
        this.boss = boss;
        this.posX = x;
        this.posY = y;
        this.moving = moving;
        this.animTimer = 0;
        this.mappingFrame = 0x18; // ObjDat_AIZEndBossSmoke (sonic3k.asm:139086-139088).
    }

    AizEndBossSmokeChild(AizEndBossInstance boss, int x, int y, boolean moving, boolean difficultyAttack) {
        this(boss, x, y, moving);
        this.difficultyAttack = difficultyAttack;
    }

    @Override
    public AbstractObjectInstance recreateForRewind(RewindRecreateContext ctx) {
        AizEndBossInstance restoredBoss = AizEndBossRewindLinks.nearestBoss(ctx);
        if (restoredBoss == null) {
            return null;
        }
        AizEndBossSmokeChild restored = new AizEndBossSmokeChild(restoredBoss, 0, 0, false);
        AizEndBossRewindLinks.seedCapturedScalars(restored, ctx);
        return restored;
    }

    @Override
    public void update(int vIntRunCount, PlayableEntity player) {
        if (isDestroyed()) return;
        if (deletePending || difficultyAttack && !boss.difficultyAttackIsLive()) {
            ObjectLifetimeOps.expireDynamic(this);
            return;
        }
        if (!initialized) {
            initialized = true;
            return;
        }
        if (--animTimer >= 0) return;

        animationIndex++;
        if (animationIndex == FRAME_DELAYS.length) {
            // Go_Delete_Sprite (sonic3k.asm:179227-179231) stamps the delete
            // routine. The current routine still draws before returning.
            deletePending = true;
            return;
        }
        animTimer = FRAME_DELAYS[animationIndex];
        mappingFrame = (moving ? 0x12 : 0x18) + animationIndex;
    }

    @Override
    public int getX() { return posX; }

    @Override
    public int getY() { return posY; }

    @Override
    public void appendRenderCommands(List<GLCommand> commands) {
        if (isDestroyed() || animationIndex < 0) return;

        ObjectRenderManager renderManager = services().renderManager();
        if (renderManager == null) return;

        PatternSpriteRenderer renderer = renderManager.getRenderer(Sonic3kObjectArtKeys.AIZ_END_BOSS);
        if (renderer == null || !renderer.isReady()) return;

        renderer.drawFrameIndex(mappingFrame, posX, posY, false, false);
    }

    @Override
    public boolean isHighPriority() { return false; }

    @Override
    public int getPriorityBucket() { return 2; }
}
