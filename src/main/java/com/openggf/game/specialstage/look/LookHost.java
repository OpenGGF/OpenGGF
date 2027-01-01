package com.openggf.game.specialstage.look;

import com.openggf.configuration.FrameRateResolver;
import com.openggf.game.GameServices;
import com.openggf.game.internal.SpecialStageDisplays.Shown;
import com.openggf.graphics.GpuStopwatch;
import com.openggf.graphics.GraphicsManager;
import com.openggf.platform.gl.GL;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.LongSupplier;
import java.util.function.Supplier;

import static com.openggf.game.specialstage.look.LookState.guarded;
import static com.openggf.platform.gl.GL.*;

/**
 * Presents one display at a time. The last one stays up while a new painter opens
 * in steps, with a first draw off screen. All three resolutions share one painter.
 * Only a game knows how to read a frame or the pictures behind it.
 */
public abstract class LookHost<F extends LookFrame> {
    private static final long PATIENCE = 5_000_000;
    private final float pixelAspect;
    private final List<Painter> painters = new ArrayList<>();
    private final Map<String, Display> displays = new HashMap<>();
    private LongSupplier clock = System::nanoTime;
    private LookArt art;
    private Object lookContext;
    private Display shown;
    private double shownAt;
    /** On the slowest devices a picture stays for two turns of the screen. This is the picture, whose it is, and since when. */
    private final LookKit.Canvas kept = new LookKit.Canvas(false);
    private Display keptFrom;
    private double keptAt;
    private int hiddenPictures;
    private boolean following;

    protected LookHost(float pixelAspect, int lines, Supplier<StageLook<F>> plain, Supplier<StageLook<F>> modern) {
        this.pixelAspect = pixelAspect;
        Painter shared = new Painter(plain), other = new Painter(modern);
        painters.addAll(List.of(shared, other));
        for (Display each : List.of(new Display("3D_LOW", shared, lines), new Display("3D_MEDIUM", shared, lines * 2),
                new Display("3D_HIGH", shared, 0), new Display("MODERN", other, 0))) {
            displays.put(each.name, each);
        }
    }

    private final class Display {
        final String name;
        final Painter painter;
        final int trackLines;
        /** How much of it the device can draw. What it finds out holds for the stages to come. Coarse tracks are quick everywhere. */
        final LookPace pace = new LookPace();
        int width, lines;

        Display(String name, Painter painter, int trackLines) {
            this.name = name;
            this.painter = painter;
            this.trackLines = trackLines;
        }
    }

    /** A look and how far it is on its way to the screen. */
    private final class Painter {
        final Supplier<StageLook<F>> maker;
        StageLook<F> look;
        /** What is left to do before {@link #look} can draw. */
        final ArrayDeque<StageLook.Step> steps = new ArrayDeque<>();
        /** It has yet to draw. Its first picture takes longer than the rest, so it has one to itself that nobody sees. */
        boolean rehearse;
        /** It has drawn a picture for the player in this stage. */
        boolean seen;
        /** The latest of its displays that the player has chosen, or null before the first. */
        Display latest;

        Painter(Supplier<StageLook<F>> maker) {
            this.maker = maker;
        }

        void forget() {
            look = null;
            steps.clear();
        }
    }

    protected abstract String choice();
    protected abstract LookImage sky(GraphicsManager graphics);
    protected abstract F frame(GraphicsManager graphics);
    protected abstract void colours(GraphicsManager graphics, F frame);

    /** Once chosen, follow every update even while the original is on screen. */
    protected final boolean following() { return following; }

    protected final double now() { return clock.getAsLong() / 1e9; }

    /** Nanoseconds that pace the smoothing. */
    public final void setClock(LongSupplier nanoseconds) {
        clock = nanoseconds;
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
        List<Display> turns = new ArrayList<>();
        for (Painter painter : painters) if (painter.latest != null) turns.add(painter.latest);
        turns.add(null);
        return turns.get(picture % turns.size());
    }

    /** Draws the stage and returns true, or returns false when the original should. */
    protected final boolean draw(GraphicsManager graphics, boolean visible, int width) {
        if (!canDraw(graphics)) return false;
        if (!following && !smooth()) return false;
        Object context = GL.getCapabilities();
        if (lookContext != context) {
            painters.forEach(Painter::forget);
            shown = null;
        }
        lookContext = context;
        // Behind the white screen the displays take turns. Whichever is slow, the chosen one is next to be seen.
        Display judged = visible ? shown : chosen();
        double now = now();
        if (judged != null && judged.trackLines == 0) judged.pace.picture((now - shownAt) * rate());
        shownAt = now;
        Display next = next(visible), unseen = null;
        // Until the next one can draw, the one before stays.
        if (next == null || ready(graphics, next.painter, visible)) {
            if (next != null && next.painter.rehearse) unseen = next;
            else shown = next;
        }
        if (shown == null && unseen == null) return false;
        F frame = frame(graphics);
        graphics.flushPatternBatch();
        if (unseen != null) {
            unseen.painter.rehearse = false;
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
     * Gets a look ready to draw, and says whether it is. Behind the white screen that is done all at once. In the
     * middle of a stage every picture does a little of it.
     */
    private boolean ready(GraphicsManager graphics, Painter painter, boolean visible) {
        if (painter.look != null && painter.steps.isEmpty()) return true;
        boolean begun = painter.look != null, atOnce = painter.seen || !visible;
        guarded(graphics, () -> {
            if (!begun) {
                if (art == null) art = new LookArt(sky(graphics));
                painter.look = painter.maker.get();
                painter.look.open(art, painter.steps);
            }
            step(painter, atOnce ? Long.MAX_VALUE : clock.getAsLong() + PATIENCE);
        });
        painter.rehearse = begun && !atOnce;
        return painter.steps.isEmpty() && !painter.rehearse;
    }

    private void step(Painter painter, long until) {
        try {
            while (!painter.steps.isEmpty()) {
                painter.steps.remove().run();
                // Some drivers put work off to a thread of their own. Wait for that, so that the clock sees all of it.
                glFlush();
                glCheckFramebufferStatus(GL_FRAMEBUFFER);
                if (clock.getAsLong() >= until) break;
            }
        } catch (IOException e) {
            painter.forget();
            throw new UncheckedIOException("Cannot open the special stage display", e);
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
            int wide = viewport[2], high = viewport[3], lines = display.pace.lines(wide, high);
            guarded(graphics, () -> {
                if (unseen) {
                    try (LookKit.Canvas aside = new LookKit.Canvas(false).begin(wide, high)) {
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
        double took = GpuStopwatch.time(clock, () -> display.painter.look.draw(frame, target)).seconds();
        double all = (double) target.width * target.height, share = (double) target.sceneLines / target.height;
        display.pace.took(took, all * share * share, all);
    }

    /** Release everything before the stage changes. The next picture that needs a look opens it again. */
    public void close(GraphicsManager graphics) {
        for (Painter painter : painters) {
            if (painter.look != null && lookContext == GL.getCapabilities()) {
                guarded(graphics, () -> {
                    if (!painter.steps.isEmpty()) step(painter, Long.MAX_VALUE);
                    painter.look.close();
                });
            }
            painter.forget();
            painter.rehearse = painter.seen = false;
        }
        if (keptFrom != null && lookContext == GL.getCapabilities()) guarded(graphics, kept::close);
        shown = keptFrom = null;
        art = null;
        hiddenPictures = 0;
    }
}
