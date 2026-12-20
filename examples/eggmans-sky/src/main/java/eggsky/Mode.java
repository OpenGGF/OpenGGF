package eggsky;

import com.openggf.mods.scene.SceneCanvas;

/** One screen of the game (title, surface, space, station, galaxy map, a menu...). */
public interface Mode {
    default void enter(Game g) {
    }

    void update(Game g);

    void draw(Game g, SceneCanvas c);

    default void exit(Game g) {
    }

    /** A debug staging command for this screen ({@link Game#debug}); false when unknown. */
    default boolean debug(Game g, String[] command) {
        return false;
    }

    /**
     * Where notifications (banners, warnings, toasts) may draw on this screen, clear of its own HUD and panels.
     * The default suits the full-screen views with nothing at the top: space, the galaxy map and cutscenes.
     */
    default eggsky.ui.Toasts.Layout notices(Game g) {
        return eggsky.ui.Toasts.Layout.top(g.width, 34, live());
    }

    /** Whether gameplay time (vitals, day cycle) runs while this mode is on top. */
    default boolean live() {
        return true;
    }
}
