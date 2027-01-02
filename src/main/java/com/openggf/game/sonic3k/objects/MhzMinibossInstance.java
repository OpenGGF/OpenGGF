package com.openggf.game.sonic3k.objects;

import com.openggf.level.objects.ObjectVisualFacing;
import com.openggf.game.PlayableEntity;
import com.openggf.game.PlayerCharacter;
import com.openggf.game.sonic3k.S3kPaletteOwners;
import com.openggf.game.sonic3k.S3kPaletteWriteSupport;
import com.openggf.game.sonic3k.Sonic3kLevelEventManager;
import com.openggf.game.sonic3k.Sonic3kObjectArtKeys;
import com.openggf.game.sonic3k.Sonic3kObjectArtProvider;
import com.openggf.game.sonic3k.audio.Sonic3kMusic;
import com.openggf.game.sonic3k.audio.Sonic3kSfx;
import com.openggf.game.sonic3k.constants.Sonic3kConstants;
import com.openggf.game.sonic3k.resources.S3kRuntimeArtCoordinator;
import com.openggf.game.sonic3k.runtime.S3kZoneRuntimeState;
import com.openggf.graphics.GLCommand;
import com.openggf.level.objects.ObjectConstructionContext;
import com.openggf.level.objects.ObjectLifetimeOps;
import com.openggf.level.objects.ObjectServices;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.RomWorldPositionedObject;
import com.openggf.level.objects.SpawnRewindRecreatable;
import com.openggf.game.zone.ZoneRuntimeState;
import com.openggf.level.objects.boss.AbstractBossInstance;
import com.openggf.level.render.PatternSpriteRenderer;
import com.openggf.physics.ObjectTerrainUtils;
import com.openggf.physics.TerrainCheckResult;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.List;

import static com.openggf.game.mutators.LevelMutatorPolicyAccess.hardBosses;

/**
 * S3K SKL object $92 - MHZ Act 1 miniboss.
 *
 * <p>ROM reference: {@code Obj_MHZMiniboss}. This follows the ROM boss
 * routine table, hit handling, defeat explosion controller, and act-end
 * signpost handoff while reusing the engine's shared boss touch-response path.
 */
public final class MhzMinibossInstance extends AbstractBossInstance implements SpawnRewindRecreatable, RomWorldPositionedObject, ObjectVisualFacing.Source {
    @Override public ObjectVisualFacing.Basis nativeFacing() {
        // The fixed frontal machine and its tree/axe attack geometry have no native horizontal-facing state.
        return ObjectVisualFacing.Basis.NON_DIRECTIONAL;
    }

    private static final int HIT_COUNT = 6;
    private static final int COLLISION_SIZE = 0x0F;
    // Collision response size $0F resolves to a $18-pixel Y radius in
    // Touch_Sizes. ObjCheckFloorDist probes y_pos+y_radius, not the size index.
    private static final int FLOOR_COLLISION_RADIUS = 0x18;
    private static final int PRIORITY_BUCKET = 4; // ObjDat_MHZMiniboss priority $200
    private static final int INIT_X_CAMERA_OFFSET = 0x110;
    private static final int INIT_Y_CAMERA_OFFSET = -0x78;
    private static final int INIT_Y_VELOCITY = 0x100;
    private static final int INIT_TIMER = 0x97;
    private static final int RENDER_WIDTH_PIXELS = 0x48;
    private static final int RENDER_HEIGHT_PIXELS = 0x40;
    private static final int FIRST_SWING_Y_VELOCITY = 0x80;
    private static final int FIRST_SWING_ACCELERATION = 0x10;
    private static final int CHOPPING_CALLBACK_COMMAND = 0xF4;
    // loc_845E4: re-point the script base by a signed relative offset, then fall through to $FC.
    private static final int SCRIPT_JUMP_COMMAND = 0xF8;
    // loc_845F2: re-emit the frame/delay pair at the (possibly just re-pointed) script base.
    private static final int SCRIPT_REPEAT_BASE_COMMAND = 0xFC;
    private static final int[] CHOPPING_SCRIPT = {
            0x04, 0x27,
            0x04, 0x27,
            0x07, 0x02,
            0x09, 0x02,
            0x0C, 0x02,
            0x0D, 0x3B,
            0x0B, 0x02,
            0x09, 0x02,
            0x07, 0x02,
            0x04, 0x27,
            CHOPPING_CALLBACK_COMMAND
    };
    private static final int[] FINAL_STUCK_SCRIPT = {
            0x04, 0x27,
            0x04, 0x27,
            0x07, 0x02,
            0x09, 0x02,
            0x0C, 0x02,
            0x0D, 0x27,
            0x10, 0x03,
            0x11, 0x07,
            0x12, 0x07,
            0x11, 0x07,
            0x12, 0x07,
            0x11, 0x07,
            0x12, 0x07,
            0x11, 0x07,
            0x12, 0x07,
            0x11, 0x07,
            0x12, 0x31,
            CHOPPING_CALLBACK_COMMAND
    };
    private static final int[] FINAL_LAUNCH_SCRIPT = {
            0x0A, 0x03,
            0x0A, 0x03,
            0x08, 0x03,
            0x06, 0x03,
            0xF8, 0x0A,
            0x06, 0x7F,
            0x06, 0x7F,
            0xFC
    };
    private static final int[] FINAL_RETURN_WAIT_SCRIPT = {
            0x05, 0x7F,
            0x05, 0x7F,
            0xFC
    };
    private static final int[] FINAL_ESCAPE_SCRIPT = {
            0x0F, 0x31,
            0x0F, 0x31,
            0x13, 0x04,
            0x14, 0x04,
            0x15, 0x04,
            CHOPPING_CALLBACK_COMMAND
    };
    private static final int[] FINAL_CAMERA_RISE_SCRIPT = {
            0x00, 0x0B,
            0x01, 0x05,
            0x02, 0x05,
            0x03, 0x0B,
            0x02, 0x05,
            0x01, 0x05,
            0xFC
    };
    private static final int SCRATCH_2E = 0x2E;
    private static final int SCRATCH_38 = 0x38;
    private static final int SCRATCH_39 = 0x39;
    private static final int SCRATCH_3A = 0x3A;
    private static final int SCRATCH_3C = 0x3C;
    private static final int SCRATCH_3E = 0x3E;
    private static final int SCRATCH_40 = 0x40;
    private static final int SCRATCH_42 = 0x42;
    private static final int ROUTINE_WAIT_AND_FALL = 2;
    private static final int ROUTINE_FIRST_SWING = 4;
    private static final int ROUTINE_HORIZONTAL_DASH_WAIT = 6;
    private static final int ROUTINE_OFFSCREEN_DASH_WAIT = 8;
    private static final int ROUTINE_DECELERATION_DASH = 0x0A;
    private static final int ROUTINE_CAMERA_APPROACH_SWING = 0x0C;
    private static final int ROUTINE_CHOPPING = 0x0E;
    private static final int ROUTINE_SWING_PEAK_WAIT = 0x10;
    private static final int ROUTINE_FALL_RECOVERY_WAIT = 0x12;
    private static final int ROUTINE_FINAL_STUCK_ANIMATION = 0x14;
    private static final int ROUTINE_FINAL_STUCK_LAUNCH = 0x16;
    private static final int ROUTINE_FINAL_BOUNCE_THRESHOLD = 0x18;
    private static final int ROUTINE_FINAL_WAIT_BEFORE_RETURN = 0x1A;
    private static final int ROUTINE_FINAL_RETURN_BOUNCE = 0x1C;
    private static final int ROUTINE_FINAL_RETURN_WAIT = 0x1E;
    private static final int ROUTINE_FINAL_ESCAPE_SWING = 0x20;
    private static final int ROUTINE_FINAL_ESCAPE_ANIMATE = 0x22;
    private static final int ROUTINE_FINAL_ESCAPE_WAIT = 0x24;
    private static final int ROUTINE_FINAL_ESCAPE_SIGNAL_SWING = 0x26;
    private static final int ROUTINE_FINAL_ESCAPE_CAMERA_RISE = 0x28;
    private static final int ROUTINE_FINAL_ESCAPE_CAMERA_WAIT = 0x2A;
    private static final int ROUTINE_FINAL_ESCAPE_UPWARD = 0x2C;
    private static final int ROUTINE_FINAL_ESCAPE_RETURN_WAIT = 0x2E;

