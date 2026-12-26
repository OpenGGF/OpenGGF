package com.openggf.mods;

import static com.openggf.mods.ModApiVersion.CURRENT;

/** The minor line required by rebuilt first-party mods and fixtures that must load. */
public final class ModApiFixtures {
    public static final String CURRENT_API_RANGE = minorRange(CURRENT.minor());
    /**
     * The oldest supported line. The maintained samples declare it until one needs a newer
     * member, so they also prove that mods made for an earlier release still build and load.
     */
    public static final String SAMPLE_API_RANGE = minorRange(ModApiVersion.SUPPORTED_CONTRACTS.getFirst().minor());
    public static final String NEXT_API_RANGE = minorRange(CURRENT.minor() + 1);

    private static String minorRange(int minor) {
        return ">=" + new SemanticVersion(CURRENT.major(), minor, 0)
                + " <" + new SemanticVersion(CURRENT.major(), minor + 1, 0);
    }

    private ModApiFixtures() {
    }
}
