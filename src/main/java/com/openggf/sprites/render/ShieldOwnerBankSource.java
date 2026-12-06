package com.openggf.sprites.render;

/**
 * Internal capability of an art owner that gives shielded playables their own
 * {@link ShieldPatternBanks} owner bank. Team admission asks every active source so
 * a team that could exhaust {@link ShieldPatternBanks#OWNER_BANK_CAPACITY} is refused
 * at launch rather than when a follower first shows a shield. Only the main player and the
 * first sidekick claim private owner banks; later followers share tiles.
 */
public interface ShieldOwnerBankSource {
    /**
     * Owner banks this source could need for a team; zero when it has no per-owner shield art.
     * Followers with shared body art share their insta-shield's tiles, so the demand of
     * any number of them is the same; see {@link ShieldPatternBanks#ownerBanksRequired}.
     *
     * @param privateInstaShieldSidekicks CPU sidekicks with a private body bank (the first
     *                                    sidekick) whose secondary ability is the insta-shield
     *                                    (sidekicks never hold elemental or monitor shields)
     * @param sharedInstaShieldFollowers  whether any follower with shared body art uses the
     *                                    insta-shield
     * @param humanMain                   whether the main player is human-controlled (only a
     *                                    human owner may share the native shield bank)
     * @param mainInstaShield             whether the main player's secondary ability is the
     *                                    insta-shield
     */
    int shieldOwnerBanksRequired(int privateInstaShieldSidekicks, boolean sharedInstaShieldFollowers,
                                 boolean humanMain, boolean mainInstaShield);

    /**
     * Releases every owner bank. Banks are keyed by sprite identity, and admission counts
     * only the team being initialized, so each team-art initialization releases the owners
     * of earlier teams. Shield objects fetch their renderer on every update and draw, so
     * current owners rebind on their next frame.
     */
    void releaseShieldOwnerBanks();
}
