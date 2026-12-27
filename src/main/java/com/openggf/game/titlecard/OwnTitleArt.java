package com.openggf.game.titlecard;

import com.openggf.game.CharacterPresentation.Image;
import com.openggf.game.internal.NativeLetteringSource;
import com.openggf.graphics.GraphicsManager;
import com.openggf.graphics.text.HostText;
import com.openggf.graphics.text.HostTextContext;
import com.openggf.graphics.text.HostTextRaster;
import com.openggf.graphics.text.TextFace;
import com.openggf.level.Pattern;
import com.openggf.level.PatternDesc;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.ToIntFunction;

/**
 * The name of a creator's act as title-card artwork. The name is set in the letters of the game's own card when the
 * ROM has every one of them. If only one is missing, the whole name is set in the engine's lettering instead, in the
 * card's colours, so that no name mixes two hands. A long name takes two lines, and smaller lettering after that.
 */
public final class OwnTitleArt {
    /** The letters of a game's card. Without a ROM there are none, and the engine's lettering stands in. */
    public record Letters(Map<Character, Image> images, NativeLetteringSource source) {
        public static final Letters NONE = new Letters(Map.of(), null);

        private boolean has(String text) { return text.chars().allMatch(c -> c == ' ' || images.containsKey((char) c)); }

        /** Pixels from the start of the text to the start of each of its characters, and to its end. */
        private int[] places(String text) {
            int[] places = new int[text.length() + 1];
            for (int i = 0; i < text.length(); i++) {
                char c = text.charAt(i), next = i + 1 < text.length() ? text.charAt(i + 1) : ' ';
                places[i + 1] = places[i] + (c == ' ' ? source.spaceWidth(CARD) : images.get(c).width())
                        + (c == ' ' || next == ' ' ? 0 : source.kerning(CARD, c, next));
            }
            return places;
        }
    }

    /**
     * How a game's card sets a name.
     *
     * @param rows    height of its letters in tiles
     * @param widest  pixels that a line may take
     * @param pitch   pixels from one line to the next
     * @param centred whether the lines are centred on the card's position for the name, or end 128 pixels right of it
     * @param base    pixel row of the letters on which they stand
     * @param scale   how many times its size the engine's lettering takes: 1, 2 or 4
     * @param ink     colour of the letters
     * @param shadow  colour below and right of the letters, or 0
     * @param band    colour that the ROM puts behind the letters from the second tile row on, or 0
     */
    public record Style(int rows, int widest, int pitch, boolean centred, int base, int scale,
                        int ink, int shadow, int band) { }

    /** One line: its pixels as colours of the card's palette line. */
    private record Line(int width, int height, int top, byte[] pixels) { }

    private static final NativeLetteringSource.Face CARD = NativeLetteringSource.Face.TITLE_CARD;
    private static final int TILE = Pattern.PATTERN_WIDTH;

    private final Style style;
    private final List<Line> lines;
    private final List<Pattern> tiles = new ArrayList<>();
    /** For each line, its cells row by row: the number of the tile, or -1 for an empty one. */
    private final List<int[]> cells = new ArrayList<>();

    private OwnTitleArt(Style style, List<Line> lines) {
        this.style = style;
        this.lines = lines;
        for (Line line : lines) cells.add(cut(line));
    }

    public static OwnTitleArt of(String name, Style style, Letters letters) {
        String text = withoutZone(name.strip().replaceAll("\\s+", " ").toUpperCase(Locale.ROOT));
        if (letters.has(text)) {
            ToIntFunction<String> width = line -> letters.places(line)[line.length()];
            var rows = split(text, style.widest(), width);
            if (rows.stream().allMatch(row -> width.applyAsInt(row) <= style.widest()))
                return new OwnTitleArt(style, rows.stream().map(row -> romLine(row, style, letters)).toList());
        }
        var host = HostText.shared();
        var language = HostTextContext.current();
        for (int scale = style.scale(); ; scale /= 2) {
            int most = style.widest() / scale;
            var rows = split(text, most, line -> host.width(line, TextFace.LABEL, language));
            if (rows.stream().anyMatch(row -> host.width(row, TextFace.LABEL, language) > most))
                rows = host.wrap(text, most, TextFace.LABEL, language);
            if (rows.size() > 2) {
                if (scale > 1) continue;
                String rest = text.substring(rows.getFirst().length()).strip();
                rows = List.of(rows.getFirst(), host.fit(rest, most, TextFace.LABEL, language));
            }
            int size = scale;
            return new OwnTitleArt(style, rows.stream().map(row -> hostLine(row, size, style)).toList());
        }
    }

    /** Every card says ZONE below the name, so a name that ends with it does not say it twice. */
    private static String withoutZone(String name) {
        return name.endsWith(" ZONE") ? name.substring(0, name.length() - 5) : name;
    }

    /** The words on one line if they fit, otherwise on the two lines that are most alike. */
    private static List<String> split(String text, int widest, ToIntFunction<String> width) {
        if (width.applyAsInt(text) <= widest) return List.of(text);
        List<String> best = List.of(text);
        int least = Integer.MAX_VALUE;
        for (int at = text.indexOf(' '); at >= 0; at = text.indexOf(' ', at + 1)) {
            var rows = List.of(text.substring(0, at), text.substring(at + 1));
            int wide = rows.stream().mapToInt(width).max().orElseThrow();
            if (wide < least) { least = wide; best = rows; }
        }
        return best;
    }

