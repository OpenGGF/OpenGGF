package com.openggf.game.sonic3k.objects;

import com.openggf.game.sonic3k.audio.S3kLevelMusicRestore;
import com.openggf.camera.NativeViewportFraming;
import com.openggf.level.objects.ObjectVisualFacing;
import com.openggf.game.PlayableEntity;
import com.openggf.game.session.GameplayRunRouting;
import com.openggf.game.PlayerCharacter;
import com.openggf.game.sonic3k.S3kPaletteOwners;
import com.openggf.game.sonic3k.S3kPaletteWriteSupport;
import com.openggf.game.sonic3k.Sonic3kObjectArtKeys;
import com.openggf.game.sonic3k.audio.Sonic3kMusic;
import com.openggf.game.sonic3k.audio.Sonic3kSfx;
import com.openggf.game.sonic3k.constants.Sonic3kConstants;
import com.openggf.game.sonic3k.difficulty.AizMinibossAttackPolicy;
import com.openggf.game.sonic3k.difficulty.S3kDifficultyRules;
import com.openggf.game.sonic3k.events.S3kAizEventWriteSupport;
import com.openggf.game.sonic3k.runtime.AizZoneRuntimeState;
import com.openggf.game.sonic3k.runtime.S3kRuntimeStates;
import com.openggf.graphics.GLCommand;
import com.openggf.level.Palette;
import com.openggf.level.objects.ObjectLifetimeOps;
import com.openggf.level.objects.ObjectConstructionContext;
import com.openggf.level.objects.ObjectRenderManager;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.RewindRecreateContext;
import com.openggf.level.objects.RewindRecreatable;
import com.openggf.level.objects.TouchActorContextPolicy;
import com.openggf.level.objects.TouchResponseProfile;
import com.openggf.level.objects.TouchResponseResult;
import com.openggf.level.objects.boss.AbstractBossInstance;
import com.openggf.level.render.PatternSpriteRenderer;
import com.openggf.physics.ObjectTerrainUtils;
import com.openggf.sprites.playable.AbstractPlayableSprite;

import java.util.List;
import java.util.logging.Logger;

import static com.openggf.game.mutators.LevelMutatorPolicyAccess.hardBosses;

/**
 * AIZ miniboss object (0x91).
 *
 * ROM: Obj_AIZMiniboss (sonic3k.asm):
 * - loc_68A46 init
 * - loc_68A6E trigger
 * - loc_68A94 descend entry
 * - loc_68ACC/loc_68AFE attack cycle
 * - loc_68B34/loc_68B92 movement variants
 */
public class AizMinibossInstance extends AbstractBossInstance implements RewindRecreatable, ObjectVisualFacing.Source {
    @Override public ObjectVisualFacing.Basis nativeFacing() {
        // This encounter owns the ship/pilot horizontal direction in its native render-status bit 0.
        return (state.renderFlags & 1) != 0 ? ObjectVisualFacing.Basis.RIGHT : ObjectVisualFacing.Basis.LEFT;
    }

    private static final Logger LOG = Logger.getLogger(AizMinibossInstance.class.getName());
    private static final int ROUTINE_INIT = 0;
    private static final int ROUTINE_WAIT_TRIGGER = 2;
    private static final int ROUTINE_WAIT = 4;
    private static final int ROUTINE_DESCEND = 6;
    private static final int ROUTINE_SWING = 8;
    private static final int ROUTINE_BREATH = 10;
    private static final int ROUTINE_HOLD = 12;
    private static final int ROUTINE_HORIZONTAL_SWING = 14;
    private static final int ROUTINE_DEFEATED = 16;

    private static final int HIT_COUNT = 6;
    private static final int COLLISION_SIZE = 0x0F;
    private static final int WAIT_AFTER_TRIGGER = 3 * 60;
    private static final int DESCEND_VEL = 0x100;
    private static final int DESCEND_TIME = 0xAF;
    private static final int SWING_PREP_TIME = 20;
    private static final int FLAME_PREP_TIME = 30;
    private static final int BREATH_CYCLE_COUNT = 8;       // ROM: move.b #8,$39(a0)
    private static final int VERTICAL_DRIFT_TIME = 0x5F;
    private static final int HOLD_TIME = 0x10;
    private static final int HORIZONTAL_CYCLE_COUNT = 4;    // ROM: move.b #4,$39(a0)
    private static final int INVULN_TIME = 0x20;
    private static final int DEFEAT_WAIT_FADE_TIMER = 0x3F;
    private static final int FLAG_PARENT_BITS = 0x38;
    private static final int FLAG_PARENT_COUNTER = 0x39;
    private static final int PARENT_BIT_BARREL_ACTIVATE = 1 << 1;
    private static final int PARENT_BIT_ALT_VERTICAL = 1 << 2;
    private static final int PARENT_BIT_ALT_HORIZONTAL = 1 << 3;

