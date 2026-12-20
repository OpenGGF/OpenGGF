package sonicbros.ui;

import com.openggf.mods.ModMessages;
import com.openggf.mods.scene.SceneCanvas;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import sonicbros.sim.Arena;
import sonicbros.sim.FighterDef;
import sonicbros.sim.FighterDef.Slot;
import sonicbros.sim.Match;
import sonicbros.sim.Pad;
import sonicbros.sim.Rules;
import sonicbros.view.MatchView;
import sonicbros.view.StageBuilder;

/**
 * The move list: every fighter's moves with their inputs, each demonstrated live on Angel
 * Island against a training dummy. Left/right changes fighter, up/down the move.
 */
public final class MovesScreen implements Screen {
    /** One entry: a slot, how to input it, and the pad sequence that performs it facing right. */
    private record Entry(Slot slot, String inputKey, int[] script) { }

    private final Game g;
    private final List<Entry> entries = new ArrayList<>();
    private int fighter;
    private int cursor;
    private int scroll;
    private Match demo;
    private MatchView view;
    private int frame;
    private long t;

    public MovesScreen(Game g, int fighter, int cursor) {
        this.g = g;
        this.fighter = fighter;
        this.cursor = cursor;
        int r = Pad.RIGHT, l = Pad.LEFT, u = Pad.UP, d = Pad.DOWN, a = Pad.ATTACK, b = Pad.SPECIAL, j = Pad.JUMP, s = Pad.SHIELD;
        entries.add(new Entry(Slot.JAB, "moves.input.jab", seq(a)));
        entries.add(new Entry(Slot.FTILT, "moves.input.ftilt", seq(r, r, r, r, r, r, r | a)));
        entries.add(new Entry(Slot.UTILT, "moves.input.utilt", seq(u, u, u, u, u, u, u | a)));
        entries.add(new Entry(Slot.DTILT, "moves.input.dtilt", seq(d, d, d, d, d, d, d | a)));
        entries.add(new Entry(Slot.DASH, "moves.input.dash", seq(r, r, r, r, r, r, r, r, r, r, r, r, r | a)));
        entries.add(new Entry(Slot.FSMASH, "moves.input.fsmash", seq(0, r | a, a, a, a, a, a, a, a, a, a, a, a)));
        entries.add(new Entry(Slot.USMASH, "moves.input.usmash", seq(0, u | a, a, a, a, a, a, a, a, a, a)));
        entries.add(new Entry(Slot.DSMASH, "moves.input.dsmash", seq(0, d | a, a, a, a, a, a, a, a, a)));
        entries.add(new Entry(Slot.NAIR, "moves.input.nair", seq(j, j, j, j, j, j, j, j, j, j, 0, 0, a)));
        entries.add(new Entry(Slot.FAIR, "moves.input.fair", seq(j, j, j, j, j, j, j, j, j, j, 0, 0, r | a)));
        entries.add(new Entry(Slot.BAIR, "moves.input.bair", seq(j, j, j, j, j, j, j, j, j, j, 0, 0, l | a)));
        entries.add(new Entry(Slot.UAIR, "moves.input.uair", seq(j, j, j, j, j, j, j, j, j, j, 0, 0, u | a)));
        entries.add(new Entry(Slot.DAIR, "moves.input.dair", seq(j, j, j, j, j, j, j, j, j, j, 0, 0, d | a)));
        entries.add(new Entry(Slot.NSPEC, "moves.input.nspec", hold(b, 40)));
        entries.add(new Entry(Slot.SSPEC, "moves.input.sspec", prefixed(r | b, b, 40)));
        entries.add(new Entry(Slot.USPEC, "moves.input.uspec", prefixed(u | b, u | j, 60)));
        entries.add(new Entry(Slot.DSPEC, "moves.input.dspec", seq(d | b)));
        entries.add(new Entry(Slot.GRAB, "moves.input.grab", seq(s | a, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, r)));
        // A debug jump may name any row; it opens on the nearest one.
        this.cursor = Math.max(0, Math.min(entries.size() - 1, cursor));
    }

    private static int[] seq(int... bits) { return bits; }

