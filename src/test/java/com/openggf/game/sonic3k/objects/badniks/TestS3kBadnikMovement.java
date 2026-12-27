package com.openggf.game.sonic3k.objects.badniks;

import com.openggf.camera.Camera;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.game.GameRng;
import com.openggf.game.GameStateManager;
import com.openggf.game.sonic3k.Sonic3kGameModule;
import com.openggf.game.sonic3k.constants.Sonic3kObjectIds;
import com.openggf.game.sonic3k.objects.Sonic3kObjectRegistry;
import com.openggf.level.objects.AbstractObjectInstance;
import com.openggf.level.objects.ObjectManager;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.TestObjectServices;
import com.openggf.level.objects.TouchResponseProvider;
import com.openggf.level.objects.TouchResponseTable;
import com.openggf.physics.Direction;
import com.openggf.physics.ObjectTerrainUtils;
import com.openggf.physics.TerrainCheckResult;
import com.openggf.sprites.playable.Tails;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;

class TestS3kBadnikMovement {
    private final Camera camera = new Camera(SonicConfigurationService.createStandalone());
    private final Tails player = new Tails("tails", (short) 0, (short) 0);
    private ObjectManager manager;
    private final GameRng rng = new GameRng(GameRng.Flavour.S3K);

    @BeforeEach
    void setup() {
        camera.setFocusedSprite(player);
        player.setCentreX((short) 120);
        player.setCentreY((short) 128);
        var services = new TestObjectServices().withRng(rng).withGameState(new GameStateManager())
                .withCamera(camera).withGameModule(new Sonic3kGameModule());
        manager = new ObjectManager(List.of(), new Sonic3kObjectRegistry(), 0, null,
                mock(TouchResponseTable.class), null, camera, services);
        services.withDirectObjectManager(manager);
        manager.reset(0);
        AbstractObjectInstance.updateCameraBounds(0, 0, 320, 224, 0);
    }

    @AfterEach
    void resetBounds() {
        AbstractObjectInstance.resetCameraBoundsForTests();
    }

    private ObjectSpawn spawn(int id) {
        return new ObjectSpawn(128, 128, id, 0, 0, false, 128);
    }

    private void activate(AbstractObjectInstance body) {
        for (int tick = 0; tick < 3; tick++) {
            body.update(tick, player);
            body.refreshPostCameraRenderState();
        }
    }

    private MegaChopperBadnikInstance capture() {
        var fish = manager.createDynamicObject(() -> new MegaChopperBadnikInstance(spawn(Sonic3kObjectIds.MEGA_CHOPPER)));
        activate(fish);
        fish.onTouchResponse(player, null, 3);
        fish.update(3, player);
        return fish;
    }

    @Test
    void tailsCanStillHitTheFishFromBelow() {
        player.setDoubleJumpFlag(1);
        player.setCentreX((short) 128);
        player.setCentreY((short) 136);
        assertTrue(capture().isDestroyed());
    }

    @Test
    void chopperCanCatchFlyingTailsFromTheSide() {
        player.setDoubleJumpFlag(1);
        var fish = capture();
        assertFalse(fish.isDestroyed());
        assertTrue(player.isControlLocked());
        fish.onUnload();
    }

    @ParameterizedTest
    @ValueSource(ints = {-8, 8})
    void chopperFliesAwayOnRelease(int offset) {
        player.setCentreX((short) (128 - offset));
        var fish = capture();
        assertTrue(player.isControlLocked());
        player.setAnimationId(2);
        fish.update(4, player);
        assertFalse(player.isControlLocked());
        fish.update(5, player);
        assertEquals(128 + Integer.signum(offset) * 2, fish.getX());
    }

    @Test
    void turnUsesTheOldOffsetOnce() {
        var fish = capture();
        player.setDirection(Direction.LEFT);
        player.recordFollowerHistoryForTick();
        fish.update(4, player);
        assertEquals(128, fish.getX());
        fish.update(5, player);
        assertEquals(112, fish.getX());
        fish.onUnload();
    }

