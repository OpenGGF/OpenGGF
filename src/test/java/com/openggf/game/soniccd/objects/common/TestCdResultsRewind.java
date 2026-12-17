package com.openggf.game.soniccd.objects.common;

import com.openggf.game.GameServices;
import com.openggf.game.rewind.CompositeSnapshot;
import com.openggf.game.session.SessionManager;
import com.openggf.game.soniccd.CdDiscDataSource;
import com.openggf.game.soniccd.CdStagePayload;
import com.openggf.game.soniccd.CdTestMedia;
import com.openggf.game.soniccd.SonicCdGameModule;
import com.openggf.game.soniccd.SonicCdZoneRegistry;
import com.openggf.game.soniccd.level.CdLevel;
import com.openggf.physics.Direction;
import com.openggf.tests.HeadlessTestRunner;
import com.openggf.tools.HeadlessGameBoot;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The results sequence ({@code ObjResults}, Level/_Objects/Results/Main.asm:42-359) survives a full rewind restore
 * in each of its phases on a real Stardust Speedway act 1 load: the same rows in the same slots, one shared copy of
 * the bonus globals, the same tally and exactly one level clear ({@code ObjResults_NextLevel}, :277-345).
 */
class TestCdResultsRewind {
    /** Frames after the clear that each replay still compares, so a second clear would show. */
    private static final int AFTER_CLEAR = 30;

    @Test
    void restoreInEveryResultsPhaseReplaysTheSameSingleLevelClear() throws Exception {
        try (var disc = CdDiscDataSource.open(CdTestMedia.usaCue());
             var boot = new HeadlessGameBoot(320, 224)) {
            var payload = CdStagePayload.R71A;
            boot.boot(disc, new SonicCdGameModule(), SonicCdZoneRegistry.zoneIndex(payload),
                    SonicCdZoneRegistry.actIndex(payload));
            var camera = GameServices.camera();
            var sonic = camera.getFocusedSprite();
            var level = (CdLevel) GameServices.level().getCurrentLevel();
            var runner = new HeadlessTestRunner(sonic);
            for (int i = 0; i < 240 && level.flags().ctrlLocked; i++) runner.stepIdleFrames(1);
            assertFalse(level.flags().ctrlLocked);

            // Run past the act's signpost ($17) holding rings, so both bonuses tally; StartResults then spawns $3A
            // with its 16-frame delay (Level End/Main.asm:838-861).
            sonic.addRings(37);
            var post = level.getObjects().stream().filter(o -> o.objectId() == 0x17).findFirst().orElseThrow();
            sonic.setCentreX((short) (post.x() - 0x40));
            sonic.setCentreY((short) post.y());
            sonic.setDirection(Direction.RIGHT);
            camera.updatePosition(true);
            GameServices.level().getObjectManager().reset(camera.getX());
            for (int i = 0; i < 600 && rows().isEmpty(); i++) runner.stepFrame(false, false, false, true, false);
            assertEquals(1, rows().size(), "StartResults spawns one results object");

            // Forward run, ctrlLocked holding the player, with a full-registry capture at the first frame of each phase.
            var rewind = SessionManager.getCurrentGameplayMode().getRewindRegistry();
            List<List<Row>> forward = new ArrayList<>();
            Map<String, Integer> phaseFrame = new LinkedHashMap<>();
            Map<String, CompositeSnapshot> phaseSnapshot = new LinkedHashMap<>();
            int clearFrame = -1;
            for (int frame = 0; clearFrame < 0 || frame <= clearFrame + AFTER_CLEAR; frame++) {
                assertTrue(frame < 3000, "the results reach the next-level routine");
                String phase = phase(rows());
                if (phase != null && !phaseFrame.containsKey(phase)) {
                    phaseFrame.put(phase, frame);
                    phaseSnapshot.put(phase, rewind.capture());
                }
                forward.add(state());
                if (clearFrame < 0 && lead(rows()).bonuses().nextLevel) clearFrame = frame;
                runner.stepIdleFrames(1);
            }
            forward.add(state());
            assertEquals(List.of("delay", "waitPlc", "slide", "tally", "countdown", "cleared"),
                    List.copyOf(phaseFrame.keySet()));
            assertEquals(1, clears(forward), "forward play clears the act once");
            assertEquals(3, forward.getLast().size());

            // Latest phase first, then back to the initial delay twice: each resume must replay the forward run.
            List<String> order = new ArrayList<>(phaseFrame.keySet()).reversed();
            order.add("delay");
            for (String phase : order) {
                int start = phaseFrame.get(phase);
                rewind.restore(phaseSnapshot.get(phase));
                List<List<Row>> replay = new ArrayList<>();
                for (int frame = start; frame < forward.size(); frame++) {
                    replay.add(state());
                    assertSharedBonuses(phase);
                    if (frame + 1 < forward.size()) runner.stepIdleFrames(1);
                }
                assertEquals(forward.subList(start, forward.size()), replay, "resume from " + phase);
                assertEquals(phase.equals("cleared") ? 0 : 1, clears(replay),
                        "resume from " + phase + " clears the act once");
            }
        }
    }

    /** One results row: its slot, routine, timer, position, map frame, and the bonus globals and score it sees. */
    private record Row(int slot, int routine, int timer, int x, int screenY, int mapFrame,
                       int time, int ring, boolean nextLevel, int score) { }

    private static List<CdResults> rows() {
        return GameServices.level().getObjectManager().getActiveObjects().stream()
                .filter(CdResults.class::isInstance).map(CdResults.class::cast).toList();
    }

    private static List<Row> state() {
        int score = GameServices.gameState().getScore();
        return rows().stream().map(r -> new Row(r.getSlotIndex(), r.routine(), r.timer(), r.getX(), r.screenY(),
                r.lineFrame(), r.bonuses().time, r.bonuses().ring, r.bonuses().nextLevel, score)).toList();
    }

    /** The main object: map frame 0, the one ObjResults_Move sends on to the tally (.AtDestX, Results/Main.asm:183-187). */
    private static CdResults lead(List<CdResults> rows) {
        List<CdResults> leads = rows.stream().filter(r -> r.lineFrame() == 0).toList();
        assertEquals(1, leads.size(), "one main results object");
        return leads.getFirst();
    }

    private static String phase(List<CdResults> rows) {
        CdResults first = lead(rows);
        var bonuses = first.bonuses();
        if (bonuses.nextLevel) return "cleared";
        return switch (first.routine()) {
            case 0 -> "delay";
            case 2 -> "waitPlc";
            case 4 -> "slide";
            case 6 -> bonuses.time != 0 || bonuses.ring != 0 ? "tally" : "countdown";
            default -> null;
        };
    }

    /** Each line reads the same bonus globals after a restore, as they are one copy in RAM. */
    private static void assertSharedBonuses(String phase) {
        List<CdResults> rows = rows();
        var bonuses = lead(rows).bonuses();
        assertNotNull(bonuses, phase);
        for (CdResults row : rows) assertSame(bonuses, row.bonuses(), phase);
    }

    /** Rising edges of the next-level latch: each one is a call to {@code CdStageExit.actCleared}. */
    private static int clears(List<List<Row>> frames) {
        int clears = 0;
        boolean was = latched(frames.getFirst());
        for (List<Row> rows : frames) {
            boolean now = latched(rows);
            if (now && !was) clears++;
            was = now;
        }
        return clears;
    }

    private static boolean latched(List<Row> rows) {
        return rows.stream().anyMatch(Row::nextLevel);
    }
}
