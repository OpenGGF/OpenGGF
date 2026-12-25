package com.openggf.game.sonic3k.objects.badniks;

import com.openggf.level.objects.ObjectVisualFacing;
import com.openggf.game.PlayableEntity;
import com.openggf.game.sonic3k.difficulty.DeathEggGuardRecipe;
import com.openggf.game.sonic3k.Sonic3kObjectArtKeys;
import com.openggf.game.sonic3k.audio.Sonic3kSfx;
import com.openggf.graphics.GLCommand;
import com.openggf.level.objects.AbstractObjectInstance;
import com.openggf.level.objects.ObjectConstructionContext;
import com.openggf.level.objects.ObjectLifetimeOps;
import com.openggf.level.objects.ObjectRenderManager;
import com.openggf.game.rewind.RewindTransient;
import com.openggf.level.objects.ObjectInstance;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.RewindRecreateContext;
import com.openggf.level.objects.RewindRecreatable;
import com.openggf.level.objects.SpawnRewindRecreatable;
import com.openggf.level.objects.TouchResponseProvider;
import com.openggf.level.render.PatternSpriteRenderer;
import com.openggf.physics.SwingMotion;

import java.util.List;

/**
 * S3K SKL Obj {@code $A4} — Spikebonker ({@code Obj_Spikebonker}, sonic3k.asm:199000-199231).
 *
 * <p>Death Egg's mace robot: 7 act 1 and 11 act 2 placements. It hovers on a vertical swing,
 * patrols back and forth, and when a player comes within {@code $60} px <em>on the side it is
 * walking toward</em> it stops and slams its mace.
 *
 * <p><b>It is three objects.</b> The body carries the destructible enemy hitbox
 * ({@code ObjDat_Spikebonker}, :199224-199227: priority {@code $280}, {@code $10} x {@code $14},
 * frame 0, collision flags {@code $1A}). A pivot child hangs {@code $14} px below it, and the
 * mace head hangs off that with its own attributes ({@code word_91C26}, :199228-199230: priority
 * {@code $200}, {@code $10} x {@code $10}, frame 1, collision flags {@code $9A} — bit 7 set, so
 * the mace hurts and cannot be broken). Destroying the badnik means hitting the body.
 *
 * <p><b>The patrol is an {@code Obj_Wait} countdown, and its two phases differ.</b> Init stores
 * {@code subtype - 1} in {@code $2E(a0)} and {@code subtype * 2 - 1} in {@code $3A(a0)}
 * (:199019-199025); {@code Obj_Wait} decrements {@code $2E} and calls {@code loc_91AB0} when it
 * goes negative, which negates {@code x_vel}, flips {@code render_flags} bit 0 and reloads
 * {@code $2E} from {@code $3A}. So the first leg is {@code subtype} frames from the placement and
 * every leg after it is {@code subtype * 2} — the badnik starts at one end of its beat, not in
 * the middle of it.
 *
 * <p><b>The mace's swing is horizontal, not circular.</b> {@code MoveSprite_AngleXLookupOffset}
 * (:178761-178804) reads {@code AngleLookup_1}, whose 64 entries run 0 to {@code $C}, mirrors it
 * through the angle's top two bits, and writes the result into the mace's <em>X</em> only; its Y
 * is the pivot's. The whole assembly's vertical motion is the body's own
 * {@code Swing_UpAndDown}.
 */
