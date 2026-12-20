package openggf.timeattack.ui;

import com.openggf.mods.ModMessages;
import com.openggf.mods.scene.SceneCanvas;
import com.openggf.mods.scene.SceneKeys;
import com.openggf.mods.ui.NameFont;

import java.text.BreakIterator;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;
import java.util.function.ToIntFunction;

/**
 * The racing menus' details page: the complete text a compact page can only preview, opened with
 * F1 (R3 on a controller) and read-only. It echoes the engine's details screens: the owning page's
 * title with a DETAILS chip, facts as a label column (every value starts after the widest short
 * label and wraps under itself), section captions, and sentences wrapped at spaces by measured
 * width. A word wider than a line breaks after a path or address separator when it has one, else
 * between graphemes. Wrapping never drops or adds a character, so the rows read in order are the
 * exact text; code points the bundled fonts cannot draw keep their identity as {@code [U+XXXX]}.
 */
public final class FullTextReader {
    /** What a details page says, in order. Blank values and sentences are left out. */
    public static final class Text {
        private final String title;
        private final String context;
        private final List<Entry> entries = new ArrayList<>();

        private Text(String title, String context) {
            this.title = title == null || title.isBlank() ? "DETAILS" : title;
            this.context = context == null ? "" : context;
        }

        /** A page titled {@code title} (the owning page's title, in capitals). */
        public static Text of(String title) { return new Text(title, ""); }

        /** As {@link #of(String)}, with a line under the title saying what the page is about. */
        public static Text of(String title, String context) { return new Text(title, context); }

        /** A caption over the entries that follow; a caption with nothing under it is not shown. */
        public Text section(String caption) {
            if (caption != null && !caption.isBlank()) entries.add(new Entry(Kind.SECTION, caption, ""));
            return this;
        }

        /** A fact: a short label and its complete value. */
        public Text field(String label, String value) {
            if (value != null && !value.isBlank()) entries.add(new Entry(Kind.FIELD, label == null ? "" : label, value));
            return this;
        }

        /** A sentence or a typed line, wrapped across the page. */
        public Text line(String text) {
            if (text != null && !text.isBlank()) entries.add(new Entry(Kind.LINE, "", text));
            return this;
        }

        public String title() { return title; }

        public String context() { return context; }

        /** Every caption, label, value and sentence in order (tests and logs). */
        public String plain() {
            StringBuilder out = new StringBuilder(title);
            if (!context.isEmpty()) out.append(" | ").append(context);
            for (Entry entry : entries) {
                out.append(" | ");
                if (entry.kind() == Kind.FIELD) out.append(entry.label()).append(": ");
                out.append(entry.kind() == Kind.SECTION ? entry.label() : entry.value());
            }
            return out.toString();
        }
    }

    private enum Kind { SECTION, FIELD, LINE }

    private record Entry(Kind kind, String label, String value) { }

    /** One drawn row: a caption, a field's label (on its first row) and value text, or sentence text. */
    private record Row(Kind kind, String label, String text) {
        String plain() { return label + text; }
    }

    private static final int LEFT = MenuPage.MARGIN + 6;
    private static final int LABEL_GAP = 10;

    private final ModMessages messages;
    private Supplier<Text> content;
    private int offset;
    private MenuPage.Keys keys = MenuPage.Keys.keyboard();
    private int capacity = 9;
    private int lineCount;
    private List<String> visible = List.of();

    public FullTextReader() { this(null); }

    public FullTextReader(ModMessages messages) { this.messages = messages; }

    private String t(String id, String fallback) { return messages == null ? fallback : messages.text(id); }

    private String t(String id, Map<String, ?> args, String fallback) {
        return messages == null ? fallback : messages.text(id, args);
    }

    public boolean isOpen() { return content != null; }

    public void open(Supplier<Text> source) {
        content = source;
        offset = 0;
    }

    public void close() { content = null; }

    /**
     * Consumes the entire tick while open (the closing confirm included) and the opening press, so
     * no menu action sees either. Up/Down move a line, Left/Right a page; Back, confirm, Escape and
     * the details key close it.
     */
    public boolean handle(ViewInput input, Supplier<Text> source) {
        keys = MenuPage.Keys.of(input, keys);
        if (!isOpen()) {
            if (!input.details()) return false;
            open(source);
            return true;
        }
        if (input.back() || input.accept() || input.keyPressed(SceneKeys.ESCAPE) || input.details()) {
            close();
            return true;
        }
        int step = input.up() || input.keyPressed(SceneKeys.UP) ? -1
                : input.down() || input.keyPressed(SceneKeys.DOWN) ? 1
                : input.left() || input.keyPressed(SceneKeys.LEFT) ? -capacity
                : input.right() || input.keyPressed(SceneKeys.RIGHT) ? capacity : 0;
        offset = Math.clamp(offset + step, 0, Math.max(0, lineCount - capacity));
        return true;
    }

