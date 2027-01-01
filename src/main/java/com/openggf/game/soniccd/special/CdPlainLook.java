package com.openggf.game.soniccd.special;

import com.openggf.game.specialstage.look.LookArt;
import com.openggf.game.specialstage.look.LookImage;
import com.openggf.game.specialstage.look.LookKit;
import com.openggf.game.specialstage.look.LookTarget;
import com.openggf.game.specialstage.look.StageLook;

import java.nio.FloatBuffer;
import java.util.Arrays;
import java.util.Queue;

import static com.openggf.game.soniccd.special.CdSpecialStageCamera.*;
import static com.openggf.game.soniccd.special.CdStampFloor.*;
import static com.openggf.platform.gl.GL.*;

/** The CD program's colours and drawings on one flat, continuously moving map. */
final class CdPlainLook implements StageLook<CdLookFrame> {
    private static final int GL_RG32F = 0x8230, GL_RG = 0x8227, GL_RGBA16F = 0x881A;
    private static final String VERTEX = "common/fullscreen.vert";
    private static final int CORNERS = MAP_STAMPS + 1;
    private final CdLookMap map;
    private final boolean fixed;
    private LookKit.Screen screen;
    private LookKit.Sprites sprites;
    private LookKit.Program paint, reduce, sky, floor, layer;
    private final LookKit.Canvas scenery = new LookKit.Canvas(false), colours = new LookKit.Canvas(false),
            distant = new LookKit.Canvas(false), dots = new LookKit.Canvas(false);
    private final FloatBuffer scroll = LookKit.floats(256), corners = LookKit.floats(CORNERS * CORNERS * 4);
    private final float[] palette = new float[64 * 3];
    private final int[] slot = new int[1 << 14]; // the low two bits are unused for 32-dot stamps
    private int backdrop, stamps, offsets, grid, atlasRows, background, near, far;
    private CdLookMap.Cells placed;

    CdPlainLook(CdLookMap map, boolean fixed) {
        this.map = map;
        this.fixed = fixed;
    }

    @Override public void open(LookArt art, Queue<Step> steps) {
        // Give the driver the sprite and floor programs first. It can
        // finish compiling while the atlas is being built.
        steps.add(() -> sprites = new LookKit.Sprites(false));
        steps.addAll(LookKit.Program.inSteps(VERTEX, "cd/floor.frag", p -> floor = p));
        steps.addAll(LookKit.Program.inSteps(VERTEX, "cd/sky.frag", p -> sky = p));
        steps.addAll(LookKit.Program.inSteps(VERTEX, "cd/paint.frag", p -> paint = p));
        steps.addAll(LookKit.Program.inSteps(VERTEX, "cd/reduce.frag", p -> reduce = p));
        steps.addAll(LookKit.Program.inSteps(VERTEX, "plain/layer.frag", p -> layer = p));
        steps.add(() -> {
            screen = new LookKit.Screen();
            backdrop = LookKit.entries(art.sky());
            offsets = dataTexture(GL_RG32F, GL_RG, 128, 1);
            grid = dataTexture(GL_RGBA16F, GL_RGBA, CORNERS, CORNERS);
        });
        steps.add(() -> pack(steps));
    }

    private static int dataTexture(int format, int channels, int width, int height) {
        int id = glGenTextures();
        glActiveTexture(GL_TEXTURE0);
        glBindTexture(GL_TEXTURE_2D, id);
        glTexImage2D(GL_TEXTURE_2D, 0, format, width, height, 0, channels, GL_FLOAT, (FloatBuffer) null);
        LookKit.filter(GL_NEAREST, GL_CLAMP_TO_EDGE);
        return id;
    }

    /** One drawing per distinct, oriented stamp. Slot zero is transparent outside the map. */
    private void pack(Queue<Step> steps) {
        int[] entries = new int[1 + 512 * 8], count = {1};
        map.stamps(raw -> {
            if (slot[raw >> 2] != 0 || (raw & 0x7fc) == 0) return;
            slot[raw >> 2] = count[0];
            entries[count[0]++] = raw;
        });
        atlasRows = (count[0] + 15) / 16;
        int width = 16 * STAMP_EDGE;
        byte[] pixels = new byte[width * STAMP_EDGE * atlasRows];
        for (int row = 0; row < atlasRows; row++) {
            int first = row * 16;
            steps.add(() -> {
                for (int s = first; s < first + 16; s++) {
                    int at = first * STAMP_EDGE * STAMP_EDGE + (s - first) * STAMP_EDGE;
                    for (int y = 0; y < STAMP_EDGE; y++) for (int x = 0; x < STAMP_EDGE; x++) {
                        int c = map.dot(entries[s], x, y);
                        if (c != 0) pixels[at + y * width + x] = (byte) (16 + c);
                    }
                }
            });
        }
        steps.add(() -> stamps = LookKit.entries(new LookImage(0, width, atlasRows * STAMP_EDGE, 0, 0, pixels)));
        var initial = map.at(0, 0);
        for (int row = 0; row < MAP_STAMPS; row += 16) {
            int top = row;
            steps.add(() -> {
                for (int y = top; y < top + 16; y++) for (int x = 0; x < MAP_STAMPS; x++) put(initial, x, y);
            });
        }
        steps.add(() -> arrange(initial));
    }

    /** Each stamp meets four corners. Write its slot into a different
     * channel at each, so one lookup at a join finds all four neighbours. */
    private void put(CdLookMap.Cells cells, int x, int y) {
        int id = slot[cells.entry(x, y) >> 2];
        int i = (y * CORNERS + x) * 4;
        corners.put(i + 3, id).put(i + 4 + 2, id);
        corners.put(i + CORNERS * 4 + 1, id).put(i + (CORNERS + 1) * 4, id);
    }

