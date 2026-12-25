package com.openggf.game.sonic3k;

import com.openggf.game.CrossGameFeatureInternalAccess;
import com.openggf.game.CharacterKey;
import com.openggf.game.PhysicsModifiers;
import com.openggf.game.PhysicsProfile;
import com.openggf.game.PhysicsProvider;
import com.openggf.game.internal.NativePlayerSpeedPolicy;
import com.openggf.game.internal.PlayerStageRoutines;
import com.openggf.game.session.WorldSession;
import com.openggf.game.session.WorldSessionPolicyAccess;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.sprites.playable.Knuckles;
import com.openggf.sprites.playable.PlayableSpriteInternalAccess;
import com.openggf.sprites.playable.Sonic;
import com.openggf.sprites.playable.SuperStateController;
import com.openggf.sprites.playable.Tails;

/**
 * Physics provider for Sonic 3 &amp; Knuckles.
 * Returns character-specific profiles; spindash is enabled.
 *
 * <p>Normal single-player mode uses the same base constants as S2 ($600/$C/$80).
 * The {@code Character_Speeds} table (sonic3k.asm:202408) is only used in
 * Competition mode ({@code Sonic2P_Index}, line 21457); it is NOT loaded
 * during normal single-player init.
 */
public class Sonic3kPhysicsProvider implements PhysicsProvider, NativePlayerSpeedPolicy, PlayerStageRoutines {

    @Override
    public boolean allowsGlideMovement(AbstractPlayableSprite player) {
        // Knux_Modes dispatches on Status_Roll before testing double_jump_flag.
        // Knux_Spin_Freespace bypasses Knux_Glide_Freespace even when a launch
        // interrupts a wall climb and leaves that byte intact
        // (sonic3k.asm:30509-30513,30698-30703,31798-31811).
        return !player.getRolling();
    }

    @Override
    public boolean fallFromGlideUsesGlideProbes() {
        // Knuckles_Fall_From_Glide calls Knux_DoLevelCollision_CheckRet.
        // A wall clears x_vel without copying y_vel to ground_vel
        // (sonic3k.asm:30935-30956,32665-32854).
        return true;
    }

    @Override
    public boolean locksCameraOnDeadPlayerDispatch() {
        // Kill_Character (sonic3k.asm:21172-21195) enters routine 6. Its later
        // sub_123C2 dispatch (sonic3k.asm:24578-24588) writes Scroll_lock.
        return true;
    }

    // Cache character type for modifier resolution
    private String lastCharacterType = "sonic";

    @Override
    public boolean supports(AbstractPlayableSprite player, WorldSession world) {
        if (getClass() != Sonic3kPhysicsProvider.class
                || CrossGameFeatureInternalAccess.movesFor(player) != null
                || world.rootGameModule().getClass() != Sonic3kGameModule.class
                || world.getGameModule().getClass() != Sonic3kGameModule.class
                || WorldSessionPolicyAccess.hasPolicies(world)) {
            return false;
        }
        PhysicsProfile profile = player.getPhysicsProfile();
        return switch (player) {
            case Sonic sonic when sonic.getClass() == Sonic.class && CharacterKey.SONIC.equals(sonic.characterKey()) ->
                    profile == PhysicsProfile.SONIC_2_SONIC || profile == PhysicsProfile.SONIC_3K_SONIC_INIT
                    || profile == PhysicsProfile.SONIC_3K_SUPER_SONIC;
            case Tails tails when tails.getClass() == Tails.class && CharacterKey.TAILS.equals(tails.characterKey()) ->
                    profile == PhysicsProfile.SONIC_2_TAILS || profile == PhysicsProfile.SONIC_3K_TAILS_INIT
                    || profile == PhysicsProfile.SONIC_3K_SUPER_TAILS;
            case Knuckles knuckles when knuckles.getClass() == Knuckles.class
                    && CharacterKey.KNUCKLES.equals(knuckles.characterKey()) ->
                    profile == PhysicsProfile.SONIC_3K_KNUCKLES || profile == PhysicsProfile.SONIC_3K_SUPER_KNUCKLES;
            default -> false;
        };
    }

