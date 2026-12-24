package com.openggf.platform.memory;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;

/** Direct native-order storage for graphics uploads and readbacks. */
public final class BufferUtils {
    private BufferUtils() {}

    public static ByteBuffer createByteBuffer(int bytes) {
        return ByteBuffer.allocateDirect(bytes).order(ByteOrder.nativeOrder());
    }

    public static FloatBuffer createFloatBuffer(int elements) {
        return createByteBuffer(Math.multiplyExact(elements, Float.BYTES)).asFloatBuffer();
    }
}
