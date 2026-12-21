package com.openggf.mods.code;

import com.openggf.game.GameId;
import com.openggf.game.GameModule;
import com.openggf.game.GameServices;
import com.openggf.game.PhysicsProvider;
import com.openggf.game.mutators.MutatorHostPatch;
import com.openggf.game.mutators.MutatorSetupPage;
import com.openggf.game.patch.PatchOwner;
import com.openggf.game.patch.ResolutionResult;
import com.openggf.mods.mutators.DefaultMutatorHost;
import com.openggf.mods.mutators.MutatorCatalog;
import com.openggf.mods.mutators.MutatorSetup;
import com.openggf.game.patch.GameplayLaunchRequest;
import com.openggf.game.patch.LogicalRom;
import com.openggf.game.patch.PatchContext;
import com.openggf.game.patch.DelegatingGameModule;
import com.openggf.game.modzone.ModZoneAdapter;
import com.openggf.game.modzone.ModZoneDataSelectDecorator;
import com.openggf.game.modzone.ModZoneLevelData;
import com.openggf.game.modzone.ModZoneRuntimeProfile;
import com.openggf.io.ModInputLimits;
import com.openggf.level.objects.ObjectRegistry;
import com.openggf.level.objects.ObjectSpriteSheet;

import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/** Engine-owned backing decorator for one frozen content registration plan. */
public final class ModBackedGamePatch implements MutatorHostPatch {
    private final ModRegistrationPlan plan;
    private final ModFaultBoundary faultBoundary;
    private final java.util.function.BiConsumer<String,
            com.openggf.game.sonic2.dataselect.S2SaveFinding> saveFindingSink;
    private final RomArtSheetSource romArtSource;
    private final String contentId;
    private com.openggf.mods.ModMessageCatalog messages;

    /**
     * Source of materialized ROM-art sheets; injectable for tests. Engine-internal — must never
     * enter the {@code @ModApi} surface.
     */
    interface RomArtSheetSource {
        Map<String, ObjectSpriteSheet> materialize(String owner, Map<String, RomArtRequest> requests);
        default Map<String, ObjectSpriteSheet> materialize(String owner, Map<String, RomArtRequest> requests,
                PatchContext context) { return materialize(owner, requests); }
    }

