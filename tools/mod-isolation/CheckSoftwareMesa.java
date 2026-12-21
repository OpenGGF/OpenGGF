package com.openggf.desktop;

import org.lwjgl.opengl.GL;
import java.nio.ByteBuffer;
import java.nio.file.Path;

import static org.lwjgl.opengl.GL11.*;

/**
 * Check the portable worker renderer against a trusted, absolute OSMesa library.
 * Origin: qualification of Windows and macOS game workers on a display-free host.
 * This standalone probe checks the GL binding only. It does not test the OS supervisor.
 */
public final class CheckSoftwareMesa {
    private CheckSoftwareMesa() { }

    public static void main(String[] args) {
        if (args.length != 1) throw new IllegalArgumentException("Expected a trusted absolute OSMesa library path");
        try (var context = SoftwareMesaContext.open(Path.of(args[0]), 320, 224)) {
            var caps = GL.createCapabilities();
            if (!caps.OpenGL41) throw new IllegalStateException("No OpenGL 4.1 core support");
            glViewport(0, 0, 320, 224);
            glClearColor(0.25f, 0.5f, 0.75f, 1);
            glClear(GL_COLOR_BUFFER_BIT);
            var rgba = ByteBuffer.allocateDirect(320 * 224 * 4);
            glReadPixels(0, 0, 320, 224, GL_RGBA, GL_UNSIGNED_BYTE, rgba);
            if (glGetError() != GL_NO_ERROR) throw new IllegalStateException("Failed GL readback");
            for (int offset = 0; offset < rgba.capacity(); offset += 4) {
                if (rgba.getInt(offset) != 0x4080bfff) throw new IllegalStateException("Incorrect pixel at " + offset);
            }
            System.out.println("PASS " + glGetString(GL_RENDERER) + " " + glGetString(GL_VERSION));
        }
    }
}
