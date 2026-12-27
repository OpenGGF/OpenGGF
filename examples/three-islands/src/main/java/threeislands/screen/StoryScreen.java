package threeislands.screen;

import com.openggf.mods.scene.SceneCanvas;
import com.openggf.mods.scene.SceneDraw;
import com.openggf.mods.scene.SceneSpriteSet;
import java.util.ArrayList;
import java.util.List;
import threeislands.Game;
import threeislands.art.Heroes;
import threeislands.core.HeroId;
import threeislands.core.Island;
import threeislands.core.Story;
import threeislands.view.Lettering;
import threeislands.view.Ui;

/**
 * Plays a story scene over whatever was on screen: a dialogue box with the speaker's portrait
 * (drawn from the current island's ROM) and typewriter text. Long lines in taller or verbose
 * scripts page cleanly rather than overflowing or shrinking.
 */
public final class StoryScreen implements Screen {
    private static final int MAX_BOX_H = 88;

    private final List<Story.Line> lines;
    private final Screen background;
    private final Runnable then;
    private int index;
    private int page;
    private int pageCount = 1;
    private String pageText = "";
    private double reveal;
    private boolean done;
    private long ticks;
    private String laidOutLang = "";
    private int laidOutIndex = -1;
    private int laidOutWidth = -1;
    private List<List<String>> pages = List.of();
    private int laidOutPitch = Lettering.MENU_PITCH;
    private boolean laidOutForceCanvas;

    public StoryScreen(Game game, List<Story.Line> lines, Screen background, Runnable then) {
        this.lines = lines;
        this.background = background;
        this.then = then;
        if (!lines.isEmpty()) pageText = lines.get(0).resolve(game.messages);
    }

    @Override
    public String name() {
        return "STORY";
    }

    public int index() {
        return index;
    }

    public int lineCount() {
        return lines.size();
    }

    @Override
    public void update(Game game) {
        ticks++;
        if (done || index >= lines.size()) return;
        if (game.controls.menu()) {
            finish();
            return;
        }
        String activeText = pages.isEmpty() ? lines.get(index).resolve(game.messages) : pageText;
        reveal = Math.min(activeText.length(), reveal + (game.controls.holdAccept() ? 3 : 1.25));
        if (game.controls.accept()) {
            if (reveal < activeText.length()) {
                reveal = activeText.length();
            } else if (page + 1 < pageCount) {
                page++;
                pageText = page < pages.size() ? String.join("", pages.get(page)) : "";
                reveal = 0;
                game.audio.sfx(threeislands.audio.Audio.SFX_CURSOR);
            } else {
                index++;
                page = 0;
                pageCount = 1;
                laidOutIndex = -1;
                pages = List.of();
                pageText = index < lines.size() ? lines.get(index).resolve(game.messages) : "";
                reveal = 0;
                game.audio.sfx(threeislands.audio.Audio.SFX_CURSOR);
                if (index >= lines.size()) finish();
            }
        }
    }

    @Override
    public String probe() {
        if (done) return "done";
        String activeText = pageText;
        return "line=" + index + (reveal >= activeText.length() ? " ready" : " typing");
    }

    private void finish() {
        if (done) return;
        done = true;
        then.run();
    }

    private void ensureLayout(Game game, SceneCanvas c, Story.Line line, boolean narration, int textWidth, boolean nativeBox) {
        String lang = game.lang();
        if (laidOutIndex == index && laidOutWidth == textWidth && lang.equals(laidOutLang)) return;
        laidOutIndex = index;
        laidOutWidth = textWidth;
        laidOutLang = lang;
        String resolved = line.resolve(game.messages);
        laidOutForceCanvas = nativeBox ? !game.lettering.textFits(resolved) : !game.font.ownFont(resolved);
        List<String> wrapped = nativeBox
                ? game.lettering.wrap(c, resolved, textWidth, lang)
                : game.font.wrap(c, resolved, textWidth, lang);
        int pitch = laidOutForceCanvas
                ? Math.max(nativeBox ? Lettering.MENU_PITCH : threeislands.art.Font.LINE, c.textHeight(resolved) + 1)
                : (nativeBox ? Lettering.MENU_PITCH : threeislands.art.Font.LINE);
        for (String row : wrapped) {
            if (laidOutForceCanvas) {
                pitch = Math.max(pitch, c.textHeight(row) + 1);
            }
        }
        laidOutPitch = pitch;
        int headerH = narration ? 8 : Math.max(18, (nativeBox
                ? game.lettering.lineHeight(c, line.speakerDisplay(game.messages))
                : game.font.lineHeight(c, line.speakerDisplay(game.messages))) + 6);
        int maxLines = Math.max(2, (MAX_BOX_H - headerH - 8) / pitch);
        List<List<String>> built = new ArrayList<>();
        for (int i = 0; i < wrapped.size(); i += maxLines) {
            built.add(wrapped.subList(i, Math.min(wrapped.size(), i + maxLines)));
        }
        if (built.isEmpty()) built.add(List.of(""));
        pages = built;
        pageCount = pages.size();
        if (page >= pageCount) page = pageCount - 1;
        pageText = String.join("", pages.get(page));
        if (reveal >= resolved.length()) {
            reveal = pageText.length();
        }
    }

