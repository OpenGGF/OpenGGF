package com.openggf;

import com.openggf.audio.AudioSnapshotAssertions;
import com.openggf.audio.LiveCaptureAudioHandle;
import com.openggf.audio.presentation.PresentationMode;
import com.openggf.camera.NativeViewportFraming;
import com.openggf.debug.playback.Bk2FrameInput;
import com.openggf.game.GameId;
import com.openggf.game.GameServices;
import com.openggf.game.dataselect.CrossGameDataSelectPresentations;
import com.openggf.game.ShieldType;
import com.openggf.game.session.GameplayRunPolicy;
import com.openggf.game.session.SessionManager;
import com.openggf.game.sonic1.objects.bosses.Sonic1GHZBossInstance;
import com.openggf.game.sonic2.objects.bosses.Sonic2EHZBossInstance;
import com.openggf.game.sonic2.objects.bosses.Sonic2MechaSonicInstance;
import com.openggf.game.sonic3k.objects.AizMinibossInstance;
import com.openggf.graphics.RgbaImage;
import com.openggf.graphics.ScreenshotCapture;
import com.openggf.level.RunwayBackgroundProbe;
import com.openggf.level.PreparedLevelWorkerTestSync;
import com.openggf.level.objects.ObjectArtKeys;
import com.openggf.level.objects.ObjectManagerInternalAccess;
import com.openggf.level.objects.boss.AbstractBossInstance;
import com.openggf.mods.run.RunEndReason;
import com.openggf.mods.run.RunHandle;
import com.openggf.mods.run.RunHost;
import com.openggf.mods.run.RunLevelStart;
import com.openggf.mods.run.RunSpec;
import com.openggf.sprites.playable.PlayableSpriteInternalAccess;
import com.openggf.tests.RomTestUtils;
import com.openggf.tests.TestSessionOutputPaths;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import com.openggf.tools.GameplayCaptureSession;
import com.openggf.tools.PresentationOffscreenTestContext;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static com.openggf.sprites.playable.AbstractPlayableSprite.INPUT_RIGHT;
import static com.openggf.sprites.playable.AbstractPlayableSprite.INPUT_LEFT;
import static com.openggf.sprites.playable.AbstractPlayableSprite.INPUT_JUMP;
import static com.openggf.sprites.playable.AbstractPlayableSprite.INPUT_DOWN;
import static com.openggf.sprites.playable.AbstractPlayableSprite.INPUT_UP;
import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * Drive the real host, worker, native encounters, synthesiser and EGL presentation.
 * Cold mode measures one method in a fresh JVM with optional worker latency.
 * See the cartridge plan for the isolated CPU and shader-cache invocation.
 * Origin: Boss Rush continuous approach investigation, 13 December 2026.
 */
@RequiresRom(SonicGame.SONIC_2)
class TestHostedCartridgeHandoff {
    private enum Motion { RUN, ROLL, JUMP, LONG_JUMP, REVERSE, SWITCH_JUMP, SWITCH_ROLL }
    private static final Motion MOTION = Motion.valueOf(System.getProperty("openggf.test.trackMotion", "RUN"));
    private static final boolean COLD = Boolean.getBoolean("openggf.test.coldHandoff");
    private static final int DELAY_MS = COLD ? Integer.getInteger("openggf.test.workerDelayMs", 0) : 0;
    private static final int OUTPUT = Integer.getInteger("openggf.test.trackWidth", 320);
    private static final int WIDTH = OUTPUT == 426 ? 400 : OUTPUT;
    static final RunHandle.Encounter EHZ = new RunHandle.Encounter(0, 1, 0x2980, 0x42C, 0x81);
    // LevEvents_EHZ2_Routine1 (s2.asm:20409-20423).
    static final RunHandle.Encounter EHZ_APPROACH = new RunHandle.Encounter(0, 1, 0x28A0, 0x430, 0x81);
    // AIZ2_SonicResize1/2 (sonic3k.asm:39091-39125) own the first boss after the fire map change.
    static final RunHandle.Encounter AIZ = new RunHandle.Encounter(0, 1, 0xF60, 0x2FB, 2);
    // DLE_GHZ3_Boss (_inc/DynamicLevelEvents.asm:168-190).
    static final RunHandle.Encounter GHZ = new RunHandle.Encounter(0, 2, 0x29F0, 0x3AC, 0x81);
    static final RunHandle.Runway EHZ_STRIP = new RunHandle.Runway(0x2B00, 128, 0x2880, 0x2E00, 0x2A40, 0x440);
    static final RunHandle.Runway GHZ_STRIP = new RunHandle.Runway(0x2B00, 256, 0x2900, 0x2F00, 0x2B00, 0x3C0);

    @Test
    void emeraldHillToAngelIsland() throws Exception {
        exercise(GameId.S2, RomTestUtils.ensureSonic2RomAvailable(), EHZ, EHZ_STRIP, 0x2940,
                new RunHandle.Destination("s3k", AIZ, 0), RomTestUtils.ensureSonic3kRomAvailable(),
                AizMinibossInstance.class);
    }

    /** Cold control for the opening fight. A retry after a handoff already has both games linked. */
    @Test
    void emeraldHillStockOpening() throws Exception {
        var rom = RomTestUtils.ensureSonic2RomAvailable();
        assumeTrue(PresentationOffscreenTestContext.requested() && rom != null);
        var settings = new GameplayCaptureSession.Settings(WIDTH, "sonic", "", "off", null, null, null);
        var output = TestSessionOutputPaths.diagnostics("stock-ehz-opening-" + OUTPUT);
        Files.createDirectories(output);
        try (var session = new GameplayCaptureSession(settings, OUTPUT)) {
            var pictures = new Pictures();
            GameServices.configuration().setSessionOverride(GameId.S2.romGame().configurationKey(), rom.getAbsolutePath());
            session.enableAudio();
            session.boot(rom.toPath(), EHZ.zone(), EHZ.act(), settings);
            var level = GameServices.level();
            com.openggf.level.LevelSceneActAccess.prepareSpawn(level,
                    java.util.OptionalInt.of(EHZ.centreX()), java.util.OptionalInt.of(EHZ.centreY()));
            long load = System.nanoTime();
            level.loadZoneAndAct(EHZ.zone(), EHZ.act());
            if (COLD) {
                System.out.printf("Stock load %d..%d ns%n", load, System.nanoTime());
                System.out.printf("Capture JVM %d%n", ProcessHandle.current().pid());
                System.out.printf("Renderer %s, %d CPUs, %d logical / %d output pixels%n",
                        org.lwjgl.opengl.GL11.glGetString(org.lwjgl.opengl.GL11.GL_RENDERER),
                        Runtime.getRuntime().availableProcessors(), WIDTH, OUTPUT);
            }
            assertFalse(session.loop().hostedRuns.isActive());
            try (var capture = COLD ? GameServices.audio().beginLiveCaptureAudio(60) : null) {
                defeatSource(session, output, 0x2940, pictures, capture);
            }
            assertTrue(GameServices.camera().getX() > 0x2940);
            assertFalse(session.loop().hostedRuns.isActive());
            if (COLD) pictures.saveSource(output);
        }
    }

    @Test
    void greenHillToAngelIslandKeepsTheCarriedShieldScript() throws Exception {
        var source = RomTestUtils.ensureSonic1RomAvailable();
        var next = RomTestUtils.ensureSonic3kRomAvailable();
        assumeTrue(PresentationOffscreenTestContext.requested() && source != null && next != null);
        var settings = new GameplayCaptureSession.Settings(320, "sonic", "", "off", null, null, null);
        var policy = GameplayRunPolicy.isolatedAct().withFastRestarts().withoutZoneIntros();
        var spec = new RunSpec("s1", GHZ.zone(), GHZ.act(), "sonic", policy,
                com.openggf.mods.run.RunArea.entryAt(GHZ.centreX(), GHZ.centreY()));
        var target = new RunHandle.Destination("s3k", AIZ, 0);
        try (var session = new GameplayCaptureSession(settings)) {
            var handle = openSource(session, settings, source, spec, GameId.S3K, next, new ArrayList<>());
            handle.startRunway(GHZ_STRIP);
            assertTrue(handle.prepareEncounter(target));
            handle.setPlayerLoadout(7, ShieldType.BASIC);
            for (int i = 0; i < 480 && !handle.encounterReady(); i++) {
                step(session, INPUT_RIGHT);
                session.renderFrame();
                if (i == 3) PreparedLevelWorkerTestSync.awaitSubmittedWork();
            }
            assertTrue(handle.advanceEncounter(target));
            step(session, INPUT_RIGHT);
            assertEquals(GameId.S3K, GameServices.module().getGameId());
            var loop = ObjectManagerInternalAccess.plainShieldSequence(session.player().getShieldObject());
            assertEquals(6, java.util.stream.IntStream.rangeClosed(1, 12).map(loop).filter(i -> i == 0).count(),
                    "Green Hill's shield blinks off for half the cycle after palette remapping");
        }
    }

    @Test
    void greenHillToEmeraldHill() throws Exception {
        exercise(GameId.S1, RomTestUtils.ensureSonic1RomAvailable(), GHZ, GHZ_STRIP, 0x2960,
                new RunHandle.Destination("s2", EHZ_APPROACH), RomTestUtils.ensureSonic2RomAvailable(),
                Sonic2EHZBossInstance.class);
    }

    @Test
    void greenHillToSilverSonic() throws Exception {
        // LevEvents_DEZ_Routine1 (s2.asm:21698-21710).
        // Start under a full-height support. At 0150 a jump could land on
        // top of the tunnel via a recess that the original approach encloses.
        var silver = new RunHandle.Encounter(10, 0, 0x170, 0x12C, 0x87);
        exercise(GameId.S1, RomTestUtils.ensureSonic1RomAvailable(), GHZ, GHZ_STRIP, 0x2960,
                new RunHandle.Destination("s2", silver), RomTestUtils.ensureSonic2RomAvailable(),
                Sonic2MechaSonicInstance.class);
    }

