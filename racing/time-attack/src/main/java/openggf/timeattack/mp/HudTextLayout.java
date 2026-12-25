package openggf.timeattack.mp;

import com.openggf.mods.ModMessages;
import openggf.timeattack.TimeAttackTimeFormat;
import openggf.timeattack.ui.LocalizedText;
import com.openggf.mods.ui.CompactFont;
import com.openggf.mods.ui.PixelCanvas;
import com.openggf.mods.ui.NameFont;
import com.openggf.net.protocol.ControlMessage;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

/** Pure text composition for the multiplayer HUD. */
public final class HudTextLayout {
    /** Widest right-hand panel: 21 compact-font columns, about 44% of a native 320-pixel view. */
    public static final int PANEL_WIDTH = 140;
    /** How wide that panel may get when a language needs more than {@link #PANEL_WIDTH} for one of its lines. */
    public static final int WIDEST_PANEL = 220;
    public static final int LINE_HEIGHT = 9;
    /** Rows that show a player's name use the name font's taller line, so any script fits. */
    public static final int NAME_LINE_HEIGHT = NameFont.LINE_HEIGHT;
    /**
     * The room panel's top: the top-right corner, now that Time Attack's own clock panel has moved
     * under the native HUD rows (the game's TIME shows the attempt's clock).
     */
    public static final int ROOM_TOP = 4;
    /**
     * Native HUD x of its row labels; a left-anchored panel's text lines up with them when the
     * panel starts {@link #TEXT_INSET} pixels to the left.
     */
    public static final int NATIVE_LABEL_X = 16;
    public static final int WHITE = 0xFFF5F8FF;
    public static final int MUTED = 0xFFB9CADC;
    public static final int ACCENT = 0xFF67DDF5;
    public static final int GOLD = 0xFFFFDD67;
    /** Warnings: the Competition cutoff and the UNVERIFIED board label. */
    public static final int AMBER = 0xFFFFB840;
    /** Translucent enough to keep the level readable behind the white text. */
    public static final int FILL = 0xC8122032;
    public static final int TEXT_INSET = 6;
    /** Panel rows start here, below its top edge. */
    private static final int ROWS_TOP = 2;
    private static final int SUFFIX_GAP = 6;
    /** A name row asks for at least this much of the name before the panel cuts it. */
    private static final int NAME_ROOM = 48;

    /**
     * One panel row in the compact font. A name row also shows a player's name in the name font
     * and their colour after {@code text}, with {@code suffix} (a time or AHEAD/BEHIND) right-aligned
     * in the compact font, so the column stays put whatever script or length the name has. Text the
     * compact font does not cover uses the faces of {@link LocalizedText}; when a plain row needs
     * them, so do the panel's other plain rows ({@code names} below).
     *
     * @param name      the player's name, or null for a plain row
     * @param nameColor the name's {@code 0xAARRGGBB}
     */
    public record Line(String text, int color, String name, int nameColor, String suffix, int suffixColor) {
        public Line(String text, int color) {
            this(text, color, null, 0, "");
        }

        /** A row whose suffix shares the row's colour. */
        public Line(String text, int color, String name, int nameColor, String suffix) {
            this(text, color, name, nameColor, suffix, color);
        }

        public Line {
            suffix = suffix == null ? "" : suffix;
        }

        /** A plain compact row with {@code suffix} right-aligned in its own colour (an amber UNVERIFIED). */
        public static Line split(String text, int color, String suffix, int suffixColor) {
            return new Line(text, color, null, 0, suffix, suffixColor);
        }

        /** A row showing {@code prefix}, then {@code name} in {@code nameColor}, then {@code suffix} on the right. */
        public static Line named(String prefix, String name, int nameColor, String suffix, int color) {
            return new Line(prefix, color, name.replaceAll("[\\r\\n\\t]", " "), nameColor, suffix);
        }

        public boolean hasName() {
            return name != null;
        }

        /** The row's height in a panel whose plain rows are all in the compact font. */
        public int height() {
            return height(false);
        }

        int height(boolean names) {
            if (LocalizedText.needsShaping(text) || LocalizedText.needsShaping(suffix)
                    || hasName() && LocalizedText.needsShaping(name)) return LocalizedText.SHAPED_LINE;
            return hasName() || names || !covers(text) || !covers(suffix) ? NAME_LINE_HEIGHT : LINE_HEIGHT;
        }

        /** Everything the row shows, as one string (tests and logs). */
        public String plain() {
            return (hasName() ? text + name : text) + (suffix.isEmpty() ? "" : " " + suffix);
        }

        /** The row's width, with a gap before a right-aligned suffix, in a panel like that of {@link #height()}. */
        public int width() {
            return width(false);
        }

        int width(boolean names) {
            return fixedWidth(names) + (hasName() ? LocalizedText.bodyWidth(null, name) : 0);
        }

