package com.openggf.editor.project;

import com.openggf.data.Rom;
import com.openggf.editor.persistence.FullLevelExporter;
import com.openggf.game.BuiltInRomDetectors;
import com.openggf.game.GameId;
import com.openggf.game.GameModule;
import com.openggf.game.GameModuleRegistry;
import com.openggf.game.GameServices;
import com.openggf.game.internal.NativeProjectLevel;
import com.openggf.game.modzone.ModLevelSettings;
import com.openggf.game.modzone.ModLevelSettings.SourceStage;
import com.openggf.game.modzone.ModObjectZoneSet;
import com.openggf.game.modzone.ModZoneStockObjects;
import com.openggf.game.modzone.StockModLevelSettingsProvider;
import com.openggf.level.Level;
import com.openggf.level.LevelObjectArt;
import com.openggf.level.objects.ObjectSpawn;

import java.io.IOException;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Logger;
import java.util.stream.Collectors;

/** The stage of the game a project was made from: where its tiles, its things' pictures and its moving tiles come from. */
public final class SourceStages {
    private static final Logger LOGGER = Logger.getLogger(SourceStages.class.getName());

    private static final Map<GameId, ModZoneStockObjects> HOSTS = new ConcurrentHashMap<>();
    /** What the ROM lists for a stage never changes, and finding it takes a moment. */
    private static final Map<List<Object>, BitSet> TILES = new ConcurrentHashMap<>();
    private static final Map<List<Object>, Set<List<Integer>>> PLACES = new ConcurrentHashMap<>();

    private SourceStages() { }

    /** Settings for a new project: its stage, its moving tiles and its scrolling background where the game offers them; {@code copied} for a whole stage. */
    public static ModLevelSettings settings(GameModule module, Level level, int zone, int act, boolean copied) {
        if (level instanceof NativeProjectLevel) return ModLevelSettings.DEFAULT;
        var settings = ModLevelSettings.DEFAULT;
        // The background of a copy lies where the act has it; a new level has its ground elsewhere.
        if (module.getModLevelSettingsProvider() instanceof StockModLevelSettingsProvider stock)
            settings = settings.withBackground(copied ? stock.sourceFor(zone, act) : stock.sourceForNewLevel(zone, act));
        if (!ofGame(level.getZoneIndex())) return settings;
        int romAct = module.getRomAct(zone, act, level.getZoneIndex());
        var stage = new SourceStage(level.getZoneIndex(), romAct < 0 ? act : romAct, false);
        return settings.withSource(stage.withMovingTiles(moves(module.getGameId(), stage)));
    }

    /** The stage {@code document} was made from, or null for a level that brings none. */
    public static SourceStage of(EditorProjectDocument document) {
        var stage = document.metadata().settings().source();
        int zone = document.level().getZoneIndex();
        if (stage != null || document.nativeSource() != null || !ofGame(zone)) return stage;
        // An older project remembers the stage only by its place in the list of zones.
        return new SourceStage(zone, document.metadata().sourceAct(), false);
    }

    /** Whether the game redraws tiles or cycles colours of {@code stage} in a level made from it. */
    public static boolean moves(GameId game, SourceStage stage) {
        for (int line : cycledColors(game, stage)) if (line != 0) return true;
        return !movingTiles(game, stage).isEmpty();
    }

    /** The tiles of {@code stage} that the game keeps redrawing in play. */
    public static BitSet movingTiles(GameId game, SourceStage stage) {
        var host = host(game, stage);
        if (host == null) return new BitSet();
        List<Object> key = List.of(game, stage.zone(), stage.act());
        var known = TILES.get(key);
        if (known != null) return (BitSet) known.clone();
        try {
            var tiles = host.movingTiles(stage, rom(game));
            if (!tiles.isEmpty()) TILES.put(key, (BitSet) tiles.clone());
            return tiles;
        } catch (IOException unreadable) {
            LOGGER.log(java.util.logging.Level.WARNING, "Could not read which tiles the game redraws", unreadable);
            return new BitSet();
        }
    }

    /** The colours of {@code stage} that the game cycles in play: one mask of colour numbers for each palette line. */
    public static int[] cycledColors(GameId game, SourceStage stage) {
        var host = host(game, stage);
        return host == null ? new int[4] : host.cycledColors(stage);
    }

