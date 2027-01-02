package com.openggf.game.internal;

import com.openggf.level.objects.ObjectServices;

/** Stage rules for the ordinary shield and trailing invincibility stars. */
public interface PowerUpDisplayOverride {
    boolean displacedByTimeTravel();
    boolean highPriority();
    boolean shieldHasSetupTick();

    static PowerUpDisplayOverride find(ObjectServices services) {
        var module = services != null ? services.gameModule() : null;
        return module != null ? module.getGameService(PowerUpDisplayOverride.class) : null;
    }

    static boolean starsHidden(ObjectServices services) {
        var display = find(services);
        return display != null && display.displacedByTimeTravel();
    }
}
