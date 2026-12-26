package com.openggf.mods.settings;

import com.openggf.game.ModKeySyntax;
import com.openggf.game.ModSettingsHost;
import com.openggf.graphics.PixelFont;
import com.openggf.mods.ModMessageCatalog;
import com.openggf.mods.code.OwnedModSettings;
import com.openggf.mods.ui.ModSettingsMenu;

import java.util.List;
import java.util.Objects;

/** One menu in registration order. Each owner keeps its own storage handle, editor and file format. */
public final class ModSettingsCatalog implements ModSettingsHost {
    private interface Page {
        String ownerId();
        OwnerSummary summary();
        Editor open(PixelFont font, boolean pausedGame);
    }

    public record OwnerEntry(String ownerId, String displayName, String description,
                             ModSettingsSchema schema, ModMessageCatalog messages,
                             ModSettingsStore store) implements Page {
        public OwnerEntry {
            ownerId = ModKeySyntax.requireManifestId(ownerId);
            Objects.requireNonNull(displayName, "displayName");
            Objects.requireNonNull(description, "description");
            Objects.requireNonNull(schema, "schema");
            messages = messages == null ? ModMessageCatalog.none(ownerId) : messages;
            Objects.requireNonNull(store, "store");
        }

        @Override public OwnerSummary summary() {
            var loaded = store.load(schema);
            return new OwnerSummary(ownerId, displayName, description, schema.entries().size(),
                    new ModSettingsDraft(schema, loaded).anyNonDefault(), loaded.recovered());
        }

        @Override public Editor open(PixelFont font, boolean pausedGame) {
            return new ModSettingsScreen(this, font, pausedGame);
        }
    }

    private record GroupedEntry(OwnedModSettings owner, GroupedSettingsSchema schema) implements Page {
        @Override public String ownerId() { return owner.id(); }

        @Override public OwnerSummary summary() {
            int rows = 0;
            boolean changed = false;
            for (var file : schema.files()) {
                for (var group : file.groups()) rows += group.rows().size();
                if (changed) continue;
                try {
                    changed = new GroupedSettingsDraft(owner.storage(), file).anyNonDefault();
                } catch (IllegalArgumentException unreadable) {
                    // The editor reports the problem on entry to this file and never replaces it.
                }
            }
            return new OwnerSummary(ownerId(), owner.name(), owner.description(), rows, changed, false);
        }

        @Override public Editor open(PixelFont font, boolean pausedGame) {
            return new ModSettingsMenu(owner, schema, font);
        }
    }

    private final List<Page> pages;

    private ModSettingsCatalog(List<? extends Page> pages) {
        this.pages = List.copyOf(pages);
    }

    public static ModSettingsCatalog of(List<OwnerEntry> entries) {
        return new ModSettingsCatalog(entries);
    }

    /** Use only successfully registered owners, including any disables since launch. */
    public static ModSettingsCatalog fromRegistered(List<OwnedModSettings> owners) {
        return new ModSettingsCatalog(owners.stream().map(ModSettingsCatalog::page).toList());
    }

    private static Page page(OwnedModSettings owner) {
        return switch (owner.schema()) {
            case GroupedSettingsSchema schema -> new GroupedEntry(owner, schema);
            case ModSettingsSchema schema -> new OwnerEntry(owner.id(), owner.name(), owner.description(),
                    schema, owner.messages(), new ModSettingsStore(owner.storage()));
        };
    }

    @Override public List<OwnerSummary> owners() { return pages.stream().map(Page::summary).toList(); }

    @Override public Editor open(String ownerId, PixelFont font, boolean pausedGame) {
        return pages.stream().filter(page -> page.ownerId().equals(ownerId)).findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Unknown settings owner: " + ownerId))
                .open(font, pausedGame);
    }
}
