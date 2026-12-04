package com.openggf.game.sonic3k.objects;

import com.openggf.level.objects.ObjectSpawn;
import org.junit.jupiter.api.Test;
import com.openggf.game.PlayerCharacter;
import com.openggf.game.sonic3k.events.Sonic3kFBZEvents;
import com.openggf.game.sonic3k.runtime.FbzZoneRuntimeState;
import com.openggf.level.objects.ObjectServices;
import com.openggf.physics.ObjectTerrainUtils;
import com.openggf.physics.TerrainCheckResult;
import org.mockito.MockedStatic;

import static org.junit.jupiter.api.Assertions.*;

@org.junit.jupiter.api.parallel.Isolated
class TestFbzMagneticObjects {
    @Test
    void chainRendersFixedEndAndMovingLinksWithoutAnExtraPlatform() throws Exception {
        var platform = new FbzMagneticPlatformObjectInstance(spawn(0x74, 0x0F));
        var chain = new FbzMagneticPlatformChainObjectInstance(
                new ObjectSpawn(0x1000, 0x690, 0x74, 0x0F, 0, false, 0), platform);
        var renderer = org.mockito.Mockito.mock(com.openggf.level.render.PatternSpriteRenderer.class);
        var renders = org.mockito.Mockito.mock(com.openggf.level.objects.ObjectRenderManager.class);
        var services = org.mockito.Mockito.mock(ObjectServices.class);
        org.mockito.Mockito.when(services.renderManager()).thenReturn(renders);
        org.mockito.Mockito.when(renders.getRenderer(
                com.openggf.game.sonic3k.Sonic3kObjectArtKeys.FBZ_MAGNETIC_PLATFORM)).thenReturn(renderer);
        org.mockito.Mockito.when(renderer.isReady()).thenReturn(true);
        chain.setServices(services);

        chain.appendRenderCommands(java.util.List.of());
        org.mockito.Mockito.verify(renderer).drawFrameIndex(3, 0x1000, 0x70C, false, false);
        org.mockito.Mockito.verify(renderer, org.mockito.Mockito.never()).drawFrameIndex(
                org.mockito.ArgumentMatchers.eq(0), org.mockito.ArgumentMatchers.anyInt(),
                org.mockito.ArgumentMatchers.anyInt(), org.mockito.ArgumentMatchers.anyBoolean(),
                org.mockito.ArgumentMatchers.anyBoolean());
        org.mockito.Mockito.verifyNoMoreInteractions(org.mockito.Mockito.ignoreStubs(renderer));

        org.mockito.Mockito.clearInvocations(renderer);
        setField(platform, "y", 0x6D8); // $28 pixels of rise: two links, final link shortened.
        chain.appendRenderCommands(java.util.List.of());
        var order = org.mockito.Mockito.inOrder(org.mockito.Mockito.ignoreStubs(renderer));
        order.verify(renderer).drawFrameIndex(3, 0x1000, 0x70C, false, false);
        order.verify(renderer).drawFrameIndex(2, 0x1000, 0x6F0, false, false);
        order.verify(renderer).drawFrameIndex(1, 0x1000, 0x710, false, false);
        order.verifyNoMoreInteractions();
        assertEquals(0x690, chain.getY(), "multi-sprite culling anchor stays fixed while links move");
        assertEquals(0x80, chain.getOnScreenHalfHeight());
    }

