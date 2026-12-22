package sonicbros.sim;

/** How a platform moves: its offset from its resting place on a frame. */
public interface Motion {
    double dx(Oscillation osc, long frame);

    double dy(Oscillation osc, long frame);

    /** A sine of {@code period} frames, {@code ax, ay} pixels each way: the mod's own bobbing ledges and lifts. */
    record Sine(double ax, double ay, int period, double phase) implements Motion {
        @Override public double dx(Oscillation osc, long f) { return period == 0 ? 0 : ax * Math.sin(2 * Math.PI * f / period + phase); }

        @Override public double dy(Oscillation osc, long f) { return period == 0 ? 0 : ay * Math.sin(2 * Math.PI * f / period + phase); }
    }

    /**
     * Back and forth on one of the shared oscillators, centred on the resting place, as
     * {@code Obj_LBZMovingPlatform} and {@code Obj_DEZFloatingPlatform} move (loc_258D0 to
     * loc_25910, sonic3k.asm): the offset is the oscillator's high byte less half its swing
     * ({@code $20} for {@code Oscillating_table+$0A}, {@code $40} for {@code +$1E}), negated when
     * the object is flipped. {@code Obj_FloatingPlatform}'s Platform_Horizontal64/Vertical64 use the
     * same oscillators from one end instead of the middle.
     */
    record Swing(int offset, int half, boolean vertical, boolean flipped) implements Motion {
        private double at(Oscillation osc, long f) {
            double v = osc.at(offset, f) - half;
            return flipped ? -v : v;
        }

        @Override public double dx(Oscillation osc, long f) { return vertical ? 0 : at(osc, f); }

        @Override public double dy(Oscillation osc, long f) { return vertical ? at(osc, f) : 0; }
    }

    /**
     * Round a circle at one angle step a frame ({@code dir} +1 or -1, 256 steps a turn), as
     * {@code Obj_MGZSwingingPlatform} turns at the end of its chain (sub_34074, sonic3k.asm): x is
     * the cosine and y the sine of the angle, times {@code radius}. The platform itself stays level.
     */
    record Circle(double radius, int startAngle, int dir) implements Motion {
        public int angle(long f) { return Math.floorMod(startAngle + dir * f, 256); }

        @Override public double dx(Oscillation osc, long f) { return radius * cos(angle(f)); }

        @Override public double dy(Oscillation osc, long f) { return radius * sin(angle(f)); }

        /** GetSineCosine's table: sine of a 256-step angle, rounded to 1/256. */
        static double sin(int angle) { return Math.round(256 * Math.sin(2 * Math.PI * angle / 256)) / 256.0; }

        static double cos(int angle) { return sin(angle + 64); }
    }

    /** Stays put. */
    final class Still implements Motion {
        @Override public double dx(Oscillation osc, long f) { return 0; }

        @Override public double dy(Oscillation osc, long f) { return 0; }
    }
}
