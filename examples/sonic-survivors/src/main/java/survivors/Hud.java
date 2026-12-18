package survivors;

import com.openggf.level.objects.ObjectServices;
import com.openggf.game.CharacterKey;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import java.util.Locale;

/**
 * Everything the {@link Stage} draws: world-space weapon visuals (orbit rings, projectiles,
 * shockwaves, bolts, damage numbers, off-screen badnik markers) and the screen HUD and menus
 * (camp shop, level-up cards, zone clear and route choice, game over, victory).
 */
final class Hud {
    private Hud() { }

    // =========================================================================================
    // World space
    // =========================================================================================

    static void drawWorld(ObjectServices s, Stage stage) {
        var run = s.gameService(RunState.class);
        var player = s.camera().getFocusedSprite();
        var rings = s.ringManager();
        boolean menu = stage.menuShowing();
        if (run != null && run.active && player != null && !player.getDead() && rings != null && !menu) {
            int n = stage.orbitRings(), distance = stage.orbitDistance();
            for (int i = 0; i < n; i++) {
                double a = (stage.orbitAngle / 1024.0 + i / (double) n) * Math.PI * 2;
                rings.drawRingAt(player.getCentreX() + (int) (Math.cos(a) * distance),
                        player.getCentreY() + (int) (Math.sin(a) * distance), stage.frameTick + i * 3);
            }
        }
        var render = s.renderManager();
        // ROM-art effects (stars, Flickies) present over the controller's own menu panels, like
        // the ROM rings; while a menu shows (play is paused) they hide. Code-drawn effects stay.
        var sparkle = render == null || menu ? null : render.getRenderer("super_sonic_stars");
        var animal = render == null || menu ? null : render.getRenderer("animal");
        for (int i = 0; i < stage.pKind.length; i++) {
            int kind = stage.pKind[i];
            if (kind == 0) continue;
            int x = stage.pX[i] >> 8, y = stage.pY[i] >> 8;
            switch (kind) {
                case Stage.P_SPARK -> {
                    if (sparkle != null) sparkle.drawFrameIndex(1 + (stage.frameTick / 3 + i) % 3, x, y, false, false);
                    else if (!menu) Draw.rectWorld(s, x - 2, y - 2, 4, 4, Draw.WHITE, 1f);
                }
                case Stage.P_HOMING -> {
                    if (rings != null && !menu) rings.drawRingAt(x, y, stage.frameTick * 2 + i);
                }
                case Stage.P_FLICKY -> {
                    if (animal != null) animal.drawFrameIndex(3 + (stage.frameTick / 4) % 2, x, y, stage.pVX[i] > 0, false);
                    else if (!menu) Draw.rectWorld(s, x - 3, y - 3, 6, 6, Draw.BLUE, 1f);
                }
                case Stage.P_LANCE -> drawLance(s, x, y, stage.pVY[i] < 0, stage.frameTick);
                default -> drawBoom(s, x, y, stage.pVX[i] < 0, stage.frameTick);
            }
        }
        for (int i = 0; i < Stage.MAX_E; i++) {
            int kind = stage.eKind[i];
            if (kind == 0) continue;
            int age = stage.eAge[i];
            switch (kind) {
                case Stage.E_NUMBER -> { } // Damage numbers retired: health bars and the boss gauge carry damage.
                case Stage.E_SHOCK, Stage.E_POUND -> {
                    // The blast's coloured ring and its white inner edge.
                    int radius = stage.eA[i] * Math.min(age + 2, 10) / 10;
                    float alpha = Math.max(0f, 1f - age / 16f);
                    Draw.circleWorld(s, stage.eX[i], stage.eY[i], radius, 3, stage.eB[i], alpha);
                    Draw.circleWorld(s, stage.eX[i], stage.eY[i], Math.max(1, radius - 6), 1, Draw.WHITE, alpha * 0.7f);
                }
                case Stage.E_BOLT -> {
                    // A coloured bolt with a white core on a second path.
                    float alpha = Math.max(0f, 1f - age / 10f);
                    Draw.boltWorld(s, stage.eX[i], stage.eY[i], stage.eA[i], stage.eC[i], stage.eD[i] + age / 3,
                            stage.eB[i], alpha);
                    Draw.boltWorld(s, stage.eX[i], stage.eY[i], stage.eA[i], stage.eC[i], stage.eD[i] + 7,
                            Draw.WHITE, alpha * 0.6f);
                }
                case Stage.E_LATTICE -> {
                    // Thunder Lattice: a doubled bolt in its colour with a bright core, held longer.
                    float alpha = Math.max(0f, 1f - age / 14f);
                    int x0 = stage.eX[i], y0 = stage.eY[i], x1 = stage.eA[i], y1 = stage.eC[i], seed = stage.eD[i] + age / 2;
                    Draw.boltWorld(s, x0, y0, x1, y1, seed, stage.eB[i], alpha);
                    Draw.boltWorld(s, x0 + 1, y0 + 1, x1 + 1, y1 + 1, seed, stage.eB[i], alpha);
                    Draw.boltWorld(s, x0, y0 - 1, x1, y1 - 1, seed + 5, Draw.WHITE, alpha * 0.8f);
                }
                case Stage.E_WARN -> {
                    // A falling hazard's landing spot: a blinking chevron that tightens as it nears.
                    if ((age / 4) % 2 == 0 || age > 30) {
                        int w = 14 - age / 5, x = stage.eX[i], y = stage.eY[i];
                        Draw.rectWorld(s, x - w - 1, y - 1, w * 2 + 2, 5, Draw.NAVY, 0.8f);
                        Draw.rectWorld(s, x - w, y, w * 2, 3, Draw.RED, 1f);
                        // A downward chevron over the spot.
                        for (int k = 0; k < 4; k++) Draw.rectWorld(s, x - 4 + k, y - 12 + k, 9 - 2 * k, 1, Draw.RED, 1f);
                    }
                }
                default -> {
                    if (sparkle != null) sparkle.drawFrameIndex(Math.min(4, age / 3), stage.eX[i], stage.eY[i], false, false);
                }
            }
        }
        if (stage.phase == Stage.FIGHT || stage.phase == Stage.BOSS) drawMarkers(s);
    }

    /** A sonic boom: three nested arcs that shimmer. */
    private static void drawBoom(ObjectServices s, int x, int y, boolean left, int tick) {
        int dir = left ? -1 : 1;
        for (int arc = 0; arc < 3; arc++) {
            int r = 6 + arc * 4;
            int colour = arc == 0 ? Draw.WHITE : (tick / 2 + arc) % 2 == 0 ? Draw.CYAN : 0x80C0FF;
            for (int dy = -r; dy <= r; dy++) {
                int dx = (int) Math.sqrt(r * r - dy * dy);
                Draw.rectWorld(s, x + dir * dx - (left ? 2 : 0), y + dy, 2, 1, colour, 0.85f);
            }
        }
    }

