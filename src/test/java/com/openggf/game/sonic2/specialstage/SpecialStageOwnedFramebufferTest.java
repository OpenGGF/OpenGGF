package com.openggf.game.sonic2.specialstage;

import com.openggf.platform.gl.GL;
import org.junit.jupiter.api.Test;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL30;
import org.mockito.MockedStatic;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mockStatic;

class SpecialStageOwnedFramebufferTest {
    @Test
    void partialCreationRetainsNamesForAOneShotCleanupRetry() {
        try (MockedStatic<GL> gl = mockStatic(GL.class)) {
            gl.when(GL::glGenTextures).thenReturn(22);
            gl.when(GL::glGenFramebuffers).thenReturn(11);
            gl.when(GL::glGenRenderbuffers).thenReturn(33);
            gl.when(() -> GL.glGetInteger(GL30.GL_FRAMEBUFFER_BINDING)).thenReturn(7);
            gl.when(() -> GL.glCheckFramebufferStatus(GL30.GL_FRAMEBUFFER))
                    .thenReturn(GL30.GL_FRAMEBUFFER_COMPLETE);
            gl.when(() -> GL.glBindFramebuffer(GL30.GL_FRAMEBUFFER, 7))
                    .thenThrow(new IllegalStateException("restore once"))
                    .thenAnswer(invocation -> null);

            SpecialStageOwnedFramebuffer owner = new SpecialStageOwnedFramebuffer(256, 256,
                    GL11.GL_REPEAT);
            assertThrows(IllegalStateException.class, owner::create);
            assertFalse(owner.isPublished());
            assertTrue(owner.hasPendingOwnership());
            assertEquals(11, owner.fboId());
            assertEquals(22, owner.textureId());
            assertEquals(33, owner.depthId());

            owner.cleanup();
            assertFalse(owner.hasPendingOwnership());
            owner.cleanup();
        }
    }
}
