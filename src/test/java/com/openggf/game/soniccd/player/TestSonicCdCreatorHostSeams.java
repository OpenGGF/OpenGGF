package com.openggf.game.soniccd.player;

import com.openggf.game.CanonicalAnimation;
import com.openggf.game.CharacterDefinition;
import com.openggf.game.CharacterKey;
import com.openggf.game.PlayableCharacterRegistry;
import com.openggf.game.PlayerCharacter;
import com.openggf.game.internal.PlayerStageRoutines;
import com.openggf.game.sonic1.Sonic1GameModule;
import com.openggf.game.soniccd.SonicCdGameModule;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.sprites.playable.SecondaryAbility;
import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.*;

/** Sonic CD's host seams for characters other than CD Sonic; ROM-free. */
class TestSonicCdCreatorHostSeams {
    @Test
    void theDiscHostDeclaresItsNativeAnimationVocabulary() {
        var host = new SonicCdGameModule().getDonorCapabilities();
        assertNotNull(host, "creator sheets bind to the host's native scripts");
        assertEquals(Set.of(PlayerCharacter.SONIC_ALONE), host.getPlayableCharacters());
        assertEquals(CdAnimationIds.PEELOUT, host.resolveNativeId(CanonicalAnimation.PEELOUT));
        assertEquals(CdAnimationIds.resolve(CanonicalAnimation.WALK), host.resolveNativeId(CanonicalAnimation.WALK));
        assertEquals(CanonicalAnimation.PEELOUT, host.getAnimationFallbacks().get(CanonicalAnimation.PEELOUT));
    }

    @Test
    void timedChargeHostsOfferTheSpinDash() {
        var key = CharacterKey.mod("creator", "runner");
        var registry = PlayableCharacterRegistry.empty().register(key, new CharacterDefinition(key, "Runner",
                mock(CharacterDefinition.PlayableFactory.class), null, PlayerCharacter.SONIC_ALONE,
                SecondaryAbility.NONE, false, mock(CharacterDefinition.ArtSupplier.class), null,
                Set.of(CharacterDefinition.MovementAbility.SPINDASH)));
        // Sonic CD's .CheckSpindash is a timed charge (spindashEnabled false, timedChargeMoves true).
        assertTrue(registry.movementAbilities(key, new SonicCdGameModule())
                .contains(CharacterDefinition.MovementAbility.SPINDASH));
        assertFalse(registry.movementAbilities(key, new Sonic1GameModule())
                .contains(CharacterDefinition.MovementAbility.SPINDASH));
    }

    @Test
    void onlyCdSonicsOwnSheetGivesUp() {
        var creator = idlePlayer(CharacterKey.mod("creator", "runner"));
        var boredom = new CdBoredom();
        boredom.restore(CdBoredom.GIVE_UP_V_INTS);
        assertEquals(PlayerStageRoutines.GroundMode.NORMAL, boredom.groundMode(creator, false));
        verify(creator, never()).setAnimationId(anyInt());
        verify(creator, never()).currentAudioManager();
        assertFalse(CdBoredom.givingUp(creator));

        var sonic = idlePlayer(CharacterKey.builtin("sonic"));
        boredom.restore(CdBoredom.GIVE_UP_V_INTS);
        boredom.groundMode(sonic, false);
        verify(sonic).setAnimationId(CdAnimationIds.GIVE_UP);
    }

    private static AbstractPlayableSprite idlePlayer(CharacterKey key) {
        var player = mock(AbstractPlayableSprite.class);
        when(player.characterKey()).thenReturn(key);
        when(player.getAnimationId()).thenReturn(CdBoredom.IDLE_ANIMATION);
        return player;
    }
}
