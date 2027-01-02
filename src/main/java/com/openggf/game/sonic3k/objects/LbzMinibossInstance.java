package com.openggf.game.sonic3k.objects;

import com.openggf.camera.NativeViewportFraming;
import com.openggf.game.PlayableEntity;
import com.openggf.game.PlayerCharacter;
import com.openggf.game.rewind.RewindStateful;
import com.openggf.game.sonic3k.S3kPaletteOwners;
import com.openggf.game.sonic3k.S3kPaletteWriteSupport;
import com.openggf.game.sonic3k.Sonic3kObjectArtKeys;
import com.openggf.game.sonic3k.Sonic3kObjectArtProvider;
import com.openggf.game.sonic3k.audio.Sonic3kSfx;
import com.openggf.game.sonic3k.constants.Sonic3kConstants;
import com.openggf.game.sonic3k.constants.Sonic3kObjectIds;
import com.openggf.game.sonic3k.runtime.S3kRuntimeStates;
import com.openggf.graphics.GLCommand;
import com.openggf.graphics.RenderPriority;
import com.openggf.level.objects.AbstractObjectInstance;
import com.openggf.level.objects.NativeSstSlotAccess;
import com.openggf.level.objects.MultiBucketRenderable;
import com.openggf.level.objects.ObjectConstructionContext;
import com.openggf.level.objects.ObjectLifetimeOps;
import com.openggf.level.objects.ObjectRenderManager;
import com.openggf.level.objects.RomWorldPositionedObject;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.ObjectVisualFacing;
import com.openggf.level.objects.SpawnRewindRecreatable;
import com.openggf.level.objects.SubpixelMotion;
import com.openggf.level.objects.TouchResponseAttackable;
import com.openggf.level.objects.TouchResponseProvider;
import com.openggf.level.objects.TouchResponseProfile;
import com.openggf.level.objects.TouchResponseResult;
import com.openggf.level.render.PatternSpriteRenderer;
import com.openggf.physics.TrigLookupTable;
import com.openggf.sprites.playable.AbstractPlayableSprite;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

import static com.openggf.game.mutators.LevelMutatorPolicyAccess.hardBosses;

/**
 * Launch Base Zone Act 1 miniboss.
 *
 * <p>ROM: {@code Obj_LBZMiniboss} at {@code sonic3k.asm:151439}. This object is
 * spawned by {@code Obj_LBZ1Robotnik}'s {@code ChildObjDat_8D264} handoff after
 * Robotnik drops the carried yellow box, by {@code Obj_LBZMinibossBox} on a
 * star-post restart, and twice (subtypes 0/2) by {@code Obj_LBZMinibossBoxKnux}
 * on the Knuckles route.
 */
