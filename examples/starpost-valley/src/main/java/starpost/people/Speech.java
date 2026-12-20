package starpost.people;

import com.openggf.mods.ModMessages;
import com.openggf.mods.scene.SceneCanvas;
import com.openggf.mods.scene.SceneDraw;
import com.openggf.mods.scene.SceneImage;
import com.openggf.mods.scene.SceneSprite;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import starpost.core.Msg;
import starpost.ui.Controls;
import starpost.ui.Text;

/**
 * One speaker's turn in the dialogue box: the speaker's ROM sprite at 1x in a frame, their name,
 * and paged text typed out a couple of letters a tick, or, for an animal before the Chirp
 * Translator, a speech bubble of pictures shown one by one. Measures and wraps with
 * {@link java.text.BreakIterator} and adapts line pitch and lines-per-page to the active locale.
 */
public final class Speech {
    static final int BOX_H = 68;
    static final int TEXT_CHARS = 30;
    static final int LINES_PER_PAGE = 3;
    private static final int CHARS_PER_TICK = 2;
    private static final int TICKS_PER_PICTURE = 9;

    final String speaker;
    private String name;
    private final String body;
    private final String rawText;
    private final String messageKey;
    private final Map<String, ?> messageArgs;
    private final List<String> pages = new ArrayList<>();
    private final String[] pictures;
    private int page;
    private int shown;
    private String laidOutLang = "";
    private int laidOutWidth = -1;
    private int laidOutPitch = 15;

    /**
     * @param speaker  a villager id, {@code farmer} or {@code narrator}
     * @param pictures the picture version, used instead of the text when non-null
     */
    Speech(PeopleSystem sys, String speaker, String text, String[] pictures) {
        this(sys.people, sys.shell.game, sys.shell.messages(), speaker, text, null, null, pictures);
    }

    Speech(PeopleSystem sys, String speaker, String text, String messageKey, Map<String, ?> messageArgs,
            String[] pictures) {
        this(sys.people, sys.shell.game, sys.shell.messages(), speaker, text, messageKey, messageArgs, pictures);
    }

    public Speech(People people, starpost.core.Game game, String speaker, String text, String[] pictures) {
        this(people, game, null, speaker, text, null, null, pictures);
    }

    public Speech(People people, starpost.core.Game game, ModMessages messages, String speaker, String text,
            String messageKey, Map<String, ?> messageArgs, String[] pictures) {
        this.speaker = speaker;
        this.rawText = text;
        this.messageKey = messageKey;
        this.messageArgs = messageArgs;
        VillagerDef v = people.cast.get(speaker);
        if (v != null) {
            name = Msg.text(messages, "people." + v.id + ".name", v.name);
            body = v.body();
        } else if (speaker.equals("farmer")) {
            name = Msg.farmerName(messages, game.farmer);
            body = "hero:" + game.farmer;
        } else {
            name = "";
            body = null;
        }
        this.pictures = pictures;
        if (pictures == null) {
            String resolved = resolveText(messages, game);
            paginateChars(resolved, body == null ? TEXT_CHARS + 7 : TEXT_CHARS);
        }
    }

    /** A villager's line, in pictures when they speak in pictures. */
    static Speech of(PeopleSystem sys, String speaker, Line line) {
        return of(sys.people, sys.shell.game, sys.shell.messages(), speaker, line);
    }

    public static Speech of(People people, starpost.core.Game game, String speaker, Line line) {
        return of(people, game, null, speaker, line);
    }

    public static Speech of(People people, starpost.core.Game game, ModMessages messages, String speaker, Line line) {
        VillagerDef v = people.cast.get(speaker);
        boolean pictures = v != null && people.speaksInPictures(v, game);
        return new Speech(people, game, messages, speaker, line.text(), line.messageKey(), line.messageArgs(),
                pictures ? Pictures.of(line, game.catalog, people.cast) : null);
    }

    private String resolveText(ModMessages messages, starpost.core.Game game) {
        if (messages != null && messageKey != null) {
            Map<String, Object> args = Msg.speechArgs(messages, game, rawText, messageArgs);
            return args.isEmpty() ? messages.text(messageKey) : messages.text(messageKey, args);
        }
        return People.words(rawText, game);
    }

    public record Snapshot(String speaker, String name, String body, List<String> pages,
                           List<String> pictures, int page, int shown) {
        public Snapshot { pages = List.copyOf(pages); pictures = pictures == null ? null : List.copyOf(pictures); }
    }

    public Snapshot capture() {
        return new Snapshot(speaker, name, body, pages, pictures == null ? null : List.of(pictures), page, shown);
    }

    private Speech(Snapshot state) {
        speaker = state.speaker(); name = state.name(); body = state.body(); pages.addAll(state.pages());
        rawText = String.join("|", state.pages());
        messageKey = null;
        messageArgs = null;
        pictures = state.pictures() == null ? null : state.pictures().toArray(String[]::new);
        page = state.page(); shown = state.shown();
    }