    private boolean cameraInitPending;
    private boolean hard;
    private boolean delayedCut;
    private boolean holdingAxe;
    private int lowOpening;
    private int mappingFrame;
    private int animFrame;
    private int animFrameTimer;
    // ROM $30(a0): the active raw-animation script's base pointer. Normally the script's own
    // origin (0), but the $F8 command re-points it, and that re-point persists across calls
    // until the next Set_Raw_Animation-equivalent reset (a fresh script switch).
    private int scriptBase;
    private boolean defeatDispatchPending;
    private boolean defeatHandoffQueued;
    private static final int[] DAMAGE_FLASH_INDICES = {7, 11, 13, 14};
    private static final int[] DAMAGE_FLASH_NORMAL = {0x224, 0x222, 0xA64, 0x642};
    private static final int[] DAMAGE_FLASH_BRIGHT = {0xAAA, 0xEEE, 0x888, 0x666};

    private boolean paletteLoaded;

    public MhzMinibossInstance(ObjectSpawn spawn) {
        super(spawn, "MHZMiniboss");
    }

    @Override
    protected void initializeBossState() {
        state.x = spawn.x();
        state.y = spawn.y();
        state.xFixed = state.x << 16;
        state.yFixed = state.y << 16;
        state.hitCount = HIT_COUNT;
        state.routine = 0;
        state.yVel = INIT_Y_VELOCITY;
        mappingFrame = 0;
        animFrame = 0;
        animFrameTimer = 0;
        scriptBase = 0;
        paletteLoaded = false;
        defeatDispatchPending = false;
        defeatHandoffQueued = false;
        setCustomFlag(SCRATCH_2E, INIT_TIMER);
        setCustomFlag(SCRATCH_42, 5);
        cameraInitPending = true;
    }

    @Override
    protected void updateBossLogic(int vIntRunCount, PlayableEntity player) {
        if (state.defeated && !defeatDispatchPending) {
            updateDefeatHandoff();
            return;
        }
        boolean appliedCameraInit = applyPendingCameraInit(vIntRunCount);
        if (!appliedCameraInit) {
            updateEncounterRoutine();
            if (lowOpening > 0 && !state.defeated) {
                // Ease down during the follow-through, then return to the
                // same swing before either character's next scripted move.
                int dy = lowOpening > 36 ? 1 : lowOpening <= 12 ? -1 : 0;
                state.yFixed += dy << 16;
                state.updatePositionFromFixed();
                lowOpening--;
            }
        }
        if (defeatDispatchPending) {
            installDefeatWait();
        } else if (!appliedCameraInit) {
            updateDamageFlash();
        }
    }

