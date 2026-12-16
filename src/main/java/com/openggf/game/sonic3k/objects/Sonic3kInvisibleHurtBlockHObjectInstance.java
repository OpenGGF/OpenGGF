package com.openggf.game.sonic3k.objects;

import com.openggf.game.DamageCause;
import com.openggf.game.PlayableEntity;
import com.openggf.game.ShieldType;
import com.openggf.level.objects.ObjectSpawn;
import com.openggf.level.objects.ObjectVisualFacing;
import com.openggf.level.objects.SolidContact;
import com.openggf.level.objects.SolidObjectListener;

/**
 * Object 0x6A - InvisibleHurtBlockH (Sonic 3 & Knuckles).
 * <p>
 * Uses the same invisible solid collision as object 0x28, but applies normal
 * hurt handling on one face selected by the placement flip bits:
 * <ul>
 *   <li>no flips: top face only (standing contact)</li>
 *   <li>x-flip: side face only (swapped d6 bits 0/1 in the ROM)</li>
 *   <li>y-flip: bottom face only (swapped d6 bits 2/3 in the ROM)</li>
 * </ul>
 * <p>
 * <p>
 * {@code sub_1F58C} gates the hurt on {@code shield_reaction(a0) & $73 & shield_reaction(a1)}.
 * For a player slot that second byte is {@code status_secondary} (both are offset {@code $2B}), so
 * the mask names which power-up makes the block harmless. The plain block sets no bit and is never
 * skipped; {@code Obj_InvisibleLavaBlock} sets bit 4 (fire shield) and
 * {@code Obj_InvisibleShockBlock} bit 5 (lightning shield) before falling into this routine.
 * <p>
 * ROM: Obj_InvisibleHurtBlockHorizontal (sonic3k.asm:43313-43343) selects a hurt face.
 * Both loc_1F45E (sonic3k.asm:43345-43368) and loc_1F528 (sonic3k.asm:43425-43448)
 * call the shared damage check after resolving the solid.
 */
public class Sonic3kInvisibleHurtBlockHObjectInstance extends Sonic3kInvisibleBlockObjectInstance implements SolidObjectListener, ObjectVisualFacing.NonDirectional {

    // The native hurt/solid face selector belongs to invisible collision geometry, not a facing performer.

    /** {@code Status_FireShield}: {@code bset #4,shield_reaction(a0)} in {@code Obj_InvisibleLavaBlock}. */
    public static final int REACTION_FIRE_SHIELD = 1 << 4;

    /** Obj_InvisibleShockBlock: bset #5,shield_reaction(a0) (sonic3k.asm:43305). */
    public static final int REACTION_LIGHTNING_SHIELD = 1 << 5;

    /** The reaction bits this block sets, already masked by {@code sub_1F58C}'s {@code andi.b #$73}. */
    // Not final: the rewind coverage guard captures scalar object fields generically.
    private int shieldReactionBits;

    public Sonic3kInvisibleHurtBlockHObjectInstance(ObjectSpawn spawn) {
        this(spawn, "InvisibleHurtBlockH", 0);
    }

    protected Sonic3kInvisibleHurtBlockHObjectInstance(ObjectSpawn spawn, String name,
                                                       int shieldReactionBits) {
        super(spawn, name);
        this.shieldReactionBits = shieldReactionBits & SHIELD_REACTION_MASK;
    }

    /** {@code andi.b #$73,d0}: any shield or invincibility bit of {@code status_secondary}. */
    private static final int SHIELD_REACTION_MASK = 0x73;

    @Override
    public void onSolidContact(PlayableEntity playerEntity, SolidContact contact, int frameCounter) {
        if (playerEntity == null || !isActiveHurtFace(contact)) {
            return;
        }

        // sub_1F58C: skip the whole hurt when the player's own reaction byte answers this block's.
        if (isImmune(playerEntity)) {
            return;
        }

        // All three faces reach sub_1F58C (sonic3k.asm:43467-43476), then sub_24280.
        S3kSolidContactDamage.hurt(services(), playerEntity, getX(), damageCause(), frameCounter);
    }

    /**
     * {@code move.b shield_reaction(a0),d0 / andi.b #$73,d0 / and.b shield_reaction(a1),d0 / bne}.
     * This block tests only its own shield bit. The shared damage check handles invincibility.
     */
    private boolean isImmune(PlayableEntity player) {
        if (shieldReactionBits == 0) {
            return false;
        }
        return (shieldReactionBits & playerShieldReactionBits(player)) != 0;
    }

    /** The player's {@code status_secondary} shield bits, which share offset {@code $2B}. */
    private static int playerShieldReactionBits(PlayableEntity player) {
        if (!player.hasShield() || player.getShieldType() == null) {
            return 0;
        }
        return switch (player.getShieldType()) {
            case FIRE -> REACTION_FIRE_SHIELD;
            case LIGHTNING -> REACTION_LIGHTNING_SHIELD;
            default -> 0;
        };
    }

    /**
     * The engine's damage-cause equivalent of the reaction bit, so the shared hurt path applies the
     * same elemental-shield rules a donor roster may narrow.
     */
    private DamageCause damageCause() {
        return (shieldReactionBits & REACTION_FIRE_SHIELD) != 0 ? DamageCause.FIRE : DamageCause.NORMAL;
    }

    private boolean isActiveHurtFace(SolidContact contact) {
        int renderFlags = spawn.renderFlags() & 0x03;
        if ((renderFlags & 0x01) != 0) {
            return contact.touchSide();
        }
        if ((renderFlags & 0x02) != 0) {
            return contact.touchBottom();
        }
        return contact.standing();
    }
}
