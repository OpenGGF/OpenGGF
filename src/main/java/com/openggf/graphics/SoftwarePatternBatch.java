package com.openggf.graphics;

import com.openggf.platform.memory.MemoryUtil;

import java.nio.FloatBuffer;

import static com.openggf.graphics.InstancedPatternRenderer.FLOATS_PER_INSTANCE;
import static com.openggf.platform.gl.GL.*;

/**
 * SwiftShader pays for each instance of a strip, even within one draw.
 * Expand the same two triangles in order, after ordinary batch admission.
 * The driver still sees the original shader, palette, priority mask and texture.
 */
final class SoftwarePatternBatch {
    private static final int TILES = 512;
    private static final int FLOATS_PER_VERTEX = 8;
    private static final int[] CORNERS = {0, 1, 2, 2, 1, 3};
    private final float[] tiles = new float[TILES * FLOATS_PER_INSTANCE];
    private final float[] vertices = new float[TILES * CORNERS.length * FLOATS_PER_VERTEX];
    private final FloatBuffer upload = MemoryUtil.memAllocFloat(vertices.length);

    static boolean supports(String renderer) {
        return renderer != null && renderer.contains("SwiftShader");
    }

    long capacityBytes() {
        return (long) vertices.length * Float.BYTES;
    }

    void configureAttributes() {
        // shader_instanced.vert adds VertexPos * InstanceSize to InstancePos
        // and mixes the two UVs. Supply the final position and UV at each
        // corner. The two trailing zeroes are shared by the unused inputs.
        attribute(0, 2, 6); // VertexPos
        attribute(1, 2, 0); // InstancePos
        attribute(2, 2, 6); // InstanceSize
        attribute(3, 2, 2); // InstanceUv0
        attribute(4, 2, 2); // InstanceUv1
        attribute(5, 1, 4); // InstancePalette
        attribute(6, 1, 5); // InstanceHighPriority
    }

    private static void attribute(int index, int size, int offset) {
        glVertexAttribPointer(index, size, GL_FLOAT, false, FLOATS_PER_VERTEX * Float.BYTES,
                (long) offset * Float.BYTES);
        glEnableVertexAttribArray(index);
    }

    void draw(FloatBuffer instances, int count) {
        // Bound scratch space independently of the number of queued batches.
        instances.rewind();
        for (int left = count; left > 0; left -= TILES) {
            int batch = Math.min(left, TILES);
            instances.get(tiles, 0, batch * FLOATS_PER_INSTANCE);
            int used = 0;
            for (int i = 0; i < batch * FLOATS_PER_INSTANCE; i += FLOATS_PER_INSTANCE) {
                for (int corner : CORNERS) {
                    int x = corner & 1, y = corner >> 1;
                    vertices[used++] = tiles[i] + x * tiles[i + 2];
                    vertices[used++] = tiles[i + 1] + y * tiles[i + 3];
                    vertices[used++] = tiles[i + 4 + 2 * x];
                    vertices[used++] = tiles[i + 5 + 2 * y];
                    vertices[used++] = tiles[i + 8];
                    vertices[used++] = tiles[i + 9];
                    used += 2;
                }
            }
            upload.clear();
            upload.put(vertices, 0, used);
            upload.flip();
            glBufferSubData(GL_ARRAY_BUFFER, 0, upload);
            glDrawArrays(GL_TRIANGLES, 0, batch * CORNERS.length);
        }
    }

    void close() {
        MemoryUtil.memFree(upload);
    }
}
