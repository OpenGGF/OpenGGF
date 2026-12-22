package sonicbros.ui;

import com.openggf.mods.ModMessages;
import com.openggf.mods.scene.SceneCanvas;
import java.util.Locale;
import java.util.Map;
import sonicbros.sim.Item;
import sonicbros.sim.Pad;
import sonicbros.sim.Rules;

/**
 * Match rules: the mode (stock, time or stamina) and its limit, how often monitors drop and which
 * ones can, teams, friendly fire, tap-jump, the damage ratio and stage hazards, plus whether fighters speak
 * ({@link Settings#fighterVoices}) and whether the announcer does ({@link Settings#announcerVoice}).
 * Saved between sessions.
 */
public final class RulesScreen implements Screen {
    private int visibleRows = 9;
    private final Game g;
    private int cursor;
    private int scroll;
    private long t;

    public RulesScreen(Game g) {
        this.g = g;
    }

    private int rows() { return ANNOUNCER + 2; }

    /** The stage hazards row, after the monitor list. */
    private static final int HAZARDS = 7 + Item.KINDS;
    /** The fighter voices row, after the hazards row. */
    private static final int VOICES = HAZARDS + 1;
    /** The announcer voice row, after the fighter voices row and before BACK. */
    private static final int ANNOUNCER = VOICES + 1;

    @Override public void update() {
        t++;
        int rows = rows();
        if (g.controls.anyRepeated(Pad.UP)) { cursor = (cursor + rows - 1) % rows; g.sfx(Game.SFX_MOVE); }
        if (g.controls.anyRepeated(Pad.DOWN)) { cursor = (cursor + 1) % rows; g.sfx(Game.SFX_MOVE); }
        int dx = 0;
        if (g.controls.anyRepeated(Pad.LEFT)) dx = -1;
        if (g.controls.anyRepeated(Pad.RIGHT)) dx = 1;
        boolean accept = g.controls.anyAccept();
        if (cursor == rows - 1) {
            if (accept) { leave(); return; }
        } else if (dx != 0 || accept) {
            change(cursor, dx == 0 ? 1 : dx);
            g.sfx(Game.SFX_MOVE);
        }
        if (g.controls.anyBack()) leave();
        if (cursor < scroll) scroll = cursor;
        if (cursor >= scroll + visibleRows) scroll = cursor - visibleRows + 1;
    }

    private void leave() {
        g.saveRules();
        g.saveSettings();
        g.sfx(Game.SFX_BACK);
        g.go(new MainMenu(g));
    }

    private void change(int row, int d) {
        Rules r = g.rules;
        if (row == HAZARDS) {
            r.stageHazards = !r.stageHazards;
            return;
        }
        if (row == VOICES) {
            g.settings.fighterVoices = !g.settings.fighterVoices;
            return;
        }
        if (row == ANNOUNCER) {
            g.settings.announcerVoice = !g.settings.announcerVoice;
            return;
        }
        switch (row) {
            case 0 -> r.mode = Rules.Mode.values()[Math.floorMod(r.mode.ordinal() + d, 3)];
            case 1 -> {
                switch (r.mode) {
                    case STOCK -> r.stocks = Math.max(1, Math.min(9, r.stocks + d));
                    case TIME -> r.minutes = Math.max(1, Math.min(10, r.minutes + d));
                    case STAMINA -> r.stamina = Math.max(50, Math.min(300, r.stamina + d * 25));
                }
            }
            case 2 -> r.itemFrequency = Math.floorMod(r.itemFrequency + d, 4);
            case 3 -> r.teams = !r.teams;
            case 4 -> r.friendlyFire = !r.friendlyFire;
            case 5 -> r.tapJump = !r.tapJump;
            case 6 -> r.damageRatio = Math.max(0.5, Math.min(2.0, Math.round((r.damageRatio + d * 0.1) * 10) / 10.0));
            default -> {
                int k = row - 7;
                if (k >= 0 && k < Item.KINDS) r.itemMask ^= 1 << k;
            }
        }
    }

    private String label(ModMessages m, int row) {
        return switch (row) {
            case 0 -> m.text("rules.row.mode");
            case 1 -> switch (g.rules.mode) {
                case STOCK -> m.text("rules.row.stocks");
                case TIME -> m.text("rules.row.time_limit");
                default -> m.text("rules.row.stamina");
            };
            case 2 -> m.text("rules.row.monitors");
            case 3 -> m.text("rules.row.team_battle");
            case 4 -> m.text("rules.row.friendly_fire");
            case 5 -> m.text("rules.row.up_to_jump");
            case 6 -> m.text("rules.row.damage_ratio");
            default -> row == HAZARDS ? m.text("rules.row.stage_hazards")
                    : row == VOICES ? m.text("rules.row.fighter_voices")
                    : row == ANNOUNCER ? m.text("rules.row.announcer_voice")
                    : row - 7 < Item.KINDS ? "  " + BrosMessages.itemName(m, row - 7)
                    : m.text("common.back");
        };
    }

