package survivors;

import com.openggf.level.objects.ObjectServices;
import com.openggf.game.CharacterKey;
import com.openggf.mods.ModMessages;
import com.openggf.sprites.playable.AbstractPlayableSprite;
import java.util.Locale;
import java.util.Map;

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
    // and the level-select font (white, the selected row yellow) on flat dark menu fills. Those
    // glyphs and every colour come from the ROM and the level's live palette. Other languages
    // need other letters (see Text), so pages space their rows by Text.Letters.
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
        int band = Text.bandHeight(s);
        Text.fill(s, x, y, w, band, Text.alpha(warning ? red(s) : blue(s), alpha));
        Text.fill(s, x, y, 6, band, Text.alpha(warning ? Text.hudYellow(s) : red(s), alpha));
        Text.fill(s, x, y + band, w, 2, Text.alpha(Text.hudYellow(s), alpha));
        Text.card(s, title, x + 10, y, w - 14, alpha);
        return y + band + 2;
    }

    /** The dark strip behind one line of menu text whose capitals start at {@code y}. */
    private static void strip(ObjectServices s, int x, int y, int w, float alpha) {
        Text.Letters letters = Text.letters(s);
        panel(s, x, y - letters.above - 1, w, letters.rows + 1, alpha);
    }

    static String msg(ObjectServices s, String key) {
        ModMessages m = s.gameService(ModMessages.class);
        return m != null ? m.text(key) : key;
    }

    private static String msg(ObjectServices s, String key, Map<String, Object> args) {
        ModMessages m = s.gameService(ModMessages.class);
        return m != null ? m.text(key, args) : key;
    }

    private static String secs(int frames) {
        int tenths = Math.round(frames / 6f);
        return tenths % 10 == 0 ? Integer.toString(tenths / 10) : tenths / 10 + "." + tenths % 10;
    }

    private static String upgradeName(ObjectServices s, int id) { return msg(s, "upgrade." + id + ".name"); }
    private static String upgradeKind(ObjectServices s, int id) { return msg(s, "kind." + Upgrades.kind(id)); }
    private static String upgradeUnlockShort(ObjectServices s, int id) {
        return Upgrades.core(id) ? "" : msg(s, "unlock." + id + ".short");
    }

    private static String upgradeEffect(ObjectServices s, int id, int l) {
        return switch (id) {
            case Upgrades.SHOCKWAVE -> msg(s, "upgrade.0.effect", Map.of("damage", Upgrades.shockDamage(l)));
            case Upgrades.SPARKS -> msg(s, "upgrade.1.effect", Map.of("count", Upgrades.sparkCount(l), "damage", Upgrades.sparkDamage(l)));
            case Upgrades.CHAIN_ZAP -> msg(s, "upgrade.2.effect", Map.of("count", Upgrades.zapTargets(l), "damage", Upgrades.zapDamage(l)));
            case Upgrades.HOMING_RINGS -> msg(s, "upgrade.3.effect", Map.of("count", Upgrades.homingCount(l), "damage", Upgrades.homingDamage(l)));
            case Upgrades.ORBIT_RINGS -> msg(s, "upgrade.4.effect", Map.of("count", Upgrades.orbitCount(l), "damage", Upgrades.orbitDamage(l)));
            case Upgrades.SONIC_BOOM -> msg(s, "upgrade.5.effect", Map.of("seconds", secs(Upgrades.boomCooldown(l))));
            case Upgrades.FLICKIES -> msg(s, "upgrade.6.effect", Map.of("count", Upgrades.flickyCount(l), "seconds", secs(Upgrades.flickyCooldown(l))));
            case Upgrades.AIR_JUMP -> msg(s, "upgrade.8.effect", Map.of("times", l));
            case Upgrades.GROUND_POUND -> msg(s, "upgrade.9.effect", Map.of("damage", Upgrades.poundDamage(l)));
            case Upgrades.BARRIER -> msg(s, "upgrade.17.effect", Map.of("seconds", secs(Upgrades.barrierCooldown(l))));
            case Upgrades.TWIN_LANCE -> msg(s, "upgrade.18.effect", Map.of("damage", 4 + 2 * l));
            case Upgrades.METEOR -> msg(s, "upgrade.19.effect", Map.of("count", 2 + l, "damage", 3 + l));
            case Upgrades.PULSE -> msg(s, "upgrade.20.effect", Map.of("damage", 2 + l));
            default -> msg(s, "upgrade." + id + ".effect");
        };
    }

    private static String evoName(ObjectServices s, int evo) { return msg(s, "evo." + evo + ".name"); }
    private static String evoEffect(ObjectServices s, int evo) { return msg(s, "evo." + evo + ".effect"); }
    private static String shopName(ObjectServices s, int item) { return msg(s, "shop." + item + ".name"); }
    private static String shopEffect(ObjectServices s, int item) { return msg(s, "shop." + item + ".effect"); }
    private static String emeraldName(ObjectServices s, int idx) { return msg(s, "emerald." + idx + ".name"); }
    private static String emeraldEffect(ObjectServices s, int idx) { return msg(s, "emerald." + idx + ".effect"); }
    private static String ruleName(ObjectServices s, int rule) { return msg(s, "rule." + rule + ".name"); }
    private static String ruleEffect(ObjectServices s, int rule) { return msg(s, "rule." + rule + ".effect"); }
    private static String modeName(ObjectServices s, int mode) { return msg(s, "mode." + mode); }
    private static String tabName(ObjectServices s, int tab) { return msg(s, "tab." + tab); }

    private static String bossName(ObjectServices s, int stage) {
        return switch (stage) {
            case Stages.ARZ -> msg(s, "boss.arz");
            case Stages.WFZ -> msg(s, "boss.wfz");
            case Stages.OOZ -> msg(s, "boss.ooz");
            case Stages.DEZ -> msg(s, "boss.silver_sonic");
            default -> msg(s, "boss.eggman");
        };
    }

    private static String bannerHeadline(ObjectServices s, Stage stage) {
        if (stage.banner == null || stage.banner.isEmpty()) return "";
        if ("banner.wave".equals(stage.banner)) return msg(s, "banner.wave", Map.of("number", stage.bannerArg));
        if ("banner.eggman".equals(stage.banner)) return msg(s, "boss.eggman");
        return msg(s, stage.banner);
    }

    private static String bannerDetail(ObjectServices s, Stage stage) {
        if (stage.bannerDetail == null || stage.bannerDetail.isEmpty()) return "";
        if ("boss.stage".equals(stage.bannerDetail)) return bossName(s, stage.bannerDetailArg);
        if ("banner.shop_bought".equals(stage.bannerDetail)) {
            return msg(s, "banner.shop_bought", Map.of("item", shopName(s, stage.bannerArg), "level", stage.bannerDetailArg));
        }
        if ("chest.rings_count".equals(stage.bannerDetail)) {
            return msg(s, "chest.rings_count", Map.of("count", stage.bannerDetailArg));
        }
        return msg(s, stage.bannerDetail);
    }

    /**
     * The blue bar of the selected row, whose capitals start at {@code y}. Pages draw it before
     * their rows, so it never covers the letters of the row above or below.
     */
    private static void bar(ObjectServices s, int left, int right, int y) {
        Text.Letters letters = Text.letters(s);
        Text.fill(s, left - 4, y - letters.above, right - left + 8, letters.rows, Text.alpha(blue(s), 0.9f));
    }

    /** A menu row: label left, detail right; the selected row turns yellow on its {@link #bar}. */
    private static void row(ObjectServices s, int left, int right, int y, String label, String detail,
                            boolean selected, int labelRole, int detailRole) {
        int room = right - left;
        // The detail yields to the label, down to half the row.
        String fitDetail = Text.menuFit(s, detail, Math.max(room / 2, room - Text.menuWidth(s, label) - 8));
        int labelRoom = fitDetail.isEmpty() ? room : room - Text.menuWidth(s, fitDetail) - 8;
        Text.menu(s, Text.menuFit(s, label, labelRoom), left, y, selected ? Text.YELLOW : labelRole, 1f);
        Text.menuRight(s, fitDetail, right, y, selected ? Text.WHITE : detailRole, 1f);
    }

    /** The controls, on a strip of their own. */
    private static void footer(ObjectServices s, String hint, int y) {
        int width = s.camera().getWidth();
        String fit = Text.menuFit(s, hint, width - 32);
        int w = Text.menuWidth(s, fit) + 16;
        strip(s, (width - w) / 2, y, w, 1f);
        Text.menuCentred(s, fit, y, Text.GREY, 1f);
    }

    /** The lowest line on the screen that still shows whole, down to the deepest tails. */
    private static int lastLine(ObjectServices s) {
        return switch (Text.letters(s)) { case ROM -> 214; case NAME -> 213; case SHAPED -> 211; };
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
        Text.Letters letters = Text.letters(s);
        int y = ringsY + (letters == Text.Letters.SHAPED ? 24 : 19);
        String lvText = msg(s, "hud.lv", Map.of("level", run.level + 1));
        String feverText = msg(s, "hud.fever");
        int meterX = x + Math.max(48, Math.max(Text.menuWidth(s, lvText), Text.menuWidth(s, feverText)) + 6);
        Text.menu(s, lvText, x, y, Text.YELLOW, 1f);
        meter(s, meterX, y + 2, 40, run.xp / (double) RunState.xpToNext(run.level), Text.colour(s, 5));
        if (!run.rule(Rules.NO_FEVER)) {
            y += switch (letters) { case ROM -> 10; case NAME -> 13; case SHAPED -> 16; };
            boolean active = stage.feverFrames > 0;
            double charge = active ? stage.feverFrames / (double) Stage.FEVER_DURATION
                    : stage.feverCooldown > 0 ? 1 - stage.feverCooldown / (double) Stage.FEVER_RECOVERY
                    : stage.feverCharge / (double) run.feverCharge();
            Text.menu(s, feverText, x, y, active ? (flash ? Text.WHITE : Text.YELLOW) : stage.feverCooldown > 0 ? Text.GREY : Text.WHITE, 1f);
            meter(s, meterX, y + 2, 40, charge, active ? Text.hudYellow(s) : stage.feverCooldown > 0 ? Text.colour(s, 8) : Text.colour(s, 5));
        }
        // Revives sit where Sonic 2 keeps the lives counter.
        if (run.revives > 0) {
            Text.menu(s, msg(s, "hud.revive", Map.of("count", run.revives)), x, 208, Text.YELLOW, 1f);
        }
        int right = width - RIGHT_MARGIN;
        if (boss) {
            // The champion's health, top centre.
            Boss champion = stage.boss();
            double fraction = champion == null ? 0 : champion.hp() / (double) Math.max(1, champion.maxHp());
            String name = stage.finale ? msg(s, "boss.eggman") : bossName(s, stage.arena().stage());
            Text.menuCentred(s, name, 8, Text.WHITE, 1f);
            meter(s, width / 2 - 64, letters == Text.Letters.SHAPED ? 22 : 19, 128, fraction, red(s));
        } else if (stage.endless()) {
            Text.menuCentred(s, modeName(s, RunState.ENDLESS), 8, Text.GREY, 1f);
        }
        // Kills, top right; the bounce combo under it while a chain is live.
        Text.menuRight(s, msg(s, "hud.ko", Map.of("count", run.kills)), right, 8, Text.YELLOW, 1f);
        if (run.combo >= 2) {
            int comboY = letters == Text.Letters.SHAPED ? 23 : 20;
            Text.hudNumber(s, Integer.toString(run.combo), right, comboY, 1f);
            Text.menuRight(s, msg(s, "hud.combo"), right - 8 * Integer.toString(run.combo).length() - 8, comboY + 6, Text.YELLOW, 1f);
        }
        // A maxed weapon with its partner buff waits for a chest: one steady line, bottom right.
        if (run.readyEvolutions() > 0) Text.menuRight(s, msg(s, "hud.evolution_ready"), right, 208, Text.YELLOW, 1f);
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
        String headline = bannerHeadline(s, stage);
        String detail = bannerDetail(s, stage);
        String fitDetail = Text.menuFit(s, detail, width - 24);
        if (headline.isEmpty()) {
            int y = noteY(s, stage);
            // Taller letters need the line of the ring bank or of a shop row, so the note takes all of it.
            int bw = Math.round((Text.letters(s) == Text.Letters.ROM ? Text.menuWidth(s, fitDetail) + 16 : 360) * open);
            strip(s, (width - bw) / 2, y, bw, 1f);
            if (open >= 1f) Text.menuCentred(s, fitDetail, y, warning ? Text.RED : Text.WHITE, 1f);
            return;
        }
        int room = width - 40, band = Text.bandHeight(s);
        int w = Math.min(width - 12, Math.max(Text.cardWidth(s, headline, room), Text.menuWidth(s, fitDetail)) + 28);
        int bw = Math.round(w * open), x = (width - bw) / 2;
        Text.fill(s, x, CALLOUT_Y, bw, band, warning ? red(s) : blue(s));
        Text.fill(s, x, CALLOUT_Y, Math.min(bw, 6), band, warning ? Text.hudYellow(s) : red(s));
        Text.fill(s, x, CALLOUT_Y + band, bw, 2, Text.hudYellow(s));
        if (open < 1f) return;
        Text.card(s, headline, (width - room) / 2, CALLOUT_Y, room, 1f);
        if (!fitDetail.isEmpty()) {
            Text.Letters letters = Text.letters(s);
            int dw = Text.menuWidth(s, fitDetail) + 12, top = CALLOUT_Y + band + 2;
            panel(s, (width - dw) / 2, top, dw, letters.rows + 1, 1f);
            Text.menuCentred(s, fitDetail, top + letters.above, Text.WHITE, 1f);
        }
    }

    /** A note's line in camp: in taller letters the ring bank's, or in the packed shop a row's. */
    private static int noteY(ObjectServices s, Stage stage) {
        return switch (Text.letters(s)) {
            case ROM -> CALLOUT_Y + 7;
            case NAME -> 44;
            case SHAPED -> stage.campPage == Stage.PAGE_SHOP ? 49 : 42;
        };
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
        String goal = arena.stage() == Stages.DEZ ? msg(s, "intro.defeat_silver_sonic")
                : stage.endless() ? msg(s, "intro.survive")
                : msg(s, "intro.survive_time", Map.of("time", clock(stage.survivalSeconds() * 60)));
        int w = Math.min(width - 12, Text.cardWidth(s, goal, width - 52) + 40);
        int y = heading(s, goal, (width - w) / 2, 84, w, alpha, false) + 3 + Text.letters(s).above;
        String hint = Text.menuFit(s, msg(s, stage.endless() ? "intro.hint_endless" : "intro.hint_bounce"), width - 24);
        int hw = Text.menuWidth(s, hint) + 16;
        strip(s, (width - hw) / 2, y, hw, alpha);
        Text.menuCentred(s, hint, y, Text.WHITE, alpha);
    }

    // ---- Level up ----
    private static void drawLevelUp(ObjectServices s, Stage stage, RunState run) {
        int width = s.camera().getWidth();
        Text.Letters letters = Text.letters(s);
        boolean rom = letters == Text.Letters.ROM;
        // A card is an upgrade's name with what it does on the line below.
        int below = switch (letters) { case ROM -> 10; case NAME -> 13; case SHAPED -> 17; };
        int pitch = switch (letters) { case ROM -> 28; case NAME -> 30; case SHAPED -> 35; };
        int above = rom ? 4 : letters.above, cardH = letters.rows + below;
        boolean reroll = stage.levelUpRows() > stage.cardCount;
        int first = Text.bandHeight(s) + switch (letters) { case ROM -> 8; case NAME -> 10; case SHAPED -> 9; };
        int panelW = 320, panelH = first + stage.cardCount * pitch + (reroll ? 16 : 0) + letters.rows - letters.above + 4;
        int left = (width - panelW) / 2, top = Math.max(2, (206 - panelH) / 2);
        panel(s, left, top, panelW, panelH, 1f);
        heading(s, msg(s, "levelup.title"), left, top, panelW, 1f, false);
        if (run.pendingLevels > 1) {
            Text.menuRight(s, msg(s, "levelup.more", Map.of("count", run.pendingLevels - 1)), left + panelW - 6, top + 7, Text.YELLOW, 1f);
        }
        int textL = left + 12, textR = left + panelW - 12;
        int innerW = textR - textL;
        for (int i = 0; i < stage.cardCount; i++) {
            int y = top + first + i * pitch;
            boolean selected = stage.menuIndex == i;
            int card = stage.cards[i];
            if (selected) Text.fill(s, left + 4, y - above, panelW - 8, cardH, Text.alpha(blue(s), 0.9f));
            int nameRole = selected ? Text.YELLOW : Text.WHITE;
            String name, level = "", effect;
            boolean isNew = false;
            if (card == Stage.CARD_OVERDRIVE) {
                name = msg(s, "card.overdrive.name");
                level = run.overdrive > 0 ? msg(s, "card.overdrive.taken", Map.of("count", run.overdrive)) : "";
                effect = msg(s, "card.overdrive.effect");
            } else if (card < 0) {
                name = msg(s, "card.ring_bonus.name");
                effect = msg(s, "card.ring_bonus.effect", Map.of("count", stage.maxedRingBonus()));
            } else {
                int next = run.level(card) + 1;
                name = upgradeName(s, card);
                isNew = next == 1;
                level = isNew ? msg(s, "card.new") : msg(s, "card.level_up", Map.of("from", next - 1, "to", next));
                effect = upgradeEffect(s, card, next);
            }
            int levelW = level.isEmpty() ? 0 : Text.menuWidth(s, level);
            Text.menu(s, Text.menuFit(s, name, Math.max(60, innerW - levelW - 8)), textL, y, nameRole, 1f);
            if (!level.isEmpty()) Text.menuRight(s, level, textR, y, isNew ? Text.YELLOW : Text.WHITE, 1f);
            Text.menu(s, Text.menuFit(s, effect, innerW), textL, y + below, selected ? Text.WHITE : Text.GREY, 1f);
        }
        int y = top + first + stage.cardCount * pitch;
        if (reroll) {
            boolean selected = stage.menuIndex == stage.cardCount;
            if (selected) bar(s, left + 8, left + panelW - 8, y - 1);
            Text.menuCentred(s, msg(s, "levelup.reroll", Map.of("count", run.rerolls)), y - 1, selected ? Text.YELLOW : Text.GREY, 1f);
            y += 16;
        }
        // One quiet line: the chosen card's evolution partner when the run can still pair it, else the build slots.
        String info = msg(s, "levelup.slots", Map.of(
                "weapons", run.occupiedSlots(true), "maxWeapons", Upgrades.SLOT_LIMIT,
                "buffs", run.occupiedSlots(false), "maxBuffs", Upgrades.SLOT_LIMIT));
        int infoRole = Text.GREY;
        if (stage.menuIndex < stage.cardCount && stage.cards[stage.menuIndex] >= 0) {
            int card = stage.cards[stage.menuIndex];
            int counterpart = Upgrades.evoCounterpart(card);
            if (counterpart >= 0 && run.inPool(counterpart)) {
                info = msg(s, "levelup.evolves_with", Map.of("partner", upgradeName(s, counterpart)));
                infoRole = Text.YELLOW;
            }
        }
        Text.menuCentred(s, Text.menuFit(s, info, innerW), y, infoRole, 1f);
        footer(s, msg(s, "levelup.footer"), lastLine(s));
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
        Text.Letters letters = Text.letters(s);
        int rowH = switch (letters) { case ROM -> 11; case NAME -> 13; case SHAPED -> 17; };
        // Prizes, each spinning through the catalogue before it lands. An evolution's name fills its
        // row, so its effect takes a second line rather than overprinting the name.
        int top = rest + 12, footerY = lastLine(s) - 2, lines = (footerY - letters.above - 7 - top) / rowH;
        // More prizes than the panel has lines for stand in two columns.
        int layout = CHEST_LIST;
        while (layout < CHEST_PAIRS && chestCells(stage, stage.chestCount, layout) > 2 * lines) layout++;
        boolean columns = layout != CHEST_LIST;
        int panelW = columns ? 384 : CHEST_PANEL_W, left = (width - panelW) / 2;
        heading(s, msg(s, evolution ? "chest.evolution" : "chest.treasure"), left, 8, panelW, 1f, false);
        int shown = 0;
        for (int i = 0; i < stage.chestCount; i++) if (t >= Stage.CHEST_FIRST_PRIZE + i * Stage.CHEST_PRIZE_GAP) shown = i + 1;
        if (shown > 0) panel(s, left, top, panelW, 6 + (chestCells(stage, shown, layout) + 1) / 2 * rowH, 1f);
        int innerW = panelW - 20, cellW = columns ? (innerW - 12) / 2 : innerW;
        for (int i = 0; i < shown; i++) {
            int start = Stage.CHEST_FIRST_PRIZE + i * Stage.CHEST_PRIZE_GAP;
            int item = stage.chestItems[i], cell = chestCells(stage, i + 1, layout) - chestCells(item >= 100, layout);
            int x0 = left + 10 + cell % 2 * (cellW + 12), rowY = top + 2 + letters.above + cell / 2 * rowH;
            if (t < start + Stage.CHEST_SPIN) {
                int name = Math.floorMod(t * 7 + i * 13, Upgrades.COUNT);
                Text.menu(s, Text.menuFit(s, upgradeName(s, name), cellW), x0, rowY, Text.GREY, 1f);
                continue;
            }
            if (item >= 100) {
                String name = evoName(s, item - 100), effect = evoEffect(s, item - 100);
                switch (layout) {
                    case CHEST_LIST -> {
                        Text.menu(s, Text.menuFit(s, name, innerW), x0, rowY, Text.YELLOW, 1f);
                        Text.menu(s, Text.menuFit(s, effect, innerW - 8), x0 + 8, rowY + rowH, Text.WHITE, 1f);
                    }
                    case CHEST_COLUMNS -> row(s, x0, x0 + innerW, rowY, name, effect, false, Text.YELLOW, Text.WHITE);
                    default -> Text.menu(s, Text.menuFit(s, name, cellW), x0, rowY, Text.YELLOW, 1f);
                }
                continue;
            }
            String name, detail;
            if (item >= 0) {
                name = msg(s, "chest.item_level", Map.of("name", upgradeName(s, item), "level", stage.chestLevels[i]));
                detail = stage.chestLevels[i] == 1
                        ? msg(s, "chest.new_kind", Map.of("kind", upgradeKind(s, item)))
                        : upgradeKind(s, item);
            } else {
                name = msg(s, "chest.ring_hoard");
                detail = msg(s, "chest.rings_count", Map.of("count", stage.chestRings / Math.max(1, ringPrizes(stage))));
            }
            // Half the width has no room for what kind of upgrade it is.
            row(s, x0, x0 + cellW, rowY, name, columns && item >= 0 ? "" : detail, false, Text.WHITE, Text.GREY);
        }
        if (t >= stage.chestRevealEnd()) footer(s, msg(s, "chest.continue"), footerY);
    }

    /** Prizes one below the other; in two columns with an evolution across both; in two columns, evolutions by name only. */
    private static final int CHEST_LIST = 0, CHEST_COLUMNS = 1, CHEST_PAIRS = 2;

    /** The half-lines a prize takes. */
    private static int chestCells(boolean evolution, int layout) {
        return switch (layout) {
            case CHEST_LIST -> evolution ? 4 : 2;
            case CHEST_COLUMNS -> evolution ? 2 : 1;
            default -> 1;
        };
    }

    /** The half-lines the first {@code prizes} prizes take; a prize of more than one starts a line. */
    private static int chestCells(Stage stage, int prizes, int layout) {
        int cells = 0;
        for (int i = 0; i < prizes; i++) {
            int own = chestCells(stage.chestItems[i] >= 100, layout);
            cells += own + (own > 1 ? cells % 2 : 0);
        }
        return cells;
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
        boolean shaped = Text.letters(s) == Text.Letters.SHAPED;
        int panelW = 360, left = (width - panelW) / 2, top = 8;
        panel(s, left, top, panelW, shaped ? 210 : 208, 1f);
        int y = heading(s, "SONIC SURVIVORS", left, top, panelW, 1f, false) + (Text.letters(s) == Text.Letters.ROM ? 6 : 4);
        int textL = left + 14, textR = left + panelW - 14;
        // The ring bank, in the HUD's own lettering.
        Text.hudLabel(s, "RINGS", textL, y, false);
        Text.hudNumber(s, Integer.toString(profile.bank), textL + 40 + 8 * Math.max(3, Integer.toString(profile.bank).length()), y, 1f);
        Text.menuRight(s, Text.menuFit(s, msg(s, "camp.zone_header", Map.of("zone", Stages.name(stage.arena().stage()))), panelW - 130),
                textR, y + 4, Text.GREY, 1f);
        y += 22;
        bar(s, textL, textR, y + 16 * stage.menuIndex);
        boolean tails = s.camera().getFocusedSprite() instanceof AbstractPlayableSprite player
                && player.characterKey().equals(CharacterKey.TAILS);
        for (int r = 0; r < Stage.CAMP_ROWS; r++) {
            boolean selected = stage.menuIndex == r;
            String label, detail = "";
            int labelRole = Text.WHITE, detailRole = Text.GREY;
            switch (r) {
                case Stage.CAMP_START -> {
                    label = msg(s, "camp.start");
                    detail = msg(s, tails ? "camp.tails_perk" : "camp.sonic_perk");
                }
                case Stage.CAMP_SHOP -> {
                    label = msg(s, "camp.shop");
                    int affordable = 0;
                    for (int item = 0; item < Profile.SHOP_COUNT; item++) if (profile.canBuy(item)) affordable++;
                    detail = affordable > 0
                            ? msg(s, "camp.shop_affordable", Map.of("count", affordable))
                            : msg(s, "camp.shop_save_up");
                }
                case Stage.CAMP_MODE -> {
                    String modeLabel = stage.arena().stage() == Stages.DEZ
                            ? msg(s, "mode.boss_finale") : modeName(s, profile.selectedMode());
                    label = msg(s, "camp.mode", Map.of("mode", modeLabel));
                    detail = profile.extendedModesUnlocked() ? "" : msg(s, "camp.locked");
                }
                case Stage.CAMP_RULES -> {
                    int rules = profile.selectedRules();
                    label = msg(s, "camp.rules");
                    detail = !profile.extendedModesUnlocked() ? msg(s, "camp.locked")
                            : rules == 0 ? msg(s, "camp.rules_none")
                            : msg(s, "camp.rules_active", Map.of("count", Integer.bitCount(rules), "bonus", Rules.totalBonus(rules)));
                    if (rules != 0) detailRole = Text.RED;
                }
                case Stage.CAMP_RECORDS -> {
                    label = msg(s, "camp.records");
                    detail = msg(s, "camp.upgrades_unlocked", Map.of("count", profile.unlockedUpgrades(), "total", Upgrades.COUNT));
                }
                default -> label = msg(s, "camp.back_title");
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
            String line = msg(s, "emerald.all_seven");
            for (int i = 0; i < Profile.EMERALDS && pick < owned; i++) {
                if (!profile.hasEmerald(i) || pick-- > 0) continue;
                line = msg(s, "emerald.line", Map.of("name", emeraldName(s, i), "effect", emeraldEffect(s, i)));
                break;
            }
            Text.menuCentred(s, Text.menuFit(s, line, panelW - 16), y + (shaped ? 18 : 16), Text.WHITE, 1f);
        }
        String stats = msg(s, "camp.stats", Map.of("runs", profile.runs, "wins", profile.wins, "combo", profile.bestCombo));
        int statsY = top + switch (Text.letters(s)) { case ROM -> 184; case NAME -> 182; case SHAPED -> 180; };
        Text.menuCentred(s, Text.menuFit(s, stats, panelW - 16), statsY, Text.GREY, 1f);
        footer(s, msg(s, "camp.footer"), top + (shaped ? 199 : 197));
    }

    private static void drawShop(ObjectServices s, Stage stage) {
        var profile = s.gameService(Profile.class);
        int width = s.camera().getWidth();
        Text.Letters letters = Text.letters(s);
        // Shaped script needs every row below the heading for the shop, so the ring bank stands on the band.
        boolean shaped = letters == Text.Letters.SHAPED;
        int panelW = 360, left = (width - panelW) / 2, top = switch (letters) { case ROM -> 8; case NAME -> 4; case SHAPED -> 2; };
        panel(s, left, top, panelW, letters == Text.Letters.ROM ? 208 : shaped ? 220 : 218, 1f);
        int y = heading(s, msg(s, "shop.title"), left, top, panelW, 1f, false);
        int gap = letters == Text.Letters.ROM ? 6 : 4, bankY = shaped ? top + 3 : y + gap;
        int textL = left + 10, textR = left + panelW - 10;
        Text.hudLabel(s, "RINGS", textL + (shaped ? 4 : 0), bankY, false);
        Text.hudNumber(s, Integer.toString(profile.bank),
                textL + (shaped ? 44 : 40) + 8 * Math.max(3, Integer.toString(profile.bank).length()), bankY, 1f);
        Text.menuRight(s, Text.menuFit(s, msg(s, "shop.kept"), panelW - 130), textR, bankY + 4, Text.GREY, 1f);
        y += shaped ? 7 : gap + 22;
        int rowStep = switch (letters) { case ROM -> 13; case NAME -> 14; case SHAPED -> 16; };
        int nameColW = letters == Text.Letters.ROM ? 128 : 112;
        int lvlColX = textL + nameColW + 4;
        int effColX = lvlColX + 56;
        bar(s, textL, textR, y + rowStep * stage.menuIndex);
        for (int r = 0; r <= Profile.SHOP_COUNT; r++) {
            boolean selected = stage.menuIndex == r;
            if (r == Profile.SHOP_COUNT) {
                row(s, textL, textR, y, msg(s, "common.back_to_camp"), "", selected, Text.WHITE, Text.GREY);
                break;
            }
            int level = profile.shop[r], max = Profile.shopMax(r);
            Text.menu(s, Text.menuFit(s, shopName(s, r), nameColW), textL, y, selected ? Text.YELLOW : Text.WHITE, 1f);
            String lvlStr = max >= 10
                    ? msg(s, "hud.lv", Map.of("level", level))
                    : msg(s, "shop.level_of", Map.of("level", level, "max", max));
            Text.menu(s, Text.menuFit(s, lvlStr, 52), lvlColX, y, level >= max ? Text.YELLOW : Text.WHITE, 1f);
            String cost = level >= max ? msg(s, "shop.max") : Integer.toString(Profile.shopCost(r, level));
            Text.menu(s, Text.menuFit(s, shopEffect(s, r), textR - effColX - Text.menuWidth(s, cost) - 4), effColX, y, Text.GREY, 1f);
            Text.menuRight(s, cost, textR, y, level >= max ? Text.YELLOW : profile.canBuy(r) ? Text.WHITE : Text.RED, 1f);
            y += rowStep;
        }
        footer(s, msg(s, "shop.footer"), letters == Text.Letters.ROM ? 204 : lastLine(s));
    }

    private static void drawRules(ObjectServices s, Stage stage) {
        var profile = s.gameService(Profile.class);
        int width = s.camera().getWidth();
        Text.Letters letters = Text.letters(s);
        // A rule is its name with its effect on the line below. In shaped script those would not all
        // fit the screen, so the bottom of the page explains the selected rule.
        boolean shaped = letters == Text.Letters.SHAPED;
        int panelW = 340, left = (width - panelW) / 2, top = switch (letters) { case ROM -> 16; case NAME -> 4; case SHAPED -> 10; };
        panel(s, left, top, panelW, switch (letters) { case ROM -> 192; case NAME -> 214; case SHAPED -> 200; }, 1f);
        int y = heading(s, msg(s, "rules.title"), left, top, panelW, 1f, true) + letters.above + (shaped ? 2 : 4);
        int bonus = Rules.totalBonus(profile.selectedRules());
        String sub = bonus == 0
                ? msg(s, "rules.subtitle_none")
                : msg(s, "rules.subtitle_bonus", Map.of("bonus", bonus));
        Text.menuCentred(s, Text.menuFit(s, sub, panelW - 16), y, bonus == 0 ? Text.GREY : Text.YELLOW, 1f);
        y += shaped ? 19 : 16;
        int textL = left + 12, textR = left + panelW - 12;
        int innerW = textR - textL;
        int below = letters == Text.Letters.ROM ? 9 : 12;
        int rowStep = switch (letters) { case ROM -> 20; case NAME -> 25; case SHAPED -> 17; };
        int chosen = y + rowStep * stage.menuIndex;
        if (stage.menuIndex == Rules.COUNT) bar(s, textL, textR, chosen + 3);
        else if (shaped) bar(s, textL, textR, chosen);
        else Text.fill(s, textL - 4, chosen - letters.above, textR - textL + 8, rowStep, Text.alpha(blue(s), 0.9f));
        for (int r = 0; r < Rules.COUNT; r++) {
            boolean selected = stage.menuIndex == r, on = (profile.rules & 1 << r) != 0;
            String stateStr = msg(s, on ? "rules.on" : "rules.off", Map.of("bonus", Rules.bonus(r)));
            int stateW = Text.menuWidth(s, stateStr);
            Text.menu(s, Text.menuFit(s, ruleName(s, r), Math.max(60, innerW - stateW - 8)), textL, y, on ? Text.RED : selected ? Text.YELLOW : Text.WHITE, 1f);
            Text.menuRight(s, stateStr, textR, y, on ? Text.RED : Text.GREY, 1f);
            if (!shaped) Text.menu(s, Text.menuFit(s, ruleEffect(s, r), innerW - 8), textL + 8, y + below, Text.GREY, 1f);
            y += rowStep;
        }
        row(s, textL, textR, y + 3, msg(s, "common.back_to_camp"), "", stage.menuIndex == Rules.COUNT, Text.WHITE, Text.GREY);
        if (shaped && stage.menuIndex < Rules.COUNT) {
            Text.menuCentred(s, Text.menuFit(s, ruleEffect(s, stage.menuIndex), innerW), y + 25, Text.WHITE, 1f);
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

    /** Pages a tab of the records takes. Outside English half the evolutions fill one, in shaped script half the upgrades too. */
    private static int recordParts(ObjectServices s, int tab) {
        Text.Letters letters = Text.letters(s);
        return tab == 2 && letters != Text.Letters.ROM || tab == 1 && letters == Text.Letters.SHAPED ? 2 : 1;
    }

    /** Pages in the records. */
    static int recordPages(ObjectServices s) {
        int pages = 0;
        for (int tab = 0; tab < Stage.RECORD_TABS; tab++) pages += recordParts(s, tab);
        return pages;
    }

    private static void drawRecords(ObjectServices s, Stage stage) {
        var profile = s.gameService(Profile.class);
        int width = s.camera().getWidth();
        int open = 0, part = stage.recordsPage % recordPages(s);
        while (part >= recordParts(s, open)) part -= recordParts(s, open++);
        Text.Letters letters = Text.letters(s);
        boolean rom = letters == Text.Letters.ROM, shaped = letters == Text.Letters.SHAPED;
        int panelW = 384, left = (width - panelW) / 2, top = 4;
        panel(s, left, top, panelW, 216, 1f);
        int y = heading(s, tabName(s, open), left, top, panelW, 1f, false) + letters.above + 2;
        if (recordParts(s, open) > 1) {
            Text.menuRight(s, (part + 1) + "/" + recordParts(s, open), left + panelW - 10, top + 8, Text.WHITE, 1f);
        }
        // The four tabs as a level-select style strip: the open one yellow.
        int textL = left + (rom ? 12 : 9), textR = left + panelW - 12;
        int x = textL;
        int tabGap = 12;
        for (int tab = 0; tab < Stage.RECORD_TABS; tab++) {
            String name = tabName(s, tab);
            Text.menu(s, name, x, y, open == tab ? Text.YELLOW : Text.GREY, 1f);
            x += Text.menuWidth(s, name) + tabGap;
        }
        y += rom ? 14 : letters.rows + 1;
        switch (open) {
            case 0 -> {
                String[][] lines = {
                        {msg(s, "records.runs"), Integer.toString(profile.runs)},
                        {msg(s, "records.wins"), Integer.toString(profile.wins)},
                        {msg(s, "records.best_zones"), Integer.toString(profile.bestStages)},
                        {msg(s, "records.best_combo"), Integer.toString(profile.bestCombo)},
                        {msg(s, "records.best_level"), Integer.toString(profile.bestLevel)},
                        {msg(s, "records.best_kills"), Integer.toString(profile.bestKills)},
                        {msg(s, "records.total_kills"), Integer.toString(profile.totalKills)},
                        {msg(s, "records.elites"), Integer.toString(profile.totalElites)},
                        {msg(s, "records.banked_total"), Integer.toString(profile.bankedTotal)},
                        {msg(s, "records.emeralds"), msg(s, "records.emeralds_val", Map.of("count", profile.emeraldCount(), "total", Profile.EMERALDS))},
                };
                if (rom) {
                    for (String[] line : lines) {
                        Text.menu(s, line[0], textL, y, Text.YELLOW, 1f);
                        Text.menu(s, line[1], textL + 200, y, Text.WHITE, 1f);
                        y += 10;
                    }
                } else {
                    // Taller lines stand in two columns of five; the first is as wide as it needs to be.
                    int split = 0;
                    for (int i = 0; i < 5; i++) split = Math.max(split, Text.menuWidth(s, lines[i][0]) + 8 + Text.menuWidth(s, lines[i][1]));
                    for (int i = 0; i < lines.length; i++) {
                        int from = i < 5 ? textL : textL + split + 16, to = i < 5 ? textL + split : textR;
                        row(s, from, to, y + i % 5 * letters.rows, lines[i][0], lines[i][1], false, Text.YELLOW, Text.WHITE);
                    }
                    y += 5 * letters.rows;
                }
                y += 4;
                Text.menu(s, Text.menuFit(s, msg(s, "records.longest_unlimited"), 360), textL, y, Text.YELLOW, 1f);
                y += rom ? 11 : letters.rows;
                int step = rom ? 10 : 13;
                for (int stageIndex = 0; stageIndex < Stages.DEZ; stageIndex++) {
                    int seconds = profile.bestUnlimited[stageIndex];
                    String time = seconds <= 0 ? "" : clock(seconds * 60);
                    int column = stageIndex % 3, row = stageIndex / 3;
                    String name = Stages.name(stageIndex);
                    if (rom) name = name.length() > 9 ? name.substring(0, 9) : name;
                    Text.menu(s, name, textL + column * 124, y + row * step, seconds > 0 ? Text.WHITE : Text.GREY, 1f);
                    if (seconds > 0) Text.menuRight(s, time, textL + column * 124 + 116, y + row * step, Text.WHITE, 1f);
                }
            }
            case 1 -> {
                int pool = profile.upgradePool();
                int each = Upgrades.COUNT / recordParts(s, 1), step = switch (letters) { case ROM -> 12; case NAME -> 13; case SHAPED -> 22; };
                for (int id = part * each; id < (part + 1) * each; id++) {
                    boolean unlocked = Upgrades.core(id) || (pool & 1 << id) != 0;
                    int column = id % 2, row = id % each / 2;
                    int cx = textL + column * 184, cy = y + (shaped ? 4 : 0) + row * step;
                    String req = unlocked ? "" : upgradeUnlockShort(s, id);
                    int reqW = req.isEmpty() ? 0 : Math.min(100, Text.menuWidth(s, req));
                    String fitReq = req.isEmpty() ? "" : Text.menuFit(s, req, reqW);
                    Text.menu(s, Text.menuFit(s, upgradeName(s, id), unlocked ? 174 : Math.max(60, 172 - Text.menuWidth(s, fitReq))),
                            cx, cy, unlocked ? Text.WHITE : Text.GREY, 1f);
                    if (!fitReq.isEmpty()) Text.menuRight(s, fitReq, cx + 176, cy, Text.GREY, 1f);
                }
            }
            case 2 -> {
                // Three lines each: the name, then the weapon and the partner it grows from.
                int each = Upgrades.EVOLUTIONS / recordParts(s, 2);
                int line = switch (letters) { case ROM -> 9; case NAME -> 14; case SHAPED -> 16; };
                int step = switch (letters) { case ROM -> 27; case NAME -> 50; case SHAPED -> 51; };
                for (int evo = part * each; evo < (part + 1) * each; evo++) {
                    boolean seen = (profile.evolutionsSeen & 1 << evo) != 0;
                    int column = evo % 2, row = evo % each / 2;
                    int cx = textL + column * 184, cy = y + row * step;
                    Text.menu(s, seen ? Text.menuFit(s, evoName(s, evo), 174) : "*****", cx, cy, seen ? Text.YELLOW : Text.GREY, 1f);
                    Text.menu(s, Text.menuFit(s, msg(s, "records.evo_max", Map.of("weapon", upgradeName(s, Upgrades.evoBase(evo)))), 166),
                            cx + 8, cy + line, Text.WHITE, 1f);
                    Text.menu(s, Text.menuFit(s, msg(s, "records.evo_and", Map.of("partner", upgradeName(s, Upgrades.evoPartner(evo)))), 166),
                            cx + 8, cy + 2 * line, Text.GREY, 1f);
                }
            }
            default -> {
                for (int id = 0; id < Species.COUNT; id++) {
                    int kills = profile.speciesKills[id];
                    int column = id % 3, row = id / 3;
                    int cx = textL + column * 124, cy = y + row * 13;
                    if (kills == 0) {
                        Text.menu(s, "*****", cx, cy, Text.GREY, 1f);
                        continue;
                    }
                    String count = Integer.toString(kills), name = s.gameService(Definitions.class).species(id).name();
                    Text.menu(s, Text.menuFit(s, name, 112 - Text.menuWidth(s, count)), cx, cy, Text.WHITE, 1f);
                    Text.menuRight(s, count, cx + 116, cy, Text.YELLOW, 1f);
                }
            }
        }
        footer(s, msg(s, "records.footer"), shaped ? lastLine(s) : 211);
    }

    /** The Chaos Emerald count, in the menu font. */
    private static void drawEmeralds(ObjectServices s, Profile profile, int y) {
        Text.menuCentred(s, msg(s, "camp.emeralds", Map.of("count", profile.emeraldCount(), "total", Profile.EMERALDS)), y,
                profile.allEmeralds() ? Text.YELLOW : Text.WHITE, 1f);
    }

    // ---- Zone clear: Sonic 2's results screen ----
    private static void drawClear(ObjectServices s, Stage stage, RunState run) {
        int width = s.camera().getWidth();
        var arena = stage.arena();
        int next = arena.stage() + 1;
        Text.Letters letters = Text.letters(s);
        boolean shaped = letters == Text.Letters.SHAPED;
        int notes = (stage.emeraldNew ? 1 : 0) + (stage.newUnlocks != 0 ? 1 : 0);
        int rowStep = letters.rows, noteStep = letters == Text.Letters.ROM ? 10 : letters.rows, tally = shaped ? 17 : 16;
        int panelW = 376, panelH = Text.bandHeight(s) + 26 + 3 * tally + notes * noteStep + (1 + stage.clearChoices) * rowStep;
        int left = (width - panelW) / 2, top = Math.min(20, (224 - panelH) / 2);
        panel(s, left, top, panelW, panelH, 1f);
        int y = heading(s, msg(s, "clear.title", Map.of("zone", Stages.name(arena.stage()))), left, top, panelW, 1f, false) + 8;
        int textL = width / 2 - 136, textR = width / 2 + 136;
        // Results rows: yellow names, HUD counter digits, as Sonic 2 tallies its bonuses.
        result(s, msg(s, "results.badniks"), stage.stageKills, textL, textR, y);
        result(s, msg(s, "results.best_combo"), run.bestCombo, textL, textR, y + tally);
        result(s, msg(s, "results.level"), run.level + 1, textL, textR, y + 2 * tally);
        y += 3 * tally + 2 + letters.above;
        if (stage.emeraldNew) {
            Text.menuCentred(s, Text.menuFit(s, msg(s, "clear.emerald_reward", Map.of("effect", emeraldEffect(s, arena.stage()))), panelW - 16),
                    y, Text.YELLOW, 1f);
            y += noteStep;
        }
        if (stage.newUnlocks != 0) {
            Text.menuCentred(s, Text.menuFit(s, msg(s, "clear.unlocked", Map.of("items", unlockList(s, stage.newUnlocks))), panelW - 16),
                    y, Text.YELLOW, 1f);
            y += noteStep;
        }
        y += 2;
        Text.menu(s, msg(s, "clear.next_zone"), left + 12, y, Text.GREY, 1f);
        y += rowStep;
        bar(s, left + 12, left + panelW - 12, y + rowStep * stage.menuIndex);
        for (int i = 0; i < stage.clearChoices; i++) {
            boolean selected = stage.menuIndex == i;
            String label = i == stage.clearChoices - 1 ? msg(s, "clear.retire")
                    : Stages.name(next) + (Stages.acts(next) > 1 ? " " + (i + 1) : "");
            String detail = i == stage.clearChoices - 1 ? "" : msg(s, "act.flavour." + i);
            row(s, left + 12, left + panelW - 12, y, label, detail, selected, Text.WHITE, Text.GREY);
            y += rowStep;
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

    private static String unlockList(ObjectServices s, int mask) {
        String first = null, second = null;
        int total = Integer.bitCount(mask);
        for (int id = 0; id < Upgrades.COUNT; id++) {
            if ((mask & 1 << id) == 0) continue;
            if (first == null) first = upgradeName(s, id);
            else if (second == null) { second = upgradeName(s, id); break; }
        }
        if (first == null) return "";
        if (total == 1) return first;
        if (total == 2) return msg(s, "unlock.list_two", Map.of("first", first, "second", second));
        return msg(s, "unlock.list_more", Map.of("first", first, "second", second, "more", total - 2));
    }

    // ---- Game over / victory ----
    private static void drawGameOver(ObjectServices s, Stage stage, boolean won) {
        var run = s.gameService(RunState.class);
        var profile = s.gameService(Profile.class);
        int width = s.camera().getWidth();
        Text.Letters letters = Text.letters(s);
        boolean shaped = letters == Text.Letters.SHAPED;
        int panelW = 344, left = (width - panelW) / 2, top = switch (letters) { case ROM -> 26; case NAME -> 22; case SHAPED -> 8; };
        int panelH = shaped ? 162 : 164, line = shaped ? 17 : 16;
        float alpha = Math.min(1f, stage.phaseFrames / 30f);
        panel(s, left, top, panelW, panelH, alpha);
        int y = heading(s, msg(s, won ? "gameover.victory" : "gameover.defeat"), left, top, panelW, alpha, !won) + 8;
        if (alpha < 1f) return;
        int textL = width / 2 - 126, textR = width / 2 + 126;
        result(s, msg(s, "results.zones_cleared"), run.stagesCleared, textL, textR, y);
        result(s, msg(s, "results.badniks"), run.kills, textL, textR, y + line);
        result(s, msg(s, "results.best_combo"), run.bestCombo, textL, textR, y + 2 * line);
        Text.menu(s, msg(s, "results.time"), textL, y + 3 * line + 4, Text.YELLOW, 1f);
        Text.hudNumber(s, clock(run.frames), textR, y + 3 * line, 1f);
        y += 4 * line + 6;
        // The ring bank: what this run added, in the HUD's own RINGS lettering.
        Text.hudLabel(s, "RINGS", textL, y, false);
        Text.hudNumber(s, Integer.toString(stage.bankedThisRun), textR, y, 1f);
        y += shaped ? 24 : 20;
        Text.menuRight(s, msg(s, "gameover.bank_total", Map.of("total", profile.bank)), textR, y, Text.WHITE, 1f);
        y += letters.rows;
        String note = stage.newUnlocks != 0 ? msg(s, "gameover.new_unlocks", Map.of("items", unlockList(s, stage.newUnlocks)))
                : run.rules != 0 ? msg(s, "gameover.rules_bonus", Map.of("bonus", Rules.totalBonus(run.rules))) : "";
        Text.menuCentred(s, Text.menuFit(s, note, panelW - 24), y, stage.newUnlocks != 0 ? Text.YELLOW : Text.RED, 1f);
        if (stage.phaseFrames < 60) return;
        String[] options = {msg(s, "gameover.try_again"), msg(s, "gameover.title")};
        int optY = top + panelH + 4 + letters.above;
        int maxOptW = Math.max(Text.menuWidth(s, options[0]), Text.menuWidth(s, options[1]));
        int optW = Math.min(width - 20, Math.max(120, maxOptW + 24)), optL = (width - optW) / 2;
        int optStep = letters.rows;
        panel(s, optL, optY - letters.above - 2, optW, optStep * 2 + 6, 1f);
        for (int i = 0; i < options.length; i++) {
            boolean selected = stage.menuIndex == i;
            Text.menuCentred(s, options[i], optY + i * optStep, selected ? Text.YELLOW : Text.WHITE, 1f);
        }
    }
}
