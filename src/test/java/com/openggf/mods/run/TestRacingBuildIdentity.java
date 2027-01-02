package com.openggf.mods.run;

import com.openggf.tests.TestSessionOutputPaths;
import com.openggf.version.AppVersion;
import com.openggf.version.BuildIdentity;
import org.junit.jupiter.api.Test;

import java.lang.classfile.ClassFile;
import java.lang.classfile.constantpool.MemberRefEntry;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Players on two releases can share a room only while both report one racing build. A caller that
 * names the app version instead would split them, and no check would notice until a new release
 * is refused by the rooms it should join.
 */
class TestRacingBuildIdentity {
    private static final String FINGERPRINT = "com/openggf/mods/run/DeterminismFingerprint";
    /** Prints fingerprints for a build the operator names, so it alone passes its own value. */
    private static final String OPERATOR_TOOL = "openggf/racing/server/tools/DeterminismFingerprintTool";

    @Test
    void everyPublicReleaseReportsTheRacingBuildItReportedWhenItShipped() {
        // The identities recorded in the public JARs, desktop packages and Android APKs.
        for (BuildIdentity released : List.of(
                new BuildIdentity("0.8.20261225", "2cc400695", false),
                new BuildIdentity("0.8.20261225", "64087e3f7", false),
                new BuildIdentity("0.8.20261226", "9d1e7ffbe", false),
                new BuildIdentity("0.8.20261226", "fa34e6c5a", false),
                new BuildIdentity("0.8.20261227", "5fe036e8f", false),
                // The second release on one day.
                new BuildIdentity("0.8.20261227.1", "d4a4c2d81", false),
                new BuildIdentity("0.8.20261228", "78918b9be", false),
                new BuildIdentity("0.8.20261228.1", "053051452", false),
                new BuildIdentity("0.8.20261229.1", "282c228f8", false),
                new BuildIdentity("0.8.20261230", "933700f47", false),
                new BuildIdentity("0.8.20261231", "063f7ffc0", false),
                new BuildIdentity("0.8.20270102", "0123456789", false))) {
            assertEquals("0.8.20261225", DeterminismFingerprint.racingBuild(released), released::toString);
        }
    }

    @Test
    void aBuildThatIsNotAReleaseNamesItself() {
        Map<BuildIdentity, String> expected = Map.of(
                // No version file, or one that could not be read.
                new BuildIdentity("dev", "", false), "dev-unknown",
                // A dated version set by hand on top of the last commit, or built without Git.
                new BuildIdentity("0.8.20261226", "9d1e7ffbe", true), "0.8.20261226-9d1e7ffbe-dirty",
                new BuildIdentity("0.8.20261226", "", false), "0.8.20261226-unknown",
                new BuildIdentity("0.8.20261226", "", true), "0.8.20261226-unknown-dirty",
                new BuildIdentity("0.8.20261227.1", "9d1e7ffbe", true), "0.8.20261227.1-9d1e7ffbe-dirty",
                // A name with no release date.
                new BuildIdentity("0.8.0", "9d1e7ffbe", false), "0.8.0-9d1e7ffbe",
                new BuildIdentity("0.8.20261226-examples", "9d1e7ffbe", false), "0.8.20261226-examples-9d1e7ffbe",
                new BuildIdentity("0.8.prerelease", "8a16273d4", false), "0.8.prerelease-8a16273d4",
                new BuildIdentity("0.8.prerelease", "8a16273d4", true), "0.8.prerelease-8a16273d4-dirty",
                new BuildIdentity("0.8.prerelease", "", false), "0.8.prerelease-unknown");
        expected.forEach((build, name) -> assertEquals(name, DeterminismFingerprint.racingBuild(build)));
    }

    @Test
    void thisEngineReportsWhatItWasCompiledAs() {
        assertTrue(DeterminismFingerprint.RACING_BUILD.matches("\\d+\\.\\d+\\.\\d{8}"));
        assertEquals(DeterminismFingerprint.racingBuild(AppVersion.engineBuild()) + ":afc7",
                DeterminismFingerprint.ofThisBuild(0xafc7).asString());
    }

    @Test
    void theRacingBuildBelongsToTheReleaseLineBeingBuilt() {
        if (AppVersion.identity().isPrerelease()) return;
        assertEquals(line(AppVersion.identity().baseVersion()), line(DeterminismFingerprint.RACING_BUILD),
                "a new release line changes gameplay, so it needs its own racing build");
    }

    @Test
    void everySenderAndComparerUsesTheRacingBuild() throws Exception {
        var constructing = new TreeSet<String>();
        var reporting = new TreeSet<String>();
        var readingAppVersion = new TreeSet<String>();
        for (Path root : Set.of(TestSessionOutputPaths.compiledClasses(), TestSessionOutputPaths.compiledTestClasses())) {
            for (String area : new String[] {"com/openggf", "openggf"}) {
                Path start = root.resolve(area);
                if (!Files.isDirectory(start)) continue;
                try (var paths = Files.walk(start)) {
                    for (Path path : paths.filter(TestRacingBuildIdentity::production).toList()) {
                        String owner = root.relativize(path).toString().replace('\\', '/').replace(".class", "");
                        for (var entry : ClassFile.of().parse(path).constantPool()) {
                            if (!(entry instanceof MemberRefEntry member)) continue;
                            String target = member.owner().asInternalName(), name = member.name().stringValue();
                            if (target.equals(FINGERPRINT) && name.equals("<init>")) constructing.add(owner);
                            if (target.equals(FINGERPRINT) && name.equals("ofThisBuild")) reporting.add(owner);
                            if (target.equals("com/openggf/version/AppVersion") && name.equals("get"))
                                readingAppVersion.add(owner);
                        }
                    }
                }
            }
        }
        assertAll(
                () -> assertTrue(reporting.containsAll(Set.of("com/openggf/Engine", "com/openggf/HostedRunController")),
                        "players must send the racing build: " + reporting),
                () -> assertTrue(reporting.contains("openggf/racing/server/verifier/AttemptReplayHarness"),
                        "the verifier must compare the racing build: " + reporting),
                () -> assertEquals(Set.of(FINGERPRINT, OPERATOR_TOOL), constructing,
                        "use DeterminismFingerprint.ofThisBuild, never a fingerprint built from the app version"),
                () -> assertFalse(readingAppVersion.contains(OPERATOR_TOOL),
                        "the operator tool must default to the racing build, as players report it"));
    }

    private static boolean production(Path path) {
        String name = path.getFileName().toString();
        return name.endsWith(".class") && !name.startsWith("Test");
    }

    private static String line(String version) {
        return version.substring(0, version.indexOf('.', version.indexOf('.') + 1));
    }
}
