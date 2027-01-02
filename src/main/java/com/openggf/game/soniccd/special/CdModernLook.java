package com.openggf.game.soniccd.special;

import com.openggf.game.specialstage.look.LookArt;
import com.openggf.game.specialstage.look.LookKit;
import com.openggf.game.specialstage.look.LookTarget;
import com.openggf.game.specialstage.look.modern.Actors;
import com.openggf.game.specialstage.look.modern.Brush;
import com.openggf.game.specialstage.look.modern.Emerald;
import com.openggf.game.specialstage.look.modern.Glints;
import com.openggf.game.specialstage.look.modern.Jewels;
import com.openggf.game.specialstage.look.modern.ModernStage;
import com.openggf.game.specialstage.look.modern.Rings;
import com.openggf.game.specialstage.look.modern.Sparks;

import java.io.IOException;

import static com.openggf.game.soniccd.special.CdLookFrame.Kind.*;
import static com.openggf.game.soniccd.special.CdSpecialStageCamera.FOCAL;
import static com.openggf.platform.gl.GL.*;
import static java.lang.Math.*;

/** The race circuit represented by the disc's stamps. Heights are for the picture alone. */
final class CdModernLook extends ModernStage<CdLookFrame, CdScene> {
    // LoadTimeStonePal (scddisasm/src/Special Stage/Main.asm:574-594).
    private static final int[] STONE_COLOURS = {0x31, 0x32, 0x33, 0x34, 0x35};
    private static final double[] WHITE = {1, 1, 1};
    private static final double GEM = 52;

    private final CdSpecialStageAssets assets;
    private final CdLookMap map;
    private final int stage;
    private final double[] widths;
    private final double[] point = new double[3], jewel = new double[3];
    private final Sparks light = new Sparks();

    private Brush machine, shade, effect;
    private LookKit.Canvas mirror;
    private CdModernSky sky;
    private CdCourseSky planes;
    private CdMachines machines;
    private CdSigns signs;
    private CdEffects effects;
    private Rings rings;
    private Emerald stone;
    private Glints glints;
    private int reflection;
    private double sunk;
    private CdLookFrame.Actor prize;

    CdModernLook(CdSpecialStageSession session) {
        var game = session.stage();
        assets = game.assets();
        stage = game.stageId();
        map = game.floor().pictures();
        widths = new CdLookPictures(session).saucerWidths();
    }

    @Override protected CdScene newScene(LookArt art) throws IOException {
        return new CdScene(new CdCourse(map, stage), assets.wordTable("Pal_SS" + (stage + 1)));
    }

    @Override protected void furnish(LookArt art) throws IOException {
        var places = CdSkyPlace.values();
        if (stage < places.length && places[stage].shader != null) {
            sky = new CdModernSky(scene, art, stage + 1);
        } else {
            planes = scene.keep(new CdCourseSky(scene, art, stage));
        }
        mirror = scene.keep(new LookKit.Canvas(true));
        machines = scene.keep(new CdMachines(scene.course, widths));
        effects = scene.keep(new CdEffects());
        machine = scene.brush("cd/machine.vert", "cd/machine.frag");
        shade = scene.brush("cd/shadow.vert", "cd/shadow.frag");
        effect = scene.brush("modern/disc.vert", "cd/effects.frag");
        scene.rehearse(true, machine, machines::rehearse);
        scene.rehearse(false, shade, machines::rehearseShadows);
        scene.rehearse(false, effect, effects::rehearse);
        signs = new CdSigns(scene, assets);
        rings = new Rings(scene, "modern/ring.frag", 16);
        glints = new Glints(scene, 24);
        stone = new Emerald(scene, "modern/gem.frag", Jewels.emerald());
    }

    @Override protected int ground() { return 16 + 5; }

