package mansion;

/**
 * Two bodies joined by a spring that can pull, but cannot push. Coordinates
 * here are sixteenths of a room pixel, positive towards the guest, so a
 * lunge to the left and one to the right have exactly the same traction.
 */
final class Tow {
    private static final int UNIT = 16;
    private static final int MAX_GRIP = 18;
    private int shoe, tail, velocity, flight, back, front, slack, furthest;
    private int kick, effort, counter, counterAge, target, grip, ground;
    private int releaseGrace;
    private boolean countered;

    void latch(int sonic, int ghost, int side, int length, int dash, int force, boolean fightsBack) {
        back = (side > 0 ? 32 : -448) * UNIT;
        front = back + 414 * UNIT;
        shoe = furthest = side * sonic * UNIT;
        tail = side * ghost * UNIT;
        slack = length * UNIT;
        kick = dash;
        effort = force;
        counter = fightsBack ? 15 : 0;
        velocity = counterAge = grip = ground = releaseGrace = 0;
        flight = 60;
        countered = false;
        target = 62 * UNIT;
    }

    void step(int age, int lean, boolean spinningFree, boolean extraGrip) {
        if (spinningFree) lean = 0;
        if (lean > 0) releaseGrace = 7;
        else if (lean < 0) releaseGrace = 0;
        else if (releaseGrace > 0) releaseGrace--;
        int gain = extraGrip ? 4 : 2;
        grip = Math.clamp(grip + (lean > 0 ? gain : lean < 0 ? -7 : -4), 0, MAX_GRIP + (extraGrip ? 4 : 0));
        // The guest braces once as it feels the line winding in. This
        // second kick is provoked by actual ground gained, never a timer.
        if (!countered && counter > 0 && ground >= target / 3) {
            countered = true;
            counterAge = 1;
        } else if (counterAge > 0) counterAge++;

        int thrust = age <= kick ? effort : kicking() ? 32 : wound() ? 6 : 5;
        int traction = wound() && grip > 10 ? 6 : age < kick ? grip * 2 / 3 : grip;
        if (lean < 0) traction -= 6;
        int stretch = tail - shoe - slack;
        int spring = stretch > 0 ? Math.clamp(stretch / 18 + (flight - velocity) / 4, 0, 30) : 0;
        velocity = Math.clamp((velocity + spring - traction) * 14 / 16, -72, 72);
        flight = Math.clamp((flight + thrust - spring) * 14 / 16, -98, 98);
        int next = shoe + velocity;
        shoe = Math.clamp(next, back, front - slack - 15 * UNIT);
        if (shoe != next) velocity = 0;
        tail += flight;
        if (tail > front) {
            tail = front;
            flight = 0;
        } else if (tail < shoe + 48 * UNIT) {
            tail = shoe + 48 * UNIT;
            flight = Math.max(flight, velocity);
        }

        // Mark the furthest skid on the rug. Only pulling Sonic back across
        // the rug turns the reel. Releasing the pad can give that ground back.
        furthest = Math.max(furthest, shoe);
        if (age == kick) target = Math.clamp(furthest - back - 4 * UNIT, 24 * UNIT, 62 * UNIT);
        ground = Math.min(target, furthest - shoe);
    }

    int player(int side) { return side * (shoe / UNIT); }
    int guest(int side) { return side * (tail / UNIT); }
    int speed() { return velocity; }
    boolean sliding() { return velocity > 10; }
    int extension() { return (tail - shoe - slack) / UNIT; }
    int progress(int size) { return size * ground / target; }
    boolean wound() { return ground >= target; }
    boolean braced() { return grip >= 6 && releaseGrace > 0; }
    boolean kicking() { return counterAge >= 7 && counterAge < 7 + counter; }
    boolean aboutToKick() { return counterAge > 0 && counterAge < 7; }
    boolean kickStarted() { return counterAge == 7; }
}
