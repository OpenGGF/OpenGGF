package typinghog.hub;

import com.openggf.mods.scene.SceneCanvas;
import com.openggf.mods.scene.SceneImage;
import java.util.List;
import typinghog.hub.model.WordMenu;

/**
 * The main menu. Type an item's name (STORY, ARCADE, BOSS RUSH, ENDLESS, SCHOOL, RECORDS,
 * OPTIONS, QUIT) or move with the arrows and press Enter. Arcade, Boss Rush and Endless open
 * once a story act has been cleared.
 */
final class MenuScreen implements Screen {
    private static final int ROW_H = 16;
    private static final int TOP = 28;
    private int firstRowY = TOP + 6;

    private final WordMenu menu = new WordMenu(List.of(
            WordMenu.Item.of("STORY", "story"),
            WordMenu.Item.of("ARCADE", "arcade"),
            WordMenu.Item.of("BOSS RUSH", "boss rush", "rush"),
            WordMenu.Item.of("ENDLESS", "endless"),
            WordMenu.Item.of("TYPING SCHOOL", "school", "typing school", "tails"),
            WordMenu.Item.of("RECORDS", "records"),
            WordMenu.Item.of("OPTIONS", "options"),
            WordMenu.Item.of("QUIT", "quit", "exit")));
    private long moveTick;
    private long shakeTick = -100;
    private int previous;

    @Override public String name() { return "MENU"; }

    @Override public void open(HubScene hub) {
        menu.clear();
        hub.audio.theme(HubAudio.Theme.MENU);
    }

    @Override public void update(HubScene hub) {
        Controls in = hub.controls;
        int before = menu.cursor();
        if (in.up()) move(hub, -1);
        if (in.down()) move(hub, 1);
        if (in.backspace()) menu.backspace();
        int x = panelX(hub), w = hub.width() - x - 10;
        for (int i = 0; i < menu.items().size(); i++) {
            int y = firstRowY + i * ROW_H;
            if (in.hover(x, y, w, ROW_H) && menu.cursor() != i) {
                menu.setCursor(i);
                moved(hub);
            }
            if (in.click(x, y, w, ROW_H)) {
                menu.setCursor(i);
                choose(hub, i);
                return;
            }
        }
        WordMenu.Outcome outcome = menu.type(in.typed());
        switch (outcome) {
            case SELECTED -> {
                choose(hub, menu.selected());
                return;
            }
            case MOVED -> hub.audio.cue(HubAudio.Cue.KEY);
            case REJECTED -> {
                shakeTick = hub.ticks;
                hub.audio.cue(HubAudio.Cue.ERROR);
            }
            default -> { }
        }
        if (menu.cursor() != before) {
            previous = before;
            moveTick = hub.ticks;
        }
        if (in.accept()) choose(hub, menu.cursor());
        else if (in.back()) hub.go(hub.title);
    }

    private void move(HubScene hub, int delta) {
        menu.move(delta);
        moved(hub);
    }

    private void moved(HubScene hub) {
        hub.audio.cue(HubAudio.Cue.MOVE);
    }

    private boolean locked(HubScene hub, int item) {
        return (item == 1 || item == 2 || item == 3) && !hub.anyCleared();
    }

    private void choose(HubScene hub, int item) {
        if (locked(hub, item)) {
            hub.refuse(hub.msg("menu.refuse.locked"));
            return;
        }
        hub.audio.cue(HubAudio.Cue.CONFIRM);
        hub.say(HubScene.line(switch (item) {
            case 0 -> "ANNOUNCER_MODE_STORY";
            case 1 -> "ANNOUNCER_MODE_ARCADE";
            case 2 -> "ANNOUNCER_MODE_BOSS_RUSH";
            case 3 -> "ANNOUNCER_MODE_ENDLESS";
            case 4 -> "ANNOUNCER_MODE_SCHOOL";
            case 5 -> "ANNOUNCER_MODE_RECORDS";
            case 6 -> "ANNOUNCER_MODE_OPTIONS";
            default -> "";
        }));
        switch (item) {
            case 0 -> hub.go(hub.storyMap);
            case 1 -> hub.go(hub.arcade);
            case 2 -> hub.go(hub.rush);
            case 3 -> hub.go(hub.endless);
            case 4 -> hub.go(hub.school);
            case 5 -> hub.go(hub.records);
            case 6 -> hub.go(hub.options);
            default -> hub.quit();
        }
    }

