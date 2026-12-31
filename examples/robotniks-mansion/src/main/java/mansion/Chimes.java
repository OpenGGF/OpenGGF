package mansion;

import static mansion.House.*;

/** The clock calls twice. This is a question. A
 * mistaken answer repeats just that call. The real bell waits forever. */
final class Chimes {
    static final int WHISPER = 104, BEAT = 96;
    int calls, time, recoil;

    void reset() { calls = time = recoil = 0; }
    boolean supper() { return calls == 2; }

    boolean step(House h, int held, boolean answer) {
        if (supper()) {
            if (answer) h.sound = FIT;
            return answer;
        }
        if (recoil > 0) {
            recoil--;
            return false;
        }
        if (answer || (held & ACTION) != 0) {
            if (time > 0 || answer) {
                h.sound = CLUNK;
                time = 0;
                recoil = 32;
            }
            return false;
        }
        if (++time == 1) h.sound = Arrival.BREATH;
        if (time == BEAT) {
            calls++;
            time = 0;
            h.sound = supper() ? RING : TICK;
        }
        return false;
    }
}
