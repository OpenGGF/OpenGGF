package com.openggf.game;

import com.openggf.configuration.SonicConfiguration;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.data.Rom;
import com.openggf.data.RomByteReader;
import com.openggf.data.RomManager;
import com.openggf.game.session.SessionManager;
import com.openggf.game.sonic1.Sonic1GameModule;
import com.openggf.game.sonic1.constants.Sonic1AnimationIds;
import com.openggf.game.sonic2.Sonic2GameModule;
import com.openggf.game.sonic2.constants.Sonic2AnimationIds;
import com.openggf.game.sonic3k.Sonic3kGameModule;
import com.openggf.game.sonic3k.constants.Sonic3kAnimationIds;
import com.openggf.sprites.animation.ScriptedVelocityAnimationProfile;
import com.openggf.sprites.animation.SpriteAnimationEndAction;
import com.openggf.sprites.animation.SpriteAnimationScript;
import com.openggf.sprites.animation.SpriteAnimationSet;
import com.openggf.sprites.art.SpriteArtSet;
import com.openggf.tests.RomTestUtils;
import com.openggf.tests.TestablePlayableSprite;
import com.openggf.tests.rules.RequiresRom;
import com.openggf.tests.rules.SonicGame;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import java.io.File;
import java.util.List;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * Real-ROM exhaustive validation of every cartridge-to-cartridge donation pair
 * (S1, S2, S3K in all 6 ordered host/donor combinations), all playable characters
 * (Sonic, Tails, Knuckles), and Super Sonic transformations.
 */
@RequiresRom(SonicGame.SONIC_1)
class TestCrossGameAnimationMatrixRom {

    @AfterEach
    void tearDown() {
        SonicConfigurationService.getInstance().clearSessionOverrides();
        CrossGameFeatureProvider.getInstance().resetState();
        com.openggf.graphics.RenderContext.reset();
        SessionManager.clear();
        GameModuleRegistry.reset();
    }

    @Test
    void allSixCartridgeCharacterTablesMatchAnimationFamilyProfilesExactly() throws Exception {
        configureAllCartridgeRoms();
        verifyRomFamilies(GameId.S1, new Sonic1GameModule(), PlayerCharacter.SONIC_ALONE, "sonic");
        verifyRomFamilies(GameId.S2, new Sonic2GameModule(), PlayerCharacter.SONIC_ALONE, "sonic");
        verifyRomFamilies(GameId.S2, new Sonic2GameModule(), PlayerCharacter.TAILS_ALONE, "tails");
        verifyRomFamilies(GameId.S3K, new Sonic3kGameModule(), PlayerCharacter.SONIC_ALONE, "sonic");
        verifyRomFamilies(GameId.S3K, new Sonic3kGameModule(), PlayerCharacter.TAILS_ALONE, "tails");
        verifyRomFamilies(GameId.S3K, new Sonic3kGameModule(), PlayerCharacter.KNUCKLES, "knuckles");
    }

    static Stream<Arguments> allCartridgeHostDonorCharacterPairs() {
        return Stream.of(
                // S1 host
                Arguments.of(GameId.S1, GameId.S2, "sonic"),
                Arguments.of(GameId.S1, GameId.S2, "tails"),
                Arguments.of(GameId.S1, GameId.S3K, "sonic"),
                Arguments.of(GameId.S1, GameId.S3K, "tails"),
                Arguments.of(GameId.S1, GameId.S3K, "knuckles"),
                // S2 host
                Arguments.of(GameId.S2, GameId.S1, "sonic"),
                Arguments.of(GameId.S2, GameId.S3K, "sonic"),
                Arguments.of(GameId.S2, GameId.S3K, "tails"),
                Arguments.of(GameId.S2, GameId.S3K, "knuckles"),
                // S3K host
                Arguments.of(GameId.S3K, GameId.S1, "sonic"),
                Arguments.of(GameId.S3K, GameId.S2, "sonic"),
                Arguments.of(GameId.S3K, GameId.S2, "tails")
        );
    }

