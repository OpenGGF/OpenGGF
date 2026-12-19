package sonicbros.ui;

import com.openggf.mods.scene.SceneCanvas;
import com.openggf.mods.scene.SceneDraw;
import com.openggf.mods.scene.SceneImage;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import sonicbros.sim.Fighter;
import sonicbros.sim.Match;
import sonicbros.sim.Pad;
import sonicbros.view.Costumes;
import sonicbros.view.MatchView;
import sonicbros.view.StageBuilder;

/** The winner's pose and everyone's placing, KOs, falls, self-destructs and damage dealt. */
public final class ResultsScreen implements Screen {
    private final Game g;
    private final Match match;
    private final List<Integer> slotOfPort;
    private final StageBuilder.Built stage;
    private long t;
    private List<String> voiceQueue = List.of();
    private int voiceIndex;
    private long nextVoiceTick;

    public ResultsScreen(Game g, Match match, List<Integer> slotOfPort, StageBuilder.Built stage) {
        this.g = g;
        this.match = match;
        this.slotOfPort = List.copyOf(slotOfPort);
        this.stage = stage;
    }

    @Override public void enter() {
        g.forceMusic(Game.MUS_RESULTS);
        List<Fighter> winners = match.winners();
        java.util.ArrayList<String> lines = new java.util.ArrayList<>();
        lines.add("ann-winner-is");
        if (winners.isEmpty()) lines.add("ann-no-contest");
        else if (match.rules.teams) {
            int team = winners.get(0).team;
            lines.add("ann-team-" + (team == 0 ? "red" : team == 1 ? "blue" : "green"));
        } else if (winners.size() == 1) {
            Fighter winner = winners.get(0);
            lines.add("ann-name-" + winner.def.id);
            lines.add("voice-" + winner.def.id + "-win");
        }
        voiceQueue = List.copyOf(lines);
        voiceIndex = 0;
        nextVoiceTick = 1;
    }

    @Override public void update() {
        t++;
        if (voiceIndex < voiceQueue.size() && t >= nextVoiceTick) {
            String id = voiceQueue.get(voiceIndex++);
            g.voice(id);
            nextVoiceTick = t + (id.equals("ann-winner-is") ? 100 : id.startsWith("ann-name-") ? 65 : 85);
        }
        if (t > 60 && (g.controls.anyAccept() || g.controls.anyBack())) {
            g.sfx(Game.SFX_ACCEPT);
            g.go(new SelectScreen(g, null));
        }
    }

    private String title() {
        List<Fighter> winners = match.winners();
        if (winners.isEmpty()) return "NO CONTEST";
        if (match.rules.teams) {
            int team = winners.get(0).team;
            return (team == 0 ? "RED" : team == 1 ? "BLUE" : "GREEN") + " TEAM WINS!";
        }
        if (winners.size() > 1) return "DRAW!";
        return winners.get(0).def.name + " WINS!";
    }

    private int color(Fighter f) {
        if (match.rules.teams) return Costumes.teamColor(f.team);
        int slot = slotOfPort.get(f.port);
        return Costumes.playerColor(slot, g.slots[slot].kind == Slot.Kind.CPU);
    }

    @Override public void draw(SceneCanvas c) {
        int w = g.width();
        int h = g.height();
        c.clear(0);
        MatchView.preview(c, stage, 0, 0, w, h, t);
        c.fill(0, 0, w, h, 0x90000010);
        List<Fighter> winners = match.winners();
        Fighter hero = winners.isEmpty() ? match.fighters.get(0) : winners.get(0);
        int heroColor = color(hero);
        // Spotlight and the winner's victory animation.
        SceneImage glow = g.art.image("soft32");
        c.draw(glow, 66 - 50, 120 - 50, SceneDraw.plain().withScale(100f / glow.width()).withTint((heroColor & 0xFFFFFF) | 0x90000000));
        int index = g.roster.indexOf(hero.def.id);
        g.drawVictory(c, index, hero.costume, 66, 168, 1.8, t);
        int slide = (int) Math.max(0, 60 - t * 3);
        g.bigCentered(c, title(), title().length() > 14 ? 2 : 3, w / 2 + 64 + slide, 10, 0xFFFFFFFF, (heroColor & 0xFFFFFF) | 0xFF000000);
        // The table.
        List<Fighter> order = new ArrayList<>(match.fighters);
        order.sort(Comparator.comparingInt(f -> f.placement));
        int x0 = 136;
        int y0 = 50;
        // A tally like the game's act results: yellow labels, HUD digits.
        int label = 0xFFFFE040;
        // Labels laid out from their measured widths, flush right to the row's end; each column of
        // numbers is right-aligned under its label.
        String[] heads = {"KO", "FALL", "SD", "DMG"};
        int[] rights = new int[heads.length];
        int right = x0 + 254;
        for (int i = heads.length - 1; i >= 0; i--) {
            rights[i] = right;
            right -= g.font.width(heads[i]) + 8;
        }
        for (int i = 0; i < heads.length; i++) g.font.draw(c, heads[i], rights[i] - g.font.width(heads[i]), y0 - 11, label);
        for (int i = 0; i < order.size(); i++) {
            Fighter f = order.get(i);
            if (t < 20 + i * 10L) continue;
            int y = y0 + i * 34;
            int col = color(f);
            c.fill(x0, y, 258, 30, 0xC0101828);
            c.fill(x0, y, 3, 30, col);
            String place = f.placement == 1 ? "1ST" : f.placement == 2 ? "2ND" : f.placement == 3 ? "3RD" : f.placement + "TH";
            SceneImage pl = g.font.text(place, 2, f.placement == 1 ? 0xFFFFF080 : 0xFFE0E0E0, f.placement == 1 ? 0xFFF09010 : 0xFF808090);
            c.draw(pl, x0 + 6, y + 7);
            c.draw(g.art.portrait(f.def.id, f.costume, 24), x0 + 48, y + 3);
            int slot = slotOfPort.get(f.port);
            String who = g.slots[slot].kind == Slot.Kind.CPU ? "CPU" : "P" + (slot + 1);
            // Long names keep their first word, as in the match HUD, clear of the KO column.
            String name = f.def.name.length() > 8 && f.def.name.indexOf(' ') > 0 ? f.def.name.substring(0, f.def.name.indexOf(' ')) : f.def.name;
            g.font.draw(c, name, x0 + 76, y + 4, 0xFFFFFFFF);
            g.font.draw(c, who, x0 + 76, y + 16, col);
            tally(c, f.kos, rights[0], y + 7);
            tally(c, f.falls, rights[1], y + 7);
            tally(c, f.selfDestructs, rights[2], y + 7);
            tally(c, (int) Math.round(f.damageDealt), rights[3], y + 7);
        }
        if (t > 60 && (t / 30) % 2 == 0) g.textCentered(c, "PRESS ATTACK TO CONTINUE", w / 2, h - 13, 0xFFFFFFFF);
    }

    /** A count in the HUD's counter digits, right-aligned to {@code right}. */
    private void tally(SceneCanvas c, int value, int right, int y) {
        SceneImage digits = g.font.text(Integer.toString(value), 2, 0xFFFFFFFF, 0xFFFFFFFF);
        c.draw(digits, right - digits.width(), y);
    }

    @Override public String name() { return "results"; }
}
