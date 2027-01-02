package com.openggf.game.soniccd.special;

import com.openggf.game.specialstage.look.LookTarget;
import com.openggf.game.specialstage.look.modern.Brush;
import com.openggf.game.specialstage.look.modern.ModernScene;

import java.io.IOException;

import static com.openggf.game.soniccd.special.CdSpecialStageCamera.*;

/** The CD projection, with height as the third axis. Positions in the shared meshes are relative to the eye. */
final class CdScene extends ModernScene<CdLookFrame> {
    private static final double NEAR = 4, FAR = 4096;
    private static final double A = (FAR + NEAR) / (FAR - NEAR), B = -2 * NEAR * FAR / (FAR - NEAR);
    private static final double SHUTTER = 0.4 / CdSpecialStageSession.FRAMES_PER_UPDATE;
    private final double[] eye = new double[3];
    private final int sky;
    private final Brush surface;
    final CdCourseTextures track;
    final CdCourse course;

    CdScene(CdCourse course, short[] palette) throws IOException {
        this.course = course;
        track = keep(new CdCourseTextures(screen, course, palette));
        texture("uSurfaces", track.surfaces);
        texture("uDistant", track.distant);
        texture("uNatural", track.natural);
        sky = texture("uSkyMirror", 0);
        fact("uBehind", (p, name) -> p.set(name, (float) BEHIND));
        fact("uEye", (p, name) -> p.vector(name, eye));
        fact("uScale", (p, name) -> p.set(name, 2 / target.logicalWidth, -2 / 224f));
        fact("uPictureSize", (p, name) -> p.set(name, (float) target.width, target.height));
        fact("uSweep", (p, name) -> p.set(name, (float) (frame.dx * SHUTTER), (float) (frame.dy * SHUTTER),
                (float) (frame.turn * SHUTTER)));
        fact("uFlash", (p, name) -> p.set(name, 1, 1, 0, 0));
        if (course.place == null || course.place.sea == null) {
            colour("uPool", course.poolInk());
        } else {
            float[] sea = course.place.sea;
            fact("uPool", (p, name) -> p.set(name, sea[3], sea[4], sea[5]));
        }
        colour("uStud", 16 + switch (course.ground) {
            case DECK -> 10;
            case PLATFORM -> 15;
            default -> 13;
        });
        colour("uRust", 16 + 14);
        if (course.ground == CdCourse.Ground.GRANITE) {
            colour("uFleck", 16 + 15);
            colour("uPaver", 16 + 10);
        } else if (course.ground == CdCourse.Ground.PLATFORM) {
            colour("uFleck", 16 + 13);
        }
        colour("uStone", 16 + 5);
        colour("uShade", 16 + 6);
        colour("uYellow", 16 + 2);
        colour("uAmber", 16 + 3);
        colour("uRed", 16 + 4);
        colour("uLamp", 16 + course.ground.lamp);
        colour("uBlue", 4);
        colour("uNavy", 2);
        colour("uSkin", 10);
        colour("uShoes", 12);
        up[1] = forward[2] = 0;
        up[2] = 1;
        surface = brush("cd/road.vert", "cd/road.frag", course.ground.variant());
        rehearse(true, surface, screen::draw);
    }

    void road(int reflection) {
        use(surface).texture("uGrid", 0, track.grid).texture("uEdges", 1, track.edges)
                .texture("uReflection", 2, reflection);
        screen.draw();
    }

    void environment(int picture) { share(sky, picture); }

    @Override public void begin(CdLookFrame frame, LookTarget target) {
        var camera = frame.eye.camera();
        lensWide = 2 * FOCAL / target.logicalWidth;
        lensHigh = 2 * FOCAL / 224.0;
        right[0] = -camera.cos();
        right[1] = -camera.sin();
        forward[0] = camera.sin();
        forward[1] = -camera.cos();
        eye[0] = camera.x() - BEHIND * forward[0];
        eye[1] = camera.y() - BEHIND * forward[1];
        eye[2] = camera.height();
        for (int i = 0; i < 3; i++) {
            viewProjection[i * 4] = (float) (right[i] * lensWide);
            viewProjection[i * 4 + 1] = (float) (up[i] * lensHigh + forward[i] * (1 - 2 * HORIZON / 224.0));
            viewProjection[i * 4 + 2] = (float) (forward[i] * A);
            viewProjection[i * 4 + 3] = (float) forward[i];
        }
        viewProjection[14] = (float) B;
        super.begin(frame, target);
    }

    static float depth(double ahead) { return (float) (A + B / ahead); }

    /** Place a sprite's centre at its exact screen coordinates on the plane that far ahead. */
    void place(double[] at, double x, double y, double ahead) {
        for (int i = 0; i < 3; i++) {
            at[i] = (forward[i] + ((x - 128) * right[i] + (HORIZON - y) * up[i]) / FOCAL) * ahead;
        }
    }
}