    /** Plain lines under a plain title, for callers without fields (each string is one sentence). */
    public boolean handleLines(ViewInput input, Supplier<List<String>> source) {
        return handle(input, () -> {
            Text text = Text.of(t("common.details_title", "DETAILS"));
            for (String line : source.get()) text.line(line);
            return text;
        });
    }

    public boolean draw(SceneCanvas canvas) {
        if (!isOpen()) return false;
        Text text = content.get();
        int width = canvas.width();
        String detailsChip = t("common.details", "Details");
        boolean useCanvas = needsCanvas(text);
        ToIntFunction<String> measure = useCanvas
                ? s -> Math.max(NameFont.width(s), canvas.textWidth(s))
                : NameFont::width;
        // The context line sits under the title when it fits there; a longer one opens the body.
        boolean underTitle = measure.applyAsInt(text.context()) <= width - 2 * MenuPage.MARGIN;
        MenuPage.page(canvas, text.title(), detailsChip, underTitle ? text.context() : null);
        List<Row> rows = new ArrayList<>();
        if (!underTitle) {
            for (String line : wrap(readable(text.context()), room(width), measure)) rows.add(new Row(Kind.LINE, "", line));
        }
        int column = labelColumn(text, width, measure);
        rows.addAll(layout(text, width, column, measure));
        int firstRow = 0;
        int lastRow = NameFont.LINE_HEIGHT - 1;
        int shapedHeight = NameFont.LINE_HEIGHT;
        for (Row row : rows) {
            if (useCanvas) {
                shapedHeight = Math.max(shapedHeight, LocalizedText.bodyHeight(canvas, row.plain(), true));
            } else {
                int[] extent = NameFont.extent(row.plain());
                firstRow = Math.min(firstRow, extent[0]);
                lastRow = Math.max(lastRow, extent[1]);
            }
        }
        int pitch = Math.max(lastRow - firstRow + 1, shapedHeight);
        int bodyTop = text.context().isBlank() || !underTitle
                ? MenuPage.HEADER_H + 6
                : MenuPage.bodyTop(canvas, text.context());
        int bodyBottom = MenuPage.FOOTER_Y - 4;
        capacity = Math.max(1, (bodyBottom - bodyTop) / pitch);
        lineCount = rows.size();
        offset = Math.clamp(offset, 0, Math.max(0, lineCount - capacity));
        List<Row> shown = rows.subList(offset, Math.min(rows.size(), offset + capacity));
        visible = shown.stream().map(Row::plain).toList();
        int valueX = LEFT + column;
        int y = bodyTop - firstRow;
        canvas.clip(MenuPage.MARGIN, bodyTop, Math.max(1, width - 2 * MenuPage.MARGIN), capacity * pitch);
        for (Row row : shown) {
            switch (row.kind()) {
                case SECTION -> MenuPage.section(canvas, row.text(), LEFT, y + 3, room(width));
                case FIELD -> {
                    if (!row.label().isEmpty()) LocalizedText.drawBodyLine(canvas, row.label(), LEFT, y, MenuPage.MUTED, useCanvas);
                    LocalizedText.drawBodyLine(canvas, row.text(), valueX, y, MenuPage.TEXT, useCanvas);
                }
                case LINE -> LocalizedText.drawBodyLine(canvas, row.text(), LEFT, y, MenuPage.TEXT, useCanvas);
            }
            y += pitch;
        }
        canvas.unclip();
        MenuPage.scrollbar(canvas, width - MenuPage.MARGIN - 2, bodyTop, capacity * pitch, offset, capacity, lineCount);
        List<MenuPage.Hint> hints = new ArrayList<>();
        boolean scrolls = lineCount > capacity;
        if (scrolls) {
            hints.add(MenuPage.hint(MenuPage.ARROWS_UD, t("common.scroll", "Scroll")));
            hints.add(MenuPage.hint(MenuPage.ARROWS_LR, t("common.page", "Page")));
        }
        hints.add(MenuPage.hint(keys.back(), t("common.close", "Close")));
        String position = scrolls ? t("common.range_of",
                Map.of("start", offset + 1, "end", offset + shown.size(), "total", lineCount),
                (offset + 1) + "-" + (offset + shown.size()) + " of " + lineCount) : "";
        MenuPage.footer(canvas, position, MenuPage.DIM, hints);
        return true;
    }

    /** Text width the rows may use: the margins and the scroll bar's lane stay clear. */
    private static int room(int width) {
        return width - LEFT - MenuPage.MARGIN - 8;
    }

    private static boolean needsCanvas(Text text) {
        if (LocalizedText.needsShaping(text.context())) return true;
        for (Entry entry : text.entries) {
            if (entry.kind() == Kind.SECTION) continue;
            if (LocalizedText.needsShaping(readable(entry.label()))
                    || LocalizedText.needsShaping(readable(entry.value()))) {
                return true;
            }
        }
        return false;
    }

    /** The value column: the widest field label and a gap, at most two fifths of the row. */
    private static int labelColumn(Text text, int width, ToIntFunction<String> measure) {
        int widest = 0;
        for (Entry entry : text.entries) {
            if (entry.kind() == Kind.FIELD) {
                widest = Math.max(widest, measure.applyAsInt(readable(entry.label())));
            }
        }
        return widest == 0 ? 0 : Math.min(widest + LABEL_GAP, room(width) * 2 / 5);
    }

