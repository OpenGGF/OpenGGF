package com.openggf.game.sonic3k.objects.badniks;

import com.openggf.game.sonic3k.Sonic3kObjectArtKeys;
import com.openggf.game.PlayableEntity;
import com.openggf.graphics.GLCommand;
import com.openggf.graphics.RenderPriority;
import com.openggf.level.objects.AbstractObjectInstance;
import com.openggf.level.objects.ObjectLifetimeOps;
import com.openggf.level.objects.ObjectRenderManager;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.RewindRecreateContext;
import com.openggf.level.objects.RewindRecreatable;
import com.openggf.level.objects.TouchResponseProfile;
import com.openggf.level.objects.TouchResponseProvider;
import com.openggf.level.render.PatternSpriteRenderer;
import com.openggf.physics.SwingMotion;

import java.util.List;

/**
 * CaterKiller Jr body segment (child of {@link CaterkillerJrHeadInstance}).
 * Body segments always hurt the player (collision type 0x97/0x98) and cannot
 * be destroyed by player attacks.
 * <p>
 * Based on loc_8778C (sonic3k.asm lines 183482-183608).
 *
 * <h3>Segment types by index:</h3>
 * <ul>
 *   <li>0-2: CaterKillerJr art, frame 1 (tall body), collision 0x97, can fire projectiles</li>
 *   <li>3: CaterKillerJr art, frame 2 (thin body), collision 0x97, no projectiles</li>
 *   <li>4-5: MonkeyDude art, frame 3 (coconut), collision 0x98, no projectiles</li>
 * </ul>
 */
