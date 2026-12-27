package com.openggf.mods.mutators;

import com.openggf.game.LevelLoadCause;
import com.openggf.game.rewind.RewindSnapshottable;
import com.openggf.game.session.WorldSession;
import com.openggf.game.session.WorldSessionPolicyState;
import com.openggf.mods.ModStateSaveResult;
import com.openggf.sprites.managers.SpriteManager;
import com.openggf.sprites.managers.SpriteManagerInternalAccess;
import com.openggf.sprites.playable.*;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicLong;

/** World-owned policy/preferences lifetime, independent of disposable gameplay contexts. */
final class MutatorWorldState implements WorldSessionPolicyState, RewindSnapshottable<MutatorWorldState.Snapshot> {
    // Identity allocation only. No configuration or gameplay values live in process statics.
    private static final AtomicLong GENERATIONS = new AtomicLong();
    final MutatorSessionState state;
    private final long generation;
    private final com.openggf.mods.code.ModFaultBoundary faults;
    private final TemporaryMutatorState temporary;
    private final com.openggf.mods.code.GameplayObserverRegistry observers;
    private long visitGeneration, nativeTicks;
    private com.openggf.game.LevelLoadCause loadCause = LevelLoadCause.FULL_LEVEL_ASSEMBLY;
    private com.openggf.game.GameplayObservation observation;
    private com.openggf.game.session.GameplayModeContext gameplayContext;
    private boolean retired;
    private java.util.Optional<com.openggf.mods.scene.SceneRomArt> nativeArt;
    private java.util.function.Consumer<com.openggf.audio.GameSound> observerSounds=ignored -> { };
    private final WorldSession world;
    private final MutatorSupportProfile support;
    private Set<MutatorCapability> capabilitySnapshot = Set.of();
    private final java.util.Optional<MutatorPreferenceStore> store;
    private final com.openggf.game.mutators.LevelMutatorRuntime entryRuntime;
    private final com.openggf.game.mutators.GameplayMutatorPacing pacing;
    private final com.openggf.game.mutators.StartingStateRuntime startingState =
            new com.openggf.game.mutators.StartingStateRuntime();
    private final com.openggf.game.mutators.RingHungerRuntime ringHunger =
            new com.openggf.game.mutators.RingHungerRuntime();
    private java.util.Optional<MutatorPreferences> preferences;
    private boolean launched;
    private final java.util.Set<com.openggf.mods.mutators.MutatorConfigurationScreen> screens =
            java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
    String saveError = "";
    String admissionError = "";

    MutatorWorldState(WorldSession world, MutatorCatalog catalog, MutatorSupportProfile support) {
        this.world = world;
        faults=catalog.faults();
        this.support = support;
        Map<String, MutatorSessionState.Configuration> requested = Map.of();
        if (support != null && !catalog.definitions().isEmpty()) {
            String profile = world.rootGameModule().getGameId().code();
            var preferenceRoot = com.openggf.game.save.SavePaths.root().toAbsolutePath().normalize().resolve("mutators");
            try { provisionPreferenceRoot(preferenceRoot); }
            catch (java.io.IOException failure) { saveError = failure.getMessage(); }
            var preferenceStore = new MutatorPreferenceStore(preferenceRoot, profile);
            store = java.util.Optional.of(preferenceStore);
            var loaded = preferenceStore.load();
            preferences = loaded.successful() ? java.util.Optional.of(loaded.preferences()) : java.util.Optional.empty();
            if (!loaded.successful()) saveError = loaded.error();
            try { requested = loaded.preferences().forSession(catalog.definitions()); }
            catch (IllegalArgumentException invalid) { saveError = invalid.getMessage(); }
            // A development capture host's requests are unsaved; invalid ones fail the launch loudly.
            var launch = world.resolvedGameModule().getGameService(MutatorLaunchRequests.class);
            if (launch != null) requested = launch.applyTo(catalog.definitions(), requested);
        } else {
            store = java.util.Optional.empty();
            preferences = java.util.Optional.empty();
        }
        generation = GENERATIONS.incrementAndGet();
        observers = world.resolvedGameModule().getGameService(com.openggf.mods.code.GameplayObserverRegistry.class);
        state = new MutatorSessionState(generation, catalog.definitions(),
                support == null ? Set.of() : Set.copyOf(support.capabilities(0, 0)),
                catalog.faults(), catalog.faults()::isOwnerAvailable, requested);
        temporary = new TemporaryMutatorState(generation,catalog.definitions(),catalog.faults(),
                () -> state.effective().policies().keySet(),this::nativeArt);
        entryRuntime = new com.openggf.game.mutators.LevelMutatorRuntime(world);
        pacing = new com.openggf.game.mutators.GameplayMutatorPacing(() ->
                state.isClosed() ? com.openggf.game.mutators.GameplayMutatorPolicy.STOCK
                        : temporary.composed(state.effectiveBeforeNextForwardTick()).gameplayPolicy(availableCapabilities()));
    }

