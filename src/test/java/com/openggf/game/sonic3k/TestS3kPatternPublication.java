package com.openggf.game.sonic3k;

import com.openggf.data.RomByteReader;
import com.openggf.game.GameServices;
import com.openggf.game.sonic3k.constants.S3kZoneSet;
import com.openggf.game.sonic3k.constants.Sonic3kZoneIds;
import com.openggf.level.Chunk;
import com.openggf.level.LevelConstants;
import com.openggf.level.Palette;
import com.openggf.level.Pattern;
import com.openggf.level.animation.AniPlcScriptState;
import com.openggf.level.objects.ObjectServices;
import com.openggf.level.resources.KosinskiModuleQueue;
import com.openggf.level.rings.RingSpriteSheet;
import com.openggf.tests.rules.RequiresGameModule;
import com.openggf.tests.rules.SonicGame;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@RequiresGameModule(SonicGame.SONIC_3K)
class TestS3kPatternPublication {
    private static final int TILE = 2;
    private static final int ADDRESS = TILE * Pattern.PATTERN_SIZE_IN_ROM;

    @Test
    void sharedResidentPixelsAreReadOnceUntilEitherOwnerWritesOrRestores() {
        GameServices.graphics().initHeadless();
        var level = spy(level());
        var services = mock(ObjectServices.class);
        when(services.currentLevel()).thenReturn(level);
        var queue = new KosinskiModuleQueue();
        Sonic3kPlcLoader.bindRuntimePatternDmaTarget(queue, services);
        assertTrue(queue.applyImmediateDma(ADDRESS, tile(0x12)));
        var animator = animator(level);
        animator.tickScript(script(TILE, 0x34));

        var resident = queue.capture();
        var pending = animator.capture();
        assertArrayEquals(tile(0x12), resident.appliedWrites().getFirst().data());
        level.getPattern(TILE + 1).clear();
        clearInvocations(level);
        assertSame(resident.appliedWrites(), queue.capture().appliedWrites());
        var another = animator.capture();
        assertArrayEquals(pending.extra(), another.extra());
        verify(level, never()).getPattern(anyInt());

        // Snapshots may be held through multiple later writes. Neither the public
        // byte array nor the journal accessor may alias the private cached image.
        Arrays.fill(another.extra(), (byte) 0);
        Arrays.fill(resident.appliedWrites().getFirst().data(), (byte) 0);
        assertArrayEquals(pending.extra(), animator.capture().extra());
        assertArrayEquals(tile(0x12), queue.capture().appliedWrites().getFirst().data());

        animator.publishAniPlcAtVBlank();
        var published = animator.capture();
        assertArrayEquals(tile(0x34), queue.capture().appliedWrites().getFirst().data());
        var pattern = level.getPattern(TILE);
        pattern.setPixel(0, 0, (byte) 7);
        assertEquals(0x74, queue.capture().appliedWrites().getFirst().data()[0]);
        assertFalse(Arrays.equals(published.extra(), animator.capture().extra()));
        pattern.copyFrom(new Pattern());
        assertArrayEquals(tile(0), queue.capture().appliedWrites().getFirst().data());

        queue.restore(resident);
        assertEquals(resident, queue.capture());
        assertEquals(1, pattern.getPixel(0, 0));
        animator.restore(pending);
        assertArrayEquals(pending.extra(), animator.capture().extra());
        animator.publishAniPlcAtVBlank();
        assertArrayEquals(published.extra(), animator.capture().extra());
        assertArrayEquals(tile(0x34), queue.capture().appliedWrites().getFirst().data());
        pattern.clear();
        assertArrayEquals(tile(0), queue.capture().appliedWrites().getFirst().data());

        var replacement = level();
        replacement.getPattern(TILE).fromSegaFormat(tile(0x56));
        when(services.currentLevel()).thenReturn(replacement);
        assertArrayEquals(tile(0x56), queue.capture().appliedWrites().getFirst().data());
    }

    /**
     * Pixels change in place under a range of several blocks, one tile at a time.
     * Every capture must equal a full read of the tiles, and no earlier snapshot
     * may move when a later one is taken.
     */
    @Test
    void changedTilesAreReReadAloneAndNeverAlterAnEarlierSnapshot() {
        GameServices.graphics().initHeadless();
        int tiles = 40;
        var level = spy(level(tiles + 2 * TILE));
        var services = mock(ObjectServices.class);
        when(services.currentLevel()).thenReturn(level);
        var queue = new KosinskiModuleQueue();
        Sonic3kPlcLoader.bindRuntimePatternDmaTarget(queue, services);
        byte[] art = new byte[tiles * Pattern.PATTERN_SIZE_IN_ROM];
        for (int i = 0; i < art.length; i++) art[i] = (byte) (i * 31 + i / 32);
        assertTrue(queue.applyImmediateDma(ADDRESS, art));

        var held = new ArrayList<KosinskiModuleQueue.Snapshot>();
        var expected = new ArrayList<byte[]>();
        held.add(queue.capture());
        expected.add(art.clone());
        // First, last and block-edge tiles, then pairs that touch two blocks.
        int[][] writes = {{0}, {39}, {15}, {16}, {31}, {32}, {15, 16}, {0, 39}, {}, {7}};
        for (int[] written : writes) {
            for (int tile : written) {
                byte[] data = tile(0x11 + held.size());
                level.getPattern(TILE + tile).fromSegaFormat(data);
                System.arraycopy(data, 0, art, tile * data.length, data.length);
            }
            clearInvocations(level);
            var snapshot = queue.capture();
            verify(level, atMost(16 * written.length)).getPattern(anyInt());
            if (written.length == 0) assertSame(held.getLast().appliedWrites(), snapshot.appliedWrites());
            held.add(snapshot);
            expected.add(art.clone());
            for (int i = 0; i < held.size(); i++) {
                assertEquals(1, held.get(i).appliedWrites().size());
                assertArrayEquals(expected.get(i), held.get(i).appliedWrites().getFirst().data(), "snapshot " + i);
            }
        }

        // Rewind to each one, then let play change a tile again.
        for (int i = held.size() - 1; i >= 0; i--) {
            queue.restore(held.get(i));
            assertEquals(held.get(i), queue.capture());
            level.getPattern(TILE + 20).clear();
            byte[] after = expected.get(i).clone();
            Arrays.fill(after, 20 * 32, 21 * 32, (byte) 0);
            assertArrayEquals(after, queue.capture().appliedWrites().getFirst().data());
            assertArrayEquals(expected.get(i), held.get(i).appliedWrites().getFirst().data());
        }
    }

