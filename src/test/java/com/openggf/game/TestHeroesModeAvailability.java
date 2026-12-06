package com.openggf.game;

import com.openggf.game.launch.LaunchProfile;
import com.openggf.game.session.GameplayTeamBootstrap;
import org.junit.jupiter.api.Test;

import static com.openggf.game.MasterTitleScreen.GameEntry.SONIC_1;
import static com.openggf.game.MasterTitleScreen.GameEntry.SONIC_2;
import static com.openggf.game.MasterTitleScreen.GameEntry.SONIC_3K;
import static com.openggf.game.MasterTitleScreen.GameEntry.SONIC_CD;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Heroes mode needs the sidekick team the gameplay bootstrap would field. */
class TestHeroesModeAvailability {

    @Test
    void sidekicksComeFromTheGameOrFromDonation() {
        GameModule s1 = GameModuleRegistry.createStockModule(GameId.S1);
        GameModule s2 = GameModuleRegistry.createStockModule(GameId.S2);
        assertFalse(GameplayTeamBootstrap.sidekicksAvailable(s1, false), "Sonic 1 has no sidekicks of its own");
        assertTrue(GameplayTeamBootstrap.sidekicksAvailable(s1, true), "a donor game supplies them");
        assertTrue(GameplayTeamBootstrap.sidekicksAvailable(s2, false), "Sonic 2 has Tails");
    }

    @Test
    void hubLaunchFollowsTheGameAndItsBorrowFromSetting() {
        assertFalse(HeroesModeAvailability.hubLaunch(SONIC_1, LaunchProfile.stockFor(SONIC_1)));
        assertFalse(HeroesModeAvailability.hubLaunch(SONIC_CD, LaunchProfile.stockFor(SONIC_CD)));
        assertTrue(HeroesModeAvailability.hubLaunch(SONIC_2, LaunchProfile.stockFor(SONIC_2)));
        assertTrue(HeroesModeAvailability.hubLaunch(SONIC_3K, LaunchProfile.stockFor(SONIC_3K)));
        assertTrue(HeroesModeAvailability.hubLaunch(SONIC_1, borrowing(SONIC_1, "s2")),
                "borrowing from Sonic 2 brings its sidekicks");
        assertTrue(HeroesModeAvailability.hubLaunch(SONIC_CD, borrowing(SONIC_CD, "s3k")));
    }

    @Test
    void onlyAnUnavailableTeamHasAReason() {
        assertNull(HeroesModeAvailability.unavailableReason(true));
        assertNotNull(HeroesModeAvailability.unavailableReason(false));
    }

    private static LaunchProfile borrowing(MasterTitleScreen.GameEntry entry, String donor) {
        LaunchProfile stock = LaunchProfile.stockFor(entry);
        return new LaunchProfile(stock.rewind(), donor, stock.debugTools(), stock.aspect(),
                stock.mainCharacter(), stock.sidekick());
    }
}