    private static final int[] BREATH_FLAME_X_OFFSETS = {-0x64, -0x54, -0x44, -0x2C};
    private static final int[] BREATH_FLAME_Y_OFFSETS = {4, 4, 4, 3};

    /** ROM: loc_68F62 custom flash — palette line 2 color indices (byte offsets $0E,$14,$16,$1C). */
    private static final int[] CUSTOM_FLASH_INDICES = {7, 10, 11, 14};
    /** ROM: loc_68F62 dark color set (bit 0 of timer set). */
    private static final int[] CUSTOM_FLASH_DARK = {0x0644, 0x0240, 0x0020, 0x0644};
    /** ROM: loc_68F62 bright color set (bit 0 of timer clear). */
    private static final int[] CUSTOM_FLASH_BRIGHT = {0x0888, 0x0AAA, 0x0EEE, 0x0AAA};

    private final AizMinibossSwingMotion swingMotion = new AizMinibossSwingMotion();

    private boolean dropStarted;
    private int waitTimer = -1;
    private WaitCallback waitCallback = WaitCallback.NONE;
    /** Callback for when the current horizontal swing count expires. */
    private HorizontalCallback horizontalCallback = HorizontalCallback.NONE;
    private boolean defeatRenderComplete;
    private boolean fatalTouchPending;
    private int defeatHandoffTimer = -1;
    /** Captured with this boss; a new spawn/respawn owns no preceding attack. */
    private int difficultyFollowupTimer = -1;
    private boolean hard;
    private int feintTicks = -1;

    private enum WaitCallback {
        NONE,
        INITIAL_DELAY_COMPLETE,
        DESCEND_COMPLETE,
        SWING_PREP_COMPLETE,
        FLAME_PREP_COMPLETE,
        VERTICAL_ARC_PREP,
        HORIZONTAL_ARC_START,
        BREATH_CYCLE_COMPLETE
    }

    private enum HorizontalCallback {
        NONE,
        HORIZONTAL_ARC_PIVOT,
        HORIZONTAL_ARC_COMPLETE
    }

    public AizMinibossInstance(ObjectSpawn spawn) {
        super(spawn, "AIZMiniboss");
    }

    @Override
    public AizMinibossInstance recreateForRewind(RewindRecreateContext ctx) {
        return new AizMinibossInstance(ctx.spawn());
    }

    @Override
    protected void initializeBossState() {
        state.routine = ROUTINE_INIT;
        state.hitCount = HIT_COUNT;
        waitTimer = -1;
        waitCallback = WaitCallback.NONE;
        horizontalCallback = HorizontalCallback.NONE;
        defeatRenderComplete = false;
        fatalTouchPending = false;
        defeatHandoffTimer = -1;
        difficultyFollowupTimer = -1;
    }

    @Override
    protected int getInitialHitCount() {
        return HIT_COUNT;
    }

    @Override
    protected int getCollisionSizeIndex() {
        return COLLISION_SIZE;
    }

    @Override
    public TouchResponseProfile getTouchResponseProfile() {
        TouchResponseProfile base = TouchResponseProfile.fromProvider(this);
        return new TouchResponseProfile(
                base.categoryDecodeMode(),
                base.continuousCallbacks(),
                base.requiresRenderFlagForTouch(),
                base.multiRegionSource(),
                base.shieldDeflectCapability(),
                base.shieldReactionFlags(),
                base.enablesPostSpecialTouchAirborneSideVelocityPreservation(),
                base.attackBouncePolicy(),
                TouchActorContextPolicy.MAIN_FULL_SIDEKICK_HURT_ONLY,
                base.stopAfterFirstOverlapPolicy());
    }

    @Override
    public boolean publishesTouchResponseListEntryThisFrame() {
        return dropStarted || GameplayRunRouting.usesPublishedRacingBehaviour(services());
    }

    @Override
    public int getCollisionFlags() {
        return publishesTouchResponseListEntryThisFrame() ? super.getCollisionFlags() : 0;
    }

    @Override
    public boolean usesCurrentTouchResponseState() {
        // Draw_And_Touch_Sprite publishes this parent after its movement
        // routine. Collision_response_list keeps the object-RAM pointer, so
        // the following player slot observes that live post-motion position
        // (sonic3k.asm:137287-137294,137327-137336,20692-20746).
        return true;
    }

    @Override
    protected void onHitTaken(int remainingHits) {
        // Behavior changes are driven by the state machine and parent flags.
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
        return -1; // Disable standard flash — custom flash via updateCustomFlash()
    }

