package com.openggf.game.specialstage.look;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.IntStream;

import static com.openggf.platform.gl.GL.*;

/**
 * A 3D display, and the order of its picture, which is the same in every game: the ROM's own colours, sky and sprites, and
 * the ground as a camera sees it that never stops between two of the ROM's pictures.
 *
 * <p>The ground can have fewer lines than the screen: as many as the ROM gave it or twice as many, in hard dots, or as many
 * as a slow device has time for. The sky, the sprites and the counters always have all of the screen's.</p>
 */
public abstract class PlainStage<F extends LookFrame> extends LookKit.Keeper implements StageLook<F> {
    private final boolean solid, halfpipe;
    private final int above;
    protected final LookKit.Screen screen = keep(new LookKit.Screen());
    private final LookKit.Canvas picture;
    private final List<LookKit.Program> covers = new ArrayList<>();
    private final List<Painting> paintings = new ArrayList<>();
    protected LookKit.Sprites sprites;
    private LookKit.Program layer, paint;

    /**
     * @param solid    whether parts of the ground hide others
     * @param halfpipe as for {@link LookKit.Sprites}
     * @param above    how many of the 224 lines are higher up than anything of the ground
     */
    protected PlainStage(boolean solid, boolean halfpipe, int above) {
        this.solid = solid;
        this.halfpipe = halfpipe;
        this.above = above;
        picture = keep(new LookKit.Canvas(solid));
    }

    /** Make what else the picture needs, and keep it. */
    protected abstract void furnish(LookArt art) throws IOException;

    /** Get what changes ready, after the {@link Painting}s and before anything reaches the screen. */
    protected void prepare(F frame) { }

    /** Everything behind the ground. */
    protected abstract void backdrop(F frame, LookTarget target);

    /**
     * The ground alone. Where it is see-through its colours are multiplied already.
     *
     * @param smooth for edges that are one pixel soft. Otherwise every pixel is exactly one of the colours
     */
    protected abstract void ground(F frame, LookTarget target, boolean smooth);

    /** Everything in front of the ground, for {@link #sprites}. */
    protected abstract void front(F frame, LookTarget target);

    /**
     * Whether hard dots keep to their own colours even when their edges fall between two pixels of the screen. Otherwise
     * such a pixel gets some of both, and all dots look equally wide.
     */
    protected boolean exact() {
        return false;
    }

    /** Draws once with whatever isn't a {@link #cover}, like {@link StageLook#rehearse}. */
    protected void warmUp() { }

    @Override public final void open(LookArt art) throws IOException {
        sprites = keep(new LookKit.Sprites(halfpipe));
        layer = cover("common/layer.frag");
        paint = cover("common/paint.frag");
        furnish(art);
    }

    /** A shader for all of the picture. */
    protected final LookKit.Program cover(String fragment) throws IOException {
        LookKit.Program program = keep(new LookKit.Program("common/fullscreen.vert", fragment));
        covers.add(program);
        return program;
    }

    @Override public final void rehearse() {
        // The colours are not known yet. The first picture paints all this once more.
        for (Painting each : paintings) each.paint();
        picture.begin(16, 16);
        warmUp();
        glDisable(GL_DEPTH_TEST);
        picture.resume();
        glActiveTexture(GL_TEXTURE0);
        glBindTexture(GL_TEXTURE_2D, sprites.palette());
        for (boolean over : new boolean[] {false, true}) {
            if (over) over();
            for (LookKit.Program each : covers) {
                each.use();
                screen.draw();
            }
        }
        sprites.rehearse();
        for (Painting each : paintings) each.forget();
        picture.close();
    }

    @Override public final void draw(F frame, LookTarget target) {
        sprites.begin(frame, target);
        for (Painting each : paintings) each.update(frame);
        prepare(frame);
        boolean smooth = target.trackLines == 0;
        LookTarget scene = target.scene();
        int lines = smooth ? scene.height : target.trackLines, drawn = 0;
        // A phone would have to put the screen aside to draw this in the middle of it, so it comes first.
        if (solid || !smooth || lines < target.height) {
            // A hard dot is one pixel here.
            int columns = smooth ? scene.width : Math.round(target.logicalWidth / target.pixelAspect * lines / 224);
            picture.begin(columns, lines, solid && smooth ? LookKit.samples(target.height < LookKit.FINE) : 1);
            glClearColor(0, 0, 0, 0);
            glClear(solid ? GL_COLOR_BUFFER_BIT | GL_DEPTH_BUFFER_BIT : GL_COLOR_BUFFER_BIT);
            lower(0, 0, columns, lines);
            ground(frame, target, smooth);
            glDisable(GL_SCISSOR_TEST);
            glDisable(GL_DEPTH_TEST);
            drawn = picture.finish();
        }
        LookKit.begin(target);
        backdrop(frame, target);
        over();
        lower(target.x, target.y, target.width, target.height);
        if (drawn == 0) {
            ground(frame, target, true);
        } else {
            layer.use().texture("uPicture", 0, drawn).set("uSmooth", smooth ? 1f : 0f);
            LookKit.filter(smooth || !exact() ? GL_LINEAR : GL_NEAREST, GL_CLAMP_TO_EDGE);
            if (halfpipe) layer.fade(frame);
            screen.draw();
        }
        glDisable(GL_SCISSOR_TEST);
        front(frame, target);
        sprites.flush();
    }

