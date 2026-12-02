package com.openggf.route;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;

/**
 * The checks a route declares: a route-wide guard and an ordered list of legs, evaluated from
 * {@code startRow} (rows before it, such as an inherited prefix, are not checked). Replay evaluates
 * it on every post-row sample; a search uses the same evaluator. An empty program checks rows only.
 */
public record GoalProgram(Guard routeGuard, List<Leg> legs, int startRow) {
    public static final GoalProgram NONE = new GoalProgram(Guard.NONE, List.of());

    /** A program checked from row 0. */
    public GoalProgram(Guard routeGuard, List<Leg> legs) {
        this(routeGuard, legs, 0);
    }

    public GoalProgram {
        Objects.requireNonNull(routeGuard, "routeGuard");
        if (startRow < 0) throw new IllegalArgumentException("negative start row");
        legs = List.copyOf(legs);
        var ids = new HashSet<String>();
        for (Leg leg : legs) {
            if (!ids.add(leg.id())) throw new IllegalArgumentException("duplicate leg id " + leg.id());
        }
    }

    public static GoalProgram of(Guard routeGuard, Leg... legs) {
        return new GoalProgram(routeGuard, List.of(legs));
    }

    public boolean isEmpty() {
        return legs.isEmpty() && routeGuard.equals(Guard.NONE);
    }

    /** A replay check evaluating this program from {@link #startRow()}; legs complete in order. */
    ReplayCheck check() { return cursor(); }

    interface Cursor extends ReplayCheck {
        int completedLegs();
        int legStartRow();
        RouteGoal.Motion.Flight flight();
    }

    Cursor cursor() {
        return new Cursor() {
            private int leg;
            private int legStart;
            private RouteSample previous;
            private RouteGoal.Motion.Flight flight = RouteGoal.Motion.Flight.APPROACH;
            private final List<String> completed = new ArrayList<>();

            @Override public void begin(RouteSample entry) {
                previous = entry;
            }

            @Override public int completedLegs() { return leg; }
            @Override public int legStartRow() { return legStart; }

            @Override public RouteGoal.Motion.Flight flight() { return flight; }

            @Override public String name() {
                return legs.isEmpty() ? "route-guard" : "goals[" + String.join(",", legs.stream().map(Leg::id).toList()) + "]";
            }

            @Override public String afterRow(int row, RouteSample sample) {
                if (row < startRow) {
                    // Rows before the program's start (an inherited prefix) are not checked.
                    previous = sample;
                    legStart = row + 1;
                    return null;
                }
                Leg current = leg < legs.size() ? legs.get(leg) : null;
                boolean boundaryGoal = current != null && current.goal() instanceof RouteGoal.EnterBoundary;
                String failure = routeGuard.violation(previous, sample, boundaryGoal);
                if (failure == null && current != null) failure = current.guard().violation(previous, sample, boundaryGoal);
                if (failure != null) {
                    previous = sample;
                    return (current == null ? "route" : "leg " + current.id()) + ": " + failure;
                }
                if (current != null) {
                    boolean done = switch (current.goal()) {
                        case RouteGoal.Achieve achieve -> achieve.condition().test(sample);
                        case RouteGoal.TargetHit hit -> hit.achieved(previous, sample);
                        case RouteGoal.Motion motion -> {
                            flight = motion.advance(flight, previous, sample);
                            yield flight == RouteGoal.Motion.Flight.COMPLETE;
                        }
                        case RouteGoal.Wait wait -> row + 1 - legStart >= wait.rows();
                        case RouteGoal.EnterBoundary ignored -> previous != null && sample.epoch() != previous.epoch();
                    };
                    if (done) {
                        completed.add(current.id());
                        leg++;
                        flight = RouteGoal.Motion.Flight.APPROACH;
                        legStart = row + 1;
                    } else if (row + 1 - legStart >= current.maxRows()) {
                        previous = sample;
                        return "leg " + current.id() + " not complete within " + current.maxRows() + " rows";
                    }
                }
                previous = sample;
                return null;
            }

            @Override public String finish(RouteSample last) {
                return leg >= legs.size() ? null : "leg " + legs.get(leg).id() + " never completed";
            }
        };
    }
}
