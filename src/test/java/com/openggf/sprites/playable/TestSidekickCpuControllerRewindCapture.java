package com.openggf.sprites.playable;

import com.openggf.tests.TestEnvironment;
import com.openggf.game.GameModuleRegistry;
import com.openggf.game.rules.GameRules;
import com.openggf.game.session.SessionManager;
import com.openggf.game.sonic2.Sonic2GameModule;
import com.openggf.level.objects.PerObjectRewindSnapshot;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.Isolated;
import java.lang.reflect.Field;
import java.lang.reflect.RecordComponent;
import java.util.LinkedHashMap;
import java.util.Map;
import static org.junit.jupiter.api.Assertions.*;

/**
 * Focused round-trip coverage for {@link SidekickCpuController}'s mutable
 * scalar state through {@link AbstractPlayableSprite#captureRewindState()}.
 */
@Isolated
class TestSidekickCpuControllerRewindCapture {

    @BeforeEach
    void setUp() {
        GameModuleRegistry.setCurrent(new Sonic2GameModule());
        // Preserve the live world's module before fixture teardown.
        TestEnvironment.configureGameModuleFixture(GameModuleRegistry.getCurrent());
    }

    @AfterEach
    void tearDown() {
        SessionManager.clear();
        GameModuleRegistry.reset();
    }

    @Test
    void roundTripCoversSidekickCpuScalarSurface() throws Exception {
        Sonic leader = new Sonic("sonic", (short) 0x100, (short) 0x200);
        Tails tails = new Tails("tails_p2", (short) 0x80, (short) 0x220);
        SidekickCpuController controller = new SidekickCpuController(tails, leader);
        tails.setCpuControlled(true);
        tails.setCpuController(controller);

        Map<String, Object> sentinels = scalarSentinels();
        for (var entry : sentinels.entrySet()) {
            writeField(controller, entry.getKey(), entry.getValue());
        }
        TailsCarryController.Snapshot expectedCarry = new TailsCarryController.Snapshot(
                (short) 0x1234, (short) -0x2345, true, true, 0x2A,
                TailsCarryController.CarryContext.MANUAL);
        tails.getTailsCarryController().restore(expectedCarry);

        PerObjectRewindSnapshot snap1 = tails.captureRewindState();
        Object cpuExtra1 = readRecordComponent(snap1.playerExtra(), "sidekickCpuExtra");
        assertNotNull(cpuExtra1, "PlayerRewindExtra must include SidekickCpuController state");
        assertTrue(hasRecordComponent(cpuExtra1, "initialPresentationSuppressed"),
                "Sidekick rewind state must capture setup presentation ownership");
        assertTrue(hasRecordComponent(cpuExtra1, "initialPresentationWasHidden"),
                "Sidekick rewind state must capture the pre-latch hidden value");

        assertNoRecordComponent(cpuExtra1, "leader");
        assertNoRecordComponent(cpuExtra1, "respawnStrategy");
        assertNoRecordComponent(cpuExtra1, "carryTrigger");
        assertEquals(expectedCarry.latchX(), readRecordComponent(cpuExtra1, "carryLatchX"));
        assertEquals(expectedCarry.latchY(), readRecordComponent(cpuExtra1, "carryLatchY"));
        assertEquals(expectedCarry.carrying(), readRecordComponent(cpuExtra1, "flyingCarryingFlag"));
        assertEquals(expectedCarry.parentagePending(), readRecordComponent(cpuExtra1, "carryParentagePending"));
        assertEquals(expectedCarry.cooldown(), readRecordComponent(cpuExtra1, "releaseCooldown"));
        assertNoRawParticipantReference(cpuExtra1);
        for (var entry : sentinels.entrySet()) {
            assertEquals(entry.getValue(), readRecordComponent(cpuExtra1, entry.getKey()),
                    entry.getKey() + " mismatch in snapshot");
        }

        tails.setCpuController(new SidekickCpuController(tails, leader));
        tails.getTailsCarryController().clearState();
        tails.restoreRewindState(snap1);

        SidekickCpuController restored = tails.getCpuController();
        PerObjectRewindSnapshot snap2 = tails.captureRewindState();
        Object cpuExtra2 = readRecordComponent(snap2.playerExtra(), "sidekickCpuExtra");
        assertEquals(cpuExtra1, cpuExtra2, "Sidekick CPU snapshot did not round-trip");
        assertEquals(expectedCarry, tails.getTailsCarryController().capture(),
                "the full v1.2 carry snapshot remains authoritative, including MANUAL context");
        for (var entry : sentinels.entrySet()) {
            assertEquals(entry.getValue(), readField(restored, entry.getKey()),
                    entry.getKey() + " not restored to controller");
        }
    }

