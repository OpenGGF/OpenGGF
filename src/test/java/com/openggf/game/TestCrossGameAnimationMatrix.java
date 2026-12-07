package com.openggf.game;

import com.openggf.game.sonic1.Sonic1GameModule;
import com.openggf.game.sonic1.constants.Sonic1AnimationIds;
import com.openggf.game.sonic2.Sonic2GameModule;
import com.openggf.game.sonic2.constants.Sonic2AnimationIds;
import com.openggf.game.sonic3k.Sonic3kGameModule;
import com.openggf.game.sonic3k.constants.Sonic3kAnimationIds;
import com.openggf.game.soniccd.player.CdAnimationIds;
import com.openggf.game.soniccd.player.CdSonicAnimation;
import com.openggf.sprites.animation.ScriptedVelocityAnimationProfile;
import com.openggf.sprites.animation.SpriteAnimationEndAction;
import com.openggf.sprites.animation.SpriteAnimationScript;
import com.openggf.sprites.animation.SpriteAnimationSet;
import com.openggf.tests.TestablePlayableSprite;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import java.lang.reflect.Field;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Exhaustive non-ROM proofs for cross-game animation donation across all four
 * games (Sonic 1, Sonic 2, Sonic 3&amp;K, Sonic CD) and all playable characters.
 */
class TestCrossGameAnimationMatrix {

    @AfterEach
    void tearDown() {
        CrossGameFeatureProvider.getInstance().resetState();
        GameModuleRegistry.reset();
    }

