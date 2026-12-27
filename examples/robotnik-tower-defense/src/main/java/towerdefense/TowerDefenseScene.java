package towerdefense;

import com.openggf.mods.ModMessages;
import com.openggf.mods.scene.*;
import towerdefense.art.RomArt;
import towerdefense.core.*;
import towerdefense.ui.BattleView;
import towerdefense.ui.PixelFont;
import com.openggf.mods.ui.FocusRegions;
import java.util.List;
import java.util.Map;

/** Input and scene lifecycle; the rules core remains engine-independent. */
public final class TowerDefenseScene implements ModScene, DebuggableScene {
    private final Catalog.Prepared definitions = new Catalog.Prepared();
    private final byte[] fontBytes;
    private BattleView view;
    private Battlefield battle;
    private Records records = new Records(0, 0, 0);
    private String screen = "TITLE", returnScreen = "TITLE", focus = "GRID", message = "";
    private Map<String, ?> messageArgs = Map.of();
    private int ticks, site, kind, action, cursor, helpPage, helpPages = 2, messageTicks;
    private boolean paused, recorded, debugRun;
    private boolean recordsDirty, recordsWritable = true;
    private String saveNotice = "";
    private int nextSaveTick;
    private enum LoadDisposition { ABSENT, VALID, INCOMPATIBLE, CORRUPT }
    private LoadDisposition recordsLoad = LoadDisposition.ABSENT;
    private final FocusRegions titleRegions = new FocusRegions();

    public TowerDefenseScene(byte[] fontBytes) { this.fontBytes = fontBytes.clone(); }
    public Battlefield battlefield() { return battle; }
    public String screen() { return screen; }
    public boolean paused() { return paused; }

    @Override public void enter(SceneContext ctx) {
        loadRecords(ctx);
        view = new BattleView(new PixelFont(fontBytes), new RomArt(ctx.art().rom()), definitions);
        ctx.audio().playMusic(0x2F); // S3K Data Select
    }

    @Override public void update(SceneContext ctx) {
        if (!paused && !screen.equals("HELP")) ticks++;
        if (recordsDirty && ticks >= nextSaveTick) saveRecords(ctx);
        if (messageTicks > 0 && --messageTicks == 0) { message = ""; messageArgs = Map.of(); }
        switch (screen) {
            case "TITLE" -> titleInput(ctx);
            case "HELP" -> {
                if (left(ctx) || ctx.mouse().wheel() < 0) helpPage = Math.floorMod(helpPage - 1, Math.max(1, helpPages));
                if (right(ctx) || ctx.mouse().wheel() > 0) helpPage = Math.floorMod(helpPage + 1, Math.max(1, helpPages));
                if (accept(ctx) || back(ctx) || ctx.mouse().rightPressed() || ctx.keyPressed(SceneKeys.H)
                        || ctx.mouse().leftPressed() && ctx.mouse().over(16, 197, 368, 16)) screen = returnScreen;
            }
            case "BATTLE" -> battleInput(ctx);
            case "RESULT" -> {
                record(ctx);
                if (back(ctx) || ctx.mouse().rightPressed()) title(ctx);
                else if (accept(ctx) || ctx.mouse().leftPressed() && ctx.mouse().over(46, 176, 308, 16)) newGame(ctx);
            }
            default -> throw new IllegalStateException("Unknown screen " + screen);
        }
    }

