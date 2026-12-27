package starpost.people;

import com.openggf.mods.ModMessages;
import com.openggf.mods.scene.SceneCanvas;
import com.openggf.mods.scene.SceneDraw;
import com.openggf.mods.scene.SceneImage;
import com.openggf.mods.ui.CompactFont;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import starpost.core.Game;
import starpost.core.Item;
import starpost.core.Msg;
import starpost.scene.Screen;
import starpost.scene.Sfx;
import starpost.scene.Shell;
import starpost.ui.Text;

/**
 * The morning post: each waiting letter on a sheet of paper, one at a time. An animal's letter
 * is drawn in pictures until the Chirp Translator. Anything enclosed is taken when the letter is
 * put away (and the letter waits for tomorrow when the monitors are full).
 */
final class LetterScreen implements Screen {
    /** A letter ready to show. */
    record View(String from, String text, String[] pictures, String item, int count) {
    }

    /** The letter's ink lines in the compact font: 5x7 glyphs on a six-pixel advance across the paper. */
    static final int LINE_CHARS = 48;
    static final int MAX_LINES = 8;

    private final PeopleSystem sys;
    private String id;
    private View view;
    private long opened;
    private int page;
    private int pageCount = 1;

    LetterScreen(PeopleSystem sys) {
        this.sys = sys;
    }

    @Override
    public boolean overlay() {
        return true;
    }

    @Override
    public void enter(Shell shell) {
        next(shell);
    }

    private void next(Shell shell) {
        id = sys.people.nextLetter();
        view = id == null ? null : resolve(sys, id, shell.game, shell.messages());
        opened = shell.ticks;
        page = 0;
        pageCount = 1;
    }

    /** A mailbox entry's sender, words, pictures and enclosure. */
    static View resolve(PeopleSystem sys, String id, Game game) {
        return resolve(sys, id, game, null);
    }

    static View resolve(PeopleSystem sys, String id, Game game, ModMessages messages) {
        People people = sys.people;
        if (People.reward(id)) {
            String[] fields = id.split(":");
            if (game.catalog.hasItem(fields[1])) {
                return new View("post", Msg.itemName(messages, game.item(fields[1])), null,
                        fields[1], Integer.parseInt(fields[2]));
            }
        }
        Letter letter = people.cast.letter(id);
        if (letter != null) {
            String resolved;
            if (messages != null) {
                Map<String, Object> args = Msg.speechArgs(messages, game, letter.text(), null);
                resolved = args.isEmpty() ? messages.text("mail." + letter.id) : messages.text("mail." + letter.id, args);
            } else {
                resolved = People.words(letter.text(), game);
            }
            return view(sys, game, letter.from, resolved, letter.text(), letter.pictures(), letter.item(), letter.count());
        }
        String villager = id.substring(id.indexOf(':') + 1);
        VillagerDef v = people.cast.get(villager);
        if (id.startsWith("thanks:") && v != null) {
            Line line = people.thanksLine(v, game);
            String resolved = line == null
                    ? Msg.text(messages, "mail.thanks_fallback", "THANK YOU!")
                    : line.resolve(messages, game);
            String raw = line == null ? "THANK YOU!" : line.text();
            return view(sys, game, v.id, resolved, raw, line == null ? null : line.pictures(), null, 0);
        }
        if (id.startsWith("birthday:") && v != null) {
            List<String> loves = v.lovedItems();
            String loved = null;
            for (String item : loves) {
                if (game.catalog.hasItem(item)) {
                    loved = item;
                    break;
                }
            }
            String whoName = Msg.text(messages, "people." + v.id + ".name", v.name);
            String resolved = loved != null
                    ? Msg.text(messages, "mail.birthday_loved",
                            Map.of("name", whoName, "item", Msg.itemName(messages, game.item(loved))),
                            "PIP'S POST: TOMORROW IS " + v.name + "'S BIRTHDAY! " + v.name + " LOVES " + game.item(loved).name() + ".")
                    : Msg.text(messages, "mail.birthday",
                            Map.of("name", whoName),
                            "PIP'S POST: TOMORROW IS " + v.name + "'S BIRTHDAY!");
            String raw = "PIP'S POST: TOMORROW IS " + v.name + "'S BIRTHDAY!"
                    + (loved != null ? " " + v.name + " LOVES " + game.item(loved).name() + "." : "");
            String[] pics = loved != null ? new String[] {"who:" + v.id, "gift", "clock", "item:" + loved, "heart"}
                    : new String[] {"who:" + v.id, "gift", "clock", "!"};
            VillagerDef pip = people.cast.get("pip");
            return view(sys, game, pip != null && people.present(pip, game) ? "pip" : "post", resolved, raw, pics, null, 0);
        }
        return new View("post", Msg.text(messages, "mail.smudged", "THE LETTER IS TOO SMUDGED TO READ."), null, null, 0);
    }