    @Test
    void tunnelbotWaitsForTheRenderedPlaceholderBeforeAllocatingArms() {
        var bot = manager.createDynamicObject(() -> new TunnelbotBadnikInstance(spawn(Sonic3kObjectIds.TUNNELBOT)));
        bot.refreshPostCameraRenderState();
        bot.update(0, player);
        bot.refreshPostCameraRenderState();
        bot.update(1, player);
        assertEquals(1, manager.getActiveObjects().size());
        assertFalse(bot.publishesTouchResponseListEntryThisFrame());
        assertEquals(0, bot.getCollisionFlags());
        bot.update(2, player);
        assertTrue(bot.publishesTouchResponseListEntryThisFrame());
        assertNotEquals(0, bot.getCollisionFlags());
        assertEquals(3, manager.getActiveObjects().size());
    }

    @Test
    void verticalCameraMovementDoesNotFreezeTheTunnelbotHit() {
        var bot = manager.createDynamicObject(() -> new TunnelbotBadnikInstance(spawn(Sonic3kObjectIds.TUNNELBOT)));
        activate(bot);
        bot.onPlayerAttack(player, null);
        camera.setY((short) 768);
        for (int tick = 0; tick < 31; tick++) {
            bot.update(tick, player);
            assertEquals(0, bot.getCollisionFlags());
        }
        bot.update(31, player);
        assertNotEquals(0, bot.getCollisionFlags());
        assertFalse(bot.isDestroyed());
    }

    @Test
    void batbotWaitsForTheRenderedPlaceholderBeforeEnablingContact() {
        var bat = manager.createDynamicObject(() -> new BatbotBadnikInstance(spawn(Sonic3kObjectIds.BATBOT)));
        bat.refreshPostCameraRenderState();
        bat.update(0, player);
        bat.refreshPostCameraRenderState();
        bat.update(1, player);
        assertEquals(0, bat.getCollisionFlags());
        assertFalse(bat.publishesTouchResponseListEntryThisFrame());
        bat.update(2, player);
        assertTrue(bat.publishesTouchResponseListEntryThisFrame());
        assertNotEquals(0, bat.getCollisionFlags());
    }

    @Test
    void screenAttackCanHitSnaleOnSetupButNotBefore() {
        var shell = manager.createDynamicObject(() -> new SnaleBlasterBadnikInstance(spawn(Sonic3kObjectIds.SNALE_BLASTER)));
        for (int pass = 0; pass < 3; pass++) {
            manager.update(0, player, List.of(), pass, false);
            manager.refreshPostCameraRenderState();
            manager.poweredAttacks().apply(player);
            assertEquals(pass == 2, shell.isDestroyed(), "attack after object pass " + pass);
        }
    }

    @Test
    void rightEdgePlaceholderNeedsAVisiblePassBeforeSetup() {
        var bat = manager.createDynamicObject(() -> new BatbotBadnikInstance(
                new ObjectSpawn(352, 128, Sonic3kObjectIds.BATBOT, 0, 0, false, 128)));
        for (int pass = 0; pass < 3; pass++) {
            manager.update(0, player, List.of(), pass, false);
            manager.refreshPostCameraRenderState();
            assertEquals(0, bat.getCollisionFlags());
        }
        camera.setShakeOffsets(1, 0);
        manager.refreshPostCameraRenderState();
        camera.setShakeOffsets(0, 0);
        var rewind = manager.rewindSnapshottable();
        var shown = rewind.capture();
        manager.setRewindInPlaceRestoreEnabledForTest(false);
        for (int attempt = 0; attempt < 2; attempt++) {
            if (attempt == 1) rewind.restore(shown);
            var current = manager.activeObjectsOfType(BatbotBadnikInstance.class).getFirst();
            manager.update(0, player, List.of(), 3, false);
            assertEquals(0, current.getCollisionFlags());
            manager.update(0, player, List.of(), 4, false);
            assertNotEquals(0, current.getCollisionFlags());
        }
    }

    @Test
    void sparksDriftWithBothLastFastComponents() {
        var parent = manager.createDynamicObject(() -> new SparkleBadnikInstance(spawn(Sonic3kObjectIds.SPARKLE)));
        for (int tick = 0; tick < 512 && manager.getActiveObjects().size() < 3; tick++) {
            parent.update(tick, player);
        }
        var sparks = manager.getActiveObjects().stream()
                .filter(o -> o instanceof TouchResponseProvider p && p.getCollisionFlags() == 0x98).toList();
        assertEquals(2, sparks.size());
        for (var spark : sparks) {
            for (int i = 0; i < 19; i++) {
                spark.update(i, player);
            }
            int x = spark.getX();
            int y = spark.getY();
            for (int i = 19; i < 23; i++) {
                spark.update(i, player);
            }
            assertEquals(5, Math.abs(spark.getX() - x));
            assertEquals(5, Math.abs(spark.getY() - y));
        }
    }

