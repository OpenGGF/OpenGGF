package com.openggf.mods.ui;

import com.openggf.mods.ModManifest;
import com.openggf.mods.ModType;
import com.openggf.mods.SemanticVersion;
import com.openggf.mods.VersionRange;
import com.openggf.mods.ui.DiscoverExampleLessons.Lesson;
import com.openggf.mods.ui.ModManagerScreen.RowView;
import com.openggf.version.BuildIdentity;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.OptionalInt;

import static org.junit.jupiter.api.Assertions.*;

/** Companion behavioral checks for curated Discover lessons and provenance isolation. */
class TestDiscoverExampleLessons {
    @Test void onlyVerifiedBundledCuratedListingsReceiveALesson() {
        var bundledMica = new ModDiscoverScreen.Listing(0, manifest("mica-and-talon", "MICA and TALON", "any"),
                bundledRow("mica-and-talon", true));
        var lesson = bundledMica.lesson();
        assertTrue(lesson.isPresent());
        assertEquals("examples/mica-and-talon", lesson.get().kitPath());
        assertEquals("examples/mica-and-talon/LICENSE", lesson.get().licensePath());
        assertEquals("src/main/resources/audio/audio-manifest.yaml", lesson.get().firstEditFile());
        assertEquals("src/main/resources/art/mica/hud-and-screens/s2-hud.png", lesson.get().secondaryEditFile());

        // Same-ID local installed package must never inherit a lesson.
        var localImpostor = new ModDiscoverScreen.Listing(1, manifest("mica-and-talon", "MICA and TALON", "any"),
                localRow("mica-and-talon"));
        assertTrue(localImpostor.lesson().isEmpty());

        // A listing outside the verified manager population cannot borrow a bundled ID.
        var noOwner = new ModDiscoverScreen.Listing(-1, manifest("mica-and-talon", "MICA and TALON", "any"), bundledMica.row());
        assertTrue(noOwner.lesson().isEmpty());
        // Same-ID online / Marketplace listing must never inherit a lesson.
        var onlineImpostor = new ModDiscoverScreen.Listing(-1, new PlayerModBrowser.Card(
                "mica-and-talon", "MICA and TALON", "1.0", "Authors", "Online", "any",
                new PlayerModBrowser.Offer(1024, true, false, false)), null);
        var bundledCard = new ModDiscoverScreen.Listing(-1, new PlayerModBrowser.Card(
                "mica-and-talon", "MICA and TALON", "1.0", "Authors", "Included", "any", null), null);
        assertEquals(lesson, bundledCard.lesson());
        assertTrue(onlineImpostor.lesson().isEmpty());

        // A local or invalid manager row is rejected, even with a curated ID.
        var forgedLocal = new ModDiscoverScreen.Listing(2, manifest("flappy-tails", "Flappy Tails", "s3k"),
                localRow("flappy-tails"));
        assertTrue(forgedLocal.lesson().isEmpty());
        var errorRow = new RowView("flappy-tails", "Flappy Tails", "S3K", false, false, false,
                List.of("BUNDLED", "ERROR"));
        assertTrue(new ModDiscoverScreen.Listing(3,
                manifest("flappy-tails", "Flappy Tails", "s3k"), errorRow).lesson().isEmpty());

        // Same ID with wrong base game is rejected so wrong ROM commands are never shown.
        var wrongGame = new ModDiscoverScreen.Listing(4, manifest("flappy-tails", "Flappy Tails", "s1"),
                bundledRow("flappy-tails", true));
        assertTrue(wrongGame.lesson().isEmpty());

        // Unlisted bundled mods (including non-examples/ mods such as time-attack and boss-rush) have no lesson.
        for (String unlisted : List.of("time-attack", "boss-rush", "eggmans-sky", "infinite-sonic")) {
            var listing = new ModDiscoverScreen.Listing(5, manifest(unlisted, unlisted, "s3k"),
                    bundledRow(unlisted, true));
            assertTrue(listing.lesson().isEmpty(), "Expected no lesson for " + unlisted);
        }
    }

