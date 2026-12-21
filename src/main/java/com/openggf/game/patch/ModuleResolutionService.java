package com.openggf.game.patch;

import com.openggf.configuration.SonicConfigurationService;
import com.openggf.game.GameId;
import com.openggf.game.GameModule;
import com.openggf.game.mutators.MutatorHostPatch;
import com.openggf.game.mutators.MutatorSetupPage;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Predicate;

/**
 * Engine-owned patch registry and resolver. Built-ins are immutable; each launch
 * supplies a frozen mod plan through a fresh {@link ResolutionContext}.
 */
@com.openggf.game.ModApi
public final class ModuleResolutionService {

    @com.openggf.game.ModApi
    public enum LaunchPolicy {
        STANDARD,
        DETERMINISTIC
    }

    /** Supplies a frozen mod contribution plan for one launch. */
    @FunctionalInterface
    @com.openggf.game.ModApi
    public interface PatchPlanSource {
        PatchPlan scan(PatchEnablement enablement);
    }

    @com.openggf.game.ModApi
    public record PatchPlan(List<RegisteredPatch> registrations,
            Map<PatchOwner, ? extends Set<PatchOwner>> ownerDependencies,
            Map<PatchOwner, ? extends Set<PatchOwner>> orderingDependencies) {
        public PatchPlan {
            registrations = List.copyOf(Objects.requireNonNull(registrations, "registrations"));
            Map<PatchOwner, Set<PatchOwner>> frozenDependencies = new java.util.LinkedHashMap<>();
            Objects.requireNonNull(ownerDependencies, "ownerDependencies")
                    .forEach((owner, dependencies) -> frozenDependencies.put(
                            Objects.requireNonNull(owner, "dependency owner"),
                            Set.copyOf(Objects.requireNonNull(dependencies, "owner dependencies"))));
            ownerDependencies = Map.copyOf(frozenDependencies);
            Map<PatchOwner, Set<PatchOwner>> frozenOrder = new java.util.LinkedHashMap<>();
            Objects.requireNonNull(orderingDependencies, "orderingDependencies").forEach((owner, predecessors) ->
                    frozenOrder.put(Objects.requireNonNull(owner), Set.copyOf(Objects.requireNonNull(predecessors))));
            orderingDependencies = Map.copyOf(frozenOrder);
        }

        public PatchPlan(List<RegisteredPatch> registrations, Map<PatchOwner, ? extends Set<PatchOwner>> ownerDependencies) {
            this(registrations, ownerDependencies, Map.of());
        }
        public static PatchPlan empty() {
            return new PatchPlan(List.of(), Map.of());
        }
    }

    @com.openggf.game.ModApi
    public record MainCharacterAvailability(List<String> characters,
            com.openggf.game.PlayableCharacterRegistry registry) {
        public MainCharacterAvailability {
            characters = List.copyOf(characters);
            Objects.requireNonNull(registry, "registry");
        }
    }

    /** One immutable plan/context shared by every decision in a single launch. */
    @com.openggf.game.ModApi
    public static final class PreparedLaunch {
        private final ModuleResolutionService owner;
        private final ResolutionContext context;

        private PreparedLaunch(ModuleResolutionService owner, ResolutionContext context) {
            this.owner = owner;
            this.context = context;
        }
    }

    private final List<RegisteredPatch> builtIns;
    private final PatchEnablement enablement;
    private final Predicate<LogicalRom> prerequisiteAvailable;
    private final PatchContext patchContext;
    private final PatchPlanSource patchPlanSource;
    private volatile PatchEnablement installedEnablement;
    private volatile PatchPlanSource installedPatchPlanSource;

    public ModuleResolutionService(List<RegisteredPatch> builtIns,
            PatchEnablement enablement, LogicalRomResolver logicalRoms,
            SonicConfigurationService configService) {
        this(builtIns, enablement, logicalRoms, configService, ignored -> PatchPlan.empty());
    }

