package sonicbros.ui;

import com.openggf.mods.scene.SceneCanvas;
import sonicbros.sim.Pad;

/** VERSUS, RULES, RECORDS, HOW TO PLAY and EXIT. */
public final class MainMenu implements Screen {
    private final String[] itemKeys = {
            "menu.versus", "menu.classic", "menu.rules", "menu.move_list",
            "menu.records", "menu.how_to_play", "menu.exit"
    };
    private final Game g;
    private int cursor;
    private int t;

    public MainMenu(Game g) {
        this.g = g;
    }

    @Override public void enter() {
        g.music(Game.MUS_MENU);
        t = 0;
    }

    @Override public void update() {
        t++;
        if (t % 3 == 0) g.buildNextStage();
        if (g.controls.anyRepeated(Pad.UP)) { cursor = (cursor + itemKeys.length - 1) % itemKeys.length; g.sfx(Game.SFX_MOVE); }
        if (g.controls.anyRepeated(Pad.DOWN)) { cursor = (cursor + 1) % itemKeys.length; g.sfx(Game.SFX_MOVE); }
        if (g.controls.anyBack()) { g.sfx(Game.SFX_BACK); g.go(new TitleScreen(g)); return; }
        String who = g.controls.whoPressed(Pad.ATTACK | Pad.JUMP | Pad.START);
        if (who == null) return;
        g.sfx(Game.SFX_ACCEPT);
        switch (cursor) {
            case 0 -> { g.voice("ann-versus"); g.go(new SelectScreen(g, who)); }
            case 1 -> { g.voice("ann-classic"); g.go(new ClassicScreen(g, who)); }
            case 2 -> g.go(new RulesScreen(g));
            case 3 -> g.go(new MovesScreen(g, 0, 0));
            case 4 -> g.go(new RecordsScreen(g));
            case 5 -> g.go(new HowToScreen(g));
            default -> g.ctx.exitToMasterTitle();
        }
    }

    @Override public void draw(SceneCanvas c) {
        int w = g.width();
        g.menuBackground(c, 0);
        g.bigCentered(c, "SUPER SONIC BROS", 3, w / 2, 14, 0xFFFFF060, 0xFFF06010);
        String[] labels = new String[itemKeys.length];
        boolean menuHost = false;
        for (int i = 0; i < itemKeys.length; i++) {
            labels[i] = g.messages().text(itemKeys[i]);
            if (!g.font.coversSmall(labels[i])) menuHost = true;
        }
        String rawFooter = g.messages().text("menu.footer");
        if (!g.font.coversSmall(rawFooter)) menuHost = true;
        int maxW = 0;
        int maxH = 10;
        for (String label : labels) {
            maxW = Math.max(maxW, BrosMessages.widthBlock(c, g.font, label, menuHost));
            maxH = Math.max(maxH, BrosMessages.heightBlock(c, g.font, label, menuHost));
        }
        String footer = BrosMessages.fitBlockWidth(c, g.font, rawFooter, w - 12, menuHost);
        int footH = BrosMessages.heightBlock(c, g.font, footer, menuHost);
        int footY = g.height() - Math.max(12, footH + 1);
        int bw = Math.min(w - 110, Math.max(180, maxW + 24));
        int step = Math.min(23, Math.max(18, (footY - 52) / itemKeys.length));
        int bh = Math.min(step - 2, Math.max(20, maxH + 2));
        for (int i = 0; i < itemKeys.length; i++) {
            boolean sel = i == cursor;
            int y = 48 + i * step;
            int x = w / 2 - bw / 2 + (sel ? (int) (Math.sin(t * 0.2) * 2) : 0);
            g.panel(c, x, y, bw, bh, sel ? 0xFFFFE040 : 0xFF405080);
            if (sel) c.fill(x + 1, y + 1, bw - 2, bh - 2, 0x403060C0);
            // Rows in the level-select font, as the game's own menus set them.
            int th = BrosMessages.heightBlock(c, g.font, labels[i], menuHost);
            int ty = y + Math.max(1, (bh - th) / 2);
            BrosMessages.drawBlockCentered(c, g.font,
                    BrosMessages.fitBlockWidth(c, g.font, labels[i], bw - 10, menuHost),
                    w / 2, ty, sel ? 0xFFFFE040 : 0xFFB0B8D0, menuHost);
        }
        // A fighter cheering beside the menu.
        int fighter = (int) ((t / 180) % g.roster.all().size());
        g.drawVictory(c, fighter, 0, 54, 190, 1.4, t);
        BrosMessages.drawBlockCentered(c, g.font, footer, w / 2, footY, 0xA0FFFFFF, menuHost);
    }

    @Override public String name() { return "menu"; }
}
