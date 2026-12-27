package eggsky.ui;

import com.openggf.mods.scene.SceneCanvas;
import com.openggf.mods.scene.SceneDraw;
import com.openggf.mods.scene.SceneLevelKit;
import com.openggf.mods.scene.SceneSprite;
import eggsky.Game;
import eggsky.Mode;
import eggsky.art.Art;
import eggsky.core.Controls;
import eggsky.core.Sound;
import eggsky.space.Body;
import eggsky.space.Cam;
import eggsky.space.PlanetTexture;
import eggsky.space.SpaceRenderer;
import eggsky.world.PlanetSpec;
import eggsky.world.StarSystem;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * The title: a planet made from Angel Island's own blocks turning in space, the Egg Mobile
 * cruising past, the logo, and Continue / New Expedition / How to Play / the stock game.
 */
public final class TitleMode implements Mode {
    enum MenuItem {
        CONTINUE("title.menu.continue"),
        NEW_EXPEDITION("title.menu.new_expedition"),
        HOW_TO_PLAY("title.menu.how_to_play");

        final String key;

        MenuItem(String key) {
            this.key = key;
        }
    }

    private final List<MenuItem> options = new ArrayList<>();
    private int choice;
    private int age;
    private boolean confirmNew;
    private boolean help;
    private int helpPage;
    private SpaceRenderer renderer;
    private final Cam cam = new Cam();
    private final List<Body> bodies = new ArrayList<>();
    private float shipX = -60;

    @Override
    public boolean live() {
        return false;
    }

    /** The title menu: the mod's own entries only (Back leaves for the stock game, see {@link #update}). */
    static List<MenuItem> menu(boolean hasSave) {
        List<MenuItem> out = new ArrayList<>();
        if (hasSave) {
            out.add(MenuItem.CONTINUE);
        }
        out.add(MenuItem.NEW_EXPEDITION);
        out.add(MenuItem.HOW_TO_PLAY);
        return out;
    }

    @Override
    public void enter(Game g) {
        g.voice.reset();
        options.clear();
        options.addAll(menu(g.hasSave()));
        choice = 0;
        g.sound.resetMusic();
        g.sound.music(Sound.M_DATA_SELECT);
        cam.width = g.width;
        cam.height = g.height;
        renderer = new SpaceRenderer(0x5EEDL, 0xFFFFE070);
        renderer.sunSize = 2600;
        // A planet remixed from the first usable biome, recoloured as a lush world.
        PlanetSpec spec = null;
        SceneLevelKit kit = null;
        if (!g.usableBiomes.isEmpty()) {
            spec = new PlanetSpec(0x7171L, 0, StarSystem.YELLOW, g.usableBiomes.subList(0, 1));
            kit = g.art.levelKit(spec.biome.game(), spec.biome.zone(), spec.biome.act());
        }
        Body planet = new Body(0, 2600, -1300, 9000, 3200, 0.35, 0.0012, spec, false);
        planet.texture = spec == null ? null : PlanetTexture.build(spec, kit);
        bodies.add(planet);
        cam.x = 0;
        cam.y = 0;
        cam.z = 0;
        cam.yaw = 0.05;
        cam.pitch = -0.05;
        cam.update();
    }

    private int menuStep(Game g) {
        int step = 14;
        for (MenuItem item : options) step = Math.max(step, g.font.lineHeight(g.t(item.key)) + 3);
        return step;
    }

    private int menuTop(Game g, int step) {
        return Math.min(150, g.height - options.size() * step - 8);
    }

    @Override
    public void update(Game g) {
        age++;
        Controls in = g.in;
        for (Body b : bodies) {
            b.spin += b.spinSpeed;
        }
        cam.yaw = 0.05 + Math.sin(age * 0.002) * 0.04;
        cam.update();
        renderer.render(cam, bodies, g.ticks);
        shipX += 0.9f;
        if (shipX > g.width + 120) {
            shipX = -120;
        }
        if (help) {
            if (in.confirmPressed || in.rightPressed) {
                helpPage++;
                g.sound.sfx(Sound.SWITCH, 3);
                if (helpPage > 2) {
                    help = false;
                }
            } else if (in.backPressed) {
                help = false;
            } else if (in.leftPressed && helpPage > 0) {
                helpPage--;
            }
            return;
        }
        // The title menu offers only the mod. Back (B, X, Backspace or a right click) returns to the stock
        // Sonic 3 & Knuckles title, and holding Escape reaches the master title from any scene.
        if (in.backPressed && age > 10) {
            g.ctx.exitToGameTitle();
            return;
        }
        if (in.upRepeat) {
            choice = Math.floorMod(choice - 1, options.size());
            confirmNew = false;
            g.sound.sfx(Sound.SWITCH, 3);
        }
        if (in.downRepeat) {
            choice = Math.floorMod(choice + 1, options.size());
            confirmNew = false;
            g.sound.sfx(Sound.SWITCH, 3);
        }
        if (in.mouseMoved) {
            int step = menuStep(g);
            int baseY = menuTop(g, step);
            for (int i = 0; i < options.size(); i++) {
                int y = baseY + i * step;
                if (in.mouseY >= y - 3 && in.mouseY < y + step - 3 && Math.abs(in.mouseX - g.width / 2) < 90) {
                    choice = i;
                }
            }
        }
        if (in.confirmPressed && age > 10) {
            MenuItem option = options.get(choice);
            switch (option) {
                case CONTINUE -> {
                    if (g.load()) {
                        g.sound.sfx(Sound.STARPOST);
                        if (g.player.planet >= 0) {
                            g.land(g.player.planet, false);
                        } else {
                            g.setMode(new eggsky.space.SpaceMode(eggsky.space.SpaceMode.ARRIVE_RESUME, -1));
                        }
                    }
                }
                case NEW_EXPEDITION -> {
                    if (g.hasStoredSave() && !confirmNew) {
                        confirmNew = true;
                        g.sound.sfx(Sound.ERROR);
                        return;
                    }
                    g.sound.sfx(Sound.LAUNCH_GO);
                    g.newExpedition(g.newSeed(), 1, null);
                    g.setMode(new IntroMode());
                }
                case HOW_TO_PLAY -> {
                    help = true;
                    helpPage = 0;
                }
            }
        }
    }

