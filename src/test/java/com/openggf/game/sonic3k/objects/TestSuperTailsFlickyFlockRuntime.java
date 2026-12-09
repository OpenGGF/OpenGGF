package com.openggf.game.sonic3k.objects;

import com.openggf.camera.Camera;
import com.openggf.data.Rom;
import com.openggf.game.GameStateManager;
import com.openggf.game.PlayableEntity;
import com.openggf.game.rewind.identity.ObjectRefId;
import com.openggf.game.rewind.identity.PlayerRefId;
import com.openggf.game.rewind.identity.RewindIdentityTable;
import com.openggf.game.rewind.schema.RewindCaptureContext;
import com.openggf.game.sonic3k.Sonic3kObjectArtKeys;
import com.openggf.game.sonic3k.Sonic3kObjectArtProvider;
import com.openggf.game.sonic3k.Sonic3kSuperStateController;
import com.openggf.game.zone.ZoneRuntimeState;
import com.openggf.graphics.GLCommand;
import com.openggf.level.objects.AbstractObjectInstance;
import com.openggf.level.objects.NativeSstSlotAccess;
import com.openggf.level.objects.ObjectInstance;
import com.openggf.level.objects.ObjectManager;
import com.openggf.level.objects.ObjectRenderManager;
import com.openggf.level.objects.PoweredScreenAttackSpecial;
import com.openggf.level.objects.PoweredScreenAttackable;
import com.openggf.level.objects.RewindRecreateContext;
import com.openggf.level.objects.TestObjectServices;
import com.openggf.level.objects.TouchResponseAttackable;
import com.openggf.level.objects.TouchResponseProvider;
import com.openggf.level.objects.TouchResponseProfile;
import com.openggf.level.render.PatternSpriteRenderer;
import com.openggf.level.resources.KosinskiModuleQueue;
import com.openggf.sprites.playable.Tails;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;
import static org.mockito.Mockito.withSettings;

class TestSuperTailsFlickyFlockRuntime {

    @Test
    void spawnAndFlyAwayDestinationUseRomTopLeftOffsetOnBothAxes() throws Exception {
        Fixture fixture = new Fixture(List.of(), null);

        assertEquals(fixture.owner.getCentreX() - 0xC0, fixture.fixedX()[0] >> 8);
        assertEquals(fixture.owner.getCentreY() - 0xC0, fixture.intField("y0") >> 8);
        assertEquals(fixture.owner.getCentreX() - 0xC0,
                SuperTailsFlickyFlockObjectInstance.flyAwayDestinationXForTest(fixture.owner));
    }

    @Test
    void reverseGravityAddsTheCosineAfterFlippingTheOrbitAnchor() {
        int ownerY = 0x200;
        int angle = 0x20;

        assertEquals(ownerY + 0x20 + (com.openggf.physics.TrigLookupTable.cosHex(angle) >> 4),
                SuperTailsFlickyFlockObjectInstance.orbitDestinationYForTest(
                        ownerY, angle, true));
    }

    @Test
    void updateRequestsRomArtBeforeTheFirstRenderPass() {
        Fixture fixture = new Fixture(List.of(), null);
        ObjectRenderManager renderManager = mock(ObjectRenderManager.class);
        Sonic3kObjectArtProvider artProvider = mock(Sonic3kObjectArtProvider.class);
        when(renderManager.getArtProvider()).thenReturn(artProvider);
        fixture.services.withRenderManager(renderManager);

        fixture.flock.update(0, fixture.owner);

        verify(artProvider).ensureStandaloneArtLoaded(
                Sonic3kObjectArtKeys.SUPER_TAILS_BIRDS);
    }

