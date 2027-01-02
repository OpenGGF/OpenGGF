package com.openggf;

import com.openggf.control.InputHandler;
import com.openggf.game.GameMode;
import com.openggf.game.GameplayObservation.Phase;
import com.openggf.game.TitleCardProvider;
import com.openggf.game.presentation.RewindPresentation;
import com.openggf.game.session.EngineContext;
import com.openggf.game.session.SessionManager;
import com.openggf.game.session.WorldSessionPolicyAccess;
import com.openggf.graphics.pipeline.RenderPhase;
import com.openggf.mods.ui.LevelOverlayCanvasAccess;

import java.util.function.BooleanSupplier;

/** Samples policy lifetime around the ordinary pacing owner; it never schedules a native tick. */
final class GameLoopWorldPolicyPresentation {
    record Before(boolean setup, boolean paused, boolean held) { }

    private GameLoopWorldPolicyPresentation() { }

    /** Observer menus and diagnostics remain readable after the gameplay fade. */
    static void renderWorldOverlay(GameLoop loop, EngineContext engineServices) {
        // A parked game keeps its world published for resume. Its last HUD belongs to that game.
        if (loop.suspension.parked()) return;
        var context = loop.resolveGameplayModeContext();
        var world = context == null ? SessionManager.getCurrentWorldSession() : context.getWorldSession();
        String stock = loop.getCurrentGameMode() == GameMode.LEVEL
                ? com.openggf.level.LevelArtInternalAccess.stockLookSeats(loop.levelManager) : "";
        if (stock.isEmpty() && !WorldSessionPolicyAccess.hasPolicies(world)) return;
        var graphics = engineServices.graphics();
        graphics.resetForFixedFunction();
        var ui = graphics.getUiRenderPipeline();
        if (ui != null) ui.getRenderOrderRecorder().recordPostFadeDiagnostic("WorldPolicyOverlay");
        var canvas = new com.openggf.mods.ui.LevelOverlayCanvas(
                graphics, graphics.getProjectionWidth(), graphics.getConfiguredScreenHeightPx());
        WorldSessionPolicyAccess.drawOverlay(world, canvas);
        if (!stock.isEmpty()) {
            String label = com.openggf.i18n.UiMessages.text("workshop.stock_look", java.util.Map.of("players", stock));
            int width = canvas.textWidth(label);
            int x = (canvas.width() - width) / 2;
            canvas.fill(x - 4, canvas.height() - 46, width + 8, 16, 0xe0001038);
            canvas.text(label, x, canvas.height() - 43, 0xffffdf60);
        }
        var pause = com.openggf.control.CoopLocalInput.pause(loop.getInputHandler());
        if (pause instanceof com.openggf.game.coop.CoopPause menu) menu.draw(canvas);
        graphics.flushScreenSpace();
    }

    static void renderOverlay(GameLoop loop, EngineContext engineServices) {
        boolean replay = loop.hostedRuns.hasResultOverlay();
        if (loop.camera == null || (!loop.hostedRuns.isActive() && !replay)) return;
        var graphics = engineServices.graphics();
        graphics.resetForFixedFunction();
        var ui = graphics.getUiRenderPipeline();
        if (ui != null) ui.getRenderOrderRecorder().record(RenderPhase.OVERLAY, "HostedRunOverlay");
        // Native widescreen can draw a wider picture around the 320-pixel simulation camera.
        var canvas = LevelOverlayCanvasAccess.forHud(graphics);
        loop.hostedRuns.drawOverlay(canvas);
        if (replay) {
            graphics.flushScreenSpace();
            ModSceneLauncher.drawOver(loop, graphics, canvas.width(), canvas.height());
        }
        // Complete every queued rectangle before the screen transition.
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