    @Test
    void movingPlatformClearsRolledPushAtCurrentRadiusLowerBoundary() throws Exception {
        com.openggf.tests.TestEnvironment.configureGameModuleFixture(
                com.openggf.tests.rules.SonicGame.SONIC_3K);
        try {
            var camera = new com.openggf.camera.Camera();
            camera.setX((short) 0xF20);
            camera.setY((short) 0x680);
            com.openggf.level.objects.AbstractObjectInstance.updateCameraBounds(0xF20, 0x680, 0x1060, 0x760, 0);
            var services = new com.openggf.level.objects.TestObjectServices().withCamera(camera);
            var manager = new com.openggf.level.objects.ObjectManager(java.util.List.of(),
                    new Sonic3kObjectRegistry(), 0, null, null,
                    com.openggf.graphics.GraphicsManager.getInstance(), camera, services);
            manager.reset(0xF20);
            var platform = manager.createDynamicObject(() ->
                    new FbzMagneticPlatformObjectInstance(spawn(0x74, 0x0F)));
            platform.snapshotPreUpdatePosition();
            setField(platform, "chainAllocationAttempted", true);
            var player = new MagneticContactPlayer();
            player.setRolling(true);
            player.applyRollingRadii(false);
            player.setCentreX((short) (platform.getX() - 0x23));
            player.setCentreY((short) (platform.getY() + player.getYRadius() - 6));
            player.setXSpeed((short) 0x100);
            player.setGSpeed((short) 0x100);
            manager.processImmediateInlineSolidCheckpoint(platform, player, java.util.List.of());
            assertTrue(player.getPushing());
            assertTrue(manager.hasObjectPushingBit(player));

            setField(platform, "yVelocity", -0x100);
            try (MockedStatic<ObjectTerrainUtils> terrain = org.mockito.Mockito.mockStatic(ObjectTerrainUtils.class)) {
                terrain.when(() -> ObjectTerrainUtils.checkFloorDist(0x1000, 0x6FF, 0x0F))
                        .thenReturn(TerrainCheckResult.noCollision());
                platform.update(1, player);
            }
            manager.processImmediateInlineSolidCheckpoint(platform, player, java.util.List.of());
            assertFalse(player.getPushing(), "loc_1DE8C rejects the exact live-radius lower boundary");
            assertFalse(manager.hasObjectPushingBit(player), "loc_1E0A2 clears the same moving object's bit");
        } finally {
            com.openggf.game.session.SessionManager.clear();
            com.openggf.game.GameModuleRegistry.reset();
            com.openggf.level.objects.AbstractObjectInstance.resetCameraBoundsForTests();
        }
    }

    private static final class MagneticContactPlayer extends com.openggf.sprites.playable.Sonic {
        private MagneticContactPlayer() {
            super("FBZ_MAGNETIC_CONTACT", (short) 0, (short) 0);
            setGameRulesForTest(com.openggf.game.rules.GameRules.SONIC_3K);
            setWidth(20);
            setHeight(38);
        }
    }

    @Test
    void ceilingContactWaitsWithoutDriftingFractionOrVelocity() throws Exception {
        var events = new Sonic3kFBZEvents();
        events.init(0);
        events.setMagneticState(Sonic3kFBZEvents.MagneticPolarity.ACTIVE, 1);
        var runtime = new FbzZoneRuntimeState(0, PlayerCharacter.SONIC_AND_TAILS, events);
        var platform = new FbzMagneticPlatformObjectInstance(spawn(0x74, 0x0F));
        ObjectServices services = org.mockito.Mockito.mock(ObjectServices.class);
        org.mockito.Mockito.when(services.zoneRuntimeState()).thenReturn(runtime);
        platform.setServices(services);
        setField(platform, "chainAllocationAttempted", true);
        setField(platform, "rising", true);
        setField(platform, "yFixed", 0x0700A000);
        setField(platform, "yVelocity", -0x80);
        try (MockedStatic<ObjectTerrainUtils> terrain = org.mockito.Mockito.mockStatic(ObjectTerrainUtils.class)) {
            terrain.when(() -> ObjectTerrainUtils.checkNativeUpwardCeilingDist(0x1000, 0x700, 0x0F))
                    .thenReturn(new TerrainCheckResult(-1, (byte) 0, 1));
            platform.update(0, null);
            assertEquals(0x701, platform.getY());
            assertEquals(0x2000, platform.yFraction());
            terrain.clearInvocations();
            for (int frame = 1; frame <= 12; frame++) platform.update(frame, null);
            terrain.verifyNoInteractions();
            assertEquals(0x701, platform.getY());
            assertEquals(0x2000, platform.yFraction(), "loc_3B450 preserves the entire stationary position");

            events.setMagneticState(Sonic3kFBZEvents.MagneticPolarity.INACTIVE, 2);
            platform.update(13, null);
            terrain.verifyNoInteractions();
            assertEquals(0x701, platform.getY(), "release changes the routine without moving");
            assertEquals(0x2000, platform.yFraction());
        }
    }

