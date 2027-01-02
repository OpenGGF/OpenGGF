package com.openggf.game.soniccd.special;

import com.openggf.game.specialstage.look.LookKit;

import java.io.IOException;
import java.nio.ByteBuffer;

import static com.openggf.game.soniccd.special.CdStampFloor.MAP_STAMPS;
import static com.openggf.platform.gl.GL.*;

/** The materials of the course. Only textures follow the look from opening to play. */
final class CdCourseTextures implements LookKit.Resource {
    private static final int GL_TEXTURE_MAX_LEVEL = 0x813D;
    final int grid, edges, distant, natural, surfaces;
    final CdCourseAtlas.Shore shore;

    CdCourseTextures(LookKit.Screen screen, CdCourse course, short[] palette) throws IOException {
        var atlas = new CdCourseAtlas(course, palette);
        shore = atlas.shore;
        try (var a = new LookKit.Canvas(false); var b = new LookKit.Canvas(false);
             var edge = new LookKit.Program("common/fullscreen.vert", "cd/edges.frag");
             var colour = new LookKit.Program("common/fullscreen.vert", "cd/natural.frag");
             var grains = new LookKit.Program("common/fullscreen.vert", "cd/surfaces.frag", course.ground.variant())) {
            grid = texture(MAP_STAMPS, MAP_STAMPS * 2, atlas.grid, GL_NEAREST);
            distant = texture(CdCourseAtlas.FAR, CdCourseAtlas.FAR, atlas.distant, GL_LINEAR);
            mipmaps();
            var squares = atlas.squares();
            int mask = LookKit.entries(squares);
            int w = squares.width, h = squares.height;
            a.begin(w, h);
            // Keep these loop bounds out of the source. Unrolling a search
            // through every neighbour made the first link much slower.
            edge.use().texture("uSource", 0, mask).set("uRange", 11).set("uPass", 0);
            screen.draw();
            glDeleteTextures(mask);
            int rows = a.finish();
            b.begin(w, h);
            edge.texture("uSource", 0, rows).set("uPass", 1);
            screen.draw();
            int fields = b.finish();
            w = w / 64 * 34;
            h = h / 64 * 34;
            a.begin(w, h);
            edge.texture("uSource", 0, fields).set("uPass", 2).set("uRounded", atlas.rounded);
            screen.draw();
            edges = keep(w, h);
            b.begin(512, 512);
            colour.use().texture("uDistant", 0, distant);
            screen.draw();
            natural = keep(512, 512);
            a.begin(1152, 1152);
            grains.use().set("uNeighbours", 1);
            screen.draw();
            surfaces = keep(1152, 1152);
            // Each of the four repeating surfaces has a gutter of 32 texels.
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAX_LEVEL, 5);
            mipmaps();
            // Grain follows a long narrow footprint as the ground moves. Only
            // this atlas needs extra samples across a mip level.
            int taps = Math.min(isEmbedded() ? 2 : 4, maxAnisotropy());
            if (taps > 1) glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAX_ANISOTROPY, taps);
        }
    }

    private static int texture(int w, int h, byte[] pixels, int filter) {
        int id = glGenTextures();
        glActiveTexture(GL_TEXTURE0);
        glBindTexture(GL_TEXTURE_2D, id);
        if (pixels == null) glCopyTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA8, 0, 0, w, h, 0);
        else glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA8, w, h, 0, GL_RGBA, GL_UNSIGNED_BYTE,
                ByteBuffer.allocateDirect(pixels.length).put(pixels).flip());
        LookKit.filter(filter, GL_CLAMP_TO_EDGE);
        return id;
    }

    private static int keep(int w, int h) { return texture(w, h, null, GL_LINEAR); }

    private static void mipmaps() {
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_LINEAR_MIPMAP_LINEAR);
        glGenerateMipmap(GL_TEXTURE_2D);
    }

    @Override public void close() {
        for (int texture : new int[]{grid, edges, distant, natural, surfaces}) glDeleteTextures(texture);
    }
}