    private static View view(PeopleSystem sys, Game game, String from, String displayText, String rawEnglish,
            String[] pics, String item, int count) {
        VillagerDef v = sys.people.cast.get(from);
        boolean pictures = v != null && sys.people.speaksInPictures(v, game);
        String[] shown = pictures ? (pics != null ? pics : Pictures.fromText(rawEnglish, game.catalog, sys.people.cast)) : null;
        return new View(from, displayText, shown, item, count);
    }

    @Override
    public void update(Shell shell) {
        if (view == null) {
            shell.pop();
            return;
        }
        if (shell.ticks - opened < 12 || !(shell.in.confirm || shell.in.act || shell.in.back)) {
            return;
        }
        if (view.pictures() == null && page + 1 < pageCount && !shell.in.back) {
            page++;
            shell.sfx(Sfx.SWITCH);
            shell.in.consume();
            return;
        }
        Game game = shell.game;
        if (view.item() != null && shell.catalog.hasItem(view.item())) {
            Item item = game.item(view.item());
            String itemName = Msg.itemName(shell.messages(), item);
            if (!game.inventory.fits(item, view.count())) {
                shell.toast(shell.t("mail.no_room", Map.of("item", itemName)));
                shell.sfx(Sfx.ERROR);
                sys.heldLetter = id;
                shell.pop();
                return;
            }
            game.inventory.add(item, view.count());
            shell.toast(view.count() > 1
                    ? shell.t("toast.got_item_count", Map.of("item", itemName, "count", view.count()))
                    : shell.t("toast.got_item", Map.of("item", itemName)));
            shell.sfx(Sfx.PERFECT);
        } else {
            shell.sfx(Sfx.SWITCH);
        }
        sys.people.read(id);
        shell.in.consume();
        next(shell);
        if (view == null) {
            shell.pop();
        }
    }

