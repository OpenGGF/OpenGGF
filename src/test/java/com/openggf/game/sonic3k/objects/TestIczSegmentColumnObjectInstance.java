package com.openggf.game.sonic3k.objects;

import com.openggf.game.GameModule;
import com.openggf.game.solid.ContactKind;
import com.openggf.game.solid.ObjectSolidExecutionContext;
import com.openggf.game.solid.PlayerSolidContactResult;
import com.openggf.game.solid.PostContactState;
import com.openggf.game.solid.PreContactState;
import com.openggf.game.solid.SolidCheckpointBatch;
import com.openggf.game.sonic1.Sonic1GameModule;
import com.openggf.game.sonic3k.Sonic3kGameModule;
import com.openggf.game.sonic3k.Sonic3kObjectArtKeys;
import com.openggf.game.sonic3k.Sonic3kPlcArtRegistry;
import com.openggf.game.sonic3k.constants.Sonic3kConstants;
import com.openggf.game.sonic3k.constants.Sonic3kObjectIds;
import com.openggf.level.objects.AbstractObjectInstance;
import com.openggf.level.objects.ObjectInstance;
import com.openggf.level.objects.ObjectManager;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.RomObjectCodePointerProvider;
import com.openggf.level.objects.SolidObjectParams;
import com.openggf.level.objects.StubObjectServices;
import com.openggf.tests.TestablePlayableSprite;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

public class TestIczSegmentColumnObjectInstance {

    @BeforeEach
    public void resetSharedTestState() {
        // Clear any gameplay session leaked by a prior test in this fork. The registry
        // derives the zone set from GameServices.levelOrNull(); a leaked SKL-zone level
        // makes the ICZ id resolve to a PlaceholderObjectInstance. Clearing it restores
        // currentRomZoneId()==-1 -> S3KL default. (Parallel-suite flake fix.)
        com.openggf.game.session.SessionManager.clear();
        com.openggf.level.objects.AbstractObjectInstance.resetCameraBoundsForTests();
    }

    @Test
    public void registryCreatesIczSegmentColumnForId0xB3InS3klZoneSet() {
        Sonic3kObjectRegistry registry = new Sonic3kObjectRegistry();
        ObjectSpawn spawn = new ObjectSpawn(0x1200, 0x0580, Sonic3kObjectIds.ICZ_SEGMENT_COLUMN, 0, 0, false, 0);

        ObjectInstance instance = registry.create(spawn);

        assertTrue(instance instanceof IczSegmentColumnObjectInstance);
    }

    @Test
    public void primaryNameFor0xB3MatchesS3klPointerTable() {
        Sonic3kObjectRegistry registry = new Sonic3kObjectRegistry();
        assertEquals("ICZSegmentColumn", registry.getPrimaryName(Sonic3kObjectIds.ICZ_SEGMENT_COLUMN));
    }

    @Test
    public void subtypeZeroBuildsThreeRomStackSegments() {
        IczSegmentColumnObjectInstance column = new IczSegmentColumnObjectInstance(
                new ObjectSpawn(0x1200, 0x0580, Sonic3kObjectIds.ICZ_SEGMENT_COLUMN, 0, 0, false, 0));

        List<IczSegmentColumnObjectInstance.SegmentSpec> specs = column.segmentSpecsForTesting();

        assertEquals(3, specs.size());
        assertEquals(new IczSegmentColumnObjectInstance.SegmentSpec(0, 0x1200, 0x0580, 0x0A), specs.get(0));
        assertEquals(new IczSegmentColumnObjectInstance.SegmentSpec(2, 0x1200, 0x0560, 0x0A), specs.get(1));
        assertEquals(new IczSegmentColumnObjectInstance.SegmentSpec(4, 0x1200, 0x0540, 0x0A), specs.get(2));
    }

    @Test
    public void nonzeroSubtypeBuildsFourSegmentsWithTopCapFrame() {
        IczSegmentColumnObjectInstance column = new IczSegmentColumnObjectInstance(
                new ObjectSpawn(0x1200, 0x0580, Sonic3kObjectIds.ICZ_SEGMENT_COLUMN, 2, 0, false, 0));

        List<IczSegmentColumnObjectInstance.SegmentSpec> specs = column.segmentSpecsForTesting();

        assertEquals(4, specs.size());
        assertEquals(new IczSegmentColumnObjectInstance.SegmentSpec(0, 0x1200, 0x0580, 0x0A), specs.get(0));
        assertEquals(new IczSegmentColumnObjectInstance.SegmentSpec(2, 0x1200, 0x0560, 0x0A), specs.get(1));
        assertEquals(new IczSegmentColumnObjectInstance.SegmentSpec(4, 0x1200, 0x0540, 0x0A), specs.get(2));
        assertEquals(new IczSegmentColumnObjectInstance.SegmentSpec(6, 0x1200, 0x0520, 0x03), specs.get(3));
    }