    @Test
    void firstDispatchQueuesBirdArtAndMotionWaitsForThePhysicalQueue() throws IOException {
        Fixture fixture = new Fixture(List.of(), null);
        var queue = mock(KosinskiModuleQueue.class);
        var rom = mock(Rom.class);
        fixture.services.withRom(rom).withKosinskiModuleQueue(queue);
        when(queue.enqueue(rom, 0x14C7D4, 0xD000)).thenReturn(true);
        var before = fixture.flock.birdRuntimeState(0);

        fixture.flock.update(1, fixture.owner);
        fixture.flock.update(2, fixture.owner);
        verify(queue, times(1)).enqueue(rom, 0x14C7D4, 0xD000);
        assertEquals(before, fixture.flock.birdRuntimeState(0));

        when(queue.isIdle()).thenReturn(true);
        fixture.flock.update(3, fixture.owner);
        assertNotEquals(before, fixture.flock.birdRuntimeState(0));

        when(queue.isIdle()).thenReturn(false);
        var afterInit = fixture.flock.birdRuntimeState(0);
        fixture.flock.update(4, fixture.owner);
        assertNotEquals(afterInit, fixture.flock.birdRuntimeState(0));
        verify(queue, times(1)).enqueue(rom, 0x14C7D4, 0xD000);
    }

    @Test
    void rendersExactlyFourBirdsFromStandaloneRomArt() {
        Fixture fixture = new Fixture(List.of(), null);
        PatternSpriteRenderer renderer = mock(PatternSpriteRenderer.class);
        when(renderer.isReady()).thenReturn(true);
        ObjectRenderManager renderManager = mock(ObjectRenderManager.class);
        when(renderManager.getRenderer(Sonic3kObjectArtKeys.SUPER_TAILS_BIRDS))
                .thenReturn(renderer);
        fixture.flock.setServices(fixture.services.withRenderManager(renderManager));

        fixture.flock.appendRenderCommands(new ArrayList<GLCommand>());

        verify(renderer, times(4)).drawFrameIndex(anyInt(), anyInt(), anyInt(),
                anyBoolean(), anyBoolean());
    }

    @Test
    void activeSuperTailsMovesAllFourBirdsAndRepeatWrapIsApplied() throws Exception {
        ZoneRuntimeState runtime = mock(ZoneRuntimeState.class);
        when(runtime.levelRepeatOffset()).thenReturn(0x20);
        Fixture fixture = new Fixture(List.of(), runtime);
        int[] before = fixture.fixedX();

        fixture.flock.update(1, fixture.owner);

        int[] after = fixture.fixedX();
        for (int bird = 0; bird < 4; bird++) {
            int velocity = fixture.intField("xv" + bird);
            assertEquals(((before[bird] + velocity) >> 8) - 0x20, after[bird] >> 8,
                    "MoveSprite2 integrates signed 8.8 velocity before Level_repeat_offset");
            assertNotEquals(0, velocity);
        }
    }

    @Test
    void offscreenReservationStillSuppliesThisPassDestination() throws Exception {
        var target = mock(AbstractObjectInstance.class,
                withSettings().extraInterfaces(TouchResponseProvider.class));
        var fixture = new Fixture(List.of(target), null);
        fixture.setField("targetSlot0", TestObjectServices.FIRST_STUB_RESPONSE_SLOT);
        TestObjectServices.stubCompletedSpritePassOnScreen(target, false);
        when(target.getX()).thenReturn(fixture.flock.birdRuntimeState(0).x() - 32);
        when(target.getY()).thenReturn(fixture.flock.birdRuntimeState(0).y());
        when(((TouchResponseProvider) target).getCollisionFlags()).thenReturn(0xD8);

        fixture.flock.update(1, fixture.owner);

        var bird = fixture.flock.birdRuntimeState(0);
        assertTrue(bird.xVelocity() < 0, "Use the last target X for the release pass");
        assertEquals(-1, bird.targetSlot());
        assertEquals(120, bird.searchDelay());
    }

    @Test
    void leavingSuperTailsReleasesReservationsAndFliesAwayUntilOffscreen() throws Exception {
        Fixture fixture = new Fixture(List.of(), null);
        fixture.setField("targetSlot0", 4);
        when(fixture.controller.isSuperTailsFormActive()).thenReturn(false);

        fixture.flock.update(1, fixture.owner);

        assertTrue(fixture.booleanField("flyingAway"));
        assertEquals(-1, fixture.intField("targetSlot0"));
        assertEquals(120, fixture.intField("delay0"));
    }

