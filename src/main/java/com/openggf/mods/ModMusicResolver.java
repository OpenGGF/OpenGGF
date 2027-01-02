package com.openggf.mods;

import com.openggf.catalog.StockGameCatalog;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/** Read-only resolver over an open {@link PreparedModMusic} session lease. */
public final class ModMusicResolver {
    public static final ModMusicResolver EMPTY = new ModMusicResolver(PreparedModMusic.permanentEmpty());
    private final PreparedModMusic music;

    private ModMusicResolver(PreparedModMusic music) {
        this.music = Objects.requireNonNull(music, "music");
    }

    public static ModMusicResolver from(PreparedModMusic music) {
        return new ModMusicResolver(music);
    }

    /** The override that applies in the stock game. */
    public Optional<ResolvedMusic> resolveStockOverride(String gameCode, int musicId) {
        return resolveStockOverride(gameCode, musicId, null);
    }

    /** The override that applies while a zone of {@code playedOwner} is played; null for a stock zone. */
    public Optional<ResolvedMusic> resolveStockOverride(String gameCode, int musicId, String playedOwner) {
        Objects.requireNonNull(gameCode, "gameCode");
        if (!StockGameCatalog.isStockCode(gameCode)) {
            throw new IllegalArgumentException("Game code must be one of " + String.join(", ", StockGameCatalog.stockCodes()));
        }
        if (musicId < 0) throw new IllegalArgumentException("Music id must be nonnegative");
        return Optional.ofNullable(music.resolveStockOverride(gameCode, musicId, playedOwner));
    }

    public Optional<PreparedTrack> resolve(TrackKey key) {
        return Optional.ofNullable(music.resolve(Objects.requireNonNull(key, "key")));
    }

    /** Metadata of actual prepared publication; obtaining it never starts playback. */
    public record OverrideReport(List<PreparedModMusic.OverrideTarget> tracks,
                                 List<PreparedModMusic.EffectConflict> effects) {
        public OverrideReport {
            tracks = List.copyOf(tracks);
            effects = List.copyOf(effects);
        }
    }

    public OverrideReport overrideReport() {
        return new OverrideReport(music.overrideReport(), music.effectConflicts());
    }
}
