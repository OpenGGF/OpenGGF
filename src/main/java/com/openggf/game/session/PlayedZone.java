package com.openggf.game.session;

import com.openggf.game.GameMode;
import com.openggf.game.ZoneKey;

/**
 * Whose zone is being played. The world keeps its last zone while a title, a menu or an ending is
 * shown, so the zone alone does not say whether the content of the mod that made it still applies.
 */
public final class PlayedZone {
    private PlayedZone() { }

    /** A zone counts as played from its load on, up to the next title, menu or ending. */
    public static void modeChanged(GameMode mode) {
        var world = SessionManager.getCurrentWorldSession(); // Also the world of a suspended game.
        if (world == null) return;
        world.zonePlayed = switch (mode) {
            case LEVEL, TITLE_CARD, SPECIAL_STAGE, SPECIAL_STAGE_RESULTS, BONUS_STAGE, CONTINUE_SCREEN -> true;
            default -> false;
        };
    }

    /** The mod that owns the zone being played or loaded, or null in the stock game. */
    public static String owner() {
        var world = SessionManager.getCurrentWorldSession();
        if (world == null || !world.zonePlayed) return null;
        return owner(world, world.getCurrentZone());
    }

    /** One-based campaign act number while playing, or zero outside the level session. */
    public static int actNumber() {
        var world = SessionManager.getCurrentWorldSession();
        return world != null && world.zonePlayed ? world.getCurrentAct() + 1 : 0;
    }

    /** The mod whose last zone was just played to its end, or null elsewhere and after a stock zone. */
    public static String finishedOwner() {
        var world = SessionManager.getCurrentWorldSession();
        if (world == null) return null;
        var zones = world.getGameModule().getZoneRegistry();
        return zones != null && world.getCurrentZone() >= zones.getZoneCount() ? owner(world, world.zoneBefore) : null;
    }

    private static String owner(WorldSession world, int zone) {
        var zones = world.getGameModule().getZoneRegistry(); // One past the last zone stands for the credits.
        return zones != null && zone >= 0 && zone < zones.getZoneCount()
                && zones.zoneKey(zone) instanceof ZoneKey.Mod key ? key.ownerModId() : null;
    }
}