    @ParameterizedTest(name = "host={0} donor={1} char={2}")
    @MethodSource("allCartridgeHostDonorCharacterPairs")
    void donatedCharacterResolvesEveryHostAndCanonicalAnimationSafely(
            GameId hostId, GameId donorId, String character) throws Exception {
        configureAllCartridgeRoms();
        GameModule hostModule = moduleFor(hostId);
        Rom hostRom = RomManager.getInstance().getSecondaryRom(hostId.code());
        RomManager.getInstance().setRom(hostRom);
        GameModuleRegistry.setCurrent(hostModule);
        SessionManager.openGameplaySession(hostModule);

        var config = GameServices.configuration();
        config.setSessionOverride(SonicConfiguration.MAIN_CHARACTER_CODE, character);
        config.setSessionOverride(SonicConfiguration.SIDEKICK_CHARACTER_CODE, "");

        var provider = CrossGameFeatureProvider.getInstance();
        provider.initialize(donorId.code());
        assertTrue(CrossGameFeatureProvider.isActive());

        SpriteArtSet donated = provider.loadPlayerSpriteArt(character);
        assertNotNull(donated, hostId + " <- " + donorId + " (" + character + ") returned null art");
        var profile = assertInstanceOf(ScriptedVelocityAnimationProfile.class, donated.animationProfile());
        var animSet = donated.animationSet();
        int mappingCount = donated.mappingFrames().size();
        assertTrue(mappingCount > 0);

        assertProfileScriptsValid(hostId + " <- " + donorId + " (" + character + ")", profile, animSet, mappingCount);

        CharacterKey charKey = CharacterKey.parsePersisted(character);
        var sprite = new TestablePlayableSprite(character, (short) 0, (short) 0) {
            @Override
            public CharacterKey characterKey() {
                return charKey;
            }
        };
        sprite.setGameRulesForTest(provider.getHybridPolicies().rules());
        sprite.setAnimationProfile(profile);
        sprite.setAnimationSet(animSet);
        sprite.setAnimationFrameCount(mappingCount);

        // 1. Every CanonicalAnimation resolves to an existing, in-bounds donor script and steps cleanly
        for (CanonicalAnimation canonical : CanonicalAnimation.values()) {
            int resolved = sprite.resolveAnimationId(canonical);
            assertTrue(resolved >= 0, hostId + " <- " + donorId + " (" + character + ") unresolved " + canonical);
            SpriteAnimationScript script = animSet.getScript(resolved);
            assertNotNull(script, hostId + " <- " + donorId + " (" + character + ") missing script 0x"
                    + Integer.toHexString(resolved) + " for " + canonical);
            assertScriptValid(hostId + " <- " + donorId + " (" + character + ") " + canonical,
                    script, animSet, mappingCount);

            sprite.setForcedAnimationId(resolved);
            sprite.setAnimationId(resolved);
            for (int tick = 0; tick < 8; tick++) {
                sprite.getAnimationManager().update(tick);
                int frame = sprite.getMappingFrame();
                assertTrue(frame >= 0 && frame < mappingCount,
                        hostId + " <- " + donorId + " (" + character + ") " + canonical
                                + " published out-of-bounds mappingFrame " + frame + " (max " + mappingCount + ")");
            }
        }
        sprite.setForcedAnimationId(-1);

        // 2. Every host AnimationId enum resolves safely for both setAnimationId and setForcedAnimationId
        for (AnimationId hostAnim : hostAnimationIds(hostId)) {
            if (hostAnim.toCanonical() == null) continue;
            sprite.setAnimationId(hostAnim);
            assertNotNull(animSet.getScript(sprite.getAnimationId()),
                    hostId + " <- " + donorId + " (" + character + ") setAnimationId(" + hostAnim
                            + ") resolved to missing script " + sprite.getAnimationId());

            sprite.setForcedAnimationId(hostAnim);
            assertNotNull(animSet.getScript(sprite.getForcedAnimationId()),
                    hostId + " <- " + donorId + " (" + character + ") setForcedAnimationId(" + hostAnim
                            + ") resolved to missing script " + sprite.getForcedAnimationId());
        }
        sprite.setForcedAnimationId(-1);

        // 2b. Semantic pose checks (not just "any script exists")
        if (donorId == GameId.S3K && "knuckles".equals(character)) {
            int glideId = sprite.resolveAnimationId(CanonicalAnimation.GLIDE);
            assertEquals(0x20, glideId, hostId + " <- S3K Knuckles GLIDE must resolve to 0x20");
            assertEquals(0xC0, animSet.getScript(glideId).frames().get(0),
                    hostId + " <- S3K Knuckles GLIDE must draw Knuckles glide frame 0xC0");
            assertEquals(0x06, sprite.resolveAnimationId(CanonicalAnimation.BALANCE3),
                    hostId + " <- S3K Knuckles BALANCE3 must fall back to BALANCE 0x06, not push frames 0x1D");
            assertEquals(0x06, sprite.resolveAnimationId(CanonicalAnimation.BALANCE4),
                    hostId + " <- S3K Knuckles BALANCE4 must fall back to BALANCE 0x06, not float frames 0x1E");
        }
        if (donorId == GameId.S2 && "tails".equals(character)) {
            int blankId = sprite.resolveAnimationId(CanonicalAnimation.BLANK);
            assertEquals(0x1C, blankId, hostId + " <- S2 Tails BLANK must resolve to 0x1C");
            assertEquals(0, animSet.getScript(blankId).frames().get(0),
                    hostId + " <- S2 Tails BLANK must draw empty frame 0, not Dummy1 0x82");
        }
        if (hostId == GameId.S3K && donorId == GameId.S1) {
            sprite.setAnimationId(Sonic3kAnimationIds.HANG2);
            assertEquals(Sonic1AnimationIds.HANG.id(), sprite.getAnimationId(),
                    "S3K <- S1 HANG2 must translate to S1 HANG 0x11, not SURF 0x14");
            sprite.setAnimationId(Sonic3kAnimationIds.HURT_INTRO);
            assertNotEquals(0x19, sprite.getAnimationId(),
                    "S3K <- S1 HURT_INTRO must not leak S1 SHRINK 0x19");
        }

        // 3. Super Sonic adaptation for S2/S3K Sonic donors
        if ("sonic".equals(character) && (donorId == GameId.S2 || donorId == GameId.S3K)) {
            verifyDonatedSuperSonic(hostId, donorId, provider, donated, sprite);
        }
    }

