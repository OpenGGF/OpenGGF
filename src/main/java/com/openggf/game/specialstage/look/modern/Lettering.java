package com.openggf.game.specialstage.look.modern;

import com.openggf.game.specialstage.look.LookFrame;
import com.openggf.game.specialstage.look.LookKit;
import com.openggf.game.specialstage.look.LookTarget;

import java.io.IOException;

import static com.openggf.platform.gl.GL.*;

/** Sharp shapes laid on the finished picture, first the outlines and then the ink. */
public abstract class Lettering implements AutoCloseable {
    protected static final int WRITING = 0, FLAG = 1, WINGS = 2, HAND = 3;
    protected static final double TALL = Drawings.TALL, WIDE = Drawings.WIDE;
    protected static final double[] WHITE = {1, 1, 1}, GREY = {0.72, 0.76, 0.86};

    private final Drawings drawings;
    private final LookKit.Program program;
    private final Copies copies;
    protected final Floats list = new Floats();

    protected Lettering(ModernScene scene) throws IOException {
        drawings = new Drawings();
        program = new LookKit.Program("modern/sign.vert", "modern/sign.frag");
        copies = new Copies(new int[0], new float[0], new int[] {4, 4, 4, 4, 4, 4}, 96);
        scene.rehearse(false, () -> {
            program.use().texture("uDrawings", 0, drawings.sheet);
            copies.rehearse(GL_TRIANGLE_STRIP);
        });
    }

    protected static boolean has(String name) { return Drawings.has(name); }

    protected void print(LookFrame frame, LookTarget target) {
        if (list.count == 0) return;
        glEnable(GL_BLEND);
        glBlendFuncSeparate(GL_ONE, GL_ONE_MINUS_SRC_ALPHA, GL_ZERO, GL_ONE);
        program.use().texture("uDrawings", 0, drawings.sheet).fade(frame)
                .set("uScale", 2 / target.logicalWidth, 2 / 224f).set("uTime", (float) frame.time);
        copies.of(list);
        for (int ink = 1; ink >= 0; ink--) {
            // First every dark outline, so that none lies on the letter beside it.
            program.set("uInk", ink);
            copies.draw(GL_TRIANGLE_STRIP);
        }
        glDisable(GL_BLEND);
    }

    private void put(Drawings.Cell cell, int kind, double x, double y, double wide, double high, double[] paint, double outline, double[] shade, double own) {
        double cx = cell.left() + cell.width() / 2, cy = cell.top() + cell.height() / 2;
        list.add(x + cx * wide, y + cy * high, kind, 1, cell.width() / 2 * wide, 0, 0, cell.height() / 2 * high)
                .add(cell.u(), cell.v(), cell.uWide(), cell.vHigh(), cell.left(), cell.top(), cell.width(), cell.height())
                .add(paint[0], paint[1], paint[2], outline, shade[0], shade[1], shade[2], own);
    }

    /** One capital or figure around its middle, {@code size} times as large as it was drawn. */
    protected void letter(char c, double x, double y, double size, double[] colour, double outline) {
        Drawings.Cell cell = drawings.letter(c, false);
        if (cell != null) put(cell, WRITING, x - cell.advance() / 2 * size, y - Drawings.TALL / 2 * size, size, size, colour, outline, shaded(colour), Drawings.TALL);
    }

    protected double width(String word, boolean small, double size, double gap) {
        double width = -gap;
        for (int i = 0; i < word.length(); i++) {
            Drawings.Cell cell = drawings.letter(word.charAt(i), small);
            width += (cell == null ? 5 : cell.advance() * size) + gap;
        }
        return width;
    }

    /** A word around its middle, every letter as wide as it is. */
    protected void word(String word, double x, double y, boolean small, double wide, double high, double gap, double[] colour, double outline) {
        double at = x - width(word, small, wide, gap) / 2, tall = small ? 7 : Drawings.TALL;
        for (int i = 0; i < word.length(); i++) {
            Drawings.Cell cell = drawings.letter(word.charAt(i), small);
            if (cell != null) put(cell, WRITING, at, y - tall / 2 * high, wide, high, colour, outline, shaded(colour), tall);
            at += (cell == null ? 5 : cell.advance() * wide) + gap;
        }
    }

    /** White grows cooler towards the bottom, and a colour deeper. */
    private static double[] shaded(double[] colour) {
        double grey = Math.min(colour[0], Math.min(colour[1], colour[2]));
        return grey > 0.8 ? GREY : new double[] {colour[0] * 0.86, colour[1] * 0.70, colour[2] * 0.72 + 0.02};
    }

    protected void border(double x, double y, double wide, double high, double[] colour, double outline) {
        put(drawings.frame, WRITING, x, y, wide, high, colour, outline, shaded(colour), 26);
    }

    protected void wing(double x, double y, double wide, double high, double[] colour, double outline, double[] shade) {
        put(drawings.wing, WINGS, x, y, wide, high, colour, outline, shade, 0);
    }

    protected void hand(double x, double y, double wide, double high, double[] colour, double outline, double[] shade) {
        put(drawings.hand, HAND, x, y, wide, high, colour, outline, shade, 0);
    }

    @Override public void close() {
        drawings.close();
        program.close();
        copies.close();
    }
}
