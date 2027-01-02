package com.openggf.game.sonic3k.objects;

import com.openggf.game.sonic3k.audio.S3kLevelMusicRestore;
import com.openggf.camera.NativeViewportFraming;
import com.openggf.level.objects.ObjectVisualFacing;
import com.openggf.game.PlayableEntity;
import com.openggf.game.rewind.RewindCapturedReference;
import com.openggf.game.sonic3k.S3kPaletteOwners;
import com.openggf.game.sonic3k.S3kPaletteWriteSupport;
import com.openggf.game.sonic3k.Sonic3kObjectArtKeys;
import com.openggf.game.sonic3k.audio.Sonic3kMusic;
import com.openggf.game.sonic3k.audio.Sonic3kSfx;
import com.openggf.game.sonic3k.constants.Sonic3kAnimationIds;
import com.openggf.game.sonic3k.events.Sonic3kHCZEvents;
import com.openggf.game.sonic3k.constants.Sonic3kConstants;
import com.openggf.game.sonic3k.constants.Sonic3kObjectIds;
import com.openggf.game.sonic3k.objects.bosses.S3kBossFlickerMove;
import com.openggf.graphics.GLCommand;
import com.openggf.level.Palette;
import com.openggf.level.objects.AbstractObjectInstance;
import com.openggf.level.objects.ObjectConstructionContext;
import com.openggf.level.objects.NativeSstSlotAccess;
import com.openggf.level.objects.ObjectLifetimeOps;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.ObjectPlayerParticipationPolicy;
import com.openggf.level.objects.ObjectPlayerQuery;
import com.openggf.level.objects.RomWorldPositionedObject;
import com.openggf.level.objects.SpawnCoordinateZeroScalarArgsRewindRecreatable;
import com.openggf.level.objects.SpawnRewindRecreatable;
import com.openggf.level.objects.SplashObjectInstance;
import com.openggf.level.objects.TouchActorContextPolicy;
import com.openggf.level.objects.TouchAttackBouncePolicy;
import com.openggf.level.objects.TouchCategoryDecodeMode;
import com.openggf.level.objects.TouchOverlapStopPolicy;
import com.openggf.level.objects.TouchResponseProvider;
import com.openggf.level.objects.TouchResponseProfile;
import com.openggf.level.objects.TouchResponseResult;
import com.openggf.level.objects.TouchShieldDeflectCapability;
import com.openggf.level.objects.boss.AbstractBossInstance;
import com.openggf.level.render.PatternSpriteRenderer;
import com.openggf.physics.ObjectTerrainUtils;
import com.openggf.physics.TerrainCheckResult;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.sprites.playable.ObjectControlState;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.logging.Logger;

import static com.openggf.game.mutators.LevelMutatorPolicyAccess.hardBosses;

/**
 * Hydrocity Act 1 miniboss (object 0x99).
 *
 * <p>The implementation keeps the encounter self-contained: ROM trigger bounds,
 * camera lock, PLC-loaded art, separate rocket and engine contacts, a drop/rise/dive attack
 * loop with orbiting rockets, the suction phase, custom palette flashing, and
 * a signpost-style defeat handoff.
 */
public class HczMinibossInstance extends AbstractBossInstance implements SpawnRewindRecreatable, ObjectVisualFacing.Source {
    @Override public ObjectVisualFacing.Basis nativeFacing() {
        // setFacingLeft writes this bit from storedHorizontalVelocity < 0; its polarity differs from the Eggman ship bosses.
        return (state.renderFlags & 1) != 0 ? ObjectVisualFacing.Basis.LEFT : ObjectVisualFacing.Basis.RIGHT;
    }

    private static final Logger LOG = Logger.getLogger(HczMinibossInstance.class.getName());

    private static final int ROUTINE_INIT = 0;
    private static final int ROUTINE_WAIT_TRIGGER = 2;
    private static final int ROUTINE_WAIT_FADE = 4;
    /**
     * Obj_HCZ_MinibossLoop routine 0 (HCZMinibossLoop_Init), the dispatch after
     * HCZMiniboss_StartFight. Ordered below {@link #ROUTINE_DESCEND}: the boss is
     * not drawn or touchable until that Init pass reaches Draw_And_Touch_Sprite.
     */
    private static final int ROUTINE_LOOP_INIT = 5;
    private static final int ROUTINE_DESCEND = 6;
    private static final int ROUTINE_WAIT = 8;
    private static final int ROUTINE_RISE = 10;
    private static final int ROUTINE_DIVE = 12;
    private static final int ROUTINE_STRAFE = 14;
    private static final int ROUTINE_ASCEND = 16;
    private static final int ROUTINE_PRE_VORTEX_DRIFT = 18;
    private static final int ROUTINE_VORTEX = 20;
    private static final int ROUTINE_COOLDOWN = 22;
    private static final int ROUTINE_SLOW_RISE = 24;
    private static final int ROUTINE_DEFEATED = 26;

    private static final int HIT_COUNT = 6;
    private static final int COLLISION_SIZE = 0x0F;
    private static final int CORE_COLLISION_FLAGS = COLLISION_SIZE;
    private static final int ENGINE_COLLISION_FLAGS = 0x92;
    private static final int ROCKET_COLLISION_FLAGS = 0x8B;
    /** shield_reaction bit 4 set by the exhaust and engine Init routines. */
    private static final int SHIELD_REACTION_FIRE = 1 << 4;
    private static final int INVULN_TIME = 0x20;
    private static final TouchResponseProfile SINGLE_REGION_TOUCH_PROFILE =
            TouchResponseProfile.standardEnemy();
    private static final TouchResponseProfile MULTI_REGION_TOUCH_PROFILE = new TouchResponseProfile(
            TouchCategoryDecodeMode.NORMAL,
            false,
            true,
            true,
            TouchShieldDeflectCapability.NONE,
            0,
            TouchAttackBouncePolicy.STANDARD_ENEMY_KILL,
            TouchActorContextPolicy.MAIN_FULL_SIDEKICK_HURT_ONLY,
            TouchOverlapStopPolicy.STOP_AFTER_FIRST_OVERLAP_FOR_MAIN_ONLY);

    private static final int TRIGGER_MIN_Y = 0x300;
    private static final int TRIGGER_MAX_Y = 0x400;
    private static final int TRIGGER_MIN_X = 0x3500;
    private static final int TRIGGER_MAX_X = 0x3700;
    private static final int ARENA_LOCK_X = 0x3680;
    private static final int ARENA_LOCK_Y = 0x638;
    private static final int FADE_OUT_TIME = 2 * 60;

    private static final int DESCEND_VEL = 0x100;
    private static final int DESCEND_TIME = 0xDF;
    private static final int WAIT_TIME = 60 - 1;
    private static final int RISE_VEL = -0x400;
    private static final int RISE_TIME = 0x37;
    private static final int DIVE_VEL = 0x400;
    private static final int DIVE_TIME = 0x47;
    private static final int STRAFE_TIME = 0x2F;
    private static final int VORTEX_TIME = 0x17F;
    private static final int COOLDOWN_TIME = 0x7F;
    private static final int REOPEN_TIME = 0x3F;

    private static final int ENGINE_OFFSET_Y = 0x24;
    private static final int ENGINE_FRAME = 0x15;
    private static final int WATER_EFFECT_OFFSET_Y = 0x148;
    private static final int WATER_EFFECT_BASE_FRAME = 0x16;
    private static final int WATER_EFFECT_ROUTINE_IDLE = 4;
    private static final int WATER_EFFECT_ROUTINE_WINDUP = 6;
    private static final int WATER_EFFECT_ROUTINE_PULL = 8;
    private static final int WATER_EFFECT_ROUTINE_COOLDOWN = 10;
    private static final int WATER_EFFECT_ROUTINE_DEFEATED = 12;
    private static final int WATER_EFFECT_CALLBACK_COMMAND = 0xF4;
    private static final int[] WATER_EFFECT_WINDUP_SCRIPT = {
            0x16, 7, 0x17, 7, 0x18, 7,
            0x16, 6, 0x17, 6, 0x18, 6,
            0x16, 5, 0x17, 5, 0x18, 5,
            0x16, 4, 0x17, 4, 0x18, 4,
            0x16, 3, 0x17, 3, 0x18, 3,
            0x16, 2, 0x17, 2, 0x18, 2,
            WATER_EFFECT_CALLBACK_COMMAND
    };
    // byte_6AE16: decelerate the water animation instead of snapping to idle.
    private static final int[] WATER_EFFECT_COOLDOWN_SCRIPT = {
            0x16, 2, 0x17, 2, 0x18, 2,
            0x16, 3, 0x17, 3, 0x18, 3,
            0x16, 4, 0x17, 4, 0x18, 4,
            0x16, 5, 0x17, 5, 0x18, 5,
            0x16, 6, 0x17, 6, 0x18, 6,
            0x16, 7, 0x17, 7, 0x18, 7,
            WATER_EFFECT_CALLBACK_COMMAND
    };
    private static final int[] WATER_EFFECT_PULL_SCRIPT = {1, 0x16, 0x17, 0x18, 0xFC};
    private static final int FLOOR_CHECK_RADIUS = 0x28;
    private static final int ROCKET_PHASE_STEP = 4;
    private static final int VORTEX_PHASE_STEP = 2;
    private static final int VORTEX_PULL_X = 2;
    private static final int VORTEX_PULL_Y = 1;
    private static final int PRE_VORTEX_DRIFT_VEL = 0x180;
    private static final int PRE_VORTEX_DRIFT_GRAVITY = 0x20;
    private static final int SLOW_RISE_VEL = -0x20;
    private static final int VORTEX_APPROACH_Y = 0x108;
    private static final int CONTINUOUS_SFX_INTERVAL = 16;
    /**
     * loc_6ACA6 (sonic3k.asm:140659-140664) ends in BossDefeated_StopTimer
     * (sonic3k.asm:180905-180918), which loads the $3F wait in $2E.
     */
    private static final int BOSS_DEFEATED_WAIT = 0x3F;


    private static final int[][] ATTACK_PATTERNS = {
            {0x40, 1},
            {0x100, 1},
            {0x40, 0},
            {0x40, 1},
            {0x100, 0},
            {0x100, 1},
            {0x40, 0},
            {0x100, 0}
    };

    private static final int[] ROCKET_FRAMES = {
            0x01, 0x02, 0x03, 0x04,
            0x05, 0x06, 0x07, 0x08,
            0x09, 0x0A, 0x0B, 0x1A,
            0x1A, 0x1A, 0x0C, 0x0D
    };

    private static final int[] ENGINE_FRAMES = {
            0x0E, 0x0F, 0x10, 0x11,
            0x12, 0x11, 0x10, 0x0F,
            0x0E, 0x1A, 0x1A, 0x1A,
            0x0E, 0x0E, 0x1A, 0x1A
    };

    private static final int[] ENGINE_CHILD_OFFSETS = {
            3, 3,
            0, 0,
            6, 6,
            0x0C, 0x0C,
            0x12, 0x12,
            0x0C, 0x0C,
            8, 8,
            0, 0,
            3, 3,
            0, 0,
            0, 0,
            0, 0,
            -6, -6,
            -0x0A, -0x0A,
            0, 0,
            0, 0
    };

    private static final int[] ENGINE_CHILD_PRIORITIES = {
            0x280, 0x200, 0x200, 0x200,
            0x200, 0x180, 0x180, 0x180,
            0x180, 0x180, 0x180, 0x280,
            0x280, 0x280, 0x280, 0x280
    };