    @Test
    void impossibleStockEntranceEndsTheRunBeforeTheFirstReadyCallback() throws Exception {
        var rom = RomTestUtils.ensureSonic2RomAvailable();
        assumeTrue(PresentationOffscreenTestContext.requested() && rom != null);
        var settings = new GameplayCaptureSession.Settings(320, "sonic", "", "off", null, null, null);
        try (var session = new GameplayCaptureSession(settings)) {
            GameServices.configuration().setSessionOverride(GameId.S2.romGame().configurationKey(), rom.getAbsolutePath());
            session.boot(rom.toPath(), 0, 0, settings);
            var world = SessionManager.getCurrentWorldSession();
            var controller = new HostedRunController(GameServices.configuration());
            var policy = GameplayRunPolicy.isolatedAct().withoutZoneIntros();
            controller.begin(new RunSpec("s2", 0, 0, "sonic", policy), new RunHost() {
                @Override public List<RunHandle.Destination> routeEntries() {
                    var missing = new RunHandle.Encounter(EHZ.zone(), Integer.MAX_VALUE, 128, 128, EHZ.musicId());
                    return List.of(new RunHandle.Destination("s2", missing));
                }
                @Override public void onLevelReady(RunLevelStart start) {
                    fail("An invalid entrance reached gameplay");
                }
            });
            try {
                controller.onLevelReady(false);
                assertEquals(RunEndReason.ABORTED, controller.consumeLeave());
                assertSame(world, SessionManager.getCurrentWorldSession());
                assertTrue(GameServices.rom().loadedRom().isOpen());
            } finally {
                controller.end(RunEndReason.ABORTED);
            }
        }
    }

    @Test
    void routeSetupLeavesThePlayingWorldAndSoundGraphUntouched() throws Exception {
        var first = RomTestUtils.ensureSonic2RomAvailable();
        var second = RomTestUtils.ensureSonic3kRomAvailable();
        assumeTrue(PresentationOffscreenTestContext.requested() && first != null && second != null);
        var settings = new GameplayCaptureSession.Settings(320, "sonic", "", "off", null, null, null);
        try (var session = new GameplayCaptureSession(settings)) {
            GameServices.configuration().setSessionOverride(GameId.S2.romGame().configurationKey(), first.getAbsolutePath());
            GameServices.configuration().setSessionOverride(GameId.S3K.romGame().configurationKey(), second.getAbsolutePath());
            session.enableAudio();
            session.boot(first.toPath(), 0, 0, settings);
            for (int tick = 0; tick < 30; tick++) step(session, INPUT_RIGHT);
            var image = session.render();
            var level = GameServices.level();
            var world = SessionManager.getCurrentWorldSession();
            var reader = GameServices.rom().loadedRom();
            var atlas = GameServices.graphics().getPatternAtlas();
            var player = PlayableSpriteInternalAccess.captureGhostPresentation(session.player());
            var random = GameServices.rng().capture();
            var timers = GameServices.timers().capture();
            var audio = GameServices.audio();
            var profile = audio.getAudioProfile();
            var sound = audio.captureLogicalSnapshot();
            var donor = CrossGameDataSelectPresentations.DONOR_S3K;
            boolean registered = CrossGameDataSelectPresentations.hasDonor(donor);

            var entries = java.util.Map.of(
                    GameId.S2, new com.openggf.level.HostedGameHandoff.Entrance(EHZ.zone(), EHZ.act(),
                            EHZ.centreX(), EHZ.centreY(), EHZ.musicId(), 1, 0),
                    GameId.S3K, new com.openggf.level.HostedGameHandoff.Entrance(AIZ.zone(), AIZ.act(),
                            AIZ.centreX(), AIZ.centreY(), AIZ.musicId(), 0, 0));
            int prepared = AudioSnapshotAssertions.assertIsolatedPreparation(audio,
                    () -> com.openggf.level.HostedGameHandoff.prepareRoute(entries, "sonic"));

            assertEquals(2, prepared);
            assertEquals(registered, CrossGameDataSelectPresentations.hasDonor(donor),
                    "a level warm-up must not register a data-select donor");
            assertSame(world, SessionManager.getCurrentWorldSession());
            assertSame(level, GameServices.level());
            assertSame(reader, GameServices.rom().loadedRom());
            assertTrue(reader.isOpen());
            assertSame(atlas, GameServices.graphics().getPatternAtlas());
            assertSame(audio, GameServices.audio());
            assertSame(profile, audio.getAudioProfile());
            AudioSnapshotAssertions.assertDeepSnapshotEquals(sound, audio.captureLogicalSnapshot());
            assertEquals(random, GameServices.rng().capture());
            assertEquals(timers, GameServices.timers().capture());
            assertEquals(player, PlayableSpriteInternalAccess.captureGhostPresentation(session.player()));
            assertArrayEquals(image.pixels(), session.render().pixels());

            // A subsequent real request must still bootstrap its donor.
            assertNotNull(GameServices.module().getDataSelectProvider());
            assertTrue(CrossGameDataSelectPresentations.hasDonor(donor));
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"sonic", "tails"})
    void detachedRunCycleTracksTheRunnerWithoutChangingTheLivePlayer(String character) throws Exception {
        var rom = RomTestUtils.ensureSonic2RomAvailable();
        assumeTrue(PresentationOffscreenTestContext.requested() && rom != null);
        var settings = new GameplayCaptureSession.Settings(320, character, "", "off", null, null, null);
        try (var session = new GameplayCaptureSession(settings)) {
            session.boot(rom.toPath(), 0, 0, settings);
            var player = session.player();
            for (int tick = 0; tick < 180 && player.getGSpeed() < 0x400; tick++) step(session, INPUT_RIGHT);
            assertTrue(player.getGSpeed() >= 0x400);
            var initial = PlayableSpriteInternalAccess.captureGhostPresentation(player);
            var image = session.render();
            var copy = new PlayableSpriteInternalAccess.DetachedAnimation(
                    GameServices.module().getPlayableCharacterRegistry(), player);
            copy.seedFrom(player);
            assertEquals(initial.mappingFrame(), copy.mappingFrame());
            boolean changed = false;
            for (int frame = 1; frame <= 30; frame++) {
                copy.advanceFrom(player, GameServices.level().getFrameCounter() + frame);
                changed |= initial.mappingFrame() != copy.mappingFrame();
            }
            assertTrue(changed, "the detached copy must animate under real running input");
            copy.seedFrom(player);
            assertEquals(initial.mappingFrame(), copy.mappingFrame());
            assertEquals(initial, PlayableSpriteInternalAccess.captureGhostPresentation(player));
            assertArrayEquals(image.pixels(), session.render().pixels(), "live art after detached animation");

            // Stop after seeding a running stride. The copy has no movement routine
            // to write Duck, Look Up or Spin Dash for it.
            for (int i = 0; i < 120 && player.getGSpeed() != 0; i++) {
                step(session, player.getGSpeed() > 0 ? INPUT_LEFT : 0);
                copy.advanceFrom(player, GameServices.level().getFrameCounter());
            }
            assertEquals(0, player.getGSpeed());
            for (int input : new int[]{0, INPUT_UP, INPUT_DOWN, INPUT_DOWN | INPUT_JUMP}) {
                for (int i = 0; i < 12; i++) {
                    step(session, input);
                    copy.advanceFrom(player, GameServices.level().getFrameCounter());
                }
                assertEquals(player.getMappingFrame(), copy.mappingFrame(), "outgoing pose for input " + input);
            }
            assertTrue(player.getSpindash());
        }
    }

