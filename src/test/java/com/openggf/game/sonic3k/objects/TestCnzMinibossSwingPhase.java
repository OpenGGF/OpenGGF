package com.openggf.game.sonic3k.objects;

import com.openggf.game.session.SessionManager;
import com.openggf.tests.TestEnvironment;

import com.openggf.game.sonic3k.constants.Sonic3kConstants;
import com.openggf.game.sonic3k.constants.Sonic3kObjectIds;
import com.openggf.level.objects.DefaultObjectServices;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.tests.HeadlessTestFixture;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import com.openggf.game.sonic3k.constants.Sonic3kZoneIds;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.Comparator;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

@RequiresRom(SonicGame.SONIC_3K)
class TestCnzMinibossSwingPhase {

    @AfterEach
    void tearDown() {
        SessionManager.clear();
        com.openggf.game.session.SessionManager.clear();
    }

    @Test
    void initSetsDescentVelocityAndWait() {
        HeadlessTestFixture fixture = HeadlessTestFixture.builder()
                .withZoneAndAct(Sonic3kZoneIds.ZONE_CNZ, 0)
                .build();
        DefaultObjectServices services = TestEnvironment.objectServices();

        CnzMinibossInstance boss = new CnzMinibossInstance(
                new ObjectSpawn(0x3240, 0x0100, Sonic3kObjectIds.CNZ_MINIBOSS, 0, 0, false, 0));
        boss.setServices(services);
        CnzMinibossPhaseFixture.releasedStart(boss, fixture);

        boss.update(0, fixture.sprite());

        // Routine 0 -> 2 (advance to Lower after Init). Init runs once, sets y_vel and wait.
        assertEquals(Sonic3kConstants.CNZ_MINIBOSS_INIT_Y_VEL,
                boss.getCurrentYVel(), "Init must write y_vel = 0x80");
        assertTrue(boss.getCurrentRoutine() >= 2,
                "Init must advance state.routine past 0");
    }

    @Test
    void lowerAdvancesPositionUntilWaitExpires() {
        HeadlessTestFixture fixture = HeadlessTestFixture.builder()
                .withZoneAndAct(Sonic3kZoneIds.ZONE_CNZ, 0)
                .build();
        DefaultObjectServices services = TestEnvironment.objectServices();

        CnzMinibossInstance boss = new CnzMinibossInstance(
                new ObjectSpawn(0x3240, 0x0100, Sonic3kObjectIds.CNZ_MINIBOSS, 0, 0, false, 0));
        boss.setServices(services);
        CnzMinibossPhaseFixture.releasedStart(boss, fixture);

        int initialY = boss.getCentreY();
        for (int i = 0; i < Sonic3kConstants.CNZ_MINIBOSS_INIT_WAIT + 5; i++) {
            boss.update(i, fixture.sprite());
        }
        assertTrue(boss.getCentreY() > initialY,
                "Lower must move the boss downward (y_vel 0x80 positive)");
    }

    @Test
    void moveAssignsSwingVelocityAfterGo3() {
        HeadlessTestFixture fixture = HeadlessTestFixture.builder()
                .withZoneAndAct(Sonic3kZoneIds.ZONE_CNZ, 0)
                .build();
        DefaultObjectServices services = TestEnvironment.objectServices();

        CnzMinibossInstance boss = new CnzMinibossInstance(
                new ObjectSpawn(0x3240, 0x0100, Sonic3kObjectIds.CNZ_MINIBOSS, 0, 0, false, 0));
        boss.setServices(services);
        CnzMinibossPhaseFixture.releasedStart(boss, fixture);

        // Fast-forward through Init+Lower+Go2+Move waits so Obj_CNZMinibossGo3
        // fires. Per ROM (sonic3k.asm:144983..144922), Go3 writes x_vel=0x100
        // and falls through to Obj_CNZMinibossCloseGo which advances routine
        // from 4 (Move) to 6 (Move-duplicate slot); the T5 port wires this
        // fallthrough so the assertion below reads routine 6.
        int totalWait = Sonic3kConstants.CNZ_MINIBOSS_INIT_WAIT
                + Sonic3kConstants.CNZ_MINIBOSS_GO2_WAIT + 10;
        for (int i = 0; i < totalWait; i++) {
            boss.update(i, fixture.sprite());
        }
        assertEquals(6, boss.getCurrentRoutine() & 0xFF,
                "Boss must be in routine 6 (Move-duplicate) after Go3 falls "
                        + "through to CloseGo (ROM sonic3k.asm:144922)");
        assertEquals(Sonic3kConstants.CNZ_MINIBOSS_SWING_X_VEL,
                Math.abs(boss.getCurrentXVel()),
                "Go3 sets x_vel magnitude = 0x100 (sign depends on swing direction)");
    }

