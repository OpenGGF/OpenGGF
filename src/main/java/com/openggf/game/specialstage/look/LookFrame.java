package com.openggf.game.specialstage.look;

import com.openggf.graphics.GraphicsManager;
import com.openggf.graphics.PaletteFadePresentation;
import com.openggf.graphics.PaletteUploadPresentation;
import com.openggf.level.Palette;

/** A display's colours, sampled when the queued draw reaches the screen. */
public abstract class LookFrame {
    public static final int PALETTE_COLOURS = 256;
    /** Seconds of stage time shown so far. Stops when the game stops. */
    public double time;

    /**
     * The colours on screen now, as RGB triples 0..1 with the ROM's fades and cycling applied. The
     * first 64 are the ROM's four lines. Later lines belong to characters from other games.
     */
    public final float[] palette = new float[PALETTE_COLOURS * 3];
    /** The same 64 ROM colours without any fade, for a look that fades its finished picture. */
    public final float[] plainPalette = new float[64 * 3];
    /** The ROM fade to apply to a look's own colours. {@link LookKit.Program#fade} does it on the GPU. */
    public Fade fade = Fade.NONE;
    /** How far that fade has gone: 0 at its start, 1 at its end. */
    public float fadeProgress;

    /**
     * The console fades one colour channel at a time, so black goes cold and white goes warm first. The cartridges come back
     * from white with all three at once. Sonic CD does that in turn as well.
     */
    public enum Fade { NONE, FROM_BLACK, TO_BLACK, FROM_WHITE, TO_WHITE, FROM_WHITE_IN_TURN }

    final void colours(GraphicsManager graphics, int[] paletteLines, int paletteLineCount, Palette[] plain) {
        for (int line = 0; line < paletteLineCount; line++) {
            int[] argb = PaletteUploadPresentation.copyDisplayedPaletteArgb(graphics, paletteLines[line]);
            if (argb == null) continue;
            for (int i = 0; i < 16; i++) {
                int to = (line * 16 + i) * 3;
                palette[to] = (argb[i] >> 16 & 255) / 255f;
                palette[to + 1] = (argb[i] >> 8 & 255) / 255f;
                palette[to + 2] = (argb[i] & 255) / 255f;
            }
        }
        for (int line = 0; line < 4; line++) {
            for (int i = 0; i < 16; i++) {
                Palette.Color colour = plain[line].getColor(i);
                int to = (line * 16 + i) * 3;
                plainPalette[to] = (colour.r & 255) / 255f;
                plainPalette[to + 1] = (colour.g & 255) / 255f;
                plainPalette[to + 2] = (colour.b & 255) / 255f;
            }
        }
        PaletteFadePresentation transition = PaletteUploadPresentation.displayedFade(graphics);
        fade = !transition.isActive() ? Fade.NONE : Fade.valueOf(transition.mode().name());
        fadeProgress = Math.min(1, transition.steps() / (float) PaletteFadePresentation.COLOR_STEPS);
    }
}
