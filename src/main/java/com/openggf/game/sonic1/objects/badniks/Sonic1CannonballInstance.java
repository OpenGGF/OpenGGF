package com.openggf.game.sonic1.objects.badniks;

import com.openggf.debug.DebugColor;
import com.openggf.debug.DebugRenderContext;
import com.openggf.game.PlayableEntity;
import com.openggf.game.sonic1.audio.Sonic1Sfx;
import com.openggf.game.sonic1.constants.Sonic1ObjectIds;
import com.openggf.graphics.GLCommand;
import com.openggf.graphics.RenderPriority;
import com.openggf.level.objects.AbstractObjectInstance;
import com.openggf.level.objects.ExplosionObjectInstance;
import com.openggf.level.objects.ObjectArtKeys;
import com.openggf.level.objects.ObjectLifetimeOps;
import com.openggf.level.objects.ObjectRenderManager;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.RewindRecreateContext;
import com.openggf.level.objects.RewindRecreatable;
import com.openggf.level.objects.SubpixelMotion;
import com.openggf.level.objects.TouchResponseProvider;
import com.openggf.level.render.PatternSpriteRenderer;
import com.openggf.physics.ObjectTerrainUtils;
import com.openggf.physics.TerrainCheckResult;

import java.util.List;

/**
 * Cannonball (0x20) - Projectile thrown by Ball Hog (SBZ).
 * <p>
 * CBal_Main (_incObj/1E, 20 Badnik - Ball Hog and Cannonball.asm:105-123).
 * <p>
 * The cannonball bounces off the floor and eventually explodes. It uses the
 * Ball Hog's sprite sheet (Map_Hog) with frames 4 and 5 (alternating black
 * and red cannonball sprites).
 * <p>
 * Behavior:
 * <ul>
 *   <li>Falls under gravity (ObjectFall: addi.w #$38,obVelY)</li>
 *   <li>When hitting the floor, bounces with obVelY = -$300</li>
 *   <li>Floor angle (d3) controls X velocity direction reversal on slopes</li>
 *   <li>Explosion timer = subtype * 60 frames</li>
 *   <li>When timer expires, changes to ExplosionBomb (object $3F, sfx_Bomb)</li>
 *   <li>Animation alternates frames 4/5 every 6 ticks (obTimeFrame = 5, counts down)</li>
 *   <li>Deleted if Y > level bottom boundary + $E0</li>
 * </ul>
 * <p>
 * Collision: obColType = $87 (HURT category $80, size index $07)
 */
