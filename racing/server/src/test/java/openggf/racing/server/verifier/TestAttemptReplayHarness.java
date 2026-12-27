package openggf.racing.server.verifier;

import openggf.timeattack.AttemptStartDescriptor;
import openggf.timeattack.CompetitionRoomSettings;
import openggf.timeattack.AttemptInputRecording;
import openggf.timeattack.TimeAttackLaunchRequest;
import openggf.timeattack.GhostStore;
import openggf.timeattack.TimeAttackRuntime;

import com.openggf.audio.AudioManagerInternalAccess;
import com.openggf.audio.AudioRules;
import com.openggf.audio.smps.SmpsLoader;
import com.openggf.game.arena.MonitorRule;
import com.openggf.game.sonic2.audio.Sonic2AudioProfile;
import com.openggf.game.arena.RaceClock;
import com.openggf.game.arena.RaceEventResult;
import com.openggf.game.arena.RaceSignal;
import com.openggf.game.session.GameplayRunPolicy;
import com.openggf.mods.run.TrackKind;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import com.openggf.configuration.SonicConfiguration;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.control.InputActionMasks;
import com.openggf.control.LogicalInputSnapshot;
import com.openggf.control.PlayerInputState;
import com.openggf.data.Rom;
import com.openggf.debug.playback.Bk2MovieLoader;
import com.openggf.game.GameModule;
import com.openggf.game.GameServices;
import com.openggf.game.StockGameDataSources;
import com.openggf.mods.run.NativePlayerPose;
import com.openggf.game.session.EngineContext;
import com.openggf.game.session.EngineServices;
import com.openggf.game.session.GameplaySessionFactory;
import com.openggf.game.session.GameplayTeamBootstrap;
import com.openggf.game.session.SessionManager;
import com.openggf.mods.run.RunInput;
import com.openggf.mods.run.RunLevelStart;
import com.openggf.mods.run.RunStep;
import com.openggf.net.ghost.GhostFrame;
import com.openggf.net.ghost.GhostFrameCodec;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.tools.RecordingFrameDriver;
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
import java.util.function.IntUnaryOperator;

