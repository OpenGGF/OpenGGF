package com.openggf.game.soniccd;

import com.openggf.configuration.SonicConfiguration;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.data.RomManager;
import com.openggf.game.*;
import com.openggf.game.session.SessionManager;
import com.openggf.game.sonic1.Sonic1GameModule;
import com.openggf.game.sonic1.constants.Sonic1AnimationIds;
import com.openggf.game.sonic2.Sonic2GameModule;
import com.openggf.game.sonic2.constants.Sonic2AnimationIds;
import com.openggf.game.sonic3k.Sonic3kGameModule;
import com.openggf.game.sonic3k.constants.Sonic3kAnimationIds;
import com.openggf.game.soniccd.level.CdStageCatalogue;
import com.openggf.game.soniccd.level.CdStageLoader;
import com.openggf.game.soniccd.player.CdSonicAnimation;
import com.openggf.sprites.animation.ScriptedVelocityAnimationProfile;
import com.openggf.sprites.animation.SpriteAnimationEndAction;
import com.openggf.sprites.animation.SpriteAnimationScript;
import com.openggf.sprites.animation.SpriteAnimationSet;
import com.openggf.sprites.art.SpriteArtSet;
import com.openggf.tests.RomTestUtils;
import com.openggf.tests.TestablePlayableSprite;
import com.openggf.tools.HeadlessGameBoot;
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
 * Real-disc + real-ROM exhaustive validation of every Sonic CD donation combination:
 * <ul>
 *   <li>CD as donor into S1, S2, and S3K hosts (3 pairs)</li>
 *   <li>CD as host with S1, S2 (Sonic/Tails), and S3K (Sonic/Tails/Knuckles) donors (3 pairs, 6 characters)</li>
 *   <li>1:1 verification of {@code cd.json} against the actual Sonic CD disc stage animation table</li>
 * </ul>
 */
class TestCdCrossGameAnimationMatrix {

    @AfterEach
    void tearDown() {
        SonicConfigurationService.getInstance().clearSessionOverrides();
        CrossGameFeatureProvider.getInstance().resetState();
        com.openggf.graphics.RenderContext.reset();
        SessionManager.clear();
        GameModuleRegistry.reset();
    }

    @Test
    void cdAnimationFamilyProfileMatchesActualDiscAnimationTableExactly() throws Exception {
        var discPath = CdTestMedia.usaCue();
        try (var disc = CdDiscDataSource.open(discPath)) {
            var image = new CdStageLoader(disc).readStage(CdStagePayload.R11A);
            var entry = CdStageCatalogue.entry(CdStagePayload.R11A);
            SpriteArtSet art = CdPlayerArt.load(image, entry);
            var scripts = art.animationSet().getAllScripts();
            var families = AnimationFamilies.load("/animation-families/cd.json");

            assertEquals(scripts.keySet(), families.keySet(),
                    "cd.json keys must match Sonic CD R11A Ani_Sonic script indices ($00-$3B)");
            int mappingCount = art.mappingFrames().size();
            for (var scriptEntry : scripts.entrySet()) {
                int id = scriptEntry.getKey();
                var script = scriptEntry.getValue();
                var binding = families.get(id);
                if (!binding.phases().isEmpty()) {
                    assertEquals(script.frames().size(), binding.phases().size(),
                            "CD script 0x" + Integer.toHexString(id) + " phase count mismatch");
                }
                assertScriptValid("CD native script 0x" + Integer.toHexString(id),
                        script, art.animationSet(), mappingCount);
            }
            // Verify stage-varying slot $3A: duplicate Roll3D (6 frames) in R11A vs SonAni_Booster (2 frames) in WWZ
            assertEquals(6, scripts.get(0x3A).frames().size(), "R11A slot $3A is 6-frame Roll3D duplicate");
            var wwzImage = new CdStageLoader(disc).readStage(CdStagePayload.R61A);
            var wwzArt = CdPlayerArt.load(wwzImage, CdStageCatalogue.entry(CdStagePayload.R61A));
            assertEquals(2, wwzArt.animationSet().getScript(0x3A).frames().size(),
                    "WWZ R61A slot $3A is 2-frame SonAni_Booster");
            assertTrue(families.get(0x3A).phases().isEmpty(),
                    "cd.json slot $3A must leave phases empty so stage-varying frame counts never collide");
        }
    }

    static Stream<Arguments> cartridgeHostsWithCdDonor() {
        return Stream.of(
                Arguments.of(GameId.S1),
                Arguments.of(GameId.S2),
                Arguments.of(GameId.S3K)
        );
    }

