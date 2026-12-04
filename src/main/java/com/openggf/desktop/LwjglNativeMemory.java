package com.openggf.desktop;

import java.nio.ByteBuffer;
import java.nio.IntBuffer;

import com.openggf.platform.memory.NativePointers;
import org.lwjgl.system.MemoryUtil;
import org.lwjgl.system.Pointer;

/** Pointer operations for the desktop native window and font adapters. */
final class LwjglNativeMemory implements NativePointers {
    @Override public int pointerSize() {
        return Pointer.POINTER_SIZE;
    }

    @Override public long address(IntBuffer buffer) {
        return MemoryUtil.memAddress(buffer);
    }

    static long address(ByteBuffer buffer) {
        return MemoryUtil.memAddress(buffer);
    }

    static IntBuffer intView(long address, int count) {
        return MemoryUtil.memIntBuffer(address, count);
    }
}
