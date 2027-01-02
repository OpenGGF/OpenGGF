package com.openggf.level;

import com.openggf.configuration.SonicConfiguration;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.game.Game;
import com.openggf.sprites.art.PlayerSpriteArtProvider;
import com.openggf.data.Rom;
import com.openggf.data.RomByteReader;
import com.openggf.sprites.art.SpindashDustArtProvider;
import com.openggf.game.CrossGameFeatureProvider;
import com.openggf.game.CrossGameFeatureInternalAccess;
import com.openggf.game.CharacterDefinition;
import com.openggf.game.CharacterKey;
import com.openggf.game.GameId;
import com.openggf.game.GameModule;
import com.openggf.game.GameServices;
import com.openggf.game.ObjectArtOverlayProvider;
import com.openggf.game.PlayerCharacter;
import com.openggf.game.competition.NativeCompetitionRoster;
import com.openggf.game.internal.CharacterWaterPolicy;
import com.openggf.game.resources.DynamicArtDecisionOwner;
import com.openggf.game.resources.DynamicArtLifecycleService;
import com.openggf.game.rules.DynamicArtDmaServiceModel;
import com.openggf.game.rules.GameRules;
import com.openggf.game.rules.PowerUpRules;
import com.openggf.graphics.GraphicsManager;
import com.openggf.graphics.RenderContext;
import com.openggf.sprites.Sprite;
import com.openggf.sprites.art.SpriteArtSet;
import com.openggf.sprites.managers.SpindashDustController;
import com.openggf.sprites.managers.SpriteManager;
import com.openggf.sprites.managers.SpriteManagerInternalAccess;
import com.openggf.sprites.managers.TailsTailsController;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import com.openggf.sprites.playable.SuperStateInternalAccess;
import com.openggf.sprites.playable.Tails;
import com.openggf.sprites.render.PlayerSpriteRenderer;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.logging.Logger;

import static java.util.logging.Level.SEVERE;

/**
 * Owns playable sprite renderer, DPLC bank, palette context, and auxiliary
 * playable-art setup for level loads and runtime playable refreshes.
 */
final class LevelPlayableArtInitializer {
    private static final Logger LOGGER = LevelManager.LOGGER;

    private final LevelManager levelManager;
    private final SpriteManager spriteManager;
    private final GraphicsManager graphicsManager;
    private final SonicConfigurationService configService;
    private final CrossGameFeatureProvider crossGameFeatures;

    private int sidekickPatternBankCursor;
    /**
     * The admitted team's shared follower art, sealed at admission; replaced by every team-art
     * initialization. Null until the first admission: only admitted followers draw from it.
     */
    private com.openggf.sprites.render.SharedPlayableArt sharedFollowerArt;
    private final Map<String, DynamicArtDecisionOwner> playerArtDplcOwners = new HashMap<>();

    LevelPlayableArtInitializer(LevelManager levelManager,
                                SpriteManager spriteManager,
                                GraphicsManager graphicsManager,
                                SonicConfigurationService configService,
                                CrossGameFeatureProvider crossGameFeatures) {
        this.levelManager = levelManager;
        this.spriteManager = spriteManager;
        this.graphicsManager = graphicsManager;
        this.configService = configService;
        this.crossGameFeatures = crossGameFeatures;
    }

    /**
     * Establishes the ROM's persistent last-loaded-DPLC residency before the
     * first ordinary level iteration.
     *
     * <p>{@code InitPlayers} creates the player objects at
     * docs/s2disasm/s2.asm:4945, i.e. before the title-card leave loop at
     * docs/s2disasm/s2.asm:5060-5066 (WaitForVint / RunObjects / BuildSprites /
     * RunPLC_RAM). That loop therefore runs {@code Sonic_Animate} and
     * {@code LoadSonicDynPLC} with the players loaded, so
     * {@code Sonic_LastLoadedDPLC} (docs/s2disasm/s2.asm:38829-38840) and
     * {@code Tails_LastLoadedDPLC} (docs/s2disasm/s2.asm:41659-41690) already
     * hold the displayed mapping frame when {@code Level_MainLoop} starts; they
     * are cleared to -1 only on a character swap (docs/s2disasm/s2.asm:26039-26041).
     * A headless load omits that presentation, so the first gameplay animation
     * tick saw "no previous frame" and submitted a DMA transfer the ROM had
     * already retired. Replaying the loop's own animation ticks, at the ROM's
     * VBlank-then-RunObjects order (queue at s2.asm:1713, drain at s2.asm:1769),
     * makes gameplay frame 0 submit exactly when the mapping frame really
     * changed across the loop. S1 (docs/s1disasm/_incObj/01 Sonic.asm:2391-2398)
     * and S3K (docs/skdisasm/sonic3k.asm:25256-25258) use the same predicate;
     * they contribute no iterations unless their own init profile declares one.
     */
    void replaySkippedPresentationPlayerAnimation(
            int iterations, int passesBeforeFirstVBlank) {
        if (iterations <= 0 || spriteManager == null) {
            return;
        }
        List<AbstractPlayableSprite> playables = new ArrayList<>();
        AbstractPlayableSprite main = spriteManager.getMainPlayable();
        if (main != null) {
            playables.add(main);
        }
        playables.addAll(spriteManager.getSidekicks());
        if (playables.isEmpty()) {
            return;
        }
        var dynamicArt = GameServices.dynamicArtLifecycleOrNull();
        for (int frame = 0; frame < iterations; frame++) {
            // The leading object passes the profile declares run outside the
            // omitted presentation's wait loop, so no V-blank precedes them;
            // the loop's first WaitForVint drains the queue they built.
            if (frame >= passesBeforeFirstVBlank && dynamicArt != null) {
                dynamicArt.serviceResidentPlayerArt();
                if (dynamicArt.isRunActive()) {
                    dynamicArt.serviceProductionVBlank();
                }
            }
            for (AbstractPlayableSprite playable : playables) {
                playable.getAnimationManager().update(frame);
            }
        }
    }

    private final Map<AbstractPlayableSprite, com.openggf.level.objects.PoweredPlayableArtBinding.Result> poweredArt = new java.util.IdentityHashMap<>();
    private boolean runtimeRefresh;

    void refresh() {
        runtimeRefresh = true;
        try {
            initialize();
        } finally {
            runtimeRefresh = false;
        }
    }

    void initializeForLoad() {
        // Level_ClrRam zeroes the RAM block holding the player
        // last-loaded-DPLC registers on every level load, before the level's
        // players are created and their art primed (S2:
        // clearRAM Misc_Variables,Misc_Variables_End, with
        // Sonic_LastLoadedDPLC / Tails_LastLoadedDPLC /
        // TailsTails_LastLoadedDPLC inside it at
        // docs/s2disasm/s2.constants.asm:1484, 1556, 1625-1626, 1629; S1:
        // clearRAM v_levelvariables, docs/s1disasm/sonic.asm:2742, with
        // v_sonframenum inside it at docs/s1disasm/_Variables.asm:179, 230,
        // 301). A level entered after a special stage must therefore not dedup
        // its first player transfer against the mapping frame that stage left
        // in the shared register. Only the level-load phase does this;
        // refreshPlayableSpriteArt rebuilds renderers mid-gameplay, where no
        // clearRAM runs.
        var levelLoadLifecycle = GameServices.dynamicArtLifecycleOrNull();
        if (levelLoadLifecycle != null) {
            levelLoadLifecycle.clearPlayerDplcDedupRegistersForLevelLoad();
        }
        initialize();
    }

