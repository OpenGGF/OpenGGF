package slaytherobotnik.scene;

import com.openggf.mods.scene.SceneCanvas;
import com.openggf.mods.scene.SceneDraw;
import com.openggf.mods.scene.SceneSprite;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import slaytherobotnik.core.Card;
import slaytherobotnik.core.RestOption;
import slaytherobotnik.run.RestRoom;
import slaytherobotnik.ui.Colors;
import slaytherobotnik.ui.Ease;
import slaytherobotnik.ui.Gfx;
import slaytherobotnik.ui.Hotspots;
import slaytherobotnik.ui.SmallFont;

/**
 * A Starpost: rest, tune up a card, or use a relic's option. Resting crouches the hero for a
 * breather while the healing rises off them; a tuned-up card appears beside the post and flashes
 * into its upgrade as the post's ball spins.
 */
final class RestView implements RunScreen.RoomView {
    private final RestRoom room;
    private final Hotspots spots = new Hotspots();
    /** Ticks left of the Starpost ball's orbit. */
    private int spin;
    /** The row the stage's floor sits on: the hero and the Starpost stand above the options. */
    private static final int GROUND = 130;
    /** The options' top row, and their height where the text needs no more. */
    private static final int BOX_Y = 136;
    private static final int BOX_H = 58;
    /**
     * Obj_StarPost (sonic3k.asm loc_2D12E): the touched post's ball orbits for $20 frames, its
     * angle stepping -$10 a frame from -$40, 12 pixels ($C00 * sine >> 16) around a point $14
     * above the post; then the post flashes frames 0 and 4 every 4 frames (Ani_Starpost_Spinning).
     */
    private static final int ORBIT_FRAMES = 0x20;
    /** Mod timing for the tuned-up card: rising in, then the flash into its upgrade. */
    private static final int CARD_RISE = 14;
    private static final int CARD_FLASH = 30;
    /** Frames since resting (the healing popup and sparkles), or -1. */
    private int restAge = -1;
    private int healed;
    /** The card the smith option upgraded, once its pick is made, and frames since. */
    private Card smithed;
    private int smithAge;
    private int boxH = BOX_H;
    /** Cards already upgraded before the smith pick, to tell which one it upgraded. */
    private final Set<Card> upgradedBefore = Collections.newSetFromMap(new IdentityHashMap<>());

    RestView(RestRoom room) {
        this.room = room;
    }

    /** Whether the smith option is waiting for its card to be picked. */
    private boolean picking() {
        return "smith".equals(room.chosen()) && smithed == null;
    }

    private void layout(Shell shell) {
        spots.clear();
        int w = shell.width();
        if (picking()) {
            return;
        }
        if (room.chosen() != null || room.options().stream().noneMatch(RestOption::enabled)) {
            spots.add("go", w / 2 - 58, 196, 116, 18);
            return;
        }
        List<RestOption> options = room.options();
        int bw = boxWidth(shell);
        int total = options.size() * bw + (options.size() - 1) * 8;
        for (int i = 0; i < options.size(); i++) {
            spots.add("o" + i, (w - total) / 2 + i * (bw + 8), BOX_Y, bw, boxH, options.get(i).enabled());
        }
    }

    private int boxWidth(Shell shell) {
        int n = room.options().size();
        return Math.min(120, (shell.width() - 20 - (n - 1) * 8) / Math.max(1, n));
    }

    /** Room for the longest option's label and detail: taller letters need more than the usual box. */
    private int boxHeight(Shell shell, SceneCanvas c) {
        SmallFont f = shell.font;
        int need = BOX_H;
        for (RestOption o : room.options()) {
            need = Math.max(need, detailTop(f, c, TitleWords.optionLabel(shell.tr(o.label())))
                    + f.linesHeight(c, f.wrap(c, shell.tr(o.detail()), boxWidth(shell) - 8)) + 4);
        }
        return Math.min(need, shell.height() - 4 - BOX_Y);
    }

    /** How far below the top of its box an option's detail starts. */
    private static int detailTop(SmallFont f, SceneCanvas c, String label) {
        return 4 + Math.max(11, f.height(c, label) + 2);
    }

