package com.openggf.stageplay.runtime;

import com.openggf.camera.Camera;
import com.openggf.game.GameModule;
import com.openggf.game.ModApi;
import com.openggf.game.session.EngineServices;
import com.openggf.game.session.GameplaySessionFactory;
import com.openggf.level.Level;
import com.openggf.level.render.LevelFloorScanner;
import com.openggf.level.render.PlaneRasterizer;
import com.openggf.physics.Direction;
import com.openggf.sprites.NativePositionOps;
import com.openggf.sprites.art.SpriteArtSet;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.sprites.playable.PlayablePlacementProfile;
import com.openggf.sprites.playable.PlayablePuppet;
import com.openggf.sprites.playable.route.NativeRouteSteering;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;

/**
 * Supported isolated terrain-rehearsal facade for directed creator travel over loaded ROM terrain.
 * Encapsulates floor strip scanning, foreground view clearance checks, native standing support
 * probes, isolated {@link PlayablePuppet} physics, and native route steering under fixed budgets
 * without exposing internal session, collision, rasterizer, or puppet types.
 */
@ModApi
public final class TerrainRehearsal implements AutoCloseable {
    private static final int WINDOW = 2048, MAX_WINDOWS = 18, MAX_PROPOSALS = 36;
    private static final int MIN_WIDTH = 184, MIN_HEIGHT = 16, MIN_FEET_ROW = 16, MAX_DESTINATIONS = 128;
    private static final int LEG_LIMIT = 360, SETTLE_ROWS = 12, SOAK_ROWS = 30;
    private static final int TICK_BUDGET = 16_000, SENSOR_BUDGET = 2_000_000;

    @ModApi
    public record Site(int x, int y, int floorY) { }

    @ModApi
    public record Sample(double x, double y, int xSpeed, int groundSpeed, boolean grounded,
            boolean airborne, int angle, boolean flipX, boolean flipY, int animation,
            int mappingFrame, int yRadius) { }

    @ModApi
    public static final class Snapshot {
        private final TerrainRehearsal owner;
        private final PlayablePuppet.Snapshot puppet;
        private final int arrived, frame, legRows, settled, stuck;

        private Snapshot(TerrainRehearsal owner) {
            this.owner = owner;
            this.puppet = owner.puppet.capture();
            this.arrived = owner.arrived;
            this.frame = owner.frame;
            this.legRows = owner.legRows;
            this.settled = owner.settled;
            this.stuck = owner.stuck;
        }
    }

    private final NativeRouteSteering.Settings motion = new NativeRouteSteering.Settings(
            NativeRouteSteering.TravelSpeed.RUN, NativeRouteSteering.EndingAction.HARD_STOP);
    private final PlayablePuppet puppet;
    private final List<Site> sites;
    private final int destinations;
    private final int width, height, feetRow;
    private final int corridorLeft, corridorWidth;
    private int arrived, frame, legRows, settled, stuck;
    private boolean closed;

    private TerrainRehearsal(PlayablePuppet puppet, List<Site> sites, int destinations,
            int width, int height, int feetRow, int corridorLeft, int corridorWidth) {
        this.puppet = puppet;
        this.sites = List.copyOf(sites);
        this.destinations = destinations;
        this.width = width;
        this.height = height;
        this.feetRow = feetRow;
        this.corridorLeft = corridorLeft;
        this.corridorWidth = corridorWidth;
    }

