package com.openggf.game;

import com.openggf.game.workshop.CharacterRecipe;
import com.openggf.game.workshop.CharacterRecipe.Moves;
import com.openggf.i18n.UiMessages;

/** Saved v1 ink order. The first chip edits a ramp, never the transparent palette slot. */
final class WorkshopColours {
    private WorkshopColours() {}

    static int source(Moves moves, int chip) {
        if (chip != 0) return chip;
        return moves == Moves.TAILS ? 15 : 3;
    }

    static String label(Moves moves, int chip) {
        boolean tails = moves == Moves.TAILS;
        return switch (chip) {
            case 0 -> UiMessages.text("workshop.fur_group");
            case 1 -> UiMessages.text("workshop.eyes");
            case 2, 3, 4, 5 -> tails ? UiMessages.text("workshop.unused") : switch (chip) {
                case 2 -> UiMessages.text("workshop.fur_dark");
                case 3 -> UiMessages.text("workshop.fur");
                case 4 -> UiMessages.text("workshop.fur_light");
                default -> UiMessages.text("workshop.fur_shine");
            };
            case 6 -> tails ? UiMessages.text("workshop.tail_white") : UiMessages.text("workshop.white");
            case 7 -> UiMessages.text("workshop.glove_light");
            case 8 -> UiMessages.text("workshop.glove_mid");
            case 9 -> UiMessages.text("workshop.glove_dark");
            case 10 -> tails ? UiMessages.text("workshop.roll") : UiMessages.text("workshop.skin");
            case 11 -> tails ? UiMessages.text("workshop.fur_trim") : UiMessages.text("workshop.skin_dark");
            case 12 -> UiMessages.text("workshop.shoe");
            case 13 -> UiMessages.text("workshop.shoe_dark");
            case 14 -> tails ? UiMessages.text("workshop.fur_light") : UiMessages.text("workshop.buckle");
            case 15 -> tails ? UiMessages.text("workshop.fur") : UiMessages.text("workshop.buckle_dark");
            default -> throw new IllegalArgumentException("Unknown swatch");
        };
    }

    static CharacterRecipe paint(CharacterRecipe design, int chip, int colour) {
        return paint(GameId.S2, design, chip, colour);
    }

    static CharacterRecipe paint(GameId game, CharacterRecipe design, int chip, int colour) {
        if (chip != 0) return design.painted(chip, colour);
        // Avoid the shared shoe shadow (13) on the fox. The editable ramp is saved as ordinary v1 inks.
        if (design.moves() == Moves.TAILS) {
            return design.painted(11, shade(colour, -3)).painted(15, colour)
                    .painted(14, shade(colour, 2)).painted(10, shade(colour, 4));
        }
        var ramp = design.painted(2, shade(colour, -3)).painted(3, colour).painted(4, shade(colour, 2));
        return game == GameId.S3K ? ramp : ramp.painted(5, shade(colour, 4));
    }

    private static int shade(int rgb, int amount) {
        if (rgb == CharacterRecipe.BASE) return rgb;
        int result = 0;
        for (int shift = 0; shift <= 6; shift += 3) {
            int c = rgb >> shift & 7;
            int target = amount < 0 ? 0 : 7;
            result |= (c * (7 - Math.abs(amount)) + target * Math.abs(amount) + 3) / 7 << shift;
        }
        return result;
    }
}
