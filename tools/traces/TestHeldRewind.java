package com.openggf.tests;

import com.openggf.GameLoop;
import com.openggf.configuration.SonicConfiguration;
import com.openggf.game.GameServices;
import com.openggf.game.session.SessionManager;
import com.openggf.game.soniccd.CdDiscDataSource;
import com.openggf.game.soniccd.CdStagePayload;
import com.openggf.game.soniccd.CdTestMedia;
import com.openggf.game.soniccd.SonicCdGameModule;
import com.openggf.game.soniccd.SonicCdZoneRegistry;
import com.openggf.level.objects.AbstractObjectInstance;
import com.openggf.level.objects.ObjectInstance;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.tools.HeadlessGameBoot;
import com.openggf.trace.TraceCharacterState;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Exercise recording, holding and releasing the rewind key in the live game loop.
 * Origin: December 2026 beta sweep. A normal chase in R31A failed while recording
 * a snapshot even though direct restores at selected checkpoints had passed.
 *
 * Copy to src/test/java/com/openggf/tests in a disposable checkout. Supply
 * held.stages as comma-separated game:zone:act (zero based) or disc program names.
 * Defaults use the ten-second act allowance. Supply held.budget=unlimited for
 * longer trials and held.wait to delay the same run and jump sequence by
 * a whole number of opening ticks. Tests need the corresponding local media. No movie is required.
 * Use held.branch=true to compare changing course after rewind to a separate start,
 * then reverse across that decision again. This option needs 119 consecutive updates.
 * Each saved row is an observation of the original run, never written into the game.
 */
class TestHeldRewind {
    private record Contact(String type, int slot, boolean removed, boolean managed) {
        static Contact read(ObjectInstance object) {
            if (object == null) return null;
            int slot = object instanceof AbstractObjectInstance a ? a.getSlotIndex() : -1;
            return new Contact(object.getClass().getName(), slot, object.isDestroyed(),
                    GameServices.level().getObjectManager().getActiveObjects().contains(object));
        }
    }

    private record Actor(TraceCharacterState state, int rings, Contact ride, Contact latch,
                         int interact, int objectId, boolean released) {
        static Actor read(AbstractPlayableSprite player) {
            return new Actor(TraceCharacterState.fromSprite(player), player.getRingCount(),
                    Contact.read(GameServices.level().getObjectManager().getRidingObject(player)),
                    // A released contact keeps its slot and ID. The discarded instance may no
                    // longer exist on restore. Always check the separate active ride above.
                    player.isLatchedSolidObjectReleased() ? null : Contact.read(player.getLatchedSolidObjectInstance()),
                    player.getInteractSlotIndex(), player.getLatchedSolidObjectId(), player.isLatchedSolidObjectReleased());
        }

        boolean sameMovement(Actor other) {
            var a = state;
            var b = other.state;
            return rings == other.rings && a.present() == b.present()
                    && a.x() == b.x() && a.y() == b.y() && a.xSub() == b.xSub() && a.ySub() == b.ySub()
                    && a.xSpeed() == b.xSpeed() && a.ySpeed() == b.ySpeed() && a.gSpeed() == b.gSpeed()
                    && a.angle() == b.angle() && a.groundMode() == b.groundMode()
                    && a.air() == b.air() && a.rolling() == b.rolling()
                    && a.routine() == b.routine() && a.statusByte() == b.statusByte();
        }
    }

    private record Row(int cameraX, int cameraY, List<Actor> actors) {
        static Row read() {
            var camera = GameServices.camera();
            var actors = new ArrayList<Actor>();
            actors.add(Actor.read(camera.getFocusedSprite()));
            for (var partner : GameServices.sprites().getSidekicks()) actors.add(Actor.read(partner));
            return new Row(camera.getX(), camera.getY(), List.copyOf(actors));
        }

        boolean sameMovement(Row other) {
            if (actors.size() != other.actors.size()) return false;
            for (int i = 0; i < actors.size(); i++) {
                if (!actors.get(i).sameMovement(other.actors.get(i))) return false;
            }
            return true;
        }
    }

    private static final class Differences {
        private int total;
        private int motion;
        private int camera;

        void compare(String stage, String direction, int frame, Row expected) {
            assertNotNull(expected, "no original update " + frame);
            var actual = Row.read();
            if (actual.equals(expected)) return;
            boolean log = total++ == 0;
            if (!actual.sameMovement(expected) && motion++ == 0) log = true;
            if ((actual.cameraX != expected.cameraX || actual.cameraY != expected.cameraY) && camera++ == 0) log = true;
            if (log) System.out.printf("DIFF %s %s %d expected=%s actual=%s%n", stage, direction, frame, expected, actual);
        }
    }