    @Override
    public void onPlayerAttack(PlayableEntity playerEntity, TouchResponseResult result) {
        if (state.invulnerable || state.defeated) {
            return;
        }

        state.hitCount--;
        state.invulnerabilityTimer = INVULN_TIME;
        state.invulnerable = true;
        paletteFlasher.startFlash();
        services().playSfx(Sonic3kSfx.BOSS_HIT.id);
        onHitTaken(state.hitCount);

        if (state.hitCount <= 0) {
            state.hitCount = 0;
            difficultyFollowupTimer = -1;
            // Obj_AIZMiniboss dispatches its current routine, then loc_68F62
            // polls collision_flags/HP. Touch publishes the fatal HP write;
            // it does not own a delayed defeat countdown (skdisasm 044fa46,
            // sonic3k.asm:137292-137297,137831-137867).
            fatalTouchPending = true;
        }
    }

    private void commitFatalTouchPoll() {
        fatalTouchPending = false;
        state.defeated = true;
        services().gameState().addScore(1000);
        beginDefeat();
    }

    @Override
    protected void onDefeatStarted() {
        difficultyFollowupTimer = -1;
        state.routine = ROUTINE_DEFEATED;
        state.xVel = 0;
        state.yVel = 0;
        waitTimer = -1;
        waitCallback = WaitCallback.NONE;
        horizontalCallback = HorizontalCallback.NONE;

        // Clear invulnerability immediately to stop palette flash
        state.invulnerable = false;
        state.invulnerabilityTimer = 0;
        loadBossPalette(); // Restore clean boss palette colors on line 1

        // loc_68FE0 tail-calls BossDefeated_StopTimer (044fa46:137868-137869).
        stopLevelTimerOnBossDefeat();

        // loc_68FB6 creates Child6_CreateBossExplosion subtype $10 through
        // AfterCurrent. Its independent Obj_BossExpControl2 SST must continue
        // after this boss becomes EndSignControl (044fa46:137858-137869).
        spawnAfterCurrentSibling(() -> new MhzMinibossExplosionController(state.x, state.y));
        // BossDefeated_StopTimer falls through BossDefeated, which writes
        // #$3F,$2E. Wait_FadeToLevelMusic consumes 64 later own entries.
        defeatHandoffTimer = DEFEAT_WAIT_FADE_TIMER;

        // Body/arm/barrel SSTs continue their own Child_Draw*Sprite2 entries.
        // Status7 suppresses touch; only the later physical parent's $38 bit4
        // selects their pending Delete_Current operation (044fa467:178173-178197).

        // Preserve the existing final-hit attack-object cleanup separately from
        // the five component SSTs, whose routines continue through the wait.
        destroyAttackObjects();
    }

    @Override
    protected void updateBossLogic(int vIntRunCount, PlayableEntity playerEntity) {
        AbstractPlayableSprite player = (AbstractPlayableSprite) playerEntity;
        updateDifficultyFollowup();
        maintainArenaCameraLock();
        switch (state.routine) {
            case ROUTINE_INIT -> updateInit();
            case ROUTINE_WAIT_TRIGGER -> updateWaitTrigger();
            case ROUTINE_WAIT -> updateWaitOnly();
            case ROUTINE_DESCEND -> {
                // AIZMiniboss_Wait (sonic3k.asm:136856-136857) installs the drop without
                // publishing the parent. AIZMiniboss_DropMoveWaitTouch (sonic3k.asm:137349-137352)
                // first adds it on the next dispatch.
                dropStarted = true;
                updateMoveAndWait();
            }
            case ROUTINE_SWING -> updateSwingAndWait();
            case ROUTINE_BREATH -> updateBreathSwingCount();
            case ROUTINE_HOLD -> updateWaitOnly();
            case ROUTINE_HORIZONTAL_SWING -> updateHorizontalSwingCount();
            case ROUTINE_DEFEATED -> updateDefeated(vIntRunCount);
            default -> {
            }
        }
        // The native HP poll follows, rather than precedes, this routine's
        // movement/Obj_Wait work. Its fresh $3F is first decremented on the
        // next own dispatch; BossDefeated_StopTimer falls through BossDefeated
        // to write that literal word (044fa46:180900-180913).
        if (fatalTouchPending && !state.defeated) {
            commitFatalTouchPoll();
        }
        updateCustomFlash();
    }

