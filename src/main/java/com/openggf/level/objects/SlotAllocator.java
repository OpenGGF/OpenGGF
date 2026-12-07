package com.openggf.level.objects;

import java.util.BitSet;

/**
 * The single authority for dynamic SST slot occupancy + allocation for one game's
 * {@link ObjectSlotLayout} and its optional overflow range. Mirrors ROM FindFreeObj / FindNextFreeObj (linear
 * first-empty scan) and DeleteObject/Delete_Current_Sprite (identity cleared ⇒
 * slot recyclable). Every allocation path — windowing load, child spawn, dynamic
 * object, boss sub-part — MUST go through this; there is no second allocator.
 */
public final class SlotAllocator {
    private final ObjectSlotLayout layout;
    private final SlotEmptyPredicate emptyPredicate;
    private final BitSet used;
    private final BitSet overflowUsed;
    private final int overflowCapacity;
    private int peak;

    public SlotAllocator(ObjectSlotLayout layout, SlotEmptyPredicate emptyPredicate) {
        this(layout, emptyPredicate, 0);
    }

    SlotAllocator(ObjectSlotLayout layout, SlotEmptyPredicate emptyPredicate, int overflowCapacity) {
        this.layout = layout;
        this.emptyPredicate = emptyPredicate;
        this.used = new BitSet(layout.dynamicSlotCount());
        this.overflowCapacity = overflowCapacity;
        this.overflowUsed = new BitSet(overflowCapacity);
    }

    public SlotEmptyPredicate emptyPredicate() { return emptyPredicate; }
    public int peakSlotCount() { return peak; }

    /** ROM FindFreeObj: first empty slot from the start of the dynamic range. -1 if pool full. */
    public int allocate() {
        return allocateAfter(-1);
    }

    /**
     * Non-mutating ROM FindFreeObj probe: true if a free dynamic slot exists
     * (i.e. {@link #allocate()} would succeed). Mirrors the ROM's
     * {@code FindFreeObj ... bne} test without consuming a slot.
     */
    public boolean hasFreeSlot() {
        return firstFreeSlot() >= 0;
    }

    /** Number of dynamic slots currently free. */
    public int freeSlotCount() {
        return layout.dynamicSlotCount() + overflowCapacity - activeCount();
    }

    /** ROM FindFreeObj without consuming the slot. Returns -1 when the pool is full. */
    public int firstFreeSlot() {
        return firstFreeAfter(-1);
    }

    /** ROM FindNextFreeObj: first empty slot strictly after {@code parentSlot}. -1 if none. */
    public int allocateAfter(int parentSlot) {
        int slot = firstFreeAfter(parentSlot);
        if (slot >= 0) reserveOrMarkUsed(slot);
        return slot;
    }

    int firstFreeAfter(int parentSlot) {
        // AllocateObjectAfterCurrent (sonic3k.asm:37957-37971) never wraps.
        // Search the native range first, then continue past the end of Process_Sprites.
        int nativeStart = Math.max(0, layout.toExecIndex(parentSlot) + 1);
        if (nativeStart < layout.dynamicSlotCount()) {
            int bit = used.nextClearBit(nativeStart);
            if (bit < layout.dynamicSlotCount()) return layout.toSlotIndex(bit);
        }
        if (overflowCapacity == 0) return -1;
        int start = Math.max(0, parentSlot - layout.processSlotCount() + 1);
        int bit = overflowUsed.nextClearBit(start);
        return bit < overflowCapacity ? layout.processSlotCount() + bit : -1;
    }

    boolean isOverflowSlot(int slot) {
        return slot >= layout.processSlotCount() && slot < executionSlotCount();
    }

    boolean isAllocatableSlot(int slot) {
        return layout.isDynamicSlot(slot) || isOverflowSlot(slot);
    }

    int executionSlotCount() {
        return layout.processSlotCount() + overflowCapacity;
    }

    int occupiedProcessEnd() {
        return layout.processSlotCount() + overflowUsed.length();
    }

    /** Re-reserve a specific dynamic slot (rewind restore of subsystem-owned occupants). */
    public boolean reserve(int slotIndex) {
        if (!isAllocatableSlot(slotIndex) || !isEmpty(slotIndex)) return false;
        reserveOrMarkUsed(slotIndex);
        return true;
    }

    public void release(int slotIndex) {
        if (layout.isDynamicSlot(slotIndex)) {
            used.clear(layout.toExecIndex(slotIndex));
        } else if (isOverflowSlot(slotIndex)) {
            overflowUsed.clear(slotIndex - layout.processSlotCount());
        }
    }

    public boolean isEmpty(int slotIndex) {
        if (isOverflowSlot(slotIndex)) return !overflowUsed.get(slotIndex - layout.processSlotCount());
        return !layout.isDynamicSlot(slotIndex) || !used.get(layout.toExecIndex(slotIndex));
    }

    public void clear() {
        used.clear();
        overflowUsed.clear();
        peak = 0;
    }

    // --- Occupancy introspection + rewind/restore (parity with the prior raw `usedSlots` usage) ---

    /** Number of occupied dynamic slots (was {@code usedSlots.cardinality()}). */
    public int activeCount() { return used.cardinality() + overflowUsed.cardinality(); }

    /** Snapshot occupancy for rewind (was {@code usedSlots.toLongArray()}). */
    public long[] toLongArray() { return used.toLongArray(); }

    /** Restore occupancy from a rewind snapshot (replaces the BitSet contents wholesale). */
    public void restoreFromLongArray(long[] bits) {
        used.clear();
        used.or(BitSet.valueOf(bits));
        overflowUsed.clear();
        peak = Math.max(peak, activeCount());
    }

    void restoreOverflow(long[] bits) {
        BitSet restored = BitSet.valueOf(bits);
        if (restored.length() > overflowCapacity) {
            throw new IllegalArgumentException("Rewind overflow occupancy exceeds level capacity");
        }
        overflowUsed.clear();
        overflowUsed.or(restored);
        peak = Math.max(peak, activeCount());
    }

    /**
     * Restore the peak-occupancy counter to a rewind-snapshot value verbatim (replaces
     * {@code ObjectManager}'s prior {@code peakSlotCount = snapshot.peakSlotCount()}
     * assignment). The snapshot's peak is always {@literal >=} its own occupancy, so the
     * restored peak never undercounts the freshly restored slots.
     */
    public void restorePeakSlotCount(int snapshotPeak) {
        peak = snapshotPeak;
    }

    /**
     * Force-mark a dynamic slot occupied regardless of current state — for rewind
     * restore and pre-assigned/reserved slots where {@link #reserve(int)}'s
     * "fail if already taken" semantics are not wanted. No-op for non-dynamic slots.
     */
    public void reserveOrMarkUsed(int slotIndex) {
        if (layout.isDynamicSlot(slotIndex)) {
            used.set(layout.toExecIndex(slotIndex));
        } else if (isOverflowSlot(slotIndex)) {
            overflowUsed.set(slotIndex - layout.processSlotCount());
        }
        peak = Math.max(peak, activeCount());
    }
}
