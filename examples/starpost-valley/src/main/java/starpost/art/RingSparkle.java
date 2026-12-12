package starpost.art;

import java.util.Arrays;

/**
 * A collected ring's sparkle: Map_Ring frames 4 to 7, six frames each, then gone. Both games run
 * the same script. Sonic 3 &amp; Knuckles: Obj_RingCollect falls into Obj_RingSparkle
 * (sonic3k.asm:35472-35481), which runs Ani_RingSparkle_Sparkle
 * (General/Sprites/Ring/Anim - Ring Sparkle.asm:3: delay 5, frames 4-7, then $FC to Obj_RingDelete).
 * Layout rings get the same timing: loc_EAC6 (sonic3k.asm:18548-18549) stores {@code #$604}, and
 * sub_E994 (sonic3k.asm:18395-18419) steps it every six frames up to frame 8. Sonic 1: Ring_Collect
 * and Ring_Sparkle (_incObj/25, 37 Rings.asm:148-164) run Ani_Ring (_anim/Rings.asm:5-9: delay 5,
 * frames 4-7, afRoutine).
 *
 * <p>Ages count executed frames from the collect frame, which shows frame 4 as the ROM's first
 * Animate_Sprite call does. {@link Pool} keeps a fixed number of sparkles for an owner that draws
 * many rings from one object; when full, the oldest gives way.
 */
public final class RingSparkle {
    /** Map_Ring's first sparkle frame. */
    public static final int FIRST_FRAME = 4;
    /** Ani_RingSparkle's delay 5: each frame shows for six frames. */
    public static final int FRAME_TICKS = 6;
    /** Four sparkle frames. */
    public static final int LENGTH = 4 * FRAME_TICKS;

    private RingSparkle() {}

    /** The Map_Ring frame for a sparkle this many frames after its collect, or -1 once it has gone. */
    public static int frame(int age) {
        return age < 0 || age >= LENGTH ? -1 : FIRST_FRAME + age / FRAME_TICKS;
    }

    /** Draws one sparkle at a world position with a Map_Ring frame. */
    @FunctionalInterface
    public interface Drawer { void draw(float x, float y, int frame); }

    /** A bounded set of sparkles in world positions; presentation only, never saved or rewound. */
    public static final class Pool {
        private final float[] x, y;
        private final int[] age;
        private int next;

        public Pool(int capacity) {
            x = new float[capacity]; y = new float[capacity]; age = new int[capacity];
            Arrays.fill(age, LENGTH);
        }

        /** Starts a sparkle where a ring was collected this frame. */
        public void add(float worldX, float worldY) {
            x[next] = worldX; y[next] = worldY; age[next] = 0;
            next = (next + 1) % age.length;
        }

        /** Advances every sparkle by one executed frame; call before this frame's collects. */
        public void step() {
            for (int i = 0; i < age.length; i++) if (age[i] < LENGTH) age[i]++;
        }

        public void draw(Drawer drawer) {
            for (int i = 0; i < age.length; i++) {
                int frame = frame(age[i]);
                if (frame >= 0) drawer.draw(x[i], y[i], frame);
            }
        }

        /** How many sparkles are showing. */
        public int live() {
            int live = 0;
            for (int a : age) if (a < LENGTH) live++;
            return live;
        }

        public void clear() { Arrays.fill(age, LENGTH); }
    }
}
