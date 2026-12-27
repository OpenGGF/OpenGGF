package com.openggf.game.sonic3k.objects.badniks;

import com.openggf.level.objects.ObjectVisualFacing;
import com.openggf.game.PlayableEntity;
import com.openggf.game.sonic3k.Sonic3kObjectArtKeys;
import com.openggf.graphics.GLCommand;
import com.openggf.level.objects.AbstractObjectInstance;
import com.openggf.level.objects.ObjectInstance;
import com.openggf.level.objects.ObjectManager;
import com.openggf.level.objects.ObjectRenderManager;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.RewindRecreateContext;
import com.openggf.level.objects.RewindRecreatable;
import com.openggf.level.objects.SpawnRewindRecreatable;
import com.openggf.level.objects.TouchActorContextPolicy;
import com.openggf.level.objects.TouchAttackBouncePolicy;
import com.openggf.level.objects.TouchCategoryDecodeMode;
import com.openggf.level.objects.TouchOverlapStopPolicy;
import com.openggf.level.objects.TouchResponseProfile;
import com.openggf.level.objects.TouchResponseProvider;
import com.openggf.level.objects.TouchShieldDeflectCapability;
import com.openggf.level.render.PatternSpriteRenderer;
import com.openggf.physics.TrigLookupTable;
import com.openggf.sprites.playable.AbstractPlayableSprite;

import java.util.List;

/**
 * S3K Obj $C0 - Orbinaut (LBZ).
 *
 * <p>ROM reference: {@code Obj_Orbinaut} (sonic3k.asm:191719-191818). The
 * parent badnik tracks P1's side, but only advances when the shared ROM helper
 * returns a nonzero branch result. Four child orbs orbit as hurt-category
 * hazards.
 */
public final class OrbinautBadnikInstance extends AbstractS3kBadnikInstance implements SpawnRewindRecreatable, ObjectVisualFacing.Source {
    @Override public ObjectVisualFacing.Basis nativeFacing() {
        return facingLeft ? ObjectVisualFacing.Basis.LEFT : ObjectVisualFacing.Basis.RIGHT;
    }

    private static final int COLLISION_SIZE_INDEX = 0x0B; // ObjDat_Orbinaut collision_flags.
    private static final int PRIORITY_BUCKET = 5;         // ObjDat_Orbinaut priority $280.
    private static final int X_SPEED = 0x80;              // loc_8C662: move.w #-$80,d1.
    private static final int CHILD_COUNT = 4;
    private static final int WAIT_OFFSCREEN_HALF_SIZE = 0x20;

    /** loc_85B02 has restored the saved Obj_Orbinaut operation. */
    private boolean initialized;
    private boolean movementEnabled;
    private int movementEnableDelay = -1;
    /** The placeholder reached Draw_Sprite on the previous pass (Render_Sprites will rewrite bit 7). */
    private boolean waitDisplayedLastPass;

    public OrbinautBadnikInstance(ObjectSpawn spawn) {
        super(spawn, "Orbinaut",
                Sonic3kObjectArtKeys.ORBINAUT, COLLISION_SIZE_INDEX, PRIORITY_BUCKET);
        this.mappingFrame = 0;
    }

    @Override
    public boolean publishesTouchResponseListEntryThisFrame() {
        // loc_85B02 (sonic3k.asm:180391-180393) only restores the continuation.
        return movementEnableDelay == 0;
    }

    @Override
    public int getCollisionFlags() {
        return publishesTouchResponseListEntryThisFrame() ? super.getCollisionFlags() : 0;
    }

    @Override
    public void appendRenderCommands(List<GLCommand> commands) {
        if (publishesTouchResponseListEntryThisFrame()) {
            super.appendRenderCommands(commands);
        }
    }

    @Override
    protected void updateMovement(int vIntRunCount, PlayableEntity playerEntity) {
        if (isDestroyed()) {
            return;
        }

        if (!initialized) {
            updateWaitOffscreen();
            return;
        }

        AbstractPlayableSprite player = playerEntity instanceof AbstractPlayableSprite sprite
                ? sprite : null;
        updateFacingAndVelocity(player);
        if (!movementEnabled) {
            if (movementEnableDelay > 0) {
                if (--movementEnableDelay == 0) {
                    // The first restored dispatch is routine 0, loc_8C64E
                    // (sonic3k.asm:191737-191741): SetUp_ObjAttributes and
                    // CreateChild1_Normal, with no movement on this pass.
                    spawnOrbitingOrbs();
                }
                return;
            }
            movementEnabled = true;
        }
        if (canMoveThisFrame(player)) {
            moveWithVelocity();
        }
    }

