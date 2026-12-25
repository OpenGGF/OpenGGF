package com.openggf;

import com.openggf.audio.AudioManager;
import com.openggf.control.InputHandler;
import com.openggf.control.InputHandlerInternalAccess;
import com.openggf.game.GameMode;
import com.openggf.game.mutators.GameplayMutatorPacing;
import com.openggf.game.session.GameplayModeContext;
import com.openggf.game.session.WorldSessionPolicyAccess;
import com.openggf.level.Level;
import com.openggf.level.LevelMotionAccess;

import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Supplier;

/** Interactive presentation pump; the canonical simulation entry remains one whole native tick. */
final class GameLoopGameplayPacing {
    private GameLoopGameplayPacing() { }

    static boolean step(GameLoop loop, GameplayModeContext context, Supplier<Level> level,
                        InputHandler input, AudioManager audio, BooleanSupplier eligible,
                        BooleanSupplier outsideRewind, BooleanSupplier rewindOwner,
                        Consumer<GameplayMutatorPacing> zeroStep,
                        GameLoopSpecialStageInput specialInput, boolean audioOwned, LevelMotionAccess.Paced motion) {
        context = context != null && context.isGameplayRuntimeReady() ? context : null;
        var module = context == null ? null : context.getWorldSession().getGameModule();
        var boundary = GameLoopPacingBoundary.capture(loop, context, context == null ? null : level.get());
        boolean rewindWasActive = rewindOwner.getAsBoolean();
        BooleanSupplier outsideRewindAllowed = () -> outsideRewind.getAsBoolean() && !loop.resolveFadeManager().isActive();
        boolean restoredBefore = rewindWasActive && boundary.same(loop, level, outsideRewindAllowed);
        var runtime = context == null ? null : WorldSessionPolicyAccess.getService(
                context.getWorldSession(), GameplayMutatorPacing.class);
        final var pumpContext = context;
        BooleanSupplier pauseOwnsPacing = () -> loop.getCurrentGameMode() == com.openggf.game.GameMode.LEVEL
                && GameLoopCampaignPause.blocksPacing(pumpContext, input);
        boolean paced = module != null && eligible.getAsBoolean() && !pauseOwnsPacing.getAsBoolean();
        boolean modified = paced && runtime != null && runtime.policy().gameplaySpeedPercent() != 100
                && module.gameplayFrameController() == null && !loop.resolveFadeManager().isActive();
        BooleanSupplier pumpAllowed = () -> eligible.getAsBoolean() && !pauseOwnsPacing.getAsBoolean()
                && (!modified || !loop.resolveFadeManager().isActive())
                && (pumpContext==null || !WorldSessionPolicyAccess.holdsGameplay(pumpContext.getWorldSession()));
        double rate = !paced ? 1.0 : modified
                ? (runtime.policy().audioFollowsSpeed() ? runtime.policy().gameplaySpeedPercent() / 100.0 : 1.0)
                : module.gameplayAudioPlaybackRate();
        rate = Double.isFinite(rate) ? Math.clamp(rate, modified ? 0.25 : 1.0, 32.0) : 1.0;
        if (rate != 1.0 || audioOwned) audio.setForwardPlaybackRate(rate);
        audioOwned = rate != 1.0;
        boolean held = context != null && paced && loop.getCurrentGameMode() == com.openggf.game.GameMode.LEVEL
                && WorldSessionPolicyAccess.holdsGameplay(context.getWorldSession()) && !loop.resolveFadeManager().isActive()
                && (context.getGameStateManager()==null || !context.getGameStateManager().isGamePaused());
        int steps = held ? 0 : modified ? runtime.stepsForPresentation()
                : paced ? Math.clamp(module.gameplayStepsPerFrame(), 1, 32) : 1;
        boolean interrupted = !paced || runtime != null && !modified
                && (module.gameplayFrameController() != null || loop.resolveFadeManager().isActive());
        if (interrupted && runtime != null && !restoredBefore) runtime.clearPendingInput();
        if (interrupted) InputHandlerInternalAccess.discardRetainedGameplayInput(input);
        boolean levelPicture = motion != null && !held && context != null && boundary.mode() == GameMode.LEVEL
                && (context.getGameStateManager() == null || !context.getGameStateManager().isGamePaused())
                && loop.levelManager != null;
        boolean observeMotion = levelPicture && modified
                && motion.prepare(loop.levelManager, boundary, runtime.policy().gameplaySpeedPercent());
        // A module's own remainder. Game Speed keeps the saved-interpolation path above.
        // Rewind and anything outside a forward level present the exact tick.
        int moduleRemainder = -1;
        Integer admitted = admitModuleRemainder(levelPicture && !modified && paced, rewindOwner.getAsBoolean(), module);
        if (!observeMotion && admitted != null && motion.prepareModulePhase(loop.levelManager, boundary)) {
            observeMotion = true;
            moduleRemainder = admitted;
        }
        if (steps == 0) {
            zeroStep.accept(runtime);
            if(held && runtime!=null) runtime.clearPendingInput();
        } else {
            boolean special = loop.getCurrentGameMode() == com.openggf.game.GameMode.SPECIAL_STAGE;
            if (!special && runtime != null && runtime.hasPendingInput() && !restoredBefore) {
                InputHandlerInternalAccess.retainGameplayInput(input, runtime.pendingPlayer1(), runtime.pendingPlayer2());
                runtime.clearPendingInput();
            }
            Runnable wholeStep = special && (modified || restoredBefore || runtime != null && runtime.hasPendingInput())
                    ? () -> specialInput.runPresentationTick(boundary.special(), !restoredBefore && modified, loop::step)
                    : loop::step;
            Runnable tick = !observeMotion ? wholeStep : () -> {
                wholeStep.run();
                if (boundary.same(loop, level, pumpAllowed)) motion.observeTick(loop.spriteManager);
            };
            tick.run();
            for (int i = 1; i < steps && boundary.same(loop, level, pumpAllowed); i++) tick.run();
        }
        if (!boundary.same(loop, level, pumpAllowed)) {
            boolean restoredAfter = (rewindWasActive || rewindOwner.getAsBoolean())
                    && boundary.same(loop, level, outsideRewindAllowed);
            if (runtime != null && !restoredAfter) runtime.clearPendingInput();
            InputHandlerInternalAccess.discardRetainedGameplayInput(input);
            if (audioOwned) audio.setForwardPlaybackRate(1.0);
            audioOwned = false;
        } else if (observeMotion) {
            motion.complete(moduleRemainder >= 0 ? moduleRemainder : runtime.remainder());
        }
        return audioOwned;
    }

    /**
     * Hundredths already budgeted past this frame's whole steps, or null to present
     * the exact tick. The remainder is the only phase; audio rate is not consulted.
     * Out-of-range remainders, rewind, and a step budget Game Speed already owns are null.
     */
    static Integer admitModuleRemainder(boolean forwardLevelSteps, boolean rewinding, com.openggf.game.GameModule module) {
        if (!forwardLevelSteps || rewinding || module == null || !module.requestsPresentationInterpolation()) return null;
        int remainder = module.presentationRemainderHundredths();
        return remainder >= 0 && remainder <= 99 ? remainder : null;
    }

}
