package com.openggf.game.sonic3k.objects;

import com.openggf.game.sonic3k.audio.S3kLevelMusicRestore;
import com.openggf.level.objects.ObjectVisualFacing;
import com.openggf.game.PlayableEntity;
import com.openggf.game.sonic3k.S3kPaletteOwners;
import com.openggf.game.sonic3k.S3kPaletteWriteSupport;
import com.openggf.game.sonic3k.Sonic3kObjectArtKeys;
import com.openggf.game.sonic3k.audio.Sonic3kMusic;
import com.openggf.game.sonic3k.audio.Sonic3kSfx;
import com.openggf.game.sonic3k.constants.Sonic3kConstants;
import com.openggf.game.sonic3k.events.S3kAizEventWriteSupport;
import com.openggf.graphics.GLCommand;
import com.openggf.level.objects.ObjectLifetimeOps;
import com.openggf.level.objects.ObjectRenderManager;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.SpawnRewindRecreatable;
import com.openggf.level.objects.boss.AbstractBossInstance;
import com.openggf.level.render.PatternSpriteRenderer;

import java.util.List;
import java.util.function.Supplier;
import java.util.logging.Logger;

/**
 * AIZ Act 1 miniboss cutscene object (0x90).
 *
 * ROM: Obj_AIZMinibossCutscene (sonic3k.asm):
 * - loc_68508 init
 * - loc_6852C trigger
 * - loc_68574 Obj_Wait
 * - loc_685B8 MoveWaitTouch
 * - loc_685FC Swing_UpAndDown + MoveWaitTouch
 * - loc_6862E pre-exit (explosion + wait)
 * - loc_68646/loc_68690 exit + cleanup
 */
