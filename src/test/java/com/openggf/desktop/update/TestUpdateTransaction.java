package com.openggf.desktop.update;

import com.openggf.platform.HexBytes;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static com.openggf.desktop.update.DesktopPackage.*;
import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.jupiter.api.Assertions.*;

class TestUpdateTransaction {
    @TempDir Path directory;

    private Map<String, byte[]> contents(DesktopPackage kind, String version) {
        String bin = kind == MAC ? "OpenGGF.app/Contents/MacOS/" : "";
        var names = new LinkedHashMap<String, byte[]>();
        for (String name : List.of(kind.program, "config.yaml.example", "CREDITS.md", "NOTICE.md",
                "LICENSE", "LICENSES/GraalVM/legal/third-party.md", bin + "bundled/game-" + version + ".jar",
                bin + (kind == WINDOWS ? "glfw.dll" : kind == MAC ? "libglfw.dylib" : "libglfw.so")))
            names.put(name, (name + version).getBytes(UTF_8));
        if (kind == MAC) {
            names.put(bin + "OpenGGF", "launcher".getBytes(UTF_8));
            names.put("OpenGGF.app/Contents/Info.plist", "plist".getBytes(UTF_8));
        }
        var inventory = new StringBuilder("OpenGGF/1 " + kind.asset + "\n");
        names.forEach((path, data) -> inventory.append(HexBytes.format(UpdateFiles.sha256().digest(data)))
                .append("  ").append(path).append('\n'));
        names.put(UpdateFiles.INVENTORY, inventory.toString().getBytes(UTF_8));
        return names;
    }

    private Path archive(DesktopPackage kind, Map<String, byte[]> files) throws IOException {
        Path file = directory.resolve(kind.asset);
        try (var zip = new ZipOutputStream(Files.newOutputStream(file))) {
            for (var entry : files.entrySet()) {
                zip.putNextEntry(new ZipEntry((kind == MAC ? "" : "OpenGGF/") + entry.getKey()));
                zip.write(entry.getValue());
                zip.closeEntry();
            }
        }
        return file;
    }

    private UpdateTransaction prepare() throws IOException {
        var install = new Installation(WINDOWS, directory.resolve("game with spaces"));
        Path stage = directory.resolve("staged");
        var before = PackageArchive.unpack(WINDOWS, archive(WINDOWS, contents(WINDOWS, "1")), install.root());
        var after = PackageArchive.unpack(WINDOWS, archive(WINDOWS, contents(WINDOWS, "2")), stage);
        var transaction = new UpdateTransaction(install, stage, before, after);
        transaction.checkDestinations();
        return transaction;
    }

    @Test void checksNativeLayoutsAndRestoresExecutableBits() throws IOException {
        for (var kind : List.of(WINDOWS, ARM, MAC)) {
            var archive = archive(kind, contents(kind, "2"));
            UpdateInstaller.checkPackage(archive);
            Path stage = directory.resolve(kind.name());
            PackageArchive.unpack(kind, archive, stage);
            if (kind != WINDOWS) assertTrue(Files.isExecutable(stage.resolve(kind.program)));
            if (kind == MAC) assertTrue(Files.isExecutable(stage.resolve("OpenGGF.app/Contents/MacOS/OpenGGF")));
        }
    }

    @Test void rejectsUnsafePathsPlayerFilesExtraOrAlteredContentsAndWrongPlatform() throws IOException {
        for (String name : List.of("../outside", "C:/game", "config.yaml", "config.json", "rom.gen", "new.dll",
                "saves/slot", "mods/mod.jar", "LICENSES/../config.yaml", "LICENSES/CON.txt", "LICENSES/a:stream",
                "LICENSES/abc.", "LICENSES/back\\slash", "/abs", "OPENggf.EXE", "OpenGGF.exe", "glfw.dll")) {
            var files = contents(WINDOWS, "1");
            files.put(name, new byte[]{1, 2, 3});
            var archive = archive(WINDOWS, files);
            assertThrows(IOException.class, () -> UpdateInstaller.checkPackage(archive), name);
        }
        var wrong = archive(ARM, contents(WINDOWS, "1"));
        assertThrows(IOException.class, () -> UpdateInstaller.checkPackage(wrong));
        assertFalse(Files.exists(directory.resolve("outside")));
    }

