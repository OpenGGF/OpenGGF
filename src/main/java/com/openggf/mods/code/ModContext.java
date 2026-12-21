package com.openggf.mods.code;

import com.openggf.game.patch.GamePatch;
import com.openggf.io.ModAssetRoot;
import com.openggf.game.ModKeySyntax;
import com.openggf.game.GameModuleRouting;
import com.openggf.catalog.StockGameCatalog;
import com.openggf.level.objects.ObjectFactory;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Creator-facing, owner-scoped registration transaction.
 *
 * <p>Nothing becomes visible until the engine freezes the complete transaction.
 * The first invalid or duplicate contribution poisons it, so a creator cannot
 * publish a partial character, object, patch, zone, or standalone module graph.</p>
 */
@com.openggf.game.ModApi
public final class ModContext {
    private final String owner;
    private final String baseGame;
    static final String ANY_GAME_RULE = "baseGame any needs a startup scene, title entry, per-game patch, playable characters, physics transform or typed mutator catalogue; "
            + "objects, object art, previews and service bundles require a scene, title entry or patch; "
            + "zones, ROM art intake, launch teams, input/HUD policies and decoded level patches "
            + "need a single base game";
    private final boolean standalone;
    private final boolean gameCard;
    private final ModAssetRoot assets;
    private final java.nio.file.Path storageRoot;
    /** Static Sonic 2 World REV01 ROM length; registration-time bound (no ROM open here). */
    private static final int SONIC2_ROM_LENGTH = 0x100000;

    private final Map<String, ObjectFactory> objects = new LinkedHashMap<>();
    private final Map<String, BakedSheetRef> art = new LinkedHashMap<>();
    private final Map<String, RomArtRequest> romArt = new LinkedHashMap<>();
    private final Map<String, String> objectPreviewArtKeys = new LinkedHashMap<>();
    private final List<GamePatch> patches = new ArrayList<>();
    private final Map<String, java.util.function.Supplier<com.openggf.game.GameServiceBundle>> serviceBundles = new LinkedHashMap<>();
    private final Map<String, com.openggf.level.LevelPatch> decodedLevelPatches = new LinkedHashMap<>();
    private com.openggf.mods.ModStorage storage;
    private com.openggf.mods.ModMessageCatalog messages;
    private final List<ModZoneContribution> zones = new ArrayList<>();
    private final java.util.Set<String> zoneKeys = new java.util.HashSet<>();
    private final Map<com.openggf.game.ZoneKey.Mod, com.openggf.game.GameplayLaunchTeam> launchTeams
            = new LinkedHashMap<>();
    private final Map<com.openggf.game.ZoneKey.Mod, com.openggf.game.GameplayInputFilter> inputFilters
            = new LinkedHashMap<>();
    private final Map<com.openggf.game.ZoneKey.Mod, com.openggf.level.objects.HudProfile> hudProfiles
            = new LinkedHashMap<>();
    private final String defaultInsertAfter;
    private final java.util.Set<String> patchIds = new java.util.HashSet<>();
    private final Map<com.openggf.game.CharacterKey, com.openggf.game.CharacterDefinition> characters
            = new LinkedHashMap<>();
    private final Map<Integer, com.openggf.level.LevelPlacementPlan> levelPlacements = new LinkedHashMap<>();
    private boolean frozen;
    private int successfulRegistrations;
    private int declaredActs;
    private ModRegistrationException poison;
    private com.openggf.game.GameModule gameModule;
    private com.openggf.mods.scene.ModSceneFactory startupScene;
    private final java.util.Set<String> declaredCardEntries;
    private final Map<String, com.openggf.mods.scene.ModSceneFactory> cardEntries = new LinkedHashMap<>();
    private ModTitleEntry titleEntry;
    private String requiredDisplayAspect;
    private final java.util.List<PhysicsTransform> physicsTransforms = new java.util.ArrayList<>();
    private final Map<String, com.openggf.mods.mutators.OwnedMutator> mutators = new LinkedHashMap<>();

