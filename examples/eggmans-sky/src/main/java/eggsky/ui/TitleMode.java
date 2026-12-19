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

/**
 * The title: a planet made from Angel Island's own blocks turning in space, the Egg Mobile
 * cruising past, the logo, and Continue / New Expedition / How to Play / the stock game.
 */
public final class TitleMode implements Mode {
    private final List<String> options = new ArrayList<>();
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
    static List<String> menu(boolean hasSave) {
        List<String> out = new ArrayList<>();
        if (hasSave) {
            out.add("CONTINUE");
        }
        out.add("NEW EXPEDITION");
        out.add("HOW TO PLAY");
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
            for (int i = 0; i < options.size(); i++) {
                int y = 150 + i * 14;
                if (in.mouseY >= y - 3 && in.mouseY < y + 10 && Math.abs(in.mouseX - g.width / 2) < 90) {
                    choice = i;
                }
            }
        }
        if (in.confirmPressed && age > 10) {
            String option = options.get(choice);
            switch (option) {
                case "CONTINUE" -> {
                    if (g.load()) {
                        g.sound.sfx(Sound.STARPOST);
                        if (g.player.planet >= 0) {
                            g.land(g.player.planet, false);
                        } else {
                            g.setMode(new eggsky.space.SpaceMode(eggsky.space.SpaceMode.ARRIVE_RESUME, -1));
                        }
                    }
                }
                case "NEW EXPEDITION" -> {
                    if (g.hasStoredSave() && !confirmNew) {
                        confirmNew = true;
                        g.sound.sfx(Sound.ERROR);
                        return;
                    }
                    g.sound.sfx(Sound.LAUNCH_GO);
                    g.newExpedition(g.newSeed(), 1, null);
                    g.setMode(new IntroMode());
                }
                case "HOW TO PLAY" -> {
                    help = true;
                    helpPage = 0;
                }
                default -> {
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
        // Logo.
        float drop = Math.min(1, age / 40f);
        float logoY = -50 + 66 * (1 - (1 - drop) * (1 - drop));
        if (f.titleWidth("EGGMAN'S") > 0) {
            // Sonic 3 & Knuckles' own title-card letters, stacked as an act card stacks its name.
            f.drawBig(c, "EGGMAN'S SKY", g.width / 2f, logoY + 6, 4, 0, 0, 255);
            if (age > 40) {
                f.centre(c, "A GALAXY OF WORLDS REMIXED FROM EVERY ZONE", g.width / 2, (int) logoY + 64, 0xFFFFFFFF);
            }
        } else {
            f.drawBig(c, "EGGMAN'S", g.width / 2f, logoY, 3, 0xFFFFF0A0, 0xFFE08020, 255);
            f.drawBig(c, "SKY", g.width / 2f, logoY + 26, 7, 0xFFFFFFFF, 0xFF40A0FF, 255);
            if (age > 40) {
                f.centre(c, "A GALAXY OF WORLDS REMIXED FROM EVERY ZONE", g.width / 2, (int) logoY + 82, 0xFFC0D8FF);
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
        for (int i = 0; i < options.size(); i++) {
            int y = 150 + i * 14;
            String text = options.get(i);
            if (text.equals("NEW EXPEDITION") && confirmNew && i == choice) {
                text = "OVERWRITE SAVE? CONFIRM AGAIN";
            }
            int w = g.font.width(text) + 16;
            if (i == choice) {
                Ui.focus(c, g.width / 2 - w / 2, y - 3, w, 13, g.ticks);
            }
            f.centre(c, text, g.width / 2, y, i == choice ? 0xFFFFFFFF : 0xFF90A0C8);
        }
    }

    private void drawHelp(Game g, SceneCanvas c) {
        Font f = g.font;
        int x = 30;
        int y = 104 - (h(g) - 112);
        int w = g.width - 60;
        Ui.panel(c, x, y, w, h(g));
        String[] lines = switch (helpPage) {
            case 0 -> new String[] {
                    "ON A PLANET",
                    "ARROWS/WASD FLY THE EGG MOBILE. IT HOVERS OVER THE GROUND.",
                    "SPACE/Z (OR MOUSE) FIRES THE MINING LASER. MIND THE HEAT.",
                    "X TAPS A SCAN PULSE. HOLD X FOR THE ANALYSIS VISOR:",
                    "  CATALOGUE CREATURES, PLANTS AND ROCKS FOR RINGS.",
                    "C BOOSTS. HOLD UP + C TO LAUNCH (NEEDS LAUNCH FUEL).",
                    "KEYS 1-4 RECHARGE LIFE, HAZARD, FUEL AND HULL.",
                    "ENTER OPENS THE MENU: REFINE, CRAFT, RECHARGE, LOG."};
            case 1 -> new String[] {
                    "SURVIVAL AND SENTINELS",
                    "LIFE SUPPORT DRAINS EVERYWHERE; HOT, COLD, TOXIC AND",
                    "IRRADIATED WORLDS DRAIN HAZARD PROTECTION. CAVES SHELTER.",
                    "MINING TOO GREEDILY OR HARMING ANIMALS RAISES YOUR",
                    "WANTED LEVEL: FLICKIES, TAILS, SONIC, KNUCKLES... THEN",
                    "SUPER SONIC. LASER THEM TO KNOCK THEIR RINGS LOOSE,",
                    "OR HIDE UNDERGROUND UNTIL THEY GIVE UP.",
                    "MONITORS, EGG CAPSULES AND STARPOSTS HELP YOU."};
            default -> new String[] {
                    "IN SPACE AND BEYOND",
                    "STEER WITH ARROWS OR MOUSE. SPACE FIRES. HOLD C TO",
                    "BOOST, KEEP HOLDING TO ENGAGE THE PULSE DRIVE.",
                    "DIVE INTO A PLANET TO LAND. FLY INTO THE EGG STATION",
                    "TO TRADE, UPGRADE AND TAKE MISSIONS.",
                    "CRAFT WARP CELLS AND WARP FROM THE GALAXY MAP (MENU).",
                    "ECHIDNA RUINS REVEAL CHAOS EMERALD SHRINES. BRING ALL",
                    "SEVEN TO THE GALACTIC CORE. GLORY TO THE EGGMAN EMPIRE!"};
        };
        f.drawBig(c, lines[0], g.width / 2f, y + 6, 2, 0xFFFFFFFF, Ui.GOLD, 255);
        // The page's lines rewrapped to the panel, so the wider native font still fits.
        java.util.List<String> body = new java.util.ArrayList<>();
        for (int i = 1; i < lines.length; i++) {
            String line = lines[i].strip();
            if (lines[i].startsWith("  ") || body.isEmpty()) {
                body.add(line);
            } else {
                body.set(body.size() - 1, body.get(body.size() - 1) + " " + line);
            }
        }
        int ly = y + 26;
        for (String para : body) {
            for (String line : Ui.wrap(para, (w - 20) / (f.width("MM") - f.width("M")))) {
                f.draw(c, line, x + 10, ly, 0xFFE0E8FF);
                ly += 10;
            }
        }
        f.right(c, (helpPage + 1) + "/3  CONFIRM: NEXT", x + w - 6, y + h(g) - 10, Ui.DIM);
    }

    /** The help panel's height: taller for the native font's wider letters. */
    private static int h(Game g) {
        return g.font.isNative() ? 150 : 112;
    }
}