    @Test
    void normalEnemyUsesPoweredDestructionAndAttributesNativeP2() {
        ObjectInstance target = target(0x01, 0,
                PoweredScreenAttackable.class);
        AtomicBoolean destroyed = new AtomicBoolean();
        when(target.isDestroyed()).thenAnswer(ignored -> destroyed.get());
        doAnswer(ignored -> {
            destroyed.set(true);
            return null;
        }).when((PoweredScreenAttackable) target).onPoweredScreenAttack(any());
        Fixture fixture = new Fixture(List.of(target), null);
        when(target.getX()).thenReturn(fixture.flock.getX());
        when(target.getY()).thenReturn(fixture.flock.getY());

        fixture.flock.update(1, fixture.owner);

        SuperTailsFlickyFlockObjectInstance.BirdRuntimeState bird =
                fixture.flock.birdRuntimeState(0);
        assertEquals(-1, bird.targetSlot(), "a colliding reserved target is released after the hit");
        assertEquals(120, bird.searchDelay());
        assertTrue(Integer.compareUnsigned(
                bird.x() - target.getX() + 0x0C, 0x18) < 0);
        assertTrue(Integer.compareUnsigned(
                bird.y() - target.getY() + 0x0C, 0x18) < 0);
        verify((PoweredScreenAttackable) target, times(1))
                .onPoweredScreenAttack(fixture.p2);
        assertEquals(fixture.flock.getX(), fixture.p2.getCentreX());
        assertTrue(fixture.p2.getAir());
        assertFalse(fixture.p2.getRolling());
        assertEquals(2, fixture.p2.getAnimationId());
    }

    @Test
    void stationaryBirdAcceleratesLeftWithTheNativeTurnSpeed() {
        ObjectInstance target = target(0x01, 0, PoweredScreenAttackable.class);
        Fixture fixture = new Fixture(List.of(target), null);
        int startX = fixture.flock.birdRuntimeState(0).x();
        when(target.getX()).thenReturn(startX - 32);
        when(target.getY()).thenReturn(fixture.flock.birdRuntimeState(0).y());

        fixture.flock.update(1, fixture.owner);

        assertEquals(-0x80, fixture.flock.birdRuntimeState(0).xVelocity(),
                "Obj_SuperTailsBirds_Move uses the left turnaround for zero velocity");
    }

    @Test
    void aBirdChecksItsTargetBeforeMovingIntoContact() throws Exception {
        ObjectInstance target = target(0x01, 0, PoweredScreenAttackable.class);
        Fixture fixture = new Fixture(List.of(target), null);
        int startX = fixture.flock.birdRuntimeState(0).x();
        int startY = fixture.flock.birdRuntimeState(0).y();
        when(target.getX()).thenReturn(startX + 13);
        when(target.getY()).thenReturn(startY);
        fixture.setField("xv0", 0x100);
        for (int bird = 1; bird < 4; bird++) {
            fixture.setField("delay" + bird, 10);
        }

        fixture.flock.update(1, fixture.owner);

        assertEquals(startX + 1, fixture.flock.birdRuntimeState(0).x());
        verify((PoweredScreenAttackable) target, never()).onPoweredScreenAttack(any());

        fixture.flock.update(2, fixture.owner);

        verify((PoweredScreenAttackable) target).onPoweredScreenAttack(fixture.p2);
        assertEquals(startX + 1, fixture.p2.getCentreX(),
                "The contact uses the bird's position before its next move");
    }

