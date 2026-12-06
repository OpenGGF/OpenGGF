package com.openggf.sprites.render;

/**
 * Internal capability of an art owner that gives shielded playables their own
 * {@link ShieldPatternBanks} owner bank. Team admission asks every active source so
 * a team that could exhaust {@link ShieldPatternBanks#OWNER_BANK_CAPACITY} is refused
 * at launch rather than when a follower first shows a shield.
 */
public interface ShieldOwnerBankSource {
    /**
     * Owner banks this source could need for a team of {@code members} playables;
     * zero when it has no per-owner shield art.
     *
     * @param humanMember whether any member is human-controlled (only a human owner
     *                    may share the native shield bank)
     */
    int shieldOwnerBanksRequired(int members, boolean humanMember);
}