    private void updateEncounterRoutine() {
        if (state.routine == ROUTINE_WAIT_AND_FALL) {
            updateWaitAndFall();
        } else if (state.routine == ROUTINE_FIRST_SWING) {
            updateFirstSwing();
        } else if (state.routine == ROUTINE_HORIZONTAL_DASH_WAIT) {
            updateHorizontalDashWait();
        } else if (state.routine == ROUTINE_OFFSCREEN_DASH_WAIT) {
            updateOffscreenDashWait();
        } else if (state.routine == ROUTINE_DECELERATION_DASH) {
            updateDecelerationDash();
        } else if (state.routine == ROUTINE_CAMERA_APPROACH_SWING) {
            updateCameraApproachSwing();
        } else if (state.routine == ROUTINE_CHOPPING) {
            updateChoppingAnimation();
        } else if (state.routine == ROUTINE_SWING_PEAK_WAIT) {
            updateSwingPeakWait();
        } else if (state.routine == ROUTINE_FALL_RECOVERY_WAIT) {
            updateFallRecoveryWait();
        } else if (state.routine == ROUTINE_FINAL_STUCK_ANIMATION) {
            updateFinalStuckAnimation();
        } else if (state.routine == ROUTINE_FINAL_STUCK_LAUNCH) {
            updateFinalStuckLaunch();
        } else if (state.routine == ROUTINE_FINAL_BOUNCE_THRESHOLD) {
            updateFinalBounceThreshold();
        } else if (state.routine == ROUTINE_FINAL_WAIT_BEFORE_RETURN) {
            updateFinalWaitBeforeReturn();
        } else if (state.routine == ROUTINE_FINAL_RETURN_BOUNCE) {
            updateFinalReturnBounce();
        } else if (state.routine == ROUTINE_FINAL_RETURN_WAIT) {
            updateFinalReturnWait();
        } else if (state.routine == ROUTINE_FINAL_ESCAPE_SWING) {
            updateFinalEscapeSwing();
        } else if (state.routine == ROUTINE_FINAL_ESCAPE_ANIMATE) {
            updateFinalEscapeAnimate();
        } else if (state.routine == ROUTINE_FINAL_ESCAPE_WAIT) {
            updateFinalEscapeWait();
        } else if (state.routine == ROUTINE_FINAL_ESCAPE_SIGNAL_SWING) {
            updateFinalEscapeSignalSwing();
        } else if (state.routine == ROUTINE_FINAL_ESCAPE_CAMERA_RISE) {
            updateFinalEscapeCameraRise();
        } else if (state.routine == ROUTINE_FINAL_ESCAPE_CAMERA_WAIT) {
            updateFinalEscapeCameraWait();
        } else if (state.routine == ROUTINE_FINAL_ESCAPE_UPWARD) {
            updateFinalEscapeUpward();
        } else if (state.routine == ROUTINE_FINAL_ESCAPE_RETURN_WAIT) {
            updateFinalEscapeReturnWait();
        }
    }

    @Override
    protected boolean usesBaseHitHandler() {
        return false;
    }

    private void updateDamageFlash() {
        if (!state.invulnerable || state.defeated) {
            return;
        }
        // sub_75D80 calls sub_75DF4 after movement, reading $20 bit 0 BEFORE
        // decrement. word_75E02 / word_75E0A select these four line-1 colours.
        S3kPaletteWriteSupport.applyColors(
                services().paletteOwnershipRegistryOrNull(), services().currentLevel(),
                services().graphicsManager(), S3kPaletteOwners.MHZ_MINIBOSS,
                S3kPaletteOwners.PRIORITY_OBJECT_OVERRIDE, 1,
                DAMAGE_FLASH_INDICES,
                (state.invulnerabilityTimer & 1) == 0 ? DAMAGE_FLASH_BRIGHT : DAMAGE_FLASH_NORMAL);
        if (--state.invulnerabilityTimer == 0) {
            // The final (odd) update already wrote the ROM's normal colours.
            state.invulnerable = false;
        }
    }

    @Override
    public boolean isPersistent() {
        // Obj_MHZMiniboss -> loc_751E2 ends in Draw_And_Touch_Sprite.
        // It has no distance-based deletion; its dash/return phases leave
        // the screen while the encounter and execution slot remain live.
        return true;
    }

    @Override
    protected int getInitialHitCount() {
        return HIT_COUNT;
    }

    @Override
    public void refreshPostCameraRenderState() {
        // Draw_And_Touch_Sprite updates render_flags bit 7 after the object's
        // routine. Routine $08 deliberately waits at x=$4428 until camera
        // scrolling brings the boss back inside ObjDat_MHZMiniboss's $48/$40
        // render bounds, then observes the latched bit on the next dispatch
        // (sonic3k.asm:155658-155666, 155769-155800, 156844-156849).
        if (isWithinRenderSpriteBounds(RENDER_WIDTH_PIXELS, RENDER_HEIGHT_PIXELS)) {
            state.renderFlags |= 0x80;
        } else {
            state.renderFlags &= ~0x80;
        }
    }

    @Override
    public String traceDebugDetails() {
        return String.format("r=%02X vel=%04X,%04X wait=%04X rf=%02X",
                state.routine & 0xFF,
                state.xVel & 0xFFFF,
                state.yVel & 0xFFFF,
                getCustomFlag(SCRATCH_2E) & 0xFFFF,
                state.renderFlags & 0xFF);
    }

    @Override
    protected void onHitTaken(int remainingHits) {
        // Disable the shared single-colour flasher; sub_75D80 owns the four-colour
        // flash through the rewind-captured invulnerability counter.
        paletteFlasher.stopFlash();
    }

    @Override
    protected void onDefeatStarted() {
        state.invulnerable = false;
        state.invulnerabilityTimer = 0;
        // Touch_Enemy_Part2 tail-calls BossDefeated when collision_property
        // reaches zero. BossDefeated writes $2E=$3F before loc_75DCC installs
        // Wait_FadeToLevelMusic; that shared waiter uses subq/bmi, so $0000 is
        // still a retained boss-frame and the callback runs on the 64th
        // decrement (sonic3k.asm:156778-156806,179747-179765,180910-180917).
        setCustomFlag(SCRATCH_2E, 0x3F);
        defeatDispatchPending = true;
    }

