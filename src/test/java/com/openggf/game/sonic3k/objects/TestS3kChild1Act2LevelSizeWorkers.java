package com.openggf.game.sonic3k.objects;

import com.openggf.camera.Camera;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.game.GameModuleRegistry;
import com.openggf.game.GameServices;
import com.openggf.game.PlayableEntity;
import com.openggf.game.rewind.RewindRegistry;
import com.openggf.game.rules.GameRules;
import com.openggf.game.session.SessionManager;
import com.openggf.graphics.GLCommand;
import com.openggf.level.objects.AbstractObjectInstance;
import com.openggf.level.objects.ObjectLifetimeOps;
import com.openggf.level.objects.ObjectManager;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.TestObjectServices;
import com.openggf.tests.TestEnvironment;
import com.openggf.tests.TestablePlayableSprite;
import com.openggf.tests.rules.SonicGame;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Big Arm's settling floor ({@code loc_74DA4}, sonic3k.asm:155271-155284) allocates
 * {@code Child1_Act2LevelSize} (sonic3k.asm:180699-180706) after its own slot with literal
 * stored bounds $6000/0/$1000. These are real SST workers: they occupy slots, take their
 * first step later in the creating pass, step once per pass, delete themselves at the
 * stored bound and survive rewind.
 */
class TestS3kChild1Act2LevelSizeWorkers {
    private static final int PARENT_SLOT = 0x14;

    private Camera camera;
    private TestablePlayableSprite lead;
    private ObjectManager manager;
    private int vIntClock;

    @BeforeEach
    void setUp() {
        TestEnvironment.configureGameModuleFixture(SonicGame.SONIC_3K);
        lead = new TestablePlayableSprite("knuckles", (short) 16, (short) 16);
        lead.setGameRulesForTest(GameRules.SONIC_3K);
        camera = new Camera(SonicConfigurationService.createStandalone());
        camera.setFocusedSprite(lead);
        GameServices.gameState().resetSession();
        var services = new TestObjectServices().withCamera(camera)
                .withGameState(GameServices.gameState())
                .withGameModule(GameModuleRegistry.getCurrent());
        manager = new ObjectManager(List.of(), new Sonic3kObjectRegistry(), 0, null, null, null, camera, services);
        services.withDirectObjectManager(manager);
        manager.reset(0);
        camera.setMaxX((short) 0x5FF0);
        camera.setMinY((short) 0x0010);
        camera.setMaxY((short) 0x0FF0);
        vIntClock = 0;
    }

    @AfterEach
    void tearDown() {
        AbstractObjectInstance.resetCameraBoundsForTests();
        SessionManager.clear();
        GameModuleRegistry.reset();
    }

    @Test
    void workersTakeLaterSlotsAndStepOncePerPassFromTheirCreatingPass() {
        var floor = new FloorParent();
        manager.addDynamicObjectAtSlot(floor, PARENT_SLOT);

        int[] maxY = {0xFF0, 0xFF1, 0xFF2, 0xFF4, 0xFF6, 0xFF9, 0xFFC, 0x1000, 0x1000};
        int[] maxX = {0x5FF0, 0x5FF0, 0x5FF0, 0x5FF1, 0x5FF2, 0x5FF3, 0x5FF4, 0x5FF6,
                0x5FF8, 0x5FFA, 0x5FFC, 0x5FFF, 0x6000};
        for (int pass = 1; pass <= 13; pass++) {
            step();
            if (pass == 1) {
                assertEquals(3, floor.created);
                assertEquals(List.of(PARENT_SLOT + 1, PARENT_SLOT + 2, PARENT_SLOT + 3), workerSlots());
            }
            assertEquals(maxX[pass - 1], camera.getMaxX() & 0xFFFF, "max X after pass " + pass);
            assertEquals(Math.max(0, 0x10 - (maxX[pass - 1] - 0x5FF0)), camera.getMinY(),
                    "min Y after pass " + pass);
            if (pass <= maxY.length) {
                assertEquals(maxY[pass - 1], camera.getMaxY() & 0xFFFF, "max Y after pass " + pass);
            }
            // Obj_IncLevEndYGradual's bgt keeps the worker alive on an exact match.
            if (pass == 8) assertEquals(3, workerSlots().size());
            if (pass == 9) assertEquals(List.of(PARENT_SLOT + 1, PARENT_SLOT + 2), workerSlots());
        }
        assertEquals(List.of(), workerSlots());
        assertEquals(0, camera.getMinY());
        assertEquals(0x1000, camera.getMaxY());
    }

