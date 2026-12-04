package com.openggf.platform.memory;

import java.nio.IntBuffer;

/** Address conversion for host native bindings that accept raw pointers. */
public interface NativePointers {
    int pointerSize();
    long address(IntBuffer buffer);
}
