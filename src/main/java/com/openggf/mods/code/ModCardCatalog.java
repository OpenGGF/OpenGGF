package com.openggf.mods.code;

import com.openggf.game.MasterTitleEntry;
import com.openggf.game.patch.ModuleResolutionService.PatchPlan;
import com.openggf.game.patch.PatchOwner;
import com.openggf.mods.EffectiveModCatalog;
import com.openggf.mods.ModDependency;
import com.openggf.mods.ModDescriptor;
import com.openggf.mods.ModType;

import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

/** Classifies only committed registrations. No creator callbacks during shelf refresh or drawing. */
public final class ModCardCatalog {
    // These released 0.8 games replace a stock game's rules with an ordinary GamePatch.
    // That registration on its own is indistinguishable from a modifier.
    // Mirror their activatesFor predicates. Each starts solo, including both S2 leaders.
    private record PatchGame(String entrypoint, Set<String> leaders) { }
    private static final Map<String, PatchGame> PATCH_GAMES = Map.of(
            "infinite-sonic", new PatchGame("infinite.InfiniteSonicMod", Set.of("sonic")),
            "putt-putt-paradise", new PatchGame("paradise.PuttPuttParadiseMod", Set.of("sonic", "tails")),
            "sonic-survivors", new PatchGame("survivors.SurvivorsMod", Set.of("sonic", "tails")));

    private final EffectiveModCatalog enabled;
    private final Map<String, MasterTitleEntry.ModGame> games = new HashMap<>();
    private final Set<String> stock = new LinkedHashSet<>();

    public ModCardCatalog(EffectiveModCatalog enabled, ModRuntime runtime) {
        this.enabled = enabled;
        // A title-only owner can still be a library required by an ordinary patch.
        Set<String> eligible = new LinkedHashSet<>();
        for (ModDescriptor descriptor : enabled.orderedEnabled()) {
            var manifest = descriptor.manifest();
            String id = manifest.id();
            var plan = runtime.registrationPlans().get(id);
            if (com.openggf.catalog.StockGameCatalog.isStockCode(id) || manifest.type() != ModType.PATCH
                    || runtime.runtimeDisabledOwners().contains(id)
                    || descriptor.containsCode() && plan == null) continue;
            boolean title = plan != null && runtime.titleEntries().stream().anyMatch(entry -> entry.ownerModId().equals(id));
            PatchGame game = PATCH_GAMES.get(id);
            boolean takeover = game != null && game.entrypoint().equals(manifest.entrypoint())
                    && plan != null && !plan.explicitPatches().isEmpty();
            boolean startup = plan != null && plan.startupScene() != null;
            if (title || startup || takeover) {
                games.put(id, new MasterTitleEntry.ModGame(id, descriptor.displayName(), manifest.baseGame(),
                        title, takeover ? game.leaders() : Set.of()));
            }
            if (startup || takeover
                    || !manifest.dependencies().stream().map(ModDependency::id).allMatch(eligible::contains)) continue;
            eligible.add(id);
            if (!title || plan.hasContent() || !plan.explicitPatches().isEmpty()
                    || !manifest.audioOverrides().isEmpty() || !manifest.sfxOverrides().isEmpty() || !manifest.artOverrides().isEmpty()
                    || manifest.patternWindows().isPresent() || manifest.campaign() != null || manifest.insertAfter() != null) {
                stock.add(id);
            }
        }
        includeDependencies(stock);
    }

    public boolean stockOwner(String id) { return stock.contains(id); }

    public MasterTitleEntry.ModGame game(String id) { return games.get(id); }

    /** Effective order is topological. Walk it backwards to collect the transitive requirements. */
    public Set<String> owners(String selected) {
        if (selected == null) return Set.copyOf(stock);
        Set<String> result = new LinkedHashSet<>();
        result.add(selected);
        includeDependencies(result);
        return Set.copyOf(result);
    }

    private void includeDependencies(Set<String> result) {
        for (var descriptor : enabled.orderedEnabled().reversed()) {
            var manifest = descriptor.manifest();
            if (result.contains(manifest.id()))
                manifest.dependencies().forEach(dependency -> result.add(dependency.id()));
        }
    }

    /** The hub queries stock teams from the discovery pass, before the first launch. */
    public PatchPlan stockPlan(PatchPlan full) {
        Predicate<PatchOwner> allowed = owner -> owner instanceof PatchOwner.Mod mod && stock.contains(mod.modId());
        var required = new HashMap<PatchOwner, Set<PatchOwner>>();
        var ordering = new HashMap<PatchOwner, Set<PatchOwner>>();
        full.ownerDependencies().forEach((owner, deps) -> {
            if (allowed.test(owner)) required.put(owner, deps);
        });
        full.orderingDependencies().forEach((owner, deps) -> {
            if (allowed.test(owner)) ordering.put(owner, deps.stream().filter(allowed).collect(java.util.stream.Collectors.toSet()));
        });
        return new PatchPlan(full.registrations().stream().filter(p -> allowed.test(p.owner())).toList(), required, ordering);
    }
}
