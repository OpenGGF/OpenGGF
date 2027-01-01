package com.openggf.sprites.render;

import com.openggf.game.resources.DynamicArtDecisionOwner;
import com.openggf.game.resources.DynamicArtLifecycleService;
import com.openggf.game.resources.PlayerArtTransferPlan;
import com.openggf.game.resources.PlcFrameLifecycleCoordinator;
import com.openggf.game.resources.PlcLifecyclePhase;
import com.openggf.game.resources.PlcLifecycleService;
import com.openggf.game.rules.DynamicArtDmaServiceModel;
import com.openggf.graphics.GraphicsManager;
import com.openggf.graphics.OrthoMatrix;
import com.openggf.graphics.RenderContext;
import com.openggf.graphics.SpritePresentation;
import com.openggf.level.Palette;
import com.openggf.level.Pattern;
import com.openggf.level.render.SpriteDplcFrame;
import com.openggf.level.render.SpriteMappingFrame;
import com.openggf.level.render.SpriteMappingPiece;
import com.openggf.level.render.TileLoadRequest;
import com.openggf.sprites.art.SpriteArtSet;
import com.openggf.tools.PresentationOffscreenTestContext;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.Isolated;
import org.lwjgl.system.MemoryStack;

import java.util.List;

import static com.openggf.platform.gl.GL.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@Isolated
class TestPlayerResidentBanksExternalPublication {
    private static final int BASE = 0x780;
    private static Pattern color(int value) {
        var pattern = new Pattern();
        for (int y = 0; y < 8; y++) for (int x = 0; x < 8; x++) pattern.setPixel(x, y, (byte) value);
        return pattern;
    }
    private static SpriteArtSet art() {
        var frame = new SpriteMappingFrame(List.of(
                new SpriteMappingPiece(0, 0, 1, 1, 0, false, false, 0)));
        var shifted = new SpriteMappingFrame(List.of(
                new SpriteMappingPiece(8, 0, 1, 1, 0, false, false, 0)));
        return new SpriteArtSet(new Pattern[]{color(3), color(5)}, List.of(frame, shifted, frame),
                List.of(new SpriteDplcFrame(List.of(new TileLoadRequest(0, 1))),
                        new SpriteDplcFrame(List.of(new TileLoadRequest(1, 1))),
                        new SpriteDplcFrame(List.of())),
                0, BASE, 1, 1, null, null);
    }

    @Test
    void firstDrawUsesTheStagedMappingBeforeItsTransferIsPublished() {
        var plan = new com.openggf.game.sonic1.Sonic1GameModule()
                .getGameService(PlayerArtTransferPlan.class);
        var lifecycle = new DynamicArtLifecycleService(plan);
        lifecycle.beginRun();
        var renderer = new PlayerSpriteRenderer(art(), new GraphicsManager());
        var owner = new DynamicArtDecisionOwner(lifecycle, "sonic", renderer);

        owner.observe(1);
        renderer.drawFrame(1, 0, 0, false, false);
        assertEquals(5, PlayerResidentBanks.capture(renderer).tiles()[0].getPixel(0, 0));
    }

