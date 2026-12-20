package typinghog.hub;

import com.openggf.mods.scene.SceneCanvas;
import com.openggf.mods.scene.SceneDraw;
import com.openggf.mods.scene.SceneImage;
import java.util.HashMap;
import java.util.Map;
import typinghog.art.GlyphSheet;
import typinghog.art.PlateFont;

/**
 * The hub's text: the mod's own 5x9 plate face (the same letters badniks carry in play), plus
 * a few extra menu glyphs, packed into one white atlas so each character is one tinted,
 * batched quad. Case-sensitive, fixed {@link PlateFont#ADVANCE}-pixel advance, any integer scale.
 */
final class HubFont {
    static final int W = PlateFont.WIDTH;
    static final int H = PlateFont.HEIGHT;
    static final int ADVANCE = PlateFont.ADVANCE;

    private final SceneImage atlas;
    private final Map<Character, Integer> column = new HashMap<>();

    HubFont(String plateFont, String extra) {
        GlyphSheet base = GlyphSheet.parse(plateFont, W, H);
        StringBuilder alphabet = new StringBuilder(base.alphabet());
        StringBuilder bits = new StringBuilder(base.bits());
        if (extra != null && !extra.isBlank()) {
            GlyphSheet more = GlyphSheet.parse(extra, W, H);
            for (int i = 0; i < more.alphabet().length(); i++) {
                char c = more.alphabet().charAt(i);
                if (alphabet.indexOf(String.valueOf(c)) >= 0) continue;
                alphabet.append(c);
                bits.append(more.bits(), i * W * H, (i + 1) * W * H);
            }
        }
        int count = alphabet.length();
        int width = count * (W + 1);
        int[] pixels = new int[width * H];
        for (int g = 0; g < count; g++) {
            column.put(alphabet.charAt(g), g * (W + 1));
            for (int y = 0; y < H; y++) {
                for (int x = 0; x < W; x++) {
                    if (bits.charAt(g * W * H + y * W + x) == '1') pixels[y * width + g * (W + 1) + x] = 0xFFFFFFFF;
                }
            }
        }
        atlas = new SceneImage(width, H, pixels);
    }

    int width(String text, int scale) {
        return text.isEmpty() ? 0 : (text.length() * ADVANCE - 1) * scale;
    }

    void draw(SceneCanvas c, String text, int x, int y, int argb, int scale) {
        if ((argb >>> 24) == 0) return;
        SceneDraw style = SceneDraw.plain().withTint(argb);
        for (int i = 0; i < text.length(); i++) {
            Integer at = column.get(text.charAt(i));
            if (at != null && text.charAt(i) != ' ') {
                c.drawRegion(atlas, at, 0, W, H, x + i * ADVANCE * scale, y, W * scale, H * scale, style);
            }
        }
    }

    /** Text with a drop shadow one scaled pixel down-right. */
    void shadow(SceneCanvas c, String text, int x, int y, int argb, int scale) {
        int alpha = Math.min(0xC0, (argb >>> 24));
        draw(c, text, x + scale, y + scale, alpha << 24, scale);
        draw(c, text, x, y, argb, scale);
    }

    /** Text with a full outline, for headings over busy backgrounds. */
    void outline(SceneCanvas c, String text, int x, int y, int argb, int outline, int scale) {
        for (int dy = -1; dy <= 1; dy++) {
            for (int dx = -1; dx <= 1; dx++) {
                if (dx != 0 || dy != 0) draw(c, text, x + dx * scale, y + dy * scale, outline, scale);
            }
        }
        draw(c, text, x + scale, y + 2 * scale, outline, scale);
        draw(c, text, x, y, argb, scale);
    }

    /** True when every character of {@code text} has a hub glyph. */
    boolean covers(String text) {
        if (text == null) return true;
        for (int i = 0; i < text.length(); i++) if (text.charAt(i) != ' ' && !column.containsKey(text.charAt(i))) return false;
        return true;
    }