public class AizMinibossCutsceneInstance extends AbstractBossInstance
        implements SpawnRewindRecreatable, ObjectVisualFacing.Source {
    @Override public ObjectVisualFacing.Basis nativeFacing() {
        // This encounter owns the ship/pilot horizontal direction in its native render-status bit 0.
        return (state.renderFlags & 1) != 0 ? ObjectVisualFacing.Basis.RIGHT : ObjectVisualFacing.Basis.LEFT;
    }

    private static final Logger LOG = Logger.getLogger(AizMinibossCutsceneInstance.class.getName());
    private static final int ROUTINE_INIT = 0;
    private static final int ROUTINE_WAIT_TRIGGER = 2;
    private static final int ROUTINE_WAIT = 4;
    private static final int ROUTINE_DESCEND = 6;
    private static final int ROUTINE_SWING = 8;
    private static final int ROUTINE_EXIT = 10;

    private static final int COLLISION_PROPERTY_UNKILLABLE = 0x60;
    private static final int COLLISION_SIZE = 0x0F;
    private static final int TRIGGER_X = 0x2F10;
    private static final int WAIT_AFTER_TRIGGER = 3 * 60;
    private static final int DESCEND_VEL = 0x100;
    private static final int DESCEND_TIME = 0xAF;
    private static final int SWING_TIME = 0x7F;
    private static final int PRE_EXIT_TIME = 0x10;
    private static final int EXIT_VEL = 0x400;
    private static final int EXIT_TIME_AIZ1 = 0x120;
    private static final int EXIT_TIME_OTHER = 0x40;
    private static final int CUTSCENE_BOSS_ID = 1;

    private static final int FLAG_PARENT_BITS = 0x38;
    private static final int PARENT_BIT_BARREL_ACTIVATE = 1 << 1;
    private static final int FLAG_PARENT_COUNTER = 0x39;

    private static final int[] DEBRIS_X_OFFSETS = {-0x20, -0x68, -0x10, -0x58, -8, -0x50};
    private static final int[] DEBRIS_Y_POSITIONS = {0x310, 0x310, 0x31C, 0x31C, 0x328, 0x328};
    private static final int[] DEBRIS_X_VELOCITIES = {0x200, 0x200, 0x180, 0x180, 0x100, 0x100};
    private static final int[] DEBRIS_FRAMES = {0, 0, 1, 1, 2, 2};

    /** ROM: loc_68F62 custom flash — palette line 2 color indices (byte offsets $0E,$14,$16,$1C). */
    private static final int[] CUSTOM_FLASH_INDICES = {7, 10, 11, 14};
    /** ROM: loc_68F62 dark color set (bit 0 of timer set). */
    private static final int[] CUSTOM_FLASH_DARK = {0x0644, 0x0240, 0x0020, 0x0644};
    /** ROM: loc_68F62 bright color set (bit 0 of timer clear). */
    private static final int[] CUSTOM_FLASH_BRIGHT = {0x0888, 0x0AAA, 0x0EEE, 0x0AAA};

    private final AizMinibossSwingMotion swingMotion = new AizMinibossSwingMotion();

    private boolean touchPublished;
    private int waitTimer = -1;
    private WaitCallback waitCallback = WaitCallback.NONE;
    private int savedCameraMaxX;

    private enum WaitCallback {
        NONE,
        INITIAL_DELAY_COMPLETE,
        DESCEND_COMPLETE,
        SWING_COMPLETE,
        PRE_EXIT_COMPLETE,
        EXIT_COMPLETE
    }

    public AizMinibossCutsceneInstance(ObjectSpawn spawn) {
        super(spawn, "AIZMinibossCutscene");
    }

    @Override
    protected void initializeBossState() {
        state.routine = ROUTINE_INIT;
        state.hitCount = COLLISION_PROPERTY_UNKILLABLE;
        waitTimer = -1;
        waitCallback = WaitCallback.NONE;
        savedCameraMaxX = 0;
    }

    @Override
    protected int getInitialHitCount() {
        return COLLISION_PROPERTY_UNKILLABLE;
    }

    @Override
    protected void onHitTaken(int remainingHits) {
        // Cutscene variant is effectively unkillable in normal play.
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
    protected int getPaletteLineForFlash() {
        return -1; // Disable standard flash — custom flash via updateCustomFlash()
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
    public boolean isPersistent() {
        // ROM Obj_AIZMinibossCutscene dispatches directly through its active
        // routines and exit timer without a normal out-of-range deletion path
        // (sonic3k.asm:136799-136961), so the subtype-2 special explosion
        // controller can exhaust all 39 Random_Number draws.
        return true;
    }

    // Go_Delete_Sprite_2 keeps the physical owner until the next code dispatch.
    private boolean retirementPending;

    /**
     * The cutscene miniboss publishes its touch entry AFTER its own movement,
     * exactly like {@link AizMinibossInstance}: both of its moving routines end
     * in {@code MoveWaitTouch} — {@code AIZMiniboss_MoveWaitTouch} for the drop
     * (sonic3k.asm:136882-136883) and {@code AIZMiniboss_SwingMoveWaitTouch} for
     * the swing (sonic3k.asm:136910-136912) — and {@code MoveWaitTouch} runs
     * {@code MoveSprite2} before {@code Draw_And_Touch_Sprite}
     * (sonic3k.asm:179778-179781). {@code Add_SpriteToCollisionResponseList}
     * stores only the object-RAM pointer (sonic3k.asm:21236-21245), so the
     * player slot's {@code Touch_Loop} reads {@code x_pos(a1)}/{@code y_pos(a1)}
     * live (sonic3k.asm:20697-20698, 20710, 20729) and therefore observes the
     * position produced by this object's PREVIOUS pass, not the one before it.
     *
     * <p>Without this the swing's touch box lagged an extra frame: at the AIZ1
     * swing the engine tested {@code y_pos} $34E where the ROM tested $34F, and
     * the 1px difference put {@code Touch_Height}'s {@code d0} at $16 instead of
     * $17 against a $16 player height, firing the boss rebound
     * ({@code Touch_Enemy}.checkhurtenemy, sonic3k.asm:20943-20950) one frame
     * early.
     */
    @Override
    public boolean publishesTouchResponseListEntryThisFrame() {
        return touchPublished;
    }

    @Override
    public int getCollisionFlags() {
        return touchPublished ? super.getCollisionFlags() : 0;
    }

    @Override
    public boolean usesCurrentTouchResponseState() {
        return true;
    }

    @Override
    protected void updateBossLogic(int vIntRunCount, PlayableEntity playerEntity) {
        if (retirementPending) {
            ObjectLifetimeOps.deleteNoRespawn(this);
            return;
        }
        // Only the drop and swing dispatches reach MoveWaitTouch, including
        // the swing that installs the draw-only escape callback.
        // AIZMinibossCutscene_Index (sonic3k.asm:136811-136816),
        // AIZMinibossCutscene_Escape (sonic3k.asm:136954-136965).
        touchPublished = state.routine == ROUTINE_DESCEND || state.routine == ROUTINE_SWING;
        switch (state.routine) {
            case ROUTINE_INIT -> updateInit();
            case ROUTINE_WAIT_TRIGGER -> updateWaitTrigger();
            case ROUTINE_WAIT -> updateWaitOnly();
            case ROUTINE_DESCEND -> updateMoveAndWait(false);
            case ROUTINE_SWING -> updateMoveAndWait(true);
            case ROUTINE_EXIT -> updateExit();
            default -> {
            }
        }
        updateCustomFlash();
    }

    /**
     * ROM: loc_68F62 custom AIZ miniboss flash.
     * Writes 4 specific palette entries on palette line 1 (engine index 1),
     * alternating between dark and bright color sets every frame.
     */
    private void updateCustomFlash() {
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
                S3kPaletteOwners.AIZ_MINIBOSS_CUTSCENE,
                S3kPaletteOwners.PRIORITY_CUTSCENE_OVERRIDE,
                1,
                CUSTOM_FLASH_INDICES,
                colors);
    }

    private void updateInit() {
        var camera = services().camera();
        savedCameraMaxX = camera.getMaxX();

        S3kAizEventWriteSupport.setBossFlag(services(), true);

        java.util.logging.Logger.getLogger("AIZMinibossCutscene")
                .info("Cutscene INIT -> WAIT_TRIGGER at x=" + state.x + " y=" + state.y);
        state.routine = ROUTINE_WAIT_TRIGGER;
    }

    private void updateWaitTrigger() {
        var camera = services().camera();
        if (camera.getX() < TRIGGER_X) {
            return;
        }

        spawnDebris();
        loadBossPalette();

        camera.setMinX((short) TRIGGER_X);
        camera.setMaxX((short) TRIGGER_X);
        services().gameState().setCurrentBossId(CUTSCENE_BOSS_ID);
        services().fadeOutMusic();

        state.routine = ROUTINE_WAIT;
        setWait(WAIT_AFTER_TRIGGER, WaitCallback.INITIAL_DELAY_COMPLETE);
    }

    private void onInitialDelayComplete() {
        state.routine = ROUTINE_DESCEND;
        state.yVel = DESCEND_VEL;
        setWait(DESCEND_TIME, WaitCallback.DESCEND_COMPLETE);

        spawnTrackedChild(() -> new AizMinibossBodyChild(this));
        spawnTrackedChild(() -> new AizMinibossArmChild(this));
        for (int i = 0; i < 3; i++) {
            int index = i;
            spawnTrackedChild(() -> new AizMinibossFlameBarrelChild(this, index, true));
        }

        // ROM AIZMiniboss_StartDropMusic plays mus_Miniboss, $2E
        // (sonic3k.asm:136874-136876), not mus_MinibossK, $18. Both resolve to
        // the same arrangement in the S&K driver table, so this is inaudible
        // today and audible the moment the S3 table is selected.
        S3kLevelMusicRestore.playCurrent(services(), Sonic3kMusic.MINIBOSS_S3.id);
    }

    private void onDescendComplete() {
        setCustomFlag(FLAG_PARENT_COUNTER, 3);
        setCustomFlag(FLAG_PARENT_BITS, getCustomFlag(FLAG_PARENT_BITS) | PARENT_BIT_BARREL_ACTIVATE);
        state.routine = ROUTINE_SWING;
        state.yVel = 0;
        swingMotion.setup1(state);
        setWait(SWING_TIME, WaitCallback.SWING_COMPLETE);
    }

    private void onSwingComplete() {
        // ROM: loc_6862E — directly after swing, spawn explosion and set pre-exit wait
        setWait(PRE_EXIT_TIME, WaitCallback.PRE_EXIT_COMPLETE);
        // ChildObjDat_AIZMinibossCutscene_Explosion uses checked AfterCurrent
        // allocation. The real owner initializes/dispatches in its own SST pass,
        // independently of this parent's later escape and lifetime.
        spawnChild(() -> new AizMinibossSpecialExplosionOwner(state.x, state.y));
    }

    private void onPreExitComplete() {
        // AIZMinibossCutscene_StartEscape (sonic3k.asm:136934-136942)
        // restores the collision byte even if the previous hit is still flashing.
        state.invulnerable = false;
        state.invulnerabilityTimer = 0;
        state.routine = ROUTINE_EXIT;
        state.xVel = EXIT_VEL;
        state.yVel = 0;

        loadBossPalette();
        services().fadeOutMusic();

        int exitFrames = isAiz1() ? EXIT_TIME_AIZ1 : EXIT_TIME_OTHER;
        setWait(exitFrames, WaitCallback.EXIT_COMPLETE);

        if (services().levelEventProvider() instanceof com.openggf.game.sonic3k.events.AizObjectEventBridge) {
            S3kAizEventWriteSupport.setEventsFg5(services(), true);
            java.util.logging.Logger.getLogger("AIZMinibossCutscene")
                    .info("PRE_EXIT complete: setEventsFg5(true), exitFrames=" + exitFrames);
        } else {
            java.util.logging.Logger.getLogger("AIZMinibossCutscene")
                    .warning("PRE_EXIT complete but no AIZ event bridge was available; fire transition not triggered.");
        }
    }

    private void updateWaitOnly() {
        tickWait();
    }

    private void updateMoveAndWait(boolean applySwing) {
        if (applySwing) {
            swingMotion.update(state);
        }
        state.applyVelocity();
        tickWait();
    }

    private void updateExit() {
        state.applyVelocity();
        tickWait();
    }

    private void onExitComplete() {
        // AIZMinibossCutscene_End restores level music and PLC_Monitors, then
        // Go_Delete_Sprite_2 changes only code + $38 bit4. No camera words are
        // written here (sonic3k.asm:136961-136966,179237-179240).
        S3kAizEventWriteSupport.setBossFlag(services(), false);
        int musicId = services().getApparentLevelMusicId();
        if (musicId >= 0) services().playMusic(S3kLevelMusicRestore.resolve(services(), musicId));
        com.openggf.game.sonic3k.Sonic3kPlcLoader.applyRawQuietly(
                com.openggf.game.sonic3k.Sonic3kPlcLoader.monitorPlcEntries(), services());
        setCustomFlag(FLAG_PARENT_BITS, getCustomFlag(FLAG_PARENT_BITS) | 0x10);
        retirementPending = true;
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
            case SWING_COMPLETE -> onSwingComplete();
            case PRE_EXIT_COMPLETE -> onPreExitComplete();
            case EXIT_COMPLETE -> onExitComplete();
            case NONE -> {}
        }
    }

    private <T extends AizMinibossComponent> T spawnTrackedChild(Supplier<T> factory) {
        return spawnChild(factory);
    }

    private void spawnDebris() {
        int cameraX = services().camera().getX();
        for (int i = 0; i < DEBRIS_X_OFFSETS.length; i++) {
            int x = cameraX + DEBRIS_X_OFFSETS[i];
            int y = DEBRIS_Y_POSITIONS[i];
            int xVelocity = DEBRIS_X_VELOCITIES[i];
            int frame = DEBRIS_FRAMES[i];
            spawnChild(() -> new AizMinibossDebrisChild(this, x, y, xVelocity, frame));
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
                    S3kPaletteOwners.AIZ_MINIBOSS_CUTSCENE,
                    S3kPaletteOwners.PRIORITY_CUTSCENE_OVERRIDE,
                    1,
                    line);
        } catch (Exception e) {
            LOG.fine(() -> "AizMinibossCutsceneInstance.loadBossPalette: " + e.getMessage());
        }
    }

    private boolean isAiz1() {
        return services().romZoneId() == 0 && services().currentAct() == 0;
    }

    @Override
    public void appendRenderCommands(List<GLCommand> commands) {
        if (state.routine < ROUTINE_DESCEND || retirementPending || isDestroyed()) {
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
    public int getPriorityBucket() {
        // ROM: ObjDat_AIZMiniboss priority $0200 → $200/$80 = bucket 4
        return 4;
    }
}