    @Test
    public void segmentUsesSolidObjectFullExtentsFromDisassembly() {
        IczSegmentColumnObjectInstance.Segment segment =
                IczSegmentColumnObjectInstance.Segment.forTesting(0x1200, 0x0580, 0, null);

        SolidObjectParams params = segment.getSolidParams();

        assertEquals(0x2B, params.halfWidth());
        assertEquals(0x10, params.airHalfHeight());
        assertEquals(0x10, params.groundHalfHeight());
        assertEquals(0x20, segment.getTopLandingHalfWidth(null, params.halfWidth()));
        assertEquals(5, segment.getPriorityBucket());
    }

    @Test
    public void segmentExposesRomCodePointerWordForS3kTailsCpuInteract() {
        IczSegmentColumnObjectInstance.Segment segment =
                IczSegmentColumnObjectInstance.Segment.forTesting(0x1200, 0x0580, 0, null);

        assertTrue(segment instanceof RomObjectCodePointerProvider);
        assertEquals(0x0008, ((RomObjectCodePointerProvider) segment).romObjectCodePointerHighWord(),
                "Obj_ICZSegmentColumn child segments install loc_8ABB0 in word 0; "
                        + "S3K Tails_CPU_interact stores the pointer high word "
                        + "(docs/skdisasm/sonic3k.asm:188708-188731,26816-26843)");
    }

    @Test
    public void iczPlanIncludesLevelArtEntryForWallAndColumnMappings() {
        Sonic3kPlcArtRegistry.ZoneArtPlan plan = Sonic3kPlcArtRegistry.getPlan(0x05, 0);

        Sonic3kPlcArtRegistry.LevelArtEntry entry = plan.levelArt().stream()
                .filter(e -> Sonic3kObjectArtKeys.ICZ_WALL_AND_COLUMN.equals(e.key()))
                .findFirst()
                .orElse(null);

        assertNotNull(entry);
        assertEquals(Sonic3kConstants.MAP_ICZ_WALL_AND_COLUMN_ADDR, entry.mappingAddr());
        assertEquals(1, entry.artTileBase());
        assertEquals(2, entry.palette());
    }

    @Test
    public void iczPlanIncludesLevelArtEntryForSegmentColumnDebrisMappings() {
        Sonic3kPlcArtRegistry.ZoneArtPlan plan = Sonic3kPlcArtRegistry.getPlan(0x05, 0);

        Sonic3kPlcArtRegistry.LevelArtEntry entry = plan.levelArt().stream()
                .filter(e -> Sonic3kObjectArtKeys.ICZ_PLATFORMS.equals(e.key()))
                .findFirst()
                .orElse(null);

        assertNotNull(entry);
        assertEquals(Sonic3kConstants.MAP_ICZ_PLATFORMS_ADDR, entry.mappingAddr());
        assertEquals(Sonic3kConstants.ARTTILE_ICZ_MISC1, entry.artTileBase());
        assertEquals(2, entry.palette());
    }

    @Test
    public void breakDebrisSpecsMatchChildObjDat8AAEAAndIndexedVelocities() {
        List<IczSegmentColumnObjectInstance.BreakDebrisSpec> specs =
                IczSegmentColumnObjectInstance.breakDebrisSpecsForTesting(0x1200, 0x0580);

        assertEquals(12, specs.size());
        assertEquals(new IczSegmentColumnObjectInstance.BreakDebrisSpec(
                0, 0x11F4, 0x0578, 0x200, -0x200, 0x0C), specs.get(0));
        assertEquals(new IczSegmentColumnObjectInstance.BreakDebrisSpec(
                2, 0x11FC, 0x0578, -0x300, -0x200, 0x0C), specs.get(1));
        assertEquals(new IczSegmentColumnObjectInstance.BreakDebrisSpec(
                8, 0x11F4, 0x0580, 0, -0x200, 0x0C), specs.get(4));
        assertEquals(new IczSegmentColumnObjectInstance.BreakDebrisSpec(
                22, 0x120C, 0x0588, 0x200, -0x200, 0x0C), specs.get(11));
    }