    private String value(ModMessages m, int row) {
        Rules r = g.rules;
        return switch (row) {
            case 0 -> BrosMessages.modeName(m, r.mode);
            case 1 -> switch (r.mode) {
                case STOCK -> Integer.toString(r.stocks);
                case TIME -> m.text("rules.value.minutes", Map.of("count", r.minutes));
                default -> m.text("rules.value.stamina_hp", Map.of("hp", r.stamina));
            };
            case 2 -> BrosMessages.itemFrequency(m, r.itemFrequency);
            case 3 -> m.text(r.teams ? "common.on" : "common.off");
            case 4 -> m.text(r.friendlyFire ? "common.on" : "common.off");
            case 5 -> m.text(r.tapJump ? "common.on" : "common.off");
            case 6 -> m.text("rules.value.damage_ratio", Map.of("ratio", String.format(Locale.ROOT, "%.1f", r.damageRatio)));
            default -> row == HAZARDS ? m.text(r.stageHazards ? "common.on" : "common.off")
                    : row == VOICES ? m.text(g.settings.fighterVoices ? "common.on" : "common.off")
                    : row == ANNOUNCER ? m.text(g.settings.announcerVoice ? "common.on" : "common.off")
                    : row - 7 < Item.KINDS ? m.text((r.itemMask & (1 << (row - 7))) != 0 ? "common.on" : "common.off")
                    : "";
        };
    }

    private String help(ModMessages m, int row) {
        return switch (row) {
            case 0 -> switch (g.rules.mode) {
                case STOCK -> m.text("rules.help.mode.stock");
                case TIME -> m.text("rules.help.mode.time");
                default -> m.text("rules.help.mode.stamina");
            };
            case 2 -> m.text("rules.help.monitors");
            case 3 -> m.text("rules.help.team_battle");
            case 4 -> m.text("rules.help.friendly_fire");
            case 5 -> m.text("rules.help.up_to_jump");
            case 6 -> m.text("rules.help.damage_ratio");
            default -> row == HAZARDS ? m.text("rules.help.stage_hazards")
                    : row == VOICES ? m.text("rules.help.fighter_voices")
                    : row == ANNOUNCER ? m.text("rules.help.announcer_voice")
                    : row >= 7 && row - 7 < Item.KINDS ? BrosMessages.itemHelp(m, row - 7)
                    : "";
        };
    }

    @Override public void draw(SceneCanvas c) {
        int w = g.width();
        ModMessages m = g.messages();
        g.menuBackground(c, 0);
        g.bigCentered(c, m.text("rules.heading"), 3, w / 2, 8, 0xFFFFFFFF, 0xFF80B0FF);
        int rows = rows();
        boolean listHost = false;
        for (int r = 0; r < rows; r++) {
            if (!g.font.coversSmall(label(m, r)) || !g.font.coversSmall(value(m, r))) { listHost = true; break; }
        }
        String rawFoot = m.text("rules.footer");
        String rawHelp = help(m, cursor);
        if (!g.font.coversSmall(rawFoot) || !g.font.coversSmall(rawHelp)) listHost = true;
        String foot = BrosMessages.fitBlockWidth(c, g.font, rawFoot, w - 12, listHost);
        int footH = BrosMessages.heightBlock(c, g.font, foot, listHost);
        int footY = g.height() - Math.max(11, footH + 1);
        String hText = BrosMessages.fitBlockWidth(c, g.font, rawHelp, w - 12, listHost);
        int helpH = hText.isEmpty() ? 10 : BrosMessages.heightBlock(c, g.font, hText, listHost);
        int helpY = footY - Math.max(13, helpH + 2);
        int sampleH = BrosMessages.heightBlock(c, g.font, label(m, 0), listHost);
        int rowH = Math.max(15, Math.min(20, sampleH + 2));
        int step = rowH + 2;
        visibleRows = Math.max(5, Math.min(9, (helpY - 46) / step));
        if (cursor < scroll) scroll = cursor;
        if (cursor >= scroll + visibleRows) scroll = cursor - visibleRows + 1;
        int px = w / 2 - 156;
        int pw = 312;
        for (int i = 0; i < visibleRows && scroll + i < rows; i++) {
            int row = scroll + i;
            boolean sel = row == cursor;
            int y = 38 + i * step;
            g.panel(c, px, y, pw, rowH, sel ? 0xFFFFE040 : 0xFF304068);
            if (sel) c.fill(px + 1, y + 1, pw - 2, rowH - 2, 0x403060C0);
            String lbl = label(m, row);
            String v = value(m, row);
            String shown = v.isEmpty() ? "" : (sel ? m.text("rules.value.selected", Map.of("value", v)) : v);
            int vw = shown.isEmpty() ? 0 : BrosMessages.widthBlock(c, g.font, shown, listHost);
            int lblMax = pw - 20 - vw;
            int ty = y + Math.max(1, (rowH - BrosMessages.heightBlock(c, g.font, lbl, listHost)) / 2);
            BrosMessages.drawBlockLine(c, g.font, BrosMessages.fitBlockWidth(c, g.font, lbl, lblMax, listHost),
                    px + 8, ty, sel ? 0xFFFFFFFF : 0xFFB0B8D0, listHost);
            if (!shown.isEmpty()) {
                int vty = y + Math.max(1, (rowH - BrosMessages.heightBlock(c, g.font, shown, listHost)) / 2);
                BrosMessages.drawBlockLine(c, g.font, shown, px + pw - 8 - vw, vty, sel ? 0xFFFFE040 : 0xFFE0E0E0, listHost);
            }
        }
        if (scroll > 0) g.textCentered(c, "^", w / 2, 30, 0xFFFFFFFF);
        if (scroll + visibleRows < rows) g.textCentered(c, "v", w / 2, 38 + visibleRows * step, 0xFFFFFFFF);
        if (!hText.isEmpty()) BrosMessages.drawBlockCentered(c, g.font, hText, w / 2, helpY, 0xFFFFF0A0, listHost);
        BrosMessages.drawBlockCentered(c, g.font, foot, w / 2, footY, 0xA0FFFFFF, listHost);
    }

    @Override public String name() { return "rules"; }
}
