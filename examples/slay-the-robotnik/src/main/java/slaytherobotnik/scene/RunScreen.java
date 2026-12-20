package slaytherobotnik.scene;

import com.openggf.mods.scene.SceneCanvas;
import com.openggf.mods.scene.SceneDraw;
import com.openggf.mods.scene.SceneSprite;
import java.util.List;
import java.util.Map;
import slaytherobotnik.core.ActDef;
import slaytherobotnik.core.Msg;
import slaytherobotnik.core.PotionDef;
import slaytherobotnik.core.Relic;
import slaytherobotnik.core.RunState;
import slaytherobotnik.core.TextKeys;
import slaytherobotnik.run.CombatRoom;
import slaytherobotnik.run.EventRoom;
import slaytherobotnik.run.GameOverRoom;
import slaytherobotnik.run.MapRoom;
import slaytherobotnik.run.RestRoom;
import slaytherobotnik.run.RewardRoom;
import slaytherobotnik.run.Room;
import slaytherobotnik.run.Run;
import slaytherobotnik.run.ShopRoom;
import slaytherobotnik.run.StartRoom;
import slaytherobotnik.run.TreasureRoom;
import slaytherobotnik.run.VictoryRoom;
import slaytherobotnik.ui.Colors;
import slaytherobotnik.ui.Gfx;
import slaytherobotnik.ui.SmallFont;

/**
 * Everything during a run: draws the room the {@link Run} is in (map, fight, shop...) with
 * the top bar and relic bar above it, and the deck viewer or a deck choice on top.
 */
final class RunScreen implements Screen {
    static final int TOP_BAR = 20;
    static final int RELIC_BAR = 14;
    static final int HUD_HEIGHT = TOP_BAR + RELIC_BAR;

    /** One room's presentation. */
    interface RoomView {
        void update(Shell shell, RunScreen screen);

        void draw(Shell shell, RunScreen screen, SceneCanvas c);

        /** Rooms that fill the screen (the Tornado flight, game over) hide the HUD. */
        default boolean showsHud() {
            return true;
        }
    }

    CardRenderer cards;
    private Room shownRoom;
    /** Room changes dip through black: frames left of the old room fading out, and of the new one fading in. */
    private static final int ROOM_OUT_TICKS = 10;
    private static final int ROOM_IN_TICKS = 14;
    private int roomOut;
    private int roomIn;
    /** Rewards and purchases flying to the HUD, and the ring count it shows (rolling to the real one). */
    private final Flyers flyers = new Flyers();
    private float shownRings = -1;
    private int ringHold;
    private RoomView view;
    private DeckChoiceView choiceView;
    private DeckViewer deckViewer;
    private MapView mapPeek;
    private String tooltipTitle;
    private String tooltipBody;
    private int tooltipX;
    private int tooltipY;
    private boolean tooltipAbove;

    @Override
    public void enter(Shell shell) {
        cards = new CardRenderer(shell);
    }

    Run run(Shell shell) {
        return shell.run;
    }

    @Override
    public void update(Shell shell) {
        Run run = shell.run;
        flyers.update(shell);
        rollRings(run.state().rings());
        if (run.room() != shownRoom) {
            // The old room holds still while it fades out; the first room appears under the shell's fade.
            if (view != null && roomOut == 0) {
                roomOut = ROOM_OUT_TICKS;
            }
            if (roomOut > 0 && --roomOut > 0) {
                tooltipTitle = null;
                return;
            }
            boolean first = view == null;
            shownRoom = run.room();
            view = createView(shell, shownRoom);
            playRoomMusic(shell, shownRoom);
            shell.in.consume();
            roomIn = first ? 0 : ROOM_IN_TICKS;
        }
        if (roomIn > 0) {
            roomIn--;
        }
        tooltipTitle = null;
        if (run.deckChoice() != null) {
            if (choiceView == null || choiceView.choice() != run.deckChoice()) {
                choiceView = new DeckChoiceView(run.deckChoice());
                shell.in.consume();
            }
            choiceView.update(shell, this);
            return;
        }
        choiceView = null;
        if (deckViewer != null) {
            deckViewer.update(shell, this);
            if (deckViewer.closed()) {
                deckViewer = null;
            }
            return;
        }
        if (mapPeek != null) {
            mapPeek.update(shell, this);
            if (shell.in.back || shell.in.map || shell.in.mouse.rightPressed()) {
                mapPeek = null;
                shell.sfx(Sounds.SFX_SWITCH);
            }
            return;
        }
        if (view.showsHud() && hudInput(shell)) {
            return;
        }
        view.update(shell, this);
    }

