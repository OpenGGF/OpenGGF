package com.openggf.game;

import java.util.Objects;

/**
 * Which special, bonus or native-menu stage the player is in, as facts rather than display words:
 * the stage kind, the number the game shows for it (exact text, for example {@code 3} or a nine-digit
 * Blue Spheres code), whether its results screen is showing, and the emerald or bonus kind. Hosts that
 * show it (Rich Presence) format a complete catalog message from these facts.
 */
public record StageVisit(Kind kind, String number, boolean results, boolean superEmerald, BonusStageType bonus) {
    public enum Kind {
        /** A single-player special stage; {@code number} is null when the stage is not known yet. */
        SPECIAL_STAGE,
        /** One special stage of Sonic 2's two-player competition. */
        COMPETITION_SPECIAL_STAGE,
        /** The two-player competition's overall special stage results. */
        COMPETITION_SPECIAL_TOTAL,
        /** A Blue Spheres level reached by progression. */
        BLUE_SPHERES_LEVEL,
        /** A single Blue Spheres stage chosen by its code. */
        BLUE_SPHERES_CODE,
        /** A bonus stage; {@code bonus} names which. */
        BONUS_STAGE
    }

    public StageVisit {
        Objects.requireNonNull(kind, "kind");
        bonus = bonus == null ? BonusStageType.NONE : bonus;
    }

    public static StageVisit special(Integer number, boolean superEmerald, boolean results) {
        return new StageVisit(Kind.SPECIAL_STAGE, number == null ? null : number.toString(), results, superEmerald, null);
    }

    public static StageVisit of(Kind kind, String number, boolean results) {
        return new StageVisit(kind, number, results, false, null);
    }

    public static StageVisit bonus(BonusStageType type) {
        return new StageVisit(Kind.BONUS_STAGE, null, false, false, type);
    }
}
