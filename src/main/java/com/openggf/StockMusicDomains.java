package com.openggf;

import com.openggf.catalog.StockGameCatalog;
import com.openggf.game.sonic1.audio.Sonic1Music;
import com.openggf.game.sonic2.audio.Sonic2Music;
import com.openggf.game.sonic3k.audio.Sonic3kMusic;
import com.openggf.game.soniccd.audio.SonicCdAudioProfile;

import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/** Composition-root stock music targets shared by packed validation and creator tools. */
public final class StockMusicDomains {
    public record Track(int id, String key, String label) { }

    // Keep the other games (particularly CD's command table) lazy during validation.
    private static final ConcurrentHashMap<String, Domain> DOMAINS = new ConcurrentHashMap<>();

    private record Domain(List<Track> tracks, Set<Integer> ids, Track firstStage) {
        static Domain of(Stream<Track> entries, int firstStageId) {
            var tracks = entries.sorted(Comparator.comparingInt(Track::id)).toList();
            var ids = tracks.stream().map(Track::id).collect(Collectors.toUnmodifiableSet());
            var first = tracks.stream().filter(t -> t.id() == firstStageId).findFirst().orElseThrow();
            return new Domain(tracks, ids, first);
        }
    }

    private StockMusicDomains() { }

    public static boolean containsSupported(String gameCode, int musicId) {
        return StockGameCatalog.isStockCode(gameCode) && domain(gameCode).ids().contains(musicId);
    }

    public static List<Track> tracks(String gameCode) {
        return domain(gameCode).tracks();
    }

    public static Track defaultTrack(String gameCode) {
        return domain(gameCode).firstStage();
    }

    private static Domain domain(String gameCode) {
        return DOMAINS.computeIfAbsent(gameCode, game -> switch (game) {
            case "s1" -> Domain.of(Arrays.stream(Sonic1Music.values())
                    .map(m -> new Track(m.id, m.name(), m.displayName)), Sonic1Music.GHZ.id);
            case "s2" -> Domain.of(Arrays.stream(Sonic2Music.values())
                    .map(m -> new Track(m.id, m.name(), m.displayName)), Sonic2Music.EMERALD_HILL.id);
            case "s3k" -> Domain.of(Arrays.stream(Sonic3kMusic.values())
                    .map(m -> new Track(m.id, m.name(), m.displayName)), Sonic3kMusic.AIZ1.id);
            // SCMD_R1AMUS (Palmtree Panic Present) in subcpu-audio-commands.tsv.
            case "scd" -> Domain.of(SonicCdAudioProfile.nativeSounds().music().stream()
                    .map(m -> new Track(m.soundId(), m.name(), m.title())), 0x0F);
            default -> throw new IllegalArgumentException("Unknown game '" + game + "'. Choose "
                    + String.join(", ", StockGameCatalog.stockCodes()));
        });
    }
}
