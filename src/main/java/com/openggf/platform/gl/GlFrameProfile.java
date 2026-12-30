package com.openggf.platform.gl;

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

    void reset();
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