    ModContext(String owner, String baseGame, ModAssetRoot assets) {
        this(owner, baseGame, assets, null);
    }

    ModContext(String owner, String baseGame, ModAssetRoot assets, String defaultInsertAfter) {
        this(owner, baseGame, assets, defaultInsertAfter, false);
    }

    ModContext(String owner, String baseGame, ModAssetRoot assets, String defaultInsertAfter,
            boolean standalone) {
        this(owner, baseGame, assets, defaultInsertAfter, standalone, com.openggf.game.save.SavePaths.root());
    }

    ModContext(String owner, String baseGame, ModAssetRoot assets, String defaultInsertAfter,
            boolean standalone, java.nio.file.Path storageRoot) {
        this(owner, baseGame, assets, defaultInsertAfter, standalone
                ? com.openggf.mods.ModType.STANDALONE : com.openggf.mods.ModType.PATCH, storageRoot);
    }

    ModContext(String owner, String baseGame, ModAssetRoot assets, String defaultInsertAfter,
            com.openggf.mods.ModType type, java.nio.file.Path storageRoot) {
        this(owner, baseGame, assets, defaultInsertAfter, type, storageRoot, java.util.Set.of());
    }

    ModContext(String owner, String baseGame, ModAssetRoot assets, String defaultInsertAfter,
            com.openggf.mods.ModType type, java.nio.file.Path storageRoot, java.util.Set<String> declaredCardEntries) {
        this.declaredCardEntries = java.util.Set.copyOf(declaredCardEntries);
        this.gameCard = type == com.openggf.mods.ModType.GAME;
        boolean standalone = type == com.openggf.mods.ModType.STANDALONE;
        this.storageRoot = Objects.requireNonNull(storageRoot, "storageRoot").toAbsolutePath().normalize();
        this.owner = ModKeySyntax.requireManifestId(owner);
        this.standalone = standalone;
        this.baseGame = standalone ? baseGame : Objects.requireNonNull(baseGame, "baseGame");
        if (standalone && baseGame != null) {
            throw new IllegalArgumentException("Standalone registration forbids a base game");
        }
        this.assets = Objects.requireNonNull(assets, "assets");
        this.defaultInsertAfter = defaultInsertAfter;
    }

    /** Returns the manifest id that namespaces every local registration. */
    public String ownerModId() { return owner; }
    /** Returns the stock game id (or {@code any} for shared scenes, title entries, mutators or per-game patches), or null for standalone. */
    public String baseGameId() { return baseGame; }
    /** Returns the immutable bounded asset snapshot while registration is open. */
    public ModAssetRoot modAssets() { requireOpen(); return assets; }

    /** Owner-derived storage, rooted by the host before registration. The handle may be retained. */
    public synchronized com.openggf.mods.ModStorage storage() {
        if (storage == null) storage = com.openggf.mods.scene.host.ModStorageFactory.forOwner(storageRoot, owner);
        return storage;
    }

    /**
     * This mod's translatable text from its {@code i18n/} catalog, following the player's language.
     * The handle may be retained by objects, patches and scenes; a mod without a catalog gets IDs back.
     */
    public synchronized com.openggf.mods.ModMessages messages() {
        return messageCatalog();
    }

    /** Engine-internal: the runtime installs the owner's validated catalog before {@code register}. */
    synchronized void installMessages(com.openggf.mods.ModMessageCatalog catalog) {
        Objects.requireNonNull(catalog, "catalog");
        if (!catalog.ownerModId().equals(owner)) throw new IllegalArgumentException("Catalog belongs to another mod");
        messages = catalog;
    }

    synchronized com.openggf.mods.ModMessageCatalog messageCatalog() {
        if (messages == null) messages = com.openggf.mods.ModMessageCatalog.none(owner);
        return messages;
    }

    /** Creates one shared service/rewind graph for each module application, inside this owner's fault boundary. */
    public void registerServiceBundle(String localKey, java.util.function.Supplier<com.openggf.game.GameServiceBundle> factory) {
        mutate(() -> {
            String key = ModKeySyntax.requireLocalName(localKey);
            if (serviceBundles.putIfAbsent(key, Objects.requireNonNull(factory, "factory")) != null)
                throw failure("Duplicate service bundle: " + key);
        });
    }