    /** Cross Lance's vertical lance: the sonic boom's arcs turned upright. */
    private static void drawLance(ObjectServices s, int x, int y, boolean up, int tick) {
        int dir = up ? -1 : 1;
        for (int arc = 0; arc < 3; arc++) {
            int r = 6 + arc * 4;
            int colour = arc == 0 ? Draw.WHITE : (tick / 2 + arc) % 2 == 0 ? Draw.GOLD : Draw.ORANGE;
            for (int dx = -r; dx <= r; dx++) {
                int dy = (int) Math.sqrt(r * r - dx * dx);
                Draw.rectWorld(s, x + dx, y + dir * dy - (up ? 2 : 0), 1, 2, colour, 0.85f);
            }
        }
    }

    /** Red chevrons at the screen edge for badniks approaching from off-screen. */
    private static void drawMarkers(ObjectServices s) {
        var camera = s.camera();
        int left = camera.getX(), right = left + camera.getWidth(), top = camera.getY();
        int drawn = 0;
        for (var object : s.objectManager().getActiveObjects()) {
            if (!(object instanceof Enemy enemy) || !enemy.alive() || drawn >= 12) continue;
            int x = enemy.getX(), y = enemy.getY();
            if (x >= left && x <= right) continue;
            int sy = Math.max(top + 24, Math.min(top + camera.getHeight() - 12, y));
            int dir = x < left ? -1 : 1;
            int edge = x < left ? left + 3 : right - 4;
            int colour = enemy.elite() ? Draw.GOLD : Draw.RED;
            for (int k = 0; k < 4; k++) Draw.rectWorld(s, edge - dir * k, sy - 3 + k, 1, 7 - 2 * k, colour, 0.85f);
            drawn++;
        }
    }

    // =========================================================================================
    // Screen space
    //
    // Sonic 2's own presentation language: the stock HUD's yellow labels and counter digits at
    // the stock HUD position, title-card letters on title-card bands for headings and callouts,
    // and the level-select font (white, the selected row yellow) on flat dark menu fills. Every
    // glyph and colour comes from the ROM and the level's live palette (see Text).
    // =========================================================================================

    static void draw(ObjectServices s, Stage stage) {
        var run = s.gameService(RunState.class);
        if (run == null) return;
        int width = s.camera().getWidth();
        if (stage.hitFlash > 0) Draw.rect(s, 0, 0, width, 224, Draw.RED, stage.hitFlash / 90f);
        switch (stage.phase) {
            case Stage.CAMP -> { drawCamp(s, stage); drawCallout(s, stage); return; }
            case Stage.DEAD -> { drawGameOver(s, stage, false); return; }
            case Stage.VICTORY -> { drawGameOver(s, stage, true); return; }
            default -> { }
        }
        boolean menu = stage.overlay != Stage.OVERLAY_NONE || stage.phase == Stage.CLEAR;
        if (!menu) drawStatus(s, stage, run);
        if (stage.phase == Stage.INTRO && stage.overlay == Stage.OVERLAY_NONE) drawIntro(s, stage);
        else if (!menu) drawCallout(s, stage);
        if (stage.overlay == Stage.OVERLAY_LEVEL_UP) drawLevelUp(s, stage, run);
        if (stage.overlay == Stage.OVERLAY_CHEST) drawChest(s, stage, run);
        if (stage.phase == Stage.CLEAR) drawClear(s, stage, run);
    }

    private static String clock(int frames) {
        int seconds = Math.max(0, (frames + 59) / 60);
        return seconds / 60 + (seconds % 60 < 10 ? ":0" : ":") + seconds % 60;
    }

    /**
     * The HUD keeps clear of the screen's right 24 pixels: at the arena's right wall the engine
     * fills the space beyond the level edge with static, drawn over world-space objects.
     */
    static final int RIGHT_MARGIN = 26;

    // ---- Shared Sonic 2 menu furniture ----

    /** Sonic's palette blue (title-card band), red (title-card strip) and black. */
    private static int blue(ObjectServices s) { return Text.colour(s, 2); }
    private static int red(ObjectServices s) { return Text.colour(s, 12); }
    private static int black(ObjectServices s) { return Text.colour(s, 1) | 0xFF000000; }

    /** A flat dark fill behind menu text, like the 2P results and level select backdrops. */
    private static void panel(ObjectServices s, int x, int y, int w, int h, float alpha) {
        Text.fill(s, x, y, w, h, Text.alpha(black(s), 0.88f * alpha));
    }

    /**
     * A title-card heading: the card's blue band with its red edge strip and a yellow rule,
     * and the title-card letters centred on it. Returns the y below the band.
     */
    private static int heading(ObjectServices s, String title, int x, int y, int w, float alpha, boolean warning) {
        Text.fill(s, x, y, w, 22, Text.alpha(warning ? red(s) : blue(s), alpha));
        Text.fill(s, x, y, 6, 22, Text.alpha(warning ? Text.hudYellow(s) : red(s), alpha));
        Text.fill(s, x, y + 22, w, 2, Text.alpha(Text.hudYellow(s), alpha));
        Text.card(s, title, x + (w - Text.cardWidth(s, title)) / 2 + 3, y + 3, alpha);
        return y + 24;
    }

    /** A menu row: label left, detail right; the selected row turns yellow on a blue bar. */
    private static void row(ObjectServices s, int left, int right, int y, String label, String detail,
                            boolean selected, int labelRole, int detailRole) {
        if (selected) Text.fill(s, left - 4, y - 2, right - left + 8, 12, Text.alpha(blue(s), 0.9f));
        Text.menu(s, label, left, y, selected ? Text.YELLOW : labelRole, 1f);
        if (!detail.isEmpty()) Text.menuRight(s, detail, right, y, selected ? Text.WHITE : detailRole, 1f);
    }

    private static void footer(ObjectServices s, String hint, int y) {
        int w = Text.menuWidth(hint) + 16;
        panel(s, (s.camera().getWidth() - w) / 2, y - 3, w, 13, 1f);
        Text.menuCentred(s, hint, y, Text.GREY, 1f);
    }

    // ---- Status HUD ----

