package sonicbros.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import sonicbros.content.Roster;
import sonicbros.content.SelectPose;

/** The character select confirm poses step the ROM scripts' frames on the ROM's timings, and a pick starts and cancels them. */
class SelectPoseTest {
    private static void frames(SelectPose pose, int... tickThenFrame) {
        for (int i = 0; i < tickThenFrame.length; i += 2) {
            assertEquals(tickThenFrame[i + 1], pose.frameAt(tickThenFrame[i]), pose + " at " + tickThenFrame[i]);
        }
    }

    @Test void sonicWagsOnceAtEightTicksAFrameThenHoldsHisFinger() {
        // AniSonic13: delay 7, $B0 then six $B2, then $B1 $B2 $B3 $B2.
        frames(SelectPose.sonic(), 0, 0xB0, 7, 0xB0, 8, 0xB2, 55, 0xB2, 56, 0xB1, 64, 0xB2, 72, 0xB3, 80, 0xB2,
                87, 0xB2, 88, 0xB2, 10_000, 0xB2);
        assertEquals(88, SelectPose.sonic().length());
        assertFalse(SelectPose.sonic().finished(10_000));
    }

    @Test void tailsWinsWithHisActClearHopAtSixteenTicksAFrame() {
        // AniTails13: delay $F, $A5 then $A6, and $FE 1 holds $A6.
        frames(SelectPose.victory("tails"), 0, 0xA5, 15, 0xA5, 16, 0xA6, 10_000, 0xA6);
        assertNull(SelectPose.victory("sonic"));
    }

    @Test void knucklesBoxesForFortyOneFramesThenStandsAgain() {
        // AniKnuckles05 from its first $D7: 41 frames at delay 5.
        frames(SelectPose.knuckles(), 0, 0xD7, 5, 0xD7, 6, 0xD8, 24, 0xDB, 198, 0xDC, 222, 0xDE, 240, 0xD7, 245, 0xD7,
                246, -1);
        assertEquals(246, SelectPose.knuckles().length());
        assertTrue(SelectPose.knuckles().finished(246));
    }

    @Test void robotnikLaughsHeadOneThenZeroForAsLongAsHeIsChosen() {
        // AniRaw_RobotnikHead: delay 5, entries 0, 1, $FC; the first tick already steps to entry 1.
        frames(SelectPose.robotnik(), 0, 1, 5, 1, 6, 0, 11, 0, 12, 1, 6000, 1, 6006, 0);
        assertFalse(SelectPose.robotnik().finished(1_000_000));
    }

    @Test void mechaSonicPowersUpAndHoldsTheStance() {
        // byte_7D5B6, multi-delay pairs from pair 1: $01 x6, $02 x10, $13 x6, $15 x128.
        frames(SelectPose.mecha(), 0, 0x01, 5, 0x01, 6, 0x02, 15, 0x02, 16, 0x13, 21, 0x13, 22, 0x15, 149, 0x15,
                150, 0x15, 9_999, 0x15);
        assertEquals(150, SelectPose.mecha().length());
    }

    @Test void rhinobotsDustKicksUpFourToSevenTwiceThreeTicksEach() {
        // AniRaw_RhinobotChargeEffect: delay 2, entries 4, 4, 5, 6, 7, 4, 5, 6, 7, $F4.
        frames(SelectPose.rhinobot(), 0, 4, 2, 4, 3, 5, 6, 6, 9, 7, 12, 4, 21, 7, 23, 7, 24, -1);
        assertEquals(24, SelectPose.rhinobot().length());
    }

    @Test void eggRobosLaserChargesThirtyOneTicksThenFiresAtEightPixels() {
        assertEquals(31, SelectPose.LASER_BLINK);
        assertEquals(8, SelectPose.LASER_SPEED);
    }

    @Test void everyFighterButTailsHasAPose() {
        for (var def : new Roster().all()) {
            if (def.id.equals("tails")) assertNull(SelectPose.of(def.id), "Tails' act-clear pose is not a finger wag");
            else assertNotNull(SelectPose.of(def.id), def.id);
        }
    }

    @Test void aPickStartsThePoseOnItsTickAndTakingItBackCancelsIt() {
        Slot s = new Slot();
        s.kind = Slot.Kind.HUMAN;
        assertEquals(-1, s.sinceConfirmed(50));
        s.confirm(0, 100);
        assertEquals(0, s.sinceConfirmed(100));
        assertEquals(30, s.sinceConfirmed(130));
        s.confirm(2, 140);
        assertEquals(0, s.sinceConfirmed(140), "a new pick restarts the pose");
        s.unpick();
        assertEquals(Slot.NONE, s.fighter);
        assertEquals(-1, s.sinceConfirmed(150), "taking the pick back cancels the pose");
        s.confirm(Slot.RANDOM, 160);
        assertEquals(-1, s.sinceConfirmed(170), "random has no pose");
        s.confirm(1, 180);
        s.kind = Slot.Kind.CPU;
        assertEquals(-1, s.sinceConfirmed(190), "only a player's pick poses");
    }
}
