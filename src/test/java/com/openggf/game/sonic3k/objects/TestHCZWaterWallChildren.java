package com.openggf.game.sonic3k.objects;

import com.openggf.audio.AudioTestSupport;
import com.openggf.audio.rewind.AudioCommand;
import com.openggf.camera.Camera;
import com.openggf.data.RomByteReader;
import com.openggf.game.GameServices;
import com.openggf.game.RuntimeArtCoordinator;
import com.openggf.game.rewind.RewindSnapshotDiff;
import com.openggf.game.session.SessionManager;
import com.openggf.game.sonic3k.Sonic3kGameModule;
import com.openggf.game.sonic3k.audio.Sonic3kAudioProfile;
import com.openggf.game.sonic3k.audio.Sonic3kSfx;
import com.openggf.game.sonic3k.objects.HCZWaterWallObjectInstance.WaterWallDebrisChild;
import com.openggf.game.sonic3k.objects.HCZWaterWallObjectInstance.WaterWallSplashChild;
import com.openggf.game.sonic3k.objects.HCZWaterWallObjectInstance.WaterWallSprayChild;
import com.openggf.game.timing.HardwareServiceBoundary;
import com.openggf.game.timing.HardwareTimingService;
import com.openggf.game.timing.HardwareWorkKind;
import com.openggf.level.WaterSystem;
import com.openggf.level.objects.AbstractObjectInstance;
import com.openggf.level.objects.ObjectManager;
import com.openggf.level.objects.ObjectRenderManager;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.TestObjectServices;
import com.openggf.level.render.PatternSpriteRenderer;
import com.openggf.tests.TestEnvironment;
import com.openggf.tests.TestablePlayableSprite;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Native HCZ object pass, render-camera copy and dynamic slot recreation. */
@RequiresRom(SonicGame.SONIC_3K)
class TestHCZWaterWallChildren {
    private static final int LEFT = 0x1000;
    private static final int X = LEFT + 0x80;
    private static final int WATER = 0x580;
    private static final int SLOT = 8;
    private final Camera camera = mock(Camera.class);
    private TestablePlayableSprite player;
    private final PatternSpriteRenderer renderer = mock(PatternSpriteRenderer.class);
    private final List<Integer> sounds = new ArrayList<>();
    private ObjectManager manager;
    private int frame;

    @BeforeEach
    void setUp() throws IOException {
        var module = new Sonic3kGameModule();
        TestEnvironment.configureGameModuleFixture(module);
        player = new TestablePlayableSprite("sonic", (short) X, (short) WATER);
        var render = mock(ObjectRenderManager.class);
        when(render.getRenderer(anyString())).thenReturn(renderer);
        when(renderer.isReady()).thenReturn(true);
        var water = mock(WaterSystem.class);
        when(water.getWaterLevelY(1, 0)).thenReturn(WATER);
        when(camera.getWidth()).thenReturn((short) 320);
        when(camera.getHeight()).thenReturn((short) 224);
        when(camera.getX()).thenReturn((short) LEFT);
        when(camera.getY()).thenReturn((short) 0x500);
        when(camera.getXCopy()).thenReturn((short) LEFT);
        when(camera.getYCopy()).thenReturn((short) 0x500);
        when(camera.getFocusedSprite()).thenReturn(player);
        var rom = TestEnvironment.currentRom();
        var services = new TestObjectServices() {
            @Override public int romZoneId() { return 1; }
            @Override public ObjectRenderManager renderManager() { return render; }
            @Override public HardwareTimingService hardwareTiming() { return GameServices.hardwareTiming(); }
            @Override public RuntimeArtCoordinator runtimeArtCoordinator() { return GameServices.runtimeArtCoordinator(); }
            @Override public void playSfx(int id) {
                sounds.add(id);
                GameServices.audio().playSfx(id);
            }
        }.withRom(rom).withRomReader(RomByteReader.fromRom(rom)).withCamera(camera).withWaterSystem(water).withGameModule(module);
        manager = new ObjectManager(List.of(), new Sonic3kObjectRegistry(), 0, null, null,
                GameServices.graphics(), camera, services);
        services.withDirectObjectManager(manager);
        manager.enableExecThenLoadPlacement();
        manager.enforceSlotLimit();
        manager.enablePermanentDestroyLatch();
        manager.reset(LEFT);
    }

    @AfterEach
    void tearDown() {
        AbstractObjectInstance.resetCameraBoundsForTests();
        HCZWaterRushObjectInstance.HCZWaterRushPaletteCycleGate.setActive(false);
        GameServices.audio().resetState();
        SessionManager.clear();
        TestEnvironment.activeGameplayMode();
    }

