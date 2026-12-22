package slaytherobotnik.scene;

import com.openggf.mods.scene.SceneCanvas;
import com.openggf.mods.scene.SceneDraw;
import com.openggf.mods.scene.SceneSprite;
import java.util.List;
import java.util.Map;
import slaytherobotnik.core.Relic;
import slaytherobotnik.run.ShopRoom;
import slaytherobotnik.ui.Colors;
import slaytherobotnik.ui.Gfx;
import slaytherobotnik.ui.Hotspots;
import slaytherobotnik.ui.SmallFont;

/** The Egg Robo's shop. "Don't tell Robotnik, ya hear?!" */
final class ShopView implements RunScreen.RoomView {
    private final String[] greetings = {"shop.greeting.0", "shop.greeting.1", "shop.greeting.2"};
    private final String[] thanks = {"shop.thanks.0", "shop.thanks.1", "shop.thanks.2"};
    private final String[] broke = {"shop.broke.0", "shop.broke.1"};
    private final String[] beltFull = {"shop.belt_full"};

    private final ShopRoom room;
    private final Hotspots spots = new Hotspots();
    private String lineKey;
    private int lineIndex;
    /** When the shopkeeper last spoke, and how long a line in the host's larger letters stays up. */
    private long saidAt;
    private static final int TALL_LINE_FRAMES = 270;

    ShopView(ShopRoom room) {
        this.room = room;
    }

    private void say(Shell shell, String[] pool) {
        lineIndex = (lineIndex + 1 + (int) (shell.ticks % 3)) % pool.length;
        lineKey = pool[lineIndex];
        saidAt = shell.ticks;
    }

    /**
     * Row one: the five hero cards. Row two: the colourless cards, then relics and monitors.
     * The left column shows the Egg Robo, or the focused card at full size.
     */
    private void layout(Shell shell) {
        spots.clear();
        List<ShopRoom.Item> items = room.items();
        int heroCards = 0;
        int lowerCards = 0;
        int others = 0;
        for (int i = 0; i < items.size(); i++) {
            ShopRoom.Item item = items.get(i);
            boolean sold = room.sold(i);
            if (item.card() != null && item.kind().equals(ShopRoom.CARD)) {
                if (!sold) {
                    spots.add("i" + i, 104 + heroCards * 50, 48, CardRenderer.SMALL_W, CardRenderer.SMALL_H);
                }
                heroCards++;
            } else if (item.card() != null) {
                if (!sold) {
                    spots.add("i" + i, 104 + lowerCards * 50, 126, CardRenderer.SMALL_W, CardRenderer.SMALL_H);
                }
                lowerCards++;
            } else {
                if (!sold) {
                    spots.add("i" + i, 212 + others * 30, 136, 26, 26);
                }
                others++;
            }
        }
        spots.add("remove", 104, 200, 178, 18, !room.removalUsed() && shell.run.state().rings() >= room.removalPrice());
        spots.add("leave", shell.width() - 98, 200, 90, 18);
    }

    @Override
    public void update(Shell shell, RunScreen screen) {
        if (lineKey == null) {
            say(shell, greetings);
        }
        layout(shell);
        String picked = spots.update(shell.in);
        if (shell.in.back) {
            room.leave();
            return;
        }
        if (picked == null) {
            return;
        }
        switch (picked) {
            case "leave" -> {
                shell.sfx(Sounds.SFX_SPRING);
                room.leave();
            }
            case "remove" -> {
                if (room.startRemoval()) {
                    shell.sfx(Sounds.SFX_SWITCH);
                }
            }
            default -> {
                int i = Integer.parseInt(picked.substring(1));
                var item = room.items().get(i);
                Hotspots.Spot from = spots.spot(picked);
                if (room.buy(i)) {
                    shell.sfx(Sounds.SFX_REGISTER);
                    say(shell, thanks);
                    // The purchase flies to where it now lives: the deck, a monitor slot, the relic bar.
                    float fx = from.x() + from.w() / 2f;
                    float fy = from.y() + from.h() / 2f;
                    var state = shell.run.state();
                    if (item.card() != null) {
                        screen.flyCard(shell, item.card(), fx, fy);
                    } else if (item.relicId() != null) {
                        screen.flyRelic(shell, shell.catalog.newRelic(item.relicId()), state.relics().size() - 1, fx, fy);
                    } else if (item.potion() != null) {
                        for (int slot = state.potionSlots() - 1; slot >= 0; slot--) {
                            if (state.potionAt(slot) == item.potion()) {
                                screen.flyPotion(shell, item.potion(), slot, fx, fy);
                                break;
                            }
                        }
                    }
                } else {
                    shell.sfx(Sounds.SFX_ERROR);
                    say(shell, shell.run.state().rings() < room.items().get(i).price() ? broke : beltFull);
                }
            }
        }
    }

