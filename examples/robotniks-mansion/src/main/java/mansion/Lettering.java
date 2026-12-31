package mansion;

import com.openggf.mods.ModMessages;
import com.openggf.mods.scene.SceneCanvas;
import com.openggf.mods.scene.SceneDraw;
import com.openggf.mods.scene.SceneImage;
import com.openggf.mods.ui.PixelCanvas;
import com.openggf.mods.ui.SceneMenuChrome;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

import static com.openggf.mods.ui.MenuTheme.*;

/** Rasterise once, including the host's shaping and line breaking for joined scripts. */
final class Lettering {
    private static final int W = 512, H = 224;
    private static final int MAX_CUE = 112;
    private final Paper paper = new Paper(W, H);
    private final Map<String, Words> cache = new HashMap<>();
    private final ModMessages messages;
    private final boolean rightToLeft;
    final String language;
    final String key, back;
    final SceneDraw normal = SceneDraw.plain(), gold = normal.withTint(GOLD), blue = normal.withTint(CYAN),
            quiet = normal.withTint(MUTED), red = normal.withTint(RED), green = normal.withTint(GREEN);
    private final SceneImage badges;
    private final Badge[] tips = new Badge[House.Tip.values().length];
    private final Badge[] cues = new Badge[Prompt.Cue.values().length];
    private final Badge[] speech = new Badge[Arrival.Speech.values().length];
    private final Badge[] rooms = new Badge[Room.values().length];
    private final Badge[] names = new Badge[rooms.length], titles = new Badge[rooms.length];
    private final Badge saved, unsaved, practice, tails, next;
    private final Badge[] numbers = new Badge[10];

    Lettering(ModMessages messages, String key, String back) {
        this.messages = messages;
        this.language = messages.languageTag();
        rightToLeft = language.equals("ar") || language.equals("ur");
        this.key = key;
        this.back = back;
        Strip strip = new Strip();
        for (House.Tip tip : House.Tip.values()) {
            if (tip == House.Tip.NONE) continue;
            int ink = switch (tip) {
                case GOLD, TAP, SECRET, FOIL, RING -> GOLD;
                case FLEE, AGAIN, LOCKED, DODGE -> RED;
                case CAUGHT, SNAP, FITTING -> GREEN;
                case BAIT -> GOLD;
                default -> TEXT;
            };
            tips[tip.ordinal()] = badge(strip, messages.text("tip." + tip.name().toLowerCase(Locale.ROOT)), "", ink);
        }
        for (Prompt.Cue cue : Prompt.Cue.values()) {
            String cap = switch (cue) {
                case PULL, BRACE, SWITCH, DUCK, STILL -> "";
                default -> key;
            };
            int ink = cue == Prompt.Cue.RELEASE || cue == Prompt.Cue.TAP ? GOLD : TEXT;
            cues[cue.ordinal()] = badge(strip, messages.text("cue." + cue.name().toLowerCase(Locale.ROOT)), cap, ink);
        }
        for (Room room : Room.values()) {
            rooms[room.ordinal()] = badge(strip, messages.text("place." + room.id), "", TEXT);
            if (room.boss()) {
                String guest = room.guest(room.first).name().toLowerCase(Locale.ROOT);
                names[room.ordinal()] = gild(strip, messages.text("sticker." + guest));
                titles[room.ordinal()] = badge(strip, messages.text("title." + guest), "", TEXT);
            }
        }
        practice = badge(strip, messages.text("ui.practice"), "", GOLD);
        tails = badge(strip, messages.text("who.tails"), "", GOLD);
        // Sharing the page-turn hint keeps the caption sheet resident
        // even when the player takes their time reading a story page.
        next = badge(strip, messages.text("ui.more"), key, TEXT);
        for (Arrival.Speech line : Arrival.Speech.values()) {
            String text = messages.text("story." + line.name().toLowerCase(Locale.ROOT));
            Arrays.fill(paper.pixels, 0);
            paper.right = rightToLeft ? 184 : 0;
            int h = SceneMenuChrome.paragraph(paper, text, 0, 0, 184, TEXT);
            paper.right = 0;
            h = paper.trimLeading(h);
            if (rightToLeft) paper.trimLeft(h);
            speech[line.ordinal()] = strip.add(paper.pixels, paper.inkWidth(0, h), h);
        }
        saved = badge(strip, messages.text("save.saved"), "", GREEN);
        unsaved = badge(strip, messages.text("save.warning"), "", RED);
        for (int i = 0; i < numbers.length; i++) numbers[i] = badge(strip, Integer.toString(i), "", GOLD);
        badges = strip.image();
    }

    private record Badge(int x, int y, int width, int height) { }

