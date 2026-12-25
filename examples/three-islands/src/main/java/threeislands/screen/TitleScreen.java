package threeislands.screen;

import com.openggf.mods.scene.SceneBackdrop;
import com.openggf.mods.scene.SceneCanvas;
import com.openggf.mods.scene.SceneDraw;
import com.openggf.mods.scene.SceneLevelKit;
import java.util.List;
import java.util.Optional;
import threeislands.Game;
import threeislands.art.Heroes;
import threeislands.audio.Audio;
import threeislands.core.HeroId;
import threeislands.core.Progress;
import threeislands.core.Zone;
import threeislands.view.Lettering;
import threeislands.view.Ui;

/**
 * Three ROM-backed island vistas, linked by the party and a quiet emerald motif.
 * Background planes are cropped into windows, never repeated vertically.
 */
public final class TitleScreen implements Screen {
    private final Zone[] skyZones = {Zone.GREEN_HILL, Zone.EMERALD_HILL, Zone.ANGEL_ISLAND};
    private final String[] panelKeys = {"title.panel.south", "title.panel.west", "title.panel.angel"};
    private final int[] accents = {0xFF70D8C0, 0xFFFFD078, 0xFFAC98E8};
    private final SceneBackdrop[] skies = new SceneBackdrop[3];
    private int loaded;
    private int selected;
    private long ticks;
    private boolean confirmNew;
    private Optional<Progress> save;

    public TitleScreen(Game game) {
        save = game.readSave();
        selected = save.isPresent() ? 1 : 0;
    }

    @Override
    public String name() {
        return confirmNew ? "TITLE_CONFIRM" : "TITLE";
    }

    private List<String> options(Game game) {
        return List.of(
                game.messages.text("title.menu.new_game"),
                game.messages.text("title.menu.continue"),
                game.messages.text("title.menu.quit"));
    }

    @Override
    public void update(Game game) {
        ticks++;
        game.audio.music("s3k", Audio.MUS_TITLE);
        if (loaded < skyZones.length && ticks > 1) {
            SceneLevelKit kit = game.art.kit(skyZones[loaded]);
            if (kit != null) skies[loaded] = kit.backdrop();
            loaded++;
        }
        if (confirmNew) {
            if (game.controls.left() || game.controls.right() || game.controls.up() || game.controls.down()) {
                selected = 1 - selected;
                game.audio.sfx(Audio.SFX_CURSOR);
            }
            if (game.controls.back()) {
                game.audio.sfx(Audio.SFX_CURSOR);
                confirmNew = false;
                selected = 0;
            } else if (game.controls.accept()) {
                confirmNew = false;
                if (selected == 0) {
                    game.audio.sfx(Audio.SFX_REGISTER);
                    game.newGame();
                } else {
                    game.audio.sfx(Audio.SFX_CURSOR);
                    selected = 0;
                }
            }
            return;
        }
        int count = 3;
        if (game.controls.up()) {
            selected = (selected + count - 1) % count;
            if (selected == 1 && save.isEmpty()) selected = 0;
            game.audio.sfx(Audio.SFX_CURSOR);
        }
        if (game.controls.down()) {
            selected = (selected + 1) % count;
            if (selected == 1 && save.isEmpty()) selected = 2;
            game.audio.sfx(Audio.SFX_CURSOR);
        }
        if (game.controls.accept() || game.controls.menu()) {
            switch (selected) {
                case 0 -> {
                    if (game.hasStoredSave()) {
                        game.audio.sfx(Audio.SFX_CURSOR);
                        confirmNew = true;
                        selected = 1;
                    } else {
                        game.audio.sfx(Audio.SFX_REGISTER);
                        game.newGame();
                    }
                }
                case 1 -> save.ifPresent(progress -> {
                    game.audio.sfx(Audio.SFX_REGISTER);
                    game.continueGame(progress);
                });
                default -> {
                    game.audio.fadeOut();
                    game.ctx.exitToMasterTitle();
                }
            }
        }
    }

    @Override
    public void draw(Game game, SceneCanvas c) {
        int w = c.width();
        int h = c.height();
        c.clear(0x080E20);
        for (int y = 0; y < h; y += 4) {
            c.fill(0, y, w, Math.min(4, h - y), Ui.mix(0xFF182C48, 0xFF080C1C, y / (double) h));
        }
        for (int i = 0; i < 32; i++) {
            int x = Math.floorMod(i * 83 + 17, w);
            int y = Math.floorMod(i * 37 + 7, 64);
            int alpha = 40 + (int) (30 * (1 + Math.sin(ticks * 0.025 + i)));
            c.fill(x, y, 1, 1, alpha << 24 | 0xB8D8FF);
        }
        String title = "THREE ISLANDS";
        if (game.lettering.titleFits(title)) {
            int tw = game.lettering.titleWidth(title);
            game.lettering.title(c, title, (w - tw) / 2, 18);
        } else {
            drawFallbackTitle(game, c, title, w);
        }
        String subtitle = game.messages.text("title.subtitle");
        if (game.lettering.menuReady()) game.lettering.centred(c, subtitle, w / 2, 48, Lettering.Ink.WHITE);
        else game.font.centered(c, subtitle, w / 2, 49, 0xFFB8CCE0);
        drawPanels(game, c, w, h);
    }