    /** Engine composition only: consume a just-registered public bundle without publishing a second controller. */
    java.util.function.Supplier<com.openggf.game.GameServiceBundle> extractServiceBundle(String localKey) {
        requireOpen();
        var factory = serviceBundles.remove(ModKeySyntax.requireLocalName(localKey));
        if (factory == null) throw failure("Missing service bundle for engine composition: " + localKey);
        return factory;
    }

    /** Registers a fixed instance; use a bundle factory for state recreated on each application. */
    public <T> void registerService(String localKey, Class<T> contract, T service) {
        registerServiceBundle(localKey, () -> com.openggf.game.GameServiceBundle.builder().service(contract, service).build());
    }

    /** The local key supplies identity; the adapter's reported key never grants authority. */
    public void registerRewindAdapter(String localKey, com.openggf.game.rewind.RewindSnapshottable<?> adapter) {
        registerServiceBundle(localKey, () -> com.openggf.game.GameServiceBundle.builder().rewindAdapter("state", adapter).build());
    }

    /** Applies an owner-bound immutable placement template exactly once to each final decoded level. */
    public void decodedLevelPatch(String localKey, com.openggf.level.LevelPatch patch) {
        mutate(() -> {
            String key = ModKeySyntax.requireLocalName(localKey);
            if (decodedLevelPatches.putIfAbsent(key, Objects.requireNonNull(patch, "patch")) != null)
                throw failure("Duplicate decoded level patch: " + key);
        });
    }

    /**
     * Stages the single no-ROM module owned by a standalone manifest.
     * Its identifier and game code must both equal {@link #ownerModId()}.
     */
    public void registerGameModule(com.openggf.game.GameModule module) {
        mutate(() -> {
            if (!standalone) throw failure("Only standalone manifests may register a game module");
            Objects.requireNonNull(module, "module");
            if (!GameModuleRouting.isStandalone(module)) {
                throw failure("Standalone module must report GameId.STANDALONE");
            }
            if (!owner.equals(module.getGameCode()) || !owner.equals(module.getIdentifier())) {
                throw failure("Standalone module identifier and game code must equal owner " + owner);
            }
            if (gameModule != null) throw failure("Standalone game module is already registered");
            gameModule = module;
        });
    }

    /**
     * Stages a game patch. A single-game mod's patches must name its {@code baseGame}; a
     * {@code baseGame: any} mod may register one or more patches per stock game ({@code s1},
     * {@code s2}, {@code s3k}, {@code scd}), and each applies only when its game launches and the player's
     * ROM for it is present. Objects, object art and service bundles of an {@code any} mod are
     * available in every game.
     */
    public void registerGamePatch(GamePatch patch) {
        mutate(() -> {
            if (standalone) throw failure("Standalone manifests cannot register game patches");
            Objects.requireNonNull(patch, "patch");
            if ("any".equals(baseGame) ? !StockGameCatalog.isStockCode(patch.baseGameId())
                    : !baseGame.equals(patch.baseGameId())) {
                throw failure("Patch targets " + patch.baseGameId() + " instead of " + baseGame);
            }
            String id = ownedPatchId(patch.id());
            if (id.equals(owner + ":content") || !patchIds.add(id)) {
                throw failure("Duplicate or reserved patch id: " + id);
            }
            patches.add(new NamespacedPatch(id, patch));
        });
    }

    /**
     * Stages a bounded transform for one native level index of this manifest's base game.
     * Only stock Sonic 2/Sonic 3 & Knuckles placement lists are supported. Additions
     * must name factories registered in this same transaction; all validation is atomic.
     */
    public void registerLevelPlacementPlan(int levelIndex, com.openggf.level.LevelPlacementPlan plan) {
        mutate(() -> {
            if (standalone || !("s2".equals(baseGame) || "s3k".equals(baseGame))) {
                throw failure("Placement plans require a stock S2/S3K patch base game");
            }
            if (levelIndex < 0 || levelIndex > 255 || levelPlacements.size() >= 8) {
                throw failure("Invalid stock level index or more than eight placement plans");
            }
            if (levelPlacements.putIfAbsent(levelIndex, Objects.requireNonNull(plan, "plan")) != null) {
                throw failure("Duplicate placement plan for stock level " + levelIndex);
            }
        });
    }

