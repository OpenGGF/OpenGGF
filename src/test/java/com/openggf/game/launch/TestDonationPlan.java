package com.openggf.game.launch;

import com.openggf.configuration.SonicConfigurationService;
import com.openggf.game.GameId;
import com.openggf.game.MasterTitleScreen.GameEntry;
import com.openggf.game.patch.GameplayLaunchRequest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static com.openggf.configuration.SonicConfiguration.*;
import static com.openggf.game.GameId.*;
import static org.junit.jupiter.api.Assertions.*;

class TestDonationPlan {
    @Test
    void slotOrderAndOverridesSurviveSavingSuspendingAndChangingOtherOptions(@TempDir Path home) {
        var team = List.of("tails", "knuckles", "sonic", "sonic");
        var raw = "s2,s3k,s1+sprites=s2+sound=s3k+charge=scd+shield=s3k,scd;speed=s2;steer=scd;save=s3k";
        var plan = DonationPlan.parse(S1, team, raw);
        assertEquals(raw, plan.encode());
        var game = GameEntry.SONIC_1;
        var profile = LaunchProfile.stockFor(game).withDonations(plan).withNext(LaunchProfile.Row.REWIND, game);
        var store = new LaunchProfileStore(SonicConfigurationService.createStandalone(home));
        store.save(game, profile);
        var config = SonicConfigurationService.createStandalone(home);
        var current = new LaunchProfileStore(config);
        assertEquals(profile, current.load(game));
        assertFalse(profile.teamChosenOnSaveScreen(game));
        new LaunchProfileApplier(config).apply(profile, game, current);
        assertEquals(new GameplayLaunchRequest("s1", "tails", List.of("knuckles", "sonic", "sonic")),
                GameplayLaunchRequest.fromConfig(config, "s1"));
        assertTrue(config.getBoolean(CROSS_GAME_FEATURES_ENABLED));
        assertEquals(raw, config.getString(CROSS_GAME_DONATIONS));
        var suspended = SuspendedSettings.suspend(config);
        current.save(game, LaunchProfile.stockFor(game));
        suspended.resume(config, game, true);
        assertEquals(raw, config.getString(CROSS_GAME_DONATIONS));
        assertEquals(LaunchProfile.stockFor(game), current.load(game));
        config.clearSessionOverrides();
        new LaunchProfileApplier(config).apply(current.load(game), game, current);
        assertFalse(config.getBoolean(CROSS_GAME_FEATURES_ENABLED));
        assertEquals("", config.getString(CROSS_GAME_DONATIONS));
    }

    @Test
    void malformedSourcesCannotSlideAcrossSlotsOrLendAForeignCharacterSheet() {
        for (String value : List.of("s1,s1", "s2", "s2,,s3k", "s2,s3k+sprites=s1", "s2,s3k+sound=standalone",
                "s2+shield=s3k,s3k", "s2,s3k+charge=scd", "s2,s3k;steer=s1;steer=scd", "s2,s3k;camera=s2", "s2,s3k;save=s2", "s2,s3k+unknown=s3k")) {
            assertThrows(IllegalArgumentException.class,
                    () -> DonationPlan.parse(S1, List.of("tails", "knuckles"), value), value);
        }
    }

    @Test
    void rejectInvalidSpecialMovesWithoutReassigningThemToAnotherSlot() {
        for (String value : List.of("s1+special=unknown,s2", "s1+special=drop_dash+special=original,s2",
                "s1,s2+special=drop_dash")) {
            assertThrows(IllegalArgumentException.class,
                    () -> DonationPlan.parse(S1, List.of("sonic", "tails"), value), value);
        }
    }

    @Test
    void aMissingCreatorLeaderDoesNotMoveTheOtherPlayersSources() {
        var plan = DonationPlan.parse(S1, List.of("sample:runner", "sonic", "tails"), "s1,scd,s2");
        var stock = LaunchProfile.stockFor(GameEntry.SONIC_1);
        var sanitized = stock.withDonations(plan).sanitizedFor(GameEntry.SONIC_1);
        assertEquals(List.of("sonic", "sonic", "tails"), sanitized.teamCodes());
        assertEquals("s1,scd,s2", sanitized.donations().encode());
    }

    @Test
    void presetExpansionKeepsTheHostsSharedRulesAndTracksEachCharacter() {
        for (GameEntry entry : GameEntry.values()) {
            var host = GameId.fromCode(entry.gameId);
            var stock = LaunchProfile.stockFor(entry);
            var original = DonationPlan.expand(host, stock);
            assertTrue(original.donors().isEmpty());
            assertEquals(stock.teamCodes(), original.teamCodes());
            assertEquals(original, DonationPlan.parse(host, stock.teamCodes(), original.encode()));
        }
        var preset = new LaunchProfile(false, "s3k", false, "global", "knuckles", "tails");
        var expanded = DonationPlan.expand(S1, preset);
        assertEquals(S3K, expanded.save());
        assertEquals(S1, expanded.speed());
        assertEquals(S1, expanded.steering());
        assertEquals("s3k,s3k;save=s3k", expanded.encode());
    }
}