    @Test
    void tableStopsAtTheFirstFailedAfterCurrentAllocation() {
        int last = manager.getLastDynamicSlotExclusive() - 1;
        manager.addDynamicObjectAtSlot(new Filler(), last);
        var floor = new FloorParent();
        // One free slot after the floor; lower free slots must not be used.
        manager.addDynamicObjectAtSlot(floor, last - 2);

        for (int pass = 1; pass <= 4; pass++) step();

        assertEquals(1, floor.created);
        assertEquals(List.of(last - 1), workerSlots());
        // Only Obj_IncLevEndXGradual, the table's first entry, was created.
        assertEquals(0x5FF1, camera.getMaxX() & 0xFFFF);
        assertEquals(0x10, camera.getMinY());
        assertEquals(0xFF0, camera.getMaxY());
    }

    @Test
    void rewindRecreatesDeletedWorkersWithTheirStoredBoundsAndAccumulators() {
        var rewind = new RewindRegistry();
        rewind.register(manager.rewindSnapshottable());
        manager.addDynamicObjectAtSlot(new FloorParent(), PARENT_SLOT);
        for (int pass = 1; pass <= 5; pass++) step();
        var snapshot = rewind.capture();
        int[] bounds = {camera.getMaxX(), camera.getMinY(), camera.getMaxY()};
        int clock = vIntClock;

        List<String> expected = runToCompletion();
        assertEquals(List.of(), workerSlots());

        rewind.restore(snapshot);
        camera.setMaxX((short) bounds[0]);
        camera.setMinY((short) bounds[1]);
        camera.setMaxY((short) bounds[2]);
        vIntClock = clock;
        assertEquals(List.of(PARENT_SLOT + 1, PARENT_SLOT + 2, PARENT_SLOT + 3), workerSlots());
        assertEquals(expected, runToCompletion());
    }

    private List<String> runToCompletion() {
        var trace = new ArrayList<String>();
        for (int pass = 6; pass <= 14; pass++) {
            step();
            trace.add(Integer.toHexString(camera.getMaxX() & 0xFFFF) + "/"
                    + camera.getMinY() + "/" + Integer.toHexString(camera.getMaxY() & 0xFFFF)
                    + " " + workerSlots());
        }
        return trace;
    }

    private List<Integer> workerSlots() {
        return manager.activeObjectsOfType(S3kCameraGradualObjectInstance.class).stream()
                .map(AbstractObjectInstance::getSlotIndex).sorted().toList();
    }

    private void step() {
        manager.update(camera.getX(), lead, List.of(), vIntClock++, false, true, true);
        manager.refreshPostCameraRenderState();
    }

    /** Stands in for loc_74DA4's CreateChild1_Normal call, then leaves its slot. */
    private static final class FloorParent extends AbstractObjectInstance {
        int created = -1;

        FloorParent() {
            super(new ObjectSpawn(0, 0, 0, 0, 0, false, 0), "TestBigArmFloor");
        }

        @Override
        public void update(int vIntRunCount, PlayableEntity player) {
            created = S3kCameraGradualObjectInstance.createChild1Act2LevelSize(
                    this::spawnAfterCurrentSibling, 0x6000, 0, 0x1000);
            ObjectLifetimeOps.expireDynamic(this);
        }

        @Override public boolean isPersistent() { return true; }
        @Override public void appendRenderCommands(List<GLCommand> commands) { }
    }

    private static final class Filler extends AbstractObjectInstance {
        Filler() {
            super(new ObjectSpawn(0, 0, 0, 0, 0, false, 0), "TestSlotFiller");
        }

        @Override public void update(int vIntRunCount, PlayableEntity player) { }
        @Override public boolean isPersistent() { return true; }
        @Override public void appendRenderCommands(List<GLCommand> commands) { }
    }
}