    @Override
    public void initialize(AbstractPlayableSprite player) {
        // Sonic_Init (sonic3k.asm:21950-21952), Tails_Init (sonic3k.asm:26153-26155)
        // and Knuckles_Init (sonic3k.asm:30401-30403) publish the normal dry bank.
        PlayableSpriteInternalAccess.publishNativeSpeedWords(player, 0x600, 0xC, 0x80);
    }

    @Override
    public void giveSpeedShoes(AbstractPlayableSprite player) {
        // Monitor_Give_SpeedShoes (sonic3k.asm:40860-40877) overwrites all
        // three speed words even when the player is already powered.
        PlayableSpriteInternalAccess.publishNativeSpeedWords(player, 0xC00, 0x18, 0x80);
    }

    @Override
    public void waterEdge(AbstractPlayableSprite player, boolean underwater) {
        // Sonic_InWater (sonic3k.asm:22261-22268); Tails_Water
        // (sonic3k.asm:27480-27487); Knuckles' loc_166F6 body
        // (sonic3k.asm:30601-30608). Each edge replaces the previous monitor bank.
        publishCharacterSpeedWords(player, underwater);
    }

    @Override
    public void expireSpeedShoes(AbstractPlayableSprite player) {
        // Sonic_ChkShoes (sonic3k.asm:22103-22125), loc_1394E
        // (sonic3k.asm:26348-26370), loc_1669A (sonic3k.asm:30548-30568).
        // Expiry writes the dry values regardless of current water status.
        publishCharacterSpeedWords(player, false);
    }

    private static void publishCharacterSpeedWords(AbstractPlayableSprite player, boolean underwater) {
        if (player.isSuperSonic()) {
            if (player instanceof Sonic) {
                PlayableSpriteInternalAccess.publishNativeSpeedWords(player,
                        underwater ? 0x500 : 0xA00, underwater ? 0x18 : 0x30, underwater ? 0x80 : 0x100);
            } else {
                PlayableSpriteInternalAccess.publishNativeSpeedWords(player,
                        underwater ? 0x400 : 0x800, underwater ? 0xC : 0x18, underwater ? 0x60 : 0xC0);
            }
        } else {
            PlayableSpriteInternalAccess.publishNativeSpeedWords(player,
                    underwater ? 0x300 : 0x600, underwater ? 6 : 0xC, underwater ? 0x40 : 0x80);
        }
    }

    @Override
    public short neutralGroundFriction(AbstractPlayableSprite player, short acceleration) {
        // Powered friction uses $C at loc_112FC (sonic3k.asm:22708-22711),
        // loc_14B26 (27958-27961) and loc_1732E (31986-31989).
        return player.isSuperSonic() ? (short) 0xC : acceleration;
    }

    @Override
    public boolean ownsProfileInstallation(SuperStateController controller) {
        // S3K's existing transform and revert callbacks replace the current
        // bank through a profile change. Rewind restores speed words separately.
        return false;
    }

    @Override
    public PhysicsProfile getProfile(String characterType) {
        lastCharacterType = characterType;
        if ("tails".equalsIgnoreCase(characterType)) {
            return PhysicsProfile.SONIC_2_TAILS;
        }
        if ("knuckles".equalsIgnoreCase(characterType)) {
            // ROM: Knux_Jump (sonic3k.asm:32494) move.w #$600,d2 — lower jump than Sonic
            return PhysicsProfile.SONIC_3K_KNUCKLES;
        }
        return PhysicsProfile.SONIC_2_SONIC;
    }

    @Override
    public PhysicsModifiers getModifiers() {
        if ("knuckles".equalsIgnoreCase(lastCharacterType)) {
            return PhysicsModifiers.KNUCKLES;
        }
        return PhysicsModifiers.STANDARD;
    }
}
