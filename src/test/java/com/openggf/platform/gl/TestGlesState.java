package com.openggf.platform.gl;

import com.openggf.control.GamepadStateSource;
import com.openggf.control.TouchControlContext;
import com.openggf.control.TouchControls;
import com.openggf.control.TouchStageControls;
import com.openggf.game.TouchControlsRenderer;
import com.openggf.graphics.OrthoMatrix;
import com.openggf.graphics.PixelFontTextRenderer;
import com.openggf.platform.HostWindow;
import com.openggf.tests.RomTestUtils;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import com.openggf.tools.GameplayCaptureSession;
import com.openggf.tools.PresentationOffscreenTestContext;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;

import static com.openggf.platform.gl.GL.*;
import static org.junit.jupiter.api.Assertions.*;

class TestGlesState {
    @Test
    void pendingStateAndReusedNamesAgreeWithTheContext() {
        try (var ignored = PresentationOffscreenTestContext.openConfigured(32, 32,
                PresentationOffscreenTestContext.LegacyProfile.ENGINE_CORE)) {
            var raw = driver();
            var state = new GlesState(raw);
            int texture = state.glGenTextures();
            int vao = state.glGenVertexArrays();
            int buffer = state.glGenBuffers();
            int fbo = state.glGenFramebuffers();
            state.glActiveTexture(GL_TEXTURE3);
            state.glBindTexture(GL_TEXTURE_2D, texture);
            state.glBindVertexArray(vao);
            state.glBindBuffer(GL_ARRAY_BUFFER, buffer);
            state.glVertexAttribPointer(0, 2, GL_FLOAT, false, 8, 0);
            state.glEnableVertexAttribArray(0);
            state.glBindFramebuffer(GL_READ_FRAMEBUFFER, fbo);
            state.glEnable(GL_BLEND);
            state.glBlendFuncSeparate(GL_ONE, GL_ZERO, GL_SRC_ALPHA, GL_ONE_MINUS_SRC_ALPHA);
            state.glViewport(2, 1, 16, 16);
            state.glScissor(4, 8, 12, 6);
            state.glEnable(GL_SCISSOR_TEST);
            state.glDepthMask(false);
            state.glStencilFunc(GL_EQUAL, 2, 255);
            state.glStencilOp(GL_KEEP, GL_KEEP, GL_INCR);
            state.glStencilMask(255);
            assertMatchesDriver(state, raw);
            assertEquals(GL_EQUAL, raw.glGetInteger(GL_STENCIL_FUNC));
            assertEquals(GL_INCR, raw.glGetInteger(GL_STENCIL_PASS_DEPTH_PASS));

            state.glDeleteTextures(texture);
            state.glDeleteFramebuffers(fbo);
            state.glDeleteBuffers(buffer);
            state.glDeleteVertexArrays(vao);
            state.glDisable(GL_BLEND);
            state.glDisable(GL_SCISSOR_TEST);
            assertMatchesDriver(state, raw);

            // Surface handoff can invalidate even the same viewport and active unit.
            raw.glViewport(0, 0, 32, 32);
            raw.glActiveTexture(GL_TEXTURE0);
            state = new GlesState(raw);
            state.glViewport(2, 1, 16, 16);
            state.glActiveTexture(GL_TEXTURE3);
            assertMatchesDriver(state, raw);
        }
    }

    private static void assertMatchesDriver(GlesState state, GlDriver raw) {
        state.flushBindings();
        for (int key : new int[]{GL_CURRENT_PROGRAM, GL_ACTIVE_TEXTURE, GL_TEXTURE_BINDING_2D,
                GL_VERTEX_ARRAY_BINDING, GL_ARRAY_BUFFER_BINDING, GL_DRAW_FRAMEBUFFER_BINDING,
                GL_READ_FRAMEBUFFER_BINDING, GL_BLEND_SRC_RGB, GL_BLEND_DST_RGB,
                GL_BLEND_SRC_ALPHA, GL_BLEND_DST_ALPHA}) {
            assertEquals(raw.glGetInteger(key), state.glGetInteger(key), Integer.toHexString(key));
        }
        for (int key : new int[]{GL_VIEWPORT, GL_SCISSOR_BOX}) {
            int[] expected = new int[4], actual = new int[4];
            raw.glGetIntegerv(key, expected);
            state.glGetIntegerv(key, actual);
            assertArrayEquals(expected, actual);
        }
        for (int cap : new int[]{GL_SCISSOR_TEST, GL_DEPTH_TEST, GL_STENCIL_TEST, GL_BLEND}) {
            assertEquals(raw.glIsEnabled(cap), state.glIsEnabled(cap));
        }
        assertEquals(raw.glGetBoolean(GL_DEPTH_WRITEMASK), state.glGetBoolean(GL_DEPTH_WRITEMASK));
        assertEquals(GL_NO_ERROR, raw.glGetError());
    }

    @Test
    @RequiresRom(SonicGame.SONIC_1)
    void idleGreenHillAndTouchStayWithinDriverCallBudget() throws Exception {
        var settings = new GameplayCaptureSession.Settings(320, "sonic", "", "off", null, null, null);
        var raw = driver();
        int[] calls = new int[2];
        var counting = (GlDriver) Proxy.newProxyInstance(GlDriver.class.getClassLoader(),
                new Class<?>[]{GlDriver.class}, (proxy, method, args) -> {
                    if (method.getName().startsWith("gl")) calls[0]++;
                    if (method.getName().startsWith("glDrawArrays")) calls[1]++;
                    return method.invoke(raw, args);
                });
        var state = new GlesState(counting);
        install(state);
        try (var session = new GameplayCaptureSession(settings)) {
            session.boot(RomTestUtils.ensureSonic1RomAvailable().toPath(), 0, 0, settings);
            var controls = new TouchControls(GamepadStateSource.noop());
            controls.enabled(true);
            var layout = TouchControls.Layout.fit(1340, 800, 99, 1142, 800, HostWindow.Insets.NONE, 6.3, false);
            var overlay = new TouchControlsRenderer();
            var font = PixelFontTextRenderer.menu();
            font.setProjectionMatrix(OrthoMatrix.ortho2D(0, 320, 0, 224));
            try {
                for (int i = 0; i < 5; i++) {
                    calls[0] = calls[1] = 0;
                    session.step(null);
                    session.renderFrame();
                    overlay.draw(layout, controls.appearance(layout), font, TouchControlContext.GAMEPLAY,
                            TouchStageControls.Directions.ALL, .7f);
                }
                // Leave room for desktop-only buffer streaming and periodic animation uploads.
                assertTrue(calls[1] >= 5, "missing scene draws");
                assertTrue(calls[0] < 130, () -> "idle driver calls = " + calls[0]);
                assertMatchesDriver(state, raw);
            } finally {
                font.cleanup();
                state.flushBindings();
            }
        } finally {
            install(raw);
        }
    }
}