    @Test
    void resetClearsInitialPresentationOwnershipAlongsidePlayableReset() throws Exception {
        Sonic leader = new Sonic("sonic", (short) 0x100, (short) 0x200);
        Tails tails = new Tails("tails_p2", (short) 0x80, (short) 0x220);
        SidekickCpuController controller = new SidekickCpuController(tails, leader);
        writeField(controller, "initialPresentationSuppressed", true);
        writeField(controller, "initialPresentationWasHidden", true);

        controller.reset();

        assertFalse((Boolean) readField(controller, "initialPresentationSuppressed"));
        assertFalse((Boolean) readField(controller, "initialPresentationWasHidden"));
    }

    @Test
    void s2FlyingTimeoutResumesOnTheSameFrameAfterRewind() {
        Sonic leader = new Sonic("sonic", (short) 0x0A00, (short) 0x0900);
        leader.setGameRulesForTest(GameRules.SONIC_2);
        Tails tails = new Tails("tails_p2", (short) 0x0900, (short) 0x0200);
        tails.setGameRulesForTest(GameRules.SONIC_2);
        tails.setCpuControlled(true);
        SidekickCpuController controller = new SidekickCpuController(tails, leader);
        controller.setInitialState(SidekickCpuController.State.SPAWNING);
        tails.setObjectControlSuppressesMovement(false);
        tails.setRenderFlagOnScreen(false);
        controller.update(0);

        // Keep the flight target moving until two updates before the $12C timeout.
        for (int frame = 1; frame <= 298; frame++) {
            advanceOffscreenFlight(controller, leader, tails, frame);
        }
        assertEquals(SidekickCpuController.State.APPROACHING, controller.getState());
        assertEquals(298, controller.getDiagnosticRespawnCounter());
        int targetX = controller.targetX();
        int targetY = controller.targetY();
        PerObjectRewindSnapshot snapshot = tails.captureRewindState();
        assertTrue(controller.getRespawnStrategy().requiresPhysics());

        for (int pass = 0; pass < 2; pass++) {
            if (pass == 1) {
                tails.restoreRewindState(snapshot);
                assertEquals(SidekickCpuController.State.APPROACHING, controller.getState());
                assertEquals(298, controller.getDiagnosticRespawnCounter());
                assertEquals(targetX, controller.targetX());
                assertEquals(targetY, controller.targetY());
                assertTrue(controller.getRespawnStrategy().requiresPhysics());
            }
            advanceOffscreenFlight(controller, leader, tails, 299);
            assertEquals(SidekickCpuController.State.APPROACHING, controller.getState());
            assertEquals(299, controller.getDiagnosticRespawnCounter());
            assertNotEquals(0, tails.getCentreX());

            advanceOffscreenFlight(controller, leader, tails, 300);
            assertEquals(SidekickCpuController.State.SPAWNING, controller.getState());
            assertEquals(0, tails.getCentreX());
            assertEquals(0, tails.getCentreY());
            assertEquals(0, controller.getDiagnosticRespawnCounter());
            assertFalse(controller.getRespawnStrategy().requiresPhysics());
        }
    }

    private static void advanceOffscreenFlight(SidekickCpuController controller, Sonic leader,
                                               Tails tails, int frame) {
        short x = (short) (0x0A00 + frame * 2);
        short y = (short) (0x0900 + frame * 2);
        leader.setCentreX(x);
        leader.setCentreY(y);
        leader.prefillPositionHistoryWithCentre(x, y);
        tails.setRenderFlagOnScreen(false);
        controller.update(frame);
    }