    @Override
    public void draw(Shell shell, RunScreen screen, SceneCanvas c) {
        int w = shell.width();
        int h = shell.height();
        Gfx.checker(c, 0, 0, w, h, 16, 0xFF241848, 0xFF2C2058, (int) (shell.ticks / 4));
        SmallFont f = shell.font;
        layout(shell);
        ShopRoom.Item hovered = null;
        for (int i = 0; i < room.items().size(); i++) {
            if (spots.isFocused("i" + i) && spots.spot("i" + i) != null) {
                hovered = room.items().get(i);
            }
        }
        // The shopkeeper, or the focused card at full size in his place.
        Gfx.panel(c, 4, 38, 94, 160, Colors.PANEL, Colors.PANEL_EDGE);
        if (hovered != null && hovered.card() != null) {
            screen.cards.drawBig(c, hovered.card(), null, null, 7, 41, false);
            shell.cardTips(hovered.card(), 7, 41, CardRenderer.BIG_W);
        } else {
            drawEggRobo(shell, c, 51, 98);
            String keeper = shell.tr("shop.keeper");
            TitleWords.label(shell, c, keeper, 51 - TitleWords.labelWidth(shell, c, keeper) / 2, 136,
                    slaytherobotnik.ui.Lettering.Tone.RED, Colors.TEXT_BAD);
            f.drawCentered(c, shell.tr("shop.off_duty"), 51, 136 + Math.max(12, f.height(c, keeper) - 3), Colors.TEXT_DIM);
        }
        drawSpeech(shell, c);
        TitleWords.label(shell, c, shell.tr("shop.cards"), 104, 37, slaytherobotnik.ui.Lettering.Tone.YELLOW, Colors.GOLD);
        TitleWords.label(shell, c, shell.tr("shop.items"), 212, 122, slaytherobotnik.ui.Lettering.Tone.YELLOW, Colors.GOLD);
        shell.keepClear(104, 36, 60, 10, 10);
        layout(shell);
        List<ShopRoom.Item> items = room.items();
        ShopRoom.Item focusItem = null;
        Hotspots.Spot focusSpot = null;
        for (int i = 0; i < items.size(); i++) {
            Hotspots.Spot s = spots.spot("i" + i);
            if (s == null) {
                continue;
            }
            ShopRoom.Item item = items.get(i);
            boolean focus = spots.isFocused(s.id());
            boolean affordable = shell.run.state().rings() >= item.price();
            if (item.card() != null) {
                screen.cards.drawSmall(c, item.card(), null, s.x(), s.y() - (focus ? 3 : 0), true, false);
            } else if (item.relicId() != null) {
                Gfx.panel(c, s.x(), s.y(), s.w(), s.h());
                HudIcons.relic(shell, c, shell.catalog.newRelic(item.relicId()), s.x() + 5, s.y() + 5, 16);
            } else {
                Gfx.panel(c, s.x(), s.y(), s.w(), s.h());
                HudIcons.potion(shell, c, item.potion(), s.x() + 3, s.y() + 3, Math.min(s.w(), s.h()) - 6);
            }
            String price = Integer.toString(item.price());
            int py = s.y() + s.h() + 2;
            HudIcons.ring(shell, c, s.x(), py - 1, 9, shell.ticks);
            f.drawShadowed(c, price, s.x() + 11, py + 1, affordable ? (item.onSale() ? Colors.TEXT_GOOD : Colors.RING)
                    : Colors.TEXT_BAD);
            if (item.onSale()) {
                f.drawOutlined(c, shell.tr("shop.sale"), s.x() + 4, s.y() - 6, Colors.TEXT_GOOD, 1);
            }
            if (focus) {
                Gfx.focusFrame(c, s.x(), s.y() - (item.card() != null ? 3 : 0), s.w(), s.h(), shell.ticks);
                focusItem = item;
                focusSpot = s;
            }
        }
        Hotspots.Spot remove = spots.spot("remove");
        shell.keepClear(remove.x(), remove.y(), remove.w(), remove.h(), 10);
        String removeLabel = room.removalUsed() ? shell.tr("shop.removal_sold_out")
                : shell.tr("shop.remove_card", Map.of("price", room.removalPrice()));
        Gfx.button(c, f, removeLabel, remove.x(), remove.y(), remove.w(), remove.h(), spots.isFocused("remove"),
                remove.enabled(), shell.ticks);
        Hotspots.Spot leave = spots.spot("leave");
        Gfx.button(c, f, shell.tr("ui.leave"), leave.x(), leave.y(), leave.w(), leave.h(), spots.isFocused("leave"),
                true, shell.ticks);
        if (focusItem != null) {
            if (focusItem.card() != null) {
                // Shown full size in the left column instead.
            } else if (focusItem.relicId() != null) {
                Relic r = shell.catalog.newRelic(focusItem.relicId());
                screen.tooltip(shell.tr(r.nameMsg()), shell.tr(r.descriptionMsg()), Math.min(focusSpot.x(), w - 176),
                        focusSpot.y() + 40);
            } else {
                var p = focusItem.potion();
                screen.tooltip(shell.tr(p.nameMsg()), shell.tr(p.describeMsg(shell.run.state().potionPotency(p))),
                        Math.min(focusSpot.x(), w - 176), focusSpot.y() + 40);
            }
        }
    }