    @Test void replacesOnlyInventoriedFilesAndKeepsPreviousProgram() throws IOException {
        var change = prepare();
        Path root = change.install().root();
        var personal = List.of("config.yaml", "config.json", "saves/save", "mods/package.jar", "rom.gen",
                "projects/work", "recordings/run", "bundled/local.jar");
        for (var name : personal) {
            Files.createDirectories(root.resolve(name).getParent());
            Files.writeString(root.resolve(name), name);
        }
        Path cache = UpdateInstaller.home(change.install());
        change.install(cache, UpdateTransaction::replace);
        assertEquals(change.after(), UpdateFiles.verified(root, WINDOWS));
        assertEquals(change.before(), UpdateFiles.verified(cache.resolve("previous"), WINDOWS));
        assertFalse(Files.exists(root.resolve("bundled/game-1.jar")));
        for (var name : personal) assertEquals(name, Files.readString(root.resolve(name)));
        Files.writeString(cache.resolve("previous/notes"), "mine");
        var reverse = new UpdateTransaction(change.install(), cache.resolve("previous"), change.after(), change.before());
        assertThrows(IOException.class, () -> reverse.install(cache, UpdateTransaction::replace));
        assertEquals("mine", Files.readString(cache.resolve("previous/notes")));
        assertEquals(change.before(), UpdateFiles.verified(cache.resolve("previous"), WINDOWS));
        assertEquals(change.after(), UpdateFiles.verified(root, WINDOWS));
    }

    @Test void jarBackupRotatesOnlyWhileUntouched() throws IOException {
        var install = new Installation(JAR, directory.toRealPath());
        Path cache = UpdateInstaller.home(install);
        Path stage = Files.createDirectory(cache.resolve("stage"));
        Path saved = cache.resolve("previous").resolve(JAR.program);
        Files.writeString(install.program(), "first");
        for (var name : List.of("second", "third", "fourth")) {
            Files.writeString(stage.resolve(JAR.program), name);
            var change = new UpdateTransaction(install, stage, UpdateFiles.verified(install.root(), JAR),
                    UpdateFiles.verified(stage, JAR));
            if (name.equals("fourth")) {
                assertEquals("second", Files.readString(saved));
                Files.writeString(saved, "my changes");
                assertThrows(IOException.class, () -> change.install(cache, UpdateTransaction::replace));
                assertEquals("my changes", Files.readString(saved));
                assertEquals("third", Files.readString(install.program()));
            } else {
                change.install(cache, UpdateTransaction::replace);
                assertEquals(name, Files.readString(install.program()));
                var previous = Files.readString(saved);
                new UpdateTransaction(install, stage, change.after(), change.after())
                        .install(cache, UpdateTransaction::replace);
                assertEquals(previous, Files.readString(saved), "a repeat must keep the last different version");
            }
        }
    }

    @Test void lateFailureRollsBackIncludingAddedAndRetiredFiles() throws IOException {
        var change = prepare();
        Path cache = UpdateInstaller.home(change.install());
        var count = new AtomicInteger();
        assertThrows(IOException.class, () -> change.install(cache, (source, target) -> {
            count.incrementAndGet();
            if (target.endsWith(UpdateFiles.INVENTORY)) throw new IOException("simulated lock");
            UpdateTransaction.replace(source, target);
        }));
        assertTrue(count.get() > 2);
        assertEquals(change.before(), UpdateFiles.verified(change.install().root(), WINDOWS));
        assertFalse(Files.exists(change.install().root().resolve("bundled/game-2.jar")));
        assertEquals(change.before(), UpdateFiles.verified(cache.resolve("previous"), WINDOWS));
    }

    @Test void localEditsNewFileCollisionsAndLinkedParentsCannotBeOverwritten() throws IOException {
        var change = prepare();
        Path cache = UpdateInstaller.home(change.install());
        Path root = change.install().root();
        Path collision = root.resolve("bundled/game-2.jar");
        Files.writeString(collision, "personal");
        assertThrows(IOException.class, () -> change.install(cache, UpdateTransaction::replace));
        assertEquals("personal", Files.readString(collision));
        Files.delete(collision);
        Files.writeString(root.resolve("glfw.dll"), "edited");
        assertThrows(IOException.class, () -> change.install(cache, UpdateTransaction::replace));
        assertEquals("edited", Files.readString(root.resolve("glfw.dll")));
        if (System.getProperty("os.name").startsWith("Windows")) return;
        Path elsewhere = Files.move(root.resolve("bundled"), directory.resolve("outside"));
        Files.createSymbolicLink(root.resolve("bundled"), elsewhere);
        assertThrows(IOException.class, change::checkDestinations);
        assertFalse(Files.exists(elsewhere.resolve("game-2.jar")));
    }
}
