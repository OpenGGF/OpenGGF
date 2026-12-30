package com.openggf.game.sonic2.specialstage;

import com.openggf.game.SpecialStageViewport;
import com.openggf.graphics.GraphicsManager;
import com.openggf.graphics.RenderContext;
import com.openggf.level.Palette;
import com.openggf.platform.gl.GL;
import com.openggf.platform.gl.GlDriver;
import com.openggf.tools.PresentationOffscreenTestContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static com.openggf.platform.gl.GL.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.AdditionalAnswers.delegatesTo;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.*;

/** Exercise both resource paths on the real offscreen driver, including ownership failures. */
class TestSonic2TerrainResourceReuse {
    private PresentationOffscreenTestContext context;
    private GlDriver driver, calls;
    private GraphicsManager graphics;
    private Sonic2SpecialStageTerrainPass terrain;
    private final Palette[] lines = {new Palette(), new Palette(), new Palette(), new Palette()};
    private int bank;

    @BeforeEach
    void open() {
        context = PresentationOffscreenTestContext.openConfigured(64, 48,
                PresentationOffscreenTestContext.LegacyProfile.ENGINE_CORE);
        driver = GL.driver();
        calls = mock(GlDriver.class, delegatesTo(driver));
        GL.install(calls);
        RenderContext.reset();
        graphics = new GraphicsManager();
        graphics.setGlInitialized(true);
        terrain = new Sonic2SpecialStageTerrainPass(graphics);
        configure(320);
    }

    @AfterEach
    void close() {
        if (context == null) return;
        try {
            GL.install(driver);
            if (graphics != null) graphics.discardQueuedCommands();
            if (terrain != null) terrain.cleanup();
        } finally {
            try {
                if (graphics != null) graphics.cleanup();
            } finally {
                RenderContext.reset();
                context.close();
            }
        }
    }

    private void configure(int width) {
        terrain.configure(SpecialStageViewport.fromLogicalWidth(width), 0, 0, 1);
        bank = terrain.preparePaletteBank(lines);
    }

    private void prepare() {
        terrain.queueNativeBackdropFill(bank);
        graphics.discardQueuedCommands();
    }

    @Test
    void coldSetupAndWarmReuseLeaveTheSameCallerState() {
        int texture = glGenTextures();
        int framebuffer = glGenFramebuffers();
        try {
            glBindFramebuffer(GL_DRAW_FRAMEBUFFER, framebuffer);
            glActiveTexture(GL_TEXTURE3);
            glBindTexture(GL_TEXTURE_2D, texture);
            glViewport(3, 5, 51, 33);
            glScissor(2, 7, 25, 27);
            glEnable(GL_SCISSOR_TEST);
            glDepthMask(false);
            graphics.setWaterEnabled(true);
            graphics.setUseUnderwaterPaletteForBackground(true);
            clearInvocations(calls);
            prepare();
            verify(calls, atLeastOnce()).glGetInteger(GL_SAMPLER_BINDING);
            assertCallerState(texture, framebuffer);
            clearInvocations(calls);
            prepare();
            verify(calls, never()).glGetInteger(GL_SAMPLER_BINDING);
            verify(calls, never()).glBindSampler(anyInt(), anyInt());
            verify(calls, never()).glGenFramebuffers();
            assertCallerState(texture, framebuffer);
        } finally {
            glBindFramebuffer(GL_FRAMEBUFFER, 0);
            glDeleteFramebuffers(framebuffer);
            glDeleteTextures(texture);
        }
    }

    private void assertCallerState(int texture, int framebuffer) {
        assertEquals(0, glGetInteger(GL_READ_FRAMEBUFFER_BINDING));
        assertEquals(framebuffer, glGetInteger(GL_DRAW_FRAMEBUFFER_BINDING));
        assertEquals(GL_TEXTURE3, glGetInteger(GL_ACTIVE_TEXTURE));
        assertEquals(texture, glGetInteger(GL_TEXTURE_BINDING_2D));
        int[] box = new int[4];
        glGetIntegerv(GL_VIEWPORT, box);
        assertArrayEquals(new int[]{3, 5, 51, 33}, box);
        glGetIntegerv(GL_SCISSOR_BOX, box);
        assertArrayEquals(new int[]{2, 7, 25, 27}, box);
        assertTrue(glIsEnabled(GL_SCISSOR_TEST));
        assertFalse(glGetBoolean(GL_DEPTH_WRITEMASK));
        assertTrue(graphics.isWaterEnabled());
        assertTrue(graphics.isUseUnderwaterPaletteForBackground());
        assertEquals(GL_NO_ERROR, glGetError());
    }

