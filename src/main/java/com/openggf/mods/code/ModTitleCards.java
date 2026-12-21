package com.openggf.mods.code;

import com.openggf.game.MasterTitleEntry;
import com.openggf.mods.ModCardArt;
import com.openggf.mods.ModCatalog;
import com.openggf.mods.ModDescriptor;
import com.openggf.mods.ModFindingSeverity;
import com.openggf.mods.ModManifest;
import com.openggf.mods.ModType;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.function.Predicate;
import java.util.function.Function;

/** Projects validated package data into the hub without opening a creator callback. */
public final class ModTitleCards {
    private ModTitleCards() { }

    public static List<MasterTitleEntry> entries(ModCatalog catalog, ModRuntime runtime,
            Predicate<String> canContinue) {
        var effective = new LinkedHashMap<String, ModDescriptor>();
        catalog.effective().orderedEnabled().forEach(descriptor -> effective.put(descriptor.manifest().id(), descriptor));
        var discovered = new LinkedHashMap<String, ModDescriptor>();
        catalog.scanned().stream().filter(ModDescriptor.class::isInstance).map(ModDescriptor.class::cast)
                .filter(descriptor -> descriptor.findings().stream().noneMatch(f -> f.severity() == ModFindingSeverity.ERROR))
                .forEach(descriptor -> discovered.putIfAbsent(descriptor.manifest().id(), descriptor));
        effective.forEach(discovered::put);
        var registered = runtime == null ? java.util.Set.<String>of() : runtime.registrationPlans().keySet();
        var disabled = runtime == null ? java.util.Set.<String>of() : runtime.runtimeDisabledOwners();
        var cards = new ArrayList<MasterTitleEntry>();
        for (var descriptor : discovered.values()) {
            var manifest = descriptor.manifest();
            if (manifest.type() == ModType.PATCH) continue;
            String owner = manifest.id();
            boolean ready = effective.containsKey(owner) && registered.contains(owner) && !disabled.contains(owner);
            boolean standalone = manifest.type() == ModType.STANDALONE;
            if (manifest.cards().isEmpty() && !ready) continue;
            boolean saved = standalone && ready && canContinue.test(owner);
            cards.addAll(entries(descriptor, ready, saved));
        }
        return List.copyOf(cards);
    }

    /** Shared by the hub and the art capture, which supplies its own launch availability. */
    public static List<MasterTitleEntry> entries(ModDescriptor descriptor, boolean ready, boolean saved) {
        return entries(descriptor.manifest(), descriptor.displayName(), ready, saved,
                path -> () -> ModCardArt.read(descriptor, path));
    }

    public static List<MasterTitleEntry> entries(ModManifest manifest, boolean ready, boolean saved,
            Function<String, MasterTitleEntry.ArtSource> artSource) {
        return entries(manifest, manifest.name(), ready, saved, artSource);
    }

    private static List<MasterTitleEntry> entries(ModManifest manifest, String displayName,
            boolean ready, boolean saved, Function<String, MasterTitleEntry.ArtSource> artSource) {
        String owner = manifest.id();
        boolean standalone = manifest.type() == ModType.STANDALONE;
        if (manifest.type() == ModType.PATCH) return List.of();
        if (manifest.cards().isEmpty()) return List.of(standalone
                ? new MasterTitleEntry.Standalone(owner, null, displayName, null, null, ready, saved, null)
                : new MasterTitleEntry.ModGame(owner, null, displayName, null, manifest.baseGame(), null, ready, null));
        return manifest.cards().stream().<MasterTitleEntry>map(card -> {
            MasterTitleEntry.ArtSource art = card.art() == null ? null : artSource.apply(card.art());
            String title = card.title().equals(manifest.name()) ? displayName : card.title();
            return standalone
                    ? new MasterTitleEntry.Standalone(owner, card.id(), title, card.subtitle(), card.entry(),
                            ready, saved && card.entry() == null, art)
                    : new MasterTitleEntry.ModGame(owner, card.id(), title, card.subtitle(), manifest.baseGame(),
                            card.entry(), ready, art);
        }).toList();
    }
}
