package com.openggf.platform;

import java.nio.ByteBuffer;
import java.nio.ShortBuffer;
import java.util.Objects;

/** Host Vorbis operations used after the engine has selected its decode budgets. */
public interface VorbisDecoder {
    record OpenResult(long handle, int error) { }
    record Info(int sampleRate, int channels) { }

    static void install(VorbisDecoder decoder) {
        Selection.installed = Objects.requireNonNull(decoder);
    }

    static void clear() {
        Selection.installed = null;
    }

    static VorbisDecoder current() {
        VorbisDecoder installed = Selection.installed;
        return installed != null ? installed : PlatformRuntime.hostOrDesktop().vorbisDecoder();
    }

    final class Selection {
        private static volatile VorbisDecoder installed;

        private Selection() { }
    }

    ByteBuffer allocateInput(int bytes);
    void freeInput(ByteBuffer input);
    OpenResult open(ByteBuffer input);
    Info info(long handle);
    /** The last page's timestamp in frames; it exceeds the audio in a file that starts above zero. */
    int streamLength(long handle);
    ShortBuffer allocatePcm(int samples);
    int decode(long handle, int channels, ShortBuffer target);
    void close(long handle);
    void freePcm(ShortBuffer pcm);
}