    /**
     * HCZMiniboss_RocketTwistLookup: 128-entry signed byte table used by sub_489BA.
     * For phase 0x00-0x7F, index directly. For 0x80-0xFF, mirror: index = 0xFF - phase.
     * The same table is used for BOTH X and Y offsets (not sin/cos).
     */
    private static final byte[] ROCKET_TWIST_LOOKUP = {
            0x18, 0x18, 0x18, 0x18, 0x18, 0x18, 0x18, 0x18, 0x18, 0x17, 0x17, 0x17, 0x17, 0x17, 0x17, 0x16,
            0x16, 0x16, 0x16, 0x15, 0x15, 0x15, 0x15, 0x14, 0x14, 0x14, 0x13, 0x13, 0x13, 0x12, 0x12, 0x11,
            0x11, 0x11, 0x10, 0x10, 0x0F, 0x0F, 0x0E, 0x0E, 0x0D, 0x0D, 0x0C, 0x0C, 0x0B, 0x0B, 0x0A, 0x0A,
            0x09, 0x09, 0x08, 0x08, 0x07, 0x06, 0x06, 0x05, 0x05, 0x04, 0x04, 0x03, 0x02, 0x02, 0x01, 0x01,
            0x00, -0x01, -0x01, -0x02, -0x02, -0x03, -0x04, -0x04, -0x05, -0x05, -0x06, -0x06, -0x07, -0x08, -0x08, -0x09,
            -0x09, -0x0A, -0x0A, -0x0B, -0x0B, -0x0C, -0x0C, -0x0D, -0x0D, -0x0E, -0x0E, -0x0F, -0x0F, -0x10, -0x10, -0x11,
            -0x11, -0x11, -0x12, -0x12, -0x13, -0x13, -0x13, -0x14, -0x14, -0x14, -0x15, -0x15, -0x15, -0x15, -0x16, -0x16,
            -0x16, -0x16, -0x17, -0x17, -0x17, -0x17, -0x17, -0x17, -0x18, -0x18, -0x18, -0x18, -0x18, -0x18, -0x18, -0x18
    };

    private static final int[] FLASH_INDICES = {4, 7, 9, 10, 11, 13, 14};
    private static final int[] FLASH_DARK = {0x0004, 0x0000, 0x000C, 0x0008, 0x0020, 0x0826, 0x0624};
    private static final int[] FLASH_BRIGHT = {0x0AAA, 0x0AAA, 0x0888, 0x0AAA, 0x0EEE, 0x0888, 0x0AAA};

    /**
     * Obj_HCZ_MinibossLoop {@code $38} bits read by its parts. Bit 3 releases and
     * recalls the rockets (HCZMiniboss_Rockets_WaitForParentActive / _CheckParentInactive,
     * sonic3k.asm:139658-139676,139746-139750); bit 6 hides the engine
     * (HCZMiniboss_RocketTouch_DrawOrDelete, sonic3k.asm:139792-139804).
     */
    static final int FLAG38_ROCKETS_ACTIVE = 1 << 3;
    static final int FLAG38_BODY_CLOSED = 1 << 6;
    private static final int FLAG38_OFFSET = 0x38;

    /** Child1_HCZMiniboss_RocketsEngine signed byte offsets (sonic3k.asm:140715-140726). */
    private static final int[] ROCKET_CHILD_OFFSETS = {0x18, 0x18, -0x18, -0x18, -0x18, 0x18, 0x18, -0x18};
    private static final int ENGINE_CHILD_SUBTYPE = 8;

    private int anchorY;
    private int waterLevelY;
    private int waitTimer = -1;
    private WaitCallback waitCallback = WaitCallback.NONE;
    private int ascendTargetY;
    private AscendCallback ascendCallback = AscendCallback.NONE;
    private int attackPatternIndex;
    private int storedHorizontalVelocity;
    private int passCounter;
    private boolean arenaYLocked;
    private boolean arenaXLocked;
    private boolean customFlashDirty;
    private boolean vortexActive;
    private boolean defeatRenderComplete;
    private boolean crossedWaterThisPass;
    private boolean waterPaletteLoaded;
    @RewindCapturedReference(reason = "The miniboss signals its own water column at the sign handoff.")
    private WaterColumn waterColumn;
    private int waterEffectRoutine;
    private int waterEffectFrame;
    private int waterEffectAnimFrame;
    private int waterEffectAnimTimer;
    private boolean waterEffectCooldownEntry;
    private boolean vortexTrackedP1;
    private boolean vortexTrackedP2;
    private int defeatHandoffTimer;
    private boolean defeatHandoffStarted;
    /**
     * Consumes the dispatch that installed the defeat handler.
     *
     * <p>{@code Obj_HCZ_MinibossLoop} reads {@code routine(a0)} at its head, {@code jsr}s the
     * selected arm and only then {@code bsr.w sub_6AC48}
     * (docs/skdisasm/sonic3k.asm:139361-139367); when {@code collision_property} has reached
     * zero, {@code loc_6ACA6} installs {@code Wait_FadeToLevelMusic} into {@code (a0)}
     * (:140659-140664). The dispatcher has already called this slot's handler for the frame,
     * so that wait's first decrement belongs to the next object pass and the killing frame
     * ends at {@code $3F}.
     */
    private boolean pendingDefeatDispatch;
    private int lastVIntRunCount;
    private int lastHitFrame = -1;
    private int lastHitRoutine = -1;
    private int lastHitWaitTimer = -1;
    private int lastHitWaterEffectRoutine = -1;
    private String lastHitSource = "none";
    private List<VortexBubbleChild> vortexBubbles;
    /** Players whose full-control state was acquired by this boss's vortex. */
    private final Map<PlayableEntity, Boolean> vortexControlledPlayers = new IdentityHashMap<>();

    private enum WaitCallback {
        NONE,
        START_FIGHT,
        FINISH_DESCENT,
        START_RISE,
        FINISH_RISE,
        SELECT_ATTACK_PATTERN,
        FINISH_STRAFE,
        START_VORTEX_WINDUP,
        BEGIN_VORTEX_SEQUENCE,
        END_VORTEX,
        START_POST_VORTEX_PAUSE,
        START_SLOW_RISE_FROM_VORTEX,
        START_ASCEND_TO_ANCHOR,
        RESUME_MARKED_DIVE
    }

    private enum AscendCallback {
        NONE,
        START_PRE_VORTEX_DRIFT,
        START_DIVE,
        SELECT_ATTACK_PATTERN
    }

    private boolean counterCadence;
    private boolean hard;
    private boolean reverseNextDive;
    private boolean brakeAtWater;

    public HczMinibossInstance(ObjectSpawn spawn) {
        this(spawn, false);
    }

    /** Internal finite encounter preset; the stock factory remains unchanged. */
    public HczMinibossInstance(ObjectSpawn spawn, boolean counterCadence) {
        super(spawn, "HCZMiniboss");
        this.counterCadence = counterCadence;
    }

    @Override
    protected void initializeBossState() {
        anchorY = spawn.y();
        waterLevelY = anchorY + 0x100;
        state.routine = ROUTINE_INIT;
        state.hitCount = HIT_COUNT;
        state.renderFlags = 0;
        attackPatternIndex = 0;
        storedHorizontalVelocity = 0;
        passCounter = 0;
        setCustomFlag(FLAG38_OFFSET, 0);
        waitTimer = -1;
        waitCallback = WaitCallback.NONE;
        ascendTargetY = anchorY;
        ascendCallback = AscendCallback.NONE;
        arenaYLocked = false;
        arenaXLocked = false;
        customFlashDirty = false;
        vortexActive = false;
        defeatRenderComplete = false;
        crossedWaterThisPass = false;
        waterPaletteLoaded = false;
        waterEffectRoutine = WATER_EFFECT_ROUTINE_IDLE;
        waterEffectFrame = WATER_EFFECT_BASE_FRAME;
        waterEffectAnimFrame = 0;
        waterEffectAnimTimer = 0;
        defeatHandoffTimer = -1;
        defeatHandoffStarted = false;
        pendingDefeatDispatch = false;
        lastHitFrame = -1;
        lastHitRoutine = -1;
        lastHitWaitTimer = -1;
        lastHitWaterEffectRoutine = -1;
        lastHitSource = "none";
        vortexBubbles = new ArrayList<>();
    }

    @Override
    protected int getInitialHitCount() {
        return HIT_COUNT;
    }

    @Override
    protected void onHitTaken(int remainingHits) {
        customFlashDirty = true;
        reverseNextDive = hard && remainingHits == 1;
    }

    @Override
    protected int getCollisionSizeIndex() {
        return COLLISION_SIZE;
    }

    @Override
    protected boolean usesDefeatSequencer() {
        return false;
    }

    @Override
    protected int getInvulnerabilityDuration() {
        return INVULN_TIME;
    }

    @Override
    protected int getPaletteLineForFlash() {
        return -1;
    }

    @Override
    public int getCollisionFlags() {
        return getCoreCollisionFlags();
    }

    @Override
    public TouchResponseProvider.TouchRegion[] getMultiTouchRegions() {
        if (!isFightVisible() || state.defeated) {
            return null;
        }

        // The engine is its own Obj_HCZMiniboss_Engine SST and touch-list entry,
        // after the four rockets (sonic3k.asm:140715-140726,139807-139817).
        int coreFlags = getCoreCollisionFlags();
        return coreFlags != 0
                ? new TouchResponseProvider.TouchRegion[] {
                        new TouchResponseProvider.TouchRegion(state.x, state.y, coreFlags)}
                : new TouchResponseProvider.TouchRegion[0];
    }

    @Override
    public TouchResponseProfile getTouchResponseProfile() {
        return getTouchResponseProfile(getMultiTouchRegions() != null);
    }

    @Override
    public TouchResponseProfile getTouchResponseProfile(boolean multiRegionSource) {
        return multiRegionSource ? MULTI_REGION_TOUCH_PROFILE : SINGLE_REGION_TOUCH_PROFILE;
    }

    @Override
    public void onPlayerAttack(PlayableEntity playerEntity, TouchResponseResult result) {
        if (getCoreCollisionFlags() == 0 || state.invulnerable || state.defeated) {
            return;
        }

        state.hitCount--;
        lastHitFrame = services().objectManager() != null ? services().objectManager().getFrameCounter() : -1;
        lastHitRoutine = state.routine;
        lastHitWaitTimer = waitTimer;
        lastHitWaterEffectRoutine = waterEffectRoutine;
        lastHitSource = describeHitSource(playerEntity, result);
        state.invulnerabilityTimer = INVULN_TIME;
        state.invulnerable = true;
        paletteFlasher.startFlash();
        services().playSfx(Sonic3kSfx.BOSS_HIT.id);
        customFlashDirty = true;
        onHitTaken(state.hitCount);

        if (state.hitCount <= 0) {
            state.hitCount = 0;
            state.defeated = true;
            services().gameState().addScore(1000);
            beginDefeat();
        }
    }

