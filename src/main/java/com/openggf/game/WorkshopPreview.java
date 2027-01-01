package com.openggf.game;

import com.openggf.data.RomByteReader;
import com.openggf.game.workshop.CharacterRecipe;
import com.openggf.game.workshop.CharacterRecipe.Moves;
import com.openggf.game.workshop.WorkshopLaunch;
import com.openggf.game.workshop.WorkshopParts;
import com.openggf.graphics.PixelFont;
import com.openggf.level.Palette;
import com.openggf.level.render.SpriteMappingRasterizer.RasterizedFrame;
import com.openggf.sprites.art.SpriteArtSet;

import java.io.IOException;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/** Detached, native-size menu preview. Stock providers supply the local cartridge or disc art. */
final class WorkshopPreview {
    private record Poses(List<RasterizedFrame> walk, List<RasterizedFrame> run) {}
    private Poses poses;
    private final Map<Moves, SpriteArtSet> sheets = new EnumMap<>(Moves.class);
    private final Map<Moves, Palette> stock = new EnumMap<>(Moves.class);
    final GameId game;
    private final float[][] display = new float[16][3];
    private CharacterRecipe shown;

    WorkshopPreview(RomByteReader rom) throws IOException {
        this(GameId.S2, rom);
    }

    WorkshopPreview(GameId game, RomByteReader rom) throws IOException {
        this.game = game;
        var module = GameModuleRegistry.createStockModule(game);
        var donor = module.getCrossGameDonorProvider();
        var provider = donor.createPlayerArtProvider(rom);
        for (Moves moves : Moves.values()) {
            String code = moves.character().persisted();
            if (module.getStockRunCharacters().contains(code)) {
                add(moves, provider.loadPlayerSpriteArt(code), donor.loadCharacterPalette(rom, code));
            }
        }
    }

    static WorkshopPreview hosted(GameId game, com.openggf.configuration.SonicConfigurationService config)
            throws IOException {
        try (var launch = new com.openggf.game.launch.HostedMediaLaunch()) {
            var media = launch.openSession(game, config);
            var view = media.module().getGameService(com.openggf.game.internal.MediaSceneArt.class)
                    .defaultArt(media.source());
            return new WorkshopPreview(game, view.players().get());
        }
    }

    private WorkshopPreview(GameId game, com.openggf.sprites.art.PlayerSpriteArtProvider provider)
            throws IOException {
        this.game = game;
        String code = CharacterKey.SONIC.persisted();
        add(Moves.SONIC, provider.loadPlayerSpriteArt(code), provider.loadCharacterPalette(code));
    }

    private void add(Moves moves, SpriteArtSet art, Palette palette) throws IOException {
        for (int script = 0; script <= 1; script++) {
            var frames = art.animationSet().getScript(script).frames();
            if (frames.isEmpty() || frames.size() > 256) throw new IOException("Invalid character animation");
        }
        sheets.put(moves, art);
        stock.put(moves, palette);
    }

    boolean supports(Moves moves) { return sheets.containsKey(moves); }

    Moves next(Moves moves, int delta) {
        var available = List.copyOf(sheets.keySet());
        return available.get(Math.floorMod(available.indexOf(moves) + delta, available.size()));
    }

    private static List<RasterizedFrame> sequence(SpriteArtSet art, WorkshopParts parts, int script) {
        return art.animationSet().getScript(script).frames().stream().map(index -> {
            var outfit = parts == null ? null : parts.picture(index);
            return (outfit == null ? LookArt.source(art, index) : outfit.dressed()).raster();
        }).toList();
    }

    int swatch(CharacterRecipe recipe, int ink) {
        int selected = recipe.colors().get(ink - 1);
        if (selected != CharacterRecipe.BASE) return selected;
        var color = stock.get(recipe.moves()).getColor(WorkshopLaunch.ink(game, ink));
        return (channel(color.r) << 6) | (channel(color.g) << 3) | channel(color.b);
    }

    private static int channel(byte c) {
        return ((c & 255) * 7 + 127) / 255;
    }

    void show(CharacterRecipe recipe) {
        if (shown == recipe) return;
        if (shown == null || shown.moves() != recipe.moves() || !shown.parts().equals(recipe.parts())) {
            var art = sheets.get(recipe.moves());
            var parts = WorkshopParts.fit(art, recipe);
            poses = new Poses(sequence(art, parts, 0), sequence(art, parts, 1));
        }
        var palette = stock.get(recipe.moves()).deepCopy();
        WorkshopLaunch.paint(game, recipe, palette);
        for (int i = 1; i <= 15; i++) {
            var c = palette.getColor(i);
            display[i][0] = c.rFloat();
            display[i][1] = c.gFloat();
            display[i][2] = c.bFloat();
        }
        shown = recipe;
    }

    void chip(PixelFont font, int ink, int x, int y, int w, int h) {
        MenuChrome.fill(font, x, y, w, h, display[WorkshopLaunch.ink(game, ink)]);
    }

    void draw(PixelFont font, int centre, int floor, int ticks) {
        var frames = poses;
        drawFrame(font, frames.walk.get((ticks / 7) % frames.walk.size()), centre - 26, floor);
        drawFrame(font, frames.run.get((ticks / 3) % frames.run.size()), centre + 27, floor);
    }

    private void drawFrame(PixelFont font, RasterizedFrame frame, int centre, int floor) {
        int x = centre - frame.originX(), y = floor - (shown.moves() == Moves.TAILS ? 16 : 20) - frame.originY();
        for (int row = 0; row < frame.height(); row++) {
            int start = row * frame.width();
            for (int col = 0; col < frame.width();) {
                int ink = frame.argb()[start + col] & 15;
                int end = col + 1;
                while (end < frame.width() && (frame.argb()[start + end] & 15) == ink) end++;
                if (ink != 0) MenuChrome.fill(font, x + col, y + row, end - col, 1, display[ink]);
                col = end;
            }
        }
    }
}