    @Test
    void bossDispatchesTargetOwnedHitAndSpecialOrsPropertyTwo() {
        ObjectInstance boss = target(0x01, 3, TouchResponseAttackable.class);
        AtomicInteger bossFlags = new AtomicInteger(0x01);
        when(((TouchResponseProvider) boss).getCollisionFlags())
                .thenAnswer(ignored -> bossFlags.get());
        doAnswer(ignored -> {
            // ROM .enemy boss path writes collision_flags = 0 before returning.
            bossFlags.set(0);
            return null;
        }).when((TouchResponseAttackable) boss).onPlayerAttack(any(), any());
        Fixture bossFixture = new Fixture(List.of(boss), null);
        when(boss.getX()).thenReturn(bossFixture.flock.getX());
        when(boss.getY()).thenReturn(bossFixture.flock.getY());
        bossFixture.flock.update(1, bossFixture.owner);
        // The target lock is cleared, but the boss hit path also clears
        // collision_flags, so later birds reject it until its owner rearms it.
        verify((TouchResponseAttackable) boss, times(1))
                .onPlayerAttack(eq(bossFixture.p2), any());

        ObjectInstance special = target(0xC1, 0, PoweredScreenAttackSpecial.class);
        TouchResponseProvider specialProvider = (TouchResponseProvider) special;
        TouchResponseProfile specialProfile = mockSpecialProfile();
        when(specialProvider.getTouchResponseProfile()).thenReturn(specialProfile);
        Fixture specialFixture = new Fixture(List.of(special), null);
        when(special.getX()).thenReturn(specialFixture.flock.getX());
        when(special.getY()).thenReturn(specialFixture.flock.getY());
        specialFixture.flock.update(1, specialFixture.owner);
        // Touch_Special ORs property bit 1 but leaves the object targetable;
        // lock release permits all four birds to repeat the idempotent OR.
        verify((PoweredScreenAttackSpecial) special, times(4)).orCollisionProperty(2);
    }

    @Test
    void realS3kBossLosesOneHitAndHonorsItsInvulnerabilityWindow() throws Exception {
        Fixture fixture = new Fixture(List.of(), null);
        MhzMinibossInstance boss = new MhzMinibossInstance(
                new com.openggf.level.objects.ObjectSpawn(
                        0x100, 0x100, 0x8A, 0, 0, false, 0));
        boss.setServices(fixture.services);
        Method hitTarget = SuperTailsFlickyFlockObjectInstance.class
                .getDeclaredMethod("hitTarget", int.class, ObjectInstance.class);
        hitTarget.setAccessible(true);

        assertEquals(6, boss.getCollisionProperty());
        hitTarget.invoke(fixture.flock, 0, boss);

        assertEquals(5, boss.getCollisionProperty());
        assertEquals(0, boss.getCollisionFlags(),
                "the real boss owner suppresses collision during its hit window");
        hitTarget.invoke(fixture.flock, 0, boss);
        assertEquals(5, boss.getCollisionProperty(),
                "a repeated Flicky contact cannot bypass boss invulnerability");
        assertTrue(fixture.p2.getAir());
        assertFalse(fixture.p2.getRolling());
        assertEquals(2, fixture.p2.getAnimationId());
    }

    @Test
    void missingReservedIdentityIsReleasedAndSnapshotRecreationContinues() throws Exception {
        Fixture fixture = new Fixture(List.of(), null);
        // No owner resolves slot 7, so the reservation is released on the next pass.
        fixture.setField("targetSlot0", 7);
        fixture.setField("angle0", 0x34);
        var snapshot = fixture.flock.captureRewindState(
                fixture.manager.captureIdentityContext());

        SuperTailsFlickyFlockObjectInstance restored =
                fixture.flock.recreateForRewind(new RewindRecreateContext(
                        fixture.flock.getSpawn(), snapshot, fixture.services, fixture.manager, null));
        restored.setServices(fixture.services);
        restored.restoreRewindState(snapshot, fixture.manager.captureIdentityContext());
        restored.update(2, fixture.owner);

        assertEquals(-1, readInt(restored, "targetSlot0"));
        assertEquals(120, readInt(restored, "delay0"));
        assertEquals(0x36, readInt(restored, "angle0"));
    }

