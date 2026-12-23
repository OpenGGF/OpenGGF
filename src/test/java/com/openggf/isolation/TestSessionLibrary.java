package com.openggf.isolation;

import com.openggf.data.RomManager;
import com.openggf.data.RomIdentity;
import com.openggf.platform.StorageLocations;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static com.openggf.isolation.SessionLibrary.Source.LOCAL;
import static com.openggf.isolation.SessionLibrary.Source.PICKED;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/** The player stores opaque packages. Only a worker may interpret the contents. */
class TestSessionLibrary {
    @TempDir Path files;

    private SessionLibrary library(boolean external, RomManager roms) {
        var player = mock(PlayerPlatform.class);
        when(player.storage()).thenReturn(new StorageLocations() {
            @Override public Path files() { return files; }
            @Override public Path workingDirectory() { return files; }
        });
        when(player.acceptsExternalPackages()).thenReturn(external);
        when(player.catalogSignatures()).thenCallRealMethod();
        return new SessionLibrary(player, roms);
    }

    @Test void importKeepsAnOpaqueCopyWithABoundDigestAndCannotUninstallTheOriginal() throws Exception {
        var roms = mock(RomManager.class);
        when(roms.isLogicalRomAvailable(RomIdentity.S2)).thenReturn(true);
        var dir = Files.createDirectory(files.resolve("mods"));
        var original = Files.writeString(dir.resolve("test file.ggfmod"), "opaque bytes");
        var picked = SessionLibrary.local(original, PICKED);
        try (var library = library(true, roms)) {
            assertEquals(List.of(RomIdentity.S2), library.list().games());
            var installation = library.install(picked);
            var local = installation.listing().items().stream().filter(e -> e.origin() == LOCAL).toList();
            assertEquals(2, local.size());
            var imported = local.stream().filter(library::removable).findFirst().orElseThrow();
            assertEquals(imported, installation.installed(), "focus the managed copy after import");
            assertEquals(imported, library.install(picked).installed(), "re-import selects the same package");
            var loose = local.stream().filter(e -> !library.removable(e)).findFirst().orElseThrow();
            assertThrows(IOException.class, () -> library.uninstall(loose));
            var before = library.prepare(List.of(imported, loose), List.of(), true, false);
            assertEquals(1, before.artifacts().size());
            Files.writeString(original, "updated copy");
            var installed = library.prepare(List.of(imported), List.of(), true, false);
            assertEquals(before.profile(), installed.profile());
            assertNotEquals(before.profile(), library.prepare(List.of(loose), List.of(), true, false).profile());
            assertEquals("opaque bytes", Files.readString(imported.path()));
            Files.writeString(imported.path(), "tamper bytes");
            assertThrows(IOException.class, () -> library.prepare(List.of(imported), List.of(), true, true));
            assertThrows(IOException.class, () -> library.prepare(List.of(imported), List.of(), true, false));
            library.uninstall(imported);
            assertFalse(Files.exists(imported.path()));
            assertEquals("updated copy", Files.readString(original));
            verify(roms, never()).openLogicalRom(any());
        }
    }

    @Test void distributionGateAppliesToListingImportAndLaunchEvenForDirectSelections() throws Exception {
        var dir = Files.createDirectory(files.resolve("mods"));
        var file = Files.writeString(dir.resolve("unknown.jar"), "untrusted");
        try (var library = library(false, mock(RomManager.class))) {
            var listing = library.list();
            assertFalse(listing.configured());
            assertTrue(listing.items().stream().allMatch(e -> e.origin() == SessionLibrary.Source.INCLUDED));
            var picked = SessionLibrary.local(file, PICKED);
            assertThrows(IOException.class, () -> library.install(picked));
            for (boolean trial : new boolean[]{true, false}) {
                assertThrows(IOException.class, () -> library.prepare(List.of(picked), List.of(), true, trial));
            }
            assertFalse(Files.exists(files.resolve("isolated-imports")));
        }
    }
}
