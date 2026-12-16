package openggf.timeattack.mp;

import com.openggf.audio.GameSound;

/**
 * Lobby frames have no race progress. Their four-bit progress field instead carries
 * one movement request. Old clients write zero and ignore the field. Bit 3 marks
 * version 1 and the low three bits are stable event codes, never native sound IDs.
 */
final class LobbyMovement {
    private static final int V1 = 8;

    private LobbyMovement() { }

    static int encode(GameSound sound) {
        return switch (sound) {
            case JUMP -> V1 | 1;
            case SKID -> V1 | 2;
            case ROLLING -> V1 | 3;
            case SPINDASH_CHARGE -> V1 | 4;
            case SPINDASH_RELEASE -> V1 | 5;
            case null, default -> 0;
        };
    }

    static GameSound decode(int field) {
        return switch (field) {
            case V1 | 1 -> GameSound.JUMP;
            case V1 | 2 -> GameSound.SKID;
            case V1 | 3 -> GameSound.ROLLING;
            case V1 | 4 -> GameSound.SPINDASH_CHARGE;
            case V1 | 5 -> GameSound.SPINDASH_RELEASE;
            default -> null;
        };
    }
}
