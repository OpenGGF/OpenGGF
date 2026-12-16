package com.openggf.game.sonic1.objects.badniks;

import com.openggf.debug.DebugRenderContext;
import com.openggf.graphics.GLCommand;
import com.openggf.graphics.RenderPriority;
import com.openggf.level.objects.AbstractObjectInstance;
import com.openggf.level.objects.ObjectArtKeys;
import com.openggf.level.objects.ObjectDrawInternalAccess;
import com.openggf.level.objects.NativeSpriteSubmissionAccess;
import com.openggf.level.objects.NativeSpriteSubmissionSource;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.SpawnCoordinateZeroPairRewindRecreatable;
import com.openggf.level.objects.SpritePassSubmission;
import com.openggf.level.objects.TouchResponseProvider;
import com.openggf.level.render.PatternSpriteRenderer;
import com.openggf.level.objects.SubpixelMotion;
import com.openggf.game.PlayableEntity;

import com.openggf.debug.DebugColor;
import java.util.List;

/**
 * Bomb Shrapnel child object (subtype 6) - Flying debris pieces after the bomb fuse expires.
 * <p>
 * Based on Bom_Shrapnel (_incObj/5F Badnik - Walking Bomb.asm:211-220).
 * <p>
 * Each shrapnel piece flies with predefined X/Y velocity from Bom_ShrSpeed, with
 * gravity applied each frame (addi.w #$18,obVelY). The shrapnel hurts Sonic on
 * contact (obColType = $98: HURT category $80, size index $18 = 4x4 pixels).
 * <p>
 * Shrapnel is deleted when it goes off-screen (tst.b obRender(a0) / bpl.w DeleteObject).
 * <p>
 * Animations: Uses shrapnel animation (Ani_Bomb index 4): frames $A, $B at speed 3.
 */
