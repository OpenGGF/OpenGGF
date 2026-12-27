package com.openggf.mods;

import com.openggf.mods.code.ModApiSignatureSurface;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertThrows;

class TestModApiPinPolicy {
    private static final Path POLICY = Path.of("mod-api-release-policy.properties");
    private static final Path PIN_DIRECTORY = Path.of("src/test/resources/mods");

    @Test
    void actualPinFilesExactlyMatchDescriptorAndCandidateSurface() throws IOException {
        assertPins(ModApiReleasePolicy.read(POLICY), PIN_DIRECTORY, ModApiSignatureSurface.snapshotLines());
    }

    @Test
    void decemberReleaseKeepsTheReviewedSignatures() throws IOException, NoSuchAlgorithmException {
        // The surface and its candidate pin can normally change together. Freeze that pair
        // through promotion, then check only the published baseline as later candidates evolve.
        // Includes the approved post-freeze exception (SceneMusicPlayer.setPartEcho, Dec 22) and the
        // scene audio additions of Dec 24, which the runbook lists as waiting for approval.
        var policy = ModApiReleasePolicy.read(POLICY);
        var release = SemanticVersion.parse("0.8.0");
        var line = ModApiReleasePolicy.ReleaseLine.of(release);
        String pin;
        if (policy.masterLine().equals(line) || policy.publishedBaselines().contains(release)) {
            assertTrue(policy.publishedBaselines().contains(release), "The 0.8 rollover requires the 0.8.0 baseline");
            pin = ModApiReleasePolicy.publishedPin(release);
        } else if (policy.acceptsDestination("develop") && policy.developLine().equals(line)) {
            pin = ModApiReleasePolicy.candidatePin(policy.currentApi());
        } else {
            return; // The independent next candidate has no published 0.8.0 pin yet.
        }

        String signatures = Files.readString(PIN_DIRECTORY.resolve(pin)).replace("\r\n", "\n");
        byte[] digest = MessageDigest.getInstance("SHA-256").digest(signatures.getBytes(StandardCharsets.UTF_8));
        assertEquals("a7986f6108e8790908b18a81ff475c45acefd3f3f5514f830d4b2107c49d3147",
                HexFormat.of().formatHex(digest),
                pin + " differs from the Dec 21 API freeze. See docs/project/v0.8-mod-api-publication-runbook.md");
    }

    private static void assertPins(ModApiReleasePolicy policy, Path directory, Set<String> currentSurface)
            throws IOException {
        List<String> actualPins;
        try (var paths = Files.list(directory)) {
            actualPins = paths.filter(Files::isRegularFile)
                    .map(path -> path.getFileName().toString())
                    .filter(name -> name.startsWith("mod-api-signatures-") && name.endsWith(".txt"))
                    .sorted()
                    .toList();
        }
        assertEquals(policy.expectedPins().keySet().stream().sorted().toList(), actualPins);

        for (Map.Entry<String, SemanticVersion> pin : policy.expectedPins().entrySet()) {
            List<String> lines = Files.readAllLines(directory.resolve(pin.getKey()));
            assertEquals(new ArrayList<>(new TreeSet<>(lines)), lines,
                    pin.getKey() + " must contain unique, sorted signatures");
            if (policy.currentStatus() == ModApiReleasePolicy.Status.CANDIDATE
                    && pin.getValue().equals(policy.currentApi())) {
                assertEquals(new ArrayList<>(new TreeSet<>(currentSurface)), lines,
                        "Candidate pin must exactly equal the current recursive surface");
            } else {
                boolean laterLine = !ModApiReleasePolicy.ReleaseLine.of(pin.getValue())
                        .equals(ModApiReleasePolicy.ReleaseLine.of(policy.currentApi()));
                List<String> violations = compare(new TreeSet<>(lines), currentSurface, laterLine);
                assertTrue(violations.isEmpty(),
                        () -> "Published pin " + pin.getKey() + " is incompatible:\n"
                                + String.join("\n", violations));
            }
        }
    }

