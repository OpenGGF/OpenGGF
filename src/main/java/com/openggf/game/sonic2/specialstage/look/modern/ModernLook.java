package com.openggf.game.sonic2.specialstage.look.modern;

import com.openggf.game.sonic2.specialstage.look.HalfpipeCamera;
import com.openggf.game.sonic2.specialstage.look.HalfpipeFrame;
import com.openggf.game.sonic2.specialstage.look.HalfpipeTrack;
import com.openggf.game.specialstage.look.LookArt;
import com.openggf.game.specialstage.look.LookKit;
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

import java.io.IOException;

import static com.openggf.game.sonic2.specialstage.look.HalfpipeFrame.PIPE;
import static com.openggf.platform.gl.GL.*;

/**
 * The stage as a jewel box. Everything in it is treasure, so the pipe is made like a jewel too:
 * enamel in the stage's own two colours between metal wires, engraved with diamonds under a clear
 * glaze, lit by arches of amber lamps, with cut stones hanging in the night sky.
 */
public final class ModernLook extends ModernStage<HalfpipeFrame, Scene> {
    private static final double RING = 0.085, BOMB = 0.098, GEM = 0.088;
    /** How fast a ring turns, in radians a second, how far each one is ahead of the last, and how far it is tipped. */
    private static final double SPIN = 3.8, APART = 0.65, TIPPED = 0.12;
    /** A checkpoint's ring fits its lamp as a bezel fits a stone. */
    private static final double BEZEL = 0.205;
    /** How far the camera leans into a full bend, in radians. */
    private static final double LEAN = Math.toRadians(1.8);
    private static final double[] NIGHT = {0, 0, 0};
    /** The most a runner's lowest pixel is ever above the pipe, in 224-high pixels. */
    private static final double STEP = 6;

    private Track track;
    private Sky sky;
    private Brush mark, bomb, streak;
    private Copies marks, bombs, streaks;
    private Rings rings;
    private Glints glints;
    private Emerald stone;
    private Signs signs;

    private final Effects effects = new Effects();
    private final Floats list = new Floats();
    private final HalfpipeTrack.Pose pose = new HalfpipeTrack.Pose();
    private final double[] point = new double[3], scratch = new double[3];
    private double lean;

    @Override protected Scene newScene(LookArt art) {
        return new Scene(art);
    }

    @Override protected void furnish(LookArt art) throws IOException {
        track = new Track(scene);
        sky = new Sky(scene);
        mark = scene.brush("halfpipe/mark.vert", "halfpipe/mark.frag");
        bomb = scene.brush("halfpipe/bomb.vert", "halfpipe/bomb.frag");
        streak = scene.brush("halfpipe/streak.vert", "halfpipe/streak.frag");
        // Each has room for about twice as many as the seven stages ever show at once.
        marks = scene.keep(new Copies(new int[] {2}, Shapes.patch(12, 4), new int[] {4, 4, 2}, 80));
        bombs = scene.keep(new Copies(new int[] {4, 3}, Shapes.bomb(24, 14), new int[] {4, 4}, 48));
        streaks = scene.keep(new Copies(new int[0], new float[0], new int[] {4, 1}, 40));
        rings = new Rings(scene, "modern/ring.frag", 48);
        glints = new Glints(scene, 80);
        stone = new Emerald(scene, "modern/gem.frag", Jewels.emerald());
        signs = new Signs(scene);
        scene.rehearse(true, bomb, () -> bombs.rehearse(GL_TRIANGLES));
        scene.rehearse(false, mark, () -> marks.rehearse(GL_TRIANGLE_STRIP));
        scene.rehearse(false, streak, () -> streaks.rehearse(GL_TRIANGLE_STRIP));
    }

    @Override protected int ground() {
        return PIPE[0];
    }

    /** Posts and rails would fall to pieces. */
    @Override protected boolean thin() {
        return target.height < LookKit.FINE;
    }

    @Override public void draw(HalfpipeFrame newFrame, LookTarget screen) {
        double[] right = newFrame.camera.right.clone(), up = newFrame.camera.up.clone();
        try {
            leanIntoTheBend(newFrame, right, up);
            super.draw(newFrame, screen);
        } finally {
            System.arraycopy(right, 0, newFrame.camera.right, 0, 3);
            System.arraycopy(up, 0, newFrame.camera.up, 0, 3);
        }
    }

