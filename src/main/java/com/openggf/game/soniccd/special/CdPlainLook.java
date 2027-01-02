package com.openggf.game.soniccd.special;

import com.openggf.game.specialstage.look.LookArt;
import com.openggf.game.specialstage.look.LookImage;
import com.openggf.game.specialstage.look.LookKit;
import com.openggf.game.specialstage.look.LookTarget;
import com.openggf.game.specialstage.look.PlainStage;

import java.io.IOException;
import java.nio.FloatBuffer;

import static com.openggf.game.soniccd.special.CdSpecialStageCamera.*;
import static com.openggf.game.soniccd.special.CdStampFloor.*;
import static com.openggf.platform.gl.GL.*;

/** The CD program's colours and drawings on one flat, continuously moving map. */
final class CdPlainLook extends PlainStage<CdLookFrame> {
    private static final int GL_RG32F = 0x8230, GL_RG = 0x8227, GL_RGBA16F = 0x881A;
    private static final int CORNERS = MAP_STAMPS + 1;
    /** Mirrored dots around each stamp. Mipmaps filter right to the join without picking up another drawing. */
    private static final int GUTTER = 8, CELL = STAMP_EDGE + 2 * GUTTER, ACROSS = 16;
    private final CdLookMap map;
    private final boolean fixed;
    private LookKit.Program reduce, sky, floor;
    private final LookKit.Canvas distant = keep(new LookKit.Canvas(false));
    private final FloatBuffer scroll = LookKit.floats(256), corners = LookKit.floats(CORNERS * CORNERS * 4);
    private final int[] slot = new int[1 << 14]; // the low two bits are unused for 32-dot stamps
    private Painting planes, stamps;
    private int offsets, grid, far;
    private CdLookMap.Cells placed;

    CdPlainLook(CdLookMap map, boolean fixed) {
        super(false, false, HORIZON);
        this.map = map;
        this.fixed = fixed;
    }

    @Override protected void furnish(LookArt art) throws IOException {
        floor = cover("cd/floor.frag");
        sky = cover("cd/sky.frag");
        reduce = cover("cd/reduce.frag");
        planes = new Painting(backed(art.sky()), true, GL_LINEAR);
        offsets = dataTexture(GL_RG32F, GL_RG, 128, 1);
        grid = dataTexture(GL_RGBA16F, GL_RGBA, CORNERS, CORNERS);
        keep(() -> {
            glDeleteTextures(offsets);
            glDeleteTextures(grid);
        });
        pack();
    }

    private static int dataTexture(int format, int channels, int width, int height) {
        int id = glGenTextures();
        glActiveTexture(GL_TEXTURE0);
        glBindTexture(GL_TEXTURE_2D, id);
        glTexImage2D(GL_TEXTURE_2D, 0, format, width, height, 0, channels, GL_FLOAT, (FloatBuffer) null);
        LookKit.filter(GL_NEAREST, GL_CLAMP_TO_EDGE);
        return id;
    }

    /** The backdrop colour shows through plane B, which has the rows from 128 on. */
    private static LookImage backed(LookImage sky) {
        byte[] pixels = sky.pixels.clone();
        for (int i = 128 * sky.width; i < pixels.length; i++) if (pixels[i] == 0) pixels[i] = 32;
        return new LookImage(0, sky.width, sky.height, 0, 0, pixels);
    }

    /** One drawing per distinct, oriented stamp. Slot zero is transparent outside the map. */
    private void pack() {
        int[] entries = new int[1 + 512 * 8], count = {1};
        map.stamps(raw -> {
            if (slot[raw >> 2] != 0 || (raw & 0x7fc) == 0) return;
            slot[raw >> 2] = count[0];
            entries[count[0]++] = raw;
        });
        int width = ACROSS * CELL, height = (count[0] + ACROSS - 1) / ACROSS * CELL;
        byte[] pixels = new byte[width * height];
        for (int s = 1; s < count[0]; s++) {
            int at = s / ACROSS * width * CELL + s % ACROSS * CELL;
            for (int y = 0; y < CELL; y++) for (int x = 0; x < CELL; x++) {
                int c = map.dot(entries[s], mirrored(x), mirrored(y));
                if (c != 0) pixels[at + y * width + x] = (byte) (16 + c);
            }
        }
        stamps = new Painting(new LookImage(0, width, height, 0, 0, pixels), true, GL_LINEAR_MIPMAP_LINEAR);
        var initial = map.at(0, 0);
        for (int y = 0; y < MAP_STAMPS; y++) for (int x = 0; x < MAP_STAMPS; x++) put(initial, x, y);
        arrange(initial);
    }

