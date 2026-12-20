package typinghog.hub;

import com.openggf.mods.scene.SceneCanvas;
import typinghog.core.KeyLayout;
import typinghog.hub.model.Profile;

/**
 * Tails' on-screen keyboard: a Sonic-blue guide with gold-rimmed caps, drawn in the player's
 * {@link KeyLayout} (the caps an AZERTY player sees on their own keys). It lights the next key
 * (and Shift when the next character needs it), flashes keys as they are pressed, and can tint
 * every cap by the player's lifetime accuracy on it (the per-key heatmap, which keys on the
 * character, so it stays right across layouts). It is a guide only: typing reads the operating
 * system's characters, so any layout types correctly.
 */
final class Keyboard {
    /** Widest drawn row, in keys (the number row). */
    static final int KEYS_WIDE = 13;
    private static final int NONE = -1;

    private int flashAt = NONE;
    private boolean flashSpace;
    private boolean flashOk;
    private long flashTick = -100;

    /** Lights the key that types {@code codePoint} in {@code layout} for a moment: white when right, red when wrong. */
    void flash(KeyLayout layout, int codePoint, boolean ok, long tick) {
        if (codePoint < 0) return;
        flashSpace = codePoint == ' ';
        flashAt = flashSpace ? NONE : keyOf(layout, codePoint);
        flashOk = ok;
        flashTick = tick;
    }

    static int width(int key) { return KEYS_WIDE * (key + 2) + key; }

    static int height(int keyH) { return 5 * (keyH + 2); }

    /** The {@code row << 8 | col} key that types {@code cp} with or without Shift, or -1. */
    private static int keyOf(KeyLayout layout, int cp) {
        int at = layout.find(cp);
        if (at < 0 && Character.isLetter(cp)) at = layout.find(Character.toLowerCase(cp));
        return at < 0 ? NONE : KeyLayout.row(at) << 8 | KeyLayout.column(at);
    }

    /**
     * Draws the keyboard with its top-left at {@code x, y}. {@code next} is the next character
     * to type (or -1); {@code heat}, when not null, tints caps by lifetime accuracy.
     */
    void draw(SceneCanvas c, HubFont font, KeyLayout layout, int x, int y, int key, int keyH, int next, Profile heat,
              long ticks) {
        int pitch = key + 2;
        int found = next < 0 || next == ' ' ? -1 : layout.find(next);
        if (found < 0 && next > 0 && Character.isLetter(next)) found = layout.find(Character.toLowerCase(next));
        int target = found < 0 ? NONE : KeyLayout.row(found) << 8 | KeyLayout.column(found);
        boolean shift = found >= 0 && KeyLayout.shift(found);
        Gfx.panel(c, x - 6, y - 5, width(key) + 12, height(keyH) + 8, 0xE0182040, 0xFF4068C8);
        int[] offsets = {0, pitch / 2, pitch * 3 / 4, pitch * 5 / 4};
        for (int row = 0; row < KeyLayout.ROWS; row++) {
            row(c, font, layout, row, x + offsets[row], y + row * (keyH + 2), key, keyH, target, heat, ticks);
        }
        int r3 = x + offsets[3];
        int rowY = y + 3 * (keyH + 2);
        cap(c, font, "SH", x - 2, rowY, r3 - x - 2, keyH, shift, false, ticks);
        int r3end = r3 + KeyLayout.columns(3) * pitch;
        cap(c, font, "SH", r3end, rowY, x + width(key) - r3end, keyH, shift, false, ticks);
        int spaceX = x + pitch * 3, spaceW = pitch * 6;
        boolean spaceFlash = flashSpace && ticks - flashTick < 8;
        cap(c, font, "", spaceX, y + 4 * (keyH + 2), spaceW - 2, keyH, next == ' ', spaceFlash, ticks);
    }

    private void row(SceneCanvas c, HubFont font, KeyLayout layout, int row, int x, int y, int key, int keyH,
                     int target, Profile heat, long ticks) {
        for (int col = 0; col < KeyLayout.columns(row); col++) {
            if (!layout.drawn(row, col)) continue;
            int kx = x + col * (key + 2);
            int id = row << 8 | col;
            boolean flashing = id == flashAt && ticks - flashTick < 8;
            String label = layout.label(row, col);
            int heatColour = -1;
            if (heat != null) {
                // The heatmap is kept per character: the one this cap is labelled with.
                int ch = label.isEmpty() ? 0 : Character.toLowerCase(label.codePointAt(0));
                double acc = ch > 0 && ch <= Character.MAX_VALUE ? heat.keyAccuracy((char) ch) : -1;
                heatColour = acc < 0 ? 0xFF404858 : heatColour(acc);
            }
            capColoured(c, font, label, kx, y, key, keyH, id == target, flashing, heatColour, ticks);
        }
    }

    private void cap(SceneCanvas c, HubFont font, String label, int x, int y, int w, int h, boolean lit,
                     boolean flashing, long ticks) {
        capColoured(c, font, label, x, y, w, h, lit, flashing, -1, ticks);
    }

    private void capColoured(SceneCanvas c, HubFont font, String label, int x, int y, int w, int h, boolean lit,
                             boolean flashing, int heatColour, long ticks) {
        int top, bottom, text = 0xFFFFFFFF;
        if (flashing) {
            top = flashOk ? 0xFFFFFFFF : 0xFFFF6050;
            bottom = flashOk ? 0xFFB0C8FF : 0xFFA02020;
            text = flashOk ? 0xFF1838A0 : 0xFFFFFFFF;
        } else if (lit) {
            float pulse = 0.5f + 0.5f * (float) Math.sin(ticks * 0.25);
            top = Gfx.mix(0xFFFFE070, 0xFFFFFFFF, pulse * 0.5f);
            bottom = 0xFFE09000;
            text = 0xFF402000;
        } else if (heatColour != -1) {
            top = Gfx.mix(heatColour, 0xFFFFFFFF, 0.2f);
            bottom = Gfx.mix(heatColour, 0xFF000000, 0.35f);
        } else {
            top = 0xFF4C84F0;
            bottom = 0xFF2448B0;
        }
        c.fill(x, y + h - 2, w, 2, 0xFF0C1438);
        Gfx.gradient(c, x, y, w, h - 2, top, bottom);
        c.fill(x, y, w, 1, Gfx.mix(top, 0xFFFFFFFF, 0.4f));
        if (lit && !flashing) Gfx.outline(c, x - 1, y - 1, w + 2, h + 1, Gfx.GOLD);
        if (!label.isEmpty()) font.cap(c, label, x, y, w, h - 2, text);
    }

    /** Red below 80% accuracy, through yellow at 90%, to green from 98%. */
    static int heatColour(double accuracy) {
        if (accuracy >= 0.98) return 0xFF30B048;
        if (accuracy >= 0.90) return Gfx.mix(0xFFE8C020, 0xFF30B048, (float) ((accuracy - 0.90) / 0.08));
        if (accuracy >= 0.80) return Gfx.mix(0xFFE03020, 0xFFE8C020, (float) ((accuracy - 0.80) / 0.10));
        return 0xFFC02018;
    }
}