public class Sonic1CannonballInstance extends AbstractObjectInstance
        implements TouchResponseProvider, RewindRecreatable {

    // --- Collision ---
    // From disassembly: move.b #$87,obColType(a0)
    // $80 = HURT category, $07 = size index
    private static final int COLLISION_SIZE_INDEX = 0x07;

    // --- Physics ---
    // From ObjectFall: addi.w #$38,obVelY(a0)
    private static final int GRAVITY = 0x38;
    // From disassembly: move.w #-$300,obVelY(a0) - bounce velocity
    private static final int BOUNCE_VELOCITY = -0x300;

    // --- Animation ---
    // From disassembly: move.b #5,obTimeFrame(a0) (6 ticks per frame toggle)
    private static final int FRAME_DURATION = 6;
    // Cannonball uses frames 4 and 5 from Map_Hog
    private static final int BALL_FRAME_1 = 4; // Black cannonball
    private static final int BALL_FRAME_2 = 5; // Red cannonball

    // --- Render ---
    // From disassembly: move.b #3,obPriority(a0)
    private static final int RENDER_PRIORITY = 3;

    // --- Off-screen deletion offset ---
    // From disassembly: addi.w #$E0,d0 (added to v_limitbtm2)
    private static final int OFFSCREEN_Y_MARGIN = 0xE0;

    // --- Instance state ---
    private int currentX;
    private int currentY;
    private int xVelocity;
    private int yVelocity;
    /** Subpixel accumulators (xSub / ySub) for ROM-accurate 16:8 fixed-point integration. */
    private final SubpixelMotion.State motion = new SubpixelMotion.State(0, 0, 0, 0, 0, 0);
    private int explosionTimer; // cbal_time (objoff_30)
    private int animTimer;      // obTimeFrame countdown
    private int currentFrame;   // obFrame: toggles between 4 and 5
    private boolean destroyed;

    /**
     * Creates a cannonball at the given position.
     *
     * @param x           Spawn X position (from Ball Hog + offset)
     * @param y           Spawn Y position (from Ball Hog + offset)
     * @param xVel        Initial X velocity (-$100 left, +$100 right)
     * @param subtype     Ball Hog's subtype (explosion timer = subtype * 60)
     */
    public Sonic1CannonballInstance(int x, int y, int xVel, int subtype) {
        super(new ObjectSpawn(x, y, 0x20, subtype, 0, false, 0), "Cannonball");
        
        this.currentX = x;
        this.currentY = y;
        this.xVelocity = xVel;
        this.yVelocity = 0;       // move.w #0,obVelY(a1)

        // cbal_time = subtype * 60 frames
        // From disassembly: moveq #0,d0 / move.b obSubtype(a0),d0 / mulu.w #60,d0
        this.explosionTimer = (subtype & 0xFF) * 60;

        // move.b #4,obFrame(a0) - start on frame 4 (black cannonball)
        this.currentFrame = BALL_FRAME_1;
        // obTimeFrame zero-init: first subq will go to -1, immediately toggling frame
        this.animTimer = 0;
        this.destroyed = false;
    }

    @Override
    public AbstractObjectInstance recreateForRewind(RewindRecreateContext ctx) {
        ObjectSpawn spawn = ctx.spawn();
        return new Sonic1CannonballInstance(spawn.x(), spawn.y(), 0, spawn.subtype());
    }

    @Override
    public void update(int vIntRunCount, PlayableEntity playerEntity) {
        if (destroyed) {
            return;
        }

        // Cbal_Bounce routine (routine 2, but entered immediately after routine 0 setup)
        updateBounce(vIntRunCount, playerEntity);
    }

    /**
     * Cbal_Bounce: Main update - fall, bounce, check explosion timer, animate.
     * <pre>
     * Cbal_Bounce:
     *     jsr    (ObjectFall).l
     *     tst.w  obVelY(a0)
     *     bmi.s  Cbal_ChkExplode       ; if moving up, skip floor check
     *     jsr    (ObjFloorDist).l
     *     tst.w  d1                    ; has ball hit the floor?
     *     bpl.s  Cbal_ChkExplode       ; if not, branch
     *
     *     add.w  d1,obY(a0)
     *     move.w #-$300,obVelY(a0)     ; bounce
     *     tst.b  d3                    ; check floor angle
     *     beq.s  Cbal_ChkExplode       ; flat floor: no X change
     *     bmi.s  loc_8CA4              ; negative angle: leftward slope
     *     tst.w  obVelX(a0)
     *     bpl.s  Cbal_ChkExplode       ; moving right on right-slope: no change
     *     neg.w  obVelX(a0)            ; reverse to move right
     *     bra.s  Cbal_ChkExplode
     *
     * loc_8CA4:
     *     tst.w  obVelX(a0)
     *     bmi.s  Cbal_ChkExplode       ; moving left on left-slope: no change
     *     neg.w  obVelX(a0)            ; reverse to move left
     * </pre>
     */
    private void updateBounce(int vIntRunCount, PlayableEntity player) {
        // ROM ObjectFall (_incObj/sub ObjectFall & SpeedToPos.asm:8-23): X moves with
        // x_vel (no gravity), then Y moves with the OLD y_vel and gravity is added to
        // y_vel afterwards (one-frame delayed gravity). The previous manual
        // pre-increment applied gravity BEFORE the Y move, making the cannonball fall
        // one gravity-step too fast each frame and arrive ~2 frames early / 12px off
        // its bounce arc (SBZ1 f6081 cannonball hit 2 frames early).
        // motion is a persistent field; its xSub/ySub accumulators carry across frames.
        motion.x = currentX;
        motion.y = currentY;
        motion.xVel = xVelocity;
        motion.yVel = yVelocity;
        SubpixelMotion.objectFallXY(motion, GRAVITY);
        currentX = motion.x;
        currentY = motion.y;
        yVelocity = (short) motion.yVel;

        // tst.w obVelY(a0) / bmi.s Cbal_ChkExplode (tests POST-gravity velocity)
        if (yVelocity >= 0) {
            // Only check floor when moving downward
            TerrainCheckResult floorResult = ObjectTerrainUtils.checkFloorDistWithFlipAwareAngle(
                    currentX, currentY, 7);

            // tst.w d1 / bpl.s Cbal_ChkExplode
            if (floorResult.foundSurface() && floorResult.distance() < 0) {
                currentY += floorResult.distance(); // add.w d1,obY(a0)
                yVelocity = BOUNCE_VELOCITY;         // move.w #-$300,obVelY(a0)

                // ObjFloorDist2 (_incObj/sub ObjFloorDist.asm:27-36) snaps odd
                // angles to flat after applying tile flips. Only a signed slope
                // reverses an uphill throw in CBal_Bounce
                // (_incObj/1E, 20 Badnik - Ball Hog and Cannonball.asm:135-147).
                byte angle = floorResult.angle();
                if ((angle & 1) == 0 && angle != 0 && (angle < 0) != (xVelocity < 0)) {
                    xVelocity = -xVelocity;
                }
            }
        }

        // Cbal_ChkExplode: decrement explosion timer
        explosionTimer--;
        if (explosionTimer < 0) {
            // Timer expired: explode
            explode(vIntRunCount, player);
            return;
        }

        // Cbal_Animate: frame toggle animation
        animTimer--;
        if (animTimer < 0) {
            // move.b #5,obTimeFrame(a0) - reset timer
            animTimer = FRAME_DURATION - 1;
            // bchg #0,obFrame(a0) - toggle bit 0 of frame (4 <-> 5)
            currentFrame = (currentFrame == BALL_FRAME_1) ? BALL_FRAME_2 : BALL_FRAME_1;
        }

        // CBal_Animate (_incObj/1E, 20 Badnik - Ball Hog and Cannonball.asm:169-189)
        // uses only the unsigned lower boundary. FixBugs=0 queues the sprite
        // before this check. The fixed path checks first. Neither culls by X.
        int deleteThreshold = (services().camera().getMaxY() + OFFSCREEN_Y_MARGIN) & 0xFFFF;
        if ((currentY & 0xFFFF) > deleteThreshold) {
            destroyed = true;
            ObjectLifetimeOps.expireDynamic(this);
        }
    }

    private void explode(int vIntRunCount, PlayableEntity player) {
        destroyed = true;
        ObjectLifetimeOps.expireDynamic(this);

        var objects = services().objectManager();
        if (objects == null) {
            return;
        }

        // CBal_ChkExplode (_incObj/1E, 20 Badnik - Ball Hog and Cannonball.asm:150-166)
        // overwrites this slot. FixBugs=0 writes the unused $24 first, then
        // immediately replaces it with $3F. Only $3F ever runs.
        int slot = ObjectLifetimeOps.detachSlotForTransfer(this);
        var explosion = new ExplosionObjectInstance(Sonic1ObjectIds.EXPLOSION, currentX, currentY,
                services().renderManager(), Sonic1Sfx.BOSS_EXPLOSION.id);
        ObjectLifetimeOps.addReplacementAtTransferredSlot(objects, explosion, slot);
        // Expl_Main (_incObj/27, 3F Explosions.asm:72-84) plays its sound now.
        // The slot walk starts the animation countdown on the next pass.
        explosion.update(vIntRunCount, player);
    }

    // --- TouchResponseProvider ---

    @Override
    public int getCollisionFlags() {
        if (destroyed) {
            return 0;
        }
        // obColType = $87: HURT category ($80) + size index $07
        return 0x80 | (COLLISION_SIZE_INDEX & 0x3F);
    }

    @Override
    public int getCollisionProperty() {
        return 0;
    }

    // --- Rendering ---

    @Override
    public boolean isPersistent() {
        // DisplaySprite path: persistent while alive
        return !destroyed;
    }

    @Override
    public int getPriorityBucket() {
        // obPriority = 3
        return RenderPriority.clamp(RENDER_PRIORITY);
    }

    @Override
    public void appendRenderCommands(List<GLCommand> commands) {
        if (destroyed) {
            return;
        }

        ObjectRenderManager renderManager = services().renderManager();
        if (renderManager == null) {
            return;
        }

        // Cannonball uses the Ball Hog sprite sheet (Map_Hog)
        PatternSpriteRenderer renderer = renderManager.getRenderer(ObjectArtKeys.BALL_HOG);
        if (renderer == null || !renderer.isReady()) {
            return;
        }

        // Cannonball does not flip - no obStatus-based flipping
        renderer.drawFrameIndex(currentFrame, currentX, currentY, false, false);
    }

    @Override
    public void appendDebugRenderCommands(DebugRenderContext ctx) {
        // Red hitbox (cannonball hurts Sonic)
        ctx.drawRect(currentX, currentY, 7, 7, 1f, 0f, 0f);

        // Velocity arrow
        if (xVelocity != 0 || yVelocity != 0) {
            int endX = currentX + (xVelocity >> 5);
            int endY = currentY + (yVelocity >> 5);
            ctx.drawArrow(currentX, currentY, endX, endY, 1f, 0.5f, 0f);
        }

        String label = "Ball t" + explosionTimer + " f" + currentFrame;
        ctx.drawWorldLabel(currentX, currentY, -2, label, DebugColor.RED);
    }

    // --- Position accessors ---

    @Override
    public ObjectSpawn getSpawn() {
        return new ObjectSpawn(currentX, currentY, 0x20, spawn.subtype(), 0, false, 0);
    }

    @Override
    public int getX() {
        return currentX;
    }

    @Override
    public int getY() {
        return currentY;
    }
}
