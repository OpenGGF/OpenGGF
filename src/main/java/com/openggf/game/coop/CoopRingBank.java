package com.openggf.game.coop;

import com.openggf.game.LevelState;
import com.openggf.level.LevelManager;

/**
 * Each player can spend only their own rings. The level owns the team total and
 * pays its native life thresholds once. Shared writes, such as an inherited
 * checkpoint balance, belong to the pilot unless an award has a named collector.
 */
final class CoopRingBank implements LevelState {
    private final LevelManager level;
    private final CoopRoster roster;
    private final int slot;
    private int balance;

    CoopRingBank(LevelManager level, CoopRoster roster, int slot) {
        this.level = level;
        this.roster = roster;
        this.slot = slot;
    }

    // LevelRewindSnapshotAdapter already restores the total and threshold flags.
    // Restoring personal balances must neither write it again nor pay an award.
    int capture() { return balance; }
    void restore(int value) { balance = value; }

    @Override public int getRings() {
        return slot == roster.pilot() ? Math.max(0, clock().getRings() - roster.partnerRings()) : balance;
    }

    @Override public void addRings(int amount) {
        var total = clock();
        int before = total.getRings();
        total.addRings(Math.max(-getRings(), amount));
        if (slot != roster.pilot()) balance += total.getRings() - before;
    }

    @Override public void setRings(int rings) {
        int next = Math.max(0, rings);
        var total = clock();
        total.setRings(total.getRings() - getRings() + next);
        if (slot != roster.pilot()) balance = next;
    }

    @Override public int getRingExtraLifeFlags() { return clock().getRingExtraLifeFlags(); }
    @Override public void setRingExtraLifeFlags(int flags) { clock().setRingExtraLifeFlags(flags); }
    @Override public void resetRingsForLoss() { setRings(0); }

    private LevelState clock() { return level.getLevelGamestate(); }
    @Override public void update() { /* LevelManager ticks the one shared clock. */ }
    @Override public boolean isTimeOver() { return clock().isTimeOver(); }
    @Override public String getDisplayTime() { return clock().getDisplayTime(); }
    @Override public boolean shouldFlashTimer() { return clock().shouldFlashTimer(); }
    @Override public boolean getFlashCycle() { return clock().getFlashCycle(); }
    @Override public void pauseTimer() { clock().pauseTimer(); }
    @Override public void resumeTimer() { clock().resumeTimer(); }
    @Override public boolean isTimerPaused() { return clock().isTimerPaused(); }
    @Override public int getElapsedSeconds() { return clock().getElapsedSeconds(); }
    @Override public long getTimerFrames() { return clock().getTimerFrames(); }
    @Override public void setTimerFrames(long frames) { clock().setTimerFrames(frames); }
}