    @Test
    void failedPreparationAbortsOnlyTheRunAndLeaveRetiresAnAcceptedDestination() throws Exception {
        var rom = RomTestUtils.ensureSonic2RomAvailable();
        var next = RomTestUtils.ensureSonic3kRomAvailable();
        assumeTrue(PresentationOffscreenTestContext.requested() && rom != null && next != null);
        var settings = new GameplayCaptureSession.Settings(320, "sonic", "", "off", null,
                EHZ.centreX(), EHZ.centreY());
        var policy = GameplayRunPolicy.isolatedAct().withFastRestarts().withoutZoneIntros();
        var spec = new RunSpec("s2", EHZ.zone(), EHZ.act(), "sonic", policy, null);
        try (var session = new GameplayCaptureSession(settings)) {
            GameServices.configuration().setSessionOverride(GameId.S3K.romGame().configurationKey(), next.getAbsolutePath());
            session.boot(rom.toPath(), spec.zone(), spec.act(), settings);
            var original = SessionManager.getCurrentGameplayMode();
            original.beginGameplayRun(policy, spec.zone(), spec.act());
            List<RunEndReason> returned = new ArrayList<>();
            var handle = session.loop().beginHostedRun(spec, new RunHost() { }, returned::add);
            session.loop().announceHostedRunLevelReady(false);
            var destination = new RunHandle.Destination("s3k", AIZ, 0);
            assertFalse(handle.prepareEncounter(destination), "a runway must own the reservation");
            handle.startRunway(EHZ_STRIP);
            var unknown = new RunHandle.Destination("unregistered", AIZ);
            assertFalse(handle.prepareEncounter(unknown));
            var missingMusic = new RunHandle.Encounter(AIZ.zone(), AIZ.act(), AIZ.centreX(), AIZ.centreY(), -1);
            assertFalse(handle.prepareEncounter(new RunHandle.Destination("s3k", missingMusic)));
            var bad = new RunHandle.Encounter(AIZ.zone(), AIZ.act(), AIZ.centreX(), 0x20, AIZ.musicId());
            assertTrue(handle.prepareEncounter(new RunHandle.Destination("s3k", bad)));
            step(session, INPUT_RIGHT); // capture output settings, before submission
            assertFalse(handle.encounterReady());
            assertTrue(handle.prepareEncounter(destination), "replace the invalid request before submission");
            var timeline = GameServices.audio().commandTimeline();
            int outgoingCommands;
            try (var hold = PreparedLevelWorkerTestSync.holdWorker()) {
                dispatch(session, handle, INPUT_RIGHT, false);
                outgoingCommands = timeline.entryCount();
            }
            PreparedLevelWorkerTestSync.awaitSubmittedWork();
            assertEquals(outgoingCommands, timeline.entryCount(),
                    "a detached level must not issue commands to the playing driver");
            // A hidden surface must not publish an empty strip even once the worker
            // and all the level uploads are finished.
            for (int i = 0; i < 120; i++) step(session, INPUT_RIGHT);
            assertFalse(handle.encounterReady());
            assertFalse(handle.advanceEncounter(destination));
            for (int i = 0; i < 240 && !handle.encounterReady(); i++) {
                step(session, INPUT_RIGHT);
                session.renderFrame();
            }
            assertTrue(handle.encounterReady());
            assertFalse(handle.advanceEncounter(unknown), "a bad code must not consume the ready encounter");
            assertTrue(handle.advanceEncounter(destination));
            handle.leave();
            step(session, 0);
            assertEquals(List.of(RunEndReason.LEFT), returned);
            assertSame(original, SessionManager.getCurrentGameplayMode());
            assertFalse(handle.encounterReady());
            var second = session.loop().beginHostedRun(spec, new RunHost() { }, returned::add);
            session.loop().announceHostedRunLevelReady(false);
            second.startRunway(EHZ_STRIP);
            // A valid act with no real floor at the supplied marker must
            // retire the run. A synthetic stand-in or normal scene load
            // could hide an incorrect approach in a catalogue.
            assertTrue(second.prepareEncounter(new RunHandle.Destination("s3k", bad)));
            dispatch(session, second, 0, false);
            PreparedLevelWorkerTestSync.awaitSubmittedWork();
            step(session, 0);
            step(session, 0);
            assertEquals(List.of(RunEndReason.LEFT, RunEndReason.ABORTED), returned);
            assertSame(original, SessionManager.getCurrentGameplayMode());
            assertEquals(GameId.S2, GameServices.module().getGameId());
        }
    }

    /** Exercise the actual host admissions before placing a barrier behind the decode. */
    static void dispatch(GameplayCaptureSession session, RunHandle handle, int input, boolean draw) {
        var profiler = GameServices.profiler();
        var timing = new StagingSamples();
        profiler.setEnabled(true);
        profiler.setSampleSink(timing);
        try {
            for (String phase : List.of("level.runway.stage.output", "level.runway.stage.submit")) {
                int before = timing.count;
                profiler.beginFrame();
                step(session, input);
                if (draw) session.renderFrame();
                profiler.endFrame();
                assertFalse(handle.encounterReady());
                assertEquals(before + 1, timing.count, "one preparation operation per hosted step");
                assertEquals(phase, timing.transfers[before]);
            }
        } finally {
            profiler.setSampleSink(null);
        }
    }

    record Start(RunSpec spec, int x, int y, int apparentAct) { }

    private void exercise(GameId source, File rom, RunHandle.Encounter start, RunHandle.Runway runway, int releaseX,
                          RunHandle.Destination target, File nextRom, Class<? extends AbstractBossInstance> bossType)
            throws Exception {
        boolean captureAvailable = PresentationOffscreenTestContext.requested() && rom != null && nextRom != null;
        if (COLD) {
            assertTrue(captureAvailable, "Timing a first switch requires EGL and both verified cartridges");
        }
        assumeTrue(captureAvailable);
        var settings = new GameplayCaptureSession.Settings(WIDTH, "sonic", "", "off", null, null, null);
        var policy = GameplayRunPolicy.isolatedAct().withFastRestarts().withoutZoneIntros();
        var area = com.openggf.mods.run.RunArea.entryAt(start.centreX(), start.centreY());
        var spec = new RunSpec(source.code(), start.zone(), start.act(), "sonic", policy, area);
        var next = GameId.fromCode(target.gameId());
        var output = TestSessionOutputPaths.diagnostics("boss-rush-" + source.code() + "-" + next.code()
                + (target.encounter().zone() == 10 ? "-dez" : "") + (OUTPUT == 320 ? "" : "-" + OUTPUT)
                + (MOTION == Motion.RUN ? "" : "-" + MOTION));
        Files.createDirectories(output);
        try (var session = new GameplayCaptureSession(settings, OUTPUT)) {
            List<Start> starts = new ArrayList<>();
            var pictures = new Pictures();
            RunHandle handle = openSource(session, settings, rom, spec, next, nextRom, starts,
                    reason -> fail(reason.toString()), pictures, List.of(new RunHandle.Destination(spec.gameId(), start), target));
            if (COLD) {
                System.out.printf("Capture JVM %d%n", ProcessHandle.current().pid());
                System.out.printf("Renderer %s, %d CPUs, %d logical / %d output pixels%n",
                        org.lwjgl.opengl.GL11.glGetString(org.lwjgl.opengl.GL11.GL_RENDERER),
                        Runtime.getRuntime().availableProcessors(), WIDTH, OUTPUT);
            }
            Measurement measured;
            try (var capture = COLD ? GameServices.audio().beginLiveCaptureAudio(60) : null) {
                defeatSource(session, output, releaseX, pictures, capture);
                equipRunner(handle);
                measured = cross(session, handle, runway, target, output, bossType, pictures, capture);
            }
            pictures.saveSource(output);
            assertEquals(1, starts.size(), "a cartridge switch keeps the run alive");
            handle.retry();
            for (int i = 0; i < 240 && starts.size() == 1; i++) step(session, 0);
            assertEquals(2, starts.size(), "the retry reloads the new encounter");
            var retry = starts.getLast();
            assertEquals(next, GameServices.module().getGameId());
            assertEquals(target.gameId(), retry.spec().gameId());
            assertEquals(target.encounter().act(), retry.spec().act());
            assertEquals(target.apparentAct(), retry.apparentAct());
            assertEquals(target.encounter().centreX(), retry.x());
            assertEquals(target.encounter().centreY(), retry.y());
            if (COLD && Boolean.getBoolean("openggf.test.nativeControl")) {
                measureNativeRetry(session, handle, next, bossType, pictures);
            }
            if (COLD) measured.verify();
        }
    }

    static RunHandle openSource(GameplayCaptureSession session, GameplayCaptureSession.Settings settings, File rom,
                                RunSpec spec, GameId next, File nextRom, List<Start> starts) throws Exception {
        return openSource(session, settings, rom, spec, next, nextRom, starts, reason -> fail(reason.toString()));
    }

    static RunHandle openSource(GameplayCaptureSession session, GameplayCaptureSession.Settings settings, File rom,
                                RunSpec spec, GameId next, File nextRom, List<Start> starts,
                                java.util.function.Consumer<RunEndReason> returned) throws Exception {
        return openSource(session, settings, rom, spec, next, nextRom, starts, returned, null, List.of());
    }

    private static RunHandle openSource(GameplayCaptureSession session, GameplayCaptureSession.Settings settings,
                                        File rom, RunSpec spec, GameId next, File nextRom, List<Start> starts,
                                        java.util.function.Consumer<RunEndReason> returned, Pictures pictures,
                                        List<RunHandle.Destination> entries) throws Exception {
        GameServices.configuration().setSessionOverride(GameId.fromCode(spec.gameId()).romGame().configurationKey(), rom.getAbsolutePath());
        GameServices.configuration().setSessionOverride(next.romGame().configurationKey(), nextRom.getAbsolutePath());
        session.enableAudio();
        session.boot(rom.toPath(), spec.zone(), spec.act(), settings);
        SessionManager.getCurrentGameplayMode().beginGameplayRun(spec.policy(), spec.zone(), spec.act());
        RunHandle handle = session.loop().beginHostedRun(spec, new RunHost() {
            @Override public List<RunHandle.Destination> routeEntries() {
                return Boolean.getBoolean("openggf.test.omitRouteHint") ? List.of() : entries;
            }
            @Override public void afterStep(com.openggf.mods.run.RunStep step) {
                if (pictures != null) {
                    pictures.ordinal = step.ordinal();
                    pictures.cameraTop = GameServices.camera().getY();
                }
            }
            @Override public void drawRunwayJoin(com.openggf.mods.ui.LevelOverlayCanvas canvas, RunHandle.RunwayJoin join) {
                openggf.bossrush.BossRushTestDriver.drawBarrier(canvas, join);
                if (pictures != null) pictures.painted = join;
            }
            @Override public void onLevelReady(RunLevelStart start) {
                var player = session.player();
                starts.add(new Start(start.spec(), player.getCentreX(), player.getCentreY(),
                        GameServices.level().getApparentAct()));
            }
        }, returned);
        // The scene launcher arms the spawn before level initialisation. Moving
        // the player afterwards would skip the background's initial column draw.
        var level = GameServices.level();
        com.openggf.level.LevelSceneActAccess.prepareSpawn(level,
                java.util.OptionalInt.of(spec.area().spawnX()), java.util.OptionalInt.of(spec.area().spawnY()));
        long allocated = allocatedBytes();
        level.loadZoneAndAct(spec.zone(), spec.act());
        if (COLD) {
            System.out.printf("ActLoad %s allocated %d bytes%n", spec.gameId(), allocatedBytes() - allocated);
        }
        long setup = COLD ? System.nanoTime() : 0;
        session.loop().announceHostedRunLevelReady(false);
        if (COLD) System.out.printf("Route setup %d..%d ns%n", setup, System.nanoTime());
        return handle;
    }