    /** Top-bar clicks and hotkeys; returns true when the input was used. */
    private boolean hudInput(Shell shell) {
        var in = shell.in;
        boolean onMap = shownRoom instanceof MapRoom;
        int w = shell.width();
        if (in.deck || (in.mouse.leftPressed() && in.mouse.over(w - 46, 1, 20, 12))) {
            openDeck(shell, Msg.of("deck.title.your_deck"), shell.run.state().deck());
            return true;
        }
        if (!onMap && (in.map || (in.mouse.leftPressed() && in.mouse.over(w - 24, 1, 20, 12)))) {
            mapPeek = new MapView(true);
            shell.sfx(Sounds.SFX_SWITCH);
            return true;
        }
        return false;
    }

    void openDeck(Shell shell, Msg title, List<slaytherobotnik.core.Card> cardsToShow) {
        deckViewer = new DeckViewer(title, cardsToShow);
        shell.sfx(Sounds.SFX_SWITCH);
    }

    private RoomView createView(Shell shell, Room room) {
        return switch (room) {
            case StartRoom start -> new StartView(start);
            case MapRoom map -> new MapView(false);
            case CombatRoom combat -> new CombatView(shell, combat);
            case RewardRoom rewards -> new RewardView(rewards);
            case EventRoom event -> new EventView(event);
            case ShopRoom shop -> new ShopView(shop);
            case RestRoom rest -> new RestView(rest);
            case TreasureRoom treasure -> new TreasureView(treasure);
            case GameOverRoom over -> new EndView(shell, over.killedById(), over.killedBy(), over.score(), false);
            case VictoryRoom win -> new EndView(shell, null, null, win.score(), true);
        };
    }

    private void playRoomMusic(Shell shell, Room room) {
        ActDef act = shell.run.act();
        switch (room) {
            case StartRoom s -> shell.music(Sounds.MUSIC_TORNADO);
            case CombatRoom c -> {
                switch (c.roomType()) {
                    case "Boss" -> shell.music(shell.run.state().act() >= shell.catalog.actCount()
                            ? Sounds.MUSIC_FINAL_BOSS : act.bossMusic());
                    case "Elite" -> shell.music(act.eliteMusic());
                    default -> shell.music(act.mapMusic());
                }
            }
            case ShopRoom s -> shell.music(Sounds.MUSIC_SHOP);
            case RestRoom r -> shell.music(Sounds.MUSIC_REST);
            case GameOverRoom g -> shell.music(Sounds.MUSIC_GAME_OVER);
            case VictoryRoom v -> shell.music(Sounds.MUSIC_CREDITS);
            case RewardRoom r -> { }
            default -> shell.music(act.mapMusic());
        }
    }

    /** Shows a tooltip this frame (views call this while drawing). */
    void tooltip(String title, String body, int x, int y) {
        tooltipTitle = title;
        tooltipBody = body;
        tooltipX = x;
        tooltipY = y;
        tooltipAbove = false;
    }

    /** Shows a tooltip this frame with its bottom edge just above {@code bottom}, for things low on the screen. */
    /**
     * The HUD's ring count rolls towards the real one, a few rings a frame like the games' tally;
     * it waits while claimed rings are still flying in.
     */
    private void rollRings(int rings) {
        if (shownRings < 0) {
            shownRings = rings;
        }
        if (ringHold > 0) {
            ringHold--;
            return;
        }
        float diff = rings - shownRings;
        if (Math.abs(diff) < 0.5f) {
            shownRings = rings;
            return;
        }
        float step = Math.max(1f, Math.abs(diff) / 12f);
        shownRings += Math.signum(diff) * Math.min(Math.abs(diff), step);
    }

    /**
     * HUD row geometry: x of the HP digits, the ring icon, the ring digits, the first monitor
     * slot, and the right edge the ring count aligns to (room for three digits, more when held).
     */
    private static int[] hudColumns(Shell shell) {
        RunState s = shell.run.state();
        int hpX = 2 + 16 + 3;
        int hpWidth = 8 * Integer.toString(s.maxHp()).length() + shell.font.width("/" + s.maxHp()) + 2;
        int ringsX = hpX + hpWidth + 10;
        int ringDigitsX = ringsX + 16;
        int ringDigitsEnd = ringDigitsX + 8 * Math.max(3, Integer.toString(s.rings()).length());
        int potionX = ringDigitsEnd + 10;
        return new int[] {hpX, ringsX, ringDigitsX, potionX, ringDigitsEnd};
    }

