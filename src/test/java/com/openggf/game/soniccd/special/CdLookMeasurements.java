package com.openggf.game.soniccd.special;

import com.openggf.game.soniccd.program.CdProgramScreenRenderer.Sprite;
import com.openggf.trace.replay.runs.CdRunReplaySession;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

import static com.openggf.game.soniccd.special.CdSpecialStageCamera.HORIZON;
import static com.openggf.game.soniccd.special.CdSpecialStageScreen.WIDTH;

/**
 * Measures the two projections and the age of the pictures in an actual CD run.
 * The comparisons use the generated trace, object positions and published buffers.
 * No recorded coordinates enter either projection.
 */
final class CdLookMeasurements {
    private static final int[] MARGINS = {72, 136, 272};
    private static final int WIDE = 800;
    private static final int MARGIN = (WIDE - WIDTH) / 2;
    private static final int[] COLUMNS = {0, 64, 128, 192, 255};
    // ObjUFO (scddisasm/src/Special Stage/Objects/UFO/Main.asm:148-163) writes Z after projecting.
    private static final int RISE = 0x140 / 8;

    private final Residual floor = new Residual(), shadow = new Residual(), ufo = new Residual();
    private final Residual current = new Residual(), shown = new Residual();
    private final Residual hits = new Residual(), map = new Residual();
    private final int[] cut = new int[3], hidden = new int[3];
    private int peakBucket, peakEntries, changes, spriteChanges, overflow;
    private final List<CdSpecialStageUfos.Ufo> suppressed = new ArrayList<>();
    private final List<Sprite> crossing = new ArrayList<>();
    private final CdSpecialStageSession game;
    private Update last, previous, older;

    // A flying UFO's mapping ends at its foot. Check the actual pieces four rows later,
    // including the UFOs that still have the previous shadow's NO_DRAW flag.
    private record Anchor(int x, int y, boolean visible) {
        // The largest frame (.Dist0_0) is 64 by 56 dots in both mappings under
        // MapSpr_UFORings and MapSpr_UFOShoes (scddisasm/src/Special Stage/Sub.asm:2710-2716).
        boolean contains(Sprite p) {
            int tile = p.tile() & 0x7ff;
            return tile >= 0x440 && tile < 0x516 && p.x() >= x - 32 && right(p) <= x + 32
                    && p.y() >= y - 56 && bottom(p) <= y;
        }
        boolean present(Sprite p) {
            return contains(p) && bottom(p) == y && p.x() <= x && right(p) >= x;
        }
    }

    private static final class Residual {
        int count;
        double sumSquares, max;

        void sample(CdSpecialStageCamera.Projection point, int x, int y) {
            if (!(point.depth() > 0)) throw new AssertionError("Behind the camera " + point);
            add(Math.hypot(point.x() - x, point.y() - y));
        }

        void add(double d) {
            if (!Double.isFinite(d)) throw new AssertionError("Non-finite distance");
            count++;
            sumSquares += d * d;
            max = Math.max(max, d);
        }

        double rms() { return Math.sqrt(sumSquares / count); }

        @Override public String toString() {
            return count == 0 ? "none" : String.format(Locale.ROOT, "%d/%.3f/%.3f", count, rms(), max);
        }
    }

    private record Update(int row, int number, CdSpecialStageView.State pose, byte[] image, byte[] art,
                          List<CdSpecialSprites.Entry> sprites, List<Anchor> expected, List<Anchor> targets) {
        Update(CdSpecialStageSession game) {
            this(game.frameCount(), game.stage().updates(), game.stage().view().capture(), game.stage().image().clone(),
                    game.stage().sonicArt.clone(), List.copyOf(game.stage().spriteEntries()), new ArrayList<>(), new ArrayList<>());
        }
        CdSpecialStageCamera camera() {
            return CdSpecialStageCamera.at(pose.cameraX(), pose.cameraY(), pose.cameraZ(), pose.yaw());
        }
    }

    CdLookMeasurements(CdSpecialStageSession game) {
        this.game = game;
        last = new Update(game);
    }

    static void recording(CdSpecialStageAssets assets, String name) throws IOException {
        Path directory = Path.of("src/test/resources/traces/scd/runs", name, "001-special");
        var game = new CdSpecialStageSession(assets, CdSpecialStageEntry.normal(0, 0), WIDE);
        var play = CdRunReplaySession.specialStageRows(directory, game, pad -> game.frame(pad, WIDE));
        var measure = new CdLookMeasurements(game);
        while (!game.ended()) {
            measure.frame(() -> play.accept(game.frameCount()));
            game.takeSounds();
        }
        measure.report(name);
    }

    void frame(Runnable step) {
        int phase = game.phase();
        boolean moving = !game.fadingIn();
        if (moving && phase == 0) before(game.stage());
        step.run();
        if (!moving) return;
        if (phase == 0) {
            older = previous;
            previous = last;
            last = new Update(game);
            projections(game.stage());
        }
        if (older != null) display(phase);
    }

