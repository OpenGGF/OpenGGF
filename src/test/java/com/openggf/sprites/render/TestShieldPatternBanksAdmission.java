package com.openggf.sprites.render;

import com.openggf.graphics.GraphicsManager;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/**
 * Which shield owners draw shared tiles is decided at team admission, never by the body renderer
 * an owner has installed when its shield first draws.
 */
class TestShieldPatternBanksAdmission {
    @Test
    void onlyTheOwnersAdmissionRecordedDrawSharedShieldTiles() {
        var art = TestSharedPlayableArt.art();
        var banks = new ShieldPatternBanks();
        AbstractPlayableSprite first = follower();
        AbstractPlayableSprite second = follower();
        AbstractPlayableSprite unrecorded = follower();
        // Its body draws shared art, but admission did not count its shield as shared.
        when(unrecorded.getSpriteRenderer()).thenReturn(
                new SharedPlayableArt(TestSharedPlayableArt.allocator()).renderer(art, new GraphicsManager()));

        banks.admit(Set.of(first, second), art);

        var shared = banks.renderer(first, art);
        assertTrue(SharedPlayableArt.isShared(shared));
        assertTrue(SharedPlayableArt.isShared(banks.renderer(second, art)));
        assertEquals(shared.patternBankBase(), banks.renderer(second, art).patternBankBase());
        assertFalse(SharedPlayableArt.isShared(banks.renderer(unrecorded, art)));

        // Only the admitted insta-shield art is shared: other art was neither proven nor
        // counted, so it takes an owner bank. Equal tiles from a reloaded art set still share.
        var other = TestSharedPlayableArt.art();
        var otherTiles = new com.openggf.level.Pattern[other.artTiles().length];
        for (int i = 0; i < otherTiles.length; i++) {
            otherTiles[i] = new com.openggf.level.Pattern();
            otherTiles[i].setPixel(0, 0, (byte) (i + 1));
        }
        var fire = new com.openggf.sprites.art.SpriteArtSet(otherTiles, other.mappingFrames(), other.dplcFrames(),
                0, 0, 1, other.bankSize(), null, null);
        assertFalse(SharedPlayableArt.isShared(banks.renderer(first, fire)));
        assertTrue(SharedPlayableArt.isShared(banks.renderer(second, TestSharedPlayableArt.art())));

        // An object-art reload releases the banks but keeps the admitted team's decision.
        banks.clear();
        assertTrue(SharedPlayableArt.isShared(banks.renderer(first, art)));
    }

    @Test
    void aSingleShareableOwnerKeepsItsOwnBankWhichCostsNoMore() {
        var art = TestSharedPlayableArt.art();
        var banks = new ShieldPatternBanks();
        AbstractPlayableSprite only = follower();
        banks.admit(Set.of(only), art);
        assertFalse(SharedPlayableArt.isShared(banks.renderer(only, art)));
        banks.admit(Set.of(only, follower()), null);
        assertFalse(SharedPlayableArt.isShared(banks.renderer(only, art)), "unknown art is never shared");
    }

    private static AbstractPlayableSprite follower() {
        AbstractPlayableSprite sprite = mock(AbstractPlayableSprite.class);
        when(sprite.isCpuControlled()).thenReturn(true);
        return sprite;
    }
}
