package hardened;

import com.openggf.control.ButtonPrompts;
import com.openggf.control.InputHandler;
import com.openggf.control.MenuInput;
import com.openggf.graphics.GraphicsManager;
import com.openggf.mods.ModMessages;
import com.openggf.mods.ui.CompactFont;
import com.openggf.mods.ui.LevelOverlayCanvas;

import java.text.BreakIterator;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Screen-space UI using the supported pixel canvas and integer-scaled compact type. */
final class Canvas {
    static final int WIDTH = 320, HEIGHT = 224;
    /** Keep the existing short lines and do not fill the entire panel with text. */
    static final int LINE_CHARS = 31;
    static final int GOLD = 0xFFE3A3, MINT = 0xD5EFDC, SAGE = 0xA4D0BB, MUTED = 0xB9CEC5;
    static final int AMBER = 0xFFCF74, ALERT = 0xFF6A4D, CLEAR = 0x9CEB9C, INK = 0x102326;
    private static final String COMPACT_EXTRA = " .:-_/+><=!?%[]()*, '&;@$#";
    private final ModMessages messages;
    private LevelOverlayCanvas pixels;
    private String confirm = "ENTER", back = "ESC", direction = "ARROWS", start = "START";

    Canvas() { this(null); }
    Canvas(ModMessages messages) { this.messages = messages; }