    @Override
    protected void onDefeatStarted() {
        state.routine = ROUTINE_DEFEATED;
        state.xVel = 0;
        state.yVel = 0;
        waitTimer = -1;
        waitCallback = WaitCallback.NONE;
        vortexActive = false;
        waterEffectRoutine = WATER_EFFECT_ROUTINE_DEFEATED;
        waterEffectAnimFrame = 0;
        waterEffectAnimTimer = 0;
        // Obj_HCZ_MinibossLoop (sonic3k.asm:139361-139367) checks for defeat after
        // the routine. The first Wait_FadeToLevelMusic decrement comes on the
        // following pass (sonic3k.asm:179747-179759). The explosion child runs
        // independently of the handoff at loc_6A22A (sonic3k.asm:139588-139597).
        defeatHandoffTimer = BOSS_DEFEATED_WAIT;
        defeatHandoffStarted = false;
        pendingDefeatDispatch = true;
        state.invulnerable = false;
        state.invulnerabilityTimer = 0;
        loadBossPalette();
    }

    @Override
    protected void updateBossLogic(int vIntRunCount, PlayableEntity playerEntity) {
        AbstractPlayableSprite player = playerEntity instanceof AbstractPlayableSprite aps ? aps : null;
        lastVIntRunCount = vIntRunCount;
        updateWaterLevel();

        switch (state.routine) {
            case ROUTINE_INIT -> updateInit();
            case ROUTINE_WAIT_TRIGGER -> updateWaitTrigger();
            case ROUTINE_LOOP_INIT -> updateLoopInit();
            case ROUTINE_WAIT_FADE, ROUTINE_WAIT -> updateWaitOnly();
            case ROUTINE_COOLDOWN -> updateCooldown(player);
            case ROUTINE_DESCEND, ROUTINE_RISE -> updateMoveAndWait();
            case ROUTINE_DIVE -> updateDive();
            case ROUTINE_STRAFE -> updateStrafe();
            case ROUTINE_ASCEND -> updateAscend();
            case ROUTINE_PRE_VORTEX_DRIFT -> updatePreVortexDrift();
            case ROUTINE_VORTEX -> updateVortex(player);
            case ROUTINE_SLOW_RISE -> updateSlowRise();
            case ROUTINE_DEFEATED -> {
                if (pendingDefeatDispatch) {
                    beginDefeatWait();
                } else {
                    updateDefeated();
                    if (isDestroyed()) {
                        return;
                    }
                }
            }
            default -> {
            }
        }

        ensureWaterEffectPalette();
        updateWaterEffect();
        vortexBubbles.removeIf(AbstractObjectInstance::isDestroyed);
        updateCustomFlash();
        updateDynamicSpawn(state.x, state.y);
    }

    private void updateInit() {
        if (!isCameraInTriggerWindow()) {
            return;
        }
        hard = hardBosses(services());
        if (hard && state.hitCount == HIT_COUNT) state.hitCount = 8;
        state.routine = ROUTINE_WAIT_TRIGGER;
        NativeViewportFraming.approachArena(services().camera(), ARENA_LOCK_X, ARENA_LOCK_X);
        services().camera().setMinY((short) TRIGGER_MIN_Y);
        // Obj_HCZMiniboss (sonic3k.asm:139294-139304) creates one water child via
        // ChildObjDat_6AD6E (sonic3k.asm:140727-140730) and CreateChild1_Normal (sonic3k.asm:177015-177022).
        // loc_6A542 (sonic3k.asm:139865-139870) positions the column on its first dispatch.
        var column = spawnChild(() -> new WaterColumn(new ObjectSpawn(
                getWaterEffectX(), getWaterEffectY(), spawn.objectId(), 0, 0, false, getWaterEffectY())));
        if (column.getSlotIndex() >= 0 && !column.isDestroyed()) {
            waterColumn = column;
        }
    }

    private void updateWaitTrigger() {
        var camera = services().camera();
        int cameraX = NativeViewportFraming.nativeX(camera);
        int cameraY = camera.getY();
        // loc_69EDA only installs the vertical lock once; later X-lock waits retain it.
        if (!arenaYLocked && cameraY >= ARENA_LOCK_Y) {
            camera.setMinY((short) ARENA_LOCK_Y);
            camera.setMaxY((short) ARENA_LOCK_Y);
            arenaYLocked = true;
        }

        // HCZMiniboss_CheckHorizontalCameraLock (sonic3k.asm:139321-139333).
        if (!arenaXLocked) {
            camera.setMinX((short) cameraX);
            if (cameraX >= ARENA_LOCK_X) {
                camera.setMinX((short) ARENA_LOCK_X);
                camera.setMaxX((short) ARENA_LOCK_X);
                arenaXLocked = true;
            }
        }

        if (!arenaXLocked || !arenaYLocked) {
            return;
        }

        state.routine = ROUTINE_WAIT_FADE;
        // HCZMiniboss_StartIntroFade sets bit 3 before the loop exists (sonic3k.asm:139338-139348).
        setFlag38(FLAG38_ROCKETS_ACTIVE, true);
        services().fadeOutMusic();
        loadBossPalette();
        setWait(FADE_OUT_TIME, WaitCallback.START_FIGHT);
    }

    /**
     * HCZMiniboss_StartFight installs Obj_HCZ_MinibossLoop and starts the boss
     * music. The loop starts on the next dispatch (sonic3k.asm:139351-139367).
     */
    private void startFight() {
        services().gameState().setCurrentBossId(0x99);
        S3kLevelMusicRestore.playCurrent(services(), Sonic3kMusic.MINIBOSS_S3.id);
        state.routine = ROUTINE_LOOP_INIT;
    }

    /**
     * HCZMinibossLoop_Init: attributes, bit 3, y_vel=$100, $2E=$DF and the rockets/engine
     * children, without MoveSprite2; the first descent move is the following
     * dispatch (sonic3k.asm:139384-139394).
     */
    private void updateLoopInit() {
        setFlag38(FLAG38_ROCKETS_ACTIVE, true);
        state.routine = ROUTINE_DESCEND;
        state.yVel = DESCEND_VEL;
        crossedWaterThisPass = false;
        setWait(DESCEND_TIME, WaitCallback.FINISH_DESCENT);
        createRocketsAndEngine();
    }

    /**
     * CreateChild1_Normal with Child1_HCZMiniboss_RocketsEngine: four
     * Obj_HCZMiniboss_Rockets then Obj_HCZMiniboss_Engine, each from
     * AllocateObjectAfterCurrent. The first failed allocation ends the list
     * (sonic3k.asm:177015-177044,140715-140726). Each rocket allocates its own
     * HCZMiniboss_RocketTouch child on its first dispatch.
     */
    private void createRocketsAndEngine() {
        int parentSlot = getSlotIndex();
        for (int subtype = 0; subtype < ROCKET_CHILD_OFFSETS.length; subtype += 2) {
            int rocketSubtype = subtype;
            int x = state.x + ROCKET_CHILD_OFFSETS[subtype];
            int y = state.y + ROCKET_CHILD_OFFSETS[subtype + 1];
            if (!allocated(spawnChild(() -> new RocketChild(parentSlot, rocketSubtype, x, y)))) {
                return;
            }
        }
        spawnChild(() -> new EngineChild(parentSlot, state.x, state.y + ENGINE_OFFSET_Y));
    }

    private static boolean allocated(AbstractObjectInstance child) {
        return child != null && child.getSlotIndex() >= 0 && !child.isDestroyed();
    }

    private void setFlag38(int bit, boolean set) {
        int flags = getCustomFlag(FLAG38_OFFSET);
        setCustomFlag(FLAG38_OFFSET, set ? flags | bit : flags & ~bit);
    }

    private boolean bodyClosed() {
        return (getCustomFlag(FLAG38_OFFSET) & FLAG38_BODY_CLOSED) != 0;
    }

    private void finishDescent() {
        state.routine = ROUTINE_WAIT;
        state.yVel = 0;
        setWait(WAIT_TIME, WaitCallback.START_RISE);
    }

    private void startRise() {
        state.routine = ROUTINE_RISE;
        state.yVel = RISE_VEL;
        setWait(RISE_TIME, WaitCallback.FINISH_RISE);
    }

    private void finishRise() {
        state.routine = ROUTINE_WAIT;
        state.yVel = 0;
        setWait(hard ? 51 : WAIT_TIME, WaitCallback.SELECT_ATTACK_PATTERN);
    }

    /**
     * sub_48916: Reads next attack pattern entry, positions boss, stores direction and pass count.
     * Called once per attack cycle (before the first dive of the cycle).
     */
    private void selectAttackPattern() {
        int[] pattern = ATTACK_PATTERNS[attackPatternIndex];
        attackPatternIndex = (attackPatternIndex + 1) % ATTACK_PATTERNS.length;

        int xOffset = pattern[0];
        // sub_48916 selects one finite native pass budget per attack cycle.
        // The remix adds one readable ascent/dive only after damage; it never
        // reselects the pattern while a cycle is in progress.
        passCounter = pattern[1] + (counterCadence && state.hitCount <= 3 ? 1 : 0);
        storedHorizontalVelocity = (xOffset < 0xA0) ? 0x400 : -0x400;
        int targetX = NativeViewportFraming.nativeX(services().camera()) + xOffset;
        setBossPosition(targetX, state.y);
        setFacingLeft(storedHorizontalVelocity < 0);

        startDive();
    }

    /**
     * loc_47E96: Start a dive. The timer/callback set here ($47 / loc_47EE8) are only
     * used as a dead fallback — ObjHitFloor_DoRoutine fires the callback directly
     * when the floor is hit, bypassing Obj_Wait entirely.
     */
    private void startDive() {
        if (reverseNextDive) {
            // Change banks only at the hidden upper anchor. A single return
            // strafe now leads into the ordinary surfacing arc. Recall all
            // four rockets early, letting the existing rearm angles retire
            // their exhaust before the marked dive reaches the player.
            reverseNextDive = false;
            brakeAtWater = true;
            passCounter = 0;
            storedHorizontalVelocity = -storedHorizontalVelocity;
            int bank = storedHorizontalVelocity < 0 ? 0x100 : 0x40;
            setBossPosition(NativeViewportFraming.nativeX(services().camera()) + bank, state.y);
            setFacingLeft(storedHorizontalVelocity < 0);
            setFlag38(FLAG38_ROCKETS_ACTIVE, false);
        }
        state.routine = ROUTINE_DIVE;
        state.xVel = 0;
        state.yVel = hard ? 0x466 : DIVE_VEL;
        // HCZMinibossLoop_StartRollDive: bset #6,$38(a0) (sonic3k.asm:139432-139441).
        setFlag38(FLAG38_BODY_CLOSED, true);
        crossedWaterThisPass = false;
        services().playSfx(Sonic3kSfx.ROLL.id);
    }

    /**
     * loc_47EE8: Called directly by ObjHitFloor_DoRoutine when the floor is hit during
     * the dive — NOT via timer. Starts horizontal strafe movement immediately.
     * Uses stored velocity then negates it for the next pass.
     */
    private void startStrafe() {
        state.routine = ROUTINE_STRAFE;
        state.xVel = storedHorizontalVelocity;
        storedHorizontalVelocity = -storedHorizontalVelocity;
        state.yVel = 0;
        crossedWaterThisPass = false;
        setWait(STRAFE_TIME, WaitCallback.FINISH_STRAFE);
    }

    /**
     * loc_47F28: After strafe completes, decrement pass counter.
     * If passes remain (>=0), ascend to anchor and dive again (routine $E).
     * If exhausted (<0), ascend to vortex position (routine $10).
     */
    private void finishStrafe() {
        state.xVel = 0;
        state.yVel = RISE_VEL;
        passCounter--;
        if (passCounter < 0) {
            startAscend(anchorY + VORTEX_APPROACH_Y, AscendCallback.START_PRE_VORTEX_DRIFT);
        } else {
            startAscend(anchorY, AscendCallback.START_DIVE);
        }
    }

