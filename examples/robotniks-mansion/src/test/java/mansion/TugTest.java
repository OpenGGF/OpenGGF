package mansion;

import org.junit.jupiter.api.Test;
import static mansion.Tug.Guest.*;
import static mansion.Tug.Phase.*;
import static org.junit.jupiter.api.Assertions.*;

class TugTest {
    private final Tug tug = new Tug();

    private void start(Tug.Guest guest, boolean lesson, int wait) {
        tug.hide(guest == SCARF ? Room.TEA : House.encore(guest), guest, 205, lesson, 0, false);
        assertFalse(tug.begin(10, 1));
        assertFalse(tug.begin(105, -1));
        assertTrue(tug.begin(105, 1));
        for (int i = 0; i < wait; i++) tug.step(0, true, false, false);
        tug.step(0, false, false, false);
    }

    private void until(Tug.Phase phase) {
        for (int i = 0; i < 300 && tug.phase != phase; i++) {
            int dodge = tug.phase == DODGE ? NightWalk.dodge(tug) : 0;
            tug.step(dodge, false, false, false);
        }
        assertEquals(phase, tug.phase);
    }

    private void heave(int pull) {
        until(PULL);
        for (int i = 0; i < 170 && !tug.canHeave(); i++) tug.step(pull, false, false, false);
        tug.step(pull, true, true, false);
        assertEquals(HEAVE, tug.phase);
    }

    @Test void everyMarkInTheUnarmedHallLeavesTimeToRunEvenWithALateReversal() {
        for (int x = 142; x <= 256; x++) {
            tug.sonic = x;
            Volley v = tug.volley;
            v.hall(x);
            int safe = 0;
            for (tug.age = 1; tug.age < 400; tug.age++) {
                if (v.step(tug, safe)) break;
                for (var shot : v.shots) {
                    if (shot.age == Volley.LIFT + 20) safe = shot.target > 199 ? -1 : 1;
                    if (shot.age == Volley.THROW) assertTrue(Math.abs(shot.target - tug.sonic) > Volley.RADIUS);
                }
                assertFalse(v.stunned());
            }
            assertTrue(tug.age < 400);
        }
    }

    @Test void firstGuestWaitsForThePlayerButStillNeedsAReversalOfForceAndAFreshPress() {
        start(PORTER, true, 180);
        until(PULL);
        for (int i = 0; i < 160; i++) tug.step(1, true, i % 6 == 0, false);
        assertEquals(0, tug.hits);
        for (int i = 0; i < 120; i++) tug.step(-1, true, false, false);
        assertTrue(tug.canHeave());
        tug.step(-1, true, true, false);
        assertEquals(1, tug.hits);
        heave(-1);
        until(SIP);
        until(POP);
        assertEquals(tug.nozzle(), tug.x);
        until(CAUGHT);
    }

    @Test void aSurgeDragsEvenABracedPlayerAndTheReelCanUnwind() {
        start(PORTER, true, 65);
        until(PULL);
        int start = tug.sonic;
        int peak = start;
        for (int i = 0; i < 140 && tug.tow.progress(100) < 38; i++) {
            tug.step(-1, false, false, false);
            peak = Math.max(peak, tug.sonic);
        }
        assertTrue(peak - start > 40, "The guest should tow Sonic before his shoes grip");
        assertTrue(peak - tug.sonic > 18);
        int reclaimed = tug.tow.progress(100);
        int atRelease = tug.sonic;
        for (int i = 0; i < 25; i++) tug.step(0, false, false, false);
        assertTrue(tug.sonic > atRelease);
        assertTrue(tug.tow.progress(100) < reclaimed);
        assertFalse(tug.canHeave());
        heave(-1);
        assertEquals(1, tug.hits);
    }

    @Test void theFeetPushBackwardsUntilTheGuestWinsGroundOnEitherSide() {
        start(SCARF, false, 60);
        for (int side : new int[]{1, -1}) {
            until(PULL);
            assertEquals(side, tug.side);
            int previous = -1, cycle = 0;
            boolean lost = false, recovered = false, held = false;
            for (int i = 0; i < 150; i++) {
                int old = tug.sonic;
                tug.step(-side, false, false, false);
                int pose = RoomView.pullingPose(tug, i);
                int loss = side * (tug.sonic - old);
                if (loss > 0) {
                    assertTrue(pose >= Art.SKID && pose < Art.SKID + 3);
                    lost = true;
                } else if (loss < 0 || tug.tow.speed() == 0) {
                    assertTrue(pose >= Art.PUSH && pose < Art.PUSH + 4);
                    if (loss < 0 && lost) recovered = true;
                    if (loss == 0 && tug.canHeave()) held = true;
                    if (previous >= 0 && previous != pose)
                        assertEquals(Art.PUSH + (previous - Art.PUSH + 3) % 4, pose);
                    cycle |= 1 << (pose - Art.PUSH);
                    previous = pose;
                }
                if (held && cycle == 15) break;
            }
            assertTrue(lost && recovered && held);
            assertEquals(15, cycle);
            heave(-side);
        }
    }

