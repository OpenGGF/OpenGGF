package com.openggf.game;

import com.openggf.game.sonic3k.Sonic3kObjectArtProvider;
import com.openggf.graphics.PatternAtlasRange;
import com.openggf.level.Pattern;
import com.openggf.level.objects.ObjectSpriteSheet;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** Game-specific art lookups see through mod art overlays to the module's own provider. */
class TestObjectArtOverlayOwner {

    @Test
    void s3kProviderResolvesThroughStackedOverlays() {
        Sonic3kObjectArtProvider s3k = mock(Sonic3kObjectArtProvider.class);
        ObjectArtProvider overlaid = new ObjectArtOverlayProvider(
                new ObjectArtOverlayProvider(s3k, Map.of()), Map.of());

        assertSame(s3k, ObjectArtOverlayProvider.owner(overlaid));
        assertSame(s3k, Sonic3kObjectArtProvider.of(overlaid));
        assertSame(s3k, Sonic3kObjectArtProvider.of(s3k));
    }

    @Test
    void otherGamesAndMissingProvidersHaveNoS3kOwner() {
        ObjectArtProvider other = mock(ObjectArtProvider.class);
        assertNull(Sonic3kObjectArtProvider.of(new ObjectArtOverlayProvider(other, Map.of())));
        assertNull(Sonic3kObjectArtProvider.of(null));
        assertNull(ObjectArtOverlayProvider.owner(null));
    }

    /** The game's provider adds boss and transformation art after its own tiles during an act. */
    @Test
    void stackedSheetsSitAtTheTopOfTheObjectRangeAndStayThereWhenTheGameAddsArt() {
        int first = PatternAtlasRange.OBJECTS.base();
        var base = mock(ObjectArtProvider.class);
        when(base.getRegularPatternCount()).thenReturn(100);
        when(base.ensurePatternsCached(any(), anyInt())).thenAnswer(call -> (int) call.getArgument(1) + 100);
        var inner = new ObjectArtOverlayProvider(base, Map.of("inner", sheet(7)));
        var outer = new ObjectArtOverlayProvider(inner, Map.of("outer", sheet(5)));

        assertEquals(first + outer.getRegularPatternCount(), outer.ensurePatternsCached(null, first));
        int top = PatternAtlasRange.OBJECTS.endExclusive();
        assertEquals(List.of(top - 7, top - 12), placement(outer));

        when(base.getRegularPatternCount()).thenReturn(400);
        when(base.ensurePatternsCached(any(), anyInt())).thenAnswer(call -> (int) call.getArgument(1) + 400);
        assertEquals(first + 412, outer.ensurePatternsCached(null, first));
        assertEquals(List.of(top - 7, top - 12), placement(outer));
    }

    private static List<Integer> placement(ObjectArtProvider provider) {
        return Stream.of("inner", "outer").map(key -> provider.getRenderer(key).getPatternBase()).toList();
    }

    private static ObjectSpriteSheet sheet(int tiles) {
        return new ObjectSpriteSheet(Stream.generate(Pattern::new).limit(tiles).toArray(Pattern[]::new),
                List.of(), 0, 1);
    }
}
