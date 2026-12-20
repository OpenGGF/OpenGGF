package com.openggf.mods.scene.host;

import static org.junit.jupiter.api.Assertions.*;

import com.openggf.mods.scene.SceneImage;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class TestSceneTextureCache {
    private final List<Integer> deleted = new ArrayList<>();
    private final List<Integer> reuploaded = new ArrayList<>();
    private int texturesCreated;
    private int packed;
    private final SceneTextureCache cache = new SceneTextureCache(new SceneTextureCache.Gpu() {
        @Override public int createAtlas(int side) {
            return ++texturesCreated;
        }

        @Override public void uploadAtlas(int texture, int x, int y, SceneImage image) {
            assertTrue(x >= 0 && y >= 0);
            assertTrue(x + image.width() + 2 <= SceneTextureCache.ATLAS_SIZE);
            assertTrue(y + image.height() + 2 <= SceneTextureCache.ATLAS_SIZE);
            packed++;
        }

        @Override public int upload(SceneImage image) {
            return ++texturesCreated;
        }

        @Override public void reupload(int texture, SceneImage image) {
            reuploaded.add(texture);
        }

        @Override public void delete(int texture) {
            deleted.add(texture);
        }
    });

    private static SceneImage image(int width, int height) {
        return new SceneImage(width, height, new int[width * height]);
    }

    private SceneTextureCache.Region draw(SceneImage image) {
        int width = image == null ? 1 : image.width();
        int height = image == null ? 1 : image.height();
        cache.prepare(List.of(new SceneDrawOp(image, 0, 0, width, height, 0, 0, width, height, -1, 0, null)), true);
        return cache.region(image);
    }

    @Test
    void anImageDrawnEveryFrameKeepsItsOneUpload() {
        SceneImage kept = image(16, 16);
        var region = draw(kept);
        for (int frame = 0; frame < 1000; frame++) {
            assertSame(region, draw(kept));
            cache.endFrame();
        }
        assertEquals(1, texturesCreated);
        assertEquals(1, packed);
        assertEquals(List.of(), deleted);
    }

    @Test
    void idleDedicatedTextureIsDeletedAndReuploadedWithoutAffectingTheAtlas() {
        SceneImage dropped = image(320, 224);
        SceneImage kept = image(8, 8);
        var first = draw(dropped);
        for (int frame = 0; frame < SceneTextureCache.IDLE_FRAMES; frame++) {
            draw(kept);
            cache.endFrame();
        }
        assertEquals(List.of(), deleted, "still inside the idle window");
        draw(kept);
        cache.endFrame();
        assertEquals(List.of(first.texture()), deleted);
        assertEquals(1, cache.size(), "the dropped image is forgotten, so it can be collected");
        assertNotEquals(first.texture(), draw(dropped).texture());
        assertEquals(3, texturesCreated);
    }

    @Test
    void idleAtlasSlotIsReusedAndThePageExpiresOnlyAfterItsLastUser() {
        SceneImage dropped = image(16, 16);
        SceneImage kept = image(16, 16);
        var first = draw(dropped);
        var other = draw(kept);
        assertEquals(first.texture(), other.texture());
        assertNotEquals(first, other);
        for (int frame = 0; frame <= SceneTextureCache.IDLE_FRAMES; frame++) {
            draw(kept);
            cache.endFrame();
        }
        assertEquals(1, cache.size());
        assertEquals(first, draw(image(16, 16)), "an expired picture returns its slot to the shelf");
        assertSame(other, draw(kept));
        assertEquals(3, packed);
        for (int frame = 0; frame <= SceneTextureCache.IDLE_FRAMES; frame++) {
            assertEquals(first.texture(), draw(null).texture(), "fills still use the page");
            cache.endFrame();
        }
        assertEquals(0, cache.size());
        assertTrue(deleted.isEmpty());
        for (int frame = 0; frame < SceneTextureCache.IDLE_FRAMES; frame++) cache.endFrame();
        assertEquals(List.of(first.texture()), deleted);
        assertNotEquals(first.texture(), draw(dropped).texture());
    }

    @Test
    void fillsUseOneTexelUntilTheFirstPageIsNeeded() {
        var fill = draw(null);
        assertEquals(1, fill.textureWidth());
        assertEquals(1, fill.textureHeight());
        cache.endFrame();
        var page = draw(image(8, 8));
        assertEquals(SceneTextureCache.ATLAS_SIZE, page.textureWidth());
        assertEquals(List.of(fill.texture()), deleted);
        assertEquals(page.texture(), draw(null).texture());
        cache.releaseAll();
        assertEquals(List.of(fill.texture(), page.texture()), deleted);
    }

    @Test
    void fullAtlasFallsBackAndReleaseDeletesEachTextureExactlyOnce() {
        int page = draw(image(256, 256)).texture();
        SceneImage overflow = null;
        for (int i = 0; i < 20; i++) {
            SceneImage tile = image(256, 256);
            if (draw(tile).texture() != page) {
                overflow = tile;
                break;
            }
        }
        assertTrue(packed > 1, "multiple large tiles fit together");
        assertNotNull(overflow, "one page is a hard limit");
        var dedicated = draw(overflow);
        assertEquals(256, dedicated.textureWidth());
        int streaming = draw(SceneImage.streaming(1, 1)).texture();
        assertEquals(3, texturesCreated);
        cache.releaseAll();
        cache.releaseAll();
        assertEquals(List.of(page, dedicated.texture(), streaming), deleted.stream().sorted().toList());
        assertEquals(0, cache.size());
        var reopened = draw(overflow);
        assertEquals(draw(null).texture(), reopened.texture(), "the new scene starts with an empty page");
        assertNotEquals(page, reopened.texture());
    }

    @Test
    void fractionalDrawPromotesOnceAndReturnsTheAtlasSlot() {
        var image = image(3, 2);
        var original = draw(image);
        cache.endFrame();
        cache.prepare(List.of(new SceneDrawOp(image, 0, 0, 3, 2, 0, 0, 4.5f, 3, -1, 0, null)), true);
        var dedicated = cache.region(image);
        assertNotEquals(original.texture(), dedicated.texture());
        assertEquals(original, draw(image(3, 2)), "The vacated slot should be reusable");
        cache.endFrame();
        assertSame(dedicated, draw(image), "Alternating scales must not upload every frame");
        assertEquals(2, texturesCreated);
    }

    @Test
    void aStreamingImageRefreshesItsOneTextureOnlyAfterAnUpdate() {
        SceneImage frame = SceneImage.streaming(2, 1);
        var region = draw(frame);
        draw(frame);
        assertEquals(List.of(), reuploaded);
        frame.update(new int[] {0xFF00FF00, 0xFFFF0000});
        assertSame(region, draw(frame));
        assertSame(region, draw(frame));
        assertEquals(List.of(region.texture()), reuploaded);
        assertEquals(1, texturesCreated);
        assertEquals(0, packed);
        int[] copy = frame.pixels();
        copy[1] = 0;
        assertEquals(0xFFFF0000, frame.pixel(1, 0));
    }

    @Test
    void ordinaryImagesRejectUpdates() {
        SceneImage still = image(1, 1);
        assertThrows(IllegalStateException.class, () -> still.update(new int[] {0}));
        assertThrows(IllegalArgumentException.class, () -> SceneImage.streaming(2, 2).update(new int[] {0}));
    }
}
