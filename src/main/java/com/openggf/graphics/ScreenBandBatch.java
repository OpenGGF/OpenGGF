package com.openggf.graphics;

import com.openggf.platform.memory.MemoryUtil;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.FloatBuffer;

import static com.openggf.platform.gl.GL.*;

/**
 * Screen-space tiles with independent window-pixel Y scissors. Keep the original
 * quad (including its UV inset) at fractional scale. Cutting the quad at a line
 * boundary changes both rasterisation ties and the interpolated texture samples.
 * Owned by one instanced renderer. Each submission drains synchronously.
 */
final class ScreenBandBatch {
    private static final int FLOATS = 4;
    private static final int CAPACITY = 4096;
    private final GraphicsManager graphics;
    private final GLCommandable draw = (x, y, w, h) -> execute();
    private final float[] data = new float[CAPACITY * FLOATS];
    private PatternAtlas atlas;
    private FloatBuffer buffer;
    private ShaderProgram shader;
    private int projection, atlasSize, vao, vbo;
    private int used, page;

    ScreenBandBatch(GraphicsManager graphics) {
        this.graphics = graphics;
    }

    void begin() {
        used = 0;
        atlas = graphics.getPatternAtlas();
        if (shader != null) return;
        try {
            shader = new ShaderProgram("shaders/shader_screen_band.vert", "shaders/shader_screen_band.frag");
        } catch (IOException failure) {
            throw new UncheckedIOException(failure);
        }
        shader.cacheUniformLocations();
        projection = glGetUniformLocation(shader.getProgramId(), "ProjectionMatrix");
        atlasSize = glGetUniformLocation(shader.getProgramId(), "Atlas");
        buffer = MemoryUtil.memAllocFloat(data.length);
        vao = glGenVertexArrays();
        vbo = glGenBuffers();
        glBindVertexArray(vao);
        glBindBuffer(GL_ARRAY_BUFFER, vbo);
        glVertexAttribPointer(0, FLOATS, GL_FLOAT, false, FLOATS * Float.BYTES, 0L);
        glEnableVertexAttribArray(0);
        glVertexAttribDivisor(0, 1);
        glBindBuffer(GL_ARRAY_BUFFER, 0);
        glBindVertexArray(0);
    }

    void tile(int id, int word, int x, int y, int bottom, int top) {
        var entry = atlas.getEntry(id);
        if (entry == null) return;
        if (used == data.length || (used != 0 && entry.atlasIndex() != page)) flush();
        page = entry.atlasIndex();
        // Both integers fit exactly in binary32. Screen X includes a partially
        // visible tile on the left. Each atlas axis holds at most 256 tiles.
        data[used++] = (y + 8) * 16384 + x + 8;
        data[used++] = entry.tileX() | entry.tileY() << 8 | ((word >> 11) & 15) << 16;
        data[used++] = bottom;
        data[used++] = top;
    }

    void finish() {
        try {
            flush();
        } finally {
            atlas = null;
        }
    }

    private void flush() {
        if (used == 0) return;
        try {
            graphics.registerCommand(draw);
            graphics.flushScreenSpace();
        } finally {
            used = 0;
        }
    }

    private void execute() {
        boolean shared = driver() instanceof com.openggf.platform.gl.GlesState;
        int paletteUnit = shared ? 3 : 0, atlasUnit = shared ? 2 : 1;
        shader.use();
        glUniformMatrix4fv(projection, false, graphics.getProjectionMatrixBuffer());
        glUniform3f(atlasSize, atlas.getAtlasWidth(), atlas.getAtlasHeight(), PatternAtlas.UV_INSET_PIXELS);
        glActiveTexture(GL_TEXTURE0 + paletteUnit);
        glBindTexture(GL_TEXTURE_2D, graphics.getCombinedPaletteTextureId());
        glUniform1i(shader.getPaletteLocation(), paletteUnit);
        glActiveTexture(GL_TEXTURE0 + atlasUnit);
        glBindTexture(GL_TEXTURE_2D, graphics.getPatternAtlasTextureId(page));
        glUniform1i(shader.getIndexedColorTextureLocation(), atlasUnit);
        glEnable(GL_BLEND);
        glBlendFunc(GL_SRC_ALPHA, GL_ONE_MINUS_SRC_ALPHA);
        glBindVertexArray(vao);
        glBindBuffer(GL_ARRAY_BUFFER, vbo);
        buffer.clear().put(data, 0, used).flip();
        glBufferData(GL_ARRAY_BUFFER, buffer, GL_DYNAMIC_DRAW);
        glDrawArraysInstanced(GL_TRIANGLE_STRIP, 0, 4, used / FLOATS);
        glBindBuffer(GL_ARRAY_BUFFER, 0);
        glBindVertexArray(0);
        shader.stop();
        glDisable(GL_BLEND);
        PatternRenderCommand.resetFrameState();
    }

    void cleanup() {
        if (shader != null) shader.cleanup();
        if (buffer != null) MemoryUtil.memFree(buffer);
        if (vbo != 0) glDeleteBuffers(vbo);
        if (vao != 0) glDeleteVertexArrays(vao);
    }
}
