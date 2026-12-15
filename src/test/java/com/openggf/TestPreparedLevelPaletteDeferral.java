package com.openggf;

import com.openggf.game.GameId;
import com.openggf.game.GameServices;
import com.openggf.game.palette.PaletteSurface;
import com.openggf.game.session.GameplayRunPolicy;
import com.openggf.game.session.SessionManager;
import com.openggf.game.sonic3k.S3kPaletteOwners;
import com.openggf.graphics.AppearancePalettes;
import com.openggf.graphics.GraphicsManager;
import com.openggf.graphics.PaletteFadePresentation;
import com.openggf.graphics.PaletteUploadPresentation;
import com.openggf.graphics.PreparedLevelGraphics;
import com.openggf.graphics.RenderContext;
import com.openggf.graphics.ScopedPaletteGraphicsAccess;
import com.openggf.graphics.color.DisplayColorConverter;
import com.openggf.level.Level;
import com.openggf.level.LevelSceneActAccess;
import com.openggf.level.Palette;
import com.openggf.level.Pattern;
import com.openggf.level.PreparedLevelWorkerTestSync;
import com.openggf.mods.run.RunArea;
import com.openggf.mods.run.RunHandle;
import com.openggf.mods.run.RunHost;
import com.openggf.mods.run.RunSpec;
import com.openggf.tests.RomTestUtils;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import com.openggf.tools.GameplayCaptureSession;
import com.openggf.tools.PresentationOffscreenTestContext;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.lwjgl.system.MemoryUtil;

import java.io.File;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;
import java.util.OptionalInt;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicReference;

import static com.openggf.sprites.playable.AbstractPlayableSprite.INPUT_RIGHT;
import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;
import static org.lwjgl.opengl.GL11.*;

/**
 * Behavioural regression tests for off-thread prepared level palette deferral.
 *
 * <p>Verifies that {@code PaletteTextureOwner} defers all GPU palette texture uploads and
 * publication-state writes made on a worker thread (with no OpenGL context current) during
 * {@link PreparedLevelGraphics} assembly, leaves the live outgoing session's palette untouched
 * until installation, and publishes the exact first-frame palette on the render thread when
 * the prepared load commits.
 */
class TestPreparedLevelPaletteDeferral {

