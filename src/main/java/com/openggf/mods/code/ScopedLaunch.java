package com.openggf.mods.code;

import com.openggf.catalog.StockGameCatalog;
import com.openggf.mods.EffectiveModCatalog;
import com.openggf.mods.ModDependency;
import com.openggf.mods.ModType;

import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Interprets installed mod metadata for launch scoping and the hub's mod counts. */
public final class ScopedLaunch {
    private ScopedLaunch() { }

    public static boolean contributesTo(ModRegistrationPlan plan, String gameId) {
        if (plan == null) return false;
        return plan.explicitPatches().stream().anyMatch(patch -> gameId.equals(patch.baseGameId()))
                || !plan.characters().isEmpty()
                || !plan.mutators().isEmpty() && StockGameCatalog.isCartridgeCode(gameId)
                || !plan.physicsTransforms().isEmpty()
                || !plan.objectFactories().isEmpty() || !plan.serviceBundles().isEmpty()
                || plan.requiredDisplayAspect() != null;
    }

    public static Set<String> owners(EffectiveModCatalog catalog, String gameOwner) {
        if (gameOwner == null) {
            var candidates = new HashSet<String>();
            for (var mod : catalog.orderedEnabled()) {
                var manifest = mod.manifest();
                if (manifest.type() == ModType.PATCH && manifest.dependencies().stream()
                        .map(ModDependency::id).allMatch(candidates::contains)) candidates.add(manifest.id());
            }
            return Set.copyOf(candidates);
        }
        var dependencies = new HashMap<String, List<ModDependency>>();
        for (var mod : catalog.orderedEnabled()) {
            dependencies.put(mod.manifest().id(), mod.manifest().dependencies());
        }
        var selected = new HashSet<String>();
        var pending = new ArrayDeque<String>();
        pending.add(gameOwner);
        while (!pending.isEmpty()) {
            String id = pending.removeFirst();
            if (selected.add(id)) {
                dependencies.getOrDefault(id, List.of()).stream()
                        .map(ModDependency::id).forEach(pending::addLast);
            }
        }
        return Set.copyOf(selected);
    }
}