    @Test
    void twoClosingCyclesPreserveMoveTurnCadenceAndTopParent() {
        HeadlessTestFixture fixture = HeadlessTestFixture.builder()
                .withZoneAndAct(Sonic3kZoneIds.ZONE_CNZ, 0)
                .build();
        DefaultObjectServices services = TestEnvironment.objectServices();
        CnzMinibossInstance boss = new CnzMinibossInstance(
                new ObjectSpawn(0x3240, 0x0100, Sonic3kObjectIds.CNZ_MINIBOSS, 0, 0, false, 0));
        boss.setServices(services);
        CnzMinibossPhaseFixture.releasedStart(boss, fixture);

        boss.update(0, fixture.sprite());
        CnzMinibossTopInstance top = services.objectManager().getActiveObjects().stream()
                .filter(CnzMinibossTopInstance.class::isInstance)
                .map(CnzMinibossTopInstance.class::cast)
                .findFirst().orElseThrow();

        int frame = 1;
        int initialWait = Sonic3kConstants.CNZ_MINIBOSS_INIT_WAIT
                + Sonic3kConstants.CNZ_MINIBOSS_GO2_WAIT + 12;
        while (frame < initialWait) {
            boss.update(frame++, fixture.sprite());
        }
        assertEquals(6, boss.getCurrentRoutine() & 0xFF);

        for (int cycle = 0; cycle < 2; cycle++) {
            boss.forceOpenForTest();
            boss.simulateHitForTest();
            boss.update(frame++, fixture.sprite());
            assertEquals(0x0C, boss.getCurrentRoutine() & 0xFF,
                    "top-hit handoff must enter Closing through production update");
            for (int i = 0; i < 27; i++) {
                boss.update(frame++, fixture.sprite());
            }
            assertEquals(6, boss.getCurrentRoutine() & 0xFF,
                    "Closing's deferred $F4 callback must return to duplicate Move routine");
            assertEquals(Sonic3kConstants.CNZ_MINIBOSS_SWING_X_VEL,
                    Math.abs(boss.getCurrentXVel()));
            assertTrue(top.retainsParentForTest(boss),
                    "top must retain the production parent across repeated Closing cycles");

            short beforeTurn = boss.getCurrentXVel();
            boss.forceRoutineForTest(6);
            boss.update(frame++, fixture.sprite());
            assertEquals(-beforeTurn, boss.getCurrentXVel(),
                    "Move callback must negate x_vel through production update");
            short afterTurn = boss.getCurrentXVel();
            for (int i = 0; i <= Sonic3kConstants.CNZ_MINIBOSS_CHANGEDIR_WAIT; i++) {
                boss.update(frame++, fixture.sprite());
            }
            assertEquals(-afterTurn, boss.getCurrentXVel(),
                    "ChangeDir must re-arm the exact ROM $13F turn cadence");
        }
    }

