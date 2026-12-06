package com.openggf.sprites.render;

import com.openggf.game.resources.DynamicArtLifecycleService;
import com.openggf.graphics.GraphicsManager;
import com.openggf.level.Pattern;
import com.openggf.level.render.SpriteDplcFrame;
import com.openggf.level.render.SpriteMappingFrame;
import com.openggf.level.render.SpriteMappingPiece;
import com.openggf.level.render.TileLoadRequest;
import com.openggf.sprites.art.SpriteArtSet;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/**
 * Followers after the first sidekick draw shared resident tiles instead of a private DPLC bank.
 * Every draw must show the tiles the private bank would show for the same frame sequence,
 * including empty DPLCs that keep the previous frame's tiles, destination offsets, frames that
 * read slots an earlier frame loaded, the first draw of an empty-DPLC frame and DPLC cache
 * invalidation.
 */
class TestSharedPlayableArt {
    private static final int PRIVATE_BASE = 0x38000;
    private static final int SHARED_BASE = 0x39000;

    @Test
    void followerDrawsTheSameTilesAsThePrivateDplcBankForEveryFrameOfASequence() {
        SpriteArtSet art = art();
        var graphics = new GraphicsManager();
        var privateRenderer = new PlayerSpriteRenderer(art, graphics);
        var follower = new SharedPlayableArt(allocator()).renderer(art, graphics);
        assertFalse(SharedPlayableArt.isShared(privateRenderer));
        assertTrue(SharedPlayableArt.isShared(follower));

        // 6 first: its piece reads slot 1, which no DPLC has written yet (a blank tile).
        // 1: an empty DPLC on the first draw after invalidation loads frame 0's DPLC.
        // 2 then 3: destination-offset requests, then an empty DPLC keeping them.
        // 6 again: slot 1 still holds what frame 0, 5 or 2 left there.
        int[] sequence = {6, -1, 1, 0, 1, 2, 3, 0, 6, 4, 5, 1, 6, -1, 3, 2, 1, 6, 3, -1, 1, 5, 5, 0, 2, 6};
        for (int step = 0; step < sequence.length; step++) {
            int frame = sequence[step];
            if (frame < 0) {
                privateRenderer.invalidateDplcCache();
                follower.invalidateDplcCache();
                continue;
            }
            assertEquals(drawn(privateRenderer, frame), drawn(follower, frame), "step " + step + ", frame " + frame);
        }
    }

    @Test
    void equalTileSetsAreResidentOnceWhateverTheirDplcs() {
        List<Integer> reservations = new ArrayList<>();
        var pool = new SharedPlayableArt(count -> { reservations.add(count); return SHARED_BASE; });
        assertEquals(8, SharedPlayableArt.cost(art()));
        assertEquals(8, pool.place(art()));
        assertEquals(0, pool.place(art()), "an equal art set loaded again is already resident");
        SpriteArtSet otherForm = art();
        otherForm = new SpriteArtSet(otherForm.artTiles(), otherForm.mappingFrames(),
                otherForm.dplcFrames().reversed(), 0, PRIVATE_BASE, 1, 6, null, null);
        assertEquals(0, pool.place(otherForm), "another table over the same tiles shares them");
        assertEquals(List.of(8), reservations);
        assertEquals(8, pool.residentPatterns());
    }

    @Test
    void residentTilesUploadOnceAndFollowerDrawsNeverRewriteThem() {
        var graphics = mock(GraphicsManager.class);
        when(graphics.isGlInitialized()).thenReturn(true);
        when(graphics.getPatternAtlas()).thenReturn(new com.openggf.graphics.PatternAtlas(16, 8));
        List<Integer> reservations = new ArrayList<>();
        var pool = new SharedPlayableArt(count -> { reservations.add(count); return SHARED_BASE + 0x100 * reservations.size(); });
        List<PlayerSpriteRenderer> followers = new ArrayList<>();
        for (int i = 0; i < 3; i++) followers.add(pool.renderer(art(), graphics));
        for (var follower : followers) {
            for (int frame : new int[]{0, 1, 2, 3, 5}) follower.drawNativeTiles(frame, 0, 0, (p, h, v, c, x, y) -> { });
        }
        verify(graphics, times(8)).cachePatternTexture(any(), anyInt());
        for (int id = SHARED_BASE + 0x100; id < SHARED_BASE + 0x108; id++) verify(graphics).cachePatternTexture(any(), eq(id));
        // Frame 6 reads one slot it loads and one an earlier frame left: one shared composite run.
        for (var follower : followers) follower.drawNativeTiles(6, 0, 0, (p, h, v, c, x, y) -> { });
        assertEquals(List.of(8, 2), reservations);
        verify(graphics, times(10)).cachePatternTexture(any(), anyInt());
        verify(graphics, never()).updatePatternTexture(any(), anyInt());
    }

    @Test
    void decidedRuntimeArtUpdatesSelectTheFrameBankOfTheirRequests() {
        SpriteArtSet art = art();
        var graphics = new GraphicsManager();
        var privateRenderer = new PlayerSpriteRenderer(art, graphics);
        var follower = new SharedPlayableArt(allocator()).renderer(art, graphics);
        for (var renderer : List.of(privateRenderer, follower)) {
            renderer.applyRuntimeArtUpdate(2, new DynamicArtLifecycleService.ArtUpdate(true, 1,
                    art.dplcFrames().get(2).requests()));
        }
        // Frame 3's DPLC is empty, so both draw the tiles the update loaded.
        assertEquals(drawn(privateRenderer, 3), drawn(follower, 3));
        assertEquals(drawn(privateRenderer, 2), drawn(follower, 2));
    }