    /** Emboss the actual shaped name, including translated names, once on
     * entry. Size by ink bounds so short names fill the same inscription. */
    private Badge gild(Strip strip, String name) {
        Arrays.fill(paper.pixels, 0);
        int lines = SceneMenuChrome.paragraph(paper, name.toUpperCase(Locale.ROOT), 0, 0, W, 0xffffffff);
        int h = paper.trimLeading(lines), w = paper.inkWidth(0, h);
        int width = Math.min(170, w * 3);
        int height = Math.min(28, h * (w > 94 ? 2 : 3));
        int[] image = new int[(height + 4) * W];
        for (int y = height - 1; y >= 0; y--) {
            int tone = y * 10 / height;
            int gold = tone < 2 ? 0xffffffdb : tone < 4 ? 0xffffdb49
                    : tone == 4 ? 0xffffb624 : tone == 5 ? 0xffff9200 : tone < 9 ? 0xffffdb49 : 0xffffb624;
            for (int x = width - 1; x >= 0; x--) {
                int p = paper.pixels[y * h / height * W + x * w / width];
                if ((p & 0xff) < 128) continue; // outline supplied by a shaped face
                int at = y * W + x;
                if (image[at + 3 * W + 2] == 0) image[at + 3 * W + 2] = 0xff490024;
                if (image[at + 2 * W] == 0) image[at + 2 * W] = 0xff924900;
                if (image[at + W + 1] == 0) image[at + W + 1] = 0xffdb6d00;
                image[at] = gold;
            }
        }
        return strip.add(image, width + 2, height + 3);
    }

    void entrance(SceneCanvas c, Room room, int x, int y) {
        int n = room.ordinal();
        stamp(c, rooms[n], x, y - 36, 110);
        Badge b = names[n];
        c.drawRegion(badges, b.x, b.y, b.width, b.height, x - b.width / 2, y - 5 - b.height / 2,
                b.width, b.height, normal);
        stamp(c, titles[n], x, y + 29, 168);
    }

    private Badge badge(Strip strip, String text, String cap, int ink) {
        int xp = cap.isEmpty() ? 0 : SceneMenuChrome.capWidth(cap) + 5;
        Arrays.fill(paper.pixels, 0);
        int h = SceneMenuChrome.paragraph(paper, text, xp, 0, W - xp, ink);
        if (!cap.isEmpty()) SceneMenuChrome.cap(paper, 0, (h - 11) / 2, cap);
        if (h > 18) h = paper.trimLeading(h);
        return strip.add(paper.pixels, paper.inkWidth(0, h), h);
    }

    // Pack captions side by side. Long device labels may need another
    // row, but only the occupied portion becomes a texture.
    private static final class Strip {
        int[] pixels = new int[W * H];
        int column, top, row;

        Badge add(int[] source, int w, int h) {
            if (column + w > W) {
                column = 0;
                top = row;
            }
            int x = column;
            column += w + 1;
            row = Math.max(row, top + h + 1);
            if (row * W > pixels.length) pixels = Arrays.copyOf(pixels, Math.max(row * W, pixels.length * 2));
            for (int i = 0; i < h; i++)
                System.arraycopy(source, i * W, pixels, (top + i) * W + x, w);
            return new Badge(x, top, w, h);
        }

        SceneImage image() { return new SceneImage(W, row, Arrays.copyOf(pixels, row * W)); }
    }

    private void stamp(SceneCanvas c, Badge mark, int middle, int cy, int maxWidth) {
        int w = Math.min(maxWidth, mark.width);
        int h = Math.min(18, mark.height);
        c.drawRegion(badges, mark.x, mark.y, mark.width, mark.height, middle - w / 2, cy - h / 2, w, h, normal);
    }

    int width(Prompt.Cue cue) { return Math.min(MAX_CUE, cues[cue.ordinal()].width); }
    void cue(SceneCanvas c, Prompt.Cue cue, int x, int y) { stamp(c, cues[cue.ordinal()], x, y, MAX_CUE); }
    int width(House.Tip tip) { return Math.min(184, tips[tip.ordinal()].width); }
    int width(Room room) { return Math.min(120, rooms[room.ordinal()].width); }

    void tip(SceneCanvas c, House.Tip tip, int x, int y) { stamp(c, tips[tip.ordinal()], x, y, 184); }
    void room(SceneCanvas c, Room room, int x, int y) { stamp(c, rooms[room.ordinal()], x, y, 120); }
    void practice(SceneCanvas c, int x, int y) { stamp(c, practice, x, y, 60); }
    void builder(SceneCanvas c, int x, int y) { stamp(c, tails, x, y, 57); }
    void next(SceneCanvas c, int x, int y) { stamp(c, next, x, y, 178); }
    int width(Arrival.Speech line) { return speech[line.ordinal()].width; }
    void speak(SceneCanvas c, Arrival.Speech line, int x, int y, SceneDraw ink) {
        Badge b = speech[line.ordinal()];
        int h = Math.min(40, b.height);
        c.drawRegion(badges, b.x, b.y, b.width, b.height, x - b.width / 2, y - h / 2, b.width, h, ink);
    }
    void number(SceneCanvas c, int n, int x, int y) {
        if (n >= 10) stamp(c, numbers[n / 10], x - 4, y, 9);
        stamp(c, numbers[n % 10], n >= 10 ? x + 4 : x, y, 9);
    }
    void save(SceneCanvas c, boolean pending, int x, int y) { stamp(c, pending ? unsaved : saved, x, y, 86); }

    String label(String id) { return messages.text(id); }

