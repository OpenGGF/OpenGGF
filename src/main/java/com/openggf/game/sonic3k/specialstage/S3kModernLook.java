package com.openggf.game.sonic3k.specialstage;

import com.openggf.game.specialstage.look.LookArt;
import com.openggf.game.specialstage.look.LookSprite;
import com.openggf.game.specialstage.look.LookTarget;
import com.openggf.game.specialstage.look.modern.Actors;
import com.openggf.game.specialstage.look.modern.Brush;
import com.openggf.game.specialstage.look.modern.Copies;
import com.openggf.game.specialstage.look.modern.Emerald;
import com.openggf.game.specialstage.look.modern.Floats;
import com.openggf.game.specialstage.look.modern.Glints;
import com.openggf.game.specialstage.look.modern.Jewels;
import com.openggf.game.specialstage.look.modern.ModernStage;
import com.openggf.game.specialstage.look.modern.Rings;
import com.openggf.game.specialstage.look.modern.Sparks;

import java.io.IOException;
import java.util.List;

import static com.openggf.game.sonic3k.specialstage.S3kScene.DEPTH;
import static com.openggf.game.sonic3k.specialstage.S3kSpecialStageBall.*;
import static com.openggf.game.sonic3k.specialstage.Sonic3kSpecialStageConstants.*;
import static com.openggf.platform.gl.GL.*;

/**
 * A globe of cut glass in brass, with spheres of crystal, steel and rubber on it. The grid, the camera and all the
 * centres are those of 3D.
 */
final class S3kModernLook extends ModernStage<S3kLookFrame, S3kScene> {
    private static final int ROUND = 0, BRILLIANT = 1;
    private final double[] point = new double[3];
    private final Sparks sparks = new Sparks();
    private final Floats lights = new Floats(), beads = new Floats(), shadows = new Floats();

    private S3kNight sky;
    private S3kSigns signs;
    private Brush floor, night, sphere, shade;
    private Copies discs;
    private Rings rings;
    private Glints glints;
    private Emerald stone;

    @Override protected S3kScene newScene(LookArt art) {
        return new S3kScene();
    }

    @Override protected void furnish(LookArt art) throws IOException {
        sky = new S3kNight(art.sky());
        floor = scene.brush("common/fullscreen.vert", "spheres/globe.frag");
        night = scene.brush("modern/disc.vert", "spheres/night.frag");
        sphere = scene.brush("spheres/bead.vert", "spheres/bead.frag");
        shade = scene.brush("spheres/bead.vert", "spheres/shade.frag");
        discs = scene.keep(new Copies(new int[0], new float[0], new int[] {4, 4}, 160));
        rings = new Rings(scene, "spheres/ring.frag", 80);
        glints = new Glints(scene, 48);
        stone = new Emerald(scene, "spheres/gem.frag", Jewels.roundCut(), Jewels.brilliant());
        signs = new S3kSigns(scene);
        scene.rehearse(true, floor, scene.screen::draw);
        for (Brush each : List.of(night, shade, sphere)) scene.rehearse(false, each, () -> discs.rehearse(GL_TRIANGLE_STRIP));
    }

    @Override protected int ground() {
        return scene.first;
    }

    @Override protected void paint() {
        glDisable(GL_DEPTH_TEST);
        scene.use(floor);
        scene.screen.draw();
        scene.clear();
        scene.use(night);
        discs.of(lights).draw(GL_TRIANGLE_STRIP);
        scene.use(shade);
        discs.of(shadows).draw(GL_TRIANGLE_STRIP);
        runners(true);

        glEnable(GL_DEPTH_TEST);
        scene.solid();
        // A second wire just inside the first gives an even edge through a whole turn.
        rings.draw(0, 0.052);
        for (var cell : frame.cells) {
            if (cell.type() == CELL_CHAOS_EMERALD || cell.type() == CELL_SUPER_EMERALD) jewel(cell);
        }
        // They come in order, the far ones first, so they need not hide each other.
        scene.clear();
        scene.use(sphere);
        discs.of(beads).draw(GL_TRIANGLE_STRIP);
        glDisable(GL_DEPTH_TEST);
        glints.draw(sparks.behind);
        runners(false);
        glints.draw(sparks.glints);
    }

    @Override protected void write(LookTarget screen) {
        signs.draw(frame, screen);
    }

    @Override protected void gather() {
        for (var person : frame.people) actors.want(person.image, Actors.Manner.FIGURE);
        sky.place(lights.clear(), frame.view, target);
        beads.clear();
        shadows.clear();
        rings.clear();
        sparks.begin(scene.right, scene.up, 120);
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
                rings.add(x, -y, z - DEPTH, r, frame.ringTurn, 0.08, 1);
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

    private void jewel(S3kLookFrame.Cell cell) {
        boolean big = cell.type() == CELL_SUPER_EMERALD;
        double r = cell.radius();
        if (r <= 0) return;
        point[0] = cell.x() - 160;
        point[1] = 112 - cell.y();
        point[2] = cell.facing() - RADIUS - DEPTH;
        double[] colour = stone.colour(frame, new int[] {50, 51, 52, 53});
        var program = stone.use().set("uChaos", big ? 0 : 1);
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
            program.set("uTilt", (float) tilt);
            c = -Math.hypot(tilt > 0 ? 0.78 * tilt : tilt, 0.1 * Math.sin(tip));
            s = Math.sqrt(1 - c * c);
            reach = Jewels.roundHeight(s, c);
        }
        stone.draw(big ? BRILLIANT : ROUND, point, r, scene.right, new double[]{0, s / reach, -c}, new double[]{0, c / reach, s});
        // Bring up the light only as the stone crests the ball.
        double seen = Sparks.ease(1 + (cell.facing() - RADIUS) / HALF_CELL);
        if (seen > 0) {
            sparks.facets(frame.time, point, seen * r / 120, big ? 0.36 : 0);
            sparks.glint(Sparks.GLOW, point, 0, 0, r / 35, r / 35, 0, 0, colour, seen * (big ? 0.61 : 0.33), 0);
        }
    }

    private static double ground(LookSprite person) {
        return (person.role == LookSprite.Role.TAILS ? SHADOW_P2_Y : SHADOW_P1_Y) - 0x80 + 16;
    }

    private static double height(LookSprite person, double ground) {
        return Sparks.ease((ground - person.y - 20) / 48);
    }

    private void runners(boolean mirrored) {
        actors.reset();
        for (LookSprite p : frame.people) {
            if (p.image == null) continue;
            double x = target.screenX(p.x);
            if (mirrored) {
                double ground = ground(p);
                actors.opacity = (float) (0.32 * (1 - height(p, ground)));
                actors.mirrored(p.image, x, p.y, 0, x, Math.max(ground, p.y + actors.reach(p.image, 0, 0, 1)), 0, 1);
            } else {
                actors.standing(0, 1);
                actors.add(p.image, x, p.y, 1, 1, 0);
            }
        }
        actors.flush();
    }
}
