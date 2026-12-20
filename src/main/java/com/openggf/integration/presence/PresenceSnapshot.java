package com.openggf.integration.presence;

import com.openggf.game.StageVisit;

import java.util.Objects;

/**
 * What the player is doing, as facts: a menu screen, or a game with its zone and act, or a stage
 * ({@code stage}, which then replaces the zone). Names of games, zones and characters are proper names.
 */
public record PresenceSnapshot(
        PresenceMode mode,
        PresenceMenu screen,
        String gameName,
        String zoneName,
        StageVisit stage,
        Integer actNumber,
        String teamName,
        String displayTime,
        long timerFrames) {

    public PresenceSnapshot {
        Objects.requireNonNull(mode, "mode");
    }

    public static PresenceSnapshot menu() {
        return menu(null, null);
    }

    public static PresenceSnapshot menu(PresenceMenu menu, String gameName) {
        return new PresenceSnapshot(PresenceMode.MENU, menu, gameName,
                null, null, null, null, null, 0);
    }

    public static PresenceSnapshot gameplay(String gameName,
                                            String zoneName,
                                            Integer actNumber,
                                            String teamName,
                                            String displayTime,
                                            long timerFrames) {
        return new PresenceSnapshot(PresenceMode.GAMEPLAY, null, gameName, zoneName, null,
                actNumber, teamName, displayTime, timerFrames);
    }

    /** Stage names share the zone privacy setting. The level's act and clock do not apply. */
    public static PresenceSnapshot stage(String gameName, StageVisit stage, String teamName) {
        return new PresenceSnapshot(PresenceMode.GAMEPLAY, null, gameName, null, stage, null, teamName, null, 0);
    }

    public boolean sameExceptTimer(PresenceSnapshot other) {
        if (other == null) {
            return false;
        }
        return mode == other.mode
                && screen == other.screen
                && Objects.equals(gameName, other.gameName)
                && Objects.equals(zoneName, other.zoneName)
                && Objects.equals(stage, other.stage)
                && Objects.equals(actNumber, other.actNumber)
                && Objects.equals(teamName, other.teamName);
    }
}