    @Test
    public void breakDebrisSpawnCreatesTwelveVisualChildrenAfterCurrent() {
        ObjectManager objectManager = mock(ObjectManager.class);
        IczSegmentColumnObjectInstance.Segment segment =
                IczSegmentColumnObjectInstance.Segment.forTesting(0x1200, 0x0580, 0, null);
        segment.setServices(new StubObjectServices() {
            @Override
            public ObjectManager objectManager() {
                return objectManager;
            }
        });

        segment.spawnBreakDebrisForTesting();

        ArgumentCaptor<ObjectInstance> captor = ArgumentCaptor.forClass(ObjectInstance.class);
        verify(objectManager, times(12)).addDynamicObjectAfterCurrent(captor.capture());
        List<ObjectInstance> debris = captor.getAllValues();
        assertTrue(debris.stream().allMatch(IczSegmentColumnObjectInstance.BreakDebris.class::isInstance));

        IczSegmentColumnObjectInstance.BreakDebris first =
                (IczSegmentColumnObjectInstance.BreakDebris) debris.get(0);
        assertEquals(0x11F4, first.getX());
        assertEquals(0x0578, first.getY());
        assertEquals(0x0C, first.getMappingFrameForTesting());
    }
    @ParameterizedTest
    @CsvSource({"true,1024,true,false,true", "true,0,true,false,false",
            "true,1024,false,false,false", "true,1024,true,true,false",
            "false,1024,true,false,false", "false,1536,true,false,true"})
    void baseBreakAcceptsMovingGroundRollWithoutDash(boolean noDash, int speed,
            boolean rolling, boolean airborne, boolean breaks) {
        var base = IczSegmentColumnObjectInstance.Segment.forTesting(0x1200, 0x580, 0, null);
        var player = new TestablePlayableSprite("sonic", (short) 0x11D0, (short) 0x580);
        GameModule module = noDash ? new Sonic1GameModule() : new Sonic3kGameModule();
        player.setGameRulesForTest(module.getPolicies().rules());
        var preContact = new PreContactState((short) speed, (short) 0, rolling, airborne, rolling ? 2 : 0);
        var contact = new PlayerSolidContactResult(ContactKind.SIDE, false, false, true, false,
                preContact, PostContactState.ZERO, 0);
        var checkpoint = mock(ObjectSolidExecutionContext.class);
        when(checkpoint.resolveSolidNowAll()).thenReturn(new SolidCheckpointBatch(base, Map.of(player, contact)));
        base.setServices(new StubObjectServices() {
            @Override public ObjectSolidExecutionContext solidExecution() { return checkpoint; }
        }.withIsolatedObjectManager());

        base.update(0, player);

        assertEquals(breaks, base.isDestroyed());
        assertEquals(breaks ? speed : 0, player.getGSpeed());
    }

    @Test
    void breakDebrisRetainsItsSlotUntilTheNextDispatch() {
        var services = new StubObjectServices().withIsolatedObjectManager();
        var manager = services.objectManager();
        var segment = IczSegmentColumnObjectInstance.Segment.forTesting(160, 440, 0, null);
        segment.setServices(services);
        segment.spawnBreakDebrisForTesting();
        var debris = manager.activeObjectsOfType(IczSegmentColumnObjectInstance.BreakDebris.class).getFirst();
        int slot = debris.getSlotIndex();
        assertTrue(slot >= 0);

        AbstractObjectInstance.updateCameraBounds(0, 0, 320, 224, 0);
        int birthX = debris.getX();
        int birthY = debris.getY();
        debris.update(1, null);
        assertEquals(birthX, debris.getX(), "birth dispatch only sets up the routine");
        assertEquals(birthY, debris.getY(), "birth dispatch only sets up the routine");
        assertFalse(debris.isDestroyed());
        debris.update(2, null);
        assertTrue(debris.getX() != birthX || debris.getY() != birthY);
        assertFalse(debris.isDestroyed(), "Go_Delete_Sprite leaves the SST live on the scheduling pass");
        assertEquals(slot, debris.getSlotIndex());

        debris.update(3, null);
        assertTrue(debris.isDestroyed(), "Delete_Current_Sprite runs on the next dispatch");
    }

    @Test
    void oneLandingWritesSixteenOnceAndNormalUpdatesDoNotRewriteIt() throws Exception {
        var bridge = mock(com.openggf.game.sonic3k.Sonic3kLevelEventManager.class);
        var services = new StubObjectServices() {
            @Override public com.openggf.game.LevelEventProvider levelEventProvider() { return bridge; }
            @Override public com.openggf.game.solid.ObjectSolidExecutionContext solidExecution() {
                return com.openggf.game.solid.ObjectSolidExecutionContext.inert();
            }
        }.withIsolatedObjectManager();
        var root = new IczSegmentColumnObjectInstance(
                new ObjectSpawn(0x1200, 0x580, Sonic3kObjectIds.ICZ_SEGMENT_COLUMN, 0, 0, false, 0));
        root.setServices(services);
        root.update(0, null);
        var segments = services.objectManager().getActiveObjects().stream()
                .filter(IczSegmentColumnObjectInstance.Segment.class::isInstance)
                .map(IczSegmentColumnObjectInstance.Segment.class::cast).toList();
        assertEquals(3, segments.size());
        var falling = segments.get(1);
        var start = falling.getClass().getDeclaredMethod("startCascadeWait");
        start.setAccessible(true);
        start.invoke(falling); // component inlet: upper segment's predecessor broke
        for (int tick = 0; tick < 128; tick++) falling.update(tick, null);
        verify(bridge, times(1)).triggerScreenShake(0x10);
        for (int tick = 128; tick < 160; tick++) root.update(tick, null);
        org.mockito.Mockito.verifyNoMoreInteractions(bridge);
    }

}
