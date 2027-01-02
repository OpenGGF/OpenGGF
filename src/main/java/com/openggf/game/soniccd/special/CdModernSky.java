package com.openggf.game.soniccd.special;

import com.openggf.game.specialstage.look.LookArt;
import com.openggf.game.specialstage.look.LookKit;
import com.openggf.game.specialstage.look.LookTarget;
import com.openggf.game.specialstage.look.modern.Brush;
import com.openggf.game.specialstage.look.modern.ModernScene;

import java.io.IOException;

import static com.openggf.platform.gl.GL.*;

/**
 * What stands behind the course in Modern: everything above the horizon, and the sea that runs out to it.
 *
 * <p>The disc's two planes are read once, as facts: what lies where, and of which stuff. The graphics card then paints
 * each thing as what it is, in its light ({@link CdSkyPlates}). A picture takes one or two reads from that for most of
 * its pixels, and adds what moves. The planes go on scrolling as the disc has them.</p>
 */
final class CdModernSky {
    private static final int LINES = 224;
    /** The small one is this many times smaller than the picture. */
    private static final int COARSE = 8;
    private static final String BEHIND = "cd/behind.vert";

    private final ModernScene<CdLookFrame> scene;
    private final CdSkyPlace place;
    private final CdSkyPlates plates;
    private final Brush sky, sea;
    private final LookKit.Canvas small;
    /** How far the planes that this place shows have gone, for both of its pictures. */
    private final float[] moved;
    private int mirrored;

    /** @param stage 1 to 8 */
    CdModernSky(ModernScene<CdLookFrame> scene, LookArt art, int stage) throws IOException {
        this.scene = scene;
        place = CdSkyPlace.values()[stage - 1];
        plates = scene.keep(new CdSkyPlates(place, art.sky()));
        sky = scene.brush(BEHIND, place.shader, plates.layout());
        sea = scene.brush(BEHIND, "cd/sea.frag");
        small = scene.keep(new LookKit.Canvas(false));
        moved = new float[place == CdSkyPlace.DREAM ? 65 : 8];
        scene.solid();
        glDisable(GL_DEPTH_TEST);
        plates.paint(scene.screen);
        scene.rehearse(true, sky, scene.screen::draw);
        scene.rehearse(true, sea, scene.screen::draw);
    }

    /** Before the scene's own picture begins: a small picture of the sky, for whatever mirrors it. */
    void prepare(CdLookFrame frame, LookTarget target) {
        for (int i = 0; i < place.moved.length; i++) moved[i] = frame.scroll[place.moved[i]];
        if (place == CdSkyPlace.DREAM) CdFlow.sway(frame.scroll, moved, 1);
        int width = Math.max(1, target.width / COARSE), height = Math.max(1, target.height * CdSkyPlace.HORIZON / LINES / COARSE);
        small.begin(width, height);
        glDisable(GL_DEPTH_TEST);
        sky(frame, target, CdSkyPlace.HORIZON, height);
        mirrored = small.finish();
    }

    /** Everything above the horizon, at the far end of the depth buffer. */
    void draw(CdLookFrame frame, LookTarget target) {
        sky(frame, target, LINES, target.height);
    }

    /** Share the half-size reflection with the machines. Include a line beyond
     * the horizon for the filter to read in the last visible row. */
    void sea(CdLookFrame frame, LookTarget target, int height) {
        lines(sea, frame, target, CdSkyPlace.HORIZON - 1, LINES, LINES, height).texture("uSky", 0, mirrored)
                .set("uFar", place.sea[0], place.sea[1], place.sea[2]).set("uNear", place.sea[3], place.sea[4], place.sea[5]).set("uMirror", place.sea[6]).set("uRun", place.sea[7], place.sea[8]);
        scene.screen.draw();
    }

    /** In a picture of so many of the disc's lines, and as many pixels high. */
    private void sky(CdLookFrame frame, LookTarget target, int lines, int height) {
        plates.show(lines(sky, frame, target, 0, CdSkyPlace.HORIZON, lines, height).array("uMoved", moved), lines / (double) height);
        scene.screen.draw();
    }

    private LookKit.Program lines(Brush brush, CdLookFrame frame, LookTarget target, int from, int to, int all, int height) {
        var eye = frame.eye.camera();
        scene.solid();
        return scene.use(brush).set("uWidth", target.logicalWidth).set("uLines", from, to, all).set("uPixel", (float) all / height)
                .set("uEye", (float) eye.x(), (float) eye.y(), (float) eye.height()).set("uAngle", (float) eye.sin(), (float) eye.cos());
    }

    /** The sky as a small soft texture, as wide as the picture and upright, for water and metal. */
    int mirrored() { return mirrored; }
}
