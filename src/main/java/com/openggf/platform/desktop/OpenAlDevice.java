package com.openggf.platform.desktop;

import com.openggf.platform.PcmDevice;
import org.lwjgl.openal.AL;
import org.lwjgl.openal.AL10;
import org.lwjgl.openal.AL11;
import org.lwjgl.openal.ALC;
import org.lwjgl.openal.ALC10;
import org.lwjgl.openal.ALCCapabilities;
import org.lwjgl.openal.ALCapabilities;
import org.lwjgl.openal.EXTThreadLocalContext;
import org.lwjgl.openal.SOFTSourceLatency;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;
import java.nio.ByteBuffer;
import java.nio.IntBuffer;
import java.nio.ShortBuffer;
import java.util.Arrays;

import static com.openggf.audio.output.QueuedPcmSink.DEVICE_BUFFER_FRAMES;

public final class OpenAlDevice implements PcmDevice {
    private final boolean isolated;
    private long previousThreadContext;
    private ALCapabilities previousThreadCapabilities;
    private boolean threadContextBound;
    private long device;
    private long context;
    private int presentationSource = -1;
    private final int[] buffers = new int[OPENAL_BUFFER_COUNT];
    private final int[] freeBuffers = new int[OPENAL_BUFFER_COUNT];
    private int freeCount;
    private ShortBuffer uploadScratch;
    private boolean initialized;
    private boolean closed;
    private final int[] bufferStereoFrames = new int[OPENAL_BUFFER_COUNT];
    private long completedStereoFrames;
    private boolean sourceLatencySupported;
    private double playbackRatio = 1.0;
    private int outputSampleRate;
    private long underruns;
    private boolean started, stoppedAfterPlaying;

    public OpenAlDevice(boolean isolated) { this.isolated = isolated; }

    @Override
    public int initialize() {
        if (initialized) {
            throw new IllegalStateException(
                    "OpenAL device is already initialized");
        }
        device = ALC10.alcOpenDevice((ByteBuffer) null);
        if (device == 0) {
            throw new IllegalStateException(
                    "Could not open the default OpenAL device");
        }
        ALCCapabilities capabilities = isolated ? ALC.createCapabilities(device) : null;
        if (isolated && !capabilities.ALC_EXT_thread_local_context) {
            throw new IllegalStateException("Isolated OpenAL output requires ALC_EXT_thread_local_context");
        }
        try (MemoryStack stack = MemoryStack.stackPush()) {
            IntBuffer attributes = stack.ints(
                    ALC10.ALC_FREQUENCY, 48_000, 0);
            context = ALC10.alcCreateContext(device, attributes);
        }
        boolean madeCurrent = false;
        if (context != 0) {
            if (isolated) {
                previousThreadContext = EXTThreadLocalContext.alcGetThreadContext();
                if (previousThreadContext != 0) previousThreadCapabilities = AL.getCapabilities();
                madeCurrent = EXTThreadLocalContext.alcSetThreadContext(context);
                threadContextBound = madeCurrent;
            } else madeCurrent = ALC10.alcMakeContextCurrent(context);
        }
        if (!madeCurrent) {
            throw new IllegalStateException(
                    "Could not create the OpenAL context");
        }
        if (!isolated) capabilities = ALC.createCapabilities(device);
        // LWJGL detects a thread context and installs thread-local AL capabilities.
        AL.createCapabilities(capabilities);
        sourceLatencySupported = AL.getCapabilities().AL_SOFT_source_latency;
        presentationSource = AL10.alGenSources();
        for (int index = 0; index < buffers.length; index++) {
            buffers[index] = AL10.alGenBuffers();
            freeBuffers[index] = buffers[index];
        }
        freeCount = buffers.length;
        uploadScratch = MemoryUtil.memAllocShort(
                DEVICE_BUFFER_FRAMES * 2);
        int negotiated = ALC10.alcGetInteger(
                device, ALC10.ALC_FREQUENCY);
        initialized = true;
        outputSampleRate = negotiated > 0 ? negotiated : 48_000;
        return outputSampleRate;
    }

    @Override
    public void enqueue(
            short[] stereoPcm, int stereoFrames, int sampleRate) {
        reclaimProcessed();
        if (freeCount == 0) {
            throw new IllegalStateException(
                    "OpenAL presentation queue exhausted");
        }
        int buffer = freeBuffers[--freeCount];
        for (int index = 0; index < buffers.length; index++) {
            if (buffers[index] == buffer) bufferStereoFrames[index] = stereoFrames;
        }
        uploadScratch.clear();
        uploadScratch.put(stereoPcm, 0, stereoFrames * 2);
        uploadScratch.flip();
        AL10.alBufferData(buffer, AL10.AL_FORMAT_STEREO16,
                uploadScratch, sampleRate);
        AL10.alSourceQueueBuffers(presentationSource, buffer);
        int state = AL10.alGetSourcei(
                presentationSource, AL10.AL_SOURCE_STATE);
        if (state != AL10.AL_PLAYING) {
            AL10.alSourcePlay(presentationSource);
        }
        started = true;
        stoppedAfterPlaying = false;
        checkError("enqueue final PCM");
    }

    @Override
    public QueueState update() {
        reclaimProcessed();
        int queued = AL10.alGetSourcei(presentationSource, AL10.AL_BUFFERS_QUEUED);
        int offset = AL10.alGetSourcei(presentationSource, AL11.AL_SAMPLE_OFFSET);
        boolean playing = AL10.alGetSourcei(presentationSource, AL10.AL_SOURCE_STATE) == AL10.AL_PLAYING;
        long frames = 0;
        for (int count : bufferStereoFrames) frames += count;
        checkError("update final PCM");
        return new QueueState(queued, playing ? Math.max(0, frames - offset) : 0, playing);
    }

