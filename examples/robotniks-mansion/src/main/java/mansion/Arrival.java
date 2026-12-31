package mansion;

import static mansion.House.*;
import static mansion.Tug.Phase.*;

/**
 * The first visit stays on the hall's clock and carpet. The only thing
 * timed during the fight is Tails' work. A hit never restarts a shot.
 */
final class Arrival {
    enum Beat { OFF, WALK, BUILD, TOSS, FIRST_CATCH, EXIT }
    enum Speech { WHISPER, SONIC, TAILS, COUNT, THREE, IDEA, CATCH, BENCH }

    static final int CALL = 95, ANSWER = 168, DENIAL = 243, COUNT = 326, THIRD = 443, DARK = 504;
    static final int WAKE = DARK + 60, RELEASE = 37, RECEIVE = 76;
    static final int BENCH_X = 111;
    static final int BREATH = 0x97;
    private static final int SLAM = 0x91, CHAIN = 0x94, OMINOUS = 0xa1,
            RATTLE = 0x7c, CLANK = 0x9e, SPARK = 0x5c, JUMP = 0x62;

    Beat beat = Beat.OFF;
    int time, knocks;

    boolean bare() { return beat == Beat.WALK || beat == Beat.BUILD || beat == Beat.TOSS; }
    boolean staged() { return bare() || beat == Beat.EXIT; }

    void set(Beat next) {
        beat = next;
        time = 0;
        if (next == Beat.WALK) knocks = 0;
    }

    Speech speech() {
        return switch (beat) {
            case WALK -> {
                if (time < CALL || time >= DARK) yield null;
                if (time < ANSWER) yield Speech.WHISPER;
                if (time < DENIAL) yield Speech.SONIC;
                if (time < COUNT) yield Speech.TAILS;
                if (time < THIRD) yield Speech.COUNT;
                yield Speech.THREE;
            }
            case BUILD -> time < 98 ? Speech.IDEA : null;
            case TOSS -> time < RECEIVE ? Speech.CATCH : null;
            case EXIT -> time < 183 ? Speech.BENCH : null;
            default -> null;
        };
    }

    /** The left jamb, the desk and the final stride to the kitchen. */
    int foxX() {
        return switch (beat) {
            case WALK -> Math.clamp(30 + (time - 12) * 3 / 2, 30, BENCH_X);
            case BUILD -> BENCH_X + Tug.ease(0, 22, time - 14, 22) - Tug.ease(0, 22, time - 41, 34)
                    + Tug.ease(0, 30, time - 107, 34)
                    - Tug.ease(0, 30, time - 157, 28)
                    - Tug.ease(0, 26, time - 214, 27) + Tug.ease(0, 26, time - 259, 30);
            case EXIT -> Tug.ease(BENCH_X, 36, time - 168, 43);
            default -> BENCH_X;
        };
    }

    void step(House h, int direction) {
        time++;
        switch (beat) {
            case WALK -> walk(h);
            case BUILD -> build(h, direction);
            case TOSS -> {
                if (time == RELEASE) h.sound = SPIN;
                else if (time == RECEIVE) h.sound = FIT;
                else if (time == RECEIVE + 21) {
                    h.face = 1;
                    h.tug.home = h.tug.x = Math.max(220, h.x + 58);
                    h.sound = CLICK;
                    set(Beat.FIRST_CATCH);
                }
            }
            case EXIT -> {
                if (time == 157) h.sound = JUMP;
                else if (time == 180) h.sound = DOOR;
                else if (time == 241) h.sound = SLAM;
                else if (time == 270) set(Beat.OFF);
            }
            default -> { }
        }
    }

    private void walk(House h) {
        h.x = Math.min(184, 51 + time * 3 / 2);
        h.face = time >= ANSWER - 6 && time < COUNT + 32 ? -1 : 1;
        h.sound = switch (time) {
            case 12, 38 -> CHAIN;
            case 55 -> DOOR;
            case CALL -> BREATH;
            case COUNT + 30 -> OMINOUS;
            case THIRD -> RATTLE;
            case DARK -> SLAM;
            default -> 0;
        };
        if (time == WAKE) {
            Tug t = h.tug;
            t.sonic = h.x;
            t.focus = 194;
            t.side = 1;
            t.phase = DODGE;
            t.age = 0;
            t.volley.hall(h.x);
            set(Beat.BUILD);
            h.sound = WIND;
        }
    }

    private void build(House h, int direction) {
        Tug t = h.tug;
        Volley v = t.volley;
        t.age = time;
        boolean done = v.step(t, direction);
        h.x = t.sonic;
        if (v.speed != 0 && !v.stunned()) h.face = Integer.signum(v.speed);
        if (v.hurt == 1) {
            knocks++;
            h.sound = CLUNK;
        } else if (v.lock) h.sound = READY;
        else if (v.launch) h.sound = CROSS_SOUND;
        else if (v.crash) h.sound = CLUNK;
        else h.sound = switch (time) {
            case 5, 216 -> JUMP;
            case 41, 143, 248 -> GRAB;
            case 85, 184, 299 -> CLANK;
            case 114 -> RATTLE;
            case 92, 198, 314, 340 -> SPARK;
            case 355 -> FIT;
            default -> 0;
        };
        if (done) {
            t.hide(Room.HALL, Tug.Guest.PORTER, Room.HALL.firstX, true, 0, false);
            h.face = -1;
            set(Beat.TOSS);
        }
    }
}
