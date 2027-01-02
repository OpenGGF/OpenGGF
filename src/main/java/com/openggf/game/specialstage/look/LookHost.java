package com.openggf.game.specialstage.look;

import com.openggf.configuration.FrameRateResolver;
import com.openggf.game.GameServices;
import com.openggf.game.internal.SpecialStageDisplays.Shown;
import com.openggf.graphics.GpuStopwatch;
import com.openggf.graphics.GraphicsManager;
import com.openggf.platform.gl.GL;
import com.openggf.platform.gl.GlAside;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.LongSupplier;
import java.util.function.Supplier;

import static com.openggf.game.specialstage.look.LookState.guarded;
import static com.openggf.platform.gl.GL.*;

/**
 * Presents one display at a time. The last one stays up while another thread opens a new painter, and for that one's
 * first picture. All three resolutions share one painter. Only a game knows how to read a frame or the pictures behind it.
 */
public abstract class LookHost<F extends LookFrame, M extends LookMotion<?>> {
    /**
     * Lines of a modern scene on a phone. Most screens have more, but those are too fine to make out, and every one costs time,
     * charge and heat. A hot phone runs its chip at half the speed and less.
     */
    private static final int PHONE_LINES = 720;

    /** What to show between two updates of the stage. */
    protected final M motion;
    private final float pixelAspect;
    private final List<Painter> painters = new ArrayList<>();
    private final Map<String, Display> displays = new HashMap<>();
    private LongSupplier clock = System::nanoTime;
    private boolean live = true;
    private LookArt art;
    private Object lookContext;
    private Display shown;
    private double shownAt;
    /** On the slowest devices a picture stays for two turns of the screen. This is the picture, whose it is, and since when. */
    private LookKit.Canvas kept = new LookKit.Canvas(false);
    private Display keptFrom;
    private double keptAt;
    private int hiddenPictures;
    private boolean following;

    /** @param lines how many the ROM's own picture of the ground has */
    protected LookHost(M motion, float pixelAspect, int lines, Supplier<StageLook<F>> plain, Supplier<StageLook<F>> modern) {
        this.motion = motion;
        this.pixelAspect = pixelAspect;
        Painter shared = new Painter(plain), other = new Painter(modern);
        painters.addAll(List.of(shared, other));
        int all = Integer.MAX_VALUE;
        for (Display each : List.of(new Display("3D_LOW", shared, lines, all), new Display("3D_MEDIUM", shared, lines * 2, all),
                new Display("3D_HIGH", shared, 0, all), new Display("MODERN", other, 0, PHONE_LINES))) {
            displays.put(each.name, each);
        }
    }

    private final class Display {
        final String name;
        final Painter painter;
        final int trackLines, phoneLines;
        /** How much of it the device can draw. What it finds out holds for the stages to come. Coarse tracks are quick everywhere. */
        final LookPace pace = new LookPace();
        int width, lines;

        Display(String name, Painter painter, int trackLines, int phoneLines) {
            this.name = name;
            this.painter = painter;
            this.trackLines = trackLines;
            this.phoneLines = phoneLines;
        }

        /** How many lines of this screen it draws if there is time for them. */
        int finest(int high) {
            return GL.isEmbedded() ? Math.min(high, phoneLines) : high;
        }
    }

    /** A look and how far it is on its way to the screen. */
    private final class Painter {
        final Supplier<StageLook<F>> maker;
        StageLook<F> look;
        /** Opens {@link #look} while the display before goes on, or null. */
        GlAside opening;
        /** It has yet to draw. Its first picture takes longer than the rest, so nobody sees that one. */
        boolean untried;
        /** It has drawn a picture for the player in this stage. */
        boolean seen;
        /** The latest of its displays that the player has chosen, or null before the first. */
        Display latest;

        Painter(Supplier<StageLook<F>> maker) {
            this.maker = maker;
        }

        void forget() {
            look = null;
            opening = null;
        }
    }

    protected abstract String choice();
    protected abstract LookImage sky(GraphicsManager graphics);
    protected abstract F frame(GraphicsManager graphics);
    protected abstract void colours(GraphicsManager graphics, F frame);

    /** Once chosen, follow every update even while the original is on screen. */
    protected final boolean following() { return following; }