    /** The colours that change in a level with these settings, without those that it keeps still. */
    public static int[] colorsInMotion(GameId game, ModLevelSettings settings) {
        var stage = settings.source();
        if (stage == null || !stage.movingTiles()) return new int[4];
        int[] colors = cycledColors(game, stage).clone();
        for (int cell : stage.steadyColors()) colors[cell >> 4] &= ~(1 << (cell & 15));
        return colors;
    }

    /** Gives a new project's level the colours its cycles begin with: a stage that was being played is caught in the middle of them. */
    public static void settleColors(Level level, EditorProjectMetadata metadata) {
        LevelObjectArt.restoreColors(level, cycledColors(metadata.gameId(), metadata.settings().source()));
    }

    /**
     * The cycled colours that {@code document} keeps still: those its creator chose, and those of sprites that share the
     * level's colours when the project has no colour set left to give them their own.
     */
    static List<Integer> steadyColors(EditorProjectDocument document, SourceStage stage) {
        int[] cycled = cycledColors(document.metadata().gameId(), stage);
        // Without the game's own colours to compare with, what was found when the project was saved still holds.
        var steady = new ArrayList<Integer>(LevelObjectArt.knowsColors(document.level()) ? List.of() : stage.steadyColors());
        add(steady, LevelObjectArt.changedColors(document.level()), cycled);
        int[] moving = colorsInMotion(document.metadata().gameId(), ModLevelSettings.DEFAULT.withSource(stage.withSteadyColors(steady)));
        add(steady, FullLevelExporter.spriteColorsWithoutRoom(document.level(), document.metadata().gameId(), moving), moving);
        return steady;
    }

    private static void add(List<Integer> cells, int[] wanted, int[] among) {
        for (int cell = 0; cell < 64; cell++) if ((wanted[cell >> 4] & among[cell >> 4] & 1 << (cell & 15)) != 0) cells.add(cell);
    }

    /** Whether a thing of the game works, with its picture, in a level made from {@code stage} when it is played or shared. */
    public static boolean works(GameModule module, ModObjectZoneSet family, SourceStage stage, int objectId) {
        return ModZoneStockObjects.of(module).runsOutsideItsStage(family, stage, objectId);
    }

    /** Whether it also works wherever it is placed. Some follow a way that the game lays down for them in their stage. */
    public static boolean worksAnywhere(GameModule module, ModObjectZoneSet family, SourceStage stage, int objectId) {
        return works(module, family, stage, objectId) && !ModZoneStockObjects.of(module).boundToTheirPlace(family).get(objectId);
    }

    /** Whether {@code spawn} is where the game has put it in {@code stage}, which is the only place for what does not work anywhere. */
    public static boolean atItsPlace(GameModule module, SourceStage stage, ObjectSpawn spawn) {
        if (stage == null) return false;
        List<Object> key = List.of(module.getGameId(), stage.zone(), stage.act());
        var places = PLACES.get(key);
        if (places == null) try {
            places = ModZoneStockObjects.of(module).placements(stage, rom(module.getGameId())).stream().map(SourceStages::place).collect(Collectors.toUnmodifiableSet());
            PLACES.put(key, places);
        } catch (IOException unreadable) {
            LOGGER.log(java.util.logging.Level.WARNING, "Could not read where the game puts its things", unreadable);
            return true;
        }
        return places.contains(place(spawn));
    }

    private static List<Integer> place(ObjectSpawn spawn) { return List.of(spawn.objectId(), spawn.subtype(), spawn.x(), spawn.y()); }

    private static ModZoneStockObjects host(GameId game, SourceStage stage) {
        return stage == null || game == null ? null : HOSTS.computeIfAbsent(game, id -> ModZoneStockObjects.of(GameModuleRegistry.createStockModule(id)));
    }

    /** The player's ROM of a game, which may be another one than the game that is open. */
    private static Rom rom(GameId game) throws IOException {
        var open = GameServices.rom().loadedRom();
        return open != null && BuiltInRomDetectors.forGame(game).canHandle(open) ? open : GameServices.rom().getSecondaryRom(game.code());
    }

    private static boolean ofGame(int zone) { return zone >= 0 && zone < EditorProjectRuntimeModule.DATA_ZONE_INDEX; }
}
