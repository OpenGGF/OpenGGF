package com.openggf.game.modzone;

import com.openggf.data.Rom;
import com.openggf.game.DynamicWaterHandler;
import com.openggf.game.PlayerCharacter;
import com.openggf.game.WaterDataProvider;
import com.openggf.game.internal.ScrollDrivenArt;
import com.openggf.game.internal.StockActs;
import com.openggf.level.Palette;
import com.openggf.level.scroll.ZoneScrollHandler;

import java.io.IOException;
import java.util.EnumMap;
import java.util.List;

/** Common construction mechanics; stock identity and ROM resource choices belong to each host. */
public abstract class StockModLevelSettingsProvider implements ModLevelSettingsProvider {
    private final List<StockScrollOption> sources;

    protected StockModLevelSettingsProvider(List<StockScrollOption> sources) {
        this.sources = List.copyOf(sources);
    }

    @Override public final List<StockScrollOption> stockScrollSources() { return sources; }
    @Override public final boolean supportsWater() { return true; }

    @Override public final ModZoneRuntimeServices create(ModLevelSettings settings, Rom rom) throws IOException {
        validate(settings);
        var result = ModZoneRuntimeServices.builder();
        if (settings.background() != null) {
            var source = settings.background();
            StockScroll scroll = createStockScroll(source, rom);
            var stage = settings.source();
            result.scroll(new SourceActScrollHandler(scroll, source.act(),
                    stage == null || !stage.movingTiles() ? ScrollDrivenArt.NONE : drivenArt(stage, scroll.handler(), rom)));
            if (scroll.window()) result.features(new BackgroundWindowFeatures());
        }
        if (settings.waterHeight() != null) {
            if (rom == null) throw new IOException("Authored water requires the host ROM for its underwater palette");
            var palettes = new EnumMap<PlayerCharacter, Palette[]>(PlayerCharacter.class);
            for (var character : PlayerCharacter.values()) {
                Palette[] bank = loadWaterPalette(rom, character);
                if (bank == null || bank.length != 4)
                    throw new IOException("The host ROM did not supply a complete authored underwater palette for " + character);
                for (Palette line : bank) if (line == null)
                    throw new IOException("The host ROM supplied an incomplete authored underwater palette");
                palettes.put(character, copy(bank));
            }
            int height = settings.waterHeight();
            result.water(new WaterDataProvider() {
                @Override public boolean hasWater(int zone, int act, PlayerCharacter character) { return true; }
                @Override public int getStartingWaterLevel(int zone, int act) { return height; }
                @Override public Palette[] getUnderwaterPalette(Rom ignored, int zone, int act, PlayerCharacter character) {
                    return copy(palettes.get(character));
                }
                @Override public DynamicWaterHandler getDynamicHandler(int zone, int act, PlayerCharacter character) { return null; }
            });
        }
        return result.build();
    }

    /**
     * The background that belongs to an act: its own, or the one of the first act for a zone that has
     * only one. Null when the act draws it itself while it plays.
     */
    public ModLevelSettings.StockScrollSource sourceFor(int zone, int act) {
        var own = sources.stream().map(StockScrollOption::source).filter(source -> source.zone() == zone).toList();
        return own.stream().filter(source -> source.act() == act).findFirst().orElse(own.isEmpty() ? null : own.getFirst());
    }

    /** The same for a level that only takes its look from the act: its ground lies near the top. */
    public ModLevelSettings.StockScrollSource sourceForNewLevel(int zone, int act) { return sourceFor(zone, act); }

    /**
     * Where in the act's background layer the picture begins that its scrolling shows at the start of
     * a level, in pixels. Most show the layer from its left edge.
     */
    public int windowX(ModLevelSettings.StockScrollSource source) { return 0; }

    protected abstract StockScroll createStockScroll(ModLevelSettings.StockScrollSource source, Rom rom) throws IOException;
    /** What {@code handler} redraws of the tiles of {@code stage}, where the level's own tiles come from it and move. */
    protected ScrollDrivenArt drivenArt(ModLevelSettings.SourceStage stage, ZoneScrollHandler handler, Rom rom) throws IOException {
        return ScrollDrivenArt.NONE;
    }
    protected abstract Palette[] loadWaterPalette(Rom rom, PlayerCharacter character);

    /** Something a game does with the camera's place around its handler. */
    protected interface CameraStep {
        CameraStep NONE = (x, y) -> { };

        void at(int cameraX, int cameraY);
    }

    /**
     * One stock background: its handler, what its game does before the level starts and before each
     * frame, and whether its plane shows a 512-pixel window that the handler moves over the layout.
     */
    protected record StockScroll(ZoneScrollHandler handler, CameraStep start, CameraStep frame, boolean window) {
        public StockScroll { }
        public StockScroll(ZoneScrollHandler handler, boolean window) {
            this(handler, CameraStep.NONE, CameraStep.NONE, window);
        }
    }

    /** The acts whose backgrounds work by themselves, called "Green Hill Act 1", or only by their name when it is the only act. */
    protected static List<StockScrollOption> moving(StockActs acts) {
        return acts.all().stream().filter(StockActs.Act::moving).map(act -> new StockScrollOption(
                new ModLevelSettings.StockScrollSource(act.zone(), act.act()),
                act.number() == 0 ? act.name() : act.name() + " Act " + act.number())).toList();
    }

    private static Palette[] copy(Palette[] source) {
        Palette[] result = new Palette[source.length];
        for (int line = 0; line < source.length; line++) result[line] = source[line].deepCopy();
        return result;
    }
}
