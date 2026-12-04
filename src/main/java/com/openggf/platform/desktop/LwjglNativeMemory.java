package com.openggf.platform.desktop;

import java.nio.ByteBuffer;
import java.nio.IntBuffer;

import org.lwjgl.system.MemoryUtil;
import org.lwjgl.system.Pointer;

/** Pointer operations for the desktop native window and font adapters. */
public final class LwjglNativeMemory {
    private LwjglNativeMemory() {}

    public static int pointerSize() {
        return Pointer.POINTER_SIZE;
    }

    public static long address(ByteBuffer buffer) {
        return MemoryUtil.memAddress(buffer);
    }

    public static long address(IntBuffer buffer) {
        return MemoryUtil.memAddress(buffer);
    }

    public static IntBuffer intView(long address, int count) {
        return MemoryUtil.memIntBuffer(address, count);
    }
}
