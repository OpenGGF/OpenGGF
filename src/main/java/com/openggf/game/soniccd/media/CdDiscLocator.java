package com.openggf.game.soniccd.media;

import com.openggf.game.internal.HostedGameMedia;
import com.openggf.game.internal.HostedGameMedia.MediaKind;

import com.openggf.configuration.ConfigurationPersistence;
import com.openggf.configuration.SonicConfiguration;
import com.openggf.configuration.SonicConfigurationService;
import com.openggf.data.cd.ChdDiscImage;
import com.openggf.data.cd.DiscImage;
import com.openggf.data.cd.DiscTrack;
import com.openggf.game.soniccd.CdReleaseVariant;
import com.openggf.i18n.UiMessages;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Stream;

/**
 * Finds the user's Sonic CD disc image: a {@code .cue} sheet with its track files, or a lossless CHD
 * ({@code .chd}, MAME chdman v5) of the same disc. The disc is
 * identified by content, as the ROM catalogue identifies cartridge images: the CHD's raw-data digest
 * for the known USA layout, or the Sega CD header of the data track.
 *
 * <p>Where it looks, first match wins: the {@value CdHostedMedia#MEDIA_ROOT_PROPERTY} system property (tests
 * and tools: {@code <root>/USA/<disc>.cue} or {@code .chd}); the {@value CdHostedMedia#DISC_PATH_PROPERTY} system
 * property (tests and tools: the sheet or CHD itself); the {@code roms.soniccd} key ({@code SONIC_CD_DISC}:
 * the sheet's or CHD's path, relative to the active config file); when that is blank, the ROM folder
 * ({@code roms.directory}, default the config directory) and its sub-folders two levels down, CUE sheets before
 * CHDs. A named image that
 * is not the USA disc is refused, not replaced by the folder search. Probing parses the layout and,
 * if necessary, reads 512 bytes from the data track. Whole-disc verification happens when the game opens it
 * ({@link CdHostedMedia}).
 *
 * <p>Every detail shown to the player is a complete catalog message in the UI language; paths, file
 * names, configuration keys, counts and read errors are exact arguments, never translated or parsed.
 */
public final class CdDiscLocator {
    /** Sub-folder depth searched under the ROM folder. */
    private static final int SCAN_DEPTH = 2;
    /** Sonic CD's track count: one data track and 34 audio tracks. */
    static final int TRACKS = 35;

    /** What was found: the USA disc's sheet or CHD (its path as detail), or why there is none. */
    public record Result(Optional<Path> disc, String detail) {
        public boolean found() { return disc.isPresent(); }
    }

    /** Raw-data digest of the original USA CHD layout. Other supported layouts use the data header. */
    private static final String USA_CHD_RAW_SHA1 = "8bcf26f53545dcd560ac9fd8db91766b977f1efd";