    /**
     * loc_47F7A: Pre-vortex drift. Snaps Y to target (anchor + $108),
     * drifts horizontally based on $40(a0) sign. Does NOT set y_vel —
     * the ascend velocity (-$400) carries over, and gravity in
     * updatePreVortexDrift decelerates it into a parabolic arc.
     */
    private void startPreVortexDrift() {
        state.routine = ROUTINE_PRE_VORTEX_DRIFT;
        setBossPosition(state.x, anchorY + VORTEX_APPROACH_Y);
        crossedWaterThisPass = false;
        int driftVel = PRE_VORTEX_DRIFT_VEL;
        if (storedHorizontalVelocity < 0) {
            driftVel = -driftVel;
        }
        state.xVel = driftVel;
        setWait(REOPEN_TIME, WaitCallback.START_VORTEX_WINDUP);
    }

    /**
     * loc_47FBC: Vortex windup. bclr #3,$38(a0) closes the boss —
     * rockets detect this and return to home position, losing collision.
     */
    private void startVortexWindup() {
        state.routine = ROUTINE_WAIT;
        state.xVel = 0;
        state.yVel = 0;
        // HCZMinibossLoop_StartDoorCloseWait: bclr #3,$38(a0) (sonic3k.asm:139530-139538).
        setFlag38(FLAG38_ROCKETS_ACTIVE, false);
        services().playSfx(Sonic3kSfx.DOOR_CLOSE.id);
        setWait(hard ? 0x8F : 0x9F, WaitCallback.BEGIN_VORTEX_SEQUENCE);
    }

    private void beginVortexSequence() {
        state.routine = ROUTINE_VORTEX;
        state.xVel = 0;
        state.yVel = 0;
        vortexActive = true;
        crossedWaterThisPass = true;
        setWait(VORTEX_TIME, WaitCallback.END_VORTEX);
        if (!isWaterEffectVisible()) {
            return;
        }
        waterEffectRoutine = WATER_EFFECT_ROUTINE_WINDUP;
        waterEffectAnimFrame = 0;
        waterEffectAnimTimer = 1;
        waterEffectFrame = WATER_EFFECT_BASE_FRAME;
        // loc_6A57C (sonic3k.asm:139888-139898) starts the fan and bubbles in the water child.
        services().playSfx(Sonic3kSfx.FAN_BIG.id);
        spawnVortexBubbleBatch();
    }

    private void endVortex() {
        vortexActive = false;
        waterEffectRoutine = WATER_EFFECT_ROUTINE_COOLDOWN;
        // loc_6A5FA retains the current animation cursor/timer for its first step.
        waterEffectCooldownEntry = true;
        for (VortexBubbleChild bubble : vortexBubbles) {
            bubble.signalVortexEnd();
        }
        // This pass already ran the water effect's pull; on the same pass it
        // sees $38 bit 2 clear and releases via loc_6A5FA -> loc_6A986/sub_6A996
        // (sonic3k.asm:139925-139930). Keep $42/$44 for the later
        // loc_6A636 deletion release even if the players land in the meantime.
        releaseTrackedVortexPlayers();
        state.routine = ROUTINE_COOLDOWN;
        setWait(hard ? 0x6F : COOLDOWN_TIME, WaitCallback.START_POST_VORTEX_PAUSE);
    }

    private void releaseVortexPlayers() {
        for (PlayableEntity entity : List.copyOf(vortexControlledPlayers.keySet())) {
            releaseVortexPlayer(entity);
        }
        vortexControlledPlayers.clear();
        vortexTrackedP1 = false;
        vortexTrackedP2 = false;
    }

    /**
     * loc_48010: Post-vortex reopen. bset #3,$38(a0) reopens the boss —
     * rockets detect this and begin spin-up sequence, regaining collision.
     */
    private void startPostVortexPause() {
        state.routine = ROUTINE_WAIT;
        state.xVel = 0;
        state.yVel = 0;
        // HCZMinibossLoop_StartFlag3Wait: bset #3,$38(a0) (sonic3k.asm:139555-139560).
        setFlag38(FLAG38_ROCKETS_ACTIVE, true);
        setWait(REOPEN_TIME, WaitCallback.START_SLOW_RISE_FROM_VORTEX);
    }

    private void startSlowRiseFromVortex() {
        state.routine = ROUTINE_SLOW_RISE;
        state.xVel = 0;
        state.yVel = SLOW_RISE_VEL;
        setWait(0x7F, WaitCallback.START_ASCEND_TO_ANCHOR);
    }

    /**
     * loc_4804A: Final ascend to anchor after vortex. Clears closed body, plays sfx.
     */
    private void startAscendToAnchor() {
        // HCZMinibossLoop_StartExitRise: bclr #6,$38(a0) (sonic3k.asm:139571-139577).
        setFlag38(FLAG38_BODY_CLOSED, false);
        services().playSfx(Sonic3kSfx.LAVA_BALL.id);
        startAscend(anchorY, AscendCallback.SELECT_ATTACK_PATTERN);
    }

    private void startAscend(int targetY, AscendCallback callback) {
        state.routine = ROUTINE_ASCEND;
        state.xVel = 0;
        state.yVel = RISE_VEL;
        ascendTargetY = targetY;
        ascendCallback = callback;
    }

    private void updateWaitOnly() {
        tickWait();
    }

    private void updateMoveAndWait() {
        int previousY = state.y;
        state.applyVelocity();
        updateWaterCrossing(previousY, state.y);
        tickWait();
    }

    /**
     * Routine $A (loc_47EC6): Dive — water check, MoveSprite2, ObjHitFloor_DoRoutine.
     * ObjHitFloor_DoRoutine fires the callback ($34 = loc_47EE8 = startStrafe) directly
     * when floor is hit. No Obj_Wait, no timer ticking during the dive.
     */
    private void updateDive() {
        if (brakeAtWater && state.y >= ARENA_LOCK_Y + 32) {
            brakeAtWater = false;
            state.routine = ROUTINE_WAIT;
            state.yVel = 0;
            services().playSfx(Sonic3kSfx.ALARM.id);
            setWait(27, WaitCallback.RESUME_MARKED_DIVE);
            return;
        }
        if (!crossedWaterThisPass) {
            if (state.y >= waterLevelY) {
                triggerWaterSplash();
            }
        }
        state.applyVelocity();
        TerrainCheckResult floor = ObjectTerrainUtils.checkFloorDist(state.x, state.y, FLOOR_CHECK_RADIUS);
        if (floor.hasCollision()) {
            setBossPosition(state.x, state.y + floor.distance());
            startStrafe();
        }
    }

    private void updateStrafe() {
        state.applyVelocity();
        followFloorCurve();
        tickWait();
    }

    /**
     * Shared ascend handler for routines $E and $10.
     * Does NOT snap Y or clear velocity — matches the disasm where loc_47F48
     * jumps straight to loc_47E96 with current y_pos when y <= target.
     * Callbacks that need snapping (e.g. pre-vortex drift) do it themselves.
     */
    private void updateAscend() {
        checkWaterSplashDuringAscent();
        int previousY = state.y;
        state.applyVelocity();
        updateWaterCrossing(previousY, state.y);
        if (state.y > ascendTargetY) {
            return;
        }
        runAscendCallback();
    }

    private void updateVortex(AbstractPlayableSprite player) {
        if (waterEffectRoutine == WATER_EFFECT_ROUTINE_PULL
                && (lastVIntRunCount & (CONTINUOUS_SFX_INTERVAL - 1)) == 0
                && isOnScreen()) {
            services().playSfx(Sonic3kSfx.BOSS_ROTATE.id);
        }
        // loc_6A5BC installs water-effect routine 8 at the end of a pass;
        // loc_6A5D8 runs sub_6A9B8 on routine 8's first pass, so the pull
        // starts on the next dispatch (sonic3k.asm:139846-139858).
        if (waterEffectRoutine == WATER_EFFECT_ROUTINE_PULL) {
            applyVortexPull(player);
        }
        tickWait();
    }

    private void updateCooldown(AbstractPlayableSprite player) {
        updateWaitOnly();
    }

    private void updatePreVortexDrift() {
        state.yVel += PRE_VORTEX_DRIFT_GRAVITY;
        state.applyVelocity();
        tickWait();
    }

    private void updateSlowRise() {
        int previousY = state.y;
        state.applyVelocity();
        updateWaterCrossing(previousY, state.y);
        tickWait();
    }

    private void beginDefeatWait() {
        pendingDefeatDispatch = false;
        // loc_6ACA6 (sonic3k.asm:140659-140664) starts the real explosion SST
        // after this parent. It keeps running after the parent changes routines.
        spawnAfterCurrentSibling(() -> new DefeatExplosion(state.x, state.y));
        stopLevelTimerOnBossDefeat();
    }

    private void updateDefeated() {
        if (--defeatHandoffTimer >= 0) {
            return;
        }
        // loc_85674 (sonic3k.asm:179747-179766) allocates music before its
        // tail-call into loc_6A22A (139588-139610).
        int levelMusicId = services().getCurrentLevelMusicId();
        spawnFreeChild(() -> SongFadeTransitionInstance.createNativeLevelMusicFade(levelMusicId));
        services().waterSystem().setDynamicWaterLocked(
                services().featureZoneId(), services().featureActId(), true);
        defeatHandoffStarted = true;
        defeatRenderComplete = true;
        var retainedHeader = S3kChildDrawParentHeader.fromBoss(this);
        int slot = ObjectLifetimeOps.detachSlotForTransfer(this);
        ObjectLifetimeOps.deleteNoRespawn(this);
        var flow = ObjectConstructionContext.construct(services(),
                () -> new HczMinibossEndSignControl(state.x, services().currentAct(), retainedHeader));
        ObjectLifetimeOps.addReplacementAtTransferredSlot(services().objectManager(), flow, slot);
        flow.beginNativeReplacement(slot);
        flow.allocatePostResultsControl();

        // Obj_EndSignControl sets parent bit 4. Later slots run loc_6A636
        // and Child_Draw_Sprite2 only after the helper's allocation.
        if (waterColumn != null) {
            waterColumn.signHandoff = true;
            waterColumn = null;
        }
        releaseTrackedVortexPlayersOnWaterEffectDelete();
        deleteVortexBubbles();
    }

    /** The column draws and pulls through the boss, but outlives its slot replacement. */
    static final class WaterColumn extends AbstractObjectInstance
            implements SpawnRewindRecreatable, ObjectVisualFacing.NonDirectional {
        private boolean signHandoff;
        private boolean deletePending;

        private WaterColumn(ObjectSpawn spawn) {
            super(spawn, "HCZMinibossWater");
        }

        @Override public boolean isPersistent() { return true; }
        @Override public void appendRenderCommands(List<GLCommand> commands) { }

        @Override
        public void update(int vIntRunCount, PlayableEntity player) {
            // loc_6A636 (sonic3k.asm:139945-139952) calls Go_Delete_Sprite_2 (sonic3k.asm:179237-179240).
            // Delete_Current_Sprite (sonic3k.asm:36148-36150) runs on the next pass.
            if (deletePending) {
                ObjectLifetimeOps.expireDynamic(this);
            } else if (signHandoff) {
                deletePending = true;
            }
        }
    }

    static final class DefeatExplosion extends AbstractS3kBossExplosionObjectInstance
            implements SpawnRewindRecreatable, RomWorldPositionedObject {
        private DefeatExplosion(int x, int y) {
            this(new ObjectSpawn(x, y, 0, 0, 0, false, y));
        }

        DefeatExplosion(ObjectSpawn spawn) {
            super(spawn, "HCZMinibossExplosionControl");
        }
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
        waitTimer = -1;
        runWaitCallback(callback);
    }

