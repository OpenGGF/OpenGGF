package com.openggf.level.objects;

import com.openggf.camera.Camera;
import com.openggf.data.RomByteReader;
import com.openggf.debug.DebugOverlayManager;
import com.openggf.game.GameServices;
import com.openggf.game.LevelGamestate;
import com.openggf.game.PlayableEntity;
import com.openggf.graphics.GLCommand;
import com.openggf.graphics.GraphicsManager;
import com.openggf.level.LevelManager;
import com.openggf.sprites.NativePositionOps;
import com.openggf.sprites.playable.Sonic;
import com.openggf.tests.TestEnvironment;
import com.openggf.tests.rules.SonicGame;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Touch_EnemyNormal (sonic3k.asm:20981-21006) installs Obj_Explosion over the
 * killed enemy's SST without clearing collision_flags, and loc_1E626 clears them
 * only on the explosion's own dispatch (sonic3k.asm:42226-42237). A later
 * player's Touch_Loop in the same frame dereferences the listed word
 * (sonic3k.asm:20694-20699), so it still tests the enemy's byte.
 */
class TestS3kKilledEnemyKeepsListedTouchByte {
    private ObjectManager objects;
    private Sonic sonic;

    @BeforeEach
    void setup() {
        TestEnvironment.configureGameModuleFixture(SonicGame.SONIC_3K);
        var ledger = new LevelGamestate();
        GameServices.level().resetLevelGamestate(ledger);
        GraphicsManager graphics = GraphicsManager.getInstance();
        graphics.initHeadless();
        LevelManager level = mock(LevelManager.class);
        when(level.getLevelGamestate()).thenReturn(ledger);
        when(level.getFrameCounter()).thenReturn(100);
        Camera camera = mock(Camera.class);
        when(camera.getWidth()).thenReturn((short) 320);
        when(camera.getHeight()).thenReturn((short) 224);
        when(camera.getMaxY()).thenReturn((short) 1024);
        var services = new TestObjectServices().withLevelManager(level).withCamera(camera)
                .withGraphicsManager(graphics).withGameModule(GameServices.currentOrBootstrapGameModule())
                .withDebugOverlay(mock(DebugOverlayManager.class));
        byte[] radii = new byte[0x40 * 2];
        Arrays.fill(radii, (byte) 0x10);
        objects = new ObjectManager(List.of(), new EmptyRegistry(), 0, null,
                new TouchResponseTable(RomByteReader.fromBytes(radii), 0, 0x40), graphics, camera, services);
        when(level.getObjectManager()).thenReturn(objects);
        sonic = new Sonic("sonic", (short) 0, (short) 0);
        NativePositionOps.writeXPosResetSubpixel(sonic, 128);
        NativePositionOps.writeYPosResetSubpixel(sonic, 64);
    }

    @AfterEach
    void cleanup() {
        TestEnvironment.resetAll();
    }

    @Test
    void aLaterPlayerStillTestsTheKilledEnemysCollisionByte() {
        Badnik badnik = new Badnik();
        objects.addDynamicObjectAtSlot(badnik, 9);
        objects.snapshotTouchResponseState(true);
        objects.update(0, sonic, List.of(), 100, false);

        sonic.setRolling(true);
        sonic.setAir(true);
        sonic.setAnimationId(ObjectManager.ANIM_ROLL);
        badnik.captureNativeDisplayVisibility(true);
        objects.snapshotTouchResponseState(true);
        objects.runTouchResponsesForPlayer(sonic, 101, true);

        assertTrue(badnik.isDestroyed(), "Sonic's Touch_EnemyNormal kills the listed enemy");
        List<ObjectInstance> read = objects.initialCollisionResponseList().playerReadView();
        assertEquals(1, read.size());
        ExplosionObjectInstance explosion = assertInstanceOf(ExplosionObjectInstance.class, read.getFirst());
        assertEquals(0x12, explosion.getCollisionFlags(),
                "the word now names the explosion, which still holds the enemy's collision_flags");
    }

    private final class Badnik extends AbstractObjectInstance
            implements TouchResponseProvider, TouchResponseAttackable {
        Badnik() { super(new ObjectSpawn(128, 64, 0x70, 0, 0, false, 0), "Badnik"); }
        @Override public void update(int vIntRunCount, PlayableEntity player) { }
        @Override public void appendRenderCommands(List<GLCommand> commands) { }
        @Override public int getCollisionFlags() { return isDestroyed() ? 0 : 0x12; }
        @Override public int getCollisionProperty() { return 0; }
        @Override public boolean publishesTouchResponseListEntryThisFrame() { return true; }
        @Override public void onPlayerAttack(PlayableEntity player, TouchResponseResult result) {
            int slot = ObjectLifetimeOps.detachSlotForTransfer(this);
            ObjectLifetimeOps.destroyLatched(this);
            ObjectLifetimeOps.addDynamicAtReservedSlot(objects,
                    new ExplosionObjectInstance(0x27, getX(), getY(), null), slot);
        }
    }

    private static final class EmptyRegistry implements ObjectRegistry {
        @Override public ObjectInstance create(ObjectSpawn spawn) { return null; }
        @Override public void reportCoverage(List<ObjectSpawn> spawns) { }
        @Override public String getPrimaryName(int id) { return "Badnik"; }
        @Override public ObjectSlotLayout objectSlotLayout() { return ObjectSlotLayout.SONIC_3K; }
    }
}