    private void titleInput(SceneContext ctx) {
        int menuW = view.titleMenuWidth(), menuX = 200 - menuW / 2;
        titleRegions.replace(List.of(new FocusRegions.Region("0", menuX, 139, menuW, 18, true),
                new FocusRegions.Region("1", menuX, 162, menuW, 14, true),
                new FocusRegions.Region("2", menuX, 181, menuW, 14, true)));
        titleRegions.focus(Integer.toString(cursor));
        if (up(ctx)) cursor = Integer.parseInt(titleRegions.move(FocusRegions.Direction.PREVIOUS));
        if (down(ctx)) cursor = Integer.parseInt(titleRegions.move(FocusRegions.Direction.NEXT));
        int picked = accept(ctx) ? cursor : -1;
        String hit = ctx.mouse().inside() ? titleRegions.hit(ctx.mouse().x(), ctx.mouse().y()) : null;
        if (hit != null && ctx.mouse().lastInputWasMouse()) cursor = Integer.parseInt(hit);
        if (hit != null && ctx.mouse().leftPressed()) picked = Integer.parseInt(hit);
        if (back(ctx)) { ctx.exitToMasterTitle(); return; }
        switch (picked) {
            case 0 -> newGame(ctx);
            case 1 -> help("TITLE");
            case 2 -> ctx.exitToGameTitle();
            default -> { }
        }
    }

    private void newGame(SceneContext ctx) {
        saveRecords(ctx);
        battle = new Battlefield(definitions);
        site = kind = action = cursor = 0;
        focus = "GRID";
        screen = "BATTLE";
        paused = recorded = debugRun = false;
        message = "msg.pick_empty_site";
        messageArgs = Map.of();
        messageTicks = 360;
        ctx.audio().playMusic(0x0D); // Launch Base Act 1
    }

    private void title(SceneContext ctx) {
        screen = "TITLE";
        paused = false;
        cursor = 0;
        ctx.audio().playMusic(0x2F);
    }

    private void help(String from) { returnScreen = from; screen = "HELP"; helpPage = 0; }

    private void battleInput(SceneContext ctx) {
        if (battle.finished()) {
            screen = "RESULT";
            record(ctx);
            ctx.audio().playMusic(battle.phase().equals(Battlefield.WON) ? 0x29 : 0x27);
            return;
        }
        boolean pausePressed = ctx.keyPressed(SceneKeys.P) || ctx.buttonPressed(SceneButtons.START);
        if (paused) {
            if (pausePressed || back(ctx)) { paused = false; return; }
            if (up(ctx)) cursor = (cursor + 2) % 3;
            if (down(ctx)) cursor = (cursor + 1) % 3;
            int picked = accept(ctx) ? cursor : -1;
            for (int i = 0; i < 3; i++) {
                if (ctx.mouse().lastInputWasMouse() && ctx.mouse().over(112, 97 + i * 20, 176, 15)) cursor = i;
                if (ctx.mouse().leftPressed() && ctx.mouse().over(112, 97 + i * 20, 176, 15)) picked = i;
            }
            switch (picked) {
                case 0 -> paused = false;
                case 1 -> { record(ctx); newGame(ctx); }
                case 2 -> { record(ctx); title(ctx); }
                default -> { }
            }
            return;
        }
        // Backspace is the stock Start binding as well as this scene's cancel key.
        // Consume a selection cancel before considering Start, so one key has one action.
        if ((back(ctx) || ctx.mouse().rightPressed()) && !focus.equals("GRID")) {
            focus = "GRID";
            return;
        }
        if (pausePressed) { paused = true; cursor = 0; return; }
        if (back(ctx) || ctx.mouse().rightPressed()) {
            if (!focus.equals("GRID")) focus = "GRID";
            else { paused = true; cursor = 0; }
            return;
        }
        if (ctx.keyPressed(SceneKeys.H)) { help("BATTLE"); return; }
        for (int i = 0; i < 6; i++) {
            if (ctx.keyPressed(SceneKeys.DIGIT_1 + i)) { kind = i; focus = "SHOP"; }
        }
        if (ctx.keyPressed(SceneKeys.U)) perform(ctx, 0);
        if (ctx.keyPressed(SceneKeys.X)) perform(ctx, 1);
        if (ctx.keyPressed(SceneKeys.R)) perform(ctx, 2);
        if (ctx.keyPressed(SceneKeys.F)) perform(ctx, 3);
        if (ctx.keyPressed(SceneKeys.E)) perform(ctx, 4);
        navigation(ctx);
        mouseInput(ctx);
        boolean shortcut = ctx.keyPressed(SceneKeys.U) || ctx.keyPressed(SceneKeys.X)
                || ctx.keyPressed(SceneKeys.R) || ctx.keyPressed(SceneKeys.F) || ctx.keyPressed(SceneKeys.E);
        for (int i = 0; i < 6; i++) shortcut |= ctx.keyPressed(SceneKeys.DIGIT_1 + i);
        if (accept(ctx) && !shortcut && !ctx.mouse().leftPressed()) {
            switch (focus) {
                case "SHOP" -> {
                    boolean ok = battle.build(site, kind);
                    outcome(ctx, ok, "msg.built." + kind, Map.of(),
                            battle.tower(site) != null ? "msg.site_occupied" : "msg.not_enough_scrap", Map.of());
                    if (ok) focus = "GRID";
                }
                case "ACTIONS" -> perform(ctx, action);
                default -> {
                    focus = battle.tower(site) == null ? "SHOP" : "ACTIONS";
                    action = 0;
                }
            }
        }
        if (!screen.equals("BATTLE")) return;
        String before = battle.phase();
        int shots = battle.shots(), hp = battle.doorHp(), kills = battle.kills();
        battle.update();
        if (battle.shots() > shots && ticks % 9 == 0) ctx.audio().playSfx(0x6E); // boss hit
        if (battle.kills() > kills && ticks % 7 == 0) ctx.audio().playSfx(0x33); // recovered scrap
        if (battle.doorHp() < hp) ctx.audio().playSfx(0x9E); // metal clank
        if (!before.equals(battle.phase())) {
            if (battle.phase().equals(Battlefield.PREP)) {
                if (!debugRun) {
                    records = records.completed(battle.score(), battle.wave(), false);
                    recordsDirty = true;
                    saveRecords(ctx);
                }
                outcome(ctx, true, "msg.wave_clear", Map.of(), "", Map.of());
            } else if (battle.finished()) {
                screen = "RESULT";
                record(ctx);
                ctx.audio().playMusic(battle.phase().equals(Battlefield.WON) ? 0x29 : 0x27);
            }
        }
    }

