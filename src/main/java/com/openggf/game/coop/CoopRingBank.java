package com.openggf.game.coop;

import com.openggf.game.LevelState;
import com.openggf.level.LevelManager;

/** A partner uses the game's own ring and life thresholds, and the same clock as P1. */
final class CoopRingBank implements LevelState {
    record State(int rings, int flags) { }
    private final LevelState bank;
    private final LevelManager level;

    CoopRingBank(LevelManager level) {
        this.level = level;
        bank = level.getWorldSession().getGameModule().createLevelState();
    }

    State capture() { return new State(getRings(), getRingExtraLifeFlags()); }
    void restore(State state) {
        setRings(state.rings());
        setRingExtraLifeFlags(state.flags());
    }

    @Override public int getRings() { return bank.getRings(); }
    @Override public void addRings(int amount) { bank.addRings(amount); }
    @Override public void setRings(int rings) { bank.setRings(rings); }
    @Override public int getRingExtraLifeFlags() { return bank.getRingExtraLifeFlags(); }
    @Override public void setRingExtraLifeFlags(int flags) { bank.setRingExtraLifeFlags(flags); }
    @Override public void resetRingsForLoss() { bank.resetRingsForLoss(); }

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