    private void drawFallbackTitle(Game game, SceneCanvas c, String title, int w) {
        int scale = w >= 360 ? 3 : 2;
        int tw = game.font.width(title) * scale;
        int titleX = (w - tw) / 2;
        game.font.draw(c, title, titleX + 2, 23, 0xFF030812, scale);
        game.font.draw(c, title, titleX, 20, 0xFFB07838, scale);
        game.font.draw(c, title, titleX, 18, 0xFFFFE5A0, scale);
    }

    private void drawPanels(Game game, SceneCanvas c, int w, int h) {
        int panelWidth = Math.min(116, (w - 40) / 3);
        int left = (w - (panelWidth * 3 + 12)) / 2;
        String[] games = {"s1", "s2", "s3k"};
        HeroId[] heroes = {HeroId.SONIC, HeroId.TAILS, HeroId.KNUCKLES};
        for (int i = 0; i < skies.length; i++) {
            int x = left + i * (panelWidth + 6);
            int centre = x + panelWidth / 2;
            c.fill(x - 1, 70, panelWidth + 2, 80, 0xFF030812);
            c.fill(x, 71, panelWidth, 78, accents[i]);
            c.fill(x + 1, 72, panelWidth - 2, 76, 0xFF182840);
            SceneBackdrop sky = skies[i];
            if (sky != null) {
                int top = Math.max(0, Math.min(i == 2 ? 352 : 64, sky.image().height() - 76));
                c.drawBackdrop(sky, x + 1, 72, panelWidth - 2, 76, top, ticks * 0.25, ticks);
            }
            String panelName = game.messages.text(panelKeys[i]);
            int headerH = game.lettering.menuReady()
                    ? Math.max(14, game.lettering.lineHeight(c, panelName) + 4)
                    : Math.max(14, game.font.lineHeight(c, panelName) + 3);
            c.fill(x + 1, 72, panelWidth - 2, headerH, 0xD80A245C);
            c.fill(x + 1, 72 + headerH - 1, panelWidth - 2, 1, accents[i]);
            if (game.lettering.menuReady()) {
                game.lettering.centred(c, panelName, centre, 74, Lettering.Ink.YELLOW);
            } else {
                game.font.centered(c, panelName, centre, 74, accents[i]);
            }
            c.fill(x + 1, 137, panelWidth - 2, 11, 0xFF101C30);
            c.fill(x + 8, 137, panelWidth - 16, 1, accents[i]);
            if (game.art.has(games[i])) {
                String g = game.heroes.gameFor(games[i], heroes[i]);
                game.heroes.draw(c, g, heroes[i], Heroes.IDLE, centre, 138, i == 2, ticks,
                        SceneDraw.plain(), -1);
            }
        }
        var emeralds = game.art.sprites("s3k:emeralds");
        if (emeralds != null) {
            for (int i = 0; i < 7; i++) {
                int x = w / 2 + (i - 3) * 13;
                int y = 8 + (int) Math.round(Math.sin(ticks * 0.035 + i * 0.6));
                c.draw(emeralds.frame(i), x, y, SceneDraw.plain().withScale(0.5f));
            }
        }
        if (game.lettering.menuReady()) {
            nativeMenu(game, c, w, h);
            return;
        }
        if (confirmNew) {
            String ask = game.messages.text("title.confirm_overwrite");
            String yes = game.messages.text("common.yes");
            String no = game.messages.text("common.no");
            int lh = game.font.lineHeight(c, ask);
            int pw = Math.min(w - 16, Math.max(232, game.font.width(c, ask) + 20));
            int ph = Math.max(47, lh * 2 + 20);
            int top = Math.min(157, h - ph - 14);
            game.ui.window(c, (w - pw) / 2, top, pw, ph);
            game.font.centered(c, ask, w / 2, top + 8, Ui.TEXT);
            int ay = top + 12 + lh;
            game.font.draw(c, yes, w / 2 - 44, ay, selected == 0 ? Ui.GOLD : Ui.DIM);
            game.font.draw(c, no, w / 2 + 20, ay, selected == 1 ? Ui.GOLD : Ui.DIM);
            game.ui.cursor(c, (selected == 0 ? w / 2 - 44 : w / 2 + 20) - 3, ay, ticks);
        } else {
            List<String> options = options(game);
            int pitch = Math.max(14, game.ui.rowPitch(c, options) + 2);
            int widest = 96;
            for (String label : options) widest = Math.max(widest, game.font.width(c, label) + 24);
            int boxW = Math.min(w - 20, widest + 14);
            int boxH = options.size() * pitch + 6;
            int top = Math.min(156, h - boxH - 14);
            c.fill((w - boxW) / 2, top, boxW, boxH, 0x90050B19);
            c.fill(w / 2 - 44, top, 88, 1, 0x806C8CA8);
            for (int i = 0; i < options.size(); i++) {
                boolean enabled = i != 1 || save.isPresent();
                int y = top + 4 + i * pitch;
                String label = options.get(i);
                int x = w / 2 - game.font.width(c, label) / 2;
                if (i == selected) c.fill((w - boxW) / 2 + 6, y - 1, boxW - 12, pitch - 1, 0xFF233650);
                game.font.shadowed(c, label, x, y, !enabled ? 0xFF606880 : i == selected ? Ui.GOLD : Ui.TEXT);
                if (i == selected) game.ui.cursor(c, x - 4, y, ticks);
            }
        }
        List<String> notices = game.notices();
        int ny = 4;
        for (String notice : notices) {
            game.font.draw(c, notice, 6, ny, Ui.BAD);
            ny += game.font.lineHeight(c, notice);
        }
        String hint = game.messages.text("title.hint.select");
        String credit = game.messages.text("title.credit");
        int footerY = h - Math.max(11, Math.max(game.font.lineHeight(c, hint), game.font.lineHeight(c, credit)));
        game.font.draw(c, hint, 6, footerY, 0x90FFFFFF);
        game.font.draw(c, credit, w - game.font.width(c, credit) - 6, footerY, 0x90FFFFFF);
    }