    private static void verifyDonatedSuperSonic(
            GameId hostId, GameId donorId, CrossGameFeatureProvider provider,
            SpriteArtSet normalDonated, TestablePlayableSprite sprite) throws Exception {
        // Boot real gameplay level so SuperStateController runs with full level & palette services
        var config = GameServices.configuration();
        config.setSessionOverride(SonicConfiguration.CROSS_GAME_FEATURES_ENABLED, true);
        config.setSessionOverride(SonicConfiguration.CROSS_GAME_SOURCE, donorId.code());
        config.setSessionOverride(SonicConfiguration.MAIN_CHARACTER_CODE, "sonic");
        config.setSessionOverride(SonicConfiguration.SIDEKICK_CHARACTER_CODE, "");
        config.setSessionOverride(SonicConfiguration.S3K_SKIP_INTROS, true);

        File hostRom = romFileFor(hostId);
        try (var boot = new com.openggf.tools.HeadlessGameBoot(320, 224)) {
            var loop = boot.boot(hostRom.toPath(), 0, 0);
            var player = GameServices.camera().getFocusedSprite();
            assertNotNull(player);
            var controller = player.getSuperStateController();
            assertNotNull(controller, hostId + " <- " + donorId + " SuperStateController must exist");
            var normalSet = player.getAnimationSet();

            // Let host title card release before activating Super form
            for (int i = 0; i < 200; i++) {
                loop.step();
            }
            player.setRingCount(50);
            controller.debugActivate();
            for (int i = 0; i < 160 && controller.getState() != com.openggf.sprites.playable.SuperState.SUPER; i++) {
                loop.step();
            }
            assertEquals(com.openggf.sprites.playable.SuperState.SUPER, controller.getState(),
                    hostId + " <- " + donorId + " Super activation");

            var superProfile = assertInstanceOf(ScriptedVelocityAnimationProfile.class, player.getAnimationProfile());
            var superAnimSet = player.getAnimationSet();

            assertNotNull(superAnimSet.getScript(superProfile.getIdleAnimId()),
                    hostId + " <- " + donorId + " Super Sonic idleAnimId missing from superAnimSet");
            assertNotNull(superAnimSet.getScript(superProfile.getBalanceAnimId()),
                    hostId + " <- " + donorId + " Super Sonic balanceAnimId missing from superAnimSet");
            assertNotNull(superAnimSet.getScript(superProfile.getHurtAnimId()),
                    hostId + " <- " + donorId + " Super Sonic hurtAnimId missing from superAnimSet");
            assertNotNull(superAnimSet.getScript(superProfile.getSkidAnimId()),
                    hostId + " <- " + donorId + " Super Sonic skidAnimId missing from superAnimSet");

            // Verify Super WAIT and BALANCE use Super Sonic's dedicated donor scripts
            assertSame(superAnimSet.getScript(0x05), superAnimSet.getScript(superProfile.getIdleAnimId()),
                    hostId + " <- " + donorId + " Super Sonic WAIT must use donor Super standing script");
            assertSame(superAnimSet.getScript(0x06), superAnimSet.getScript(superProfile.getBalanceAnimId()),
                    hostId + " <- " + donorId + " Super Sonic BALANCE must use donor Super balance script");

            // Every CanonicalAnimation still resolves to a valid script while Super
            for (CanonicalAnimation canonical : CanonicalAnimation.values()) {
                int resolved = player.resolveAnimationId(canonical);
                assertTrue(resolved >= 0, hostId + " <- " + donorId + " Super unresolved " + canonical);
                assertNotNull(superAnimSet.getScript(resolved),
                        hostId + " <- " + donorId + " Super missing script 0x" + Integer.toHexString(resolved)
                                + " for " + canonical);
            }

            // Rewind capture + restore while Super preserves adapted Super set AND normalAnimSet
            var superSnapshot = controller.captureRewindState();
            controller.debugDeactivate();
            assertSame(normalSet, player.getAnimationSet(),
                    hostId + " <- " + donorId + " Super revert must restore normal donated animation set");
            controller.restoreRewindState(superSnapshot);
            assertEquals(com.openggf.sprites.playable.SuperState.SUPER, controller.getState(),
                    hostId + " <- " + donorId + " rewind restore must re-enter SUPER");
            assertNotNull(player.getAnimationSet().getScript(superProfile.getIdleAnimId()),
                    hostId + " <- " + donorId + " rewind-restored Super set missing idleAnimId");
            assertSame(player.getAnimationSet().getScript(0x05),
                    player.getAnimationSet().getScript(superProfile.getIdleAnimId()),
                    hostId + " <- " + donorId + " rewind-restored Super WAIT must use Super standing script");
            controller.debugDeactivate();
            assertSame(normalSet, player.getAnimationSet(),
                    hostId + " <- " + donorId + " revert after rewind restore must still restore normal set");
        }
    }

