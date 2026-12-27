package com.openggf.configuration;

/** Engine-internal access to configuration state that is not part of the creator API. */
public final class ConfigurationInternalAccess {
    private ConfigurationInternalAccess() { }

    /**
     * Records {@code owner} as the writer of the current session team overrides
     * ({@link SonicConfiguration#MAIN_CHARACTER_CODE}, {@link SonicConfiguration#SIDEKICK_CHARACTER_CODE}).
     * Any later write or clear of those overrides, by anyone, voids the claim.
     */
    public static void claimSessionTeam(SonicConfigurationService config, Object owner) {
        config.claimSessionTeam(owner);
    }

    /** The owner that wrote the current session team overrides, or null when unclaimed. */
    public static Object sessionTeamOwner(SonicConfigurationService config) {
        return config.sessionTeamOwner();
    }

    /** Monotonic revision incremented on every configuration, override, or derived-overlay change. */
    public static long revision(SonicConfigurationService config) {
        return config.revision();
    }
}