        /** {@link #width} without the name, which is the part that may be cut. */
        private int fixedWidth(boolean names) {
            boolean face = names && !hasName();
            return (text.isEmpty() ? 0 : compactWidth(text, face) + (hasName() ? 1 : 0))
                    + (suffix.isEmpty() ? 0 : SUFFIX_GAP + compactWidth(suffix, face));
        }

        /** The width a panel should offer the row: all of it, or enough to recognise its name. */
        private int wantedWidth(boolean names) {
            return hasName() ? fixedWidth(names) + Math.min(NAME_ROOM, LocalizedText.bodyWidth(null, name)) : width(names);
        }
    }

    private static boolean covers(String text) {
        return LocalizedText.compactCovers(text, true);
    }

    /** Whether {@code lines} have a plain row that needs more than the compact font, so all of them leave it. */
    private static boolean names(List<Line> lines) {
        return lines.stream().anyMatch(line -> !line.hasName() && !(covers(line.text()) && covers(line.suffix())));
    }

    /** Width of {@link #compact(PixelCanvas, String, int, int, int, boolean)}. */
    public static int compactWidth(String text, boolean names) {
        return !names && covers(text) ? CompactFont.width(text, 1) : LocalizedText.compactWidth(null, text, true);
    }

    /** {@code text} cut to {@code pixels} as {@link #compact(PixelCanvas, String, int, int, int, boolean)} draws it. */
    public static String fitCompact(String text, int pixels, boolean names) {
        return !names && covers(text) ? CompactFont.fit(text, pixels, 1)
                : LocalizedText.fitCompact(null, text, pixels, "en", true);
    }

    /** Height of a panel of {@code lines}. */
    public static int panelHeight(List<Line> lines) {
        boolean names = names(lines);
        return 2 * ROWS_TOP + lines.stream().mapToInt(line -> line.height(names)).sum();
    }

    /** Right-anchored, measured panel. Every text line is fitted before drawing. */
    public record Panel(int x, int y, int width, int height, List<Line> lines, int accent) {
        public Panel { lines = List.copyOf(lines); }

        /** Screen y of row {@code index}, or of the end of the rows. */
        public int rowTop(int index) {
            boolean names = names(lines);
            return y + ROWS_TOP + lines.stream().limit(index).mapToInt(line -> line.height(names)).sum();
        }
    }

    /**
     * Shrinks to the widest fitted line. It is at most {@code desiredWidth} wide, or up to
     * {@link #WIDEST_PANEL} when a line would lose more than part of a name at that width.
     */
    public static Panel panel(int viewportWidth, int top, int desiredWidth,
                              List<Line> lines, int accent) {
        // Reserve the left 100 pixels for the stock SCORE/TIME/RINGS and lives HUD.
        boolean names = names(lines);
        int wanted = Math.min(WIDEST_PANEL, 12 + lines.stream().mapToInt(line -> line.wantedWidth(names)).max().orElse(0));
        int maximum = Math.max(1, Math.min(Math.max(desiredWidth, wanted), viewportWidth - 104));
        Panel panel = panelAt(0, top, maximum, lines, accent);
        return new Panel(viewportWidth - panel.width() - 4, top, panel.width(), panel.height(), panel.lines(), accent);
    }

    /** A panel whose left edge is {@code x}, as wide as its widest line (at most {@code maxWidth}). */
    public static Panel panelAt(int x, int top, int maxWidth, List<Line> lines, int accent) {
        boolean names = names(lines);
        List<Line> fitted = lines.stream().map(line -> fit(line, maxWidth - 12, names)).toList();
        int text = fitted.stream().mapToInt(line -> line.width(names)).max().orElse(0);
        return new Panel(x, top, Math.min(maxWidth, text + 12), panelHeight(fitted), fitted, accent);
    }

    /** Fits a row into {@code pixels}: plain rows by characters, name rows by cutting the name (whole graphemes). */
    private static Line fit(Line line, int pixels, boolean names) {
        if (line.width(names) <= pixels) return line;
        if (!line.hasName()) return new Line(fitCompact(line.text(), pixels, names), line.color());
        Line fitted = line.fixedWidth(false) <= pixels ? line : new Line(fitCompact(line.text(), pixels, false),
                line.color(), line.name(), line.nameColor(), "", line.suffixColor());
        String name = LocalizedText.fitBody(null, line.name(), Math.max(0, pixels - fitted.fixedWidth(false)), "en");
        return new Line(fitted.text(), line.color(), name, line.nameColor(), fitted.suffix(), line.suffixColor());
    }

    public static int panelHeight(int lines) {
        return 4 + LINE_HEIGHT * lines;
    }