    public void registerObject(String key, ObjectFactory factory) {
        mutate(() -> {
            String owned = ModKeySyntax.requireOwnedKey(owner, key);
            if (objects.putIfAbsent(owned, Objects.requireNonNull(factory, "factory")) != null) {
                throw failure("Duplicate object key: " + owned);
            }
        });
    }

    /**
     * Stages one owner-tagged playable character in this transaction.
     * {@code localName} is combined with {@link #ownerModId()}, and the resulting
     * key must exactly equal {@link com.openggf.game.CharacterDefinition#key()}.
     */
    public void registerCharacter(String localName, com.openggf.game.CharacterDefinition definition) {
        mutate(() -> {
            com.openggf.game.CharacterKey expected = com.openggf.game.CharacterKey.mod(owner, localName);
            Objects.requireNonNull(definition, "definition");
            if (!expected.equals(definition.key())) {
                throw failure("Character definition key must equal owner-scoped key " + expected.persisted());
            }
            if (characters.putIfAbsent(expected, definition) != null) {
                throw failure("Duplicate character key: " + expected.persisted());
            }
        });
    }

    public void registerObjectArt(String key, BakedSheetRef sheet) {
        mutate(() -> {
            String owned = ModKeySyntax.requireOwnedKey(owner, key);
            if (romArt.containsKey(owned)
                    || art.putIfAbsent(owned, Objects.requireNonNull(sheet, "sheet")) != null) {
                throw failure("Duplicate object-art key: " + owned);
            }
        });
    }

    /**
     * Stages object art to be materialized from the user's Sonic 2 ROM at gameplay launch.
     * Only available to Sonic 2 patch mods; the art is served under the owner-namespaced key
     * through the same overlay as {@link #registerObjectArt}.
     */
    public void registerRomObjectArt(String key, RomArtRequest request) {
        if (!"s2".equals(baseGame)) {
            mutate(() -> { throw failure("ROM art intake is supported only for Sonic 2 patch mods"); });
            return;
        }
        registerRomObjectArt(key, com.openggf.game.patch.LogicalRom.S2, request);
    }

    /** Stages art from a named S1/S2 logical ROM; S1 uses byte-count, five-byte mappings. */
    public void registerRomObjectArt(String key, com.openggf.game.patch.LogicalRom source,
            RomArtRequest request) {
        mutate(() -> {
            if (standalone) throw failure("ROM art intake is not available to standalone modules");
            Objects.requireNonNull(request, "request");
            RomArtRequest sourced = new RomArtRequest(request.artAddress(), request.compression(),
                    request.uncompressedByteSize(), request.mappingAddress(), request.dplcAddress(),
                    request.paletteLine(), request.bankSize(), source);
            int length = source == com.openggf.game.patch.LogicalRom.S1 ? 0x80000 : SONIC2_ROM_LENGTH;
            if (request.artAddress() >= length || request.mappingAddress() >= length
                    || request.dplcAddress() >= length
                    || (long) request.artAddress() + request.uncompressedByteSize() > length) {
                throw failure("ROM art request address beyond " + source + " ROM bounds: " + key);
            }
            String owned = ModKeySyntax.requireOwnedKey(owner, key);
            if (art.containsKey(owned) || romArt.putIfAbsent(owned, sourced) != null) {
                throw failure("Duplicate object art key: " + owned);
            }
        });
    }

