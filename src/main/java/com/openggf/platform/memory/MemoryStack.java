package com.openggf.platform.memory;

import java.nio.Buffer;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.nio.IntBuffer;
import java.nio.LongBuffer;
import java.util.ArrayList;
import java.util.List;
import java.util.function.IntFunction;

/**
 * Thread-local, LIFO scratch frames. A borrowed buffer is valid until its frame closes.
 * Buffers and typed views are reused after warming up each slot and size.
 */
public final class MemoryStack implements AutoCloseable {
    private static final ThreadLocal<Frames> FRAMES = ThreadLocal.withInitial(Frames::new);

    private static final class Frames {
        private final List<MemoryStack> stack = new ArrayList<>();
        private int depth;
    }

    private final Frames owner;
    private final int index;
    private final List<ByteBuffer> bytes = new ArrayList<>();
    private final List<IntBuffer> ints = new ArrayList<>();
    private final List<FloatBuffer> floats = new ArrayList<>();
    private final List<LongBuffer> longs = new ArrayList<>();
    private int byteSlot, intSlot, floatSlot, longSlot;

    private MemoryStack(Frames owner, int index) {
        this.owner = owner;
        this.index = index;
    }

    public static MemoryStack stackPush() {
        Frames frames = FRAMES.get();
        int index = frames.depth;
        if (frames.stack.size() == index) frames.stack.add(new MemoryStack(frames, index));
        frames.depth++;
        return frames.stack.get(index);
    }

    public ByteBuffer malloc(int count) {
        ByteBuffer buffer = acquire(bytes, byteSlot, count, BufferUtils::createByteBuffer);
        byteSlot++;
        return buffer.order(ByteOrder.nativeOrder());
    }

    public IntBuffer mallocInt(int count) {
        IntBuffer buffer = acquire(ints, intSlot, count, MemoryStack::createInts);
        intSlot++;
        return buffer;
    }

    public LongBuffer mallocLong(int count) {
        LongBuffer buffer = acquire(longs, longSlot, count, MemoryStack::createLongs);
        longSlot++;
        return buffer;
    }

    public IntBuffer ints(int value) {
        return mallocInt(1).put(0, value);
    }

    public IntBuffer ints(int... values) {
        return mallocInt(values.length).put(values).flip();
    }

    public FloatBuffer floats(float x, float y, float z, float w) {
        FloatBuffer buffer = acquire(floats, floatSlot, 4, BufferUtils::createFloatBuffer);
        floatSlot++;
        return buffer.put(0, x).put(1, y).put(2, z).put(3, w);
    }

    private static IntBuffer createInts(int count) {
        return BufferUtils.createByteBuffer(Math.multiplyExact(count, Integer.BYTES)).asIntBuffer();
    }

    private static LongBuffer createLongs(int count) {
        return BufferUtils.createByteBuffer(Math.multiplyExact(count, Long.BYTES)).asLongBuffer();
    }

    private <T extends Buffer> T acquire(List<T> buffers, int slot, int count, IntFunction<T> allocate) {
        requireCurrent();
        if (count < 0) throw new IllegalArgumentException("Negative scratch buffer size");
        T buffer;
        if (buffers.size() == slot) {
            buffer = allocate.apply(count);
            buffers.add(buffer);
        } else {
            buffer = buffers.get(slot);
            if (buffer.capacity() < count) {
                buffer = allocate.apply(count);
                buffers.set(slot, buffer);
            }
        }
        buffer.clear().limit(count);
        return buffer;
    }

    private void requireCurrent() {
        if (owner != FRAMES.get() || owner.depth != index + 1) {
            throw new IllegalStateException("Scratch buffers require the current thread's top frame");
        }
    }

    @Override
    public void close() {
        requireCurrent();
        byteSlot = intSlot = floatSlot = longSlot = 0;
        owner.depth--;
    }
}
