package com.openggf.route;

import org.junit.jupiter.api.Test;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;

class TestRouteMotionGoal {
    private static final Region TARGET = new Region(20, 70, 36, 100);
    private static final Region TAKEOFF = new Region(10, 96, 19, 100);

    @Test
    void checksSignedInertiaRegionAndStance() {
        var goal = new RouteGoal.Motion(PlayerSlot.P1, TARGET, RouteGoal.Motion.Speed.INERTIA,
                0x600, RouteGoal.Motion.Direction.LEFT, RouteGoal.Motion.Stance.GROUNDED, Optional.empty());
        assertTrue(goal.achieved(null, sample(20, 96, -0x200, -0x600, 0, false)));
        assertFalse(goal.achieved(null, sample(19, 96, -0x200, -0x600, 0, false)));
        assertFalse(goal.achieved(null, sample(20, 96, -0x800, -0x5ff, 0, false)));
        assertFalse(goal.achieved(null, sample(20, 96, -0x800, 0x600, 0, false)));
        assertFalse(goal.achieved(null, sample(20, 96, -0x800, -0x600, -1, true)));
    }

    @Test
    void takeoffRequiresAnAscendingTransitionFromInsideTheWindow() {
        var goal = new RouteGoal.Motion(PlayerSlot.P1, TARGET, RouteGoal.Motion.Speed.HORIZONTAL,
                0x400, RouteGoal.Motion.Direction.RIGHT, RouteGoal.Motion.Stance.AIRBORNE, Optional.of(TAKEOFF));
        var airborne = sample(21, 95, 0x400, 0, -0x600, true);
        assertTrue(goal.achieved(sample(17, 99, 0x400, 0, 0, false), airborne));
        assertFalse(goal.achieved(sample(9, 99, 0x400, 0, 0, false), airborne));
        assertFalse(goal.achieved(sample(17, 99, 0x400, 0, -1, true), airborne));
        assertFalse(goal.achieved(sample(17, 99, 0x400, 0, 0, false),
                sample(21, 100, 0x400, 0, 0x20, true)));
        assertFalse(goal.achieved(null, airborne));

        var programme = GoalProgram.of(Guard.NONE, Leg.of("launch", goal, 5));
        var cursor = programme.cursor();
        cursor.begin(sample(17, 99, 0x400, 0, 0, false));
        assertNull(cursor.afterRow(0, airborne));
        assertEquals(1, cursor.completedLegs());
        assertNull(cursor.finish(airborne));
    }

    @Test
    void preservesMotionGoalsInTheManifestCodec() throws Exception {
        var motion = new RouteGoal.Motion(PlayerSlot.P2, TARGET, RouteGoal.Motion.Speed.HORIZONTAL,
                0x400, RouteGoal.Motion.Direction.RIGHT, RouteGoal.Motion.Stance.AIRBORNE, Optional.of(TAKEOFF));
        var goals = GoalProgram.of(Guard.NONE, Leg.of("launch", motion, 40));
        assertEquals(goals, RouteCodec.parseGoals(RouteCodec.formatGoals(goals)));
        assertFalse(motion.achieved(null, sample(21, 95, 0x400, 0, -1, true)));
        assertThrows(IllegalArgumentException.class, () -> new RouteGoal.Motion(PlayerSlot.P1, TARGET,
                RouteGoal.Motion.Speed.INERTIA, 1, RouteGoal.Motion.Direction.LEFT,
                RouteGoal.Motion.Stance.GROUNDED, Optional.of(TAKEOFF)));
    }

    private static RouteSample sample(int x, int y, int vx, int inertia, int vy, boolean air) {
        var actor = new PlayerView(x, y, 0, 0, vx, vy, inertia, 0, air, false, false, false, false, false,
                0, false, false, false, PlayerView.Motion.NONE);
        return new RouteSample(0, 0, new RouteSample.Level(0, 0, 0, "LEVEL"), new RouteSample.Clocks(0, 0),
                actor, Optional.empty(), 0, 0, 0);
    }
}