    protected final double now() { return clock.getAsLong() / 1e9; }

    /** @param nanoseconds pace the smoothing, or null for real time. By any other clock a display opens at once. */
    public final void setClock(LongSupplier nanoseconds) {
        live = nanoseconds == null;
        clock = live ? System::nanoTime : nanoseconds;
    }

    /** Hold the picture still while play is paused. */
    public final void paused(boolean paused) {
        motion.paused(paused);
    }

    protected final boolean paused() {
        return motion.paused;
    }

    /** Whether the player has chosen anything but the original. */
    public final boolean smooth() {
        return chosen() != null;
    }

    private Display chosen() {
        return displays.get(choice());
    }

    /** The display on the screen, for the performance panel. */
    public final Shown shown() {
        if (shown == null) return new Shown("ORIGINAL", 0, 0, 1, false);
        return new Shown(shown.name, shown.width, shown.lines, shown.pace.turns(), shown.pace.timing());
    }

    protected static boolean canDraw(GraphicsManager graphics) {
        return graphics != null && !graphics.isHeadlessMode() && graphics.isGlInitialized();
    }

    /**
     * The display to draw now, or null for the original: the player's choice, or behind the white screen whichever has its
     * turn of those that the player has used. A choice that the device was too slow for gets another try there first.
     */
    private Display next(boolean visible) {
        Display chosen = chosen();
        if (chosen != null) {
            chosen.painter.latest = chosen;
            following = true;
        }
        if (visible) {
            if (chosen != null) chosen.pace.seen();
            return chosen;
        }
        int picture = hiddenPictures++;
        if (chosen != null) {
            if (picture == 0) chosen.pace.again();
            if (chosen.pace.timing()) return chosen;
        }
        // There may be time for no more than one of them, so the player's choice comes first.
        List<Display> turns = new ArrayList<>();
        turns.add(chosen);
        for (Painter painter : painters) if (painter.latest != null && painter.latest != chosen) turns.add(painter.latest);
        if (chosen != null) turns.add(null);
        return turns.get(picture % turns.size());
    }

    /** Draws the stage and returns true, or returns false when the original should. */
    protected final boolean draw(GraphicsManager graphics, boolean visible, int width) {
        if (!canDraw(graphics)) return false;
        double now = now();
        if (!following && !smooth()) return false;
        Object context = GL.getCapabilities();
        if (lookContext != context) {
            painters.forEach(Painter::forget);
            kept = new LookKit.Canvas(false);
            shown = keptFrom = null;
        }
        lookContext = context;
        // Behind the white screen the displays take turns. Whichever is slow, the chosen one is next to be seen.
        Display judged = visible ? shown : chosen();
        if (judged != null && judged.trackLines == 0) judged.pace.picture((now - shownAt) * rate());
        shownAt = now;
        boolean goesOn = visible && shown != null;
        Display next = next(visible), unseen = null;
        // Until the next one can draw, the one before stays.
        if (next == null || ready(graphics, next.painter, visible)) {
            if (next != null && next.painter.untried) unseen = next;
            else shown = next;
        }
        if (!goesOn || shown == null) motion.follow(now);
        if (shown == null && unseen == null) return false;
        F frame = frame(graphics);
        graphics.flushPatternBatch();
        if (unseen != null) {
            unseen.painter.untried = false;
            render(graphics, unseen, frame, true, width);
        }
        if (shown == null) return false;
        shown.painter.seen = true;
        render(graphics, shown, frame, false, width);
        return true;
    }

    /** Pictures a second that the game and the player's settings ask for. */
    private static int rate() {
        var config = GameServices.configuration();
        return Math.min(FrameRateResolver.simulation(config), FrameRateResolver.presentation(config));
    }

    /**
     * Gets a look ready to draw, and says whether it is. In the middle of a stage another thread does that. Behind the
     * white screen it is done at once.
     */
    private boolean ready(GraphicsManager graphics, Painter painter, boolean visible) {
        if (painter.look != null && painter.opening == null) return true;
        boolean atOnce = painter.seen || !visible || !live;
        if (atOnce || painter.opening == null || painter.opening.finished()) guarded(graphics, () -> open(graphics, painter, atOnce));
        painter.untried = !atOnce;
        return atOnce;
    }

