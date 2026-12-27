package com.openggf.game.sonic2.credits;

import com.openggf.game.sonic2.credits.Sonic2EndingCutsceneManager.CutsceneState;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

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
        assertEquals(false, helix.getBoolean(scene));
        step("updateDeparture");
        assertEquals(true, helix.getBoolean(scene));
        step("updateCameraPan");
        assertEquals(-58, read("horizScrollOffset"));
        assertEquals(136, read("vscrollOffset"));
        var standing = scene.getClass().getDeclaredField("standingFlag");
        standing.setAccessible(true);
        for (int i = 2; i <= 21; i++) step("updateCameraPan");
        assertEquals(false, standing.getBoolean(scene));
        step("updateCameraPan");
        assertEquals(true, standing.getBoolean(scene));
        for (int i = 1; i <= 21; i++) step("updateSuperFinal");
        assertEquals(0x31, read("charOnTornadoX"));
        step("updateSuperFinal");
        assertEquals(0x30, read("charOnTornadoX"));
    }

    @Test
    @com.openggf.tests.rules.RequiresRom(com.openggf.tests.rules.SonicGame.SONIC_2)
    void blankLeadInAndPhotoWaitsUseSignedUnderflow() throws Exception {
        var scene = new Sonic2EndingCutsceneManager();
        scene.initialize(com.openggf.game.GameServices.rom().getRom());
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
    @com.openggf.tests.rules.RequiresRom(com.openggf.tests.rules.SonicGame.SONIC_2)
    void backgroundFadesAfterTheCharacterAndCloudsWaitForMainEnding() throws Exception {
        scene.initialize(com.openggf.game.GameServices.rom().getRom());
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
        assertEquals(1, ((java.util.List<?>) clouds.get(scene)).size());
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
}
