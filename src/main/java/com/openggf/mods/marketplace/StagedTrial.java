package com.openggf.mods.marketplace;

import com.openggf.game.ModKeySyntax;
import com.openggf.mods.SemanticVersion;

import java.time.Instant;
import java.util.List;
import java.util.Objects;

/**
 * Immutable handle for a staged one-use trial package. Staging a trial never mutates the active
 * profile; call {@link IsolatedPackageManager#consumeTrial(String)} once to claim and reverify it.
 */
public record StagedTrial(
        String trialId,
        String modId,
        SemanticVersion version,
        Instant createdAt,
        Instant expiresAt,
        List<VerifiedArtifact> stagedArtifacts) {

    public StagedTrial {
        trialId = MarketplaceSyntax.requireTrialId(trialId);
        modId = ModKeySyntax.requireManifestId(modId);
        version = Objects.requireNonNull(version, "version");
        createdAt = Objects.requireNonNull(createdAt, "createdAt");
        expiresAt = Objects.requireNonNull(expiresAt, "expiresAt");
        stagedArtifacts = List.copyOf(Objects.requireNonNull(stagedArtifacts, "stagedArtifacts"));
    }
}
