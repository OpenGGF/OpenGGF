package com.openggf.tools;

import com.openggf.desktop.LwjglGlDriver;
import com.openggf.platform.gl.GL;
import com.openggf.platform.gl.GlDriver;

import java.nio.ByteBuffer;
import java.nio.FloatBuffer;

import static com.openggf.platform.gl.GL.*;

/**
 * Opt-in counters for the desktop level probes. Only the benchmark thread has a
 * current context. Bind the same LWJGL calls directly, without reflection, extra
 * fences, readbacks or timer queries. No counters run in the normal driver.
 *
 * <p>Count logical client payload once, even for sub-rectangles with a row
 * stride. An unpack-buffer offset refers to bytes already submitted by a
 * buffer write. Keep it separate from client traffic. Storage specifications
 * with no data are not uploads. These are API costs, not PCIe or GPU timings.
 */
final class BenchmarkGlDriver extends LwjglGlDriver implements AutoCloseable {
    private final GlDriver previous;
    long finishNs, uploadNs, longestUploadNs;
    long textureBytes, bufferBytes, unpackBytes;
    int uploads, draws;

    BenchmarkGlDriver() {
        previous = GL.driver();
        if (previous.getClass() != LwjglGlDriver.class) {
            throw new IllegalStateException("Frame details require the desktop LWJGL driver");
        }
        GL.install(this);
    }

    @Override public void close() {
        GL.install(previous);
    }

    void reset() {
        finishNs = uploadNs = longestUploadNs = textureBytes = bufferBytes = unpackBytes = 0;
        uploads = draws = 0;
    }

    static long pixels(int width, int height, int format, int type) {
        int channels = switch (format) {
            case GL_RED -> 1;
            case GL_RGBA -> 4;
            default -> throw new IllegalArgumentException("Unmeasured texture format " + format);
        };
        int elementSize = switch (type) {
            case GL_UNSIGNED_BYTE -> 1;
            case GL_FLOAT -> Float.BYTES;
            default -> throw new IllegalArgumentException("Unmeasured texture type " + type);
        };
        return (long) width * height * channels * elementSize;
    }

    private void uploaded(long start) {
        long duration = System.nanoTime() - start;
        uploadNs += duration;
        longestUploadNs = Math.max(longestUploadNs, duration);
        uploads++;
    }

    @Override public void glBufferData(int target, FloatBuffer data, int usage) {
        bufferBytes += (long) data.remaining() * Float.BYTES;
        long start = System.nanoTime();
        super.glBufferData(target, data, usage);
        uploaded(start);
    }

    @Override public void glBufferSubData(int target, long offset, ByteBuffer data) {
        bufferBytes += data.remaining();
        long start = System.nanoTime();
        super.glBufferSubData(target, offset, data);
        uploaded(start);
    }

    @Override public void glBufferSubData(int target, long offset, FloatBuffer data) {
        bufferBytes += (long) data.remaining() * Float.BYTES;
        long start = System.nanoTime();
        super.glBufferSubData(target, offset, data);
        uploaded(start);
    }

    @Override public void glTexImage2D(int target, int level, int internal, int w, int h, int border,
                                       int format, int type, ByteBuffer data) {
        long start = System.nanoTime();
        super.glTexImage2D(target, level, internal, w, h, border, format, type, data);
        if (data != null) {
            uploaded(start);
            textureBytes += pixels(w, h, format, type);
        }
    }

    @Override public void glTexImage2D(int target, int level, int internal, int w, int h, int border,
                                       int format, int type, FloatBuffer data) {
        long start = System.nanoTime();
        super.glTexImage2D(target, level, internal, w, h, border, format, type, data);
        if (data != null) {
            uploaded(start);
            textureBytes += pixels(w, h, format, type);
        }
    }

    @Override public void glTexSubImage2D(int target, int level, int x, int y, int w, int h,
                                          int format, int type, ByteBuffer data) {
        long start = System.nanoTime();
        super.glTexSubImage2D(target, level, x, y, w, h, format, type, data);
        uploaded(start);
        textureBytes += pixels(w, h, format, type);
    }

    @Override public void glTexSubImage2D(int target, int level, int x, int y, int w, int h,
                                          int format, int type, FloatBuffer data) {
        long start = System.nanoTime();
        super.glTexSubImage2D(target, level, x, y, w, h, format, type, data);
        uploaded(start);
        textureBytes += pixels(w, h, format, type);
    }

    @Override public void glTexSubImage2D(int target, int level, int x, int y, int w, int h,
                                          int format, int type, long offset) {
        long start = System.nanoTime();
        super.glTexSubImage2D(target, level, x, y, w, h, format, type, offset);
        uploaded(start);
        unpackBytes += pixels(w, h, format, type);
    }

    @Override public void glFinish() {
        long start = System.nanoTime();
        super.glFinish();
        finishNs += System.nanoTime() - start;
    }

    @Override public void glDrawArrays(int mode, int first, int count) {
        super.glDrawArrays(mode, first, count);
        draws++;
    }

    @Override public void glDrawArraysInstanced(int mode, int first, int count, int instances) {
        super.glDrawArraysInstanced(mode, first, count, instances);
        draws++;
    }
}
