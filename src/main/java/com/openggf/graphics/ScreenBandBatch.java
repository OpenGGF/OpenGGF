package com.openggf.graphics;

import com.openggf.platform.memory.MemoryUtil;

import java.io.IOException;
import java.nio.FloatBuffer;

import static com.openggf.platform.gl.GL.*;

/**
 * Screen-space tiles with independent window-pixel Y scissors. Clip the quad
 * before rasterisation except at nearest-sampling ties, where changing the
 * triangles can move an interpolated coordinate across a texel boundary.
 * Owned by one instanced renderer. Each submission drains synchronously.
 */
final class ScreenBandBatch {
    private static final int FLOATS = 4;
    private static final int CAPACITY = 4096;
    private final GraphicsManager graphics;
    private final GLCommandable draw = (x, y, w, h) -> execute();
    private final ShaderProgram shader;
    private final int projection, atlasSize, viewport, vao, vbo;
    private PatternAtlas atlas;
    private float[] data;
    private FloatBuffer buffer;
    private int used, page;
    private int width, height, logicalWidth;
    private boolean[] tiesX, tiesY;

    ScreenBandBatch(GraphicsManager graphics) throws IOException {
        this.graphics = graphics;
        shader = new ShaderProgram("shaders/shader_screen_band.vert", "shaders/shader_screen_band.frag");
        shader.cacheUniformLocations();
        projection = glGetUniformLocation(shader.getProgramId(), "ProjectionMatrix");
        atlasSize = glGetUniformLocation(shader.getProgramId(), "Atlas");
        viewport = glGetUniformLocation(shader.getProgramId(), "ViewportY");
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

    void begin() {
        used = 0;
        atlas = graphics.getPatternAtlas();
        if (buffer == null) {
            data = new float[CAPACITY * FLOATS];
            buffer = MemoryUtil.memAllocFloat(data.length);
        }
        if (width != graphics.getViewportWidth() || logicalWidth != graphics.getProjectionWidth()) {
            width = graphics.getViewportWidth();
            logicalWidth = graphics.getProjectionWidth();
            tiesX = samplingTies(logicalWidth, width);
        }
        if (height != graphics.getViewportHeight()) {
            height = graphics.getViewportHeight();
            tiesY = samplingTies(224, height);
        }
    }

    // Invert the atlas UV inset for each of the seven internal texel edges.
    // Flips reverse the same set. Include a leading tile for negative origins.
    // Keep a margin of 1/128 window pixel or eight float ulps at the far edge
    // of a 2048-texel atlas, whichever covers more interpolation roundoff.
    // This covers GPUs that snap vertices to 1/256 pixel. GLES also allows 1/16,
    // where a trimmed tile may pick the neighbouring texel on a few rows.
    // A margin wide enough for that would leave many more tiles untrimmed.
    private static boolean[] samplingTies(int length, int pixels) {
        double scale = (double) pixels / length;
        double margin = Math.max(1.0 / 128, 8 * Math.ulp(2048f) * scale);
        double inset = PatternAtlas.UV_INSET_PIXELS;
        boolean[] ties = new boolean[length + 8];
        for (int edge = 1; edge < 8; edge++) {
            double offset = (edge - inset) * 8 / (8 - 2 * inset);
            for (int i = 0; i < ties.length; i++) {
                double pixel = (i - 8 + offset) * scale;
                if (Math.abs(pixel - Math.floor(pixel) - 0.5) <= margin) ties[i] = true;
            }
        }
        return ties;
    }

    void tile(int id, int word, int x, int y, int bottom, int top) {
        var entry = atlas.getEntry(id);
        if (entry == null) return;
        if (used == data.length || (used != 0 && entry.atlasIndex() != page)) flush();
        page = entry.atlasIndex();
        // Both integers fit exactly in binary32. Screen X includes a partially
        // visible tile on the left. Each atlas axis holds at most 256 tiles.
        // A negative position keeps the original quad. Even X ties matter:
        // cutting only Y changes the diagonal used for interpolation.
        int position = (y + 8) * 16384 + x + 8;
        data[used++] = tiesX[x + 8] || tiesY[y + 8] ? -position : position;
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
        glUniform2f(viewport, graphics.getViewportY(), height);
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
        shader.cleanup();
        glDeleteBuffers(vbo);
        glDeleteVertexArrays(vao);
    }

    void releaseBuffer() {
        if (buffer != null) MemoryUtil.memFree(buffer);
        buffer = null;
        data = null;
        atlas = null;
    }
}