    void initialize() {
        if (hasOnlyBuiltinPlayables()) {
            initializeBuiltinTeamLegacy();
            return;
        }
        CrossGameFeatureProvider crossGame = crossGameFeatures;
        PlayerSpriteArtProvider artProvider;
        Game game = levelManager.game;
        if (CrossGameFeatureProvider.isActive()) {
            artProvider = crossGame;
        } else if (game instanceof PlayerSpriteArtProvider p) {
            artProvider = p;
        } else artProvider = null;

        Sprite player = spriteManager.getSprite(resolveMainCharacterCode());
        if (!(player instanceof AbstractPlayableSprite playable)) {
            return;
        }
        try {
            SpriteArtSet stockMainArt = loadRawPlayableArt(playable, artProvider);
            SpriteArtSet mainArt = applyPlayableArtOverlay(playable, playable.characterKey().persisted(), stockMainArt);
            Palette mainPalette = loadCharacterPalette(playable,
                    playable.characterKey().persisted(), artProvider);
            Palette mainWaterPalette = loadNativeDonorWater(playable,
                    playable.characterKey().persisted());
            List<AbstractPlayableSprite> sidekicks = SpriteManagerInternalAccess.sidekicksInTeamOrder(spriteManager);
            List<SpriteArtSet> sidekickArts = new ArrayList<>(sidekicks.size());
            List<Palette> sidekickPalettes = new ArrayList<>(sidekicks.size());
            List<Palette> sidekickWaterPalettes = new ArrayList<>(sidekicks.size());
            List<String> sidekickNames = new ArrayList<>(sidekicks.size());
            for (AbstractPlayableSprite sidekick : sidekicks) {
                String name = spriteManager.getSidekickCharacterName(sidekick);
                if (name == null || name.isBlank()) {
                    name = sidekick.characterKey().persisted();
                }
                sidekickNames.add(name);
                sidekickArts.add(loadPlayableArt(sidekick, artProvider));
                sidekickPalettes.add(loadCharacterPalette(sidekick, name, artProvider));
                sidekickWaterPalettes.add(loadNativeDonorWater(sidekick, name));
            }
            if (!validArt(mainArt) || sidekickArts.stream().anyMatch(art -> !validArt(art))) {
                LOGGER.warning("No playable sprite art published: the art of "
                        + (validArt(mainArt) ? "a sidekick" : "the main character") + " is missing or unusable.");
                return;
            }
            TeamArtBudget budget = new TeamArtBudget(graphicsManager.getPatternAtlas());
            var shared = new com.openggf.sprites.render.SharedPlayableArt(budget::reserveUncharged);
            boolean mainBankExpanded = stockMainArt != null && mainArt.bankSize() > stockMainArt.bankSize();
            Integer mainShiftedBase = (!playable.characterKey().isBuiltin() || mainBankExpanded)
                    ? budget.reserve(mainArt) : null;
            if (mainShiftedBase == null) budget.includeFixed(mainArt);
            boolean[] mayShare = new boolean[sidekicks.size()];
            for (int i = 0; i < mayShare.length; i++) mayShare[i] = followerMayShareArt(i, sidekicks.get(i));
            var bodies = bodySharing(sidekickArts, mayShare);
            List<Integer> sidekickBases = new ArrayList<>(sidekickArts.size());
            for (int i = 0; i < sidekickArts.size(); i++) {
                budget.member(i + 1);
                if (bodies.shares()[i]) {
                    shared.place(sidekickArts.get(i));
                    budget.charge(bodies.charges()[i]);
                }
                sidekickBases.add(bodies.shares()[i] ? null : budget.reserve(sidekickArts.get(i)));
            }
            AuxiliaryBanks auxiliaryBanks = new AuxiliaryBanks(budget, shared, levelManager.activeGameModule());
            LoadedAuxiliaryArt mainLoaded = auxiliaryBanks.load(playable, mainArt);
            List<LoadedAuxiliaryArt> loaded = new ArrayList<>(sidekicks.size());
            for (int i = 0; i < sidekicks.size(); i++) loaded.add(auxiliaryBanks.load(sidekicks.get(i), sidekickArts.get(i)));
            AuxiliarySharing sharing = auxiliarySharing(mainLoaded, loaded, sidekicks, mayShare);
            List<PreparedAuxiliaryArt> auxiliaries = new ArrayList<>(sidekicks.size() + 1);
            budget.member(0);
            auxiliaries.add(auxiliaryBanks.place(playable, mainLoaded, -1, -1));
            for (int i = 0; i < sidekicks.size(); i++) {
                budget.member(i + 1);
                auxiliaries.add(auxiliaryBanks.place(sidekicks.get(i), loaded.get(i),
                        sharing.dustCharge(i), sharing.tailCharge(i)));
            }
            admitTeamArt(budget, shared, playable, sidekicks, mayShare, levelManager.activeGameModule());

            SpriteArtSet publishedMainArt = mainShiftedBase == null
                    ? mainArt : shiftToBank(mainArt, mainShiftedBase);
            RenderContext mainCharacterContext = createCharacterPaletteContext(
                    playable, publishedMainArt, mainPalette, mainWaterPalette);
            initializeMainPlayable(playable, publishedMainArt, artSource(playable), mainCharacterContext,
                    auxiliaries.getFirst());
            String mainName = resolveMainCharacterCode();
            for (int i = 0; i < sidekicks.size(); i++) {
                initializeSidekick(sidekicks.get(i), sidekickNames.get(i), mainName,
                        sidekickArts.get(i), artSource(sidekicks.get(i)),
                        sidekickBases.get(i),
                        sidekickPalettes.get(i), sidekickWaterPalettes.get(i), mainPalette, mainWaterPalette, mainCharacterContext,
                        auxiliaries.get(i + 1));
            }
        } catch (IOException e) {
            LOGGER.log(SEVERE, "Failed to materialize playable sprite art before publication.", e);
            return;
        }
        uploadTeamPalettes(playable);
    }

    private CrossGameFeatureProvider artSource(AbstractPlayableSprite playable) {
        return CrossGameFeatureInternalAccess.artFor(crossGameFeatures, playable);
    }

    private boolean usesDonation(AbstractPlayableSprite playable) {
        return CrossGameFeatureProvider.isActive()
                && (!playable.characterKey().isBuiltin() && CrossGameFeatureInternalAccess.customTeam() == null
                        || CrossGameFeatureInternalAccess.suppliesCharacter(artSource(playable), playable.characterKey()))
                && !SpriteManagerInternalAccess.usesNativeScriptedArt(spriteManager, playable);
    }

    private Palette loadNativeDonorWater(AbstractPlayableSprite playable, String character) {
        CharacterDefinition definition = activeRegistry().find(playable.characterKey()).orElse(null);
        if (definition != null && !definition.key().isBuiltin() && definition.underwaterPaletteSupplier() != null) {
            try {
                return definition.underwaterPaletteSupplier().load(playable.characterKey().persisted());
            } catch (IOException failure) {
                throw new java.io.UncheckedIOException(failure);
            }
        }
        if (!playable.characterKey().isBuiltin()) return null;
        return usesDonation(playable) ? artSource(playable).loadUnderwaterCharacterPalette(character) : null;
    }

    /** Art precedes InitWater on a fresh load and survives an in-place act change. */
    void bindTeamWater() {
        if (levelManager.gameModule == null || spriteManager == null) return;
        boolean contributed = levelManager.hasContributedZoneRuntime();
        boolean custom = CrossGameFeatureInternalAccess.customTeam() != null;
        int zone = levelManager.getFeatureZoneId();
        int act = levelManager.getFeatureActId();
        var provider = contributed ? levelManager.contributedZoneRuntime.waterProviderOrNull()
                : levelManager.gameModule.getWaterDataProvider();
        // The host decides whether this act has water (including seamless entrances).
        // Only the palette lookup is per character, e.g. the Knuckles colour patch.
        var stage = levelManager.waterSystem.getUnderwaterPalette(zone, act);
        var water = stage == null || stage.length == 0 ? null : stage[0];
        var policy = provider instanceof CharacterWaterPolicy rule ? rule : null;
        // Line zero can already contain Knuckles' reds or a Super cycle. Match
        // against the original Sonic pair for this act, never the leader's colours.
        Palette dry = null;
        Palette wet = null;
        if (water != null && provider != null && CrossGameFeatureInternalAccess.anyDonatedArt()
                && levelManager.game instanceof PlayerSpriteArtProvider art) {
            dry = art.loadCharacterPalette(CharacterKey.SONIC.persisted());
            var rom = levelManager.worldDataSource().rom().orElse(null);
            var stock = policy == null ? provider : policy.stockWaterProvider();
            var rows = stock.getUnderwaterPalette(rom, zone, act, PlayerCharacter.SONIC_ALONE);
            if (rows != null && rows.length > 0) wet = rows[0];
        }
        var replacements = new HashMap<RenderContext, Palette>();
        var main = SpriteManagerInternalAccess.builtInMainBody(spriteManager);
        if (main != null && main.characterKey().isBuiltin()) {
            if (usesDonation(main)) {
                bindBorrowedWater(main, dry, wet, policy, replacements);
            } else if (!contributed && custom && CrossGameFeatureInternalAccess.separateMoveArt(main)) {
                SuperStateInternalAccess.bindTeamWater(main.getSuperStateController(), water);
            }
        }
        for (var body : SpriteManagerInternalAccess.sidekicksInTeamOrder(spriteManager)) {
            if (!body.characterKey().isBuiltin()) continue;
            if (usesDonation(body)) {
                bindBorrowedWater(body, dry, wet, policy, replacements);
                continue;
            }
            // Knuckles as a partner is an engine extension. Use the same character
            // patch as a custom team without changing the leader's stage row.
            if (contributed || (!custom && !CharacterKey.KNUCKLES.equals(body.characterKey()))) continue;
            var renderer = body.getSpriteRenderer();
            var context = renderer == null ? null : renderer.getRenderContext();
            if (context == null) continue;
            var definition = activeRegistry().find(body.characterKey()).orElse(null);
            var rows = stage != null && provider != null && definition != null ? provider.getUnderwaterPalette(
                    levelManager.worldDataSource().rom().orElse(null), zone, act, definition.behavesLike()) : null;
            var row = rows == null || rows.length == 0 || rows[0] == null ? null : rows[0].deepCopy();
            context.setUnderwaterPalette(0, row);
            SuperStateInternalAccess.bindTeamWater(body.getSuperStateController(), row);
        }
    }

    private void bindBorrowedWater(AbstractPlayableSprite body, Palette dry, Palette water,
                                   CharacterWaterPolicy policy, Map<RenderContext, Palette> replacements) {
        var renderer = body.getSpriteRenderer();
        var context = renderer == null ? null : renderer.getRenderContext();
        if (context == null || context.getPalette(0) == null) return;
        var existing = context.getUnderwaterPalette(0);
        if (existing instanceof Palette) {
            if (policy == null) return;
            // A shared donor context must retain the row bound to its first controller.
            var replacement = water == null ? null : replacements.computeIfAbsent(context, ignored ->
                    policy.replaceDonorWater(levelManager.getFeatureZoneId(), levelManager.getFeatureActId(),
                            artSource(body).getDonorGameId(), water));
            // Re-entering ordinary water after a replacement restores the donor's own row.
            context.setUnderwaterPalette(0, replacement != null ? replacement
                    : loadNativeDonorWater(body, body.characterKey().persisted()));
            SuperStateInternalAccess.bindTeamWater(body.getSuperStateController(), replacement);
            return;
        }
        context.setUnderwaterPalette(0, dry == null || water == null ? null
                : new BorrowedCharacterWater(context, dry, water));
    }