    /** The host owns graphics. Keep the drawing surface only during this callback. */
    void draw(GraphicsManager graphics, Runnable body) {
        pixels = new LevelOverlayCanvas(graphics, WIDTH, HEIGHT);
        try {
            body.run();
            graphics.flushScreenSpace();
        } finally {
            pixels = null;
        }
    }
    void rect(int x, int y, int w, int h, int rgb, float alpha) {
        pixels.fill(x, y, w, h, Math.round(255 * Math.clamp(alpha, 0f, 1f)) << 24 | rgb);
    }
    void rect(int x, int y, int w, int h, int rgb) { rect(x, y, w, h, rgb, 1); }
    void border(int x, int y, int w, int h, int rgb) {
        rect(x, y, w, 1, rgb); rect(x, y + h - 1, w, 1, rgb);
        rect(x, y, 1, h, rgb); rect(x + w - 1, y, 1, h, rgb);
    }
    static boolean fitsCompact(String value) {
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            boolean asciiAlnum = (c >= 'A' && c <= 'Z') || (c >= 'a' && c <= 'z') || (c >= '0' && c <= '9');
            if (!asciiAlnum && COMPACT_EXTRA.indexOf(c) < 0) return false;
        }
        return true;
    }
    /** Arabic, Devanagari, Bengali and Thai: the host draws their joined or stacked letters in a taller line. */
    static boolean tall(String value) {
        return value.chars().anyMatch(c -> c >= 0x0600 && c <= 0x06FF || c >= 0x0900 && c <= 0x09FF
                || c >= 0x0E00 && c <= 0x0E7F);
    }
    void label(String value, int x, int y, int rgb, int scale) {
        if (fitsCompact(value)) {
            CompactFont.shadowed(pixels, value, x, y, scale, 0xff000000 | rgb, 0xff000000);
        } else {
            // A tall line starts higher, so it stands on about the same row as the others.
            pixels.text(value, x, tall(value) ? y - 4 : y, 0xff000000 | rgb);
        }
    }
    void label(String value, int x, int y, int rgb) { label(value, x, y, rgb, 1); }
    int width(String value, int scale) {
        if (fitsCompact(value)) return CompactFont.width(value, scale);
        return pixels != null ? pixels.textWidth(value) : value.length() * 8;
    }
    void center(String value, int y, int rgb, int scale) {
        label(value, Math.max(4, (WIDTH - width(value, scale)) / 2), y, rgb, scale);
    }
    void center(String value, int y, int rgb) { center(value, y, rgb, 1); }
    /** Headline at 2x when it fits the panel, otherwise at the always-legible 1x. */
    void headline(String value, int y, int rgb) {
        boolean doubleScale = fitsCompact(value) && CompactFont.width(value, 2) <= WIDTH - 28;
        int scale = doubleScale ? 2 : 1;
        center(value, doubleScale ? y : y + (fitsCompact(value) ? 5 : 2), rgb, scale);
    }
    /** Centered greedy word wrap for runtime text such as a fault reason. */
    int centerWrapped(String value, int y, int rgb, int maxLines) {
        String tag = messages != null ? messages.languageTag() : "en";
        var lines = wrapPixels(value, WIDTH - 36, tag);
        int count = Math.min(maxLines, lines.size());
        int pitch = fitsCompact(value) ? 12 : 16;
        for (int line = 0; line < count; line++) center(lines.get(line), y + line * pitch, rgb);
        return count;
    }
    List<String> wrapPixels(String value, int maxWidth, String languageTag) {
        var lines = new ArrayList<String>();
        for (String paragraph : value.split("\n", -1)) {
            String trimmed = paragraph.strip();
            if (trimmed.isEmpty()) continue;
            BreakIterator breaks = BreakIterator.getLineInstance(Locale.forLanguageTag(languageTag));
            breaks.setText(trimmed);
            StringBuilder current = new StringBuilder();
            int start = breaks.first();
            for (int end = breaks.next(); end != BreakIterator.DONE; start = end, end = breaks.next()) {
                String token = trimmed.substring(start, end);
                String candidate = (current.toString() + token).stripTrailing();
                if (!current.isEmpty() && width(candidate, 1) > maxWidth) {
                    lines.add(current.toString().stripTrailing());
                    current.setLength(0);
                    current.append(token.stripLeading());
                } else {
                    current.append(token);
                }
            }
            if (!current.isEmpty()) lines.add(current.toString().stripTrailing());
        }
        return lines;
    }
    static List<String> wrap(String value, int limit) {
        var lines = new ArrayList<String>();
        var line = new StringBuilder();
        for (String word : value.trim().split("\\s+")) {
            if (word.length() > limit) word = word.substring(0, limit);
            if (!line.isEmpty() && line.length() + 1 + word.length() > limit) {
                lines.add(line.toString()); line.setLength(0);
            }
            if (!line.isEmpty()) line.append(' ');
            line.append(word);
        }
        if (!line.isEmpty()) lines.add(line.toString());
        return lines;
    }
    void panel(int y, int height) {
        rect(10, y + 2, 300, height, 0x000000, .65f);
        rect(8, y, 304, height, INK, .96f);
        border(8, y, 304, height, 0x87B89C);
    }
    /** Selected-row bar with arrow cursors, matching the title and result menus. */
    void option(String value, int y, boolean selected, int blinkTick) {
        boolean compact = fitsCompact(value);
        if (selected) {
            rect(24, y - 3, 272, compact ? 15 : 18, 0x3E6650);
            border(24, y - 3, 272, compact ? 15 : 18, 0x6E9C80);
            int nudge = blinkTick / 16 % 2;
            label(">", 30 + nudge, compact ? y : y + 2, AMBER);
            label("<", 282 - nudge, compact ? y : y + 2, AMBER);
        }
        center(value, compact ? y : y - 1, selected ? GOLD : MUTED);
    }

    /**
     * Refreshes prompt labels from the live bindings: a keyboard player sees their keys,
     * a pad player sees the pad family's buttons. Presentation only; never gameplay state.
     */
    void refreshPrompts(InputHandler input) {
        if (input == null) return;
        confirm = upper(MenuInput.confirmLabel(input));
        back = upper(MenuInput.backLabel(input));
        direction = upper(MenuInput.directionLabel(input));
        start = ButtonPrompts.label(input, 0, ButtonPrompts.Button.START).map(Canvas::upper).orElse("START");
    }
    String confirmPrompt() { return confirm; }
    String backPrompt() { return back; }
    String directionPrompt() { return direction; }
    String startPrompt() { return start; }
    private static String upper(String value) { return value.toUpperCase(Locale.ROOT); }

    /** UI-only crowned-spore emblem; mirrors the in-world crown. No ROM gameplay art is synthesized. */
    void warning(int x, int y, int tick, boolean danger) {
        int crown = danger && tick / 12 % 2 == 0 ? ALERT : AMBER;
        // Dark outline first, then the cap, stem and crown spikes.
        rect(x - 17, y - 9, 34, 7, 0x061012); rect(x - 13, y - 13, 26, 5, 0x061012);
        rect(x - 6, y - 3, 12, 14, 0x061012);
        rect(x - 16, y - 8, 32, 5, 0xE07A3C); rect(x - 12, y - 12, 24, 4, 0xF2A050);
        rect(x - 5, y - 3, 10, 13, 0x87B89C);
        rect(x - 1, y - 1, 2, 6, INK); rect(x - 1, y + 6, 2, 2, INK);
        for (int spike = -1; spike <= 1; spike++) {
            int height = spike == 0 ? 6 : 4, cx = x + spike * 8;
            rect(cx - 2, y - 13 - height, 5, height + 1, 0x061012);
            rect(cx - 1, y - 12 - height, 3, height - 2, crown);
            rect(cx, y - 13 - height, 1, 2, crown);
        }
    }
}