    /** Only characters the support profile admits as leader keep the admitted homing mode. */
    private com.openggf.game.mutators.HomingAttackRuntime.Policy homingPolicy() {
        if (state.isClosed()) return com.openggf.game.mutators.HomingAttackRuntime.Policy.STOCK;
        var policy = temporary.composed(state.effective()).homingPolicy(availableCapabilities());
        if (!policy.active()) return policy;
        var admitted = policy.characters().stream()
                .filter(key -> support.supportsPlayer(MutatorCapability.HOMING_ATTACK, key, true)).toList();
        return new com.openggf.game.mutators.HomingAttackRuntime.Policy(policy.mode(), java.util.Set.copyOf(admitted));
    }

    /** Beta flight replaces the glide only for leaders the support profile admits. */
    private com.openggf.game.mutators.BetaFlightRuntime.Policy betaFlightPolicy() {
        if (state.isClosed() || support == null) return com.openggf.game.mutators.BetaFlightRuntime.Policy.STOCK;
        var effective = temporary.composed(state.effective());
        if (!effective.betaFlightActive(availableCapabilities()))
            return com.openggf.game.mutators.BetaFlightRuntime.Policy.STOCK;
        return new com.openggf.game.mutators.BetaFlightRuntime.Policy(true, effective.betaFlightFixedSteering(),
                effective.betaFlightSuperJump(),
                key -> support.supportsPlayer(MutatorCapability.BETA_FLIGHT, key, true));
    }

    @Override public void beforeAssembly(LevelLoadCause cause) {
        loadCause=cause;
        startingState.beforeAssembly(cause);
        if(cause!=LevelLoadCause.DECODE_ONLY && cause!=LevelLoadCause.PREVIEW) {
            temporary.clear();
            try {
                if(observation!=null) {
                    observation=withPhase(com.openggf.game.GameplayObservation.Phase.TRANSITION);
                    dispatch((observer,port) -> observer.onBoundary(observation,port));
                }
            } finally { temporary.clear();visitGeneration++;nativeTicks=0; }
        }
        MutatorSessionState.LoadCause mapped = mapped(cause);
        if (mapped == null || !mapped.qualifies()) return;
        // A fresh native assembly cannot inherit fractional time or input edges.
        // Entry reservations are cleared by the native load admission owner, which
        // preserves synchronous stage publication and stage-result ownership.
        pacing.reset();
        if (!launched) {
            var admission = prepareLaunch();
            if (!admission.accepted()) {
                // Direct/automatic launch has no menu to refuse in. Keep the valid
                // defaults; this new session has consumed its launch opportunity.
                launched = true; admissionError = "Launch kept prior settings: " + admission.message(); return;
            }
        }
        var admission = state.boundary(MutatorScope.LOAD, mapped);
        admissionError = admission.accepted() ? "" : "Reload kept prior settings: " + admission.message();
    }

