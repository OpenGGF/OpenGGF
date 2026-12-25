package com.openggf.game;

import java.util.Objects;

/** Host-owned import entry point; importing is separate from the creator title-screen API. */
public final class TitleContentImportAccess {
    private TitleContentImportAccess() { }

    public static void bind(MasterTitleScreen screen, Runnable open) {
        Objects.requireNonNull(screen).contentImportOpenHandler = Objects.requireNonNull(open);
    }

    public static boolean acceptsDrop(MasterTitleScreen screen) {
        return screen != null && screen.acceptsContentDrop();
    }

    /** Whether the title itself is still to come, behind its first fade or the setup guide. */
    public static boolean acceptsDropLater(MasterTitleScreen screen) {
        return screen == null || screen.acceptsContentDropLater();
    }

    public static void openMods(MasterTitleScreen screen) { Objects.requireNonNull(screen).openModManager(); }

    public static void openModFile(MasterTitleScreen screen, java.nio.file.Path file) {
        Objects.requireNonNull(screen).openModFile(file);
    }

    /** Shows an installed package in the mod manager, which may be open already. */
    public static void showInMods(MasterTitleScreen screen, String id) { Objects.requireNonNull(screen).showInMods(id); }

    public static String reloadSelection(MasterTitleScreen screen) { return screen.modReloadSelection(); }

    public static void reopenMods(MasterTitleScreen screen, String id) { screen.reopenModManager(id); }
}
