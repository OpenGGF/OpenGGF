package com.openggf.sprites.render;

/**
 * Internal capability of an art owner that gives shielded playables their own
 * {@link ShieldPatternBanks} owner bank. Team admission asks every active source so
 * a team that could exhaust {@link ShieldPatternBanks#OWNER_BANK_CAPACITY} is refused
 * at launch rather than when a follower first shows a shield.
 */
public interface ShieldOwnerBankSource {
    /**
     * Owner banks this source could need for a team; zero when it has no per-owner shield art.
     *
     * @param instaShieldSidekicks CPU sidekicks whose secondary ability is the insta-shield
     *                             (sidekicks never hold elemental or monitor shields)
     * @param humanMain            whether the main player is human-controlled (only a human
     *                             owner may share the native shield bank)
     * @param mainInstaShield      whether the main player's secondary ability is the insta-shield
     */
    int shieldOwnerBanksRequired(int instaShieldSidekicks, boolean humanMain, boolean mainInstaShield);
}