    @Override public void beforeSpecialStageForwardTick() {
        if (!state.isClosed()) state.onForwardTick();
    }

    @Override public void bindRoster(SpriteManager sprites) {
        SpriteManagerInternalAccess.bindMutatorPolicies(sprites, new PlayableMutatorPolicySource() {
            @Override public com.openggf.game.mutators.HomingAttackRuntime homingAttack() { return com.openggf.game.session.WorldSessionPolicyAccess.getService(world, com.openggf.game.mutators.HomingAttackRuntime.class); }
            @Override public com.openggf.game.mutators.TransientMutatorPolicySource transientPolicies() { return temporary; }
            @Override public void beforeForwardTick() { state.onForwardTick(); }
            @Override public PlayableMutatorPolicy policyFor(AbstractPlayableSprite sprite) {
                if (support == null || state.isClosed()) return PlayableMutatorPolicy.STOCK;
                var effective = temporary.composed(state.effective());
                if (effective.policies().isEmpty()) return PlayableMutatorPolicy.STOCK;
                boolean leader = sprites.getMainPlayable() == sprite;
                Set<MutatorCapability> available = availableCapabilities();
                int gravity = available.contains(MutatorCapability.DRY_SONIC_GRAVITY)
                        && support.supportsPlayer(MutatorCapability.DRY_SONIC_GRAVITY, sprite.characterKey().persisted(), leader)
                        ? effective.gravityPercent() : 100;
                boolean body = false, appendage = false, effects = false;
                if (available.contains(MutatorCapability.PLAYER_STEALTH)
                        && support.supportsPlayer(MutatorCapability.PLAYER_STEALTH, sprite.characterKey().persisted(), leader)) {
                    for (var policy : effective.stealthPolicies()) {
                        if (leader || policy.target() == MutatorPolicy.Target.ALL_TEAM) {
                            body |= policy.hideBody();
                            appendage |= policy.hideAppendage();
                            effects |= policy.hideAttachedEffects();
                        }
                    }
                }
                int head = available.contains(MutatorCapability.BIG_HEAD)
                        && support.supportsPlayer(MutatorCapability.BIG_HEAD, sprite.characterKey().persisted(), leader)
                        // Native ring inventory is ordinary live/rewound state; it is read, never cached.
                        ? effective.headScalePercent(leader, sprite.getRingCount()) : 100;
                return gravity == 100 && !body && !appendage && !effects && head == 100 ? PlayableMutatorPolicy.STOCK
                        : new PlayableMutatorPolicy(gravity, body, appendage, effects, head);
            }
        });
    }

    MutatorSessionState.Admission prepareLaunch() {
        if (launched) return new MutatorSessionState.Admission(true, state.effective().revision(), "Prepared", state.pending());
        var admission = state.boundary(MutatorScope.LAUNCH);
        if (admission.accepted()) launched = true;
        return admission;
    }
    boolean supportedCell() {
        return support != null && !support.capabilities(world.getCurrentZone(), world.getCurrentAct()).isEmpty();
    }
    void ownScreen(com.openggf.mods.mutators.MutatorConfigurationScreen screen) { screens.add(screen); }
    MutatorConfigurationScreen screenForOverlay(com.openggf.game.LevelInputOverlay overlay) {
        for (var screen : screens) {
            if (com.openggf.game.internal.NativeProviderDispatch.hasSource(overlay, screen)) return screen;
        }
        return null;
    }
    @Override public void closeScreens() {
        temporary.clear();
        screens.forEach(com.openggf.mods.mutators.MutatorConfigurationScreen::close);
    }