    /** Only the camera rolls, and only for this look: the frame gets its own back afterwards. */
    private void leanIntoTheBend(HalfpipeFrame newFrame, double[] right, double[] up) {
        double turn = 0;
        for (int i = -4; i <= 4; i++) turn += newFrame.track.turnAt(newFrame.s + 0.4 + i * 0.5) / 9;
        lean = LEAN * turn;
        double c = Math.cos(lean), s = Math.sin(lean);
        for (int i = 0; i < 3; i++) {
            newFrame.camera.right[i] = right[i] * c - up[i] * s;
            newFrame.camera.up[i] = up[i] * c + right[i] * s;
        }
    }

    @Override protected void gather() {
        effects.gather(frame, scene.base);
        scene.wave = effects.wave;
        scene.waveLight = effects.waveLight;
        shadowsAndLights();
        for (HalfpipeFrame.Player p : frame.players) {
            actors.want(p.body, Actors.Manner.FIGURE);
            actors.want(p.tails, Actors.Manner.FIGURE);
        }
        for (LookSprite sprite : frame.overlay) {
            if (sprite.role != LookSprite.Role.RAINBOW && !Signs.draws(frame, sprite)) actors.want(sprite.image, Actors.Manner.LETTERING);
        }
    }

    @Override protected void prepare() {
        sky.prepare(lean);
    }

    @Override protected void paint() {
        track.draw();
        // The sky comes after the players' mirror images and covers what missed the pipe.
        drawPlayers(true);
        sky.draw();
        scene.last = true;
        scene.clear();
        glDepthMask(true);
        track.draw();
        scene.last = false;
        drawMarks();
        track.drawArches();
        drawItems(true);
        glints.draw(effects.behind);
        drawPlayers(false);
        drawItems(false);
        scene.clear();
        scene.use(streak);
        streaks.of(effects.streaks).draw(GL_TRIANGLE_STRIP);
        glints.draw(effects.glints);
        drawOverlay();
    }

    @Override protected void write(LookTarget screen) {
        signs.draw(frame, screen, scene.widen);
    }

    // What stands on it

    private void shadowsAndLights() {
        for (HalfpipeFrame.Item item : frame.items) {
            if (item.touched || arrived(item) <= 0) continue;
            double size = size(item);
            boolean flat = item.kind == HalfpipeFrame.ItemKind.RING;
            double wide = 1 + (scene.widen - 1) * Math.abs(Math.cos(Math.toRadians(item.degrees)));
            effects.mark(Effects.SHADOW, item.degrees, Math.toDegrees(size) * (flat ? 1.45 : 1.6) * wide, item.s, size * (flat ? 0.75 : 1.1), NIGHT, 0.60 * arrived(item), 0);
        }
        for (HalfpipeFrame.Player p : frame.players) {
            double high = high(p);
            if (shown(p)) effects.mark(Effects.SHADOW, p.groundDegrees, 11.5 + 4 * high, p.groundS, 0.14 + 0.05 * high, NIGHT, 0.66 - 0.28 * high, 0);
        }
        for (HalfpipeFrame.Item item : frame.items) {
            if (item.kind == HalfpipeFrame.ItemKind.EMERALD) lightGem(item);
        }
    }

    private void drawMarks() {
        scene.clear();
        glBlendFuncSeparate(GL_ONE, GL_ONE_MINUS_SRC_ALPHA, GL_ZERO, GL_ONE);
        scene.use(mark);
        marks.of(effects.marks).draw(GL_TRIANGLE_STRIP);
    }

    /** Items grow out of the distance. The stage makes them known at least eleven pictures ahead. */
    private static double arrived(HalfpipeFrame.Item item) {
        return Effects.ease((12.8 - item.ahead) / 2.6);
    }

    /** The radius an item is drawn at. As in the ROM it hardly grows any more once it is past the players. */
    private double size(HalfpipeFrame.Item item) {
        double full = switch (item.kind) { case RING -> RING; case BOMB -> BOMB; case EMERALD -> GEM; }, away = 0;
        for (int i = 0; i < 3; i++) away += Math.pow(item.world[i] - frame.camera.eye[i], 2);
        double seen = HalfpipeCamera.FOCAL * full / Math.sqrt(away) / 18;
        return full * arrived(item) / Math.cbrt(1 + seen * seen * seen);
    }

