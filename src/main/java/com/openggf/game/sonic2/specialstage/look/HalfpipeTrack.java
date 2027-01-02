package com.openggf.game.sonic2.specialstage.look;

import java.util.Arrays;

/**
 * The half-pipe as a real 3D object, rebuilt from the 56 track pictures in the ROM.
 *
 * <p>The original drew the pipe from pre-rendered pictures. Every picture matches one
 * camera inside a perfectly round half-pipe seen through H32's 5:4 pixels, so a look can
 * draw that pipe at any resolution and it bends, climbs and drops where the ROM's does.</p>
 *
 * <p><b>Units.</b> The pipe's radius is 1. {@code s} is a place along the track in <i>pictures</i>:
 * the stage advances one picture every five updates at its normal speed. A picture of a straight
 * covers more ground than the others, so {@link #along} turns distances into places. The path runs
 * along the centre of the pipe's open top (rim height). x is right, y is up, z is forward.</p>
 *
 * <p><b>Around the pipe</b>, {@code degrees} is 0 at the bottom, −90 at the left rim and
 * +90 at the right rim. The ROM's angle byte converts with {@link #degrees(double)}.</p>
 */
public final class HalfpipeTrack {
    // All of these numbers come from one fit to the painted edges in all 56 pictures and to the ROM's
    // object table together. Half of those edges land within 0.6 pixels, nine in ten within 2.

    /** The usual length of a picture, for sizes where a little more or less does not show. */
    public static final double UNITS_PER_PICTURE = 1.462;
    /** How far the camera goes in one picture of a straight. The original speeds up there by a fifth. */
    private static final double STRAIGHT_UNITS = 1.756;
    /** Heading change per picture in a turn, and pitch change per picture on a hill. */
    public static final double TURN_RATE = 0.182;
    public static final double HILL_RATE = 0.1906;
    /** A turn takes this many pictures. */
    public static final int TURN = 12;

    /** The camera hangs this far below the open top. */
    public static final double EYE_BELOW_RIM = 0.4645;
    /** The players run on a circle of this radius, whose centre sits {@link #ORBIT_LIFT} above the rim. */
    public static final double ORBIT_RADIUS = 0.8896;
    public static final double ORBIT_LIFT = 0.03;
    /** A runner at the normal ss_z of $6E is this far ahead of the camera along the track. */
    public static final double PLAYER_DISTANCE = 2.6;
    /**
     * An item at depth 0 is this many pictures ahead of the camera, and four depth units are one picture.
     * Rings and bombs float on this circle, well clear of the pipe, about chest high to a runner.
     * The emerald floats higher still.
     */
    public static final double ITEM_AHEAD = 0.38, ITEM_RADIUS = 0.704, EMERALD_RADIUS = 0.49;
    /** The ROM centres every item's shadow a quarter further out than a ring, so a little clear of the pipe. */
    public static final double SHADOW_RADIUS = 0.88;

    // Markings, in degrees around the pipe or in pipe radii.
    public static final double STRIPE_INNER = 15.3, STRIPE_OUTER = 30.8;
    public static final double RIM_BAND = 76.1;
    /** The ROM's walls go just past upright, so a rim stands a little higher than the pipe's centre line. */
    public static final double RIM = 91.3;
    /**
     * Hoop position to either edge of its painted ring, {@link #HOOP_LEAN_FROM} below the rim. Above there the
     * ROM's rings lean forward and below it back. {@link #lean} says how much.
     */
    public static final double HOOP_HALF_WIDTH = 0.2, HOOP_LEAN_FROM = 0.7;
    /**
     * Seven balls stand over each hoop, every 30 degrees from rim to rim on this half ellipse. The ROM's
     * arches lean forward a little, so the top ball is {@link #ARCH_LEAN} further on than the bottom two.
     * {@link #arch} says where those stand.
     */
    public static final double ARCH_HALF_WIDTH = 0.95, ARCH_HEIGHT = 0.88, ARCH_LEAN = 0.25, BALL_RADIUS = 0.135;
    /**
     * A checkpoint puts a ring round every ball of the arch this many pictures ahead of the camera, the third one, and there
     * they stay until it has gone by (Obj5A_CheckpointRainbow, s2.asm:71820-71903). {@link #BALL_RING} is their size.
     */
    public static final double RINGED = 9.68, BALL_RING = 0.152;
    public static final int BALLS = 7;
    /** Yellow arrows on the two floor stripes. {@link #arrow} says how long each one is. */
    public static final double ARROW_CENTRE = 23.4, ARROW_HALF_WIDTH = 5.2;
    /**
     * Yellow rails lie on both rims: round bars this far to the side and above the rim, with a ball in the
     * stripe colour at the near end. {@link #rails} says where.
     */
    public static final double RAIL_SIDE = 0.912, RAIL_UP = 0.024, RAIL_RADIUS = 0.056, RAIL_BALL = 0.06;
    /** For a look that stands one rail after every hoop: right on straights, and one of the two in a turn. */
    public static final double RAIL_START = 1.32, RAIL_END = 3.37;

