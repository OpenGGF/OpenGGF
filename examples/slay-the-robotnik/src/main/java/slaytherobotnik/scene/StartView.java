package slaytherobotnik.scene;

import com.openggf.mods.scene.SceneCanvas;
import com.openggf.mods.scene.SceneDraw;
import com.openggf.mods.scene.SceneSprite;
import java.util.List;
import java.util.Map;
import slaytherobotnik.core.TextKeys;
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

    private static final int PLANE_Y = RunScreen.HUD_HEIGHT + 62;
    private static final int PANEL_Y = PLANE_Y + 30;

    private static boolean oneLine(Shell shell, SceneCanvas c, StartRoom.Option o, int rowW) {
        String label = TitleWords.optionLabel(shell.tr(o.label()));
        String detail = shell.tr(o.detail());
        return TitleWords.labelWidth(shell, c, label) + 6 + shell.font.width(c, detail) + 12 <= rowW;
    }

    private List<String> speech(Shell shell, SceneCanvas c) {
        String text = room.done() ? shell.tr("start.speech.going_in") : shell.tr(room.speech());
        return shell.font.wrap(c, text, shell.width() - 60);
    }

    private int optionHeight(Shell shell, SceneCanvas c, StartRoom.Option o, boolean single) {
        String label = TitleWords.optionLabel(shell.tr(o.label()));
        String detail = shell.tr(o.detail());
        int lh = Math.max(SmallFont.LINE, shell.font.height(c, label));
        int dh = Math.max(SmallFont.LINE, shell.font.height(c, detail));
        return single ? Math.max(13, Math.max(lh, dh) + 4) : Math.max(20, lh + dh + 5);
    }

    private int panelTop(Shell shell, SceneCanvas c, List<String> speechLines) {
        int speechH = shell.font.linesHeight(c, speechLines);
        int optsH = 0;
        if (room.done()) {
            optsH = 18;
        } else {
            int rowW = shell.width() - 52;
            for (StartRoom.Option o : room.options()) {
                optsH += optionHeight(shell, c, o, oneLine(shell, c, o, rowW)) + 1;
            }
        }
        int needed = 6 + speechH + 3 + optsH + 4;
        return Math.max(RunScreen.HUD_HEIGHT + 4, Math.min(PANEL_Y, shell.height() - 4 - needed));
    }

    private void layout(Shell shell, SceneCanvas c) {
        spots.clear();
        int w = shell.width();
        List<String> speechLines = speech(shell, c);
        int top = panelTop(shell, c, speechLines);
        int y = top + 6 + shell.font.linesHeight(c, speechLines) + 3;
        if (room.done()) {
            spots.add("go", w / 2 - 55, y, 110, 18);
            return;
        }
        List<StartRoom.Option> options = room.options();
        int rowW = w - 52;
        for (int i = 0; i < options.size(); i++) {
            boolean single = oneLine(shell, c, options.get(i), rowW);
            int h = optionHeight(shell, c, options.get(i), single);
            spots.add("opt" + i, 26, y, rowW, h);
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
        layout(shell, null);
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

    private boolean holdOpen() {
        return card != null ? !card.showing() : age >= NO_CARD_DELAY;
    }

    @Override
    public void draw(Shell shell, RunScreen screen, SceneCanvas c) {
        int w = shell.width();
        long t = shell.ticks;
        Backdrops.zone(shell, c, shell.run.act().zone(), shell.run.act().zoneAct(), t * 3);
        float bob = (float) Math.sin(t * 0.06) * 3;
        int px = 110 + (int) (Math.sin(t * 0.013) * 30);
        int py = PLANE_Y + Math.round(bob);
        String who = shell.run.state().character().id();
        boolean tailsRun = who.equals("tails");
        SceneSprite plane = tailsRun ? shell.art.emptyTornado() : shell.art.romFrame("tornado", 0);
        if (plane != null) {
            if (tailsRun) {
                int cockpitX = px - plane.originX() + 60;
                int seatY = py - plane.originY() + 46;
                Poses.hero(shell, c, "sonic", Poses.WAIT, t, cockpitX, seatY, SceneDraw.plain());
            }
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
            int actNum = shell.run.state().act();
            String actName = shell.tr(TextKeys.actName(actNum));
            String zone = shell.tr("start.zone_banner", Map.of("zone", shell.tr(TextKeys.actZone(actNum))));
            f.drawOutlined(c, actName, w - 20 - f.width(c, actName, 2), RunScreen.HUD_HEIGHT + 8, Colors.WHITE, 2);
            f.drawOutlined(c, zone, w - 20 - f.width(c, zone, 2),
                    RunScreen.HUD_HEIGHT + 8 + f.height(c, actName, 2) + 4, Colors.GOLD, 2);
        }
        if (!holdOpen()) {
            return;
        }
        layout(shell, c);
        List<String> speech = speech(shell, c);
        int top = panelTop(shell, c, speech);
        Hotspots.Spot last = room.done() ? spots.spot("go") : spots.spot("opt" + (room.options().size() - 1));
        int bottom = last.y() + last.h();
        Gfx.panel(c, 20, top, w - 40, bottom + 4 - top);
        int y = top + 6;
        for (String line : speech) {
            f.drawShadowed(c, line, 30, y, Colors.TEXT);
            y += f.lineHeight(c, line);
        }
        if (!room.done()) {
            int rowW = w - 52;
            for (int i = 0; i < room.options().size(); i++) {
                Hotspots.Spot s = spots.spot("opt" + i);
                StartRoom.Option o = room.options().get(i);
                boolean twoLines = !oneLine(shell, c, o, rowW);
                TitleWords.option(shell, c, shell.tr(o.label()), shell.tr(o.detail()), s.x(), s.y(), s.w(), s.h(),
                        spots.isFocused(s.id()), true, twoLines);
            }
        } else {
            Hotspots.Spot go = spots.spot("go");
            Gfx.button(c, f, shell.tr("start.land"), go.x(), go.y(), go.w(), go.h(), spots.isFocused("go"), true, t);
        }
    }
}