    @Test void scarfCrossesTwiceAndRewardsACloseFlash() {
        start(SCARF, false, 60);
        heave(-1);
        until(CROSS);
        heave(1);
        until(CROSS);
        heave(-1);
        until(CAUGHT);
        assertTrue(tug.gold);
    }

    @Test void reachingGoldAtTheWallThenDroppingThePadCannotFreezeARegularFight() {
        tug.hide(Room.HALL, PORTER, 96, false, 0, false);
        assertTrue(tug.begin(32, 1));
        for (int i = 0; i < 35; i++) tug.step(0, true, false, false);
        for (int i = 0; i < 200 && !tug.canHeave(); i++) tug.step(-1, false, false, false);
        assertTrue(tug.canHeave());
        for (int i = 0; i < 850; i++) tug.step(0, false, false, false);
        assertEquals(ESCAPED, tug.phase);
    }

    @Test void waitingTooLongOrPullingInTheWrongDirectionLetsAGuestGetAway() {
        start(SCARF, false, 8);
        assertEquals(HIDDEN, tug.phase);
        start(SCARF, false, 96);
        assertEquals(ESCAPED, tug.phase);
        start(SCARF, false, 28);
        heave(-1);
        until(PULL);
        assertEquals(-1, tug.side);
        for (int i = 0; i < 800; i++) tug.step(-1, false, i % 5 == 0, false);
        assertEquals(ESCAPED, tug.phase);
        assertEquals(1, tug.hits);
    }

    @Test void lidNeedsTheExtensionAndTheChefDoesNotAlwaysCross() {
        tug.hide(Room.DINING, SERVICE, 258, false, 0, true);
        assertFalse(tug.begin(180, 1));
        tug.hide(Room.DINING, SERVICE, 258, false, Journal.HOSE, true);
        assertTrue(tug.begin(100, 1));
        for (int i = 0; i < 35; i++) tug.step(0, true, false, false);
        tug.step(0, false, false, false);
        heave(-1);
        until(CAUGHT);
        start(SERVICE, false, 48);
        heave(-1);
        heave(1);
        heave(1);
        heave(-1);
        until(CAUGHT);
    }

    @Test void theSecondHornWaitsForBothDancersAndTheWheelNeedsAnotherTurn() {
        for (var guest : new Tug.Guest[]{DUET, CLOCK}) {
            int required = guest == DUET ? Journal.REEL : Journal.WHEEL;
            tug.hide(House.encore(guest), guest, 218, false, required - 1, false);
            assertFalse(tug.begin(110, 1));
            tug.hide(House.encore(guest), guest, 218, false, required, false);
            assertTrue(tug.begin(110, 1));
            for (int i = 0; i < tug.charge - 2; i++) tug.step(0, true, false, false);
            tug.step(0, false, false, false);
            assertEquals(HIDDEN, tug.phase);
            assertTrue(tug.begin(110, 1));
            // Both wind-ups leave two thirds of a second after the glint.
            for (int i = 0; i < tug.charge + 40; i++) tug.step(0, true, false, false);
            tug.step(0, false, false, false);
            assertEquals(FLASH, tug.phase);
        }
    }

    @Test void aClosedBookNeedsSilenceAndTheSteamNeedsARealDuck() {
        start(FOLIO, false, 62);
        until(SHUSH);
        for (int i = 0; i < 80; i++) tug.step(-1, true, false, false);
        assertEquals(SHUSH, tug.phase);
        until(PULL);
        start(STOKER, false, 62);
        until(STEAM);
        for (int i = 0; i < 80; i++) tug.step(0, false, false, false);
        assertEquals(STEAM, tug.phase);
        for (int i = 0; i < Tug.CROUCH; i++) tug.step(0, false, false, true);
        assertEquals(PULL, tug.phase);
    }
}
