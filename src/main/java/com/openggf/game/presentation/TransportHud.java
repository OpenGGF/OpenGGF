package com.openggf.game.presentation;

import com.openggf.debug.DebugColor;
import com.openggf.game.MenuChrome;
import com.openggf.graphics.GraphicsManager;
import com.openggf.graphics.OverlayRectBatchAccess;
import com.openggf.graphics.PixelFontTextRenderer;

import com.openggf.graphics.text.HostText;
import com.openggf.graphics.text.HostTextContext;
import com.openggf.graphics.text.LineMetrics;
import com.openggf.graphics.text.TextFace;
import java.util.regex.Pattern;

/**
 * Shared native-pixel transport plates for gameplay.
 *
 * <p>Capability-specific adapters choose a {@link Message}; this class owns its layout,
 * status colours, glyphs and drawing. Keep input handling and transport state with the
 * capability, and reuse this renderer when adding a plate. {@link MenuChrome} supplies
 * the shared visual vocabulary. UI conventions live in
 * {@code .agents/skills/ui-design-language/SKILL.md}.
 */
public final class TransportHud {
    // Gameplay overlay budget: one row, a second only for an exception, plate sized to content.
    private static final int MAX_WIDTH = 144;
    private static final int TOP_MAX_WIDTH = 180;
    // Leave the 116 px native HUD and a gap at 320 px, even with a long key name.
    private static final int PAUSE_MAX_WIDTH = 192;
    private static final int MARGIN = 8;
    private static final int PAD_X = 4;
    private static final int PAD_Y = 2;
    private static final int ROW = 12;
    private static final int TEXT_X = PAD_X + 9 + 4;
    private static final float TEXT_SCALE = 1;
    private static final Pattern WHITESPACE = Pattern.compile("\\s+");

    /**
     * Gameplay lanes. Top-right slots hold engine-session status (pause, window video capture)
     * beside the escape toast and clear of the native score/time/rings column.
     */
    public enum Placement { ABOVE_LIVES, BOTTOM_RIGHT, TOP_RIGHT, TOP_RIGHT_SECOND, COUNTDOWN, NOTICE }

    public enum Status {
        REWIND(MenuChrome.CYAN), REWIND_LOW(MenuChrome.AMBER), REWIND_EMPTY(MenuChrome.RED),
        HOLD(MenuChrome.GOLD), RECORD(MenuChrome.RED),
        PLAY(MenuChrome.CYAN), PLAY_WARNING(MenuChrome.AMBER), STOP(MenuChrome.MUTED),
        WARNING(MenuChrome.AMBER), ERROR(MenuChrome.RED), PAUSE(MenuChrome.TEXT);

        private final float[] color;

        Status(float[] color) {
            this.color = color;
        }
    }

    /** An authored glyph drawn in the value position when there is no value text. */
    public enum ValueMark {
        NONE,
        /** An endless allowance: a full meter with no counter to read. */
        INFINITY
    }

    /**
     * {@code title} and {@code value} share the only routine row; {@code note} adds a second row
     * for an exception. A negative progress value omits the hold meter. A non-empty
     * {@code valueReserve} keeps room for that wider value and right-aligns the value in it, so a
     * counting value and the meter under it keep one plate width. {@code valueMark} draws an
     * authored glyph in place of an empty value. {@code edgeGlowPercent} (0 for none, at most 100)
     * mixes the plate's edge line toward the status colour, for a low-contrast pulse.
     * {@code meterOutlinePercent} (0 for none, at most 100) draws a one-pixel outline round the
     * meter's track, mixed from the shared edge toward the status colour: an emptied meter that
     * keeps its solid track and carries the state in its outline.
     */
    public record Message(Status status, String title, String value, String note, int progressPercent,
                          String valueReserve, ValueMark valueMark, int edgeGlowPercent,
                          int meterOutlinePercent) {
        public Message {
            valueMark = valueMark == null ? ValueMark.NONE : valueMark;
            edgeGlowPercent = Math.clamp(edgeGlowPercent, 0, 100);
            meterOutlinePercent = Math.clamp(meterOutlinePercent, 0, 100);
        }

        public Message(Status status, String title, String value, String note, int progressPercent,
                       String valueReserve, ValueMark valueMark, int edgeGlowPercent) {
            this(status, title, value, note, progressPercent, valueReserve, valueMark, edgeGlowPercent, 0);
        }

        public Message(Status status, String title, String value, String note, int progressPercent) {
            this(status, title, value, note, progressPercent, "");
        }

        public Message(Status status, String title, String value, String note, int progressPercent,
                       String valueReserve) {
            this(status, title, value, note, progressPercent, valueReserve, ValueMark.NONE, 0);
        }
    }