    /** Opens a look here or on another thread, or takes it over from there. */
    private void open(GraphicsManager graphics, Painter painter, boolean atOnce) {
        boolean failed = true;
        try {
            if (painter.look == null) {
                if (art == null) art = new LookArt(sky(graphics));
                StageLook<F> look = painter.look = painter.maker.get();
                LookArt pictures = art;
                if (!atOnce) {
                    painter.opening = GlAside.start(() -> {
                        // Some of what a look paints is numbers. LookState turns this off on the engine's own context.
                        glDisable(GL_DITHER);
                        look.open(pictures);
                        look.rehearse();
                    });
                }
                if (painter.opening == null) look.open(pictures);
            } else if (painter.opening != null) {
                painter.opening.close();
                painter.opening = null;
            }
            failed = false;
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot open the special stage display", e);
        } finally {
            // This ends the game. Whoever tidies up after it must not run into the same failure again.
            if (failed) painter.forget();
        }
    }

    /** @param unseen draws it aside, where it leaves nothing on the screen */
    private void render(GraphicsManager graphics, Display display, F frame, boolean unseen, int columns) {
        float logicalWidth = columns * pixelAspect;
        graphics.registerCommand((x, y, width, height) -> {
            colours(graphics, frame);
            int[] viewport = new int[4];
            glGetIntegerv(GL_VIEWPORT, viewport);
            int framebuffer = glGetInteger(GL_DRAW_FRAMEBUFFER_BINDING);
            int wide = viewport[2], high = viewport[3], finest = display.finest(high);
            int lines = display.pace.lines(Math.round((float) wide * finest / high), finest);
            guarded(graphics, () -> {
                if (unseen) {
                    try (LookKit.Canvas aside = new LookKit.Canvas(false)) {
                        aside.begin(wide, high);
                        display.painter.look.draw(frame, aside(logicalWidth, display, wide, high, lines));
                    }
                    return;
                }
                display.lines = display.trackLines == 0 ? lines : display.trackLines;
                display.width = Math.round((float) wide * display.lines / high);
                LookTarget screen = new LookTarget(framebuffer, viewport[0], viewport[1], wide, high, logicalWidth, display.trackLines, pixelAspect, lines);
                if (display.pace.turns() == 1) {
                    draw(display, frame, screen);
                    return;
                }
                if (keptFrom != display || !kept.is(wide, high) || (now() - keptAt) * rate() > 1.5) {
                    keptFrom = display;
                    keptAt = now();
                    kept.begin(wide, high);
                    draw(display, frame, aside(logicalWidth, display, wide, high, lines));
                }
                kept.show(screen);
            });
        });
    }

    /** The canvas that has just begun, as if it were the screen. */
    private LookTarget aside(float logicalWidth, Display display, int wide, int high, int lines) {
        return new LookTarget(glGetInteger(GL_DRAW_FRAMEBUFFER_BINDING), 0, 0, wide, high, logicalWidth, display.trackLines, pixelAspect, lines);
    }

    private void draw(Display display, F frame, LookTarget target) {
        if (!display.pace.timing()) {
            display.painter.look.draw(frame, target);
            return;
        }
        double took = GpuStopwatch.time(clock, display.pace.times(), () -> display.painter.look.draw(frame, target)).seconds();
        double lines = target.sceneLines, finest = display.finest(target.height), shape = (double) target.width / target.height;
        display.pace.took(took, shape * lines * lines, shape * finest * finest);
    }

    /** Release everything before the stage changes. The next picture that needs a look opens it again. */
    public void close(GraphicsManager graphics) {
        for (Painter painter : painters) {
            if (painter.look != null && lookContext == GL.getCapabilities()) {
                guarded(graphics, () -> {
                    // One that failed on the other thread was never open, and nobody waits for it any more.
                    if (painter.opening == null || painter.opening.join()) painter.look.close();
                });
            }
            painter.forget();
            painter.untried = painter.seen = false;
        }
        if (keptFrom != null && lookContext == GL.getCapabilities()) guarded(graphics, kept::close);
        shown = keptFrom = null;
        art = null;
        hiddenPictures = 0;
        motion.paused(false);
        motion.reset();
    }
}
