package com.openggf.game.sonic3k.objects.badniks;

import com.openggf.level.objects.ObjectVisualFacing;
import com.openggf.game.PlayableEntity;
import com.openggf.game.sonic3k.Sonic3kObjectArtKeys;
import com.openggf.graphics.GLCommand;
import com.openggf.level.objects.AbstractObjectInstance;
import com.openggf.level.objects.ObjectLifetimeOps;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.RewindRecreateContext;
import com.openggf.level.objects.RewindRecreatable;
import com.openggf.level.objects.SpawnRewindRecreatable;
import com.openggf.level.objects.TouchResponseProvider;
import com.openggf.level.render.PatternSpriteRenderer;
import com.openggf.physics.SwingMotion;

import java.util.List;

/**
 * S3K SKL Obj $8E - Dragonfly.
 *
 * <p>ROM reference: {@code Obj_Dragonfly} at {@code sonic3k.asm:193841}.
 * This parent owns the collidable body and executes the shared
 * {@code Swing_LeftAndRight}, {@code Swing_UpAndDown}, and {@code MoveSprite2}
 * path before pausing at the vertical midpoint.
 */
public final class DragonflyBadnikInstance extends AbstractS3kBadnikInstance
        implements SpawnRewindRecreatable, DragonflyHoverReturnGate, ObjectVisualFacing.Source {
    @Override public ObjectVisualFacing.Basis nativeFacing() {
        return facingLeft ? ObjectVisualFacing.Basis.LEFT : ObjectVisualFacing.Basis.RIGHT;
    }

    private static final int COLLISION_SIZE_INDEX = 0x17;
    private static final int PRIORITY_BUCKET = 5;
    private static final int RENDER_HALF_WIDTH = 0x08;
    private static final int RENDER_HALF_HEIGHT = 0x08;
    private static final int WAIT_OFFSCREEN_MARGIN = 0x20;
    private static final int INITIAL_SPEED = 0x200;
    private static final int X_SWING_ACCELERATION = 0x20;
    private static final int Y_SWING_ACCELERATION = 0x08;
    private static final int HOVER_WAIT_FRAMES = 0x0F;
    private static final int LINKED_CHILD_COUNT = 7;
    private static final int[] LINKED_CHILD_Y_OFFSETS = {-0x0C, -5, -5, -5, -5, -5, -5};
    private static final int[] WING_ANIMATION_FRAMES = {7, 9, 8, 9};
    private static final int[] BODY_ANIM_UP_SCRIPT = {
            3, 4, 3, 2, 1, 0, 0xF8, 8, 0x7F, 0, 0, 0xFC
    };
    private static final int[] BODY_ANIM_DOWN_SCRIPT = {
            3, 0, 1, 2, 3, 4, 0xF8, 8, 0x7F, 4, 4, 0xFC
    };

    private enum State {
        PATROLLING,
        WAITING
    }

    private State state = State.PATROLLING;
    private boolean horizontalDirectionPositive;
    private boolean verticalDirectionPositive;
    private boolean useDownAnimation;
    private int[] bodyAnimationScript = BODY_ANIM_UP_SCRIPT;
    private int bodyAnimationScriptOffset;
    private int bodyAnimationFrame;
    private int bodyAnimationTimer;
    private int waitTimer;
    private boolean waitingForOnscreen = true;
    private boolean placeholderRenderedOnscreen;
    private boolean initialized;
    private boolean deletionScheduled;

    public DragonflyBadnikInstance(ObjectSpawn spawn) {
        super(spawn, "Dragonfly", Sonic3kObjectArtKeys.DRAGONFLY,
                COLLISION_SIZE_INDEX, PRIORITY_BUCKET, true);
    }

    @Override
    protected void updateMovement(int vIntRunCount, PlayableEntity playerEntity) {
        if (deletionScheduled) {
            ObjectLifetimeOps.destroyRespawnableOffscreen(this);
            return;
        }
        if (waitingForOnscreen) {
            if (placeholderRenderedOnscreen) {
                waitingForOnscreen = false;
                placeholderRenderedOnscreen = false;
            } else if (releaseIfOutOfRange()) {
                // Obj_WaitOffscreen goes straight to Delete_Current_Sprite
                // on a miss (sonic3k.asm:180362-180388).
                ObjectLifetimeOps.destroyRespawnableOffscreen(this);
            }
            return;
        }
        if (!initialized) {
            initialized = true;
            initializeRomSetupState();
            spawnInitialChildren();
        } else {
            switch (state) {
                case PATROLLING -> updatePatrol();
                case WAITING -> updateWait();
            }
        }
        // Obj_Dragonfly ends in Sprite_CheckDeleteTouch after movement.
        // loc_85088 releases the placement and sets status bit 7 now, but
        // the slot executes Delete_Current_Sprite on its next dispatch
        // (sonic3k.asm:193839-193845,179103-179110,179039-179048).
        deletionScheduled = releaseIfOutOfRange();
    }

    private boolean releaseIfOutOfRange() {
        if (tryServices() == null || services().camera() == null || isInRangeAt(currentX)) {
            return false;
        }
        ObjectLifetimeOps.releaseSpawnForRespawn(services().objectManager(), this, spawn);
        return true;
    }

    @Override public boolean usesCustomOutOfRangeCheck() { return true; }
    @Override public boolean isCustomOutOfRange(int cameraX) { return false; }

    @Override protected void onRemovedFromObjectManager() {
        // Explicit unload also retires the chain, in each child's own turn.
        deletionScheduled = true;
    }

    @Override
    public void appendRenderCommands(List<GLCommand> commands) {
        if (!deletionScheduled) super.appendRenderCommands(commands);
    }

    @Override
    public boolean publishesTouchResponseListEntryThisFrame() {
        return initialized && !deletionScheduled && !isDestroyed();
    }

    @Override
    public void refreshPostCameraRenderState() {
        if (waitingForOnscreen) {
            // Obj_WaitOffscreen restores Obj_Dragonfly only after Draw_Sprite
            // has retained render_flags bit 7 for the next object dispatch
            // (sonic3k.asm:180357-180389, 193841-193911).
            placeholderRenderedOnscreen = isWithinRenderSpriteBounds(
                    WAIT_OFFSCREEN_MARGIN, WAIT_OFFSCREEN_MARGIN);
        }
    }

    private void initializeRomSetupState() {
        xVelocity = INITIAL_SPEED;
        yVelocity = INITIAL_SPEED;
        mappingFrame = 4;
    }

    @Override
    public int getCollisionFlags() {
        return publishesTouchResponseListEntryThisFrame() ? super.getCollisionFlags() : 0;
    }

    private void updatePatrol() {
        animateBodyRaw();
        updateHorizontalSwing();
        updateVerticalSwing();
        moveWithVelocity();
        if (yVelocity == 0) {
            state = State.WAITING;
            waitTimer = HOVER_WAIT_FRAMES;
        }
    }

    private void updateWait() {
        updateHorizontalSwing();
        moveWithVelocity();
        waitTimer--;
        if (waitTimer >= 0) {
            return;
        }

        state = State.PATROLLING;
        switchBodyAnimationAfterHover();
    }

    private void updateHorizontalSwing() {
        SwingMotion.Result result = SwingMotion.update(
                X_SWING_ACCELERATION, xVelocity, INITIAL_SPEED, horizontalDirectionPositive);
        xVelocity = result.velocity();
        horizontalDirectionPositive = result.directionDown();
    }

    private void updateVerticalSwing() {
        SwingMotion.Result result = SwingMotion.update(
                Y_SWING_ACCELERATION, yVelocity, INITIAL_SPEED, verticalDirectionPositive);
        yVelocity = result.velocity();
        verticalDirectionPositive = result.directionDown();
    }

    private void animateBodyRaw() {
        bodyAnimationTimer--;
        if (bodyAnimationTimer >= 0) {
            return;
        }

        bodyAnimationFrame++;
        int frameOffset = bodyAnimationScriptOffset + 1 + bodyAnimationFrame;
        int value = bodyAnimationScript[frameOffset];
        if (value < 0x80) {
            bodyAnimationTimer = bodyAnimationScript[bodyAnimationScriptOffset];
            mappingFrame = value;
            return;
        }

        switch (value) {
            case 0xF8 -> {
                int jumpOffset = signedByte(bodyAnimationScript[frameOffset + 1]);
                bodyAnimationScriptOffset += jumpOffset;
                restartBodyAnimationAtCurrentPointer();
            }
            case 0xFC -> restartBodyAnimationAtCurrentPointer();
            default -> throw new IllegalStateException("Unsupported Dragonfly Animate_Raw command: " + value);
        }
    }

    private void switchBodyAnimationAfterHover() {
        boolean previousUseDownAnimation = useDownAnimation;
        useDownAnimation = !useDownAnimation;
        bodyAnimationScript = previousUseDownAnimation ? BODY_ANIM_DOWN_SCRIPT : BODY_ANIM_UP_SCRIPT;
        bodyAnimationScriptOffset = 0;
        bodyAnimationFrame = 0;
        bodyAnimationTimer = 0;
    }

    private void restartBodyAnimationAtCurrentPointer() {
        bodyAnimationFrame = 0;
        mappingFrame = bodyAnimationScript[bodyAnimationScriptOffset + 1];
        bodyAnimationTimer = bodyAnimationScript[bodyAnimationScriptOffset];
    }

    private static int signedByte(int value) {
        return value >= 0x80 ? value - 0x100 : value;
    }

    private void spawnInitialChildren() {
        spawnChild(() -> new WingChild(this));
        AbstractObjectInstance followAnchor = this;
        for (int i = 0; i < LINKED_CHILD_COUNT; i++) {
            int subtype = i << 1;
            int segmentIndex = i;
            AbstractObjectInstance currentAnchor = followAnchor;
            followAnchor = spawnChild(() -> new LinkedBodyChild(this, currentAnchor, subtype, segmentIndex));
        }
    }

    public String getStateName() {
        return state.name();
    }

    public int getWaitTimer() {
        return waitTimer;
    }

    public int getXVelocity() {
        return xVelocity;
    }

    public int getYVelocity() {
        return yVelocity;
    }

    public int getMappingFrame() {
        return mappingFrame;
    }

    boolean isUsingDownBodyAnimation() {
        return bodyAnimationScript == BODY_ANIM_DOWN_SCRIPT;
    }

    @Override
    public int getOnScreenHalfWidth() {
        return RENDER_HALF_WIDTH;
    }

    @Override
    public int getOnScreenHalfHeight() {
        return RENDER_HALF_HEIGHT;
    }

    /**
     * Mirrors ROM {@code $38} bit 2 on the main Dragonfly (set in {@code loc_8DDCA}
     * on entering hover-wait, cleared in {@code loc_8DDF8} on exit). The first
     * linked-body segment (whose {@code parent3} anchor is the Dragonfly itself)
     * reads this directly. The Dragonfly and every segment occupy ascending SST
     * slots (see {@link LinkedBodyChild#returnGateBit}), so each link observes
     * its anchor's bit in the same frame it changes.
     */
    @Override
    public boolean isHoverReturnGateOpen() {
        return state == State.WAITING;
    }

    // Child_Draw_Sprite and Child_DrawTouch_Sprite check parent3 status bit 7
    // after dispatch. Go_Delete_Sprite sets the same bit on this child before
    // the next link runs (sonic3k.asm:178137-178149,179227-179230).
    private static boolean anchorRetired(AbstractObjectInstance anchor) {
        return anchor == null || anchor.isDestroyed()
                || anchor instanceof DragonflyBadnikInstance body && body.deletionScheduled
                || anchor instanceof LinkedBodyChild link && link.deletionScheduled;
    }

    public static final class WingChild extends AbstractObjectInstance implements RewindRecreatable {
        private static final int RENDER_HALF_WIDTH = 0x20;
        private static final int RENDER_HALF_HEIGHT = 0x08;

        private DragonflyBadnikInstance parent;
        private int animationIndex;
        private boolean setupFrame = true;
        private boolean deletionScheduled;

        WingChild(DragonflyBadnikInstance parent) {
            this(new ObjectSpawn(parent.getX(), parent.getY(), 0, 0, 0, false, 0));
            this.parent = parent;
        }

        private WingChild(ObjectSpawn spawn) {
            super(spawn, "DragonflyWingChild");
        }

        @Override
        public AbstractObjectInstance recreateForRewind(RewindRecreateContext ctx) {
            // Restore resolves the captured reference. A retiring wing has no parent.
            return new WingChild(ctx.spawn());
        }

        @Override
        public void update(int vIntRunCount, PlayableEntity playerEntity) {
            if (deletionScheduled) {
                ObjectLifetimeOps.expireDynamic(this);
                return;
            }
            // loc_8DF52 refreshes position before Child_Draw_Sprite
            // (sonic3k.asm:194024-194035).
            if (setupFrame) {
                setupFrame = false;
            } else if (parent != null) {
                updateDynamicSpawn(parent.getX(), parent.getY());
                animationIndex = (animationIndex + 1) & 0x03;
            }
            if (anchorRetired(parent)) {
                deletionScheduled = true;
                parent = null;
            }
        }

        @Override public boolean usesCustomOutOfRangeCheck() { return true; }
        @Override public boolean isCustomOutOfRange(int cameraX) { return false; }

        @Override
        public int getPriorityBucket() {
            return 5;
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
        public void appendRenderCommands(List<GLCommand> commands) {
            if (deletionScheduled || isDestroyed()) {
                return;
            }
            PatternSpriteRenderer renderer = getRenderer(Sonic3kObjectArtKeys.DRAGONFLY);
            if (renderer != null) {
                renderer.drawFrameIndexForcedPriority(
                        WING_ANIMATION_FRAMES[animationIndex], getX(), getY(), false, false, -1, true);
            }
        }
    }

    public static final class LinkedBodyChild extends AbstractObjectInstance
            implements TouchResponseProvider, RewindRecreatable, DragonflyHoverReturnGate {
        private static final int PHASE_FOLLOW_PARENT_OFFSET = 0;
        private static final int PHASE_RETURN_TO_PARENT_Y = 1;
        private static final int PHASE_WAIT_FOR_PARENT_TO_REACH_OPPOSITE_OFFSET = 2;
        private static final int COLLISION_FLAGS = 0x98;
        private static final int RENDER_HALF_WIDTH = 0x04;
        private static final int RENDER_HALF_HEIGHT = 0x04;

        private DragonflyBadnikInstance parent;
        private AbstractObjectInstance followAnchor;
        // Un-final so the generic field capturer reapplies the captured values
        // after a rewind recreate with spawn-derived placeholders.
        private int subtype;
        private int segmentIndex;
        private int childX;
        private int childY;
        private int childXSubpixel;
        private int childXVelocity = INITIAL_SPEED;
        private int childDx = 1;
        private int childDy;
        private int countdown;
        private int verticalPhase;
        private boolean horizontalDirectionPositive;
        private boolean verticalRenderFlip = true;
        private boolean setupFrame = true;
        // Mirrors this segment's own ROM $38 bit 2 (set entering the return
        // phase in loc_8DEA8, cleared completing the wait phase in loc_8DF24).
        // The next segment reads it live through its parent3 anchor: every
        // segment is allocated by CreateChild4_LinkListRepeated through
        // AllocateObjectAfterCurrent with a0 still the Dragonfly, and that
        // routine scans FORWARD from a0 for the first free SST
        // (sonic3k.asm:37957-37970), so segment n always lands in a higher
        // slot than segment n-1 and the ascending object-execution walk runs
        // it later in the same frame. ObjectManager reproduces that order
        // (SlotAllocator.allocateAfter), so no explicit visibility delay is
        // modelled here.
        private boolean returnGateBit;
        private boolean deletionScheduled;

        private LinkedBodyChild() {
            this(new DragonflyBadnikInstance(new ObjectSpawn(0, 0, 0, 0, 0, false, 0)), 0, 0);
        }

        LinkedBodyChild(DragonflyBadnikInstance parent, int subtype, int segmentIndex) {
            this(parent, parent, subtype, segmentIndex);
        }

        LinkedBodyChild(DragonflyBadnikInstance parent, AbstractObjectInstance followAnchor,
                        int subtype, int segmentIndex) {
            this(new ObjectSpawn(parent.getX(), parent.getY(), 0, subtype, 0, false, 0));
            this.parent = parent;
            this.followAnchor = followAnchor;
            this.subtype = subtype;
            this.segmentIndex = segmentIndex;
            this.childX = parent.getX();
            this.childDy = LINKED_CHILD_Y_OFFSETS[segmentIndex];
            this.childY = parent.getY();
            this.countdown = subtype;
        }

        private LinkedBodyChild(ObjectSpawn spawn) {
            super(spawn, "DragonflyLinkedBodyChild");
        }

        @Override
        public AbstractObjectInstance recreateForRewind(RewindRecreateContext ctx) {
            return new LinkedBodyChild(ctx.spawn());
        }

        @Override
        public void update(int vIntRunCount, PlayableEntity playerEntity) {
            if (deletionScheduled) {
                ObjectLifetimeOps.expireDynamic(this);
                return;
            }
            // loc_8DE26 runs the segment routine even on the final turn
            // (sonic3k.asm:193914-193919).
            if (followAnchor != null) {
                advanceSegment();
                updateDynamicSpawn(childX, childY);
            }
            if (anchorRetired(followAnchor)) {
                deletionScheduled = true;
                parent = null;
                followAnchor = null;
            }
        }

        private void advanceSegment() {
            if (setupFrame) {
                setupFrame = false;
                return;
            }
            if (countdown >= 0) {
                updateParentRelativeY();
                countdown--;
                return;
            }
            if (verticalPhase == PHASE_FOLLOW_PARENT_OFFSET) {
                updateParentRelativeY();
            }
            updateHorizontalSwing();
            moveHorizontally();
            updateVerticalPhase();
        }

        @Override protected void onRemovedFromObjectManager() {
            deletionScheduled = true;
        }

        @Override public boolean usesCustomOutOfRangeCheck() { return true; }
        @Override public boolean isCustomOutOfRange(int cameraX) { return false; }

        @Override
        public int getX() {
            return childX;
        }

        @Override
        public int getY() {
            return childY;
        }

        @Override
        public int getOutOfRangeReferenceX() {
            return parent == null ? childX : parent.getX();
        }

        boolean isReturningToParentY() {
            return verticalPhase != PHASE_FOLLOW_PARENT_OFFSET;
        }

        @Override
        public boolean isHoverReturnGateOpen() {
            return returnGateBit;
        }

        private void updateParentRelativeY() {
            childY = (followAnchor.getY() + childDy) & 0xFFFF;
        }

        private void updateHorizontalSwing() {
            SwingMotion.Result result = SwingMotion.update(
                    X_SWING_ACCELERATION, childXVelocity, INITIAL_SPEED, horizontalDirectionPositive);
            childXVelocity = result.velocity();
            horizontalDirectionPositive = result.directionDown();
        }

        private void moveHorizontally() {
            int nextSubpixel = childXSubpixel + childXVelocity;
            childX += nextSubpixel >> 8;
            childXSubpixel = nextSubpixel & 0xFF;
        }

        private void updateVerticalPhase() {
            switch (verticalPhase) {
                case PHASE_FOLLOW_PARENT_OFFSET -> {
                    if (followAnchor instanceof DragonflyHoverReturnGate gate && gate.isHoverReturnGateOpen()) {
                        verticalPhase = PHASE_RETURN_TO_PARENT_Y;
                        returnGateBit = true;
                    }
                }
                case PHASE_RETURN_TO_PARENT_Y -> moveTowardParentY();
                case PHASE_WAIT_FOR_PARENT_TO_REACH_OPPOSITE_OFFSET -> waitForParentOppositeOffset();
                default -> verticalPhase = PHASE_FOLLOW_PARENT_OFFSET;
            }
        }

        private void moveTowardParentY() {
            // loc_8DEB6 waits for word equality, even if the anchor crosses
            // this link. loc_8DEF4 instead compares unsigned offset words
            // (sonic3k.asm:193973-194020,194052-194059).
            childY = (childY + childDx) & 0xFFFF;
            if (childY == (followAnchor.getY() & 0xFFFF)) {
                verticalPhase = PHASE_WAIT_FOR_PARENT_TO_REACH_OPPOSITE_OFFSET;
                childDx = -childDx;
                childDy = -childDy;
            }
        }

        private void waitForParentOppositeOffset() {
            int targetY = (followAnchor.getY() + childDy) & 0xFFFF;
            if ((childDy >= 0 && targetY > childY) || (childDy < 0 && targetY < childY)) {
                return;
            }
            childY = targetY;
            verticalPhase = PHASE_FOLLOW_PARENT_OFFSET;
            verticalRenderFlip = !verticalRenderFlip;
            returnGateBit = false;
        }

        @Override
        public int getPriorityBucket() {
            return 5;
        }

        @Override
        public int getCollisionFlags() {
            return publishesTouchResponseListEntryThisFrame() ? COLLISION_FLAGS : 0;
        }

        @Override
        public boolean publishesTouchResponseListEntryThisFrame() {
            return !deletionScheduled && !isDestroyed();
        }

        @Override
        public int getCollisionProperty() {
            return 0;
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
        public void appendRenderCommands(List<GLCommand> commands) {
            if (deletionScheduled || isDestroyed()) {
                return;
            }
            PatternSpriteRenderer renderer = getRenderer(Sonic3kObjectArtKeys.DRAGONFLY);
            if (renderer != null) {
                int frame = subtype == 0x0C ? 6 : 5;
                renderer.drawFrameIndexForcedPriority(frame, getX(), getY(), false, verticalRenderFlip, -1, true);
            }
        }
    }
}
