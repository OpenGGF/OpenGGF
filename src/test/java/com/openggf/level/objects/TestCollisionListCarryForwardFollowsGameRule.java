package com.openggf.level.objects;

import com.openggf.camera.Camera;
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

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Only a game whose rules make Collision_response_list an SST-word list built
 * during the object pass (S3K: Add_SpriteToCollisionResponseList,
 * sonic3k.asm:21236-21246) carries that build into the next frame. Sonic 1 has
 * no such list: ReactToItem scans the object table each time it runs. Its
 * initial ProcessSprites assembly still freezes the previous read view, which
 * must not switch on the S3K carry-forward.
 */
class TestCollisionListCarryForwardFollowsGameRule {
    private ObjectManager objects;
    private Sonic player;

    @BeforeEach
    void setup() {
        TestEnvironment.configureGameModuleFixture(SonicGame.SONIC_1);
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
                .withGraphicsManager(graphics).withGameModule(GameServices.currentOrBootstrapGameModule());
        objects = new ObjectManager(List.of(), new EmptyRegistry(), 0, null, null, graphics, camera, services);
        when(level.getObjectManager()).thenReturn(objects);
        player = new Sonic("sonic", (short) 0, (short) 0);
        NativePositionOps.writeXPosResetSubpixel(player, 128);
        NativePositionOps.writeYPosResetSubpixel(player, 64);
    }

    @AfterEach
    void cleanup() {
        TestEnvironment.resetAll();
    }

    @Test
    void aFrozenReadViewWithoutTheSstWordListRederivesTheNextFrameList() {
        Enemy enemy = new Enemy();
        objects.addDynamicObjectAtSlot(enemy, 40);
        objects.addDynamicObjectAtSlot(new Probe(() -> enemy.setDestroyed(true)), 41);

        objects.snapshotTouchResponseState(true);
        objects.update(0, player, List.of(), 100, false);

        assertEquals(List.of(), objects.initialCollisionResponseList().playerReadView(),
                "the destroyed enemy is no longer a touch candidate");
    }

    private static final class EmptyRegistry implements ObjectRegistry {
        @Override public ObjectInstance create(ObjectSpawn spawn) { return null; }
        @Override public void reportCoverage(List<ObjectSpawn> spawns) { }
        @Override public String getPrimaryName(int id) { return "Probe"; }
        @Override public ObjectSlotLayout objectSlotLayout() { return ObjectSlotLayout.SONIC_1; }
    }

    private static final class Enemy extends AbstractObjectInstance implements TouchResponseProvider {
        Enemy() { super(new ObjectSpawn(128, 64, 0x70, 0, 0, false, 0), "Enemy"); }
        @Override public void update(int vIntRunCount, PlayableEntity player) { }
        @Override public void appendRenderCommands(List<GLCommand> commands) { }
        @Override public int getCollisionFlags() { return 0x1A; }
        @Override public int getCollisionProperty() { return 0; }
        @Override public boolean publishesTouchResponseListEntryThisFrame() { return true; }
    }

    private static final class Probe extends AbstractObjectInstance {
        private final Runnable action;
        Probe(Runnable action) { super(new ObjectSpawn(128, 64, 0x70, 0, 0, false, 0), "Probe"); this.action = action; }
        @Override public void update(int vIntRunCount, PlayableEntity player) { action.run(); }
        @Override public void appendRenderCommands(List<GLCommand> commands) { }
    }
}
