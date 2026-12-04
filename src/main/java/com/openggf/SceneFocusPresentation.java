package com.openggf;

import java.util.function.BooleanSupplier;
import java.util.function.LongSupplier;
import com.openggf.platform.memory.MemoryStack;

import static com.openggf.platform.gl.GL.*;

/** Tracks scene pixels in the last swapped frame, including scenes drawn over gameplay. */
final class SceneFocusPresentation {
    private boolean scenePresented;

    boolean displayAndSwap(BooleanSupplier display, Runnable swap, LongSupplier sceneSubmissions) {
        long before = sceneSubmissions.getAsLong();
        if (!Engine.displayAndSwap(display, swap)) return false;
        scenePresented = sceneSubmissions.getAsLong() != before;
        return true;
    }

    /** A scheduled scene may be drawn earlier than its window swap. */
    void swapPrepared(Runnable swap, long beforeDraw, long afterDraw) {
        swap.run();
        scenePresented = beforeDraw != afterDraw;
    }

    void withdraw(Runnable swap) {
        if (!scenePresented) return;
        // A neutral frame withdraws even a suspended/closed visit without reentering creator
        // drawing, display shaders, capture, or any of the normal display() update owners.
        int framebuffer = glGetInteger(GL_DRAW_FRAMEBUFFER_BINDING);
        boolean scissor = glIsEnabled(GL_SCISSOR_TEST);
        try (var stack = MemoryStack.stackPush()) {
            var mask = stack.malloc(4);
            glGetBooleanv(GL_COLOR_WRITEMASK, mask);
            glBindFramebuffer(GL_DRAW_FRAMEBUFFER, 0);
            int drawBuffer = glGetInteger(GL_DRAW_BUFFER0);
            try {
                int presentationBuffer = presentationBuffer();
                if (presentationBuffer != drawBuffer) glDrawBuffers(presentationBuffer);
                glDisable(GL_SCISSOR_TEST);
                glColorMask(true, true, true, true);
                glClearBufferfv(GL_COLOR, 0, stack.floats(0, 0, 0, 1));
                swap.run();
                scenePresented = false;
            } finally {
                if (glGetInteger(GL_DRAW_BUFFER0) != drawBuffer) glDrawBuffers(drawBuffer);
                glColorMask(mask.get(0) != 0, mask.get(1) != 0, mask.get(2) != 0, mask.get(3) != 0);
                if (scissor) glEnable(GL_SCISSOR_TEST);
                glBindFramebuffer(GL_DRAW_FRAMEBUFFER, framebuffer);
            }
        }
    }

    private static int presentationBuffer() {
        if (isEmbedded()) return GL_BACK;
        // The desktop aggregate GL_BACK is not a single clear-buffer image on all drivers.
        if (glGetBoolean(GL_DOUBLEBUFFER)) return GL_BACK_LEFT;

        // Desktop EGL pbuffers can report single buffering yet expose GL_BACK.
        int readFramebuffer = glGetInteger(GL_READ_FRAMEBUFFER_BINDING);
        glBindFramebuffer(GL_READ_FRAMEBUFFER, 0);
        try {
            int readBuffer = glGetInteger(GL_READ_BUFFER);
            return switch (readBuffer) {
                case GL_BACK -> GL_BACK_LEFT;
                case GL_FRONT, GL_NONE -> GL_FRONT_LEFT;
                default -> readBuffer;
            };
        } finally {
            glBindFramebuffer(GL_READ_FRAMEBUFFER, readFramebuffer);
        }
    }
}