    private static void drawStatus(ObjectServices s, Stage stage, RunState run) {
        int width = s.camera().getWidth();
        int x = Text.hudX(s);
        var player = s.camera().getFocusedSprite();
        int rings = player == null ? 0 : player.getRingCount();
        boolean flash = (stage.frameTick / 8) % 2 == 0;
        boolean boss = stage.phase == Stage.BOSS || stage.phase == Stage.CLEAR_WAIT;
        // TIME, as the stock HUD draws it: the survival clock counts down (unlimited counts up).
        if (!boss) {
            String time = stage.endless() ? clock(stage.fightFrames / 60 * 60)
                    : clock(stage.phase == Stage.INTRO ? stage.survivalSeconds() * 60 : stage.stageFrames);
            boolean hurry = stage.phase == Stage.FIGHT && !stage.endless() && stage.stageFrames < 10 * 60;
            Text.hudLabel(s, "TIME", x, 8, hurry && flash);
            Text.hudNumber(s, time, x + 72, 8, 1f);
        }
        // RINGS: health and experience. The label flashes red, as at zero rings in Sonic 2,
        // whenever the next hit would take every ring held.
        int ringsY = boss ? 8 : 24;
        boolean danger = rings <= run.toll(rings);
        Text.hudLabel(s, "RINGS", x, ringsY, danger && flash);
        Text.hudNumber(s, Integer.toString(rings), x + 80, ringsY, 1f);
        // Level and experience; Fever charge under it.
        int y = ringsY + 19;
        Text.menu(s, "LV" + (run.level + 1), x, y, Text.YELLOW, 1f);
        meter(s, x + 48, y + 2, 40, run.xp / (double) RunState.xpToNext(run.level), Text.colour(s, 5));
        if (!run.rule(Rules.NO_FEVER)) {
            y += 10;
            boolean active = stage.feverFrames > 0;
            double charge = active ? stage.feverFrames / (double) Stage.FEVER_DURATION
                    : stage.feverCooldown > 0 ? 1 - stage.feverCooldown / (double) Stage.FEVER_RECOVERY
                    : stage.feverCharge / (double) run.feverCharge();
            Text.menu(s, "FEVER", x, y, active ? (flash ? Text.WHITE : Text.YELLOW) : stage.feverCooldown > 0 ? Text.GREY : Text.WHITE, 1f);
            meter(s, x + 48, y + 2, 40, charge, active ? Text.hudYellow(s) : stage.feverCooldown > 0 ? Text.colour(s, 8) : Text.colour(s, 5));
        }
        // Revives sit where Sonic 2 keeps the lives counter.
        if (run.revives > 0) {
            Text.menu(s, "REVIVE", x, 208, Text.YELLOW, 1f);
            Text.menu(s, "*" + run.revives, x + 52, 208, Text.WHITE, 1f);
        }
        int right = width - RIGHT_MARGIN;
        if (boss) {
            // The champion's health, top centre.
            Boss champion = stage.boss();
            double fraction = champion == null ? 0 : champion.hp() / (double) Math.max(1, champion.maxHp());
            String name = stage.finale ? "EGGMAN" : Stages.bossName(stage.arena().stage());
            Text.menuCentred(s, name, 8, Text.WHITE, 1f);
            meter(s, width / 2 - 64, 19, 128, fraction, red(s));
        } else if (stage.endless()) {
            Text.menuCentred(s, "UNLIMITED", 8, Text.GREY, 1f);
        }
        // Kills, top right; the bounce combo under it while a chain is live.
        Text.menuRight(s, Integer.toString(run.kills), right, 8, Text.WHITE, 1f);
        Text.menuRight(s, "KO ", right - Text.menuWidth(Integer.toString(run.kills)), 8, Text.YELLOW, 1f);
        if (run.combo >= 2) {
            Text.hudNumber(s, Integer.toString(run.combo), right, 20, 1f);
            Text.menuRight(s, "COMBO ", right - 8 * Integer.toString(run.combo).length(), 26, Text.YELLOW, 1f);
        }
        // A maxed weapon with its partner buff waits for a chest: one steady line, bottom right.
        if (run.readyEvolutions() > 0) Text.menuRight(s, "EVOLUTION READY", right, 208, Text.YELLOW, 1f);
    }

    /** A thin gauge: black frame, dark track, coloured fill. */
    private static void meter(ObjectServices s, int x, int y, int w, double fraction, int argb) {
        Text.fill(s, x - 1, y - 1, w + 2, 6, black(s));
        Text.fill(s, x, y, w, 4, Text.alpha(Text.colour(s, 9), 1f));
        Text.fill(s, x, y, (int) Math.round(w * Math.clamp(fraction, 0, 1)), 4, argb | 0xFF000000);
    }

    // ---- Callouts: one fixed slot, short-lived ----

    static final int CALLOUT_Y = 44;

    /**
     * The one callout slot: a title-card band that wipes in under the HUD line, holds briefly and
     * wipes out. A warning uses the card's red; everything else its blue. A callout with no
     * headline is a single line of menu text on a dark strip.
     */
    private static void drawCallout(ObjectServices s, Stage stage) {
        if (stage.bannerFrames <= 0 || stage.banner.isEmpty() && stage.bannerDetail.isEmpty()) return;
        int width = s.camera().getWidth();
        int shown = stage.bannerTotal - stage.bannerFrames, left = stage.bannerFrames;
        // Wipes in over six frames like a title-card band, then cuts away.
        float open = Math.min(1f, (shown + 1) / 6f);
        boolean warning = stage.bannerColour == Draw.RED || stage.bannerColour == Draw.ORANGE;
        if (left <= 0) return;
        if (stage.banner.isEmpty()) {
            int w = Text.menuWidth(stage.bannerDetail) + 16;
            int bw = Math.round(w * open);
            panel(s, (width - bw) / 2, CALLOUT_Y + 4, bw, 14, 1f);
            if (open >= 1f) Text.menuCentred(s, stage.bannerDetail, CALLOUT_Y + 7, warning ? Text.RED : Text.WHITE, 1f);
            return;
        }
        int w = Math.max(Text.cardWidth(s, stage.banner), Text.menuWidth(stage.bannerDetail)) + 28;
        int bw = Math.round(w * open), x = (width - bw) / 2;
        Text.fill(s, x, CALLOUT_Y, bw, 22, warning ? red(s) : blue(s));
        Text.fill(s, x, CALLOUT_Y, Math.min(bw, 6), 22, warning ? Text.hudYellow(s) : red(s));
        Text.fill(s, x, CALLOUT_Y + 22, bw, 2, Text.hudYellow(s));
        if (open < 1f) return;
        Text.cardCentred(s, stage.banner, CALLOUT_Y + 3, 1f);
        if (!stage.bannerDetail.isEmpty()) {
            int dw = Text.menuWidth(stage.bannerDetail) + 12;
            panel(s, (width - dw) / 2, CALLOUT_Y + 24, dw, 12, 1f);
            Text.menuCentred(s, stage.bannerDetail, CALLOUT_Y + 26, Text.WHITE, 1f);
        }
    }