    @Override
    public void update(Shell shell, RunScreen screen) {
        if (spin > 0) {
            spin--;
        }
        if (restAge >= 0) {
            restAge++;
        }
        if (smithed != null) {
            smithAge++;
        } else if ("smith".equals(room.chosen()) && shell.run.deckChoice() == null) {
            // The pick is made: the card it upgraded appears, and only now does the post spin.
            for (Card card : shell.run.state().deck()) {
                if (card.upgraded() && !upgradedBefore.contains(card)) {
                    smithed = card;
                    smithAge = 0;
                    spin = ORBIT_FRAMES;
                    shell.sfx(Sounds.SFX_STARPOST);
                    break;
                }
            }
        }
        layout(shell);
        String picked = spots.update(shell.in);
        if (picked == null) {
            return;
        }
        if (picked.equals("go")) {
            shell.sfx(Sounds.SFX_SPRING);
            room.proceed();
            return;
        }
        RestOption option = room.options().get(Integer.parseInt(picked.substring(1)));
        int hpBefore = shell.run.state().hp();
        upgradedBefore.clear();
        for (Card card : shell.run.state().deck()) {
            if (card.upgraded()) {
                upgradedBefore.add(card);
            }
        }
        if (room.choose(option.id()) && !option.id().equals("smith")) {
            spin = ORBIT_FRAMES;
            shell.sfx(Sounds.SFX_STARPOST);
            healed = shell.run.state().hp() - hpBefore;
            restAge = 0;
        }
    }

    /** The ROM's Starpost standing at {@code x} on {@code ground}: idle, its ball orbiting, then flashing. */
    private void drawStarpost(Shell shell, SceneCanvas c, int x, int ground) {
        SceneSprite idle = shell.art.romFrame("starpost", 0);
        if (idle == null) {
            var icon = shell.art.icon("node_rest");
            c.draw(icon, x - icon.width() * 1.5f, ground - icon.height() * 3, SceneDraw.plain().withScale(3));
            return;
        }
        // Every frame shares the object's origin; the idle post's bottom stands on the ground.
        float originY = ground - (idle.height() - idle.originY());
        int frame = spin > 0 ? 1 : room.chosen() != null && !picking() && (shell.ticks / 4) % 2 == 1 ? 4 : 0;
        c.draw(shell.art.romFrame("starpost", frame), x, originY, SceneDraw.plain());
        if (spin > 0) {
            int angle = (-0x10 * (ORBIT_FRAMES - spin) - 0x40) & 0xFF;
            double radians = angle * Math.PI * 2 / 256;
            c.draw(shell.art.romFrame("starpost", 2), Math.round(x + Math.cos(radians) * 12),
                    Math.round(originY - 0x14 + Math.sin(radians) * 12), SceneDraw.plain());
        }
    }

    /** The healing rising off the resting hero, with sparkles about them. */
    private void drawRest(Shell shell, SceneCanvas c, int heroX, int feet) {
        if (restAge < 0 || restAge >= 80) {
            return;
        }
        if (restAge < 60) {
            EventArt.sparkles(shell, c, heroX, feet - 18, 16 + restAge / 6, shell.ticks);
        }
        if (healed > 0) {
            String text = shell.tr("rest.healed_popup", Map.of("amount", healed));
            float alpha = restAge < 60 ? 1f : 1f - (restAge - 60) / 20f;
            shell.font.drawOutlined(c, text, heroX - shell.font.width(c, text, 2) / 2,
                    Math.round(feet - 44 - restAge * 0.4f), Colors.alpha(Colors.TEXT_GOOD, alpha), 2);
        }
    }