    @Test void claimedBanksRejectOrdinaryInitializationRuntimeDecisionsAndImplicitDrawLoads() {
        var graphics = mock(GraphicsManager.class); when(graphics.isGlInitialized()).thenReturn(true);
        var art = art(); var renderer = new PlayerSpriteRenderer(art, graphics);
        PlayerResidentBanks.claim(renderer);
        renderer.ensureCached(graphics);
        verify(graphics, never()).cachePatternTexture(any(), anyInt());
        PlayerResidentBanks.load(renderer, art.dplcFrames().getFirst(), art.artTiles());
        assertEquals(3, PlayerResidentBanks.capture(renderer).tiles()[0].getPixel(0, 0));
        clearInvocations(graphics);
        renderer.applyRuntimeArtUpdate(1, new DynamicArtLifecycleService.ArtUpdate(true, 1,
                List.of(new TileLoadRequest(1, 1))));
        renderer.applyRuntimeArtUpdate(1, new DynamicArtLifecycleService.ArtUpdate(true, -1, List.of()));
        SpritePresentation.withSubject(graphics, SpritePresentation.Subject.WORLD,
                () -> renderer.drawFrame(1, 0, 0, false, false));
        verify(graphics, never()).cachePatternTexture(any(), anyInt());
        verify(graphics, never()).updatePatternTexture(any(), anyInt());
        assertEquals(3, PlayerResidentBanks.capture(renderer).tiles()[0].getPixel(0, 0));
        assertEquals(-1, renderer.residentLastFrame(), "ordinary notices cannot mutate the owner's frame latch");
        PlayerResidentBanks.restore(renderer, new PlayerResidentBanks.Snapshot(new Pattern[]{color(7)}, 9));
        verify(graphics).updatePatternTexture(any(), eq(BASE));
        assertEquals(7, PlayerResidentBanks.capture(renderer).tiles()[0].getPixel(0, 0));
        assertEquals(9, renderer.residentLastFrame());
    }
    @Test
    void queuedBankWaitsForDmaAndDoesNotDrawDiscardedArtOutsideTracePlayback() throws Exception {
        try (var context = PresentationOffscreenTestContext.openConfigured(320, 224,
                PresentationOffscreenTestContext.LegacyProfile.ENGINE_CORE)) {
            var graphics = new GraphicsManager();
            try {
                graphics.init("shaders/shader_the_hedgehog.glsl");
                graphics.setViewport(0, 0, 320, 224);
                graphics.setProjectionWidth(320);
                graphics.setProjectionMatrixBuffer(OrthoMatrix.ortho2D(0, 320, 0, 224));
                glViewport(0, 0, 320, 224);
                glDisable(GL_DITHER);
                var palette = new Palette();
                palette.setColor(3, new Palette.Color((byte) 96, (byte) 0, (byte) 0));
                palette.setColor(5, new Palette.Color((byte) 160, (byte) 0, (byte) 0));
                graphics.cachePaletteTexture(palette, 0);
                var renderer = new PlayerSpriteRenderer(art(), graphics);
                var lifecycle = new DynamicArtLifecycleService(null);
                var coordinator = new PlcFrameLifecycleCoordinator((PlcLifecycleService) null, lifecycle,
                        DynamicArtDmaServiceModel.SONIC_2_PROCESS_DMA_QUEUE);
                var owner = new DynamicArtDecisionOwner(lifecycle, "sonic", renderer, "sonic");

                owner.prime(0);
                assertEquals(0, PlayerResidentBanks.capture(renderer).tiles()[0].getPixel(0, 0));
                service(coordinator, PlcLifecyclePhase.ORDINARY_LEVEL);
                assertDrawnTile(graphics, renderer, 0, 3, 0);

                var slope = new PlayerResidentBanks.Pose(1, true, true);
                owner.observe(slope);
                // Neither the new mapping nor its orientation can reach the screen before its tiles.
                assertDrawnTile(graphics, renderer, slope, 3, 0);
                assertEquals(8, renderer.getFrameBounds(1, false, false).minX(), "requested art bounds");
                service(coordinator, PlcLifecyclePhase.PALETTE_FADE);
                assertDrawnTile(graphics, renderer, 1, 3, 0);
                var pending = lifecycle.capture();
                lifecycle.discardResidentPlayerArtForLevelLoad();
                service(coordinator, PlcLifecyclePhase.LEVEL_TITLE_CARD);
                assertDrawnTile(graphics, renderer, 1, 3, 0);

                // A replaced player gets a fresh renderer for the same bank.
                var retired = renderer;
                renderer = new PlayerSpriteRenderer(art(), graphics);
                var replacement = new DynamicArtDecisionOwner(lifecycle, "sonic", renderer, "sonic");
                lifecycle.restore(pending);
                assertDrawnTile(graphics, renderer, 1, 3, 0);
                service(coordinator, PlcLifecyclePhase.ORDINARY_LEVEL);
                assertDrawnTile(graphics, renderer, 1, 5, 8);
                // A layout with no load request can reuse the resident tiles at a different position.
                replacement.observe(2);
                assertDrawnTile(graphics, renderer, 2, 5, 0);
                assertEquals(3, PlayerResidentBanks.capture(retired).tiles()[0].getPixel(0, 0));
                lifecycle.restore(pending);
                assertDrawnTile(graphics, renderer, 1, 3, 0);
                service(coordinator, PlcLifecyclePhase.ORDINARY_LEVEL);
                assertDrawnTile(graphics, renderer, 1, 5, 8);

                lifecycle.restore(pending);
                lifecycle.discardPendingResidentPlayerArt();
                // Discard clears a request but leaves the ROM mapping latch.
                replacement.observe(1);
                service(coordinator, PlcLifecyclePhase.SPECIAL_STAGE);
                assertDrawnTile(graphics, renderer, 1, 3, 0);
                assertEquals(GL_NO_ERROR, glGetError());
            } finally {
                graphics.cleanup();
                RenderContext.reset();
            }
        }
    }