    @Override
    public void draw(Shell shell, SceneCanvas canvas) {
        if (view == null) {
            return;
        }
        int w = 320, h = 166;
        int x = (canvas.width() - w) / 2, y = 56;     // below the toast line
        // Paper: cream with a darker edge, a fold line and a turned corner.
        canvas.fill(x - 2, y - 2, w + 4, h + 4, 0xFF492400);
        canvas.fill(x, y, w, h, 0xFFFFF2DB);
        canvas.fill(x, y + h / 2, w, 1, 0xFFE6D2B6);
        canvas.fill(x + w - 14, y, 14, 14, 0xFFE6D2B6);
        String fromLine = shell.t("mail.from", Map.of("sender", sender(shell)));
        boolean hasEnclosure = view.item() != null && shell.catalog.hasItem(view.item());
        String encLine = "";
        if (hasEnclosure) {
            Item item = shell.game.item(view.item());
            String itemName = Msg.itemName(shell.messages(), item);
            encLine = view.count() > 1
                    ? shell.t("mail.enclosed_count", Map.of("item", itemName, "count", view.count()))
                    : shell.t("mail.enclosed", Map.of("item", itemName));
        }
        int left = sys.people.mailbox().size();
        String footer = page + 1 < pageCount
                ? shell.t("mail.next_page")
                : (left > 1
                        ? shell.t("mail.next_letter", Map.of("count", left - 1))
                        : shell.t("mail.put_away"));
        // Use one consistent font for the whole letter: CompactFont when every piece is ASCII,
        // otherwise SceneCanvas.text across the entire sheet.
        boolean useCompact = Text.isAscii(fromLine) && Text.isAscii(view.text())
                && Text.isAscii(encLine) && Text.isAscii(footer);
        if (!useCompact) {
            fromLine = Text.hosted(fromLine);
            encLine = Text.hosted(encLine);
        }
        if (useCompact) {
            CompactFont.draw(canvas, fromLine, x + 12, y + 10, 2, 0xFF6D2400);
        } else {
            canvas.text(fromLine, x + 12, y + 8, 0xFF6D2400);
        }
        SceneImage face = faceOf(view.from());
        if (face != null) {
            canvas.draw(face, x + w - 22 - face.width(), y + 6, SceneDraw.plain());
        }
        if (view.pictures() != null) {
            pageCount = 1;
            int px = x + 16, py = y + 56;
            for (String token : view.pictures()) {
                px += sys.art.drawToken(canvas, token, px, py, 36, shell.catalog, sys.people.cast, shell.game.farmer,
                        SceneDraw.plain(), true) + 10;
            }
        } else if (useCompact) {
            int ly = y + 36;
            List<String> rows = Speech.wrap(view.text(), LINE_CHARS);
            int maxRows = hasEnclosure ? 6 : MAX_LINES;
            pageCount = Math.max(1, (rows.size() + maxRows - 1) / maxRows);
            if (page >= pageCount) page = pageCount - 1;
            int start = page * maxRows;
            for (int i = start; i < Math.min(rows.size(), start + maxRows); i++) {
                CompactFont.draw(canvas, rows.get(i), x + 14, ly, 1, 0xFF241848);
                ly += 11;
            }
        } else {
            int bodyTop = y + Math.max(28, canvas.textHeight(fromLine) + 14);
            int bodyBottom = hasEnclosure ? y + h - 46 : y + h - 22;
            List<String> rows = Text.wrap(canvas, view.text(), w - 28, shell.langTag());
            int pitch = Math.max(13, Text.lineHeight(canvas, rows));
            int maxRows = Math.max(2, (bodyBottom - bodyTop) / pitch);
            pageCount = Math.max(1, (rows.size() + maxRows - 1) / maxRows);
            if (page >= pageCount) page = pageCount - 1;
            int start = page * maxRows;
            int ly = bodyTop;
            for (int i = start; i < Math.min(rows.size(), start + maxRows); i++) {
                canvas.text(rows.get(i), x + 14, ly, 0xFF241848);
                ly += pitch;
            }
        }
        if (hasEnclosure) {
            Item item = shell.game.item(view.item());
            int ey = y + h - 40;
            canvas.fill(x + 10, ey - 3, w - 20, 22, 0xFFFFDBB6);
            shell.art.icons.draw(canvas, item, x + 14, ey, SceneDraw.plain());
            if (useCompact) {
                CompactFont.draw(canvas, encLine, x + 36, ey + 5, 1, 0xFF6D2400);
            } else {
                canvas.text(Text.fit(canvas, encLine, w - 50), x + 36, ey + 3, 0xFF6D2400);
            }
        }
        // Re-evaluate footer after pageCount is known.
        footer = page + 1 < pageCount
                ? shell.t("mail.next_page")
                : (left > 1
                        ? shell.t("mail.next_letter", Map.of("count", left - 1))
                        : shell.t("mail.put_away"));
        if (useCompact) {
            CompactFont.draw(canvas, footer, x + w - 12 - CompactFont.width(footer, 1), y + h - 12, 1, 0xFF926D49);
        } else {
            footer = Text.hosted(footer);
            canvas.text(footer, x + w - 12 - canvas.textWidth(footer), y + h - Math.max(14, canvas.textHeight(footer) + 2), 0xFF926D49);
        }
    }

    private String sender(Shell shell) {
        VillagerDef v = sys.people.cast.get(view.from());
        return v != null ? Msg.text(shell.messages(), "people." + v.id + ".name", v.name)
                : shell.t("mail.flicky_post");
    }

    private SceneImage faceOf(String from) {
        VillagerDef v = sys.people.cast.get(from);
        if (v != null) {
            return sys.art.face(v.body());
        }
        return null;
    }
}
