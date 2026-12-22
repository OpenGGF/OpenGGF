package tractor;

import com.openggf.mods.run.RunHandle;

/** Fuel belongs to the attempt. Only admitted driving steps can spend it. */
final class Nitro {
    static final int CAPACITY = 270;
    private static final int BURN = 3;
    private int fuel = CAPACITY;
    private int firing;
    private boolean held, requested;
    private boolean cutOut = true;

    int fuel() { return fuel; }
    int firing() { return firing; }
    boolean active() { return firing != 0; }
    boolean lift() { return held && cutOut; }

    void controls(boolean down, boolean menu) {
        held = down;
        // Don't launch out of a parts picker or stutter on the first few drops after running dry.
        cutOut = down && (cutOut || menu);
    }

    void request(RunHandle handle, boolean resumed) {
        if (held && resumed) cutOut = true;
        requested = held && !cutOut && fuel >= BURN && handle.boostPlayer();
    }

    void step(int pickups) {
        firing = requested ? firing + 1 : 0;
        // 90 frames from a full tank. Coasting restores one unit per frame, a pickup buys
        // three more powered frames. The same counter as Tails excludes our own grants.
        fuel = Math.min(CAPACITY, fuel + (requested ? -BURN : 1) + 9 * pickups);
        if (requested && fuel < BURN) {
            fuel = 0;
            cutOut = true;
        }
        requested = false;
    }
}