    private void display(int phase) {
        int row = game.frameCount();
        if (!Arrays.equals(game.displayedFloor(), older.image())
                || older.row() > 0 && row - older.row() != 6 + phase) {
            throw new AssertionError("Wrong floor age at " + row);
        }
        var drawn = phase == 0 ? older : previous;
        if (!game.screen().spriteTable.equals(drawn.sprites())
                || !Arrays.equals(game.screen().tiles, 0xBC00, 0xBF00, drawn.art(), 0, 0x300)
                || drawn.row() > 0 && row - drawn.row() != 4 + (phase + 2) % 3) {
            throw new AssertionError("Wrong sprite age at " + row);
        }
        if (phase != 1) return;
        for (var anchor : previous.expected()) {
            if (game.wideSprites(WIDE).stream().anyMatch(anchor::present) != anchor.visible()) {
                String fault = anchor.visible() ? "Missing UFO" : "UFO behind the eye";
                throw new AssertionError(fault + " at " + anchor + " on frame " + row);
            }
        }
        if (!Arrays.equals(previous.image(), older.image())) changes++;
        if (!previous.sprites().equals(older.sprites())) spriteChanges++;
        var centre = game.screen().sprites.stream().filter(p -> right(p) > 0 && p.x() < WIDTH).toList();
        crossing.clear();
        int next = 0;
        for (var piece : game.wideSprites(WIDE)) {
            int right = right(piece);
            if (right > 0 && piece.x() < WIDTH) {
                if (next < centre.size() && piece.equals(centre.get(next))) next++;
                else if (previous.expected().stream().anyMatch(a -> a.visible && a.contains(piece))) crossing.add(piece);
                else throw new AssertionError("Extra piece in H32 at " + row + ": " + piece);
            }
            // DrawObject (scddisasm/src/Special Stage/Sub.asm:849-1155) tests the left edge of each piece.
            if (piece.x() > -32 && piece.x() < 320 || piece.y() >= 224 || bottom(piece) <= 0) continue;
            for (int i = 0; i < MARGINS.length; i++) {
                if (right > -MARGINS[i] && piece.x() < WIDTH + MARGINS[i]) cut[i]++;
            }
        }
        if (next != centre.size()) {
            throw new AssertionError("Wide sprite order changed H32 at " + row);
        }
    }

    /** Called on the sprite copy, after checking the age of the actual table in display(). */
    int smooth(CdLookFrame picture) {
        var eye = picture.eye;
        var pose = previous.pose();
        if (picture.tick.update() != previous.number() || Math.abs(picture.time * 20 - previous.number()) > 1e-5
                || (int) eye.x() != pose.cameraX() || (int) eye.y() != pose.cameraY()
                || eye.z() != pose.cameraZ() || eye.yaw() != older.pose().yaw()) {
            throw new AssertionError("Camera on sprite copy at " + game.frameCount() + " expected update " + previous.number()
                    + " at " + pose + " yaw " + older.pose().yaw() + ", got " + picture.time * 20 + " at " + eye);
        }
        int matched = 0;
        for (var anchor : previous.targets()) {
            if (game.wideSprites(WIDE).stream().noneMatch(anchor::present)) continue;
            if (picture.actors.stream().noneMatch(a -> a.kind() == CdLookFrame.Kind.UFO
                    && Math.hypot(a.x() - anchor.x(), a.y() - anchor.y()) < .01)) {
                throw new AssertionError("UFO moved on sprite copy at " + game.frameCount() + ": " + anchor);
            }
            matched++;
        }
        return matched;
    }

    private static int right(Sprite p) { return p.x() + 8 * ((p.size() >> 2 & 3) + 1); }
    private static int bottom(Sprite p) { return p.y() + 8 * ((p.size() & 3) + 1); }

    boolean crossing() { return !crossing.isEmpty(); }

    boolean covers(int x, int y) {
        return crossing.stream().anyMatch(p -> p.x() <= x && x < right(p) && p.y() <= y && y < bottom(p));
    }

    private static List<CdSpecialStageUfos.Ufo> objects(CdSpecialStage stage) {
        var all = new ArrayList<>(stage.ufos().ufos());
        if (stage.ufos().timeUfo() != null) all.add(stage.ufos().timeUfo());
        return all;
    }

    private void before(CdSpecialStage stage) {
        suppressed.clear();
        for (var target : objects(stage)) if (target.routine == 1 && target.drawDelay == 0
                && (target.sprite.flags & CdSpecialSprites.NO_DRAW) != 0) suppressed.add(target);
    }