    /** Discovers and qualifies a bounded multi-stop corridor over real loaded ROM terrain. */
    public static TerrainRehearsal prepare(Level terrain, GameModule module, int zone, int act,
            SpriteArtSet art, int nearX, int nearY, int destinations, int width, int height, int feetRow) {
        if (terrain == null) throw new IllegalStateException("section has no loaded native terrain");
        Objects.requireNonNull(module, "module");
        Objects.requireNonNull(art, "art");
        if (destinations < 1 || destinations > MAX_DESTINATIONS)
            throw new IllegalArgumentException("destinations must be in 1.." + MAX_DESTINATIONS + ": " + destinations);
        if (width < MIN_WIDTH || width > WINDOW)
            throw new IllegalArgumentException("width must be in " + MIN_WIDTH + ".." + WINDOW + ": " + width);
        if (height < MIN_HEIGHT)
            throw new IllegalArgumentException("height must be >= " + MIN_HEIGHT + ": " + height);
        if (feetRow < MIN_FEET_ROW || feetRow > height)
            throw new IllegalArgumentException("feetRow must be in " + MIN_FEET_ROW + ".." + height + ": " + feetRow);
        int size = terrain.getBlockPixelSize();
        int right = Math.min(Short.MAX_VALUE - width, Math.min(terrain.getMaxX() + 320,
                terrain.getLayerWidthBlocks(PlaneRasterizer.FOREGROUND) * size));
        int bottom = Math.min(Short.MAX_VALUE - height, Math.min(terrain.getMaxY() + height,
                terrain.getLayerHeightBlocks(PlaneRasterizer.FOREGROUND) * size));
        int left = Math.max(0, terrain.getMinX()), top = Math.max(0, terrain.getMinY());
        if (right - left < width || bottom - top < feetRow)
            throw new IllegalStateException("native terrain is too small for a section corridor");
        var collision = GameplaySessionFactory.createCollisionOnlyLevel(module, terrain, zone, act, EngineServices.current());
        var profile = PlayablePlacementProfile.capture(module, collision, "sonic", 0);
        int[] budget = {0, 0};
        var footing = new StageplayGroundSurvey.FootingProbe(collision, () -> {
            if (++budget[0] > SENSOR_BUDGET) throw new IllegalStateException("section native support search budget exhausted");
        }, profile);
        var windows = new LinkedHashSet<List<Integer>>();
        var xs = new LinkedHashSet<Integer>();
        xs.add(clamp(nearX - width / 2, left, Math.max(left, right - WINDOW)));
        int stride = Math.max(1, WINDOW - width);
        for (int x = left; x < right && xs.size() < MAX_WINDOWS; x += stride)
            xs.add(Math.min(x, Math.max(left, right - WINDOW)));
        int[] ys = {clamp(nearY - feetRow - 128, top, Math.max(top, bottom - WINDOW)),
                top + Math.max(0, bottom - top - WINDOW) / 2, Math.max(top, bottom - WINDOW)};
        outer:
        for (int y : ys) {
            for (int x : xs) {
                if (windows.size() >= MAX_WINDOWS) break outer;
                windows.add(List.of(x, y));
            }
        }
        int proposals = 0, scanned = 0;
        String refusal = "no continuous native floor with room for typing";
        for (List<Integer> window : windows) {
            if (++scanned > MAX_WINDOWS) break;
            for (int stripWidth : new int[] {1280, 960, 640, width}) {
                var stages = LevelFloorScanner.stages(terrain, window.get(0), window.get(1),
                        Math.min(right, window.get(0) + WINDOW), Math.min(bottom, window.get(1) + WINDOW),
                        stripWidth, 120, 48);
                for (int index : sampleIndices(stages.size())) {
                    if (++proposals > MAX_PROPOSALS)
                        throw new IllegalStateException("section corridor search exhausted: " + refusal);
                    var stage = stages.get(index);
                    var sites = sites(terrain, stage, footing, profile, destinations, width, feetRow);
                    if (sites.isEmpty()) { refusal = "native support or clear typing view rejected the corridor"; continue; }
                    var first = sites.getFirst();
                    var puppet = PlayablePuppet.createNativeWorldProbe(terrain, module, zone, act, module,
                            "sonic", art, first.x(), first.y(), 0, true, false);
                    var route = new TerrainRehearsal(puppet, sites, destinations, width, height, feetRow,
                            stage.x(), stage.width());
                    boolean accepted = false;
                    try {
                        for (int i = 0; i < SOAK_ROWS; i++) { chargeTick(budget); puppet.tick(false, false, false, route.frame++); }
                        if (!settled(puppet.sample(), first)) { refusal = "native entry did not settle"; continue; }
                        Snapshot start = route.capture();
                        boolean good = true;
                        for (int goal = 1; goal <= destinations && good; goal++) {
                            boolean reached = false;
                            for (int tick = 0; tick < LEG_LIMIT && !reached; tick++) {
                                chargeTick(budget); reached = route.advance();
                            }
                            if (!reached) { refusal = "native travel did not reach destination " + goal; good = false; break; }
                            for (int tick = 0; tick < SOAK_ROWS; tick++) {
                                chargeTick(budget); puppet.tick(false, false, false, route.frame++);
                                if (!settled(puppet.sample(), sites.get(goal))) { good = false; refusal = "native destination drifted"; break; }
                            }
                        }
                        if (!good) continue;
                        route.restore(start);
                        accepted = true;
                        return route;
                    } catch (IllegalStateException rejected) {
                        refusal = rejected.getMessage();
                        if (budget[1] >= TICK_BUDGET) throw rejected;
                    } finally {
                        if (!accepted) route.close();
                    }
                }
            }
        }
        throw new IllegalStateException("no qualified section corridor in " + scanned + " bounded windows: " + refusal);
    }

