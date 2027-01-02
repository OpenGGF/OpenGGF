package com.openggf;

import com.openggf.audio.synth.FmCoreSelection;
import com.openggf.configuration.KeyChord;
import com.openggf.control.InputHandler;
import com.openggf.configuration.SonicConfiguration;
import com.openggf.game.BonusStageType;
import com.openggf.game.GameMode;
import com.openggf.game.GameServices;
import com.openggf.game.SpecialStageDebugCapabilities;
import com.openggf.game.SpecialStageProvider;
import com.openggf.game.sonic1.dataselect.S1DataSelectImageGenerator;
import com.openggf.debug.DebugOverlayManager;
import com.openggf.level.Level;
import com.openggf.level.LevelManager;
import com.openggf.camera.Camera;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.sprites.managers.SpriteManager;
import java.util.function.BiConsumer;
import java.util.function.IntPredicate;
import java.util.function.Supplier;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.sprites.playable.AbstractPlayableSprite;

import java.util.Comparator;
import java.util.logging.Logger;

import static org.lwjgl.glfw.GLFW.GLFW_KEY_B;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_F1;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_F4;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_SPACE;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_X;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_Z;

/**
 * Owns the developer keyboard shortcuts that jump the loop between modes.
 *
 * <p>None of this runs in a shipped playthrough: every entry point here is
 * reached only from a {@code DEBUG_VIEW_ENABLED} key read in {@link GameLoop}.
 * Keeping it out of the loop itself stops debug-only mode changes from reading
 * like part of the ROM-aligned mode sequencing around them.
 */
final class GameLoopDebugShortcuts {
    private static final Logger LOGGER = Logger.getLogger(GameLoopDebugShortcuts.class.getName());

    private final Supplier<GameMode> currentMode;
    private final Supplier<SpecialStageProvider> specialStageProvider;
    private final BiConsumer<Boolean, Integer> enterResults;

    GameLoopDebugShortcuts(Supplier<GameMode> currentMode,
                           Supplier<SpecialStageProvider> specialStageProvider,
                           BiConsumer<Boolean, Integer> enterResults) {
        this.currentMode = currentMode;
        this.specialStageProvider = specialStageProvider;
        this.enterResults = enterResults;
    }

    /** Report assist keys before overlay toggles and debug-only art-viewer navigation. */
    static void updateInput(HostedRunController hostedRuns, DebugOverlayManager overlay,
                            Supplier<InputHandler> input, boolean debugShortcutsEnabled,
                            boolean protectedSession, SonicConfigurationService config,
                            com.openggf.sprites.managers.SpriteManager sprites) {
        if (sprites != null) {
            com.openggf.sprites.managers.SpriteManagerInternalAccess.suppressLiveDebugInput(
                    sprites, protectedSession);
        }
        if (hostedRuns.isActive() && debugShortcutsEnabled
                && DebugAssistInput.pressed(input.get(), config)) {
            hostedRuns.noteDebugAssist();
        }
        overlay.updateInput(input.get(), debugShortcutsEnabled, config);
        if (debugShortcutsEnabled && !protectedSession) {
            overlay.getObjectArtViewer().updateInput(input.get());
            handleFmCoreToggleShortcut(input.get(), config);
        }
    }

    /**
     * Optional debug shortcut ({@link SonicConfiguration#AUDIO_FM_CORE_TOGGLE_KEY}, unbound by
     * default) that flips {@link SonicConfiguration#AUDIO_FM_CORE} between {@code fast} and
     * {@code accurate} live for in-play A/B listening without overwriting {@code config.yaml}.
     */
    static FmCoreSelection handleFmCoreToggleShortcut(InputHandler input,
                                                      SonicConfigurationService config) {
        if (input == null || config == null) {
            return null;
        }
        KeyChord chord = config.getKeyChord(SonicConfiguration.AUDIO_FM_CORE_TOGGLE_KEY);
        if (!chord.isBound()
                || !input.isKeyPressed(chord.keyCode())
                || !chord.matchesModifiers(input.isShiftDown(), input.isControlDown(),
                        input.isAltDown(), input.isSuperDown())) {
            return null;
        }
        FmCoreSelection current = FmCoreSelection.fromConfig(
                config.getString(SonicConfiguration.AUDIO_FM_CORE));
        FmCoreSelection next = current == FmCoreSelection.FAST
                ? FmCoreSelection.ACCURATE
                : FmCoreSelection.FAST;
        config.setConfigValue(SonicConfiguration.AUDIO_FM_CORE, next.configValue());
        LOGGER.info("DEBUG: Switched FM core to " + next.configValue());
        return next;
    }

