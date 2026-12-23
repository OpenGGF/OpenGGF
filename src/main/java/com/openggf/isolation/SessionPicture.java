package com.openggf.isolation;

import com.openggf.graphics.TexturedQuadRenderer;

import java.nio.ByteBuffer;

import static com.openggf.platform.gl.GL.*;

/** Upload only raw, fixed-size pixels using a host-owned shader and texture. */
final class SessionPicture {
    private final ByteBuffer pixels = ByteBuffer.allocateDirect(SessionWire.VIDEO_BYTES);
    private int texture;
    private Object context;

    void draw(SessionClient client, TexturedQuadRenderer renderer) {
        if (context != glContext()) {
            texture = 0;
            context = glContext();
        }
        if (client.copyLatest(pixels)) {
            glActiveTexture(GL_TEXTURE0);
            if (texture == 0) {
                texture = glGenTextures();
                glBindTexture(GL_TEXTURE_2D, texture);
                glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_NEAREST);
                glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_NEAREST);
                glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA, SessionWire.WIDTH, SessionWire.HEIGHT,
                        0, GL_RGBA, GL_UNSIGNED_BYTE, pixels);
            } else {
                glBindTexture(GL_TEXTURE_2D, texture);
                glTexSubImage2D(GL_TEXTURE_2D, 0, 0, 0, SessionWire.WIDTH, SessionWire.HEIGHT,
                        GL_RGBA, GL_UNSIGNED_BYTE, pixels);
            }
        }
        if (texture != 0) {
            glDisable(GL_BLEND);
            renderer.drawTexture(texture, 0, 0, SessionWire.WIDTH, SessionWire.HEIGHT);
            glEnable(GL_BLEND);
            glBlendFunc(GL_SRC_ALPHA, GL_ONE_MINUS_SRC_ALPHA);
        }
    }

    private static Object glContext() { return com.openggf.platform.gl.GL.getCapabilities(); }

    void release() {
        if (texture != 0 && context == glContext()) glDeleteTextures(texture);
        texture = 0;
        context = null;
    }
}