    /** Host-selected settings directory, created without following existing ancestor symlinks.
     * Publication rechecks root identity and pins the directory where supported.
     * This creates empty directories only; creator code never supplies this path. */
    private static void provisionPreferenceRoot(java.nio.file.Path root) throws java.io.IOException {
        var pending = new java.util.ArrayDeque<java.nio.file.Path>();
        for (var path=root; path!=null; path=path.getParent()) {
            if (java.nio.file.Files.exists(path, java.nio.file.LinkOption.NOFOLLOW_LINKS)) {
                if (java.nio.file.Files.isSymbolicLink(path) || !java.nio.file.Files.isDirectory(path, java.nio.file.LinkOption.NOFOLLOW_LINKS))
                    throw new java.io.IOException("Settings path must contain only directories, without symlinks");
            } else pending.addFirst(path);
        }
        for (var path:pending) {
            try { java.nio.file.Files.createDirectory(path); }
            catch (java.nio.file.FileAlreadyExistsException raced) {
                if (java.nio.file.Files.isSymbolicLink(path) || !java.nio.file.Files.isDirectory(path, java.nio.file.LinkOption.NOFOLLOW_LINKS)) throw raced;
            }
        }
    }

    boolean save() {
        var preferenceStore = store.orElseThrow(
                () -> new UnsupportedOperationException("Mutator preferences are unavailable"));
        // Session defaults cannot stand in for a file we could not read.
        // Keep the original error and allow play with an unsaved draft.
        if (preferences.isEmpty()) return false;
        var draft = preferences.orElseThrow().withRequested(state);
        var result = preferenceStore.save(draft);
        if (result instanceof ModStateSaveResult.Failed failed) { saveError = failed.message(); return false; }
        preferences = java.util.Optional.of(draft); saveError = ""; return true;
    }

