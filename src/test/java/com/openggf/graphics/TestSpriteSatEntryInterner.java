package com.openggf.graphics;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** The renderer's SAT envelope cache must be invisible except for allocation. */
class TestSpriteSatEntryInterner {
    private static final SpritePresentation.Subject WORLD = SpritePresentation.Subject.WORLD;

    private static SpriteSatEntry submit(SpriteSatEntry.Interner interner, int x, SpritePresentation.Subject subject,
                                         boolean ghost, float alpha) {
        return interner.intern(2, x, 40, 2, 3, 0x120, 0x120, 1, true, false, false, true,
                SpriteMaskReplayRole.NORMAL, 0, 2, 1, 2, "OBJECT", SpriteSatEntry.UNCLIPPED_TOP,
                SpriteSatEntry.UNCLIPPED_BOTTOM, subject, 0xF, SpriteSatEntry.PixelOperation.NORMAL,
                ghost, alpha, true, null);
    }

    @Test
    void unchangedSubmissionReusesAnEqualEnvelope() {
        var interner = new SpriteSatEntry.Interner();
        interner.nextGeneration();
        SpriteSatEntry first = submit(interner, 16, WORLD, false, 0f);
        var fresh = new SpriteSatEntry(2, new SpritePiece(16, 40, 2, 3, 0x120, 0x120, 1, true, false, false, true,
                SpriteMaskReplayRole.NORMAL, 0, 2, 1, 2, "OBJECT"), SpriteSatEntry.UNCLIPPED_TOP,
                SpriteSatEntry.UNCLIPPED_BOTTOM, WORLD, null, 0xF, SpriteSatEntry.PixelOperation.NORMAL, null, null);
        assertEquals(fresh, first);
        interner.nextGeneration();
        assertSame(first, submit(interner, 16, WORLD, false, 0f));
        assertNotSame(first, submit(interner, 17, WORLD, false, 0f));
    }

    @Test
    void subjectIdentityAndGhostStyleAreNeverConflated() {
        var interner = new SpriteSatEntry.Interner();
        var twin = new SpritePresentation.Subject(WORLD.id(), WORLD.part(), WORLD.suppressed(),
                WORLD.headScalePercent(), WORLD.head(), WORLD.body(), WORLD.paletteReplay());
        assertEquals(WORLD, twin);
        SpriteSatEntry world = submit(interner, 16, WORLD, false, 0f);
        SpriteSatEntry twinEntry = submit(interner, 16, twin, false, 0f);
        assertNotSame(world, twinEntry);
        assertSame(twin, twinEntry.presentationSubject());
        SpriteSatEntry half = submit(interner, 16, WORLD, true, 0.5f);
        assertEquals(new SpriteSatEntry.Ghost(0.5f, true), half.ghost());
        assertNotSame(half, submit(interner, 16, WORLD, true, 0.25f));
        assertSame(half, submit(interner, 16, WORLD, true, 0.5f));
        assertNull(world.ghost());
    }

    @Test
    void unusedEnvelopesExpireAndTheTableStaysBounded() {
        var interner = new SpriteSatEntry.Interner();
        interner.nextGeneration();
        SpriteSatEntry stale = submit(interner, 16, WORLD, false, 0f);
        for (int generation = 0; generation < 64; generation++) interner.nextGeneration();
        assertNotSame(stale, submit(interner, 16, WORLD, false, 0f), "a retired envelope is dropped");
        for (int i = 0; i < 40_000; i++) {
            if (i % 500 == 0) interner.nextGeneration();
            assertEquals(i, submit(interner, i, WORLD, false, 0f).piece().x());
        }
        SpriteSatEntry recent = submit(interner, 39_999, WORLD, false, 0f);
        assertSame(recent, submit(interner, 39_999, WORLD, false, 0f));
    }

    @Test
    void groupedGeometryReusesItsEnvelopeOnlyForTheSameFrozenFragments() {
        var interner = new SpriteSatEntry.Interner();
        var geometry = SpriteSatEntry.of(16, 136, 4, 2, 0, 0, false, false, true, true);
        List<SpriteSatEntry> fragments = List.of(SpriteSatEntry.of(16, 136, 1, 1, 0x40, 0, false, false, true, true));
        SpriteSatEntry grouped = interner.withReplayFragments(geometry, fragments);
        assertEquals(geometry.withReplayFragments(fragments), grouped);
        assertSame(grouped, interner.withReplayFragments(
                SpriteSatEntry.of(16, 136, 4, 2, 0, 0, false, false, true, true), fragments));
        assertNotSame(grouped, interner.withReplayFragments(geometry, List.copyOf(new java.util.ArrayList<>(fragments))));
        assertNotSame(grouped, interner.withReplayFragments(geometry.withGhost(new SpriteSatEntry.Ghost(1f, false)),
                fragments));
        assertNull(submit(interner, 16, WORLD, false, 0f).replayFragments(),
                "plain submissions never resolve to a grouped envelope");
    }
}
