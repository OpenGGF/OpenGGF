package com.openggf.level;

import com.openggf.game.session.WorldSession;
import com.openggf.graphics.PaletteUploadPresentation;

/** Prepares the native editor's level and retires presentation latches without gameplay ticks. */
public final class LevelEditorViewPreparation {
    private LevelEditorViewPreparation() { }

    /** Detach from the outgoing world without making its saved edits the new baseline. */
    public static MutableLevel detach(MutableLevel loaded) {
        return MutableLevel.snapshot(loaded, true);
    }

    static void restoreSourceContext(LevelManager manager, WorldSession world) {
        manager.currentZone = world.getCurrentZone();
        manager.currentAct = world.getCurrentAct();
        manager.setApparentAct(world.getApparentAct());
        manager.gameModule = world.getGameModule();
    }

    static Level prepare(LevelManager manager, Level requested, WorldSession world) {
        manager.authoringView = true;
        // Editor rendering has no native V-int publication to release this latch or fade.
        PaletteUploadPresentation.release(manager.graphicsManager);
        manager.graphicsManager.clearPaletteFadePresentation();
        return requested != null ? requested : world.getCurrentLevel();
    }
}
