package sonicbros.sim;

import java.util.List;

/**
 * A stage's solid geometry in world pixels (y grows downward, the main floor sits near y = 0):
 * one main island with a real floor line and underside, pass-through platforms (some moving),
 * the blast lines that KO, and where fighters start and respawn.
 */
public final class Arena {
    /**
     * What a platform does to whoever lands on it: hold them for {@code hold} frames, sinking
     * the platform {@code sag[k]} pixels on frame {@code k}, then throw them upward at
     * {@code speed} pixels a frame with sound {@code sfx}. {@code holdX} stops them while they
     * sink and gives back their run speed as they leave, as Sky Sanctuary's clouds do;
     * {@code harder} lets a fall faster than 6.375 or 7.375 pixels a frame throw one or two
     * pixels a frame higher, as Mushroom Hill's caps do. {@code recoil} is how far the platform
     * wobbles on each frame after the throw.
     */
    public record Bounce(int hold, double speed, int sfx, boolean holdX, boolean harder, int[] sag, int[] recoil) {
        /**
         * Obj_MHZMushroomCap (sonic3k.asm): Ani_MHZMushroomCap squashes the cap (frame 1, whose
         * byte_3E0DA height is 8 instead of $12, so the rider sinks 10) for five frames and
         * MHZMushroomCap_BounceCharacter throws on the sixth, at its spring frame (3), at -($680), -($780) or -($880) by the
         * landing speed, playing sfx_MushroomBounce ($87).
         */
        public static Bounce mushroomCap() {
            return new Bounce(6, 0x680 / 256.0, Sfx.MUSHROOM_BOUNCE, false, true, new int[] {10, 10, 10, 10, 10, 0}, new int[0]);
        }

        /**
         * Obj_SSZBouncyCloud (sonic3k.asm): sub_45170 stops the rider and counts seven frames down,
         * sinking the cloud by byte_4669F and byte_46698 ($A, $12, $16, $17, $16, $12, $A), then
         * throws at -$700 with the rider's speed given back and plays sfx_Bouncy ($8A); the cloud
         * wobbles through byte_466A0 afterwards.
         */
        public static Bounce cloud() {
            return new Bounce(7, 0x700 / 256.0, Sfx.BOUNCY, true, false, new int[] {10, 18, 22, 23, 22, 18, 10},
                    new int[] {0, -1, -1, 0, 1, 2, 2, 1, 0, -3, -4, -4, -3, 0, 4, 6, 6, 4, 0, -5, -8, -9, -8, -5, 0, 6, 10, 12, 12, 10, 6, 0});
        }

        /** Speed of the throw for a rider that landed at {@code impact} pixels a frame. */
        public double speedFor(double impact) {
            if (!harder) return speed;
            if (impact < 0x660 / 256.0) return speed;
            return impact < 0x760 / 256.0 ? speed + 1 : speed + 2;
        }
    }

    /**
     * A pass-through platform: stand on it from above, jump up through it, hold down to drop.
     * It moves by {@code motion} from its resting place; {@code bounce} (or null) throws riders
     * up; {@code dips} lets it sink four pixels under a rider and rise again, as
     * {@code Obj_FloatingPlatform}'s Platform_Stationary does ({@code $3A} steps 4 toward $40 while
     * stood on, and the platform sits {@code sin($3A) >> 6} lower: sonic3k.asm). The sag and the
     * bounce animation are the match's own state, cleared by {@link Arena#fresh}.
     */
    public static final class Platform {
        private final double x0;
        private final double x1;
        private final double y;
        private final Motion motion;
        private final Bounce bounce;
        private final boolean dips;
        private Oscillation osc = new Oscillation();
        /** How far the platform sits below its path this frame (sinking under a rider, wobbling after a throw). */
        public double sag;
        /** Platform_Stationary's $3A: 0 at rest, $40 fully sunk. */
        public int dip;
        /** Frames since a rider landed (and the bounce began), or -1. */
        public int pressed = -1;
        /** Frames since the last throw, or -1. */
        public int thrown = -1;

        public Platform(double x0, double x1, double y, Motion motion, Bounce bounce, boolean dips) {
            this.x0 = x0;
            this.x1 = x1;
            this.y = y;
            this.motion = motion;
            this.bounce = bounce;
            this.dips = dips;
        }