    @Test
    void retriesFailedRestorationEvenWhenAllResourcesWereCreated() {
        var failure = new IllegalStateException("sampler restore failed once");
        doThrow(failure).doAnswer(delegatesTo(driver)).when(calls).glBindSampler(6, 0);
        assertSame(failure, assertThrows(IllegalStateException.class, this::prepare));
        clearInvocations(calls);
        prepare();
        verify(calls).glBindSampler(6, 0);
        verify(calls, never()).glGetInteger(GL_SAMPLER_BINDING);
        verify(calls, never()).glGenFramebuffers();
        clearInvocations(calls);
        prepare();
        verify(calls, never()).glBindSampler(anyInt(), anyInt());
        assertEquals(GL_NO_ERROR, glGetError());
    }

    @Test
    void rejectsAReplacementContextBeforeTouchingTheOriginalObjects() {
        prepare();
        // Simulate a different host identity while retaining the real context for teardown.
        doReturn(new Object()).when(calls).contextIdentity();
        clearInvocations(calls);
        var failure = assertThrows(IllegalStateException.class, this::prepare);
        assertTrue(failure.getMessage().contains("creating GL context"));
        verify(calls, never()).glBindFramebuffer(anyInt(), anyInt());
        verify(calls, never()).glDeleteFramebuffers(anyInt());
        verify(calls, never()).glGenFramebuffers();
        GL.install(driver);
        prepare();
        assertEquals(GL_NO_ERROR, glGetError());
    }

    @Test
    void changingLogicalWidthReplacesTheProjectedTarget() throws ReflectiveOperationException {
        prepare();
        var original = projected();
        assertSize(original, 320);
        configure(400);
        assertFalse(original.isPublished());
        prepare();
        assertNotSame(original, projected());
        assertSize(projected(), 400);
    }

    @Test
    void retiringOnlyTheProjectedTargetRecreatesItWithoutReplacingLiveOwners()
            throws ReflectiveOperationException {
        prepare();
        var old = projected();
        int texture = old.textureId();
        old.cleanup();
        assertFalse(old.isPublished());
        assertFalse(glIsTexture(texture));
        clearInvocations(calls);
        prepare();
        verify(calls).glGenFramebuffers();
        verify(calls, never()).glGenVertexArrays();
        verify(calls, never()).glCreateProgram();
        assertNotSame(old, projected());
        assertSize(projected(), 320);
    }

    // Retire one real child independently without exposing its handles in the engine API.
    private SpecialStageOwnedFramebuffer projected() throws ReflectiveOperationException {
        var field = Sonic2SpecialStageTerrainPass.class.getDeclaredField("projected");
        field.setAccessible(true);
        return (SpecialStageOwnedFramebuffer) field.get(terrain);
    }

    private void assertSize(SpecialStageOwnedFramebuffer target, int width) {
        assertTrue(target.isPublished());
        assertTrue(glIsTexture(target.textureId()));
        int prior = glGetInteger(GL_RENDERBUFFER_BINDING);
        try {
            glBindRenderbuffer(GL_RENDERBUFFER, target.depthId());
            assertEquals(width, glGetRenderbufferParameteri(GL_RENDERBUFFER, GL_RENDERBUFFER_WIDTH));
            assertEquals(224, glGetRenderbufferParameteri(GL_RENDERBUFFER, GL_RENDERBUFFER_HEIGHT));
        } finally {
            glBindRenderbuffer(GL_RENDERBUFFER, prior);
        }
        assertEquals(GL_NO_ERROR, glGetError());
    }
}
