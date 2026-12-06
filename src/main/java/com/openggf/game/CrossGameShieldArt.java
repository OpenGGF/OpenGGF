package com.openggf.game;

import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.sprites.render.PlayerSpriteRenderer;

/** Internal runtime access to donor-owned shield playback, outside the creator API. */
public final class CrossGameShieldArt {
    private CrossGameShieldArt() { }

    public static PlayerSpriteRenderer renderer(CrossGameFeatureProvider donor, AbstractPlayableSprite owner) {
        return donor.getOwnedInstaShieldRenderer(owner);
    }

    /** The donor's per-owner insta-shield banks, for team admission. */
    public static com.openggf.sprites.render.ShieldOwnerBankSource ownerBanks(CrossGameFeatureProvider donor) {
        return new com.openggf.sprites.render.ShieldOwnerBankSource() {
            @Override
            public int shieldOwnerBanksRequired(int privateInstaShieldSidekicks, boolean sharedInstaShieldFollowers,
                                                boolean humanMain, boolean mainInstaShield) {
                return donor.instaShieldOwnerBanksRequired(privateInstaShieldSidekicks, sharedInstaShieldFollowers,
                        humanMain, mainInstaShield);
            }

            @Override
            public void releaseShieldOwnerBanks() {
                donor.releaseInstaShieldOwnerBanks();
            }
        };
    }
}
