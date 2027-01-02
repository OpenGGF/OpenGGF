package com.openggf.tools;

import com.openggf.game.soniccd.special.CdSpecialStage;
import com.openggf.game.soniccd.special.CdSpecialStageEntry;

/** Input for filming the CD stages that have no movie. Stage numbers here start at one. */
public final class SpecialStagePilot {
    private SpecialStagePilot() {}

    public static CdSpecialStageEntry entry(int number) {
        return switch (number) {
            case 1, 6 -> CdSpecialStageEntry.demo(number - 1);
            case 8 -> CdSpecialStageEntry.secret();
            default -> CdSpecialStageEntry.normal(number - 1, 0);
        };
    }

    /** Aim for the nearest flying UFO and jump when it is about half a second away. */
    public static int pad(CdSpecialStage stage) {
        if (stage.stageInactive() || stage.flags().demoInput()) return 0;
        var sonic = stage.sonic();
        double nearest = Double.POSITIVE_INFINITY, heading = 0;
        for (var ufo : stage.ufos().ufos()) {
            if (!ufo.alive() || ufo.routine() != 1) continue;
            double dx = (ufo.x() - sonic.x()) / 65536.0, dy = (ufo.y() - sonic.y()) / 65536.0;
            double distance = Math.hypot(dx, dy);
            if (distance >= nearest) continue;
            nearest = distance;
            heading = Math.atan2(dx, -dy) * 512 / (2 * Math.PI);
        }
        if (!Double.isFinite(nearest)) return 0;
        double turn = Math.IEEEremainder(heading - (sonic.yaw() >> 16), 512);
        int steer = turn > 3 ? 4 : turn < -3 ? 8 : 0;
        // A bumper can keep the nearest target on the far side of the same wall indefinitely.
        // Press C to jump and hold B in the air so C is free again as soon as we land.
        if (sonic.routine() == 2) return steer | 0x10;
        if (sonic.routine() != 1) return steer;
        double yaw = (sonic.yaw() >> 16) * (2 * Math.PI / 512);
        int terrain = stage.floor().stampAt((sonic.x() >> 16) + (int) (16 * Math.sin(yaw)),
                (sonic.y() >> 16) - (int) (16 * Math.cos(yaw))) & 0xff;
        boolean jump = terrain == 1 || terrain == 3 || nearest < 13 * sonic.speed() / 256.0 && Math.abs(turn) < 36;
        return steer | (jump ? 0x20 : 0);
    }
}
