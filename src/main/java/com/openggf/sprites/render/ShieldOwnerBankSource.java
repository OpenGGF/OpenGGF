package com.openggf.sprites.render;

/**
 * Internal capability of an art owner that gives shielded playables their own
 * {@link ShieldPatternBanks} owner bank. Team admission asks every active source so
 * a team that could exhaust {@link ShieldPatternBanks#OWNER_BANK_CAPACITY} is refused
 * at launch rather than when a follower first shows a shield, then records the team with
 * {@link #admitShieldOwners}. The main player and the first sidekick always claim private
 * owner banks; later followers share tiles when that takes fewer banks.
 */
public interface ShieldOwnerBankSource {
    /**
     * Owner banks this source could need for a team; zero when it has no per-owner shield art.
     * See {@link ShieldPatternBanks#ownerBanksRequired}.
     *
     * @param privateInstaShieldSidekicks   insta-shield CPU sidekicks that always keep a bank
     *                                      (the first sidekick, or one whose bank a native
     *                                      owner models; sidekicks never hold elemental or
     *                                      monitor shields)
     * @param shareableInstaShieldFollowers the other insta-shield sidekicks, which share
     *                                      tiles when that takes fewer banks
     * @param humanMain                     whether the main player is human-controlled (only
     *                                      a human owner may share the native shield bank)
     * @param mainInstaShield               whether the main player's secondary ability is the
     *                                      insta-shield
     */
    int shieldOwnerBanksRequired(int privateInstaShieldSidekicks, int shareableInstaShieldFollowers,
                                 boolean humanMain, boolean mainInstaShield);

    /**
     * Releases every owner bank and records the admitted team's shareable insta-shield
     * followers (the {@code shareableInstaShieldFollowers} admission counted). Banks are keyed
     * by sprite identity, and admission counts only the team being initialized, so each
     * team-art initialization releases the owners of earlier teams. Shield objects fetch their
     * renderer on every update and draw, so current owners rebind on their next frame.
     */
    void admitShieldOwners(java.util.Set<com.openggf.sprites.playable.AbstractPlayableSprite>
                                   shareableInstaShieldFollowers);
}
