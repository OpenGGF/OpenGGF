package com.openggf.game.workshop;

import com.openggf.configuration.SonicConfiguration;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.game.GameModule;
import com.openggf.game.GameId;
import com.openggf.game.coop.CoopSession;
import com.openggf.game.coop.CoopRoster;
import com.openggf.game.internal.CharacterPresentationModule;
import com.openggf.game.session.WorldSession;
import com.openggf.level.Palette;
import com.openggf.sprites.managers.SpriteManager;
import com.openggf.sprites.playable.AbstractPlayableSprite;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Optional;

/** Presentation-only view of the optional designs, in session seat order. */
public record WorkshopLaunch(GameId game, List<Optional<CharacterRecipe>> looks) {
    public WorkshopLaunch {
        looks = List.copyOf(looks);
        if (looks.isEmpty() || looks.size() > 4) throw new IllegalArgumentException("Expected one to four seats");
    }

    public static boolean enabled(SonicConfigurationService config) {
        return Boolean.getBoolean("openggf.characterWorkshop")
                && !config.getBoolean(SonicConfiguration.TEST_MODE_ENABLED);
    }

    public static CoopSession.Seat seat(CharacterRecipe design) throws IOException {
        return new CoopSession.Seat(design.moves().character().persisted(),
                design.hasUnavailableParts() ? null : new String(CharacterFile.encodeLook(design), StandardCharsets.UTF_8));
    }

    /** A recipe can only dress the chosen native body. It cannot select a body,
     * install a donor or make an otherwise playable session fail. */
    public static Optional<CharacterRecipe> read(CoopSession.Seat seat) {
        if (seat.look() == null || seat.donor() != null || !seat.key().isBuiltin()
                || !StandardCharsets.UTF_8.newEncoder().canEncode(seat.look())) return Optional.empty();
        try {
            var recipe = CharacterFile.decodeLook(seat.look().getBytes(StandardCharsets.UTF_8));
            if (!recipe.hasUnavailableParts() && recipe.moves().character().equals(seat.key())) return Optional.of(recipe);
        } catch (IOException refused) {
            // Keep this seat's ordinary art. Other seats are independent.
        }
        return Optional.empty();
    }

    public static GameModule present(CoopSession session, GameModule module) {
        return present(session, module, List.of());
    }

    public static GameModule present(CoopSession session, GameModule module, List<String> localNames) {
        return present(session.game(), session.seats(), module, localNames);
    }

    public static GameModule present(WorkshopSolo draft, GameModule module) {
        return present(draft.game(), List.of(draft.player()), module, List.of(draft.name()));
    }

    private static GameModule present(GameId game, List<CoopSession.Seat> seats, GameModule module,
                                      List<String> names) {
        if (seats.stream().noneMatch(seat -> seat.look() != null)) return module;
        var supported = module.getStockRunCharacters();
        var looks = new java.util.ArrayList<Optional<CharacterRecipe>>();
        for (var seat : seats) {
            int slot = looks.size();
            var recipe = supported.contains(seat.character()) ? read(seat) : Optional.<CharacterRecipe>empty();
            if (slot < names.size() && !names.get(slot).isBlank())
                recipe = recipe.map(value -> value.renamed(names.get(slot)));
            looks.add(recipe);
        }
        if (looks.stream().allMatch(Optional::isEmpty)) return module;
        return new CharacterPresentationModule(module, new WorkshopLaunch(game, looks));
    }

    @FunctionalInterface public interface BodyArt {
        void bind(int slot, AbstractPlayableSprite actor, CharacterRecipe recipe);
    }

    /** Art may be installed before the roster publishes its actor references. Match stable seat IDs. */
    public void forEachBody(WorldSession world, SpriteManager sprites, AbstractPlayableSprite main,
                            BodyArt art) {
        var roster = CoopRoster.from(world);
        if (roster == null) {
            if (looks.size() == 1) looks.getFirst()
                    .filter(design -> design.moves().character().equals(main.characterKey()))
                    .ifPresent(design -> art.bind(0, main, design));
            return;
        }
        if (roster.seats().size() != looks.size()) return;
        for (var seat : roster.seats()) {
            var design = looks.get(seat.slot()).orElse(null);
            if (design == null) continue;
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
