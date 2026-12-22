package starpost.scene;

import com.openggf.mods.scene.SceneCanvas;
import com.openggf.mods.ui.CompactFont;
import java.util.List;

/** A letter on screen: a parchment panel, its lines, and confirm to put it away. */
final class NoteScreen implements Screen {
    private final String heading;
    private final String body;
    private final Runnable closed;
    private long opened;
    private int page;
    private int pages = 1;

    NoteScreen(String heading, String body, Runnable closed) {
        this.heading = heading;
        this.body = body;
        this.closed = closed;
    }

    @Override
    public boolean overlay() {
        return true;
    }

    @Override
    public void enter(Shell shell) {
        opened = shell.ticks;
    }

    @Override
    public void update(Shell shell) {
        if (shell.ticks - opened > 20 && (shell.in.confirm || shell.in.back)) {
            if (!shell.in.back && page + 1 < pages) {
                page++;
                shell.sfx(Sfx.SWITCH);
                return;
            }
            shell.pop();
            shell.sfx(Sfx.SWITCH);
            if (closed != null) {
                closed.run();
            }
        }
    }

    @Override
    public void draw(Shell shell, SceneCanvas canvas) {
        // Paper takes ink: CompactFont when the whole note is ASCII, canvas.text consistently otherwise.
        int w = 316, x = (canvas.width() - w) / 2;
        boolean ascii = starpost.ui.Text.isAscii(heading) && starpost.ui.Text.isAscii(body);
        List<String> lines = ascii ? inkWrap(body, w - 28) : starpost.ui.Text.wrap(canvas, body, w - 28, shell.langTag());
        int pitch = ascii ? 11 : starpost.ui.Text.lineHeight(canvas, lines);
        int headH = ascii ? 24 : Math.max(18, starpost.ui.Text.lineHeight(canvas, heading) + 4);
        int maxLines = Math.max(1, (canvas.height() - 24 - headH - 32) / pitch);
        pages = Math.max(1, (lines.size() + maxLines - 1) / maxLines);
        if (page >= pages) {
            page = pages - 1;
        }
        int start = page * maxLines;
        int end = Math.min(lines.size(), start + maxLines);
        int visible = end - start;
        int h = Math.min(canvas.height() - 12, headH + 18 + visible * pitch + 18);
        int y = (canvas.height() - h) / 2;
        canvas.fill(x, y, w, h, 0xFFFFDBB6);
        canvas.fill(x, y, w, 3, 0xFFB66D24);
        canvas.fill(x, y + h - 3, w, 3, 0xFF924900);
        canvas.fill(x, y, 3, h, 0xFFB66D24);
        canvas.fill(x + w - 3, y, 3, h, 0xFF924900);
        if (ascii) {
            CompactFont.draw(canvas, heading, x + 14, y + 12, 2, 0xFF924900);
            for (int i = 0; i < visible; i++) {
                CompactFont.draw(canvas, lines.get(start + i), x + 14, y + 36 + i * pitch, 1, 0xFF492400);
            }
            if ((shell.ticks - opened) / 30 % 2 == 0) {
                CompactFont.draw(canvas, ">", x + w - 18, y + h - 14, 1, 0xFF924900);
            }
        } else {
            canvas.text(heading, x + 14, y + 10, 0xFF924900);
            for (int i = 0; i < visible; i++) {
                canvas.text(lines.get(start + i), x + 14, y + headH + 12 + i * pitch, 0xFF492400);
            }
            if ((shell.ticks - opened) / 30 % 2 == 0) {
                canvas.text(">", x + w - 18, y + h - 16, 0xFF924900);
            }
        }
    }

    /** Lines of the compact font no wider than {@code pixels}. */
    private static List<String> inkWrap(String text, int pixels) {
        List<String> out = new java.util.ArrayList<>();
        StringBuilder line = new StringBuilder();
        for (String word : text.split(" ")) {
            String next = line.isEmpty() ? word : line + " " + word;
            if (CompactFont.width(next, 1) > pixels && !line.isEmpty()) {
                out.add(line.toString());
                line = new StringBuilder(word);
            } else {
                line = new StringBuilder(next);
            }
        }
        out.add(line.toString());
        return out;
    }
}
