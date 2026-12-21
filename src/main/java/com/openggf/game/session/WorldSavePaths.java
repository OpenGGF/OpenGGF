package com.openggf.game.session;

import com.openggf.game.save.SavePaths;

import java.nio.file.Path;

/** Engine access to the native save root pinned at launch. */
public final class WorldSavePaths {
    private WorldSavePaths() { }

    public static Path root(WorldSession world) {
        return world == null || world.nativeSaveRoot == null ? SavePaths.root() : world.nativeSaveRoot;
    }

    public static Path currentRoot() {
        return root(SessionManager.getCurrentWorldSession());
    }
}
