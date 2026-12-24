package com.openggf.tools.modsdk;

import com.openggf.StockMusicDomains;
import com.openggf.StockMusicDomains.Track;

import java.util.Locale;
import java.util.regex.Pattern;

/** Resolve the entire request before the scaffolder creates any output. */
record MusicStarterTarget(String game, Track track) {
    private static final Pattern SEPARATORS = Pattern.compile("[-_\\s]+");

    String lesson() {
        if (!track.equals(StockMusicDomains.defaultTrack(game))) return "music-packs.md";
        return switch (game) {
            case "s2" -> "quickstarts/emerald-hill-music.md";
            case "s3k" -> "quickstarts/music-pack.md";
            default -> "music-packs.md";
        };
    }

    static MusicStarterTarget resolve(String gameCode, String selector) {
        String game = gameCode == null ? "s2" : gameCode;
        if (selector == null) {
            return new MusicStarterTarget(game, StockMusicDomains.defaultTrack(game));
        }
        String name = normalize(selector);
        var targets = StockMusicDomains.tracks(game);
        // Prefer the stable catalogue key or manifest ID over a potentially ambiguous label.
        for (var track : targets) {
            if (Integer.toString(track.id()).equals(selector.strip()) || normalize(track.key()).equals(name)) {
                return new MusicStarterTarget(game, track);
            }
        }
        var matches = targets.stream().filter(track -> normalize(track.label()).equals(name)).toList();
        if (matches.size() == 1) return new MusicStarterTarget(game, matches.getFirst());
        throw new IllegalArgumentException((matches.isEmpty() ? "Unknown" : "Ambiguous")
                + " music track '" + selector + "' for " + game
                + ". Run ggfmod music-tracks --game " + game + " and choose a key or decimal ID.");
    }

    private static String normalize(String value) {
        return SEPARATORS.matcher(value.strip().toLowerCase(Locale.ROOT)).replaceAll(" ");
    }
}
