package com.openggf.game.internal;

import com.openggf.data.Rom;
import com.openggf.game.BuiltInRomDetectors;
import com.openggf.game.GameId;
import com.openggf.game.GameModule;
import com.openggf.game.GameServices;
import com.openggf.game.modzone.ModLevelSettings;
import com.openggf.game.modzone.ModLevelSettings.SourceStage;
import com.openggf.game.modzone.ModZoneRuntimeServices;
import com.openggf.game.modzone.ModZoneStockObjects;
import com.openggf.level.Level;
import com.openggf.level.objects.ObjectSpawn;

import java.io.IOException;
import java.util.BitSet;
import java.util.List;
import java.util.Objects;

/** Reads stages from the player's ROMs for the level editor, which never holds a ROM itself. The game that runs stays as it is. */
public final class StageReader {
    /** Opens the player's ROM of a game, only to be read. */
    @FunctionalInterface
    public interface Roms { Rom open(GameId game) throws IOException; }

    private final Roms roms;

    public StageReader(Roms roms) { this.roms = Objects.requireNonNull(roms, "roms"); }

    /** Reads from the ROM that is open where it is the right one, and otherwise from the one the player has chosen for that game. */
    public static StageReader installed() {
        return new StageReader(game -> {
            var open = GameServices.rom().loadedRom();
            return open != null && BuiltInRomDetectors.forGame(game).canHandle(open) ? open : GameServices.rom().getSecondaryRom(game.code());
        });
    }

    /** An act of the game of {@code module}, which has to offer {@link StockActs}. */
    public Level act(GameModule module, int zone, int act) throws IOException {
        return module.getGameService(StockActs.class).read(roms.open(module.getGameId()), zone, act);
    }

    /** What a level with these settings runs on, with a state of its own. */
    public ModZoneRuntimeServices services(GameModule module, ModLevelSettings settings) throws IOException {
        return module.getModLevelSettingsProvider().create(settings, roms.open(module.getGameId()));
    }

    /** The tiles of {@code stage} that the game keeps redrawing in play. */
    public BitSet movingTiles(ModZoneStockObjects host, GameId game, SourceStage stage) throws IOException {
        return host.movingTiles(stage, roms.open(game));
    }

    /** The things of {@code stage} where the game itself has put them. */
    public List<ObjectSpawn> placements(GameModule module, SourceStage stage) throws IOException {
        return ModZoneStockObjects.of(module).placements(stage, roms.open(module.getGameId()));
    }
}
