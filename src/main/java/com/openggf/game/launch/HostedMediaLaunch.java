package com.openggf.game.launch;

import com.openggf.configuration.SonicConfiguration;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.game.GameDataSource;
import com.openggf.game.GameId;
import com.openggf.game.GameModule;
import com.openggf.game.GameModuleRegistry;
import com.openggf.game.internal.DurableSaveHost;
import com.openggf.game.internal.HostedGameMedia;
import com.openggf.game.internal.MediaCheckProgress;

import java.io.IOException;
import java.nio.file.Path;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.logging.Logger;

/**
 * A player's launch of a stock game hosted from media other than a cartridge ROM
 * ({@link GameModuleRegistry.MediaKind#HOSTED_MEDIA}). The engine asks it before its ROM boot: when
 * the selected game is hosted, it opens and verifies the game's media through the module's {@link
 * HostedGameMedia} and keeps it open until the gameplay runtime is torn down. Only a campaign launch
 * attaches the game's durable saves ({@link DurableSaveHost}) to the save root.
 */
public final class HostedMediaLaunch implements AutoCloseable {
    private static final Logger LOGGER = Logger.getLogger(HostedMediaLaunch.class.getName());

    /** The opened game: its stock module and the session's data source. */
    public record Opened(GameModule module, GameDataSource source) { }

    private GameDataSource open;
    private SonicConfigurationService regionConfig;
    private String appliedRegion;

    /** The hosted game the configured game code names, or empty for a cartridge game or an unknown code. */
    public static Optional<GameId> hostedGame(String configuredGame) {
        if (configuredGame == null || configuredGame.isBlank()) return Optional.empty();
        GameId id;
        try {
            id = GameId.fromCode(configuredGame.trim().toLowerCase(Locale.ROOT));
        } catch (IllegalArgumentException unknown) {
            return Optional.empty();
        }
        return id != GameId.STANDALONE && GameModuleRegistry.mediaKind(id) == GameModuleRegistry.MediaKind.HOSTED_MEDIA
                ? Optional.of(id) : Optional.empty();
    }

    /**
     * Opens {@code game}'s configured media for a player's session; any media this launch still holds
     * is closed first.
     *
     * @throws IOException saying why the media was refused (missing, unreadable, another release)
     */
    public Opened open(GameId game, SonicConfigurationService config, Path saveRoot) throws IOException {
        return open(game, config, saveRoot, MediaCheckProgress.NONE);
    }

    /** {@link #open(GameId, SonicConfigurationService, Path)} showing the media check's progress. */
    public Opened open(GameId game, SonicConfigurationService config, Path saveRoot, MediaCheckProgress progress)
            throws IOException {
        Objects.requireNonNull(saveRoot, "saveRoot");
        Opened opened = openSession(game, config, progress, true);
        DurableSaveHost saves = opened.module().getGameService(DurableSaveHost.class);
        if (saves != null) saves.attachDurableSaves(saveRoot);
        return opened;
    }

    /** Open a fresh module with session-local progress for a non-saving run. */
    public Opened openSession(GameId game, SonicConfigurationService config) throws IOException {
        return openSession(game, config, MediaCheckProgress.NONE);
    }

    /** Keep media verification and progress reporting without attaching a durable save host. */
    public Opened openSession(GameId game, SonicConfigurationService config, MediaCheckProgress progress)
            throws IOException {
        return openSession(game, config, progress, false);
    }

    private Opened openSession(GameId game, SonicConfigurationService config, MediaCheckProgress progress,
                               boolean player) throws IOException {
        Objects.requireNonNull(config, "config");
        Objects.requireNonNull(progress, "progress");
        close();
        GameModule module = GameModuleRegistry.createStockModule(game);
        HostedGameMedia media = HostedGameMedia.of(module);
        if (media == null) throw new IOException(game + " registers no hosted media");
        progress.begin(media.displayName());
        GameDataSource source = player ? media.openForPlayer(config, progress)
                : media.openConfiguredMedia(config, progress);
        open = source;
        // Bind cadence only to an actual launch. Probes, donors and previews may open a
        // different disc during another game. Explicit session overrides belong to the caller.
        if (!config.hasSessionOverride(SonicConfiguration.REGION)) {
            media.videoRegion(source).ifPresent(region -> {
                appliedRegion = region.name();
                regionConfig = config;
                config.setSessionOverride(SonicConfiguration.REGION, appliedRegion);
            });
        }
        LOGGER.info("Opened " + media.displayName() + " from " + source.identity());
        return new Opened(module, source);
    }

    /** Closes the media of the last launch, if any. */
    @Override
    public void close() {
        GameDataSource held = open;
        open = null;
        if (regionConfig != null) {
            if (appliedRegion.equals(regionConfig.getString(SonicConfiguration.REGION))) {
                regionConfig.clearSessionOverride(SonicConfiguration.REGION);
            }
            regionConfig = null;
            appliedRegion = null;
        }
        if (held instanceof java.io.Closeable closeable) {
            try {
                closeable.close();
            } catch (IOException failure) {
                LOGGER.warning("Could not close hosted media: " + failure.getMessage());
            }
        }
    }
}