    @Override
    public void draw(Game game, SceneCanvas c) {
        if (background != null && !(background instanceof StoryScreen)) background.draw(game, c);
        else c.clear(0x000000);
        int w = c.width();
        int h = c.height();
        if (index >= lines.size()) return;
        Story.Line line = lines.get(index);
        boolean narration = line.speaker() == null;
        if (game.lettering.menuReady()) {
            drawNative(game, c, line, narration, w, h);
            return;
        }
        if (!(background instanceof FieldScreen)) c.fill(0, 0, w, h, narration ? 0x90000000 : 0x40000000);
        int textX = narration ? 16 : 70;
        ensureLayout(game, c, line, narration, w - textX - 18, false);
        List<String> current = pages.get(page);
        String speakerLabel = line.speakerDisplay(game.messages);
        int speakerH = narration ? 0 : game.font.lineHeight(c, speakerLabel);
        int textTop = narration ? 10 : Math.max(19, 6 + speakerH + 2);
        int boxH = Math.max(62, textTop + current.size() * laidOutPitch + 8);
        int y = h - boxH - 6;
        game.ui.window(c, 6, y, w - 12, boxH);
        if (!narration) {
            game.ui.window(c, 12, y + 6, 50, 50, 0xF0304890, 0xF0102040);
            c.clip(14, y + 8, 46, 46);
            portrait(game, c, line.speaker(), 37, y + 50);
            c.unclip();
            game.font.shadowed(c, speakerLabel, textX, y + 6, colour(line.speaker()));
        }
        int visible = (int) Math.min(pageText.length(), reveal);
        int shown = 0;
        for (int i = 0; i < current.size(); i++) {
            String row = current.get(i);
            int take = Math.max(0, Math.min(row.length(), visible - shown));
            if (take > 0) {
                game.font.draw(c, row.substring(0, take), textX, y + textTop + i * laidOutPitch,
                        narration ? 0xFFFFF0C0 : Ui.TEXT, laidOutForceCanvas);
            }
            shown += row.length();
        }
        if (reveal >= pageText.length() && ticks / 16 % 2 == 0) {
            c.fill(w - 22, y + boxH - 12, 7, 3, Ui.GOLD);
            c.fill(w - 21, y + boxH - 9, 5, 2, Ui.GOLD);
            c.fill(w - 20, y + boxH - 7, 3, 1, Ui.GOLD);
        }
        if (ticks < 150) {
            int alpha = (int) Math.min(0x80, (150 - ticks) * 4);
            String skip = game.messages.text("story.skip_hint");
            game.font.draw(c, skip, w - 8 - game.font.width(c, skip), 4, alpha << 24 | 0xFFFFFF);
        }
    }

