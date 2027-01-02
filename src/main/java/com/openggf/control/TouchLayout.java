package com.openggf.control;

import com.openggf.control.TouchControls.Disc;
import com.openggf.control.TouchControls.Layout;
import com.openggf.control.TouchControls.SceneButtons;
import com.openggf.platform.HostWindow;
import com.openggf.platform.TouchPreferences;
import com.openggf.platform.TouchProfile;
import com.openggf.platform.TouchProfile.Button;
import com.openggf.platform.TouchProfile.Placement;

import static com.openggf.platform.TouchProfile.Button.*;

/** One coordinate system for editing, rendering and hitting controls, including the pillarboxes. */
public final class TouchLayout {
    private TouchLayout() {}

    public record Screen(int width, int height, int viewportX, int viewportWidth, int viewportHeight,
                         HostWindow.Insets safe, double density) {
        public double scale() { return viewportHeight / 224.0; }
        public double mm() { return (density > 0 ? density : 160 / 25.4) / scale(); }
        // Only custom anchors may enter the gesture strips. Leave 1 mm at the glass.
        private int margin() { return Math.max(2, (int) Math.ceil(mm())); }
        public int left() { return (int) Math.ceil(safe.display().left() / scale()) + margin(); }
        public int top() { return (int) Math.ceil(safe.display().top() / scale()) + margin(); }
        public int right() { return (int) Math.floor((width - safe.display().right()) / scale()) - margin(); }
        public int bottom() { return (int) Math.floor((height - safe.display().bottom()) / scale()) - margin(); }

        public Layout fit(TouchControlContext context, boolean rewind, TouchPreferences preferences) {
            return Layout.fit(width, height, viewportX, viewportWidth, viewportHeight,
                    safe, density, context, rewind, preferences);
        }

        public int percent(Button button, Disc disc) {
            return (int) Math.round(100 * disc.radius() / (button.radiusMm * mm()));
        }

        // At least 8 mm across, twice that for the two opposing directions on the pad.
        private static int minimumRadius(double mm) { return Math.max(7, (int) Math.ceil(4 * mm)); }

        private int radius(Button button, int size) {
            int min = minimumRadius(mm()) * (button == MOVEMENT ? 2 : 1);
            int limit = Math.min(right() - left(), bottom() - top()) * 2 / 5;
            return Math.clamp(Math.round(button.radiusMm * mm() * size / 100), Math.min(limit, min), limit);
        }

        public Placement anchor(Button button, double x, double y, int size) {
            size = Math.clamp(size, 25, 300);
            int r = radius(button, size);
            return new Placement(fraction(x, left() + r, right() - r), fraction(y, top() + r, bottom() - r), size);
        }

        private static int fraction(double value, int low, int high) {
            return high <= low ? 5000 : Math.clamp(Math.round((value - low) * 10000 / (high - low)), 0, 10000);
        }

        private Disc disc(TouchProfile profile, Button button, Disc original) {
            Placement p = profile.positions().get(button);
            // Only a control the player placed has a custom minimum. The automatic fit may
            // have made smaller discs to keep all six buttons apart in a narrow margin.
            if (p == null) return original;
            int r = radius(button, p.size());
            return new Disc(left() + r + (int) Math.round((right() - left() - 2 * r) * p.x() / 10000.0),
                    top() + r + (int) Math.round((bottom() - top() - 2 * r) * p.y() / 10000.0), r);
        }

        Layout apply(Layout base, TouchProfile profile, TouchControlContext context, boolean rewind) {
            // Jump and the letter buttons never appear together. An edit in one preview
            // must leave the other preview's hit padding and icons unchanged too.
            if (!profile.fixed() && profile.positions().keySet().stream().noneMatch(button -> {
                Disc visible = base.button(button);
                return visible != null && visible.radius() > 0;
            })) return base;
            Disc pad = disc(profile, MOVEMENT, base.pad());
            Disc pause = disc(profile, PAUSE, base.pause());
            Disc history = rewind ? disc(profile, REWIND, base.rewind()) : base.rewind();
            SceneButtons scene = base.scene();
            Disc jump = disc(profile, scene == null ? JUMP : A, base.jump());
            if (scene != null) {
                boolean six = context == TouchControlContext.SIX_BUTTON_GAMEPLAY;
                scene = new SceneButtons(jump, disc(profile, B, scene.b()), disc(profile, C, scene.c()),
                        six ? disc(profile, X, scene.x()) : scene.x(),
                        six ? disc(profile, Y, scene.y()) : scene.y(),
                        six ? disc(profile, Z, scene.z()) : scene.z(), disc(profile, START, scene.start()));
            }
            boolean moved = profile.positions().containsKey(MOVEMENT);
            return new Layout(base.scale(), base.width(), base.height(), pad, jump, pause, history, scene,
                    moved ? left() : base.left(), moved ? right() : base.padRight(),
                    moved ? top() : base.padTop(), moved ? bottom() : base.bottom(), moved ? bottom() : base.padBottom(),
                    Math.min(3, base.hitPadding()), profile.look(), profile.fixed(), moved, true);
        }
    }

    /** Refit only when the surface, controller mode or immutable saved settings change. */
    public static final class Cache {
        private Screen screen;
        private TouchPreferences saved;
        private TouchControlContext mode;
        private boolean history;
        private boolean fitted;
        private Layout layout;

        public boolean changeSurface(int w, int h, int x, int vw, int vh, HostWindow.Insets safe,
                                     double density, TouchPreferences preferences) {
            if (screen != null && w == screen.width && h == screen.height && x == screen.viewportX
                    && vw == screen.viewportWidth && vh == screen.viewportHeight && screen.safe.equals(safe)
                    && Double.compare(density, screen.density) == 0 && saved.equals(preferences)) return false;
            screen = new Screen(w, h, x, vw, vh, safe, density);
            saved = preferences;
            fitted = false;
            return true;
        }

        public Screen screen() { return screen; }

        public Layout fit(TouchControlContext context, boolean rewind) {
            if (!fitted || mode != context || history != rewind) {
                layout = screen.fit(context, rewind, saved);
                mode = context;
                history = rewind;
                // A temporarily empty viewport has a valid null result.
                fitted = true;
            }
            return layout;
        }
    }
}
