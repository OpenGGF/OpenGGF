package com.openggf.level;

import com.openggf.graphics.PatternAtlas;
import com.openggf.graphics.PatternAtlasRange;
import com.openggf.level.render.SpriteDplcFrame;
import com.openggf.level.render.SpriteMappingFrame;
import com.openggf.level.render.TileLoadRequest;
import com.openggf.sprites.art.SpriteArtSet;
import com.openggf.sprites.render.ShieldPatternBanks;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.function.IntUnaryOperator;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Team art admission refuses a team before any renderer claims a bank, and reports the
 * longest leading part of the team that every launch limit admits.
 */
class TestTeamArtAdmission {
    private static final IntUnaryOperator NO_SHIELDS = members -> 0;

    @Test
    void shieldOwnerBanksAdmitATeamExactlyAtCapacityAndRefuseOneMore() {
        int capacity = ShieldPatternBanks.OWNER_BANK_CAPACITY;
        assertEquals(113, capacity, "0x1000 reserved IDs hold 113 owner banks of 36 tiles");
        // A constructed demand where every sidekick's insta-shield needs a private bank (real
        // teams give one only to the first sidekick); the human main shares the native bank.
        IntUnaryOperator nativeMain = leading -> ShieldPatternBanks.ownerBanksRequired(leading, 0, false, null);
        assertDoesNotThrow(() -> new TeamArtBudget(null).admit(null, capacity, nativeMain));
        var rejected = assertThrows(TeamArtCapacityRejection.class,
                () -> new TeamArtBudget(null).admit(null, capacity + 1, nativeMain));
        assertTrue(rejected.getMessage().contains("requires 114 shield owner banks, with 113 available"),
                rejected.getMessage());
        assertEquals(capacity, rejected.fittingSidekicks());

        // Donation keeps the native bank for donated body art, so the main needs a bank too.
        IntUnaryOperator donated = leading -> ShieldPatternBanks.ownerBanksRequired(leading, 0, true, null);
        assertDoesNotThrow(() -> new TeamArtBudget(null).admit(null, capacity - 1, donated));
        var donatedRejection = assertThrows(TeamArtCapacityRejection.class,
                () -> new TeamArtBudget(null).admit(null, 383, donated));
        assertEquals(capacity - 1, donatedRejection.fittingSidekicks());
    }

    @Test
    void onlyInstaShieldSidekicksAndABanklessMainNeedOwnerBanks() {
        assertEquals(4, ShieldPatternBanks.ownerBanksRequired(4, 0, false, null));
        assertEquals(5, ShieldPatternBanks.ownerBanksRequired(4, 0, true, null));
        assertEquals(0, ShieldPatternBanks.ownerBanksRequired(0, 0, false, null));
        assertEquals(1, ShieldPatternBanks.ownerBanksRequired(0, 0, true, null));
    }

    @Test
    void shareableFollowersShareTheInstaShieldOnlyWhenThatTakesFewerOwnerBanks() {
        // One tile plus the pool's blank run fit one owner bank.
        SpriteArtSet insta = art(1, 0);
        assertEquals(4, ShieldPatternBanks.ownerBanksRequired(0, 4, false, null),
                "without its art, every shareable follower keeps a bank");
        assertEquals(3, ShieldPatternBanks.ownerBanksRequired(1, 1, true, insta),
                "one follower: its own bank costs no more than shared tiles");
        assertFalse(ShieldPatternBanks.sharesInstaShield(insta, 1));
        assertTrue(ShieldPatternBanks.sharesInstaShield(insta, 2));
        assertEquals(3, ShieldPatternBanks.ownerBanksRequired(1, 2, true, insta));
        IntUnaryOperator followers = leading -> ShieldPatternBanks.ownerBanksRequired(
                Math.min(leading, 1), Math.max(0, leading - 1), false, insta);
        assertEquals(2, followers.applyAsInt(2));
        assertEquals(2, followers.applyAsInt(400));
        assertDoesNotThrow(() -> new TeamArtBudget(null).admit(null, 4000, followers));
    }