    private void drawNative(Game game, SceneCanvas c, Story.Line line, boolean narration, int w, int h) {
        Lettering l = game.lettering;
        if (narration) c.fill(0, 0, w, h, 0x50000000);
        int textX = narration ? 16 : 62;
        ensureLayout(game, c, line, narration, w - textX - 18, true);
        List<String> current = pages.get(page);
        String speakerLabel = line.speakerDisplay(game.messages);
        int speakerH = narration ? 0 : l.lineHeight(c, speakerLabel);
        int rows = Math.max(current.size(), laidOutPitch <= 12 ? 3 : 2);
        int textTop = narration ? 8 : Math.max(18, 6 + speakerH + 2);
        int boxH = Math.max(narration ? 0 : 54, textTop + rows * laidOutPitch + 6);
        int y = h - boxH - 4;
        l.plate(c, 4, y, w - 8, boxH);
        if (!narration) {
            c.fill(9, y + 5, 46, 46, 0xFF000000);
            c.fill(10, y + 6, 44, 44, l.menuBlue());
            c.clip(10, y + 6, 44, 44);
            portrait(game, c, line.speaker(), 32, y + 48);
            c.unclip();
            l.text(c, speakerLabel, textX, y + 6, Lettering.Ink.YELLOW);
        }
        int visible = (int) Math.min(pageText.length(), reveal);
        int shown = 0;
        for (int i = 0; i < current.size(); i++) {
            String row = current.get(i);
            int take = Math.max(0, Math.min(row.length(), visible - shown));
            if (take > 0) {
                l.text(c, row.substring(0, take), textX, y + textTop + i * laidOutPitch, Lettering.Ink.WHITE,
                        laidOutForceCanvas);
            }
            shown += row.length();
        }
        if (reveal >= pageText.length() && ticks / 16 % 2 == 0) {
            int ax = w - 18;
            int ay = y + boxH - 11;
            c.fill(ax - 1, ay - 1, 9, 6, 0xFF000000);
            c.fill(ax, ay, 7, 1, 0xFFFCFC00);
            c.fill(ax + 1, ay + 1, 5, 1, 0xFFFCFC00);
            c.fill(ax + 2, ay + 2, 3, 1, 0xFFFCFC00);
            c.fill(ax + 3, ay + 3, 1, 1, 0xFFFCFC00);
        }
        if (ticks < 150 && !game.quiet()) {
            String skip = game.messages.text("story.skip_hint");
            l.text(c, skip, w - 10 - l.textWidth(c, skip), 6, Lettering.Ink.GREY);
        }
    }

    private static int colour(String speaker) {
        return switch (speaker) {
            case "Sonic" -> 0xFF60A0FF;
            case "Tails" -> 0xFFFFC040;
            case "Knuckles" -> 0xFFFF6060;
            case "Eggman" -> 0xFFFF9030;
            default -> 0xFFA0FFA0;
        };
    }

    private void portrait(Game game, SceneCanvas c, String speaker, int x, int feetY) {
        Island island = game.progress.island();
        long t = ticks;
        switch (speaker) {
            case "Sonic", "Tails", "Knuckles" -> {
                HeroId hero = HeroId.valueOf(speaker.toUpperCase(java.util.Locale.ROOT));
                game.heroes.draw(c, game.heroes.gameFor(island.game, hero), hero, Heroes.IDLE, x, feetY, false, t,
                        SceneDraw.plain(), -1);
            }
            case "Eggman" -> {
                if (island == Island.SOUTH && game.art.sprites("s1:eggman") != null) {
                    SceneSpriteSet set = game.art.sprites("s1:eggman");
                    var frame = set.frame(0);
                    c.draw(frame, x, feetY - (frame.height() - frame.originY()), SceneDraw.plain());
                } else {
                    SceneSpriteSet ship = game.art.sprites("s3k:ship");
                    if (ship != null) {
                        c.draw(ship.frame((t / 12) % 2 == 0 ? 0 : 1), x, feetY - 16 - 0x1C, SceneDraw.plain());
                        c.draw(ship.frame(5), x, feetY - 16, SceneDraw.plain());
                    }
                }
            }
            default -> {
                String game1 = island.game;
                String key = switch (speaker) {
                    case "Pocky" -> "pocky";
                    case "Ricky" -> game1.equals("s2") ? "tocky" : "ricky";
                    case "Rocky" -> game1.equals("s1") ? "rocky" : "flicky";
                    default -> "flicky";
                };
                SceneSpriteSet set = game.art.sprites(game1 + ":" + key);
                if (set == null) set = game.art.sprites("s3k:flicky");
                if (set != null) {
                    var frame = set.frame((int) (t / 8 % 2));
                    c.draw(frame, x, feetY - 12, SceneDraw.plain().withScale(2));
                }
            }
        }
    }
}
