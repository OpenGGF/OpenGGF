package com.openggf.game.sonic2.scroll;

import com.openggf.game.GameServices;
import com.openggf.game.internal.LockedTitleCardLevelStepGate;
import com.openggf.game.session.EngineTiming;

/**
 * The signed first word of TempArray_LayerDef shared by SwScrl_Title
 * (s2.asm:15249-15258), SwScrl_EHZ (s2.asm:15305-15314) and SwScrl_CPZ
 * (s2.asm:17311-17316,17417-17430). A new parallax owner can replace the
 * camera handlers without ending the cartridge visit.
 */
public final class Sonic2Ripple {
    private final boolean live;
    private int phase;
    private int lastVInt;

    /** Isolated handlers and projections take their service number from the caller. */
    public Sonic2Ripple() {
        this(false);
    }

    private Sonic2Ripple(boolean live) {
        this.live = live;
    }

    public static Sonic2Ripple live() {
        return new Sonic2Ripple(true);
    }

    public int phase() {
        return phase;
    }

    public void clear() {
        phase = 0;
        lastVInt = 0;
    }

    public void deform(int tick) {
        int vInt = live && GameServices.hasRuntime()
                ? (int) EngineTiming.vIntRunCounter().value() : tick;
        // Only an executed deformation counts. Never catch up on paused
        // waits, or count the same service again when refreshing its output.
        if (vInt != lastVInt && (vInt & 7) == 0) phase = (short) (phase - 1);
        lastVInt = vInt;
    }

    void deformLevel(int tick) {
        // The lock-on cartridge provides its own title card. Use the active
        // card's gate on the object passes that refresh the scroll output.
        // Only Obj34_BackgroundOutInit runs deformation (s2.asm:27587-27596).
        if (live && GameServices.hasRuntime()) {
            var card = GameServices.module().getTitleCardProvider();
            if (card instanceof LockedTitleCardLevelStepGate gate && card.shouldRunPlayerPhysics()
                    && !gate.runsLevelScrollAndEventsThisLockedPass()) return;
        }
        deform(tick);
    }

    record State(int phase, int lastVInt) { }

    State capture() {
        return new State(phase, lastVInt);
    }

    void restore(State saved) {
        phase = saved.phase();
        lastVInt = saved.lastVInt();
    }
}