    @ParameterizedTest(name = "host={0} donor=SCD char=sonic")
    @MethodSource("cartridgeHostsWithCdDonor")
    void cdDonorWorksCleanlyInEveryCartridgeHost(GameId hostId) throws Exception {
        CdTestMedia.usaCue();
        File hostRomFile = romFileFor(hostId);
        assumeTrue(hostRomFile != null && hostRomFile.isFile(), "Missing ROM for " + hostId);

        var config = GameServices.configuration();
        config.setSessionOverride(romConfigKey(hostId), hostRomFile.getAbsolutePath());
        config.setSessionOverride(SonicConfiguration.MAIN_CHARACTER_CODE, "sonic");
        config.setSessionOverride(SonicConfiguration.SIDEKICK_CHARACTER_CODE, "");

        GameModule hostModule = moduleFor(hostId);
        var hostRom = RomManager.getInstance().getSecondaryRom(hostId.code());
        RomManager.getInstance().setRom(hostRom);
        GameModuleRegistry.setCurrent(hostModule);
        SessionManager.openGameplaySession(hostModule);

        var provider = CrossGameFeatureProvider.getInstance();
        provider.initialize("scd");
        assertTrue(CrossGameFeatureProvider.isActive());

        SpriteArtSet donated = provider.loadPlayerSpriteArt("sonic");
        assertNotNull(donated);
        var profile = assertInstanceOf(ScriptedVelocityAnimationProfile.class, donated.animationProfile());
        var animSet = donated.animationSet();
        int mappingCount = donated.mappingFrames().size();

        assertAllProfileFieldsValid(hostId + " <- SCD", profile, animSet, mappingCount);

        var sprite = new TestablePlayableSprite("sonic", (short) 0, (short) 0);
        sprite.setGameRulesForTest(provider.getHybridPolicies().rules());
        sprite.setAnimationProfile(profile);
        sprite.setAnimationSet(animSet);
        sprite.setAnimationFrameCount(mappingCount);

        assertAllCanonicalAndHostAnimationsValid(hostId + " <- SCD", sprite, animSet, mappingCount,
                hostAnimationIds(hostId));
    }

    static Stream<Arguments> cdHostWithCartridgeDonors() {
        return Stream.of(
                Arguments.of(GameId.S1, "sonic"),
                Arguments.of(GameId.S2, "sonic"),
                Arguments.of(GameId.S2, "tails"),
                Arguments.of(GameId.S3K, "sonic"),
                Arguments.of(GameId.S3K, "tails"),
                Arguments.of(GameId.S3K, "knuckles")
        );
    }

    @ParameterizedTest(name = "host=SCD donor={0} char={1}")
    @MethodSource("cdHostWithCartridgeDonors")
    void cartridgeDonorsWorkCleanlyInSonicCdHost(GameId donorId, String character) throws Exception {
        var discPath = CdTestMedia.usaCue();
        File donorRomFile = romFileFor(donorId);
        assumeTrue(donorRomFile != null && donorRomFile.isFile(), "Missing ROM for " + donorId);

        var config = GameServices.configuration();
        config.setSessionOverride(romConfigKey(donorId), donorRomFile.getAbsolutePath());
        config.setSessionOverride(SonicConfiguration.CROSS_GAME_FEATURES_ENABLED, true);
        config.setSessionOverride(SonicConfiguration.CROSS_GAME_SOURCE, donorId.code());
        config.setSessionOverride(SonicConfiguration.MAIN_CHARACTER_CODE, character);
        config.setSessionOverride(SonicConfiguration.SIDEKICK_CHARACTER_CODE, "");

        try (var disc = CdDiscDataSource.open(discPath);
             var boot = new HeadlessGameBoot(320, 224)) {
            var loop = boot.boot(disc, new SonicCdGameModule(), 0, 0);
            assertTrue(CrossGameFeatureProvider.isActive());

            var player = GameServices.camera().getFocusedSprite();
            assertNotNull(player);
            var profile = assertInstanceOf(ScriptedVelocityAnimationProfile.class, player.getAnimationProfile());
            var animSet = player.getAnimationSet();
            int mappingCount = player.getAnimationFrameCount();
            assertTrue(mappingCount > 0);

            String label = "SCD <- " + donorId + " (" + character + ")";
            assertAllProfileFieldsValid(label, profile, animSet, mappingCount);
            assertAllCanonicalAndHostAnimationsValid(label, player, animSet, mappingCount,
                    List.of(CdSonicAnimation.values()));

            // Super Sonic in CD host for S2/S3K Sonic donors
            if ("sonic".equals(character) && (donorId == GameId.S2 || donorId == GameId.S3K)) {
                var controller = player.getSuperStateController();
                assertNotNull(controller, label + " must provide SuperStateController");
                var normalSet = player.getAnimationSet();
                for (int i = 0; i < 180; i++) loop.step();
                player.setRingCount(50);
                controller.debugActivate();
                for (int i = 0; i < 160 && controller.getState() != com.openggf.sprites.playable.SuperState.SUPER; i++) {
                    loop.step();
                }
                assertEquals(com.openggf.sprites.playable.SuperState.SUPER, controller.getState(),
                        label + " Super activation");
                var superProfile = assertInstanceOf(ScriptedVelocityAnimationProfile.class, player.getAnimationProfile());
                var superSet = player.getAnimationSet();
                assertNotNull(superSet.getScript(superProfile.getIdleAnimId()),
                        label + " Super idleAnimId missing from superAnimSet");
                assertNotNull(superSet.getScript(superProfile.getBalanceAnimId()),
                        label + " Super balanceAnimId missing from superAnimSet");
                assertSame(superSet.getScript(0x05), superSet.getScript(superProfile.getIdleAnimId()),
                        label + " Super WAIT must use donor Super standing script");
                assertSame(superSet.getScript(0x06), superSet.getScript(superProfile.getBalanceAnimId()),
                        label + " Super BALANCE must use donor Super balance script");
                for (CanonicalAnimation canonical : CanonicalAnimation.values()) {
                    int id = player.resolveAnimationId(canonical);
                    assertTrue(id >= 0);
                    assertNotNull(superSet.getScript(id), label + " Super missing script for " + canonical);
                }
                controller.debugDeactivate();
                assertSame(normalSet, player.getAnimationSet(), label + " Super revert restores normal set");
            }
        }
    }