    private static MutatorSessionState.LoadCause mapped(LevelLoadCause cause) {
        return switch (cause) {
            case DECODE_ONLY -> null;
            case FULL_LEVEL_ASSEMBLY -> MutatorSessionState.LoadCause.FULL_LEVEL_ASSEMBLY;
            case FULL_RESTART -> MutatorSessionState.LoadCause.FULL_RESTART;
            case FULL_DEATH_RELOAD -> MutatorSessionState.LoadCause.FULL_DEATH_RELOAD;
            case STAGE_RETURN_FULL_ASSEMBLY -> MutatorSessionState.LoadCause.STAGE_RETURN_FULL_ASSEMBLY;
            case PREVIEW -> MutatorSessionState.LoadCause.PREVIEW;
            case CHECKPOINT_RESTORE -> MutatorSessionState.LoadCause.CHECKPOINT_RESTORE;
            case EDITOR_SWAP -> MutatorSessionState.LoadCause.EDITOR_SWAP;
            case SEAMLESS_HANDOFF -> MutatorSessionState.LoadCause.SEAMLESS_HANDOFF;
        };
    }
    @Override public <T> T getService(Class<T> type) {
        if (type == com.openggf.game.internal.ProfileSuperSettings.Source.class) {
            return type.cast((com.openggf.game.internal.ProfileSuperSettings.Source) key -> {
                if (state.isClosed() || key.isBuiltin()) return com.openggf.game.internal.ProfileSuperSettings.DEFAULT;
                String persisted = key.persisted();
                int colon = persisted.indexOf(':');
                return state.effective().policies().entrySet().stream()
                        .filter(entry -> entry.getKey().startsWith(persisted.substring(0, colon + 1)))
                        .flatMap(entry -> entry.getValue().stream())
                        .filter(CharacterSuperFormPolicy.class::isInstance).map(CharacterSuperFormPolicy.class::cast)
                        .filter(policy -> policy.character().equals(persisted.substring(colon + 1)))
                        .map(policy -> new com.openggf.game.internal.ProfileSuperSettings(policy.sonic1(), policy.sonic2(),
                                policy.sonic3k(), policy.sonic1Emeralds(), policy.rings(), policy.sonic1Music()))
                        .findFirst().orElse(com.openggf.game.internal.ProfileSuperSettings.DEFAULT);
            });
        }
        if (type == com.openggf.game.mutators.ObjectHeadScaleSource.class) {
            return type.cast((com.openggf.game.mutators.ObjectHeadScaleSource) (role, rings) ->
                    state.isClosed() || !availableCapabilities().contains(MutatorCapability.BIG_HEAD)
                            || role == com.openggf.game.mutators.ObjectHeadRole.NONE ? 100
                            : temporary.composed(state.effective()).headScalePercent(role == com.openggf.game.mutators.ObjectHeadRole.BADNIK
                                    ? MutatorPolicy.HeadTarget.BADNIKS : MutatorPolicy.HeadTarget.BOSSES, rings));
        }
        if (type == com.openggf.game.mutators.TransientMutatorPolicySource.class) return type.cast(temporary);
        if (type == MutatorWorldState.class) return type.cast(this);
        if (type == com.openggf.game.mutators.LevelMutatorRuntime.class) return type.cast(entryRuntime);
        if (type == com.openggf.game.mutators.GameplayMutatorPacing.class) return type.cast(pacing);
        if (type == com.openggf.game.mutators.StartingStateRuntime.class) return type.cast(startingState);
        if (type == com.openggf.game.mutators.RingHungerRuntime.class) return type.cast(ringHunger);
        if (type == com.openggf.game.mutators.HomingAttackRuntime.Policy.class) return type.cast(homingPolicy());
        if (type == com.openggf.game.mutators.BetaFlightRuntime.Policy.class) return type.cast(betaFlightPolicy());
        if (type == com.openggf.game.mutators.LevelMutatorPolicySource.class) {
            return type.cast((com.openggf.game.mutators.LevelMutatorPolicySource)
                    () -> state.isClosed() ? com.openggf.game.mutators.LevelMutatorPolicy.STOCK
                            : temporary.composed(state.effective()).levelPolicy(availableCapabilities()));
        }
        if (type == com.openggf.game.mutators.GameplayMutatorPolicySource.class) {
            return type.cast((com.openggf.game.mutators.GameplayMutatorPolicySource)
                    () -> state.isClosed() ? com.openggf.game.mutators.GameplayMutatorPolicy.STOCK
                            : temporary.composed(state.effective()).gameplayPolicy(availableCapabilities()));
        }
        return null;
    }
    private Set<MutatorCapability> availableCapabilities() {
        if (support == null || state.isClosed()) return Set.of();
        // A profile may change within the same act (for example when a donor becomes active).
        var current = support.capabilities(world.getCurrentZone(), world.getCurrentAct());
        if (!capabilitySnapshot.equals(current)) capabilitySnapshot = Set.copyOf(current);
        return capabilitySnapshot;
    }
    private java.util.Optional<com.openggf.mods.scene.SceneRomArt> nativeArt() {
        if(nativeArt==null)nativeArt=world.getDataSource().rom().map(rom ->
                com.openggf.mods.scene.host.SceneRomArtFactory.forModule(world.rootGameModule(),rom));
        return nativeArt;
    }
    @Override public boolean holdsGameplay() {
        return temporary.entries().stream().anyMatch(e -> e.policy() instanceof GameplayHoldPolicy);
    }
    @Override public void onPresentation(com.openggf.game.session.GameplayModeContext context,
            com.openggf.control.LogicalInputSnapshot input,com.openggf.game.GameplayObservation.Phase phase) {
        if(retired)return; gameplayContext=context;
        observerSounds=context::playObservedSfx;
        admitPhaseBoundary(phase);
        if(phase==com.openggf.game.GameplayObservation.Phase.ACTIVE || phase==com.openggf.game.GameplayObservation.Phase.HELD)
            temporary.advancePresentation(phase==com.openggf.game.GameplayObservation.Phase.HELD);
        observation=com.openggf.game.session.GameplayObservationFactory.capture(world,generation,visitGeneration,temporary.clock(),nativeTicks,
                context,null,input,phase,loadCause);
        dispatch((observer,port) -> observer.onPresentation(observation,port));
    }
    @Override public void onMenuPresentation(com.openggf.control.LogicalInputSnapshot input,int width,int height,
            java.util.function.Consumer<com.openggf.audio.GameSound> sounds) {
        if(retired)return;observerSounds=sounds;
        admitPhaseBoundary(com.openggf.game.GameplayObservation.Phase.SETUP);
        observation=new com.openggf.game.GameplayObservation(generation,visitGeneration,temporary.clock(),nativeTicks,
                com.openggf.game.GameplayObservation.Phase.SETUP,world.getCurrentZone(),world.getCurrentAct(),width,height,
                java.util.Optional.empty(),java.util.List.of(),input,loadCause);
        dispatch((observer,port) -> observer.onPresentation(observation,port));
    }
    @Override public void observeTick(com.openggf.LevelFrameContext context,com.openggf.control.LogicalInputSnapshot input) {
        if(retired)return;
        var phase=com.openggf.game.session.NativeGameplayPhase.of(context);
        admitPhaseBoundary(phase);
        observation=com.openggf.game.session.GameplayObservationFactory.capture(world,generation,visitGeneration,temporary.clock(),nativeTicks,
                gameplayContext,context,input,phase,loadCause);
        dispatch((observer,port) -> observer.onTick(observation,port));
    }
    private void admitPhaseBoundary(com.openggf.game.GameplayObservation.Phase phase) {
        if((phase==com.openggf.game.GameplayObservation.Phase.SETUP || phase==com.openggf.game.GameplayObservation.Phase.STAGE
                || phase==com.openggf.game.GameplayObservation.Phase.TRANSITION)
                && (observation==null || observation.phase()!=phase || !temporary.entries().isEmpty()))
            com.openggf.game.session.WorldSessionPolicyAccess.leaveOrdinaryGameplay(world,phase);
    }
    @Override public void leaveOrdinaryGameplay(com.openggf.game.GameplayObservation.Phase phase) {
        temporary.clear();
        try {
            if(observation!=null) {
                observation=withPhase(phase);
                if(!com.openggf.game.session.WorldSessionPolicyAccess.replaying(world))
                    dispatch((observer,port) -> observer.onBoundary(observation,port));
            }
        } finally { temporary.clear(); }
    }
    @Override public void afterNativeTick(com.openggf.LevelFrameContext context,com.openggf.control.LogicalInputSnapshot input) { nativeTicks++; }

