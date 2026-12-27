package com.openggf.game.sonic1.objects;

import com.openggf.game.sonic1.audio.Sonic1Sfx;
import com.openggf.level.objects.AbstractObjectInstance;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.TestObjectServices;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class TestS1FlamethrowerSound {
    @Test
    void loadedPipeBeyondTheRightEdgeWarnsOnlyWhenItExpandsAgain() {
        var sounds = new ArrayList<Integer>();
        // The first Scrap Brain 2 pipe lies in the initial placement window.
        var pipe = new Sonic1FlamethrowerObjectInstance(new ObjectSpawn(0x175, 0x196, 0x6D, 0x43, 0, false, 0));
        pipe.setServices(new TestObjectServices() {
            @Override public void playSfx(int id) { sounds.add(id); }
        });
        AbstractObjectInstance.updateCameraBounds(0, 0x100, 320, 0x1E0, 0);
        try {
            pipe.refreshPostCameraRenderState();
            // $43 selects 128 and 96, each counting down through zero.
            for (int i = 0; i < 225; i++) pipe.update(i, null);
            assertTrue(sounds.isEmpty());
            pipe.update(225, null);
            pipe.update(226, null);
            assertEquals(List.of(Sonic1Sfx.FLAMETHROWER.id), sounds);
        } finally {
            AbstractObjectInstance.resetCameraBoundsForTests();
        }
    }
}