    @Override protected void gather() {
        machines.place(frame, target.logicalWidth);
        sunk = scene.track.shore.sunk(frame.eye);
        effects.place(frame, sunk, CdScene::depth);
        prize = null;
        rings.clear();
        light.begin(scene.right, scene.up, GEM / FOCAL);
        for (var a : frame.cast) {
            if (a.kind() == SONIC && !CdEffects.rolled(a)) actors.want(a.image(), Actors.Manner.FIGURE);
            if (a.kind() == RING || a.kind() == ITEM && a.animation() == 0) {
                boolean lost = a.kind() == RING;
                double z = lost ? 56 : 55;
                scene.place(point, a.x(), CdEffects.middle(a), z);
                double turn = lost ? (a.age() + frame.fraction) * 0.51 + a.id() * 0.9 : 0.16;
                rings.add(point[0], point[1], point[2], (lost ? 7 : 4.8) * z / FOCAL, turn, 0.09, 1);
            } else if (a.kind() == STONE) {
                prize = a;
                scene.place(jewel, a.x(), CdEffects.middle(a), GEM);
                double[] colour = stone.colour(frame, STONE_COLOURS);
                light.glint(Sparks.GLOW, jewel, 0, 0, 24, 27, 0, 0, colour, 0.5, 0);
                light.facets(frame.time, jewel, 11, 0);
            } else if (a.kind() == SPARKLE) {
                scene.place(point, a.x(), CdEffects.middle(a), GEM);
                double peak = 3 + 2 * sin(10 * frame.time + a.id() * PI);
                light.glint(Sparks.STAR, point, 0, 0, peak, peak * 1.2, 0, 0, WHITE, 1, 0);
            }
        }
    }

    @Override protected void prepare() {
        if (sky != null) {
            sky.prepare(frame, target);
            scene.environment(sky.mirrored());
        } else {
            planes.prepare(frame, target);
            scene.environment(planes.mirrored());
        }
        // A half-size view of the solid objects from beneath the water.
        scene.solid();
        glEnable(GL_DEPTH_TEST);
        mirror.begin(target.width / 2, target.height / 2);
        glClearColor(0, 0, 0, 0);
        glClear(GL_COLOR_BUFFER_BIT | GL_DEPTH_BUFFER_BIT);
        if (planes != null) {
            glDisable(GL_DEPTH_TEST);
            planes.draw(frame, target);
            glEnable(GL_DEPTH_TEST);
        }
        scene.use(machine).set("uMirror", 1);
        machines.draw(true);
        if (sky != null) sky.sea(frame, target, target.height / 2);
        reflection = mirror.finish();
    }

    @Override protected void paint() {
        if (planes != null) {
            glDisable(GL_DEPTH_TEST);
            planes.draw(frame, target);
            glEnable(GL_DEPTH_TEST);
        }
        scene.use(machine).set("uMirror", 0);
        machines.draw(false);
        scene.road(reflection);
        if (sky != null) sky.draw(frame, target);

        scene.clear();
        scene.use(shade);
        machines.shadows();
        scene.use(effect);
        effects.behind();
        for (var a : frame.cast) if (a.kind() == SONIC && !CdEffects.rolled(a)) {
            actors.standing(0, 1);
            actors.add(a.image(), a.x() + (target.logicalWidth - 256) / 2, a.y() + sunk, 1, 1, 0);
        }
        actors.flush(CdScene.depth(58));
        scene.use(effect);
        effects.front();
        scene.solid();
        rings.draw(0);
        if (prize != null) {
            glints.draw(light.behind);
            scene.solid();
            jewel();
            glints.draw(light.glints);
        }
    }

    /** The six-sided Time Stone is taller than a Chaos Emerald. Its four drawings turn about the long axis. */
    private void jewel() {
        double a = (prize.picture() + (prize.age() + frame.fraction) / 4) * PI / 4;
        double[] r = new double[3], u = new double[3], f = new double[3];
        for (int i = 0; i < 3; i++) {
            r[i] = scene.right[i] * cos(a) + scene.forward[i] * sin(a);
            u[i] = 1.33 * scene.up[i];
            f[i] = scene.right[i] * sin(a) - scene.forward[i] * cos(a);
        }
        stone.draw(0, jewel, 9 * GEM / FOCAL, r, u, f);
    }

    @Override protected void write(LookTarget screen) { signs.draw(frame, screen); }
}
