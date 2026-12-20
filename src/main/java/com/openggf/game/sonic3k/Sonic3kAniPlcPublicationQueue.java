package com.openggf.game.sonic3k;

import com.openggf.level.Level;
import com.openggf.level.Pattern;
import com.openggf.level.PatternPackedInternalAccess.Watch;

import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.List;
import java.util.function.BiConsumer;

/** ROM AniPLC submissions drained by VInt's Process_DMA_Queue, never by rendering.
 * Snapshot includes actual presented bytes and pending immutable uploads so rewind
 * does not publish a future animation frame. Origin: FBZ visual completion, 2026-09-14.
 */
final class Sonic3kAniPlcPublicationQueue {
    private final Level level;
    private final List<Upload> pending = new ArrayList<>();
    private final BitSet destinations = new BitSet();
    private ByteBuffer presented;
    private Watch presentedPixels;

    Sonic3kAniPlcPublicationQueue(Level level) {
        this.level = level;
    }

    void registerDestination(int destination, int tileCount) {
        if (destination < 0 || tileCount <= 0 || destination + tileCount > 2048)
            throw new IllegalArgumentException("Invalid AniPLC registered range");
        boolean changed = false;
        for (int end = destination + tileCount, tile = destination; tile < end; tile++) {
            if (!destinations.get(tile)) {
                destinations.set(tile);
                changed = true;
            }
        }
        if (changed) {
            invalidatePresented();
        }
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

    boolean hasPending() { return !pending.isEmpty(); }

    void publish(BiConsumer<Integer, byte[]> publisher) {
        // Consume before dispatch: the same physical VBlank cannot publish twice.
        List<Upload> ready = List.copyOf(pending);
        pending.clear();
        for (Upload upload : ready) publisher.accept(upload.destination(), upload.payload());
    }

    private void invalidatePresented() {
        if (presentedPixels != null) presentedPixels.invalidate();
        presentedPixels = null;
    }

    int snapshotBytes() {
        int bytes = 8 + destinations.cardinality() * 36;
        for (int i = 0; i < pending.size(); i++) bytes += 8 + pending.get(i).bytes.length;
        return bytes;
    }

    /** The private packed image never escapes into a mutable snapshot. Pending
     * submissions are independent of the resident pixels until VBlank. */
    void captureInto(ByteBuffer out) {
        if (presentedPixels == null || !presentedPixels.isCurrent()) {
            int count = destinations.cardinality();
            int size = 4 + count * 36;
            if (presented == null || presented.capacity() != size) presented = ByteBuffer.allocate(size);
            presented.clear().putInt(count);
            // Only stock level tables guarantee stable pattern identities.
            Watch watch = level.getClass() == Sonic3kLevel.class ? new Watch() : null;
            for (int tile = destinations.nextSetBit(0); tile >= 0; tile = destinations.nextSetBit(tile + 1)) {
                Pattern pattern = level.getPattern(tile);
                if (watch != null) watch.observe(pattern);
                presented.putInt(tile);
                Sonic3kPlcLoader.packSegaPattern(pattern, presented.array(), presented.position());
                presented.position(presented.position() + Pattern.PATTERN_SIZE_IN_ROM);
            }
            presentedPixels = watch;
        }
        out.put(presented.array()).putInt(pending.size());
        for (int i = 0; i < pending.size(); i++) {
            Upload upload = pending.get(i);
            out.putInt(upload.destination()).putInt(upload.bytes.length).put(upload.bytes);
        }
    }

    void restore(ByteBuffer in, BiConsumer<Integer, byte[]> publisher) {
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
        invalidatePresented();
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
                System.arraycopy(in.array(), in.arrayOffset() + offset + i * 36 + 4, contiguous, i * 32, 32);
            }
            destinations.set(firstTile, firstTile + runLength);
            publisher.accept(firstTile, contiguous);
            offset += runLength * 36;
            idx += runLength;
        }
    }

    void clear() {
        pending.clear();
        invalidatePresented();
    }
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