    static void equipRunner(RunHandle handle) {
        handle.setHudLives(3);
        handle.setHudTime(856);
        handle.setHudTimeHundredths(true);
        handle.setPlayerLoadout(17, ShieldType.BASIC);
    }

    static void defeatSource(GameplayCaptureSession session, Path output, int releaseX) throws Exception {
        defeatSource(session, output, releaseX, null, null);
    }

    private static void defeatSource(GameplayCaptureSession session, Path output, int releaseX,
                                     Pictures pictures, LiveCaptureAudioHandle capture) throws Exception {
        short[] packet = capture == null ? null : new short[capture.maxStereoFramesPerPacket() * 2];
        var camera = GameServices.camera();
        var player = session.player();
        player.setInvulnerableFrames(1500);
        boolean beaten = false;
        var opening = new TickStats();
        var escape = new TickStats();
        var nativeStart = new Allocations();
        var nativeEscape = new Allocations();
        if (COLD) TickStats.cpuTime();
        var cadence = new Cadence();
        for (int i = 0; i < 1500; i++) {
            cadence.pace();
            long cpu = COLD ? TickStats.cpuTime() : 0;
            long allocated = allocatedBytes();
            long start = System.nanoTime();
            step(session, beaten || GameServices.gameState().getCurrentBossId() == 0 ? INPUT_RIGHT : 0);
            long elapsed = System.nanoTime() - start;
            // Present every source frame as in a real run. Skipping hundreds
            // of draws would accumulate unrelated first-use work on the runway.
            session.renderFrame();
            // Report a control from the same renderer before any runway request.
            if (COLD) {
                long presented = System.nanoTime() - start;
                (beaten ? nativeEscape : nativeStart).record(allocated);
                if (beaten) {
                    escape.record(i, elapsed, presented, cpu, start);
                    if (!session.loop().hostedRuns.isActive()) pictures.ordinal = GameServices.level().getFrameCounter();
                    cadence.read(session, pictures, i, start, elapsed, start + presented, cpu);
                } else {
                    opening.record(i, elapsed, presented, cpu, start);
                }
            }
            if (capture != null) {
                assertEquals(capture.sampleRate() / 60, capture.drainPresentationFrame(packet));
            }
            if (!beaten) {
                var boss = attackable(AbstractBossInstance.class);
                if (!(boss instanceof Sonic1GHZBossInstance || boss instanceof Sonic2EHZBossInstance)) continue;
                if (pictures == null) ScreenshotCapture.savePNG(session.render(), output.resolve("source.png"));
                else pictures.source = Pictures.keep(pictures.read(0));
                boss.collapseToFinalHit();
                boss.onPlayerAttack(player, null);
                assertTrue(boss.defeated());
                beaten = true;
            } else if (camera.getX() > releaseX && !player.getAir()) {
                if (COLD) {
                    opening.report("Opening", GameServices.module().getGameId());
                    escape.report("Escape", GameServices.module().getGameId());
                    cadence.report("Escape", GameServices.module().getGameId());
                    nativeStart.report("NativeStart");
                    nativeEscape.report("Escape");
                }
                if (pictures == null) ScreenshotCapture.savePNG(session.render(), output.resolve("escape.png"));
                else pictures.escape = Pictures.keep(pictures.read(0));
                player.setInvulnerableFrames(0);
                return;
            }
        }
        fail("No " + (beaten ? "native camera release" : "attackable source boss") + " at " + camera.getX());
    }

    /** The same completion-to-completion measurement for the native escape,
     * every runway and approach tick, and the native retry. The offscreen
     * pbuffer has no buffer swap. Its observable boundary is glFinish.
     * Readback and the recorder's work belong to the following interval,
     * outside the timed tick. Only report after the passage, never in it. */
    private static final class Cadence {
        private static final long PERIOD = 1_000_000_000L / 60;
        private long parkStart, requested, released;
        private long previous, readback, ordinal, longest, maxFinish, maxOverrun;
        private int samples, lostPeriods, samePixels, ordinalBreaks;
        private RgbaImage priorImage;
        private Gap peak;
        private final List<Gap> late = new ArrayList<>();

        void pace() {
            if (!COLD) return;
            parkStart = System.nanoTime();
            requested = Math.max(0, PERIOD - (parkStart - released));
            if (requested > 0) java.util.concurrent.locks.LockSupport.parkNanos(requested);
            released = System.nanoTime();
        }

        RgbaImage read(GameplayCaptureSession session, Pictures pictures, int frame,
                       long start, long step, long completed, long cpu) {
            long submitted = session.lastLevelSubmissionNanos();
            long frameCpu = TickStats.cpuTime() - cpu;
            assertTrue(submitted >= start + step && submitted <= completed, "missing level submission");
            long before = System.nanoTime();
            var image = pictures.read(frame);
            long duration = System.nanoTime() - before;
            if (previous != 0) {
                long interval = completed - previous;
                long park = released - parkStart;
                long finish = completed - submitted;
                long delta = pictures.ordinal - ordinal;
                boolean same = Arrays.equals(priorImage.pixels(), image.pixels());
                int missed = Math.max(0, (int) (interval * 60 / 1_000_000_000L) - 1);
                samples++;
                lostPeriods += missed;
                if (same) samePixels++;
                if (delta != 1) ordinalBreaks++;
                maxFinish = Math.max(maxFinish, finish);
                maxOverrun = Math.max(maxOverrun, park - requested);
                if (interval > longest || missed > 0) {
                    var sample = new Gap(frame, previous, interval, readback,
                            parkStart - previous - readback + start - released,
                            requested, park, step, submitted - start - step, finish, frameCpu, delta, same);
                    if (interval > longest) {
                        peak = sample;
                        longest = interval;
                    }
                    if (missed > 0) late.add(sample);
                }
            }
            priorImage = image;
            ordinal = pictures.ordinal;
            previous = completed;
            readback = duration;
            return image;
        }

        void report(String phase, GameId game) {
            System.out.printf("Cadence %s %s longest interval %.2fms lost periods %d across %d intervals, "
                            + "max finish %.2fms max park overrun %.2fms, same pixels %d ordinal breaks %d%n",
                    phase, game, longest * 1e-6, lostPeriods, samples, maxFinish * 1e-6, maxOverrun * 1e-6,
                    samePixels, ordinalBreaks);
            if (peak != null && late.isEmpty()) peak.report(phase);
            for (var gap : late) gap.report(phase);
        }

        private record Gap(int frame, long start, long interval, long read, long other, long requested, long park,
                           long step, long draw, long finish, long cpu, long ordinalDelta, boolean same) {
            void report(String phase) {
                System.out.printf("Gap %s #%d from %dns total %.3fms read %.3f other %.3f park %.3f "
                                + "(requested %.3f) step %.3f draw %.3f finish %.3f CPU %.3f "
                                + "ordinal delta %d same RGB %b%n", phase, frame, start, interval * 1e-6,
                        read * 1e-6, other * 1e-6, park * 1e-6, requested * 1e-6, step * 1e-6, draw * 1e-6,
                        finish * 1e-6, cpu * 1e-6, ordinalDelta, same);
            }
        }
    }

    /** Measure the same native introduction without a second handoff.
     * This diagnostic never discounts a miss in the measured passage. */
    private static void measureNativeRetry(GameplayCaptureSession session, RunHandle handle, GameId game,
                                           Class<? extends AbstractBossInstance> type, Pictures pictures) throws Exception {
        handle.setPlayerLoadout(17, ShieldType.BASIC);
        assertNull(handle.runwayJoin());
        var audio = GameServices.audio();
        try (var tap = audio.beginLiveCaptureAudio(60)) {
            short[] packet = new short[tap.maxStereoFramesPerPacket() * 2];
            var walk = new TickStats();
            var intro = new TickStats();
            var nativeRetry = new Allocations();
            var cadence = new Cadence();
            int trigger = -1;
            for (int i = 0; i < 1200; i++) {
                cadence.pace();
                long cpu = TickStats.cpuTime();
                long allocated = allocatedBytes();
                long start = System.nanoTime();
                var camera = GameServices.camera();
                boolean locked = arenaLocked(game, camera);
                step(session, locked ? 0 : INPUT_RIGHT);
                long elapsed = System.nanoTime() - start;
                session.renderFrame();
                long presented = System.nanoTime() - start;
                nativeRetry.record(allocated);
                if (trigger < 0) {
                    walk.record(i, elapsed, presented, cpu, start);
                    if (GameServices.gameState().isBossFightActive()) trigger = i;
                } else {
                    intro.record(i - trigger, elapsed, presented, cpu, start);
                }
                cadence.read(session, pictures, i, start, elapsed, start + presented, cpu);
                assertEquals(audio.outputSampleRate() / 60, tap.drainPresentationFrame(packet));
                if (locked && attackable(type) != null) {
                    assertTrue(trigger >= 0);
                    walk.report("Retry", game);
                    intro.report("NativeIntro", game);
                    nativeRetry.report("NativeRetry");
                    cadence.report("Retry", game);
                    return;
                }
            }
            fail("Native retry did not reach " + type.getSimpleName());
        }
    }

    private static boolean arenaLocked(GameId game, com.openggf.camera.Camera camera) {
        // loc_68556 (sonic3k.asm:136839-136845) locks both bounds after the boss first spawns.
        return GameServices.gameState().getCurrentBossId() != 0
                && (game != GameId.S3K || camera.getMinX() == camera.getMaxX());
    }

    private record Measurement(TickStats runway, TickStats approach, long[] frames, int lostPeriods) {
        void verify() {
            for (int i = 0; i < frames.length; i++) {
                assertTrue(frames[i] > 0 && frames[i] * 60 < 1_000_000_000L,
                        "Switch frame " + (i - 2) + " including audio and GL completion missed 60 Hz");
            }
            assertEquals(0, runway.misses, "runway exceeded the frame budget at " + runway.peakAt);
            assertEquals(0, approach.misses, "approach exceeded the frame budget at +" + approach.peakAt);
            assertEquals(0, lostPeriods, "no complete refresh period may be lost between pictures");
        }
    }

