package com.openggf.platform;

import java.nio.file.Path;

/** Runtime storage roots. Desktop keeps the historical distinction between relative paths and user.dir. */
public interface StorageLocations {
    Path files();
    Path workingDirectory();

    default Path runtimePath(String path) { return files().resolve(path); }
    default Path userPath(Path path) { return workingDirectory().resolve(path); }

    default Path saves() { return files().resolve("saves"); }
    default Path mods() { return files().resolve("mods"); }
    default Path configuration() { return workingDirectory().resolve("config.yaml"); }
    default Path roms() { return workingDirectory(); }
    default Path projects() { return files().resolve("projects"); }
    default Path crashReports() { return files().resolve("crash-reports"); }
    default Path recordings() { return files().resolve("recordings"); }
    default Path recordingWriteRoot() { return workingDirectory(); }
    default Path recordingReadRoot() { return files(); }
    default Path screenshots() { return files(); }
    default Path imageCache() { return saves().resolve("image-cache"); }
    /** Machine-local state that is neither progress nor shared: never saved with games or backed up. */
    default Path machineState() { return files().resolve("machine-state"); }

    static StorageLocations rootedAt(Path directory) {
        Path root = directory.toAbsolutePath().normalize();
        return new StorageLocations() {
            public Path files() { return root; }
            public Path workingDirectory() { return root; }
        };
    }

    static StorageLocations desktopPaths() {
        return new StorageLocations() {
            public Path files() { return Path.of(""); }
            public Path workingDirectory() {
                String userDir = System.getProperty("user.dir");
                return (userDir == null || userDir.isBlank()) ? Path.of("").toAbsolutePath() : Path.of(userDir);
            }
            public Path userPath(Path path) {
                String userDir = System.getProperty("user.dir");
                return userDir == null || userDir.isBlank() ? path : Path.of(userDir).resolve(path);
            }
            public Path recordingReadRoot() { return Path.of("."); }
            public Path recordingWriteRoot() {
                return Path.of(System.getProperty("user.dir", "."));
            }
            public Path configuration() {
                String userDir = System.getProperty("user.dir");
                return userDir == null ? Path.of("config.yaml") : Path.of(userDir).resolve("config.yaml");
            }
        };
    }
}
