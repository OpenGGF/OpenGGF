package com.openggf.mods.settings;

import com.openggf.game.ModKeySyntax;
import com.openggf.game.ModSettingsHost;
import com.openggf.graphics.PixelFont;
import com.openggf.mods.EffectiveModCatalog;
import com.openggf.mods.ModMessageCatalog;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Validated catalog of enabled mods that declare optional {@value ModSettingsSchemaParser#SETTINGS_PATH}
 * controls, bound to each owner's isolated {@link ModSettingsStore}.
 *
 * <p>Unconfigured mods (those without a settings schema file) are ignored cleanly. Mods with a
 * malformed schema are rejected before use and recorded as findings without affecting other mods.
 * Runs inside the game or isolated worker process, where verified mod snapshots and the selection's
 * save root live.</p>
 */
public final class ModSettingsCatalog implements ModSettingsHost {
    public static final ModSettingsCatalog EMPTY = new ModSettingsCatalog(List.of());

    public record OwnerEntry(String ownerId, String displayName, String description,
                             ModSettingsSchema schema, ModMessageCatalog messages,
                             ModSettingsStore store) {
        public OwnerEntry {
            ownerId = ModKeySyntax.requireManifestId(ownerId);
            Objects.requireNonNull(displayName, "displayName");
            Objects.requireNonNull(description, "description");
            Objects.requireNonNull(schema, "schema");
            messages = messages == null ? ModMessageCatalog.none(ownerId) : messages;
            Objects.requireNonNull(store, "store");
        }
    }

    private final List<OwnerEntry> entries;
    private final Map<String, OwnerEntry> byOwner;

    private ModSettingsCatalog(List<OwnerEntry> entries) {
        this.entries = List.copyOf(entries);
        this.byOwner = entries.stream().collect(java.util.stream.Collectors.toUnmodifiableMap(
                OwnerEntry::ownerId, java.util.function.Function.identity()));
    }

    public static ModSettingsCatalog of(List<OwnerEntry> entries) {
        return entries.isEmpty() ? EMPTY : new ModSettingsCatalog(entries);
    }

    /** The boot catalogue has already validated declarations against its immutable snapshots. */
    public static ModSettingsCatalog fromEffectiveCatalog(EffectiveModCatalog effective, Path saveRoot) {
        List<OwnerEntry> entries = new ArrayList<>();
        for (var descriptor : effective.orderedEnabled()) {
            if (descriptor.settings() == null) continue;
            String owner = descriptor.manifest().id();
            entries.add(new OwnerEntry(owner, descriptor.displayName(), descriptor.displayDescription(),
                    descriptor.settings(), descriptor.messages(), ModSettingsStore.forOwner(saveRoot, owner)));
        }
        return of(entries);
    }

    public OwnerEntry owner(String ownerId) {
        OwnerEntry found = byOwner.get(Objects.requireNonNull(ownerId, "ownerId"));
        if (found == null) throw new IllegalArgumentException("Unknown settings owner: " + ownerId);
        return found;
    }

    @Override
    public List<OwnerSummary> owners() {
        List<OwnerSummary> summaries = new ArrayList<>(entries.size());
        for (OwnerEntry entry : entries) {
            ModSettingsStore.LoadResult loaded = entry.store().load(entry.schema());
            ModSettingsDraft draft = new ModSettingsDraft(entry.schema(), loaded);
            summaries.add(new OwnerSummary(
                    entry.ownerId(),
                    entry.displayName(),
                    entry.description(),
                    entry.schema().entries().size(),
                    draft.anyNonDefault(),
                    loaded.recovered()));
        }
        return List.copyOf(summaries);
    }

    @Override
    public Editor open(String ownerId, PixelFont font, boolean pausedGame) {
        return new ModSettingsScreen(owner(ownerId), font, pausedGame);
    }

}
