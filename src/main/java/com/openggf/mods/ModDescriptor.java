package com.openggf.mods;

import com.openggf.io.SnapshotModAssetRoot;
import com.openggf.mods.settings.SettingsDeclaration;

import java.nio.file.Path;
import java.util.List;
import java.util.Objects;

/**
 * Valid manifest metadata and immutable-content identity for one packed mod. {@code messages}
 * is the mod's {@code i18n/} catalog once validated. {@code settings} is absent for mods
 * without a valid settings declaration.
 */
public record ModDescriptor(Path jarPath, ModManifest manifest, String sha256,
                            boolean containsCode, List<ModFinding> findings,
                            SnapshotModAssetRoot retainedSource, ModMessageCatalog messages,
                            SettingsDeclaration settings) implements ModCatalogEntry {
    public ModDescriptor(Path jarPath, ModManifest manifest, String sha256,
                         boolean containsCode, List<ModFinding> findings,
                         SnapshotModAssetRoot retainedSource, ModMessageCatalog messages) {
        this(jarPath, manifest, sha256, containsCode, findings, retainedSource, messages, null);
    }
    public ModDescriptor(Path jarPath, ModManifest manifest, String sha256,
                         boolean containsCode, List<ModFinding> findings) {
        this(jarPath,manifest,sha256,containsCode,findings,null);
    }
    public ModDescriptor(Path jarPath, ModManifest manifest, String sha256,
                         boolean containsCode, List<ModFinding> findings,
                         SnapshotModAssetRoot retainedSource) {
        this(jarPath, manifest, sha256, containsCode, findings, retainedSource, null);
    }
    public ModDescriptor {
        Objects.requireNonNull(jarPath, "jarPath");
        Objects.requireNonNull(manifest, "manifest");
        Objects.requireNonNull(sha256, "sha256");
        if (!isLowerHexSha256(sha256)) {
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

    static boolean isLowerHexSha256(String value) {
        if (value == null || value.length() != 64) return false;
        for (int i = 0; i < 64; i++) {
            char c = value.charAt(i);
            if (!((c >= '0' && c <= '9') || (c >= 'a' && c <= 'f'))) return false;
        }
        return true;
    }
}
