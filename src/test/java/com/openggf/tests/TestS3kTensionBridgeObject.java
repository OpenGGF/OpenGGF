package com.openggf.tests;

import com.openggf.game.sonic3k.Sonic3kPlcArtRegistry;
import com.openggf.game.sonic3k.Sonic3kObjectArtKeys;
import com.openggf.game.sonic3k.Sonic3kPlcArtRegistry.LevelArtEntry;
import com.openggf.game.sonic3k.constants.Sonic3kConstants;
import com.openggf.game.sonic3k.constants.Sonic3kObjectIds;
import com.openggf.game.sonic3k.objects.Sonic3kObjectRegistry;
import com.openggf.game.sonic3k.objects.TensionBridgeObjectInstance;
import com.openggf.camera.Camera;
import com.openggf.graphics.GraphicsManager;
import com.openggf.level.objects.AbstractObjectInstance;
import com.openggf.level.objects.ObjectInstance;
import com.openggf.level.objects.ObjectManager;
import com.openggf.level.objects.ObjectPlayerQuery;
import com.openggf.level.objects.StubObjectServices;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.SolidObjectParams;
import com.openggf.tools.Sonic3kObjectProfile;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TestS3kTensionBridgeObject {

    // Clear any gameplay session leaked by a prior test in this fork so the registry
    // resolves the S3KL zone set (not a leaked SKL zone). Parallel-suite flake fix.
    @BeforeEach
    void clearLeakedGameplaySession() {
        com.openggf.game.session.SessionManager.clear();
    }

    @Test
    void nativeChildGroupsAndPieceOriginsCullBeforeSegmentSubmission() {
        var renderer = org.mockito.Mockito.mock(com.openggf.level.render.PatternSpriteRenderer.class);
        org.mockito.Mockito.when(renderer.isReady()).thenReturn(true);
        org.mockito.Mockito.when(renderer.getFrameBoundsForIndex(org.mockito.Mockito.anyInt()))
                .thenReturn(new com.openggf.level.render.PatternSpriteRenderer.FrameBounds(-8, -8, 7, 7));
        com.openggf.level.objects.AbstractObjectInstance.updateCameraBounds(0, 0, 320, 224, 0);
        for (int[] position : new int[][]{{640, 100}, {160, 300}}) {
            var bridge = drawingBridge(position[0], position[1], renderer);
            drawBridgeGroups(bridge);
        }
        org.mockito.Mockito.verify(renderer, org.mockito.Mockito.never()).drawFrameIndex(
                org.mockito.Mockito.anyInt(), org.mockito.Mockito.anyInt(), org.mockito.Mockito.anyInt(),
                org.mockito.Mockito.anyBoolean(), org.mockito.Mockito.anyBoolean());
        var edge = drawingBridge(8, 100, renderer);
        drawBridgeGroups(edge);
        org.mockito.Mockito.verify(renderer, org.mockito.Mockito.times(7)).drawFrameIndex(
                org.mockito.Mockito.anyInt(), org.mockito.Mockito.anyInt(), org.mockito.Mockito.eq(100),
                org.mockito.Mockito.eq(false), org.mockito.Mockito.eq(false));
        org.mockito.Mockito.verify(renderer, org.mockito.Mockito.never()).drawFrameIndex(
                org.mockito.Mockito.anyInt(), org.mockito.Mockito.eq(-24), org.mockito.Mockito.eq(100),
                org.mockito.Mockito.eq(false), org.mockito.Mockito.eq(false));
    }

    @Test
    void allocatesDisplayGroupsInTheNextFreeSlots() {
        var bridge = new TensionBridgeObjectInstance(
                new ObjectSpawn(160, 100, Sonic3kObjectIds.TENSION_BRIDGE, 12, 0, false, 100));
        var manager = admitBridge(bridge);
        assertDisplayGroupSlots(manager);

        var rewind = manager.rewindSnapshottable();
        var beforeUnload = rewind.capture();
        for (var actor : List.copyOf(manager.getActiveObjects())) {
            manager.removeDynamicObject(actor);
        }
        assertTrue(manager.getActiveObjects().isEmpty());
        rewind.restore(beforeUnload);
        assertDisplayGroupSlots(manager);
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 1})
    void rewindCapturesOnlyAdmittedDisplayGroups(int freeSlots) {
        var bridge = new TensionBridgeObjectInstance(
                new ObjectSpawn(160, 100, Sonic3kObjectIds.TENSION_BRIDGE, 12, 0, false, 100));
        var manager = admitBridge(bridge, freeSlots);

        assertEquals(1 + freeSlots, manager.getActiveObjects().size());
        manager.validateRewindReferenceClosure();
        var rewind = manager.rewindSnapshottable();
        rewind.restore(rewind.capture());
        assertEquals(1 + freeSlots, manager.getActiveObjects().size());
        manager.validateRewindReferenceClosure();
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 8})
    void retiringADisplayGroupLeavesTheBridgeRewindable(int retiredSegment) {
        var bridge = new TensionBridgeObjectInstance(
                new ObjectSpawn(160, 100, Sonic3kObjectIds.TENSION_BRIDGE, 12, 0, false, 100));
        var manager = admitBridge(bridge);
        var rewind = manager.rewindSnapshottable();
        var beforeRetirement = rewind.capture();
        var child = manager.getActiveObjects().stream()
                .filter(actor -> actor.getSpawn().subtype() == retiredSegment)
                .findFirst().orElseThrow();

        manager.removeDynamicObject(child);
        manager.validateRewindReferenceClosure();
        var afterRetirement = rewind.capture();
        rewind.restore(beforeRetirement);
        assertDisplayGroupSlots(manager);
        rewind.restore(afterRetirement);
        int survivingSegment = retiredSegment == 0 ? 8 : 0;
        assertEquals(List.of(survivingSegment), manager.getActiveObjects().stream()
                .filter(actor -> !(actor instanceof TensionBridgeObjectInstance))
                .map(actor -> actor.getSpawn().subtype()).toList());
        manager.validateRewindReferenceClosure();
    }

    private static void assertDisplayGroupSlots(ObjectManager manager) {
        var groups = manager.getActiveObjects().stream()
                .filter(object -> !(object instanceof TensionBridgeObjectInstance))
                .map(AbstractObjectInstance.class::cast)
                .sorted(java.util.Comparator.comparingInt(AbstractObjectInstance::getSlotIndex))
                .toList();
        assertEquals(List.of(41, 42), groups.stream().map(AbstractObjectInstance::getSlotIndex).toList());
        assertEquals(List.of(120, 216), groups.stream().map(AbstractObjectInstance::getX).toList());
    }

    private static void drawBridgeGroups(TensionBridgeObjectInstance bridge) {
        for (ObjectInstance object : admitBridge(bridge).getActiveObjects()) {
            object.appendRenderCommands(new java.util.ArrayList<>());
        }
    }

    private static ObjectManager admitBridge(TensionBridgeObjectInstance bridge) {
        return admitBridge(bridge, Integer.MAX_VALUE);
    }

    private static ObjectManager admitBridge(TensionBridgeObjectInstance bridge, int freeSlots) {
        ObjectManager[] manager = new ObjectManager[1];
        var services = new StubObjectServices() {
            @Override
            public ObjectManager objectManager() {
                return manager[0];
            }

            @Override
            public ObjectPlayerQuery playerQuery() {
                return org.mockito.Mockito.mock(ObjectPlayerQuery.class);
            }
        };
        var camera = org.mockito.Mockito.mock(Camera.class);
        org.mockito.Mockito.when(camera.getWidth()).thenReturn((short) 320);
        org.mockito.Mockito.when(camera.getHeight()).thenReturn((short) 224);
        manager[0] = new ObjectManager(List.of(), null, 0, null, null,
                GraphicsManager.getInstance(), camera, services);
        manager[0].addDynamicObjectAtSlot(bridge, 40);
        manager[0].reserveAllButNFreeSlots(freeSlots);
        bridge.update(0, null);
        return manager[0];
    }

    private static TensionBridgeObjectInstance drawingBridge(int x, int y,
            com.openggf.level.render.PatternSpriteRenderer renderer) {
        return new TensionBridgeObjectInstance(new ObjectSpawn(x, y, 0x6C, 12, 0, false, y)) {
            @Override protected com.openggf.level.render.PatternSpriteRenderer getRenderer(String key) {
                return renderer;
            }
        };
    }

    @Test
    void registryCreatesTensionBridgeInstance() {
        ObjectInstance instance = new Sonic3kObjectRegistry().create(
                new ObjectSpawn(0x1200, 0x0600, Sonic3kObjectIds.TENSION_BRIDGE, 0x0C, 0x00, false, 0));
        assertInstanceOf(TensionBridgeObjectInstance.class, instance);
    }

    @Test
    void objectUsesExpectedSolidParams() {
        // Subtype 0x8C: bit 7 = collapse variant, effective count = 0x0C = 12 segments
        TensionBridgeObjectInstance instance = new TensionBridgeObjectInstance(
                new ObjectSpawn(0x1200, 0x0600, Sonic3kObjectIds.TENSION_BRIDGE, 0x8C, 0x00, false, 0));
        SolidObjectParams params = instance.getSolidParams();
        // ROM: halfWidth = segCount * 8, offsetX = -8, offsetY = -8 (surface offset)
        assertEquals(12 * 8, params.halfWidth());
        assertEquals(0, params.airHalfHeight());
        assertEquals(0, params.groundHalfHeight());
        assertEquals(-8, params.offsetX());
        assertEquals(-8, params.offsetY());
        assertTrue(instance.isTopSolidOnly());
        assertEquals(4, instance.getPriorityBucket());
    }

    @Test
    void objectExposesRomBalanceWidth() {
        TensionBridgeObjectInstance instance = new TensionBridgeObjectInstance(
                new ObjectSpawn(0x1200, 0x0600, Sonic3kObjectIds.TENSION_BRIDGE, 0x8C, 0x00, false, 0));

        assertEquals(0x80, instance.getBalanceWidthPixels(),
                "Obj_TensionBridge writes width_pixels=$80; object-edge balance must not use the 16px sprite default");
    }

    @Test
    void artRegistryProvidesZoneSpecificBridgeSheets() {
        LevelArtEntry hcz = findLevelEntry(Sonic3kPlcArtRegistry.getPlan(0x01, 0).levelArt(),
                Sonic3kObjectArtKeys.TENSION_BRIDGE_HCZ);
        LevelArtEntry icz = findLevelEntry(Sonic3kPlcArtRegistry.getPlan(0x05, 0).levelArt(),
                Sonic3kObjectArtKeys.TENSION_BRIDGE_ICZ);
        LevelArtEntry lrz = findLevelEntry(Sonic3kPlcArtRegistry.getPlan(0x09, 0).levelArt(),
                Sonic3kObjectArtKeys.TENSION_BRIDGE_LRZ);

        assertEquals(Sonic3kConstants.MAP_TENSION_BRIDGE_ADDR, hcz.mappingAddr());
        assertEquals(Sonic3kConstants.ARTTILE_HCZ_TENSION_BRIDGE, hcz.artTileBase());
        assertEquals(2, hcz.palette());

        assertEquals(Sonic3kConstants.MAP_ICZ_TENSION_BRIDGE_ADDR, icz.mappingAddr());
        assertEquals(Sonic3kConstants.ARTTILE_ICZ_MISC1, icz.artTileBase());
        assertEquals(2, icz.palette());

        assertEquals(Sonic3kConstants.MAP_TENSION_BRIDGE_ADDR, lrz.mappingAddr());
        assertEquals(Sonic3kConstants.ARTTILE_LRZ_TENSION_BRIDGE, lrz.artTileBase());
        assertEquals(3, lrz.palette());
    }

    @Test
    void profileMarksTensionBridgeImplemented() {
        Sonic3kObjectProfile profile = new Sonic3kObjectProfile();
        assertTrue(profile.getImplementedIds().contains(Sonic3kObjectIds.TENSION_BRIDGE));
    }

    @Test
    void rideExitClearsOnObjectWithoutForcingAirborne() {
        TensionBridgeObjectInstance bridge = new TensionBridgeObjectInstance(
                new ObjectSpawn(0x1200, 0x0600, Sonic3kObjectIds.TENSION_BRIDGE, 0x0C, 0x00, false, 0));

        assertFalse(bridge.forceAirOnRideExit(),
                "sub_38AA2 must preserve a terrain landing made before the bridge clears Status_OnObj");
        assertEquals(0x0003, bridge.romObjectCodePointerHighWord(),
                "sub_13EFC must sample loc_387E0's ROM bank from a stood-on bridge");
        assertFalse(bridge.usesSlopeForNewLanding(),
                "sub_38AA2 first contact uses flat sub_1E410 before bent-segment ride seating");
        assertTrue(bridge.rejectsZeroDistanceTopSolidLanding(),
                "sub_1E410 rejects d0=0 and accepts only negative top overlap");
    }

    private static LevelArtEntry findLevelEntry(List<LevelArtEntry> entries, String key) {
        return entries.stream()
                .filter(entry -> key.equals(entry.key()))
                .findFirst()
                .orElseThrow(() -> new AssertionError("Missing art entry: " + key));
    }
}