    @Override
    protected int getCollisionSizeIndex() {
        return COLLISION_SIZE;
    }

    @Override
    public boolean participatesInLevelRepeatOffset() {
        return true;
    }

    @Override
    public void applyLevelRepeatOffset(int offsetX, int offsetY) {
        offsetNativePositionWordsPreserveSubpixel(offsetX, offsetY);
    }

    @Override
    public void offsetNativePositionWordsPreserveSubpixel(int offsetX, int offsetY) {
        state.x = (state.x + offsetX) & 0xFFFF;
        state.y = (state.y + offsetY) & 0xFFFF;
        state.xFixed += offsetX << 16;
        state.yFixed += offsetY << 16;
    }

    @Override
    protected boolean usesDefeatSequencer() {
        return false;
    }

    @Override
    protected int getBossHitSfxId() {
        return Sonic3kSfx.BOSS_HIT.id;
    }

    @Override
    protected int getBossExplosionSfxId() {
        return Sonic3kSfx.EXPLODE.id;
    }

    @Override
    public void appendRenderCommands(List<GLCommand> commands) {
        PatternSpriteRenderer renderer = getRenderer(Sonic3kObjectArtKeys.MHZ_MINIBOSS);
        if (renderer == null) {
            return;
        }
        renderer.drawFrameIndex(mappingFrame, state.x, state.y, false, false);
    }

    @Override
    public int getPriorityBucket() {
        return PRIORITY_BUCKET;
    }

    int getMappingFrameForChildSprites() {
        return mappingFrame;
    }

    private boolean applyPendingCameraInit(int vIntRunCount) {
        if (!cameraInitPending) {
            return false;
        }
        ObjectServices svc = tryServices();
        if (svc == null || svc.camera() == null) {
            return false;
        }
        hard = hardBosses(svc);
        if (hard) state.hitCount = 8;

        // loc_75220's $110 is relative to the native 320px camera origin.
        // Use that same world-space origin for approach and escape below;
        // using the widened view's left edge moves the encounter left by its inset.
        state.x = nativeCameraX(svc) + INIT_X_CAMERA_OFFSET;
        state.y = (svc.camera().getY() & 0xFFFF) + INIT_Y_CAMERA_OFFSET;
        state.xFixed = state.x << 16;
        state.yFixed = state.y << 16;
        state.yVel = INIT_Y_VELOCITY;
        setCustomFlag(SCRATCH_2E, INIT_TIMER);
        setCustomFlag(SCRATCH_42, 5);
        // loc_75220 copies the full V_int_run_count long before creating its flames
        // (sonic3k.asm:155713-155725).
        svc.rng().setSeed(Integer.toUnsignedLong(vIntRunCount));
        // loc_75220 (sonic3k.asm:155713-155717).
        if (svc.gameState() != null) svc.gameState().setHostedBossArena(true);
        if (svc.levelEventProvider() instanceof Sonic3kLevelEventManager manager) {
            manager.setBossFlag(true);
        }
        spawnChild(() -> new MhzMinibossFlameInstance(this, 0));
        spawnChild(() -> new MhzMinibossFlameInstance(this, 1));
        // ROM loc_75220 (sonic3k.asm:155725-155728) does NOT play the miniboss
        // music directly: it AllocateObjects an Obj_Song_Fade_Transition with
        // subtype = mus_Miniboss, which fades the zone track over 90 frames
        // (Obj_Song_Fade_Transition, :180414) before swapping to the boss track.
        // Playing it instantly gave the miniboss music no time to fade in.
        spawnFreeChild(() -> SongFadeTransitionInstance.transitionTo(Sonic3kMusic.MINIBOSS_S3.id));
        queueMinibossArt(svc);
        // loc_7529E loads PLC_MHZMiniboss_Explosion (ArtTile_BossExplosion2).
        // Use the existing ROM-backed shared sheet path, also used by MHZ2.
        if (svc.renderManager() != null
                && Sonic3kObjectArtProvider.of(svc.renderManager().getArtProvider()) instanceof Sonic3kObjectArtProvider artProvider) {
            artProvider.ensureBossExplosionArtLoaded();
        }
        loadBossPalette();
        state.routine = ROUTINE_WAIT_AND_FALL;
        cameraInitPending = false;
        return true;
    }

    private void queueMinibossArt(ObjectServices services) {
        // loc_7529E (sonic3k.asm:155730-155738) submits body then log
        // before loading the explosion PLC and palette. The global FIFO
        // owns DMA and retirement independently of the boss slot.
        try {
            queueMinibossModule(services, Sonic3kConstants.ART_KOSM_MHZ_MINIBOSS_ADDR,
                    Sonic3kConstants.ARTTILE_MHZ_MINIBOSS);
            queueMinibossModule(services, Sonic3kConstants.ART_KOSM_MHZ_MINIBOSS_LOG_ADDR,
                    Sonic3kConstants.ARTTILE_MHZ_MINIBOSS_LOG);
        } catch (IOException failure) {
            throw new UncheckedIOException("Unable to submit MHZ miniboss art", failure);
        }
    }

    private static void queueMinibossModule(ObjectServices services, int source, int tile) throws IOException {
        if (!S3kRuntimeArtCoordinator.queueGlobalPatternModule(services, source, tile * 32)) {
            throw new IllegalStateException("MHZ miniboss module FIFO rejected ROM source $"
                    + Integer.toHexString(source));
        }
    }

