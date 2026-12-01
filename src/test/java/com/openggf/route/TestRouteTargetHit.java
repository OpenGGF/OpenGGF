package com.openggf.route;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class TestRouteTargetHit {
    private static final ObjectTarget TARGET = ObjectTarget.typed("SyntheticBoss", Capability.HIT_POINTS);

    @Test
    void qualifiesOnlyAnObservedChangeOnTheSameLiveInstance() {
        var hit = new RouteGoal.TargetHit(TARGET, Optional.empty());
        var before = sample(1, List.of(object(1, 10, 3, false, "")));
        assertTrue(hit.achieved(before, sample(1, List.of(object(1, 10, 2, false, "")))));
        assertTrue(hit.achieved(before, sample(1, List.of(object(1, 10, 3, true, "")))));
        assertFalse(hit.achieved(before, sample(1, List.of(object(2, 10, 1, true, "")))));
        assertFalse(hit.achieved(before, sample(1, List.of(object(1, 10, -1, false, "")))));
        assertFalse(hit.achieved(before, sample(1, List.of(object(1, 10, 4, false, "")))));
        assertFalse(hit.achieved(before, sample(1, List.of())));
        assertFalse(hit.achieved(sample(1, List.of()), before));
        assertFalse(hit.achieved(before, sample(2, List.of(object(1, 10, 0, true, "")))));
        assertFalse(hit.achieved(before, before));
    }

    @Test
    void namedPhaseRequiresAnEdgeAndSurvivesEncoding() throws Exception {
        var hit = new RouteGoal.TargetHit(TARGET, Optional.of("pressed"));
        var before = sample(1, List.of(object(1, 10, -1, false, "ready")));
        var pressed = sample(1, List.of(object(1, 10, -1, false, "pressed")));
        assertTrue(hit.achieved(before, pressed));
        assertFalse(hit.achieved(pressed, pressed));
        assertFalse(hit.achieved(before, sample(1, List.of(object(1, 10, -1, false, "opening")))));
        var program = GoalProgram.of(Guard.NONE, Leg.of("switch", hit, 100));
        assertEquals(program, RouteCodec.parseGoals(RouteCodec.formatGoals(program)));
    }

    @Test
    void plannerStopsAtOneHitAndColdReplayChecksIt() {
        var world = SyntheticRouteWorlds.flat().withBoss(80, 3);
        var goals = GoalProgram.of(Guard.NONE, RouteGoals.hit("one hit", TARGET, 300));
        var task = new RouteTask.Author(SyntheticRouteWorlds.launch(), InputTape.empty(), goals, SearchBudget.encounter());
        var planner = new RoutePlanner(world);
        var solved = assertInstanceOf(PlanResult.Solved.class, planner.plan(task, Cancellation.NONE));
        var again = assertInstanceOf(PlanResult.Solved.class, planner.plan(task, Cancellation.NONE));
        assertEquals(solved.route().tape(), again.route().tape());
        var replay = new RouteReplay(world);
        assertInstanceOf(ReplayResult.Passed.class, replay.replay(solved.route(), Cancellation.NONE));
        try (var playback = replay.open(solved.route())) {
            var end = playback.stepTo(playback.size());
            assertEquals(2, TARGET.resolve(end, PlayerSlot.P1).orElseThrow().hitsRemaining());
        }
    }

    private static ObjectView object(int generation, int x, int hp, boolean defeated, String phase) {
        return new ObjectView(new InstanceKey(1, 4, generation, 0, 0, "test"),
                Optional.empty(), "SyntheticBoss", x, 100, Set.of(Capability.HIT_POINTS),
                List.of(), phase, hp, defeated);
    }

    private static RouteSample sample(long epoch, List<ObjectView> objects) {
        var player = new PlayerView(0, 100, 0, 0, 0, 0, 0, 0, false, false,
                false, false, false, false, 0, false, false, false, PlayerView.Motion.NONE);
        return new RouteSample(0, epoch, new RouteSample.Level(0, 0, 0, "LEVEL"),
                new RouteSample.Clocks(0, 0), player, Optional.empty(), 0, 0, 0, objects, List.of());
    }
}
