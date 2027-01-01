package com.openggf.game.sonic3k.specialstage;

import com.openggf.game.specialstage.look.LookArt;
import com.openggf.game.specialstage.look.LookKit;
import com.openggf.game.specialstage.look.LookPace;
import com.openggf.game.specialstage.look.LookSprite;
import com.openggf.game.specialstage.look.LookTarget;
import com.openggf.game.specialstage.look.StageLook;
import com.openggf.game.specialstage.look.modern.Actors;
import com.openggf.game.specialstage.look.modern.Copies;
import com.openggf.game.specialstage.look.modern.Emerald;
import com.openggf.game.specialstage.look.modern.Floats;
import com.openggf.game.specialstage.look.modern.Glow;
import com.openggf.game.specialstage.look.modern.Jewels;
import com.openggf.game.specialstage.look.modern.ModernScene;
import com.openggf.game.specialstage.look.modern.Sparks;

import java.util.List;
import java.util.Queue;

import static com.openggf.game.sonic3k.specialstage.S3kSpecialStageBall.*;
import static com.openggf.game.sonic3k.specialstage.Sonic3kSpecialStageConstants.*;
import static com.openggf.platform.gl.GL.*;

/**
 * A globe of cut glass in brass, with spheres of crystal, steel and rubber on it. The grid, the camera and all the
 * centres are those of 3D.
 */
final class S3kModernLook implements StageLook<S3kLookFrame> {
    private static final int SAMPLES = 4;
    private static final double[] RIGHT = {1, 0, 0}, UP = {0, 1, 0};
    // The perspective is in the frame already. Use distance from the crest for depth only.
    private static final float DEPTH = 512;
    private final float[] projection = new float[16];
    private final double[] point = new double[3];
    private final Emerald stone = new Emerald();
    private final Sparks sparks = new Sparks();
    private final Floats lights = new Floats(), beads = new Floats(), shadows = new Floats(), gold = new Floats();

    private final LookPace pace;
    private ModernScene scene;
    private S3kNight sky;
    private Actors actors;
    private Glow glow;
    private S3kSigns signs;
    private LookKit.Program floor, night, sphere, shade, ring, gem, glint;
    private Copies discs, rings, glints;
    private LookKit.Mesh emerald, brilliant;

    S3kModernLook(LookPace pace) {
        this.pace = pace;
    }

    @Override public void open(LookArt art, Queue<Step> steps) {
        scene = new ModernScene(steps, SAMPLES);
        steps.addAll(List.of(() -> sky = new S3kNight(art.sky()), this::openScene, () -> actors = new Actors(scene),
                () -> signs = new S3kSigns(scene), () -> steps.addAll(scene.rehearsing)));
    }

    private void openScene() {
        glow = new Glow(scene, SAMPLES);
        scene.program("common/fullscreen.vert", "spheres/globe.frag", made -> floor = made);
        scene.program("spheres/disc.vert", "spheres/night.frag", made -> night = made);
        scene.program("spheres/bead.vert", "spheres/bead.frag", made -> sphere = made);
        scene.program("spheres/bead.vert", "spheres/shade.frag", made -> shade = made);
        scene.program("modern/ring.vert", "spheres/ring.frag", made -> ring = made);
        scene.program("modern/gem.vert", "spheres/gem.frag", made -> gem = made);
        scene.program("modern/glint.vert", "modern/glint.frag", made -> glint = made);
        scene.making.add(() -> {
            discs = new Copies(new int[0], new float[0], new int[] {4, 4}, 160);
            glints = new Copies(new int[0], new float[0], new int[] {4, 4, 4, 1}, 48);
        });
        scene.making.add(() -> rings = Jewels.rings(80));
        scene.making.add(() -> emerald = Jewels.roundCut());
        scene.making.add(() -> brilliant = Jewels.brilliant());
        scene.rehearse(true, () -> { floor.use(); scene.screen.draw(); });
        scene.rehearse(false, () -> {
            for (var program : List.of(night, shade, sphere)) {
                program.use();
                discs.rehearse(GL_TRIANGLE_STRIP);
            }
        });
        scene.rehearse(true, () -> { ring.use(); rings.rehearse(GL_TRIANGLE_STRIP); });
        scene.rehearse(true, () -> { gem.use(); emerald.draw(GL_TRIANGLES); });
        scene.rehearse(false, () -> { glint.use(); glints.rehearse(GL_TRIANGLE_STRIP); });
    }

    @Override public void draw(S3kLookFrame frame, LookTarget whole) {
        LookTarget target = pace.scaled(whole);
        if (pace.timing()) scene.time(pace, target, () -> draw(frame, target, whole));
        else draw(frame, target, whole);
    }