    /**
     * Starting values and ring hunger act before the active native tick, through the native
     * counter owners. Policies are the ones this tick will run under; with none admitted the
     * runtimes only track starts, so native play is untouched.
     */
    @Override public void beforeNativeTick(com.openggf.LevelFrameContext context,com.openggf.control.LogicalInputSnapshot input) {
        if(retired || support==null || state.isClosed() || context.levelManager()==null)return;
        var level=context.levelManager().getLevelGamestate();
        if(level==null)return;
        var available=availableCapabilities();
        var next=temporary.composed(state.effectiveBeforeNextForwardTick());
        var checkpoint=context.levelManager().getCheckpointState();
        var start=startingState.beforeNativeTick(next.startingState(available),level,context.gameStateManager(),
                checkpoint!=null && checkpoint.isActive(),
                com.openggf.game.mutators.LevelMutatorPolicyAccess.ringsAllowed(world,
                        com.openggf.game.mutators.RingAcquisitionDomain.MAIN_LEVEL));
        if(start!=com.openggf.game.mutators.StartingStateRuntime.Start.NONE)ringHunger.beginLife();
        var leader=context.spriteManager()==null?null:context.spriteManager().getMainPlayable();
        ringHunger.beforeNativeTick(next.ringHunger(available),leader,level,context.gameStateManager());
    }
    @Override public void drawOverlay(com.openggf.mods.ui.PixelCanvas canvas) {
        if(observers!=null && observation!=null && !retired)for(var entry:observers.entries())
            if(temporary.ownerAvailable(entry.owner()))entry.observer().drawOverlay(canvas,observation);
    }
    private void dispatch(java.util.function.BiConsumer<com.openggf.game.GameplayObserver,TemporaryMutators> callback) {
        if(observers==null)return;
        for(var entry:observers.entries()) {
            if(!temporary.ownerAvailable(entry.owner()))continue;
            try(var port=temporary.open(entry.owner(),availableCapabilities(),observerSounds,observation!=null && (observation.phase()==com.openggf.game.GameplayObservation.Phase.ACTIVE
                    || observation.phase()==com.openggf.game.GameplayObservation.Phase.HELD))) { callback.accept(entry.observer(),port); }
        }
    }
    private com.openggf.game.GameplayObservation withPhase(com.openggf.game.GameplayObservation.Phase phase) {
        var o=observation;
        return new com.openggf.game.GameplayObservation(generation,visitGeneration,temporary.clock(),nativeTicks,phase,o.zone(),o.act(),
                o.viewportWidth(),o.viewportHeight(),o.leader(),o.team(),o.input(),loadCause);
    }
    @Override public RewindSnapshottable<?> rewindAdapter() { return this; }
    @Override public void failedAssembly(LevelLoadCause cause) {
        if (cause != LevelLoadCause.DECODE_ONLY && cause != LevelLoadCause.PREVIEW) {
            temporary.retire(); entryRuntime.retire(); pacing.reset(); state.close();
        }
    }
    @Override public void retire() {
        if(retired)return; retired=true;
        var availableObservers=observers==null?java.util.List.<com.openggf.mods.code.GameplayObserverRegistry.Entry>of():
                observers.entries().stream().filter(e -> faults.isOwnerAvailable(e.owner())).toList();
        temporary.retire(); entryRuntime.retire(); pacing.reset(); state.close();
        RuntimeException first=null;
        try { closeScreens(); } catch(RuntimeException failure) { first=failure; }
        for(var entry:availableObservers) {
            try { entry.observer().close(); } catch(RuntimeException failure) {
                if(first==null)first=failure;else first.addSuppressed(failure);
            }
        }
        gameplayContext=null;
        if(first!=null)throw first;
    }
    @Override public String key() { return "mutators"; }
    @Override public Snapshot capture() { return new Snapshot(state.snapshot(), entryRuntime.capture(), pacing.capture(),temporary.capture(),visitGeneration,nativeTicks,observation,loadCause,
            startingState.capture(),ringHunger.capture()); }
    @Override public void restore(Snapshot snapshot) {
        // The registered world adapter precedes player/object reconstruction. Saved
        // preferences and host owner quarantine remain outside this historical state.
        state.restore(snapshot.policies());
        entryRuntime.restore(snapshot.entries());
        pacing.restore(snapshot.pacing());
        temporary.restore(snapshot.temporary());
        startingState.restore(snapshot.startingState());
        ringHunger.restore(snapshot.ringHunger());
        visitGeneration=snapshot.visitGeneration(); nativeTicks=snapshot.nativeTicks(); observation=snapshot.observation();loadCause=snapshot.loadCause();
        // A registry seek abandons presentation-only work from the former future.
        com.openggf.game.session.WorldSessionPolicyAccess.discardPendingHistory(world);
    }
    record Snapshot(MutatorSessionState.Snapshot policies,
                    com.openggf.game.mutators.LevelMutatorRuntime.Snapshot entries,
                    com.openggf.game.mutators.GameplayMutatorPacing.Snapshot pacing,
                    TemporaryMutatorState.Snapshot temporary,long visitGeneration,long nativeTicks,
                    com.openggf.game.GameplayObservation observation,LevelLoadCause loadCause,
                    com.openggf.game.mutators.StartingStateRuntime.Snapshot startingState,
                    com.openggf.game.mutators.RingHungerRuntime.Snapshot ringHunger) {
        Snapshot {
            java.util.Objects.requireNonNull(startingState);
            java.util.Objects.requireNonNull(ringHunger);
            java.util.Objects.requireNonNull(policies);
            java.util.Objects.requireNonNull(entries);
            java.util.Objects.requireNonNull(pacing);
        }
    }
}
