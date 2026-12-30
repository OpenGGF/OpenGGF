package com.openggf.desktop;

import com.openggf.platform.gl.GlFrameProfile.Upload;
import org.lwjgl.opengl.GL;

import java.util.Objects;
import java.util.function.Consumer;

import static org.lwjgl.opengl.GL15.*;
import static org.lwjgl.opengl.GL33.*;

/**
 * Bracket each upload of one measured update with GL timestamps. Allocate
 * before the run and read only after it. These spans can include idle time
 * and dependencies. Adding markers can change how the driver batches work.
 */
final class UploadQueries implements AutoCloseable {
    private static final int LIMIT = 512;
    private final int[] names = new int[2 * LIMIT];
    private final long[] host = new long[LIMIT];
    private final long[] bytes = new long[LIMIT];
    private final String[] kinds = new String[LIMIT];
    private final int[] widths = new int[LIMIT];
    private final int[] heights = new int[LIMIT];
    private final int target;
    private final Consumer<Upload> uploadReceiver;
    private int next, count;
    private boolean active, recorded;

    static boolean supported() {
        var caps = GL.getCapabilities();
        return (caps.OpenGL33 || caps.GL_ARB_timer_query)
                && glGetQueryi(GL_TIMESTAMP, GL_QUERY_COUNTER_BITS) == Long.SIZE;
    }

    UploadQueries(int target, Consumer<Upload> uploadReceiver) {
        if (!supported()) {
            throw new IllegalStateException("Upload diagnostics require 64-bit desktop GL timestamps");
        }
        if (target < 0) throw new IllegalArgumentException("Upload frame must be nonnegative");
        this.target = target;
        this.uploadReceiver = Objects.requireNonNull(uploadReceiver);
        glGenQueries(names);
    }

    /** A trace may retry setup several times before the next gameplay update. */
    void begin() {
        active = next == target;
        if (active) count = 0;
    }

    void measured(int frame) {
        if (active && frame == target) recorded = true;
        active = false;
        next = frame + 1;
    }

    void before() {
        if (!active) return;
        if (count >= LIMIT) throw new IllegalStateException("Too many uploads for a single frame");
        glQueryCounter(names[2 * count], GL_TIMESTAMP);
    }

    void after(long duration, String kind, long size, int w, int h) {
        if (!active) return;
        glQueryCounter(names[2 * count + 1], GL_TIMESTAMP);
        kinds[count] = kind;
        bytes[count] = size;
        widths[count] = w;
        heights[count] = h;
        host[count] = duration;
        count++;
    }

    @Override public void close() {
        try {
            if (!recorded) return;
            for (int i = 0; i < count; ++i) {
                long start = glGetQueryObjectui64(names[2 * i], GL_QUERY_RESULT);
                long span = glGetQueryObjectui64(names[2 * i + 1], GL_QUERY_RESULT) - start;
                if (span < 0) throw new IllegalStateException("Non-monotonic GL timestamps");
                uploadReceiver.accept(new Upload(target, i, kinds[i], bytes[i], widths[i], heights[i], host[i], span));
            }
        } finally {
            glDeleteQueries(names);
        }
    }
}
