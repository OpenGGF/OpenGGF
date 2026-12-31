package com.openggf.game.specialstage.look;

import com.openggf.graphics.GraphicsManager;
import com.openggf.platform.gl.GL;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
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
    /** Remember a slow device from one stage to the next. */
    private final LookPace pace = new LookPace();
    private final Display modern;
    private Display shown;
    private int hiddenPictures;
    private boolean following;

    protected LookHost(float pixelAspect, int lines, Supplier<StageLook<F>> plain, Function<LookPace, StageLook<F>> makeModern) {
        this.pixelAspect = pixelAspect;
        Painter shared = new Painter(plain);
        painters.add(shared);
        displays.put("3D_LOW", new Display(shared, lines));
        displays.put("3D_MEDIUM", new Display(shared, lines * 2));
        displays.put("3D_HIGH", new Display(shared, 0));
        if (makeModern == null) {
            modern = null;
        } else {
            modern = new Display(new Painter(() -> makeModern.apply(pace)), 0);
            painters.add(modern.painter);
            displays.put("MODERN", modern);
        }
    }

    private final class Display {
        final Painter painter;
        final int trackLines;

        Display(Painter painter, int trackLines) {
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

    protected static boolean canDraw(GraphicsManager graphics) {
        return graphics != null && !graphics.isHeadlessMode() && graphics.isGlInitialized();
    }

    /**
     * The display to draw now, or null for the original: the player's choice, or behind the white screen whichever has its
     * turn of those that the player has used.
     */
    private Display next(boolean visible) {
        Display chosen = chosen();
        if (chosen != null) {
            chosen.painter.latest = chosen;
            following = true;
        }
        if (visible) return chosen;
        List<Display> turns = new ArrayList<>();
        for (Painter painter : painters) if (painter.latest != null) turns.add(painter.latest);
        turns.add(null);
        return turns.get(hiddenPictures++ % turns.size());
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
        if (shown == modern && visible) pace.picture(frame.time);
        render(graphics, shown, frame, false, width);
        return true;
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
            StageLook<F> look = display.painter.look;
            guarded(graphics, () -> {
                if (!unseen) {
                    look.draw(frame, new LookTarget(framebuffer, viewport[0], viewport[1], viewport[2], viewport[3], logicalWidth, display.trackLines, pixelAspect));
                    return;
                }
                try (LookKit.Canvas aside = new LookKit.Canvas(1).begin(viewport[2], viewport[3])) {
                    look.draw(frame, new LookTarget(glGetInteger(GL_DRAW_FRAMEBUFFER_BINDING), 0, 0, viewport[2], viewport[3], logicalWidth, display.trackLines, pixelAspect));
                }
            });
        });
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
        shown = null;
        art = null;
        hiddenPictures = 0;
    }
}