    public static Speech restore(Snapshot state) { return new Speech(state); }
    public boolean inPictures() { return pictures != null; }

    private void paginateChars(String text, int width) {
        pages.clear();
        for (String chunk : text.split("\\|")) {
            List<String> lines = wrap(chunk.trim(), width);
            for (int i = 0; i < lines.size(); i += LINES_PER_PAGE) {
                pages.add(String.join("\n", lines.subList(i, Math.min(lines.size(), i + LINES_PER_PAGE))));
            }
        }
        if (pages.isEmpty()) {
            pages.add("");
        }
    }

    private void ensureLayout(People people, starpost.core.Game game, ModMessages messages, SceneCanvas canvas,
            int maxWidth) {
        if (pictures != null) {
            return;
        }
        String lang = Msg.lang(messages);
        if (maxWidth == laidOutWidth && lang.equals(laidOutLang)) {
            return;
        }
        laidOutWidth = maxWidth;
        laidOutLang = lang;
        VillagerDef v = people.cast.get(speaker);
        if (v != null) {
            name = Msg.text(messages, "people." + v.id + ".name", v.name);
        } else if (speaker.equals("farmer")) {
            name = Msg.farmerName(messages, game.farmer);
        }
        String resolved = resolveText(messages, game);
        int pitch = Math.max(14, canvas.textHeight(resolved) + 2);
        List<String> built = new ArrayList<>();
        for (String chunk : resolved.split("\\|")) {
            List<String> wrapped = Text.wrap(canvas, chunk.trim(), maxWidth, lang);
            for (String row : wrapped) {
                pitch = Math.max(pitch, canvas.textHeight(row) + 2);
            }
            int linesPerPage = Math.max(2, (BOX_H - 18) / pitch);
            for (int i = 0; i < wrapped.size(); i += linesPerPage) {
                built.add(String.join("\n", wrapped.subList(i, Math.min(wrapped.size(), i + linesPerPage))));
            }
        }
        if (built.isEmpty()) {
            built.add("");
        }
        laidOutPitch = pitch;
        boolean wasComplete = page < pages.size() && shown >= pages.get(page).length();
        pages.clear();
        pages.addAll(built);
        if (page >= pages.size()) {
            page = pages.size() - 1;
        }
        if (wasComplete || shown > pages.get(page).length()) {
            shown = pages.get(page).length();
        }
    }

    /** Word wrap by the menu font's fixed advance (characters per line). */
    static List<String> wrap(String text, int width) {
        List<String> lines = new ArrayList<>();
        StringBuilder line = new StringBuilder();
        for (String word : text.split(" ")) {
            if (word.isEmpty()) {
                continue;
            }
            if (!line.isEmpty() && line.length() + 1 + word.length() > width) {
                lines.add(line.toString());
                line = new StringBuilder();
            }
            line.append(line.isEmpty() ? "" : " ").append(word);
        }
        if (!line.isEmpty() || lines.isEmpty()) {
            lines.add(line.toString());
        }
        return lines;
    }

    private int length() {
        return pictures != null ? pictures.length * TICKS_PER_PICTURE : pages.get(page).length();
    }

    /** One tick; true when the speaker has finished. */
    public boolean update(Controls in) {
        if (shown < length()) {
            shown = Math.min(length(), shown + (pictures != null ? 1 : CHARS_PER_TICK));
        }
        if (in.confirm || in.act) {
            if (shown < length()) {
                shown = length();
            } else if (pictures == null && page + 1 < pages.size()) {
                page++;
                shown = 0;
            } else {
                return true;
            }
        }
        return false;
    }

    int pageCount() {
        return pictures != null ? 1 : pages.size();
    }

    // ------------------------------------------------------------------ drawing

    void draw(PeopleSystem sys, SceneCanvas canvas, long ticks) {
        draw(sys.art, sys.people, sys.shell.game, sys.shell.messages(), canvas, ticks);
    }

    public void draw(PeopleArt art, People people, starpost.core.Game game, SceneCanvas canvas, long ticks) {
        draw(art, people, game, null, canvas, ticks);
    }

