package com.openggf;

import com.openggf.control.LogicalInputSnapshot;
import com.openggf.data.Rom;
import com.openggf.game.GameId;
import com.openggf.game.GameModule;
import com.openggf.game.GameServices;
import com.openggf.game.mutators.TransientMutatorPolicyAccess;
import com.openggf.game.palette.PaletteSurface;
import com.openggf.game.save.SaveSessionContext;
import com.openggf.game.save.SelectedTeam;
import com.openggf.game.session.GameplayRunPolicy;
import com.openggf.game.session.SessionManager;
import com.openggf.game.session.WorldSessionPolicyAccess;
import com.openggf.game.sonic3k.Sonic3kGameModule;
import com.openggf.game.sonic3k.Sonic3kObjectArtKeys;
import com.openggf.game.sonic3k.mutators.NativeEncounterPaletteAccess;
import com.openggf.game.sonic3k.mutators.NativeMutatorRuntime;
import com.openggf.game.sonic3k.objects.NativeGhostEncounterObjectInstance;
import com.openggf.graphics.AppearancePalettes;
import com.openggf.graphics.GraphicsManager;
import com.openggf.graphics.PaletteFadePresentation;
import com.openggf.graphics.PaletteUploadPresentation;
import com.openggf.graphics.PatternAtlas;
import com.openggf.graphics.PreparedLevelGraphics;
import com.openggf.graphics.RenderContext;
import com.openggf.graphics.ScopedPaletteGraphicsAccess;
import com.openggf.graphics.color.DisplayColorConverter;
import com.openggf.graphics.color.DisplayColorExpansion;
import com.openggf.graphics.color.DisplayColorProfile;
import com.openggf.level.HostedGameHandoff;
import com.openggf.level.Level;
import com.openggf.level.LevelSceneActAccess;
import com.openggf.level.Palette;
import com.openggf.level.Pattern;
import com.openggf.level.PreparedLevelWorkerTestSync;
import com.openggf.mods.ModRuntimeFindingStore;
import com.openggf.mods.ModStateSaveResult;
import com.openggf.mods.code.ModBackedGamePatch;
import com.openggf.mods.code.ModContextTestAccess;
import com.openggf.mods.code.ModFaultBoundary;
import com.openggf.mods.mutators.EncounterPolicy;
import com.openggf.mods.mutators.MutatorCapability;
import com.openggf.mods.mutators.MutatorDefinition;
import com.openggf.mods.mutators.MutatorScope;
import com.openggf.mods.mutators.TemporaryMutatorState;
import com.openggf.mods.run.RunArea;
import com.openggf.mods.run.RunHandle;
import com.openggf.mods.run.RunSpec;
import com.openggf.net.identity.PlayerAppearance;
import com.openggf.sprites.art.SpriteArtSet;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.sprites.render.PlayerSpriteRenderer;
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
import java.util.Map;
import java.util.OptionalInt;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicReference;

import static com.openggf.sprites.playable.AbstractPlayableSprite.INPUT_RIGHT;
import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;
import static org.lwjgl.opengl.GL11.*;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * A prepared level owns its colours, fade generations, roster and bank reservations.
 * Check the live GPU before and after publication, including cancellation and failed callbacks.
 */
class TestPreparedLevelPaletteDeferral {