    static RomArtSheetSource productionRomArtSource(String baseGameId) {
        return new RomArtSheetSource() {
            public Map<String, ObjectSpriteSheet> materialize(String owner, Map<String, RomArtRequest> requests) {
                try {
                    return RomArtMaterializer.materialize(owner, requests,
                            GameServices.rom().getRom(), ModInputLimits.production());
                } catch (IOException e) {
                    throw new ModRegistrationException(owner, "MOD_ROM_ART_INVALID", "ROM unavailable", null, e);
                }
            }
            public Map<String, ObjectSpriteSheet> materialize(String owner, Map<String, RomArtRequest> requests,
                    PatchContext context) {
                if (requests.values().stream().anyMatch(r -> r.programPath() != null)) {
                    if (context == null) throw new ModRegistrationException(owner, "MOD_ROM_ART_INVALID", "Program art requires PatchContext", null, null);
                    var stock = com.openggf.game.GameModuleRegistry.createStockModule(GameId.fromCode(baseGameId));
                    var media = com.openggf.game.internal.HostedGameMedia.of(stock);
                    if (media == null) throw new ModRegistrationException(owner, "MOD_ROM_ART_INVALID", "Host has no file-addressed stock media", null, null);
                    Map<String, ObjectSpriteSheet> result = new java.util.LinkedHashMap<>();
                    try {
                        var opened = media.openConfiguredMedia(context.configService());
                        try (java.io.Closeable lease = opened instanceof java.io.Closeable closeable ? closeable : () -> {}) {
                            for (var entry : requests.entrySet()) {
                                if (entry.getValue().programPath() == null) continue;
                                try (var input = opened.openAsset(entry.getValue().programPath())) {
                                    int limit = Math.toIntExact(ModInputLimits.production().maxAssetBytes());
                                    byte[] bytes = input.readNBytes(Math.addExact(limit, 1));
                                    if (bytes.length > limit) throw new IOException("Program art file exceeds production asset limit");
                                    try (var view = com.openggf.data.Rom.fromReader(new com.openggf.data.RomByteReader(bytes), entry.getValue().programPath())) {
                                        result.putAll(RomArtMaterializer.materialize(owner, Map.of(entry.getKey(), entry.getValue()), view, ModInputLimits.production()));
                                    }
                                }
                            }
                        }
                    } catch (IOException e) {
                        throw new ModRegistrationException(owner, "MOD_ROM_ART_INVALID", "Program art unavailable", null, e);
                    }
                    Map<String, RomArtRequest> cartridge = new java.util.LinkedHashMap<>();
                    requests.forEach((key, request) -> { if (request.programPath() == null) cartridge.put(key, request); });
                    if (!cartridge.isEmpty()) result.putAll(materialize(owner, cartridge, context));
                    return result;
                }
                if (context == null) {
                    if (requests.values().stream().anyMatch(r -> !usesHostS2Rom(r.source(), baseGameId)))
                        throw new ModRegistrationException(owner, "MOD_ROM_ART_INVALID", "Named art requires PatchContext", null, null);
                    return materialize(owner, requests);
                }
                Map<String, ObjectSpriteSheet> sheets = new java.util.LinkedHashMap<>();
                for (LogicalRom source : Set.of(LogicalRom.S1, LogicalRom.S2)) {
                    Map<String, RomArtRequest> selected = new java.util.LinkedHashMap<>();
                    requests.forEach((key, request) -> { if (request.source() == source) selected.put(key, request); });
                    if (selected.isEmpty()) continue;
                    // Preserve legacy S2 intake: its already-open base ROM needs no extra resolver.
                    if (usesHostS2Rom(source, baseGameId)) {
                        sheets.putAll(materialize(owner, selected));
                        continue;
                    }
                    try (var rom = com.openggf.data.Rom.fromReader(context.openLogicalRom(source), source.name())) {
                        sheets.putAll(RomArtMaterializer.materialize(owner, selected, rom, ModInputLimits.production()));
                    } catch (IOException e) {
                        throw new ModRegistrationException(owner, "MOD_ROM_ART_INVALID", "Logical ROM unavailable: " + source, null, e);
                    }
                }
                return sheets;
            }
        };
    }

    private static boolean usesHostS2Rom(LogicalRom source, String baseGameId) {
        return source == LogicalRom.S2 && GameId.S2.code().equals(baseGameId);
    }

    /** Engine-internal: the owner's validated text catalog, handed to its startup scene. */
    void installMessages(com.openggf.mods.ModMessageCatalog catalog) {
        if (!catalog.ownerModId().equals(plan.ownerModId())) throw new IllegalArgumentException("Catalog belongs to another mod");
        messages = catalog;
    }

    public ModBackedGamePatch(ModRegistrationPlan plan) {
        this(plan, null, (owner, finding) -> {});
    }

    public ModBackedGamePatch(ModRegistrationPlan plan, ModFaultBoundary faultBoundary) {
        this(plan, faultBoundary, (owner, finding) -> {});
    }

    public ModBackedGamePatch(ModRegistrationPlan plan, ModFaultBoundary faultBoundary,
                              java.util.function.BiConsumer<String,
                                      com.openggf.game.sonic2.dataselect.S2SaveFinding> saveFindingSink) {
        this(plan, faultBoundary, saveFindingSink, productionRomArtSource(plan.baseGameId()));
    }

    ModBackedGamePatch(ModRegistrationPlan plan, ModFaultBoundary faultBoundary,
                       java.util.function.BiConsumer<String,
                               com.openggf.game.sonic2.dataselect.S2SaveFinding> saveFindingSink,
                       RomArtSheetSource romArtSource) {
        this(plan, faultBoundary, saveFindingSink, romArtSource, "content");
    }