    private void draw(S3kLookFrame frame, LookTarget target, LookTarget whole) {
        // The copy before the exit fade has the two tile colours in their initial order.
        int first = frame.whiteSteps > 0 ? 56 : frame.firstColour;
        actors.begin(frame, target, whole.height, first);
        for (var person : frame.people) actors.want(person.image, Actors.Manner.FIGURE);
        actors.paint();
        projection[0] = 2 / target.logicalWidth;
        projection[5] = 2 / 224f;
        projection[10] = -1 / DEPTH;
        projection[14] = -1;
        projection[15] = 1;
        gather(frame, target);

        scene.solid();
        glow.begin(target);
        glDisable(GL_DEPTH_TEST);
        glBlendEquationSeparate(GL_FUNC_ADD, GL_FUNC_ADD);
        tiles(frame.surface(floor.use(), target), frame, first);
        scene.screen.draw();

        scene.clear();
        frame.surface(night.use(), target).set("uScale", projection[0], -projection[5])
                .set("uTime", (float) frame.time).colour("uDawn", frame, 41).colour("uBright", frame, 42);
        discs.of(lights).draw(GL_TRIANGLE_STRIP);
        balls(shade, frame, target).colour("uStone", frame, 50);
        discs.of(shadows).draw(GL_TRIANGLE_STRIP);
        runners(frame, target, true);

        glEnable(GL_DEPTH_TEST);
        scene.solid();
        if (!gold.empty()) {
            // A second wire just inside the first gives an even edge through a whole turn.
            solid(ring, frame, target).set("uFlash", 1, 1, 0, 0).set("uInset", 0f);
            rings.of(gold).draw(GL_TRIANGLE_STRIP);
            ring.set("uInset", 0.052f);
            rings.draw(GL_TRIANGLE_STRIP);
        }
        for (var cell : frame.cells) {
            if (cell.type() == CELL_CHAOS_EMERALD || cell.type() == CELL_SUPER_EMERALD) {
                solid(gem, frame, target);
                jewel(frame, cell);
            }
        }
        scene.clear();
        glDepthMask(true);
        tiles(balls(sphere, frame, target), frame, first);
        discs.of(beads).draw(GL_TRIANGLE_STRIP);
        glDisable(GL_DEPTH_TEST);
        drawSparks(frame, sparks.behind);
        runners(frame, target, false);
        drawSparks(frame, sparks.glints);

        scene.solid();
        glow.finish(frame, target, whole, true);
        signs.draw(frame, whole);
    }

    private static void tiles(LookKit.Program program, S3kLookFrame frame, int first) {
        program.colour("uTileA", frame, first).colour("uTileB", frame, first ^ 4)
                .colour("uSky", frame, 40).colour("uDawn", frame, 41);
    }

    static LookKit.Program balls(LookKit.Program program, S3kLookFrame frame, LookTarget target) {
        return frame.surface(program.use(), target).set("uScale", 2 / target.logicalWidth, -2 / 224f)
                .set("uShell", (float) CENTRES, DEPTH)
                .set("uClear", (float) frame.view.spread(), (float) frame.view.clear());
    }

    private LookKit.Program camera(LookKit.Program program) {
        return program.use().matrix("uViewProjection", projection).set("uLens2", projection[0], projection[5])
                .set("uRight", 1, 0, 0).set("uUp", 0, 1, 0).set("uForward", 0, 0, -1);
    }

    private LookKit.Program solid(LookKit.Program program, S3kLookFrame frame, LookTarget target) {
        return frame.surface(camera(program), target).set("uPictureSize", (float) target.width, target.height)
                .set("uOver", 2 * DEPTH);
    }

    private void gather(S3kLookFrame frame, LookTarget target) {
        sky.place(lights.clear(), frame.view, target);
        beads.clear();
        shadows.clear();
        gold.clear();
        sparks.begin(RIGHT, UP, 120);
        for (var cell : frame.cells) {
            // Anything between the two is a blue sphere that turns red.
            double type = cell.type() == CELL_TOUCHED || cell.type() == CELL_RED ? CELL_BLUE - cell.change() : cell.type();
            double x = cell.x() - 160, y = cell.y() - 112, r = cell.radius(), z = cell.facing() - RADIUS;
            if (type >= CELL_RING_ANIM_1 && type <= CELL_RING_ANIM_4) {
                sparks.taken(cell.index(), new double[]{x, -y, z - DEPTH}, cell.change());
                continue;
            }
            // Nothing on the far side has a shadow here, nor do the spheres flying away on a clear.
            double seen = Sparks.ease(1 + z / HALF_CELL);
            if (type == CELL_RING) {
                r *= 0.74;
                gold.add(x, -y, z - DEPTH, r, frame.ringTurn, 0.08, 1);
            } else if (type < CELL_CHAOS_EMERALD) {
                // A crystal needs room for its glow.
                double reach = r * (type < CELL_BUMPER ? 2.8 : 1.12);
                beads.add(x, y, reach, reach, type, seen, -z, r);
            }
            double contact = Sparks.ease(z / HALF_CELL) * Sparks.ease(1 - frame.view.clear() / 13);
            if (contact > 0) {
                shadows.add(x, y, r * 2.3, r * 2.3, type, contact, -z, r);
            }
        }
        if (frame.shadows != null) {
            // word_94FC (sonic3k.asm:11896-11898). Each 32-square sprite has a 32 by 27
            // oval at its top. Paint their union once, at the same height throughout a jump.
            var pair = frame.shadows;
            double apart = (pair.height - 32) * 0.5;
            shadows.add(0, -pair.originY + 13.5 + apart - 112, 20, 17 + apart, 0, 1, 0, apart);
        }
    }