    @Test
    void platformBalanceUsesNativeWidthPixelsAtLeftBoundary() {
        FbzMagneticPlatformObjectInstance platform = new FbzMagneticPlatformObjectInstance(
                new ObjectSpawn(0x2540, 0x0570, 0x74, 0x0F, 0, false, 1));

        assertEquals(0x18, platform.getBalanceWidthPixels(),
                "Obj_FBZMagneticPlatform initializes width_pixels=$18 for Sonic_Move balance");
        assertEquals(2, 0x252A + platform.getBalanceWidthPixels() - platform.getX(),
                "FBZ f13930 must land exactly on Sonic's non-balancing d1==2 boundary");
    }

    @Test
    void solidObjectFullOffsetKeepsD3AsAnchorOffsetAndCarriesFromD2Surface() {
        var platform = new FbzMagneticPlatformObjectInstance(spawn(0x74, 0x0E));
        var params = platform.getSolidParams();

        assertEquals(8, params.groundHalfHeight(),
                "loc_3B462 continued ride subtracts d2=$8 from platform Y");
        assertEquals(-9, params.offsetY(),
                "SolidObjectFull_Offset d3=-9 shifts the collision anchor, not the surface radius");
        assertEquals(platform.getY() - 8 - 9 - 0x13,
                platform.getY() + params.offsetY()
                        - params.groundHalfHeight() - 0x13);
    }

    @Test
    void spikeBallSubtypesAndPlatformChainDecodeFromRom() {
        assertEquals(FbzMagneticSpikeBallObjectInstance.Kind.BALL,
                new FbzMagneticSpikeBallObjectInstance(spawn(0x73, 0)).kind());
        assertEquals(FbzMagneticSpikeBallObjectInstance.Kind.STATIC_BALL,
                new FbzMagneticSpikeBallObjectInstance(spawn(0x73, 1)).kind());
        assertEquals(FbzMagneticSpikeBallObjectInstance.Kind.FIELD_WIDE,
                new FbzMagneticSpikeBallObjectInstance(spawn(0x73, 0x80)).kind());
        assertEquals(FbzMagneticSpikeBallObjectInstance.Kind.FIELD_NARROW,
                new FbzMagneticSpikeBallObjectInstance(spawn(0x73, 0x81)).kind());

        FbzMagneticPlatformObjectInstance platform =
                new FbzMagneticPlatformObjectInstance(spawn(0x74, 0x0F));
        assertEquals(0xD0, platform.maximumRise());
        assertEquals(8, platform.maximumVisibleChainPieces());
    }

    @Test
    void bothConsumersObserveTheSharedBitOnEachConsecutiveEdge() {
        Sonic3kFBZEvents events = new Sonic3kFBZEvents();
        events.init(0);
        FbzZoneRuntimeState runtime = new FbzZoneRuntimeState(0, PlayerCharacter.SONIC_AND_TAILS, events);
        ObjectServices services = org.mockito.Mockito.mock(ObjectServices.class);
        org.mockito.Mockito.when(services.zoneRuntimeState()).thenReturn(runtime);
        var field = new FbzMagneticSpikeBallObjectInstance(spawn(0x73, 0x80));
        var platform = new FbzMagneticPlatformObjectInstance(spawn(0x74, 0x0F));
        field.setServices(services);
        platform.setServices(services);

        events.advanceMagneticPhase(0x00FF);
        assertFalse(field.magneticActive());
        assertFalse(platform.magneticActive());
        events.advanceMagneticPhase(0x0100);
        assertTrue(field.magneticActive());
        assertTrue(platform.magneticActive());
        events.advanceMagneticPhase(0x0200);
        assertFalse(field.magneticActive());
        assertFalse(platform.magneticActive());
    }

