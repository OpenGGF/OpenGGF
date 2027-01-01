package paradise.ui;

import com.openggf.graphics.GLCommand;
import com.openggf.graphics.GLCommandable;
import com.openggf.graphics.GraphicsManager;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.util.Objects;

/**
 * One uninterrupted menu or HUD pass, shared by all its offset and faded views.
 * LevelOverlayCanvas takes 8-bit alpha. Keep fractional fades and bevels at the
 * original precision by sending their vertices through the host's float batch.
 */
final class GolfRectBatch implements GolfCanvas.Rectangles, GLCommandable {
    private static final int TRIANGLES = 0x0004; // GL_TRIANGLES
    private static final int STRIDE = 6; // x, y, r, g, b, a
    private static final int RECT = 6 * STRIDE;

    private final GraphicsManager graphics;
    private final int height;
    private final GolfCanvas.Buffers buffers;
    private FloatBuffer vertices;

    GolfRectBatch(GraphicsManager graphics, int height, GolfCanvas.Buffers buffers) {
        this.buffers = buffers;
        this.graphics = Objects.requireNonNull(graphics);
        this.height = height;
    }

    @Override public void rect(int x, int y, int w, int h, int rgb, float alpha) {
        if (vertices == null) {
            vertices = buffers.spare == null ? allocate(2048 * RECT) : buffers.spare.clear();
            buffers.spare = null;
            graphics.registerCommand(this);
        } else if (vertices.remaining() < RECT) {
            vertices = allocate(vertices.capacity() * 2).put(vertices.flip());
        }
        float r = (rgb >> 16 & 255) / 255f, g = (rgb >> 8 & 255) / 255f, b = (rgb & 255) / 255f;
        int top = height - y, bottom = top - h;
        vertex(x, top, r, g, b, alpha);
        vertex(x + w, top, r, g, b, alpha);
        vertex(x + w, bottom, r, g, b, alpha);
        vertex(x, top, r, g, b, alpha);
        vertex(x + w, bottom, r, g, b, alpha);
        vertex(x, bottom, r, g, b, alpha);
    }

    private static FloatBuffer allocate(int floats) {
        return ByteBuffer.allocateDirect(floats * Float.BYTES).order(ByteOrder.nativeOrder()).asFloatBuffer();
    }

    private void vertex(int x, int y, float r, float g, float b, float a) {
        vertices.put(x).put(y).put(r).put(g).put(b).put(a);
    }

    @Override public void execute(int cameraX, int cameraY, int cameraWidth, int cameraHeight) {
        if (vertices == null) return;
        try {
            vertices.flip();
            GLCommand.drawBatch(TRIANGLES, vertices, vertices.remaining() / STRIDE, 0, 0,
                    GLCommand.BlendType.ONE_MINUS_SRC_ALPHA);
        } finally {
            discard();
        }
    }

    @Override public void discard() {
        if (vertices != null && (buffers.spare == null || vertices.capacity() > buffers.spare.capacity())) {
            buffers.spare = vertices;
        }
        vertices = null;
    }
}