    static String abbreviation(int id) {
        return switch (id) {
            case Upgrades.SHOCKWAVE -> "SHK";
            case Upgrades.SPARKS -> "SPK";
            case Upgrades.CHAIN_ZAP -> "ZAP";
            case Upgrades.HOMING_RINGS -> "HRG";
            case Upgrades.ORBIT_RINGS -> "ORB";
            case Upgrades.SONIC_BOOM -> "BOOM";
            case Upgrades.FLICKIES -> "FLK";
            case Upgrades.HOMING_DASH -> "DASH";
            case Upgrades.AIR_JUMP -> "AIRJ";
            case Upgrades.GROUND_POUND -> "POUND";
            case Upgrades.POWER -> "POW";
            case Upgrades.MAGNET -> "MAG";
            case Upgrades.ARMOR -> "ARM";
            case Upgrades.HASTE -> "HST";
            case Upgrades.GREED -> "GRD";
            case Upgrades.SPRING_HEELS -> "HEEL";
            case Upgrades.COMBO_KEEPER -> "KEEP";
            case Upgrades.TWIN_LANCE -> "LNC";
            case Upgrades.METEOR -> "MET";
            case Upgrades.PULSE -> "PLS";
            case Upgrades.REACH -> "AMP";
            case Upgrades.RECOVERY -> "WND";
            case Upgrades.SCHOLAR -> "STDY";
            default -> "BAR";
        };
    }

    /** The arena's goal, on a title-card band after the stock title card has gone. */
    private static void drawIntro(ObjectServices s, Stage stage) {
        int frames = stage.phaseFrames;
        float alpha = Math.min(1f, Math.min(frames / 10f, (Stage.INTRO_FRAMES - frames) / 15f));
        if (alpha <= 0f) return;
        var arena = stage.arena();
        int width = s.camera().getWidth();
        String goal = arena.stage() == Stages.DEZ ? "DEFEAT SILVER SONIC"
                : stage.endless() ? "SURVIVE" : "SURVIVE " + clock(stage.survivalSeconds() * 60);
        int w = Text.cardWidth(s, goal) + 40;
        heading(s, goal, (width - w) / 2, 84, w, alpha, false);
        String hint = stage.endless() ? "BACK BANKS YOUR RINGS AND LEAVES" : "BOUNCE ON BADNIKS";
        int hw = Text.menuWidth(hint) + 16;
        panel(s, (width - hw) / 2, 110, hw, 13, alpha);
        Text.menuCentred(s, hint, 113, Text.WHITE, alpha);
    }

    // ---- Level up ----
    private static void drawLevelUp(ObjectServices s, Stage stage, RunState run) {
        int width = s.camera().getWidth();
        // Each card: a name line, one effect line, then a clear gap.
        int cardH = 22, cardGap = 6;
        int rows = stage.levelUpRows();
        boolean reroll = rows > stage.cardCount;
        int panelW = 320;
        int panelH = 30 + stage.cardCount * (cardH + cardGap) + (reroll ? 16 : 0) + 14;
        int left = (width - panelW) / 2, top = Math.max(2, (206 - panelH) / 2);
        panel(s, left, top, panelW, panelH, 1f);
        heading(s, "LEVEL UP", left, top, panelW, 1f, false);
        if (run.pendingLevels > 1) Text.menuRight(s, (run.pendingLevels - 1) + " MORE", left + panelW - 6, top + 7, Text.YELLOW, 1f);
        int textL = left + 12, textR = left + panelW - 12;
        var art = s.gameService(MenuArt.class);
        for (int i = 0; i < stage.cardCount; i++) {
            int y = top + 30 + i * (cardH + cardGap);
            boolean selected = stage.menuIndex == i;
            int card = stage.cards[i];
            if (selected) Text.fill(s, left + 4, y - 4, panelW - 8, cardH, Text.alpha(blue(s), 0.9f));
            int nameRole = selected ? Text.YELLOW : Text.WHITE;
            String name, level = "", effect;
            if (card == Stage.CARD_OVERDRIVE) {
                name = "OVERDRIVE";
                level = run.overdrive > 0 ? run.overdrive + " TAKEN" : "";
                effect = "BUILD MAXED. A LITTLE MORE DAMAGE";
            } else if (card < 0) {
                name = "RING BONUS";
                effect = "BUILD MAXED. " + stage.maxedRingBonus() + " RINGS NOW";
            } else {
                int next = run.level(card) + 1;
                MenuArt.CardText text = art.cards[card][next];
                name = Upgrades.name(card);
                level = text.level();
                effect = text.effect();
            }
            Text.menu(s, name, textL, y, nameRole, 1f);
            if (!level.isEmpty()) Text.menuRight(s, level, textR, y, level.equals("NEW") ? Text.YELLOW : Text.WHITE, 1f);
            Text.menu(s, effect, textL, y + 10, selected ? Text.WHITE : Text.GREY, 1f);
        }
        int y = top + 30 + stage.cardCount * (cardH + cardGap);
        if (reroll) {
            boolean selected = stage.menuIndex == stage.cardCount;
            if (selected) Text.fill(s, left + 4, y - 3, panelW - 8, 12, Text.alpha(blue(s), 0.9f));
            Text.menuCentred(s, "REROLL  " + run.rerolls + " LEFT", y - 1, selected ? Text.YELLOW : Text.GREY, 1f);
            y += 16;
        }
        // One quiet line: the chosen card's evolution partner when the run can still pair it, else the build slots.
        String info = "WEAPONS " + run.occupiedSlots(true) + " OF " + Upgrades.SLOT_LIMIT
                + "   BUFFS " + run.occupiedSlots(false) + " OF " + Upgrades.SLOT_LIMIT;
        int infoRole = Text.GREY;
        if (stage.menuIndex < stage.cardCount && stage.cards[stage.menuIndex] >= 0) {
            int card = stage.cards[stage.menuIndex];
            String hint = art.evolutionHints[card];
            if (hint != null && run.inPool(Upgrades.evoCounterpart(card))) {
                info = hint.replace("EVO + ", "EVOLVES WITH ");
                infoRole = Text.YELLOW;
            }
        }
        Text.menuCentred(s, info, y, infoRole, 1f);
        footer(s, "UP DOWN CHOOSE   START CONFIRM", 214);
    }