    @Test
    void offThreadPreparedPaletteOperationsDeferUntilRenderThreadInstall() throws Exception {
        try (var ignored = PresentationOffscreenTestContext.openConfigured(
                16, 16, PresentationOffscreenTestContext.LegacyProfile.CORE_41)) {
            RenderContext.reset();
            var graphics = new GraphicsManager();
            graphics.setHeadlessMode(false);
            graphics.setGlInitialized(true);
            try {
                graphics.cachePatternTexture(new Pattern(), 0);
                Palette[] outgoing = {
                        solidPalette(0x20, 0x40, 0x60),
                        solidPalette(0x40, 0x60, 0x80),
                        solidPalette(0x60, 0x80, 0xA0),
                        solidPalette(0x80, 0xA0, 0xC0)
                };
                for (int line = 0; line < outgoing.length; line++) {
                    graphics.cachePaletteTexture(outgoing[line], line);
                }
                assertEquals(GL_NO_ERROR, glGetError());
                Integer liveTextureId = graphics.getCombinedPaletteTextureId();
                assertNotNull(liveTextureId);
                int[][] outgoingGpu = readGpuPaletteLinesArgb(liveTextureId, 4);

                Palette[] preparedNormal = {
                        solidPalette(0xE0, 0x20, 0x20),
                        solidPalette(0x20, 0xE0, 0x20),
                        solidPalette(0x20, 0x20, 0xE0),
                        solidPalette(0xE0, 0xE0, 0x20)
                };
                Palette preparedEventOverride = solidPalette(0x20, 0xE0, 0xE0);
                Palette[] preparedWater = {
                        solidPalette(0x00, 0x40, 0xA0),
                        solidPalette(0x00, 0x60, 0xC0),
                        solidPalette(0x00, 0x80, 0xE0),
                        solidPalette(0x20, 0xA0, 0xE0)
                };

                var reservation = new PreparedLevelGraphics.Reservation(graphics);
                var workerFailure = new AtomicReference<Throwable>();
                var appearanceDuringBuild = new AtomicReference<AppearancePalettes.Block>();
                Object scopedWorld = new Object();

                CompletableFuture<PreparedLevelGraphics> preparedFuture = new CompletableFuture<>();
                Thread worker = new Thread(() -> {
                    try {
                        PreparedLevelGraphics built = reservation.prepare(() -> {
                            graphics.cachePatternTexture(new Pattern(), 0);
                            for (int line = 0; line < preparedNormal.length; line++) {
                                graphics.cachePaletteTexture(preparedNormal[line], line);
                            }
                            // Latchable level-event write (the exact path hit by ICZ1 and LRZ3 init)
                            PaletteUploadPresentation.cacheLevelPalette(graphics, preparedEventOverride, 3);
                            // Underwater palette, fade, latch, scoped-world and appearance paths
                            graphics.cacheUnderwaterPaletteTexture(preparedWater, preparedNormal[0]);
                            graphics.setPaletteFadePresentation(
                                    PaletteFadePresentation.Mode.FROM_BLACK, 3, PaletteFadePresentation.ALL_LINES);
                            graphics.clearPaletteFadePresentation();
                            PaletteUploadPresentation.publishAndLatch(graphics);
                            PaletteUploadPresentation.release(graphics);
                            ScopedPaletteGraphicsAccess.bindWorld(graphics, scopedWorld);
                            ScopedPaletteGraphicsAccess.leaveAssembly(graphics, scopedWorld);
                            appearanceDuringBuild.set(AppearancePalettes.acquire(
                                    graphics, null, 0, preparedNormal[0], true, preparedEventOverride, 0x0002));
                        });
                        preparedFuture.complete(built);
                    } catch (Throwable failure) {
                        workerFailure.set(failure);
                        preparedFuture.completeExceptionally(failure);
                    }
                }, "test-prepared-palette-worker");
                worker.start();
                worker.join(15_000L);
                assertFalse(worker.isAlive(), "worker thread timed out");
                assertNull(workerFailure.get(), () -> "unexpected off-thread failure: " + workerFailure.get());
                PreparedLevelGraphics prepared = preparedFuture.join();
                try {
                    assertNull(appearanceDuringBuild.get(),
                            "appearance palette bank admission must not reserve or upload off-thread");
                    assertEquals(GL_NO_ERROR, glGetError());

                    // Before commit, the live outgoing palette texture and displayed copy must be untouched.
                    int[][] stillOutgoingGpu = readGpuPaletteLinesArgb(liveTextureId, 4);
                    for (int line = 0; line < 4; line++) {
                        assertArrayEquals(outgoingGpu[line], stillOutgoingGpu[line],
                                "live GPU palette line " + line + " changed during off-thread preparation");
                        assertArrayEquals(outgoingGpu[line],
                                PaletteUploadPresentation.copyDisplayedPaletteArgb(graphics, line),
                                "live displayed palette line " + line + " changed during off-thread preparation");
                    }
                    assertNull(graphics.getUnderwaterPaletteTextureId(),
                            "underwater palette texture must not be created off-thread");

                    // Stage and commit on the render thread.
                    int ticks = 0;
                    while (prepared.stage(8, 16) != PreparedLevelGraphics.Transfer.COMPLETE) {
                        assertTrue(++ticks <= 32, "prepared staging did not complete");
                    }
                    prepared.prepareSpriteTable(() -> { });
                    while (!prepared.ready()) {
                        Thread.onSpinWait();
                    }
                    prepared.claim();
                    graphics.clearPaletteTextures();
                    prepared.install(() -> { });

                    assertEquals(GL_NO_ERROR, glGetError());
                    Integer installedTextureId = graphics.getCombinedPaletteTextureId();
                    assertNotNull(installedTextureId, "combined palette texture must be uploaded on install");
                    assertNotNull(graphics.getUnderwaterPaletteTextureId(),
                            "deferred underwater palette texture must be uploaded on install");

                    int[][] installedGpu = readGpuPaletteLinesArgb(installedTextureId, 4);
                    Palette[] expectedLines = {
                            preparedNormal[0], preparedNormal[1], preparedNormal[2], preparedEventOverride
                    };
                    for (int line = 0; line < 4; line++) {
                        int[] expected = expectedPaletteArgb(graphics, expectedLines[line]);
                        assertArrayEquals(expected, installedGpu[line],
                                "installed GPU palette line " + line + " mismatch");
                        assertArrayEquals(expected,
                                PaletteUploadPresentation.copyDisplayedPaletteArgb(graphics, line),
                                "installed displayed palette line " + line + " mismatch");
                    }
                } finally {
                    prepared.discard();
                }
            } finally {
                graphics.cleanup();
                RenderContext.reset();
            }
        }
    }

