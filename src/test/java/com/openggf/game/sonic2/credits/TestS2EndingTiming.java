package com.openggf.game.sonic2.credits;

import com.openggf.game.sonic2.credits.Sonic2EndingCutsceneManager.CutsceneState;
import com.openggf.game.GameServices;
import com.openggf.graphics.GraphicsManager;
import com.openggf.level.Palette;
import com.openggf.level.PatternDesc;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;

class TestS2EndingTiming {
    private final java.util.List<Integer> playerFrames = new java.util.ArrayList<>();
    private final Sonic2EndingCutsceneManager scene = new Sonic2EndingCutsceneManager(decision -> {
        if (decision.owner().equals("sonic")) playerFrames.add(decision.mappingFrame());
    });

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
        var frame = bird.getClass().getDeclaredField("animFrame");
        frame.setAccessible(true);
        for (int move = 1; move <= 192; move++) {
            update.invoke(scene);
            assertEquals(((move - 1) / 6) % 2, frame.getInt(bird), "wing pose on move " + move);
        }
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

    @ParameterizedTest
    @CsvSource({"enterInit,0,9", "updatePaletteSetup2,0,9", "enterCharacterAppear,0,5", "enterCameraScroll,2,5"})
    @RequiresRom(SonicGame.SONIC_2)
    void paletteChangerInitializesBeforeItsFirstCountdown(String start, int line, int period) throws Exception {
        scene.initialize(GameServices.rom().getRom());
        if (start.equals("updatePaletteSetup2")) {
            step("enterInit");
            for (int i = 0; i < 80; i++) scene.update();
        }
        if (start.equals("enterCameraScroll")) step("enterCharacterAppear");
        step(start);
        var display = scene.getClass().getDeclaredField("displayPalettes");
        display.setAccessible(true);
        var palette = ((Palette[]) display.get(scene))[line];
        int changes = 0;
        for (int pass = 1; pass <= 1 + period * 2; pass++) {
            int before = brightness(palette);
            scene.update();
            if (before != brightness(palette)) changes++;
            assertEquals((pass - 1) / period, changes, "palette changes by pass " + pass);
        }
    }

    private static int brightness(Palette palette) {
        int total = 0;
        for (var color : palette.colors) total += (color.r & 255) + (color.g & 255) + (color.b & 255);
        return total;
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
    @RequiresRom(SonicGame.SONIC_2)
    void superFlightCyclesFourColoursAfterThePhotosAndSkipsTheLastRow() throws Exception {
        scene.initialize(GameServices.rom().getRom());
        set("routine", Sonic2EndingArt.EndingRoutine.SUPER_SONIC);
        for (int i = 0; i < 3500 && !scene.isSkyPhase(); i++) scene.update();
        assertEquals(CutsceneState.CHARACTER_APPEAR, scene.getState());
        var display = scene.getClass().getDeclaredField("displayPalettes");
        display.setAccessible(true);
        var line = ((Palette[]) display.get(scene))[0];

        // The appearance tick itself runs PalCycle_Load. ObjC9 still fades the first few rows.
        for (int i = 0; i < 14; i++) scene.update();
        assertShades(line, 0xACC, 0xAEC, 0xEEE, 0xEEE);
        scene.update();
        assertShades(line, 0x4EE, 0xAEE, 0xEEE, 0xEEE);
        scene.update();
        assertShades(line, 0x4CC, 0xAEC, 0xEEE, 0xEEE);
        for (int i = 17; i <= 70; i++) scene.update();
        assertShades(line, 0x0EE, 0x6EE, 0xAEE, 0xEEE);
        for (int i = 0; i < 8; i++) {
            scene.update();
            assertShades(line, 0x0EE, 0x4EE, 0x8EE, 0xCEE);
        }
        for (int i = 0; i < 8; i++) scene.update();
        assertShades(line, 0x0EE, 0x6EE, 0xAEE, 0xEEE);
        scene.update();
        assertShades(line, 0x4EE, 0xAEE, 0xEEE, 0xEEE);
    }

    private static void assertShades(Palette line, int... words) {
        for (int i = 0; i < words.length; i++) {
            var expected = new Palette.Color();
            expected.fromSegaFormat(words[i]);
            var actual = line.getColor(i + 2);
            assertEquals(expected.r & 255, actual.r & 255, "red at shade " + i);
            assertEquals(expected.g & 255, actual.g & 255, "green at shade " + i);
            assertEquals(expected.b & 255, actual.b & 255, "blue at shade " + i);
        }
    }

    @Test
    @RequiresRom(SonicGame.SONIC_2)
    void superSonicKeepsFlyingBesideThePlaneWhenTheBirdsArrive() throws Exception {
        scene.initialize(GameServices.rom().getRom());
        set("routine", Sonic2EndingArt.EndingRoutine.SUPER_SONIC);
        step("enterCharacterAppear");
        for (int i = 0; i < 800; i++) scene.update();
        assertEquals(0xC0, read("charOnTornadoX"));
        assertEquals(0x90, read("charOnTornadoY"));
        playerFrames.clear();
        for (int i = 0; i < 4; i++) scene.update();
        assertEquals(4, playerFrames.size());
        assertEquals(java.util.Set.of(0xB5, 0xB9), java.util.Set.copyOf(playerFrames));
        assertEquals(playerFrames.get(0), playerFrames.get(2));
        assertEquals(playerFrames.get(1), playerFrames.get(3));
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