    // ---- Treasure chest ----

    /** A colour that cycles through the rainbow, for evolutions. */
    static int rainbow(int tick) {
        return switch ((tick / 3) % 8) {
            case 0 -> Draw.RED;
            case 1 -> Draw.ORANGE;
            case 2 -> Draw.YELLOW;
            case 3 -> Draw.GREEN;
            case 4 -> Draw.CYAN;
            case 5 -> Draw.BLUE;
            case 6 -> Draw.PURPLE;
            default -> Draw.PINK;
        };
    }

    /** A small deterministic hash in [0, 1), so the ring fountain needs no state. */
    private static double hash(int k, int salt) {
        int h = k * 0x2C1B3C6D + salt * 0x297A2D39;
        h ^= h >>> 15;
        h *= 0x85EBCA6B;
        h ^= h >>> 13;
        return (h & 0xFFFF) / 65536.0;
    }

    /**
     * The chest opening: the screen dims, a question-mark monitor (ROM art) drops in, and on the
     * burst a fountain of ROM rings spills out while each prize spins through the catalogue
     * before landing. Everything derives from the chest's frame count, so it pauses, skips and
     * rewinds with no extra state.
     */
    private static void drawChest(ObjectServices s, Stage stage, RunState run) {
        int width = s.camera().getWidth();
        int t = stage.chestFrames();
        boolean evolution = stage.chestEvolution();
        int cx = width / 2, rest = 98;
        boolean open = t >= Stage.CHEST_BURST;
        // The chest: drop with a bounce, then a growing shake until the lid bursts.
        int y = rest, x = cx;
        if (t < Stage.CHEST_DROP) {
            double f = t / (double) Stage.CHEST_DROP;
            y = (int) (-40 + (rest + 40) * f * f);
        } else if (t < Stage.CHEST_DROP + 8) {
            y = rest - (int) (Math.sin((t - Stage.CHEST_DROP) / 8.0 * Math.PI) * 8);
        } else if (!open) {
            double amount = (t - Stage.CHEST_DROP) / 10.0;
            x += (int) (Math.sin(t * 2.3) * amount);
            y -= (int) Math.abs(Math.cos(t * 1.7) * amount * 0.5);
        }
        drawBigChest(s, x, y, open, t, chestIcon(stage));
        // A fountain of rings (the ROM ring art) out of the open lid.
        var rings = s.ringManager();
        if (open && rings != null) {
            for (int k = 0; k < 32; k++) {
                int dt = t - Stage.CHEST_BURST - (k % 8) * 3;
                if (dt < 0) continue;
                double side = k % 2 == 0 ? 1 : -1;
                double vx = side * (0.8 + hash(k, 1) * 3.6), vy = -(2.6 + hash(k, 2) * 2.8);
                int rx = cx + (int) (vx * dt), ry = rest - 38 + (int) (vy * dt + 0.09 * dt * dt);
                if (ry > 240) continue;
                rings.drawRingAt(s.camera().getX() + rx, s.camera().getY() + ry, t * 2 + k);
            }
        }
        // A brief white flash at the burst.
        if (open && t < Stage.CHEST_BURST + 8) {
            Text.fill(s, 0, 0, width, 224, Text.alpha(Text.colour(s, 6), 1f - (t - Stage.CHEST_BURST) / 8f));
        }
        if (!open) return;
        int panelW = CHEST_PANEL_W, left = (width - panelW) / 2;
        heading(s, evolution ? "EVOLUTION" : "TREASURE", left, 8, panelW, 1f, false);
        // Prizes, each spinning through the catalogue before it lands. An evolution's name fills its
        // row, so its effect takes a second line rather than overprinting the name.
        int top = rest + 12, rowH = 11;
        int shown = 0;
        for (int i = 0; i < stage.chestCount; i++) if (t >= Stage.CHEST_FIRST_PRIZE + i * Stage.CHEST_PRIZE_GAP) shown = i + 1;
        int panelH = 6;
        for (int i = 0; i < shown; i++) panelH += stage.chestItems[i] >= 100 ? 2 * rowH : rowH;
        if (shown > 0) panel(s, left, top, panelW, panelH, 1f);
        int rowY = top + 4;
        for (int i = 0; i < shown; i++) {
            int start = Stage.CHEST_FIRST_PRIZE + i * Stage.CHEST_PRIZE_GAP;
            int item = stage.chestItems[i];
            if (t < start + Stage.CHEST_SPIN) {
                int name = Math.floorMod(t * 7 + i * 13, Upgrades.COUNT);
                Text.menu(s, Upgrades.name(name), left + 10, rowY, Text.GREY, 1f);
                rowY += item >= 100 ? 2 * rowH : rowH;
                continue;
            }
            if (item >= 100) {
                int evo = item - 100;
                Text.menu(s, Upgrades.evoName(evo), left + 10, rowY, Text.YELLOW, 1f);
                Text.menu(s, Upgrades.evoEffect(evo), left + 18, rowY + rowH, Text.WHITE, 1f);
                rowY += 2 * rowH;
                continue;
            }
            String name, detail;
            if (item >= 0) {
                name = Upgrades.name(item) + " LV " + stage.chestLevels[i];
                detail = stage.chestLevels[i] == 1 ? "NEW " + Upgrades.kindName(item) : Upgrades.kindName(item);
            } else {
                name = "RING HOARD";
                detail = "" + stage.chestRings / Math.max(1, ringPrizes(stage)) + " RINGS";
            }
            Text.menu(s, name, left + 10, rowY, Text.WHITE, 1f);
            Text.menuRight(s, detail, left + panelW - 10, rowY, Text.GREY, 1f);
            rowY += rowH;
        }
        if (t >= stage.chestRevealEnd()) footer(s, "START CONTINUE", 212);
    }

    /** The chest prize panel's width; prize rows keep 10 pixels of margin each side. */
    static final int CHEST_PANEL_W = 300;

    /**
     * The chest: a Sonic 2 item monitor from the ROM, held at double size. Closed, it flickers
     * between the static and question-mark screens; open, it shows the icon of its best prize, the
     * way Obj2E lifts the contents out of a broken monitor. At double size the broken case alone
     * (frame $B) reads as debris, so the prize's own monitor frame stands in for it.
     */
    private static void drawBigChest(ObjectServices s, int cx, int bottom, boolean open, int t, int icon) {
        var render = s.renderManager();
        var monitor = render == null ? null : render.getRenderer(com.openggf.level.objects.ObjectArtKeys.MONITOR);
        if (monitor == null || !monitor.isReady()) return;
        // Map_obj26 (mappings/sprite/obj26.asm): frame 1 the static screen, 10 the question mark.
        int frame = open ? icon : (t / 4) % 8 == 0 ? 1 : 10;
        int lift = open ? Math.min(12, (t - Stage.CHEST_BURST) / 2) : 0;
        monitor.drawFrameIndexScaled(frame, s.camera().getX() + cx, s.camera().getY() + bottom - 16 - Math.max(0, lift),
                false, false, 2f);
    }

