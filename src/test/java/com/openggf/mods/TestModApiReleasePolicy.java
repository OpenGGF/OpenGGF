package com.openggf.mods;

import com.openggf.version.AppVersion;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TestModApiReleasePolicy {
    private static final Path POLICY_PATH = Path.of("mod-api-release-policy.properties");
    private static final String VALID = """
            schemaVersion=1
            targetBranch=next
            masterLine=0.5
            developLine=0.6
            nextLine=0.7
            currentApi=0.7.0
            currentStatus=candidate
            publishedBaselines=
            """;
    /** Develop ships updates to master's released line, so both name it and next has the line after. */
    private static final String SHARED_RELEASED_LINE = """
            schemaVersion=1
            targetBranch=develop
            masterLine=0.8
            developLine=0.8
            nextLine=0.9
            currentApi=0.8.0
            currentStatus=published
            publishedBaselines=0.8.0
            """;

    @Test
    void repositoryDescriptorMatchesTheEngineLineOfItsTarget() throws IOException {
        ModApiReleasePolicy policy = ModApiReleasePolicy.read(POLICY_PATH);
        var engineLine = switch (policy.targetBranch()) {
            case "master" -> policy.masterLine();
            case "develop" -> policy.developLine();
            case "next" -> policy.nextLine();
            default -> throw new AssertionError(policy.targetBranch());
        };
        String expectedSuffix = policy.targetBranch().equals("master") ? "[0-9]{8}(\\.[0-9]+)?" : "prerelease";
        String version = AppVersion.identity().baseVersion();
        assertTrue(version.matches(java.util.regex.Pattern.quote(engineLine + ".") + expectedSuffix),
                () -> "Policy for " + policy.targetBranch() + " does not match engine version " + version);
    }

    @Test
    void decemberPromotionAndIndependentRolloversSelectTheExpectedPins() {
        String december = """
                schemaVersion=1
                targetBranch=develop
                masterLine=0.7
                developLine=0.8
                nextLine=0.9
                currentApi=0.7.0
                currentStatus=candidate
                publishedBaselines=
                """;
        assertEquals(Map.of("mod-api-signatures-0.7.txt", SemanticVersion.parse("0.7.0")),
                ModApiReleasePolicy.parse(december).expectedPins());
        String promotion = december
                .replace("targetBranch=develop", "targetBranch=master")
                .replace("nextLine=0.9", "nextLine=0.10")
                .replace("developLine=0.8", "developLine=0.9")
                .replace("masterLine=0.7", "masterLine=0.8")
                .replace("currentStatus=candidate", "currentStatus=published")
                .replace("publishedBaselines=", "publishedBaselines=0.8.0");
        assertInvalid(promotion, "currentApi", "0.7.0");
        promotion = promotion.replace("currentApi=0.7.0", "currentApi=0.8.0");
        var baseline = SemanticVersion.parse("0.8.0");
        var published = ModApiReleasePolicy.parse(promotion);
        assertTrue(published.acceptsDestination("master"));
        assertFalse(published.acceptsDestination("develop"));
        assertEquals(Map.of("mod-api-signatures-0.8.0.txt", baseline), published.expectedPins());

        for (String branch : List.of("develop", "next")) {
            String rolledOver = promotion.replace("targetBranch=master", "targetBranch=" + branch)
                    .replace("currentStatus=published", "currentStatus=candidate");
            assertInvalid(rolledOver, "publishedBaselines", "0.8.0");
            var policy = ModApiReleasePolicy.parse(rolledOver.replace("currentApi=0.8.0", "currentApi=0.9.0"));
            assertTrue(policy.acceptsDestination(branch));
            assertFalse(policy.acceptsDestination(branch.equals("develop") ? "next" : "develop"));
            assertEquals(List.of(baseline), policy.publishedBaselines());
            assertEquals(Map.of("mod-api-signatures-0.8.0.txt", baseline,
                    "mod-api-signatures-0.9.txt", SemanticVersion.parse("0.9.0")), policy.expectedPins());
        }
    }

    @Test
    void destinationPropertyIsOptionalButMustAgreeWhenPresent() throws IOException {
        String destination = System.getProperty("modApi.destinationBranch");
        if (destination == null) return;
        ModApiReleasePolicy policy = ModApiReleasePolicy.read(POLICY_PATH);
        assertTrue(ModApiReleasePolicy.BRANCHES.contains(destination),
                () -> "Invalid modApi.destinationBranch '" + destination
                        + "': use next, develop, or master");
        assertTrue(policy.acceptsDestination(destination),
                () -> "Mod API policy targets '" + policy.targetBranch()
                        + "' with candidate aliases " + policy.candidateBranchAliases()
                        + " but CI destination is '" + destination
                        + "'; update the descriptor or run against the intended destination branch");
    }

    @Test
    void developmentAliasesAdmitBothBranchesWithoutAdmittingMasterOrFeatureBranches() {
        String shared = VALID.replace("targetBranch=next", "targetBranch=develop")
                .replace("currentApi=0.7.0", "currentApi=0.6.0")
                + "candidateBranchAliases=next\n";
        ModApiReleasePolicy policy = ModApiReleasePolicy.parse(shared);
        assertTrue(policy.acceptsDestination("develop"));
        assertTrue(policy.acceptsDestination("next"));
        assertFalse(policy.acceptsDestination("master"));
        assertFalse(policy.acceptsDestination("feature/ai-example"));
        assertThrows(UnsupportedOperationException.class, () -> policy.candidateBranchAliases().clear());
        ModApiReleasePolicy separate = ModApiReleasePolicy.parse(VALID);
        assertTrue(separate.acceptsDestination("next"));
        assertFalse(separate.acceptsDestination("develop"));
        assertFalse(separate.acceptsDestination("master"));
    }

    @Test
    void aliasesAreExplicitUniqueDevelopmentBranchesAndCannotBypassPublicationOrApiLines() {
        for (String aliases : List.of("master", "feature", "next", "develop,develop", " develop", "develop,")) {
            assertInvalid(VALID + "candidateBranchAliases=" + aliases + "\n",
                    "candidateBranchAliases", aliases);
        }
        assertInvalid(VALID + "candidateBranchAliases=develop\ncandidateBranchAliases=develop\n",
                "candidateBranchAliases", "develop");
        assertInvalid(VALID + "candidateBranchAliases=develop\n", "currentApi", "0.7.0");
        String master = VALID.replace("targetBranch=next", "targetBranch=master")
                .replace("currentApi=0.7.0", "currentApi=0.5.0");
        assertInvalid(master + "candidateBranchAliases=next\n", "candidateBranchAliases", "next");
        String published = master.replace("currentStatus=candidate", "currentStatus=published")
                .replace("publishedBaselines=", "publishedBaselines=0.5.0");
        assertInvalid(published + "candidateBranchAliases=develop\n", "candidateBranchAliases", "develop");
        assertTrue(ModApiReleasePolicy.parse(published + "candidateBranchAliases=\n")
                .acceptsDestination("master"));
    }

    @Test
    void everyRequiredKeyMustAppearExactlyOnce() {
        assertInvalid(VALID.replace("currentApi=0.7.0\n", ""), "currentApi", "<missing>");
        assertInvalid(VALID + "currentApi=0.7.0\n", "currentApi", "0.7.0");
        assertInvalid(VALID + "mystery=value\n", "mystery", "value");
        assertInvalid(VALID.replace("currentApi=", " currentApi="), " currentApi", "0.7.0");
        assertInvalid(VALID + "not-a-property\n", "Line", "key=value");
    }

    @Test
    void schemaBranchStatusAndCanonicalNumbersAreStrict() {
        assertInvalid(replace("schemaVersion", "2"), "schemaVersion", "2");
        assertInvalid(replace("targetBranch", "feature"), "targetBranch", "feature");
        assertInvalid(replace("currentStatus", "draft"), "currentStatus", "draft");
        assertInvalid(replace("currentStatus", "CANDIDATE"), "currentStatus", "CANDIDATE");
        assertInvalid(replace("masterLine", "00.5"), "masterLine", "00.5");
        assertInvalid(replace("currentApi", "0.07.0"), "currentApi", "0.07.0");
    }

    @Test
    void topologyUsesLexicographicReleaseLineOrderingIncludingZeroNineToOneZero() {
        assertInvalid(replace("developLine", "0.5"),
                "masterLine/developLine/nextLine", "0.5/0.5/0.7");
        String crossingMajor = VALID
                .replace("masterLine=0.5", "masterLine=0.9")
                .replace("developLine=0.6", "developLine=1.0")
                .replace("nextLine=0.7", "nextLine=1.1")
                .replace("currentApi=0.7.0", "currentApi=1.1.0");
        assertEquals(new ModApiReleasePolicy.ReleaseLine(1, 1),
                ModApiReleasePolicy.parse(crossingMajor).nextLine());
    }

    @Test
    void candidatesCannotLeadSelectedEngineLineAndMustUsePatchZero() {
        assertInvalid(replace("currentApi", "0.8.0"), "currentApi", "0.8.0");
        assertInvalid(replace("currentApi", "0.7.1"), "currentApi", "0.7.1");
    }

    @Test
    void developmentRolloverCanRetainCandidateAcrossBothDestinationBranches() {
        String promoted = VALID
                .replace("masterLine=0.5", "masterLine=0.6")
                .replace("developLine=0.6", "developLine=0.7")
                .replace("nextLine=0.7", "nextLine=0.8");
        for (String branch : List.of("develop", "next")) {
            ModApiReleasePolicy policy = ModApiReleasePolicy.parse(
                    promoted.replace("targetBranch=next", "targetBranch=" + branch));
            assertEquals(branch, policy.targetBranch());
            assertEquals(SemanticVersion.parse("0.7.0"), policy.currentApi());
            assertEquals(ModApiReleasePolicy.Status.CANDIDATE, policy.currentStatus());
            assertEquals(List.of(), policy.publishedBaselines());
            assertEquals(Map.of("mod-api-signatures-0.7.txt", SemanticVersion.parse("0.7.0")),
                    policy.expectedPins());
        }
    }

    @Test
    void developSharesTheReleasedLineOnlyWithMastersPublishedApi() {
        String shared = SHARED_RELEASED_LINE;
        ModApiReleasePolicy policy = ModApiReleasePolicy.parse(shared);
        assertTrue(policy.acceptsDestination("develop"));
        assertFalse(policy.acceptsDestination("master"));
        assertFalse(policy.acceptsDestination("next"));
        assertEquals(Map.of("mod-api-signatures-0.8.0.txt", SemanticVersion.parse("0.8.0")),
                policy.expectedPins());

        String lines = "masterLine/developLine/nextLine";
        String candidate = shared.replace("currentStatus=published", "currentStatus=candidate");
        for (String api : List.of("0.7.0", "0.8.0", "0.9.0")) {
            assertInvalid(candidate.replace("currentApi=0.8.0", "currentApi=" + api), lines, "0.8/0.8/0.9");
        }
        assertInvalid(shared.replace("masterLine=0.8", "masterLine=0.9"), lines, "0.9/0.8/0.9");
        assertInvalid(shared.replace("nextLine=0.9", "nextLine=0.8"), lines, "0.8/0.8/0.8");
        // A line of its own still means a candidate: develop publishes nothing.
        assertInvalid(shared.replace("masterLine=0.8", "masterLine=0.7"), "targetBranch", "develop");
        assertInvalid(shared.replace("currentApi=0.8.0", "currentApi=0.7.0"), "currentApi", "0.7.0");
        assertInvalid(shared.replace("publishedBaselines=0.8.0", "publishedBaselines="), "publishedBaselines", "");
        assertInvalid(shared.replace("currentApi=0.8.0", "currentApi=0.8.1")
                .replace("publishedBaselines=0.8.0", "publishedBaselines=0.8.0,0.8.1"),
                "publishedBaselines", "0.8.0,0.8.1");
        assertInvalid(shared + "candidateBranchAliases=next\n", "candidateBranchAliases", "next");
    }

    @Test
    void masterSharesItsLineWithDevelopOnlyWithItsPublishedApi() {
        String shared = SHARED_RELEASED_LINE.replace("targetBranch=develop", "targetBranch=master");
        ModApiReleasePolicy policy = ModApiReleasePolicy.parse(shared);
        assertTrue(policy.acceptsDestination("master"));
        assertFalse(policy.acceptsDestination("develop"));
        assertFalse(policy.acceptsDestination("next"));
        assertEquals(Map.of("mod-api-signatures-0.8.0.txt", SemanticVersion.parse("0.8.0")),
                policy.expectedPins());
        // Master alone may publish a maintenance API on its line, as it may when develop has its own.
        assertEquals(SemanticVersion.parse("0.8.1"), ModApiReleasePolicy.parse(
                shared.replace("currentApi=0.8.0", "currentApi=0.8.1")
                        .replace("publishedBaselines=0.8.0", "publishedBaselines=0.8.0,0.8.1")).currentApi());

        String lines = "masterLine/developLine/nextLine";
        assertInvalid(shared.replace("currentStatus=published", "currentStatus=candidate"), lines, "0.8/0.8/0.9");
        assertInvalid(shared.replace("nextLine=0.9", "nextLine=0.8"), lines, "0.8/0.8/0.8");
        assertInvalid(shared.replace("masterLine=0.8", "masterLine=0.9"), lines, "0.9/0.8/0.9");
        assertInvalid(shared.replace("currentApi=0.8.0", "currentApi=0.7.0"), "currentApi", "0.7.0");
        assertInvalid(shared.replace("currentApi=0.8.0", "currentApi=0.9.0")
                .replace("publishedBaselines=0.8.0", "publishedBaselines=0.8.0,0.9.0"), "currentApi", "0.9.0");
        assertInvalid(shared.replace("publishedBaselines=0.8.0", "publishedBaselines="), "publishedBaselines", "");
        assertInvalid(shared + "candidateBranchAliases=develop\n", "candidateBranchAliases", "develop");
    }

    @Test
    void nextSeesTheSharedReleasedLineOnlyWithItsOwnCandidateAndThePublishedBaseline() {
        String shared = SHARED_RELEASED_LINE.replace("targetBranch=develop", "targetBranch=next")
                .replace("currentApi=0.8.0", "currentApi=0.9.0")
                .replace("currentStatus=published", "currentStatus=candidate");
        ModApiReleasePolicy policy = ModApiReleasePolicy.parse(shared);
        assertTrue(policy.acceptsDestination("next"));
        assertFalse(policy.acceptsDestination("develop"));
        assertFalse(policy.acceptsDestination("master"));
        assertEquals(Map.of("mod-api-signatures-0.8.0.txt", SemanticVersion.parse("0.8.0"),
                "mod-api-signatures-0.9.txt", SemanticVersion.parse("0.9.0")), policy.expectedPins());
        assertEquals(List.of(SemanticVersion.parse("0.7.0"), SemanticVersion.parse("0.8.0")),
                ModApiReleasePolicy.parse(shared.replace("publishedBaselines=0.8.0",
                        "publishedBaselines=0.7.0,0.8.0")).publishedBaselines());

        String lines = "masterLine/developLine/nextLine";
        assertInvalid(shared.replace("currentStatus=candidate", "currentStatus=published")
                .replace("publishedBaselines=0.8.0", "publishedBaselines=0.8.0,0.9.0"), lines, "0.8/0.8/0.9");
        assertInvalid(shared.replace("nextLine=0.9", "nextLine=0.8"), lines, "0.8/0.8/0.8");
        assertInvalid(shared.replace("masterLine=0.8", "masterLine=0.9"), lines, "0.9/0.8/0.9");
        // With 0.8 published, a candidate held back on an earlier line would republish it.
        for (String api : List.of("0.7.0", "0.8.0")) {
            assertInvalid(shared.replace("currentApi=0.9.0", "currentApi=" + api)
                    .replace("publishedBaselines=0.8.0", "publishedBaselines="), "currentApi", api);
        }
        assertInvalid(shared.replace("currentApi=0.9.0", "currentApi=0.9.1"), "currentApi", "0.9.1");
        assertInvalid(shared.replace("currentApi=0.9.0", "currentApi=0.10.0"), "currentApi", "0.10.0");
        for (String baselines : List.of("", "0.7.0")) {
            assertInvalid(shared.replace("publishedBaselines=0.8.0", "publishedBaselines=" + baselines),
                    "publishedBaselines", baselines);
        }
        assertInvalid(shared + "candidateBranchAliases=develop\n", "currentApi", "0.9.0");
    }

    @Test
    void masterCandidateStillRequiresItsSelectedReleaseLine() {
        assertInvalid(VALID.replace("targetBranch=next", "targetBranch=master"),
                "currentApi", "0.7.0");
    }

    @Test
    void publicationStateIsConsistentAndBaselinesAreCanonicalUniqueAndOrdered() {
        assertInvalid(replace("currentStatus", "published"), "publishedBaselines", "");
        String publishedOutsideMaster = VALID
                .replace("currentStatus=candidate", "currentStatus=published")
                .replace("publishedBaselines=", "publishedBaselines=0.7.0");
        assertInvalid(publishedOutsideMaster, "targetBranch", "next");
        assertInvalid(replace("publishedBaselines", "0.7.0"), "publishedBaselines", "0.7.0");
        assertInvalid(replace("publishedBaselines", "0.5.0,0.5.0"), "publishedBaselines", "0.5.0");
        assertInvalid(replace("publishedBaselines", "0.6.0,0.5.0"), "publishedBaselines", "0.6.0,0.5.0");
        assertInvalid(replace("publishedBaselines", "0.5.0, 0.6.0"), "publishedBaselines", "0.5.0, 0.6.0");
    }

    @Test
    void olderBaselinesAndMultipleMaintenancePinsNormalizeWithoutCollision() {
        String policyText = VALID.replace("publishedBaselines=",
                "publishedBaselines=0.3.0,0.3.1,0.5.2");
        ModApiReleasePolicy policy = ModApiReleasePolicy.parse(policyText);
        assertEquals(List.of(SemanticVersion.parse("0.3.0"), SemanticVersion.parse("0.3.1"),
                SemanticVersion.parse("0.5.2")), policy.publishedBaselines());
        assertEquals(List.of("mod-api-signatures-0.3.0.txt", "mod-api-signatures-0.3.1.txt",
                "mod-api-signatures-0.5.2.txt", "mod-api-signatures-0.7.txt"),
                policy.expectedPins().keySet().stream().toList());
    }

    @Test
    void baselineLaterThanCurrentIsForbidden() {
        assertInvalid(replace("publishedBaselines", "0.8.0"), "publishedBaselines", "0.8.0");
    }

    @Test
    void publishedCurrentUsesOnlyItsFullVersionPin() {
        String published = VALID
                .replace("targetBranch=next", "targetBranch=master")
                .replace("currentApi=0.7.0", "currentApi=0.5.0")
                .replace("currentStatus=candidate", "currentStatus=published")
                .replace("publishedBaselines=", "publishedBaselines=0.3.0,0.5.0");
        ModApiReleasePolicy policy = ModApiReleasePolicy.parse(published);
        assertEquals(List.of("mod-api-signatures-0.3.0.txt", "mod-api-signatures-0.5.0.txt"),
                policy.expectedPins().keySet().stream().toList());
    }

    @Test
    void returnedCollectionsAreImmutable() {
        ModApiReleasePolicy policy = ModApiReleasePolicy.parse(
                replace("publishedBaselines", "0.5.0"));
        assertThrows(UnsupportedOperationException.class,
                () -> policy.publishedBaselines().add(SemanticVersion.parse("0.6.0")));
        assertThrows(UnsupportedOperationException.class,
                () -> policy.expectedPins().clear());
    }

    private static String replace(String key, String value) {
        return VALID.replaceAll("(?m)^" + key + "=.*$", key + "=" + value);
    }

    private static void assertInvalid(String text, String expectedKey, String expectedValue) {
        IllegalArgumentException error = assertThrows(IllegalArgumentException.class,
                () -> ModApiReleasePolicy.parse(text));
        assertTrue(error.getMessage().contains(expectedKey), error.getMessage());
        assertTrue(error.getMessage().contains(expectedValue), error.getMessage());
    }
}