    /** The first range is read before the second one fails, so its change must still be published later. */
    @Test
    void aFailedCaptureIsReadAgainInFull() {
        GameServices.graphics().initHeadless();
        var level = spy(level(40));
        var services = mock(ObjectServices.class);
        when(services.currentLevel()).thenReturn(level);
        var queue = new KosinskiModuleQueue();
        Sonic3kPlcLoader.bindRuntimePatternDmaTarget(queue, services);
        assertTrue(queue.applyImmediateDma(0, new byte[20 * 32]));
        assertTrue(queue.applyImmediateDma(30 * 32, new byte[32]));
        queue.capture();
        level.getPattern(1).fromSegaFormat(tile(0x21));
        level.getPattern(30).fromSegaFormat(tile(0x43));
        var failure = new IllegalStateException("declared read failure");
        doThrow(failure).when(level).getPattern(30);
        assertSame(failure, assertThrows(IllegalStateException.class, queue::capture));
        doCallRealMethod().when(level).getPattern(30);
        byte[] expected = new byte[20 * 32];
        Arrays.fill(expected, 32, 64, (byte) 0x21);
        var writes = queue.capture().appliedWrites();
        assertArrayEquals(expected, writes.getFirst().data());
        assertArrayEquals(tile(0x43), writes.getLast().data());
    }

    /** Later writes can lengthen a captured range or add another one. */
    @Test
    void laterWritesReshapeTheCapturedRanges() {
        GameServices.graphics().initHeadless();
        var level = level(40);
        var services = mock(ObjectServices.class);
        when(services.currentLevel()).thenReturn(level);
        var queue = new KosinskiModuleQueue();
        Sonic3kPlcLoader.bindRuntimePatternDmaTarget(queue, services);
        assertTrue(queue.applyImmediateDma(ADDRESS, tile(0x12)));
        var first = queue.capture();
        assertTrue(queue.applyImmediateDma(ADDRESS + 32, tile(0x34)));
        var longer = queue.capture();
        assertTrue(queue.applyImmediateDma(ADDRESS + 128, tile(0x56)));
        var split = queue.capture();

        byte[] both = Arrays.copyOf(tile(0x12), 64);
        Arrays.fill(both, 32, 64, (byte) 0x34);
        assertEquals(List.of(write(ADDRESS, tile(0x12))), first.appliedWrites());
        assertEquals(List.of(write(ADDRESS, both)), longer.appliedWrites());
        assertEquals(List.of(write(ADDRESS, both), write(ADDRESS + 128, tile(0x56))), split.appliedWrites());
    }

    private static KosinskiModuleQueue.DmaWriteState write(int destination, byte[] data) {
        return new KosinskiModuleQueue.DmaWriteState(destination, data);
    }

    private static Sonic3kLevel level() {
        return level(16);
    }

    private static Sonic3kLevel level(int tiles) {
        return Sonic3kLevel.inMemoryBuilder(Sonic3kZoneIds.ZONE_SSZ, new byte[tiles * 32],
                        new byte[Chunk.CHUNK_SIZE_IN_ROM], new byte[LevelConstants.BLOCK_SIZE_IN_ROM])
                .layout(1, 1, new byte[1], null)
                .characterPalette(new Palette()).paletteClaims(List.of())
                .solidProfiles(new byte[16], new byte[16], new byte[1])
                .collisionIndices(new int[1], new int[1])
                .boundaries(0, 128, 0, 128).objectZoneSet(S3kZoneSet.SKL)
                .spawns(List.of(), List.of(), new RingSpriteSheet(new Pattern[0], List.of(), 1, 8, 0, 0))
                .build();
    }

    private static Sonic3kPatternAnimator animator(Sonic3kLevel level) {
        // Use an empty script table, then submit only the transfers under test.
        return new Sonic3kPatternAnimator(new RomByteReader(new byte[0]), level,
                Sonic3kZoneIds.ZONE_SSZ, 1, true);
    }

    private static AniPlcScriptState script(int destination, int pixels) {
        Pattern source = new Pattern();
        source.fromSegaFormat(tile(pixels));
        return new AniPlcScriptState((byte) 1, destination, new int[] {0}, null, 1, new Pattern[] {source});
    }

    private static byte[] tile(int pixels) {
        byte[] data = new byte[Pattern.PATTERN_SIZE_IN_ROM];
        Arrays.fill(data, (byte) pixels);
        return data;
    }
}
