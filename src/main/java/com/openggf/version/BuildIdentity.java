package com.openggf.version;

public record BuildIdentity(String baseVersion, String commit, boolean dirty) {
    public String displayVersion() {
        return isPrerelease() ? exactName() : normalized(baseVersion);
    }

    /** The version, commit and local changes: tells apart builds that show players one version. */
    public String exactName() {
        String suffix = isBlank(commit) ? "unknown" : normalized(commit);
        return normalized(baseVersion) + "-" + suffix + (dirty ? "-dirty" : "");
    }

    /** Whether a build script recorded one commit with nothing changed on top of it. */
    public boolean hasExactCommit() {
        return !isBlank(commit) && !dirty;
    }

    public boolean isPrerelease() {
        return baseVersion != null && baseVersion.toLowerCase().contains("prerelease");
    }

    public boolean isCompatibleWith(BuildIdentity other) {
        if (other == null || dirty || other.dirty) {
            return false;
        }
        if (!isPrerelease() && !other.isPrerelease()) {
            return normalized(baseVersion).equals(normalized(other.baseVersion));
        }
        if (isBlank(commit) || isBlank(other.commit)) {
            return false;
        }
        return normalized(baseVersion).equals(normalized(other.baseVersion))
                && normalized(commit).equals(normalized(other.commit));
    }

    private static boolean isBlank(String value) {
        return value == null || value.trim().isEmpty();
    }

    private static String normalized(String value) {
        return value == null ? "" : value.trim();
    }
}