    record Layout(int x, int y, int width, int height, String title, String value, String note, int valueWidth) { }

    // Authored 9x5 infinity mark; every set bit is one projection pixel, like the status icons.
    private static final int[] INFINITY_ROWS = {0xC6, 0x129, 0x111, 0x129, 0xC6};
    static final int MARK_WIDTH = 9;

    /** Logical-frame rectangle a plate occupies, so other overlays can keep clear of it. */
    public record Bounds(int x, int y, int width, int height) {
        public int right() { return x + width; }
        public int bottom() { return y + height; }
    }

    private TransportHud() { }

    private static LineMetrics reportMetrics() {
        return HostText.shared().lineMetrics(TextFace.FIXED, HostTextContext.current());
    }

    private static boolean reportPlate(Placement placement) {
        return placement == Placement.COUNTDOWN || placement == Placement.NOTICE;
    }

    public static void render(PixelFontTextRenderer text, GraphicsManager graphics, int viewportWidth,
                              Placement placement, Message message) {
        if (text == null) return;
        Layout layout = layout(text, viewportWidth, placement, message);
        if (graphics != null && graphics.isGlInitialized()) {
            // Match the shader picker's translucent navy. Only the one-pixel edge is opaque;
            // a filled opaque frame underneath would erase the scenery before alpha blending.
            rect(graphics, layout.x + 1, layout.y + 1, layout.width - 2, layout.height - 2, MenuChrome.NAVY, 209);
            float[] edge = mix(MenuChrome.EDGE, message.status.color, message.edgeGlowPercent);
            rect(graphics, layout.x, layout.y, layout.width, 1, edge, 255);
            rect(graphics, layout.x, layout.y + layout.height - 1, layout.width, 1, edge, 255);
            rect(graphics, layout.x, layout.y + 1, 1, layout.height - 2, edge, 255);
            rect(graphics, layout.x + layout.width - 1, layout.y + 1, 1, layout.height - 2, edge, 255);
            if (!usesWarningGlyph(message.status)) {
                icon(graphics, layout.x + PAD_X, layout.y + PAD_Y + 2, message.status);
            }
            if (layout.value.isEmpty() && message.valueMark == ValueMark.INFINITY) {
                // Centred on the capitals' height, in the value's colour and right-aligned like a value.
                int markX = layout.x + TEXT_X + text.measureWidth(layout.title, TEXT_SCALE)
                        + text.measureWidth(" ", TEXT_SCALE) + layout.valueWidth - MARK_WIDTH;
                mask(graphics, markX, layout.y + PAD_Y + 2, INFINITY_ROWS, MARK_WIDTH, MenuChrome.TEXT);
            }
            if (message.progressPercent >= 0) {
                int trackWidth = layout.width - 2 * PAD_X;
                int y = layout.y + layout.height - 4;
                if (message.meterOutlinePercent > 0) {
                    // A one-pixel ring in the free rows round the track; the track itself stays solid.
                    float[] ring = mix(MenuChrome.EDGE, message.status.color, message.meterOutlinePercent);
                    int ringX = layout.x + PAD_X - 1;
                    rect(graphics, ringX, y - 1, trackWidth + 2, 1, ring, 255);
                    rect(graphics, ringX, y + 2, trackWidth + 2, 1, ring, 255);
                    rect(graphics, ringX, y, 1, 2, ring, 255);
                    rect(graphics, ringX + trackWidth + 1, y, 1, 2, ring, 255);
                }
                rect(graphics, layout.x + PAD_X, y, trackWidth, 2, MenuChrome.EDGE, 255);
                int percent = Math.clamp(message.progressPercent, 0, 100);
                // Any remaining amount keeps at least one lit pixel; only zero reads as empty.
                int filled = percent == 0 ? 0 : Math.max(1, trackWidth * percent / 100);
                if (filled > 0) {
                    float[] fill = message.status == Status.PAUSE ? MenuChrome.GOLD : message.status.color;
                    rect(graphics, layout.x + PAD_X, y, filled, 2, fill, 255);
                }
            }
            // Text batches draw immediately; complete their backing and glyphs first.
            graphics.flushScreenSpace();
        }
        text.beginBatch();
        try {
            int x = layout.x + TEXT_X;
            int y = layout.y + PAD_Y + 1 + (reportPlate(placement) ? reportMetrics().above() : 0);
            if (usesWarningGlyph(message.status)) {
                text.drawShadowedText("!", layout.x + PAD_X, y, color(message.status.color), TEXT_SCALE);
            }
            text.drawShadowedText(layout.title, x, y, color(message.status.color), TEXT_SCALE);
            if (!layout.value.isEmpty()) {
                int valueX = x + text.measureWidth(layout.title, TEXT_SCALE) + text.measureWidth(" ", TEXT_SCALE)
                        + layout.valueWidth - text.measureWidth(layout.value, TEXT_SCALE);
                text.drawShadowedText(layout.value, valueX, y, color(MenuChrome.TEXT), TEXT_SCALE);
            }
            if (!layout.note.isEmpty()) {
                boolean alert = message.status == Status.ERROR || message.status == Status.WARNING
                        || message.status == Status.PLAY_WARNING;
                text.drawShadowedText(layout.note, x, y + ROW,
                        color(alert ? message.status.color : MenuChrome.MUTED), TEXT_SCALE);
            }
        } finally {
            text.endBatch();
        }
    }