    private static boolean sameNativeWater(Palette first, Palette second) {
        // Null denotes host-derived water, a different policy from any native row.
        return first == second || first != null && first.dataEquals(second);
    }

    private PlayerSpriteArtProvider artProviderFor(AbstractPlayableSprite playable,
                                                  PlayerSpriteArtProvider configuredProvider) {
        if (SpriteManagerInternalAccess.usesNativeScriptedArt(spriteManager, playable)
                || (configuredProvider == crossGameFeatures && !usesDonation(playable))) {
            return levelManager.game instanceof PlayerSpriteArtProvider provider ? provider : null;
        }
        return configuredProvider == crossGameFeatures ? artSource(playable) : configuredProvider;
    }

    private boolean hasOnlyBuiltinPlayables() {
        Sprite player = spriteManager.getSprite(resolveMainCharacterCode());
        if (player instanceof AbstractPlayableSprite playable
                && !playable.characterKey().isBuiltin()) {
            return false;
        }
        return SpriteManagerInternalAccess.sidekicksInTeamOrder(spriteManager).stream()
                .allMatch(sidekick -> sidekick.characterKey().isBuiltin());
    }

    /**
     * Retains the built-in team's bank layout and renderer publication order. Load the art
     * first so the entire team can be admitted before the first bank is published.
     */
    private void initializeBuiltinTeamLegacy() {
        CrossGameFeatureProvider crossGame = crossGameFeatures;
        PlayerSpriteArtProvider artProvider;
        Game game = levelManager.game;
        if (CrossGameFeatureProvider.isActive()) {
            artProvider = crossGame;
        } else if (game instanceof PlayerSpriteArtProvider p) {
            artProvider = p;
        } else {
            return;
        }

        Sprite player = spriteManager.getSprite(resolveMainCharacterCode());
        if (!(player instanceof AbstractPlayableSprite playable)) {
            return;
        }
        TeamArtBudget budget = new TeamArtBudget(graphicsManager.getPatternAtlas());
        var shared = new com.openggf.sprites.render.SharedPlayableArt(budget::reserveUncharged);
        AuxiliaryBanks auxiliaryBanks = new AuxiliaryBanks(budget, shared, levelManager.gameModule);
        PlayerSpriteArtProvider mainProvider = artProviderFor(playable, artProvider);
        if (mainProvider == null) return;
        SpriteArtSet stockMainArt = loadBuiltinMainArt(playable, mainProvider);
        SpriteArtSet mainArt = applyPlayableArtOverlay(playable, playable.characterKey().persisted(), stockMainArt);
        Integer mainShiftedBase = null;
        PreparedAuxiliaryArt mainAuxiliary = null;
        LoadedAuxiliaryArt mainLoaded = null;
        if (validArt(mainArt)) {
            if (stockMainArt != null && mainArt.bankSize() > stockMainArt.bankSize()) {
                mainShiftedBase = budget.reserve(mainArt);
            } else {
                budget.includeFixed(mainArt);
            }
            mainLoaded = auxiliaryBanks.loadBuiltin(playable, mainArt);
            mainAuxiliary = auxiliaryBanks.place(playable, mainLoaded, -1, -1);
        }

        List<AbstractPlayableSprite> team = SpriteManagerInternalAccess.sidekicksInTeamOrder(spriteManager);
        boolean[] mayShare = new boolean[team.size()];
        List<PreparedBuiltinSidekick> sidekicks = prepareBuiltinSidekicks(artProvider, budget, shared,
                auxiliaryBanks, mainLoaded, mayShare);
        admitTeamArt(budget, shared, playable, team, mayShare, levelManager.gameModule);

        SpriteArtSet publishedMainArt = mainShiftedBase == null || !validArt(mainArt)
                ? mainArt : shiftToBank(mainArt, mainShiftedBase);
        initializeMainPlayableLegacy(playable, publishedMainArt, artSource(playable), mainAuxiliary);
        Palette mainWaterPalette = loadNativeDonorWater(playable, playable.characterKey().persisted());
        String mainName = resolveMainCharacterCode();
        for (PreparedBuiltinSidekick sidekick : sidekicks) {
            initializeSidekickLegacy(sidekick, mainName, mainProvider, artSource(sidekick.sprite()), mainWaterPalette);
        }
        uploadTeamPalettes(playable);
    }

    private void uploadTeamPalettes(AbstractPlayableSprite main) {
        if (main.characterKey().isBuiltin() && usesDonation(main)) {
            var donor = artSource(main);
            RenderContext context = donor.getDonorRenderContext();
            if (context != null) {
                // Standalone art requests select their requested character. Team
                // initialization owns the completed binding: secondary loads must
                // not leave the main renderer (or its auxiliaries) on that row.
                String character = main.characterKey().persisted();
                Palette palette = donor.loadCharacterPalette(character);
                if (palette != null) context.setPalette(0, palette);
                context.setUnderwaterPalette(0,
                        donor.loadUnderwaterCharacterPalette(character));
            }
        }
        if (runtimeRefresh) bindTeamWater();
        RenderContext.uploadDonorPalettes(graphicsManager);
        LevelLooks.bindWorkshop(levelManager, spriteManager, main, graphicsManager);
    }

    DynamicArtDecisionOwner createAbsentCharacterBankOwner(String character) {
        PlayerSpriteArtProvider artProvider;
        Game game = levelManager.game;
        // The pilot can be absent from both the team and the donor cartridge.
        if (CrossGameFeatureProvider.isActive() && CrossGameFeatureInternalAccess.customTeam() == null
                && CrossGameFeatureInternalAccess.suppliesCharacter(crossGameFeatures, CharacterKey.parsePersisted(character))) {
            artProvider = crossGameFeatures;
        } else if (game instanceof PlayerSpriteArtProvider p) {
            artProvider = p;
        } else {
            return null;
        }
        try {
            SpriteArtSet artSet = artProvider.loadPlayerSpriteArt(character);
            if (!CrossGameFeatureProvider.isActive()) {
                artSet = applyPlayableArtOverlay(character, artSet);
            }
            if (artSet == null || artSet.bankSize() <= 0 || artSet.dplcFrames().isEmpty()) {
                return null;
            }
            return createDynamicArtOwner(character, character, new PlayerSpriteRenderer(artSet));
        } catch (IOException e) {
            LOGGER.log(SEVERE, "Failed to load art bank for absent character: "
                    + character, e);
            return null;
        }
    }

    DynamicArtDecisionOwner playerArtDplcOwner(String character) {
        if (character == null) return null;
        String key = character.toLowerCase(Locale.ROOT);
        if (!playerArtDplcOwners.containsKey(key)) {
            playerArtDplcOwners.put(key, createAbsentCharacterBankOwner(key));
        }
        return playerArtDplcOwners.get(key);
    }

    void registerPlayerArtDplcOwner(String character, DynamicArtDecisionOwner owner) {
        if (character == null) return;
        String key = character.toLowerCase(Locale.ROOT);
        if (owner == null) playerArtDplcOwners.remove(key);
        else playerArtDplcOwners.put(key, owner);
    }

    void clearPlayerArtDplcOwners() {
        playerArtDplcOwners.clear();
    }

    int reserveSidekickPatternBank(int bankSize) {
        if (bankSize < 0) throw new IllegalArgumentException("bank size must be nonnegative");
        int base = LevelManager.SIDEKICK_PATTERN_BASE + sidekickPatternBankCursor;
        int end = checkedBankEnd(sidekickPatternBankCursor, bankSize);
        sidekickPatternBankCursor = end;
        return base;
    }

    static List<Integer> computeSidekickBankOffsets(List<Integer> bankSizes) {
        List<Integer> offsets = new ArrayList<>(bankSizes.size());
        int running = 0;
        for (int size : bankSizes) {
            if (size < 0) throw new IllegalArgumentException("bank size must be nonnegative");
            offsets.add(running);
            running = Math.addExact(running, size);
            if (running > com.openggf.graphics.PatternAtlasRange.SIDEKICK_BANKS.size()) {
                throw new IllegalArgumentException("sidekick pattern banks exceed reserved range");
            }
        }
        return offsets;
    }

    private SpriteArtSet loadBuiltinMainArt(AbstractPlayableSprite playable, PlayerSpriteArtProvider artProvider) {
        try {
            SpriteArtSet art = artProvider.loadPlayerSpriteArt(playable.getCode());
            return art == null ? SpriteArtSet.EMPTY : art;
        } catch (IOException e) {
            LOGGER.log(SEVERE, "Failed to load player sprite art.", e);
            return null;
        }
    }