    /** Stages byte-count S1-format object mappings from a named file on the host's stock medium.
     * Addresses are file-relative. Native ISO names are checked by the media owner at launch. */
    public void registerProgramObjectArt(String key, String nativeFile, RomArtRequest request) {
        mutate(() -> {
            if (standalone || "any".equals(baseGame)) throw failure("Program art requires one stock host");
            Objects.requireNonNull(nativeFile, "nativeFile");
            Objects.requireNonNull(request, "request");
            var staged = new RomArtRequest(request.artAddress(), request.compression(), request.uncompressedByteSize(),
                    request.mappingAddress(), 0, request.paletteLine(), request.bankSize(),
                    com.openggf.game.patch.LogicalRom.S1, nativeFile);
            if (request.hasDplc()) throw failure("Program object art uses direct mappings; DPLC is not supported");
            String owned = ModKeySyntax.requireOwnedKey(owner, key);
            if (art.containsKey(owned) || romArt.putIfAbsent(owned, staged) != null)
                throw failure("Duplicate object art key: " + owned);
        });
    }

    /** Explicit editor-preview association; object identity and art identity remain independent. */
    public void registerObjectPreview(String objectKey, String artKey) {
        mutate(() -> {
            String object=ModKeySyntax.requireOwnedKey(owner,objectKey);
            String artIdentity=ModKeySyntax.requireOwnedKey(owner,artKey);
            if(objectPreviewArtKeys.putIfAbsent(object,artIdentity)!=null)
                throw failure("Duplicate object preview mapping: "+object);
        });
    }

    public void registerZone(ModZoneContribution contribution) {
        mutate(() -> {
            if (standalone) throw failure("Standalone manifests cannot register additive zones");
            Objects.requireNonNull(contribution, "contribution");
            long totalActs = 1L + contribution.additionalActs().size() + declaredActs;
            if (totalActs > assets.limits().maxCollectionEntries())
                throw failure("Owner authored-act limit exceeded: " + assets.limits().maxCollectionEntries());
            String anchor = resolveZoneAnchor(contribution);
            ModZoneContribution frozen = anchor == null
                    ? contribution : contribution.withDefaultAnchor(anchor);
            if (anchor != null
                    && !com.openggf.mods.StockProgressionAnchors.contains(baseGame, anchor)) {
                throw failure("Zone insertion anchor is not results-driven: " + frozen.insertAfter());
            }
            if (!zoneKeys.add(frozen.localKey())) {
                throw failure("Duplicate zone key: " + owner + ":" + frozen.localKey());
            }
            zones.add(frozen);
            declaredActs = Math.toIntExact(totalActs);
        });
    }

    public void registerLaunchTeam(ModLaunchTeamContribution contribution) {
        mutate(() -> {
            Objects.requireNonNull(contribution, "contribution");
            com.openggf.game.ZoneKey.Mod destination = requireOwnedDestination(
                    contribution.destination());
            if (launchTeams.putIfAbsent(destination, contribution.team()) != null) {
                throw failure("Duplicate launch-team policy for " + destination);
            }
        });
    }

    public void registerInputFilter(ModInputFilterContribution contribution) {
        mutate(() -> {
            Objects.requireNonNull(contribution, "contribution");
            com.openggf.game.ZoneKey.Mod destination = requireOwnedDestination(
                    contribution.destination());
            if (inputFilters.putIfAbsent(destination, contribution.filter()) != null) {
                throw failure("Duplicate input-filter policy for " + destination);
            }
        });
    }

    /**
     * Opens a full-screen {@link com.openggf.mods.scene.ModScene} from this game's own hub card.
     * Requires a {@code type: game} manifest. The scene draws with a
     * {@link com.openggf.mods.scene.SceneCanvas} and can return to the stock title
     * ({@link com.openggf.mods.scene.SceneContext#exitToGameTitle()}) or the master title.
     * Every scene callback runs inside the mod fault boundary. One startup scene per mod.
     */
    public void registerStartupScene(com.openggf.mods.scene.ModSceneFactory factory) {
        mutate(() -> {
            if (!gameCard) throw failure("Only game manifests can register a startup scene");
            Objects.requireNonNull(factory, "factory");
            if (startupScene != null) throw failure("Startup scene is already registered");
            startupScene = factory;
        });
    }

