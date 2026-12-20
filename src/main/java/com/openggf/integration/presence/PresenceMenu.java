package com.openggf.integration.presence;

import java.util.Locale;

/** Which non-gameplay screen the player is on; the formatter turns it into catalog text. */
public enum PresenceMenu {
    MASTER_TITLE, TITLE_SCREEN, LEVEL_SELECT, DATA_SELECT, BLUE_SPHERES, MOD_SCENE, LEGAL_DISCLAIMER, EDITOR, CREDITS,
    TRY_AGAIN, ENDING;

    /** The stable select key used by the presence messages. */
    public String code() {
        return name().toLowerCase(Locale.ROOT);
    }
}