        /** A platform that moves by {@code ax, ay} pixels over a sine of {@code period} frames (0 keeps it still). */
        public Platform(double x0, double x1, double y, double ax, double ay, int period, double phase) {
            this(x0, x1, y, period == 0 ? new Motion.Still() : new Motion.Sine(ax, ay, period, phase), null, false);
        }

        public double x0() { return x0; }

        public double x1() { return x1; }

        public double y() { return y; }

        public Motion motion() { return motion; }

        public Bounce bounce() { return bounce; }

        public boolean dips() { return dips; }

        public double dx(long frame) { return motion.dx(osc, frame); }

        public double dy(long frame) { return motion.dy(osc, frame); }

        public double left(long frame) { return x0 + dx(frame); }

        public double right(long frame) { return x1 + dx(frame); }

        /** The standing surface on {@code frame}, sag included. */
        public double top(long frame) { return y + dy(frame) + sag; }

        Platform copy(boolean hazards) {
            Platform p = new Platform(x0, x1, y, motion, hazards ? bounce : null, dips);
            return p;
        }
    }

    /**
     * A Carnival Night bumper ({@code Obj_Bumper}, sonic3k.asm): touching its 16-pixel box
     * (collision $D7, Touch_Sizes $17: 8 x 8) throws a fighter straight away from its centre at
     * $700 (7 pixels a frame) with sfx_Bumper ($AA) and lights it (Ani_Bumper). A bumper with a
     * subtype circles its home ({@code orbit} pixels, loc_32E7E: angle = frame counter + subtype,
     * reversed when flipped, sine and cosine shifted right twice: 64 pixels).
     */
    public record Bumper(double x, double y, double orbit, int angle, int dir) {
        public double x(long frame) { return orbit == 0 ? x : x + orbit * Motion.Circle.cos(Math.floorMod(angle + dir * frame, 256)); }

        public double y(long frame) { return orbit == 0 ? y : y + orbit * Motion.Circle.sin(Math.floorMod(angle + dir * frame, 256)); }
    }

    /**
     * Water that floods the stage now and then: it lies at {@code low} for {@code calm} frames,
     * rises to {@code high} at one pixel a frame (DynamicWaterHeight moves Mean_water_level by
     * Water_speed, 1, toward Target_water_level: sonic3k.asm), stays {@code hold} frames and drains
     * at the same speed. {@code warn} frames before it rises, the stage sounds a warning. Its
     * cycle starts with the calm.
     */
    public record Water(double low, double high, int calm, int hold, int warn) {
        public int period() { return calm + 2 * rise() + hold; }

        private int rise() { return (int) Math.round(low - high); }

        /** The water line's y on {@code frame}. */
        public double level(long frame) {
            long t = Math.floorMod(frame, period());
            if (t < calm) return low;
            t -= calm;
            if (t < rise()) return low - t;
            t -= rise();
            if (t < hold) return high;
            t -= hold;
            return high + t;
        }

        /** True on the frame the warning sounds. */
        public boolean warns(long frame) { return Math.floorMod(frame, period()) == calm - warn; }

        /** True while the water is up or on its way. */
        public boolean rising(long frame) { return Math.floorMod(frame, period()) >= calm - warn; }
    }

    public final double left;
    private final double[] surface;
    private final double[] bottom;
    public final List<Platform> platforms;
    public final List<Bumper> bumpers;
    /** The stage's water, or null. */
    public final Water water;
    public final double blastLeft;
    public final double blastRight;
    public final double blastTop;
    public final double blastBottom;
    public final double[] spawnX;

    /**
     * @param left    world x of the island's first column
     * @param surface floor y of each island column
     * @param bottom  underside y of each island column
     */
    public Arena(double left, double[] surface, double[] bottom, List<Platform> platforms, double blastLeft,
            double blastRight, double blastTop, double blastBottom, double[] spawnX) {
        this(left, surface, bottom, platforms, List.of(), null, blastLeft, blastRight, blastTop, blastBottom, spawnX);
    }