    /**
     * ROM: {@code lea Pal_MHZMiniboss(pc),a1 / jsr PalLoad_Line1} during
     * {@code Obj_MHZMiniboss} setup (sonic3k.asm:155734-155735). S&K-side ROM
     * offset 0x075F28 was verified by searching the 32-byte palette payload.
     */
    private void loadBossPalette() {
        if (paletteLoaded) {
            return;
        }
        try {
            byte[] line = services().rom().readBytes(Sonic3kConstants.PAL_MHZ_MINIBOSS_ADDR, 32);
            S3kPaletteWriteSupport.applyLine(
                    services().paletteOwnershipRegistryOrNull(),
                    services().currentLevel(),
                    services().graphicsManager(),
                    S3kPaletteOwners.MHZ_MINIBOSS,
                    S3kPaletteOwners.PRIORITY_OBJECT_OVERRIDE,
                    1,
                    line);
            paletteLoaded = true;
        } catch (Exception ignored) {
            // Palette loading is best-effort for partial object-unit harnesses.
        }
    }

    private void updateWaitAndFall() {
        state.applyVelocity();
        int timer = getCustomFlag(SCRATCH_2E) - 1;
        setCustomFlag(SCRATCH_2E, timer);
        if (timer < 0) {
            setupFirstSwingState();
        }
    }

    private void setupFirstSwingState() {
        state.routine = ROUTINE_FIRST_SWING;
        state.yVel = 0;
        setCustomFlag(SCRATCH_3A, state.x & 0xFF);
        setCustomFlag(SCRATCH_3C, state.y);
        setCustomFlag(SCRATCH_39, 3);
        setupSwingVelocity();
    }

    private void updateFirstSwing() {
        if (swingUpAndDownCount()) {
            setupHorizontalDashWait();
            return;
        }
        state.applyVelocity();
    }

    private boolean swingUpAndDownCount() {
        boolean reachedPeak = swingUpAndDown();
        if (!reachedPeak) {
            return false;
        }

        int count = getCustomFlag(SCRATCH_39) - 1;
        setCustomFlag(SCRATCH_39, count);
        return count < 0;
    }

    private boolean swingUpAndDown() {
        int flags = getCustomFlag(SCRATCH_38);
        int acceleration = getCustomFlag(SCRATCH_40);
        int velocity = state.yVel;
        int maxVelocity = getCustomFlag(SCRATCH_3E);
        boolean reachedPeak = false;

        if ((flags & 1) != 0) {
            velocity += acceleration;
            if (velocity >= maxVelocity) {
                flags &= ~1;
                velocity -= acceleration;
                reachedPeak = true;
            }
        } else {
            velocity -= acceleration;
            if (velocity <= -maxVelocity) {
                flags |= 1;
                velocity += acceleration;
                reachedPeak = true;
            }
        }

        state.yVel = velocity;
        setCustomFlag(SCRATCH_38, flags);
        return reachedPeak;
    }

    private void setupHorizontalDashWait() {
        state.routine = ROUTINE_HORIZONTAL_DASH_WAIT;
        state.y = getCustomFlag(SCRATCH_3C);
        state.yFixed = state.y << 16;
        state.xVel = 0x400;
        state.yVel = 0;
        setCustomFlag(SCRATCH_2E, 0x1F);
    }

    private void updateHorizontalDashWait() {
        state.applyVelocity();
        int timer = getCustomFlag(SCRATCH_2E) - 1;
        setCustomFlag(SCRATCH_2E, timer);
        if (timer < 0) {
            setupOffscreenDashWait();
        }
    }

    private void setupOffscreenDashWait() {
        state.routine = ROUTINE_OFFSCREEN_DASH_WAIT;
        mappingFrame = 5;
        setCustomFlag(SCRATCH_2E, 0x4F);

        ObjectServices svc = tryServices();
        if (svc != null && svc.camera() != null) {
            // Publishing the target and installing its native worker are one
            // operation; the allocated worker owns boundary easing even if
            // its slot was already visited this frame.
            svc.camera().claimCustomMaxXBoundaryEasing();
            svc.camera().setMaxXTarget((short) 0x6000);
            // loc_75356 uses AllocateObject for loc_75E1A after publishing
            // the $6000 target. The allocated slot determines its first dispatch.
            // That worker owns Camera_max_X_pos and advances it by $4000 in
            // 16.16 fixed point until Camera_stored_max_X_pos is reached
            // (sonic3k.asm:155782-155790, 156823-156840).
            spawnFreeChild(() -> new S3kIncLevelEndXGradualInstance(state.x, state.y));
        }
    }

    private void updateOffscreenDashWait() {
        if ((state.renderFlags & 0x80) == 0) {
            return;
        }

        state.applyVelocity();
        int timer = getCustomFlag(SCRATCH_2E) - 1;
        setCustomFlag(SCRATCH_2E, timer);
        if (timer < 0) {
            setupDecelerationDash();
        }
    }

    private void setupDecelerationDash() {
        state.routine = ROUTINE_DECELERATION_DASH;
        mappingFrame = 4;
        state.x += 2;
        state.xFixed += 2 << 16;
    }

    private void updateDecelerationDash() {
        state.xVel -= 0x20;
        if (state.xVel == 0) {
            setupCameraApproachSwing();
            return;
        }
        state.applyVelocity();
    }

    private void setupCameraApproachSwing() {
        state.routine = ROUTINE_CAMERA_APPROACH_SWING;
        state.x = (state.x & 0xFF00) | (getCustomFlag(SCRATCH_3A) & 0xFF);
        state.xFixed = state.x << 16;
        state.xVel = 0;
        setupSwingVelocity();
    }

