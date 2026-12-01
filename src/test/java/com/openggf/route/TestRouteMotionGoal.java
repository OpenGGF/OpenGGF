package com.openggf.route;

import org.junit.jupiter.api.Test;

import java.util.List;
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

    @Test
    void landingRequiresTheSameFlightToTouchDownInsideTheRegion() throws Exception {
        var goal = landingGoal();
        var program = GoalProgram.of(Guard.NONE, Leg.of("land", goal, 30));
        assertEquals(program, RouteCodec.parseGoals(RouteCodec.formatGoals(program)));
        var cursor = program.cursor();
        var approach = sample(18, 99, 0x400, 0, 0, false);
        var takeoff = sample(21, 95, 0x400, 0, -8, true);
        var onPlatform = sample(43, 86, 0x400, 0, 0, false);
        cursor.begin(approach);
        assertNull(cursor.afterRow(0, takeoff));
        assertEquals(0, cursor.completedLegs());
        assertNull(cursor.afterRow(1, sample(43, 85, 0x400, 0, 5, true)));
        assertEquals(0, cursor.completedLegs());
        assertNull(cursor.afterRow(2, sample(32, 94, 0x400, 0, 0, false)));
        assertNull(cursor.afterRow(3, onPlatform));
        assertEquals(0, cursor.completedLegs(), "walking into the region after a missed landing cannot qualify");

        cursor = program.cursor();
        cursor.begin(approach);
        assertNull(cursor.afterRow(0, takeoff));
        assertNull(cursor.afterRow(1, onPlatform));
        assertEquals(1, cursor.completedLegs());
    }

    @Test
    void policiesBranchOnEligibleRowsAndKeepIndependentJumpHolds() {
        var goal = landingGoal();
        var expander = new GoalExpander(GoalProgram.of(Guard.NONE, Leg.of("land", goal, 30)), 0);
        var early = expander.motionSteering(goal, 6, 0);
        var late = expander.motionSteering(goal, 12, 2);
        var eligible = sample(17, 99, 0x400, 0, 0, false);
        var tooSlow = sample(18, 99, 0x200, 0, 0, false);
        int jump = PhysicalButton.A.bit();
        assertNotEquals(0, early.row(0, eligible, PadRow.NEUTRAL).p1() & jump);
        assertEquals(0, late.row(0, eligible, PadRow.NEUTRAL).p1() & jump);
        assertEquals(0, late.row(1, tooSlow, PadRow.NEUTRAL).p1() & jump);
        assertEquals(0, late.row(2, eligible, PadRow.NEUTRAL).p1() & jump);
        assertNotEquals(0, late.row(3, eligible, PadRow.NEUTRAL).p1() & jump);
        var airborne = sample(25, 89, 0x400, 0, -4, true);
        assertEquals(0, early.row(6, airborne, PadRow.NEUTRAL).p1() & jump);
        assertNotEquals(0, late.row(14, airborne, PadRow.NEUTRAL).p1() & jump);
        assertEquals(0, late.row(15, airborne, PadRow.NEUTRAL).p1() & jump);
    }

    @Test
    void controlledJumpClearsHeldActionThenPressesOnceWithDirection() {
        var goal = new RouteGoal.Motion(PlayerSlot.P1, TARGET, RouteGoal.Motion.Speed.HORIZONTAL,
                1, RouteGoal.Motion.Direction.RIGHT, RouteGoal.Motion.Stance.AIRBORNE, Optional.empty());
        var expander = new GoalExpander(GoalProgram.of(Guard.NONE, Leg.of("release", goal, 30)), 0);
        var attached = new PlayerView(10, 99, 0, 0, 0, 0, 0, 0, true, false, false, false,
                false, false, 0, false, true, false, PlayerView.Motion.NONE);
        var state = sampleWithActor(attached, List.of());
        var right = PadRow.of(PlayerSlot.P1, PhysicalButton.RIGHT);
        var jumpRight = PadRow.of(PlayerSlot.P1, PhysicalButton.RIGHT, PhysicalButton.A);
        for (var button : List.of(PhysicalButton.A, PhysicalButton.B, PhysicalButton.C)) {
            var policy = expander.motionSteering(goal, 12, 0);
            var clear = policy.row(0, state, PadRow.of(PlayerSlot.P1, button));
            assertEquals(right, clear);
            assertEquals(jumpRight, policy.row(1, state, clear));
            assertEquals(right, policy.row(2, state, jumpRight));
            assertEquals(right, policy.row(3, state, right));
        }
        assertEquals(jumpRight, expander.motionSteering(goal, 6, 0).row(0, state, PadRow.NEUTRAL));
    }

    @Test
    void ownerReportedAttachmentAllowsJumpButFreeAirDoesNot() {
        var goal = new RouteGoal.Motion(PlayerSlot.P1, TARGET, RouteGoal.Motion.Speed.HORIZONTAL,
                1, RouteGoal.Motion.Direction.LEFT, RouteGoal.Motion.Stance.AIRBORNE, Optional.empty());
        var expander = new GoalExpander(GoalProgram.of(Guard.NONE, Leg.of("release", goal, 30)), 0);
        var free = sample(40, 99, 0, 0, 0, true);
        var hanging = sampleWithActor(free.p1(), List.of(new InteractionView(
                new InstanceKey(0, 0, 0, 1, -1, "LAYOUT"), PlayerSlot.P1, InteractionKind.HANG, 40, 99, false)));
        var policy = expander.motionSteering(goal, 6, 0);
        assertEquals(PadRow.of(PlayerSlot.P1, PhysicalButton.LEFT), policy.row(0, free, PadRow.NEUTRAL));
        assertEquals(PadRow.of(PlayerSlot.P1, PhysicalButton.LEFT, PhysicalButton.A),
                policy.row(1, hanging, PadRow.NEUTRAL));
    }

    private static RouteSample sampleWithActor(PlayerView actor, List<InteractionView> interactions) {
        return new RouteSample(0, 0, new RouteSample.Level(0, 0, 0, "LEVEL"), new RouteSample.Clocks(0, 0),
                actor, Optional.empty(), 0, 0, 0, List.of(), interactions);
    }

    @Test
    void landingRankingUsesBothAxesAndTheLandingRectangle() {
        var goal = landingGoal();
        var close = sample(39, 86, 0x400, 0, 0, true);
        var below = sample(43, 100, 0x400, 0, 0, true);
        assertTrue(GoalExpander.landingProgress(goal, close) > GoalExpander.landingProgress(goal, below));
        assertEquals(0.0, GoalExpander.landingProgress(goal, sample(43, 87, 0, 0, 0, false)), 0.0);
    }

    @Test
    void stoppedPlanExportsTheBestMissedFlight() {
        class FlightWorld implements RouteWorld {
            int row;
            int launch = -1;
            int hold;

            @Override public RecordedStep step(PadRow input) {
                if (input.held(PlayerSlot.P1, PhysicalButton.A)) {
                    if (launch < 0) launch = row;
                    hold++;
                }
                row++;
                return new RecordedStep(input, observe());
            }

            @Override public RouteSample observe() {
                int elapsed = row - launch;
                if (launch < 0) return sample(17, 99, 0x400, 0, 0, false);
                if (elapsed <= 24) return sample(21, 95, 0x400, 0, -8, true);
                return sample(hold == 12 && launch == 0 ? 39 : 29, 86, 0x400, 0, 0, false);
            }

            record Saved(int row, int launch, int hold) implements WorldCheckpoint {}

            @Override public WorldCheckpoint capture() { return new Saved(row, launch, hold); }
            @Override public void restore(WorldCheckpoint checkpoint) {
                var saved = (Saved) checkpoint;
                row = saved.row();
                launch = saved.launch();
                hold = saved.hold();
            }
            @Override public int rowsOffered() { return row; }
            @Override public void close() {}
        }
        var hosts = new RouteWorldFactory() {
            @Override public RouteWorld openSearch(LaunchContract launch) { return new FlightWorld(); }
            @Override public ReplayWorld openColdReplay(LaunchContract launch) { return new FlightWorld(); }
            @Override public String environment() { return "unfinished-flight"; }
        };
        var goals = GoalProgram.of(Guard.NONE, Leg.of("land", landingGoal(), 30));
        var task = new RouteTask.Author(SyntheticRouteWorlds.launch(), InputTape.empty(), goals,
                new SearchBudget(1, 1000, 1, 0));
        var stopped = assertInstanceOf(PlanResult.Stopped.class, new RoutePlanner(hosts).plan(task, Cancellation.NONE));
        assertEquals(25, stopped.bestDraft().size(), "the diagnostic ends at the missed touchdown");
        assertEquals(12, stopped.bestDraft().rows().stream()
                .filter(row -> row.held(PlayerSlot.P1, PhysicalButton.A)).count());
    }

    private static RouteGoal.Motion landingGoal() {
        return new RouteGoal.Motion(PlayerSlot.P1, TARGET, RouteGoal.Motion.Speed.HORIZONTAL,
                0x400, RouteGoal.Motion.Direction.RIGHT, RouteGoal.Motion.Stance.AIRBORNE,
                Optional.of(TAKEOFF), Optional.of(new Region(40, 84, 48, 88)));
    }

    private static RouteSample sample(int x, int y, int vx, int inertia, int vy, boolean air) {
        var actor = new PlayerView(x, y, 0, 0, vx, vy, inertia, 0, air, false, false, false, false, false,
                0, false, false, false, PlayerView.Motion.NONE);
        return new RouteSample(0, 0, new RouteSample.Level(0, 0, 0, "LEVEL"), new RouteSample.Clocks(0, 0),
                actor, Optional.empty(), 0, 0, 0);
    }
}