    @Override
    public boolean supportsPlaybackRate() { return true; }

    @Override
    public void setPlaybackRate(double ratio) {
        AL10.alSourcef(presentationSource, AL10.AL_PITCH, (float) ratio);
        checkError("regulate final PCM rate");
        playbackRatio = ratio;
    }

    @Override
    public long consumedStereoFrames() {
        reclaimProcessed();
        if (sourceLatencySupported) {
            try (MemoryStack stack = MemoryStack.stackPush()) {
                long clock = stack.nmalloc(Long.BYTES, Long.BYTES * 2);
                SOFTSourceLatency.nalGetSourcei64vSOFT(presentationSource,
                        SOFTSourceLatency.AL_SAMPLE_OFFSET_LATENCY_SOFT, clock);
                checkError("read audible PCM cursor and device latency");
                return audibleSampleFrame(completedStereoFrames, MemoryUtil.memGetLong(clock),
                        MemoryUtil.memGetLong(clock + Long.BYTES), outputSampleRate, playbackRatio);
            }
        }
        // OpenAL 1.1 fallback: device latency is then covered by the scene's
        // user calibration. Queue latency is still measured, never guessed.
        long offset = AL10.alGetSourcei(presentationSource, AL11.AL_SAMPLE_OFFSET);
        checkError("read audible PCM cursor");
        return completedStereoFrames + Math.max(0, offset);
    }

    @Override
    public long underrunCount() {
        reclaimProcessed();
        checkError("read PCM underrun transitions");
        return underruns;
    }

    @Override
    public void flush() {
        if (!initialized || presentationSource < 0) {
            return;
        }
        AL10.alSourceStop(presentationSource);
        int queued = AL10.alGetSourcei(
                presentationSource, AL10.AL_BUFFERS_QUEUED);
        while (queued-- > 0) {
            AL10.alSourceUnqueueBuffers(presentationSource);
        }
        System.arraycopy(buffers, 0, freeBuffers, 0, buffers.length);
        freeCount = buffers.length;
        checkError("flush final PCM");
        completedStereoFrames = 0;
        Arrays.fill(bufferStereoFrames, 0);
        underruns = 0;
        started = false;
        stoppedAfterPlaying = false;
    }

    @Override
    public void pause() {
        if (initialized && presentationSource >= 0) {
            AL10.alSourcePause(presentationSource);
        }
    }

    @Override
    public void resume() {
        if (initialized && presentationSource >= 0
                && AL10.alGetSourcei(presentationSource,
                AL10.AL_BUFFERS_QUEUED) > 0) {
            AL10.alSourcePlay(presentationSource);
        }
    }

    @Override
    public void close() {
        if (closed) {
            return;
        }
        closed = true;
        if (presentationSource >= 0) {
            AL10.alSourceStop(presentationSource);
            AL10.alDeleteSources(presentationSource);
            presentationSource = -1;
        }
        Arrays.stream(buffers)
                .filter(buffer -> buffer != 0)
                .forEach(AL10::alDeleteBuffers);
        if (uploadScratch != null) {
            MemoryUtil.memFree(uploadScratch);
            uploadScratch = null;
        }
        if (context != 0) {
            if (isolated) {
                if (threadContextBound) {
                    EXTThreadLocalContext.alcSetThreadContext(previousThreadContext);
                    AL.setCurrentThread(previousThreadCapabilities);
                    threadContextBound = false;
                }
            } else ALC10.alcMakeContextCurrent(0);
            ALC10.alcDestroyContext(context);
            context = 0;
        }
        if (device != 0) {
            ALC10.alcCloseDevice(device);
            device = 0;
        }
        initialized = false;
    }

    private void reclaimProcessed() {
        if (!initialized || presentationSource < 0) {
            return;
        }
        int processed = AL10.alGetSourcei(
                presentationSource, AL10.AL_BUFFERS_PROCESSED);
        while (processed-- > 0) {
            if (freeCount == freeBuffers.length) {
                throw new IllegalStateException(
                        "OpenAL free-buffer accounting overflow");
            }
            int buffer = AL10.alSourceUnqueueBuffers(presentationSource);
            for (int index = 0; index < buffers.length; index++) {
                if (buffers[index] == buffer) {
                    completedStereoFrames += bufferStereoFrames[index];
                    bufferStereoFrames[index] = 0;
                }
            }
            freeBuffers[freeCount++] = buffer;
        }
        int state = AL10.alGetSourcei(presentationSource, AL10.AL_SOURCE_STATE);
        if (started && state == AL10.AL_STOPPED && !stoppedAfterPlaying) {
            underruns++;
            stoppedAfterPlaying = true;
        }
    }

    private static void checkError(String operation) {
        int error = AL10.alGetError();
        if (error != AL10.AL_NO_ERROR) {
            throw new IllegalStateException(
                    "OpenAL error during " + operation + ": " + error);
        }
    }
    private static final int OPENAL_BUFFER_COUNT = 8;

    public static long audibleSampleFrame(long completedFrames, long offsetFixed32,
                                   long latencyNanos, int sampleRate, double playbackRatio) {
        double offset = offsetFixed32 / 0x1.0p32;
        double latencyFrames = Math.max(0, latencyNanos) * (sampleRate / 1_000_000_000.0);
        // The slow slew bounds latency-window pitch error to a fraction of a frame;
        // the current ratio therefore suffices without a rate-history ring.
        return Math.max(0, (long) Math.floor(completedFrames + offset - latencyFrames * playbackRatio));
    }
}
