package com.openggf.level;

import com.openggf.i18n.UiMessages;

/** Expected admission failure carried through synchronous and resumable level-load cleanup. */
public final class TeamArtCapacityRejection extends RuntimeException {
    TeamArtCapacityRejection(String detail) {
        super("Selected team exceeds character art capacity: " + detail);
    }

    public String playerMessage() {
        return UiMessages.text("hub.team_art_capacity.detail");
    }
}