    private void initializeMainPlayableLegacy(AbstractPlayableSprite playable, SpriteArtSet artSet,
                                              CrossGameFeatureProvider crossGame, PreparedAuxiliaryArt auxiliary) {
        if (artSet == null) return;
        if (!validArt(artSet)) {
            playable.setSpriteRenderer(null);
            return;
        }
        PlayerSpriteRenderer renderer = new PlayerSpriteRenderer(artSet);
        if (usesDonation(playable)) {
            renderer.setRenderContext(crossGame.getDonorRenderContext());
        }
        cachePlayableBank(playable, renderer, com.openggf.sprites.render.PlayerResidentBanks.Role.BODY);
        applyPlayableArt(playable, renderer, artSet);
        initSpindashDust(playable, auxiliary);
        initTailsTails(playable, auxiliary);
        initSuperState(playable);
    }

    private List<PreparedBuiltinSidekick> prepareBuiltinSidekicks(PlayerSpriteArtProvider artProvider,
                                                                 TeamArtBudget budget,
                                                                 com.openggf.sprites.render.SharedPlayableArt shared,
                                                                 AuxiliaryBanks auxiliaryBanks,
                                                                 LoadedAuxiliaryArt mainLoaded, boolean[] mayShare) {
        List<AbstractPlayableSprite> sidekicks = SpriteManagerInternalAccess.sidekicksInTeamOrder(spriteManager);
        List<String> sidekickCharNames = new ArrayList<>(sidekicks.size());
        for (AbstractPlayableSprite sidekick : sidekicks) {
            String name = spriteManager.getSidekickCharacterName(sidekick);
            if (name == null) {
                name = configService.getString(SonicConfiguration.SIDEKICK_CHARACTER_CODE);
            }
            sidekickCharNames.add(name);
        }

        var artCaches = new java.util.IdentityHashMap<PlayerSpriteArtProvider, Map<String, SpriteArtSet>>();
        List<PlayerSpriteArtProvider> sidekickProviders = new ArrayList<>(sidekicks.size());
        List<SpriteArtSet> sidekickSourceArts = new ArrayList<>(sidekicks.size());
        for (int i = 0; i < sidekicks.size(); i++) {
            String sidekickCharName = sidekickCharNames.get(i);
            AbstractPlayableSprite sidekickSprite = sidekicks.get(i);
            PlayerSpriteArtProvider provider = artProviderFor(sidekickSprite, artProvider);
            sidekickProviders.add(provider);
            Map<String, SpriteArtSet> artCache = artCaches.computeIfAbsent(provider, ignored -> new HashMap<>());
            SpriteArtSet sourceArt = artCache.computeIfAbsent(
                    sidekickCharName.toLowerCase(Locale.ROOT),
                    key -> {
                        try {
                            SpriteArtSet loaded = provider == null ? null : provider.loadPlayerSpriteArt(key);
                            return applyPlayableArtOverlay(sidekickSprite, key, loaded);
                        } catch (IOException e) {
                            LOGGER.log(SEVERE, "Failed to load art for sidekick character: " + key, e);
                            return null;
                        }
                    });
            sidekickSourceArts.add(validArt(sourceArt) ? sourceArt : null);
        }

        for (int i = 0; i < sidekicks.size(); i++) {
            mayShare[i] = sidekickSourceArts.get(i) != null && followerMayShareArt(i, sidekicks.get(i));
        }
        var bodies = bodySharing(sidekickSourceArts, mayShare);
        List<LoadedAuxiliaryArt> loaded = new ArrayList<>(sidekicks.size());
        for (int i = 0; i < sidekicks.size(); i++) {
            SpriteArtSet sourceArt = sidekickSourceArts.get(i);
            loaded.add(sourceArt == null ? null : auxiliaryBanks.loadBuiltin(sidekicks.get(i), sourceArt));
        }
        AuxiliarySharing sharing = auxiliarySharing(mainLoaded, loaded, sidekicks, mayShare);

        List<PreparedBuiltinSidekick> prepared = new ArrayList<>(sidekicks.size());
        for (int i = 0; i < sidekicks.size(); i++) {
            AbstractPlayableSprite sidekick = sidekicks.get(i);
            String sidekickCharName = sidekickCharNames.get(i);
            SpriteArtSet sourceArt = sidekickSourceArts.get(i);
            if (sourceArt == null) {
                LOGGER.warning("Skipping art init for sidekick " + i
                        + " (" + sidekickCharName + "): art unavailable or empty.");
                continue;
            }
            budget.member(i + 1);
            if (bodies.shares()[i]) {
                shared.place(sourceArt);
                budget.charge(bodies.charges()[i]);
            }
            Integer shiftedBase = bodies.shares()[i] ? null : budget.reserve(sourceArt);
            prepared.add(new PreparedBuiltinSidekick(sidekick, sidekickCharName, sidekickProviders.get(i),
                    sourceArt, shiftedBase, auxiliaryBanks.place(sidekick, loaded.get(i),
                            sharing.dustCharge(i), sharing.tailCharge(i))));
        }
        return prepared;
    }

    private void initializeSidekickLegacy(PreparedBuiltinSidekick prepared, String mainCharName,
                                           PlayerSpriteArtProvider mainArtProvider,
                                           CrossGameFeatureProvider crossGame, Palette mainWaterPalette) {
        AbstractPlayableSprite sidekick = prepared.sprite();
        String sidekickCharName = prepared.character();
        SpriteArtSet sidekickArt = prepared.shiftedBase() == null
                ? prepared.art() : shiftToBank(prepared.art(), prepared.shiftedBase());
        PlayerSpriteRenderer sidekickRenderer = prepared.shiftedBase() == null
                ? sharedFollowerArt.renderer(sidekickArt, graphicsManager)
                : new PlayerSpriteRenderer(sidekickArt);
        Palette sidekickWaterPalette = loadNativeDonorWater(sidekick, sidekickCharName);
        RenderContext sidekickPaletteCtx = createSidekickPaletteContextLegacy(
                prepared.provider(), mainArtProvider, sidekickCharName, mainCharName,
                usesDonation(sidekick) ? mainWaterPalette : null, sidekickWaterPalette);
        if (sidekickPaletteCtx != null) {
            sidekickRenderer.setRenderContext(sidekickPaletteCtx);
        } else if (usesDonation(sidekick)) {
            sidekickRenderer.setRenderContext(crossGame.getDonorRenderContext());
        }
        cachePlayableBank(sidekick, sidekickRenderer, com.openggf.sprites.render.PlayerResidentBanks.Role.BODY);
        applyPlayableArt(sidekick, sidekickRenderer, sidekickArt);
        initSpindashDust(sidekick, prepared.auxiliary());
        initTailsTails(sidekick, prepared.auxiliary());
        if (sidekickPaletteCtx != null) {
            propagateSidekickPaletteContext(sidekick, sidekickPaletteCtx);
        }
        initSuperState(sidekick);
        bindSuperPaletteContext(sidekick, sidekickPaletteCtx);
    }

    private RenderContext createSidekickPaletteContextLegacy(
            PlayerSpriteArtProvider artProvider, PlayerSpriteArtProvider mainArtProvider,
            String sidekickCharName, String mainCharName,
            Palette mainWaterPalette, Palette sidekickWaterPalette) {
        boolean custom = CrossGameFeatureInternalAccess.customTeam() != null;
        if (!custom && artProvider == mainArtProvider && sidekickCharName.equalsIgnoreCase(mainCharName)
                && sameNativeWater(mainWaterPalette, sidekickWaterPalette)) {
            return null;
        }
        Palette sidekickPalette = artProvider.loadCharacterPalette(sidekickCharName);
        if (sidekickPalette == null) return null;
        Palette mainPalette = custom || mainArtProvider == null ? null : mainArtProvider.loadCharacterPalette(mainCharName);
        return createSidekickPaletteContext(sidekickCharName, mainCharName, sidekickPalette, mainPalette,
                mainWaterPalette, sidekickWaterPalette, null, 0);
    }

    private void initializeMainPlayable(AbstractPlayableSprite playable, SpriteArtSet artSet,
                                        CrossGameFeatureProvider crossGame,
                                        RenderContext characterContext,
                                        PreparedAuxiliaryArt auxiliary) throws IOException {
            PlayerSpriteRenderer renderer = new PlayerSpriteRenderer(artSet, graphicsManager);
            if (characterContext != null) {
                renderer.setRenderContext(characterContext);
            } else if (usesDonation(playable)) {
                renderer.setRenderContext(crossGame.getDonorRenderContext());
            }
            cachePlayableBank(playable, renderer, com.openggf.sprites.render.PlayerResidentBanks.Role.BODY);
            applyPlayableArt(playable, renderer, artSet);
            initSpindashDust(playable, auxiliary);
            initTailsTails(playable, auxiliary);
            initSuperState(playable);
    }

