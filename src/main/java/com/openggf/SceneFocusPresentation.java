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
            float[] clear = new float[4];
            glGetFloatv(GL_COLOR_CLEAR_VALUE, clear);
            // The window keeps its own draw buffer. glDrawBuffers cannot restore the default
            // GL_BACK before OpenGL 4.5, so a plain clear is the call every driver accepts.
            glBindFramebuffer(GL_DRAW_FRAMEBUFFER, 0);
            try {
                glDisable(GL_SCISSOR_TEST);
                glColorMask(true, true, true, true);
                glClearColor(0, 0, 0, 1);
                glClear(GL_COLOR_BUFFER_BIT);
                swap.run();
                scenePresented = false;
            } finally {
                glClearColor(clear[0], clear[1], clear[2], clear[3]);
                glColorMask(mask.get(0) != 0, mask.get(1) != 0, mask.get(2) != 0, mask.get(3) != 0);
                if (scissor) glEnable(GL_SCISSOR_TEST);
                glBindFramebuffer(GL_DRAW_FRAMEBUFFER, framebuffer);
            }
        }
    }
}
