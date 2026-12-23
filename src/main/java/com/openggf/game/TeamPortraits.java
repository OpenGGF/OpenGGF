package com.openggf.game;

import com.openggf.configuration.SonicConfigurationService;
import com.openggf.data.RomImageCatalogue;
import com.openggf.game.internal.DonorLifeArt;
import com.openggf.game.internal.TeamPreview;
import com.openggf.graphics.PixelFont;
import com.openggf.level.PaletteDisplayColor;

import java.io.IOException;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.logging.Logger;

/** Small, menu-local previews. Loading a cartridge or verifying a disc must never stall menu input. */
final class TeamPortraits {
    private static final Logger LOG = Logger.getLogger(TeamPortraits.class.getName());
    private final SonicConfigurationService config;
    private final RomImageCatalogue catalogue;
    private final Map<GameId, TeamPreview> previews = new EnumMap<>(GameId.class);
    private final Map<Key, CompletableFuture<DonorLifeArt.Portrait>> portraits = new HashMap<>();
    private record Key(GameId game, CharacterKey character) { }

    TeamPortraits(SonicConfigurationService config, RomImageCatalogue catalogue) {
        this.config = config;
        this.catalogue = catalogue;
    }

    TeamPreview preview(GameId game) {
        return previews.computeIfAbsent(game, GameModuleRegistry::stockTeamPreview);
    }

    void draw(PixelFont font, GameId game, CharacterKey character, int x, int y) {
        var portrait = catalogue == null || !character.isBuiltin() ? null : request(game, character).getNow(null);
        if (portrait == null) {
            MenuChrome.icon(font, MenuChrome.Icon.PLAYERS, x + 9, y + 9, MenuChrome.MUTED, 1f, 2);
            return;
        }
        var graphics = GameServices.graphics();
        int[] colors = new int[16];
        for (int i = 1; i < colors.length; i++) colors[i] = PaletteDisplayColor.packed(portrait.palette().getColor(i), graphics);
        for (int py = 0; py < 16; py++) {
            for (int px = 0; px < 16; px++) {
                int index = portrait.tiles()[(px / 8) * 2 + py / 8].getPixel(px % 8, py % 8);
                if (index == 0) continue;
                int rgb = colors[index];
                int end = px + 1;
                while (end < 16 && index == portrait.tiles()[(end / 8) * 2 + py / 8].getPixel(end % 8, py % 8)) end++;
                MenuStyle.fill(font, x + 2 * px, y + 2 * py, 2 * (end - px), 2, PaletteDisplayColor.red(rgb),
                        PaletteDisplayColor.green(rgb), PaletteDisplayColor.blue(rgb), 1f);
                px = end - 1;
            }
        }
    }

    CompletableFuture<DonorLifeArt.Portrait> request(GameId game, CharacterKey character) {
        return portraits.computeIfAbsent(new Key(game, character), this::load);
    }

    private CompletableFuture<DonorLifeArt.Portrait> load(Key key) {
        if (!com.openggf.game.launch.DonationPlan.supplies(key.game(), key.character())) {
            return CompletableFuture.completedFuture(null);
        }
        var preview = preview(key.game());
        return CompletableFuture.supplyAsync(() -> {
            try {
                return preview.portraits().load(config, catalogue, key.character().persisted());
            } catch (IOException | RuntimeException unavailable) {
                LOG.fine("No team portrait for " + key + ": " + unavailable.getMessage());
            }
            return null;
        });
    }
}