    private static int mirrored(int place) {
        int dot = place - GUTTER;
        dot = Math.max(dot, -dot - 1);
        return Math.min(dot, 2 * STAMP_EDGE - 1 - dot);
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
        glActiveTexture(GL_TEXTURE0);
        glBindTexture(GL_TEXTURE_2D, grid);
        glTexSubImage2D(GL_TEXTURE_2D, 0, 0, 0, CORNERS, CORNERS, GL_RGBA, GL_FLOAT, corners);
        placed = cells;
    }

    /** Only a palette change repaints the artwork. A fan or hazard changes just the map. */
    @Override protected void prepare(CdLookFrame frame) {
        glActiveTexture(GL_TEXTURE0);
        glBindTexture(GL_TEXTURE_2D, offsets);
        glTexSubImage2D(GL_TEXTURE_2D, 0, 0, 0, 128, 1, GL_RG, GL_FLOAT, scroll.clear().put(frame.scroll).flip());
        boolean moved = placed != frame.tick.cells();
        if (moved) arrange(frame.tick.cells());
        if (moved || stamps.changed()) paintDistance();
    }

    /** One texel per 8x8 square, then halve across cell boundaries all the way to one texel. */
    private void paintDistance() {
        distant.begin(MAP_PIXELS / 8, MAP_PIXELS / 8);
        reduce.use().texture("uGrid", 0, grid).texture("uAtlas", 1, stamps.texture());
        screen.draw();
        far = distant.finish();
        glActiveTexture(GL_TEXTURE0);
        glBindTexture(GL_TEXTURE_2D, far);
        LookKit.mipmaps();
    }

    @Override protected void warmUp() {
        paintDistance();
        distant.close();
    }

    @Override protected void backdrop(CdLookFrame frame, LookTarget target) {
        sky.use().texture("uBackground", 0, planes.texture()).texture("uScroll", 1, offsets)
                .set("uWidth", target.logicalWidth).set("uFixed", fixed ? 1 : 0);
        screen.draw();
    }

    @Override protected void ground(CdLookFrame frame, LookTarget target, boolean smooth) {
        var eye = frame.eye.camera();
        floor.use().texture("uGrid", 0, grid).texture("uAtlas", 1, stamps.texture()).texture("uDistant", 2, far)
                .set("uOrigin", (float) eye.x(), (float) eye.y(), (float) eye.height())
                .set("uAngle", (float) eye.sin(), (float) eye.cos())
                .set("uCamera", FOCAL, HORIZON, BEHIND, (float) STEP)
                .set("uWidth", target.logicalWidth).set("uLines", target.trackLines);
        screen.draw();
    }

    /** The palette's own colours, whatever the size of the window. */
    @Override protected boolean exact() {
        return true;
    }

    @Override protected void front(CdLookFrame frame, LookTarget target) {
        float left = (target.logicalWidth - IMAGE_WIDTH) / 2;
        // The first mapping in the CD sprite table covers the later ones.
        for (int i = frame.actors.size() - 1; i >= 0; i--) {
            var actor = frame.actors.get(i);
            sprites.add(actor.image(), left + (float) actor.x(), (float) actor.y(),
                    (float) actor.scaleX(), (float) actor.scaleY(), 0, -1, 1, 1, 1, 1, 0, 0, 0, 0);
        }
        for (var counter : frame.counters) sprites.tile(counter.image(), left, (float) counter.x(), (float) counter.y());
    }
}