    private static final class Controls {
        private final GameLoop loop;
        private final int rightKey = GameServices.configuration().getInt(SonicConfiguration.RIGHT);
        private final int jumpKey = GameServices.configuration().getInt(SonicConfiguration.JUMP);
        private final int rewindKey = GameServices.configuration().getInt(SonicConfiguration.LIVE_REWIND_KEY);
        private boolean right;
        private boolean jump;

        Controls(GameLoop loop) {
            this.loop = loop;
        }

        private final int waitTicks = Integer.getInteger("held.wait", 0);

        void play(int tick) {
            tick -= waitTicks;
            boolean nextRight = !Boolean.getBoolean("held.idle") && tick > 10;
            boolean nextJump = nextRight && tick % 83 >= 56 && tick % 83 < 70;
            if (right != nextRight) loop.getInputHandler().handleKeyEvent(rightKey, nextRight ? 1 : 0);
            if (jump != nextJump) loop.getInputHandler().handleKeyEvent(jumpKey, nextJump ? 1 : 0);
            right = nextRight;
            jump = nextJump;
            loop.step();
        }

        void rewind(boolean pressed) {
            loop.getInputHandler().handleKeyEvent(rewindKey, pressed ? 1 : 0);
        }
    }

    static Stream<String> stages() {
        return Arrays.stream(System.getProperty("held.stages", "sonic2:0:0").split(","))
                .map(String::trim);
    }

