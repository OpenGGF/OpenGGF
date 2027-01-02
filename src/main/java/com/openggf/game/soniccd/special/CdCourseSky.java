package com.openggf.game.soniccd.special;

import com.openggf.game.specialstage.look.LookArt;
import com.openggf.game.specialstage.look.LookKit;
import com.openggf.game.specialstage.look.LookTarget;
import com.openggf.game.specialstage.look.modern.ModernScene;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.util.Arrays;

import static com.openggf.platform.gl.GL.*;

/** Uses the two 3D planes while the Modern backdrops are being drawn. */
final class CdCourseSky implements LookKit.Resource {
    private static final int GL_RG32F = 0x8230, GL_RG = 0x8227;
    private final LookKit.Program paint, sky;
    private final LookKit.Canvas colours, small;
    private final LookKit.Screen screen;
    private final boolean fixed;
    private final int offsets, entries, palette;
    private final FloatBuffer lines = ByteBuffer.allocateDirect(1024).order(ByteOrder.nativeOrder()).asFloatBuffer();
    private final ByteBuffer pixels = ByteBuffer.allocateDirect(256);
    private final float[] current = new float[64 * 3];
    private int background, reflected;

    CdCourseSky(ModernScene<?> scene, LookArt art, int stage) throws IOException {
        fixed = stage == 7;
        screen = scene.screen;
        paint = scene.keep(new LookKit.Program("common/fullscreen.vert", "common/paint.frag"));
        sky = scene.keep(new LookKit.Program("common/fullscreen.vert", "cd/sky.frag"));
        entries = LookKit.entries(CdPlainLook.backed(art.sky()));
        offsets = glGenTextures();
        glBindTexture(GL_TEXTURE_2D, offsets);
        glTexImage2D(GL_TEXTURE_2D, 0, GL_RG32F, 128, 1, 0, GL_RG, GL_FLOAT, (FloatBuffer) null);
        LookKit.filter(GL_NEAREST, GL_CLAMP_TO_EDGE);
        palette = glGenTextures();
        glBindTexture(GL_TEXTURE_2D, palette);
        glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA8, 64, 1, 0, GL_RGBA, GL_UNSIGNED_BYTE, (ByteBuffer) null);
        LookKit.filter(GL_NEAREST, GL_CLAMP_TO_EDGE);
        colours = scene.keep(new LookKit.Canvas(false));
        small = scene.keep(new LookKit.Canvas(false));
        scene.rehearse(true, () -> {
            paint.use().texture("uEntries", 0, entries).texture("uPalette", 1, palette).set("uClear", 1);
            screen.draw();
            sky.use().texture("uBackground", 0, palette).texture("uScroll", 1, offsets);
            screen.draw();
        });
    }

    void prepare(CdLookFrame frame, LookTarget target) {
        glDisable(GL_BLEND);
        glDisable(GL_DEPTH_TEST);
        glActiveTexture(GL_TEXTURE0);
        glBindTexture(GL_TEXTURE_2D, offsets);
        glTexSubImage2D(GL_TEXTURE_2D, 0, 0, 0, 128, 1, GL_RG, GL_FLOAT, lines.clear().put(frame.scroll).flip());
        if (background == 0 || !Arrays.equals(current, 0, current.length, frame.palette, 0, current.length)) {
            System.arraycopy(frame.palette, 0, current, 0, current.length);
            pixels.clear();
            for (int i = 0; i < current.length; i++) {
                pixels.put((byte) Math.round(255 * current[i]));
                if (i % 3 == 2) pixels.put((byte) 255);
            }
            glBindTexture(GL_TEXTURE_2D, palette);
            glTexSubImage2D(GL_TEXTURE_2D, 0, 0, 0, 64, 1, GL_RGBA, GL_UNSIGNED_BYTE, pixels.flip());
            colours.begin(512, 352);
            paint.use().texture("uEntries", 0, entries).texture("uPalette", 1, palette).set("uClear", 1);
            screen.draw();
            background = colours.finish();
            glActiveTexture(GL_TEXTURE0);
            glBindTexture(GL_TEXTURE_2D, background);
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, GL_REPEAT);
        }
        small.begin(Math.round(target.logicalWidth / 2), 112);
        draw(frame, target);
        reflected = small.finish();
    }

    void draw(CdLookFrame frame, LookTarget target) {
        glColorMask(true, true, true, false);
        sky.use().texture("uBackground", 0, background).texture("uScroll", 1, offsets)
                .set("uWidth", target.logicalWidth).set("uFixed", fixed ? 1 : 0);
        screen.draw();
        glColorMask(true, true, true, true);
    }

    int mirrored() { return reflected; }

    @Override public void close() {
        glDeleteTextures(entries);
        glDeleteTextures(offsets);
        glDeleteTextures(palette);
    }
}
