package com.openggf.game;

import com.openggf.game.workshop.CharacterRecipe;
import com.openggf.game.workshop.CharacterRecipe.Slot;
import com.openggf.i18n.UiMessages;

/** Each row changes just one slot. Unknown references survive until explicitly replaced. */
enum WorkshopOutfit {
    SHOES(Slot.SHOES, "comet"), HEAD(Slot.HEAD, "lynx", "rook"),
    BODY(Slot.BODY, "jacket"), NECK(Slot.NECK, "scarf");

    private final Slot slot;
    private final String[] options;

    WorkshopOutfit(Slot slot, String... options) {
        this.slot = slot;
        this.options = options;
    }

    CharacterRecipe cycle(CharacterRecipe current, int direction) {
        int index = java.util.Arrays.asList(options).indexOf(current.equipped(slot)) + 1;
        int next = Math.floorMod(index + direction, options.length + 1);
        return current.wearing(slot, next == 0 ? null : options[next - 1]);
    }

    String label(CharacterRecipe current) {
        String name = switch (this) {
            case SHOES -> UiMessages.text("workshop.footwear");
            case HEAD -> UiMessages.text("workshop.head");
            case BODY -> UiMessages.text("workshop.body");
            case NECK -> UiMessages.text("workshop.neck");
        };
        String selected = switch (current.equipped(slot)) {
            case null -> UiMessages.text("workshop.original");
            case "lynx" -> UiMessages.text("workshop.lynx");
            case "rook" -> UiMessages.text("workshop.rook");
            case "comet" -> UiMessages.text("workshop.comet");
            case "jacket" -> UiMessages.text("workshop.jacket");
            case "scarf" -> UiMessages.text("workshop.scarf");
            default -> throw new IllegalStateException();
        };
        return name + "   " + selected;
    }
}
