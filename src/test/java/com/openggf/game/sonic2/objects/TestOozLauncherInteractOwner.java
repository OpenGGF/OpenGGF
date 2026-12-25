package com.openggf.game.sonic2.objects;

import com.openggf.camera.Camera;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.data.RomByteReader;
import com.openggf.game.GameModuleRegistry;
import com.openggf.game.GameServices;
import com.openggf.game.rules.GameRules;
import com.openggf.game.session.SessionManager;
import com.openggf.game.solid.DefaultSolidExecutionRegistry;
import com.openggf.game.sonic2.constants.Sonic2AnimationIds;
import com.openggf.level.objects.AbstractObjectInstance;
import com.openggf.level.objects.NativeSstSlotAccess;
import com.openggf.level.objects.ObjectManager;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.TestObjectServices;
import com.openggf.sprites.managers.SpriteManager;
import com.openggf.tests.TestablePlayableSprite;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Obj3D's routine-6 launcher grabs the player in loc_24FC2 and, at loc_25002
 * (s2.asm:51147-51165), writes its own SST slot to interact(a1). The block the
 * player stood on has meanwhile become fragment piece 0 in the original slot
 * (loc_24F04, s2.asm:51040-51062), so interact must move off that fragment.
 */
@RequiresRom(SonicGame.SONIC_2)
class TestOozLauncherInteractOwner {
    private static final int BLOCK_SLOT = 21;
    private static final int BLOCK_X = 160;
    private static final int BLOCK_Y = 112;
    // Two Obj48 balls in later slots on the upward launch path: a chaining
    // ball that sends Sonic right, then an exit ball (subtype bit 7).
    private static final int CHAIN_BALL_SLOT = 60;
    private static final int EXIT_BALL_SLOT = 61;
    private static final int BALL_Y = 40;
    private static final int EXIT_BALL_X = BLOCK_X + 64;
    private static final int RUN_TICKS = 130;

    private TestablePlayableSprite sonic;
    private ObjectManager objects;

    @BeforeEach
    void openSession() throws Exception {
        sonic = new TestablePlayableSprite("sonic", (short) 0, (short) 0);
        sonic.setGameRulesForTest(GameRules.SONIC_2);
        var camera = new Camera(SonicConfigurationService.createStandalone());
        camera.setFocusedSprite(sonic);
        var services = new TestObjectServices().withCamera(camera).withGameModule(GameModuleRegistry.getCurrent())
                .withGameState(GameServices.gameState()).withSolidExecutionRegistry(new DefaultSolidExecutionRegistry())
                .withRomReader(RomByteReader.fromRom(GameServices.rom().getRom()));
        objects = new ObjectManager(List.of(), new Sonic2ObjectRegistry(), 0, null, null, null, camera, services);
        services.withDirectObjectManager(objects);
        objects.reset(0);
        sonic.setWidth(20);
        sonic.setHeight(38);
    }

    @AfterEach
    void closeSession() {
        AbstractObjectInstance.resetCameraBoundsForTests();
        SessionManager.clear();
        GameModuleRegistry.reset();
    }

    @Test
    void routineSixGrabNamesTheInvisibleLauncherNotTheMovingFragment() {
        var block = placeBlock();
        var launcher = breakBlockAndEnterLauncher(block);
        assertNotSame(block, NativeSstSlotAccess.currentOwner(objects, sonic.getInteractSlotIndex()));
        assertSame(launcher, sonic.getLatchedSolidObjectInstance());
        assertEquals(0x3D, sonic.getLatchedSolidObjectId() & 0xFF);
    }