    /** The monitor icon for a chest's best prize: invincibility for an evolution, shoes for an upgrade. */
    static int chestIcon(Stage stage) {
        int icon = Pickup.MON_RINGS;
        for (int i = 0; i < stage.chestCount; i++) {
            if (stage.chestItems[i] >= 100) return Pickup.MON_STARS;
            if (stage.chestItems[i] >= 0) icon = Pickup.MON_SHOES;
        }
        return icon;
    }

    private static int ringPrizes(Stage stage) {
        int count = 0;
        for (int i = 0; i < stage.chestCount; i++) if (stage.chestItems[i] < 0) count++;
        return count;
    }

    // ---- Camp ----
    private static void drawCamp(ObjectServices s, Stage stage) {
        if (stage.campPage == Stage.PAGE_RULES) { drawRules(s, stage); return; }
        if (stage.campPage == Stage.PAGE_RECORDS) { drawRecords(s, stage); return; }
        if (stage.campPage == Stage.PAGE_SHOP) { drawShop(s, stage); return; }
        var profile = s.gameService(Profile.class);
        int width = s.camera().getWidth();
        int panelW = 320, left = (width - panelW) / 2, top = 8;
        panel(s, left, top, panelW, 208, 1f);
        int y = heading(s, "SONIC SURVIVORS", left, top, panelW, 1f, false) + 6;
        int textL = left + 14, textR = left + panelW - 14;
        // The ring bank, in the HUD's own lettering.
        Text.hudLabel(s, "RINGS", textL, y, false);
        Text.hudNumber(s, Integer.toString(profile.bank), textL + 40 + 8 * Math.max(3, Integer.toString(profile.bank).length()), y, 1f);
        Text.menuRight(s, "CAMP  " + Stages.name(stage.arena().stage()), textR, y + 4, Text.GREY, 1f);
        y += 22;
        boolean tails = s.camera().getFocusedSprite() instanceof AbstractPlayableSprite player
                && player.characterKey().equals(CharacterKey.TAILS);
        for (int r = 0; r < Stage.CAMP_ROWS; r++) {
            boolean selected = stage.menuIndex == r;
            String label, detail = "";
            int labelRole = Text.WHITE, detailRole = Text.GREY;
            switch (r) {
                case Stage.CAMP_START -> {
                    label = "START RUN";
                    detail = tails ? "HOVER  WIDE MAGNET" : "QUICK FEVER  BIG COMBOS";
                }
                case Stage.CAMP_SHOP -> {
                    label = "RING SHOP";
                    int affordable = 0;
                    for (int item = 0; item < Profile.SHOP_COUNT; item++) if (profile.canBuy(item)) affordable++;
                    detail = affordable > 0 ? affordable + " AFFORDABLE" : "SAVE UP RINGS";
                }
                case Stage.CAMP_MODE -> {
                    label = "MODE  " + (stage.arena().stage() == Stages.DEZ ? "BOSS FINALE" : RunState.modeName(profile.selectedMode()));
                    detail = profile.extendedModesUnlocked() ? "" : "LOCKED";
                }
                case Stage.CAMP_RULES -> {
                    int rules = profile.selectedRules();
                    label = "EGGMAN RULES";
                    detail = !profile.extendedModesUnlocked() ? "LOCKED"
                            : rules == 0 ? "NONE" : Integer.bitCount(rules) + " ON  " + Rules.totalBonus(rules) + " PERCENT BONUS";
                    if (rules != 0) detailRole = Text.RED;
                }
                case Stage.CAMP_RECORDS -> {
                    label = "RECORDS";
                    detail = profile.unlockedUpgrades() + "/" + Upgrades.COUNT + " UPGRADES";
                }
                default -> label = "BACK TO TITLE";
            }
            row(s, textL, textR, y, label, detail, selected, labelRole, detailRole);
            y += 16;
        }
        drawEmeralds(s, profile, y + 2);
        // Owned emerald powers, one at a time.
        int owned = profile.emeraldCount();
        if (owned > 0) {
            int entries = owned + (profile.allEmeralds() ? 1 : 0);
            int pick = (stage.frameTick / 150) % entries;
            String line = "ALL SEVEN  A QUARTER MORE DAMAGE";
            for (int i = 0; i < Profile.EMERALDS && pick < owned; i++) {
                if (!profile.hasEmerald(i) || pick-- > 0) continue;
                line = Profile.emeraldName(i) + " EMERALD  " + Profile.emeraldEffect(i);
                break;
            }
            Text.menuCentred(s, line, y + 16, Text.WHITE, 1f);
        }
        Text.menuCentred(s, "RUNS " + profile.runs + "  WINS " + profile.wins + "  BEST COMBO " + profile.bestCombo,
                top + 184, Text.GREY, 1f);
        footer(s, "UP DOWN CHOOSE   START SELECT", top + 196);
    }

    private static void drawShop(ObjectServices s, Stage stage) {
        var profile = s.gameService(Profile.class);
        int width = s.camera().getWidth();
        int panelW = 360, left = (width - panelW) / 2, top = 8;
        panel(s, left, top, panelW, 208, 1f);
        int y = heading(s, "RING SHOP", left, top, panelW, 1f, false) + 6;
        int textL = left + 12, textR = left + panelW - 12;
        Text.hudLabel(s, "RINGS", textL, y, false);
        Text.hudNumber(s, Integer.toString(profile.bank), textL + 40 + 8 * Math.max(3, Integer.toString(profile.bank).length()), y, 1f);
        Text.menuRight(s, "KEPT FOR EVERY RUN", textR, y + 4, Text.GREY, 1f);
        y += 22;
        for (int r = 0; r <= Profile.SHOP_COUNT; r++) {
            boolean selected = stage.menuIndex == r;
            if (r == Profile.SHOP_COUNT) {
                row(s, textL, textR, y + 2, "BACK TO CAMP", "", selected, Text.WHITE, Text.GREY);
                break;
            }
            int level = profile.shop[r], max = Profile.shopMax(r);
            if (selected) Text.fill(s, textL - 4, y - 2, textR - textL + 8, 12, Text.alpha(blue(s), 0.9f));
            Text.menu(s, Profile.shopName(r), textL, y, selected ? Text.YELLOW : Text.WHITE, 1f);
            Text.menu(s, max >= 10 ? "LV" + level : level + " OF " + max, textL + 132, y, level >= max ? Text.YELLOW : Text.WHITE, 1f);
            Text.menu(s, Profile.shopEffect(r), textL + 188, y, Text.GREY, 1f);
            String cost = level >= max ? "MAX" : Integer.toString(Profile.shopCost(r, level));
            Text.menuRight(s, cost, textR, y, level >= max ? Text.YELLOW : profile.canBuy(r) ? Text.WHITE : Text.RED, 1f);
            y += 14;
        }
        footer(s, "START BUYS A LEVEL  PRICES RISE EACH TIME", top + 196);
    }