    @Test
    void liveReservedTargetRebindsAndContinuesWithoutDuplicateReservation() throws Exception {
        ObjectInstance target = target(0x01, 0, PoweredScreenAttackable.class);
        Fixture fixture = new Fixture(List.of(target), null);
        when(target.getX()).thenReturn(fixture.owner.getCentreX() + 0x80);
        when(target.getY()).thenReturn(
                fixture.owner.getCentreY() - 0xC0);

        fixture.flock.update(1, fixture.owner);
        int reserved = fixture.flock.birdRuntimeState(0).targetSlot();
        assertEquals(TestObjectServices.FIRST_STUB_RESPONSE_SLOT, reserved);
        assertSame(target, NativeSstSlotAccess.currentOwner(fixture.manager, reserved));
        assertEquals(-1, fixture.flock.birdRuntimeState(1).targetSlot(),
                "the reserved slot excludes the same target from later birds");

        var snapshot = fixture.flock.captureRewindState(
                fixture.manager.captureIdentityContext());
        fixture.flock.update(2, fixture.owner);
        SuperTailsFlickyFlockObjectInstance.BirdRuntimeState expected =
                fixture.flock.birdRuntimeState(0);

        SuperTailsFlickyFlockObjectInstance restored =
                fixture.flock.recreateForRewind(new RewindRecreateContext(
                        fixture.flock.getSpawn(), snapshot, fixture.services, fixture.manager, null));
        restored.setServices(fixture.services);
        restored.restoreRewindState(snapshot, fixture.manager.captureIdentityContext());
        assertEquals(reserved, restored.birdRuntimeState(0).targetSlot());
        assertEquals(-1, restored.birdRuntimeState(1).targetSlot());

        restored.update(2, fixture.owner);

        assertEquals(expected, restored.birdRuntimeState(0),
                "restored motion and reservation must continue identically");
        assertEquals(-1, restored.birdRuntimeState(1).targetSlot());
        verify((PoweredScreenAttackable) target, never()).onPoweredScreenAttack(any());
    }

    @Test
    void verticalAccelerationMatchesRomWrapAndTurnaroundBranches() {
        assertEquals(0x20,
                SuperTailsFlickyFlockObjectInstance.verticalAcceleration(4, false, 0));
        assertEquals(0x80,
                SuperTailsFlickyFlockObjectInstance.verticalAcceleration(4, false, -1));
        assertEquals(-0x20,
                SuperTailsFlickyFlockObjectInstance.verticalAcceleration(4, false, 0x1000));
        assertEquals(-0x80,
                SuperTailsFlickyFlockObjectInstance.verticalAcceleration(0x500, false, 1));
        assertEquals(0x80,
                SuperTailsFlickyFlockObjectInstance.verticalAcceleration(-0x500, true, -0x1000));
    }

    @Test
    void targetCursorAdvancesPerScanAndNeverWrapsWithinAScan() {
        ObjectInstance eligibleAtZero = target(0x01, 0, PoweredScreenAttackable.class);
        ObjectInstance ineligible1 = target(0, 0, PoweredScreenAttackable.class);
        ObjectInstance ineligible2 = target(0, 0, PoweredScreenAttackable.class);
        ObjectInstance ineligible3 = target(0, 0, PoweredScreenAttackable.class);
        Fixture fixture = new Fixture(
                List.of(eligibleAtZero, ineligible1, ineligible2, ineligible3), null);

        fixture.flock.update(1, fixture.owner);

        assertEquals(-1, fixture.flock.birdRuntimeState(0).targetSlot(),
                "first scan starts at entry one and must not wrap to entry zero");
        assertEquals(-1, fixture.flock.birdRuntimeState(1).targetSlot());
        assertEquals(-1, fixture.flock.birdRuntimeState(2).targetSlot());
        assertNotEquals(-1, fixture.flock.birdRuntimeState(3).targetSlot(),
                "fourth scan resets the shared cursor and reaches entry zero");
    }

    private static ObjectInstance target(int flags, int property, Class<?> response) {
        AbstractObjectInstance target = mock(AbstractObjectInstance.class,
                withSettings().extraInterfaces(TouchResponseProvider.class, response));
        TestObjectServices.stubCompletedSpritePassOnScreen(target, true);
        when(target.isDestroyed()).thenReturn(false);
        when(target.publishesTouchResponseListEntryThisFrame()).thenReturn(true);
        when(target.getX()).thenReturn(0x100);
        when(target.getY()).thenReturn(0x100 - 0xC0);
        TouchResponseProvider provider = (TouchResponseProvider) target;
        when(provider.getCollisionFlags()).thenReturn(flags);
        when(provider.getCollisionProperty()).thenReturn(property);
        when(provider.getTouchResponseProfile()).thenReturn(TouchResponseProfile.standardEnemy());
        return target;
    }

