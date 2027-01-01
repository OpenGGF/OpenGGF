package com.openggf.game.sonic3k.objects.bosses;

import com.openggf.camera.Camera;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.game.rewind.RewindRegistry;
import com.openggf.game.sonic3k.Sonic3kGameModule;
import com.openggf.game.sonic3k.Sonic3kObjectArtKeys;
import com.openggf.game.sonic3k.constants.Sonic3kObjectIds;
import com.openggf.game.sonic3k.objects.Sonic3kObjectRegistry;
import com.openggf.level.LevelManager;
import com.openggf.level.LevelTransitionCoordinator;
import com.openggf.level.objects.NativeSstSlotAccess;
import com.openggf.level.objects.ObjectManager;
import com.openggf.level.objects.ObjectRenderManager;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.TestObjectServices;
import com.openggf.level.render.PatternSpriteRenderer;
import com.openggf.sprites.playable.Knuckles;
import com.openggf.tests.OwnedMocks;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class TestMhzEndBossRobotnikShipFlame {
    private final OwnedMocks mocks = new OwnedMocks();
    private final PatternSpriteRenderer art = mocks.mock(PatternSpriteRenderer.class);
    private final PatternSpriteRenderer eggRobo = mocks.mock(PatternSpriteRenderer.class);
    private final LevelTransitionCoordinator transitions = new LevelTransitionCoordinator();
    private final Camera camera = new Camera(SonicConfigurationService.createStandalone());
    private final ObjectManager objects;
    private final MhzEndBossInstance parent = new MhzEndBossInstance(
            new ObjectSpawn(128, 176, Sonic3kObjectIds.MHZ_END_BOSS, 0, 0, false, 0));
    private final MhzEndBossRobotnikShipFlameInstance flame = new MhzEndBossRobotnikShipFlameInstance(parent);

    TestMhzEndBossRobotnikShipFlame() {
        var render = mocks.mock(ObjectRenderManager.class);
        var level = mocks.mock(LevelManager.class);
        when(level.isLevelInactiveForTransition()).thenAnswer(i -> transitions.isLevelInactiveForTransition());
        when(render.getRenderer(Sonic3kObjectArtKeys.ROBOTNIK_SHIP)).thenReturn(art);
        when(render.getRenderer(Sonic3kObjectArtKeys.EGG_ROBO_HEAD)).thenReturn(eggRobo);
        when(art.isReady()).thenReturn(true);
        when(eggRobo.isReady()).thenReturn(true);
        var services = new TestObjectServices() {
            @Override public ObjectRenderManager renderManager() { return render; }
            @Override public LevelManager levelManager() { return level; }
        }.withCamera(camera).withGameModule(new Sonic3kGameModule());
        objects = new ObjectManager(List.of(), new Sonic3kObjectRegistry(), 0, null, null, null, camera, services);
        services.withDirectObjectManager(objects);
        objects.reset(0);
        // Advance the manager's own object clock so initialization falls on
        // an even V-int, when a running flame would otherwise draw.
        step();
        parent.getState().renderFlags |= 1;
        parent.getState().xVel = 0x400;
        objects.addDynamicObjectAtSlot(flame, 0x11);
    }

    @AfterEach
    void releaseMocks() {
        mocks.close();
    }

    @Test
    void escapeResumesTheHeadAnimationWithoutRestartingTheBossFight() {
        checkPilotEscape(art, 5);
    }

    @Test
    @RequiresRom(SonicGame.SONIC_3K)
    void eggRoboKeepsHisOwnHeadButResumesWithTheShorterBlinkOnEscape() {
        camera.setFocusedSprite(new Knuckles("knuckles", (short) 0, (short) 0));
        checkPilotEscape(eggRobo, 15);
    }

    private void checkPilotEscape(PatternSpriteRenderer pilot, int remaining) {
        objects.addDynamicObjectAtSlot(parent, 0x10);
        parent.getState().defeated = true;
        var head = new MhzEndBossRobotnikHeadChild(parent);
        objects.addDynamicObjectAtSlot(head, 0x12);
        head.update(0, null);
        // The fight is over, but loc_76164 waits for the end of the dash
        // before setting the status bit read by the pilot.
        assertFalse(parent.showsDefeatedHead());
        parent.getState().xFixed = 0x44CC << 16;
        parent.update(1, null);
        assertTrue(parent.showsDefeatedHead());
        head.update(1, null);
        head.appendRenderCommands(List.of());

        parent.startRobotnikShipEscape();
        for (int tick = 2; tick < 2 + remaining + 12; tick++) {
            head.update(tick, null);
            head.appendRenderCommands(List.of());
        }
        assertTrue(parent.isDefeated());
        // One defeat draw, then the remainder of the original blink timer.
        var frames = inOrder(pilot);
        frames.verify(pilot, times(1 + remaining)).drawFrameIndex(3, head.getX(), head.getY(), true, false);
        frames.verify(pilot, times(6)).drawFrameIndex(0, head.getX(), head.getY(), true, false);
        frames.verify(pilot, times(6)).drawFrameIndex(1, head.getX(), head.getY(), true, false);
    }

    private void step() {
        objects.update(camera.getX(), null, List.of(), 0, false);
    }

    @Test
    void firstDispatchKeepsChildOffsetThenRestoredFlameUsesFacingAndVInt() {
        objects.addDynamicObjectAtSlot(parent, 0x10);
        var rewind = new RewindRegistry();
        rewind.register(objects.rewindSnapshottable());
        step();
        assertEquals(parent.getX() + 0x1E, flame.getX());
        flame.appendRenderCommands(List.of());
        verifyNoInteractions(art);
        var initialized = rewind.capture();
        step();
        assertEquals(parent.getX() - 0x1E, flame.getX());
        flame.appendRenderCommands(List.of());
        verifyNoInteractions(art);
        objects.setRewindInPlaceRestoreEnabledForTest(false);
        rewind.restore(initialized);
        var restored = assertInstanceOf(MhzEndBossRobotnikShipFlameInstance.class,
                NativeSstSlotAccess.currentOwner(objects, 0x11));
        var restoredParent = assertInstanceOf(MhzEndBossInstance.class,
                NativeSstSlotAccess.currentOwner(objects, 0x10));
        assertNotSame(flame, restored);
        assertNotSame(parent, restoredParent);
        step();
        assertEquals(restoredParent.getX() - 0x1E, restored.getX());
        restored.appendRenderCommands(List.of());
        verifyNoInteractions(art);
        step();
        restored.appendRenderCommands(List.of());
        verify(art).drawFrameIndex(6, restoredParent.getX() - 0x1E, restoredParent.getY(), true, false);
        restoredParent.setCustomFlag(0x38, 0x10);
        step();
        assertNull(NativeSstSlotAccess.currentOwner(objects, 0x11));
    }

    @Test
    void cameraAheadOfTheShipCannotCullItsFlame() {
        camera.setX((short) (parent.getX() + 200));
        step();
        step();
        assertSame(flame, NativeSstSlotAccess.currentOwner(objects, 0x11));
        parent.setDestroyed(true);
        step();
        assertNull(NativeSstSlotAccess.currentOwner(objects, 0x11));
    }

    @Test
    void levelRestartKeepsTheSlotInactiveOnlyUntilThePopulationResets() {
        step();
        step();
        step();
        flame.appendRenderCommands(List.of());
        verify(art).drawFrameIndex(6, 128 - 0x1E, 176, true, false);
        clearInvocations(art);
        transitions.requestZoneAndAct(4, 0, true);
        parent.setDestroyed(true);
        step();
        assertSame(flame, NativeSstSlotAccess.currentOwner(objects, 0x11));
        flame.appendRenderCommands(List.of());
        verifyNoInteractions(art);
        assertTrue(objects.snapshotPersistentTransitionOccupants().isEmpty());
        objects.reset(0);
        assertNull(NativeSstSlotAccess.currentOwner(objects, 0x11));
    }
}