    @Test
    void frozenZeroEightPinGatesPublishedAndRolledOverSurfaces(@TempDir Path pins) throws IOException {
        String promotion = """
                schemaVersion=1
                targetBranch=master
                masterLine=0.8
                developLine=0.9
                nextLine=0.10
                currentApi=0.8.0
                currentStatus=published
                publishedBaselines=0.8.0
                """;
        Path baseline = pins.resolve("mod-api-signatures-0.8.0.txt");
        String retained = "METHOD Example value()I";
        String added = "METHOD Example extra()I";
        String breaking = "METHOD Example value()J";
        Files.writeString(baseline, retained + "\n");
        var published = ModApiReleasePolicy.parse(promotion);
        assertPins(published, pins, Set.of(retained));
        assertThrows(AssertionError.class, () -> assertPins(published, pins, Set.of(retained, added)));

        Path candidate = pins.resolve("mod-api-signatures-0.9.txt");
        for (String branch : List.of("develop", "next")) {
            var policy = ModApiReleasePolicy.parse(promotion
                    .replace("targetBranch=master", "targetBranch=" + branch)
                    .replace("currentApi=0.8.0", "currentApi=0.9.0")
                    .replace("currentStatus=published", "currentStatus=candidate"));
            Files.write(candidate, new TreeSet<>(Set.of(retained, added)));
            assertPins(policy, pins, Set.of(retained, added));
            for (Set<String> incompatible : List.of(Set.of(added), Set.of(breaking, added))) {
                Files.write(candidate, new TreeSet<>(incompatible));
                var failure = assertThrows(AssertionError.class, () -> assertPins(policy, pins, incompatible));
                assertTrue(failure.getMessage().contains("Published pin " + baseline.getFileName()));
            }
        }
        assertEquals(retained + "\n", Files.readString(baseline));
    }

    @Test
    void developOnTheReleasedLineRejectsEverySignatureChange(@TempDir Path pins) throws IOException {
        var policy = ModApiReleasePolicy.parse("""
                schemaVersion=1
                targetBranch=develop
                masterLine=0.8
                developLine=0.8
                nextLine=0.9
                currentApi=0.8.0
                currentStatus=published
                publishedBaselines=0.8.0
                """);
        String retained = "METHOD Example value()I";
        String added = "METHOD Example extra()I";
        String changed = "METHOD Example value()J";
        Path baseline = Files.writeString(pins.resolve("mod-api-signatures-0.8.0.txt"), retained + "\n");
        assertPins(policy, pins, Set.of(retained));
        for (Set<String> surface : List.of(Set.of(retained, added), Set.of(changed), Set.<String>of())) {
            var failure = assertThrows(AssertionError.class, () -> assertPins(policy, pins, surface));
            assertTrue(failure.getMessage().contains("Published pin " + baseline.getFileName()), failure.getMessage());
        }
        // A candidate pin beside the published one cannot admit an addition either.
        Files.writeString(pins.resolve("mod-api-signatures-0.8.txt"), retained + "\n" + added + "\n");
        assertThrows(AssertionError.class, () -> assertPins(policy, pins, Set.of(retained, added)));
    }

    @Test
    void candidateAdditionsAndRemovalsFailExactComparison() {
        Set<String> baseline = Set.of("TYPE A");
        assertFalse(compare(baseline, Set.of("TYPE A", "METHOD A added()"), false).isEmpty());
        assertFalse(compare(baseline, Set.of(), false).isEmpty());
    }

    @Test
    void publishedRemovalsFailButLaterLineAdditionsPassAcrossAnyMajorBoundary() {
        Set<String> baseline = Set.of("TYPE A");
        Set<String> additive = Set.of("TYPE A", "METHOD A added()");
        assertFalse(compare(baseline, Set.of(), true).isEmpty());
        assertTrue(compare(baseline, additive, true).isEmpty(),
                "Forward additions must work for configured 0.7->0.8 and 0.9->1.0 transitions");
    }

    @Test
    void sameLineMaintenanceRequiresExactEquality() {
        Set<String> baseline = Set.of("TYPE A");
        assertFalse(compare(baseline, Set.of("TYPE A", "METHOD A added()"), false).isEmpty());
        assertTrue(compare(baseline, baseline, false).isEmpty());
    }

    private static List<String> compare(Set<String> baseline, Set<String> current,
            boolean laterConfiguredReleaseLine) {
        return ModApiSignatureSurface.signatureViolations(baseline, current,
                laterConfiguredReleaseLine
                        ? ModApiSignatureSurface.Comparison.FORWARD_LATER_RELEASE_LINE
                        : ModApiSignatureSurface.Comparison.EXACT);
    }
}
