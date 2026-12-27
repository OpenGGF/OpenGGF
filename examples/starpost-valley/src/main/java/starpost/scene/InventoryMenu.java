package starpost.scene;

import com.openggf.mods.scene.SceneCanvas;
import com.openggf.mods.scene.SceneButtons;
import com.openggf.mods.scene.SceneDraw;
import starpost.core.Calendar;
import starpost.core.Game;
import starpost.core.Inventory;
import starpost.core.Item;
import starpost.ui.Text;

/**
 * The monitor slots: move the cursor, confirm to pick a stack up and confirm again to put it
 * down (swapping), or confirm on food to eat it. The first row is the hotbar.
 */
public final class InventoryMenu implements Screen {
    private static final int COLUMNS = 12;
    private int cursor;
    private int held = -1;

    @Override
    public boolean overlay() {
        return true;
    }

    @Override
    public void enter(Shell shell) {
        cursor = shell.game.inventory.selected();
    }

    @Override
    public void update(Shell shell) {
        Inventory inv = shell.game.inventory;
        if (shell.in.back || shell.in.menu && !shell.in.confirm) {
            shell.pop();
            return;
        }
        // The touch pad has no O key. A remains confirm in the inventory.
        if (shell.ctx.keyPressed(com.openggf.mods.scene.SceneKeys.O)
                || shell.ctx.buttonPressed(SceneButtons.C) && shell.ctx.physicalInput().gamepad(Integer.MAX_VALUE) != null) {
            shell.push(new OptionsMenu(true));
            return;
        }
        if (shell.in.nextTool || shell.in.upPressed && cursor < COLUMNS) {
            // The neighbours' page sits "above" the monitor slots (starpost.people).
            shell.pop();
            shell.push(new starpost.people.SocialPage(() -> shell.push(new InventoryMenu())));
            return;
        }
        int size = inv.size();
        if (shell.in.rightPressed) {
            cursor = (cursor + 1) % size;
        } else if (shell.in.leftPressed) {
            cursor = (cursor + size - 1) % size;
        } else if (shell.in.downPressed) {
            cursor = (cursor + COLUMNS) % size;
        } else if (shell.in.upPressed) {
            cursor = (cursor + size - COLUMNS) % size;
        }
        if (!shell.in.confirm) {
            return;
        }
        Game game = shell.game;
        if (held >= 0) {
            inv.swap(held, cursor);
            held = -1;
            shell.sfx(Sfx.SWITCH);
        } else if (inv.id(cursor) != null) {
            Item item = game.item(inv.id(cursor));
            if (item.edible()) {
                if (game.momentum >= game.maxMomentum) {
                    shell.toast(shell.t("inv.momentum_full"));
                    shell.sfx(Sfx.ERROR);
                } else {
                    game.restore(item.momentum());
                    if (item.id().equals("fire_pepper")) {
                        game.flags.add(starpost.ruins.RuinsSection.LAVA_FLAG); // lava immunity until morning
                    }
                    inv.useOne(cursor);
                    shell.sfx(Sfx.RING);
                    shell.toast(shell.t("inv.ate", java.util.Map.of(
                            "item", starpost.core.Msg.itemName(shell.messages(), item),
                            "amount", item.momentum())));
                }
            } else {
                held = cursor;
                shell.sfx(Sfx.SWITCH);
            }
        }
        if (cursor < Inventory.HOTBAR) {
            inv.select(cursor);
        }
    }