    private static void assertDrawnTile(GraphicsManager graphics, PlayerSpriteRenderer renderer,
                                        int frame, int colour, int xOffset) {
        assertDrawnTile(graphics, renderer, new PlayerResidentBanks.Pose(frame, false, false), colour, xOffset);
    }

    private static void assertDrawnTile(GraphicsManager graphics, PlayerSpriteRenderer renderer,
                                        PlayerResidentBanks.Pose pose, int colour, int xOffset) {
        glClearColor(0, 0, 0, 1);
        glClear(GL_COLOR_BUFFER_BIT);
        graphics.executeCapturedCommands(() -> {
            graphics.beginPatternBatch();
            SpritePresentation.withSubject(graphics, SpritePresentation.Subject.WORLD,
                    () -> renderer.drawFrame(pose.frame(), 16, 16, pose.hFlip(), pose.vFlip()));
            graphics.flushPatternBatch();
        }, 0, 0, 320, 224);
        try (var stack = MemoryStack.stackPush()) {
            var pixels = stack.malloc(9 * 4);
            glReadPixels(20, 224 - 1 - 20, 9, 1, GL_RGBA, GL_UNSIGNED_BYTE, pixels);
            assertEquals(colour * 32, Byte.toUnsignedInt(pixels.get(xOffset * 4)), "resident pose");
            assertEquals(0, Byte.toUnsignedInt(pixels.get((8 - xOffset) * 4)), "other pose");
        }
        assertEquals(colour, PlayerResidentBanks.capture(renderer).tiles()[0].getPixel(0, 0));
        assertEquals(xOffset, PlayerResidentBanks.displayedBounds(
                renderer, pose.frame(), pose.hFlip(), pose.vFlip()).minX(),
                "bounds overlay follows the visible tile");
    }

    @Test
    void holdsBothFlipsWithTheResidentPoseEvenWhenNoDrawPrecedesTheChange() {
        var graphics = mock(GraphicsManager.class);
        var lifecycle = new DynamicArtLifecycleService(null);
        var renderer = new PlayerSpriteRenderer(art(), graphics);
        var owner = new DynamicArtDecisionOwner(lifecycle, "sonic", renderer, "sonic");

        // A flat run and a downhill run use different mappings and opposite flip bits.
        var flat = new PlayerResidentBanks.Pose(0, false, false);
        var slope = new PlayerResidentBanks.Pose(1, true, true);
        owner.prepareInitialSubmission(flat).run();
        lifecycle.serviceResidentPlayerArt();
        owner.observe(slope);
        var pending = lifecycle.capture();
        assertTile(renderer, slope, 0, 0, false, false);
        lifecycle.serviceResidentPlayerArt();
        owner.observe(flat);
        assertTile(renderer, flat, -16, -8, true, true);

        // Rewind into a pending load, then rebind the same slot without drawing the slope.
        lifecycle.restore(pending);
        var replacement = new PlayerSpriteRenderer(art(), graphics);
        var rebound = new DynamicArtDecisionOwner(lifecycle, "sonic", replacement, "sonic");
        assertTile(replacement, slope, 0, 0, false, false);
        lifecycle.serviceResidentPlayerArt();
        rebound.observe(flat);
        assertTile(replacement, flat, -16, -8, true, true);

        // Turning on the same mapping does not queue tiles. Keep that facing for the next load.
        lifecycle.serviceResidentPlayerArt();
        var left = new PlayerResidentBanks.Pose(0, true, false);
        rebound.observe(left);
        assertTile(replacement, left, -8, 0, true, false);
        rebound.observe(slope);
        assertTile(replacement, slope, -8, 0, true, false);
        // Only the facing changes while the same tile load is still pending.
        rebound.observe(new PlayerResidentBanks.Pose(1, false, true));
        lifecycle.serviceResidentPlayerArt();
        rebound.observe(flat);
        assertTile(replacement, flat, 8, -8, false, true);
        var empty = new PlayerResidentBanks.Pose(2, false, true);
        rebound.observe(empty);
        assertTile(replacement, empty, 0, -8, false, true);
    }

