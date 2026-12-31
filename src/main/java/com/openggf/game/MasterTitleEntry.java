package com.openggf.game;

import java.util.Objects;
import java.util.Set;

/** Immutable master-title selection model for stock, hosted-media and standalone games, and a suspended one. */
public sealed interface MasterTitleEntry
        permits MasterTitleEntry.Stock, MasterTitleEntry.Hosted, MasterTitleEntry.ModCard,
        MasterTitleEntry.Suspended, MasterTitleEntry.Library {
    String displayName();
    String menuLabel();
    String gameId();

    default boolean standalone() { return this instanceof Standalone; }

    record Stock(MasterTitleScreen.GameEntry game) implements MasterTitleEntry {
        public Stock { Objects.requireNonNull(game, "game"); }
        @Override public String displayName() { return game.displayName; }
        @Override public String menuLabel() { return game.menuLabel; }
        @Override public String gameId() { return game.gameId; }
    }

    /**
     * A stock game hosted from media other than a cartridge ROM ({@link GameModuleRegistry.MediaKind#HOSTED_MEDIA}):
     * its module finds and opens the media ({@link com.openggf.game.internal.HostedGameMedia}). Its media service
     * supplies the preview and music. Its Setup profile supplies the launch team and donor.
     */
    record Hosted(GameId game, String displayName, String menuLabel) implements MasterTitleEntry {
        public Hosted {
            Objects.requireNonNull(game, "game");
            Objects.requireNonNull(displayName, "displayName");
            Objects.requireNonNull(menuLabel, "menuLabel");
        }

        /** The entry for a hosted stock game, named by its media service. */
        public static Hosted of(GameId game) {
            var media = GameModuleRegistry.hostedMedia(game);
            return new Hosted(game, media.displayName(), media.menuLabel());
        }

        @Override public String gameId() { return game.code(); }
    }

    sealed interface ModCard extends MasterTitleEntry permits ModGame, Standalone {
        String owner();
        @Override default String menuLabel() { return displayName(); }
        @Override default String gameId() { return owner(); }
    }

    /** An empty leader set means the scene supplies its own team. */
    record ModGame(String owner, String displayName, String baseGame, boolean titleScene,
                   Set<String> hostLeaders) implements ModCard {
        public ModGame {
            hostLeaders = Set.copyOf(hostLeaders);
            owner = ModKeySyntax.requireManifestId(owner);
            Objects.requireNonNull(displayName, "displayName");
            if (!"any".equals(baseGame)) MasterTitleScreen.GameEntry.fromGameId(baseGame);
        }
    }

    record Library() implements MasterTitleEntry {
        @Override public String displayName() {
            return com.openggf.i18n.UiMessages.text("hub.library.title");
        }
        @Override public String menuLabel() { return displayName(); }
        @Override public String gameId() { return ""; }
    }

    record Standalone(String owner, String displayName, boolean continueAvailable) implements ModCard {
        public Standalone {
            owner = ModKeySyntax.requireManifestId(owner);
            if (displayName == null || displayName.isBlank()) {
                throw new IllegalArgumentException("Standalone display name is required");
            }
        }
    }

    /**
     * A cartridge or hosted game left with a held Escape and kept in memory. Its card sits first on the shelf
     * and resumes the game; it is never launched, so it has no {@link Launch}. {@code inLevel}
     * says it was paused in a level, where a new aspect can take effect on resume.
     */
    record Suspended(MasterTitleEntry game, String location, boolean inLevel, ModGame mod) implements MasterTitleEntry {
        public Suspended(MasterTitleEntry game, String location, boolean inLevel) {
            this(game, location, inLevel, null);
        }

        public Suspended {
            Objects.requireNonNull(game, "game");
            if (!(game instanceof Stock) && !(game instanceof Hosted)) {
                throw new IllegalArgumentException("Only cartridge or hosted games can be suspended");
            }
            location = location == null ? "" : location;
        }
        // The launching card supplies the name. Game Setup and live settings use the running game.
        MasterTitleEntry labelSource() { return mod == null ? game : mod; }
        @Override public String displayName() { return labelSource().displayName(); }
        @Override public String menuLabel() { return labelSource().menuLabel(); }
        @Override public String gameId() { return game.gameId(); }
    }

    enum Action { NEW_GAME, CONTINUE }

    record Launch(MasterTitleEntry entry, Action action) {
        public Launch {
            Objects.requireNonNull(entry, "entry");
            Objects.requireNonNull(action, "action");
            if (entry instanceof Standalone standalone
                    && action == Action.CONTINUE && !standalone.continueAvailable()) {
                throw new IllegalArgumentException("Continue is unavailable for this standalone entry");
            }
        }
    }
}
