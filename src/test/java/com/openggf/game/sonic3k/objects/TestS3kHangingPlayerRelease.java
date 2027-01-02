package com.openggf.game.sonic3k.objects;

import com.openggf.camera.Camera;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.game.GameModuleRegistry;
import com.openggf.game.GameServices;
import com.openggf.game.PlayableEntity;
import com.openggf.game.rewind.RewindRegistry;
import com.openggf.game.session.SessionManager;
import com.openggf.game.sonic3k.constants.Sonic3kAnimationIds;
import com.openggf.game.sonic3k.constants.Sonic3kObjectIds;
import com.openggf.level.objects.AbstractObjectInstance;
import com.openggf.level.objects.ObjectManager;
import com.openggf.level.objects.ObjectPlayerQuery;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.TestObjectServices;
import com.openggf.sprites.playable.ObjectControlState;
import com.openggf.tests.TestEnvironment;
import com.openggf.tests.TestablePlayableSprite;
import com.openggf.tests.rules.SonicGame;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** A hanging player's pose can change (Sonic 2's $0B script turns into Walk); letting go must not depend on it. */
class TestS3kHangingPlayerRelease {
    private static final int X = 0xC0, Y = 0x40;

    @BeforeEach
    void openGameplaySession() {
        TestEnvironment.configureGameModuleFixture(SonicGame.SONIC_3K);
    }

    @AfterEach
    void closeGameplaySession() {
        AbstractObjectInstance.resetCameraBoundsForTests();
        SessionManager.clear();
        GameModuleRegistry.reset();
    }

    /** sub_349BA (sonic3k.asm:71306-71331), for the lead, the native partner and an extra partner. */
    @ParameterizedTest
    @ValueSource(ints = {0, 1, 2})
    void jumpLeavesThePulleyInAnyPoseAndAgainAfterARewind(int slot) {
        var world = new World();
        world.manager.createDynamicObject(() -> new MGZPulleyObjectInstance(
                new ObjectSpawn(X, Y, Sonic3kObjectIds.MGZ_PULLEY, 0, 0, false, Y)));
        var player = world.players.get(slot);
        place(player, X - 0x26, Y + 0x2E);
        player.setXSpeed((short) -0x100);
        world.step();
        assertTrue(player.isObjectControlled());
        player.setAnimationId(Sonic3kAnimationIds.WALK);
        world.step();
        var held = world.rewind.capture();
        var heldPlayer = player.captureRewindState();

        for (int attempt = 0; attempt < 2; attempt++) {
            player.setJumpInputPressed(true);
            world.step();
            assertFalse(player.isObjectControlled(), "attempt " + attempt);
            assertEquals(-0x400, player.getXSpeed());
            assertEquals(-0x600, player.getYSpeed());
            player.setJumpInputPressed(false);
            world.manager.setRewindInPlaceRestoreEnabledForTest(false);
            player.restoreRewindState(heldPlayer);
            world.rewind.restore(held);
            assertTrue(player.isObjectControlled());
        }
    }

    /** Removing the object frees its rider in any pose, but never a rider another object has since taken. */
    @ParameterizedTest
    @CsvSource({"pulley,false", "pulley,true", "grapple,false", "grapple,true"})
    void removalFreesOnlyARiderTheObjectStillOwns(String kind, boolean takenOver) {
        var world = new World();
        boolean pulley = kind.equals("pulley");
        var spawn = new ObjectSpawn(X, Y, pulley ? Sonic3kObjectIds.MGZ_PULLEY
                : Sonic3kObjectIds.LBZ_LOWERING_GRAPPLE, 0, 0, false, Y);
        AbstractObjectInstance object = world.manager.createDynamicObject(() -> pulley
                ? new MGZPulleyObjectInstance(spawn) : new LbzLoweringGrappleObjectInstance(spawn));
        var player = world.players.getFirst();
        place(player, pulley ? X - 0x26 : X, Y + (pulley ? 0x2E : 0x94));
        player.setXSpeed((short) -0x100);
        world.step();
        assertTrue(player.isObjectControlled());
        player.setAnimationId(Sonic3kAnimationIds.WALK);
        if (takenOver) ObjectControlState.nativeBit7FullControl().applyTo(player);
        object.onUnload();
        assertEquals(takenOver, player.isObjectControlled());
    }

    private static void place(TestablePlayableSprite player, int x, int y) {
        player.setCentreX((short) x);
        player.setCentreY((short) y);
        player.setAir(true);
    }

    private static final class World {
        final List<TestablePlayableSprite> players = List.of(
                new TestablePlayableSprite("sonic", (short) 0, (short) 0),
                new TestablePlayableSprite("tails", (short) 0, (short) 0),
                new TestablePlayableSprite("knuckles", (short) 0, (short) 0));
        final ObjectManager manager;
        final RewindRegistry rewind = new RewindRegistry();

        World() {
            var camera = new Camera(SonicConfigurationService.createStandalone());
            camera.setFocusedSprite(players.getFirst());
            var services = new TestObjectServices() {
                @Override public List<PlayableEntity> sidekicks() { return List.copyOf(players.subList(1, 3)); }
                @Override public ObjectPlayerQuery playerQuery() {
                    return new ObjectPlayerQuery(players::getFirst, this::sidekicks);
                }
            };
            services.withCamera(camera).withGameState(GameServices.gameState())
                    .withGameModule(GameModuleRegistry.getCurrent());
            manager = new ObjectManager(List.of(), new Sonic3kObjectRegistry(), 0, null, null, null, camera, services);
            services.withDirectObjectManager(manager);
            manager.reset(0);
            rewind.register(manager.rewindSnapshottable());
        }

        void step() {
            manager.update(0, players.getFirst(), List.copyOf(players.subList(1, 3)), 0, false);
        }
    }
}
