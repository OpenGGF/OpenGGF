package com.openggf.platform.memory;

import java.lang.ref.Reference;
import java.nio.Buffer;
import java.nio.ByteBuffer;
import java.nio.FloatBuffer;
import java.nio.ShortBuffer;
import java.nio.charset.StandardCharsets;

/** Engine-owned direct storage. Its lifetime follows the owning buffer reference. */
public final class MemoryUtil {
    public static final long NULL = 0L;

    private MemoryUtil() {}

    public static ByteBuffer memAlloc(int bytes) {
        return BufferUtils.createByteBuffer(bytes);
    }

    public static ByteBuffer memCalloc(int bytes) {
        return memAlloc(bytes);
    }

    public static FloatBuffer memAllocFloat(int elements) {
        return BufferUtils.createFloatBuffer(elements);
    }

    public static ShortBuffer memAllocShort(int elements) {
        return memAlloc(Math.multiplyExact(elements, Short.BYTES)).asShortBuffer();
    }

    public static ByteBuffer memRealloc(ByteBuffer old, int bytes) {
        ByteBuffer resized = memAlloc(bytes).order(old.order());
        int copied = Math.min(old.capacity(), bytes);
        ByteBuffer source = old.duplicate();
        source.clear().limit(copied);
        resized.put(source).clear().position(Math.min(old.position(), bytes));
        return resized;
    }

    /** Compatibility marker. The JVM reclaims the allocation when the owning view becomes unreachable. */
    public static void memFree(Buffer buffer) {
        Reference.reachabilityFence(buffer);
    }

    public static ByteBuffer memUTF8(CharSequence text, boolean terminated) {
        byte[] bytes = text.toString().getBytes(StandardCharsets.UTF_8);
        ByteBuffer buffer = memAlloc(Math.addExact(bytes.length, terminated ? 1 : 0));
        buffer.put(bytes);
        if (terminated) buffer.put((byte) 0);
        return buffer.flip();
    }
}