    private void initializeSidekick(AbstractPlayableSprite sidekick,
                                   String sidekickCharName,
                                   String mainCharName,
                                   SpriteArtSet sourceArt,
                                   CrossGameFeatureProvider crossGame,
                                   Integer shiftedBase,
                                   Palette sidekickPalette, Palette sidekickWaterPalette, Palette mainPalette, Palette mainWaterPalette,
                                   RenderContext mainCharacterContext,
                                   PreparedAuxiliaryArt auxiliary) throws IOException {
            // A null base marks a follower after the first sidekick: it draws shared art.
            SpriteArtSet sidekickArt = shiftedBase == null ? sourceArt : shiftToBank(sourceArt, shiftedBase);
            PlayerSpriteRenderer sidekickRenderer = shiftedBase == null
                    ? sharedFollowerArt.renderer(sidekickArt, graphicsManager)
                    : new PlayerSpriteRenderer(sidekickArt, graphicsManager);
            RenderContext sidekickPaletteCtx = createSidekickPaletteContext(
                    sidekickCharName, mainCharName, sidekickPalette, mainPalette,
                    !sidekick.characterKey().isBuiltin() || usesDonation(sidekick) ? mainWaterPalette : null,
                    sidekickWaterPalette, mainCharacterContext, sourceArt.paletteIndex());
            if (sidekickPaletteCtx != null) {
                sidekickRenderer.setRenderContext(sidekickPaletteCtx);
            } else if (usesDonation(sidekick)) {
                sidekickRenderer.setRenderContext(crossGame.getDonorRenderContext());
            }
            cachePlayableBank(sidekick, sidekickRenderer, com.openggf.sprites.render.PlayerResidentBanks.Role.BODY);
            applyPlayableArt(sidekick, sidekickRenderer, sidekickArt);
            initSpindashDust(sidekick, auxiliary);
            initTailsTails(sidekick, auxiliary);
            if (sidekickPaletteCtx != null) {
                propagateSidekickPaletteContext(sidekick, sidekickPaletteCtx);
            }
            initSuperState(sidekick);
            bindSuperPaletteContext(sidekick, sidekickPaletteCtx);
    }

    /**
     * A sidekick's Super palette cycle writes the context its body renders through; line 0 stays
     * the main character's. A null context shares the main palette on ordinary teams.
     */
    private static void bindSuperPaletteContext(AbstractPlayableSprite sidekick, RenderContext ctx) {
        SuperStateInternalAccess.bindOwnPaletteContext(
                sidekick.getSuperStateController(), ctx);
    }

    static SpriteArtSet shiftToBank(SpriteArtSet sourceArt, int shiftedBase) {
        return new SpriteArtSet(
                    sourceArt.artTiles(),
                    sourceArt.mappingFrames(),
                    sourceArt.dplcFrames(),
                    sourceArt.paletteIndex(),
                    shiftedBase,
                    sourceArt.frameDelay(),
                    sourceArt.bankSize(),
                    sourceArt.animationProfile(),
                    sourceArt.animationSet());
    }

    private void cachePlayableBank(AbstractPlayableSprite player, PlayerSpriteRenderer renderer,
                                   com.openggf.sprites.render.PlayerResidentBanks.Role role) {
        if (claimedBank(player, role)) {
            com.openggf.sprites.render.PlayerResidentBanks.claim(renderer);
        }
        renderer.ensureCached(graphicsManager);
    }

    private void applyPlayableArt(AbstractPlayableSprite playable,
                                  PlayerSpriteRenderer renderer,
                                  SpriteArtSet artSet) {
        SpriteManagerInternalAccess.forgetNativePlayerArt(spriteManager, playable);
        if (!LevelCreations.looks(levelManager.getCurrentLevel()).entries().isEmpty()
                && playable.characterKey().isBuiltin() && !usesDonation(playable))
            LevelLooks.bind(levelManager.getCurrentLevel(), playable, playable.characterKey().persisted(),
                    artSet.paletteIndex(), renderer, graphicsManager);
        playable.setSpriteRenderer(renderer);
        // Mod playables can reach art init before an animation manager exists.
        if (playable.getAnimationManager() != null) {
            playable.getAnimationManager().setDynamicArtDecisionOwner(
                    // Distinct runtime slots can share a ROM art owner.
                    createDynamicArtOwner(playable.getCode(), playable.characterKey().persisted(), renderer));
        }
        playable.setMappingFrame(0);
        playable.setAnimationFrameCount(artSet.mappingFrames().size());
        playable.setAnimationProfile(artSet.animationProfile());
        playable.setAnimationSet(artSet.animationSet());
        playable.setAnimationId(0);
        playable.setAnimationFrameIndex(0);
        playable.setAnimationTick(0);
    }

    private RenderContext createSidekickPaletteContext(
            String sidekickCharName, String mainCharName,
            Palette sidekickPalette, Palette mainPalette,
            Palette mainWaterPalette, Palette sidekickWaterPalette,
            RenderContext mainCharacterContext, int paletteIndex) {
        if (sidekickPalette == null) return null;
        // Identical colours can diverge when only one slot borrows a powered form.
        if (CrossGameFeatureInternalAccess.customTeam() == null && sameNativeWater(mainWaterPalette, sidekickWaterPalette)
                && (sidekickCharName.equalsIgnoreCase(mainCharName)
                    || mainPalette != null && sidekickPalette.dataEquals(mainPalette))) {
            if (mainCharacterContext == null) return null;
            Palette populated = mainCharacterContext.getPalette(paletteIndex);
            if (populated != null && populated.dataEquals(sidekickPalette)) return mainCharacterContext;
        }
        GameModule activeModule = levelManager.gameModule;
        if (activeModule == null && GameServices.hasRuntime()) {
            activeModule = GameServices.module();
        }
        GameId gameId = activeModule != null ? activeModule.getGameId() : null;
        RenderContext ctx = RenderContext.createSidekickContext(gameId);
        ctx.setPalette(paletteIndex, sidekickPalette);
        ctx.setUnderwaterPalette(paletteIndex, sidekickWaterPalette);
        return ctx;
    }

    private SpriteArtSet loadPlayableArt(AbstractPlayableSprite playable,
                                         PlayerSpriteArtProvider fallback) throws IOException {
        SpriteArtSet raw = loadRawPlayableArt(playable, fallback);
        return applyPlayableArtOverlay(playable, playable.characterKey().persisted(), raw);
    }

    private SpriteArtSet loadRawPlayableArt(AbstractPlayableSprite playable,
                                            PlayerSpriteArtProvider fallback) throws IOException {
        CharacterDefinition definition = activeRegistry().find(playable.characterKey()).orElse(null);
        if (definition != null && !definition.key().isBuiltin()) {
            var art = definition.artSupplier().load(playable.characterKey().persisted());
            if (com.openggf.level.objects.PlayableSheetAnimationBinding.requiresBinding(art)) {
                var host = levelManager.activeGameModule();
                if (host != null && host.getDonorCapabilities() == null) return art;
                if (host == null || host.getDonorCapabilities() == null
                        || !(levelManager.game instanceof PlayerSpriteArtProvider hostProvider))
                    throw new IOException("Host cannot bind canonical playable animations");
                String archetype = switch (definition.behavesLike()) {
                    case TAILS_ALONE -> "tails"; case KNUCKLES -> "knuckles"; default -> "sonic";
                };
                // Creator routes can opt into a movement archetype absent from the
                // host roster (for example cross-game flight). Bind their own art
                // to the host's default motion vocabulary, without requiring donor art.
                if (!host.getDonorCapabilities().getPlayableCharacters().contains(definition.behavesLike())) {
                    archetype = "sonic";
                }
                var nativeArt = hostProvider.loadPlayerSpriteArt(archetype);
                if (nativeArt == null || !(nativeArt.animationProfile() instanceof com.openggf.sprites.animation.ScriptedVelocityAnimationProfile profile))
                    throw new IOException("Host cannot bind canonical playable animations");
                art = com.openggf.level.objects.PlayableSheetAnimationBinding.bind(art, host.getDonorCapabilities().forPlayableCharacter(
                        archetype.equals("tails") ? com.openggf.game.PlayerCharacter.TAILS_ALONE
                                : com.openggf.game.PlayerCharacter.SONIC_ALONE), nativeArt);
            }
            if (definition.superFormSupplier() != null) {
                var host = levelManager.activeGameModule();
                var forms = definition.superFormSupplier().load(playable.characterKey().persisted()).games().get(host.getGameId());
                if (forms != null && forms.values().stream().anyMatch(form -> form.poweredArt() != null)) {
                    var archetype = definition.behavesLike() == com.openggf.game.PlayerCharacter.TAILS_ALONE
                            && host.getDonorCapabilities().getPlayableCharacters().contains(definition.behavesLike())
                            ? com.openggf.game.PlayerCharacter.TAILS_ALONE : com.openggf.game.PlayerCharacter.SONIC_ALONE;
                    var source = levelManager.game instanceof com.openggf.game.internal.PoweredAnimationProvider provider
                            ? provider.loadPoweredAnimations(archetype) : null;
                    var combined = com.openggf.level.objects.PoweredPlayableArtBinding.combine(art, forms, source,
                            host.getDonorCapabilities().forPlayableCharacter(archetype));
                    poweredArt.put(playable, combined);
                    art = combined.normal();
                } else poweredArt.remove(playable);
            }
            return art;
        }
        var provider = artProviderFor(playable, fallback);
        // A sidekick's sprite code is its runtime slot ID (tails_p2), which names no art bank.
        return provider == null ? null : provider.loadPlayerSpriteArt(playable.characterKey().persisted());
    }

    private Palette loadCharacterPalette(AbstractPlayableSprite playable, String code,
                                         PlayerSpriteArtProvider fallback) throws IOException {
        CharacterDefinition definition = activeRegistry().find(playable.characterKey()).orElse(null);
        if (definition != null && !definition.key().isBuiltin() && definition.paletteSupplier() != null) {
            return definition.paletteSupplier().load(playable.characterKey().persisted());
        }
        var provider = artProviderFor(playable, fallback);
        return provider == null ? null : provider.loadCharacterPalette(code);
    }

