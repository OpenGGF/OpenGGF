package com.openggf.game.sonic3k.objects;

import com.openggf.GameLoop;
import com.openggf.configuration.SonicConfiguration;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.configuration.WidescreenAspect;
import com.openggf.control.InputHandler;
import com.openggf.debug.playback.Bk2FrameInput;
import com.openggf.debug.playback.Bk2MovieLoader;
import com.openggf.debug.playback.RecordedInputSnapshots;
import com.openggf.game.CrossGameFeatureProvider;
import com.openggf.game.GameMode;
import com.openggf.game.GameServices;
import com.openggf.game.MasterTitleScreen;
import com.openggf.game.launch.LaunchProfile;
import com.openggf.game.rewind.CompositeSnapshot;
import com.openggf.game.rewind.RewindSnapshotDiff;
import com.openggf.game.session.SessionManager;
import com.openggf.game.sonic3k.runtime.S3kRuntimeStates;
import com.openggf.tests.HeadlessTestFixture;
import com.openggf.tests.RomTestUtils;
import com.openggf.tests.TestEnvironment;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.io.IOException;
import java.nio.file.Path;
import java.util.EnumMap;
import java.util.LinkedHashSet;
import java.util.Set;

import static com.openggf.game.sonic3k.constants.Sonic3kZoneIds.ZONE_LRZ;
import static com.openggf.game.sonic3k.constants.Sonic3kZoneIds.ZONE_SOZ;
import static com.openggf.sprites.playable.AbstractPlayableSprite.INPUT_JUMP;
import static com.openggf.sprites.playable.AbstractPlayableSprite.INPUT_LEFT;
import static com.openggf.sprites.playable.AbstractPlayableSprite.INPUT_RIGHT;
import static org.junit.jupiter.api.Assertions.*;

/** Positioned SOZ2 approaches. The recorded P1 buttons end when the results release the forced walk. */
@Tag("exhaustive-audit")
@RequiresRom(SonicGame.SONIC_3K)
class TestSozBossExitRoutes {
    private final EnumMap<SonicConfiguration, Object> saved = new EnumMap<>(SonicConfiguration.class);

    @AfterEach
    void restoreConfiguration() {
        SessionManager.clear();
        CrossGameFeatureProvider.getInstance().resetState();
        var config = SonicConfigurationService.getInstance();
        config.clearSessionOverrides();
        saved.forEach(config::setSessionOverride);
        config.resolveDisplayAspect();
    }

