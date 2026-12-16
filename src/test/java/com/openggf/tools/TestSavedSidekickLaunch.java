package com.openggf.tools;

import com.openggf.configuration.SonicConfiguration;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.game.CrossGameFeatureProvider;
import com.openggf.game.GameServices;
import com.openggf.game.MasterTitleScreen;
import com.openggf.game.launch.LaunchProfile;
import com.openggf.game.session.ActiveGameplayTeamResolver;
import com.openggf.tests.RomTestUtils;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.parallel.Isolated;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/** Direct gameplay startup must enforce art availability even when the launch panel never ran. */
@Isolated
@RequiresRom(SonicGame.SONIC_2)
class TestSavedSidekickLaunch {
    @TempDir Path directory;

    @ParameterizedTest
    @ValueSource(strings = {"knuckles", "tails,knuckles"})
    void directEntryUsesTheStockFollowerWithoutKnucklesArt(String configured) throws Exception {
        assertLaunch(configured, "off", null, List.of("tails"));
    }

    @Test
    void activeDonorSuppliesBothConfiguredFollowersInOrder() throws Exception {
        var donor = RomTestUtils.ensureSonic3kRomAvailable();
        assumeTrue(donor != null, "S3K donor ROM required");
        try {
            assertLaunch("tails,knuckles", "s3k", donor.toPath(), List.of("tails", "knuckles"));
        } finally {
            GameServices.crossGameFeatures().resetState();
        }
    }

    private void assertLaunch(String configured, String donor, Path donorRom, List<String> expected) throws Exception {
        var file = directory.resolve("config.yaml");
        String yaml = """
                configFormat: 2
                characters:
                  main: sonic
                  sidekick: "%s"
                """.formatted(configured);
        Files.writeString(file, yaml);
        var config = SonicConfigurationService.createStandalone(directory);
        String main = config.getString(SonicConfiguration.MAIN_CHARACTER_CODE);
        String requested = config.getString(SonicConfiguration.SIDEKICK_CHARACTER_CODE);
        assertEquals(configured, requested);
        var menu = new LaunchProfile(false, donor, false, "global", main, requested)
                .sanitizedFor(MasterTitleScreen.GameEntry.SONIC_2);
        assertEquals(expected, menu.sidekickCodes());

        // Pass the original stored value directly, bypassing the menu correction.
        var settings = new GameplayCaptureSession.Settings(320, main, requested, donor, donorRom, null, null);
        try (var session = new GameplayCaptureSession(settings)) {
            session.boot(RomTestUtils.ensureSonic2RomAvailable().toPath(), 0, 0, settings);
            for (int frame = 0; frame < 3; frame++) {
                session.step(null);
                session.renderFrame();
            }
            assertEquals(donorRom != null, CrossGameFeatureProvider.isActive());
            assertEquals(expected, ActiveGameplayTeamResolver.resolveSidekicks(GameServices.configuration()));
            var followers = GameServices.sprites().getRegisteredSidekicks();
            assertEquals(expected, followers.stream().map(sprite -> sprite.characterKey().persisted()).toList());
            var tiles = session.render(false);
            var full = session.render(true);
            for (var follower : followers) {
                assertNotNull(follower.getSpriteRenderer(), follower.getCode() + " requires sprite art");
                int sx = follower.getRenderCentreX() - GameServices.camera().getX();
                int sy = follower.getRenderCentreY() - GameServices.camera().getY();
                // The opening line-up has 32 pixels between centres. Sample only
                // this follower's core so another character cannot supply its art.
                var colours = new java.util.HashSet<Integer>();
                for (int y = Math.max(0, sy - 12); y < Math.min(sy + 12, full.height()); y++) {
                    for (int x = Math.max(0, sx - 8); x < Math.min(sx + 8, full.width()); x++) {
                        if (full.argb(x, y) != tiles.argb(x, y)) colours.add(full.argb(x, y));
                    }
                }
                assertTrue(colours.size() > 1, follower.getCode() + " should draw coloured pixels at " + sx + "," + sy);
            }
            assertEquals(requested, GameServices.configuration().getString(SonicConfiguration.SIDEKICK_CHARACTER_CODE));
        }
        assertEquals(yaml, Files.readString(file));
    }
}
