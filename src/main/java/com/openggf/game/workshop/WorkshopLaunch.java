package com.openggf.game.workshop;

import com.openggf.configuration.SonicConfiguration;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.game.CharacterKey;
import com.openggf.game.GameModule;
import com.openggf.game.GameId;
import com.openggf.game.GameplayLaunchTeam;
import com.openggf.game.coop.CoopLaunch;
import com.openggf.game.coop.CoopRoster;
import com.openggf.game.internal.CharacterPresentationModule;
import com.openggf.game.session.GameplayTeamBootstrap;
import com.openggf.game.session.WorldSession;
import com.openggf.level.Palette;
import com.openggf.sprites.managers.SpriteManager;
import com.openggf.sprites.playable.AbstractPlayableSprite;

import java.util.List;
import java.util.stream.Collectors;

/** Immutable choices moved from a single Workshop visit to its ordinary gameplay module. */
public record WorkshopLaunch(GameId game, List<CharacterRecipe> seats) {
    public WorkshopLaunch(List<CharacterRecipe> seats) { this(GameId.S2, seats); }

    public WorkshopLaunch {
        java.util.Objects.requireNonNull(game, "game");
        seats = List.copyOf(seats);
        if (seats.isEmpty() || seats.size() > 4) throw new IllegalArgumentException("Expected one to four designs");
    }

    public static boolean enabled(SonicConfigurationService config) {
        return Boolean.getBoolean("openggf.characterWorkshop")
                && !config.getBoolean(SonicConfiguration.TEST_MODE_ENABLED);
    }

    public GameplayLaunchTeam team() {
        return new GameplayLaunchTeam(seats.getFirst().moves().character(),
                seats.stream().skip(1).map(recipe -> recipe.moves().character()).toList());
    }

    /** Only the editor's Play action installs these overrides. The normal hub exit clears them. */
    public CoopLaunch prepare(SonicConfigurationService config) {
        var team = team();
        config.setSessionOverride(SonicConfiguration.MAIN_CHARACTER_CODE, team.main().persisted());
        config.setSessionOverride(SonicConfiguration.SIDEKICK_CHARACTER_CODE,
                team.sidekicks().stream().map(CharacterKey::persisted).collect(Collectors.joining(",")));
        return seats.size() == 1 ? null : new CoopLaunch(team, CoopLaunch.CameraRule.PACE);
    }

    /** Applied after co-op decoration, if present. No extra rewind state or player registration. */
    public GameModule decorate(GameModule module) {
        if (module.getGameId() != game || seats.stream().anyMatch(s ->
                !module.getStockRunCharacters().contains(s.moves().character().persisted()))) {
            throw new IllegalArgumentException("This game does not support the selected moves");
        }
        GameplayTeamBootstrap.requireExactTeam(module.getPlayableCharacterRegistry(), team());
        return new CharacterPresentationModule(module, this);
    }

    @FunctionalInterface public interface BodyArt {
        void bind(int slot, AbstractPlayableSprite actor, CharacterRecipe recipe);
    }

    /** Art may be installed before the roster publishes its actor references. Match stable seat IDs. */
    public void forEachBody(WorldSession world, SpriteManager sprites, AbstractPlayableSprite main,
                            BodyArt art) {
        var roster = CoopRoster.from(world);
        if (roster == null) {
            if (seats.size() == 1 && seats.getFirst().moves().character().equals(main.characterKey())) {
                art.bind(0, main, seats.getFirst());
            }
            return;
        }
        if (roster.seats().size() != seats.size()) return;
        for (var seat : roster.seats()) {
            var design = seats.get(seat.slot());
            if (seat.character().equals(design.moves().character())
                    && sprites.getSprite(seat.bodyCode()) instanceof AbstractPlayableSprite actor
                    && seat.character().equals(actor.characterKey())) {
                art.bind(seat.slot(), actor, design);
            }
        }
    }

    /** Compose a detached override line. The menu and real renderer use the same three-bit channels. */
    public static int paint(CharacterRecipe recipe, Palette output) {
        return paint(GameId.S2, recipe, output);
    }

    // Saved inks have the v1 order. Keep a bijection even for the spare green
    // in the three-shade host, so individual swatches always remain editable.
    private static final int[] THIRD = {0,15,4,3,2,5,1,12,13,14,10,11,6,7,8,9};

    public static int ink(GameId game, int saved) {
        return game == GameId.S3K ? THIRD[saved] : saved;
    }

    public static int paint(GameId game, CharacterRecipe recipe, Palette output) {
        int mask = 0;
        for (int slot = 1; slot <= 15; slot++) {
            int color = recipe.colors().get(slot - 1);
            if (color == CharacterRecipe.BASE) continue;
            output.getColor(ink(game, slot)).fromSegaFormat(((color >> 6) << 1) | (((color >> 3) & 7) << 5) | ((color & 7) << 9));
            mask |= 1 << ink(game, slot);
        }
        return mask;
    }
}