    @Test
    void offThreadPreparedPaletteOperationsDeferUntilRenderThreadInstall() throws Exception {
        try (var ignored = PresentationOffscreenTestContext.openConfigured(
                16, 16, PresentationOffscreenTestContext.LegacyProfile.ENGINE_CORE)) {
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
                int[][] expectedNormalArgb = {
                        expectedPaletteArgb(graphics, preparedNormal[0]),
                        expectedPaletteArgb(graphics, preparedNormal[1]),
                        expectedPaletteArgb(graphics, preparedNormal[2]),
                        expectedPaletteArgb(graphics, preparedEventOverride)
                };
                int[] expectedWaterLine0Argb = expectedPaletteArgb(graphics, preparedWater[0]);

                var reservation = new PreparedLevelGraphics.Reservation(graphics);
                var workerFailure = new AtomicReference<Throwable>();
                var appearanceDuringBuild = new AtomicReference<AppearancePalettes.Block>();
                var contextDuringBuild = new AtomicReference<RenderContext>();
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
                            AppearancePalettes.Block block = AppearancePalettes.acquire(
                                    graphics, null, 0, solidPalette(0xE0, 0x20, 0x20), true,
                                    solidPalette(0x20, 0xE0, 0xE0), 0x0002);
                            assertNotNull(block);
                            assertEquals(preparedNormal[0].red(2), block.composedLine(0).red(2));
                            assertEquals(preparedNormal[1].green(2), block.composedLine(1).green(2));
                            appearanceDuringBuild.set(block);
                            contextDuringBuild.set(block.context());
                            assertThrows(IllegalStateException.class,
                                    () -> graphics.setDisplayColorProfile(DisplayColorProfile.MD_ANALOG));
                            assertThrows(IllegalStateException.class,
                                    () -> graphics.setDisplayColorExpansion(DisplayColorExpansion.LIMITED));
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
                    assertNotNull(appearanceDuringBuild.get(),
                            "appearance acquisition during preparation must succeed via CPU bookkeeping");
                    assertNotNull(contextDuringBuild.get(),
                            "appearance block must bind its private RenderContext without touching GL off-thread");
                    assertEquals(GL_NO_ERROR, glGetError());

                    // Before commit, the live outgoing palette texture and displayed copy must be untouched.
                    assertEquals(4, RenderContext.getTotalPaletteLines());
                    assertEquals(liveTextureId, graphics.getCombinedPaletteTextureId());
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
                    stageAndClaim(prepared);
                    prepared.install(() -> { });

                    assertEquals(GL_NO_ERROR, glGetError());
                    assertSame(contextDuringBuild.get(), appearanceDuringBuild.get().context());
                    Integer installedTextureId = graphics.getCombinedPaletteTextureId();
                    assertNotNull(installedTextureId, "combined palette texture must be uploaded on install");
                    Integer installedWaterId = graphics.getUnderwaterPaletteTextureId();
                    assertNotNull(installedWaterId,
                            "prepared underwater palette texture must be uploaded on install");

                    int[][] installedGpu = readGpuPaletteLinesArgb(installedTextureId, 4);
                    for (int line = 0; line < 4; line++) {
                        assertArrayEquals(expectedNormalArgb[line], installedGpu[line],
                                "installed GPU palette line " + line + " mismatch");
                        assertArrayEquals(expectedNormalArgb[line],
                                PaletteUploadPresentation.copyDisplayedPaletteArgb(graphics, line),
                                "installed displayed palette line " + line + " mismatch");
                    }
                    int[][] installedWaterGpu = readGpuPaletteLinesArgb(installedWaterId, 4);
                    assertArrayEquals(expectedWaterLine0Argb, installedWaterGpu[0],
                            "prepared underwater palette must upload authoritatively on install");
                    // Replacing the world must retire its frozen water inputs even
                    // when the request arrives on a worker with no GL context.
                    var nextWorld = new Object();
                    runOnWorker(() -> {
                        ScopedPaletteGraphicsAccess.bindWorld(graphics, nextWorld);
                        return null;
                    });
                    int height = RenderContext.getTotalPaletteLines();
                    RenderContext.createSidekickContext(GameId.S2);
                    assertWaterHeightOnReveal(graphics, height);
                    graphics.cacheUnderwaterPaletteTexture(preparedWater, preparedNormal[0]);
                    PaletteUploadPresentation.release(graphics);
                    runOnWorker(() -> {
                        ScopedPaletteGraphicsAccess.leaveAssembly(graphics, scopedWorld);
                        return null;
                    });
                    RenderContext.createSidekickContext(GameId.S2);
                    height = RenderContext.getTotalPaletteLines();
                    assertWaterHeightOnReveal(graphics, height);
                    runOnWorker(() -> {
                        ScopedPaletteGraphicsAccess.leaveAssembly(graphics, nextWorld);
                        return null;
                    });
                    RenderContext.createSidekickContext(GameId.S2);
                    assertWaterHeightOnReveal(graphics, height);
                    appearanceDuringBuild.get().release();
                } finally {
                    prepared.discard();
                }
            } finally {
                graphics.cleanup();
                RenderContext.reset();
            }
        }
    }

    @Test
    void publishAdoptsThePrivateRosterAndBothFadeGenerations() throws Exception {
        try (var ignored = PresentationOffscreenTestContext.openConfigured(
                16, 16, PresentationOffscreenTestContext.LegacyProfile.ENGINE_CORE)) {
            RenderContext.reset();
            var graphics = new GraphicsManager();
            graphics.setHeadlessMode(false);
            graphics.setGlInitialized(true);
            try {
                graphics.cachePatternTexture(new Pattern(), 0);
                var outgoing = RenderContext.getOrCreateDonor(GameId.S1);
                var oldTeam = RenderContext.createSidekickContext(GameId.S1);
                Palette red = solidPalette(0xE0, 0x20, 0x20);
                Palette blue = solidPalette(0x20, 0x20, 0xE0);
                var displayed = new PaletteUploadPresentation.DisplayedFade(
                        PaletteFadePresentation.Mode.TO_BLACK, 1, 1, true);
                var reservation = new PreparedLevelGraphics.Reservation(graphics);
                var prepared = runOnWorker(() -> reservation.prepare(() -> {
                    graphics.cachePatternTexture(new Pattern(), 0);
                    graphics.cachePaletteTexture(red, 0);
                    RenderContext.getOrCreateDonor(GameId.S2).setPalette(0, blue);
                    RenderContext.createSidekickContext(GameId.S3K).setUnderwaterPalette(1, red);
                    RenderContext.uploadDonorPalettes(graphics);
                    PaletteUploadPresentation.publishAndLatch(graphics);
                    graphics.setPaletteFadePresentation(displayed.mode(), 3, 1);
                    PaletteUploadPresentation.restoreDisplayedFade(graphics, displayed);
                }));
                try {
                    assertEquals(List.of(outgoing), List.copyOf(RenderContext.getDonorContexts()));
                    assertEquals(List.of(oldTeam), List.copyOf(RenderContext.getSidekickContexts()));
                    assertFalse(PaletteUploadPresentation.displayedFade(graphics).isActive());
                    stageAndClaim(prepared);
                    prepared.install(() -> { });
                    var donors = RenderContext.getDonorContexts();
                    var sidekicks = RenderContext.getSidekickContexts();
                    assertEquals(GameId.S2, donors.iterator().next().getGameId());
                    assertEquals(GameId.S3K, sidekicks.iterator().next().getGameId());
                    assertSame(red, RenderContext.getUnderwaterPaletteForEffectiveLine(9));

                    assertEquals(displayed, PaletteUploadPresentation.captureDisplayedFade(graphics));
                    assertEquals(3, graphics.getPaletteFadePresentation().steps());
                    int texture = graphics.getCombinedPaletteTextureId();
                    int[][] first = readGpuPaletteLinesArgb(texture, 5);
                    assertArrayEquals(expectedPaletteArgb(graphics, blue), first[4]);
                    PaletteUploadPresentation.publishAndLatch(graphics);
                    assertEquals(new PaletteUploadPresentation.DisplayedFade(displayed.mode(), 3, 1, false),
                            PaletteUploadPresentation.captureDisplayedFade(graphics));
                    assertNotEquals(first[0][1], readGpuPaletteLinesArgb(texture, 1)[0][1]);
                    // Iterators and returned collections must survive later bookings and resets.
                    RenderContext.getOrCreateDonor(GameId.S1);
                    RenderContext.clearSidekickContexts();
                    assertEquals(1, donors.size());
                    assertEquals(1, sidekicks.size());
                    assertEquals(GL_NO_ERROR, glGetError());
                } finally {
                    prepared.discard();
                }
            } finally {
                graphics.cleanup();
                RenderContext.reset();
            }
        }
    }

    @Test
    void liveCommitWritesFollowPaletteAdoptionAndWin() throws Exception {
        try (var ignored = PresentationOffscreenTestContext.openConfigured(
                16, 16, PresentationOffscreenTestContext.LegacyProfile.ENGINE_CORE)) {
            RenderContext.reset();
            var graphics = new GraphicsManager();
            graphics.setHeadlessMode(false);
            graphics.setGlInitialized(true);
            try {
                graphics.cachePatternTexture(new Pattern(), 0);
                Palette preparedLine0 = solidPalette(0xE0, 0x20, 0x20);
                Palette liveCommitLine0 = solidPalette(0x20, 0xE0, 0x40);
                var reservation = new PreparedLevelGraphics.Reservation(graphics);
                PreparedLevelGraphics prepared = runOnWorker(() -> reservation.prepare(() -> {
                    graphics.cachePatternTexture(new Pattern(), 0);
                    graphics.cachePaletteTexture(preparedLine0, 0);
                    graphics.setPaletteFadePresentation(
                            PaletteFadePresentation.Mode.FROM_BLACK, 5, PaletteFadePresentation.ALL_LINES);
                }));
                try {
                    stageAndClaim(prepared);
                    prepared.install(() -> {
                        assertTrue(graphics.getPaletteFadePresentation().isActive());
                        graphics.clearPaletteFadePresentation();
                        graphics.cachePaletteTexture(liveCommitLine0, 0);
                    });

                    assertEquals(GL_NO_ERROR, glGetError());
                    assertFalse(graphics.getPaletteFadePresentation().isActive(),
                            "art.install must not overwrite a fade cleared after clearPaletteTextures");
                    int[] expected = expectedPaletteArgb(graphics, liveCommitLine0);
                    assertArrayEquals(expected,
                            readGpuPaletteLinesArgb(graphics.getCombinedPaletteTextureId(), 4)[0],
                            "art.install must not overwrite a palette written after clearPaletteTextures");
                    assertArrayEquals(expected,
                            PaletteUploadPresentation.copyDisplayedPaletteArgb(graphics, 0),
                            "displayed palette copy must retain the newer live commit write");
                } finally {
                    prepared.discard();
                }
            } finally {
                graphics.cleanup();
                RenderContext.reset();
            }
        }
    }

    @Test
    void deferredAppearanceAndScopedBankReleasesReplayOnDiscardWithoutLeakingBanks() throws Exception {
        try (var ignored = PresentationOffscreenTestContext.openConfigured(
                16, 16, PresentationOffscreenTestContext.LegacyProfile.ENGINE_CORE)) {
            RenderContext.reset();
            var graphics = new GraphicsManager();
            graphics.setHeadlessMode(false);
            graphics.setGlInitialized(true);
            try {
                graphics.cachePatternTexture(new Pattern(), 0);
                Palette stock = solidPalette(0x20, 0x40, 0xE0);
                Palette override = solidPalette(0xE0, 0x20, 0x20);
                graphics.cachePaletteTexture(stock, 0);
                Palette[] scopedLines = {stock, stock, stock, stock};

                // Exhaust all 15 bounded banks (lines 4..63): 1 AppearancePalettes block,
                // 1 ScopedPaletteGraphicsAccess bank, and 13 held filler banks.
                AppearancePalettes.Block releasedAppearance = AppearancePalettes.acquire(
                        graphics, null, 0, stock, true, override, 0x0002);
                assertNotNull(releasedAppearance);
                Object releasedScopedOwner = new Object();
                ScopedPaletteGraphicsAccess.Bank releasedScoped = ScopedPaletteGraphicsAccess.acquire(
                        graphics, releasedScopedOwner, scopedLines);
                List<Object> fillerOwners = new ArrayList<>();
                List<ScopedPaletteGraphicsAccess.Bank> fillerBanks = new ArrayList<>();
                for (int i = 0; i < 13; i++) {
                    Object owner = new Object();
                    fillerOwners.add(owner);
                    fillerBanks.add(ScopedPaletteGraphicsAccess.acquire(graphics, owner, scopedLines));
                }
                try {
                    // Confirm every bounded bank is now occupied.
                    assertNull(AppearancePalettes.acquire(graphics, null, 0, stock, true, override, 0x0002),
                            "all 15 bounded banks must be occupied before rehearsal");
                    assertThrows(IllegalStateException.class,
                            () -> ScopedPaletteGraphicsAccess.acquire(graphics, new Object(), scopedLines));

                    // Release both handles during a prepared build (off-thread) and discard the build.
                    var reservation = new PreparedLevelGraphics.Reservation(graphics);
                    PreparedLevelGraphics discarded = runOnWorker(() -> reservation.prepare(() -> {
                        graphics.cachePatternTexture(new Pattern(), 0);
                        releasedAppearance.release();
                        ScopedPaletteGraphicsAccess.release(releasedScoped, releasedScopedOwner);
                    }));
                    discarded.discard();
                    assertEquals(GL_NO_ERROR, glGetError());

                    // Both freed banks must now be reusable on the render thread.
                    AppearancePalettes.Block reacquiredAppearance = AppearancePalettes.acquire(
                            graphics, null, 0, stock, true, override, 0x0002);
                    assertNotNull(reacquiredAppearance,
                            "AppearancePalettes bank leaked when prepared build was discarded");
                    Object reacquiredScopedOwner = new Object();
                    ScopedPaletteGraphicsAccess.Bank reacquiredScoped = ScopedPaletteGraphicsAccess.acquire(
                            graphics, reacquiredScopedOwner, scopedLines);
                    assertTrue(ScopedPaletteGraphicsAccess.valid(reacquiredScoped, graphics, reacquiredScopedOwner),
                            "ScopedPaletteGraphicsAccess bank leaked when prepared build was discarded");

                    // Also verify claimed-but-uninstalled discard (e.g. HostedGameHandoff.install
                    // throwing after claim() and before adopting the atlas) still frees both banks.
                    var stagedAtlas = new AtomicReference<PatternAtlas>();
                    PreparedLevelGraphics claimedUninstalled = runOnWorker(() -> reservation.prepare(() -> {
                        graphics.cachePatternTexture(new Pattern(), 0);
                        stagedAtlas.set(graphics.getPatternAtlas());
                        reacquiredAppearance.release();
                        ScopedPaletteGraphicsAccess.release(reacquiredScoped, reacquiredScopedOwner);
                    }));
                    stageAndClaim(claimedUninstalled);
                    assertThrows(IllegalStateException.class, () -> runOnWorker(() -> {
                        claimedUninstalled.discard();
                        return null;
                    }));
                    assertTrue(stagedAtlas.get().isInitialized());
                    claimedUninstalled.discard();
                    assertFalse(stagedAtlas.get().isInitialized(), "failed worker cleanup must allow a GL retry");
                    assertEquals(GL_NO_ERROR, glGetError());

                    AppearancePalettes.Block afterClaimedDiscardAppearance = AppearancePalettes.acquire(
                            graphics, null, 0, stock, true, override, 0x0002);
                    assertNotNull(afterClaimedDiscardAppearance,
                            "AppearancePalettes bank leaked when a claimed-but-uninstalled build was discarded");
                    Object afterClaimedDiscardOwner = new Object();
                    ScopedPaletteGraphicsAccess.Bank afterClaimedDiscardScoped = ScopedPaletteGraphicsAccess.acquire(
                            graphics, afterClaimedDiscardOwner, scopedLines);
                    assertTrue(ScopedPaletteGraphicsAccess.valid(
                                    afterClaimedDiscardScoped, graphics, afterClaimedDiscardOwner),
                            "ScopedPaletteGraphicsAccess bank leaked when a claimed-but-uninstalled build was discarded");

                    // A second handle for the same lease may arrive late, even after
                    // the next render-thread admission reused the exact row number.
                    var stale = ScopedPaletteGraphicsAccess.acquire(graphics, afterClaimedDiscardOwner, scopedLines);
                    int previousRow = ScopedPaletteGraphicsAccess.base(stale, graphics, afterClaimedDiscardOwner);

                    // Verify off-thread discard AND off-thread release outside BUILD (simulating
                    // HostedGameHandoff.retire's late build closing its session on the worker
                    // thread) neither touch GL off-thread nor throw nor leak banks.
                    runOnWorker(() -> {
                        PreparedLevelGraphics lateRetired = reservation.prepare(() -> {
                            graphics.cachePatternTexture(new Pattern(), 0);
                        });
                        lateRetired.discard();
                        // Release outside BUILD on the worker thread (like NativeEncounterPalettes.clear
                        // during prepared.session().close() in CompletableFuture.thenAccept).
                        afterClaimedDiscardAppearance.release();
                        ScopedPaletteGraphicsAccess.release(afterClaimedDiscardScoped, afterClaimedDiscardOwner);
                        return null;
                    });
                    assertEquals(GL_NO_ERROR, glGetError());

                    assertTrue(ScopedPaletteGraphicsAccess.valid(stale, graphics, afterClaimedDiscardOwner),
                            "a worker cannot free the rows before the render thread clears them");
                    AppearancePalettes.Block afterOffThreadDiscardAppearance = AppearancePalettes.acquire(
                            graphics, null, 0, stock, true, override, 0x0002);
                    assertNotNull(afterOffThreadDiscardAppearance,
                            "AppearancePalettes bank leaked after off-thread late-build discard");
                    Object afterOffThreadDiscardOwner = new Object();
                    ScopedPaletteGraphicsAccess.Bank afterOffThreadDiscardScoped = ScopedPaletteGraphicsAccess.acquire(
                            graphics, afterOffThreadDiscardOwner, scopedLines);
                    assertTrue(ScopedPaletteGraphicsAccess.valid(
                                    afterOffThreadDiscardScoped, graphics, afterOffThreadDiscardOwner),
                            "ScopedPaletteGraphicsAccess bank leaked after off-thread late-build discard");

                    assertEquals(previousRow, ScopedPaletteGraphicsAccess.base(
                            afterOffThreadDiscardScoped, graphics, afterOffThreadDiscardOwner));
                    runOnWorker(() -> {
                        ScopedPaletteGraphicsAccess.release(stale, afterClaimedDiscardOwner);
                        return null;
                    });
                    PaletteUploadPresentation.release(graphics);
                    var rows = readGpuPaletteLinesArgb(graphics.getCombinedPaletteTextureId(), 64);
                    assertArrayEquals(expectedPaletteArgb(graphics, stock), rows[previousRow]);
                    assertEquals(expectedPaletteArgb(graphics, override)[1],
                            rows[afterOffThreadDiscardAppearance.context().getPaletteLineBase()][1]);

                    // Also verify an aborted prepare() that throws does not leak its deferred releases.
                    RuntimeException expectedAbort = assertThrows(RuntimeException.class,
                            () -> runOnWorker(() -> {
                                reservation.prepare(() -> {
                                    afterOffThreadDiscardAppearance.release();
                                    ScopedPaletteGraphicsAccess.release(
                                            afterOffThreadDiscardScoped, afterOffThreadDiscardOwner);
                                    throw new IllegalStateException("simulated prepare failure");
                                });
                                return null;
                            }));
                    assertTrue(expectedAbort.getMessage().contains("simulated prepare failure"));

                    AppearancePalettes.Block afterAbortAppearance = AppearancePalettes.acquire(
                            graphics, null, 0, stock, true, override, 0x0002);
                    assertNotNull(afterAbortAppearance,
                            "AppearancePalettes bank leaked when prepare() threw");
                    Object afterAbortOwner = new Object();
                    ScopedPaletteGraphicsAccess.Bank afterAbortScoped = ScopedPaletteGraphicsAccess.acquire(
                            graphics, afterAbortOwner, scopedLines);
                    assertTrue(ScopedPaletteGraphicsAccess.valid(afterAbortScoped, graphics, afterAbortOwner),
                            "ScopedPaletteGraphicsAccess bank leaked when prepare() threw");

                    afterAbortAppearance.release();
                    ScopedPaletteGraphicsAccess.release(afterAbortScoped, afterAbortOwner);
                } finally {
                    for (int i = 0; i < fillerBanks.size(); i++) {
                        ScopedPaletteGraphicsAccess.release(fillerBanks.get(i), fillerOwners.get(i));
                    }
                }
            } finally {
                graphics.cleanup();
                RenderContext.reset();
            }
        }
    }

    @Test
    void localPlayerLookDoesNotLatchFailureWhenRefreshedDuringPreparation() throws Exception {
        try (var ignored = PresentationOffscreenTestContext.openConfigured(
                16, 16, PresentationOffscreenTestContext.LegacyProfile.ENGINE_CORE)) {
            RenderContext.reset();
            var graphics = new GraphicsManager();
            graphics.setHeadlessMode(false);
            graphics.setGlInitialized(true);
            try {
                graphics.cachePatternTexture(new Pattern(), 0);
                Palette stock = new Palette();
                stock.getColor(2).fromSegaFormat(0x0E66);
                graphics.cachePaletteTexture(stock, 0);

                PlayerSpriteRenderer body = new PlayerSpriteRenderer(SpriteArtSet.EMPTY, graphics);
                AbstractPlayableSprite player = mock(AbstractPlayableSprite.class);
                when(player.getSpriteRenderer()).thenReturn(body);

                PlayerAppearance redLook = new PlayerAppearance(0x00E,
                        List.of(new PlayerAppearance.Entry(2, 0x00E)));
                LocalPlayerLook look = new LocalPlayerLook();
                look.request(redLook);

                var reservation = new PreparedLevelGraphics.Reservation(graphics);
                PreparedLevelGraphics prepared = runOnWorker(() -> reservation.prepare(() -> {
                    graphics.cachePatternTexture(new Pattern(), 0);
                    look.refresh(player, "sonic", graphics, code -> stock);
                }));
                try {
                    assertEquals(GL_NO_ERROR, glGetError());
                    assertNotNull(body.getRenderContext(),
                            "custom look must reserve its private bank via CPU bookkeeping without failing");
                } finally {
                    prepared.discard();
                }

                // Refreshing after discard must readmit the look in the live world.
                look.refresh(player, "sonic", graphics, code -> stock);
                assertEquals(GL_NO_ERROR, glGetError());
                RenderContext applied = body.getRenderContext();
                assertNotNull(applied, "LocalPlayerLook must not latch failure from preparation");
                assertTrue(applied.getPaletteLineBase() >= RenderContext.LINES_PER_CONTEXT);

                int[][] gpuRows = readGpuPaletteLinesArgb(
                        graphics.getCombinedPaletteTextureId(), applied.getPaletteLineBase() + 1);
                Palette expectedOverride = new Palette();
                expectedOverride.getColor(2).fromSegaFormat(0x00E);
                assertEquals(expectedPaletteArgb(graphics, expectedOverride)[2],
                        gpuRows[applied.getPaletteLineBase()][2],
                        "admitted private appearance row must upload the requested override colour");
                look.clear();
            } finally {
                graphics.cleanup();
                RenderContext.reset();
            }
        }
    }

    @Test
    void deferredLatchedUnderwaterPaletteFlushesWithoutClassCastException() throws Exception {
        try (var ignored = PresentationOffscreenTestContext.openConfigured(
                16, 16, PresentationOffscreenTestContext.LegacyProfile.ENGINE_CORE)) {
            RenderContext.reset();
            var graphics = new GraphicsManager();
            graphics.setHeadlessMode(false);
            graphics.setGlInitialized(true);
            try {
                graphics.cachePatternTexture(new Pattern(), 0);
                Palette normal1 = solidPalette(0xE0, 0x20, 0x20);
                Palette normal2 = solidPalette(0x20, 0xE0, 0x20);
                Palette[] water1 = {
                        solidPalette(0x00, 0x20, 0x80),
                        solidPalette(0x00, 0x40, 0xA0),
                        solidPalette(0x00, 0x60, 0xC0),
                        solidPalette(0x20, 0x80, 0xE0)
                };
                Palette[] water2 = {
                        solidPalette(0x20, 0xA0, 0xC0),
                        solidPalette(0x20, 0xC0, 0xE0),
                        solidPalette(0x40, 0xE0, 0xE0),
                        solidPalette(0x60, 0xE0, 0xE0)
                };
                Palette[] liveWater3 = {
                        solidPalette(0x40, 0x60, 0xE0),
                        solidPalette(0x40, 0x80, 0xE0),
                        solidPalette(0x60, 0xA0, 0xE0),
                        solidPalette(0x80, 0xC0, 0xE0)
                };
                int[] expectedWater2Line0 = expectedPaletteArgb(graphics, water2[0]);
                int[] expectedLiveWater3Line0 = expectedPaletteArgb(graphics, liveWater3[0]);

                var reservation = new PreparedLevelGraphics.Reservation(graphics);
                PreparedLevelGraphics prepared = runOnWorker(() -> reservation.prepare(() -> {
                    graphics.cachePatternTexture(new Pattern(), 0);
                    graphics.cacheUnderwaterPaletteTexture(water1, normal1);
                    PaletteUploadPresentation.publishAndLatch(graphics);
                    graphics.cacheUnderwaterPaletteTexture(water2, normal2);
                }));
                try {
                    stageAndClaim(prepared);
                    prepared.install(() -> { });

                    // Authoritative install uploads the latest prepared underwater palette while
                    // unlatched, then applies the prepared latch state.
                    Integer waterTex = graphics.getUnderwaterPaletteTextureId();
                    assertNotNull(waterTex);
                    assertArrayEquals(expectedWater2Line0, readGpuPaletteLinesArgb(waterTex, 4)[0],
                            "authoritative install must upload the latest prepared underwater palette");

                    // A subsequent latched live underwater write flushes cleanly through
                    // GraphicsManager.replayPendingUnderwaterUpload() without ClassCastException.
                    graphics.cacheUnderwaterPaletteTexture(liveWater3, normal2);
                    PaletteUploadPresentation.release(graphics);
                    assertEquals(GL_NO_ERROR, glGetError());
                    assertArrayEquals(expectedLiveWater3Line0,
                            readGpuPaletteLinesArgb(graphics.getUnderwaterPaletteTextureId(), 4)[0],
                            "latched live underwater palette must flush cleanly after prepared install");
                } finally {
                    prepared.discard();
                }
            } finally {
                graphics.cleanup();
                RenderContext.reset();
            }
        }
    }

    @Test
    @RequiresRom(SonicGame.SONIC_3K)
    void preparedS3kMutatorEncounterAcquiresScopedBankOffThreadAndRetiresCleanlyOffThread() throws Exception {
        File s3kRom = RomTestUtils.ensureSonic3kRomAvailable();
        assumeTrue(PresentationOffscreenTestContext.requested() && s3kRom != null);

        var settings = new GameplayCaptureSession.Settings(400, "sonic", "", "off", null, null, null);
        try (var session = new GameplayCaptureSession(settings, 426)) {
            GameServices.configuration().setSessionOverride(
                    GameId.S3K.romGame().configurationKey(), s3kRom.getAbsolutePath());
            session.boot(s3kRom.toPath(), 0, 0, settings);
            GraphicsManager graphics = GameServices.graphics();
            session.renderFrame();
            assertEquals(GL_NO_ERROR, glGetError());

            var faults = new ModFaultBoundary(Map.of(), new ModRuntimeFindingStore(),
                    owners -> new ModStateSaveResult.Saved(), owners -> { });
            var ghostDef = new MutatorDefinition("ghost", "Ghost", "", MutatorScope.LIVE, MutatorScope.LIVE,
                    List.of(), Set.of(MutatorCapability.ENCOUNTER),
                    options -> List.of(new EncounterPolicy(EncounterPolicy.Kind.GHOST, EncounterPolicy.Side.AHEAD)));
            var rootModule = new Sonic3kGameModule();
            GameModule patched = new ModBackedGamePatch(
                    ModContextTestAccess.freezeWithMutator("test-chaos", "s3k", ghostDef), faults)
                    .apply(rootModule, null);
            GameModule patchedModule = new com.openggf.game.patch.DelegatingGameModule(patched, "chaos-fixture:encounter") {
                @Override public boolean supportsSidekick() { return false; }
                @Override public <T> T getGameService(Class<T> type) {
                    if (type == com.openggf.mods.mutators.MutatorSupportProfile.class) {
                        return type.cast(new com.openggf.mods.mutators.MutatorSupportProfile() {
                            @Override public Set<MutatorCapability> capabilities(int zone, int act) {
                                return Set.of(MutatorCapability.ENCOUNTER);
                            }
                            @Override public boolean supportsPlayer(String key, boolean leader) {
                                return leader && key.equals("sonic");
                            }
                        });
                    }
                    return super.getGameService(type);
                }
            };
            var save = SaveSessionContext.noSave(patchedModule.getGameCode(),
                    new SelectedTeam("sonic", List.of()), 0, 0);
            com.openggf.game.GameModuleRegistry.setCurrent(patchedModule);
            SessionManager.openGameplaySession(rootModule, patchedModule, save);
            var mode = SessionManager.getCurrentGameplayMode();
            mode.beginGameplayRun(GameplayRunPolicy.isolatedAct().withFastRestarts().withoutZoneIntros(), 0, 0);
            com.openggf.game.session.GameplaySessionFactory.attachManagers(mode,
                    com.openggf.game.session.EngineServices.current());
            var team = com.openggf.game.session.GameplayTeamBootstrap.registerActiveTeam(patchedModule,
                    mode.getSpriteManager(), GameServices.configuration());
            mode.getCamera().setFocusedSprite(team.mainSprite());
            var level = mode.getLevelManager();
            level.loadZoneAndAct(0, 0);
            WorldSessionPolicyAccess.onPresentation(mode, LogicalInputSnapshot.neutral(),
                    com.openggf.game.GameplayObservation.Phase.ACTIVE);
            var world = mode.getWorldSession();
            var mutatorState = (TemporaryMutatorState) TransientMutatorPolicyAccess.source(world);
            assertNotNull(mutatorState, "patched S3K world must have TemporaryMutatorState");
            try (var port = mutatorState.open("test-chaos", Set.of(MutatorCapability.ENCOUNTER))) {
                var result = port.activate("ghost", Map.of(), 600);
                assertTrue(result.accepted(), () -> "ghost activation rejected: " + result.reason());
            }
            var runtime = WorldSessionPolicyAccess.getService(world, NativeMutatorRuntime.class);
            assertNotNull(runtime, "patched S3K world must have NativeMutatorRuntime");
            var player = mode.getSpriteManager().getMainPlayable();
            // Place Sonic in open AIZ1 air so NativeEncounterGeometry.ordinary() allows spawning.
            player.setCentreX((short) 0x1600);
            player.setCentreY((short) 0x0280);

            var reservation = new PreparedLevelGraphics.Reservation(graphics);
            int liveLines = RenderContext.getTotalPaletteLines();
            Integer liveTexture = graphics.getCombinedPaletteTextureId();
            int[][] originalRows = readGpuPaletteLinesArgb(liveTexture, liveLines);
            var spawnedBase = new AtomicReference<Integer>(-1);
            PreparedLevelGraphics prepared = runOnWorker(() -> reservation.prepare(() -> {
                graphics.cachePatternTexture(new Pattern(), 0);
                var ctx = LevelFrameContext.from(mode);
                runtime.beforeNativeTick(ctx, LogicalInputSnapshot.neutral());
                var ghost = level.getObjectManager().getActiveObjects().stream()
                        .filter(NativeGhostEncounterObjectInstance.class::isInstance)
                        .findFirst()
                        .orElse(null);
                assertNotNull(ghost, "SOZ ghost encounter must spawn during prepared load (scoped bank must not throw)");
                spawnedBase.set(NativeEncounterPaletteAccess.base(
                        level.getObjectManager().getObjectServices(), ghost, Sonic3kObjectArtKeys.SOZ_GHOSTS));
            }));

            assertTrue(spawnedBase.get() >= RenderContext.LINES_PER_CONTEXT,
                    "SOZ_GHOSTS encounter must reserve a valid scoped palette bank during preparation");
            assertEquals(GL_NO_ERROR, glGetError());

            // A native encounter in a cancelled build must not even reserve the
            // live rows. Finishing an outgoing V-int cannot make the ghost visible.
            PaletteUploadPresentation.release(graphics);
            assertEquals(liveLines, RenderContext.getTotalPaletteLines());
            assertEquals(liveTexture, graphics.getCombinedPaletteTextureId());
            assertArrayEquals(originalRows, readGpuPaletteLinesArgb(liveTexture, liveLines));
            runOnWorker(() -> {
                prepared.discard();
                runtime.retire();
                return null;
            });
            PaletteUploadPresentation.release(graphics);
            assertEquals(liveLines, RenderContext.getTotalPaletteLines());
            assertArrayEquals(originalRows, readGpuPaletteLinesArgb(liveTexture, liveLines));
            assertEquals(GL_NO_ERROR, glGetError());
        }
    }

    @Test
    void preparedInstallUploadsSnapshotButRetainsLiveOwnerForPostInstallFades() throws Exception {
        try (var ignored = PresentationOffscreenTestContext.openConfigured(
                16, 16, PresentationOffscreenTestContext.LegacyProfile.ENGINE_CORE)) {
            RenderContext.reset();
            var graphics = new GraphicsManager();
            graphics.setHeadlessMode(false);
            graphics.setGlInitialized(true);
            try {
                graphics.cachePatternTexture(new Pattern(), 0);
                Palette liveLine0 = solidPalette(0xE0, 0x20, 0x20);
                Palette liveLine1 = solidPalette(0x20, 0xE0, 0x20);
                int[] initialLine0Argb = expectedPaletteArgb(graphics, liveLine0);
                int[] initialLine1Argb = expectedPaletteArgb(graphics, liveLine1);

                var reservation = new PreparedLevelGraphics.Reservation(graphics);
                PreparedLevelGraphics prepared = runOnWorker(() -> reservation.prepare(() -> {
                    graphics.cachePatternTexture(new Pattern(), 0);
                    graphics.cachePaletteTexture(liveLine0, 0);
                    PaletteUploadPresentation.cacheLevelPalette(graphics, liveLine1, 1);
                }));
                try {
                    stageAndClaim(prepared);
                    prepared.install(() -> { });

                    Integer tex = graphics.getCombinedPaletteTextureId();
                    assertNotNull(tex);
                    int[][] initialGpu = readGpuPaletteLinesArgb(tex, 4);
                    assertArrayEquals(initialLine0Argb, initialGpu[0]);
                    assertArrayEquals(initialLine1Argb, initialGpu[1]);

                    // Mutate the owner's live Palettes in-place AFTER installation without calling
                    // cachePaletteTexture again, then trigger a fade round-trip that re-uploads
                    // from lastCachedPaletteLines.
                    overwritePalette(liveLine0, 0x40, 0x80, 0xE0);
                    overwritePalette(liveLine1, 0xE0, 0x80, 0x40);
                    int[] updatedLine0Argb = expectedPaletteArgb(graphics, liveLine0);
                    int[] updatedLine1Argb = expectedPaletteArgb(graphics, liveLine1);

                    graphics.setPaletteFadePresentation(
                            PaletteFadePresentation.Mode.FROM_BLACK, 1, PaletteFadePresentation.ALL_LINES);
                    graphics.clearPaletteFadePresentation();
                    assertEquals(GL_NO_ERROR, glGetError());

                    int[][] afterFadeGpu = readGpuPaletteLinesArgb(graphics.getCombinedPaletteTextureId(), 4);
                    assertArrayEquals(updatedLine0Argb, afterFadeGpu[0],
                            "post-install fade re-upload must read live immediate palette owner, not a frozen snapshot");
                    assertArrayEquals(updatedLine1Argb, afterFadeGpu[1],
                            "post-install fade re-upload must read live latchable palette owner, not a frozen snapshot");
                } finally {
                    prepared.discard();
                }
            } finally {
                graphics.cleanup();
                RenderContext.reset();
            }
        }
    }

    @Test
    @RequiresRom(SonicGame.SONIC_3K)
    void aFailedHostCallbackCannotDiscardTheAlreadyLiveDestination() throws Exception {
        var rom = RomTestUtils.ensureSonic1RomAvailable();
        var destination = RomTestUtils.ensureSonic3kRomAvailable();
        assumeTrue(PresentationOffscreenTestContext.requested() && rom != null && destination != null);
        var settings = new GameplayCaptureSession.Settings(400, "sonic", "", "off", null, null, null);
        var ghz = TestHostedCartridgeHandoff.GHZ;
        var spec = new RunSpec("s1", ghz.zone(), ghz.act(), "sonic",
                GameplayRunPolicy.isolatedAct().withFastRestarts().withoutZoneIntros(),
                RunArea.entryAt(ghz.centreX(), ghz.centreY()));
        var target = new RunHandle.Destination("s3k", new RunHandle.Encounter(5, 1, 1584, 880, 11), 0, 0);
        try (var session = new GameplayCaptureSession(settings, 426)) {
            RunHandle handle = TestHostedCartridgeHandoff.openSource(
                    session, settings, rom, spec, GameId.S3K, destination, new ArrayList<>());
            handle.startRunway(TestHostedCartridgeHandoff.GHZ_STRIP);
            session.renderFrame();
            var graphics = GameServices.graphics();
            var original = graphics.getPatternAtlas();
            assertTrue(handle.prepareEncounter(target));
            TestHostedCartridgeHandoff.dispatch(session, handle, INPUT_RIGHT, true);
            PreparedLevelWorkerTestSync.awaitSubmittedWork();
            for (int tick = 0; tick < 360 && !handle.encounterReady(); tick++) {
                TestHostedCartridgeHandoff.step(session, INPUT_RIGHT);
                session.renderFrame();
            }
            assertTrue(handle.advanceEncounter(target));
            var change = HostedGameHandoff.pending(GameServices.level());
            assertNotNull(change);
            change.publishAudio();
            var stop = new IllegalStateException("host failed after the session switch");
            assertSame(stop, assertThrows(IllegalStateException.class, () -> change.install(mode -> {
                assertSame(mode, SessionManager.getCurrentGameplayMode());
                throw stop;
            })));
            assertEquals(GameId.S3K, GameServices.module().getGameId());
            assertNotSame(original, graphics.getPatternAtlas());
            assertTrue(graphics.getPatternAtlas().isInitialized());
            assertTrue(glIsTexture(graphics.getCombinedPaletteTextureId()));
            assertEquals(GL_NO_ERROR, glGetError());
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
            // A fresh synchronous load arms loc_64DC (sonic3k.asm:7906-7910)'s black entry
            // fade on lines 1-3, whereas a seamless handoff enters already visible. Clear the
            // entry fade so both paths compare their full-brightness CRAM lines.
            GameServices.graphics().clearPaletteFadePresentation();
            session.renderFrame();
            assertEquals(GL_NO_ERROR, glGetError());
            Integer textureId = GameServices.graphics().getCombinedPaletteTextureId();
            assertNotNull(textureId);
            return readGpuPaletteLinesArgb(textureId, 4);
        }
    }

    // A resident water basis expands for a new teammate on the next draw.
    // After that world leaves, the same draw must not rebuild its retired colours.
    private static void assertWaterHeightOnReveal(GraphicsManager graphics, int expected) {
        PaletteUploadPresentation.withoutDisplayedFade(graphics, () -> {
            glBindTexture(GL_TEXTURE_2D, graphics.getUnderwaterPaletteTextureId());
            assertEquals(expected, glGetTexLevelParameteri(GL_TEXTURE_2D, 0, GL_TEXTURE_HEIGHT));
            glBindTexture(GL_TEXTURE_2D, 0);
        });
        assertEquals(GL_NO_ERROR, glGetError());
    }

    private static void stageAndClaim(PreparedLevelGraphics prepared) {
        int ticks = 0;
        while (prepared.stage(8, 16) != PreparedLevelGraphics.Transfer.COMPLETE) {
            assertTrue(++ticks <= 32, "prepared staging did not complete");
        }
        prepared.prepareSpriteTable(() -> { });
        long deadline = System.nanoTime() + 5_000_000_000L;
        while (!prepared.ready() && System.nanoTime() < deadline) {
            Thread.onSpinWait();
        }
        assertTrue(prepared.ready(), "prepared transfer fence did not signal within timeout");
        prepared.claim();
    }

    private static <T> T runOnWorker(java.util.function.Supplier<T> work) throws InterruptedException {
        var result = new AtomicReference<T>();
        var failure = new AtomicReference<Throwable>();
        Thread worker = new Thread(() -> {
            try {
                result.set(work.get());
            } catch (Throwable t) {
                failure.set(t);
            }
        }, "test-prepared-palette-worker");
        worker.start();
        worker.join(15_000L);
        assertFalse(worker.isAlive(), "worker thread timed out");
        if (failure.get() != null) {
            if (failure.get() instanceof RuntimeException runtime) throw runtime;
            if (failure.get() instanceof Error error) throw error;
            throw new RuntimeException(failure.get());
        }
        return result.get();
    }

    private static void overwritePalette(Palette palette, int r, int g, int b) {
        for (int i = 0; i < Palette.PALETTE_SIZE; i++) {
            palette.setColor(i, new Palette.Color((byte) r, (byte) g, (byte) b));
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
