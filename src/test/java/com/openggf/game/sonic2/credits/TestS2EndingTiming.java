package com.openggf.game.sonic2.credits;

import com.openggf.game.sonic2.credits.Sonic2EndingCutsceneManager.CutsceneState;
import com.openggf.game.GameServices;
import com.openggf.graphics.GraphicsManager;
import com.openggf.level.PatternDesc;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;

class TestS2EndingTiming {
    private final Sonic2EndingCutsceneManager scene = new Sonic2EndingCutsceneManager();

    private void set(String name, Object value) throws Exception {
        var field = scene.getClass().getDeclaredField(name);
        field.setAccessible(true);
        field.set(scene, value);
    }

    private int read(String name) throws Exception {
        var field = scene.getClass().getDeclaredField(name);
        field.setAccessible(true);
        return field.getInt(scene);
    }

    private void step(String name) throws Exception {
        var method = scene.getClass().getDeclaredMethod(name);
        method.setAccessible(true);
        method.invoke(scene);
    }

    @Test
    void tailsUsesTheNormalJumpWithHisOwnFrames() throws Exception {
        set("routine", Sonic2EndingArt.EndingRoutine.TAILS);
        step("spawnDepartureChildObjects");
        set("horizScrollOffset", -86);
        set("vscrollOffset", 202);
        step("updateObjCe");
        set("standingFlag", true);
        step("updateObjCe");
        for (int i = 0; i < 6; i++) step("updateObjCe");
        assertEquals(0x11, read("objCeFrame"));
        assertEquals(70, read("objCeX"));
        assertEquals(22, read("objCeY"));
    }

    @Test
    @SuppressWarnings("unchecked")
    void hoverUsesArrivalHeightAndStartsWithDownwardVelocity() throws Exception {
        var scene = new Sonic2EndingCutsceneManager();
        var ctor = Class.forName(Sonic2EndingCutsceneManager.class.getName() + "$Bird")
                .getDeclaredConstructor(int.class, int.class, int.class, int.class, int.class);
        ctor.setAccessible(true);
        var bird = ctor.newInstance(-160 << 8, 72 << 8, 256, -32, 72);
        var x = bird.getClass().getDeclaredField("xSub");
        var y = bird.getClass().getDeclaredField("ySub");
        x.setAccessible(true);
        y.setAccessible(true);
        var birds = scene.getClass().getDeclaredField("birds");
        birds.setAccessible(true);
        ((java.util.List<Object>) birds.get(scene)).add(bird);
        var update = scene.getClass().getDeclaredMethod("updateBirds");
        update.setAccessible(true);
        update.invoke(scene);
        assertEquals(-160 << 8, x.getInt(bird));
        for (int i = 0; i < 192; i++) update.invoke(scene);
        assertEquals(48 << 8, y.getInt(bird));
        update.invoke(scene);
        assertEquals(32 << 8, x.getInt(bird));
        assertEquals((48 << 8) + 128, y.getInt(bird));
        update.invoke(scene);
        assertEquals((48 << 8) + 252, y.getInt(bird));
    }

    @Test
    void panAndFinalFlightUseUnderflowClocks() throws Exception {
        set("routine", Sonic2EndingArt.EndingRoutine.SUPER_SONIC);
        set("departureTimer", 1);
        set("superDepartureTick", 2);
        step("updateDeparture");
        var helix = scene.getClass().getDeclaredField("objCfHelixActive");
        helix.setAccessible(true);
        assertFalse(helix.getBoolean(scene));
        step("updateDeparture");
        assertTrue(helix.getBoolean(scene));
        step("updateCameraPan");
        assertEquals(-58, read("horizScrollOffset"));
        assertEquals(136, read("vscrollOffset"));
        var standing = scene.getClass().getDeclaredField("standingFlag");
        standing.setAccessible(true);
        for (int i = 2; i <= 21; i++) step("updateCameraPan");
        assertFalse(standing.getBoolean(scene));
        step("updateCameraPan");
        assertTrue(standing.getBoolean(scene));
        for (int i = 1; i <= 21; i++) step("updateSuperFinal");
        assertEquals(0x31, read("charOnTornadoX"));
        step("updateSuperFinal");
        assertEquals(0x30, read("charOnTornadoX"));
    }

