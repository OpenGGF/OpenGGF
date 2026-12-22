package com.openggf.tools.nativeimage;

import com.openggf.configuration.SonicConfiguration;
import com.openggf.control.InputActionMasks;
import com.openggf.debug.playback.Bk2FrameInput;
import com.openggf.debug.playback.Bk2MovieLoader;
import com.openggf.game.GameServices;
import com.openggf.game.internal.HostedGameMedia;
import com.openggf.game.session.EngineContext;
import com.openggf.game.session.EngineServices;
import com.openggf.game.sonic3k.constants.Sonic3kZoneIds;
import com.openggf.game.soniccd.SonicCdGameModule;
import com.openggf.game.soniccd.objects.common.CdResults;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.tools.GameplayCaptureSession;
import java.nio.file.Path;
import java.util.function.IntFunction;

/**
 * Optional media-backed qualification of the actual executable. Run from a disposable profile.
 * The November native release could exit on the very first Angel Island rewind checkpoint.
 * Feed only controller inputs, hold the live rewind key and check both directions against play.
 */
final class NativeRewindCheck {
    private static final int DEPTH = 60;

    private NativeRewindCheck() {}

    static void run(String[] args) throws Exception {
        if (args.length < 3 || args.length > 4) throw new IllegalArgumentException(
                "--check-rewind s1|s2|s3k|scd media [input.bk2]");
        String game = args[1];
        boolean needsMovie = game.equals("s1") || game.equals("s3k");
        if (needsMovie != (args.length == 4)) throw new IllegalArgumentException(
                needsMovie ? "Missing " + game + " input movie" : "Unexpected movie for " + game);
        Path media = Path.of(args[2]);
        EngineServices.configure(EngineContext.fromLegacySingletonsForBootstrap());
        boolean team = game.equals("s2") || game.equals("s3k");
        var settings = new GameplayCaptureSession.Settings(320, "sonic", team ? "tails" : "", "off", null, null, null);
        if (game.equals("s3k")) {
            // The normal intro exercises the zone's event state before the first player input.
            play(game, media, settings, Sonic3kZoneIds.ZONE_AIZ, NativeRewindCheck::runRight, 1950, 2400, true);
        }
        switch (game) {
            case "s1", "s3k" -> {
                var movie = new Bk2MovieLoader().load(Path.of(args[3]));
                // Green Hill's movie starts at power-on. Flying Battery's first input follows
                // the initial object pass, which the cold level entry still has to run.
                int start = game.equals("s1") ? 840 : -1;
                int zone = game.equals("s1") ? 0 : Sonic3kZoneIds.ZONE_FBZ;
                play(game, media, settings, zone, i -> i + start < 0 ? null : movie.getFrame(i + start),
                        810, movie.getFrameCount() - start, false);
            }
            case "s2", "scd" -> play(game, media, settings, 0, NativeRewindCheck::runRight, 810, 6500, false);
            default -> throw new IllegalArgumentException("Unknown game " + game);
        }
    }

    private static Bk2FrameInput runRight(int frame) {
        boolean jump = frame % 60 < 15;
        int mask = AbstractPlayableSprite.INPUT_RIGHT | (jump ? AbstractPlayableSprite.INPUT_JUMP : 0);
        return new Bk2FrameInput(frame, mask, jump ? InputActionMasks.ACTION_A : 0, false, "");
    }

    private static void play(String game, Path media, GameplayCaptureSession.Settings settings, int zone,
                             IntFunction<Bk2FrameInput> inputs, int holdAt, int limit, boolean intro) throws Exception {
        try (var session = new GameplayCaptureSession(settings)) {
            // The capture helper defaults to no history and skips intros. Use the player settings.
            session.enableLiveRewind();
            GameServices.configuration().setSessionOverride(SonicConfiguration.S3K_SKIP_INTROS, false);
            boolean cd = game.equals("scd");
            if (cd) {
                var module = new SonicCdGameModule();
                session.boot(HostedGameMedia.of(module).openMedia(media), module, zone, 0, settings);
            } else {
                session.boot(media, zone, 0, settings);
            }
            if (!game.equals(GameServices.module().getGameCode())) throw new IllegalArgumentException("Wrong media");
            int scoreAtSignpost = -1;
            String[] history = new String[DEPTH + 1];
            for (int i = 0; i < limit; i++) {
                if (i == holdAt) rewind(session, inputs, holdAt, history);
                step(session, inputs.apply(i));
                if (i >= holdAt - history.length && i < holdAt) {
                    history[i - holdAt + history.length] = state(session);
                }
                if (session.player().getDead()) throw new IllegalStateException(game + " died at input " + i);
                if (i <= holdAt) continue;
                var level = GameServices.level();
                if (cd && GameServices.gameState().isActCompletionSignalActive() && scoreAtSignpost < 0) {
                    scoreAtSignpost = GameServices.gameState().getScore();
                }
                // A standalone CD stage has no campaign caller to advance to the next act.
                // Require both the signpost and actual payout by the results objects.
                boolean cleared = cd ? scoreAtSignpost >= 0 && GameServices.gameState().getScore() > scoreAtSignpost
                        && !level.getObjectManager().activeObjectsOfType(CdResults.class).isEmpty()
                        : level.getCurrentZone() == zone && level.getCurrentAct() == 1;
                if (intro ? i == limit - 1 : cleared) {
                    System.out.println("PASS live rewind " + game + (intro ? " intro" : " act")
                            + " at input " + i + ", " + DEPTH + " reverse and replay frames");
                    return;
                }
            }
            throw new IllegalStateException(game + " did not finish its rewind route");
        }
    }

    private static void step(GameplayCaptureSession session, Bk2FrameInput input) {
        session.step(input);
        GameServices.graphics().runPendingRenderThreadTasks();
    }

    private static String state(GameplayCaptureSession session) {
        return GameServices.level().getFrameCounter() + "," + session.stateLine(0, null);
    }

    private static void rewind(GameplayCaptureSession session, IntFunction<Bk2FrameInput> inputs,
                               int holdAt, String[] history) {
        int before = GameServices.level().getFrameCounter();
        session.holdLiveRewind(true);
        for (int i = DEPTH - 1; i >= 0; i--) {
            // Preserve the button edge for the first input after releasing the rewind key.
            step(session, inputs.apply(holdAt - history.length));
            if (!history[i].equals(state(session))) throw new IllegalStateException("Reverse drift at " + i);
        }
        if (before - GameServices.level().getFrameCounter() != DEPTH) {
            throw new IllegalStateException("Rewind did not move the live clock");
        }
        session.holdLiveRewind(false);
        for (int i = 1; i <= DEPTH; i++) {
            step(session, inputs.apply(holdAt - history.length + i));
            if (!history[i].equals(state(session))) throw new IllegalStateException("Resume drift at " + i);
        }
    }
}