    public ModuleResolutionService(List<RegisteredPatch> builtIns,
            PatchEnablement enablement, LogicalRomResolver logicalRoms,
            SonicConfigurationService configService, PatchPlanSource patchPlanSource) {
        this(builtIns, enablement, logicalRoms::isAvailable,
                new PatchContext(logicalRoms::openOrThrow, configService), patchPlanSource);
    }

    private ModuleResolutionService(List<RegisteredPatch> builtIns,
            PatchEnablement enablement, Predicate<LogicalRom> prerequisiteAvailable,
            PatchContext patchContext, PatchPlanSource patchPlanSource) {
        this.builtIns = List.copyOf(Objects.requireNonNull(builtIns, "builtIns"));
        this.enablement = Objects.requireNonNull(enablement, "enablement");
        this.prerequisiteAvailable = Objects.requireNonNull(
                prerequisiteAvailable, "prerequisiteAvailable");
        this.patchContext = Objects.requireNonNull(patchContext, "patchContext");
        this.patchPlanSource = Objects.requireNonNull(patchPlanSource, "patchPlanSource");
        this.installedEnablement = this.enablement;
        this.installedPatchPlanSource = this.patchPlanSource;
        ResolutionContext.create(enablement, this.builtIns, Map.of());
        for (RegisteredPatch registration : this.builtIns) {
            if (!(registration.owner() instanceof PatchOwner.BuiltIn)) {
                throw new IllegalArgumentException(
                        "Built-in registry contains mod-owned patch " + registration.namespacedId());
            }
        }
    }
    /** Installs the boot-frozen mod policy and fresh-per-launch registration source. */
    public synchronized void installModPlanSource(PatchEnablement enablement,
                                                   PatchPlanSource source) {
        // This service is also exposed through expert read/query views. Installing
        // a live owner publication source remains engine orchestration authority.
        ClassLoader caller = com.openggf.util.EngineCallerAccess
                .callerOutside(ModuleResolutionService.class).getClassLoader();
        if (caller != ModuleResolutionService.class.getClassLoader())
            throw new SecurityException("Only the engine may install the live mod plan source");
        installedEnablement = Objects.requireNonNull(enablement, "enablement");
        installedPatchPlanSource = Objects.requireNonNull(source, "source");
    }

    public static ModuleResolutionService forTests(PatchEnablement enablement) {
        return forTests(enablement, rom -> true);
    }

    static ModuleResolutionService forTests(PatchEnablement enablement,
            Predicate<LogicalRom> prerequisiteAvailable) {
        PatchContext context = new PatchContext(rom -> {
            throw new java.io.IOException("Logical ROM bytes unavailable in test resolver");
        }, SonicConfigurationService.createStandalone());
        return new ModuleResolutionService(List.of(), enablement,
                prerequisiteAvailable, context, ignored -> PatchPlan.empty());
    }

    static ModuleResolutionService forTests(List<RegisteredPatch> registrations,
            PatchEnablement enablement) {
        List<RegisteredPatch> builtIns = registrations.stream()
                .filter(registration -> registration.owner() instanceof PatchOwner.BuiltIn)
                .toList();
        List<RegisteredPatch> mods = registrations.stream()
                .filter(registration -> registration.owner() instanceof PatchOwner.Mod)
                .toList();
        PatchContext context = new PatchContext(rom -> {
            throw new java.io.IOException("Logical ROM bytes unavailable in test resolver");
        }, SonicConfigurationService.createStandalone());
        return new ModuleResolutionService(builtIns, enablement, rom -> true, context,
                ignored -> new PatchPlan(mods, Map.of()));
    }

    /** Creates the fresh per-launch context; mod registrations are never retained. */
    public ResolutionContext newContext(List<RegisteredPatch> frozenModPlan,
            Map<PatchOwner, ? extends Set<PatchOwner>> ownerDependencies) {
        return newContext(enablement, frozenModPlan, ownerDependencies);
    }