    private void arrange(CdLookMap.Cells cells) {
        cells.changesSince(placed, i -> put(cells, i % MAP_STAMPS, i / MAP_STAMPS));
        glBindTexture(GL_TEXTURE_2D, grid);
        glTexSubImage2D(GL_TEXTURE_2D, 0, 0, 0, CORNERS, CORNERS, GL_RGBA, GL_FLOAT, corners);
        placed = cells;
    }

    /** Only a palette change repaints the artwork. A fan or hazard changes just the map. */
    private void prepare(CdLookFrame frame) {
        glActiveTexture(GL_TEXTURE0);
        glBindTexture(GL_TEXTURE_2D, offsets);
        glTexSubImage2D(GL_TEXTURE_2D, 0, 0, 0, 128, 1, GL_RG, GL_FLOAT, scroll.clear().put(frame.scroll).flip());
        boolean moved = placed != frame.tick.cells();
        if (moved) arrange(frame.tick.cells());
        boolean repaint = near == 0 || !Arrays.equals(frame.palette, 48, 96, palette, 48, 96);
        if (background == 0 || !Arrays.equals(frame.palette, 0, palette.length, palette, 0, palette.length)) {
            scenery.begin(512, 352);
            paint.use().texture("uEntries", 0, backdrop).texture("uPalette", 1, sprites.palette()).set("uStamps", 0);
            screen.draw();
            background = scenery.finish();
            glActiveTexture(GL_TEXTURE0);
            glBindTexture(GL_TEXTURE_2D, background);
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, GL_REPEAT);
            System.arraycopy(frame.palette, 0, palette, 0, palette.length);
        }
        if (repaint) {
            colours.begin(16 * 48, atlasRows * 48);
            paint.use().texture("uEntries", 0, stamps).texture("uPalette", 1, sprites.palette()).set("uStamps", 1);
            screen.draw();
            near = mipmaps(colours);
        }
        if (moved || repaint) {
            // One texel per 8x8 square, then halve across cell boundaries all the way to one texel.
            distant.begin(MAP_PIXELS / 8, MAP_PIXELS / 8);
            reduce.use().texture("uGrid", 0, grid).texture("uAtlas", 1, near);
            screen.draw();
            far = mipmaps(distant);
        }
    }

    private static int mipmaps(LookKit.Canvas canvas) {
        int id = canvas.finish();
        glActiveTexture(GL_TEXTURE0);
        glBindTexture(GL_TEXTURE_2D, id);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_LINEAR_MIPMAP_LINEAR);
        glGenerateMipmap(GL_TEXTURE_2D);
        return id;
    }

    @Override public void draw(CdLookFrame frame, LookTarget target) {
        sprites.begin(frame, target);
        prepare(frame);
        var scene = target.scene();
        boolean full = target.trackLines == 0;
        int lines = full ? scene.height : target.trackLines;
        int reduced = 0;
        if (!full || lines < target.height) {
            int width = full ? scene.width : Math.round(target.logicalWidth * lines / 224);
            dots.begin(width, lines);
            drawFloor(frame, target);
            reduced = dots.finish();
        }
        LookKit.begin(target);
        sky.use().texture("uBackground", 0, background).texture("uScroll", 1, offsets)
                .set("uWidth", target.logicalWidth).set("uFixed", fixed ? 1 : 0);
        screen.draw();

        glEnable(GL_BLEND);
        glBlendEquation(GL_FUNC_ADD);
        glBlendFunc(GL_ONE, GL_ONE_MINUS_SRC_ALPHA);
        glEnable(GL_SCISSOR_TEST);
        glScissor(target.x, target.y, target.width, (target.height * IMAGE_HEIGHT + 223) / 224);
        if (reduced == 0) {
            drawFloor(frame, target);
        } else {
            layer.use().texture("uPicture", 0, reduced).set("uSmooth", full ? 1f : 0f);
            // Fractional window scales must not mix the palette dots again.
            LookKit.filter(full ? GL_LINEAR : GL_NEAREST, GL_CLAMP_TO_EDGE);
            screen.draw();
        }
        glDisable(GL_SCISSOR_TEST);

        float left = (target.logicalWidth - IMAGE_WIDTH) / 2;
        // The first mapping in the CD sprite table covers the later ones.
        for (int i = frame.actors.size() - 1; i >= 0; i--) add(frame.actors.get(i), left);
        for (var counter : frame.counters) add(counter, left);
        sprites.flush();
    }

    private void drawFloor(CdLookFrame frame, LookTarget target) {
        var eye = frame.eye.camera();
        floor.use().texture("uGrid", 0, grid).texture("uAtlas", 1, near).texture("uDistant", 2, far)
                .set("uOrigin", (float) eye.x(), (float) eye.y(), (float) eye.height())
                .set("uAngle", (float) eye.sin(), (float) eye.cos())
                .set("uCamera", FOCAL, HORIZON, BEHIND, (float) STEP)
                .set("uWidth", target.logicalWidth).set("uLines", target.trackLines);
        screen.draw();
    }

    private void add(CdLookFrame.Actor actor, float left) {
        sprites.add(actor.image(), left + (float) actor.x(), (float) actor.y(),
                (float) actor.scaleX(), (float) actor.scaleY(), 0, -1, 1, 1, 1, 1, 0, 0, 0, 0);
    }

    @Override public void close() {
        for (int id : new int[]{backdrop, stamps, offsets, grid}) glDeleteTextures(id);
        for (var canvas : new LookKit.Canvas[]{scenery, colours, distant, dots}) canvas.close();
        for (var program : new LookKit.Program[]{paint, reduce, sky, floor, layer}) program.close();
        sprites.close();
        screen.close();
    }
}
