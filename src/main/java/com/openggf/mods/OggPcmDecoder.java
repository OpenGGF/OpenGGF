package com.openggf.mods;

import com.openggf.io.ModInputLimits;
import com.openggf.io.ModLimitExceededException;
import com.openggf.platform.VorbisDecoder;
import com.openggf.platform.VorbisDecoder.Info;
import com.openggf.platform.VorbisDecoder.OpenResult;

import java.io.IOException;
import java.lang.ref.Reference;
import java.nio.ByteBuffer;
import java.nio.ShortBuffer;
import java.util.Objects;

/** Bounded stb_vorbis handle decoder; metadata is validated before native PCM allocation. */
public final class OggPcmDecoder {
    private final VorbisDecoder api;
    private final AllocationProbe probe;

    public OggPcmDecoder() { this(null, AllocationProbe.NONE); }
    OggPcmDecoder(AllocationProbe probe) { this(null, probe); }
    OggPcmDecoder(VorbisDecoder api, AllocationProbe probe) {
        this.api = api;
        this.probe = Objects.requireNonNull(probe, "probe");
    }

    public PcmData decode(byte[] encoded, ModInputLimits limits) throws IOException {
        return decode(encoded, limits, limits.maxAudioTrackPcmBytes(),
                limits.maxAudioTrackSeconds(), "track");
    }

    PcmData decode(byte[] encoded, ModInputLimits limits, long maxPcmBytes,
                   int maxSeconds, String limitName) throws IOException {
        Objects.requireNonNull(encoded, "encoded");
        Objects.requireNonNull(limits, "limits");
        if (encoded.length == 0) throw new IOException("OGG asset is empty");
        if (encoded.length > limits.maxAssetBytes()) throw new ModLimitExceededException("OGG asset is oversized");
        if (Math.multiplyExact((long) encoded.length, 2L) > limits.maxAudioCacheBytes()) {
            throw new ModLimitExceededException("OGG compressed heap/direct input exceeds working budget");
        }
        VorbisDecoder api = this.api != null ? this.api : VorbisDecoder.current();
        ByteBuffer directInput = null;
        ShortBuffer nativePcm = null;
        long handle = 0;
        try {
            directInput = api.allocateInput(encoded.length);
            directInput.put(encoded).flip();
            OpenResult opened = api.open(directInput);
            handle = opened.handle();
            if (handle == 0) throw new IOException("Unable to open OGG/Vorbis stream: " + opened.error());
            Info info = api.info(handle);
            int rate = info.sampleRate();
            int channels = info.channels();
            int frames = OggFrameCount.correct(encoded, api.streamLength(handle));
            if (frames <= 0) throw new IOException("OGG stream has no decodable frames");
            long sampleCount = Math.multiplyExact((long) frames, channels);
            long pcmBytes = Math.multiplyExact(sampleCount, Short.BYTES);
            PcmDecoder.validateMetadata(rate, channels, pcmBytes, encoded.length, limits,
                    maxPcmBytes, maxSeconds, limitName);
            if (sampleCount > Integer.MAX_VALUE) throw new ModLimitExceededException("OGG sample count exceeds Java array limit");
            probe.beforeNativePcmAllocation(pcmBytes);
            nativePcm = api.allocatePcm((int) sampleCount);
            int decodedFrames = 0;
            while (decodedFrames < frames) {
                int sampleOffset = Math.multiplyExact(decodedFrames, channels);
                nativePcm.position(sampleOffset);
                int read = api.decode(handle, channels, nativePcm.slice());
                if (read <= 0) throw new IOException("OGG stream truncated during decode");
                decodedFrames = Math.addExact(decodedFrames, read);
                if (decodedFrames > frames) throw new IOException("OGG decoder exceeded declared frame count");
            }
            probe.beforeJavaPcmAllocation(pcmBytes);
            short[] samples = new short[(int) sampleCount];
            nativePcm.position(0);
            nativePcm.get(samples);
            return PcmData.takeOwnership(rate, channels, samples);
        } catch (ArithmeticException error) {
            throw new IOException("OGG decoded size overflow", error);
        } finally {
            if (handle != 0) { api.close(handle); probe.handleClosed(); }
            // The handle borrows the compressed input until close returns.
            Reference.reachabilityFence(directInput);
            if (nativePcm != null) { nativePcm.position(0); api.freePcm(nativePcm); probe.nativePcmFreed(); }
            Reference.reachabilityFence(nativePcm);
            if (directInput != null) { api.freeInput(directInput); probe.directInputFreed(); }
        }
    }

    interface AllocationProbe {
        AllocationProbe NONE = new AllocationProbe() { };
        default void beforeNativePcmAllocation(long bytes) { }
        default void beforeJavaPcmAllocation(long bytes) { }
        default void handleClosed() { }
        default void nativePcmFreed() { }
        default void directInputFreed() { }
    }
}