    public List<Site> sites() { return sites; }
    public int arrived() { return arrived; }
    public int nativeTicks() { return frame; }
    public int settled() { return settled; }
    public boolean isClosed() { return closed; }

    public Sample sample() {
        var s = puppet.sample();
        return new Sample(s.x(), s.y(), s.xSpeed(), s.groundSpeed(), s.onGround(), s.airborne(),
                s.angle(), s.flipX(), s.flipY(), s.animation(), s.mappingFrame(), s.yRadius());
    }

    /** Advances exactly one private native row toward the next destination. */
    public boolean advance() {
        requireOpen();
        if (arrived >= destinations) throw new IllegalStateException("section route is already complete");
        Site goal = sites.get(arrived + 1);
        var before = puppet.sample();
        int direction = NativeRouteSteering.direction(before.x(), before.xSpeed(), before.groundSpeed(), before.runAccel(),
                before.runDecel(), before.friction(), before.maxSpeed(), before.slopeImpulse(), before.airborne(),
                goal.x(), 1, motion, false, 1);
        boolean jump = stuck == 20 && before.onGround() && Math.abs(before.x() - goal.x()) > 12;
        puppet.tick(direction < 0, direction > 0, jump, frame++);
        var after = puppet.sample();
        stuck = Math.abs(after.x() - before.x()) < .125 && Math.abs(after.x() - goal.x()) > 12 ? stuck + 1 : 0;
        if (stuck > 48) throw new IllegalStateException("native section travel is blocked");
        if (++legRows > LEG_LIMIT || after.y() > goal.floorY() + height
                || after.x() < sites.getFirst().x() - 64 || after.x() > sites.getLast().x() + 64)
            throw new IllegalStateException("native section travel exceeded its qualified corridor");
        settled = settled(after, goal) ? settled + 1 : 0;
        if (settled < SETTLE_ROWS) return false;
        arrived++;
        legRows = settled = stuck = 0;
        return true;
    }

    public Snapshot capture() { requireOpen(); return new Snapshot(this); }

    public void restore(Snapshot snapshot) {
        requireOpen();
        if (snapshot == null || snapshot.owner != this)
            throw new IllegalArgumentException("Section checkpoint belongs to another route");
        puppet.restore(snapshot.puppet);
        arrived = snapshot.arrived; frame = snapshot.frame; legRows = snapshot.legRows;
        settled = snapshot.settled; stuck = snapshot.stuck;
    }

    /** Applies the sampled native pose to the live main player and freezes the camera over the corridor. */
    public void present(AbstractPlayableSprite player, Camera camera) {
        requireOpen();
        Objects.requireNonNull(player, "player");
        Objects.requireNonNull(camera, "camera");
        var sample = puppet.sample();
        player.setRolling(false);
        player.setAir(sample.airborne());
        player.setOnObject(false);
        player.setObjectControlled(true);
        player.setObjectMappingFrameControl(true);
        NativePositionOps.writeXPosResetSubpixel(player, (int) Math.round(sample.x()));
        NativePositionOps.writeYPosResetSubpixel(player, (int) Math.round(sample.y()));
        player.setXSpeed((short) 0); player.setYSpeed((short) 0); player.setGSpeed((short) 0);
        player.setAngle((byte) sample.angle());
        player.setDirection(sample.flipX() ? Direction.LEFT : Direction.RIGHT);
        player.setAnimationId(sample.animation());
        player.setMappingFrame(sample.mappingFrame());
        player.setRenderFlips(sample.flipX(), sample.flipY());
        player.setHidden(false);
        player.setRenderFlagOnScreen(true);
        player.updateSensors(player.getX(), player.getY());
        camera.setX((short) clamp((int) Math.round(sample.x()) - width / 2,
                corridorLeft, corridorLeft + corridorWidth - width));
        camera.setY((short) ((int) Math.round(sample.y()) + sample.yRadius() - feetRow));
        camera.setFrozen(true);
    }