    /** Where flying rings land: on the HUD's ring, less the flyer's half-size. */
    private int ringIconX(Shell shell) {
        return hudColumns(shell)[1] + 1;
    }

    /** Sends {@code count} rings from a point to the ring counter, which waits for them. */
    void flyRings(Shell shell, float fromX, float fromY, int count) {
        int tx = ringIconX(shell) + 6;
        for (int i = 0; i < count; i++) {
            flyers.add((c, x, y, scale) -> HudIcons.ring(shell, c, Math.round(x - 6 * scale),
                    Math.round(y - 6 * scale), Math.max(4, Math.round(12 * scale)), shell.ticks),
                    fromX + (i % 3 - 1) * 6, fromY + (i / 3) * 4, tx, 10, 1.2f, 1f, i * 3, 26, Sounds.SFX_RING);
        }
        ringHold = (count - 1) * 3 + 26;
    }

    /** Sends a card from a point into the deck icon. */
    void flyCard(Shell shell, slaytherobotnik.core.Card card, float fromX, float fromY) {
        flyers.add((c, x, y, scale) -> cards.drawMini(c, card, x, y, scale), fromX, fromY, shell.width() - 40, 10,
                1f, 0.2f, 0, 30, Sounds.SFX_SWITCH);
    }

    /** Sends a monitor from a point into potion slot {@code slot}. */
    void flyPotion(Shell shell, PotionDef potion, int slot, float fromX, float fromY) {
        int px = potionSlotX(shell, slot);
        flyers.add((c, x, y, scale) -> {
            int size = Math.max(4, Math.round(12 * scale));
            HudIcons.potion(shell, c, potion, Math.round(x - size / 2f), Math.round(y - size / 2f), size);
        }, fromX, fromY, px + 6, 10, 2f, 1f, 0, 28, Sounds.SFX_SWITCH);
    }

    /** Sends a relic from a point into relic-bar slot {@code slot}. */
    void flyRelic(Shell shell, Relic relic, int slot, float fromX, float fromY) {
        flyers.add((c, x, y, scale) -> {
            int size = Math.max(4, Math.round(12 * scale));
            HudIcons.relic(shell, c, relic, Math.round(x - size / 2f), Math.round(y - size / 2f), size);
        }, fromX, fromY, 4 + slot * 14 + 6, TOP_BAR + 7, 2f, 1f, 0, 30, Sounds.SFX_SUPER_EMERALD);
    }

    void tooltipAbove(String title, String body, int x, int bottom) {
        tooltip(title, body, x, bottom);
        tooltipAbove = true;
    }

    @Override
    public void draw(Shell shell, SceneCanvas c) {
        if (view == null) {
            return;
        }
        if (view.showsHud()) {
            // Tips placed while the room draws keep off the HUD row drawn over it afterwards.
            shell.keepClear(0, 0, shell.width(), TOP_BAR, 10);
        }
        view.draw(shell, this, c);
        if (view.showsHud()) {
            drawHud(shell, c);
        }
        if (mapPeek != null) {
            mapPeek.draw(shell, this, c);
        }
        if (deckViewer != null) {
            deckViewer.draw(shell, this, c);
        }
        if (choiceView != null && shell.run.deckChoice() != null) {
            choiceView.draw(shell, this, c);
        }
        if (tooltipTitle != null) {
            drawTooltip(shell, c);
        }
        flyers.draw(c);
        float dark = roomOut > 0 ? 1f - roomOut / (float) ROOM_OUT_TICKS
                : roomIn > 0 ? roomIn / (float) ROOM_IN_TICKS : 0f;
        if (dark > 0f) {
            c.fill(0, 0, shell.width(), shell.height(), Colors.alpha(Colors.BLACK, dark));
        }
    }

    // ------------------------------------------------------------------ HUD

