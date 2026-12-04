package com.openggf.graphics;

import com.openggf.level.Pattern;
import com.openggf.level.PatternPackedInternalAccess;
import com.openggf.level.render.SpriteMappingFrame;
import com.openggf.level.render.SpriteMappingPiece;
import com.openggf.level.render.SpritePresentationRenderer;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

class TestPatternPackedWords {
    @Test
    void matchesBytePackingAfterEveryMutator() {
        var pattern = new Pattern();
        assertPacked(pattern);
        byte[] sega = new byte[Pattern.PATTERN_SIZE_IN_ROM];
        new Random(42).nextBytes(sega);
        pattern.fromSegaFormat(sega);
        assertPacked(pattern);

        for (int i = 0; i < 64; i++) {
            // Preserve the low nibble contract even for non-native input bytes.
            pattern.setPixel(i % 8, i / 8, (byte) (0xF0 | ((i + 1) & 15)));
            assertPacked(pattern);
        }

        var source = new Pattern();
        source.fromSegaFormat(sega);
        assertPacked(source);
        pattern.copyFrom(source);
        assertPacked(pattern);
        source.clear();
        assertPacked(pattern);
        pattern.copyFrom(null);
        assertPacked(pattern);
        pattern.copyFrom(pattern);
        assertPacked(pattern);
        pattern.clear();
        assertPacked(pattern);
        assertEquals(new SpritePresentation.PatternVersion(0, 0, 0, 0), SpritePresentationRenderer.version(pattern));
    }

    @Test
    void modSubclassCanStillSupplyPixelsThroughGetPixel() {
        byte[] art = new byte[64];
        var pattern = new Pattern() {
            @Override
            public byte getPixel(int x, int y) {
                return art[y * 8 + x];
            }
        };
        assertEquals(SpritePresentation.patternVersion(art), SpritePresentationRenderer.version(pattern));
        art[31] = 7;
        art[63] = 15;
        assertEquals(SpritePresentation.patternVersion(art), SpritePresentationRenderer.version(pattern));
    }

    @Test
    void mappingVersionsKeepOnlyMappedSlotsAndStayFrozen() {
        Pattern[] patterns = {new Pattern(), new Pattern(), new Pattern()};
        patterns[1].setPixel(0, 0, (byte) 5);
        var single = new SpriteMappingPiece(0, 0, 1, 1, 1, false, false, 0);
        var partial = new SpriteMappingPiece(0, 0, 2, 1, 2, false, false, 0);
        var outside = new SpriteMappingPiece(0, 0, 1, 1, 8, false, false, 0);
        assertTrue(SpritePresentationRenderer.patternVersions(10, patterns,
                new SpriteMappingFrame(List.of(outside))).isEmpty());
        var one = SpritePresentationRenderer.patternVersions(10, patterns,
                new SpriteMappingFrame(List.of(single, single)));
        var two = SpritePresentationRenderer.patternVersions(10, patterns,
                new SpriteMappingFrame(List.of(single, partial, single)));
        var original = new SpritePresentation.PatternVersion(5, 0, 0, 0);
        var blank = new SpritePresentation.PatternVersion(0, 0, 0, 0);
        patterns[1].clear();
        assertEquals(Map.of(11, original), one);
        assertEquals(Map.of(11, original, 12, blank), two);
        assertThrows(UnsupportedOperationException.class, () -> one.put(11, blank));
        assertThrows(UnsupportedOperationException.class, () -> two.put(11, blank));
    }

    private static void assertPacked(Pattern pattern) {
        byte[] art = new byte[64];
        pattern.copyInto(art, 0);
        for (int word = 0; word < 4; word++) {
            assertEquals(PatternSampleTable.pack(art, word * 16), PatternPackedInternalAccess.word(pattern, word));
        }
        assertEquals(SpritePresentation.patternVersion(art), SpritePresentationRenderer.version(pattern));
    }
}