    /** Where {@link #render} would draw this plate, measured with the same face. */
    public static Bounds bounds(PixelFontTextRenderer text, int viewportWidth, Placement placement, Message message) {
        Layout layout = layout(text, viewportWidth, placement, message);
        return new Bounds(layout.x, layout.y, layout.width, layout.height);
    }

    static Layout layout(PixelFontTextRenderer text, int viewportWidth, Placement placement, Message message) {
        int gap = text.measureWidth(" ", TEXT_SCALE);
        // Reserve the largest native rewind counter in the other lane. The right plate
        // can then show complete playback totals and real key chords without truncation.
        int rewindWidth = TEXT_X + text.measureWidth("REW", TEXT_SCALE) + gap
                + text.measureWidth("F:" + Integer.MAX_VALUE, TEXT_SCALE) + PAD_X;
        // The top-right lane has no rewind lane beside it; a session notice keeps its whole reason.
        int maxWidth = placement == Placement.NOTICE ? viewportWidth - 2 * MARGIN
                : placement == Placement.ABOVE_LIVES ? MAX_WIDTH
                : placement != Placement.BOTTOM_RIGHT ? (message.status == Status.PAUSE ? PAUSE_MAX_WIDTH : TOP_MAX_WIDTH)
                : Math.max(MAX_WIDTH, viewportWidth - Math.max(0, (viewportWidth - 320) / 2) - rewindWidth - 3 * MARGIN);
        int textRoom = maxWidth - TEXT_X - PAD_X;
        String title = fit(text, message.title, textRoom);
        int titleWidth = text.measureWidth(title, TEXT_SCALE);
        String value = fit(text, message.value, textRoom - titleWidth - gap);
        String note = fit(text, message.note, textRoom);
        String reserve = fit(text, message.valueReserve, textRoom - titleWidth - gap);
        int valueWidth = value.isEmpty()
                ? (message.valueMark == ValueMark.NONE ? 0 : MARK_WIDTH)
                : Math.max(text.measureWidth(value, TEXT_SCALE), text.measureWidth(reserve, TEXT_SCALE));
        int rowWidth = titleWidth + (valueWidth == 0 ? 0 : gap + valueWidth);
        int width = TEXT_X + Math.max(rowWidth, text.measureWidth(note, TEXT_SCALE)) + PAD_X;
        int height = 2 * PAD_Y + ROW * (note.isEmpty() ? 1 : 2) + (message.progressPercent >= 0 ? 3 : 0);
        if (reportPlate(placement)) {
            var metrics = reportMetrics();
            height += metrics.above() + metrics.below();
        }
        // All three games place lives at y=200 and score/time/rings at the upper left.
        // Separate horizontal lanes also leave room for recording while live rewind is held.
        int x = placement == Placement.ABOVE_LIVES
                ? Math.max(0, (viewportWidth - 320) / 2) + MARGIN : viewportWidth - MARGIN - width;
        if (placement == Placement.NOTICE) {
            // Clear the score and time HUD on a 320-wide playfield.
            return new Layout(x, 54, width, height, title, value, note, valueWidth);
        }
        if (placement == Placement.COUNTDOWN || placement == Placement.TOP_RIGHT || placement == Placement.TOP_RIGHT_SECOND) {
            int top = MARGIN + (placement == Placement.TOP_RIGHT_SECOND ? 2 * PAD_Y + ROW + 2 : 0);
            return new Layout(x, top, width, height, title, value, note, valueWidth);
        }
        int bottom = placement == Placement.ABOVE_LIVES ? 196 : 216;
        return new Layout(x, bottom - height, width, height, title, value, note, valueWidth);
    }

