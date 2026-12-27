package com.openggf.game.sonic2.objects;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import com.openggf.level.objects.*;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.game.PlayableEntity;
import java.util.List;
import static org.mockito.Mockito.*;

class TestPipeSpring {
    @Test void partnerRaisesTheSpringAndTheSecondFrameIsSolid() throws Exception {
        var services = mock(ObjectServices.class, RETURNS_DEEP_STUBS);
        var main = mock(AbstractPlayableSprite.class);
        var other = mock(AbstractPlayableSprite.class);
        when(services.playerQuery().playersFor(any(ObjectPlayerParticipationPolicy.class))).thenReturn(List.of(main, other));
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
        spring.update(1, main);
        assertFalse(spring.isSolidFor(main));
        for (int i = 0; i < 6; i++) spring.update(i + 2, main);
        assertTrue(spring.isSolidFor(main));
    }
}