    @Test
    void platformStopsFallingAfterFirstLandingAndUsesRadius10ForCeiling() throws Exception {
        FbzMagneticPlatformObjectInstance platform =
                new FbzMagneticPlatformObjectInstance(spawn(0x74, 0x0F));
        ObjectServices services = org.mockito.Mockito.mock(ObjectServices.class);
        platform.setServices(services);
        setField(platform, "chainAllocationAttempted", true);

        try (MockedStatic<ObjectTerrainUtils> terrain =
                org.mockito.Mockito.mockStatic(ObjectTerrainUtils.class)) {
            terrain.when(() -> ObjectTerrainUtils.checkFloorDist(0x1000, 0x700, 0x0F))
                    .thenReturn(new TerrainCheckResult(-1, (byte) 0, 1));
            platform.update(0, null);
            assertEquals(0x6FF, platform.getY(), "the initial one-pixel landing seam must use radius $0F");
            assertEquals(0x10, platform.collisionRadius());

            terrain.clearInvocations();
            platform.update(1, null);
            terrain.verifyNoInteractions();
            assertEquals(0x6FF, platform.getY(),
                    "loc_3B3EC must wait without a second falling-floor probe");

            setField(platform, "rising", true);
            terrain.when(() -> ObjectTerrainUtils.checkNativeUpwardCeilingDist(
                            org.mockito.ArgumentMatchers.eq(0x1000),
                            org.mockito.ArgumentMatchers.anyInt(),
                            org.mockito.ArgumentMatchers.eq(0x10)))
                    .thenReturn(TerrainCheckResult.noCollision());
            platform.update(2, null);
            terrain.verify(() -> ObjectTerrainUtils.checkNativeUpwardCeilingDist(
                    org.mockito.ArgumentMatchers.eq(0x1000),
                    org.mockito.ArgumentMatchers.anyInt(),
                    org.mockito.ArgumentMatchers.eq(0x10)));
        }
    }

    @Test
    void returningToTheFallingRoutineRestoresTheNativeRadiusF() throws Exception {
        Sonic3kFBZEvents events = new Sonic3kFBZEvents();
        events.init(0);
        FbzZoneRuntimeState runtime = new FbzZoneRuntimeState(
                0, PlayerCharacter.SONIC_AND_TAILS, events);
        ObjectServices services = org.mockito.Mockito.mock(ObjectServices.class);
        org.mockito.Mockito.when(services.zoneRuntimeState()).thenReturn(runtime);
        FbzMagneticPlatformObjectInstance platform =
                new FbzMagneticPlatformObjectInstance(spawn(0x74, 0x0F));
        platform.setServices(services);
        setField(platform, "chainAllocationAttempted", true);

        try (MockedStatic<ObjectTerrainUtils> terrain =
                org.mockito.Mockito.mockStatic(ObjectTerrainUtils.class)) {
            terrain.when(() -> ObjectTerrainUtils.checkFloorDist(0x1000, 0x700, 0x0F))
                    .thenReturn(new TerrainCheckResult(-1, (byte) 0, 1));
            platform.update(0, null);
            assertEquals(0x10, platform.collisionRadius());

            events.setMagneticState(Sonic3kFBZEvents.MagneticPolarity.ACTIVE, 1);
            terrain.when(() -> ObjectTerrainUtils.checkFloorDist(0x1000, 0x6FF, 0x10))
                    .thenReturn(TerrainCheckResult.noCollision());
            platform.update(1, null);

            events.setMagneticState(Sonic3kFBZEvents.MagneticPolarity.INACTIVE, 2);
            terrain.when(() -> ObjectTerrainUtils.checkNativeUpwardCeilingDist(
                            org.mockito.ArgumentMatchers.eq(0x1000),
                            org.mockito.ArgumentMatchers.anyInt(),
                            org.mockito.ArgumentMatchers.eq(0x10)))
                    .thenReturn(TerrainCheckResult.noCollision());
            platform.update(2, null);

            assertEquals(0x0F, platform.collisionRadius(),
                    "loc_3B450 restores y_radius=$F before returning to loc_3B3C0");
        }
    }