    /** The ROM paints three flat shades, changing at these distances from the camera. */
    public static final double MIDDLE_SHADE = 2.75, FAR_SHADE = 4.6;
    /**
     * How much the ROM shows: hoops, arrows and arches this far away, and then the pipe ends in a wall in the far
     * shade. Its top is {@link #END_TOP} below the rim, with a lip in the far stripe colour. Its pictures change too
     * seldom for anyone to see the markings come. In a display that moves smoothly they come out of the far end.
     */
    public static final double HOOPS_SHOWN = 10, ARROWS_SHOWN = 14, ARCHES_SHOWN = 22, END = 32;
    public static final double END_TOP = 0.18, END_LIP = 0.24;

    public enum Kind {
        TURN_THEN_RISE(24, new double[] {3, 9, 13.82, 18.02, 22}, new double[] {.07, .07, .12, -.23, -.25},
                new double[] {.24, 2.02, 4, 5.77, 6.24, 8, 10, 11.76, 12, 13.05, 14.97, 17.35, 18.97, 21.1, 22.85, 24.05}),
        TURN_THEN_DROP(24, new double[] {3, 9, 13.95, 17.98, 22.03}, new double[] {.07, .07, -.3, -.44, .02},
                new double[] {.24, 2.02, 4, 5.77, 6.24, 8, 10, 11.76, 12, 13.05, 14.93, 17, 18.93, 21.3, 22.95, 24.1}),
        TURN_THEN_STRAIGHT(12, new double[] {3, 9}, new double[] {.07, .07},
                new double[] {.24, 2.02, 4, 5.77, 6.24, 8, 10, 11.76}),
        STRAIGHT(16, new double[] {1.28, 5.28, 9.28, 13.28}, new double[] {-.05, -.05, -.05, -.05},
                new double[] {2.6, 4.65, 6.6, 8.65, 10.6, 12.65, 14.6, 16.65}),
        STRAIGHT_THEN_TURN(11, new double[] {1.28, 5.28, 9.28}, new double[] {-.05, -.05, -.05},
                new double[] {2.6, 4.65, 6.6, 8.65});

        final int pictures;
        final double[] hoops;
        /** How far past its hoop each arch stands, in pipe radii. The ROM's stand well before it on hills. */
        final double[] arches;
        /** Where each rail starts and ends. */
        final double[] rails;

        Kind(int pictures, double[] hoops, double[] arches, double[] rails) {
            this.pictures = pictures;
            this.hoops = hoops;
            this.arches = arches;
            this.rails = rails;
        }

        public int pictures() {
            return pictures;
        }
    }

    /** One stretch of the stage. {@code mirrored} is the ROM's flip bit for it. */
    public record Segment(int index, Kind kind, boolean mirrored, int start) {
        public int end() {
            return start + kind.pictures;
        }
    }

    /** A place on the path: position, then the unit vectors right, up and forward. */
    public static final class Pose {
        public final double[] position = new double[3];
        public final double[] right = new double[3];
        public final double[] up = new double[3];
        public final double[] forward = new double[3];

