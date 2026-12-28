package openggf.racing.server.verifier;

import openggf.timeattack.AttemptStartDescriptor;
import openggf.timeattack.CompetitionRoomSettings;
import openggf.timeattack.AttemptInputRecording;
import openggf.timeattack.TimeAttackLaunchRequest;
import openggf.timeattack.GhostStore;
import openggf.timeattack.TimeAttackRuntime;

import com.openggf.audio.AudioManagerInternalAccess;
import com.openggf.capture.GlReadPixelsGrabber;
import com.openggf.audio.AudioRules;
import com.openggf.audio.smps.SmpsLoader;
import com.openggf.game.arena.MonitorRule;
import com.openggf.game.sonic2.audio.Sonic2AudioProfile;
import com.openggf.game.arena.RaceClock;
import com.openggf.game.arena.RaceEvent;
import com.openggf.game.arena.RaceEventResult;
import com.openggf.game.arena.RaceSignal;
import com.openggf.game.arena.SwapTarget;
import com.openggf.game.session.GameplayRunPolicy;
import com.openggf.mods.run.TrackKind;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import com.openggf.configuration.SonicConfiguration;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.data.Rom;
import com.openggf.game.GameModule;
import com.openggf.game.GameServices;
import com.openggf.game.StockGameDataSources;
import com.openggf.mods.run.NativePlayerPose;
import com.openggf.game.session.EngineContext;
import com.openggf.game.session.EngineServices;
import com.openggf.game.session.GameplaySessionFactory;
import com.openggf.game.session.GameplayTeamBootstrap;
import com.openggf.game.session.SessionManager;
import com.openggf.graphics.GraphicsSceneInternalAccess;
import com.openggf.graphics.OrthoMatrix;
import com.openggf.level.LevelManager.LevelRenderOptions;
import com.openggf.mods.run.RunLevelStart;
import com.openggf.mods.run.RunStep;
import com.openggf.net.ghost.GhostFrame;
import com.openggf.net.ghost.GhostFrameCodec;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.tools.RecordingFrameDriver;
import com.openggf.tools.PresentationOffscreenTestContext;
import com.openggf.trace.replay.TraceReplaySessionBootstrap;

