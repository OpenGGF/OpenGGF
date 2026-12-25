package com.openggf;

import com.openggf.configuration.SonicConfiguration;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.control.InputHandler;
import com.openggf.game.*;
import com.openggf.game.internal.AttractDemoPlayback;
import com.openggf.game.internal.NativeSpecialStageFrame;
import com.openggf.game.internal.NativeSpecialStageStartup;
import com.openggf.game.rewind.LiveRewindManager;
import com.openggf.game.resources.PlcFrameLifecycleCoordinator.PlcLifecycleFrame;
import com.openggf.game.resources.PlcLifecyclePhase;
import com.openggf.game.session.GameplayModeContext;
import com.openggf.graphics.FadeManager;

import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.IntPredicate;

/** Executes one captured special-stage frame without owning visit/progress state. */
final class SpecialStageFrameExecution {
    private SpecialStageFrameExecution() { }

    /** The half-pipe's post-finish tail still belongs to the recorded stage
     * (s2.asm:6795-6800). A lag interrupt cannot retire display transfers or
     * execute another results scan (s2.asm:483-484). */
    static boolean serviceSkippedResultsFrame(GameLoopSpecialStageLifecycle.Host host) {
        var session = TraceSessionLauncher.active();
        if (session == null || !session.isRunSession() || !session.shouldSkipCurrentSpecialStageTick()) {
            return false;
        }
        session.skippedSpecialStagePlcPhase().ifPresent(phase ->
                LevelFrameStep.serviceVBlankOnly(
                        LevelFrameContext.from(host.boundGameplayContext()), host.plcFrame(), phase));
        return true;
    }