    Words words(String id) { return words(id, W - 2); }

    /** Room clues can be narrow on the map and full width in the book. */
    Words words(String id, int wrap) {
        Words first = cache.get(id);
        for (Words entry = first; entry != null; entry = entry.next)
            if (entry.wrap == wrap) return entry;
        String label;
        if (id.equals("help.hide_body") || id.equals("help.pull_body") || id.equals("help.seek_body"))
            label = messages.text(id, Map.of("key", key));
        else if (id.startsWith("#")) label = id.substring(1);
        else label = messages.text(id);
        Arrays.fill(paper.pixels, 0);
        paper.right = rightToLeft && wrap < W - 2 ? wrap : 0;
        paper.shaped = false;
        int height = SceneMenuChrome.paragraph(paper, label, 1, 0, wrap, 0xffffffff);
        if (height > H) throw new IllegalArgumentException("Text too tall for mansion page " + id);
        if (height > 18 && (paper.shaped || wrap < 160 || height > 77))
            height = paper.trimLeading(height, height > 77 ? 1 : 3);
        int width = paper.inkWidth(0, height);
        int[] crop = new int[width * height];
        for (int i = 0; i < height; i++) System.arraycopy(paper.pixels, i * W, crop, i * width, width);
        // The host gives joined scripts a black outline for a dark HUD.
        // On pale paper that would fill in the gaps between strokes. The
        // white coverage of each glyph is its brightness times its alpha.
        if (id.equals("story.postcard") || id.equals("story.ps")) {
            for (int i = 0; i < crop.length; i++) {
                int pixel = crop[i];
                int coverage = ((pixel >>> 24) * (pixel & 255) + 127) / 255;
                crop[i] = (coverage << 24) | 0xffffff;
            }
        }
        Words result = new Words(new SceneImage(width, height, crop), wrap, rightToLeft, first);
        cache.put(id, result);
        return result;
    }

    record Words(SceneImage image, int wrap, boolean rightToLeft, Words next) {
        void centre(SceneCanvas c, int middle, int cy, int maxWidth, SceneDraw style) {
            int w = Math.min(image.width(), maxWidth);
            int h = Math.min(image.height(), 18);
            c.drawRegion(image, 0, 0, image.width(), image.height(),
                    middle - w / 2, cy - h / 2, w, h, style);
        }

        void paragraph(SceneCanvas c, int x, int y, int w, int h, SceneDraw style) {
            if (rightToLeft) x += Math.max(0, w - image.width());
            c.drawRegion(image, 0, 0, image.width(), image.height(),
                    x, y, Math.min(w, image.width()), Math.min(h, image.height()), style);
        }
    }

    private static final class Paper implements PixelCanvas {
        final int w, h;
        final int[] pixels;
        int right;
        boolean shaped;
        Paper(int width, int height) {
            w = width;
            h = height;
            pixels = new int[w * h];
        }
        @Override public int width() { return w; }
        @Override public int height() { return h; }
        @Override public void text(String line, int x, int y, int argb) {
            shaped = true;
            if (right > 0) x = Math.max(x, right - textWidth(line));
            PixelCanvas.super.text(line, x, y, argb);
        }
        // The host leaves line space for the tallest possible character.
        // Only remove entirely empty rows, keeping dots, accents and outlines.
        int trimLeading(int height) { return trimLeading(height, 3); }

        int trimLeading(int height, int maximumGap) {
            int used = 0, gap = 0;
            for (int line = 0; line < height; line++) {
                int start = line * w;
                int first = start;
                while (first < start + w && pixels[first] == 0) first++;
                if (first == start + w) {
                    if (used > 0 && gap < maximumGap) gap++;
                    continue;
                }
                Arrays.fill(pixels, used * w, (used + gap) * w, 0);
                used += gap;
                gap = 0;
                System.arraycopy(pixels, start, pixels, used++ * w, w);
            }
            return Math.max(1, used);
        }
        @Override public void fill(int x, int y, int width, int height, int argb) {
            int left = Math.max(0, x), right = Math.min(w, x + width);
            if (right <= left || argb >>> 24 == 0) return;
            for (int i = Math.max(0, y); i < Math.min(h, y + height); i++)
                Arrays.fill(pixels, w * i + left, w * i + right, argb);
        }
        // Keep the alignment between lines but remove the empty area
        // before the longest right-aligned line in a centred balloon.
        void trimLeft(int height) {
            int left = w;
            for (int y = 0; y < height; y++) {
                int x = 0;
                while (x < left && pixels[y * w + x] == 0) x++;
                left = x;
            }
            for (int y = 0; y < height && left > 0; y++) {
                int offset = y * w;
                System.arraycopy(pixels, offset + left, pixels, offset, w - left);
                Arrays.fill(pixels, offset + w - left, offset + w, 0);
            }
        }

        int inkWidth(int y, int height) {
            int width = 1;
            for (int j = y; j < y + height; j++) {
                for (int i = w - 1; i >= width; i--) {
                    if (pixels[j * w + i] != 0) {
                        width = i + 1;
                        break;
                    }
                }
            }
            return width;
        }
    }
}