    static Stream<Arguments> allDonorCharacterProfiles() {
        var s1 = new Sonic1GameModule().getDonorCapabilities();
        var s2 = new Sonic2GameModule().getDonorCapabilities();
        var s3k = new Sonic3kGameModule().getDonorCapabilities();
        return Stream.of(
                Arguments.of("S1 Sonic", s1.forPlayableCharacter(PlayerCharacter.SONIC_ALONE)),
                Arguments.of("S2 Sonic", s2.forPlayableCharacter(PlayerCharacter.SONIC_ALONE)),
                Arguments.of("S2 Tails", s2.forPlayableCharacter(PlayerCharacter.TAILS_ALONE)),
                Arguments.of("S3K Sonic", s3k.forPlayableCharacter(PlayerCharacter.SONIC_ALONE)),
                Arguments.of("S3K Tails", s3k.forPlayableCharacter(PlayerCharacter.TAILS_ALONE)),
                Arguments.of("S3K Knuckles", s3k.forPlayableCharacter(PlayerCharacter.KNUCKLES))
        );
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("allDonorCharacterProfiles")
    void everyCanonicalAnimationHasValidNonDummyFallback(String label, DonorCapabilities caps) {
        var fallbacks = caps.getAnimationFallbacks();
        var families = caps.getAnimationFamilies();
        assertFalse(families.isEmpty(), label + " must declare animation families");

        for (CanonicalAnimation anim : CanonicalAnimation.values()) {
            CanonicalAnimation fallback = fallbacks.get(anim);
            assertNotNull(fallback, label + " missing fallback entry for " + anim);
            int targetId = caps.resolveNativeId(fallback);
            assertTrue(targetId >= 0,
                    label + " fallback " + anim + " -> " + fallback + " failed resolveNativeId");
            var binding = families.get(targetId);
            assertNotNull(binding,
                    label + " fallback " + anim + " -> " + fallback + " (slot " + targetId + ") missing from families");
            assertNotNull(binding.family(),
                    label + " fallback " + anim + " -> " + fallback + " (slot " + targetId + ") points to N/A slot");
        }
    }

    @Test
    void sonicCdResolvesEveryCanonicalAnimationToValidCdSlot() {
        var cdFamilies = AnimationFamilies.load("/animation-families/cd.json");
        assertEquals(60, cdFamilies.size(), "cd.json covers all 60 Ani_Sonic entries ($00-$3B)");
        for (CanonicalAnimation anim : CanonicalAnimation.values()) {
            int resolved = CdAnimationIds.resolve(anim);
            assertTrue(resolved >= 0 && resolved < 60,
                    "CD resolve(" + anim + ") returned out-of-range slot " + resolved);
            assertNotNull(cdFamilies.get(resolved), "CD slot " + resolved + " missing from cd.json for " + anim);
        }
        // Regression checks for previously leaked / wrong slots in Sonic CD
        assertEquals(CdSonicAnimation.HANG.id(), CdAnimationIds.resolve(CanonicalAnimation.HANG2));
        assertEquals(CdSonicAnimation.HANG.id(), CdAnimationIds.resolve(CanonicalAnimation.TAILS_CARRIED));
        assertEquals(CdAnimationIds.HANG_POLE, CdAnimationIds.resolve(CanonicalAnimation.HANG_POLE));
        assertEquals(CdAnimationIds.STAND_ROTATE, CdAnimationIds.resolve(CanonicalAnimation.STAND_ROTATE));
        assertEquals(CdAnimationIds.PEELOUT, CdAnimationIds.resolve(CanonicalAnimation.PEELOUT));
        assertEquals(CdAnimationIds.BALANCE_BACKWARDS, CdAnimationIds.resolve(CanonicalAnimation.BALANCE3));
        assertEquals(CdAnimationIds.BALANCE_BACKWARDS, CdAnimationIds.resolve(CanonicalAnimation.BALANCE4));
        assertEquals(CdAnimationIds.GIVE_UP, CdAnimationIds.resolve(CanonicalAnimation.GIVE_UP));
        assertEquals(CdAnimationIds.RUN_3D, CdAnimationIds.resolve(CanonicalAnimation.RUN_3D));
        assertEquals(CdAnimationIds.ROLL_3D, CdAnimationIds.resolve(CanonicalAnimation.ROLL_3D));
        assertEquals(CdAnimationIds.FALL_AWAY, CdAnimationIds.resolve(CanonicalAnimation.FALL_AWAY));
        assertEquals(CdAnimationIds.GROW, CdAnimationIds.resolve(CanonicalAnimation.GROW));
        assertEquals(CdAnimationIds.SHRINK_MINI, CdAnimationIds.resolve(CanonicalAnimation.SHRINK_MINI));
        assertEquals(CdAnimationIds.BOOSTER, CdAnimationIds.resolve(CanonicalAnimation.BOOSTER));
        assertEquals(CdSonicAnimation.SLIDE.id(), CdAnimationIds.resolve(CanonicalAnimation.SLIDE));
        assertEquals(CdSonicAnimation.SLIDE.id(), CdAnimationIds.resolve(CanonicalAnimation.HURT_FALL));
        assertEquals(CdSonicAnimation.SLIDE.id(), CdAnimationIds.resolve(CanonicalAnimation.HURT_INTRO));
        assertEquals(CdSonicAnimation.BLANK.id(), CdAnimationIds.resolve(CanonicalAnimation.BLANK));
    }

    @Test
    void characterSpecificVocabulariesDoNotAliasWrongSlots() {
        var s2Tails = new Sonic2GameModule().getDonorCapabilities().forPlayableCharacter(PlayerCharacter.TAILS_ALONE);
        assertEquals(0x06, resolveThroughFallback(s2Tails, CanonicalAnimation.BALANCE2), "S2 Tails must not use Dummy3");
        assertEquals(0x06, resolveThroughFallback(s2Tails, CanonicalAnimation.BALANCE3), "S2 Tails must not use Dummy4");
        assertEquals(0x06, resolveThroughFallback(s2Tails, CanonicalAnimation.BALANCE4), "S2 Tails must not use Dummy5");
        assertEquals(0x05, resolveThroughFallback(s2Tails, CanonicalAnimation.SUPER_TRANSFORM), "S2 Tails must not use HaulAss");
        assertEquals(0x1C, resolveThroughFallback(s2Tails, CanonicalAnimation.BLANK), "S2 Tails BLANK must be 0x1C, not Dummy1");
        assertEquals(0x20, resolveThroughFallback(s2Tails, CanonicalAnimation.FLY));
        assertEquals(0x20, resolveThroughFallback(s2Tails, CanonicalAnimation.TAILS_FLY_ASCEND));

        var s3kTails = new Sonic3kGameModule().getDonorCapabilities().forPlayableCharacter(PlayerCharacter.TAILS_ALONE);
        assertEquals(0x06, resolveThroughFallback(s3kTails, CanonicalAnimation.BALANCE3), "S3K Tails must not use walk-copy 0x1D");
        assertEquals(0x06, resolveThroughFallback(s3kTails, CanonicalAnimation.BALANCE4), "S3K Tails must not use walk-copy 0x1E");
        assertEquals(0x11, resolveThroughFallback(s3kTails, CanonicalAnimation.TAILS_CARRIED), "S3K Tails must not use TAILS_FLY_CARRY 0x22");
        assertEquals(0x29, resolveThroughFallback(s3kTails, CanonicalAnimation.SUPER_TRANSFORM));
        assertEquals(0x20, resolveThroughFallback(s3kTails, CanonicalAnimation.TAILS_FLY));
        assertEquals(0x28, resolveThroughFallback(s3kTails, CanonicalAnimation.TAILS_SWIM_TIRED));

        var s3kKnux = new Sonic3kGameModule().getDonorCapabilities().forPlayableCharacter(PlayerCharacter.KNUCKLES);
        assertEquals(0x20, resolveThroughFallback(s3kKnux, CanonicalAnimation.GLIDE));
        assertEquals(0x21, resolveThroughFallback(s3kKnux, CanonicalAnimation.GLIDE_DROP));
        assertEquals(0x22, resolveThroughFallback(s3kKnux, CanonicalAnimation.GLIDE_LAND));
        assertEquals(0x23, resolveThroughFallback(s3kKnux, CanonicalAnimation.GLIDE_SLIDE));
        assertEquals(0x14, resolveThroughFallback(s3kKnux, CanonicalAnimation.TAILS_CARRIED), "Knuckles must not map TAILS_CARRIED to GLIDE_LAND");
        assertEquals(0x05, resolveThroughFallback(s3kKnux, CanonicalAnimation.BLINK), "Knuckles must not use copy-pasted Sonic BLINK 0x0A");
        assertEquals(0x05, resolveThroughFallback(s3kKnux, CanonicalAnimation.GET_UP), "Knuckles must not use copy-pasted Sonic GET_UP 0x0B");

        var s3kSonic = new Sonic3kGameModule().getDonorCapabilities().forPlayableCharacter(PlayerCharacter.SONIC_ALONE);
        assertEquals(0x15, resolveThroughFallback(s3kSonic, CanonicalAnimation.GET_AIR), "S3K Sonic GET_AIR must map to BUBBLE, not BLANK");
        assertEquals(0x19, resolveThroughFallback(s3kSonic, CanonicalAnimation.HURT_INTRO));
        assertEquals(0x22, resolveThroughFallback(s3kSonic, CanonicalAnimation.TAILS_CARRIED));
        assertEquals(0x10, resolveThroughFallback(s3kSonic, CanonicalAnimation.GLIDE_DROP), "S3K Sonic must not map GLIDE_DROP to LieDown 0x21");
        assertEquals(0x0F, resolveThroughFallback(s3kSonic, CanonicalAnimation.TAILS_SWIM), "S3K Sonic must not return out-of-range 0x25");
    }

    @Test
    void setForcedAnimationIdTranslatesUnderActiveDonationAndNeverLeaksHostIds() throws Exception {
        // Host = S3K, Donor = S1 (S1 only has scripts 0x00..0x1E)
        GameModuleRegistry.setCurrent(new Sonic3kGameModule());
        var provider = CrossGameFeatureProvider.getInstance();
        setField(provider, "active", true);
        setField(provider, "donorGameId", GameId.S1);
        setField(provider, "donorCapabilities", new Sonic1GameModule().getDonorCapabilities());

        var s1Set = new SpriteAnimationSet();
        for (int i = 0; i <= 0x1E; i++) {
            s1Set.addScript(i, new SpriteAnimationScript(5, List.of(1), SpriteAnimationEndAction.LOOP, 0));
        }

        var sprite = new TestablePlayableSprite("sonic", (short) 0, (short) 0);
        sprite.setAnimationSet(s1Set);

        // S3K VICTORY (0x13) must translate to S1 WAIT (0x05), NOT S1 LEAP2 (0x13)
        sprite.setForcedAnimationId(Sonic3kAnimationIds.VICTORY);
        assertEquals(Sonic1AnimationIds.WAIT.id(), sprite.getForcedAnimationId());

        // S3K HANG2 (0x14) must translate to S1 HANG (0x11), NOT S1 SURF (0x14)
        sprite.setForcedAnimationId(Sonic3kAnimationIds.HANG2);
        assertEquals(Sonic1AnimationIds.HANG.id(), sprite.getForcedAnimationId());

        // S3K GLIDE_DROP (0x21) must translate to S1 SPRING (0x10), NOT missing slot 0x21
        sprite.setForcedAnimationId(Sonic3kAnimationIds.GLIDE_DROP);
        assertEquals(Sonic1AnimationIds.SPRING.id(), sprite.getForcedAnimationId());

        // S3K TAILS_CARRIED (0x22) must translate to S1 HANG (0x11), NOT missing slot 0x22
        sprite.setForcedAnimationId(Sonic3kAnimationIds.TAILS_CARRIED);
        assertEquals(Sonic1AnimationIds.HANG.id(), sprite.getForcedAnimationId());

        // Every CanonicalAnimation resolves to an existing script in S1's set
        for (CanonicalAnimation anim : CanonicalAnimation.values()) {
            int resolved = sprite.resolveAnimationId(anim);
            assertTrue(resolved >= 0, "Unresolved canonical animation " + anim);
            assertNotNull(s1Set.getScript(resolved),
                    "Canonical animation " + anim + " leaked non-existent slot 0x" + Integer.toHexString(resolved));
        }
    }

    @Test
    void adaptSuperAnimationSetPreservesSuperWaitAndBalanceAndMergesFamilyScripts() throws Exception {
        var provider = CrossGameFeatureProvider.getInstance();
        setField(provider, "active", true);
        setField(provider, "donorGameId", GameId.S3K);
        setField(provider, "donorCapabilities", new Sonic3kGameModule().getDonorCapabilities());

        @SuppressWarnings("unchecked")
        var familyIds = (Map<CanonicalAnimation, Integer>) getField(provider, "familyAnimationIds");
        int waitFamilyId = 0x200 + CanonicalAnimation.WAIT.ordinal();
        int balanceFamilyId = 0x200 + CanonicalAnimation.BALANCE.ordinal();
        int hurtFamilyId = 0x200 + CanonicalAnimation.HURT.ordinal();
        familyIds.put(CanonicalAnimation.WAIT, waitFamilyId);
        familyIds.put(CanonicalAnimation.BALANCE, balanceFamilyId);
        familyIds.put(CanonicalAnimation.HURT, hurtFamilyId);

        var normalWait = new SpriteAnimationScript(5, List.of(0xBA), SpriteAnimationEndAction.LOOP, 0);
        var normalBalance = new SpriteAnimationScript(7, List.of(0xA4), SpriteAnimationEndAction.LOOP, 0);
        var familyHurt = new SpriteAnimationScript(3, List.of(0x8D), SpriteAnimationEndAction.LOOP, 0);

        var normalSet = new SpriteAnimationSet();
        normalSet.addScript(0x05, normalWait);
        normalSet.addScript(0x06, normalBalance);
        normalSet.addScript(waitFamilyId, normalWait);
        normalSet.addScript(balanceFamilyId, normalBalance);
        normalSet.addScript(hurtFamilyId, familyHurt);

        var superWait = new SpriteAnimationScript(7, List.of(0xBA, 0xBB), SpriteAnimationEndAction.LOOP, 0);
        var superBalance = new SpriteAnimationScript(9, List.of(0xA1, 0xA2, 0xA3), SpriteAnimationEndAction.LOOP, 0);
        var superSet = new SpriteAnimationSet();
        superSet.addScript(0x05, superWait);
        superSet.addScript(0x06, superBalance);

        var adapted = CrossGameFeatureInternalAccess.adaptSuperAnimationSet(provider, superSet, normalSet);
        assertSame(superWait, adapted.getScript(waitFamilyId), "Super WAIT must replace normal WAIT family script");
        assertSame(superBalance, adapted.getScript(balanceFamilyId), "Super BALANCE must replace normal BALANCE family script");
        assertSame(familyHurt, adapted.getScript(hurtFamilyId), "Non-super family scripts must remain accessible while Super");
    }

    private static int resolveThroughFallback(DonorCapabilities caps, CanonicalAnimation anim) {
        int direct = caps.resolveNativeId(anim);
        if (direct >= 0) return direct;
        CanonicalAnimation fb = caps.getAnimationFallbacks().get(anim);
        return fb == null ? -1 : caps.resolveNativeId(fb);
    }

    private static void setField(Object target, String name, Object value) throws Exception {
        Field f = CrossGameFeatureProvider.class.getDeclaredField(name);
        f.setAccessible(true);
        f.set(target, value);
    }

    private static Object getField(Object target, String name) throws Exception {
        Field f = CrossGameFeatureProvider.class.getDeclaredField(name);
        f.setAccessible(true);
        return f.get(target);
    }
}