    @Test
    void residentBankCaptureRoundTripsOnlyAFollowersSlotMap() {
        SpriteArtSet art = art();
        var graphics = new GraphicsManager();
        var privateRenderer = new PlayerSpriteRenderer(art, graphics);
        var follower = new SharedPlayableArt(allocator()).renderer(art, graphics);
        for (int frame : new int[]{0, 2}) {
            drawn(privateRenderer, frame);
            drawn(follower, frame);
        }
        var privateState = PlayerResidentBanks.capture(privateRenderer);
        var followerState = PlayerResidentBanks.capture(follower);
        assertEquals(0, followerState.tiles().length, "shared tiles are never snapshotted");
        assertEquals(2, followerState.lastFrame());
        assertArrayEquals(new int[]{4, 1, -1, 2, 3, -1}, followerState.sharedSlots());

        drawn(privateRenderer, 5);
        drawn(follower, 5);
        PlayerResidentBanks.restore(privateRenderer, privateState);
        PlayerResidentBanks.restore(follower, followerState);
        // Frame 3 keeps the restored frame 2 tiles; 6 reads slot 1 that frame 0 left.
        assertEquals(drawn(privateRenderer, 3), drawn(follower, 3));
        assertEquals(drawn(privateRenderer, 6), drawn(follower, 6));
        assertEquals(drawn(privateRenderer, 2), drawn(follower, 2));
        assertThrows(IllegalArgumentException.class, () -> PlayerResidentBanks.claim(follower),
                "a shared follower has no private bank a native owner could claim");
    }

    @Test
    void aDerivedArtSetOfAFollowerIsSharedFromTheSamePool() {
        List<Integer> reservations = new ArrayList<>();
        var pool = new SharedPlayableArt(count -> { reservations.add(count); return SHARED_BASE; });
        var follower = pool.renderer(art(), new GraphicsManager());
        var powered = SharedPlayableArt.derive(follower, art());
        assertTrue(SharedPlayableArt.isShared(powered));
        assertNotSame(follower, powered);
        assertEquals(List.of(8), reservations, "the same tiles are already resident");
        assertThrows(IllegalArgumentException.class,
                () -> SharedPlayableArt.derive(new PlayerSpriteRenderer(art(), new GraphicsManager()), art()));
    }

    /** Consecutive reservations from {@link #SHARED_BASE}, as the sidekick range hands them out. */
    static java.util.function.IntUnaryOperator allocator() {
        int[] next = {SHARED_BASE};
        return count -> { int base = next[0]; next[0] += count; return base; };
    }

    /** Tiles a renderer draws for a frame: position, flags and pixels, independent of bank IDs. */
    static List<String> drawn(PlayerSpriteRenderer renderer, int frame) {
        List<String> tiles = new ArrayList<>();
        renderer.drawNativeTiles(frame, 100, 100, (patternIndex, hFlip, vFlip, palette, x, y) -> {
            Pattern pattern = renderer.patternAt(patternIndex);
            tiles.add(x + "," + y + "," + hFlip + "," + vFlip + "," + palette + ":"
                    + (pattern == null ? "outside bank" : pixels(pattern)));
        });
        return tiles;
    }

    static String pixels(Pattern pattern) {
        byte[] pixels = new byte[Pattern.PATTERN_SIZE_IN_MEM];
        pattern.copyInto(pixels, 0);
        return java.util.HexFormat.of().formatHex(pixels);
    }

    private static Pattern tile(int seed) {
        var pattern = new Pattern();
        for (int y = 0; y < 8; y++) for (int x = 0; x < 8; x++) pattern.setPixel(x, y, (byte) ((seed + x + y) & 0xF));
        return pattern;
    }

    private static SpriteMappingPiece piece(int x, int width, int height, int tile, boolean hFlip) {
        return new SpriteMappingPiece(x, 0, width, height, tile, hFlip, false, 0, false);
    }

    /**
     * Frame 0 loads two tiles; 1 and 3 are empty; 2 uses a destination offset that skips
     * slots 1-2; 4 repeats 0's request list; 5 loads two other tiles; 6 loads one tile but its
     * two-tile piece also reads slot 1, which keeps what an earlier frame loaded.
     */
    static SpriteArtSet art() {
        Pattern[] tiles = new Pattern[8];
        for (int i = 0; i < tiles.length; i++) tiles[i] = tile(i * 3 + 1);
        List<SpriteMappingFrame> mappings = List.of(
                new SpriteMappingFrame(List.of(piece(-8, 2, 1, 0, false))),
                new SpriteMappingFrame(List.of(piece(0, 1, 1, 1, true))),
                new SpriteMappingFrame(List.of(piece(-8, 1, 1, 0, false), piece(0, 1, 2, 3, false))),
                new SpriteMappingFrame(List.of(piece(4, 1, 1, 0, true))),
                new SpriteMappingFrame(List.of(piece(-8, 2, 1, 0, true))),
                new SpriteMappingFrame(List.of(piece(-8, 2, 1, 0, false))),
                new SpriteMappingFrame(List.of(piece(-8, 2, 1, 0, true))));
        List<SpriteDplcFrame> dplcs = List.of(
                new SpriteDplcFrame(List.of(new TileLoadRequest(0, 2))),
                new SpriteDplcFrame(List.of()),
                new SpriteDplcFrame(List.of(new TileLoadRequest(4, 1), new TileLoadRequest(2, 2, 3))),
                new SpriteDplcFrame(List.of()),
                new SpriteDplcFrame(List.of(new TileLoadRequest(0, 2))),
                new SpriteDplcFrame(List.of(new TileLoadRequest(6, 2))),
                new SpriteDplcFrame(List.of(new TileLoadRequest(5, 1))));
        return new SpriteArtSet(tiles, mappings, dplcs, 0, PRIVATE_BASE, 1, 6, null, null);
    }
}
