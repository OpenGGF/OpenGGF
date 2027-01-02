package com.openggf.game.soniccd.special;

import com.openggf.game.specialstage.look.LookKit;

import java.io.IOException;
import java.nio.ByteBuffer;

import static com.openggf.game.soniccd.special.CdStampFloor.MAP_STAMPS;
import static com.openggf.platform.gl.GL.*;

/** The materials of the course. Only textures follow the look from opening to play. */
final class CdCourseTextures implements LookKit.Resource {
    private static final int GL_TEXTURE_MAX_LEVEL = 0x813D;
    /** A tile with the stamps around it, and what is kept of it, in dots. */
    private static final int ROOMY = 64, KEPT = 34;
    /** Rows of tiles at a time. All of stage 4's at once would be a taller picture than every device can hold. */
    private static final int ROWS = 16;
    final int grid, edges, distant, natural, surfaces;
    final CdCourseAtlas.Shore shore;

    CdCourseTextures(LookKit.Screen screen, CdCourse course, short[] palette) throws IOException {
        var atlas = new CdCourseAtlas(course, palette);
        shore = atlas.shore;
        try (var a = new LookKit.Canvas(false); var b = new LookKit.Canvas(false); var kept = new LookKit.Canvas(false);
             var edge = new LookKit.Program("common/fullscreen.vert", "cd/edges.frag");
             var colour = new LookKit.Program("common/fullscreen.vert", "cd/natural.frag");
             var grains = new LookKit.Program("common/fullscreen.vert", "cd/surfaces.frag", course.ground.variant())) {
            grid = texture(MAP_STAMPS, MAP_STAMPS * 2, atlas.grid, GL_NEAREST);
            distant = texture(CdCourseAtlas.FAR, CdCourseAtlas.FAR, atlas.distant, GL_LINEAR);
            LookKit.mipmaps();
            edges = texture(CdCourseAtlas.COLUMNS * KEPT, atlas.rows() * KEPT, null, GL_LINEAR);
            edge.use().set("uRange", 11);
            int rows = Math.ceilDiv(atlas.rows(), Math.ceilDiv(atlas.rows(), ROWS));
            for (int row = 0; row < atlas.rows(); row += rows) {
                outline(screen, atlas, row, rows, edge, a, b, kept);
                LookKit.giveWay();
            }
            b.begin(512, 512);
            colour.use().texture("uDistant", 0, distant);
            screen.draw();
            natural = keep(512, 512);
            LookKit.giveWay();
            a.begin(1152, 1152);
            grains.use().set("uNeighbours", 1);
            screen.draw();
            surfaces = keep(1152, 1152);
            // Each of the four repeating surfaces has a gutter of 32 texels.
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAX_LEVEL, 5);
            LookKit.mipmaps();
            // Grain follows a long narrow footprint as the ground moves. Only
            // this atlas needs extra samples across a mip level.
            int taps = Math.min(isEmbedded() ? 2 : 4, maxAnisotropy());
            if (taps > 1) glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAX_ANISOTROPY, taps);
        }
    }

    /** How far each dot of some rows of tiles lies from an edge: along the lines, across them, then along the edge. */
    private void outline(LookKit.Screen screen, CdCourseAtlas atlas, int row, int rows, LookKit.Program edge, LookKit.Canvas a, LookKit.Canvas b, LookKit.Canvas kept) {
        int mask = LookKit.entries(atlas.squares(row, rows));
        int w = CdCourseAtlas.COLUMNS * ROOMY, h = rows * ROOMY;
        a.begin(w, h);
        // Keep these loop bounds out of the source. Unrolling a search
        // through every neighbour made the first link much slower.
        edge.texture("uSource", 0, mask).set("uPass", 0);
        screen.draw();
        glDeleteTextures(mask);
        int along = a.finish();
        b.begin(w, h);
        edge.texture("uSource", 0, along).set("uPass", 1);
        screen.draw();
        int fields = b.finish();
        kept.begin(CdCourseAtlas.COLUMNS * KEPT, rows * KEPT);
        edge.texture("uSource", 0, fields).set("uPass", 2).set("uRounded", atlas.rounded - row * CdCourseAtlas.COLUMNS);
        screen.draw();
        keep(edges, row * KEPT, CdCourseAtlas.COLUMNS * KEPT, Math.min(rows, atlas.rows() - row) * KEPT);
    }

    private static int texture(int w, int h, byte[] pixels, int filter) {
        int id = glGenTextures();
        glActiveTexture(GL_TEXTURE0);
        glBindTexture(GL_TEXTURE_2D, id);
        glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA8, w, h, 0, GL_RGBA, GL_UNSIGNED_BYTE,
                pixels == null ? null : ByteBuffer.allocateDirect(pixels.length).put(pixels).flip());
        LookKit.filter(filter, GL_CLAMP_TO_EDGE);
        return id;
    }

    /** What has just been drawn. */
    private static int keep(int w, int h) {
        return keep(texture(w, h, null, GL_LINEAR), 0, w, h);
    }

    private static int keep(int texture, int line, int w, int h) {
        glActiveTexture(GL_TEXTURE0);
        glBindTexture(GL_TEXTURE_2D, texture);
        glCopyTexSubImage2D(GL_TEXTURE_2D, 0, 0, line, 0, 0, w, h);
        return texture;
    }

    @Override public void close() {
        for (int texture : new int[]{grid, edges, distant, natural, surfaces}) glDeleteTextures(texture);
    }
}