    /** The menu panel's width: room for TYPING SCHOOL at double size, at most 240. */
    private static int panelWidth(int width) { return Math.min(240, width - 114); }

    private static int panelX(HubScene hub) { return hub.width() - panelWidth(hub.width()) - 10; }

    /** Sonic waits in the space left of the panel. */
    private static int sonicX(HubScene hub) { return Math.min(70, (panelX(hub) - 6) / 2); }

    private static String itemLabel(HubScene hub, int item) {
        return hub.msg(switch (item) {
            case 0 -> "menu.item.story";
            case 1 -> "menu.item.arcade";
            case 2 -> "menu.item.boss_rush";
            case 3 -> "menu.item.endless";
            case 4 -> "menu.item.school";
            case 5 -> "menu.item.records";
            case 6 -> "menu.item.options";
            default -> "menu.item.quit";
        });
    }

    /** One line on a 400-pixel screen, two at most on a 320-pixel one. */
    private static String describe(HubScene hub, int item) {
        return hub.msg(switch (item) {
            case 0 -> "menu.desc.story";
            case 1 -> "menu.desc.arcade";
            case 2 -> "menu.desc.boss_rush";
            case 3 -> "menu.desc.endless";
            case 4 -> "menu.desc.school";
            case 5 -> "menu.desc.records";
            case 6 -> "menu.desc.options";
            default -> "menu.desc.quit";
        });
    }

