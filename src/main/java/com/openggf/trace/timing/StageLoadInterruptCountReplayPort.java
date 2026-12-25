package com.openggf.trace.timing;

import com.openggf.game.internal.CdStageLoadInterruptCountAdmission;
import com.openggf.game.rewind.RewindSnapshottable;
import com.openggf.trace.timing.HardwareTimingStreamLoader.StageLoadInterruptCount;

import java.util.List;

/** One-way admission cursor for the run-root stage clock records. */
public final class StageLoadInterruptCountReplayPort
        implements CdStageLoadInterruptCountAdmission, RewindSnapshottable<StageLoadInterruptCountReplayPort.Cursor> {
    private final List<StageLoadInterruptCount> records;
    private int nextOrdinal;
    private int rawFrame = -1;

    public StageLoadInterruptCountReplayPort(List<StageLoadInterruptCount> records) {
        this.records = List.copyOf(records);
    }

    public void beginStageLoadCountRow(int physicalFrame) {
        if (physicalFrame < 0 || physicalFrame <= rawFrame) {
            throw new IllegalStateException("Stage-load count rows must be strictly increasing");
        }
        if (nextOrdinal < records.size() && records.get(nextOrdinal).rawFrame() < physicalFrame) {
            throw new IllegalStateException("Unused stage-load count at ordinal " + nextOrdinal);
        }
        rawFrame = physicalFrame;
    }

    @Override
    public int admitStageLoadInterruptCount(String verifiedProgramFingerprint) {
        if (nextOrdinal >= records.size()) {
            throw new IllegalStateException("Unexpected stage clock clear at physical row " + rawFrame);
        }
        var record = records.get(nextOrdinal);
        if (record.ordinal() != nextOrdinal || record.rawFrame() != rawFrame
                || !record.loadFingerprint().equals(verifiedProgramFingerprint)) {
            throw new IllegalStateException("Stage-load count does not match production at ordinal "
                    + nextOrdinal + " on physical row " + rawFrame);
        }
        nextOrdinal++;
        return record.routineZeroCount();
    }

    public void verifyStageLoadCountsComplete() {
        if (nextOrdinal != records.size()) {
            throw new IllegalStateException("Unused stage-load count at ordinal " + nextOrdinal);
        }
    }

    @Override
    public String key() {
        return "stage-load-interrupt-count";
    }

    public record Cursor(int nextOrdinal, int rawFrame) { }

    @Override
    public Cursor capture() {
        return new Cursor(nextOrdinal, rawFrame);
    }

    @Override
    public void restore(Cursor cursor) {
        if (cursor.nextOrdinal() < 0 || cursor.nextOrdinal() > records.size() || cursor.rawFrame() < -1) {
            throw new IllegalArgumentException("Invalid stage-load count rewind cursor");
        }
        nextOrdinal = cursor.nextOrdinal();
        rawFrame = cursor.rawFrame();
    }

    @Override
    public void resetForMissingSnapshot() {
        nextOrdinal = 0;
        rawFrame = -1;
    }
}
