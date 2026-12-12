package com.openggf.game;

import com.openggf.game.sonic3k.Sonic3kObjectArtProvider;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.Mockito.mock;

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
}