    private void setupSwingVelocity() {
        setCustomFlag(SCRATCH_3E, FIRST_SWING_Y_VELOCITY);
        state.yVel = FIRST_SWING_Y_VELOCITY;
        setCustomFlag(SCRATCH_40, FIRST_SWING_ACCELERATION);
        setCustomFlag(SCRATCH_38, getCustomFlag(SCRATCH_38) & ~1);
    }

    private void updateCameraApproachSwing() {
        swingUpAndDown();
        state.applyVelocity();

        ObjectServices svc = tryServices();
        if (svc != null && svc.camera() != null
                && state.x - nativeCameraX(svc) <= INIT_X_CAMERA_OFFSET) {
            setupChoppingAnimation();
        }
    }

    private void setupChoppingAnimation() {
        state.routine = ROUTINE_CHOPPING;
        animFrame = 0;
        animFrameTimer = 0;
        scriptBase = 0;
    }

    private void updateChoppingAnimation() {
        swingUpAndDown();
        state.applyVelocity();
        int animateResult = animateChop(CHOPPING_SCRIPT, true);
        if (animateResult == 1 && animFrame == 0x0A) {
            setCustomFlag(SCRATCH_42, getCustomFlag(SCRATCH_42) - 1);
            ObjectServices svc = tryServices();
            if (svc != null) {
                svc.playSfx(Sonic3kSfx.CHOP_TREE.id);
            }
        }
    }

    private int animateChop(int[] script, boolean runCallback) {
        int result = animateRawMultiDelay(script, runCallback);
        if (!hard || result != 1) return result;
        // Keep every drawing and the single tree-frame change at $0A.
        // Shorten both nine-tick arcs by one tick and trim the recovery.
        if (mappingFrame == 9) animFrameTimer--;
        if (script == CHOPPING_SCRIPT && (animFrame == 0x0A || animFrame == 0x12)) {
            animFrameTimer -= 6;
        }
        if (animFrame == 4 && state.hitCount == 1 && !delayedCut) {
            delayedCut = true;
            holdingAxe = true;
            animFrameTimer += 24;
            services().playSfx(Sonic3kSfx.CHOP_STUCK.id);
        }
        if (animFrame == 0x0A && holdingAxe) {
            // If the last trunk section is already stuck, preserve the
            // native launch. Never conjure a chip after the tree is spent.
            holdingAxe = false;
            lowOpening = 48;
        }
        return result;
    }

    private int animateRawMultiDelay(int[] script) {
        return animateRawMultiDelay(script, true);
    }

    private int animateRawMultiDelay(int[] script, boolean runCallback) {
        animFrameTimer--;
        if (animFrameTimer >= 0) {
            return 0;
        }

        animFrame += 2;
        int command = script[scriptBase + animFrame] & 0xFF;
        if (command < 0x80) {
            mappingFrame = command;
            animFrameTimer = script[scriptBase + animFrame + 1] & 0xFF;
            return 1;
        }

        if (command == SCRIPT_JUMP_COMMAND) {
            // loc_845E4: script[scriptBase + animFrame + 1] is a signed relative offset added to
            // the CURRENT script base (not the command's own position), and the new base persists
            // in scriptBase (ROM $30(a0)) for subsequent calls. Falls through to loc_845F2 ($FC)
            // to emit the frame/delay pair now sitting at the re-pointed base.
            int offset = (byte) script[scriptBase + animFrame + 1];
            scriptBase += offset;
            command = SCRIPT_REPEAT_BASE_COMMAND;
        }

        if (command == SCRIPT_REPEAT_BASE_COMMAND) {
            // loc_845F2: re-emit the frame/delay pair sitting at the script base (unchanged for a
            // bare $FC, or freshly re-pointed by a preceding $F8), looping the animation there.
            mappingFrame = script[scriptBase] & 0xFF;
            animFrameTimer = script[scriptBase + 1] & 0xFF;
            animFrame = 0;
            return 1;
        }

        animFrame = 0;
        if (command == CHOPPING_CALLBACK_COMMAND) {
            if (runCallback) {
                runRawAnimationCallback();
            }
            return -1;
        }
        return 0;
    }

    private void runRawAnimationCallback() {
        setupSwingPeakWait();
    }

    private void setupSwingPeakWait() {
        state.routine = ROUTINE_SWING_PEAK_WAIT;
    }

    private void updateSwingPeakWait() {
        if (swingUpAndDown()) {
            setupFallRecoveryWait();
            return;
        }
        state.applyVelocity();
    }

    private void setupFallRecoveryWait() {
        state.routine = ROUTINE_FALL_RECOVERY_WAIT;
        state.yVel = 0x200;
        if (getCustomFlag(SCRATCH_42) != 1) {
            setCustomFlag(SCRATCH_2E, 0x0F);
        } else {
            setCustomFlag(SCRATCH_2E, 7);
        }
    }

    private void updateFallRecoveryWait() {
        state.applyVelocity();
        int timer = getCustomFlag(SCRATCH_2E) - 1;
        setCustomFlag(SCRATCH_2E, timer);
        if (timer >= 0) {
            return;
        }

        if (getCustomFlag(SCRATCH_42) != 1) {
            state.routine = ROUTINE_CHOPPING;
            setupSwingVelocity();
        } else if (currentPlayerCharacter() == PlayerCharacter.KNUCKLES) {
            state.routine = ROUTINE_FINAL_ESCAPE_SWING;
            setupSwingVelocity();
        } else {
            state.routine = ROUTINE_FINAL_STUCK_ANIMATION;
        }
    }

