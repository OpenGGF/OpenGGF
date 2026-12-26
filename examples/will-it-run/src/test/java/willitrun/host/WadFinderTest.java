// Copyright (C) 2026 OpenGGF contributors. GPL-2.0-or-later, see LICENSE.
package willitrun.host;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class WadFinderTest {
    @TempDir Path temp;
    private Path roms, shared;

    @BeforeEach
    void folders() throws IOException {
        roms = Files.createDirectories(temp.resolve("roms"));
        shared = Files.createDirectories(temp.resolve("shared"));
    }

    private Path file(Path folder, String name) throws IOException {
        Files.createDirectories(folder);
        return Files.write(folder.resolve(name), name.getBytes());
    }

    private List<Path> found(Map<String, String> environment) {
        return new WadFinder(roms, environment, List.of(shared, temp.resolve("missing"))).find().stream()
                .map(WadFinder.Found::path).toList();
    }

    @Test
    void looksInEveryPlaceNearestFirst() throws IOException {
        Path system = file(shared, "doom2.wad"), beside = file(roms, "Doom1.WAD"), mods = file(roms.resolve("mods"), "freedoom1.wad");
        Path one = file(temp.resolve("one"), "DOOM.WAD"), two = file(temp.resolve("two"), "doomu.wad"), three = file(temp.resolve("three"), "freedoom2.wad");
        file(roms, "sigil.wad");
        file(roms, "doom.wad.txt");
        Files.createDirectory(roms.resolve("doom2.wad"));
        // Either variable may name a folder or the file itself.
        Map<String, String> environment = Map.of("DOOMWADDIR", one.getParent().toString(),
                "DOOMWADPATH", two.getParent() + File.pathSeparator + File.pathSeparator + three);
        assertEquals(List.of(beside, mods, one, two, three, system), found(environment));
    }

    @Test
    void oneFileFoundTwiceIsListedOnce() throws IOException {
        Path wad = file(roms, "doom.wad");
        assertEquals(List.of(wad), found(Map.of("DOOMWADDIR", roms.toString(), "DOOMWADPATH", wad.toString())));
        Files.createSymbolicLink(shared.resolve("doom.wad"), wad);
        assertEquals(List.of(wad), found(Map.of()));
    }

    @Test
    void nothingToFindIsNotAnError() {
        assertTrue(found(Map.of("DOOMWADDIR", "", "DOOMWADPATH", temp.resolve("nowhere").toString())).isEmpty());
    }

    @Test void emptyDataHomeSearchesTheSameDirectoryAsAnUnsetVariable() throws Exception {
        Path home = Files.createDirectories(temp.resolve("home/.local/share/games/doom"));
        Path wad = Files.createFile(home.resolve("freedoom1.wad"));
        for (var env : List.of(Map.<String, String>of(), Map.of("XDG_DATA_HOME", ""))) {
            var finder = WadFinder.onThisComputer(roms, temp.resolve("home"), env);
            assertTrue(finder.find().stream().anyMatch(f -> f.path().equals(wad)));
        }
    }
}
