package com.openggf.game.sonic2.objects;

import com.openggf.level.objects.ObjectVisualFacing;

import com.openggf.game.sonic2.audio.Sonic2Sfx;
import com.openggf.game.PlayableEntity;
import com.openggf.game.sonic2.Sonic2ObjectArtKeys;
import com.openggf.graphics.GLCommand;
import com.openggf.graphics.RenderPriority;
import com.openggf.level.objects.AbstractObjectInstance;
import com.openggf.level.objects.ObjectRenderManager;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.RewindRecreateContext;
import com.openggf.level.objects.RewindRecreatable;
import com.openggf.level.render.PatternSpriteRenderer;

import java.util.List;
import java.util.logging.Logger;

/**
 * HTZ Fire Shooter (Obj20, routines 0-6).
 * Obj20_Init through loc_23136 (s2.asm:48919-49001)
 *
 * A stationary fire source that periodically shoots paired fireballs.
 * Subtype encoding:
 * - High nibble (bits 7-4): velocity = -((subtype << 3) & 0x780)
 * - Low nibble (bits 3-0): fire interval = (subtype & 0x0F) << 4 frames
 *
 * State machine:
 * ANIMATING (routine 2) -> FIRING (routine 4) -> COOLDOWN (routine 6) -> ANIMATING
 *
 * Animation script (Ani_obj20 anim 0): delay $B, frames 2, 3, then $FC (advance routine).
 * Frame 4 spans the shot, then $FD selects anim 1 (frame 5 looping).
 * On cooldown expiry, resets to anim 0.
 */
public class HtzFireShooterObjectInstance extends AbstractObjectInstance implements RewindRecreatable, ObjectVisualFacing.Container {
    // Obj20 source eruption has no shared horizontal front; each mirrored projectile owns its own facing and anchor.

    private static final Logger LOG = Logger.getLogger(HtzFireShooterObjectInstance.class.getName());

    private static final int PRIORITY = 3;

    // Animation constants from Ani_obj20
    private static final int ANIM_DELAY = 0x0B; // 12 ticks per frame including the load
    private static final int FIRE_TRIGGER_DURATION = 5; // ROM: cmpi.b #5,anim_frame_duration

    private enum State {
        ANIMATING,  // Routine 2: looping fire animation
        FIRING,     // Routine 4: spawn projectiles on trigger frame
        COOLDOWN    // Routine 6: timer countdown before restart
    }

    private int currentX;
    private int currentY;
    private int projectileVel;  // Velocity for spawned projectiles (8.8 format)
    private int reloadTime;     // Frames between fire cycles

    private State state;
    private int animFrame;
    private int animTimer;
    private int cooldownTimer;

    public HtzFireShooterObjectInstance(ObjectSpawn spawn) {
        super(spawn, "Fire Shooter");
        this.currentX = spawn.x();
        this.currentY = spawn.y();

        // Decode subtype from Obj20_Init (s2.asm:48930-48942)
        int subtype = spawn.subtype() & 0xFF;
        int vel = (subtype << 3) & 0x780;
        this.projectileVel = -vel;
        this.reloadTime = (subtype & 0x0F) << 4;

        if (projectileVel == 0) {
            LOG.warning("HtzFireShooter at (" + currentX + "," + currentY + ") has zero projectile velocity (subtype=0x" + Integer.toHexString(subtype) + ")");
        }

        // Start in ANIMATING state (routine 2)
        this.state = State.ANIMATING;
        this.animFrame = 2;
        // Obj20_Init falls through to loc_23076 and loads pose 2 on the first update.
        this.animTimer = ANIM_DELAY + 1;
        this.cooldownTimer = reloadTime;
    }

    @Override
    public HtzFireShooterObjectInstance recreateForRewind(RewindRecreateContext ctx) {
        return new HtzFireShooterObjectInstance(ctx.spawn());
    }

    @Override
    public void update(int vIntRunCount, PlayableEntity playerEntity) {
        switch (state) {
            case ANIMATING -> updateAnimating();
            case FIRING -> updateFiring();
            case COOLDOWN -> updateCooldown();
        }
    }

    private void updateAnimating() {
        if (--animTimer >= 0) return;
        if (animFrame == 2) {
            animFrame = 3;
            animTimer = ANIM_DELAY;
        } else {
            // Anim_End_FC (s2.asm:30482-30489) advances the routine alone.
            state = State.FIRING;
            animTimer = 0;
        }
    }

    private void updateFiring() {
        // loc_23084 (s2.asm:48949-48968) tests the duration before animation.
        if (animTimer == FIRE_TRIGGER_DURATION) {
            fireProjectiles();
            state = State.COOLDOWN;
            cooldownTimer = reloadTime;
        }
        if (--animTimer < 0) {
            animFrame = 4;
            animTimer = ANIM_DELAY;
        }
    }

    private void updateCooldown() {
        // loc_2311E (s2.asm:48991-49001) restarts anim 0 on the underflow pass.
        if (--cooldownTimer < 0) {
            state = State.ANIMATING;
            animFrame = 2;
            animTimer = ANIM_DELAY;
        } else if (animFrame == 4) {
            // Anim_End_FD (s2.asm:30475-30481) selects script 1 on underflow.
            // The following call loads pose 5, which loops until reload.
            if (animTimer < 0) {
                animFrame = 5;
            } else {
                animTimer--;
            }
        }
    }

    /**
     * Spawn two mirrored fire projectiles.
     * ROM: s2.asm:48483-48522
     */
    private void fireProjectiles() {
        // First projectile: inherits parent velocity and orientation
        HtzFireProjectileObjectInstance proj1 = new HtzFireProjectileObjectInstance(
                currentX, currentY, projectileVel, projectileVel, false);
        spawnDynamicObject(proj1);

        // Second projectile: negated X velocity, H-flipped
        // ROM: neg.w x_vel(a1) / bset #render_flags.x_flip,render_flags(a1)
        HtzFireProjectileObjectInstance proj2 = new HtzFireProjectileObjectInstance(
                currentX, currentY, -projectileVel, projectileVel, true);
        spawnDynamicObject(proj2);

        // ROM: move.w #SndID_ArrowFiring,d0 / jsr (PlaySound).l
        services().playSfx(Sonic2Sfx.ARROW_FIRING.id);
    }

    @Override
    public int getX() {
        return currentX;
    }

    @Override
    public int getY() {
        return currentY;
    }

    @Override
    public int getPriorityBucket() {
        return RenderPriority.clamp(PRIORITY);
    }

    @Override
    public void appendRenderCommands(List<GLCommand> commands) {
        ObjectRenderManager renderManager = services().renderManager();
        if (renderManager == null) {
            return;
        }

        // Fire source uses LAVA_BUBBLE sheet (ArtNem_HtzFireball2 + Obj20_MapUnc_23254)
        PatternSpriteRenderer renderer = renderManager.getRenderer(Sonic2ObjectArtKeys.LAVA_BUBBLE);
        if (renderer == null || !renderer.isReady()) {
            return;
        }

        renderer.drawFrameIndex(animFrame, currentX, currentY, false, false);
    }
}
