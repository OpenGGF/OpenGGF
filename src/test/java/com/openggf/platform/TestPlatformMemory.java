package com.openggf.platform;

import com.openggf.platform.memory.MemoryStack;
import org.junit.jupiter.api.Test;

import java.nio.ByteOrder;
import java.nio.IntBuffer;

import static org.junit.jupiter.api.Assertions.*;

class TestPlatformMemory {
    @Test
    void scratchViewsAreNativeOrderAndReusedAcrossFramesWithoutAliasingNestedFrames() {
        IntBuffer first;
        try (var outer = MemoryStack.stackPush()) {
            first = outer.mallocInt(4);
            first.put(0, 0x12345678);
            assertTrue(first.isDirect());
            assertEquals(ByteOrder.nativeOrder(), first.order());
            try (var inner = MemoryStack.stackPush()) {
                var nested = inner.ints(7);
                assertNotSame(first, nested);
                assertEquals(7, nested.get(0));
                assertEquals(0x12345678, first.get(0));
            }
            first.position(2);
        }
        try (var next = MemoryStack.stackPush()) {
            var reused = next.mallocInt(2);
            assertSame(first, reused);
            assertEquals(0, reused.position());
            assertEquals(2, reused.limit());
        }
    }
}
