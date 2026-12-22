package starpost.scene;

import com.openggf.mods.scene.SceneCanvas;
import com.openggf.mods.scene.SceneDraw;
import java.util.List;
import starpost.core.Item;
import starpost.ui.Text;

/** A scrolling list of items with a cursor: the base of the shop and shipping menus. */
abstract class ListMenu implements Screen {
    protected static final int ROWS = 7;
    protected int cursor;
    protected int top;

    protected abstract String title(Shell shell);

    protected abstract List<Item> rows(Shell shell);

    protected abstract String right(Shell shell, Item item);

    protected abstract void choose(Shell shell, Item item);

    protected String footer(Shell shell) {
        return "";
    }

    @Override
    public boolean overlay() {
        return true;
    }

    @Override
    public void update(Shell shell) {
        List<Item> rows = rows(shell);
        if (shell.in.back || shell.in.menu && !shell.in.confirm) {
            shell.pop();
            return;
        }
        if (rows.isEmpty()) {
            return;
        }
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
        if (shell.in.confirm) {
            choose(shell, rows.get(cursor));
        }
    }

    @Override
    public void draw(Shell shell, SceneCanvas canvas) {
        List<Item> rows = rows(shell);
        var m = shell.messages();
        int w = 316;
        int more = 0;       // a second line for descriptions too long for one
        for (Item item : rows) {
            String text = starpost.core.Msg.itemText(m, item);
            if (Text.noteRows(canvas, text, w - 20, shell.langTag()).size() > 1) {
                more = Text.notePitch(canvas, text);
                break;
            }
        }
        int h = 34 + ROWS * 20 + 18 + more, x = (canvas.width() - w) / 2, y = 22 - more;
        Text.panel(canvas, x, y, w, h);
        Text.heading(canvas, title(shell), shell.t("ui.rings_count", java.util.Map.of("count", shell.game.rings)),
                x + 10, y + 8, w - 20, Text.YELLOW, Text.WHITE);
        if (rows.isEmpty()) {
            Text.centred(canvas, shell.t("ui.nothing_here"), y + 60, Text.GREY);
        }
        for (int i = top; i < Math.min(rows.size(), top + ROWS); i++) {
            Item item = rows.get(i);
            int ry = y + 26 + (i - top) * 20;
            if (i == cursor) {
                canvas.fill(x + 6, ry - 2, w - 12, 19, 0x60B66D24);
            }
            shell.art.icons.draw(canvas, item, x + 10, ry, SceneDraw.plain());
            String right = right(shell, item);
            Text.shadow(canvas, Text.fit(canvas, Text.lettered(starpost.core.Msg.itemName(m, item), shell.langTag()),
                    w - 50 - canvas.textWidth(right)), x + 32, ry + 4, i == cursor ? Text.YELLOW : Text.WHITE);
            Text.right(canvas, right, x + w - 10, ry + 4, Text.WHITE);
        }
        if (!rows.isEmpty()) {
            Item item = rows.get(Math.min(cursor, rows.size() - 1));
            Text.notes(canvas, starpost.core.Msg.itemText(m, item), x + 10, y + h - 30, w - 20, Text.GREY, shell.langTag());
        }
        Text.note(canvas, Text.lettered(footer(shell), shell.langTag()), x + 10, y + h - 16, w - 20, Text.BLUE);
    }
}