        /** {@code position + right·x + up·y + forward·z}. */
        public double[] at(double x, double y, double z, double[] out) {
            for (int i = 0; i < 3; i++) out[i] = position[i] + right[i] * x + up[i] * y + forward[i] * z;
            return out;
        }

        /** The point {@code radius} from the pipe's centre line at {@code degrees} around it. */
        public double[] around(double degrees, double radius, double[] out) {
            double a = Math.toRadians(degrees);
            return at(Math.sin(a) * radius, -Math.cos(a) * radius, 0, out);
        }
    }

    private static final int STEPS = 16;
    /** Turns, hills and changes of speed come in over this many pictures instead of starting dead. */
    private static final double TURN_EASE = 0.4, HILL_EASE = 1.33, SPEED_EASE = 1.08;
    private static final int LEAD_IN = 8;

    private final Segment[] segments;
    private final int length;
    private final double[] hoops, rails;
    // Path samples every 1/STEPS picture over one lap plus room behind and ahead.
    private final double[] heading, pitch, x, y, z, turn, climb, distance;

    /**
     * @param layout one byte per segment from the ROM's stage layout: type, plus $80 when mirrored
     */
    public HalfpipeTrack(byte[] layout) {
        if (layout.length == 0) throw new IllegalArgumentException("A stage has at least one segment");
        segments = new Segment[layout.length];
        int at = 0;
        for (int i = 0; i < layout.length; i++) {
            Kind kind = Kind.values()[Math.min(layout[i] & 0x7F, Kind.values().length - 1)];
            segments[i] = new Segment(i, kind, (layout[i] & 0x80) != 0, at);
            at += kind.pictures;
        }
        length = at;
        hoops = Arrays.stream(segments)
                .flatMapToDouble(g -> Arrays.stream(g.kind.hoops).map(h -> g.start + h)).toArray();
        rails = Arrays.stream(segments)
                .flatMapToDouble(g -> Arrays.stream(g.kind.rails).map(r -> g.start + r)).toArray();

        // The turn direction is the flip bit of the last segment that showed a direction picture:
        // the 2nd picture of a straight, the 21st of a rise or the 13th of a drop
        // (SSTrackSetOrientation, s2.asm:9028).
        double[] turnRate = new double[length], climbRate = new double[length], straight = new double[length];
        boolean mirrored = false;
        for (Segment g : segments) {
            for (int k = 0; k < g.kind.pictures; k++) {
                boolean decides = switch (g.kind) {
                    case STRAIGHT -> k % 4 == 1;
                    case STRAIGHT_THEN_TURN -> k == 1;
                    case TURN_THEN_RISE -> k == 20;
                    case TURN_THEN_DROP -> k == 12;
                    case TURN_THEN_STRAIGHT -> false;
                };
                if (decides) mirrored = g.mirrored;
                boolean turning = k < TURN && (g.kind == Kind.TURN_THEN_RISE || g.kind == Kind.TURN_THEN_DROP
                        || g.kind == Kind.TURN_THEN_STRAIGHT);
                if (turning) turnRate[g.start + k] = mirrored ? -TURN_RATE : TURN_RATE;
                if (k >= TURN && g.kind == Kind.TURN_THEN_RISE) climbRate[g.start + k] = k < 18 ? HILL_RATE : -HILL_RATE;
                if (k >= TURN && g.kind == Kind.TURN_THEN_DROP) climbRate[g.start + k] = k < 18 ? -HILL_RATE : HILL_RATE;
                if (g.kind == Kind.STRAIGHT || g.kind == Kind.STRAIGHT_THEN_TURN) straight[g.start + k] = 1;
            }
        }
        int n = (length * 2 + LEAD_IN) * STEPS + 1;
        heading = new double[n];
        pitch = new double[n];
        x = new double[n];
        y = new double[n];
        z = new double[n];
        turn = new double[n];
        climb = new double[n];
        distance = new double[n];
        double ds = 1.0 / STEPS, before = 0;
        for (int i = 0; i < n; i++) {
            double s = i * ds - LEAD_IN;
            turn[i] = eased(turnRate, s, TURN_EASE);
            climb[i] = eased(climbRate, s, HILL_EASE);
            // The camera keeps its speed over a hill, so the rim above it goes faster round the outside of the bend.
            double units = UNITS_PER_PICTURE + (STRAIGHT_UNITS - UNITS_PER_PICTURE) * eased(straight, s, SPEED_EASE)
                    - EYE_BELOW_RIM * climb[i];
            if (i > 0) {
                heading[i] = heading[i - 1] + (turn[i] + turn[i - 1]) / 2 * ds;
                pitch[i] = pitch[i - 1] + (climb[i] + climb[i - 1]) / 2 * ds;
                double h = (heading[i] + heading[i - 1]) / 2, p = (pitch[i] + pitch[i - 1]) / 2;
                double step = (units + before) / 2 * ds;
                distance[i] = distance[i - 1] + step;
                x[i] = x[i - 1] + Math.sin(h) * Math.cos(p) * step;
                y[i] = y[i - 1] + Math.sin(p) * step;
                z[i] = z[i - 1] + Math.cos(h) * Math.cos(p) * step;
            }
            before = units;
        }
    }