    private void navigation(SceneContext ctx) {
        switch (focus) {
            case "SHOP" -> {
                if (left(ctx)) kind = (kind + 5) % 6;
                if (right(ctx)) kind = (kind + 1) % 6;
                if (up(ctx) || down(ctx)) focus = "GRID";
            }
            case "ACTIONS" -> {
                if (left(ctx)) action = (action + 5) % 6;
                if (right(ctx)) action = (action + 1) % 6;
                if (up(ctx) || down(ctx)) focus = "GRID";
            }
            default -> {
                if (left(ctx)) site = site / 5 * 5 + (site % 5 + 4) % 5;
                if (right(ctx)) site = site / 5 * 5 + (site % 5 + 1) % 5;
                if (up(ctx)) { if (site < 5) site += 5; else focus = "SHOP"; }
                if (down(ctx)) { if (site >= 5) site -= 5; else { focus = "ACTIONS"; action = 0; } }
            }
        }
    }

    private void mouseInput(SceneContext ctx) {
        SceneMouse mouse = ctx.mouse();
        if (!mouse.leftPressed()) return;
        boolean compact = view == null || view.compactBottomBar(ctx.messages());
        int cardY = view == null ? 186 : view.shopCardY(compact);
        int cardH = view == null ? 27 : view.shopCardH(compact);
        int actY = view == null ? 215 : view.actionBarY(compact);
        int actH = view == null ? 9 : view.actionBarH(compact);
        for (int i = 0; i < 6; i++) {
            if (mouse.over(3 + i * 51, cardY, 49, cardH)) { kind = i; focus = "SHOP"; return; }
        }
        for (int i = 0; i < Battlefield.SITES; i++) {
            if (mouse.over(Battlefield.siteX(i) - 18, Battlefield.siteY(i) - 35, 36, 39)) {
                site = i;
                if (focus.equals("SHOP") && battle.tower(site) == null) {
                    boolean ok = battle.build(site, kind);
                    outcome(ctx, ok, "msg.built." + kind, Map.of(),
                            battle.tower(site) != null ? "msg.site_occupied" : "msg.not_enough_scrap", Map.of());
                    if (!ok) return;
                } else if (battle.tower(site) == null) {
                    focus = "SHOP";
                    return;
                }
                focus = "GRID";
                return;
            }
        }
        if (mouse.over(312, cardY, 85, cardH)) { perform(ctx, 4); return; }
        if (mouse.y() >= actY && mouse.inside()) {
            int[] xs = view == null ? new int[]{3, 54, 133, 188, 270}
                    : new int[]{view.actionSlotX(compact, 0), view.actionSlotX(compact, 1),
                            view.actionSlotX(compact, 2), view.actionSlotX(compact, 3), view.actionSlotX(compact, 4)};
            int[] ws = view == null ? new int[]{44, 74, 50, 77, 127}
                    : new int[]{view.actionSlotW(compact, 0), view.actionSlotW(compact, 1),
                            view.actionSlotW(compact, 2), view.actionSlotW(compact, 3), view.actionSlotW(compact, 4)};
            if (mouse.over(xs[0], actY, ws[0], actH)) perform(ctx, 5);
            else if (mouse.over(xs[1], actY, ws[1], actH)) perform(ctx, 0);
            else if (mouse.over(xs[2], actY, ws[2], actH)) perform(ctx, 1);
            else if (mouse.over(xs[3], actY, ws[3], actH)) perform(ctx, 2);
            else if (mouse.over(xs[4], actY, ws[4], actH)) perform(ctx, 3);
        }
    }

