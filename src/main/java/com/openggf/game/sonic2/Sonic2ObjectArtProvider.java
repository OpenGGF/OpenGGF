package com.openggf.game.sonic2;

import static com.openggf.game.sonic2.Sonic2RomAddresses.address;

import com.openggf.game.CrossGameFeatureInternalAccess;
import com.openggf.game.GameServices;
import com.openggf.game.rewind.snapshot.PlcProgressSnapshot;
import com.openggf.game.rewind.snapshot.PlcProgressSnapshot.ArtSlotIdentity;
import com.openggf.game.rewind.snapshot.PlcProgressSnapshot.ArtSlotRange;
import com.openggf.game.ObjectArtProvider;
import com.openggf.game.PlayerCharacter;
import com.openggf.game.internal.HudSatLayout;
import com.openggf.game.internal.HudSatLayoutSource;
import com.openggf.game.session.ActiveGameplayTeamResolver;
import com.openggf.game.sonic2.constants.Sonic2Constants;
import com.openggf.game.sonic2.scroll.Sonic2ZoneConstants;

import com.openggf.data.Rom;
import com.openggf.data.RomByteReader;
import com.openggf.graphics.GraphicsManager;
import com.openggf.graphics.PatternAtlasRange;
import com.openggf.level.Level;
import com.openggf.level.Pattern;
import com.openggf.level.objects.HudStaticArt;
import com.openggf.level.objects.ObjectArtData;
import com.openggf.level.objects.ObjectArtKeys;
import com.openggf.level.objects.ObjectSpriteSheet;
import com.openggf.level.objects.art.ObjectArtBundle;
import com.openggf.level.objects.art.ObjectArtRegistration;
import com.openggf.level.render.PatternSpriteRenderer;

import com.openggf.sprites.animation.SpriteAnimationSet;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.logging.Logger;

/**
 * Sonic 2-specific implementation of ObjectArtProvider.
 * Wraps Sonic2ObjectArt and provides key-based lookups for renderers, sheets, and animations.
 * <p>
 * This provider lazily initializes the art loader when first needed, obtaining the ROM
 * from RomManager.
 */