    @ParameterizedTest
    @CsvSource({"knuckles, SUPER_32_9, off", "tails, WIDE_16_9, off", "tails, SUPER_32_9, s2"})
    void defeatsBossAndReleasesLavaReef(String character, WidescreenAspect aspect, String donor) throws IOException {
        String id = character + "-" + aspect.pixelWidth() + "-" + donor;
        var movie = new Bk2MovieLoader().load(Path.of("src/test/resources/routes/s3k/soz2-" + id + "-boss-exit.bk2"));
        var fixture = boot(character, aspect, donor);
        int lives = GameServices.gameState().getLives();
        var registry = fixture.gameplayMode().getRewindRegistry();
        var seen = new LinkedHashSet<String>();
        int hp = 8;
        var previous = new Bk2FrameInput(-1, 0, 0, false, "");
        for (int tick = 0; tick < movie.getFrameCount(); tick++) {
            var manager = GameServices.level().getObjectManager();
            boolean results = GameServices.gameState().isEndOfLevelActive();
            var before = hp < 8 || !manager.activeObjectsOfType(SozEndBossInstance.class).isEmpty()
                    ? registry.capture() : null;
            var row = movie.getFrame(tick);
            step(fixture, row);
            assertFalse(fixture.sprite().getDead(), "death at input " + tick);
            assertTrue(GameServices.gameState().getLives() >= lives, "life lost at input " + tick);
            assertEquals(ZONE_SOZ, GameServices.level().getCurrentZone());

            int count = seen.size();
            var bosses = manager.activeObjectsOfType(SozEndBossInstance.class);
            if (!bosses.isEmpty()) {
                var boss = bosses.getFirst();
                if (boss.shellOpen()) seen.add("shell");
                if (boss.getCollisionProperty() < hp) {
                    assertEquals(hp - 1, boss.getCollisionProperty(), "each hit removes one HP");
                    hp--;
                    seen.add("hit" + (8 - hp));
                }
            }
            var plane = S3kRuntimeStates.currentSoz(GameServices.zoneRuntimeRegistry()).orElseThrow()
                    .events().postBossPlane();
            if (plane.revision() > 0) seen.add("redraw" + plane.revision());
            var capsules = manager.activeObjectsOfType(SozEndBossEggCapsule.class);
            if (!capsules.isEmpty() && capsules.getFirst().isOpened()) seen.add("capsule");
            if (GameServices.gameState().isEndOfLevelActive()) seen.add("results");
            else if (results) {
                seen.add("walk");
                assertEquals(movie.getFrameCount(), tick + 1, "hand the forced walk to GameLoop");
            }

            if (seen.size() != count) {
                var after = registry.capture();
                manager.setRewindInPlaceRestoreEnabledForTest(false);
                assertNotNull(before, "the boss must be active before the first recorded milestone");
                registry.restore(before);
                assertSameState(before, registry.capture(), "restore at input " + tick);
                fixture.runner().primeInputState(previous);
                step(fixture, row);
                assertSameState(after, registry.capture(), "replay at input " + tick);
            }
            previous = row;
        }
        assertEquals(0, hp, seen.toString());
        assertTrue(seen.containsAll(Set.of("shell", "capsule", "results", "walk")), seen::toString);
        for (int n = 1; n <= 8; n++) assertTrue(seen.contains("redraw" + n), seen::toString);
        assertEquals(1, GameServices.level().getCurrentAct());
        awaitLavaReef(fixture);
        assertEquals(0, GameServices.level().getCurrentAct());
        assertTrue(GameServices.gameState().getLives() >= lives);
        assertPlayable(character, aspect, donor);
    }

    private HeadlessTestFixture boot(String character, WidescreenAspect aspect, String donor) {
        var config = SonicConfigurationService.getInstance();
        for (var key : SonicConfiguration.values()) {
            if (config.hasSessionOverride(key)) saved.put(key, config.getConfigValue(key));
        }
        config.clearSessionOverrides();
        config.setSessionOverride(SonicConfiguration.MAIN_CHARACTER_CODE, character);
        config.setSessionOverride(SonicConfiguration.SIDEKICK_CHARACTER_CODE, "");
        config.setSessionOverride(SonicConfiguration.DISCORD_RICH_PRESENCE_ENABLED, false);
        config.setSessionOverride(SonicConfiguration.DISPLAY_ASPECT, aspect.name());
        config.resolveDisplayAspect();
        config.setSessionOverride(SonicConfiguration.CROSS_GAME_FEATURES_ENABLED, donor.equals("s2"));
        config.setSessionOverride(SonicConfiguration.CROSS_GAME_SOURCE, donor);
        if (donor.equals("s2")) {
            var rom = RomTestUtils.ensureSonic2RomAvailable();
            assertNotNull(rom, "the donated Tails route requires Sonic 2");
            config.setSessionOverride(SonicConfiguration.SONIC_2_ROM, rom.getAbsolutePath());
        }
        CrossGameFeatureProvider.getInstance().resetState();
        SessionManager.clear();
        TestEnvironment.activeGameplayMode();
        var builder = HeadlessTestFixture.builder().withZoneAndAct(ZONE_SOZ, 1)
                .startPosition((short) 0x51C0, (short) 0x620).startPositionIsCentre()
                .withFreshLevelStartLifecycle();
        if (donor.equals("s2")) builder.withCrossGameDonation(donor);
        var fixture = builder.build();
        assertTrue(GameServices.sprites().getRegisteredSidekicks().isEmpty());
        assertPlayable(character, aspect, donor);
        fixture.sprite().setRingCount(99);
        return fixture;
    }

