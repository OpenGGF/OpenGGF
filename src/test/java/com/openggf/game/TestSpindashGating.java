package com.openggf.game;

import com.openggf.audio.AudioManagerInternalAccess;
import com.openggf.audio.GameSound;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.sprites.playable.PlayerAbilityAudio;
import com.openggf.tests.rules.SonicGame;
import org.mockito.Mockito;
import com.openggf.game.rules.GameRules;

import com.openggf.tests.TestEnvironment;
import com.openggf.game.sonic1.Sonic1GameModule;
import com.openggf.game.sonic2.Sonic2GameModule;
import com.openggf.game.session.SessionManager;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import com.openggf.tests.TestablePlayableSprite;

import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Tests spindash feature gating per game module.
 * S1 module: spindash should be disabled and never enter spindash state.
 * S2 module: spindash should be enabled.
 */
class TestSpindashGating {

    private interface OwnedAbility extends PowerUpSpawner, PlayerAbilityAudio { }

    @Test
    void performerOwnedSoundDoesNotRequireAnOrdinaryManager() {
        var player = Mockito.mock(AbstractPlayableSprite.class);
        var owner = Mockito.mock(OwnedAbility.class);
        Mockito.when(player.getPowerUpSpawner()).thenReturn(owner);
        PlayerAbilityAudio.play(player, GameSound.SPINDASH_CHARGE, null);
        Mockito.verify(owner).playAbilitySound(GameSound.SPINDASH_CHARGE);
    }

    @Test
    void ordinaryAbilityKeepsItsPerformerWhileForcedRollsBelongToTheMainPlayer() {
        var main = Mockito.mock(AbstractPlayableSprite.class);
        var other = Mockito.mock(AbstractPlayableSprite.class);
        var features = Mockito.mock(CrossGameFeatureProvider.class);
        Mockito.when(other.currentCrossGameFeatures()).thenReturn(features);
        Mockito.when(main.currentCrossGameFeatures()).thenReturn(features);
        var audio = AudioManagerInternalAccess.createDeviceFreePresentation();
        try (var mix = audio.openMovementAudio(main)) {
            mix.beginStep();
            PlayerAbilityAudio.play(other, GameSound.SKID, audio);
            assertNull(mix.localSound());
            PlayerAbilityAudio.play(main, GameSound.JUMP, audio);
            assertEquals(GameSound.JUMP, mix.localSound());
            mix.beginStep();
            audio.playSfx(GameSound.ROLLING);
            assertEquals(GameSound.ROLLING, mix.localSound());
        } finally {
            audio.destroy();
        }
    }

    @Test
    void lobbyObservesDonatedAndPerformerOwnedSpindashesWithoutReplayingThemLocally() {
        var player = Mockito.mock(AbstractPlayableSprite.class);
        var donor = Mockito.mock(CrossGameFeatureProvider.class);
        var owner = Mockito.mock(OwnedAbility.class);
        var audio = Mockito.spy(AudioManagerInternalAccess.createDeviceFreePresentation());
        Mockito.when(player.currentCrossGameFeatures()).thenReturn(donor);
        Mockito.when(donor.playDonatedChargeSound(player, audio, GameSound.SPINDASH_CHARGE)).thenReturn(true);
        try (var mix = audio.openMovementAudio(player)) {
            mix.beginStep();
            PlayerAbilityAudio.play(player, GameSound.SPINDASH_CHARGE, audio);
            assertEquals(GameSound.SPINDASH_CHARGE, mix.localSound());
            Mockito.verify(donor).playDonatedChargeSound(player, audio, GameSound.SPINDASH_CHARGE);
            mix.beginStep();
            Mockito.when(player.getPowerUpSpawner()).thenReturn(owner);
            PlayerAbilityAudio.play(player, GameSound.SPINDASH_RELEASE, audio);
            assertEquals(GameSound.SPINDASH_RELEASE, mix.localSound());
            Mockito.verify(owner).playAbilitySound(GameSound.SPINDASH_RELEASE);
            Mockito.verify(audio, Mockito.never()).playSfx(Mockito.any(GameSound.class));
        } finally {
            audio.destroy();
        }
    }

    @BeforeEach
    void setUp() {
        TestEnvironment.configureGameModuleFixture(SonicGame.SONIC_2);
    }

    @AfterEach
    void tearDown() {
        SessionManager.clear();
        GameModuleRegistry.reset();
    }

    static Stream<Arguments> spindashGatingProvider() {
        return Stream.of(
                Arguments.of(new Sonic1GameModule(), false, "S1 spindash disabled"),
                Arguments.of(new Sonic2GameModule(), true, "S2 spindash enabled")
        );
    }

    @ParameterizedTest(name = "{2}")
    @MethodSource("spindashGatingProvider")
    void spindashEnabledMatchesModule(GameModule module, boolean expectedEnabled, String label) {
        GameModuleRegistry.setCurrent(module);
        SessionManager.clear();
        TestEnvironment.activeGameplayMode();
        TestablePlayableSprite sprite = new TestablePlayableSprite("test", (short) 100, (short) 100);

        GameRules fs = sprite.getGameRules();
        assertNotNull(fs, "Feature set should be set");
        assertEquals(expectedEnabled, fs.playerCapability().spindashEnabled(), label);

        if (expectedEnabled) {
            assertNotNull(fs.playerCapability().spindashSpeedTable(), label + " speed table");
            assertEquals(9, fs.playerCapability().spindashSpeedTable().length, label + " speed table entries");
        } else {
            assertNull(fs.playerCapability().spindashSpeedTable(), label + " no speed table");
        }
    }

    @Test
    void sonic1Module_spindashFlagNeverSet() {
        GameModuleRegistry.setCurrent(new Sonic1GameModule());
        SessionManager.clear();
        TestEnvironment.activeGameplayMode();
        TestablePlayableSprite sprite = new TestablePlayableSprite("test", (short) 100, (short) 100);

        assertFalse(sprite.getSpindash(), "Spindash should not be active");
    }

    @Test
    void moduleSwitch_updatesGameRules() {
        GameModuleRegistry.setCurrent(new Sonic2GameModule());
        SessionManager.clear();
        TestEnvironment.activeGameplayMode();
        TestablePlayableSprite sprite = new TestablePlayableSprite("test", (short) 100, (short) 100);
        assertTrue(sprite.getGameRules().playerCapability().spindashEnabled(), "Initially S2 spindash");

        GameModuleRegistry.setCurrent(new Sonic1GameModule());
        SessionManager.clear();
        TestEnvironment.activeGameplayMode();
        sprite.resetState();
        assertFalse(sprite.getGameRules().playerCapability().spindashEnabled(),
                "After switch to S1, spindash disabled");
    }
}


