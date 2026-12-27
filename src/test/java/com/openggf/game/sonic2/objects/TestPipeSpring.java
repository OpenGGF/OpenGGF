package com.openggf.game.sonic2.objects;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import com.openggf.level.objects.*;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import static org.mockito.Mockito.*;

class TestPipeSpring {
    @Test void partnerRaisesTheSpringAndTheSecondFrameIsSolid() throws Exception {
        var services = mock(ObjectServices.class, RETURNS_DEEP_STUBS);
        var main = mock(AbstractPlayableSprite.class);
        var other = mock(AbstractPlayableSprite.class);
        var spring = new PipeExitSpringObjectInstance(new ObjectSpawn(160, 112, 0x7B, 0, 0, false, 0), "spring");
        spring.setServices(services);
        when(services.playerQuery().nativeP2OrNull()).thenReturn(other);
        when(other.getCentreX()).thenReturn((short) 160);
        when(other.getCentreY()).thenReturn((short) 120);
        var art = new com.openggf.game.sonic2.Sonic2ObjectArt(null, null);
        var scripts = art.getClass().getDeclaredMethod("createPipeExitSpringAnimations");
        scripts.setAccessible(true);
        when(services.renderManager().getAnimations(anyString())).thenReturn(
                (com.openggf.sprites.animation.SpriteAnimationSet) scripts.invoke(art));
        var solids = services.solidExecution();
        when(solids.resolveSolidNowAll()).thenReturn(
                new com.openggf.game.solid.SolidCheckpointBatch(spring, java.util.Map.of()));
        spring.update(1, main);
        assertFalse(spring.isSolidFor(main));
        for (int i = 0; i < 6; i++) spring.update(i + 2, main);
        assertTrue(spring.isSolidFor(main));
        // Only the initial idle tick may collide. The last tick displayed
        // frame two after its collision pass had already been skipped.
        verify(solids, times(1)).resolveSolidNowAll();
        spring.update(8, main);
        verify(solids, times(2)).resolveSolidNowAll();

        // The partner stays in the tube. Ani_obj7B consumes $FD on pass 31.
        // Pass 32 still sees prev_anim=3, so it displays idle before raising again.
        for (int pass = 9; pass <= 31; pass++) spring.update(pass, main);
        spring.update(32, main);
        assertTrue(spring.isSolidFor(main), "idle pass between raises");
        spring.update(33, main);
        assertFalse(spring.isSolidFor(main), "partner requests another raise");
    }
}
