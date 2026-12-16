package com.openggf.game.sonic2.specialstage;

import com.openggf.game.sonic2.specialstage.Sonic2SpecialStagePlayer.PlayerType;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static com.openggf.game.sonic2.specialstage.Sonic2SpecialStagePlayer.RoutineState.*;
import static org.junit.jupiter.api.Assertions.assertEquals;

class TestSonic2HalfPipeSteering {
    private static final int JUMP = 0x10;

    @ParameterizedTest
    @CsvSource({"LEFT, 0x17E, -72", "RIGHT, -0x17F, 71"})
    void continuousSteeringClearsEitherRimOnTheSamePass(Side side, int inertia, int x) {
        var player = player(PlayerType.SONIC);
        hold(player, side.mask, 4);
        // SSPlayer_Traction (s2.asm:69845-69852) shifts the signed product.
        // Cosines -6 and +6 contribute -2 and +1 respectively.
        assertEquals(inertia, player.getInertia());
        // Fourteen held passes from rest occur in both native recordings,
        // halfpipe-roundtrip/ss (left) and complete-emeralds/ss_3 (right).
        hold(player, side.mask, 10);
        assertEquals(x, player.getSSXPos());
        assertEquals(82, player.getSSYPos());
        hold(player, side.mask, 7);
        assertEquals(10, player.getSSYPos());
        player.update(side.mask, 0);
        assertEquals(-3, player.getSSYPos());
    }

    @ParameterizedTest
    @CsvSource({"LEFT, 0x4F6, 0x80, 0", "RIGHT, -0x506, 0xFF, -3"})
    void aSingleReleaseCanPutRightOneAngleStepAhead(Side side, int speed, int angle, int y) {
        var player = player(PlayerType.SONIC);
        player.update(side.mask, 0);
        player.update(0, 0);
        hold(player, side.mask, 18);
        // SSObjectMove (s2.asm:69868-69890) takes the integer magnitude.
        // Only the rightward speed has reached five steps on this pass.
        assertEquals(speed, player.getInertia());
        hold(player, side.mask, 3);
        assertEquals(angle, player.getAngle());
        assertEquals(y, player.getSSYPos());
    }

    @ParameterizedTest
    @CsvSource({"LEFT, 12", "RIGHT, 13"})
    void coastingOverTheRimCanDropDuringTheSlideTimer(Side side, int fallLength) {
        var player = player(PlayerType.SONIC);
        hold(player, side.mask, 19);
        hold(player, 0, 13);
        assertEquals(AIRBORNE, player.getRoutine());
        assertEquals(17, player.getSlideTimer());
        // SSPlayer_DoLevelCollision (s2.asm:69600-69620) checks integer
        // coordinates. At Y=21 only (-108,21) has reached radius 110.
        hold(player, 0, fallLength - 1);
        assertEquals(AIRBORNE, player.getRoutine());
        player.update(0, 0);
        assertEquals(NORMAL, player.getRoutine());
    }

    @ParameterizedTest
    @CsvSource({"SONIC, LEFT, -98, 49", "SONIC, RIGHT, 96, 51",
                "TAILS, LEFT, -102, 41", "TAILS, RIGHT, 100, 44"})
    void landingUsesTheCharacterSpecificJumpOrder(PlayerType type, Side side, int x, int y) {
        var player = player(type);
        hold(player, side.mask, 11);
        player.update(side.mask | JUMP, JUMP);
        hold(player, side.mask, 37);
        assertEquals(JUMPING, player.getRoutine());
        // Obj09_MdJump (s2.asm:69413-69423) updates the angle before landing.
        // Obj10_MdJump (s2.asm:70626-70640) updates it after the snap.
        player.update(side.mask, 0);
        assertEquals(NORMAL, player.getRoutine());
        assertEquals(x, player.getSSXPos());
        assertEquals(y, player.getSSYPos());
    }

    private enum Side {
        LEFT(0x04), RIGHT(0x08);

        final int mask;
        Side(int mask) { this.mask = mask; }
    }

    private static Sonic2SpecialStagePlayer player(PlayerType type) {
        var player = new Sonic2SpecialStagePlayer(type, true, new Sonic2SpecialStageManager());
        player.initializeScalarStateFromRomObjectRoutine();
        return player;
    }

    private static void hold(Sonic2SpecialStagePlayer player, int mask, int passes) {
        for (int i = 0; i < passes; i++) player.update(mask, 0);
    }
}
