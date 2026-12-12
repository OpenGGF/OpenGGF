package com.openggf;

import com.openggf.audio.presentation.PresentationMode;
import com.openggf.debug.playback.Bk2FrameInput;
import com.openggf.game.GameId;
import com.openggf.game.GameServices;
import com.openggf.game.ShieldType;
import com.openggf.game.session.GameplayRunPolicy;
import com.openggf.game.session.SessionManager;
import com.openggf.game.sonic1.objects.bosses.Sonic1GHZBossInstance;
import com.openggf.game.sonic2.objects.bosses.Sonic2EHZBossInstance;
import com.openggf.game.sonic3k.objects.AizMinibossInstance;
import com.openggf.graphics.RgbaImage;
import com.openggf.graphics.ScreenshotCapture;
import com.openggf.level.RunwayBackgroundProbe;
import com.openggf.level.PreparedLevelWorkerTestSync;
import com.openggf.level.objects.ObjectArtKeys;
import com.openggf.level.objects.boss.AbstractBossInstance;
import com.openggf.mods.run.RunEndReason;
import com.openggf.mods.run.RunHandle;
import com.openggf.mods.run.RunHost;
import com.openggf.mods.run.RunLevelStart;
import com.openggf.mods.run.RunSpec;
import com.openggf.tests.RomTestUtils;
import com.openggf.tests.TestSessionOutputPaths;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import com.openggf.tools.GameplayCaptureSession;
import com.openggf.tools.PresentationOffscreenTestContext;
import org.junit.jupiter.api.Test;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static com.openggf.sprites.playable.AbstractPlayableSprite.INPUT_RIGHT;
import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/** Drive the actual host, prepared worker, native encounters, synthesiser and EGL presentation. */
@RequiresRom(SonicGame.SONIC_2)
class TestHostedCartridgeHandoff {
    private static final RunHandle.Encounter EHZ = new RunHandle.Encounter(0, 1, 0x2980, 0x42C, 0x81);
    // AIZ2_SonicResize1/2 (sonic3k.asm:39091-39125) own the first boss after the fire map change.
    private static final RunHandle.Encounter AIZ = new RunHandle.Encounter(0, 1, 0xF60, 0x2FB, 2);
    // DLE_GHZ3_Boss (_inc/DynamicLevelEvents.asm:168-190).
    private static final RunHandle.Encounter GHZ = new RunHandle.Encounter(0, 2, 0x29F0, 0x3AC, 0x81);
    private static final RunHandle.Runway EHZ_STRIP = new RunHandle.Runway(0x2900, 16, 0x2880, 0x2E00, 0x2A40);
    private static final RunHandle.Runway GHZ_STRIP = new RunHandle.Runway(0x2A00, 16, 0x2900, 0x2F00, 0x2B00);

    @Test
    void emeraldHillToAngelIsland() throws Exception {
        exercise(GameId.S2, RomTestUtils.ensureSonic2RomAvailable(), EHZ, EHZ_STRIP, 0x2940,
                new RunHandle.Destination("s3k", AIZ, 0), RomTestUtils.ensureSonic3kRomAvailable(),
                AizMinibossInstance.class);
    }