    private static void assertTile(PlayerSpriteRenderer renderer, PlayerResidentBanks.Pose request,
                                   int x, int y, boolean hFlip, boolean vFlip) {
        record Tile(int x, int y, boolean hFlip, boolean vFlip) { }
        var emitted = new java.util.ArrayList<Tile>();
        NativeStageSpriteDraw.draw(renderer, request.frame(), 0, 0, request.hFlip(), request.vFlip(),
                (pattern, h, v, palette, dx, dy) -> emitted.add(new Tile(dx, dy, h, v)));
        assertEquals(List.of(new Tile(x, y, hFlip, vFlip)), emitted);
        var bounds = PlayerResidentBanks.displayedBounds(renderer, request.frame(), request.hFlip(), request.vFlip());
        assertEquals(x, bounds.minX());
        assertEquals(y, bounds.minY());
    }

    @Test
    void twoSlotsUsingTheSameArtKeepIndependentRequestsAcrossARefresh() {
        var graphics = mock(GraphicsManager.class);
        var lifecycle = new DynamicArtLifecycleService(null);
        var first = new PlayerSpriteRenderer(art(), graphics);
        var second = new PlayerSpriteRenderer(art(), graphics);
        var main = new DynamicArtDecisionOwner(lifecycle, "tails", first, "tails");
        var partner = new DynamicArtDecisionOwner(lifecycle, "tails", second, "tails_p2");
        main.prime(0);
        partner.prime(1);
        lifecycle.serviceResidentPlayerArt();
        main.observe(1);
        var refreshed = new PlayerSpriteRenderer(art(), graphics);
        var replacement = new DynamicArtDecisionOwner(lifecycle, "tails", refreshed, "tails");
        assertEquals(3, PlayerResidentBanks.capture(refreshed).tiles()[0].getPixel(0, 0));
        assertEquals(5, PlayerResidentBanks.capture(second).tiles()[0].getPixel(0, 0));
        partner.observe(0);
        lifecycle.serviceResidentPlayerArt();
        assertEquals(3, PlayerResidentBanks.capture(first).tiles()[0].getPixel(0, 0));
        assertEquals(5, PlayerResidentBanks.capture(refreshed).tiles()[0].getPixel(0, 0));
        assertEquals(3, PlayerResidentBanks.capture(second).tiles()[0].getPixel(0, 0));
        replacement.observe(0);
        lifecycle.serviceResidentPlayerArt();
        assertEquals(3, PlayerResidentBanks.capture(refreshed).tiles()[0].getPixel(0, 0));
    }

    private static void service(PlcFrameLifecycleCoordinator coordinator, PlcLifecyclePhase phase) {
        var frame = coordinator.latchBeforeFadeUpdate();
        assertTrue(frame.claim(phase));
        frame.finish();
    }

    @Test void unclaimedRendererStillPublishesOrdinaryRuntimeAndDrawDplcExactly() {
        var graphics = mock(GraphicsManager.class); when(graphics.isGlInitialized()).thenReturn(true);
        var renderer = new PlayerSpriteRenderer(art(), graphics);
        renderer.ensureCached(graphics);
        verify(graphics).cachePatternTexture(any(), eq(BASE));
        clearInvocations(graphics);
        renderer.applyRuntimeArtUpdate(1, new DynamicArtLifecycleService.ArtUpdate(true, 1,
                List.of(new TileLoadRequest(1, 1))));
        verify(graphics).updatePatternTexture(any(), eq(BASE));
        assertEquals(5, PlayerResidentBanks.capture(renderer).tiles()[0].getPixel(0, 0));
        assertEquals(1, renderer.residentLastFrame());
        clearInvocations(graphics);
        SpritePresentation.withSubject(graphics, SpritePresentation.Subject.WORLD,
                () -> renderer.drawFrame(0, 0, 0, false, false));
        verify(graphics).updatePatternTexture(any(), eq(BASE));
        assertEquals(3, PlayerResidentBanks.capture(renderer).tiles()[0].getPixel(0, 0));
    }
}