    @ParameterizedTest(name = "GHZ -> {0} (zone {1}, act {2})")
    @CsvSource({
            "ICZ1, 5, 1, 0, 1584, 880, 11, 0, s3k.zoneEvents.paletteLoad, 3, 1",
            "LRZ3, 22, 0, 0, 2432, 876, 25, 128, s3k.lrz.bossFire, 1, 0"
    })
    @RequiresRom(SonicGame.SONIC_3K)
    void preparedCrossGameHandoffToS3kZoneEventsPresentsExactFirstFramePalette(
            String label, int zone, int act, int apparentAct, int centreX, int centreY,
            int musicId, int leadIn, String expectedPaletteOwner, int verifiedLine, int verifiedColor)
            throws Exception {
        File s1Rom = RomTestUtils.ensureSonic1RomAvailable();
        File s3kRom = RomTestUtils.ensureSonic3kRomAvailable();
        assumeTrue(PresentationOffscreenTestContext.requested() && s1Rom != null && s3kRom != null);

        var destination = new RunHandle.Destination(
                "s3k",
                new RunHandle.Encounter(zone, act, centreX, centreY, musicId),
                apparentAct,
                leadIn);

        // 1. Capture the synchronous ground-truth palette on the GL thread for the exact same zone/act/spawn.
        int[][] synchronousGpuPalette = captureSynchronousS3kPalette(s3kRom, zone, act, apparentAct, centreX, centreY);

        // 2. Drive a real cross-game prepared load (GHZ -> destination) off the GL thread via level-load-preparer.
        var settings = new GameplayCaptureSession.Settings(400, "sonic", "", "off", null, null, null);
        var policy = GameplayRunPolicy.isolatedAct().withFastRestarts().withoutZoneIntros();
        var ghz = TestHostedCartridgeHandoff.GHZ;
        var spec = new RunSpec("s1", ghz.zone(), ghz.act(), "sonic", policy,
                RunArea.entryAt(ghz.centreX(), ghz.centreY()));

        try (var session = new GameplayCaptureSession(settings, 426)) {
            List<TestHostedCartridgeHandoff.Start> starts = new ArrayList<>();
            RunHandle handle = TestHostedCartridgeHandoff.openSource(
                    session, settings, s1Rom, spec, GameId.S3K, s3kRom, starts,
                    reason -> fail(label + " hosted run ended unexpectedly: " + reason));
            handle.startRunway(TestHostedCartridgeHandoff.GHZ_STRIP);
            session.renderFrame();

            GraphicsManager graphics = GameServices.graphics();
            assertEquals(GL_NO_ERROR, glGetError());
            Integer ghzTextureId = graphics.getCombinedPaletteTextureId();
            assertNotNull(ghzTextureId, "GHZ palette texture must be resident before preparation");
            int[][] outgoingGhzGpu = readGpuPaletteLinesArgb(ghzTextureId, 4);

            assertTrue(handle.prepareEncounter(destination), label + " prepareEncounter must be accepted");
            TestHostedCartridgeHandoff.dispatch(session, handle, INPUT_RIGHT, true);
            PreparedLevelWorkerTestSync.awaitSubmittedWork();

            // Off-thread assembly on level-load-preparer completed without touching GL or mutating GHZ's live palette.
            assertEquals(GL_NO_ERROR, glGetError());
            int[][] stillGhzGpu = readGpuPaletteLinesArgb(graphics.getCombinedPaletteTextureId(), 4);
            for (int line = 0; line < 4; line++) {
                assertArrayEquals(outgoingGhzGpu[line], stillGhzGpu[line],
                        label + ": outgoing GHZ GPU palette line " + line + " changed while preparing on worker");
            }

            // Stage on the render thread until ready, then reserve and cross the cartridge boundary.
            for (int tick = 0; tick < 360 && !handle.encounterReady(); tick++) {
                TestHostedCartridgeHandoff.step(session, INPUT_RIGHT);
                session.renderFrame();
            }
            assertTrue(handle.encounterReady(), label + " prepared encounter never became ready");
            assertTrue(handle.advanceEncounter(destination), label + " advanceEncounter must accept ready build");

            for (int tick = 0; tick < 600 && GameServices.module().getGameId() != GameId.S3K; tick++) {
                TestHostedCartridgeHandoff.step(session, INPUT_RIGHT);
                session.renderFrame();
            }
            assertEquals(GameId.S3K, GameServices.module().getGameId(),
                    label + " handoff did not commit to S3K");

            // Render the very first S3K frame after commit and inspect the actual GPU palette texture.
            session.renderFrame();
            assertEquals(GL_NO_ERROR, glGetError());

            assertEquals(expectedPaletteOwner,
                    GameServices.paletteOwnershipRegistry().ownerAt(PaletteSurface.NORMAL, verifiedLine, verifiedColor),
                    label + ": zone-event palette owner must be resolved on prepared load");

            Integer s3kTextureId = graphics.getCombinedPaletteTextureId();
            assertNotNull(s3kTextureId, label + ": S3K palette texture must be resident on first frame");
            int[][] preparedGpuPalette = readGpuPaletteLinesArgb(s3kTextureId, 4);
            Level loaded = GameServices.level().getCurrentLevel();
            assertNotNull(loaded);

            for (int line = 0; line < 4; line++) {
                int[] fromLevel = expectedPaletteArgb(graphics, loaded.getPalette(line));
                assertArrayEquals(fromLevel, preparedGpuPalette[line],
                        label + ": first-frame GPU palette line " + line + " does not match loaded level palette");
                assertArrayEquals(fromLevel, PaletteUploadPresentation.copyDisplayedPaletteArgb(graphics, line),
                        label + ": displayed palette copy line " + line + " does not match loaded level palette");
                assertArrayEquals(synchronousGpuPalette[line], preparedGpuPalette[line],
                        label + ": prepared first-frame GPU palette line " + line
                                + " differs from synchronous load");
            }
        }
    }