    private static void verifyRomFamilies(GameId gameId, GameModule module,
                                          PlayerCharacter archetype, String character) throws Exception {
        File romFile = romFileFor(gameId);
        assumeTrue(romFile != null && romFile.isFile(), "ROM missing for " + gameId);
        var reader = new RomByteReader(java.nio.file.Files.readAllBytes(romFile.toPath()));
        var caps = module.getDonorCapabilities().forPlayableCharacter(archetype);
        var art = caps.getPlayerArtProvider(reader).loadPlayerSpriteArt(character);
        assertNotNull(art, gameId + " " + character + " art");

        var scripts = art.animationSet().getAllScripts();
        var families = caps.getAnimationFamilies();
        assertEquals(scripts.keySet(), families.keySet(),
                gameId + " " + character + " family keys must match ROM animation script indices");

        int mappingCount = art.mappingFrames().size();
        for (var entry : scripts.entrySet()) {
            int id = entry.getKey();
            var script = entry.getValue();
            var binding = families.get(id);
            assertEquals(script.frames().size(), binding.phases().size(),
                    gameId + " " + character + " script 0x" + Integer.toHexString(id) + " phase count");
            assertScriptValid(gameId + " " + character + " script 0x" + Integer.toHexString(id),
                    script, art.animationSet(), mappingCount);
        }
    }