    private static TouchResponseProfile mockSpecialProfile() {
        TouchResponseProvider provider = mock(TouchResponseProvider.class);
        when(provider.usesS3kTouchSpecialPropertyResponse()).thenReturn(true);
        return TouchResponseProfile.fromProvider(provider);
    }

    private static Object read(Object target, String name) throws Exception {
        Field field = target.getClass().getDeclaredField(name);
        field.setAccessible(true);
        return field.get(target);
    }

    private static int readInt(Object target, String name) throws Exception {
        return (int) read(target, name);
    }

    private static final class Fixture {
        final Tails owner = new Tails("tails", (short) 0x100, (short) 0x100);
        final Tails p2 = new Tails("tails-p2", (short) 0, (short) 0);
        final Sonic3kSuperStateController controller = mock(Sonic3kSuperStateController.class);
        final ObjectManager manager = mock(ObjectManager.class);
        final RewindIdentityTable identities = new RewindIdentityTable();
        final RuntimeServices services;
        final SuperTailsFlickyFlockObjectInstance flock;

        Fixture(List<ObjectInstance> targets, ZoneRuntimeState runtime) {
            when(controller.isSuperTailsFormActive()).thenReturn(true);
            owner.setSuperStateController(controller);
            Camera camera = mock(Camera.class);
            when(camera.getX()).thenReturn((short) 0);
            when(camera.getY()).thenReturn((short) 0);
            when(camera.screenYWrapValue()).thenReturn(0xFFFF);
            GameStateManager gameState = mock(GameStateManager.class);
            RewindCaptureContext context = RewindCaptureContext.withIdentityTable(identities);
            identities.registerPlayer(owner, PlayerRefId.mainPlayer());
            identities.registerPlayer(p2, PlayerRefId.sidekick(0));
            when(manager.captureIdentityContext()).thenReturn(context);
            TestObjectServices.stubCurrentCollisionResponses(manager, targets);
            for (int i = 0; i < targets.size(); i++) {
                when(targets.get(i).getX()).thenReturn((int) owner.getCentreX());
                when(targets.get(i).getY()).thenReturn(
                        owner.getCentreY() - 0xC0);
                identities.registerObject(targets.get(i), ObjectRefId.dynamic(i + 2, 1, i + 20));
            }
            services = new RuntimeServices(manager, camera, gameState, runtime, p2);
            // The flock behavior tests run without a hardware scheduler.
            services.withKosinskiModuleQueue(null);
            flock = new SuperTailsFlickyFlockObjectInstance(owner);
            flock.setServices(services);
        }

        int[] fixedX() throws Exception {
            return new int[]{intField("x0"), intField("x1"), intField("x2"), intField("x3")};
        }

        Object field(String name) throws Exception { return read(flock, name); }
        int intField(String name) throws Exception { return readInt(flock, name); }
        boolean booleanField(String name) throws Exception { return (boolean) field(name); }
        void setField(String name, Object value) throws Exception {
            Field field = flock.getClass().getDeclaredField(name);
            field.setAccessible(true);
            field.set(flock, value);
        }
    }

    private static final class RuntimeServices extends TestObjectServices {
        private final ObjectManager manager;
        private final Camera camera;
        private final GameStateManager gameState;
        private final ZoneRuntimeState runtime;
        private final List<PlayableEntity> sidekicks;
        private ObjectRenderManager renderManager;

        RuntimeServices(ObjectManager manager, Camera camera, GameStateManager gameState,
                ZoneRuntimeState runtime, PlayableEntity p2) {
            this.manager = manager;
            this.camera = camera;
            this.gameState = gameState;
            this.runtime = runtime;
            this.sidekicks = List.of(p2);
        }

        RuntimeServices withRenderManager(ObjectRenderManager renderManager) {
            this.renderManager = renderManager;
            return this;
        }

        @Override public ObjectManager objectManager() { return manager; }
        @Override public ObjectRenderManager renderManager() { return renderManager; }
        @Override public Camera camera() { return camera; }
        @Override public GameStateManager gameState() { return gameState; }
        @Override public ZoneRuntimeState zoneRuntimeState() { return runtime; }
        @Override public List<PlayableEntity> sidekicks() { return sidekicks; }
    }
}
