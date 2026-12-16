package com.openggf.game.sonic1.objects.badniks;

import com.openggf.game.PlayableEntity;
import com.openggf.graphics.GLCommand;
import com.openggf.graphics.RenderPriority;
import com.openggf.level.objects.AbstractProjectileInstance;
import com.openggf.level.objects.ObjectArtKeys;
import com.openggf.level.objects.ObjectDrawInternalAccess;
import com.openggf.level.objects.ObjectLifetimeOps;
import com.openggf.level.objects.ObjectRenderManager;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.SpawnCoordinateZeroScalarArgsRewindRecreatable;
import com.openggf.level.objects.SpritePassSubmission;
import com.openggf.level.objects.SubpixelMotion;
import com.openggf.level.render.PatternSpriteRenderer;

import java.util.List;

/**
 * Green Newtron shot (object $23, subtype 1). Msl_Main selects routine 8
 * and queues the first frame at the spawn position.
 */
public class Sonic1NewtronMissileInstance extends AbstractProjectileInstance
        implements SpawnCoordinateZeroScalarArgsRewindRecreatable, SpritePassSubmission {

    // Collision: obColType = $87 -> category HURT ($80), size index 7
    private static final int COLLISION_SIZE_INDEX = 0x07;

    // .missile (_anim/Buzz Bomber Missile.asm:13-15) holds each frame for two updates.
    private static final int ACTIVE_ANIM_SPEED = 2;

    private boolean facingLeft;
    private int animTimer;
    private int animFrame;

    /**
     * Creates a missile spawned by a Type 1 Newtron.
     *
     * @param x         Starting X position (Newtron X + offset)
     * @param y         Starting Y position (Newtron Y - 8)
     * @param xVel      X velocity in subpixels ($200 or -$200)
     * @param facingLeft Direction the parent Newtron was facing
     */
    public Sonic1NewtronMissileInstance(int x, int y, int xVel, boolean facingLeft) {
        super(new ObjectSpawn(x, y, 0x23, 1, 0, false, 0), "NewtronMissile",
                xVel, 0, 0, COLLISION_SIZE_INDEX);
        this.facingLeft = facingLeft;
        touchCollisionActive = false;
    }

    @Override
    public int getOnScreenHalfWidth() {
        return 8; // Msl_Main (_incObj/22, 23 Badnik - Buzz Bomber and Missile.asm:166-171)
    }

    @Override
    public boolean isPersistent() {
        // Only the missile's own render-bit check can retire it.
        return !isDestroyed();
    }

    @Override
    public boolean submitsToSpritePass() {
        return touchCollisionActive && !isDestroyed();
    }

    @Override
    public void update(int vIntRunCount, PlayableEntity playerEntity) {
        // Msl_Main (_incObj/22, 23 Badnik - Buzz Bomber and Missile.asm:162-179)
        // writes $87 only when the slot first runs, then jumps directly to animation.
        if (!touchCollisionActive) {
            touchCollisionActive = true;
            return;
        }
        // Msl_FromNewt (_incObj/22, 23 Badnik - Buzz Bomber and Missile.asm:263-272)
        // checks the previous BuildSprites result before SpeedToPos.
        if (!ObjectDrawInternalAccess.completedSpritePassOnScreen(this)) {
            ObjectLifetimeOps.expireDynamic(this);
            return;
        }
        SubpixelMotion.moveX(motionState);
        currentX = motionState.x;
        if (++animTimer >= ACTIVE_ANIM_SPEED) {
            animTimer = 0;
            animFrame = (animFrame == 0) ? 1 : 0;
        }
    }

    @Override
    public int getPriorityBucket() {
        return RenderPriority.clamp(3); // obPriority = 3
    }

    @Override
    public void appendRenderCommands(List<GLCommand> commands) {
        if (!submitsToSpritePass()) return;
        ObjectRenderManager renderManager = services().renderManager();
        if (renderManager == null) {
            return;
        }

        // Newtron missile reuses Buzz Bomber missile art with animation 1 (active ball)
        PatternSpriteRenderer renderer = renderManager.getRenderer(ObjectArtKeys.BUZZ_BOMBER_MISSILE);
        if (renderer == null || !renderer.isReady()) {
            return;
        }

        // Active missile frames: 2 + animFrame (Ball1=2, Ball2=3 in missile sprite sheet)
        int renderedFrame = 2 + animFrame;
        renderer.drawFrameIndex(renderedFrame, currentX, currentY, !facingLeft, false);
    }
}