    private void setWait(int frames, WaitCallback callback) {
        waitTimer = frames;
        waitCallback = callback;
    }

    private void runWaitCallback(WaitCallback callback) {
        switch (callback) {
            case START_FIGHT -> startFight();
            case FINISH_DESCENT -> finishDescent();
            case START_RISE -> startRise();
            case FINISH_RISE -> finishRise();
            case SELECT_ATTACK_PATTERN -> selectAttackPattern();
            case FINISH_STRAFE -> finishStrafe();
            case START_VORTEX_WINDUP -> startVortexWindup();
            case BEGIN_VORTEX_SEQUENCE -> beginVortexSequence();
            case END_VORTEX -> endVortex();
            case START_POST_VORTEX_PAUSE -> startPostVortexPause();
            case START_SLOW_RISE_FROM_VORTEX -> startSlowRiseFromVortex();
            case START_ASCEND_TO_ANCHOR -> startAscendToAnchor();
            case RESUME_MARKED_DIVE -> startDive();
            case NONE -> {
            }
        }
    }

    private void runAscendCallback() {
        AscendCallback callback = ascendCallback;
        ascendCallback = AscendCallback.NONE;
        switch (callback) {
            case START_PRE_VORTEX_DRIFT -> startPreVortexDrift();
            case START_DIVE -> startDive();
            case SELECT_ATTACK_PATTERN -> selectAttackPattern();
            case NONE -> {
            }
        }
    }

    private void updateWaterLevel() {
        try {
            waterLevelY = services().waterSystem().getWaterLevelY(
                    services().featureZoneId(), services().featureActId());
        } catch (Exception e) {
            waterLevelY = anchorY + 0x100;
        }
    }

    private void updateWaterCrossing(int previousY, int currentY) {
        if (crossedWaterThisPass) {
            return;
        }
        if (previousY < waterLevelY && currentY >= waterLevelY) {
            triggerWaterSplash();
        }
    }

    /**
     * sub_488E4: During ascent, check if boss is at/below water level and trigger splash once.
     * In the disasm this fires while still underwater; bit 7 prevents repeat.
     */
    private void checkWaterSplashDuringAscent() {
        if (crossedWaterThisPass) {
            return;
        }
        if (state.y >= waterLevelY) {
            triggerWaterSplash();
        }
    }

    /**
     * sub_488FA: Creates splash child at the BOSS X position, not the player's.
     * Uses the player sprite only to obtain the shared dust/splash renderer.
     */
    private void triggerWaterSplash() {
        crossedWaterThisPass = true;
        services().playSfx(Sonic3kSfx.SPLASH.id);
        PlayableEntity focused = services().camera().getFocusedSprite();
        if (focused instanceof AbstractPlayableSprite aps) {
            var dustController = aps.getSpindashDustController();
            if (dustController != null && dustController.getRenderer() != null) {
                spawnChild(() -> new SplashObjectInstance(
                        state.x, waterLevelY, dustController.getRenderer(), false));
            }
        }
    }

    private void applyVortexPull(AbstractPlayableSprite player) {
        List<PlayableEntity> participants = vortexParticipants(player);
        reconcileVortexPlayers(participants);
        // sub_6A9B8 (sonic3k.asm:140281-140301) rebuilds $42/$44 by height,
        // before checking object_control. Tracking is independent of capture.
        vortexTrackedP1 = false;
        vortexTrackedP2 = false;
        int checkY = (getWaterEffectY() - 0x20) & 0xFFFF;
        for (int index = 0; index < participants.size(); index++) {
            PlayableEntity entity = participants.get(index);
            if (entity instanceof AbstractPlayableSprite sprite) {
                boolean belowEffect = (sprite.getCentreY() & 0xFFFF) >= checkY;
                if (index == 0) vortexTrackedP1 = belowEffect;
                else if (index == 1) vortexTrackedP2 = belowEffect && !sprite.getDead();
                applyVortexPullTo(sprite);
            }
        }
    }

    private List<PlayableEntity> vortexParticipants(PlayableEntity player) {
        ObjectPlayerQuery query = services().playerQuery();
        return new ObjectPlayerQuery(() -> player, query::sidekicks)
                .playersFor(ObjectPlayerParticipationPolicy.MAIN_PLUS_ENGINE_SIDEKICKS_AS_NATIVE_P2_EXTENDED);
    }

    private void reconcileVortexPlayers(List<PlayableEntity> participants) {
        for (PlayableEntity entity : List.copyOf(vortexControlledPlayers.keySet())) {
            if (!participants.contains(entity) || entity.getDead()) {
                releaseVortexPlayer(entity);
                vortexControlledPlayers.remove(entity);
            }
        }
    }

    private void releaseVortexPlayer(PlayableEntity entity) {
        if (entity instanceof AbstractPlayableSprite sprite
                && sprite.isObjectControlled()
                && Sonic3kHCZEvents.wearsFloatPose(sprite)) {
            ObjectControlState.none().applyTo(sprite);
            sprite.setForcedAnimationId(-1);
        }
    }

    /**
     * Releases the native slots retained by the vortex effect when its parent is deleted.
     * The extensible control map remains the source of truth for additional sidekicks.
     */
    void releaseTrackedVortexPlayersOnWaterEffectDelete() {
        releaseTrackedVortexPlayers();
        vortexTrackedP1 = false;
        vortexTrackedP2 = false;
    }

    private void releaseTrackedVortexPlayers() {
        // loc_6A986 / sub_6A996 (sonic3k.asm:140240-140259) releases both
        // retained native slots unconditionally, including players not captured.
        PlayableEntity focused = services().camera().getFocusedSprite();
        List<PlayableEntity> participants = vortexParticipants(focused);
        for (int index = 0; index < Math.min(2, participants.size()); index++) {
            boolean tracked = index == 0 ? vortexTrackedP1 : vortexTrackedP2;
            PlayableEntity entity = participants.get(index);
            if (tracked && entity instanceof AbstractPlayableSprite sprite) {
                sprite.setAir(true);
                ObjectControlState.none().applyTo(sprite);
                sprite.setForcedAnimationId(-1);
            }
        }
        for (PlayableEntity entity : List.copyOf(vortexControlledPlayers.keySet())) {
            if (entity instanceof AbstractPlayableSprite sprite) {
                sprite.setAir(true);
            }
            releaseVortexPlayer(entity);
        }
        vortexControlledPlayers.clear();
    }

    /**
     * sub_487FC + sub_48844 + sub_48874: Full vortex interaction per player.
     * First contact: sets player airborne, under object control, tumble animation.
     * Each frame: accelerates player toward vortex X center, nudges Y toward center.
     */
    private void applyVortexPullTo(AbstractPlayableSprite sprite) {
        if (sprite.getDead()) {
            return;
        }
        int vortexY = getWaterEffectY();
        int checkY = vortexY - 0x20;
        if (sprite.getY() < checkY) {
            return;
        }

        boolean firstContact = !sprite.isObjectControlled();

        int vortexX = getWaterEffectX();
        int playerX = sprite.getCentreX();
        int xDist = playerX - vortexX;
        boolean playerLeft = xDist < 0;
        if (playerLeft) xDist = -xDist;

        int xAccel = 0x40;
        short xVel = sprite.getXSpeed();

        if (xDist <= 3) {
            if (xVel < 0) {
                xAccel = -xAccel;
            }
        } else {
            if (xDist > 0x70) {
                xVel = 0;
            }
            if (!playerLeft) {
                xAccel = -xAccel;
            }
        }

        xVel = (short) (xVel + xAccel);
        sprite.setXSpeed(xVel);
        sprite.move(xVel, (short) 0);

        int yDist = sprite.getCentreY() - vortexY;
        if (yDist < -0x10) {
            sprite.move((short) 0, (short) 0x80);
        } else if (yDist > 0x10) {
            sprite.move((short) 0, (short) -0x80);
        }

        // sub_6A9B8 calls sub_6AA30 before sub_6AA00, so first contact moves
        // the player once and then clears x/y/ground speed while setting control.
        if (firstContact) {
            ObjectControlState.nativeBits0To6CpuAllowedMovementSuppressed().applyTo(sprite);
            sprite.setAir(true);
            // sub_6AA00 writes the public anim byte; forced animation only
            // represents this object's continuing ownership on later frames.
            sprite.setAnimationId(Sonic3kAnimationIds.FLOAT2);
            sprite.setForcedAnimationId(Sonic3kAnimationIds.FLOAT2);
            sprite.setXSpeed((short) 0);
            sprite.setYSpeed((short) 0);
            sprite.setGSpeed((short) 0);
            vortexControlledPlayers.put(sprite, Boolean.TRUE);
        }
    }

    @Override
    public void releasePlayersForVisualDirection() {
        releaseVortexPlayers();
    }

    @Override
    public void onUnload() {
        if (waterColumn != null) {
            ObjectLifetimeOps.expireDynamic(waterColumn);
            waterColumn = null;
        }
        deleteVortexBubbles();
        releaseVortexPlayers();
    }

    @Override
    public String traceDebugDetails() {
        return String.format(
                "r=%02X hits=%d def=%s inv=%s/%d lastHit=%d/%s hr=%02X hw=%d hwr=%02X xV=%04X yV=%04X wait=%d cb=%s pass=%d closed=%s vortex=%s waterR=%02X water=%04X,%04X wf=%d wa=%02X/%02X",
                state.routine & 0xFF,
                state.hitCount,
                state.defeated,
                state.invulnerable,
                state.invulnerabilityTimer,
                lastHitFrame,
                lastHitSource,
                lastHitRoutine & 0xFF,
                lastHitWaitTimer,
                lastHitWaterEffectRoutine & 0xFF,
                state.xVel & 0xFFFF,
                state.yVel & 0xFFFF,
                waitTimer,
                waitCallback,
                passCounter,
                bodyClosed(),
                vortexActive,
                waterEffectRoutine & 0xFF,
                getWaterEffectX() & 0xFFFF,
                getWaterEffectY() & 0xFFFF,
                waterEffectFrame,
                waterEffectAnimFrame & 0xFF,
                waterEffectAnimTimer & 0xFF);
    }

    private String describeHitSource(PlayableEntity playerEntity, TouchResponseResult result) {
        String actor = playerEntity != null ? playerEntity.getClass().getSimpleName() : "unknown";
        String category = result != null && result.category() != null ? result.category().name() : "unknown";
        return actor + ":" + category;
    }

    /**
     * sub_489BA: Fold phase into 0-$7F range and look up signed offset from
     * HCZMiniboss_RocketTwistLookup. Used for BOTH X and Y orbit offsets.
     */
    private static int rocketTwistOffset(int phase) {
        phase &= 0xFF;
        if (phase >= 0x80) {
            phase = 0xFF - phase;
        }
        return ROCKET_TWIST_LOOKUP[phase];
    }

    private void followFloorCurve() {
        TerrainCheckResult floor = ObjectTerrainUtils.checkFloorDist(state.x, state.y, FLOOR_CHECK_RADIUS);
        if (!floor.foundSurface()) {
            return;
        }
        setBossPosition(state.x, state.y + floor.distance());
    }