    private PlayerCharacter currentPlayerCharacter() {
        ObjectServices svc = tryServices();
        if (svc == null) {
            return PlayerCharacter.SONIC_AND_TAILS;
        }

        ZoneRuntimeState state = svc.zoneRuntimeState();
        if (state instanceof S3kZoneRuntimeState s3kState) {
            return s3kState.playerCharacter();
        }
        return PlayerCharacter.SONIC_AND_TAILS;
    }

    private void updateFinalStuckAnimation() {
        int animateResult = animateChop(FINAL_STUCK_SCRIPT, true);
        if (animateResult == 0) {
            return;
        }
        if (mappingFrame == 0x12) {
            ObjectServices svc = tryServices();
            if (svc != null) {
                svc.playSfx(Sonic3kSfx.CHOP_STUCK.id);
            }
        }
        if (animFrame == 0x0C) {
            state.x -= 0x20;
            state.xFixed -= 0x20 << 16;
        } else if (animateResult < 0) {
            setupFinalStuckLaunch();
        }
    }

    private void setupFinalStuckLaunch() {
        state.routine = ROUTINE_FINAL_STUCK_LAUNCH;
        setCustomFlag(SCRATCH_38, getCustomFlag(SCRATCH_38) | 0x40);
        state.xVel = -0x400;
        state.yVel = -0x400;
        ObjectServices svc = tryServices();
        if (svc != null) {
            svc.playSfx(Sonic3kSfx.CHOP_STUCK.id);
        }
    }

    private void updateFinalStuckLaunch() {
        animateRawMultiDelay(FINAL_LAUNCH_SCRIPT);
        applyVelocityWithGravity();
        if (state.yVel < 0) {
            return;
        }

        TerrainCheckResult floor = ObjectTerrainUtils.checkFloorDist(
                state.x, state.y, FLOOR_COLLISION_RADIUS);
        if (floor.hasCollision() && floor.distance() < 0) {
            state.routine = ROUTINE_FINAL_BOUNCE_THRESHOLD;
            state.xVel = -0x200;
            state.yVel = -0x300;
        }
    }

    private void updateFinalBounceThreshold() {
        applyVelocityWithGravity();
        if (state.yVel >= 0x100) {
            setupFinalWaitBeforeReturn();
        }
    }

    private void setupFinalWaitBeforeReturn() {
        state.routine = ROUTINE_FINAL_WAIT_BEFORE_RETURN;
        setCustomFlag(SCRATCH_38, getCustomFlag(SCRATCH_38) & ~0x40);
        state.xVel = 0x100;
        state.yVel = -0x400;
        setCustomFlag(SCRATCH_2E, 0x10);
    }

    private void updateFinalWaitBeforeReturn() {
        state.applyVelocity();
        int timer = getCustomFlag(SCRATCH_2E) - 1;
        setCustomFlag(SCRATCH_2E, timer);
        if (timer < 0) {
            setupFinalReturnBounce();
        }
    }

    private void setupFinalReturnBounce() {
        state.routine = ROUTINE_FINAL_RETURN_BOUNCE;
        setCustomFlag(SCRATCH_38, getCustomFlag(SCRATCH_38) | 0x40);
    }

    private void updateFinalReturnBounce() {
        applyVelocityWithGravity();
        if (state.yVel < 0 || state.y < getCustomFlag(SCRATCH_3C)) {
            return;
        }

        state.routine = ROUTINE_FINAL_RETURN_WAIT;
        mappingFrame = 5;
        setCustomFlag(SCRATCH_38, getCustomFlag(SCRATCH_38) & ~0x40);
        state.y = getCustomFlag(SCRATCH_3C);
        state.yFixed = state.y << 16;
        state.yVel = 0;
        state.xVel = 0x400;
        setCustomFlag(SCRATCH_2E, 0x2A);
        animFrame = 0;
        animFrameTimer = 0;
        scriptBase = 0;
    }

    private void updateFinalReturnWait() {
        animateRawMultiDelay(FINAL_RETURN_WAIT_SCRIPT);
        state.applyVelocity();
        int timer = getCustomFlag(SCRATCH_2E) - 1;
        setCustomFlag(SCRATCH_2E, timer);
        if (timer < 0) {
            setupHorizontalDashWait();
        }
    }

    private void updateFinalEscapeSwing() {
        swingUpAndDown();
        state.applyVelocity();
        int animateResult = animateChop(CHOPPING_SCRIPT, false);
        if (animateResult == 1 && animFrame == 0x0A) {
            state.routine = ROUTINE_FINAL_ESCAPE_ANIMATE;
            mappingFrame = 0x0F;
            animFrame = 0;
            animFrameTimer = 0;
            scriptBase = 0;
            setCustomFlag(SCRATCH_42, getCustomFlag(SCRATCH_42) - 1);
            spawnChild(() -> new MhzMinibossEscapeShardInstance(state.x, state.y - 8, this));
        }
    }

    private void updateFinalEscapeAnimate() {
        swingUpAndDown();
        state.applyVelocity();
        if (animateRawMultiDelay(FINAL_ESCAPE_SCRIPT, false) < 0) {
            setupFinalEscapeWait();
        }
    }

    private void setupFinalEscapeWait() {
        state.routine = ROUTINE_FINAL_ESCAPE_WAIT;
        state.yVel = -0x80;
        setCustomFlag(SCRATCH_2E, 0x3F);
    }

    private void updateFinalEscapeWait() {
        animateRawMultiDelay(FINAL_ESCAPE_SCRIPT);
        state.applyVelocity();
        int timer = getCustomFlag(SCRATCH_2E) - 1;
        setCustomFlag(SCRATCH_2E, timer);
        if (timer < 0) {
            state.routine = ROUTINE_FINAL_ESCAPE_SIGNAL_SWING;
            setupSwingVelocity();
        }
    }