import static com.openggf.sprites.playable.AbstractPlayableSprite.INPUT_JUMP;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TestAttemptReplayHarness {

    @Test
    void workerUsesNativeSimulationAndReleasesTheViewport() throws Exception {
        Path rom = s3kRom();
        var run = recording(AttemptReplayHarness.fingerprintForRom(rom), false);
        var config = EngineServices.current().configuration();
        var draw = SonicConfiguration.WIDESCREEN_DRAW_MODE;
        var width = SonicConfiguration.SCREEN_WIDTH_PIXELS;
        Object oldDraw = config.hasSessionOverride(draw) ? config.getConfigValue(draw) : null;
        Object oldWidth = config.hasSessionOverride(width) ? config.getConfigValue(width) : null;
        try {
            config.setSessionOverride(width, 400);
            config.setSessionOverride(draw, "EDGE");
            var result = AttemptReplayHarness.replay(run, rom, ghost -> {
                assertEquals(320, GameServices.camera().getWidth());
            });
            assertNull(result.failureReason());
            assertEquals(run.frameCount(), result.framesSimulated());
            assertEquals("EDGE", config.getString(draw));
        } finally {
            if (oldDraw == null) config.clearSessionOverride(draw);
            else config.setSessionOverride(draw, oldDraw);
            if (oldWidth == null) config.clearSessionOverride(width);
            else config.setSessionOverride(width, oldWidth);
        }
    }

    @Test
    void launchBaseDoesNotInheritThePreviousJobClock() throws Exception {
        Path rom = s3kRom();
        var run = new AttemptInputRecording(new AttemptStartDescriptor("s3k", 6, 0, "sonic",
                AttemptReplayHarness.fingerprintForRom(rom)));
        // Hold Right and jump for 20 frames every two seconds. Before isolation
        // the second job inherited the first one's clock and Sonic's hurt flag
        // differed at step 690 even though both received the same recording.
        for (int step = 0; step < 1400; step++) {
            int jump = step % 120 < 20 ? AbstractPlayableSprite.INPUT_JUMP : 0;
            run.appendFrame(AbstractPlayableSprite.INPUT_RIGHT | jump, false);
        }
        var clock = com.openggf.game.session.EngineTiming.vIntRunCounter();
        var initial = clock.value();
        try {
            clock.seed(47);
            var first = AttemptReplayHarness.replay(run, rom);
            var second = AttemptReplayHarness.replay(run, rom);
            assertNull(first.failureReason());
            assertNull(second.failureReason());
            assertEquals(run.frameCount(), first.framesSimulated());
            assertEquals(first, second);
        } finally {
            clock.seed(initial);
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
        var entryClocks = new ArrayList<Integer>();
        var result = AttemptReplayHarness.replay(recording, rom, frame -> {
            if (replay.isEmpty() || frame.respawnReset()) {
                entryClocks.add(GameServices.level().getObjectManager().getVblaCounter());
            }
            replay.add(frame);
        });
        assertEquals(3, entryClocks.size());
        assertEquals(List.of(1, 1, 1), entryClocks);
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

    @Test
    @RequiresRom(SonicGame.SONIC_1)
    void greenHillSecondJumpAfterLandingSurvivesRecording(@TempDir Path root) throws Exception {
        Path rom = Path.of(System.getProperty("sonic1.rom.path", "s1.gen"));
        var movie = new Bk2MovieLoader().load(Path.of(
                "src/test/resources/traces/s1/ghz1_fullrun/ghz1_fullrun.bk2"));
        // Keep A down from the previous jump through landing. Jump with B at 235.
        checkOverlap(root, rom, "s1", 0, "sonic", movie.getFrameCount() - 840, 235,
                i -> movie.getFrame(i + 840).p1InputMask() | (i >= 194 && i < 235 ? INPUT_JUMP : 0));
    }

    @Test
    @RequiresRom(SonicGame.SONIC_2)
    void emeraldHillSecondJumpAfterLandingSurvivesRecording(@TempDir Path root) throws Exception {
        Path rom = Path.of(System.getProperty("sonic2.rom.path", "s2.gen"));
        // Jump in place, hold through landing, then jump right with B. Run through the loop.
        checkOverlap(root, rom, "s2", 0, "sonic", 5000, 200, i -> {
            if (i < 200) return i < 40 ? 0 : INPUT_JUMP;
            int run = i - 200;
            boolean jump = (run < 1780 || run >= 2150) && run % 95 < 20;
            return AbstractPlayableSprite.INPUT_RIGHT | (jump ? INPUT_JUMP : 0);
        });
    }

    @Test
    void mushroomHillFlightWhileHoldingJumpSurvivesRecording(@TempDir Path root) throws Exception {
        Path rom = s3kRom();
        var movie = new Bk2MovieLoader().load(Path.of(
                "src/test/resources/routes/s3k/mhz1-tails-cold-release-320.bk2"));
        // Replace the release before flight with a continuous hold and press B in mid-air.
        checkOverlap(root, rom, "s3k", 7, "tails", movie.getFrameCount(), 160,
                i -> movie.getFrame(i).p1InputMask() | (i >= 140 && i < 160 ? INPUT_JUMP : 0));
    }

    @Test
    @RequiresRom(SonicGame.SONIC_1)
    void greenHillJumpHeldThroughGoDoesNotJumpAtSpawn(@TempDir Path root) throws Exception {
        Path rom = Path.of(System.getProperty("sonic1.rom.path", "s1.gen"));
        var movie = new Bk2MovieLoader().load(Path.of(
                "src/test/resources/traces/s1/ghz1_fullrun/ghz1_fullrun.bk2"));
        var inputs = new AttemptInputRecording(new AttemptStartDescriptor(
                "s1", 0, 0, "sonic", AttemptReplayHarness.fingerprintForRom(rom)));
        for (int i = 840; i < movie.getFrameCount(); i++) {
            inputs.appendFrame(movie.getFrame(i).p1InputMask() | (i < 848 ? INPUT_JUMP : 0), false);
        }
        // The press already happened on the countdown, before the first recorded frame.
        var held = PlayerInputState.of(0, 0, InputActionMasks.ACTION_A, 0, false, false);
        var live = captureLive(inputs, rom, root, -1, held);
        checkRecording(root, rom, inputs.start(), live);
    }

    private static void checkOverlap(Path root, Path rom, String game, int zone, String character,
            int count, int press, IntUnaryOperator masks) throws Exception {
        var inputs = new AttemptInputRecording(new AttemptStartDescriptor(
                game, zone, 0, character, AttemptReplayHarness.fingerprintForRom(rom)));
        for (int i = 0; i < count; i++) inputs.appendFrame(masks.applyAsInt(i), false);
        var live = captureLive(inputs, rom, root, press, PlayerInputState.neutral());
        checkRecording(root, rom, inputs.start(), live);
    }

    private static void checkRecording(Path root, Path rom, AttemptStartDescriptor start,
                                       List<GhostFrame> live) throws Exception {
        var store = new GhostStore(root);
        var best = store.loadBest(start.gameId(), start.zone(), start.act(), start.character()).orElseThrow().header();
        var upload = store.findInputRecording(HexFormat.of().formatHex(best.inputRecordingHash())).orElseThrow();
        var replay = new ArrayList<GhostFrame>();
        var result = AttemptReplayHarness.replay(AttemptInputRecording.decodeChecked(upload), rom, replay::add);
        assertNull(result.failureReason());
        assertTrue(result.finished(), "replay missed the finish at " + best.finishFrame());
        assertEquals(best.firstInputFrame(), result.firstInputFrame());
        assertEquals(best.finishFrame(), result.finishFrame());
        assertEquals(java.util.Arrays.stream(best.splitFrames()).boxed().toList(), result.splitFrames());
        assertArrayEquals(encodeFrames(live), encodeFrames(replay));
    }

    private record Pad(LogicalInputSnapshot input) implements RunInput {
        @Override public boolean keyDown(int key) { return false; }
        @Override public boolean keyPressed(int key) { return false; }
    }

    static List<GhostFrame> captureLive(AttemptInputRecording recording,
                                                Path romPath, Path root) throws Exception {
        return captureLive(recording, romPath, root, -1, PlayerInputState.neutral());
    }

    private static List<GhostFrame> captureLive(AttemptInputRecording recording, Path romPath,
            Path root, int secondPress, PlayerInputState previous) throws Exception {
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
                int buttons = (mask & AbstractPlayableSprite.INPUT_JUMP) != 0 ? InputActionMasks.ACTION_A : 0;
                if (index == secondPress) {
                    assertTrue(player.isJumpPressed(), "A must still be held");
                    assertEquals("tails".equals(start.character()), player.getAir(),
                            "Tails presses B in the air, Sonic after landing");
                    buttons |= InputActionMasks.ACTION_B;
                }
                var p1 = PlayerInputState.of(mask, mask & ~previous.heldMask(),
                        buttons, buttons & ~previous.actionHeldMask(), false, false);
                var snapshot = LogicalInputSnapshot.ofPlayers(p1, PlayerInputState.neutral());
                assertTrue(runtime.admitStep(new Pad(snapshot)));
                driver.stepFrame(snapshot);
                if (index == secondPress) {
                    assertTrue(player.getAir());
                    if ("tails".equals(start.character())) assertTrue(player.getTailsFlightController().isActive());
                }
                previous = p1;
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
                // A movie includes the initial sprite pass. GameLoop skips the host callback for it.
                if (driver.getLastFrameResult() == com.openggf.LevelFrameResult.SETUP_ONLY) continue;
                runtime.afterStep(new RunStep(runtime.nextStepIndex(), mask, false,
                        NativePlayerPose.capture(player), completed, checkpointIndex, false,
                        clock, RaceSignal.NONE, RaceEventResult.NONE));
                if (recording.start().deathRestart() == com.openggf.game.session.GameplayRunPolicy.DeathRestart.FAST_FROM_CHECKPOINT
                        && GameServices.level().consumeRespawnRequest()) {
                    player = GameplayTeamBootstrap.restartHostedAct(mode, configuration).mainSprite();
                    driver.rebindPlayer(player);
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
