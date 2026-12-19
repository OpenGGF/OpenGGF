package slaytherobotnik.scene;

import com.openggf.mods.scene.SceneCanvas;
import com.openggf.mods.scene.SceneDraw;
import com.openggf.mods.scene.SceneSprite;
import java.util.List;
import slaytherobotnik.run.StartRoom;
import slaytherobotnik.ui.Colors;
import slaytherobotnik.ui.Gfx;
import slaytherobotnik.ui.Hotspots;
import slaytherobotnik.ui.SmallFont;

/**
 * The Tornado flight over the act's zone, with the cargo-hold bonuses. The act opens with the
 * zone's title card from the ROM; the cargo hold opens once it has gone.
 */
final class StartView implements RunScreen.RoomView {
    /** Frames before the cargo hold opens when the zone has no title card. */
    private static final int NO_CARD_DELAY = 30;
    private final StartRoom room;
    private final Hotspots spots = new Hotspots();
    private int age;
    private TitleCard card;
    private boolean cardChecked;

    StartView(StartRoom room) {
        this.room = room;
    }

    @Override
    public boolean showsHud() {
        return true;
    }

    /** The Tornado's height: low enough that the rider stands clear of the HUD. */
    private static final int PLANE_Y = RunScreen.HUD_HEIGHT + 62;
    /** The cargo hold panel's top, under the plane. */
    private static final int PANEL_Y = PLANE_Y + 30;
    private static final int ROW_H = 20;
    private static final int ROW_H_ONE = 13;

    /** Whether an option's label and detail share one row. */
    private static boolean oneLine(Shell shell, StartRoom.Option o, int rowW) {
        return TitleWords.labelWidth(shell, TitleWords.optionLabel(o.label())) + 6 + shell.font.width(o.detail()) + 12 <= rowW;
    }

    private List<String> speech(Shell shell) {
        return shell.font.wrap(room.done() ? "\"Hold on tight - we're going in!\"" : room.speech(), shell.width() - 80);
    }

    private void layout(Shell shell) {
        spots.clear();
        int w = shell.width();
        int y = PANEL_Y + 6 + speech(shell).size() * SmallFont.LINE + 3;
        if (room.done()) {
            spots.add("go", w / 2 - 50, y, 100, 16);
            return;
        }
        List<StartRoom.Option> options = room.options();
        for (int i = 0; i < options.size(); i++) {
            int h = oneLine(shell, options.get(i), w - 72) ? ROW_H_ONE : ROW_H;
            spots.add("opt" + i, 36, y, w - 72, h);
            y += h + 1;
        }
    }

    @Override
    public void update(Shell shell, RunScreen screen) {
        age++;
        if (!cardChecked) {
            cardChecked = true;
            var frames = shell.art.titleCard(shell.run.act().zone(), shell.run.act().zoneAct());
            card = frames == null ? null : new TitleCard(frames);
        }
        if (card != null) {
            card.update();
            if (card.showing()) {
                if (shell.in.accept || shell.in.mouse.leftPressed()) {
                    card.hurry();
                }
                return;
            }
        }
        if (!holdOpen()) {
            return;
        }
        layout(shell);
        String before = spots.focused();
        String picked = spots.update(shell.in);
        if (before != null && !before.equals(spots.focused())) {
            shell.sfx(Sounds.SFX_CURSOR);
        }
        if (picked == null) {
            return;
        }
        if (picked.equals("go")) {
            shell.sfx(Sounds.SFX_SPRING);
            room.proceed();
            return;
        }
        room.choose(Integer.parseInt(picked.substring(3)));
        shell.sfx(Sounds.SFX_SUPER_EMERALD);
    }

    /** Whether the cargo hold (or the landing button) is up. */
    private boolean holdOpen() {
        return card != null ? !card.showing() : age >= NO_CARD_DELAY;
    }