    /** A box filter: the same total, no sudden start. */
    private double eased(double[] rate, double s, double width) {
        double from = s - width / 2, to = s + width / 2, sum = 0;
        for (int k = (int) Math.floor(from); k <= (int) Math.floor(to); k++) {
            double overlap = Math.min(to, k + 1) - Math.max(from, k);
            if (overlap > 0 && k >= 0) sum += rate[Math.floorMod(k, length)] * overlap;
        }
        return sum / width;
    }

    /** Pictures in one lap. A stage that has not ended runs its layout again. */
    public int length() {
        return length;
    }

    public Segment[] segments() {
        return segments.clone();
    }

    /** The segment under {@code s}. */
    public Segment segmentAt(double s) {
        double lap = s - Math.floor(s / length) * length;
        int low = 0, high = segments.length - 1;
        while (low < high) {
            int mid = (low + high + 1) >>> 1;
            if (segments[mid].start <= lap) low = mid; else high = mid - 1;
        }
        return segments[low];
    }

    /** Hoop positions with {@code from <= s < to}, in order. */
    public double[] hoops(double from, double to) {
        return marks(hoops, 1, from, to);
    }

    /** The rails that start with {@code from <= s < to}, in order: where each one starts, then where it ends. */
    public double[] rails(double from, double to) {
        return marks(rails, 2, from, to);
    }

    private double[] marks(double[] marks, int each, double from, double to) {
        double[] found = new double[16];
        int count = 0;
        for (double lap = Math.floor(from / length) * length; lap < to; lap += length) {
            for (int i = 0; i < marks.length && marks[i] + lap < to; i += each) {
                if (marks[i] + lap < from) continue;
                if (count + each > found.length) found = Arrays.copyOf(found, count * 2);
                for (int j = 0; j < each; j++) found[count++] = marks[i + j] + lap;
            }
        }
        return Arrays.copyOf(found, count);
    }

    /**
     * The arrows at a hoop: how far before it they start and how far past it they end, in pipe radii.
     * The ROM's are longest on straights and shortest on hills.
     */
    public double[] arrow(double hoop) {
        return pick(hoop, new double[] {-1.03, 2.33}, new double[] {-.53, 1.13}, new double[] {-.83, .9});
    }

    /** How much further forward a painted ring is for every radius of height, in pipe radii. */
    public double lean(double hoop) {
        return pick(hoop, .14, .35, .5);
    }

    private <T> T pick(double hoop, T straight, T turn, T hill) {
        Segment g = segmentAt(hoop);
        if (g.kind == Kind.STRAIGHT || g.kind == Kind.STRAIGHT_THEN_TURN) return straight;
        return hoop - Math.floor(hoop / length) * length - g.start < TURN ? turn : hill;
    }