    private static void drawRules(ObjectServices s, Stage stage) {
        var profile = s.gameService(Profile.class);
        int width = s.camera().getWidth();
        int panelW = 340, left = (width - panelW) / 2, top = 16;
        panel(s, left, top, panelW, 192, 1f);
        int y = heading(s, "EGGMAN RULES", left, top, panelW, 1f, true) + 6;
        int bonus = Rules.totalBonus(profile.selectedRules());
        Text.menuCentred(s, bonus == 0 ? "HARDER RUNS BANK MORE RINGS" : "HARDER RUNS BANK " + bonus + " PERCENT MORE RINGS",
                y, bonus == 0 ? Text.GREY : Text.YELLOW, 1f);
        y += 16;
        int textL = left + 12, textR = left + panelW - 12;
        for (int r = 0; r <= Rules.COUNT; r++) {
            boolean selected = stage.menuIndex == r;
            if (r == Rules.COUNT) {
                row(s, textL, textR, y + 4, "BACK TO CAMP", "", selected, Text.WHITE, Text.GREY);
                break;
            }
            boolean on = (profile.rules & 1 << r) != 0;
            if (selected) Text.fill(s, textL - 4, y - 2, textR - textL + 8, 20, Text.alpha(blue(s), 0.9f));
            Text.menu(s, Rules.name(r), textL, y, on ? Text.RED : selected ? Text.YELLOW : Text.WHITE, 1f);
            Text.menuRight(s, (on ? "ON  " : "OFF  ") + Rules.bonus(r) + " PERCENT", textR, y, on ? Text.RED : Text.GREY, 1f);
            Text.menu(s, Rules.effect(r), textL + 8, y + 9, Text.GREY, 1f);
            y += 20;
        }
    }

    static String tabName(int tab) {
        return switch (tab) {
            case 0 -> "RECORDS";
            case 1 -> "UPGRADES";
            case 2 -> "EVOLUTIONS";
            default -> "BESTIARY";
        };
    }

    private static void drawRecords(ObjectServices s, Stage stage) {
        var profile = s.gameService(Profile.class);
        int width = s.camera().getWidth();
        int panelW = 384, left = (width - panelW) / 2, top = 4;
        panel(s, left, top, panelW, 216, 1f);
        int y = heading(s, tabName(stage.recordsTab), left, top, panelW, 1f, false) + 4;
        // The four pages as a level-select style strip: the open page yellow.
        int x = left + 12;
        for (int tab = 0; tab < Stage.RECORD_TABS; tab++) {
            String name = tabName(tab);
            Text.menu(s, name, x, y, stage.recordsTab == tab ? Text.YELLOW : Text.GREY, 1f);
            x += Text.menuWidth(name) + 16;
        }
        y += 14;
        int textL = left + 12;
        switch (stage.recordsTab) {
            case 0 -> {
                String[][] lines = {
                        {"RUNS", Integer.toString(profile.runs)}, {"WINS", Integer.toString(profile.wins)},
                        {"BEST ZONES CLEARED", Integer.toString(profile.bestStages)},
                        {"BEST COMBO", Integer.toString(profile.bestCombo)}, {"BEST LEVEL", Integer.toString(profile.bestLevel)},
                        {"BEST RUN BADNIKS", Integer.toString(profile.bestKills)}, {"TOTAL BADNIKS", Integer.toString(profile.totalKills)},
                        {"ELITES DEFEATED", Integer.toString(profile.totalElites)},
                        {"RINGS BANKED IN TOTAL", Integer.toString(profile.bankedTotal)},
                        {"CHAOS EMERALDS", profile.emeraldCount() + "/7"},
                };
                for (String[] line : lines) {
                    Text.menu(s, line[0], textL, y, Text.YELLOW, 1f);
                    Text.menu(s, line[1], textL + 200, y, Text.WHITE, 1f);
                    y += 10;
                }
                y += 4;
                Text.menu(s, "LONGEST UNLIMITED SURVIVAL", textL, y, Text.YELLOW, 1f);
                y += 11;
                for (int stageIndex = 0; stageIndex < Stages.DEZ; stageIndex++) {
                    int seconds = profile.bestUnlimited[stageIndex];
                    String time = seconds <= 0 ? "" : clock(seconds * 60);
                    int column = stageIndex % 3, row = stageIndex / 3;
                    String name = Stages.name(stageIndex);
                    Text.menu(s, name.length() > 9 ? name.substring(0, 9) : name, textL + column * 124, y + row * 10,
                            seconds > 0 ? Text.WHITE : Text.GREY, 1f);
                    if (seconds > 0) Text.menuRight(s, time, textL + column * 124 + 116, y + row * 10, Text.WHITE, 1f);
                }
            }
            case 1 -> {
                int pool = profile.upgradePool();
                for (int id = 0; id < Upgrades.COUNT; id++) {
                    boolean unlocked = Upgrades.core(id) || (pool & 1 << id) != 0;
                    int column = id % 2, row = id / 2;
                    int cx = textL + column * 184, cy = y + row * 12;
                    Text.menu(s, Upgrades.name(id), cx, cy, unlocked ? Text.WHITE : Text.GREY, 1f);
                    if (!unlocked) Text.menuRight(s, Upgrades.unlockShort(id), cx + 176, cy, Text.GREY, 1f);
                }
            }
            case 2 -> {
                for (int evo = 0; evo < Upgrades.EVOLUTIONS; evo++) {
                    boolean seen = (profile.evolutionsSeen & 1 << evo) != 0;
                    int column = evo % 2, row = evo / 2;
                    int cx = textL + column * 184, cy = y + row * 28;
                    Text.menu(s, seen ? Upgrades.evoName(evo) : "*****", cx, cy, seen ? Text.YELLOW : Text.GREY, 1f);
                    Text.menu(s, "MAX " + Upgrades.name(Upgrades.evoBase(evo)), cx + 8, cy + 9, Text.WHITE, 1f);
                    Text.menu(s, "AND " + Upgrades.name(Upgrades.evoPartner(evo)), cx + 8, cy + 18, Text.GREY, 1f);
                }
            }
            default -> {
                for (int id = 0; id < Species.COUNT; id++) {
                    int kills = profile.speciesKills[id];
                    int column = id % 3, row = id / 3;
                    int cx = textL + column * 124, cy = y + row * 12;
                    Text.menu(s, kills > 0 ? s.gameService(Definitions.class).species(id).name() : "*****", cx, cy,
                            kills > 0 ? Text.WHITE : Text.GREY, 1f);
                    if (kills > 0) Text.menuRight(s, Integer.toString(kills), cx + 116, cy, Text.YELLOW, 1f);
                }
            }
        }
        footer(s, "LEFT RIGHT TURN THE PAGE   START BACK", top + 204);
    }