    private static GameLoop start(HeadlessGameBoot boot, CdDiscDataSource disc, String stage) throws Exception {
        if (disc != null) {
            var id = CdStagePayload.valueOf(stage);
            return boot.boot(disc, new SonicCdGameModule(),
                    SonicCdZoneRegistry.zoneIndex(id), SonicCdZoneRegistry.actIndex(id));
        }
        String[] parts = stage.split(":");
        assertEquals(3, parts.length, "expected game:zone:act");
        String game = parts[0];
        if (game.equals("kis2")) {
            var config = GameServices.configuration();
            config.setSessionOverride(SonicConfiguration.MAIN_CHARACTER_CODE, "knuckles");
            config.setSessionOverride(SonicConfiguration.KNUCKLES_IN_SONIC_2_ROM,
                    System.getProperty("kis2.rom.path"));
            GameServices.rom().reloadCatalogue();
            game = "sonic2";
        }
        var loop = boot.boot(Path.of(System.getProperty(game + ".rom.path")),
                Integer.parseInt(parts[1]), Integer.parseInt(parts[2]));
        if (parts[0].equals("kis2")) {
            assertTrue(GameServices.camera().getFocusedSprite().getClass().getSimpleName().contains("Knuckles"),
                    "lock-on selection must start as Knuckles");
        }
        return loop;
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("stages")
    void holdAndRelease(String stage) throws Exception {
        System.out.println("START " + stage);
        if (Boolean.getBoolean("held.branch")) changeCourse(stage);
        else play(stage, game -> probe(game, stage));
    }

    private static void play(String stage, java.util.function.Consumer<GameLoop> sample) throws Exception {
        try (var disc = stage.startsWith("R") ? CdDiscDataSource.open(CdTestMedia.usaCue()) : null;
             var boot = new HeadlessGameBoot(320, 224)) {
            var loop = start(boot, disc, stage);
            var config = GameServices.configuration();
            config.setSessionOverride(SonicConfiguration.LIVE_REWIND_ENABLED, true);
            config.setSessionOverride(SonicConfiguration.REWIND_BUDGET_SCOPE, "act");
            config.setSessionOverride(SonicConfiguration.REWIND_BUDGET_SECONDS,
                    System.getProperty("held.budget", "10"));
            sample.accept(loop);
        } finally {
            var config = GameServices.configuration();
            config.clearSessionOverride(SonicConfiguration.LIVE_REWIND_ENABLED);
            config.clearSessionOverride(SonicConfiguration.REWIND_BUDGET_SCOPE);
            config.clearSessionOverride(SonicConfiguration.REWIND_BUDGET_SECONDS);
            if (stage.startsWith("kis2:")) {
                config.clearSessionOverride(SonicConfiguration.MAIN_CHARACTER_CODE);
                config.clearSessionOverride(SonicConfiguration.KNUCKLES_IN_SONIC_2_ROM);
            }
        }
    }

    private record Point(int frame, Row actors) {
        static Point read() {
            return new Point(SessionManager.getCurrentGameplayMode().getRewindController().currentFrame(),
                    Row.read());
        }
    }

    private static void alternate(Controls controls, int tick, int cut) {
        // Let go of both buttons for 50 ticks, then return to the original schedule.
        controls.play(tick > cut && tick <= cut + 50 ? 0 : tick);
    }

    private static void changeCourse(String stage) throws Exception {
        final int end = Integer.getInteger("held.length", 915);
        final int cut = end - 83;
        final int start = end - 118;
        assertTrue(start > 0 && !Boolean.getBoolean("held.idle"));
        var control = new HashMap<Integer, Point>();
        play(stage, game -> {
            var keys = new Controls(game);
            for (int t = 1; t <= end; t++) {
                alternate(keys, t, cut);
                if (t >= start) control.put(t, Point.read());
            }
        });
        play(stage, game -> {
            var keys = new Controls(game);
            var history = new HashMap<Integer, Point>();
            int changed = 0;
            for (int t = 1; t <= end; t++) {
                keys.play(t);
                if (t < start) continue;
                var now = Point.read();
                history.put(t, now);
                if (t > start) assertEquals(history.get(t - 1).frame + 1, now.frame, "window interrupted at " + t);
                if (t <= cut) assertEquals(control.get(t), now, "different prefix at " + t);
                else if (!now.actors.sameMovement(control.get(t).actors)) changed++;
            }
            System.out.printf("BRANCH %s end=%d cut=%d changed=%d%n", stage, end, cut, changed);
            assertTrue(changed > 0, "the alternate controls did not change movement");
            // Cross the change on the second pass and test a single tap at the end.
            for (int n : new int[] {83, 118, 1}) {
                keys.rewind(true);
                try {
                    for (int t = end - 1; t >= end - n; t--) {
                        game.step();
                        assertEquals(history.get(t), Point.read(), "back " + n + " at " + t);
                    }
                } finally {
                    keys.rewind(false);
                }
                for (int t = end - n + 1; t <= end; t++) {
                    alternate(keys, t, cut);
                    var now = Point.read();
                    assertEquals(control.get(t), now, "resume " + n + " at " + t);
                    history.put(t, now);
                }
                System.out.printf("CHANGED_OK %s depth=%d end=%d%n", stage, n, end);
            }
        });
    }

    private static void probe(GameLoop loop, String stage) {
        int length = Integer.getInteger("held.length", 915);
        int depth = Integer.getInteger("held.depth", 519);
        assertTrue(depth > 0 && length > depth);
        var mode = SessionManager.getCurrentGameplayMode();
        var controls = new Controls(loop);
        var trail = new HashMap<Integer, Row>();
        var ticks = new HashMap<Integer, Integer>();
        var driver = mode.getRewindController();
        int startX = GameServices.camera().getFocusedSprite().getCentreX() & 0xFFFF;
        int furthest = startX;
        int boundaries = 0;
        int last = -1;
        int tick = 0;
        try {
            for (tick = 1; tick <= length; tick++) {
                controls.play(tick);
                assertSame(mode, SessionManager.getCurrentGameplayMode(), "gameplay session changed");
                var current = mode.getRewindController();
                if (current == null) continue;
                int n = current.currentFrame();
                if (current != driver || n < last) {
                    if (last >= 0) boundaries++;
                    trail.clear();
                    ticks.clear();
                    driver = current;
                }
                last = n;
                var row = Row.read();
                trail.put(n, row);
                ticks.put(n, tick);
                furthest = Math.max(furthest, row.actors.getFirst().state.x() & 0xFFFF);
            }
        } finally {
            System.out.printf("REC %s tick=%d end=%d boundaries=%d startX=%d maxX=%d mode=%s%n",
                    stage, tick - 1, last, boundaries, startX, furthest, loop.getCurrentGameMode());
        }
        assertNotNull(driver, "no rewind controller");
        int end = driver.currentFrame();
        assertTrue(end - driver.earliestAvailableFrame() > depth,
                () -> "need a longer uninterrupted run, last recorded update " + end);
        var reverse = new Differences();
        controls.rewind(true);
        int count = 0;
        try {
            while (count < depth) {
                int before = driver.currentFrame();
                loop.step();
                count++;
                int now = driver.currentFrame();
                assertEquals(before - 1, now, "normal speed held rewind");
                reverse.compare(stage, "back", now, trail.get(now));
            }
        } finally {
            controls.rewind(false);
        }
        assertEquals(depth, end - driver.currentFrame(), "held depth");
        var resume = new Differences();
        int pauses = 0;
        while (driver.currentFrame() < end && pauses < 10) {
            int before = driver.currentFrame();
            int next = before + 1;
            assertTrue(ticks.containsKey(next), "missing original input " + next);
            controls.play(ticks.get(next));
            int now = driver.currentFrame();
            if (now == before) {
                pauses++;
                continue;
            }
            assertEquals(next, now, "update after release");
            resume.compare(stage, "resume", now, trail.get(now));
        }
        System.out.printf("HELD %s depth=%d back=%d resumed=%d motion=%d camera=%d pauses=%d final=%d%n",
                stage, count, reverse.total, resume.total, reverse.motion + resume.motion,
                reverse.camera + resume.camera, pauses, driver.currentFrame());
        assertEquals(end, driver.currentFrame(), "failed to resume");
        assertEquals(0, pauses, "unexpected pause on release");
        assertEquals(0, reverse.total + resume.total, "replayed state differs");
    }
}