    private static String fit(PixelFontTextRenderer text, String value, int width) {
        if (value == null || value.isBlank()) return "";
        String line = WHITESPACE.matcher(value).replaceAll(" ").strip();
        if (text.measureWidth(line, TEXT_SCALE) <= width) return line;
        if (text.measureWidth("...", TEXT_SCALE) > width) return "";
        int end = line.length();
        while (end > 0 && text.measureWidth(line.substring(0, end) + "...", TEXT_SCALE) > width) end--;
        return line.substring(0, end) + "...";
    }

    private static void icon(GraphicsManager graphics, int x, int y, Status status) {
        // Authored 9x8 masks; every set bit is exactly one projection pixel.
        int[] rows = switch (status) {
            case REWIND, REWIND_LOW -> new int[] {0x22, 0x66, 0xEE, 0x1FE, 0xEE, 0x66, 0x22, 0};
            // Skip-to-start: a stop bar against the rewind arrows, the limit of history.
            case REWIND_EMPTY -> new int[] {0x111, 0x133, 0x177, 0x1FF, 0x177, 0x133, 0x111, 0};
            case HOLD -> new int[] {0x38, 0x44, 0x82, 0x82, 0x82, 0x44, 0x38, 0};
            case RECORD -> new int[] {0x38, 0x7C, 0xFE, 0xFE, 0xFE, 0x7C, 0x38, 0};
            case PLAY, PLAY_WARNING -> new int[] {0x80, 0xC0, 0xE0, 0xF0, 0xE0, 0xC0, 0x80, 0};
            case STOP -> new int[] {0xFE, 0xFE, 0xFE, 0xFE, 0xFE, 0xFE, 0xFE, 0};
            case PAUSE -> new int[] {0xCC, 0xCC, 0xCC, 0xCC, 0xCC, 0xCC, 0xCC, 0};
            case WARNING, ERROR -> throw new IllegalArgumentException("Warnings use the font's ! glyph");
        };
        mask(graphics, x, y, rows, 9, status.color);
    }

    private static void mask(GraphicsManager graphics, int x, int y, int[] rows, int width, float[] rgb) {
        // One-pixel silhouette like the font's own outline. Horizontal runs keep both
        // passes cheaper than submitting each filled icon pixel as a separate rectangle.
        for (int row = -1; row <= rows.length; row++) {
            int neighbours = 0;
            for (int dy = -1; dy <= 1; dy++) {
                int source = row + dy;
                if (source >= 0 && source < rows.length) neighbours |= rows[source];
            }
            int mask = neighbours << 1;
            mask |= (mask << 1) | (mask >>> 1);
            iconRow(graphics, x - 1, y + row, mask, width + 2, MenuChrome.INK);
        }
        for (int row = 0; row < rows.length; row++) {
            iconRow(graphics, x, y + row, rows[row], width, rgb);
        }
    }

    private static void iconRow(GraphicsManager graphics, int x, int y, int mask, int width, float[] rgb) {
        int column = 0;
        while (column < width) {
            if ((mask & (1 << (width - column - 1))) == 0) {
                column++;
                continue;
            }
            int start = column++;
            while (column < width && (mask & (1 << (width - column - 1))) != 0) column++;
            rect(graphics, x + start, y, column - start, 1, rgb, 255);
        }
    }

    private static boolean usesWarningGlyph(Status status) {
        return status == Status.WARNING || status == Status.ERROR;
    }

    /** {@code percent} of the way from {@code from} to {@code to}; both are {@link MenuChrome} colours. */
    static float[] mix(float[] from, float[] to, int percent) {
        if (percent <= 0) return from;
        float t = Math.min(100, percent) / 100f;
        return new float[] {from[0] + (to[0] - from[0]) * t, from[1] + (to[1] - from[1]) * t,
                from[2] + (to[2] - from[2]) * t};
    }

    private static DebugColor color(float[] rgb) {
        return new DebugColor(Math.round(rgb[0] * 255), Math.round(rgb[1] * 255), Math.round(rgb[2] * 255));
    }

    private static void rect(GraphicsManager graphics, int x, int y, int width, int height, float[] rgb, int alpha) {
        // Neighbouring rectangles share one draw call: a plate and its icon are dozens of them.
        OverlayRectBatchAccess.queueScreenRect(graphics, 224, x, y, x + width, y + height,
                alpha << 24 | Math.round(rgb[0] * 255) << 16 | Math.round(rgb[1] * 255) << 8 | Math.round(rgb[2] * 255));
    }
}