    /**
     * The HUD: a navy bar in the level select's colours carrying Sonic 3 &amp; Knuckles' own HUD
     * pieces. The hero's life icon and HP in the HUD's counter digits, the bar's lower edge under
     * them filling red as an HP meter; a spinning ring and the ring count; the item-monitor
     * sockets; then the floor (level-select label, HUD digits) and the deck and map buttons.
     * Relics sit in a tray under the bar.
     */
    private void drawHud(Shell shell, SceneCanvas c) {
        RunState s = shell.run.state();
        int w = shell.width();
        SmallFont f = shell.font;
        var text = shell.text();
        var mouse = shell.in.mouse;
        int[] col = hudColumns(shell);
        HudArt.bar(c, w, TOP_BAR);
        // One centre line for the whole row, in the bar's rows 0-15 above the HP meter: the HUD
        // digits' bodies fill rows 3-12 (their shadow 13), so 14-pixel items sit on rows 1-14,
        // the ring's 16-pixel frame on 0-15, and smaller lettering shares the digits' baseline.
        int y = 1;
        int digitsY = 2;
        // Life icon and HP, with the bar's edge under them as the HP meter.
        String heroId = s.character().id();
        SceneSprite face = shell.art.romFrame("life_icon_" + heroId, 2);
        if (face != null) {
            Poses.centre(c, face, 11, y + 12, SceneDraw.plain()); // its screen box on rows 1-14
        }
        String hero = s.character().name();
        if (mouse.over(2, 0, 20, TOP_BAR)) {
            tooltip(hero, shell.tr("hud.hero.tip", Map.of(
                    "blurb", shell.tr(TextKeys.heroBlurb(heroId)),
                    "stat", shell.tr(TextKeys.heroStat(heroId)))), 4, HUD_HEIGHT + 2);
        }
        String hp = Integer.toString(Math.max(0, s.hp()));
        boolean low = s.hp() * 3 < s.maxHp();
        int x = col[0];
        if (text != null) {
            text.hudDigits(c, hp, x, digitsY, low && (shell.ticks / 16) % 2 == 0);
            x += text.hudDigitsWidth(hp);
        } else {
            f.drawShadowed(c, hp, x, digitsY + 4, low ? Colors.TEXT_BAD : Colors.TEXT);
            x += f.width(c, hp);
        }
        f.drawOutlined(c, "/" + s.maxHp(), x + 1, digitsY + 6, Colors.STEEL_LIGHT, 1);
        int hpEnd = col[1] - 6;
        HudArt.meter(c, 2, TOP_BAR - 3, hpEnd - 2, s.maxHp() <= 0 ? 0f : s.hp() / (float) s.maxHp(),
                low ? 0xFFFC4848 : 0xFFDA2424);
        HudArt.divider(c, hpEnd + 1, TOP_BAR);
        if (mouse.over(col[0], 0, col[1] - col[0] - 4, TOP_BAR)) {
            tooltip(shell.tr("hud.hp.title", Map.of("hp", s.hp(), "maxHp", s.maxHp())),
                    shell.tr("hud.hp.body"), col[0], HUD_HEIGHT + 2);
        }
        // Rings: the ROM ring spinning beside the HUD's count, which flashes red at zero as the
        // game's RINGS label does. The count is right-aligned in its three-digit column, as the
        // game's own counters are, so a small count leaves a gap after the ring.
        HudIcons.ring(shell, c, col[1] - 1, 0, 16, shell.ticks);
        String ringText = Integer.toString(shownRings < 0 ? s.rings() : Math.round(shownRings));
        boolean noRings = s.rings() == 0 && (shell.ticks / 8) % 2 == 0;
        if (text != null) {
            int rx = Math.max(col[2], col[4] - text.hudDigitsWidth(ringText));
            text.hudDigits(c, ringText, rx, digitsY, noRings);
        } else {
            int rx = Math.max(col[2], col[4] - f.width(c, ringText));
            f.drawShadowed(c, ringText, rx, digitsY + 4, noRings ? Colors.TEXT_BAD : Colors.RING);
        }
        HudArt.divider(c, col[3] - 6, TOP_BAR);
        if (mouse.over(col[1], 0, col[3] - col[1] - 4, TOP_BAR)) {
            tooltip(shell.tr("hud.rings.title"), shell.tr("hud.rings.body"), col[1], HUD_HEIGHT + 2);
        }
        // Item monitors, in sockets.
        for (int i = 0; i < s.potionSlots(); i++) {
            int px = potionSlotX(shell, i);
            PotionDef potion = s.potionAt(i);
            if (potion == null) {
                HudArt.socket(c, px, y, 14);
            } else {
                HudIcons.potion(shell, c, potion, px, y, 14);
            }
            if (shell.in.mouse.over(px, 0, 14, TOP_BAR)) {
                if (potion != null) {
                    tooltip(shell.tr(potion.nameMsg()), shell.tr(potion.describeMsg(s.potionPotency(potion))),
                            px, HUD_HEIGHT + 2);
                } else {
                    tooltip(shell.tr("hud.empty_monitor.title"), shell.tr("hud.empty_monitor.body"),
                            px, HUD_HEIGHT + 2);
                }
            }
        }
        // Right side: floor, deck, map.
        String floorLabel = shell.tr("hud.floor");
        String floor = Integer.toString(Math.max(0, s.floor()));
        int floorDigitsW = text != null ? text.hudDigitsWidth(floor) : f.width(c, floor);
        int labelW = TitleWords.labelWidth(shell, c, floorLabel);
        int floorX = w - 54 - floorDigitsW;
        int whereX = floorX - 4 - labelW;
        int labelY = f.ownFont(floorLabel) ? digitsY + 4 : Math.max(1, (TOP_BAR - f.height(c, floorLabel)) / 2);
        TitleWords.label(shell, c, floorLabel, whereX, labelY, slaytherobotnik.ui.Lettering.Tone.YELLOW, Colors.GOLD);
        if (text != null) {
            text.hudDigits(c, floor, floorX, digitsY, false);
        } else {
            f.drawShadowed(c, floor, floorX, digitsY + 4, Colors.TEXT);
        }
        HudArt.divider(c, whereX - 7, TOP_BAR);
        HudArt.divider(c, w - 50, TOP_BAR);
        if (mouse.over(whereX - 2, 0, w - 50 - whereX, TOP_BAR)) {
            int acts = shell.catalog.actCount();
            tooltip(shell.tr(TextKeys.actZone(s.act())),
                    shell.tr(s.act() >= acts ? "hud.act.body_last" : "hud.act.body",
                            Map.of("act", s.act(), "acts", acts)),
                    w - 160, HUD_HEIGHT + 2);
        }
        boolean overDeck = shell.in.mouse.over(w - 46, 0, 20, TOP_BAR);
        boolean overMap = shell.in.mouse.over(w - 24, 0, 20, TOP_BAR);
        Gfx.button(c, f, "", w - 46, y, 20, 14, overDeck, true, shell.ticks);
        HudArt.pile(shell, c, HudArt.Pile.DECK, w - 45, y, 18, 14, s.deck().size());
        Gfx.button(c, f, "", w - 24, y, 20, 14, overMap, !(shownRoom instanceof MapRoom), shell.ticks);
        var mapIcon = shell.art.icon("ui_map");
        c.draw(mapIcon, w - 24 + (20 - mapIcon.width()) / 2, y + (14 - mapIcon.height()) / 2);
        if (overDeck) {
            tooltip(shell.tr("hud.deck.title"), shell.tr("hud.deck.body"), w - 130, HUD_HEIGHT + 2);
        } else if (overMap) {
            tooltip(shell.tr("hud.map.title"), shell.tr("hud.map.body"), w - 130, HUD_HEIGHT + 2);
        }
        // Relic tray.
        if (!s.relics().isEmpty()) {
            HudArt.tray(c, 0, TOP_BAR, 4 + s.relics().size() * 14 + 2, RELIC_BAR);
        }
        int rx = 4;
        for (Relic relic : s.relics()) {
            HudIcons.relic(shell, c, relic, rx, TOP_BAR + 1);
            if (shell.in.mouse.over(rx, TOP_BAR + 1, 12, 12)) {
                tooltip(shell.tr(relic.nameMsg()), shell.tr(relic.descriptionMsg()), rx, HUD_HEIGHT + 2);
            }
            rx += 14;
        }
    }