    /**
     * What the shopkeeper says, at the foot of his column. In the small font it fits under a focused
     * card. The host's letters need far more room, so there the whole line shows over the column for
     * a while and then clears it, leaving the card's text to read.
     */
    private void drawSpeech(Shell shell, SceneCanvas c) {
        if (lineKey == null) {
            return;
        }
        SmallFont f = shell.font;
        String speech = shell.tr(lineKey);
        boolean own = f.ownFont(speech);
        if (!own && shell.ticks - saidAt >= TALL_LINE_FRAMES) {
            return;
        }
        List<String> lines = f.wrap(c, speech, own ? 86 : 88, !own);
        int bubbleH = own ? 32 : Math.min(160, f.linesHeight(c, lines, true) + 8);
        int bubbleY = 198 - bubbleH;
        Gfx.panel(c, 4, bubbleY, 94, bubbleH, own ? 0xF0FFFFFF : 0xF0101830, own ? Colors.BLACK : Colors.PANEL_EDGE);
        c.clip(6, bubbleY + 2, 90, bubbleH - 4);
        int ly = bubbleY + 4;
        for (String l : lines) {
            int lx = own ? 8 : SmallFont.containsRtl(l) ? 95 - f.width(c, l, 1, true) : 7;
            f.draw(c, l, lx, ly, own ? 0xFF101010 : Colors.TEXT, 1, !own);
            ly += f.lineHeight(c, l, !own);
        }
        c.unclip();
    }

    /** The Egg Robo as ChildObjDat_919D0 builds it: gun arm and legs behind the hovering body. */
    private static void drawEggRobo(Shell shell, SceneCanvas c, float x, float y) {
        float bob = (float) Math.sin(shell.ticks * 0.05) * 3;
        SceneSprite arm = shell.art.romFrame("egg_robo", 2);
        SceneSprite legs = shell.art.romFrame("egg_robo", 5);
        SceneSprite body = shell.art.romFrame("egg_robo", shell.ticks % 2 == 0 ? 1 : 3);
        if (body == null) {
            c.draw(shell.art.icon("node_shop"), x - 12, y - 12, SceneDraw.plain().withScale(2));
            return;
        }
        SceneDraw style = SceneDraw.plain();
        if (arm != null) {
            c.draw(arm, x - 0x1C, y - 4 + bob, style);
        }
        if (legs != null) {
            c.draw(legs, x - 0xC, y + 0x1C + bob, style);
        }
        c.draw(body, x, y + bob, style);
    }
}
