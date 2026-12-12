package com.openggf.sprites.playable;

import com.openggf.sprites.managers.SpinDashState;

/** The hurt routine's state and knockback writes, shared by native hurts and mod SURVIVE knockback. */
final class PlayableHurtMotion {
    private PlayableHurtMotion() {
    }

    /** {@code grantInvulnerability} is false only for mod SURVIVE edits, which set recovery frames themselves. */
    static void apply(AbstractPlayableSprite s, int sourceX, boolean grantInvulnerability) {
        s.hurt = true;
        s.doubleJumpFlag = 0;
        s.doubleJumpProperty = 0;
        s.objectMappingFrameControl = false;
        s.abilityMappingFrameControl = false;
        s.forcedAnimationId = -1;
        if (grantInvulnerability) {
            s.setInvulnerableFrames(0x78); // Set invulnerability immediately (ROM: s2.asm line 84954)
        }
        s.setSpringing(0);
        SpinDashState.cancelCharge(s);

        // ROM: Sonic_ResetOnFloor adjusts Y when transitioning from rolling to standing.
        // s1.asm: "subq.w #5,obY(a0)" — subtracts radius diff from y_pos word only,
        // preserving the subpixel fraction. This keeps feet at the same position when
        // yRadius changes from 14 (rolling) to 19 (standing).
        //
        // Use setY() (not setCentreY) to modify only yPixel and preserve ySubpixel,
        // matching the ROM's word-only modification. getRollHeightAdjustment() returns
        // the full height difference (e.g. 10 for Sonic), which when subtracted from
        // yPixel produces the same centreY shift as the ROM's radius-based subtraction.
        // S3K HurtCharacter calls Player_TouchFloor, whose Tails branch
        // restores default radii before testing Status_Roll. S2's 1P sidekick
        // hurt path instead branches to Hurt_Sidekick and preserves a split
        // status/radius state (observed by the HTZ2 trace). Keep that ROM
        // distinction in the movement profile rather than a game-name branch.
        PlayableHurtRadiusTransition.apply(s);

        s.setCrouching(false);
        // HurtCharacter calls the reset-on-floor tail before setting InAir;
        // that reset clears Status_Push, Status_RollJump, and jumping
        // while leaving Status_OnObj to solids (S1 Sonic ReactToItem.asm:390-392;
        // S2 s2.asm:85468-85471, 41033-41037; S3K sonic3k.asm:21126-21129,
        // 24365-24369).
        s.setPushing(false);
        s.setRollingJump(false);
        s.setJumping(false);
        s.setAir(true);
        s.setGSpeed((short) 0);
        int dir = (s.getCentreX() >= sourceX) ? 1 : -1;
        // ROM s2.asm lines 84936-84941: knockback is halved underwater
        if (s.inWater) {
            s.setXSpeed((short) (0x100 * dir));
            s.setYSpeed((short) -0x200);
        } else {
            s.setXSpeed((short) (0x200 * dir));
            s.setYSpeed((short) -0x400);
        }
    }
}