    private void drawItems(boolean behindPlayers) {
        scene.solid();
        drawRings(behindPlayers);
        drawBombs(behindPlayers);
        for (HalfpipeFrame.Item item : frame.items) {
            if (item.kind == HalfpipeFrame.ItemKind.EMERALD && behindPlayers == behind(item)) drawGem(item);
        }
    }

    private static boolean behind(HalfpipeFrame.Item item) {
        return item.ahead >= 1.6;
    }

    /** Solid until the ROM drops it, half a picture from the camera and nearly off the screen. */
    private boolean shown(HalfpipeFrame.Item item, HalfpipeFrame.ItemKind kind, boolean behindPlayers) {
        return item.kind == kind && !item.touched && behind(item) == behindPlayers && arrived(item) > 0;
    }

    private void drawRings(boolean behindPlayers) {
        double[] eye = frame.camera.eye;
        rings.clear();
        for (HalfpipeFrame.Item item : frame.items) {
            if (!shown(item, HalfpipeFrame.ItemKind.RING, behindPlayers)) continue;
            rings.add(item.world[0] - eye[0], item.world[1] - eye[1], item.world[2] - eye[2], size(item), frame.time * SPIN + (item.id & 255) * APART, TIPPED, 1);
        }
        ringTheLamps(behindPlayers);
        rings.draw(0);
    }

    private void drawBombs(boolean behindPlayers) {
        double[] eye = frame.camera.eye;
        list.clear();
        for (HalfpipeFrame.Item item : frame.items) {
            if (!shown(item, HalfpipeFrame.ItemKind.BOMB, behindPlayers)) continue;
            list.add(item.world[0] - eye[0], item.world[1] - eye[1], item.world[2] - eye[2], size(item));
            double a = Math.toRadians(item.degrees), sn = Math.sin(a), cs = Math.cos(a);
            frame.track.pose(item.s, pose);
            for (int i = 0; i < 3; i++) list.add(cs * pose.up[i] - sn * pose.right[i]);
            list.add(0.12 * Math.sin(frame.time * 2.2 + item.s * 3));
        }
        if (list.empty()) return;
        scene.use(bomb);
        bombs.of(list).draw(GL_TRIANGLES);
    }

    private void ringTheLamps(boolean behindPlayers) {
        for (HalfpipeFrame.Event e : frame.events) {
            if (e.kind != HalfpipeFrame.EventKind.CHECKPOINT) continue;
            double ahead = e.s - frame.s;
            if (ahead < 0.25 || ahead >= 1.6 != behindPlayers) continue;
            frame.track.pose(e.s, pose);
            for (int i = 0; i < Track.LAMPS; i++) {
                pose.at(Track.lampX(i), Track.lampY(i), 0, point);
                double[] eye = frame.camera.eye;
                // The lowest two would be half inside the pipe's rim.
                rings.add(point[0] - eye[0], point[1] - eye[1], point[2] - eye[2], BEZEL * Effects.ease(e.age / 0.15), 0, 0, 0.9);
            }
        }
    }

    private double[] colourOf(HalfpipeFrame.Item item) {
        return stone.colour(frame, item.sprite == null ? null : actors.entries(item.sprite.image));
    }

    /** Puts the emerald's middle, from the eye, into {@link #point} and returns its radius. */
    private double placeGem(HalfpipeFrame.Item item) {
        for (int i = 0; i < 3; i++) point[i] = item.world[i] - frame.camera.eye[i];
        return size(item);
    }

    private void lightGem(HalfpipeFrame.Item item) {
        double[] colour = colourOf(item);
        double size = placeGem(item), won = item.touched ? Effects.ease(item.age / 0.5) : 0;
        // A pale pipe has less room for more light before it is plain white.
        double pipe = 0;
        for (int i = 0; i < 3; i++) pipe += frame.plainPalette[PIPE[0] * 3 + i] / 3;
        double room = 1 - 0.6 * pipe * pipe;
        effects.mark(Effects.POOL, item.degrees, 38, item.s, 0.55, colour, 0.6 * room, 0);
        effects.glint(Effects.GLOW, point, 0, 0, size * (3 + won), size * (3 + won), 0, 0, colour, 0.35 + 0.25 * won, 0);
        if (won > 0) {
            double reach = 0.35 + 0.55 * won;
            double[] pale = {0.4 + 0.6 * colour[0], 0.4 + 0.6 * colour[1], 0.4 + 0.6 * colour[2]};
            effects.glint(Effects.RAYS, point, 0, 0, reach, reach, 0, 0, pale, 0.55 * won * room, 0);
        }
        effects.facets(frame.time, point, size, won);
    }