    private static int[] hold(int bits, int frames) {
        int[] out = new int[frames];
        java.util.Arrays.fill(out, bits);
        return out;
    }

    private static int[] prefixed(int first, int then, int frames) {
        int[] out = hold(then, frames);
        out[0] = first;
        // Flap or re-press now and then so flights and charges show off.
        for (int i = 12; i < frames; i += 12) out[i] = 0;
        return out;
    }

    @Override public void enter() {
        g.music(Game.MUS_MENU);
        restart();
    }

    private void restart() {
        StageBuilder.Built stage = g.stage(0);
        Rules rules = new Rules();
        rules.itemFrequency = 0;
        rules.tapJump = false;
        rules.stocks = 99;
        FighterDef me = g.roster.get(fighter);
        FighterDef dummy = g.roster.byId(me.id.equals("knuckles") ? "sonic" : "knuckles");
        demo = new Match(rules, stage == null ? Arena.flat(288, true) : stage.arena(),
                List.of(new Match.Entrant(me, 0, 0, 0), new Match.Entrant(dummy, 1, 1, 0)), 7);
        demo.countdown = 0;
        demo.fighters.get(0).x = 6;
        demo.fighters.get(1).x = 42;
        demo.fighters.get(1).facing = -1;
        if (stage != null) {
            ModMessages m = g.messages();
            view = new MatchView(g.art, g.font, stage, demo, m);
            view.setPlayers(new String[] {m.text("common.player", Map.of("number", 1)), m.text("moves.dummy")},
                    new int[] {0xFFF03838, 0xFF9098A8});
            view.hud = false;
            view.lockCamera(0, -40, 1.5);
        }
        frame = 0;
    }

    @Override public void update() {
        t++;
        int n = entries.size();
        int before = cursor;
        int fBefore = fighter;
        if (g.controls.anyRepeated(Pad.UP)) cursor = (cursor + n - 1) % n;
        if (g.controls.anyRepeated(Pad.DOWN)) cursor = (cursor + 1) % n;
        if (g.controls.anyRepeated(Pad.LEFT)) fighter = (fighter + g.roster.all().size() - 1) % g.roster.all().size();
        if (g.controls.anyRepeated(Pad.RIGHT)) fighter = (fighter + 1) % g.roster.all().size();
        if (cursor != before || fighter != fBefore) { g.sfx(Game.SFX_MOVE); restart(); }
        if (g.controls.anyBack() || g.controls.anyPressed(Pad.START)) { g.sfx(Game.SFX_BACK); g.go(new MainMenu(g)); return; }
        int[] script = entries.get(cursor).script();
        Pad[] pads = new Pad[2];
        int bits = frame >= 20 && frame - 20 < script.length ? script[frame - 20] : 0;
        Pad prev = demo.fighters.get(0).pad;
        pads[0] = prev.then(bits);
        pads[1] = Pad.none();
        demo.step(pads);
        // Keep the dummy fresh so every demo hits a target at 0%.
        var dummy = demo.fighters.get(1);
        if (!dummy.alive() || dummy.state == sonicbros.sim.Fighter.State.RESPAWN) dummy.damage = 0;
        if (view != null) view.update(demo.events, g.width(), g.height(), true);
        for (var e : demo.events) if (e.type() == sonicbros.sim.Event.SOUND && t % 1 == 0) g.sfx(e.a());
        frame++;
        if (frame > 150 + script.length) restart();
    }

