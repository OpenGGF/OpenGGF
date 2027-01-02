package com.openggf.game.soniccd.media;

import com.openggf.configuration.SonicConfiguration;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.game.internal.MediaCheckProgress;
import com.openggf.game.soniccd.CdDiscDataSource;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.function.Function;
import java.util.logging.Logger;
import java.util.stream.Stream;

/** One music preference per player, resolved afresh against the discs available at each launch. */
final class CdSoundtrack {
    private static final Logger LOG = Logger.getLogger(CdSoundtrack.class.getName());
    private static final String CHECK_RECORD = "soniccd-soundtrack-check.json";

    private CdSoundtrack() { }

    static List<String> choices(Function<SonicConfiguration, String> settings) {
        var images = CdDiscLocator.soundtracks(CdDiscLocator.locateGame(settings), settings);
        // The content check admits one pressing per region. A CHD and its sheet are one choice.
        return Stream.concat(Stream.of("GAME"), images.stream().map(image -> image.variant().name())
                .distinct().sorted()).toList();
    }

    static CdDiscDataSource open(SonicConfigurationService config, Optional<Path> record,
                                 MediaCheckProgress progress) throws IOException {
        var found = CdDiscLocator.locate(config);
        Path game = found.disc().orElseThrow(() -> new IOException(found.detail()));
        String choice = config == null ? "GAME" : config.getString(SonicConfiguration.AUDIO_SONIC_CD_SOUNDTRACK);
        if ("GAME".equals(choice) || found.images().getFirst().variant().name().equals(choice)) {
            return CdHostedMedia.openForPlayer(game, record, progress);
        }
        List<CdDiscLocator.Image> candidates = CdDiscLocator.soundtracks(found, config::getString).stream()
                .filter(image -> image.variant().name().equals(choice)).toList();
        if (candidates.isEmpty()) return CdHostedMedia.openForPlayer(game, record, progress);

        // The game check is mandatory. An optional disc cannot replace it or evict its cached check.
        CdDiscDataSource source = CdHostedMedia.openForPlayer(game, record, f -> progress.checked(f / 2));
        try {
            var musicRecord = record.map(path -> path.resolveSibling(CHECK_RECORD));
            for (int i = 0; i < candidates.size(); i++) {
                var candidate = candidates.get(i);
                int index = i;
                try {
                    var music = CdHostedMedia.openForPlayer(candidate.path(), musicRecord, f -> {
                        // Scaling the last fraction below 1 can round it up to 1. Report completion
                        // once, after ownership transfers or fallback is settled.
                        double overall = 0.5 + (index + f) / (2 * candidates.size());
                        if (overall < 1) progress.checked(overall);
                    });
                    // It could have been replaced between discovery and opening.
                    if (music.variant() == candidate.variant()) {
                        source.attachSoundtrack(music);
                        break;
                    }
                    music.close();
                } catch (IOException unavailable) {
                    if (Thread.currentThread().isInterrupted()) throw unavailable;
                    LOG.warning("Skipping unavailable Sonic CD soundtrack: " + unavailable.getMessage());
                }
            }
            progress.checked(1);
            return source;
        } catch (IOException | RuntimeException failure) {
            try { source.close(); } catch (IOException closeFailure) { failure.addSuppressed(closeFailure); }
            throw failure;
        }
    }
}