public final class CaterkillerJrBodyInstance extends AbstractObjectInstance
        implements TouchResponseProvider, RewindRecreatable {

    private static final int COLLISION_BODY = 0x97;
    private static final int COLLISION_TAIL = 0x98;
    private static final int PRIORITY_BUCKET = 5;
    private static final int INITIAL_X_VEL = -0x100;
    private static final int SLOW_MAX_VEL = 0x80;
    private static final int FAST_MAX_VEL = 0x100;
    private static final int SWING_ACCEL = 8;
    private static final int SLOW_PEAK_COUNT = 3;
    private static final TouchResponseProfile TOUCH_RESPONSE_PROFILE = TouchResponseProfile.fromCanonical(
            new com.openggf.game.profiles.touchresponse.TouchResponseProfile(
                    com.openggf.game.profiles.touchresponse.TouchCategoryDecodeMode.NORMAL,
                    false,
                    false,
                    false,
                    com.openggf.game.profiles.touchresponse.TouchShieldDeflectCapability.NONE,
                    0,
                    com.openggf.game.profiles.touchresponse.TouchAttackBouncePolicy.STANDARD_ENEMY_KILL,
                    com.openggf.game.profiles.touchresponse.TouchActorContextPolicy.MAIN_FULL_SIDEKICK_HURT_ONLY,
                    com.openggf.game.profiles.touchresponse.TouchOverlapStopPolicy
                            .STOP_AFTER_FIRST_OVERLAP_FOR_ALL_ACTORS));

    // CaterKillerJrBody_SpawnProjectile (sonic3k.asm:183571-183574).
    private static final int PROJ_FIRE_COOLDOWN = 0x1A;

    enum SegmentRole { TALL, MIDDLE, THIN, TAIL }

    // Exact captured identity, not a structural nearest-parent reconstruction.
    // Movement remains independent as in loc_8778C; this reference owns teardown.
    private CaterkillerJrHeadInstance ownerRef;

    // Non-final so the generic field capturer reapplies them after a rewind
    // recreate. segmentIndex (and the art/collision/fire flags it derives) is not
    // recoverable from the body's own spawn, which carries only position.
    private int segmentIndex;
    private String rendererKey;
    private int mappingFrame;
    private int collisionFlags;
    private boolean canFire;

    private int currentX;
    private int currentY;
    private int xVelocity;
    private int yVelocity;
    private int xSubpixel;
    private int ySubpixel;
    private boolean facingLeft;
    private boolean destroyed;

    private enum State { WAITING, ACTIVE }
    private State state = State.WAITING;
    private int waitTimer;

    private enum Phase { SWING_COUNTED, SWING_FAST, SWING_FINISH }
    private Phase phase;
    private int peakCounter;
    private int swingMaxVel;
    private boolean swingDown;

    private int fireTimer;
    private Pulse pulse;

    CaterkillerJrBodyInstance(ObjectSpawn headSpawn,
                              int segmentIndex, int waitDelay) {
        this(headSpawn, segmentIndex, waitDelay, stockRole(segmentIndex), null);
    }

    static SegmentRole stockRole(int index) {
        return index <= 2 ? SegmentRole.TALL : index == 3 ? SegmentRole.THIN : SegmentRole.TAIL;
    }

    CaterkillerJrBodyInstance(ObjectSpawn headSpawn, int segmentIndex, int waitDelay,
                              SegmentRole role, CaterkillerJrHeadInstance ownerRef) {
        super(headSpawn, "CaterKillerJrBody");
        this.ownerRef = ownerRef;
        this.segmentIndex = segmentIndex;
        this.currentX = headSpawn.x();
        this.currentY = headSpawn.y();
        this.facingLeft = (headSpawn.renderFlags() & 0x01) == 0;

        // Stock roles follow off_877C6. The explicit creator MIDDLE role uses
        // tall art/contact without extending the native three firing segments.
        if (role == SegmentRole.TALL || role == SegmentRole.MIDDLE) {
            this.rendererKey = Sonic3kObjectArtKeys.CATERKILLER_JR;
            this.mappingFrame = 1;
            this.collisionFlags = COLLISION_BODY;
            this.canFire = role == SegmentRole.TALL;
        } else if (role == SegmentRole.THIN) {
            this.rendererKey = Sonic3kObjectArtKeys.CATERKILLER_JR;
            this.mappingFrame = 2;
            this.collisionFlags = COLLISION_BODY;
            this.canFire = false;
        } else {
            this.rendererKey = Sonic3kObjectArtKeys.MONKEY_DUDE;
            this.mappingFrame = 3;
            this.collisionFlags = COLLISION_TAIL;
            this.canFire = false;
        }

        // The constructor folds loc_877AC (routine 0) into object creation. A
        // child allocated after the head executes that setup later in the same
        // object pass, but does not enter loc_877D8's routine-2 decrement until
        // the next pass. Preserve that init-only dispatch with one extra tick.
        this.waitTimer = waitDelay + 1;
    }

    public CaterkillerJrBodyInstance(ObjectSpawn spawn) {
        this(spawn, 0, 0);
    }

    /** Detached placeholder; the compact capture restores role-derived scalars and owner identity. */
    public static CaterkillerJrBodyInstance forRewindRecreate(ObjectSpawn spawn) {
        return new CaterkillerJrBodyInstance(spawn, 0, 0);
    }

    @Override
    public AbstractObjectInstance recreateForRewind(RewindRecreateContext ctx) {
        ObjectSpawn capturedSpawn = ctx.spawn();
        if (capturedSpawn == null) {
            capturedSpawn = new ObjectSpawn(0, 0, 0, 0, 0, false, 0);
        }
        return forRewindRecreate(capturedSpawn);
    }

    @Override
    public void update(int vIntRunCount, PlayableEntity playerEntity) {
        if (destroyed) return;

        switch (state) {
            case WAITING -> updateWaiting();
            case ACTIVE -> updateActive();
        }
    }

    private void updateWaiting() {
        waitTimer--;
        if (waitTimer >= 0) return;

        state = State.ACTIVE;
        xVelocity = INITIAL_X_VEL;

        // Fire timer: $2E = $40 - (subtype+2)*4, where subtype = segmentIndex * 2
        if (canFire) {
            fireTimer = 0x40 - (segmentIndex + 1) * 8;
        }

        initSwingPhase1();
    }

    private void updateActive() {
        boolean shouldMove = switch (phase) {
            case SWING_COUNTED -> {
                if (applySwing()) {
                    peakCounter--;
                    if (peakCounter < 0) {
                        initSwingPhase2();
                        yield false;
                    }
                }
                yield true;
            }
            case SWING_FAST -> {
                if (applySwing()) {
                    phase = Phase.SWING_FINISH;
                    xVelocity = -xVelocity;
                    facingLeft = !facingLeft;
                }
                yield true;
            }
            case SWING_FINISH -> {
                if (applySwing()) {
                    initSwingPhase1();
                    yield false;
                }
                yield true;
            }
        };

        if (shouldMove) {
            moveWithVelocity();
            // CaterKillerJr_RunBodyWait (sonic3k.asm:183560-183568) is
            // reached only from movement. A swing setup returns directly.
            checkFireProjectile();
        }
    }

    private boolean applySwing() {
        SwingMotion.Result r = SwingMotion.update(SWING_ACCEL, yVelocity, swingMaxVel, swingDown);
        yVelocity = r.velocity();
        swingDown = r.directionDown();
        return r.directionChanged();
    }

    private void initSwingPhase1() {
        phase = Phase.SWING_COUNTED;
        peakCounter = SLOW_PEAK_COUNT;
        swingMaxVel = SLOW_MAX_VEL;
        yVelocity = SLOW_MAX_VEL;
        swingDown = false;
    }

    private void initSwingPhase2() {
        phase = Phase.SWING_FAST;
        swingMaxVel = FAST_MAX_VEL;
        yVelocity = FAST_MAX_VEL;
        swingDown = false;
    }

    private void moveWithVelocity() {
        int xPos24 = (currentX << 8) | (xSubpixel & 0xFF);
        int yPos24 = (currentY << 8) | (ySubpixel & 0xFF);
        xPos24 += xVelocity;
        yPos24 += yVelocity;
        currentX = xPos24 >> 8;
        currentY = yPos24 >> 8;
        xSubpixel = xPos24 & 0xFF;
        ySubpixel = yPos24 & 0xFF;
    }

    private void checkFireProjectile() {
        if (!canFire || state != State.ACTIVE) return;

        fireTimer--;
        if (fireTimer < 0) {
            fireTimer = PROJ_FIRE_COOLDOWN;
            // CreateChild1_Normal (sonic3k.asm:177015-177040) searches
            // after this segment. Exhaustion still consumes the cooldown.
            var child = spawnChild(() -> new Pulse(getSpawn(), this));
            if (!child.isDestroyed()) pulse = child;
        }
    }

    boolean belongsTo(CaterkillerJrHeadInstance owner) { return ownerRef == owner; }

    int segmentIndex() { return segmentIndex; }

    void onHeadDestroyed() {
        destroyed = true;
        setDestroyed(true);
        // Removed heads have already lost their manager identity. Destroyed
        // bodies can still be captured before the next manager cleanup pass.
        ownerRef = null;
    }

    @Override
    protected void onRemovedFromObjectManager() {
        if (pulse != null) pulse.detach();
        if (ownerRef != null) {
            ownerRef.detachBodySegment(this);
            ownerRef = null;
        }
    }

    @Override
    public int getCollisionFlags() {
        if (destroyed) return 0;
        return collisionFlags;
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
    public ObjectSpawn getSpawn() {
        return buildSpawnAt(currentX, currentY);
    }

    @Override
    public int getX() { return currentX; }

    @Override
    public int getY() { return currentY; }

    @Override
    public int getPriorityBucket() { return PRIORITY_BUCKET; }

    @Override
    public void appendRenderCommands(List<GLCommand> commands) {
        if (destroyed) return;

        ObjectRenderManager renderManager = services().renderManager();
        if (renderManager == null) return;

        PatternSpriteRenderer renderer = renderManager.getRenderer(rendererKey);
        if (renderer != null && renderer.isReady()) {
            renderer.drawFrameIndex(mappingFrame, currentX, currentY, !facingLeft, false);
        }
    }

    /**
     * CaterKillerJrProjectile_Init and CaterKillerJrProjectile_Main
     * (sonic3k.asm:183544-183557). The pulse draws over one body without a
     * collision box. It occupies a later slot until Delete_Current_Sprite.
     */
    static final class Pulse extends AbstractObjectInstance implements RewindRecreatable {
        // ObjDat3_CaterKillerJrProjectile, AniRaw_CaterKillerJrProjectile
        // (sonic3k.asm:183596-183612). Entries are (frame, delay). The first
        // frame is installed by SetUp_ObjAttributes3, without a timer write.
        private static final int[] FRAMES = {3, 3, 4, 5};
        private static final int[] DELAYS = {2, 2, 3, 4};

        private CaterkillerJrBodyInstance source;
        private int x;
        private int y;
        private int cursor;
        private int timer;
        private boolean initialized;
        private boolean flipX;
        private boolean deleteNext;

        private Pulse(ObjectSpawn spawn, CaterkillerJrBodyInstance source) {
            this(spawn);
            this.source = source;
        }

        // Rewind can recreate the pending delete after the parent left the table.
        private Pulse(ObjectSpawn spawn) {
            super(spawn, "CaterKillerJrProjectile");
            x = spawn.x();
            y = spawn.y();
        }

        @Override
        public Pulse recreateForRewind(RewindRecreateContext ctx) {
            // Both exact references are rebound after all the actors exist.
            return new Pulse(ctx.spawn());
        }

        @Override
        public void update(int vIntRunCount, PlayableEntity player) {
            if (deleteNext) {
                ObjectLifetimeOps.deleteNoRespawn(this);
                return;
            }
            if (source == null || source.isDestroyed()) {
                // Child_Draw_Sprite (sonic3k.asm:178137-178141) branches to
                // Go_Delete_Sprite (sonic3k.asm:179227-179231) with no draw.
                detach();
                deleteNext = true;
                return;
            }
            if (!initialized) {
                initialized = true;
                return;
            }
            // Refresh_ChildPositionAdjusted (sonic3k.asm:177391-177415) with
            // zero offsets. Only the main routine copies the parent flip.
            x = source.currentX;
            y = source.currentY;
            flipX = !source.facingLeft;
            // Animate_RawNoSSTMultiDelay advances before reading the pair
            // (sonic3k.asm:177657-177681). $F4 calls the saved delete routine
            // through loc_84600 (sonic3k.asm:177706-177711), then still draws.
            if (--timer < 0) {
                if (cursor + 1 == FRAMES.length) {
                    deleteNext = true;
                } else {
                    timer = DELAYS[++cursor];
                }
            }
        }

        private void detach() {
            if (source != null && source.pulse == this) source.pulse = null;
            source = null;
        }

        @Override protected void onRemovedFromObjectManager() { detach(); }
        @Override public int getX() { return x; }
        @Override public int getY() { return y; }
        @Override public int getPriorityBucket() { return RenderPriority.fromS3kWord(0x200); }

        @Override
        public void appendRenderCommands(List<GLCommand> commands) {
            if (!initialized || source == null || isDestroyed()) return;
            var renderManager = services().renderManager();
            var renderer = renderManager == null ? null
                    : renderManager.getRenderer(Sonic3kObjectArtKeys.CATERKILLER_JR);
            if (renderer != null && renderer.isReady()) {
                renderer.drawFrameIndex(FRAMES[cursor], x, y, flipX, false);
            }
        }
    }
}