    @Test
    void timedSparksBornBeforeAnOpeningHitStillPublishAndExpireIndependently() {
        HeadlessTestFixture fixture = HeadlessTestFixture.builder()
                .withZoneAndAct(Sonic3kZoneIds.ZONE_CNZ, 0)
                .build();
        DefaultObjectServices services = TestEnvironment.objectServices();
        CnzMinibossInstance boss = closedBoss(fixture, services);

        // PalSPtr_CNZMinibossNormal dispatches its custom command 66 palette
        // passes after CloseGo's first pass (sonic3k.asm:145798-145821).
        for (int frame = 1; frame < 66; frame++) {
            boss.update(frame, fixture.sprite());
        }
        assertTrue(sparks(services).isEmpty(), "The normal palette script has not reached its callback");

        boss.onPlayerAttack(fixture.sprite(), null);
        boss.update(66, fixture.sprite());
        assertEquals(8, boss.getCurrentRoutine());
        var pair = sparks(services);
        assertEquals(2, pair.size(), "The closed palette dispatch precedes the same-pass opening hit");
        var left = pair.get(0);
        var right = pair.get(1);
        assertEquals(boss.getCentreX() - 0x14, left.getX());
        assertEquals(boss.getCentreX() + 0x14, right.getX());
        assertEquals(boss.getCentreY() + 0x18, left.getY());
        assertEquals(left.getY(), right.getY());
        assertTrue(left.getSlotIndex() < right.getSlotIndex());

        // Isolate each child dispatch. Native setup and Obj_Wait don't
        // publish touch; expired active children retire on the next pass.
        for (int age = 0; age <= 133; age++) {
            left.update(66 + age, fixture.sprite());
            right.update(66 + age, fixture.sprite());
            assertEquals(age >= 2 && age <= 129, left.publishesTouchResponseListEntryThisFrame(),
                    "left touch publication at age " + age);
            assertEquals(age >= 4 && age <= 131, right.publishesTouchResponseListEntryThisFrame(),
                    "right touch publication at age " + age);
            assertEquals(age < 130 ? 0x92 : 0, left.getCollisionFlags(),
                    "left raw collision flags at age " + age);
            assertEquals(age < 132 ? 0x92 : 0, right.getCollisionFlags(),
                    "right raw collision flags at age " + age);
            assertEquals(age >= 130, left.isDestroyed(), "left slot lifetime at age " + age);
            assertEquals(age >= 132, right.isDestroyed(), "right slot lifetime at age " + age);
        }
    }

    @Test
    void timedSparkClockWaitsForPaletteRotationAndRepeatsFromTheReplacementScript() {
        HeadlessTestFixture fixture = HeadlessTestFixture.builder()
                .withZoneAndAct(Sonic3kZoneIds.ZONE_CNZ, 0)
                .build();
        DefaultObjectServices services = TestEnvironment.objectServices();
        CnzMinibossInstance boss = closedBoss(fixture, services);
        var palette = services.paletteOwnershipRegistryOrNull();

        palette.setPaletteRotationDisabled(true);
        for (int frame = 1; frame <= 70; frame++) {
            boss.update(frame, fixture.sprite());
        }
        assertTrue(sparks(services).isEmpty(), "A disabled palette script cannot dispatch the spark callback");
        palette.setPaletteRotationDisabled(false);
        for (int frame = 71; frame < 136; frame++) {
            boss.update(frame, fixture.sprite());
        }
        assertTrue(sparks(services).isEmpty());
        boss.update(136, fixture.sprite());
        assertEquals(2, sparks(services).size());

        // The replacement starts on the following dispatch. PalSPtr_CNZMinibossSparks
        // runs 304 palette writes/delay steps before reaching the next command.
        for (int frame = 137; frame <= 440; frame++) {
            boss.update(frame, fixture.sprite());
        }
        assertEquals(2, sparks(services).size());
        boss.update(441, fixture.sprite());
        assertEquals(4, sparks(services).size());
        assertFalse(boss.isOpenForTopHit());
    }

    private static CnzMinibossInstance closedBoss(HeadlessTestFixture fixture, DefaultObjectServices services) {
        var boss = new CnzMinibossInstance(
                new ObjectSpawn(0x3240, 0x0280, Sonic3kObjectIds.CNZ_MINIBOSS, 0, 0, false, 0));
        boss.setServices(services);
        CnzMinibossPhaseFixture.releasedStart(boss, fixture);
        boss.forceRoutineForTest(0x0C);
        for (int frame = -25; frame <= 0; frame++) {
            boss.update(frame, fixture.sprite());
            if (boss.getCurrentRoutine() == 6) {
                assertEquals(0, frame, "CloseGo ends the forced closing animation");
                return boss;
            }
        }
        throw new AssertionError("Closing did not install Move and its closed palette");
    }

    private static List<CnzMinibossSparkInstance> sparks(DefaultObjectServices services) {
        return services.objectManager().getActiveObjects().stream()
                .filter(CnzMinibossSparkInstance.class::isInstance)
                .map(CnzMinibossSparkInstance.class::cast)
                .sorted(Comparator.comparingInt(CnzMinibossSparkInstance::getX))
                .toList();
    }
}
