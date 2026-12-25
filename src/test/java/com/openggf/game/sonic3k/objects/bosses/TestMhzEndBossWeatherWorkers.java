package com.openggf.game.sonic3k.objects.bosses;

import com.openggf.audio.AudioManager;
import com.openggf.camera.Camera;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.game.GameRng;
import com.openggf.game.GameStateManager;
import com.openggf.game.palette.PaletteOwnershipRegistry;
import com.openggf.game.rewind.RewindRegistry;
import com.openggf.game.sonic3k.Sonic3kGameModule;
import com.openggf.game.sonic3k.Sonic3kObjectArtKeys;
import com.openggf.game.sonic3k.constants.Sonic3kObjectIds;
import com.openggf.game.sonic3k.objects.S3kBossExplosionChild;
import com.openggf.game.sonic3k.objects.Sonic3kObjectRegistry;
import com.openggf.level.objects.NativeSstSlotAccess;
import com.openggf.level.objects.ObjectManager;
import com.openggf.level.objects.ObjectRenderManager;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.StubObjectServices;
import com.openggf.level.objects.TestObjectServices;
import com.openggf.level.render.PatternSpriteRenderer;
import com.openggf.tests.OwnedMocks;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.*;

@RequiresRom(SonicGame.SONIC_3K)
class TestMhzEndBossWeatherWorkers {
    private final Camera camera = new Camera(SonicConfigurationService.createStandalone());
    private final ObjectManager objects;
    private final RewindRegistry rewind = new RewindRegistry();
    private final PaletteOwnershipRegistry palette = new PaletteOwnershipRegistry();
    private final OwnedMocks mocks = new OwnedMocks();
    private final ObjectRenderManager render = mocks.mock(ObjectRenderManager.class);
    private final PatternSpriteRenderer art = mocks.mock(PatternSpriteRenderer.class);
    private int frame;

    TestMhzEndBossWeatherWorkers() {
        var rng = new GameRng(GameRng.Flavour.S3K);
        when(render.getRenderer(Sonic3kObjectArtKeys.MHZ_END_BOSS)).thenReturn(art);
        when(render.getBossExplosionRenderer()).thenReturn(art);
        when(art.isReady()).thenReturn(true);
        var services = new TestObjectServices() {
            @Override public ObjectRenderManager renderManager() { return render; }
        }.withCamera(camera).withRng(rng)
                .withAudioManager(mocks.mock(AudioManager.class)).withPaletteOwnershipRegistry(palette)
                .withGameState(new GameStateManager()).withGameModule(new Sonic3kGameModule());
        objects = new ObjectManager(List.of(), new Sonic3kObjectRegistry(), 0, null, null, null, camera, services);
        services.withDirectObjectManager(objects);
        objects.reset(0);
        rewind.register(objects.rewindSnapshottable());
        rewind.register(rng);
    }

    private void step() {
        objects.update(camera.getX(), null, List.of(), ++frame, false);
    }

    @AfterEach void releaseMocks() {
        mocks.close();
    }

    private void checkWeatherDraws(int count) {
        clearInvocations(art);
        objects.activeObjectsOfType(MhzEndBossWeatherMachineChild.class)
                .forEach(machine -> machine.appendRenderCommands(List.of()));
        objects.activeObjectsOfType(MhzEndBossWeatherVisualChild.class)
                .forEach(part -> part.appendRenderCommands(List.of()));
        verify(art, times(count)).drawFrameIndex(anyInt(), anyInt(), anyInt(), anyBoolean(), anyBoolean());
    }

    @Test
    void attackRetiresVisualsBeforeNextBurstButMachineKeepsItsOwnWait() {
        var boss = new MhzEndBossInstance(new ObjectSpawn(
                128, 176, Sonic3kObjectIds.MHZ_END_BOSS, 0, 0, false, 176));
        var machine = new MhzEndBossWeatherMachineChild(boss);
        objects.addDynamicObjectAtSlot(boss, 0x10);
        objects.addDynamicObjectAtSlot(machine, 0x11);
        // Leave a gap for the controller before both animated parts and all four sparks.
        assertTrue(objects.reserveDynamicSlot(0x12));
        step();
        objects.releaseDynamicSlot(0x12);
        var parts = objects.activeObjectsOfType(MhzEndBossWeatherVisualChild.class);
        assertEquals(6, parts.size());
        checkWeatherDraws(7);
        assertTrue(machine.publishesTouchResponseListEntryThisFrame());
        machine.onPlayerAttack(null, null);
        step();
        assertEquals(0, machine.getCollisionFlags());
        assertFalse(machine.publishesTouchResponseListEntryThisFrame());
        checkWeatherDraws(0);
        assertEquals(6, objects.activeObjectsOfType(MhzEndBossWeatherVisualChild.class).size());
        assertInstanceOf(MhzEndBossExplosionController.class, NativeSstSlotAccess.currentOwner(objects, 0x12));
        int first = parts.getFirst().getSlotIndex();
        assertInstanceOf(S3kBossExplosionChild.class, NativeSstSlotAccess.currentOwner(objects, first + 6));
        var deletionPass = rewind.capture();
        step();
        assertTrue(objects.activeObjectsOfType(MhzEndBossWeatherVisualChild.class).isEmpty());

        objects.setRewindInPlaceRestoreEnabledForTest(false);
        rewind.restore(deletionPass);
        assertNotSame(parts.getFirst(), NativeSstSlotAccess.currentOwner(objects, first));
        checkWeatherDraws(0);
        step();
        checkWeatherDraws(1);
        assertTrue(objects.activeObjectsOfType(MhzEndBossWeatherVisualChild.class).isEmpty());
        step();
        step();
        assertInstanceOf(S3kBossExplosionChild.class, NativeSstSlotAccess.currentOwner(objects, first));
        for (int age = 4; age <= 64; ++age) step();
        assertInstanceOf(MhzEndBossWeatherMachineChild.class, NativeSstSlotAccess.currentOwner(objects, 0x11));
        checkWeatherDraws(1);
        step();
        assertNull(NativeSstSlotAccess.currentOwner(objects, 0x11));
        checkWeatherDraws(0);
    }