public final class LbzMinibossInstance extends AbstractObjectInstance
        implements TouchResponseProvider, TouchResponseAttackable, SpawnRewindRecreatable,
        MultiBucketRenderable, ObjectVisualFacing.Source, com.openggf.level.objects.boss.InstagibBossTarget,
        com.openggf.game.internal.HostedEncounterEntry.DefeatPresentation {
    // loc_72562 (sonic3k.asm:151581-151599) replaces the body after the explosion delay.
    @Override
    public boolean playingDefeat() {
        return defeated && !defeatFlowSpawned;
    }

    @Override public ObjectVisualFacing.Basis nativeFacing() {
        // The fixed frontal cylinder and independently moving panels have no logical horizontal facing.
        return ObjectVisualFacing.Basis.NON_DIRECTIONAL;
    }

    private static final int ROUTINE_INIT = 0x00;
    private static final int ROUTINE_INIT_WAIT = 0x02;
    private static final int ROUTINE_RISE_WAIT = 0x04;
    private static final int ROUTINE_OPENING = 0x06;
    private static final int ROUTINE_TRACK_PLAYER = 0x08;
    private static final int ROUTINE_ESCAPE = 0x0A;

    private static final int INITIAL_HITS = 6;
    private static final int OPEN_COLLISION_FLAGS = 0x06;
    private static final int HIT_REACTION_FRAMES = 0x20;
    private static final int INIT_WAIT = 0x10;
    private static final int RISE_WAIT = 0x3F;
    private static final int OPENING_WAIT = 0x10;
    private static final int OPENING_LOOP_START = 0x0F;
    private static final int TRACK_VEL = 0x0100;
    private static final int PLAYER_TARGET_Y_OFFSET = -0x38;
    private static final int KNUCKLES_TARGET_X_OFFSET = 0x20;
    // A fully extended arm reaches 5 * 8 + 16 pixels. With two
    // machines alive, leave space for a jump between the two tips.
    private static final int HARD_TWIN_OFFSET = 88;
    private static final int TARGET_DEADBAND = 4;
    private static final int ARM_COLLISION_FLAGS = 0x98;
    private static final int BODY_PALETTE_LINE = 1;
    private static final int SIGNPOST_APPARENT_ACT = 0;
    /** ROM: BossDefeated sets $2E=$3F before Wait_NewDelay hands off to loc_72562. */
    private static final int DEFEAT_WAIT_FRAMES = 0x3F;
    /** ROM: Obj_Song_Fade_ToLevelMusic waits 2*60 frames before Restore_LevelMusic. */
    private static final int LEVEL_MUSIC_FADE_FRAMES = 2 * 60;
    /** ROM: sub_72910 sets $2E=$80 (Obj_Wait -> Go_Delete_Sprite) on detached arms. */
    private static final int DETACHED_PANEL_LIFETIME = 0x80;
    /** ROM: BossFlash toggles Normal_palette_line_2+$2 between 0 and $EEE. */
    private static final int FLASH_PALETTE_COLOR_INDEX = 1;
    private static final int FLASH_WHITE = 0x0EEE;
    private static final int FLASH_BLACK = 0x0000;

    private static final int[] BODY_RAW_FRAMES = {0, 1, 0, 2};
    private static final int[] PANEL_FRAMES = {7, 8, 7, 8, 7, 6};
    private static final int[] PANEL_ANGLE_A = {0x55, 0x00, 0xD5, 0xAA, 0x80, 0x68};
    private static final int[] PANEL_ANGLE_A_REVERSE = {0x2A, 0x7A, 0xB0, 0xDA, 0x00, 0x18};
    private static final int[] PANEL_ANGLE_B = {0xD5, 0x80, 0x55, 0x2A, 0x00, 0xF4};
    private static final int[] PANEL_ANGLE_B_REVERSE = {0xAA, 0x00, 0x2A, 0x55, 0x80, 0x8C};
    private static final int[] PANEL_ROUTINE4_WAITS = {0, 0x14, 9, 9, 9, 5};
    private static final int[] PANEL_ROUTINE8_WAITS = {0x34, 0x14, 9, 9, 9, 3};
    private static final int[] PANEL_DETACH_X_VEL = {0x100, -0x200, 0x300, 0x200, -0x100, -0x80};
    private static final int[] PANEL_DETACH_Y_VEL = {-0x100, -0x200, -0x200, -0x100, -0x200, -0x100};

    /**
     * ROM: byte_72988 raw-animation script for the centre child.
     * Three rows: {7: 3,4,5} -> {3F: 5,5,5} -> {7: 5,4,3,4 loop}. The $F8 jump
     * commands advance through the rows once, then the final row's $FC restarts
     * itself, so the steady state is 5,4,3,4 at delay 7.
     */
    private static final int[][] CENTER_ANIM_ROW_FRAMES = {{3, 4, 5}, {5, 5, 5}, {5, 4, 3, 4}};
    private static final int[] CENTER_ANIM_ROW_DELAYS = {7, 0x3F, 7};
    private static final int[] CENTER_ANIM_ROW_NEXT = {1, 2, 2};

    private final SubpixelMotion.State motion;
    private final PanelRingState panels = new PanelRingState();
    private int routine = ROUTINE_INIT;
    private int waitTimer = -1;
    private WaitCallback waitCallback = WaitCallback.NONE;
    private int hitCount = INITIAL_HITS;
    private boolean hard;
    private boolean heldFinalArc;
    private int armHold;
    private int collisionFlags;
    private int hitReactionTimer;
    private int savedRoutine;
    private int homeX;
    private int openingLoopCounter;
    private int bodyFrame;
    private int bodyAnimIndex;
    private int bodyAnimTimer;
    private int centerChildFrame = CENTER_ANIM_ROW_FRAMES[0][0];
    private int centerChildAnimRow;
    private int centerChildAnimIndex;
    private int centerChildAnimTimer;
    private boolean flashColorIsBlack;
    private boolean parentBit0;
    private boolean parentBit1;
    private boolean defeated;
    private boolean bodyVisible = true;
    private int defeatWaitTimer = -1;
    private boolean pendingDefeatDispatch;
    private boolean defeatFlowSpawned;
    private boolean independentChildren;
    private S3kBossExplosionController defeatExplosionController;
    private boolean defeatExplosionCreationPending;
    // Restored with the parent; rebinds to the separately restored session RNG.
    private final com.openggf.game.rewind.RewindStateful<S3kBossExplosionController.Snapshot> defeatExplosionRewind =
            new com.openggf.game.rewind.RewindStateful<>() {
                @Override
                public S3kBossExplosionController.Snapshot captureRewindStateValue() {
                    return defeatExplosionController == null ? null : defeatExplosionController.captureSnapshot();
                }

                @Override
                public void restoreRewindStateValue(S3kBossExplosionController.Snapshot snapshot) {
                    defeatExplosionController = snapshot == null ? null
                            : S3kBossExplosionController.fromSnapshot(snapshot, services().rng());
                }
            };
    private LbzMinibossBoxKnuxInstance knucklesFightParent;

    private enum WaitCallback {
        NONE,
        START_RISE_WAIT,
        ARM_OPENING,
        OPENING_STEP
    }

    public LbzMinibossInstance(ObjectSpawn spawn) {
        super(spawn, "LBZMiniboss");
        this.motion = new SubpixelMotion.State(spawn.x(), spawn.y(), 0, 0, 0, 0);
    }

    /**
     * ROM: loc_8D082 copies the Knuckles box's parent3/subtype onto the spawned
     * miniboss so loc_72584 can report the defeat back via $38 bit(subtype).
     */
    public void setKnucklesFightParent(LbzMinibossBoxKnuxInstance parent) {
        this.knucklesFightParent = parent;
    }

    @Override
    public int getX() {
        return motion.x & 0xFFFF;
    }

    @Override
    public int getY() {
        return motion.y & 0xFFFF;
    }

    @Override
    public boolean isPersistent() {
        return true;
    }

    @Override
    public int getCollisionFlags() {
        if (defeated || hitReactionTimer > 0) {
            return 0;
        }
        return collisionFlags;
    }

    @Override
    public int getCollisionProperty() {
        return hitCount;
    }

    @Override
    public TouchRegion[] getMultiTouchRegions() {
        if (panels.isEmpty() || isDestroyed()) {
            return null;
        }
        List<TouchRegion> regions = new ArrayList<>();
        int bodyFlags = getCollisionFlags();
        if (bodyFlags != 0) {
            // Draw_And_Touch_Sprite stores a pointer to the parent after
            // loc_724E4 has moved it. The next Touch_Loop sees both live axes.
            regions.add(new TouchRegion(getX(), getY(), bodyFlags));
        }
        for (PanelState panel : panels) {
            if (!panel.center && !panel.detached && !panel.deleted) {
                // Each native arm is a separate SST object. Its circular move
                // runs before Draw_And_Touch_Sprite publishes the pointer, so
                // the folded provider must expose the panel's live position.
                regions.add(new TouchRegion(panel.x, panel.y, ARM_COLLISION_FLAGS));
            }
        }
        return regions.isEmpty() ? null : regions.toArray(TouchRegion[]::new);
    }

    @Override
    public TouchResponseProfile getTouchResponseProfile(boolean multiRegionSource) {
        return TouchResponseProfile.fromProvider(this, multiRegionSource);
    }

    @Override
    public void onPlayerAttack(PlayableEntity player, TouchResponseResult result) {
        if (defeated || hitReactionTimer > 0 || collisionFlags == 0) {
            return;
        }
        hitCount = Math.max(0, hitCount - 1);
        collisionFlags = 0;
        if (hitCount == 3) {
            // ROM loc_7285A: bset #0,$38(a0) when collision_property reaches 3;
            // the bit-2 (second-ring) arm chains detach from loc_728C8.
            parentBit0 = true;
        }
        if (hitCount == 0) {
            // ROM Touch_Enemy: the final hit sets status bit 7 on the boss, and
            // loc_7289A starts the defeat without playing sfx_BossHit again.
            startDefeat();
            return;
        }
        // Touch_Enemy (sonic3k.asm:20945-20958) closes the body immediately.
        // loc_7285A (sonic3k.asm:151879-151886) changes its routine only
        // after the current body dispatch has finished moving.
        hitReactionTimer = HIT_REACTION_FRAMES;
    }

    @Override
    public void update(int vIntRunCount, PlayableEntity playerEntity) {
        if (isDestroyed()) {
            return;
        }
        if (defeated) {
            if (independentChildren && defeatFlowSpawned) {
                // loc_72584 leaves the Knuckles body pending deletion for one pass.
                ObjectLifetimeOps.expireDynamic(this);
                return;
            }
            updateDefeat();
            updateDynamicSpawn(getX(), getY());
            return;
        }
        switch (routine) {
            case ROUTINE_INIT -> initialize();
            case ROUTINE_INIT_WAIT -> tickWait();
            case ROUTINE_RISE_WAIT -> {
                moveSprite2();
                tickWait();
            }
            case ROUTINE_OPENING -> {
                animateOpeningFrame();
                tickWait();
            }
            case ROUTINE_TRACK_PLAYER -> {
                trackPlayer(playerEntity);
                moveSprite2();
                animateOpeningFrame();
            }
            case ROUTINE_ESCAPE -> {
                // ROM loc_72558: subq.w #2,y_pos(a0) every frame of the hit flash.
                motion.y -= 2;
            }
            default -> {
            }
        }
        // ROM loc_72840 runs after the routine body each frame, so the final
        // hit-flash frame still applies the loc_72558 rise before restoring.
        updateHitReaction();
        if (hard) updateFinalArc();
        // ROM: the arm/centre children are independent objects updated every
        // frame from creation, regardless of the parent's routine.
        updatePanels();
        updateDynamicSpawn(getX(), getY());
    }

    // ObjDat_LBZMiniboss priority $280 (sonic3k.asm:151971).
    private static final int PRIORITY_BUCKET = RenderPriority.fromS3kWord(0x280);
    /**
     * The centre child at loc_725B6 (sonic3k.asm:151614-151618) retains
     * the priority $200 from word_72962 (sonic3k.asm:151973-151975).
     */
    private static final int CENTER_PRIORITY_BUCKET = RenderPriority.fromS3kWord(0x200);
    /**
     * The arm setup loc_7261C (sonic3k.asm:151663-151668) first applies
     * word_72968 (sonic3k.asm:151976-151978) at priority $180. In the same
     * dispatch loc_727B0 (sonic3k.asm:151802-151805) selects the per-link
     * priority from word_727E2 (sonic3k.asm:151817-151818). The subtype
     * stays fixed across angle resets and detachment. Index by subtype / 2.
     */
    private static final int[] PANEL_PRIORITY_WORDS = {0x300, 0x380, 0x300, 0x380, 0x300, 0x280};
    private static final int[] PANEL_PRIORITY_BUCKETS = panelPriorityBuckets();

    private static int[] panelPriorityBuckets() {
        int[] buckets = new int[PANEL_PRIORITY_WORDS.length];
        for (int i = 0; i < buckets.length; i++) {
            buckets[i] = RenderPriority.fromS3kWord(PANEL_PRIORITY_WORDS[i]);
        }
        return buckets;
    }

    @Override
    public int getPriorityBucket() {
        return PRIORITY_BUCKET;
    }

    @Override
    public boolean isHighPriority() {
        // ObjDat_LBZMiniboss art make_art_tile(ArtTile_LBZMiniboss,1,1) sets bit 15 (sonic3k.asm:151970).
        return true;
    }

    @Override
    public boolean isHighPriority(int bucket) {
        // CreateChild1_Normal (sonic3k.asm:177024) and CreateChild4_LinkListRepeated
        // (sonic3k.asm:177141) copy the parent's art_tile into every child, and SetUp_ObjAttributes3
        // leaves art_tile alone, so the centre and arm children share the body's bit 15.
        return true;
    }

    @Override
    public int[] extraRenderBuckets() {
        if (independentChildren) return NO_EXTRA_BUCKETS;
        int mask = 0;
        for (PanelState panel : panels) {
            if (!panel.deleted && panel.priorityBucket() != PRIORITY_BUCKET) {
                mask |= 1 << panel.priorityBucket();
            }
        }
        if (mask == 0) {
            return NO_EXTRA_BUCKETS;
        }
        int[] buckets = new int[Integer.bitCount(mask)];
        int n = 0;
        for (int bucket = RenderPriority.MIN; bucket <= RenderPriority.MAX; bucket++) {
            if ((mask & (1 << bucket)) != 0) {
                buckets[n++] = bucket;
            }
        }
        return buckets;
    }

    private static final int[] NO_EXTRA_BUCKETS = new int[0];

    @Override
    public void appendRenderCommands(List<GLCommand> commands) {
        appendRenderCommands(commands, PRIORITY_BUCKET);
    }

    @Override
    public void appendRenderCommands(List<GLCommand> commands, int bucket) {
        if (isDestroyed()) {
            return;
        }
        PatternSpriteRenderer bossRenderer = getRenderer(Sonic3kObjectArtKeys.LBZ_MINIBOSS);
        if (bossRenderer == null) {
            return;
        }
        if (bodyVisible && bucket == PRIORITY_BUCKET) {
            bossRenderer.drawFrameIndex(bodyFrame, getX(), getY(), false, false, BODY_PALETTE_LINE);
        }
        if (independentChildren) return;
        for (PanelState panel : panels) {
            if (!panel.deleted && panel.priorityBucket() == bucket) {
                bossRenderer.drawFrameIndex(panel.frame, panel.x, panel.y, false, false, BODY_PALETTE_LINE);
            }
        }
    }

    public int getPanelPriorityBucketForTest(int index, boolean secondRing) {
        return panelForTest(index, secondRing).priorityBucket();
    }

    public int getCenterPriorityBucketForTest() {
        return panels.get(0).priorityBucket();
    }

    public int getRoutineForTest() {
        return routine;
    }

    public int getWaitTimerForTest() {
        return waitTimer;
    }

    public int getPanelCountForTest() {
        return panels.size();
    }

    public int getPanelRoutineForTest(int index, boolean secondRing) {
        int offset = 1 + (secondRing ? PANEL_FRAMES.length : 0);
        return panels.get(offset + index).childRoutine;
    }

    public int getPanelXForTest(int index, boolean secondRing) {
        return panelForTest(index, secondRing).x;
    }

    public int getPanelYForTest(int index, boolean secondRing) {
        return panelForTest(index, secondRing).y;
    }

    private PanelState panelForTest(int index, boolean secondRing) {
        int offset = 1 + (secondRing ? PANEL_FRAMES.length : 0);
        return panels.get(offset + index);
    }

    public int getXVelocityForTest() {
        return motion.xVel;
    }

    public int getYVelocityForTest() {
        return motion.yVel;
    }

    public int getHitReactionTimerForTest() {
        return hitReactionTimer;
    }

    public boolean isDefeatedForTest() {
        return defeated;
    }

    public boolean isDefeatFlowSpawnedForTest() {
        return defeatFlowSpawned;
    }

    public void forceOpenForTest(int x, int y) {
        motion.x = x;
        motion.y = y;
        motion.xSub = 0;
        motion.ySub = 0;
        motion.xVel = 0;
        motion.yVel = 0;
        homeX = x;
        bodyFrame = 0;
        bodyAnimIndex = 0;
        bodyAnimTimer = OPENING_WAIT;
        setOpeningDelay(2);
        resetCenterChildAnimation();
        routine = ROUTINE_TRACK_PLAYER;
        waitTimer = -1;
        waitCallback = WaitCallback.NONE;
        hitCount = INITIAL_HITS;
        collisionFlags = OPEN_COLLISION_FLAGS;
        parentBit1 = true;
        ensurePanelsCreated();
        updatePanels();
        updateDynamicSpawn(getX(), getY());
    }

    private void initialize() {
        ensureArtLoaded();
        loadPalette();
        homeX = getX();
        hard = hardBosses(services());
        hitCount = hard ? (knucklesFightParent == null ? 8 : 7) : INITIAL_HITS;
        collisionFlags = 0;
        services().gameState().setCurrentBossId(Sonic3kObjectIds.LBZ_MINIBOSS);
        ensurePanelsCreated();
        waitTimer = INIT_WAIT;
        waitCallback = WaitCallback.START_RISE_WAIT;
        routine = ROUTINE_INIT_WAIT;
    }

    private void tickWait() {
        if (waitTimer < 0) {
            return;
        }
        waitTimer--;
        if (waitTimer >= 0) {
            return;
        }
        WaitCallback callback = waitCallback;
        waitCallback = WaitCallback.NONE;
        switch (callback) {
            case START_RISE_WAIT -> startRiseWait();
            case ARM_OPENING -> armOpening();
            case OPENING_STEP -> openingStep();
            case NONE -> {
            }
        }
    }

    private void startRiseWait() {
        routine = ROUTINE_RISE_WAIT;
        motion.yVel = 0;
        if (hard && knucklesFightParent != null) {
            int spread = ((HARD_TWIN_OFFSET - KNUCKLES_TARGET_X_OFFSET) << 8) / (RISE_WAIT + 1);
            motion.xVel = spawn.subtype() == 0 ? -spread : spread;
        }
        waitTimer = RISE_WAIT;
        waitCallback = WaitCallback.ARM_OPENING;
    }

    private void armOpening() {
        routine = ROUTINE_OPENING;
        if (hard) motion.xVel = 0;
        parentBit1 = true;
        setOpeningDelay(OPENING_LOOP_START);
        bodyFrame = BODY_RAW_FRAMES[0];
        bodyAnimIndex = 0;
        bodyAnimTimer = OPENING_WAIT;
        resetCenterChildAnimation();
        waitTimer = OPENING_WAIT;
        waitCallback = WaitCallback.OPENING_STEP;
    }

    private int openingDelay() {
        return knucklesFightParent == null ? openingLoopCounter : knucklesFightParent.openingDelay();
    }

    private void setOpeningDelay(int delay) {
        if (knucklesFightParent == null) {
            openingLoopCounter = delay;
        } else {
            knucklesFightParent.setOpeningDelay(delay);
        }
    }

    private void openingStep() {
        // loc_724C8 (sonic3k.asm:151507-151514) decrements the animation
        // script's first byte in place, once per executing boss slot.
        int delay = (openingDelay() - 1) & 0xFF;
        setOpeningDelay(delay);
        if (delay <= 2) {
            routine = ROUTINE_TRACK_PLAYER;
            collisionFlags = OPEN_COLLISION_FLAGS;
            return;
        }
        waitTimer = OPENING_WAIT;
        waitCallback = WaitCallback.OPENING_STEP;
    }

    private void trackPlayer(PlayableEntity playerEntity) {
        if (!(playerEntity instanceof AbstractPlayableSprite player)) {
            motion.xVel = 0;
            motion.yVel = 0;
            return;
        }

        // ROM loc_724E2 adds the offset to the boss x before comparing, so the
        // boss settles at player x MINUS $20 for subtype 0 (and plus for the
        // second Knuckles boss).
        int targetX = player.getCentreX() & 0xFFFF;
        var peer = hard ? liveTwin() : null;
        int side = spawn.subtype() == 0 ? -1 : 1;
        if (hard && knucklesFightParent != null) {
            // Clamp the shared midpoint, so both bodies return on screen
            // even if the camera was at one end when their boxes opened.
            // After the first kill, clamp the survivor's own target.
            if (peer == null) targetX += side * KNUCKLES_TARGET_X_OFFSET;
            if (services().camera() != null) {
                int left = NativeViewportFraming.nativeX(services().camera());
                int inset = 24 + (peer == null ? 0 : HARD_TWIN_OFFSET);
                targetX = Math.clamp(targetX, left + inset, left + 320 - inset);
            }
            if (peer != null) targetX += side * HARD_TWIN_OFFSET;
        } else if (isKnuckles()) {
            targetX += side * KNUCKLES_TARGET_X_OFFSET;
        }
        // loc_72502 (sonic3k.asm:151539-151543) reads P1's live x_pos word.
        int dx = signedDelta(targetX, getX());
        motion.xVel = Math.abs(dx) <= TARGET_DEADBAND ? 0 : (dx < 0 ? -TRACK_VEL : TRACK_VEL);
        if (peer != null) {
            // One machine may be rising from a hit while the other still
            // tracks. Neither can close the lane against its stationary twin.
            int towardPeer = -side;
            int separation = (peer.getX() - getX()) * towardPeer;
            if (separation <= 2 * HARD_TWIN_OFFSET && motion.xVel * towardPeer > 0) motion.xVel = 0;
        }

        boolean finalTwin = heldFinalArc && knucklesFightParent != null;
        int targetY = (player.getCentreY() + (finalTwin ? -0x28 : PLAYER_TARGET_Y_OFFSET)) & 0xFFFF;
        int dy = signedDelta(targetY, getY());
        motion.yVel = Math.abs(dy) <= TARGET_DEADBAND ? 0 : (dy < 0 ? -TRACK_VEL : TRACK_VEL);
        if (finalTwin) {
            // The survivor feints upward once, then returns within reach
            // of the shorter jump. Its vulnerable centre stays live.
            if (armHold > 10) motion.yVel = -TRACK_VEL;
            else if (motion.yVel > 0) motion.yVel = 0x180;
        }
    }

    private void updateFinalArc() {
        if (armHold > 0) armHold--;
        if (heldFinalArc || hitCount != 1 || hitReactionTimer != 0 || panels.isEmpty()) return;
        PanelState root = panels.get(1);
        // The root drives the linked arm. Freeze the entire chain at
        // the upward crossing, including its waits and its contact points.
        if (!root.deleted && Math.abs(root.angle - 0x80) <= 2 && liveTwin() == null) {
            heldFinalArc = true;
            armHold = 20;
            services().playSfx(Sonic3kSfx.BOSS_ROTATE.id);
        }
    }

    private boolean isKnuckles() {
        return S3kRuntimeStates.resolvePlayerCharacter(
                services().zoneRuntimeRegistry(),
                services().configuration()) == PlayerCharacter.KNUCKLES;
    }

    private int signedDelta(int target, int current) {
        return (short) ((target & 0xFFFF) - (current & 0xFFFF));
    }

    private void moveSprite2() {
        SubpixelMotion.moveSprite2(motion);
    }

    private void animateOpeningFrame() {
        bodyAnimTimer--;
        if (bodyAnimTimer < 0) {
            bodyAnimIndex++;
            if (bodyAnimIndex >= BODY_RAW_FRAMES.length) {
                bodyAnimIndex = 0;
            }
            bodyFrame = BODY_RAW_FRAMES[bodyAnimIndex];
            bodyAnimTimer = openingDelay();
        }
        updateCenterChildAnimation();
    }

    private void resetCenterChildAnimation() {
        centerChildAnimRow = 0;
        centerChildAnimIndex = 0;
        centerChildAnimTimer = CENTER_ANIM_ROW_DELAYS[0];
        centerChildFrame = CENTER_ANIM_ROW_FRAMES[0][0];
    }

    private void updateCenterChildAnimation() {
        if (!parentBit1) {
            return;
        }
        centerChildAnimTimer--;
        if (centerChildAnimTimer >= 0) {
            return;
        }
        centerChildAnimIndex++;
        if (centerChildAnimIndex >= CENTER_ANIM_ROW_FRAMES[centerChildAnimRow].length) {
            // ROM byte_72988 $F8/$FC commands: advance to the next row (or
            // restart the final row) and show its first frame immediately.
            centerChildAnimRow = CENTER_ANIM_ROW_NEXT[centerChildAnimRow];
            centerChildAnimIndex = 0;
        }
        centerChildFrame = CENTER_ANIM_ROW_FRAMES[centerChildAnimRow][centerChildAnimIndex];
        centerChildAnimTimer = CENTER_ANIM_ROW_DELAYS[centerChildAnimRow];
    }

    private void updateHitReaction() {
        if (hitReactionTimer <= 0) {
            return;
        }
        if (hitReactionTimer == HIT_REACTION_FRAMES) {
            savedRoutine = routine;
            routine = ROUTINE_ESCAPE;
            services().playSfx(Sonic3kSfx.BOSS_HIT.id);
        }
        // ROM loc_7287A: BossFlash every frame of the $20 window, then restore
        // $EEE and the saved routine/collision when the counter expires.
        applyBossFlashToggle();
        hitReactionTimer--;
        if (hitReactionTimer == 0) {
            restoreBossFlashColor();
            routine = savedRoutine;
            collisionFlags = OPEN_COLLISION_FLAGS;
        }
    }

    private void applyBossFlashToggle() {
        flashColorIsBlack = !flashColorIsBlack;
        writeFlashColor(flashColorIsBlack ? FLASH_BLACK : FLASH_WHITE);
    }

    private void restoreBossFlashColor() {
        // ROM loc_72894 writes the literal $EEE back, not a saved colour.
        flashColorIsBlack = false;
        writeFlashColor(FLASH_WHITE);
    }

    private void writeFlashColor(int segaWord) {
        S3kPaletteWriteSupport.applyColors(
                services().paletteOwnershipRegistryOrNull(),
                services().currentLevel(),
                services().graphicsManager(),
                S3kPaletteOwners.LBZ_MINIBOSS,
                S3kPaletteOwners.PRIORITY_OBJECT_OVERRIDE,
                BODY_PALETTE_LINE,
                new int[] {FLASH_PALETTE_COLOR_INDEX},
                new int[] {segaWord});
    }

    private LbzMinibossInstance liveTwin() {
        // loc_7289A (sonic3k.asm:151900-151911) scores each robot separately.
        // loc_8CFC8 (sonic3k.asm:192664-192668) requires both subtypes. Observe
        // their final hits here, leaving the later box callbacks on their own clock.
        if (knucklesFightParent == null || services().objectManager() == null) return null;
        for (var object : services().objectManager().getActiveObjects()) {
            if (object instanceof LbzMinibossInstance peer && peer != this
                    && peer.knucklesFightParent == knucklesFightParent && !peer.defeated && !peer.isDestroyed()) return peer;
        }
        return null;
    }

    private void startDefeat() {
        defeated = true;
        collisionFlags = 0;
        hitReactionTimer = 0;
        restoreBossFlashColor();
        services().gameState().addScore(1000);
        if (liveTwin() == null) services().gameState().setBossDefeatConfirmedThisStep(true);
        if (!isKnuckles()) {
            // ROM: BossDefeated_StopTimer clears Update_HUD_timer; the Knuckles
            // route's loc_728C2 goes through plain BossDefeated instead.
            if (services().levelGamestate() != null) {
                services().levelGamestate().pauseTimer();
            }
        }
        defeatWaitTimer = DEFEAT_WAIT_FRAMES;
        pendingDefeatDispatch = true;
        if (independentChildren) {
            // loc_7289A (sonic3k.asm:151900-151907) creates a worker that
            // continues even after the body becomes the sign controller.
            spawnAfterCurrentSibling(() -> new ExplosionControl(getX(), getY()));
        } else {
            defeatExplosionController = new S3kBossExplosionController(getX(), getY(), 0, services().rng());
            defeatExplosionController.dispatchCreation();
            defeatExplosionCreationPending = true;
        }
        // ROM Touch_Enemy sets status bit 7 on the final hit; loc_728C8/loc_72902
        // then unravel both arm chains one panel per frame.
        for (PanelState panel : panels) {
            if (!panel.center && panel.index == 0) {
                panel.markedForDetach = true;
            }
        }
    }

    private void updateDefeat() {
        updatePanels();
        tickDefeatExplosions();
        if (pendingDefeatDispatch) {
            // loc_7289A installs Wait_NewDelay and BossDefeated writes $3F;
            // the first decrement is on the next dispatch.
            pendingDefeatDispatch = false;
        } else if (defeatWaitTimer >= 0) {
            defeatWaitTimer--;
            if (defeatWaitTimer < 0) {
                // ROM Wait_NewDelay expiry -> loc_72562: the boss body stops
                // being drawn and the end-of-act flow takes over.
                bodyVisible = false;
                spawnDefeatHandoff();
            }
        }
        if (independentChildren) return;
        boolean explosionsDone = defeatExplosionController == null || defeatExplosionController.isFinished();
        if (defeatFlowSpawned && explosionsDone && allPanelsGone()) {
            setDestroyed(true);
        }
    }

    private void tickDefeatExplosions() {
        if (defeatExplosionController == null || defeatExplosionController.isFinished()) {
            return;
        }
        if (defeatExplosionCreationPending) {
            defeatExplosionCreationPending = false;
        } else {
            defeatExplosionController.tick();
        }
        for (S3kBossExplosionController.PendingExplosion explosion
                : defeatExplosionController.drainPendingExplosions()) {
            if (explosion.playSfx()) {
                services().playSfx(Sonic3kSfx.EXPLODE.id);
            }
            spawnChild(() -> new S3kBossExplosionChild(explosion.x(), explosion.y()));
        }
    }

    private void spawnDefeatHandoff() {
        if (defeatFlowSpawned) {
            return;
        }
        defeatFlowSpawned = true;
        if (isKnuckles() && knucklesFightParent != null) {
            // ROM loc_72584: report the kill back to Obj_LBZMinibossBoxKnux via
            // $38 bit(subtype) and delete without the signpost flow.
            knucklesFightParent.onKnucklesMinibossDefeated(spawn.subtype());
            return;
        }
        int levelMusicId = services().getCurrentLevelMusicId();
        if (levelMusicId > 0) {
            // ROM loc_72562 allocates Obj_Song_Fade_ToLevelMusic.
            spawnFreeChild(() -> SongFadeTransitionInstance.toLevelMusic(levelMusicId));
        }
        // ROM loc_72562 restores x_pos from $3C before Obj_EndSignControl, so the
        // signpost falls at the boss's home X. AfterBoss_LBZ shares AfterBoss_MHZ
        // and loads Pal_MHZ2's first line during the results (original game bug).
        if (!independentChildren) {
            spawnChild(this::newSignControl);
            return;
        }
        // loc_72578 jumps into Obj_EndSignControl in this very slot
        // (sonic3k.asm:151581-151590). A separate later control slot also
        // loses the sign and base's first dispatch when the sign is earlier.
        int slot = ObjectLifetimeOps.detachSlotForTransfer(this);
        ObjectLifetimeOps.deleteNoRespawn(this);
        var flow = ObjectConstructionContext.construct(services(), this::newSignControl);
        ObjectLifetimeOps.addReplacementAtTransferredSlot(services().objectManager(), flow, slot);
        flow.beginNativeReplacement(slot);
    }

    private S3kBossDefeatSignpostFlow newSignControl() {
        return new S3kBossDefeatSignpostFlow(homeX, SIGNPOST_APPARENT_ACT,
                S3kBossDefeatSignpostFlow.CleanupAction.LOAD_MHZ2_OBJECT_PALETTE,
                0, 0, 0, 0, false, false, true);
    }

    static final class ExplosionControl extends AbstractS3kBossExplosionObjectInstance
            implements SpawnRewindRecreatable, ObjectVisualFacing.NonDirectional {
        ExplosionControl(int x, int y) {
            this(new ObjectSpawn(x, y, 0, 0, 0, false, 0));
        }

        ExplosionControl(ObjectSpawn spawn) {
            super(spawn, "LBZMinibossExplosion");
            setRomWorldPositioned(false);
        }
    }

    /**
     * loc_72400 creates the centre and two six-link chains in order
     * (sonic3k.asm:151455-151470,151979-151988). A linked panel still uses
     * the body's geometry for collision. On release its motion and $80 wait
     * belong to its own slot, independently of the body's sign handoff.
     */
    static final class ArmPanel extends AbstractObjectInstance
            implements SpawnRewindRecreatable, RomWorldPositionedObject, ObjectVisualFacing.NonDirectional {
        private final SubpixelMotion.State motion;
        private int ownerSlot;
        private int entry;
        private int frame;
        private int priority;
        private int detachedWait = -1;
        private boolean pendingDelete;

        ArmPanel(ObjectSpawn spawn) {
            super(spawn, "LBZMinibossPanel");
            motion = new SubpixelMotion.State(spawn.x(), spawn.y(), 0, 0, 0, 0);
        }

        ArmPanel(LbzMinibossInstance owner, int index) {
            this(new ObjectSpawn(owner.getX(), owner.getY(), 0,
                    owner.panels.get(index).index << 1, 0, false, 0));
            entry = index;
            ownerSlot = owner.getSlotIndex();
        }

        @Override public boolean isPersistent() { return true; }
        @Override public boolean isHighPriority() { return true; }
        @Override public int getPriorityBucket() { return priority; }
        @Override public int getX() { return motion.x; }
        @Override public int getY() { return motion.y; }

        @Override
        public void offsetNativePositionWordsPreserveSubpixel(int offsetX, int offsetY) {
            motion.x = (motion.x + offsetX) & 0xFFFF;
            motion.y = (motion.y + offsetY) & 0xFFFF;
        }

        @Override
        public void update(int vIntRunCount, PlayableEntity player) {
            if (pendingDelete) {
                ObjectLifetimeOps.expireDynamic(this);
                return;
            }
            if (detachedWait >= 0) {
                // sub_72910 (sonic3k.asm:151946-151957) starts the flight.
                // loc_7279E (sonic3k.asm:151796-151799) moves before waiting.
                SubpixelMotion.moveSprite(motion, SubpixelMotion.S3K_GRAVITY);
                pendingDelete = --detachedWait < 0;
                return;
            }
            var owner = NativeSstSlotAccess.currentOwner(services().objectManager(), ownerSlot);
            if (!(owner instanceof LbzMinibossInstance boss) || boss.defeatFlowSpawned) {
                // Child_Draw_Sprite2 (sonic3k.asm:178178-178186) reaches
                // Go_Delete_Sprite_2 (sonic3k.asm:179237-179241).
                pendingDelete = true;
                return;
            }
            var panel = boss.panels.get(entry);
            panel.update();
            frame = panel.frame;
            priority = panel.priorityBucket();
            motion.x = panel.x;
            motion.y = panel.y;
            if (panel.detached) {
                motion.xSub = panel.xSub;
                motion.ySub = panel.ySub;
                motion.xVel = panel.xVel;
                motion.yVel = panel.yVel;
                detachedWait = panel.detachedLifeTimer;
            }
        }

        @Override
        public void appendRenderCommands(List<GLCommand> commands) {
            if (isDestroyed() || pendingDelete) return;
            var renderer = getRenderer(Sonic3kObjectArtKeys.LBZ_MINIBOSS);
            if (renderer != null) renderer.drawFrameIndex(frame, getX(), getY(), false, false, BODY_PALETTE_LINE);
        }
    }

    private boolean allPanelsGone() {
        for (PanelState panel : panels) {
            if (!panel.center && !panel.deleted) {
                return false;
            }
        }
        return true;
    }

    private void ensurePanelsCreated() {
        if (!panels.isEmpty()) {
            return;
        }
        panels.add(new PanelState(true, 0, false));
        for (int i = 0; i < PANEL_FRAMES.length; i++) {
            panels.add(new PanelState(false, i, false));
        }
        for (int i = 0; i < PANEL_FRAMES.length; i++) {
            panels.add(new PanelState(false, i, true));
        }
        independentChildren = getSlotIndex() >= 0;
        if (independentChildren) {
            for (int i = 0; i < panels.size(); i++) {
                int index = i;
                if (spawnChild(() -> new ArmPanel(this, index)).getSlotIndex() < 0) {
                    // An unallocated arm contributes no contact region.
                    for (; i < panels.size(); i++) panels.get(i).deleted = true;
                    break;
                }
            }
        }
    }

    private void updatePanels() {
        if (independentChildren) return;
        for (PanelState panel : panels) {
            panel.update();
        }
    }

    private void ensureArtLoaded() {
        ObjectRenderManager renderManager = services().renderManager();
        if (renderManager != null && Sonic3kObjectArtProvider.of(renderManager.getArtProvider()) instanceof Sonic3kObjectArtProvider provider) {
            provider.ensureStandaloneArtLoaded(Sonic3kObjectArtKeys.LBZ_MINIBOSS);
        }
    }

    private void loadPalette() {
        try {
            byte[] palData = services().rom().readBytes(Sonic3kConstants.PAL_LBZ_MINIBOSS_ADDR, 32);
            S3kPaletteWriteSupport.applyLine(
                    services().paletteOwnershipRegistryOrNull(),
                    services().currentLevel(),
                    services().graphicsManager(),
                    S3kPaletteOwners.LBZ_MINIBOSS,
                    S3kPaletteOwners.PRIORITY_OBJECT_OVERRIDE,
                    BODY_PALETTE_LINE,
                    palData);
        } catch (IOException ignored) {
            // Palette loading is best-effort in headless tests without a ROM handle.
        }
    }

    /**
     * The body owns the ordered collision geometry for both arm chains.
     * Rewind constructs each nonstatic helper against the restored miniboss.
     * Released children keep moving in their own slots from the release pose.
     * Keeping this final holder on the default capture path also preserves the
     * parent's scalar/motion/reference capture and AbstractObjectInstance state.
     */
    private final class PanelRingState implements Iterable<PanelState>, RewindStateful<PanelRingState.Snapshot> {
        private final List<PanelState> entries = new ArrayList<>();

        private record Snapshot(PanelState.Snapshot[] entries) {
            private Snapshot {
                entries = entries.clone();
            }

            @Override
            public PanelState.Snapshot[] entries() { return entries.clone(); }
        }

        private boolean isEmpty() { return entries.isEmpty(); }
        private int size() { return entries.size(); }
        private PanelState get(int index) { return entries.get(index); }
        private void add(PanelState panel) { entries.add(panel); }

        @Override
        public Iterator<PanelState> iterator() { return entries.iterator(); }

        @Override
        public Snapshot captureRewindStateValue() {
            return new Snapshot(entries.stream().map(PanelState::captureSnapshot).toArray(PanelState.Snapshot[]::new));
        }

        @Override
        public void restoreRewindStateValue(Snapshot snapshots) {
            entries.clear();
            for (PanelState.Snapshot snapshot : snapshots.entries()) {
                PanelState panel = new PanelState(snapshot.center(), snapshot.index(), snapshot.secondRing());
                panel.restoreSnapshot(snapshot);
                entries.add(panel);
            }
        }
    }

    private final class PanelState {
        private static final int ROUTINE_INIT_WAIT = 2;
        private static final int ROUTINE_ROTATE_IF_ARMED = 4;
        private static final int ROUTINE_SYNC_TO_PARENT = 6;
        private static final int ROUTINE_ROTATE_AND_WAIT = 8;
        private static final int ROUTINE_OUTER_PAUSE = 10;

        private final boolean center;
        private final int index;
        private final boolean secondRing;
        private int x;
        private int y;
        private int xSub;
        private int ySub;
        private int xVel;
        private int yVel;
        private int frame;
        private int angle;
        private int angleDelta = 4;
        private int childRoutine = ROUTINE_INIT_WAIT;
        private int childWaitTimer = 0x100;
        private PanelWaitCallback waitCallback = PanelWaitCallback.START_ROTATE_IF_ARMED;
        private boolean initialized;
        private boolean bit1;
        private boolean detached;
        private boolean markedForDetach;
        private boolean deleted;
        private int detachedLifeTimer;

        private enum PanelWaitCallback {
            NONE,
            START_ROTATE_IF_ARMED,
            AFTER_ROTATE_IF_ARMED,
            AFTER_ROTATE_AND_WAIT
        }

        private PanelState(boolean center, int index, boolean secondRing) {
            this.center = center;
            this.index = index;
            this.secondRing = secondRing;
            this.frame = center ? CENTER_ANIM_ROW_FRAMES[0][0] : PANEL_FRAMES[index];
            this.angle = center ? 0 : (secondRing ? PANEL_ANGLE_B[index] : PANEL_ANGLE_A[index]);
            this.bit1 = !center && index == 5;
            if (hard && knucklesFightParent != null && spawn.subtype() != 0) childWaitTimer += 18;
            if (center) {
                childWaitTimer = -1;
                waitCallback = PanelWaitCallback.NONE;
            }
        }

        private record Snapshot(boolean center, int index, boolean secondRing,
                                int x, int y, int xSub, int ySub, int xVel, int yVel,
                                int frame, int angle, int angleDelta, int childRoutine, int childWaitTimer,
                                PanelWaitCallback waitCallback, boolean initialized, boolean bit1,
                                boolean detached, boolean markedForDetach, boolean deleted, int detachedLifeTimer) {}

        private Snapshot captureSnapshot() {
            return new Snapshot(center, index, secondRing, x, y, xSub, ySub, xVel, yVel,
                    frame, angle, angleDelta, childRoutine, childWaitTimer, waitCallback,
                    initialized, bit1, detached, markedForDetach, deleted, detachedLifeTimer);
        }

        private void restoreSnapshot(Snapshot snapshot) {
            x = snapshot.x();
            y = snapshot.y();
            xSub = snapshot.xSub();
            ySub = snapshot.ySub();
            xVel = snapshot.xVel();
            yVel = snapshot.yVel();
            frame = snapshot.frame();
            angle = snapshot.angle();
            angleDelta = snapshot.angleDelta();
            childRoutine = snapshot.childRoutine();
            childWaitTimer = snapshot.childWaitTimer();
            waitCallback = snapshot.waitCallback();
            initialized = snapshot.initialized();
            bit1 = snapshot.bit1();
            detached = snapshot.detached();
            markedForDetach = snapshot.markedForDetach();
            deleted = snapshot.deleted();
            detachedLifeTimer = snapshot.detachedLifeTimer();
        }

        /** The ROM child slot's priority word as a bucket; see {@link #PANEL_PRIORITY_WORDS}. */
        private int priorityBucket() {
            return center ? CENTER_PRIORITY_BUCKET : PANEL_PRIORITY_BUCKETS[index];
        }

        private void update() {
            if (deleted) {
                return;
            }
            if (detached) {
                SubpixelMotion.State state = new SubpixelMotion.State(x, y, xSub, ySub, xVel, yVel);
                SubpixelMotion.moveSprite(state, SubpixelMotion.S3K_GRAVITY);
                x = state.x;
                y = state.y;
                xSub = state.xSub;
                ySub = state.ySub;
                xVel = state.xVel;
                yVel = state.yVel;
                detachedLifeTimer--;
                if (detachedLifeTimer < 0) {
                    deleted = true;
                }
                return;
            }
            if (center) {
                x = getX();
                y = getY();
                xSub = motion.xSub;
                ySub = motion.ySub;
                if (parentBit1) {
                    frame = centerChildFrame;
                }
                return;
            }
            if (!initialized) {
                // loc_7261C falls through loc_727B0 to perform the initial
                // circular placement, then returns without calling Obj_Wait.
                // The $100 timer starts decrementing on the child's next SST
                // dispatch.
                initialized = true;
                moveCircular();
                return;
            }
            // ROM loc_728C8 (subtype 0) / loc_72902 (others): a marked panel
            // detaches, marking the next link so the chain unravels one panel
            // per frame.
            if (index == 0 && !markedForDetach) {
                if (defeated || (parentBit0 && secondRing)) {
                    markedForDetach = true;
                }
            }
            if (markedForDetach) {
                detachAndPropagate();
                return;
            }
            if (armHold > 0 && !secondRing) {
                moveCircular();
                return;
            }
            updateLinkedArmRoutine();
        }

        private void updateLinkedArmRoutine() {
            switch (childRoutine) {
                case ROUTINE_INIT_WAIT -> {
                    moveCircular();
                    tickPanelWait();
                }
                case ROUTINE_ROTATE_IF_ARMED -> {
                    if (bit1) {
                        rotate(PANEL_ROUTINE4_WAITS[index]);
                        moveCircular();
                        tickPanelWait();
                    } else {
                        moveCircular();
                    }
                }
                case ROUTINE_SYNC_TO_PARENT -> {
                    PanelState parent = linkedParent();
                    angle = parent.angle;
                    moveCircular();
                    if (!parent.bit1) {
                        childRoutine = ROUTINE_ROTATE_AND_WAIT;
                    }
                }
                case ROUTINE_ROTATE_AND_WAIT -> {
                    rotate(PANEL_ROUTINE8_WAITS[index]);
                    tickPanelWait();
                    moveCircular();
                }
                case ROUTINE_OUTER_PAUSE -> {
                    moveCircular();
                    tickPanelWait();
                }
                default -> moveCircular();
            }
        }

        private int rotationWait(int delay) {
            if (!hard) return delay;
            int percent = knucklesFightParent == null ? 110 : 105;
            return ((delay + 1) * 100 + percent / 2) / percent - 1;
        }

        private void rotate(int delay) {
            if (!hard) {
                angle = (angle + angleDelta) & 0xFF;
                return;
            }
            // Cover the original arc exactly in fewer steps so the next
            // link still meets its parent at the scripted angle.
            int total = (delay + 1) * angleDelta;
            int ticks = rotationWait(delay) + 1;
            int step = (childWaitTimer + 1) * total / ticks - childWaitTimer * total / ticks;
            angle = (angle + step) & 0xFF;
        }

        private void tickPanelWait() {
            if (childWaitTimer < 0) {
                return;
            }
            childWaitTimer--;
            if (childWaitTimer >= 0) {
                return;
            }
            PanelWaitCallback callback = waitCallback;
            waitCallback = PanelWaitCallback.NONE;
            switch (callback) {
                case START_ROTATE_IF_ARMED -> startRotateIfArmed();
                case AFTER_ROTATE_IF_ARMED -> afterRotateIfArmed();
                case AFTER_ROTATE_AND_WAIT -> afterRotateAndWait();
                case NONE -> {
                }
            }
        }

        private void startRotateIfArmed() {
            childRoutine = ROUTINE_ROTATE_IF_ARMED;
            childWaitTimer = rotationWait(PANEL_ROUTINE4_WAITS[index]);
            waitCallback = PanelWaitCallback.AFTER_ROTATE_IF_ARMED;
        }

        private void afterRotateIfArmed() {
            childWaitTimer = rotationWait(PANEL_ROUTINE8_WAITS[index]);
            waitCallback = PanelWaitCallback.AFTER_ROTATE_AND_WAIT;
            if (index != 0) {
                childRoutine = ROUTINE_SYNC_TO_PARENT;
                PanelState parent = linkedParent();
                parent.bit1 = true;
                angle = parent.angle;
            } else {
                childRoutine = ROUTINE_ROTATE_AND_WAIT;
            }
        }

        private void afterRotateAndWait() {
            bit1 = false;
            angleDelta = -angleDelta;
            startRotateIfArmed();
            if (index == 5) {
                childRoutine = ROUTINE_OUTER_PAUSE;
                childWaitTimer = hard ? (knucklesFightParent == null ? 50 : 55) : 0x3C;
                waitCallback = PanelWaitCallback.START_ROTATE_IF_ARMED;
                bit1 = true;
            }
            int[] table;
            if (secondRing) {
                table = angleDelta < 0 ? PANEL_ANGLE_B_REVERSE : PANEL_ANGLE_B;
            } else {
                table = angleDelta < 0 ? PANEL_ANGLE_A_REVERSE : PANEL_ANGLE_A;
            }
            angle = table[index];
        }

        private void moveCircular() {
            int shift = index == 5 ? 4 : 5;
            PanelAnchor anchor = resolvePanelAnchor();
            // MoveSprite_CircularSimple shifts the signed sine/cosine words as
            // 16.16 longs, then adds them to the parent's complete x_pos/y_pos
            // longs. Preserve each link's fractional remainder so it can carry
            // into later links in the chain.
            int xFixed = (anchor.x() << 16) | (anchor.xSub() & 0xFFFF);
            int yFixed = (anchor.y() << 16) | (anchor.ySub() & 0xFFFF);
            xFixed += TrigLookupTable.sinHex(angle) << (16 - shift);
            yFixed += TrigLookupTable.cosHex(angle) << (16 - shift);
            x = xFixed >> 16;
            y = yFixed >> 16;
            xSub = xFixed & 0xFFFF;
            ySub = yFixed & 0xFFFF;
        }

        private PanelAnchor resolvePanelAnchor() {
            if (index == 0) {
                return new PanelAnchor(getX(), getY(), motion.xSub, motion.ySub);
            }
            PanelState previous = linkedParent();
            return new PanelAnchor(previous.x, previous.y, previous.xSub, previous.ySub);
        }

        private PanelState linkedParent() {
            int previousIndex = (secondRing ? 1 + PANEL_FRAMES.length : 1) + index - 1;
            return panels.get(previousIndex);
        }

        private void detachAndPropagate() {
            if (detached || center) {
                return;
            }
            detached = true;
            detachedLifeTimer = DETACHED_PANEL_LIFETIME;
            xVel = PANEL_DETACH_X_VEL[index];
            yVel = PANEL_DETACH_Y_VEL[index];
            // ROM loc_728EA: bset #7,status on the $44-linked (next) panel.
            if (index + 1 < PANEL_FRAMES.length) {
                int nextIndex = (secondRing ? 1 + PANEL_FRAMES.length : 1) + index + 1;
                panels.get(nextIndex).markedForDetach = true;
            }
        }
    }

    private record PanelAnchor(int x, int y, int xSub, int ySub) {
    }
    /** Instagib: the next native hit becomes the defeating one; phases and defeat stay native. */
    @Override public void collapseToFinalHit() { if (hitCount > 1) hitCount = 1; }
}