import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.function.IntConsumer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TestAttemptReplayHarness {
    @Test
    @RequiresRom(SonicGame.SONIC_1)
    void moderationVideoShowsThePlayerAndMatchesTheNonRenderingReplay() throws Exception {
        Path rom = Path.of(System.getProperty("sonic1.rom.path", "s1.gen"));
        var input = new AttemptInputRecording(new AttemptStartDescriptor(
                "s1", 0, 0, "sonic", AttemptReplayHarness.fingerprintForRom(rom)));
        for (int i = 0; i < 30; i++) input.appendFrame(AbstractPlayableSprite.INPUT_RIGHT, false);
        checkPresentation(input, rom, frame -> {
            if (frame != input.frameCount() - 1) return;
            var camera = GameServices.camera();
            var player = camera.getFocusedSprite();
            int x = player.getCentreX() - camera.getX();
            int y = player.getCentreY() - camera.getY();
            try (var crop = new GlReadPixelsGrabber(x - 16, 224 - y - 16, 32, 32)) {
                byte[] picture = crop.grab().clone();
                // Negative control at the same step and camera, with only the player omitted.
                GameServices.level().drawWithRenderOptions(GameServices.sprites(),
                        new LevelRenderOptions(false, true, true, true, true, true, true));
                GraphicsSceneInternalAccess.flushHostScene(GameServices.graphics());
                assertFalse(java.util.Arrays.equals(picture, crop.grab()), "missing player in replay");
            }
        });
    }

    @Test
    @RequiresRom(SonicGame.SONIC_2)
    void moderationVideoShowsTheLiveSwapFlash() throws Exception {
        Path rom = Path.of(System.getProperty("sonic2.rom.path", "s2.gen"));
        var input = new AttemptInputRecording(new AttemptStartDescriptor(
                "s2", 0, 0, "sonic", AttemptReplayHarness.fingerprintForRom(rom),
                TrackKind.ACT, CompetitionRoomSettings.Mode.COMPETITION, MonitorRule.COMPETITION_ITEMS,
                GameplayRunPolicy.DeathRestart.FAST_FROM_CHECKPOINT, true));
        // A partner near the start trades places with a runner further down the track.
        var partner = new SwapTarget(111, 648, 0, 0, false, false, 2, false, 0, 0, 0);
        for (int i = 0; i < 110; i++) {
            if (i == 100) input.appendEvent(i, new RaceEvent.SwapApply(42, partner));
            input.appendFrame(AbstractPlayableSprite.INPUT_RIGHT, false);
        }
        checkPresentation(input, rom, frame -> {
            if (frame != 101) return;
            try (var pixels = new GlReadPixelsGrabber(320, 224)) {
                byte[] presented = pixels.grab().clone();
                // Draw the same world without the swap's palette projection.
                GameServices.level().drawWithRenderOptions(GameServices.sprites(), LevelRenderOptions.gameplay());
                GraphicsSceneInternalAccess.flushHostScene(GameServices.graphics());
                assertFalse(java.util.Arrays.equals(presented, pixels.grab()), "missing swap flash");
            }
        });
    }

    private static void checkPresentation(AttemptInputRecording input, Path rom, IntConsumer inspect) throws Exception {
        var reference = AttemptReplayHarness.replay(input, rom);
        assertNull(reference.failureReason());
        try (var context = PresentationOffscreenTestContext.openConfigured(320, 224,
                PresentationOffscreenTestContext.LegacyProfile.ENGINE_CORE)) {
            var graphics = EngineServices.current().graphics();
            try {
                graphics.setHeadlessMode(false);
                graphics.init(com.openggf.Engine.RESOURCES_SHADERS_PIXEL_SHADER_GLSL);
                float[] projection = new float[16];
                OrthoMatrix.ortho2D(projection, 0, 320, 0, 224);
                graphics.setProjectionMatrixBuffer(projection);
                graphics.setProjectionWidth(320);
                int[] count = {0};
                var rendered = AttemptReplayHarness.replay(input, rom, ignored -> { }, List.of(), arena -> {
                    ReplayVideo.drawScene(arena);
                    inspect.accept(count[0]++);
                });
                assertEquals(input.frameCount(), count[0]);
                assertEquals(reference, rendered);
            } finally {
                graphics.cleanup();
            }
        }
    }

    @Test
    void replayIsDeterministicAndDoctoredInputsDiverge() throws Exception {
        Path rom = s3kRom();
        String fingerprint = AttemptReplayHarness.fingerprintForRom(rom);
        AttemptInputRecording original = recording(fingerprint, false);
        AttemptInputRecording doctored = recording(fingerprint, true);

        // A worker can pick up an S3K job just after serving Sonic 2. Reject any
        // attempt to decode the next cartridge through the previous profile.
        AudioManagerInternalAccess.installMatchedSource(EngineServices.current().audio(), null,
                new Sonic2AudioProfile() {
                    @Override
                    public SmpsLoader createSmpsLoader(Rom rom) {
                        throw new AssertionError("the previous audio profile received the S3K cartridge");
                    }
                }, AudioRules.DEFAULT);

        AttemptReplayHarness.Result first = AttemptReplayHarness.replay(original, rom);
        var observed = new ArrayList<GhostFrame>();
        AttemptReplayHarness.Result second = AttemptReplayHarness.replay(original, rom, observed::add);
        AttemptReplayHarness.Result altered = AttemptReplayHarness.replay(doctored, rom);
        assertNull(first.failureReason());
        assertEquals(first, second);
        assertEquals(original.frameCount(), first.framesSimulated());
        assertEquals(first.framesSimulated(), observed.size());
        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        byte[] encoded = new byte[GhostFrameCodec.BYTES];
        for (GhostFrame frame : observed) {
            GhostFrameCodec.encode(frame, encoded, 0);
            digest.update(encoded);
        }
        assertEquals(first.ghostStreamHashHex(), HexFormat.of().formatHex(digest.digest()));
        assertNotEquals(first.ghostStreamHashHex(), altered.ghostStreamHashHex());
    }

    @Test
    void nativeDamagedRecoveryAttemptMatchesLiveAndReplayBytesAndDigest(@TempDir Path root)
            throws Exception {
        Path rom = Path.of(System.getProperty("sonic1.rom.path", "s1.gen"));
        Assumptions.assumeTrue(Files.isRegularFile(rom), "S1 ROM unavailable");
        AttemptInputRecording recording = new AttemptInputRecording(new AttemptStartDescriptor(
                "s1", 1, 0, "sonic", AttemptReplayHarness.fingerprintForRom(rom)));
        for (int frame = 0; frame < 900; frame++) {
            recording.appendFrame(AbstractPlayableSprite.INPUT_RIGHT, false);
        }

        List<GhostFrame> live = captureLive(recording, rom, root);
        var replay = new ArrayList<GhostFrame>();
        AttemptReplayHarness.Result result = AttemptReplayHarness.replay(recording, rom, replay::add);
        assertNull(result.failureReason());
        assertEquals(recording.frameCount(), live.size());
        assertEquals(live.size(), replay.size());
        int damaged = -1;
        for (int index = 0; index < live.size(); index++) {
            if (live.get(index).hurt()) { damaged = index; break; }
        }
        assertTrue(damaged >= 0, "the ROM-backed attempt did not reach damage");
        boolean recovered = false;
        for (int index = damaged + 1; index < live.size(); index++) {
            if (!live.get(index).hurt()) { recovered = true; break; }
        }
        assertTrue(recovered, "the ROM-backed attempt did not recover");
        byte[] liveBytes = encodeFrames(live);
        assertArrayEquals(liveBytes, encodeFrames(replay));
        assertEquals(result.ghostStreamHashHex(), hash(liveBytes));
    }

    @Test
    @RequiresRom(SonicGame.SONIC_2)
    void competitionRespawnsMatchUntilGameOverWithoutAnExtraGhostFrame(@TempDir Path root) throws Exception {
        Path rom = Path.of(System.getProperty("sonic2.rom.path", "s2.gen"));
        var recording = new AttemptInputRecording(new AttemptStartDescriptor(
                "s2", 1, 1, "sonic", AttemptReplayHarness.fingerprintForRom(rom),
                TrackKind.ACT, CompetitionRoomSettings.Mode.COMPETITION, MonitorRule.OFF,
                GameplayRunPolicy.DeathRestart.FAST_FROM_CHECKPOINT, false));
        for (int frame = 0; frame < 1800; frame++) {
            recording.appendFrame(AbstractPlayableSprite.INPUT_RIGHT, false);
        }

        List<GhostFrame> live = captureLive(recording, rom, root);
        assertEquals(2, live.stream().filter(GhostFrame::respawnReset).count());
        assertTrue(live.size() < recording.frameCount(), "the third death must end the attempt");
        var replay = new ArrayList<GhostFrame>();
        var result = AttemptReplayHarness.replay(recording, rom, replay::add);
        assertNull(result.failureReason());
        assertEquals(RaceClock.Failure.GAME_OVER, result.outcome());
        assertEquals(0, result.firstInputFrame());
        assertEquals(live.size(), result.framesSimulated());
        byte[] bytes = encodeFrames(live);
        assertArrayEquals(bytes, encodeFrames(replay));
        assertEquals(hash(bytes), result.ghostStreamHashHex());
    }

    @Test
    void fingerprintMismatchRefusesToSimulate() {
        Path rom = s3kRom();
        AttemptInputRecording recording = recording("0.0:00000000", false);
        AttemptReplayHarness.Result result = AttemptReplayHarness.replay(recording, rom);
        assertEquals("fingerprint mismatch", result.failureReason());
        assertEquals(0, result.framesSimulated());
    }

    private static AttemptInputRecording recording(String fingerprint, boolean doctored) {
        AttemptInputRecording recording = new AttemptInputRecording(
                new AttemptStartDescriptor("s3k", 1, 0, "sonic", fingerprint));
        for (int frame = 0; frame < 600; frame++) {
            int mask = frame < 300 ? com.openggf.sprites.playable.AbstractPlayableSprite.INPUT_RIGHT : 0;
            if (doctored && frame >= 200 && frame < 260) {
                mask = com.openggf.sprites.playable.AbstractPlayableSprite.INPUT_LEFT;
            }
            if (frame == 120 || frame == 400) {
                mask |= com.openggf.sprites.playable.AbstractPlayableSprite.INPUT_JUMP;
            }
            recording.appendFrame(mask, false);
        }
        return recording;
    }

    static List<GhostFrame> captureLive(AttemptInputRecording recording,
                                                Path romPath, Path root) throws Exception {
        AttemptReplayHarness.disableExternalContentForDeterminism();
        SonicConfigurationService configuration = null;
        Object oldMain = null;
        Object oldSidekick = null;
        var observed = new ArrayList<GhostFrame>();
        try (Rom rom = new Rom()) {
            assertTrue(rom.open(romPath.toString()));
            EngineContext services = EngineServices.current();
            services.roms().setRom(rom);
            GameModule rootModule = services.romDetection().detectAndCreateModule(rom).orElseThrow();
            GameModule module = AttemptReplayHarness.resolveAttemptModuleForReplay(
                    services, rootModule, recording.start());
            AttemptReplayHarness.installReplayAudio(services, rom, module);
            SessionManager.clear();
            var mode = SessionManager.openGameplaySession(rootModule, module,
                    StockGameDataSources.pinned(rom, rootModule), null);
            GameplaySessionFactory.attachManagers(mode, services);
            services.graphics().initHeadless();
            TraceReplaySessionBootstrap.resetLevelSubsystemsForReplay();

            configuration = services.configuration();
            oldMain = configuration.getConfigValue(SonicConfiguration.MAIN_CHARACTER_CODE);
            oldSidekick = configuration.getConfigValue(SonicConfiguration.SIDEKICK_CHARACTER_CODE);
            configuration.setConfigValue(SonicConfiguration.MAIN_CHARACTER_CODE,
                    recording.start().character());
            configuration.setConfigValue(SonicConfiguration.SIDEKICK_CHARACTER_CODE, "");
            AbstractPlayableSprite player = GameplayTeamBootstrap.registerActiveTeam(
                    module, GameServices.sprites(), configuration).mainSprite();
            var start = recording.start();
            var launch = new TimeAttackLaunchRequest(start.gameId(),start.zone(),start.act(),start.character(),
                    List.of(),start.trackKind(),start.mode(),start.monitors(),start.swapEnabled());
            var policy = start.mode() == openggf.timeattack.CompetitionRoomSettings.Mode.COMPETITION
                    ? TimeAttackRuntime.competitionPolicy(start.monitors()) : TimeAttackRuntime.runPolicy();
            mode.beginGameplayRun(new com.openggf.mods.run.RunSpec(start.gameId(),start.zone(),start.act(),start.character(),
                    policy,null,start.trackKind(),start.swapEnabled()).policy(),
                    recording.start().zone(), recording.start().act());
            GameServices.level().loadZoneAndAct(recording.start().zone(), recording.start().act());
            GameServices.camera().setFocusedSprite(player);
            GameServices.camera().setFrozen(false);
            GameServices.camera().updatePosition(true);
            GameServices.level().consumeTitleCardRequest();
            GameServices.level().consumeInLevelTitleCardRequest();
            if (module.getTitleCardProvider().isOverlayActive()) {
                module.getTitleCardProvider().reset();
            }

            TimeAttackRuntime runtime = new TimeAttackRuntime(new GhostStore(root),
                    root.resolve("identity"), () -> false);
            runtime.armForLaunch(launch);
            runtime.setAttemptListener(new TimeAttackRuntime.AttemptListener() {
                @Override public void onAttemptBegan(int ordinal) { }
                @Override public void onFrameSampled(int ordinal, GhostFrame frame) {
                    observed.add(frame);
                }
                @Override public void onAttemptFinished(int ordinal, int timeFrames,
                        int firstInputFrame, int finishFrame, byte[] inputRecordingSha256,
                        AttemptInputRecording inputRecording) { }
                @Override public void onAttemptVoided(int ordinal) { }
            });
            runtime.onLevelReady(new RunLevelStart(runtime.runSpec(),
                    recording.start().fingerprint(), false, 0, 0, false));
            RecordingFrameDriver driver = new RecordingFrameDriver(player);
            for (int index = 0; index < recording.frameCount(); index++) {
                int mask = recording.heldMaskAt(index);
                driver.stepFrame((mask & AbstractPlayableSprite.INPUT_UP) != 0,
                        (mask & AbstractPlayableSprite.INPUT_DOWN) != 0,
                        (mask & AbstractPlayableSprite.INPUT_LEFT) != 0,
                        (mask & AbstractPlayableSprite.INPUT_RIGHT) != 0,
                        (mask & AbstractPlayableSprite.INPUT_JUMP) != 0);
                boolean completed = GameServices.gameState().isEndOfLevelActive()
                        || GameServices.gameState().isActCompletionSignalActive();
                var checkpoint = GameServices.level().getCheckpointState();
                int checkpointIndex = checkpoint == null ? -1
                        : checkpoint.getLastCheckpointIndex();
                // Like HostedRunController, send the terminal failure on the
                // actual step. The short RunStep constructor always reports ACT.
                RaceClock clock = RaceClock.ACT;
                if (start.deathRestart() == GameplayRunPolicy.DeathRestart.FAST_FROM_CHECKPOINT) {
                    var failure = GameServices.gameState().getLives() == 0 ? RaceClock.Failure.GAME_OVER
                            : GameServices.level().getLevelGamestate().isTimeOver()
                            ? RaceClock.Failure.TIME_OVER : RaceClock.Failure.NONE;
                    clock = new RaceClock(true, 0, 0, failure);
                }
                runtime.afterStep(new RunStep(index, mask, false,
                        NativePlayerPose.capture(player), completed, checkpointIndex, false,
                        clock, RaceSignal.NONE, RaceEventResult.NONE));
                if (recording.start().deathRestart() == com.openggf.game.session.GameplayRunPolicy.DeathRestart.FAST_FROM_CHECKPOINT
                        && GameServices.level().consumeRespawnRequest()) {
                    GameServices.level().restartCurrentLevelFromCheckpointAfterDeath();
                    runtime.onLevelReady(new RunLevelStart(runtime.runSpec(),recording.start().fingerprint(),false,
                            0,0,com.openggf.mods.run.LevelStartCause.CHECKPOINT_RESPAWN,com.openggf.game.arena.TrackGeometry.ACT));
                }
                if (!runtime.isAttemptActive()) break;
            }
            runtime.deactivate();
            return List.copyOf(observed);
        } finally {
            if (configuration != null) {
                configuration.setConfigValue(SonicConfiguration.MAIN_CHARACTER_CODE, oldMain);
                configuration.setConfigValue(SonicConfiguration.SIDEKICK_CHARACTER_CODE, oldSidekick);
            }
            SessionManager.clear();
        }
    }

    private static byte[] encodeFrames(List<GhostFrame> frames) {
        byte[] bytes = new byte[frames.size() * GhostFrameCodec.BYTES];
        for (int index = 0; index < frames.size(); index++) {
            GhostFrameCodec.encode(frames.get(index), bytes, index * GhostFrameCodec.BYTES);
        }
        return bytes;
    }

    private static String hash(byte[] bytes) throws Exception {
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
    }

    private static Path s3kRom() {
        String configured = System.getProperty("s3k.rom.path", "s3k.gen");
        Path path = Path.of(configured);
        Assumptions.assumeTrue(Files.isRegularFile(path),
                "S3K ROM unavailable; skipping replay harness");
        return path;
    }
}
