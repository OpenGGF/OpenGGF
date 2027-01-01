package com.openggf;

import com.openggf.camera.Camera;
import com.openggf.control.NativeTouchMenu;
import com.openggf.control.TouchControlContext;
import com.openggf.control.TouchStageControls;
import com.openggf.game.BonusStageType;
import com.openggf.game.DataSelectProvider;
import com.openggf.game.GameMode;
import com.openggf.game.GameServices;
import com.openggf.game.LevelDebugPlacement;
import com.openggf.game.LevelSelectProvider;
import com.openggf.game.TitleScreenProvider;
import com.openggf.game.TouchControlContexts;
import com.openggf.game.dataselect.DataSelectPresentationProvider;
import com.openggf.game.internal.LevelDebugPlacementProvider;

import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

/** Resolves touch controls and routes commands to the active native menu or visit owner. */
final class GameLoopTouchMenus {
    private final GameLoop loop;
    private final Supplier<Camera> camera;
    private final Supplier<DataSelectProvider> dataSelect;
    private final Supplier<LevelSelectProvider> levelSelect;
    private final BooleanSupplier demoOwnsInput;
    private final GameLoopContinueCoordinator continueScreen;
    private final GameLoopNativeMenus nativeMenuFlow;
    private final GameLoopBonusStageSession bonusSession;
    private final GameLoopSpecialStageLifecycle specialStageLifecycle;
    private final GameLoopEndingSession endingSession;

    GameLoopTouchMenus(GameLoop loop, Supplier<Camera> camera, Supplier<DataSelectProvider> dataSelect, Supplier<LevelSelectProvider> levelSelect,
                       BooleanSupplier demoOwnsInput, GameLoopContinueCoordinator continueScreen,
                       GameLoopNativeMenus nativeMenuFlow, GameLoopBonusStageSession bonusSession,
                       GameLoopSpecialStageLifecycle specialStageLifecycle, GameLoopEndingSession endingSession) {
        this.loop = loop;
        this.camera = camera;
        this.dataSelect = dataSelect;
        this.levelSelect = levelSelect;
        this.demoOwnsInput = demoOwnsInput;
        this.continueScreen = continueScreen;
        this.nativeMenuFlow = nativeMenuFlow;
        this.bonusSession = bonusSession;
        this.specialStageLifecycle = specialStageLifecycle;
        this.endingSession = endingSession;
    }

    TouchControlContext touchControlContext(boolean modal) {
        var currentGameMode = loop.getCurrentGameMode();
        Object provider = switch (currentGameMode) {
            case TITLE_SCREEN, OPTIONS, LEVEL_SELECT -> touchMenuProvider();
            default -> null;
        };
        NativeTouchMenu menu = provider instanceof NativeTouchMenu m ? m : null;
        // A modal title owns its hit targets and Back just like an in-level configuration
        // overlay. Leave taps as pointer clicks instead of synthesising Start.
        if (currentGameMode == GameMode.TITLE_SCREEN && menu == null
                && provider instanceof TitleScreenProvider title && title.ownsEscapeInput()) {
            modal = true;
        }
        var context = TouchControlContexts.resolve(currentGameMode, modal, menu, demoOwnsInput.getAsBoolean());
        Camera view = camera.get();
        if (context == TouchControlContext.GAMEPLAY && view != null && !view.isLevelStarted()) {
            var player = view.getFocusedSprite();
            if (player != null && player.isControlLocked()) return TouchControlContext.CINEMATIC;
        }
        if (context == TouchControlContext.GAMEPLAY) {
            var gameplay = loop.resolveGameplayModeContext();
            var heroes = gameplay == null ? null : gameplay.getHeroesMode();
            if (heroes != null && heroes.usesSwitchControls()) return TouchControlContext.SIX_BUTTON_GAMEPLAY;
        }
        if (!modal && currentGameMode == GameMode.SPECIAL_STAGE_RESULTS && specialStageLifecycle.ownsStartInput()) {
            return TouchControlContext.CONFIRM;
        }
        return placementControls(currentGameMode, context, provider instanceof TitleScreenProvider title && title.isExiting());
    }

