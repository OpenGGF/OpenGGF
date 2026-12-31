package com.openggf.level.resources;

import com.openggf.level.objects.ObjectConstructionContext;
import com.openggf.data.Rom;
import com.openggf.data.RomBorrowedViewAccess;
import com.openggf.data.RomChannel;
import com.openggf.game.rewind.RewindSnapshottable;
import com.openggf.data.compression.KosinskiReader;
import com.openggf.level.Level;
import com.openggf.level.PatternPackedInternalAccess.Watch;
import com.openggf.level.resources.KosModuleTransferAccess.PatternTarget;

import java.io.IOException;
import java.lang.ref.WeakReference;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.TreeMap;

/**
 * Gameplay-scoped model of S3K's {@code Kos_module_queue} and
 * {@code Process_Kos_Module_Queue} readiness state.
 *
 * <p>The renderer may already hold decompressed Java-side patterns; this owner
 * preserves the ROM-visible scheduling contract used by objects that wait on
 * {@code Kos_modules_left}. Each native frame performs exactly one start or DMA
 * completion phase. Archives are FIFO and contain {@code $1000}-byte modules
 * ({@code $800} words), with the final module allowed to be shorter.
 *
 * <p>The bound {@link DmaTarget} is a gameplay-lifetime capability. Its
 * implementation must resolve the currently installed pattern-memory owner on
 * every read and apply; it must not retain a level that can be replaced during
 * an act transition. The queue journals the first byte observed at every
 * touched address plus the current byte image sampled at capture. Other ROM
 * owners (Nemesis PLCs, animation DMA and target-level loading) can replace
 * these addresses after this queue's last write; its historical payload is
 * therefore not the current VRAM image. Restore first
 * writes the complete pre-journal baseline, then overlays the captured image,
 * so overlapping writes and repeated writes of different lengths round-trip
 * exactly. If the target is temporarily unavailable, a completed DMA retains
 * its payload and native queue counters, while rewind reconciliation retains
 * its baseline/current-image pair. The next native-frame or immediate-DMA call
 * retries those writes against the newly installed owner exactly once before
 * queue processing resumes. A newer restore supersedes the deferred image and
 * publishes only the original physical baseline plus the newly requested image;
 * it never exposes a stale intermediate snapshot. Target implementations must
 * copy or consume payloads synchronously.</p>
 *
 * <p>An unbound queue has no physical pattern-memory contract (for example,
 * ROM-accurate headless scheduling tests), so DMA phases still complete as
 * logical bookkeeping and no physical rewind reconciliation is invented. This
 * is distinct from a bound target whose {@link DmaTarget#isAvailable()} returns
 * false: that represents transient loss of a real sink and must stall.</p>
 */