    private ResolutionContext newContext(PatchEnablement launchEnablement,
            List<RegisteredPatch> frozenModPlan,
            Map<PatchOwner, ? extends Set<PatchOwner>> ownerDependencies) {
        return newContext(launchEnablement, frozenModPlan, ownerDependencies, Map.of());
    }

    private ResolutionContext newContext(PatchEnablement launchEnablement,
            List<RegisteredPatch> frozenModPlan,
            Map<PatchOwner, ? extends Set<PatchOwner>> ownerDependencies,
            Map<PatchOwner, ? extends Set<PatchOwner>> orderingDependencies) {
        Objects.requireNonNull(frozenModPlan, "frozenModPlan");
        List<RegisteredPatch> combined = new ArrayList<>(builtIns.size() + frozenModPlan.size());
        combined.addAll(builtIns);
        for (RegisteredPatch registration : frozenModPlan) {
            if (!(registration.owner() instanceof PatchOwner.Mod)) {
                throw new IllegalArgumentException(
                        "Mod plan contains built-in-owned patch " + registration.namespacedId());
            }
            combined.add(registration);
        }
        return ResolutionContext.create(launchEnablement, combined, ownerDependencies, orderingDependencies);
    }

    /** Resolves one launch from the undecorated root module. */
    public GameModule resolveForLaunch(GameModule root, GameplayLaunchRequest request,
            LaunchPolicy policy) {
        return resolveForLaunch(prepareLaunch(policy), root, request);
    }

    public PreparedLaunch prepareLaunch(LaunchPolicy policy) {
        return prepareLaunch(policy, owner -> true);
    }

    PreparedLaunch prepareLaunch(LaunchPolicy policy, Predicate<String> admitOwner) {
        Objects.requireNonNull(policy, "policy");
        PatchEnablement configuredEnablement = installedEnablement;
        PatchEnablement scoped = new PatchEnablement() {
            @Override public boolean isEnabled(PatchOwner owner) {
                return configuredEnablement.isEnabled(owner)
                        && (!(owner instanceof PatchOwner.Mod mod) || admitOwner.test(mod.modId()));
            }
            @Override public int orderOf(PatchOwner owner) {
                return configuredEnablement.orderOf(owner);
            }
        };
        PatchPlanSource configuredSource = installedPatchPlanSource;
        PatchEnablement launchEnablement = policy == LaunchPolicy.DETERMINISTIC
                ? builtInsOnly(scoped) : scoped;
        // Deterministic surfaces must not touch external mod storage at all.
        PatchPlan plan = policy == LaunchPolicy.DETERMINISTIC
                ? PatchPlan.empty()
                : Objects.requireNonNull(configuredSource.scan(launchEnablement), "patch plan");
        return new PreparedLaunch(this, newContext(launchEnablement,
                plan.registrations(), plan.ownerDependencies(), plan.orderingDependencies()));
    }

    public GameModule resolveForLaunch(PreparedLaunch launch, GameModule root,
            GameplayLaunchRequest request) {
        ResolutionResult result = resolveForLaunchResult(launch, root, request);
        if (result instanceof ResolutionResult.Resolved resolved) {
            return resolved.module();
        }
        ResolutionResult.LaunchAborted aborted = (ResolutionResult.LaunchAborted) result;
        throw new IllegalStateException("Patch resolution aborted at " + aborted.patchId(),
                aborted.cause());
    }

    /** Returns the typed result so host launch code can abort without opening a session. */
    public ResolutionResult resolveForLaunchResult(PreparedLaunch launch, GameModule root,
            GameplayLaunchRequest request) {
        Objects.requireNonNull(launch, "launch");
        requireOwnedLaunch(launch);
        return resolve(launch.context, root, request);
    }

    public List<String> availableMainCharactersForLaunch(String gameId, LaunchPolicy policy) {
        return availableMainCharacters(prepareLaunch(policy), gameId);
    }

