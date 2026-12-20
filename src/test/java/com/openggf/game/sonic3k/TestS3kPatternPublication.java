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

    private static Sonic3kLevel level() {
        return Sonic3kLevel.inMemoryBuilder(Sonic3kZoneIds.ZONE_SSZ, new byte[16 * 32],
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