    ModBackedGamePatch(ModRegistrationPlan plan, ModFaultBoundary faultBoundary,
                       java.util.function.BiConsumer<String,
                               com.openggf.game.sonic2.dataselect.S2SaveFinding> saveFindingSink,
                       String contentId) {
        this(plan, faultBoundary, saveFindingSink, productionRomArtSource(plan.baseGameId()), contentId);
    }

    private ModBackedGamePatch(ModRegistrationPlan plan, ModFaultBoundary faultBoundary,
                       java.util.function.BiConsumer<String,
                               com.openggf.game.sonic2.dataselect.S2SaveFinding> saveFindingSink,
                       RomArtSheetSource romArtSource, String contentId) {
        this.plan = Objects.requireNonNull(plan, "plan");
        this.contentId = Objects.requireNonNull(contentId, "contentId");
        this.faultBoundary = faultBoundary;
        this.saveFindingSink = Objects.requireNonNull(saveFindingSink, "saveFindingSink");
        this.romArtSource = Objects.requireNonNull(romArtSource, "romArtSource");
        if (!plan.hasContent()) throw new IllegalArgumentException("Backing patch requires content");
        if (!plan.mutators().isEmpty() && faultBoundary == null)
            throw new IllegalArgumentException("Mutators require an installed owner fault boundary");
        if (!plan.physicsTransforms().isEmpty() && faultBoundary == null)
            throw new IllegalArgumentException("Physics transforms require an installed owner fault boundary");
        if (!plan.objectArt().isEmpty()
                && !plan.preparedObjectArt().keySet().equals(plan.objectArt().keySet())) {
            throw new IllegalArgumentException("Backing patch requires validated object art");
        }
        if (!plan.preparedZones().isEmpty() && plan.preparedZones().size() != plan.zones().stream().mapToInt(zone -> zone.acts().size()).sum()) {
            throw new IllegalArgumentException("Backing patch requires validated mod zones");
        }
        if (plan.preparedZones().stream().anyMatch(zone -> zone.eventFactory() != null || zone.runtimeFactory() != null)
                && faultBoundary == null) {
            throw new IllegalArgumentException("Mod zone events require an installed fault boundary");
        }
        if (!plan.characters().isEmpty() && faultBoundary == null) {
            throw new IllegalArgumentException("Mod characters require an installed fault boundary");
        }
        if (!plan.levelPlacements().isEmpty() && faultBoundary == null) {
            throw new IllegalArgumentException("Placement plans require an installed fault boundary");
        }
        if (plan.startupScene() != null && faultBoundary == null) {
            throw new IllegalArgumentException("Mod startup scenes require an installed fault boundary");
        }
        if ((!plan.launchTeams().isEmpty() || !plan.inputFilters().isEmpty()
                || !plan.hudProfiles().isEmpty()) && faultBoundary == null) {
            throw new IllegalArgumentException(
                    "Mod gameplay policies require an installed fault boundary");
        }
    }

    public ModRegistrationPlan plan() { return plan; }

    @Override public boolean contributesMutators() { return !plan.mutators().isEmpty(); }

    /** Builds the editor from prepared registrations without applying patches or calling creators. */
    @Override public MutatorSetupPage.Factory prepareSetup(com.openggf.game.GameId game, List<MutatorHostPatch> contributions) {
        MutatorCatalog combined = null;
        for (var contribution : contributions) {
            if (contribution instanceof ModBackedGamePatch patch
                    && patch.faultBoundary.isOwnerAvailable(patch.plan.ownerModId())) {
                var definitions = List.copyOf(patch.plan.mutators().values());
                combined = combined == null ? new MutatorCatalog(definitions, patch.faultBoundary)
                        : combined.append(definitions, patch.faultBoundary);
            }
        }
        MutatorCatalog catalogue = combined;
        return catalogue == null ? null : donorActive -> new MutatorSetup(game, catalogue, donorActive);
    }

