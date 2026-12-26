package com.openggf.mods.run;

import com.openggf.version.AppVersion;

/** Physics build identity for replay verification routing (security spec §6.2). */
public record DeterminismFingerprint(String engineVersion, int romChecksum) {
    /**
     * The racing build every dated release from this line reports. Rooms and verifiers accept only
     * an exact match, so players on two releases can race each other only when both report the same
     * value. It is not the app version, which {@link AppVersion} still shows.
     *
     * <p><b>It may stay the same only while gameplay is unchanged.</b> A release that changes
     * anything a run depends on, such as movement, collision, objects, level data, timing or random
     * numbers, must set this to its own version. Official rooms then need new fingerprints too.
     */
    public static final String RACING_BUILD = "0.8.20261225";

    /** The racing build this engine reports. Prerelease builds differ by commit, so they name themselves. */
    public static String thisBuild() {
        return AppVersion.identity().isPrerelease() ? AppVersion.get() : RACING_BUILD;
    }

    /** The fingerprint this engine sends, stores and compares for a ROM. */
    public static DeterminismFingerprint ofThisBuild(int romChecksum) {
        return new DeterminismFingerprint(thisBuild(), romChecksum);
    }

    public String asString() {
        return engineVersion + ":" + Integer.toHexString(romChecksum);
    }
}