    /** From now on draw only where the ground can be. */
    private void lower(int x, int y, int width, int height) {
        if (above == 0) return;
        glEnable(GL_SCISSOR_TEST);
        glScissor(x, y, width, (height * (224 - above) + 223) / 224);
    }

    /** Lay what follows over what is there already. */
    private static void over() {
        glEnable(GL_BLEND);
        glBlendEquation(GL_FUNC_ADD);
        glBlendFunc(GL_ONE, GL_ONE_MINUS_SRC_ALPHA);
    }

    /** One of the ROM's pictures as a texture in the colours of the moment. It's painted again only when one of them changes. */
    protected final class Painting implements LookKit.Resource {
        /** How the texture is filtered. With mipmaps, they are made each time it has been painted. */
        private final int filter;
        private final int entries;
        private final LookImage image;
        private final boolean clear;
        private final int[] used;
        private final float[] colours;
        private final LookKit.Canvas canvas = new LookKit.Canvas(false);
        private int texture;
        private boolean changed;

        /** @param clear whether it can be seen through where the image has no colour */
        public Painting(LookImage image, boolean clear, int filter) {
            this.image = image;
            this.clear = clear;
            this.filter = filter;
            entries = LookKit.entries(image);
            boolean[] there = new boolean[256];
            for (byte each : image.pixels) there[each & 255] = true;
            used = IntStream.range(clear ? 1 : 0, 256).filter(i -> there[i]).toArray();
            colours = new float[used.length * 3];
            keep(this);
            paintings.add(this);
        }

        public int texture() {
            return texture;
        }

        /** Whether this picture's colours are not those of the last one. */
        public boolean changed() {
            return changed;
        }

        private void update(F frame) {
            float[] now = halfpipe ? frame.plainPalette : frame.palette;
            changed = texture == 0;
            for (int i = 0; i < colours.length; i++) {
                float colour = now[used[i / 3] * 3 + i % 3];
                changed |= colour != colours[i];
                colours[i] = colour;
            }
            if (changed) paint();
        }

        private void paint() {
            canvas.begin(image.width, image.height);
            paint.use().texture("uEntries", 0, entries).texture("uPalette", 1, sprites.palette()).set("uClear", clear ? 1 : 0);
            screen.draw();
            texture = canvas.finish();
            glActiveTexture(GL_TEXTURE0);
            glBindTexture(GL_TEXTURE_2D, texture);
            LookKit.filter(filter == GL_LINEAR_MIPMAP_LINEAR ? GL_LINEAR : filter, GL_REPEAT);
            if (filter == GL_LINEAR_MIPMAP_LINEAR) LookKit.mipmaps();
        }

        private void forget() {
            canvas.close();
            texture = 0;
        }

        @Override public void close() {
            forget();
            glDeleteTextures(entries);
        }
    }

    /** The ROM's stars, which repeat both ways. */
    protected final class Stars {
        private final Painting stars;
        private final LookKit.Program program = cover("common/backdrop.frag");

        /** @param hard whether every pixel of the screen shows just one of their dots */
        public Stars(LookArt art, boolean hard) throws IOException {
            stars = new Painting(art.sky(), false, hard ? GL_NEAREST : GL_LINEAR);
        }

        /** {@code x} and {@code y} are the ROM's scroll positions. */
        public void draw(F frame, LookTarget target, double x, double y) {
            program.use().texture("uStars", 0, stars.texture).set("uScroll", (float) x, (float) y)
                    .set("uWidth", target.logicalWidth).set("uAspect", target.pixelAspect);
            if (halfpipe) program.fade(frame);
            screen.draw();
        }
    }
}