    private void updateFinalEscapeSignalSwing() {
        swingUpAndDown();
        state.applyVelocity();
        if ((getCustomFlag(SCRATCH_38) & 0x04) != 0) {
            state.routine = ROUTINE_FINAL_ESCAPE_CAMERA_RISE;
            mappingFrame = 0;
            state.yVel = -0x200;
        }
    }

    private void updateFinalEscapeCameraRise() {
        animateRawMultiDelay(FINAL_CAMERA_RISE_SCRIPT);
        state.applyVelocity();

        ObjectServices svc = tryServices();
        if (svc == null || svc.camera() == null) {
            return;
        }

        int targetY = (svc.camera().getY() & 0xFFFF) + 0x30;
        if (targetY >= state.y) {
            state.routine = ROUTINE_FINAL_ESCAPE_CAMERA_WAIT;
            state.y = targetY;
            state.yFixed = state.y << 16;
            setCustomFlag(SCRATCH_2E, 0x1F);
        }
    }

    private void updateFinalEscapeCameraWait() {
        animateRawMultiDelay(FINAL_CAMERA_RISE_SCRIPT);
        int timer = getCustomFlag(SCRATCH_2E) - 1;
        setCustomFlag(SCRATCH_2E, timer);
        if (timer < 0) {
            state.routine = ROUTINE_FINAL_ESCAPE_UPWARD;
            state.xVel = -0x400;
            state.yVel = 0x700;
        }
    }

    private void updateFinalEscapeUpward() {
        animateRawMultiDelay(FINAL_CAMERA_RISE_SCRIPT);
        int nextYVelocity = state.yVel - 0x48;
        if (nextYVelocity >= -0x700) {
            state.yVel = nextYVelocity;
        }
        state.applyVelocity();

        ObjectServices svc = tryServices();
        if (svc == null || svc.camera() == null) {
            return;
        }

        int targetY = (svc.camera().getY() & 0xFFFF) - 0x80;
        if (targetY >= state.y) {
            state.routine = ROUTINE_FINAL_ESCAPE_RETURN_WAIT;
            mappingFrame = 5;
            // loc_7574A uses Camera_X_pos_copy + $30, also a native origin.
            state.x = nativeCameraX(svc) + 0x30;
            state.y = (svc.camera().getY() & 0xFFFF) - 0x5C;
            state.xFixed = state.x << 16;
            state.yFixed = state.y << 16;
            state.xVel = 0x400;
            state.yVel = 0x400;
            setCustomFlag(SCRATCH_2E, 0x37);
            setCustomFlag(SCRATCH_38, getCustomFlag(SCRATCH_38) & ~0x04);
            animFrame = 0;
            animFrameTimer = 0;
            scriptBase = 0;
        }
    }

    private void updateFinalEscapeReturnWait() {
        int nextYVelocity = state.yVel - 0x10;
        if (nextYVelocity >= 0) {
            state.yVel = nextYVelocity;
        }
        state.applyVelocity();
        int timer = getCustomFlag(SCRATCH_2E) - 1;
        setCustomFlag(SCRATCH_2E, timer);
        if (timer < 0) {
            setupHorizontalDashWait();
        }
    }

    private void installDefeatWait() {
        // loc_751E2 enters loc_75DCC after the current encounter routine,
        // and installs Wait_FadeToLevelMusic without decrementing $2E
        // (sonic3k.asm:155663-155675, 156797-156806).
        defeatDispatchPending = false;
        spawnChild(() -> new MhzMinibossExplosionController(state.x, state.y));
        services().levelGamestate().pauseTimer();
    }

    private void updateDefeatHandoff() {
        if (defeatHandoffQueued) {
            return;
        }

        int timer = getCustomFlag(SCRATCH_2E) - 1;
        setCustomFlag(SCRATCH_2E, timer);
        if (timer >= 0) {
            return;
        }

        state.renderFlags &= ~0x80;
        ObjectServices svc = services();
        int levelMusicId = svc.getCurrentLevelMusicId();
        if (levelMusicId > 0) {
            spawnFreeChild(() -> SongFadeTransitionInstance.toLevelMusic(levelMusicId));
        }
        // loc_757BA tail-calls Obj_EndSignControl in the boss's own SST.
        // Allocate the sign relative to that slot and install $77 now
        // (sonic3k.asm:156156-156157, 179747-179765, 180464-180497).
        int slot = ObjectLifetimeOps.detachSlotForTransfer(this);
        // loc_838AA starts the full $40 landing countdown (sonic3k.asm:176282-176285).
        // Obj_EndSignResults applies the grounded pose on the allocation pass
        // (sonic3k.asm:176326-176334). Process_Sprites dispatches the results
        // child according to its allocated slot (sonic3k.asm:36005-36034).
        var flow = ObjectConstructionContext.construct(svc, () -> new S3kBossDefeatSignpostFlow(
                state.x, svc.currentAct(), S3kBossDefeatSignpostFlow.CleanupAction.NONE,
                0, 0, 0, 0, true, true, true));
        ObjectLifetimeOps.addReplacementAtTransferredSlot(svc.objectManager(), flow, slot);
        flow.beginNativeReplacement(slot);
        defeatHandoffQueued = true;
        ObjectLifetimeOps.deleteNoRespawn(this);
    }

    private static int nativeCameraX(ObjectServices services) {
        return com.openggf.camera.NativeViewportFraming.nativeLeft(
                services.camera().getX(), services.camera().getWidth()) & 0xFFFF;
    }

    private void applyVelocityWithGravity() {
        state.xFixed += state.xVel << 8;
        state.yFixed += state.yVel << 8;
        state.yVel += 0x38;
        state.updatePositionFromFixed();
    }
}