    public List<String> availableMainCharacters(PreparedLaunch launch, String gameId) {
        Objects.requireNonNull(launch, "launch");
        requireOwnedLaunch(launch);
        return availableMainCharacters(launch.context, gameId);
    }

    public com.openggf.game.PlayableCharacterRegistry availableMainCharacterRegistry(
            PreparedLaunch launch, String gameId) {
        Objects.requireNonNull(launch, "launch");
        requireOwnedLaunch(launch);
        return availableMainCharacterRegistry(launch.context, gameId);
    }

    /** Atomically freezes launch-screen character metadata after owner failures settle. */
    public Map<String, MainCharacterAvailability> snapshotMainCharacterAvailability(
            PreparedLaunch launch, List<String> gameIds) {
        Objects.requireNonNull(launch, "launch");
        requireOwnedLaunch(launch);
        List<String> ids = List.copyOf(gameIds);
        Map<String, MainCharacterAvailability> snapshot;
        int failuresBefore;
        do {
            failuresBefore = launch.context.failedOwners().size();
            LinkedHashMap<String, MainCharacterAvailability> current = new LinkedHashMap<>();
            for (String gameId : ids) {
                current.put(gameId, new MainCharacterAvailability(
                        availableMainCharacters(launch.context, gameId),
                        availableMainCharacterRegistry(launch.context, gameId)));
            }
            snapshot = Map.copyOf(current);
        } while (launch.context.failedOwners().size() != failuresBefore);
        return snapshot;
    }

    private void requireOwnedLaunch(PreparedLaunch launch) {
        if (launch.owner != this) {
            throw new IllegalArgumentException("Prepared launch belongs to a different resolver");
        }
    }

    static Set<String> activeModIds(PreparedLaunch launch, String game, Predicate<String> additionalOwners) {
        var context = launch.context;
        var pending = new ArrayDeque<PatchOwner>();
        context.ownerDependencies().keySet().forEach(owner -> {
            if (owner instanceof PatchOwner.Mod mod && additionalOwners.test(mod.modId())) {
                pending.add(owner);
            }
        });
        for (var registration : context.registrations()) {
            var owner = registration.owner();
            if (owner instanceof PatchOwner.Mod && context.ownerEligible(owner)
                    && registration.patch().baseGameId().equals(game)) {
                pending.add(owner);
            }
        }
        Set<String> active = new HashSet<>();
        while (!pending.isEmpty()) {
            var owner = pending.removeFirst();
            if (owner instanceof PatchOwner.Mod mod && context.ownerEligible(owner) && active.add(mod.modId())) {
                pending.addAll(context.ownerDependencies().getOrDefault(owner, Set.of()));
            }
        }
        return Set.copyOf(active);
    }

    /** Reads only engine-stamped registrations from the same scoped plan used for a stock launch. */
    MutatorSetupPage.Factory stockMutators(PreparedLaunch launch, GameId game) {
        requireOwnedLaunch(launch);
        var context = launch.context;
        var contributions = new ArrayList<MutatorHostPatch>();
        for (var registration : context.topologicallyOrdered()) {
            if (registration.engineGeneratedDecoratorOnly() && context.ownerEligible(registration.owner())
                    && registration.patch() instanceof MutatorHostPatch host
                    && host.baseGameId().equals(game.code()) && host.contributesMutators()) {
                contributions.add(host);
            }
        }
        return contributions.isEmpty() ? null : contributions.getFirst().prepareSetup(game, List.copyOf(contributions));
    }

    private static PatchEnablement builtInsOnly(PatchEnablement delegate) {
        return new PatchEnablement() {
            @Override
            public boolean isEnabled(PatchOwner owner) {
                return owner instanceof PatchOwner.BuiltIn && delegate.isEnabled(owner);
            }

            @Override
            public int orderOf(PatchOwner owner) {
                return delegate.orderOf(owner);
            }
        };
    }