    private static Measurement cross(GameplayCaptureSession session, RunHandle handle, RunHandle.Runway runway,
                              RunHandle.Destination target, Path output, Class<? extends AbstractBossInstance> bossType,
                              Pictures pictures, LiveCaptureAudioHandle capture) throws Exception {
        var original = SessionManager.getCurrentGameplayMode();
        var player = session.player();
        var camera = GameServices.camera();
        var audio = GameServices.audio();
        var next = GameId.fromCode(target.gameId());
        var destination = target.encounter();
        var probe = new RunwayBackgroundProbe();
        var originalAtlas = GameServices.graphics().getPatternAtlas();
        var banks = !COLD && GameServices.module().getGameId() == GameId.S1
                ? probe.reservePlayerAndSessionArt() : null;
        var originalAudio = audio.getAudioProfile();
        var originalRom = GameServices.rom().getRom();
        var delay = PreparedLevelWorkerTestSync.delayNextBuild(DELAY_MS);
        if (!COLD) {
            handle.startRunway(runway);
            RunwayBackgroundProbe.LiveState before;
            try (var hold = PreparedLevelWorkerTestSync.holdWorker()) {
                assertTrue(handle.prepareEncounter(target));
                int from = player.getCentreX();
                // The replacement's two admissions finish the 24-step hold.
                for (int step = 0; step < 22; step++) {
                    step(session, INPUT_RIGHT);
                    session.renderFrame();
                    assertFalse(handle.encounterReady());
                    assertFalse(handle.advanceEncounter(target));
                    assertSame(original, SessionManager.getCurrentGameplayMode());
                }
                assertNotEquals(from, player.getCentreX(), "the runway must move during slow preparation");
                assertTrue(handle.prepareEncounter(target), "retire an unready build");
                dispatch(session, handle, INPUT_RIGHT, true);
                assertFalse(handle.advanceEncounter(target));
                assertSame(original, SessionManager.getCurrentGameplayMode());
                before = probe.liveState();
            }
            PreparedLevelWorkerTestSync.awaitSubmittedWork();
            assertEquals(before, probe.liveState(), "preparation cannot change live terrain, palette or scroll");
        }
        assertSame(original, SessionManager.getCurrentGameplayMode());
        assertFalse(handle.encounterReady(), "the host samples readiness at a frame boundary");
        var timing = new StagingSamples();
        var profiler = GameServices.profiler();
        profiler.setEnabled(true);
        profiler.setSampleSink(timing);
        try (var local = capture == null ? audio.beginLiveCaptureAudio(60) : null) {
            var tap = capture == null ? local : capture;
            short[] packet = new short[tap.maxStereoFramesPerPacket() * 2];
            var passage = new ArrayList<java.nio.IntBuffer>();
            int install = -1;
            var runwayBytes = new Allocations();
            var approachBytes = new Allocations();
            long stitchBytes = 0, requestBytes = 0;
            var runwayTicks = new TickStats();
            var approachTicks = new TickStats();
            var beforeTrigger = new TickStats();
            var introduction = new TickStats();
            int triggerAt = -1;
            var waitingPictures = new ArrayList<java.nio.IntBuffer>();
            int held = 0, travelled = 0, wraps = 0;
            int startX = player.getCentreX();
            int lastCamera = camera.getXCopy();
            int dx = 0, dy = 0, sourceTop = 0;
            int speed = 0, subX = 0;
            int join = destination.centreX() & -16;
            int floor = 0;
            int actionAt = -1;
            boolean crossed = false, reversed = false, airborneAtBank = false;
            int lastEdge = Integer.MAX_VALUE;
            int firstFoot = -1, firstPost = -1, initialEdge = -1, firstPostX = -1;
            int columns = 0;
            int previousCamera = 0;
            int previousY = 0;
            RgbaImage priorFrame = null;
            RgbaImage earlierFrame = null;
            long[] stepTimes = new long[5];
            long[] frameTimes = new long[5];
            var cadence = new Cadence();
            long ground = 0, request = 0, firstStep = 0, firstDraw = 0;
            // A delayed transfer can pick an earlier complete stride.
            // Record its two native fractions independently of the handoff.
            int limit = 1200 + DELAY_MS * 60 / 1000;
            long[] strides = new long[limit];
            int strideCount = 0;
            var easing = new Easing();
            // Test watchdog only. The run itself has no worker timeout.
            for (int frame = 0; frame < limit; frame++) {
                if (install < 0 && !player.getAir() && !player.getRolling() && player.getGSpeed() >= player.getMax()) {
                    int fraction = (player.getXSubpixelRaw() + (player.getMax() << 8)) & 0xFFFF;
                    strides[strideCount++] = (long) fraction << 16 | player.getYSubpixelRaw();
                }
                cadence.pace();
                long cpu = COLD ? TickStats.cpuTime() : 0;
                long allocated = allocatedBytes();
                long start = System.nanoTime();
                if (COLD && frame == 0) {
                    // Issue both commands before this first admission. This also
                    // charges its output snapshot to the opening tick. The bundled
                    // host requests inside admitStep, after the readiness sample.
                    handle.startRunway(runway);
                    ground = System.nanoTime() - start;
                    stitchBytes = allocatedBytes() - allocated;
                    assertTrue(handle.prepareEncounter(target));
                    request = System.nanoTime() - start - ground;
                    requestBytes = allocatedBytes() - allocated - stitchBytes;
                }
                boolean waiting = !delay.isDone();
                if (install < 0 && handle.encounterReady() && !player.getAir() && player.getGSpeed() >= 0x500) {
                    dx = player.getCentreX() - camera.getXCopy();
                    dy = player.getCentreY() - camera.getYCopy();
                    sourceTop = camera.getY();
                    speed = player.getGSpeed();
                    subX = player.getXSubpixelRaw();
                    if (MOTION == Motion.JUMP || MOTION == Motion.LONG_JUMP || MOTION == Motion.SWITCH_JUMP) {
                        // Same take-off rule as verifyMovingStrip below.
                        int stride = MOTION == Motion.SWITCH_JUMP ? 0 : (subX + (speed << 8)) >> 16;
                        probe.rememberLaunchColumn(stride);
                    }
                    var mismatch = new RunHandle.Encounter(destination.zone(), destination.act(),
                            destination.centreX() + 1, destination.centreY(), destination.musicId());
                    assertFalse(handle.advanceEncounter(new RunHandle.Destination(target.gameId(),
                            mismatch, target.apparentAct())));
                    assertTrue(handle.advanceEncounter(target));
                    assertFalse(handle.advanceEncounter(target));
                    assertFalse(handle.prepareEncounter(target));
                    install = frame;
                }
                var activeCamera = GameServices.camera();
                boolean locked = install >= 0 && install < frame && arenaLocked(next, activeCamera);
                int input = locked ? 0 : INPUT_RIGHT;
                if (install >= 0 && frame - install < 12 && MOTION == Motion.SWITCH_JUMP) input |= INPUT_JUMP;
                if (install >= 0 && frame - install < 12 && MOTION == Motion.SWITCH_ROLL) input = INPUT_DOWN;
                if (install >= 0 && frame > install) {
                    int remaining = join - session.player().getCentreX();
                    int lead = switch (MOTION) {
                        case REVERSE -> 112;
                        case JUMP -> 16;
                        default -> 68;
                    };
                    if (actionAt < 0 && remaining <= lead) actionAt = frame;
                    if (actionAt >= 0) {
                        int age = frame - actionAt;
                        if ((MOTION == Motion.JUMP || MOTION == Motion.LONG_JUMP) && age < 18) input |= INPUT_JUMP;
                        if (MOTION == Motion.ROLL && age < 16) input = INPUT_DOWN;
                        if (MOTION == Motion.REVERSE && age < 58) input = INPUT_LEFT;
                    }
                }
                profiler.beginFrame();
                step(session, input);
                long elapsed = System.nanoTime() - start;
                RgbaImage measuredPicture = null;
                if (COLD || install < 0 || frame - install <= 140 || handle.runwayJoin() != null) {
                    pictures.painted = null;
                    session.renderFrame(); // through glFinish, excluding framebuffer readback and PNG encoding
                    long completion = System.nanoTime();
                    long presented = completion - start;
                    if (COLD) (install < 0 ? runwayBytes : approachBytes).record(allocated);
                    if (frame == 0 && COLD) {
                        firstStep = elapsed - request - ground;
                        firstDraw = presented - elapsed;
                    }
                    if (install < 0) runwayTicks.record(frame, elapsed, presented, cpu, start);
                    else {
                        approachTicks.record(frame - install, elapsed, presented, cpu, start);
                        if (COLD && triggerAt < 0) {
                            beforeTrigger.record(frame - install, elapsed, presented, cpu, start);
                            if (GameServices.gameState().isBossFightActive()) triggerAt = frame;
                        } else if (COLD) {
                            introduction.record(frame - triggerAt, elapsed, presented, cpu, start);
                        }
                    }
                    var image = COLD ? cadence.read(session, pictures, frame, start, elapsed, completion, cpu)
                            : pictures.read(frame);
                    if (install < 0 || frame - install <= 140 || handle.runwayJoin() != null) {
                        measuredPicture = image;
                    }
                    if (install < 0) {
                        stepTimes[0] = stepTimes[1];
                        frameTimes[0] = frameTimes[1];
                        stepTimes[1] = elapsed;
                        frameTimes[1] = presented;
                    } else if (frame - install <= 2) {
                        int index = frame - install + 2;
                        stepTimes[index] = elapsed;
                        frameTimes[index] = presented;
                    }
                }
                profiler.endFrame();
                if (COLD && install < 0) {
                    easing.drive(camera, frame);
                    if (probe.seedingBank()) easing.observe(probe, camera, frameTimes[1]);
                }
                if (COLD) (install < 0 ? runwayTicks : approachTicks).section(timing);
                if (install >= 0 && handle.runwayJoin() != null) {
                    int visible = probe.streamedColumns();
                    assertTrue(visible - columns <= 1, "column burst at +" + (frame - install)
                            + " drew " + (visible - columns));
                    columns = visible;
                }
                int frames = tap.drainPresentationFrame(packet);
                assertEquals(audio.outputSampleRate() / 60, frames, "unbroken audio clock");
                if (frame >= install && install >= 0 && frame - install <= 22) {
                    int peak = 0;
                    for (int i = 0; i < frames * 2; i++) peak = Math.max(peak, Math.abs((int) packet[i]));
                    assertTrue(peak > 0, "silent handoff packet " + frame);
                }
                assertFalse(GameServices.graphics().getUiRenderPipeline().isFadeActive());
                assertFalse(session.player().getDead());
                if (measuredPicture != null) {
                    var image = measuredPicture;
                    assertEquals(OUTPUT, image.width());
                    var joinPicture = handle.runwayJoin();
                    if (install < 0) {
                        assertFalse(probe.maskVisible(), "the old arena edge covers playable ground");
                        int travel = camera.getXCopy() + probe.wrappedDistance();
                        if (priorFrame != null && travel > lastCamera) {
                            assertFalse(Arrays.equals(priorFrame.pixels(), image.pixels()), "frozen runway " + frame);
                        }
                        lastCamera = travel;
                        if (waiting) {
                            assertFalse(handle.encounterReady(), "published while the worker was delayed");
                            assertNull(joinPicture, "join entered before preparation");
                            int distance = player.getCentreX() + probe.wrappedDistance() - startX;
                            assertTrue(distance >= travelled, "treadmill went backwards");
                            travelled = distance;
                            wraps = probe.wrappedDistance();
                            if (held++ % 53 == 0) waitingPictures.add(Pictures.keep(image));
                        }
                    }
                    if (joinPicture != null) {
                        assertNotNull(pictures.painted, "the join painter must run on the first published frame");
                        assertEquals(joinPicture.x(), pictures.painted.x());
                        assertEquals(joinPicture.floorY(), pictures.painted.floorY());
                        if (frame == install) initialEdge = joinPicture.x();
                        // The base extends 16 logical pixels beyond the bright upright.
                        int left = joinPicture.x() - 16;
                        if (firstFoot < 0 && left < WIDTH) {
                            firstFoot = frame - install;
                            int pixel = (2 * left + 1) * OUTPUT / (2 * WIDTH);
                            assertEquals(com.openggf.mods.ui.MenuTheme.INK, image.argb(pixel, joinPicture.floorY()),
                                    "first visible corner of the barrier");
                        }
                        if (firstPost < 0 && joinPicture.x() < WIDTH) {
                            firstPost = frame - install;
                            firstPostX = joinPicture.x();
                            assertFirstSupport(image, firstPostX);
                        }
                        if (lastEdge != Integer.MAX_VALUE) {
                            int delta = lastEdge - joinPicture.x();
                            assertTrue(Math.abs(delta) <= 16, "join snap " + delta);
                            reversed |= delta < 0;
                        }
                        lastEdge = joinPicture.x();
                    }
                    if (install >= 0 && (frame - install <= 2 || joinPicture != null
                            && MOTION == Motion.RUN && joinPicture.x() > 0)) {
                        assertNotNull(priorFrame);
                        assertFalse(Arrays.equals(priorFrame.pixels(), image.pixels()), "duplicate frame " + frame);
                    }
                    if (frame == install) {
                        assertNotNull(earlierFrame);
                        assertFalse(Arrays.equals(earlierFrame.pixels(), priorFrame.pixels()), "duplicate before switch");
                        assertNotNull(joinPicture);
                        verifyMovingStrip(priorFrame, image, joinPicture.floorY(), speed);
                        passage.add(Pictures.keep(earlierFrame));
                        passage.add(Pictures.keep(priorFrame));
                    }
                    earlierFrame = priorFrame;
                    priorFrame = image;
                    if (install >= 0) {
                        int age = frame - install;
                        boolean keep = age <= 2 || age == firstFoot || age == firstPost
                                || age % 12 == 0 || Boolean.getBoolean("openggf.test.trackFrames");
                        passage.add(keep ? Pictures.keep(image) : null);
                    }

                    // Green Hill can use fewer than two whole palette lines. A
                    // surviving HUD over a black or empty playfield is still a failure.
                    int[] picture = image.pixels();
                    assertTrue(Arrays.stream(picture, 56 * image.width(), picture.length)
                            .filter(pixel -> (pixel & 0xFFFFFF) != 0).count() > picture.length / 5,
                            "dark playfield at " + frame);
                    assertTrue(Arrays.stream(picture, 56 * image.width(), picture.length)
                            .distinct().limit(17).count() > 16, "empty playfield at " + frame);
                }
                if (install < 0) {
                    assertNull(handle.runwayJoin(), "visible join before publication");
                    assertSame(original, SessionManager.getCurrentGameplayMode());
                    assertSame(originalAtlas, GameServices.graphics().getPatternAtlas());
                    assertSame(originalAudio, audio.getAudioProfile());
                    assertSame(originalRom, GameServices.rom().getRom());
                } else if (frame == install) {
                    assertNotSame(original, SessionManager.getCurrentGameplayMode());
                    assertNotSame(originalAtlas, GameServices.graphics().getPatternAtlas());
                    if (banks != null) banks.verifyInstalledArt();
                    assertNotSame(originalAudio, audio.getAudioProfile());
                    assertNotSame(originalRom, GameServices.rom().getRom());
                    assertEquals(next, GameServices.module().getGameId());
                    assertEquals(1, GameServices.level().preparedLevelInstallCount());
                    assertEquals(target.apparentAct(), GameServices.level().getApparentAct());
                    var arrived = session.player();
                    assertTrue(arrived.getCentreX() < join);
                    var view = GameServices.camera();
                    if (MOTION == Motion.SWITCH_JUMP || MOTION == Motion.SWITCH_ROLL) {
                        // The outgoing simulation owns this input, including
                        // the change of body radius and first movement step.
                        assertTrue(arrived.getRolling(), "carried spin");
                        assertEquals(MOTION == Motion.SWITCH_JUMP, arrived.getAir(), "carried jump");
                        assertEquals(player.isJumping(), arrived.isJumping(), "jump height latch");
                        assertEquals(player.getYSpeed(), arrived.getYSpeed(), "vertical momentum");
                        assertEquals(player.getXSpeed(), arrived.getXSpeed(), "horizontal momentum");
                        assertEquals(player.getXSubpixelRaw(), arrived.getXSubpixelRaw(), "horizontal fraction");
                        assertEquals(player.getYSubpixelRaw(), arrived.getYSubpixelRaw(), "vertical fraction");
                        assertEquals(player.getCentreY() - sourceTop, arrived.getCentreY() - view.getY(),
                                "vertical snap after jump or roll");
                        assertEquals(dx, arrived.getCentreX() - view.getX(),
                                "horizontal snap after jump or roll");
                    } else {
                        assertEquals(dx, arrived.getCentreX() - view.getX(), "horizontal snap");
                        // afterStep sees the last source camera before its owner
                        // retires. A scripted look can move it on this very input.
                        int outgoingY = player.getCentreY() - pictures.cameraTop;
                        assertEquals(outgoingY, arrived.getCentreY() - view.getY(), "vertical snap");
                        if (COLD) {
                            // ScrollVerti (s2.asm:18144-18216) caps a held look at two pixels in .doScroll_slow.
                            assertTrue(Math.abs(pictures.cameraTop - sourceTop) <= 2, "look exceeded one slow step");
                            assertEquals(dy, player.getCentreY() - sourceTop, "flat ground changed height");
                        } else {
                            assertEquals(dy, outgoingY, "vertical snap on the flat landing");
                        }
                        assertEquals(player.getMax(), arrived.getGSpeed(), "running speed on the verified landing");
                        assertEquals(arrived.getGSpeed(), arrived.getXSpeed(), "flat landing");
                        assertEquals(0, arrived.getYSpeed());
                        long actual = (long) arrived.getXSubpixelRaw() << 16 | arrived.getYSubpixelRaw();
                        assertTrue(Arrays.stream(strides, 0, strideCount).anyMatch(value -> value == actual),
                                "both fractions belong to one full native stride");
                    }
                    floor = handle.runwayJoin().floorY() + view.getY();
                    verifyFloor(arrived, join, floor);
                    assertNotNull(handle.runwayJoin());
                    assertTrue(handle.runwayJoin().x() >= WIDTH, "the join must enter from offscreen");
                    previousCamera = view.getX();
                    previousY = view.getY();
                    assertEquals(0, GameServices.gameState().getCurrentBossId());
                    assertEquals(17, arrived.getRingCount());
                    assertEquals(ShieldType.BASIC, arrived.getShieldType());
                    assertNotNull(GameServices.module().getObjectArtProvider().getSheet(ObjectArtKeys.SHIELD));
                } else if (!crossed) {
                    var runner = session.player();
                    int x = runner.getCentreX();
                    assertEquals(0, GameServices.gameState().getCurrentBossId(), "premature fight");
                    assertTrue(Math.abs(activeCamera.getX() - previousCamera) <= 16, "horizontal camera discontinuity");
                    // loc_1C1B0 (sonic3k.asm:38552-38558) allows a 24px fast vertical move.
                    assertTrue(Math.abs(activeCamera.getY() - previousY) <= activeCamera.getFastScrollCap(),
                            "vertical camera discontinuity " + previousY + " -> " + activeCamera.getY());
                    if (frame - install <= 12) {
                        assertTrue(Math.abs(activeCamera.getY() - previousY) <= 6, "initial camera lurch");
                    }
                    previousCamera = activeCamera.getX();
                    previousY = activeCamera.getY();
                    airborneAtBank |= runner.getAir() && Math.abs(x - join) <= 16;
                    if (runner.getAir() && x <= join - runner.getXRadius() && x >= join - 16) {
                        probe.assertVisibleAgainstWall(measuredPicture);
                    }
                    if (MOTION != Motion.JUMP && MOTION != Motion.LONG_JUMP && MOTION != Motion.SWITCH_JUMP) {
                        assertFalse(runner.getAir(), "lost ground before joining");
                        assertEquals(floor, runner.getCentreY() + runner.getYRadius() + 1, "floor step");
                    }
                    if (x >= join) {
                        crossed = true;
                        assertTrue(x < join + 16, "the first native cell was skipped");
                        if (MOTION == Motion.JUMP) assertTrue(runner.getAir());
                        // A full jump can strike a real tunnel wall, fall back
                        // onto the apron, then run through the low opening.
                        if (MOTION == Motion.LONG_JUMP) assertTrue(airborneAtBank);
                        if (MOTION == Motion.ROLL) assertTrue(runner.getRolling());
                        if (MOTION == Motion.REVERSE) assertTrue(reversed, "join did not scroll backwards");
                        System.out.printf("Join %s %s %d x=%04x surface=%04x entered=%04x after %d ticks%n",
                                next, MOTION, OUTPUT, join, floor, x, frame - install);
                    }
                } else if (locked && frame - install > 22 && attackable(bossType) != null) {
                    assertTrue(firstFoot >= 0 && firstPost > firstFoot, "the foot enters ahead of the upright");
                    System.out.printf("Barrier %s %d initial x=%d, base +%d, upright +%d x=%d%n",
                            next, OUTPUT, initialEdge, firstFoot, firstPost, firstPostX);
                    // Encoding inside the passage would hide timing problems by
                    // giving the renderer and worker artificial idle time.
                    ScreenshotCapture.savePNG(session.render(), output.resolve("arena.png"));
                    // Verify actual hit acceptance after the measured passage.
                    // Do not force a spawn, change health or bypass the approach.
                    var boss = attackable(bossType);
                    assertNotNull(boss);
                    if (boss instanceof Sonic2MechaSonicInstance) {
                        // LevEvents_DEZ_Routine1 (s2.asm:21698-21710) sets X. At loc_39830
                        // (s2.asm:77717-77722) landing enables contact before the first dash.
                        assertEquals(0x348, boss.getX(), "Silver Sonic must be hittable at his landing position");
                    }
                    int health = boss.hitsRemaining();
                    assertTrue(health > 1, "the native boss should still have its opening health");
                    boss.onPlayerAttack(session.player(), null);
                    assertEquals(health - 1, boss.hitsRemaining(), "a hit must reach the destination boss");
                    for (int i = 0; i < frameTimes.length; i++) {
                        long total = frameTimes[i];
                        System.out.printf("Handoff %s %+d frame %d step %.2fms EGL %.2fms total %.2fms missed %d%n",
                                next, i - 2, install + i - 2, stepTimes[i] * 1e-6, (total - stepTimes[i]) * 1e-6,
                                total * 1e-6, total * 60 / 1_000_000_000L);
                        Pictures.save(passage.get(i), output.resolve("switch%+d.png".formatted(i - 2)));
                    }
                    timing.report(next);
                    runwayTicks.report("Runway", next);
                    approachTicks.report("Approach", next);
                    System.out.printf("Worker %s delayed %.1fms, ran %d ticks / %d px including %d px of wraps, "
                                    + "%s attackable at +%d%n", next, delay.getNow(0L) * 1e-6, held, travelled,
                            wraps, bossType.getSimpleName(), frame - install);
                    if (COLD) {
                        System.out.printf("Begin %s ground %.2fms request %.2fms step %.2fms EGL %.2fms%n",
                                next, ground * 1e-6, request * 1e-6, firstStep * 1e-6, firstDraw * 1e-6);
                        System.out.printf("Opening allocated stitch %d request %d bytes%n", stitchBytes, requestBytes);
                        easing.report();
                        runwayBytes.report("Runway");
                        approachBytes.report("Approach");
                        beforeTrigger.report("Entry", next);
                        introduction.report("Intro", next);
                        cadence.report("Passage", next);
                    }
                    for (int i = 0; i < waitingPictures.size(); i++) {
                        Pictures.save(waitingPictures.get(i), output.resolve("runway-%03d.png".formatted(i * 53)));
                    }
                    for (int i = 2; i < passage.size(); i++) {
                        if (passage.get(i) != null) {
                            Pictures.save(passage.get(i), output.resolve("track-%03d.png".formatted(i - 2)));
                        }
                    }
                    if (COLD) {
                        assertTrue(delay.getNow(0L) >= DELAY_MS * 1_000_000L, "worker delay was not applied");
                        if (DELAY_MS >= 3000) {
                            assertTrue(travelled > WIDTH * 2 && wraps >= WIDTH, "runway did not extend while delayed");
                        }
                        assertTrue(triggerAt > install, "native arena event after publication");
                    }
                    return new Measurement(runwayTicks, approachTicks, frameTimes, cadence.lostPeriods);
                }
            }
            return fail("No attackable " + bossType.getSimpleName() + " at " + GameServices.camera().getX());
        } finally {
            profiler.setSampleSink(null);
        }
    }