public class Sonic2ObjectArtProvider implements ObjectArtProvider, com.openggf.game.LookSheetSource, HudSatLayoutSource,
        com.openggf.level.metadata.ObjectArtPreviewSource,
        com.openggf.game.presentation.RomSceneArtSource,
        com.openggf.game.internal.TeamSuperShieldArt,
        com.openggf.game.internal.TeamLifeIconArt,
        com.openggf.game.rewind.RewindSnapshottable<PlcProgressSnapshot> {
    private static final Logger LOGGER = Logger.getLogger(Sonic2ObjectArtProvider.class.getName());
    /** HUD_MapUnc_40A9A, World REV01; word counts and eight-byte pieces. */
    private static final int HUD_SAT_MAPPING_ADDR = 0x40A9A;
    /** ArtTile_ArtNem_Animal_1; the second native animal starts $14 tiles later. */
    private static final int ANIMAL_ART_TILE = 0x580;

    @FunctionalInterface
    private interface ZoneSheetBuilder {
        ObjectSpriteSheet build(Sonic2ObjectArt artLoader, int zoneIndex);
    }

    private record SheetRegistration(ObjectArtRegistration metadata, ZoneSheetBuilder builder) {}

    private static final List<SheetRegistration> EAGER_SHEET_REGISTRATIONS = List.of(
            new SheetRegistration(
                    ObjectArtRegistration.sheet(Sonic2ObjectArtKeys.BREAKABLE_BLOCK),
                    Sonic2ObjectArt::loadBreakableBlockSheet),
            new SheetRegistration(
                    ObjectArtRegistration.sheet(Sonic2ObjectArtKeys.CPZ_PLATFORM),
                    Sonic2ObjectArt::loadGenericPlatformBSheet),
            new SheetRegistration(
                    ObjectArtRegistration.sheet(Sonic2ObjectArtKeys.CPZ_STAIR_BLOCK),
                    (artLoader, zoneIndex) -> artLoader.loadCpzStairBlockSheet()),
            new SheetRegistration(
                    ObjectArtRegistration.sheet(Sonic2ObjectArtKeys.SIDEWAYS_PFORM),
                    (artLoader, zoneIndex) -> artLoader.loadSidewaysPformSheet()));

    private Sonic2ObjectArt artLoader;
    private Rom sceneRom;
    private final Rom plcArtRom;
    private final int stockArtSourceBase;
    private ObjectArtData artData;
    private int currentZoneIndex = -2; // Use -2 to distinguish from explicit -1
    private int loadEpoch = 0;
    private Sonic2PlcArtSlots staticArtSlots;

    private final Map<String, PatternSpriteRenderer> renderers = new HashMap<>();
    private final Map<String, ObjectSpriteSheet> sheets = new HashMap<>();
    private final Map<String, SpriteAnimationSet> animations = new HashMap<>();
    private final List<String> rendererKeys = new ArrayList<>();

    // For pattern caching in order
    private final List<ObjectSpriteSheet> sheetOrder = new ArrayList<>();
    private final List<PatternSpriteRenderer> rendererOrder = new ArrayList<>();

    // Results screen uses separate namespace
    private final Map<com.openggf.game.CharacterKey, Sonic2TeamFinishArt> teamPictures = new HashMap<>();

    Sonic2TeamFinishArt teamFinishArt(com.openggf.sprites.playable.AbstractPlayableSprite leader) {
        return teamPictures.computeIfAbsent(leader.characterKey(), key -> {
            try {
                return Sonic2TeamFinishArt.load(sceneRom, leader);
            } catch (IOException failure) {
                throw new UncheckedIOException(failure);
            }
        });
    }

    private PatternSpriteRenderer resultsRenderer;
    private ObjectSpriteSheet resultsSheet;
    private Pattern[] hudDigitPatterns;
    private Pattern[] hudTextPatterns;
    private Pattern[] hudLivesPatterns;
    private Pattern[] hudLivesNumbers;
    private Pattern[] hudHexDigits;
    private HudStaticArt hudStaticArt;
    private HudSatLayout hudSatLayout;
    /** Patch-supplied main-character life icon (HUD and 1-up monitor face), or null for stock. */
    private final java.util.function.Supplier<Pattern[]> mainCharacterLifeIcon;
    /** Patch-supplied tile overwrites applied after the zone's PLC loads. */
    private final List<Sonic2ArtOverlays.SheetPatch> sheetPatches;
    private final java.util.function.UnaryOperator<ObjectSpriteSheet> resultsSheetOverlay;

    /**
     * Creates a new Sonic2ObjectArtProvider.
     * The art loader is lazily initialized when loadArtForZone is first called.
     */
    public Sonic2ObjectArtProvider() {
        this((Sonic2ArtOverlays) null);
    }

    /**
     * Creates a provider whose HUD life counter and 1-up monitor face come
     * from {@code mainCharacterLifeIcon} when it yields a non-empty array.
     * The lock-on program replaces {@code ArtNem_Sonic_life_counter} and
     * patches the monitor sheet through {@code PlrList_Std2}; a game patch
     * supplies that art here so no donor state is consulted.
     */
    public Sonic2ObjectArtProvider(java.util.function.Supplier<Pattern[]> mainCharacterLifeIcon) {
        this(Sonic2ArtOverlays.lifeIconOnly(mainCharacterLifeIcon));
    }

    /**
     * Creates a provider with a patch's full overlay set: the life icon plus
     * tile-range overwrites of registered sheets, mirroring the extra
     * {@code plreq} entries a patched PLC list carries ({@code PlrList_Std2},
     * {@code PlrList_Signpost}). Overlays are applied after every PLC load
     * for the zone, so a later runtime PLC request cannot undo them.
     */
    public Sonic2ObjectArtProvider(Sonic2ArtOverlays overlays) {
        this(overlays, null, 0);
    }

    /** The native FIFO may address a larger ROM image than the standalone sheet builders. */
    public Sonic2ObjectArtProvider(Sonic2ArtOverlays overlays, Rom plcArtRom, int stockArtSourceBase) {
        this.plcArtRom = plcArtRom;
        this.stockArtSourceBase = stockArtSourceBase;
        this.mainCharacterLifeIcon = overlays == null ? null : overlays.mainCharacterLifeIcon();
        this.sheetPatches = overlays == null ? List.of() : overlays.sheetPatches();
        this.resultsSheetOverlay = overlays == null ? java.util.function.UnaryOperator.identity() : overlays.resultsSheet();
    }

    /**
     * Creates a new Sonic2ObjectArtProvider with explicit ROM access.
     * Use this constructor when you have direct access to the ROM.
     */
    public Sonic2ObjectArtProvider(Rom rom, RomByteReader reader) {
        this.artLoader = new Sonic2ObjectArt(rom, reader);
        this.sceneRom = rom;
        this.plcArtRom = rom;
        this.stockArtSourceBase = 0;
        hudSatLayout = loadHudSatLayout(reader);
        this.mainCharacterLifeIcon = null;
        this.sheetPatches = List.of();
        this.resultsSheetOverlay = java.util.function.UnaryOperator.identity();
    }

    private void ensureArtLoader() throws IOException {
        if (artLoader == null) {
            Rom rom = GameServices.rom().getRom();
            if (rom == null) {
                throw new IllegalStateException("ROM not loaded");
            }
            RomByteReader reader = RomByteReader.fromRom(rom);
            artLoader = new Sonic2ObjectArt(rom, reader);
            sceneRom = rom;
            hudSatLayout = loadHudSatLayout(reader);
        }
    }

    private static HudSatLayout loadHudSatLayout(RomByteReader reader) {
        return new HudSatLayout(S2SpriteDataLoader.loadMappingFrames(reader, address(reader, HUD_SAT_MAPPING_ADDR), 4));
    }

    /** Both stock life-counter source recipes stay resident independently of the lead character's VRAM slot.
     * Keep the character key stable when the regional life bank changes.
     */
    @Override
    public Map<String, Pattern[]> sceneArtRecipes() {
        if (sceneRom == null) throw new IllegalStateException("Object ROM resources are not loaded");
        try {
            return Map.of("life/sonic", com.openggf.util.PatternDecompressor.nemesis(sceneRom, Sonic2Constants.ART_NEM_SONIC_LIFE_ADDR),
                    "life/tails", com.openggf.util.PatternDecompressor.nemesis(sceneRom, tailsLifeAddress()));
        } catch (IOException e) {
            throw new UncheckedIOException("Life-icon ROM recipes could not be decoded", e);
        }
    }

    @Override
    public boolean reloadObjectArtForCleanEntry(int artZoneIndex) throws IOException {
        loadArtForZone(artZoneIndex);
        return true;
    }

    @Override
    public void loadArtForZone(int zoneIndex) throws IOException {
        if (artData != null && zoneIndex == currentZoneIndex) {
            if (staticArtSlots != null) {
                staticArtSlots.restore(staticArtSlots.identity(), List.of(), GameServices.graphics());
            }
            return;
        }

        ensureArtLoader();
        if (staticArtSlots == null) staticArtSlots = new Sonic2PlcArtSlots(plcArtRom == null ? sceneRom : plcArtRom);
        artData = artLoader.loadForZone(zoneIndex);
        // Outside the native table, the loader uses its default animal pair
        // and the PLC parser falls back to Std1. These static bindings belong
        // to the common-art world, not to an invalid native zone. Keep the raw
        // selector for the existing parser boundary below; snapshot identities
        // still reject invalid values and mismatched native worlds.
        int staticArtZone = zoneIndex >= 0 && zoneIndex < Sonic2ObjectArt.ZONE_ANIMALS.length
                ? zoneIndex : -1;
        staticArtSlots.beginZone(staticArtZone);
        currentZoneIndex = zoneIndex;
        loadEpoch++;

        // Clear previous registrations
        teamPictures.clear();
        renderers.clear();
        sheets.clear();
        animations.clear();
        rendererKeys.clear();
        sheetOrder.clear();
        rendererOrder.clear();

        var characterPresentation = Sonic2CharacterPresentation.resolve(
                GameServices.module(), GameServices.configuration());

        // === Manual art (not in PLCs or needs complex construction) ===
        registerSheet(ObjectArtKeys.MONITOR, com.openggf.game.presentation.CharacterIconPalette.monitor(
                artData.monitorSheet(), characterPresentation,
                com.openggf.game.CharacterPresentation.Host.S2, Sonic2ObjectArt.MONITOR_LIFE_ICON_TILE));
        registerSheet(Sonic2ObjectArtKeys.WATERFALL, artData.waterfallSheet());
        registerSheet(ObjectArtKeys.ANIMAL, Sonic2PlcArtSlots.detached(artData.animalSheet()));
        registerEagerSheets(zoneIndex);
        // Red spring variants (share base spring art, different mappings — not PLC entries)
        registerSheet(ObjectArtKeys.SPRING_VERTICAL_RED, artData.springVerticalRedSheet());
        registerSheet(ObjectArtKeys.SPRING_HORIZONTAL_RED, artData.springHorizontalRedSheet());
        registerSheet(ObjectArtKeys.SPRING_DIAGONAL_RED, artData.springDiagonalRedSheet());
        // Checkpoint star (same art as checkpoint, different mappings)
        registerSheet(ObjectArtKeys.CHECKPOINT_STAR, artData.checkpointStarSheet());
        // Explosion, boss explosion, and Super Sonic stars were historically loaded
        // manually. The title-card teardown also requests PLCStdWtr, which carries
        // the small breathing-bubble art used by Obj0A.
        registerSheet(ObjectArtKeys.EXPLOSION, artLoader.loadExplosionSheet());
        registerSheet(Sonic2ObjectArtKeys.BOSS_EXPLOSION,
                Sonic2PlcArtSlots.detached(artLoader.loadBossExplosionSheet()));
        registerSheet(Sonic2ObjectArtKeys.SUPER_SONIC_STARS, artLoader.loadSuperSonicStarsSheet());
        // Signpost (PLC 39) and EggPrison (PLC 64) are loaded on-demand in the ROM
        // (at end-of-level and after boss defeat), but the engine loads them at zone init.
        registerSheet(ObjectArtKeys.SIGNPOST, artLoader.loadSignpostSheet());
        registerSheet(ObjectArtKeys.EGG_PRISON, artLoader.loadEggPrisonSheet());

        // === PLC-driven art loading ===
        Rom rom = GameServices.rom().getRom();
        // LevelManager passes -1 when an authored profile disables native zone
        // PLCs. Keep common ROM object/HUD art, omitting only the absent header.
        int[] plcIds = zoneIndex == -1 ? null : Sonic2PlcLoader.getZonePlcIds(rom, zoneIndex);
        loadPlcEntries(rom, Sonic2Constants.PLC_STD1);
        loadPlcEntries(rom, Sonic2Constants.PLC_STD2);
        loadPlcEntries(rom, Sonic2Constants.PLC_STD_WATER);
        if (plcIds != null) {
            loadPlcEntries(rom, plcIds[0]);  // Zone primary PLC
            loadPlcEntries(rom, plcIds[1]);  // Zone secondary PLC
        }

        // === Art derivatives (same ROM art as PLC parent, different mappings) ===
        // Only load when the parent art was loaded by PLCs for this zone.
        if (sheets.containsKey(Sonic2ObjectArtKeys.GRABBER)) {
            registerSheet(Sonic2ObjectArtKeys.GRABBER_STRING, artLoader.loadGrabberStringSheet());
        }
        if (sheets.containsKey(Sonic2ObjectArtKeys.GROUNDER)) {
            registerSheet(Sonic2ObjectArtKeys.GROUNDER_ROCK, artLoader.loadGrounderRockSheet());
        }
        if (sheets.containsKey(Sonic2ObjectArtKeys.OOZ_FAN_HORIZ)) {
            registerSheet(Sonic2ObjectArtKeys.OOZ_FAN_VERT, artLoader.loadOOZFanVertSheet());
        }
        if (sheets.containsKey(Sonic2ObjectArtKeys.SEESAW)) {
            registerSheet(Sonic2ObjectArtKeys.SEESAW_BALL, artLoader.loadSeesawBallSheet());
        }
        if (sheets.containsKey(Sonic2ObjectArtKeys.MCZ_DRAWBRIDGE)) {
            registerSheet(Sonic2ObjectArtKeys.MCZ_BRIDGE, artLoader.loadMCZBridgeSheet());
        }
        if (sheets.containsKey(Sonic2ObjectArtKeys.MTZ_FLOOR_SPIKE)) {
            registerSheet(Sonic2ObjectArtKeys.MTZ_SPIKE, artLoader.loadMTZSpikeSheet());
        }
        if (sheets.containsKey(Sonic2ObjectArtKeys.WFZ_HOOK)) {
            registerSheet(Sonic2ObjectArtKeys.WFZ_UNKNOWN, artLoader.loadWfzUnknownSheet());
        }

        // === Zone-specific overrides ===
        // HTZ barrier uses zone-specific art instead of CPZ ConstructionStripes
        if (zoneIndex == Sonic2ZoneConstants.ROM_ZONE_HTZ) {
            ObjectSpriteSheet htzBarrierSheet = artLoader.loadHTZBarrierSheet();
            if (htzBarrierSheet != null) {
                registerSheet(Sonic2ObjectArtKeys.BARRIER, htzBarrierSheet);
            }
            // Ground fire (Obj20 routine $A) uses different art/mappings than fire source
            registerSheet(Sonic2ObjectArtKeys.GROUND_FIRE, artLoader.loadGroundFireSheet());
            // Lava bubble / fire shooter (Obj20) - ensure explicitly loaded for HTZ
            // even if PLC timing hasn't triggered yet
            registerIfAbsent(Sonic2ObjectArtKeys.LAVA_BUBBLE, artLoader::loadLavaBubbleSheet);
        }

        // === Boss art (zone-conditional, Phase 3 would use boss PLCs) ===
        loadBossArt(zoneIndex);

        // === GAME OVER / TIME OVER card (Obj39) ===
        registerSheet(ObjectArtKeys.GAME_OVER, artLoader.loadGameOverSheet());

        // === Results screen (separate namespace) ===
        ObjectSpriteSheet nativeResults =
                java.util.Objects.requireNonNull(resultsSheetOverlay.apply(artData.resultsSheet()));
        if (ActiveGameplayTeamResolver.resolvePlayerCharacter(GameServices.configuration())
                == PlayerCharacter.TAILS_ALONE) {
            nativeResults = artLoader.withMiniTails(nativeResults);
        }
        resultsSheet = Sonic2ResultsName.apply(GameServices.rom().getRom(), nativeResults, characterPresentation);
        resultsRenderer = new PatternSpriteRenderer(resultsSheet);
        sheets.put(ObjectArtKeys.RESULTS, resultsSheet);
        renderers.put(ObjectArtKeys.RESULTS, resultsRenderer);
        rendererKeys.add(ObjectArtKeys.RESULTS);

        // === Animations ===
        animations.put(ObjectArtKeys.ANIM_MONITOR, artData.monitorAnimations());
        animations.put(ObjectArtKeys.ANIM_SPRING, artData.springAnimations());
        animations.put(ObjectArtKeys.ANIM_CHECKPOINT, artData.checkpointAnimations());
        animations.put(ObjectArtKeys.ANIM_SIGNPOST, artData.signpostAnimations());
        animations.put(Sonic2ObjectArtKeys.ANIM_FLIPPER, artData.flipperAnimations());
        animations.put(Sonic2ObjectArtKeys.ANIM_PIPE_EXIT_SPRING, artData.pipeExitSpringAnimations());
        animations.put(Sonic2ObjectArtKeys.ANIM_TIPPING_FLOOR, artData.tippingFloorAnimations());
        animations.put(Sonic2ObjectArtKeys.ANIM_SPRINGBOARD, artData.springboardAnimations());

        // === HUD patterns ===
        hudDigitPatterns = artData.getHudDigitPatterns();
        hudTextPatterns = artData.getHudTextPatterns();
        hudLivesPatterns = artData.getHudLivesPatterns();
        hudLivesNumbers = artData.getHudLivesNumbers();
        hudHexDigits = artData.getDebugFontPatterns();

        // The lock-on cartridge supplies its own counter in line-zero colours.
        boolean patched = overrideLivesArtFromPatch();
        int facePalette = patched || overrideLivesArtForNativeTails() ? 0 : borrowedKnucklesLifeIcon();
        hudLivesPatterns = Sonic2CharacterPresentation.hud(GameServices.rom().getRom(), hudLivesPatterns, characterPresentation);
        hudStaticArt = Sonic2HudStaticArtFactory.create(
                hudTextPatterns, hudLivesPatterns, patched || facePalette != 0, facePalette);

        // The 1-up monitor icon shares VRAM with the life counter, so it must show
        // the same main-character face the HUD does (Tails-alone / Knuckles lock-on).
        overrideMonitorIconArtForMainCharacter(characterPresentation);
        applySheetPatches();

        // Obj28 and Obj58 consume native tile ranges, not private asset identities.
        // Obj58_Init (s2.asm:61314-61326), PlrList_DezAnimals (s2.asm:89909-89912).
        bindStaticArtSlots(ObjectArtKeys.ANIMAL, ANIMAL_ART_TILE);
        bindStaticArtSlots(Sonic2ObjectArtKeys.BOSS_EXPLOSION, Sonic2Constants.ART_TILE_FIERY_EXPLOSION);

        LOGGER.info("Sonic2ObjectArtProvider loaded for zone " + zoneIndex +
                " with " + rendererKeys.size() + " renderers (PLC-driven)");
    }

    /**
     * Loads art entries from a PLC definition, dispatching through the art registry.
     * Skips entries whose art key is already registered (prevents double-loading).
     */
    private void loadPlcEntries(Rom rom, int plcId) throws IOException {
        var plc = Sonic2PlcLoader.parsePlc(rom, plcId);
        for (var entry : plc.entries()) {
            var registration = Sonic2PlcArtRegistry.lookup(entry.romAddr());
            if (registration != null && !sheets.containsKey(registration.key())) {
                String key = registration.key();
                ObjectSpriteSheet sheet = registration.builder().build(artLoader);
                int count = slotViewPatternCount(key, sheet, entry.romAddr());
                if (count == 0) {
                    registerSheet(key, sheet);
                } else {
                    ObjectSpriteSheet view = Sonic2PlcArtSlots.detached(sheet);
                    registerSheet(key, view);
                    staticArtSlots.bind(entry.tileIndex(), view, renderers.get(key), count);
                }
            }
        }
    }

    private int slotViewPatternCount(String key, ObjectSpriteSheet sheet, int source) throws IOException {
        if (staticArtSlots == null || sheet == null
                || sheetPatches.stream().anyMatch(patch -> patch.sheetKey().equals(key))) {
            return 0;
        }
        // PlrList_Wfz1 (s2.asm:89525-89537) and PlrList_Tornado (s2.asm:90002-90006).
        // Tornado's native body is a prefix of the sheet, with player art at independent offsets.
        return switch (key) {
            case Sonic2ObjectArtKeys.TORNADO, Sonic2ObjectArtKeys.TORNADO_THRUSTER,
                    Sonic2ObjectArtKeys.CLOUDS, Sonic2ObjectArtKeys.WFZ_VPROPELLER,
                    Sonic2ObjectArtKeys.BALKIRY ->
                            Math.min(sheet.getPatterns().length, staticArtSlots.sourceCount(stockArtSourceBase + source));
            default -> 0;
        };
    }

    private void registerEagerSheets(int zoneIndex) {
        for (SheetRegistration registration : EAGER_SHEET_REGISTRATIONS) {
            ObjectSpriteSheet sheet = registration.builder().build(artLoader, zoneIndex);
            registerSheet(registration.metadata().key(), sheet);
        }
    }

    /**
     * Loads a Sonic 2 PLC on demand, matching runtime event-triggered PLC requests.
     * Existing sheets retain identity; every request still publishes its intersecting
     * native tile writes in order, even when no renderer needs registering.
     *
     * @return {@code true} when the request registered at least one new sprite sheet
     */
    public boolean requestPlc(int plcId) throws IOException {
        return publishPreparedPlc(preparePlc(plcId));
    }

    /** Builds a runtime PLC's absent sheets without changing renderer registration. */
    public PreparedPlc preparePlc(int plcId) throws IOException {
        return preparePlcs(plcId);
    }

    /** Builds every absent sheet for an ordered PLC batch without registration. */
    public PreparedPlc preparePlcs(int... plcIds) throws IOException {
        ensureArtLoader();
        Rom rom = sceneRom;
        List<PreparedSheet> preparedSheets = new ArrayList<>();
        List<ArtSlotRange> writes = new ArrayList<>();
        java.util.Set<String> preparedKeys = new java.util.HashSet<>();
        for (int plcId : plcIds) {
            var plc = Sonic2PlcLoader.parsePlc(rom, plcId);
            for (var entry : plc.entries()) {
                if (staticArtSlots != null) {
                    writes.addAll(staticArtSlots.prepare(stockArtSourceBase + entry.romAddr(), entry.tileIndex()));
                }
                var registration = Sonic2PlcArtRegistry.lookup(entry.romAddr());
                if (registration != null && !sheets.containsKey(registration.key())
                        && preparedKeys.add(registration.key())) {
                    ObjectSpriteSheet sheet = registration.builder().build(artLoader);
                    if (sheet != null) {
                        preparedSheets.add(new PreparedSheet(registration.key(), sheet, entry.tileIndex(),
                                slotViewPatternCount(registration.key(), sheet, entry.romAddr())));
                    }
                }
            }
        }
        return new PreparedPlc(preparedSheets,
                staticArtSlots == null ? null : staticArtSlots.identity(), writes);
    }

    /** Validates that committing a prepared PLC remains inside the object atlas range. */
    public void preflightPreparedPlc(PreparedPlc prepared) {
        validateStaticArtSlots(prepared);
        long prospectiveCount = getRegularPatternCount();
        for (PreparedSheet sheet : prepared.sheets()) {
            prospectiveCount += sheet.sheet().getPatterns().length;
        }
        if (prospectiveCount > PatternAtlasRange.OBJECTS.size()) {
            throw new IllegalStateException("Object patterns exceed reserved atlas range: " + prospectiveCount);
        }
    }

    /** Installs prepared ROM art for a synchronous resource load. */
    public boolean publishPreparedPlc(PreparedPlc prepared) {
        validateStaticArtSlots(prepared);
        boolean registered = registerPlcSheets(prepared, false);
        if (staticArtSlots != null) staticArtSlots.publish(prepared.writes(), GameServices.graphics());
        return registered;
    }

    /** Allocates renderer views of the current native tiles ahead of FIFO service. */
    public boolean registerRuntimePlcSheets(PreparedPlc prepared) {
        return registerPlcSheets(prepared, true);
    }

    private boolean registerPlcSheets(PreparedPlc prepared, boolean deferred) {
        int sheetCountBefore = sheetOrder.size();
        for (PreparedSheet recipe : prepared.sheets()) {
            if (sheets.containsKey(recipe.key())) continue;
            if (recipe.nativePatternCount() == 0) {
                registerSheet(recipe.key(), recipe.sheet());
            } else {
                ObjectSpriteSheet view = Sonic2PlcArtSlots.detached(recipe.sheet());
                registerSheet(recipe.key(), view);
                if (deferred) {
                    staticArtSlots.bindDeferred(recipe.destinationTile(), view, renderers.get(recipe.key()),
                            recipe.nativePatternCount());
                } else {
                    staticArtSlots.bind(recipe.destinationTile(), view, renderers.get(recipe.key()),
                            recipe.nativePatternCount());
                }
            }
        }
        loadEpoch++;
        return sheetOrder.size() > sheetCountBefore;
    }

    /** Projects the native FIFO's serviced slice into all bound renderer views. */
    public void publishServicedPlcPatterns(int source, int base, int first, int count) {
        if (staticArtSlots != null) {
            try {
                staticArtSlots.service(source, base, first, count, GameServices.graphics());
            } catch (IOException e) {
                throw new UncheckedIOException("Could not publish serviced ROM art", e);
            }
        }
    }

    public record PreparedPlc(List<PreparedSheet> sheets,
            ArtSlotIdentity identity,
            List<ArtSlotRange> writes) {
        public PreparedPlc {
            sheets = List.copyOf(sheets);
            writes = List.copyOf(writes);
        }
        public PreparedPlc(List<PreparedSheet> sheets) { this(sheets, null, List.of()); }
    }

    private void validateStaticArtSlots(PreparedPlc prepared) {
        if (staticArtSlots == null) {
            if (prepared.identity() != null || !prepared.writes().isEmpty()) {
                throw new IllegalArgumentException("Prepared art has no loaded ROM/world target");
            }
            return;
        }
        try {
            staticArtSlots.validate(prepared.identity(), prepared.writes());
        } catch (IOException e) {
            throw new UncheckedIOException("Could not validate prepared ROM art", e);
        }
    }

    private void bindStaticArtSlots(String key, int base) {
        if (sheetPatches.stream().noneMatch(patch -> patch.sheetKey().equals(key))) {
            staticArtSlots.bind(base, sheets.get(key), renderers.get(key));
        }
    }

    public record PreparedSheet(String key, ObjectSpriteSheet sheet, int destinationTile, int nativePatternCount) {
    }

    /**
     * Registers a sheet if the key is not already present.
     * Used for boss art that may already have been loaded by PLCs.
     */
    private void registerIfAbsent(String key, java.util.function.Supplier<ObjectSpriteSheet> supplier) {
        if (!sheets.containsKey(key)) {
            ObjectSpriteSheet sheet = supplier.get();
            if (sheet != null) {
                registerSheet(key, sheet);
            }
        }
    }

    /**
     * Loads boss art for the given zone. Boss art is currently zone-conditional;
     * a future Phase 3 could load this via boss PLCs instead.
     */
    private void loadBossArt(int zoneIndex) {
        switch (zoneIndex) {
            case 0x00: // ROM_ZONE_EHZ
                registerIfAbsent(Sonic2ObjectArtKeys.EHZ_BOSS, artLoader::loadEHZBossSheet);
                break;
            case 0x0D: // ROM_ZONE_CPZ
                registerIfAbsent(Sonic2ObjectArtKeys.CPZ_BOSS_EGGPOD, artLoader::loadCPZBossEggpodSheet);
                registerIfAbsent(Sonic2ObjectArtKeys.CPZ_BOSS_PARTS, artLoader::loadCPZBossPartsSheet);
                registerIfAbsent(Sonic2ObjectArtKeys.CPZ_BOSS_JETS, artLoader::loadCPZBossJetsSheet);
                registerIfAbsent(Sonic2ObjectArtKeys.CPZ_BOSS_SMOKE, artLoader::loadCPZBossSmokeSheet);
                break;
            case 0x0F: // ROM_ZONE_ARZ
                registerIfAbsent(Sonic2ObjectArtKeys.ARZ_BOSS_MAIN, artLoader::loadARZBossMainSheet);
                registerIfAbsent(Sonic2ObjectArtKeys.ARZ_BOSS_PARTS, artLoader::loadARZBossPartsSheet);
                break;
            case 0x0C: // ROM_ZONE_CNZ
                registerIfAbsent(Sonic2ObjectArtKeys.CNZ_BOSS, artLoader::loadCNZBossSheet);
                break;
            case 0x07: // ROM_ZONE_HTZ
                registerIfAbsent(Sonic2ObjectArtKeys.HTZ_BOSS, artLoader::loadHTZBossSheet);
                registerIfAbsent(Sonic2ObjectArtKeys.HTZ_BOSS_SMOKE, artLoader::loadHTZBossSmokeSheet);
                break;
            case 0x0B: // ROM_ZONE_MCZ
                registerIfAbsent(Sonic2ObjectArtKeys.MCZ_BOSS, artLoader::loadMCZBossSheet);
                registerIfAbsent(Sonic2ObjectArtKeys.MCZ_FALLING_ROCKS, artLoader::loadMCZFallingRocksSheet);
                break;
            case 0x0A: // ROM_ZONE_OOZ
                registerIfAbsent(Sonic2ObjectArtKeys.OOZ_BOSS, artLoader::loadOOZBossSheet);
                break;
            case 0x04: // ROM_ZONE_MTZ
            case 0x05: // ROM_ZONE_MTZ_3: Obj54's fight is in act 3 (metropolis_zone_2)
                registerIfAbsent(Sonic2ObjectArtKeys.MTZ_BOSS, artLoader::loadMTZBossSheet);
                break;
            case 0x0E: // ROM_ZONE_DEZ
                registerIfAbsent(Sonic2ObjectArtKeys.DEZ_SILVER_SONIC, artLoader::loadSilverSonicSheet);
                registerIfAbsent(Sonic2ObjectArtKeys.DEZ_WINDOW, artLoader::loadDEZWindowSheet);
                registerIfAbsent(Sonic2ObjectArtKeys.DEZ_BOSS, artLoader::loadDEZBossSheet);
                registerIfAbsent(Sonic2ObjectArtKeys.DEZ_EGGMAN, artLoader::loadDEZEggmanSheet);
                registerIfAbsent(Sonic2ObjectArtKeys.DEZ_WALL, artLoader::loadDEZWallSheet);
                break;
            case 0x06: // ROM_ZONE_WFZ
                registerIfAbsent(Sonic2ObjectArtKeys.WFZ_BOSS, artLoader::loadWFZBossSheet);
                registerIfAbsent(Sonic2ObjectArtKeys.WFZ_ROBOTNIK, artLoader::loadWFZRobotnikSheet);
                registerIfAbsent(Sonic2ObjectArtKeys.WFZ_ROBOTNIK_PLATFORM, artLoader::loadWFZRobotnikPlatformSheet);
                break;
        }
    }

    private void registerSheet(String key, ObjectSpriteSheet sheet) {
        if (sheet == null) {
            return;
        }
        sheets.put(key, sheet);
        PatternSpriteRenderer renderer = new PatternSpriteRenderer(sheet);
        PatternSpriteRenderer previous = renderers.put(key, renderer);
        if (previous == null) {
            rendererKeys.add(key);
            sheetOrder.add(sheet);
            rendererOrder.add(renderer);
        } else {
            // Same-zone reloads rebuild sheets from the new level tiles. Results has
            // a renderer key but a separate atlas, so only use the regular upload order.
            int index = rendererOrder.indexOf(previous);
            sheetOrder.set(index, sheet);
            rendererOrder.set(index, renderer);
        }
    }

    @Override
    public PatternSpriteRenderer getRenderer(String key) {
        return renderers.get(key);
    }

    /** Obj38's Ani_obj38 sequence (s2.asm:42682), one mapping frame per frame. */
    private static final int[] TEAM_SHIELD_SEQUENCE = {5, 0, 5, 1, 5, 2, 5, 3, 5, 4};

    /**
     * Heroes mode's team shield is Obj38's shield (s2.asm:42382-42410), whose art draws with
     * line 0 entries 2-6. Its four blues (2-5) take the deepest gold frame of
     * CyclingPal_SSTransformation, words $0EE/$4EE/$8EE/$CEE (frame 13, s2.asm:3240-3241);
     * the white (6) stays.
     */
    @Override
    public com.openggf.game.internal.TeamSuperShieldArt.Tint teamSuperShieldTint() {
        if (getRenderer(ObjectArtKeys.SHIELD) == null) return null;
        RomByteReader reader;
        try {
            reader = RomByteReader.fromRom(GameServices.rom().getRom());
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        int frame = Sonic2Constants.CYCLING_PAL_SS_TRANSFORMATION_ADDR + 13 * 8;
        int[] words = new int[4];
        for (int i = 0; i < words.length; i++) words[i] = reader.readU16BE(frame + i * 2);
        return new com.openggf.game.internal.TeamSuperShieldArt.Tint(new int[] {2, 3, 4, 5}, words,
                "CyclingPal_SSTransformation frame 13 (s2.asm:3240-3241)");
    }

    @Override
    public void drawTeamSuperShield(com.openggf.sprites.playable.AbstractPlayableSprite body, int frameCounter,
                                    com.openggf.graphics.RenderContext context) {
        PatternSpriteRenderer renderer = getRenderer(ObjectArtKeys.SHIELD);
        if (renderer == null || !renderer.isReady()) return;
        int frame = TEAM_SHIELD_SEQUENCE[Math.floorMod(frameCounter, TEAM_SHIELD_SEQUENCE.length)];
        renderer.drawFrameIndexWithPaletteBase(frame, body.getCentreX(), body.getCentreY(), false, false,
                context.getPaletteLineBase());
    }

    @Override
    public ObjectSpriteSheet getSheet(String key) {
        return sheets.get(key);
    }

    @Override
    public SpriteAnimationSet getAnimations(String key) {
        return animations.get(key);
    }

    @Override
    public ObjectArtBundle getArtBundle() {
        ObjectArtBundle.Builder builder = ObjectArtBundle.builder()
                .sheets(sheets)
                .animations(animations)
                .hudDigitPatterns(hudDigitPatterns)
                .hudTextPatterns(hudTextPatterns)
                .hudLivesPatterns(hudLivesPatterns)
                .hudLivesNumbers(hudLivesNumbers)
                .hudHexDigitPatterns(hudHexDigits);
        if (artData != null) {
            builder.zoneData(ObjectArtKeys.ANIMAL_TYPE_A, artData.getAnimalTypeA())
                    .zoneData(ObjectArtKeys.ANIMAL_TYPE_B, artData.getAnimalTypeB());
        }
        return builder.build();
    }

    @Override
    public int getZoneData(String key, int zoneIndex) {
        if (artData == null) {
            return -1;
        }
        return switch (key) {
            case ObjectArtKeys.ANIMAL_TYPE_A -> artData.getAnimalTypeA();
            case ObjectArtKeys.ANIMAL_TYPE_B -> artData.getAnimalTypeB();
            default -> -1;
        };
    }

    @Override
    public Pattern[] getHudDigitPatterns() {
        return hudDigitPatterns;
    }

    @Override
    public Pattern[] getHudTextPatterns() {
        return hudTextPatterns;
    }

    @Override
    public Pattern[] getHudLivesPatterns() {
        return hudLivesPatterns;
    }

    @Override
    public Pattern[] getHudLivesNumbers() {
        return hudLivesNumbers;
    }

    @Override
    public Pattern[] getHudHexDigitPatterns() {
        return hudHexDigits;
    }

    @Override
    public HudStaticArt getHudStaticArt() {
        return hudStaticArt;
    }

    @Override
    public HudSatLayout getHudSatLayout() {
        return hudSatLayout;
    }

    /**
     * When cross-game features are active and the character is Knuckles,
     * loads the Knuckles life icon from the S3K donor ROM to replace the
     * S2 Sonic life icon.
     */
    private Pattern[] patchLifeIcon() {
        if (mainCharacterLifeIcon == null) {
            return null;
        }
        Pattern[] icon = mainCharacterLifeIcon.get();
        return icon != null && icon.length > 0 ? icon : null;
    }

    /**
     * Applies each patch-supplied tile overwrite to the sheet that owns the
     * destination tiles, the way a patched PLC list's extra {@code plreq}
     * lands over art an earlier entry loaded. A patch whose sheet is not
     * registered for this zone, or whose supplier yields nothing, is skipped.
     */
    private void applySheetPatches() {
        for (Sonic2ArtOverlays.SheetPatch patch : sheetPatches) {
            ObjectSpriteSheet sheet = sheets.get(patch.sheetKey());
            if (sheet == null) {
                continue;
            }
            Pattern[] tiles = patch.patterns().get();
            if (tiles == null || tiles.length == 0) {
                continue;
            }
            Pattern[] target = sheet.getPatterns();
            int copied = 0;
            for (int i = 0; i < tiles.length && patch.firstTile() + i < target.length; i++) {
                target[patch.firstTile() + i] = tiles[i];
                copied++;
            }
            LOGGER.info("Patched sheet " + patch.sheetKey() + " from tile " + patch.firstTile()
                    + " with " + copied + " patch-supplied tiles");
        }
    }

    private boolean overrideLivesArtFromPatch() {
        Pattern[] icon = patchLifeIcon();
        if (icon == null) {
            return false;
        }
        hudLivesPatterns = icon;
        LOGGER.info("Overrode lives icon with patch-supplied main-character art (" + icon.length + " tiles)");
        return true;
    }

    /**
     * Level loads the Tails life counter over {@code ArtTile_ArtNem_life_counter}
     * when {@code Player_mode} is 2 (Tails alone) outside two-player mode
     * (s2.asm:4793-4803). The monitor face shares the selected bank.
     */
    private boolean overrideLivesArtForNativeTails() throws IOException {
        Pattern[] tailsLife = nativeTailsLifeArt();
        if (tailsLife == null || tailsLife.length == 0) {
            return false;
        }
        hudLivesPatterns = tailsLife;
        LOGGER.info("Overrode lives icon with native Tails life art (" + tailsLife.length + " tiles)");
        return true;
    }

    private static int tailsLifeAddress() {
        return Sonic2TailsName.from(GameServices.configuration()).lifeArt;
    }

    /** The regional life bank when the lead character is Tails, otherwise {@code null}. */
    private Pattern[] nativeTailsLifeArt() throws IOException {
        String mainChar = ActiveGameplayTeamResolver.resolveMainCharacterCode(GameServices.configuration());
        if (!"tails".equalsIgnoreCase(mainChar)) {
            return null;
        }
        return com.openggf.util.PatternDecompressor.nemesis(
                GameServices.rom().getRom(), tailsLifeAddress());
    }

    private int borrowedKnucklesLifeIcon() throws IOException {
        if (!CrossGameFeatureInternalAccess.usesS3kLeadArt()) return 0;
        String mainChar = ActiveGameplayTeamResolver.resolveMainCharacterCode(GameServices.configuration());
        if (!"knuckles".equalsIgnoreCase(mainChar)) return 0;
        // As on a Heroes switch, keep the face in the donor's colour order.
        // The host's line zero can contain Sonic's underwater blues. Only
        // the K.T.E lettering needs the lock-on name conversion.
        var donor = CrossGameFeatureInternalAccess.mainArt();
        hudLivesPatterns = CrossGameFeatureInternalAccess.loadLifeArt(donor, "knuckles");
        KnucklesLifeIconConversion.convertName(hudLivesPatterns);
        return donor.getDonorRenderContext().getEffectivePaletteLine(0);
    }

    @Override
    public HudStaticArt hudStaticArtForLifeIcon(String characterCode, Pattern[] donor, String donorGame) {
        if (!"knuckles".equalsIgnoreCase(characterCode)) return hudStaticArtForLifeIcon(characterCode);
        if (hudTextPatterns == null || donor == null) return null;
        // Solo Knuckles uses the same K.T.E lettering. Leave the face in the donor's colour order.
        KnucklesLifeIconConversion.convertName(donor);
        return Sonic2HudStaticArtFactory.create(hudTextPatterns, donor, true);
    }

    @Override
    public HudStaticArt hudStaticArtForCreator(com.openggf.game.CharacterPresentation presentation) throws IOException {
        var rom = GameServices.rom().getRom();
        return hudTextPatterns == null ? null : Sonic2HudStaticArtFactory.create(hudTextPatterns,
                Sonic2CharacterPresentation.hud(rom, com.openggf.util.PatternDecompressor.nemesis(rom,
                        Sonic2Constants.ART_NEM_SONIC_LIFE_ADDR), presentation), false);
    }

    private HudStaticArt hudStaticArtForLifeIcon(String characterCode) {
        int addr;
        if ("sonic".equalsIgnoreCase(characterCode)) {
            addr = Sonic2Constants.ART_NEM_SONIC_LIFE_ADDR;
        } else if ("tails".equalsIgnoreCase(characterCode)) {
            addr = tailsLifeAddress();
        } else {
            return null;
        }
        if (hudTextPatterns == null) return null;
        try {
            return Sonic2HudStaticArtFactory.create(hudTextPatterns,
                    com.openggf.util.PatternDecompressor.nemesis(GameServices.rom().getRom(), addr), false);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /**
     * Overrides the 1-up monitor's life-counter icon tile with the main character's
     * face when it is not Sonic.
     *
     * <p>The Sonic 1-up monitor icon piece maps to tile {@code $154}, which in the ROM
     * is {@code ArtTile_ArtNem_life_counter} — VRAM shared with the HUD life counter.
     * {@code PlrList_Std1} loads Sonic's life art there by default (handled in
     * {@link Sonic2ObjectArt}); {@code PlrList_TailsLife} and the Knuckles lock-on patch
     * replace it for Tails-alone and Knuckles games. We mirror that here so the standard
     * monitor shows the lead character's face. (s2.asm:89193, 89271)
     */
    private void overrideMonitorIconArtForMainCharacter(
            com.openggf.game.CharacterPresentation presentation) throws IOException {
        if (artData == null || artData.monitorSheet() == null) {
            return;
        }
        String mainChar = ActiveGameplayTeamResolver.resolveMainCharacterCode(GameServices.configuration());
        Pattern[] lifeArt = Sonic2CharacterPresentation.oneUp(presentation);
        if (lifeArt == null) lifeArt = resolveMonitorIconLifeArt(mainChar);
        if (lifeArt == null || lifeArt.length == 0) {
            return; // Sonic (the default already loaded), or Knuckles without an active donor
        }
        Pattern[] monitorPatterns = artData.monitorSheet().getPatterns();
        int offset = Sonic2ObjectArt.MONITOR_LIFE_ICON_TILE;
        int copied = 0;
        for (int i = 0; i < lifeArt.length && offset + i < monitorPatterns.length; i++) {
            monitorPatterns[offset + i] = lifeArt[i];
            copied++;
        }
        LOGGER.info("Overrode 1-up monitor icon with " + mainChar + " life art (" + copied + " tiles)");
    }

    /**
     * Returns the life-counter art to draw on the 1-up monitor for {@code mainChar},
     * or {@code null} to keep the Sonic default. Tails uses native S2 art; Knuckles
     * uses the palette-remapped S3K donor art (only when the donor is active).
     */
    private Pattern[] resolveMonitorIconLifeArt(String mainChar) throws IOException {
        Pattern[] patchIcon = patchLifeIcon();
        if (patchIcon != null) {
            return patchIcon;
        }
        if ("tails".equalsIgnoreCase(mainChar)) {
            return nativeTailsLifeArt();
        }
        if ("knuckles".equalsIgnoreCase(mainChar)
                && CrossGameFeatureInternalAccess.usesS3kLeadArt()) {
            return loadS3kKnucklesLivesPatterns();
        }
        return null;
    }

    Pattern[] loadS3kKnucklesLivesPatterns() {
        try {
            com.openggf.data.Rom donorRom = GameServices.rom().getSecondaryRom("s3k");
            Pattern[] knuxLife = com.openggf.util.PatternDecompressor.nemesis(donorRom,
                    com.openggf.game.sonic3k.constants.Sonic3kConstants.ART_NEM_KNUCKLES_LIFE_ICON_ADDR);
            if (knuxLife != null && knuxLife.length > 0) {
                // Remap pixel indices from S3K palette layout to S2-compatible layout.
                remapPaletteIndices(knuxLife);
                return knuxLife;
            }
        } catch (Exception e) {
            LOGGER.warning("Failed to load Knuckles life icon from donor: " + e.getMessage());
        }
        return null;
    }

    /**
     * Remaps the life icon's head pixels from S3K's palette layout to the
     * S2-compatible Knuckles palette layout. The same colors exist in both
     * palettes but at different positions. The name tiles were drawn for S3K's
     * line 1 and use {@link KnucklesLifeIconConversion}'s table instead.
     *
     * <p>S3K Pal_Knuckles → S2-compatible (0x060BEA) index mapping, derived by
     * matching color values between the two palettes:
     * <pre>
     *  S3K  Color   S2-compat
     *  [0]  0x0000  [0]   transparent
     *  [1]  0x0EEE  [6]   white
     *  [2]  0x064E  [5]   bright red
     *  [3]  0x020C  [3]   medium red
     *  [4]  0x0206  [2]   dark red
     *  [5]  0x0080  [4]   green
     *  [6]  0x000E  [12]  red (shoes)
     *  [7]  0x0008  [13]  dark red (shoes)
     *  [8]  0x00AE  [14]  orange
     *  [9]  0x008E  [15]  dark orange
     *  [10] 0x08AE  [10]  skin
     *  [11] 0x046A  [11]  dark skin
     *  [12] 0x0ECC  [7]   (approx gray)
     *  [13] 0x0CAA  [8]   (approx gray)
     *  [14] 0x0866  [9]   (approx dark gray)
     *  [15] 0x0222  [1]   (approx black)
     * </pre>
     */
    private static final int[] S3K_TO_S2_PALETTE_REMAP = {
        0, 6, 5, 3, 2, 4, 12, 13, 14, 15, 10, 11, 7, 8, 9, 1
    };

    /**
     * Head: S3K line-0 layout to the S2-compatible line ({@link #S3K_TO_S2_PALETTE_REMAP}).
     * Name: drawn on line 0 ({@code Pal_KnuxEndPose}) like
     * KiS2's, so it takes KiS2's lives-name roles; the sprite table would send its strokes
     * to green index 4.
     */
    private static void remapPaletteIndices(Pattern[] tiles) {
        KnucklesLifeIconConversion.convert(tiles, S3K_TO_S2_PALETTE_REMAP);
    }

    @Override
    public List<String> getRendererKeys() {
        return new ArrayList<>(rendererKeys);
    }

    @Override
    public int getRegularPatternCount() {
        return sheetOrder.stream().mapToInt(sheet -> sheet.getPatterns().length).sum();
    }

    @Override
    public int ensurePatternsCached(GraphicsManager graphicsManager, int basePatternIndex) {
        int next = basePatternIndex;
        for (int i = 0; i < rendererOrder.size(); i++) {
            ObjectSpriteSheet sheet = sheetOrder.get(i);
            PatternSpriteRenderer renderer = rendererOrder.get(i);
            int count = sheet.getPatterns().length;
            renderer.ensurePatternsCached(graphicsManager, next);
            next += count;
        }

        // Results screen uses a dedicated pattern namespace starting at 0.
        // This ensures its tile indices (0-465) map directly to texture IDs,
        // avoiding issues with high basePatternIndex values.
        // We use a high offset (0x10000) to avoid collision with level/object patterns.
        if (resultsRenderer != null) {
            resultsRenderer.ensurePatternsCached(graphicsManager, 0x10000);
        }

        return next;
    }

    @Override
    public boolean isReady() {
        PatternSpriteRenderer monitorRenderer = renderers.get(ObjectArtKeys.MONITOR);
        PatternSpriteRenderer spikeRenderer = renderers.get(ObjectArtKeys.SPIKE);
        PatternSpriteRenderer springRenderer = renderers.get(ObjectArtKeys.SPRING_VERTICAL);
        return (monitorRenderer != null && monitorRenderer.isReady())
                || (spikeRenderer != null && spikeRenderer.isReady())
                || (springRenderer != null && springRenderer.isReady());
    }

    /**
     * Gets the underlying art data for direct access when needed.
     * Prefer using key-based lookups when possible.
     */
    public ObjectArtData getArtData() {
        return artData;
    }

    @Override public ObjectSpriteSheet loadLookSheet(String key) throws IOException {
        return Sonic2PlcArtRegistry.lookSheet(key, artLoader);
    }

    @Override public java.util.Map<String, ObjectSpriteSheet> editorPreviewSheets(Level level) {
        return level == null || artLoader == null ? java.util.Map.of()
                : java.util.Map.of("platform", artLoader.loadGenericPlatformASheet(level, level.getZoneIndex()));
    }

    @Override
    public void registerLevelTileArt(Level level, int zoneIndex) {
        registerSmashableGroundSheet(level);
        registerSteamSpringPistonSheet(level);
        if (level != null && artLoader != null
                && (zoneIndex == Sonic2ZoneConstants.ROM_ZONE_MTZ
                || zoneIndex == Sonic2ZoneConstants.ROM_ZONE_MTZ_3)) {
            // Obj2D has no dedicated PLC in MTZ: its frame 1 uses level tiles.
            registerSheet(Sonic2ObjectArtKeys.BARRIER, artLoader.loadMtzBarrierSheet(level));
        }
    }

    /**
     * Registers the SmashableGround sprite sheet using level patterns.
     * This must be called AFTER the level is loaded since SmashableGround uses
     * level art patterns (ArtTile_ArtKos_LevelArt) rather than dedicated object art.
     * <p>
     * Only registers if we're in HTZ (zone 0x07) and the level is available.
     *
     * @param level The loaded level to extract patterns from
     */
    public void registerSmashableGroundSheet(Level level) {
        if (level == null || artLoader == null) {
            return;
        }

        // Only register for HTZ
        int zoneIndex = com.openggf.level.AuthoredRules.homeZone(level);
        if (zoneIndex != Sonic2ZoneConstants.ROM_ZONE_HTZ) {
            return;
        }

        // Load and register the sheet
        ObjectSpriteSheet sheet = artLoader.loadSmashableGroundSheet(level);
        if (sheet != null) {
            registerSheet(Sonic2ObjectArtKeys.SMASHABLE_GROUND, sheet);
        }
    }

    /**
     * Register the SteamSpring piston body sheet for MTZ.
     * The piston body uses level art patterns (ArtTile_ArtKos_LevelArt) with palette line 3.
     * Only registers if we're in MTZ (zone 0x04 or 0x05).
     *
     * @param level The loaded level to extract patterns from
     */
    public void registerSteamSpringPistonSheet(Level level) {
        if (level == null || artLoader == null) {
            return;
        }

        int zoneIndex = com.openggf.level.AuthoredRules.homeZone(level);
        if (zoneIndex != Sonic2ZoneConstants.ROM_ZONE_MTZ
                && zoneIndex != 0x05) {
            return;
        }

        ObjectSpriteSheet sheet = artLoader.loadSteamSpringPistonSheet(level);
        if (sheet != null) {
            registerSheet(Sonic2ObjectArtKeys.MTZ_STEAM_PISTON, sheet);
        }
    }

    // --- RewindSnapshottable<PlcProgressSnapshot> ---

    @Override
    public String key() {
        return "s2-plc-art";
    }

    @Override
    public PlcProgressSnapshot capture() {
        return staticArtSlots == null ? new PlcProgressSnapshot(loadEpoch)
                : new PlcProgressSnapshot(
                        loadEpoch, staticArtSlots.identity(), staticArtSlots.capture());
    }

    @Override
    public void restore(PlcProgressSnapshot snap) {
        if (staticArtSlots == null) {
            if (snap.artSlotIdentity() != null || !snap.artSlotRanges().isEmpty()) {
                throw new IllegalArgumentException("Art-slot snapshot has no loaded ROM/world target");
            }
        } else {
            try {
                staticArtSlots.restore(snap.artSlotIdentity(), snap.artSlotRanges(), GameServices.graphics());
            } catch (IOException e) {
                throw new UncheckedIOException("Could not restore ROM art", e);
            }
        }
        loadEpoch = snap.loadEpoch();
    }
}