    /**
     * Binds a manifest card's named entry to an owner-scoped scene. The hub opens it directly
     * and supplies the hosted gameplay API. Several cards may share an entry.
     */
    public void registerCardEntry(String key, com.openggf.mods.scene.ModSceneFactory factory) {
        mutate(() -> {
            if (!declaredCardEntries.contains(ModKeySyntax.requireLocalName(key)))
                throw failure("Card entry is not declared by this mod: " + key);
            if (cardEntries.putIfAbsent(key, Objects.requireNonNull(factory, "factory")) != null)
                throw failure("Duplicate card entry: " + key);
        });
    }

    Map<String, com.openggf.mods.scene.ModSceneFactory> cardEntries() {
        return Map.copyOf(cardEntries);
    }

    /**
     * Adds an entry to the OpenGGF master title's action menu that opens a full-screen
     * {@link com.openggf.mods.scene.ModScene}. Unlike a startup scene it never replaces a game's
     * title: the player chooses it. The scene may launch stock gameplay runs through
     * {@link com.openggf.mods.scene.SceneContext#gameplay()} and is resumed when each run ends.
     * Available to patch mods of any base game, including {@code any}. One entry per mod; the
     * label is shown upper-case and truncated to 24 characters.
     */
    public void registerTitleEntry(String label, com.openggf.mods.scene.ModSceneFactory factory) {
        mutate(() -> {
            if (standalone) throw failure("Standalone manifests cannot register a title entry");
            Objects.requireNonNull(factory, "factory");
            String text = Objects.requireNonNull(label, "label").strip();
            if (text.isEmpty()) throw failure("Title entry label must not be blank");
            if (titleEntry != null) throw failure("Title entry is already registered");
            titleEntry = new ModTitleEntry(text.length() > 24 ? text.substring(0, 24) : text, factory);
        });
    }

    /** The title entry registered by this context, or null. */
    ModTitleEntry titleEntry() {
        return titleEntry;
    }

    /**
     * Runs this patch mod's sessions at a fixed logical display width instead of the player's
     * {@code display.aspect} setting: 320 (4:3), 352, 400 (16:9), 528 or 800 pixels, always
     * 224 tall. The engine applies the matching preset as a session override when the mod's
     * game launches, before a startup scene opens, refitting the window; the player's setting
     * returns at the master title. Trace and deterministic test launches keep their own aspect.
     * Without this call {@code SceneContext.width()} follows the player's setting. One call per
     * mod; when several enabled mods ask, the mod applied last wins.
     */
    public void requireDisplayWidth(int width) {
        mutate(() -> {
            if (standalone) throw failure("Standalone manifests cannot require a display width");
            if (requiredDisplayAspect != null) throw failure("A display width is already required");
            String preset = null;
            for (com.openggf.configuration.WidescreenAspect aspect
                    : com.openggf.configuration.WidescreenAspect.values()) {
                if (aspect.pixelWidth() == width) preset = aspect.name();
            }
            if (preset == null) {
                throw failure("Display width " + width + " is not a preset (320, 352, 400, 528 or 800)");
            }
            requiredDisplayAspect = preset;
        });
    }

    /**
     * Stages a stock-game physics profile edit for matching character codes.
     * Edits compose in registration and mod load order. Both the normal and optional
     * initial profiles are edited; host water and speed-shoes modifiers are preserved.
     * Both callbacks must be deterministic and side-effect-free.
     */
    public void transformPhysics(java.util.function.Predicate<String> characters,
                                 java.util.function.Function<com.openggf.game.PhysicsProfile, com.openggf.game.PhysicsProfile> edit) {
        mutate(() -> {
            if (standalone) throw failure("Physics transforms require a stock-game patch owner");
            physicsTransforms.add(new PhysicsTransform(characters, edit));
        });
    }

    /** Stages a dormant mutator; ownership comes only from this registration transaction. */
    public void registerMutator(com.openggf.mods.mutators.MutatorDefinition definition) {
        mutate(() -> {
            if (standalone) {
                throw failure("Mutators require a stock-game patch owner");
            }
            com.openggf.mods.mutators.OwnedMutator owned =
                    new com.openggf.mods.mutators.OwnedMutator(owner, definition, messageCatalog());
            if (mutators.size() >= 32 || mutators.putIfAbsent(owned.key(), owned) != null) {
                throw failure("Too many mutators or duplicate mutator key: " + owned.key());
            }
        });
    }