    static void assertProfileScriptsValid(String label, ScriptedVelocityAnimationProfile profile,
                                          SpriteAnimationSet animSet, int mappingCount) {
        int[] required = {
                profile.getIdleAnimId(), profile.getWalkAnimId(), profile.getRunAnimId(),
                profile.getRollAnimId(), profile.getRoll2AnimId(), profile.getPushAnimId(),
                profile.getDuckAnimId(), profile.getLookUpAnimId(), profile.getSpindashAnimId(),
                profile.getSpringAnimId(), profile.getDeathAnimId(), profile.getHurtAnimId(),
                profile.getSkidAnimId(), profile.getSlideAnimId(), profile.getDrownAnimId(),
                profile.getAirAnimId(), profile.getBalanceAnimId(), profile.getBalance2AnimId(),
                profile.getBalance3AnimId(), profile.getBalance4AnimId()
        };
        for (int id : required) {
            assertTrue(id >= 0, label + " profile has disabled (-1) core animation field");
            var script = animSet.getScript(id);
            assertNotNull(script, label + " profile points to missing script 0x" + Integer.toHexString(id));
            assertScriptValid(label + " profile script 0x" + Integer.toHexString(id), script, animSet, mappingCount);
        }
        int[] optional = {
                profile.getBlinkAnimId(), profile.getGetUpAnimId(),
                profile.getHighSpeedWalkRunAnimId(),
                profile.getPseudo3dRampRunAnimId(), profile.getPseudo3dRampRollAnimId()
        };
        for (int id : optional) {
            if (id >= 0) {
                var script = animSet.getScript(id);
                assertNotNull(script, label + " optional profile slot 0x" + Integer.toHexString(id) + " missing");
                assertScriptValid(label + " optional script 0x" + Integer.toHexString(id), script, animSet, mappingCount);
            }
        }
    }

    static void assertScriptValid(String label, SpriteAnimationScript script,
                                  SpriteAnimationSet animSet, int mappingCount) {
        assertFalse(script.frames().isEmpty(), label + " has empty frame list");
        for (int frame : script.frames()) {
            assertTrue(frame >= 0 && frame < mappingCount,
                    label + " references out-of-bounds mapping frame " + frame + " (max " + mappingCount + ")");
        }
        if (script.endAction() == SpriteAnimationEndAction.SWITCH) {
            assertNotNull(animSet.getScript(script.endParam()),
                    label + " SWITCH target 0x" + Integer.toHexString(script.endParam()) + " missing from animation set");
        }
    }

    private static void configureAllCartridgeRoms() {
        var config = GameServices.configuration();
        File s1 = RomTestUtils.ensureSonic1RomAvailable();
        File s2 = RomTestUtils.ensureSonic2RomAvailable();
        File s3k = RomTestUtils.ensureSonic3kRomAvailable();
        assumeTrue(s1 != null && s2 != null && s3k != null, "All three cartridge ROMs (S1, S2, S3K) are required");
        config.setSessionOverride(SonicConfiguration.SONIC_1_ROM, s1.getAbsolutePath());
        config.setSessionOverride(SonicConfiguration.SONIC_2_ROM, s2.getAbsolutePath());
        config.setSessionOverride(SonicConfiguration.SONIC_3K_ROM, s3k.getAbsolutePath());
    }

    private static File romFileFor(GameId id) {
        return switch (id) {
            case S1 -> RomTestUtils.ensureSonic1RomAvailable();
            case S2 -> RomTestUtils.ensureSonic2RomAvailable();
            case S3K -> RomTestUtils.ensureSonic3kRomAvailable();
            default -> throw new IllegalArgumentException("Not a cartridge game: " + id);
        };
    }

    private static GameModule moduleFor(GameId id) {
        return switch (id) {
            case S1 -> new Sonic1GameModule();
            case S2 -> new Sonic2GameModule();
            case S3K -> new Sonic3kGameModule();
            default -> throw new IllegalArgumentException("Not a cartridge game: " + id);
        };
    }

    private static List<? extends AnimationId> hostAnimationIds(GameId hostId) {
        return switch (hostId) {
            case S1 -> List.of(Sonic1AnimationIds.values());
            case S2 -> List.of(Sonic2AnimationIds.values());
            case S3K -> List.of(Sonic3kAnimationIds.values());
            default -> List.of();
        };
    }
}