    public Arena(double left, double[] surface, double[] bottom, List<Platform> platforms, List<Bumper> bumpers, Water water,
            double blastLeft, double blastRight, double blastTop, double blastBottom, double[] spawnX) {
        this.left = left;
        this.surface = surface.clone();
        this.bottom = bottom.clone();
        this.platforms = List.copyOf(platforms);
        this.bumpers = List.copyOf(bumpers);
        this.water = water;
        Oscillation osc = new Oscillation();
        for (Platform p : this.platforms) p.osc = osc;
        this.blastLeft = blastLeft;
        this.blastRight = blastRight;
        this.blastTop = blastTop;
        this.blastBottom = blastBottom;
        this.spawnX = spawnX.clone();
    }

    /** A flat test island {@code width} wide centred on 0, with Battlefield-like platforms. */
    public static Arena flat(double width, boolean platforms) {
        List<Platform> list = platforms
                ? List.of(new Platform(-100, -40, -52, 0, 0, 0, 0), new Platform(40, 100, -52, 0, 0, 0, 0),
                        new Platform(-30, 30, -100, 0, 0, 0, 0))
                : List.of();
        return flat(width, list, List.of(), null);
    }

    /** A flat test island {@code width} wide centred on 0 with the given platforms, bumpers and water. */
    public static Arena flat(double width, List<Platform> platforms, List<Bumper> bumpers, Water water) {
        int w = (int) width;
        double[] s = new double[w];
        double[] b = new double[w];
        for (int i = 0; i < w; i++) {
            double u = (i + 0.5) / w;
            s[i] = 0;
            b[i] = 20 + 50 * Math.sqrt(Math.max(0, 1 - Math.pow(2 * u - 1, 2)));
        }
        return new Arena(-w / 2.0, s, b, platforms, bumpers, water, -w / 2.0 - 190, w / 2.0 + 190, -300, 190,
                new double[] {-w * 0.3, w * 0.3, -w * 0.12, w * 0.12});
    }

    /**
     * A copy for one match: the platforms' sag and bounce state start clear and the shared
     * oscillators start at their loaded values. With {@code hazards} off the bumpers, the
     * water and the bouncing are left out; the platforms still move.
     */
    public Arena fresh(boolean hazards) {
        List<Platform> ps = new java.util.ArrayList<>();
        for (Platform p : platforms) ps.add(p.copy(hazards));
        return new Arena(left, surface, bottom, ps, hazards ? bumpers : List.of(), hazards ? water : null, blastLeft,
                blastRight, blastTop, blastBottom, spawnX);
    }

    /**
     * The highest point the platforms and bumpers reach (most negative y), so the camera can
     * keep them in view.
     */
    public double reachTop() {
        double top = 0;
        for (Platform p : platforms) {
            double reach = 0;
            if (p.motion() instanceof Motion.Circle c) reach = c.radius();
            else if (p.motion() instanceof Motion.Swing s && s.vertical()) reach = s.half();
            else if (p.motion() instanceof Motion.Sine s) reach = Math.abs(s.ay());
            top = Math.min(top, p.y() - reach - 12);
        }
        for (Bumper b : bumpers) top = Math.min(top, b.y() - b.orbit() - 16);
        return top;
    }

    /** True when the stage has anything the hazards switch turns off. */
    public boolean hasHazards() {
        if (!bumpers.isEmpty() || water != null) return true;
        for (Platform p : platforms) if (p.bounce() != null) return true;
        return false;
    }

    public double right() { return left + surface.length; }

    public double width() { return surface.length; }

    public boolean over(double x) { return x >= left && x < right(); }

    private int column(double x) { return (int) Math.max(0, Math.min(surface.length - 1, Math.floor(x - left))); }

    /** Floor y at x (clamped to the island's ends). */
    public double surfaceAt(double x) { return surface[column(x)]; }

    /** Underside y at x (clamped). */
    public double bottomAt(double x) { return bottom[column(x)]; }

    public double ledgeY(int side) { return side < 0 ? surface[0] : surface[surface.length - 1]; }

    public double ledgeX(int side) { return side < 0 ? left : right(); }

    /** Average floor height, for cameras and spawning. */
    public double floorLevel() {
        double sum = 0;
        for (double v : surface) sum += v;
        return sum / surface.length;
    }

    public double copySurface(int i) { return surface[i]; }

    public double copyBottom(int i) { return bottom[i]; }
}