    private void projections(CdSpecialStage stage) {
        var v = stage.view();
        var before = previous.pose();
        // GetGfxSines (scddisasm/src/Special Stage/Sub.asm:2580-2609) precedes the objects.
        var camera = new CdSpecialStageCamera(before.cameraX(), before.cameraY(), before.cameraZ() / 8.0,
                v.yawSin() / 256.0, v.yawCos() / 256.0);
        rays(camera, stage.trace());
        var ground = CdSpecialStageCamera.at(v.cameraX(), v.cameraY(), v.cameraZ(), before.yaw());
        var flying = CdSpecialStageCamera.at(v.cameraX(), v.cameraY(), before.cameraZ(), before.yaw());
        var now = last.camera();
        int[] bucket = new int[64];
        peakEntries = Math.max(peakEntries, stage.spriteEntries().size());
        for (var target : objects(stage)) {
            // ObjUFO_Main (scddisasm/src/Special Stage/Objects/UFO/Main.asm:196-235) still projects on the hit itself.
            boolean hit = target.routine == 2 && target.timer == 60;
            if (!target.alive || target.routine != 1 && !hit) continue;
            int x = target.x >> 16, y = target.y >> 16;
            long d = CdSpecialSprites.distance(stage.distanceTable(), v.cameraX(), v.cameraY(), x, y);
            peakBucket = Math.max(peakBucket, ++bucket[(int) (Math.min(d, 4095) / 64)]);
            var projected = flying.project(x, y, RISE);
            int sx = target.sprite.x - 128, sy = target.sprite.y - 128;
            if (hit) hits.sample(projected, sx, sy);
            // The eye is higher than the UFO. A foot above the horizon has gone behind
            // the eye, even when the previous shadow would still allow a draw.
            if (sy > 0 && sy < HORIZON && (sx < 0 || sx >= WIDTH)) {
                last.expected().add(new Anchor(sx, sy, false));
            }
            if (projected.depth() <= 0 || sy < 0 || sy >= 224) continue;
            if (sx > -MARGIN && sx < WIDTH + MARGIN) last.targets().add(new Anchor(sx, sy, true));
            if (suppressed.contains(target)) {
                for (int i = 0; i < MARGINS.length; i++) {
                    if (sx >= -MARGINS[i] && sx < WIDTH + MARGINS[i] && (sx < 0 || sx >= WIDTH)) hidden[i]++;
                }
                if (sx > -MARGIN && sx < WIDTH + MARGIN && (!stage.stageInactive() || sx < -32 || sx >= WIDTH + 32)) {
                    last.expected().add(new Anchor(sx, sy, true));
                }
                continue;
            }
            if (older == null || sx < 0 || sx >= WIDTH) continue;
            int floorY = target.shadow.y - 128;
            if (floorY >= HORIZON && floorY < 224) shadow.sample(ground.project(x, y, 0), sx, floorY);
            ufo.sample(projected, sx, sy);
            current.sample(now.project(x, y, RISE), sx, sy);
            shown.sample(older.camera().project(x, y, RISE), sx, sy);
        }
    }

    private void rays(CdSpecialStageCamera camera, CdStampTrace trace) {
        for (int line = 3; line < CdStampFloor.IMAGE_HEIGHT; line++) {
            int row = HORIZON + line;
            var left = camera.floor(0, row);
            var right = camera.floor(256, row);
            // A steep ray high in a jump can overflow the signed 5.11 step near the horizon.
            if (Math.abs(right.x() - left.x()) >= 4096 || Math.abs(right.y() - left.y()) >= 4096) {
                overflow++;
                continue;
            }
            for (int x : COLUMNS) {
                double mx = ((trace.x(line) << 8) + (short) trace.dx(line) * x & 0xffffff) / 2048.0;
                double my = ((trace.y(line) << 8) + (short) trace.dy(line) * x & 0xffffff) / 2048.0;
                if (mx >= 4096 || my >= 4096) continue;
                var ray = camera.floor(x, row);
                map.add(Math.hypot(ray.x() - mx, ray.y() - my));
                floor.sample(camera.project(mx, my, 0), x, row);
            }
        }
    }

    void report(String name) {
        System.out.printf("%s %d rows. Samples/RMS/max dots: map %s, floor %s, shadow %s, UFO %s (hits %s), "
                        + "current pose %s, displayed floor pose %s%n", name, game.frameCount(), map, floor, shadow, ufo, hits, current, shown);
        System.out.printf("First shown after 6 rows (floor, %d changes), 4 (sprites, %d changes). Overflow lines %d. Peak bucket %d/7, table %d/80. Outside DrawObject %s, shadow flag %s%n",
                changes, spriteChanges, overflow, peakBucket, peakEntries, Arrays.toString(cut), Arrays.toString(hidden));
        if (changes == 0 || spriteChanges == 0 || floor.count == 0 || shadow.count == 0 || ufo.count == 0
                || cut[0] == 0 || cut[2] <= cut[0] || hidden[2] == 0 || floor.max > 1
                || map.rms() > 1 || shadow.rms() > 2 || ufo.rms() > 2) {
            throw new AssertionError("CD projections or side coverage changed for " + name);
        }
    }
}