    private static int[][] captureSynchronousS3kPalette(
            File s3kRom, int zone, int act, int apparentAct, int centreX, int centreY) throws Exception {
        var settings = new GameplayCaptureSession.Settings(400, "sonic", "", "off", null, null, null);
        var policy = GameplayRunPolicy.isolatedAct().withFastRestarts().withoutZoneIntros();
        try (var session = new GameplayCaptureSession(settings, 426)) {
            GameServices.configuration().setSessionOverride(
                    GameId.S3K.romGame().configurationKey(), s3kRom.getAbsolutePath());
            session.boot(s3kRom.toPath(), zone, act, settings);
            SessionManager.getCurrentGameplayMode().beginGameplayRun(policy, zone, act);
            var level = GameServices.level();
            LevelSceneActAccess.prepareSpawn(level, OptionalInt.of(centreX), OptionalInt.of(centreY));
            level.loadZoneAndAct(zone, act);
            com.openggf.level.LevelFrameRuntimeAccess.prepareEncounterEntry(level, apparentAct, centreX, centreY);
            // A fresh synchronous load arms loc_64DC's black entry fade on lines 1-3,
            // whereas a seamless handoff enters already visible. Clear the entry fade
            // so both paths compare their full-brightness CRAM lines.
            GameServices.graphics().clearPaletteFadePresentation();
            session.renderFrame();
            assertEquals(GL_NO_ERROR, glGetError());
            Integer textureId = GameServices.graphics().getCombinedPaletteTextureId();
            assertNotNull(textureId);
            return readGpuPaletteLinesArgb(textureId, 4);
        }
    }

    private static Palette solidPalette(int r, int g, int b) {
        Palette palette = new Palette();
        for (int i = 0; i < Palette.PALETTE_SIZE; i++) {
            palette.setColor(i, new Palette.Color((byte) ((r + i * 2) & 0xEE),
                    (byte) ((g + i * 2) & 0xEE), (byte) ((b + i * 2) & 0xEE)));
        }
        return palette;
    }

    private static int[] expectedPaletteArgb(GraphicsManager graphics, Palette palette) {
        int[] argb = new int[Palette.PALETTE_SIZE];
        int[] rgba = new int[4];
        for (int i = 0; i < Palette.PALETTE_SIZE; i++) {
            DisplayColorConverter.writeRgbBytes(
                    Byte.toUnsignedInt(palette.red(i)),
                    Byte.toUnsignedInt(palette.green(i)),
                    Byte.toUnsignedInt(palette.blue(i)),
                    graphics.getDisplayColorProfile(),
                    graphics.getDisplayColorExpansion(),
                    rgba,
                    0);
            argb[i] = 0xFF000000 | ((rgba[0] & 0xFF) << 16) | ((rgba[1] & 0xFF) << 8) | (rgba[2] & 0xFF);
        }
        return argb;
    }

    private static int[][] readGpuPaletteLinesArgb(int textureId, int lineCount) {
        int height = Math.max(lineCount, RenderContext.getTotalPaletteLines());
        ByteBuffer pixels = MemoryUtil.memAlloc(Palette.PALETTE_SIZE * height * 4);
        try {
            glBindTexture(GL_TEXTURE_2D, textureId);
            glGetTexImage(GL_TEXTURE_2D, 0, GL_RGBA, GL_UNSIGNED_BYTE, pixels);
            glBindTexture(GL_TEXTURE_2D, 0);
            int[][] rows = new int[lineCount][Palette.PALETTE_SIZE];
            for (int line = 0; line < lineCount; line++) {
                for (int color = 0; color < Palette.PALETTE_SIZE; color++) {
                    int offset = (line * Palette.PALETTE_SIZE + color) * 4;
                    int r = Byte.toUnsignedInt(pixels.get(offset));
                    int g = Byte.toUnsignedInt(pixels.get(offset + 1));
                    int b = Byte.toUnsignedInt(pixels.get(offset + 2));
                    rows[line][color] = 0xFF000000 | (r << 16) | (g << 8) | b;
                }
            }
            return rows;
        } finally {
            MemoryUtil.memFree(pixels);
        }
    }
}
