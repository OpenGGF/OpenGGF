package com.openggf;

import com.openggf.camera.Camera;
import com.openggf.control.InputHandler;
import com.openggf.control.InputHandlerInternalAccess;
import com.openggf.control.LogicalInputSnapshot;
import com.openggf.game.BonusStageProvider;
import com.openggf.game.BonusStageType;
import com.openggf.game.GameMode;
import com.openggf.game.TitleCardProvider;
import com.openggf.game.internal.BonusStageFrameLifecycle;
import com.openggf.game.resources.PlcFrameLifecycleCoordinator.PlcLifecycleFrame;
import com.openggf.game.resources.PlcLifecyclePhase;
import com.openggf.game.session.GameplayModeContext;
import com.openggf.level.LevelManager;
import com.openggf.sprites.managers.SpriteManager;

/** Runs bonus frames for a loop whose session owns the current visit. */
final class GameLoopBonusFrameDriver {
    interface Host {
        GameMode currentMode();
        GameplayModeContext boundGameplayContext();
        LevelManager level();
        Camera camera();
        SpriteManager sprites();
        TitleCardProvider titleCard();
        boolean holdsSourceGameplayDuringFade();
        void updateFade();
        void bindFrame(PlcLifecycleFrame frame);
        void updateTitle();
    }

    private final Host host;
    private final GameLoopBonusStageSession bonusSession;

    GameLoopBonusFrameDriver(Host host, GameLoopBonusStageSession bonusSession) {
        this.host = host;
        this.bonusSession = bonusSession;
    }

    boolean dispatchPendingEntry(boolean allowEntry) {
        BonusStageType request = host.level().consumeBonusStageRequest();
        if (request != null && allowEntry) {
            bonusSession.enterBonusStage(request);
        }
        return bonusSession.isTransitionPending();
    }

    /** Returns null for a row still owned by the recording driver, including interior lag. */
    LevelFrameResult stepRecordedFrame(InputHandler inputHandler, LogicalInputSnapshot input,
            boolean gameplayRow, Runnable beforeGameplay, LevelFrameStep.StepWrapper stepWrapper) {
        boolean playBonus = gameplayRow && host.currentMode() == GameMode.BONUS_STAGE;
        if (!bonusSession.isTransitionPending() && host.currentMode() != GameMode.TITLE_CARD && !playBonus) {
            return null;
        }
        if (inputHandler == null) {
            throw new IllegalStateException("A recorded bonus visit requires the loop's input handler");
        }

        GameplayModeContext context = host.boundGameplayContext();
        return InputHandlerInternalAccess.withNativeInput(inputHandler, input,
                () -> GameLoopPlcLifecycle.runLogicalIteration(context.plcFrameLifecycle(), context,
                        host.holdsSourceGameplayDuringFade(), host::updateFade, frame -> {
                            if (frame.isOwnedBy(PlcLifecyclePhase.PALETTE_FADE)) {
                                return LevelFrameResult.HELD;
                            }
                            host.bindFrame(frame);
                            try {
                                if (host.currentMode() == GameMode.TITLE_CARD) {
                                    host.updateTitle();
                                } else if (playBonus && host.currentMode() == GameMode.BONUS_STAGE
                                        && !bonusSession.isTransitionPending()) {
                                    prepareFrame();
                                    beforeGameplay.run();
                                    host.sprites().publishHeldInputForLevelEvents(inputHandler);
                                    BonusStageProvider provider = bonusSession.provider();
                                    LevelFrameResult result = executeFrame(frame, inputHandler, stepWrapper);
                                    finishFrame(provider);
                                    completeIfRequested();
                                    return result;
                                }
                                return LevelFrameResult.HELD;
                            } finally {
                                host.bindFrame(null);
                            }
                        }));
    }

    void prepareFrame() {
        // Title elements continue sliding out after bonus gameplay starts.
        BonusStageFrameLifecycle.updateOverlay(host.titleCard(), host.boundGameplayContext().getWorldSession());
        BonusStageFrameLifecycle.ensureBootstrapPresent(bonusSession.provider(), host.level().getObjectManager());
    }

    LevelFrameResult executeFrame(PlcLifecycleFrame frame, InputHandler input, LevelFrameStep.StepWrapper wrapper) {
        return LevelFrameStep.execute(LevelFrameContext.from(host.boundGameplayContext()), frame,
                PlcLifecyclePhase.ORDINARY_LEVEL, host.level(), host.camera(),
                () -> host.sprites().update(input), wrapper);
    }

    void finishFrame(BonusStageProvider provider) {
        // Hurt-landing can clear tile priority during the player step.
        bonusSession.forcePlayerHighPriorityInBonusStage();
        BonusStageFrameLifecycle.updateProvider(provider);
    }

    void completeIfRequested() {
        BonusStageProvider provider = bonusSession.provider();
        if (provider != null && provider.isStageComplete()) {
            bonusSession.exitBonusStage();
        }
    }
}