    /** Where the arch over a hoop stands on the rim. */
    public double arch(double hoop) {
        Segment g = segmentAt(hoop);
        double local = hoop - Math.floor(hoop / length) * length - g.start;
        int nearest = 0;
        for (int i = 1; i < g.kind.hoops.length; i++) {
            if (Math.abs(g.kind.hoops[i] - local) < Math.abs(g.kind.hoops[nearest] - local)) nearest = i;
        }
        return along(hoop, g.kind.arches[nearest]);
    }

    /** Ball {@code i} of the arch over a hoop, from the right: how far right and up it hangs, and its place along the track. */
    public double[] ball(double hoop, int i, double[] out) {
        double a = Math.PI * i / (BALLS - 1);
        out[0] = Math.cos(a) * ARCH_HALF_WIDTH;
        out[1] = Math.sin(a) * ARCH_HEIGHT;
        out[2] = along(arch(hoop), Math.sin(a) * ARCH_LEAN);
        return out;
    }

    /** The hoop nearest to {@code s}. */
    public double hoopNear(double s) {
        double nearest = Double.NaN;
        for (double hoop : hoops(s - length, s + length)) {
            if (!(Math.abs(hoop - s) >= Math.abs(nearest - s))) nearest = hoop;
        }
        return nearest;
    }

    /** The place {@code units} pipe radii further along the track than {@code s}. */
    public double along(double s, double units) {
        double goal = sample(distance, s) + units, at = s + units / UNITS_PER_PICTURE;
        for (int i = 0; i < 6; i++) at += (goal - sample(distance, at)) / UNITS_PER_PICTURE;
        return at;
    }

    /** Pipe radii along the track from one place to another. */
    public double units(double from, double to) {
        return sample(distance, to) - sample(distance, from);
    }

    /** −1 for a full left turn, +1 for a full right turn, 0 when straight. */
    public double turnAt(double s) {
        return sample(turn, s) / TURN_RATE;
    }

    /** +1 where the track curves up, −1 where it curves down. */
    public double climbAt(double s) {
        return sample(climb, s) / HILL_RATE;
    }

    /** Heading in radians: positive is right. */
    public double headingAt(double s) {
        return sample(heading, s);
    }

    /** Slope in radians: positive is uphill. */
    public double pitchAt(double s) {
        return sample(pitch, s);
    }

    /** The path at {@code s}. */
    public Pose pose(double s, Pose out) {
        double h = headingAt(s), p = pitchAt(s);
        double sh = Math.sin(h), ch = Math.cos(h), sp = Math.sin(p), cp = Math.cos(p);
        out.position[0] = sample(x, s);
        out.position[1] = sample(y, s);
        out.position[2] = sample(z, s);
        out.forward[0] = sh * cp;
        out.forward[1] = sp;
        out.forward[2] = ch * cp;
        out.right[0] = ch;
        out.right[1] = 0;
        out.right[2] = -sh;
        // up = forward x right in this left-handed frame (x right, y up, z forward)
        out.up[0] = -sh * sp;
        out.up[1] = cp;
        out.up[2] = -ch * sp;
        return out;
    }

    /** ROM angle byte ($40 = bottom, $00 = right rim, $80 = left rim) to degrees around the pipe. */
    public static double degrees(double romAngle) {
        double d = 90 - romAngle * 360.0 / 256.0;
        return d - 360 * Math.floor((d + 180) / 360);
    }

    private double sample(double[] values, double s) {
        double at = (s + LEAD_IN) * STEPS;
        // Beyond the sampled two laps the last tangent simply continues.
        int i = (int) Math.max(0, Math.min(values.length - 2, Math.floor(at)));
        double f = at - i;
        // Catmull-Rom keeps the camera's speed continuous between samples.
        double a = values[Math.max(0, i - 1)], b = values[i], c = values[i + 1], d = values[Math.min(values.length - 1, i + 2)];
        if (f < 0 || f > 1) return b + (c - b) * f;
        return b + 0.5 * f * (c - a + f * (2 * a - 5 * b + 4 * c - d + f * (3 * (b - c) + d - a)));
    }
}