    /**
     * Obj_Orbinaut opens with {@code jsr Obj_WaitOffscreen}, which saves the
     * rest of the routine and parks the SST at loc_85AD2
     * (sonic3k.asm:180362-180393, 191724-191730). Each pass tests render_flags
     * bit 7. Render_Sprites rewrites that bit only for sprites queued by
     * Draw_Sprite, from the camera after DeformBgLayer, which is the camera
     * this object pass reads (LevelLoop, sonic3k.asm:7916-7943). With bit 7
     * set, loc_85B02 restores the saved operation and returns at once.
     * Otherwise a coarse-X window miss deletes the placeholder
     * (loc_85AF0/loc_85AFC), and anything else draws the empty
     * Map_Offscreen frame with the $20/$20 extent.
     */
    private void updateWaitOffscreen() {
        boolean renderFlagOnScreen = waitDisplayedLastPass
                && isWithinRenderSpriteBounds(WAIT_OFFSCREEN_HALF_SIZE, WAIT_OFFSCREEN_HALF_SIZE);
        waitDisplayedLastPass = false;
        if (renderFlagOnScreen) {
            initialized = true;
            movementEnableDelay = 1;
            return;
        }
        if (!isInRange()) {
            setDestroyedByOffscreen();
            return;
        }
        waitDisplayedLastPass = true;
    }

    private void spawnOrbitingOrbs() {
        for (int i = 0; i < CHILD_COUNT; i++) {
            final int index = i;
            spawnChild(() -> new OrbinautOrbInstance(spawn, this, index));
        }
    }

    private void updateFacingAndVelocity(AbstractPlayableSprite player) {
        boolean playerOnRight = player != null && !player.getDead() && player.getCentreX() > currentX;
        facingLeft = !playerOnRight;
        xVelocity = playerOnRight ? X_SPEED : -X_SPEED;
    }

    /**
     * ROM sub_8C6D4 returns with the zero flag set for airborne or stationary
     * P1. A nonzero player x/y velocity leaves the zero flag clear, so the
     * caller advances in whichever direction loc_8C662 already selected.
     */
    private boolean canMoveThisFrame(AbstractPlayableSprite player) {
        if (player == null || player.getDead()) {
            return false;
        }
        return !player.getAir() && (player.getXSpeed() != 0 || player.getYSpeed() != 0);
    }

    boolean shouldRotateOrbs(AbstractPlayableSprite player) {
        return movementEnabled && canMoveThisFrame(player);
    }

    boolean isFacingRight() {
        return !facingLeft;
    }

    @Override
    public String traceDebugDetails() {
        return String.format("init=%s move=%s delay=%d render=%s sub=%02X",
                initialized, movementEnabled, movementEnableDelay,
                isWithinRenderSpriteBounds(WAIT_OFFSCREEN_HALF_SIZE, WAIT_OFFSCREEN_HALF_SIZE),
                xSubpixel & 0xFF);
    }

