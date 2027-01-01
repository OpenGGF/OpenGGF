package com.openggf.graphics;

import com.openggf.tools.PresentationOffscreenTestContext;
import org.junit.jupiter.api.Test;

import static com.openggf.platform.gl.GL.GL_NO_ERROR;
import static com.openggf.platform.gl.GL.glEnable;
import static com.openggf.platform.gl.GL.glGetError;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

/** Real GL: an error left by an earlier call used to end the game at the next sprite pass (#1819). */
class TestNativeSpriteOwnershipErrors {
    @Test
    void anErrorLeftByAnEarlierCallDoesNotStopTheSpritePass() {
        try (var ignored = PresentationOffscreenTestContext.openConfigured(
                64, 64, PresentationOffscreenTestContext.LegacyProfile.ENGINE_CORE)) {
            var graphics = new GraphicsManager();
            glEnable(-1);
            assertNotEquals(GL_NO_ERROR, glGetError(), "the planted call fails");
            glEnable(-1);
            try (var scope = NativeSpriteOwnership.open(graphics)) {
                assertEquals(GL_NO_ERROR, glGetError());
            }
            assertEquals(GL_NO_ERROR, glGetError(), "the pass itself is clean");
        }
    }
}