    @Test
    void escapeStopsTouchAndDrawingAtSeparateParentSignalsBeforeFreeingEachSlot() {
        var boss = new MhzEndBossInstance(new ObjectSpawn(
                0x4400, 0x2E0, Sonic3kObjectIds.MHZ_END_BOSS, 0, 0, false, 0));
        var services = new StubObjectServices() {
            @Override public ObjectRenderManager renderManager() { return render; }
        };
        boss.setServices(services);
        boss.getState().routine = 0x0E;
        boss.getState().hitCount = 2;
        boss.setCustomFlag(0x38, 0xC8);
        boss.setCustomFlag(0x2E, 0x5F);
        var spike = new MhzEndBossSpikeChild(boss, 0, -0x14, 0x18);
        var proxy = new MhzEndBossHitProxyChild(boss);
        var body = new MhzEndBossVisualChild(boss, 1, 5, true);
        body.setServices(services);
        spike.update(0, null);
        proxy.update(0, null);
        assertTrue(spike.publishesTouchResponseListEntryThisFrame());
        assertTrue(proxy.publishesTouchResponseListEntryThisFrame());
        boss.onPlayerAttack(null, null);
        int tick = 0;
        while (!boss.hasRetiredTouchChildren() && tick < 256) boss.update(++tick, null);
        assertTrue(boss.hasRetiredTouchChildren());
        spike.update(tick, null);
        proxy.update(tick, null);
        assertFalse(spike.publishesTouchResponseListEntryThisFrame());
        assertFalse(proxy.publishesTouchResponseListEntryThisFrame());
        assertFalse(spike.isDestroyed());
        assertFalse(proxy.isDestroyed());
        spike.update(tick + 1, null);
        proxy.update(tick + 1, null);
        assertTrue(spike.isDestroyed());
        assertTrue(proxy.isDestroyed());
        body.update(tick, null);
        body.appendRenderCommands(List.of());
        // loc_76164 waits on $2E=$3F before retiring the separate draw layers.
        for (int i = 0; i < 0x40; ++i) boss.update(++tick, null);
        assertEquals(0x10, boss.getCustomFlag(0x38) & 0x10);
        body.update(tick, null);
        body.appendRenderCommands(List.of());
        verify(art, times(1)).drawFrameIndex(anyInt(), anyInt(), anyInt(), anyBoolean(), anyBoolean());
        assertFalse(body.isDestroyed());
        body.update(tick + 1, null);
        assertTrue(body.isDestroyed());
    }

    @Test
    void paletteWorkerOwnsItsLastWriteUntilTheNextDispatch() {
        var fade = objects.createDynamicObject(() -> new MhzEndBossPaletteFadeController(new byte[4][32]));
        int slot = fade.getSlotIndex();
        for (int n = 0; n < 15 * 4; ++n) step();
        assertTrue(palette.isPaletteRotationDisabled());
        step();
        assertFalse(palette.isPaletteRotationDisabled());
        assertSame(fade, NativeSstSlotAccess.currentOwner(objects, slot));
        step();
        assertFalse(palette.isPaletteRotationDisabled());
        assertNull(NativeSstSlotAccess.currentOwner(objects, slot));
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void explosionCompletesItsRawAnimationOutsideTheUnloadWindow(boolean followsLevelRepeat) {
        var blast = objects.createDynamicObject(() -> S3kBossExplosionChild.createWithNativeInitSfx(128, 80));
        blast.setNativeLevelRepeatOffset(followsLevelRepeat);
        int slot = blast.getSlotIndex();
        camera.setX((short) 0x500);
        // AniRaw_BossExplosion reaches its Go_Delete_Sprite callback at age 21.
        for (int age = 0; age <= 21; ++age) step();
        assertSame(blast, NativeSstSlotAccess.currentOwner(objects, slot));
        assertTrue(blast.pendingDeleteForTest());
        blast.appendRenderCommands(List.of());
        step();
        assertNull(NativeSstSlotAccess.currentOwner(objects, slot));
        blast.appendRenderCommands(List.of());
        verify(art).drawFrameIndex(anyInt(), anyInt(), anyInt(), anyBoolean(), anyBoolean());
    }
}