    private static Line romLine(String text, Style style, Letters letters) {
        int[] places = letters.places(text);
        int width = places[text.length()], height = style.rows() * TILE;
        byte[] pixels = new byte[width * height];
        for (int i = 0; i < text.length(); i++) {
            if (text.charAt(i) == ' ') continue;
            Image letter = letters.images().get(text.charAt(i));
            byte[] colours = letter.pixels();
            for (int at = 0; at < colours.length; at++) {
                int x = places[i] + at % letter.width(), y = at / letter.width();
                // The cards draw the earlier letter on top where two of them overlap.
                if (x < width && y < height && pixels[y * width + x] == 0) pixels[y * width + x] = colours[at];
            }
        }
        return new Line(width, height, 0, pixels);
    }

    private static Line hostLine(String text, int scale, Style style) {
        var shaped = HostText.shared().shape(text, TextFace.LABEL, HostTextContext.current());
        var ink = HostTextRaster.rasterize(shaped);
        boolean[] mask = new boolean[ink.width() * ink.height()];
        for (int i = 0; i < mask.length; i++) mask[i] = (ink.alpha()[i] & 0xff) >= 128;
        int width = ink.width(), height = ink.height();
        for (int size = scale; size > 1; size /= 2) { mask = doubled(mask, width, height); width *= 2; height *= 2; }
        int last = height - 1;
        while (last > 0 && !inked(mask, width, last)) last--;
        // Letters stand where the ROM's stand, unless they reach below the line, as an Arabic name does.
        int top = Math.min(style.base() - (shaped.baseline() - ink.top()) * scale, style.rows() * TILE - 1 - last);
        int above = Math.max(0, -top), wide = width + 1, high = Math.max(style.rows() * TILE, top + last + 2) + above;
        byte[] pixels = new byte[wide * high];
        if (style.band() != 0)
            Arrays.fill(pixels, (above + TILE) * wide, (above + style.rows() * TILE) * wide, (byte) style.band());
        for (int pass = style.shadow() == 0 ? 1 : 0; pass < 2; pass++) {
            for (int y = 0; y <= last; y++) {
                for (int x = 0; x < width; x++) {
                    if (mask[y * width + x])
                        pixels[(y + top + above + 1 - pass) * wide + x + 1 - pass] = (byte) (pass == 0 ? style.shadow() : style.ink());
                }
            }
        }
        return new Line(wide, high, -above, pixels);
    }

    private static boolean inked(boolean[] mask, int width, int row) {
        for (int x = 0; x < width; x++) if (mask[row * width + x]) return true;
        return false;
    }

    /** Twice the size with its stairs filled in (Scale2x), which suits pixel lettering better than plain blocks. */
    private static boolean[] doubled(boolean[] from, int width, int height) {
        boolean[] to = new boolean[width * height * 4];
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                boolean here = from[y * width + x];
                boolean up = y > 0 && from[(y - 1) * width + x], down = y < height - 1 && from[(y + 1) * width + x];
                boolean left = x > 0 && from[y * width + x - 1], right = x < width - 1 && from[y * width + x + 1];
                boolean corner = up != down && left != right;
                int at = y * 4 * width + x * 2;
                to[at] = corner && left == up ? left : here;
                to[at + 1] = corner && up == right ? right : here;
                to[at + width * 2] = corner && left == down ? left : here;
                to[at + width * 2 + 1] = corner && down == right ? right : here;
            }
        }
        return to;
    }

    private int[] cut(Line line) {
        int columns = (line.width() + TILE - 1) / TILE, rows = (line.height() + TILE - 1) / TILE;
        int[] numbers = new int[columns * rows];
        for (int cell = 0; cell < numbers.length; cell++) {
            Pattern tile = new Pattern();
            boolean empty = true;
            for (int i = 0; i < TILE * TILE; i++) {
                int x = cell % columns * TILE + i % TILE, y = cell / columns * TILE + i / TILE;
                byte colour = x < line.width() && y < line.height() ? line.pixels()[y * line.width() + x] : 0;
                if (colour != 0) empty = false;
                tile.setPixel(i % TILE, i / TILE, colour);
            }
            numbers[cell] = empty ? -1 : tiles.size();
            if (!empty) tiles.add(tile);
        }
        return numbers;
    }

    /** Pixels of the widest line. */
    public int width() { return lines.stream().mapToInt(Line::width).max().orElse(0); }

    public int tileCount() { return tiles.size(); }

    public void cache(GraphicsManager graphics, int firstPattern) {
        for (int i = 0; i < tiles.size(); i++) graphics.cachePatternTexture(tiles.get(i), firstPattern + i);
    }

    /** Draws the name where the card's mapping of a zone name has its origin and the top of its letters. */
    public void draw(GraphicsManager graphics, int firstPattern, int originX, int top) {
        for (int row = 0; row < lines.size(); row++) {
            Line line = lines.get(row);
            int columns = (line.width() + TILE - 1) / TILE;
            int x = originX + (style.centred() ? -line.width() / 2 : 128 - line.width());
            int y = top + line.top() - (lines.size() - 1 - row) * style.pitch();
            int[] numbers = cells.get(row);
            for (int cell = 0; cell < numbers.length; cell++) {
                if (numbers[cell] < 0) continue;
                int pattern = firstPattern + numbers[cell];
                graphics.renderPatternWithId(pattern, new PatternDesc(pattern & 0x7ff),
                        x + cell % columns * TILE, y + cell / columns * TILE);
            }
        }
    }
}