    @Override public void draw(HubScene hub, SceneCanvas c) {
        long t = hub.ticks;
        hub.backdrop(c, 0.35f);
        int w = c.width();
        int sx = sonicX(hub);
        int floor = hub.stage.floorRow(sx, t);
        Hero.sonic(c, hub.art, hub.game, HubArt.ANIM_WAIT, t, sx, floor, false, 1f);
        hub.header(c, hub.msg("menu.title"), hub.msg("menu.header.stats", java.util.Map.of(
                "emeralds", hub.profile.totalEmeralds(),
                "wpm", Math.round(hub.profile.lifetimeWpm()))));
        int x = panelX(hub), pw = w - x - 10;
        int shake = t - shakeTick < 10 ? (int) Math.round(Math.sin((t - shakeTick) * 2.2) * 3) : 0;
        int count = menu.items().size();
        boolean bilingual = !"en".equalsIgnoreCase(hub.languageTag());
        String[] keywords = new String[count];
        String[] glosses = new String[count];
        for (int i = 0; i < count; i++) {
            keywords[i] = menu.items().get(i).label();
            glosses[i] = itemLabel(hub, i);
        }
        boolean glossOwn = !bilingual || hub.font.coversAll(glosses);
        int rowH = ROW_H;
        int top = TOP;
        if (bilingual && !glossOwn) {
            int maxH = 10;
            for (String g : glosses) maxH = Math.max(maxH, hub.font.height(c, g, 1, false));
            if (maxH >= 18) { rowH = 16; top = 26; }
        }
        firstRowY = top + 6;
        Gfx.panel(c, x - 6 + shake, top, pw + 12, count * rowH + 12);
        float glide = Math.min(1, (t - moveTick) / 5f);
        int fromY = firstRowY + previous * rowH, toY = firstRowY + menu.cursor() * rowH;
        int hy = Math.round(fromY + (toY - fromY) * glide);
        Gfx.highlight(c, x + shake, hy, pw, rowH - 1, t);
        boolean selectedGlossShown = !bilingual;
        for (int i = 0; i < count; i++) {
            int y = firstRowY + i * rowH;
            boolean locked = locked(hub, i);
            boolean on = i == menu.cursor();
            SceneImage icon = hub.art.image(locked ? "lock" : "icon." + iconName(i));
            if (icon != null) c.draw(icon, x + 6 + shake, y + (rowH - 2 - icon.height()) / 2f);
            String keyword = keywords[i];
            int kwScale = bilingual ? 1 : 2;
            int lx = x + 26 + shake;
            int kwY = bilingual ? y + (rowH - 1 - HubFont.H) / 2 : y + 1;
            int colour = locked ? 0xFF687088 : on ? Gfx.WHITE : Gfx.TEXT;
            hub.font.shadow(c, keyword, lx, kwY, colour, kwScale);
            if (bilingual) {
                String gloss = glosses[i];
                if (gloss.equalsIgnoreCase(keyword)) {
                    if (on) selectedGlossShown = true;
                } else {
                    int kwW = hub.font.width(keyword, 1);
                    int availGloss = pw - 32 - kwW - 6;
                    int glossW = hub.font.measure(c, gloss, 1, glossOwn);
                    if (glossW <= availGloss) {
                        int gh = hub.font.height(c, gloss, 1, glossOwn);
                        int gy = glossOwn ? kwY : y + (rowH - 1 - gh) / 2;
                        int glossColour = locked ? 0xFF566078 : on ? 0xFFD8E6FF : 0xFFA8BCE0;
                        hub.font.drawRight(c, gloss, x + pw - 6 + shake, gy, glossColour, 1, glossOwn);
                        if (on) selectedGlossShown = true;
                    }
                }
            }
            if (on) {
                int matched = menu.matched(i);
                String word = menu.spelling(i).toUpperCase(java.util.Locale.ROOT);
                int at = keyword.toUpperCase(java.util.Locale.ROOT).indexOf(word);
                if (matched > 0 && at >= 0 && at + matched <= keyword.length()) {
                    hub.font.draw(c, keyword.substring(at, at + matched), lx + at * HubFont.ADVANCE * kwScale, kwY,
                            Gfx.TYPED, kwScale);
                }
                hub.ring(c, x - 12 + shake, y + rowH / 2, t);
            }
        }
        String footerHint = hub.msg("menu.footer");
        int footerY = hub.footerTop(c, footerHint);
        String desc = locked(hub, menu.cursor()) ? hub.msg("menu.desc.locked") : describe(hub, menu.cursor());
        if (bilingual && !selectedGlossShown) {
            desc = glosses[menu.cursor()] + " — " + desc;
        }
        int dy = top + count * rowH + 15;
        int availDescH = footerY - 2 - dy;
        int descX = x, descW = pw;
        HubFont.Block block = hub.font.layout(c, desc, descW - 8, 1, hub.languageTag());
        if (block.height() + 6 > availDescH && descW < w - 24) {
            // Span wider below Sonic if a taller script wraps past the right-side column height.
            descX = 14;
            descW = w - 28;
            block = hub.font.layout(c, desc, descW - 8, 1, hub.languageTag());
        }
        var lines = new java.util.ArrayList<>(block.lines());
        while (lines.size() > 1 && dy + lines.size() * block.lineHeight() + 6 > footerY - 1) lines.removeLast();
        int panelH = Math.min(availDescH, lines.size() * block.lineHeight() + 6);
        Gfx.panel(c, descX - 6, dy - 2, descW + 12, panelH, 0xD0101830, 0xFF3058B0);
        HubFont.Block trimmed = new HubFont.Block(lines, block.ownFont(), block.lineHeight());
        hub.font.drawBlock(c, trimmed, descX, dy + 1, descW - 4, Gfx.TEXT, 1, typinghog.ModText.isRtl(hub.languageTag()));
        hub.footer(c, menu.buffer(), footerHint);
    }

    private static String iconName(int i) {
        return switch (i) {
            case 0 -> "story";
            case 1 -> "arcade";
            case 2 -> "rush";
            case 3 -> "endless";
            case 4 -> "school";
            case 5 -> "records";
            case 6 -> "options";
            default -> "quit";
        };
    }
}
