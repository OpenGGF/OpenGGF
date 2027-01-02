package com.openggf.game.internal;

import com.openggf.game.GameModule;
import com.openggf.game.session.GameplayRunRouting;

/** The host terrain owns the front wall check, including for borrowed characters. */
public enum GroundWallCheckAngleGate {
    SIGN_EXCEPT_CARDINAL,
    SIGN,
    SIGN_UNLESS_PUBLISHED;

    public boolean skips(int angle) {
        // The byte addition is negative from $40 through $BF. Only $40 and
        // $80 in that range can take the later games' cardinal exception.
        if (((angle + 0x40) & 0x80) == 0) return false;
        if ((angle & 0x3F) != 0) return true;
        return switch (this) {
            case SIGN_EXCEPT_CARDINAL -> false;
            case SIGN -> true;
            // Hosted runs and OpenGGF recordings used the S3K check. ROM movies follow the host.
            case SIGN_UNLESS_PUBLISHED -> !GameplayRunRouting.usesLegacyGroundWallCheck();
        };
    }

    public static GroundWallCheckAngleGate forHost(GameModule host) {
        GroundWallCheckAngleGate gate = host == null ? null : host.getGameService(GroundWallCheckAngleGate.class);
        return gate == null ? SIGN_EXCEPT_CARDINAL : gate;
    }
}
