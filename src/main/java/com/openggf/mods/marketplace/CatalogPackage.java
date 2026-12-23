package com.openggf.mods.marketplace;

import com.openggf.game.ModKeySyntax;
import com.openggf.mods.SemanticVersion;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/**
 * Immutable catalog package grouping all published releases for one mod ID.
 */
public record CatalogPackage(
        String modId,
        String displayName,
        String summary,
        List<CatalogRelease> releases) {

    public static final int MAX_DISPLAY_NAME_CHARS = 128;
    public static final int MAX_SUMMARY_CHARS = 512;
    public static final int MAX_RELEASES_PER_PACKAGE = 256;

    public CatalogPackage {
        modId = ModKeySyntax.requireManifestId(modId);
        displayName = MarketplaceSyntax.requireSafeText(displayName, "displayName", MAX_DISPLAY_NAME_CHARS, false);
        summary = MarketplaceSyntax.requireSafeText(summary, "summary", MAX_SUMMARY_CHARS, true);
        Objects.requireNonNull(releases, "releases");
        if (releases.isEmpty()) {
            throw new IllegalArgumentException("Catalog package must declare at least one release: " + modId);
        }
        if (releases.size() > MAX_RELEASES_PER_PACKAGE) {
            throw new IllegalArgumentException(
                    "Catalog package " + modId + " exceeds " + MAX_RELEASES_PER_PACKAGE + " releases");
        }
        List<CatalogRelease> sorted = new ArrayList<>(releases.size());
        Set<SemanticVersion> versions = new HashSet<>();
        for (CatalogRelease release : releases) {
            Objects.requireNonNull(release, "release");
            if (!release.modId().equals(modId)) {
                throw new IllegalArgumentException(
                        "Release modId " + release.modId() + " does not match package modId " + modId);
            }
            if (!versions.add(release.version())) {
                throw new IllegalArgumentException(
                        "Duplicate release version " + release.version() + " for package " + modId);
            }
            sorted.add(release);
        }
        sorted.sort(Comparator.comparing(CatalogRelease::version));
        releases = List.copyOf(sorted);
    }

    public Optional<CatalogRelease> findRelease(SemanticVersion version) {
        Objects.requireNonNull(version, "version");
        for (CatalogRelease release : releases) {
            if (release.version().equals(version)) {
                return Optional.of(release);
            }
        }
        return Optional.empty();
    }

    public CatalogRelease latestRelease() {
        return releases.get(releases.size() - 1);
    }
}