    private RenderContext createCharacterPaletteContext(AbstractPlayableSprite playable,
                                                         SpriteArtSet artSet,
                                                         Palette palette, Palette underwaterPalette) {
        if (playable.characterKey().isBuiltin()) return null;
        if (palette == null) {
            var definition = activeRegistry().find(playable.characterKey()).orElse(null);
            if (definition == null || definition.superFormSupplier() == null) return null;
            palette = levelManager.getCurrentLevel().getPalette(artSet.paletteIndex());
        }
        GameModule module = levelManager.activeGameModule();
        RenderContext context = RenderContext.createSidekickContext(
                module == null ? null : module.getGameId());
        context.setPalette(artSet.paletteIndex(), palette);
        context.setUnderwaterPalette(artSet.paletteIndex(), underwaterPalette);
        return context;
    }

    private com.openggf.game.PlayableCharacterRegistry activeRegistry() {
        return levelManager.playableCharacterRegistry();
    }

    private com.openggf.game.PlayableArtOverlay activePlayableArtOverlay() {
        GameModule module = levelManager.activeGameModule();
        return module == null ? null : module.getGameService(com.openggf.game.PlayableArtOverlay.class);
    }

    private SpriteArtSet applyPlayableArtOverlay(AbstractPlayableSprite playable,
                                                 String characterCode,
                                                 SpriteArtSet stockArt) {
        if (stockArt == null || !validArt(stockArt) || playable == null
                || !playable.characterKey().isBuiltin() || usesDonation(playable)) {
            return stockArt;
        }
        return applyPlayableArtOverlay(characterCode, stockArt);
    }

    private SpriteArtSet applyPlayableArtOverlay(String characterCode, SpriteArtSet stockArt) {
        if (stockArt == null || !validArt(stockArt) || characterCode == null) {
            return stockArt;
        }
        com.openggf.game.PlayableArtOverlay overlay = activePlayableArtOverlay();
        var looks = LevelCreations.looks(levelManager.getCurrentLevel());
        if (!looks.entries().isEmpty()) {
            String key = characterCode.toLowerCase(Locale.ROOT);
            var project = com.openggf.game.LookArt.overlay(key, stockArt, looks.find("playable:" + key));
            // Existing mod precedence stays intact. Explicit mod overrides win per frame.
            overlay = com.openggf.game.LookArt.stack(project, overlay);
        }
        if (overlay == null || !overlay.hasOverridesFor(characterCode)) {
            return stockArt;
        }
        try {
            return overlay.apply(characterCode, stockArt);
        } catch (IllegalArgumentException invalid) {
            LOGGER.warning("Skipping playable skin overlay for " + characterCode + ": " + invalid.getMessage());
            return stockArt;
        }
    }

    private static boolean validArt(SpriteArtSet art) {
        return art != null && art.bankSize() > 0 && !art.mappingFrames().isEmpty()
                && !art.dplcFrames().isEmpty()
                && art.paletteIndex() >= 0 && art.paletteIndex() < 4;
    }

    private static void propagateSidekickPaletteContext(AbstractPlayableSprite sidekick, RenderContext ctx) {
        // A mod character's context holds its own sheet palette, but its dust is the
        // host's Sonic dust (loadSpindashDustArt), drawn in host palette indices: on
        // the mod palette its white came out near black. It keeps the context it was
        // given (host or donor), as a mod main character's dust does.
        if (sidekick.characterKey().isBuiltin()
                && (CrossGameFeatureInternalAccess.customTeam() == null
                        || CrossGameFeatureInternalAccess.chargeFor(GameServices.crossGameFeatures(), sidekick)
                                == sidekick.currentCrossGameFeatures())
                && sidekick.getSpindashDustController() != null
                && sidekick.getSpindashDustController().getRenderer() != null) {
            sidekick.getSpindashDustController().getRenderer().setRenderContext(ctx);
        }
        if (sidekick.getTailsTailsController() != null
                && sidekick.getTailsTailsController().getRenderer() != null) {
            sidekick.getTailsTailsController().getRenderer().setRenderContext(ctx);
        }
    }

    private boolean requiresDonorTailBank(AbstractPlayableSprite playable, boolean separateTailArt) {
        return usesDonation(playable) && !separateTailArt;
    }

    private int sharedTailSourceBase(AbstractPlayableSprite playable, SpriteArtSet artSet, GameModule host) {
        // Native S2 Obj05 uses its fixed tail address. A donor has no claim on the
        // host's native VRAM layout (S1/S3K return -1 here); retain the source base
        // only until both initialization paths reserve an independent virtual bank.
        return usesDonation(playable)
                ? artSet.basePatternIndex() : host.getTailsTailVramBase();
    }

    private CrossGameFeatureProvider dustSource(AbstractPlayableSprite playable) {
        if (SpriteManagerInternalAccess.usesNativeScriptedArt(spriteManager, playable)) return null;
        if (CrossGameFeatureInternalAccess.customTeam() == null) return usesDonation(playable) ? artSource(playable) : null;
        return CrossGameFeatureInternalAccess.chargeFor(crossGameFeatures, playable);
    }

    private SpriteArtSet loadSpindashDustArt(AbstractPlayableSprite playable) throws IOException {
        SpindashDustArtProvider dust = dustSource(playable);
        if (dust == null && levelManager.game instanceof SpindashDustArtProvider nativeDust) dust = nativeDust;
        String character = playable.characterKey().isBuiltin() ? playable.characterKey().persisted() : "sonic";
        return dust == null ? null : dust.loadSpindashDustArt(character);
    }

    private void initSpindashDust(AbstractPlayableSprite playable,
                                  PreparedAuxiliaryArt auxiliary) {
            SpriteArtSet dustArt = auxiliary.dustArt();
            if (!validArt(dustArt)) {
                playable.setSpindashDustController(null);
                return;
            }
            if (auxiliary.dustShiftedBase() != null)
                dustArt = shiftToBank(dustArt, auxiliary.dustShiftedBase());
            PlayerSpriteRenderer dustRenderer = auxiliary.dustShared()
                    ? sharedFollowerArt.renderer(dustArt, graphicsManager)
                    : new PlayerSpriteRenderer(dustArt, graphicsManager);
            var source = dustSource(playable);
            if (source != null) dustRenderer.setRenderContext(source.getDonorRenderContext());
            cachePlayableBank(playable, dustRenderer, com.openggf.sprites.render.PlayerResidentBanks.Role.ATTACHED_EFFECT);
            playable.setSpindashDustController(new SpindashDustController(
                    playable, dustRenderer, fixedDustSlotFor(playable)));
    }

    private int fixedDustSlotFor(AbstractPlayableSprite playable) {
        if (playable == null) {
            return -1;
        }
        PowerUpRules rules = powerUpRulesFor(levelManager.activeGameModule());
        if (rules == null || !rules.waterSplashUsesFixedDustObject()) {
            return -1;
        }
        // Obj08_Init (docs/s2disasm/s2.asm:42725-42737) selects the parent by
        // fixed-slot identity, independent of CPU control.
        var roster = NativeCompetitionRoster.from(levelManager.getWorldSession());
        if (roster != null) {
            int slot = roster.slotOf(playable);
            return slot < 0 ? -1 : rules.fixedDustSlotIndex(slot == 1);
        }
        var coop = com.openggf.game.coop.CoopRoster.from(levelManager.getWorldSession());
        if (coop != null) {
            int seat = coop.slotOf(playable);
            return seat == 0 || seat == 1 ? rules.fixedDustSlotIndex(seat == 1) : -1;
        }
        if (!playable.isCpuControlled()) {
            return rules.fixedDustSlotIndex(false);
        }
        List<AbstractPlayableSprite> sidekicks = spriteManager != null ? spriteManager.getSidekicks() : List.of();
        return !sidekicks.isEmpty() && sidekicks.get(0) == playable
                ? rules.fixedDustSlotIndex(true)
                : -1;
    }

    private PreparedTailArt loadTailsTailArt(AbstractPlayableSprite playable,
                                             SpriteArtSet artSet, GameModule gameModule) throws IOException {
        if (!(playable instanceof Tails)) {
            return null;
        }
        CrossGameFeatureProvider crossGame = artSource(playable);
        if (gameModule == null) return null;
        boolean isS3k = usesDonation(playable)
                ? crossGame.hasSeparateTailsTailArt()
                : gameModule.hasSeparateTailsTailArt();
        SpriteArtSet tailsArt;
        if (isS3k) {
            if (usesDonation(playable)) {
                tailsArt = crossGame.loadTailsTailArt();
            } else {
                tailsArt = gameModule.loadTailsTailArt();
            }
            if (tailsArt == null || tailsArt.isEmpty()) {
                return null;
            }
        } else {
            tailsArt = new SpriteArtSet(
                    artSet.artTiles(),
                    artSet.mappingFrames(),
                    artSet.dplcFrames(),
                    artSet.paletteIndex(),
                    sharedTailSourceBase(playable, artSet, gameModule),
                    artSet.frameDelay(),
                    artSet.bankSize(),
                    null,
                    null
            );
        }
        return new PreparedTailArt(tailsArt, isS3k);
    }

