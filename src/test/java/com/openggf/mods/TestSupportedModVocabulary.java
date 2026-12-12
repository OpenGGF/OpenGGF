package com.openggf.mods;

import com.openggf.audio.GameMusic;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.control.InputActionMasks;
import com.openggf.control.PlayerInputState;
import com.openggf.game.patch.PatchContext;
import com.openggf.game.rules.GameRules;
import com.openggf.game.rules.PowerUpRules;
import com.openggf.game.sonic1.audio.Sonic1AudioProfile;
import com.openggf.game.sonic1.audio.Sonic1Music;
import com.openggf.game.sonic2.audio.Sonic2AudioProfile;
import com.openggf.game.sonic2.audio.Sonic2Music;
import com.openggf.game.sonic3k.audio.Sonic3kAudioProfile;
import com.openggf.game.sonic3k.audio.Sonic3kMusic;
import com.openggf.sprites.animation.ScriptedVelocityAnimationProfile;
import com.openggf.sprites.animation.SpriteAnimationProfile;
import com.openggf.sprites.animation.VelocityAnimationEdit;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import org.junit.jupiter.api.Test;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;

class TestSupportedModVocabulary {

    @Test
    void playerInputStateActionQueriesAndImmutableEdits() {
        PlayerInputState raw = PlayerInputState.of(
                AbstractPlayableSprite.INPUT_RIGHT,
                AbstractPlayableSprite.INPUT_RIGHT,
                InputActionMasks.ACTION_A | InputActionMasks.ACTION_B,
                InputActionMasks.ACTION_B,
                false,
                true);

        assertTrue(raw.actionHeld(PlayerInputState.Action.A));
        assertTrue(raw.actionHeld(PlayerInputState.Action.B));
        assertFalse(raw.actionHeld(PlayerInputState.Action.C));
        assertFalse(raw.actionPressed(PlayerInputState.Action.A));
        assertTrue(raw.actionPressed(PlayerInputState.Action.B));

        PlayerInputState withoutB = raw.withoutActions(PlayerInputState.Action.B);
        assertTrue(withoutB.actionHeld(PlayerInputState.Action.A));
        assertFalse(withoutB.actionHeld(PlayerInputState.Action.B));
        assertFalse(withoutB.actionPressed(PlayerInputState.Action.B));
        assertNotEquals(0, withoutB.heldMask() & AbstractPlayableSprite.INPUT_JUMP);
        assertEquals(0, withoutB.pressedMask() & AbstractPlayableSprite.INPUT_JUMP);
        assertTrue(withoutB.startPressed());

        PlayerInputState withoutAll = withoutB.withoutActions(PlayerInputState.Action.A);
        assertEquals(0, withoutAll.heldMask() & AbstractPlayableSprite.INPUT_JUMP);
        assertNotEquals(0, withoutAll.heldMask() & AbstractPlayableSprite.INPUT_RIGHT);

        PlayerInputState withC = PlayerInputState.neutral().withAction(PlayerInputState.Action.C, true, true);
        assertTrue(withC.actionHeld(PlayerInputState.Action.C));
        assertTrue(withC.actionPressed(PlayerInputState.Action.C));
        assertNotEquals(0, withC.heldMask() & AbstractPlayableSprite.INPUT_JUMP);
        assertNotEquals(0, withC.pressedMask() & AbstractPlayableSprite.INPUT_JUMP);
    }

    @Test
    void gameMusicMapsBossFinalBossAndEndingAcrossCartridgeProfiles() {
        var s1 = new Sonic1AudioProfile();
        assertEquals(Sonic1Music.BOSS.id, s1.getMusicMap().get(GameMusic.BOSS));
        assertEquals(Sonic1Music.ENDING.id, s1.getMusicMap().get(GameMusic.ENDING));

        var s2 = new Sonic2AudioProfile();
        assertEquals(Sonic2Music.BOSS.id, s2.getMusicMap().get(GameMusic.BOSS));
        assertEquals(Sonic2Music.FINAL_BOSS.id, s2.getMusicMap().get(GameMusic.FINAL_BOSS));
        assertEquals(Sonic2Music.ENDING.id, s2.getMusicMap().get(GameMusic.ENDING));

        var s3k = new Sonic3kAudioProfile();
        assertEquals(Sonic3kMusic.BOSS.id, s3k.getMusicMap().get(GameMusic.BOSS));
        assertEquals(Sonic3kMusic.FINAL_BOSS.id, s3k.getMusicMap().get(GameMusic.FINAL_BOSS));
        assertEquals(Sonic3kMusic.ENDING.id, s3k.getMusicMap().get(GameMusic.ENDING));
    }

    @Test
    void gameRulesWithPowerUpPreservesOtherComponents() {
        GameRules base = GameRules.SONIC_3K;
        PowerUpRules p = base.powerUp();
        PowerUpRules custom = new PowerUpRules(
                p.shieldObjectFixedSlotIndex(),
                p.invincibilityStarsFixedSlotIndex(),
                p.waterSplashFixedSlotIndex(),
                p.superStarsFixedSlotIndex(),
                p.speedShoesTimerDecimation(),
                p.fixedSkidDustAllocatesAfterDynamicObjectPass(),
                p.waterSplashUsesFixedDustObject(),
                p.primaryFixedDustSlotIndex(),
                p.secondaryFixedDustSlotIndex(),
                false,
                1);

        GameRules updated = base.withPowerUp(custom);
        assertEquals(custom, updated.powerUp());
        assertEquals(base.dynamicArtDmaService(), updated.dynamicArtDmaService());
        assertEquals(base.paletteWhiteFade(), updated.paletteWhiteFade());
        assertEquals(base.playerMovement(), updated.playerMovement());
        assertEquals(base.collision(), updated.collision());
    }

    @Test
    void spriteAnimationProfileVelocityEditIsImmutableAndOptional() {
        SpriteAnimationProfile custom = (sprite, frameCounter, frameCount) -> 0;
        assertEquals(Optional.empty(), custom.withVelocityAnimation(new VelocityAnimationEdit(0x400)));

        var scripted = new ScriptedVelocityAnimationProfile().setRunSpeedThreshold(0x600);
        SpriteAnimationProfile updated = scripted.withVelocityAnimation(new VelocityAnimationEdit(0x400))
                .orElseThrow();
        assertInstanceOf(ScriptedVelocityAnimationProfile.class, updated);
        assertEquals(0x600, scripted.getRunSpeedThreshold());
        assertEquals(0x400, ((ScriptedVelocityAnimationProfile) updated).getRunSpeedThreshold());
        assertSame(scripted, scripted.withVelocityAnimation(new VelocityAnimationEdit(0x600)).orElseThrow());
    }

    @Test
    void patchContextDetectModuleReturnsEmptyForNullRom() {
        PatchContext context = new PatchContext(
                rom -> { throw new UnsupportedOperationException(); },
                SonicConfigurationService.getInstance());
        assertEquals(Optional.empty(), context.detectModule(null));
    }
}