    private void updateWaterEffect() {
        if (!isWaterEffectVisible()) {
            waterEffectRoutine = WATER_EFFECT_ROUTINE_IDLE;
            waterEffectFrame = WATER_EFFECT_BASE_FRAME;
            return;
        }
        switch (waterEffectRoutine) {
            case WATER_EFFECT_ROUTINE_WINDUP -> animateWaterEffectWindup();
            case WATER_EFFECT_ROUTINE_PULL -> animateWaterEffectPull();
            case WATER_EFFECT_ROUTINE_COOLDOWN -> animateWaterEffectCooldown();
            case WATER_EFFECT_ROUTINE_DEFEATED -> { /* sub_6A960 freezes the displayed frame. */ }
            default -> waterEffectFrame = WATER_EFFECT_BASE_FRAME;
        }
    }

    private void animateWaterEffectWindup() {
        waterEffectAnimTimer--;
        if (waterEffectAnimTimer >= 0) {
            return;
        }

        waterEffectAnimFrame += 2;
        int command = WATER_EFFECT_WINDUP_SCRIPT[waterEffectAnimFrame] & 0xFF;
        if (command < 0x80) {
            waterEffectFrame = command;
            waterEffectAnimTimer = WATER_EFFECT_WINDUP_SCRIPT[waterEffectAnimFrame + 1] & 0xFF;
            return;
        }

        waterEffectRoutine = WATER_EFFECT_ROUTINE_PULL;
        waterEffectAnimFrame = 0;
        waterEffectAnimTimer = 0;
        waterEffectFrame = WATER_EFFECT_BASE_FRAME;
    }

    private void animateWaterEffectCooldown() {
        // loc_6A5FA initially calls Animate_RawMultiDelay through $30 = byte_6ADEC;
        // subsequent loc_6A618 calls explicitly use byte_6AE16. Preserve that first step.
        int[] script = waterEffectCooldownEntry ? WATER_EFFECT_WINDUP_SCRIPT : WATER_EFFECT_COOLDOWN_SCRIPT;
        waterEffectCooldownEntry = false;
        if (--waterEffectAnimTimer >= 0) {
            return;
        }
        waterEffectAnimFrame += 2;
        int command = script[waterEffectAnimFrame];
        if (command == WATER_EFFECT_CALLBACK_COMMAND) {
            waterEffectRoutine = WATER_EFFECT_ROUTINE_IDLE;
            waterEffectFrame = WATER_EFFECT_BASE_FRAME;
            waterEffectAnimFrame = 0;
            waterEffectAnimTimer = 0;
        } else {
            waterEffectFrame = command;
            waterEffectAnimTimer = script[waterEffectAnimFrame + 1];
        }
    }

    private void animateWaterEffectPull() {
        if (!vortexActive) {
            waterEffectFrame = WATER_EFFECT_BASE_FRAME;
            return;
        }
        waterEffectAnimTimer--;
        if (waterEffectAnimTimer >= 0) {
            return;
        }

        waterEffectAnimFrame++;
        int command = WATER_EFFECT_PULL_SCRIPT[1 + waterEffectAnimFrame] & 0xFF;
        if (command < 0x80) {
            waterEffectFrame = command;
            waterEffectAnimTimer = WATER_EFFECT_PULL_SCRIPT[0] & 0xFF;
            return;
        }

        waterEffectFrame = WATER_EFFECT_PULL_SCRIPT[1] & 0xFF;
        waterEffectAnimFrame = 0;
        waterEffectAnimTimer = WATER_EFFECT_PULL_SCRIPT[0] & 0xFF;
    }

    /**
     * ChildObjDat_48BD6: Spawns $1E (30) vortex bubble particles at once.
     * Each gets ROM-accurate random spread and vortex pull physics.
     */
    private void spawnVortexBubbleBatch() {
        int vortexCentreX = getWaterEffectX();
        int vortexCentreY = getWaterEffectY();
        vortexBubbles.removeIf(AbstractObjectInstance::isDestroyed);
        var rng = services().rng();
        for (int i = 0; i < 0x1E; i++) {
            // Each child makes one draw: low byte for x, high word for y and
            // frame (loc_6A65C, sonic3k.asm:139959-139978).
            VortexBubbleChild bubble = spawnChild(() -> {
                int random = rng.nextRaw();
                int high = (random >>> 16) & 0x3F;
                return new VortexBubbleChild(vortexCentreX + (byte) random,
                        vortexCentreY + high - 8, high & 3, vortexCentreX, vortexCentreY);
            });
            if (bubble != null) {
                bubble.owner = this;
                vortexBubbles.add(bubble);
            }
        }
    }

    private void deleteVortexBubbles() {
        if (vortexBubbles == null) {
            return;
        }
        for (VortexBubbleChild bubble : vortexBubbles) {
            bubble.setDestroyed(true);
        }
        vortexBubbles.clear();
    }

    /**
     * Vortex bubble particle — swirls toward the vortex centre using the same
     * pull physics as the player (sub_48874). Lives for the entire vortex duration:
     * Phase 1 ($1F frames): animated pull. Phase 2: static pull until vortex ends.
     * Phase 3 ($1F frames): dying pull, then delete.
     */
    private static final class VortexBubbleChild extends com.openggf.level.objects.AbstractObjectInstance
            implements SpawnCoordinateZeroScalarArgsRewindRecreatable {
        private static final int PHASE_TIMER = 0x1F;
        private static final int PHASE_PULL = 0;
        private static final int PHASE_HOLD = 1;
        private static final int PHASE_DYING = 2;
        private int vortexX;
        private HczMinibossInstance owner;
        private int vortexY;
        private int frame;
        private int baseFrame;
        private int priority = 5;
        private int phase;
        private int timer;
        private short xVel;
        private int xSub;
        private int ySub;
        private boolean vortexEnded;

        // These are live ObjectManager children, not RewindStateful value helpers.
        // Default scalar capture restores their state; the parent's list captures
        // object identities and relinks to recreated bubbles instead of stale instances.

        private VortexBubbleChild(ObjectSpawn spawn) {
            this(spawn.x(), spawn.y(), 0, 0, 0);
        }

        VortexBubbleChild(int x, int y, int frame, int vortexX, int vortexY) {
            super(new ObjectSpawn(x, y, 0, 0, 0, false, 0), "VortexBubble");
            this.vortexX = vortexX;
            this.vortexY = vortexY;
            this.frame = frame;
            this.baseFrame = frame;
            this.phase = PHASE_PULL;
            this.timer = PHASE_TIMER;
            this.xVel = 0;
        }

        void signalVortexEnd() {
            vortexEnded = true;
        }

        @Override
        public void update(int vIntRunCount, com.openggf.game.PlayableEntity player) {
            switch (phase) {
                case PHASE_PULL, PHASE_DYING -> {
                    applyVortexPull();
                    // byte_6AE46..52 / Animate_Raw: delay 0 alternates the chosen
                    // bubble frame with blank frame $16, starting with the blank.
                    frame = frame == baseFrame ? 0x16 : baseFrame;
                    if (--timer < 0) {
                        if (phase == PHASE_DYING) {
                            setDestroyed(true);
                        } else {
                            phase = PHASE_HOLD;
                            frame = baseFrame; // loc_6A6D2
                        }
                    }
                }
                case PHASE_HOLD -> {
                    if (vortexEnded) {
                        // loc_6A6FA installs the dying handler and returns without moving.
                        phase = PHASE_DYING;
                        timer = PHASE_TIMER;
                    } else {
                        applyVortexPull();
                    }
                }
            }
        }

        /**
         * sub_487EE → sub_48874: Same pull as player — accelerate toward vortex X,
         * nudge toward vortex Y.
         */
        private void applyVortexPull() {
            int curX = getSpawn().x();
            int curY = getSpawn().y();
            int xDist = curX - vortexX;
            boolean left = xDist < 0;
            if (left) xDist = -xDist;

            int xAccel = 0x40;
            if (xDist <= 3) {
                if (xVel < 0) xAccel = -xAccel;
            } else {
                if (xDist > 0x70) xVel = 0;
                if (!left) xAccel = -xAccel;
            }
            xVel = (short) (xVel + xAccel);
            priority = xVel < 0 ? 6 : 2; // sub_6AA30: $300 behind, $100 in front.

            // ROM sub_6AA30 sign-extends the 8.8 velocity, shifts it by eight,
            // and adds it to the full 16.16 x_pos (sonic3k.asm:140366-140380).
            // Retaining the low word is essential here: distant left-side
            // bubbles reset to +$40 every frame, so dropping the fraction
            // leaves them permanently still.
            int xFixed = (curX << 16) | (xSub & 0xFFFF);
            xFixed += ((int) xVel) << 8;
            curX = xFixed >> 16;
            xSub = xFixed & 0xFFFF;

            int yDist = curY - vortexY;
            int yFixed = (curY << 16) | (ySub & 0xFFFF);
            if (yDist < -0x10) {
                yFixed += 0x8000;
            } else if (yDist > 0x10) {
                yFixed -= 0x8000;
            }
            curY = yFixed >> 16;
            ySub = yFixed & 0xFFFF;

            updateDynamicSpawn(curX, curY);
        }

        @Override
        public void appendRenderCommands(java.util.List<GLCommand> commands) {
            PatternSpriteRenderer renderer = getRenderer(
                    Sonic3kObjectArtKeys.BUBBLER);
            if (renderer != null) {
                renderer.drawFrameIndex(frame, getSpawn().x(), getSpawn().y(), false, false);
            }
        }

        @Override
        public boolean isPersistent() {
            return false;
        }

        @Override
        public int getPriorityBucket() {
            return priority;
        }

        @Override
        public void onUnload() {
            // Children execute after the owner: unlink on this removal boundary,
            // before end-of-frame rewind capture can see a now-unregistered child.
            if (owner != null && owner.vortexBubbles != null) {
                owner.vortexBubbles.remove(this);
            }
        }

        @Override
        public boolean isHighPriority() {
            return true; // ObjDat3_6AD24: art_tile high-priority bit is set.
        }

    }


    private enum RocketCallback {
        NONE,
        SET_PRE_FIRE_DELAY,
        ARM_COLLISION,
        FIRE,
        SET_REARM_WAIT,
        COOLDOWN,
        RETURN_TO_ORBIT,
        RESET_TO_PARENT_WAIT
    }