    private static Map<String, Object> scalarSentinels() {
        Map<String, Object> values = new LinkedHashMap<>();
        values.put("state", SidekickCpuController.State.CARRYING);
        values.put("despawnCounter", 11);
        values.put("frameCounter", 1234);
        values.put("controlCounter", 22);
        values.put("controller2Held", 0x72);
        values.put("controller2Logical", 0x20);
        values.put("inputUp", true);
        values.put("inputDown", true);
        values.put("inputLeft", true);
        values.put("inputRight", false);
        values.put("inputJump", true);
        values.put("inputJumpPress", true);
        values.put("jumpingFlag", true);
        values.put("minXBound", -0x120);
        values.put("maxXBound", 0x2345);
        values.put("maxYBound", 0x456);
        values.put("lastInteractObjectId", 0xA7);
        values.put("normalFrameCount", 17);
        values.put("sidekickCount", 3);
        values.put("deferredDespawnDeadFallContinuingThisFrame", true);
        values.put("levelStartLeaderHistoryPrefillPending", true);
        values.put("bootstrapPreludePlacementApplied", true);
        values.put("latestNormalStepDiagnostics", diagnosticsSentinel());
        values.put("mgzCarryIntroAscend", true);
        values.put("mgzCarryFlapTimer", 5);
        values.put("mgzReleasedChaseLatched", true);
        values.put("mgzReleasedChaseXAccel", (short) 0x33);
        values.put("mgzReleasedChaseYAccel", (short) -0x44);
        values.put("flightTimer", 77);
        values.put("catchUpTargetX", 0x3456);
        values.put("catchUpTargetY", 0x0789);
        values.put("initialPresentationSuppressed", true);
        values.put("initialPresentationWasHidden", true);
        return values;
    }

    private static SidekickCpuController.NormalStepDiagnostics diagnosticsSentinel() {
        return new SidekickCpuController.NormalStepDiagnostics(
                1234, SidekickCpuController.State.NORMAL, "sentinel",
                1, 2, (short) 3, (short) 0x0303, (short) 4,
                (short) 0x1111, (short) 0x2222, (byte) 0x12,
                5, 6, 7, 8,
                10, 11, 12, 0x12, 13, 14,
                (short) 15, (short) 0x1515, (short) 16,
                (short) 0x3333, (short) 0x4444, (byte) 0x34, -1,
                true,
                17, 18, (short) 19, (short) 0x1919, (short) 20,
                (short) 0x5555, (short) 0x6666, (byte) 0x56,
                true, true);
    }

    private static Object readRecordComponent(Object record, String name) throws Exception {
        assertTrue(record.getClass().isRecord(), "Expected record: " + record.getClass());
        for (RecordComponent component : record.getClass().getRecordComponents()) {
            if (component.getName().equals(name)) {
                return component.getAccessor().invoke(record);
            }
        }
        fail("Missing record component: " + name);
        return null;
    }

    private static boolean hasRecordComponent(Object record, String name) {
        assertTrue(record.getClass().isRecord(), "Expected record: " + record.getClass());
        for (RecordComponent component : record.getClass().getRecordComponents()) {
            if (component.getName().equals(name)) {
                return true;
            }
        }
        return false;
    }

    private static void assertNoRecordComponent(Object record, String name) {
        for (RecordComponent component : record.getClass().getRecordComponents()) {
            assertNotEquals(name, component.getName(), "Structural reference must not be snapshotted");
        }
    }

    private static void assertNoRawParticipantReference(Object record) {
        for (RecordComponent component : record.getClass().getRecordComponents()) {
            assertFalse(AbstractPlayableSprite.class.isAssignableFrom(component.getType()),
                    "CPU rewind record must not retain a raw participant: " + component.getName());
        }
    }

    private static void writeField(Object target, String fieldName, Object value) throws Exception {
        Field field = target.getClass().getDeclaredField(fieldName);
        field.setAccessible(true);
        field.set(target, value);
    }

    private static Object readField(Object target, String fieldName) throws Exception {
        Field field = target.getClass().getDeclaredField(fieldName);
        field.setAccessible(true);
        return field.get(target);
    }
}
