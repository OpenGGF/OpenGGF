package com.openggf.level.objects;

import com.openggf.camera.Camera;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.game.GameModule;
import com.openggf.game.GameServices;
import com.openggf.game.PlayableEntity;
import com.openggf.game.rules.GameRules;
import com.openggf.game.session.SessionManager;
import com.openggf.game.sonic1.Sonic1GameModule;
import com.openggf.graphics.GLCommand;
import com.openggf.level.LevelManager;
import com.openggf.tests.TestEnvironment;
import com.openggf.tests.TestablePlayableSprite;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.lang.reflect.Field;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** A second shield monitor writes the same slot as the first. Rewind must bind its live occupant. */
class TestFixedSlotShieldReplacementRestore {

    private static final int S1_SHIELD_SLOT = GameRules.SONIC_1.powerUp().shieldObjectFixedSlotIndex();

    @BeforeEach
    void setUp() {
        TestEnvironment.resetAll();
        SessionManager.clear();
    }

    @AfterEach
    void tearDown() {
        TestEnvironment.resetAll();
        SessionManager.clear();
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void replacedFixedSlotShieldRetiresAndRestoreKeepsTheLiveShield(boolean inPlaceRestore)
            throws Exception {
        GameModule module = new Sonic1GameModule();
        TestEnvironment.configureGameModuleFixture(module);
        ObjectManager objectManager = s1CounterBasedManager(module);
        objectManager.setRewindInPlaceRestoreEnabledForTest(inPlaceRestore);
        installObjectManager(objectManager);
        TestablePlayableSprite sonic = new TestablePlayableSprite("sonic", (short) 100, (short) 200);
        sonic.setGameRulesForTest(GameRules.SONIC_1);
        sonic.setPowerUpSpawner(new DefaultPowerUpSpawner(objectManager));

        // A monitor-like object grants the shield from its own dynamic slot during the walk.
        ShieldGrantingObject monitor = new ShieldGrantingObject(sonic);
        objectManager.addDynamicObject(monitor);

        monitor.armed = true;
        step(objectManager, 1);
        ShieldObjectInstance first = assertInstanceOf(ShieldObjectInstance.class, sonic.getShieldObject());
        assertEquals(S1_SHIELD_SLOT, first.getSlotIndex());
        step(objectManager, 2);

        monitor.armed = true;
        step(objectManager, 1);
        ShieldObjectInstance second = assertInstanceOf(ShieldObjectInstance.class, sonic.getShieldObject());
        assertTrue(first.isDestroyed());
        assertEquals(S1_SHIELD_SLOT, second.getSlotIndex());
        assertEquals(List.of(second), shieldsIn(objectManager),
                "the predecessor must retire in the pass that replaces it");
        // Like the ROM power-up object, the granting object deletes itself afterwards.
        ObjectLifetimeOps.destroyLatched(monitor);
        step(objectManager, 2);
        assertFalse(objectManager.getActiveObjects().contains(monitor));

        var playerState = sonic.captureRewindState();
        var objectState = objectManager.rewindSnapshottable().capture();
        assertEquals(1, objectState.dynamicObjects().stream()
                        .filter(entry -> entry.className().equals(ShieldObjectInstance.class.getName()))
                        .count(),
                "a capture must carry exactly the player's live shield");
        step(objectManager, 3);

        // Registry order: sprites, then objects, then the post-restore visual refresh.
        sonic.restoreRewindState(playerState);
        objectManager.rewindSnapshottable().restore(objectState);
        sonic.refreshPowerUpObjectsAfterRewindRestore();

        ShieldObjectInstance restored = assertInstanceOf(ShieldObjectInstance.class, sonic.getShieldObject());
        assertTrue(sonic.hasShield());
        assertFalse(restored.isDestroyed(), "the player's restored shield must be live");
        assertEquals(S1_SHIELD_SLOT, restored.getSlotIndex());
        assertEquals(List.of(restored), shieldsIn(objectManager));

        step(objectManager, 2);
        assertSame(restored, sonic.getShieldObject());
        assertFalse(restored.isDestroyed());
        assertEquals(List.of(restored), shieldsIn(objectManager));
    }

    private static List<ShieldObjectInstance> shieldsIn(ObjectManager objectManager) {
        return objectManager.getActiveObjects().stream()
                .filter(ShieldObjectInstance.class::isInstance)
                .map(ShieldObjectInstance.class::cast)
                .toList();
    }

    private static void step(ObjectManager objectManager, int frames) {
        for (int i = 0; i < frames; i++) {
            objectManager.update(0, null, List.of(), 1);
        }
    }

    private static ObjectManager s1CounterBasedManager(GameModule module) {
        SonicConfigurationService configuration = SonicConfigurationService.createStandalone();
        configuration.resetToDefaults();
        Camera camera = new Camera(configuration);
        camera.resetState();
        ObjectServices services = new StubObjectServices() {
            @Override
            public Camera camera() {
                return camera;
            }

            @Override
            public GameModule gameModule() {
                return module;
            }
        };
        ObjectManager objectManager = new ObjectManager(List.of(), new ObjectRegistry() {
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
        }, 0, null, null, null, camera, services);
        objectManager.enableCounterBasedRespawn();
        objectManager.reset(0);
        return objectManager;
    }

    private static void installObjectManager(ObjectManager objectManager) throws Exception {
        LevelManager levelManager = GameServices.level();
        Field field = LevelManager.class.getDeclaredField("objectManager");
        field.setAccessible(true);
        field.set(levelManager, objectManager);
    }

    /** Grants the shield from a monitor's slot during the object walk. */
    static final class ShieldGrantingObject extends AbstractObjectInstance {
        private final TestablePlayableSprite player;
        boolean armed;

        ShieldGrantingObject(TestablePlayableSprite player) {
            super(new ObjectSpawn(0x80, 0x80, 0x2E, 0, 0, false, 0), "ShieldGrant");
            this.player = player;
        }

        @Override
        public void update(int vIntRunCount, PlayableEntity ignored) {
            if (armed) {
                armed = false;
                player.giveShield();
            }
        }

        @Override
        public void appendRenderCommands(List<GLCommand> commands) {
        }
    }
}
