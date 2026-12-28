package com.openggf.game.competition;

import com.openggf.graphics.GraphicsManager;
import com.openggf.graphics.PaletteUploadPresentation;
import com.openggf.graphics.PaletteView;
import com.openggf.util.FboHelper;
import com.openggf.platform.memory.MemoryUtil;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Objects;
import static com.openggf.platform.gl.GL.*;

/**
 * Presents a composed {@link NativeMenuRaster.Picture}: CRAM fade and display
 * conversion, then one nearest-neighbour blit into the current viewport.
 */
public final class NativeMenuRasterRenderer implements AutoCloseable {
    private final GraphicsManager graphics;
    private FboHelper.FboHandle image;
    private ByteBuffer rgba;
    private boolean drawing;
    private boolean closed;

    public NativeMenuRasterRenderer(GraphicsManager graphics) {
        this.graphics = Objects.requireNonNull(graphics, "graphics");
    }

    public void draw(NativeMenuRaster.Picture picture, PaletteView[] palettes) {
        if (closed) throw new IllegalStateException("Native menu renderer has closed");
        if (!graphics.isGlInitialized()) throw new IllegalStateException("Native menu needs an owned GL context");
        int[] pixels = picture.rgb(palettes, PaletteUploadPresentation.displayedFade(graphics),
                graphics.getDisplayColorProfile(), graphics.getDisplayColorExpansion());
        graphics.flushPatternBatch();
        graphics.registerCommand((cameraX, cameraY, width, height) -> drawPixels(pixels));
    }

    private void drawPixels(int[] pixels) {
        if (closed) return; // A command queued before close cannot recreate retired GL resources.
        if (drawing) throw new IllegalStateException("Nested native menu draw");
        int read = glGetInteger(GL_READ_FRAMEBUFFER_BINDING), draw = glGetInteger(GL_DRAW_FRAMEBUFFER_BINDING);
        int texture = glGetInteger(GL_TEXTURE_BINDING_2D), unpack = glGetInteger(GL_PIXEL_UNPACK_BUFFER_BINDING);
        int alignment = glGetInteger(GL_UNPACK_ALIGNMENT), rowLength = glGetInteger(GL_UNPACK_ROW_LENGTH);
        int skipRows = glGetInteger(GL_UNPACK_SKIP_ROWS), skipPixels = glGetInteger(GL_UNPACK_SKIP_PIXELS);
        int[] viewport = new int[4], scissor = new int[4];
        glGetIntegerv(GL_VIEWPORT, viewport); glGetIntegerv(GL_SCISSOR_BOX, scissor);
        boolean scissorOn = glIsEnabled(GL_SCISSOR_TEST);
        drawing = true;
        try {
            glBindBuffer(GL_PIXEL_UNPACK_BUFFER, 0);
            glPixelStorei(GL_UNPACK_ALIGNMENT, 1); glPixelStorei(GL_UNPACK_ROW_LENGTH, 0);
            glPixelStorei(GL_UNPACK_SKIP_ROWS, 0); glPixelStorei(GL_UNPACK_SKIP_PIXELS, 0);
            if (image == null) {
                image = FboHelper.createColorOnly(NativeMenuRaster.WIDTH, NativeMenuRaster.HEIGHT, GL_CLAMP_TO_EDGE);
                if (image == null) throw new IllegalStateException("Cannot create native menu image");
                rgba = MemoryUtil.memAlloc(NativeMenuRaster.WIDTH * NativeMenuRaster.HEIGHT * 4);
            }
            packRgba(pixels, rgba);
            glBindTexture(GL_TEXTURE_2D, image.textureId());
            glTexSubImage2D(GL_TEXTURE_2D, 0, 0, 0, NativeMenuRaster.WIDTH, NativeMenuRaster.HEIGHT,
                    GL_RGBA, GL_UNSIGNED_BYTE, rgba);
            glDisable(GL_SCISSOR_TEST);
            glBindFramebuffer(GL_READ_FRAMEBUFFER, image.fboId());
            glBindFramebuffer(GL_DRAW_FRAMEBUFFER, draw);
            int[] dst = destinationRect(viewport, graphics.getProjectionWidth());
            glBlitFramebuffer(0, 0, NativeMenuRaster.WIDTH, NativeMenuRaster.HEIGHT,
                    dst[0], dst[1], dst[2], dst[3],
                    GL_COLOR_BUFFER_BIT, GL_NEAREST);
        } finally {
            glBindFramebuffer(GL_READ_FRAMEBUFFER, read); glBindFramebuffer(GL_DRAW_FRAMEBUFFER, draw);
            glBindTexture(GL_TEXTURE_2D, texture); glBindBuffer(GL_PIXEL_UNPACK_BUFFER, unpack);
            glPixelStorei(GL_UNPACK_ALIGNMENT, alignment); glPixelStorei(GL_UNPACK_ROW_LENGTH, rowLength);
            glPixelStorei(GL_UNPACK_SKIP_ROWS, skipRows); glPixelStorei(GL_UNPACK_SKIP_PIXELS, skipPixels);
            glScissor(scissor[0], scissor[1], scissor[2], scissor[3]);
            if (scissorOn) glEnable(GL_SCISSOR_TEST); else glDisable(GL_SCISSOR_TEST);
            drawing = false;
        }
    }

    /** Bottom row first for GL. Write R, G, B, A in that order on either host byte order. */
    static void packRgba(int[] pixels, ByteBuffer rgba) {
        rgba.clear().order(ByteOrder.BIG_ENDIAN);
        for (int y = NativeMenuRaster.HEIGHT - 1; y >= 0; y--) {
            int start = y * NativeMenuRaster.WIDTH;
            for (int x = 0; x < NativeMenuRaster.WIDTH; x++) {
                rgba.putInt((pixels[start + x] << 8) | 0xFF);
            }
        }
        rgba.flip().order(ByteOrder.nativeOrder());
    }

    /**
     * Maps the fixed 320x224 native menu raster into the active viewport without horizontal
     * stretching when the projection width is wider than 320px.
     */
    static int[] destinationRect(int[] viewport, int projectionWidth) {
        int x = viewport[0];
        int y = viewport[1];
        int width = viewport[2];
        int height = viewport[3];
        int logicalWidth = Math.max(NativeMenuRaster.WIDTH, projectionWidth);
        if (logicalWidth <= NativeMenuRaster.WIDTH || width <= 0 || height <= 0) {
            return new int[]{x, y, x + width, y + height};
        }
        int dstWidth = Math.max(1, Math.min(width,
                (int) Math.round(width * (double) NativeMenuRaster.WIDTH / logicalWidth)));
        int dstX = x + (width - dstWidth) / 2;
        return new int[]{dstX, y, dstX + dstWidth, y + height};
    }

    @Override public void close() {
        if (drawing) throw new IllegalStateException("Cannot close an active native menu renderer");
        if (closed) return;
        closed = true;
        FboHelper.destroy(image); image = null;
        if (rgba != null) { MemoryUtil.memFree(rgba); rgba = null; }
    }
}