    @Override
    public void draw(Game g, SceneCanvas c) {
        renderer.draw(c, g.width, g.height);
        renderer.drawStars(c, cam, g.ticks);
        Font f = g.font;
        // The Egg Mobile cruising past with a laugh.
        SceneSprite body = g.art.frame("ship", Art.SHIP_BODY);
        SceneSprite head = g.art.frame("ship", (age / 40) % 5 == 0 ? Art.SHIP_HEAD_LAUGH
                : (age / 10) % 2 == 0 ? Art.SHIP_HEAD_IDLE0 : Art.SHIP_HEAD_IDLE1);
        SceneSprite flame = g.art.frame("ship", Art.SHIP_FLAME);
        // In a title shot the Egg Mobile cruises below the wordmark, where the menu would be.
        float sy = (g.cinema ? 156 : 112) + (float) Math.sin(age * 0.04) * 6;
        if (flame != null && (age / 2) % 2 == 0) {
            c.draw(flame, shipX - 30, sy + 2, SceneDraw.plain().withFlipX(true).withScale(1.3f));
        }
        if (head != null) {
            c.draw(head, shipX, sy - 0x1C, SceneDraw.plain().withFlipX(true));
        }
        if (body != null) {
            c.draw(body, shipX, sy, SceneDraw.plain().withFlipX(true));
        }
        // Logo (brand title stays "EGGMAN'S SKY" in native S3K title-card letters).
        float drop = Math.min(1, age / 40f);
        float logoY = -50 + 66 * (1 - (1 - drop) * (1 - drop));
        String tagline = g.t("title.tagline");
        if (f.titleWidth("EGGMAN'S") > 0) {
            f.drawBig(c, "EGGMAN'S SKY", g.width / 2f, logoY + 6, 4, 0, 0, 255);
            if (age > 40) {
                f.centre(c, tagline, g.width / 2, (int) logoY + 64, 0xFFFFFFFF);
            }
        } else {
            f.drawBig(c, "EGGMAN'S", g.width / 2f, logoY, 3, 0xFFFFF0A0, 0xFFE08020, 255);
            f.drawBig(c, "SKY", g.width / 2f, logoY + 26, 7, 0xFFFFFFFF, 0xFF40A0FF, 255);
            if (age > 40) {
                f.centre(c, tagline, g.width / 2, (int) logoY + 82, 0xFFC0D8FF);
            }
        }
        if (g.cinema) {
            // A title shot: the wordmark and tagline only.
            return;
        }
        if (help) {
            drawHelp(g, c);
            return;
        }
        int step = menuStep(g);
        int baseY = menuTop(g, step);
        for (int i = 0; i < options.size(); i++) {
            int y = baseY + i * step;
            MenuItem item = options.get(i);
            String text = (item == MenuItem.NEW_EXPEDITION && confirmNew && i == choice)
                    ? g.t("title.confirm_overwrite") : g.t(item.key);
            int w = g.font.width(text) + 16;
            if (i == choice) {
                Ui.focus(c, g.width / 2 - w / 2, y - 3, w, step - 1, g.ticks);
            }
            f.centre(c, text, g.width / 2, y, i == choice ? 0xFFFFFFFF : 0xFF90A0C8);
        }
    }

    private void drawHelp(Game g, SceneCanvas c) {
        Font f = g.font;
        int x = 18;
        int w = g.width - 36;
        String heading = g.t("title.help." + helpPage + ".title");
        String bodyText = g.t("title.help." + helpPage + ".body");
        List<String> lines = Ui.wrap(f, bodyText, w - 20, g.langTag());
        int titleH = f.bigHeight(heading, 2);
        int lineH = Math.max(10, Math.min(17, f.lineHeight(lines)));
        String footer = g.t("title.help.footer", Map.of("page", helpPage + 1));
        int footH = f.lineHeight(footer);
        int panelH = Math.min(g.height - 16, Math.max(112, titleH + 22 + lines.size() * lineH + footH + 4));
        int y = Math.max(8, g.height - 8 - panelH);
        Ui.panel(c, x, y, w, panelH);
        f.drawBig(c, heading, g.width / 2f, y + 6, 2, 0xFFFFFFFF, Ui.GOLD, 255);
        int ly = y + 12 + titleH;
        int maxY = y + panelH - footH - 4;
        f.beginBlock(lines);
        try {
            for (String line : lines) {
                if (ly + lineH - 2 > maxY) {
                    break;
                }
                f.drawLevel(c, line, x + 10, ly, 0xFFE0E8FF);
                ly += lineH;
            }
        } finally {
            f.endBlock();
        }
        f.right(c, footer, x + w - 6, y + panelH - footH - 2, Ui.DIM);
    }
}