    /** True when every string in {@code texts} can be drawn with the hub font. */
    boolean coversAll(String... texts) {
        for (String text : texts) if (!covers(text)) return false;
        return true;
    }

    /** True when every string in {@code texts} can be drawn with the hub font. */
    boolean coversAll(java.util.Collection<String> texts) {
        for (String text : texts) if (!covers(text)) return false;
        return true;
    }

    /** A wrapped text block with one consistent font choice (never mixed line by line). */
    record Block(java.util.List<String> lines, boolean ownFont, int lineHeight) {
        int height() { return lines.size() * lineHeight; }
    }

    /**
     * Invisible word joiner appended to pure-ASCII lines inside a fallback block so
     * {@link SceneCanvas#text} routes the whole block through {@code HostText} instead of mixing
     * {@code SceneFontAtlas} on ASCII lines with {@code HostText} on accented lines.
     */
    private static final String HOST_MARKER = "\u2060";

    private static String hostString(String text) {
        if (text == null || text.isEmpty()) return "";
        for (int i = 0; i < text.length(); i++) {
            if (text.charAt(i) >= 0x80) return text;
        }
        return text + HOST_MARKER;
    }

    int measure(SceneCanvas c, String text, int scale, boolean own) {
        if (text == null || text.isEmpty()) return 0;
        return own ? width(text, scale) : c.textWidth(hostString(text));
    }

    int measure(SceneCanvas c, String text, int scale) {
        return measure(c, text, scale, covers(text));
    }

    int height(SceneCanvas c, String text, int scale, boolean own) {
        if (text == null || text.isEmpty()) return own ? H * scale : 10;
        return own ? H * scale : Math.max(10, c.textHeight(hostString(text)));
    }

    int height(SceneCanvas c, String text, int scale) {
        return height(c, text, scale, covers(text));
    }

    void drawText(SceneCanvas c, String text, int x, int y, int argb, int scale, boolean own) {
        if (text == null || text.isEmpty()) return;
        if (own) shadow(c, text, x, y, argb, scale);
        else c.text(hostString(text), x, y, argb);
    }

    void drawText(SceneCanvas c, String text, int x, int y, int argb, int scale) {
        drawText(c, text, x, y, argb, scale, covers(text));
    }

    void drawPlain(SceneCanvas c, String text, int x, int y, int argb, int scale, boolean own) {
        if (text == null || text.isEmpty()) return;
        if (own) draw(c, text, x, y, argb, scale);
        else c.text(hostString(text), x, y, argb);
    }

    void drawOutline(SceneCanvas c, String text, int x, int y, int argb, int outline, int scale, boolean own) {
        if (text == null || text.isEmpty()) return;
        if (own) outline(c, text, x, y, argb, outline, scale);
        else c.text(hostString(text), x, y, argb);
    }

    void drawCentred(SceneCanvas c, String text, int cx, int y, int argb, int scale, boolean own) {
        if (text == null || text.isEmpty()) return;
        int w = measure(c, text, scale, own);
        int x = Math.max(2, Math.min(c.width() - w - 2, cx - w / 2));
        drawText(c, text, x, y, argb, scale, own);
    }

    void drawCentred(SceneCanvas c, String text, int cx, int y, int argb, int scale) {
        drawCentred(c, text, cx, y, argb, scale, covers(text));
    }

    void drawRight(SceneCanvas c, String text, int rightX, int y, int argb, int scale, boolean own) {
        if (text == null || text.isEmpty()) return;
        int w = measure(c, text, scale, own);
        drawText(c, text, rightX - w, y, argb, scale, own);
    }

    void drawRight(SceneCanvas c, String text, int rightX, int y, int argb, int scale) {
        drawRight(c, text, rightX, y, argb, scale, covers(text));
    }

    /** Wraps {@code text} as one uniform-font block using BreakIterator for {@code languageTag}. */
    Block layout(SceneCanvas c, String text, int maxWidth, int scale, String languageTag) {
        return layout(c, text, maxWidth, scale, languageTag, false, H * scale + 2);
    }

