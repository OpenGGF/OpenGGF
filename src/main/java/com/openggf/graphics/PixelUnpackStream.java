package com.openggf.graphics;

import java.nio.ByteBuffer;

import static org.lwjgl.opengl.GL15.GL_STREAM_DRAW;
import static org.lwjgl.opengl.GL15.glBindBuffer;
import static org.lwjgl.opengl.GL15.glBufferData;
import static org.lwjgl.opengl.GL15.glBufferSubData;
import static org.lwjgl.opengl.GL15.glDeleteBuffers;
import static org.lwjgl.opengl.GL15.glGenBuffers;
import static org.lwjgl.opengl.GL21.GL_PIXEL_UNPACK_BUFFER;
import static org.lwjgl.opengl.GL32.GL_ALREADY_SIGNALED;
import static org.lwjgl.opengl.GL32.GL_CONDITION_SATISFIED;
import static org.lwjgl.opengl.GL32.GL_SYNC_GPU_COMMANDS_COMPLETE;
import static org.lwjgl.opengl.GL32.glClientWaitSync;
import static org.lwjgl.opengl.GL32.glDeleteSync;
import static org.lwjgl.opengl.GL32.glFenceSync;

/**
 * Append-only pixel-unpack staging for asynchronous texture uploads. A fresh
 * aligned range keeps each write clear of queued reads. On rollover, retire
 * the current store behind a fence and reuse the alternate store once its
 * fence has signaled. If the alternate is busy, orphan the current store so
 * the caller does not block on a fence.
 *
 * <p>Client-memory texture uploads can force the driver to consume the pointer
 * before returning. Staging through a buffer keeps the texture copy ordered on
 * the GPU. Appending also avoids polling or creating a fence on every upload.
 * Storage is allocated lazily, with at most two live buffer names per stream.
 * OpenGL 4.1 supports this without persistent mapping.
 *
 * <p>{@link #stage} leaves the unpack buffer bound. The caller issues the
 * texture copies using the returned offset and then calls {@link #unbind()},
 * so unrelated client-memory uploads see no unpack buffer bound.
 */
final class PixelUnpackStream {
    /** Keeps each staged region on a boundary every driver's copy path accepts. */
    static final int OFFSET_ALIGNMENT = 256;

    private static final class Slot {
        int buffer;
        long capacity;
        long retirementFence;

        boolean available() {
            if (buffer == 0) {
                return true;
            }
            if (retirementFence == 0) {
                return false;
            }
            int status = glClientWaitSync(retirementFence, 0, 0L);
            return status == GL_ALREADY_SIGNALED || status == GL_CONDITION_SATISFIED;
        }

        void deleteFence() {
            if (retirementFence != 0) {
                glDeleteSync(retirementFence);
                retirementFence = 0;
            }
        }

        void delete() {
            deleteFence();
            if (buffer != 0) {
                glDeleteBuffers(buffer);
                buffer = 0;
                capacity = 0;
            }
        }
    }

    private final int minimumCapacity;
    private final Slot first = new Slot();
    private final Slot second = new Slot();
    private Slot current = first;
    private long cursor;

    PixelUnpackStream(int minimumCapacity) {
        if (minimumCapacity <= 0) {
            throw new IllegalArgumentException("minimumCapacity must be positive: " + minimumCapacity);
        }
        this.minimumCapacity = minimumCapacity;
    }

    /**
     * Stages the remaining bytes and returns the byte offset of the new data.
     */
    long stage(ByteBuffer data) {
        int length = data.remaining();
        long offset = reserve(length);
        long targetCapacity = capacity();
        if (offset < 0 && current.buffer != 0) {
            Slot next = current == first ? second : first;
            if (next.available()) {
                // The caller has already queued every texture read from this store.
                current.retirementFence = glFenceSync(GL_SYNC_GPU_COMMANDS_COMPLETE, 0);
                next.deleteFence();
                current = next;
                cursor = 0;
                offset = capacity() < targetCapacity ? -1 : reserve(length);
            }
        }
        if (current.buffer == 0) {
            current.buffer = glGenBuffers();
        }
        glBindBuffer(GL_PIXEL_UNPACK_BUFFER, current.buffer);
        if (offset < 0) {
            current.capacity = Math.max(targetCapacity, Math.max(minimumCapacity, alignUp(length)));
            glBufferData(GL_PIXEL_UNPACK_BUFFER, current.capacity, GL_STREAM_DRAW);
            cursor = 0;
            offset = reserve(length);
        }
        glBufferSubData(GL_PIXEL_UNPACK_BUFFER, offset, data);
        return offset;
    }

    /** Next offset in the current store, or -1 if it will not fit. */
    long reserve(int length) {
        if (length > capacity() - cursor) {
            return -1;
        }
        long offset = cursor;
        cursor = Math.min(capacity(), alignUp(cursor + length));
        return offset;
    }

    static void unbind() {
        glBindBuffer(GL_PIXEL_UNPACK_BUFFER, 0);
    }

    /** Deletes both stores and any retirement fences. The stream can be reused. */
    void delete() {
        first.delete();
        second.delete();
        current = first;
        cursor = 0;
    }

    long capacity() {
        return current.capacity;
    }

    private static long alignUp(long value) {
        return (value + OFFSET_ALIGNMENT - 1) & -(long) OFFSET_ALIGNMENT;
    }
}
