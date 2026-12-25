package com.openggf.game.sonic3k;

import com.openggf.game.GameServices;
import com.openggf.game.session.SessionManager;
import com.openggf.game.sonic3k.constants.Sonic3kZoneIds;
import com.openggf.level.render.SpritePresentationRenderer;
import com.openggf.level.rings.LostRingObjectInstance;
import com.openggf.tests.HeadlessTestFixture;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

@RequiresRom(SonicGame.SONIC_3K)
class TestS3kLostRingSparkle {
    @AfterEach
    void clearSession() {
        SessionManager.clear();
    }

    @Test
    void collectedRingRetainsItsSlotThroughTheFinalSparkleCommand() {
        var fixture = HeadlessTestFixture.builder().withZoneAndAct(Sonic3kZoneIds.ZONE_MHZ, 1).build();
        // Finish the initial Process_Sprites pass before admitting a normal gameplay pickup.
        fixture.stepIdleFrames(1);
        var player = fixture.sprite();
        var level = GameServices.level();
        var objects = level.getObjectManager();
        level.getRingManager().spawnLostRings(player, 1, objects.getFrameCounter());
        var ring = objects.activeObjectsOfType(LostRingObjectInstance.class).getFirst();
        int slot = ring.getSlotIndex();
        int before = player.getRingCount();

        ring.markCollected(objects.getFrameCounter(), player);
        fixture.stepIdleFrames(1);
        assertEquals(objects.getFrameCounter(), ring.getSparkleStartFrame());
        assertEquals(before + 1, player.getRingCount());
        assertEquals(0, ring.getCollisionFlags());

        // loc_1A7C2 (sonic3k.asm:35699-35712) falls through to the first frame.
        // Four six-pass frames lead to $FC at loc_1AC68 (sonic3k.asm:36254-36260).
        fixture.stepIdleFrames(23);
        var last = picture(ring);
        assertFalse(last.isEmpty(), "the fourth mapping must be visible before $FC");
        fixture.stepIdleFrames(1);
        assertEquals(24, objects.getFrameCounter() - ring.getSparkleStartFrame());
        assertFalse(ring.isDestroyed(), "$FC advances the routine without deleting the ring");
        assertEquals(last, picture(ring), "Draw_Sprite still sees the last mapping on $FC");
        assertFalse(objects.reserveDynamicSlot(slot), "the sparkling ring still owns its slot");
        fixture.stepIdleFrames(1);
        assertEquals(25, objects.getFrameCounter() - ring.getSparkleStartFrame());
        assertTrue(ring.isDestroyed());
        assertTrue(picture(ring).isEmpty());
        assertTrue(objects.reserveDynamicSlot(slot), "the delete routine returns the slot to AllocateObject");
        objects.releaseDynamicSlot(slot);
        assertEquals(before + 1, player.getRingCount(), "the sparkle cannot be picked up twice");
    }

    private static List<Integer> picture(LostRingObjectInstance ring) {
        var camera = GameServices.camera();
        return SpritePresentationRenderer.prepare(GameServices.graphics(), camera.getX(), camera.getY(),
                () -> ring.appendRenderCommands(new ArrayList<>()))
                .tiles().stream().map(tile -> tile.patternId()).toList();
    }
}
