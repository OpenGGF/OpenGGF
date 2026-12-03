package com.openggf.route;

import java.util.Objects;
import java.util.Optional;

/**
 * What completes one {@link Leg}. Goals are predicates over observations; none of them acts on
 * the world. Object goals (acquire, maintain, phase, defeat) join this vocabulary with owner facts.
 */
public sealed interface RouteGoal {
    /** The condition holds on some post-row sample of the leg. */
    record Achieve(SamplePredicate condition) implements RouteGoal {
        public Achieve {
            Objects.requireNonNull(condition, "condition");
        }
    }

    /**
     * A hit observed on one live instance across a row. A provider can report a
     * loss of hit points, a newly asserted defeat flag, or entry into a named hit phase.
     */
    record TargetHit(ObjectTarget target, Optional<String> hitPhase) implements RouteGoal {
        public TargetHit {
            Objects.requireNonNull(target, "target");
            Objects.requireNonNull(hitPhase, "hitPhase");
            if (hitPhase.filter(String::isBlank).isPresent()) {
                throw new IllegalArgumentException("hit phase must be nonblank");
            }
        }

        boolean achieved(RouteSample previous, RouteSample now) {
            if (previous == null || previous.epoch() != now.epoch()) return false;
            return target.resolve(previous, PlayerSlot.P1).filter(before ->
                    now.objects().stream()
                            .filter(after -> before.instance().equals(after.instance()))
                            .anyMatch(after -> observedHit(before, after))).isPresent();
        }

        private boolean observedHit(ObjectView before, ObjectView after) {
            return (!before.defeated() && after.defeated())
                    || (after.hitsRemaining() >= 0 && after.hitsRemaining() < before.hitsRemaining())
                    || hitPhase.filter(phase -> !phase.equals(before.phase())
                            && phase.equals(after.phase())).isPresent();
        }
    }

    /** A signed motion threshold in raw 8.8 units. The optional window qualifies the takeoff row. */
    record Motion(PlayerSlot player, Region region, Speed speed, int minimumSpeed,
                  Direction direction, Stance stance, Optional<Region> takeoffWindow,
                  Optional<Region> landingRegion) implements RouteGoal {
        enum Flight { APPROACH, AIRBORNE, COMPLETE }

        public Motion(PlayerSlot player, Region region, Speed speed, int minimumSpeed,
                      Direction direction, Stance stance, Optional<Region> takeoffWindow) {
            this(player, region, speed, minimumSpeed, direction, stance, takeoffWindow, Optional.empty());
        }
        public enum Speed { HORIZONTAL, INERTIA }
        public enum Direction { LEFT, RIGHT }
        public enum Stance { GROUNDED, AIRBORNE }

        public Motion {
            Objects.requireNonNull(player, "player");
            Objects.requireNonNull(region, "region");
            Objects.requireNonNull(speed, "speed");
            Objects.requireNonNull(direction, "direction");
            Objects.requireNonNull(stance, "stance");
            Objects.requireNonNull(takeoffWindow, "takeoffWindow");
            Objects.requireNonNull(landingRegion, "landingRegion");
            if (landingRegion.isPresent() && takeoffWindow.isEmpty())
                throw new IllegalArgumentException("a landing region requires a takeoff window");
            if (minimumSpeed < 0 || minimumSpeed > 0x8000)
                throw new IllegalArgumentException("minimum speed must fit signed 8.8 magnitude");
            if (takeoffWindow.isPresent() && stance != Stance.AIRBORNE)
                throw new IllegalArgumentException("takeoff requires an airborne goal");
        }

        int signedSpeed(PlayerView actor) {
            int raw = speed == Speed.INERTIA ? actor.groundSpeed() : actor.xSpeed();
            return direction == Direction.RIGHT ? raw : -raw;
        }

        boolean windowContains(PlayerView actor) {
            return takeoffWindow.orElse(region).contains(actor.centreX(), actor.centreY());
        }

        Flight advance(Flight flight, RouteSample before, RouteSample now) {
            if (landingRegion.isPresent() && flight == Flight.AIRBORNE) {
                if (before == null || before.epoch() != now.epoch()
                        || (player == PlayerSlot.P2 && now.p2().isEmpty())) return Flight.APPROACH;
                var actor = now.player(player);
                if (actor.air()) return Flight.AIRBORNE;
                return landingRegion.get().contains(actor.centreX(), actor.centreY())
                        ? Flight.COMPLETE : Flight.APPROACH;
            }
            if (!achieved(before, now)) return Flight.APPROACH;
            return landingRegion.isPresent() ? Flight.AIRBORNE : Flight.COMPLETE;
        }

        boolean achieved(RouteSample before, RouteSample now) {
            if (player == PlayerSlot.P2 && now.p2().isEmpty()) return false;
            var actor = now.player(player);
            if (!region.contains(actor.centreX(), actor.centreY())
                    || actor.air() != (stance == Stance.AIRBORNE)
                    || signedSpeed(actor) < Math.max(1, minimumSpeed)) return false;
            if (takeoffWindow.isEmpty()) return true;
            if (before == null || before.epoch() != now.epoch()
                    || (player == PlayerSlot.P2 && before.p2().isEmpty())) return false;
            var approach = before.player(player);
            return !approach.air() && actor.ySpeed() < 0 && windowContains(approach);
        }
    }

    /** Hold neutral input for a bounded number of rows; the leg guard still applies. */
    record Wait(int rows) implements RouteGoal {
        public Wait { if (rows < 1) throw new IllegalArgumentException("positive wait required"); }
    }

    /** A boundary (load, seamless transition or mode change) is crossed during the leg. */
    record EnterBoundary() implements RouteGoal { }
}