    private static void assertFirstSupport(RgbaImage image, int edge) {
        int ink = 0;
        for (int x = 0; x < OUTPUT; x++) {
            int column = (2 * x + 1) * WIDTH / (2 * OUTPUT);
            if (column < edge || column >= edge + 2) continue;
            for (int y = 64; y < 128; y++) {
                if (image.argb(x, y) == com.openggf.mods.ui.MenuTheme.CAP_EDGE) ink++;
            }
        }
        assertTrue(ink > 24, "missing barrier on its first visible column at " + edge);
    }

    /** Reuse three CPU pictures for adjacent-frame assertions. In cold mode the
     * former per-frame heap copies produced hundreds of megabytes of garbage
     * during long preparations. Hold requested captures off-heap until the end. */
    private static final class Pictures {
        private static final int HEIGHT = 224;
        private final java.nio.IntBuffer buffer = org.lwjgl.BufferUtils.createIntBuffer(OUTPUT * HEIGHT);
        private final RgbaImage[] ring = new RgbaImage[3];
        private java.nio.IntBuffer source, escape;
        private RunHandle.RunwayJoin painted;
        private long ordinal;
        private int cameraTop;

        void saveSource(Path output) throws java.io.IOException {
            save(source, output.resolve("source.png"));
            save(escape, output.resolve("escape.png"));
        }

