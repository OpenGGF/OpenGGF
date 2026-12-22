package starpost.barn;

import com.openggf.mods.scene.SceneCanvas;
import com.openggf.mods.scene.SceneDraw;
import com.openggf.mods.scene.SceneSprite;
import com.openggf.mods.scene.SceneSpriteSet;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import starpost.core.Game;
import starpost.scene.Screen;
import starpost.scene.Sfx;
import starpost.scene.Shell;
import starpost.ui.Text;

/**
 * The coop's or pen's door: collect what the animals gave, fill the hopper, buy an animal (the
 * pen also finds you a Rocky for the pond), and see everyone's hearts and whether they ate.
 */
final class BarnMenu implements Screen {
    private static final int ROWS = 6;
    private static final int ROW_H = 24;

    /** One line of the menu: an item icon or an animal's sprite, words, and what choosing it does. */
    private record Row(String icon, String animal, String label, String right, Runnable action, String note, Animal who) {
    }

    private final BarnSystem sys;
    private final int home;
    private int cursor;
    private int top;

    BarnMenu(BarnSystem sys, int home) {
        this.sys = sys;
        this.home = home;
    }

    @Override
    public boolean overlay() {
        return true;
    }

    private List<Row> rows(Shell shell) {
        Game game = shell.game;
        Barn barn = sys.barn;
        List<Row> out = new ArrayList<>();
        int waiting = 0;
        String first = null;
        for (Map.Entry<String, Integer> e : barn.goods(home).entrySet()) {
            waiting += e.getValue();
            first = first == null ? e.getKey() : first;
        }
        if (waiting > 0) {
            String what = first;
            out.add(new Row(what, null, shell.t("barn.collect", Map.of("count", waiting)), "", () -> {
                int n = barn.collect(game, home);
                shell.toast(n > 0 ? shell.t("barn.collected", Map.of("count", n)) : shell.t("barn.no_room"));
                shell.sfx(n > 0 ? Sfx.GRAB : Sfx.ERROR);
            }, shell.t("barn.collect.note"), null));
        }
        out.add(new Row("fibre", null, shell.t("barn.fill_hopper"), barn.feed(home) + "/" + Barn.MAX_FEED, () -> {
            int added = barn.fill(game, home);
            shell.toast(added > 0 ? shell.t("barn.hopper_added", Map.of("count", added)) : shell.t("barn.no_feed"));
            shell.sfx(added > 0 ? Sfx.SWITCH : Sfx.ERROR);
        }, shell.t(home == Animals.COOP ? "barn.hopper.coop_note" : "barn.hopper.pen_note"), null));
        for (String kind : Animals.kinds()) {
            int kindHome = Animals.home(kind);
            if (kindHome != home && !(home == Animals.PEN && kindHome == Animals.POND)) {
                continue;
            }
            int price = Animals.price(kind);
            String species = shell.t("barn.species." + kind);
            out.add(new Row(null, kind, shell.t("barn.buy", Map.of("species", species)),
                    shell.t("ui.rings_count", Map.of("count", price)), () -> {
                String why = barn.buy(game, kind, shell.messages());
                if (why == null) {
                    Animal joined = barn.animals.get(barn.animals.size() - 1);
                    sys.arrive(joined);
                    shell.toast(shell.t("barn.moved_in", Map.of("name", joined.name, "species", species)));
                    shell.sfx(Sfx.REGISTER);
                } else {
                    shell.toast(why);
                    shell.sfx(Sfx.ERROR);
                }
            }, describe(shell, kind, game), null));
        }
        for (Animal a : barn.animals) {
            int kindHome = Animals.home(a.kind);
            if (kindHome == home || home == Animals.PEN && kindHome == Animals.POND) {
                String species = shell.t("barn.species." + a.kind);
                String statusKey = a.fed
                        ? (a.petted ? "barn.animal_note.fed_petted" : "barn.animal_note.fed_wants")
                        : (a.petted ? "barn.animal_note.hungry_petted" : "barn.animal_note.hungry_wants");
                out.add(new Row(null, a.kind, a.name, "", null,
                        shell.t(statusKey, Map.of("species", species, "days", a.age)), a));
            }
        }
        return out;
    }