    @Test
    void rhinobotKeepsChargingOnALongFlatFloor() {
        var bot = manager.createDynamicObject(() -> new RhinobotBadnikInstance(
                new ObjectSpawn(128, 128, Sonic3kObjectIds.RHINOBOT, 0, 1, false, 128)));
        player.setCentreX((short) 146);
        activate(bot);
        try (var floor = mockStatic(ObjectTerrainUtils.class)) {
            floor.when(() -> ObjectTerrainUtils.checkFloorDist(anyInt(), anyInt(), anyInt()))
                    .thenReturn(new TerrainCheckResult(0, (byte) 0, 0));
            bot.update(3, player);
            for (int i = 0; i < 33; i++) {
                bot.update(i + 4, player);
            }
            assertEquals(128, bot.getX());
            for (int i = 1; i <= 131; i++) {
                camera.setX((short) (bot.getX() - 128));
                bot.update(i + 36, player);
                assertEquals(128 + 4 * i, bot.getX(), "dash step " + i);
            }
        }
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 2})
    void penguinatorOnlyReversesWhenItWaitsBeforeHopping(int slope) {
        var penguin = manager.createDynamicObject(() -> new PenguinatorBadnikInstance(spawn(Sonic3kObjectIds.PENGUINATOR)));
        activate(penguin);
        var slopeProbe = new AtomicBoolean();
        try (var floor = mockStatic(ObjectTerrainUtils.class)) {
            var surface = new TerrainCheckResult(0, (byte) slope, 0);
            floor.when(() -> ObjectTerrainUtils.checkFloorDist(anyInt(), anyInt(), anyInt())).thenReturn(surface);
            floor.when(() -> ObjectTerrainUtils.checkFloorDistWithFlipAwareAngle(anyInt(), anyInt(), anyInt()))
                    .thenAnswer(call -> {
                        slopeProbe.set(true);
                        return surface;
                    });
            for (int i = 0; i < 300 && !slopeProbe.get(); i++) {
                penguin.update(i + 3, player);
            }
            assertTrue(slopeProbe.get());
            int x = penguin.getX();
            if (slope != 0) {
                for (int i = 0; i < 65; i++) {
                    penguin.update(i, player);
                }
                assertEquals(x, penguin.getX());
            }
            penguin.update(66, player);
            assertEquals(slope == 0 ? -1 : 1, Integer.signum(penguin.getX() - x));
        }
    }

    private TunnelbotBadnikInstance drillIntoCeiling() {
        var bot = manager.createDynamicObject(() -> new TunnelbotBadnikInstance(spawn(Sonic3kObjectIds.TUNNELBOT)));
        activate(bot);
        var reachedCeiling = new AtomicBoolean();
        try (var terrain = mockStatic(ObjectTerrainUtils.class)) {
            terrain.when(() -> ObjectTerrainUtils.checkNativeUpwardCeilingDist(anyInt(), anyInt(), anyInt()))
                    .thenAnswer(call -> {
                        reachedCeiling.set(true);
                        return new TerrainCheckResult(-1, (byte) 0, 0);
                    });
            for (int i = 0; i < 512 && !reachedCeiling.get(); i++) {
                bot.update(i + 3, player);
            }
        }
        assertTrue(reachedCeiling.get());
        return bot;
    }

    @Test
    void tunnelbotNeedsAnAdmittedChildBeforeDrawingEitherRandomNumber() {
        int earlier = manager.allocateDynamicSlot();
        var bot = drillIntoCeiling();
        while (manager.hasFreeDynamicSlot()) {
            assertTrue(manager.allocateDynamicSlot() >= 0);
        }
        manager.releaseDynamicSlot(earlier);
        assertTrue(manager.hasFreeDynamicSlot());
        long seed = rng.getSeed();
        bot.update(8, player);
        assertEquals(seed, rng.getSeed());
        assertEquals(3, manager.getActiveObjects().size());
    }

    @Test
    void debrisChoosesItsFrameOnSetupAndMovesWithThePreviousVelocity() {
        var bot = drillIntoCeiling();
        var expected = new GameRng(GameRng.Flavour.S3K, rng.getSeed());
        int x = expected.nextInt(0x200) - 0x40;
        bot.update(8, player);
        assertEquals(expected.getSeed(), rng.getSeed());
        // The pending first dispatch must also survive a reconstructed child.
        var rewind = manager.rewindSnapshottable();
        var pending = rewind.capture();
        manager.setRewindInPlaceRestoreEnabledForTest(false);
        rewind.restore(pending);
        var debris = manager.getActiveObjects().stream().filter(o -> o.getY() == -32).findFirst().orElseThrow();
        assertEquals(x, debris.getX());
        expected.nextInt(4);
        debris.update(8, player);
        assertEquals(expected.getSeed(), rng.getSeed());
        for (int tick = 1; tick <= 95; tick++) {
            debris.update(8 + tick, player);
            assertEquals(-32 + tick * (tick - 1) / 16, debris.getY(), "movement " + tick);
            assertFalse(debris.isDestroyed());
        }
        debris.update(104, player);
        assertFalse(debris.isDestroyed(), "Go_Delete_Sprite keeps its slot until the next pass");
        assertEquals(-32 + 95 * 94 / 16, debris.getY());
        debris.update(105, player);
        assertTrue(debris.isDestroyed());
    }

    @Test
    void fallingBlasterAndWaitingBatbotStayVisibleInAWideViewport() {
        AbstractObjectInstance.updateCameraBounds(0, 0, 800, 224, 0);
        var bat = manager.createDynamicObject(() -> new BatbotBadnikInstance(
                new ObjectSpawn(720, 128, Sonic3kObjectIds.BATBOT, 0, 0, false, 128)));
        var blaster = manager.createDynamicObject(() -> BlasterBadnikInstance.falling(
                new ObjectSpawn(720, 128, Sonic3kObjectIds.BLASTER, 0, 0, false, 128), false));
        bat.update(0, player);
        blaster.update(0, player);
        assertAll(() -> assertFalse(bat.isDestroyed()), () -> assertFalse(blaster.isDestroyed()));
        AbstractObjectInstance.updateCameraBounds(0, 0, 320, 224, 0);
        bat.update(1, player);
        blaster.update(1, player);
        assertAll(() -> assertTrue(bat.isDestroyed()), () -> assertTrue(blaster.isDestroyed()));
    }

    @Test
    void blasterCountsTheLedgePassAsTheFirstWaitTick() {
        var blaster = manager.createDynamicObject(() -> new BlasterBadnikInstance(spawn(Sonic3kObjectIds.BLASTER)));
        player.setCentreX((short) 0);
        player.setCentreY((short) 180);
        blaster.update(0, player);
        blaster.update(1, player);
        try (var floor = mockStatic(ObjectTerrainUtils.class)) {
            floor.when(() -> ObjectTerrainUtils.checkFloorDist(anyInt(), anyInt(), anyInt()))
                    .thenReturn(TerrainCheckResult.noCollision());
            blaster.update(2, player);
            for (int i = 0; i < 31; i++) {
                blaster.update(i + 3, player);
            }
            assertEquals(0, blaster.xVelocityRaw());
            blaster.update(34, player);
            assertEquals(0x80, blaster.xVelocityRaw());
        }
    }

    @Test
    void detachedBabyStillFleesFromTheDyingLeader() {
        var spawn = spawn(Sonic3kObjectIds.BUGGERNAUT);
        var parent = manager.createDynamicObject(() -> new BuggernautBadnikInstance(spawn));
        var baby = manager.createDynamicObject(() -> new BuggernautBabyInstance(spawn, 128, 128, parent));
        baby.update(0, player);
        parent.setDestroyed(true);
        player.setDead(true);
        baby.update(1, player);
        baby.update(2, player);
        assertEquals(130, baby.getX());
    }

    @Test
    void bubblesStillMovesOnReturnFromItsChainAnimation() {
        var bubbles = manager.createDynamicObject(() -> new BubblesBadnikInstance(spawn(Sonic3kObjectIds.BUBBLES_BADNIK)));
        activate(bubbles);
        // 128 swing ticks to zero, then the six remaining chain delays and their display ticks.
        int beforeCallback = 128 + 120 + 4 * 4 + 120;
        for (int tick = 1; tick <= beforeCallback; tick++) {
            bubbles.update(tick, player);
        }
        int x = bubbles.getX();
        bubbles.update(beforeCallback + 1, player);
        bubbles.update(beforeCallback + 2, player);
        assertFalse(bubbles.isDestroyed());
        assertEquals(x + 1, bubbles.getX(), "two half-pixel steps across the callback");
    }
}
