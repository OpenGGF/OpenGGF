package com.openggf.platform.gl;

import java.util.function.Consumer;

/**
 * Optional diagnostics on the current GL context thread. Elapsed times
 * measure calls on the host. Byte counts describe submitted payloads.
 */
public interface GlFrameProfile extends AutoCloseable {
    /** Implemented by hosts with a separate, opt-in instrumented driver. */
    interface Source {
        GlFrameProfile beginFrameProfile();
    }

    static GlFrameProfile open() {
        if (GL.driver() instanceof Source source) {
            return source.beginFrameProfile();
        }
        throw new IllegalStateException("This GL driver does not provide frame measurements");
    }

    /** A host call and the interval between its two GL completion timestamps, in nanoseconds. */
    record Upload(int frame, int call, String source, long bytes, int width, int height, long hostNs, long glSpanNs) {}

    /** Opt in before the first reset. Deliver records only on close, outside the timed loop. */
    void timeUploads(int frame, Consumer<Upload> uploadReceiver);

    /** A trace may reset several times before it consumes a gameplay step. */
    void reset();
    void measured(int frame);

    long finishNs();
    long uploadNs();
    long longestUploadNs();
    long textureBytes();
    long bufferBytes();
    long unpackBytes();
    int uploads();
    int draws();

    @Override void close();
}
