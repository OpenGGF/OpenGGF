package com.openggf.platform.gl;

import com.openggf.tools.PresentationOffscreenTestContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.ByteBuffer;

import static com.openggf.platform.gl.GL.*;
import static org.junit.jupiter.api.Assertions.*;

/** A second thread makes things for the graphics card, and the engine's own thread uses them. */
class TestGlAside {
    private PresentationOffscreenTestContext context;

    @BeforeEach
    void open() {
        context = PresentationOffscreenTestContext.openConfigured(16, 16, PresentationOffscreenTestContext.LegacyProfile.ENGINE_CORE);
    }

    @AfterEach
    void close() {
        context.close();
    }

    @Test
    void whatItMakesIsThereForTheEngineAndNothingElseChanges() throws Exception {
        int mine = glGenTextures();
        glBindTexture(GL_TEXTURE_2D, mine);
        GlDriver driver = GL.driver();
        int[] made = new int[1];
        GlAside aside = GlAside.start(() -> {
            assertTrue(GlAside.here());
            assertNotSame(driver, GL.driver());
            assertEquals(0, glGetInteger(GL_TEXTURE_BINDING_2D), "it has a context of its own");
            made[0] = glGenTextures();
            glBindTexture(GL_TEXTURE_2D, made[0]);
            glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA8, 1, 1, 0, GL_RGBA, GL_UNSIGNED_BYTE,
                    ByteBuffer.allocateDirect(4).put(new byte[] {10, 20, 30, 40}).flip());
            assertEquals(GL_NO_ERROR, glGetError());
        });
        assertFalse(GlAside.here());
        assertSame(driver, GL.driver());
        aside.close();
        assertTrue(aside.finished());
        assertEquals(mine, glGetInteger(GL_TEXTURE_BINDING_2D));
        int framebuffer = glGenFramebuffers();
        glBindFramebuffer(GL_FRAMEBUFFER, framebuffer);
        glFramebufferTexture2D(GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_TEXTURE_2D, made[0], 0);
        ByteBuffer pixel = ByteBuffer.allocateDirect(4);
        glReadPixels(0, 0, 1, 1, GL_RGBA, GL_UNSIGNED_BYTE, pixel);
        assertEquals(ByteBuffer.wrap(new byte[] {10, 20, 30, 40}), pixel);
        glDeleteFramebuffers(framebuffer);
        glDeleteTextures(made[0]);
        glDeleteTextures(mine);
        assertEquals(GL_NO_ERROR, glGetError());
    }

    @Test
    void whoeverTakesItOverHearsWhatWentWrong() {
        IOException unread = new IOException("no file");
        assertSame(unread, assertThrows(IOException.class, GlAside.start(() -> { throw unread; })::close));
        IllegalStateException wrong = new IllegalStateException("no shader");
        assertSame(wrong, assertThrows(IllegalStateException.class, GlAside.start(() -> { throw wrong; })::close));
    }

    /** Otherwise the driver could be gone while the other thread still draws with it. */
    @Test
    void theEnginesContextOutlivesTheWork() {
        boolean[] done = new boolean[1];
        GlAside.start(() -> {
            Thread.onSpinWait();
            for (long began = System.nanoTime(); System.nanoTime() - began < 50_000_000;) glFinish();
            done[0] = true;
        });
        context.close();
        assertTrue(done[0]);
    }
}