        Pictures() {
            Arrays.setAll(ring, i -> new RgbaImage(OUTPUT, HEIGHT, new int[OUTPUT * HEIGHT]));
        }

        RgbaImage read(int frame) {
            var image = ring[frame % ring.length];
            org.lwjgl.opengl.GL11.glReadBuffer(org.lwjgl.opengl.GL11.GL_BACK);
            org.lwjgl.opengl.GL11.glReadPixels(0, 0, OUTPUT, HEIGHT, org.lwjgl.opengl.GL12.GL_BGRA,
                    org.lwjgl.opengl.GL12.GL_UNSIGNED_INT_8_8_8_8_REV, buffer);
            for (int y = 0; y < HEIGHT; y++) {
                buffer.get((HEIGHT - 1 - y) * OUTPUT, image.pixels(), y * OUTPUT, OUTPUT);
            }
            return image;
        }

        static java.nio.IntBuffer keep(RgbaImage image) {
            return org.lwjgl.BufferUtils.createIntBuffer(image.pixels().length).put(image.pixels()).flip();
        }

        static void save(java.nio.IntBuffer pixels, Path path) throws java.io.IOException {
            int[] copy = new int[OUTPUT * HEIGHT];
            pixels.get(0, copy);
            ScreenshotCapture.savePNG(new RgbaImage(OUTPUT, HEIGHT, copy), path);
        }
    }

    private static long allocatedBytes() {
        if (!COLD) return 0;
        if (TickStats.THREADS instanceof com.sun.management.ThreadMXBean bean
                && bean.isThreadAllocatedMemoryEnabled()) {
            return bean.getCurrentThreadAllocatedBytes();
        }
        throw new IllegalStateException("Cold measurements require frame-thread allocation counters");
    }

    /** Frame owner only. Exclude image readback, PNG encoding, assertion
     * messages and this report. The level worker has its own allocation stream. */
    private static final class Allocations {
        private long first, first30, total;
        private long peak;
        private int count;

        void record(long before) {
            long bytes = allocatedBytes() - before;
            if (count == 0) first = bytes;
            if (count < 30) first30 += bytes;
            count++;
            peak = Math.max(peak, bytes);
            total += bytes;
        }

        void report(String phase) {
            assertTrue(count >= 30);
            System.out.printf("Allocated %s first %d first30 %d sum %d max %d ticks %d bytes%n",
                    phase, first, first30, total, peak, count);
        }
    }

    /** Exercise the camera's two-pixel ease while the foreground
     * is seeded, then follow at least one whole repeat over the dips. */
    private static final class Easing {
        int samples, firstY, firstFloor, seedShift, afterShift, relief;
        long seedPeak, uploadPeak;
        int firstRetained = -1;

