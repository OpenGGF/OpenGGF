package com.openggf.game.sonic2.specialstage.look;

import com.openggf.game.specialstage.look.LookKit;
import com.openggf.game.specialstage.look.LookTarget;

import java.io.IOException;
import java.nio.ByteBuffer;

import static com.openggf.platform.gl.GL.*;

/**
 * Draws the 3D pipe the way the ROM's own track pictures are made: {@link #DOTS} by {@link #LINES} dots, each
 * one palette entry and shown two pixels wide and two high. It can draw them wider than the ROM did.
 */
public final class HalfpipePictures {
    public static final int DOTS = 128, LINES = 112;
    private static final int ACROSS = 4;

    /**
     * Where one picture was drawn from. The ROM's artists did not keep to one smooth ride, least of all on the
     * hills, so each picture's camera sits a little off {@link HalfpipeCamera}'s.
     *
     * @param s       place on the track
     * @param right   radii to the right, {@code up} radii higher
     * @param heading radians further round to the right, {@code pitch} radians further up
     * @param ring    radii that the nearest painted ring is further on
     */
    public record View(double s, double right, double up, double heading, double pitch, double ring) { }

    private HalfpipePictures() { }

    /**
     * Draws the pipe once for each view, with the ROM's own {@link #DOTS} in the middle.
     * This changes the GL state, so call it where that is put back.
     *
     * @return palette entries, picture after picture and top line first; 0 where the sky shows
     */
    public static byte[] draw(HalfpipeTrack track, View[] views, int dots) throws IOException {
        int width = dots * ACROSS, height = (views.length + ACROSS - 1) / ACROSS * LINES;
        ByteBuffer pixels = ByteBuffer.allocateDirect(width * height * 4);
        try (PlainPipe pipe = new PlainPipe(); LookKit.Canvas canvas = new LookKit.Canvas(true)) {
            canvas.begin(width, height);
            glDisable(GL_BLEND);
            glClearColor(0, 0, 0, 0);
            glClear(GL_COLOR_BUFFER_BIT | GL_DEPTH_BUFFER_BIT);
            HalfpipeFrame frame = new HalfpipeFrame();
            frame.track = track;
            // Paint each colour as its own number.
            for (int entry = 0; entry < 64; entry++) frame.plainPalette[entry * 3] = entry / 255f;
            for (int i = 0; i < views.length; i++) {
                View view = views[i];
                HalfpipeCamera camera = frame.camera;
                frame.s = view.s;
                camera.follow(track, view.s);
                for (int axis = 0; axis < 3; axis++) camera.eye[axis] += camera.right[axis] * view.right + camera.up[axis] * view.up;
                camera.aim(camera.heading + view.heading, camera.pitch + view.pitch);
                glViewport(i % ACROSS * dots, i / ACROSS * LINES, dots, LINES);
                pipe.draw(frame, new LookTarget(0, 0, 0, dots, LINES, dots * 2 * LookTarget.H32_PIXEL_ASPECT, 0, LookTarget.H32_PIXEL_ASPECT),
                        false, view.ring);
            }
            glReadPixels(0, 0, width, height, GL_RGBA, GL_UNSIGNED_BYTE, pixels);
        }
        byte[] entries = new byte[views.length * LINES * dots];
        for (int i = 0, at = 0; i < views.length; i++) {
            for (int line = 0; line < LINES; line++) {
                int from = ((i / ACROSS + 1) * LINES - 1 - line) * width + i % ACROSS * dots;
                for (int x = 0; x < dots; x++) entries[at++] = pixels.get((from + x) * 4);
            }
        }
        return entries;
    }
}