    private void nativeMenu(Game game, SceneCanvas c, int w, int h) {
        Lettering l = game.lettering;
        String hint = game.messages.text("title.hint.select");
        String credit = game.messages.text("title.credit");
        int footerH = Math.max(12, Math.max(l.lineHeight(c, hint), l.lineHeight(c, credit)));
        if (confirmNew) {
            String ask = game.messages.text("title.confirm_overwrite");
            String yes = game.messages.text("common.yes");
            String no = game.messages.text("common.no");
            int pitch = Math.max(Lettering.MENU_PITCH + 4, Math.max(l.lineHeight(c, ask), l.lineHeight(c, yes)) + 2);
            List<String> wrapped = l.wrap(c, ask, w - 30, game.lang());
            int pw = 120;
            for (String line : wrapped) pw = Math.max(pw, l.textWidth(c, line) + 16);
            int ph = (wrapped.size() + 1) * pitch + 8;
            int top = Math.min(156, h - footerH - ph - 2);
            l.plate(c, (w - pw) / 2, top, pw, ph);
            for (int i = 0; i < wrapped.size(); i++) {
                l.centred(c, wrapped.get(i), w / 2, top + 5 + i * pitch, Lettering.Ink.WHITE);
            }
            String[] answers = {yes, no};
            int ay = top + 5 + wrapped.size() * pitch;
            for (int i = 0; i < 2; i++) {
                int cx = w / 2 + (i == 0 ? -38 : 38);
                int aw = l.textWidth(c, answers[i]);
                if (selected == i) l.highlight(c, cx - aw / 2 - 3, ay - 2, aw + 6, pitch - 2);
                l.centred(c, answers[i], cx, ay, selected == i ? Lettering.Ink.YELLOW : Lettering.Ink.WHITE);
            }
        } else {
            List<String> options = options(game);
            int pitch = Lettering.MENU_PITCH + 4;
            int widest = 0;
            for (String option : options) {
                widest = Math.max(widest, l.textWidth(c, option));
                pitch = Math.max(pitch, l.lineHeight(c, option) + 2);
            }
            int pw = Math.min(w - 16, widest + 34);
            int ph = options.size() * pitch + 8;
            int top = Math.min(156, h - footerH - ph - 3);
            l.plate(c, (w - pw) / 2, top, pw, ph);
            for (int i = 0; i < options.size(); i++) {
                boolean enabled = i != 1 || save.isPresent();
                String label = options.get(i);
                int y = top + 5 + i * pitch;
                if (i == selected) l.highlight(c, (w - pw) / 2 + 4, y - 2, pw - 8, pitch - 1);
                l.centred(c, label, w / 2, y, !enabled ? Lettering.Ink.GREY : i == selected ? Lettering.Ink.YELLOW : Lettering.Ink.WHITE);
            }
        }
        List<String> notices = game.notices();
        int ny = 4;
        for (String notice : notices) {
            l.text(c, notice, 6, ny, Lettering.Ink.RED);
            ny += l.lineHeight(c, notice);
        }
        int footerY = h - footerH;
        if (!game.quiet()) l.text(c, hint, 6, footerY, Lettering.Ink.GREY);
        if (l.textWidth(c, hint) + l.textWidth(c, credit) + 20 <= w) {
            l.text(c, credit, w - 6 - l.textWidth(c, credit), footerY, Lettering.Ink.GREY);
        }
    }
}
