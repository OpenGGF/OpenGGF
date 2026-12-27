// Copyright (C) 2026 OpenGGF contributors. GPL-2.0-or-later, see LICENSE.
package willitrun.host;

import java.io.File;
import java.io.IOException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/** Looks for the player's Doom WADs. Main files only: an add-on needs one of these to work with. */
final class WadFinder {
    /** Far more than any of these games; stops a wrongly named file from filling the memory. */
    private static final long SIZE_LIMIT = 256L << 20;

    record Found(Path path, String title) { }

    private final Path working;
    private final List<Path> places = new ArrayList<>();

    /**
     * @param working where OpenGGF runs, which is where the player's ROMs are
     * @param system the shared folders to try last
     */
    WadFinder(Path working, Map<String, String> environment, List<Path> system) {
        this.working = working;
        places.add(working);
        places.add(working.resolve("mods"));
        add(environment.get("DOOMWADDIR"));
        String search = environment.get("DOOMWADPATH");
        if (search != null) for (String place : search.split(File.pathSeparator)) add(place);
        places.addAll(system);
    }

    static WadFinder onThisComputer() {
        // As OpenGGF finds ROMs: the working directory is not reliable in its native builds.
        Path working = Path.of(System.getProperty("user.dir", ".")).toAbsolutePath().normalize();
        return onThisComputer(working, Path.of(System.getProperty("user.home", ".")), System.getenv());
    }

    static WadFinder onThisComputer(Path working, Path userHome, Map<String, String> environment) {
        String home = environment.get("XDG_DATA_HOME");
        if (home == null || home.isEmpty()) home = userHome.resolve(".local/share").toString();
        return new WadFinder(working, environment, List.of(Path.of(home, "games/doom"), Path.of("/usr/local/share/games/doom"),
                Path.of("/usr/local/share/doom"), Path.of("/usr/share/games/doom"), Path.of("/usr/share/doom")));
    }

    private void add(String place) {
        if (place == null || place.isBlank()) return;
        try {
            places.add(Path.of(place));
        } catch (InvalidPathException e) {
            // Not a path on this system: look in the other places.
        }
    }

    Path working() { return working; }

    /** The files to look for, in the order they are listed. */
    static List<String> names() {
        return List.of("doom.wad", "doomu.wad", "doom2.wad", "doom1.wad", "freedoom1.wad", "freedoom2.wad");
    }

    private static String title(String name) {
        return switch (name) {
            case "doom.wad" -> "Doom";
            case "doomu.wad" -> "The Ultimate Doom";
            case "doom2.wad" -> "Doom II";
            case "doom1.wad" -> "Doom (shareware)";
            case "freedoom1.wad" -> "Freedoom: Phase 1";
            default -> "Freedoom: Phase 2";
        };
    }

    /** Every WAD in every place, the nearest place first. The same file found twice is listed once. */
    List<Found> find() {
        List<Found> found = new ArrayList<>();
        Set<Path> seen = new HashSet<>();
        for (Path place : places) {
            List<Path> files = files(place);
            for (String name : names()) {
                for (Path file : files) {
                    if (!file.getFileName().toString().toLowerCase(Locale.ROOT).equals(name)) continue;
                    if (seen.add(real(file))) found.add(new Found(file, title(name)));
                }
            }
        }
        return found;
    }

    /** The files in a folder, or the file itself: DOOMWADDIR and DOOMWADPATH may name either. */
    private static List<Path> files(Path place) {
        List<Path> files = new ArrayList<>();
        if (Files.isRegularFile(place)) return List.of(place);
        if (!Files.isDirectory(place)) return files;
        try (DirectoryStream<Path> entries = Files.newDirectoryStream(place)) {
            for (Path entry : entries)
                if (entry.toString().toLowerCase(Locale.ROOT).endsWith(".wad") && Files.isRegularFile(entry)) files.add(entry);
        } catch (IOException | java.nio.file.DirectoryIteratorException e) {
            // A folder we may not read holds nothing we can play.
        }
        files.sort(null);
        return files;
    }

    private static Path real(Path file) {
        try {
            return file.toRealPath();
        } catch (IOException e) {
            return file.toAbsolutePath().normalize();
        }
    }

    static byte[] read(Path file) throws IOException {
        if (Files.size(file) > SIZE_LIMIT) throw new IOException("too large");
        return Files.readAllBytes(file);
    }
}
