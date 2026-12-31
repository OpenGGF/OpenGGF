package com.openggf.mods.run;

import com.openggf.version.AppVersion;
import com.openggf.version.BuildIdentity;

import java.util.regex.Pattern;

/** Physics build identity for replay verification routing (security spec §6.2). */
public record DeterminismFingerprint(String engineVersion, int romChecksum) {
    /**
     * The racing build every official release from this line reports. Rooms and verifiers accept only
     * an exact match, so players on two releases can race each other only when both report the same
     * value. It is not the app version, which {@link AppVersion} still shows.
     *
     * <p><b>It may stay the same only while gameplay is unchanged.</b> A release that changes
     * anything a run depends on, such as movement, collision, objects, level data, timing or random
     * numbers, must set this to its own version. Official rooms then need new fingerprints too.
     */
    public static final String RACING_BUILD = "0.8.20261225";

    private static final Pattern DATED_RELEASE = Pattern.compile("\\d+\\.\\d+\\.\\d{8}(\\.\\d+)?");

    /** The racing build this engine reports. */
    public static String thisBuild() {
        return racingBuild(AppVersion.engineBuild());
    }

    /**
     * Only a dated version built from one unchanged commit is a release. A second release on one day
     * adds a number, as in 0.8.20261227.1. Any other build may play differently, so it names itself
     * and matches nothing but its own kind: a prerelease, a dated version set or changed locally,
     * or a build that does not know what it was made from.
     */
    static String racingBuild(BuildIdentity build) {
        boolean release = DATED_RELEASE.matcher(build.baseVersion()).matches() && build.hasExactCommit();
        return release ? RACING_BUILD : build.exactName();
    }

    /** The fingerprint this engine sends, stores and compares for a ROM. */
    public static DeterminismFingerprint ofThisBuild(int romChecksum) {
        return new DeterminismFingerprint(thisBuild(), romChecksum);
    }

    public String asString() {
        return engineVersion + ":" + Integer.toHexString(romChecksum);
    }
}
