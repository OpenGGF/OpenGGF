package com.openggf.game.soniccd.program;

import com.openggf.Engine;
import com.openggf.game.session.EngineContext;
import com.openggf.game.session.EngineServices;
import com.openggf.graphics.GraphicsManager;
import com.openggf.graphics.OrthoMatrix;
import com.openggf.graphics.ScreenshotCapture;
import com.openggf.platform.gl.GL;
import com.openggf.platform.gl.GlFrameProfile;
import com.openggf.tools.PresentationOffscreenTestContext;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.Isolated;

import java.util.Arrays;
import java.util.BitSet;
import java.util.List;

import static com.openggf.tools.PresentationOffscreenTestContext.LegacyProfile.ENGINE_CORE;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@Isolated
class TestCdSpecialStageBands {
    @Test
    void scrollingLinesKeepWholeTileSamplingAndScissorsAcrossBatchBoundaries() throws Exception {
        try (var context = PresentationOffscreenTestContext.openConfigured(1350, 768, ENGINE_CORE)) {
            var tiles = new byte[0x800 * 32];
            var map = new int[64 * 32];
            var palette = new int[64];
            for (int i = 0; i < tiles.length; i++) tiles[i] = (byte) (i * 37);
            for (int i = 0; i < map.length; i++) map[i] = 4 + i % 4 | (i & 31) << 11;
            for (int i = 0; i < palette.length; i++) palette[i] = i * 0x222 & 0xEEE;
            var nativeFrame = new CdProgramScreenRenderer.Frame(tiles, new BitSet(), map, map, palette,
                    y -> y, y -> -y, List.of(), 256, true, 3, 0);
            var wideFrame = new CdProgramScreenRenderer.Frame(tiles, new BitSet(), map, map, palette,
                    y -> Math.clamp(y, 24, 127), y -> -Math.min(y, 127), List.of(), 256, true, 3, 0);
            // Custom graphics hosts use the original scissor for each scroll run.
            var reference = pictures(new GraphicsManager() { }, false, nativeFrame, wideFrame);
            var batched = pictures(new GraphicsManager(), true, nativeFrame, wideFrame);
            assertTrue(Arrays.stream(reference[0]).distinct().count() > 5);
            assertFalse(Arrays.equals(reference[1], reference[2]), "holding the edge changes the side scenery");
            for (int i = 0; i < reference.length; i++) assertArrayEquals(reference[i], batched[i]);
        }
    }

    private static int[][] pictures(GraphicsManager graphics, boolean batched,
                                    CdProgramScreenRenderer.Frame nativeFrame,
                                    CdProgramScreenRenderer.Frame wideFrame) throws Exception {
        var previous = EngineServices.current();
        var engine = mock(EngineContext.class);
        when(engine.graphics()).thenReturn(graphics);
        when(engine.configuration()).thenReturn(previous.configuration());
        EngineServices.configure(engine);
        try {
            graphics.init(Engine.RESOURCES_SHADERS_PIXEL_SHADER_GLSL);
            graphics.setProjectionWidth(400);
            graphics.setProjectionMatrixBuffer(OrthoMatrix.ortho2D(0, 400, 0, 224));
            graphics.setViewport(4, 9, 1340, 750);
            GL.glViewport(4, 9, 1340, 750);
            var renderer = new CdProgramScreenRenderer();
            int[][] pixels = new int[3][];
            for (int i = 0; i < pixels.length; i++) {
                GL.glClear(GL.GL_COLOR_BUFFER_BIT);
                try (var profile = GL.driver() instanceof GlFrameProfile.Source ? GlFrameProfile.open() : null) {
                    if (i == 0) renderer.drawWideSpecialStage(nativeFrame, false, null);
                    else renderer.drawWideSpecialStage(wideFrame, i == 2, () -> { });
                    if (batched && profile != null) {
                        // A wide picture's counters stand in three places of their own, in both priorities.
                        assertTrue(profile.draws() < (i == 0 ? 10 : 22), "avoid a draw for each line: " + profile.draws());
                    }
                }
                pixels[i] = ScreenshotCapture.captureFramebuffer(1350, 768).pixels();
                assertEquals(GL.GL_NO_ERROR, GL.glGetError());
            }
            return pixels;
        } finally {
            EngineServices.configure(previous);
            graphics.cleanup();
        }
    }
}
