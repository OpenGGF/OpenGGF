package com.openggf;

import com.openggf.game.MenuChrome;
import com.openggf.game.internal.MediaCheckProgress;
import com.openggf.graphics.PixelFont;

import java.util.Objects;
import java.util.function.LongSupplier;

/**
 * The screen a player's launch shows while hosted media is checked: the game's name over a meter
 * that fills with the check's real progress. The check runs synchronously on the render thread, so
 * the listener paints and presents from its own progress calls. Nothing appears for a check that
 * ends within {@link #SHOW_AFTER_NANOS}, frames are presented at most {@link #FRAMES_PER_SECOND}
 * times a second, and a check that completes after the screen appeared ends on a full meter. The
 * screen never waits: when the check returns, the game's own frames follow at once.
 */
final class MediaCheckPresentation implements MediaCheckProgress, AutoCloseable {
    /** A check shorter than this shows nothing, so fast machines see no flash. */
    static final long SHOW_AFTER_NANOS = 250_000_000L;
    static final int FRAMES_PER_SECOND = 30;
    private static final long FRAME_NANOS = 1_000_000_000L / FRAMES_PER_SECOND;

    static final int BAR_MAX_WIDTH = 160;
    static final int BAR_MARGIN = 32;
    static final int BAR_HEIGHT = 6;
    /** Clear rows between the name's ink and the meter, the design language's group gap. */
    static final int NAME_GAP = 4;

    /** Draws one picture of the screen and presents it; skipped when nothing can be shown. */
    interface Painter {
        void paint(String name, double fraction);
    }

    private final LongSupplier clock;
    private final Painter painter;
    private String name = "";
    private long started;
    private long lastPainted;
    private boolean begun;
    private boolean shown;
    private boolean closed;
    private double fraction;

    MediaCheckPresentation(LongSupplier clock, Painter painter) {
        this.clock = Objects.requireNonNull(clock, "clock");
        this.painter = Objects.requireNonNull(painter, "painter");
    }

    @Override
    public void begin(String mediaName) {
        if (closed) return;
        name = mediaName == null ? "" : mediaName;
        started = clock.getAsLong();
        begun = true;
    }

    @Override
    public void checked(double next) {
        if (closed || !begun || Double.isNaN(next)) return;
        fraction = Math.max(fraction, Math.min(1, next));
        long now = clock.getAsLong();
        if (!shown && now - started < SHOW_AFTER_NANOS) return;
        boolean finished = fraction >= 1;
        if (shown && !finished && now - lastPainted < FRAME_NANOS) return;
        shown = true;
        lastPainted = now;
        painter.paint(name, fraction);
    }

    /** Whether any picture was presented. */
    boolean shown() { return shown; }

    /** Ends the screen; later progress calls are ignored. */
    @Override
    public void close() { closed = true; }

    /**
     * Draws the screen into the game's {@code width} x 224 picture: the name in the menu's bold face,
     * centred, and the meter below it. The caller clears the matte.
     */
    static void render(PixelFont font, String name, double fraction, int width) {
        int barWidth = barWidth(width);
        int barX = (width - barWidth) / 2;
        int top = nameY();
        String shownName = MenuChrome.fitLabel(name, width - 2 * BAR_MARGIN);
        MenuChrome.label(font, shownName, (width - MenuChrome.labelWidth(shownName)) / 2, top, MenuChrome.TEXT);
        int barY = barY();
        MenuChrome.fill(font, barX, barY, barWidth, BAR_HEIGHT, MenuChrome.NAVY);
        MenuChrome.outline(font, barX, barY, barWidth, BAR_HEIGHT, MenuChrome.EDGE, 1f, 1);
        int filled = filledWidth(barWidth, fraction);
        if (filled > 0) MenuChrome.fill(font, barX + 1, barY + 1, filled, BAR_HEIGHT - 2, MenuChrome.GOLD);
    }

    /** Top of the name's line; the name and meter sit together, centred in the picture. */
    static int nameY() {
        return (MenuChrome.SCREEN_H - (MenuChrome.labelLineHeight() + NAME_GAP + BAR_HEIGHT)) / 2;
    }

    static int barY() { return nameY() + MenuChrome.labelLineHeight() + NAME_GAP; }

    static int barWidth(int width) { return Math.min(BAR_MAX_WIDTH, width - 2 * BAR_MARGIN); }

    /** Gold pixels inside the meter's one-pixel edge for {@code fraction}. */
    static int filledWidth(int barWidth, double fraction) {
        int inner = barWidth - 2;
        return (int) Math.floor(inner * Math.max(0, Math.min(1, fraction)));
    }
}