    /** Top of the one-line strip the run clock collapses to after the act is cleared. */
    public static int finishStripTop(int viewportHeight) {
        return finishStripTop(viewportHeight, null);
    }

    /** As {@link #finishStripTop(int)}, for the strip in the language of {@code messages}. */
    public static int finishStripTop(int viewportHeight, ModMessages messages) {
        int height = messages == null ? panelHeight(1) : List.of("hud.finish.finished", "hud.finish.new_best").stream()
                .mapToInt(id -> panelHeight(List.of(new Line(messages.text(id, Map.of("time", "")), WHITE))))
                .max().orElseThrow();
        return viewportHeight - 4 - height;
    }

    /** Top of a panel of {@code lines} stacked just above the finish strip, clear of the stock act-clear card. */
    public static int aboveFinishStrip(int viewportHeight, List<Line> lines, ModMessages messages) {
        return finishStripTop(viewportHeight, messages) - 3 - panelHeight(lines);
    }

    /** Rows from the top of a row {@code height} high to its capitals, which all its faces share. */
    static int capitalsTop(int height) {
        return switch (height) {
            case LINE_HEIGHT -> 1;
            case NAME_LINE_HEIGHT -> 3;
            default -> 5;
        };
    }

    public static void drawPanel(PixelCanvas canvas, Panel panel) {
        canvas.fill(panel.x(), panel.y(), panel.width(), panel.height(), FILL);
        canvas.fill(panel.x(), panel.y(), 2, panel.height(), panel.accent());
        boolean names = names(panel.lines());
        int y = panel.y() + ROWS_TOP;
        for (Line line : panel.lines()) {
            int height = line.height(names);
            int capitals = y + capitalsTop(height);
            boolean face = names && !line.hasName();
            int x = panel.x() + TEXT_INSET;
            compact(canvas, line.text(), x, capitals, line.color(), face);
            if (line.hasName()) {
                if (!line.text().isEmpty()) x += compactWidth(line.text(), face) + 1;
                LocalizedText.drawCompact(canvas, line.name(), x, capitals, line.nameColor(), true);
            }
            compact(canvas, line.suffix(), panel.x() + panel.width() - TEXT_INSET - compactWidth(line.suffix(), face),
                    capitals, line.suffixColor(), face);
            y += height;
        }
    }

    /** The swap mark between the two names of a teleport swap ({@code SWAP ⇄ NAME}). */
    public static final char SWAP_MARK = '\u21C4';

    /**
     * Compact capitals, plus {@code "} and {@link #SWAP_MARK}, with their top at {@code y}; text the
     * compact font does not cover uses the faces of {@link LocalizedText#drawCompact}.
     */
    public static void compact(PixelCanvas canvas, String text, int x, int y, int argb) {
        compact(canvas, text, x, y, argb, false);
    }