    @Test
    void patternIdLimitCarriesTheLongestFittingPrefix() {
        int each = PatternAtlasRange.SIDEKICK_BANKS.size() / 4 + 1;
        var rejected = assertThrows(TeamArtCapacityRejection.class,
                () -> budgetWithSidekickBanks(null, 6, each).admit(null, 6, NO_SHIELDS));
        assertTrue(rejected.getMessage().contains("virtual pattern IDs"), rejected.getMessage());
        assertEquals(3, rejected.fittingSidekicks());
        assertDoesNotThrow(() -> budgetWithSidekickBanks(null, 3, each).admit(null, 3, NO_SHIELDS));
    }

    @ParameterizedTest
    @ValueSource(ints = {4, 5, 9})
    void atlasLimitCarriesTheLongestFittingPrefix(int sidekicks) {
        // Two pages of four physical slots, one taken by scene art: three slots remain.
        var rejected = assertThrows(TeamArtCapacityRejection.class,
                () -> budgetWithSidekickBanks(atlas(), sidekicks, 1).admit(null, sidekicks, NO_SHIELDS));
        assertTrue(rejected.getMessage().contains("additional atlas slots, with 3 available"),
                rejected.getMessage());
        assertEquals(3, rejected.fittingSidekicks());
        assertDoesNotThrow(() -> budgetWithSidekickBanks(atlas(), 3, 1).admit(null, 3, NO_SHIELDS));
    }

    @Test
    void aFixedBankCountsOnlyForPrefixesThatIncludeItsOwner() {
        // Sidekick 3 owns a two-tile fixed bank still missing from the atlas (the team's first tail, say).
        TeamArtBudget budget = budgetWithSidekickBanks(atlas(), 3, 1);
        budget.member(3);
        budget.includeFixed(art(2, 5));
        // The whole team needs 3 + 2 of 3 slots. Without sidekick 3 its fixed bank goes too,
        // so two sidekicks fit; charged to the main, the same bank would leave room for one.
        var rejected = assertThrows(TeamArtCapacityRejection.class, () -> budget.admit(null, 3, NO_SHIELDS));
        assertEquals(2, rejected.fittingSidekicks());
    }

    @Test
    void mainCharacterThatAloneDoesNotFitReportsNoPrefix() {
        TeamArtBudget budget = new TeamArtBudget(null);
        budget.reserve(art(PatternAtlasRange.SIDEKICK_BANKS.size() + 1, 0));
        var rejected = assertThrows(TeamArtCapacityRejection.class, () -> budget.admit(null, 2, NO_SHIELDS));
        assertEquals(-1, rejected.fittingSidekicks());
    }

    @Test
    void theFirstExceededLimitAmongEveryCheckDecidesTheCount() {
        // Patterns admit three sidekicks, shields only two: two fit.
        int each = PatternAtlasRange.SIDEKICK_BANKS.size() / 4 + 1;
        IntUnaryOperator shields = leading -> leading > 2 ? ShieldPatternBanks.OWNER_BANK_CAPACITY + 1 : 0;
        var rejected = assertThrows(TeamArtCapacityRejection.class,
                () -> budgetWithSidekickBanks(null, 6, each).admit(null, 6, shields));
        assertEquals(2, rejected.fittingSidekicks());
    }

    private static TeamArtBudget budgetWithSidekickBanks(PatternAtlas atlas, int sidekicks, int bankSize) {
        TeamArtBudget budget = new TeamArtBudget(atlas);
        budget.includeFixed(art(1, 0));
        for (int i = 1; i <= sidekicks; i++) {
            budget.member(i);
            budget.reserve(art(bankSize, 0));
        }
        return budget;
    }

    private static PatternAtlas atlas() {
        var atlas = new PatternAtlas(16, 8);
        atlas.cachePatternHeadless(new Pattern(), 0);
        return atlas;
    }

    private static SpriteArtSet art(int bankSize, int basePatternIndex) {
        return new SpriteArtSet(new Pattern[]{new Pattern()},
                java.util.List.of(new SpriteMappingFrame(java.util.List.of())),
                java.util.List.of(new SpriteDplcFrame(java.util.List.of(new TileLoadRequest(0, 1, 0)))),
                0, basePatternIndex, 1, bankSize, null, null);
    }
}