public final class SpikebonkerBadnikInstance extends AbstractS3kBadnikInstance
        implements SpawnRewindRecreatable, ObjectVisualFacing.Source {
    @Override public ObjectVisualFacing.Basis nativeFacing() {
        return facingLeft ? ObjectVisualFacing.Basis.LEFT : ObjectVisualFacing.Basis.RIGHT;
    }

    /** {@code ObjDat_Spikebonker} collision flags (:199227). */
    private static final int COLLISION_SIZE_INDEX = 0x1A;
    /** {@code dc.w $280} (:199226): bucket 5. */
    private static final int PRIORITY_BUCKET = 5;
    /** {@code dc.b $10,$14} (:199227): width_pixels and height_pixels. */
    private static final int RENDER_HALF_WIDTH = 0x10;
    private static final int RENDER_HALF_HEIGHT = 0x14;
    private static final int WAIT_OFFSCREEN_MARGIN = 0x20;

    /** {@code move.w #-$80,d0} (:199015), negated for a {@code render_flags} bit 0 placement. */
    private static final int WALK_SPEED = 0x80;
    /** {@code move.w #$40,d0 / move.w d0,$3E(a0) / move.w d0,y_vel(a0)} (:199033-199035). */
    private static final int SWING_PEAK = 0x40;
    /** {@code move.w #4,$40(a0)} (:199036). */
    private static final int SWING_ACCELERATION = 4;
    /** {@code cmpi.w #$60,d2 / bhs.s loc_91A88} (:199058-199059). */
    private static final int DETECT_RANGE = 0x60;

    /** Body routine index {@code Spikebonker_Index} (:199008-199010). */
    private enum Routine { INIT, PATROL, BONKING }

    // Nonfinal native enum is restored by the existing scalar capture/recreate contract.
    private DeathEggGuardRecipe guardRecipe;
    private Routine routine = Routine.INIT;
    /** {@code $2E(a0)}: the {@code Obj_Wait} countdown to the next turn. */
    private int walkTimer;
    /** {@code $3A(a0)}: the countdown every leg after the first. */
    private int walkTimerReload;
    /** Bit 0 of {@code $38(a0)}: {@code Swing_UpAndDown}'s direction. */
    private boolean swingDirectionDown;
    /** Bit 3 of {@code $38(a0)}: the mace is mid-slam. */
    private boolean bonkInProgress;

    private boolean waitingForOnscreen = true;
    private boolean placeholderRenderedOnscreen;
    private boolean deleteOnNextDispatch;
    @RewindTransient(reason = "Structural child link; the mace is recreated independently and "
            + "relinks itself to the nearest live body in recreateForRewind.")
    private SpikebonkerMace mace;

    public SpikebonkerBadnikInstance(ObjectSpawn spawn) {
        this(spawn, DeathEggGuardRecipe.STOCK);
    }

    public SpikebonkerBadnikInstance(ObjectSpawn spawn, DeathEggGuardRecipe recipe) {
        super(spawn, "Spikebonker", Sonic3kObjectArtKeys.SPIKEBONKER,
                COLLISION_SIZE_INDEX, PRIORITY_BUCKET);
        guardRecipe = java.util.Objects.requireNonNull(recipe, "recipe");
        mappingFrame = 0;
    }

    @Override
    protected boolean renderFlippedY() {
        return (getSpawn().renderFlags() & 2) != 0;
    }

    @Override
    protected void destroyBadnik(PlayableEntity player) {
        retireMaceOnDefeat();
        super.destroyBadnik(player);
    }

    @Override
    public void onPoweredScreenAttack(PlayableEntity player) {
        retireMaceOnDefeat();
        super.onPoweredScreenAttack(player);
    }

    private void retireMaceOnDefeat() {
        if (mace == null || isDestroyed()) return;
        // Touch_EnemyNormal overwrites the body in place. Its explosion
        // allocates the animal and points while both children still occupy
        // their own slots. They no longer need the defeated body for rewind.
        retireAfterParentCheck(mace);
        retireAfterParentCheck(mace.head);
        mace = null;
    }

    private void retireAfterParentCheck(AbstractObjectInstance child) {
        if (child == null || child.isDestroyed()) return;
        int slot = ObjectLifetimeOps.detachSlotForTransfer(child);
        ObjectLifetimeOps.deleteNoRespawn(child);
        if (slot >= 0) {
            var tail = ObjectConstructionContext.construct(services(),
                    () -> new MaceRetirement(child.getSpawn()));
            ObjectLifetimeOps.addReplacementAtTransferredSlot(services().objectManager(), tail, slot);
        }
    }

    /**
     * loc_91AEC and loc_91BA8 end in Child_CheckParent and Child_DrawTouch_Sprite.
     * Each first installs Go_Delete_Sprite's deletion callback, then frees
     * its own slot on the following dispatch (sonic3k.asm:199094-199106,
     * 199161-199166,178144-178156,179227-179230).
     */
    static final class MaceRetirement extends AbstractObjectInstance
            implements SpawnRewindRecreatable, ObjectVisualFacing.NonDirectional {
        private boolean deletePending;

        private MaceRetirement(ObjectSpawn spawn) {
            super(spawn, "SpikebonkerMaceRetirement");
        }

        @Override public boolean isPersistent() { return true; }
        @Override public void appendRenderCommands(List<GLCommand> commands) { }
        @Override public void update(int vIntRunCount, PlayableEntity player) {
            if (deletePending) ObjectLifetimeOps.deleteNoRespawn(this);
            deletePending = true;
        }
    }

    @Override
    public void onUnload() {
        if (mace != null && !deleteOnNextDispatch) {
            // An external unload invalidates the graph immediately.
            // The range exit below lets the native child routines retire it.
            mace.retireGraph();
        }
    }

    @Override
    protected void updateMovement(int vIntRunCount, PlayableEntity playerEntity) {
        if (isDestroyed()) {
            return;
        }
        if (deleteOnNextDispatch) {
            setDestroyedByOffscreen();
            return;
        }
        // Obj_WaitOffscreen (sonic3k.asm:180362-180394) waits for the placeholder's draw.
        if (waitingForOnscreen) {
            if (placeholderRenderedOnscreen) {
                waitingForOnscreen = false;
                placeholderRenderedOnscreen = false;
            }
            updateDynamicSpawn(currentX, currentY);
            if (isOutsideBodyRange()) {
                setDestroyedByOffscreen();
            }
            return;
        }
        switch (routine) {
            case INIT -> init();
            case PATROL -> patrol(playerEntity);
            case BONKING -> {
                // loc_91AC2 (:199076-199080): nothing happens until the mace clears bit 3.
                if (!bonkInProgress) {
                    routine = Routine.PATROL;
                }
            }
            default -> { }
        }
        updateDynamicSpawn(currentX, currentY);
        // Sprite_CheckDeleteTouch -> loc_85094 (sonic3k.asm:179045-179048,
        // 179103-179111) retains the slot until Delete_Current_Sprite runs.
        deleteOnNextDispatch = isOutsideBodyRange();
    }

    @Override
    public boolean isPersistent() {
        return true;
    }

    @Override
    public void appendRenderCommands(List<GLCommand> commands) {
        if (!deleteOnNextDispatch) {
            super.appendRenderCommands(commands);
        }
    }

    private boolean isOutsideBodyRange() {
        var services = tryServices();
        return services != null && services.camera() != null
                && isCoarseXOutOfRange(currentX, services.camera().getX(), coarseXCullRange());
    }

    /** {@code loc_91A0C} :199013-199039. */
    private void init() {
        xVelocity = facingLeft ? -WALK_SPEED : WALK_SPEED;
        int subtype = spawn.subtype() & 0xFF;
        walkTimer = subtype - 1;
        walkTimerReload = subtype * 2 - 1;
        yVelocity = SWING_PEAK;
        swingDirectionDown = false;
        bonkInProgress = false;
        mace = spawnChild(() -> new SpikebonkerMace(spawn, this));
        routine = Routine.PATROL;
    }

    /** {@code loc_91A6A} :199041-199065. */
    private void patrol(PlayableEntity playerEntity) {
        PlayableEntity target = mainPlayerForDetection(playerEntity);
        if (target != null && shouldBonk(target)) {
            // loc_91A9A (:199059-199063).
            routine = Routine.BONKING;
            bonkInProgress = true;
            if (tryServices() != null) {
                services().playSfx(Sonic3kSfx.BOUNCY.id);
            }
            return;
        }
        // loc_91A88 (:199053-199056).
        SwingMotion.Result swing = SwingMotion.update(
                SWING_ACCELERATION, yVelocity, SWING_PEAK, swingDirectionDown);
        yVelocity = swing.velocity();
        swingDirectionDown = swing.directionDown();
        moveWithVelocity();
        // Obj_Wait (sonic3k.asm:178040-178049) calls the handler on underflow.
        if (--walkTimer < 0) {
            turnAround();
        }
    }

    /**
     * {@code sub.w x_pos(a1),d2 / cmpi.w #$60,d2 / bhs} then
     * {@code btst #0,render_flags(a0) / subq.w #2,d0 / tst.w d0 / beq} (:199041-199051).
     *
     * <p>{@code Find_OtherObject} leaves {@code d0} at 0 when the object's X is at or above the
     * player's — that is, the player is to its left — and 2 otherwise. The
     * {@code render_flags} test then subtracts 2, so the zero test passes exactly when the
     * player is on the side the badnik is walking toward. {@code Obj_Spikebonker} only ever
     * reads {@code Player_1}: the sidekick never triggers a slam.
     */
    private boolean shouldBonk(PlayableEntity target) {
        int distance = Math.abs((currentX & 0xFFFF) - (target.getCentreX() & 0xFFFF));
        int range = guardRecipe == DeathEggGuardRecipe.ALERT ? 0x80 : DETECT_RANGE;
        if (distance >= range) {
            return false;
        }
        boolean playerIsLeft = (currentX & 0xFFFF) >= (target.getCentreX() & 0xFFFF);
        return playerIsLeft == facingLeft;
    }

    /** {@code loc_91AB0} :199067-199071. */
    private void turnAround() {
        xVelocity = -xVelocity;
        facingLeft = !facingLeft;
        walkTimer = walkTimerReload;
    }

    /** {@code lea (Player_1).w,a1} (:199042): the slam never answers to the sidekick. */
    private PlayableEntity mainPlayerForDetection(PlayableEntity updatePlayer) {
        if (tryServices() == null || services().playerQuery() == null) {
            return updatePlayer;
        }
        PlayableEntity main = services().playerQuery().mainPlayerOrNull();
        return main == null ? updatePlayer : main;
    }

    /**
     * Legacy pivot snapshots predate captured construction families. Preserve
     * their nearest-body compatibility path.
     */
    private static SpikebonkerBadnikInstance findLiveBodyForRewind(RewindRecreateContext ctx) {
        if (ctx == null || ctx.spawn() == null || ctx.objectManager() == null) {
            return null;
        }
        SpikebonkerBadnikInstance best = null;
        long bestDistance = Long.MAX_VALUE;
        for (ObjectInstance instance : ctx.objectManager().getActiveObjects()) {
            if (!(instance instanceof SpikebonkerBadnikInstance body) || body.isDestroyed()) {
                continue;
            }
            long dx = body.getX() - ctx.spawn().x();
            long dy = body.getY() - ctx.spawn().y();
            long distance = dx * dx + dy * dy;
            if (distance < bestDistance) {
                bestDistance = distance;
                best = body;
            }
        }
        return best;
    }

    void attachMaceForRewind(SpikebonkerMace restored) {
        this.mace = restored;
    }

    /** {@code bclr #3,$38(a1)} in {@code loc_91B56} (:199156-199160). */
    void clearBonkFlag() {
        bonkInProgress = false;
    }

    boolean isBonkInProgress() {
        return bonkInProgress;
    }

    @Override
    public void refreshPostCameraRenderState() {
        if (waitingForOnscreen) {
            placeholderRenderedOnscreen = isWithinRenderSpriteBounds(
                    WAIT_OFFSCREEN_MARGIN, WAIT_OFFSCREEN_MARGIN);
        }
    }

    @Override
    public boolean publishesTouchResponseListEntryThisFrame() {
        // Obj_Spikebonker (sonic3k.asm:199000-199006) reaches the touch
        // list only after the wait and a successful Sprite_CheckDeleteTouch
        // (sonic3k.asm:179103-179110). Even a zero-flag entry affects the birds.
        return !waitingForOnscreen && routine != Routine.INIT && !deleteOnNextDispatch;
    }

    @Override
    public int getCollisionFlags() {
        return publishesTouchResponseListEntryThisFrame() ? super.getCollisionFlags() : 0;
    }

    @Override
    public int getOnScreenHalfWidth() {
        return RENDER_HALF_WIDTH;
    }

    @Override
    public int getOnScreenHalfHeight() {
        return RENDER_HALF_HEIGHT;
    }

    // --- test accessors ---

    public int walkTimerForTest() {
        return walkTimer;
    }

    public int walkTimerReloadForTest() {
        return walkTimerReload;
    }

    public int xVelocityForTest() {
        return xVelocity;
    }

    public int yVelocityForTest() {
        return yVelocity;
    }

    public boolean isFacingLeftForTest() {
        return facingLeft;
    }

    public boolean isBonkingForTest() {
        return routine == Routine.BONKING;
    }

    public SpikebonkerMace maceForTest() {
        return mace;
    }

    /**
     * The independently allocated pivot. loc_91AD2 (sonic3k.asm:199086-199092)
     * initializes its head through CreateChild1_Normal on its own dispatch.
     */
    public static final class SpikebonkerMace extends AbstractObjectInstance
            implements RewindRecreatable {

        /** {@code ChildObjDat_91C2C} (:199231-199233): the pivot hangs {@code $14} px below. */
        private static final int PIVOT_Y_OFFSET = 0x14;
        /** {@code subq.b #8,d0} (:199117, :199149): the angle walks down by eight an update. */
        private static final int ANGLE_STEP = 8;
        /** {@code moveq #-4,d0} (:199128), negated by {@code render_flags} bit 0. */
        private static final int SLAM_SPEED = 4;
        /** {@code move.w #$1F,$2E(a0)} (:199134, :199154). */
        private static final int SLAM_FRAMES = 0x1F;
        /** {@code cmpi.b #$80,d0 / beq} (:199146-199147): the far end of the slam sweep. */
        private static final int SLAM_ANGLE_END = 0x80;

        /** {@code AngleLookup_1} (sonic3k.asm:201961-201964), 64 bytes, 0 to {@code $C}. */
        private static final int[] ANGLE_LOOKUP_1 = {
            0, 0, 1, 1, 1, 1, 2, 2, 2, 3, 3, 3, 3, 4, 4, 4, 5, 5, 5, 5,
            6, 6, 6, 6, 7, 7, 7, 7, 8, 8, 8, 8, 8, 9, 9, 9, 9, 9, 0xA, 0xA,
            0xA, 0xA, 0xA, 0xA, 0xB, 0xB, 0xB, 0xB, 0xB, 0xB, 0xB, 0xB, 0xB,
            0xC, 0xC, 0xC, 0xC, 0xC, 0xC, 0xC, 0xC, 0xC, 0xC, 0xC
        };

        /** {@code byte_91C0E} (:199222-199223): (upper bound, frame) pairs, tested with {@code bls}. */
        private static final int[][] FRAME_TABLE = {
            {0x00, 1}, {0x30, 1}, {0x50, 2}, {0xB0, 3}, {0xD0, 2}, {0xFF, 1}
        };

        private enum Phase { ORBIT, SLAM_OUT, SWEEP, SLAM_BACK, INIT }

        @RewindTransient(reason = "Structural parent link; restored by relinking to the "
                + "nearest live Spikebonker body in recreateForRewind.")
        private final SpikebonkerBadnikInstance body;
        private Phase phase = Phase.INIT;
        /** {@code $3C(a0)} of the drawn head. */
        private int angle;
        private int slamOffset;
        private int slamVelocity;
        private int slamTimer;
        private boolean deleteOnNextDispatch;
        // Central structural name (DefaultObjectRewindPolicies): the head is recreated from its
        // captured construction family and relinks itself here in recreateForRewind.
        private SpikebonkerMaceHead head;

        SpikebonkerMace(ObjectSpawn spawn, SpikebonkerBadnikInstance body) {
            super(spawn, "SpikebonkerMace");
            this.body = body;
        }

        @Override
        public void update(int vIntRunCount, PlayableEntity player) {
            if (deleteOnNextDispatch) {
                ObjectLifetimeOps.deleteNoRespawn(this);
                return;
            }
            if (body.isDestroyed() && !body.deleteOnNextDispatch) {
                retireGraph();
                return;
            }
            if (body.deleteOnNextDispatch) {
                // Child_CheckParent -> Go_Delete_Sprite, retaining this slot
                // until its next callback (sonic3k.asm:178152-178156,179227-179230).
                deleteOnNextDispatch = true;
                return;
            }
            switch (phase) {
                case INIT -> {
                    updateDynamicSpawn(body.getX(), pivotY());
                    head = spawnChild(() -> new SpikebonkerMaceHead(this));
                    phase = Phase.ORBIT;
                }
                case ORBIT -> orbit();
                case SLAM_OUT -> slide(Phase.SWEEP);
                case SWEEP -> sweep();
                case SLAM_BACK -> slide(Phase.ORBIT);
            }
            updateDynamicSpawn(body.getX() + slamOffset, pivotY());
        }

        private int pivotY() {
            // ChildObjDat_91C2C gives dy=$14. Refresh_ChildPositionAdjusted
            // flips that delta on render_flags bit 1 before the head orbits
            // (sonic3k.asm:199092-199096,199226-199232,177404-177415).
            return body.getY() + (body.renderFlippedY() ? -PIVOT_Y_OFFSET : PIVOT_Y_OFFSET);
        }

        @Override
        public boolean isPersistent() {
            return true;
        }

        @Override
        public void appendRenderCommands(List<GLCommand> commands) {
            // loc_91AEC updates the pivot without submitting a sprite.
        }

        private void retireGraph() {
            ObjectLifetimeOps.deleteNoRespawn(this);
            if (head != null) {
                ObjectLifetimeOps.deleteNoRespawn(head);
            }
        }

        /** {@code loc_91AEC} :199108-199121. */
        private void orbit() {
            if (angle == 0 && body.isBonkInProgress()) {
                // loc_91B14 (:199126-199135).
                phase = Phase.SLAM_OUT;
                slamVelocity = body.isFacingLeftForTest() ? -SLAM_SPEED : SLAM_SPEED;
                slamTimer = SLAM_FRAMES;
                return;
            }
            angle = (angle - ANGLE_STEP) & 0xFF;
        }

        /** {@code loc_91B3E} :199140-199144, counted out by {@code Obj_Wait}. */
        private void slide(Phase next) {
            slamOffset += slamVelocity;
            if (--slamTimer < 0) {
                if (next == Phase.SWEEP) {
                    // loc_91B68 (:199164-199166) hands over to the sweep.
                    phase = Phase.SWEEP;
                } else {
                    // loc_91B56 (:199156-199160): the body is released and the orbit resumes.
                    slamOffset = 0;
                    phase = Phase.ORBIT;
                    body.clearBonkFlag();
                }
            }
        }

        /** {@code loc_91B70} :199168-199177. */
        private void sweep() {
            if (angle == SLAM_ANGLE_END) {
                // loc_91B8A (:199179-199184): reverse and slide back.
                phase = Phase.SLAM_BACK;
                slamVelocity = -slamVelocity;
                slamTimer = SLAM_FRAMES;
                return;
            }
            angle = (angle - ANGLE_STEP) & 0xFF;
        }

        /**
         * {@code MoveSprite_AngleXLookupOffset} :178761-178804. The angle's top two bits pick
         * one of four readings of the same 64-entry table, and the result is added to X only.
         */
        static int angleOffset(int angleByte) {
            int a = angleByte & 0xFF;
            return switch ((a >> 6) & 3) {
                case 0 -> ANGLE_LOOKUP_1[a];
                case 1 -> ANGLE_LOOKUP_1[0x7F - a];
                case 2 -> -ANGLE_LOOKUP_1[a & 0x3F];
                default -> -ANGLE_LOOKUP_1[0xFF - a];
            };
        }

        /** {@code sub_91BFA} :199208-199217 over {@code byte_91C0E}. */
        static int frameForAngle(int angleByte) {
            int a = angleByte & 0xFF;
            for (int[] row : FRAME_TABLE) {
                if (a <= row[0]) {
                    return row[1];
                }
            }
            return FRAME_TABLE[FRAME_TABLE.length - 1][1];
        }

        @Override
        public AbstractObjectInstance recreateForRewind(RewindRecreateContext ctx) {
            SpikebonkerBadnikInstance parent = ctx.hasKnownConstructionFamily()
                    ? ctx.capturedParent(SpikebonkerBadnikInstance.class)
                    : findLiveBodyForRewind(ctx);
            if (parent == null) {
                return null;
            }
            ObjectSpawn capturedSpawn = ctx.spawn() != null ? ctx.spawn() : parent.spawn;
            SpikebonkerMace restored = new SpikebonkerMace(capturedSpawn, parent);
            parent.attachMaceForRewind(restored);
            return restored;
        }

        public int angleForTest() {
            return angle;
        }

        public int slamOffsetForTest() {
            return slamOffset;
        }

        SpikebonkerMaceHead headForTest() {
            return head;
        }
    }

    /** loc_91BA8 (sonic3k.asm:199161-199190) draws and publishes touch from its own slot. */
    static final class SpikebonkerMaceHead extends AbstractObjectInstance
            implements TouchResponseProvider, RewindRecreatable, ObjectVisualFacing.Source {
        private static final int COLLISION_FLAGS = 0x9A; // word_91C26
        private static final int HALF_SIZE = 0x10;

        // The pivot. Central structural name (DefaultObjectRewindPolicies): a constructor link
        // resolved from the captured construction family in recreateForRewind.
        private final SpikebonkerMace parent;
        private int mappingFrame = 1;
        private int priorityBucket = 4;
        private boolean initialized;
        private boolean deleteOnNextDispatch;

        SpikebonkerMaceHead(SpikebonkerMace parent) {
            this(parent, parent.getSpawn().withPosition(parent.getX(), parent.getY()));
        }

        private SpikebonkerMaceHead(SpikebonkerMace parent, ObjectSpawn spawn) {
            super(spawn, "SpikebonkerMaceHead");
            this.parent = parent;
        }

        @Override
        public ObjectVisualFacing.Basis nativeFacing() {
            return parent.body.nativeFacing();
        }

        @Override
        public void update(int vIntRunCount, PlayableEntity player) {
            if (deleteOnNextDispatch) {
                ObjectLifetimeOps.deleteNoRespawn(this);
                return;
            }
            if (parent.isDestroyed() || parent.deleteOnNextDispatch) {
                deleteOnNextDispatch = true;
                return;
            }
            if (!initialized) {
                initialized = true;
                return;
            }
            int angle = parent.angle;
            mappingFrame = SpikebonkerMace.frameForAngle(angle);
            priorityBucket = (byte) (angle + 0x40) >= 0 ? 4 : 5;
            int offset = SpikebonkerMace.angleOffset(angle);
            updateDynamicSpawn(parent.getX() + (parent.body.isFacingLeftForTest() ? offset : -offset), parent.getY());
        }

        @Override
        public boolean isPersistent() {
            return true;
        }

        @Override
        public boolean publishesTouchResponseListEntryThisFrame() {
            // loc_91BA8 (sonic3k.asm:199161-199166) ends in
            // Child_DrawTouch_Sprite (sonic3k.asm:178144-178149), which
            // skips the list on the pass that selects deletion.
            return initialized && !deleteOnNextDispatch;
        }

        @Override
        public int getCollisionFlags() {
            return publishesTouchResponseListEntryThisFrame() && !isDestroyed() && !parent.isDestroyed()
                    && !parent.deleteOnNextDispatch && !parent.body.isDestroyed()
                    && !parent.body.deleteOnNextDispatch ? COLLISION_FLAGS : 0;
        }

        @Override
        public AbstractObjectInstance recreateForRewind(RewindRecreateContext ctx) {
            SpikebonkerMace restoredPivot = ctx.capturedParent(SpikebonkerMace.class);
            if (restoredPivot == null) {
                return null;
            }
            var restored = new SpikebonkerMaceHead(restoredPivot, ctx.spawn());
            restoredPivot.head = restored;
            return restored;
        }

        @Override
        public int getCollisionProperty() {
            return 0;
        }

        @Override
        public int getOnScreenHalfWidth() {
            return HALF_SIZE;
        }

        @Override
        public int getOnScreenHalfHeight() {
            return HALF_SIZE;
        }

        @Override
        public int getPriorityBucket() {
            return priorityBucket;
        }

        @Override
        public void appendRenderCommands(List<GLCommand> commands) {
            ObjectRenderManager renderManager = getRenderManager();
            if (renderManager == null || getCollisionFlags() == 0) {
                return;
            }
            PatternSpriteRenderer renderer = renderManager.getRenderer(Sonic3kObjectArtKeys.SPIKEBONKER);
            if (renderer != null && renderer.isReady()) {
                renderer.drawFrameIndex(mappingFrame, getX(), getY(), !parent.body.isFacingLeftForTest(), false);
            }
        }
    }
}