    Block layout(SceneCanvas c, String text, int maxWidth, int scale, String languageTag,
                 boolean forceFallback, int ownLineHeight) {
        boolean own = !forceFallback && covers(text);
        java.util.List<String> lines = typinghog.ModText.wrap(
                text, maxWidth, s -> measure(c, s, scale, own), languageTag);
        int lh = own ? ownLineHeight : Math.max(10, c.textHeight(hostString(text == null ? "" : text)));
        if (!own) {
            for (String line : lines) {
                if (!line.isEmpty()) lh = Math.max(lh, c.textHeight(hostString(line)));
            }
        }
        return new Block(lines, own, lh);
    }

    void drawBlock(SceneCanvas c, Block block, int x, int y, int maxWidth, int argb, int scale, boolean rtl) {
        int ly = y;
        for (String line : block.lines()) {
            int lx = rtl ? x + Math.max(0, maxWidth - measure(c, line, scale, block.ownFont())) : x;
            drawText(c, line, lx, ly, argb, scale, block.ownFont());
            ly += block.lineHeight();
        }
    }

    void drawBlockCentred(SceneCanvas c, Block block, int cx, int y, int argb, int scale) {
        int ly = y;
        for (String line : block.lines()) {
            drawCentred(c, line, cx, ly, argb, scale, block.ownFont());
            ly += block.lineHeight();
        }
    }

    String fitSingleLine(SceneCanvas c, String text, int maxWidth, int scale, boolean own, String languageTag) {
        return typinghog.ModText.fitSingleLine(
                text, maxWidth, s -> measure(c, s, scale, own), own ? "..." : "\u2026", languageTag);
    }

    /**
     * A keycap label centred in a {@code w} by {@code h} cap. Labels the hub face lacks (é, ß,
     * ñ, ¨...) come from the engine's Unicode {@link com.openggf.mods.ui.NameFont} on caps tall
     * enough for it, otherwise from their unaccented letter.
     */
    void cap(SceneCanvas c, String label, int x, int y, int w, int h, int argb) {
        if (covers(label)) {
            draw(c, label, x + (w - width(label, 1)) / 2, y + (h - H) / 2, argb, 1);
            return;
        }
        if (h >= 11) {
            int lx = x + (w - com.openggf.mods.ui.NameFont.width(label)) / 2;
            int ly = y + (h - com.openggf.mods.ui.NameFont.LINE_HEIGHT) / 2;
            com.openggf.mods.ui.NameFont.glyphs(label, lx, ly, (rx, ry, rw, rh) -> c.fill(rx, ry, rw, rh, argb));
            return;
        }
        String plain = java.text.Normalizer.normalize(label, java.text.Normalizer.Form.NFD).replaceAll("[^\\x20-\\x7E]", "");
        if (!plain.isEmpty() && covers(plain)) draw(c, plain, x + (w - width(plain, 1)) / 2, y + (h - H) / 2, argb, 1);
    }

    void centred(SceneCanvas c, String text, int cx, int y, int argb, int scale) {
        shadow(c, text, cx - width(text, scale) / 2, y, argb, scale);
    }

    void right(SceneCanvas c, String text, int rightX, int y, int argb, int scale) {
        shadow(c, text, rightX - width(text, scale), y, argb, scale);
    }

    /** Wraps text to lines no wider than {@code maxWidth} pixels at {@code scale}. */
    java.util.List<String> wrap(String text, int maxWidth, int scale) {
        java.util.List<String> lines = new java.util.ArrayList<>();
        for (String paragraph : text.split("\n")) {
            StringBuilder line = new StringBuilder();
            for (String word : paragraph.split(" ")) {
                if (word.isEmpty()) continue;
                String candidate = line.isEmpty() ? word : line + " " + word;
                if (!line.isEmpty() && width(candidate, scale) > maxWidth) {
                    lines.add(line.toString());
                    line = new StringBuilder(word);
                } else {
                    line = new StringBuilder(candidate);
                }
            }
            lines.add(line.toString());
        }
        return lines;
    }
}