    // CUE sheets before CHDs, so a folder holding both forms keeps using the sheet.
    private static final Comparator<Path> DISC_ORDER = Comparator
            .comparing((Path p) -> p.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".chd"))
            .thenComparing(Path::toString, String.CASE_INSENSITIVE_ORDER);

    private CdDiscLocator() { }

    /** Locates the USA disc under the configured places; never throws for a missing or foreign disc. */
    public static Result locate(SonicConfigurationService config) {
        String root = System.getProperty(CdHostedMedia.MEDIA_ROOT_PROPERTY);
        String where = "-D" + (root != null && !root.isBlank() ? CdHostedMedia.MEDIA_ROOT_PROPERTY
                : CdHostedMedia.DISC_PATH_PROPERTY);
        try {
            Optional<Path> named = CdHostedMedia.propertyDisc();
            // A named disc that is not the USA one is refused, never replaced by roms.soniccd or the folder search.
            if (named.isPresent()) return identify(List.of(named.get()), where);
        } catch (IOException missing) {
            return new Result(Optional.empty(), missing.getMessage());
        }
        String configured = config == null ? null : config.getString(SonicConfiguration.SONIC_CD_DISC);
        if (configured != null && !configured.isBlank()) {
            // roms.soniccd names the sheet or CHD itself, as roms.sonic1/2/3k name an image: resolved against the
            // config directory, and refused (never replaced by the folder search) when it is not the USA disc.
            Path disc = ConfigurationPersistence.configDirectory(config).resolve(configured.trim()).normalize();
            if (!Files.isRegularFile(disc)) {
                return new Result(Optional.empty(), UiMessages.text("menu.soniccd.disc.config_not_a_file",
                        Map.of("path", disc.toString())));
            }
            return identify(List.of(disc), "roms.soniccd");
        }
        Path folder = romFolder(config);
        if (!Files.isDirectory(folder)) {
            return new Result(Optional.empty(), UiMessages.text("menu.soniccd.disc.rom_folder_missing",
                    Map.of("folder", folder.toString())));
        }
        return identify(discsUnder(folder), folder.toString());
    }

    /** The folder the cartridge ROM scan uses: {@code roms.directory}, resolved against the active config file. */
    static Path romFolder(SonicConfigurationService config) {
        Path base = config == null ? workingDirectory() : ConfigurationPersistence.configDirectory(config);
        String directory = config == null ? null : config.getString(SonicConfiguration.ROMS_DIRECTORY);
        Path path = Path.of(directory == null || directory.isBlank() ? "." : directory);
        return (path.isAbsolute() ? path : base.resolve(path)).normalize();
    }

    /** The working directory as RomLocationResolver reads it: user.dir when it is set. */
    static Path workingDirectory() {
        String userDirectory = System.getProperty("user.dir");
        return (userDirectory == null || userDirectory.isBlank() ? Path.of("") : Path.of(userDirectory))
                .toAbsolutePath().normalize();
    }

    /** True for the image files the scan probes: CUE sheets and CHDs. */
    static boolean isDiscImageName(Path path) {
        if (path.getFileName() == null) return false;
        String name = path.getFileName().toString().toLowerCase(Locale.ROOT);
        return name.endsWith(".cue") || name.endsWith(".chd");
    }

    private static List<Path> discsUnder(Path folder) {
        List<Path> cues = new ArrayList<>();
        try (Stream<Path> walk = Files.walk(folder, SCAN_DEPTH + 1)) {
            walk.filter(CdDiscLocator::isDiscImageName)
                    .filter(Files::isRegularFile)
                    .filter(p -> !hidden(folder, p))
                    .sorted(DISC_ORDER)
                    .forEach(cues::add);
        } catch (IOException | java.io.UncheckedIOException unreadable) {
            // An unreadable sub-folder ends the walk; what was listed so far is still probed.
        }
        return cues;
    }

    private static boolean hidden(Path root, Path cue) {
        for (Path part : root.relativize(cue)) if (part.toString().startsWith(".")) return true;
        return false;
    }

    /** The first image whose data track carries the USA header, else the reason none qualifies. */
    private static Result identify(List<Path> cues, String where) {
        List<String> seen = new ArrayList<>();
        for (Path cue : cues) {
            Probe probe = probe(cue);
            if (probe.matchesUsa()) {
                return new Result(Optional.of(cue), cue.toString());
            }
            if (probe.variant() != null || probe.problem() != null) seen.add(probe.describe(cue));
        }
        if (seen.isEmpty()) {
            return new Result(Optional.empty(), UiMessages.text("menu.soniccd.disc.not_found", Map.of("where", where)));
        }
        // Each finding is a complete sentence; the closing sentence names the supported release.
        seen.add(UiMessages.text("menu.soniccd.disc.usa_only"));
        return new Result(Optional.empty(), String.join(" ", seen));
    }

    /** Why a probed image cannot be played, with its exact facts. */
    sealed interface Problem {
        /** A Sonic CD disc whose layout lists {@code tracks} of the {@value #TRACKS} tracks. */
        record MissingTracks(int tracks) implements Problem { }
        /** The image could not be opened or decoded; {@code reason} is the exact read error. */
        record Unreadable(String reason) implements Problem { }
    }

    /** One sheet's header agreement and track shape; {@code variant} is null for a disc that is not Sonic CD. */
    record Probe(CdReleaseVariant variant, Problem problem) {
        boolean matchesUsa() { return variant == CdReleaseVariant.USA && problem == null; }

        /** One complete sentence about the image, in the UI language. */
        String describe(Path cue) {
            String name = cue.getFileName().toString();
            return switch (problem) {
                case Problem.MissingTracks missing -> UiMessages.text("menu.soniccd.disc.image_missing_tracks",
                        Map.of("file", name, "found", String.valueOf(missing.tracks()), "total", String.valueOf(TRACKS)));
                case Problem.Unreadable unreadable -> UiMessages.text("menu.soniccd.disc.image_unreadable",
                        Map.of("file", name, "reason", unreadable.reason()));
                case null -> UiMessages.text("menu.soniccd.disc.image_release",
                        Map.of("file", name, "release", variant.name()));
            };
        }
    }

    /**
     * Classifies one user-chosen {@code .cue} or {@code .chd} for the setup guide with the same probe the
     * folder search uses (layout and the data track's header; nothing is hashed). The detail is the exact
     * diagnostic the search would report.
     */
    public static HostedGameMedia.Inspection inspect(Path image) {
        Path absolute = image.toAbsolutePath().normalize();
        Probe probe = probe(absolute);
        if (probe.variant() == CdReleaseVariant.USA && probe.problem() == null)
            return new HostedGameMedia.Inspection(MediaKind.READY, absolute.toString());
        if (probe.variant() != null && probe.problem() != null)
            return new HostedGameMedia.Inspection(MediaKind.INCOMPLETE, probe.describe(absolute));
        if (probe.variant() != null)
            return new HostedGameMedia.Inspection(MediaKind.OTHER_RELEASE,
                    probe.describe(absolute) + " " + UiMessages.text("menu.soniccd.disc.usa_only"));
        if (probe.problem() != null)
            return new HostedGameMedia.Inspection(MediaKind.UNREADABLE, probe.describe(absolute));
        return new HostedGameMedia.Inspection(MediaKind.NOT_THIS_GAME, "");
    }

    /** True for the files {@link #inspect} looks at: CUE sheets and CHDs, by name. */
    public static boolean candidate(Path path) {
        return isDiscImageName(path);
    }

    static Probe probe(Path cue) {
        try (DiscImage disc = DiscImage.open(cue)) {
            List<DiscTrack> data = disc.tracks().stream().filter(t -> t.mode().isMode1()).toList();
            if (data.size() != 1) return new Probe(null, null);
            if (disc.tracks().size() == TRACKS && disc instanceof ChdDiscImage chd
                    && USA_CHD_RAW_SHA1.equals(chd.rawDataSha1Hex())) {
                return new Probe(CdReleaseVariant.USA, null);
            }
            CdDiscHeader header = CdDiscHeader.parse(disc.readMode1Bytes(data.getFirst().number(), 0, 0x200));
            CdReleaseVariant variant = header.observedVariant().orElse(null);
            if (variant == null) return new Probe(null, null);
            if (disc.tracks().size() != TRACKS) {
                return new Probe(variant, new Problem.MissingTracks(disc.tracks().size()));
            }
            return new Probe(variant, null);
        } catch (IOException unreadable) {
            // An image whose track files are missing, truncated or malformed is reported only when no USA
            // disc is found, so a damaged Sonic CD image is named rather than silently ignored.
            return new Probe(null, new Problem.Unreadable(String.valueOf(unreadable.getMessage())));
        }
    }
}