    /**
     * Obj_HCZMiniboss_Rockets (sonic3k.asm:139632-139778): one orbiting rocket in
     * its own SST. It polls the boss's {@code $38} bit 3 through parent3, then
     * Child_DrawTouch_Sprite_FlickerMove draws and lists it every pass. Once the
     * boss's status bit 7 is set, loc_849D8 turns the same SST into
     * Obj_FlickerMove debris until it leaves the range window
     * (sonic3k.asm:178212-178232,179086-179100).
     */
    static final class RocketChild extends AbstractObjectInstance
            implements TouchResponseProvider, SpawnRewindRecreatable, ObjectVisualFacing.Source {
        /** HCZMiniboss_Rockets_InitialAngleData (sonic3k.asm:139678-139679). */
        private static final int[] INITIAL_ANGLES = {0x0000, 0x8080, 0x8000, 0x0080};
        /** HCZMiniboss_Rockets_RearmAngleTargets (sonic3k.asm:139777-139778). */
        private static final int[] REARM_ANGLE_TARGETS = {0x80, 0x00, 0xC0, 0x40};
        /** Obj_VelocityIndex entries $20-$2E reached by moveq #$20,d0 (sonic3k.asm:179280-179283). */
        private static final int[] DEBRIS_X_VELOCITIES = {-0x400, 0x400, 0x300, -0x400};
        private static final int DEBRIS_Y_VELOCITY = -0x300;

        private int parentSlot = -1;
        private int routine;
        private int x;
        private int y;
        private int phaseX;
        private int phaseY;
        private int speed;
        private int timer;
        private RocketCallback callback = RocketCallback.NONE;
        private int collisionFlags;
        private int mappingFrame;
        private int priority = 0x200;
        private int renderFlags;
        /** {@code $38} bit 6: exhaust hidden while orbiting, the flicker phase as debris. */
        private boolean bit6;
        /** status bit 7 with Obj_FlickerMove installed by loc_849D8. */
        private boolean flickerMove;
        private boolean deletePending;
        private boolean drawn;
        private boolean touchListed;
        private int xFixed;
        private int yFixed;
        private int xVel;
        private int yVel;

        RocketChild(ObjectSpawn spawn) {
            super(spawn, "HCZMinibossRocket");
            x = spawn.x();
            y = spawn.y();
        }

        RocketChild(int parentSlot, int subtype, int x, int y) {
            this(new ObjectSpawn(x, y, Sonic3kObjectIds.HCZ_MINIBOSS, subtype, 0, false, 0));
            this.parentSlot = parentSlot;
        }

        int parentSlot() { return parentSlot; }
        int subtype() { return spawn.subtype(); }
        int phaseY() { return phaseY; }
        int renderFlags() { return renderFlags; }
        boolean exhaustHidden() { return bit6; }
        /** status bit 7, read by this rocket's HCZMiniboss_RocketTouch child. */
        boolean statusBit7() { return flickerMove; }

        @Override
        public void update(int vIntRunCount, PlayableEntity player) {
            drawn = false;
            touchListed = false;
            if (deletePending) {
                // Delete_Current_Sprite after Go_Delete_Sprite_3 (sonic3k.asm:179245-179249).
                ObjectLifetimeOps.deleteNoRespawn(this);
                return;
            }
            if (flickerMove) {
                updateFlickerMove();
                updateDynamicSpawn(x, y);
                return;
            }
            S3kChildDrawParentHeader parent = S3kChildDrawParentHeader.read(services().objectManager(), parentSlot);
            switch (routine) {
                case 0 -> init();
                case 2 -> waitForParentActive(parent);
                case 4, 8 -> {
                    orbit(parent);
                    objWait();
                }
                case 6 -> objWait();
                case 0xA -> {
                    // HCZMiniboss_Rockets_CheckParentInactive falls into _SetRearmWait.
                    orbit(parent);
                    if ((parent.flags38() & FLAG38_ROCKETS_ACTIVE) == 0) {
                        routine = 0xC;
                    }
                }
                case 0xC -> waitAngleForRearm(parent);
                default -> throw new IllegalStateException("Invalid HCZ rocket routine " + routine);
            }
            // Child_DrawTouch_Sprite_FlickerMove reads parent status bit 7 after the routine.
            if (parent.defeated()) {
                flickerMove = true;
                collisionFlags = 0;
                int velocity = DEBRIS_X_VELOCITIES[subtype() >> 1];
                xVel = (renderFlags & 1) != 0 ? -velocity : velocity;
                yVel = DEBRIS_Y_VELOCITY;
                xFixed = x << 16;
                yFixed = y << 16;
            } else {
                touchListed = true;
            }
            drawn = true;
            updateDynamicSpawn(x, y);
        }

        private void init() {
            // HCZMiniboss_Rockets_Init (sonic3k.asm:139650-139655) with ObjDat_HCZMiniboss_Rockets (sonic3k.asm:140679-140683).
            priority = 0x200;
            mappingFrame = 1;
            collisionFlags = ROCKET_COLLISION_FLAGS;
            routine = 2;
            bit6 = true;
            int rocketSlot = getSlotIndex();
            int childX = x;
            int childY = y;
            spawnChild(() -> new RocketTouchChild(rocketSlot, childX, childY));
        }

        private void waitForParentActive(S3kChildDrawParentHeader parent) {
            collisionFlags = 0;
            if ((parent.flags38() & FLAG38_ROCKETS_ACTIVE) == 0) {
                return;
            }
            routine = 4;
            speed = 1;
            timer = 0x3F;
            callback = RocketCallback.SET_PRE_FIRE_DELAY;
            int angles = INITIAL_ANGLES[subtype() >> 1];
            phaseX = (angles >> 8) & 0xFF;
            phaseY = angles & 0xFF;
            if (subtype() >= 4) {
                renderFlags |= 1;
                routine = 6;
            }
        }

        private void waitAngleForRearm(S3kChildDrawParentHeader parent) {
            orbit(parent);
            if (REARM_ANGLE_TARGETS[subtype() >> 1] != phaseX) {
                return;
            }
            // HCZMiniboss_Rockets_Rearm.
            routine = 8;
            collisionFlags = 0;
            speed = 2;
            timer = 0x1F;
            callback = RocketCallback.COOLDOWN;
            bit6 = true;
        }

        /** sub_6AB1A (sonic3k.asm:140459-140477). */
        private void orbit(S3kChildDrawParentHeader parent) {
            phaseX = (phaseX + speed) & 0xFF;
            x = parent.x() + rocketTwistOffset(phaseX);
            phaseY = (phaseY + speed) & 0xFF;
            y = parent.y() + rocketTwistOffset(phaseY);
            int index = phaseY >> 4;
            mappingFrame = ROCKET_FRAMES[index];
            priority = index < 8 ? 0x200 : 0x280;
        }

        /** Obj_Wait: the {@code $34} callback runs whenever the word counter is negative. */
        private void objWait() {
            timer = (short) (timer - 1);
            if (timer >= 0) {
                return;
            }
            switch (callback) {
                case SET_PRE_FIRE_DELAY -> {
                    routine = 8;
                    timer = 0x3F;
                    callback = RocketCallback.ARM_COLLISION;
                }
                case ARM_COLLISION -> {
                    speed = 2;
                    collisionFlags = ROCKET_COLLISION_FLAGS;
                    timer = 0x1F;
                    callback = RocketCallback.FIRE;
                }
                case FIRE -> {
                    routine = 0xA;
                    speed = ROCKET_PHASE_STEP;
                    callback = RocketCallback.SET_REARM_WAIT;
                    bit6 = false;
                    services().playSfx(Sonic3kSfx.LEVEL_PROJECTILE.id);
                }
                case SET_REARM_WAIT -> routine = 0xC;
                case COOLDOWN -> {
                    speed = 2;
                    timer = 0x1F;
                    callback = RocketCallback.RETURN_TO_ORBIT;
                }
                case RETURN_TO_ORBIT -> {
                    routine = subtype() < 4 ? 6 : 4;
                    speed = 1;
                    timer = 0x3F;
                    callback = RocketCallback.RESET_TO_PARENT_WAIT;
                }
                case RESET_TO_PARENT_WAIT -> routine = 2;
                case NONE -> throw new IllegalStateException("HCZ rocket wait has no callback");
            }
        }

        /** Obj_FlickerMove (sonic3k.asm:179086-179100). */
        private void updateFlickerMove() {
            xFixed += xVel << 8;
            yFixed += yVel << 8;
            yVel = (short) (yVel + 0x38);
            x = xFixed >> 16;
            y = yFixed >> 16;
            var camera = services().camera();
            if (S3kBossFlickerMove.isOutsideNativeBounds(x, y, camera.getX(), camera.getY())) {
                // Go_Delete_Sprite_3 keeps the SST until its next dispatch.
                deletePending = true;
                return;
            }
            boolean wasSet = bit6;
            bit6 = !bit6;
            drawn = wasSet;
        }

        @Override public ObjectVisualFacing.Basis nativeFacing() {
            return (renderFlags & 1) != 0 ? ObjectVisualFacing.Basis.LEFT : ObjectVisualFacing.Basis.RIGHT;
        }
        @Override public int getX() { return x; }
        @Override public int getY() { return y; }
        @Override public int getCollisionFlags() { return collisionFlags; }
        @Override public int getCollisionProperty() { return 0; }
        @Override public TouchResponseProfile getTouchResponseProfile() { return TouchResponseProfile.standardEnemy(); }
        @Override public boolean publishesTouchResponseListEntryThisFrame() { return touchListed; }
        @Override public boolean isPersistent() { return true; }
        @Override public boolean isHighPriority() { return true; }
        @Override public int getPriorityBucket() { return priority / 0x80; }

        @Override
        protected void afterRewindRestoreSettled() {
            super.afterRewindRestoreSettled();
            updateDynamicSpawn(x, y);
        }

        @Override
        public void appendRenderCommands(List<GLCommand> commands) {
            if (!drawn || isDestroyed()) {
                return;
            }
            PatternSpriteRenderer renderer = getRenderer(Sonic3kObjectArtKeys.HCZ_MINIBOSS);
            if (renderer != null) {
                renderer.drawFrameIndex(mappingFrame, x, y, (renderFlags & 1) != 0, false);
            }
        }
    }

    /**
     * HCZMiniboss_RocketTouch (sonic3k.asm:139781-139804): a rocket's exhaust,
     * allocated by that rocket's Init. sub_6ABA8 places it from the rocket's
     * {@code $3D}; it is drawn and listed only while the rocket's bit 6 is clear
     * on even V_int_run_count passes, and deleted once the rocket's status bit 7 is set.
     */
    static final class RocketTouchChild extends AbstractObjectInstance
            implements TouchResponseProvider, SpawnRewindRecreatable, ObjectVisualFacing.Source {
        private int parentSlot = -1;
        private boolean initialized;
        private int x;
        private int y;
        private int mappingFrame = ENGINE_FRAME;
        private int priority = 0x280;
        private int renderFlags;
        private boolean deletePending;
        private boolean drawn;

        RocketTouchChild(ObjectSpawn spawn) {
            super(spawn, "HCZMinibossRocketTouch");
            x = spawn.x();
            y = spawn.y();
        }

        RocketTouchChild(int rocketSlot, int x, int y) {
            this(new ObjectSpawn(x, y, Sonic3kObjectIds.HCZ_MINIBOSS, 0, 0, false, 0));
            this.parentSlot = rocketSlot;
        }

        int parentSlot() { return parentSlot; }

        @Override
        public void update(int vIntRunCount, PlayableEntity player) {
            drawn = false;
            if (deletePending) {
                ObjectLifetimeOps.deleteNoRespawn(this);
                return;
            }
            if (!initialized) {
                // HCZMiniboss_RocketTouch_Init installs _Main and returns (word_6AD08: frame $15, no collision).
                initialized = true;
                return;
            }
            RocketChild rocket = parentRocket();
            // sub_6ABA8 (sonic3k.asm:140548-140574).
            int index = (rocket.phaseY() >> 3) & 0x1E;
            priority = ENGINE_CHILD_PRIORITIES[index >> 1];
            int dx = ENGINE_CHILD_OFFSETS[index];
            if ((rocket.renderFlags() & 1) != 0) {
                dx = -dx;
                renderFlags |= 1;
            }
            x = rocket.getX() + dx;
            y = rocket.getY() + ENGINE_CHILD_OFFSETS[index + 1];
            mappingFrame = ENGINE_FRAMES[index >> 1];
            updateDynamicSpawn(x, y);
            // HCZMiniboss_RocketTouch_DrawOrDelete (sonic3k.asm:139792-139804).
            if (rocket.statusBit7()) {
                deletePending = true;
                return;
            }
            drawn = !rocket.exhaustHidden() && (vIntRunCount & 1) == 0;
        }

        private RocketChild parentRocket() {
            var owner = NativeSstSlotAccess.currentOwner(services().objectManager(), parentSlot);
            if (owner instanceof RocketChild rocket) {
                return rocket;
            }
            // The rocket outlives this child: loc_849D8 sets its status bit 7 one
            // pass before Obj_FlickerMove can retire it.
            throw new IllegalStateException("HCZ rocket exhaust parent3 SST" + parentSlot
                    + " is not a rocket: " + owner);
        }

        @Override public ObjectVisualFacing.Basis nativeFacing() {
            return (renderFlags & 1) != 0 ? ObjectVisualFacing.Basis.LEFT : ObjectVisualFacing.Basis.RIGHT;
        }
        @Override public int getX() { return x; }
        @Override public int getY() { return y; }
        /** word_6AD08 leaves collision_flags clear; only the list entry is published. */
        @Override public int getCollisionFlags() { return 0; }
        @Override public int getCollisionProperty() { return 0; }
        @Override public int getShieldReactionFlags() { return SHIELD_REACTION_FIRE; }
        @Override public boolean publishesTouchResponseListEntryThisFrame() { return drawn; }
        @Override public boolean isPersistent() { return true; }
        @Override public boolean isHighPriority() { return true; }
        @Override public int getPriorityBucket() { return priority / 0x80; }

        @Override
        protected void afterRewindRestoreSettled() {
            super.afterRewindRestoreSettled();
            updateDynamicSpawn(x, y);
        }

        @Override
        public void appendRenderCommands(List<GLCommand> commands) {
            if (!drawn || isDestroyed()) {
                return;
            }
            PatternSpriteRenderer renderer = getRenderer(Sonic3kObjectArtKeys.HCZ_MINIBOSS);
            if (renderer != null) {
                renderer.drawFrameIndex(mappingFrame, x, y, (renderFlags & 1) != 0, false, 0);
            }
        }
    }

