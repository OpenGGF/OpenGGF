package com.openggf.game.sonic2.objects;

import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.TestObjectServices;
import com.openggf.level.render.PatternSpriteRenderer;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.mockito.Mockito.*;

class TestEhzWaterfallPartner {
    @Test
    void partnerActivatesTheLowerSegmentOnlyInsideTheHalfOpenInterval() {
        var lead = mock(AbstractPlayableSprite.class);
        var partner = mock(AbstractPlayableSprite.class);
        when(lead.getCentreX()).thenReturn((short) 0xBA0);
        var renderer = mock(PatternSpriteRenderer.class);
        var waterfall = new EHZWaterfallObjectInstance(
                new ObjectSpawn(0xB60, 0x3A0, 0x49, 2, 0, false, 0x3A0), "Waterfall") {
            @Override protected PatternSpriteRenderer getRenderer(String key) { return renderer; }
        };
        waterfall.setServices(new TestObjectServices().withSidekicks(List.of(partner)));
        when(partner.getCentreX()).thenReturn((short) 0xB20);
        waterfall.update(0, lead);
        waterfall.appendRenderCommands(List.of());
        verify(renderer).drawFrameIndex(3, 0xB60, 0x3A0, false, false);

        when(partner.getCentreX()).thenReturn((short) 0xB1F);
        waterfall.update(1, lead);
        waterfall.appendRenderCommands(List.of());
        verify(renderer).drawFrameIndex(2, 0xB60, 0x3A0, false, false);
    }
}