    @Override public void draw(SceneCanvas c) {
        int w = g.width();
        int h = g.height();
        ModMessages msg = g.messages();
        if (view != null) view.draw(c, false); else g.menuBackground(c, 0);
        FighterDef def = g.roster.get(fighter);
        int panelW = 154;
        c.fill(0, 0, panelW, h, 0xB0081028);
        // The name in the menu letters: the title card's face is 28 rows tall and ran under the list.
        g.font.drawCentered(c, "< " + def.name.toUpperCase() + " >", panelW / 2, 5, 0xFFFFE040);
        String[] moveNames = new String[entries.size()];
        boolean listHost = false;
        for (int i = 0; i < entries.size(); i++) {
            var mv = def.move(entries.get(i).slot());
            moveNames[i] = BrosMessages.moveName(msg, mv.id, mv.name);
            if (!g.font.coversSmall(moveNames[i])) listHost = true;
        }
        int rowH = Math.max(11, Math.min(18, BrosMessages.heightBlock(c, g.font, moveNames[0], listHost) + 1));
        int listTop = 18;
        int visible = Math.max(1, (h - listTop - 4) / rowH);
        if (cursor < scroll) scroll = cursor;
        if (cursor >= scroll + visible) scroll = cursor - visible + 1;
        int y = listTop;
        for (int i = scroll; i < entries.size() && i < scroll + visible; i++) {
            boolean sel = i == cursor;
            if (sel) c.fill(2, y - 1, panelW - 4, rowH - 1, 0xC03060C0);
            String name = BrosMessages.fitBlockWidth(c, g.font, moveNames[i], panelW - 10, listHost);
            BrosMessages.drawBlockLine(c, g.font, name, 6, y, sel ? 0xFFFFE040 : 0xFFD0D8E8, listHost);
            y += rowH;
        }
        Entry sel = entries.get(cursor);
        var m = def.move(sel.slot());
        String rawInfo = msg.text(sel.inputKey());
        double dmg = m.maxDamage();
        String rawStats;
        if (sel.slot() == Slot.GRAB) {
            rawStats = msg.text("moves.stats.throws", Map.of(
                    "forward", Math.round(def.forwardThrow.damage()),
                    "back", Math.round(def.backThrow.damage()),
                    "up", Math.round(def.upThrow.damage()),
                    "down", Math.round(def.downThrow.damage())));
        } else if (dmg > 0) {
            rawStats = msg.text("moves.stats.damage", Map.of(
                    "damage", Math.round(dmg),
                    "startup", Math.max(0, m.startup() + 1),
                    "length", m.duration));
        } else {
            rawStats = msg.text("moves.stats.no_damage", Map.of(
                    "startup", Math.max(0, m.startup() + 1),
                    "length", m.duration));
        }
        boolean boxHost = !g.font.coversSmall(rawInfo) || !g.font.coversSmall(rawStats);
        String info = BrosMessages.fitBlockWidth(c, g.font, rawInfo, w - panelW - 12, boxHost);
        String stats = BrosMessages.fitBlockWidth(c, g.font, rawStats, w - panelW - 12, boxHost);
        int infoH = BrosMessages.heightBlock(c, g.font, info, boxHost);
        int statsH = BrosMessages.heightBlock(c, g.font, stats, boxHost);
        int boxH = Math.max(26, infoH + statsH + 6);
        c.fill(panelW, h - boxH, w - panelW, boxH, 0xB0081028);
        BrosMessages.drawBlockLine(c, g.font, info, panelW + 6, h - boxH + 3, 0xFFFFFFFF, boxHost);
        BrosMessages.drawBlockLine(c, g.font, stats, panelW + 6, h - statsH - 2, 0xFFA0C0FF, boxHost);
        // The fighter's description, wrapped across the top inside the screen's edge using BreakIterator,
        // on a plate like the move info's so the demo fighters and their name tags never show through it.
        String blurb = BrosMessages.fighterBlurb(msg, def.id);
        boolean blurbHost = !g.font.coversSmall(blurb);
        var blurbLines = BrosMessages.wrapLines(c, g.font, blurb, w - panelW - 12, msg.languageTag(), blurbHost);
        int blurbH = 0;
        for (String line : blurbLines) blurbH += Math.max(10, BrosMessages.heightBlock(c, g.font, line, blurbHost));
        c.fill(panelW, 0, w - panelW, 6 + blurbH, 0xB0081028);
        int ty = 5;
        for (String line : blurbLines) {
            BrosMessages.drawBlockLine(c, g.font, line, panelW + 6, ty, 0xFFFFFFFF, blurbHost);
            ty += Math.max(10, BrosMessages.heightBlock(c, g.font, line, blurbHost));
        }
    }

    @Override public String name() { return "moves"; }
}
