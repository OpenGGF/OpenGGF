package com.openggf.game.sonic3k;

import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.IntFunction;

/** ROM AniPLC submissions drained by VInt's Process_DMA_Queue, never by rendering.
 * Snapshot includes actual presented bytes and pending immutable uploads so rewind
 * does not publish a future animation frame. Origin: FBZ visual completion, 2026-09-14.
 */
final class Sonic3kAniPlcPublicationQueue {
    private final List<Upload> pending = new ArrayList<>();
    private final BitSet destinations = new BitSet();

    void registerDestination(int destination, int tileCount) {
        if (destination < 0 || tileCount <= 0 || destination + tileCount > 2048)
            throw new IllegalArgumentException("Invalid AniPLC registered range");
        destinations.set(destination, destination + tileCount);
    }

    void submit(int destination, byte[] payload) {
        Upload upload = new Upload(destination, payload);
        pending.add(upload);
        registerDestination(destination, payload.length / 32);
    }

    /** Pending Add_To_DMA_Queue uploads in submission order: {destination tile, payload bytes}. */
    List<int[]> pendingTransfers() {
        List<int[]> out = new ArrayList<>(pending.size());
        for (Upload upload : pending) out.add(new int[] {upload.destination(), upload.bytes.length});
        return out;
    }

    void publish(BiConsumer<Integer, byte[]> publisher) {
        // Consume before dispatch: the same physical VBlank cannot publish twice.
        List<Upload> ready = List.copyOf(pending);
        pending.clear();
        for (Upload upload : ready) publisher.accept(upload.destination(), upload.payload());
    }

    @FunctionalInterface
    interface TileReader {
        void read(int tileIndex, byte[] dest);
    }

    byte[] capture(IntFunction<byte[]> presentedPattern) {
        return captureInto((tile, out) -> {
            byte[] pattern = presentedPattern.apply(tile);
            if (pattern.length != 32) throw new IllegalStateException("Invalid presented pattern");
            System.arraycopy(pattern, 0, out, 0, 32);
        });
    }

    byte[] captureInto(TileReader packPresentedPattern) {
        int destinationCount = destinations.cardinality();
        int bytes = 8 + destinationCount * 36;
        for (Upload upload : pending) bytes += 8 + upload.bytes.length;
        ByteBuffer out = ByteBuffer.allocate(bytes);
        out.putInt(destinationCount);
        byte[] tileScratch = destinationCount > 0 ? new byte[32] : null;
        for (int tile = destinations.nextSetBit(0); tile >= 0; tile = destinations.nextSetBit(tile + 1)) {
            packPresentedPattern.read(tile, tileScratch);
            out.putInt(tile).put(tileScratch);
        }
        out.putInt(pending.size());
        for (Upload upload : pending) out.putInt(upload.destination()).putInt(upload.bytes.length).put(upload.bytes);
        return out.array();
    }

    void restore(byte[] snapshot, BiConsumer<Integer, byte[]> publisher) {
        ByteBuffer in = ByteBuffer.wrap(snapshot);
        int presentedCount = boundedCount(in.getInt(), 2048);
        int presentedStartPos = in.position();
        // Validate presented entries and advance to pending section without allocating per-tile arrays.
        for (int i = 0; i < presentedCount; i++) {
            int tile = in.getInt();
            if (tile < 0 || tile >= 2048) {
                throw new IllegalArgumentException("Invalid AniPLC publication range");
            }
            if (in.remaining() < 32) {
                throw new IllegalStateException("Truncated AniPLC presented tile");
            }
            in.position(in.position() + 32);
        }
        int pendingCount = boundedCount(in.getInt(), 4096);
        List<Upload> restored = pendingCount == 0 ? List.of() : new ArrayList<>(pendingCount);
        for (int i = 0; i < pendingCount; i++) {
            int tile = in.getInt(); int length = boundedCount(in.getInt(), 65536);
            byte[] payload = new byte[length]; in.get(payload); restored.add(new Upload(tile, payload));
        }
        if (in.hasRemaining()) throw new IllegalStateException("Trailing AniPLC publication state");
        pending.clear();
        if (!restored.isEmpty()) pending.addAll(restored);
        destinations.clear();
        // Group contiguous presented tile runs directly from the snapshot bytes.
        int offset = presentedStartPos;
        int idx = 0;
        while (idx < presentedCount) {
            int firstTile = in.getInt(offset);
            int runLength = 1;
            int prevTile = firstTile;
            while (idx + runLength < presentedCount) {
                int nextTile = in.getInt(offset + runLength * 36);
                if (nextTile != prevTile + 1) break;
                prevTile = nextTile;
                runLength++;
            }
            byte[] contiguous = new byte[runLength * 32];
            for (int i = 0; i < runLength; i++) {
                System.arraycopy(snapshot, offset + i * 36 + 4, contiguous, i * 32, 32);
            }
            destinations.set(firstTile, firstTile + runLength);
            publisher.accept(firstTile, contiguous);
            offset += runLength * 36;
            idx += runLength;
        }
    }

    void clear() { pending.clear(); }
    private static int boundedCount(int count, int maximum) {
        if (count < 0 || count > maximum) throw new IllegalStateException("Invalid AniPLC publication count");
        return count;
    }
    private record Upload(int destination, byte[] bytes) {
        Upload {
            if (destination < 0 || bytes.length == 0 || bytes.length % 32 != 0
                    || destination + bytes.length / 32 > 2048)
                throw new IllegalArgumentException("Invalid AniPLC publication range");
            bytes = bytes.clone();
        }
        byte[] payload() { return bytes.clone(); }
    }
}
