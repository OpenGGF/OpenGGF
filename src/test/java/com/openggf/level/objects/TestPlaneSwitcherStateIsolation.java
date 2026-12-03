package com.openggf.level.objects;

import com.openggf.camera.Camera;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.game.sonic3k.Sonic3kGameModule;
import com.openggf.game.sonic3k.objects.Sonic3kObjectRegistry;
import com.openggf.game.sonic3k.objects.Sonic3kPathSwapObjectInstance;
import com.openggf.tests.rules.SonicGame;
import com.openggf.tests.TestEnvironment;
import com.openggf.game.GameModuleRegistry;
import com.openggf.game.session.SessionManager;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import java.util.List;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.spy;

class TestPlaneSwitcherStateIsolation {

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.CsvSource({"2, false", "2, true", "3, false", "3, true"})
    void initialEqualityExecutesNativeCrossing(int objectId, boolean horizontal) {
        // SOZ2 begins at $140,$3AC on Obj_PathSwap $140,$380 subtype $01.
        // Both S2 Obj03_Init and S3K loc_1CD3C initialize with strict >,
        // then execute the crossing routine (>=) in the same object pass.
        ObjectSpawn marker = new ObjectSpawn(0x140, horizontal ? 0x3AC : 0x380,
                objectId, horizontal ? 5 : 1, 0, false, 0);
        ObjectManager manager = objectManager(marker);
        TestableSprite sonic = new TestableSprite("sonic");
        sonic.setCentreX((short) 0x140);
        sonic.setCentreY((short) 0x3AC);
        sonic.setHighPriority(true);
        manager.applyInlinePlaneSwitcher(marker, sonic);
        assertEquals(false, sonic.isHighPriority(), "native init fallthrough clears inherited priority");
        assertEquals(1, manager.getPlaneSwitcherSideState(marker));
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(ints = {-1, 1})
    void initialPositionOffTheMarkerDoesNotInventACrossing(int offset) {
        ObjectSpawn marker = new ObjectSpawn(0x140, 0x380, 2, 1, 0, false, 0);
        ObjectManager manager = objectManager(marker);
        TestableSprite sonic = new TestableSprite("sonic");
        sonic.setCentreX((short) (0x140 + offset));
        sonic.setCentreY((short) 0x3AC);
        sonic.setHighPriority(true);
        manager.applyInlinePlaneSwitcher(marker, sonic);
        assertEquals(true, sonic.isHighPriority(), "init writes priority only at equality");
    }

    @Test
    void initialEqualityStillHonoursTheGroundedGateAndConsumesTheCrossing() {
        ObjectSpawn marker = new ObjectSpawn(0x140, 0x380, 2, 0x81, 0, false, 0);
        ObjectManager manager = objectManager(marker);
        TestableSprite sonic = new TestableSprite("sonic");
        sonic.setCentreX((short) 0x140);
        sonic.setCentreY((short) 0x3AC);
        sonic.setAir(true);
        sonic.setHighPriority(true);
        manager.applyInlinePlaneSwitcher(marker, sonic);
        assertEquals(true, sonic.isHighPriority());
        sonic.setAir(false);
        manager.applyInlinePlaneSwitcher(marker, sonic);
        assertEquals(true, sonic.isHighPriority(), "landing cannot replay an already consumed crossing");
    }

    @Test
    void inlinePlaneSwitcherDefersCrossingUntilItsObjectSlot() {
        ObjectSpawn switcher = new ObjectSpawn(0x06A8, 0x02C8, 0x03, 0x11, 0x00, false, 0);
        ObjectManager objectManager = new ObjectManager(
                List.of(switcher),
                new ObjectRegistry() {
                    @Override
                    public ObjectInstance create(ObjectSpawn spawn) {
                        return new InlineMarker(spawn);
                    }

                    @Override public void reportCoverage(List<ObjectSpawn> spawns) { }
                    @Override public String getPrimaryName(int objectId) { return "Test"; }
                },
                0x03,
                new PlaneSwitcherConfig((byte) 0x0C, (byte) 0x0D, (byte) 0x0E, (byte) 0x0F),
                null, null, null, null);
        objectManager.reset(0x060A);

        TestableSprite sonic = new TestableSprite("sonic");
        sonic.setCentreX((short) 0x06A8);
        sonic.setCentreY((short) 0x02D0);
        sonic.setAir(false);
        sonic.setTopSolidBit((byte) 0x0C);
        sonic.setLrbSolidBit((byte) 0x0D);
        objectManager.applyInlinePlaneSwitcher(switcher, sonic);

        sonic.setCentreX((short) 0x06A2);
        objectManager.applyPlaneSwitchers(sonic);
        assertEquals(0x0C, sonic.getTopSolidBit() & 0xFF,
                "earlier SST slots must observe the old path bits");

        objectManager.applyInlinePlaneSwitcher(switcher, sonic);
        assertEquals(0x0E, sonic.getTopSolidBit() & 0xFF,
                "Obj_PathSwap changes the bits only when its own slot executes");
    }

    @Test
    void twoAxisPathSwitchRequiresALoadedObjectSlot() {
        // loc_1BA92 (sonic3k.asm:37891-37913) skips placements outside the
        // camera Y band, even when the X cursor has passed them.
        ObjectSpawn marker = new ObjectSpawn(0x06A0, 0x0380, 0x02, 0x2E, 0, false, 0x0380);
        Camera camera = new Camera(SonicConfigurationService.getInstance());
        camera.setMinY((short) 0);
        camera.setX((short) 0x0600);
        camera.setY((short) 0x0100);
        var services = spy(new StubObjectServices() {
            @Override public Camera camera() { return camera; }
        }.withPlayerQuery(new ObjectPlayerQuery(() -> null, List::of)));
        var module = new Sonic3kGameModule();
        ObjectManager manager = new ObjectManager(
                List.of(marker), new Sonic3kObjectRegistry(),
                module.getPlaneSwitcherObjectId(), module.getPlaneSwitcherConfig(),
                null, null, camera, services);
        doReturn(manager).when(services).objectManager();
        manager.enableExecThenLoadPlacement();
        manager.reset(0x0600);
        assertTrue(manager.getActiveSpawns().contains(marker));
        assertTrue(manager.getActiveObjects().isEmpty());

        TestableSprite tails = new TestableSprite("tails_p2");
        tails.setCentreX((short) 0x06A0);
        tails.setCentreY((short) 0x037F);
        tails.setAir(true);
        tails.setTopSolidBit((byte) 0x0C);
        tails.setLrbSolidBit((byte) 0x0D);
        tails.setHighPriority(false);
        manager.applyPlaneSwitchers(tails);
        tails.setCentreY((short) 0x0381);
        manager.applyPlaneSwitchers(tails);
        assertEquals(0x0D, tails.getLrbSolidBit(),
                "A vertically deferred layout placement has no SST that can publish a crossing");
        assertEquals(-1, manager.getPlaneSwitcherSideState(marker));

        camera.setY((short) 0x0200);
        manager.update(0x0600, tails, List.of(), 1, false);
        assertEquals(1, manager.activeObjectsOfType(Sonic3kPathSwapObjectInstance.class).size());
        assertEquals(0x0D, tails.getLrbSolidBit(), "The live slot initializes below the marker");
        tails.setCentreY((short) 0x037F);
        manager.update(0x0600, tails, List.of(), 2, false);
        tails.setCentreY((short) 0x0381);
        manager.update(0x0600, tails, List.of(), 3, false);
        assertEquals(0x0E, tails.getTopSolidBit());
        assertEquals(0x0F, tails.getLrbSolidBit(),
                "loc_1CEF2 (sonic3k.asm:39937-39946) dispatches the crossing from its live slot");
        assertTrue(tails.isHighPriority());
    }

    @BeforeEach
    void setUp() {
        TestEnvironment.configureGameModuleFixture(SonicGame.SONIC_2);
    }

    @AfterEach
    void tearDown() {
        SessionManager.clear();
        GameModuleRegistry.reset();
    }

    @Test
    void sonicAndTailsKeepIndependentPlaneSwitcherSideState() {
        ObjectSpawn switcher = new ObjectSpawn(0x06A8, 0x02C8, 0x03, 0x11, 0x00, false, 0);
        ObjectManager objectManager = new ObjectManager(
                List.of(switcher),
                new ObjectRegistry() {
                    @Override
                    public ObjectInstance create(ObjectSpawn spawn) {
                        return null;
                    }

                    @Override
                    public void reportCoverage(List<ObjectSpawn> spawns) {
                    }

                    @Override
                    public String getPrimaryName(int objectId) {
                        return "Test";
                    }
                },
                0x03,
                new PlaneSwitcherConfig((byte) 0x0C, (byte) 0x0D, (byte) 0x0E, (byte) 0x0F),
                null,
                null,
                null,
                null);
        objectManager.reset(0x060A);

        TestableSprite sonic = new TestableSprite("sonic");
        sonic.setCentreX((short) 0x069C);
        sonic.setCentreY((short) 0x02D0);
        sonic.setAir(false);
        sonic.setTopSolidBit((byte) 0x0C);
        sonic.setLrbSolidBit((byte) 0x0D);

        TestableSprite tails = new TestableSprite("tails_p2");
        tails.setCentreX((short) 0x06A8);
        tails.setCentreY((short) 0x02D0);
        tails.setAir(false);
        tails.setTopSolidBit((byte) 0x0C);
        tails.setLrbSolidBit((byte) 0x0D);

        // Seed Tails on the right side of the switcher, matching the pre-crossing trace state.
        objectManager.applyPlaneSwitchers(tails);

        // Sonic is already on the left side and updates first in the frame.
        objectManager.applyPlaneSwitchers(sonic);

        // Tails then crosses to the left side in the same frame.
        tails.setCentreX((short) 0x06A2);
        objectManager.applyPlaneSwitchers(tails);

        assertEquals(1, tails.getLayer(), "Tails should switch to path 1 when crossing left of the switcher");
        assertEquals(0x0E, tails.getTopSolidBit() & 0xFF);
        assertEquals(0x0F, tails.getLrbSolidBit() & 0xFF);
    }

    @Test
    void rewindRestoresPlaneSwitcherPreviousSideLatch() {
        ObjectSpawn switcher = new ObjectSpawn(0x06A8, 0x02C8, 0x03, 0x11, 0x00, false, 0);
        ObjectManager objectManager = new ObjectManager(
                List.of(switcher),
                new ObjectRegistry() {
                    @Override
                    public ObjectInstance create(ObjectSpawn spawn) {
                        return null;
                    }

                    @Override
                    public void reportCoverage(List<ObjectSpawn> spawns) {
                    }

                    @Override
                    public String getPrimaryName(int objectId) {
                        return "Test";
                    }
                },
                0x03,
                new PlaneSwitcherConfig((byte) 0x0C, (byte) 0x0D, (byte) 0x0E, (byte) 0x0F),
                null,
                null,
                null,
                null);
        objectManager.reset(0x060A);

        TestableSprite tails = new TestableSprite("tails_p2");
        tails.setCentreX((short) 0x06A8);
        tails.setCentreY((short) 0x02D0);
        tails.setAir(false);
        tails.setTopSolidBit((byte) 0x0C);
        tails.setLrbSolidBit((byte) 0x0D);

        objectManager.applyPlaneSwitchers(tails);
        var snapshot = objectManager.rewindSnapshottable().capture();

        tails.setCentreX((short) 0x06A2);
        objectManager.applyPlaneSwitchers(tails);
        assertEquals(1, tails.getLayer());

        tails.setLayer((byte) 0);
        tails.setTopSolidBit((byte) 0x0C);
        tails.setLrbSolidBit((byte) 0x0D);
        objectManager.rewindSnapshottable().restore(snapshot);

        tails.setCentreX((short) 0x06A2);
        objectManager.applyPlaneSwitchers(tails);

        assertEquals(1, tails.getLayer(), "Restored previous-side latch should make the crossing fire");
        assertEquals(0x0E, tails.getTopSolidBit() & 0xFF);
        assertEquals(0x0F, tails.getLrbSolidBit() & 0xFF);
    }

    @Test
    void oneSpawnDispatchInitializesThenAppliesOnlyThatSwitchersCrossing() {
        ObjectSpawn switcher = new ObjectSpawn(0x06A8, 0x02C8, 0x03, 0x11, 0x00, false, 0);
        ObjectManager objectManager = objectManager(switcher);
        TestableSprite sonic = new TestableSprite("sonic");
        sonic.setCentreX((short) 0x06A8);
        sonic.setCentreY((short) 0x02D0);
        sonic.setAir(false);
        sonic.setTopSolidBit((byte) 0x0C);
        sonic.setLrbSolidBit((byte) 0x0D);

        objectManager.applyPlaneSwitcher(switcher, sonic);
        assertEquals(0, sonic.getLayer(), "initial equality executes the side-1 write, selecting path 0");

        sonic.setCentreX((short) 0x06A2);
        objectManager.applyPlaneSwitcher(switcher, sonic);
        assertEquals(1, sonic.getLayer());
        assertEquals(0x0E, sonic.getTopSolidBit() & 0xFF);
        assertEquals(0x0F, sonic.getLrbSolidBit() & 0xFF);
    }

    @Test
    void resyncingSpawnListDropsUnloadedSwitcherSideState() {
        ObjectSpawn switcher = new ObjectSpawn(0x06A8, 0x02C8, 0x03, 0x11, 0x00, false, 0);
        ObjectManager objectManager = objectManager(switcher);
        TestableSprite sonic = new TestableSprite("sonic");
        sonic.setCentreX((short) 0x06A8);
        sonic.setCentreY((short) 0x02D0);

        objectManager.applyPlaneSwitcher(switcher, sonic);
        assertEquals(1, objectManager.getPlaneSwitcherSideState(switcher));

        objectManager.resyncSpawnList(List.of());

        assertEquals(-1, objectManager.getPlaneSwitcherSideState(switcher));
    }

    @Test
    void lrzArenaPriorityRequiresCrossingThePlacedMarkerAndReplaysAfterRestore() {
        // LRZ/Object Pos/1.bin + $E22: $2BA0,$0750,$02,$22.
        // Obj_PathSwap / loc_1CE54 sets art_tile bit 15 from subtype bit 5
        // on a rightward crossing; initialization merely records the side.
        ObjectSpawn marker = new ObjectSpawn(0x2BA0, 0x750, 2, 0x22, 0, false, 0);
        ObjectManager manager = objectManager(marker);
        TestableSprite sonic = new TestableSprite("sonic");
        sonic.setCentreX((short) 0x2C00);
        sonic.setCentreY((short) 0x600);
        manager.applyInlinePlaneSwitcher(marker, sonic);
        assertEquals(false, sonic.isHighPriority(), "teleport beyond the marker skips the priority write");
        manager = objectManager(marker);
        sonic.setCentreX((short) 0x2B9F);
        sonic.setCentreY((short) 0x7AD);
        manager.applyInlinePlaneSwitcher(marker, sonic);
        var before = manager.rewindSnapshottable().capture();
        sonic.setCentreX((short) 0x2BA0);
        manager.applyInlinePlaneSwitcher(marker, sonic);
        assertEquals(true, sonic.isHighPriority(), "the arena floor is inside the marker's $80 half-span");
        assertEquals(0x0C, sonic.getTopSolidBit() & 0xFF);
        manager.rewindSnapshottable().restore(before);
        sonic.setHighPriority(false);
        manager.applyInlinePlaneSwitcher(marker, sonic);
        assertEquals(true, sonic.isHighPriority(), "restored latch replays the priority write");
        sonic.setCentreX((short) 0x2B9F);
        manager.applyInlinePlaneSwitcher(marker, sonic);
        assertEquals(false, sonic.isHighPriority(), "leftward crossing restores low priority");
    }

    private static ObjectManager objectManager(ObjectSpawn switcher) {
        ObjectManager objectManager = new ObjectManager(
                List.of(switcher),
                new ObjectRegistry() {
                    @Override
                    public ObjectInstance create(ObjectSpawn spawn) {
                        return null;
                    }

                    @Override
                    public void reportCoverage(List<ObjectSpawn> spawns) {
                    }

                    @Override
                    public String getPrimaryName(int objectId) {
                        return "Test";
                    }
                },
                switcher.objectId(),
                new PlaneSwitcherConfig((byte) 0x0C, (byte) 0x0D, (byte) 0x0E, (byte) 0x0F),
                null,
                null,
                null,
                null);
        objectManager.reset(0x060A);
        return objectManager;
    }

    static class TestableSprite extends AbstractPlayableSprite {
        TestableSprite(String code) {
            super(code, (short) 0, (short) 0);
        }

        @Override
        public void draw() {
        }

        @Override
        public void defineSpeeds() {
        }

        @Override
        protected void createSensorLines() {
        }
    }

    private static final class InlineMarker extends AbstractObjectInstance
            implements InlinePlaneSwitcher {
        private InlineMarker(ObjectSpawn spawn) {
            super(spawn, "InlinePathSwap");
        }

        @Override public void update(int vIntRunCount, com.openggf.game.PlayableEntity player) { }
        @Override public void appendRenderCommands(java.util.List<com.openggf.graphics.GLCommand> commands) { }
    }
}
