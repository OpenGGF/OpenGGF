package com.openggf.game.internal;

import com.openggf.configuration.SonicConfigurationService;
import com.openggf.data.RomImageCatalogue;
import com.openggf.game.CrossGameDonorProvider;
import com.openggf.game.GameId;
import com.openggf.game.rules.GameRules;

import java.io.IOException;

/** Detached menu data. Reading a portrait must not construct a playable session or its managers. */
public record TeamPreview(GameRules rules, boolean supportsSidekick, PortraitLoader portraits, SpriteLoader sprites) {
    @FunctionalInterface
    public interface SpriteLoader {
        com.openggf.game.coop.CoopPortrait load(SonicConfigurationService config, RomImageCatalogue catalogue,
                                               String character) throws IOException;
    }

    @FunctionalInterface
    public interface PortraitLoader {
        DonorLifeArt.Portrait load(SonicConfigurationService config, RomImageCatalogue catalogue,
                                   String character) throws IOException;
    }

    public static <T extends CrossGameDonorProvider & DonorLifeArt> TeamPreview cartridge(
            GameId game, GameRules rules, boolean supportsSidekick, T provider) {
        return new TeamPreview(rules, supportsSidekick, (config, catalogue, character) -> {
            var reader = catalogue.open(game.romGame().identity());
            var tiles = provider.lifeArt(reader, character);
            var palette = provider.loadCharacterPalette(reader, character);
            if (tiles.length < 4 || palette == null) throw new IOException("Missing life icon for " + character);
            return new DonorLifeArt.Portrait(tiles, palette);
        }, (config, catalogue, character) -> {
            var reader = catalogue.open(game.romGame().identity());
            return new com.openggf.game.coop.CoopPortrait(
                    provider.createPlayerArtProvider(reader).loadPlayerSpriteArt(character),
                    provider.loadCharacterPalette(reader, character), provider.getDonorCapabilities(),
                    "tails".equals(character) ? provider.loadTailsTailArt(reader) : null);
        });
    }
}