    static BonusStageType resolveBonusStageDebugShortcut(InputHandler inputHandler) {
        if (inputHandler == null || !inputHandler.isKeyPressed(GLFW_KEY_B)) {
            return BonusStageType.NONE;
        }

        boolean shift = inputHandler.isShiftDown();
        boolean control = inputHandler.isControlDown();
        boolean alt = inputHandler.isAltDown();
        int activeModifierCount = (shift ? 1 : 0) + (control ? 1 : 0) + (alt ? 1 : 0);
        if (activeModifierCount != 1) {
            return BonusStageType.NONE;
        }
        if (shift) {
            return BonusStageType.GUMBALL;
        }
        if (control) {
            return BonusStageType.GLOWING_SPHERE;
        }
        return BonusStageType.SLOT_MACHINE;
    }

    /**
     * Detects whether a live-only Special Stage debug shortcut was pressed on this frame,
     * which must sever special-stage rewind history.
     */
    static boolean isSpecialStageLiveOnlyShortcutPressed(SpecialStageProvider ssProvider,
                                                         SonicConfigurationService configService,
                                                         IntPredicate unmodifiedDebugKeyPressed) {
        SpecialStageDebugCapabilities debugCapabilities =
                SpecialStageDebugCapabilities.orNone(ssProvider.debugCapabilities());
        int leftKey = configService.getInt(SonicConfiguration.LEFT);
        int rightKey = configService.getInt(SonicConfiguration.RIGHT);
        int upKey = configService.getInt(SonicConfiguration.UP);
        int downKey = configService.getInt(SonicConfiguration.DOWN);

        if (unmodifiedDebugKeyPressed.test(configService.getInt(SonicConfiguration.SPECIAL_STAGE_KEY))
                || (debugCapabilities.stageSelection()
                && unmodifiedDebugKeyPressed.test(GLFW_KEY_X))
                || (debugCapabilities.layoutSelection()
                && unmodifiedDebugKeyPressed.test(GLFW_KEY_Z))
                || unmodifiedDebugKeyPressed.test(configService.getInt(SonicConfiguration.SPECIAL_STAGE_COMPLETE_KEY))
                || unmodifiedDebugKeyPressed.test(configService.getInt(SonicConfiguration.SPECIAL_STAGE_FAIL_KEY))
                || (debugCapabilities.spriteViewer()
                && unmodifiedDebugKeyPressed.test(configService.getInt(SonicConfiguration.SPECIAL_STAGE_SPRITE_DEBUG_KEY)))
                || (debugCapabilities.planeVisibility()
                && unmodifiedDebugKeyPressed.test(configService.getInt(SonicConfiguration.SPECIAL_STAGE_PLANE_DEBUG_KEY)))
                || (debugCapabilities.gameplayMovement()
                && unmodifiedDebugKeyPressed.test(configService.getInt(SonicConfiguration.DEBUG_MODE_KEY)))
                || (debugCapabilities.alignment()
                && unmodifiedDebugKeyPressed.test(GLFW_KEY_F4))
                || (debugCapabilities.lagCompensation()
                && unmodifiedDebugKeyPressed.test(GLFW_KEY_F1))) {
            return true;
        }

        if (debugCapabilities.spriteViewer() && ssProvider.isSpriteDebugMode()
                && ssProvider.getDebugProvider() != null
                && (unmodifiedDebugKeyPressed.test(leftKey)
                || unmodifiedDebugKeyPressed.test(rightKey)
                || unmodifiedDebugKeyPressed.test(upKey)
                || unmodifiedDebugKeyPressed.test(downKey))) {
            return true;
        }

        return debugCapabilities.alignment() && ssProvider.isAlignmentTestMode()
                && (unmodifiedDebugKeyPressed.test(leftKey)
                || unmodifiedDebugKeyPressed.test(rightKey)
                || unmodifiedDebugKeyPressed.test(upKey)
                || unmodifiedDebugKeyPressed.test(downKey)
                || unmodifiedDebugKeyPressed.test(GLFW_KEY_SPACE));
    }