    /** The Chaos Emerald count, in the menu font. */
    private static void drawEmeralds(ObjectServices s, Profile profile, int y) {
        Text.menuCentred(s, "CHAOS EMERALDS " + profile.emeraldCount() + "/" + Profile.EMERALDS, y,
                profile.allEmeralds() ? Text.YELLOW : Text.WHITE, 1f);
    }

    // ---- Zone clear: Sonic 2's results screen ----
    private static void drawClear(ObjectServices s, Stage stage, RunState run) {
        int width = s.camera().getWidth();
        var arena = stage.arena();
        int next = arena.stage() + 1;
        int panelW = 320, left = (width - panelW) / 2, top = 20;
        int panelH = 110 + stage.clearChoices * 12;
        panel(s, left, top, panelW, panelH, 1f);
        int y = heading(s, Stages.name(arena.stage()) + " CLEAR", left, top, panelW, 1f, false) + 8;
        int textL = left + 24, textR = left + panelW - 24;
        // Results rows: yellow names, HUD counter digits, as Sonic 2 tallies its bonuses.
        result(s, "BADNIKS", stage.stageKills, textL, textR, y);
        result(s, "BEST COMBO", run.bestCombo, textL, textR, y + 16);
        result(s, "LEVEL", run.level + 1, textL, textR, y + 32);
        y += 52;
        if (stage.emeraldNew) {
            Text.menuCentred(s, "CHAOS EMERALD  " + Profile.emeraldEffect(arena.stage()), y, Text.YELLOW, 1f);
            y += 10;
        }
        if (stage.newUnlocks != 0) {
            Text.menuCentred(s, "UNLOCKED  " + unlockList(stage.newUnlocks), y, Text.YELLOW, 1f);
            y += 10;
        }
        y += 2;
        Text.menu(s, "NEXT ZONE", left + 12, y, Text.GREY, 1f);
        y += 12;
        for (int i = 0; i < stage.clearChoices; i++) {
            boolean selected = stage.menuIndex == i;
            String label = i == stage.clearChoices - 1 ? "RETIRE AND BANK YOUR RINGS"
                    : Stages.name(next) + (Stages.acts(next) > 1 ? " " + (i + 1) : "");
            String detail = i == stage.clearChoices - 1 ? "" : i == 0 ? "NORMAL" : i == 1 ? "HARD  MORE RINGS" : "BRUTAL  DOUBLE RINGS";
            row(s, left + 12, left + panelW - 12, y, label, detail, selected, Text.WHITE, Text.GREY);
            y += 12;
        }
    }

    private static void result(ObjectServices s, String label, int value, int left, int right, int y) {
        Text.menu(s, label, left, y + 4, Text.YELLOW, 1f);
        Text.hudNumber(s, Integer.toString(value), right, y, 1f);
    }

    /** Upgrade names for an unlock mask, abbreviated past two. */
    static String unlockList(int mask) {
        var out = new StringBuilder();
        int shown = 0, total = Integer.bitCount(mask);
        for (int id = 0; id < Upgrades.COUNT; id++) {
            if ((mask & 1 << id) == 0) continue;
            if (shown == 2) { out.append(" +").append(total - 2).append(" MORE"); break; }
            if (shown > 0) out.append(", ");
            out.append(Upgrades.name(id));
            shown++;
        }
        return out.toString();
    }

    // ---- Game over / victory ----
    private static void drawGameOver(ObjectServices s, Stage stage, boolean won) {
        var run = s.gameService(RunState.class);
        var profile = s.gameService(Profile.class);
        int width = s.camera().getWidth();
        int panelW = 300, left = (width - panelW) / 2, top = 28;
        float alpha = Math.min(1f, stage.phaseFrames / 30f);
        panel(s, left, top, panelW, 164, alpha);
        int y = heading(s, won ? "YOU BEAT EGGMAN" : "GAME OVER", left, top, panelW, alpha, !won) + 8;
        if (alpha < 1f) return;
        int textL = left + 24, textR = left + panelW - 24;
        result(s, "ZONES CLEARED", run.stagesCleared, textL, textR, y);
        result(s, "BADNIKS", run.kills, textL, textR, y + 16);
        result(s, "BEST COMBO", run.bestCombo, textL, textR, y + 32);
        Text.menu(s, "TIME", textL, y + 52, Text.YELLOW, 1f);
        Text.hudNumber(s, clock(run.frames), textR, y + 48, 1f);
        y += 70;
        // The ring bank: what this run added, in the HUD's own RINGS lettering.
        Text.hudLabel(s, "RINGS", textL, y, false);
        Text.hudNumber(s, Integer.toString(stage.bankedThisRun), textR, y, 1f);
        Text.menuRight(s, "BANK TOTAL " + profile.bank, textR, y + 20, Text.WHITE, 1f);
        String note = stage.newUnlocks != 0 ? "NEW  " + unlockList(stage.newUnlocks)
                : run.rules != 0 ? "EGGMAN RULES  " + Rules.totalBonus(run.rules) + " PERCENT BONUS" : "";
        if (!note.isEmpty()) Text.menu(s, note, textL, y + 32, stage.newUnlocks != 0 ? Text.YELLOW : Text.RED, 1f);
        if (stage.phaseFrames < 60) return;
        String[] options = {"TRY AGAIN", "TITLE"};
        int optY = top + 164 + 6;
        int optW = 120, optL = (width - optW) / 2;
        panel(s, optL, optY - 4, optW, 30, 1f);
        for (int i = 0; i < options.length; i++) {
            boolean selected = stage.menuIndex == i;
            Text.menuCentred(s, options[i], optY + i * 12, selected ? Text.YELLOW : Text.WHITE, 1f);
        }
    }
}