    public ResolutionResult resolve(ResolutionContext context, GameModule base,
            GameplayLaunchRequest request) {
        Objects.requireNonNull(context, "context");
        Objects.requireNonNull(base, "base");
        Objects.requireNonNull(request, "request");
        if (!base.getGameId().code().equals(request.gameId())) {
            throw new IllegalArgumentException("Launch request game " + request.gameId()
                    + " does not match root module " + base.getGameId().code());
        }

        List<RegisteredPatch> ordered = context.topologicallyOrdered();
        Set<RegisteredPatch> candidates = new HashSet<>();
        for (RegisteredPatch registration : ordered) {
            if (!context.ownerEligible(registration.owner())) {
                continue;
            }
            try {
                GamePatch patch = registration.patch();
                if (!patch.baseGameId().equals(request.gameId())
                        || !patch.activatesFor(request)
                        || !prerequisitesMet(patch)) {
                    continue;
                }
                candidates.add(registration);
            } catch (Throwable failure) {
                rethrowIfFatal(failure);
                context.failOwnerAndDependents(registration.owner(), failure);
            }
        }

        List<RegisteredPatch> survivors = ordered.stream()
                .filter(candidates::contains)
                .filter(registration -> context.ownerEligible(registration.owner()))
                .toList();

        GameModule module = base;
        for (RegisteredPatch registration : survivors) {
            if (!context.ownerEligible(registration.owner())) {
                continue;
            }
            try {
                module = Objects.requireNonNull(
                        registration.patch().apply(module, patchContext),
                        "Patch apply returned null: " + registration.namespacedId());
            } catch (Throwable failure) {
                rethrowIfFatal(failure);
                context.failOwnerAndDependents(registration.owner(), failure);
                if (!registration.engineGeneratedDecoratorOnly()) {
                    return new ResolutionResult.LaunchAborted(registration.owner(),
                            registration.namespacedId(), failure, context.failedOwners());
                }
            }
        }
        var resolved = new ResolutionResult.Resolved(module, context.failures());
        for (RegisteredPatch registration : survivors) {
            if (context.ownerEligible(registration.owner())
                    && registration.patch() instanceof MutatorHostPatch host && host.contributesMutators()) {
                var result = host.hostMutators(resolved, request, patchContext);
                if (result instanceof ResolutionResult.LaunchAborted aborted) {
                    context.failOwnerAndDependents(aborted.failedOwner(), aborted.cause());
                    return new ResolutionResult.LaunchAborted(aborted.failedOwner(), aborted.patchId(),
                            aborted.cause(), context.failedOwners());
                }
                return result;
            }
        }
        return resolved;
    }

    /** Patch-backed extra main characters whose owner and ROM metadata are usable. */
    public List<String> availableMainCharacters(ResolutionContext context, String gameId) {
        Objects.requireNonNull(context, "context");
        Objects.requireNonNull(gameId, "gameId");
        List<CharacterContribution> contributions = new ArrayList<>();
        for (RegisteredPatch registration : context.registrations()) {
            if (!context.ownerEligible(registration.owner())) {
                continue;
            }
            try {
                GamePatch patch = registration.patch();
                if (patch.baseGameId().equals(gameId) && prerequisitesMet(patch)) {
                    contributions.add(new CharacterContribution(registration.owner(),
                            validatedMainCharacters(registration, patch)));
                }
            } catch (Throwable failure) {
                rethrowIfFatal(failure);
                context.failOwnerAndDependents(registration.owner(), failure);
            }
        }
        LinkedHashSet<String> result = new LinkedHashSet<>();
        contributions.stream()
                .filter(contribution -> context.ownerEligible(contribution.owner()))
                .flatMap(contribution -> contribution.characters().stream())
                .forEach(result::add);
        return List.copyOf(result);
    }

