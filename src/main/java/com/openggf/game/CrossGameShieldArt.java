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
            public int shieldOwnerBanksRequired(int privateInstaShieldSidekicks, int shareableInstaShieldFollowers,
                                                boolean humanMain, boolean mainInstaShield) {
                return donor.instaShieldOwnerBanksRequired(privateInstaShieldSidekicks, shareableInstaShieldFollowers,
                        humanMain, mainInstaShield);
            }

            @Override
            public void admitShieldOwners(java.util.Set<com.openggf.sprites.playable.AbstractPlayableSprite>
                                                  shareableInstaShieldFollowers) {
                donor.admitInstaShieldOwners(shareableInstaShieldFollowers);
            }
        };
    }
}