    private static void assertAllProfileFieldsValid(String label, ScriptedVelocityAnimationProfile profile,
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
    }

    private static void assertAllCanonicalAndHostAnimationsValid(
            String label, com.openggf.sprites.playable.AbstractPlayableSprite sprite,
            SpriteAnimationSet animSet, int mappingCount, List<? extends AnimationId> hostAnims) {
        for (CanonicalAnimation canonical : CanonicalAnimation.values()) {
            int resolved = sprite.resolveAnimationId(canonical);
            assertTrue(resolved >= 0, label + " unresolved " + canonical);
            var script = animSet.getScript(resolved);
            assertNotNull(script, label + " missing script 0x" + Integer.toHexString(resolved) + " for " + canonical);
            assertScriptValid(label + " " + canonical, script, animSet, mappingCount);

            sprite.setForcedAnimationId(resolved);
            sprite.setAnimationId(resolved);
            for (int tick = 0; tick < 8; tick++) {
                sprite.getAnimationManager().update(tick);
                int frame = sprite.getMappingFrame();
                assertTrue(frame >= 0 && frame < mappingCount,
                        label + " " + canonical + " published out-of-bounds mappingFrame "
                                + frame + " (max " + mappingCount + ")");
            }
        }
        sprite.setForcedAnimationId(-1);

        for (AnimationId hostAnim : hostAnims) {
            if (hostAnim.toCanonical() == null) continue;
            sprite.setAnimationId(hostAnim);
            assertNotNull(animSet.getScript(sprite.getAnimationId()),
                    label + " setAnimationId(" + hostAnim + ") resolved to missing script " + sprite.getAnimationId());

            sprite.setForcedAnimationId(hostAnim);
            assertNotNull(animSet.getScript(sprite.getForcedAnimationId()),
                    label + " setForcedAnimationId(" + hostAnim + ") resolved to missing script "
                            + sprite.getForcedAnimationId());
        }
        sprite.setForcedAnimationId(-1);
    }

    private static void assertScriptValid(String label, SpriteAnimationScript script,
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

    private static File romFileFor(GameId id) {
        return switch (id) {
            case S1 -> RomTestUtils.ensureSonic1RomAvailable();
            case S2 -> RomTestUtils.ensureSonic2RomAvailable();
            case S3K -> RomTestUtils.ensureSonic3kRomAvailable();
            default -> throw new IllegalArgumentException("Not a cartridge game: " + id);
        };
    }

    private static SonicConfiguration romConfigKey(GameId id) {
        return switch (id) {
            case S1 -> SonicConfiguration.SONIC_1_ROM;
            case S2 -> SonicConfiguration.SONIC_2_ROM;
            case S3K -> SonicConfiguration.SONIC_3K_ROM;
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

    @Test
    void cdDonorCapabilitiesCoverEveryCanonicalAnimation() {
        var caps = CdGameDonor.capabilities();
        var fallbacks = caps.getAnimationFallbacks();
        var families = caps.getAnimationFamilies();
        assertEquals(60, families.size());
        for (CanonicalAnimation anim : CanonicalAnimation.values()) {
            CanonicalAnimation fallback = fallbacks.get(anim);
            assertNotNull(fallback, "CD DonorCapabilities missing fallback for " + anim);
            int targetId = caps.resolveNativeId(fallback);
            assertTrue(targetId >= 0 && targetId < 60,
                    "CD DonorCapabilities fallback " + anim + " -> " + fallback + " invalid slot " + targetId);
            assertNotNull(families.get(targetId),
                    "CD DonorCapabilities slot " + targetId + " missing from cd.json for " + anim);
        }
    }
}