        // Script the look commands on the runway clock. A change on the
        // worker's first staging tick can straddle the repeated stride
        // which saves the camera bias, changing the approach under test.
        // Four slow-scroll steps in each direction cover an eight-pixel rise.
        void drive(com.openggf.camera.Camera camera, int frame) {
            if (frame % 8 == 0) camera.setYPosBias(com.openggf.camera.Camera.getLookUpBias());
            if (frame % 8 == 4) camera.setYPosBias(com.openggf.camera.Camera.getLookDownBias());
        }

        void observe(RunwayBackgroundProbe probe, com.openggf.camera.Camera camera, long nanos) {
            if (samples++ == 0) {
                firstY = camera.getY();
                firstFloor = probe.contactHeight();
            }
            if (samples > 60) return;
            int delta = Math.abs(camera.getY() - firstY);
            relief = Math.max(relief, Math.abs(probe.contactHeight() - firstFloor));
            if (!probe.retainingRunner()) {
                seedPeak = Math.max(seedPeak, nanos);
                seedShift = Math.max(seedShift, delta);
            } else {
                if (firstRetained < 0) firstRetained = camera.getY();
                uploadPeak = Math.max(uploadPeak, nanos);
                afterShift = Math.max(afterShift, Math.abs(camera.getY() - firstRetained));
            }
        }

        void report() {
            System.out.printf("Bank motion %d draws, seed Y %d retained Y %d relief %d seed %.2fms retained %.2fms%n",
                    Math.min(samples, 60), seedShift, afterShift, relief, seedPeak * 1e-6, uploadPeak * 1e-6);
            assertTrue(seedShift > 0 && afterShift > 0, "camera moved during staging and retained draws");
            assertTrue(relief > 0, "runner crossed a dip");
        }
    }

    /** Measure each complete simulation, audio and presentation tick individually. */
    private static final class TickStats {
        private static final java.lang.management.ThreadMXBean THREADS =
                java.lang.management.ManagementFactory.getThreadMXBean();
        private long peak, stepAtPeak, cpuAtPeak, startAtPeak, longest;
        private long firstStart, lastCompletion;
        // Optional monotonic timestamps for correlating external JFR and scheduler samples.
        private final StringBuilder windows = COLD && Boolean.getBoolean("openggf.test.tickWindows")
                ? new StringBuilder(64 * 1024) : null;
        private final List<LateTick> late = new ArrayList<>();
        private record LateTick(int tick, long start, long total, long step, long cpu) { }
        private String owner;
        private int peakAt, misses, count;
        private boolean slowest;

        static long cpuTime() {
            return THREADS.isCurrentThreadCpuTimeSupported() && THREADS.isThreadCpuTimeEnabled()
                    ? THREADS.getCurrentThreadCpuTime() : 0;
        }

        void record(int tick, long step, long complete, long cpu, long start) {
            if (count == 0) firstStart = start;
            lastCompletion = start + complete;
            if (windows != null) windows.append(tick).append(' ').append(start).append(' ')
                    .append(step).append(' ').append(complete).append(' ').append(cpuTime() - cpu).append('\n');
            count++;
            slowest = complete > peak;
            if (slowest) {
                startAtPeak = start;
                cpuAtPeak = cpu == 0 ? 0 : cpuTime() - cpu;
                peak = complete;
                peakAt = tick;
                stepAtPeak = step;
            }
            int lost = (int) (complete * 60 / 1_000_000_000L);
            misses += lost;
            if (COLD && lost > 0) {
                late.add(new LateTick(tick, start, complete, step, cpuTime() - cpu));
            }
        }

        void section(StagingSamples timing) {
            if (slowest) {
                owner = timing.dominant;
                longest = timing.longest;
            }
            timing.dominant = null;
            timing.longest = 0;
        }

        void report(String phase, GameId game) {
            System.out.printf("%s %s peak %.2fms at %d (step %.2fms, EGL %.2fms) missed %d across %d ticks%n",
                    phase, game, peak * 1e-6, peakAt, stepAtPeak * 1e-6, (peak - stepAtPeak) * 1e-6, misses, count);
            if (COLD) {
                // Match -Xlog:safepoint,gc+metaspace::timenanos on the capture JVM only.
                System.out.printf("Window %s %d..%d ns%n", phase, firstStart, lastCompletion);
                if (windows != null) System.out.print(windows);
                for (var miss : late) {
                    System.out.printf("Late %s %s #%d start %dns total %.2fms step %.2fms CPU %.2fms%n",
                            phase, game, miss.tick(), miss.start(), miss.total() * 1e-6, miss.step() * 1e-6,
                            miss.cpu() * 1e-6);
                }
                System.out.printf("Peak %s %s start %dns frame-thread CPU %.2fms%s%n",
                        phase, game, startAtPeak, cpuAtPeak * 1e-6, owner == null ? ""
                                : " largest timed section %s %.2fms".formatted(owner, longest * 1e-6));
            }
        }
    }

    private static final class StagingSamples implements com.openggf.debug.FrameSampleSink {
        final long[] samples = new long[1200];
        final String[] transfers = new String[samples.length];
        int count;
        long longest;
        String dominant;
        @Override public void frameSample(String section, long nanos) {
            if (nanos > longest) {
                longest = nanos;
                dominant = section;
            }
            if (nanos > 0 && section.startsWith("level.runway.stage.") && count < samples.length) {
                transfers[count] = section;
                samples[count++] = nanos;
            }
        }
        @Override public void frameComplete(long nanos) { }
        void report(GameId game) {
            if (count == 0) return;
            int slowest = 0;
            for (int i = 1; i < count; i++) if (samples[i] > samples[slowest]) slowest = i;
            if (COLD) {
                for (int i = 0; i < count; i++) {
                    if (i == 0 || !transfers[i].equals(transfers[i - 1]) || samples[i] > 1_000_000) {
                        System.out.printf("Transfer %s #%d %s %.2fms%n",
                                game, i, transfers[i], samples[i] * 1e-6);
                    }
                }
            }
            Arrays.sort(samples, 0, count);
            System.out.printf("Staging %s ticks %d p50 %.2fms p95 %.2fms peak %.2fms at %d%n",
                    game, count, samples[count / 2] * 1e-6, samples[count * 95 / 100] * 1e-6,
                    samples[count - 1] * 1e-6, slowest);
        }
    }

    /** Compare the ground, independently of the overlay, sprite and sky.
     * A blinking shield could otherwise conceal a repeated world frame. */
    private static void verifyMovingStrip(RgbaImage before, RgbaImage after, int floor, int speed) {
        int width = before.width();
        int stationary = 0;
        int best = Integer.MAX_VALUE;
        int stride = (int) Math.round(speed / 256.0 * width / WIDTH);
        int[] old = before.pixels(), now = after.pixels();
        for (int dx = 0; dx <= stride + 1; dx++) {
            if (dx != 0 && dx < stride - 1) continue;
            int mismatches = 0;
            for (int y = floor + 2; y < Math.min(floor + 26, after.height()); y++) {
                for (int x = 8; x < 80; x++) {
                    int pos = y * width + x;
                    if (((now[pos] ^ old[pos + dx]) & 0xffffff) != 0) mismatches++;
                }
            }
            if (dx == 0) stationary = mismatches;
            else best = Math.min(best, mismatches);
        }
        // Sonic_Jump (_incObj/01 Sonic.asm:1205-1235), Sonic_Jump (s2.asm:37345-37378)
        // set the impulse and skip the normal movement update on take-off.
        // A running tick must advance the strip. The jump tick must not.
        if (MOTION == Motion.SWITCH_JUMP) {
            assertTrue(stationary < best, "movement before the first airborne tick");
        } else {
            assertTrue(best < stationary, "the ground must advance by a running stride at publication");
        }
    }

    private static void verifyFloor(com.openggf.sprites.playable.AbstractPlayableSprite player, int join, int floor) {
        var sensor = new com.openggf.physics.GroundSensor(player, com.openggf.physics.Direction.DOWN,
                (byte) 0, (byte) 0, true);
        var level = GameServices.level();
        for (int x = join - 32; x < join + 16; x++) {
            var hit = sensor.scan((short) (x - player.getCentreX()), (short) (floor - 1 - player.getCentreY()));
            assertNotNull(hit);
            assertEquals(0, hit.distance(), "floor gap at " + x);
            assertNotEquals(0, hit.tileId(), "missing floor");
            // loc_1ECD4 (s2.asm:44080-44085), loc_F7F0 (sonic3k.asm:19920-19926).
            // Flagged angles select the floor direction, zero, on attachment.
            assertEquals(0, (hit.angle() & 1) != 0 ? 0 : hit.angle(), "slope at " + x);
            for (var low : new boolean[]{false, true}) {
                assertEquals(level.getChunkDescAt((byte) 0, join, floor, low).getChunkIndex(),
                        level.getChunkDescAt((byte) 0, x, floor, low).getChunkIndex(), "collision plane");
            }
        }
    }

    static AbstractBossInstance attackable(Class<? extends AbstractBossInstance> type) {
        var camera = GameServices.camera();
        // Keep the probe inside the native picture as the room moves within the wide view.
        int left = NativeViewportFraming.nativeX(camera);
        for (var object : GameServices.level().getObjectManager().getActiveObjects()) {
            if (type.isInstance(object) && object instanceof AbstractBossInstance boss
                    && boss.getCollisionFlags() != 0
                    && (!(boss instanceof Sonic2MechaSonicInstance)
                        || (boss.getCollisionFlags() & 0x80) == 0)
                    && boss.getX() >= left && boss.getX() < left + 320
                    && boss.getY() >= camera.getY() + 24
                    && boss.getY() < camera.getY() + 224) return boss;
        }
        return null;
    }

    static void step(GameplayCaptureSession session, int held) {
        session.step(new Bk2FrameInput(GameServices.level().getFrameCounter(), held, (held & INPUT_JUMP) != 0 ? 1 : 0, false, ""));
        GameServices.audio().presentFrame(PresentationMode.FORWARD);
    }
}