    private static String describe(Shell shell, String kind, Game game) {
        return switch (kind) {
            case "cucky" -> shell.t("barn.desc.cucky");
            case "pecky" -> shell.t("barn.desc.pecky");
            case "pocky" -> shell.t("barn.desc.pocky", Map.of("days", Animals.every(kind, game)));
            case "picky" -> shell.t("barn.desc.picky");
            default -> shell.t("barn.desc.rocky");
        };
    }

    @Override
    public void update(Shell shell) {
        if (shell.in.back || shell.in.menu && !shell.in.confirm) {
            shell.pop();
            return;
        }
        List<Row> rows = rows(shell);
        if (shell.in.downPressed) {
            cursor = (cursor + 1) % rows.size();
            shell.sfx(Sfx.SWITCH);
        } else if (shell.in.upPressed) {
            cursor = (cursor + rows.size() - 1) % rows.size();
            shell.sfx(Sfx.SWITCH);
        }
        cursor = Math.min(cursor, rows.size() - 1);
        top = Math.max(0, Math.min(top, cursor));
        if (cursor >= top + ROWS) {
            top = cursor - ROWS + 1;
        }
        if (shell.in.confirm && rows.get(cursor).action() != null) {
            rows.get(cursor).action().run();
        }
    }

    @Override
    public void draw(Shell shell, SceneCanvas canvas) {
        Barn barn = sys.barn;
        List<Row> rows = rows(shell);
        int w = 340, h = 34 + ROWS * ROW_H + 26, x = (canvas.width() - w) / 2, y = 14;
        Text.panel(canvas, x, y, w, h);
        boolean big = barn.level(home) == 2;
        String bName = shell.t(home == Animals.COOP ? (big ? "barn.building.big_coop" : "barn.building.coop")
                : (big ? "barn.building.big_pen" : "barn.building.pen"));
        String title = bName + "  " + barn.count(home) + "/" + barn.capacity(home);
        Text.heading(canvas, title, shell.t("ui.rings_count", Map.of("count", shell.game.rings)), x + 10, y + 8, w - 20,
                Text.YELLOW, Text.WHITE);
        for (int i = top; i < Math.min(rows.size(), top + ROWS); i++) {
            Row row = rows.get(i);
            int ry = y + 26 + (i - top) * ROW_H;
            if (i == cursor) {
                canvas.fill(x + 6, ry - 2, w - 12, ROW_H - 1, 0x60B66D24);
            }
            if (row.animal() != null) {
                SceneSpriteSet set = shell.art.animal(row.animal());
                if (set != null && set.frameCount() > 2) {
                    SceneSprite pose = set.frame(2);
                    canvas.draw(pose, x + 18, ry + 21 - (pose.height() - pose.originY()), SceneDraw.plain());
                }
            } else if (row.icon() != null) {
                shell.art.icons.draw(canvas, shell.game.item(row.icon()), x + 10, ry + 2, SceneDraw.plain());
            }
            int colour = row.action() == null ? Text.WHITE : i == cursor ? Text.YELLOW : Text.WHITE;
            Text.shadow(canvas, Text.lettered(row.label(), shell.langTag()), x + 34, ry + 6, colour);
            if (row.who() != null) {
                drawHearts(canvas, row.who(), x + w - 12, ry + 7);
            } else {
                Text.right(canvas, row.right(), x + w - 12, ry + 6, Text.BLUE);
            }
        }
        if (!rows.isEmpty()) {
            Text.notes(canvas, rows.get(Math.min(cursor, rows.size() - 1)).note(), x + 10, y + h - 20, w - 20, Text.GREY,
                    shell.langTag());
        }
    }

    private void drawHearts(SceneCanvas canvas, Animal a, int right, int y) {
        int w = sys.art.heart.width() + 1;
        for (int i = 0; i < 5; i++) {
            canvas.draw(i < a.hearts() ? sys.art.heart : sys.art.heartEmpty, right - (5 - i) * w, y, SceneDraw.plain());
        }
        if (!a.fed) {
            canvas.text("!", right - 5 * w - 10, y, Text.RED);
        }
    }
}