    /**
     * Obj_HCZMiniboss_Engine (sonic3k.asm:139807-139817): the hurtful engine flame
     * below the body. Refresh_ChildPosition follows the boss each pass; it shares
     * the RocketTouch draw/delete tail with parent3 = the boss.
     */
    static final class EngineChild extends AbstractObjectInstance
            implements TouchResponseProvider, SpawnRewindRecreatable, ObjectVisualFacing.NonDirectional {
        private int parentSlot = -1;
        private boolean initialized;
        private int x;
        private int y;
        private boolean deletePending;
        private boolean drawn;

        EngineChild(ObjectSpawn spawn) {
            super(spawn, "HCZMinibossEngine");
            x = spawn.x();
            y = spawn.y();
        }

        EngineChild(int parentSlot, int x, int y) {
            this(new ObjectSpawn(x, y, Sonic3kObjectIds.HCZ_MINIBOSS, ENGINE_CHILD_SUBTYPE, 0, false, 0));
            this.parentSlot = parentSlot;
        }

        int parentSlot() { return parentSlot; }

        @Override
        public void update(int vIntRunCount, PlayableEntity player) {
            drawn = false;
            if (deletePending) {
                ObjectLifetimeOps.deleteNoRespawn(this);
                return;
            }
            if (!initialized) {
                // Obj_HCZMiniboss_Engine installs _Main and returns (ObjDat2_HCZMiniboss_Engine).
                initialized = true;
                return;
            }
            S3kChildDrawParentHeader parent = S3kChildDrawParentHeader.read(services().objectManager(), parentSlot);
            x = parent.x();
            y = parent.y() + ENGINE_OFFSET_Y;
            updateDynamicSpawn(x, y);
            if (parent.defeated()) {
                deletePending = true;
                return;
            }
            drawn = (parent.flags38() & FLAG38_BODY_CLOSED) == 0 && (vIntRunCount & 1) == 0;
        }

        @Override public int getX() { return x; }
        @Override public int getY() { return y; }
        /** collision_flags stays $92; only the touch-list publication flickers. */
        @Override public int getCollisionFlags() { return drawn ? ENGINE_COLLISION_FLAGS : 0; }
        @Override public int getCollisionProperty() { return 0; }
        @Override public int getShieldReactionFlags() { return SHIELD_REACTION_FIRE; }
        @Override public boolean publishesTouchResponseListEntryThisFrame() { return drawn; }
        @Override public boolean isPersistent() { return true; }
        @Override public boolean isHighPriority() { return true; }
        @Override public int getPriorityBucket() { return 5; }

        @Override
        protected void afterRewindRestoreSettled() {
            super.afterRewindRestoreSettled();
            updateDynamicSpawn(x, y);
        }

        @Override
        public void appendRenderCommands(List<GLCommand> commands) {
            if (!drawn || isDestroyed()) {
                return;
            }
            PatternSpriteRenderer renderer = getRenderer(Sonic3kObjectArtKeys.HCZ_MINIBOSS);
            if (renderer != null) {
                renderer.drawFrameIndex(ENGINE_FRAME, x, y, false, false, 0);
            }
        }
    }

    private int getCoreCollisionFlags() {
        if (!isFightVisible() || state.invulnerable || state.defeated) {
            return 0;
        }
        return CORE_COLLISION_FLAGS;
    }

    private boolean isFightVisible() {
        return state.routine >= ROUTINE_DESCEND && !defeatRenderComplete && !defeatHandoffStarted;
    }

    private boolean isWaterEffectVisible() {
        return waterColumn != null && !waterColumn.isDestroyed() && !defeatHandoffStarted && !defeatRenderComplete;
    }

    /**
     * HCZMiniboss_CameraRange and HCZMiniboss_CheckHorizontalCameraLock observe
     * the ROM's 160-pixel follow offset. The render camera follows at half the
     * viewport width; account for that framing when testing those native gates.
     * Keep the actual camera/level-bound writes in world coordinates: shifting
     * the physical arena would move its right edge beyond the ROM terrain.
     */
    private boolean isCameraInTriggerWindow() {
        var camera = services().camera();
        int cameraX = NativeViewportFraming.nativeX(camera);
        int cameraY = camera.getY();
        return cameraX >= TRIGGER_MIN_X && cameraX <= TRIGGER_MAX_X
                && cameraY >= TRIGGER_MIN_Y && cameraY <= TRIGGER_MAX_Y;
    }

    private void setBossPosition(int x, int y) {
        state.x = x;
        state.y = y;
        state.xFixed = x << 16;
        state.yFixed = y << 16;
    }

    private void setFacingLeft(boolean facingLeft) {
        if (facingLeft) {
            state.renderFlags |= 1;
        } else {
            state.renderFlags &= ~1;
        }
    }

    @Override
    protected boolean usesBaseHitHandler() {
        return false;
    }

    private void updateCustomFlash() {
        // The ROM writes its custom palette row before decrementing $20.
        // Keep timer ownership here so the base handler cannot invert the phase
        // or suppress the final normal-colour write when the counter reaches 0.
        applyCustomFlash();
        if (!state.defeated && state.invulnerable && --state.invulnerabilityTimer <= 0) {
            state.invulnerable = false;
        }
    }

    private void applyCustomFlash() {
        if (state.defeated) {
            return;
        }
        if (!state.invulnerable) {
            if (customFlashDirty) {
                loadBossPalette();
                customFlashDirty = false;
            }
            return;
        }

        var level = services().currentLevel();
        if (level == null || level.getPaletteCount() <= 1) {
            return;
        }

        int[] colors = ((state.invulnerabilityTimer & 1) != 0) ? FLASH_DARK : FLASH_BRIGHT;
        S3kPaletteWriteSupport.applyColors(
                services().paletteOwnershipRegistryOrNull(),
                level,
                services().graphicsManager(),
                S3kPaletteOwners.HCZ_MINIBOSS,
                S3kPaletteOwners.PRIORITY_OBJECT_OVERRIDE,
                1,
                FLASH_INDICES,
                colors);
        customFlashDirty = true;
    }

    private void loadBossPalette() {
        try {
            byte[] line = services().rom().readBytes(Sonic3kConstants.PAL_HCZ_MINIBOSS_ADDR, 32);
            S3kPaletteWriteSupport.applyLine(
                    services().paletteOwnershipRegistryOrNull(),
                    services().currentLevel(),
                    services().graphicsManager(),
                    S3kPaletteOwners.HCZ_MINIBOSS,
                    S3kPaletteOwners.PRIORITY_OBJECT_OVERRIDE,
                    1,
                    line);
        } catch (Exception e) {
            LOG.fine(() -> "HczMinibossInstance.loadBossPalette: " + e.getMessage());
        }
    }

    /**
     * loc_483A0: Loads Pal_HCZMinibossWater directly into Water_palette_line_2
     * (underwater palette line 1). Done once when the water column becomes visible.
     */
    private void ensureWaterEffectPalette() {
        if (waterPaletteLoaded || !isWaterEffectVisible()) {
            return;
        }
        try {
            byte[] line = services().rom().readBytes(Sonic3kConstants.PAL_HCZ_MINIBOSS_WATER_ADDR, 32);
            var waterSystem = services().waterSystem();
            var graphics = services().graphicsManager();
            var level = services().currentLevel();
            Palette[] uwPalettes = waterSystem.getUnderwaterPalette(
                    services().featureZoneId(), services().featureActId());
            if (uwPalettes != null && uwPalettes.length > 1 && level != null) {
                S3kPaletteWriteSupport.applyUnderwaterLine(
                        services().paletteOwnershipRegistryOrNull(),
                        level,
                        graphics,
                        uwPalettes,
                        S3kPaletteOwners.HCZ_MINIBOSS,
                        S3kPaletteOwners.PRIORITY_OBJECT_OVERRIDE,
                        1,
                        line,
                        true);
            }
            waterPaletteLoaded = true;
        } catch (Exception e) {
            LOG.fine(() -> "HczMinibossInstance.ensureWaterEffectPalette: " + e.getMessage());
        }
    }

    private Palette[] clonePalettes(Palette[] source) {
        Palette[] copy = new Palette[source.length];
        for (int i = 0; i < source.length; i++) {
            copy[i] = source[i] != null ? source[i].deepCopy() : null;
        }
        return copy;
    }

    private int getWaterEffectX() {
        return spawn.x();
    }

    private int getWaterEffectY() {
        return spawn.y() + WATER_EFFECT_OFFSET_Y;
    }

    @Override
    public void appendRenderCommands(List<GLCommand> commands) {
        PatternSpriteRenderer renderer = getRenderer(Sonic3kObjectArtKeys.HCZ_MINIBOSS);
        if (renderer == null) {
            return;
        }
        // Rockets, exhausts and the engine draw from their own SSTs. The water
        // effect is drawn here behind the body, matching its slot order.
        if (isWaterEffectVisible()) {
            renderer.drawFrameIndex(waterEffectFrame, getWaterEffectX(), getWaterEffectY(), false, false);
        }
        if (isFightVisible()) {
            renderer.drawFrameIndex(0, state.x, state.y, false, false);
        }
    }

    @Override
    public boolean isPersistent() {
        return !isDestroyed();
    }

    @Override
    public boolean isHighPriority() {
        return true;
    }

    @Override
    public int getPriorityBucket() {
        return 5;
    }

    @Override
    protected int getBossHitSfxId() {
        return Sonic3kSfx.BOSS_HIT.id;
    }

    @Override
    protected int getBossExplosionSfxId() {
        return Sonic3kSfx.EXPLODE.id;
    }
}