    @Test
    @RequiresRom(SonicGame.SONIC_2)
    void blankLeadInAndPhotoWaitsUseSignedUnderflow() throws Exception {
        var scene = new Sonic2EndingCutsceneManager();
        scene.initialize(GameServices.rom().getRom());
        for (int tick = 1; tick <= 615; tick++) {
            scene.update();
            switch (tick) {
                case 96, 613 -> assertEquals(CutsceneState.PALETTE_WAIT_2, scene.getState());
                case 97, 614 -> assertEquals(CutsceneState.PHOTO_LOAD, scene.getState());
                case 98, 615 -> assertEquals(CutsceneState.INIT, scene.getState());
                case 99, 483 -> assertEquals(CutsceneState.PALETTE_WAIT_1, scene.getState());
                case 484 -> assertEquals(CutsceneState.PALETTE_SETUP_2, scene.getState());
            }
        }
    }

    @Test
    @RequiresRom(SonicGame.SONIC_2)
    void backgroundFadesAfterTheCharacterAndCloudsWaitForMainEnding() throws Exception {
        scene.initialize(GameServices.rom().getRom());
        step("enterCharacterAppear");
        assertEquals(1, read("paletteFadeEndLine"));
        for (int tick = 0; tick < 64; tick++) scene.update();
        assertEquals(CutsceneState.CHARACTER_APPEAR, scene.getState());
        scene.update();
        assertEquals(CutsceneState.CAMERA_SCROLL, scene.getState());
        assertEquals(2, read("paletteFadeStartLine"));
        var clouds = scene.getClass().getDeclaredField("clouds");
        clouds.setAccessible(true);
        for (int tick = 0; tick < 192; tick++) scene.update();
        assertEquals(CutsceneState.CAMERA_SCROLL, scene.getState());
        assertEquals(0, ((java.util.List<?>) clouds.get(scene)).size());
        scene.update();
        assertEquals(CutsceneState.MAIN_ENDING, scene.getState());
        scene.update();
        var active = (java.util.List<?>) clouds.get(scene);
        assertEquals(0, active.size(), "the initial cloud timer counts through zero");
        scene.update();
        assertEquals(1, active.size());
        var first = active.getFirst();
        var y = first.getClass().getDeclaredField("ySub");
        y.setAccessible(true);
        assertEquals(0x100 << 8, y.getInt(first), "ObjCB_Init returns at its spawn position");
        scene.update();
        assertTrue(y.getInt(first) < (0x100 << 8));
    }

    @Test
    void superFlightMovesHalfAPixelHorizontallyForSixtyFourTicks() throws Exception {
        set("routine", Sonic2EndingArt.EndingRoutine.SUPER_SONIC);
        set("charOnTornadoX", 0xA0);
        set("charOnTornadoY", 0x50);
        set("tornadoTimer", 100);
        for (int i = 1; i <= 65; i++) {
            step("updateBirdsAndHold");
            assertEquals(0xA0 + Math.min(i, 64) / 2, read("charOnTornadoX"));
            assertEquals(0x50 + Math.min(i, 64), read("charOnTornadoY"));
        }
    }

    @Test
    @RequiresRom(SonicGame.SONIC_2)
    void tailsJumpUsesTheSecondPaletteLine() throws Exception {
        scene.initialize(GameServices.rom().getRom());
        set("routine", Sonic2EndingArt.EndingRoutine.TAILS);
        step("enterCharacterAppear");
        step("enterMainEnding");
        step("startObjCc");
        step("spawnDepartureChildObjects");
        set("objCeFrame", 0x11);
        var graphics = mock(GraphicsManager.class);
        var palettes = new java.util.ArrayList<Integer>();
        // Map_objCF_02DE begins at tile $4C. Capture the reused descriptor at submission.
        doAnswer(call -> {
            palettes.add(call.getArgument(1, PatternDesc.class).getPaletteIndex());
            return null;
        }).when(graphics).renderPatternWithId(eq(Sonic2EndingArt.PATTERN_BASE_VRAM + 0x4C),
                any(PatternDesc.class), anyInt(), anyInt());
        var draw = scene.getClass().getDeclaredMethod("drawMainEnding", GraphicsManager.class);
        draw.setAccessible(true);
        draw.invoke(scene, graphics);
        assertEquals(java.util.List.of(1), palettes);
    }
}
