package com.openggf;

import com.openggf.graphics.ScreenshotCapture;
import com.openggf.platform.gl.GL;
import com.openggf.platform.gl.GlDriver;
import com.openggf.tools.PresentationOffscreenTestContext;
import org.junit.jupiter.api.Test;

import java.util.Arrays;

import static com.openggf.platform.gl.GL.*;
import static com.openggf.tools.PresentationOffscreenTestContext.LegacyProfile.ENGINE_CORE;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.AdditionalAnswers.delegatesTo;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.*;

class TestSceneFocusPresentation {
    /** OpenGL before 4.5 rejects glDrawBuffers(GL_BACK), so the window's draw buffer is never changed (#1819). */
    @Test
    void losingFocusBlanksThePictureWithoutChangingTheDrawBuffer() {
        try (var context = PresentationOffscreenTestContext.openConfigured(8, 8, ENGINE_CORE)) {
            var driver = GL.driver();
            var calls = mock(GlDriver.class, delegatesTo(driver));
            try {
                GL.install(calls);
                glClearColor(0.25f, 0.5f, 0.75f, 1);
                glClear(GL_COLOR_BUFFER_BIT);
                var focus = new SceneFocusPresentation();
                long[] scenes = {0};
                assertTrue(focus.displayAndSwap(() -> { scenes[0]++; return true; }, () -> { }, () -> scenes[0]));
                glEnable(GL_SCISSOR_TEST);
                glScissor(0, 0, 1, 1);
                glColorMask(false, true, false, false);

                int[][] shown = new int[1][];
                focus.withdraw(() -> shown[0] = ScreenshotCapture.captureFramebuffer(8, 8).pixels());

                assertTrue(Arrays.stream(shown[0]).allMatch(pixel -> pixel == 0xFF000000), "every pixel is blanked");
                assertTrue(glIsEnabled(GL_SCISSOR_TEST));
                float[] clear = new float[4];
                glGetFloatv(GL_COLOR_CLEAR_VALUE, clear);
                assertArrayEquals(new float[]{0.25f, 0.5f, 0.75f, 1}, clear);
                verify(calls, never()).glDrawBuffers(anyInt());
                assertEquals(GL_NO_ERROR, glGetError());
            } finally {
                glColorMask(true, true, true, true);
                glDisable(GL_SCISSOR_TEST);
                GL.install(driver);
            }
        }
    }
}