    private static List<Row> layout(Text text, int width, int column, ToIntFunction<String> measure) {
        int room = room(width);
        List<Row> rows = new ArrayList<>();
        for (int index = 0; index < text.entries.size(); index++) {
            Entry entry = text.entries.get(index);
            switch (entry.kind()) {
                case SECTION -> {
                    boolean followed = index + 1 < text.entries.size()
                            && text.entries.get(index + 1).kind() != Kind.SECTION;
                    if (followed) rows.add(new Row(Kind.SECTION, "", entry.label()));
                }
                case FIELD -> {
                    String label = readable(entry.label());
                    // User-authored labels (such as pool names) need the same lossless fallback
                    // and wrapping as values, including when fallback notation widens a name.
                    boolean own = measure.applyAsInt(label) + LABEL_GAP > column;
                    if (own) {
                        for (String line : wrap(label, room, measure)) rows.add(new Row(Kind.FIELD, line, ""));
                    }
                    boolean first = !own;
                    for (String part : readable(entry.value()).split("\\R", -1)) {
                        for (String line : wrap(part, room - column, measure)) {
                            rows.add(new Row(Kind.FIELD, first ? label : "", line));
                            first = false;
                        }
                    }
                }
                case LINE -> {
                    for (String part : readable(entry.value()).split("\\R", -1)) {
                        for (String line : wrap(part, room, measure)) rows.add(new Row(Kind.LINE, "", line));
                    }
                }
            }
        }
        return rows;
    }

    /**
     * {@link NameFont} rows no wider than {@code width}, broken after the spaces between words (the
     * space stays at the end of its row, so the rows joined are exactly {@code text}). A word wider
     * than a row breaks after its last fitting separator ({@code / . - _ : ? & = #}) or grapheme.
     */
    public static List<String> wrap(String text, int width) {
        return wrap(text, width, NameFont::width);
    }

    private static List<String> wrap(String text, int width, ToIntFunction<String> measure) {
        List<String> lines = new ArrayList<>();
        StringBuilder line = new StringBuilder();
        int index = 0;
        while (index < text.length()) {
            int end = index;
            while (end < text.length() && text.charAt(end) != ' ') end++;
            while (end < text.length() && text.charAt(end) == ' ') end++;
            String token = text.substring(index, end);
            if (measure.applyAsInt(line + token) <= width) {
                line.append(token);
            } else if (measure.applyAsInt(token) <= width) {
                lines.add(line.toString());
                line.setLength(0);
                line.append(token);
            } else {
                if (line.length() > 0) lines.add(line.toString());
                line.setLength(0);
                List<String> pieces = breakWord(token, width, measure);
                lines.addAll(pieces.subList(0, pieces.size() - 1));
                line.append(pieces.getLast());
            }
            index = end;
        }
        lines.add(line.toString());
        return lines;
    }

    private static final String SEPARATORS = "/.-_:?&=#";

    /** Splits one word into rows of at most {@code width}, after a separator where one fits. */
    private static List<String> breakWord(String word, int width, ToIntFunction<String> measure) {
        List<String> pieces = new ArrayList<>();
        BreakIterator graphemes = BreakIterator.getCharacterInstance();
        graphemes.setText(word);
        int start = 0;
        int lastSeparator = -1;
        int previous = 0;
        for (int end = graphemes.next(); end != BreakIterator.DONE; previous = end, end = graphemes.next()) {
            String cluster = word.substring(previous, end);
            if (previous > start && measure.applyAsInt(word.substring(start, end)) > width) {
                // Prefer the last separator in the second half of the row, so short heads stay whole.
                int cut = lastSeparator > start && measure.applyAsInt(word.substring(start, lastSeparator)) >= width / 2
                        ? lastSeparator : previous;
                pieces.add(word.substring(start, cut));
                start = cut;
                lastSeparator = -1;
            }
            if (cluster.length() == 1 && SEPARATORS.indexOf(cluster.charAt(0)) >= 0) lastSeparator = end;
        }
        pieces.add(word.substring(start));
        return pieces;
    }

    /** Missing glyphs keep their exact identity in this bitmap-font reader. */
    public static String readable(String value) {
        StringBuilder out = new StringBuilder();
        value.codePoints().forEach(cp -> {
            if (cp == '\n' || cp == '\r' || NameFont.covers(cp)
                    && !Character.isISOControl(cp) && Character.getType(cp) != Character.FORMAT)
                out.appendCodePoint(cp);
            else out.append("[U+").append(Integer.toHexString(cp).toUpperCase(java.util.Locale.ROOT)).append(']');
        });
        return out.toString();
    }

    public int firstVisibleLine() { return offset; }

    /** The exact complete strings sent to the font on the last drawn page (label and value per row). */
    public List<String> visibleLines() { return visible; }
}