    /** X of potion slot {@code i} in the HUD row (shared with the combat view's potion hotspots). */
    static int potionSlotX(Shell shell, int i) {
        return hudColumns(shell)[3] + i * 16;
    }

    private void drawTooltip(Shell shell, SceneCanvas c) {
        SmallFont f = shell.font;
        String body = tooltipBody == null ? "" : tooltipBody;
        boolean hostText = !f.ownFont(tooltipTitle) || !f.ownFont(body);
        int width = hostText ? 172 : 140;
        List<String> lines = f.wrap(c, body, width - 10);
        int titleH = f.height(c, tooltipTitle);
        int h = 6 + titleH + 3 + f.linesHeight(c, lines) + 4;
        int x = Math.max(2, Math.min(shell.width() - width - 2, tooltipX));
        int y = Math.max(2, Math.min(shell.height() - h - 2, tooltipAbove ? tooltipY - h - 2 : tooltipY));
        Gfx.panel(c, x, y, width, h, 0xF0081028, Colors.PANEL_EDGE);
        f.drawShadowed(c, f.ellipsis(c, tooltipTitle, width - 10), x + 5, y + 4, Colors.GOLD);
        int ly = y + 4 + titleH + 3;
        for (String line : lines) {
            f.drawMarkup(c, line, x + 5, ly, Colors.TEXT);
            ly += f.lineHeight(c, line);
        }
    }
}