    /** As {@link #compact(PixelCanvas, String, int, int, int)}; {@code names} is as in {@link LocalizedText#compactWidth}. */
    public static void compact(PixelCanvas canvas, String text, int x, int y, int argb, boolean names) {
        if (names || !covers(text)) {
            LocalizedText.drawCompact(canvas, text, x, y, argb, true);
            return;
        }
        int start = 0;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c != '"' && c != SWAP_MARK) continue;
            if (i > start) CompactFont.draw(canvas, text.substring(start, i), x + start * 6, y, 1, argb);
            int cell = x + i * 6;
            if (c == '"') {
                // Two of CompactFont's apostrophe strokes, two pixels apart.
                for (int mark : new int[] {0, 2}) {
                    canvas.fill(cell + mark + 1, y, 2, 1, argb);
                    canvas.fill(cell + mark + 2, y + 1, 1, 1, argb);
                }
            } else {
                // A right arrow over a left arrow, in the 5x7 cell.
                canvas.fill(cell + 3, y, 1, 1, argb);
                canvas.fill(cell, y + 1, 5, 1, argb);
                canvas.fill(cell + 3, y + 2, 1, 1, argb);
                canvas.fill(cell + 1, y + 4, 1, 1, argb);
                canvas.fill(cell, y + 5, 5, 1, argb);
                canvas.fill(cell + 1, y + 6, 1, 1, argb);
            }
            start = i + 1;
        }
        if (start < text.length()) CompactFont.draw(canvas, text.substring(start), x + start * 6, y, 1, argb);
    }

    /** A line over the level without a panel, with a shadow to keep it readable; {@code y} is as in {@link #compact}. */
    public static void shadowed(PixelCanvas canvas, String text, int x, int y, int argb) {
        // The host's lettering for shaped scripts has its own dark outline.
        if (!LocalizedText.needsShaping(text)) compact(canvas, text, x + 1, y + 1, 0xC0000000);
        compact(canvas, text, x, y, argb);
    }

    public static String clock(long millis) {
        long seconds = Math.max(0, millis) / 1000;
        return "%d:%02d".formatted(seconds / 60, seconds % 60);
    }

    public static List<ControlMessage.StandingsRow> nearbyStandings(
            List<ControlMessage.StandingsRow> standings, int localRank) {
        if (localRank < 1) return List.of();
        List<ControlMessage.StandingsRow> sorted = standings.stream()
                .sorted(java.util.Comparator.comparingInt(ControlMessage.StandingsRow::rank)).toList();
        int index = 0;
        while (index < sorted.size() && sorted.get(index).rank() < localRank) index++;
        int start = Math.max(0, Math.min(index - 1, sorted.size() - 3));
        return sorted.subList(start, Math.min(sorted.size(), start + 3));
    }

    private HudTextLayout() {
    }

    public static String characterBadge(String policy, String character) {
        if (!"OPEN".equals(policy)) {
            return "";
        }
        return character == null || character.isBlank() ? "[?] "
                : "[" + Character.toUpperCase(character.charAt(0)) + "] ";
    }

    public static String standingsLine(ControlMessage.StandingsRow row, String policy) {
        String verification = switch (row.verifyState()) {
            case "PENDING" -> " ..";
            case "VERIFIED" -> " *";
            default -> "";
        };
        return "%2d %-8s %s%s%s".formatted(row.rank(), row.displayName(),
                characterBadge(policy, row.character()),
                TimeAttackTimeFormat.frames(row.bestTimeFrames()), verification);
    }

    public static List<String> podiumLines(List<ControlMessage.StandingsRow> podiumRows,
                                           int localRank,
                                           List<ControlMessage.StandingsRow> standings,
                                           int localSlot, String policy) {
        return podiumLines(podiumRows, localRank, standings, localSlot, policy, null);
    }

    public static List<String> podiumLines(List<ControlMessage.StandingsRow> podiumRows,
                                           int localRank,
                                           List<ControlMessage.StandingsRow> standings,
                                           int localSlot, String policy, ModMessages messages) {
        List<String> lines = new ArrayList<>();
        lines.add(messages == null ? "ROUND OVER" : messages.text("hud.mp.round_over_only"));
        podiumRows.stream().limit(3).map(row -> standingsLine(row, policy))
                .forEach(lines::add);
        lines.add("");
        if (localRank < 0) {
            lines.add(messages == null ? "YOU: no time" : messages.text("hud.mp.podium_you_none"));
        } else {
            ControlMessage.StandingsRow local = standings.stream()
                    .filter(row -> localSlot >= 0 ? row.slot() == localSlot
                            : row.rank() == localRank)
                    .findFirst().orElse(null);
            if (local == null) {
                lines.add(messages == null ? "YOU: #" + localRank
                        : messages.text("hud.mp.podium_you_rank", Map.of("rank", localRank)));
            } else {
                String time = TimeAttackTimeFormat.frames(local.bestTimeFrames());
                lines.add(messages == null ? "YOU: #" + localRank + " " + time
                        : messages.text("hud.mp.podium_you_rank_time", Map.of("rank", localRank, "time", time)));
            }
        }
        return List.copyOf(lines);
    }

    public static List<String> voteLines(List<String> options,
                                         List<ControlMessage.VoteCount> counts,
                                         long remainingMillis,
                                         Function<String, String> labeler) {
        return voteLines(options, counts, remainingMillis, labeler, null);
    }

    public static List<String> voteLines(List<String> options,
                                         List<ControlMessage.VoteCount> counts,
                                         long remainingMillis,
                                         Function<String, String> labeler,
                                         ModMessages messages) {
        List<String> lines = new ArrayList<>();
        long seconds = Math.max(0, remainingMillis / 1000);
        lines.add(messages == null ? "NEXT TRACK - VOTE 1-3 (" + seconds + "s)"
                : messages.text("hud.mp.next_track_vote", Map.of("seconds", (int) seconds)));
        for (int index = 0; index < options.size(); index++) {
            String key = options.get(index);
            int votes = counts.stream().filter(count -> count.trackKey().equals(key))
                    .mapToInt(ControlMessage.VoteCount::votes).findFirst().orElse(0);
            String track = labeler.apply(key);
            lines.add(messages == null ? (index + 1) + " " + track + "   " + votes + " votes"
                    : messages.text("hud.mp.vote_option_line",
                            Map.of("number", index + 1, "track", track, "votes", votes)));
        }
        return List.copyOf(lines);
    }

    public static String voteResultLine(String key, Function<String, String> labeler) {
        return voteResultLine(key, labeler, null);
    }

    public static String voteResultLine(String key, Function<String, String> labeler, ModMessages messages) {
        if (key == null) return "";
        String track = labeler.apply(key);
        return messages == null ? "NEXT: " + track : messages.text("hud.mp.next_result", Map.of("track", track));
    }
}