    /**
     * ROM: loc_68F62 custom AIZ miniboss flash.
     * Writes 4 specific palette entries on palette line 1 (engine index 1),
     * alternating between dark and bright color sets every frame.
     */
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
            return;
        }
        var level = services().currentLevel();
        if (level == null || level.getPaletteCount() <= 1) {
            return;
        }
        // ROM: bit 0 of $20(a0) determines which color set
        boolean useDark = (state.invulnerabilityTimer & 1) != 0;
        int[] colors = useDark ? CUSTOM_FLASH_DARK : CUSTOM_FLASH_BRIGHT;
        S3kPaletteWriteSupport.applyColors(
                services().paletteOwnershipRegistryOrNull(),
                level,
                services().graphicsManager(),
                S3kPaletteOwners.AIZ_MINIBOSS,
                S3kPaletteOwners.PRIORITY_OBJECT_OVERRIDE,
                1,
                CUSTOM_FLASH_INDICES,
                colors);
    }

    private void updateInit() {
        hard = hardBosses(services());
        if (hard && state.hitCount == HIT_COUNT) state.hitCount = 8;
        S3kAizEventWriteSupport.setBossFlag(services(), true);
        services().gameState().setCurrentBossId(0x91);
        loadBossPalette();
        state.routine = ROUTINE_WAIT_TRIGGER;
    }

    private void updateWaitTrigger() {
        var camera = services().camera();
        int triggerX = AizZoneRuntimeState.minibossCameraX(currentPlayerCharacter());
        // AIZMiniboss_CheckCameraThreshold (sonic3k.asm:137328-137336)
        // compares the native window, not the left edge of a wider picture.
        // Stop the next scroll at that edge so a fast approach cannot
        // overshoot and snap backwards on the frame the walls close.
        int left = NativeViewportFraming.visibleLeft(triggerX, camera.getWidth());
        if (camera.getX() < left) {
            if (left != triggerX) camera.setViewportMaxX((short) left);
            return;
        }

        if (left != triggerX) camera.setViewportMaxX(Short.MAX_VALUE);
        lockArenaCamera(triggerX);
        services().fadeOutMusic();

        state.routine = ROUTINE_WAIT;
        setWait(WAIT_AFTER_TRIGGER, WaitCallback.INITIAL_DELAY_COMPLETE);
    }

    private void maintainArenaCameraLock() {
        if (state.routine < ROUTINE_WAIT) {
            return;
        }
        lockArenaCamera(AizZoneRuntimeState.minibossCameraX(currentPlayerCharacter()));
    }

    private void lockArenaCamera(int triggerX) {
        var camera = services().camera();
        // ROM AIZMiniboss_LockCameraAndFade (sonic3k.asm:136844-136850) writes both
        // Camera_min_X_pos and Camera_max_X_pos to d5 before the miniboss wait
        // and fight routines. Reasserting preserves that lock across the
        // engine's seamless AIZ1->AIZ2 reload bookkeeping.
        camera.setMinX((short) triggerX);
        camera.setMaxX((short) triggerX);
    }

    private void onInitialDelayComplete() {
        state.routine = ROUTINE_DESCEND;
        state.yVel = DESCEND_VEL;
        setWait(DESCEND_TIME, WaitCallback.DESCEND_COMPLETE);

        spawnBossComponent(() -> new AizMinibossBodyChild(this));
        spawnBossComponent(() -> new AizMinibossArmChild(this));
        for (int i = 0; i < 3; i++) {
            int barrelIndex = i;
            spawnBossComponent(() -> new AizMinibossFlameBarrelChild(this, barrelIndex, false));
        }

        S3kLevelMusicRestore.playCurrent(services(), Sonic3kMusic.MINIBOSS_S3.id);
    }

    private void onDescendComplete() {
        state.routine = ROUTINE_SWING;
        setCustomFlag(FLAG_PARENT_COUNTER, 3);
        state.yVel = 0;
        swingMotion.setup1(state);
        setWait(SWING_PREP_TIME, WaitCallback.SWING_PREP_COMPLETE);
    }

    private void onSwingPrepComplete() {
        // AIZMiniboss_SetFlameDelay sets the shared barrel activation bit only
        // for Knuckles. Each live barrel then applies its own native delay.
        if (currentPlayerCharacter() == PlayerCharacter.KNUCKLES) {
            setCustomFlag(FLAG_PARENT_BITS,
                    getCustomFlag(FLAG_PARENT_BITS) | PARENT_BIT_BARREL_ACTIVATE);
        }
        setWait(FLAME_PREP_TIME, WaitCallback.FLAME_PREP_COMPLETE);
    }

    private void onFlamePrepComplete() {
        // ROM: loc_68AFE — enter BREATH routine ($A) with Swing_UpAndDown_Count
        state.routine = ROUTINE_BREATH;
        // Hard removes one idle oscillation after firing. The barrels still
        // finish their native warning and shot sequence on the Knuckles route.
        swingMotion.setCycleCounter(hard ? BREATH_CYCLE_COUNT - 2 : BREATH_CYCLE_COUNT);
        services().playSfx(Sonic3kSfx.FLAMETHROWER_QUIET.id);
        spawnBreathFlames();
        if (hard) warnFloorFlame(0);
        // No frame timer — phase progresses via swing half-cycle counting
        waitTimer = -1;
        waitCallback = WaitCallback.NONE;
    }

    /**
     * ROM: loc_68B1C — Swing_UpAndDown_Count, beq continue, tst d1 / bmi transition.
     * Counts half-cycles of the Y oscillation. When the count expires (at a peak)
     * AND y_vel < 0 (top of swing), transitions to the vertical drift phase.
     * Once the counter goes negative, updateAndCount returns EXPIRED on every
     * subsequent peak too, so no flag is needed.
     */
    private void updateBreathSwingCount() {
        var result = swingMotion.updateAndCount(state);
        if (result == AizMinibossSwingMotion.CountResult.EXPIRED && state.yVel < 0) {
            onBreathCycleComplete();
            return;
        }
        state.applyVelocity();
    }

    /**
     * ROM: loc_68B34 — after breath swing count expires at top of oscillation.
     * Toggles vertical direction: first pass moves up → horizontal arc,
     * second pass moves down → restart attack cycle.
     */
    private void onBreathCycleComplete() {
        if (state.routine == ROUTINE_BREATH) {
            prepareDifficultyFollowup();
        }
        // ROM: loc_68B34 — routine=6, wait=$5F, toggle bit 2 of $38
        state.routine = ROUTINE_DESCEND;
        int bits = getCustomFlag(FLAG_PARENT_BITS) ^ PARENT_BIT_ALT_VERTICAL;
        setCustomFlag(FLAG_PARENT_BITS, bits);

        if ((bits & PARENT_BIT_ALT_VERTICAL) != 0) {
            // First pass: move up, then horizontal arc
            state.yVel = -DESCEND_VEL;
            setWait(VERTICAL_DRIFT_TIME, WaitCallback.VERTICAL_ARC_PREP);
        } else {
            // Second pass: move down, restart attack cycle at loc_68ACC
            state.yVel = DESCEND_VEL;
            setWait(VERTICAL_DRIFT_TIME, WaitCallback.DESCEND_COMPLETE);
        }
    }

    /** ROM: loc_68B74 → loc_68B7C — hold at top, then start horizontal swing. */
    private void onVerticalArcPrep() {
        state.routine = ROUTINE_HOLD;
        state.xVel = 0;
        state.yVel = 0;
        setWait(hard ? 10 : HOLD_TIME, WaitCallback.HORIZONTAL_ARC_START);
    }

    /**
     * ROM: loc_68B92 — enter HORIZONTAL_SWING routine ($E) with Swing_UpAndDown_Count.
     * Counter = 4, x_vel toggles direction via bit 3 of $38, Swing_Setup1 resets Y oscillation.
     */
    private void onHorizontalArcStart() {
        state.routine = ROUTINE_HORIZONTAL_SWING;
        swingMotion.setCycleCounter(HORIZONTAL_CYCLE_COUNT);

        // ROM: bchg #3,$38(a0); bne.s skip_neg; neg.w d0
        int bits = getCustomFlag(FLAG_PARENT_BITS) ^ PARENT_BIT_ALT_HORIZONTAL;
        setCustomFlag(FLAG_PARENT_BITS, bits);

        // ROM: d0=$100, if bit was 0 (now 1) → neg → x_vel=-$100 (left)
        //      if bit was 1 (now 0) → no neg → x_vel=$100 (right)
        int speed = hard ? (currentPlayerCharacter() == PlayerCharacter.KNUCKLES ? 0x10D : 0x11A)
                : DESCEND_VEL;
        state.xVel = ((bits & PARENT_BIT_ALT_HORIZONTAL) != 0) ? -speed : speed;
        swingMotion.setup1(state);
        // No frame timer — phase progresses via swing half-cycle counting
        waitTimer = -1;
        waitCallback = WaitCallback.NONE;
        horizontalCallback = HorizontalCallback.HORIZONTAL_ARC_PIVOT;
    }

    /**
     * ROM: loc_68BBC — Swing_UpAndDown_Count, bne call-callback, else MoveSprite2+Draw.
     * When the half-cycle counter expires, calls the current callback (pivot or complete).
     */
    private void updateHorizontalSwingCount() {
        if (feintTicks > 0) {
            if (--feintTicks == 12) state.renderFlags ^= 1;
            if (feintTicks == 0) onHorizontalArcPivot();
            return;
        }
        var result = swingMotion.updateAndCount(state);
        if (result == AizMinibossSwingMotion.CountResult.EXPIRED) {
            runHorizontalCallback();
            return;
        }
        state.applyVelocity();
        if (hard) {
            // Crossing faster must not push the barrel cluster into the wall or
            // change the next low pass. Coast vertically at the native bank.
            int left = AizZoneRuntimeState.minibossCameraX(currentPlayerCharacter());
            int x = Math.clamp(state.x, left + 42, left + 272);
            if (x != state.x) {
                state.x = x;
                state.xFixed = x << 16;
                state.xVel = 0;
            }
        }
    }

    /**
     * ROM: loc_68BDC — first horizontal count expired.
     * Reset counter for second pass, flip render flags (facing direction),
     * apply one frame of movement, then continue horizontal swing.
     */
    private void onHorizontalArcPivot() {
        if (hard && state.hitCount == 1 && feintTicks < 0) {
            // Fake the turn once above the centre, marking only the trailing
            // bank. The opposite landing stays clear through the return.
            feintTicks = 24;
            state.renderFlags ^= 1;
            services().playSfx(Sonic3kSfx.ALARM.id);
            warnFloorFlame(state.xVel < 0 ? 64 : -64);
            return;
        }
        swingMotion.setCycleCounter(HORIZONTAL_CYCLE_COUNT);
        state.renderFlags ^= 1;
        state.applyVelocity(); // ROM: jmp (MoveSprite2).l
        horizontalCallback = HorizontalCallback.HORIZONTAL_ARC_COMPLETE;
    }

    /**
     * ROM: loc_68BF6 → loc_68B7C — second horizontal count expired.
     * Hold briefly, then return to the breath/vertical cycle via loc_68B34.
     */
    private void onHorizontalArcComplete() {
        state.routine = ROUTINE_HOLD;
        state.xVel = 0;
        state.yVel = 0;
        setWait(hard ? 10 : HOLD_TIME, WaitCallback.BREATH_CYCLE_COMPLETE);
    }

    private void updateWaitOnly() {
        tickWait();
    }

    /**
     * ROM: loc_685FC — Swing_UpAndDown + MoveWaitTouch.
     * Used for ROUTINE_SWING (routine 8): plain swing oscillation with frame timer.
     */
    private void updateSwingAndWait() {
        swingMotion.update(state);
        state.applyVelocity();
        tickWait();
    }

    /** ROM: loc_68ABA — MoveSprite2 + Obj_Wait (no swing). */
    private void updateMoveAndWait() {
        state.applyVelocity();
        tickWait();
    }

    private void updateDefeated(int frameCounter) {
        if (defeatHandoffTimer >= 0) {
            defeatHandoffTimer--;
            if (defeatHandoffTimer < 0) {
                startDefeatHandoff();
            }
        }
    }

    private void startDefeatHandoff() {
        if (defeatRenderComplete) return;
        defeatRenderComplete = true;
        // Wait_FadeToLevelMusic (sonic3k.asm:179747-179762) allocates the
        // music owner globally. A lower slot first dispatches on the next pass.
        spawnDynamicObjectLowestFreeSlot(SongFadeTransitionInstance.toLevelMusic(Sonic3kMusic.AIZ1.id));
        var retainedHeader = S3kChildDrawParentHeader.fromBoss(this);
        int slot = ObjectLifetimeOps.detachSlotForTransfer(this);
        ObjectLifetimeOps.deleteNoRespawn(this);
        var flow = ObjectConstructionContext.construct(services(), () -> new S3kBossDefeatSignpostFlow(
                state.x, 0, S3kBossDefeatSignpostFlow.CleanupAction.RESTORE_AIZ_FIRE_PALETTE,
                0, 0, 0, 0, true, false, true));
        ObjectLifetimeOps.addReplacementAtTransferredSlot(services().objectManager(), flow, slot);
        // Native install writes fresh $77 and returns. Later own entries run
        // the wait, sign/results and DoStart's three workers. The former
        // auxiliary flow's displaced-entry/13-entry delays have no ROM owner.
        flow.retainChildDrawHeader(retainedHeader);
        flow.beginNativeReplacement(slot);
        // AIZMiniboss_SpawnEndSign (sonic3k.asm:137460-137463) installs control first.
        // CreateChild1_Normal then scans after that same physical slot, stopping on exhaustion.
        for (int index = 0; index < AizMinibossDefeatDebrisChild.COUNT; index++) {
            int fragment = index;
            var child = flow.spawnHandoffChild(
                    () -> new AizMinibossDefeatDebrisChild(state.x, state.y, fragment));
            if (child.isDestroyed()) break;
        }
    }

    private void setWait(int frames, WaitCallback callback) {
        waitTimer = frames;
        waitCallback = callback;
    }

    private void tickWait() {
        if (waitTimer < 0) {
            return;
        }
        waitTimer--;
        if (waitTimer >= 0) {
            return;
        }
        runWaitCallback();
    }

    private void runWaitCallback() {
        if (waitCallback == WaitCallback.NONE) {
            return;
        }
        WaitCallback callback = waitCallback;
        waitCallback = WaitCallback.NONE;
        switch (callback) {
            case INITIAL_DELAY_COMPLETE -> onInitialDelayComplete();
            case DESCEND_COMPLETE -> onDescendComplete();
            case SWING_PREP_COMPLETE -> onSwingPrepComplete();
            case FLAME_PREP_COMPLETE -> onFlamePrepComplete();
            case VERTICAL_ARC_PREP -> onVerticalArcPrep();
            case HORIZONTAL_ARC_START -> onHorizontalArcStart();
            case BREATH_CYCLE_COMPLETE -> onBreathCycleComplete();
            case NONE -> {
            }
        }
    }

    private void runHorizontalCallback() {
        if (horizontalCallback == HorizontalCallback.NONE) {
            return;
        }
        HorizontalCallback callback = horizontalCallback;
        horizontalCallback = HorizontalCallback.NONE;
        switch (callback) {
            case HORIZONTAL_ARC_PIVOT -> onHorizontalArcPivot();
            case HORIZONTAL_ARC_COMPLETE -> onHorizontalArcComplete();
            case NONE -> {
            }
        }
    }

    private void spawnBossComponent(java.util.function.Supplier<? extends AizMinibossComponent> factory) {
        spawnChild(factory);
    }

    private void spawnBreathFlames() {
        spawnBreathFlames(false);
    }

    private void spawnBreathFlames(boolean difficultyAttack) {
        for (int i = 0; i < BREATH_FLAME_X_OFFSETS.length; i++) {
            int flameIndex = i;
            // CreateChild1_Normal sets subtype = d2 (increments by 2): 0, 2, 4, 6
            spawnChild(() -> new AizMinibossFlameChild(
                    this,
                    BREATH_FLAME_X_OFFSETS[flameIndex],
                    BREATH_FLAME_Y_OFFSETS[flameIndex],
                    flameIndex * 2, difficultyAttack));
        }
    }

    // Hard leaves the floor intact. Probe the actual native arena, independent
    // of the widescreen inset and of the lower Knuckles room's floor height.
    private void warnFloorFlame(int offset) {
        if (state.hitCount <= 0 || getRenderer(Sonic3kObjectArtKeys.AIZ_MINIBOSS_FLAME) == null) return;
        int x = AizZoneRuntimeState.minibossCameraX(currentPlayerCharacter()) + 160 + offset;
        int top = services().camera().getY();
        int bottom = top + 224;
        for (int y = top + 48; y <= bottom; y += 8) {
            var floor = ObjectTerrainUtils.checkObjectFloor(services().levelManager(), x, y, null);
            if (floor.foundSurface()) {
                int surface = y + floor.distance();
                if (surface < top + 32 || surface > bottom) return;
                spawnChild(() -> AizMinibossFlameChild.floorWarning(this, x, surface));
                return;
            }
        }
    }

    private void prepareDifficultyFollowup() {
        var module = services().gameModule();
        AizMinibossAttackPolicy policy = module == null ? null
                : module.getGameService(AizMinibossAttackPolicy.class);
        if (policy == null || state.hitCount <= 0 || state.defeated || isDestroyed()) {
            return;
        }
        int delay = S3kDifficultyRules.followupDelayTicks(policy.followupDelayTicks(state.hitCount));
        if (delay < 0) {
            return;
        }
        var renderManager = services().renderManager();
        var renderer = renderManager == null ? null : renderManager.getRenderer(Sonic3kObjectArtKeys.AIZ_MINIBOSS);
        if (renderer == null || !renderer.isReady()) return;
        // The opted-in cue includes its same-pass child birth and holds the final
        // ROM pose for the admitted delay. Ordinary barrel flares are unchanged.
        int warnedBarrels = 0;
        java.util.ArrayList<AizMinibossBarrelShotFlareChild> admittedWarnings = new java.util.ArrayList<>(3);
        for (var child : AizMinibossComponent.family(services().objectManager(), getSlotIndex())) {
            if (child instanceof AizMinibossFlameBarrelChild barrel && !barrel.isDestroyed()
                    && warnedBarrels++ < 3) {
                var warning = spawnChild(() -> AizMinibossBarrelShotFlareChild.warning(barrel, delay));
                if (warning.getSlotIndex() >= 0) admittedWarnings.add(warning);
            }
        }
        if (admittedWarnings.size() != 3) {
            // A partially visible cue cannot authorize a later invisible wave,
            // even when slots become free again before the warning expires.
            admittedWarnings.forEach(com.openggf.level.objects.ObjectLifetimeOps::expireDynamic);
            return;
        }
        difficultyFollowupTimer = delay;
        services().playSfx(Sonic3kSfx.FLAMETHROWER_QUIET.id);
    }

    boolean difficultyAttackIsLive() {
        var module = services().gameModule();
        return getSlotIndex() >= 0 && !isDestroyed() && !state.defeated && state.hitCount > 0 && module != null
                && module.getGameService(AizMinibossAttackPolicy.class) != null;
    }

    private void updateDifficultyFollowup() {
        if (!difficultyAttackIsLive()) {
            difficultyFollowupTimer = -1;
        } else if (difficultyFollowupTimer > 0 && --difficultyFollowupTimer == 0) {
            difficultyFollowupTimer = -1;
            services().playSfx(Sonic3kSfx.FLAMETHROWER_QUIET.id);
            spawnBreathFlames(true);
        }
    }

    /**
     * Destroy all in-flight attack objects spawned by this boss.
     * Existing final-hit cleanup for attack objects. The five component controllers
     * retain their separate physical-SST routines and native bit4 retirement tail.
     */
    private void destroyAttackObjects() {
        var objectManager = services().objectManager();
        if (objectManager == null) {
            return;
        }
        for (var obj : objectManager.getActiveObjects()) {
            if (obj instanceof AizMinibossBarrelShotChild attack) {
                attack.setDestroyed(true);
            } else if (obj instanceof AizMinibossFlameChild flame) {
                flame.setDestroyed(true);
            } else if (obj instanceof AizMinibossImpactFlameChild impact) {
                impact.setDestroyed(true);
            } else if (obj instanceof AizMinibossNapalmProjectile napalm) {
                napalm.setDestroyed(true);
            } else if (obj instanceof AizMinibossBarrelShotFlareChild flare) {
                flare.setDestroyed(true);
            }
        }
    }

    private void loadBossPalette() {
        try {
            byte[] line = services().rom().readBytes(
                    Sonic3kConstants.PAL_AIZ_MINIBOSS_ADDR, 32);
            S3kPaletteWriteSupport.applyLine(
                    services().paletteOwnershipRegistryOrNull(),
                    services().currentLevel(),
                    services().graphicsManager(),
                    S3kPaletteOwners.AIZ_MINIBOSS,
                    S3kPaletteOwners.PRIORITY_OBJECT_OVERRIDE,
                    1,
                    line);
        } catch (Exception e) {
            LOG.fine(() -> "AizMinibossInstance.loadBossPalette: " + e.getMessage());
        }
    }

    private PlayerCharacter currentPlayerCharacter() {
        return S3kRuntimeStates.resolvePlayerCharacter(
                services().zoneRuntimeRegistry(),
                services().configuration());
    }

    @Override
    public void appendRenderCommands(List<GLCommand> commands) {
        if (isDestroyed() || state.routine < ROUTINE_DESCEND || defeatRenderComplete) {
            return;
        }
        ObjectRenderManager renderManager = services().renderManager();
        if (renderManager == null) {
            return;
        }
        PatternSpriteRenderer renderer = renderManager.getRenderer(Sonic3kObjectArtKeys.AIZ_MINIBOSS);
        if (renderer == null || !renderer.isReady()) {
            return;
        }
        boolean hFlip = (state.renderFlags & 1) != 0;
        renderer.drawFrameIndex(0, state.x, state.y, hFlip, false);
    }

    @Override
    public boolean isHighPriority() {
        // ROM: make_art_tile(ArtTile_AIZMiniboss,1,1) — priority bit = 1
        return true;
    }

    @Override
    public String traceDebugDetails() {
        var camera = services().camera();
        var gameState = services().gameState();
        return String.format("r=%02X hp=%d inv=%s it=%d wait=%d fatal=%s def=%s done=%s boss=%04X end=%s flag=%s cam=%04X min=%04X max=%04X",
                state.routine & 0xFF,
                state.hitCount,
                state.invulnerable,
                state.invulnerabilityTimer,
                waitTimer,
                fatalTouchPending,
                state.defeated,
                defeatRenderComplete,
                gameState.getCurrentBossId(),
                gameState.isEndOfLevelActive(),
                gameState.isEndOfLevelFlag(),
                camera.getX() & 0xFFFF,
                camera.getMinX() & 0xFFFF,
                camera.getMaxX() & 0xFFFF);
    }

    @Override
    public boolean isPersistent() {
        // Dynamic_resize spawns the boss offscreen, then Obj_AIZMiniboss waits
        // for the later camera trigger before it appears.
        return true;
    }

    /** A live fight cannot survive a seamless reload; the later native control is a replacement owner. */
    @Override
    public void onCarriedAcrossSeamlessTransition(int offsetX, int offsetY) {
        difficultyFollowupTimer = -1;
        for (var child : AizMinibossComponent.family(services().objectManager(), getSlotIndex())) {
            ObjectLifetimeOps.destroyBossChildLatched(child);
        }
        childComponents.clear();
        ObjectLifetimeOps.destroyLatched(this);
    }

    @Override
    public int getPriorityBucket() {
        // ROM: ObjDat_AIZMiniboss priority $0200 → $200/$80 = bucket 4
        return 4;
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
