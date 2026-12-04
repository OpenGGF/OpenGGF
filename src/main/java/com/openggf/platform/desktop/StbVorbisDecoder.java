package com.openggf.platform.desktop;

import com.openggf.platform.VorbisDecoder;
import org.lwjgl.stb.STBVorbis;
import org.lwjgl.stb.STBVorbisInfo;
import com.openggf.platform.memory.MemoryStack;
import com.openggf.platform.memory.MemoryUtil;

import java.nio.ByteBuffer;
import java.nio.IntBuffer;
import java.nio.ShortBuffer;

public final class StbVorbisDecoder implements VorbisDecoder {
    public ByteBuffer allocateInput(int bytes) { return MemoryUtil.memAlloc(bytes); }
    public void freeInput(ByteBuffer input) { MemoryUtil.memFree(input); }
    public OpenResult open(ByteBuffer input) {
        try (MemoryStack stack = MemoryStack.stackPush()) {
            IntBuffer error = stack.mallocInt(1);
            long handle = STBVorbis.stb_vorbis_open_memory(input, error, null);
            return new OpenResult(handle, error.get(0));
        }
    }
    public Info info(long handle) {
        try (MemoryStack stack = MemoryStack.stackPush()) {
            STBVorbisInfo info = new STBVorbisInfo(stack.malloc(STBVorbisInfo.SIZEOF));
            STBVorbis.stb_vorbis_get_info(handle, info);
            return new Info(info.sample_rate(), info.channels());
        }
    }
    public int streamLength(long handle) { return STBVorbis.stb_vorbis_stream_length_in_samples(handle); }
    public ShortBuffer allocatePcm(int samples) { return MemoryUtil.memAllocShort(samples); }
    public int decode(long handle, int channels, ShortBuffer target) {
        return STBVorbis.stb_vorbis_get_samples_short_interleaved(handle, channels, target);
    }
    public void close(long handle) { STBVorbis.stb_vorbis_close(handle); }
    public void freePcm(ShortBuffer pcm) { MemoryUtil.memFree(pcm); }
}
