package sonicbros.sim;

/**
 * Sonic 3 &amp; Knuckles' shared oscillators, frame by frame from the start of a match (one per arena):
 * {@code OscillateNumInit} loads {@code Osc_Data} (sonic3k.asm), and {@code OscillateNumDo} steps
 * each of the sixteen values toward its limit and back with the speeds in {@code Osc_Data2}.
 * Zone objects such as {@code Obj_FloatingPlatform} and {@code Obj_LBZMovingPlatform} read the high
 * byte of an entry ({@code Oscillating_table+$0A} and {@code +$1E}) as their offset, so platforms in
 * this mod move on the same eased paths as in the game. Values are worked out once per frame
 * and kept, so any frame can be asked for in any order.
 */
public final class Oscillation {
    /** Osc_Data: the direction bitfield, then a value and a speed per oscillator. */
    private final int[] value = {
        0x80, 0x80, 0x80, 0x80, 0x80, 0x80, 0x80, 0x80, 0x80, 0x3848, 0x2080, 0x3080, 0x5080, 0x7080, 0x80, 0x4000};
    private final int[] speed = {0, 0, 0, 0, 0, 0, 0, 0, 0, 0xEE, 0xB4, 0x10E, 0x1C2, 0x276, 0, 0xFE};
    /** Osc_Data2: per oscillator, the step added to its speed and the limit its high byte turns at. */
    private final int[] step = {2, 2, 2, 2, 4, 8, 8, 4, 2, 2, 2, 3, 5, 7, 2, 2};
    private final int[] limit = {0x10, 0x18, 0x20, 0x30, 0x20, 8, 0x40, 0x40, 0x38, 0x38, 0x20, 0x30, 0x50, 0x70, 0x40, 0x40};
    private int directions = 0b0000000001111101;
    private short[][] high = new short[16][0];
    private int frames;

    /**
     * The byte at {@code Oscillating_table + offset} on {@code frame} (frame 0 is the table as
     * loaded). {@code offset} is the ROM's: 2 + 4 * oscillator for the value's high byte.
     */
    public int at(int offset, long frame) {
        int index = (offset - 2) / 4;
        if (index < 0 || index > 15 || (offset - 2) % 4 != 0) throw new IllegalArgumentException("offset " + offset);
        int f = (int) Math.max(0, frame);
        while (frames <= f) step();
        return high[index][f];
    }

    private void step() {
        if (frames == high[0].length) {
            int size = Math.max(1024, frames * 2);
            for (int i = 0; i < 16; i++) high[i] = java.util.Arrays.copyOf(high[i], size);
        }
        // Record this frame, then run OscillateNumDo for the next. Oscillator i uses direction bit 15 - i.
        for (int i = 0; i < 16; i++) high[i][frames] = (short) ((value[i] >> 8) & 0xFF);
        for (int i = 0; i < 16; i++) {
            int bit = 15 - i;
            if ((directions & (1 << bit)) == 0) {
                speed[i] = (short) (speed[i] + step[i]);
                value[i] = (value[i] + speed[i]) & 0xFFFF;
                if (limit[i] <= ((value[i] >> 8) & 0xFF)) directions |= 1 << bit;
            } else {
                speed[i] = (short) (speed[i] - step[i]);
                value[i] = (value[i] + speed[i]) & 0xFFFF;
                if (limit[i] > ((value[i] >> 8) & 0xFF)) directions &= ~(1 << bit);
            }
        }
        frames++;
    }
}