    private void initTailsTails(AbstractPlayableSprite playable,
                                PreparedAuxiliaryArt auxiliary) {
        PreparedTailArt prepared = auxiliary.tailArt();
        if (prepared == null || !validArt(prepared.art())) {
            playable.setTailsTailsController(null);
            return;
        }
        SpriteArtSet tailsArt = prepared.art();
        if (auxiliary.tailShiftedBase() != null)
            tailsArt = shiftToBank(tailsArt, auxiliary.tailShiftedBase());
        PlayerSpriteRenderer tailsRenderer = auxiliary.tailShared()
                ? sharedFollowerArt.renderer(tailsArt, graphicsManager)
                : new PlayerSpriteRenderer(tailsArt, graphicsManager);
        if (usesDonation(playable)) {
            tailsRenderer.setRenderContext(artSource(playable).getDonorRenderContext());
        }
        cachePlayableBank(playable, tailsRenderer, com.openggf.sprites.render.PlayerResidentBanks.Role.APPENDAGE);
        playable.setTailsTailsController(new TailsTailsController(
                playable, tailsRenderer, prepared.separate(),
                // Separate tail art loads when drawn. Sonic 2's transfer queue only serves its own
                // Obj05, so claiming a bank there would leave borrowed tails blank.
                prepared.separate() ? null
                        : createDynamicArtOwner(playable.getCode(), "tails-tails", tailsRenderer)));
    }

    private DynamicArtDecisionOwner createDynamicArtOwner(
            String slot,
            String owner,
            PlayerSpriteRenderer renderer) {
        GameModule module = levelManager.gameModule;
        DynamicArtLifecycleService lifecycle =
                GameServices.dynamicArtLifecycleOrNull();
        if (module == null || lifecycle == null || owner == null
                || module.getPolicies() == null) {
            return null;
        }
        String normalizedOwner = owner.toLowerCase(java.util.Locale.ROOT);
        var plan = module.getGameService(com.openggf.game.resources.PlayerArtTransferPlan.class);
        boolean supportedOwner = plan != null && plan.bank(normalizedOwner) != null;
        if (!supportedOwner || !module.getPolicies().rules().dynamicArtDmaService()
                .supportsPlayerDynamicArtAudit()) {
            return null;
        }
        boolean queued = module.getPolicies().rules().dynamicArtDmaService()
                == DynamicArtDmaServiceModel.SONIC_2_PROCESS_DMA_QUEUE;
        return new DynamicArtDecisionOwner(lifecycle, normalizedOwner, renderer, queued ? slot : null);
    }

    private static int checkedBankEnd(int cursor, int bankSize) {
        if (bankSize < 0) throw new IllegalArgumentException("bank size must be nonnegative");
        int end = Math.addExact(cursor, bankSize);
        if (end > com.openggf.graphics.PatternAtlasRange.SIDEKICK_BANKS.size())
            throw new IllegalArgumentException("sidekick pattern banks exceed reserved range");
        return end;
    }

    /**
     * Refuses the team before any renderer claims a bank when its pattern IDs, atlas slots
     * or the shield owner banks of the active shield sources could run out. On admission the
     * team's shared follower art replaces the previous team's.
     */
    private void admitTeamArt(TeamArtBudget budget, com.openggf.sprites.render.SharedPlayableArt shared,
                              AbstractPlayableSprite main, List<AbstractPlayableSprite> sidekicks,
                              boolean[] mayShare, GameModule module) {
        List<com.openggf.sprites.render.ShieldOwnerBankSource> shieldSources = new ArrayList<>(2);
        if (module != null && ObjectArtOverlayProvider.owner(module.getObjectArtProvider())
                instanceof com.openggf.sprites.render.ShieldOwnerBankSource source) {
            shieldSources.add(source);
        }
        var shield = CrossGameFeatureInternalAccess.instaShieldSource(crossGameFeatures);
        com.openggf.sprites.render.ShieldOwnerBankSource donorBanks = shield == null
                ? null : com.openggf.game.CrossGameShieldArt.ownerBanks(shield);
        if (donorBanks != null && CrossGameFeatureProvider.isActive()) {
            shieldSources.add(donorBanks);
        }
        // Sidekicks never hold shields; a CPU sidekick only shows the insta-shield, gated by
        // the same secondary ability PlayableSpriteMovement.tryShieldAbility checks.
        // privateInstaThrough[k] / shareableInstaThrough[k]: insta-shield users among the first
        // k sidekicks that always keep an owner bank / that may share the insta-shield's tiles.
        int[] privateInstaThrough = new int[sidekicks.size() + 1];
        int[] shareableInstaThrough = new int[sidekicks.size() + 1];
        java.util.Set<AbstractPlayableSprite> shareableInsta =
                java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
        for (int k = 1; k < privateInstaThrough.length; k++) {
            boolean insta = usesInstaShield(sidekicks.get(k - 1));
            boolean shareable = insta && mayShare[k - 1];
            privateInstaThrough[k] = privateInstaThrough[k - 1] + (insta && !shareable ? 1 : 0);
            shareableInstaThrough[k] = shareableInstaThrough[k - 1] + (shareable ? 1 : 0);
            if (shareable) shareableInsta.add(sidekicks.get(k - 1));
        }
        boolean humanMain = !main.isCpuControlled();
        boolean mainInsta = usesInstaShield(main);
        // Heroes mode moves the shield and the human role between members, so a switchable team
        // is counted by each source's worst case for that many members.
        boolean switchable = com.openggf.sprites.managers.SpriteManagerInternalAccess.teamSwitchEnabled(spriteManager);
        budget.admit(levelManager.getCurrentLevel(), sidekicks.size(), leading -> {
            int banks = 0;
            for (var source : shieldSources) {
                // A switchable team shares no follower art (followerMayShareArt), so every
                // insta-shield sidekick is private and shareableInstaThrough stays zero.
                banks = Math.max(banks, switchable
                        ? source.switchableTeamOwnerBanksRequired(1 + leading, privateInstaThrough[leading],
                                humanMain, mainInsta)
                        : source.shieldOwnerBanksRequired(privateInstaThrough[leading],
                                shareableInstaThrough[leading], humanMain, mainInsta));
            }
            return banks;
        });
        // Owner banks are keyed by sprite identity and outlive the team: the donor's pool is
        // reset only when donation is re-initialized, and a rebuilt team (new session, reduced
        // team) can reuse a provider without an object-art reload. Admission counted only this
        // team, so release earlier owners and record which of this team's share tiles; current
        // owners rebind on their next shield frame.
        for (var source : shieldSources) source.admitShieldOwners(shareableInsta);
        if (donorBanks != null && !shieldSources.contains(donorBanks)) donorBanks.admitShieldOwners(java.util.Set.of());
        RenderContext.clearSidekickContexts();
        sidekickPatternBankCursor = budget.reserved();
        // Every shared tile was placed before admission; drawing reserves nothing. A powered form
        // whose tiles are not resident takes a private bank past the team, as before sharing.
        shared.seal();
        sharedFollowerArt = shared;
    }

    /**
     * The main character and the first sidekick keep their private, ROM-faithful DPLC banks.
     * Later followers may draw shared art unless a native owner models one of their banks
     * itself; they do so per art set only when it is cheaper ({@link #sharing}).
     */
    private boolean followerMayShareArt(int sidekickIndex, AbstractPlayableSprite sidekick) {
        if (sidekickIndex < 1) return false;
        // Heroes mode hands the leader role to any member, so no member is a later follower for
        // the whole level: every member keeps private banks (and its shield owner banks are
        // counted by switchableTeamOwnerBanksRequired).
        if (SpriteManagerInternalAccess.teamSwitchEnabled(spriteManager)) return false;
        for (var role : com.openggf.sprites.render.PlayerResidentBanks.Role.values()) {
            if (claimedBank(sidekick, role)) return false;
        }
        return true;
    }

    private static boolean claimedBank(AbstractPlayableSprite player,
                                       com.openggf.sprites.render.PlayerResidentBanks.Role role) {
        return GameServices.runtimeArtCoordinatorOrNull()
                instanceof com.openggf.sprites.render.PlayerResidentBanks.Authority owner
                && owner.getClass().getClassLoader() == com.openggf.sprites.render.PlayerResidentBanks.class.getClassLoader()
                && owner.ownsBank(player, role);
    }

    /**
     * Which sidekicks draw {@code arts} from shared tiles and what each is charged
     * ({@link com.openggf.sprites.render.SharedPlayableArt#plan}): those that may share, per
     * distinct tile set, only when the shared tiles cost fewer pattern IDs than those
     * sidekicks' private banks ({@code privateCost}) would, so a team never needs more than it
     * did with private banks alone.
     */
    private static com.openggf.sprites.render.SharedPlayableArt.SharingPlan sharing(
            List<SpriteArtSet> arts, int[] privateCost, boolean[] mayShare) {
        List<SpriteArtSet> candidates = new ArrayList<>(arts.size());
        for (int i = 0; i < arts.size(); i++) {
            SpriteArtSet art = arts.get(i);
            candidates.add(mayShare[i] && validArt(art) ? art : null);
        }
        return com.openggf.sprites.render.SharedPlayableArt.plan(candidates, privateCost);
    }

    /** Every sidekick body with private art reserves its own bank. */
    private static com.openggf.sprites.render.SharedPlayableArt.SharingPlan bodySharing(
            List<SpriteArtSet> arts, boolean[] mayShare) {
        int[] privateCost = new int[arts.size()];
        for (int i = 0; i < privateCost.length; i++) {
            privateCost[i] = validArt(arts.get(i)) ? Math.max(0, arts.get(i).bankSize()) : 0;
        }
        return sharing(arts, privateCost, mayShare);
    }

