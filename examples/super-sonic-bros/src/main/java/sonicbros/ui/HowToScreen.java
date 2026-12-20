package sonicbros.ui;

import com.openggf.mods.ModMessages;
import com.openggf.mods.scene.SceneCanvas;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** Controls and the basics: damage, knockback, blast lines, specials and monitors. */
public final class HowToScreen implements Screen {
    private record Row(String text, int color, int height, int gapAfter) { }

    private final Game g;
    private int page;
    private int scroll;
    private int maxScroll;
    private long t;

    public HowToScreen(Game g) {
        this.g = g;
    }

    @Override public void update() {
        t++;
        if (g.controls.anyRepeated(sonicbros.sim.Pad.LEFT)) { page = (page + 2) % 3; scroll = 0; g.sfx(Game.SFX_MOVE); }
        if (g.controls.anyRepeated(sonicbros.sim.Pad.RIGHT)) { page = (page + 1) % 3; scroll = 0; g.sfx(Game.SFX_MOVE); }
        if (g.controls.anyRepeated(sonicbros.sim.Pad.UP) && scroll > 0) { scroll = Math.max(0, scroll - 16); g.sfx(Game.SFX_MOVE); }
        if (g.controls.anyRepeated(sonicbros.sim.Pad.DOWN) && scroll < maxScroll) { scroll = Math.min(maxScroll, scroll + 16); g.sfx(Game.SFX_MOVE); }
        if (t > 10 && (g.controls.anyAccept() || g.controls.anyBack())) {
            g.sfx(Game.SFX_BACK);
            g.go(new MainMenu(g));
        }
    }

    /** The left and right margin of the page's text. */
    private static final int MARGIN = 16;

    private void addSection(SceneCanvas c, ModMessages m, List<Row> rows, int maxW, boolean forceHost,
                            String headingKey, String... bodyKeys) {
        String head = BrosMessages.fitBlockWidth(c, g.font, m.text(headingKey), maxW, forceHost);
        int headH = Math.max(11, BrosMessages.heightBlock(c, g.font, head, forceHost));
        rows.add(new Row(head, 0xFFFFE040, headH, 1));
        for (String key : bodyKeys) {
            for (String line : BrosMessages.wrapLines(c, g.font, m.text(key), maxW, m.languageTag(), forceHost)) {
                int lineH = Math.max(10, BrosMessages.heightBlock(c, g.font, line, forceHost));
                rows.add(new Row(line, 0xFFE8E8F0, lineH, 0));
            }
        }
        if (!rows.isEmpty()) {
            Row last = rows.get(rows.size() - 1);
            rows.set(rows.size() - 1, new Row(last.text(), last.color(), last.height(), 3));
        }
    }

    private boolean pageCovered(ModMessages m, String... keys) {
        for (String key : keys) {
            if (!g.font.coversSmall(m.text(key))) return false;
        }
        return true;
    }

    @Override public void draw(SceneCanvas c) {
        int w = g.width();
        ModMessages m = g.messages();
        g.menuBackground(c, 0);
        String title = m.text("howto.heading", Map.of("page", page + 1, "total", 3));
        g.bigCentered(c, title, 2, w / 2, 8, 0xFFFFFFFF, 0xFF80B0FF);
        String rawFoot = m.text("howto.footer");
        List<Row> rows = new ArrayList<>();
        boolean forceHost;
        switch (page) {
            case 0 -> forceHost = !pageCovered(m, "howto.goal.heading", "howto.goal.body",
                    "howto.modes.heading", "howto.modes.stock", "howto.modes.time", "howto.modes.stamina",
                    "howto.recovery.heading", "howto.recovery.body", "howto.footer");
            case 1 -> forceHost = !pageCovered(m, "howto.keyboard.heading", "howto.keyboard.arrows", "howto.keyboard.wasd",
                    "howto.gamepads.heading", "howto.gamepads.body",
                    "howto.technique.heading", "howto.technique.body", "howto.footer");
            default -> forceHost = !pageCovered(m, "howto.monitors.heading", "howto.monitors.body",
                    "howto.defence.heading", "howto.defence.body", "howto.footer");
        }
        String foot = BrosMessages.fitBlockWidth(c, g.font, rawFoot, w - 12, forceHost);
        int footY = g.height() - Math.max(12, BrosMessages.heightBlock(c, g.font, foot, forceHost) + 1);
        int topY = g.font.coversDisplay(title) ? 40 : 28;
        int viewH = Math.max(40, footY - 3 - topY);
        int maxW = w - 2 * MARGIN;
        switch (page) {
            case 0 -> {
                addSection(c, m, rows, maxW, forceHost, "howto.goal.heading", "howto.goal.body");
                addSection(c, m, rows, maxW, forceHost, "howto.modes.heading",
                        "howto.modes.stock", "howto.modes.time", "howto.modes.stamina");
                addSection(c, m, rows, maxW, forceHost, "howto.recovery.heading", "howto.recovery.body");
            }
            case 1 -> {
                addSection(c, m, rows, maxW, forceHost, "howto.keyboard.heading",
                        "howto.keyboard.arrows", "howto.keyboard.wasd");
                addSection(c, m, rows, maxW, forceHost, "howto.gamepads.heading",
                        "howto.gamepads.body");
                addSection(c, m, rows, maxW, forceHost, "howto.technique.heading",
                        "howto.technique.body");
            }
            default -> {
                addSection(c, m, rows, maxW, forceHost, "howto.monitors.heading", "howto.monitors.body");
                addSection(c, m, rows, maxW, forceHost, "howto.defence.heading", "howto.defence.body");
            }
        }
        int totalH = 0;
        for (Row r : rows) totalH += r.height() + r.gapAfter();
        maxScroll = Math.max(0, totalH - viewH);
        if (scroll > maxScroll) scroll = maxScroll;
        c.clip(0, topY, w, viewH);
        int y = topY - scroll;
        for (Row r : rows) {
            if (y >= topY && y + r.height() <= topY + viewH) {
                BrosMessages.drawBlockLine(c, g.font, r.text(), MARGIN, y, r.color(), forceHost);
            }
            y += r.height() + r.gapAfter();
        }
        c.unclip();
        if (scroll > 0) g.font.draw(c, "^", w - 12, topY, 0xFFFFE040);
        if (scroll < maxScroll) g.font.draw(c, "v", w - 12, topY + viewH - 10, 0xFFFFE040);
        BrosMessages.drawBlockCentered(c, g.font, foot, w / 2, footY, 0xA0FFFFFF, forceHost);
    }

    @Override public String name() { return "howto"; }
}
