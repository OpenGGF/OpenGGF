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

        // 6 first: its two-tile piece reads slots 3-4, which no DPLC has written yet (blank).
        // 1: an empty DPLC on the first draw after invalidation loads frame 0's DPLC.
        // 2 then 3: destination-offset requests, then an empty DPLC keeping them.
        // 6 again: slots 3-4 still hold what frame 2 left there.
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
        int withBlankRun = 8 + SharedPlayableArt.BLANK_RUN;
        assertEquals(8, SharedPlayableArt.cost(art()));
        assertEquals(withBlankRun, pool.place(art()), "the pool's first art also reserves its blank run");
        assertEquals(0, pool.place(art()), "an equal art set loaded again is already resident");
        SpriteArtSet otherForm = art();
        otherForm = new SpriteArtSet(otherForm.artTiles(), otherForm.mappingFrames(),
                otherForm.dplcFrames().reversed(), 0, PRIVATE_BASE, 1, 6, null, null);
        assertEquals(0, pool.place(otherForm), "another table over the same tiles shares them");
        assertEquals(List.of(withBlankRun), reservations);
        assertEquals(withBlankRun, pool.residentPatterns());
        pool.seal();
        assertThrows(IllegalStateException.class, () -> pool.place(otherArt(1)),
                "an admitted pool reserves nothing more");
        assertEquals(0, pool.place(art()), "placed art stays reachable after admission");
    }

    @Test
    void sharingIsChosenPerTileSetOnlyWhenCheaperThanThePrivateBanks() {
        SpriteArtSet art = art();
        // 8 tiles + 16 blank = 24 shared IDs against 6-tile private banks: 5 followers, not 4.
        assertArrayEquals(new boolean[]{false, false, false, false},
                SharedPlayableArt.cheaperShared(java.util.Collections.nCopies(4, art)));
        assertArrayEquals(new boolean[]{true, true, true, true, true},
                SharedPlayableArt.cheaperShared(java.util.Collections.nCopies(5, art)));
        // Equal tiles from another art set count as one group; members that may not share
        // (null) and art that needs composite runs never share.
        SpriteArtSet copy = new SpriteArtSet(otherArt(0).artTiles(), art.mappingFrames(), art.dplcFrames(),
                0, PRIVATE_BASE, 1, 6, null, null);
        assertNotSame(art.artTiles(), copy.artTiles());
        SpriteArtSet composite = compositeArt();
        assertFalse(SharedPlayableArt.drawsWithoutComposites(composite));
        assertArrayEquals(new boolean[]{false, true, true, true, false, true, true, false},
                SharedPlayableArt.cheaperShared(java.util.Arrays.asList(
                        null, art, copy, art, composite, copy, art, otherArt(5))));
    }

    @Test
    void aSharedGroupIsChargedInTeamOrderAndAFixedNativeBankNeverShares() {
        SpriteArtSet art = art();
        // The first member costs nothing privately (the fixed native bank, e.g. the first
        // tail user): it never shares, and the four others' 24 IDs do not beat the 24 shared.
        var fixedFirst = SharedPlayableArt.plan(java.util.Collections.nCopies(5, art), new int[]{0, 6, 6, 6, 6});
        assertArrayEquals(new boolean[5], fixedFirst.shares());
        // Five banked members share; the 24 shared IDs are charged up to each one's bank in
        // order, so any leading part is charged what its own plan would cost.
        var banked = SharedPlayableArt.plan(java.util.Collections.nCopies(6, art), new int[]{0, 6, 6, 6, 6, 6});
        assertArrayEquals(new boolean[]{false, true, true, true, true, true}, banked.shares());
        assertArrayEquals(new int[]{0, 6, 6, 6, 6, 0}, banked.charges());
    }

    @Test
    void artWhosePiecesReadOtherwiseUnprovableSlotsIsNeverShared() {
        assertTrue(SharedPlayableArt.drawsWithoutComposites(art()));
        // Frame 6 loads one tile into slot 0 and its two-tile piece also reads slot 1.
        assertFalse(SharedPlayableArt.drawsWithoutComposites(compositeArt()));
        // A piece its frame does not write, which another DPLC writes only in part.
        SpriteArtSet art = art();
        List<SpriteDplcFrame> dplcs = new ArrayList<>(art.dplcFrames());
        dplcs.set(5, new SpriteDplcFrame(List.of(new TileLoadRequest(6, 1, 4))));
        assertFalse(SharedPlayableArt.drawsWithoutComposites(new SpriteArtSet(art.artTiles(), art.mappingFrames(),
                dplcs, 0, PRIVATE_BASE, 1, 6, null, null)));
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
        verify(graphics, times(8 + SharedPlayableArt.BLANK_RUN)).cachePatternTexture(any(), anyInt());
        for (int id = SHARED_BASE + 0x100; id < SHARED_BASE + 0x108 + SharedPlayableArt.BLANK_RUN; id++) {
            verify(graphics).cachePatternTexture(any(), eq(id));
        }
        // Frame 6 reads slots 3-4 that frame 2 never wrote here: the pool's blank run, no new IDs.
        for (var follower : followers) follower.drawNativeTiles(6, 0, 0, (p, h, v, c, x, y) -> { });
        assertEquals(List.of(8 + SharedPlayableArt.BLANK_RUN), reservations);
        verify(graphics, times(8 + SharedPlayableArt.BLANK_RUN)).cachePatternTexture(any(), anyInt());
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
        // Frame 3 keeps the restored frame 2 tiles; 6 reads slots 3-4 that frame 2 left.
        assertEquals(drawn(privateRenderer, 3), drawn(follower, 3));
        assertEquals(drawn(privateRenderer, 6), drawn(follower, 6));
        assertEquals(drawn(privateRenderer, 2), drawn(follower, 2));
        assertThrows(IllegalArgumentException.class, () -> PlayerResidentBanks.claim(follower),
                "a shared follower has no private bank a native owner could claim");
    }

    @Test
    void aDerivedArtSetOfAFollowerIsSharedFromTheSamePoolOnlyWhenItsTilesAreResident() {
        List<Integer> reservations = new ArrayList<>();
        var pool = new SharedPlayableArt(count -> { reservations.add(count); return SHARED_BASE; });
        pool.place(art());
        pool.seal();
        var follower = pool.renderer(art(), new GraphicsManager());
        var powered = SharedPlayableArt.derive(follower, art());
        assertTrue(SharedPlayableArt.isShared(powered));
        assertTrue(SharedPlayableArt.samePool(follower, powered));
        assertNotSame(follower, powered);
        assertEquals(List.of(8 + SharedPlayableArt.BLANK_RUN), reservations, "the same tiles are already resident");
        assertNull(SharedPlayableArt.derive(follower, otherArt(1)), "other tiles take a private bank instead");
        assertNull(SharedPlayableArt.derive(follower, compositeArt()), "so does art needing composite runs");
        assertFalse(SharedPlayableArt.samePool(follower, new SharedPlayableArt(allocator()).renderer(art(),
                new GraphicsManager())));
        assertThrows(IllegalArgumentException.class,
                () -> SharedPlayableArt.derive(new PlayerSpriteRenderer(art(), new GraphicsManager()), art()));
    }

    @Test
    void headCompanionKeysRestartWithEachAdmittedPool() {
        var graphics = new GraphicsManager();
        for (int admission = 0; admission < 300; admission++) {
            var pool = new SharedPlayableArt(allocator());
            List<Integer> keys = new ArrayList<>();
            for (int follower = 0; follower < 3; follower++) {
                keys.add(pool.renderer(art(), graphics).sharedResident().nextHeadKey());
            }
            // Each renderer took the key before it: -1, -2, -3; the probes take -2, -4, -6.
            assertEquals(List.of(-2, -4, -6), keys, "admission " + admission);
        }
    }

    /** Consecutive reservations from {@link #SHARED_BASE}, as the sidekick range hands them out. */
    static java.util.function.IntUnaryOperator allocator() {
        int[] next = {SHARED_BASE};
        return count -> { int base = next[0]; next[0] += count; return base; };
    }

    static List<String> drawn(PlayerSpriteRenderer renderer, int frame) {
        return SharedArtTestAccess.drawn(renderer, frame);
    }

    private static Pattern tile(int seed) {
        var pattern = new Pattern();
        for (int y = 0; y < 8; y++) for (int x = 0; x < 8; x++) pattern.setPixel(x, y, (byte) ((seed + x + y) & 0xF));
        return pattern;
    }

    private static SpriteMappingPiece piece(int x, int width, int height, int tile, boolean hFlip) {
        return new SpriteMappingPiece(x, 0, width, height, tile, hFlip, false, 0, false);
    }

    /** {@link #art()}, with frame 6 loading one tile while its two-tile piece also reads slot 1. */
    private static SpriteArtSet compositeArt() {
        SpriteArtSet art = art();
        List<SpriteMappingFrame> mappings = new ArrayList<>(art.mappingFrames());
        mappings.set(6, new SpriteMappingFrame(List.of(piece(-8, 2, 1, 0, true))));
        List<SpriteDplcFrame> dplcs = new ArrayList<>(art.dplcFrames());
        dplcs.set(6, new SpriteDplcFrame(List.of(new TileLoadRequest(5, 1))));
        return new SpriteArtSet(art.artTiles(), mappings, dplcs, 0, PRIVATE_BASE, 1, 6, null, null);
    }

    /** {@link #art()}'s tables over other tile arrays: equal pixels for 0, different otherwise. */
    private static SpriteArtSet otherArt(int seed) {
        SpriteArtSet art = art();
        Pattern[] tiles = new Pattern[8];
        for (int i = 0; i < tiles.length; i++) tiles[i] = tile(i * 3 + 1 + seed);
        return new SpriteArtSet(tiles, art.mappingFrames(), art.dplcFrames(), 0, PRIVATE_BASE, 1, 6, null, null);
    }

    /**
     * Frame 0 loads two tiles; 1 and 3 are empty; 2 uses a destination offset that skips
     * slots 1-2; 4 repeats 0's request list; 5 loads two other tiles; 6 loads one tile into
     * slot 5 and its two-tile piece also reads slots 3-4, which keep what frame 2 loaded there
     * (or the blank run before it has).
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
                new SpriteMappingFrame(List.of(piece(-8, 1, 2, 3, true), piece(0, 1, 1, 5, false))));
        List<SpriteDplcFrame> dplcs = List.of(
                new SpriteDplcFrame(List.of(new TileLoadRequest(0, 2))),
                new SpriteDplcFrame(List.of()),
                new SpriteDplcFrame(List.of(new TileLoadRequest(4, 1), new TileLoadRequest(2, 2, 3))),
                new SpriteDplcFrame(List.of()),
                new SpriteDplcFrame(List.of(new TileLoadRequest(0, 2))),
                new SpriteDplcFrame(List.of(new TileLoadRequest(6, 2))),
                new SpriteDplcFrame(List.of(new TileLoadRequest(5, 1, 5))));
        return new SpriteArtSet(tiles, mappings, dplcs, 0, PRIVATE_BASE, 1, 6, null, null);
    }
}