    public void registerHudProfile(ModHudProfileContribution contribution) {
        mutate(() -> {
            Objects.requireNonNull(contribution, "contribution");
            com.openggf.game.ZoneKey.Mod destination = requireOwnedDestination(
                    contribution.destination());
            if (hudProfiles.putIfAbsent(destination, contribution.profile()) != null) {
                throw failure("Duplicate HUD-profile policy for " + destination);
            }
        });
    }

    private com.openggf.game.ZoneKey.Mod requireOwnedDestination(
            com.openggf.game.ZoneKey destination) {
        if (!(destination instanceof com.openggf.game.ZoneKey.Mod mod)
                || !owner.equals(mod.ownerModId())) {
            throw failure("Gameplay policy destination must be an owner-scoped mod zone");
        }
        return mod;
    }

    private String resolveZoneAnchor(ModZoneContribution contribution) {
        if (contribution.terminalCampaign()) return null;
        if (contribution.insertAfter() != null) return contribution.insertAfter();
        if (defaultInsertAfter != null) return defaultInsertAfter;
        // A host without a compatibility default (notably S3K) keeps game-start zones
        // addressable but outside stock progression instead of inventing an anchor.
        return com.openggf.mods.StockProgressionAnchors.defaultAnchorFor(baseGame).orElse(null);
    }

    /** Stages a manifest-declared stock-key override without creator namespacing. */
    void registerManifestArtOverride(String stockKey, BakedSheetRef sheet) {
        mutate(() -> {
            String key = com.openggf.mods.ModManifest.requireArtOverrideKey(stockKey);
            if (art.putIfAbsent(key, Objects.requireNonNull(sheet, "sheet")) != null) {
                throw failure("Duplicate object-art key: " + key);
            }
        });
    }

    ModRegistrationPlan freeze() {
        requireOpen();
        try {
            if (standalone && gameModule == null) {
                throw failure("Standalone manifest must register exactly one game module");
            }
            if (!cardEntries.keySet().containsAll(declaredCardEntries)) {
                var missing = new java.util.TreeSet<>(declaredCardEntries);
                missing.removeAll(cardEntries.keySet());
                throw failure("Missing card entry factories: " + String.join(", ", missing));
            }
            boolean codeRole = startupScene != null || titleEntry != null || !cardEntries.isEmpty() || !patches.isEmpty();
            boolean sharedRuntimeContent = !objects.isEmpty() || !art.isEmpty()
                    || !objectPreviewArtKeys.isEmpty() || !serviceBundles.isEmpty();
            if ("any".equals(baseGame) && ((!codeRole && mutators.isEmpty() && characters.isEmpty() && physicsTransforms.isEmpty())
                    || (sharedRuntimeContent && !codeRole) || !zones.isEmpty()
                    || !romArt.isEmpty() || !launchTeams.isEmpty()
                    || !inputFilters.isEmpty() || !hudProfiles.isEmpty() || !decodedLevelPatches.isEmpty())) {
                throw failure(ANY_GAME_RULE);
            }
            levelPlacements.values().forEach(placement -> {
                for (var addition : placement.additions()) {
                    String key = ModKeySyntax.requireOwnedKey(owner, addition.localKey());
                    if (!objects.containsKey(key)) throw failure("Placement names unknown local object factory: " + key);
                }
            });
            objectPreviewArtKeys.forEach((objectKey,artKey)-> {
                if(!objects.containsKey(objectKey))throw failure("Preview maps unknown object key: "+objectKey);
                if(!art.containsKey(artKey))throw failure("Preview maps unknown art key: "+artKey);
            });
            java.util.ArrayList<PreparedModZone> prepared = new java.util.ArrayList<>();
            for (ModZoneContribution zone : zones) {
                List<BakedLevelRef> acts = zone.acts();
                if (prepared.size() + acts.size() > assets.limits().maxCollectionEntries())
                    throw failure("Owner prepared act limit exceeded");
                for (int act = 0; act < acts.size(); act++) {
                    ModLevelDefinition definition = ModLevelDefinitionParser.read(assets, acts.get(act));
                    prepared.add(PreparedModZone.prepared(owner, zone, definition, act));
                }
            }
            try {
                com.openggf.mods.mutators.MutatorSessionState.validateCatalog(mutators);
            } catch (IllegalArgumentException invalid) {
                throw failure("Invalid mutator graph: " + safeMessage(invalid));
            }
            frozen = true;
            return new ModRegistrationPlan(owner, baseGame, objects, art, Map.of(), patches,
                    zones, prepared,objectPreviewArtKeys,characters,gameModule,romArt,
                    launchTeams, inputFilters, hudProfiles, startupScene, requiredDisplayAspect,
                    serviceBundles, decodedLevelPatches, assets.limits().maxCollectionEntries(), mutators, levelPlacements, physicsTransforms);
        } catch (java.io.IOException | RuntimeException rejected) {
            if (rejected instanceof ModRegistrationException registration) poison = registration;
            else poison = new ModRegistrationException(owner, "MOD_LEVEL_ASSET_INVALID",
                    "Missing or invalid baked level registration", null, rejected);
            throw poison;
        }
    }

