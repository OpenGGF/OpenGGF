package com.openggf.tools;

import com.openggf.configuration.SonicConfiguration;
import com.openggf.debug.playback.Bk2FrameInput;
import com.openggf.game.BonusStageType;
import com.openggf.game.GameId;
import com.openggf.game.GameMode;
import com.openggf.game.GameModuleRegistry;
import com.openggf.game.GameServices;
import com.openggf.game.internal.HostedGameMedia;
import com.openggf.game.soniccd.CdDiscDataSource;

import java.nio.file.Path;

/**
 * Exercise the screens missed by level-only Android profile collection.
 * Based on the four slow-tablet workloads from 29 December 2026.
 * Uses the same headless sessions and entry requests as gameplay capture.
 * Run via gameplay_profile.py refresh with the four verified game inputs.
 */
public final class GameplayProfileScenes {
    public static void main(String[] args) throws Exception {
        String game = args[0];
        GameMode mode = GameMode.valueOf(args[1]);
        String zone = args[3];
        int act = Integer.parseInt(args[4]);
        String action = args[5];
        boolean title = mode == GameMode.TITLE_SCREEN || mode == GameMode.OPTIONS;
        var settings = new GameplayCaptureSession.Settings(400, "sonic",
                game.equals("s2") || game.equals("s3k") ? "tails" : "", "off", null,
                null, null, null, false, false, null, null, false, null, false, false, "NATIVE", "NORMAL");
        var module = game.equals("scd") ? GameModuleRegistry.createStockModule(GameId.SCD) : null;
        var media = HostedGameMedia.of(module);
        try (var disc = media == null ? null : (CdDiscDataSource) media.openConfiguredMedia();
             var session = new GameplayCaptureSession(settings)) {
            if (title) session.startAtTitle();
            GameServices.configuration().setSessionOverride(SonicConfiguration.REWIND_BUDGET_SCOPE, "off");
            if (disc != null) {
                var level = media.levelNamed(zone, act);
                session.boot(disc, module, level.zone(), level.act(), settings);
            } else {
                session.boot(Path.of(args[2]), GameplayCaptureTool.ZoneIds.resolve(game, zone), act - 1, settings);
            }
            int frames = switch (mode) {
                case TITLE_SCREEN, OPTIONS -> 840;
                case SPECIAL_STAGE -> 960;
                case BONUS_STAGE -> 420;
                case LEVEL_SELECT -> 170;
                default -> 230;
            };
            int visited = 0;
            for (int frame = 1; frame <= frames; frame++) {
                if (frame == 61) {
                    if (mode == GameMode.SPECIAL_STAGE) session.loop().enterSpecialStage();
                    if (mode == GameMode.LEVEL_SELECT) session.loop().enterLevelSelect();
                    if (action.equals("next")) GameServices.level().requestNextAct();
                    if (mode == GameMode.BONUS_STAGE) {
                        GameServices.level().requestBonusStageEntry(BonusStageType.valueOf(action));
                    }
                }
                // Use the title skip and options selection from the tablet run.
                boolean start = title && (frame == 120 || frame == 270 || frame == 480 || frame == 800);
                int buttons = frame <= 60 || title ? 0 : 8 | (frame % 81 < 21 ? 16 : 0);
                if (mode == GameMode.OPTIONS && frame == 720) buttons = 1;
                session.step(new Bk2FrameInput(frame, buttons, (buttons & 16) == 0 ? 0 : 1, start, ""));
                if (session.loop().getCurrentGameMode() == GameMode.LEVEL_SELECT) {
                    // GameplayCaptureSession normally paints the underlying level in this mode.
                    var screen = session.loop().getLevelSelectProvider();
                    screen.setViewportWidth(session.width());
                    GameServices.graphics().resetForFixedFunction();
                    screen.draw();
                    GameServices.graphics().flushScreenSpace();
                } else {
                    session.renderFrame();
                }
                if (session.loop().getCurrentGameMode() == mode) visited++;
            }
            if (visited == 0) throw new IllegalStateException(game + " never entered " + mode);
            System.err.println(game + " " + mode + " rendered " + visited + " pictures");
        }
    }
}