    /**
     * Dust and tail sharing, costed as {@link AuxiliaryBanks#place} would place them all
     * privately: the first member in team order with that art, the main character included,
     * takes the fixed native bank, which costs no sidekick IDs (for a tail, unless it needs a
     * donor tail bank); every later one reserves its own.
     */
    private AuxiliarySharing auxiliarySharing(LoadedAuxiliaryArt main, List<LoadedAuxiliaryArt> loaded,
                                              List<AbstractPlayableSprite> sidekicks, boolean[] mayShare) {
        List<SpriteArtSet> dust = new ArrayList<>(loaded.size());
        List<SpriteArtSet> tails = new ArrayList<>(loaded.size());
        int[] dustCost = new int[loaded.size()];
        int[] tailCost = new int[loaded.size()];
        boolean dustTaken = main != null && validArt(main.dust());
        boolean tailTaken = main != null && main.tail() != null && validArt(main.tail().art());
        for (int i = 0; i < loaded.size(); i++) {
            LoadedAuxiliaryArt art = loaded.get(i);
            SpriteArtSet dustArt = art == null ? null : art.dust();
            PreparedTailArt tail = art == null ? null : art.tail();
            SpriteArtSet tailArt = tail == null ? null : tail.art();
            dust.add(dustArt);
            tails.add(tailArt);
            if (validArt(dustArt)) {
                dustCost[i] = dustTaken ? Math.max(0, dustArt.bankSize()) : 0;
                dustTaken = true;
            }
            if (validArt(tailArt)) {
                tailCost[i] = tailTaken || requiresDonorTailBank(sidekicks.get(i), tail.separate())
                        ? Math.max(0, tailArt.bankSize()) : 0;
                tailTaken = true;
            }
        }
        return new AuxiliarySharing(sharing(dust, dustCost, mayShare), sharing(tails, tailCost, mayShare));
    }

    /** Per sidekick: the pattern IDs its shared dust or tail is charged, or -1 for a private bank. */
    private record AuxiliarySharing(com.openggf.sprites.render.SharedPlayableArt.SharingPlan dust,
                                    com.openggf.sprites.render.SharedPlayableArt.SharingPlan tail) {
        int dustCharge(int i) { return dust.shares()[i] ? dust.charges()[i] : -1; }
        int tailCharge(int i) { return tail.shares()[i] ? tail.charges()[i] : -1; }
    }

    private static boolean usesInstaShield(AbstractPlayableSprite playable) {
        return playable.getSecondaryAbility() == com.openggf.sprites.playable.SecondaryAbility.INSTA_SHIELD;
    }

    /** Uses the loaded bank sizes both for admission and for the subsequent renderer bindings. */
    private final class AuxiliaryBanks {
        private final TeamArtBudget budget;
        private final com.openggf.sprites.render.SharedPlayableArt shared;
        private final GameModule gameModule;
        private int dustCount;
        private int tailCount;

        private AuxiliaryBanks(TeamArtBudget budget, com.openggf.sprites.render.SharedPlayableArt shared,
                               GameModule gameModule) {
            this.budget = budget;
            this.shared = shared;
            this.gameModule = gameModule;
        }

        LoadedAuxiliaryArt load(AbstractPlayableSprite playable, SpriteArtSet body) throws IOException {
            return new LoadedAuxiliaryArt(loadSpindashDustArt(playable), loadTailsTailArt(playable, body, gameModule));
        }

        LoadedAuxiliaryArt loadBuiltin(AbstractPlayableSprite playable, SpriteArtSet body) {
            SpriteArtSet dust = null;
            PreparedTailArt tail = null;
            try {
                dust = loadSpindashDustArt(playable);
            } catch (IOException e) {
                LOGGER.log(SEVERE, "Failed to load spindash dust art.", e);
            }
            try {
                tail = loadTailsTailArt(playable, body, gameModule);
            } catch (IOException e) {
                LOGGER.log(SEVERE, "Failed to load cross-game tails tail art.", e);
            }
            return new LoadedAuxiliaryArt(dust, tail);
        }

        /**
         * Places a member's dust and tail art: shared tiles charged {@code dustCharge} /
         * {@code tailCharge} pattern IDs, or, when that is -1, private banks as before sharing.
         */
        PreparedAuxiliaryArt place(AbstractPlayableSprite playable, LoadedAuxiliaryArt loaded,
                                   int dustCharge, int tailCharge) {
            SpriteArtSet dust = loaded.dust();
            PreparedTailArt tail = loaded.tail();
            boolean dustShared = dustCharge >= 0;
            boolean tailShared = tailCharge >= 0;
            Integer dustBase = null;
            Integer tailBase = null;
            if (validArt(dust)) {
                if (dustShared) {
                    shared.place(dust);
                    budget.charge(dustCharge);
                } else dustBase = place(dust, dustCount++ > 0);
            }
            if (tail != null && validArt(tail.art())) {
                if (tailShared) {
                    shared.place(tail.art());
                    budget.charge(tailCharge);
                } else tailBase = place(tail.art(), tailCount++ > 0 || requiresDonorTailBank(playable, tail.separate()));
            }
            return new PreparedAuxiliaryArt(dust, dustBase, tail, tailBase, dustShared, tailShared);
        }

        private Integer place(SpriteArtSet art, boolean shifted) {
            if (shifted) return budget.reserve(art);
            budget.includeFixed(art);
            return null;
        }
    }

    private record PreparedBuiltinSidekick(AbstractPlayableSprite sprite, String character,
                                           PlayerSpriteArtProvider provider, SpriteArtSet art,
                                           Integer shiftedBase, PreparedAuxiliaryArt auxiliary) { }
    private record PreparedTailArt(SpriteArtSet art, boolean separate) { }
    private record LoadedAuxiliaryArt(SpriteArtSet dust, PreparedTailArt tail) { }
    /** {@code dustShared}/{@code tailShared}: that art draws the team's shared tiles. */
    private record PreparedAuxiliaryArt(SpriteArtSet dustArt, Integer dustShiftedBase,
                                        PreparedTailArt tailArt, Integer tailShiftedBase,
                                        boolean dustShared, boolean tailShared) { }

    private void initSuperState(AbstractPlayableSprite playable) {
        if (runtimeRefresh && playable.getSuperStateController() instanceof
                com.openggf.game.internal.RuntimeArtRefreshParticipant existing) {
            com.openggf.sprites.playable.PlayableSpriteInternalAccess.bindNormalAnimationProfile(playable);
            if (existing instanceof com.openggf.sprites.playable.ProfileSuperStateController profileController)
                profileController.bindPoweredArt(poweredArt.get(playable));
            existing.rebindAfterArtRefresh();
            return;
        }

        GameModule gameModule = levelManager.gameModule;
        if (gameModule == null) {
            return;
        }
        var definition = activeRegistry().find(playable.characterKey()).orElse(null);
        com.openggf.sprites.playable.SuperStateController superCtrl;
        if (!playable.characterKey().isBuiltin() && definition != null && definition.supportsSuperForm()
                && definition.superFormSupplier() != null) {
            try {
                var profile = definition.superFormSupplier().load(playable.characterKey().persisted());
                superCtrl = profile.games().containsKey(gameModule.getGameId())
                        ? new com.openggf.sprites.playable.ProfileSuperStateController(playable, profile, gameModule.getGameId()) : null;
            } catch (java.io.IOException failure) { throw new java.io.UncheckedIOException(failure); }
        } else {
            superCtrl = gameModule.createSuperStateController(playable);
        }
        playable.setSuperStateController(superCtrl);
        if (superCtrl instanceof com.openggf.sprites.playable.ProfileSuperStateController profileController)
            profileController.bindPoweredArt(poweredArt.get(playable));
        // A literal native scene may temporarily replace this profile before
        // the first rewind restore. The Super controller's normal resource
        // must come from ordinary art initialization, never that borrowed view.
        com.openggf.sprites.playable.PlayableSpriteInternalAccess.bindNormalAnimationProfile(playable);

        if (superCtrl != null && !superCtrl.isRomDataPreLoaded()) {
            try {
                Rom rom = GameServices.rom().getRom();
                RomByteReader reader = RomByteReader.fromRom(rom);
                superCtrl.loadRomData(reader);
            } catch (Exception e) {
                LOGGER.fine("Could not load Super Sonic ROM data: " + e.getMessage());
            }
        }
    }

    private String resolveMainCharacterCode() {
        return levelManager.resolveMainCharacterCode();
    }

    static String resolveMainCharacterCode(LevelManager levelManager, SonicConfigurationService configService) {
        var roster = NativeCompetitionRoster.from(levelManager.getWorldSession());
        if (roster != null && roster.player(0) != null) {
            return roster.player(0).getCode();
        }
        return com.openggf.game.session.ActiveGameplayTeamResolver.resolveMainCharacterCode(configService);
    }

    private static PowerUpRules powerUpRulesFor(GameModule module) {
        var modulePolicies = module != null ? module.getPolicies() : null;
        GameRules rules = modulePolicies != null ? modulePolicies.rules() : null;
        return rules != null ? rules.powerUp() : null;
    }
}