    private String ownedPatchId(String value) {
        Objects.requireNonNull(value, "patch id");
        if (value.indexOf(':') >= 0) {
            String display = ModKeySyntax.requireDisplayKey(value);
            if (!display.startsWith(owner + ":")) throw failure("Patch id belongs to another owner: " + value);
            return display;
        }
        return ModKeySyntax.requireOwnedKey(owner, value);
    }

    private void requireOpen() {
        if (poison != null) throw poison;
        if (frozen) throw failure("Registration transaction is already frozen");
    }

    private void mutate(Runnable mutation) {
        requireOpen();
        try {
            if (successfulRegistrations >= assets.limits().maxCollectionEntries()) {
                throw failure("Owner registration limit exceeded: " + assets.limits().maxCollectionEntries());
            }
            mutation.run();
            successfulRegistrations++;
        } catch (RuntimeException rejected) {
            if (poison == null) {
                poison = rejected instanceof ModRegistrationException structured
                        ? structured
                        : new ModRegistrationException(owner,
                                "Registration transaction rejected: " + safeMessage(rejected), rejected);
            }
            throw poison;
        }
    }

    private static String safeMessage(Throwable failure) {
        return failure.getMessage() == null || failure.getMessage().isBlank()
                ? failure.getClass().getSimpleName() : failure.getMessage();
    }

    private ModRegistrationException failure(String message) {
        return new ModRegistrationException(owner, message);
    }

    /** Freezes creator-controlled identity while delegating behavior to the patch. */
    private record NamespacedPatch(String id, GamePatch delegate) implements GamePatch {
        @Override public String displayName() { return delegate.displayName(); }
        @Override public String baseGameId() { return delegate.baseGameId(); }
        @Override public boolean activatesFor(com.openggf.game.patch.GameplayLaunchRequest request) {
            return delegate.activatesFor(request);
        }
        @Override public java.util.Set<com.openggf.game.patch.LogicalRom> romPrerequisites() {
            return delegate.romPrerequisites();
        }
        @Override public java.util.Set<com.openggf.game.patch.LogicalRom> optionalRomPrerequisites() {
            return delegate.optionalRomPrerequisites();
        }
        @Override public java.util.List<String> providedMainCharacters() {
            return delegate.providedMainCharacters();
        }
        @Override public java.util.Map<com.openggf.game.CharacterKey, com.openggf.game.CharacterDefinition>
                providedCharacterDefinitions() {
            return delegate.providedCharacterDefinitions();
        }
        @Override public com.openggf.game.GameModule apply(com.openggf.game.GameModule base,
                com.openggf.game.patch.PatchContext context) {
            return delegate.apply(base, context);
        }
    }
}