    private void requireOpen() { if (closed) throw new IllegalStateException("Section route is closed"); }

    @Override
    public void close() {
        if (!closed) { closed = true; puppet.close(); }
    }

    private static List<Site> sites(Level terrain, LevelFloorScanner.Stage stage,
            StageplayGroundSurvey.FootingProbe footing, PlayablePlacementProfile profile,
            int destinations, int width, int feetRow) {
        int margin = Math.max(92, stage.width() >= 640 ? width / 2 : 128);
        int span = stage.width() - 2 * margin;
        if (span < 0) return List.of();
        int[] floorArr = stage.floor();
        var sites = new ArrayList<Site>();
        for (int i = 0; i <= destinations; i++) {
            int x = stage.x() + margin + (int) ((long) span * i / destinations);
            int centerIdx = x - stage.x();
            if (centerIdx < 0 || centerIdx >= floorArr.length) return List.of();
            int floor = floorArr[centerIdx];
            var seed = footing.near(x, floor - profile.yRadius());
            if (seed == null || !footing.exact(x, seed.y())) return List.of();
            int low = Integer.MAX_VALUE, high = Integer.MIN_VALUE;
            for (int dx = -40; dx <= 88; dx += 4) {
                int probeIdx = centerIdx + dx;
                if (probeIdx < 0 || probeIdx >= floorArr.length) return List.of();
                var support = footing.near(x + dx, floorArr[probeIdx] - profile.yRadius());
                if (support == null || Math.min(support.angle(), 256 - support.angle()) > 8) return List.of();
                low = Math.min(low, support.surfaceY()); high = Math.max(high, support.surfaceY());
            }
            if (high - low > 8 || seed.surfaceY() < feetRow
                    || !clearView(terrain, clamp(x - width / 2, stage.x(), stage.x() + stage.width() - width),
                            seed.surfaceY() - feetRow, width, feetRow)) return List.of();
            sites.add(new Site(x, seed.y(), seed.surfaceY()));
        }
        return sites;
    }

    private static boolean clearView(Level terrain, int x, int y, int width, int feetRow) {
        int[] pixels = PlaneRasterizer.rasterize(terrain,
                (layer, pattern, layoutX) -> pattern >= 0 && pattern < terrain.getPatternCount() ? terrain.getPattern(pattern) : null,
                PlaneRasterizer.FOREGROUND, x, y, width, feetRow - 8, 0);
        int clear = 0, total = 0;
        for (int row = 0; row < feetRow - 8; row += 8) for (int col = 0; col < width; col += 8) {
            total++;
            if ((pixels[row * width + col] >>> 24) == 0) clear++;
        }
        return clear * 2 >= total;
    }

    private static void chargeTick(int[] budget) {
        if (++budget[1] > TICK_BUDGET) throw new IllegalStateException("section native rehearsal tick budget exhausted");
    }

    private static int clamp(int value, int low, int high) { return Math.max(low, Math.min(high, value)); }

    private static int[] sampleIndices(int size) {
        return size == 0 ? new int[0] : java.util.stream.IntStream.of(0, size / 2, size - 1).distinct().toArray();
    }

    private static boolean settled(PlayablePuppet.Observation sample, Site goal) {
        return sample.onGround() && Math.abs(sample.x() - goal.x()) <= 6 && Math.abs(sample.y() - goal.y()) <= 4
                && Math.abs(sample.xSpeed()) <= 64 && Math.abs(sample.groundSpeed()) <= 64;
    }
}
