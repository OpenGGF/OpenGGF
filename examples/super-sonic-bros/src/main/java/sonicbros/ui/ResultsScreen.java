package sonicbros.ui;

import com.openggf.mods.ModMessages;
import com.openggf.mods.scene.SceneCanvas;
import com.openggf.mods.scene.SceneDraw;
import com.openggf.mods.scene.SceneImage;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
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

    private String title(ModMessages m) {
        List<Fighter> winners = match.winners();
        if (winners.isEmpty()) return m.text("results.no_contest");
        if (match.rules.teams) {
            int team = winners.get(0).team;
            String key = team == 0 ? "red" : team == 1 ? "blue" : "green";
            return m.text("results.team_wins", Map.of("team", key));
        }
        if (winners.size() > 1) return m.text("results.draw");
        return m.text("results.fighter_wins", Map.of("fighter", winners.get(0).def.name));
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
        ModMessages m = g.messages();
        int slide = (int) Math.max(0, 60 - t * 3);
        String heading = title(m);
        g.bigCentered(c, heading, heading.length() > 14 ? 2 : 3, w / 2 + 64 + slide, 10, 0xFFFFFFFF, (heroColor & 0xFFFFFF) | 0xFF000000);
        // The table.
        List<Fighter> order = new ArrayList<>(match.fighters);
        order.sort(Comparator.comparingInt(f -> f.placement));
        int x0 = 136;
        int y0 = 50;
        // A tally like the game's act results: yellow labels, HUD digits.
        int label = 0xFFFFE040;
        // Labels laid out from their measured widths, flush right to the row's end; each column of
        // numbers is right-aligned under its label.
        String[] heads = {
                m.text("results.col.ko"),
                m.text("results.col.fall"),
                m.text("results.col.sd"),
                m.text("results.col.dmg")
        };
        boolean headHost = false;
        for (String hd : heads) if (!g.font.coversSmall(hd)) { headHost = true; break; }
        int[] rights = new int[heads.length];
        int right = x0 + 254;
        int headH = 10;
        for (int i = heads.length - 1; i >= 0; i--) {
            rights[i] = right;
            right -= Math.max(20, BrosMessages.widthBlock(c, g.font, heads[i], headHost)) + 8;
            headH = Math.max(headH, BrosMessages.heightBlock(c, g.font, heads[i], headHost));
        }
        for (int i = 0; i < heads.length; i++) {
            int hw = BrosMessages.widthBlock(c, g.font, heads[i], headHost);
            int hh = BrosMessages.heightBlock(c, g.font, heads[i], headHost);
            int hy = y0 - Math.max(11, hh + 1);
            BrosMessages.drawBlockLine(c, g.font, heads[i], rights[i] - hw, hy, label, headHost);
        }
        for (int i = 0; i < order.size(); i++) {
            Fighter f = order.get(i);
            if (t < 20 + i * 10L) continue;
            int y = y0 + i * 34;
            int col = color(f);
            c.fill(x0, y, 258, 30, 0xC0101828);
            c.fill(x0, y, 3, 30, col);
            String place = BrosMessages.placeLabel(m, f.placement);
            drawPlace(c, g.font, place, x0 + 6, y, x0 + 46,
                    f.placement == 1 ? 0xFFFFF080 : 0xFFE0E0E0,
                    f.placement == 1 ? 0xFFF09010 : 0xFF808090);
            c.draw(g.art.portrait(f.def.id, f.costume, 24), x0 + 48, y + 3);
            int slot = slotOfPort.get(f.port);
            String who = g.slots[slot].kind == Slot.Kind.CPU
                    ? m.text("common.cpu")
                    : m.text("common.player", Map.of("number", slot + 1));
            // Long names keep their first word, as in the match HUD, clear of the KO column.
            String name = f.def.name.length() > 8 && f.def.name.indexOf(' ') > 0 ? f.def.name.substring(0, f.def.name.indexOf(' ')) : f.def.name;
            g.font.draw(c, name, x0 + 76, y + 4, 0xFFFFFFFF);
            g.font.draw(c, who, x0 + 76, y + 16, col);
            tally(c, f.kos, rights[0], y + 7);
            tally(c, f.falls, rights[1], y + 7);
            tally(c, f.selfDestructs, rights[2], y + 7);
            tally(c, (int) Math.round(f.damageDealt), rights[3], y + 7);
        }
        if (t > 60 && (t / 30) % 2 == 0) {
            String cont = BrosMessages.fitWidth(c, g.font, m.text("results.continue"), w - 16);
            g.textCentered(c, cont, w / 2, h - Math.max(13, g.font.lineHeight(c, cont) + 1), 0xFFFFFFFF);
        }
    }

    /** Row height of the results table. */
    static final int ROW_H = 30;

    /** A placing label split around its first run of ASCII digits: "1ST" is "", "1", "ST"; "第1" is "第", "1", "". */
    record Place(String prefix, String number, String suffix) {
        static Place of(String label) {
            int a = 0;
            while (a < label.length() && !digit(label.charAt(a))) a++;
            if (a == label.length()) return new Place(label, "", "");
            int b = a;
            while (b < label.length() && digit(label.charAt(b))) b++;
            return new Place(label.substring(0, a), label.substring(a, b), label.substring(b));
        }

        private static boolean digit(char ch) { return ch >= '0' && ch <= '9'; }
    }

    /**
     * Draws a placing inside its {@value #ROW_H}-pixel row from {@code x}, ending by {@code maxRight}
     * (the portrait's edge), the way a "1st" is written: the number in the large display digits, any prefix or suffix ("ST", "第", "位") in the small font beside it, sitting on
     * the number's baseline. A label without an ASCII number (Arabic and Urdu ordinal words, Bengali
     * digits) is drawn whole in the small font, centred in the row, as is a label whose words would
     * reach {@code maxRight} beside the number.
     */
    static void drawPlace(SceneCanvas c, sonicbros.view.BigFont font, String label, int x, int y, int maxRight,
            int face, int shade) {
        Place p = Place.of(label);
        if (p.number().isEmpty()) {
            font.draw(c, label, x, y + (ROW_H - font.lineHeight(c, label)) / 2 + 1, face);
            return;
        }
        SceneImage digits = font.text(p.number(), 2, face, shade);
        int pre = p.prefix().isEmpty() ? 0 : font.width(c, p.prefix()) + 1;
        int post = p.suffix().isEmpty() ? 0 : font.width(c, p.suffix()) + 1;
        if (x + pre + digits.width() + post > maxRight) {
            // This locale's words leave no room beside the number: write the label whole.
            font.draw(c, label, x, y + (ROW_H - font.lineHeight(c, label)) / 2 + 1, face);
            return;
        }
        // Fit and align on the glyph's solid rows, not the image's padding, outline shadow or the ROM
        // cell's blank rows. The ROM's HUD digits are half the height of the 5x7 fallback's: double them
        // when the row has room.
        int[] rows = solidRows(digits);
        int glyphH = rows[1] - rows[0];
        int scale = glyphH * 2 + 2 <= ROW_H && x + pre + digits.width() * 2 + post <= maxRight ? 2 : 1;
        int top = y + (ROW_H - glyphH * scale) / 2 - rows[0] * scale;
        int smallY = top + rows[1] * scale - SMALL_H;
        if (pre > 0) font.draw(c, p.prefix(), x, smallY, face);
        c.draw(digits, x + pre, top, SceneDraw.plain().withScale(scale));
        if (post > 0) font.draw(c, p.suffix(), x + pre + digits.width() * scale + 1, smallY, face);
    }

    /** Glyph height of the small font, for sitting it on the number's baseline. */
    private static final int SMALL_H = 8;

    /** First and one-past-last rows of {@code img} holding a fully opaque pixel. */
    static int[] solidRows(SceneImage img) {
        int first = -1, last = -1;
        for (int y = 0; y < img.height(); y++) {
            for (int x = 0; x < img.width(); x++) {
                if ((img.pixel(x, y) >>> 24) == 0xFF) {
                    if (first < 0) first = y;
                    last = y;
                    break;
                }
            }
        }
        return first < 0 ? new int[] {0, img.height()} : new int[] {first, last + 1};
    }

    /** A count in the HUD's counter digits, right-aligned to {@code right}. */
    private void tally(SceneCanvas c, int value, int right, int y) {
        SceneImage digits = g.font.text(Integer.toString(value), 2, 0xFFFFFFFF, 0xFFFFFFFF);
        c.draw(digits, right - digits.width(), y);
    }

    @Override public String name() { return "results"; }
}