@com.openggf.game.ModApi
public final class KosinskiModuleQueue
        implements RewindSnapshottable<KosinskiModuleQueue.Snapshot> {

    public static final int CAPACITY = 4;
    @com.openggf.game.ModApi
    public enum Phase {
        IDLE,
        READY_TO_START,
        DECOMPRESSION_IN_PROGRESS
    }

    /** One completed native KosM DMA payload. */
    @com.openggf.game.ModApi
    public record DmaChunk(int destinationVramBytes, byte[] data) {
        public DmaChunk {
            data = data == null ? new byte[0] : data.clone();
        }
        @Override public byte[] data() { return data.clone(); }
    }

    /** Capability implemented by the gameplay pattern-memory owner. */
    @com.openggf.game.ModApi
    public interface DmaTarget {
        /** False during level-owner gaps; callers retain and retry writes instead of dropping them. */
        default boolean isAvailable() { return true; }
        byte[] read(int destinationVramBytes, int length);
        void apply(DmaChunk chunk);
    }

    @com.openggf.game.ModApi
    public record DmaWriteState(int destinationVramBytes, byte[] data) {
        public DmaWriteState {
            data = data == null ? new byte[0] : data.clone();
        }
        @Override public byte[] data() { return data.clone(); }
        @Override public boolean equals(Object other) {
            return this == other || other instanceof DmaWriteState state
                    && destinationVramBytes == state.destinationVramBytes
                    && Arrays.equals(data, state.data);
        }
        @Override public int hashCode() {
            return 31 * Integer.hashCode(destinationVramBytes) + Arrays.hashCode(data);
        }
    }

    @com.openggf.game.ModApi
    public record ArchiveState(int archiveAddress,
                               int sourceAddress,
                               int destinationVramBytes,
                               int uncompressedBytes,
                               int totalModules,
                               int modulesRemaining,
                               int lastModuleWords,
                               int decompressionEndAddress,
                               boolean initialized) {
    }

    @com.openggf.game.ModApi
    public record Snapshot(List<ArchiveState> archives, Phase phase, byte[] pendingModuleData,
                           List<DmaWriteState> baselines, List<DmaWriteState> appliedWrites) {
        public Snapshot {
            archives = List.copyOf(archives);
            pendingModuleData = pendingModuleData == null ? null : pendingModuleData.clone();
            baselines = List.copyOf(baselines);
            appliedWrites = List.copyOf(appliedWrites);
        }
        @Override public byte[] pendingModuleData() {
            return pendingModuleData == null ? null : pendingModuleData.clone();
        }
        @Override public boolean equals(Object other) {
            return this == other || other instanceof Snapshot snapshot
                    && archives.equals(snapshot.archives)
                    && phase == snapshot.phase
                    && Arrays.equals(pendingModuleData, snapshot.pendingModuleData)
                    && baselines.equals(snapshot.baselines)
                    && appliedWrites.equals(snapshot.appliedWrites);
        }
        @Override public int hashCode() {
            int result = archives.hashCode();
            result = 31 * result + phase.hashCode();
            result = 31 * result + Arrays.hashCode(pendingModuleData);
            result = 31 * result + baselines.hashCode();
            return 31 * result + appliedWrites.hashCode();
        }
    }

    private final ArrayDeque<ArchiveState> archives = new ArrayDeque<>(CAPACITY);
    private Phase phase = Phase.IDLE;
    private Rom rom;
    private byte[] pendingModuleData;
    private DmaTarget dmaTarget;
    private NativeKosModuleTransfer nativeTransfer;

    void bindNativeTransfer(NativeKosModuleTransfer transfer) {
        if (nativeTransfer != null && nativeTransfer != transfer)
            throw new IllegalStateException("KosM physical queue already has a native transfer owner");
        nativeTransfer = java.util.Objects.requireNonNull(transfer, "transfer");
    }
    private final DmaJournal baselineBytes = new DmaJournal();
    private final DmaJournal appliedBytes = new DmaJournal();
    private List<DmaWriteState> capturedPatternImage = List.of();
    private long dmaRevision;
    private long capturedRevision;
    private WeakReference<Level> capturedOwner;
    private int capturedPatternCount;
    private TiledRange[] capturedTiles;
    private List<DmaWriteState> pendingRestoreBaseline;
    private List<DmaWriteState> pendingRestoreImage;

    public void bindDmaTarget(DmaTarget target) {
        if (dmaTarget != target) invalidatePatternImage();
        this.dmaTarget = target;
    }

    private void invalidatePatternImage() {
        dmaRevision++;
        releaseCapturedTiles();
        capturedOwner = null;
    }

    private void releaseCapturedTiles() {
        if (capturedTiles != null) for (TiledRange range : capturedTiles) range.release();
        capturedTiles = null;
    }

    /**
     * Mirrors {@code Queue_Kos_Module}. The first archive is initialized
     * immediately; later archives wait in the four-entry FIFO.
     */
    public boolean enqueue(Rom rom, int sourceAddress, int destinationVramBytes)
            throws IOException {
        return enqueueWithAdmission(rom, sourceAddress, destinationVramBytes, () -> Boolean.TRUE) != null;
    }

    /** Commit a paired logical admission only after physical validation, before FIFO mutation. */
    <T> T enqueueWithAdmission(Rom rom, int sourceAddress, int destinationVramBytes,
                              java.util.function.Supplier<T> admission) throws IOException {
        ObjectConstructionContext.requireLiveSubmission();
        if (rom == null) {
            throw new IllegalArgumentException("rom");
        }
        if (archives.size() >= CAPACITY) {
            return null;
        }
        if (!rom.isOpen()) throw new IOException("Cannot queue work from a closed ROM");
        if (this.rom != null && !RomBorrowedViewAccess.sameSource(this.rom, rom)) {
            throw new IllegalArgumentException("A gameplay KosM queue cannot mix ROM owners");
        }
        ArchiveState queued = new ArchiveState(sourceAddress, -1,
                destinationVramBytes, 0, 0, 0, 0, -1, false);
        boolean first = archives.isEmpty();
        // The queue spans callbacks and rewind. A producer can close its handle immediately
        // after admission, so retain an independent handle to the same immutable bytes.
        Rom source = this.rom != null ? this.rom : RomBorrowedViewAccess.borrowedView(rom);
        if (first) queued = initialize(queued, source);
        T admitted = java.util.Objects.requireNonNull(admission.get(), "paired module admission");
        this.rom = source;
        archives.addLast(queued);
        if (first) phase = Phase.READY_TO_START;
        return admitted;
    }

    /**
     * Runs one call of {@code Process_Kos_Module_Queue} at the native gameplay
     * frame phase. The earlier {@code Process_Kos_Queue} call is represented by
     * an in-progress module becoming DMA-ready on the following call.
     */
    public void processNativeFrame() {
        if (!flushPendingPatternRestore()) return;
        ArchiveState active = archives.peekFirst();
        if (active == null) {
            phase = Phase.IDLE;
            return;
        }
        if (phase == Phase.READY_TO_START) {
            if (nativeTransfer != null && !nativeTransfer.mayStart(active)) return;
            StartResult started = startDecompression(active);
            archives.removeFirst();
            archives.addFirst(started.state());
            pendingModuleData = started.data();
            phase = Phase.DECOMPRESSION_IN_PROGRESS;
            return;
        }
        if (phase != Phase.DECOMPRESSION_IN_PROGRESS) {
            throw new IllegalStateException("Non-empty KosM queue has phase " + phase);
        }

        if (nativeTransfer != null && !nativeTransfer.mayComplete(active)) return;

        int remaining = active.modulesRemaining() - 1;
        int dmaWords = remaining == 0 ? active.lastModuleWords() : 0x800;
        int dmaBytes = dmaWords * 2;
        if (pendingModuleData == null || pendingModuleData.length < dmaBytes) {
            throw new IllegalStateException("KosM module completed without its decompressed DMA payload");
        }
        DmaChunk chunk = new DmaChunk(active.destinationVramBytes(),
                Arrays.copyOf(pendingModuleData, dmaBytes));
        if (nativeTransfer != null && nativeTransfer.owns(active)) {
            // Process_Kos_Module_Queue calls Add_To_DMA_Queue. Pattern memory
            // changes only when the following native VInt drains that queue.
            nativeTransfer.queueDma(active, chunk);
        } else if (!applyDma(chunk)) {
            // Standalone queues retain their existing unavailable-target gate.
            return;
        }
        pendingModuleData = null;
        int nextDestination = active.destinationVramBytes() + dmaWords * 2;
        int nextSource = alignToModuleResidue(
                active.sourceAddress(), active.decompressionEndAddress());
        archives.removeFirst();
        if (remaining > 0) {
            archives.addFirst(new ArchiveState(active.archiveAddress(), nextSource,
                    nextDestination, active.uncompressedBytes(), active.totalModules(),
                    remaining, active.lastModuleWords(), -1, true));
            phase = Phase.READY_TO_START;
            return;
        }

        if (nativeTransfer != null) nativeTransfer.archiveRetired();
        // ROM shifts the four queue entries, initializes the next archive, and
        // returns. It cannot begin that archive until the next gameplay frame.
        if (archives.isEmpty()) {
            phase = Phase.IDLE;
        } else {
            ArchiveState next = archives.peekFirst();
            ArchiveState initialized;
            try {
                initialized = initialize(next);
            } catch (IOException e) {
                throw new IllegalStateException(String.format(
                        "Could not initialize deferred KosM archive at $%06X",
                        next.archiveAddress()), e);
            }
            archives.removeFirst();
            archives.addFirst(initialized);
            phase = Phase.READY_TO_START;
        }
    }

    private ArchiveState initialize(ArchiveState queued) throws IOException {
        return initialize(queued, rom);
    }

    private static ArchiveState initialize(ArchiveState queued, Rom rom) throws IOException {
        int encodedSize = rom.read16BitAddr(queued.archiveAddress()) & 0xFFFF;
        int uncompressedBytes = encodedSize == 0xA000 ? 0x8000 : encodedSize;
        int totalWords = uncompressedBytes >>> 1;
        if (totalWords == 0) {
            throw new IOException(String.format(
                    "Invalid KosM uncompressed size $%04X at $%06X",
                    encodedSize, queued.archiveAddress()));
        }
        int completeModules = totalWords >>> 11;
        int lastModuleWords = totalWords & 0x7FF;
        if (lastModuleWords == 0) {
            completeModules--;
            lastModuleWords = 0x800;
        }
        int totalModules = completeModules + 1;
        return new ArchiveState(queued.archiveAddress(), queued.archiveAddress() + 2,
                queued.destinationVramBytes(), uncompressedBytes,
                totalModules, totalModules, lastModuleWords,
                -1, true);
    }

    private record StartResult(ArchiveState state, byte[] data) { }

    private StartResult startDecompression(ArchiveState active) {
        if (rom == null) {
            throw new IllegalStateException("KosM ROM owner is unavailable");
        }
        try (var channel = RomChannel.at(rom, active.sourceAddress())) {
            // A private positioned channel: its position after decompression is
            // the end of the compressed module, and no other reader shares it.
            byte[] data = KosinskiReader.decompress(channel);
            int compressedEnd = Math.toIntExact(channel.position());
            return new StartResult(new ArchiveState(active.archiveAddress(), active.sourceAddress(),
                    active.destinationVramBytes(), active.uncompressedBytes(),
                    active.totalModules(), active.modulesRemaining(), active.lastModuleWords(),
                    compressedEnd, true), data);
        } catch (IOException e) {
            throw new IllegalStateException(String.format(
                    "Could not process KosM module at $%06X", active.sourceAddress()), e);
        }
    }

    static int alignToModuleResidue(int moduleSource, int compressedEnd) {
        return compressedEnd + ((moduleSource - compressedEnd) & 0xF);
    }

    public boolean isIdle() {
        return archives.isEmpty();
    }

    public int queuedArchiveCount() {
        return archives.size();
    }

    public int modulesLeft() {
        ArchiveState active = archives.peekFirst();
        return active != null ? active.modulesRemaining() : 0;
    }

    /** Mirrors the ROM byte, including bit 7 while decompression is pending. */
    public int modulesLeftRaw() {
        int remaining = modulesLeft();
        return phase == Phase.DECOMPRESSION_IN_PROGRESS ? remaining | 0x80 : remaining;
    }

    public Phase phase() {
        return phase;
    }

    public int activeSourceAddress() {
        ArchiveState active = archives.peekFirst();
        return active != null ? active.sourceAddress() : -1;
    }

    public int activeDestinationVramBytes() {
        ArchiveState active = archives.peekFirst();
        return active != null ? active.destinationVramBytes() : -1;
    }

    public List<ArchiveState> queuedArchives() {
        return List.copyOf(archives);
    }

    public void clear() {
        if (nativeTransfer != null) nativeTransfer.clear();
        invalidatePatternImage();
        archives.clear();
        phase = Phase.IDLE;
        pendingModuleData = null;
        baselineBytes.clear();
        appliedBytes.clear();
        capturedPatternImage = List.of();
        pendingRestoreBaseline = null;
        pendingRestoreImage = null;
    }

    /** Routes synchronous runtime PLC writes through the same rewind journal. */
    public boolean applyImmediateDma(int destinationVramBytes, byte[] data) {
        return flushPendingPatternRestore() && applyDma(new DmaChunk(destinationVramBytes, data));
    }

    /**
     * Engine-only physical confirmation. Legacy unbound applyImmediateDma keeps
     * its logical contract; this inlet never treats absence of a target as a write.
     */
    boolean publishConfirmedPattern(int destination, byte[] pattern) {
        if (pattern == null || pattern.length != 32 || destination < 0
                || destination > 0xFFE0 || (destination & 31) != 0)
            throw new IllegalArgumentException("Physical Nemesis publication requires one aligned VRAM pattern");
        if (dmaTarget == null || !dmaTarget.isAvailable()) return false;
        if (!flushPendingPatternRestore()) return false;
        DmaTarget target = dmaTarget;
        byte[] bytes = pattern.clone();
        byte[] before = target.read(destination, bytes.length);
        if (before == null || before.length != bytes.length)
            throw new IllegalStateException("Physical pattern target returned an incomplete baseline");
        before = before.clone(); // A target may reuse its read buffer during apply.
        try {
            target.apply(new DmaChunk(destination, bytes));
            if (!target.isAvailable() || !Arrays.equals(bytes, target.read(destination, bytes.length)))
                throw new IllegalStateException("Physical pattern target did not confirm the complete pattern");
        } catch (RuntimeException | Error original) {
            // A partial/throwing sink must not leave a falsely committed journal
            // or a retired decoder pattern. Roll back only this unconfirmed
            // pattern; earlier complete patterns remain committed. Preserve the
            // original Throwable even if a broken sink also rejects rollback.
            try {
                target.apply(new DmaChunk(destination, before));
                if (!target.isAvailable() || !Arrays.equals(before, target.read(destination, before.length)))
                    throw new IllegalStateException("Physical pattern rollback was not confirmed");
            } catch (RuntimeException | Error rollback) {
                if (rollback != original) original.addSuppressed(rollback);
            }
            throw original;
        }
        recordAppliedBytes(destination, before, bytes);
        return true;
    }

    private void recordAppliedBytes(int destination, byte[] before, byte[] bytes) {
        dmaRevision++;
        baselineBytes.write(destination, before, false);
        appliedBytes.write(destination, bytes, true);
    }

    private boolean applyDma(DmaChunk chunk) {
        if (dmaTarget == null) return true;
        if (!dmaTarget.isAvailable()) return false;
        byte[] bytes = chunk.data;
        if (bytes.length == 0) return true;
        byte[] before = dmaTarget.read(chunk.destinationVramBytes(), bytes.length);
        if (before == null || before.length != bytes.length) {
            throw new IllegalStateException("DMA target returned "
                    + (before == null ? "null" : before.length + " bytes")
                    + " for a " + bytes.length + "-byte read");
        }
        recordAppliedBytes(chunk.destinationVramBytes(), before, bytes);
        dmaTarget.apply(chunk);
        return true;
    }

    @Override
    public String key() {
        return "kosinski-module-queue";
    }

    @Override
    public Snapshot capture() {
        return new Snapshot(List.copyOf(archives), phase, pendingModuleData,
                baselineBytes.snapshot(), capturePatternImage());
    }

    private List<DmaWriteState> capturePatternImage() {
        if (pendingRestoreBaseline != null || dmaTarget == null || !dmaTarget.isAvailable()) {
            // An unflushed restore describes the requested logical image, not the
            // stale physical target that may just have become available again.
            return appliedBytes.snapshot();
        }
        List<DmaRange> ranges = appliedBytes.ranges();
        if (ranges.isEmpty()) return List.of();
        // A queue revision alone misses other writers to the same tiles. Native
        // targets also certify in-place pixels and the current level identity.
        // Never retain a replaced act or assume an arbitrary mod target is stable.
        PatternTarget tracked = dmaTarget instanceof PatternTarget target ? target : null;
        Level owner = tracked != null ? tracked.patternOwner() : null;
        if (owner == null || capturedRevision != dmaRevision || capturedOwner == null
                || capturedOwner.get() != owner || capturedPatternCount != owner.getPatternCount()) {
            releaseCapturedTiles();
        }
        TiledRange[] tiles = capturedTiles;
        // Published again only after every range succeeds, so a failed read
        // cannot leave a half-updated image for the next capture to trust.
        capturedTiles = null;
        if (owner != null && tiles == null) {
            tiles = new TiledRange[ranges.size()];
            for (int i = 0; i < tiles.length; i++) tiles[i] = new TiledRange(ranges.get(i));
        }
        List<DmaWriteState> previous = capturedPatternImage;
        ArrayList<DmaWriteState> changed = ranges.size() == previous.size()
                ? null : new ArrayList<>(ranges.size());
        for (int i = 0; i < ranges.size(); i++) {
            DmaRange range = ranges.get(i);
            DmaWriteState prior = i < previous.size() ? previous.get(i) : null;
            if (tiles == null || tiles[i].refresh(tracked)) {
                byte[] current = tiles != null ? tiles[i].image
                        : requireLength(dmaTarget.read(range.destination(), range.length()), range.length());
                if (prior == null || prior.destinationVramBytes() != range.destination()
                        || !Arrays.equals(prior.data, current)) {
                    if (changed == null) {
                        changed = new ArrayList<>(ranges.size());
                        changed.addAll(previous.subList(0, i));
                    }
                    // The target may reuse its read buffer and the tiled image is
                    // patched in place. The record takes the sole defensive copy,
                    // and only for a changed range.
                    prior = new DmaWriteState(range.destination(), current);
                }
            }
            if (changed != null) changed.add(prior);
        }
        if (changed != null) capturedPatternImage = List.copyOf(changed);
        if (owner != null) {
            capturedTiles = tiles;
            if (capturedOwner == null || capturedOwner.get() != owner) capturedOwner = new WeakReference<>(owner);
            capturedPatternCount = owner.getPatternCount();
            capturedRevision = dmaRevision;
        }
        return capturedPatternImage;
    }

    private static byte[] requireLength(byte[] read, int length) {
        if (read == null || read.length != length) {
            throw new IllegalStateException("DMA target returned "
                    + (read == null ? "null" : read.length + " bytes")
                    + " for a " + length + "-byte snapshot read");
        }
        return read;
    }

    @Override
    public void restore(Snapshot snapshot) {
        invalidatePatternImage();
        restorePatternWrites(snapshot);
        archives.clear();
        phase = Phase.IDLE;
        pendingModuleData = null;
        baselineBytes.clear();
        appliedBytes.clear();
        capturedPatternImage = List.of();
        if (snapshot == null) {
            return;
        }
        archives.addAll(snapshot.archives());
        phase = archives.isEmpty() ? Phase.IDLE : snapshot.phase();
        pendingModuleData = snapshot.pendingModuleData();
        baselineBytes.load(snapshot.baselines());
        appliedBytes.load(snapshot.appliedWrites());
    }

    private void restorePatternWrites(Snapshot snapshot) {
        List<DmaWriteState> requestedImage = snapshot == null
                ? List.of() : List.copyOf(snapshot.appliedWrites());
        if (pendingRestoreBaseline != null) {
            if (dmaTarget == null || !dmaTarget.isAvailable()) {
                pendingRestoreImage = requestedImage;
                return;
            }
            // The target still contains the physical state from before the
            // first deferred restore. Publish its retained baseline and the
            // newest requested image directly; flushing pendingRestoreImage
            // here would expose a stale intermediate snapshot and duplicate
            // renderer refreshes for a same-snapshot restore.
            applyWriteStates(pendingRestoreBaseline);
            applyWriteStates(requestedImage);
            pendingRestoreBaseline = null;
            pendingRestoreImage = null;
            return;
        }
        if (dmaTarget == null) {
            // No sink has been configured, so restore is logical-only. Do not
            // create a reconciliation that headless processing can never flush.
            return;
        }
        if (!dmaTarget.isAvailable()) {
            pendingRestoreBaseline = baselineBytes.snapshot();
            pendingRestoreImage = requestedImage;
            return;
        }
        applyWriteStates(baselineBytes.snapshot());
        applyWriteStates(requestedImage);
    }

    private boolean flushPendingPatternRestore() {
        if (pendingRestoreBaseline == null) return true;
        if (dmaTarget == null || !dmaTarget.isAvailable()) return false;
        applyWriteStates(pendingRestoreBaseline);
        applyWriteStates(pendingRestoreImage);
        pendingRestoreBaseline = null;
        pendingRestoreImage = null;
        return true;
    }

    private void applyWriteStates(List<DmaWriteState> writes) {
        for (DmaWriteState entry : writes)
            dmaTarget.apply(new DmaChunk(entry.destinationVramBytes(), entry.data));
    }

    private record DmaRange(int destination, int length) { }

    /**
     * Private working copy of one captured range. Animated art rewrites a few
     * tiles of a range that can hold hundreds, so each block of tiles has its
     * own watch and only the blocks written since the last capture are read.
     * The image is patched in place and never leaves the queue uncopied.
     */
    private static final class TiledRange {
        private static final int BLOCK_BYTES = 16 * 32;
        private final int destination;
        private final byte[] image;
        private final Watch[] blocks;

        TiledRange(DmaRange range) {
            destination = range.destination();
            image = new byte[range.length()];
            blocks = new Watch[(image.length + BLOCK_BYTES - 1) / BLOCK_BYTES];
        }

        /** Returns whether any block had to be read again. */
        boolean refresh(PatternTarget target) {
            boolean read = false;
            for (int block = 0; block < blocks.length; block++) {
                if (blocks[block] != null && blocks[block].isCurrent()) continue;
                int offset = block * BLOCK_BYTES;
                int length = Math.min(BLOCK_BYTES, image.length - offset);
                Watch watch = new Watch();
                byte[] current = requireLength(target.read(destination + offset, length, watch), length);
                System.arraycopy(current, 0, image, offset, length);
                blocks[block] = watch;
                read = true;
            }
            return read;
        }

        /** Frees the watch slots the patterns hold for this image. */
        void release() {
            for (Watch watch : blocks) if (watch != null) watch.invalidate();
        }
    }

    /**
     * Owns disjoint primitive byte runs. Adjacent runs stay separate on writes
     * so appending a DMA does not copy the earlier bytes. Snapshot ranges still
     * coalesce adjacent runs to preserve the order and shape of target calls.
     */
    private static final class DmaJournal {
        private final TreeMap<Integer, byte[]> runs = new TreeMap<>();
        private List<DmaRange> ranges = List.of();
        private List<DmaWriteState> snapshot = List.of();

        void clear() {
            runs.clear();
            ranges = List.of();
            snapshot = List.of();
        }

        void load(List<DmaWriteState> writes) {
            for (DmaWriteState write : writes) {
                write(write.destinationVramBytes(), write.data, true);
            }
        }

        void write(int destination, byte[] bytes, boolean overwrite) {
            // Keep the signed address ordering used by the public snapshot,
            // including externally supplied writes that wrap the int address.
            int firstLength = (int) Math.min(bytes.length, (long) Integer.MAX_VALUE + 1 - destination);
            write(destination, bytes, 0, firstLength, overwrite);
            if (firstLength < bytes.length) {
                write(Integer.MIN_VALUE, bytes, firstLength, bytes.length - firstLength, overwrite);
            }
        }

        private void write(int destination, byte[] bytes, int offset, int length, boolean overwrite) {
            long end = (long) destination + length;
            for (long cursor = destination; cursor < end; ) {
                int address = (int) cursor;
                var previous = runs.floorEntry(address);
                int sourceOffset = offset + (address - destination);
                if (previous != null && cursor < (long) previous.getKey() + previous.getValue().length) {
                    byte[] run = previous.getValue();
                    int runOffset = address - previous.getKey();
                    int count = (int) Math.min(end - cursor, run.length - runOffset);
                    if (overwrite) {
                        System.arraycopy(bytes, sourceOffset, run, runOffset, count);
                        snapshot = null;
                    }
                    cursor += count;
                } else {
                    Integer next = runs.higherKey(address);
                    long gapEnd = next == null ? end : Math.min(end, next);
                    int count = (int) (gapEnd - cursor);
                    runs.put(address, Arrays.copyOfRange(bytes, sourceOffset, sourceOffset + count));
                    ranges = null;
                    snapshot = null;
                    cursor = gapEnd;
                }
            }
        }

        List<DmaRange> ranges() {
            if (ranges != null) return ranges;
            var result = new ArrayList<DmaRange>();
            int start = runs.firstKey();
            long end = start;
            for (var entry : runs.entrySet()) {
                int address = entry.getKey();
                if (address != end) {
                    result.add(new DmaRange(start, Math.toIntExact(end - start)));
                    start = address;
                }
                end = (long) address + entry.getValue().length;
            }
            result.add(new DmaRange(start, Math.toIntExact(end - start)));
            ranges = List.copyOf(result);
            return ranges;
        }

        List<DmaWriteState> snapshot() {
            if (snapshot != null) return snapshot;
            var result = new ArrayList<DmaWriteState>();
            var chunks = runs.values().iterator();
            for (DmaRange range : ranges()) {
                byte[] bytes = new byte[range.length()];
                for (int offset = 0; offset < bytes.length; ) {
                    byte[] chunk = chunks.next();
                    System.arraycopy(chunk, 0, bytes, offset, chunk.length);
                    offset += chunk.length;
                }
                result.add(new DmaWriteState(range.destination(), bytes));
            }
            snapshot = List.copyOf(result);
            return snapshot;
        }
    }
}