    private void perform(SceneContext ctx, int action) {
        switch (action) {
            case 0 -> {
                int cost = battle.upgradeCost(site);
                outcome(ctx, battle.upgrade(site), "msg.upgraded", Map.of("cost", cost),
                        battle.tower(site) == null ? "msg.select_tower" : cost == 0 ? "msg.already_lv3" : "msg.upgrade_costs",
                        cost > 0 ? Map.of("cost", cost) : Map.of());
            }
            case 1 -> {
                int refund = battle.sellValue(site);
                outcome(ctx, battle.sell(site), "msg.sold", Map.of("refund", refund), "msg.select_tower", Map.of());
            }
            case 2 -> outcome(ctx, battle.repair(), "msg.repaired", Map.of(), "msg.repair_rules", Map.of());
            case 3 -> outcome(ctx, battle.bomb(), "msg.bomb_fired", Map.of(), "msg.bomb_rules", Map.of());
            case 4 -> {
                if (battle.startWave()) {
                    focus = "GRID";
                    outcome(ctx, true, "wave." + battle.wave() + ".name", Map.of(), "", Map.of());
                    ctx.audio().playSfx(0x86); // Launch Base alarm
                    if (battle.wave() == 15) ctx.audio().playMusic(0x19); // boss theme for general strike
                }
            }
            case 5 -> help("BATTLE");
            default -> { }
        }
    }

    private void outcome(SceneContext ctx, boolean ok, String success, Map<String, ?> successArgs,
                         String failure, Map<String, ?> failureArgs) {
        message = ok ? success : failure;
        messageArgs = ok ? successArgs : failureArgs;
        messageTicks = ok ? 160 : 220;
        ctx.audio().playSfx(ok ? 0x5B : 0xB2); // switch / error
    }

    private void loadRecords(SceneContext ctx) {
        try {
            var input = ctx.storage().read("records.txt");
            if (input.isEmpty() && !ctx.storage().list().contains("records.txt")) return;
            var decoded = Records.decode(input.orElse(""));
            recordsWritable = decoded.isPresent();
            records = decoded.orElse(new Records(0, 0, 0));
            recordsLoad = recordsWritable ? LoadDisposition.VALID
                    : input.orElse("").startsWith("version=") ? LoadDisposition.INCOMPATIBLE : LoadDisposition.CORRUPT;
        } catch (RuntimeException unreadable) { recordsWritable = false; recordsLoad = LoadDisposition.CORRUPT; }
        if (!recordsWritable) saveNotice = "save.preserved_visit";
    }