    @ParameterizedTest
    @ValueSource(strings = {"sinking", "falling", "surface", "splash"})
    void hiddenRenderCopyRetiresTheChildOnlyOnItsNextDispatch(String kind) {
        manager.<AbstractObjectInstance>createDynamicObjectAtSlot(() -> switch (kind) {
            case "sinking" -> new WaterWallDebrisChild(X, WATER + 1, 0x400, 0x80, 4, null);
            case "falling" -> spray(X, WATER - 8, 1);
            case "surface" -> spray(X, WATER + 1, 2);
            default -> new WaterWallSplashChild(X, WATER);
        }, SLOT);
        when(camera.getYCopy()).thenReturn((short) 0x700);
        // A pre-execution render refresh must not overwrite the allocation's $84 flags.
        manager.refreshPostCameraRenderState();
        step();
        assertTrue(manager.occupiedDynamicSlotIds().containsKey(SLOT));
        if (kind.equals("sinking")) assertTrue(manager.occupiedDynamicSlotIds().containsKey(SLOT + 1));
        when(camera.getYCopy()).thenReturn((short) 0x500);
        replayAfterRecreation(() -> {
            step();
            assertReleased(SLOT);
            if (kind.equals("sinking")) assertReleased(SLOT + 1);
        });
    }

    @Test
    void movingAcrossTheExclusiveRightEdgeDrawsBeforeRetirement() {
        int edge = LEFT + 320 + 0x18;
        manager.createDynamicObjectAtSlot(() -> spray(edge - 8, WATER - 32, 1), SLOT);
        step();
        assertEquals(edge - 4, at(SLOT).getX());
        step();
        assertEquals(edge, at(SLOT).getX());
        step();
        assertReleased(SLOT);
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 1, 2, 3})
    void crossingSelectsTheSurfaceScriptAndRetiresOnItsRoutineChange(int animation) {
        manager.createDynamicObjectAtSlot(() -> spray(X, WATER, animation), SLOT);
        // Starting at equality, $28 gravity takes four passes before crossing.
        int[] frames = switch (animation) {
            case 0 -> new int[]{2, 2, 2, 2};
            case 1 -> new int[]{3, 3, 4, 4};
            default -> new int[]{6, 7, 6, 7};
        };
        for (int mapping : frames) {
            step();
            assertMapping(SLOT, mapping);
        }
        step();
        assertEquals(WATER, at(SLOT).getY());
        assertEquals(X + 20, at(SLOT).getX());
        assertMapping(SLOT, animation == 0 ? 2 : 8);
        replayAfterRecreation(() -> {
            // Script 4 starts with $FC, consumed on contact. Only OnWater tests
            // the routine. Scripts 5-7 hold frame 8 for delay 9 plus the load pass.
            if (animation != 0) {
                for (int i = 0; i < 9; i++) {
                    step();
                    assertEquals(X + 20, at(SLOT).getX());
                    assertMapping(SLOT, 8);
                }
            }
            step();
            assertReleased(SLOT);
        });
    }

    @Test
    void crossingDebrisKeepsItsSubpixelsAndSpawnsAnIndependentIrregularSplash() {
        manager.createDynamicObjectAtSlot(() -> new WaterWallDebrisChild(X, WATER + 2, 0x600, -0x40, 6, null), SLOT);
        step();
        assertEquals(X + 6, at(SLOT).getX());
        assertEquals(WATER + 1, at(SLOT).getY());
        assertEquals(X + 6, at(SLOT + 1).getX());
        assertEquals(WATER, at(SLOT + 1).getY());
        assertMapping(SLOT, 7);
        assertMapping(SLOT + 1, 8);
        // Flight's remaining two timer ticks survive the switch to water drag.
        // The splash in the next slot already consumed its first tick above.
        int[] splash = {8, 9, 9, 10, 9, 9, 10, 10, 9, 10};
        for (int i = 1; i <= splash.length; i++) {
            step();
            assertEquals(X + 6 + i * 3 / 2, at(SLOT).getX());
            assertEquals(WATER + 1 + (0xC0 + 8 * i * (i - 1) / 2) / 256, at(SLOT).getY());
            assertMapping(SLOT, i < 3 ? 7 : 0);
            assertMapping(SLOT + 1, splash[i - 1]);
        }
        replayAfterRecreation(() -> {
            for (int i = 1; i <= 7; i++) {
                step();
                assertMapping(SLOT, i < 3 ? 0 : 1);
                assertMapping(SLOT + 1, i <= 4 ? 10 : 8);
            }
            step();
            assertTrue(manager.occupiedDynamicSlotIds().containsKey(SLOT));
            assertReleased(SLOT + 1);
        });
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 1})
    void cleanupSubmitsTheTwoAdmittedNativeCommandsExactlyOnce(int subtype) {
        var audio = GameServices.audio();
        audio.resetState();
        AudioTestSupport.installAudio(audio, new Sonic3kAudioProfile());
        audio.beginCommandTimelineFrame(0);
        erupt(subtype);
        if (subtype != 0) {
            for (int i = 0; i < 40; i++) step();
        }
        assertEquals(List.of(Sonic3kSfx.GEYSER.id), sounds);
        audio.beginCommandTimelineFrame(frame);
        step();
        step();
        var mute = new AudioCommand.SilencePsg(0xE3);
        var stop = new AudioCommand.StopSmpsSfx(0xE4);
        var commands = audio.commandTimeline().entries().stream().map(entry -> entry.command())
                .filter(cmd -> cmd instanceof AudioCommand.SilencePsg || cmd instanceof AudioCommand.StopSmpsSfx)
                .toList();
        assertEquals(subtype == 0 ? List.of(mute, stop) : List.of(stop, mute), commands);
        assertEquals(3, sounds.size(), "the vertical repeat of the first request is rejected");
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 1})
    void bothBurstsUseTheDescendingLoopCounterAndAdvanceOnAllocation(int subtype) {
        erupt(subtype);
        for (int i = 0; i < 8; i++) {
            assertMapping(SLOT + 1 + i, (8 - i) & 7);
        }
    }

    private void erupt(int subtype) {
        player.setCentreX((short) (subtype == 0 ? X + 0x60 : X));
        player.setCentreY((short) (subtype == 0 ? WATER : WATER - 0x38));
        manager.createDynamicObjectAtSlot(() -> new HCZWaterWallObjectInstance(
                new ObjectSpawn(X, WATER, 0x3B, subtype, 0, false, WATER)), SLOT);
        when(camera.getYCopy()).thenReturn((short) 0x700);
        step();
        var timing = GameServices.hardwareTiming();
        for (int i = 0; i < 500 && timing.incompleteCount(HardwareWorkKind.KOS_MODULE_QUEUE) > 0; i++) {
            TestEnvironment.activeGameplayMode().serviceHardwareTimingBoundary(HardwareServiceBoundary.POST_OBJECTS);
            TestEnvironment.activeGameplayMode().serviceHardwareTimingBoundary(HardwareServiceBoundary.PRE_MAIN_LOOP);
        }
        assertEquals(0, timing.incompleteCount(HardwareWorkKind.KOS_MODULE_QUEUE));
        for (int i = 0; i < (subtype == 0 ? 1 : 56); i++) step();
        assertEquals(List.of(Sonic3kSfx.GEYSER.id), sounds);
    }

    private WaterWallSprayChild spray(int x, int y, int animation) {
        return new WaterWallSprayChild(x, y, 0x400, 0, animation == 0, animation, null, 0);
    }

    private void step() {
        manager.update(LEFT, player, List.of(), frame++);
        manager.refreshPostCameraRenderState();
    }

    private AbstractObjectInstance at(int slot) {
        return manager.getActiveObjects().stream().map(AbstractObjectInstance.class::cast)
                .filter(object -> object.getSlotIndex() == slot).findFirst().orElseThrow();
    }

    private void assertReleased(int slot) {
        assertFalse(manager.occupiedDynamicSlotIdsWithReservations().containsKey(slot),
                "retirement must free the native slot " + slot);
    }

    private void assertMapping(int slot, int expected) {
        var object = at(slot);
        object.appendRenderCommands(List.of());
        verify(renderer).drawFrameIndex(expected, object.getX(), object.getY(), false, false);
        clearInvocations(renderer);
    }

    private void replayAfterRecreation(Runnable run) {
        var world = manager.rewindSnapshottable();
        var before = world.capture();
        var original = at(SLOT);
        int savedFrame = frame;
        run.run();
        var after = world.capture();
        manager.setRewindInPlaceRestoreEnabledForTest(false);
        world.restore(before);
        frame = savedFrame;
        assertNotSame(original, at(SLOT));
        var restored = RewindSnapshotDiff.diffKey("geyser", before, world.capture());
        assertTrue(restored.isEmpty(), restored::toString);
        run.run();
        var replayed = RewindSnapshotDiff.diffKey("geyser", after, world.capture());
        assertTrue(replayed.isEmpty(), replayed::toString);
    }
}
