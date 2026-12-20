package com.openggf.graphics;

import org.junit.jupiter.api.Test;

import java.util.concurrent.CompletableFuture;

import static org.junit.jupiter.api.Assertions.*;

class TestPreparedLevelGraphics {
    @Test
    void privateAtlasIsScopedToTheBuildingThreadAndUnwindsOnFailure() {
        var graphics = new GraphicsManager();
        graphics.initHeadless();
        var live = graphics.getPatternAtlas();
        var reservation = new PreparedLevelGraphics.Reservation(graphics);

        assertFalse(PreparedLevelGraphics.hasActiveBuild());
        var prepared = reservation.prepareWorld(build -> {
            assertTrue(PreparedLevelGraphics.hasActiveBuild());
            assertSame(build.atlas, graphics.getPatternAtlas());
            assertSame(live, CompletableFuture.supplyAsync(graphics::getPatternAtlas).join());
            assertThrows(IllegalStateException.class,
                    () -> reservation.prepare(() -> graphics.registerCommand((x, y, w, h) -> {})));
            assertSame(build.atlas, graphics.getPatternAtlas());
            return build;
        });
        try {
            assertFalse(PreparedLevelGraphics.hasActiveBuild());
            assertSame(live, graphics.getPatternAtlas());
            assertThrows(IllegalArgumentException.class, () -> prepared.rehearseSpriteTable(() -> {
                assertTrue(PreparedLevelGraphics.hasActiveBuild());
                assertSame(prepared.atlas, graphics.getPatternAtlas());
                throw new IllegalArgumentException("aborted rehearsal");
            }));
            assertFalse(PreparedLevelGraphics.hasActiveBuild());
            assertSame(live, graphics.getPatternAtlas());
        } finally {
            prepared.discard();
            graphics.cleanup();
        }
    }
}