    private void record(SceneContext ctx) {
        if (!recorded && battle != null && !debugRun) {
            records = records.completed(battle.score(), battle.wave(), battle.phase().equals(Battlefield.WON));
            recorded = true; // Count the campaign once, independently of publication.
            recordsDirty = true;
            saveRecords(ctx);
        }
    }

    private void saveRecords(SceneContext ctx) {
        if (!recordsDirty || !recordsWritable) return;
        boolean written;
        try { written = ctx.storage().write("records.txt", records.encode()); }
        catch (RuntimeException unavailable) { written = false; }
        recordsDirty = !written;
        nextSaveTick = ticks + 60;
        saveNotice = written ? "" : "save.retrying";
        if (!written) { message = saveNotice; messageArgs = Map.of(); messageTicks = 120; }
    }

    @Override public void draw(SceneContext ctx, SceneCanvas canvas) {
        ModMessages messages = ctx.messages();
        String resolvedMessage = message.isEmpty() ? ""
                : messages == null ? message
                : messageArgs.isEmpty() ? messages.text(message) : messages.text(message, messageArgs);
        switch (screen) {
            case "TITLE" -> view.title(canvas, records, cursor, ticks, messages);
            case "HELP" -> helpPages = view.help(canvas, ticks, helpPage, messages);
            case "BATTLE" -> {
                view.battlefield(canvas, battle, ticks, site, kind, focus, action, ctx.mouse(), resolvedMessage, messages);
                if (paused) view.pause(canvas, cursor, messages);
            }
            case "RESULT" -> view.result(canvas, battle, ticks, messages);
            default -> { }
        }
        if (!saveNotice.isEmpty()) {
            String notice = messages != null ? messages.text(saveNotice) : saveNotice;
            canvas.text(notice, 8, Math.min(210, canvas.height() - canvas.textHeight(notice)), 0xFFFFDA24);
        }
    }

    @Override public void exit(SceneContext ctx) { record(ctx); saveRecords(ctx); }

    /** Debug/capture jumps replay normal rules; demonstration runs never update saved records. */
    @Override public boolean debugJump(String command) {
        try {
            if (command.equals("title")) { screen = "TITLE"; cursor = 0; paused = false; return true; }
            if (command.equals("help")) { if (!screen.equals("HELP")) help(screen); return true; }
            if (command.equals("win")) battle = CampaignDemo.toWave(16, definitions);
            else if (command.equals("lose")) {
                battle = new Battlefield(definitions); battle.startWave();
                for (int i = 0; i < 20000 && !battle.finished(); i++) battle.update();
            } else if (command.startsWith("wave:")) {
                int number = Integer.parseInt(command.substring(5));
                if (number < 1 || number > Catalog.WAVES) return false;
                battle = CampaignDemo.toWave(number, definitions);
            } else return false;
            screen = "BATTLE";
            focus = "GRID";
            site = kind = action = cursor = 0;
            paused = recorded = false;
            debugRun = true;
            message = ""; messageTicks = 0;
            return true;
        } catch (NumberFormatException e) { return false; }
    }

    private boolean accept(SceneContext c) {
        return c.buttonPressed(SceneButtons.A | SceneButtons.C) || c.keyPressed(SceneKeys.ENTER) || c.keyPressed(SceneKeys.SPACE);
    }
    private boolean back(SceneContext c) { return c.buttonPressed(SceneButtons.B) || c.keyPressed(SceneKeys.BACKSPACE); }
    private boolean left(SceneContext c) { return c.buttonRepeated(SceneButtons.LEFT); }
    private boolean right(SceneContext c) { return c.buttonRepeated(SceneButtons.RIGHT); }
    private boolean up(SceneContext c) { return c.buttonRepeated(SceneButtons.UP); }
    private boolean down(SceneContext c) { return c.buttonRepeated(SceneButtons.DOWN); }
}
