package com.openggf.game.sonic2.specialstage.look;

import com.openggf.game.specialstage.look.LookKit;

import static com.openggf.game.specialstage.look.LookKit.FAR;
import static com.openggf.game.specialstage.look.LookKit.NEAR;

/**
 * The original's camera, moving smoothly between the ROM's pictures.
 *
 * <p>Everything is in the world of {@link HalfpipeTrack}. A stage is over a thousand units
 * long, so send vertices to the GPU relative to {@link #eye} and use {@link #viewProjection}.</p>
 */
public final class HalfpipeCamera {
    /** Focal length in screen pixels when the screen is 224 pixels high. */
    public static final double FOCAL = 321;
    /** The horizon sits half a pixel below the middle of the 224 lines. */
    public static final double CENTRE_Y = 112.5;

    // Where the ROM's hill pictures leave the plain ride-along camera, for pictures 9 to 23 of the segment:
    // height, and extra pitch in radians. Everywhere else both are zero.
    private static final int HILL_FROM = 9;
    private static final double[] RISE_HEIGHT = curve(-.002, -.004, .001, .003, -.003, -.023, -.061, -.119,
            -.170, -.160, -.128, -.094, -.072, -.063, -.035);
    private static final double[] RISE_PITCH = curve(.001, .003, -.001, -.005, -.008, -.013, -.007, .006,
            .022, .013, .011, .005, .002, .007, .028);
    private static final double[] DROP_HEIGHT = curve(.005, .007, .011, -.022, -.023, -.055, -.087, -.144,
            -.168, -.155, -.119, -.070, -.006, .001, -.007);
    private static final double[] DROP_PITCH = curve(-.003, -.004, -.005, -.023, -.019, -.027, -.018, -.002,
            .032, .033, .029, .021, .002, -.003, .004);
    /** The camera looks along the track, on average from this many pictures ahead of itself to this many. */
    private static final double LOOK_FROM = 0.04, LOOK_TO = 0.94;
    /** It also looks up by this much, in radians. */
    private static final double TILT = 0.0011;

    public final double[] eye = new double[3];
    public final double[] right = new double[3];
    public final double[] up = new double[3];
    public final double[] forward = new double[3];
    /** Heading and pitch in radians, for skies that should turn with the track. */
    public double heading, pitch;

    private final HalfpipeTrack.Pose pose = new HalfpipeTrack.Pose();
    private final float[] rotation = new float[16], projection = new float[16];

    HalfpipeCamera() { }

    /** Ride the track at {@code s}. */
    public void follow(HalfpipeTrack track, double s) {
        track.pose(s, pose);
        pose.at(0, -HalfpipeTrack.EYE_BELOW_RIM + hill(track, s, RISE_HEIGHT, DROP_HEIGHT), 0, eye);
        double lookHeading = 0, lookPitch = 0;
        int steps = 7;
        for (int i = 0; i < steps; i++) {
            double at = s + LOOK_FROM + (LOOK_TO - LOOK_FROM) * i / (steps - 1);
            lookHeading += track.headingAt(at) / steps;
            lookPitch += track.pitchAt(at) / steps;
        }
        aim(lookHeading, lookPitch + TILT + hill(track, s, RISE_PITCH, DROP_PITCH));
    }

    /** Point the camera without moving it. */
    public void aim(double newHeading, double newPitch) {
        heading = newHeading;
        pitch = newPitch;
        double sh = Math.sin(heading), ch = Math.cos(heading), sp = Math.sin(pitch), cp = Math.cos(pitch);
        set(right, ch, 0, -sh);
        set(up, -sh * sp, cp, -ch * sp);
        set(forward, sh * cp, sp, ch * cp);
    }

    /**
     * The weights of the cubic B-spline that passes through these values and is zero around them, so that
     * neither the camera nor its speed ever jumps.
     */
    private static double[] curve(double... values) {
        double[] weights = values.clone();
        int last = values.length - 1;
        for (int pass = 0; pass < 20; pass++) {
            for (int k = 0; k <= last; k++) {
                weights[k] = (6 * values[k] - (k > 0 ? weights[k - 1] : 0) - (k < last ? weights[k + 1] : 0)) / 4;
            }
        }
        return weights;
    }

    private static double hill(HalfpipeTrack track, double s, double[] rise, double[] drop) {
        double value = 0;
        int base = (int) Math.floor(s);
        double f = s - base;
        double[] w = {(1 - f) * (1 - f) * (1 - f) / 6, (3 * f * f * f - 6 * f * f + 4) / 6,
                (-3 * f * f * f + 3 * f * f + 3 * f + 1) / 6, f * f * f / 6};
        for (int i = 0; i < 4; i++) {
            int picture = base - 1 + i;
            HalfpipeTrack.Segment g = track.segmentAt(picture);
            int k = Math.floorMod(picture, track.length()) - g.start() - HILL_FROM;
            double[] table = g.kind() == HalfpipeTrack.Kind.TURN_THEN_RISE ? rise
                    : g.kind() == HalfpipeTrack.Kind.TURN_THEN_DROP ? drop : null;
            if (table != null && k >= 0) value += w[i] * table[k];
        }
        return value;
    }

    /** World point to camera space: x right, y up, z distance ahead. */
    public double[] toView(double[] world, double[] out) {
        double x = world[0] - eye[0], y = world[1] - eye[1], z = world[2] - eye[2];
        double vx = x * right[0] + y * right[1] + z * right[2];
        double vy = x * up[0] + y * up[1] + z * up[2];
        double vz = x * forward[0] + y * forward[1] + z * forward[2];
        out[0] = vx;
        out[1] = vy;
        out[2] = vz;
        return out;
    }

    /** World point to screen: pixels from the top left of a 224-high screen, and distance ahead. */
    public double[] project(double[] world, double logicalWidth, double[] out) {
        toView(world, out);
        double z = out[2];
        out[0] = logicalWidth / 2 + FOCAL * out[0] / z;
        out[1] = CENTRE_Y - FOCAL * out[1] / z;
        return out;
    }

    /** The unit direction from the eye through a pixel of a 224-high screen. */
    public double[] ray(double screenX, double screenY, double logicalWidth, double[] out) {
        double x = (screenX - logicalWidth / 2) / FOCAL, y = (CENTRE_Y - screenY) / FOCAL;
        double n = 1 / Math.sqrt(x * x + y * y + 1);
        for (int i = 0; i < 3; i++) out[i] = (right[i] * x + up[i] * y + forward[i]) * n;
        return out;
    }

    /** For vertices given relative to {@link #eye}. It puts the pipe exactly where the ROM drew it. Column-major. */
    public void viewProjection(double logicalWidth, float[] out) {
        for (int i = 0; i < 3; i++) {
            rotation[i * 4] = (float) right[i];
            rotation[i * 4 + 1] = (float) up[i];
            rotation[i * 4 + 2] = (float) -forward[i];
        }
        rotation[15] = 1;
        projection[0] = (float) (FOCAL / (logicalWidth / 2));
        projection[5] = (float) (FOCAL / 112);
        projection[9] = (float) ((CENTRE_Y - 112) / 112);
        projection[10] = (float) ((FAR + NEAR) / (NEAR - FAR));
        projection[11] = -1;
        projection[14] = (float) (2 * FAR * NEAR / (NEAR - FAR));
        LookKit.multiply(projection, rotation, out);
    }

    private static void set(double[] v, double x, double y, double z) {
        v[0] = x;
        v[1] = y;
        v[2] = z;
    }
}