    @Test void buildIdentityAndDetailLinesIncludeCreditsLicencePathEditAndCommands() {
        var prerelease = new BuildIdentity("0.9.0-prerelease", "166574636", false);
        var dirty = new BuildIdentity("0.9.0-prerelease", "166574636", true);
        var release = new BuildIdentity("0.9.0", "", false);

        assertTrue(DiscoverExampleLessons.formatKitIdentity(prerelease).contains("0.9.0-prerelease-166574636"));
        assertTrue(DiscoverExampleLessons.formatKitIdentity(prerelease).contains("sourceCommit"));
        assertTrue(DiscoverExampleLessons.formatKitIdentity(dirty).contains("--allow-dirty"));
        assertTrue(DiscoverExampleLessons.formatKitIdentity(release).contains("OpenGGF 0.9.0"));
        assertFalse(DiscoverExampleLessons.formatKitIdentity(release).contains("sourceCommit"));

        Lesson mica = DiscoverExampleLessons.curated().stream()
                .filter(l -> l.modId().equals("mica-and-talon")).findFirst().orElseThrow();
        var lines = DiscoverExampleLessons.detailLines(mica,
                "Raiscan", prerelease, 290);
        String combined = String.join("\n", lines.stream().map(DiscoverExampleLessons.Line::text).toList())
                .replace("/\n", "/").replace("\n", " ");
        assertTrue(combined.contains("EDIT IN CREATOR KIT"));
        assertTrue(combined.contains("Raiscan"));
        assertTrue(combined.contains("MIT License"));
        assertTrue(combined.contains("examples/mica-and-talon/LICENSE"));
        assertTrue(combined.contains("0.9.0-prerelease-166574636"));
        assertTrue(combined.contains("examples/mica-and-talon"));
        assertTrue(combined.contains("audio-manifest.yaml"));
        assertTrue(combined.contains("s2-hud.png"));
        assertTrue(combined.contains("build_project.py"));
        assertTrue(combined.contains("--test --testkit"));
        assertTrue(combined.contains("handbook/guides/discover-examples.md"));
    }

    @Test void curatedLessonsMatchExportedSourcesWhenRunInRepositoryCheckout() {
        Path examplesRoot = Path.of("examples");
        Path docsRoot = Path.of("docs/modding");
        if (!Files.isDirectory(examplesRoot) || !Files.isDirectory(docsRoot)) {
            return;
        }
        assertFalse(DiscoverExampleLessons.curated().isEmpty());
        for (Lesson lesson : DiscoverExampleLessons.curated()) {
            Path project = examplesRoot.resolve(lesson.modId());
            assertTrue(Files.isRegularFile(project.resolve("LICENSE")), "Missing LICENSE for " + lesson.modId());
            assertTrue(Files.isRegularFile(project.resolve("src/main/resources/META-INF/openggf-mod.yaml")),
                    "Missing manifest for " + lesson.modId());
            assertTrue(Files.isRegularFile(project.resolve(lesson.firstEditFile())),
                    "Missing first edit file for " + lesson.modId() + ": " + lesson.firstEditFile());
            if (!lesson.secondaryEditFile().isEmpty()) {
                Path expected = lesson.modId().equals("mica-and-talon")
                        && lesson.secondaryEditFile().startsWith("src/main/resources/art/")
                        ? project.resolve(lesson.secondaryEditFile().substring("src/main/resources/".length()))
                        : project.resolve(lesson.secondaryEditFile());
                assertTrue(Files.isRegularFile(expected), "Missing secondary edit file: " + expected);
            }
            for (String guide : lesson.guidePath().split(",")) {
                String trimmed = guide.trim();
                assertTrue(trimmed.startsWith("handbook/"), trimmed);
                Path doc = docsRoot.resolve(trimmed.substring("handbook/".length()));
                assertTrue(Files.isRegularFile(doc), "Missing guide: " + doc);
            }
        }
    }

    private static ModManifest manifest(String id, String name, String game) {
        return new ModManifest(1, id, name, SemanticVersion.parse("0.1.0"), List.of("OpenGGF contributors"),
                "Example description.", VersionRange.parse("*"), ModType.PATCH, game, "sample.Mod",
                List.of(), Map.of(), Map.of(), null, OptionalInt.empty());
    }

    private static RowView bundledRow(String id, boolean enabled) {
        return new RowView(id, id, "S3K", enabled, true, false, List.of("BUNDLED"));
    }

    private static RowView localRow(String id) {
        return new RowView(id, id, "S3K", false, true, false, List.of());
    }

}