    /** The tuned-up card beside the post: rising in, then flashing into its upgrade. */
    private void drawSmithed(Shell shell, RunScreen screen, SceneCanvas c, int cx, int feet) {
        if (smithed == null) {
            return;
        }
        int x = cx - CardRenderer.SMALL_W / 2;
        int top = feet - CardRenderer.SMALL_H - 6;
        if (smithAge < CARD_RISE) {
            top += Math.round((1f - Ease.outCubic(smithAge / (float) CARD_RISE)) * 30);
        }
        boolean upgraded = smithAge >= CARD_FLASH + 4;
        screen.cards.drawSmall(c, upgraded ? smithed : new Card(smithed.def(), false), null, x, top, true, false);
        if (smithAge >= CARD_FLASH && smithAge < CARD_FLASH + 10) {
            float k = 1f - Math.abs(smithAge - CARD_FLASH - 4) / 6f;
            c.fill(x, top, CardRenderer.SMALL_W, CardRenderer.SMALL_H, Colors.alpha(Colors.WHITE, Math.max(0f, k)));
        }
        if (upgraded) {
            EventArt.sparkles(shell, c, cx, top + CardRenderer.SMALL_H / 2, 30, shell.ticks);
        }
    }

    @Override
    public void draw(Shell shell, RunScreen screen, SceneCanvas c) {
        int w = shell.width();
        LevelStages.Placement stage = LevelStages.draw(shell, c, GROUND);
        c.fill(0, 0, w, shell.height(), 0x30000020);
        SmallFont f = shell.font;
        String heading = shell.tr("rest.title");
        f.drawOutlined(c, heading, (w - f.width(c, heading, 2)) / 2, 36, Colors.GOLD, 2);
        drawStarpost(shell, c, w / 2 + 16, LevelStages.feet(stage, w / 2 + 16, GROUND));
        int heroX = w / 2 - 40;
        int heroFeet = LevelStages.feet(stage, heroX, GROUND);
        Poses.hero(shell, c, shell.run.state().character().id(),
                room.chosen() != null && room.chosen().equals("rest") ? Poses.DUCK : Poses.WAIT, shell.ticks,
                heroX, heroFeet, SceneDraw.plain());
        drawRest(shell, c, heroX, heroFeet);
        drawSmithed(shell, screen, c, w / 2 + 70, LevelStages.feet(stage, w / 2 + 16, GROUND));
        boxH = boxHeight(shell, c);
        layout(shell);
        if (room.chosen() == null && spots.spot("go") == null) {
            for (int i = 0; i < room.options().size(); i++) {
                RestOption o = room.options().get(i);
                Hotspots.Spot s = spots.spot("o" + i);
                boolean focus = spots.isFocused(s.id());
                Gfx.button(c, f, "", s.x(), s.y(), s.w(), s.h(), focus, o.enabled(), shell.ticks);
                String label = f.ellipsis(c, TitleWords.optionLabel(shell.tr(o.label())), s.w() - 8);
                TitleWords.label(shell, c, label, s.x() + (s.w() - TitleWords.labelWidth(shell, c, label)) / 2,
                        s.y() + 4,
                        !o.enabled() ? slaytherobotnik.ui.Lettering.Tone.GREY
                                : focus ? slaytherobotnik.ui.Lettering.Tone.YELLOW : slaytherobotnik.ui.Lettering.Tone.WHITE,
                        o.enabled() ? Colors.GOLD : Colors.TEXT_DIM);
                int ly = s.y() + detailTop(f, c, label);
                c.clip(s.x() + 3, ly, s.w() - 6, Math.max(0, s.y() + s.h() - 3 - ly));
                f.drawParagraphCentered(c, f.wrap(c, shell.tr(o.detail()), s.w() - 8), s.x() + s.w() / 2, ly,
                        o.enabled() ? Colors.TEXT : Colors.TEXT_DIM);
                c.unclip();
            }
        } else if (!picking()) {
            if (room.chosen() != null) {
                String done = shell.tr(switch (room.chosen()) {
                    case "rest" -> "rest.done.rest";
                    case "smith" -> "rest.done.smith";
                    default -> "rest.done.other";
                });
                f.drawCentered(c, done, w / 2, 150, Colors.TEXT);
            }
            Hotspots.Spot go = spots.spot("go");
            Gfx.button(c, f, shell.tr("ui.proceed"), go.x(), go.y(), go.w(), go.h(), spots.isFocused("go"), true,
                    shell.ticks);
        }
    }
}
