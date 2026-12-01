package com.openggf.level;

import com.openggf.graphics.PatternAtlas;
import com.openggf.graphics.PatternAtlasRange;
import com.openggf.graphics.PresentationGraphicsAccess;
import com.openggf.sprites.art.SpriteArtSet;

import java.util.HashSet;
import java.util.Set;

/** Plans roster bank IDs before any of their renderers claim atlas slots. */
final class TeamArtBudget {
    private final PatternAtlas atlas;
    private final Set<Integer> missingFixedPatterns = new HashSet<>();
    private int reserved;

    TeamArtBudget(PatternAtlas atlas) {
        this.atlas = atlas;
    }

    int reserve(SpriteArtSet art) {
        PatternAtlasRange range = PatternAtlasRange.SIDEKICK_BANKS;
        long end = (long) reserved + art.bankSize();
        if (end > range.size()) {
            throw new TeamArtCapacityRejection("requires at least " + end
                    + " virtual pattern IDs, with " + range.size() + " available");
        }
        int base = range.base() + reserved;
        reserved = (int) end;
        return base;
    }

    void includeFixed(SpriteArtSet art) {
        includeFixed(art.basePatternIndex(), art.bankSize());
    }

    private void includeFixed(int base, int count) {
        if (atlas == null) return;
        for (int i = 0; i < count; i++) {
            int id = base + i;
            if (atlas.getEntry(id) == null) missingFixedPatterns.add(id);
        }
    }

    int reserved() {
        return reserved;
    }

    void checkAtlas(Level level) {
        if (atlas == null) return;
        // Some native entry sequences publish terrain and rings after playable art.
        // Count any of their initial patterns that have yet to claim a slot.
        if (level != null) {
            int patternCount = level.getPatternCount();
            for (int id = 0; id < patternCount; id++) {
                if (atlas.getEntry(id) == null && level.getPattern(id) != null) {
                    missingFixedPatterns.add(id);
                }
            }
            var rings = level.getRingSpriteSheet();
            if (rings != null && rings.getPatterns() != null) {
                includeFixed(patternCount, rings.getPatterns().length);
            }
        }
        int base = PatternAtlasRange.SIDEKICK_BANKS.base();
        int required = missingFixedPatterns.size();
        for (int id = base; id < base + reserved; id++) {
            if (atlas.getEntry(id) == null && !missingFixedPatterns.contains(id)) required++;
        }
        int available = PresentationGraphicsAccess.availablePatternSlots(atlas);
        if (required > available) {
            throw new TeamArtCapacityRejection("requires " + required
                    + " additional atlas slots, with " + available + " available");
        }
    }
}