    @Override
    public void draw(Shell shell, RunScreen screen, SceneCanvas c) {
        int w = shell.width();
        long t = shell.ticks;
        Backdrops.zone(shell, c, shell.run.act().zone(), shell.run.act().zoneAct(), t * 3);
        // The Tornado crossing the sky, with the hero standing on the wing.
        float bob = (float) Math.sin(t * 0.06) * 3;
        int px = 110 + (int) (Math.sin(t * 0.013) * 30);
        int py = PLANE_Y + Math.round(bob);
        String who = shell.run.state().character().id();
        // The plane art has Tails at the controls. In a Tails run Sonic takes them and Tails
        // rides the wing; otherwise the chosen hero rides the wing.
        boolean tailsRun = who.equals("tails");
        SceneSprite plane = tailsRun ? shell.art.emptyTornado() : shell.art.romFrame("tornado", 0);
        if (plane != null) {
            if (tailsRun) {
                // Sonic sits where Tails' head is in the ROM art; the fuselage hides him below
                // the cockpit rim because he is drawn first.
                int cockpitX = px - plane.originX() + 60;
                int seatY = py - plane.originY() + 46;
                Poses.hero(shell, c, "sonic", Poses.WAIT, t, cockpitX, seatY, SceneDraw.plain());
            }
            // In the AIZ intro the rider stands at (plane +$22, plane -$2C).
            Poses.hero(shell, c, who, Poses.WAIT, t, px + 0x22, py - 0x2C + 24, SceneDraw.plain());
            c.draw(plane, px, py, SceneDraw.plain());
            int[] propeller = {1, 2, 3, 4, 3, 2};
            c.draw(shell.art.romFrame("tornado", propeller[(int) (t % propeller.length)]), px + 0x38, py + 4,
                    SceneDraw.plain());
            c.draw(shell.art.romFrame("tornado", t % 2 == 0 ? 5 : 6), px + 0x18, py + 0x18, SceneDraw.plain());
        } else {
            c.fill(px - 30, py - 4, 60, 8, 0xFFDA2424);
            Poses.hero(shell, c, who, Poses.WAIT, t, px - 4, py, SceneDraw.plain());
        }
        SmallFont f = shell.font;
        if (card != null) {
            card.draw(c, w);
        } else {
            String zone = shell.run.act().zoneName().toUpperCase() + " ZONE";
            f.drawOutlined(c, shell.run.act().name().toUpperCase(), w - 20 - f.width(shell.run.act().name()) * 2,
                    RunScreen.HUD_HEIGHT + 8, Colors.WHITE, 2);
            f.drawOutlined(c, zone, w - 20 - f.width(zone) * 2, RunScreen.HUD_HEIGHT + 22, Colors.GOLD, 2);
        }
        if (!holdOpen()) {
            return;
        }
        layout(shell);
        List<String> speech = speech(shell);
        Hotspots.Spot last = room.done() ? spots.spot("go") : spots.spot("opt" + (room.options().size() - 1));
        int bottom = last.y() + last.h();
        Gfx.panel(c, 30, PANEL_Y, w - 60, bottom + 4 - PANEL_Y);
        int y = PANEL_Y + 6;
        for (String line : speech) {
            f.drawShadowed(c, line, 40, y, Colors.TEXT);
            y += SmallFont.LINE;
        }
        if (!room.done()) {
            for (int i = 0; i < room.options().size(); i++) {
                Hotspots.Spot s = spots.spot("opt" + i);
                StartRoom.Option o = room.options().get(i);
                TitleWords.option(shell, c, o.label(), o.detail(), s.x(), s.y(), s.w(), s.h(),
                        spots.isFocused(s.id()), true, s.h() == ROW_H);
            }
        } else {
            Hotspots.Spot go = spots.spot("go");
            Gfx.button(c, f, "LAND!", go.x(), go.y(), go.w(), go.h(), spots.isFocused("go"), true, t);
        }
    }
}
