package com.openggf.level;

import com.openggf.graphics.PatternAtlas;
import com.openggf.graphics.PatternAtlasRange;
import com.openggf.graphics.PresentationGraphicsAccess;
import com.openggf.sprites.art.SpriteArtSet;
import com.openggf.sprites.render.ShieldPatternBanks;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.IntUnaryOperator;

/**
 * Plans roster bank IDs before any of their renderers claim atlas slots. Each reservation
 * and fixed bank is attributed to a team member (0 is the main character, i is sidekick i),
 * so a refused team also reports the longest leading part of it that every limit admits.
 */
final class TeamArtBudget {
    private final PatternAtlas atlas;
    /** Fixed pattern ID still missing from the atlas, mapped to the first member that needs it. */
    private final Map<Integer, Integer> missingFixedPatterns = new HashMap<>();
    /** Pattern IDs reserved for each member, in team order. */
    private final List<Long> memberReserved = new ArrayList<>();
    private int member;
    private long reserved;

    TeamArtBudget(PatternAtlas atlas) {
        this.atlas = atlas;
    }

    /** Attributes the reservations and fixed banks that follow to {@code index}. */
    void member(int index) {
        member = index;
    }

    /**
     * Returns the bank base. A reservation past the range only records demand: admission
     * refuses that team before any renderer can use the base.
     */
    int reserve(SpriteArtSet art) {
        return reserve(art.bankSize());
    }

    /** Reserves {@code count} consecutive IDs for the current member. */
    int reserve(int count) {
        int base = reserveUncharged(count);
        charge(member, count);
        return base;
    }

    /**
     * Reserves {@code count} consecutive IDs that no member is charged for here: shared
     * follower tiles, whose cost {@link #charge} spreads over the members sharing them.
     */
    int reserveUncharged(int count) {
        int base = (int) Math.min(Integer.MAX_VALUE, PatternAtlasRange.SIDEKICK_BANKS.base() + reserved);
        reserved += count;
        return base;
    }

    /** Attributes {@code count} pattern IDs of demand to the current member. */
    void charge(int count) {
        charge(member, count);
    }

    /** Attributes {@code count} pattern IDs of demand to {@code index}. */
    void charge(int index, int count) {
        while (memberReserved.size() <= index) memberReserved.add(0L);
        memberReserved.set(index, memberReserved.get(index) + count);
    }

    void includeFixed(SpriteArtSet art) {
        includeFixed(art.basePatternIndex(), art.bankSize(), member);
    }

    private void includeFixed(int base, int count, int owner) {
        if (atlas == null) return;
        for (int i = 0; i < count; i++) {
            int id = base + i;
            if (atlas.getEntry(id) == null) missingFixedPatterns.merge(id, owner, Math::min);
        }
    }

    int reserved() {
        return (int) reserved;
    }

    /**
     * Admits the whole team or throws a rejection carrying the largest number of leading
     * sidekicks that fits every limit. Each limit's demand only grows with the team, so the
     * prefixes that fit are exactly those up to that count; it is found by re-checking them.
     *
     * @param sidekicks        team sidekicks, whether or not their art reserved a bank
     * @param shieldOwnerBanks shield owner banks that the main player with the given number of
     *                         leading sidekicks could need; must not decrease as that grows
     */
    void admit(Level level, int sidekicks, IntUnaryOperator shieldOwnerBanks) {
        includeLevelPatterns(level);
        int available = atlas == null ? 0 : PresentationGraphicsAccess.availablePatternSlots(atlas);
        String refusal = refusal(sidekicks, shieldOwnerBanks, available);
        if (refusal == null) return;
        int low = -1, high = sidekicks;
        while (high - low > 1) {
            int middle = (low + high) >>> 1;
            if (refusal(middle, shieldOwnerBanks, available) == null) low = middle;
            else high = middle;
        }
        throw new TeamArtCapacityRejection(refusal, low);
    }

    private void includeLevelPatterns(Level level) {
        if (atlas == null || level == null) return;
        // Some native entry sequences publish terrain and rings after playable art.
        // Count any of their initial patterns that have yet to claim a slot.
        int patternCount = level.getPatternCount();
        for (int id = 0; id < patternCount; id++) {
            if (atlas.getEntry(id) == null && level.getPattern(id) != null) {
                missingFixedPatterns.merge(id, 0, Math::min);
            }
        }
        var rings = level.getRingSpriteSheet();
        if (rings != null && rings.getPatterns() != null) {
            includeFixed(patternCount, rings.getPatterns().length, 0);
        }
    }

    /** Why the main character with the first {@code sidekicks} cannot launch, or null when it can. */
    private String refusal(int sidekicks, IntUnaryOperator shieldOwnerBanks, int available) {
        long patterns = 0;
        for (int i = 0; i <= sidekicks && i < memberReserved.size(); i++) patterns += memberReserved.get(i);
        int range = PatternAtlasRange.SIDEKICK_BANKS.size();
        if (patterns > range) {
            return "requires at least " + patterns + " virtual pattern IDs, with " + range + " available";
        }
        int banks = shieldOwnerBanks.applyAsInt(sidekicks);
        if (banks > ShieldPatternBanks.OWNER_BANK_CAPACITY) {
            return "requires " + banks + " shield owner banks, with "
                    + ShieldPatternBanks.OWNER_BANK_CAPACITY + " available";
        }
        if (atlas == null) return null;
        int required = 0;
        for (int owner : missingFixedPatterns.values()) if (owner <= sidekicks) required++;
        int base = PatternAtlasRange.SIDEKICK_BANKS.base();
        // Shared tiles' charges are an upper bound on the IDs actually reserved.
        for (int id = base; id < base + Math.min(patterns, reserved); id++) {
            Integer owner = missingFixedPatterns.get(id);
            if (atlas.getEntry(id) == null && (owner == null || owner > sidekicks)) required++;
        }
        return required > available
                ? "requires " + required + " additional atlas slots, with " + available + " available"
                : null;
    }
}