    @Override public ResolutionResult hostMutators(ResolutionResult.Resolved resolved,
                                                   GameplayLaunchRequest request, PatchContext context) {
        try {
            return new ResolutionResult.Resolved(DefaultMutatorHost.decorate(resolved.module(), request, context),
                    resolved.ownerFailures());
        } catch (ModFaultBoundary.CallbackAborted failure) {
            var owner = new PatchOwner.Mod(failure.owner());
            return new ResolutionResult.LaunchAborted(owner, "mutator-host", failure, Set.of(owner));
        }
    }

    @Override public String id() { return plan.ownerModId() + ":" + contentId; }
    @Override public String displayName() { return plan.ownerModId() + " content"; }
    @Override public String baseGameId() { return plan.baseGameId(); }
    @Override public boolean activatesFor(GameplayLaunchRequest request) {
        return plan.baseGameId().equals(request.gameId());
    }
    @Override public Set<LogicalRom> romPrerequisites() {
        return plan.romObjectArt().values().stream().filter(request -> request.programPath() == null).map(RomArtRequest::source)
                .filter(source -> !usesHostS2Rom(source, plan.baseGameId()))
                .collect(java.util.stream.Collectors.toUnmodifiableSet());
    }
    @Override public List<String> providedMainCharacters() {
        return plan.characters().keySet().stream()
                .map(com.openggf.game.CharacterKey::persisted).toList();
    }
    @Override public java.util.Map<com.openggf.game.CharacterKey,
            com.openggf.game.CharacterDefinition> providedCharacterDefinitions() {
        return plan.characters();
    }
    @Override public GameModule apply(GameModule base, PatchContext context) {
        ModZoneAdapter zoneAdapter = plan.preparedZones().isEmpty()
                ? null : base.getModZoneAdapter();
        List<PreparedModZone> resolvedZones = plan.preparedZones();
        if (!resolvedZones.isEmpty()) {
            if (zoneAdapter == GameModule.EMPTY_MOD_ZONE_ADAPTER) {
                throw new ModRegistrationException(plan.ownerModId(),
                        "MOD_ZONE_HOST_UNSUPPORTED",
                        "Host game does not support additive mod zones", null, null);
            }
            resolvedZones = resolvedZones.stream().map(zone -> {
                ModZoneLevelData hostData = prepareHostData(zone);
                zoneAdapter.validate(zone.ownerModId(), hostData);
                com.openggf.game.modzone.ModLevelSettingsValidation.validateCapabilities(base, hostData.settings());
                ModZoneRuntimeProfile profile = zoneAdapter.runtimeProfile(
                        zone.ownerModId(), hostData);
                if (!ModZoneRuntimeProfile.flatEmpty().equals(profile)) {
                    throw new ModRegistrationException(zone.ownerModId(),
                            "MOD_ZONE_RUNTIME_PROFILE_UNSUPPORTED",
                            "Host adapter requested unsupported additive-zone runtime features",
                            null, null);
                }
                PreparedModZone prepared = zone.withRuntimeProfile(profile, hostData);
                return zone.runtimeFactory() == null ? prepared : prepared.withRuntimeFactory(
                        new OwnedModZoneRuntimeFactory(zone.ownerModId(), zone.localKey(), zone.runtimeFactory(), faultBoundary, plan.contributionLimit()));
            }).toList();
        }
        List<PreparedModZone> publishedZones = resolvedZones;
        ModZoneDataSelectDecorator dataSelectDecorator =
                zoneAdapter instanceof ModZoneDataSelectDecorator decorator ? decorator : null;
        List<ModObjectKeyRegistry.Registration> registrations = plan.objectFactories().entrySet().stream()
                .map(entry -> new ModObjectKeyRegistry.Registration(
                        plan.ownerModId(), entry.getKey(), entry.getValue()))
                .toList();
        ModObjectKeyRegistry objectKeys = new ModObjectKeyRegistry(registrations);
        Map<String, ObjectSpriteSheet> romSheets = plan.romObjectArt().isEmpty()
                ? Map.of()
                : romArtSource.materialize(plan.ownerModId(), plan.romObjectArt(), context);
        GameModule decorated = new DelegatingGameModule(base, id()) {
            private final com.openggf.level.RegisteredLevelPlacements registeredPlacements =
                    plan.levelPlacements().isEmpty() ? null : publishLevelPlacements(
                            super.getGameService(com.openggf.level.RegisteredLevelPlacements.class),
                            super.getObjectPlacementEncoding());

            private com.openggf.game.PlayableCharacterRegistry playableCharacters;
            private com.openggf.game.ObjectArtProvider objectArtProvider;
            private com.openggf.game.ObjectArtProvider inheritedObjectArtProvider;
            private com.openggf.game.ZoneRegistry zoneRegistry;
            private com.openggf.game.LevelEventProvider levelEvents;
            private com.openggf.game.dataselect.DataSelectHostProfile dataSelectHost;
            private com.openggf.game.dataselect.DataSelectPresentationProvider dataSelectPresentation;
            private com.openggf.game.GameplayPolicyProvider gameplayPolicies;
            private PhysicsProvider physicsSource;
            private PhysicsProvider physicsProvider;
            private com.openggf.game.session.WorldSessionPolicyProvider worldPolicies;

            @Override
            public synchronized com.openggf.game.PlayableCharacterRegistry getPlayableCharacterRegistry() {
                if (playableCharacters == null) {
                    com.openggf.game.PlayableCharacterRegistry registry =
                            super.getPlayableCharacterRegistry();
                    for (var entry : plan.characters().entrySet()) {
                        registry = registry.register(entry.getKey(),
                                OwnerAwareCharacterDefinition.wrap(
                                        entry.getKey(), entry.getValue(), faultBoundary));
                    }
                    playableCharacters = registry;
                }
                return playableCharacters;
            }

            @Override
            public synchronized com.openggf.game.GameplayPolicyProvider getGameplayPolicyProvider() {
                if (gameplayPolicies == null) {
                    com.openggf.game.GameplayPolicyProvider inherited =
                            super.getGameplayPolicyProvider();
                    gameplayPolicies = new com.openggf.game.GameplayPolicyProvider() {
                        @Override
                        public java.util.Optional<com.openggf.game.GameplayLaunchTeam> launchTeam(
                                com.openggf.game.ZoneKey destination) {
                            if (destination instanceof com.openggf.game.ZoneKey.Mod key) {
                                var authoredTeam = publishedZones.stream()
                                        .filter(zone -> zone.ownerModId().equals(key.ownerModId()) && zone.localKey().equals(key.localName()))
                                        .filter(zone -> zone.hostData() != null && zone.hostData().settings().team() != null)
                                        .map(zone -> zone.hostData().settings().team()).findFirst();
                                if (authoredTeam.isPresent()) {
                                    com.openggf.game.session.GameplayTeamBootstrap.requireExactTeam(getPlayableCharacterRegistry(), authoredTeam.get());
                                    return authoredTeam;
                                }
                            }
                            if (faultBoundary == null) {
                                return inherited.launchTeam(destination);
                            }
                            return callGameplayPolicy(destination, () -> {
                                if (destination instanceof com.openggf.game.ZoneKey.Mod mod) {
                                    com.openggf.game.GameplayLaunchTeam contributed =
                                            plan.launchTeams().get(mod);
                                    if (contributed != null) {
                                        return java.util.Optional.of(contributed);
                                    }
                                }
                                return inherited.launchTeam(destination);
                            });
                        }

                        @Override
                        public java.util.Optional<com.openggf.game.GameplayInputFilter> inputFilter(
                                com.openggf.game.ZoneKey destination) {
                            if (faultBoundary == null) {
                                java.util.Optional<com.openggf.game.GameplayInputFilter> resolved =
                                        inherited.inputFilter(destination);
                                if (resolved.isEmpty()
                                        || resolved.get() == com.openggf.game.GameplayInputFilter.IDENTITY
                                        || resolved.get() instanceof OwnerAwareGameplayInputFilter) {
                                    return resolved;
                                }
                                throw new IllegalStateException(
                                        "A raw inherited mod input filter requires an installed fault boundary");
                            }
                            return callGameplayPolicy(destination, () -> {
                                java.util.Optional<com.openggf.game.GameplayInputFilter> resolved;
                                if (destination instanceof com.openggf.game.ZoneKey.Mod mod) {
                                    com.openggf.game.GameplayInputFilter contributed =
                                            plan.inputFilters().get(mod);
                                    if (contributed != null) {
                                        resolved = java.util.Optional.of(contributed);
                                    } else {
                                        resolved = inherited.inputFilter(destination);
                                    }
                                    return resolved.map(filter -> filter ==
                                                    com.openggf.game.GameplayInputFilter.IDENTITY
                                                    || filter instanceof OwnerAwareGameplayInputFilter
                                            ? filter
                                            : new OwnerAwareGameplayInputFilter(
                                                    mod.ownerModId(), filter, faultBoundary));
                                }
                                return inherited.inputFilter(destination);
                            });
                        }

                        @Override
                        public java.util.Optional<com.openggf.level.objects.HudProfile> hudProfile(
                                com.openggf.game.ZoneKey destination) {
                            if (faultBoundary == null) {
                                return inherited.hudProfile(destination);
                            }
                            return callGameplayPolicy(destination, () -> {
                                if (destination instanceof com.openggf.game.ZoneKey.Mod mod) {
                                    com.openggf.level.objects.HudProfile contributed =
                                            plan.hudProfiles().get(mod);
                                    if (contributed != null) {
                                        return java.util.Optional.of(contributed);
                                    }
                                }
                                return inherited.hudProfile(destination);
                            });
                        }

                        private <T> T callGameplayPolicy(com.openggf.game.ZoneKey destination,
                                                        java.util.function.Supplier<T> callback) {
                            if (!(destination instanceof com.openggf.game.ZoneKey.Mod mod)) {
                                return callback.get();
                            }
                            if (faultBoundary == null) {
                                throw new IllegalStateException(
                                        "Mod gameplay policies require an installed fault boundary");
                            }
                            return faultBoundary.call(mod.ownerModId(), callback);
                        }
                    };
                }
                return gameplayPolicies;
            }

            /**
             * The mod's startup scene is served as the engine-internal {@link OwnedSceneFactory}
             * game service (so the game package never depends on mod scene types). Only this
             * package can build one, and it runs every scene callback inside the fault boundary.
             */
            @Override
            public synchronized PhysicsProvider getPhysicsProvider() {
                PhysicsProvider inherited = super.getPhysicsProvider();
                if (plan.physicsTransforms().isEmpty() || inherited == null) return inherited;
                if (physicsSource != inherited) {
                    PhysicsProvider edited = inherited;
                    for (var transform : plan.physicsTransforms()) {
                        edited = transform.apply(edited, plan.ownerModId(), faultBoundary);
                    }
                    physicsProvider = edited;
                    physicsSource = inherited;
                }
                return physicsProvider;
            }

            /** The width the mod asked for ({@code ModContext.requireDisplayWidth}), else the base's. */
            @Override
            public String requiredDisplayAspect() {
                return plan.requiredDisplayAspect() != null ? plan.requiredDisplayAspect()
                        : super.requiredDisplayAspect();
            }

            @Override
            @SuppressWarnings("unchecked")
            public <T> T getGameService(Class<T> type) {
                if (type == com.openggf.game.session.WorldSessionPolicyProvider.class && !plan.mutators().isEmpty()) {
                    if (worldPolicies == null) {
                        worldPolicies = new com.openggf.mods.mutators.MutatorWorldProvider(
                                getGameService(com.openggf.mods.mutators.MutatorCatalog.class),
                                super.getGameService(com.openggf.game.session.WorldSessionPolicyProvider.class));
                    }
                    return type.cast(worldPolicies);
                }
                if (type == com.openggf.game.mutators.PreparedMutatorConfiguration.class) {
                    return type.cast(getGameService(com.openggf.mods.mutators.MutatorCatalog.class));
                }
                if (type == com.openggf.mods.mutators.MutatorCatalog.class && !plan.mutators().isEmpty()) {
                    var inherited = super.getGameService(com.openggf.mods.mutators.MutatorCatalog.class);
                    var catalog = inherited == null
                            ? new MutatorCatalog(List.copyOf(plan.mutators().values()), faultBoundary)
                            : inherited.append(List.copyOf(plan.mutators().values()), faultBoundary);
                    return type.cast(catalog);
                }
                if (type == OwnedSceneFactory.class && plan.startupScene() != null) {
                    return (T) new OwnedSceneFactory(plan.ownerModId(), plan.startupScene(), faultBoundary, messages);
                }
                if (type == com.openggf.level.RegisteredLevelPlacements.class && !plan.levelPlacements().isEmpty()) {
                    return type.cast(registeredPlacements);
                }
                return super.getGameService(type);
            }

            @Override
            public ObjectRegistry createObjectRegistry() {
                ObjectRegistry stockOrDecorated = super.createObjectRegistry();
                return registrations.isEmpty()
                        ? stockOrDecorated
                        : new ModDecoratedObjectRegistry(stockOrDecorated, objectKeys,
                                plan.objectPreviewArtKeys(), faultBoundary);
            }

            @Override
            public synchronized com.openggf.game.ObjectArtProvider getObjectArtProvider() {
                var inherited = super.getObjectArtProvider();
                if (plan.preparedObjectArt().isEmpty() && romSheets.isEmpty()) {
                    return inherited;
                }
                if (objectArtProvider == null || inheritedObjectArtProvider != inherited) {
                    objectArtProvider = ModArtOverlayProvider.decorate(inherited, plan.preparedObjectArt(), romSheets);
                    inheritedObjectArtProvider = inherited;
                }
                return objectArtProvider;
            }

            @Override
            public synchronized com.openggf.game.ZoneRegistry getZoneRegistry() {
                if (zoneRegistry == null) {
                    zoneRegistry = ModZoneRegistry.decorate(super.getZoneRegistry(), publishedZones);
                }
                return zoneRegistry;
            }

            @Override
            public com.openggf.game.MusicReference getLevelMusicReference(int zoneIndex, int actIndex) {
                return getZoneRegistry().getMusicReference(zoneIndex, actIndex);
            }

            @Override
            public com.openggf.level.Level loadLevelOverride(int levelIndex)
                    throws java.io.IOException {
                if (publishedZones.isEmpty()) return super.loadLevelOverride(levelIndex);
                com.openggf.game.ZoneRegistry registry = getZoneRegistry();
                if (registry instanceof ModZoneRegistry mods) {
                    PreparedModZone contribution = mods.levelContribution(levelIndex);
                    if (contribution != null) {
                        return zoneAdapter.load(contribution.ownerModId(), contribution.hostData());
                    }
                }
                return super.loadLevelOverride(levelIndex);
            }

            @Override
            public int[] getBackgroundScrollOverride(int levelIndex, int cameraX, int cameraY) {
                com.openggf.game.ZoneRegistry registry = getZoneRegistry();
                if (registry instanceof ModZoneRegistry mods) {
                    PreparedModZone contribution = mods.levelContribution(levelIndex);
                    if (contribution != null) {
                        if (contribution.runtimeFactory() != null) {
                            var parallax = com.openggf.game.GameServices.parallaxOrNull();
                            return new int[]{cameraX, parallax == null ? cameraY : parallax.getVscrollFactorBG()};
                        }
                        return switch (contribution.runtimeProfile().scroll()) {
                            case FLAT -> new int[]{cameraX, cameraY};
                        };
                    }
                }
                return super.getBackgroundScrollOverride(levelIndex, cameraX, cameraY);
            }

            @Override
            public synchronized com.openggf.game.LevelEventProvider getLevelEventProvider() {
                if (levelEvents == null) {
                    if (publishedZones.isEmpty()) {
                        return super.getLevelEventProvider();
                    }
                    int inheritedZoneCount = super.getZoneRegistry().getZoneCount();
                    levelEvents = new ModZoneEventProvider(super.getLevelEventProvider(),
                            inheritedZoneCount, publishedZones, faultBoundary);
                }
                return levelEvents;
            }

            @Override
            public synchronized com.openggf.game.dataselect.DataSelectHostProfile getDataSelectHostProfile() {
                if (plan.preparedZones().isEmpty()) return super.getDataSelectHostProfile();
                if (dataSelectHost == null) {
                    com.openggf.game.dataselect.DataSelectHostProfile inherited =
                            super.getDataSelectHostProfile();
                    com.openggf.game.dataselect.DataSelectHostProfile decorated =
                            dataSelectDecorator == null ? inherited
                            : dataSelectDecorator.decorateHostProfile(
                                    inherited, this::getZoneRegistry,
                                    (owner, finding) -> saveFindingSink.accept(owner,
                                            new com.openggf.game.sonic2.dataselect.S2SaveFinding(
                                                    finding.ownerModId(), finding.code(), finding.detail())));
                    dataSelectHost = ModGameStartResolver.decorate(decorated, inherited,
                            (ModZoneRegistry) getZoneRegistry(),
                            (owner, finding) -> saveFindingSink.accept(owner,
                                    new com.openggf.game.sonic2.dataselect.S2SaveFinding(
                                            finding.ownerModId(), finding.code(), finding.detail())));
                }
                return dataSelectHost;
            }

            @Override
            public synchronized com.openggf.game.dataselect.DataSelectPresentationProvider
                    getDataSelectPresentationProvider() {
                if (plan.preparedZones().isEmpty()) return super.getDataSelectPresentationProvider();
                if (dataSelectPresentation == null) {
                    com.openggf.game.dataselect.DataSelectPresentationProvider inherited =
                            super.getDataSelectPresentationProvider();
                    dataSelectPresentation = dataSelectDecorator == null ? inherited
                            : dataSelectDecorator.decoratePresentationProvider(
                                    inherited, getDataSelectHostProfile());
                }
                return dataSelectPresentation;
            }

            @Override
            public com.openggf.game.DataSelectProvider getDataSelectProvider() {
                return getDataSelectPresentationProvider();
            }
        };
        return OwnedModServices.decorate(decorated, plan, faultBoundary);
    }