    @Override
    public void draw(Shell shell, SceneCanvas canvas) {
        Game game = shell.game;
        Inventory inv = game.inventory;
        int rows = (inv.size() + COLUMNS - 1) / COLUMNS;
        int slot = 20, w = 340;
        var m = shell.messages();
        String statsLeft = shell.t("inv.rings_momentum", java.util.Map.of(
                "rings", game.rings, "momentum", game.momentum, "max", game.maxMomentum));
        String statsRight = shell.t("inv.valley_animals", java.util.Map.of("count", game.population));
        boolean statsAscii = Text.isAscii(statsLeft) && Text.isAscii(statsRight);
        // In the engine's wider lettering the stats, an item's note and the key hints may need a second row each.
        int line = Text.tall(canvas, statsLeft) ? 14 : 12;
        boolean statsSplit = !statsAscii && canvas.textWidth(Text.hosted(statsLeft))
                + canvas.textWidth(Text.hosted(statsRight)) > w - 30;
        boolean noteSplit = false;
        for (int i = 0; i < inv.size() && !noteSplit; i++) {
            noteSplit = inv.id(i) != null && note(shell, canvas, game.item(inv.id(i)), w - 20).size() > 1;
        }
        // The farmer's sneakers (starpost.core.Sneakers): what the spin dash tills.
        int tier = starpost.core.Sneakers.tier(game);
        String sneakersLine = shell.t(starpost.core.Sneakers.runsOnWater(tier) ? "inv.sneakers_dash_water"
                : "inv.sneakers_dash", java.util.Map.of("name", starpost.core.Msg.sneakerName(m, tier),
                "count", starpost.core.Sneakers.rows(tier).length));
        String footerLine = shell.t("inv.footer");
        boolean bottomAscii = Text.isAscii(sneakersLine) && Text.isAscii(footerLine);
        java.util.List<String> hints = bottomAscii ? java.util.List.of(footerLine)
                : Text.hints(canvas, footerLine, w - 20);
        int statsRow = statsSplit ? line : 0, noteRow = noteSplit ? line : 0, hintRow = hints.size() > 1 ? line : 0;
        int h = 38 + rows * slot + 74 + statsRow + noteRow + hintRow;
        int x = (canvas.width() - w) / 2, y = Math.max(4, (canvas.height() - h) / 2 - 8);
        int gx = x + (w - COLUMNS * slot) / 2;
        Text.panel(canvas, x, y, w, h);
        Text.heading(canvas, shell.t("inv.farm_title", java.util.Map.of("farm", game.farmName)),
                shell.t("inv.date_year", java.util.Map.of(
                        "season", starpost.core.Msg.season(m, game.calendar.season()),
                        "day", game.calendar.day(),
                        "year", game.calendar.year())), x + 10, y + 8, w - 20, Text.YELLOW, Text.WHITE);
        if (statsAscii) {
            Text.compactShadow(canvas, statsLeft, x + 10, y + 22, 1, 0xFFFFFFFF, 0xFF000000);
            Text.compactShadow(canvas, statsRight, x + w - 10 - Text.compactWidth(canvas, statsRight, 1), y + 22, 1,
                    0xFF92FF49, 0xFF000000);
        } else {
            Text.shadow(canvas, Text.hosted(statsLeft), x + 10, y + 20, Text.WHITE);
            Text.right(canvas, Text.hosted(statsRight), x + w - 10, y + 20 + statsRow, Text.GREEN);
        }
        for (int i = 0; i < inv.size(); i++) {
            int sx = gx + (i % COLUMNS) * slot, sy = y + 34 + statsRow + (i / COLUMNS) * slot;
            boolean sel = i == cursor;
            canvas.fill(sx, sy, 18, 18, sel ? 0xFFFFDB00 : i == held ? 0xFF92FF49 : 0xFF203060);
            canvas.fill(sx + 1, sy + 1, 16, 16, 0xFF101838);
            if (inv.id(i) != null) {
                shell.art.icons.draw(canvas, game.item(inv.id(i)), sx + 1, sy + 1, SceneDraw.plain());
                if (inv.count(i) > 1) {
                    String n = Integer.toString(inv.count(i));
                    canvas.text(n, sx + 18 - canvas.textWidth(n), sy + 10, Text.WHITE);
                }
            }
        }
        int ty = y + 38 + statsRow + rows * slot;
        if (inv.id(cursor) != null) {
            Item item = game.item(inv.id(cursor));
            Text.shadow(canvas, starpost.core.Msg.itemName(m, item), x + 10, ty, Text.YELLOW);
            java.util.List<String> note = note(shell, canvas, item, w - 20);
            if (note.size() == 1) {
                Text.note(canvas, note.get(0), x + 10, ty + 12, w - 20, Text.GREY);
            } else {
                Text.shadow(canvas, note.get(0), x + 10, ty + 12, Text.GREY);
                Text.shadow(canvas, Text.fit(canvas, note.get(1), w - 20), x + 10, ty + 12 + line, Text.GREY);
            }
        }
        ty += noteRow;
        starpost.core.Skills skills = game.section(starpost.core.Skills.class);
        if (skills != null) {
            int sy = ty + 28;
            String[] badges = new String[starpost.core.Skills.COUNT];
            boolean allAscii = true;
            for (int s = 0; s < starpost.core.Skills.COUNT; s++) {
                badges[s] = starpost.core.Msg.skillShort(m, s) + " " + skills.level(s);
                if (!Text.isAscii(badges[s])) allAscii = false;
            }
            for (int s = 0; s < starpost.core.Skills.COUNT; s++) {
                int sx = x + 10 + s * 64;
                if (allAscii) {
                    Text.compactShadow(canvas, badges[s], sx, sy, 1, 0xFFFFDB00, 0xFF000000);
                } else {
                    Text.shadow(canvas, Text.fit(canvas, Text.hosted(badges[s]), 63), sx, sy - 2, Text.YELLOW);
                }
                canvas.fill(sx, sy + 9, 58, 3, 0xFF203060);
                canvas.fill(sx, sy + 9, Math.round(58 * skills.progress(s)), 3, 0xFF24B6FF);
            }
        }
        if (bottomAscii) {
            Text.compactFit(canvas, sneakersLine, x + 10, ty + 46, w - 20, 1, 0xFF92DBFF, 0xFF000000);
            Text.compactFit(canvas, footerLine, x + 10, y + h - 12, w - 20, 1, 0xFF92DBFF, 0xFF000000);
        } else {
            Text.shadow(canvas, Text.fit(canvas, Text.hosted(sneakersLine), w - 20), x + 10, ty + 43, Text.BLUE);
            for (int i = 0; i < hints.size(); i++) {
                Text.shadow(canvas, Text.fit(canvas, Text.hosted(hints.get(i)), w - 20), x + 10,
                        y + h - 14 - (hints.size() - 1 - i) * line, Text.BLUE);
            }
        }
    }

    /** An item's description: one line when it is ASCII (the compact font fits it) or short, else wrapped. */
    private static java.util.List<String> note(Shell shell, SceneCanvas canvas, Item item, int width) {
        String text = starpost.core.Msg.itemText(shell.messages(), item);
        return Text.isAscii(text) || canvas.textWidth(text) <= width ? java.util.List.of(text)
                : Text.wrap(canvas, text, width, shell.langTag());
    }
}
