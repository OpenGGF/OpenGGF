package com.openggf.mods;

import java.nio.file.Path;
import java.util.List;
import java.util.Objects;
import com.openggf.io.SnapshotModAssetRoot;
import com.openggf.mods.settings.ModSettingsSchema;

/**
 * Valid manifest metadata and immutable-content identity for one packed mod. {@code messages}
 * is the mod's {@code i18n/} catalog once validation has read it, and empty before.
 */
public record ModDescriptor(Path jarPath, ModManifest manifest, String sha256,
                            boolean containsCode, List<ModFinding> findings,
                            SnapshotModAssetRoot retainedSource, ModMessageCatalog messages,
                            ModSettingsSchema settings)
        implements ModCatalogEntry {
    public ModDescriptor(Path jarPath, ModManifest manifest, String sha256,
                         boolean containsCode, List<ModFinding> findings) {
        this(jarPath,manifest,sha256,containsCode,findings,null);
    }
    public ModDescriptor(Path jarPath, ModManifest manifest, String sha256,
                         boolean containsCode, List<ModFinding> findings,
                         SnapshotModAssetRoot retainedSource) {
        this(jarPath, manifest, sha256, containsCode, findings, retainedSource, null);
    }
    public ModDescriptor(Path jarPath, ModManifest manifest, String sha256,
                         boolean containsCode, List<ModFinding> findings,
                         SnapshotModAssetRoot retainedSource, ModMessageCatalog messages) {
        this(jarPath, manifest, sha256, containsCode, findings, retainedSource, messages, ModSettingsSchema.EMPTY);
    }
    public ModDescriptor {
        Objects.requireNonNull(settings, "settings");
        Objects.requireNonNull(jarPath, "jarPath");
        Objects.requireNonNull(manifest, "manifest");
        Objects.requireNonNull(sha256, "sha256");
        if (!sha256.matches("[0-9a-f]{64}")) {
            throw new IllegalArgumentException("sha256 must be 64 lowercase hexadecimal characters");
        }
        findings = List.copyOf(Objects.requireNonNull(findings, "findings"));
        if (messages == null) messages = ModMessageCatalog.none(manifest.id());
        else if (!messages.ownerModId().equals(manifest.id()))
            throw new IllegalArgumentException("Catalog belongs to another mod");
    }

    /** The same descriptor with new findings, keeping its retained source and catalog. */
    public ModDescriptor withFindings(List<ModFinding> replacement) {
        return new ModDescriptor(jarPath, manifest, sha256, containsCode, replacement, retainedSource, messages, settings);
    }

    /** The mod's display name in the player's language ({@code mod.name}), else the manifest's. */
    public String displayName() {
        return messages.textOr(ModMessageCatalog.MOD_NAME, manifest.name());
    }

    /** The mod's description in the player's language ({@code mod.description}), else the manifest's. */
    public String displayDescription() {
        return messages.textOr(ModMessageCatalog.MOD_DESCRIPTION, manifest.description());
    }

    public boolean hasErrors() {
        return findings.stream().anyMatch(finding -> finding.severity() == ModFindingSeverity.ERROR);
    }

    @Override
    public Path sourcePath() {
        return jarPath;
    }
}