    private static ModZoneLevelData prepareHostData(PreparedModZone zone) {
        try {
            return ModZoneLoader.prepareHostData(zone.definition());
        } catch (IOException e) {
            throw new ModRegistrationException(zone.ownerModId(), "MOD_ZONE_INVALID",
                    "Unable to prepare additive-zone data", null, e);
        }
    }
    /** Private-constructor lookup preserves level -> mods package direction and opaque authority. */
    private com.openggf.level.RegisteredLevelPlacements publishLevelPlacements(
            com.openggf.level.RegisteredLevelPlacements inherited,
            com.openggf.level.objects.ObjectPlacementEncoding encoding) {
        try {
            var type = com.openggf.level.RegisteredLevelPlacements.class;
            var lookup = java.lang.invoke.MethodHandles.privateLookupIn(type, java.lang.invoke.MethodHandles.lookup());
            var constructor = lookup.findConstructor(type, java.lang.invoke.MethodType.methodType(void.class,
                    String.class, String.class, Map.class, java.util.function.Consumer.class, type,
                    com.openggf.level.objects.ObjectPlacementEncoding.class));
            java.util.function.Consumer<Runnable> ownerBoundary = callback -> faultBoundary.run(plan.ownerModId(), callback);
            return (com.openggf.level.RegisteredLevelPlacements) constructor.invoke(
                    plan.ownerModId(), plan.baseGameId(), plan.levelPlacements(), ownerBoundary, inherited, encoding);
        } catch (RuntimeException | Error failure) {
            throw failure;
        } catch (Throwable failure) {
            throw new IllegalStateException("Cannot publish registered level placements", failure);
        }
    }

}
