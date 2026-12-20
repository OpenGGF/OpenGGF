package sonicbros.ui;

import com.openggf.mods.ModMessages;
import com.openggf.mods.scene.SceneCanvas;
import java.util.Map;

/** Controls and the basics: damage, knockback, blast lines, specials and monitors. */
public final class HowToScreen implements Screen {
    private final Game g;
    private int page;
    private long t;

    public HowToScreen(Game g) {
        this.g = g;
    }

    @Override public void update() {
        t++;
        if (g.controls.anyRepeated(sonicbros.sim.Pad.LEFT)) { page = (page + 2) % 3; g.sfx(Game.SFX_MOVE); }
        if (g.controls.anyRepeated(sonicbros.sim.Pad.RIGHT)) { page = (page + 1) % 3; g.sfx(Game.SFX_MOVE); }
        if (t > 10 && (g.controls.anyAccept() || g.controls.anyBack())) {
            g.sfx(Game.SFX_BACK);
            g.go(new MainMenu(g));
        }
    }

    /** The left and right margin of the page's text. */
    private static final int MARGIN = 16;

    private int section(SceneCanvas c, ModMessages m, int y, int maxY, String headingKey, String... bodyKeys) {
        int maxW = g.width() - 2 * MARGIN;
        if (y < maxY) {
            String head = BrosMessages.fitWidth(c, g.font, m.text(headingKey), maxW);
            g.font.draw(c, head, MARGIN, y, 0xFFFFE040);
            y += Math.max(12, g.font.lineHeight(c, head) + 1);
        }
        for (String key : bodyKeys) {
            for (String line : BrosMessages.wrapLines(c, g.font, m.text(key), maxW, m.languageTag())) {
                if (y + 8 > maxY) return y;
                g.font.draw(c, line, MARGIN, y, 0xFFE8E8F0);
                y += Math.max(11, g.font.lineHeight(c, line));
            }
        }
        return y + 3;
    }

    @Override public void draw(SceneCanvas c) {
        int w = g.width();
        ModMessages m = g.messages();
        g.menuBackground(c, 0);
        g.bigCentered(c, m.text("howto.heading", Map.of("page", page + 1, "total", 3)), 2, w / 2, 8, 0xFFFFFFFF, 0xFF80B0FF);
        String foot = BrosMessages.fitWidth(c, g.font, m.text("howto.footer"), w - 12);
        int footY = g.height() - Math.max(12, g.font.lineHeight(c, foot) + 1);
        int y = 40;
        switch (page) {
            case 0 -> {
                y = section(c, m, y, footY - 4, "howto.goal.heading", "howto.goal.body");
                y = section(c, m, y, footY - 4, "howto.modes.heading",
                        "howto.modes.stock", "howto.modes.time", "howto.modes.stamina");
                section(c, m, y, footY - 4, "howto.recovery.heading", "howto.recovery.body");
            }
            case 1 -> {
                y = section(c, m, y, footY - 4, "howto.keyboard.heading",
                        "howto.keyboard.arrows", "howto.keyboard.wasd");
                y = section(c, m, y, footY - 4, "howto.gamepads.heading",
                        "howto.gamepads.body");
                section(c, m, y, footY - 4, "howto.technique.heading",
                        "howto.technique.body");
            }
            default -> {
                y = section(c, m, y, footY - 4, "howto.monitors.heading", "howto.monitors.body");
                section(c, m, y, footY - 4, "howto.defence.heading", "howto.defence.body");
            }
        }
        g.textCentered(c, foot, w / 2, footY, 0xA0FFFFFF);
    }

    @Override public String name() { return "howto"; }
}