    private void jewel(S3kLookFrame frame, S3kLookFrame.Cell cell) {
        boolean big = cell.type() == CELL_SUPER_EMERALD;
        double r = cell.radius();
        if (r <= 0) return;
        point[0] = cell.x() - 160;
        point[1] = 112 - cell.y();
        point[2] = cell.facing() - RADIUS - DEPTH;
        double[] colour = stone.colour(frame, new int[] {50, 51, 52, 53});
        gem.set("uChaos", big ? 0 : 1);
        // At the horizon the eye is level with the stone. As it comes
        // closer, the angle above the ground gives us more of the table.
        double normal = cell.facing(), height = Math.max(0, normal - CENTRES);
        double along = Math.sqrt(Math.max(0, DOWN * DOWN + AHEAD * AHEAD - normal * normal));
        double distance = Math.hypot(height, along), s = height / distance, c = along / distance;
        double reach = 1;
        if (big) {
            point[1] += r * Jewels.brilliantCentre(s, c);
        } else {
            // ArtKosM_SStageChaosEmerald (sonic3k.asm:200864-200866). The pale
            // face rises from below the waist until the eye is about 30° above
            // the ground (s = 1/2). In the last three drawings it catches the
            // light and falls back a little. Round off the change of direction.
            double tip = 2 * Math.atan(2 * s);
            double tilt = -Math.cos(tip);
            gem.set("uTilt", (float) tilt);
            c = -Math.hypot(tilt > 0 ? 0.78 * tilt : tilt, 0.1 * Math.sin(tip));
            s = Math.sqrt(1 - c * c);
            reach = Jewels.roundHeight(s, c);
        }
        stone.orient(gem, point, r, RIGHT, new double[]{0, s / reach, -c}, new double[]{0, c / reach, s});
        (big ? brilliant : emerald).draw(GL_TRIANGLES);
        // Bring up the light only as the stone crests the ball.
        double seen = Sparks.ease(1 + (cell.facing() - RADIUS) / HALF_CELL);
        if (seen > 0) {
            sparks.facets(frame.time, point, seen * r / 120, big ? 0.36 : 0);
            sparks.glint(Sparks.GLOW, point, 0, 0, r / 35, r / 35, 0, 0, colour, seen * (big ? 0.61 : 0.33), 0);
        }
    }

    private void drawSparks(S3kLookFrame frame, Floats group) {
        if (group.empty()) return;
        camera(glint).set("uTime", (float) frame.time);
        glints.of(group).draw(GL_TRIANGLE_STRIP);
    }

    private static double ground(LookSprite person) {
        return (person.role == LookSprite.Role.TAILS ? SHADOW_P2_Y : SHADOW_P1_Y) - 0x80 + 16;
    }

    private static double height(LookSprite person, double ground) {
        return Sparks.ease((ground - person.y - 20) / 48);
    }

    private void runners(S3kLookFrame frame, LookTarget target, boolean mirrored) {
        actors.reset();
        for (LookSprite p : frame.people) {
            if (p.image == null) continue;
            double x = target.screenX(p.x);
            if (mirrored) {
                double ground = ground(p);
                actors.opacity = (float) (0.32 * (1 - height(p, ground)));
                actors.mirrored(p.image, x, p.y, 0, x, Math.max(ground, p.y + actors.reach(p.image, 0, 0, 1)), 0, 1);
            } else {
                actors.lightY = -1;
                actors.light = 0.5f;
                actors.edge = 0.8f;
                actors.add(p.image, x, p.y, 1, 1, 0);
            }
        }
        actors.flush();
    }

    @Override public void close() {
        scene.close();
        glow.close();
        for (var program : List.of(floor, night, sphere, shade, ring, gem, glint)) program.close();
        for (var shape : List.of(discs, rings, glints)) shape.close();
        emerald.close();
        brilliant.close();
        actors.close();
        signs.close();
    }
}
