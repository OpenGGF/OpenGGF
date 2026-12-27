package com.openggf;

import com.openggf.control.InputHandler;
import com.openggf.game.GameMode;
import com.openggf.game.GameplayObservation.Phase;
import com.openggf.game.TitleCardProvider;
import com.openggf.game.presentation.RewindPresentation;
import com.openggf.game.session.EngineContext;
import com.openggf.game.session.SessionManager;
import com.openggf.game.session.WorldSessionPolicyAccess;

import java.util.function.BooleanSupplier;

/** Samples policy lifetime around the ordinary pacing owner; it never schedules a native tick. */
final class GameLoopWorldPolicyPresentation {
    record Before(boolean setup, boolean paused, boolean held) { }

    private GameLoopWorldPolicyPresentation() { }

    static void renderOverlay(GameLoop loop, EngineContext engineServices) {
        // A parked game keeps its world published for resume. Its last HUD belongs to that game.
        if (loop.suspension.parked()) return;
        var context = loop.resolveGameplayModeContext();
        var world = context == null ? SessionManager.getCurrentWorldSession() : context.getWorldSession();
        boolean drawPolicies = WorldSessionPolicyAccess.hasPolicies(world);
        boolean drawHostedRun = loop.hostedRuns.isActive() && loop.camera != null;
        if (!drawPolicies && !drawHostedRun) return;
        var graphics = engineServices.graphics();
        graphics.resetForFixedFunction();
        // Native widescreen can draw a wider picture around the 320-pixel simulation camera.
        var canvas = new com.openggf.mods.ui.LevelOverlayCanvas(
                graphics, graphics.getProjectionWidth(), graphics.getConfiguredScreenHeightPx());
        if (drawPolicies) WorldSessionPolicyAccess.drawOverlay(world, canvas);
        if (drawHostedRun) loop.hostedRuns.drawOverlay(canvas);
        // PixelCanvas queues rectangles. Complete them in this post-fade pass,
        // rather than letting the following frame draw them beneath its fade.
        graphics.flushScreenSpace();
    }

    static RewindPresentation controlledRewind(GameLoop loop) {
        if (loop.getCurrentGameMode() != GameMode.LEVEL || loop.isPaused()) {
            return RewindPresentation.NONE;
        }
        var controller = com.openggf.game.mode.ControlledFrameRuntime.controller(loop.resolveGameplayModeContext());
        return controller == null ? RewindPresentation.NONE
                : java.util.Objects.requireNonNullElse(controller.rewindPresentation(),
                        RewindPresentation.NONE);
    }

    static Before capture(GameLoop loop, TitleCardProvider titleCard) {
        boolean setup = loop.getCurrentGameMode() != GameMode.LEVEL || loop.levelManager == null
                || loop.levelManager.hasPendingInitialProcessSpritesPass()
                || titleCard != null && titleCard.isOverlayActive();
        boolean paused = loop.isPaused() || loop.gameState != null && loop.gameState.isGamePaused();
        boolean held = loop.resolveGameplayModeContext() != null
                && WorldSessionPolicyAccess.holdsGameplay(loop.resolveGameplayModeContext().getWorldSession());
        return new Before(setup, paused, held);
    }

    static void publish(GameLoop loop, Before before, TitleCardProvider titleCard, InputHandler input,
                        EngineContext services, BooleanSupplier rewinding,
                        BooleanSupplier pacingEligible, BooleanSupplier fading) {
        var context = loop.resolveGameplayModeContext();
        GameMode mode = loop.getCurrentGameMode();
        if (context != null) {
            Phase phase = rewinding.getAsBoolean() ? Phase.REWIND
                    : loop.isPaused() || loop.gameState != null && loop.gameState.isGamePaused() ? Phase.PAUSED
                    : mode == GameMode.SPECIAL_STAGE || mode == GameMode.BONUS_STAGE ? Phase.STAGE
                    : before.paused() ? Phase.PAUSED
                    : before.setup() || mode != GameMode.LEVEL ? Phase.SETUP
                    : loop.levelManager == null || loop.levelManager.hasPendingInitialProcessSpritesPass()
                        || titleCard != null && titleCard.isOverlayActive() ? Phase.SETUP
                    : !pacingEligible.getAsBoolean() || fading.getAsBoolean() ? Phase.TRANSITION
                    : before.held() ? Phase.HELD : Phase.ACTIVE;
            WorldSessionPolicyAccess.onPresentation(context, input.logical(), phase);
        } else if (mode == GameMode.TITLE_SCREEN || mode == GameMode.DATA_SELECT) {
            WorldSessionPolicyAccess.onMenuPresentation(SessionManager.getCurrentWorldSession(), input.logical(),
                    services.graphics().getProjectionWidth(), Math.max(1, (int) services.graphics().getScreenHeight()),
                    services.audio()::playSfx);
        }
    }
}