    @Test
    void greenHillToEmeraldHill() throws Exception {
        exercise(GameId.S1, RomTestUtils.ensureSonic1RomAvailable(), GHZ, GHZ_STRIP, 0x2960,
                new RunHandle.Destination("s2", EHZ), RomTestUtils.ensureSonic2RomAvailable(),
                Sonic2EHZBossInstance.class);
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
            var missingMusic = new RunHandle.Encounter(AIZ.zone(), AIZ.act(), AIZ.centreX(), AIZ.centreY(), -1);
            assertFalse(handle.prepareEncounter(new RunHandle.Destination("s3k", missingMusic)));
            assertTrue(handle.prepareEncounter(destination));
            PreparedLevelWorkerTestSync.awaitSubmittedWork();
            for (int i = 0; i < 60 && !handle.encounterReady(); i++) step(session, INPUT_RIGHT);
            assertTrue(handle.advanceEncounter(destination));
            handle.leave();
            step(session, 0);
            assertEquals(List.of(RunEndReason.LEFT), returned);
            assertSame(original, SessionManager.getCurrentGameplayMode());
            assertFalse(handle.encounterReady());
            var second = session.loop().beginHostedRun(spec, new RunHost() { }, returned::add);
            session.loop().announceHostedRunLevelReady(false);
            second.startRunway(EHZ_STRIP);
            var bad = new RunHandle.Encounter(AIZ.zone(), 99, AIZ.centreX(), AIZ.centreY(), AIZ.musicId());
            assertTrue(second.prepareEncounter(new RunHandle.Destination("s3k", bad)));
            PreparedLevelWorkerTestSync.awaitSubmittedWork();
            step(session, 0);
            step(session, 0);
            assertEquals(List.of(RunEndReason.LEFT, RunEndReason.ABORTED), returned);
            assertSame(original, SessionManager.getCurrentGameplayMode());
            assertEquals(GameId.S2, GameServices.module().getGameId());
        }
    }

    private record Start(RunSpec spec, int x, int y, int apparentAct) { }

    private void exercise(GameId source, File rom, RunHandle.Encounter start, RunHandle.Runway runway, int releaseX,
                          RunHandle.Destination target, File nextRom, Class<? extends AbstractBossInstance> bossType)
            throws Exception {
        boolean captureAvailable = PresentationOffscreenTestContext.requested() && rom != null && nextRom != null;
        if (Boolean.getBoolean("openggf.test.coldHandoff")) {
            assertTrue(captureAvailable, "Timing a first switch requires EGL and both verified cartridges");
        }
        assumeTrue(captureAvailable);
        var settings = new GameplayCaptureSession.Settings(320, "sonic", "", "off", null, null, null);
        var policy = GameplayRunPolicy.isolatedAct().withFastRestarts().withoutZoneIntros();
        var area = com.openggf.mods.run.RunArea.entryAt(start.centreX(), start.centreY());
        var spec = new RunSpec(source.code(), start.zone(), start.act(), "sonic", policy, area);
        var next = GameId.fromCode(target.gameId());
        var output = TestSessionOutputPaths.diagnostics("boss-rush-" + source.code() + "-" + next.code());
        Files.createDirectories(output);
        try (var session = new GameplayCaptureSession(settings)) {
            GameServices.configuration().setSessionOverride(next.romGame().configurationKey(), nextRom.getAbsolutePath());
            session.enableAudio();
            session.boot(rom.toPath(), spec.zone(), spec.act(), settings);
            SessionManager.getCurrentGameplayMode().beginGameplayRun(policy, spec.zone(), spec.act());
            List<Start> starts = new ArrayList<>();
            RunHandle handle = session.loop().beginHostedRun(spec, new RunHost() {
                @Override public void onLevelReady(RunLevelStart start) {
                    var player = session.player();
                    starts.add(new Start(start.spec(), player.getCentreX(), player.getCentreY(),
                            GameServices.level().getApparentAct()));
                }
            }, reason -> fail(reason.toString()));
            // The scene launcher arms the spawn before level initialisation. Moving
            // the player afterwards would skip the background's initial column draw.
            var level = GameServices.level();
            com.openggf.level.LevelSceneActAccess.prepareSpawn(level,
                    java.util.OptionalInt.of(area.spawnX()), java.util.OptionalInt.of(area.spawnY()));
            level.loadZoneAndAct(spec.zone(), spec.act());
            session.loop().announceHostedRunLevelReady(false);
            defeatSource(session, output, releaseX);
            handle.startRunway(runway);
            handle.setPlayerLoadout(17, ShieldType.BASIC);
            cross(session, handle, target, output, bossType);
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
        }
    }

    private static void defeatSource(GameplayCaptureSession session, Path output, int releaseX) throws Exception {
        var camera = GameServices.camera();
        var player = session.player();
        player.setInvulnerableFrames(1500);
        boolean beaten = false;
        for (int i = 0; i < 1500; i++) {
            step(session, beaten || GameServices.gameState().getCurrentBossId() == 0 ? INPUT_RIGHT : 0);
            if (!beaten) {
                var boss = attackable(AbstractBossInstance.class);
                if (!(boss instanceof Sonic1GHZBossInstance || boss instanceof Sonic2EHZBossInstance)) continue;
                ScreenshotCapture.savePNG(session.render(), output.resolve("source.png"));
                boss.collapseToFinalHit();
                boss.onPlayerAttack(player, null);
                assertTrue(boss.defeated());
                beaten = true;
            } else if (camera.getX() > releaseX && !player.getAir()) {
                ScreenshotCapture.savePNG(session.render(), output.resolve("escape.png"));
                player.setInvulnerableFrames(0);
                return;
            }
        }
        fail("No " + (beaten ? "native camera release" : "attackable source boss") + " at " + camera.getX());
    }

    private static void cross(GameplayCaptureSession session, RunHandle handle, RunHandle.Destination target,
                              Path output, Class<? extends AbstractBossInstance> bossType) throws Exception {
        var original = SessionManager.getCurrentGameplayMode();
        var player = session.player();
        var camera = GameServices.camera();
        var audio = GameServices.audio();
        var next = GameId.fromCode(target.gameId());
        var destination = target.encounter();
        var probe = new RunwayBackgroundProbe();
        var originalAtlas = GameServices.graphics().getPatternAtlas();
        var originalAudio = audio.getAudioProfile();
        var originalRom = GameServices.rom().getRom();
        boolean benchmark = Boolean.getBoolean("openggf.test.coldHandoff");
        RgbaImage runwayTerrain = null;
        RgbaImage preview = null;
        if (benchmark) {
            // Time the very first request in a fresh fork. The runway keeps
            // advancing throughout the build. No barrier, retries or warm-up.
            assertTrue(handle.prepareEncounter(target));
        } else {
            RunwayBackgroundProbe.LiveState before;
            try (var hold = PreparedLevelWorkerTestSync.holdWorker()) {
                assertTrue(handle.prepareEncounter(target));
                step(session, INPUT_RIGHT);
                assertFalse(handle.encounterReady());
                assertFalse(handle.advanceEncounter(target));
                assertTrue(handle.prepareEncounter(target), "retire an unready build");
                before = probe.liveState();
            }
            PreparedLevelWorkerTestSync.awaitSubmittedWork();
            assertEquals(before, probe.liveState(), "preparation cannot change live terrain, palette or scroll");
        }
        assertSame(original, SessionManager.getCurrentGameplayMode());
        assertFalse(handle.encounterReady(), "the host samples readiness at a frame boundary");
        try (var tap = audio.beginLiveCaptureAudio(60)) {
            short[] packet = new short[tap.maxStereoFramesPerPacket() * 2];
            int install = -1;
            int dx = 0, dy = 0;
            int speed = 0;
            RgbaImage priorFrame = null;
            RgbaImage earlierFrame = null;
            long[] stepTimes = new long[5];
            long[] frameTimes = new long[5];
            for (int frame = 0; frame < 1200; frame++) {
                if (install < 0 && handle.encounterReady() && player.getCentreX() - camera.getXCopy() == 160) {
                    probe.register();
                    runwayTerrain = probe.drawDissolveTerrain();
                    preview = probe.last();
                    dx = player.getCentreX() - camera.getXCopy();
                    dy = player.getCentreY() - camera.getYCopy();
                    speed = player.getGSpeed();
                    var mismatch = new RunHandle.Encounter(destination.zone(), destination.act(),
                            destination.centreX() + 1, destination.centreY(), destination.musicId());
                    assertFalse(handle.advanceEncounter(new RunHandle.Destination(target.gameId(),
                            mismatch, target.apparentAct())));
                    assertTrue(handle.advanceEncounter(target));
                    assertFalse(handle.advanceEncounter(target));
                    assertFalse(handle.prepareEncounter(target));
                    install = frame;
                }
                // loc_68556 (sonic3k.asm:136839-136845) locks both bounds after the boss first spawns.
                var activeCamera = GameServices.camera();
                boolean locked = install >= 0 && install < frame && GameServices.gameState().getCurrentBossId() != 0
                        && (next != GameId.S3K || activeCamera.getMinX() == activeCamera.getMaxX());
                long start = System.nanoTime();
                step(session, locked ? 0 : INPUT_RIGHT);
                long elapsed = System.nanoTime() - start;
                RgbaImage measuredPicture = null;
                if (install < 0 || frame - install <= 2) {
                    session.renderFrame(); // through glFinish, excluding framebuffer readback and PNG encoding
                    long presented = System.nanoTime() - start;
                    measuredPicture = ScreenshotCapture.captureFramebuffer(320, 224);
                    if (install < 0) {
                        stepTimes[0] = stepTimes[1];
                        frameTimes[0] = frameTimes[1];
                        stepTimes[1] = elapsed;
                        frameTimes[1] = presented;
                    } else {
                        int index = frame - install + 2;
                        stepTimes[index] = elapsed;
                        frameTimes[index] = presented;
                    }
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
                if (frame == install) {
                    probe = new RunwayBackgroundProbe();
                    probe.register();
                    assertFalse(probe.hasPreview());
                    var first = probe.drawDissolveTerrain();
                    RunwayBackgroundProbe.assertSameRgb(runwayTerrain, first, "retained terrain at the switch");
                    var live = probe.last();
                    probe.finishReadback();
                    probe.captureInstallDifference(next.code(), preview, live);
                    RunwayBackgroundProbe.assertSameRgb(preview, live, "last preview and first live scroll");
                } else if (install >= 0 && frame - install == 22) {
                    // This gameplay terrain pass includes the live stage rings. A tiles-only
                    // render would incorrectly classify the rings as stale terrain.
                    assertTrue(probe.hasRetainedTerrain());
                    var fullyArrived = probe.drawDissolveTerrain();
                    assertFalse(probe.hasRetainedTerrain(), "the outgoing texture has been released");
                    RunwayBackgroundProbe.assertSameRgb(fullyArrived, probe.drawDissolveTerrain(),
                            "the destination owns every terrain pixel at the end");
                    assertFalse(Arrays.equals(runwayTerrain.pixels(), fullyArrived.pixels()));
                }
                if (install < 0 || frame - install <= 22) {
                    var image = measuredPicture != null ? measuredPicture : session.render();
                    if (install >= 0 && frame - install <= 2) {
                        assertNotNull(priorFrame);
                        assertFalse(Arrays.equals(priorFrame.pixels(), image.pixels()), "duplicate frame " + frame);
                    }
                    if (frame == install) {
                        assertNotNull(earlierFrame);
                        assertFalse(Arrays.equals(earlierFrame.pixels(), priorFrame.pixels()), "duplicate before switch");
                        ScreenshotCapture.savePNG(earlierFrame, output.resolve("switch-2.png"));
                        ScreenshotCapture.savePNG(priorFrame, output.resolve("switch-1.png"));
                    }
                    if (install >= 0 && frame - install <= 2) {
                        ScreenshotCapture.savePNG(image, output.resolve("switch+" + (frame - install) + ".png"));
                    }
                    if (install >= 0 && frame - install == 2) {
                        for (int i = 0; i < frameTimes.length; i++) {
                            long total = frameTimes[i];
                            System.out.printf("Handoff %s %+d frame %d step %.2fms EGL %.2fms total %.2fms missed %d%n",
                                    next, i - 2, install + i - 2, stepTimes[i] * 1e-6, (total - stepTimes[i]) * 1e-6,
                                    total * 1e-6, total * 60 / 1_000_000_000L);
                        }
                        if (benchmark) {
                            for (int i = 0; i < frameTimes.length; i++) {
                                assertTrue(frameTimes[i] > 0 && frameTimes[i] * 60 < 1_000_000_000L,
                                        "Switch frame " + (i - 2) + " including audio and GL completion missed 60 Hz");
                            }
                        }
                    }
                    earlierFrame = priorFrame;
                    priorFrame = image;
                    ScreenshotCapture.savePNG(image, output.resolve("frame-%03d.png".formatted(frame)));
                    // Green Hill can use fewer than two whole palette lines. A
                    // surviving HUD over a black or empty playfield is still a failure.
                    int[] picture = image.pixels();
                    assertTrue(Arrays.stream(picture, 56 * image.width(), picture.length)
                            .filter(pixel -> (pixel & 0xFFFFFF) != 0).count() > picture.length / 2,
                            "dark playfield at " + frame);
                    assertTrue(Arrays.stream(picture, 56 * image.width(), picture.length)
                            .distinct().limit(17).count() > 16, "empty playfield at " + frame);
                }
                if (install < 0) {
                    assertTrue(frame < 240, "runway did not complete");
                    assertSame(original, SessionManager.getCurrentGameplayMode());
                    assertSame(originalAtlas, GameServices.graphics().getPatternAtlas());
                    assertSame(originalAudio, audio.getAudioProfile());
                    assertSame(originalRom, GameServices.rom().getRom());
                } else if (frame == install) {
                    assertNotSame(original, SessionManager.getCurrentGameplayMode());
                    assertNotSame(originalAtlas, GameServices.graphics().getPatternAtlas());
                    assertNotSame(originalAudio, audio.getAudioProfile());
                    assertNotSame(originalRom, GameServices.rom().getRom());
                    assertEquals(next, GameServices.module().getGameId());
                    assertEquals(1, GameServices.level().preparedLevelInstallCount());
                    assertEquals(target.apparentAct(), GameServices.level().getApparentAct());
                    var arrived = session.player();
                    assertEquals(destination.centreX(), arrived.getCentreX());
                    assertEquals(destination.centreY(), arrived.getCentreY());
                    assertEquals(dx, arrived.getCentreX() - GameServices.camera().getXCopy());
                    assertEquals(dy, arrived.getCentreY() - GameServices.camera().getYCopy());
                    assertEquals(speed, arrived.getGSpeed());
                    assertEquals(17, arrived.getRingCount());
                    assertEquals(ShieldType.BASIC, arrived.getShieldType());
                    assertNotNull(GameServices.module().getObjectArtProvider().getSheet(ObjectArtKeys.SHIELD));
                } else if (locked && frame - install > 22 && attackable(bossType) != null) {
                    ScreenshotCapture.savePNG(session.render(), output.resolve("arena.png"));
                    return;
                }
            }
            fail("No attackable " + bossType.getSimpleName() + " at " + GameServices.camera().getX());
        }
    }

    private static AbstractBossInstance attackable(Class<? extends AbstractBossInstance> type) {
        var camera = GameServices.camera();
        for (var object : GameServices.level().getObjectManager().getActiveObjects()) {
            if (type.isInstance(object) && object instanceof AbstractBossInstance boss
                    && boss.getCollisionFlags() != 0 && boss.getX() >= camera.getX()
                    && boss.getX() < camera.getX() + 320 && boss.getY() >= camera.getY() + 24
                    && boss.getY() < camera.getY() + 224) return boss;
        }
        return null;
    }

    private static void step(GameplayCaptureSession session, int held) {
        session.step(new Bk2FrameInput(GameServices.level().getFrameCounter(), held, 0, false, ""));
        GameServices.audio().presentFrame(PresentationMode.FORWARD);
    }
}