    private TouchControlContext placementControls(GameMode mode, TouchControlContext context, boolean leavingTitle) {
        if (loop.gameState == null || loop.hostedRuns.isActive()) return context;
        if (context == TouchControlContext.GAMEPLAY) {
            var placement = LevelDebugPlacement.of(loop.gameState);
            if (!placement.isCheatEnabled()) return context;
            var rules = LevelDebugPlacement.provider(loop.levelManager);
            if (!LevelDebugPlacement.engineMode(loop.configService, rules) && rules.allowsPlacement(loop.levelManager)) {
                return TouchControlContext.DEBUG_GAMEPLAY;
            }
        }
        boolean select = context == TouchControlContext.MENU
                && (mode == GameMode.LEVEL_SELECT || mode == GameMode.DATA_SELECT);
        boolean loading = context == TouchControlContext.TRANSITION && mode == GameMode.TITLE_CARD
                || context == TouchControlContext.TITLE && leavingTitle;
        if (select || loading) {
            // The title can hide its pad before LevelManager has bound the first level.
            var rules = GameServices.module().getGameService(LevelDebugPlacementProvider.class);
            var placement = LevelDebugPlacement.of(loop.gameState);
            if (!LevelDebugPlacement.engineMode(loop.configService, rules)
                    && rules.canArmWithA(placement)) {
                return select ? TouchControlContext.DEBUG_SELECT : TouchControlContext.DEBUG_ENTRY;
            }
        }
        return context;
    }

    TouchStageControls.Directions touchDirections() {
        var provider = switch (loop.getCurrentGameMode()) {
            case SPECIAL_STAGE -> loop.getActiveSpecialStageProvider();
            case BONUS_STAGE -> bonusSession.provider();
            default -> null;
        };
        return provider instanceof TouchStageControls controls
                ? controls.touchDirections() : TouchStageControls.Directions.ALL;
    }

    boolean canPreservePausedVisit() {
        // Resuming Slots from the shelf can leave its next reward sound behind the
        // parked audio timeline. Use the confirmed return path for this visit.
        var bonus = loop.getCurrentGameMode() == GameMode.BONUS_STAGE ? bonusSession.provider() : null;
        return (bonus == null || bonus.getActiveType() != BonusStageType.SLOT_MACHINE)
                && loop.suspension.canPreserveVisit();
    }

    void leavePause(boolean preserveVisit) {
        if (preserveVisit) loop.suspension.leave();
        else loop.fadeOutTo(loop::returnToMasterTitle);
    }

    private Object touchMenuProvider() {
        return switch (loop.getCurrentGameMode()) {
            case TITLE_SCREEN -> loop.getTitleScreenProviderLazy();
            case DATA_SELECT -> {
                var provider = dataSelect.get();
                yield provider instanceof DataSelectPresentationProvider presentation
                        ? presentation.delegate() : provider;
            }
            case LEVEL_SELECT -> levelSelect.get();
            default -> nativeMenuFlow.touchScreen();
        };
    }

    NativeTouchMenu.Tap tapNativeChoice(int x, int y) {
        if (!loop.resolveFadeManager().isActive() && touchMenuProvider() instanceof NativeTouchMenu menu) {
            return menu.tapChoice(x, y);
        }
        return NativeTouchMenu.Tap.IGNORED;
    }

    void backFromTouchScreen() {
        if (loop.resolveFadeManager().isActive()) return;
        if (touchMenuProvider() instanceof NativeTouchMenu menu && menu.back()) return;
        switch (loop.getCurrentGameMode()) {
            case DATA_SELECT -> loop.fadeOutTo(() -> {
                var provider = dataSelect.get();
                if (provider != null) provider.reset();
                continueScreen.returnToTitleScreen();
            });
            case LEVEL_SELECT -> loop.fadeOutTo(() -> {
                var provider = levelSelect.get();
                if (provider != null) provider.reset();
                continueScreen.returnToTitleScreen();
            });
            case OPTIONS, COMPETITION_MENU -> loop.fadeOutTo(() -> {
                nativeMenuFlow.closeForTitle();
                continueScreen.returnToTitleScreen();
            });
            // Blue Spheres opens directly from Extras on the game shelf.
            case TITLE_SCREEN, BLUE_SPHERES, SPECIAL_STAGE_RESULTS, CONTINUE_SCREEN, COMPETITION_RESULTS ->
                    loop.suspension.leave();
            default -> { }
        }
    }

    void skipTouchSequence(Runnable pressStart) {
        if (demoOwnsInput.getAsBoolean()) {
            pressStart.run();
        } else if (!loop.resolveFadeManager().isActive()) {
            endingSession.exitEndingToTitleScreen();
        }
    }
}
