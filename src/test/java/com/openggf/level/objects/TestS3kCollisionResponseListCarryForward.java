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

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * S3K builds {@code Collision_response_list} while the object pass runs: each
 * routine's tail adds its own SST word (Add_SpriteToCollisionResponseList,
 * sonic3k.asm:21236-21246), and the next frame's player slots walk those words
 * (Touch_Loop, sonic3k.asm:20694-20699), testing whatever each SST now holds. A later slot that deletes or retypes an
 * earlier SST does not take its word back, as when a Super Tails Flicky's
 * HyperTouch_DestroyEnemy (sonic3k.asm:21395-21424) retypes a Fireworm head that
 * already listed itself.
 */
class TestS3kCollisionResponseListCarryForward {
    private ObjectManager objects;
    private Sonic player;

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
    void aLaterSlotDeletingAListedSstLeavesItsWordForTheNextFrame() {
        Enemy head = new Enemy();
        objects.addDynamicObjectAtSlot(head, 9);
        objects.addDynamicObjectAtSlot(new Probe(() -> head.setDestroyed(true)), 10);

        objects.snapshotTouchResponseState(true);
        objects.update(0, player, List.of(), 100, false);

        assertEquals(List.of(9), objects.initialCollisionResponseList().currentBuildEntrySlots(),
                "slot 9's tail listed it before slot 10 ran");
        assertEquals(List.of(), objects.initialCollisionResponseList().playerReadView(),
                "Touch_Loop reads the cleared SST through the word");
    }

    @Test
    void aWordWhoseSstWasDeletedSurvivesARewindCaptureBeforeTouchLoop() {
        // Obj_MonitorMain lists itself, then Sprite_OnScreen_Test deletes it out of
        // range (sonic3k.asm:40540-40545, 37302-37318); the word stays listed.
        Enemy monitor = new Enemy();
        objects.addDynamicObjectAtSlot(monitor, 9);
        objects.addDynamicObjectAtSlot(new Probe(() -> objects.removeDynamicObject(monitor)), 10);
        objects.snapshotTouchResponseState(true);
        objects.update(0, player, List.of(), 100, false);

        var rewind = objects.rewindSnapshottable();
        var snapshot = assertDoesNotThrow(rewind::capture);
        assertEquals(List.of(9), snapshot.collisionResponseState().previousCollisionSlots());

        rewind.restore(snapshot);
        assertEquals(List.of(9), objects.initialCollisionResponseList().currentBuildEntrySlots());
        assertEquals(List.of(), objects.initialCollisionResponseList().playerReadView());
    }

    @Test
    void aFreedSlotReusedBeforeTouchLoopResolvesToItsNewOccupant() {
        Enemy head = new Enemy();
        Enemy occupant = new Enemy();
        objects.addDynamicObjectAtSlot(head, 9);
        objects.addDynamicObjectAtSlot(new Probe(() -> head.setDestroyed(true)), 10);
        objects.snapshotTouchResponseState(true);
        objects.update(0, player, List.of(), 100, false);

        objects.addDynamicObjectAtSlot(occupant, 9);

        assertEquals(List.of(occupant), objects.initialCollisionResponseList().playerReadView(),
                "Touch_Loop tests whatever now occupies the listed SST");
    }

    @Test
    void aRoutineThatStopsPublishingAfterItsTailKeepsTheWordItAdded() {
        Enemy segment = new Enemy();
        objects.addDynamicObjectAtSlot(segment, 9);
        objects.addDynamicObjectAtSlot(new Probe(() -> segment.listed = false), 10);

        objects.snapshotTouchResponseState(true);
        objects.update(0, player, List.of(), 100, false);

        assertEquals(List.of(segment), objects.initialCollisionResponseList().playerReadView(),
                "Child_DrawTouch_Sprite_FlickerMove tests the parent only on its own pass");
    }

    @Test
    void aFreedSlotReusedByAnObjectWithoutTouchResponseLeavesNothingToTouch() {
        // Touch_Loop skips an SST whose collision_flags are zero (sonic3k.asm:20695-20700).
        Enemy head = new Enemy();
        objects.addDynamicObjectAtSlot(head, 9);
        objects.addDynamicObjectAtSlot(new Probe(() -> head.setDestroyed(true)), 10);
        objects.snapshotTouchResponseState(true);
        objects.update(0, player, List.of(), 100, false);

        objects.addDynamicObjectAtSlot(new Probe(() -> { }), 9);

        assertEquals(List.of(), objects.initialCollisionResponseList().playerReadView());
        assertEquals(List.of(9), objects.initialCollisionResponseList().currentBuildEntrySlots());
    }

    private static final class EmptyRegistry implements ObjectRegistry {
        @Override public ObjectInstance create(ObjectSpawn spawn) { return null; }
        @Override public void reportCoverage(List<ObjectSpawn> spawns) { }
        @Override public String getPrimaryName(int id) { return "Probe"; }
        @Override public ObjectSlotLayout objectSlotLayout() { return ObjectSlotLayout.SONIC_3K; }
    }

    private static final class Enemy extends AbstractObjectInstance implements TouchResponseProvider {
        private boolean listed = true;
        Enemy() { super(new ObjectSpawn(128, 64, 0x70, 0, 0, false, 0), "Enemy"); }
        @Override public void update(int vIntRunCount, PlayableEntity player) { }
        @Override public void appendRenderCommands(List<GLCommand> commands) { }
        @Override public int getCollisionFlags() { return 0x1A; }
        @Override public int getCollisionProperty() { return 0; }
        @Override public boolean publishesTouchResponseListEntryThisFrame() { return listed; }
    }

    private static final class Probe extends AbstractObjectInstance {
        private final Runnable action;
        Probe(Runnable action) { super(new ObjectSpawn(128, 64, 0x70, 0, 0, false, 0), "Probe"); this.action = action; }
        @Override public void update(int vIntRunCount, PlayableEntity player) { action.run(); }
        @Override public void appendRenderCommands(List<GLCommand> commands) { }
    }
}