    /**
     * Obj48's loc_252F0 (s2.asm:51331-51342) retires the routine-6 launcher
     * through interact. After a destructive rewind the restored launcher is a
     * new instance relinked by slot; the capture must still stop it, or
     * Obj3D_MoveCharacter keeps adding x_vel once Obj48 launches the player.
     */
    @Test
    void ballCaptureRetiresTheRestoredRoutineSixLauncherThroughInteract() {
        var block = placeBlock();
        var chainBall = objects.createDynamicObjectAtSlot(() -> new LauncherBallObjectInstance(
                new ObjectSpawn(BLOCK_X, BALL_Y, 0x48, 0x00, 0, false, BALL_Y), "LauncherBall"), CHAIN_BALL_SLOT);
        var exitBall = objects.createDynamicObjectAtSlot(() -> new LauncherBallObjectInstance(
                new ObjectSpawn(EXIT_BALL_X, BALL_Y, 0x48, 0x80, 0, false, BALL_Y), "LauncherBall"), EXIT_BALL_SLOT);
        var launcher = breakBlockAndEnterLauncher(block);
        int launcherSlot = launcher.getSlotIndex();

        var sprites = new SpriteManager();
        sprites.addSprite(sonic);
        var playerSnapshot = sonic.captureRewindState();
        var objectSnapshot = objects.rewindSnapshottable().capture();

        // The discarded future: both balls capture Sonic; the exit ball releases him.
        List<Movement> original = runRoute(3);
        assertEquals(EXIT_BALL_SLOT, sonic.getInteractSlotIndex(), "the exit ball was the last interact owner");

        objects.rewindSnapshottable().restore(objectSnapshot);
        sonic.restoreRewindState(playerSnapshot);
        sprites.refreshLatchedSolidObjectsAfterRewindRestore(objects);
        var restoredLauncher = assertInstanceOf(OOZLauncherObjectInstance.class,
                NativeSstSlotAccess.currentOwner(objects, launcherSlot));
        assertNotSame(launcher, restoredLauncher, "destructive rewind recreates the routine-6 launcher");
        assertSame(restoredLauncher, sonic.getLatchedSolidObjectInstance(), "interact relinks to the restored launcher");
        assertNotSame(chainBall, NativeSstSlotAccess.currentOwner(objects, CHAIN_BALL_SLOT));

        List<Movement> replay = runRoute(3);
        assertEquals(original, replay, "the restored launcher must replay the discarded timeline");
        int launchTick = -1;
        for (int i = 0; i < replay.size() && launchTick < 0; i++) {
            var movement = replay.get(i);
            if (movement.xSpeed() == 0x1000 && movement.onObject()) {
                launchTick = i;
            }
        }
        assertTrue(launchTick >= 0 && launchTick + 3 < replay.size(), "expected the chaining ball to launch Sonic");
        assertEquals(replay.get(launchTick).x() + 16, replay.get(launchTick + 1).x(),
                "Obj48_MoveCharacter alone moves Sonic $1000 per frame");

        assertEquals(EXIT_BALL_SLOT, replay.get(launchTick + 3).interact(),
                "the exit ball's capture takes interact from the chaining ball");

        // loc_25408's exit release clears on_object and obj_control but keeps
        // interact on the exit ball, as loc_25036 keeps it on Obj3D.
        assertTrue(replay.contains(new Movement(EXIT_BALL_X, BALL_Y, 0x1000, false, false, EXIT_BALL_SLOT)),
                "the exit release leaves the last interaction intact");
        assertNotSame(exitBall, NativeSstSlotAccess.currentOwner(objects, EXIT_BALL_SLOT));
    }

    private OOZLauncherObjectInstance placeBlock() {
        // Subtype != 0: floor block that launches upward.
        var spawn = new ObjectSpawn(BLOCK_X, BLOCK_Y, 0x3D, 1, 0, false, BLOCK_Y);
        return objects.createDynamicObjectAtSlot(
                () -> new OOZLauncherObjectInstance(spawn, "OOZLauncher"), BLOCK_SLOT);
    }

    private AbstractObjectInstance breakBlockAndEnterLauncher(OOZLauncherObjectInstance block) {
        // A rolling landing breaks the block (Obj3D_Main -> loc_24EB8/loc_24F04).
        sonic.setRolling(true);
        sonic.setAnimationId(Sonic2AnimationIds.ROLL);
        sonic.setCentreX((short) BLOCK_X);
        sonic.setCentreY((short) (BLOCK_Y - 0x11 - sonic.getYRadius()));
        sonic.setAir(true);
        sonic.setYSpeed((short) 0x100);
        tick(1);

        assertTrue(sonic.getAir(), "loc_24EB8 forces the rider airborne");
        assertEquals(BLOCK_SLOT, sonic.getInteractSlotIndex(),
                "the landing latched the block slot, which is now fragment piece 0");
        assertSame(block, NativeSstSlotAccess.currentOwner(objects, BLOCK_SLOT),
                "BreakObjectToPieces keeps the current SST as the first fragment");
        AbstractObjectInstance launcher = null;
        for (int slot = BLOCK_SLOT + 1; slot < BLOCK_SLOT + 32 && launcher == null; slot++) {
            if (NativeSstSlotAccess.currentOwner(objects, slot) instanceof OOZLauncherObjectInstance candidate) {
                launcher = candidate;
            }
        }
        assertInstanceOf(OOZLauncherObjectInstance.class, launcher,
                "AllocateObjectAfterCurrent admitted the routine-6 launcher");

        // Enter loc_24F84's window: |dx| < $10 and 0 <= dy + $10 < $10.
        sonic.setCentreX((short) BLOCK_X);
        sonic.setCentreY((short) (BLOCK_Y - 8));
        tick(2);

        assertTrue(sonic.isOnObject(), "loc_25002 sets on_object");
        assertEquals(-0x800, sonic.getYSpeed());
        assertEquals(launcher.getSlotIndex(), sonic.getInteractSlotIndex(),
                "loc_25002 writes the launching object's slot to interact(a1)");
        return launcher;
    }

    private record Movement(int x, int y, int xSpeed, boolean onObject, boolean controlled, int interact) {}

    private List<Movement> runRoute(int firstTick) {
        List<Movement> route = new ArrayList<>();
        for (int tick = firstTick; tick < firstTick + RUN_TICKS; tick++) {
            tick(tick);
            route.add(new Movement(sonic.getCentreX(), sonic.getCentreY(), sonic.getXSpeed(),
                    sonic.isOnObject(), sonic.isObjectControlled(), sonic.getInteractSlotIndex()));
        }
        return route;
    }

    private void tick(int tick) {
        objects.update(0, sonic, List.of(), tick, false, true, false);
    }
}
