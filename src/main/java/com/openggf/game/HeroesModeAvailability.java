package com.openggf.game;

import com.openggf.game.launch.LaunchProfile;
import com.openggf.game.session.GameplayTeamBootstrap;
import com.openggf.i18n.UiMessages;

import java.util.Objects;

/**
 * Whether Heroes mode can be used with the game Settings is about. Heroes mode hands control
 * between team members, so it needs the sidekicks {@link GameplayTeamBootstrap#sidekicksAvailable}
 * admits: the game's own, or cross-game donation's.
 */
public final class HeroesModeAvailability {
    private HeroesModeAvailability() {
    }

    /** The Settings help for a game with no sidekick team, or null when it has one. */
    public static String unavailableReason(boolean sidekicksAvailable) {
        return sidekicksAvailable ? null : UiMessages.text("settings.heroes.needs_a_sidekick");
    }

    /** A running or suspended game: the bootstrap rule with its live donation state. */
    public static boolean runningGame(GameModule module) {
        return GameplayTeamBootstrap.sidekicksAvailable(module);
    }

    /**
     * A hub launch of {@code entry} with its saved Game Setup. {@code LaunchProfileApplier} turns
     * donation on for any Borrow from other than off ({@code LaunchProfileStore} already reads a
     * same-game donor as off), and the donor provider starts only on hosts that accept one.
     */
    public static boolean hubLaunch(MasterTitleScreen.GameEntry entry, LaunchProfile profile) {
        Objects.requireNonNull(entry, "entry");
        Objects.requireNonNull(profile, "profile");
        GameModule module = GameModuleRegistry.createStockModule(GameId.fromCode(entry.gameId));
        boolean donation = !"off".equals(profile.crossGameSource()) && module.supportsCrossGameHost();
        return GameplayTeamBootstrap.sidekicksAvailable(module, donation);
    }
}