    static final class OrbinautOrbInstance extends AbstractObjectInstance
            implements TouchResponseProvider, RewindRecreatable {
        private static final int COLLISION_FLAGS = 0x8B; // word_8C6FE collision_flags.
        private static final int PRIORITY_BUCKET = 5;
        private static final int ORBIT_RADIUS = 16;      // MoveSprite_CircularSimple with d2 = 4.
        private static final int ANGLE_STEP = 8;         // loc_8C6B0 adds +/-8.
        private static final int MAPPING_FRAME = 1;
        private static final TouchResponseProfile TOUCH_RESPONSE_PROFILE = new TouchResponseProfile(
                TouchCategoryDecodeMode.NORMAL,
                false,
                true,
                false,
                TouchShieldDeflectCapability.NONE,
                0,
                TouchAttackBouncePolicy.STANDARD_ENEMY_KILL,
                TouchActorContextPolicy.MAIN_FULL_SIDEKICK_HURT_ONLY,
                TouchOverlapStopPolicy.STOP_AFTER_FIRST_OVERLAP_FOR_ALL_ACTORS);

        private final transient OrbinautBadnikInstance parent;
        private boolean initialized;
        private int currentX;
        private int currentY;
        private int angle;

        OrbinautOrbInstance(ObjectSpawn ownerSpawn, OrbinautBadnikInstance parent, int index) {
            super(ownerSpawn, "OrbinautOrb");
            this.parent = parent;
            this.angle = (index * 0x40) & 0xFF;
            placeAtChildOffset();
        }

        @Override
        public AbstractObjectInstance recreateForRewind(RewindRecreateContext ctx) {
            if (ctx == null || ctx.spawn() == null || ctx.objectServices() == null) {
                return null;
            }
            OrbinautBadnikInstance liveParent =
                    findNearestLiveParentForRewind(ctx.objectServices().objectManager(), ctx.spawn());
            if (liveParent == null) {
                return null;
            }
            return new OrbinautOrbInstance(ctx.spawn(), liveParent, 0);
        }

        private static OrbinautBadnikInstance findNearestLiveParentForRewind(
                ObjectManager objectManager,
                ObjectSpawn spawn) {
            if (objectManager == null || spawn == null) {
                return null;
            }
            OrbinautBadnikInstance best = null;
            long bestDistance = Long.MAX_VALUE;
            for (ObjectInstance instance : objectManager.getActiveObjects()) {
                if (!(instance instanceof OrbinautBadnikInstance parent) || parent.isDestroyed()) {
                    continue;
                }
                long dx = parent.getX() - spawn.x();
                long dy = parent.getY() - spawn.y();
                long distance = dx * dx + dy * dy;
                if (distance < bestDistance) {
                    bestDistance = distance;
                    best = parent;
                }
            }
            return best;
        }

        @Override
        public void update(int vIntRunCount, PlayableEntity playerEntity) {
            if (isDestroyed() || parent.isDestroyed()) {
                setDestroyed(true);
                return;
            }

            if (!initialized) {
                initialized = true;
                placeAtChildOffset();
                return;
            }

            AbstractPlayableSprite player = playerEntity instanceof AbstractPlayableSprite sprite
                    ? sprite : null;
            if (parent.shouldRotateOrbs(player)) {
                angle = (angle + (parent.isFacingRight() ? -ANGLE_STEP : ANGLE_STEP)) & 0xFF;
            }
            updateOrbitPosition();
        }

        @Override
        public int getCollisionFlags() {
            return COLLISION_FLAGS;
        }

        @Override
        public int getCollisionProperty() {
            return 0;
        }

        @Override
        public TouchResponseProfile getTouchResponseProfile() {
            return TOUCH_RESPONSE_PROFILE;
        }

        @Override
        public TouchResponseProfile getTouchResponseProfile(boolean multiRegionSource) {
            return TOUCH_RESPONSE_PROFILE;
        }

        @Override
        public boolean usesCurrentTouchResponseState() {
            // Obj_Orbinaut's child routine updates its circular position, then
            // calls Child_DrawTouch_Sprite, which adds the current SST pointer
            // to Collision_response_list before drawing (sonic3k.asm:
            // 191685-191688, 178048-178053, 21200-21207).
            return true;
        }

        @Override
        public ObjectSpawn getSpawn() {
            return buildSpawnAt(currentX, currentY);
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
            return PRIORITY_BUCKET;
        }

        @Override
        public void appendRenderCommands(List<GLCommand> commands) {
            if (isDestroyed()) {
                return;
            }
            ObjectRenderManager renderManager = services().renderManager();
            if (renderManager == null) {
                return;
            }
            PatternSpriteRenderer renderer = renderManager.getRenderer(Sonic3kObjectArtKeys.ORBINAUT);
            if (renderer == null || !renderer.isReady()) {
                return;
            }
            renderer.drawFrameIndex(MAPPING_FRAME, currentX, currentY, false, false);
        }

        /**
         * CreateChild1_Normal (sonic3k.asm:177015-177044) writes word positions:
         * the parent's pixel plus the ChildObjDat_8C704 offset, which is the
         * subtype angle's radius-$10 point. loc_8C692 does not move the orb.
         */
        private void placeAtChildOffset() {
            currentX = parent.getX() + ((TrigLookupTable.sinHex(angle) * ORBIT_RADIUS) >> 8);
            currentY = parent.getY() + ((TrigLookupTable.cosHex(angle) * ORBIT_RADIUS) >> 8);
        }

        /**
         * loc_8C6B0 calls MoveSprite_CircularSimple with d2 = 4
         * (sonic3k.asm:191771-191786, 178515-178532): the sine/cosine words
         * become 16.16 longs shifted right by four and are added to the
         * parent's whole x_pos/y_pos longs, so the parent's MoveSprite2
         * subpixel carries into the orb's pixel.
         */
        private void updateOrbitPosition() {
            int xFixed = ((parent.getX() << 8) | (parent.xSubpixel & 0xFF))
                    + TrigLookupTable.sinHex(angle) * ORBIT_RADIUS;
            int yFixed = ((parent.getY() << 8) | (parent.ySubpixel & 0xFF))
                    + TrigLookupTable.cosHex(angle) * ORBIT_RADIUS;
            currentX = xFixed >> 8;
            currentY = yFixed >> 8;
        }
    }
}