    /** Registry metadata for currently eligible patch-backed main characters. */
    public com.openggf.game.PlayableCharacterRegistry availableMainCharacterRegistry(
            ResolutionContext context, String gameId) {
        Objects.requireNonNull(context, "context");
        Objects.requireNonNull(gameId, "gameId");
        com.openggf.game.PlayableCharacterRegistry registry =
                com.openggf.game.PlayableCharacterRegistry.empty();
        for (RegisteredPatch registration : context.registrations()) {
            if (!context.ownerEligible(registration.owner())) continue;
            try {
                GamePatch patch = registration.patch();
                if (!patch.baseGameId().equals(gameId) || !prerequisitesMet(patch)) continue;
                List<String> available = validatedMainCharacters(registration, patch);
                Map<com.openggf.game.CharacterKey, com.openggf.game.CharacterDefinition> definitions =
                        Map.copyOf(Objects.requireNonNull(patch.providedCharacterDefinitions(),
                                "providedCharacterDefinitions"));
                for (var entry : definitions.entrySet()) {
                    com.openggf.game.CharacterKey key = Objects.requireNonNull(
                            entry.getKey(), "provided character key");
                    com.openggf.game.CharacterDefinition definition = Objects.requireNonNull(
                            entry.getValue(), "provided character definition");
                    if (!available.contains(key.persisted()) || !key.equals(definition.key())) {
                        throw new IllegalArgumentException("Patch " + registration.namespacedId()
                                + " provided inconsistent character metadata for " + key.persisted());
                    }
                    if (registration.owner() instanceof PatchOwner.Mod mod
                            && !key.ownerModId().filter(mod.modId()::equals).isPresent()) {
                        throw new IllegalArgumentException("Patch " + registration.namespacedId()
                                + " cannot publish character metadata owned by " + key);
                    }
                    if (registry.find(key).isEmpty()) registry = registry.register(key, definition);
                }
            } catch (Throwable failure) {
                rethrowIfFatal(failure);
                context.failOwnerAndDependents(registration.owner(), failure);
            }
        }
        return registry;
    }

    private static List<String> validatedMainCharacters(
            RegisteredPatch registration, GamePatch patch) {
        List<String> characters = List.copyOf(Objects.requireNonNull(
                patch.providedMainCharacters(), "providedMainCharacters"));
        for (String character : characters) {
            if (character.isBlank()
                    || !character.equals(character.trim())
                    || !character.equals(character.toLowerCase(Locale.ROOT))) {
                throw new IllegalArgumentException("Patch " + registration.namespacedId()
                        + " provided invalid main-character code: '" + character + "'");
            }
            try {
                com.openggf.game.CharacterKey key =
                        com.openggf.game.CharacterKey.parsePersisted(character);
                if (registration.owner() instanceof PatchOwner.Mod mod
                        && key.ownerModId().isPresent()
                        && !key.ownerModId().orElseThrow().equals(mod.modId())) {
                    throw new IllegalArgumentException("Patch " + registration.namespacedId()
                            + " cannot publish main-character code owned by " + key);
                }
            } catch (IllegalArgumentException invalidKey) {
                // Legacy built-in patches may still contribute unqualified codes such as "amy".
                if (character.indexOf(':') >= 0) throw invalidKey;
            }
        }
        return characters;
    }

    private boolean prerequisitesMet(GamePatch patch) {
        for (LogicalRom logicalRom : Objects.requireNonNull(
                patch.romPrerequisites(), "romPrerequisites")) {
            if (!prerequisiteAvailable.test(logicalRom)) {
                return false;
            }
        }
        return true;
    }

    private static void rethrowIfFatal(Throwable failure) {
        if (failure instanceof VirtualMachineError virtualMachineError) {
            throw virtualMachineError;
        }
        if (failure instanceof ThreadDeath threadDeath) {
            throw threadDeath;
        }
    }

    private record CharacterContribution(PatchOwner owner, List<String> characters) {
    }
}