    @Test
    void spikeBallHoldsAtTheNativeCeilingUntilTheMagnetTurnsOff() {
        Sonic3kFBZEvents events = new Sonic3kFBZEvents();
        events.init(0);
        FbzZoneRuntimeState runtime = new FbzZoneRuntimeState(0, PlayerCharacter.SONIC_AND_TAILS, events);
        ObjectServices services = org.mockito.Mockito.mock(ObjectServices.class);
        org.mockito.Mockito.when(services.zoneRuntimeState()).thenReturn(runtime);
        var ball = new FbzMagneticSpikeBallObjectInstance(spawn(0x73, 0));
        ball.setServices(services);
        events.setMagneticState(Sonic3kFBZEvents.MagneticPolarity.ACTIVE, 0);

        try (MockedStatic<ObjectTerrainUtils> terrain =
                org.mockito.Mockito.mockStatic(ObjectTerrainUtils.class)) {
            terrain.when(() -> ObjectTerrainUtils.checkFloorDist(
                            org.mockito.ArgumentMatchers.anyInt(),
                            org.mockito.ArgumentMatchers.anyInt(),
                            org.mockito.ArgumentMatchers.anyInt()))
                    .thenReturn(TerrainCheckResult.noCollision());
            ball.update(0, null);
            assertTrue(ball.rising(), "loc_3B1B2 switches to the rising pointer while the magnet is on");

            terrain.when(() -> ObjectTerrainUtils.checkNativeUpwardCeilingDist(
                            org.mockito.ArgumentMatchers.eq(0x1000),
                            org.mockito.ArgumentMatchers.anyInt(),
                            org.mockito.ArgumentMatchers.eq(0xA)))
                    .thenReturn(new TerrainCheckResult(-2, (byte) 0, 1));
            ball.update(1, null);
            assertTrue(ball.settled(), "loc_3B1C4 stops at the ObjCheckCeilingDist contact");
            int heldY = ball.getY();
            int heldFraction = ball.yFraction();

            terrain.clearInvocations();
            ball.update(2, null);
            ball.update(3, null);
            terrain.verifyNoInteractions();
            assertEquals(heldY, ball.getY(), "loc_3B1EA runs no MoveSprite2");
            assertEquals(heldFraction, ball.yFraction());

            events.setMagneticState(Sonic3kFBZEvents.MagneticPolarity.INACTIVE, 1);
            ball.update(4, null);
            assertFalse(ball.rising());
            assertEquals(heldY, ball.getY(), "the switch to loc_3B18C happens after the wait check");
            ball.update(5, null);
            assertEquals(heldY, ball.getY(), "the first fall step moves with zero speed");
            ball.update(6, null);
            assertEquals(0x58 << 8, ((ball.getY() - heldY) << 16) + ball.yFraction() - heldFraction,
                    "the second fall step moves by the first +$58 gravity step");
        }
    }

    private static void setField(Object target, String name, Object value) throws Exception {
        var field = target.getClass().getDeclaredField(name);
        field.setAccessible(true);
        field.set(target, value);
    }

    private static ObjectSpawn spawn(int id, int subtype) {
        return new ObjectSpawn(0x1000, 0x700, id, subtype, 0, false, 1);
    }
}