    /**
     * Debug function: Reloads the level at its furthest right checkpoint.
     * Uses the normal checkpoint load boundary to initialize destination events and objects.
     */
    void teleportToLastCheckpoint(LevelManager levelManager, SpriteManager spriteManager,
                                  Camera camera, SonicConfigurationService configService,
                                  String mainCode) {
        Level level = levelManager.getCurrentLevel();
        if (level == null) {
            return;
        }

        // Find the furthest right checkpoint (game-agnostic)
        int checkpointId = GameServices.module().getCheckpointObjectId();
        if (checkpointId == 0) {
            LOGGER.info("DEBUG: Current game has no checkpoint object ID configured");
            return;
        }
        ObjectSpawn lastCheckpoint = level.getObjects().stream()
            .filter(spawn -> spawn.objectId() == checkpointId)
            .max(Comparator.comparingInt(ObjectSpawn::x))
            .orElse(null);

        if (lastCheckpoint != null) {
            int checkpointX = lastCheckpoint.x();
            int checkpointY = lastCheckpoint.y();

            var sprite = com.openggf.sprites.managers.SpriteManagerInternalAccess.mainRoleSprite(spriteManager, mainCode);
            if (sprite instanceof AbstractPlayableSprite) {
                int screenWidth = configService.getInt(SonicConfiguration.SCREEN_WIDTH_PIXELS);
                int screenHeight = configService.getInt(SonicConfiguration.SCREEN_HEIGHT_PIXELS);
                int cameraX = Math.max(0, checkpointX - screenWidth / 2);
                int cameraY = Math.max(0, checkpointY - screenHeight / 2);
                int checkpointIndex = lastCheckpoint.subtype() & 0x7F;

                // A coordinate-only jump preserves the source room's event state.
                // Seed a fresh checkpoint rather than saving the source runtime;
                // the production reload initializes events from the destination.
                var checkpoint = levelManager.getCheckpointState();
                checkpoint.clear();
                checkpoint.restoreFromSaved(checkpointX, checkpointY, cameraX, cameraY, checkpointIndex);
                checkpoint.restoreStarPostActivationMark(checkpointIndex);
                levelManager.requestRespawn();

                LOGGER.info("DEBUG: Reloading at checkpoint " + checkpointIndex + " at ("
                        + checkpointX + ", " + checkpointY + ")");
            }
        } else {
            LOGGER.info("DEBUG: No checkpoints found in this level");
        }
    }

    void logCurrentPreviewCaptureOverride(Camera camera, LevelManager levelManager) {
        if (camera == null || levelManager == null) {
            return;
        }
        S1DataSelectImageGenerator.PreviewCapturePoint point =
                S1DataSelectImageGenerator.previewCapturePointFromCamera(
                        camera.getX(), camera.getY());
        LOGGER.info("DEBUG: Preview capture override for zone "
                + levelManager.getRomZoneId()
                + " -> new PreviewCapturePoint("
                + point.centreX()
                + ", "
                + point.centreY()
                + ")");
    }

    /**
     * Debug function: Immediately completes the special stage with emerald
     * collected.
     * Simulates successful completion with the ring requirement met.
     * Press END key during special stage to trigger.
     */
    void debugCompleteSpecialStageWithEmerald() {
        if (currentMode.get() != GameMode.SPECIAL_STAGE) {
            return;
        }

        SpecialStageProvider ssProvider = specialStageProvider.get();

        // Force emerald collection state
        ssProvider.setEmeraldCollected(true);

        // Get the ring count for this stage from the active provider
        int stageIndex = ssProvider.getCurrentStage();
        int ringRequirement = ssProvider.getDebugCompletionRingCount(stageIndex);

        LOGGER.info("DEBUG: Completing Special Stage " + (stageIndex + 1) +
                " with emerald (forcing " + ringRequirement + " rings)");

        // Enter results screen with emerald collected and simulated ring count
        enterResults.accept(true, ringRequirement);
    }

    /**
     * Debug method to fail special stage and go directly to results screen.
     * Press DEL key during special stage to trigger.
     */
    void debugFailSpecialStage() {
        if (currentMode.get() != GameMode.SPECIAL_STAGE) {
            return;
        }

        int stageIndex = specialStageProvider.get().getCurrentStage();
        int smallRingCount = 15; // A small amount of rings to show ring bonus tally

        LOGGER.info("DEBUG: Failing Special Stage " + (stageIndex + 1) +
                " (with " + smallRingCount + " rings)");

        // Enter results screen without emerald and with small ring count
        enterResults.accept(false, smallRingCount);
    }

}