public class Sonic1BombShrapnelInstance extends AbstractObjectInstance
        implements TouchResponseProvider, SpawnCoordinateZeroPairRewindRecreatable,
        NativeSpriteSubmissionSource, SpritePassSubmission {

    // From disassembly: move.b #$98,obColType(a1)
    // $80 = HURT category, $18 = size index (width 4, height 4)
    private static final int COLLISION_SIZE_INDEX = 0x18;

    // From disassembly: addi.w #$18,obVelY(a0) (gravity per frame)
    private static final int GRAVITY = 0x18;

    // Animation speed 3 + 1 = 4 ticks per frame
    private static final int ANIM_SPEED = 3 + 1;

    // Shrapnel mapping frames (from Ani_Bomb .shrapnel: $A, $B)
    private static final int[] SHRAPNEL_FRAMES = {10, 11};

    // From disassembly: move.b #3,obPriority (inherited from parent init)
    // Bom_End does not change priority; shrapnel inherits from the fuse which
    // inherited from the bomb body's priority of 3.
    private static final int RENDER_PRIORITY = 3;

    private int currentX;
    private int currentY;
    private int xVelocity;
    private int yVelocity;
    private final SubpixelMotion.State motionState;
    private int animTickCounter;
    private boolean renderXFlip;
    private boolean renderYFlip;
    // Non-final so the generic rewind field capturer records it like the other
    // scalar state; it is only read by skipsSameFrameUpdateAfterSpawn() at spawn
    // scheduling and is inert afterwards.
    private boolean deferFirstMove;

    /**
     * Creates a shrapnel piece at the given position with the given velocity.
     * Used by the rewind recreate path (no spawn-frame move deferral needed
     * because the object is reconstructed mid-flight, not freshly spawned).
     *
     * @param x          Spawn X position (from fuse/bomb position)
     * @param y          Spawn Y position (from original bomb Y)
     * @param xVel       Initial X velocity (from Bom_ShrSpeed)
     * @param yVel       Initial Y velocity (from Bom_ShrSpeed)
     */
    public Sonic1BombShrapnelInstance(int x, int y, int xVel, int yVel) {
        this(x, y, xVel, yVel, false);
    }

    /**
     * Creates a shrapnel piece, optionally deferring its first {@code SpeedToPos}
     * move by one frame.
     * <p>
     * ROM parity (docs/s1disasm/_incObj/5F Badnik - Walking Bomb.asm:181-220):
     * {@code Bom_BurnFuseAndExplode} makes the FIRST shrapnel reuse the fuse's slot
     * (movea.l a0,a1) and falls straight through to {@code Bom_Shrapnel} —
     * {@code SpeedToPos} runs on the expiry frame, so piece 0 moves immediately. The
     * other three are created via {@code FindNextFreeObj} with a cleared
     * {@code obRoutine}, so on their creation frame they execute {@code Bom_Main}
     * (routine 0), which only sets {@code obRoutine = obSubtype} (= 6) and returns
     * WITHOUT calling SpeedToPos (Walking Bomb.asm:30-33). They first move on the
     * following frame. The engine spawns all four as ready-to-move shrapnel, so
     * pieces 1-3 moved one frame too early — putting the hitting piece one step
     * ahead (1px low) and missing the standing player's ReactToItem box at
     * SLZ3 trace f3249. Deferring pieces 1-3's first update reproduces the
     * Bom_Main creation-frame hold.
     *
     * @param deferFirstMove true for FindNextFreeObj-created pieces (index 1-3)
     */
    public Sonic1BombShrapnelInstance(int x, int y, int xVel, int yVel, boolean deferFirstMove) {
        super(new ObjectSpawn(x, y, 0x5F, 6, 0, false, 0), "BombShrapnel");

        this.currentX = x;
        this.currentY = y;
        this.xVelocity = xVel;
        this.yVelocity = yVel;
        this.motionState = new SubpixelMotion.State(x, y, 0, 0, xVel, yVel);
        // Bom_Main returns without AnimateSprite for fresh higher-slot children.
        // Keep their cleared obFrame until the first Bom_Shrapnel pass; the
        // in-place fuse instead enters its animation immediately below.
        this.animTickCounter = deferFirstMove ? -1 : 0;
        // .firstShrapnel (_incObj/5F Badnik - Walking Bomb.asm:191-203)
        // seeds bit 7 on every piece, including later slots outside the view.
        ObjectDrawInternalAccess.seedObjectRenderVisibility(this);
        this.deferFirstMove = deferFirstMove;
    }

    @Override
    protected boolean skipsSameFrameUpdateAfterSpawn() {
        // Pieces 1-3 run Bom_Main (no move) on their creation frame; only the
        // fuse-slot-reuse first piece moves the same frame. See the deferring
        // constructor's Javadoc for the ROM citation.
        return deferFirstMove;
    }

    @Override
    public boolean submitsToSpritePass() {
        // Bom_Main (_incObj/5F Badnik - Walking Bomb.asm:30-33) returns without
        // DisplaySprite for a new higher slot. BuildSprites (_inc/BuildSprites.asm:27-38)
        // can clear the seeded bit only once Bom_Shrapnel has queued the piece.
        return animTickCounter >= 0 && !isDestroyed();
    }

    /** Complete the native in-place fuse-to-shrapnel fallthrough in the current SST. */
    void continueFromFuse(int xFraction, int yFraction, boolean xFlip, boolean yFlip) {
        motionState.xSub = xFraction;
        motionState.ySub = yFraction;
        renderXFlip = xFlip;
        renderYFlip = yFlip;
        advanceMotion();
        animTickCounter++;
        clearAwaitingFirstTouchExecution();

        // FixBugs=0: .firstShrapnel forces obRender bit 7 before Bom_Shrapnel,
        // so its initial render-bit deletion test passes even outside the viewport.
        // It then returns through Bom_Fuse's AnimateSprite/RememberState tail.
        // FixBugs=1 skips that return to avoid display/delete and double-delete bugs.
        // Bom_BurnFuseAndExplode (_incObj/5F Badnik - Walking Bomb.asm:171-220).
        // Bom_Shrapnel always reaches its first DisplaySprite here because
        // .firstShrapnel set obRender bit 7. Submit before RememberState can
        // delete this SST: FixBugs=0 retains that queued slot pointer.
        NativeSpriteSubmissionAccess.submit(services().objectManager(), this, getPriorityBucket());
        if (!isInRange()) {
            setDestroyedByOffscreen();
        } else {
            // The native RTS returns to Bom_Fuse's second AnimateSprite and
            // RememberState, which queues the same slot again when in range.
            NativeSpriteSubmissionAccess.submit(services().objectManager(), this, getPriorityBucket());
        }
    }

    private void advanceMotion() {
        motionState.x = currentX;
        motionState.y = currentY;
        motionState.xVel = xVelocity;
        motionState.yVel = yVelocity;
        SubpixelMotion.speedToPos(motionState);
        currentX = motionState.x;
        currentY = motionState.y;
        yVelocity = (short) (yVelocity + GRAVITY);
    }

    @Override
    public void update(int vIntRunCount, PlayableEntity playerEntity) {
        if (isDestroyed()) {
            return;
        }

        // Bom_End:
        // bsr.w SpeedToPos
        // addi.w #$18,obVelY(a0) - gravity
        // AnimateSprite
        // tst.b obRender(a0) / bpl.w DeleteObject - delete if off-screen
        // bra.w DisplaySprite

        // SpeedToPos + gravity: apply velocity then add gravity
        advanceMotion();

        // Bom_Shrapnel (_incObj/5F Badnik - Walking Bomb.asm:211-220)
        // reads the last completed BuildSprites result after moving and
        // animating. Crossing the edge can clear that bit only on the next build.
        animTickCounter++;
        if (!isWithinSolidContactBounds()) {
            setDestroyed(true);
            return;
        }
        NativeSpriteSubmissionAccess.submit(services().objectManager(), this, getPriorityBucket());
    }

    /**
     * Returns the mapping frame index for shrapnel animation.
     * From Ani_Bomb .shrapnel: dc.b 3, $A, $B, afEnd
     */
    private int getMappingFrame() {
        if (animTickCounter < 0) {
            return 0;
        }
        int step = (animTickCounter / ANIM_SPEED) % SHRAPNEL_FRAMES.length;
        return SHRAPNEL_FRAMES[step];
    }

    // --- TouchResponseProvider ---

    @Override
    public int getCollisionFlags() {
        if (isDestroyed()) {
            return 0;
        }
        // obColType = $98: HURT category ($80) + size index $18
        return 0x80 | (COLLISION_SIZE_INDEX & 0x3F);
    }

    @Override
    public int getCollisionProperty() {
        return 0;
    }

    // --- Rendering ---

    @Override
    public boolean isPersistent() {
        // Let Bom_Shrapnel consume the retained bit after its final move.
        return !isDestroyed();
    }

    /**
     * ROM shrapnel display width: {@code obActWid = 24/2 = 12} (inherited from
     * Bom_Main, docs/s1disasm/_incObj/5F Badnik - Walking Bomb.asm:28). Drives
     * the BuildSprites obRender on-screen X bound used for the delete/keep-alive.
     */
    @Override
    public int getOnScreenHalfWidth() {
        return 12;
    }

    @Override
    public int getPriorityBucket() {
        return RenderPriority.clamp(RENDER_PRIORITY);
    }

    @Override
    public void appendRenderCommands(List<GLCommand> commands) {
        if (isDestroyed()) {
            return;
        }

        PatternSpriteRenderer renderer = getRenderer(ObjectArtKeys.BOMB);
        if (renderer == null) return;

        int frame = getMappingFrame();
        // Fresh child SSTs have clear status; the in-place fuse retains its flags.
        renderer.drawFrameIndex(frame, currentX, currentY, renderXFlip, renderYFlip);
    }

    @Override
    public void appendDebugRenderCommands(DebugRenderContext ctx) {
        // Red hitbox (shrapnel hurts Sonic)
        ctx.drawRect(currentX, currentY, 4, 4, 1f, 0f, 0f);

        // Velocity arrow
        if (xVelocity != 0 || yVelocity != 0) {
            int endX = currentX + (xVelocity >> 5);
            int endY = currentY + (yVelocity >> 5);
            ctx.drawArrow(currentX, currentY, endX, endY, 1f, 0.5f, 0f);
        }

        ctx.drawWorldLabel(currentX, currentY, -2, "Shrapnel", DebugColor.RED);
    }

    // --- Position accessors ---

    @Override
    public ObjectSpawn getSpawn() {
        return new ObjectSpawn(currentX, currentY, 0x5F, 6, 0, false, 0);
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