    public void draw(PeopleArt art, People people, starpost.core.Game game, ModMessages messages,
            SceneCanvas canvas, long ticks) {
        int w = canvas.width(), h = canvas.height();
        int x = 8, y = h - BOX_H - 6, bw = w - 16;
        canvas.fill(x, y, bw, BOX_H, 0xFF101848);     // opaque: the hotbar must not show through
        Text.panel(canvas, x, y, bw, BOX_H);
        int textX = x + 12;
        if (body != null) {
            drawPortrait(art, canvas, x + 6, y + 5, ticks);
            textX = x + 72;
        }
        int textW = x + bw - 14 - textX;
        ensureLayout(people, game, messages, canvas, textW);
        if (!name.isEmpty()) {
            int nh = Math.max(15, canvas.textHeight(name) + 5);
            int nw = canvas.textWidth(name) + 12;
            Text.panel(canvas, x + 6, y - nh + 2, nw, nh);
            Text.shadow(canvas, name, x + 12, y - nh + 5, Text.YELLOW);
        }
        if (pictures != null) {
            drawPictures(art, people, game, canvas, textX, y + 12, x + bw - 10 - textX);
        } else {
            String fullPage = pages.get(page);
            int cap = Math.min(shown, fullPage.length());
            // Never split a grapheme cluster or combining mark mid-reveal.
            if (cap > 0 && cap < fullPage.length()) {
                java.text.BreakIterator chars = java.text.BreakIterator.getCharacterInstance();
                chars.setText(fullPage);
                if (!chars.isBoundary(cap)) {
                    int next = chars.following(cap);
                    cap = next == java.text.BreakIterator.DONE ? fullPage.length() : next;
                }
            }
            String text = fullPage.substring(0, cap);
            int ly = y + 10;
            for (String row : text.split("\n", -1)) {
                Text.shadow(canvas, row, textX, ly, Text.WHITE);
                ly += laidOutPitch;
            }
        }
        if (shown >= length() && ticks / 16 % 2 == 0) {
            int ax = x + bw - 16, ay = y + BOX_H - 12;
            canvas.fill(ax, ay, 7, 2, Text.YELLOW);
            canvas.fill(ax + 1, ay + 2, 5, 1, Text.YELLOW);
            canvas.fill(ax + 2, ay + 3, 3, 1, Text.YELLOW);
            canvas.fill(ax + 3, ay + 4, 1, 1, Text.YELLOW);
        }
    }

    /** The speaker at 1x in a frame of Green Hill sky, feet on the frame's floor. */
    private void drawPortrait(PeopleArt art, SceneCanvas canvas, int x, int y, long ticks) {
        int size = 58;
        canvas.fill(x, y, size, size, 0xFF000000);
        canvas.fill(x + 1, y + 1, size - 2, size - 2, 0xFF2449B6);
        canvas.fill(x + 1, y + size - 12, size - 2, 11, 0xFF246D00);
        canvas.fill(x + 1, y + size - 12, size - 2, 2, 0xFF49B600);
        SceneSprite sprite = art.portrait(body, ticks);
        if (sprite == null) {
            return;
        }
        if (sprite.height() > size - 4) {
            SceneImage image = sprite.image();
            int rows = size - 4, w = Math.min(image.width(), size - 2);
            canvas.drawRegion(image, (image.width() - w) / 2, 0, w, rows, x + (size - w) / 2f, y + 2, w, rows,
                    SceneDraw.plain().withFlipX(PeopleArt.facesLeft(body)));
            return;
        }
        float feet = y + size - 6 - Bodies.lift(body, ticks) * 0.5f;
        boolean flip = PeopleArt.facesLeft(body);
        SceneDraw style = SceneDraw.plain().withFlipX(flip);
        float originY = feet - (sprite.height() - sprite.originY());
        if (body.equals("hero:tails")) {
            art.tails(canvas, x + size / 2f, originY, ticks, style);
        }
        canvas.draw(sprite, x + size / 2f, originY, style);
    }

    /** A white speech bubble; pictures appear one at a time. */
    private void drawPictures(PeopleArt art, People people, starpost.core.Game game, SceneCanvas canvas, int x, int y, int maxW) {
        int count = Math.min(pictures.length, shown / TICKS_PER_PICTURE + 1);
        int gap = 6, total = 0, tall = 16;
        for (String token : pictures) {
            total += art.tokenWidth(canvas, token, game.catalog, people.cast, game.farmer, true)
                    + gap;
            String farmer = game.farmer;
            tall = Math.max(tall, art.tokenHeight(token, people.cast, farmer)
                    * art.scale(token, people.cast, farmer));
        }
        int bw = Math.min(maxW, total + 14), bh = Math.min(46, tall + 8);
        canvas.fill(x + 1, y, bw - 2, bh, 0xFF000000);
        canvas.fill(x, y + 1, bw, bh - 2, 0xFF000000);
        canvas.fill(x + 1, y + 1, bw - 2, bh - 2, 0xFFFFFFFF);
        canvas.fill(x - 4, y + bh / 2 - 2, 5, 5, 0xFF000000);
        canvas.fill(x - 3, y + bh / 2 - 1, 5, 3, 0xFFFFFFFF);
        int px = x + 8;
        for (int i = 0; i < count; i++) {
            px += art.drawToken(canvas, pictures[i], px, y + 4, bh - 8, game.catalog, people.cast,
                    game.farmer, SceneDraw.plain(), true) + gap;
        }
    }
}