    private static void assertPlayable(String character, WidescreenAspect aspect, String donor) {
        var config = SonicConfigurationService.getInstance();
        assertEquals(aspect.name(), config.getString(SonicConfiguration.DISPLAY_ASPECT));
        assertEquals(aspect.pixelWidth(), config.getInt(SonicConfiguration.SCREEN_WIDTH_PIXELS));
        assertEquals(aspect.pixelWidth(), GameServices.camera().getWidth());
        assertEquals(donor.equals("s2"), CrossGameFeatureProvider.isActive());
        if (donor.equals("s2")) assertEquals(donor, CrossGameFeatureProvider.getInstance().getDonorGameId());
        var player = GameServices.sprites().getMainPlayable();
        assertEquals(character, player.getCode());
        var profile = new LaunchProfile(false, donor, false, "global", player.characterKey().persisted(), "none");
        assertEquals(profile, profile.sanitizedFor(MasterTitleScreen.GameEntry.SONIC_3K));
        assertFalse(player.getDead());
        assertTrue(player.getGameRules().playerCapability().spindashEnabled());
        assertNotNull(player.getSpriteRenderer());
        assertNotNull(player.getAnimationProfile());
        assertNotNull(player.getAnimationSet());
        assertTrue(player.getAnimationFrameCount() > 0);
    }

    private static void step(HeadlessTestFixture fixture, Bk2FrameInput row) {
        int mask = row.p1InputMask();
        assertEquals(0, mask & ~(INPUT_LEFT | INPUT_RIGHT | INPUT_JUMP));
        assertEquals((mask & INPUT_JUMP) != 0, row.p1ActionMask() != 0);
        assertFalse(row.p1StartPressed() || row.p2StartPressed());
        assertEquals(0, row.p2InputMask() | row.p2ActionMask());
        fixture.stepFrame(false, false, (mask & INPUT_LEFT) != 0, (mask & INPUT_RIGHT) != 0, (mask & INPUT_JUMP) != 0);
    }

    private static void assertSameState(CompositeSnapshot expected, CompositeSnapshot actual, String at) {
        assertEquals(expected.entries().keySet(), actual.entries().keySet(), at);
        for (String key : expected.entries().keySet()) {
            var diff = RewindSnapshotDiff.diffKey(key, expected.get(key), actual.get(key));
            assertTrue(diff.isEmpty(), () -> at + " " + key + " " + diff);
        }
    }

    private static void awaitLavaReef(HeadlessTestFixture fixture) {
        assertTrue(fixture.gameplayMode().isGameplayRuntimeReady());
        var input = new InputHandler();
        var neutral = new Bk2FrameInput(0, 0, 0, false, "");
        input.setLogicalOverride(RecordedInputSnapshots.fromBk2(neutral, neutral));
        var loop = new GameLoop(input);
        loop.setGameplayMode(fixture.gameplayMode());
        loop.setGameMode(GameMode.LEVEL);
        try {
            assertTrue(loop.ownsGameplayFadeLifecycle());
            for (int tick = 0; tick < 2000; tick++) {
                loop.step();
                GameServices.graphics().runPendingRenderThreadTasks();
                var title = GameServices.module().getTitleCardProvider();
                var fade = fixture.gameplayMode().getFadeManager();
                if (GameServices.level().getCurrentZone() == ZONE_LRZ
                        && loop.getCurrentGameMode() == GameMode.LEVEL
                        && (title == null || title.isComplete())
                        && !fade.isActive() && !fade.hasPendingCompletion()
                        && !GameServices.level().hasPendingFreshLevelTransitionBoundary()
                        && !GameServices.camera().getFocusedSprite().isControlLocked()) return;
            }
            fail("Lava Reef did not release playable controls after the Sandopolis exit");
        } finally {
            loop.closePresence();
        }
    }
}
