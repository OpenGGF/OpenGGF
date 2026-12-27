package com.openggf.game.sonic2.objects.badniks;

import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.TestObjectServices;
import com.openggf.level.render.PatternSpriteRenderer;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class TestRexonCycle {
    @Test
    void tipWaitsForUnderflowAndTakesExactlyThirtySteps() {
        var spawn = new ObjectSpawn(0x1140, 0x5B8, 0x96, 0x0E, 0, true, 0x85B8);
        var renderer = mock(PatternSpriteRenderer.class);
        var tip = new RexonHeadObjectInstance(spawn, new RexonBadnikInstance(spawn),
                spawn.x(), spawn.y(), 8, false) {
            @Override protected PatternSpriteRenderer getRenderer(String key) { return renderer; }
        };
        tip.setServices(new TestObjectServices());
        tip.update(0, null);
        tip.appendRenderCommands(java.util.List.of());
        verifyNoInteractions(renderer);
        tip.update(1, null);
        tip.appendRenderCommands(java.util.List.of());
        verify(renderer).drawFrameIndex(0, 0x1128, 0x5C8, false, false);
        for (int tick = 2; tick <= 7; tick++) tip.update(tick, null);
        assertEquals(0x5C8, tip.getY());
        tip.update(8, null);
        assertEquals(0x5C6, tip.getY());
        for (int tick = 9; tick <= 38; tick++) tip.update(tick, null);
        assertEquals(0x58C, tip.getY());
        assertEquals(0x1123, tip.getX());
    }

    @Test
    void firstPassDoesNotAdvanceThePatrolOrExposeThePlatform() {
        var spawn = new ObjectSpawn(0x1140, 0x5B8, 0x96, 0x0E, 0, true, 0x85B8);
        var body = new RexonBadnikInstance(spawn);
        var main = mock(AbstractPlayableSprite.class);
        var sprites = mock(com.openggf.sprites.managers.SpriteManager.class);
        when(main.getCentreX()).thenReturn((short) 0x1040);
        when(sprites.getAllSprites()).thenReturn(java.util.List.of(main));
        body.setServices(new TestObjectServices().withSpriteManager(sprites));
        var unloaded = body.captureRewindState();
        body.update(0, main);
        assertEquals(0x1140, body.getX());
        assertFalse(body.isSolidFor(main));
        body.update(1, main);
        assertEquals(0x113F, body.getX());
        assertTrue(body.isSolidFor(main));
        body.restoreRewindState(unloaded);
        body.update(0, main);
        assertFalse(body.isSolidFor(main));
        body.update(1, main);
        for (int tick = 2; tick <= 8; tick++) body.update(tick, main);
        assertEquals(0x113F, body.getX());
    }

    @Test
    void laterSlotOnlyInitializesTheShotOnTheFiringPass() {
        var spawn = new ObjectSpawn(0x1140, 0x5B8, 0x96, 0x0E, 0, true, 0x85B8);
        var tip = new RexonHeadObjectInstance(spawn, new RexonBadnikInstance(spawn),
                spawn.x(), spawn.y(), 8, false);
        var services = new TestObjectServices().withIsolatedObjectManager();
        tip.setServices(services);
        tip.setSlotIndex(0x30);
        for (int i = 0; i < 80 && services.objectManager().getActiveObjects().isEmpty(); i++) {
            tip.update(i, null);
        }
        var shot = (BadnikProjectileInstance) services.objectManager().getActiveObjects().iterator().next();
        assertTrue(shot.getSlotIndex() > tip.getSlotIndex());
        int x = tip.getX() - 16;
        shot.update(80, null);
        assertEquals(x, shot.getX());
        assertFalse(shot.submitsToSpritePass());
        shot.update(81, null);
        assertEquals(x - 1, shot.getX());
        assertTrue(shot.submitsToSpritePass());
    }
}