    private void drawGem(HalfpipeFrame.Item item) {
        colourOf(item);
        double size = placeGem(item);
        stone.draw(point, size);
    }

    // The players

    /** The ROM blinks a player who has been hit. Here they stay, inside a line of light that breathes. */
    private static boolean shown(HalfpipeFrame.Player p) {
        return p.body != null && (p.visible || p.invulnerable);
    }

    /** 0 for a player on the pipe, towards 1 in a high jump or overhead: the shadow grows soft and the mirror image goes. */
    private static double high(HalfpipeFrame.Player p) {
        double away = 0;
        for (int i = 0; i < 3; i++) away += Math.pow(p.world[i] - p.ground[i], 2);
        return Effects.ease((Math.sqrt(away) - 0.35) / 0.9);
    }

    private void drawPlayers(boolean mirrored) {
        scene.clear();
        glDisable(GL_DEPTH_TEST);
        double c = Math.cos(lean), s = Math.sin(lean), turn = -Math.toDegrees(lean);
        for (HalfpipeFrame.Player p : frame.players) {
            // Only the floor mirrors them. Up on the walls their pictures and the pipe no longer meet at one line.
            float seen = mirrored ? (float) (0.45 * (1 - high(p)) * Effects.ease((60 - Math.abs(p.degrees)) / 35)) : 1;
            if (!shown(p) || seen == 0) continue;
            double up = HalfpipeCamera.CENTRE_Y - p.screenY;
            double x = target.logicalWidth / 2 + p.screenX * c - up * s, y = HalfpipeCamera.CENTRE_Y - up * c - p.screenX * s;
            double a = Math.toRadians(p.degrees) - lean, nx = Math.sin(a), ny = Math.cos(a);
            actors.reset();
            actors.opacity = seen;
            if (mirrored) {
                // Feet on the ground meet their own image, wherever the picture has them.
                double[] g = frame.camera.project(p.ground, target.logicalWidth, scratch);
                double feet = actors.reach(p.body, turn, nx, ny), at = Math.max(feet, (g[0] - x) * nx + (g[1] - y) * ny - STEP);
                actors.mirrored(p.body, x, y, turn, x + nx * at, y + ny * at, nx, ny);
                actors.mirrored(p.tails, x, y, turn, x + nx * at, y + ny * at, nx, ny);
                actors.flush();
                continue;
            }
            actors.standing(nx, ny);
            if (p.invulnerable) {
                actors.outline = (float) (0.60 + 0.40 * Math.sin(frame.time * 2 * Math.PI * 2));
                actors.pale = 1;
            }
            actors.add(p.body, x, y, 1, 1, turn);
            actors.add(p.tails, x, y, 1, 1, turn);
            actors.flush();
        }
        glEnable(GL_DEPTH_TEST);
    }

    // Counters and messages

    private void drawOverlay() {
        rings.clear();
        for (LookSprite sprite : frame.spilledRings) {
            overlayRing(sprite, sprite.image.height / 2.0 - 0.5, frame.time * SPIN * 1.6 + sprite.id * 1.3);
        }
        scene.solid();
        rings.draw(0);
        scene.clear();
        glDisable(GL_DEPTH_TEST);
        actors.reset();
        for (LookSprite sprite : frame.overlay) {
            if (sprite.role == LookSprite.Role.RAINBOW || Signs.draws(frame, sprite)) continue;
            // A letter that this look has no drawing of, with a dark line around it, for lamps and rails pass behind.
            actors.outline = 0.88f;
            actors.add(sprite.image, target.screenX(sprite.x), sprite.y, 1, 1, 0);
        }
        actors.flush();
    }

    private void overlayRing(LookSprite sprite, double radius, double turn) {
        double cx = sprite.x - sprite.image.originX + sprite.image.width / 2.0, cy = sprite.y - sprite.image.originY + sprite.image.height / 2.0;
        frame.camera.ray(target.screenX((float) cx), cy, target.logicalWidth, point);
        double[] f = frame.camera.forward;
        double ahead = point[0] * f[0] + point[1] * f[1] + point[2] * f[2], away = HalfpipeCamera.FOCAL * RING / radius / ahead;
        rings.add(point[0] * away, point[1] * away, point[2] * away, RING, turn, TIPPED, 0.05);
    }
}
