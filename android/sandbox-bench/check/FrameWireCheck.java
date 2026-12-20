package com.openggf.android;

import com.openggf.BenchLoop;
import com.openggf.mods.scene.SceneImage;
import com.openggf.mods.scene.host.SceneDrawOp;
import java.nio.BufferUnderflowException;
import java.nio.ByteBuffer;
import java.util.Arrays;
import java.util.List;

/** JVM preflight for the actual frame codec, without Android stubs or a device. */
public final class FrameWireCheck {
    private static void require(boolean ok) {
        if (!ok) throw new AssertionError("Incorrect scene frame");
    }

    private static void reject(ByteBuffer memory, int size) {
        reject(new FrameWire.Reader(), memory, size);
    }

    private static void reject(FrameWire.Reader reader, ByteBuffer memory, int size) {
        try {
            reader.read(memory, size);
            throw new AssertionError("Malformed frame was accepted");
        } catch (IllegalArgumentException | BufferUnderflowException expected) {
            // A broken frame aborts the trial.
        }
    }

    public static void main(String[] args) {
        var shared = ByteBuffer.allocateDirect(FrameWire.CAPACITY);
        var writer = new FrameWire.Writer();
        var reader = new FrameWire.Reader();
        var image = SceneImage.streaming(2, 1);
        image.update(new int[]{1, 2});
        var op = new SceneDrawOp(image, 0, 0, 2, 1, 1, 2, 3, 4, -1, 5, new int[]{1, 2, 3, 4});
        var ops = List.of(op, op);
        int size = writer.write(shared, ops);
        var decoded = reader.read(shared, size);
        var result = decoded.get(0);
        shared.putInt(20, 99);
        require(result.image().isStreaming());
        require(result.image() == decoded.get(1).image() && result.image().pixel(0, 0) == 1);
        require(Arrays.equals(result.clip(), op.clip()) && result.x1() == 3 && result.flash() == 5);
        int reused = writer.write(shared, ops);
        require(reused < size && reader.read(shared, reused).get(0).image() == result.image());
        reject(shared, reused); // A fresh reader has no such handle.
        image.update(new int[]{11, 12});
        size = writer.write(shared, ops);
        require(reader.read(shared, size).get(1).image().pixel(1, 0) == 12);
        reject(shared, size - 4);
        reject(shared, size + 4);
        reject(shared, FrameWire.CAPACITY + 1);
        shared.clear();
        shared.putInt(8, Integer.MAX_VALUE);
        reject(shared, size);
        shared.putInt(8, 2).putInt(16, 2);
        reject(shared, size);
        shared.putInt(16, 1).putFloat(28, Float.NaN);
        reject(shared, size);
        shared.putFloat(28, 0).putInt(0, -1);
        reject(shared, size);
        checkStaticImage(shared);
        for (var example : BenchLoop.Example.values()) roundTrip(example);
    }

    private static void checkStaticImage(ByteBuffer shared) {
        var writer = new FrameWire.Writer();
        var reader = new FrameWire.Reader();
        var still = new SceneImage(1, 1, new int[]{0xFF123456});
        var ops = List.of(new SceneDrawOp(still, 0, 0, 1, 1, 0, 0, 1, 1, -1, 0, null));
        int size = writer.write(shared, ops);
        var decoded = reader.read(shared, size).get(0).image();
        require(!decoded.isStreaming() && decoded.pixel(0, 0) == 0xFF123456);
        reject(reader, shared, size); // Redefining an immutable handle.
        shared.putInt(16, 1);
        reject(reader, shared, size); // Changing the same handle to streaming.
        int reused = writer.write(shared, ops);
        require(reused < size && reader.read(shared, reused).get(0).image() == decoded);
    }

    /** Rehearse each full input sequence without GL. This catches frame caps before a device run. */
    private static void roundTrip(BenchLoop.Example example) {
        var shared = ByteBuffer.allocateDirect(FrameWire.CAPACITY);
        var replay = ByteBuffer.allocate(FrameWire.CAPACITY);
        var writer = new FrameWire.Writer();
        var reader = new FrameWire.Reader();
        var audit = new FrameWire.Writer();
        int maxOps = 0, maxBytes = 0, previous = 0;
        try (var loop = new BenchLoop(example, true, null)) {
            for (int i = 0; i < 1600; i++) {
                int held = example.buttons(i);
                loop.update(held, held & ~previous);
                previous = held;
                var ops = loop.draw();
                int size = writer.write(shared, ops);
                maxOps = Math.max(maxOps, ops.size());
                maxBytes = Math.max(maxBytes, size);
                var frame = reader.read(shared, size);
                audit.write(replay, frame);
                shared.rewind();
                replay.flip();
                if (shared.mismatch(replay) != -1) {
                    throw new AssertionError("Frame mismatch in " + example + " at tick " + i);
                }
            }
        }
        System.out.printf("%s passed 1600 frames, up to %d draws and %d bytes%n", example, maxOps, maxBytes);
    }
}