    static void updateCapturedFrame(SpecialStageProvider provider,
                       SonicConfigurationService config,
                       IntPredicate debugKeyPressed,
                       Runnable completeWithEmerald,
                       Runnable failStage,
                       InputHandler input,
                       GameplayModeContext gameplayMode,
                       PlcLifecycleFrame plcFrame,
                       GameLoop.SpecialStageObservationPacing pacing,
                       Runnable updateInput,
                       SpecialStageEntryPresentationController presentation,
                       FadeManager fadeManager,
                       Runnable playStageMusic,
                       BooleanSupplier rewindable,
                       LiveRewindManager rewind,
                       GameMode currentMode,
                       Consumer<Boolean> enterResults,
                       AttractDemoPlayback demo) {
        TraceSessionLauncher session = demo == null ? TraceSessionLauncher.active() : null;
        if (provider instanceof NativeSpecialStageStartup startup
                && startup.startupPhase() != NativeSpecialStageStartup.Phase.NONE) {
            if (session != null) session.applySpecialStageTraceInputIfActive(input);
            if (startup.startupPhase() == NativeSpecialStageStartup.Phase.MASKED_SETUP) {
                startup.continueMaskedSetup();
            } else {
                var context = LevelFrameContext.from(gameplayMode);
                LevelFrameStep.serviceSpecialStageFirstWait(context, plcFrame, updateInput, startup::completeFirstWait);
                presentation.update(provider, fadeManager, playStageMusic, gameplayMode.plcFrameLifecycle());
            }
            if (session != null) session.advanceSpecialStageTraceCursorIfActive(input, false);
            return;
        }
        SpecialStageDebugCapabilities capabilities =
                SpecialStageDebugCapabilities.orNone(provider.debugCapabilities());
        if (capabilities.stageSelection()
                && isUnmodifiedDebugKeyPressed(debugKeyPressed, org.lwjgl.glfw.GLFW.GLFW_KEY_X)) {
            provider.debugNextStage();
        }
        if (capabilities.layoutSelection()
                && isUnmodifiedDebugKeyPressed(debugKeyPressed, org.lwjgl.glfw.GLFW.GLFW_KEY_Z)) {
            provider.debugToggleLayoutSet();
        }
        if (isUnmodifiedDebugKeyPressed(
                debugKeyPressed, config.getInt(SonicConfiguration.SPECIAL_STAGE_COMPLETE_KEY))) {
            completeWithEmerald.run();
        }
        if (isUnmodifiedDebugKeyPressed(
                debugKeyPressed, config.getInt(SonicConfiguration.SPECIAL_STAGE_FAIL_KEY))) {
            failStage.run();
        }
        if (capabilities.spriteViewer() && isUnmodifiedDebugKeyPressed(
                debugKeyPressed, config.getInt(SonicConfiguration.SPECIAL_STAGE_SPRITE_DEBUG_KEY))) {
            provider.toggleSpriteDebugMode();
        }
        if (capabilities.planeVisibility() && isUnmodifiedDebugKeyPressed(
                debugKeyPressed, config.getInt(SonicConfiguration.SPECIAL_STAGE_PLANE_DEBUG_KEY))) {
            provider.cyclePlaneDebugMode();
        }
        updateDebugNavigation(provider, capabilities, config, debugKeyPressed);

        if (session != null) session.applySpecialStageTraceInputIfActive(input);
        boolean skipTick = session != null && session.shouldSkipCurrentSpecialStageTick();
        if (!skipTick) {
            GameLoop.SpecialStageObservationPacing installed = pacing;
            if (installed == null && session != null) {
                // Production replay owns the same recorded RunObjects pass stream
                // that tests install explicitly through their package bridge.
                installed = session.currentSpecialStagePassPacing().orElse(null);
            }
            if (installed != null) {
                provider.setLagCompensation(0);
            }
            GameLoop.SpecialStageObservationPacing resolvedPacing = installed;
            LevelFrameStep.executeHardwareTimedSpecialStageScan(
                    LevelFrameContext.from(gameplayMode), plcFrame,
                    PlcLifecyclePhase.orElse(provider.specialStagePlcLifecyclePhase(),
                            PlcLifecyclePhase.SPECIAL_STAGE), provider,
                    () -> {
                        Runnable stage = () -> NativeSpecialStageFrame.step(provider,
                                gameplayMode.getWorldSession(), () -> updateProvider(provider, resolvedPacing, updateInput));
                        if (demo == null) {
                            stage.run();
                        } else {
                            demo.stepSpecialStage(input, GameServices.graphics(),
                                    !presentation.isPending() && !fadeManager.isActive(),
                                    provider, stage);
                        }
                    });
        } else if (session.skippedSpecialStagePlcPhase().isPresent()) {
            LevelFrameStep.serviceVBlankOnly(LevelFrameContext.from(gameplayMode), plcFrame,
                    session.skippedSpecialStagePlcPhase().orElseThrow());
        }
        presentation.update(provider, fadeManager, playStageMusic, gameplayMode.plcFrameLifecycle());
        if (session != null) session.advanceSpecialStageTraceCursorIfActive(input);
        if (demo == null && rewindable.getAsBoolean() && session == null) {
            rewind.recordExternalFrame(gameplayMode, currentMode, provider, false, input, false);
        }
        if (demo == null && provider.isFinished() && (session == null || !session.isSpecialStageSession())) {
            if (TraceSessionLauncher.shouldDeferRunModeBoundaryCommit()) {
                return;
            }
            enterResults.accept(provider.isEmeraldCollected());
        }
    }

    private static void updateDebugNavigation(SpecialStageProvider provider,
                                              SpecialStageDebugCapabilities capabilities,
                                              SonicConfigurationService config,
                                              IntPredicate pressed) {
        if (!capabilities.spriteViewer() || !provider.isSpriteDebugMode()) return;
        SpecialStageDebugProvider debug = provider.getDebugProvider();
        if (debug == null) return;
        if (isUnmodifiedDebugKeyPressed(pressed, config.getInt(SonicConfiguration.RIGHT))) debug.nextPage();
        if (isUnmodifiedDebugKeyPressed(pressed, config.getInt(SonicConfiguration.LEFT))) debug.previousPage();
        if (isUnmodifiedDebugKeyPressed(pressed, config.getInt(SonicConfiguration.DOWN))) debug.nextSet();
        if (isUnmodifiedDebugKeyPressed(pressed, config.getInt(SonicConfiguration.UP))) debug.previousSet();
    }

    /** Keeps the modifier contract explicit after the special-stage loop was extracted. */
    private static boolean isUnmodifiedDebugKeyPressed(IntPredicate predicate, int keyCode) {
        return predicate.test(keyCode);
    }

    private static void updateProvider(SpecialStageProvider provider,
                                       GameLoop.SpecialStageObservationPacing pacing,
                                       Runnable updateInput) {
        if (pacing == null) {
            updateInput.run();
            provider.update();
            return;
        }
        for (int pass = 0; pass < pacing.passCount(); pass++) {
            pacing.runPass(pass, provider);
            pacing.afterPass(pass);
        }
    }}
