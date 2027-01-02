package com.openggf.game.achievements;

import com.openggf.i18n.UiMessages;

/** File keys stand on their own so reordering the checklist never changes anyone's progress. */
public enum Achievement {
    SHIELD("shield"),
    SHOES("shoes"),
    HUNDRED("hundred"),
    FINISH("finish"),
    BANK("bank");

    final String key;

    Achievement(String key) {
        this.key = key;
    }

    public String goal() {
        return switch (this) {
            case SHIELD -> UiMessages.text("achievements.shield");
            case SHOES -> UiMessages.text("achievements.shoes");
            case HUNDRED -> UiMessages.text("achievements.hundred");
            case FINISH -> UiMessages.text("achievements.finish");
            case BANK -> UiMessages.text("achievements.bank");
        };
    }
}
