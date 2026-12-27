package com.openggf.game.sonic2.credits;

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
}
