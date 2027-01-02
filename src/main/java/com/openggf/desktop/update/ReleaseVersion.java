package com.openggf.desktop.update;

import com.openggf.version.BuildIdentity;

import java.time.DateTimeException;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.Comparator;
import java.util.regex.Pattern;

/** The public game tag is vLINE.DATE[.REVISION]. Prereleases and rolling server tags have no rank. */
record ReleaseVersion(int major, int minor, LocalDate day, int revision) implements Comparable<ReleaseVersion> {
    private static final Pattern VERSION = Pattern.compile(
            "(0|[1-9][0-9]{0,4})[.](0|[1-9][0-9]{0,4})[.]([0-9]{8})(?:[.]([1-9][0-9]{0,5}))?");
    private static final Comparator<ReleaseVersion> ORDER = Comparator.comparingInt(ReleaseVersion::major)
            .thenComparingInt(ReleaseVersion::minor).thenComparing(ReleaseVersion::day)
            .thenComparingInt(ReleaseVersion::revision);

    static ReleaseVersion installed(BuildIdentity build) {
        return build.hasExactCommit() && build.commit().matches("[0-9a-f]{9,40}") ? parse(build.baseVersion()) : null;
    }

    static ReleaseVersion parse(String name) {
        if (name == null) return null;
        var m = VERSION.matcher(name);
        if (!m.matches()) return null;
        try {
            return new ReleaseVersion(Integer.parseInt(m.group(1)), Integer.parseInt(m.group(2)),
                    LocalDate.parse(m.group(3), DateTimeFormatter.BASIC_ISO_DATE),
                    m.group(4) == null ? 0 : Integer.parseInt(m.group(4)));
        } catch (DateTimeException invalidDate) {
            return null;
        }
    }

    boolean sameLine(ReleaseVersion other) { return major == other.major && minor == other.minor; }

    @Override public int compareTo(ReleaseVersion other) { return ORDER.compare(this, other); }

    @Override public String toString() {
        return major + "." + minor + "." + day.format(DateTimeFormatter.BASIC_ISO_DATE)
                + (revision == 0 ? "" : "." + revision);
    }
}
